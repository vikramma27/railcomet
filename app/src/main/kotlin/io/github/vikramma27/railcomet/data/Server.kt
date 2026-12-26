package io.github.vikramma27.railcomet.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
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

@Serializable data class FirebaseConfig(val projectId: String, val senderId: String, val appId: String, val apiKey: String)
@Serializable data class EventPage(val events: List<railcomet.core.RailEvent> = emptyList(), val cursor: String = "0")

/** The owner's own server. Keys for the rail services stay there; the phone only knows its address and one password. */
class Server(base: String, private val token: String) {
    private val base = base.trimEnd('/')
    suspend fun <T> get(path: String, type: KSerializer<T>) = call("GET", path, null, type)
    suspend fun <T> post(path: String, body: JsonObject, type: KSerializer<T>) = call("POST", path, body, type)
    suspend fun delete(path: String) = call("DELETE", path, null, JsonElement.serializer())

    private suspend fun <T> call(method: String, path: String, body: JsonObject?, type: KSerializer<T>): Got<T> = withContext(Dispatchers.IO) {
        try {
            val c = URL(base + path).openConnection() as HttpURLConnection
            try {
                c.requestMethod = method; c.connectTimeout = 12_000; c.readTimeout = 25_000; c.instanceFollowRedirects = false; c.useCaches = false; c.setRequestProperty("Authorization", "Bearer $token"); c.setRequestProperty("Accept", "application/json")
                if (body != null) { c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.outputStream.use { it.write(body.toString().toByteArray()) } }
                val code = c.responseCode; val text = (if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
                if (code == 401) return@withContext No("key", t("Your server did not accept this phone's password. Pair it again.", "உங்கள் சர்வர் இந்த மொபைலின் கடவுச்சொல்லை ஏற்கவில்லை. மீண்டும் இணைக்கவும்."))
                val o = J.parseToJsonElement(text).jsonObject; val server = instant(o["serverTime"]?.jsonPrimitive?.content)
                if (o["ok"]?.jsonPrimitive?.content != "true") return@withContext No(o["error"]?.jsonPrimitive?.content ?: "down", o["message"]?.jsonPrimitive?.content ?: t("The server had a problem.", "சர்வரில் சிக்கல்."))
                val src = (o["source"] as? JsonObject)?.let { Source(it["id"]!!.jsonPrimitive.content, it["name"]!!.jsonPrimitive.content, J.decodeFromJsonElement(Label.serializer(), it["label"]!!)) } ?: Source("server", t("Your server", "உங்கள் சர்வர்"), Label.THIRD_PARTY)
                Ok(Kept(J.decodeFromJsonElement(type, o["data"]!!), src, o["fetchedAt"]?.jsonPrimitive?.content ?: Instant.now().toString()), server)
            } finally { c.disconnect() }
        } catch (e: java.io.IOException) { No("offline", t("No connection to your server.", "உங்கள் சர்வருடன் இணைப்பு இல்லை.")) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { No("bad_data", t("The answer could not be read, so it is not shown.", "பதிலைப் படிக்க முடியவில்லை, எனவே காட்டப்படவில்லை.")) }
    }
    companion object {
        /** Reads a pairing code: railcomet:<https address>#<password>. Only https is accepted. */
        fun pairing(text: String): Pair<String, String>? = Regex("^\\s*(?:railcomet:)?(https://[A-Za-z0-9.-]+(?::\\d+)?/?)#([A-Za-z0-9_-]{16,200})\\s*$").find(text)?.let { it.groupValues[1].trimEnd('/') to it.groupValues[2] }
    }
}
