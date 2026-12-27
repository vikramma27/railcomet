package io.github.vikramma27.railcomet.trip

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.UserManager
import io.github.vikramma27.railcomet.alerts.Notify
import io.github.vikramma27.railcomet.data.Repo
import railcomet.core.Lang
import java.security.MessageDigest

/** A phone that restarts at night stays locked, and until somebody unlocks it no app can read what it has saved. So the time of each alarm is written down once more where Android can read it early.
 *  It is only a time, and a number that says nothing to anybody else: no train, no station and no name. */
object Early {
    const val MARK = "early:"
    private fun box(c: Context) = c.createDeviceProtectedStorageContext().getSharedPreferences("early", Context.MODE_PRIVATE)
    /** Whether the saved data can be read yet. */
    fun open(c: Context) = c.getSystemService(UserManager::class.java).isUserUnlocked
    /** Mixed with a secret of this phone, so the train and the day cannot be found by trying. */
    fun id(trip: String) = MARK + MessageDigest.getInstance("SHA-256").digest((Repo.settings.value.phone + "|" + trip).toByteArray()).take(8).joinToString("") { "%02x".format(it) }
    fun tamil(c: Context) = box(c).getBoolean("ta", false)
    fun set(c: Context, trip: String, at: Long, until: Long) { val k = id(trip); box(c).edit().putString(k, "$at|$until").remove("$k|rang").putBoolean("ta", Lang.tamil).apply(); alarms(c).cancel(call(c, k)) }
    fun drop(c: Context, trip: String) { val k = id(trip); if (box(c).contains(k)) box(c).edit().remove(k).remove("$k|rang").apply(); alarms(c).cancel(call(c, k)) }
    /** It has rung, and the journey itself could not be marked yet. */
    fun mark(c: Context, k: String) = box(c).edit().putBoolean("$k|rang", true).commit()
    fun rang(c: Context, trip: String) = box(c).getBoolean(id(trip) + "|rang", false)
    /** What would ring now. For the phone tests. */
    fun times(c: Context): Map<String, Long> = box(c).all.filter { it.key.startsWith(MARK) && it.value is String }.mapValues { (it.value as String).substringBefore('|').toLong() }
    /** Sets every alarm while the phone is still locked. */
    fun arm(c: Context) {
        val now = System.currentTimeMillis(); val am = alarms(c)
        for ((k, v) in box(c).all) { if (!k.startsWith(MARK) || v !is String || box(c).getBoolean("$k|rang", false)) continue; val (at, until) = v.split('|').mapNotNull { it.toLongOrNull() }.takeIf { it.size == 2 } ?: continue; if (now > until) continue; val ms = maxOf(at, now + 3000)
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setAlarmClock(AlarmManager.AlarmClockInfo(ms, Notify.open(c, "alerts")), call(c, k)) else am.setWindow(AlarmManager.RTC_WAKEUP, ms, 60_000, call(c, k)) }
    }
    private fun alarms(c: Context) = c.getSystemService(AlarmManager::class.java)
    private fun call(c: Context, k: String) = PendingIntent.getBroadcast(c, k.hashCode(), Intent(c, EarlyReceiver::class.java).setAction("early").putExtra("early", k).addFlags(Intent.FLAG_RECEIVER_FOREGROUND), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}

/** Android calls this one before the phone is unlocked. */
class EarlyReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        // Once the phone is unlocked, the alarm with all its details is set again and takes the place of this one.
        if (i.action == Intent.ACTION_LOCKED_BOOT_COMPLETED) { if (!Early.open(c)) Early.arm(c); return }
        RingService.start(c, i.getStringExtra("early") ?: return)
    }
}
