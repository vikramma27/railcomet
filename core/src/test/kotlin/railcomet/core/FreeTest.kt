package railcomet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class FreeTest {
    private val now = Instant.parse("2027-01-04T11:30:00Z")
    @Test fun whatIsLeft() { val f = Free("live", 73, 950); assertEquals(877, f.left); assertEquals(877f / 950, f.share, .0001f); assertEquals(0, Free("live", 960, 950).left); assertEquals(0f, Free("live").share, 0f) }
    @Test fun whenItStartsAnew() {
        val at = "2027-01-27T00:00:00+05:30"; val d = day(java.time.LocalDate.parse("2027-01-27")); assertEquals("Starts anew on $d", Free("live", 1, 1000, 0, at).renews()); assertEquals("1,000 of the total start anew on $d, the rest came once", Free("board", 1, 11_000, 10_000, at).renews())
        assertEquals("These came once and are not refilled", Free("pnr", 1, 10_000, 10_000).renews()); assertEquals("Starts anew every midnight", Free("sky", 1, 2000, 0, at, true).renews()); assertNull(Free("live", 1, 1000).renews())
    }
    @Test fun whenItOpens() {
        fun of(s: String?) = Free("live", opensAt = s).opens(now)
        assertEquals("From 18:05", of("2027-01-04T18:05:00+05:30")); assertEquals("From midnight", of("2027-01-05T00:00:00+05:30")); assertEquals("From ${day(java.time.LocalDate.parse("2027-01-27"))}", of("2027-01-27T00:00:00+05:30")); assertEquals("Not now", of(null))
    }
}
