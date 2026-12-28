package io.github.vikramma27.railcomet.data

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import railcomet.core.t
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * The owner's own copy of everything, in their own Google Drive, for a new phone or a new start on this one. It lies in a hidden folder that
 * only Railcomet can open, encrypted before it leaves the phone. Railcomet's server never sees it.
 *
 * The key is a random one that lies in the same hidden folder, so signing in to Google is enough on a new phone. Whoever wants that not even
 * Google could open it sets a password of their own. Then no key is stored in Drive, and without the password the copy is lost.
 */
object Cloud {
    @Serializable data class State(
        val email: String? = null, /** When the last copy was made. */ val at: Long = 0, /** An older copy lies in Drive, and nobody has said yet what to do with it. Until then nothing is saved over it. */ val found: Boolean = false,
        /** What locks the copy: a random key or the owner's own password. Kept in the encrypted storage of the app. */ val key: String? = null, val own: Boolean = false, /** Whether documents and ID copies go along. */ val papers: Boolean = true)
    val state = MutableStateFlow(State()); val busy = MutableStateFlow(false); val problem = MutableStateFlow<String?>(null)
    /** False once Google has said that it does not know this version of the app. */
    val ready = MutableStateFlow(true)
    /** The copy in Drive is locked with a password that this phone does not know. */
    val asks = MutableStateFlow(false)
    private val one = Mutex()

    suspend fun start() { state.value = Repo.saved("drive", State.serializer()) ?: State() }
    private suspend fun set(f: (State) -> State) { state.value = f(state.value); Repo.put("set", "drive", State.serializer(), state.value) }

    /** Shows Google's own page. When it is done the address is known, and whether an older copy waits. */
    suspend fun signIn(a: Activity) = work(t("Signing in did not finish. Try again.", "உள்நுழைவு முடியவில்லை. மீண்டும் முயலவும்.")) { val k = pass(a as ComponentActivity); val who = json(web("GET", "$API/about?fields=user(emailAddress)", k, null, null))["user"]!!.jsonObject["emailAddress"]!!.jsonPrimitive.content; val old = find(k, NAME) != null; ready.value = true; set { it.copy(email = who, found = old) } }
    /** The copy stays where it is. [delete] removes it. */
    suspend fun signOut() = work("") { asks.value = false; set { State(papers = it.papers) } }
    suspend fun papers(on: Boolean) = set { it.copy(papers = on, at = 0) }
    /** Locks the next copies with a password of the owner's, or again with a random key. */
    suspend fun lock(pw: String?) = work(sorry) { set { it.copy(key = pw, own = pw != null, at = 0) }; save(pass(null)) }

    suspend fun backUp() = work(sorry) { save(pass(null)) }
    private suspend fun save(k: String) {
        val s = state.value; val key = s.key ?: find(k, KEY)?.takeIf { !s.own }?.let { web("GET", "$API/files/$it?alt=media", k, null, null).toString(Charsets.UTF_8).trim() } ?: android.util.Base64.encodeToString(Vault.random(32), android.util.Base64.NO_WRAP); if (s.key == null) set { it.copy(key = key) }
        // The key goes first. A copy without its key would be worth nothing, a key without a copy does no harm.
        if (!s.own) put(k, KEY, key.toByteArray()); put(k, NAME, Repo.backup(key.toCharArray(), s.papers)); if (s.own) find(k, KEY)?.let { web("DELETE", "$API/files/$it", k, null, null) }
        set { it.copy(at = System.currentTimeMillis(), found = false) }; asks.value = false
    }
    /** The number of things brought back. Null when that did not work, or when [asks] says that a password is needed first. */
    suspend fun restore(pw: String? = null): Int? = work(t("The copy could not be loaded. Nothing on this phone was changed.", "நகலை ஏற்ற முடியவில்லை. இந்த மொபைலில் எதுவும் மாறவில்லை.")) {
        val k = pass(null); val id = find(k, NAME) ?: throw Say(t("There is no copy in this Google account yet.", "இந்த Google கணக்கில் இன்னும் நகல் இல்லை.")); val kept = find(k, KEY)?.let { web("GET", "$API/files/$it?alt=media", k, null, null).toString(Charsets.UTF_8).trim() }
        // When a change of the lock was cut short, the stored key and the copy may not belong together, so whatever is known is tried.
        val keys = listOfNotNull(kept, pw).distinct(); if (keys.isEmpty()) { asks.value = true; return@work null }
        val copy = web("GET", "$API/files/$id?alt=media", k, null, null); var key = keys[0]; val n = keys.firstNotNullOfOrNull { x -> Repo.restore(copy, x.toCharArray())?.also { key = x } } ?: throw Say(if (pw != null) t("That is not the password of this copy. Nothing was changed.", "இது இந்த நகலின் கடவுச்சொல் அல்ல. எதுவும் மாறவில்லை.") else t("The copy is damaged. Nothing on this phone was changed.", "நகல் சேதமடைந்துள்ளது. இந்த மொபைலில் எதுவும் மாறவில்லை."))
        asks.value = false; set { it.copy(found = false, key = key, own = key != kept) }; n }
    /** The copy in Drive is not wanted. What is on this phone takes its place. */
    suspend fun replace() = work(sorry) { set { it.copy(found = false, key = null, own = false) }; asks.value = false; save(pass(null)) }
    suspend fun delete() = work(t("The copy could not be deleted. Try again when you are online.", "நகலை நீக்க முடியவில்லை. இணையத்தில் இருக்கும்போது முயலவும்.")) { val k = pass(null); for (n in listOf(NAME, KEY)) find(k, n)?.let { web("DELETE", "$API/files/$it", k, null, null) }; asks.value = false; set { State(papers = it.papers) } }

    /** Called by the look every quarter of an hour. A new ticket or alarm is saved within the hour, everything else once a day. Nothing is asked and nothing is said. */
    suspend fun daily(now: Long = System.currentTimeMillis()) {
        val s = state.value; if (s.email == null || s.found || busy.value || !Repo.online.value) return; val ago = now - s.at; val due = ago !in 0 until 20 * HOUR || (ago > HOUR && Repo.changed() > s.at); if (!due) return
        backUp(); problem.value = null
    }

    private val sorry get() = t("The copy was not saved. Everything on this phone is safe.", "நகல் சேமிக்கப்படவில்லை. இந்த மொபைலில் உள்ளவை பாதுகாப்பாக உள்ளன.")
    private suspend fun <T> work(sorry: String, f: suspend () -> T): T? = one.withLock { busy.value = true; problem.value = null
        try { withContext(Dispatchers.IO) { f() } } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w("Railcomet", "drive: ${e.javaClass.simpleName} ${(e as? ApiException)?.statusCode ?: (e as? Refused)?.code ?: ""}"); problem.value = words(e, sorry); null } finally { busy.value = false } }
    private fun words(e: Exception, sorry: String): String = when {
        e is Say -> e.message!!
        e is ApiException && e.statusCode == CommonStatusCodes.DEVELOPER_ERROR -> { ready.value = false; t("Google does not know this version of Railcomet yet. Save a backup file below instead.", "Google இந்த Railcomet பதிப்பை இன்னும் அறியவில்லை. கீழே காப்புக் கோப்பைச் சேமிக்கவும்.") }
        e is ApiException && e.statusCode == CommonStatusCodes.CANCELED -> t("You closed Google's page, so nothing changed.", "Google பக்கத்தை மூடிவிட்டீர்கள்; எதுவும் மாறவில்லை.")
        e is ApiException && e.statusCode == CommonStatusCodes.NETWORK_ERROR || e is java.net.UnknownHostException || e is java.net.SocketTimeoutException || e is java.net.ConnectException -> t("There is no connection. Try again when you are online.", "இணைப்பு இல்லை. இணையத்தில் இருக்கும்போது முயலவும்.")
        e is Again -> t("Google wants you to sign in again.", "Google மீண்டும் உள்நுழையக் கேட்கிறது.")
        e is Refused && e.code == 403 -> t("Google refused. Your Drive may be full.", "Google மறுத்தது. உங்கள் Drive நிரம்பியிருக்கலாம்.")
        Repo.noRoom(e) -> Repo.trouble(e)
        else -> sorry }
    private class Say(s: String) : Exception(s)
    internal class Again : Exception()
    internal class Refused(val code: Int) : IOException("Google answered $code")

    /** A pass of about an hour, for the hidden folder and nothing else. Without a screen it only comes when the owner has said yes before. */
    @Volatile internal var pass: suspend (ComponentActivity?) -> String = { a ->
        val r = Identity.getAuthorizationClient(a ?: Repo.app).authorize(AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE))).build()).get()
        if (!r.hasResolution()) r.accessToken ?: throw Again() else ask(a ?: throw Again(), r).accessToken ?: throw Again() }
    private suspend fun ask(a: ComponentActivity, r: AuthorizationResult): AuthorizationResult = withContext(Dispatchers.Main) { suspendCancellableCoroutine { go ->
        var l: ActivityResultLauncher<IntentSenderRequest>? = null
        l = a.activityResultRegistry.register("railcomet-google", ActivityResultContracts.StartIntentSenderForResult()) { back -> l?.unregister(); runCatching { Identity.getAuthorizationClient(a).getAuthorizationResultFromIntent(back.data) }.fold({ if (go.isActive) go.resume(it) }, { if (go.isActive) go.resumeWithException(it) }) }
        go.invokeOnCancellation { a.runOnUiThread { l.unregister() } }; l.launch(IntentSenderRequest.Builder(r.pendingIntent!!.intentSender).build()) } }
    private suspend fun <T> Task<T>.get(): T = suspendCancellableCoroutine { go -> addOnSuccessListener { if (go.isActive) go.resume(it) }; addOnFailureListener { if (go.isActive) go.resumeWithException(it) }; addOnCanceledListener { go.cancel() } }

    private fun json(b: ByteArray) = Json.parseToJsonElement(b.toString(Charsets.UTF_8)).jsonObject
    private suspend fun find(k: String, name: String): String? = json(web("GET", "$API/files?spaces=appDataFolder&fields=files(id)&orderBy=modifiedTime%20desc&pageSize=1&q=name%3D'$name'", k, null, null))["files"]!!.jsonArray.firstOrNull()?.jsonObject?.get("id")?.jsonPrimitive?.content
    private suspend fun put(k: String, name: String, body: ByteArray) {
        val old = find(k, name); val edge = "railcomet-" + System.nanoTime(); val meta = if (old == null) "{\"name\":\"$name\",\"parents\":[\"appDataFolder\"]}" else "{\"name\":\"$name\"}"
        web(if (old == null) "POST" else "PATCH", "https://www.googleapis.com/upload/drive/v3/files${old?.let { "/$it" } ?: ""}?uploadType=multipart&fields=id", k, "--$edge\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n--$edge\r\nContent-Type: application/octet-stream\r\n\r\n".toByteArray() + body + "\r\n--$edge--".toByteArray(), "multipart/related; boundary=$edge")
    }
    /** One question to Google. The phone tests put a pretend Drive in its place. */
    @Volatile internal var web: suspend (method: String, url: String, pass: String, body: ByteArray?, type: String?) -> ByteArray = { method, url, k, body, type ->
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000; c.readTimeout = 60_000
            // This class has no PATCH of its own; Google reads the real method from this header.
            if (method == "PATCH") { c.requestMethod = "POST"; c.setRequestProperty("X-HTTP-Method-Override", "PATCH") } else c.requestMethod = method
            c.setRequestProperty("Authorization", "Bearer $k"); if (body != null) { c.doOutput = true; c.setRequestProperty("Content-Type", type); c.setFixedLengthStreamingMode(body.size); c.outputStream.use { it.write(body) } }
            if (c.responseCode !in 200..299) throw if (c.responseCode == 401) Again() else Refused(c.responseCode); c.inputStream?.use { it.readBytes() } ?: ByteArray(0)
        } finally { c.disconnect() } }
    private const val API = "https://www.googleapis.com/drive/v3"; private const val SCOPE = "https://www.googleapis.com/auth/drive.appdata"; private const val NAME = "railcomet-backup"; private const val KEY = "railcomet-key"; private const val HOUR = 3_600_000L
}
