package io.github.vikramma27.railcomet.alerts

import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import io.github.vikramma27.railcomet.R
import io.github.vikramma27.railcomet.data.Repo
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import railcomet.core.*
import java.time.Instant

/**
 * New special trains, told so that nobody takes them for just another message: a picture with a comet on its way, a sound of their own, and for a
 * train on the owner's own way the whole locked screen. Whoever does not look is told again, never in the night, and before booking opens.
 * Everything is written down first, so it survives a stopped app and a restart.
 */
object Specials {
    const val TRIAL = "trial"; private const val TRIAL_ID = 17; private val lock = Mutex()
    /** Something could not be shown because notifications are switched off. Tried again as soon as they are on. */
    @Volatile var unsaid = false; private set
    /** When the next look is set for. */
    @Volatile var planned: Instant? = null; private set
    fun forget() { planned = null; unsaid = false }

    /** Keeps what was just announced, all of it on one card, and makes it heard. */
    suspend fun hear(c: Context, l: List<Alert>) {
        if (l.isEmpty()) return; lock.withLock { val now = Repo.now().toString(); for (g in l.groupBy { it.mine }.values) { val keys = g.map { it.key }.distinct()
            for (o in Repo.callings()) if (o.keys.any { it in keys }) { drop(c, o); (o.keys - keys.toSet()).takeIf { it.isNotEmpty() }?.let { Repo.keepCalling(o.copy(keys = it, hushed = false)) } }
            Repo.keepCalling(Calling(keys, now, mine = g.first().mine, opens = if (g.first().mine) g.firstNotNullOfOrNull { a -> a.opens } else null, loose = g.all { it.loose })) } }; look(c)
    }
    private suspend fun drop(c: Context, x: Calling) { Repo.dropCalling(x); Notify.cancel(c, id(x)) }
    private fun id(x: Calling) = Special.id(x.keys.first())
    private fun loud(s: Special.Say?) = s != null && s != Special.Say.OPEN
    /** Says whatever is due, and sets the phone's own clock for the next time. */
    suspend fun look(c: Context, restarted: Boolean = false) = lock.withLock {
        val now = Repo.now(); val q = Repo.settings.value.quiet; val today = now.ist().toLocalDate().toString(); var at: Instant? = null; var shut = false; val all = Repo.callings(); val alerts = if (all.isEmpty()) emptyMap() else Repo.savedAlerts().associateBy { it.key }
        for (had in all) {
            val l = had.keys.mapNotNull { alerts[it] }.filter { a -> a.state != AlertState.RESTORED && (a.dates.isEmpty() || a.dates.any { it >= today }) }; if (l.isEmpty()) { drop(c, had); continue }
            var x = if (!had.seen && l.any { it.read }) had.copy(seen = true) else had; val s = Special.due(x, now, q)
            if (loud(s) || (s == null && !x.seen && x.rung == 0 && !x.hushed)) { if (show(c, x, l, s)) x = if (s == null) x.copy(hushed = true) else Special.done(x, s, now) else { shut = true; if (x != had) Repo.keepCalling(x); continue } }
            // A restart empties the list. What nobody has seen yet is put back, without a sound.
            else if (restarted && s == null && !x.seen && !up(c, id(x))) show(c, x, l, null)
            // Booking has begun: only a reminder that is still on the screen says so.
            else if (s == Special.Say.OPEN) { if (up(c, id(x))) show(c, x, l, s); x = Special.done(x, s, now) }
            if (Special.over(x, now, q)) Repo.dropCalling(x) else { if (x != had) Repo.keepCalling(x); Special.next(x, now, q)?.let { n -> at = at?.let { minOf(it, n) } ?: n } }
        }
        unsaid = shut; arm(c, at)
    }
    /** The day of booking became known later, from another post about the same train. */
    suspend fun know(c: Context, l: List<Alert>) {
        val now = Repo.now(); val new = l.filter { it.mine && Special.remindable(it.opens, now) }; if (new.isEmpty()) return; lock.withLock { for (a in new) { val x = Repo.callings().firstOrNull { a.key in it.keys }
            if (x == null) Repo.keepCalling(Calling(listOf(a.key), now.toString(), rung = 9, mine = true, opens = a.opens, seen = true)) else if (x.opens == null) Repo.keepCalling(x.copy(opens = a.opens, told = false, opened = false)) } }; look(c)
    }
    /** New words for what is still on the screen, without a sound. */
    suspend fun redo(c: Context, keys: Collection<String>) = lock.withLock { val all = Repo.savedAlerts().associateBy { it.key }; for (x in Repo.callings()) if (x.keys.any { it in keys } && up(c, id(x))) { val l = x.keys.mapNotNull { all[it] }; if (l.isNotEmpty()) show(c, x, l, if (x.opened) Special.Say.OPEN else null) } }
    private fun up(c: Context, id: Int) = c.getSystemService(android.app.NotificationManager::class.java).activeNotifications.any { it.id == id && it.tag == null }
    /** Its owner has looked at it, or put it away. */
    suspend fun seen(c: Context, key: String) { lock.withLock { for (x in Repo.callings()) if (key in x.keys) { if (!x.seen) Repo.keepCalling(x.copy(seen = true)); Notify.cancel(c, id(x)) } }; look(c) }
    /** They want to be reminded before booking opens. */
    suspend fun remind(c: Context, key: String): Boolean {
        val a = Repo.savedAlerts().firstOrNull { it.key == key } ?: return false; if (!Special.remindable(a.opens, Repo.now())) return false
        lock.withLock { val x = Repo.callings().firstOrNull { key in it.keys }; Repo.keepCalling((x ?: Calling(listOf(key), Repo.now().toString(), rung = 9, mine = a.mine, loose = a.loose)).copy(opens = a.opens, told = false, opened = false, seen = true)); x?.let { Notify.cancel(c, id(it)) } }; look(c); return true
    }
    suspend fun reminding(key: String) = Repo.callings().any { key in it.keys && it.opens != null && !it.told }

    // ---- What it looks like
    private fun words(l: List<Alert>, s: Special.Say?): Words {
        val card = Special.card(l, { Repo.tt.train(it) }, Repo.stations); val a = Special.first(l); val at = instant(a.eventAt); val said = at?.ist()?.toLocalDate(); val opens = l.firstNotNullOfOrNull { it.opens }; val b = instant(opens)?.takeIf { (opens?.length ?: 0) > 12 }
        val label = when (s) { Special.Say.BOOKING -> if (b == null) t("Booking opens today", "இன்று முன்பதிவு தொடக்கம்") else t("Booking opens in", "முன்பதிவு தொடங்க"); Special.Say.OPEN -> t("Booking is open", "முன்பதிவு தொடங்கியது"); Special.Say.AGAIN -> t("Not seen yet: ", "இன்னும் பார்க்கவில்லை: ") + card.title.lowercase(); else -> card.title }
        val when_ = when (s) { Special.Say.BOOKING -> b?.let { t("Booking opens at ${hm(it)}", "முன்பதிவு ${hm(it)} மணிக்கு") } ?: card.booking; Special.Say.OPEN -> t("Booking has begun", "முன்பதிவு தொடங்கிவிட்டது"); else -> card.booking }
        return Words(if (card.loose && s != Special.Say.BOOKING && s != Special.Say.OPEN) label + t(", not confirmed yet", ", இன்னும் உறுதியாகவில்லை") else label, card, listOfNotNull(Age.label(a.source.label), a.source.name, at?.let { (if (said == Repo.now().ist().toLocalDate()) "" else day(it.ist().toLocalDate()) + ", ") + hm(it) }).joinToString(" · "), when_, s == Special.Say.BOOKING && b != null)
    }
    /** What the locked screen shows for a kept announcement. */
    suspend fun poster(key: String): Pair<Words, Alert?>? { if (key == TRIAL) return trial() to null; val x = Repo.callings().firstOrNull { key in it.keys }; val all = Repo.savedAlerts().associateBy { it.key }; val l = (x?.keys ?: listOf(key)).mapNotNull { all[it] }; if (l.isEmpty()) return null; return words(l, null) to Special.first(l) }
    private fun trial(): Words { val w = Repo.watches.value.firstOrNull { it.type == WatchType.ROUTE && it.from != null && it.to != null }; val a = Repo.stations.name(w?.from ?: "MS").removeSuffix(" Junction"); val b = Repo.stations.name(w?.to ?: "MDU").removeSuffix(" Junction")
        return Words(t("Only a trial", "சோதனை மட்டும்"), Special.Card("", a, b, false, "", listOf(t("No real train", "உண்மையான ரயில் அல்ல")), t("The booking day appears here", "முன்பதிவு நாள் இங்கே தெரியும்"), true, false, 0), t("The source and its time appear here", "மூலமும் நேரமும் இங்கே தெரியும்"), t("The booking day appears here", "முன்பதிவு நாள் இங்கே தெரியும்")) }
    /** Tells whether it could be shown at all. [s] is null in the quiet hours: it then waits without a sound. */
    private fun show(c: Context, x: Calling, l: List<Alert>, s: Special.Say?): Boolean {
        if (!Notify.may(c)) return false; val a = Special.first(l); val w = words(l, s); val inside = loud(s) && Notify.inside(c, a); if (loud(s)) Notify.cancel(c, id(x))
        // The whole screen is for the owner's own way and only for the railway's own word. While somebody uses the phone, Android makes a card at the top of it.
        // Nothing may cover the alarm that wakes somebody before their station.
        val full = loud(s) && !inside && x.mine && (!x.loose) && s != Special.Say.BOOKING && Repo.settings.value.fill && io.github.vikramma27.railcomet.trip.RingService.ringing.value == null
        return Notify.post(c, id(x), build(c, id(x), a.key, w, s, inside || !loud(s), full, instant(a.eventAt), a, l))
    }
    private fun build(c: Context, id: Int, key: String, w: Words, s: Special.Say?, quiet: Boolean, full: Boolean, at: Instant?, a: Alert?, l: List<Alert>): Notification {
        val m = c.resources.displayMetrics; val d = m.density; val p = Poster(c, d); val way = p.way(w.card); val across = minOf(m.widthPixels, m.heightPixels) / d; fun wide(cut: Poster.Cut): Int { return ((across - if (cut == Poster.Cut.BIG) 100 else 131).coerceIn(200f, 460f) * d).toInt() }; val calm = Repo.settings.value.calm
        // A sharp screen has more dots than a notification may carry. The picture is then drawn a little smaller and stretched.
        val k = minOf(1f, 1000f / wide(Poster.Cut.BIG)); val q = if (k < 1f) Poster(c, d * k) else p; val comet = if (calm) null else p.flier(); val open = Notify.open(c, if (key == TRIAL) "checks" else "alert:$key", id)
        val clock = if (w.clock) instant(a?.opens)?.let { SystemClock.elapsedRealtime() + it.toEpochMilli() - Repo.now().toEpochMilli() } else null
        fun view(cut: Poster.Cut) = RemoteViews(c.packageName, if (cut == Poster.Cut.SMALL || comet == null) R.layout.special_still else if (cut == Poster.Cut.HEAD) R.layout.special_head else R.layout.special).apply {
            setImageViewBitmap(R.id.pic, q.draw(w, cut, (wide(cut) * k).toInt())); setContentDescription(R.id.pic, w.aloud(way)); if (comet != null && cut != Poster.Cut.SMALL) { setImageViewBitmap(R.id.comet1, comet); setImageViewBitmap(R.id.comet2, comet) }
            if (clock != null && cut != Poster.Cut.SMALL) { setViewVisibility(R.id.count, android.view.View.VISIBLE); setChronometerCountDown(R.id.count, true); setChronometer(R.id.count, clock, null, true) }
        }
        val b = Notify.base(c, if (quiet && !loud(s)) Notify.HUSH else Notify.NEWS).setContentTitle("${w.label}: $way").setContentText(listOfNotNull(w.card.trains.firstOrNull(), w.booking).joinToString(" · ").ifEmpty { w.source }).setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(view(Poster.Cut.SMALL)).setCustomHeadsUpContentView(view(Poster.Cut.HEAD)).setCustomBigContentView(view(Poster.Cut.BIG)).setSubText(a?.let { Age.label(it.source.label) })
            .setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_EVENT).setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setContentIntent(open).setAutoCancel(true).setSilent(quiet)
        if (at != null) b.setWhen(at.toEpochMilli()).setShowWhen(true); if (full) b.setFullScreenIntent(page(c, key), true); if (key == TRIAL) return b.setTimeoutAfter(10 * 60_000).build()
        b.setDeleteIntent(call(c, "seen", key, id)); b.addAction(0, t("See it", "பார்"), open)
        // Its own way is remembered without asking. For any other train one tap is enough.
        if (s != Special.Say.BOOKING && s != Special.Say.OPEN) l.firstOrNull { Special.remindable(it.opens, Repo.now()) && !it.mine }?.let { b.addAction(0, t("Remind me before booking", "முன்பதிவுக்கு முன் நினைவூட்டு"), call(c, "remind", it.key, id)) }
        b.addAction(0, t("Share", "பகிர்"), PendingIntent.getActivity(c, id, Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "${w.aloud(way)}\n" + t("Sent from Railcomet, an unofficial app.", "Railcomet, அதிகாரப்பூர்வமற்ற ஆப்பிலிருந்து.")), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)); return b.build()
    }
    private fun page(c: Context, key: String) = PendingIntent.getActivity(c, key.hashCode(), Intent(c, SpecialActivity::class.java).putExtra("key", key).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun call(c: Context, what: String, key: String, code: Int) = PendingIntent.getBroadcast(c, code, Intent(c, SpecialReceiver::class.java).setAction(what).putExtra("key", key), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    /** Shows how it would be, on the same way as a real one: through the phone's own clock, with the app closed or the phone locked. */
    fun tryOut(c: Context, sec: Long = 8) { val am = c.getSystemService(AlarmManager::class.java); val p = call(c, TRIAL, TRIAL, 72); val ms = System.currentTimeMillis() + sec * 1000; if (exact(am)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, p) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, p) }
    fun showTrial(c: Context) { Notify.cancel(c, TRIAL_ID); val inside = Notify.here != null; Notify.post(c, TRIAL_ID, build(c, TRIAL_ID, TRIAL, trial(), Special.Say.NEW, false, !inside && Repo.settings.value.fill, null, null, emptyList())) }
    fun trialOver(c: Context) = Notify.cancel(c, TRIAL_ID)

    private fun exact(am: AlarmManager) = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
    private fun arm(c: Context, at: Instant?) {
        val am = c.getSystemService(AlarmManager::class.java); val p = call(c, "look", "", 73); planned = at; if (at == null) return am.cancel(p); val ms = maxOf(at.minusSeconds(Repo.memory.value.skew ?: 0).toEpochMilli(), System.currentTimeMillis() + 3000)
        if (exact(am)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, p) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, p)
    }
}

class SpecialReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val done = goAsync(); val key = i.getStringExtra("key").orEmpty(); Repo.scope.launch { try { withTimeoutOrNull(9_000) { Repo.ready.await(); when (i.action) { "look" -> Specials.look(c); "seen" -> Specials.seen(c, key); Specials.TRIAL -> Specials.showTrial(c)
            "remind" -> if (Specials.remind(c, key)) Notify.noted(c, t("You will be reminded", "நினைவூட்டப்படும்"), Special.booking(Repo.savedAlerts().firstOrNull { it.key == key }?.opens)?.let { b -> t("$b. Railcomet calls ten minutes before.", "$b. Railcomet பத்து நிமிடம் முன்பு அழைக்கும்.") } ?: "") } } } finally { done.finish() } }
    }
}
