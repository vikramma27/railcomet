package railcomet.core

/**
 * How a booking stands. SURE has its own berth or will get one, SHARED (RAC) may travel but shares a side berth, WAITING has none,
 * FREE travels without a place of its own (a child on a child's fare), GONE is cancelled. OTHER is shown in the railway's own words.
 */
enum class Stand { SURE, SHARED, WAITING, FREE, GONE, OTHER }

/** One passenger's status. [place] is a place in a queue and never a seat; a seat is only what [coach] and [no] say. [word] is the berth word as printed. */
data class Booked(val stand: Stand, val raw: String, val list: String? = null, val place: Int? = null, val coach: String? = null, val no: Int? = null, val word: String? = null) {
    val seated get() = coach != null && no != null
    val title: String get() = when (stand) {
        Stand.SURE -> if (coach == null && no != null) t("Confirmed, number $no", "உறுதி, எண் $no") else t("Confirmed", "உறுதி"); Stand.SHARED -> if (place != null) t("RAC $place", "RAC $place") else "RAC"
        Stand.WAITING -> t("Waiting list", "காத்திருப்பு") + (place?.let { " $it" } ?: ""); Stand.FREE -> t("No berth of its own", "தனிப் படுக்கை இல்லை"); Stand.GONE -> t("Cancelled", "ரத்து")
        Stand.OTHER -> when (raw) { "?" -> t("Not in the chart message", "அட்டவணைச் செய்தியில் இல்லை"); "NT" -> t("Marked as not travelled", "பயணிக்கவில்லை எனக் குறிப்பு"); "TDR" -> t("Refund claimed (TDR)", "பணம் திரும்பக் கோரப்பட்டது (TDR)"); "RELEASED" -> t("Moved to another place", "வேறு இடத்துக்கு மாற்றம்"); else -> raw }
    }
    val tone get() = when (stand) { Stand.SURE, Stand.FREE -> Tone.OK; Stand.SHARED, Stand.WAITING -> Tone.LATE; Stand.GONE -> Tone.BAD; Stand.OTHER -> Tone.NONE }
    /** The full name of the waiting list, where the railway itself explains the letters. */
    val listName: String? get() = when (list) {
        "GNWL" -> t("general waiting list", "பொதுக் காத்திருப்புப் பட்டியல்"); "RLWL", "RLGN" -> t("remote location waiting list", "இடை நிலையக் காத்திருப்புப் பட்டியல்"); "PQWL" -> t("pooled quota waiting list", "பகிர்வு ஒதுக்கீட்டுக் காத்திருப்புப் பட்டியல்")
        "RSWL" -> t("roadside station waiting list", "சிறு நிலையக் காத்திருப்புப் பட்டியல்"); "TQWL", "CKWL" -> t("Tatkal waiting list", "தத்கால் காத்திருப்புப் பட்டியல்"); "DPWL" -> t("duty pass waiting list", "பணி அனுமதிக் காத்திருப்புப் பட்டியல்"); null, "WL" -> null; else -> t("waiting list ($list)", "காத்திருப்புப் பட்டியல் ($list)")
    }
}

/** Reads one status as IRCTC, the chart, the PNR page and the messages write it. Every form is listed in docs/coaches.md. What is not known stays as printed. */
object Bookings {
    /** "S5", "HA1", and in a double-decker "C11U" and "C11L" for its two floors. */
    const val COACH = "(?:C\\d{1,2}[UL]|[A-Z]{1,3}\\d{1,2})"
    const val WORDS = "SIDE LOWER|SIDE MIDDLE|SIDE UPPER|LOWER|MIDDLE|UPPER|WINDOW SIDE|WINDOW|NO CHOICE|AISLE|SLB|SMB|SUB|LB|MB|UB|SL|SM|SU|WS|MS|AS|NC|CB|CP"
    private const val QUOTA = "(?:/[A-Z]{2,4})?"; private const val YES = "(?:CNF|CONFIRMED|CONFIRM|CONF)"
    private val gone = Regex("(?:CAN|CANCELLED|CANCELED|CNCL|WEBCAN|WEBCANRF)(?:[ /].*)?"); private val free = Regex("NOSB\\b.*"); private val pair = Regex("[A-Z]*(?:WL|RAC)[/ ]?\\d+[/ ]+([A-Z]*(?:WL|RAC)[/ ]?\\d+)")
    private val racSeat = Regex("(?:RAC|RC|R)[/ ,-]+($COACH)[/ ,.-]+(\\d{1,3})(?:[/ ,-]*($WORDS)(?: BERTH| SEAT)?)?$QUOTA"); private val rac = Regex("RAC[/ ,:#-]*(\\d{1,4})?$QUOTA"); private val wait = Regex("((?:[A-Z]{2})?W/?L|RLGN)[/ ,:#-]*(\\d{1,4})?$QUOTA")
    private val seat = Regex("$YES[/ ,-]*($COACH)[/ ,-]+(\\d{1,3})(?:[/ ,-]*($WORDS)(?: BERTH| SEAT)?)?$QUOTA"); private val coach = Regex("$YES[/ ,-]*($COACH)/?"); private val yes = Regex("$YES$QUOTA(?:[/ ]*0+/?)?(?: ?\\(.*\\))?")
    // "CNF 23": the number alone, with the coach in a field of its own or not at all. "CNF 23 S4" turns the two round.
    private val number = Regex("$YES[/ ,#-]+(\\d{1,3})(?:[/ ,-]*($WORDS)(?: BERTH| SEAT)?)?$QUOTA"); private val turned = Regex("$YES[/ ,-]+(\\d{1,3})[/ ,-]+($COACH)")
    private val bare = Regex("($COACH)[ ,./-]+(\\d{1,3})(?:[/ ]?($WORDS))?"); private val only = Regex(COACH)
    private val near = Regex("\\b($COACH)\\W+(?:(?:BERTH|SEAT|NO)\\W+){0,2}(\\d{1,3})\\b(?:\\W*($WORDS)\\b)?")
    private fun real(c: String) = Coaches.classOf(c) != null || Coaches.letters(c) in setOf("HA", "HB", "AB", "EX", "ES")
    fun read(raw: String?): Booked? {
        val s = raw.orEmpty().uppercase().replace(Regex("\\s+"), " ").replace(Regex(" ?/ ?"), "/").replace(Regex("^((?:RAC|[A-Z]{0,2}WL|$YES))/{2,}"), "$1/").replace(Regex("^(?!NOSB)(.*\\d)/+$"), "$1").trim(' ', ',', '.', ';', '|').replace(Regex("^($COACH[ ,/-]+\\d{1,3}.*?)[ ,/-]+$YES$"), "CNF/$1"); if (s.isEmpty() || s == "-" || s == "--" || s == "NULL") return null
        fun num(v: String) = v.toIntOrNull()?.takeIf { it > 0 }
        pair.matchEntire(s)?.let { return read(it.groupValues[1])?.copy(raw = s) }
        if (gone.matches(s)) return Booked(Stand.GONE, s); if (free.matches(s)) return Booked(Stand.FREE, s)
        // "CNF (S5/42)" and "CNF/S5/42 (MIDDLE)" say the same as without the brackets.
        if ('(' in s) s.replace(Regex("[ /]*[()][ /]*"), "/").trim('/').let { f -> if (seat.matches(f) || racSeat.matches(f) || number.matches(f)) return read(f)?.copy(raw = s) }
        racSeat.matchEntire(s)?.let { val (c, n, w) = it.destructured; return Booked(Stand.SHARED, s, "RAC", null, c, num(n), w.ifEmpty { null }) }
        rac.matchEntire(s)?.let { return Booked(Stand.SHARED, s, "RAC", num(it.groupValues[1])) }
        wait.matchEntire(s)?.let { return Booked(Stand.WAITING, s, it.groupValues[1].replace("/", ""), num(it.groupValues[2])) }
        seat.matchEntire(s)?.let { val (c, n, w) = it.destructured; return Booked(Stand.SURE, s, null, null, c, num(n), w.ifEmpty { null }) }
        coach.matchEntire(s)?.let { return Booked(Stand.SURE, s, coach = it.groupValues[1]) }; if (yes.matches(s)) return Booked(Stand.SURE, s)
        number.matchEntire(s)?.let { val (n, w) = it.destructured; return Booked(Stand.SURE, s, null, null, null, num(n), w.ifEmpty { null }) }
        turned.matchEntire(s)?.takeIf { real(it.groupValues[2]) }?.let { return Booked(Stand.SURE, s, null, null, it.groupValues[2], num(it.groupValues[1])) }
        bare.matchEntire(s)?.takeIf { real(it.groupValues[1]) }?.let { val (c, n, w) = it.destructured; return Booked(Stand.SURE, s, null, null, c, num(n), w.ifEmpty { null }) }
        // Still confirmed, only with something between or behind that nobody has listed yet: "CNF S4 23 PT", "CNF/S4/BERTH 23".
        if (Regex("$YES\\b.*").matches(s) && !Regex("WL|RAC|CAN|NOSB|NOT\\b|NO B").containsMatchIn(s)) { near.find(s)?.takeIf { real(it.groupValues[1]) }?.let { val (c, n, w) = it.destructured; return Booked(Stand.SURE, s, null, null, c, num(n), w.ifEmpty { null }) }; if (s.none(Char::isDigit)) return Booked(Stand.SURE, s) }
        if (only.matches(s) && real(s)) return Booked(Stand.SURE, s, coach = s)
        return Booked(Stand.OTHER, s)
    }
    /** What a status means for the journey, in plain words. [all] are the passengers of the same booking. Null when the seat itself says everything. */
    fun means(b: Booked, chart: Boolean?, all: List<Booked>, spot: Spot?): String? = when (b.stand) {
        Stand.SURE -> if (b.no != null) (if (b.coach != null) null else t("The answer names your number, ${b.no}, but not your coach.", "பதிலில் உங்கள் எண் ${b.no} உள்ளது; பெட்டி இல்லை.")) else if (b.coach != null) t("The seat number is not given yet. It comes with the chart.", "இருக்கை எண் இன்னும் தரப்படவில்லை. அட்டவணையுடன் வரும்.") else t("Your coach and seat are not known here yet. At the latest they come with the chart, some hours before the train starts.", "உங்கள் பெட்டியும் இருக்கையும் இங்கு இன்னும் தெரியவில்லை. ரயில் புறப்படச் சில மணி நேரம் முன் அட்டவணையுடன் வந்துவிடும்.")
        Stand.SHARED -> if (b.seated) (if (spot == Spot.SL) t("You may travel. You sit on this side lower berth and share it with one other passenger.", "பயணிக்கலாம். இந்தப் பக்கக் கீழ் படுக்கையில் இன்னொரு பயணியுடன் பகிர்ந்து அமர்வீர்கள்.") else t("You may travel. You share this place with one other passenger.", "பயணிக்கலாம். இந்த இடத்தை இன்னொரு பயணியுடன் பகிர்வீர்கள்.")) + (if (chart == true) t(" If a berth stays empty, the ticket examiner can give it to you.", " காலிப் படுக்கை இருந்தால் பரிசோதகர் தரலாம்.") else t(" If someone cancels, you get a berth of your own.", " யாராவது ரத்து செய்தால் தனிப் படுக்கை கிடைக்கும்."))
            else t("You may travel, with a seat on a shared side lower berth.", "பயணிக்கலாம்; பகிர்ந்த பக்கக் கீழ் படுக்கையில் இருக்கை உண்டு.") + (b.place?.let { t(" $it is your place in the queue, not a seat number.", " $it என்பது வரிசை எண், இருக்கை எண் அல்ல.") } ?: "") + (if (chart == true) t(" Check the PNR for coach and berth.", " பெட்டி, படுக்கை எண்ணுக்கு PNR-ஐச் சரிபார்க்கவும்.") else t(" The chart will say which berth.", " எந்தப் படுக்கை என்பது அட்டவணையில் வரும்."))
        Stand.WAITING -> if (chart != true) (b.listName?.let { t("You have no berth yet. This is the $it.", "இன்னும் படுக்கை இல்லை. இது $it.") } ?: t("You have no berth yet.", "இன்னும் படுக்கை இல்லை.")) + (b.place?.let { t(" $it is your place in the queue, not a seat number.", " $it என்பது வரிசை எண், இருக்கை எண் அல்ல.") } ?: "") + t(" It can change until the chart is made.", " அட்டவணை தயாராகும் வரை மாறலாம்.")
            else if (all.any { it.stand == Stand.SURE || it.stand == Stand.SHARED }) t("On the chart without a berth. Others on this ticket have one. Ask the ticket examiner before you board.", "அட்டவணையில் உள்ளது, ஆனால் படுக்கை இல்லை. இந்த டிக்கெட்டில் மற்றவர்களுக்கு உண்டு. ஏறும் முன் பரிசோதகரைக் கேட்கவும்.")
            else t("The chart is made and no berth was given. You cannot travel in a reserved coach with this. An IRCTC ticket is cancelled and refunded by itself; a counter ticket is not.", "அட்டவணை தயார்; படுக்கை கிடைக்கவில்லை. முன்பதிவுப் பெட்டியில் இதில் பயணிக்க முடியாது. IRCTC டிக்கெட் தானாக ரத்தாகிப் பணம் திரும்பும்; கவுண்டர் டிக்கெட் அப்படி ஆகாது.")
        Stand.FREE -> t("A child on a child's fare has no berth of its own and shares with the family. This is final, not a waiting status.", "குழந்தைக் கட்டணத்தில் தனிப் படுக்கை இல்லை; குடும்பத்துடன் பகிர வேண்டும். இதுவே இறுதி நிலை, காத்திருப்பு அல்ல.")
        Stand.GONE -> t("This place was cancelled. The seat on the ticket no longer counts.", "இந்த இடம் ரத்து செய்யப்பட்டது. டிக்கெட்டில் உள்ள இருக்கை இனி செல்லாது.")
        Stand.OTHER -> when (b.raw) { "?" -> t("The railway's last message does not mention this passenger. Check the PNR.", "ரயில்வேயின் கடைசிச் செய்தியில் இந்தப் பயணி இல்லை. PNR-ஐச் சரிபார்க்கவும்."); "NT" -> t("The railway's list says this passenger did not turn up.", "இந்தப் பயணி வரவில்லை என்கிறது ரயில்வே பட்டியல்."); "TDR" -> t("A refund claim was filed for this passenger.", "இந்தப் பயணிக்குப் பணம் திரும்பக் கோரப்பட்டுள்ளது."); "RELEASED" -> t("Another place was given instead of this one. Check the PNR for it.", "இதற்குப் பதில் வேறு இடம் தரப்பட்டுள்ளது. PNR-ஐச் சரிபார்க்கவும்.")
            else -> t("These are the railway's own words. Railcomet does not know what they mean; ask 139.", "இவை ரயில்வேயின் சொற்கள். பொருள் Railcomet-க்குத் தெரியவில்லை; 139-ஐக் கேட்கவும்.") }
    }
}

/** One day of the availability list, in words. "GNWL32/WL12" means that 32 people have joined the list so far and 12 of them still wait, so only the second number counts. */
object Vacancy {
    fun read(raw: String, count: Int? = null): Pair<Tone, String> {
        val s = raw.uppercase().replace(Regex("\\s+"), " ").trim(); val now = s.substringAfterLast('/').trim().ifEmpty { s }
        if (Regex("NOT AVAIL|DEPARTED|CANCEL|NOT RUN|CLOSED|NO ROOM|REGRET|NO MORE|CHART").containsMatchIn(s)) return Tone.BAD to when { "DEPARTED" in s -> t("The train has left", "ரயில் புறப்பட்டுவிட்டது"); "CANCEL" in s -> t("Train cancelled", "ரயில் ரத்து"); "NOT RUN" in s -> t("Does not run", "ஓடாது"); "REGRET" in s || "NO ROOM" in s || "NO MORE" in s -> t("Full, no more bookings", "நிரம்பியது, முன்பதிவு இல்லை"); "CHART" in s -> t("Chart prepared", "அட்டவணை தயார்"); else -> t("Not available", "கிடைக்காது") }
        Regex("(?:CURR?_?)?(?:AVAILABLE|AVBL|AVL)[ _#-]*(\\d+)?#?").matchEntire(now)?.let { m -> val n = m.groupValues[1].toIntOrNull() ?: count; return if (n == 0) Tone.BAD to t("None left", "இடம் இல்லை") else Tone.OK to (n?.let { if (it == 1) t("1 seat", "1 இடம்") else t("$it seats", "$it இடங்கள்") } ?: t("Seats available", "இடம் உண்டு")) }
        val b = Bookings.read(now); return when (b?.stand) { Stand.SHARED, Stand.WAITING -> Tone.LATE to b.title; else -> Tone.NONE to raw.trim() }
    }
}
