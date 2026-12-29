package io.github.vikramma27.railcomet.ui

import androidx.compose.runtime.mutableStateMapOf
import io.github.vikramma27.railcomet.data.Got
import io.github.vikramma27.railcomet.data.Ok
import io.github.vikramma27.railcomet.data.Repo
import io.github.vikramma27.railcomet.data.Trip
import io.github.vikramma27.railcomet.data.on
import io.github.vikramma27.railcomet.gl.*
import io.github.vikramma27.railcomet.trip.Journeys
import io.github.vikramma27.railcomet.trip.Planner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
    private fun tags(codes: Collection<String>, hot: String?, hi: Float, lo: Float) = stage.tags(codes.distinct().mapNotNull { c -> Repo.stations[c]?.let { Tag(town(it.code), it.lat, it.lon, c == hot) } }.sortedByDescending { it.hot }.distinctBy { it.text }, hi, lo)
    private val big = listOf("MS", "MDU", "TPJ", "SBC", "CBE", "TEN", "VM", "SA", "RMM", "NCJ", "PDY")
    private fun calm() { stage.pillars(emptyList()); stage.dome(null); stage.beams("", 0); stage.alarm(0f) }

    suspend fun show(pg: Page, hi: Float, lo: Float, focus: String? = null) = withContext(Dispatchers.Default) {
        stage.clock(clockMin()); val now = ui.now; if (!pg.p.world && pg.p != P.PLAN) stage.platform(null)
        when (pg.p) {
            P.HOME -> { calm(); val m = Repo.mine(now); val l = running(); val main = m?.let { x -> Repo.tt.train(x.train, x.start) }?.let { it to Repo.statusOf(it, m.start, now) }
                stage.trains(listOfNotNull(main?.let { comet(it.first, it.second, true, true) }) + l.filter { it.first.no != main?.first?.no }.mapNotNull { comet(it.first, it.second, main == null) }); stage.look(home); tags(big, null, hi, lo)
                // The first look on a day of travel falls from the sky to the train, then goes back to the whole state.
                val today = now.ist().toLocalDate().toString(); if (main != null && !ui.still && (main.second.phase == Phase.ON || m.start.toString() == today) && Repo.memory.value.shown != today) { Repo.scope.launch { Repo.remember { it.copy(shown = today) } }; near(main.first, main.second, if (main.second.phase == Phase.ON) null else main.first.stops.first().c)?.let { stage.fall(it) } } }
            P.ROUTE -> { calm(); val (a, b) = Nav.route; val d = day(pg.c) ?: now.ist().toLocalDate(); val l = Seen.rides(a, b, d).map { it.train to Repo.statusOf(it.train, it.start, now) }.filter { it.second.phase == Phase.ON }; val line = path(listOf(a, b)); val r = Repo.route(listOf(a, b))
                val c = l.take(14).mapIndexedNotNull { i, (x, s) -> comet(x, s, i == 0) }; stage.trains(c.ifEmpty { listOfNotNull(line?.let { Comet("line", it, 0.0, mapColor(Tone.OK, dayMap), true, noHead = true) }) })
                if (r != null) stage.fit(line(r, .9f), listOf(r.at(0.0), r.at(r.length), r.at(r.length / 2)), hi, lo, turns); val far = r?.stops.orEmpty().map { it.first }; tags(listOf(a, b) + l.flatMap { it.first.stops.map { s -> s.c } }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(4).map { it.key } + far, null, hi, lo) }
            P.TRAIN, P.SEATS -> { calm(); val x = Repo.tt.train(pg.a) ?: return@withContext wide(); val s = Repo.statusOf(x, if (pg.p == P.TRAIN) day(pg.b) else null, now); stage.trains(listOfNotNull(comet(x, s, true, true)) + running().filter { it.first.no != x.no }.mapNotNull { comet(it.first, it.second) }); val whole = Repo.route(x)?.takeIf { pg.p == P.TRAIN && s.phase == Phase.DONE && s.real && focus == null }; if (whole != null) stage.fit(line(whole, .9f), listOf(whole.at(0.0), whole.at(whole.length), whole.at(whole.length / 2)), hi, lo, turns) else fly(x, s, focus ?: if (s.phase == Phase.ON) null else if (s.phase == Phase.DONE) x.stops.last().c else x.stops.first().c); tags(x.stops.map { it.c }, focus, hi, lo) }
            P.PLATFORM, P.TICKETS, P.TICKET -> ground(pg)
            P.ALARM -> { calm(); val x = Repo.tt.train(pg.a) ?: return@withContext wide(); val own = Repo.trips.value.on(x.no, pg.b); val live = Journeys.now.value?.takeIf { it.fresh && it.trip.id == own?.id }; val trip = live?.trip ?: own; val s = Repo.statusOf(x, day(trip?.start ?: pg.b), now); val r = Repo.route(x) ?: return@withContext wide(); val stop = trip?.plan?.stop ?: pg.c ?: x.stops.last().c; val at = r.km(x, stop)
                // The stop is not on the line as this phone knows it. A dome over some other town would be a lie.
                if (at == null) { comet(x, s, true, true)?.let { stage.trains(listOf(it)) }; Repo.stations[stop]?.let { stage.look(Look(it.lat, it.lon, 3.2f, 30f, 12f, .3f)) } ?: wide(); tags(x.stops.map { it.c } + stop, stop, hi, lo); return@withContext }
                val km = live?.where?.km ?: Repo.roadKm(x, r, s.km); val base = comet(x, s, true, true); stage.trains(listOfNotNull(base?.let { if (live != null) it.copy(km = km, noHead = false, ghost = live.where.guide == Guide.TIMETABLE) else it })); val p = r.at(if (s.phase == Phase.ON || live != null) km else (at - 120).coerceAtLeast(0.0)); val q = r.at(at); val gap = kotlin.math.hypot(mx(p[1]) - mx(q[1]), p[0] - q[0]).toFloat()
                val wide = (trip?.plan?.km ?: Repo.settings.value.alarmKm) / 111; stage.fit(Look((p[0] + q[0]) / 2, (p[1] + q[1]) / 2, maxOf(2.2f, gap * 1.9f), 34f, 205f, .3f), listOf(p, q) + listOf(0.0 to wide, 0.0 to -wide, wide to 0.0, -wide to 0.0).map { (a, b) -> doubleArrayOf(q[0] + a, q[1] + b) }, hi, lo); val guide = live?.where?.guide; if (trip?.plan?.on != false) stage.dome(Dome(q[0], q[1], (trip?.plan?.km ?: Repo.settings.value.alarmKm), if (guide == Guide.TOWER) 0xffb02e else if (guide == Guide.TIMETABLE) 0xff8a5c else 0xffd27a)); tags(x.stops.map { it.c }, stop, hi, lo); if (guide == Guide.TOWER) { delay(350); stage.beams(x.no, 4) } }
            // From where the phone is to the right station: the way glows, the station shines, and the stations that are mixed up with it stand dark beside it.
            P.PLAN -> { calm(); val v = Plans.now?.takeIf { it.o.id == pg.a || it.o.tickets.any { k -> k.id == pg.a } }; val o = v?.o ?: Planner.journey(pg.a) ?: run { stage.platform(null); return@withContext wide() }; val to = o.from; val here = v?.place?.takeIf { it.km(to) in .15..150.0 }; val w = v?.f?.way; val step = v?.let { Ahead.step(o, it.f.copy(now = now), Repo.stations) }; val wrong = v?.found?.takeIf { it.here == Here.WRONG }?.station
                // At the station the map gives way to the platform, with the owner's coach board lit.
                if (step == Step.THERE) { ground(Page(P.PLATFORM, to.code, o.train.no, o.start.toString()), said = true); return@withContext }; stage.platform(null)
                val shut = step == Step.OFF || step == Step.STUCK; val tone = if (shut) 0xff4534L else if (step == Step.RISK || step == Step.WRONG) 0xffb02eL else 0xffd27aL; val gap = if (here == null) 0f else kotlin.math.hypot(mx(here.lon) - mx(to.lon), here.lat - to.lat).toFloat()
                val line = here?.takeIf { !shut }?.let { h -> val k = "way|%.3f|%.3f|${to.code}|${w?.by}".format(java.util.Locale.ROOT, h.lat, h.lon); paths[k] ?: ScenePath(Route(road(h, to, w), emptyList())).also { paths.keys.removeAll { q -> q.startsWith("way|") }; paths[k] = it } }
                val lines = if (Geo.km(to.lat, to.lon, 13.08, 80.27) > 40) emptyList() else Repo.city.lines.mapIndexedNotNull { i, g -> Repo.route(via(g))?.let { Comet("city${g.id}", paths.getOrPut("city|${g.id}") { ScenePath(it) }, 0.0, lineColor(g, i), false, noHead = true) } }
                stage.trains(listOfNotNull(line?.let { Comet("way", it, 0.0, tone, true, true, foot = true) }) + lines); stage.pillars(if (shut) emptyList() else listOfNotNull(Pillar(to.lat, to.lon, tone, (gap * .5f).coerceIn(.14f, .8f)), wrong?.let { Pillar(it.lat, it.lon, 0xff4534, (gap * .5f).coerceIn(.14f, .5f)) })); stage.dome(if (shut) null else Dome(to.lat, to.lon, if (here == null) 1.0 else (here.km(to) * .1).coerceIn(.5, 8.0), tone))
                if (here == null) stage.look(Look(to.lat, to.lon, .7f, 40f, 12f, .32f)) else stage.fit(Look((here.lat + to.lat) / 2, (here.lon + to.lon) / 2, maxOf(if (wrong != null) .25f else .55f, gap * 1.6f), 44f, 10f, .32f), listOf(doubleArrayOf(here.lat, here.lon), doubleArrayOf(to.lat, to.lon)), hi, lo)
                stage.tags(listOfNotNull(Tag(to.label, to.lat, to.lon, true), here?.let { Tag(wrong?.let { w -> t("You, at ${w.label}", "நீங்கள், ${w.label}") } ?: t("You", "நீங்கள்"), it.lat, it.lon) }) + (if (wrong != null) emptyList() else Ahead.twins(to, Repo.stations).take(3).map { Tag(it.label, it.lat, it.lon) }), hi, lo) }
            // The way that was found, drawn over the lines of the city, each part in the colour of what one rides on.
            P.WAY -> { calm(); val own = Repo.metro.stations.associateBy { it.code }; val w = Local.way; val ends = listOfNotNull(Local.from, Local.to)
                val base = Repo.city.lines.mapIndexedNotNull { i, g -> Repo.route(via(g))?.let { Comet("city${g.id}", paths.getOrPut("city|${g.id}") { ScenePath(it) }, 0.0, lineColor(g, i), false, noHead = true) } }
                fun metro(g: Leg2): List<DoubleArray>? = Repo.metro.lines.firstOrNull { it.id == g.name && g.from.id in it.stations && g.to.id in it.stations }?.stations?.let { s -> val i = s.indexOf(g.from.id); val j = s.indexOf(g.to.id); if (i < j) s.subList(i, j + 1) else s.subList(j, i + 1).asReversed() }?.mapNotNull { c -> own[c]?.let { doubleArrayOf(it.lat, it.lon) } }
                val legs = w?.legs.orEmpty().mapIndexed { i, g -> val r = (if (g.mode == Mode.LOCAL) Repo.route(listOf(g.from.id, g.to.id)) else if (g.mode == Mode.METRO) metro(g)?.let { Route(it, emptyList()) } else null) ?: Route((0..12).map { k -> val f = k / 12.0; doubleArrayOf(g.from.lat + (g.to.lat - g.from.lat) * f, g.from.lon + (g.to.lon - g.from.lon) * f) }, emptyList()); Comet("leg$i", ScenePath(r), 0.0, when (g.mode) { Mode.LOCAL -> 0xffd27a; Mode.METRO -> 0x4aa3ff; Mode.BUS -> 0x58d68d; Mode.WALK -> 0xffffff }, true, noHead = true, foot = g.mode == Mode.WALK) }
                stage.trains(legs + base); stage.pillars(ends.mapIndexed { i, s -> Pillar(s.lat, s.lon, if (i == 0) 0xffffff else 0xffd27a, .3f) }); val all = w?.legs?.flatMap { listOf(it.from, it.to) } ?: ends
                if (all.size > 1) { val la = all.map { it.lat }; val lo2 = all.map { it.lon }; stage.fit(Look((la.min() + la.max()) / 2, (lo2.min() + lo2.max()) / 2, .5f, 44f, 8f, .32f), all.map { doubleArrayOf(it.lat, it.lon) }, hi, lo) } else stage.look(all.firstOrNull()?.let { Look(it.lat, it.lon, .9f, 42f, 8f, .32f) } ?: Look(13.03, 80.08, 2.7f, 40f, 8f, .31f))
                stage.tags((ends + w?.rides.orEmpty().flatMap { listOf(it.from, it.to) }).distinctBy { it.name }.take(6).mapIndexed { i, s -> Tag(s.ta?.takeIf { Lang.tamil } ?: s.name, s.lat, s.lon, i < ends.size) }, hi, lo) }
            P.RUN -> { calm(); val s = Repo.locals.value.firstOrNull { it.no == pg.a }; val codes = s?.stops?.map { it.c }; val r = codes?.let { Repo.route(it) } ?: return@withContext wide(); val i = Repo.city.lines.indexOfFirst { it.id == s.line }; stage.trains(listOf(Comet("run", path(codes)!!, 0.0, Repo.city.lines.getOrNull(i)?.let { lineColor(it, i) } ?: 0xffd27a, true, noHead = true))); stage.fit(line(r, .9f), listOf(r.at(0.0), r.at(r.length / 2), r.at(r.length)), hi, lo, turns); tags(listOfNotNull(codes.first(), codes.last(), pg.c), pg.c, hi, lo) }
            P.LOCAL, P.FARES, P.GENERAL, P.RULES -> { calm(); val metro = pg.a == "metro"; val c = if (metro) Repo.metro else Repo.city; val own = if (metro) c.stations.associateBy { it.code } else emptyMap()
                val l = c.lines.mapIndexedNotNull { i, g -> val r = if (metro) cityRoute(g, own) else Repo.route(via(g)); r?.let { Comet("city${g.id}", paths.getOrPut("city|${g.id}") { ScenePath(it) }, 0.0, lineColor(g, i), pg.b == null || pg.b == g.id, noHead = true) } }; stage.trains(l); val one = c.lines.firstOrNull { it.id == pg.b }?.let { g -> g.stations.mapNotNull { own[it] ?: Repo.stations[it] } }?.takeIf { it.size > 1 }
                if (one != null) stage.fit(Look((one.first().lat + one.last().lat) / 2, (one.first().lon + one.last().lon) / 2, .5f, 42f, 8f, .31f), listOf(one.first(), one[one.size / 2], one.last()).map { doubleArrayOf(it.lat, it.lon) }, hi, lo, turns) else stage.look(if (metro) Look(13.05, 80.2, 1.5f, 42f, 8f, .31f) else Look(13.03, 80.08, 2.7f, 40f, 8f, .31f))
                if (metro) stage.tags(c.lines.flatMap { listOf(it.stations.first(), it.stations.last()) }.distinct().mapNotNull { own[it] }.map { Tag(it.label, it.lat, it.lon) }, hi, lo) else tags(listOf("MSB", "TBM", "CGL", "AVD", "AJJ", "GPD", "TRL"), null, hi, lo) }
            P.ALERTS, P.HISTORY, P.WATCHES -> { stage.dome(null); stage.beams("", 0); stage.alarm(0f); val l = Repo.alerts.value.filter { it.live(now) }.take(8); val whole = l.filter { !at(it) && it.train != null }.distinctBy { it.train }.take(5).mapNotNull { a -> Repo.tt.train(a.train)?.let { x -> comet(x, Repo.statusOf(x, a.dates.firstOrNull()?.let { day(it) }, now), true)?.let { c -> val cut = a.kind == Kind.CANCELLED && a.state != AlertState.RESTORED; c.copy(color = mapColor(alertTone(a), dayMap), broken = cut, dead = cut, noHead = c.noHead || cut) } } }
                stage.trains(whole + running().filter { r -> whole.none { it.id == r.first.no } }.mapNotNull { comet(it.first, it.second) }); stage.pillars(l.filter { at(it) }.mapNotNull { a -> place(a)?.let { Pillar(it[0], it[1], mapColor(toneOf(a.kind), dayMap), if (a.kind.urgent) 1.3f else 1f) } }); stage.look(Look(11.7, 78.95, 8.6f, 24f, 8f, .33f)); tags(big + "KPD", null, hi, lo) }
            P.ALERT -> { stage.dome(null); stage.beams("", 0); stage.alarm(0f); val a = Repo.alerts.value.firstOrNull { it.key == pg.a } ?: return@withContext wide(); val x = Repo.tt.train(a.train); val at = place(a); val tone = mapColor(toneOf(a.kind), dayMap); val base = x?.let { comet(it, Repo.statusOf(it, a.dates.firstOrNull()?.let { d -> LocalDate.parse(d) }, now), true, true) }
                // A new special train has no timetable yet. The line between its two ends is shown instead.
                val ends = if (x == null && a.kind == Kind.SPECIAL) Special.ends(a, null, Repo.stations)?.toList()?.mapNotNull { Repo.stations.resolve(it) }?.distinct()?.takeIf { it.size == 2 } else null; val bare = ends?.let { path(it) }?.let { Comet("line", it, 0.0, tone, true, noHead = true) }
                val r = x?.let { Repo.route(it) } ?: ends?.let { Repo.route(it) }; val cut = if (a.kind == Kind.PARTLY && r != null) r.km(a.from ?: "")?.let { p -> r.km(a.to ?: "")?.let { q -> minOf(p, q) to maxOf(p, q) } } else null; stage.trains(listOfNotNull(base?.copy(color = tone, broken = a.kind == Kind.CANCELLED && a.state != AlertState.RESTORED, dead = a.kind == Kind.CANCELLED, cut = cut) ?: bare)); stage.pillars(listOfNotNull(at?.takeIf { at(a) && ends == null }?.let { Pillar(it[0], it[1], tone, 1.2f) })); if ((ends != null || at != null && !at(a)) && r != null) stage.fit(line(r, .9f), listOf(r.at(0.0), r.at(r.length), r.at(r.length / 2)), hi, lo, turns) else if (at != null) stage.look(Look(at[0], at[1], 4.6f, 26f, 12f, .3f)) else wide(); tags(if (x != null) x.stops.map { it.c } else ends ?: big, null, hi, lo) }
            P.SEARCH, P.NEARBY -> { stage.dome(null); stage.beams("", 0); stage.alarm(0f); val hit = found; val t = Repo.tt.train(foundTrain); val s = t?.let { Repo.statusOf(it, null, now) }; stage.trains(if (t != null && hit.isEmpty()) listOfNotNull(comet(t, s!!, true, true)) else running().mapNotNull { comet(it.first, it.second) })
                stage.pillars(hit.mapNotNull { c -> Repo.stations[c]?.let { Pillar(it.lat, it.lon, 0xffd27a, 1.2f) } }); val one = hit.singleOrNull()?.let { Repo.stations[it] }; stage.look(if (one != null) Look(one.lat, one.lon, 3.6f, 26f, 15f, .3f) else if (pg.p == P.NEARBY && hit.isNotEmpty()) Repo.stations[hit[0]]!!.let { Look(it.lat, it.lon, 2.2f, 34f, 12f, .3f) } else Look(11.1, 78.9, 9.8f, 25f, 10f, .3f)); tags(hit.ifEmpty { big }, hit.firstOrNull(), hi, lo) }
            P.SPEED -> { calm(); val live = Journeys.now.value; val x = live?.let { Repo.tt.train(it.trip.train) }; val r = x?.let { Repo.route(it) }; val c = x?.let { comet(it, Repo.statusOf(it, day(live.trip.start), now), true, true) }; if (live == null || r == null || c == null) wide() else { stage.trains(listOf(c.copy(km = live.where.km, noHead = false, ghost = live.where.guide == Guide.TIMETABLE))); val p = r.at(live.where.km); stage.look(Look(p[0], p[1], 2.5f, 27f, c.path.heading(c.path.at(live.where.km)) + 24f, .3f, 2.3f)); tags(x.stops.map { it.c }, live.trip.plan.stop, hi, lo) } }
            else -> { calm(); stage.trains(running().mapNotNull { comet(it.first, it.second) }); stage.look(home); tags(big, null, hi, lo) }
        }
    }
    /** What the search box has matched, so the stations light up while typing. */
    @Volatile var found: List<String> = emptyList(); @Volatile var foundTrain: String? = null
    private fun mx(lon: Double) = lon * .98
    private val home = Look(11.2, 79.05, 14.2f, 36f, 22f, .335f)
    /** The train on its line, near enough to see it. */
    private fun near(x: Train, s: Status, stop: String?): Look? { val r = Repo.route(x) ?: return null; val km = stop?.let { r.km(it) } ?: Repo.roadKm(x, r, s.km); val p = r.at(km); val sp = path(x.stops.map { it.c }) ?: return null; return Look(p[0], p[1], if (stop != null) 2.1f else 2.5f, if (stop != null) 23f else 27f, sp.heading(sp.at(km)) + 24f, .29f, 2.3f) }
    /** Straight above a station, the last thing seen before the clouds. */
    private fun above(s: Station, head: Float) = Look(s.lat, s.lon, .6f, 55f, head, .33f, 3.2f)
    val arrival get() = stage.arrival; fun hurry() = stage.hurry(); fun landed(no: String) = stage.landed(no)
    fun pulse(a: Alert) { place(a)?.let { stage.light(it[0], it[1], mapColor(toneOf(a.kind), dayMap), if (a.kind.urgent) 1f else .7f) } }
    /** The line a train has travelled lights up once, from its start to its end. */
    suspend fun finish(no: String) { if (ui.still) return; delay(1400); stage.play("done", no) {} }
    /** Gets the views for the five steps ready, for a finger that is about to slide along them. */
    suspend fun grab() = withContext(Dispatchers.Default) {
        val m = Repo.mine(ui.now); val no = Nav.train ?: m?.train; val x = Repo.tt.train(no); val run = m?.start?.takeIf { no == m.train }; val s = x?.let { Repo.statusOf(it, run, ui.now) }; val code = Nav.station ?: (if (no == m?.train) m?.from else null) ?: x?.stops?.firstOrNull()?.c ?: Nav.route.first; val st = Repo.stations[code]
        val far = Repo.route(listOf(Nav.route.first, Nav.route.second))?.let { line(it, 2.35f) } ?: home; val train = if (x != null && s != null) near(x, s, if (s.phase == Phase.ON) null else x.stops.first().c) else null; val mid = train ?: st?.let { Look(it.lat, it.lon, 2.5f, 27f, 22f, .29f) } ?: far
        val rake = standing(no, code, run?.toString())?.coaches.orEmpty().map(::plate); val seat = Repo.ticketOn(no, run?.toString())?.takeIf { ui.open }; val name = seat?.seat?.coach?.let(::plate) ?: ""; val list = if (rake.isNotEmpty()) rake else listOf("ENG", "", name, "")
        stage.prepare(listOf(home, far, mid, st?.let { above(it, mid.head) } ?: mid), Platform(st?.name ?: "", st?.ta, list, if (rake.isNotEmpty()) coachAt(rake, no!!, run?.toString()) ?: (rake.size / 2) else 2, inside(seat).first, inside(seat).second, Platform.Mode.PLATFORM, true, inside(seat).second != null, near = seat?.near.orEmpty(), track = x?.let { y -> st?.let { sign(y, run, it.code) } }?.first, sure = x?.let { y -> st?.let { sign(y, run, it.code) } }?.second == true, mark = rake.isEmpty() || coachAt(rake, no!!, run?.toString()) != null))
    }
    fun scrub(v: Float?) = stage.scrub(v)
    private val turns = listOf(28f, 15f, 0f, -15f, -28f, -40f)
    private fun wide() = stage.look(Look(11.1, 78.9, 9.8f, 25f, 10f, .3f))
    /** A whole line, seen along it towards its end. */
    private fun line(r: Route, by: Float): Look { val a = r.at(0.0); val b = r.at(r.length); val mid = r.at(r.length / 2); val dx = mx(b[1]) - mx(a[1]); val dy = b[0] - a[0]; val d = kotlin.math.hypot(dx, dy).toFloat(); val la = (a[0] + b[0]) / 2; val lo = (a[1] + b[1]) / 2; return Look(la * .7 + mid[0] * .3, lo * .7 + mid[1] * .3, (d * by).coerceIn(.9f, 15f), 28f, if (dx > 0) 28f else 32f, .3f) }
    private fun fly(x: Train, s: Status, stop: String?) = near(x, s, stop)?.let { stage.look(it) } ?: wide()
    private fun via(l: CityLine): List<String> { val k = l.stations.filter { Repo.net.has(it) }; return if (k.size < 2) l.stations else listOf(k.first()) + k.drop(1).dropLast(1).filterIndexed { i, _ -> i % 5 == 2 } + k.last() }
    /** The way as it is drawn: a gentle bow, or along the local line where that is taken. It is a picture of the way, not a map of the streets. */
    private fun road(a: Spotted, b: Station, w: Way?): List<DoubleArray> {
        fun bow(p: DoubleArray, q: DoubleArray, k: Double): List<DoubleArray> { val dy = q[0] - p[0]; val dx = q[1] - p[1]; return (0..24).map { i -> val f = i / 24.0; val o = Math.sin(Math.PI * f) * k; doubleArrayOf(p[0] + dy * f + dx * o, p[1] + dx * f - dy * o) } }
        val s = doubleArrayOf(a.lat, a.lon); val e = doubleArrayOf(b.lat, b.lon); val on = w?.on; val off = w?.off; if (on == null || off == null) return bow(s, e, .12)
        val net = if (w.by == By.METRO) Repo.metro else Repo.city; val own = net.stations.associateBy { it.code }; val mid = net.lines.firstNotNullOfOrNull { l -> val i = l.stations.indexOf(on.code); val j = l.stations.indexOf(off.code); if (i < 0 || j < 0) null else (if (i < j) l.stations.subList(i, j + 1) else l.stations.subList(j, i + 1).asReversed()).mapNotNull { own[it] ?: Repo.stations[it] }.map { doubleArrayOf(it.lat, it.lon) } }.orEmpty()
        return bow(s, doubleArrayOf(on.lat, on.lon), .1) + mid + bow(doubleArrayOf(off.lat, off.lon), e, .1)
    }
    private fun cityRoute(l: CityLine, own: Map<String, Station>): Route? { val p = l.stations.mapNotNull { own[it] }; return if (p.size < 2) null else Route(p.map { doubleArrayOf(it.lat, it.lon) }, emptyList()) }
    /** Whether an alert is about a place, and not about a train on its whole way. */
    fun at(a: Alert) = a.train == null || a.skips.isNotEmpty() || a.from != null
    /** Where on the map an alert belongs. */
    fun place(a: Alert): DoubleArray? {
        val c = a.skips.firstOrNull() ?: a.from ?: Repo.tt.train(a.train)?.let { x -> x.stops.getOrNull(x.stops.size / 2)?.c }; Repo.stations[c]?.let { return doubleArrayOf(it.lat, it.lon) }
        val words = Fuzzy.norm(a.title); return big.firstOrNull { c2 -> Repo.stations[c2]?.let { s -> words.contains(Fuzzy.norm(s.name).substringBefore(' ')) } == true }?.let { Repo.stations[it]!! }?.let { doubleArrayOf(it.lat, it.lon) }
    }
    /** The inside of the coach on a ticket, and the number to light up in it. The rules stand in [Inside], where every mix of details is tested. */
    private fun inside(k: Ticket?): Pair<Coach?, Int?> = k?.let { Inside.of(it) }.let { it?.coach to it?.no }
    /** What the platform board beside the coach says, and whether the station has announced it. No board once the train has gone. */
    private fun sign(x: Train, run: LocalDate?, code: String): Pair<String, Boolean>? { val s = Repo.statusOf(x, run, ui.now); if (s.phase == Phase.OFF) return "--" to true; if (passed(x, code, ui.now, run) != null) return null; val k = Repo.track(x, s.start, code, ui.now); return (k?.no ?: "?") to (k?.sure == Sure.ANNOUNCED) }
    /** Arrivals that have been played, because each is worth seeing once. */
    private val played = HashSet<String>()
    /** [said]: the words above the picture already name the platform, so no board stands behind them. */
    private fun ground(pg: Page, said: Boolean = false) {
        stage.clock(clockMin()); val t = if (pg.p == P.PLATFORM) null else if (pg.p == P.TICKET) Repo.tickets.value.firstOrNull { it.id == pg.a } else Repo.tickets.value.filter { !it.cancelled && it.day?.isBefore(ui.now.ist().toLocalDate().minusDays(1)) == false }.minWithOrNull(compareBy<Ticket>({ it.day!!.isBefore(ui.now.ist().toLocalDate()) }, { it.date!! }, { Inside.of(it).no == null }))
        if (pg.p == P.PLATFORM) {
            val st = Repo.stations[pg.a]; val no = pg.b; val list = standing(no, pg.a, pg.c)?.coaches.orEmpty(); /* Nothing is lit while the owner's own coach is not in the list, because the light would mark somebody else's. */ val lost = no != null && Nav.coach == null && mineCoach(no, pg.c)?.let { m -> list.none { plate(it) == plate(m) } } == true; val stops = no != null && Repo.tt.train(no)?.stop(pg.a ?: "") != null; val x = Repo.tt.train(no); // A cancelled train stands at no platform.
            val train = list.isNotEmpty() && !lost && stops && passed(x!!, pg.a!!, ui.now, day(pg.c)) == null && Repo.statusOf(x, day(pg.c), ui.now).phase != Phase.OFF; val new = train && played.add("${pg.a}|$no"); val sign = if (x != null && stops) sign(x, day(pg.c), pg.a!!) else null; val head = x?.let { y -> path(y.stops.map { it.c })?.let { sp -> Repo.route(y)?.km(pg.a ?: "")?.let { sp.heading(sp.at(it)) + 24f } } } ?: 22f
            stage.platform(Platform(st?.name ?: pg.a ?: "", st?.ta, if (train) list.map(::plate) else listOf("ENG", "", ""), if (train) coachAt(list, no!!, pg.c) ?: (list.size / 2) else 1, null, null, if (train) Platform.Mode.PLATFORM else Platform.Mode.BOARD, train, false, new, track = sign?.first?.takeIf { !said }, sure = sign?.second == true, mark = !train || coachAt(list, no!!, pg.c) != null), if (!train) .33f else if (said) .39f else .36f, st?.let { above(it, head) }); stage.seatTag(null); return
        }
        // Before unlocking, the scene says nothing about the ticket.
        val seat = t?.seat?.takeIf { ui.open }; val st = Repo.stations[t?.from]?.takeIf { ui.open }; val rake = standing(t?.train, t?.from, mine = seat?.coach)?.coaches.orEmpty().map(::plate); val name = seat?.coach?.let(::plate) ?: ""; val list = if (seat != null && name in rake) rake else listOf("ENG", "", name, ""); val i = list.indexOf(name).coerceAtLeast(1); val (room, mine) = inside(t?.takeIf { ui.open })
        stage.platform(Platform(st?.name ?: "", st?.ta, list, if (seat != null) i else 2, room, mine, if (room != null) Platform.Mode.SEAT else Platform.Mode.PLATFORM, true, mine != null, near = if (mine != null) t?.near.orEmpty() else emptySet(), mark = seat != null), .3f, st?.let { above(it, 22f) }); stage.seatTag(mine?.let { n -> t?.where(seat ?: t.lights)?.spot?.let { "$n ${shelf(it)}" } ?: t("Seat $n", "இருக்கை $n") }, false)
    }

    /** The places a notice names, in its own order, so that a train nobody has a timetable for still has a line on the map. */
    private fun named(a: Alert): List<String> { if (a.from != null && a.to != null) return listOf(a.from!!, a.to!!); val words = " " + Fuzzy.norm(a.title + " " + a.original) + " "; return (big + listOf("KPD", "ED", "VPT", "DG", "TJ", "KMU")).mapNotNull { c -> val w = Repo.stations[c]?.let { Fuzzy.norm(town(c).takeIf { !Lang.tamil } ?: it.name).substringBefore(' ') }?.takeIf { it.length > 4 }; val i = if (w == null) -1 else words.indexOf(" $w"); if (i < 0) null else c to i }.sortedBy { it.second }.map { it.first }.distinct().take(5) }
    /** The camera work for a full-screen moment. [hit] runs on the beat when the words land. */
    suspend fun moment(m: Moment, hit: () -> Unit) = withContext(Dispatchers.Default) {
        stage.platform(null); calm(); stage.tags(emptyList(), 0f, 0f); val a = m.go?.a?.let { k -> Repo.alerts.value.firstOrNull { it.key == k } } ?: Repo.alerts.value.firstOrNull { it.train != null && it.train == m.train }; val x = Repo.tt.train(m.train) ?: a?.let { named(it) }?.takeIf { it.size > 1 }?.let { c -> Train(m.train ?: a.key, "", stops = c.mapIndexed { i, s -> Stop(s, i * 60, i * 60, i.toDouble()) }) }
        val p = x?.let { path(it.stops.map { s -> s.c }) }; if (x == null || p == null) { stage.trains(emptyList()); wide(); if (!ui.still) delay(700); stage.alarm(if (m.kind == "cancel") 1f else .35f, if (m.kind == "cancel") 0xff2414 else m.color); withContext(Dispatchers.Main) { hit() }; return@withContext }
        val r = Repo.route(x)!!; val s = Repo.statusOf(x, null, ui.now); val km = if (m.kind == "special") r.length else if (s.phase == Phase.ON) Repo.roadKm(x, r, s.km) else r.length * .32; val c = Comet(x.no, p, km, mapColor(Tone.OK, dayMap), true, true); stage.trains(listOf(c)); val f = r.at(if (m.kind == "special") r.length * .42 else km); val h = p.heading(p.at(km))
        stage.look(Look(f[0], f[1], if (m.kind == "special") 5.4f else 2.3f, if (m.kind == "special") 27f else 21f, if (m.kind == "special") 24f else h + if (m.kind == "cancel") -30f else 28f, .3f, 2.6f)); if (!ui.still) delay(900)
        stage.trains(listOf(c.copy(broken = m.kind == "cancel", color = m.color))); stage.play(m.kind, x.no) { stage.alarm(if (m.kind == "cancel") 1f else .35f, if (m.kind == "cancel") 0xff2414 else m.color); hit() }
    }
    /** The first thing anyone sees: dusk over the sea, and one train on its way from Chennai to Madurai. */
    suspend fun welcome() { calm(); stage.platform(null); stage.clock(1105, true); stage.tags(emptyList(), 0f, 0f); val p = path(listOf("MS", "MDU")) ?: return wide(); val end = Repo.route(listOf("MS", "MDU"))!!.length
        fun at(k: Double) = stage.trains(listOf(Comet("welcome", p, k, 0xffbe3d, true, true)))
        at(end * .3); stage.look(Look(11.9, 79.3, 5.2f, 20f, 30f, .24f), true); if (ui.still) return
        stage.look(Look(11.0, 78.8, 7.4f, 24f, 14f, .22f, .25f)); var k = .3; while (true) { delay(900); k += .012; if (k > .97) k = .08; at(end * k) } }
    suspend fun ring(trip: Trip?) = withContext(Dispatchers.Default) {
        stage.platform(null); calm(); stage.tags(emptyList(), 0f, 0f); val s = Repo.stations[trip?.plan?.stop ?: "MDU"] ?: return@withContext; stage.look(Look(s.lat, s.lon, 3.2f, 20f, 205f, .33f)); stage.dome(Dome(s.lat, s.lon, 38.0, 0xffd27a)); if (!ui.still) delay(700); stage.alarm(.5f, 0xffb347)
    }
}
fun ends(l: CityLine) = l.stations.first() to l.stations.last()
fun lineColor(l: CityLine, i: Int): Long = l.color?.removePrefix("#")?.toLongOrNull(16) ?: when (l.id) { "south" -> 0xff6f61; "west" -> 0x58d68d; "north" -> 0x5dade2; "mrts" -> 0xf5b041; "blue" -> 0x4aa3ff; "green" -> 0x3ccb7f; "inter" -> 0xb9a3ff; "yellow" -> 0xffd23f; else -> listOf(0xff6f61, 0x58d68d, 0x5dade2, 0xf5b041)[i % 4].toLong() }
/** How the coaches of a train stand at a station, as far as anybody has said. The scene and the words both go by this. */
fun standing(no: String?, code: String?, start: String? = null, mine: String? = no?.let { mineCoach(it, start) }): Standing? { val r = (Seen.coaches[no ?: return null] as? Ok)?.kept?.data?.takeIf { it.coaches.isNotEmpty() } ?: return null; return Repo.standing(r, Repo.tt.train(no), code, mine) }
fun coachWord(c: String) = when (plate(c)) { "ENG" -> t("Engine", "இன்ஜின்"); "GEN" -> t("Unreserved coach", "முன்பதிவில்லாப் பெட்டி"); "SLR", "SLRD", "LPR", "EOG", "PC" -> if (plate(c) == "PC") t("Pantry car", "உணவகப் பெட்டி") else t("Guard and luggage coach", "கார்டு, சரக்குப் பெட்டி"); else -> t("Coach ${plate(c)}", "பெட்டி ${plate(c)}") }
/** The coach to walk to: the one picked, else the one on the ticket, else the middle of the train. */
/** The coach that was tapped, or the one on the ticket. Null when neither is known: a coach in the middle of the train once looked like the owner's own. */
fun coachAt(l: List<String>, no: String, start: String? = null): Int? { Nav.coach?.let { if (it in l.indices) return it }; mineCoach(no, start)?.let { c -> val i = l.indexOfFirst { plate(it) == plate(c) }; if (i >= 0) return i }; return null }
/** The coach on the ticket for that very run. The chart can change it, so the ticket comes before what the journey was saved with. */
fun mineCoach(no: String, start: String? = null): String? = Repo.ticketOn(no, start)?.seat?.coach ?: Repo.trips.value.on(no, start)?.coach
