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
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import io.github.vikramma27.railcomet.data.Repo
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import railcomet.core.TicketReader
import java.time.Instant

/** Decides what may be read at all. Everything else is dropped at once: not kept, not logged and never sent anywhere. */
object Pass {
    val X = setOf("com.twitter.android", "com.twitter.android.lite")
    private val pnr = Regex("""PNR\W{0,4}(?:No\W{0,3})?\d{10}\b|PNR\W{0,4}\d{3}-\d{7}\b""", RegexOption.IGNORE_CASE); private val ten = Regex("""\b\d{10}\b""")
    private val secret = Regex("""\b(OTP|one.time password|verification code|password)\b""", RegexOption.IGNORE_CASE)
    /** Booking messages come from sender names such as VM-IRCTCi. Codes and passwords are never read. */
    fun sms(from: String?, text: String): Boolean = !secret.containsMatchIn(text) && (pnr.containsMatchIn(text) || (from.orEmpty().uppercase().let { "IRCTC" in it || "INRAIL" in it || "RAILWY" in it } && ten.containsMatchIn(text)))
    /** Only posts by the General Manager of Southern Railway, as shown by the X app. */
    fun post(pkg: String, title: String?, text: String, apps: Set<String> = X): Boolean = pkg in apps && text.length > 20 && title.orEmpty().lowercase().let { "gmsrailway" in it || "southern railway" in it || "southernrailway" in it } && !Regex("""\b(liked|followed|reposted) (you|your)\b""").containsMatchIn(text)
}

/** What Railcomet may pick up by itself. Both are off until the owner allows them, and each works without the other. */
object Auto {
    /** The separate add-on of versions up to 1.0.2. This app does its work now. */
    const val OLD = "io.github.vikramma27.railcomet.addon"
    /** Whose notifications are looked at. The phone tests put their own name here. */
    @Volatile var apps = Pass.X
    fun sms(c: Context) = c.checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
    fun posts(c: Context): Boolean { val me = ComponentName(c, PostListener::class.java); return if (Build.VERSION.SDK_INT >= 27) c.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(me) else Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners").orEmpty().split(':').any { ComponentName.unflattenFromString(it) == me } }
    fun has(c: Context, pkg: String) = runCatching { c.packageManager.getPackageInfo(pkg, 0) }.isSuccess
    suspend fun ticket(text: String) { Repo.ready.await(); if (TicketReader(Repo.stations).read(text, "sms", Instant.now()) == null) return; Importer.text(text, "sms"); Repo.remember { it.copy(smsAt = Instant.now().toString()) } }
    suspend fun post(text: String, at: Instant) { Repo.ready.await(); Repo.remember { it.copy(postAt = Instant.now().toString()) }; Repo.post(text, at) }
}

/** Android hands over a new SMS here. The work goes on while the encrypted storage is still opening. */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return; val m = Telephony.Sms.Intents.getMessagesFromIntent(i)?.filterNotNull().orEmpty(); if (m.isEmpty()) return
        val text = m.joinToString("") { it.messageBody ?: "" }; if (!Pass.sms(m[0].originatingAddress, text)) return
        val done = goAsync(); val job = Repo.scope.launch { Auto.ticket(text) }; Repo.scope.launch { withTimeoutOrNull(9_000) { job.join() }; done.finish() }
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
