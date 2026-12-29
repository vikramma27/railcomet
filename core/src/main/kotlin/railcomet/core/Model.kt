package railcomet.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Every time in the app is Indian Standard Time, whatever the phone's own time zone says. */
val IST: ZoneId = ZoneId.of("Asia/Kolkata")
val J = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false; coerceInputValues = true }

/** English or Tamil. Kept beside the words themselves so a translation cannot go missing. */
object Lang { @Volatile var tamil = false }
fun t(en: String, ta: String) = if (Lang.tamil) ta else en

@Serializable data class Station(val code: String, val name: String, val ta: String? = null, val lat: Double, val lon: Double, val state: String? = null, val src: String? = null) {
    val label get() = if (Lang.tamil && ta != null) ta else name
}
@Serializable data class Stop(val c: String, val a: Int? = null, val d: Int? = null, val km: Double? = null, /** The platform it mostly uses. */ val p: String? = null) {
    /** Minutes after midnight of the starting day. */
    val at get() = d ?: a
    val arr get() = a ?: d
    val dayOffset get() = (arr ?: 0) / 1440
}
@Serializable data class Train(
    val no: String, val name: String, val type: String = "OTH", val days: String? = null, val classes: List<String> = emptyList(),
    val validFrom: String? = null, val validTo: String? = null, val src: String? = null, val stops: List<Stop> = emptyList(),
) {
    fun stop(code: String) = stops.firstOrNull { it.c == code }
    fun index(code: String) = stops.indexOfFirst { it.c == code }
}
/** The owner's private timetable as their server hands it over. No version means there is none; no trains means the phone already has this version. */
@Serializable data class Printed(val version: String? = null, val trains: List<Train>? = null)

@Serializable enum class Kind {
    @SerialName("cancelled") CANCELLED, @SerialName("partly_cancelled") PARTLY, @SerialName("delayed") DELAYED,
    @SerialName("rescheduled") RESCHEDULED, @SerialName("diverted") DIVERTED, @SerialName("special") SPECIAL,
    @SerialName("regulated") REGULATED, @SerialName("platform") PLATFORM, @SerialName("block") BLOCK,
    @SerialName("restored") RESTORED, @SerialName("notice") NOTICE;
    /** Cancellations and the like come through quiet hours. Lateness waits. */
    val urgent get() = this == CANCELLED || this == PARTLY || this == DIVERTED || this == RESCHEDULED || this == RESTORED
}
@Serializable enum class Label { @SerialName("official") OFFICIAL, @SerialName("third_party") THIRD_PARTY, @SerialName("unconfirmed") UNCONFIRMED }
@Serializable data class Source(val id: String, val name: String, val label: Label, val url: String? = null)

@Serializable data class RailEvent(
    val id: String, val kind: Kind, val trainNo: String? = null, val trainName: String? = null, val dates: List<String> = emptyList(),
    val from: String? = null, val to: String? = null, val skips: List<String> = emptyList(), val delayMin: Int? = null, val newTime: String? = null,
    val text: String = "", val original: String = "", val source: Source, val publishedAt: String? = null, val fetchedAt: String,
    val replaces: String? = null, val parsed: Boolean = true, val otherSources: List<Source> = emptyList(),
    /** When booking for a special train opens: a time, only a day, or [Special.NOW]. Null when the notice does not say it clearly. */ val opens: String? = null,
    /** The pictures of the post it comes from. The server gives their names, [NoticeParser.read] turns them into the places where the server hands them out. */ val pics: List<String> = emptyList(),
    /** Of a special train: when it arrives, how many days after its start, and stations on its way in order, first to last, though not always all of them. */ val arr: String? = null, val plus: Int? = null, val stops: List<String> = emptyList(),
    /** Something of this was read from a picture. */ val shown: Boolean = false,
) {
    val at: Instant get() = instant(publishedAt) ?: instant(fetchedAt) ?: Instant.EPOCH
    val days: List<LocalDate> get() = dates.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
    /** A post names this train, and the app does not claim to know what is said about it. The words are the post's own. */
    val named: Boolean get() = kind == Kind.NOTICE && trainNo != null && parsed
}

fun instant(s: String?): Instant? = s?.let { v -> runCatching { OffsetDateTime.parse(v).toInstant() }.getOrNull() ?: runCatching { Instant.parse(v) }.getOrNull() ?: runCatching { LocalDate.parse(v).atStartOfDay(IST).toInstant() }.getOrNull() }
fun Instant.ist(): ZonedDateTime = atZone(IST)
fun hm(min: Int) = "%02d:%02d".format(Math.floorMod(min, 1440) / 60, Math.floorMod(min, 1440) % 60)
fun hm(at: Instant) = at.ist().let { "%02d:%02d".format(it.hour, it.minute) }

private val MON_EN = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
private val MON_TA = listOf("ஜன", "பிப்", "மார்", "ஏப்", "மே", "ஜூன்", "ஜூலை", "ஆக", "செப்", "அக்", "நவ", "டிச")
/** A new leaving time as people say it. After midnight it belongs to another day than the train's own date, and that must be said. Platform numbers and plain clock times stay as they are. */
fun newTime(v: String?, dates: List<String>): String? { val at = instant(v) ?: return v; val d = at.ist().toLocalDate(); return if (d.toString() == dates.firstOrNull()) hm(at) else t("${hm(at)} on ${day(d)}", "${day(d)} ${hm(at)}") }
fun day(d: LocalDate, year: Boolean = false) = "${d.dayOfMonth} ${(if (Lang.tamil) MON_TA else MON_EN)[d.monthValue - 1]}" + if (year) " ${d.year}" else ""

/** "31 Jan to 18 Mar 2027", "5, 6 and 9 Jan 2027": short, and never hides a gap in the dates. */
fun span(days: List<LocalDate>): String {
    val d = days.distinct().sorted(); if (d.isEmpty()) return t("date not given", "தேதி தரப்படவில்லை")
    if (d.size == 1) return day(d[0], true)
    val run = d.zipWithNext().all { (a, b) -> a.plusDays(1) == b }
    if (run) return t("${day(d.first(), d.first().year != d.last().year)} to ${day(d.last(), true)}", "${day(d.first(), d.first().year != d.last().year)} முதல் ${day(d.last(), true)} வரை")
    if (d.size <= 4) return d.dropLast(1).joinToString(", ") { day(it) } + t(" and ", " மற்றும் ") + day(d.last(), true)
    return t("${d.size} dates, ${day(d.first(), d.first().year != d.last().year)} to ${day(d.last(), true)}", "${d.size} தேதிகள், ${day(d.first())} முதல் ${day(d.last(), true)} வரை")
}
