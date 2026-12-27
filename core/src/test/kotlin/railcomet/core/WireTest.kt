package railcomet.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Reads what the real server answers to every question. The server's own test writes these files (server/test/wire.test.js), so the two sides cannot drift apart. */
class WireTest {
    /** The files stay on the computer. On a phone, where the other tests of this folder run as well, there is nothing to read here. */
    private val files by lazy { File("src/test/resources/wire").listFiles().orEmpty().sortedBy { it.name }.also { org.junit.Assume.assumeTrue(it.isNotEmpty() || System.getProperty("java.vendor.url")?.contains("android") != true) } }
    private fun answer(name: String) = J.parseToJsonElement(files.first { it.name == "$name.json" }.readText()).jsonObject
    private val types: Map<String, KSerializer<*>> = mapOf("live" to Live.serializer(), "board" to Board.serializer(), "coach" to Rake.serializer(), "pnr" to Pnr.serializer(), "seats" to Seats.serializer(), "fare" to Fare.serializer(), "schedule" to Train.serializer(), "between" to Legs.serializer(), "events" to EventPage.serializer(), "health" to Healths.serializer(), "config" to FirebaseConfig.serializer(), "timetable" to Printed.serializer(), "way" to Drive.serializer(), "sky" to Sky.serializer())
    /** Sent for whoever looks after the server; the app has no use for them. */
    private val unread = setOf("push", "lastError")

    /** Everything in [a] that is not in [b] any more after the app has read it. */
    private fun lost(a: JsonElement, b: JsonElement?, at: String): List<String> = when {
        a is JsonNull -> emptyList()
        a is JsonObject -> a.flatMap { (k, v) -> if (k in unread) emptyList() else lost(v, (b as? JsonObject)?.get(k), "$at.$k") }
        a is JsonArray -> if ((b as? JsonArray)?.size != a.size) listOf("$at: ${a.size} items became ${(b as? JsonArray)?.size}") else a.flatMapIndexed { i, v -> lost(v, b[i], "$at[$i]") }
        else -> { val p = a.jsonPrimitive; val q = b as? JsonPrimitive; if (q != null && (p.content == q.content || (p.doubleOrNull != null && p.doubleOrNull == q.doubleOrNull))) emptyList() else listOf("$at: ${p.content} became $q") }
    }
    @Suppress("UNCHECKED_CAST") private fun <T> again(s: KSerializer<T>, data: JsonElement): JsonElement = J.encodeToJsonElement(s, J.decodeFromJsonElement(s, data))

    @Test fun nothingTheServerSaysIsLost() {
        assertTrue("${files.size} answers", files.size >= 25); val bad = ArrayList<String>(); val met = HashSet<String>()
        for (f in files) { val o = J.parseToJsonElement(f.readText()).jsonObject; val kind = f.name.removeSuffix(".json").substringBefore('-'); assertNotNull(f.name, instant(o["serverTime"]!!.jsonPrimitive.content))
            if (kind == "error") { assertEquals("false", o["ok"]!!.jsonPrimitive.content); assertTrue(o["error"]!!.jsonPrimitive.content.isNotEmpty() && o["message"]!!.jsonPrimitive.content.isNotEmpty()); continue }
            assertEquals(f.name, "true", o["ok"]!!.jsonPrimitive.content); assertNotNull(f.name, instant(o["fetchedAt"]!!.jsonPrimitive.content)); val s = types[kind] ?: continue; met += kind; bad += lost(o["data"]!!, again(s, o["data"]!!), f.name) }
        assertEquals("", bad.joinToString("\n")); assertEquals("every kind was met", types.keys, met)
    }
    @Test fun theirTimesAndDaysCanBeUsed() {
        for (n in listOf("live-railcore", "live-railradar")) { val l = J.decodeFromJsonElement(Live.serializer(), answer(n)["data"]!!); assertTrue(n, l.stops.isNotEmpty()); for (s in l.stops) for (x in listOfNotNull(s.schArr, s.schDep, s.expArr, s.expDep)) assertNotNull("$n $x", instant(x)) }
        for (n in listOf("board-railcore", "board-railradar", "board-irctcdev")) { val b = J.decodeFromJsonElement(Board.serializer(), answer(n)["data"]!!); assertTrue(n, b.rows.isNotEmpty()); for (r in b.rows) for (x in listOfNotNull(r.schArr, r.schDep, r.expArr, r.expDep)) assertNotNull("$n $x", instant(x)) }
        for (n in listOf("schedule-railcore", "schedule-railradar", "schedule-irctcdev")) { val x = J.decodeFromJsonElement(Train.serializer(), answer(n)["data"]!!); assertTrue(n, x.stops.size > 1); assertEquals("$n is in order", x.stops.mapNotNull { it.at }.sorted(), x.stops.mapNotNull { it.at }) }
        val p = J.decodeFromJsonElement(EventPage.serializer(), answer("events")["data"]!!); assertEquals(setOf(Kind.CANCELLED, Kind.PARTLY, Kind.NOTICE), p.events.map { it.kind }.toSet()); assertTrue(p.events.all { (it.days.isNotEmpty() || !it.parsed) && it.source.name.isNotEmpty() && instant(it.fetchedAt) != null })
        val post = NoticeParser(STN).read(p.events.single { !it.parsed }).single(); assertEquals(Kind.RESCHEDULED, post.kind); assertEquals("12637", post.trainNo); assertEquals("00:30 on 28 Dec", newTime(post.newTime, post.dates)); assertTrue(post.source.url!!.startsWith("https://x.com/GMSRailway/status/"))
    }
}
