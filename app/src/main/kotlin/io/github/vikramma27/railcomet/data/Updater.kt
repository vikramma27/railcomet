package io.github.vikramma27.railcomet.data

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Build
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.vikramma27.railcomet.BuildConfig
import io.github.vikramma27.railcomet.alerts.Notify
import io.github.vikramma27.railcomet.trip.RingService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import railcomet.core.Release
import railcomet.core.Releases
import railcomet.core.instant
import railcomet.core.t
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/**
 * New versions of the app itself. They come straight from its releases on GitHub and are installed over the one that is here, so everything saved stays.
 * Nothing is installed that is not whole, newer and signed with the same key, and never by itself while the app is needed.
 */
object Updater {
    enum class Step { IDLE, LOOKING, LATEST, FOUND, LOADING, READY, INSTALLING, FAILED }
    data class State(val step: Step, val of: Release? = null, val got: Long = 0, val say: String? = null)
    /** Where the releases are. Empty in test builds, so no test asks GitHub. */
    @Volatile internal var base = BuildConfig.UPDATES
    val there get() = base.isNotEmpty()
    val state = MutableStateFlow(State(Step.IDLE))
    private val lock = Mutex(); private var job: Job? = null
    private const val LOOK = 6; private const val TRIES = 2; private const val MOST = 12
    /** From Android 12 on an app may replace itself without a question, once its owner has allowed it to install apps at all. */
    fun allowed(c: Context) = c.packageManager.canRequestPackageInstalls()
    fun silent(c: Context) = Build.VERSION.SDK_INT >= 31 && allowed(c)
    /** Installing closes the app for a moment, so by itself it waits until nobody looks, no alarm rings, no train is followed and no own train is near. */
    fun busy(): Boolean = Notify.here != null || needed()
    fun needed(): Boolean = RingService.ringing.value != null || Repo.trips.value.any { it.tracking } || Repo.near(null, null)

    private fun dir(c: Context) = File(c.noBackupFilesDir, "update").apply { mkdirs() }
    private fun file(c: Context, r: Release) = File(dir(c), r.apk)
    private fun here(c: Context, r: Release) = file(c, r).length() == r.size
    /** Shows what is known without asking anybody. */
    fun recall(c: Context) { if (state.value.step != Step.IDLE) return; val r = Repo.memory.value.found?.takeIf { Releases.newer(it, BuildConfig.VERSION_CODE, Build.VERSION.SDK_INT) }; if (r != null) state.value = State(if (here(c, r)) Step.READY else Step.FOUND, r) else if (Repo.memory.value.lookedAt != null) state.value = State(Step.LATEST) }

    // ---- Looking
    private fun open(url: String, from: Long = 0): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 15_000; readTimeout = 30_000; useCaches = false; instanceFollowRedirects = true; setRequestProperty("Accept-Encoding", "identity"); if (from > 0) setRequestProperty("Range", "bytes=$from-") }
    /** Null when there is no such file: that release is from before the app could do this. */
    private suspend fun describe(url: String): Release? = withContext(Dispatchers.IO) { val c = open(url); try { when (val k = c.responseCode) { 200 -> Releases.read(c.inputStream.use { i -> val b = ByteArray(100_000); var n = 0; while (n < b.size) { val x = i.read(b, n, b.size - n); if (x < 0) break; n += x }; String(b, 0, n, Charsets.UTF_8) }) ?: throw Odd("not a description"); 404 -> null; else -> throw Odd("answer $k") } } finally { c.disconnect() } }
    suspend fun check(c: Context): State = lock.withLock { find(c) }
    private suspend fun find(c: Context): State {
        state.value = State(Step.LOOKING)
        val s = try {
            val r = describe("$base/latest/download/update.json"); val new = r != null && Releases.newer(r, BuildConfig.VERSION_CODE, Build.VERSION.SDK_INT)
            Repo.remember { m -> m.copy(lookedAt = Instant.now().toString(), found = r.takeIf { new }, tries = if (r?.code == m.found?.code) m.tries else 0) }
            if (!new) dir(c).listFiles()?.forEach { it.delete() }
            if (new) State(if (here(c, r!!)) Step.READY else Step.FOUND, r) else State(Step.LATEST, say = if (r != null && r.code > BuildConfig.VERSION_CODE) t("Newer versions need a newer Android than this phone has.", "புதிய பதிப்புகளுக்கு இந்த மொபைலில் உள்ளதை விடப் புதிய Android தேவை.") else null)
        } catch (e: IOException) { Log.i("Railcomet", "no word about new versions: ${e.javaClass.simpleName}"); State(Step.FAILED, say = offline(e)) }
        state.value = s; return s
    }
    private class Odd(s: String) : IOException(s)
    private fun offline(e: IOException) = if (e is Odd) t("GitHub answered, but not with a version of Railcomet. Try again later.", "GitHub பதிலளித்தது; ஆனால் அதில் Railcomet பதிப்பு இல்லை. பிறகு மீண்டும் முயலவும்.") else Server.lost(e).takeIf { it.kind == "clock" }?.say ?: t("GitHub could not be reached. Check the internet connection and try again.", "GitHub-ஐ அடைய முடியவில்லை. இணைய இணைப்பைச் சரிபார்த்து மீண்டும் முயலவும்.")

    // ---- Fetching
    /** Goes on where it stopped, also after the app was closed in between. Null means the installer is here and has been examined. */
    private suspend fun load(c: Context, r: Release): String? = withContext(Dispatchers.IO) {
        val to = file(c, r); val part = File(to.path + ".part"); dir(c).listFiles()?.filter { it != to && it != part }?.forEach { it.delete() }
        if (here(c, r)) return@withContext examine(c, to, r)?.also { to.delete() }
        if (Notify.room(c) < (r.size - part.length()) + r.size + 40_000_000) return@withContext t("There is not enough free space. ${2 * r.mb + 40} MB are needed for a moment.", "போதிய இடம் இல்லை. சிறிது நேரத்திற்கு ${2 * r.mb + 40} MB தேவை.")
        var bad = 0; var asked = 0
        while (part.length() < r.size) {
            state.value = State(Step.LOADING, r, part.length()); val had = part.length()
            try {
                val k = open("$base/download/v${r.version}/${r.apk}", had)
                try {
                    val code = k.responseCode; if (code != 200 && code != 206) { if (code == 416) part.delete(); throw IOException("answer $code") }
                    FileOutputStream(part, code == 206).use { o -> k.inputStream.use { i -> val b = ByteArray(65_536); var n = if (code == 206) had else 0L; var said = n; while (true) { coroutineContext.ensureActive(); val x = i.read(b); if (x < 0) break; n += x; if (n > r.size) throw IOException("too long"); o.write(b, 0, x); if (n - said > 400_000) { said = n; state.value = State(Step.LOADING, r, n) } }; o.fd.sync(); if (n < r.size) throw IOException("too short") } }
                } finally { k.disconnect() }
            } catch (e: IOException) {
                if (e.message == "too long") { part.delete(); return@withContext broken() }; if (Repo.noRoom(e)) return@withContext Repo.trouble(e)
                // What arrived counts as progress, but not for ever: a file that is shorter than it is said to be would be fetched again and again.
                if (part.length() > had) bad = 0; if (++bad >= 4 || ++asked >= MOST) return@withContext t("The download stopped. It goes on from the same place next time.", "பதிவிறக்கம் நின்றது. அடுத்த முறை அதே இடத்திலிருந்து தொடரும்."); delay(1500L * bad)
            }
        }
        // A file that is wrong twice is not fetched a third time without a tap.
        examine(c, part, r)?.let { part.delete(); Repo.remember { m -> m.copy(tries = m.tries + 1) }; return@withContext it }
        if (!part.renameTo(to)) broken() else null
    }
    private fun broken() = t("The file did not arrive whole, so it was thrown away. Try again.", "கோப்பு முழுமையாக வரவில்லை; நீக்கப்பட்டது. மீண்டும் முயலவும்.")
    /** Null when it is exactly what was published, for this app, and from the same maker. Android looks at the last point once more by itself. */
    internal fun examine(c: Context, f: File, r: Release): String? {
        val d = MessageDigest.getInstance("SHA-256"); f.inputStream().use { i -> val b = ByteArray(65_536); while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n) } }
        if (f.length() != r.size || d.digest().joinToString("") { "%02x".format(it) } != r.sha256) return broken()
        val p = c.packageManager; val new = p.getPackageArchiveInfo(f.path, SIGNED); val own = p.getPackageInfo(c.packageName, SIGNED)
        return if (new == null || new.packageName != c.packageName || code(new) != r.code.toLong() || code(new) < code(own) || makers(new).isEmpty() || makers(new) != makers(own)) t("This file is not a genuine Railcomet, so it was thrown away.", "இந்தக் கோப்பு உண்மையான Railcomet அல்ல; நீக்கப்பட்டது.") else null
    }
    @Suppress("DEPRECATION") private const val SIGNED = PackageManager.GET_SIGNATURES
    @Suppress("DEPRECATION") private fun code(i: PackageInfo) = if (Build.VERSION.SDK_INT >= 28) i.longVersionCode else i.versionCode.toLong()
    @SuppressLint("PackageManagerGetSignatures") @Suppress("DEPRECATION") private fun makers(i: PackageInfo) = i.signatures.orEmpty().map { it.toCharsString() }.toSet()

    // ---- Installing
    @Volatile private var since = Instant.EPOCH
    private fun installing() = state.value.step == Step.INSTALLING && Instant.now().epochSecond - since.epochSecond in 0..600
    /** Android has not said anything for long: its question was left unanswered. */
    fun waited() { state.value.let { if (it.step == Step.INSTALLING) state.value = State(Step.READY, it.of) } }
    private suspend fun install(c: Context, r: Release) {
        state.value = State(Step.INSTALLING, r); since = Instant.now()
        val bad = withContext(Dispatchers.IO) {
            val f = file(c, r); examine(c, f, r)?.let { f.delete(); return@withContext it }
            // A new version may find a fault in what the old one saved. A copy from just before is kept for a few days.
            runCatching { Db.keep(c, Repo.db) }.onFailure { if (it is CancellationException) throw it; Log.w("Railcomet", "no copy before the update: ${it.javaClass.simpleName}") }
            Repo.remember { it.copy(installing = r.code, tries = it.tries + 1) }
            val m = c.packageManager.packageInstaller
            try {
                m.mySessions.forEach { s -> runCatching { m.abandonSession(s.sessionId) } }
                val p = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(c.packageName); setSize(r.size); if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED); if (Build.VERSION.SDK_INT >= 33) setPackageSource(PackageInstaller.PACKAGE_SOURCE_OTHER) }
                val id = m.createSession(p)
                m.openSession(id).use { s -> s.openWrite("app", 0, r.size).use { o -> f.inputStream().use { it.copyTo(o, 65_536) }; s.fsync(o) }
                    // Android writes its answer into this one, so it has to be changeable. It names our own receiver, so nobody else can use it.
                    s.commit(PendingIntent.getBroadcast(c, id, Intent(c, UpdateReceiver::class.java).setPackage(c.packageName).putExtra("code", r.code), PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0).intentSender) }
                null
            } catch (e: IOException) { Repo.trouble(e) } catch (e: SecurityException) { t("This phone does not let Railcomet install updates.", "இந்த மொபைல் Railcomet-ஐ புதுப்பிப்புகளை நிறுவ விடவில்லை.") } catch (e: IllegalStateException) { t("Android could not start the installation. Try again.", "Android நிறுவலைத் தொடங்க முடியவில்லை. மீண்டும் முயலவும்.") }
        }
        if (bad != null) state.value = State(Step.FAILED, r, say = bad)
    }
    /** What Android says about the installation. When it worked, this version is usually gone before it could hear it. */
    internal fun answered(c: Context, i: Intent) {
        val r = Repo.memory.value.found ?: state.value.of; val k = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE); Log.i("Railcomet", "installation: $k ${i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty().take(120)}")
        when (k) {
            PackageInstaller.STATUS_SUCCESS -> return
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION") val ask = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) else i.getParcelableExtra(Intent.EXTRA_INTENT)
                if (ask != null && Notify.here != null && runCatching { c.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
                state.value = State(Step.READY, r); if (r != null) Notify.update(c, r, true)
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> state.value = State(Step.READY, r, say = t("The installation was stopped. Nothing has changed.", "நிறுவல் நிறுத்தப்பட்டது. எதுவும் மாறவில்லை."))
            else -> { if (k == PackageInstaller.STATUS_FAILURE_INVALID && r != null) file(c, r).delete()
                state.value = State(Step.FAILED, r, say = when (k) {
                    PackageInstaller.STATUS_FAILURE_STORAGE -> t("The phone's storage is too full to install it. Free some space and try again.", "நிறுவ மொபைலில் இடம் போதவில்லை. இடத்தைக் காலிசெய்து மீண்டும் முயலவும்.")
                    PackageInstaller.STATUS_FAILURE_BLOCKED -> t("The phone blocked the installation. Play Protect or a rule of the phone may be the reason. You can install it from the website instead.", "மொபைல் நிறுவலைத் தடுத்தது. Play Protect அல்லது மொபைலின் விதி காரணமாக இருக்கலாம். இணையதளத்திலிருந்து நிறுவலாம்.")
                    PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> t("This version does not fit the one on this phone. Yours stays as it is.", "இந்தப் பதிப்பு உங்கள் மொபைலில் உள்ளதுடன் பொருந்தவில்லை. உங்களுடையது அப்படியே இருக்கும்.")
                    else -> t("Android could not install it. Your version stays as it is.", "Android நிறுவ முடியவில்லை. உங்கள் பதிப்பு அப்படியே இருக்கும்.") }) }
        }
        Repo.scope.launch { Repo.ready.await(); Repo.remember { it.copy(installing = null) } }
    }

    // ---- By hand
    /** Everything after one tap: look, fetch, install. [again] puts the version that is here in place once more. */
    fun go(c: Context, again: Boolean = false) { if (job?.isActive == true) return; job = Repo.scope.launch { try { lock.withLock {
        val r = if (again) { state.value = State(Step.LOOKING); try { describe("$base/download/v${BuildConfig.VERSION_NAME}/update.json")?.takeIf { it.code == BuildConfig.VERSION_CODE } } catch (e: IOException) { state.value = State(Step.FAILED, say = offline(e)); return@launch } ?: run { state.value = State(Step.FAILED, say = t("This version is not on GitHub any more.", "இந்தப் பதிப்பு இப்போது GitHub-இல் இல்லை.")); return@launch } }
            // After a failure the description may be the reason, so it is read anew.
            else if (state.value.step == Step.FAILED) find(c).of ?: return@launch else state.value.of?.takeIf { it.code > BuildConfig.VERSION_CODE } ?: Repo.memory.value.found ?: find(c).of ?: return@launch
        // Should the phone close the app during the download, this goes on with it.
        if (!again) plan(c, false, true); state.value = State(Step.LOADING, r, File(file(c, r).path + ".part").length()); load(c, r)?.let { state.value = State(Step.FAILED, r, say = it); if (!again) WorkManager.getInstance(c).cancelUniqueWork("update"); return@launch }; if (!again) WorkManager.getInstance(c).cancelUniqueWork("update")
        if (allowed(c) && RingService.ringing.value == null) install(c, r) else state.value = State(Step.READY, r) } } catch (e: CancellationException) { state.value = State(Step.IDLE); recall(c); throw e } } }
    fun stop() { job?.cancel() }

    // ---- By itself
    private fun metered(c: Context) = c.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered
    /** One that is waiting or running is left alone, or every look would cut a slow download short. */
    private fun plan(c: Context, wifi: Boolean, anew: Boolean = false) { WorkManager.getInstance(c).enqueueUniqueWork("update", if (anew) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<UpdateWork>().setConstraints(Constraints.Builder().setRequiredNetworkType(if (wifi) NetworkType.UNMETERED else NetworkType.CONNECTED).build()).setInitialDelay(if (anew) 10 else 0, TimeUnit.MINUTES).build()) }
    /** Part of the look every quarter of an hour. GitHub is asked four times a day at most. */
    suspend fun look(c: Context, hours: Int = LOOK) {
        Repo.ready.await(); val s = Repo.settings.value; if (!there || !s.updates) return; Db.forget(c)
        if (job?.isActive == true || installing()) return
        if (Repo.online.value && Releases.due(instant(Repo.memory.value.lookedAt), Instant.now(), hours)) check(c)
        val r = Repo.memory.value.found ?: return; if (!Releases.newer(r, BuildConfig.VERSION_CODE, Build.VERSION.SDK_INT)) return
        if (!s.updateAuto) return once(c, r, false)
        if (here(c, r)) return put(c, r); if (Repo.memory.value.tries >= TRIES) return once(c, r, false); if (s.updateWifi && metered(c)) once(c, r, false); plan(c, s.updateWifi)
    }
    /** Puts a waiting installer in place at a quiet moment, or says that a tap is needed. */
    private suspend fun put(c: Context, r: Release) { if (installing()) return; if (!silent(c) || Repo.memory.value.tries >= TRIES) return once(c, r, true); if (!busy()) lock.withLock { install(c, r) } }
    internal suspend fun fetch(c: Context) { Repo.ready.await(); lock.withLock { val r = Repo.memory.value.found ?: return; if (!Releases.newer(r, BuildConfig.VERSION_CODE, Build.VERSION.SDK_INT) || here(c, r)) return@withLock; load(c, r)?.let { state.value = State(Step.FAILED, r, say = it); return }; state.value = State(Step.READY, r) }; if (Repo.settings.value.updateAuto) Repo.memory.value.found?.let { put(c, it) } }
    /** The app has just been left. If a new version waits, it goes in a minute later, unless somebody has come back by then. */
    fun left(c: Context) { if (there && state.value.step == Step.READY && Repo.settings.value.let { it.updates && it.updateAuto } && silent(c)) WorkManager.getInstance(c).enqueueUniqueWork("update-put", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<UpdateWork>().setInitialDelay(1, TimeUnit.MINUTES).build()) }
    /** Each version is announced once, and once more when only a tap is missing. */
    private suspend fun once(c: Context, r: Release, ready: Boolean) { val k = "${r.code}|$ready"; if (Repo.memory.value.saidNew == k || Notify.here != null) return; if (Notify.update(c, r, ready)) Repo.remember { it.copy(saidNew = k) } }

    /** The first start of another version, or the word from Android that this one was put in place again. */
    suspend fun landed(c: Context, replaced: Boolean) { val m = Repo.memory.value; val mine = BuildConfig.VERSION_CODE; val up = m.ran != null && m.ran < mine; val again = replaced && m.installing == mine && m.ran == mine
        if (m.ran == mine && !again) return
        Repo.remember { it.copy(ran = mine, installing = null, tries = 0, news = if (it.found?.code == mine) it.found else if (up) null else it.news, found = it.found?.takeIf { f -> f.code > mine }) }; dir(c).listFiles()?.forEach { it.delete() }
        if (up || again) { Notify.cancel(c, Notify.UPDATE); Notify.updated(c, again) } }
}

class UpdateReceiver : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { val done = goAsync(); (c.applicationContext as io.github.vikramma27.railcomet.App).begin(); Repo.scope.launch { try { Repo.ready.await(); Updater.answered(c, i) } finally { done.finish() } } } }
/** Fetches a new version while the app is closed. Android starts it when there is Wi-Fi. */
class UpdateWork(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) { override suspend fun doWork(): Result { runCatching { Updater.fetch(applicationContext) }.onFailure { if (it is CancellationException) throw it; Log.w("Railcomet", "the update has to wait", it) }; return Result.success() } }
