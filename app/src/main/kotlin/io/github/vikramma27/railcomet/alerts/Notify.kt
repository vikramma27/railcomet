package io.github.vikramma27.railcomet.alerts

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import io.github.vikramma27.railcomet.MainActivity
import io.github.vikramma27.railcomet.R
import io.github.vikramma27.railcomet.data.Db
import io.github.vikramma27.railcomet.data.Repo
import io.github.vikramma27.railcomet.ui.Ui
import railcomet.core.*
import java.time.Instant

/** Every notification the app shows, and every reason one might not get through. */
object Notify {
    const val URGENT = "urgent"; const val LATE = "late"; /** Special trains have a sound and a look of their own. */ const val NEWS = "special"; const val TRIP = "trip"; const val ALARM = "alarm"; const val CARE = "care"; const val HUSH = "hush"; const val AHEAD = "ahead"; const val GO = "go"; const val FULL = "full"; const val VERSION = "version"
    private const val GROUP = "alerts"; const val SUMMARY = 7; const val TEST = 8; const val HEALTH = 9; const val TRIP_ID = 11; const val ALARM_ID = 12; const val START_ID = 13; const val STILL = 15; const val REFILL = 16; const val UPDATE = 17; private const val BACK = 19; private const val NOTED = 18
    /** The same rhythm as wheels over the joints of a track. */
    private val WHEELS = longArrayOf(0, 70, 60, 70, 260, 70, 60, 70, 260, 70, 60, 240)

    fun channels(c: Context) {
        val m = c.getSystemService(NotificationManager::class.java); val none = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
        // Up to version 1.0.3 special trains came like any other message. Whoever had silenced them keeps them silenced.
        val was = m.getNotificationChannel("news"); val off = was?.importance == NotificationManager.IMPORTANCE_NONE; if (was != null) m.deleteNotificationChannel("news")
        m.createNotificationChannels(listOf(
            NotificationChannel(URGENT, t("Cancelled, diverted, rescheduled", "ரத்து, வேறு பாதை, நேர மாற்றம்"), NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true) },
            NotificationChannel(LATE, t("Late trains and platforms", "தாமதம் மற்றும் நடைமேடை"), NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(NEWS, t("New special trains", "புதிய சிறப்பு ரயில்கள்"), if (off) NotificationManager.IMPORTANCE_NONE else NotificationManager.IMPORTANCE_HIGH).apply { description = t("With their own sound, their own picture, and the whole locked screen for your own routes", "தனி ஒலி, தனிப் படம், உங்கள் பாதைகளுக்குப் பூட்டுத் திரை முழுவதும்"); setSound(horn(c), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()); enableVibration(true); vibrationPattern = WHEELS; enableLights(true); lightColor = 0xffffbe3d.toInt(); lockscreenVisibility = Notification.VISIBILITY_PUBLIC },
            NotificationChannel(GO, t("Time to leave, wrong station", "புறப்படும் நேரம், தவறான நிலையம்"), NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true) },
            NotificationChannel(AHEAD, t("Reminders before a journey", "பயணத்துக்கு முன் நினைவூட்டல்கள்"), NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(HUSH, t("Quiet hours", "அமைதி நேரம்"), NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(FULL, t("Free checks are full again", "இலவசச் சோதனைகள் மீண்டும் நிரம்பின"), NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(VERSION, t("New versions of Railcomet", "Railcomet புதிய பதிப்புகள்"), NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(TRIP, t("Journey in progress", "நடப்புப் பயணம்"), NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(ALARM, t("Wake-up alarm", "எழுப்பும் அலாரம்"), NotificationManager.IMPORTANCE_HIGH).apply { setBypassDnd(true); setSound(null, none); lockscreenVisibility = Notification.VISIBILITY_PUBLIC },
            NotificationChannel(CARE, t("App needs attention", "கவனம் தேவை"), NotificationManager.IMPORTANCE_DEFAULT)))
    }
    /** By its name, because the number of a file may change with every version of the app, and Android keeps what it was told first. */
    private fun horn(c: Context) = android.net.Uri.parse("android.resource://${c.packageName}/raw/${c.resources.getResourceEntryName(R.raw.special)}")
    fun allowed(c: Context) = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    fun open(c: Context, where: String, code: Int = where.hashCode()): PendingIntent = PendingIntent.getActivity(c, code, Intent(c, MainActivity::class.java).setAction("open").putExtra("go", where).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    /** Tells whether it could be shown at all. */
    @SuppressLint("MissingPermission") fun post(c: Context, id: Int, n: Notification): Boolean { val m = c.getSystemService(NotificationManager::class.java); if (!may(c)) return false; m.notify(id, n); return true }
    /** Whether anything can be shown just now. The phone tests put their own answer here. */
    @Volatile var may: (Context) -> Boolean = { c -> allowed(c) && c.getSystemService(NotificationManager::class.java).areNotificationsEnabled() }
    fun cancel(c: Context, id: Int) = c.getSystemService(NotificationManager::class.java).cancel(id)
    fun base(c: Context, ch: String) = NotificationCompat.Builder(c, ch).setSmallIcon(R.drawable.ic_comet).setColor(0xffffbe3d.toInt())

    /** The app itself while it is in front of the owner. News is then shown inside it, and the notification waits quietly in the shade. */
    @Volatile var here: Ui? = null
    private val handler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    /** What a notification would have sounded and felt like, by the same rules: the channel's own choice, the phone's silent switch and Do Not Disturb. */
    private fun chime(c: Context, id: String) { val m = c.getSystemService(NotificationManager::class.java); val k = m.getNotificationChannel(id) ?: return; if (!allowed(c) || !m.areNotificationsEnabled() || k.importance < NotificationManager.IMPORTANCE_DEFAULT || m.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL) return; val mode = c.getSystemService(AudioManager::class.java).ringerMode
        if (mode == AudioManager.RINGER_MODE_NORMAL) runCatching { k.sound?.let { s -> RingtoneManager.getRingtone(c, s)?.apply { k.audioAttributes?.let { audioAttributes = it }; play() } } }; if (mode != AudioManager.RINGER_MODE_SILENT && (k.shouldVibrate() || mode == AudioManager.RINGER_MODE_VIBRATE)) runCatching { c.getSystemService(android.os.Vibrator::class.java).vibrate(android.os.VibrationEffect.createWaveform(if (id == NEWS) WHEELS else longArrayOf(0, 180, 120, 180), -1)) } }
    private fun channel(d: Decision) = if (!d.sound) HUSH else if (d.alert.kind.urgent && !d.alert.loose) URGENT else LATE
    private fun inside(c: Context, d: Decision): Boolean { val u = here ?: return false; if (d.notify) handler.post { u.card = d.alert; if (d.sound) chime(c, channel(d)) }; return true }
    /** The same for a special train. */
    internal fun inside(c: Context, a: Alert): Boolean { val u = here ?: return false; handler.post { u.card = a; chime(c, NEWS) }; return true }

    private fun build(c: Context, d: Decision, quiet: Boolean): Notification {
        val a = d.alert; val now = Repo.now(); val at = instant(a.eventAt); val src = Age.source(a.source, at, now)
        val ch = channel(d)
        val lines = listOfNotNull(if (a.train == null) null else a.body, if (a.late) t("This is late news.", "இது தாமதமாக வந்த செய்தி.") else null, a.conflict?.let { t("Another source differs. $it", "வேறு மூலம் மாறுபடுகிறது. $it") }, src).joinToString("\n")
        val b = base(c, ch).setContentTitle(a.title).setContentText(if (a.train == null) src else a.body).setStyle(NotificationCompat.BigTextStyle().bigText(lines)).setContentIntent(open(c, "alert:${a.key}", a.notif)).setAutoCancel(true).setOnlyAlertOnce(!d.notify).setGroup(GROUP).setSilent(quiet).setSubText(Age.label(a.source.label)).setCategory(NotificationCompat.CATEGORY_STATUS)
        // The time shown is when it happened, not when the phone heard of it.
        if (at != null) b.setWhen(at.toEpochMilli()).setShowWhen(true)
        a.train?.let { n -> b.addAction(0, t("Mute this train", "இந்த ரயிலை அமைதியாக்கு"), PendingIntent.getBroadcast(c, a.notif, Intent(c, MuteReceiver::class.java).putExtra("train", n).putExtra("notif", a.notif), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)) }
        return b.build()
    }
    fun alert(c: Context, d: Decision) = post(c, d.alert.notif, build(c, d, inside(c, d)))
    /** New words for a notification that is still on the screen, without a sound. One that was swiped away stays away. */
    fun again(c: Context, a: Alert) { if (c.getSystemService(NotificationManager::class.java).activeNotifications.any { it.id == a.notif && it.tag == null }) post(c, a.notif, build(c, Decision(a, false, false, "again"), true)) }
    /** Many at once, as in a cyclone, make one notification with a list. The single ones it stands for go away, or an old "cancelled" would stay beside "runs again". */
    fun summary(c: Context, title: String, l: List<Decision>) {
        l.forEach { cancel(c, it.alert.notif) }; val s = NotificationCompat.InboxStyle(); l.take(6).forEach { s.addLine(it.alert.title) }; if (l.size > 6) s.setSummaryText(t("and ${l.size - 6} more", "மேலும் ${l.size - 6}")); val top = l.maxByOrNull { it.alert.source.label == Label.OFFICIAL }!!.alert
        val quiet = inside(c, l.firstOrNull { it.sound } ?: l.first()); post(c, SUMMARY, base(c, if (l.any { it.sound }) URGENT else HUSH).setSilent(quiet).setContentTitle(title).setContentText(Age.source(top.source, instant(top.eventAt), Repo.now())).setStyle(s).setContentIntent(open(c, "alerts")).setAutoCancel(true).build())
    }
    fun test(c: Context) = post(c, TEST, base(c, URGENT).setContentTitle(t("Test alert", "சோதனை அறிவிப்பு")).setContentText(t("Alerts reach this phone.", "அறிவிப்புகள் இந்த மொபைலை அடைகின்றன.")).setContentIntent(open(c, "checks")).setAutoCancel(true).build())
    private fun gone() = t("Saved data could not be opened", "சேமித்த தரவைத் திறக்க முடியவில்லை")
    private fun again() = t("Railcomet had to start empty. Your tickets, journeys and watches are not on this phone any more. Restore your backup file in More, or add them again.", "Railcomet காலியாகத் தொடங்கியது. உங்கள் டிக்கெட்டுகள், பயணங்கள், கவனிப்புகள் இந்த மொபைலில் இல்லை. 'மேலும்' பகுதியில் காப்புக் கோப்பை மீட்டெடுக்கவும், அல்லது மீண்டும் சேர்க்கவும்.")
    /** May happen in the night while the app is closed, and without a server no alert would ever come, so this cannot wait for the owner to look. */
    fun lost(c: Context) = care(c, again(), gone())
    /** A short word that something was done, gone again after a few seconds. */
    fun noted(c: Context, title: String, text: String) = post(c, NOTED, base(c, HUSH).setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)).setTimeoutAfter(15_000).setAutoCancel(true).build())
    /** The server has been silent for long, or is back. Whoever relies on alerts must know that none can come; nobody has to be woken for it. */
    fun pulse(c: Context, say: Watchman.Say, p: Pulse) { if (say == Watchman.Say.NOTHING) return; val down = say == Watchman.Say.DOWN; val (title, text) = if (down) Watchman.title() to Watchman.words(p) else Watchman.back()
        post(c, STILL, base(c, if (down && !Ahead.asleep(Repo.now(), Repo.settings.value.quiet)) CARE else HUSH).setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(open(c, "checks")).setAutoCancel(!down).setTimeoutAfter(if (down) 0 else 6 * 3_600_000L).build()) }
    /** A new version is there, or is already here and waits for one tap. */
    fun update(c: Context, r: Release, ready: Boolean): Boolean { val text = if (ready) t("Tap to install it. Your tickets and settings stay.", "நிறுவத் தட்டவும். உங்கள் டிக்கெட்டுகளும் அமைப்புகளும் அப்படியே இருக்கும்.") else t("Tap to see what is new and to install it, ${r.mb} MB.", "புதியதைப் பார்த்து நிறுவத் தட்டவும், ${r.mb} MB."); return post(c, UPDATE, base(c, VERSION).setSilent(Ahead.asleep(Repo.now(), Repo.settings.value.quiet)).setContentTitle(t("Railcomet ${r.version} is here", "Railcomet ${r.version} வந்துள்ளது")).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(open(c, "update")).setAutoCancel(true).build()) }
    /** It has been put in place. Without a sound, because that often happens at night. */
    fun updated(c: Context, again: Boolean): Boolean { val v = io.github.vikramma27.railcomet.BuildConfig.VERSION_NAME; val text = t("Your tickets, alarms and settings are all here. Tap to open.", "உங்கள் டிக்கெட்டுகள், அலாரங்கள், அமைப்புகள் எல்லாம் உள்ளன. திறக்கத் தட்டவும்."); return post(c, UPDATE, base(c, VERSION).setSilent(true).setContentTitle(if (again) t("Railcomet $v was installed again", "Railcomet $v மீண்டும் நிறுவப்பட்டது") else t("Railcomet was updated to $v", "Railcomet $v-க்குப் புதுப்பிக்கப்பட்டது")).setContentText(text).setContentIntent(open(c, "update")).setAutoCancel(true).build()) }
    /** The saved data was damaged, and the copy made before the last update took its place. */
    fun restored(c: Context, at: Instant): Boolean { val text = t("Railcomet went back to the copy it made before its last update, on ${day(at.ist().toLocalDate())}. What you added after that is missing.", "கடைசிப் புதுப்பிப்புக்கு முன் ${day(at.ist().toLocalDate())} அன்று எடுத்த நகலுக்கு Railcomet திரும்பியது. அதன் பின் சேர்த்தவை இல்லை."); return post(c, BACK, base(c, CARE).setContentTitle(t("Saved data was damaged", "சேமித்த தரவு சேதமடைந்தது")).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(open(c, "tickets")).setAutoCancel(true).build()) }
    /** Once a month, without a sound: what can be used freely again. */
    fun refilled(c: Context, l: List<Free>, next: Instant?): Boolean { val text = l.mapNotNull { f -> io.github.vikramma27.railcomet.ui.freeName(f.id)?.let { t("$it: ${io.github.vikramma27.railcomet.ui.count(f.left)} left", "$it: ${io.github.vikramma27.railcomet.ui.count(f.left)} மீதம்") } }.joinToString("\n") + (next?.let { "\n" + t("Next refill on ${day(it.ist().toLocalDate())}", "அடுத்து நிரம்புவது ${day(it.ist().toLocalDate())}") } ?: "")
        return post(c, REFILL, base(c, FULL).setContentTitle(t("Free checks are full again", "இலவசச் சோதனைகள் மீண்டும் நிரம்பின")).setContentText(text.substringBefore("\n")).setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(open(c, "free")).setAutoCancel(true).build()) }
    fun care(c: Context, text: String, title: String = t("Railcomet needs a look", "Railcomet கவனம் தேவை")) = post(c, HEALTH, base(c, CARE).setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(open(c, "checks")).setAutoCancel(true).build())

    /** Do Not Disturb can silence alarms too: always in total silence, and otherwise when alarms are not among its exceptions. */
    fun silenced(c: Context): Boolean { val m = c.getSystemService(NotificationManager::class.java); val f = m.currentInterruptionFilter; return f == NotificationManager.INTERRUPTION_FILTER_NONE || (Build.VERSION.SDK_INT >= 30 && f == NotificationManager.INTERRUPTION_FILTER_PRIORITY && runCatching { m.consolidatedNotificationPolicy.let { it.priorityCategories and NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS == 0 } }.getOrDefault(false)) }
    /** The first kind of alert somebody has switched off in the phone's settings. */
    fun muted(c: Context): String? = c.getSystemService(NotificationManager::class.java).let { m -> listOf(URGENT, ALARM, GO, LATE, AHEAD, NEWS).firstOrNull { m.getNotificationChannel(it)?.importance == NotificationManager.IMPORTANCE_NONE } }
    /** Special trains were turned down in the phone's settings: they come, but do not show themselves over other apps. */
    fun dulled(c: Context): String? = NEWS.takeIf { id -> c.getSystemService(NotificationManager::class.java).getNotificationChannel(id)?.importance.let { it != null && it > NotificationManager.IMPORTANCE_NONE && it < NotificationManager.IMPORTANCE_HIGH } }
    /** How much room is left for the app's data. The phone tests answer for a full phone. */
    @Volatile var room: (Context) -> Long = { it.filesDir.usableSpace }
    enum class Fix { NOTIFICATIONS, CHANNEL, DULL, START, SILENCE, STORAGE, BATTERY, EXACT, FULLSCREEN, LINK, CLOCK, UNUSED, SEEN, NONE }
    data class Problem(val title: String, val say: String, val fix: Fix, val grave: Boolean = true)
    /** What could keep an alert or an alarm from arriving, worst first. Shown in the app, because a notification could not say it. */
    fun problems(c: Context): List<Problem> {
        val m = c.getSystemService(NotificationManager::class.java); val out = ArrayList<Problem>(); val s = Repo.settings.value; val mem = Repo.memory.value
        if (Db.lost || mem.lost) out += Problem(gone(), again(), Fix.SEEN)
        if (!allowed(c) || !m.areNotificationsEnabled()) out += Problem(t("Notifications are off", "அறிவிப்புகள் அணைக்கப்பட்டுள்ளன"), t("No alert can reach you until you allow them.", "அனுமதிக்கும் வரை எந்த அறிவிப்பும் வராது."), Fix.NOTIFICATIONS)
        else for (id in listOf(URGENT, ALARM, GO, LATE, AHEAD, NEWS)) if (m.getNotificationChannel(id)?.importance == NotificationManager.IMPORTANCE_NONE) out += Problem(t("\"${m.getNotificationChannel(id).name}\" is muted", "\"${m.getNotificationChannel(id).name}\" அமைதியாக உள்ளது"), t("These alerts will not show.", "இந்த அறிவிப்புகள் தெரியாது."), Fix.CHANNEL, id == URGENT || id == ALARM)
        if (allowed(c) && dulled(c) != null) out += Problem(t("New special trains come quietly", "புதிய சிறப்பு ரயில் அறிவிப்பு அமைதியாக வரும்"), t("They were turned down in the phone's settings, so they do not show themselves over other apps and are easy to miss.", "மொபைல் அமைப்பில் குறைக்கப்பட்டுள்ளது; மற்ற ஆப்களின் மேல் தெரியாது, கவனிக்காமல் போகலாம்."), Fix.DULL, false)
        if (silenced(c)) out += Problem(t("Do Not Disturb silences alarms", "தொந்தரவு செய்யாதே அலாரத்தை அமைதியாக்குகிறது"), t("The wake-up alarm would make no sound. Allow alarms in the phone's Do Not Disturb settings, or switch it off before you sleep.", "எழுப்பும் அலாரம் ஒலிக்காது. மொபைலின் 'தொந்தரவு செய்யாதே' அமைப்பில் அலாரங்களை அனுமதிக்கவும், அல்லது தூங்கும் முன் அணைக்கவும்."), Fix.SILENCE, Repo.trips.value.any { it.on && !it.rang })
        if (Repo.full.value || runCatching { room(c) }.getOrDefault(Long.MAX_VALUE) < 30L * 1024 * 1024) out += Problem(t("The phone's storage is full", "மொபைலின் சேமிப்பிடம் நிரம்பிவிட்டது"), t("New alerts, tickets and journeys cannot be saved until you free some space.", "இடத்தைக் காலிசெய்யும் வரை புதிய அறிவிப்புகள், டிக்கெட்டுகள், பயணங்களைச் சேமிக்க முடியாது."), Fix.STORAGE)
        if (Build.VERSION.SDK_INT in 31..32 && !c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()) out += Problem(t("Exact alarms are not allowed", "துல்லிய அலாரம் அனுமதிக்கப்படவில்லை"), t("The wake-up alarm could ring late.", "எழுப்பும் அலாரம் தாமதமாக ஒலிக்கலாம்."), Fix.EXACT)
        if (Build.VERSION.SDK_INT >= 34 && !m.canUseFullScreenIntent()) out += Problem(t("The alarm cannot fill the screen", "அலாரம் முழுத்திரையில் தெரியாது"), t("It still rings, but only as a notification.", "ஒலிக்கும், ஆனால் அறிவிப்பாக மட்டும்."), Fix.FULLSCREEN, false)
        if (!c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)) out += Problem(t("The battery saver can delay alerts", "பேட்டரி சேமிப்பு அறிவிப்புகளைத் தாமதிக்கலாம்"), brand(), Fix.BATTERY, false)
        if (io.github.vikramma27.railcomet.ui.Unused.fixable(c)) out += Problem(t("Android may switch this app off", "Android இந்த ஆப்பை நிறுத்தக்கூடும்"), t("If you do not open Railcomet for a few months, Android takes its permissions away and stops its alerts. Tap here: Railcomet shows you the one switch to turn off.", "சில மாதங்கள் Railcomet-ஐத் திறக்காவிட்டால், Android அதன் அனுமதிகளை நீக்கி அறிவிப்புகளை நிறுத்தும். இங்கே தட்டவும்: அணைக்க வேண்டிய ஒரே சுவிட்சை Railcomet காட்டும்."), Fix.UNUSED, false)
        if (s.server == null || s.token == null) Repo.shut()?.let { out += Problem(t("Not connected", "இணைக்கப்படவில்லை"), it.say, Fix.LINK) }
        else if (mem.pulse.told) out += Problem(Watchman.title(), Watchman.words(mem.pulse), Fix.NONE)
        else instant(mem.contact)?.let { val h = (Instant.now().epochSecond - it.epochSecond) / 3600; if (h >= 6) out += Problem(t("No word from the server for $h hours", "$h மணி நேரமாக சர்வரிடமிருந்து தகவல் இல்லை"), mem.say ?: t("New alerts may be missing.", "புதிய அறிவிப்புகள் விடுபட்டிருக்கலாம்."), Fix.NONE) }
        mem.cut?.let { out += Problem(t("This phone kept Railcomet from working for $it hours", "இந்த மொபைல் $it மணி நேரம் Railcomet-ஐ இயங்க விடவில்லை"), t("Alerts from that time came late. ", "அந்த நேரத்து அறிவிப்புகள் தாமதமாக வந்தன. ") + brand(), Fix.START) }
        mem.skew?.let { out += Problem(t("This phone's clock is wrong", "இந்த மொபைலின் நேரம் தவறு"), t("It is ${kotlin.math.abs(it) / 60} min off. Railcomet uses the server's clock instead.", "${kotlin.math.abs(it) / 60} நிமிட வேறுபாடு. Railcomet சர்வரின் நேரத்தைப் பயன்படுத்துகிறது."), Fix.CLOCK, false) }
        // A new timetable gives many trains another number. The old one goes on being watched for nothing.
        for (no in Repo.watched().filter { !it.muted }.mapNotNull { it.train }.distinct()) if (no in mem.unknown) out += Problem(t("No service knows train $no any more", "ரயில் $no பற்றி எந்தச் சேவைக்கும் தெரியவில்லை"), t("Its number may have changed with a new timetable. Look for the train by its two stations, and watch the number you find there.", "புதிய அட்டவணையில் எண் மாறியிருக்கலாம். இரு நிலையங்களைக் கொண்டு ரயிலைத் தேடி, அங்கு காணும் எண்ணைக் கவனிக்கவும்."), Fix.NONE, false)
        if (mem.dry && mem.autoDay == Repo.now().ist().toLocalDate().toString()) out += Problem(t("The free live services are used up until midnight", "இலவச நேரலைச் சேவைகள் நள்ளிரவு வரை முடிந்தன"), t("Until then Railcomet cannot look by itself whether the trains you watch are late. Cancellations, changes and new special trains still arrive.", "அதுவரை நீங்கள் கவனிக்கும் ரயில்களின் தாமதத்தை Railcomet தானாகப் பார்க்க முடியாது. ரத்து, மாற்றங்கள், புதிய சிறப்பு ரயில்கள் பற்றிய அறிவிப்புகள் வரும்."), Fix.NONE, false)
        return out
    }
    /** Samsung, Oppo and Poco each hide the setting somewhere else. */
    fun brand(): String = when (Build.MANUFACTURER.lowercase()) {
        "samsung" -> t("Open Settings, Apps, Railcomet, Battery, and choose Unrestricted.", "அமைப்புகள், ஆப்ஸ், Railcomet, பேட்டரி சென்று 'Unrestricted' தேர்வு செய்யவும்.")
        "oppo", "realme", "oneplus" -> t("Open Settings, Apps, Railcomet, Battery usage, and allow background activity and auto launch.", "அமைப்புகள், ஆப்ஸ், Railcomet, பேட்டரி பயன்பாடு சென்று பின்னணிச் செயல்பாடு மற்றும் தானியங்கித் தொடக்கத்தை அனுமதிக்கவும்.")
        "xiaomi", "redmi", "poco" -> t("Open Settings, Apps, Railcomet, turn on Autostart, and set Battery saver to No restrictions.", "அமைப்புகள், ஆப்ஸ், Railcomet சென்று Autostart ஐ இயக்கி, பேட்டரி சேமிப்பை 'No restrictions' ஆக்கவும்.")
        else -> t("Let Railcomet run without battery limits.", "பேட்டரி வரம்பு இல்லாமல் Railcomet இயங்க அனுமதிக்கவும்.")
    }
}
