package railcomet.core

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate

/** [booking] and [current] are the railway's own words. [coach], [berth] and [spot] come from a PNR check or older versions. [nth] is the passenger's number on the ticket. [kept]: the place is older than the status, which only said "confirmed". */
@Serializable data class Rider(val name: String? = null, val age: String? = null, val booking: String? = null, val current: String? = null, val coach: String? = null, val berth: String? = null, val spot: String? = null, val nth: Int? = null, val kept: Boolean = false) {
    /** The newest status, with the seat it gives. A waiting or cancelled passenger never has a seat, whatever stood there before. */
    val booked: Booked? get() {
        val c = coach?.trim()?.uppercase()?.takeIf { it.any(Char::isLetter) }; val n = berth?.let { Regex("\\d{1,3}").find(it)?.value?.toInt() }?.takeIf { it > 0 }; val w = spot ?: berth?.uppercase()?.let { Regex("[A-Z][A-Z ]*$").find(it)?.value }
        val then = Bookings.read(booking); val now = Bookings.read(current); val b = now ?: then ?: return c?.let { Booked(Stand.SURE, "", coach = it, no = n, word = w) }
        // Some answers say only "CNF", or only the coach. The place from the booking still holds then, as long as nothing speaks against it.
        if (then != null && then.seated && then.stand == b.stand && !b.seated && n == null && (b.no == null || b.no == then.no) && (c ?: b.coach).let { it == null || it == then.coach }) return b.copy(coach = then.coach, no = then.no, word = then.word ?: w, place = null)
        return if (c == null || b.seated || (b.stand != Stand.SURE && b.stand != Stand.SHARED)) b else b.copy(coach = c, no = n ?: b.no, word = w ?: b.word, place = null)
    }
    /** Whether somebody is said to have a place, but not which. */
    val placeless: Boolean get() = booked?.let { !it.seated && (it.stand == Stand.SURE || it.stand == Stand.SHARED) } == true
    /** The same passenger with the place that [o] names, when this says only "confirmed" or RAC. A paper with coach and berth on it knows more than an answer without them. Another standing, another coach or another number keeps the old place out. */
    fun placed(o: Rider?): Rider { val b = booked ?: return this; val p = o?.booked?.takeIf { it.seated } ?: return this
        return if (b.seated || b.stand != p.stand || (b.coach != null && b.coach != p.coach) || (b.no != null && b.no != p.no)) this else copy(coach = p.coach, berth = p.no.toString(), spot = p.word, kept = true) }
    /** What the owner typed. Someone on RAC stays on RAC. */
    fun typed(c: String, n: String): Rider { val b = booked; val a = c.trim().uppercase(); if (a == b?.coach.orEmpty() && n == b?.no?.toString().orEmpty()) return this
        return if (a.isEmpty()) copy(current = null, booking = booking.takeIf { b?.seated != true }, coach = null, berth = null, spot = null, kept = false) else copy(current = (if (b?.stand == Stand.SHARED) "RAC" else "CNF") + "/$a" + (if (n.isEmpty()) "" else "/$n"), coach = null, berth = null, spot = null, kept = false) }
}
@Serializable data class Ticket(
    val id: String, val pnr: String? = null, val train: String? = null, val trainName: String? = null, val date: String? = null, val from: String? = null, val to: String? = null, val cls: String? = null,
    val dep: String? = null, val arr: String? = null, val riders: List<Rider> = emptyList(), val fare: String? = null, val cancelled: Boolean = false, val importedAt: String, val from_: String = "text", val checkedAt: String? = null, val checkedBy: String? = null, val chart: Boolean? = null, val pdf: String? = null, val note: String? = null,
    /** Which passenger holds this phone. */ val me: Int = 0, /** The class that was booked, when the railway gave another one. */ val was: String? = null,
    /** The last message about this ticket that could not be turned into facts, word for word. */ val said: String? = null, val saidAt: String? = null, /** How it got here. Only "sms" is known to be the railway itself. */ val saidBy: String? = null,
    /** The railway wrote about a cancellation, but not whether it concerns everybody. */ val doubt: Boolean = false, /** The owner moved the boarding station. */ val moved: Boolean = false,
    /** Somebody else travels on it, so nobody here wants to be told when to leave. */ val hush: Boolean = false,
) {
    /** The place in the list of whoever holds this phone. */
    val own get() = if (me in riders.indices) me else 0
    val mine get() = riders.getOrNull(own)
    /** Your coach and seat. When you have none but somebody on the same ticket has, theirs. */
    val seat: Booked? get() = if (cancelled) null else mine?.booked?.takeIf { it.coach != null } ?: riders.firstNotNullOfOrNull { r -> r.booked?.takeIf { it.coach != null } }
    /** What a picture can light up: [seat], or the number alone when the answer left out the coach. The number and the class already say where in a coach it is. */
    val lights: Booked? get() = seat ?: mine?.booked?.takeIf { !cancelled && it.stand == Stand.SURE && it.no != null }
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
        /** How it was booked does not change. A paper that names the place knows more than an answer that says only "CNF". */
        fun told(a: String?, b: String?): String? { val x = Bookings.read(a) ?: return b; val y = Bookings.read(b) ?: return a; return if (y.seated && !x.seated && x.stand == y.stand && (x.no == null || x.no == y.no)) b else a }
        // The phone's owner is a person, not a place in the list: the answer may have more people than the message had, or another order.
        val c = p.cls?.let(TicketReader::cls)?.takeIf { it in TicketReader.CODES }; val moved = c != null && cls != null && c != cls
        val mark = mine?.nth; val l = p.passengers.mapIndexed { i, x -> val o = old(i); Rider(o?.name, o?.age, told(x.booking, o?.booking), x.current ?: x.booking, x.coach, x.berth, x.spot, i + 1).let { r -> if (moved) r else r.placed(o) } }
        return copy(train = p.trainNo ?: train, trainName = p.trainName ?: trainName, date = p.date ?: date, from = p.from ?: from, to = p.to ?: to, cls = c ?: cls, was = was ?: cls.takeIf { c != null && c != it }, chart = p.chart, checkedAt = at, checkedBy = by, riders = l.ifEmpty { riders }, me = if (l.isEmpty() || mark == null) me else l.indexOfFirst { it.nth == mark }.coerceAtLeast(0),
            cancelled = if (l.isEmpty()) cancelled else l.all { it.booked?.stand == Stand.GONE }, doubt = if (l.isEmpty()) doubt else false) }
    /** Somebody on it is confirmed or on RAC, and nobody has said where. Or nothing at all is known about the people on it. */
    val placeless get() = !cancelled && (riders.isEmpty() || riders.any { it.booked == null || it.placeless })
    /** This ticket with the places that its own paper names, and nothing else changed. */
    fun placed(paper: Ticket): Ticket { if (paper.pnr == null || paper.pnr != pnr || paper.cancelled || !placeless) return this; if (riders.isEmpty()) return copy(riders = paper.riders, cls = cls ?: paper.cls)
        val same = riders.size == paper.riders.size; val l = riders.mapIndexed { i, r -> val o = paper.riders.firstOrNull { it.nth != null && it.nth == r.nth } ?: paper.riders.getOrNull(i)?.takeIf { same && (it.nth == null || r.nth == null) }; if (r.booked == null && o != null) r.copy(booking = o.booking, current = o.current, coach = o.coach, berth = o.berth, spot = o.spot) else r.placed(o) }
        return copy(riders = l, cls = cls ?: paper.cls) }
    /** How late in a booking's life these statuses are: 2 with the chart, 1 before it, 0 from the booking itself. */
    internal val stage get() = if (chart == true) 2 else if (chart == false || checkedAt != null) 1 else 0
}

/** Reads booking and chart messages, e-mail text and the text of a ticket PDF. What it cannot find stays empty, and what it does not understand is kept word for word. */
class TicketReader(private val stations: StationIndex) {
    /** A paste can hold several bookings: messages one after another, or a whole list of bookings copied from a page. What is said about the same ticket is joined in the order it stands in. */
    fun all(raw: String, via: String, now: Instant): List<Ticket> {
        val s = days(clean(raw)); val at = if (via == "pdf") emptyList() else LABEL.findAll(s).map { it.groupValues[1].replace("-", "") to it.range.first }.toList(); if (at.size < 2) return listOfNotNull(read(raw, via, now))
        val trains = NUMBER.findAll(s).map { m -> m.groupValues.drop(1).first { it.isNotEmpty() } to m.range.first }.toList(); fun between(a: Int, b: Int) = trains.filter { it.second in a until b }.distinctBy { it.first }
        // In a message the train stands below its PNR, in a list of bookings it can stand above. Taken the wrong way round, a ticket would get its neighbour's train.
        val first = at.indices.map { i -> between(if (i == 0) 0 else at[i - 1].second, at[i].second) }; val above = first.all { it.size == 1 } && between(at.last().second, s.length).isEmpty(); val heads = at.indices.map { i -> if (above) first[i][0].second else at[i].second }
        // The day and the stations can stand above even that. Then they open the booking. It shows in the first one, and in nothing of the kind being left below the last.
        val told = whens(s); val codes = codes(s); val origins = ORIGIN.findAll(s).map { it.range.first to it.value.lowercase() }.toList(); val names = names(s); val hours = CLOCK.findAll(s).map { it.range.first to it.value }.toList()
        fun opens(l: List<Pair<Int, String>>): List<Int?> { val x = l.map { it.first }; val n = at.indices.map { i -> x.filter { it in (if (i == 0) 0 else heads[i - 1]) until heads[i] } }; return if (n[0].isNotEmpty() && n.all { it.size == n[0].size } && x.none { it >= heads.last() }) n.map { it.first() } else at.indices.map { null } }
        val lead = listOf(told, codes, origins, names, hours).map(::opens); fun line(t: Int, free: Int): Int { val l = s.lastIndexOf('\n', t) + 1; return if (l >= free) l else t }
        val begins = at.indices.map { i -> if (i == 0) return@map if (above && lead.all { it[0] == null }) line(heads[0], 0) else 0; val free = at[i - 1].second + 13; val t = (lead.mapNotNull { it[i] }.filter { it >= free } + heads[i]).min(); if (!above && t == heads[i]) t else line(t, free) }; val one = at.map { it.first }.distinct().size == 1
        class Part(val pnr: String, val from: Int, var to: Int, val tied: Boolean) { val text get() = s.substring(from, to) }
        val parts = ArrayList<Part>(); at.indices.forEach { i -> val p = at[i].first; val end = begins.getOrElse(i + 1) { s.length }; val x = s.substring(begins[i], end); val l = parts.lastOrNull()
            // One message can name its PNR twice. It stays whole then.
            if (l != null && l.pnr == p && (NUMBER.find(x) == null || NUMBER.find(l.text) == null)) l.to = end else parts += Part(p, begins[i], end, TIED.containsMatchIn(s.substring(at[i].second, end))) }
        // What cannot be told apart stays open. A day or a station counts only when every booking on the list has the same number of them, because otherwise one may belong to the neighbour. What carries a label may be trusted when the labels come out even. A message that names its train right behind the PNR is whole in itself.
        val open = parts.filter { !it.tied }; val list = open.filter { NUMBER.find(it.text) != null }.ifEmpty { open }
        fun even(l: List<Pair<Int, String>>): Boolean { val n = list.map { p -> l.filter { it.first in p.from until p.to }.map { it.second } }; return n.map { it.size }.distinct().size <= 1 || n.map { it.distinct().size }.distinct().size <= 1 }
        // Words copied from right below a day to right above the next one look whole and are not: every day would belong to the booking after it.
        fun cut(l: List<Pair<Int, String>>): Boolean = above && !one && s.substring(0, line(heads[0], 0)).isBlank() && lead.all { x -> x.all { it == null } } && list.all { p -> val t = l.lastOrNull { it.first in p.from until p.to }?.first; t != null && s.substring(s.indexOf('\n', t).let { if (it < 0 || it > p.to) p.to else it }, p.to).isBlank() }
        val sureDay = if (cut(told)) 0 else if (one || even(told)) 2 else if (list.map { p -> LABELLED.findAll(p.text).map { it.groupValues.takeLast(3) }.distinct().count() }.distinct().size <= 1) 1 else 0
        val sureEnds = if (cut(codes + names)) 0 else if (one || (even(codes) && (codes.isNotEmpty() || (even(origins) && even(names))))) 2 else if (even(origins)) 1 else 0; val sureHour = one || even(hours)
        return parts.mapIndexedNotNull { i, p -> val own = p.tied || (i > 0 && NUMBER.find(p.text) == null); if (!above && !one && first[0].isNotEmpty() && !own) Ticket("pnr-${p.pnr}", p.pnr, importedAt = now.toString(), from_ = via) else read(p.text, via, now, if (p.tied) 2 else sureDay, if (p.tied) 2 else sureEnds)?.let { if (p.tied || sureHour) it else it.copy(dep = null, arr = null) } }.groupBy { it.pnr }.map { (_, l) -> l.reduce { a, b -> merge(a, b) } } }
    /** Where days stand in a text that can be the day of a journey. The day something was booked or printed is none. */
    private fun whens(s: String): List<Pair<Int, String>> { val t = OTHER.replace(s) { " ".repeat(it.value.length) }; return (DATED.findAll(t) + FIGURES.findAll(t)).map { it.range.first to it.value.lowercase() }.sortedBy { it.first }.toList() }
    /** Where stations stand by their code. */
    private fun codes(s: String): List<Pair<Int, String>> = (CODED.findAll(s).flatMap { m -> m.groupValues.drop(1).filter { it.isNotEmpty() && it !in SHORT && stations[it] != null }.filter { m.groupValues[1].isEmpty() || meant(s.substring(s.lastIndexOf('\n', m.range.first) + 1, m.range.first).takeLast(40), it) }.map { m.range.first to it } }.toList() + signed(s)).sortedBy { it.first }.distinctBy { s.lastIndexOf('\n', it.first) to it.second }
    /** Stations written with name and code: "CHENNAI EGMORE - MS to MADURAI JN - MDU", or the code first. Both have to mean the same station. */
    private fun signed(s: String): List<Pair<Int, String>> {
        fun fits(name: String, code: String) = code !in SHORT && says(name, code)
        val l = SIGNED.findAll(s).filter { fits(it.groupValues[1], it.groupValues[2]) }.map { it.range.first to it.groupValues[2] }.toList()
        return l.ifEmpty { CODEFIRST.findAll(s).filter { fits(it.groupValues[2], it.groupValues[1]) }.map { it.range.first to it.groupValues[1] }.toList() }
    }
    private fun says(name: String, code: String) = stations[code]?.name.orEmpty().lowercase().split(' ', '.').any { w -> w.length > 3 && w != "junction" && w in name.lowercase() }
    /** "Sleeper (SL)" is a class, although SL is Surathkal as well. Such a code is a station only right behind that station's name. */
    private fun meant(before: String, code: String) = code !in KINDS || says(before, code)
    /** Where two names stand that are both stations. */
    private fun names(s: String): List<Pair<Int, String>> = PAIR.findAll(s).take(60).mapNotNull { m -> val a = place(m.groupValues[1]); val b = place(m.groupValues[2]); if (a != null && b != null && a != b) m.range.first to "$a $b" else null }.toList()
    /** The pages of a PDF. One file can hold the tickets of several bookings, and one ticket can run over several pages. */
    fun pages(l: List<String>, now: Instant): List<Ticket> { val out = ArrayList<Pair<String?, String>>()
        for (x in l) { val p = LABEL.find(clean(x))?.groupValues?.get(1)?.replace("-", "") ?: SLIP.find(clean(x))?.groupValues?.get(1); val o = out.lastOrNull(); if (o != null && (p == null || o.first == null || p == o.first)) out[out.size - 1] = (o.first ?: p) to o.second + "\n" + x else out += p to x }
        return out.mapNotNull { read(it.second, "pdf", now) }.groupBy { it.pnr }.map { (_, t) -> t.reduce { a, b -> merge(a, b) } } }
    /** A PDF: one ticket or several, each on pages of its own, or a printed list of bookings with more than one PNR on a page. */
    fun pdf(l: List<String>, now: Instant): List<Ticket> = if (l.any { x -> LABEL.findAll(clean(x)).map { it.groupValues[1].replace("-", "") }.distinct().count() > 1 }) all(l.joinToString("\n"), "list", now).map { it.copy(from_ = "pdf") } else pages(l, now)
    /** How much of a ticket is known, to choose between two readings of the same page. */
    fun known(t: Ticket): Int = listOf(t.train, t.date, t.from, t.to, t.cls, t.dep).count { it != null } * 2 + t.riders.count { it.booked != null } + t.riders.count { it.booked?.seated == true }

    fun read(raw: String, via: String, now: Instant): Ticket? = read(raw, via, now, 2, 2)
    /** [sureDay] and [sureEnds] say what may be believed about the day and the stations: 2 everything, 1 only what carries a label, 0 nothing. */
    private fun read(raw: String, via: String, now: Instant, sureDay: Int, sureEnds: Int): Ticket? { val fair = sureEnds == 2
        // "(ERS)" after "Reservation Slip" is the name of the form, although it is also Ernakulam's station code.
        val s = clean(raw).replace(Regex("(?i)(Reservation\\s+Slip)\\s*\\(ERS\\)"), "$1"); val said1 = s.replace(Regex("\\s+"), " ").trim(); val one = days(said1); val rail = Regex("(?i)irctc|train|PNR|\\bTRN\\b|IR-CRIS").containsMatchIn(one)
        // On a blurred picture the label may be lost. The number that stands right before the train is still the PNR.
        val pnr = LABEL.find(one)?.groupValues?.get(1)?.replace("-", "") ?: Regex("(?<!\\d)([1-9]\\d{9})[^0-9A-Za-z]{1,8}(?:Train\\s*No|\\d{5}\\s?/)").find(one)?.groupValues?.get(1) ?: Regex("(?<!\\d)([1-9]\\d{9})(?!\\d)").findAll(one).filter { !CALL.containsMatchIn(one.substring(0, it.range.first)) }.map { it.value }.toList().distinct().singleOrNull().takeIf { rail } ?: return null
        val train = listOf("(?i)(?:\\bTRN|Train(?:\\s*(?:No|Number))?\\.?(?:\\s*[/&]?\\s*Name)?|गाड़ी|ரயில்)\\s*[.:\\-]*\\s*[#(]?(\\d{5})\\b", "\\b(\\d{5})\\s*/\\s*[A-Z][A-Z ]{3,}", "\\b\\d{10}\\s+(\\d{5})\\s*/", "\\b(\\d{5})\\s*/\\s*[A-Z][A-Za-z]{2}", "\\((\\d{5})\\)\\s*PNR", "\\b$pnr\\s+(\\d{5})(?!\\d)",
            // The ways other booking apps write it: "Pandian Express (12637)" and "12637 - Pandian Express".
            "(?i)\\bTrain\\b[^0-9]{0,60}?\\(#?(\\d{5})\\)", "\\b(\\d{5})\\)?\\s*[-|:]?\\s*[A-Za-z][A-Za-z .&-]{0,40}?\\b$KIND\\b", "\\b$KIND\\b[^0-9A-Za-z]{0,4}(\\d{5})\\b").firstNotNullOfOrNull { Regex(it).find(one)?.groupValues?.get(1) }
        val name = train?.let { Regex("\\b$it\\s*[/\\- ]\\s*([A-Z][A-Z .]{3,30}?)(?=\\s{2,}|\\s+(?i:PNR|Class|Quota|DOJ|Third|Sleeper|AC|Second|Chair|First|Executive|Distance)\\b|[,(\\d]|$)").find(s.replace('\n', ' '))?.groupValues?.get(1)?.trim() ?: Regex("\\b$it\\s*/\\s*([A-Z][A-Za-z .]{2,30}?)(?=\\s{2,}|\\s+(?i:PNR|Class|Quota|DOJ|Third|Sleeper|AC|Second|Chair|First|Executive|Distance)\\b|[,(\\d]|$)").find(s.replace('\n', ' '))?.groupValues?.get(1)?.trim() ?: Regex("([A-Z][A-Z ]{3,30}?)\\s*\\($it\\)\\s*PNR").find(one)?.groupValues?.get(1)?.trim() }
        val chart = Regex("(?i)chart\\s+(not\\s+)?prepared").find(one)?.let { it.groupValues[1].isEmpty() }
        val book = Regex("(?i)\\b($CLASSES)\\s*,\\s*([A-Z]{1,5})\\s*(?:-|\\sto\\s)\\s*([A-Z]{1,5})(?:\\s*,(.*)|(?=\\s|$))").find(one); val frm = Regex("(?i)\\bFrm\\s+([A-Z]{1,5})\\s+to\\s+([A-Z]{1,5})\\b").find(one)
        // The railway's own layouts name the stations by code, so a code is taken even when this phone has no name for it.
        val card = Regex("(\\d{1,2}:\\d{2})\\s*[|1]?\\s*\\(([A-Z]{1,5})\\)").findAll(one).toList().takeIf { it.size == 2 }
        val said2 = if (sureEnds == 0) null else Regex("(?i:\\b(?:From|Frm|Fr))\\s*[:-]\\s*([A-Z]{1,5})[ ,]+(?i:To)\\s*[:-]\\s*([A-Z]{1,5})(?![A-Za-z]|\\s*\\()").find(one)?.let { it.groupValues[1] to it.groupValues[2] }?.takeIf { (a, b) -> a != b && stations[a] != null && stations[b] != null }
        val pair = book?.let { it.groupValues[2].uppercase() to it.groupValues[3].uppercase() } ?: frm?.let { it.groupValues[1].uppercase() to it.groupValues[2].uppercase() } ?: said2 ?: ends(s, sureEnds) ?: if (!fair) null else card?.let { (a, b) -> a.groupValues[2] to b.groupValues[2] } ?: signed(one).map { it.second }.distinct().takeIf { it.size == 2 }?.let { it[0] to it[1] } ?: Regex("\\b([A-Z]{2,5})\\s*(?:-|to|TO|>)\\s*([A-Z]{2,5})\\b").findAll(one).map { it.groupValues[1] to it.groupValues[2] }.firstOrNull { (a, b) -> a != b && a !in SHORT && stations[a] != null && stations[b] != null }
            ?: Regex("-\\s?([A-Z]{1,5})\\s+[Tt]o\\s+[A-Z][A-Za-z .]{1,40}?\\s?-\\s?([A-Z]{1,5})\\b").find(one)?.let { it.groupValues[1] to it.groupValues[2] }?.takeIf { (a, b) -> a != b && stations[a] != null && stations[b] != null }
        val moved = Regex("(?i)new Boarding Station\\s+[^.]{0,60}?-\\s*([A-Z]{1,5})\\b").find(one)?.groupValues?.get(1)?.uppercase()
        val board = moved ?: if (sureEnds == 0) null else Regex("(?i)Boarding\\s+(?:allowed\\s+)?(?:at|from)\\s+([A-Z]{1,5})\\s+only").find(one)?.groupValues?.get(1)?.uppercase() ?: Regex("(?i)Boarding Station\\s*:?\\s*(?:([A-Z]{2,5})\\s*(?:,|$)|[^,(]{2,40}?\\(([A-Z]{1,5})\\)|[^,]{2,40}?-\\s*([A-Z]{1,5})\\s*,)").find(one)?.let { m -> m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }?.uppercase() }
        fun coded(what: String) = if (sureEnds == 0) null else Regex("(?i)(?:^|[\\s,])$what(?:\\s+Station)?\\s*:\\s*[^,:]{2,40}?-\\s*([A-Z]{1,5})(?=\\s*,|\\s+(?:To|Class|Date|Boarding|Quota|Dep|Departure|Arr|Arrival|Journey|Train|Status|Fare)\\b|\\s*$)").find(one)?.groupValues?.get(1)?.uppercase()
        val named = if (!fair || SLIPPED.containsMatchIn(s)) emptyList() else Regex("([A-Za-z][A-Za-z .]{2,40}?)\\s*\\(([A-Z]{2,5})\\)").findAll(one).filter { stations[it.groupValues[2]] != null && meant(it.groupValues[1], it.groupValues[2]) }.map { it.groupValues[2] }.toList().let { l -> if (l.size >= 3 && Regex("(?i)Booked\\s+From.{0,60}Boarding\\s+At").containsMatchIn(one)) listOf(l[1], l[2]) else l.distinct() }
        val from = board ?: pair?.first ?: coded("From") ?: (if (sureEnds == 0) null else Regex("(?i)(?:From|Frm|\\bFr|Boarding(?:\\s+(?:At|From|Point))?)\\s*[\\-:]\\s*([A-Za-z .]{2,30}?)(?=[,;\\n(]|\\s+(?:To|Dep)\\b)").find(s)?.groupValues?.get(1)?.let { place(it) }) ?: named.getOrNull(0)
        val to = pair?.second ?: coded("To") ?: (if (sureEnds == 0) null else Regex("(?i)\\bTo\\s*[\\-:]\\s*([A-Za-z .]{2,30}?)(?=[,;\\n(]|\\s+(?:Dep|Arr|Date)\\b|$)").find(s)?.groupValues?.get(1)?.let { place(it) }) ?: named.firstOrNull { it != from }
        // Names alone, without a code: both must be stations this phone knows beyond doubt.
        val names = if (!fair || (from != null && to != null)) null else listOf("(?i)\\bfrom\\s+($NAME)\\s+to\\s+($NAME)(?=\\s+(?:on|for|by|in|at|dated|departing|train|via|with|is|date|PNR|class|coach)\\b|\\s*[,.;(|\\d]|\\s*$)" to one, "(?im)^\\W*($NAME)\\s*(?:-|\\bto\\b)\\s*($NAME)\\W*$" to s).firstNotNullOfOrNull { (p, x) -> Regex(p).findAll(x).take(12).firstNotNullOfOrNull { m -> val a = place(m.groupValues[1]); val b = place(m.groupValues[2]); if (a != null && b != null && a != b) a to b else null } }
        // Nobody travels from a station to itself: one of the two was misread, and nothing says which.
        val ends = ((from ?: names?.first) to (to ?: names?.second)).let { (a, b) -> if (a != null && a == b) null to null else a to b }
        val cls = (Regex("(?i)(?:Class(?:\\s+of\\s+Travel)?|\\bCLS)\\s*[.:\\-]*\\s*($CLASSES)\\b").find(one)?.groupValues?.get(1) ?: book?.groupValues?.get(1) ?: Regex(",\\s*($CLASSES)\\s*,").find(one)?.groupValues?.get(1) ?: Regex("\\((1A|2A|3A|3E|SL|CC|EC|2S|EA|EV|VS|FC)\\)").find(one)?.groupValues?.get(1) ?: Regex("(?i)\\b\\d{10}\\s+\\d{5}\\s*/[^:]{2,40}?\\s(?<!TIER\\s)(SLEEPER|CHAIR CAR|SECOND SEATING|SECOND SITTING)\\b").find(one)?.groupValues?.get(1))?.let { TicketReader.cls(it) } ?: CALLED.firstOrNull { it.first.containsMatchIn(one) }?.second
        val riders = riders(s, one, book?.groupValues?.get(4), chart); val plain = via == "pdf" || riders.isNotEmpty() || moved != null
        // Only the two wordings the railway is known to use for a whole ticket. Anything else about a cancellation is shown as it was written.
        val none = Regex("(?i)tickets? (?:is|are) not confirmed,? *automatic refund").containsMatchIn(one)
        val gone = none || Regex("(?i)\\byour (?:e-?)?ticket (?:is|was|has been)(?: successfully)? cancell?ed\\b").containsMatchIn(one) || (riders.isEmpty() && Regex("(?i)\\bstatus\\s*[.:\\-]*\\s*(?:fully\\s+)?cancell?ed\\b").containsMatchIn(one)) || Regex("(?i)\\b(?:${pnr}|${pnr.take(3)}-${pnr.drop(3)})[ ,.:-]*(?:(?:e-?)?ticket|is|was|has been|have been|successfully| )*\\bcancell?ed\\b").containsMatchIn(one)
        // A whole web page or e-mail speaks of cancellations somewhere. Only what stands close to the number is about this ticket.
        val near = if (one.length < 700) one else (LABEL.find(one)?.range?.first ?: 0).let { one.substring((it - 150).coerceAtLeast(0), (it + 250).coerceAtMost(one.length)) }
        val doubt = !gone && !plain && Regex("(?i)cancell?(?:ed|ation)").containsMatchIn(near)
        val fare = (Regex("(?i)Total\\s+Fare\\s*(?:\\(.*?\\))?\\s*[.:\\-]*\\s*(?:Rs\\.?|INR|₹)?\\s*(\\d[\\d,]*(?:\\.\\d{1,2})?)").find(one) ?: Regex("(?i)Fare\\s*(?:\\(.*?\\))?\\s*[.:\\-]*\\s*(?:Rs\\.?|INR|₹)?\\s*(\\d[\\d,]*(?:\\.\\d{1,2})?)").find(one))?.groupValues?.get(1)?.trimEnd(',')
        val said = said1.take(600).takeIf { !plain && via != "pdf" && !none && (gone || train != null || rail) }
        return Ticket("pnr-$pnr", pnr, train, name, date(one, now, sureDay)?.toString(), ends.first, ends.second, cls, time(one, DEP) ?: card?.first()?.groupValues?.get(1)?.padStart(5, '0'), time(one, "Arr(?:ival)?"), riders, fare, gone, now.toString(), via, chart = chart, said = said, saidAt = said?.let { now.toString() }, saidBy = said?.let { via }, doubt = doubt, moved = moved != null)
    }

    // ---- The passengers
    private fun riders(s: String, one: String, tail: String?, chart: Boolean?): List<Rider> = strict(s, one, tail, chart).ifEmpty { loose(one, chart) }
    /** What other booking apps write: "CNF B2, 34 (Side Lower)", "Seat No: B2-34, B2-35" and "Status: RAC 12". Looked at only when none of the railway's own layouts fits. */
    private fun loose(one: String, chart: Boolean?): List<Rider> {
        fun real(c: String) = Coaches.classOf(c.uppercase()) != null || Coaches.letters(c.uppercase()) in setOf("HA", "HB", "AB", "EX", "ES")
        fun rider(i: Int, a: String) = Rider(booking = a.takeIf { chart == null }, current = a.takeIf { chart != null }, nth = i + 1)
        fun seat(m: MatchResult): String { val (c, n, w) = m.destructured; return "CNF/${c.uppercase()}/$n" + (if (w.isEmpty()) "" else "/${w.uppercase()}") }
        val sure = SURE.findAll(one).filter { real(it.groupValues[1]) }.map(::seat).distinct().toList(); if (sure.isNotEmpty()) return sure.mapIndexed { i, x -> rider(i, x) }
        val row = Regex("(?i)\\b(?:Seat|Berth)s?(?:\\s*/\\s*Berths?)?(?:\\s*(?:No|Nos|Number|Numbers|Details?)\\b\\.?)?\\s*[.:\\-]*\\s*((?:$PLACE(?:\\s*[,&;]\\s*|\\s+and\\s+|\\s+)?){1,12})").find(one)?.groupValues?.get(1)?.let { r -> Regex("(?i)$PLACE").findAll(r).filter { real(it.groupValues[1]) }.map(::seat).distinct().toList() }.orEmpty(); if (row.isNotEmpty()) return row.mapIndexed { i, x -> rider(i, x) }
        return listOfNotNull(Regex("(?i)\\bStatus\\s*(?:is\\b)?\\s*[.:\\-]*\\s*((?:RAC|(?:GN|RL|PQ|RQ|RS|TQ|CK|LD|SS|HP)?WL)\\s*[/ #:-]?\\s*\\d{1,4}|CNF|Confirmed)\\b").find(one)?.groupValues?.get(1)?.let { rider(0, if (it.equals("confirmed", true)) "CNF" else it.uppercase()) })
    }
    private fun strict(s: String, one: String, tail: String?, chart: Boolean?): List<Rider> {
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
            .ifEmpty { flat.mapNotNull { ROW.matchEntire(it) }.map { m -> val (n, w, a, x, y) = m.destructured; Triple(n.toIntOrNull(), w to a, x to y) } }.ifEmpty { NUMBERED.findAll(one.replace('|', ' ').replace(Regex("\\s+"), " ")).map { m -> val (n, w, a, x, y) = m.destructured; Triple(n.toIntOrNull(), w to a, x to y) }.toList() }.distinct().let { l -> val whole = NUMBERED.findAll(one.replace('|', ' ').replace(Regex("\\s+"), " ")).map { m -> val (n, w, a, x, y) = m.destructured; Triple(n.toIntOrNull(), w to a, x to y) }.distinct().toList(); if (l.isNotEmpty() && whole.size > l.size) whole else l }
        // A line that has lost its name is still somebody on this ticket.
        val lone = if (rows.isEmpty()) emptyList() else flat.filter { MAIL.matchEntire(it) == null && ROW.matchEntire(it) == null }.mapNotNull { TWO.find(it) }.map { it.groupValues[1] to it.groupValues[2] }.filter { (a, b) -> a.any(Char::isDigit) && b.any(Char::isDigit) }.let { l -> if (l.size + rows.size <= 6) l else emptyList() }
        if (rows.isNotEmpty()) return rows.mapIndexed { i, (n, who, st) -> new(n ?: (i + 1), who.first, who.second, st.first.uppercase(), st.second.uppercase().ifEmpty { null }) }.let { l -> l + lone.mapIndexed { i, (a, b) -> new((l.maxOf { it.nth ?: 0 }) + i + 1, null, null, a.uppercase(), b.uppercase()) } }
        // "...,GKP-GD,DP:16:30,Boarding at GKP only,A NAME+1,B1 1,B1 2,Fare:1234": the booking message.
        if (tail != null && Regex("(?i)\\bfare\\b|-\\s*IRCTC\\s*$").containsMatchIn(tail)) { val part = tail.split(Regex("(?i),?\\s*\\b(?:Total )?Fare\\b|\\s*-\\s*IRCTC\\s*$"))[0].split(',').map { it.trim() }.filter { it.isNotEmpty() && !HEAD.matches(it) }; val first = part.firstOrNull() ?: return emptyList(); val lone = part.size == 1 && seats(first, 1) != null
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
    private fun date(one: String, now: Instant, sure: Int): LocalDate? { if (sure == 0) return null
        val s = OTHER.replace(one, " ")
        for (l in listOf("Date Of Boarding|Boarding Date", "Departure", "DOJ|\\bDt|Date of Journey|Journey Date|Journey on|Travel Date|Date of Travel|Travell?ing on|दिनांक|பயணத் தேதி", "Start Date")) Regex("(?i)(?:$l)$ONDAY").find(s)?.let { m -> return day(m.groupValues.takeLast(3)) }
        // On a narrow slip the year falls below the day: "Start Date* 29-Oct-" and further on "2023".
        Regex("(?i)Start Date\\*?\\s*(\\d{1,2})[- ]$MON-?(?!\\s*\\d)(.{0,160}?)(?<![\\d/-])(20\\d{2})(?![\\d/-])").find(s)?.let { m -> return day(listOf(m.groupValues[1], m.groupValues[2], m.groupValues[4])) }
        if (sure < 2) return null
        Regex("\\b(\\d{1,2})[-/ ]([A-Za-z]{3})[-/ ](\\d{4})\\b").find(s)?.let { return day(it.groupValues.takeLast(3)) }
        // The ticket card of the IRCTC app gives a weekday and no year.
        val card = Regex("(?i)\\b(Mon|Tue|Wed|Thu|Fri|Sat|Sun)[a-z]*,? (\\d{1,2}) ([A-Z][a-z]{2})\\b").find(s)?.let { m -> val w = DayOfWeek.entries.first { it.name.startsWith(m.groupValues[1].uppercase()) }; val y = now.ist().year; listOf(y, y + 1, y - 1).mapNotNull { day(listOf(m.groupValues[2], m.groupValues[3], "$it")) }.filter { it.dayOfWeek == w }.minByOrNull { kotlin.math.abs(it.toEpochDay() - now.ist().toLocalDate().toEpochDay()) } }
        // A lone date in figures can only be the journey. Two different ones are left for the owner to choose from.
        return card ?: Regex("(?<![\\d/-])(\\d{1,2})[-/](\\d{1,2})[-/](\\d{4})(?![\\d/-])").findAll(s).map { it.groupValues.takeLast(3) }.distinct().take(3).toList().singleOrNull()?.let { day(it) }
    }
    private fun day(l: List<String>): LocalDate? { val (d, mo, y) = l; val mm = mo.toIntOrNull() ?: (MONTHS.indexOf(mo.lowercase()) + 1); val yy = y.filter(Char::isDigit).toInt().let { if (it < 100) 2000 + it else it }; return runCatching { LocalDate.of(yy, mm, d.toInt()) }.getOrNull() }
    private fun time(one: String, what: String) = (Regex("(?i)\\b(?:$what)\\*?\\s*[.:\\-]*\\s*(?:(?:Mon|Tue|Wed|Thu|Fri|Sat|Sun)[a-z]{0,6}[,. ]*)?(?:\\d{1,2}\\s*[-/ ]\\s*\\w{1,3}\\s*[-/ ]\\s*\\d{2,4}\\s*)?[,|@]?\\s*(?:at\\s+)?(\\d{1,2}):(\\d{2})(?!\\d)(?:\\s?([ap])\\.?m\\b)?").find(one) ?: (if (what == DEP) (Regex("(?i)(?:new Boarding Date)\\s+\\S+\\s+(\\d{1,2}):(\\d{2})").find(one) ?: Regex("(?i)\\bScheduled\\s+(\\d{1,2}):(\\d{2})\\s*Hrs\\s+Departure").find(one)) else null))?.let { m -> val k = m.groupValues[2]; val half = m.groupValues.getOrNull(3).orEmpty().lowercase(); val h = m.groupValues[1].toInt().let { if (half == "p" && it < 12) it + 12 else if (half == "a" && it == 12) 0 else it }.toString(); if (h.toInt() < 24 && k.toInt() < 60) "${h.padStart(2, '0')}:$k" else null }
    /** From and to on a ticket. The slip names three stations without labels: where it was booked from, where you board, and where to. Older tickets label each of them. The code is taken as printed, also when this phone has no name for it. */
    private fun ends(s: String, sure: Int): Pair<String, String>? { if (sure == 0) return null
        if (sure == 2) SLIPPED.find(s)?.let { m -> val at = STOP.findAll(m.groupValues[2]).toList(); val l = at.map { x -> x.groupValues.drop(1).first { it.isNotEmpty() } }; val kinds = l.distinct()
            // A short slip names only two, side by side below "Booked From" and "To".
            if (l.size == 2 && kinds.size == 2 && !Regex("(?i)Boarding").containsMatchIn(m.groupValues[2]) && '\n' !in m.groupValues[2].substring(at[0].range.last, at[1].range.first)) return l[0] to l[1]
            fun times(c: String) = l.count { it == c }
            // Booked from and boarding are mostly the same station and so stand there twice. A long name pushes its cell up, so the order of the lines alone proves nothing.
            if (kinds.size == 2) { val (a, b) = kinds; return if (times(a) != times(b)) (if (times(a) > times(b)) a to b else b to a) else if (m.groupValues[1].equals("Boarding", true)) a to b else null }
            val high = at.isNotEmpty() && at[0].groupValues[1].isNotEmpty() && at.size == 3 && '\n' in m.groupValues[2].substring(at[0].range.last, at[1].range.first) && '\n' !in m.groupValues[2].substring(at[1].range.last, at[2].range.first)
            return if (kinds.size == 3 && l.size == 3 && !high) l[1] to l[2] else null }
        fun of(what: String) = Regex("(?i:\\b$what)\\s*:\\s*[A-Za-z][A-Za-z .&'-]{1,40}?\\s*\\(\\s*([A-Z]{1,5})\\s*\\)").find(s)?.groupValues?.get(1)
        val a = of("Boarding(?:\\s+(?:At|From|Point|Station))?") ?: of("From"); val b = of("Resv\\.?\\s*Up\\s*to") ?: of("Reservation\\s*Up\\s*to") ?: of("To"); return if (a == null || b == null || a == b) null else a to b }
    private fun place(s: String) = stations[s.trim().uppercase()]?.code ?: stations.resolve(s)

    companion object {
        /** Whether [x], just read, is about the ticket [a] that its owner typed in without a PNR. The train and the day have to agree, and no seat may speak against it: two bookings for one train are two tickets. What others pass on never finds one this way. */
        fun same(a: Ticket, x: Ticket): Boolean { if (a.pnr != null || x.train == null || x.date == null || a.train != x.train || a.date != x.date || x.from_ == "forwarded" || x.from_ == "linked") return false
            fun seats(k: Ticket) = k.riders.mapNotNull { it.booked }.filter { it.coach != null && it.no != null }.map { it.coach to it.no }.toSet()
            val p = seats(a); val q = seats(x); return p.isEmpty() || q.isEmpty() || p.any { it in q } }
        private const val CLASSES = "1AC|2AC|3AC|1A|2A|3A|3E|SL|CC|EC|2S|EA|EV|FC|VS|VC"; private const val DEP = "DP|DPRT|Dep(?:arture|arts)?(?:\\.?\\s*Time)?|(?<=, ?)TIME"
        /** A line break can fall inside a date, even inside the year: "12-03-3 0,". */
        private const val DAY = "(\\d{1,2})\\s*[-/. ]\\s*([A-Za-z]{3}|\\d{1,2})\\s*[-/. ]\\s*(\\d{4}|\\d{2}(?![\\d:])|\\d \\d(?=,))"; private const val MON = "(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]{0,6}"
        /** What stands between the words for a day and the day itself. */
        private const val ONDAY = "\\*?\\s*[.:\\-]*\\s*(?:\\d{1,2}:\\d{2}\\s+)?(?:(?:Mon|Tue|Wed|Thu|Fri|Sat|Sun)[a-z]{0,6}[,. ]*)?$DAY"
        private val LABELLED = Regex("(?i)(?:Date Of Boarding|Boarding Date|Departure|DOJ|\\bDt|Date of Journey|Journey Date|Journey on|Travel Date|Date of Travel|Travell?ing on|दिनांक|பயணத் தேதி|Start Date)$ONDAY")
        /** The part of the slip that names the stations, and a station in it: "CHENNAI EGMORE - MS (CHENNAI)" with its city behind, or "ERODE JN (ED)". A bracket behind another bracket is a city, not a code. A long name can push its code to the next line: "NZM (NEW DELHI)". */
        private val SLIPPED = Regex("(?is)\\b(Booked|Boarding)\\s*From\\b(.{4,700}?)\\bPNR\\b"); private val STOP = Regex("[A-Za-z.]\\s?-\\s?([A-Z]{1,5})(?![A-Za-z]| (?!TO\\b)[A-Z])(?:\\s*\\([^)\\n]*\\))?|(?<!\\)\\s{0,20})\\(([A-Z]{1,5})\\)|(?m:^|(?<=\\s{2}))(?!(?:JN|RD|TRM|CTL|CANT|CANTT|CITY|TOWN|ROAD)\\b)([A-Z]{2,5})\\s?(?=\\([A-Z ]{6,}\\))")
        /** Days that are not the day of the journey. */
        private val OTHER = Regex("(?i)(?:Booking Date|Date(?: & Time)? of Booking|Booked on|Ticket Printing Time|Printed on|(?:Invoice|Order|Transaction|Txn|Payment|Issue|Print)\\s*Date|Issued on|Generated on|Paid on)[^0-9]{0,10}$DAY|(?:\\bFRM|w\\.?e\\.?f\\.?|effective from)\\s*$DAY")
        private val FIGURES = Regex("(?<![\\d/-])\\d{1,2}[-/]\\d{1,2}[-/]\\d{2,4}(?![\\d/-])"); private val CLOCK = Regex("(?<![\\d:])\\d{1,2}:\\d{2}(?![\\d:])")
        /** The other ways to write a day, turned into the railway's own: "5th January 2027", "Jan 5, 2027", "05 Jan '27" and "2027-01-05". */
        internal fun days(s: String) = s.replace(Regex("(?<![\\d-])(20\\d{2})[-/](\\d{2})[-/](\\d{2})(?!\\d)"), "$3-$2-$1").replace(Regex("(?i)(?<!\\d)(\\d{1,2})(?:st|nd|rd|th)?[ ,.-]{0,3}$MON[ ,.-]{0,3}(20\\d{2})(?!\\d)"), "$1-$2-$3")
            .replace(Regex("(?i)(?<!\\d)(\\d{1,2})(?:st|nd|rd|th)?[ ,.-]{0,3}$MON[ ,.-]{0,3}'(\\d{2})(?!\\d)"), "$1-$2-20$3").replace(Regex("(?i)(?<![\\dA-Za-z])(\\d{1,2})$MON(\\d{2})(?![\\dA-Za-z])"), "$1-$2-20$3").replace(Regex("(?i)\\b$MON\\.? (\\d{1,2})(?:st|nd|rd|th)?,? '?(20\\d{2})(?!\\d)"), "$2-$1-$3")
        private const val KIND = "(?i:Exp(?:ress)?|Mail|SF|Superfast|Spl|Special|Passenger|Rajdhani|Shatabdi|Duronto|Tejas|Vande Bharat|Garib Rath|Humsafar|Intercity)"; private const val NAME = "[A-Za-z][A-Za-z .]{2,30}?"
        private val ORIGIN = Regex("(?i)\\b(?:From|Frm)\\s*[:\\-]\\s*([^\\n,;]{2,30})"); private val PAIR = Regex("(?im)(?:^\\W*|\\bfrom\\s+)($NAME)\\s*(?:-|\\bto\\b)\\s*($NAME)(?=\\W*$|\\s+(?:on|for|by|dated|PNR|class)\\b|\\s*[,.;(|])")
        /** Every way a train's number is written. */
        private val NUMBER = Regex("(?:\\bTRN|\\bTrn|(?i:\\bTrain)(?i:\\s*(?:No|Number))?\\.?(?i:\\s*[/&]?\\s*Name)?)\\s*[.:\\-]*\\s*[#(]?(\\d{5})\\b|\\b(\\d{5})\\)?\\s*[-/|:]?\\s*[A-Za-z][A-Za-z .&-]{0,40}?\\b$KIND\\b|\\b(\\d{5})\\s*/\\s*[A-Z]|\\((\\d{5})\\)")
        /** The classes by name, for texts that leave the code out. The longer names come first. */
        private val CALLED = listOf("\\b(?:AC\\s+(?:1st|First)|(?:1st|First)\\s+(?:Class\\s+)?AC)\\b" to "1A", "\\b(?:AC\\s+2[ -]?Tier|2[ -]?Tier\\s+AC|(?:2nd|Second)\\s+AC)\\b" to "2A", "\\b(?:(?:AC\\s+)?3[ -]?Tier\\s+Economy|AC\\s+3\\s+Economy|(?:3rd|Third)\\s+AC\\s+Economy)\\b" to "3E", "\\b(?:AC\\s+3[ -]?Tier|3[ -]?Tier\\s+AC|(?:3rd|Third)\\s+AC)\\b" to "3A", "\\bExec(?:utive)?\\.?\\s+Chair" to "EC", "\\bChair\\s+Car\\b" to "CC", "\\bSecond\\s+Sitting\\b" to "2S", "\\bClass\\s*[.:\\-]*\\s*Sleeper\\b|\\bSleeper\\s+Class\\b" to "SL").map { Regex("(?i)" + it.first) to it.second }
        /** A coach with a number, and perhaps the word for where the berth lies. "SL" and "MS" are left out: here they can be the class and the station. */
        private const val PLACE = "(${Bookings.COACH})\\s*[-,/ ]\\s*(\\d{1,3})\\b(?:\\s*[-,/(]?\\s*(SIDE LOWER|SIDE MIDDLE|SIDE UPPER|LOWER|MIDDLE|UPPER|WINDOW SIDE|WINDOW|AISLE|SLB|SMB|SUB|LB|MB|UB)\\b\\)?)?"
        /** A message of the railway has its own train right behind the PNR. */
        private val TIED = Regex("(?i)^[^0-9]{0,20}(?:\\d{10}|\\d{3}-\\d{7})(?:\\W{0,4}TRN|, ?Train)\\b"); /** Ends of station names that look like a code: "MADURAI JN - MDU". */ private val SHORT = setOf("JN", "RD", "EXP", "TOWN", "CITY", "CANT", "PNR"); /** Classes, quotas and the like that are written in brackets. Some are the codes of stations too. */ private val KINDS = setOf("SL", "CC", "EC", "EA", "EV", "FC", "VS", "VC", "GN", "TQ", "PT", "LD", "SS", "HP", "DF", "FT", "YU", "DP", "HO", "PH", "RE", "RC", "OS", "CK", "LB", "ERS", "WL", "RAC", "CNF")
        private val DATED = Regex("(?i)(?<!\\d)\\d{1,2}-$MON-20\\d{2}|\\b(?:Mon|Tue|Wed|Thu|Fri|Sat|Sun)[a-z]*,? \\d{1,2} [A-Z][a-z]{2}\\b"); private val CODED = Regex("\\(([A-Z]{2,5})\\)|\\b([A-Z]{2,5})\\s*(?:-|to)\\s*([A-Z]{2,5})\\b")
        private val SIGNED = Regex("([A-Za-z][A-Za-z .]{2,40}?)\\s*-\\s*([A-Z]{2,5})(?![A-Za-z])"); private val CODEFIRST = Regex("\\b([A-Z]{2,5})\\s*-\\s*(?=([A-Za-z][A-Za-z .]{2,40}))")
        /** On the ticket itself the number stands below its heading, apart from it. */
        private val SLIP = Regex("(?i)\\bPNR\\b[^0-9]{0,60}([1-9]\\d{9})(?!\\d)")
        private val SURE = Regex("(?i)\\b(?:CNF|Confirmed)\\b\\s*[-:,(|]{0,2}\\s*(?:Coach\\s*:?\\s*)?$PLACE")
        private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
        private val LABEL = Regex("(?i)(?:PNR|पीएनआर|பி\\.?என்\\.?ஆர்\\.?)\\s*(?:No\\.?|Number)?\\s*[.:\\-]*\\s*(\\d{10}|\\d{3}-\\d{7})(?!\\d)"); private val CALL = Regex("(?i)(?:call|dial|phone|ph|mobile|mob|tel|whatsapp|contact|\\+91)\\D{0,12}$")
        private val END = Regex("(?i)\\s*,?\\s*\\b(?:Boarding|Chart|Fare|Your|Url|SC|For|Download|Please)\\b"); private val HEAD = Regex("(?i)(?:DP|Dep|Dep\\.? ?Time|TIME|Arr?)\\s*[.:\\-].*|Boarding\\b.*|[\\d:]+|N\\.?A\\.?|DOJ\\b.*|SC\\b.*")
        private val PIECE = Regex(" *(?:(${Bookings.COACH})((?: \\d{1,3}(?=[ ]|$))+)|((?:[A-Z]{2})?(?:WL|RAC)|RLGN)[ /]*(\\d{1,4})(?= |$)|(CNF|NOSB|CAN)(?= |$))")
        private const val ST = "(?:CNF(?:/${Bookings.COACH}(?:/\\d{1,3}(?:[/ ](?:${Bookings.WORDS})\\b)?)?|/\\d{1,3}\\b)?(?:/(?:[A-Z]{2}|SIDE)\\b)?|RAC(?:/${Bookings.COACH}/\\d{1,3}(?:[/ ](?:${Bookings.WORDS})\\b)?|[/ ]\\d{1,4})(?:/[A-Z]{2}\\b)?|(?:[A-Z]{2})?WL[/ ]\\d{1,4}(?:/(?:[A-Z]{2})?WL[/ ]?\\d{1,4}|/[A-Z]{2}\\b)?|RLGN[/ ]\\d{1,4}|NOSB(?:/{1,2}0/?)?|CAN(?:/MOD)?\\b)"
        private val STATUS = Regex("(?<![A-Z/])$ST", RegexOption.IGNORE_CASE); private val TWO = Regex("(?<![A-Z/])($ST) ($ST)", RegexOption.IGNORE_CASE); private const val WHO = "([A-Za-z][A-Za-z0-9 .'@-]{0,40}?) +(\\d{1,3}) (?:yrs?\\.? )?(?:M|F|T|O|Male|Female|Transgender|Others?)\\b"
        private val ROW = Regex("(?:(\\d{1,2})[.)]? ?)?$WHO[^0-9]{0,40}? ?($ST)(?: ($ST))?(?: .*)?", RegexOption.IGNORE_CASE); private val NUMBERED = Regex("(?<![^ ])(\\d{1,2})[.)]? $WHO[^0-9]{0,40}? ?($ST)(?: ($ST))?", RegexOption.IGNORE_CASE)
        private val MAIL = Regex("(?:(\\d{1,2})[.)]? )?$WHO (CNF|RAC|(?:[A-Z]{2})?WL)(?: (${Bookings.COACH}|-+|N/?A))? (\\d{1,4})(?: .*)?", RegexOption.IGNORE_CASE)
        /** The classes by their codes. */
        val CODES = setOf("1A", "2A", "3A", "3E", "SL", "CC", "EC", "2S", "EA", "EV", "VS", "FC")
        /** The code of a class, however it is written: "SL", "3AC", "SLEEPER CLASS (SL)", "Sleeper_Class", "Third AC". What is not known stays as it is. */
        fun cls(s: String): String { val x = s.trim().uppercase().replace(Regex("[_\\s]+"), " "); if (x in CODES) return x; if (x.length == 3 && x.endsWith("AC")) return x.dropLast(1); Regex("\\((1A|2A|3A|3E|SL|CC|EC|2S|EA|EV|VS|FC)\\)").find(x)?.let { return it.groupValues[1] }
            return CALLED.firstOrNull { it.first.containsMatchIn(x) }?.second ?: when (x) { "SLEEPER" -> "SL"; "SECOND SEATING", "2ND SITTING", "SECOND SITTING (RESERVED)" -> "2S"; "FIRST CLASS" -> "FC"; "ANUBHUTI", "ANUBHUTI CLASS" -> "EA"; "EXECUTIVE CLASS" -> "EC"; "AC 3 TIER ECONOMY", "AC 3 ECONOMY", "3 ECONOMY" -> "3E"; else -> x } }
        /**
         * Puts right what a machine typically misreads in a picture of a ticket: S and 5, B and 8, O and 0, I and 1. Only inside a status, where a coach always
         * starts with a letter and a berth is always a number, so there is no doubt what was printed.
         */
        fun mend(raw: String): String { val s = raw.lines().joinToString("\n") { if (STANDS.containsMatchIn(it)) line(it) else it }; val c = CALLED.firstOrNull { it.first.containsMatchIn(s) }?.second ?: Regex("\\((1A|2A|3A|3E|SL|CC|EC|2S)\\)").find(s)?.groupValues?.get(1)
            fun digits(x: String) = x.map { when (it) { 'O', 'o', 'Q', 'D' -> '0'; 'I', 'l', 'i', '|', '!' -> '1'; 'S', 's' -> '5'; 'B' -> '8'; else -> it } }.joinToString("")
            return Regex("\\b(CNF|RAC) ?/ ?([A-Z58]{1,2}?)([0-9OQIl|!]{1,2}) ?/ ?([0-9OQDIlSB|!]{1,3})(?= ?/| ?$|\\s)", RegexOption.MULTILINE).replace(s) { m -> val (st, l, n, b) = m.destructured
                val letter = when (l) { "5" -> if (c == "SL") "S" else null; "8" -> if (c == "3A" || c == "3E") "B" else null; else -> l.takeIf { it.all(Char::isLetter) } }; val no = digits(b).toIntOrNull(); if (letter == null || no == null) m.value else "$st/$letter${digits(n)}/$no" } }
        private val STANDS = Regex("\\b(?:CNF|RAC|(?:[A-Z]{2})?WL[Il1]?|CAN)\\b\\s*[/\\\\]\\s*\\w")
        /** One passenger's line in a picture: strokes of the table that were taken for signs, words that ran together, and letters where only a number can stand. */
        private fun line(s: String) = s.replace(Regex("(?<=[A-Z0-9])\\\\(?=[A-Z0-9])"), "/").replace(Regex("[_~=|\\\\\u2014\u2013\u201c\u201d\"]"), " ").replace(Regex("(?<= )-+ *(?=(?:CNF|RAC|(?:[A-Z]{2})?WL|CAN)\\b)"), " ")
            .replace(Regex("\\b(SIDE)(LOWER|UPPER|MIDDLE)\\b"), "$1 $2").replace("WINDOWSIDE", "WINDOW SIDE").replace(Regex("\\bWL[Il1]/(?=\\d)"), "WL/").replace("NOCHOICE", "NO CHOICE").replace(Regex("(?i)(?<=[ .'])(\\d{1,3})(?:[)\\].,;]+ *)?(?=(?:M|F|T|Male|Female|Transgender)(?:VEG|NON|\\b))"), "$1 ").replace(Regex("\\b(Male|Female)(?=VEG|NON)"), "$1 ").replace(Regex("\\) +(?=\\d{1,3} )"), " ")
            .replace(Regex("\\bCNF ?/ ?([A-Z])([SBZG])(?= ?/ ?\\w)")) { m -> val (a, b) = m.destructured; if (a + b == "AB" || a + b == "HB") m.value else "CNF/$a" + mapOf("S" to 5, "B" to 8, "Z" to 2, "G" to 6)[b] }
            .replace(Regex("\\b(RAC|(?:[A-Z]{2})?WL) ?/ ?([0-9SO]{1,4})[.,&]?(?= |$)")) { m -> val (a, n) = m.destructured; "$a/" + n.replace('S', '5').replace('O', '0') }
        /** Odd spaces, dashes and digits of other scripts, and the marks a messenger adds, so that only the words are left. */
        fun clean(raw: String): String { val b = StringBuilder(raw.length); val far = StringBuilder(raw.length); var at = 0
            // Some programs that make PDFs hide plain letters in a part of the alphabet that belongs to nobody, or write two letters as one sign.
            while (at < raw.length) { val c = raw[at]; if (c == '\uDB80' && at + 1 < raw.length && raw[at + 1] in '\uDC20'..'\uDC7E') { far.append((raw[at + 1] - '\uDC00').toChar()); at += 2; continue }; when (c) { '\ufb00' -> far.append("ff"); '\ufb01' -> far.append("fi"); '\ufb02' -> far.append("fl"); '\ufb03' -> far.append("ffi"); '\ufb04' -> far.append("ffl"); else -> far.append(c) }; at++ }
            for (c in far) when { c in '\ue000'..'\uf8ff' -> b.append(' '); c == '*' || c in '\u200b'..'\u200f' || c == '\u2060' || c == '\ufeff' || c == '\u00ad' || c == '\ufe0f' -> {}; c == '\u2018' || c == '\u2019' -> b.append('\''); c in ARROWS -> b.append(" to "); c == '\u00a0' || c == '\u202f' || c == '\u2009' || c == '\t' -> b.append(' '); c in '\u2010'..'\u2015' || c == '\u2212' -> b.append('-'); c > '\u007f' && Character.isDigit(c) -> b.append(Character.digit(c, 10)); else -> b.append(c) }; return b.toString().replace(Regex("(?m)^\\s*>\\s*"), "").replace(STAMP, "").let(::whole) }
        private val TWICE = Regex("(?i)(?<![A-Z/])(CNF|RAC|(?:[A-Z]{2})?WL)\\s*/\\s*(?=(?:CNF|RAC)\\s*/\\s*${Bookings.COACH}\\s*/)"); private val TORN = Regex("(?i)(?<![A-Z/])(CNF|RAC|(?:[A-Z]{2})?WL)\\s*/\\s*(?:(${Bookings.COACH})\\s*/\\s*)?(\\d{1,3})(?!\\d)(?:\\s*/\\s*(SIDE\\s+LOWER|SIDE\\s+MIDDLE|SIDE\\s+UPPER|WINDOW\\s+SIDE|NO\\s+CHOICE|(?:${Bookings.WORDS}))(?![A-Z]))?")
        /** In a narrow column one status is broken over several lines: "CNF", "/S2", "/34", "/MIDDLE". Some agents write both statuses before one place: "CNF/CNF/ A1/ 7/ LB". */
        private fun whole(s: String) = s.replace(TWICE, "$1 ").replace(TORN) { m -> val (a, c, n, w) = m.destructured; a + (if (c.isEmpty()) "" else "/$c") + "/$n" + (if (w.isEmpty()) "" else "/" + w.replace(Regex("\\s+"), " ")) }
        private const val ARROWS = "\u2192\u2794\u279c\u279d\u279e\u21d2\u27f6\u27a1\u21e8"
        /** What a messenger puts before each message when several are copied at once: "[27/12, 10:15 am] Name: ". */
        private val STAMP = Regex("(?im)^ *\\[(?:\\d{1,2}/\\d{1,2}(?:/\\d{2,4})?,? \\d{1,2}:\\d{2}(?::\\d{2})?(?: ?[ap]\\.?m\\.?)?|\\d{1,2}:\\d{2}(?::\\d{2})?(?: ?[ap]\\.?m\\.?)?, \\d{1,2}/\\d{1,2}(?:/\\d{2,4})?)\\] [^:\\n]{1,40}: ?")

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
            // Nobody goes back from a berth of their own to the queue. So a paper that shows one was printed after the check that still said waiting.
            fun later(r: Rider, o: Rider?): Rider = if (stale && o?.booked?.let { it.stand == Stand.SURE && it.seated } == true && r.booked?.stand in setOf(Stand.WAITING, Stand.SHARED)) o else r
            var l = win.riders.mapIndexed { i, x -> twin(i, x).let { o -> val r = later(x, o); r.copy(name = r.name ?: o?.name, age = r.age ?: o?.age, booking = r.booking ?: o?.booking, nth = r.nth ?: o?.nth).placed(o) } }
            // Somebody who was on the ticket and is missing from the chart message is not shown with the old seat.
            if (win.chart != null && l.isNotEmpty() && l.all { it.nth != null }) l = (l + lose.riders.filter { o -> o.nth != null && l.none { it.nth == o.nth } }.map { Rider(it.name, it.age, it.booking, "?", nth = it.nth) }).sortedBy { it.nth }
            // A message that could not be turned into facts, a cancellation above all, changes nothing about the journey itself.
            val vague = a.said != null && a.riders.isEmpty() && !a.moved && b.complete; val some = a.cancelled && a.riders.isEmpty() && b.riders.size > 1 && !b.cancelled; val back = a.stage > 0 && a.riders.any { it.booked?.seated == true }
            val cls = if (stale || vague) b.cls ?: a.cls else a.cls ?: b.cls; val keep = (b.moved && !a.moved && a.chart == null) || stale || vague
            // Whoever holds this phone stays the same person when the list has another order.
            val who = (if (b.me > 0 || a.me == 0) b.mine?.nth else null) ?: a.mine?.nth; val at = who?.let { w -> l.indexOfFirst { it.nth == w } } ?: -1
            return a.copy(id = old.id, train = (if (vague) b.train else null) ?: a.train ?: b.train, trainName = (if (vague) b.trainName else null) ?: a.trainName ?: b.trainName, date = (if (keep) b.date else null) ?: a.date ?: b.date, from = (if (keep) b.from else null) ?: a.from ?: b.from, to = (if (vague) b.to else null) ?: a.to ?: b.to, cls = cls, dep = (if (keep) b.dep else null) ?: a.dep ?: b.dep, arr = (if (vague) b.arr else null) ?: a.arr ?: b.arr,
                riders = l, fare = a.fare ?: b.fare, cancelled = (a.cancelled && !some) || (b.cancelled && !back), pdf = a.pdf ?: b.pdf, checkedAt = a.checkedAt ?: b.checkedAt, checkedBy = a.checkedBy ?: b.checkedBy, chart = if (win.stage > 0) win.chart else a.chart ?: b.chart, note = a.note ?: b.note,
                me = if (at >= 0) at else maxOf(a.me, b.me), was = a.was ?: b.was ?: b.cls.takeIf { cls != null && it != null && it != cls }, said = a.said ?: b.said, saidAt = a.saidAt ?: b.saidAt, saidBy = if (a.said != null) a.saidBy else b.saidBy, doubt = a.doubt || some || (b.doubt && a.stage == 0), moved = a.moved || b.moved, hush = a.hush || b.hush)
        }
    }
}
