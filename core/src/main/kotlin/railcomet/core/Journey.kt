package railcomet.core

import kotlinx.serialization.Serializable
import java.time.Instant
import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.cos

@Serializable data class Edge(val a: String, val b: String, val km: Double, val via: List<String> = emptyList(), val pts: List<List<Double>> = emptyList())
@Serializable data class Net(val nodes: Map<String, List<Double>> = emptyMap(), val edges: List<Edge> = emptyList())

/** A point on a route: how far along it is, and how far off the line the fix was. */
data class Snap(val km: Double, val off: Double)

/** One train's path over the real track, with the distance of every stop along it. */
class Route(val pts: List<DoubleArray>, val stops: List<Pair<String, Double>>) {
    val cum = DoubleArray(pts.size).also { for (i in 1 until pts.size) it[i] = it[i - 1] + Geo.km(pts[i - 1][0], pts[i - 1][1], pts[i][0], pts[i][1]) }
    val length get() = cum.lastOrNull() ?: 0.0
    fun km(code: String) = stops.firstOrNull { it.first == code }?.second
    fun at(km: Double): DoubleArray {
        val k = km.coerceIn(0.0, length); var i = cum.binarySearch(k).let { if (it < 0) -it - 2 else it }.coerceIn(0, maxOf(0, pts.size - 2))
        if (pts.size < 2) return pts.first(); val s = cum[i + 1] - cum[i]; val f = if (s <= 0) 0.0 else (k - cum[i]) / s
        return doubleArrayOf(pts[i][0] + (pts[i + 1][0] - pts[i][0]) * f, pts[i][1] + (pts[i + 1][1] - pts[i][1]) * f)
    }
    /** Nearest point on the line. [near] and [reach] keep a doubled-back line from jumping to the wrong side. */
    fun snap(lat: Double, lon: Double, near: Double? = null, reach: Double = 80.0): Snap {
        var best = Snap(0.0, Double.MAX_VALUE); val c = cos(lat * Math.PI / 180)
        for (i in 0 until pts.size - 1) {
            if (near != null && (cum[i + 1] < near - reach || cum[i] > near + reach)) continue
            val ax = (pts[i][1] - lon) * c; val ay = pts[i][0] - lat; val bx = (pts[i + 1][1] - lon) * c; val by = pts[i + 1][0] - lat
            val dx = bx - ax; val dy = by - ay; val l = dx * dx + dy * dy; val f = if (l == 0.0) 0.0 else (-(ax * dx + ay * dy) / l).coerceIn(0.0, 1.0)
            val x = ax + dx * f; val y = ay + dy * f; val d = Math.sqrt(x * x + y * y) * 111.195
            if (d < best.off) best = Snap(cum[i] + (cum[i + 1] - cum[i]) * f, d)
        }
        return best
    }
}

class Network(net: Net, private val stations: StationIndex) {
    private val adj = HashMap<String, MutableList<Pair<String, Edge>>>().apply { net.edges.forEach { e -> getOrPut(e.a) { mutableListOf() }.add(e.b to e); getOrPut(e.b) { mutableListOf() }.add(e.a to e) } }
    val edges = net.edges
    fun has(code: String) = code in adj
    private fun hop(a: String, b: String): List<DoubleArray>? {
        if (a !in adj || b !in adj) return null
        val dist = hashMapOf(a to 0.0); val back = HashMap<String, Pair<String, Edge>>(); val q = PriorityQueue<Pair<Double, String>>(compareBy { it.first }); q += 0.0 to a
        while (q.isNotEmpty()) {
            val (d, n) = q.poll(); if (n == b) break; if (d > (dist[n] ?: continue)) continue
            for ((m, e) in adj[n].orEmpty()) { val v = d + e.km; if (v < (dist[m] ?: Double.MAX_VALUE)) { dist[m] = v; back[m] = n to e; q += v to m } }
        }
        if (b !in back) return null
        val out = ArrayList<DoubleArray>(); var n = b
        while (n != a) { val (p, e) = back[n]!!; val s = e.pts.map { doubleArrayOf(it[0], it[1]) }.let { if (e.a == n) it else it.asReversed() }; out += s; n = p }
        return out.asReversed()
    }
    /** The path through all the stops. Where the map has a gap it is a straight line. */
    fun route(codes: List<String>): Route? {
        val pts = ArrayList<DoubleArray>(); val at = ArrayList<Pair<String, Int>>(); var prev: String? = null
        for (c in codes) {
            val s = stations[c] ?: continue
            if (prev != null) { val h = hop(prev, c); if (h != null && h.isNotEmpty()) pts += h else pts += doubleArrayOf(s.lat, s.lon) } else pts += doubleArrayOf(s.lat, s.lon)
            at += c to pts.lastIndex; prev = c
        }
        if (at.size < 2 || pts.size < 2) return null
        val r = Route(pts, emptyList()); return Route(pts, at.map { it.first to r.cum[it.second] })
    }
    private val roads = java.util.concurrent.ConcurrentHashMap<String, Double>()
    /** How long the track is between two stops. Remembered, because hundreds of trains use the same stretches. */
    private fun road(a: String, b: String): Double = roads.getOrPut("$a>$b") {
        val h = hop(a, b); val p = stations[a]!!; val q = stations[b]!!
        if (h == null || h.size < 2) Geo.km(p.lat, p.lon, q.lat, q.lon) else (1 until h.size).sumOf { Geo.km(h[it - 1][0], h[it - 1][1], h[it][0], h[it][1]) }
    }
    /** Fills in distances the timetable leaves out. Printed ones stay, and the map only shares out the gaps between them, so the order of the stops never breaks. */
    fun measured(t: Train): Train {
        if (t.stops.none { it.km == null }) return t
        val map = ArrayList<Double?>(); var far = 0.0; var last: String? = null
        for (x in t.stops) { if (stations[x.c] == null) { map += null; continue }; last?.let { far += road(it, x.c) }; last = x.c; map += far }
        if (map.count { it != null } < 2) return t; val fixed = t.stops.indices.filter { t.stops[it].km != null && map[it] != null }
        return t.copy(stops = t.stops.mapIndexed { i, s ->
            val x = map[i]; if (s.km != null || x == null) return@mapIndexed s; val p = fixed.lastOrNull { it < i }; val n = fixed.firstOrNull { it > i }
            val km = if (p != null && n != null && map[n]!! > map[p]!!) t.stops[p].km!! + (t.stops[n].km!! - t.stops[p].km!!) * (x - map[p]!!) / (map[n]!! - map[p]!!) else if (p != null) t.stops[p].km!! + (x - map[p]!!) else if (n != null) t.stops[n].km!! - (map[n]!! - x) else x
            s.copy(km = Math.round(km * 10) / 10.0)
        })
    }
}

@Serializable enum class Guide { GPS, TOWER, TIMETABLE }
data class Fix(val lat: Double, val lon: Double, val accuracy: Double, val at: Instant, val speed: Double? = null, val guide: Guide = Guide.GPS, /** False when it rests on one mast that somebody else has placed, perhaps years ago. */ val sure: Boolean = true)
/** What the journey screen and the alarm know right now. */
data class Where(val km: Double, val guide: Guide, val at: Instant, val speed: Double?, val offRoute: Boolean, val warn: String? = null)

/** Follows a train along its route from GPS, then phone masts, then the timetable, and rejects jumps. */
class Tracker(val route: Route, private val train: Train, private val start: Instant, var delayMin: Int = 0) {
    var gps: Where? = null; private set
    var tower: Where? = null; private set
    private var off = 0; var offRoute = false; private set
    var rejected = 0; private set
    private var doubt: Where? = null; private var agree = 0
    /** One mast alone may be listed in the wrong place. Masts met one after another that fit a moving train are believed. Returns whether [km] is one of them. */
    private fun fits(km: Double, f: Fix, need: Int): Boolean {
        val d = doubt; val step = d?.let { km - it.km }; if (step != null && abs(step) < .3) return false
        // The train only goes forward along its route; the few kilometres back are the size of a mast's reach.
        agree = if (d != null && step!! > -8 && step <= 180 * (f.at.epochSecond - d.at.epochSecond) / 3600.0 + 8) agree + 1 else 1; doubt = Where(km, f.guide, f.at, null, false); return agree >= need
    }

    fun add(f: Fix): Boolean {
        val last = listOfNotNull(gps, tower).maxByOrNull { it.at }
        if (last != null && f.at.isBefore(last.at)) return false
        // The longer the silence, the further along the line the train may be by now.
        val s = route.snap(f.lat, f.lon, last?.km?.takeIf { !offRoute }, 80.0 + (last?.let { (f.at.epochSecond - it.at.epochSecond) / 3600.0 * 180 } ?: 0.0))
            // A mast far from where another mast put the train may still be the one that is right.
            .let { if (f.guide == Guide.TOWER && last?.guide == Guide.TOWER && it.off > 12) route.snap(f.lat, f.lon) else it }
        if (f.guide == Guide.GPS) {
            if (f.accuracy > 1500) return false
            if (s.off > maxOf(2.5, f.accuracy / 1000 * 2)) { off++; if (off >= 3) offRoute = true; return false }
            off = 0; offRoute = false
        } else if (s.off > maxOf(12.0, f.accuracy / 1000 * 1.5)) { rejected++; return false }
        if (last != null) {
            val h = (f.at.epochSecond - last.at.epochSecond) / 3600.0; val slack = if (f.guide == Guide.TOWER) 8.0 else if (last.guide == Guide.TOWER) 15.0 else 1.5
            // No train here goes 180 km/h, so a bigger step is a wrong mast or a bad fix.
            if (abs(s.km - last.km) > 180 * h + slack) { rejected++; if (if (f.guide == Guide.TOWER) last.guide == Guide.GPS || !fits(s.km, f, 4) else rejected < 4) return false }
        } else if (!f.sure && !fits(s.km, f, 2)) return false
        rejected = 0; doubt = null; agree = 0
        val w = Where(s.km, f.guide, f.at, f.speed, false); if (f.guide == Guide.GPS) gps = w else tower = w
        observe(w); return true
    }
    /** A real position corrects the delay, so the timetable stays a good fallback. */
    private fun observe(w: Where) { val m = minuteAt(w.km) ?: return; val now = (w.at.epochSecond - start.epochSecond) / 60.0; val d = (now - m).toInt(); if (d in -30..1440) delayMin = d }

    private val marks: List<Pair<Double, Double>> = train.stops.mapNotNull { s -> val k = route.km(s.c); if (k == null) null else listOfNotNull(s.arr?.let { k to it.toDouble() }, s.at?.takeIf { it != s.arr }?.let { k to it.toDouble() }) }.flatten()
    /** Scheduled minute (from the starting day's midnight) at a distance along the route. */
    fun minuteAt(km: Double): Double? { if (marks.size < 2) return null; val i = marks.indexOfLast { it.first <= km }.coerceIn(0, marks.size - 2); val (a, ta) = marks[i]; val (b, tb) = marks[i + 1]; return if (b <= a) ta else ta + (tb - ta) * ((km - a) / (b - a)).coerceIn(0.0, 1.0) }
    private fun kmAt(min: Double): Double { if (marks.isEmpty()) return 0.0; val i = marks.indexOfLast { it.second <= min }; if (i < 0) return marks.first().first; if (i >= marks.lastIndex) return marks.last().first; val (a, ta) = marks[i]; val (b, tb) = marks[i + 1]; return if (tb <= ta) a else a + (b - a) * ((min - ta) / (tb - ta)) }

    fun now(at: Instant): Where {
        val g = gps; val c = tower
        val warn = if (offRoute) t("Your position does not match this train's route. Is this your train?", "உங்கள் இடம் இந்த ரயிலின் பாதையுடன் பொருந்தவில்லை. இது உங்கள் ரயிலா?") else null
        // Move on a little from the last fix at the speed the timetable expects.
        fun ahead(w: Where): Double { val m = minuteAt(w.km) ?: return w.km; return maxOf(w.km, kmAt(m + (at.epochSecond - w.at.epochSecond) / 60.0)) }
        if (g != null && at.epochSecond - g.at.epochSecond <= 120) return g.copy(km = if (at == g.at) g.km else ahead(g), offRoute = offRoute, warn = warn)
        if (c != null && at.epochSecond - c.at.epochSecond <= 420) return c.copy(km = ahead(c), offRoute = offRoute, warn = warn)
        val last = listOfNotNull(g, c).maxByOrNull { it.at }
        val min = (at.epochSecond - start.epochSecond) / 60.0 - delayMin
        val km = maxOf(kmAt(min), last?.km ?: 0.0)
        return Where(km, Guide.TIMETABLE, last?.at ?: at, null, offRoute, warn ?: t("No signal. Using the timetable, so the alarm rings early.", "சிக்னல் இல்லை. அட்டவணையைப் பயன்படுத்துவதால் அலாரம் முன்கூட்டியே ஒலிக்கும்."))
    }
    fun eta(code: String): Instant? = train.stop(code)?.arr?.let { start.plusSeconds((it + delayMin) * 60L) }
}

@Serializable data class AlarmPlan(val stop: String, val km: Double = 30.0, val minutes: Int = 25, val on: Boolean = true)
data class AlarmCheck(val ring: Boolean, val kmLeft: Double, val minLeft: Double, val guide: Guide, val why: String, val nextLook: Long)

/** Rings at the chosen distance or the chosen time before the stop, whichever comes first, and earlier when it is less sure. */
object WakeRule {
    fun check(tr: Tracker, plan: AlarmPlan, now: Instant): AlarmCheck {
        val w = tr.now(now); val end = tr.route.km(plan.stop) ?: tr.route.length; val left = (end - w.km).coerceAtLeast(0.0)
        val eta = tr.eta(plan.stop); val byClock = eta?.let { (it.epochSecond - now.epochSecond) / 60.0 }
        val byRoad = tr.minuteAt(end)?.let { e -> tr.minuteAt(w.km)?.let { e - it } }
        val speed = w.speed?.takeIf { it > 5 }?.let { left / (it * 3.6) * 60 }
        val min = when (w.guide) { Guide.GPS -> listOfNotNull(byRoad, speed).minOrNull(); Guide.TOWER -> listOfNotNull(byRoad, byClock).minOrNull(); Guide.TIMETABLE -> byClock } ?: Double.MAX_VALUE
        // Phone masts can be a few km out. The clock alone can be worse, so it gets a bigger margin.
        val extraKm = when (w.guide) { Guide.GPS -> 0.0; Guide.TOWER -> 5.0; Guide.TIMETABLE -> 10.0 }
        val extraMin = when (w.guide) { Guide.GPS -> 0; Guide.TOWER -> 5; Guide.TIMETABLE -> 15 }
        val ring = plan.on && (left <= plan.km + extraKm || min <= plan.minutes + extraMin)
        val why = when (w.guide) { Guide.GPS -> t("Found by GPS", "GPS மூலம்"); Guide.TOWER -> t("Found by phone masts, so it may be early", "செல்பேசி கோபுரங்கள் மூலம், சற்று முன்னதாக இருக்கலாம்"); Guide.TIMETABLE -> t("From the timetable, so it may be early", "அட்டவணைப்படி, சற்று முன்னதாக இருக்கலாம்") }
        val spare = minOf(min - plan.minutes - extraMin, (left - plan.km - extraKm) / 130 * 60)
        return AlarmCheck(ring, left, min, w.guide, why, if (spare > 60) 300 else if (spare > 20) 120 else 30)
    }
}

/** Phone masts: which ones this phone has met before, and where. Unknown masts are ignored. */
@Serializable data class Mast(val id: String, val lat: Double, val lon: Double, val n: Int = 1, val range: Double = 3000.0, val src: String = "own", val seen: Long = 0)
object Masts {
    fun key(radio: String, mcc: Int, mnc: Int, area: Int, cell: Long) = "$radio-$mcc-$mnc-$area-$cell"
    /** Learns a mast from a good GPS fix. A mast that moved far away starts again. */
    fun learn(old: Mast?, id: String, lat: Double, lon: Double, now: Long): Mast {
        if (old == null || Geo.km(old.lat, old.lon, lat, lon) > 25) return Mast(id, lat, lon, 1, 3000.0, "own", now)
        val k = minOf(old.n, 30); val a = (old.lat * k + lat) / (k + 1); val b = (old.lon * k + lon) / (k + 1)
        return old.copy(lat = a, lon = b, n = old.n + 1, range = maxOf(old.range, Geo.km(a, b, lat, lon) * 1000), seen = now)
    }
    /** Where the phone probably is, from the masts it can hear. */
    fun fix(heard: List<Mast>, at: Instant): Fix? {
        if (heard.isEmpty()) return null
        val mid = heard.minByOrNull { m -> heard.sumOf { Geo.km(m.lat, m.lon, it.lat, it.lon) } }!!; val ok = heard.filter { Geo.km(mid.lat, mid.lon, it.lat, it.lon) < 30 }
        val w = ok.map { 1 / maxOf(500.0, it.range) }; val s = w.sum()
        return Fix(ok.indices.sumOf { ok[it].lat * w[it] } / s, ok.indices.sumOf { ok[it].lon * w[it] } / s, ok.minOf { it.range }, at, null, Guide.TOWER, ok.size > 1 || ok[0].src == "own")
    }
}
/** The masts near the app's railway lines, made once by data/build_masts.py and shipped inside the app. 13 bytes each, sorted, so one is found in a few steps. */
class MastBook(private val b: ByteArray) {
    val size = if (b.size < 10 || b.copyOf(6).toString(Charsets.US_ASCII) != "MASTS1") 0 else num(6, 4).toInt().coerceIn(0, (b.size - 10) / ROW)
    private fun num(at: Int, n: Int): Long { var v = 0L; for (i in 0 until n) v = (v shl 8) or (b[at + i].toLong() and 0xff); return v }
    fun find(id: String): Mast? {
        val k = mark(site(id)); var lo = 0; var hi = size - 1
        while (lo <= hi) { val m = (lo + hi) ushr 1; val at = 10 + m * ROW; val v = num(at, 6); if (v < k) lo = m + 1 else if (v > k) hi = m - 1 else return Mast(id, num(at + 6, 3) * 60.0 / STEP, 60 + num(at + 9, 3) * 60.0 / STEP, 1, num(at + 12, 1) * 250.0, "mozilla") }
        return null
    }
    companion object { private const val ROW = 13; private const val STEP = (1 shl 24).toDouble()
        /** On 4G the first part of a cell's number names the mast, and the list knows the mast rather than each of its cells. */
        fun site(id: String): String { val f = id.split('-'); return if (f.size == 5 && f[0] == "LTE") "LTE-${f[1]}-${f[2]}-${(f[4].toLongOrNull() ?: 0) shr 8}" else id }
        /** FNV-1a, the low 48 bits: the same few lines in Kotlin and in Python. */
        fun mark(id: String): Long { var h = -0x340d631b7bdddcdbL; for (c in id.toByteArray()) h = (h xor (c.toLong() and 0xff)) * 0x100000001b3L; return h and 0xffffffffffffL } }
}
