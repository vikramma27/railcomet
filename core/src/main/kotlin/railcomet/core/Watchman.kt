package railcomet.core

import kotlinx.serialization.Serializable
import java.time.Instant

/** What keeps alerts from coming although the phone itself is fine. */
@Serializable enum class Fault { /** No answer at all. */ SILENT, /** It answers, but has not looked for news. */ ASLEEP, /** It looks, but cannot read Southern Railway's posts. */ POSTS, /** The free allowance of the day is used up. */ SPENT }
/** How long this phone has seen the server fail, and whether its owner was told. */
@Serializable data class Pulse(val fault: Fault? = null, val since: String? = null, val last: String? = null, val looks: Int = 0, val told: Boolean = false)

/**
 * Every phone watches the server too. GitHub's watch tells the person who looks after it; this one tells whoever relies on it.
 * A short silence is normal and never worth a word, and a phone without internet says nothing about the server.
 */
object Watchman {
    enum class Say { NOTHING, DOWN, BACK }
    private const val ROUND = 40 * 60L; private const val POSTS = 3 * 3600L; private const val LONG = 30 * 60L; private const val GAP = 8 * 60L; private const val LOOKS = 3
    /** What an answer of the server says about its own work. An older server says nothing, and then nothing is concluded. */
    fun judge(looked: String?, posts: String?, now: Instant): Fault? = if (old(looked, ROUND, now)) Fault.ASLEEP else if (old(posts, POSTS, now)) Fault.POSTS else null
    private fun old(s: String?, most: Long, now: Instant) = instant(s)?.let { now.epochSecond - it.epochSecond > most } ?: false
    /** One look. Several within a few minutes, as when somebody keeps pulling the list down, count as one. */
    fun next(p: Pulse, f: Fault?, now: Instant): Pair<Pulse, Say> {
        if (f == null) return Pulse() to if (p.told) Say.BACK else Say.NOTHING
        val since = instant(p.since) ?: now; val near = instant(p.last)?.let { now.epochSecond - it.epochSecond in 0 until GAP } ?: false; val looks = if (near) p.looks else p.looks + 1
        val tell = !p.told && looks >= LOOKS && now.epochSecond - since.epochSecond >= LONG; return Pulse(f, since.toString(), if (near) p.last else now.toString(), looks, p.told || tell) to if (tell) Say.DOWN else Say.NOTHING
    }
    fun title() = t("Alerts are held up", "அறிவிப்புகள் தடைபட்டுள்ளன")
    fun words(p: Pulse): String { val at = instant(p.since)?.let { hm(it) } ?: ""; return when (p.fault) {
        Fault.ASLEEP -> t("Railcomet's server answers, but it has not looked for news since about $at.", "Railcomet சர்வர் பதிலளிக்கிறது; ஆனால் சுமார் $at முதல் புதிய செய்திகளைத் தேடவில்லை.")
        Fault.POSTS -> t("Railcomet's server cannot read Southern Railway's posts since about $at. New special trains may be missing.", "சுமார் $at முதல் தெற்கு ரயில்வேயின் பதிவுகளை Railcomet சர்வரால் படிக்க முடியவில்லை. புதிய சிறப்பு ரயில்கள் விடுபடலாம்.")
        Fault.SPENT -> t("The free allowance of Railcomet's server is used up for today. It starts again at 5:30 in the morning.", "Railcomet சர்வரின் இன்றைய இலவச அளவு முடிந்தது. காலை 5:30 மணிக்கு மீண்டும் தொடங்கும்.")
        else -> t("Railcomet's server has not answered since about $at.", "சுமார் $at முதல் Railcomet சர்வர் பதிலளிக்கவில்லை.") } + t(" This phone goes on trying and tells you when it is back. Until then, ask 139 about your train.", " இந்த மொபைல் தொடர்ந்து முயன்று, சரியானதும் சொல்லும். அதுவரை உங்கள் ரயிலைப் பற்றி 139-ஐக் கேட்கவும்.") }
    fun back() = t("Alerts are running again", "அறிவிப்புகள் மீண்டும் வருகின்றன") to t("Whatever was announced in the meantime has come in.", "இடையில் அறிவிக்கப்பட்டவை வந்துவிட்டன.")
}
