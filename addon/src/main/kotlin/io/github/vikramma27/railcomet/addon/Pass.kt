package io.github.vikramma27.railcomet.addon

import android.app.Notification
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** Decides what may leave this app. Everything else is dropped unread. */
object Pass {
    const val MAIN = "io.github.vikramma27.railcomet"
    private val x = setOf("com.twitter.android", "com.twitter.android.lite"); private val pnr = Regex("""PNR\W{0,4}(?:No\W{0,3})?\d{10}\b|PNR\W{0,4}\d{3}-\d{7}\b""", RegexOption.IGNORE_CASE); private val ten = Regex("""\b\d{10}\b""")
    private val secret = Regex("""\b(OTP|one.time password|verification code|password)\b""", RegexOption.IGNORE_CASE)
    /** Booking messages come from sender names such as VM-IRCTCi. Codes and passwords are never passed on. */
    fun sms(from: String?, text: String): Boolean = !secret.containsMatchIn(text) && (pnr.containsMatchIn(text) || (from.orEmpty().uppercase().let { "IRCTC" in it || "INRAIL" in it || "RAILWY" in it } && ten.containsMatchIn(text)))
    /** Only posts by the General Manager of Southern Railway, as shown by the X app. */
    fun post(pkg: String, title: String?, text: String): Boolean = pkg in x && text.length > 20 && title.orEmpty().lowercase().let { "gmsrailway" in it || "southern railway" in it || "southernrailway" in it } && !Regex("""\b(liked|followed|reposted) (you|your)\b""").containsMatchIn(text)
    fun send(c: Context, kind: String, text: String, at: Long) = c.sendBroadcast(Intent("$MAIN.ADDON").setClassName(MAIN, "$MAIN.trip.AddonReceiver").addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES).putExtra("kind", kind).putExtra("text", text).putExtra("at", at)).also { c.getSharedPreferences("last", Context.MODE_PRIVATE).edit().putLong(kind, System.currentTimeMillis()).apply() }
}
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return; val m = Telephony.Sms.Intents.getMessagesFromIntent(i)?.filterNotNull().orEmpty(); if (m.isEmpty()) return
        val text = m.joinToString("") { it.messageBody ?: "" }; if (Pass.sms(m[0].originatingAddress, text)) Pass.send(c, "sms", text, m[0].timestampMillis)
    }
}
class PostListener : NotificationListenerService() {
    private val seen = LinkedHashSet<Int>()
    override fun onListenerConnected() { runCatching { activeNotifications?.forEach(::look) } }
    /** Android sometimes lets go of a listener, for example to save memory. Whatever arrived meanwhile is read on the way back. */
    override fun onListenerDisconnected() = back(this)
    override fun onNotificationPosted(n: StatusBarNotification) = look(n)
    companion object { fun back(c: Context) { runCatching { requestRebind(ComponentName(c, PostListener::class.java)) } } }
    private fun look(n: StatusBarNotification) {
        val e = n.notification?.extras ?: return; val title = e.getCharSequence(Notification.EXTRA_TITLE)?.toString(); val texts = listOfNotNull(e.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: e.getCharSequence(Notification.EXTRA_TEXT)).map { it.toString() }
        for (t in texts) if (Pass.post(n.packageName, title, t) && seen.add(t.hashCode())) { if (seen.size > 60) seen.remove(seen.first()); Pass.send(this, "x", t, n.notification.`when`.takeIf { it > 0 } ?: n.postTime) }
    }
}
