package io.github.vikramma27.railcomet.trip

import android.Manifest
import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.telephony.CellInfo
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellIdentityNr
import android.telephony.TelephonyManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.vikramma27.railcomet.alerts.Notify
import io.github.vikramma27.railcomet.data.Repo
import io.github.vikramma27.railcomet.data.Trip
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import railcomet.core.*
import java.time.Instant

/** Follows one trip with the screen off and mobile data off: GPS first, phone masts next, the timetable last. */
class TripService : Service(), LocationListener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + Repo.safe); private var trip: Trip? = null; private var tracker: Tracker? = null; private var saved = 0L; private var slow = false; private var warned = false; private val starts = SupervisorJob(scope.coroutineContext[Job]); private var last = 0; private var loop: Job? = null; private var hear: Job? = null; private var speed: Double? = null
    override fun onBind(i: Intent?): IBinder? = null
    /** Without this the phone may sleep in a coach with no GPS, and nobody would listen to the masts. */
    private val lock by lazy { getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "railcomet:trip").apply { setReferenceCounted(false) } }
    private val lm by lazy { getSystemService(LocationManager::class.java) }

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        last = startId; if (i?.action == "stop") { rest(); ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE); stopSelf(last); return START_NOT_STICKY }
        val first = Notify.base(this, Notify.TRIP).setContentTitle(t("Following your train", "உங்கள் ரயிலைப் பின்தொடர்கிறது")).setOngoing(true).build()
        try { ServiceCompat.startForeground(this, Notify.TRIP_ID, first, if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0) }
        catch (e: Exception) { // Android refuses this from the background or without permission. The timetable alarm is still set.
            val c = applicationContext; Repo.scope.launch { Repo.ready.await(); Repo.trips.value.firstOrNull { it.tracking && it.on && !it.rang }?.let { Journeys.goOn(c, it, false) } }; stopSelf(last); return START_NOT_STICKY }
        scope.launch(starts) {
            Repo.ready.await(); val id = i?.getStringExtra("trip") ?: Repo.trips.value.firstOrNull { it.tracking }?.id; val t = id?.let { Repo.trip(it) }; val k = t?.let { Journeys.tracker(it) }; if (t == null || k == null) { stopSelf(last); return@launch }
            // Started again for the same journey: what GPS has found so far is kept.
            if (trip?.id == t.id) return@launch
            trip?.let { o -> Repo.scope.launch { Repo.changeTrip(o.id) { it.copy(tracking = false) } } }; loop?.cancel(); saved = 0; slow = false; warned = false
            val at = Repo.now().toString(); trip = t.copy(tracking = true, lastAt = at); tracker = k; Notify.cancel(this@TripService, Notify.START_ID); runCatching { Repo.changeTrip(t.id) { it.copy(tracking = true, lastAt = at) } }; listen(3000)
            if (hear == null) hear = scope.launch { Repo.trips.collect { l -> l.firstOrNull { it.id == trip?.id }?.let { changed(it) } } }
            loop = scope.launch { while (trip != null) { lock.acquire(5 * 60_000L); look(); delay(if (slow) 60_000 else 15_000) } }
        }
        return START_STICKY
    }
    /** The owner chose another station, distance or time on the way. */
    private fun changed(n: Trip) { val o = trip ?: return; val new = n.plan != o.plan || n.hold != o.hold; if (!new && n.on == o.on && n.from == o.from && n.coach == o.coach && (o.rang || !n.rang)) return
        // Something else may have rung meanwhile, such as the alarm set with Android itself. Only a new plan or "later" makes it ring once more.
        trip = o.copy(plan = n.plan, on = n.on, from = n.from, to = n.to, coach = n.coach, hold = n.hold, rang = if (new) n.rang else o.rang || n.rang, rungBy = if (o.rang && !new) o.rungBy else n.rungBy); show() }
    private fun may(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED
    @SuppressLint("MissingPermission") private fun listen(ms: Long) { if (!may(Manifest.permission.ACCESS_FINE_LOCATION)) return; lm.removeUpdates(this); if (LocationManager.GPS_PROVIDER in lm.allProviders) lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, ms, 0f, this, Looper.getMainLooper()) }
    override fun onLocationChanged(l: Location) {
        // A made-up position from a testing tool is only believed in a test build.
        if (Build.VERSION.SDK_INT >= 31 && l.isMock && !io.github.vikramma27.railcomet.BuildConfig.DEBUG) return
        val at = Instant.ofEpochMilli(l.time).let { if (kotlin.math.abs(it.epochSecond - Repo.now().epochSecond) > 600) Repo.now() else it }; speed = if (l.hasSpeed()) l.speed.toDouble() else null
        tracker?.add(Fix(l.latitude, l.longitude, if (l.hasAccuracy()) l.accuracy.toDouble() else 100.0, at, speed)); if (l.hasAccuracy() && l.accuracy < 120) learn(l)
        show()
    }
    override fun onProviderDisabled(p: String) {}
    override fun onProviderEnabled(p: String) {}
    @Deprecated("needed by old Android") override fun onStatusChanged(p: String?, s: Int, b: android.os.Bundle?) {}

    // ---- Phone masts
    @SuppressLint("MissingPermission") private fun heard(use: (List<Pair<String, Boolean>>) -> Unit) {
        if (!may(Manifest.permission.ACCESS_FINE_LOCATION) || !packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) return use(emptyList()); val tm = getSystemService(TelephonyManager::class.java) ?: return use(emptyList())
        try { if (Build.VERSION.SDK_INT >= 29) tm.requestCellInfoUpdate(mainExecutor, object : TelephonyManager.CellInfoCallback() { override fun onCellInfo(l: MutableList<CellInfo>) = use(l.mapNotNull { key(it) }); override fun onError(e: Int, d: Throwable?) = use(tm.allCellInfo.orEmpty().mapNotNull { key(it) }) }) else use(tm.allCellInfo.orEmpty().mapNotNull { key(it) }) } catch (e: Exception) { use(emptyList()) }
    }
    private fun learn(l: Location) = heard { c -> c.filter { it.second }.forEach { (id, _) -> Repo.scope.launch { Repo.learn(id, l.latitude, l.longitude) } } }

    private fun look() {
        val k = tracker ?: return; val now = Repo.now(); val g = k.gps
        if (Repo.settings.value.towers && (g == null || now.epochSecond - g.at.epochSecond > 90)) heard { c -> scope.launch { Masts.fix(Repo.masts(c.map { it.first }), Repo.now())?.let { k.add(it) }; show() } } else show()
    }
    private fun show() {
        val t0 = trip ?: return; val k = tracker ?: return; val now = Repo.now(); val w = k.now(now); val c = WakeRule.check(k, t0.plan, now); val near = k.route.stops.lastOrNull { it.second <= w.km + 1 }?.first; val b = battery()
        Journeys.now.value = Now(t0, w, c, speed.takeIf { w.guide == Guide.GPS }, k.eta(t0.plan.stop), near, b)
        val to = Journeys.place(t0.plan.stop); val text = (if (c.kmLeft < 1) t("Arriving at $to", "$to வந்துகொண்டிருக்கிறது") else t("${c.kmLeft.toInt()} km to $to", "$to வரை ${c.kmLeft.toInt()} கி.மீ.")) + ". " + (w.warn ?: c.why)
        Notify.post(this, Notify.TRIP_ID, Notify.base(this, Notify.TRIP).setContentTitle(Repo.tt.train(t0.train)?.name ?: t0.train).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(Notify.open(this, "alarm:${t0.id}")).setProgress(1000, (w.km / k.route.length.coerceAtLeast(1.0) * 1000).toInt(), false).build())
        if (b != null && b <= 15 && !warned) { warned = true; Notify.care(this, t("Your battery is at $b%. The alarm needs the phone on. Charge it if you can.", "பேட்டரி $b% உள்ளது. அலாரத்திற்கு மொபைல் இயங்க வேண்டும். முடிந்தால் சார்ஜ் செய்யவும்.")) }
        // Put off by the owner, it waits, unless GPS now knows for certain that the stop is near.
        val held = instant(t0.hold)?.isAfter(now) == true && w.guide != Guide.GPS
        if (c.ring && !t0.rang && !held) { trip = t0.copy(rang = true, lastKm = w.km, lastAt = now.toString(), guide = w.guide, rungBy = w.guide); val s = trip!!; Repo.scope.launch { Repo.changeTrip(s.id) { if (it.plan == s.plan) it.copy(rang = true, lastKm = s.lastKm, lastAt = s.lastAt, guide = s.guide, rungBy = s.rungBy) else it } }; RingService.start(this, t0.id) }
        // It rang by the clock or by a mast, and now GPS sees that the stop is still far away. Then it was too early, and it must ring once more.
        else if (t0.rang && t0.on && t0.rungBy != Guide.GPS && w.guide == Guide.GPS && RingService.ringing.value == null && c.kmLeft > t0.plan.km + 10 && c.minLeft > t0.plan.minutes + 10) { trip = t0.copy(rang = false, hold = null, rungBy = null); val s = trip!!; Repo.scope.launch { Repo.changeTrip(s.id) { if (it.plan == s.plan) it.copy(rang = false, hold = null, rungBy = null) else it }?.let { Journeys.arm(applicationContext, it) } } }
        // Far from the stop, look less often and save the battery.
        val far = c.nextLook >= 300 && w.guide == Guide.GPS && c.kmLeft > 80; if (far != slow) { slow = far; listen(if (far) 45_000 else 3000) }
        if (System.currentTimeMillis() - saved > 60_000) { saved = System.currentTimeMillis(); trip = trip!!.let { if (w.guide != Guide.TIMETABLE) it.copy(delay = k.delayMin, delayAt = w.at.toString()) else it }.copy(lastKm = w.km, lastAt = w.at.toString(), guide = w.guide); val s = trip!!; Repo.scope.launch { Repo.changeTrip(s.id) { it.copy(delay = s.delay, delayAt = s.delayAt, lastKm = s.lastKm, lastAt = s.lastAt, guide = s.guide) }?.let { Journeys.arm(applicationContext, it) } } }
        val eta = k.eta(t0.plan.stop); if ((trip!!.rang || !t0.plan.on) && (c.kmLeft < .3 || (eta != null && now.isAfter(eta.plusSeconds(3600))))) { trip = null; Journeys.now.value = null; Repo.scope.launch { Repo.changeTrip(t0.id) { it.copy(tracking = false) } }; stopSelf(last) }
    }
    /** How full the battery is, or null while it is charging, when there is nothing to warn about. */
    private fun battery(): Int? { val i = ContextCompat.registerReceiver(this, null, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED) ?: return null; if (i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0) return null; val of = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100); val at = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); return if (at < 0 || of <= 0) null else (at * 100 / of).coerceIn(1, 100) }
    private fun rest() { starts.cancelChildren(); loop?.cancel(); runCatching { lm.removeUpdates(this) }; if (trip != null) Journeys.now.value = null; trip = null; tracker = null; if (lock.isHeld) lock.release() }
    override fun onDestroy() { rest(); scope.cancel(); super.onDestroy() }
    companion object {
        fun start(c: Context, trip: String): Boolean = runCatching { ContextCompat.startForegroundService(c, Intent(c, TripService::class.java).putExtra("trip", trip)) }.isSuccess
        /** A message and not stopService: Android closes the whole app when a service is stopped before it could show its notification. Messages keep their order, and a start that is still waiting is never lost. */
        fun stop(c: Context) { runCatching { c.startService(Intent(c, TripService::class.java).setAction("stop")) } }
        /** Names a mast the same way everywhere, and says whether the phone is using it now. */
        fun key(c: CellInfo): Pair<String, Boolean>? {
            fun mk(r: String, mcc: String?, mnc: String?, area: Int, cell: Long): Pair<String, Boolean>? { val a = mcc?.toIntOrNull() ?: return null; val b = mnc?.toIntOrNull() ?: return null; if (area == CellInfo.UNAVAILABLE || cell == CellInfo.UNAVAILABLE_LONG || cell == CellInfo.UNAVAILABLE.toLong() || cell <= 0) return null; return Masts.key(r, a, b, area, cell) to c.isRegistered }
            return when { Build.VERSION.SDK_INT >= 28 && c is CellInfoLte -> c.cellIdentity.let { mk("LTE", it.mccString, it.mncString, it.tac, it.ci.toLong()) }; Build.VERSION.SDK_INT >= 28 && c is CellInfoGsm -> c.cellIdentity.let { mk("GSM", it.mccString, it.mncString, it.lac, it.cid.toLong()) }; Build.VERSION.SDK_INT >= 28 && c is CellInfoWcdma -> c.cellIdentity.let { mk("UMTS", it.mccString, it.mncString, it.lac, it.cid.toLong()) }
                Build.VERSION.SDK_INT >= 29 && c is CellInfoNr -> (c.cellIdentity as CellIdentityNr).let { mk("NR", it.mccString, it.mncString, it.tac, it.nci) }; else -> null }
        }
    }
}
