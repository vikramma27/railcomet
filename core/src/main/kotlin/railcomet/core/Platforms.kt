package railcomet.core

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate

/** The station's own board has announced it, somebody expects it, or it is only the one the train mostly uses. */
enum class Sure { ANNOUNCED, EXPECTED, USUAL }

/** The platform of one train at one stop, who says so, and how sure that is. */
data class Track(val no: String, val sure: Sure, val source: Source, val at: Instant, /** Another answer that is not only the usual platform. */ val other: String? = null) {
    val label get() = no.replace("/", t(" or ", " அல்லது "))
    val word get() = when (sure) { Sure.ANNOUNCED -> t("announced", "அறிவிக்கப்பட்டது"); Sure.EXPECTED -> t("expected", "எதிர்பார்ப்பு"); Sure.USUAL -> t("usual, not announced", "வழக்கமானது, அறிவிக்கப்படவில்லை") }
    val words get() = t("Platform $label $word", "நடைமேடை $label $word")
}

/** What has been known about the platform where the owner boards: every number that was shown, and the last one announced, by whom and when. */
@Serializable data class Shown(val seen: List<String> = emptyList(), val said: String? = null, val source: Source? = null, val at: String? = null,
    /** How often the app has asked the station by itself for this journey, and when last. */ val tries: Int = 0, val tried: String? = null)

object Platforms {
    /** An announcement counts as one for so long. After that it is only what was last known. */
    const val HOLDS = 60 * 60L
    private val painted = Regex("(?i)^(?:(?:platform|pf)[\\s.#:-]*(?:no[\\s.:-]*)?)?0*([1-9]\\d?[A-Z]?)$")
    /** "2", "10A" or "3/4". Services write 0, a dash or nothing where the platform is not known, and that is never shown as a number. */
    fun clean(s: String?): String? { val l = s?.split(',', '/', '&')?.map { painted.find(it.trim())?.groupValues?.get(1)?.uppercase() ?: return null } ?: return null; return l.distinct().joinToString("/").takeIf { l.size <= 4 } }

    /** The best of everything that is known. What the station announces counts most, then what is expected for this very run, and the usual platform last. */
    fun of(x: Train, start: LocalDate, code: String, live: Kept<Live>?, board: Kept<Board>?, now: Instant, book: Source): Track? {
        val stop = x.stop(code) ?: return null; val zero = start.atStartOfDay(IST).toInstant(); val due = stop.at?.let { zero.plusSeconds(it * 60L) }
        fun sure(announced: Boolean, usual: Boolean) = if (announced) Sure.ANNOUNCED else if (usual) Sure.USUAL else Sure.EXPECTED
        val l = live?.takeIf { it.data.trainNo == x.no && it.data.state != "cancelled" && (it.data.startDate == null || it.data.startDate == start.toString()) }?.let { k -> k.data.stop(code)?.let { s -> clean(s.platform)?.let { Track(it, sure(s.platformConfirmed, false), k.source, k.time) } } }
        // A board lists today's trains. The same number tomorrow, or yesterday's late one, is another run.
        val b = board?.takeIf { it.data.station == code }?.let { k -> k.data.rows.firstOrNull { r -> r.trainNo == x.no && r.state != "cancelled" && (instant(r.schDep ?: r.schArr)?.let { t -> due == null || kotlin.math.abs(t.epochSecond - due.epochSecond) < 6 * 3600 } ?: (due == null || kotlin.math.abs(k.time.epochSecond - due.epochSecond) < 9 * 3600)) }?.let { r -> clean(r.platform)?.let { Track(it, sure(r.platformConfirmed, r.platformUsual), k.source, k.time) } } }
        val u = clean(stop.p)?.let { Track(it, Sure.USUAL, book, Instant.EPOCH) }
        // Two that are only expected: the running report of this train knows more, unless the board was asked much later.
        val best = when { b == null -> l; l == null -> b; b.sure != l.sure -> if (b.sure < l.sure) b else l; b.at.epochSecond - l.at.epochSecond > 1800 -> b; else -> l } ?: return u
        val other = listOfNotNull(b, l).firstOrNull { it !== best && it.no != best.no && it.sure != Sure.USUAL }?.no
        return best.copy(sure = if (best.sure == Sure.ANNOUNCED && now.epochSecond - best.at.epochSecond > HOLDS) Sure.EXPECTED else best.sure, other = other)
    }

    /** What to remember, and the platform it was before when the owner has to be told. Only an announcement is worth telling: what is merely expected changes too often and proves nothing. */
    fun moved(had: Shown?, now: Track): Pair<Shown, String?> {
        val was = had ?: Shown(); val seen = (was.seen - now.no + now.no).takeLast(4)
        if (now.sure != Sure.ANNOUNCED) return was.copy(seen = seen) to null
        return was.copy(seen = seen, said = now.no, source = now.source, at = now.at.toString()) to if (was.said == now.no) null else was.said ?: was.seen.lastOrNull { it != now.no }
    }
    /** Minutes before boarding at which the station is asked while nothing is announced, and those for a late change once it is. */
    private val ASK = listOf(120, 95, 75, 60, 45, 30, 20, 10); private val AGAIN = listOf(60, 30, 12); const val MOST = 10
    /**
     * When the app asks the station by itself for a platform: now or earlier means that it is due, null that it is over. Every question comes out of a free
     * allowance of a few hundred a month, so there are few of them, at the times when a platform is really announced, and what the owner has just looked up counts too.
     */
    fun next(due: Instant, now: Instant, had: Shown?, last: Instant?): Instant? {
        if ((had?.tries ?: 0) >= MOST || now.isAfter(due.plusSeconds(300))) return null
        val open = (if (had?.said != null) AGAIN else ASK).map { due.minusSeconds(it * 60L) }.filter { last == null || last.plusSeconds(240).isBefore(it) }; return open.lastOrNull { !it.isAfter(now) } ?: open.firstOrNull()
    }
    /** An announcement stays while it holds, even when the same service only guesses again a minute later. The guess is shown beside it. */
    fun held(had: Shown?, now: Track?, time: Instant): Track? {
        val at = instant(had?.at); if (now?.sure == Sure.ANNOUNCED || had?.said == null || had.source == null || at == null || time.epochSecond - at.epochSecond > HOLDS) return now
        return Track(had.said, Sure.ANNOUNCED, had.source, at, now?.takeIf { it.sure == Sure.EXPECTED && it.no != had.said }?.no)
    }
    fun event(x: Train, start: LocalDate, code: String, was: String?, now: Track, place: String, got: Instant): RailEvent =
        NoticeParser.event(Kind.PLATFORM, x.no, x.name, listOf(start.toString()), "${now.source.name}: platform ${now.no} at $code" + (was?.let { "$BEFORE$it" } ?: ""), now.source, now.at, got, from = code, time = now.no, text = if (was == null) t("The station has announced it for $place.", "$place நிலையம் அறிவித்துள்ளது.") else t("At $place, not on platform ${was.replace("/", " or ")} as before.", "$place: முன்பு நடைமேடை ${was.replace("/", " அல்லது ")}."))
    internal const val BEFORE = ", before "
}

/** Coach names as painted: "S5", never "S05" or "S-5". The engine and unreserved coaches get short plain labels. */
fun plate(c: String): String { val s = c.trim().uppercase(); return when (s) { "ENG", "LOCO", "L" -> "ENG"; "GEN", "GS", "GN", "UR", "UN" -> "GEN"; else -> numbered.find(s.replace(floor, "$1"))?.let { it.groupValues[1] + it.groupValues[2] } ?: s } }
/** A double-decker coach is painted "C11"; its tickets add the floor. */
private val floor = Regex("^(C\\d{1,2})[UL]$")
private val numbered = Regex("^([A-Z]{1,3})[\\s-]*0*([1-9]\\d?)$")

/** How the coaches stand at one station, engine first. */
data class Standing(val coaches: List<String>, /** The train turned round here before, so the published order is shown the other way. */ val turned: String? = null, /** It turns round at this very station. */ val here: Boolean = false, /** The service whose list this is, when the first one does not have the owner's coach. */ val by: String? = null) {
    /** Trains like the Vande Bharat have no engine, so their coaches are counted from the front. */
    val engine get() = coaches.firstOrNull()?.let { plate(it) } == "ENG"
    /** "Coach 5 of 22": the engine is not a coach. */
    fun count(i: Int): Pair<Int, Int>? { val n = coaches.indices.filter { plate(coaches[it]) != "ENG" }; val k = n.indexOf(i); return if (k < 0) null else k + 1 to n.size }
}
object Rakes {
    /** [bend]: how far the track turns at a stop, in degrees, or null when the map cannot tell. Services sometimes report a turn where the line runs straight on, and such a turn is not believed. */
    fun at(r: Rake, x: Train?, code: String?, mine: String? = null, bend: (String) -> Double? = { null }): Standing {
        val other = r.second?.coaches.orEmpty(); fun List<String>.has() = any { plate(it) == plate(mine!!) }
        val swap = mine != null && !r.coaches.has() && other.has(); val list = if (swap) other else r.coaches; val i = x?.index(code ?: "") ?: -1
        val turns = if (x == null || i < 0) emptyList() else r.turns.distinct().filter { c -> x.index(c) in 1 until x.stops.lastIndex && (bend(c) ?: 180.0) >= 60 }
        val past = turns.filter { x!!.index(it) < i }; val flip = past.size % 2 == 1
        return Standing(if (flip) turned(list) else list, past.lastOrNull().takeIf { flip }, turns.any { x!!.index(it) == i }, if (swap) r.second?.name else null)
    }
    /** The engine goes to the other end; the coaches stay as they are. With an engine at both ends nothing has to move. */
    fun turned(l: List<String>): List<String> { val e = l.takeWhile { plate(it) == "ENG" }; return if (e.isEmpty() || (l.size > e.size && plate(l.last()) == "ENG")) l.asReversed().toList() else e + l.drop(e.size).asReversed() }
}
