package io.github.vikramma27.railcomet

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.location.LocationManagerCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.github.vikramma27.railcomet.alerts.Notify
import io.github.vikramma27.railcomet.data.Paper
import io.github.vikramma27.railcomet.data.Repo
import io.github.vikramma27.railcomet.data.Trip
import io.github.vikramma27.railcomet.gl.Stage
import io.github.vikramma27.railcomet.trip.Auto
import io.github.vikramma27.railcomet.trip.Importer
import io.github.vikramma27.railcomet.trip.PostListener
import io.github.vikramma27.railcomet.trip.RingService
import io.github.vikramma27.railcomet.trip.TripService
import io.github.vikramma27.railcomet.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import railcomet.core.Lang
import railcomet.core.t

class MainActivity : FragmentActivity() {
    lateinit var ui: Ui; private set
    var stage by mutableStateOf<Stage?>(null); private set
    var dir by mutableStateOf<Director?>(null); private set
    private var granted: (() -> Unit)? = null; private var picked: ((Uri) -> Unit)? = null; private var made: ((Uri) -> Unit)? = null
    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted?.invoke(); granted = null; ui.redraw() }
    private val open = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) picked?.invoke(u); picked = null }
    private val save = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { u -> if (u != null) made?.invoke(u); made = null }

    override fun onCreate(saved: Bundle?) {
        super.onCreate(null); enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0)); if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false; ui = Ui(this)
        // Tickets do not appear in the list of recent apps or in screen recordings.
        if (!BuildConfig.DEBUG) lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { val on = ui.open && Nav.page.p in setOf(P.TICKETS, P.TICKET, P.PAPERS, P.EDIT); if (on) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE); delay(250) } } }
        lifecycleScope.launch { Repo.ready.await(); build(); if (saved == null) handle(intent) }
        lifecycleScope.launch { RingService.ringing.collect { r -> val on = r != null; if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(on); setTurnScreenOn(on) } else @Suppress("DEPRECATION") { val f = WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON; if (on) window.addFlags(f) else window.clearFlags(f) }; if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) } }
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.RESUMED) { while (true) { ui.now = Repo.now(); delay(15_000) } } }
        setContent { val rdy by androidx.compose.runtime.produceState(Repo.ready.isCompleted) { Repo.ready.await(); value = true }; if (rdy) { Shell(ui, stage, dir); LaunchedEffect(Unit) { Repo.sync(); Repo.fetchTimetable() } } else Stuck() }
    }
    private fun build() {
        val font = ResourcesCompat.getFont(this, if (Lang.tamil) R.font.anek_tamil else R.font.anek_latin)!!
        val s = runCatching { Stage(this, Repo.net, font, ui.still) }.getOrNull() ?: return; s.onFail = { stage = null; dir = null; ui.toast(t("This phone cannot draw the 3D map. Everything else works.", "இந்த மொபைலில் 3D வரைபடம் இயங்கவில்லை. மற்ற அனைத்தும் இயங்கும்.")) }
        s.onBuzz = { p -> if (!ui.still) runCatching { getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createWaveform(p, -1)) } }; stage = s; val d = Director(ui, s); dir = d; s.clock(d.clockMin(), true); if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) s.resume()
    }
    override fun onResume() { super.onResume(); stage?.resume(); if (::ui.isInitialized) ui.resumed() }
    override fun onPause() { stage?.pause(); ui.paused(); super.onPause() }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); lifecycleScope.launch { Repo.ready.await(); handle(i) } }

    private suspend fun handle(i: Intent) {
        i.getStringExtra("go")?.let { i.removeExtra("go"); ui.follow(it); return }
        when (i.action) {
            // A pairing link only fills in the box. The owner still has to press Connect.
            Intent.ACTION_VIEW -> i.dataString?.takeIf { it.startsWith("railcomet:") }?.let { ui.pairCode = it; go(P.PAIR) }
            Intent.ACTION_SEND -> { val (text, uri) = Importer.shared(i); i.action = null; val r = when { uri != null && (i.type ?: contentResolver.getType(uri) ?: "").startsWith("image/") -> { val e = Importer.paper(this, uri); ui.toast(e ?: t("Kept in Documents, encrypted", "ஆவணங்களில் குறியாக்கத்துடன் சேமிக்கப்பட்டது")); go(P.PAPERS); return }; uri != null -> Importer.file(this, uri); text != null -> Importer.text(text, "share"); else -> return }; imported(r) }
        }
    }
    fun imported(r: Importer.Result) = when (r) {
        is Importer.Result.Added -> { ui.toast(if (r.merged) t("This ticket was already here. It is up to date now.", "இந்த டிக்கெட் ஏற்கனவே உள்ளது. புதுப்பிக்கப்பட்டது.") else t("Ticket added", "டிக்கெட் சேர்க்கப்பட்டது")); go(P.TICKET, r.id) }
        is Importer.Result.Fill -> { ui.draft = r.draft; if (r.draft.pnr != null) go(P.EDIT, r.draft.id) else go(P.EDIT) }
        is Importer.Result.Failed -> ui.toast(r.say)
    }

    fun has(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED
    /** Asks for what is missing, then goes on whatever the answer was. The screens say what a refusal costs. */
    fun need(p: List<String>, then: () -> Unit) { val miss = p.filter { !has(it) }; if (miss.isEmpty()) then() else { granted = then; ask.launch(miss.toTypedArray()) } }
    fun pick(types: Array<String>, f: (Uri) -> Unit) { picked = f; runCatching { open.launch(types) }.onFailure { ui.toast(t("No file app found on this phone.", "கோப்பு ஆப் இல்லை.")) } }
    fun create(name: String, f: (Uri) -> Unit) { made = f; runCatching { save.launch(name) }.onFailure { ui.toast(t("No file app found on this phone.", "கோப்பு ஆப் இல்லை.")) } }
    /** Google's own scanner window reads the square, so the app needs no camera permission. */
    fun scan(f: (String) -> Unit) = runCatching { com.google.mlkit.vision.codescanner.GmsBarcodeScanning.getClient(this, com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions.Builder().setBarcodeFormats(com.google.mlkit.vision.barcode.common.Barcode.FORMAT_QR_CODE).build()).startScan().addOnSuccessListener { c -> c.rawValue?.let(f) }.addOnFailureListener { ui.toast(noScan) } }.onFailure { ui.toast(noScan) }
    private val noScan get() = t("The scanner could not start. Check the internet and try again, or paste the code.", "ஸ்கேனர் தொடங்கவில்லை. இணையத்தைச் சரிபார்த்து மீண்டும் முயலவும், அல்லது குறியீட்டை ஒட்டவும்.")
    fun track(x: Trip) = need(listOfNotNull(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, if (Build.VERSION.SDK_INT >= 33) Manifest.permission.POST_NOTIFICATIONS else null)) {
        if (!has(Manifest.permission.ACCESS_FINE_LOCATION)) ui.toast(t("Without precise location the alarm uses the timetable only and rings early.", "துல்லிய இருப்பிடம் இல்லாமல் அலாரம் அட்டவணைப்படி முன்னதாக ஒலிக்கும்."))
        else { if (!LocationManagerCompat.isLocationEnabled(getSystemService(android.location.LocationManager::class.java))) { ui.toast(t("Switch on location first.", "முதலில் இருப்பிடத்தை இயக்கவும்.")); startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }; TripService.start(this, x.id) }
    }
    @SuppressLint("BatteryLife") fun fix(f: Notify.Fix) {
        val me = Uri.parse("package:$packageName"); val app = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, me); val i = when (f) {
            Notify.Fix.NOTIFICATIONS -> { if (Build.VERSION.SDK_INT >= 33 && !has(Manifest.permission.POST_NOTIFICATIONS) && (shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) || !asked)) { asked = true; need(listOf(Manifest.permission.POST_NOTIFICATIONS)) {}; return }; Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName) }
            Notify.Fix.CHANNEL -> { val m = getSystemService(NotificationManager::class.java); val c = listOf(Notify.URGENT, Notify.ALARM).firstOrNull { m.getNotificationChannel(it)?.importance == NotificationManager.IMPORTANCE_NONE } ?: Notify.URGENT; Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName).putExtra(Settings.EXTRA_CHANNEL_ID, c) }
            Notify.Fix.BATTERY -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, me); Notify.Fix.EXACT -> if (Build.VERSION.SDK_INT >= 31) Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, me) else app; Notify.Fix.FULLSCREEN -> if (Build.VERSION.SDK_INT >= 34) Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, me) else app; Notify.Fix.CLOCK -> Intent(Settings.ACTION_DATE_SETTINGS); Notify.Fix.UNUSED -> if (Build.VERSION.SDK_INT >= 30) Intent(Intent.ACTION_AUTO_REVOKE_PERMISSIONS, me) else app; else -> return }
        runCatching { startActivity(i) }.onFailure { runCatching { startActivity(app) } }
    }
    private var asked = false
    fun details(pkg: String = packageName) { runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))) } }
    /** Asks for new booking messages. When Android does not even show its question, the app's own settings page is the only way left. */
    fun allowSms() = need(listOf(Manifest.permission.RECEIVE_SMS)) { if (!Auto.sms(this) && !shouldShowRequestPermissionRationale(Manifest.permission.RECEIVE_SMS)) details() }
    /** Android keeps this switch on a page of its own. */
    fun allowPosts() { val all = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS); val one = if (Build.VERSION.SDK_INT >= 30) Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, android.content.ComponentName(this, PostListener::class.java).flattenToString()) else all; runCatching { startActivity(one) }.onFailure { runCatching { startActivity(all) }.onFailure { details() } } }
}
