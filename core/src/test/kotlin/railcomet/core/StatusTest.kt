package railcomet.core

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class StatusTest {
    private val day = LocalDate.of(2027, 1, 4); private fun t(min: Int): Instant = at("2027-01-04T00:00:00+05:30").plusSeconds(min * 60L)
    private fun live(state: String, delay: Int?, seen: Int, last: String? = "TPJ", next: String? = "DG") = Kept(Live("12635", "Vaigai", "2027-01-04", state, delay, last, null, next, reportedAt = t(seen).toString()), RR, t(seen).toString())
    @Test fun silenceIsNeverOnTime() { val s = Status.of(DAYTRAIN, day, null, t(1000)); assertEquals("Timetable only", s.word); assertFalse(s.real); assertNull(s.delay); assertEquals(Tone.NONE, s.tone); assertNull(s.expected("MDU")) }
    @Test fun freshReport() { val s = Status.of(DAYTRAIN, day, live("running", 18, 1130), t(1133)); assertEquals("18 min late", s.word); assertEquals(Tone.LATE, s.tone); assertEquals(Phase.ON, s.phase); assertTrue(s.km in 337.0..430.0); assertEquals(t(1270 + 18), s.expected("MDU")) }
    @Test fun oldReportIsNotCurrent() { val s = Status.of(DAYTRAIN, day, live("running", 0, 1110), t(1126)); assertEquals("No recent data", s.word); assertNull(s.delay); assertEquals(337.0, s.km, .1); assertNull(s.expected("MDU")); assertEquals(Fresh.STALE, Status.of(DAYTRAIN, day, live("running", 0, 1110), t(1118)).fresh) }
    @Test fun aReportForAnotherDayIsIgnored() { val s = Status.of(DAYTRAIN, day.plusDays(1), live("running", 5, 1110), t(1112)); assertEquals(Phase.WAIT, s.phase); assertNull(s.said) }
    @Test fun cancelledAndArrived() { assertEquals(Tone.BAD, Status.of(DAYTRAIN, day, live("cancelled", null, 700, null, null), t(702)).tone); assertEquals(Phase.OFF, Status.of(DAYTRAIN, day, null, t(702), true).phase); assertEquals(Phase.DONE, Status.of(DAYTRAIN, day, live("arrived", 3, 1275, "MDU", null), t(1300)).phase); assertEquals("Should have arrived", Status.of(DAYTRAIN, day, null, t(1300)).word) }
    @Test fun overnightRunBelongsToItsStartingDay() { assertEquals(day, Status.run(NIGHT, t(1600))); assertEquals(day.plusDays(1), Status.run(NIGHT, t(1770 + 130))); assertEquals(LocalDate.of(2027, 1, 9), Status.run(WEEKLY, t(600))) }
    @Test fun lateTrainsBecomeEvents() { val e = LiveEvents.of(live("running", 25, 1130))!!; assertEquals(Kind.DELAYED, e.kind); assertEquals(25, e.delayMin); assertEquals("on time is known too, so that an old delay goes away", 0, LiveEvents.of(live("running", 0, 1130))!!.delayMin); assertNull("no word is not a delay", LiveEvents.of(live("unknown", null, 1130)))
        val b = LiveEvents.of(Kept(Board("TPJ", listOf(BoardRow("12637", "Pandian", schDep = "2027-01-05T02:35:00+05:30", delayMin = 30), BoardRow("99999", null, schDep = "2027-01-05T02:35:00+05:30", delayMin = 30))), RR, t(1500).toString()), TT); assertEquals(listOf("2027-01-04"), b.single().dates) }
    @Test fun news() {
        assertTrue(News.isSpecial("Southern Railway to operate special trains between Tambaram and Tiruchi for New Year")); assertFalse(News.isSpecial("Special trains announced in Bihar")); assertFalse(News.isSpecial("Chennai special train cancelled")); assertFalse(News.isSpecial("Madurai station gets a new lift"))
        assertTrue(News.same("Southern Railway announces New Year special train from Tambaram to Tiruchi", "New Year special train announced from Tambaram to Tiruchi: Southern Railway")); assertFalse(News.same("Special train from Chennai to Coimbatore", "Tirunelveli Vande Bharat gets more coaches"))
        val w = Watch("s", WatchType.SPECIALS); val eng = AlertEngine(Matcher(TT), STN) { TT.train(it)?.name }; val now = at("2027-01-04T12:00:00+05:30")
        val a = News.event(NewsItem("n1", "Southern Railway to operate special trains between Tambaram and Tiruchi", "The Hindu", "https://example.org/1", "2027-01-04T10:00:00+05:30")); val b = News.event(NewsItem("n2", "Special train from Chennai to Coimbatore", "Dinamalar", "https://example.org/2", "2027-01-04T10:00:00+05:30"))
        val x = eng.decide(a, listOf(w), emptyList(), now, Quiet())!!; val y = eng.decide(b, listOf(w), listOf(x.alert), now, Quiet())!!; assertEquals(Label.UNCONFIRMED, x.alert.source.label); assertNotEquals(x.alert.notif, y.alert.notif)
    }
    @Test fun betterSourceUpdatesInPlace() { val eng = AlertEngine(Matcher(TT), STN) { TT.train(it)?.name }; val now = at("2027-01-04T12:00:00+05:30"); val e = NoticeParser.event(Kind.CANCELLED, "12635", null, listOf("2027-01-05"), "o", RR, now, now); val w = listOf(Watch("a", WatchType.TRAIN, "12635")); val a = eng.decide(e, w, emptyList(), now, Quiet())!!.alert; val d = eng.decide(e.copy(source = SR), w, listOf(a), now, Quiet())!!; assertFalse(d.notify); assertEquals(Label.OFFICIAL, d.alert.source.label) }

    @Test fun unreadOfficialNoticesKeepTheirWords() {
        fun e(text: String, label: Label, parsed: Boolean = false) = RailEvent("x", Kind.NOTICE, null, original = text, source = Source("gmsr-x", "GM Southern Railway on X", label), fetchedAt = "2026-12-27T04:00:00Z", parsed = parsed)
        val n = News.original(e("ரயில் எண் 12635 ரத்து", Label.OFFICIAL))!!; assertTrue(n.official); assertEquals("ரயில் எண் 12635 ரத்து", n.title)
        assertNull(News.original(e("Happy to flag off the cleanliness drive today", Label.OFFICIAL))); assertFalse(News.original(e("Train 12635 cancelled", Label.UNCONFIRMED))!!.official); assertNull(News.original(e("Train 12635 cancelled", Label.THIRD_PARTY))); assertNull(News.original(e("Train 12635 cancelled", Label.OFFICIAL, true)))
    }
    @Test fun theSamePostTwiceIsShownOnce() {
        fun n(id: String, s: String, at: String, by: String = "Chennai Division on X", off: Boolean = true) = NewsItem(id, s, by, "https://x.com/DrmChennai/status/$id", at, off)
        val a = n("1", "CHANGES IN TRAIN SERVICES at Kodambakkam Yard", "2026-12-26T17:48:52+05:30")
        assertTrue(News.twin(a, a.copy(id = "2", at = "2026-12-26T17:50:32+05:30"))); assertFalse(News.twin(a, a.copy(id = "2", at = "2026-12-28T17:50:32+05:30"))); assertFalse(News.twin(a, n("2", "Line block at Perambur", a.at))); assertFalse(News.twin(a, n("2", a.title, a.at, "Salem Division on X"))); assertFalse(News.twin(a, n("2", a.title, a.at, off = false)))
    }
}
