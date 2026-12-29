package io.github.vikramma27.railcomet.trip

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.location.LocationManagerCompat
import io.github.vikramma27.railcomet.BuildConfig
import io.github.vikramma27.railcomet.alerts.Notify
import io.github.vikramma27.railcomet.data.No
import io.github.vikramma27.railcomet.data.Ok
import io.github.vikramma27.railcomet.data.Repo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import railcomet.core.*
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

/** Hears where the phone is. Android 8 to 10 calls all four of these, and an app without them would stop there. */
class Ear(private val heard: (Location) -> Unit) : LocationListener {
    override fun onLocationChanged(l: Location) = heard(l)
    override fun onProviderEnabled(p: String) {}
    override fun onProviderDisabled(p: String) {}
    @Deprecated("Android 10 and older") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
}

/**
 * Thinks ahead for every saved ticket: brings the facts to the rules in [Ahead], says what they say, and sets the next look with Android itself.
 * Where the phone is matters only in the hours before a train, and goes no further than the phone unless its owner has allowed live traffic.
 */
object Planner {
    /** Everything known about one journey right now, for the reminders and for the page. */
    data class Outlook(val o: Outing, val f: Facts, val ways: List<Way>, val place: Spotted?, val sky: Kept<Sky>?, /** When the road was measured. */ val measured: Instant?) { val go get() = Ahead.go(o, f); val found get() = place?.takeIf { f.from == null }?.let { Ahead.here(it, o, Repo.stations) } }

    /** Where the phone is, as far as this app has just heard. */
    val spot = MutableStateFlow<Spotted?>(null)
    private val turn = Mutex()
    /** Measured ways, in memory only and for three minutes: the road service allows no keeping. */
    private class Road(val at: Long, val from: Spotted, val drive: Drive)
    private val roads = ConcurrentHashMap<String, Road>()
    /** No use asking before then. */
    @Volatile private var shut = 0L
    fun forget() { roads.clear(); shut = 0; spot.value = null }

    // ---- The journeys
    /** Every journey on a ticket that is not over yet, the next one first. Several tickets for one train and day are one journey. */
    fun journeys(now: Instant = Repo.now(), l: List<Ticket> = Repo.tickets.value): List<Outing> {
        val day = now.ist().toLocalDate(); val al = Repo.alerts.value
        return l.filter { !it.cancelled && it.train != null && it.from != null && it.day != null && !it.day!!.isBefore(day.minusDays(3)) }.groupBy { Triple(it.train!!, Repo.startOf(it.train!!, it.from, it.day!!, it.dep), it.from!!) }.mapNotNull { (k, all) ->
            val (no, start, from) = k; val x = Repo.tt.train(no, start) ?: Train(no, all[0].trainName ?: no, src = "ticket"); val (off, moved) = Ahead.notices(al, x, start, from, Repo.tt); val s = if (x.stops.size > 1) Repo.statusOf(x, start, now) else null
            val said = s?.let { q -> q.expected(from)?.let { e -> x.stop(from)?.at?.let { m -> ((e.epochSecond - start.atStartOfDay(IST).toEpochSecond()) / 60 - m).toInt() } } ?: q.delay }?.takeIf { it >= 5 }; val (late, sure) = Ahead.lateness(moved, said)
            // A train can lose more time on the way, or make some up, so the end has a lateness of its own.
            val to = all[0].to; val end = s?.let { q -> to?.let { c -> q.expected(c)?.let { e -> x.stop(c)?.arr?.let { m -> ((e.epochSecond - start.atStartOfDay(IST).toEpochSecond()) / 60 - m).toInt() } } } ?: q.delay }?.let { if (sure) maxOf(it, late) else it }
            Ahead.outing(all, x, start, Repo.stations, late, sure, off || s?.phase == Phase.OFF, end)
        }.filter { maxOf(it.leaves.plusSeconds(4 * 3600), it.reach ?: Instant.EPOCH).isAfter(now) }.sortedBy { it.due }
    }
    /** The journey a page is about: by its own name, or by one of its tickets. */
    fun journey(id: String?, l: List<Outing> = journeys()): Outing? = if (id == null) l.firstOrNull() else l.firstOrNull { it.id == id } ?: l.firstOrNull { o -> o.tickets.any { it.id == id } }

    // ---- The facts
    private fun has(c: Context, p: String) = c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    /** Whether the place can be asked for while the app is closed. */
    fun always(c: Context) = has(c, Manifest.permission.ACCESS_COARSE_LOCATION) && (Build.VERSION.SDK_INT < 29 || has(c, Manifest.permission.ACCESS_BACKGROUND_LOCATION))
    /** A position from a testing tool is only believed in a test build. */
    private fun real(l: Location) = BuildConfig.DEBUG || Build.VERSION.SDK_INT < 31 || !l.isMock
    fun heard(l: Location): Spotted? { if (!real(l)) return null; val at = Instant.ofEpochMilli(l.time).let { if (kotlin.math.abs(it.epochSecond - Repo.now().epochSecond) > 86_400) Repo.now() else it.plusSeconds(Repo.memory.value.skew ?: 0) }; return Spotted(l.latitude, l.longitude, at.toString(), if (l.hasAccuracy()) l.accuracy.toInt() else 500) }
    /** Notes where the phone is. It is written down only now and then, encrypted like everything else, so that a reminder still knows it when the app was closed meanwhile. */
    suspend fun seen(s: Spotted) { spot.value = s; val old = Repo.memory.value.spot; if (old == null || Geo.km(old.lat, old.lon, s.lat, s.lon) > .3 || s.time.epochSecond - old.time.epochSecond > 900) Repo.remember { it.copy(spot = s) } }
    @SuppressLint("MissingPermission") suspend fun locate(c: Context, sec: Int = 8): Spotted? {
        if (!has(c, Manifest.permission.ACCESS_COARSE_LOCATION) || (Notify.here == null && !always(c))) return null; val lm = c.getSystemService(LocationManager::class.java); if (!LocationManagerCompat.isLocationEnabled(lm)) return null
        val names = runCatching { lm.getProviders(true) }.getOrDefault(emptyList()).filter { it != LocationManager.PASSIVE_PROVIDER }; val had = names.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.mapNotNull(::heard).maxByOrNull { it.time }; val now = Repo.now()
        if (had != null && now.epochSecond - had.time.epochSecond in -60..120 && had.off <= 250) return had.also { seen(it) }
        var best: Spotted? = null; val good = CompletableDeferred<Unit>(); val ear = Ear { l -> heard(l)?.let { s -> if (best == null || s.off <= best!!.off) best = s; if (s.off <= 100) good.complete(Unit) } }
        try { for (p in names) runCatching { lm.requestLocationUpdates(p, 1000, 0f, ear, Looper.getMainLooper()) }; withTimeoutOrNull(sec * 1000L) { good.await() } } finally { lm.removeUpdates(ear) }
        return (best ?: had?.takeIf { now.epochSecond - it.time.epochSecond in -60..1200 })?.also { seen(it) }
    }
    /** Where the way begins: where the phone is now, or the place its owner starts from, or where it was last seen. */
    fun base(o: Outing, now: Instant): Pair<Spotted, String?>? {
        val s = listOfNotNull(spot.value, Repo.memory.value.spot).maxByOrNull { it.time }; val age = s?.let { now.epochSecond - it.time.epochSecond } ?: Long.MAX_VALUE; val home = Repo.settings.value.home?.takeIf { it.km(o.from) <= NEAR }
        // Whoever is in another city days before the journey will most likely set off from home.
        if (s != null && age in -60..1200 && (home == null || s.km(o.from) <= NEAR || o.leaves.epochSecond - now.epochSecond < 12 * 3600)) return s to null
        home?.let { return it to t("from your starting place", "உங்கள் தொடக்க இடத்திலிருந்து") }
        return s?.takeIf { age in 0..18 * 3600 && it.km(o.from) <= NEAR }?.let { it to t("from where you last opened Railcomet", "Railcomet-ஐக் கடைசியாகத் திறந்த இடத்திலிருந்து") }
    }
    private const val NEAR = 120.0
    /** The way by road with the traffic as it is, or as it usually is at that hour when [till] is still far off. Null without permission, without a connection, or when the service does not answer. */
    private suspend fun drive(p: Spotted, to: Station, till: Instant?): Pair<Drive, Instant>? {
        if (Repo.settings.value.traffic != true || p.km(to) !in .3..250.0) return null; val key = "${to.code}|${till?.epochSecond?.div(900)}"; val ms = System.currentTimeMillis()
        roads.entries.removeAll { ms - it.value.at > 180_000 }; roads[key]?.takeIf { Geo.km(it.from.lat, it.from.lon, p.lat, p.lon) < maxOf(1.0, p.km(to) / 6) }?.let { return it.drive to Instant.ofEpochMilli(it.at) }; if (ms < shut || !Repo.online.value || !Repo.reachable) return null
        return when (val r = withTimeoutOrNull(9_000) { Repo.way(p, to, till) }) { is Ok -> { roads[key] = Road(ms, p, r.kept.data); r.kept.data to r.kept.time }; is No -> { if (!r.offline) shut = ms + if (r.kind == "not_configured") 3_600_000 else 300_000; null }; null -> null }
    }
    /** [ask] false uses only what is known already. */
    suspend fun outlook(o: Outing, all: List<Outing>, now: Instant = Repo.now(), ask: Boolean = true): Outlook {
        val set = Repo.settings.value; val mem = Repo.memory.value; val b = base(o, now); val far = o.leaves.epochSecond - now.epochSecond; val sky = if (ask && far in -3600..72 * 3600) (withTimeoutOrNull(7_000) { Repo.sky(o.from) } as? Ok)?.kept else null
        val f = Facts(now, set.early, set.quiet, b?.first, null, null, Ahead.link(all.filter { !it.hush }, o), Repo.trips.value.any { it.train == o.train.no && it.start == o.start.toString() && it.on }, mem.told, Repo.track(o.train, o.start, o.from.code, now)?.let { it.words + "." }, b?.second); if (b == null) return Outlook(o, f, emptyList(), null, sky, null)
        // What the road is like now says nothing about tonight, so for later the usual traffic at that hour is asked for.
        val est = Ahead.road(b.first.km(o.from), now); val leave = Ahead.goal(o, set.early).minusSeconds((est + 10) * 60L); val soon = leave.epochSecond - now.epochSecond < 3 * 3600; val d = if (ask && !f.riding && far in 0..7 * 86_400) drive(b.first, o.from, if (soon) null else Ahead.goal(o, set.early)) else null
        val ways = Ahead.ways(b.first, o.from, maxOf(now, leave), Repo.city, Repo.metro, Repo.stations, d?.first); val at = maxOf(now, leave); val g = f.copy(rain = sky?.data?.rain(at)); /* Without a choice of the owner it goes by road, or on foot from next door, even when a local train is quicker: a reminder that trusts the train comes too late for somebody with bags in a cab. */ return Outlook(o, g.copy(way = ways.firstOrNull { it.by == set.by } ?: ways.first()), ways, b.first, sky, d?.second)
    }

    /** When the first reminder for a ticket will come, in words. Said right after it was saved, so that its owner knows that somebody thinks ahead. */
    fun first(c: Context, k: Ticket): String? { val set = Repo.settings.value; if (!set.ahead || k.hush || !Notify.may(c)) return null; val now = Repo.now(); val o = journeys(now, listOf(k)).firstOrNull() ?: return null
        val at = Ahead.upcoming(o, Facts(now, set.early, set.quiet, told = Repo.memory.value.told)).firstOrNull()?.second ?: return null; return t("The first reminder comes ${Ahead.date(at.ist().toLocalDate())}, ${hm(at)}", "முதல் நினைவூட்டல்: ${Ahead.date(at.ist().toLocalDate())}, ${hm(at)}") }

    // ---- Looking, and saying it
    private val doors = listOf("go", "day", "ticket", "tatkal", "times", "link", "wake")
    private fun door(w: Tell) = when (w) { Tell.READY, Tell.GO, Tell.HOLD, Tell.RISK, Tell.WRONG, Tell.THERE -> "go"; Tell.TWO, Tell.ONE, Tell.TODAY -> "day"; Tell.WAKE -> "wake"; Tell.TATKAL -> "tatkal"; Tell.CHANGED -> "times"; Tell.LINK -> "link"; Tell.CHART -> "ticket" }
    fun id(outing: String, door: String) = "plan|$outing|$door".hashCode() and 0x7fffffff
    private fun quiet(c: Context, outing: String, l: List<String> = doors) = l.forEach { Notify.cancel(c, id(outing, it)) }
    /** Looks at every journey, says what is due, and sets the next look. Safe to call at any time and from anywhere. */
    // The tickets are read from the storage itself. The list on the screen follows a moment later, and a ticket just deleted would get one more reminder.
    suspend fun look(c: Context, sec: Int = 8): Unit = turn.withLock {
        Repo.ready.await(); val set = Repo.settings.value; val told = Repo.memory.value.told.keys.map { it.substringBeforeLast('|') }.toSet(); if (!set.ahead) { told.forEach { quiet(c, it) }; /* Without reminders the platform is still looked for. */ return arm(c, journeys(Repo.now(), Repo.withTickets { it }).filter { !it.off && !it.hush }.mapNotNull { stand(it) }.minOrNull()) }
        var now = Repo.now(); var all = journeys(now, Repo.withTickets { it }); for (gone in told - all.filter { !it.off && !it.hush }.map { it.id }.toSet()) quiet(c, gone); var next: Instant? = null; fun at(i: Instant?) { if (i != null && (next == null || i.isBefore(next))) next = i }
        // Android can stop this look half way. Then the next one comes soon, and not only with the next message.
        if (all.any { !it.off && !it.hush }) arm(c, now.plusSeconds(900)); unsaid = false
        for (id in all.filter { !it.off && !it.hush }.map { it.id }) {
            at(chart(c, id, all)); all = journeys(now, Repo.withTickets { it }); val o = all.firstOrNull { it.id == id && !it.off } ?: continue; at(stand(o)); var v = outlook(o, all, now, false)
            // Where the phone is, how the road runs and whether it rains matter only when something is about to be said.
            if (Ahead.hot(o, v.f) || Ahead.say(o, v.f, Repo.stations).isNotEmpty()) { if (Ahead.hot(o, v.f) || o.leaves.epochSecond - now.epochSecond < 30 * 3600) locate(c, sec); now = Repo.now(); v = outlook(o, all, now) }
            val auto = set.chart == true && tries(o) < 3 && o.open; val l = Ahead.say(o, v.f, Repo.stations).filter { !(auto && it.what == Tell.CHART) }; val out = tell(c, o, l, now); if (out.isNotEmpty()) Repo.remember { it.copy(told = Ahead.note(it.told, out, now)) }
            at(Ahead.next(o, v.f.copy(told = Repo.memory.value.told), always(c) || (set.traffic == true && set.home != null)))
        }
        arm(c, next)
    }
    private suspend fun stand(o: Outing): Instant? = if (o.timed) Repo.standAt(o.train.no, o.start, o.from.code, o.leaves) else null
    /** The reminders of one journey. Those about leaving, and those about the day, take each other's place; everything else stands by itself. Gives back what counts as said: while notifications are switched off that is nothing, so it is still heard when they are switched on in time. */
    private fun tell(c: Context, o: Outing, l: List<Word>, now: Instant): List<Word> = l.groupBy { door(it.what) }.flatMap { (door, all) -> if (post(c, o, all.first(), door, now)) { if (door == "go") quiet(c, o.id, listOf("day")); all } else { unsaid = true; emptyList() } }
    /** Something could not be shown. The next time the app is opened it is tried again. */
    @Volatile var unsaid = false; private set
    private fun post(c: Context, o: Outing, w: Word, door: String, now: Instant, still: Boolean = false): Boolean {
        val n = id(o.id, door); val where = when (w.what) { Tell.CHART -> "ticket:${(o.tickets.firstOrNull { Ahead.open(it) } ?: o.ticket).id}"; Tell.WAKE -> "alarm:${o.train.no}|${o.start}"; else -> "plan:${o.id}" }; val loud = !w.what.calm && w.what != Tell.WAKE && w.what != Tell.THERE
        val b = Notify.base(c, if (still) Notify.HUSH else if (loud) Notify.GO else Notify.AHEAD).setContentTitle(w.title).setContentText(w.text).setStyle(NotificationCompat.BigTextStyle().bigText(w.text)).setContentIntent(Notify.open(c, where, n)).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_REMINDER).setTimeoutAfter(((if (w.what == Tell.WAKE) o.arrive ?: o.leaves else o.leaves.plusSeconds(900)).toEpochMilli() - now.toEpochMilli()).coerceAtLeast(600_000))
        if (door == "go" && w.what != Tell.THERE) { b.addAction(0, t("Directions", "வழி"), PendingIntent.getActivity(c, n, Intent(Intent.ACTION_VIEW, way(o.from)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)); if (w.what != Tell.WRONG) b.addAction(0, t("I'm on my way", "புறப்பட்டுவிட்டேன்"), PendingIntent.getBroadcast(c, n, Journeys.call(c, o.id, "left"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)) }
        if (door == "day") b.addAction(0, t("I'm not travelling", "நான் பயணிக்கவில்லை"), PendingIntent.getBroadcast(c, n, Journeys.call(c, o.id, "hush"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        if (o.tickets.any { it.checkedBy == Loko.NAME }) b.setSubText(Loko.written)
        return Notify.post(c, n, b.build())
    }
    /** For a ticket that was booked for somebody else: no more reminders about it, or again after all. */
    suspend fun hush(c: Context, id: String, yes: Boolean) { val o = journey(id) ?: return; if (yes) quiet(c, o.id); for (k in o.tickets) Repo.changeTicket(k.id) { it.copy(hush = yes) } }
    fun way(s: Station): Uri = Uri.parse("geo:${s.lat},${s.lon}?q=${s.lat},${s.lon}(" + Uri.encode(s.name) + ")")
    /** Its owner has set off, or has not after all. Whoever is on the way hears nothing more about leaving, only when it gets too late or it is the wrong station. */
    suspend fun left(c: Context, id: String, yes: Boolean = true) { val k = "$id|${Ahead.LEFT}"; Repo.remember { it.copy(told = if (yes) it.told + (k to Repo.now().toString()) else it.told - k) }; if (yes) quiet(c, id, listOf("go", "day")) }
    fun isLeft(id: String) = "$id|${Ahead.LEFT}" in Repo.memory.value.told

    // ---- The chart
    private fun tried(o: Outing) = Repo.memory.value.told.filterKeys { it.startsWith("${o.id}|PNR") }
    private fun tries(o: Outing) = tried(o).size
    /** Asks once the chart should be out whether the seat is certain now, three times at most, and only when its owner has said yes to this. Gives the time of the next try. */
    private suspend fun chart(c: Context, id: String, all: List<Outing>): Instant? {
        val o = all.firstOrNull { it.id == id } ?: return null; val now = Repo.now(); if (Repo.settings.value.chart != true || !o.open || !o.timed || !now.isBefore(o.leaves)) return null; val due = Ahead.chart(o.train, o.start)?.plusSeconds(1200) ?: return null; val had = tried(o); if (had.size >= 3) return null
        val at = maxOf(due, had.values.mapNotNull { instant(it) }.maxOrNull()?.plusSeconds(5400) ?: due); if (now.isBefore(at)) return at; if (!Repo.online.value || !Repo.reachable) return now.plusSeconds(900)
        val l = o.tickets.filter { Ahead.open(it) && it.pnr != null }; if (l.isEmpty()) return null; Repo.remember { it.copy(told = it.told + ("$id|PNR${had.size}" to now.toString())) }; for (k in l) withTimeoutOrNull(15_000) { Repo.checkTicket(k, waiting = false) }
        val n = journeys(now, Repo.withTickets { it }).firstOrNull { it.id == id } ?: return null; if (n.open || n.tickets.none { it.chart == true }) return if (had.size < 2) now.plusSeconds(5400) else null
        val w = Ahead.charted(n, now); post(c, n, w, "ticket", now, Ahead.asleep(now, Repo.settings.value.quiet)); Repo.remember { it.copy(told = Ahead.note(it.told, listOf(w), now)) }; return null
    }

    // ---- The next look
    private fun intent(c: Context) = PendingIntent.getBroadcast(c, 71, Journeys.call(c, "", "ahead"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun arm(c: Context, at: Instant?) {
        val am = c.getSystemService(AlarmManager::class.java); planned = at; if (at == null) return am.cancel(intent(c)); val ms = maxOf(at.minusSeconds(Repo.memory.value.skew ?: 0).toEpochMilli(), System.currentTimeMillis() + 5000)
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, intent(c)) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, intent(c))
    }
    /** When the next look is set for. */
    @Volatile var planned: Instant? = null; private set
}
