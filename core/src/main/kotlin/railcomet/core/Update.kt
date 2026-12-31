package railcomet.core

import kotlinx.serialization.Serializable

/** One published version, as the small file beside its installer describes it. */
@Serializable data class Release(val code: Int, val version: String, val apk: String, val size: Long, val sha256: String, val minSdk: Int = 26, val at: String? = null, val notes: String = "", val ta: String = "") {
    /** What is new, in the language of the app. English stands in where nobody has translated it. */
    val words get() = Releases.plain(if (Lang.tamil && ta.isNotBlank()) ta else notes)
    val mb get() = ((size + 1_048_575) / 1_048_576).toInt()
}

object Releases {
    private val VERSION = Regex("\\d{1,6}(\\.\\d{1,6}){1,3}"); private val HASH = Regex("[0-9a-f]{64}")
    /** Null for anything that is not a proper description. The name must be the usual one, so the file can never send the app somewhere else. */
    fun read(text: String): Release? = runCatching { J.decodeFromString(Release.serializer(), text) }.getOrNull()?.takeIf { r -> r.code > 0 && VERSION.matches(r.version) && r.apk == "railcomet-${r.version}.apk" && HASH.matches(r.sha256) && r.size in 1_000..300_000_000L }
    fun newer(r: Release, mine: Int, sdk: Int) = r.code > mine && sdk >= r.minSdk
    /** The notes are written for GitHub's page. The app shows them without its signs. */
    fun plain(s: String): String = s.replace("\r", "").replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1").replace(Regex("(?m)^#+[ \\t]*"), "").replace(Regex("(?m)^[ \\t]*[-*][ \\t]+"), "• ").replace("**", "").replace("`", "").replace(Regex("\n{3,}"), "\n\n").trim()
    /** Whether the last look is long enough ago. A clock that was set back counts as long ago. */
    fun due(last: java.time.Instant?, now: java.time.Instant, hours: Int): Boolean = last == null || (now.epochSecond - last.epochSecond).let { it < 0 || it >= hours * 3600L }
}
