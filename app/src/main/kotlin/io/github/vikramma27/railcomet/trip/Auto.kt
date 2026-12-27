package io.github.vikramma27.railcomet.trip

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.provider.Telephony
import android.util.Log
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import io.github.vikramma27.railcomet.data.Repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import railcomet.core.Ticket
import railcomet.core.TicketReader
import railcomet.core.instant
import railcomet.core.ist
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant

/** Decides what may be read at all. Everything else is dropped at once: not kept, not logged and never sent anywhere. */
object Pass {
    val X = setOf("com.twitter.android", "com.twitter.android.lite")
    private val pnr = Regex("""PNR\W{0,4}(?:No\W{0,3})?\d{10}\b|PNR\W{0,4}\d{3}-\d{7}\b""", RegexOption.IGNORE_CASE); private val ten = Regex("""\b\d{10}\b""")
    /** The names the railway sends under: IRCTC for bookings and IRSMSa for charts, with the operator's letters before and the kind of message after. "-P" is advertising. 139 is the enquiry number. */
    private val rail = Regex("""(?:[A-Z]{2}-)?(?:IRCTC|IRSMS)[A-Z]?(?:-[STG])?|139""", RegexOption.IGNORE_CASE)
    private val secret = Regex("""\b(OTP|one.time password|verification code|password)\b""", RegexOption.IGNORE_CASE)
    /** A message of the railway itself about a booking. Codes and passwords are never read, and neither is anything with a strange link. */
    fun sms(from: String?, text: String): Boolean = rail.matches(from.orEmpty().trim()) && !secret.containsMatchIn(text) && !TicketReader.trap(text) && (pnr.containsMatchIn(text) || ten.containsMatchIn(text))
    /** A booking that somebody else passed on, such as a friend or a travel agent. It may add a ticket, marked as passed on, but never change one. */
    fun friend(from: String?, text: String): Boolean = !rail.matches(from.orEmpty().trim()) && !from.orEmpty().trim().uppercase().endsWith("-P") && !secret.containsMatchIn(text) && !TicketReader.trap(text) && pnr.containsMatchIn(text)
    /** Enough to know a message or a PNR again, without keeping it. */
    fun mark(s: String): String = MessageDigest.getInstance("SHA-256").digest(s.trim().toByteArray()).take(8).joinToString("") { "%02x".format(it) }
    /** For the PNR of a deleted ticket. So little of its mark is kept that some six hundred numbers share it, and nobody can tell which one it was. */
    fun faint(pnr: String): String = mark(pnr).take(6)
    /** Only posts by the General Manager of Southern Railway, as shown by the X app. */
    fun post(pkg: String, title: String?, text: String, apps: Set<String> = X): Boolean = pkg in apps && text.length > 20 && title.orEmpty().lowercase().let { "gmsrailway" in it || "southern railway" in it || "southernrailway" in it } && !Regex("""\b(liked|followed|reposted) (you|your)\b""").containsMatchIn(text)
}

/** What Railcomet may pick up by itself. Both are off until the owner allows them, and each works without the other. */
object Auto {
    /** The separate add-on of versions up to 1.0.2. This app does its work now. */
    const val OLD = "io.github.vikramma27.railcomet.addon"
    /** Whose notifications are looked at. The phone tests put their own name here. */
    @Volatile var apps = Pass.X
    /** The booking and its first change can arrive in the same second. One after the other, the change finds its ticket. */
    private val turn = Mutex()
    /** Android asks for both with one question. */
    val ASK = listOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS)
    /** New messages are noticed as they come. */
    fun sms(c: Context) = c.checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
    /** The railway's messages that are already on the phone may be looked through. */
    fun reads(c: Context) = c.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
    fun posts(c: Context): Boolean { val me = ComponentName(c, PostListener::class.java); return if (Build.VERSION.SDK_INT >= 27) c.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(me) else Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners").orEmpty().split(':').any { ComponentName.unflattenFromString(it) == me } }
    fun has(c: Context, pkg: String) = runCatching { c.packageManager.getPackageInfo(pkg, 0) }.isSuccess
    /** [passed] is true for a message that did not come from the railway. An unknown booking is only added when the message says everything about it. */
    suspend fun ticket(text: String, passed: Boolean = false): Unit = turn.withLock { Repo.ready.await(); val saved = Repo.withTickets { it }; val gone = Repo.memory.value.gone
        val l = TicketReader(Repo.stations).all(text, if (passed) "forwarded" else "sms", Instant.now()).filter { x -> val old = saved.firstOrNull { it.pnr == x.pnr }; if (old != null) !passed else x.pnr?.let(Pass::faint) !in gone && if (passed) !x.cancelled && !x.doubt && x.complete && x.riders.isNotEmpty() else fits(x) }
        // Counted as read only when its ticket is safe. If saving fails, the next look through the messages finds it again.
        for (x in l) Importer.add(x, null, x.from_); Repo.remember { it.copy(heard = if (passed) it.heard else (it.heard + Pass.mark(text)).distinct().takeLast(HEARD), smsAt = if (l.isEmpty()) it.smsAt else Instant.now().toString()) } }
    /** What the railway itself writes about a booking is kept even when a part is missing. The ticket then says what to fill in. */
    private fun fits(x: Ticket) = !x.cancelled && !x.doubt && x.train != null && x.date != null

    // ---- Messages that are already on the phone
    /** What came of looking through them. [seen] counts the railway's own messages. */
    data class Haul(val added: Int, val changed: Int, val seen: Int)
    private const val HEARD = 400
    /** Tickets can be booked about two months ahead, some four months. */
    private val BACK = Duration.ofDays(130)
    /**
     * Finds the tickets in the railway's booking messages that are already here: what was booked before Railcomet was installed, and what the phone kept back while it slept.
     * Android is asked only for messages sent under the railway's own names, so nobody else's are ever opened. By itself it goes on from the last time and leaves deleted tickets alone; [all] starts from the beginning. Null when the messages cannot be read.
     */
    suspend fun inbox(c: Context, all: Boolean = false): Haul? {
        if (!reads(c)) return null; Repo.ready.await()
        return turn.withLock {
            val m = Repo.memory.value; val now = Instant.now(); val first = now.minus(BACK); val since = instant(m.smsTo)?.minus(Duration.ofDays(1))?.takeIf { !all && it.isAfter(first) && it.isBefore(now) } ?: first
            val l = withContext(Dispatchers.IO) { rows(c, since) } ?: return@withLock null; val heard = m.heard.toSet(); val saved = Repo.withTickets { it }.mapNotNull { it.pnr }.toSet(); val found = LinkedHashMap<String, Ticket>(); val more = ArrayList<Ticket>()
            // One after the other, as they came: a booking, then its chart, then perhaps its cancellation.
            withContext(Dispatchers.Default) { val r = TicketReader(Repo.stations); for ((at, text) in l) { val old = Pass.mark(text) in heard; for (x in r.all(text, "sms", at)) { val p = x.pnr ?: continue; val k = found[p]
                if (p in saved) { if (!old) more += x } else if (k != null) found[p] = TicketReader.merge(k, x) else if (fits(x) && (all || !(old || Pass.faint(p) in m.gone))) found[p] = x } } }
            val today = now.ist().toLocalDate(); val due = found.values.filter { !it.cancelled && it.day?.isBefore(today.minusDays(1)) == false }; for (x in more + due) Importer.add(x, null, "sms")
            Repo.remember { it.copy(smsTo = now.toString(), heard = (it.heard + l.map { (_, s) -> Pass.mark(s) }).distinct().takeLast(HEARD), smsAt = if (due.isEmpty() && more.isEmpty()) it.smsAt else now.toString()) }
            Haul(due.size, more.map { it.pnr }.distinct().size, l.size)
        }
    }
    private fun rows(c: Context, since: Instant): List<Pair<Instant, String>>? = runCatching {
        val at = Telephony.Sms.DATE; val by = Telephony.Sms.ADDRESS
        c.contentResolver.query(Telephony.Sms.Inbox.CONTENT_URI, arrayOf(at, by, Telephony.Sms.BODY), "$at > ? AND ($by LIKE '%IRCTC%' OR $by LIKE '%IRSMS%' OR $by = '139')", arrayOf(since.toEpochMilli().toString()), "$at ASC")?.use { q -> val l = ArrayList<Pair<Instant, String>>(); while (q.moveToNext()) { val s = q.getString(2) ?: continue; if (Pass.sms(q.getString(1), s)) l += Instant.ofEpochMilli(q.getLong(0)) to s }; l }
    }.onFailure { Log.w("Railcomet", "the messages could not be read: ${it.javaClass.simpleName}") }.getOrNull()

    suspend fun post(text: String, at: Instant) { Repo.ready.await(); Repo.remember { it.copy(postAt = Instant.now().toString()) }; Repo.post(text, at) }
}

/** Android hands over a new SMS here. The work goes on while the encrypted storage is still opening. */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return; val m = Telephony.Sms.Intents.getMessagesFromIntent(i)?.filterNotNull().orEmpty(); if (m.isEmpty()) return
        val text = m.joinToString("") { it.messageBody ?: "" }; val from = m[0].displayOriginatingAddress ?: m[0].originatingAddress; val own = Pass.sms(from, text); if (!own && !Pass.friend(from, text)) return
        val done = goAsync(); val job = Repo.scope.launch { Auto.ticket(text, !own) }; Repo.scope.launch { withTimeoutOrNull(9_000) { job.join() }; done.finish() }
    }
}

/** Android shows this service every notification once the owner allows it. Only the railway's posts are looked at. */
class PostListener : NotificationListenerService() {
    override fun onListenerConnected() { runCatching { activeNotifications?.forEach(::look) } }
    /** Android sometimes lets go of a listener, for example to save memory. Whatever arrived meanwhile is read on the way back. */
    override fun onListenerDisconnected() = back(this)
    override fun onNotificationPosted(n: StatusBarNotification) = look(n)
    companion object {
        private val seen = LinkedHashSet<Int>()
        fun back(c: Context) { runCatching { requestRebind(ComponentName(c, PostListener::class.java)) } }
        @Synchronized private fun fresh(t: String): Boolean { if (!seen.add(t.hashCode())) return false; if (seen.size > 60) seen.remove(seen.first()); return true }
    }
    private fun look(n: StatusBarNotification) {
        if (n.packageName !in Auto.apps) return; val e = n.notification?.extras ?: return; val title = e.getCharSequence(Notification.EXTRA_TITLE)?.toString(); val text = (e.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: e.getCharSequence(Notification.EXTRA_TEXT))?.toString() ?: return
        if (Pass.post(n.packageName, title, text, Auto.apps) && fresh(text)) { val at = Instant.ofEpochMilli(n.notification.`when`.takeIf { it > 0 } ?: n.postTime); Repo.scope.launch { Auto.post(text, at) } }
    }
}
