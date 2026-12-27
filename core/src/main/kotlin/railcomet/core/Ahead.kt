package railcomet.core

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A place of the phone, and how many metres off it can be. */
@Serializable data class Spotted(val lat: Double, val lon: Double, val at: String, val off: Int = 0) { val time: Instant get() = instant(at) ?: Instant.EPOCH; fun km(s: Station) = Geo.km(lat, lon, s.lat, s.lon) }
/** The server's answer about the road, measured by TomTom. [usual] is the same way at the same hour on an ordinary day. */
@Serializable data class Drive(val seconds: Int, val usual: Int? = null, val metres: Int = 0)
/** The weather at a station in the coming hours, one entry an hour from [from] on. */
@Serializable data class Sky(val from: String, val rain: List<Int?> = emptyList(), val mm: List<Double?> = emptyList(), val temp: List<Double?> = emptyList()) {
    private fun i(at: Instant) = instant(from)?.let { ((at.epochSecond - it.epochSecond) / 3600.0).let { h -> if (h < 0) null else h.toInt() } }
    /** How likely rain is around then, in per cent: the highest of the three hours. Drops that wet nobody are not rain. */
    fun rain(at: Instant): Int? { val k = i(at) ?: return null; val l = (max(0, k - 1)..k + 1).filter { it < rain.size }; if (l.isEmpty() || k >= rain.size) return null; return l.maxOf { n -> (rain[n] ?: 0).let { p -> if ((mm.getOrNull(n) ?: 0.0) < .2) min(p, 30) else p } } }
    fun temp(at: Instant): Int? = i(at)?.let { temp.getOrNull(it) }?.roundToInt()
}
@Serializable enum class By { ROAD, METRO, LOCAL, WALK }
/** One way to the station. [live] is measured traffic; everything else is the app's own estimate, and is called one. */
data class Way(val by: By, val min: Int, val km: Double, val live: Boolean = false, /** Minutes more than on an ordinary day. Null when nobody can say what is usual. */ val more: Int? = null, /** Where to get on and off a local train or the metro, and how long the ride itself takes. */ val on: Station? = null, val off: Station? = null, val ride: Int = 0)
/** One stop further down the line where the train can still be caught. */
data class Later(val at: Station, val train: Instant, val you: Instant)
enum class Here { RIGHT, WRONG, AWAY }
data class Found(val here: Here, /** Where the phone is, when that is a station. */ val station: Station?, /** How far from the station on the ticket. */ val km: Double)
/** Two journeys, one after the other. */
data class Link(val a: Outing, val b: Outing, val gap: Int, val km: Double, val need: Int) { val tight get() = gap < need }

/** One journey on a ticket. Several tickets for the same train and day are one journey. */
data class Outing(
    val tickets: List<Ticket>, val train: Train, /** The day the train leaves its first station. */ val start: LocalDate, val from: Station, val to: Station?,
    /** When it leaves the boarding station by the timetable, or by the ticket if that says an earlier time. */ val due: Instant, val arrive: Instant? = null,
    /** How many minutes later than that it is expected, and whether the railway itself said so. */ val late: Int = 0, val sure: Boolean = false,
    /** Cancelled. */ val off: Boolean = false, /** False when nobody knows the time yet, only the day. */ val timed: Boolean = true,
    /** How late it is expected at the end, when that is known apart from the start. */ val behind: Int? = null,
) {
    val id get() = "${train.no}|$start|${from.code}"
    val ticket get() = tickets.first()
    /** Booked for somebody else. The page stays, the reminders do not. */
    val hush get() = tickets.all { it.hush }
    val leaves: Instant get() = due.plusSeconds(max(0, late) * 60L)
    /** The time to plan by: the timetable's, or the railway's own new one. What others report about lateness is said beside it, because a late train can make up time. */
    val plan: Instant get() = if (sure && timed) leaves else due
    /** When it is expected at the last station of the ticket. */
    val reach: Instant? get() = arrive?.plusSeconds(max(0, behind ?: late) * 60L)
    /** A train in the small hours belongs to the evening before, whatever the date on the ticket says. */
    val night get() = timed && plan.ist().hour < 4
    val day: LocalDate get() = plan.ist().toLocalDate()
    /** The day its owner has to get ready. */
    val eve: LocalDate get() = if (night) day.minusDays(1) else day
    /** Somebody on the ticket has no seat yet, and the chart can still change that. */
    val open get() = tickets.any(Ahead::open)
    /** The chart is made and nobody on these tickets may travel with them. */
    val stuck get() = tickets.all { k -> k.chart == true && k.states.isNotEmpty() && k.states.all { it.stand == Stand.WAITING || it.stand == Stand.GONE } }
}

/** What there is to say. The calm ones wait for the end of the quiet hours; without the others the train would be missed. */
enum class Tell(val calm: Boolean = false) { TWO(true), TATKAL(true), ONE(true), TODAY(true), CHART(true), CHANGED(true), LINK(true), READY, GO, HOLD, RISK, WRONG, THERE, WAKE }
/** How the day of the journey stands right now: the one thing its page says in large letters. */
enum class Step { OFF, STUCK, GONE, RIDING, THERE, WRONG, RISK, LEFT, NOW, SOON, LATER, BLIND }
data class Cue(val what: Tell, val at: Instant, val until: Instant)
data class Word(val what: Tell, val key: String, val title: String, val text: String, /** What is remembered about it: the leaving time that was named, or when it was said. */ val mark: String)
/** Everything the rules look at besides the journey itself. */
data class Facts(
    val now: Instant, /** How long before the train its owner wants to be there. */ val early: Int = 30, val quiet: Quiet = Quiet(on = false), val spot: Spotted? = null, val way: Way? = null, val rain: Int? = null, val link: Link? = null,
    /** An alarm for the arrival is set. */ val alarm: Boolean = false, /** What has been said already, and what was said about leaving. */ val told: Map<String, String> = emptyMap(),
    /** The platform, in words that already say how sure they are. */ val platform: String? = null, /** Where the way begins, when that is not where the phone is now. */ val from: String? = null,
) {
    /** Still on the train before this one. */
    val riding get() = link?.a?.reach?.let { now.isBefore(it) } ?: false
    /** Where the phone is, when that was seen in the last twenty minutes. */
    val fresh get() = spot?.takeIf { now.epochSecond - it.time.epochSecond in -60..1200 }
}

/**
 * Thinks ahead for a saved ticket, so that nobody forgets the journey, goes to the wrong station or sets off too late.
 * Rules only: the app brings the facts, and everything here can be tested without a phone.
 */
object Ahead {
    // ---- Stations that are mixed up
    /** The big stations of one city. Whoever hears "Chennai" goes to one of them, and it is often the wrong one. */
    val CITIES = listOf(listOf("MS", "MAS", "TBM", "MSB", "PER"), listOf("MDU", "KON"), listOf("CBE", "CBF", "PTJ"), listOf("TPJ", "TP", "TPTN", "SRGM"), listOf("SA", "SXT", "SAMT"), listOf("TEN", "TYT"), listOf("NCJ", "NJT"), listOf("KPD", "VLR"), listOf("CUPJ", "TDPR"),
        listOf("SBC", "YPR", "SMVB", "BNC", "KJM"), listOf("ERS", "ERN"), listOf("TVC", "TVCN"), listOf("SC", "HYB", "KCG", "CHZ"), listOf("TPTY", "RU"), listOf("CSMT", "LTT", "DR", "PNVL"), listOf("NDLS", "NZM"), listOf("HWH", "SHM", "SRC"))
    private const val SAME = .75 // stations closer together than this are one place, such as Chennai Central and Park
    fun twins(s: Station, all: StationIndex): List<Station> = CITIES.firstOrNull { s.code in it }.orEmpty().filter { it != s.code }.mapNotNull { all[it] }.filter { Geo.km(s.lat, s.lon, it.lat, it.lon) > SAME }
    /** The station somebody would go to by mistake: one where this train does not stop. */
    fun mixedUp(o: Outing, all: StationIndex): Station? = twins(o.from, all).firstOrNull { o.train.index(it.code) < 0 }
    fun here(p: Spotted, o: Outing, all: StationIndex): Found {
        val km = p.km(o.from); if (km * 1000 <= 700 + min(p.off, 200)) return Found(Here.RIGHT, o.from, km)
        // A rough place could be on either side of the tracks or a street away, so nothing is claimed from one.
        val near = if (p.off > 250) null else twins(o.from, all).minByOrNull { p.km(it) }?.takeIf { p.km(it) <= .45 }; return if (near != null) Found(Here.WRONG, near, km) else Found(Here.AWAY, null, km)
    }

    // ---- How long the way takes
    /** By road without live traffic. The speeds are what TomTom measured in Chennai in 2025, 17.7 km/h in the morning rush and 14.6 in the evening; a way is about a third longer than the straight line. Five minutes are for finding an auto. */
    fun road(km: Double, at: Instant): Int {
        val r = max(.3, km * 1.35); val city = when (at.ist().hour) { in 8..10 -> 17.5; in 17..20 -> 14.5; in 11..16 -> 20.0; 7, 21, 22 -> 23.0; else -> 30.0 }
        return ceil((min(r, 15.0) / city + (r - 15).coerceIn(0.0, 25.0) / min(34.0, city * 1.7) + max(0.0, r - 40) / 48) * 60).toInt() + 5
    }
    private fun walk(km: Double) = ceil(km * 1.3 / 4.5 * 60).toInt()
    /** A local train or the metro, without a change. The ride is worked out from the line's length, not from a timetable, and is always called an estimate. */
    private fun rail(p: Spotted, to: Station, at: Instant, by: By, net: City, find: (String) -> Station?): Way? {
        if (at.ist().hour !in (if (by == By.METRO) 5..22 else 4..23)) return null; val own = net.stations.associateBy { it.code }
        return net.lines.mapNotNull { l ->
            val s = l.stations.mapNotNull { own[it] ?: find(it) }; val b = s.minByOrNull { Geo.km(it.lat, it.lon, to.lat, to.lon) } ?: return@mapNotNull null; val out = Geo.km(b.lat, b.lon, to.lat, to.lon); if (out > SAME) return@mapNotNull null
            val a = s.minByOrNull { p.km(it) }!!; val into = p.km(a); if (a == b || into > 5 || into + 1 > p.km(to)) return@mapNotNull null
            val i = s.indexOf(a); val j = s.indexOf(b); val km = s.subList(min(i, j), max(i, j) + 1).zipWithNext { x, y -> Geo.km(x.lat, x.lon, y.lat, y.lon) }.sum() * 1.1; if (km < 2.5) return@mapNotNull null
            val ride = ceil(km / (if (by == By.METRO) 33 else 30) * 60).toInt(); Way(by, (if (into <= 1.2) walk(into) else road(into, at)) + (if (by == By.METRO) 7 else 10) + ride + 3 + walk(out), km, on = a, off = b, ride = ride)
        }.minByOrNull { it.min }
    }
    /** Every sensible way to the station, the road first. A long way is straighter than one through a city. [at] is about when the way is made. */
    fun ways(p: Spotted, to: Station, at: Instant, city: City, metro: City, all: StationIndex, live: Drive? = null): List<Way> {
        val km = p.km(to); val est = road(km, at); val r = if (live == null) Way(By.ROAD, est, min(km * 1.35, 20 + km * 1.15)) else { val m = ceil(live.seconds / 60.0).toInt(); Way(By.ROAD, m, live.metres / 1000.0, true, live.usual?.let { ((live.seconds - it) / 60.0).roundToInt() }) }
        return listOfNotNull(Way(By.WALK, walk(km), km * 1.3).takeIf { km <= 1.6 }, r, rail(p, to, at, By.METRO, metro) { all[it] }, rail(p, to, at, By.LOCAL, city) { all[it] })
    }
    /** What is added to a way because no forecast is exact. */
    fun spare(w: Way, rain: Int? = null) = (if (w.by == By.WALK) 5 else max(10, w.min * (if (w.live) 10 else 20) / 100)).coerceAtMost(45) + if (w.by == By.ROAD && (rain ?: 0) >= 60) 10 else 0

    // ---- When to leave
    /** How much lateness can be relied on. A new time from the railway counts in full. Any other late train can make up time, so a quarter of an hour is kept back. */
    fun counts(late: Int, sure: Boolean) = if (sure) max(0, late) else if (late >= 30) late - 15 else 0
    /** When to be at the station. */
    fun goal(o: Outing, early: Int): Instant = o.due.plusSeconds((counts(o.late, o.sure) - early) * 60L)
    /** From further away than this nobody comes by road alone. No leaving time is worked out then, only how far it is. */
    const val FAR = 200
    /** The least time somebody needs to get there. From far away they may fly, so it is called too late only when even that would not do. */
    fun need(w: Way): Int = if (w.km > FAR) min(w.min, 300 + (w.km / 12).roundToInt()) else w.min
    /** The minutes until the train can really be gone. */
    fun remaining(o: Outing, now: Instant): Int = ((o.due.epochSecond - now.epochSecond) / 60).toInt() + counts(o.late, o.sure)
    /** Whether they are at the station, as far as anybody knows. Whoever only passed by hours before, or has gone home once more, still has to hear when to leave. */
    private fun been(o: Outing, f: Facts): Boolean { val mark = f.told[key(o, Tell.THERE)] ?: return false; if (f.fresh?.let { it.off <= 250 && it.km(o.from) > 1.2 } == true) return false
        val go = go(o, f) ?: goal(o, f.early).minusSeconds(3600); return instant(mark)?.isBefore(minOf(go.minusSeconds(2400), goal(o, 120))) != true }
    private fun five(t: Instant) = Instant.ofEpochSecond(Math.floorDiv(t.epochSecond, 300L) * 300)
    /** When to set off, on a full five minutes. Null when nobody knows how far it is. */
    fun go(o: Outing, f: Facts): Instant? = f.way?.takeIf { o.timed && it.km <= FAR }?.let { five(goal(o, f.early).minusSeconds((it.min + spare(it, f.rain)) * 60L)) }
    /** The hours in which the phone's place and the traffic matter. */
    fun hot(o: Outing, f: Facts): Boolean = o.timed && !o.off && !f.riding && f.now.isAfter((go(o, f) ?: goal(o, f.early).minusSeconds(3600)).minusSeconds(3 * 3600)) && f.now.isBefore(o.leaves)
    /** Stops further on where the train can still be reached, when it is too late for the station on the ticket. */
    fun later(o: Outing, p: Spotted, now: Instant, all: StationIndex): List<Later> {
        val i = o.train.index(o.from.code); val zero = o.train.stops.getOrNull(i)?.at ?: return emptyList()
        return o.train.stops.drop(i + 1).dropLast(1).filter { it.c != o.to?.code }.mapNotNull { s -> val x = all[s.c] ?: return@mapNotNull null; val km = p.km(x); if (km > 150) return@mapNotNull null; val there = o.due.plusSeconds(((s.at ?: return@mapNotNull null) - zero + counts(o.late, o.sure)) * 60L); val you = now.plusSeconds(road(km, now) * 60L); if (you.plusSeconds(600).isAfter(there)) null else Later(x, there, you) }.take(2)
    }

    // ---- What the railway does before the train leaves
    /** When the first chart should be ready, by the rule of December 2025: at eight in the evening before for trains that start from 05:01 to 14:00, ten hours before for all others. */
    fun chart(x: Train, start: LocalDate): Instant? { val m = x.stops.firstOrNull()?.at ?: return null; val zero = start.atStartOfDay(IST).toInstant(); return if (m in 301..840) zero.minusSeconds(4 * 3600) else zero.plusSeconds((m - 600) * 60L) }
    /** Tatkal opens the day before the train starts: at ten for air-conditioned classes, at eleven for the others. */
    fun tatkal(o: Outing): Instant = o.start.minusDays(1).atTime(if (o.ticket.cls in setOf("1A", "2A", "3A", "3E", "CC", "EC", "EA", "EV", "VS", "VC")) 10 else 11, 0).atZone(IST).toInstant()
    fun open(k: Ticket) = !k.cancelled && k.chart != true && k.states.any { it.stand == Stand.WAITING || it.stand == Stand.SHARED || (it.stand == Stand.SURE && it.coach == null) }
    private fun waiting(o: Outing) = o.tickets.any { k -> k.chart != true && k.states.any { it.stand == Stand.WAITING && it.list != "TQWL" && it.list != "CKWL" } }
    /** The time on the ticket and in the timetable, in minutes of the day, when they are not the same. A ticket whose boarding station was moved carries the old station's time. */
    fun differs(k: Ticket, x: Train): Pair<Int, Int>? {
        if (k.moved) return null; val a = k.dep?.split(':')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 }?.let { it[0] * 60 + it[1] } ?: return null; val b = x.stop(k.from ?: "")?.at?.rem(1440) ?: return null
        val gap = apart(a, b); return if (kotlin.math.abs(gap) >= 3) a to b else null
    }
    private fun apart(a: Int, b: Int) = Math.floorMod(a - b + 720, 1440) - 720
    /** So far apart that it is no new timetable: one of the two is wrong, or the number of the train is. */
    fun far(a: Int, b: Int) = kotlin.math.abs(apart(a, b)) > 240
    /** How many minutes later than planned the train leaves its first station, when the railway has given it a new time: "14:10" on the same day, or a full date and time. */
    fun moved(new: String?, x: Train, start: LocalDate): Int? { val was = x.stops.firstOrNull()?.at ?: return null; val m = instant(new)?.let { ((it.epochSecond - start.atStartOfDay(IST).toEpochSecond()) / 60).toInt() } ?: new?.split(':')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 }?.let { it[0] * 60 + it[1] } ?: return null; return (m - was).takeIf { it in -180..2880 } }
    /** What the railway's own notices change about this run: whether it does not call at [code] any more, and by how many minutes it was moved. */
    fun notices(l: List<Alert>, x: Train, start: LocalDate, code: String, tt: Timetable): Pair<Boolean, Int?> {
        val mine = l.filter { it.train == x.no && it.state != AlertState.RESTORED && !it.loose && start.toString() in it.dates }; val m = Matcher(tt)
        val off = mine.any { a -> a.kind == Kind.CANCELLED || code in m.lost(RailEvent(a.key, a.kind, a.train, dates = a.dates, from = a.from, to = a.to, skips = a.skips, source = a.source, fetchedAt = a.fetchedAt), x) }
        return off to mine.filter { it.kind == Kind.RESCHEDULED && it.newTime != null }.maxByOrNull { it.eventAt }?.let { moved(it.newTime, x, start) }
    }
    /** The lateness to go by: the railway's new time, unless a report says the train is even later. */
    fun lateness(moved: Int?, late: Int?): Pair<Int, Boolean> = if (moved != null && (late == null || late <= moved + 15)) moved to true else (late ?: 0) to false
    /** Puts a journey together. [late] and [sure] come from the reports, [off] from the notices. */
    fun outing(l: List<Ticket>, x: Train, start: LocalDate, all: StationIndex, late: Int = 0, sure: Boolean = false, off: Boolean = false, behind: Int? = null): Outing? {
        val k = l.sortedBy { it.seat == null }.firstOrNull() ?: return null; val from = all[k.from] ?: return null; val day = k.day ?: return null; val s = x.stop(from.code)
        // A train that the railway lets leave earlier is earlier at every stop.
        val zero = start.atStartOfDay(IST).toInstant().plusSeconds((if (sure) min(0, late) else 0) * 60L); val said = k.dep?.takeIf { !k.moved }?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
        // Two times a little apart can stand on both sides of midnight. Two far apart are a mistake somewhere, and then both belong to the day on the ticket.
        val own = said?.let { day.atTime(it).atZone(IST).toInstant() }; val due = s?.at?.let { m -> val z = zero.plusSeconds(m * 60L); differs(k, x)?.let { (a, b) -> val gap = apart(a, b); if (far(a, b)) minOf(z, own ?: z) else z.plusSeconds(min(0, gap) * 60L) } ?: z } ?: own
        val arrive = x.stop(k.to ?: "")?.arr?.takeIf { s != null }?.let { zero.plusSeconds(it * 60L) }
        return Outing(listOf(k) + l.filter { it !== k }, x, start, from, all[k.to], due ?: day.atTime(12, 0).atZone(IST).toInstant(), arrive, max(0, late), sure, off, due != null, behind)
    }
    /** A journey that goes on with another train. Two tickets for the same hours are a choice, not a journey. Whether it is one shows in the timetable, how much time is left in what is expected now. */
    fun link(l: List<Outing>, b: Outing): Link? = l.filter { a -> a.id != b.id && a.to != null && a.arrive != null && !a.off && !b.off && b.timed && b.due.epochSecond - a.arrive.epochSecond in 0..43_200 }.map { a -> val gap = ((b.plan.epochSecond - a.reach!!.epochSecond) / 60).toInt(); val km = Geo.km(a.to!!.lat, a.to.lon, b.from.lat, b.from.lon).let { if (a.to.code == b.from.code) 0.0 else it }; Link(a, b, gap, km, if (km < .3) 45 else road(km, a.reach!!) + 60) }.minByOrNull { b.due.epochSecond - it.a.arrive!!.epochSecond }

    /** When to get up for an early train: three quarters of an hour before leaving. Null when nobody has to be woken for it. */
    fun rise(o: Outing, f: Facts): Instant? = (go(o, f) ?: goal(o, f.early).minusSeconds(3600).takeIf { o.timed })?.takeIf { it.ist().hour in 2..7 }?.let { five(it.minusSeconds(2700)) }

    // ---- What to say, and when
    /** The reminders whose time can be known beforehand. */
    fun moments(o: Outing, f: Facts): List<Cue> {
        fun at(d: LocalDate, h: Int, m: Int = 0) = d.atTime(h, m).atZone(IST).toInstant()
        val go = go(o, f); val last = go ?: goal(o, f.early).minusSeconds(3600); val out = ArrayList<Cue>()
        out += Cue(Tell.TWO, at(o.eve.minusDays(2), 10), at(o.eve.minusDays(1), 0)); out += Cue(Tell.ONE, at(o.eve.minusDays(1), 19), at(o.eve, 0))
        if (waiting(o) && !o.stuck) tatkal(o).let { out += Cue(Tell.TATKAL, it.minusSeconds(1800), it.plusSeconds(3600)) }
        if (!o.timed) return out
        if (last.isAfter(at(o.eve, 10))) out += Cue(Tell.TODAY, at(o.eve, 8), last.minusSeconds(3600))
        if (o.open) chart(o.train, o.start)?.let { out += Cue(Tell.CHART, it.plusSeconds(1200), o.due.minusSeconds(1800)) }
        if (f.riding) Unit
        else if (go != null) { out += Cue(Tell.READY, go.minusSeconds(2400), go); out += Cue(Tell.GO, go, maxOf(go.plusSeconds(1500), goal(o, 0).minusSeconds((f.way!!.min + 5) * 60L))) }
        else goal(o, f.early).let { out += Cue(Tell.READY, it.minusSeconds(2 * 3600), it.minusSeconds(1800)) }
        val a = o.reach; if (a != null && !f.alarm && !o.stuck && (a.epochSecond - o.due.epochSecond) >= 2 * 3600 && a.ist().hour.let { it >= 21 || it < 8 }) out += Cue(Tell.WAKE, o.leaves.plusSeconds(600), minOf(o.leaves.plusSeconds(3 * 3600), a.minusSeconds(3600)))
        return out
    }
    /** That moment, or the end of the quiet hours it falls into. */
    fun wake(at: Instant, q: Quiet) = quietEnd(at, q)
    private fun quietEnd(at: Instant, q: Quiet): Instant { val z = at.ist(); val m = z.hour * 60 + z.minute; if (!q.on || !Matcher.within(m, q.from, q.to)) return at; return at.plusSeconds(Math.floorMod(q.to - m, 1440) * 60L) }
    fun asleep(now: Instant, q: Quiet) = quietEnd(now, q).isAfter(now)
    /** Its owner has said that they are on their way. */
    const val LEFT = "LEFT"
    fun key(o: Outing, w: Tell, more: String = "") = "${o.id}|$w$more"
    /** Everything that should be said now and has not been, the most pressing first. */
    fun say(o: Outing, f: Facts, all: StationIndex): List<Word> {
        if (o.off || o.hush || f.now.isAfter(o.leaves.plusSeconds(4 * 3600))) return emptyList(); val out = ArrayList<Word>(); val now = f.now; val still = asleep(now, f.quiet); val go = go(o, f)
        fun add(w: Tell, title: String, text: String, more: String = "") { val k = key(o, w, more); if (k !in f.told && !(w.calm && still)) out += Word(w, k, title, text, if (w == Tell.READY || w == Tell.GO || w == Tell.HOLD) go?.toString() ?: "" else now.toString()) }
        val fresh = f.fresh; val at = fresh?.let { here(it, o, all) }; val left = (o.leaves.epochSecond - now.epochSecond) / 60; val there = at?.here == Here.RIGHT || been(o, f); val lag = lag(o); val gone = "${o.id}|$LEFT" in f.told; val name = o.train.name
        // Where the phone is
        if (o.timed && !o.stuck && left in 0..180) {
            if (at?.here == Here.RIGHT) add(Tell.THERE, t("You are at ${o.from.label}", "${o.from.label} வந்துவிட்டீர்கள்"), listOfNotNull(if (lag == null) t("$name leaves in ${span(left.toInt())}.", "$name புறப்பட இன்னும் ${span(left.toInt())}.") else departs(o), f.platform, coach(o)).joinToString(" "))
            if (at?.here == Here.WRONG && at.station != null) { val s = at.station; val stop = o.train.stop(s.code)?.at?.let { m -> o.train.stop(o.from.code)?.at?.let { z -> o.plan.plusSeconds((m - z) * 60L) } }?.takeIf { it.isAfter(o.plan) }; add(Tell.WRONG, t("This is ${s.label}. Your train leaves from ${o.from.label}", "இது ${s.label}. உங்கள் ரயில் புறப்படுவது ${o.from.label}"),
                listOfNotNull(t("$name leaves ${o.from.label} at ${hm(o.plan)}, ${dist(at.km)} from here, about ${span(road(at.km, now))} by road.", "$name ${hm(o.plan)}-க்கு ${o.from.label}-இலிருந்து புறப்படும்; இங்கிருந்து ${dist(at.km)}, சாலை வழி சுமார் ${span(road(at.km, now))}."), lag, stop?.let { t("It also stops here at ${hm(it)}, but your ticket is from ${o.from.label}.", "இது இங்கும் ${hm(it)}-க்கு நிற்கும்; ஆனால் உங்கள் டிக்கெட் ${o.from.label}-இலிருந்து.") }).joinToString(" "), s.code) }
        }
        val w = f.way
        if (o.timed && !o.stuck && !there && !f.riding && w != null && left > 0) {
            val need = need(w) + 3; val away = w.km > FAR; val last = remaining(o, now); val said = f.told.filterKeys { k -> listOf(Tell.READY, Tell.GO, Tell.HOLD).any { k.startsWith(key(o, it)) } }.values.mapNotNull(::instant).maxOrNull()
            if (fresh != null && at?.here != Here.WRONG && last < need && (go == null || now.isAfter(go))) { val l = later(o, fresh, now, all); add(Tell.RISK, t("You may not reach ${o.from.label} in time", "${o.from.label} சரியான நேரத்தில் அடைய முடியாமல் போகலாம்"),
                (if (away) t("You are about ${dist(w.km)} away, and the train can leave in ${span(last)}.", "சுமார் ${dist(w.km)} தொலைவில் உள்ளீர்கள்; ரயில் புறப்பட ${span(last)}.") else if (lag == null) t("The way takes about ${span(w.min)} and the train leaves in ${span(last)}.", "வழி சுமார் ${span(w.min)}; ரயில் புறப்பட ${span(last)}.") else t("The way takes about ${span(w.min)}. The train is late, but it can leave in ${span(last)}.", "வழி சுமார் ${span(w.min)}. ரயில் தாமதம்; ஆனால் ${span(last)}-இல் புறப்படலாம்.")) + (if (l.isEmpty()) "" else " " + l.joinToString(" ") { t("You could still catch it at ${it.at.label}: it is due there at ${hm(it.train)}, and you could be there around ${hm(it.you)}.", "${it.at.label}-இல் ஏறலாம்: அங்கு ரயில் ${hm(it.train)}, நீங்கள் சுமார் ${hm(it.you)}.") } + " " + moveRule())) }
            else if (go != null && said != null && !gone && counts(o.late, o.sure) > 0 && go.epochSecond - said.epochSecond >= 1200 && now.isBefore(go.minusSeconds(600))) add(Tell.HOLD, t("You can leave later, by ${hm(go)}", "பின்னர் புறப்படலாம், ${hm(go)}-க்குள்"), t("$name is ${span(o.late)} late. ", "$name ${span(o.late)} தாமதம். ") + if (o.sure) t("The railway gave the new time.", "புதிய நேரத்தை ரயில்வே தந்தது.") else t("A late train can make up time, so 15 min are kept in reserve.", "தாமதமான ரயில் நேரத்தை ஈடுகட்டலாம்; அதனால் 15 நிமிடம் கையிருப்பு."), hm(go))
        }
        // What the clock says
        for (m in moments(o, f)) { if (now.isBefore(m.at) || !now.isBefore(m.until)) continue
            // Whoever has just put the ticket in knows about it.
            if (m.what in setOf(Tell.TWO, Tell.ONE, Tell.TODAY, Tell.CHART) && o.tickets.all { (instant(it.importedAt) ?: Instant.EPOCH).isAfter(m.at) }) continue; if (o.stuck && m.what != Tell.TWO && m.what != Tell.ONE && m.what != Tell.TODAY) continue; if ((there || gone) && m.what in setOf(Tell.READY, Tell.GO, Tell.TODAY)) continue
            when (m.what) {
                Tell.TWO -> add(m.what, t("In 2 days: $name", "இன்னும் 2 நாளில்: $name"), listOfNotNull(leaving(o, now, all), coach(o), chartLine(o, now)).joinToString(" "))
                Tell.ONE -> add(m.what, (if (o.night) t("Tomorrow night: ", "நாளை இரவு: ") else t("Tomorrow: ", "நாளை: ")) + name + if (o.timed) ", ${hm(o.plan)}" else "", listOfNotNull(leaving(o, now, all), wayLine(o, f, go), rise(o, f)?.let { r -> t("Set an alarm for ${hm(r)}.", "${hm(r)}-க்கு அலாரம் வைக்கவும்.") }, coach(o), chartLine(o, now), t("Take an original ID card", "அசல் அடையாள அட்டை") + (if (o.arrive != null && o.arrive.ist().toLocalDate() != o.eve) t(" and charge your phone.", ", சார்ஜ் ஆன மொபைல் எடுத்துச் செல்லவும்.") else t(".", " எடுத்துச் செல்லவும்."))).joinToString(" "))
                Tell.TODAY -> add(m.what, (if (o.night) t("Tonight: ", "இன்று இரவு: ") else t("Today: ", "இன்று: ")) + "$name, ${hm(o.plan)}", listOfNotNull(leaving(o, now, all), wayLine(o, f, go), coach(o), chartLine(o, now)).joinToString(" "))
                Tell.TATKAL -> add(m.what, t("Still on the waiting list for $name", "$name: இன்னும் காத்திருப்புப் பட்டியலில்"), t("Tatkal seats for this train open at ${hm(tatkal(o))} today, on IRCTC and at the counters. Your waiting ticket stays as it is.", "இந்த ரயிலின் தத்கால் இடங்கள் இன்று ${hm(tatkal(o))}-க்கு IRCTC-யிலும் கவுண்டர்களிலும் திறக்கும். உங்கள் காத்திருப்பு டிக்கெட் அப்படியே இருக்கும்."))
                Tell.CHART -> add(m.what, t("The chart for $name should be ready", "$name அட்டவணை தயாராகியிருக்கும்"), t("${status(o)} Tap to check the PNR for your coach and berth.", "${status(o)} பெட்டி, படுக்கையை அறிய தட்டி PNR-ஐச் சரிபார்க்கவும்."))
                Tell.READY -> if (go == null) add(m.what, t("Plan your way to ${o.from.label}", "${o.from.label} செல்லத் திட்டமிடவும்"), departs(o) + " " + toStation(o, all) + " " + t("Tap to see when to leave.", "எப்போது புறப்படுவது என்று பார்க்கத் தட்டவும்."))
                    else if (left > 0) add(m.what, span(((go.epochSecond - now.epochSecond) / 60).toInt().coerceAtLeast(1)).let { t("Leave in $it, by ${hm(go)}", "$it கழித்து, ${hm(go)}-க்குள் புறப்படவும்") }, listOfNotNull(toStation(o, all), way(f), rain(f)).joinToString(" "))
                Tell.GO -> if (left > 0) add(m.what, t("Time to leave for ${o.from.label}", "${o.from.label} நோக்கிப் புறப்படும் நேரம்"), listOfNotNull(way(f), departs(o), mixedUp(o, all)?.let { t("Not from ${it.label}.", "${it.label}-இலிருந்து அல்ல.") }, f.platform?.let { p -> p + (coach(o)?.let { " $it" } ?: "") }, rain(f)).joinToString(" "))
                Tell.WAKE -> add(m.what, t("Shall Railcomet wake you before ${o.to?.label}?", "${o.to?.label} வருமுன் Railcomet எழுப்பட்டுமா?"), t("Your train is expected there at ${hm(o.reach!!)}. Tap to set the alarm.", "ரயில் அங்கு வரும் நேரம் ${hm(o.reach!!)}. அலாரம் வைக்கத் தட்டவும்."))
                else -> {} } }
        // Whatever does not fit together
        if (now.isBefore(o.due)) { o.tickets.firstNotNullOfOrNull { differs(it, o.train) }?.let { (a, b) -> add(Tell.CHANGED, t("Two times for $name", "$name: இரண்டு நேரங்கள்"), times(o, a, b), "$a-$b") }
            f.link?.takeIf { it.tight && !o.stuck }?.let { add(Tell.LINK, t("A tight change to $name", "$name மாற நேரம் குறைவு"), change(it), it.a.id + if (it.gap < 0) "!" else "") } }
        val order = listOf(Tell.WRONG, Tell.RISK, Tell.GO, Tell.READY, Tell.HOLD, Tell.THERE, Tell.WAKE); return out.sortedBy { order.indexOf(it.what).let { i -> if (i < 0) 99 else i } }
    }
    /** What is remembered after something was said. Whoever was told to leave later has to hear once more when it is time. Journeys long past are forgotten. */
    fun note(told: Map<String, String>, l: List<Word>, now: Instant): Map<String, String> { val old = now.ist().toLocalDate().minusDays(6).toString(); return (told - l.filter { it.what == Tell.HOLD }.map { it.key.substringBeforeLast('|') + "|" + Tell.GO }.toSet() + l.associate { it.key to it.mark }).filterKeys { (it.split('|').getOrNull(1) ?: "") >= old } }
    /** When it is worth looking again. [often] is for a phone that can say where it is or how the traffic runs while the app is closed. */
    fun next(o: Outing, f: Facts, often: Boolean = true): Instant? {
        if (o.off || o.hush || !f.now.isBefore(o.leaves.plusSeconds(3 * 3600))) return null; val l = moments(o, f).filter { key(o, it.what) !in f.told }.map { m -> if (m.what.calm) quietEnd(maxOf(m.at, f.now), f.quiet) else m.at }.filter { it.isAfter(f.now) }.toMutableList()
        if (often && hot(o, f) && !been(o, f)) { val go = go(o, f); l += f.now.plusSeconds(if (go != null && f.now.isBefore(go.minusSeconds(3600))) 1200 else 600) }; return l.minOrNull()
    }

    /** The chart has come and says where they sit. */
    fun charted(o: Outing, now: Instant): Word = Word(Tell.CHART, key(o, Tell.CHART), if (o.stuck) t("No seat on ${o.train.name}", "${o.train.name}: இடம் இல்லை") else t("The chart for ${o.train.name} is ready", "${o.train.name} அட்டவணை தயார்"),
        if (o.stuck) status(o) else listOfNotNull(coach(o), t("Tap to see your berth on the ticket.", "உங்கள் படுக்கையை டிக்கெட்டில் பார்க்கத் தட்டவும்.")).joinToString(" "), now.toString())

    fun step(o: Outing, f: Facts, all: StationIndex): Step {
        if (o.off) return Step.OFF; if (!f.now.isBefore(if (o.timed) o.leaves else o.day.plusDays(1).atStartOfDay(IST).toInstant())) return Step.GONE; if (o.stuck) return Step.STUCK; if (!o.timed || o.hush) return Step.BLIND; if (f.riding) return Step.RIDING
        val left = (o.leaves.epochSecond - f.now.epochSecond) / 60; val fresh = f.fresh; val at = fresh?.takeIf { left <= 180 }?.let { here(it, o, all) }
        if (at?.here == Here.WRONG) return Step.WRONG; if (at?.here == Here.RIGHT || (left <= 180 && been(o, f))) return Step.THERE
        val w = f.way ?: return Step.BLIND; val go = go(o, f); if (fresh != null && remaining(o, f.now) < need(w) + 3 && (go == null || f.now.isAfter(go))) return Step.RISK; if (go == null) return Step.BLIND
        return if ("${o.id}|$LEFT" in f.told) Step.LEFT else if (!f.now.isBefore(go)) Step.NOW else if (go.epochSecond - f.now.epochSecond <= 12 * 3600) Step.SOON else Step.LATER
    }
    /** The reminders that are still to come, with the time each will be heard. */
    fun upcoming(o: Outing, f: Facts): List<Pair<Tell, Instant>> = if (o.off || o.stuck || o.hush) emptyList() else moments(o, f).filter { key(o, it.what) !in f.told && it.until.isAfter(f.now) && it.at.isAfter(f.now) && !(it.what in setOf(Tell.READY, Tell.GO) && "${o.id}|$LEFT" in f.told) }.map { it.what to if (it.what.calm) quietEnd(it.at, f.quiet) else it.at }.sortedBy { it.second }

    // ---- The words
    private val WEEK_EN = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"); private val WEEK_TA = listOf("திங்கள்", "செவ்வாய்", "புதன்", "வியாழன்", "வெள்ளி", "சனி", "ஞாயிறு")
    fun date(d: LocalDate) = (if (Lang.tamil) WEEK_TA else WEEK_EN)[d.dayOfWeek.value - 1] + " " + day(d)
    /** "45 min", "2 h", "2 h 10 min". */
    fun span(min: Int): String { val m = max(0, min); return if (m < 60) t("$m min", "$m நிமிடம்") else if (m % 60 == 0) t("${m / 60} h", "${m / 60} மணி நேரம்") else t("${m / 60} h ${m % 60} min", "${m / 60} மணி ${m % 60} நிமிடம்") }
    fun dist(km: Double): String = if (km < .95) t("${max(50, (km * 20).roundToInt() * 50)} m", "${max(50, (km * 20).roundToInt() * 50)} மீ") else if (km < 10) t("%.1f km".format(java.util.Locale.ROOT, km), "%.1f கி.மீ".format(java.util.Locale.ROOT, km)) else t("${km.roundToInt()} km", "${km.roundToInt()} கி.மீ")
    /** What is only reported about lateness. */
    private fun lag(o: Outing): String? = if (o.sure || o.late < 5 || !o.timed) null else t("It is reported ${span(o.late)} late, so perhaps around ${hm(o.leaves)}.", "${span(o.late)} தாமதம் எனத் தகவல்; சுமார் ${hm(o.leaves)} ஆகலாம்.")
    /** When it leaves, and beside that what others report. A reported lateness is never said as the leaving time itself: whoever plans by it misses a train that has caught up. */
    fun departs(o: Outing): String = listOfNotNull(t("${o.train.name} leaves at ${hm(o.plan)}.", "${o.train.name} ${hm(o.plan)}-க்குப் புறப்படும்."), lag(o)).joinToString(" ")
    /** The leaving time the way people say it. "00:15 on 5 January" sends many people to the station a day late, so a train after midnight is said to be one. */
    fun whenever(o: Outing, now: Instant): String { val today = now.ist().toLocalDate(); val m = hm(o.plan); if (!o.timed) return if (o.day == today) t("today", "இன்று") else if (o.day == today.plusDays(1)) t("tomorrow", "நாளை") else t("on ${date(o.day)}", "${date(o.day)}")
        return if (o.night && today != o.day) { if (today == o.eve) t("tonight at $m, after midnight (${date(o.day)})", "இன்று நள்ளிரவுக்குப் பின் $m (${date(o.day)})") else t("at $m in the night from ${date(o.eve)} to ${date(o.day)}", "${date(o.eve)} நள்ளிரவுக்குப் பின் $m (${date(o.day)})") }
        else if (o.day == today) t("today at $m", "இன்று $m") else if (o.day == today.plusDays(1)) t("tomorrow at $m", "நாளை $m") else t("on ${date(o.day)} at $m", "${date(o.day)} $m") }
    private fun toStation(o: Outing, all: StationIndex) = mixedUp(o, all).let { x -> if (x == null) t("From ${o.from.label}.", "${o.from.label}-இலிருந்து.") else t("From ${o.from.label}, not ${x.label}.", "${o.from.label}-இலிருந்து; ${x.label} அல்ல.") }
    private fun leaving(o: Outing, now: Instant, all: StationIndex): String { val x = mixedUp(o, all); val not = if (x == null) "" else t(", not ${x.label}", " (${x.label} அல்ல)"); val time = if (o.timed) "" else t(" The time is not known yet; look at your ticket.", " நேரம் இன்னும் தெரியவில்லை; டிக்கெட்டைப் பார்க்கவும்."); return t("It leaves ${whenever(o, now)} from ${o.from.label}$not.", "${whenever(o, now)}, ${o.from.label}-இலிருந்து புறப்படும்$not.") + time + lag(o)?.let { " $it" }.orEmpty() }
    /** The coach, but never the berth: a reminder can be read on a locked phone, and the ticket itself is behind the lock. */
    private fun coach(o: Outing): String? = if (o.stuck) status(o) else o.ticket.seat?.let { s -> t("Your coach is ${s.coach}.", "உங்கள் பெட்டி ${s.coach}.") } ?: status(o).ifEmpty { null }
    fun status(o: Outing): String = (o.tickets.firstOrNull { open(it) } ?: o.ticket).let { k -> val b = k.states.maxByOrNull { listOf(Stand.OTHER, Stand.GONE, Stand.FREE, Stand.SURE, Stand.SHARED, Stand.WAITING).indexOf(it.stand) } ?: return@let ""; if (o.stuck) t("Still on the waiting list after the chart. You cannot travel in a reserved coach with this ticket.", "அட்டவணைக்குப் பிறகும் காத்திருப்பில். இந்த டிக்கெட்டில் முன்பதிவுப் பெட்டியில் பயணிக்க முடியாது.") else b.title + "." }
    private fun chartLine(o: Outing, now: Instant): String? = if (!o.open || !o.timed) null else chart(o.train, o.start)?.takeIf { it.isAfter(now) }?.let { t("The chart should come around ${hm(it)} on ${date(it.ist().toLocalDate())}.", "அட்டவணை ${date(it.ist().toLocalDate())} சுமார் ${hm(it)}-க்கு வரலாம்.") }
    fun name(b: By) = when (b) { By.ROAD -> t("by road", "சாலை வழி"); By.METRO -> t("by metro", "மெட்ரோவில்"); By.LOCAL -> t("by local train", "உள்ளூர் ரயிலில்"); By.WALK -> t("on foot", "நடந்து") }
    private fun way(f: Facts): String? = f.way?.let { w -> t("About ${span(w.min)} ${name(w.by)}", "${name(w.by)} சுமார் ${span(w.min)}") + f.from.orEmpty().let { if (it.isEmpty()) "" else " $it" } + (if (w.live && (w.more ?: 0) >= 5) t(", ${span(w.more!!)} more than usual", ", வழக்கத்தை விட ${span(w.more)} அதிகம்") else "") + (if (w.live) t(" (live traffic, TomTom).", " (நேரலைப் போக்குவரத்து, TomTom).") else t(" (estimate).", " (மதிப்பீடு).")) }
    private fun rain(f: Facts): String? = f.rain?.takeIf { it >= 60 }?.let { t("Rain is likely ($it %, Open-Meteo).", "மழை வரலாம் ($it %, Open-Meteo).") }
    private fun wayLine(o: Outing, f: Facts, go: Instant?): String? = if (f.way == null) null else if (f.way.km > FAR) t("You are about ${dist(f.way.km)} away from it now.", "இப்போது அங்கிருந்து சுமார் ${dist(f.way.km)} தொலைவில் உள்ளீர்கள்.") else if (go == null) null else listOfNotNull(t("Leave by about ${hm(go)}.", "சுமார் ${hm(go)}-க்குள் புறப்படவும்."), way(f), rain(f)).joinToString(" ")
    fun moveRule() = t("Change the boarding station on IRCTC first, or the berth can go to somebody else. That is allowed once, until 30 minutes before the train leaves.", "முதலில் IRCTC-யில் ஏறும் நிலையத்தை மாற்றவும்; இல்லையெனில் படுக்கை வேறொருவருக்குப் போகலாம். ஒருமுறை மட்டும், ரயில் புறப்பட 30 நிமிடம் முன்வரை மாற்றலாம்.")
    fun times(o: Outing, a: Int, b: Int) = if (far(a, b)) t("Your ticket says ${hm(a)}, the timetable ${hm(b)}. That is far apart, so something is wrong. Compare the train number and the date with your ticket, or ask 139. Until then everything here goes by ${hm(o.due)}.", "டிக்கெட்டில் ${hm(a)}, அட்டவணையில் ${hm(b)}. வித்தியாசம் மிக அதிகம்; ஏதோ தவறு. ரயில் எண்ணையும் தேதியையும் டிக்கெட்டுடன் ஒப்பிடவும் அல்லது 139-இல் கேட்கவும். அதுவரை இங்கு எல்லாம் ${hm(o.due)} நேரப்படி.") else t("Your ticket says ${hm(a)}, the timetable now says ${hm(b)}. Go by ${hm(o.due)}, the earlier one, until you have asked 139 or looked on IRCTC.", "டிக்கெட்டில் ${hm(a)}, அட்டவணையில் இப்போது ${hm(b)}. 139-இல் கேட்கும் வரை அல்லது IRCTC-யில் பார்க்கும் வரை முந்தைய நேரமான ${hm(o.due)} என்று கொள்ளவும்.")
    fun change(l: Link): String { val a = l.a.to!!; val b = l.b.from; val at = hm(l.a.reach!!); val next = hm(l.b.plan)
        val slow = max(0, l.a.behind ?: l.a.late).let { if (it < 5) "" else t("${l.a.train.name} is ${span(it)} late. ", "${l.a.train.name} ${span(it)} தாமதம். ") }
        return slow + if (l.gap < 0) t("You are expected at ${a.label} at $at, but the next train leaves ${b.label} at $next. Ask the ticket examiner on the train or 139 what is possible now.", "${a.label} வருகை $at என எதிர்பார்ப்பு; ஆனால் அடுத்த ரயில் ${b.label}-இலிருந்து $next-க்கே புறப்படும். என்ன செய்யலாம் என்று ரயிலில் டிக்கெட் பரிசோதகரிடம் அல்லது 139-இல் கேட்கவும்.")
        else if (l.km < .3) t("You arrive at ${a.label} at $at and the next train leaves at $next: ${span(l.gap)}. A late train leaves you little room.", "${a.label} வருகை $at, அடுத்த ரயில் $next: ${span(l.gap)} மட்டுமே. ரயில் தாமதமானால் நேரம் போதாது.")
        else t("You arrive at ${a.label} at $at, but the next train leaves from ${b.label} at $next. They are ${dist(l.km)} apart, and there are ${span(l.gap)} between them.", "${a.label} வருகை $at; ஆனால் அடுத்த ரயில் ${b.label}-இலிருந்து $next. இடையே ${dist(l.km)}, ${span(l.gap)} மட்டுமே.") }
    /** What can be sent to the family. No PNR and no names of others: a message is easily passed on. */
    fun share(o: Outing, seat: Boolean): String = listOfNotNull("${o.train.name} (${o.train.no})", o.from.label + (if (o.timed) ", ${date(o.leaves.ist().toLocalDate())} ${hm(o.leaves)}" else ", ${date(o.day)}"), o.to?.let { s -> s.label + (o.reach?.let { ", ${date(it.ist().toLocalDate())} ${hm(it)}" } ?: "") }, o.ticket.seat?.takeIf { seat && it.no != null }?.let { "${it.coach} ${it.no}" }).joinToString("\n")
}
