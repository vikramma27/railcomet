package railcomet.core

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate

/** A new special train that its owner has not looked at yet. Kept until they have, so that nothing gets lost while the phone is off or asleep. */
@Serializable data class Calling(val keys: List<String>, val at: String, /** How often it has made itself heard. */ val rung: Int = 0, val last: String? = null, val mine: Boolean = false, /** When booking opens, if they are to be reminded. */ val opens: String? = null, val told: Boolean = false, /** That booking has begun was said too. */ val opened: Boolean = false, /** Seen or put away: only the booking is still to come. */ val seen: Boolean = false, /** Only from accounts that are not the railway's own. */ val loose: Boolean = false, /** It lies silently in the list since the night. */ val hushed: Boolean = false)

/**
 * What a new special train looks and sounds like when the app is closed. A special train is sold out within minutes and announced
 * once, so its alert must not look like any other, must not get lost in the night, and must not nag.
 */
object Special {
    /** Few enough words for a locked screen. [trains] is empty when the announcement gives no numbers. */
    data class Card(val title: String, val from: String?, val to: String?, val both: Boolean, val head: String, val trains: List<String>, val booking: String?, val mine: Boolean, val loose: Boolean, val more: Int)

    const val NOW = "now"
    /** The number of its notification, which stays the same for as long as it is about the same train. */
    fun id(key: String) = key.hashCode() and 0x7fffffff
    private val ARROW = Regex("\\s*[↔→⇄]\\s*"); private val DASH = Regex("\\s+(?:-|to)\\s+"); internal val BETWEEN = Regex("(?i)\\bbetween\\s+(.{3,40}?)\\s+(?:and|&|-)\\s+(.{3,40}?)(?=\\s*(?:[!.,;:(]|$)|\\s+(?:for|on|from|via|during|to|in|with|announced)\\b)")
    private val NOISE = Regex("(?i)\\b(?:weekly|bi-?weekly|daily|superfast|super fast|express|exp|mail|specials?|spl|unreserved|fare|festival|passenger|memu|vande bharat|amrit bharat|sf|trains?|christmas|new year|pongal|one way)\\b|(?:சிறப்பு|கிறிஸ்துமஸ்|பொங்கல்|தீபாவளி|முன்பதிவற்ற|இடையே).*$")
    private val PLACES = Regex("${ARROW.pattern}|${DASH.pattern}")
    /** A name that only says what sort of train it is. */
    internal fun plain(name: String) = name.replace(NOISE, " ").none { it.isLetter() }
    private val TAIL = Regex(" (Junction|Jn\\.?)$")
    /** The two ends of its way: from its timetable, from the name in the notice, or from words that can only mean two places. Null rather than a guess. */
    fun ends(a: Alert, train: Train?, stations: StationIndex): Pair<String, String>? {
        if (train != null && train.stops.size > 1) return stations.name(train.stops.first().c) to stations.name(train.stops.last().c)
        fun clean(s: String) = s.replace(NOISE, " ").replace(Regex("\\s+"), " ").trim(' ', ',', '.', '-', ':', '!', '|').takeIf { it.length in 3..26 && it.any { c -> c.isLetter() } && it.none { c -> c.isDigit() } }
        fun known(x: String, y: String): Pair<String, String>? { val f = clean(x)?.let(stations::resolve) ?: return null; val z = clean(y)?.let(stations::resolve) ?: return null; return if (f == z) null else stations.name(f) to stations.name(z) }
        fun line(l: String): Pair<String, String>? {
            val r = ARROW.split(l); if (r.size == 2) { val f = clean(r[0].split(Regex("[!:|.]\\s+")).last()); val z = clean(r[1].split(Regex("[!(,:|]")).first()); if (f != null && z != null) return f to z }
            BETWEEN.find(l)?.let { m -> known(m.groupValues[1], m.groupValues[2])?.let { return it } }
            val d = DASH.split(l.split(Regex("[!(,]")).first()); return if (d.size == 2) known(d[0], d[1]) else null
        }
        if (a.train != null) PLACES.split(NoticeParser.tidy(a.name.orEmpty())).takeIf { it.size == 2 }?.let { l -> val f = clean(l[0]); val z = clean(l[1]); if (f != null && z != null) return f to z }
        return a.original.lines().take(10).firstNotNullOfOrNull { line(NoticeParser.tidy(it)) }
    }
    private fun short(s: String) = s.replace(TAIL, "")
    /** The alert that speaks for all of them: on the owner's own way first, then the railway's own word, then the earliest. */
    fun first(l: List<Alert>): Alert = l.sortedWith(compareBy({ !it.mine }, { it.loose }, { it.days.minOrNull() ?: "9" }, { it.newTime ?: "9" }, { it.train ?: "9" })).first()
    fun card(all: List<Alert>, train: (String?) -> Train?, stations: StationIndex): Card {
        val a = first(all); val e = ends(a, train(a.train), stations); val same = all.filter { x -> x === a || ends(x, train(x.train), stations).let { it != null && e != null && (it == e || it == e.second to e.first) } }
        val both = e != null && '↔' in a.name.orEmpty() || same.size > 1 && e != null && same.any { ends(it, train(it.train), stations) == e.second to e.first }
        fun number(x: Alert) = x.train ?: NoticeParser.numbers(x.original).filter { it.startsWith("0") }.takeIf { it.size in 1..2 }?.joinToString("/")
        val lines = same.sortedWith(compareBy({ it.days.minOrNull() ?: "9" }, { it.newTime ?: "9" })).filter { number(it) != null }.take(3).map { x -> val d = x.days.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
            listOfNotNull(number(x), if (d.isEmpty()) null else if (d.size == 1) Ahead.date(d[0]) else span(d), x.newTime?.takeIf { Regex("\\d\\d:\\d\\d").matches(it) }?.let { it + (x.arr?.let { z -> " → $z" } ?: "") }).joinToString("  ") }
        val days = a.days.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
        return Card(if (all.size > 1) t("${all.size} new special trains", "${all.size} புதிய சிறப்பு ரயில்கள்") else t("New special train", "புதிய சிறப்பு ரயில்"), e?.first?.let(::short), e?.second?.let(::short), both, a.title.removePrefix(t("New special: ", "புதிய சிறப்பு ரயில்: ")),
            lines.ifEmpty { listOfNotNull(days.takeIf { it.isNotEmpty() }?.let { if (it.size == 1) Ahead.date(it[0]) else span(it) }) }, booking(a.opens), a.mine, a.loose, all.size - same.size)
    }
    /** One special train in the list of all of them. */
    data class Run(val alert: Alert, val from: String?, val to: String?, val day: String?, val time: String?)
    /** All special trains between two places, both ways. [from] and [to] are null when the announcements name no places. */
    data class Way(val from: String?, val to: String?, val runs: List<Run>)
    /** Every special train that has a number, by the two ends of its way: the owner's own first, then whatever leaves next. */
    fun board(all: List<Alert>, train: (String?) -> Train?, stations: StationIndex): List<Way> = all.filter { it.kind == Kind.SPECIAL && it.train != null }.map { a -> val e = ends(a, train(a.train), stations); val d = a.days.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.sorted()
        Run(a, e?.first?.let(::short), e?.second?.let(::short), if (d.isEmpty()) null else if (d.size in 2..4) d.joinToString(", ") { Ahead.date(it) } else if (d.size == 1) Ahead.date(d[0]) else span(d), listOfNotNull(a.newTime?.takeIf { Regex("\\d\\d:\\d\\d").matches(it) }?.let { t("leaves $it", "புறப்பாடு $it") }, arrival(a.arr, a.plus)?.let { t("arrives $it", "வருகை $it") }).joinToString(", ").ifEmpty { null }) }
        .groupBy { r -> listOf(r.from ?: r.alert.train.orEmpty(), r.to.orEmpty()).sorted() }.values.map { l -> val s = l.sortedWith(compareBy({ it.alert.days.minOrNull() ?: "9" }, { it.alert.newTime ?: "9" }, { it.alert.train })); Way(s[0].from, s[0].to, s) }
        .sortedWith(compareBy({ w -> w.runs.none { it.alert.mine } }, { w -> w.runs[0].alert.days.minOrNull() ?: "9" }))
    /** "08:30 the next day". */
    fun arrival(arr: String?, plus: Int?): String? = arr?.let { when (plus) { 1 -> t("$it the next day", "$it, அடுத்த நாள்"); 2 -> t("$it on the third day", "$it, மூன்றாம் நாள்"); 3 -> t("$it on the fourth day", "$it, நான்காம் நாள்"); else -> it } }
    /** "Booking opens Mon 28 Dec, 08:00". */
    fun booking(v: String?): String? { if (v == null) return null; if (v == NOW) return t("Booking is open", "முன்பதிவு நடைபெறுகிறது"); val day = runCatching { LocalDate.parse(v) }.getOrNull(); if (day != null) return t("Booking opens ${Ahead.date(day)}", "முன்பதிவு தொடக்கம் ${Ahead.date(day)}")
        val at = instant(v) ?: return null; return t("Booking opens ${Ahead.date(at.ist().toLocalDate())}, ${hm(at)}", "முன்பதிவு தொடக்கம் ${Ahead.date(at.ist().toLocalDate())}, ${hm(at)}") }

    // ---- When it makes itself heard
    private const val MIN = 60L; private const val HOUR = 3600L
    private fun waits(c: Calling) = if (c.mine && !c.loose) listOf(0L, 30 * MIN, 3 * HOUR) else if (c.mine || !c.loose) listOf(0L, 3 * HOUR) else listOf(0L)
    /** Ten minutes before booking opens. When only the day is known, at half past seven on that day. */
    fun call(opens: String?): Instant? { if (opens == null || opens == NOW) return null; val day = runCatching { LocalDate.parse(opens) }.getOrNull(); return if (day != null) day.atTime(7, 30).atZone(IST).toInstant() else instant(opens)?.minusSeconds(10 * MIN) }
    /** Whether a reminder for the booking still makes sense. */
    fun remindable(opens: String?, now: Instant) = call(opens)?.isAfter(now.plusSeconds(5 * MIN)) == true
    /** The moment itself, when it is known to the minute: the reminder that is still on the screen then says that booking has begun. */
    private fun open(c: Calling, now: Instant) = if (!c.told || c.opened || c.opens == null || c.opens.length < 12) null else instant(c.opens)?.takeIf { now.epochSecond - it.epochSecond < 45 * MIN }
    private fun book(c: Calling, now: Instant) = if (c.told) null else call(c.opens)?.takeIf { now.epochSecond - it.epochSecond < 45 * MIN }
    /** The next time it speaks up, never in the quiet hours unless booking opens then. Null when it has nothing more to say. */
    fun next(c: Calling, now: Instant, quiet: Quiet): Instant? {
        val at = instant(c.at) ?: return null; val w = waits(c); val from = instant(c.last) ?: at
        val again = if (c.seen || c.rung >= w.size) null else Ahead.wake(if (c.rung == 0) at else from.plusSeconds(w[c.rung] - w[c.rung - 1]), quiet)
        // Missed because the phone was off, and now it is night: it waits for the morning.
        val then = again?.takeIf { it.epochSecond - at.epochSecond < 30 * HOUR }?.let { if (it.isAfter(now)) it else Ahead.wake(now, quiet) }
        return listOfNotNull(then, book(c, now), open(c, now)).minOrNull()
    }
    enum class Say { NEW, AGAIN, BOOKING, /** Without a sound. */ OPEN }
    /** What is due now, if anything. A moment that was missed by hours, because the phone was off, still counts; a booking that opened long ago does not. */
    fun due(c: Calling, now: Instant, quiet: Quiet): Say? { if (book(c, now)?.isAfter(now) == false) return Say.BOOKING; if (open(c, now)?.isAfter(now) == false) return Say.OPEN; val n = next(c.copy(told = true, opened = true), now, quiet) ?: return null; return if (n.isAfter(now)) null else if (c.rung == 0) Say.NEW else Say.AGAIN }
    fun done(c: Calling, s: Say, now: Instant) = if (s == Say.BOOKING) c.copy(told = true) else if (s == Say.OPEN) c.copy(opened = true) else c.copy(rung = c.rung + 1, last = now.toString())
    /** Nothing more will come of it. */
    fun over(c: Calling, now: Instant, quiet: Quiet): Boolean = next(c, now, quiet) == null
}
