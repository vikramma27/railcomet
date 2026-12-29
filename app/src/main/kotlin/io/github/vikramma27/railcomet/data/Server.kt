package io.github.vikramma27.railcomet.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import railcomet.core.IST
import railcomet.core.J
import railcomet.core.Kept
import railcomet.core.Label
import railcomet.core.Loko
import railcomet.core.Pnr
import railcomet.core.Source
import railcomet.core.instant
import railcomet.core.t
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

/** An answer, or the reason there is none, in words the owner can read. */
sealed interface Got<out T>
data class Ok<T>(val kept: Kept<T>, val server: Instant? = null) : Got<T>
data class No(val kind: String, val say: String) : Got<Nothing> { val offline get() = kind == "offline" }


/** Railcomet's server. Keys for the rail services stay there; the phone only knows its address and the pass it was given. */
class Server(base: String, internal val token: String) {
    private val base = base.trimEnd('/')
    suspend fun <T> get(path: String, type: KSerializer<T>) = call("GET", path, null, type)
    suspend fun <T> post(path: String, body: JsonObject, type: KSerializer<T>) = call("POST", path, body, type)
    suspend fun delete(path: String) = call("DELETE", path, null, JsonElement.serializer())

    /** A picture of a post, which the server passes on as it is. */
    suspend fun picture(path: String): Got<ByteArray> = withContext(Dispatchers.IO) {
        try {
            val c = URL(base + path).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 12_000; c.readTimeout = 25_000; c.instanceFollowRedirects = false; c.useCaches = false; c.setRequestProperty("Authorization", "Bearer $token"); val code = c.responseCode
                if (code == 200 && c.contentType.orEmpty().startsWith("image/")) { val b = c.inputStream.use { i -> val o = java.io.ByteArrayOutputStream(); val part = ByteArray(32_768); while (o.size() <= 8_000_000) { val n = i.read(part); if (n < 0) break; o.write(part, 0, n) }; o.toByteArray() }; if (b.size <= 8_000_000) Ok(Kept(b, Source("server", "", Label.THIRD_PARTY), Instant.now().toString()), null) else No("not_found", "") }
                else No(if (code == 401) "key" else if (code == 404 || code == 400) "not_found" else "down", t("The picture could not be fetched.", "படத்தைப் பெற முடியவில்லை."))
            } finally { c.disconnect() }
        } catch (e: java.io.IOException) { lost(e) }
    }

    private suspend fun <T> call(method: String, path: String, body: JsonObject?, type: KSerializer<T>): Got<T> = withContext(Dispatchers.IO) {
        try {
            val c = URL(base + path).openConnection() as HttpURLConnection
            try {
                c.requestMethod = method; c.connectTimeout = 12_000; c.readTimeout = 25_000; c.instanceFollowRedirects = false; c.useCaches = false; c.setRequestProperty("Authorization", "Bearer $token"); c.setRequestProperty("Accept", "application/json")
                if (body != null) { c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.outputStream.use { it.write(body.toString().toByteArray()) } }
                val code = c.responseCode; val text = (if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
                if (code == 401) return@withContext No("key", t("The server did not let this phone in. Railcomet tries again by itself.", "சர்வர் இந்த மொபைலை அனுமதிக்கவில்லை. Railcomet தானாக மீண்டும் முயலும்."))
                // Cloudflare itself answers with a page of its own when the free allowance of the day is used up.
                val o = runCatching { J.parseToJsonElement(text).jsonObject }.getOrNull() ?: return@withContext if (code == 429) No("quota", t("The free allowance of Railcomet's server is used up for today. It starts again at 5:30 in the morning.", "Railcomet சர்வரின் இன்றைய இலவச அளவு முடிந்தது. காலை 5:30 மணிக்கு மீண்டும் தொடங்கும்.")) else if (code >= 400) No("down", t("The server had a problem.", "சர்வரில் சிக்கல்.")) else unread()
                val server = instant(o["serverTime"]?.jsonPrimitive?.content)
                if (o["ok"]?.jsonPrimitive?.content != "true") return@withContext No(o["error"]?.jsonPrimitive?.content ?: "down", o["message"]?.jsonPrimitive?.content ?: t("The server had a problem.", "சர்வரில் சிக்கல்."))
                val src = (o["source"] as? JsonObject)?.let { Source(it["id"]!!.jsonPrimitive.content, it["name"]!!.jsonPrimitive.content, J.decodeFromJsonElement(Label.serializer(), it["label"]!!)) } ?: Source("server", t("Railcomet's server", "Railcomet சர்வர்"), Label.THIRD_PARTY)
                Ok(Kept(J.decodeFromJsonElement(type, o["data"]!!), src, o["fetchedAt"]?.jsonPrimitive?.content ?: Instant.now().toString()), server)
            } finally { c.disconnect() }
        } catch (e: java.io.IOException) { lost(e) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { unread() }
    }
    companion object {
        private fun unread() = No("bad_data", t("The answer could not be read, so it is not shown.", "பதிலைப் படிக்க முடியவில்லை, எனவே காட்டப்படவில்லை."))
        /** A phone whose date is months off takes every safe connection for a false one. "No connection" would send its owner looking in the wrong place. */
        fun lost(e: java.io.IOException): No = if (generateSequence<Throwable>(e) { it.cause }.take(10).any { it is java.security.cert.CertificateNotYetValidException || it is java.security.cert.CertificateExpiredException }) No("clock", t("The date on this phone is wrong, so no safe connection is possible. Set date and time to automatic in the phone's settings.", "இந்த மொபைலின் தேதி தவறு; எனவே பாதுகாப்பான இணைப்பு இயலாது. மொபைல் அமைப்பில் தேதி, நேரத்தைத் தானியங்கியாக்கவும்."))
            else No("offline", t("No connection to the server.", "சர்வருடன் இணைப்பு இல்லை."))
    }
}

/** The way to Loko. It is asked by the phone itself, because it turns servers away, and only while somebody waits for the answer: both are its rules. */
object LokoLine {
    @Volatile internal var base = "https://lokox.devh.in"
    /** Null when it does not answer, does not let this phone in, or says something that cannot be trusted. Then another service is asked. */
    suspend fun pnr(no: String): Kept<Pnr>? = withContext(Dispatchers.IO) {
        try {
            val c = URL("$base/api/v1/pnr-details").openConnection() as HttpURLConnection
            try {
                c.requestMethod = "POST"; c.connectTimeout = 6_000; c.readTimeout = 12_000; c.instanceFollowRedirects = false; c.useCaches = false; c.doOutput = true
                // Every app has to say which one it is. It is the name of the app, never of its owner.
                c.setRequestProperty("Origin", "https://io.github.vikramma27.railcomet"); c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("Accept", "application/json")
                c.outputStream.use { it.write("{\"pnr\":\"$no\"}".toByteArray()) }
                if (c.responseCode != 200) null else c.inputStream.use { it.readBytes() }.takeIf { it.size < 200_000 }?.toString(Charsets.UTF_8)?.let { Loko.read(it, no) }?.let { Kept(it, Source("loko", Loko.NAME, Label.THIRD_PARTY, Loko.HOME), Repo.now().toString()) }
            } finally { c.disconnect() }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
    }
}
