package railcomet.core

/** Where a berth or seat is. The names are the railway's own short forms, as they stand on a ticket. */
enum class Spot(val level: Int, val side: Boolean = false, val seat: Boolean = false) {
    LB(0), MB(1), UB(2), SL(0, side = true), SM(1, side = true), SU(2, side = true), WS(0, seat = true), MS(0, seat = true), AS(0, seat = true);
    val word: String get() = when (this) {
        LB -> t("Lower berth", "கீழ் படுக்கை"); MB -> t("Middle berth", "நடு படுக்கை"); UB -> t("Upper berth", "மேல் படுக்கை")
        SL -> t("Side lower berth", "பக்கக் கீழ் படுக்கை"); SM -> t("Side middle berth", "பக்க நடு படுக்கை"); SU -> t("Side upper berth", "பக்க மேல் படுக்கை")
        WS -> t("Window seat", "ஜன்னல் இருக்கை"); MS -> t("Middle seat", "நடு இருக்கை"); AS -> t("Aisle seat", "நடைபாதை இருக்கை")
    }
    companion object {
        private val BERTHS = entries.filter { !it.seat }.toSet()
        /** What a printed word leaves open. "NO CHOICE" on a chair car ticket only means that the seat is not at a window. Null when the word says nothing. */
        fun of(word: String?, seats: Boolean = false): Set<Spot>? = when (word?.trim()?.uppercase()?.replace(Regex("[\\s_-]+"), " ")) {
            "LB", "LOWER", "LOWER BERTH", "LO" -> setOf(LB); "MB", "MIDDLE BERTH", "MI" -> setOf(MB); "UB", "UPPER", "UPPER BERTH", "UP" -> setOf(UB)
            "MIDDLE" -> setOf(if (seats) MS else MB); "SL", "SIDE LOWER", "SIDE LOWER BERTH", "SLB" -> setOf(SL); "SM", "SIDE MIDDLE", "SIDE MIDDLE BERTH", "SMB" -> setOf(SM); "SU", "SIDE UPPER", "SIDE UPPER BERTH", "SUB" -> setOf(SU)
            "WS", "W", "WINDOW", "WINDOW SIDE", "WINDOW SEAT" -> setOf(WS); "MS", "MIDDLE SEAT" -> setOf(MS); "AS", "AISLE", "AISLE SIDE", "AISLE SEAT" -> setOf(AS); "NC", "NO CHOICE" -> if (seats) setOf(MS, AS) else BERTHS
            else -> null
        }
    }
}
/** One place in a coach. [bay] counts from 0. [wall] is the bench of a bay (0, 1, and 2 for the side), or for seats the side of the aisle (0 or 1). */
data class Berth(val no: Int, val spot: Spot?, val bay: Int, val wall: Int = 0)
/** The inside of a coach as its numbers tell it: open bays, closed cabins or rows of seats, counted from number 1. Which way the coach stands in the train is never known. */
class Coach(val cls: String, val sleeps: Boolean, val bays: List<List<Berth>>, /** Letters of cabins, or the deck of each row. */ val names: List<String> = emptyList()) {
    val size = bays.sumOf { it.size }
    val berths get() = bays.asSequence().flatten()
    fun find(no: Int?) = berths.firstOrNull { it.no == no }
    fun with(no: Int?) = bays.firstOrNull { b -> b.any { it.no == no } }
    val cabins get() = sleeps && names.isNotEmpty()
}
/**
 * All that can be said about one number. [types] are the coach types it fits, the likeliest first; empty when no plan is published or the ticket contradicts
 * every plan. [spot] is only set when the ticket prints it or every type agrees.
 */
class Seat(val no: Int, val spot: Spot?, val types: List<Coach>) {
    private val bay = types.map { c -> c.with(no) }.distinct()
    /** All types look the same around this number. */
    val sure = bay.size == 1
    /** Everything the number can still be, when the types differ. */
    val may: Set<Spot> = types.mapNotNull { it.find(no)?.spot }.toSet()
    /** The plan to draw. None when the types differ about the place itself, since then a drawing would be a guess. In a chair car the same row is enough. */
    val draw: Coach? = types.firstOrNull()?.takeIf { c -> if (c.sleeps) spot != null && may.size == 1 else spot != null || bay.map { l -> l!!.map { it.no } }.distinct().size == 1 }
    /** Where a neighbour is, as far as all types agree. */
    fun agreed(n: Int): Spot? = types.map { it.find(n)?.spot }.distinct().singleOrNull()
    /** The bay, cabin or row, counted from number 1, and the letter of a cabin, as far as all types agree. */
    val part: Int? = types.mapNotNull { it.find(no)?.bay }.distinct().singleOrNull()
    val cabin: String? = types.map { c -> c.names.takeIf { c.cabins }?.getOrNull(c.find(no)!!.bay) }.distinct().singleOrNull()
    /** The place in words, or null when nothing certain can be said. */
    val words: String? get() = spot?.word ?: if (may.isNotEmpty() && may.all { it.seat && it != Spot.WS }) t("Not at a window", "ஜன்னல் அருகில் இல்லை") else null
}

/**
 * Which numbers lie where, for the coaches in use. Collected in December 2026 from seat drawings, chart answers of IRCTC and printed tickets; docs/coaches.md
 * lists the sources. Older (ICF) and newer (LHB) coaches of one class often share a pattern and differ in length, and sometimes they do not agree.
 */
object Coaches {
    private val P8 = listOf(Spot.LB, Spot.MB, Spot.UB, Spot.LB, Spot.MB, Spot.UB, Spot.SL, Spot.SU); private val P9 = P8.take(7) + Spot.SM + Spot.SU
    private val P6 = listOf(Spot.LB, Spot.UB, Spot.LB, Spot.UB, Spot.SL, Spot.SU); private val P4 = P6.take(4); private val P2 = P6.take(2); private val SHORT = P2 + Spot.SL + Spot.SU
    private fun beds(cls: String, vararg parts: Pair<Int, List<Spot>>, names: List<String> = emptyList()): Coach { var no = 0
        val bays = parts.flatMap { (n, p) -> List(n) { p } }.mapIndexed { i, p -> var bench = -1; p.map { s -> if (s.side) bench = 2 else if (s.level == 0) bench++; Berth(++no, s, i, bench) } }; return Coach(cls, true, bays, names) }
    private fun cabins(cls: String, vararg size: Int) = beds(cls, *size.map { 1 to if (it == 4) P4 else P2 }.toTypedArray(), names = size.indices.map { "${'A' + it}" })
    /** "WMA|AW" is one row: window, middle, aisle, then across the aisle another aisle seat and a window. */
    private fun rows(cls: String, vararg parts: Pair<Int, String>, names: List<String> = emptyList()): Coach { var no = 0
        val l = parts.flatMap { (n, p) -> List(n) { p } }.mapIndexed { i, p -> p.split('|').flatMapIndexed { side, half -> half.map { c -> Berth(++no, when (c) { 'W' -> Spot.WS; 'M' -> Spot.MS; else -> Spot.AS }, i, side) } } }; return Coach(cls, false, l, names) }

    private val SLEEPER = listOf(beds("SL", 10 to P8), beds("SL", 9 to P8)); private val THREE = listOf(beds("3A", 9 to P8), beds("3A", 8 to P8)); private val ECONOMY = listOf(beds("3E", 10 to P8), beds("3E", 10 to P8, 1 to P8.take(3)))
    /** The old Garib Rath has a middle berth at the side, the new one has not. */
    private val GARIB = listOf(beds("3A", 9 to P9), beds("3A", 8 to P9, 1 to P8.take(6)), beds("3A", 10 to P8))
    private val TWO = listOf(beds("2A", 9 to P6), beds("2A", 8 to P6, 1 to SHORT), beds("2A", 7 to P6, 1 to SHORT)); private val FIRST = listOf(cabins("1A", 4, 2, 4, 2, 2, 4, 2, 4), cabins("1A", 4, 4, 2, 2, 2, 4, 4), cabins("1A", 4, 4, 2, 2, 2, 4))
    private val HA1 = listOf(cabins("1A", 4, 2, 4), cabins("1A", 4, 4, 2)); private val HA2 = listOf(beds("2A", 4 to P6, 1 to P4), beds("2A", 3 to P6, 1 to P2)); private val HB1 = listOf(cabins("1A", 4, 4, 2)); private val HB3 = listOf(beds("3A", 3 to P8, 1 to P8.take(6)))
    private val AB2 = listOf(beds("2A", 4 to P6)); private val AB3 = listOf(beds("3A", 4 to P8)); private val OLDFIRST = listOf(cabins("FC", 4, 4, 2, 2, 2, 4, 4))
    private val CHAIR = listOf(rows("CC", 1 to "WM|AW", 14 to "WMA|AW", 1 to "WM|AW"), rows("CC", 1 to "WM|AW", 13 to "WMA|AW", 1 to "WM|AW"), rows("CC", 1 to "WA|MW", 13 to "WA|AMW", 1 to "WA|MW"))
    private val VANDE = listOf(rows("CC", 1 to "WA|AW", 14 to "WMA|AW", 1 to "WA|AW"), rows("CC", 1 to "WA|AW", 8 to "WMA|AW")); private val GARIBCHAIR = listOf(rows("CC", 17 to "WMA|AMW"))
    private val DECKER = listOf(rows("CC", 1 to "WA|AW", 1 to "W|W", 1 to "W|AMW", 8 to "WA|AMW", 1 to "W|AMW", 1 to "W|W", 1 to "WA|AW", 2 to "WA|AMW", 10 to "WMA|AW", names = List(2) { "M" } + List(10) { "L" } + List(4) { "M" } + List(10) { "U" }))
    private val EXEC = listOf(rows("EC", 14 to "WA|AW"), rows("EC", 13 to "WA|AW"), rows("EC", 11 to "WA|AW", 1 to "WA|"))
    private val SECOND = listOf(rows("2S", 18 to "WMA|AMW"), rows("2S", 17 to "WMA|AMW"), rows("2S", 1 to "WM|AMW", 16 to "WMA|AMW", 1 to "WMA|MW"))

    fun letters(coach: String?) = coach?.trim()?.uppercase()?.takeWhile { it.isLetter() }?.ifEmpty { null }
    /** The class of a coach by its letters. It counts more than the class on the ticket, because the railway sometimes moves people up a class. */
    fun classOf(coach: String?): String? = when (letters(coach)) {
        "S", "SE" -> "SL"; "B", "G", "BE" -> "3A"; "M" -> "3E"; "A", "AE" -> "2A"; "H" -> "1A"; "F", "FC" -> "FC"; "C", "J", "CE" -> "CC"; "D" -> "2S"; "E" -> "EC"; "K", "EA" -> "EA"; "EV" -> "EV"; "DV" -> "VS"; else -> null
    }
    /** Coaches nobody can book a number in. */
    fun open(coach: String?) = letters(coach) in setOf("GS", "GEN", "UR", "UN", "DL", "SLR", "GN")
    private fun composite(cls: String?, a: Pair<String, List<Coach>>, b: Pair<String, List<Coach>>) = when (cls) { a.first -> a.second; b.first -> b.second; else -> emptyList() }
    /** The coach types a coach can be of, the likeliest first. [name] is the train's name, which tells a few special trains apart. */
    fun types(train: String?, name: String?, cls: String?, coach: String?): List<Coach> {
        val l = letters(coach); val n = name.orEmpty().lowercase(); if (open(coach)) return emptyList(); val c = classOf(coach) ?: cls ?: return emptyList(); val vande = "vande bharat" in n || "vandebharat" in n
        // Nobody has published how the berths of the Vande Bharat sleeper trains are numbered.
        if (train in setOf("27575", "27576", "27651", "27652") || (vande && c in setOf("1A", "2A", "3A", "3E", "SL"))) return emptyList()
        return when (l) { "HA" -> composite(cls, "1A" to HA1, "2A" to HA2); "HB" -> composite(cls, "1A" to HB1, "3A" to HB3); "AB" -> composite(cls, "2A" to AB2, "3A" to AB3); "G" -> GARIB; "J" -> GARIBCHAIR
            else -> when (c) { "SL" -> SLEEPER; "3A" -> if ("garib" in n) GARIB else THREE; "3E" -> ECONOMY; "2A" -> TWO; "1A" -> FIRST; "FC" -> OLDFIRST
                "CC" -> if (vande) VANDE else if (coach?.trim()?.uppercase()?.matches(Regex("C\\d{1,2}[UL]")) == true || Regex("double ?deck").containsMatchIn(n) || train in setOf("22625", "22626")) DECKER else if ("garib" in n) GARIBCHAIR else CHAIR
                "EC", "EA" -> EXEC; "2S" -> if (Regex("jan ?shata").containsMatchIn(n)) emptyList() else SECOND; else -> emptyList() } }
    }
    /** Where number [no] is. [word] is the berth word printed on the ticket or chart; it wins over every plan. */
    fun seat(train: String?, name: String?, cls: String?, coach: String?, no: Int?, word: String? = null): Seat? {
        if (no == null || no < 1 || open(coach)) return null; var l = types(train, name, cls, coach); val c = classOf(coach) ?: cls
        // Only the double-decker has chairs with numbers this high.
        if (c == "CC" && l === CHAIR && no > 78) l = DECKER
        val fits = l.mapNotNull { k -> k.find(no)?.let { k to it } }; val said = Spot.of(word, seats = c in setOf("CC", "2S", "EC", "EA", "EV", "VS")); val left = if (said == null) fits else fits.filter { it.second.spot in said }
        return Seat(no, said?.singleOrNull() ?: left.map { it.second.spot }.distinct().singleOrNull(), left.map { it.first })
    }
}
