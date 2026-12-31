package io.github.vikramma27.railcomet

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import androidx.work.Configuration
import androidx.work.WorkManager
import io.github.vikramma27.railcomet.alerts.Notify
import io.github.vikramma27.railcomet.alerts.Work
import io.github.vikramma27.railcomet.data.Repo
import io.github.vikramma27.railcomet.trip.Early
import io.github.vikramma27.railcomet.trip.Journeys
import kotlinx.coroutines.launch
import railcomet.core.Lang

class App : Application() {
    private var begun = false
    override fun onCreate() {
        super.onCreate(); if (Early.open(this)) return begin()
        // The phone has restarted and nobody has unlocked it yet. Only the early alarm can run now; everything else waits for the saved data.
        Lang.tamil = Early.tamil(this)
        ContextCompat.registerReceiver(this, object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { runCatching { unregisterReceiver(this) }; begin() } }, IntentFilter(Intent.ACTION_USER_UNLOCKED), ContextCompat.RECEIVER_NOT_EXPORTED)
    }
    /** Opens the saved data. Whoever needs it first calls this, and it happens once. */
    @Synchronized fun begin() { if (begun) return; begun = true; if (!WorkManager.isInitialized()) WorkManager.initialize(this, Configuration.Builder().build()); Notify.channels(this); Repo.start(this); Work.schedule(this); Repo.scope.launch { Repo.ready.await(); io.github.vikramma27.railcomet.data.Updater.landed(this@App, false); Repo.mend(); Repo.firstPictures(); Journeys.catchUp(this@App); io.github.vikramma27.railcomet.trip.Importer.again(this@App) } }
}
