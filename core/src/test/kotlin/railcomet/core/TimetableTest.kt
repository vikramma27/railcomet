package railcomet.core

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class TimetableTest {
    private val mon = LocalDate.of(2027, 1, 4)
    @Test fun theListCanBeReadWhileTrainsComeIn() {
        val tt = Timetable(listOf(DAYTRAIN), STN); val bad = java.util.concurrent.atomic.AtomicReference<Throwable>(); val go = java.util.concurrent.atomic.AtomicBoolean(true)
        val r = Thread { try { while (go.get()) { tt.all.size; tt.board("MDU", LocalDate.parse("2027-01-04")) } } catch (e: Throwable) { bad.set(e) } }.apply { start() }
        repeat(3000) { tt.plus(DAYTRAIN.copy(no = "${30000 + it}")) }; go.set(false); r.join(); assertNull(bad.get()); assertEquals(3001, tt.size)
    }
    @Test fun oneLetterHeldDownFindsNothing() { assertTrue(STN.search("mmmmmm").isEmpty()); assertTrue(StationIndex(listOf(Station("QLD", "Quilandi", lat = 11.0, lon = 75.0))).search("qqqqqq").isEmpty()); assertEquals("MDU", STN.search("maaadurai").firstOrNull()?.code); assertTrue(TT.search("aaaa").isEmpty()) }
    @Test fun misspeltStations() { for ((q, c) in listOf("trichy" to "TPJ", "Thiruchirapalli" to "TPJ", "tirunelvelli" to "TEN", "villipuram" to "VM", "chenglpattu" to "CGL", "egmore" to "MS", "madras egmore" to "MS", "dindugal" to "DG", "மதுரை" to "MDU", "tuticorin" to "TN", "mdu" to "MDU")) assertEquals(q, c, STN.search(q).firstOrNull()?.code) }
    /** The shortest name used to win, so "Chennai to Madurai" went from Chennai Park, where no such train has ever stopped. */
    @Test fun aCityMeansItsMainStation() {
        val s = StationIndex(listOf("MPK" to "Chennai Park", "MSF" to "Chennai Fort", "MSB" to "Chennai Beach", "MS" to "Chennai Egmore", "MAS" to "MGR Chennai Central", "MASS" to "Chennai Central Suburban", "TBM" to "Tambaram", "CGL" to "Chengalpattu Junction", "MES" to "Madurai East", "MDU" to "Madurai Junction", "TVCN" to "Thiruvananthapuram North", "TVC" to "Thiruvananthapuram Central", "TP" to "Tiruchchirapalli Fort", "TPJ" to "Tiruchchirappalli Junction", "SXT" to "Salem Town", "SA" to "Salem Junction", "ERN" to "Ernakulam Town", "ERS" to "Ernakulam Junction").map { (c, n) -> Station(c, n, lat = 10.0, lon = 78.0) })
        for ((q, c) in listOf("chennai" to "MS", "Chenna" to "MS", "madras" to "MS", "சென்னை" to "MS", "madurai" to "MDU", "trichy" to "TPJ", "thiruvananthapuram" to "TVC", "trivandrum" to "TVC", "Tiruvanantapuram" to "TVC", "salem" to "SA", "ernakulam" to "ERS", "chennai park" to "MPK", "chennai central" to "MAS", "central" to "MAS", "moore market" to "MASS", "chennai central suburban" to "MASS", "mass" to "MASS", "chengalpattu" to "CGL", "MPK" to "MPK")) assertEquals(q, c, s.search(q).firstOrNull()?.code)
        assertEquals(listOf("MS", "MAS", "TBM", "MSB"), s.search("chennai", 4).map { it.code }); assertEquals(listOf("MS", "MAS"), s.ends("Chennai")); assertEquals(listOf("MPK"), s.ends("Chennai Park")); assertEquals(listOf("MDU"), s.ends("maduray")); assertEquals(emptyList<String>(), s.ends("zzzzzz"))
    }
    /** Names as people type them in Tamil: the second word alone, the everyday name, and vowels typed as two signs. */
    @Test fun stationsInTamil() {
        val s = StationIndex(listOf(Station("CBE", "Coimbatore Junction", "கோயம்புத்தூர் சந்திப்பு", 11.0, 76.97), Station("KMU", "Kumbakonam", "கும்பகோணம்", 10.95, 79.39), Station("MSB", "Chennai Beach", "சென்னை கடற்கரை", 13.09, 80.29), Station("MS", "Chennai Egmore", "சென்னை எழும்பூர்", 13.08, 80.26), Station("TEN", "Tirunelveli Junction", "திருநெல்வேலி சந்திப்பு", 8.73, 77.71)))
        for ((q, c) in listOf("கோவை" to "CBE", "நெல்லை" to "TEN", "எழும்பூர்" to "MS", "எழும்" to "MS", "கடற்கரை" to "MSB", "கும்பக\u0bc7\u0bbeணம்" to "KMU", "கும்பகோ" to "KMU", "திருநெல்" to "TEN")) assertEquals(q, c, s.search(q).firstOrNull()?.code)
    }
    @Test fun noticeNames() { for ((q, c) in listOf("Dr MGR Chennai Central" to "MAS", "KSR Bengaluru" to "SBC", "Tiruchchirappalli" to "TPJ", "Villupuram Jn" to "VM", "Chennai Egmore" to "MS")) assertEquals(q, c, STN.resolve(q)); assertNull(STN.resolve("Nowhere Town")) }
    @Test fun trainsByNumberAndName() { assertEquals("12635", TT.search("vaigi").first().no); assertEquals("12635", TT.search("126").first().no); assertEquals("12637", TT.search("pandiyan").first().no); assertTrue(TT.search("zzzz").isEmpty()) }
    /** Numbers as people type them, and as they come out of messages and other apps. */
    @Test fun numbersInTheSearchBox() {
        for (q in listOf("4512345678", "451-2345678", "451 234 5678", "PNR: 4512345678", "pnr no. 451-2345678", " 4512345678 ", "451\u20132345678", "PNR எண் 4512345678", "௪௫௧௨௩௪௫௬௭௮", "PNR 4512345678 for Madurai")) { assertEquals(q, "4512345678", Asked.pnr(q)); assertNull(q, Asked.train(q)) }
        for (q in listOf("12635", "1 2 6 3 5", "126-35", "Train No. 12635", "train 12635", "ரயில் 12635", "12635 Vaigai Express", "VAIGAI EXP (12635)", "12635/MS-MDU")) { assertEquals(q, "12635", Asked.train(q)); assertNull(q, Asked.pnr(q)); assertEquals(q, "12635", TT.search(q).first().no) }
        for (q in listOf("", "Vaigai", "PNR", "no", "451234567", "45123456789", "S5", "9:30")) { assertNull(q, Asked.pnr(q)); assertNull(q, Asked.train(q)) }; assertEquals("451234567", Asked.number("451-234567")); assertNull(Asked.number("Nagore")); assertNull(Asked.number("12635 Vaigai"))
        assertEquals("the number first, then others of that name", listOf("12637"), TT.search("12637 Pandian").map { it.no }); assertEquals("a wrong number does not hide the name", "12635", TT.search("99999 Vaigai").first().no); assertTrue(TT.search("99999").isEmpty()); assertTrue(TT.search("4512345678").isEmpty())
    }
    @Test fun betweenStations() { assertEquals(listOf("12635", "12637"), TT.between("MS", "MDU", mon).map { it.train.no }); assertEquals(listOf("12637"), TT.between("MS", "MDU", mon, "SL").map { it.train.no }); assertEquals(listOf("12635"), TT.between("MS", "MDU", mon, null, 720..900).map { it.train.no }); assertTrue(TT.between("MDU", "MS", mon).isEmpty()) }
    @Test fun afterMidnightBelongsToTheNextDay() { val h = TT.between("TPJ", "MDU", mon).first { it.train.no == "12637" }; assertEquals(mon.minusDays(1), h.start); assertEquals("02:35", hm(h.dep)) }
    @Test fun weeklyAndEffectiveDates() { assertTrue(TT.between("MAS", "SBC", LocalDate.of(2027, 1, 9)).any { it.train.no == "22365" }); assertFalse(TT.between("MAS", "SBC", mon).any { it.train.no == "22365" }); assertFalse("the timetable has ended", TT.between("MAS", "SBC", LocalDate.of(2027, 7, 3)).any { it.train.no == "22365" }) }
    @Test fun twoVersionsOfANumber() { val t = Timetable(listOf(DAYTRAIN, DAYTRAIN.copy(name = "Holiday", validFrom = "2027-01-14", validTo = "2027-01-18")), STN); assertEquals("Holiday", t.train("12635", LocalDate.of(2027, 1, 15))!!.name); assertEquals("Vaigai Express", t.train("12635", LocalDate.of(2027, 1, 20))!!.name) }
    @Test fun holidayTimetableOnlyOnItsDates() {
        val c = City(listOf(CityLine("south", "South")), listOf(CityService("1", "south", stops = listOf(CityStop("MSB", 300), CityStop("TBM", 340))), CityService("H", "south", validFrom = "2027-01-14", validTo = "2027-01-14", stops = listOf(CityStop("MSB", 360), CityStop("TBM", 400)))))
        assertEquals(listOf("1"), c.next("MSB", "TBM", mon, 0).map { it.first.no }); assertEquals(listOf("H"), c.next("MSB", "TBM", LocalDate.of(2027, 1, 14), 0).map { it.first.no }); assertTrue(c.next("TBM", "MSB", mon, 0).isEmpty())
    }
    @Test fun aNewEditionReplacesTheOldInOneStep() { val t = Timetable(listOf(DAYTRAIN, NIGHT), STN); t.swap(setOf("12635"), listOf(MAIL.copy(name = "New"))); assertNull(t.train("12635")); assertNotNull(t.train("12637")); assertEquals("New", t.train(MAIL.no)!!.name); t.swap(emptySet(), emptyList()); assertEquals(2, t.size) }
    /** Notices write "Madurai Express", never "Madurai Junction". A train on a watched route must not be missed for that. */
    @Test fun stationsAreFoundTheWayNoticesWriteThem() {
        val s = StationIndex(listOf(Station("MDU", "Madurai Junction", lat = 10.0, lon = 78.0), Station("MS", "Chennai Egmore", lat = 10.0, lon = 78.0), Station("MAS", "MGR Chennai Central", lat = 10.0, lon = 78.0), Station("TPJ", "Tiruchchirappalli Junction", lat = 10.0, lon = 78.0), Station("MSB", "Chennai Beach", lat = 10.0, lon = 78.0), Station("ED", "Erode Junction", lat = 10.0, lon = 78.0), Station("TN", "Tuticorin", lat = 10.0, lon = 78.0), Station("AB", "Ab", lat = 10.0, lon = 78.0)))
        fun hit(c: String, text: String) = s.mark(c)!! in Fuzzy.sound(text)
        val note = "Train No. 16127 Chennai \u2013 Guruvayur Express is cancelled"
        assertTrue(hit("MS", note)); assertTrue(hit("MAS", note)); assertFalse(hit("MDU", note)); assertTrue(hit("MDU", "16867 Villupuram - Madurai MEMU")); for (x in listOf("Trichy", "Tiruchchirappalli", "Tiruchirappalli", "Thiruchirapalli")) assertTrue(x, hit("TPJ", "$x - Karaikal Passenger"))
        assertTrue(hit("TN", "Mysuru-Thoothukudi Express")); assertTrue(hit("ED", "Erode Jolarpettai MEMU")); assertFalse("a suburban stop is not all of Chennai", hit("MSB", note)); assertNull("too short to mean anything", s.mark("AB")); assertNull(s.mark("XX"))
    }
    @Test fun printedBooksAreRecognised() { for ((s, y) in listOf("tag2026:19,20" to 2026, "tag2027" to 2027, "tag2026" to 2026, "railradar" to null, "tag" to null, "tag20261:3" to null, "mytag2026:1" to null, null to null)) assertEquals("$s", y, Timetable.edition(DAYTRAIN.copy(src = s))) }
    @Test fun dateWords() { val d = LocalDate.of(2027, 1, 5); assertEquals("5 Jan 2027", span(listOf(d))); assertEquals("5 Jan to 7 Jan 2027", span(listOf(d, d.plusDays(1), d.plusDays(2)))); assertEquals("5 Jan and 9 Jan 2027", span(listOf(d, d.plusDays(4)))) }
}
