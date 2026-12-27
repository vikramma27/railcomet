package io.github.vikramma27.railcomet.trip

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import io.github.vikramma27.railcomet.MainActivity
import io.github.vikramma27.railcomet.alerts.Notify
import io.github.vikramma27.railcomet.data.Ok
import io.github.vikramma27.railcomet.data.Repo
import io.github.vikramma27.railcomet.data.Trip
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import railcomet.core.*
import java.time.Instant
import java.time.LocalDate

/** What the journey screen shows while a trip is being followed. */
data class Now(val trip: Trip, val where: Where, val check: AlarmCheck, val speed: Double?, val eta: Instant?, val near: String?, val battery: Int?, private val tick: Long = SystemClock.elapsedRealtime()) {
    /** Whether this was worked out just now. A sleeping or stopped phone leaves an old one behind, and an old position must never hold the alarm back. */
    val fresh get() = SystemClock.elapsedRealtime() - tick < 150_000
}

/** Starting, following and restoring trips. A second alarm set with Android itself rings even if the app is stopped. */
object Journeys {
    val now = MutableStateFlow<Now?>(null)
    fun startOf(t: Trip): Instant = LocalDate.parse(t.start).atStartOfDay(IST).toInstant()
    fun tracker(t: Trip): Tracker? { val x = Repo.tt.train(t.train, LocalDate.parse(t.start)) ?: return null; val r = Repo.route(x) ?: return null; return Tracker(r, x, startOf(t), t.delay, instant(t.delayAt)) }
    /** Whether the train has long reached the stop of the alarm. */
    fun over(t: Trip) = tracker(t)?.eta(t.plan.stop)?.plusSeconds(3600)?.isBefore(Repo.now()) == true

    suspend fun save(train: String, start: LocalDate, from: String, to: String, plan: AlarmPlan, coach: String?): Trip? {
        // An alarm for a station that is not in the list of stops could never ring.
        if (Repo.schedule(train) !is Ok || (Repo.tt.train(train)?.index(plan.stop) ?: -1) < 0) return null; val id = "$train|$start"; val had = Repo.trip(id)
        val s = Repo.tt.train(train)?.let { Repo.statusOf(it, start) }; val trip = Repo.changeTrip(id, Trip(id, train, start.toString(), from, to, plan)) { it.copy(from = from, to = to, plan = plan, on = plan.on, rang = false, hold = null, rungBy = null, delay = s?.delay ?: it.delay, delayAt = if (s?.delay != null) s.said?.time?.toString() else it.delayAt, coach = coach ?: it.coach) } ?: return null
        Early.drop(Repo.app, id); arm(Repo.app, trip); if (had == null || had.plan.stop != plan.stop || !had.on) Repo.scope.launch { Repo.again() }; return trip
    }
    /** Another journey that is being followed goes on. */
    suspend fun end(c: Context, id: String) { val other = now.value?.let { it.fresh && it.trip.id != id } == true; Repo.dropTrip(id); disarm(c, id); Notify.cancel(c, about(id)); if (!other) { TripService.stop(c); now.value = null } }
    /** Awake, but the stop is still some way off: the alarm rings once more in [min] minutes. */
    suspend fun later(c: Context, id: String, min: Int) { Repo.changeTrip(id) { it.copy(rang = false, hold = Repo.now().plusSeconds(min * 60L).toString()) }?.let { arm(c, it) } }
    private fun about(id: String) = "about$id".hashCode() and 0x7fffffff
    /** Something about a journey with an alarm that its owner has to decide. A tap opens the alarm. */
    fun about(c: Context, t: Trip, title: String, text: String) = Notify.post(c, about(t.id), Notify.base(c, Notify.URGENT).setContentTitle(title).setContentText(text).setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(Notify.open(c, "alarm:${t.id}")).setAutoCancel(true).build())

    /** The message that rings is marked urgent. Without that, a busy phone can hold it back behind the messages of other apps for half a minute and more. */
    fun call(c: Context, id: String, what: String = "ring"): Intent = Intent(c, AlarmReceiver::class.java).setAction(what).putExtra("trip", id).apply { if (what == "ring") addFlags(Intent.FLAG_RECEIVER_FOREGROUND) }
    private fun intent(c: Context, id: String, what: String) = PendingIntent.getBroadcast(c, (what + id).hashCode(), call(c, id, what), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    /** The latest moment at which the alarm must ring if nothing better is known. */
    fun backstop(t: Trip, from: Instant): Instant? {
        val tr = tracker(t) ?: return null; val eta = tr.eta(t.plan.stop) ?: return null; if (from.isAfter(eta.plusSeconds(1800))) return null
        // Step through the timetable to the first minute the rule would ring without any signal.
        var m = from; while (m.isBefore(eta)) { if (WakeRule.check(tr, t.plan, m).ring) return m; m = m.plusSeconds(60) }; return maxOf(from, WakeRule.byClock(tr.due(t.plan.stop)?.let { startOf(t).plusSeconds((it * 60).toLong()) } ?: eta, t.delay, instant(t.delayAt), t.plan.minutes + 15))
    }
    fun arm(c: Context, t: Trip) {
        val am = c.getSystemService(AlarmManager::class.java); if (!t.on || t.rang) return disarm(c, t.id); if (Early.rang(c, t.id)) return; val at = backstop(t, Repo.now())?.let { a -> instant(t.hold)?.let { maxOf(a, it) } ?: a } ?: return disarm(c, t.id); val shift = Repo.memory.value.skew ?: 0
        val show = PendingIntent.getActivity(c, 3, Intent(c, MainActivity::class.java).putExtra("go", "alarm:${t.id}"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE); val ms = maxOf(at.minusSeconds(shift).toEpochMilli(), System.currentTimeMillis() + 3000); Early.set(c, t.id, ms, tracker(t)?.eta(t.plan.stop)?.plusSeconds(1800 - shift)?.toEpochMilli() ?: (ms + 3_600_000))
        if (exact(am)) am.setAlarmClock(AlarmManager.AlarmClockInfo(ms, show), intent(c, t.id, "ring")) else am.setWindow(AlarmManager.RTC_WAKEUP, ms - 5 * 60_000, 5 * 60_000, intent(c, t.id, "ring"))
        val go = Repo.tt.train(t.train)?.stop(t.from)?.at?.let { startOf(t).plusSeconds((it + t.delay) * 60L) }; if (go != null && go.isAfter(Repo.now()) && !t.tracking) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, go.minusSeconds(shift).toEpochMilli(), intent(c, t.id, "board"))
    }
    private fun exact(am: AlarmManager) = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
    /** [must] rings even if the trip is already marked as rung, for when Android refused the first try. */
    fun ringSoon(c: Context, id: String, seconds: Long, must: Boolean = false) {
        val am = c.getSystemService(AlarmManager::class.java); val p = PendingIntent.getBroadcast(c, ("ring$id").hashCode(), call(c, id).putExtra("must", must), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE); val ms = System.currentTimeMillis() + seconds * 1000
        if (exact(am)) am.setAlarmClock(AlarmManager.AlarmClockInfo(ms, Notify.open(c, "ring")), p) else am.setWindow(AlarmManager.RTC_WAKEUP, ms, 60_000, p)
    }
    private fun disarm(c: Context, id: String) { val am = c.getSystemService(AlarmManager::class.java); am.cancel(intent(c, id, "ring")); am.cancel(intent(c, id, "board")); Early.drop(c, id) }
    /** Puts every alarm back, and asks the owner to continue a journey the restart interrupted. */
    /** It rang while the phone was still locked after a restart, when nothing could be noted yet. */
    suspend fun catchUp(c: Context) { for (t in Repo.trips.value) if (Early.rang(c, t.id)) Repo.changeTrip(t.id) { it.copy(rang = true, rungBy = Guide.TIMETABLE) }.also { disarm(c, t.id) } }
    suspend fun rearm(c: Context, boot: Boolean = false) {
        catchUp(c)
        for (t in Repo.trips.value) { val eta = tracker(t)?.eta(t.plan.stop) ?: continue
            if (Repo.now().isAfter(eta.plusSeconds(6 * 3600))) { disarm(c, t.id); Repo.dropTrip(t.id); continue }; arm(c, t)
            val quiet = now.value?.let { it.trip.id == t.id && it.fresh } != true && (instant(t.lastAt)?.isBefore(Repo.now().minusSeconds(600)) ?: true)
            if (t.tracking && !t.rang && (boot || quiet)) goOn(c, t, boot) }
    }
    /** Following has stopped without the owner wanting it. */
    suspend fun goOn(c: Context, t: Trip, boot: Boolean) {
        Repo.changeTrip(t.id) { it.copy(tracking = false) } ?: return; ask(c, t, t("Continue your journey?", "பயணத்தைத் தொடரவா?"), if (boot) t("The phone restarted. The alarm is set from the timetable; tap to follow your train by GPS again.", "மொபைல் மீண்டும் தொடங்கியது. அலாரம் அட்டவணைப்படி உள்ளது; GPS மூலம் மீண்டும் பின்தொடர தட்டவும்.") else t("Android stopped following your train. The alarm is still set from the timetable; tap to follow by GPS again.", "Android பின்தொடர்வதை நிறுத்தியது. அலாரம் அட்டவணைப்படி உள்ளது; GPS மூலம் மீண்டும் பின்தொடர தட்டவும்."))
    }
    fun ask(c: Context, t: Trip, title: String, text: String) = Notify.post(c, Notify.START_ID, Notify.base(c, Notify.LATE).setContentTitle(title).setContentText(text).setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(Notify.open(c, "track:${t.id}")).setAutoCancel(true).build())
    fun place(code: String) = Repo.stations.name(code)
    /** Plain text for the share sheet. */
    fun share(s: Status, to: String): String { val eta = s.expected(to); val at = s.said?.let { " (${it.source.name}, ${hm(it.time)})" } ?: ""; return listOfNotNull("${s.train.name} (${s.train.no})", s.word + at, s.last?.let { t("Last at ${place(it)}", "கடைசியாக ${place(it)}") }, if (eta != null) t("Expected at ${place(to)} at ${hm(eta)}", "${place(to)} எதிர்பார்க்கும் நேரம் ${hm(eta)}") else s.train.stop(to)?.arr?.let { t("Timetable time at ${place(to)}: ${hm(it)}", "${place(to)} அட்டவணை நேரம்: ${hm(it)}") }).joinToString("\n") }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val done = goAsync(); val id = i.getStringExtra("trip"); Repo.scope.launch { try {
            if (i.action == "ahead") { withTimeoutOrNull(50_000) { Planner.look(c) }; return@launch }; if (i.action == "left") { opened(); id?.let { Planner.left(c, it) }; return@launch }; if (i.action == "hush") { opened(); id?.let { Planner.hush(c, it, true) }; return@launch }
            // Android allows an urgent message ten seconds. If the saved journeys are still being opened, ring now: an alarm that was no longer wanted would have been taken back.
            if (i.action == "ring" && id != null && withTimeoutOrNull(6000) { opened(); true } == null) { RingService.start(c, id); return@launch }
            opened(); val t = id?.let { Repo.trip(it) } ?: return@launch
            if (i.action == "board") { if (!t.tracking) Journeys.ask(c, t, t("Boarding ${Repo.tt.train(t.train)?.name ?: t.train}?", "${Repo.tt.train(t.train)?.name ?: t.train} ஏறுகிறீர்களா?"), t("Tap when you are on the train, and Railcomet follows it by GPS.", "ரயிலில் ஏறியதும் தட்டவும்; Railcomet GPS மூலம் பின்தொடரும்.")); return@launch }
            if (i.getBooleanExtra("must", false)) { RingService.start(c, t.id); return@launch }; if (!t.on || t.rang) return@launch
            // GPS or masts may know better than the timetable. If they do, wait for them, but look again within ten minutes.
            val live = Journeys.now.value; if (live != null && live.fresh && live.trip.id == t.id && live.check.guide != Guide.TIMETABLE && !live.check.ring) { Journeys.ringSoon(c, t.id, (live.check.minLeft - t.plan.minutes).toLong().coerceIn(2, 10) * 60); return@launch }
            RingService.start(c, t.id) } finally { done.finish() } }
    }
    companion object { /** Replaced in a test to act like a phone whose storage is slow to open. */ var opened: suspend () -> Unit = { Repo.ready.await() } }
}
