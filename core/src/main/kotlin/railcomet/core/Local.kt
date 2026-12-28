package railcomet.core

import kotlinx.serialization.Serializable
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/** One local train between two stations of a line, as a service listed it. Minutes after midnight. */
@Serializable data class LocalRun(val no: String, val name: String = "", val dep: Int? = null, val arr: Int? = null, val days: String? = null)
/** Every local train between two stations, on weekdays or on Sundays. */
@Serializable data class LocalPair(val from: String, val to: String, val sunday: Boolean = false, val at: String, val source: Source, val trains: List<LocalRun> = emptyList())
/** The local timetable as the server hands it out, ready made. Nobody has to set anything up. */
@Serializable data class LocalBook(val version: String? = null, val pairs: List<LocalPair>? = null)

/** What OpenStreetMap shows at a local station. Something that is missing here may still be there. */
@Serializable data class Facility(val platforms: Int? = null, val over: Boolean = false, val under: Boolean = false, val lift: Boolean = false, val escalator: Boolean = false, val toilets: Boolean = false, val water: Boolean = false, val parking: Boolean = false, val metro: String? = null, val bus: List<String> = emptyList())

/** One local train at one station. [about]: this time was worked out from the times at the stations before and after. [fast]: it may run through. */
data class Calls(val service: CityService, val stop: CityStop, val at: Int, val end: String, val reach: Int?, val sure: Boolean)

/** Turns the lists between the bigger stations into one timetable for every station on the way. */
object Suburb {
    /** Trains from Chennai Beach join the west and north lines by way of Royapuram, and never see Central. */
    val BEACH = listOf("MSB", "RPM", "WST")
    private fun paths(l: CityLine): List<List<String>> = when (l.id) {
        "west" -> listOf(l.stations, BEACH + l.stations.drop(l.stations.indexOf("VJM").coerceAtLeast(0)))
        "north" -> listOf(l.stations, BEACH + l.stations.drop(l.stations.indexOf("KOK").coerceAtLeast(0)))
        else -> listOf(l.stations) }
    /** A stop costs a local train about as much time as this much more way. */
    private const val STOP = .75
    private const val WEEK = "1111110"; private const val SUN = "0000001"
    private fun both(a: String?, b: String) = if (a == null || a.length != 7) b else String(CharArray(7) { if (a[it] == '1' && b[it] == '1') '1' else '0' })

    fun services(book: LocalBook, city: City, all: StationIndex): List<CityService> {
        val out = ArrayList<CityService>()
        for ((sunday, pairs) in book.pairs.orEmpty().groupBy { it.sunday }) {
            // Times after midnight stay after midnight: 24:10 follows 23:50.
            val seen = LinkedHashMap<String, MutableMap<String, Int>>(); val days = HashMap<String, String?>()
            // Arrivals first, then departures: where one list ends and the next begins, the time the train leaves is the one that counts.
            for (leaves in listOf(false, true)) for (p in pairs) for (r in p.trains) { val d = r.dep ?: continue; val a = r.arr ?: continue; if (!local(r.no) || a <= d || a - d > 240) continue; seen.getOrPut(r.no) { LinkedHashMap() }.let { m -> if (leaves) put(m, p.from, d) else put(m, p.to, a) }; days[r.no] = r.days }
            for ((no, m0) in seen) { /* No local train is under way for half a day, so an early time beside a late one belongs to the next day. */ val m = if (m0.values.max() - m0.values.min() > 720) m0.mapValues { (_, t) -> if (t < 720) t + 1440 else t } else m0; val on = both(days[no], if (sunday) SUN else WEEK); if ('1' !in on) continue; build(no, m, on, city, all)?.let { out += it } }
        }
        return out.groupBy { listOf(it.no, it.line, it.stops) }.values.map { l -> if (l.size == 1) l[0] else l[0].copy(days = String(CharArray(7) { i -> if (l.any { it.days[i] == '1' }) '1' else '0' })) }
    }
    /** Chennai's local trains have numbers of their own. Long-distance trains on the same track are not for local tickets. */
    fun local(no: String) = no.length == 5 && no[0] == '4' && (no[1] in '0'..'3' || no[1] == '9')
    private fun put(m: MutableMap<String, Int>, c: String, t: Int) { val old = m[c]; m[c] = when { old == null -> t; abs(t + 1440 - old) < 240 -> t + 1440; else -> t } }
    private fun build(no: String, m: Map<String, Int>, on: String, city: City, all: StationIndex): CityService? {
        val (line, path) = city.lines.flatMap { l -> paths(l).map { l to it } }.filter { (_, p) -> m.keys.all { it in p } }.minByOrNull { it.second.size } ?: return null
        val known = m.entries.sortedBy { it.value }; val way = path.indexOf(known.last().key) - path.indexOf(known.first().key); if (way == 0) return null; val p = if (way > 0) path else path.reversed()
        val at = known.map { p.indexOf(it.key) to it.value }; if (at.zipWithNext().any { (a, b) -> b.first <= a.first || b.second <= a.second }) return null
        val stops = ArrayList<CityStop>(); stops += CityStop(p[at[0].first], at[0].second); var fast = false
        for ((a, b) in at.zipWithNext()) {
            val part = p.subList(a.first, b.first + 1); val km = part.zipWithNext { x, y -> val s = all[x]; val e = all[y]; if (s == null || e == null) 1.5 else Geo.km(s.lat, s.lon, e.lat, e.lon) * 1.05 }; val cost = km.map { it + STOP }; val whole = cost.sum(); val took = b.second - a.second
            // A train that stops everywhere needs at least this long. A quicker one leaves some stations out, and no list says which.
            val quick = took < km.sum() / 42 * 60 + (part.size - 2) * .42; fast = fast || quick; var run = 0.0
            for (i in 1 until part.lastIndex) { run += cost[i - 1]; stops += CityStop(part[i], a.second + (took * run / whole).roundToInt(), true, quick) }
            stops += CityStop(p[b.first], b.second)
        }
        return CityService(no, line.id, on, stops = stops, fast = fast)
    }

    /** Local trains at a station within the next minutes, or between two stations. [d] is the day the clock shows; a train that left before midnight still counts. */
    fun calls(l: List<CityService>, from: String, to: String?, d: LocalDate, now: Int, till: Int = 1620): List<Calls> = listOf(0 to d, 1440 to d.minusDays(1)).flatMap { (late, day) -> l.mapNotNull { s ->
        if (s.days.getOrNull(day.dayOfWeek.value - 1) != '1') return@mapNotNull null; val i = s.stops.indexOfFirst { it.c == from }; val x = s.stops.getOrNull(i) ?: return@mapNotNull null; val m = (x.t ?: return@mapNotNull null) - late; if (m < now || m > till || i == s.stops.lastIndex) return@mapNotNull null
        val j = if (to == null) s.stops.lastIndex else s.stops.indexOfFirst { it.c == to }; if (j <= i) null else Calls(s, x, m, s.stops.last().c, if (to == null) null else s.stops[j].t?.minus(late), !x.fast && (to == null || !s.stops[j].fast)) } }.sortedWith(compareBy({ it.at }, { it.service.no }))
    /** The first and the last train of a day. */
    fun ends(l: List<CityService>, from: String, to: String?, d: LocalDate): Pair<Calls, Calls>? = calls(l, from, to, d, 180, 1620).filter { it.sure }.let { if (it.isEmpty()) null else it.first() to it.last() }
    /** The way between two local stations in kilometres, also with a change of line. Null when the lines do not join them. */
    fun km(city: City, all: StationIndex, a: String, b: String): Double? {
        val next = HashMap<String, MutableMap<String, Double>>(); for (p in city.lines.flatMap(::paths)) for ((x, y) in p.zipWithNext()) { val s = all[x] ?: continue; val e = all[y] ?: continue; val d = Geo.km(s.lat, s.lon, e.lat, e.lon) * 1.05; next.getOrPut(x) { HashMap() }[y] = d; next.getOrPut(y) { HashMap() }[x] = d }
        val far = hashMapOf(a to 0.0); val done = HashSet<String>()
        while (true) { val c = far.filterKeys { it !in done }.minByOrNull { it.value } ?: return null; if (c.key == b) return c.value; done += c.key; for ((n, d) in next[c.key].orEmpty()) if (c.value + d < (far[n] ?: Double.MAX_VALUE)) far[n] = c.value + d }
    }
    /** The local station somebody means who names a big one: the local trains of Chennai Central leave from a building and a code of their own. */
    fun own(city: City, c: String): String? = (if (c == "MAS") "MASS" else c).takeIf { x -> city.lines.any { x in it.stations } }
    /** When the oldest list in the book was read. */
    fun age(b: LocalBook): String? = b.pairs.orEmpty().minOfOrNull { it.at }
}

/** Fares for local trains, from the tables the Railway Board prints in Trains at a Glance 2026 (in force since 1 July 2025; the revision of 26 December 2025 left local and season tickets as they were). */
object Fares {
    const val SOURCE = "Trains at a Glance 2026, fares section"; const val LAST = 75
    // One figure for every five kilometres: 1-5, 6-10, ... 71-75. The goods and services tax is not in the first class and AC figures of the book.
    private val second = intArrayOf(5, 5, 5, 5, 10, 10, 10, 10, 10, 15, 15, 15, 15, 15, 20)
    private val first = intArrayOf(23, 23, 32, 50, 50, 72, 72, 77, 77, 81, 85, 89, 90, 94, 102)
    private val ac = intArrayOf(29, 29, 37, 56, 56, 80, 80, 85, 85, 90, 94, 99, 99, 104, 113)
    private val month = intArrayOf(100, 100, 100, 100, 185, 185, 185, 185, 185, 270, 270, 270, 270, 270, 355)
    private val monthFirst = intArrayOf(325, 325, 405, 480, 565, 575, 655, 725, 805, 880, 960, 1035, 1045, 1125, 1205)
    private val monthAc = intArrayOf(590, 590, 780, 1200, 1210, 1620, 1630, 1720, 1730, 1890, 1940, 2010, 2020, 2180, 2310)
    data class Fare(val second: Int, val first: Int, val ac: Int, val month: Int, val monthFirst: Int, val monthAc: Int, val quarter: Int, val quarterFirst: Int)
    private fun five(x: Double) = (ceil(x / 5 - 1e-6) * 5).toInt()
    /** Tax of 5 percent, then up to the next five rupees. */
    private fun taxed(x: Int) = five(x * 1.05)
    fun slab(km: Double) = ((ceil(km).toInt().coerceAtLeast(1) - 1) / 5)
    private fun of(i: Int): Fare? = if (i !in second.indices) null else Fare(second[i], taxed(first[i]), taxed(ac[i]), month[i], taxed(monthFirst[i]), taxed(monthAc[i]), five(month[i] * 2.7), taxed(five(monthFirst[i] * 2.7)))
    /** The way is measured on the map and the railway counts its own kilometres. Close to the edge of a step both answers are given. */
    fun of(km: Double): List<Fare> = listOf((km - .7).coerceAtLeast(.1), km + .7).map(::slab).distinct().mapNotNull(::of).distinct()
}
