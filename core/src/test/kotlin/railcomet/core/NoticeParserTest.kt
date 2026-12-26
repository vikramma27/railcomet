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
    @Test fun sameNoticeSameId() = assertEquals(read("Train No. 12657 Mail is cancelled on 5 January 2027").single().id, p.parse("Train No. 12657  Mail  is cancelled on 5th January, 2027", SR, pub, got.plusSeconds(900)).single().id)
}
