package railcomet.core

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/** Local trains, fares and ways through the city, on a made-up piece of the real lines. */
class LocalTest {
    private val all = StationIndex(listOf(Station("MSB", "Chennai Beach", null, 13.0920, 80.2920), Station("MS", "Chennai Egmore", null, 13.0783, 80.2609), Station("GDY", "Guindy", "கிண்டி", 13.0087, 80.2130), Station("STM", "St. Thomas Mount", null, 12.9950, 80.1990), Station("TBM", "Tambaram", null, 12.9249, 80.1185), Station("CGL", "Chengalpattu Junction", null, 12.6933, 79.9807),
        Station("MASS", "Chennai Central Suburban", null, 13.0835, 80.2740), Station("BBQ", "Basin Bridge", null, 13.1020, 80.2690), Station("VJM", "Vyasarpadi Jeeva", null, 13.1080, 80.2600), Station("PER", "Perambur", null, 13.1080, 80.2440), Station("AVD", "Avadi", null, 13.1155, 80.1010), Station("RPM", "Royapuram", null, 13.1040, 80.2930), Station("WST", "Washermanpet", null, 13.1080, 80.2790)))
    private val city = City(listOf(CityLine("south", "South", listOf("MSB", "MS", "GDY", "STM", "TBM", "CGL")), CityLine("west", "West", listOf("MASS", "BBQ", "VJM", "PER", "AVD"))))
    private val src = Source("railradar", "RailRadar", Label.THIRD_PARTY); private val mon = LocalDate.parse("2027-01-04"); private val sun = LocalDate.parse("2027-01-03")
    private fun pair(a: String, b: String, sunday: Boolean, vararg r: LocalRun) = LocalPair(a, b, sunday, "2026-12-28T20:00:00+05:30", src, r.toList())
    private fun run(no: String, dep: Int, arr: Int, days: String? = "1111111") = LocalRun(no, "", dep, arr, days)
    private val book = LocalBook("v1", listOf(pair("MSB", "TBM", false, run("40101", 480, 540), run("40103", 1430, 1490), run("40105", 600, 624), run("12635", 500, 540)), pair("TBM", "CGL", false, run("40101", 541, 585)), pair("MSB", "TBM", true, run("40101", 490, 550)), pair("MASS", "AVD", false, run("43001", 300, 345, "1111100")), pair("MSB", "AVD", false, run("43901", 400, 450))))
    private val l = Suburb.services(book, city, all)

    @Test fun oneTrainOutOfTwoLists() { val x = l.first { it.no == "40101" && it.stops.last().c == "CGL" }; assertEquals(listOf("MSB", "MS", "GDY", "STM", "TBM", "CGL"), x.stops.map { it.c }); assertEquals(480, x.stops[0].t); assertEquals("when it leaves, not when it comes in", 541, x.stops[4].t); assertEquals(585, x.stops[5].t); assertFalse(x.stops[0].about); assertFalse(x.stops[4].about); assertTrue(x.stops[1].about)
        val t = x.stops.map { it.t!! }; assertEquals(t.sorted(), t); assertEquals("weekdays only", "1111110", x.days) }
    @Test fun theOrderOfTheListsDoesNotMatter() { val a = listOf(pair("MSB", "TBM", false, run("40113", 1430, 1490)), pair("TBM", "CGL", false, run("40113", 52, 96))); for (p in listOf(a, a.reversed())) { val x = Suburb.services(LocalBook("x", p), city, all).single(); assertEquals(listOf(1430, 1492, 1536), listOf("MSB", "TBM", "CGL").map { c -> x.stops.first { it.c == c }.t }) } }
    @Test fun longDistanceTrainsAreLeftOut() { assertTrue(l.none { it.no == "12635" }); assertTrue(Suburb.local("40101")); assertTrue(Suburb.local("49001")); assertFalse(Suburb.local("16127")); assertFalse(Suburb.local("4010")) }
    @Test fun sundaysHaveTimesOfTheirOwn() { assertEquals(listOf(490), Suburb.calls(l, "MSB", "TBM", sun, 180).map { it.at }); assertTrue(480 in Suburb.calls(l, "MSB", "TBM", mon, 180).map { it.at }) }
    @Test fun aTrainThatRunsOnFewerDays() { assertEquals(1, Suburb.calls(l, "MASS", "AVD", mon, 0).size); assertEquals("not on a Saturday", 0, Suburb.calls(l, "MASS", "AVD", LocalDate.parse("2027-01-09"), 0).size) }
    @Test fun afterMidnightTheLastTrainStillCounts() { val c = Suburb.calls(l, "TBM", null, LocalDate.parse("2027-01-05"), 20); assertTrue("it ends there", c.none { it.service.no == "40103" }); val g = Suburb.calls(l, "GDY", "TBM", LocalDate.parse("2027-01-05"), 5); assertEquals("40103", g.first().service.no); assertTrue(g.first().at in 5..60); assertEquals(50, g.first().reach) }
    @Test fun aQuickTrainPromisesNothingInBetween() { val q = l.first { it.no == "40105" }; assertTrue(q.fast); assertFalse(q.stops.first().fast); assertTrue(q.stops[2].fast); assertFalse(Suburb.calls(l, "GDY", "TBM", mon, 590).first { it.service.no == "40105" }.sure); assertTrue(Suburb.calls(l, "MSB", "TBM", mon, 590).first { it.service.no == "40105" }.sure) }
    @Test fun trainsFromTheBeachMissCentral() { val x = l.first { it.no == "43901" }; assertEquals(listOf("MSB", "RPM", "WST", "VJM", "PER", "AVD"), x.stops.map { it.c }) }
    @Test fun firstAndLast() { val (a, b) = Suburb.ends(l, "MSB", "TBM", mon)!!; assertEquals("40101", a.service.no); assertEquals("40103", b.service.no); assertNull(Suburb.ends(l, "TBM", "MSB", mon)) }
    @Test fun brokenListsMakeNoTrain() { for (b in listOf(LocalBook(), LocalBook("x", emptyList()), LocalBook("x", listOf(pair("MSB", "TBM", false, run("40107", 500, 490), run("40109", 500, 900), LocalRun("40111"))), ), LocalBook("x", listOf(pair("MSB", "XXX", false, run("40107", 500, 540)))))) assertEquals(emptyList<CityService>(), Suburb.services(b, city, all)) }

    @Test fun kilometres() { val d = Suburb.km(city, all, "MSB", "TBM")!!; assertTrue("$d", d in 25.0..32.0); assertEquals(d, Suburb.km(city, all, "TBM", "MSB")!!, .001); assertEquals(0.0, Suburb.km(city, all, "TBM", "TBM")!!, .001); val far = Suburb.km(city, all, "TBM", "AVD")!!; assertTrue("over the beach: $far", far > d + 15); assertNull(Suburb.km(city, all, "TBM", "MDU")); assertEquals("MASS", Suburb.own(city, "MAS")); assertNull(Suburb.own(city, "MDU")) }
    @Test fun fares() { fun one(km: Double) = Fares.of(km).also { assertEquals("$km", 1, it.size) }.single()
        assertEquals(5, one(3.0).second); assertEquals(10, one(28.0).second); assertEquals(15, one(58.0).second); assertEquals(20, one(73.0).second); assertEquals(100, one(18.0).month); assertEquals(185, one(28.0).month); assertEquals(270, one(18.0).quarter); assertEquals(500, one(28.0).quarter)
        assertEquals("on the edge of a step both are given", 2, Fares.of(20.2).size); assertEquals("where both steps cost the same", listOf(5), Fares.of(9.8).map { it.second }.distinct()); assertEquals(emptyList<Fares.Fare>(), Fares.of(90.0)); assertEquals(5, Fares.of(.0).first().second)
        for (k in 1..74) for (f in Fares.of(k.toDouble())) { assertTrue(f.second <= f.first && f.first <= f.ac && f.month <= f.monthFirst && f.monthFirst <= f.monthAc && f.quarter < f.month * 3); assertEquals(0, f.first % 5); assertEquals(0, f.monthAc % 5) } }

    private val metro = City(listOf(CityLine("blue", "Blue", listOf("M1", "M2"))), stations = listOf(Station("M1", "Guindy Metro", null, 13.0090, 80.2125), Station("M2", "Airport", null, 12.9810, 80.1640)))
    private val bus = J.decodeFromString(BusFile.serializer(), """{"date":"2026-04","stops":["Avadi Bus Stand|13.1160|80.1015","Perambur Bus Stand|13.1085|80.2445"],"routes":[["70X","0 1",300,1300,50,55],["70X","1 0",300,1300,50,55]]}""")
    private val way = WayFinder(city, metro, bus, all, l)
    private fun spot(id: String) = way.spots.first { it.id == id }
    @Test fun aLocalTrainWithItsRealTime() { val w = way.ways(spot("MSB"), spot("TBM"), 1, 470).first(); assertEquals(1, w.rides.size); assertEquals(Mode.LOCAL, w.rides[0].mode); assertTrue(w.rides[0].sure); assertEquals(480, w.dep); assertEquals(541, w.arr); assertEquals(0, w.changes) }
    @Test fun trainThenMetro() { val w = way.ways(spot("MSB"), spot("M2"), 1, 470).first(); assertEquals(listOf(Mode.LOCAL, Mode.METRO), w.rides.map { it.mode }); assertEquals("GDY", w.rides[0].to.id); assertEquals("M1", w.rides[1].from.id); assertEquals(1, w.changes); assertTrue(w.legs.zipWithNext().all { (a, b) -> b.dep >= a.arr }); assertFalse("the metro prints no times", w.rides[1].sure) }
    @Test fun aBusWhereNoTrainGoes() { val w = way.ways(spot("PER"), spot("AVD"), 1, 700); assertTrue(w.any { x -> x.rides.any { it.mode == Mode.BUS && it.name == "70X" } }) }
    @Test fun aShortWayIsWalked() { val w = way.ways(spot("GDY"), spot("M1"), 1, 600).first(); assertEquals(listOf(Mode.WALK), w.legs.map { it.mode }); assertEquals(emptyList<WayFound>(), way.ways(spot("GDY"), spot("GDY"), 1, 600)) }
    @Test fun namesAreFoundWithSlips() { assertEquals("TBM", way.find("tambarm").first().id); assertEquals("GDY", way.find("கிண்டி").first().id); assertEquals(emptyList<Spot2>(), way.find("t")); assertTrue(way.find("Avadi").map { it.mode }.containsAll(listOf(Mode.LOCAL, Mode.BUS))) }
    @Test fun nothingGoesFromTheSea() { assertEquals(emptyList<WayFound>(), way.ways(way.at(12.0, 82.0, "Sea"), spot("TBM"), 1, 600)) }
}
