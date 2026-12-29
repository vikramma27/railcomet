package io.github.vikramma27.railcomet.gl

import android.graphics.*
import android.opengl.GLES30.*
import android.opengl.Matrix
import android.util.Log
import kotlin.math.*
import kotlin.random.Random
import railcomet.core.Berth
import railcomet.core.Coach
import railcomet.core.Spot

/** Collects boxes and other shapes into one mesh: place, direction and picture position for every corner. */
internal class Build {
    private val d = ArrayList<Float>(); private val ix = ArrayList<Int>()
    fun quad(a: FloatArray, b: FloatArray, c: FloatArray, e: FloatArray, n: FloatArray, u: Float = 1f, v: Float = 1f, u0: Float = 0f, v0: Float = 0f) = apply { val o = d.size / 8; for ((p, q) in listOf(a to floatArrayOf(u0, v0 + v), b to floatArrayOf(u0, v0), c to floatArrayOf(u0 + u, v0), e to floatArrayOf(u0 + u, v0 + v))) { p.forEach { d += it }; n.forEach { d += it }; q.forEach { d += it } }; for (i in intArrayOf(0, 1, 2, 0, 2, 3)) ix += o + i }
    /** [faces]: right, left, top, bottom, front, back. */
    fun box(w: Float, h: Float, l: Float, x: Float, y: Float, z: Float, u: Float = 1f, v: Float = 1f, faces: String = "rltbfk", tilt: Float = 0f) = apply {
        val a = w / 2; val b = h / 2; val c = l / 2; val ct = cos(tilt); val st = sin(tilt)
        fun p(i: Float, j: Float, k: Float): FloatArray { val yy = j * b; val zz = k * c; return floatArrayOf(x + i * a, y + yy * ct - zz * st, z + yy * st + zz * ct) }
        fun n(i: Float, j: Float, k: Float) = floatArrayOf(i, j * ct - k * st, j * st + k * ct)
        if ('r' in faces) quad(p(1f, 1f, 1f), p(1f, -1f, 1f), p(1f, -1f, -1f), p(1f, 1f, -1f), n(1f, 0f, 0f), u, v)
        if ('l' in faces) quad(p(-1f, 1f, -1f), p(-1f, -1f, -1f), p(-1f, -1f, 1f), p(-1f, 1f, 1f), n(-1f, 0f, 0f), u, v)
        if ('t' in faces) quad(p(-1f, 1f, -1f), p(-1f, 1f, 1f), p(1f, 1f, 1f), p(1f, 1f, -1f), n(0f, 1f, 0f), u, v)
        if ('b' in faces) quad(p(-1f, -1f, 1f), p(-1f, -1f, -1f), p(1f, -1f, -1f), p(1f, -1f, 1f), n(0f, -1f, 0f), u, v)
        if ('f' in faces) quad(p(-1f, 1f, 1f), p(-1f, -1f, 1f), p(1f, -1f, 1f), p(1f, 1f, 1f), n(0f, 0f, 1f), u, v)
        if ('k' in faces) quad(p(1f, 1f, -1f), p(1f, -1f, -1f), p(-1f, -1f, -1f), p(-1f, 1f, -1f), n(0f, 0f, -1f), u, v)
    }
    /** An outline in y and z pulled along the train, for example a roof. */
    fun pull(line: List<Pair<Float, Float>>, x0: Float, x1: Float, caps: Boolean = true) = apply {
        for (i in 0 until line.lastIndex) { val (y0, z0) = line[i]; val (y1, z1) = line[i + 1]; val l = hypot(y1 - y0, z1 - z0); if (l < 1e-5f) continue; val n = floatArrayOf(0f, -(z1 - z0) / l, (y1 - y0) / l).let { if (it[1] < 0) floatArrayOf(0f, -it[1], -it[2]) else it }; quad(floatArrayOf(x0, y0, z0), floatArrayOf(x0, y1, z1), floatArrayOf(x1, y1, z1), floatArrayOf(x1, y0, z0), n) }
        if (caps) for ((x, s) in listOf(x0 to -1f, x1 to 1f)) { val cy = line.sumOf { it.first.toDouble() }.toFloat() / line.size; for (i in 0 until line.lastIndex) quad(floatArrayOf(x, cy, 0f), floatArrayOf(x, line[i].first, line[i].second), floatArrayOf(x, line[i + 1].first, line[i + 1].second), floatArrayOf(x, cy, 0f), floatArrayOf(s, 0f, 0f)) }
    }
    /** An outline in x and y pulled across the train, for the engine body. */
    fun across(line: List<Pair<Float, Float>>, z0: Float, z1: Float) = apply {
        for (i in line.indices) { val (x0, y0) = line[i]; val (x1, y1) = line[(i + 1) % line.size]; val l = hypot(x1 - x0, y1 - y0); val n = floatArrayOf((y1 - y0) / l, -(x1 - x0) / l, 0f); quad(floatArrayOf(x0, y0, z1), floatArrayOf(x0, y0, z0), floatArrayOf(x1, y1, z0), floatArrayOf(x1, y1, z1), n) }
        val cx = 0f; val cy = 1.5f; for ((z, s) in listOf(z0 to -1f, z1 to 1f)) for (i in line.indices) { val (x0, y0) = line[i]; val (x1, y1) = line[(i + 1) % line.size]; quad(floatArrayOf(cx, cy, z), floatArrayOf(x0, y0, z), floatArrayOf(x1, y1, z), floatArrayOf(cx, cy, z), floatArrayOf(0f, 0f, s)) }
    }
    fun wheel(r: Float, h: Float, x: Float, y: Float, z: Float) = apply { val n = 18; for (i in 0 until n) { val a = i * 2 * PI.toFloat() / n; val b = (i + 1) * 2 * PI.toFloat() / n; val p = { t: Float, k: Float -> floatArrayOf(x + cos(t) * r, y + sin(t) * r, z + k * h / 2) }; val m = (a + b) / 2; quad(p(a, 1f), p(a, -1f), p(b, -1f), p(b, 1f), floatArrayOf(cos(m), sin(m), 0f)); for (k in floatArrayOf(-1f, 1f)) quad(floatArrayOf(x, y, z + k * h / 2), p(a, k), p(b, k), floatArrayOf(x, y, z + k * h / 2), floatArrayOf(0f, 0f, k)) } }
    fun mesh() = Mesh(d.toFloatArray(), intArrayOf(3, 3, 2), ix.toIntArray())
}

private data class Mat(val color: FloatArray, val rough: Float, val metal: Float, val map: Texture? = null, val emis: FloatArray = floatArrayOf(0f, 0f, 0f), val emap: Texture? = null, val ru: Float = 1f, val rv: Float = 1f, val env: Float = 1f)
data class Platform(val station: String, val tamil: String?, val coaches: List<String>, val coach: Int, val inside: Coach?, val seat: Int?, val mode: Mode, val train: Boolean, val lit: Boolean, val arrive: Boolean = false, /** The other places on the same ticket. */ val near: Set<Int> = emptySet(),
    /** The platform for the board beside the coach: its number, "?" where nobody has named it, "--" when no train comes, or null for no board. [sure] once the station has announced it. */ val track: String? = null, val sure: Boolean = false, /** Whether [coach] is somebody's own or was chosen. Otherwise it is only where the camera looks, and nothing marks it. */ val mark: Boolean = true) { enum class Mode { PLATFORM, SEAT, BOARD }
    /** What the board above coach [i] says. The one the camera stands at must not name a coach nobody has named. */
    fun over(i: Int): String = if (i == coach && !mark) "?" else coaches[i] }

/** The ground world: a platform, the train pulling in, and your coach with its roof lifted off. */
internal class StationScene(private val font: Typeface) {
    private val L = 24f; val cam = Camera(52f, .1f, 900f); private var p = Platform("", null, listOf("ENG", "D1"), 1, null, null, Platform.Mode.PLATFORM, true, false)
    var arr = 1f; private set; private var rush = false; var leaving = false; var moving = true; private set; private var scrubbed = 0f; private var lift = 0f; private var lk = 0f; private var clock = 0f; private var flip = 0f; private var was: String? = null; private val pos = FloatArray(3); private val look = FloatArray(3); private val gp = FloatArray(3); private val gl = FloatArray(3); var cy = .33f; var still = false
    private val id = FloatArray(16).also { Matrix.setIdentityM(it, 0) }; private val lvp = FloatArray(16); private var fbo = 0; private var depth = 0; private var fboGen = -1
    private fun std(c: Long, r: Float, m: Float) = Mat(lin(c), r, m)
    private fun pic(w: Int, h: Int, repeat: Boolean = false, f: (Canvas, Paint) -> Unit) = Texture(repeat) { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { f(upright(it), Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = font }) } }
    /** The shapes read a picture from its bottom row up, so it is drawn that way round. */
    private fun upright(b: Bitmap) = Canvas(b).apply { scale(1f, -1f, 0f, b.height / 2f) }

    private val gravel = pic(512, 512, true) { c, q -> val r = Random(3); c.drawColor(0xff4c4640.toInt()); repeat(7000) { val v = 40 + r.nextInt(80); q.color = Color.rgb(v + 8, v + 2, max(0, v - 6)); val x = r.nextFloat() * 512; val y = r.nextFloat() * 512; c.drawRect(x, y, x + 2 + r.nextFloat() * 5, y + 2 + r.nextFloat() * 4, q) } }
    private val tile = pic(512, 512, true) { c, q -> val r = Random(5); c.drawColor(0xff8d8a85.toInt()); for (i in 0..3) for (j in 0..3) { val v = 128 + r.nextInt(22); q.color = Color.rgb(v, v - 3, v - 9); c.drawRect(i * 128 + 2f, j * 128 + 2f, i * 128 + 126f, j * 128 + 126f, q) }; repeat(800) { q.color = Color.argb((r.nextFloat() * 20).toInt(), 20, 16, 12); c.drawCircle(r.nextFloat() * 512, r.nextFloat() * 512, r.nextFloat() * 26, q) } }
    private fun side(lit: Boolean) = pic(2048, 256) { c, q ->
        val w = 2048f; val h = 256f; fun box(x: Float, y: Float, a: Float, b: Float, col: Long) { q.shader = null; q.color = col.toInt(); c.drawRect(x, y, x + a, y + b, q) }
        if (lit) c.drawColor(Color.BLACK) else { q.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(0xffb3281f.toInt(), 0xff9a1f19.toInt(), 0xff6d1512.toInt()), null, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w, h, q); box(0f, 62f, w, 92f, 0xffc9ccd0); box(0f, 158f, w, 7f, 0xffe8b23a); box(0f, 232f, w, 24f, 0xff54100e); for (i in 1..15) box(i * w / 16, 0f, 2f, h, 0x22000000) }
        for (x in floatArrayOf(70f, w - 170)) { if (!lit) { box(x, 34f, 100f, 206f, 0xff3a0a08); box(x + 4, 38f, 92f, 198f, 0xff7b1814) }; box(x + 26, 66f, 48f, 70f, if (lit) 0xffffdba0 else 0xff2a2f36) }
        for (i in 0..17) { val x = 208 + i * 91.5f; if (!lit) box(x - 5, 69f, 74f, 78f, 0xff23282f); q.shader = LinearGradient(0f, 74f, 0f, 142f, if (lit) 0xffffe9bf.toInt() else 0xff39424d.toInt(), if (lit) 0xffd8924a.toInt() else 0xff1b2027.toInt(), Shader.TileMode.CLAMP); c.drawRect(x, 74f, x + 64, 142f, q); q.shader = null
            if (lit && i % 4 == 1) { q.color = 0xff2a1408.toInt(); c.drawCircle(x + 34, 118f, 12f, q); c.save(); c.clipRect(x, 74f, x + 64, 142f); c.drawCircle(x + 34, 148f, 22f, q); c.restore() }; box(x, 107f, 64f, 4f, if (lit) 0x88000000 else 0x66000000) }
    }
    private val names = HashMap<String, Texture>(); private val leds = HashMap<String, Texture>()
    private fun nameTex(s: String) = names.getOrPut(s) { pic(256, 64) { c, q -> c.drawColor(0xff861b16.toInt()); q.color = Color.WHITE; q.textSize = 50f; q.textAlign = Paint.Align.CENTER; c.drawText(s, 128f, 50f, q) } }
    private fun ledTex(s: String) = leds.getOrPut(s) { pic(256, 128) { c, q -> c.drawColor(0xff0a0805.toInt()); q.color = 0xffffa51f.toInt(); q.textAlign = Paint.Align.CENTER; q.textSize = 92f; val k = min(1f, 232 / q.measureText(s)); q.textSize = 92 * k; c.drawText(s, 128f, 98f - (1 - k) * 28, q); q.color = 0xff0a0805.toInt(); for (j in 0 until 128 step 6) c.drawRect(0f, j.toFloat(), 256f, j + 1.6f, q); for (j in 0 until 256 step 6) c.drawRect(j.toFloat(), 0f, j + 1.6f, 128f, q) } }
    private val nameBoard = Texture { Bitmap.createBitmap(1024, 420, Bitmap.Config.ARGB_8888).also { b -> val c = upright(b); val q = Paint(Paint.ANTI_ALIAS_FLAG); c.drawColor(0xfff6c31c.toInt()); q.color = 0xff17120a.toInt(); q.style = Paint.Style.STROKE; q.strokeWidth = 14f; c.drawRect(20f, 20f, 1004f, 400f, q); q.style = Paint.Style.FILL; q.textAlign = Paint.Align.CENTER
        fun text(s: String, y: Float, size: Float, f: Typeface) { q.typeface = f; q.textSize = size; q.textSize = size * min(1f, 900 / max(1f, q.measureText(s))); c.drawText(s, 512f, y, q) }
        p.tamil?.let { text(it, 175f, 104f, Typeface.DEFAULT_BOLD) }; text(p.station.uppercase(), if (p.tamil != null) 330f else 255f, 122f, font) } }
    private val feet = pic(256, 256) { c, q -> q.color = 0x4dffbe3d; c.drawCircle(128f, 128f, 108f, q); q.color = 0xffffbe3d.toInt(); q.style = Paint.Style.STROKE; q.strokeWidth = 14f; c.drawCircle(128f, 128f, 108f, q); q.style = Paint.Style.FILL; q.color = 0xfffff3d2.toInt(); for (d in floatArrayOf(-32f, 32f)) { c.drawOval(108 + d, 76f, 148 + d, 148f, q); c.drawOval(113 + d, 155f, 143 + d, 189f, q) } }
    private val glow = pic(128, 128) { c, q -> q.shader = RadialGradient(64f, 64f, 64f, intArrayOf(-1, 0xccffffff.toInt(), 0x33ffffff, 0x00ffffff), floatArrayOf(0f, .12f, .4f, 1f), Shader.TileMode.CLAMP); c.drawRect(0f, 0f, 128f, 128f, q) }
    private val sideDay = side(false); private val sideLit = side(true)

    // Shapes that never change.
    private val dark = std(0x14181d, .6f, .4f); private val und = std(0x15171a, .7f, .5f); private val cream = std(0xefe6d0, .35f, .1f)
    private val bed = Build().box(700f, .2f, 60f, -140f, -.35f, -10f, 120f, 6f).mesh(); private val rails = Build().apply { for (z in floatArrayOf(0f, -5.2f)) for (d in floatArrayOf(-.84f, .84f)) box(700f, .16f, .08f, -140f, 0f, z + d) }.mesh()
    private val sleepers = Build().apply { for (i in 0 until 700) box(.26f, .14f, 2.7f, -330 + (i % 350) * 1.1f, -.18f, if (i < 350) 0f else -5.2f, faces = "rltf") }.mesh()
    private val floors = Build().box(520f, 1.1f, 10f, -140f, .3f, 6.95f, 160f, 4f).box(520f, 1.1f, 10f, -140f, .3f, -12.4f, 160f, 4f).mesh(); private val yellow = Build().box(520f, .02f, .42f, -140f, .865f, 3f).box(520f, .02f, .42f, -140f, .865f, -8.6f).mesh(); private val white = Build().box(520f, .02f, .16f, -140f, .865f, 2.08f).mesh()
    private val sheets = Build().box(520f, .08f, 9.4f, -140f, 5.7f, 6.6f, tilt = -.05f).box(520f, .08f, 9.4f, -140f, 5.7f, -12.4f, tilt = .05f).mesh()
    private val steel = Build().apply { for (z in floatArrayOf(6.6f, -12.4f)) for (i in 0..43) { val x = 90 - i * 12f; box(.24f, 5f, .24f, x, 3.3f, z + if (z > 0) 4 else 0); box(.14f, .3f, 9f, x, 5.5f, z) } }.mesh(); private val lamps = Build().apply { for (z in floatArrayOf(6.6f, -12.4f)) for (i in 0..43) box(5.4f, .07f, .14f, 84 - i * 12f, 5.28f, z - if (z > 0) 2 else -2) }.mesh()
    private val ledBox = Build().box(1.7f, .92f, .16f, 0f, 0f, 0f).mesh(); private val plate = Build().quad(floatArrayOf(-.5f, .5f, 0f), floatArrayOf(-.5f, -.5f, 0f), floatArrayOf(.5f, -.5f, 0f), floatArrayOf(.5f, .5f, 0f), floatArrayOf(0f, 0f, 1f)).mesh()
    private val nameBack = Build().box(4.7f, 2f, .1f, 0f, 2.75f, 0f).box(.12f, 2f, .12f, -1.9f, 1.8f, -.02f).box(.12f, 2f, .12f, 1.9f, 1.8f, -.02f).mesh()
    private fun bez(a: Float, b: Float, c: Float, d: Float, t: Float): Float { val u = 1 - t; return u * u * u * a + 3 * u * u * t * b + 3 * u * t * t * c + t * t * t * d }
    private val roofLine = (0..12).map { val t = it / 12f; bez(0f, .62f, .86f, .86f, t) to bez(-1.63f, -1.5f, -.8f, 0f, t) } + (1..12).map { val t = it / 12f; bez(.86f, .86f, .62f, 0f, t) to bez(0f, .8f, 1.5f, 1.63f, t) }
    private val roof = Build().pull(roofLine, -11.65f, 11.65f).mesh(); private val wall = Build().box(23.3f, 2.85f, .09f, 0f, 0f, 0f, faces = "fk").mesh(); private val wallEdge = Build().box(23.3f, 2.85f, .09f, 0f, 0f, 0f, faces = "rltb").mesh()
    private val ends = Build().box(.1f, 2.85f, 3.2f, -11.6f, 2.5f, 0f).box(.1f, 2.85f, 3.2f, 11.6f, 2.5f, 0f).mesh(); private val under = Build().box(23.3f, .16f, 3.2f, 0f, 1.08f, 0f).box(1f, 2.2f, 1.2f, 12f, 2.3f, 0f).box(3.2f, .4f, 2.3f, -7.6f, .62f, 0f).box(3.2f, .4f, 2.3f, 7.6f, .62f, 0f).mesh()
    private val wheels = Build().apply { for (x in floatArrayOf(-7.6f, 7.6f)) for (d in floatArrayOf(-1.2f, 1.2f)) for (z in floatArrayOf(-.84f, .84f)) wheel(.46f, .13f, x + d, .46f, z) }.mesh()
    private val nose = Build().across(listOf(-10f to 1.05f, 10.2f to 1.05f, 10.45f to 2.3f, 9.55f to 4.05f, -9.55f to 4.05f, -10.05f to 2.25f), -1.62f, 1.62f).mesh(); private val stripe = Build().box(19.4f, .5f, .03f, 0f, 2.25f, -1.67f).box(19.4f, .5f, .03f, 0f, 2.25f, 1.67f).box(.06f, .5f, 3.1f, 10.48f, 1.75f, 0f).mesh()
    private val glass = Build().quad(floatArrayOf(9.78f, 3.72f, 1.35f), floatArrayOf(10.27f, 2.78f, 1.35f), floatArrayOf(10.27f, 2.78f, -1.35f), floatArrayOf(9.78f, 3.72f, -1.35f), floatArrayOf(.89f, .46f, 0f)).mesh(); private val engTop = Build().box(4f, .5f, 2.2f, 0f, 4.3f, 0f).box(.06f, 1.5f, .06f, -3f, 5f, 0f).box(.1f, .05f, 1.8f, -3.4f, 5.6f, 0f).box(3.2f, .4f, 2.3f, -7.6f, .62f, 0f).box(3.2f, .4f, 2.3f, 7.6f, .62f, 0f).mesh(); private val lampsFront = Build().quad(floatArrayOf(10.56f, 1.72f, .8f), floatArrayOf(10.56f, 1.38f, .8f), floatArrayOf(10.56f, 1.38f, 1.12f), floatArrayOf(10.56f, 1.72f, 1.12f), floatArrayOf(1f, 0f, 0f)).quad(floatArrayOf(10.56f, 1.72f, -1.12f), floatArrayOf(10.56f, 1.38f, -1.12f), floatArrayOf(10.56f, 1.38f, -.8f), floatArrayOf(10.56f, 1.72f, -.8f), floatArrayOf(1f, 0f, 0f)).mesh()
    private val inFloor = Build().box(23f, .04f, 3.1f, 0f, 1.2f, 0f).mesh(); private val posts = Build().apply { for (z in floatArrayOf(-.55f, .55f)) for (i in 0..8) box(.04f, .9f, .04f, -10 + i * 2.5f, 2.2f, z) }.mesh()
    private val cone = Build().apply { val n = 28; for (i in 0 until n) { val a = i * 2 * PI.toFloat() / n; val b = (i + 1) * 2 * PI.toFloat() / n; val q = { t: Float, r: Float, y: Float -> floatArrayOf(cos(t) * r, y, sin(t) * r) }; val m = (a + b) / 2; quad(q(a, .34f, 9f), q(a, .62f, 0f), q(b, .62f, 0f), q(b, .34f, 9f), floatArrayOf(cos(m), .03f, sin(m))) } }.mesh()
    private val skyBall = Build().apply { val a = 24; val b = 12; for (j in 0 until b) for (i in 0 until a) { val f = { u: Int, v: Int -> val x = u * 2 * PI.toFloat() / a; val y = v * PI.toFloat() / b; floatArrayOf(cos(x) * sin(y) * 600, cos(y) * 600, sin(x) * sin(y) * 600) }; quad(f(i, j), f(i, j + 1), f(i + 1, j + 1), f(i + 1, j), floatArrayOf(0f, 1f, 0f)) } }.mesh()

    /** The inside of the coach as its class has it. Berths stacked over yours are left out so it can be seen, and the numbers around it are painted on. */
    private var plan: String = ""; private var cushions = Build().mesh(); private var backs = Build().mesh(); private var walls = Build().mesh(); private var mine = Build().mesh(); private var theirs = Build().mesh(); private var painted = Build().mesh(); private var seatAt = floatArrayOf(0f, 1.7f, 0f); private var shown = listOf<Int>()
    private val numbers = Texture { Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888).also { b -> val c = upright(b); val q = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = font; textAlign = Paint.Align.CENTER; strokeJoin = Paint.Join.ROUND }
        shown.take(16).forEachIndexed { i, n -> val s = "$n"; q.textSize = if (s.length > 2) 66f else 88f; val x = i % 4 * 128 + 64f; val y = i / 4 * 128 + 94f; q.style = Paint.Style.STROKE; q.strokeWidth = 15f; q.color = 0xe0101722.toInt(); c.drawText(s, x, y, q); q.style = Paint.Style.FILL; q.color = Color.WHITE; c.drawText(s, x, y, q) } } }
    private fun furnish() {
        val co = p.inside; val key = "${co?.cls}|${co?.bays?.size}|${p.seat}|${p.near}"; if (key == plan) return; plan = key; for (m in listOf(cushions, backs, walls, mine, theirs, painted)) m.free()
        val a = Build(); val b = Build(); val w = Build(); val g = Build(); val h = Build(); val t = Build(); val no = p.seat ?: -2; val tags = ArrayList<Int>()
        fun paint(n: Int, x: Float, y: Float, z: Float, s: Float) { if (tags.size == 16) return; val i = tags.size; tags += n; t.quad(floatArrayOf(x - s, y, z - s), floatArrayOf(x - s, y, z + s), floatArrayOf(x + s, y, z + s), floatArrayOf(x + s, y, z - s), floatArrayOf(0f, 1f, 0f), .25f, .25f, i % 4 * .25f, .75f - i / 4 * .25f) }
        for (e in floatArrayOf(-11.05f, 11.05f)) for (z in floatArrayOf(-1f, 1f)) w.box(1f, 1.5f, 1.05f, e, 1.95f, z)
        val bays = co?.bays.orEmpty(); seatAt = floatArrayOf(0f, 1.7f, 0f)
        // Of a coach nobody can name, nothing is drawn. Chairs would tell a passenger with a berth something wrong.
        if (co == null) Unit else if (!co.sleeps) {
            val all = bays.maxOf { it.size }; val pitch = if (all > 5) .44f else if (all == 5) .48f else .56f; val step = min(1.3f, 19f / bays.size); val x0 = step * (bays.size - 1) / 2
            bays.forEachIndexed { r, row -> val x = x0 - r * step; row.forEachIndexed { k, s -> val z = if (s.wall == 0) -1.47f + pitch * (k + .5f) else 1.47f - pitch * (row.size - k - .5f)
                if (s.no == no) { g.box(pitch + .03f, .15f, pitch, x, 1.665f, z).box(.13f, .76f, pitch, x - .25f, 1.99f, z); seatAt = floatArrayOf(x, 1.7f, z) } else if (s.no in p.near) h.box(pitch, .13f, pitch - .02f, x, 1.66f, z).box(.11f, .74f, pitch - .02f, x - .25f, 1.98f, z) else { a.box(.46f, .12f, pitch - .04f, x, 1.66f, z, faces = "rltfk"); b.box(.1f, .72f, pitch - .04f, x - .25f, 1.98f, z) }
                if (row.any { it.no == no }) paint(s.no, x + .02f, 1.75f, z, .19f) } }
        } else {
            // A cabin for two is shorter than one for four.
            val size = bays.map { l -> if (l.count { it.spot?.side != true } > 2) 1f else .62f }; val len = 19f / size.sum(); var at = 9.5f
            bays.forEachIndexed { i, bay -> val l = size[i] * len; val mid = at - l / 2; at -= l; val me = bay.firstOrNull { it.no == no }; val three = bay.any { it.spot == Spot.MB }; val cabin = co.cabins
                w.box(.05f, if (cabin) 1.5f else .75f, if (cabin) 2.1f else 1.85f, mid - l / 2, if (cabin) 1.95f else 1.58f, if (cabin) -.5f else -.62f); if (cabin) { w.box(l * .3f, 1.5f, .05f, mid - l * .33f, 1.95f, .56f).box(l * .3f, 1.5f, .05f, mid + l * .33f, 1.95f, .56f) }
                for (s in bay) { val side = s.spot?.side == true; val level = s.spot?.level ?: 0; val y = if (level == 0) 1.6f else if (level == 1) 2.28f else if (three && !side) 2.98f else 2.75f
                    val x = if (side) mid else mid + (if (s.wall == 0) 1 else -1) * (l / 2 - .37f); val z = if (side) 1.22f else -.6f; val wide = if (side) min(1.85f, l - .06f) else .64f; val deep = if (side) .56f else 1.8f
                    if (s === me) { g.box(wide + .03f, .16f, deep + .03f, x, y, z); seatAt = floatArrayOf(x, y, z) } else if (me != null && (me.spot?.side == true) == side && me.wall == s.wall && level > (me.spot?.level ?: 0)) continue else (if (s.no in p.near) h else if (level == 0 || side) a else b).box(wide, .12f, deep, x, y, z)
                    if (me != null) paint(s.no, x, y + .1f, if (side) z else .05f, .23f) } }
        }
        cushions = a.mesh(); backs = b.mesh(); walls = w.mesh(); mine = g.mesh(); theirs = h.mesh(); painted = t.mesh(); shown = tags; numbers.refresh()
    }

    private val pMain = Program("""layout(location=0) in vec3 aP;layout(location=1) in vec3 aN;layout(location=2) in vec2 aU;uniform mat4 M,VP,LVP;uniform vec2 rep;varying vec3 P;varying vec3 N;varying vec2 U;varying vec4 S;
void main(){vec4 q=M*vec4(aP,1.);P=q.xyz;N=mat3(M)*aN;U=aU*rep;S=LVP*q;gl_Position=VP*q;}""", """varying vec3 P;varying vec3 N;varying vec2 U;varying vec4 S;uniform sampler2D map,emap;uniform sampler2DShadow shade;uniform vec3 base,emis,eye,sunD,sunC,skyA,skyB,envS,envG,pl[3];uniform float useMap,useE,rough,metal,envK,hemi,tubes,plK,expo,flat_;
vec3 toLin(vec3 c){return mix(c/12.92,pow((c+.055)/1.055,vec3(2.4)),step(.04045,c));}
vec3 toS(vec3 c){return mix(c*12.92,1.055*pow(max(c,vec3(0.)),vec3(1./2.4))-.055,step(.0031308,c));}
vec3 aces(vec3 v){v*=expo/.6;v=mat3(.59719,.07600,.02840,.35458,.90834,.13383,.04823,.01566,.83777)*v;vec3 a=v*(v+.0245786)-.000090537,b=v*(.983729*v+.4329510)+.238081;return clamp(mat3(1.60475,-.10208,-.00327,-.53108,1.10813,-.07276,-.07367,-.00605,1.07602)*(a/b),0.,1.);}
vec3 env(vec3 d,float r){float f=clamp((d.y*20.+4.)/9.,0.,1.);f=mix(f,.45+.35*d.y,r);vec3 c=mix(envG,envS,f);if(d.y>.02){vec2 q=d.xz*(7./d.y);float w=.35+r*4.;float s=0.;for(int i=0;i<3;i++){float z=-5.+float(i)*5.;s+=smoothstep(w,w*.35,abs(q.y-z))*smoothstep(15.,11.,abs(q.x));}c+=vec3(1.,.95,.82)*tubes*s*.35/w;}return c;}
void main(){vec3 n=normalize(N);if(!gl_FrontFacing)n=-n;vec3 al=base;if(useMap>.5)al*=toLin(texture(map,U).rgb);vec3 em=emis;if(useE>.5)em*=toLin(texture(emap,U).rgb);
 vec3 v=normalize(eye-P),c=vec3(0.);
 if(flat_<.5){vec3 dif=al*(1.-metal),f0=mix(vec3(.04),al,metal);float a=max(rough*rough,.02),nv=max(dot(n,v),.001);
 vec3 s=S.xyz/S.w*.5+.5;float sh=1.;if(s.x>0.&&s.x<1.&&s.y>0.&&s.y<1.&&s.z<1.){sh=0.;for(int i=0;i<4;i++)sh+=texture(shade,vec3(s.xy+(vec2(i&1,i>>1)-.5)/700.,s.z-.0016));sh*=.25;}
 float nl=max(dot(n,sunD),0.);vec3 h=normalize(sunD+v);float nh=max(dot(n,h),0.),q=nh*nh*(a*a-1.)+1.,D=a*a/(3.14159*q*q),k=a*.5,G=1./((nl*(1.-k)+k)*(nv*(1.-k)+k)*4.+1e-4);vec3 F=f0+(1.-f0)*pow(1.-max(dot(h,v),0.),5.);
 c+=(dif+F*D*G*3.14159*.5)*sunC*nl*sh;c+=dif*mix(vec3(.147,.108,.072),vec3(.33,.48,.69),n.y*.5+.5)*hemi;
 for(int i=0;i<3;i++){vec3 l=pl[i]-P;float d=length(l);l/=d;float w=pow(clamp(1.-d/34.,0.,1.),1.6)*plK;vec3 hh=normalize(l+v);c+=(dif+f0*pow(max(dot(n,hh),0.),mix(90.,6.,rough))*(1.-rough)*2.)*vec3(1.,.886,.706)*w*max(dot(n,l),0.);}
 vec3 fr=f0+(max(vec3(1.-rough),f0)-f0)*pow(1.-nv,5.);c+=(dif*env(n,1.)+env(reflect(-v,n),rough)*fr*mix(1.,.55,rough))*envK;}
 c+=em;float fg=clamp((length(eye-P)-60.)/270.,0.,1.);c=mix(c,skyB,flat_>1.5?0.:fg);gl_FragColor=vec4(toS(aces(c)),1.);}""")
    private val pDepth = Program("layout(location=0) in vec3 aP;uniform mat4 M,LVP;void main(){gl_Position=LVP*M*vec4(aP,1.);}", "void main(){gl_FragColor=vec4(1.);}")
    private val pBeam = Program("layout(location=0) in vec3 aP;layout(location=1) in vec3 aN;uniform mat4 M,VP;varying float y;varying vec3 n;varying vec3 P;void main(){y=aP.y/9.;n=mat3(M)*aN;vec4 q=M*vec4(aP,1.);P=q.xyz;gl_Position=VP*q;}", "varying float y;varying vec3 n;varying vec3 P;uniform vec3 eye;uniform float a,T;void main(){float f=pow(abs(dot(normalize(n),normalize(eye-P))),1.6);gl_FragColor=vec4(vec3(1.,.74,.30)*f*pow(max(1.-y,0.),1.5)*a*(.9+.1*sin(T*3.)),1.);}")
    private val pPic = Program("layout(location=0) in vec3 aP;layout(location=2) in vec2 aU;uniform mat4 M,VP;varying vec2 U;void main(){U=aU;gl_Position=VP*M*vec4(aP,1.);}", "varying vec2 U;uniform sampler2D map;uniform vec4 tint;uniform float k;void main(){vec4 c=texture(map,U);gl_FragColor=vec4(c.rgb*tint.rgb*k,c.a*tint.a);}")
    private val pSky = Program("layout(location=0) in vec3 aP;uniform mat4 VP;uniform vec3 eye;varying vec3 p;void main(){p=normalize(aP);gl_Position=VP*vec4(aP+eye,1.);}", "varying vec3 p;uniform vec3 a,b;uniform float expo;vec3 toS(vec3 c){return mix(c*12.92,1.055*pow(max(c,vec3(0.)),vec3(1./2.4))-.055,step(.0031308,c));}void main(){gl_FragColor=vec4(mix(b,a,pow(smoothstep(0.,.55,normalize(p).y),.6)),1.);}")

    fun set(o: Platform) { val moved = o.station != p.station || o.tamil != p.tamil; if (!moved && !still && p.track != null && o.track != null && o.track != p.track) { was = p.track; flip = 1f }; p = o.copy(coach = o.coach.coerceIn(0, max(0, o.coaches.lastIndex))); if (moved) nameBoard.refresh(); if (o.arrive) { arr = if (still) 1f else 0f; rush = false }; furnish() }
    fun enter() { leaving = false; goals(); gp.copyInto(pos); gl.copyInto(look); if (p.mode != Platform.Mode.SEAT && !still) { pos[0] += if (p.mode == Platform.Mode.BOARD) 15f else 34f; pos[1] += 1f }; lift = if (p.mode == Platform.Mode.SEAT) .5f else 0f }
    /** A touch ends the arrival: the train comes to its place without more ado. */
    fun hurry() { if (arr < 1f) rush = true }
    /** Where a finger on the five steps holds the view: [high] above the platform from 1 down to 0, then [into] the coach from 0 to 1. */
    fun pose(high: Float, into: Float, dt: Float, W: Float, H: Float) {
        clock += dt; arr = 1f; goals(Platform.Mode.PLATFORM); val a = gp.copyOf(); val b = gl.copyOf(); goals(Platform.Mode.SEAT); val k = ss(0f, 1f, into); for (i in 0..2) { pos[i] = mix(a[i], gp[i], k); look[i] = mix(b[i], gl[i], k) }; pos[0] += 34f * high; pos[1] += high; lift = k; lk = if (p.seat != null) k else 0f
        cam.set(pos.copyOf(), look, W, H, 0f, (.5f - cy) * H)
    }
    /** The place itself. Its label hangs above it on a thin line. */
    fun seatPoint() = floatArrayOf(seatAt[0] - p.coach * L, seatAt[1] + .12f, seatAt[2])
    private fun goals(mode: Platform.Mode = p.mode) { val x = -p.coach * L
        when (mode) { Platform.Mode.SEAT -> { val a = seatAt[0] + x + 4 * (1 - lk); val b = seatAt[1]; val c = seatAt[2]; floatArrayOf(a + 4.2f, b + 4.9f, c + 3.9f).copyInto(gp); floatArrayOf(a - .5f, b + .1f, c - .75f).copyInto(gl) }
            Platform.Mode.BOARD -> { floatArrayOf(x + 4.4f, 2.8f, 16.2f).copyInto(gp); floatArrayOf(x - 5.4f, 3.4f, 5f).copyInto(gl) } else -> { floatArrayOf(x + 13.4f, 3f, 9.6f).copyInto(gp); floatArrayOf(x - .2f, 2.55f, 3.7f).copyInto(gl) } }; if (leaving) { gp[0] += 26f; gp[1] += 1f } }
    fun step(dt: Float, W: Float, H: Float) {
        clock += if (still) 0f else dt; flip = max(0f, flip - dt / .3f); goals(); val q = if (still) 1f else ease(dt, if (leaving) 3f else 2.2f); for (i in 0..2) { pos[i] = mix(pos[i], gp[i], q); look[i] = mix(look[i], gl[i], q) }
        arr = min(1f, arr + dt / if (rush) .35f else 5.2f); lift = if (still) (if (p.mode == Platform.Mode.SEAT) 1f else 0f) else mix(lift, if (p.mode == Platform.Mode.SEAT) 1f else 0f, ease(dt, 2.4f)); lk = mix(lk, if (p.lit) 1f else 0f, if (still) 1f else ease(dt, 3.2f))
        moving = arr < 1f || leaving || flip > 0f || (0..2).any { abs(pos[it] - gp[it]) > .02f || abs(look[it] - gl[it]) > .02f } || abs(lift - (if (p.mode == Platform.Mode.SEAT) 1f else 0f)) > .004f || abs(lk - (if (p.lit) 1f else 0f)) > .01f
        val s = if (still) 0f else 1f; cam.set(floatArrayOf(pos[0] + sin(clock * .23f) * .22f * s, pos[1] + sin(clock * .31f) * .06f * s, pos[2] + cos(clock * .19f) * .12f * s), look, W, H, 0f, (.5f - cy) * H)
    }

    private var depthPass = false; private var day = 0f
    private fun put(g: Mesh, m: Mat, x: Float = 0f, y: Float = 0f, z: Float = 0f, turn: Float = 0f, e: Float = 1f, sx: Float = 1f, sy: Float = 1f, plain: Float = 0f) {
        val t = FloatArray(16); Matrix.setIdentityM(t, 0); Matrix.translateM(t, 0, x, y, z); if (turn != 0f) Matrix.rotateM(t, 0, Math.toDegrees(turn.toDouble()).toFloat(), 0f, 1f, 0f); if (sx != 1f || sy != 1f) Matrix.scaleM(t, 0, sx, sy, 1f)
        if (depthPass) { pDepth.m("M", t); g.draw(); return }
        m.map?.bind(0); m.emap?.bind(1); pMain.m("M", t).f3("base", m.color).f("rough", m.rough).f("metal", m.metal).f("useMap", if (m.map != null) 1f else 0f).f("useE", if (m.emap != null) 1f else 0f).f3("emis", m.emis.times(e)).f2("rep", m.ru, m.rv).f("envK", m.env).f("flat_", plain); g.draw()
    }
    private fun off(k: Float, a: FloatArray, b: FloatArray, c: FloatArray, dusk: Float) = mix(mix(a, b, dusk), c, k)
    private val mSteel = std(0x3b5566, .45f, .7f); private val mSheet = std(0x5d6f7a, .5f, .5f); private val mRoof = std(0x8d949b, .42f, .6f); private val mWheel = std(0x7d848b, .3f, .9f); private val mEnd = std(0x5b1210, .6f, .2f); private val mEng = std(0xa3221b, .3f, .25f); private val mGlass = std(0x0b1016, .08f, .6f); private val mRail = std(0xb9bfc6, .22f, 1f); private val mSlp = std(0x6a655e, .9f, 0f); private val mYel = std(0xf0b41c, .55f, 0f); private val mWht = std(0xe9e6dd, .6f, 0f)
    private val mBed = Mat(floatArrayOf(1f, 1f, 1f), 1f, 0f, gravel); private val mFloor = Mat(lin(0xa8a49c), .36f, .05f, tile, env = .8f); private val mLamp = Mat(floatArrayOf(.1f, .1f, .1f), 1f, 0f, emis = lin(0xfff0d2)); private val mWall = Mat(floatArrayOf(1f, 1f, 1f), .3f, .25f, sideDay, floatArrayOf(1f, 1f, 1f), sideLit); private val mSeatA = std(0x1f5f9e, .55f, 0f); private val mSeatB = std(0x2a73ba, .5f, 0f); private val mMine = Mat(lin(0xb87400), .6f, 0f, emis = lin(0xff9d0a)); private val mGone = std(0x6b7078, .6f, 0f); private val mNear = Mat(lin(0xb98a3c), .55f, 0f, emis = lin(0x4a3008)); private val mCabin = std(0xc9d2da, .6f, 0f); private val mInFloor = std(0x7b8794, .5f, .1f); private val mPost = std(0xc3ccd4, .3f, .8f); private val mFront = Mat(floatArrayOf(0f, 0f, 0f), 1f, 0f, emis = floatArrayOf(3f, 2.9f, 2.6f))

    private fun solids(day: Float) {
        val sel = p.coach; val run = (1 - (1 - (1 - arr).pow(2.6f))) * -330; val up = lift * lift * 26; val n = p.coaches.size; val cx = -sel * L
        // The world is long, so it moves with the coach in steps the eye cannot see.
        val far = if (n > 13) floor(cx / 132) * 132 + 132 else 0f
        if (!depthPass) { put(bed, mBed); put(rails, mRail, far); put(sleepers, mSlp, far); put(floors, mFloor, far); put(yellow, mYel, far); put(white, mWht, far) }
        if (lift < .97f) { val y = up * 1.3f; put(sheets, mSheet, far, y); put(steel, mSteel, far, y); if (!depthPass) { put(lamps, mLamp, far, y, e = mix(3.2f, .9f, day)); if (p.train) p.coaches.indices.forEach { i -> put(ledBox, dark, -i * L, 4.62f + y, 5.1f, .62f); put(plate, Mat(floatArrayOf(.02f, .02f, .02f), .4f, 0f, emis = floatArrayOf(1f, 1f, 1f), emap = ledTex(if (i == sel && arr < .85f) "--" else p.over(i))), -i * L + sin(.62f) * .085f, 4.62f + y, 5.1f + cos(.62f) * .085f, .62f, if (i == sel && p.mark) 2.6f + .5f * sin(clock * 5) else .75f, 1.56f, .78f) }; if (p.mode != Platform.Mode.BOARD) sign(cx + cos(.62f) * 1.95f, 4.62f + y, 5.1f - sin(.62f) * 1.95f, .62f, 1f) } }
        if (lift < .5f) { val b = p.mode == Platform.Mode.BOARD; val bx = cx - if (b) 5.4f else 9f; val bz = if (b) 5f else 7.4f; val a = if (b) .72f else .62f; put(nameBack, dark, bx, .2f, bz, a); if (!depthPass) put(plate, Mat(floatArrayOf(1f, 1f, 1f), .5f, 0f, nameBoard, floatArrayOf(.22f, .22f, .22f), nameBoard), bx + sin(a) * .06f, 2.95f, bz + cos(a) * .06f, a, 1f, 4.6f, 1.9f) }
        if (lift < .5f && !depthPass && p.mode == Platform.Mode.BOARD) sign(cx - 5.4f, 4.55f, 5f, .72f, 1.2f)
        if (!p.train) return
        val lit = mix(.95f, .5f, day)
        for (i in 0 until n) { val x = run - i * L; if (abs(x - pos[0]) > 190) continue
            if (i == 0 && isEngine(p.coaches[0])) { put(nose, mEng, x); put(stripe, cream, x); put(engTop, und, x); if (!depthPass) { put(glass, mGlass, x); put(wheels, mWheel, x); put(lampsFront, mFront, x, plain = 2f) }; continue }
            val me = i == sel; val open = me && lift > .9f; put(ends, mEnd, x); put(under, und, x); if (!depthPass) put(wheels, mWheel, x)
            val e = lit * if (me && arr > .97f) 1.5f else 1f; put(wall, mWall, x, 2.5f, -1.6f, e = e); put(wallEdge, mEnd, x, 2.5f, -1.6f)
            if (!open) { val y = 2.5f - if (me) min(lift * 2.6f, 2.5f) else 0f; put(wall, mWall, x, y, 1.6f, e = e); put(wallEdge, mEnd, x, y, 1.6f); if (!depthPass && !(me && (lift > .02f || !p.mark))) for (d in floatArrayOf(-5.4f, 5.4f)) put(plate, Mat(floatArrayOf(1f, 1f, 1f), .3f, .2f, nameTex(p.coaches[i])), x + d, 1.72f, 1.652f, sx = 2.4f, sy = .56f) }
            if (!(me && lift > .96f)) put(roof, mRoof, x, 3.92f + if (me) up else 0f)
        }
        if (lift > .02f && run > -.5f) { put(inFloor, mInFloor, cx); put(cushions, mSeatA, cx); put(backs, mSeatB, cx); put(walls, mCabin, cx); if (p.inside?.sleeps == false) put(posts, mPost, cx); if (p.near.isNotEmpty()) put(theirs, if (p.lit) mNear else mGone, cx); if (p.seat != null) { if (p.lit) put(mine, mMine, cx, e = lk * (.85f + .2f * sin(clock * 2.417f))) else put(mine, mGone, cx) } }
    }
    /** The platform on a board of its own, as large as the coach. It turns over when the number changes. What is only expected carries a question mark and shines less. */
    private fun sign(x: Float, y: Float, z: Float, turn: Float, big: Float) { val now = p.track ?: return; val s = max(.03f, abs(2 * flip - 1)); val no = if (flip > .5f) was ?: now else now
        put(ledBox, dark, x, y, z, turn, sx = big, sy = big * s); put(plate, Mat(floatArrayOf(.02f, .02f, .02f), .4f, 0f, emis = floatArrayOf(1f, 1f, 1f), emap = ledTex("PF $no" + if (p.sure || no == "?" || no == "--") "" else "?")), x + sin(turn) * .085f * big, y, z + cos(turn) * .085f * big, turn, if (p.sure) 2.6f else 1.5f, 1.56f * big, .78f * big * s) }
    private fun isEngine(s: String) = s.uppercase().let { it.startsWith("ENG") || it == "L" || it == "LOCO" }

    fun draw(W: Int, H: Int, day: Float, dusk: Float) {
        this.day = day; val target = IntArray(1); glGetIntegerv(GL_FRAMEBUFFER_BINDING, target, 0); shadowMap(); val cx = -p.coach * L; val sx = 14f; val sy = mix(20f, 34f, day); val sz = 24f; val sl = sqrt(sx * sx + sy * sy + sz * sz)
        val a = FloatArray(16); val b = FloatArray(16); Matrix.setLookAtM(a, 0, cx + sx, sy, sz, cx, 0f, 0f, 0f, 1f, 0f); Matrix.orthoM(b, 0, -34f, 34f, -24f, 24f, 1f, 90f); Matrix.multiplyMM(lvp, 0, b, 0, a, 0)
        glDisable(GL_CULL_FACE); Blend.off(); glEnable(GL_DEPTH_TEST); glDepthMask(true); glBindFramebuffer(GL_FRAMEBUFFER, fbo); glViewport(0, 0, 1024, 1024); glClear(GL_DEPTH_BUFFER_BIT); depthPass = true; pDepth.use().m("LVP", lvp); solids(day); depthPass = false
        glBindFramebuffer(GL_FRAMEBUFFER, target[0]); glViewport(0, 0, W, H)
        val skyA = off(day, lin(0x050a18), rgb(0x1c2a55), rgb(0x4f9ad6), dusk); val skyB = off(day, rgb(0x1a2436), rgb(0xe8824a), rgb(0xd9ecf7), dusk)
        glDisable(GL_DEPTH_TEST); glDepthMask(false); pSky.use().m("VP", cam.vp).f3("eye", cam.pos).f3("a", skyA).f3("b", skyB); skyBall.draw(); glEnable(GL_DEPTH_TEST); glDepthMask(true)
        glActiveTexture(GL_TEXTURE2); glBindTexture(GL_TEXTURE_2D, depth); val dl = day > .5f; val n = 1 - day; val pk = n * .5f * (1 - lift * .3f)
        pMain.use().m("VP", cam.vp).m("LVP", lvp).i("map", 0).i("emap", 1).i("shade", 2).f3("eye", cam.pos).f3("sunD", floatArrayOf(sx / sl, sy / sl, sz / sl)).f3("sunC", (if (dl) rgb(0xfff1d8) else if (dusk > .4f) rgb(0xff9b5c) else rgb(0x8fb0ff)).times(mix(.28f, 2.4f, day))).f3("skyB", skyB.times(mix(.55f, 1f, day))).f3("envS", if (dl) lin(0xbcdcf2) else lin(0x16243c)).f3("envG", if (dl) lin(0x8d8778) else lin(0x0a0b0e)).f("tubes", if (dl) 2.4f else 3.2f).f("hemi", mix(.22f, .55f, day)).f("plK", pk).fv3("pl", FloatArray(9) { val i = it / 3; when (it % 3) { 0 -> cx + 10 - i * 13; 1 -> 5f; else -> 4.6f } }).f("expo", mix(1f, .95f, day))
        solids(day)
        glDepthMask(false); val run = (1 - arr).pow(2.6f) * -330; val m = FloatArray(16)
        if (p.train && p.mark && p.mode == Platform.Mode.PLATFORM) { Blend.normal(); Matrix.setIdentityM(m, 0); Matrix.translateM(m, 0, cx, .885f, 4.7f); Matrix.rotateM(m, 0, -90f, 1f, 0f, 0f); val s = 2.6f * (1 + .05f * sin(clock * 3)); Matrix.scaleM(m, 0, s, s, 1f); feet.bind(0); pPic.use().m("VP", cam.vp).m("M", m).i("map", 0).f("k", 1f); tint(1f, 1f, 1f, 1f); plate.draw() }
        if (p.train && lift > .5f && run > -.5f && shown.isNotEmpty()) { Blend.normal(); Matrix.setIdentityM(m, 0); Matrix.translateM(m, 0, cx, 0f, 0f); numbers.bind(0); pPic.use().m("VP", cam.vp).m("M", m).i("map", 0).f("k", 1f); tint(1f, 1f, 1f, (lift - .5f) * 2); painted.draw() }
        glBlendFunc(GL_SRC_ALPHA, GL_ONE); glEnable(GL_BLEND)
        if (p.train && isEngine(p.coaches.first()) && lift < .5f) { glow.bind(0); pPic.use().m("VP", cam.vp).i("map", 0).f("k", 1f); tint(1f, .82f, .55f, mix(1f, .45f, day)); for ((y, z, s) in listOf(Triple(1.55f, -.95f, 5f), Triple(1.55f, .95f, 5f), Triple(4.05f, 0f, 7.5f))) { Matrix.setIdentityM(m, 0); val v = cam.view; val x = run + 10.7f; m[0] = v[0] * s; m[1] = v[4] * s; m[2] = v[8] * s; m[4] = v[1] * s; m[5] = v[5] * s; m[6] = v[9] * s; m[8] = v[2]; m[9] = v[6]; m[10] = v[10]; m[12] = x; m[13] = y; m[14] = z; pPic.m("M", m); plate.draw() } }
        if (p.mode != Platform.Mode.BOARD && p.train && (p.mark || p.mode == Platform.Mode.SEAT)) { val seat = p.mode == Platform.Mode.SEAT; val k = (if (seat) lk * 1.2f else if (arr > .9f) 1f else .55f) * mix(.34f, if (seat) .26f else .5f, day); Matrix.setIdentityM(m, 0); if (seat) { Matrix.translateM(m, 0, seatAt[0] + cx - .1f, seatAt[1] - .1f, seatAt[2]); Matrix.scaleM(m, 0, .8f, .8f, .8f) } else { Matrix.translateM(m, 0, cx, .88f, 4.7f); Matrix.scaleM(m, 0, 1.9f, .5f, 1.9f) }; if (k > .01f) { pBeam.use().m("VP", cam.vp).m("M", m).f3("eye", cam.pos).f("a", k).f("T", clock); cone.draw() } }
        Blend.off(); glDepthMask(true)
    }
    private fun tint(r: Float, g: Float, b: Float, a: Float) { val n = IntArray(1); glGetIntegerv(GL_CURRENT_PROGRAM, n, 0); glUniform4f(glGetUniformLocation(n[0], "tint"), r, g, b, a) }
    private fun shadowMap() {
        if (fboGen == Ctx.gen) return; val n = IntArray(1); glGenTextures(1, n, 0); depth = n[0]; glActiveTexture(GL_TEXTURE2); glBindTexture(GL_TEXTURE_2D, depth); glTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT24, 1024, 1024, 0, GL_DEPTH_COMPONENT, GL_UNSIGNED_INT, null)
        for ((k, v) in listOf(GL_TEXTURE_MIN_FILTER to GL_LINEAR, GL_TEXTURE_MAG_FILTER to GL_LINEAR, GL_TEXTURE_WRAP_S to GL_CLAMP_TO_EDGE, GL_TEXTURE_WRAP_T to GL_CLAMP_TO_EDGE, GL_TEXTURE_COMPARE_MODE to GL_COMPARE_REF_TO_TEXTURE, GL_TEXTURE_COMPARE_FUNC to GL_LEQUAL)) glTexParameteri(GL_TEXTURE_2D, k, v)
        glGenFramebuffers(1, n, 0); fbo = n[0]; glBindFramebuffer(GL_FRAMEBUFFER, fbo); glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, depth, 0); glDrawBuffers(1, intArrayOf(GL_NONE), 0); glReadBuffer(GL_NONE)
        if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) Log.w("Railcomet", "shadow map not complete"); fboGen = Ctx.gen
    }
}
