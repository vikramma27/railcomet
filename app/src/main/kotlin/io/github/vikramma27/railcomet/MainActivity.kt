package io.github.vikramma27.railcomet

import android.Manifest
import android.annotation.SuppressLint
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
import io.github.vikramma27.railcomet.alerts.Specials
import io.github.vikramma27.railcomet.data.Paper
import io.github.vikramma27.railcomet.data.Repo
import io.github.vikramma27.railcomet.data.Trip
import io.github.vikramma27.railcomet.gl.Stage
import io.github.vikramma27.railcomet.trip.Auto
import io.github.vikramma27.railcomet.trip.Importer
import io.github.vikramma27.railcomet.trip.Planner
import io.github.vikramma27.railcomet.trip.PostListener
import io.github.vikramma27.railcomet.trip.RingService
import io.github.vikramma27.railcomet.trip.TripService
import io.github.vikramma27.railcomet.ui.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import railcomet.core.Lang
import railcomet.core.t

class MainActivity : FragmentActivity() {
    lateinit var ui: Ui; private set
    var stage by mutableStateOf<Stage?>(null); private set
    var dir by mutableStateOf<Director?>(null); private set
    private var granted: (() -> Unit)? = null; private var picked: ((Uri) -> Unit)? = null; private var made: ((Uri) -> Unit)? = null
    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { val f = granted; granted = null; f?.invoke(); post(); ui.redraw(); lifecycleScope.launch { Repo.ready.await(); Planner.look(this@MainActivity) } }
    private val open = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) picked?.invoke(u); picked = null }
    private val save = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { u -> if (u != null) made?.invoke(u); made = null }

    /** Whether what the app was opened with has been dealt with. Android can rebuild this screen while the app is still starting, and a shared ticket must not get lost on the way. */
    private var took = false
    companion object { /** Lets a phone test rebuild the screen before the app has finished starting. */ @Volatile internal var holdForTests: CompletableDeferred<Unit>? = null }
    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putBoolean("took", took) }

    override fun onCreate(saved: Bundle?) {
        super.onCreate(null); (application as App).begin(); enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0)); if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false; ui = Ui(this)
        // Whoever does not want pictures of their tickets switches them off in the settings. Then tickets are also missing from the list of recent apps and from screen recordings.
        // Setting a flag lays out the whole window again, even when it had that value already, so it is only touched when it has to change.
        lifecycleScope.launch { var was = false; repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { val now = ui.hidden(); if (now != was) { was = now; if (now) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }; delay(250) } } }
        took = saved?.getBoolean("took") == true; lifecycleScope.launch { Repo.ready.await(); holdForTests?.await(); build(); if (!took) { took = true; handle(intent) } }
        lifecycleScope.launch { RingService.ringing.collect { r -> val on = r != null; if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(on); setTurnScreenOn(on) } else @Suppress("DEPRECATION") { val f = WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON; if (on) window.addFlags(f) else window.clearFlags(f) }; if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) } }
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.RESUMED) { while (true) { ui.now = Repo.now(); delay(15_000) } } }
        setContent { val rdy by androidx.compose.runtime.produceState(Repo.ready.isCompleted) { Repo.ready.await(); value = true }; if (rdy) { Shell(ui, stage, dir); LaunchedEffect(Unit) { launch { Planner.look(this@MainActivity) }; post(); Repo.sync(); Repo.fetchTimetable(); Repo.fetchLocal(); Repo.tidy(); io.github.vikramma27.railcomet.data.Updater.look(this@MainActivity.applicationContext, 1) } } else Stuck() }
    }
    private fun build() {
        val font = ResourcesCompat.getFont(this, if (Lang.tamil) R.font.anek_tamil else R.font.anek_latin)!!
        val s = runCatching { Stage(this, Repo.net, font, ui.still) }.getOrNull() ?: return; s.onFail = { stage = null; dir = null; ui.toast(t("This phone cannot draw the 3D map. Everything else works.", "இந்த மொபைலில் 3D வரைபடம் இயங்கவில்லை. மற்ற அனைத்தும் இயங்கும்.")) }
        s.onBuzz = { p -> if (!ui.still) runCatching { getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createWaveform(p, -1)) } }; stage = s; val d = Director(ui, s); dir = d; s.clock(d.clockMin(), true); if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) s.resume()
    }
    override fun onResume() { super.onResume(); stage?.resume(); lifecycleScope.launch { Unused.opened() }; if (::ui.isInitialized) ui.resumed(); if (Planner.unsaid && Notify.may(this)) lifecycleScope.launch { Planner.look(this@MainActivity) }; if (Specials.unsaid && Notify.may(this)) lifecycleScope.launch { Specials.look(this@MainActivity) }; if (away != null && left) lifecycleScope.launch { delay(400); if (lifecycle.currentState == Lifecycle.State.RESUMED) next() } }
    override fun onPause() { stage?.pause(); ui.paused(); if (away != null) left = true; super.onPause() }
    override fun onStop() { super.onStop(); if (Repo.ready.isCompleted && !isChangingConfigurations) io.github.vikramma27.railcomet.data.Updater.left(applicationContext) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); lifecycleScope.launch { Repo.ready.await(); handle(i) } }

    internal suspend fun handle(i: Intent) {
        // Opened from the list of recent apps, Android hands over once more what the app was first opened with. That was done then: a deleted ticket would come back, and a corrected one would lose its correction.
        if (i.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        i.getStringExtra("go")?.let { i.removeExtra("go"); ui.follow(it); return }
        if (i.action in setOf(Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE, Intent.ACTION_VIEW)) {
            // Once begun it is finished, also when this screen goes away meanwhile.
            runCatching { val g = Importer.shared(i); i.action = null; withContext(NonCancellable) { Importer.take(this@MainActivity, g)?.let(::imported) } }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; android.util.Log.e("Railcomet", "a shared item could not be kept", it); ui.fail(Repo.trouble(it)) }
        }
    }
    fun imported(r: Importer.Result) = when (r) {
        is Importer.Result.Added -> { ui.toast(if (r.merged) t("This ticket was already here. It is up to date now.", "இந்த டிக்கெட் ஏற்கனவே உள்ளது. புதுப்பிக்கப்பட்டது.") else t("Ticket added", "டிக்கெட் சேர்க்கப்பட்டது")); go(P.TICKET, r.id) }
        is Importer.Result.Many -> { ui.toast(listOfNotNull(if (r.count == 1) t("1 ticket is here now.", "1 டிக்கெட் சேர்க்கப்பட்டது.") else t("${r.count} tickets are here now.", "${r.count} டிக்கெட்டுகள் சேர்க்கப்பட்டன."), if (r.short > 0) t("${r.short} still need something filled in.", "${r.short} டிக்கெட்டில் சில விவரங்கள் இல்லை.") else null, if (r.past > 0) t("Journeys that are over were left out.", "முடிந்த பயணங்கள் சேர்க்கப்படவில்லை.") else null, if (r.left > 0) t("${r.left} more could not be taken: something is missing there, or they are here already, and the words carry a strange link.", "மேலும் ${r.left} சேர்க்கப்படவில்லை: விவரம் குறைவு அல்லது ஏற்கனவே உள்ளவை; உரையில் அறியாத இணைப்பும் உள்ளது.") else null).joinToString(" ")); go(P.TICKETS) }
        is Importer.Result.Kept -> { ui.toast(t("Kept in Documents, encrypted. No ticket was found in it.", "ஆவணங்களில் குறியாக்கத்துடன் சேமிக்கப்பட்டது. அதில் டிக்கெட் எதுவும் இல்லை.")); go(P.PAPERS) }
        is Importer.Result.Fill -> { ui.draft = r.draft; go(P.EDIT, r.draft.id) }
        is Importer.Result.Failed -> ui.toast(r.say)
    }

    fun has(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED
    /** Asks for what is missing, then goes on whatever the answer was. The screens say what a refusal costs. */
    fun need(p: List<String>, then: () -> Unit) { val miss = p.filter { !has(it) }; if (miss.isEmpty()) then() else { granted = then; ask.launch(miss.toTypedArray()) } }
    fun pick(types: Array<String>, f: (Uri) -> Unit) { picked = f; runCatching { open.launch(types) }.onFailure { ui.toast(t("No file app found on this phone.", "கோப்பு ஆப் இல்லை.")) } }
    fun create(name: String, f: (Uri) -> Unit) { made = f; runCatching { save.launch(name) }.onFailure { ui.toast(t("No file app found on this phone.", "கோப்பு ஆப் இல்லை.")) } }
    fun track(x: Trip) = need(listOfNotNull(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, if (Build.VERSION.SDK_INT >= 33) Manifest.permission.POST_NOTIFICATIONS else null)) {
        if (!has(Manifest.permission.ACCESS_FINE_LOCATION)) ui.toast(t("Without precise location the alarm uses the timetable only and rings early.", "துல்லிய இருப்பிடம் இல்லாமல் அலாரம் அட்டவணைப்படி முன்னதாக ஒலிக்கும்."))
        else { if (!LocationManagerCompat.isLocationEnabled(getSystemService(android.location.LocationManager::class.java))) { ui.toast(t("Switch on location first.", "முதலில் இருப்பிடத்தை இயக்கவும்.")); startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }; TripService.start(this, x.id) }
    }
    @SuppressLint("BatteryLife") fun fix(f: Notify.Fix) {
        val me = Uri.parse("package:$packageName"); val app = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, me); val i = when (f) {
            Notify.Fix.NOTIFICATIONS -> { if (Build.VERSION.SDK_INT >= 33 && !has(Manifest.permission.POST_NOTIFICATIONS) && (shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) || !asked)) { asked = true; need(listOf(Manifest.permission.POST_NOTIFICATIONS)) {}; return }; Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName) }
            Notify.Fix.START -> { ui.run { Repo.remember { it.copy(cut = null) } }; return if (Need.AUTOSTART.fits(this)) Need.AUTOSTART.open(this) else if (!Need.BATTERY.have(this)) Need.BATTERY.open(this) else details() }
            Notify.Fix.CHANNEL, Notify.Fix.DULL -> { val c = (if (f == Notify.Fix.DULL) Notify.dulled(this) else Notify.muted(this)) ?: Notify.URGENT; Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName).putExtra(Settings.EXTRA_CHANNEL_ID, c) }
            Notify.Fix.SILENCE -> Intent("android.settings.ZEN_MODE_SETTINGS"); Notify.Fix.STORAGE -> Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
            Notify.Fix.BATTERY -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, me); Notify.Fix.EXACT -> if (Build.VERSION.SDK_INT >= 31) Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, me) else app; Notify.Fix.FULLSCREEN -> if (Build.VERSION.SDK_INT >= 34) Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, me) else app; Notify.Fix.CLOCK -> Intent(Settings.ACTION_DATE_SETTINGS); Notify.Fix.UNUSED -> return ui.unused(); else -> return }
        runCatching { startActivity(i) }.onFailure { runCatching { startActivity(if (f == Notify.Fix.SILENCE) Intent(Settings.ACTION_SOUND_SETTINGS) else app) } }
    }
    private var asked = false
    // ---- Every permission, one after another
    private var queue = ArrayDeque<Need>(); private var every = false; private var away: Need? = null; private var left = false
    /** Asks for everything that is missing, one thing at a time. What is refused is simply left out. */
    fun allowAll() { every = true; queue = ArrayDeque(Need.all(this).filter { !it.have(this) }); next() }
    fun allow(n: Need) { every = false; queue.clear(); begin(n) }
    private fun next() { away = null; left = false; ui.now = Repo.now(); val n = queue.removeFirstOrNull(); if (n == null) { ui.asking = null; if (every) ui.walked = true } else if (n.have(this)) next() else begin(n) }
    private fun begin(n: Need) {
        // Android refuses this one unheard as long as the place itself is not allowed.
        if (n == Need.ALWAYS && !has(Manifest.permission.ACCESS_COARSE_LOCATION)) { if (every) return next(); return need(Need.PLACE.asks) { if (has(Manifest.permission.ACCESS_COARSE_LOCATION)) begin(n) else next() } }
        ui.asking = n; if (n.asks.isEmpty()) return visit(n)
        // After a second refusal Android does not show its question any more. Then only the settings page is left, and that opens only when somebody asked for this one thing.
        need(n.asks) { val shut = n.asks.none { shouldShowRequestPermissionRationale(it) }; if (!n.have(this) && (n.asks.all { has(it) } || (shut && !every))) visit(n) else next() }
    }
    /** Goes to a page of the phone's settings, says what to do there, and carries on when the person comes back. */
    private fun visit(n: Need) { away = n; left = false; n.hint?.let { android.widget.Toast.makeText(this, it, android.widget.Toast.LENGTH_LONG).show() }; n.open(this); lifecycleScope.launch { delay(3000); if (away == n && !left && lifecycle.currentState == Lifecycle.State.RESUMED) next() } }
    /** The page of an app in the phone's settings, with the line about its permissions lit up where the phone can do that. */
    fun details(pkg: String = packageName) { runCatching { startActivity(Unused.lit(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")), "permission_settings")) } }
    /** Asks for the booking messages. When Android does not even show its question, the app's own settings page is the only way left. */
    fun allowSms() = need(Auto.ASK) { if (!Auto.sms(this) && Auto.ASK.none { shouldShowRequestPermissionRationale(it) }) details() }
    /** Goes on through the railway's messages from the last time, without being asked. Says something only when there is a ticket to show. */
    private fun post() { if (Auto.reads(this)) ui.run { val n = Auto.inbox(this)?.added ?: 0; if (n > 0) ui.done(if (n == 1) t("1 ticket added from your messages", "உங்கள் செய்திகளிலிருந்து 1 டிக்கெட் சேர்க்கப்பட்டது") else t("$n tickets added from your messages", "உங்கள் செய்திகளிலிருந்து $n டிக்கெட்டுகள் சேர்க்கப்பட்டன")) } }
    /** Android keeps this switch on a page of its own. */
    fun allowPosts() { val all = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS); val one = if (Build.VERSION.SDK_INT >= 30) Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, android.content.ComponentName(this, PostListener::class.java).flattenToString()) else all; runCatching { startActivity(one) }.onFailure { runCatching { startActivity(all) }.onFailure { details() } } }
}
