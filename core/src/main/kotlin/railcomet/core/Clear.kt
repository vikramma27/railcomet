package railcomet.core

/** Makes a grey picture larger and its edges sharper, so that a small or blurred square code can be read. Bytes are 0 for black to 255 for white. */
object Clear {
    private const val LONG = 4800
    /** How much larger: twice, but never more than a phone can hold. */
    fun times(w: Int, h: Int): Float = minOf(2f, LONG / maxOf(w, h, 1).toFloat()).let { if (it > 1.05f) it else 1f }

    fun larger(p: ByteArray, w: Int, h: Int, k: Float): Triple<ByteArray, Int, Int> {
        if (k <= 1f) return Triple(p, w, h)
        val nw = (w * k).toInt(); val nh = (h * k).toInt(); val out = ByteArray(nw * nh)
        // The place of each new dot between two old ones, in 256ths, worked out once for a row.
        val at = IntArray(nw) { x -> (((x + .5f) / k - .5f).coerceIn(0f, (w - 1).toFloat()) * 256).toInt() }
        for (y in 0 until nh) {
            val fy = (((y + .5f) / k - .5f).coerceIn(0f, (h - 1).toFloat()) * 256).toInt(); val a = (fy shr 8) * w; val b = minOf((fy shr 8) + 1, h - 1) * w; val v = fy and 255; val row = y * nw
            for (x in 0 until nw) { val i = at[x] shr 8; val j = minOf(i + 1, w - 1); val u = at[x] and 255
                val top = (p[a + i].toInt() and 255) * (256 - u) + (p[a + j].toInt() and 255) * u; val low = (p[b + i].toInt() and 255) * (256 - u) + (p[b + j].toInt() and 255) * u
                out[row + x] = ((top * (256 - v) + low * v) shr 16).toByte() }
        }
        return Triple(out, nw, nh)
    }

    /** Each dot is moved away from the mean of its surroundings. */
    fun sharper(p: ByteArray, w: Int, h: Int): ByteArray {
        val soft = p.copyOf(); val line = ByteArray(maxOf(w, h))
        repeat(2) { for (y in 0 until h) mean(soft, y * w, 1, w, line); for (x in 0 until w) mean(soft, x, w, h, line) }
        for (i in p.indices) soft[i] = ((5 * (p[i].toInt() and 255) - 3 * (soft[i].toInt() and 255)) / 2).coerceIn(0, 255).toByte()
        return soft
    }
    /** The mean of seven neighbours along one line of the picture, in place. */
    private fun mean(p: ByteArray, from: Int, step: Int, n: Int, line: ByteArray) {
        for (i in 0 until n) line[i] = p[from + i * step]
        var sum = 0; for (i in -3..3) sum += line[i.coerceIn(0, n - 1)].toInt() and 255
        for (i in 0 until n) { p[from + i * step] = (sum / 7).toByte(); sum += (line[minOf(i + 4, n - 1)].toInt() and 255) - (line[maxOf(i - 3, 0)].toInt() and 255) }
    }
}
