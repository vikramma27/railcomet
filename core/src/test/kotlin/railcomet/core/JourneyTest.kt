package railcomet.core

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class JourneyTest {
    private val route = Network(Net(), STN).route(DAYTRAIN.stops.map { it.c })!!; private val day = at("2027-01-04T00:00:00+05:30")
    private fun t(min: Int): Instant = day.plusSeconds(min * 60L); private fun tracker(delay: Int = 0) = Tracker(route, DAYTRAIN, day, delay)
    private fun gps(km: Double, min: Int, acc: Double = 20.0, sp: Double? = 25.0): Fix { val p = route.at(km); return Fix(p[0], p[1], acc, t(min), sp) }
    private fun mast(km: Double, min: Int): Fix { val p = route.at(km); return Fix(p[0] + .01, p[1] + .01, 3000.0, t(min), null, Guide.TOWER) }
    private val end = route.km("MDU")!!; private val plan = AlarmPlan("MDU", 30.0, 25)

    @Test fun gpsFirstThenMastsThenTimetable() {
        val k = tracker(); assertEquals(Guide.TIMETABLE, k.now(t(900)).guide); val tpj = route.km("TPJ")!!
        assertTrue(k.add(gps(tpj, 1105))); assertEquals(Guide.GPS, k.now(t(1106)).guide); assertTrue(k.add(mast(tpj + 12, 1112))); assertEquals(Guide.TOWER, k.now(t(1113)).guide); assertEquals(Guide.TIMETABLE, k.now(t(1130)).guide)
    }
    @Test fun missingDistancesKeepTheOrderOfTheStops() {
        val net = Network(Net(), STN); val last = DAYTRAIN.stops.lastIndex; fun km(keep: Set<Int>, by: Double = 1.0) = net.measured(DAYTRAIN.copy(stops = DAYTRAIN.stops.mapIndexed { i, s -> s.copy(km = if (i in keep) route.km(s.c)!! * by else null) })).stops.map { it.km!! }
        for ((name, l) in listOf("none" to km(emptySet()), "first two, longer than the map" to km(setOf(0, 1), 1.4), "both ends" to km(setOf(0, last), 1.4), "last" to km(setOf(last)))) assertEquals(name, l.sorted().distinct(), l)
        assertEquals("gaps are shared out in proportion", route.km(DAYTRAIN.stops[1].c)!! * 1.4, km(setOf(0, last), 1.4)[1], .2); assertEquals("nothing missing, nothing changed", DAYTRAIN, net.measured(DAYTRAIN))
    }
    /** Two hours in a bag without any signal, and the first good fix must count at once. */
    @Test fun afterALongSilenceTheFirstFixCounts() { val k = tracker(); assertTrue(k.add(gps(100.0, 900))); assertTrue(k.add(gps(280.0, 1020))); assertFalse(k.offRoute); assertEquals(280.0, k.now(t(1020)).km, 2.0); assertFalse("but not a jump in one minute", k.add(gps(400.0, 1021))) }
    @Test fun ringsAtTheDistance() { val k = tracker(); k.add(gps(end - 60, 1225)); assertFalse(WakeRule.check(k, plan.copy(minutes = 5), t(1225)).ring); k.add(gps(end - 29, 1240)); val c = WakeRule.check(k, plan.copy(minutes = 5), t(1240)); assertTrue(c.ring); assertEquals(Guide.GPS, c.guide) }
    @Test fun ringsAtTheTimeWhenThatComesFirst() { val k = tracker(); k.add(gps(end - 20, 1250)); assertTrue(WakeRule.check(k, AlarmPlan("MDU", 5.0, 40), t(1250)).ring) }
    @Test fun mastsRingWithMobileDataOff() { val k = tracker(); k.add(mast(end - 70, 1215)); assertFalse(WakeRule.check(k, plan.copy(minutes = 5), t(1215)).ring); k.add(mast(end - 32, 1240)); val c = WakeRule.check(k, plan.copy(minutes = 5), t(1240)); assertTrue(c.ring); assertEquals(Guide.TOWER, c.guide) }
    @Test fun nothingAtAllRingsEarlyOnTheTimetable() { val k = tracker(20); assertFalse(WakeRule.check(k, plan, t(1200)).ring); val c = WakeRule.check(k, plan, t(1251)); assertTrue(c.ring); assertEquals(Guide.TIMETABLE, c.guide); assertTrue(c.why.contains("early")) }
    @Test fun signalLostNearTheStopStillRings() { val k = tracker(); k.add(gps(end - 55, 1235)); val rang = (1236..1290).first { WakeRule.check(k, plan.copy(minutes = 10), t(it)).ring }; assertTrue("rang at $rang", rang < 1270) }
    @Test fun aRealPositionCorrectsTheDelay() { val k = tracker(); k.add(gps(route.km("TPJ")!!, 1150)); assertEquals(47.5, k.delayMin.toDouble(), 4.0); assertEquals(t(1270 + k.delayMin), k.eta("MDU")) }
    @Test fun aFarMastIsRejected() { val k = tracker(); k.add(gps(100.0, 900)); assertFalse(k.add(mast(400.0, 905))); assertEquals(100.0, k.now(t(900)).km, 2.0); assertTrue(k.add(mast(106.0, 906))) }
    /** A list made years ago holds masts that have moved. One of them alone may neither ring the alarm early nor hold it back. */
    @Test fun oneWronglyListedMastIsNotBelieved() {
        fun old(km: Double, min: Int) = mast(km, min).copy(sure = false)
        val tpj = route.km("TPJ")!!
        val k = tracker(); assertFalse("the very first mast says the train is almost there", k.add(old(end - 5, 900))); assertFalse(WakeRule.check(k, plan, t(900)).ring); assertFalse("still the same mast", k.add(old(end - 5, 902)))
        assertFalse("the next one is somewhere else", k.add(old(tpj - 40, 1060))); assertTrue("and the one after that agrees with it", k.add(old(tpj - 33, 1064))); assertEquals(Guide.TOWER, k.now(t(1064)).guide); assertEquals(tpj - 33, k.now(t(1064)).km, 2.0)
        val m = tracker(); assertTrue("two masts at once agree with each other", m.add(mast(tpj, 1105)))
        // Even a pair can be wrong. Four in a row that fit a moving train win against it.
        val n = tracker(); assertTrue(n.add(mast(40.0, 1105))); for (i in 0..2) assertFalse(n.add(mast(tpj + 5 * i, 1106 + 3 * i))); assertTrue(n.add(mast(tpj + 15, 1115)))
    }
    @Test fun mastsFarFromTheLineAreRejected() = assertFalse(tracker().add(Fix(13.6, 79.4, 3000.0, t(900), null, Guide.TOWER)))
    @Test fun wrongTrainIsNoticed() { val k = tracker(); k.add(gps(100.0, 900)); for (i in 1..3) k.add(Fix(12.3, 78.5 - i * .05, 20.0, t(900 + i), 25.0)); assertTrue(k.now(t(904)).offRoute); assertNotNull(k.now(t(904)).warn); k.add(gps(106.0, 906)); assertFalse(k.offRoute) }
    @Test fun oneBadFixIsNotAWrongTrain() { val k = tracker(); k.add(gps(100.0, 900)); k.add(Fix(12.3, 78.5, 20.0, t(901), 25.0)); assertFalse(k.offRoute) }
    /** "90 minutes late" heard five hours ago: the train may have made up most of it, and nobody could tell the phone. */
    @Test fun anOldDelayIsTrustedLessAndLess() {
        val k = Tracker(route, DAYTRAIN, day, 90, t(800)); assertEquals(90, k.trusted(t(800))); assertEquals(60, k.trusted(t(920))); assertEquals(0, k.trusted(t(1270))); assertEquals("the page still shows what was heard", t(1360), k.eta("MDU")); assertEquals("nobody knows when", 90, Tracker(route, DAYTRAIN, day, 90).trusted(t(1270))); assertEquals("early stays early", -10, Tracker(route, DAYTRAIN, day, -10, t(800)).trusted(t(1270)))
        val at = WakeRule.byClock(t(1270), 90, t(800), 40); assertTrue("rings before a train that made it all up", at.isAfter(t(1229)) && at.isBefore(t(1271))); assertEquals(t(1230), WakeRule.byClock(t(1270), 90, t(400), 40)); assertEquals(t(1320), WakeRule.byClock(t(1270), 90, null, 40)); assertEquals("heard a moment ago", 1318.0, (WakeRule.byClock(t(1270), 90, t(1310), 40).epochSecond - day.epochSecond) / 60.0, 1.0)
        assertTrue("and the same moment by both rules", (1200..1360).first { WakeRule.check(Tracker(route, DAYTRAIN, day, 90, t(800)), plan.copy(km = 1.0), t(it)).ring } in 1225..1262)
    }
    /** A small stop that is not on the map lies between its neighbours. It is not the end of the line. */
    @Test fun aStopThatIsNotOnTheMapIsStillRungFor() {
        val x = DAYTRAIN.copy(stops = DAYTRAIN.stops.take(5) + Stop("ZZZ", 1140, 1142, 380.0) + DAYTRAIN.stops.drop(5)); val r = Network(Net(), STN).route(x.stops.map { it.c })!!; assertNull(r.km("ZZZ")); val at = r.km(x, "ZZZ")!!; assertTrue(at > r.km("TPJ")!! && at < r.km("DG")!!); assertNull(r.km(x, "QQQ")); assertEquals(r.km("TPJ")!!, r.km(x, "TPJ")!!, 0.0)
        val k = Tracker(r, x, day); fun put(km: Double, min: Int) { val p = r.at(km); k.add(Fix(p[0], p[1], 20.0, t(min), 25.0)) }; put(at - 60, 1100); assertFalse(WakeRule.check(k, AlarmPlan("ZZZ", 20.0, 10), t(1100)).ring); put(at - 19, 1125); assertTrue(WakeRule.check(k, AlarmPlan("ZZZ", 20.0, 5), t(1125)).ring)
        val end = DAYTRAIN.copy(stops = DAYTRAIN.stops + Stop("ZZZ", 1300, null, 520.0)); assertEquals(route.km("MDU")!! + 27, route.km(end, "ZZZ")!!, .1); val first = DAYTRAIN.copy(stops = listOf(Stop("ZZZ", null, 780, null)) + DAYTRAIN.stops); assertEquals(0.0, route.km(first, "ZZZ")!!, .1)
        assertTrue("by the clock too", WakeRule.check(Tracker(route, end, day), AlarmPlan("ZZZ", 5.0, 25), t(1262)).ring)
    }
    @Test fun theAlarmCanBePutOffOnlyWhileThereIsTime() { assertEquals(10, WakeRule.later(40.0)); assertEquals(7, WakeRule.later(12.5)); assertNull(WakeRule.later(7.0)); assertNull(WakeRule.later(-3.0)) }
    @Test fun aSwitchedOffAlarmStaysQuiet() { val k = tracker(); k.add(gps(end - 5, 1265)); assertFalse(WakeRule.check(k, plan.copy(on = false), t(1265)).ring) }
    @Test fun masts() {
        val a = Masts.learn(null, "LTE-404-40-1-2", 11.0, 79.0, 1); val b = Masts.learn(a, a.id, 11.02, 79.0, 2); assertEquals(2, b.n); assertEquals(11.01, b.lat, .001); assertEquals(1, Masts.learn(b, a.id, 13.0, 80.0, 3).n); assertNull(Masts.fix(emptyList(), t(900)))
        val f = Masts.fix(listOf(b, Mast("x", 11.03, 79.02), Mast("far", 20.0, 75.0)), t(900))!!; assertEquals(11.02, f.lat, .03)
        // Packed by data/build_masts.py: a 4G mast, found through any of its cells, and a 2G cell.
        val book = MastBook("4d415354533100000002b24ad83ada8237ced95671538cc84da249645a2a53494d4fdf0a".chunked(2).map { it.toInt(16).toByte() }.toByteArray()); assertEquals(2, book.size); val c = book.find("LTE-404-40-1234-567890")!!; assertEquals("LTE-404-40-1234-567890", c.id); assertEquals(9.92, c.lat, 1e-5); assertEquals(78.12, c.lon, 1e-5); assertEquals(2500.0, c.range, .1); assertNotNull(book.find("LTE-404-40-99-567811")); assertNull(book.find("LTE-404-40-1234-568100"))
        assertEquals(13.08, book.find("GSM-404-64-7-9")!!.lat, 1e-5); assertNull(book.find("GSM-404-64-7-8")); assertEquals(0, MastBook(ByteArray(0)).size); assertNull(MastBook("not a list".toByteArray()).find("x"))
    }
    @Test fun routeFollowsTheMap() { val n = Network(Net(mapOf("MS" to listOf(13.0783, 80.2609), "TBM" to listOf(12.9249, 80.1185)), listOf(Edge("TBM", "MS", 27.0, pts = listOf(listOf(12.9249, 80.1185), listOf(13.01, 80.2), listOf(13.0783, 80.2609))))), STN); val r = n.route(listOf("MS", "TBM"))!!; assertTrue(r.pts.size >= 4); assertTrue(r.snap(13.01, 80.2).off < .05) }
}
