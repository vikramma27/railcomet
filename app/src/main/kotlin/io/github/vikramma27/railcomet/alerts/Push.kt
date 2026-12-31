package io.github.vikramma27.railcomet.alerts

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import io.github.vikramma27.railcomet.data.Cloud
import io.github.vikramma27.railcomet.data.No
import io.github.vikramma27.railcomet.data.Ok
import io.github.vikramma27.railcomet.data.Repo
import io.github.vikramma27.railcomet.data.Updater
import io.github.vikramma27.railcomet.trip.Auto
import io.github.vikramma27.railcomet.trip.Journeys
import io.github.vikramma27.railcomet.trip.Planner
import io.github.vikramma27.railcomet.trip.PostListener
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import railcomet.core.*
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/** Wake-ups from the server through Firebase. The message carries no facts, only "come and look". */
object Push {
    fun start(c: Context) {
        val had = Repo.memory.value.firebase; if (had != null) init(c, had)
        Repo.scope.launch { if (Repo.reachable && Repo.online.value) register(c) }
    }
    @Synchronized private fun init(c: Context, f: FirebaseConfig): Boolean = runCatching {
        if (FirebaseApp.getApps(c).isEmpty()) FirebaseApp.initializeApp(c, FirebaseOptions.Builder().setProjectId(f.projectId).setGcmSenderId(f.senderId).setApplicationId(f.appId).setApiKey(f.apiKey).build())
        FirebaseMessaging.getInstance().isAutoInitEnabled = true; true
    }.onFailure { Log.w("Railcomet", "push could not start: ${it.javaClass.simpleName}") }.getOrDefault(false)
    @Serializable private data class Place(val registered: Boolean = false, val topic: String? = null)
    private val waiting get() = t("Google's message service did not answer. Alerts still come every 15 minutes or so.", "கூகுளின் செய்திச் சேவை பதிலளிக்கவில்லை. சுமார் 15 நிமிடத்திற்கு ஒருமுறை அறிவிப்புகள் வரும்.")
    /** Gets this phone's address for messages and gives it to the server. Null means it worked. */
    suspend fun register(c: Context): String? {
        val f = Repo.memory.value.firebase ?: when (val r = Repo.reach { it.get("/v1/config", FirebaseConfig.serializer()) }) { is Ok -> r.kept.data.also { x -> Repo.remember { it.copy(firebase = x) } }; is No -> return r.say }
        if (!init(c, f)) return t("Push messages cannot start on this phone.", "இந்த மொபைலில் புஷ் செய்திகள் தொடங்கவில்லை.")
        val token = withTimeoutOrNull(30_000) { suspendCancellableCoroutine<String?> { k -> runCatching { FirebaseMessaging.getInstance().token.addOnCompleteListener { r -> if (k.isActive) k.resume(if (r.isSuccessful) r.result else null) } }.onFailure { if (k.isActive) k.resume(null) } } } ?: return waiting
        return send(token)
    }
    suspend fun send(token: String): String? {
        val m = Repo.memory.value; val day = instant(m.registered)?.let { Instant.now().epochSecond - it.epochSecond < 86_400 } ?: false; if (m.pushToken == token && day) return null
        val r = Repo.reach { it.post("/v1/devices", buildJsonObject { put("id", Repo.settings.value.phone); put("token", token) }, Place.serializer()) }; if (r is No) return r.say
        // The owner's phones are sent messages of their own. Everybody else listens to one address together, so one message reaches any number of phones.
        val topic = (r as Ok).kept.data.topic?.takeIf { Regex("[A-Za-z0-9_-]{1,50}").matches(it) }; if (m.topic != null && m.topic != topic) listen(m.topic, false); if (topic != null && !listen(topic, true)) return waiting
        Repo.remember { it.copy(pushToken = token, registered = Instant.now().toString(), topic = topic) }; return null
    }
    private suspend fun listen(topic: String, on: Boolean): Boolean = withTimeoutOrNull(20_000) { suspendCancellableCoroutine { k -> runCatching { FirebaseMessaging.getInstance().let { if (on) it.subscribeToTopic(topic) else it.unsubscribeFromTopic(topic) }.addOnCompleteListener { r -> if (k.isActive) k.resume(r.isSuccessful) } }.onFailure { if (k.isActive) k.resume(false) } } } ?: false
    suspend fun test(): String? { val r = Repo.reach { it.post("/v1/test-push", buildJsonObject { put("id", Repo.settings.value.phone); Repo.memory.value.pushToken?.let { put("token", it) } }, JsonElement.serializer()) }; return if (r is No) r.say else null }
}

class PushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) { Repo.scope.launch { Repo.ready.await(); Push.send(token) } }
    override fun onMessageReceived(m: RemoteMessage) {
        // Firebase holds the phone awake for about 20 seconds. On a slow line the work goes on after that for as long as Android lets it.
        val job = Repo.scope.launch { Repo.ready.await(); Repo.remember { it.copy(push = Instant.now().toString()) }; if (m.data["type"] == "test") { Repo.remember { it.copy(testAt = Instant.now().toString()) }; Notify.test(this@PushService) } else {
            // Phones that listen together would all ask at the very same moment. A few seconds apart is kinder to the server.
            if (m.from?.startsWith("/topics/") == true) kotlinx.coroutines.delay(kotlin.random.Random.nextLong(3500))
            // On a phone that has just woken up the line is sometimes not there yet. The word is not lost: it is asked for again as soon as there is one.
            val r = Repo.sync("push"); if (r is No && r.kind in setOf("offline", "down", "bad_data")) { kotlinx.coroutines.delay(2500); if (Repo.sync("push") is No) Work.whenBack(this@PushService, 0) } } }; runBlocking { withTimeoutOrNull(17_000) { job.join() } }
    }
}

/** The safety net: looks every quarter of an hour or so even if no message arrived. */
class Work(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result {
        Repo.ready.await(); Repo.beat(); runCatching { io.github.vikramma27.railcomet.ui.Unused.remind(applicationContext) }; runCatching { Auto.inbox(applicationContext) }; runCatching { Specials.look(applicationContext) }; if (!Repo.online.value) { Journeys.rearm(applicationContext); runCatching { Planner.look(applicationContext) }; whenBack(applicationContext, 0); return Result.success() }
        runCatching { Repo.fetchTimetable() }; runCatching { Repo.fetchLocal() }; runCatching { Repo.fillBooks() }; if (Auto.posts(applicationContext)) PostListener.back(applicationContext); if ((Repo.sync("work") as? No)?.offline == true) whenBack(applicationContext, 2); runCatching { Repo.fetchNews() }; runCatching { Repo.checkWatched() }; if (Repo.reachable) runCatching { Push.register(applicationContext) }; Journeys.rearm(applicationContext); runCatching { Planner.look(applicationContext) }; runCatching { Cloud.daily() }; health(applicationContext); runCatching { Updater.look(applicationContext) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }; return Result.success()
    }
    companion object { fun schedule(c: Context) { WorkManager.getInstance(c).enqueueUniquePeriodicWork("look", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<Work>(15, TimeUnit.MINUTES).build()) }
        /** Tells the owner once a day at most when a source needs their help. */
        suspend fun health(c: Context) {
            val h = Instant.now().ist().hour; if (h !in 8..20) return; val today = Instant.now().ist().toLocalDate().toString(); if (!Repo.reachable) return
            val all = (Repo.checkHealth() as? Ok)?.kept?.data ?: return; refills(c, all.checks); if (Repo.memory.value.care == today) return
            val bad = all.sources.filter { it.state == "needs_attention" }; if (bad.isEmpty()) return
            Repo.remember { it.copy(care = today) }; Notify.care(c, bad.joinToString(". ") { "${it.name}: ${io.github.vikramma27.railcomet.ui.remark(it) ?: ""}" })
        }
        /** The free checks of the month are full again: said once, and only when the server counts anew. */
        private suspend fun refills(c: Context, l: List<Free>) { val was = Repo.memory.value.refills; val now = Repo.now(); val came = Refill.came(was, l, now); val next = was + Refill.waiting(l); if (next != was) Repo.remember { it.copy(refills = next) }
            if (came.isNotEmpty() && Repo.settings.value.refill) Notify.refilled(c, came, Refill.next(came, now).firstOrNull()?.first) }
        /** Looks once more as soon as there is a connection, even if Android has closed the app by then. */
        fun whenBack(c: Context, min: Long) { WorkManager.getInstance(c).enqueueUniqueWork("back", ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<Work>().setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).setInitialDelay(min, TimeUnit.MINUTES).build()) }
    }
}

class MuteReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { val no = i.getStringExtra("train") ?: return; val done = goAsync(); Repo.scope.launch { try { Repo.ready.await(); val w = Repo.watches.value.filter { it.type == WatchType.TRAIN && it.train == no }; if (w.isEmpty()) Repo.put("watch", "mute-$no", Watch.serializer(), Watch("mute-$no", WatchType.TRAIN, no, muted = true)) else w.forEach { Repo.put("watch", it.id, Watch.serializer(), it.copy(muted = true)) }; Notify.cancel(c, i.getIntExtra("notif", 0)) } finally { done.finish() } } }
}

/** After a restart or an update: put the alarms back and look for news. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action !in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED")) return
        (c.applicationContext as io.github.vikramma27.railcomet.App).begin(); val done = goAsync(); Repo.scope.launch { try { Repo.ready.await(); if (i.action == Intent.ACTION_MY_PACKAGE_REPLACED) Updater.landed(c, true); Work.schedule(c); Journeys.rearm(c, i.action == Intent.ACTION_BOOT_COMPLETED); val job = Repo.scope.launch { Specials.look(c, i.action == Intent.ACTION_BOOT_COMPLETED || i.action == Intent.ACTION_MY_PACKAGE_REPLACED); Planner.look(c); Repo.sync("boot") }; withTimeoutOrNull(8_000) { job.join() } } finally { done.finish() } }
    }
}
