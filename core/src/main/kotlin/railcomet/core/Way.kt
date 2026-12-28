package railcomet.core

import kotlinx.serialization.Serializable
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** Chennai's buses as an open copy of April 2026 had them. A route is its name, its stops, the first and the last bus, how many run in a day and how long one takes. */
@Serializable data class BusFile(val date: String, val stops: List<String> = emptyList(), val routes: List<List<kotlinx.serialization.json.JsonPrimitive>> = emptyList())
enum class Mode { WALK, LOCAL, METRO, BUS }
/** Where a way can start, end or change. */
data class Spot2(val id: String, val name: String, val ta: String?, val lat: Double, val lon: Double, val mode: Mode)
/** One part of a way. Times are minutes after midnight. [sure]: the time stands in a timetable; otherwise it is an estimate. */
data class Leg2(val mode: Mode, val from: Spot2, val to: Spot2, val dep: Int, val arr: Int, val name: String? = null, val stops: Int = 0, val wait: Int = 0, val sure: Boolean = false, val end: String? = null)
data class WayFound(val legs: List<Leg2>) { val dep get() = legs.first().dep; val arr get() = legs.last().arr; val rides get() = legs.filter { it.mode != Mode.WALK }; val changes get() = (rides.size - 1).coerceAtLeast(0); val walk get() = legs.filter { it.mode == Mode.WALK }.sumOf { it.arr - it.dep } }

/** Finds ways through the city by local train, metro, bus and on foot. */
class WayFinder(private val city: City, private val metro: City, bus: BusFile?, private val all: StationIndex, services: List<CityService>) {
    /** A line that comes every so often: its stops, the minutes from its first stop to each, and how long somebody waits on average. */
    private class Run(val mode: Mode, val name: String, val stops: IntArray, val mins: IntArray, val first: Int, val last: Int, val wait: Int)
    private class Timed(val s: CityService, val stops: IntArray, val times: IntArray)
    val spots = ArrayList<Spot2>(); private val byId = HashMap<String, Int>(); private val runs = ArrayList<Run>(); private val timed = ArrayList<Timed>()
    private val grid = HashMap<Long, MutableList<Int>>(); private val feet = HashMap<Int, List<Pair<Int, Int>>>()
    private fun cell(lat: Double, lon: Double) = floor(lat / CELL).toLong() * 100_000 + floor(lon / CELL).toLong()
    private fun add(s: Spot2): Int = byId.getOrPut(s.id) { spots += s; grid.getOrPut(cell(s.lat, s.lon)) { ArrayList() } += spots.lastIndex; spots.lastIndex }
    private fun gap(a: Spot2, b: Spot2) = Geo.km(a.lat, a.lon, b.lat, b.lon)
    /** Trains and the metro go at about this pace, stops included. */
    private fun line(mode: Mode, name: String, stops: List<Int>, kmh: Int, first: Int, last: Int, wait: Int) { if (stops.size < 2) return; var km = 0.0; val m = IntArray(stops.size); for (i in 1 until stops.size) { km += gap(spots[stops[i - 1]], spots[stops[i]]) * 1.1; m[i] = ceil(km / kmh * 60).toInt() }
        runs += Run(mode, name, stops.toIntArray(), m, first, last, wait); runs += Run(mode, name, stops.reversed().toIntArray(), IntArray(m.size) { m.last() - m[m.size - 1 - it] }, first, last, wait) }
    init {
        fun local(c: String): Int? = all[c]?.let { add(Spot2(c, it.name, it.ta, it.lat, it.lon, Mode.LOCAL)) }
        // Without a timetable a line is still a way, only its times are estimates.
        val told = services.filter { !it.fast }.map { it.line }.toSet(); for (l in city.lines) { val s = l.stations.mapNotNull(::local); if (l.id !in told) line(Mode.LOCAL, l.id, s, 30, 255, 1380, 10) }
        for (s in services) { val k = s.stops.filter { it.t != null && !it.fast }; val at = k.map { local(it.c) }; if (k.size > 1 && at.all { it != null }) timed += Timed(s, IntArray(k.size) { at[it]!! }, IntArray(k.size) { k[it].t!! }) }
        val own = metro.stations.associateBy { it.code }; for (l in metro.lines) line(Mode.METRO, l.id, l.stations.mapNotNull { c -> own[c]?.let { add(Spot2(c, it.name, it.ta, it.lat, it.lon, Mode.METRO)) } }, 33, 300, 1370, 5)
        if (bus != null) { val at = bus.stops.mapIndexed { i, s -> s.split('|').let { add(Spot2("B$i", it[0], null, it[1].toDouble(), it[2].toDouble(), Mode.BUS)) } }
            for (r in bus.routes) { val s = r[1].content.split(' ').map { at[it.toInt()] }.toIntArray(); val first = r[2].content.toInt(); val last = r[3].content.toInt(); val n = r[4].content.toInt(); val took = r[5].content.toInt(); val d = DoubleArray(s.size); for (i in 1 until s.size) d[i] = d[i - 1] + gap(spots[s[i - 1]], spots[s[i]]) + .1
                runs += Run(Mode.BUS, r[0].content, s, IntArray(s.size) { (d[it] / d.last() * took).roundToInt() }, first, last, ((last - first) / n / 2).coerceIn(3, 45)) } }
    }
    /** Stops within a short walk, and the minutes it takes. */
    private fun near(lat: Double, lon: Double, most: Double): List<Pair<Int, Int>> { val r = ceil(most / 111 / CELL).toInt(); val y = floor(lat / CELL).toLong(); val x = floor(lon / CELL).toLong(); return (-r..r).flatMap { a -> (-r..r).flatMap { b -> grid[(y + a) * 100_000 + x + b].orEmpty() } }.mapNotNull { i -> val s = spots[i]; val km = Geo.km(lat, lon, s.lat, s.lon); if (km > most) null else i to walk(km) } }
    private fun walk(km: Double) = ceil(km * 1.3 / 4.5 * 60).toInt()
    private fun feet(i: Int) = feet.getOrPut(i) { near(spots[i].lat, spots[i].lon, .6).filter { it.first != i }.map { it.first to it.second + 1 } }

    /** Names that fit what was typed: stations and the metro first, then bus stops. */
    fun find(q: String, limit: Int = 8): List<Spot2> { val n = q.trim(); if (n.length < 2) return emptyList(); return spots.mapNotNull { s -> (Fuzzy.score(n, s.name) ?: s.ta?.let { Fuzzy.score(n, it) } ?: if (s.id.equals(n, true)) 0 else null)?.let { it to s } }.sortedWith(compareBy({ it.first }, { it.second.mode == Mode.BUS }, { it.second.name.length })).map { it.second }.distinctBy { it.name.lowercase() to it.mode }.take(limit) }
    fun at(lat: Double, lon: Double, name: String) = Spot2("@", name, null, lat, lon, Mode.WALK)

    private class Step(val round: Int, val at: Int, val arr: Int, val from: Step?, val leg: Leg2?)
    /** The quickest way, the way with the fewest changes, and the quickest without a bus, as far as they differ. [day]: 1 for Monday to 7. */
    fun ways(a: Spot2, b: Spot2, day: Int, now: Int): List<WayFound> {
        if (gap(a, b) < .05) return emptyList(); val foot = gap(a, b).let { if (it <= 1.6) WayFound(listOf(Leg2(Mode.WALK, a, b, now, now + walk(it)))) else null }
        val l = search(a, b, day, now, true) + search(a, b, day, now, false); val best = l.minOfOrNull { it.arr } ?: return listOfNotNull(foot)
        // A way that is much slower than the best helps nobody.
        return (listOfNotNull(foot) + l).filter { it === foot || it.arr - now <= (best - now) * 1.7 + 12 }.sortedWith(compareBy({ it.arr }, { it.rides.size })).distinctBy { w -> w.rides.map { Triple(it.mode, it.from.id, it.to.id) } }.let { s -> s.filterIndexed { i, w -> s.take(i).none { it.changes <= w.changes && it.walk <= w.walk && (it.rides.any { x -> x.mode == Mode.BUS } == w.rides.any { x -> x.mode == Mode.BUS }) } } }.take(3)
    }
    private fun search(a: Spot2, b: Spot2, day: Int, now: Int, bus: Boolean): List<WayFound> {
        val best = IntArray(spots.size) { FAR }; var last = HashMap<Int, Step>(); val goal = HashMap<Int, Int>(); byId[b.id]?.let { goal[it] = 0 }; near(b.lat, b.lon, 1.0).forEach { (i, m) -> goal.merge(i, m, ::minOf) }
        fun reach(m: HashMap<Int, Step>, s: Step) { if (s.arr < best[s.at]) { best[s.at] = s.arr; m[s.at] = s } }
        byId[a.id]?.let { reach(last, Step(0, it, now, null, null)) }; near(a.lat, a.lon, 1.0).forEach { (i, m) -> reach(last, Step(0, i, now + m, null, Leg2(Mode.WALK, a, spots[i], now, now + m))) }
        val out = ArrayList<WayFound>(); var top = FAR
        for (round in 1..4) {
            val next = HashMap<Int, Step>()
            for (r in runs) { if (r.mode == Mode.BUS && !bus) continue; var on: Step? = null; var i0 = 0; var dep = 0
                for (i in r.stops.indices) { val v = r.stops[i]
                    if (on != null) { val t = dep + r.mins[i] - r.mins[i0]; if (t < best[v] && t < top) reach(next, Step(round, v, t, on, Leg2(r.mode, spots[r.stops[i0]], spots[v], dep, t, r.name, i - i0, dep - on.arr, false, spots[r.stops.last()].name))) }
                    val s = last[v] ?: continue; val open = r.first + r.mins[i]; if (s.arr > r.last + r.mins[i]) continue; val d = maxOf(s.arr + r.wait, open); if (on == null || d - r.mins[i] < dep - r.mins[i0]) { on = s; i0 = i; dep = d } } }
            for (x in timed) { if (x.s.days.getOrNull(day - 1) != '1') continue; var on: Step? = null; var i0 = 0
                for (i in x.stops.indices) { val v = x.stops[i]; val t = x.times[i]; if (on != null && t < best[v] && t < top) reach(next, Step(round, v, t, on, Leg2(Mode.LOCAL, spots[x.stops[i0]], spots[v], x.times[i0], t, x.s.line, i - i0, x.times[i0] - on.arr, true, spots[x.stops.last()].name))); if (on == null) { val s = last[v]; if (s != null && s.arr + 2 <= t) { on = s; i0 = i } } } }
            next.values.toList().filter { it.leg?.mode != Mode.WALK }.forEach { s -> for ((i, m) in feet(s.at)) if (s.arr + m < top) reach(next, Step(round, i, s.arr + m, s, Leg2(Mode.WALK, spots[s.at], spots[i], s.arr, s.arr + m))) }
            next.values.filter { it.leg?.mode != Mode.WALK }.mapNotNull { s -> goal[s.at]?.let { s to s.arr + it } }.minByOrNull { it.second }?.let { (s, t) -> if (t < top) { top = t; val legs = ArrayList<Leg2>(); var k: Step? = s; while (k != null) { k.leg?.let(legs::add); k = k.from }; legs.reverse(); if (goal[s.at]!! > 0) legs += Leg2(Mode.WALK, spots[s.at], b, s.arr, t); out += WayFound(settle(legs, now)) } }
            if (next.isEmpty()) break; last = next
        }
        return out
    }
    /** Nobody leaves early only to wait longer on the platform. */
    private fun settle(l: List<Leg2>, now: Int): List<Leg2> { val a = l.first(); val b = l.getOrNull(1); if (a.mode != Mode.WALK || b == null || !b.sure) return l; val late = b.wait - 4; return if (late <= 0) l else listOf(a.copy(dep = a.dep + late, arr = a.arr + late), b.copy(wait = 4)) + l.drop(2) }
    companion object { private const val CELL = .005; private const val FAR = 100_000 }
}
