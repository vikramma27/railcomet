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
    @Test fun mastsFarFromTheLineAreRejected() = assertFalse(tracker().add(Fix(13.6, 79.4, 3000.0, t(900), null, Guide.TOWER)))
    @Test fun wrongTrainIsNoticed() { val k = tracker(); k.add(gps(100.0, 900)); for (i in 1..3) k.add(Fix(12.3, 78.5 - i * .05, 20.0, t(900 + i), 25.0)); assertTrue(k.now(t(904)).offRoute); assertNotNull(k.now(t(904)).warn); k.add(gps(106.0, 906)); assertFalse(k.offRoute) }
    @Test fun oneBadFixIsNotAWrongTrain() { val k = tracker(); k.add(gps(100.0, 900)); k.add(Fix(12.3, 78.5, 20.0, t(901), 25.0)); assertFalse(k.offRoute) }
    @Test fun aSwitchedOffAlarmStaysQuiet() { val k = tracker(); k.add(gps(end - 5, 1265)); assertFalse(WakeRule.check(k, plan.copy(on = false), t(1265)).ring) }
    @Test fun masts() {
        val a = Masts.learn(null, "LTE-404-40-1-2", 11.0, 79.0, 1); val b = Masts.learn(a, a.id, 11.02, 79.0, 2); assertEquals(2, b.n); assertEquals(11.01, b.lat, .001); assertEquals(1, Masts.learn(b, a.id, 13.0, 80.0, 3).n); assertNull(Masts.fix(emptyList(), t(900)))
        val f = Masts.fix(listOf(b, Mast("x", 11.03, 79.02), Mast("far", 20.0, 75.0)), t(900))!!; assertEquals(11.02, f.lat, .03)
        val c = Masts.openCellId("LTE,404,40,1234,567890,0,78.12,9.92,2500,14,1,1500000000,1700000000,0")!!; assertEquals("LTE-404-40-1234-567890", c.id); assertEquals(9.92, c.lat, 1e-6); assertNull(Masts.openCellId("radio,mcc,net,area,cell,unit,lon,lat,range,samples,changeable,created,updated,averageSignal"))
    }
    @Test fun routeFollowsTheMap() { val n = Network(Net(mapOf("MS" to listOf(13.0783, 80.2609), "TBM" to listOf(12.9249, 80.1185)), listOf(Edge("TBM", "MS", 27.0, pts = listOf(listOf(12.9249, 80.1185), listOf(13.01, 80.2), listOf(13.0783, 80.2609))))), STN); val r = n.route(listOf("MS", "TBM"))!!; assertTrue(r.pts.size >= 4); assertTrue(r.snap(13.01, 80.2).off < .05) }
}
