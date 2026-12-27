package io.github.vikramma27.railcomet.trip

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.vikramma27.railcomet.MainActivity
import io.github.vikramma27.railcomet.alerts.Notify
import io.github.vikramma27.railcomet.data.Repo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import railcomet.core.Guide
import railcomet.core.WakeRule
import railcomet.core.t

/** A real alarm: it plays on the alarm channel, so silent mode does not stop it, and grows louder until someone stops it. */
class RingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + Repo.safe); private var player: MediaPlayer? = null; private var lock: PowerManager.WakeLock? = null; private var last = 0; private var level = -1; private var tone: ToneGenerator? = null
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(i: Intent?, f: Int, s: Int): Int {
        last = s; if (i?.action == "stop") { quiet(); return START_NOT_STICKY }
        // Before the phone was unlocked, only a number was known. As soon as the journeys can be read, it is told which one this is.
        val raw = i?.getStringExtra("trip"); val early = raw?.startsWith(Early.MARK) == true; if (early) Early.mark(this, raw!!); val id = if (early) Repo.trips.value.firstOrNull { Early.id(it.id) == raw }?.id ?: raw else raw; val test = id == null; val trip = Repo.trips.value.firstOrNull { it.id == id }; val to = trip?.let { Journeys.place(it.plan.stop) } ?: if (test) null else t("Your station", "உங்கள் நிலையம்")
        val title = if (test) t("This is how the alarm sounds", "அலாரம் இப்படி ஒலிக்கும்") else t("Wake up. $to is near", "எழுந்திருங்கள். $to அருகில்"); val now = Journeys.now.value?.takeIf { it.trip.id == id && it.fresh }
        val text = now?.let { t("${it.check.kmLeft.toInt()} km away. ${it.check.why}", "${it.check.kmLeft.toInt()} கி.மீ. தூரத்தில். ${it.check.why}") } ?: if (test) t("Tap Stop to end the test.", "சோதனையை முடிக்க 'நிறுத்து' தட்டவும்.") else t("From the timetable, so it may be early.", "அட்டவணைப்படி, சற்று முன்னதாக இருக்கலாம்.")
        val shut = getSystemService(android.os.UserManager::class.java).isUserUnlocked == false
        val open = PendingIntent.getActivity(this, 21, Intent(this, if (shut) WakeActivity::class.java else MainActivity::class.java).putExtra("go", "ring").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 22, Intent(this, RingService::class.java).setAction("stop"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = Notify.base(this, Notify.ALARM).setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)).setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_MAX).setSilent(Notify.here != null).setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setOngoing(true).setFullScreenIntent(open, true).setContentIntent(open).addAction(0, t("Stop the alarm", "அலாரத்தை நிறுத்து"), stop).build()
        try { ServiceCompat.startForeground(this, Notify.ALARM_ID, n, if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0) } catch (e: Exception) { Notify.post(this, Notify.ALARM_ID, n) }
        if (ringing.value == null) play(); val guide = now?.where?.guide ?: Guide.TIMETABLE; val left = now?.check?.minLeft ?: trip?.let { k -> runCatching { Journeys.tracker(k)?.let { WakeRule.check(it, k.plan, Repo.now()).minLeft } }.getOrNull() }
        ringing.value = Ring(id, to, trip?.coach, now?.check?.kmLeft, left, now?.check?.why ?: if (test) t("Test only", "சோதனை மட்டும்") else t("From the timetable, so it may be early", "அட்டவணைப்படி, சற்று முன்னதாக இருக்கலாம்"), test, if (trip == null || guide == Guide.GPS) null else left?.let(WakeRule::later))
        // Right after a restart the saved journeys may still be opening. The alarm does not wait for them; the name of the station follows.
        if (id != null && trip == null && !Repo.ready.isCompleted) scope.launch { Repo.ready.await(); if (ringing.value?.trip == id) { Notify.channels(this@RingService); onStartCommand(i, f, last) } }
        if (id != null && trip?.rang != true) Repo.scope.launch { Repo.ready.await(); Repo.changeTrip(id) { if (trip == null || it.plan == trip.plan) it.copy(rang = true, rungBy = guide) else it } }
        return START_NOT_STICKY
    }
    private fun play() {
        lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "railcomet:alarm").apply { acquire(12 * 60_000L) }; val am = getSystemService(AudioManager::class.java)
        // An alarm volume of nearly nothing would let someone sleep past their stop.
        runCatching { val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM); level = am.getStreamVolume(AudioManager.STREAM_ALARM); if (level < max * 6 / 10) am.setStreamVolume(AudioManager.STREAM_ALARM, max * 6 / 10, 0) else level = -1 }
        // The phone's alarm sound may be set to none or its file may be gone. Then the ringtone is tried, and at last a tone that needs no file.
        val sounds = listOf(RingtoneManager.TYPE_ALARM, RingtoneManager.TYPE_RINGTONE, RingtoneManager.TYPE_NOTIFICATION).flatMap { k -> listOfNotNull(runCatching { RingtoneManager.getActualDefaultRingtoneUri(this, k) }.getOrNull(), RingtoneManager.getDefaultUri(k)) }.distinct()
        player = sounds.firstNotNullOfOrNull { uri -> val m = MediaPlayer(); runCatching { m.apply { setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()); setDataSource(this@RingService, uri); isLooping = true; setVolume(.35f, .35f); prepare(); start() } }.onFailure { m.release() }.getOrNull() }
        if (player == null) scope.launch { tone = runCatching { ToneGenerator(AudioManager.STREAM_ALARM, 100) }.getOrNull(); while (tone != null) { runCatching { tone?.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 700) }; delay(1000) } }
        val v = getSystemService(Vibrator::class.java); runCatching { v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 700, 400, 700, 900), 0), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()) }
        scope.launch { for (k in 1..13) { delay(1500); val x = .35f + k * .05f; runCatching { player?.setVolume(x, x) } } }; scope.launch { delay(10 * 60_000); val r = ringing.value; quiet(); if (r != null && !r.test) Notify.care(this@RingService, t("${r.to}: the alarm rang for 10 minutes and stopped by itself.", "${r.to} அலாரம் 10 நிமிடம் ஒலித்துத் தானாக நின்றது.")) }
    }
    /** Ends the sound. An alarm that Android is about to deliver keeps the service alive and still rings. */
    private fun quiet() { scope.coroutineContext.cancelChildren(); runCatching { player?.stop(); player?.release() }; player = null; runCatching { tone?.stopTone(); tone?.release() }; tone = null; getSystemService(Vibrator::class.java).cancel(); if (level >= 0) runCatching { getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, level, 0) }; level = -1; lock?.takeIf { it.isHeld }?.release(); lock = null; ringing.value = null; ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE); Notify.cancel(this, Notify.ALARM_ID); stopSelf(last) }
    override fun onDestroy() { if (ringing.value != null) quiet(); scope.cancel(); super.onDestroy() }
    data class Ring(val trip: String?, val to: String?, val coach: String?, val km: Double?, val min: Double?, val why: String, val test: Boolean, /** For how many minutes it may be put off. Null when the stop is near or its distance is known for certain. */ val later: Int? = null)
    companion object {
        val ringing = MutableStateFlow<Ring?>(null)
        fun start(c: Context, trip: String?) {
            // Android can refuse a service started from the background. An exact alarm a moment later is always allowed to start it.
            runCatching { ContextCompat.startForegroundService(c, Intent(c, RingService::class.java).apply { trip?.let { putExtra("trip", it) } }) }.onFailure { if (trip != null) Journeys.ringSoon(c, trip, 2, true) }
        }
        fun stop(c: Context) { runCatching { c.startService(Intent(c, RingService::class.java).setAction("stop")) } }
    }
}
