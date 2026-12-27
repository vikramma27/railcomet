package railcomet.core

import org.junit.Assert.*
import org.junit.Test

/** The plans in the app against the plans as they were collected (coaches.tsv), and against numbers read from printed tickets. */
class CoachTest {
    private val tsv = CoachTest::class.java.getResource("/coaches.tsv")!!.readText().lines().filter { it.isNotEmpty() && it[0] != '#' }.map { it.split('\t') }
    private val word = mapOf("W" to "WS", "M" to "MS", "A" to "AS"); private fun plan(l: List<String>) = l.drop(2).map { bay -> bay.split(' ').map { x -> val n = x.takeWhile(Char::isDigit); n.toInt() to x.drop(n.length).let { word[it] ?: it } } }
    private fun types(id: String): List<Coach> = when { id.startsWith("3A_GARIB") -> Coaches.types(null, null, "3A", "G1"); id == "CC_GARIBRATH_102" -> Coaches.types(null, null, "CC", "J1"); id.startsWith("CC_VB") -> Coaches.types("20627", "Vande Bharat Express", "CC", "C3"); id == "CC_DOUBLEDECKER_120" -> Coaches.types("22625", null, "CC", "C1")
        id.startsWith("HA") -> Coaches.types(null, null, id.takeLast(2), "HA1"); id.startsWith("HB") -> Coaches.types(null, null, id.takeLast(2), "HB1"); id.startsWith("AB") -> Coaches.types(null, null, id.takeLast(2), "AB1"); id == "FC_22" -> Coaches.types(null, null, "FC", "F1"); else -> Coaches.types(null, null, id.take(2), null) }

    @Test fun everyCollectedPlanIsInTheApp() { val l = tsv.filter { it[0] != "ticket" }; assertTrue(l.size > 35)
        for (x in l) { val want = plan(x); val has = types(x[0]).map { c -> c.bays.map { b -> b.map { it.no to it.spot!!.name } } }; assertTrue("${x[0]} is missing", want.map { it.toSet() } in has.map { c -> c.map { it.toSet() } }) } }
    @Test fun numbersRunWithoutGaps() = tsv.filter { it[0] != "ticket" }.flatMap { types(it[0]) }.forEach { c -> assertEquals((1..c.size).toList(), c.berths.map { it.no }.sorted().toList()) }
    @Test fun printedTicketsAgree() = tsv.filter { it[0] == "ticket" }.forEach { (_, cls, coach, no, said) -> val c = if (cls == "AC3") "3A" else cls
        val x = Coaches.seat(null, null, c, coach, no.toInt(), said)!!; assertTrue("$coach $no $said fits no plan", x.types.isNotEmpty()); val y = Coaches.seat(null, null, c, coach, no.toInt())!!; y.spot?.let { assertTrue("$coach $no is $said, not $it", it in Spot.of(said, seats = c in setOf("CC", "2S", "EC"))!!) } }

    private fun at(cls: String?, coach: String?, no: Int, word: String? = null, name: String? = null, train: String? = null) = Coaches.seat(train, name, cls, coach, no, word)
    @Test fun sleeperBaysOfEight() { val x = at("SL", "S5", 42)!!; assertEquals(Spot.MB, x.spot); assertEquals(5, x.part); assertTrue(x.sure); assertEquals(listOf(41, 42, 43, 44, 45, 46, 47, 48), x.draw!!.with(42)!!.map { it.no }); assertEquals(listOf(0, 0, 0, 1, 1, 1, 2, 2), x.draw!!.with(42)!!.map { it.wall }); assertEquals("Middle berth", x.words)
        assertEquals(Spot.SL, at("SL", "S1", 7)!!.spot); assertEquals(Spot.SU, at("SL", "S1", 80)!!.spot); assertEquals(80, at("SL", "S1", 80)!!.types.single().size) }
    @Test fun numbersNoCoachHasAreNotMovedIntoOne() { for ((c, n) in listOf("S1" to 81, "B1" to 73, "A1" to 55, "H1" to 25)) { val x = at(null, c, n)!!; assertNull(x.spot); assertNull(x.draw); assertNull(x.words) }; assertNull(at("SL", "S1", 0)); assertNull(at("SL", "S1", -1)); assertNull(Coaches.seat(null, null, "SL", "S1", null)) }
    @Test fun whereCoachTypesDisagreeNothingIsClaimed() { for (n in listOf(45, 46, 51, 52)) { val x = at("2A", "A1", n)!!; assertNull("$n", x.spot); assertNull(x.draw); assertNull(x.words) }
        assertEquals(Spot.SL, at("2A", "A1", 45, "SL")!!.spot); assertEquals(46, at("2A", "A1", 45, "SIDE LOWER")!!.draw!!.size); assertEquals(Spot.LB, at("2A", "A1", 45, "LB")!!.spot); assertEquals(Spot.LB, at("2A", "A1", 49)!!.spot); assertFalse(at("2A", "A1", 49)!!.sure) }
    @Test fun printedWordWinsAndAContradictionDrawsNothing() { val x = at("3A", "B1", 14, "LOWER")!!; assertEquals(Spot.LB, x.spot); assertNull(x.draw); assertTrue(x.types.isEmpty()) }
    @Test fun slIsAClassAndABerth() { assertEquals(Spot.SL, at("SL", "S6", 47, "SL")!!.spot); assertEquals(Spot.MB, at("SL", "S6", 42, null)!!.spot) }
    @Test fun oldAndNewGaribRath() { assertEquals(Spot.SL, at("3A", "G3", 7)!!.spot); assertNull(at("3A", "G3", 8)!!.spot); assertEquals(Spot.SM, at("3A", "G3", 8, "SM")!!.spot); assertEquals(81, at("3A", "G3", 8, "SM")!!.draw!!.size); assertEquals(Spot.SU, at("3A", "G3", 8, "SU")!!.spot) }
    @Test fun firstClassCabins() { val x = at("1A", "H1", 3)!!; assertEquals("A", x.cabin); assertEquals(Spot.LB, x.spot); val y = at("1A", "H1", 6)!!; assertEquals(Spot.UB, y.spot); assertNull("the letter differs between coach types", at("1A", "H1", 7)!!.cabin); assertEquals("B", y.cabin) }
    @Test fun halfCoachesHaveTwoClassesWithTheirOwnNumbers() { assertEquals(Spot.UB, at("1A", "HA1", 2)!!.spot); assertEquals(Spot.SL, at("2A", "HA1", 5)!!.spot); assertEquals(Spot.LB, at("1A", "HA1", 5)!!.spot); assertEquals(Spot.MB, at("3A", "AB1", 5)!!.spot); assertEquals(Spot.SL, at("2A", "AB1", 5)!!.spot); assertTrue(at(null, "AB1", 5)!!.types.isEmpty()) }
    @Test fun chairCars() { val w = at("CC", "C5", 20)!!; assertEquals(Spot.WS, w.spot); assertEquals("the fifth row, counted from 0", 4, w.part); val m = at("CC", "C5", 21)!!; assertNull(m.spot); assertEquals("Not at a window", m.words); assertEquals(listOf(20, 21, 22, 23, 24), m.draw!!.with(21)!!.map { it.no }); assertNull(m.agreed(23)); assertEquals(Spot.WS, m.agreed(24))
        assertEquals(setOf(Spot.MS, Spot.AS), Spot.of("NO CHOICE", seats = true)); assertEquals(Spot.WS, at("CC", "C5", 20, "WINDOW SIDE")!!.spot); assertEquals("Not at a window", at("CC", "C5", 21, "NO CHOICE")!!.words) }
    @Test fun secondSitting() { val x = at("2S", "D4", 42)!!; assertEquals(Spot.WS, x.spot); assertNotNull(x.draw); assertFalse(x.sure); assertNull(at("2S", "D4", 43)!!.spot); assertNull(at("2S", "D4", 43)!!.draw); assertEquals(Spot.WS, at("2S", "D4", 43, "WINDOW SIDE")!!.spot); assertNotNull(at("2S", "D4", 43, "WINDOW SIDE")!!.draw); assertTrue(at("2S", "D4", 5, name = "Coimbatore Jan Shatabdi")!!.types.isEmpty()) }
    @Test fun vandeBharat() { assertEquals(Spot.WS, at("CC", "C8", 34, name = "Vande Bharat Express")!!.spot); val s = at("3A", "B4", 12, name = "Vande Bharat Sleeper")!!; assertNull(s.spot); assertTrue(s.types.isEmpty()); assertEquals(Spot.UB, at("3A", "B4", 12, "UPPER", "Vande Bharat Sleeper")!!.spot); assertTrue(at("2A", "A1", 1, train = "27575")!!.types.isEmpty()) }
    @Test fun doubleDecker() { assertEquals(Spot.WS, at("CC", "C2", 120)!!.spot); assertEquals(Spot.WS, at("CC", "C2", 16, train = "22625")!!.spot); assertNull(at("CC", "C2", 121)!!.spot) }
    @Test fun theCoachLetterCountsMoreThanTheClassOnTheTicket() { assertEquals(Spot.SL, at("SL", "A1", 5)!!.spot); assertEquals("3E", Coaches.classOf("M1")); assertNull(Coaches.classOf("HA1")); assertNull(at("SL", "GEN", 5)); assertTrue(Coaches.open("UR1")); assertEquals("EC", Coaches.classOf("E1")); assertNull(Coaches.classOf(null)) }
    @Test fun berthWords() { assertEquals(setOf(Spot.SU), Spot.of("side  upper")); assertEquals(setOf(Spot.MB), Spot.of("MIDDLE")); assertEquals(setOf(Spot.MS), Spot.of("MIDDLE", seats = true)); assertNull(Spot.of("CB")); assertNull(Spot.of(null)); assertNull(Spot.of("GN")) }
}
