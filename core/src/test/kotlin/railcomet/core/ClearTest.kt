package railcomet.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClearTest {
    private fun ByteArray.at(i: Int) = this[i].toInt() and 255
    @Test fun aPictureGrowsWithoutMoving() {
        val p = ByteArray(40 * 20) { if (it % 40 < 20) 0 else 255.toByte() }; val (q, w, h) = Clear.larger(p, 40, 20, 2f); assertEquals(80 to 40, w to h)
        for (y in 0 until h) { assertEquals(0, q.at(y * w + 30)); assertEquals(255, q.at(y * w + 50)) }; assertTrue(q.at(39) < q.at(40)); assertArrayEquals(p, Clear.larger(p, 40, 20, 1f).first)
    }
    @Test fun aSoftEdgeBecomesClearAndAnEvenPlaceStays() {
        val p = ByteArray(60 * 9) { val x = it % 60; (if (x < 25) 80 else if (x > 34) 170 else 80 + (x - 25) * 10).toByte() }; val q = Clear.sharper(p, 60, 9); val row = 4 * 60
        assertTrue("${q.at(row + 26)}", q.at(row + 26) < p.at(row + 26)); assertTrue("${q.at(row + 33)}", q.at(row + 33) > p.at(row + 33)); assertEquals(80.0, q.at(row + 2).toDouble(), 2.0); assertEquals(170.0, q.at(row + 57).toDouble(), 2.0)
    }
    @Test fun aLargePictureStaysWithinThePhone() {
        assertEquals(2f, Clear.times(1786, 2300)); assertEquals(1.5f, Clear.times(2400, 3200)); assertEquals(1f, Clear.times(3000, 4700)); assertEquals(1f, Clear.times(9000, 100)); Clear.sharper(ByteArray(1), 1, 1); assertEquals(4, Clear.larger(ByteArray(1), 1, 1, 2f).first.size)
    }
}
