package railcomet.core

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate

@Serializable data class Rider(val name: String? = null, val age: String? = null, val booking: String? = null, val current: String? = null, val coach: String? = null, val berth: String? = null)
@Serializable data class Ticket(
    val id: String, val pnr: String? = null, val train: String? = null, val trainName: String? = null, val date: String? = null, val from: String? = null, val to: String? = null, val cls: String? = null,
    val dep: String? = null, val arr: String? = null, val riders: List<Rider> = emptyList(), val fare: String? = null, val cancelled: Boolean = false, val importedAt: String, val from_: String = "text", val checkedAt: String? = null, val checkedBy: String? = null, val chart: Boolean? = null, val pdf: String? = null, val note: String? = null,
) {
    val seat get() = riders.firstOrNull { it.coach != null }
    val complete get() = train != null && date != null && from != null && to != null
    val day get() = date?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
}

/** Reads booking messages, e-mail text and the text of a ticket PDF. What it cannot find stays empty for the owner to fill in. */
class TicketReader(private val stations: StationIndex) {
    fun read(raw: String, via: String, now: Instant): Ticket? {
        // "(ERS)" after "Reservation Slip" is the name of the form, although it is also Ernakulam's station code.
        val s = raw.replace(Regex("[\\u00a0\\u200b\\u202f]"), " ").replace(Regex("(?i)(Reservation\\s+Slip)\\s*\\(ERS\\)"), "$1"); val one = s.replace(Regex("\\s+"), " ")
        val pnr = Regex("(?i)PNR\\s*(?:No\\.?|Number)?\\s*[:.\\-]*\\s*(\\d{10}|\\d{3}-\\d{7})\\b").find(one)?.groupValues?.get(1)?.replace("-", "") ?: Regex("\\b([2468]\\d{9})\\b").findAll(one).map { it.value }.toList().distinct().singleOrNull().takeIf { Regex("(?i)irctc|train|PNR").containsMatchIn(one) } ?: return null
        val train = (Regex("(?i)(?:TRN|Train(?:\\s*(?:No|Number))?\\.?(?:\\s*/?\\s*Name)?)\\s*[:.\\-]*\\s*(\\d{5})\\b").find(one) ?: Regex("\\b(\\d{5})\\s*/\\s*[A-Z][A-Z ]{3,}").find(one))?.groupValues?.get(1)
        val name = train?.let { Regex("\\b$it\\s*[/\\- ]\\s*([A-Z][A-Z .]{3,30}?)(?=\\s{2,}|\\s+(?:PNR|Class|Quota|DOJ|Third|Sleeper|AC|Second|Chair)\\b|[,(\\d]|$)").find(s.replace('\n', ' '))?.groupValues?.get(1)?.trim() }
        val date = (Regex("(?i)(?:DOJ|Date of Journey|Journey Date|Start Date\\*?|Departure\\*?|Boarding Date)\\s*[:.\\-]*\\s*(\\d{1,2})[-/. ]([A-Za-z]{3}|\\d{1,2})[-/. ](\\d{4}|\\d{2})").find(one) ?: Regex("\\b(\\d{1,2})[-/ ]([A-Za-z]{3})[-/ ](\\d{4})\\b").find(one))?.let { date(it) }
        val pair = Regex("\\b([A-Z]{2,5})\\s*(?:-|to|TO|>)\\s*([A-Z]{2,5})\\b").findAll(one).map { it.groupValues[1] to it.groupValues[2] }.firstOrNull { (a, b) -> a != b && stations[a] != null && stations[b] != null }
        val named = Regex("([A-Za-z][A-Za-z .]{2,40}?)\\s*\\(([A-Z]{2,5})\\)").findAll(one).map { it.groupValues[2] }.filter { stations[it] != null }.toList().let { l -> if (l.size >= 3 && Regex("(?i)Booked\\s+From.{0,60}Boarding\\s+At").containsMatchIn(one)) listOf(l[1], l[2]) else l.distinct() }
        val from = pair?.first ?: Regex("(?i)(?:From|Frm|Boarding(?:\\s+(?:At|From|Point))?)\\s*[:\\-]\\s*([A-Za-z .]{2,30}?)(?=[,;\\n(]|\\s+(?:To|Dep)\\b)").find(s)?.groupValues?.get(1)?.let { place(it) } ?: named.getOrNull(0)
        val to = pair?.second ?: Regex("(?i)\\bTo\\s*[:\\-]\\s*([A-Za-z .]{2,30}?)(?=[,;\\n(]|\\s+(?:Dep|Arr|Date)\\b|$)").find(s)?.groupValues?.get(1)?.let { place(it) } ?: named.firstOrNull { it != from }
        val cls = (Regex("(?i)(?:Class|CLS)\\s*[:.\\-]*\\s*(1A|2A|3A|3E|SL|CC|EC|2S|EA|FC|VS|VC)\\b").find(one) ?: Regex(",\\s*(1A|2A|3A|3E|SL|CC|EC|2S|EA|FC)\\s*,").find(one) ?: Regex("\\((1A|2A|3A|3E|SL|CC|EC|2S|EA|FC)\\)").find(one))?.groupValues?.get(1)?.uppercase()
        val dep = Regex("(?i)(?:Dep(?:arture)?|DP)\\*?\\s*[:.\\-]*\\s*(?:\\d{1,2}[-/ ]\\w{3}[-/ ]\\d{2,4}\\s*)?(\\d{1,2}:\\d{2})").find(one)?.groupValues?.get(1)?.padStart(5, '0')
        val arr = Regex("(?i)Arr(?:ival)?\\*?\\s*[:.\\-]*\\s*(?:\\d{1,2}[-/ ]\\w{3}[-/ ]\\d{2,4}\\s*)?(\\d{1,2}:\\d{2})").find(one)?.groupValues?.get(1)?.padStart(5, '0')
        val riders = Regex("(?i)\\b(CNF|RAC|WL|RLWL|GNWL|PQWL|TQWL|RSWL)\\s*/\\s*([A-Z]{1,3}\\d{0,2})\\s*/\\s*(\\d{1,3})(?:\\s*/\\s*([A-Z ]{2,12}))?").findAll(one).map { Rider(booking = "${it.groupValues[1].uppercase()}/${it.groupValues[2]}/${it.groupValues[3]}", coach = it.groupValues[2].uppercase().takeIf { c -> c.any(Char::isDigit) }, berth = it.groupValues[3]) }.toList().ifEmpty {
            Regex("(?i)\\bP\\d\\s*[-,:]?\\s*(?:CNF\\s*)?([A-Z]{1,3}\\d{1,2})\\s*[,/ -]\\s*(\\d{1,3})\\b").findAll(one).map { Rider(booking = "CNF", coach = it.groupValues[1].uppercase(), berth = it.groupValues[2]) }.toList() }.ifEmpty {
            // "A KUMAR+1,D4 42,D4 43,Fare:440"
            Regex("(?<=,)\\s*(?:([A-Z]{1,2}\\d{1,2})[ -](\\d{1,3})|((?:RL|GN|PQ|TQ|RS)?WL|RAC)\\s*(\\d{1,3}))(?=\\s*(?:,|$))").findAll(one).map { val (c, b, w, n) = it.destructured; if (c.isNotEmpty()) Rider(booking = "CNF", coach = c, berth = b) else Rider(booking = "$w $n") }.toList().let { l -> val who = Regex(",\\s*([A-Z][A-Z .]{1,30}?)\\s*\\+\\s*\\d+\\s*,").find(one)?.groupValues?.get(1); l.mapIndexed { i, r -> if (i == 0) r.copy(name = who) else r } } }.ifEmpty {
            Regex("(?i)\\bP\\d\\s*[-,:]?\\s*((?:RL|GN|PQ|TQ|RS)?WL|RAC)\\s*[/ ]?\\s*(\\d{1,3})\\b").findAll(one).map { Rider(booking = "${it.groupValues[1].uppercase()} ${it.groupValues[2]}") }.toList() }.ifEmpty {
            Regex("(?i)\\bCoach\\s*[:.\\-]*\\s*([A-Z]{1,3}\\d{1,2})\\b.{0,20}?(?:Seat|Berth)\\s*(?:No\\.?)?\\s*[:.\\-]*\\s*(\\d{1,3})").findAll(one).map { Rider(coach = it.groupValues[1].uppercase(), berth = it.groupValues[2]) }.toList() }
        val fare = Regex("(?i)(?:Total\\s+)?Fare\\s*(?:\\(.*?\\))?\\s*[:.\\-]*\\s*(?:Rs\\.?|INR|₹)?\\s*([\\d,]+(?:\\.\\d{1,2})?)").find(one)?.groupValues?.get(1)
        val gone = Regex("(?i)\\b(?:ticket|PNR).{0,60}\\bcancell?ed\\b|cancellation of (?:e-?)?ticket|refund (?:of|amount)").containsMatchIn(one)
        return Ticket("pnr-$pnr", pnr, train, name, date, from, to, cls, dep, arr, riders, fare, gone, now.toString(), via)
    }
    private fun place(s: String) = stations[s.trim().uppercase()]?.code ?: stations.resolve(s)
    private fun date(m: MatchResult): String? { val (d, mo, y) = m.destructured; val mm = mo.toIntOrNull() ?: (listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec").indexOf(mo.lowercase()) + 1); val yy = y.toInt().let { if (it < 100) 2000 + it else it }; return runCatching { LocalDate.of(yy, mm, d.toInt()).toString() }.getOrNull() }
    companion object {
        /** The same ticket twice becomes one: newer words win, but nothing already known is lost. */
        fun merge(old: Ticket, new: Ticket): Ticket { val n = if ((instant(new.importedAt) ?: Instant.EPOCH).isBefore(instant(old.importedAt) ?: Instant.EPOCH)) old to new else new to old; val (a, b) = n
            return a.copy(id = old.id, train = a.train ?: b.train, trainName = a.trainName ?: b.trainName, date = a.date ?: b.date, from = a.from ?: b.from, to = a.to ?: b.to, cls = a.cls ?: b.cls, dep = a.dep ?: b.dep, arr = a.arr ?: b.arr, riders = a.riders.ifEmpty { b.riders }, fare = a.fare ?: b.fare, cancelled = a.cancelled || (b.cancelled && a.riders.isEmpty()), pdf = a.pdf ?: b.pdf, checkedAt = a.checkedAt ?: b.checkedAt, checkedBy = a.checkedBy ?: b.checkedBy, chart = a.chart ?: b.chart, note = a.note ?: b.note) }
    }
}

/** Where a seat or berth is inside a coach. */
object Berths {
    enum class Side { WINDOW, MIDDLE, AISLE }
    data class Spot(val word: String, val bay: Int, val side: Side)
    fun spot(cls: String?, coach: String?, no: Int): Spot? {
        val c = cls ?: when (coach?.takeWhile { it.isLetter() }?.uppercase()) { "S" -> "SL"; "B" -> "3A"; "M" -> "3E"; "A" -> "2A"; "H" -> "1A"; "C" -> "CC"; "D" -> "2S"; "E" -> "EC"; else -> null }
        return when (c) {
            "SL", "3A" -> if (no !in 1..81) null else { val k = (no - 1) % 8; Spot(listOf(t("Lower", "கீழ்"), t("Middle", "நடு"), t("Upper", "மேல்"), t("Lower", "கீழ்"), t("Middle", "நடு"), t("Upper", "மேல்"), t("Side lower", "பக்க கீழ்"), t("Side upper", "பக்க மேல்"))[k], (no - 1) / 8 + 1, if (k in listOf(0, 3, 6)) Side.WINDOW else Side.MIDDLE) }
            "2A" -> if (no !in 1..54) null else { val k = (no - 1) % 6; Spot(listOf(t("Lower", "கீழ்"), t("Upper", "மேல்"), t("Lower", "கீழ்"), t("Upper", "மேல்"), t("Side lower", "பக்க கீழ்"), t("Side upper", "பக்க மேல்"))[k], (no - 1) / 6 + 1, if (k in listOf(0, 2, 4)) Side.WINDOW else Side.MIDDLE) }
            // Seat plans of chair cars differ between coach types, so only the row is worked out.
            "2S" -> if (no !in 1..120) null else Spot(t("Seat", "இருக்கை"), (no - 1) / 6 + 1, Side.MIDDLE)
            "CC" -> if (no !in 1..80) null else Spot(t("Seat", "இருக்கை"), (no - 1) / 5 + 1, Side.MIDDLE)
            else -> null
        }
    }
}
