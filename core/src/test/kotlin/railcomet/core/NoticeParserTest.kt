package railcomet.core

import org.junit.Assert.*
import org.junit.Test

class NoticeParserTest {
    private val p = NoticeParser(STN); private val pub = at("2026-12-18T17:00:00+05:30"); private val got = at("2026-12-18T17:30:00+05:30")
    private fun read(s: String) = p.parse(s, SR, pub, got)

    @Test fun rangeOverTheYearEnd() {
        val e = read("6. Train No. 12657 Dr MGR Chennai Central - KSR Bengaluru Superfast Mail scheduled to leave Dr MGR Chennai Central at 22.50 hrs from 31 st January to 18 th March, 2027 will be fully cancelled.").single()
        assertEquals(Kind.CANCELLED, e.kind); assertEquals("12657", e.trainNo); assertEquals("2027-01-31", e.dates.first()); assertEquals("2027-03-18", e.dates.last()); assertEquals(47, e.dates.size); assertTrue(e.parsed)
    }
    @Test fun yearWrittenOnceAndAMissingComma() {
        val e = read("Train No. 22366 A - B Superfast Express scheduled to leave B at 23.50 hrs on 31 st December, 02 nd , 07 th , 08 th 10 th & 11 th January, 2027 will be fully cancelled").single()
        assertEquals(listOf("2026-12-31", "2027-01-02", "2027-01-07", "2027-01-08", "2027-01-10", "2027-01-11"), e.dates)
    }
    @Test fun severalTrainsInOneNotice() {
        val e = read("The following trains are affected. 1. Train No. 12635 Chennai Egmore - Madurai Vaigai Express scheduled to leave Chennai Egmore at 13.20 hrs on 5th January 2027 will be fully cancelled. 2. Train No. 12637 Chennai Egmore - Madurai Pandian Express scheduled to leave Chennai Egmore at 21.40 hrs on 6th January 2027 is rescheduled to leave at 23.30 hrs")
        assertEquals(listOf(Kind.CANCELLED, Kind.RESCHEDULED), e.map { it.kind }); assertEquals("23:30", e[1].newTime); assertEquals(listOf("2027-01-06"), e[1].dates)
    }
    @Test fun numbersThatShareOneSentence() { val e = read("Train Nos. 12635 & 12637 are cancelled on 5 January 2027"); assertEquals(setOf("12635", "12637"), e.map { it.trainNo }.toSet()); assertTrue(e.all { it.kind == Kind.CANCELLED && it.dates == listOf("2027-01-05") }) }
    @Test fun partlyCancelledBetween() {
        val e = read("Train No. 12636 Madurai - Chennai Egmore Vaigai Express scheduled to leave Madurai at 07.00 hrs on 5th January 2027 will be partially cancelled between Tambaram and Chennai Egmore. The train will run from Madurai to Tambaram only.").single()
        assertEquals(Kind.PARTLY, e.kind); assertEquals("TBM" to "MS", e.from to e.to)
    }
    @Test fun shortTerminated() { val e = read("Train No. 12636 Madurai - Chennai Egmore Express scheduled to leave Madurai at 07.00 hrs on 5th January 2027 will be short terminated at Tambaram.").single(); assertEquals(Kind.PARTLY, e.kind); assertEquals("TBM" to "MS", e.from to e.to) }
    @Test fun divertedWithSkippedStops() { val e = read("Train No. 12657 Chennai - Bengaluru Mail scheduled to leave at 22.50 hrs on 5th January 2027 will be diverted to run via Salem, skipping stoppages at Katpadi and Jolarpettai.").single(); assertEquals(Kind.DIVERTED, e.kind); assertEquals(listOf("KPD", "JTJ"), e.skips) }
    @Test fun unknownStationIsNotGuessed() { val e = read("Train No. 12657 Chennai - Bengaluru Mail scheduled to leave at 22.50 hrs on 5th January 2027 will be partially cancelled between Xyzpuram and Chennai Central.").single(); assertFalse(e.parsed); assertEquals(Kind.NOTICE, e.kind); assertTrue(e.original.contains("Xyzpuram")) }
    @Test fun restored() { val e = read("Train No. 12657 Chennai - Bengaluru Mail notified earlier as cancelled on 5th January 2027 will run as per its normal schedule.").single(); assertEquals(Kind.RESTORED, e.kind); assertEquals(listOf("2027-01-05"), e.dates) }
    @Test fun regulatedAndLate() { assertEquals(40, read("Train No. 12637 Pandian Express on 28.12.2026 will be regulated for 40 minutes en route").single().delayMin); assertEquals(90, read("Train No. 12637 Pandian Express of 28.12.2026 is running late by 1 hour 30 minutes").single().delayMin) }
    @Test fun special() { val e = read("Train No. 06151 Tambaram - Tiruchchirappalli Unreserved Special will leave Tambaram at 10.15 hrs on 28th December 2026").single(); assertEquals(Kind.SPECIAL, e.kind); assertEquals("10:15", e.newTime) }
    @Test fun impossibleDateIsNotRead() = assertFalse(read("Train No. 12657 Mail scheduled to leave at 22.50 hrs on 31st February 2027 will be fully cancelled").single().parsed)
    @Test fun openEndedDateIsNotRead() = assertFalse(read("Train No. 12657 Mail is cancelled until further notice").single().parsed)
    @Test fun noDateNoAlert() = assertFalse(read("Train No. 12657 Mail is cancelled").single().parsed)
    @Test fun missingYearUsesThePublishingDate() { assertEquals(listOf("2027-01-05"), read("Train No. 12657 Mail is cancelled on 5th January").single().dates); assertEquals(listOf("2026-12-20"), read("Train No. 12657 Mail is cancelled on 20 December").single().dates) }
    @Test fun weekdaysInARange() { val e = read("Train No. 22365 Express is cancelled on Saturdays from 2 January to 17 January 2027").single(); assertEquals(listOf("2027-01-02", "2027-01-09", "2027-01-16"), e.dates) }
    @Test fun tamilAndHindiStayAsTheyAre() { for (s in listOf("ரயில் எண் 12635 ஜனவரி 5 அன்று ரத்து செய்யப்படுகிறது", "गाड़ी संख्या 12635 दिनांक 5 जनवरी को रद्द रहेगी")) { val e = read(s).single(); assertFalse(e.parsed); assertEquals(s, e.original) } }
    @Test fun aScanWithNoText() { assertTrue(read("   ").isEmpty()); assertFalse(read("--- 12 / 34 ---").single().parsed) }
    // Posts by the railway's accounts on X. Made up, in the shape of real ones.
    private val X = Source("gmsr-x", "GM Southern Railway on X", Label.OFFICIAL, "https://x.com/GMSRailway/status/1"); private val day = at("2026-12-27T19:10:00+05:30")
    private fun post(s: String, src: Source = X) = p.read(NoticeParser.event(Kind.NOTICE, null, null, emptyList(), s, src, day, day.plusSeconds(120), parsed = false))
    private fun moved(at: String) = "RESCHEDULING OF TRAIN SERVICE\n\n\uD83D\uDE86 TRAIN NO. 12637 Chennai Egmore – Madurai Pandian Superfast Express\n\u2028\uD83D\uDCC5 Scheduled to leave Chennai Egmore at 21.40 hrs on 27th December 2026 (Today)\n\u2028⏱️ Rescheduled to leave at $at due to late running of pairing train.\n\nPlan your journey accordingly.\n\n#SouthernRailway #TrainRescheduled"
    @Test fun aPostAboutALateDeparture() {
        val e = post(moved("23.10 hrs (Late by 1 hour 30 mins)")).single(); assertTrue(e.parsed); assertEquals(Kind.RESCHEDULED, e.kind); assertEquals("12637", e.trainNo); assertEquals("Chennai Egmore - Madurai Pandian Superfast Express", e.trainName)
        assertEquals(listOf("2026-12-27"), e.dates); assertEquals("23:10", e.newTime); assertEquals(90, e.delayMin); assertEquals(X, e.source); assertEquals(day, e.at)
    }
    @Test fun leavingAfterMidnightStaysTheSameDaysTrain() {
        val e = post(moved("00.30 hrs on 28th December 2026 (Tomorrow) (Late by 2 hours 50 mins)")).single(); assertEquals(listOf("2026-12-27"), e.dates); assertEquals(at("2026-12-28T00:30:00+05:30"), instant(e.newTime)); assertEquals("00:30 on 28 Dec", newTime(e.newTime, e.dates)); assertTrue(e.text, e.text.contains("00:30 on 28 Dec"))
        assertEquals("the notice's own lateness tells the day", e.newTime, post(moved("00.30 hrs (Late by 2 hours 50 mins)")).single().newTime)
        for (s in listOf("00.30 hrs", "00.30 hrs (Late by 5 hours)", "00.30 hrs on 25th December 2026")) { val x = post(moved(s)).single(); assertFalse(s, x.parsed); assertTrue(x.original.contains("12637")) }
    }
    @Test fun otherOfficesWriteItDifferently() {
        val a = post("Rescheduling of Train Service!\n\nTrain No. 12637 Chennai Egmore – Madurai Pandian Express scheduled to leave Chennai Egmore at 21.40 hrs on 27.12.2026 (Today) is rescheduled to leave Chennai Egmore at 03.30 hrs on 28.12.2026 (Tomorrow) (Late by 5 hours 50 mins) due to late running of pairing train.\n#IndianRailways").single()
        assertEquals(listOf("2026-12-27"), a.dates); assertEquals("03:30 on 28 Dec", newTime(a.newTime, a.dates)); assertEquals(350, a.delayMin)
        val b = post("Train Service Rescheduled!\nTrain No. 06110 Chennai Egmore - Tambaram Express Special scheduled to leave Chennai Egmore station at 15.45 hrs on 27.12.2026 is now rescheduled to depart from Chennai Egmore station at 21.10 hrs(late by 5hrs 25mins) due to  late running of pairing train.").single()
        assertEquals("a late special is not a new special", Kind.RESCHEDULED, b.kind); assertEquals("21:10", b.newTime); assertEquals(325, b.delayMin); assertEquals(listOf("2026-12-27"), b.dates)
    }
    @Test fun aPostThatWasCutShortIsNotGuessedAt() {
        val s = moved("00.30 hrs on 28th December 2026 (Tomorrow) (Late by 2 hours 50 mins)"); val at = s.indexOf("00.30 hrs") + 9
        for (cut in listOf(at, at + 3, at + 8)) { val x = post(s.substring(0, cut) + " …").single(); assertFalse(x.parsed); assertTrue(x.original.endsWith("…")) }
        assertTrue(post(s.substring(0, s.indexOf(" due to late") + 12) + " …").single().parsed)
    }
    @Test fun specialTrainsListedOneBelowTheOther() {
        val e = post("\uD83C\uDF84\uD83D\uDE86 Christmas Special Trains between Tambaram and Madurai!\n\nTo clear the extra rush of passengers, Southern Railway has notified the following Express Special Trains:\n\n\uD83D\uDE86 Train No. 06019\nTambaram – Madurai\n\uD83D\uDCC5 28 December 2026\n\n\uD83D\uDE86 Train No. 06020\nMadurai – Tambaram\n\uD83D\uDCC5 29 December 2026\n\n\uD83D\uDCCD Check the complete list of stoppages and timings in the creative.\n\n\uD83C\uDF9F️ Advance reservation opens at 08:00 hrs on 27.12.2026 from all counters.")
        assertEquals(listOf("06019", "06020"), e.map { it.trainNo }); assertTrue(e.all { it.kind == Kind.SPECIAL && it.parsed }); assertEquals(listOf(listOf("2026-12-28"), listOf("2026-12-29")), e.map { it.dates }); assertEquals("Tambaram - Madurai", e[0].trainName); assertNull("08:00 is when booking opens", e[1].newTime)
    }
    @Test fun specialTrainsWhoseNumbersAreOnlyInThePicture() {
        val (e, words) = post("\uD83D\uDE86 New Year Special Trains!\n\n\uD83D\uDCCD Tambaram – Madurai (both directions), ONE TRIP each\n\n\uD83C\uDF9F️ Booking NOW OPEN\n\n#SouthernRailway #SpecialTrains"); assertEquals(Kind.SPECIAL, e.kind); assertNull(e.trainNo); assertTrue(e.parsed); assertTrue(e.text, e.text.startsWith("New Year Special Trains!") && "#" !in e.text); assertEquals(emptyList<String>(), e.dates); assertFalse(words.parsed)
        assertEquals(listOf("2026-12-28", "2026-12-29"), post("Special Trains\nIn view of the Ensuing Festive Season !\n\nThe Trains will be Run Between\nTambaram - Madurai\n\nFrom Tambaram on 28.12.2026.\nFrom Madurai on 29.12.2026.\n\n@GMSRailway").first().dates)
        for (s in listOf("Extension of Periodicity of Special Trains!", "Special Trains EXTENDED!\nTambaram – Madurai\nBooking opens tomorrow", "Special ticket checking drive in trains", "Special cleanliness drive at Madurai for express trains", "Temporary stoppage at Unjalur for special trains", "Train no. 06564, Tambaram -Madurai Christmas Special Train has been rescheduled due to late running of pairing train")) assertEquals(s, listOf(Kind.NOTICE), post(s).map { it.kind })
    }
    @Test fun whatIsNotReadKeepsAllItsWords() {
        val s = "Train No. 12635 Vaigai Express is fully cancelled on 28.12.2026.\nTrain No. 12636 Vaigai Express will run with a revised pattern on 28.12.2026."; val e = post(s); assertEquals(listOf(true, false), e.map { it.parsed }); assertEquals(s, e[1].original)
        val b = post("\uD83D\uDE86 CHANGES IN PATTERN OF TRAIN SERVICES \uD83D\uDEA7\n\nAs part of ongoing engineering works, Line Block/Power Block is permitted in the Chennai Egmore – Villupuram section at Kodambakkam Yard on 28th December 2026.\n\n#Villupuram"); assertEquals(listOf(Kind.BLOCK, Kind.NOTICE), b.map { it.kind }); assertEquals(listOf("2026-12-28"), b[0].dates)
        for (x in listOf("ரயில் எண் 12635 ரத்து", "Two Train Services to be Regulated\nOn 28.12.2026, Monday", "Additional stoppage at Lalgudi for Train Nos. 16127/16128 with effect from 28.12.2026")) { val n = post(x).single(); assertFalse(n.parsed); assertEquals(x, n.original); assertNotNull(x, News.original(n)) }
    }
    @Test fun onlyTheRailwaysOwnWordsAreRead() { assertFalse(post("Train No. 12635 is cancelled on 28.12.2026", NEWS).single().parsed); val e = NoticeParser.event(Kind.CANCELLED, "12635", null, listOf("2026-12-28"), "Train No. 12637 is cancelled on 28.12.2026", SR, day, day); assertEquals(listOf(e), p.read(e)) }
    @Test fun sameNoticeSameId() = assertEquals(read("Train No. 12657 Mail is cancelled on 5 January 2027").single().id, p.parse("Train No. 12657  Mail  is cancelled on 5th January, 2027", SR, pub, got.plusSeconds(900)).single().id)
}
