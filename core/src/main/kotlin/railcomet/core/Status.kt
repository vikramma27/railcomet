package railcomet.core

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate

// What the server sends. See docs/contracts.md, section 3.
@Serializable data class LiveStop(val code: String, val schArr: String? = null, val schDep: String? = null, val expArr: String? = null, val expDep: String? = null, val delayMin: Int? = null, val platform: String? = null, val platformConfirmed: Boolean = false, val done: Boolean = false)
@Serializable data class Live(val trainNo: String, val trainName: String? = null, val startDate: String? = null, val state: String = "unknown", val delayMin: Int? = null, val lastStation: String? = null, val lastStationTime: String? = null, val nextStation: String? = null, val lat: Double? = null, val lon: Double? = null, val reportedAt: String? = null, val stops: List<LiveStop> = emptyList()) { fun stop(c: String) = stops.firstOrNull { it.code == c } }
@Serializable data class BoardRow(val trainNo: String, val trainName: String? = null, val from: String? = null, val to: String? = null, val schArr: String? = null, val schDep: String? = null, val expArr: String? = null, val expDep: String? = null, val delayMin: Int? = null, val platform: String? = null, val platformConfirmed: Boolean = false, /** Only the timetable says so. */ val platformUsual: Boolean = false, val state: String? = null)
@Serializable data class Board(val station: String, val rows: List<BoardRow> = emptyList())
/** What another service says about the same train. [order]: same, reversed or different, or null when there is too little to compare. */
@Serializable data class Second(val name: String, val coaches: List<String> = emptyList(), val order: String? = null)
@Serializable data class Rake(val trainNo: String, val coaches: List<String> = emptyList(), val confirmed: Boolean = false, /** Stations where a service says the engine changes ends. */ val turns: List<String> = emptyList(), val second: Second? = null)
@Serializable data class PnrRider(val booking: String? = null, val current: String? = null, val coach: String? = null, val berth: String? = null, val spot: String? = null)
@Serializable data class Pnr(val trainNo: String? = null, val trainName: String? = null, val date: String? = null, val from: String? = null, val to: String? = null, @kotlinx.serialization.SerialName("class") val cls: String? = null, val chart: Boolean? = null, val passengers: List<PnrRider> = emptyList())
@Serializable data class Leg(val no: String, val name: String, val type: String? = null, val from: String, val to: String, val dep: Int? = null, val arr: Int? = null, val days: String? = null, val classes: List<String>? = null)
@Serializable data class Legs(val trains: List<Leg> = emptyList())
@Serializable data class SeatDay(val date: String, val status: String, val count: Int? = null)
@Serializable data class Seats(val days: List<SeatDay> = emptyList())
@Serializable data class FarePart(val name: String, val amount: Double)
@Serializable data class Fare(val total: Double, val parts: List<FarePart> = emptyList())
@Serializable data class Quota(val period: String? = null, val used: Int? = null, val limit: Int? = null, val resetAt: String? = null, val today: Int? = null, val todayLimit: Int? = null)
@Serializable data class Health(val id: String, val name: String, val label: Label = Label.THIRD_PARTY, val state: String = "unknown", val message: String? = null, val lastSuccess: String? = null, val lastErrorAt: String? = null, val quota: Quota? = null)
/**
 * The free questions of one kind, all services that answer it added up. [once] of them came a single time and never come back; the others start anew
 * at [resetAt], or every midnight if [daily]. While none can be asked, [opensAt] says when that changes, if it is known.
 */
@Serializable data class Free(val id: String, val used: Int = 0, val limit: Int = 0, val once: Int = 0, val resetAt: String? = null, val daily: Boolean = false, val ready: Boolean = false, val opensAt: String? = null) {
    val left get() = (limit - used).coerceAtLeast(0)
    /** The part that is left, from 0 to 1. */
    val share get() = if (limit <= 0) 0f else left.toFloat() / limit
    /** How many come back when the next refill is due. */
    val again get() = (limit - once).coerceAtLeast(0)
    /** What the refill brings, and when. Null when the server does not say. */
    fun refills(now: Instant): String? { val at = instant(resetAt); val n = java.text.NumberFormat.getIntegerInstance(java.util.Locale("en", "IN")).format(again)
        if (once >= limit) return t("Came once, does not refill", "ஒருமுறை மட்டும் கிடைத்தது; மீண்டும் நிரம்பாது"); if (at == null) return null; val wait = Refill.until(at, now); val on = day(at.ist().toLocalDate())
        return if (daily) t("Refills at midnight, $wait", "நள்ளிரவில் நிரம்பும், $wait") else if (once == 0) t("Refills on $on, $wait", "$on அன்று நிரம்பும், $wait") else t("$n refill on $on, $wait. The rest came once", "$n, $on அன்று நிரம்பும், $wait. மற்றவை ஒருமுறை மட்டும்") }
    fun opens(now: Instant): String { val at = instant(opensAt) ?: return t("Not now", "இப்போது இல்லை"); val d = at.ist().toLocalDate(); val today = now.ist().toLocalDate()
        return if (d == today) t("From ${hm(at)}", "${hm(at)} முதல்") else if (d == today.plusDays(1) && hm(at) == "00:00") t("From midnight", "நள்ளிரவு முதல்") else t("From ${day(d)}", "${day(d)} முதல்") }
}
/** When the free checks come back, and whether they just did. */
object Refill {
    fun until(at: Instant, now: Instant): String { val m = ((at.epochSecond - now.epochSecond + 59) / 60).coerceAtLeast(0); val d = java.time.temporal.ChronoUnit.DAYS.between(now.ist().toLocalDate(), at.ist().toLocalDate())
        return if (m <= 1) t("any moment now", "எந்த நேரமும்") else if (m < 60) t("in $m min", "$m நிமிடத்தில்") else if (m < 24 * 60) t("in ${m / 60} h ${m % 60} min", "${m / 60} மணி ${m % 60} நிமிடத்தில்") else if (d <= 1) t("tomorrow", "நாளை") else t("in $d days", "$d நாளில்") }
    /** The next refills, soonest first: the moment, and the kinds that come back then. */
    fun next(l: List<Free>, now: Instant): List<Pair<Instant, List<Free>>> = l.filter { it.again > 0 }.mapNotNull { f -> instant(f.resetAt)?.takeIf { it > now }?.let { it to f } }.groupBy({ it.first }, { it.second }).toList().sortedBy { it.first }
    /**
     * The kinds that are full again since the last look. [was] is the refill each one was waiting for. Its moment must have passed, and the server must
     * already count towards a later one: a refill is never announced because a date has come. Those of every midnight are not worth a word.
     */
    fun came(was: Map<String, String>, l: List<Free>, now: Instant): List<Free> = l.filter { f -> val old = instant(was[f.id]) ?: return@filter false; val new = instant(f.resetAt) ?: return@filter false; !f.daily && f.again > 0 && old <= now && new > old && f.ready }
    fun waiting(l: List<Free>): Map<String, String> = l.filter { !it.daily && it.again > 0 && it.resetAt != null }.associate { it.id to it.resetAt!! }
}
@Serializable data class Healths(val sources: List<Health> = emptyList(), val checks: List<Free> = emptyList())
@Serializable data class FirebaseConfig(val projectId: String, val senderId: String, val appId: String, val apiKey: String)
@Serializable data class EventPage(val events: List<RailEvent> = emptyList(), val cursor: String = "0", /** When the server last looked for news, and last read Southern Railway's posts. */ val looked: String? = null, val posts: String? = null)

/** Something fetched, with who said it and when. Nothing is shown without these two. */
@Serializable data class Kept<T>(val data: T, val source: Source, val at: String) { val time: Instant get() = instant(at) ?: Instant.EPOCH }

enum class Tone { OK, LATE, BAD, NEW, NONE }
enum class Phase { WAIT, ON, DONE, OFF }

/** What may honestly be said about a train right now. */
data class Status(
    val train: Train, val start: LocalDate, val phase: Phase, val tone: Tone, val word: String, val km: Double, val delay: Int?, val fresh: Fresh?, val said: Kept<Live>?,
    /** True when the place comes from a report. False when it is only where the timetable puts it. */
    val real: Boolean, val last: String?, val next: String?,
) {
    val share get() = (train.stops.lastOrNull()?.km ?: 0.0).let { if (it <= 0) 0f else (km / it).toFloat().coerceIn(0f, 1f) }
    fun time(s: Stop): Instant? = s.at?.let { start.atStartOfDay(IST).toInstant().plusSeconds(it * 60L) }
    /** Expected time at a stop, or null when only the timetable is known. */
    fun expected(code: String): Instant? { if (fresh == null || fresh == Fresh.OLD) return null; val l = said?.data?.stop(code); return instant(l?.expArr ?: l?.expDep) ?: delay?.let { d -> train.stop(code)?.arr?.let { m -> start.atStartOfDay(IST).toInstant().plusSeconds((m + d) * 60L) } } }

    companion object {
        /** The run that matters now: the one on its way, or else the next one to leave. */
        fun run(tr: Train, now: Instant): LocalDate {
            val today = now.ist().toLocalDate(); val end = tr.stops.lastOrNull()?.arr ?: 0; val m = { d: LocalDate -> (now.epochSecond - d.atStartOfDay(IST).toEpochSecond()) / 60 }
            for (back in 4L downTo 0L) { val d = today.minusDays(back); if (Timetable.runs(tr, d) && m(d) <= end + 120 && (back == 0L || m(d) >= (tr.stops.firstOrNull()?.at ?: 0) - 60)) return d }
            for (f in 1L..14L) if (Timetable.runs(tr, today.plusDays(f))) return today.plusDays(f)
            return today
        }
        fun of(tr: Train, start: LocalDate, live: Kept<Live>?, now: Instant, gone: Boolean = false): Status {
            val zero = start.atStartOfDay(IST).toInstant(); val min = (now.epochSecond - zero.epochSecond) / 60.0; val said = live?.takeIf { it.data.startDate == null || it.data.startDate == start.toString() }
            val a = tr.stops.firstOrNull()?.at ?: 0; val z = tr.stops.lastOrNull()?.arr ?: 0; val fresh = said?.let { Age.of(instant(it.data.reportedAt)?.takeIf { r -> it.data.state == "running" && r.isBefore(it.time) } ?: it.time, now) }
            val l = said?.data; val late = l?.delayMin?.takeIf { fresh != Fresh.OLD }
            if (gone || (l?.state == "cancelled" && fresh != Fresh.OLD)) return Status(tr, start, Phase.OFF, Tone.BAD, t("Cancelled", "ரத்து"), 0.0, null, fresh, said, false, null, tr.stops.firstOrNull()?.c)
            fun kmAt(m: Double): Double { val s = tr.stops.filter { it.km != null && it.at != null }; if (s.size < 2) return 0.0; val i = s.indexOfLast { (it.arr ?: 0) <= m }; if (i < 0) return s[0].km!!; if (i >= s.lastIndex) return s.last().km!!; val p = s[i]; val n = s[i + 1]; val from = maxOf(p.at!!, p.arr!!).toDouble(); return if (m <= from || n.arr!! <= from) p.km!! else p.km!! + (n.km!! - p.km) * ((m - from) / (n.arr!! - from)).coerceIn(0.0, 1.0) }
            if (l?.state == "arrived") return Status(tr, start, Phase.DONE, Tone.NONE, t("Arrived", "வந்துவிட்டது"), tr.stops.lastOrNull()?.km ?: 0.0, late, fresh, said, true, tr.stops.lastOrNull()?.c, null)
            if (l?.state == "running") {
                val base = tr.stop(l.lastStation ?: "")?.km; val next = l.nextStation?.let { tr.stop(it) }
                // Move on from the last report only while it is still fresh enough to be called current.
                val km = if (fresh == Fresh.OLD || base == null) base ?: kmAt(min - (l.delayMin ?: 0)) else maxOf(base, minOf(kmAt(min - (l.delayMin ?: 0)), next?.km ?: Double.MAX_VALUE))
                if (fresh == Fresh.OLD) return Status(tr, start, Phase.ON, Tone.NONE, t("No recent data", "சமீபத்திய தகவல் இல்லை"), km, null, fresh, said, true, l.lastStation, l.nextStation)
                val d = l.delayMin; return Status(tr, start, Phase.ON, if (d == null) Tone.NONE else if (d >= 5) Tone.LATE else Tone.OK, if (d == null) t("Running", "ஓடுகிறது") else if (d >= 5) t("$d min late", "$d நிமிடம் தாமதம்") else t("On time", "சரியான நேரம்"), km, d, fresh, said, true, l.lastStation, l.nextStation)
            }
            if (min < a) { val d = late?.takeIf { it >= 5 }; return Status(tr, start, Phase.WAIT, if (d != null) Tone.LATE else Tone.NONE, if (d != null) t("Leaves $d min late", "$d நிமிடம் தாமதமாகப் புறப்படும்") else t("Not started", "புறப்படவில்லை"), 0.0, d, fresh, said, false, null, tr.stops.firstOrNull()?.c) }
            // Silence never means on time.
            if (min > z) return Status(tr, start, Phase.DONE, Tone.NONE, t("Should have arrived", "வந்திருக்க வேண்டும்"), tr.stops.lastOrNull()?.km ?: 0.0, null, fresh, said, false, tr.stops.lastOrNull()?.c, null)
            val i = tr.stops.indexOfLast { (it.at ?: Int.MAX_VALUE) <= min }
            return Status(tr, start, Phase.ON, Tone.NONE, t("Timetable only", "அட்டவணை மட்டும்"), kmAt(min), null, fresh, said, false, tr.stops.getOrNull(i)?.c, tr.stops.getOrNull(i + 1)?.c)
        }
    }
}

/** Turns a live answer into the same kind of event a notice makes, so lateness goes through the same rules. */
object LiveEvents {
    fun of(k: Kept<Live>): RailEvent? {
        val l = k.data; val day = listOfNotNull(l.startDate); val at = instant(l.reportedAt) ?: k.time
        return when {
            l.state == "cancelled" -> NoticeParser.event(Kind.CANCELLED, l.trainNo, l.trainName, day, "${k.source.name}: cancelled", k.source, at, k.time)
            (l.state == "running" || l.state == "not_started") && l.delayMin != null -> NoticeParser.event(Kind.DELAYED, l.trainNo, l.trainName, day, "${k.source.name}: ${l.delayMin.coerceAtLeast(0)} min late" + (l.lastStation?.let { " after $it" } ?: ""), k.source, at, k.time, null, null, emptyList(), l.delayMin.coerceAtLeast(0), null)
            else -> null
        }
    }
    /** A station board gives many trains in one request. The starting day comes from the timetable. */
    fun of(k: Kept<Board>, tt: Timetable): List<RailEvent> = k.data.rows.mapNotNull { r ->
        val here = instant(r.schDep ?: r.schArr)?.ist()?.toLocalDate() ?: return@mapNotNull null; val off = tt.train(r.trainNo)?.stop(k.data.station)?.let { (it.at ?: 0) / 1440 } ?: return@mapNotNull null; val day = listOf(here.minusDays(off.toLong()).toString())
        if (r.state == "cancelled") NoticeParser.event(Kind.CANCELLED, r.trainNo, r.trainName, day, "${k.source.name}: cancelled", k.source, k.time, k.time)
        else if (r.delayMin != null) NoticeParser.event(Kind.DELAYED, r.trainNo, r.trainName, day, "${k.source.name}: ${r.delayMin.coerceAtLeast(0)} min late at ${k.data.station}", k.source, k.time, k.time, null, null, emptyList(), r.delayMin.coerceAtLeast(0), null) else null
    }
}

/** News is read on the phone and is always called unconfirmed. */
@Serializable data class NewsItem(val id: String, val title: String, val paper: String, val url: String, val at: String, /** An official notice that could not be read safely: shown in its own words, never turned into an alert. */ val official: Boolean = false)
object News {
    private val special = Regex("(?i)\\b(special|additional|extra)\\b.{0,60}\\btrains?\\b|\\btrains?\\b.{0,60}\\bspecials?\\b|சிறப்பு ரயில்")
    private val old = Regex("(?i)cancel|withdrawn|extended|extension")
    private val area = Regex("(?i)southern railway|tamil ?nadu|chennai|egmore|tambaram|madurai|coimbatore|tiruchi|trichy|tirunelveli|nagercoil|salem|erode|rameswaram|thanjavur|velankanni|villupuram|thoothukudi|kanniyakumari|kanyakumari|puducherry|sengottai|tenkasi|podanur|mettupalayam|katpadi|arakkonam|தெற்கு ரயில்வே|சென்னை|மதுரை")
    fun isSpecial(title: String) = special.containsMatchIn(title) && area.containsMatchIn(title) && !old.containsMatchIn(title)
    fun isLocal(title: String) = area.containsMatchIn(title)
    private fun words(s: String) = Fuzzy.norm(s).split(' ').filter { it.length > 3 }.map { Fuzzy.sound(it) }.toSet()
    /** Several papers carry the same story. */
    fun same(a: String, b: String): Boolean { val x = words(a); val y = words(b); if (x.isEmpty() || y.isEmpty()) return a == b; return x.intersect(y).size.toDouble() / minOf(x.size, y.size) >= .6 }
    private val train = Regex("""(?<!\d)\d{5}(?!\d)"""); private val word = Regex("""\b(cancel|divert|diversion|partial|short.?terminat|reschedul|revis|block|special|delay|suspend|regulat|augment|restor|platform|stoppage|additional (?:coach|train|stop|halt|service)|exten[ds]|chang(?:e|es|ed)\b|temporar|withdraw|resum)|ரத்து|சிறப்பு ரயில்|மாற்ற|தாமத|நிறுத்த|रद्द|विशेष""", RegexOption.IGNORE_CASE)
    private val tags = Regex("""[#@][\p{L}\p{M}\p{N}_]+|https?://\S+""")
    private val ours = Regex("(?i)\\bspecials?\\W+(?:\\w+\\W+){0,3}(?:trains?|memu|express|services?)\\b|\\b(?:trains?|express|memu)\\W+(?:\\w+\\W+)?specials?\\b"); private val other = Regex("(?i)\\bspecial\\W+(?:\\w+\\W+){0,3}(?:drives?|campaign|check\\w*|squad|awareness|counters?|arrangements?|training|menu|offer|discount)\\b")
    /** A railway post that announces special trains. The accounts are the railway's own, so the place need not be named. */
    fun announces(post: String): Boolean { val s = NoticeParser.tidy(post.replace(tags, " ")); return ours.containsMatchIn(s) && !other.containsMatchIn(s) && !NoticeParser.CHANGE.containsMatchIn(s) }
    private val tamil = Regex("""சிறப்பு[^\n]{0,40}(?:ரயில்|சேவை|MEMU|வந்தே)|(?:ரயில்|MEMU)[^\n]{0,30}சிறப்பு"""); private val altered = Regex("ரத்து|நீட்டி|தாமத|மாற்ற|கூடுதல் பெட்டி|நிறுத்தம்")
    /** The number of the special train that the first line of a Tamil post announces. */
    fun special(post: String): String? { val head = post.trim().lineSequence().firstOrNull { it.isNotBlank() } ?: return null; return if (tamil.containsMatchIn(head) && !altered.containsMatchIn(head)) NoticeParser.numbers(head).firstOrNull { it.startsWith("0") } else null }
    /** What to show about one train of a post: its first line and, when the number stands further down, that line too. */
    fun about(post: String, no: String): String { val l = post.lines().map { NoticeParser.tidy(it.replace(tags, " ")) }.filter { s -> s.any { it.isLetter() } }; val head = l.firstOrNull() ?: return headline(post); val own = l.firstOrNull { no in NoticeParser.numbers(it) }
        fun cut(s: String, n: Int) = if (s.length <= n) s else s.take(n).substringBeforeLast(' ') + "…"
        return if (own == null || own == head) cut(head, 220) else cut(head, 130) + "\n" + cut(own, 160) }
    /** The first line of a post, for a list. A newspaper's headline is one line anyway. */
    fun first(post: String): String = post.lineSequence().map { NoticeParser.tidy(it.replace(tags, " ")) }.firstOrNull { s -> s.any { it.isLetter() } }?.let { if (it.length <= 170) it else it.take(170).substringBeforeLast(' ') + "…" } ?: headline(post)
    /** The first words of a post, without tags and pictures. */
    fun headline(post: String): String { val s = NoticeParser.tidy(post.replace(tags, " ")); return if (s.length <= 120) s else s.take(120).substringBeforeLast(' ') + "…" }
    private val common = "special specials train trains service services christmas year festival festive season ensuing between operated operate clear extra rush passenger passengers during following notified railway railways southern central northern western eastern coast express superfast unreserved fare with will from this that view both directions trip each booking open opens advance reservation january february march april june july august september october november december demand announced announces pongal sankranti diwali deepavali onam dasara dussehra navaratri ayudha pooja puja holi easter ramzan summer winter vacation holiday holidays weekend sabarimala weekly".split(' ').map { Fuzzy.sound(it) }.toSet()
    private fun places(s: String) = words(NoticeParser.tidy(s.replace(tags, " ")).replace(Regex("\\d+"), " ")) - common
    /** Two offices announcing the same special train, each in its own words: at least two places, and most of those in the shorter one, are in the other one too. */
    fun samePlaces(a: String, b: String): Boolean { val x = places(a); val y = places(b); val n = minOf(x.size, y.size); return x.intersect(y).size.let { it >= 2 && it >= n * .6 } }
    /** The same words from the same office again: shown once. */
    fun twin(a: NewsItem, b: NewsItem): Boolean = a.official && b.official && a.paper == b.paper && Fuzzy.norm(a.title).take(120) == Fuzzy.norm(b.title).take(120) && kotlin.math.abs((instant(a.at)?.epochSecond ?: 0) - (instant(b.at)?.epochSecond ?: 0)) < 7200
    /** Keeps the original words of a notice that the parser would not vouch for. Posts about other things are left out. */
    fun original(e: RailEvent): NewsItem? = if (e.parsed || e.source.label == Label.THIRD_PARTY || !(train.containsMatchIn(e.original) || word.containsMatchIn(e.original))) null else NewsItem("o:" + e.id, e.original.trim().take(1500), e.source.name, e.source.url ?: "", e.publishedAt ?: e.fetchedAt, e.source.label == Label.OFFICIAL)
    fun event(n: NewsItem): RailEvent = NoticeParser.event(if (isSpecial(n.title)) Kind.SPECIAL else Kind.NOTICE, null, n.title, emptyList(), n.title, Source("news", n.paper, Label.UNCONFIRMED, n.url), instant(n.at), instant(n.at) ?: Instant.EPOCH).copy(id = n.id)
}
