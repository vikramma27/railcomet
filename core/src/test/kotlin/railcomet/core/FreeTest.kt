package railcomet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class FreeTest {
    private val now = Instant.parse("2027-01-04T11:30:00Z")
    @Test fun whatIsLeft() { val f = Free("live", 73, 950); assertEquals(877, f.left); assertEquals(877f / 950, f.share, .0001f); assertEquals(0, Free("live", 960, 950).left); assertEquals(0f, Free("live").share, 0f) }
    private val at = "2027-01-27T00:00:00+05:30"; private val on = day(java.time.LocalDate.parse("2027-01-27"))
    @Test fun whenItRefills() {
        assertEquals("Refills on $on, in 23 days", Free("live", 1, 1000, 0, at).refills(now)); assertEquals("1,000 refill on $on, in 23 days. The rest came once", Free("board", 1, 11_000, 10_000, at).refills(now))
        assertEquals("Came once, does not refill", Free("pnr", 1, 10_000, 10_000).refills(now)); assertEquals("Refills at midnight, in 7 h 0 min", Free("sky", 1, 2000, 0, "2027-01-05T00:00:00+05:30", true).refills(now)); assertNull(Free("live", 1, 1000).refills(now))
        assertEquals("tomorrow", Refill.until(Instant.parse("2027-01-05T18:00:00Z"), now)); assertEquals("in 5 min", Refill.until(now.plusSeconds(300), now)); assertEquals("any moment now", Refill.until(now.minusSeconds(300), now))
    }
    @Test fun theNextRefillsInOrder() { val l = Refill.next(listOf(Free("live", 1, 1000, 0, at), Free("pnr", 1, 10, 10), Free("board", 1, 11, 10, at), Free("sky", 1, 5, 0, "2027-01-05T00:00:00+05:30", true)), now); assertEquals(listOf(listOf("sky"), listOf("live", "board")), l.map { (_, k) -> k.map { it.id } }) }
    @Test fun aRefillIsOnlySaidWhenItCame() {
        val old = Free("live", 900, 1000, 0, at, ready = true); val new = old.copy(used = 3, resetAt = "2027-02-27T00:00:00+05:30"); val was = Refill.waiting(listOf(old, Free("sky", 1, 5, 0, at, true), Free("pnr", 1, 10, 10))); assertEquals(mapOf("live" to at), was); val then = Instant.parse("2027-01-27T04:00:00Z")
        assertEquals(listOf(new), Refill.came(was, listOf(new), then)); assertEquals("the server still counts the old month", emptyList<Free>(), Refill.came(was, listOf(old), then)); assertEquals("not due yet", emptyList<Free>(), Refill.came(was, listOf(new), now)); assertEquals("never seen before", emptyList<Free>(), Refill.came(emptyMap(), listOf(new), then))
        assertEquals("nothing can be asked", emptyList<Free>(), Refill.came(was, listOf(new.copy(ready = false)), then)); assertEquals("once", emptyList<Free>(), Refill.came(Refill.waiting(listOf(new)), listOf(new), then))
    }
    @Test fun whenItOpens() {
        fun of(s: String?) = Free("live", opensAt = s).opens(now)
        assertEquals("From 18:05", of("2027-01-04T18:05:00+05:30")); assertEquals("From midnight", of("2027-01-05T00:00:00+05:30")); assertEquals("From ${day(java.time.LocalDate.parse("2027-01-27"))}", of("2027-01-27T00:00:00+05:30")); assertEquals("Not now", of(null))
    }
}
