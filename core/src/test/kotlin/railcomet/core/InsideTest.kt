package railcomet.core

import org.junit.Assert.*
import org.junit.Test

/** The picture of a coach for every mix of class, coach, number, berth word and status. It shows the right coach and place, or says what is missing. It never guesses. */
class InsideTest {
    private val lying = setOf("SL", "3A", "3E", "2A", "1A", "FC")
    private val classes = listOf(null, "SL", "3A", "3E", "2A", "1A", "FC", "CC", "EC", "EA", "2S", "EV", "VS", "??")
    private val coaches = listOf(null, "S1", "SE1", "B2", "BE1", "G3", "M1", "A1", "AE1", "H1", "HA1", "HB1", "AB1", "F1", "FC1", "C5", "CE1", "J1", "D4", "E1", "K1", "EA1", "EV1", "DV1", "GS", "GEN", "UR1", "X9", "ES1")
    private val words = listOf(null, "LB", "MIDDLE", "UPPER", "SIDE LOWER", "SM", "SU", "SIDE UPPER", "WINDOW SIDE", "WS", "MS", "AISLE", "NO CHOICE", "CB", "huh")
    private val trains = listOf<Pair<String?, String?>>(null to null, "12637" to "PANDIAN EXP", "12206" to "GARIB RATH EXP", "20627" to "VANDE BHARAT EXP", "22625" to "DOUBLE DECKER", "12083" to "JAN SHATABDI", "27575" to null)

    @Test fun everyClassCoachNumberAndWord() { var lit = 0; var said = 0
        for ((no, name) in trains) for (cls in classes) for (coach in coaches) for (n in listOf(null, 1, 2, 5, 7, 8, 23, 24, 45, 46, 54, 64, 72, 73, 78, 80, 81, 83, 102, 108, 120, 121, 999)) for (w in words) {
            val k = Ticket("t", train = no, trainName = name, cls = cls, riders = listOf(Rider(current = "CNF", coach = coach, berth = n?.toString(), spot = w)), importedAt = "2026-12-28T10:00:00Z"); val i = Inside.of(k); val at = "$no $cls $coach $n $w"; val real = Coaches.classOf(coach) ?: cls
            if (i.no != null) { lit++; assertEquals(at, n, i.no); assertNotNull(at, i.coach); val b = i.coach!!.find(n); assertNotNull("$at: a lit place has to exist", b); assertEquals(at, Gap.NONE, i.gap); assertNotNull("$at: a place needs its coach", coach)
                Spot.of(w, seats = real in setOf("CC", "2S", "EC", "EA", "EV", "VS"))?.let { assertTrue("$at is drawn as ${b!!.spot}", b!!.spot in it) } }
            else { said++; assertNotEquals(at, Gap.NONE, i.gap); assertNotNull("$at: what is missing has to be said", i.say) }
            // Berths for those who lie, chairs for those who sit, and nothing at all when nobody knows.
            i.coach?.let { c -> assertNotNull(at, real); assertEquals("$at: berths or chairs", real in lying || Coaches.letters(coach) in setOf("HA", "HB", "AB"), c.sleeps) }
            if (coach == null && (cls == null || cls == "??")) assertNull("$at: an unknown class has no picture", i.coach)
            if (Coaches.open(coach)) { assertNull(at, i.coach); assertEquals(at, Gap.UNRESERVED, i.gap) } }
        assertTrue("$lit places lit, $said explained", lit > 10_000 && said > 10_000) }

    /** Every kind of status, with every class: only a confirmed or shared place is ever lit. */
    @Test fun everyStatus() { val seatless = mapOf("CNF" to Gap.NO_NUMBER, "CNF/GN" to Gap.NO_NUMBER, "Confirmed (No Berth yet)" to Gap.NO_NUMBER, "RAC 5" to Gap.WAITING, "RAC" to Gap.WAITING, "GNWL 12" to Gap.WAITING, "RLWL/4" to Gap.WAITING, "PQWL 7" to Gap.WAITING, "RSWL 1" to Gap.WAITING, "RQWL 19" to Gap.WAITING, "TQWL 3" to Gap.WAITING, "CKWL 9" to Gap.WAITING, "DPWL 2" to Gap.WAITING, "GNWL 12/WL 4" to Gap.WAITING, "GNWL 12/RAC 4" to Gap.WAITING, "NOSB" to Gap.WAITING, "CAN" to Gap.CANCELLED, "CAN/MOD" to Gap.CANCELLED, "NT" to Gap.NO_DETAILS, "TDR" to Gap.NO_DETAILS, "RELEASED" to Gap.NO_DETAILS, "?" to Gap.NO_DETAILS, "SOMETHING NEW" to Gap.NO_DETAILS)
        for (cls in classes) for ((s, gap) in seatless) { val i = Inside.of(Ticket("t", cls = cls, riders = listOf(Rider(current = s)), importedAt = "2026-12-28T10:00:00Z")); assertNull("$cls $s", i.no); assertEquals("$cls $s", gap, i.gap); if (cls != null) i.coach?.let { assertEquals("$cls $s", cls in lying, it.sleeps) } else assertNull(i.coach) }
        for (s in listOf("CNF/S1/40/SIDE UPPER", "CNF /S1/40/SIDE UPPER", "CNFS1/40SU", "CNF S1 40", "CNF,S1,40", "CNF - S1 - 40 - SU", "CNF (S1/40)", "CNF/S1/40 (SIDE UPPER)", "Confirmed/S1/40/SU/GN", "S1/40", "S1,40", "S1 40 SIDE UPPER")) for (cls in listOf(null, "SL")) { val i = Inside.of(Ticket("t", cls = cls, riders = listOf(Rider(booking = s)), importedAt = "2026-12-28T10:00:00Z")); assertEquals(s, 40, i.no); assertEquals(s, Spot.SU, i.coach!!.find(40)!!.spot) }
        for (s in listOf("RAC/S6/47", "RAC/S6/47/SIDE LOWER", "RAC S6 47", "RC/S6/47")) { val i = Inside.of(Ticket("t", cls = "SL", riders = listOf(Rider(current = s)), importedAt = "2026-12-28T10:00:00Z")); assertEquals(s, 47, i.no); assertEquals(s, Spot.SL, i.coach!!.find(47)!!.spot) } }

    /** What was booked against what the last check says. */
    @Test fun bookedAndNow() {
        fun of(then: String?, now: String?, coach: String? = null, no: String? = null) = Rider(booking = then, current = now, coach = coach, berth = no).booked?.let { if (it.seated) "${it.coach} ${it.no}" else if (it.coach != null) "${it.coach} ?" else it.stand.name }
        assertEquals("S1 40", of("CNF/S1/40/SU", "CNF")); assertEquals("S1 40", of("CNF/S1/40/SU", null)); assertEquals("S1 40", of("CNF/S1/40/SU", "CNF", "S1")); assertEquals("S1 40", of("CNF/S1/40/SU", "CNF/S1"))
        assertEquals("a new place wins", "S3 12", of("CNF/S1/40/SU", "CNF/S3/12")); assertEquals("S3 12", of("CNF/S1/40/SU", "CNF", "S3", "12")); assertEquals("another coach without a number is not mixed with the old number", "S3 ?", of("CNF/S1/40/SU", "CNF", "S3")); assertEquals("B2 5", of("CNF/S1/40/SU", "CNF/B2/5"))
        assertEquals("S6 47", of("RAC 5", "CNF", "S6", "47")); assertEquals("S6 47", of("RAC/S6/47", "RAC")); assertEquals("SURE", of("RAC/S6/47", "CNF")); assertEquals("WAITING", of("CNF/S1/40/SU", "WL 3")); assertEquals("GONE", of("CNF/S1/40/SU", "CAN")); assertEquals("SURE", of("WL 12", "CNF")); assertNull(of(null, null))
    }

    /** A family of mixed fates: each has a status of their own, and the picture follows whoever holds the phone. */
    @Test fun aMixedFamily() { val k = Ticket("t", cls = "SL", riders = listOf(Rider("A", current = "WL 3"), Rider("B", current = "CNF/S1/40/SU"), Rider("C", current = "CNF/S1/39/SL"), Rider("D", current = "CNF/S2/1/LB"), Rider("E", current = "CAN")), importedAt = "2026-12-28T10:00:00Z")
        assertEquals(40, Inside.of(k.copy(me = 1)).no); assertEquals(setOf(39), k.copy(me = 1).near); assertEquals(1, Inside.of(k.copy(me = 3)).no); assertEquals(emptySet<Int>(), k.copy(me = 3).near); assertEquals("without a place of your own, the family's", 40, Inside.of(k).no)
        val gone = Inside.of(k.copy(cancelled = true)); assertNull(gone.coach); assertEquals(Gap.CANCELLED, gone.gap)
        // Moved up by the railway: the coach counts, not the class that was paid for.
        val up = Inside.of(Ticket("t", cls = "SL", riders = listOf(Rider(booking = "CNF/S1/40/SU", current = "CNF/B2/14/MB")), importedAt = "2026-12-28T10:00:00Z")); assertEquals("3A", up.coach!!.cls); assertEquals(14, up.no)
        assertEquals(Gap.NO_DETAILS, Inside.of(Ticket("t", importedAt = "2026-12-28T10:00:00Z")).gap); assertEquals(Gap.ODD_NUMBER, Inside.of(Ticket("t", cls = "SL", riders = listOf(Rider(current = "CNF/S1/99")), importedAt = "2026-12-28T10:00:00Z")).gap); assertEquals(Gap.UNSURE, Inside.of(Ticket("t", cls = "2A", riders = listOf(Rider(current = "CNF/A1/45")), importedAt = "2026-12-28T10:00:00Z")).gap) }
}
