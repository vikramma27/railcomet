package io.github.vikramma27.railcomet.ui

import androidx.compose.runtime.mutableStateMapOf
import io.github.vikramma27.railcomet.data.Got
import io.github.vikramma27.railcomet.data.Ok
import io.github.vikramma27.railcomet.data.Repo
import io.github.vikramma27.railcomet.data.Trip
import io.github.vikramma27.railcomet.gl.*
import io.github.vikramma27.railcomet.trip.Journeys
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import railcomet.core.*
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

/** Answers the screens have asked for, shared so that the map and the lists show the same thing. */
object Seen {
    val legs = mutableStateMapOf<String, Got<Legs>>(); val boards = mutableStateMapOf<String, Got<Board>>(); val coaches = mutableStateMapOf<String, Got<Rake>>()
    fun key(a: String, b: String, d: LocalDate) = "$a|$b|$d"
    suspend fun ride(a: String, b: String, d: LocalDate) { val k = key(a, b, d); val r = Repo.between(a, b, d); if (r is Ok || legs[k] !is Ok) legs[k] = r }
    suspend fun board(c: String) { val r = Repo.board(c); if (r is Ok || boards[c] !is Ok) boards[c] = r }
    suspend fun coach(no: String) { val r = Repo.coach(no); if (r is Ok || coaches[no] !is Ok) coaches[no] = r }
    fun rides(a: String, b: String, d: LocalDate): List<Repo.Ride> = (legs[key(a, b, d)] as? Ok)?.kept?.data?.let { Repo.rides(it, d) } ?: emptyList()
    fun clear() { legs.clear(); boards.clear(); coaches.clear() }
}

/** Points the camera. Each screen is one shot of the same scene, and moving between screens moves the camera. */
class Director(private val ui: Ui, private val stage: Stage) {
    private val paths = ConcurrentHashMap<String, ScenePath>()
    private fun path(codes: List<String>): ScenePath? { val k = codes.joinToString("|"); paths[k]?.let { return it }; val r = Repo.route(codes) ?: return null; return ScenePath(r).also { paths[k] = it } }
    private val dayMap get() = clockMin() in 370..1019
    fun clockMin(): Int { val m = Repo.now().ist().let { it.hour * 60 + it.minute }; return when (Repo.settings.value.theme) { "day" -> if (m in 420..960) m else 870; "night" -> if (m >= 1140 || m < 330) m else 1220; else -> m } }

    private fun comet(x: Train, s: Status, main: Boolean = false, star: Boolean = false): Comet? {
        val codes = x.stops.map { it.c }; val p = path(codes) ?: return null; val r = Repo.route(codes)!!; val off = s.phase == Phase.OFF; val tone = if (s.tone == Tone.NONE && s.phase != Phase.ON) Tone.OK else s.tone
        return Comet(x.no, p, Repo.roadKm(x, r, s.km), mapColor(if (off) Tone.BAD else tone, dayMap), main, star, s.phase == Phase.ON && !s.real, off, off, s.phase != Phase.ON)
    }
    /** Trains on their way right now, among those the owner watches. */
    fun running(): List<Pair<Train, Status>> {
        val now = ui.now; val today = now.ist().toLocalDate(); val out = LinkedHashMap<String, Pair<Train, Status>>()
        for (w in Repo.watches.value) if (w.type == WatchType.ROUTE && !w.muted && w.from != null && w.to != null) for (d in listOf(today, today.minusDays(1))) for (r in Seen.rides(w.from!!, w.to!!, d)) { val s = Repo.statusOf(r.train, r.start, now); if (s.phase == Phase.ON) out.putIfAbsent(r.train.no, r.train to s) }
        for (w in Repo.watches.value) if (w.type == WatchType.TRAIN) Repo.tt.train(w.train)?.let { x -> val s = Repo.statusOf(x, null, now); if (s.phase == Phase.ON) out.putIfAbsent(x.no, x to s) }
        return out.values.toList()
    }
    private fun day(s: String?): LocalDate? = s?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    private fun tags(codes: Collection<String>, hot: String?, hi: Float, lo: Float) = stage.tags(codes.distinct().mapNotNull { c -> Repo.stations[c]?.let { Tag(it.label.replace("Chennai Egmore", "Chennai").replace(" Junction", ""), it.lat, it.lon, c == hot) } }.sortedByDescending { it.hot }, hi, lo)
    private val big = listOf("MS", "MDU", "TPJ", "SBC", "CBE", "TEN", "VM", "SA", "RMM", "NCJ", "PDY")
    private fun calm() { stage.pillars(emptyList()); stage.dome(null); stage.beams("", 0); stage.alarm(0f) }

    suspend fun show(pg: Page, hi: Float, lo: Float, focus: String? = null) = withContext(Dispatchers.Default) {
        stage.clock(clockMin()); val now = ui.now; if (!pg.p.world) stage.platform(null)
        when (pg.p) {
            P.HOME -> { calm(); val m = Repo.mine(now); val l = running(); val main = m?.let { x -> Repo.tt.train(x.train, x.start) }?.let { it to Repo.statusOf(it, m.start, now) }
                stage.trains(listOfNotNull(main?.let { comet(it.first, it.second, true, true) }) + l.filter { it.first.no != main?.first?.no }.mapNotNull { comet(it.first, it.second, main == null) }); stage.look(Look(11.2, 79.05, 14.2f, 36f, 22f, .335f)); tags(big, null, hi, lo) }
            P.ROUTE -> { calm(); val (a, b) = Nav.route; val d = day(pg.c) ?: now.ist().toLocalDate(); val l = Seen.rides(a, b, d).map { it.train to Repo.statusOf(it.train, it.start, now) }.filter { it.second.phase == Phase.ON }; val line = path(listOf(a, b)); val r = Repo.route(listOf(a, b))
                val c = l.take(14).mapIndexedNotNull { i, (x, s) -> comet(x, s, i == 0) }; stage.trains(c.ifEmpty { listOfNotNull(line?.let { Comet("line", it, 0.0, mapColor(Tone.OK, dayMap), true, noHead = true) }) })
                if (r != null) frame(r.at(0.0), r.at(r.length), r.at(r.length / 2)); val far = r?.stops.orEmpty().map { it.first }; tags(listOf(a, b) + l.flatMap { it.first.stops.map { s -> s.c } }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(4).map { it.key } + far, null, hi, lo) }
            P.TRAIN, P.SEATS -> { calm(); val x = Repo.tt.train(pg.a) ?: return@withContext wide(); val s = Repo.statusOf(x, if (pg.p == P.TRAIN) day(pg.b) else null, now); stage.trains(listOfNotNull(comet(x, s, true, true)) + running().filter { it.first.no != x.no }.mapNotNull { comet(it.first, it.second) }); fly(x, s, focus ?: if (s.phase == Phase.ON) null else if (s.phase == Phase.DONE) x.stops.last().c else x.stops.first().c); tags(x.stops.map { it.c }, focus, hi, lo) }
            P.PLATFORM, P.TICKETS, P.TICKET -> ground(pg)
            P.ALARM -> { calm(); val x = Repo.tt.train(pg.a) ?: return@withContext wide(); val live = Journeys.now.value?.takeIf { it.trip.train == x.no }; val trip = live?.trip ?: Repo.trips.value.firstOrNull { it.train == x.no }; val s = Repo.statusOf(x, trip?.let { LocalDate.parse(it.start) }, now); val r = Repo.route(x) ?: return@withContext wide(); val stop = trip?.plan?.stop ?: pg.c ?: x.stops.last().c; val at = r.km(stop) ?: r.length
                val km = live?.where?.km ?: Repo.roadKm(x, r, s.km); val base = comet(x, s, true, true); stage.trains(listOfNotNull(base?.let { if (live != null) it.copy(km = km, noHead = false, ghost = live.where.guide == Guide.TIMETABLE) else it })); val p = r.at(if (s.phase == Phase.ON || live != null) km else (at - 120).coerceAtLeast(0.0)); val q = r.at(at); val gap = kotlin.math.hypot(mx(p[1]) - mx(q[1]), p[0] - q[0]).toFloat()
                stage.look(Look((p[0] + q[0]) / 2, (p[1] + q[1]) / 2, maxOf(2.2f, gap * 2.5f), 30f, 205f, .31f)); val guide = live?.where?.guide; if (trip?.plan?.on != false) stage.dome(Dome(q[0], q[1], (trip?.plan?.km ?: Repo.settings.value.alarmKm), if (guide == Guide.TOWER) 0xffb02e else if (guide == Guide.TIMETABLE) 0xff8a5c else 0xffd27a)); tags(x.stops.map { it.c }, stop, hi, lo); if (guide == Guide.TOWER) { delay(350); stage.beams(x.no, 4) } }
            P.LOCAL -> { calm(); val metro = pg.a == "metro"; val c = if (metro) Repo.metro else Repo.city; val own = if (metro) c.stations.associateBy { it.code } else emptyMap()
                val l = c.lines.mapIndexedNotNull { i, g -> val r = if (metro) cityRoute(g, own) else Repo.route(via(g)); r?.let { Comet("city${g.id}", paths.getOrPut("city|${g.id}") { ScenePath(it) }, 0.0, lineColor(g, i), pg.b == null || pg.b == g.id, noHead = true) } }; stage.trains(l); stage.look(if (metro) Look(13.05, 80.2, 1.5f, 42f, 8f, .31f) else Look(13.03, 80.08, 2.7f, 40f, 8f, .31f))
                if (metro) stage.tags(c.lines.flatMap { listOf(it.stations.first(), it.stations.last()) }.distinct().mapNotNull { own[it] }.map { Tag(it.label, it.lat, it.lon) }, hi, lo) else tags(listOf("MSB", "TBM", "CGL", "AVD", "AJJ", "GPD", "TRL"), null, hi, lo) }
            P.ALERTS, P.HISTORY, P.WATCHES -> { stage.dome(null); stage.beams("", 0); stage.alarm(0f); stage.trains(running().mapNotNull { comet(it.first, it.second) }); val l = Repo.alerts.value.filter { live(it, now) }.take(8); stage.pillars(l.mapNotNull { a -> place(a)?.let { Pillar(it[0], it[1], mapColor(toneOf(a.kind), dayMap), if (a.kind.urgent) 1.3f else 1f) } }); stage.look(Look(11.7, 78.95, 8.6f, 24f, 8f, .33f)); tags(big + "KPD", null, hi, lo) }
            P.ALERT -> { stage.dome(null); stage.beams("", 0); stage.alarm(0f); val a = Repo.alerts.value.firstOrNull { it.key == pg.a } ?: return@withContext wide(); val x = Repo.tt.train(a.train); val at = place(a); val tone = mapColor(toneOf(a.kind), dayMap); val base = x?.let { comet(it, Repo.statusOf(it, a.dates.firstOrNull()?.let { d -> LocalDate.parse(d) }, now), true, true) }
                val r = x?.let { Repo.route(it) }; val cut = if (a.kind == Kind.PARTLY && r != null) r.km(a.from ?: "")?.let { p -> r.km(a.to ?: "")?.let { q -> minOf(p, q) to maxOf(p, q) } } else null; stage.trains(listOfNotNull(base?.copy(color = tone, broken = a.kind == Kind.CANCELLED && a.state != AlertState.RESTORED, dead = a.kind == Kind.CANCELLED, cut = cut))); stage.pillars(listOfNotNull(at?.let { Pillar(it[0], it[1], tone, 1.2f) })); if (at != null) stage.look(Look(at[0], at[1], 4.6f, 26f, 12f, .3f)) else wide(); tags(if (x != null) x.stops.map { it.c } else big, null, hi, lo) }
            P.SEARCH, P.NEARBY -> { stage.dome(null); stage.beams("", 0); stage.alarm(0f); val hit = found; val t = Repo.tt.train(foundTrain); val s = t?.let { Repo.statusOf(it, null, now) }; stage.trains(if (t != null && hit.isEmpty()) listOfNotNull(comet(t, s!!, true, true)) else running().mapNotNull { comet(it.first, it.second) })
                stage.pillars(hit.mapNotNull { c -> Repo.stations[c]?.let { Pillar(it.lat, it.lon, 0xffd27a, 1.2f) } }); val one = hit.singleOrNull()?.let { Repo.stations[it] }; stage.look(if (one != null) Look(one.lat, one.lon, 3.6f, 26f, 15f, .3f) else if (pg.p == P.NEARBY && hit.isNotEmpty()) Repo.stations[hit[0]]!!.let { Look(it.lat, it.lon, 2.2f, 34f, 12f, .3f) } else Look(11.1, 78.9, 9.8f, 25f, 10f, .3f)); tags(hit.ifEmpty { big }, hit.firstOrNull(), hi, lo) }
            P.SPEED -> { calm(); wide() }
            else -> { calm(); stage.trains(running().mapNotNull { comet(it.first, it.second) }); stage.look(Look(10.2, 79.2, 13f, 20f, -14f, .25f)); stage.tags(emptyList(), hi, lo) }
        }
    }
    /** What the search box has matched, so the stations light up while typing. */
    @Volatile var found: List<String> = emptyList(); @Volatile var foundTrain: String? = null
    private fun mx(lon: Double) = lon * .98
    private fun wide() = stage.look(Look(11.1, 78.9, 9.8f, 25f, 10f, .3f))
    /** Frames a whole line, looking along it towards its end. */
    private fun frame(a: DoubleArray, b: DoubleArray, mid: DoubleArray) { val dx = mx(b[1]) - mx(a[1]); val dy = b[0] - a[0]; val d = kotlin.math.hypot(dx, dy).toFloat(); val la = (a[0] + b[0]) / 2; val lo = (a[1] + b[1]) / 2; stage.look(Look(la * .7 + mid[0] * .3, lo * .7 + mid[1] * .3, (d * 2.35f).coerceIn(.9f, 15f), 34f, if (dx > 0) 28f else 32f, .3f)) }
    private fun fly(x: Train, s: Status, stop: String?) { val r = Repo.route(x) ?: return wide(); val km = stop?.let { r.km(it) } ?: Repo.roadKm(x, r, s.km); val p = r.at(km); val sp = path(x.stops.map { it.c })!!; stage.look(Look(p[0], p[1], if (stop != null) 2.1f else 2.5f, if (stop != null) 23f else 27f, sp.heading(sp.at(km)) + 24f, .29f, 2.3f)) }
    private fun via(l: CityLine): List<String> { val k = l.stations.filter { Repo.net.has(it) }; return if (k.size < 2) l.stations else listOf(k.first()) + k.drop(1).dropLast(1).filterIndexed { i, _ -> i % 5 == 2 } + k.last() }
    private fun cityRoute(l: CityLine, own: Map<String, Station>): Route? { val p = l.stations.mapNotNull { own[it] }; return if (p.size < 2) null else Route(p.map { doubleArrayOf(it.lat, it.lon) }, emptyList()) }
    /** Where on the map an alert belongs. */
    fun place(a: Alert): DoubleArray? {
        val c = a.skips.firstOrNull() ?: a.from ?: Repo.tt.train(a.train)?.let { x -> x.stops.getOrNull(x.stops.size / 2)?.c }; Repo.stations[c]?.let { return doubleArrayOf(it.lat, it.lon) }
        val words = Fuzzy.norm(a.title); return big.firstOrNull { c2 -> Repo.stations[c2]?.let { s -> words.contains(Fuzzy.norm(s.name).substringBefore(' ')) } == true }?.let { Repo.stations[it]!! }?.let { doubleArrayOf(it.lat, it.lon) }
    }
    private var before: String? = null
    private fun ground(pg: Page) {
        stage.clock(clockMin()); val t = if (pg.p == P.PLATFORM) null else if (pg.p == P.TICKET) Repo.tickets.value.firstOrNull { it.id == pg.a } else null
        if (pg.p == P.PLATFORM) {
            val st = Repo.stations[pg.a]; val no = pg.b; val rake = no?.let { (Seen.coaches[it] as? Ok)?.kept?.data }; val list = rake?.coaches.orEmpty(); val stops = no != null && Repo.tt.train(no)?.stop(pg.a ?: "") != null; val train = list.isNotEmpty() && stops; val key = "${pg.a}|$no|$train"
            stage.platform(Platform(st?.name ?: pg.a ?: "", st?.ta, if (train) list.map(::plate) else listOf("ENG", "", ""), if (train) coachAt(list, no!!) else 1, null, null, if (train) Platform.Mode.PLATFORM else Platform.Mode.BOARD, train, false, train && key != before), if (train) .305f else .33f); before = key; stage.seatTag(null); return
        }
        // Before unlocking, the scene says nothing about the ticket.
        val seat = t?.seat?.takeIf { ui.open }; val st = Repo.stations[t?.from]?.takeIf { ui.open }; val rake = t?.train?.let { (Seen.coaches[it] as? Ok)?.kept?.data?.coaches }.orEmpty().map(::plate); val name = seat?.coach ?: ""; val list = if (seat != null && name in rake) rake else listOf("ENG", "", name, ""); val i = list.indexOf(name).coerceAtLeast(1)
        stage.platform(Platform(st?.name ?: "", st?.ta, list, if (seat != null) i else 2, t?.cls ?: coachClass(name), seat?.berth?.toIntOrNull(), Platform.Mode.SEAT, true, seat != null), .3f); before = null; stage.seatTag(seat?.berth?.let { t("Seat $it", "இருக்கை $it") })
    }

    /** The camera work for a full-screen moment. [hit] runs on the beat when the words land. */
    suspend fun moment(m: Moment, hit: () -> Unit) = withContext(Dispatchers.Default) {
        stage.platform(null); calm(); stage.tags(emptyList(), 0f, 0f); val x = Repo.tt.train(m.train) ?: Repo.alerts.value.firstOrNull { it.train == m.train }?.let { a -> if (a.from != null && a.to != null) Train(m.train ?: "?", "", stops = listOf(Stop(a.from!!, 0, 0, 0.0), Stop(a.to!!, 60, 60, 1.0))) else null }
        val p = x?.let { path(it.stops.map { s -> s.c }) }; if (x == null || p == null) { wide(); if (!ui.still) delay(700); stage.alarm(if (m.kind == "cancel") 1f else .35f, if (m.kind == "cancel") 0xff2414 else m.color); withContext(Dispatchers.Main) { hit() }; return@withContext }
        val r = Repo.route(x)!!; val s = Repo.statusOf(x, null, ui.now); val km = if (m.kind == "special") r.length else if (s.phase == Phase.ON) Repo.roadKm(x, r, s.km) else r.length * .32; val c = Comet(x.no, p, km, mapColor(Tone.OK, dayMap), true, true); stage.trains(listOf(c)); val f = r.at(if (m.kind == "special") r.length * .42 else km); val h = p.heading(p.at(km))
        stage.look(Look(f[0], f[1], if (m.kind == "special") 5.4f else 2.3f, if (m.kind == "special") 27f else 21f, if (m.kind == "special") 24f else h + if (m.kind == "cancel") -30f else 28f, .3f, 2.6f)); if (!ui.still) delay(900)
        stage.trains(listOf(c.copy(broken = m.kind == "cancel", color = m.color))); stage.play(m.kind, x.no) { stage.alarm(if (m.kind == "cancel") 1f else .35f, if (m.kind == "cancel") 0xff2414 else m.color); hit() }
    }
    suspend fun ring(trip: Trip?) = withContext(Dispatchers.Default) {
        stage.platform(null); calm(); stage.tags(emptyList(), 0f, 0f); val s = Repo.stations[trip?.plan?.stop ?: "MDU"] ?: return@withContext; stage.look(Look(s.lat, s.lon, 2.3f, 17f, 205f, .33f)); stage.dome(Dome(s.lat, s.lon, 38.0, 0xffd27a)); if (!ui.still) delay(700); stage.alarm(.5f, 0xffb347)
    }
}
fun ends(l: CityLine) = l.stations.first() to l.stations.last()
fun lineColor(l: CityLine, i: Int): Long = l.color?.removePrefix("#")?.toLongOrNull(16) ?: when (l.id) { "south" -> 0xff6f61; "west" -> 0x58d68d; "north" -> 0x5dade2; "mrts" -> 0xf5b041; "blue" -> 0x4aa3ff; "green" -> 0x3ccb7f; "inter" -> 0xb9a3ff; "yellow" -> 0xffd23f; else -> listOf(0xff6f61, 0x58d68d, 0x5dade2, 0xf5b041)[i % 4].toLong() }
/** Coach names as painted: the engine and unreserved coaches get short plain labels. */
fun plate(c: String) = when (c.uppercase()) { "ENG", "LOCO", "L" -> "ENG"; "GEN", "GS", "GN", "UR" -> "GEN"; else -> c.uppercase() }
fun coachWord(c: String) = when (plate(c)) { "ENG" -> t("Engine", "இன்ஜின்"); "GEN" -> t("Unreserved coach", "முன்பதிவில்லாப் பெட்டி"); "SLR", "SLRD", "LPR", "EOG", "PC" -> if (plate(c) == "PC") t("Pantry car", "உணவகப் பெட்டி") else t("Guard and luggage coach", "கார்டு, சரக்குப் பெட்டி"); else -> t("Coach $c", "பெட்டி $c") }
fun coachClass(c: String?) = when (c?.takeWhile { it.isLetter() }?.uppercase()) { "S" -> "SL"; "B" -> "3A"; "M" -> "3E"; "A" -> "2A"; "H" -> "1A"; "C" -> "CC"; "D" -> "2S"; "E" -> "EC"; else -> null }
/** The coach to walk to: the one picked, else the one on the ticket, else the middle of the train. */
fun coachAt(l: List<String>, no: String): Int { Nav.coach?.let { if (it in l.indices) return it }; mineCoach(no)?.let { c -> val i = l.indexOfFirst { plate(it) == plate(c) }; if (i >= 0) return i }; return l.size / 2 }
fun mineCoach(no: String): String? = Repo.trips.value.firstOrNull { it.train == no }?.coach ?: Repo.tickets.value.filter { it.train == no && !it.cancelled && it.seat != null && (it.day?.isBefore(Repo.now().ist().toLocalDate().minusDays(3)) == false) }.minByOrNull { it.date!! }?.seat?.coach
/** Still worth a light on the map: active, and its last day is not over. */
fun live(a: Alert, now: java.time.Instant): Boolean { val today = now.ist().toLocalDate().toString(); return if (a.days.isNotEmpty()) a.days.max() >= today else (instant(a.eventAt)?.isAfter(now.minusSeconds(4 * 86_400)) ?: false) }
