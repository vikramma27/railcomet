package railcomet.core

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate

/** [booking] and [current] are the railway's own words. [coach], [berth] and [spot] come from a PNR check or older versions. [nth] is the passenger's number on the ticket. */
@Serializable data class Rider(val name: String? = null, val age: String? = null, val booking: String? = null, val current: String? = null, val coach: String? = null, val berth: String? = null, val spot: String? = null, val nth: Int? = null) {
    /** The newest status, with the seat it gives. A waiting or cancelled passenger never has a seat, whatever stood there before. */
    val booked: Booked? get() {
        val c = coach?.trim()?.uppercase()?.takeIf { it.any(Char::isLetter) }; val n = berth?.let { Regex("\\d{1,3}").find(it)?.value?.toInt() }?.takeIf { it > 0 }; val w = spot ?: berth?.uppercase()?.let { Regex("[A-Z][A-Z ]*$").find(it)?.value }
        val b = Bookings.read(current) ?: Bookings.read(booking) ?: return c?.let { Booked(Stand.SURE, "", coach = it, no = n, word = w) }
        return if (c == null || b.seated || (b.stand != Stand.SURE && b.stand != Stand.SHARED)) b else b.copy(coach = c, no = n, word = w, place = null)
    }
    /** What the owner typed. Someone on RAC stays on RAC. */
    fun typed(c: String, n: String): Rider { val b = booked; val a = c.trim().uppercase(); if (a == b?.coach.orEmpty() && n == b?.no?.toString().orEmpty()) return this
        return if (a.isEmpty()) copy(current = null, booking = booking.takeIf { b?.seated != true }, coach = null, berth = null, spot = null) else copy(current = (if (b?.stand == Stand.SHARED) "RAC" else "CNF") + "/$a" + (if (n.isEmpty()) "" else "/$n"), coach = null, berth = null, spot = null) }
}
@Serializable data class Ticket(
    val id: String, val pnr: String? = null, val train: String? = null, val trainName: String? = null, val date: String? = null, val from: String? = null, val to: String? = null, val cls: String? = null,
    val dep: String? = null, val arr: String? = null, val riders: List<Rider> = emptyList(), val fare: String? = null, val cancelled: Boolean = false, val importedAt: String, val from_: String = "text", val checkedAt: String? = null, val checkedBy: String? = null, val chart: Boolean? = null, val pdf: String? = null, val note: String? = null,
    /** Which passenger holds this phone. */ val me: Int = 0, /** The class that was booked, when the railway gave another one. */ val was: String? = null,
    /** The last message about this ticket that could not be turned into facts, word for word. */ val said: String? = null, val saidAt: String? = null,
    /** The railway wrote about a cancellation, but not whether it concerns everybody. */ val doubt: Boolean = false, /** The owner moved the boarding station. */ val moved: Boolean = false,
) {
    /** The place in the list of whoever holds this phone. */
    val own get() = if (me in riders.indices) me else 0
    val mine get() = riders.getOrNull(own)
    /** Your coach and seat. When you have none but somebody on the same ticket has, theirs. */
    val seat: Booked? get() = if (cancelled) null else mine?.booked?.takeIf { it.coach != null } ?: riders.firstNotNullOfOrNull { r -> r.booked?.takeIf { it.coach != null } }
    /** The seats of the others on this ticket in the same coach. */
    val near: Set<Int> get() { val s = seat ?: return emptySet(); return riders.mapNotNull { it.booked }.filter { it.coach == s.coach && it.no != s.no }.mapNotNull { it.no }.toSet() }
    val complete get() = train != null && date != null && from != null && to != null
    val day get() = date?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val states get() = riders.map { it.booked ?: Booked(Stand.OTHER, "") }
    fun where(b: Booked?): Seat? = b?.let { Coaches.seat(train, trainName, cls, it.coach, it.no, it.word) }
    /** The class of your coach, when it is not the class you booked. */
    val lifted: String? get() { val got = Coaches.classOf(seat?.coach) ?: cls; val booked = was ?: cls; return got?.takeIf { booked != null && it != booked && Coaches.letters(seat?.coach) !in setOf("HA", "HB", "AB") } }
    /** The answer of a PNR check. It replaces every status, so an old seat never stays beside a new one. */
    fun checked(p: Pnr, at: String, by: String): Ticket { val same = p.passengers.size == riders.size; fun old(i: Int) = riders.firstOrNull { it.nth == i + 1 } ?: riders.getOrNull(i)?.takeIf { same && it.nth == null }
        // The phone's owner is a person, not a place in the list: the answer may have more people than the message had, or another order.
        val mark = mine?.nth; val l = p.passengers.mapIndexed { i, x -> val o = old(i); Rider(o?.name, o?.age, x.booking ?: o?.booking, x.current ?: x.booking, x.coach, x.berth, x.spot, i + 1) }; val c = p.cls?.let(TicketReader::cls)
        return copy(train = p.trainNo ?: train, trainName = p.trainName ?: trainName, date = p.date ?: date, from = p.from ?: from, to = p.to ?: to, cls = c ?: cls, was = was ?: cls.takeIf { c != null && c != it }, chart = p.chart, checkedAt = at, checkedBy = by, riders = l.ifEmpty { riders }, me = if (l.isEmpty() || mark == null) me else l.indexOfFirst { it.nth == mark }.coerceAtLeast(0),
            cancelled = if (l.isEmpty()) cancelled else l.all { it.booked?.stand == Stand.GONE }, doubt = if (l.isEmpty()) doubt else false) }
    /** How late in a booking's life these statuses are: 2 with the chart, 1 before it, 0 from the booking itself. */
    internal val stage get() = if (chart == true) 2 else if (chart == false || checkedAt != null) 1 else 0
}

/** Reads booking and chart messages, e-mail text and the text of a ticket PDF. What it cannot find stays empty, and what it does not understand is kept word for word. */
class TicketReader(private val stations: StationIndex) {
    /** A paste can hold the messages of several bookings. */
    fun all(raw: String, via: String, now: Instant): List<Ticket> { val at = if (via == "pdf") emptyList() else LABEL.findAll(raw).distinctBy { it.groupValues[1] }.toList(); if (at.size < 2) return listOfNotNull(read(raw, via, now))
        return at.mapIndexed { i, m -> raw.substring(if (i == 0) 0 else m.range.first, at.getOrNull(i + 1)?.range?.first ?: raw.length) }.mapNotNull { read(it, via, now) }.distinctBy { it.pnr } }

    fun read(raw: String, via: String, now: Instant): Ticket? {
        // "(ERS)" after "Reservation Slip" is the name of the form, although it is also Ernakulam's station code.
        val s = clean(raw).replace(Regex("(?i)(Reservation\\s+Slip)\\s*\\(ERS\\)"), "$1"); val one = s.replace(Regex("\\s+"), " ").trim(); val rail = Regex("(?i)irctc|train|PNR|\\bTRN\\b|IR-CRIS").containsMatchIn(one)
        val pnr = LABEL.find(one)?.groupValues?.get(1)?.replace("-", "") ?: Regex("(?<!\\d)([1-9]\\d{9})(?!\\d)").findAll(one).filter { !CALL.containsMatchIn(one.substring(0, it.range.first)) }.map { it.value }.toList().distinct().singleOrNull().takeIf { rail } ?: return null
        val train = listOf("(?i)(?:\\bTRN|Train(?:\\s*(?:No|Number))?\\.?(?:\\s*[/&]?\\s*Name)?|गाड़ी|ரயில்)\\s*[.:\\-]*\\s*(\\d{5})\\b", "\\b(\\d{5})\\s*/\\s*[A-Z][A-Z ]{3,}", "\\((\\d{5})\\)\\s*PNR").firstNotNullOfOrNull { Regex(it).find(one)?.groupValues?.get(1) }
        val name = train?.let { Regex("\\b$it\\s*[/\\- ]\\s*([A-Z][A-Z .]{3,30}?)(?=\\s{2,}|\\s+(?i:PNR|Class|Quota|DOJ|Third|Sleeper|AC|Second|Chair|First|Executive|Distance)\\b|[,(\\d]|$)").find(s.replace('\n', ' '))?.groupValues?.get(1)?.trim() ?: Regex("([A-Z][A-Z ]{3,30}?)\\s*\\($it\\)\\s*PNR").find(one)?.groupValues?.get(1)?.trim() }
        val chart = Regex("(?i)chart\\s+(not\\s+)?prepared").find(one)?.let { it.groupValues[1].isEmpty() }
        val book = Regex("(?i)\\b($CLASSES)\\s*,\\s*([A-Z]{1,5})\\s*(?:-|\\sto\\s)\\s*([A-Z]{1,5})\\s*,(.*)").find(one); val frm = Regex("(?i)\\bFrm\\s+([A-Z]{1,5})\\s+to\\s+([A-Z]{1,5})\\b").find(one)
        // The railway's own layouts name the stations by code, so a code is taken even when this phone has no name for it.
        val card = Regex("(\\d{1,2}:\\d{2})\\s*[|1]?\\s*\\(([A-Z]{1,5})\\)").findAll(one).toList().takeIf { it.size == 2 }
        val pair = book?.let { it.groupValues[2].uppercase() to it.groupValues[3].uppercase() } ?: frm?.let { it.groupValues[1].uppercase() to it.groupValues[2].uppercase() } ?: card?.let { (a, b) -> a.groupValues[2] to b.groupValues[2] } ?: Regex("\\b([A-Z]{2,5})\\s*(?:-|to|TO|>)\\s*([A-Z]{2,5})\\b").findAll(one).map { it.groupValues[1] to it.groupValues[2] }.firstOrNull { (a, b) -> a != b && stations[a] != null && stations[b] != null }
        val moved = Regex("(?i)new Boarding Station\\s+[^.]{0,60}?-\\s*([A-Z]{1,5})\\b").find(one)?.groupValues?.get(1)?.uppercase()
        val board = moved ?: Regex("(?i)Boarding\\s+(?:allowed\\s+)?(?:at|from)\\s+([A-Z]{1,5})\\s+only").find(one)?.groupValues?.get(1)?.uppercase() ?: Regex("(?i)Boarding Station\\s*:?\\s*(?:([A-Z]{2,5})\\s*(?:,|$)|[^,(]{2,40}?\\(([A-Z]{1,5})\\)|[^,]{2,40}?-\\s*([A-Z]{1,5})\\s*,)").find(one)?.let { m -> m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }?.uppercase() }
        fun coded(what: String) = Regex("(?i)(?:^|[\\s,])$what\\s*:\\s*[^,:]{2,40}?-\\s*([A-Z]{1,5})\\s*,").find(one)?.groupValues?.get(1)?.uppercase()
        val named = Regex("([A-Za-z][A-Za-z .]{2,40}?)\\s*\\(([A-Z]{2,5})\\)").findAll(one).map { it.groupValues[2] }.filter { stations[it] != null }.toList().let { l -> if (l.size >= 3 && Regex("(?i)Booked\\s+From.{0,60}Boarding\\s+At").containsMatchIn(one)) listOf(l[1], l[2]) else l.distinct() }
        val from = board ?: pair?.first ?: coded("From") ?: Regex("(?i)(?:From|Frm|Boarding(?:\\s+(?:At|From|Point))?)\\s*[\\-:]\\s*([A-Za-z .]{2,30}?)(?=[,;\\n(]|\\s+(?:To|Dep)\\b)").find(s)?.groupValues?.get(1)?.let { place(it) } ?: named.getOrNull(0)
        val to = pair?.second ?: coded("To") ?: Regex("(?i)\\bTo\\s*[\\-:]\\s*([A-Za-z .]{2,30}?)(?=[,;\\n(]|\\s+(?:Dep|Arr|Date)\\b|$)").find(s)?.groupValues?.get(1)?.let { place(it) } ?: named.firstOrNull { it != from }
        val cls = (Regex("(?i)(?:Class|\\bCLS)\\s*[.:\\-]*\\s*($CLASSES)\\b").find(one)?.groupValues?.get(1) ?: book?.groupValues?.get(1) ?: Regex(",\\s*($CLASSES)\\s*,").find(one)?.groupValues?.get(1) ?: Regex("\\((1A|2A|3A|3E|SL|CC|EC|2S|EA|EV|VS|FC)\\)").find(one)?.groupValues?.get(1))?.let { TicketReader.cls(it) }
        val riders = riders(s, one, book?.groupValues?.get(4), chart); val plain = via == "pdf" || riders.isNotEmpty() || moved != null
        // Only the two wordings the railway is known to use for a whole ticket. Anything else about a cancellation is shown as it was written.
        val none = Regex("(?i)tickets? (?:is|are) not confirmed,? *automatic refund").containsMatchIn(one)
        val gone = none || Regex("(?i)\\b(?:${pnr}|${pnr.take(3)}-${pnr.drop(3)})[ ,.:-]*(?:(?:e-?)?ticket|is|was|has been|have been|successfully| )*\\bcancell?ed\\b").containsMatchIn(one)
        val doubt = !gone && !plain && Regex("(?i)cancell?(?:ed|ation)").containsMatchIn(one)
        val fare = (Regex("(?i)Total\\s+Fare\\s*(?:\\(.*?\\))?\\s*[.:\\-]*\\s*(?:Rs\\.?|INR|₹)?\\s*(\\d[\\d,]*(?:\\.\\d{1,2})?)").find(one) ?: Regex("(?i)Fare\\s*(?:\\(.*?\\))?\\s*[.:\\-]*\\s*(?:Rs\\.?|INR|₹)?\\s*(\\d[\\d,]*(?:\\.\\d{1,2})?)").find(one))?.groupValues?.get(1)?.trimEnd(',')
        val said = one.take(600).takeIf { !plain && via != "pdf" && !none && (gone || train != null || rail) }
        return Ticket("pnr-$pnr", pnr, train, name, date(one, now)?.toString(), from, to, cls, time(one, DEP) ?: card?.first()?.groupValues?.get(1)?.padStart(5, '0'), time(one, "Arr(?:ival)?"), riders, fare, gone, now.toString(), via, chart = chart, said = said, saidAt = said?.let { now.toString() }, doubt = doubt, moved = moved != null)
    }

    // ---- The passengers
    private fun riders(s: String, one: String, tail: String?, chart: Boolean?): List<Rider> {
        fun new(i: Int, name: String?, age: String?, a: String, b: String?) = Rider(name, age, if (chart != null && b == null) null else a, b ?: a.takeIf { chart != null }, nth = i)
        // The code printed on a ticket: "Passenger Name:A,Gender:Male,Age:27,Status:CNFB1/14UPPER,"
        Regex("(?i)Passenger Name\\s*:\\s*([^,]+?)\\s*,.{0,60}?Age\\s*:\\s*(\\d{1,3})\\s*,.{0,20}?Status\\s*:\\s*([^,]+?)\\s*,").findAll(one).toList().takeIf { it.isNotEmpty() }?.let { l -> return l.mapIndexed { i, m -> new(i + 1, m.groupValues[1], m.groupValues[2], m.groupValues[3].uppercase(), null) } }
        // The ticket card of the IRCTC app: the name on one line, both statuses on another.
        Regex("(?i)Booking Status:? ($ST) Current Status:? ($ST)").findAll(one).toList().takeIf { it.isNotEmpty() }?.let { l -> val who = Regex("(?<![^ ])\\d{1,2} ([A-Za-z][A-Za-z .]{1,40}?) (\\d{1,3}) yrs").findAll(one).toList().takeIf { it.size == l.size }; return l.mapIndexed { i, m -> new(i + 1, who?.get(i)?.groupValues?.get(1), who?.get(i)?.groupValues?.get(2), m.groupValues[1].uppercase(), m.groupValues[2].uppercase()) } }
        // "P1-B1,1 P2-WL 9": the chart message, and some booking messages. The numbers can have gaps.
        val marks = Regex("\\bP(\\d{1,2})\\s*[-:,]\\s*").findAll(one).toList()
        marks.mapIndexed { i, m -> m.groupValues[1].toInt() to one.substring(m.range.last + 1, marks.getOrNull(i + 1)?.range?.first ?: one.length).split(END)[0].trim(' ', ',', '.') }.filter { it.second.length in 2..24 }.associate { it }.takeIf { it.isNotEmpty() }?.let { l -> return l.toSortedMap().map { (n, v) -> new(n, null, null, v.uppercase(), null) } }
        // One line for each passenger: tickets as PDF, and the table in the e-mail.
        val flat = s.lines().map { it.replace('|', ' ').replace(Regex("\\s+"), " ").trim() }; val rows = flat.mapNotNull { MAIL.matchEntire(it) }.map { m -> val (n, w, a, st, c, x) = m.destructured; val k = st.uppercase(); Triple(n.toIntOrNull(), w to a, (if (c.any(Char::isDigit) && !k.endsWith("WL")) "$k/$c/$x" else "$k/$x") to "") }
            .ifEmpty { flat.mapNotNull { ROW.matchEntire(it) }.map { m -> val (n, w, a, x, y) = m.destructured; Triple(n.toIntOrNull(), w to a, x to y) } }.ifEmpty { NUMBERED.findAll(one.replace('|', ' ').replace(Regex("\\s+"), " ")).map { m -> val (n, w, a, x, y) = m.destructured; Triple(n.toIntOrNull(), w to a, x to y) }.toList() }.distinct()
        if (rows.isNotEmpty()) return rows.mapIndexed { i, (n, who, st) -> new(n ?: (i + 1), who.first, who.second, st.first.uppercase(), st.second.uppercase().ifEmpty { null }) }
        // "...,GKP-GD,DP:16:30,Boarding at GKP only,A NAME+1,B1 1,B1 2,Fare:1234": the booking message.
        if (tail != null && Regex("(?i)\\bfare\\b").containsMatchIn(tail)) { val part = tail.split(Regex("(?i),?\\s*\\b(?:Total )?Fare\\b"))[0].split(',').map { it.trim() }.filter { it.isNotEmpty() && !HEAD.matches(it) }; val first = part.firstOrNull() ?: return emptyList(); val lone = part.size == 1 && seats(first, 1) != null
            val count = if (lone) 1 else (Regex("\\+\\s*(\\d+)$").find(first)?.groupValues?.get(1)?.toInt() ?: 0) + 1; val l = part.drop(if (lone) 0 else 1).flatMap { seats(it, count) ?: listOf(it.uppercase()) }; val who = if (lone) null else first.replace(Regex("\\s*\\+\\s*\\d+$"), "").ifEmpty { null }
            return List(maxOf(l.size, count.coerceAtMost(12))) { i -> Rider(if (i == 0) who else null, booking = l.getOrNull(i), nth = i + 1) } }
        // The columns of a PDF torn apart: only statuses in a row, first all at booking and then all of today, or in pairs.
        val l = STATUS.findAll(one).map { it.value.uppercase() }.filter { '/' in it && Bookings.read(it)?.let { b -> b.seated || b.place != null || b.stand == Stand.FREE } == true }.toList()
        if (l.isNotEmpty()) { val adults = Regex("(?i)Adults?\\s*:?\\s*(\\d)\\D{0,14}Child(?:ren)?\\s*:?\\s*(\\d)").find(one)?.let { it.groupValues[1].toInt() + it.groupValues[2].toInt() }?.takeIf { it > 0 }; val half = l.size / 2; val even = l.size % 2 == 0
            fun fits(a: String, b: String): Boolean { if (a == b) return true; val x = Bookings.read(a)!!; val y = Bookings.read(b)!!; return when (x.stand) { Stand.WAITING -> y.stand != Stand.WAITING || (y.place ?: 0) <= (x.place ?: 0); Stand.SHARED -> y.stand == Stand.SURE || (y.stand == Stand.SHARED && (y.seated || (y.place ?: 0) <= (x.place ?: 0))); else -> false } }
            val down = List(half) { l[it] to l[it + half] }; val pairs = List(half) { l[2 * it] to l[2 * it + 1] }; val a = even && down.all { (x, y) -> fits(x, y) }; val b = even && pairs.all { (x, y) -> fits(x, y) }
            val use = when { adults == l.size || !even -> l.map { it to null }; adults != null && adults != half -> l.map { it to null }; a && b && down.map { it.second }.toSet() != pairs.map { it.second }.toSet() -> null; a -> down; b -> pairs; adults == null -> l.map { it to null }; else -> null }
            return use?.mapIndexed { i, (x, y) -> new(i + 1, null, null, x, y) } ?: List(half) { Rider(nth = it + 1) } }
        return Regex("(?i)\\bCoach\\s*[.:\\-]*\\s*(${Bookings.COACH})\\b.{0,20}?(?:Seat|Berth)\\s*(?:No\\.?)?\\s*[.:\\-]*\\s*(\\d{1,3})").findAll(one).mapIndexed { i, m -> new(i + 1, null, null, "CNF/${m.groupValues[1].uppercase()}/${m.groupValues[2]}", null) }.toList()
    }
    /** One field of a booking message: "B1 1", "S7 49 S7 52", "S5 23 24", "S1 10-13" for four people, "RAC 5" or "CNF". Null when it is something else. */
    private fun seats(f: String, count: Int): List<String>? { val out = ArrayList<String>(); var at = 0; val u = f.uppercase().trim()
        Regex("(${Bookings.COACH}) (\\d{1,3}) ?- ?(\\d{1,3})").matchEntire(u)?.let { m -> val (c, a, b) = m.destructured; val r = a.toInt()..b.toInt(); return if (count == r.count()) r.map { "$c $it" } else if (count == 2) listOf("$c $a", "$c $b") else null }
        while (at < u.length) { val m = PIECE.matchAt(u, at) ?: return null; val (c, n, w, x, y) = m.destructured; if (c.isNotEmpty()) { if (Coaches.classOf(c) == null && Coaches.letters(c) !in setOf("HA", "HB", "AB", "EX", "ES")) return null; n.trim().split(' ').forEach { out += "$c $it" } } else out += if (w.isNotEmpty()) "$w $x".trim() else y; at = m.range.last + 1 }
        return out.ifEmpty { null } }

    // ---- Dates and times
    private fun date(one: String, now: Instant): LocalDate? {
        val s = one.replace(Regex("(?i)(?:Booking Date|Date(?: & Time)? of Booking|Booked on|Ticket Printing Time|Printed on)[^0-9]{0,10}$DAY"), " ")
        for (l in listOf("Date Of Boarding|Boarding Date", "Departure", "DOJ|\\bDt|Date of Journey|Journey Date|दिनांक", "Start Date")) Regex("(?i)(?:$l)\\*?\\s*[.:\\-]*\\s*(?:\\d{1,2}:\\d{2}\\s+)?$DAY").find(s)?.let { m -> return day(m.groupValues.takeLast(3)) }
        Regex("\\b(\\d{1,2})[-/ ]([A-Za-z]{3})[-/ ](\\d{4})\\b").find(s)?.let { return day(it.groupValues.takeLast(3)) }
        // The ticket card of the IRCTC app gives a weekday and no year.
        return Regex("(?i)\\b(Mon|Tue|Wed|Thu|Fri|Sat|Sun)[a-z]*,? (\\d{1,2}) ([A-Z][a-z]{2})\\b").find(s)?.let { m -> val w = DayOfWeek.entries.first { it.name.startsWith(m.groupValues[1].uppercase()) }; val y = now.ist().year; listOf(y, y + 1, y - 1).mapNotNull { day(listOf(m.groupValues[2], m.groupValues[3], "$it")) }.filter { it.dayOfWeek == w }.minByOrNull { kotlin.math.abs(it.toEpochDay() - now.ist().toLocalDate().toEpochDay()) } }
    }
    private fun day(l: List<String>): LocalDate? { val (d, mo, y) = l; val mm = mo.toIntOrNull() ?: (MONTHS.indexOf(mo.lowercase()) + 1); val yy = y.filter(Char::isDigit).toInt().let { if (it < 100) 2000 + it else it }; return runCatching { LocalDate.of(yy, mm, d.toInt()) }.getOrNull() }
    private fun time(one: String, what: String) = (Regex("(?i)\\b(?:$what)\\*?\\s*[.:\\-]*\\s*(?:\\d{1,2}\\s*[-/ ]\\s*\\w{1,3}\\s*[-/ ]\\s*\\d{2,4}\\s*)?(\\d{1,2}):(\\d{2})(?!\\d)").find(one) ?: (if (what == DEP) Regex("(?i)(?:new Boarding Date)\\s+\\S+\\s+(\\d{1,2}):(\\d{2})").find(one) else null))?.let { m -> val (h, k) = m.destructured; if (h.toInt() < 24 && k.toInt() < 60) "${h.padStart(2, '0')}:$k" else null }
    private fun place(s: String) = stations[s.trim().uppercase()]?.code ?: stations.resolve(s)

    companion object {
        private const val CLASSES = "1AC|2AC|3AC|1A|2A|3A|3E|SL|CC|EC|2S|EA|EV|FC|VS|VC"; private const val DEP = "DP|Dep(?:arture)?(?:\\.?\\s*Time)?|(?<=, ?)TIME"
        /** A line break can fall inside a date, even inside the year: "12-03-3 0,". */
        private const val DAY = "(\\d{1,2})\\s*[-/. ]\\s*([A-Za-z]{3}|\\d{1,2})\\s*[-/. ]\\s*(\\d{4}|\\d{2}(?!\\d)|\\d \\d(?=,))"
        private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
        private val LABEL = Regex("(?i)(?:PNR|पीएनआर|பி\\.?என்\\.?ஆர்\\.?)\\s*(?:No\\.?|Number)?\\s*[.:\\-]*\\s*(\\d{10}|\\d{3}-\\d{7})(?!\\d)"); private val CALL = Regex("(?i)(?:call|dial|phone|ph|mobile|mob|tel|whatsapp|contact|\\+91)\\D{0,12}$")
        private val END = Regex("(?i)\\s*,?\\s*\\b(?:Boarding|Chart|Fare|Your|Url|SC|For|Download|Please)\\b"); private val HEAD = Regex("(?i)(?:DP|Dep|Dep\\.? ?Time|TIME|Arr?)\\s*[.:\\-].*|Boarding\\b.*|[\\d:]+|N\\.?A\\.?|DOJ\\b.*|SC\\b.*")
        private val PIECE = Regex(" *(?:(${Bookings.COACH})((?: \\d{1,3}(?=[ ]|$))+)|((?:[A-Z]{2})?(?:WL|RAC)|RLGN)[ /]*(\\d{1,4})(?= |$)|(CNF|NOSB|CAN)(?= |$))")
        private const val ST = "(?:CNF(?:/${Bookings.COACH}(?:/\\d{1,3}(?:[/ ](?:${Bookings.WORDS})\\b)?)?)?(?:/[A-Z]{2}\\b)?|RAC(?:/${Bookings.COACH}/\\d{1,3}(?:[/ ](?:${Bookings.WORDS})\\b)?|[/ ]\\d{1,4})(?:/[A-Z]{2}\\b)?|(?:[A-Z]{2})?WL[/ ]\\d{1,4}(?:/[A-Z]{2}\\b)?|RLGN[/ ]\\d{1,4}|NOSB(?:/{1,2}0/?)?|CAN(?:/MOD)?\\b)"
        private val STATUS = Regex("(?<![A-Z/])$ST", RegexOption.IGNORE_CASE); private const val WHO = "([A-Za-z][A-Za-z0-9 .'@-]{0,40}?) +(\\d{1,3}) (?:yrs?\\.? )?(?:M|F|T|O|Male|Female|Transgender|Others?)\\b"
        private val ROW = Regex("(?:(\\d{1,2})[.)]? ?)?$WHO[^0-9]{0,40}? ?($ST)(?: ($ST))?(?: .*)?", RegexOption.IGNORE_CASE); private val NUMBERED = Regex("(?<![^ ])(\\d{1,2})[.)]? $WHO[^0-9]{0,40}? ?($ST)(?: ($ST))?", RegexOption.IGNORE_CASE)
        private val MAIL = Regex("(?:(\\d{1,2})[.)]? )?$WHO (CNF|RAC|(?:[A-Z]{2})?WL)(?: (${Bookings.COACH}|-+|N/?A))? (\\d{1,4})(?: .*)?", RegexOption.IGNORE_CASE)
        fun cls(s: String): String = s.trim().uppercase().let { if (it.length == 3 && it.endsWith("AC")) it.dropLast(1) else Regex("\\((1A|2A|3A|3E|SL|CC|EC|2S|EA|EV|VS|FC)\\)").find(it)?.groupValues?.get(1) ?: it }
        /** Odd spaces, dashes and digits of other scripts, and the marks a messenger adds, so that only the words are left. */
        fun clean(raw: String): String { val b = StringBuilder(raw.length); for (c in raw) when { c == '*' || c in '\u200b'..'\u200f' || c == '\u2060' || c == '\ufeff' || c == '\u00ad' -> {}; c == '\u00a0' || c == '\u202f' || c == '\u2009' || c == '\t' -> b.append(' '); c in '\u2010'..'\u2015' || c == '\u2212' -> b.append('-'); c > '\u007f' && Character.isDigit(c) -> b.append(Character.digit(c, 10)); else -> b.append(c) }; return b.toString().replace(Regex("(?m)^\\s*>\\s*"), "") }

        /** Apps of the railway in the Play Store. */
        private val APPS = Regex("(?i)play\\.google\\.com/store/apps/details\\?id=(?:cris\\.org\\.in\\.|org\\.cris\\.|com\\.cris\\.)[a-z0-9_.]+")
        private val HOST = Regex("(?i)(?:https?://|www\\.)([a-z0-9.-]+)|(?<![@a-z0-9.-])((?:[a-z0-9-]+\\.)+(?:com|in|org|net|co|info|xyz|top|site|online|link|live|app|shop|click|ly|me|cc|gd))(?![a-z0-9@-])")
        /** Whether a message carries a link that does not belong to the railway together with talk of money or urgency. A refund never needs a link. */
        fun trap(text: String): Boolean = Regex("(?i)refund|claim|kyc|verify|expire|suspend|block|reward|click").containsMatchIn(text) && HOST.findAll(APPS.replace(text, " ")).any { m -> val bare = m.groupValues[2]; val h = (m.groupValues[1] + bare).lowercase().trim('.')
            // "in 5 days.In case of ..." is a missing space, not an address. An address typed on purpose is all small or all capital letters.
            if (bare.isNotEmpty() && bare.substringAfterLast('.').let { it.first().isUpperCase() && it.drop(1).any(Char::isLowerCase) }) return@any false
            if (bare.isNotEmpty() && WORDY.matches(bare)) return@any false
            listOf("irctc.co.in", "indianrail.gov.in", "indianrailways.gov.in", "cris.org.in", "irctctourism.com").none { h == it || h.endsWith(".$it") } }
        /** Two everyday words with a full stop between them. */
        private val WORDY = Regex("(?i)(?:days?|hours?|hrs|mins?|minutes|account|only|journey|passengers?|office|counter|date|chart|status)\\.in")

        /** The same ticket twice becomes one: what is later in the booking's life wins, and nothing already known is lost. */
        fun merge(old: Ticket, new: Ticket): Ticket {
            val (a, b) = if ((instant(new.importedAt) ?: Instant.EPOCH).isBefore(instant(old.importedAt) ?: Instant.EPOCH)) old to new else new to old
            // A booking message shared once more knows less than the chart that came after it.
            val win = if (a.riders.isEmpty() || (b.riders.isNotEmpty() && b.stage > a.stage)) b else a; val lose = if (win === a) b else a; val same = win.riders.size == lose.riders.size; val stale = win === b && a.riders.isNotEmpty()
            fun twin(i: Int, r: Rider) = lose.riders.firstOrNull { it.nth != null && it.nth == r.nth } ?: lose.riders.getOrNull(i)?.takeIf { same && (it.nth == null || r.nth == null) }
            var l = win.riders.mapIndexed { i, r -> twin(i, r).let { o -> r.copy(name = r.name ?: o?.name, age = r.age ?: o?.age, booking = r.booking ?: o?.booking, nth = r.nth ?: o?.nth) } }
            // Somebody who was on the ticket and is missing from the chart message is not shown with the old seat.
            if (win.chart != null && l.isNotEmpty() && l.all { it.nth != null }) l = (l + lose.riders.filter { o -> o.nth != null && l.none { it.nth == o.nth } }.map { Rider(it.name, it.age, it.booking, "?", nth = it.nth) }).sortedBy { it.nth }
            // A message that could not be turned into facts, a cancellation above all, changes nothing about the journey itself.
            val vague = a.said != null && a.riders.isEmpty() && !a.moved && b.complete; val some = a.cancelled && a.riders.isEmpty() && b.riders.size > 1 && !b.cancelled; val back = a.stage > 0 && a.riders.any { it.booked?.seated == true }
            val cls = if (stale || vague) b.cls ?: a.cls else a.cls ?: b.cls; val keep = (b.moved && !a.moved && a.chart == null) || stale || vague
            // Whoever holds this phone stays the same person when the list has another order.
            val who = (if (b.me > 0 || a.me == 0) b.mine?.nth else null) ?: a.mine?.nth; val at = who?.let { w -> l.indexOfFirst { it.nth == w } } ?: -1
            return a.copy(id = old.id, train = (if (vague) b.train else null) ?: a.train ?: b.train, trainName = (if (vague) b.trainName else null) ?: a.trainName ?: b.trainName, date = (if (keep) b.date else null) ?: a.date ?: b.date, from = (if (keep) b.from else null) ?: a.from ?: b.from, to = (if (vague) b.to else null) ?: a.to ?: b.to, cls = cls, dep = (if (keep) b.dep else null) ?: a.dep ?: b.dep, arr = (if (vague) b.arr else null) ?: a.arr ?: b.arr,
                riders = l, fare = a.fare ?: b.fare, cancelled = (a.cancelled && !some) || (b.cancelled && !back), pdf = a.pdf ?: b.pdf, checkedAt = a.checkedAt ?: b.checkedAt, checkedBy = a.checkedBy ?: b.checkedBy, chart = if (win.stage > 0) win.chart else a.chart ?: b.chart, note = a.note ?: b.note,
                me = if (at >= 0) at else maxOf(a.me, b.me), was = a.was ?: b.was ?: b.cls.takeIf { cls != null && it != null && it != cls }, said = a.said ?: b.said, saidAt = a.saidAt ?: b.saidAt, doubt = a.doubt || some || (b.doubt && a.stage == 0), moved = a.moved || b.moved)
        }
    }
}
