package io.github.vikramma27.railcomet.alerts

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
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
import kotlin.math.abs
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
    fun ink(size: Float, weight: Int, color: Int, space: Float = 0f) = pen.apply { typeface = face; runCatching { fontVariationSettings = "'wght' $weight" }; textSize = size * d; this.color = color; letterSpacing = if (Lang.tamil) 0f else space; clearShadowLayer(); shader = null; alpha = Color.alpha(color) }
    /** Night above, the last light on the horizon. The same every time for one [seed], so a repeated notification does not flicker. */
    fun sky(k: Canvas, w: Float, h: Float, seed: Int, glowX: Float = .82f, glowY: Float = 1f, stars: Int = (w * h / (d * d) / 420).toInt(), shine: (Int) -> Float = { 1f }) {
        fill.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(0xff050b19.toInt(), 0xff0c1c3e.toInt(), 0xff24386b.toInt()), floatArrayOf(0f, .58f, 1f), Shader.TileMode.CLAMP); k.drawRect(0f, 0f, w, h, fill)
        fill.shader = RadialGradient(w * glowX, h * glowY, max(w, h) * .5f, intArrayOf(0xb0ff9a3d.toInt(), 0x50c25a6b, 0), floatArrayOf(0f, .42f, 1f), Shader.TileMode.CLAMP); k.drawRect(0f, 0f, w, h, fill); fill.shader = null
        val r = Random(seed); for (i in 0 until stars) { val x = r.nextFloat() * w; val y = r.nextFloat() * r.nextFloat() * h * glowY; val s = (.45f + r.nextFloat() * .9f) * d; fill.color = Color.argb((255 * (.25f + .6f * r.nextFloat()) * shine(i)).toInt().coerceIn(0, 255), 255, 246, 226); k.drawCircle(x, y, s, fill) }
    }
    private val ridge = Path()
    /** Hills in front of the last light. */
    fun hills(k: Canvas, w: Float, base: Float, high: Float, seed: Int, color: Int, bottom: Float) {
        val r = Random(seed); val a = FloatArray(4) { r.nextFloat() * 6.28f }; ridge.rewind(); ridge.moveTo(0f, bottom); var x = 0f; while (x <= w + 4 * d) { val u = x / w; val y = .5f + .28f * sin(u * 5.1f + a[0]) + .16f * sin(u * 11.7f + a[1]) + .06f * sin(u * 27f + a[2]); ridge.lineTo(x, base - high * y); x += 4 * d }; ridge.lineTo(w, bottom); ridge.close(); fill.color = color; k.drawPath(ridge, fill)
    }
    /** The head at [x],[y], the tail behind it, [len] long, pointing back along [dx],[dy]. */
    fun comet(k: Canvas, x: Float, y: Float, r: Float, len: Float, dx: Float = -1f, dy: Float = 0f, light: Float = 1f) {
        if (light <= 0f) return; val tx = x + dx * len; val ty = y + dy * len; val nx = -dy; val ny = dx; val a = (255 * light).toInt().coerceIn(0, 255)
        fill.shader = LinearGradient(x, y, tx, ty, intArrayOf(Color.argb(a, 255, 226, 150), Color.argb(a * 6 / 10, 255, 176, 60), Color.argb(0, 255, 140, 40)), floatArrayOf(0f, .3f, 1f), Shader.TileMode.CLAMP)
        ridge.rewind(); ridge.moveTo(x + nx * r * .85f, y + ny * r * .85f); ridge.quadTo((x + tx) / 2 + nx * r * .5f, (y + ty) / 2 + ny * r * .5f, tx, ty); ridge.quadTo((x + tx) / 2 - nx * r * .5f, (y + ty) / 2 - ny * r * .5f, x - nx * r * .85f, y - ny * r * .85f); ridge.close(); k.drawPath(ridge, fill)
        fill.shader = RadialGradient(x, y, r * 3.4f, intArrayOf(Color.argb(a * 7 / 10, 255, 214, 120), Color.argb(a / 5, 255, 170, 60), 0), floatArrayOf(0f, .4f, 1f), Shader.TileMode.CLAMP); k.drawCircle(x, y, r * 3.4f, fill); fill.shader = null
        fill.color = Color.argb(a, 255, 248, 226); k.drawCircle(x, y, r * .82f, fill)
    }
    /** The line between the two stations, with a light at each end. [to] is how much of it is there already. */
    fun line(k: Canvas, x0: Float, x1: Float, y: Float, to: Float = 1f, both: Boolean = false) {
        val e = x0 + (x1 - x0) * to; fill.color = 0x38ffffff; fill.strokeWidth = 1.6f * d; k.drawLine(x0, y, x1, y, fill); fill.shader = LinearGradient(x0, y, max(e, x0 + 1), y, 0x66ffbe3d, 0xffffd27a.toInt(), Shader.TileMode.CLAMP); fill.strokeWidth = 2.6f * d; fill.strokeCap = Paint.Cap.ROUND; if (to > 0) k.drawLine(x0, y, e, y, fill); fill.shader = null
        var x = x0 + 16 * d; while (x < x1 - 8 * d) { fill.color = if (x < e) 0x66ffd27a else 0x22ffffff; fill.strokeWidth = 1.2f * d; k.drawLine(x, y - 3 * d, x, y + 3 * d, fill); x += 12 * d }
        for ((p, on) in listOf(x0 to true, x1 to (to >= .98f))) { fill.color = if (on) 0xffffbe3d.toInt() else 0xff5d6f92.toInt(); k.drawCircle(p, y, 5 * d, fill); fill.color = 0xff0a1730.toInt(); k.drawCircle(p, y, 2.3f * d, fill) }
        if (both && to >= .98f) { fill.color = 0xffffd27a.toInt(); for ((p, s) in listOf((x0 + x1) / 2 - 9 * d to -1f, (x0 + x1) / 2 + 9 * d to 1f)) { ridge.rewind(); ridge.moveTo(p + s * 5 * d, y); ridge.lineTo(p - s * 3 * d, y - 5 * d); ridge.lineTo(p - s * 3 * d, y + 5 * d); ridge.close(); k.drawPath(ridge, fill) } }
    }
    fun wide(s: String) = pen.measureText(s)
    /** The largest size between [low] and [high] at which [s] fits into [w]; what still does not fit ends in three dots. */
    fun fit(s: String, w: Float, high: Float, low: Float, weight: Int, color: Int, space: Float = 0f): String { var z = high; ink(z, weight, color, space); while (z > low && wide(s) > w) { z -= .5f; ink(z, weight, color, space) }; return if (wide(s) <= w) s else TextUtils.ellipsize(s, pen, w, TextUtils.TruncateAt.END).toString() }
    fun put(k: Canvas, s: String, x: Float, y: Float, glow: Int = 0) { if (glow != 0) pen.setShadowLayer(9 * d, 0f, 0f, glow) else pen.setShadowLayer(3 * d, 0f, 1 * d, 0xa0000000.toInt()); k.drawText(s, x, y, pen); pen.clearShadowLayer() }
    /** A gold plate with dark words. Returns its right end. */
    fun plate(k: Canvas, s: String, x: Float, y: Float, w: Float, size: Float, sheen: Float = -1f): Float {
        val p = 11 * d; val u = fit(s, w - 2 * p, size, size * .72f, 750, 0xff1c1202.toInt()); val q = RectF(x, y, x + wide(u) + 2 * p, y + pen.textSize * 1.75f); val r = q.height() / 2
        fill.shader = LinearGradient(q.left, q.top, q.right, q.bottom, 0xffffd883.toInt(), 0xffffb02e.toInt(), Shader.TileMode.CLAMP); k.drawRoundRect(q, r, r, fill); fill.shader = null
        if (sheen in 0f..1f) { val sx = q.left + q.width() * (sheen * 1.6f - .3f); fill.shader = LinearGradient(sx - 22 * d, 0f, sx + 22 * d, 0f, intArrayOf(0x00ffffff, 0xb0ffffff.toInt(), 0x00ffffff), null, Shader.TileMode.CLAMP); k.drawRoundRect(q, r, r, fill); fill.shader = null }
        val m = pen.fontMetrics; k.drawText(u, q.left + p, q.centerY() - (m.ascent + m.descent) / 2, pen); return q.right
    }
    fun way(c: Special.Card) = if (c.from == null || c.to == null) c.head else "${c.from} ${if (c.both) "⇄" else "→"} ${c.to}"

    enum class Cut { /** One line in a closed list. */ SMALL, /** Over whatever app is open. */ HEAD, /** Pulled open. */ BIG }
    /** The whole picture for the notification. [w] is in the phone's own dots. */
    fun draw(x: Words, cut: Cut, w: Int): Bitmap {
        val wf = w.toFloat(); val c = x.card; val way = way(c); val pad = 14 * d; val room = wf - 2 * pad; val big = cut == Cut.BIG; val lines = c.trains.take(3)
        val high = when (cut) { Cut.SMALL -> 48 * d; Cut.HEAD -> 86 * d; Cut.BIG -> (118 + (if (c.from != null) 0 else 14) + lines.size * 21 + (if (x.booking != null) 34 else 0)) * d }
        val b = Bitmap.createBitmap(w, high.toInt(), Bitmap.Config.ARGB_8888); val k = Canvas(b); val h = b.height.toFloat(); val round = 16 * d
        val seed = way.hashCode(); sky(k, wf, h, seed); hills(k, wf, h - (if (cut == Cut.SMALL) 0f else 13 * d), h * (if (big) .24f else .34f), seed, 0xc00a1430.toInt(), h)
        val rail = h - 14 * d; val top = if (x.clock) wf - pad - 104 * d else wf - pad
        if (cut == Cut.SMALL) { val u = fit(way, room, 21f, 13.5f, 800, Color.WHITE); val two = lines.firstOrNull() ?: x.booking ?: x.source; val m = pen.fontMetrics; put(k, u, pad, 6 * d - m.ascent, 0x66ffbe3d); put(k, fit(listOfNotNull(two, if (two == x.booking) null else x.booking).joinToString("  "), room, 12.5f, 10.5f, 650, 0xffffd27a.toInt()), pad, h - 7 * d); return cut(b, round) }
        var y = pad + 8 * d; put(k, fit(if (Lang.tamil) x.label else x.label.uppercase(), top - pad, 12.5f, 9f, 800, 0xffffbe3d.toInt(), .09f), pad, y)
        if (big && c.from != null && c.to != null) { val s = room; val u = fit(way, s, 34f, 17f, 850, Color.WHITE, -.01f); y += pen.textSize * 1.02f + 3 * d; put(k, u, pad, y, 0x77ffbe3d) }
        else if (big) { val l = wrap(c.head, room, 21f, 2); for (s in l) { y += pen.textSize * 1.14f + 2 * d; put(k, s, pad, y, 0x55ffbe3d) } }
        else { val u = fit(way, if (x.clock) top - pad else room, 27f, 14f, 850, Color.WHITE, -.01f); y += pen.textSize * .98f + 1.5f * d; put(k, u, pad, y, 0x77ffbe3d) }
        if (!big) { val s = listOfNotNull(lines.firstOrNull(), x.booking).joinToString("   ").ifEmpty { x.source }; val u = fit(s, room, 13.5f, 10.5f, 650, 0xffdbe6f5.toInt()); y += 17 * d; put(k, u, pad, y) }
        else { y += 5 * d; for (s in lines) { val u = fit(s, room, 16f, 12f, 650, 0xffe8effa.toInt()); y += 21 * d; put(k, u, pad, y) }
            x.booking?.let { y += 10 * d; plate(k, it, pad, y, room, 14.5f); y += 26 * d }; put(k, fit(x.source, room, 12f, 9.5f, 550, 0xffb4c3dd.toInt()), pad, rail - 13 * d) }
        line(k, pad + 5 * d, wf - pad - 5 * d, rail, both = c.both); return cut(b, round)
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
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { maskFilter = BlurMaskFilter(18 * d, BlurMaskFilter.Blur.NORMAL) }
    /** A track into the distance, and the train that comes along it. [near] runs from 0, a spark on the horizon, to 1. */
    fun track(k: Canvas, w: Float, h: Float, eye: Float, near: Float, run: Float) {
        val vx = w * .5f; fill.shader = LinearGradient(0f, eye, 0f, h, intArrayOf(0xff16203c.toInt(), 0xff080d1a.toInt(), 0xff04070f.toInt()), floatArrayOf(0f, .35f, 1f), Shader.TileMode.CLAMP); k.drawRect(0f, eye, w, h, fill); fill.shader = null; val deep = h - eye
        // The sleepers run towards whoever holds the phone.
        for (i in 0 until 26) { val z = 1f + (i - run % 1f).let { if (it < 0) it + 26 else it } * .62f; val s = 1f / z; if (s > .97f) continue; val y = eye + deep * 1.25f * s; val half = w * .62f * s; fill.color = Color.argb((150 * s + 18).toInt().coerceIn(0, 255), 96, 84, 74); fill.strokeWidth = max(1f, 15 * d * s); if (y < h + 20 * d) k.drawLine(vx - half, y, vx + half, y, fill) }
        for (s in listOf(-1f, 1f)) { ridge.rewind(); ridge.moveTo(vx, eye); ridge.lineTo(vx + s * w * .5f - 5 * d, eye + deep * 1.25f); ridge.lineTo(vx + s * w * .5f + 9 * d, eye + deep * 1.25f); ridge.close(); fill.shader = LinearGradient(0f, eye, 0f, h, intArrayOf(0xffffc55a.toInt(), 0xffb9a98a.toInt(), 0xff56607a.toInt()), floatArrayOf(0f, .22f, 1f), Shader.TileMode.CLAMP); k.drawPath(ridge, fill); fill.shader = null }
        val r = (3 + 13 * near) * d; val cy = eye - r * .5f; fill.shader = RadialGradient(vx, cy, r * 9, intArrayOf(0xd0ffe2a0.toInt(), 0x50ffb54a, 0), floatArrayOf(0f, .25f, 1f), Shader.TileMode.CLAMP); k.drawCircle(vx, cy, r * 9, fill)
        // Its light on the rails and the ground.
        ridge.rewind(); ridge.moveTo(vx, eye); ridge.lineTo(vx - w * .42f, h); ridge.lineTo(vx + w * .42f, h); ridge.close(); fill.shader = LinearGradient(0f, eye, 0f, eye + deep * (.35f + .5f * near), Color.argb((120 * near).toInt(), 255, 214, 130), 0, Shader.TileMode.CLAMP); k.drawPath(ridge, fill); fill.shader = null
        glow.color = 0xfffff4d6.toInt(); k.drawCircle(vx, cy, r * 1.5f, glow); fill.color = 0xfffffaf0.toInt(); k.drawCircle(vx, cy, r, fill); if (near > .3f) for (s in listOf(-1f, 1f)) { fill.color = Color.argb((200 * near).toInt(), 255, 236, 190); k.drawCircle(vx + s * r * 1.9f, cy + r * 1.1f, r * .32f, fill) }
    }
    companion object { fun ease(t: Float) = t.coerceIn(0f, 1f).let { 1 - (1 - it) * (1 - it) * (1 - it) }; fun part(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f); fun wave(t: Float) = (.5 + .5 * sin(2 * PI * t)).toFloat(); fun gap(a: Float, b: Float) = abs(a - b); fun least(a: Float, b: Float) = min(a, b) }
}
