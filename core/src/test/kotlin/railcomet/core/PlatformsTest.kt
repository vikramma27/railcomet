package railcomet.core

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class PlatformsTest {
    private val mon = LocalDate.of(2027, 1, 4); private val now = at("2027-01-04T13:00:00+05:30"); private val book = Source("tag", "Timetable", Label.OFFICIAL); private val rc = Source("railcore", "RailCore", Label.THIRD_PARTY)
    private fun live(p: String?, said: Boolean = false, day: String? = "2027-01-04", ago: Long = 60, state: String = "running", no: String = "12635", c: String = "MS") = Kept(Live(no, null, day, state, 5, stops = listOf(LiveStop(c, platform = p, platformConfirmed = said))), RR, now.minusSeconds(ago).toString())
    private fun board(p: String?, said: Boolean = false, usual: Boolean = false, ago: Long = 60, dep: String? = "2027-01-04T13:20:00+05:30", state: String? = null, no: String = "12635", c: String = "MS") = Kept(Board(c, listOf(BoardRow("99999", platform = "9", platformConfirmed = true), BoardRow(no, schDep = dep, platform = p, platformConfirmed = said, platformUsual = usual, state = state))), rc, now.minusSeconds(ago).toString())
    private fun of(l: Kept<Live>? = null, b: Kept<Board>? = null, x: Train = DAYTRAIN, start: LocalDate = mon, c: String = "MS", t: java.time.Instant = now) = Platforms.of(x, start, c, l, b, t, book)
    private val usual = DAYTRAIN.copy(stops = DAYTRAIN.stops.map { if (it.c == "MS") it.copy(p = "5") else it })

    @Test fun numbersAsServicesWriteThem() {
        for ((s, w) in listOf("2" to "2", " 02 " to "2", "10a" to "10A", "3/4" to "3/4", "3,4" to "3/4", "PF 6" to "6", "Platform No. 7" to "7", "pf#1" to "1", "4/4" to "4")) assertEquals(s, w, Platforms.clean(s))
        for (s in listOf(null, "", "0", "00", "-", "-1", "--", "NA", "TBD", "100", "3/", "Unknown", "1/2/3/4/5", "null")) assertNull("$s", Platforms.clean(s))
    }
    @Test fun whatTheStationAnnouncesCountsMost() {
        assertNull("nobody has said anything", of()); of(live("3"), board("2", said = true, ago = 1500))!!.let { assertEquals("2", it.no); assertEquals(Sure.ANNOUNCED, it.sure); assertEquals(rc, it.source); assertEquals("the other answer is not hidden", "3", it.other); assertEquals("Platform 2 announced", it.words) }
        of(live("2", said = true), board("3"))!!.let { assertEquals("2", it.no); assertEquals(RR, it.source) }
        of(live("3"), board("4", usual = true))!!.let { assertEquals("3", it.no); assertEquals(Sure.EXPECTED, it.sure); assertNull("the usual platform is no contradiction", it.other) }
        assertEquals(Sure.USUAL, of(b = board("4", usual = true))!!.sure); assertNull("both say the same", of(live("2"), board("2", said = true))!!.other)
        of(x = usual)!!.let { assertEquals("5", it.no); assertEquals("Platform 5 usual, not announced", it.words); assertEquals(book, it.source) }; assertEquals("anything about today beats the usual one", "3", of(live("3"), x = usual)!!.no)
        assertEquals("Platform 3 or 4 expected", of(live("3/4"))!!.words)
    }
    @Test fun nothingIsShownWhereNothingIsKnown() { for (s in listOf("0", "-", "", null)) { assertNull("$s", of(live(s), board(s))); assertEquals("$s", "5", of(live(s, said = true), board(s, said = true), x = usual)!!.no) }; assertEquals("a gap in one answer is filled by the other", "2", of(live("0"), board("2"))!!.no) }
    @Test fun twoGuessesTheNewerOneOnlyWhenMuchNewer() { assertEquals("3", of(live("3", ago = 60), board("2", ago = 30))!!.no); assertEquals("3", of(live("3", ago = 1700), board("2", ago = 10))!!.no); of(live("3", ago = 3600), board("2", ago = 10))!!.let { assertEquals("2", it.no); assertEquals("3", it.other) } }
    @Test fun anAnnouncementGrowsOld() { of(b = board("2", said = true, ago = 3500))!!.let { assertEquals(Sure.ANNOUNCED, it.sure) }; of(live("3"), board("2", said = true, ago = 3700))!!.let { assertEquals("still the best that is known", "2", it.no); assertEquals("but no longer called announced", Sure.EXPECTED, it.sure) } }
    @Test fun anotherRunIsNotThisTrain() {
        assertNull("tomorrow's report", of(live("3", day = "2027-01-05"))); assertNull("the board shows tomorrow's", of(b = board("3", dep = "2027-01-05T13:20:00+05:30"))); assertNull("another train", of(live("3", no = "12637"))); assertNull("another station", of(b = board("3", c = "TBM"))); assertNull("not a stop", of(live("3", c = "CBE"), c = "CBE"))
        assertNotNull("some boards leave the time out", of(b = board("3", dep = null))); assertNull(of(b = board("3", dep = null), start = mon.plusDays(1)))
        val night = at("2027-01-05T02:00:00+05:30"); fun b(d: String) = Kept(Board("TPJ", listOf(BoardRow("12637", schDep = d, platform = "5", platformConfirmed = true))), rc, night.toString())
        assertEquals("the train of the evening before", "5", of(b = b("2027-01-05T02:35:00+05:30"), x = NIGHT, c = "TPJ", t = night)!!.no); assertNull(of(b = b("2027-01-05T02:35:00+05:30"), x = NIGHT, start = mon.plusDays(1), c = "TPJ", t = night))
    }
    @Test fun aCancelledTrainHasNoPlatform() { assertNull(of(live("3", said = true, state = "cancelled"), board("3", said = true, state = "cancelled"))) }

    private fun tr(no: String, sure: Sure = Sure.ANNOUNCED) = Track(no, sure, rc, now)
    /** Feeds one answer after another and keeps the changes the owner would be told. */
    private fun told(vararg l: Track): List<Pair<String, String>> { var had: Shown? = null; val out = ArrayList<Pair<String, String>>(); for (k in l) { val (n, was) = Platforms.moved(had, k); had = n; if (was != null) out += was to k.no }; return out }
    @Test fun lateChangesAreTold() {
        assertEquals(emptyList<Any>(), told(tr("2"))); assertEquals(emptyList<Any>(), told(tr("2"), tr("2"), tr("2"))); assertEquals(listOf("2" to "3"), told(tr("2"), tr("3"), tr("3")))
        assertEquals("there and back is two changes", listOf("2" to "3", "3" to "2"), told(tr("2"), tr("3"), tr("2"))); assertEquals("expected 3, announced 1", listOf("3" to "1"), told(tr("3", Sure.EXPECTED), tr("1"))); assertEquals("mostly 2, today 1", listOf("2" to "1"), told(tr("2", Sure.USUAL), tr("1")))
        assertEquals("what was expected is announced", emptyList<Any>(), told(tr("3", Sure.EXPECTED), tr("3")))
    }
    /** One journey from three hours before to its departure, looked at every minute. [said] is when the station announces it. */
    private fun asks(said: Int?, change: Int? = null): List<Int> { val due = now.plusSeconds(180 * 60); var had: Shown? = null; var last: Instant? = null; val out = ArrayList<Int>()
        for (m in 180 downTo -10) { val t = due.minusSeconds(m * 60L); val at = Platforms.next(due, t, had, last) ?: continue; if (at.isAfter(t)) continue; out += m; last = t; had = (had ?: Shown()).let { it.copy(tries = it.tries + 1) }; if (said != null && m <= said) had = Platforms.moved(had, tr(if (change != null && m <= change) "4" else "6").copy(at = t)).first }; return out }
    @Test fun theStationIsAskedSeldomAndInTime() {
        assertEquals("nobody ever names it", listOf(120, 95, 75, 60, 45, 30, 20, 10), asks(null)); assertEquals("announced early: only a late change is looked for", listOf(120, 95, 60, 30, 12), asks(100)); assertEquals(listOf(120, 95, 75, 60, 45, 30, 12), asks(50)); assertTrue((0..130).all { asks(it).size <= Platforms.MOST })
        val due = now.plusSeconds(7200 + 600); assertEquals("not yet", due.minusSeconds(7200), Platforms.next(due, now, null, null)); assertEquals("the owner has just looked", due.minusSeconds(95 * 60), Platforms.next(due, due.minusSeconds(7200), null, due.minusSeconds(7300)))
        assertEquals("a phone that was off asks once, not once for each time it missed", listOf(due.minusSeconds(1800), due.minusSeconds(1200)), due.minusSeconds(1500).let { t -> listOf(Platforms.next(due, t, null, null), Platforms.next(due, t, null, t)) }); assertNull("it has left", Platforms.next(due, due.plusSeconds(400), null, null)); assertNull("never more than this", Platforms.next(due, due.minusSeconds(60), Shown(tries = Platforms.MOST), null))
    }
    @Test fun theFirstAnnouncementHasItsOwnWords() {
        val a = AlertEngine(Matcher(TT), STN) { TT.train(it)?.name }.decide(Platforms.event(DAYTRAIN, mon, "MS", null, tr("6"), "Chennai Egmore", now), listOf(Watch("own", WatchType.TRAIN, "12635")), emptyList(), now, Quiet())!!; assertTrue(a.notify); assertEquals("Vaigai Express: platform 6", a.alert.title); assertTrue(a.alert.body, a.alert.body.endsWith("The station has announced it for Chennai Egmore."))
        assertEquals("the count of questions is not lost", 3, Platforms.moved(Shown(tries = 3), tr("6")).first.tries)
    }
    @Test fun aGuessNeverTakesAnAnnouncementBack() { assertEquals(emptyList<Any>(), told(tr("2"), tr("5", Sure.EXPECTED), tr("4", Sure.USUAL), tr("2"))); assertEquals("guesses that change are not news", emptyList<Any>(), told(tr("5", Sure.EXPECTED), tr("4", Sure.EXPECTED), tr("3", Sure.USUAL))); assertEquals("whoever saw the first guess must hear it", listOf("5" to "4"), told(tr("5", Sure.EXPECTED), tr("4", Sure.EXPECTED), tr("4"))); assertEquals(listOf("2" to "5"), told(tr("2"), tr("5", Sure.EXPECTED), tr("5"))) }
    @Test fun anAnnouncementStaysOnTheScreen() {
        val (had, _) = Platforms.moved(null, tr("4")); val soon = now.plusSeconds(600); Platforms.held(had, tr("6", Sure.EXPECTED).copy(at = soon), soon)!!.let { assertEquals("4", it.no); assertEquals(Sure.ANNOUNCED, it.sure); assertEquals("6", it.other); assertEquals("its own age, not the guess's", now, it.at) }
        assertEquals("nothing is heard any more", "4", Platforms.held(had, null, soon)!!.no); assertNull(Platforms.held(had, tr("2", Sure.USUAL), soon)!!.other); assertEquals("a newer announcement counts", "2", Platforms.held(had, tr("2"), soon)!!.no); assertEquals("after an hour it does not hold", "6", Platforms.held(had, tr("6", Sure.EXPECTED), now.plusSeconds(3700))!!.no)
        assertNull(Platforms.held(null, null, now)); assertEquals("only guesses so far", "5", Platforms.held(Platforms.moved(null, tr("3", Sure.EXPECTED)).first, tr("5", Sure.EXPECTED), soon)!!.no)
    }
    @Test fun theChangeAsAnAlert() {
        val eng = AlertEngine(Matcher(TT), STN) { TT.train(it)?.name }; val own = listOf(Watch("own", WatchType.TRAIN, "12635")); val q = Quiet()
        fun e(was: String, k: Track) = Platforms.event(DAYTRAIN, mon, "MS", was, k, "Chennai Egmore", k.at)
        val a = eng.decide(e("3", tr("2")), own, emptyList(), now, q)!!; assertTrue(a.notify); assertEquals("Vaigai Express: now platform 2", a.alert.title); assertTrue(a.alert.body, a.alert.body.endsWith("At Chennai Egmore, not on platform 3 as before.")); assertEquals(rc, a.alert.source)
        assertNull("told once", eng.decide(e("3", tr("2")), own, listOf(a.alert), now, q)); val later = now.plusSeconds(600)
        val b = eng.decide(e("2", tr("4").copy(at = later)), own, listOf(a.alert), later, q)!!; assertTrue(b.notify); assertEquals("the old number does not stay beside the new one", a.alert.notif, b.alert.notif); assertEquals("Vaigai Express: now platform 4", b.alert.title)
        val c = eng.decide(e("4", tr("2").copy(at = later.plusSeconds(60))), own, listOf(b.alert), later.plusSeconds(60), q)!!; assertTrue("back to the first one", c.notify); assertEquals("Vaigai Express: now platform 2", c.alert.title)
        // Boarding at half past midnight: the phone is quiet, but this must be heard. A notice about platforms next week can wait.
        val night = at("2027-01-04T23:50:00+05:30"); assertTrue(Quiet().on); val n = Platforms.event(NIGHT, mon, "VM", "3", tr("1").copy(at = night), "Villupuram", night); assertTrue(eng.decide(n, listOf(Watch("o", WatchType.TRAIN, "12637")), emptyList(), night, q)!!.sound)
        val notice = NoticeParser.event(Kind.PLATFORM, "12637", null, listOf("2027-01-05"), "o", SR, night, night, time = "4"); assertFalse(eng.decide(notice, listOf(Watch("o", WatchType.TRAIN, "12637")), emptyList(), night, q)!!.sound)
        val before = eng.decide(NoticeParser.event(Kind.PLATFORM, "12635", null, listOf("2027-01-04"), "o", SR, now.minusSeconds(900), now, time = "7"), own, emptyList(), now, q)!!.alert; val board = eng.decide(e("3", tr("2")), own, listOf(before), now, q)!!
        assertTrue(board.notify); assertNotEquals("a notice of the week and the board of today are two alerts", before.key, board.alert.key); assertNull(board.alert.conflict)
    }

    private val list = listOf("ENG", "SLRD", "GEN", "S1", "S2", "S3", "B1", "GEN", "LPR")
    @Test fun coachNames() { for ((a, b) in listOf("S05" to "S5", "s-5" to "S5", "S 5" to "S5", "B10" to "B10", "LOCO" to "ENG", "UR" to "GEN", "GS" to "GEN", "SLRD" to "SLRD", "HA1" to "HA1", "PC" to "PC", "S0" to "S0")) assertEquals(a, b, plate(a)) }
    @Test fun theOrderAsPublished() {
        val s = Rakes.at(Rake("12635", list), DAYTRAIN, "TPJ"); assertEquals(list, s.coaches); assertNull(s.turned); assertTrue(s.engine); assertEquals("the engine is not a coach", 3 to 8, s.count(3)); assertNull(s.count(0)); assertNull(s.count(-1)); assertNull(s.count(99))
        val v = Rakes.at(Rake("20627", listOf("C1", "C2", "E1")), null, null); assertFalse("a Vande Bharat has no engine", v.engine); assertEquals(1 to 3, v.count(0)); assertEquals(emptyList<String>(), Rakes.at(Rake("1"), DAYTRAIN, "MS").coaches)
    }
    @Test fun afterATurnTheOrderIsTheOtherWayRound() {
        val r = Rake("12635", list, turns = listOf("VM")); val back = listOf("ENG", "LPR", "GEN", "B1", "S3", "S2", "S1", "GEN", "SLRD")
        assertEquals("before it", list, Rakes.at(r, DAYTRAIN, "CGL").coaches); Rakes.at(r, DAYTRAIN, "VM").let { assertEquals("it comes in as published", list, it.coaches); assertTrue(it.here); assertNull(it.turned) }; Rakes.at(r, DAYTRAIN, "TPJ").let { assertEquals("the engine is in front again", back, it.coaches); assertEquals("VM", it.turned); assertFalse(it.here) }
        assertEquals("two turns", list, Rakes.at(r.copy(turns = listOf("CGL", "VM")), DAYTRAIN, "TPJ").coaches); assertEquals("named twice", back, Rakes.at(r.copy(turns = listOf("VM", "VM")), DAYTRAIN, "TPJ").coaches)
        assertEquals("no engine to move", listOf("E1", "C2", "C1"), Rakes.at(Rake("1", listOf("C1", "C2", "E1"), turns = listOf("VM")), DAYTRAIN, "TPJ").coaches); assertEquals("an engine at both ends", listOf("ENG", "S2", "S1", "ENG"), Rakes.turned(listOf("ENG", "S1", "S2", "ENG"))); assertEquals("two engines in front", listOf("ENG", "ENG", "S2", "S1"), Rakes.turned(listOf("ENG", "ENG", "S1", "S2"))); assertEquals(listOf("ENG"), Rakes.turned(listOf("ENG")))
    }
    /** Real answers of December 2026: one service names Tiruvarur for a train that no longer goes there, another says the line turns back at Dindigul, where it runs straight on. */
    @Test fun aTurnThatCannotBeIsNotBelieved() {
        val r = Rake("12635", list, turns = listOf("TVR", "DG", "MS", "MDU")); assertEquals(list, Rakes.at(r, DAYTRAIN, "MDU") { if (it == "DG") 7.0 else 178.0 }.coaches); assertNotEquals("the map shows that it really turns", list, Rakes.at(r, DAYTRAIN, "MDU") { 178.0 }.coaches); assertNotEquals("nothing on the map speaks against it", list, Rakes.at(r, DAYTRAIN, "MDU").coaches)
        assertEquals("a station that is not on this train's way", list, Rakes.at(r.copy(turns = listOf("DG")), DAYTRAIN, "ERS").coaches); assertEquals(list, Rakes.at(r, null, "MDU").coaches)
    }
    @Test fun yourCoachIsLookedForInBothLists() {
        val r = Rake("20627", listOf("C2", "C3"), second = Second("RailRadar", listOf("C1", "C2", "C3"), "same")); assertNull(Rakes.at(r, null, null, "C2").by); Rakes.at(r, null, null, "C1").let { assertEquals("RailRadar", it.by); assertEquals(3, it.coaches.size) }; Rakes.at(r, null, null, "C9").let { assertNull("nobody has it", it.by); assertEquals(2, it.coaches.size) }; assertNull("C02 is C2", Rakes.at(r, null, null, "C02").by)
    }
    @Test fun howFarTheLineTurns() {
        fun way(vararg p: Triple<String, Double, Double>): Route { val pts = p.map { doubleArrayOf(it.second, it.third) }; var km = 0.0; val at = ArrayList<Double>(); for ((i, q) in pts.withIndex()) { if (i > 0) km += Geo.km(pts[i - 1][0], pts[i - 1][1], q[0], q[1]); at += km }; return Route(pts, p.mapIndexedNotNull { i, t -> if (t.first.isEmpty()) null else t.first to at[i] }) }
        val on = way(Triple("A", 10.0, 78.0), Triple("B", 10.1, 78.0), Triple("C", 10.2, 78.01)); assertTrue("${on.bend("B")}", on.bend("B")!! < 10); val back = way(Triple("A", 10.0, 78.0), Triple("B", 10.1, 78.0), Triple("C", 10.0, 78.01)); assertTrue("${back.bend("B")}", back.bend("B")!! > 160)
        assertNull("the first stop", on.bend("A")); assertNull("the last stop", on.bend("C")); assertNull(on.bend("X"))
    }
}
