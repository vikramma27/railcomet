package io.github.vikramma27.railcomet.alerts

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import io.github.vikramma27.railcomet.R
import railcomet.core.Lang
import railcomet.core.Special
import railcomet.core.t
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** The words on the picture of one special train. */
data class Words(val label: String, val card: Special.Card, /** Where it comes from and when it was said, never "a moment ago": a picture does not grow older by itself. */ val source: String, /** What the reminder for the booking says instead of the day. */ val booking: String?, /** Room for the running clock in the corner. */ val clock: Boolean = false) {
    /** Everything on the picture, for whoever has the phone read aloud. */
    fun aloud(way: String) = listOfNotNull(label, way, card.trains.joinToString(", ").ifEmpty { null }, booking, source).joinToString(". ")
}

/** Draws the night sky, the track and the comet of a new special train. The same hand draws the notification and the locked screen. */
class Poster(c: Context, private val d: Float) {
    private val face: Typeface = runCatching { ResourcesCompat.getFont(c, if (Lang.tamil) R.font.anek_tamil else R.font.anek_latin) }.getOrNull() ?: Typeface.DEFAULT
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG); private val pen = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    /** One for every weight. A pen that is told the same weight twice forgets it as soon as it gets its typeface again. */
    private val heavy = HashMap<Int, Typeface>(); private fun face(weight: Int): Typeface { return heavy.getOrPut(weight) { Paint().run { typeface = face; runCatching { fontVariationSettings = "'wght' $weight" }; typeface ?: face } } }
    fun ink(size: Float, weight: Int, color: Int, space: Float = 0f) = pen.apply { typeface = face(weight); textSize = size * d; this.color = color; letterSpacing = if (Lang.tamil) 0f else space; clearShadowLayer(); shader = null; alpha = Color.alpha(color) }
    /** Night above, the last light on the horizon. The same every time for one [seed], so a repeated notification does not flicker. */
    fun sky(k: Canvas, w: Float, h: Float, seed: Int, glowX: Float = .82f, glowY: Float = 1f, stars: Int = (w * h / (d * d) / 420).toInt(), /** Where words stand, stars are faint, or they look like dots between the letters. */ still: RectF? = null, shine: (Int) -> Float = { 1f }) {
        fill.color = Color.WHITE; fill.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(0xff050b19.toInt(), 0xff0c1c3e.toInt(), 0xff24386b.toInt()), floatArrayOf(0f, .58f, 1f), Shader.TileMode.CLAMP); k.drawRect(0f, 0f, w, h, fill)
        fill.color = Color.WHITE; fill.shader = RadialGradient(w * glowX, h * glowY, max(w, h) * .5f, intArrayOf(0xb0ff9a3d.toInt(), 0x50c25a6b, 0), floatArrayOf(0f, .42f, 1f), Shader.TileMode.CLAMP); k.drawRect(0f, 0f, w, h, fill); fill.shader = null
        val r = Random(seed); for (i in 0 until stars) { val x = r.nextFloat() * w; val y = r.nextFloat() * r.nextFloat() * h * glowY; val low = still != null && still.contains(x, y); val s = (.45f + r.nextFloat() * .9f) * d * (if (low) .7f else 1f); fill.color = Color.argb((255 * (.25f + .6f * r.nextFloat()) * shine(i) * (if (low) .3f else 1f)).toInt().coerceIn(0, 255), 255, 246, 226); k.drawCircle(x, y, s, fill) }
    }
    private val ridge = Path()
    /** Hills in front of the last light. */
    fun hills(k: Canvas, w: Float, base: Float, high: Float, seed: Int, color: Int, bottom: Float) {
        val r = Random(seed); val a = FloatArray(4) { r.nextFloat() * 6.28f }; ridge.rewind(); ridge.moveTo(0f, bottom); var x = 0f; while (x <= w + 4 * d) { val u = x / w; val y = .5f + .28f * sin(u * 5.1f + a[0]) + .16f * sin(u * 11.7f + a[1]) + .06f * sin(u * 27f + a[2]); ridge.lineTo(x, base - high * y); x += 4 * d }; ridge.lineTo(w, bottom); ridge.close(); fill.color = color; k.drawPath(ridge, fill)
    }
    /** The head at [x],[y], the tail behind it, [len] long, pointing back along [dx],[dy]. */
    fun comet(k: Canvas, x: Float, y: Float, r: Float, len: Float, dx: Float = -1f, dy: Float = 0f, light: Float = 1f) {
        if (light <= 0f) return; val tx = x + dx * len; val ty = y + dy * len; val nx = -dy; val ny = dx; val a = (255 * light).toInt().coerceIn(0, 255)
        fill.color = Color.WHITE; fill.shader = LinearGradient(x, y, tx, ty, intArrayOf(Color.argb(a, 255, 226, 150), Color.argb(a * 6 / 10, 255, 176, 60), Color.argb(0, 255, 140, 40)), floatArrayOf(0f, .3f, 1f), Shader.TileMode.CLAMP)
        ridge.rewind(); ridge.moveTo(x + nx * r * .85f, y + ny * r * .85f); ridge.quadTo((x + tx) / 2 + nx * r * .5f, (y + ty) / 2 + ny * r * .5f, tx, ty); ridge.quadTo((x + tx) / 2 - nx * r * .5f, (y + ty) / 2 - ny * r * .5f, x - nx * r * .85f, y - ny * r * .85f); ridge.close(); k.drawPath(ridge, fill)
        fill.color = Color.WHITE; fill.shader = RadialGradient(x, y, r * 3.4f, intArrayOf(Color.argb(a * 7 / 10, 255, 214, 120), Color.argb(a / 5, 255, 170, 60), 0), floatArrayOf(0f, .4f, 1f), Shader.TileMode.CLAMP); k.drawCircle(x, y, r * 3.4f, fill); fill.shader = null
        fill.color = Color.argb(a, 255, 248, 226); k.drawCircle(x, y, r * .82f, fill)
    }
    /** The line between the two stations, with a light at each end. [to] is how much of it is there already. */
    fun line(k: Canvas, x0: Float, x1: Float, y: Float, to: Float = 1f, both: Boolean = false) {
        val e = x0 + (x1 - x0) * to; fill.color = 0x38ffffff; fill.strokeWidth = 1.6f * d; k.drawLine(x0, y, x1, y, fill); fill.color = Color.WHITE; fill.shader = LinearGradient(x0, y, max(e, x0 + 1), y, 0x66ffbe3d, 0xffffd27a.toInt(), Shader.TileMode.CLAMP); fill.strokeWidth = 2.6f * d; fill.strokeCap = Paint.Cap.ROUND; if (to > 0) k.drawLine(x0, y, e, y, fill); fill.shader = null
        var x = x0 + 16 * d; while (x < x1 - 8 * d) { fill.color = if (x < e) 0x66ffd27a else 0x22ffffff; fill.strokeWidth = 1.2f * d; k.drawLine(x, y - 3 * d, x, y + 3 * d, fill); x += 12 * d }
        for ((p, on) in listOf(x0 to true, x1 to (to >= .98f))) { fill.color = if (on) 0xffffbe3d.toInt() else 0xff5d6f92.toInt(); k.drawCircle(p, y, 5 * d, fill); fill.color = 0xff0a1730.toInt(); k.drawCircle(p, y, 2.3f * d, fill) }
        if (both && to >= .98f) { fill.color = 0xffffd27a.toInt(); for ((p, s) in listOf((x0 + x1) / 2 - 9 * d to -1f, (x0 + x1) / 2 + 9 * d to 1f)) { ridge.rewind(); ridge.moveTo(p + s * 5 * d, y); ridge.lineTo(p - s * 3 * d, y - 5 * d); ridge.lineTo(p - s * 3 * d, y + 5 * d); ridge.close(); k.drawPath(ridge, fill) } }
    }
    fun wide(s: String) = pen.measureText(s)
    /** The largest size between [low] and [high] at which [s] fits into [w]; what still does not fit ends in three dots. */
    fun fit(s: String, w: Float, high: Float, low: Float, weight: Int, color: Int, space: Float = 0f): String { var z = high; ink(z, weight, color, space); while (z > low && wide(s) > w) { z -= .5f; ink(z, weight, color, space) }; return if (wide(s) <= w) s else TextUtils.ellipsize(s, pen, w, TextUtils.TruncateAt.END).toString() }
    fun put(k: Canvas, s: String, x: Float, y: Float, glow: Int = 0) { if (glow != 0) pen.setShadowLayer(9 * d, 0f, 0f, glow) else pen.setShadowLayer(3 * d, 0f, 1 * d, Color.argb(160 * Color.alpha(pen.color) / 255, 0, 0, 0)); k.drawText(s, x, y, pen); pen.clearShadowLayer() }
    /** A gold plate with dark words. Returns its right end. */
    fun plate(k: Canvas, s: String, x: Float, y: Float, w: Float, size: Float, sheen: Float = -1f): Float {
        val p = 11 * d; val u = fit(s, w - 2 * p, size, size * .72f, 750, 0xff1c1202.toInt()); val q = RectF(x, y, x + wide(u) + 2 * p, y + pen.textSize * 1.75f); val r = q.height() / 2
        fill.color = Color.WHITE; fill.shader = LinearGradient(q.left, q.top, q.right, q.bottom, 0xffffd883.toInt(), 0xffffb02e.toInt(), Shader.TileMode.CLAMP); k.drawRoundRect(q, r, r, fill); fill.shader = null
        if (sheen in 0f..1f) { val sx = q.left + q.width() * (sheen * 1.6f - .3f); fill.color = Color.WHITE; fill.shader = LinearGradient(sx - 22 * d, 0f, sx + 22 * d, 0f, intArrayOf(0x00ffffff, 0xb0ffffff.toInt(), 0x00ffffff), null, Shader.TileMode.CLAMP); k.drawRoundRect(q, r, r, fill); fill.shader = null }
        val m = pen.fontMetrics; k.drawText(u, q.left + p, q.centerY() - (m.ascent + m.descent) / 2, pen); return q.right
    }
    fun way(c: Special.Card) = if (c.from == null || c.to == null) c.head else "${c.from} ${if (c.both) "⇄" else "→"} ${c.to}"

    /** An arrow as strong as the letters beside it. */
    private fun arrow(k: Canvas, x: Float, y: Float, len: Float, thick: Float, both: Boolean) {
        fill.color = 0xffffbe3d.toInt(); fill.style = Paint.Style.STROKE; fill.strokeWidth = thick; fill.strokeCap = Paint.Cap.ROUND; fill.strokeJoin = Paint.Join.ROUND; val r = len * .3f; ridge.rewind(); ridge.moveTo(x, y); ridge.lineTo(x + len, y)
        ridge.moveTo(x + len - r, y - r); ridge.lineTo(x + len, y); ridge.lineTo(x + len - r, y + r); if (both) { ridge.moveTo(x + r, y - r); ridge.lineTo(x, y); ridge.lineTo(x + r, y + r) }; k.drawPath(ridge, fill); fill.style = Paint.Style.FILL
    }
    private fun full(c: Special.Card, z: Float): Float { ink(z, 850, Color.WHITE, -.01f); return wide(c.from.orEmpty()) + wide(c.to.orEmpty()) + z * d * 1.6f }
    /** The two places below [top], as large as they fit: on one line, or on [two]. Nobody may have to guess where the train goes. Returns the line they stand on. */
    private fun places(k: Canvas, c: Special.Card, x: Float, top: Float, room: Float, high: Float, low: Float, two: Boolean = false): Float {
        val a = c.from ?: return title(k, c, x, top, room, high, low); val b = c.to ?: return title(k, c, x, top, room, high, low); var z = high
        fun name(s: String, x: Float, y: Float, w: Float): Float { val u = fit(s, w, z, z, 850, Color.WHITE, -.01f); put(k, u, x, y, 0x77ffbe3d); return wide(u) }
        fun way(x: Float, y: Float) = arrow(k, x, y - z * d * .3f, z * d * .84f, z * d * .105f, c.both)
        if (two) { z = min(high, 21f); ink(z, 850, Color.WHITE, -.01f); while (z > low && max(wide(a), wide(b) + z * d * 1.15f) > room) { z -= .5f; ink(z, 850, Color.WHITE, -.01f) }
            val y = top + z * d * .78f; name(a, x, y, room); val v = y + z * d * 1.2f; way(x, v); name(b, x + z * d * 1.15f, v, room - z * d * 1.15f); return v }
        while (z > low && full(c, z) > room) z -= .5f
        val y = top + z * d * .78f; val gap = z * d * 1.6f; val half = (room - gap) / 2; ink(z, 850, Color.WHITE, -.01f); val free = max(half, room - gap - wide(b)); val at = x + name(a, x, y, free) + z * d * .38f; way(at, y); val to = at + z * d * 1.22f; name(b, to, y, x + room - to + 1f); return y
    }
    private fun title(k: Canvas, c: Special.Card, x: Float, top: Float, room: Float, high: Float, low: Float): Float { val s = fit(way(c), room, high, low, 850, Color.WHITE, -.01f); val y = top + pen.textSize * .78f; put(k, s, x, y, 0x77ffbe3d); return y }
    enum class Cut { /** In a closed list. */ SMALL, /** Over whatever app is open. */ HEAD, /** Pulled open. */ BIG }
    /** The whole picture for the notification. [w] is in the phone's own dots. Android gives the closed kinds 48 and 56 dp and shrinks whatever is higher. */
    fun draw(x: Words, cut: Cut, w: Int): Bitmap {
        val wf = w.toFloat(); val c = x.card; val way = way(c); val big = cut == Cut.BIG; val pad = (if (big) 14 else 12) * d; val room = wf - 2 * pad; val lines = c.trains.take(3); val named = c.from != null && c.to != null; val clear = if (x.clock) room - (if (big) 100 else 74) * d else room; val two = big && named && full(c, 16f) > clear
        val high = when (cut) { Cut.SMALL -> 48 * d; Cut.HEAD -> 56 * d; Cut.BIG -> (118 + (if (!named) 14 else if (two) 12 else 0) + lines.size * 21 + (if (x.booking != null) 34 else 0)) * d }
        val b = Bitmap.createBitmap(w, high.toInt(), Bitmap.Config.ARGB_8888); val k = Canvas(b); val h = b.height.toFloat(); val seed = way.hashCode(); sky(k, wf, h, seed, still = RectF(0f, 0f, wf * .82f, h * .74f)); hills(k, wf, h - (if (big) 13 * d else 0f), h * (if (big) .24f else .3f), seed, 0xc00a1430.toInt(), h)
        val label = if (Lang.tamil) x.label else x.label.uppercase()
        if (!big) {
            val u = h / (56 * d); put(k, fit(label, clear, 10.5f * u, 8f, 800, 0xffffbe3d.toInt(), .08f), pad, 13.5f * d * u); if (Lang.tamil) places(k, c, pad, 17f * d * u, clear, 17f * u, 11f) else places(k, c, pad, 18.5f * d * u, clear, 20.5f * u, 12f)
            put(k, fit(listOfNotNull(lines.firstOrNull(), x.booking).joinToString("   ").ifEmpty { x.source }, room, 12f * u, 9.5f, 650, 0xffe4ecf8.toInt()), pad, 47.5f * d * u)
            fill.color = Color.WHITE; fill.shader = LinearGradient(0f, 0f, wf, 0f, intArrayOf(0x00ffbe3d, 0xc0ffbe3d.toInt(), 0x30ffbe3d), floatArrayOf(0f, .7f, 1f), Shader.TileMode.CLAMP); k.drawRect(0f, h - 4.8f * d, wf, h - 3.2f * d, fill); fill.shader = null; return cut(b, 12 * d)
        }
        val rail = h - 14 * d; var y = pad + 8 * d; put(k, fit(label, clear, 12.5f, 9f, 800, 0xffffbe3d.toInt(), .09f), pad, y)
        if (named) y = places(k, c, pad, y + 7 * d, clear, 32f, if (two) 13f else 15f, two) else for (s in wrap(c.head, clear, 21f, 2)) { y += pen.textSize * 1.14f + 2 * d; put(k, s, pad, y, 0x55ffbe3d) }
        y += 6 * d; for (s in lines) { val u = fit(s, room, 16f, 12f, 650, 0xffe8effa.toInt()); y += 21 * d; put(k, u, pad, y) }; x.booking?.let { y += 10 * d; plate(k, it, pad, y, room, 14.5f) }
        put(k, fit(x.source, room, 12f, 9.5f, 550, 0xffb4c3dd.toInt()), pad, rail - 13 * d); line(k, pad + 5 * d, wf - pad - 5 * d, rail, both = c.both); return cut(b, 16 * d)
    }
    /** Round corners without steps. */
    private fun cut(b: Bitmap, r: Float): Bitmap { val out = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888); fill.color = Color.WHITE; fill.shader = android.graphics.BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP); Canvas(out).drawRoundRect(0f, 0f, b.width.toFloat(), b.height.toFloat(), r, r, fill); fill.shader = null; b.recycle(); return out }
    /** Up to [most] lines of whole words. */
    fun wrap(s: String, w: Float, size: Float, most: Int, weight: Int = 800, color: Int = Color.WHITE): List<String> {
        ink(size, weight, color); val out = ArrayList<String>(); var now = ""; for (p in s.split(' ')) { val n = if (now.isEmpty()) p else "$now $p"; if (wide(n) <= w || now.isEmpty()) now = n else { out += now; now = p } }; if (now.isNotEmpty()) out += now
        return if (out.size <= most) out.map { TextUtils.ellipsize(it, pen, w, TextUtils.TruncateAt.END).toString() } else out.take(most - 1) + TextUtils.ellipsize(out.drop(most - 1).joinToString(" "), pen, w, TextUtils.TruncateAt.END).toString()
    }
    /** The comet alone, for its flight over the notification. */
    fun flier(): Bitmap { val b = Bitmap.createBitmap((88 * d).toInt(), (22 * d).toInt(), Bitmap.Config.ARGB_8888); comet(Canvas(b), b.width - 11 * d, b.height / 2f, 3.2f * d, 72 * d); return b }

    // ---- The locked screen
    private val beam = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.ADD) }; private val box = RectF()
    private fun halo(k: Canvas, p: Paint, x: Float, y: Float, r: Float, a: Int, b: Int, at: Float) { p.color = Color.WHITE; p.shader = RadialGradient(x, y, r, intArrayOf(a, b, b and 0xffffff), floatArrayOf(0f, at, 1f), Shader.TileMode.CLAMP); k.drawCircle(x, y, r, p); p.shader = null }
    private fun wash(y0: Float, y1: Float, colors: IntArray, at: FloatArray) { fill.color = Color.WHITE; fill.shader = LinearGradient(0f, y0, 0f, y1, colors, at, Shader.TileMode.CLAMP) }
    /** A track into the distance, and the train that comes along it. [near] is where it stands: 0 on the horizon, 1 at the feet of whoever holds the phone. [glint] makes its light swell. */
    fun track(k: Canvas, w: Float, h: Float, eye: Float, near: Float, run: Float, glint: Float) {
        val vx = w * .5f; val deep = h - eye; wash(eye, h, intArrayOf(0xff16203c.toInt(), 0xff080d1a.toInt(), 0xff04070f.toInt()), floatArrayOf(0f, .35f, 1f)); k.drawRect(0f, eye, w, h, fill)
        // Its light lies on the ground.
        ridge.rewind(); ridge.moveTo(vx, eye); ridge.lineTo(vx - w * .62f, h); ridge.lineTo(vx + w * .62f, h); ridge.close(); wash(eye, h, intArrayOf(Color.argb((130 * min(1f, near * 8 + .2f)).toInt(), 255, 214, 130), 0x21ffb84a, 0x00ffb84a), floatArrayOf(0f, .55f, 1f)); k.drawPath(ridge, fill); fill.shader = null; fill.strokeCap = Paint.Cap.BUTT
        for (i in 0 until 26) { val s = 1f / (1f + (i - run).mod(26f) * .62f); if (s > .97f || s < near * .8f) continue; val y = eye + deep * 1.25f * s; val half = w * .62f * s; fill.color = Color.argb((150 * s + 26).toInt().coerceIn(0, 255), 96, 84, 74); fill.strokeWidth = max(1f, 15 * d * s); if (y < h + 20 * d) k.drawLine(vx - half, y, vx + half, y, fill) }
        for (s in listOf(-1f, 1f)) { ridge.rewind(); ridge.moveTo(vx, eye); ridge.lineTo(vx + s * w * .5f - 5 * d, eye + deep * 1.25f); ridge.lineTo(vx + s * w * .5f + 9 * d, eye + deep * 1.25f); ridge.close(); wash(eye, h, intArrayOf(0xffffe0a0.toInt(), 0xffd9b46c.toInt(), 0xff6b7690.toInt()), floatArrayOf(0f, .22f, 1f)); k.drawPath(ridge, fill); fill.shader = null }
        train(k, vx, eye + deep * 1.25f * near, 1.9f * w * near, glint)
    }
    /** The front of an Indian electric engine, [w] wide, standing on [foot]. Far away only its light is seen. */
    private fun train(k: Canvas, x: Float, foot: Float, w: Float, glint: Float) {
        val h = w * 1.22f; val top = foot - h; val cy = top + h * .2f; halo(k, fill, x, cy, w * 1.9f + 30 * d, 0xb8ffd48a.toInt(), 0x44ffb04a, .26f)
        if (w > 9 * d) {
            fun plank(l: Float, t: Float, r: Float, b: Float, round: Float, color: Int) { fill.color = color; k.drawRoundRect(l, t, r, b, round, round, fill) }
            plank(x - w * .47f, top + h * .07f, x + w * .47f, foot - h * .03f, w * .09f, 0xff0a1026.toInt()); box.set(x - w * .5f, top, x + w * .5f, top + h * .93f); ridge.rewind(); ridge.addRoundRect(box, floatArrayOf(w * .2f, w * .2f, w * .2f, w * .2f, w * .06f, w * .06f, w * .06f, w * .06f), Path.Direction.CW)
            wash(top, foot, intArrayOf(0xff1f2948.toInt(), 0xff6f1323.toInt(), 0xff9c1b2d.toInt(), 0xfff0b84a.toInt(), 0xfff0b84a.toInt(), 0xff831727.toInt(), 0xff170d1b.toInt()), floatArrayOf(0f, .3f, .625f, .635f, .675f, .685f, 1f)); k.drawPath(ridge, fill); fill.shader = null
            fill.style = Paint.Style.STROKE; fill.strokeWidth = max(1f, w * .012f); fill.color = 0x8cffc873.toInt(); k.drawPath(ridge, fill); fill.style = Paint.Style.FILL
            for (s in listOf(-1f, 1f)) { val l = x + if (s < 0) -w * .43f else w * .05f; wash(top + h * .3f, top + h * .52f, intArrayOf(0xff080f20.toInt(), 0xff3b4967.toInt()), floatArrayOf(0f, 1f)); k.drawRoundRect(l, top + h * .31f, l + w * .38f, top + h * .51f, w * .035f, w * .035f, fill); fill.shader = null }
            plank(x - w * .13f, top + h * .55f, x + w * .13f, top + h * .61f, w * .01f, 0xe6fff0cd.toInt()); plank(x - w * .44f, foot - h * .13f, x + w * .44f, foot - h * .03f, w * .02f, 0xff0b0d18.toInt())
            for (s in listOf(-1f, 1f)) { fill.color = 0xff4a4f63.toInt(); k.drawCircle(x + s * w * .3f, foot - h * .13f, w * .055f, fill); halo(k, beam, x + s * w * .34f, foot - h * .25f, w * .17f, 0xd8fff1cc.toInt(), 0x60ffd98a, .35f); fill.color = 0xfffffaf0.toInt(); k.drawCircle(x + s * w * .34f, foot - h * .25f, w * .028f, fill) }
        }
        val r = max(w * .062f, 2.2f * d) * (1 + .16f * glint); halo(k, beam, x, cy, r * 11, 0xe6ffe0aa.toInt(), 0x50ff9f3a, .24f); val long = r * (20 + 12 * glint)
        beam.color = Color.WHITE; beam.shader = LinearGradient(x - long, 0f, x + long, 0f, intArrayOf(0x00ffe3a8, 0xc8ffe3a8.toInt(), 0x00ffe3a8), null, Shader.TileMode.CLAMP); k.drawOval(x - long, cy - r * .42f, x + long, cy + r * .42f, beam); beam.shader = null
        fill.color = 0xfffffaf0.toInt(); k.drawCircle(x, cy, r * 1.2f, fill)
    }
    companion object { fun ease(t: Float) = t.coerceIn(0f, 1f).let { 1 - (1 - it) * (1 - it) * (1 - it) }; fun part(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f); fun wave(t: Float) = (.5 + .5 * sin(2 * PI * t)).toFloat() }
}
