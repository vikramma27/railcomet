package io.github.vikramma27.railcomet.data

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings.Secure
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import io.github.vikramma27.railcomet.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import railcomet.core.J
import railcomet.core.Kept
import railcomet.core.Label
import railcomet.core.Source
import railcomet.core.t
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.spec.ECGenParameterSpec

/**
 * Lets this phone in by itself, so there is nothing to pair, type or scan. The server asks a question, the phone's
 * secure hardware signs it together with the fact that the genuine app is asking, and the server answers with a pass
 * for this phone alone. No password is built into the app.
 */
object Join {
    /** Where the server is. Empty in test builds, so that no test ever reaches the real one. */
    @Volatile var home: String? = BuildConfig.SERVER.ifEmpty { null }
    /** Should the server ever move, this small file on the app's website says where to. */
    private const val SIGN = "https://vikramma27.github.io/railcomet/server.json"
    @Serializable private data class Question(val challenge: String)
    @Serializable private data class Pass(val pass: String, val kind: String = "guest")
    private val address = Regex("https://[A-Za-z0-9.-]+(?::\\d+)?")

    /** The server's address and this phone's pass, or why there is none yet. */
    suspend fun go(c: Context, known: String?): Got<Pair<String, String>> {
        var last: No? = null
        for (base in listOfNotNull(known, home).distinct()) when (val r = at(c, base)) { is Ok -> return r; is No -> { last = r; if (r.kind in setOf("off", "quota")) return r } }
        val moved = if (last?.kind != "key") sign()?.takeIf { it != home && it != known } else null
        return moved?.let { at(c, it) } ?: last ?: No("unpaired", if (Repo.memory.value.contact != null) t("Railcomet has lost the link to its server. It tries again by itself.", "Railcomet சர்வருடனான இணைப்பை இழந்தது. தானாக மீண்டும் முயலும்.") else t("Railcomet has not reached its server yet. It tries again by itself.", "Railcomet இன்னும் அதன் சர்வரை அடையவில்லை. தானாக மீண்டும் முயலும்."))
    }
    private suspend fun at(c: Context, base: String): Got<Pair<String, String>> {
        val s = Server(base, ""); val q = when (val r = s.get("/v1/hello", Question.serializer())) { is Ok -> r.kept.data.challenge; is No -> return r }; val me = phone(c)
        val chain = withContext(Dispatchers.IO) { proof(sha("$q|$me")) }
        val body = buildJsonObject { put("challenge", q); put("phone", me); put("chain", JsonArray(chain.map { JsonPrimitive(it) })) }
        return when (val r = s.post("/v1/join", body, Pass.serializer())) { is Ok -> Ok(Kept(base to r.kept.data.pass, Source("server", t("Railcomet's server", "Railcomet சர்வர்"), Label.THIRD_PARTY), r.kept.at), r.server); is No -> r }
    }
    /** A number Android gives this app on this phone and to no other app, never sent as it is. It lets a phone keep its place after a new installation. */
    @SuppressLint("HardwareIds") private fun phone(c: Context) = sha("railcomet|" + (Secure.getString(c.contentResolver, Secure.ANDROID_ID) ?: Repo.settings.value.phone)).joinToString("") { "%02x".format(it) }
    private fun sha(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray())
    /** The certificates in which the phone's hardware vouches for the app. Empty on phones that cannot; the server lets those in as guests. */
    private fun proof(question: ByteArray): List<String> = runCatching {
        val name = "railcomet-proof"; KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").run { initialize(KeyGenParameterSpec.Builder(name, KeyProperties.PURPOSE_SIGN).setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1")).setDigests(KeyProperties.DIGEST_SHA256).setAttestationChallenge(question).build()); generateKeyPair() }
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }; val l = store.getCertificateChain(name).orEmpty().map { Base64.encodeToString(it.encoded, Base64.NO_WRAP) }; store.deleteEntry(name); if (l.size < 2 || l.sumOf { it.length } > 50_000) emptyList() else l
    }.getOrDefault(emptyList())
    /** Whether the internet itself works, asked where the app's own page is: another company runs that, so it does not fail together with the server. The phone tests put their own answer here. */
    @Volatile var internet: suspend () -> Boolean = { withContext(Dispatchers.IO) { runCatching { val c = URL(SIGN).openConnection() as HttpURLConnection; try { c.connectTimeout = 8000; c.readTimeout = 8000; c.useCaches = false; c.instanceFollowRedirects = false; c.responseCode == 200 } finally { c.disconnect() } }.getOrDefault(false) } }
    private suspend fun sign(): String? = withContext(Dispatchers.IO) { runCatching {
        val c = URL(SIGN).openConnection() as HttpURLConnection
        try { c.connectTimeout = 8000; c.readTimeout = 8000; c.useCaches = false; if (home == null || c.responseCode != 200) null else c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }.let { J.parseToJsonElement(it) as? kotlinx.serialization.json.JsonObject }?.get("server")?.let { (it as? JsonPrimitive)?.content?.trimEnd('/') }?.takeIf { address.matches(it) } } finally { c.disconnect() }
    }.getOrNull() }
}
