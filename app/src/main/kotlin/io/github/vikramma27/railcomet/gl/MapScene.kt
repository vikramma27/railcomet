package io.github.vikramma27.railcomet.gl

import android.content.Context
import android.opengl.GLES30.*
import android.opengl.Matrix
import android.util.Half
import railcomet.core.Network
import railcomet.core.Route
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
import kotlin.random.Random

internal fun mapX(lon: Double) = ((lon - 79) * .98).toFloat()
internal fun mapZ(lat: Double) = (11 - lat).toFloat()
internal fun ground(x: Float, z: Float, h: Float = 0f) = sqrt(max(RAD * RAD - x * x - z * z, 1f)) - RAD + h

/** A route laid on the curved map. Distances are in map units; [at] turns kilometres along the route into them. */
class ScenePath(route: Route) {
    val x: FloatArray; val z: FloatArray; val s: FloatArray; private val km: DoubleArray
    init {
        val xs = ArrayList<Float>(); val zs = ArrayList<Float>(); val ks = ArrayList<Double>()
        route.pts.forEachIndexed { i, p -> val a = mapX(p[1]); val b = mapZ(p[0]); if (i == 0 || hypot(a - xs.last(), b - zs.last()) > .002f || i == route.pts.lastIndex) { xs += a; zs += b; ks += route.cum[i] } }
        x = xs.toFloatArray(); z = zs.toFloatArray(); km = ks.toDoubleArray(); s = FloatArray(x.size); for (i in 1 until x.size) s[i] = s[i - 1] + hypot(x[i] - x[i - 1], z[i] - z[i - 1])
    }
    val len get() = s.last()
    fun at(k: Double): Float { if (k <= 0 || km.size < 2) return 0f; if (k >= km.last()) return len; var i = 1; while (i < km.lastIndex && km[i] < k) i++; val w = km[i] - km[i - 1]; return if (w <= 0) s[i] else mix(s[i - 1], s[i], ((k - km[i - 1]) / w).toFloat()) }
    fun pos(d0: Float): FloatArray { if (s.size < 2) return floatArrayOf(x[0], z[0]); val d = cl(d0, 0f, len); val q = java.util.Arrays.binarySearch(s, d); val i = (if (q >= 0) q else -q - 1).coerceIn(1, s.lastIndex); val w = s[i] - s[i - 1]; val f = if (w <= 0f) 0f else (d - s[i - 1]) / w; return floatArrayOf(mix(x[i - 1], x[i], f), mix(z[i - 1], z[i], f)) }
    /** Which way the line runs here, in degrees, for a camera that looks along it. */
    fun heading(d: Float): Float { val a = pos(min(d + .25f, len)); val b = pos(max(d - .25f, 0f)); return Math.toDegrees(atan2((a[0] - b[0]).toDouble(), -(a[1] - b[1]).toDouble())).toFloat() }
    internal val points by lazy { FloatArray(x.size * 3) { val i = it / 3; when (it % 3) { 0 -> x[i]; 1 -> ground(x[i], z[i], .012f); else -> z[i] } } }
}

internal fun ribbon(lines: List<Pair<FloatArray, FloatArray>>): Mesh {
    val n = lines.sumOf { it.second.size }; val d = FloatArray(n * 2 * 11); val ix = IntArray(lines.sumOf { max(0, it.second.size - 1) } * 6); var o = 0; var q = 0; var v = 0
    for ((p, s) in lines) for (i in s.indices) {
        val m = max(i - 1, 0) * 3; val k = min(i + 1, s.lastIndex) * 3
        for (side in intArrayOf(-1, 1)) { for (c in 0..2) d[o++] = p[i * 3 + c]; for (c in 0..2) d[o++] = p[m + c]; for (c in 0..2) d[o++] = p[k + c]; d[o++] = side.toFloat(); d[o++] = s[i] }
        if (i > 0) { ix[q++] = v - 2; ix[q++] = v - 1; ix[q++] = v; ix[q++] = v; ix[q++] = v - 1; ix[q++] = v + 1 }
        v += 2
    }
    return Mesh(d, intArrayOf(3, 3, 3, 2), ix)
}

data class Comet(val id: String, val path: ScenePath, val km: Double, val color: Long, val main: Boolean = false, val star: Boolean = false, val ghost: Boolean = false, val broken: Boolean = false, val dead: Boolean = false, val noHead: Boolean = false, /** Somebody's way to the station. Its light never becomes a train. */ val foot: Boolean = false, val cut: Pair<Double, Double>? = null)
data class Look(val lat: Double, val lon: Double, val dist: Float, val pitch: Float, val head: Float, val cy: Float, val speed: Float = 1.9f)
data class Pillar(val lat: Double, val lon: Double, val color: Long, val h: Float = .8f)
data class Dome(val lat: Double, val lon: Double, val km: Double, val color: Long)
data class Tag(val text: String, val lat: Double, val lon: Double, val hot: Boolean = false)

/** South India from orbit: the real rail lines, trains drawn as comets, and the moments when something changes. */
internal class MapScene(private val ctx: Context, net: Network) {
    var W = 1f; var H = 1f; var dpr = 1f; var still = false; var clock = 0f
    var day = 0f; var dusk = 1f; private var sun = floatArrayOf(-1f, .05f, -.2f); private var dayTo = 0f; private var duskTo = 1f; private var sunTo = sun.copyOf()
    private var x = 0f; private var z = 0f; private var dist = 26f; private var pitch = 40f; private var head = -10f; private var cy = .33f; private var goal = Look(9.2, 79.3, 26f, 40f, -10f, .33f)
    private var orbit = 0f; private var shake = 0f; var alarm = 0f; private set; private var alarmTo = 0f; private var aCol = rgb(0xff3b2f)
    /** How far the panel is lowered, how near two fingers have brought the map, and whether anything is still on its way. */
    var openTo = 0f; private var openK = 0f; var zoomTo = 1f; private var zoom = 1f; var moving = true; private set; private var seenDist = 26f; private var fallTo: Look? = null; private var fallT = 0f
    val cam = Camera(34f, .02f, 90f); private val test = Camera(34f, .02f, 90f); private val m = FloatArray(16); private val mvp = FloatArray(16)
    var buzz: (LongArray) -> Unit = {}

    private val pGround = Program(Sh.GV, Sh.GF); private val pSky = Program(Sh.SV, Sh.SF); private val pLine = Program(Sh.LV, Sh.LF); private val pHead = Program(Sh.HV, Sh.HF); private val pRing = Program(Sh.QV, Sh.RINGF); private val pPillar = Program(Sh.QV, Sh.PILLARF); private val pEmber = Program(Sh.EV, Sh.EF); private val pDome = Program(Sh.DV, Sh.DF); private val pCloud = Program(Sh.OV, Sh.OF); private val pBox = Program(Sh.BV, Sh.BF); private val pFlat = Program(Sh.QV, Sh.FLATF)
    private val quad = Mesh(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f), intArrayOf(2), intArrayOf(0, 1, 2, 2, 1, 3)); private val land = groundMesh(); private val sky = sphere(60f, 48, 32, false); private val half = sphere(1f, 48, 20, true)
    private val netLines = ribbon(net.edges.filter { it.pts.size > 1 }.map { e -> val p = FloatArray(e.pts.size * 3); val s = FloatArray(e.pts.size); e.pts.forEachIndexed { i, q -> val a = mapX(q[1]); val b = mapZ(q[0]); p[i * 3] = a; p[i * 3 + 1] = ground(a, b, .012f); p[i * 3 + 2] = b; if (i > 0) s[i] = s[i - 1] + hypot(a - p[i * 3 - 3], b - p[i * 3 - 1]) }; p to s })
    private val box = cube(); private val dot = Mesh(floatArrayOf(0f, 0f, 0f), intArrayOf(3), null, GL_POINTS, true)
    private var maps = IntArray(2); private var mapGen = -1

    private inner class Track(var o: Comet) {
        val mesh = ribbon(listOf(o.path.points to o.path.s)); var a = 0f; var s = o.path.at(o.km); var rr = 99f; var size = 1f; var c = rgb(o.color); var to = c; var brk = 0f; var gh = 0f; var gone = false; var hide = false; var glow = false; var run = -1f; var rc = -1f; var car = 0f
    }
    private var tracks = ArrayList<Track>(); private val paths = HashMap<ScenePath, Unit>()
    private interface Fx { val main: Boolean; fun step(dt: Float): Boolean; fun draw() {}; fun end() {} }
    private val fxs = ArrayList<Fx>()
    private inner class Post(val o: Pillar) { val x = mapX(o.lon); val z = mapZ(o.lat); val c = rgb(o.color); var k = 0f; var gone = false }
    private val posts = ArrayList<Post>(); private var dome: Dome? = null; private var domeOn = false; private var domeK = 0f; private var domeR = 0f
    private inner class Beam(val mesh: Mesh) { var k = 0f; var gone = false }
    private val beams = ArrayList<Beam>()

    fun setClock(min: Int, now: Boolean = false) {
        val f = (min - 380) / 690f; val el = if (f in 0f..1f) sin(f * PI.toFloat()) else -min(abs(if (f < 0) f else f - 1) * 3, 1f)
        dayTo = ss(.1f, .42f, el); duskTo = ss(-.34f, 0f, el) * (1 - dayTo); val az = if (f < .5f) 1f else -1f; sunTo = floatArrayOf(az * max(.15f, 1 - max(el, 0f) * .75f), max(el, .03f), -.42f)
        if (now) { day = dayTo; dusk = duskTo; sun = sunTo.copyOf() }
    }
    fun look(l: Look, now: Boolean = false) { goal = l; if (now) from(l) }
    /** Puts the camera somewhere without changing where it is going. */
    fun from(l: Look) { x = mapX(l.lon); z = mapZ(l.lat); dist = l.dist; pitch = l.pitch; head = l.head; cy = l.cy }
    fun pose(l: Look) { goal = l; from(l) }
    val far get() = max(16f, seenDist * 1.4f)
    fun far(l: Look) = hypot(mapX(l.lon) - x, mapZ(l.lat) - z) > .6f || dist > 3f
    fun settleHere() { zoomTo = 1f }
    /** With [turns], the direction is chosen from which the camera can come nearest. */
    fun fit(l: Look, pts: List<DoubleArray>, hi: Float, lo: Float, turns: List<Float>? = null) = look(turns?.map { fitted(l.copy(head = it), pts, hi, lo) }?.minByOrNull { it.dist } ?: fitted(l, pts, hi, lo))
    private fun fitted(l: Look, pts: List<DoubleArray>, hi: Float, lo: Float): Look {
        if (W < 2 || H < 2 || lo - hi < 90) return l; var g = l.copy(cy = cl((hi + lo) / 2 / H, .2f, .5f)); val a = mapX(l.lon); val b = mapZ(l.lat)
        for (i in 0 until 30) { aim(test, a, b, g.dist, g.head, g.pitch, g.cy, 0f); if (pts.all { q -> val u = mapX(q[1]); val v = mapZ(q[0]); test.project(u, ground(u, v, .012f), v)?.let { val sx = (it[0] * .5f + .5f) * W; val sy = (.5f - it[1] * .5f) * H; sx in 24f..W - 24 && sy in hi + 24..lo - 24 } == true }) break; g = g.copy(dist = g.dist * 1.08f) }
        return g
    }
    fun light(lat: Double, lon: Double, color: Long, big: Float) = ring(mapX(lon), mapZ(lat), rgb(color), big, .9f)
    /** A new report: the comet goes to its new place and a ring runs out from it. */
    fun landed(id: String) { if (still) return; val t = tracks.firstOrNull { it.o.id == id && !it.gone } ?: return; val p = t.o.path.pos(t.o.path.at(t.o.km)); ring(p[0], p[1], t.to, 1.4f, .9f) }
    /** The first look on the day of a journey: from high above down to the train, then back to the whole state. Any touch ends it. */
    fun fall(l: Look) { if (!still) { fallTo = l; fallT = 0f } }
    fun touched() { fallTo = null }
    private fun aim(c: Camera, x: Float, z: Float, ds: Float, head: Float, pitch: Float, cy: Float, sway: Float) {
        val hd = Math.toRadians((head + orbit + sin(clock * .11f) * 3.2f * sway).toDouble()); val pt = Math.toRadians((pitch + sin(clock * .17f) * .5f * sway).toDouble()); val y = ground(x, z)
        c.set(floatArrayOf(x - (sin(hd) * cos(pt)).toFloat() * ds, y + sin(pt).toFloat() * ds, z + (cos(hd) * cos(pt)).toFloat() * ds), floatArrayOf(x, y, z), W, H, shake * sin(clock * 71) * 7, (.5f - cy) * H + shake * cos(clock * 57) * 7, shake * sin(clock * 63) * .012f)
    }
    fun spin(d: Float) { orbit = cl(orbit + d, -38f, 38f) }
    fun alarm(v: Float, c: Long?) { alarmTo = v; if (c != null) aCol = rgb(c) }
    fun setTrains(list: List<Comet>) {
        for (t in tracks) if (list.none { it.id == t.o.id && it.path === t.o.path }) t.gone = true
        for (l in list) { val t = tracks.firstOrNull { it.o.id == l.id && it.o.path === l.path } ?: Track(l).also { tracks += it }; t.gone = false; t.o = l; t.to = rgb(l.color) }
    }
    fun pillars(list: List<Pillar>) { posts.forEach { p -> p.gone = list.none { it.lat == p.o.lat && it.lon == p.o.lon && it.color == p.o.color } }; for (l in list) if (posts.none { !it.gone && it.o.lat == l.lat && it.o.lon == l.lon && it.o.color == l.color }) { val p = Post(l); posts += p; ring(p.x, p.z, p.c, .35f, .9f) } }
    fun dome(d: Dome?) { domeOn = d != null; if (d != null) { if (dome == null || dome!!.lat != d.lat) domeR = 0f; dome = d } }
    fun beams(id: String, n: Int) {
        beams.forEach { it.gone = true }; val t = tracks.firstOrNull { it.o.id == id } ?: return
        for (i in 0 until n) {
            val (px, pz) = t.o.path.pos(t.s).let { it[0] to it[1] }; val a = i * 2.4f + .7f; val d = .1f + .05f * (i % 3); val ax = px + cos(a) * d; val az = pz + sin(a) * d; val p = FloatArray(17 * 3); val s = FloatArray(17)
            for (j in 0..16) { val k = j / 16f; val q = mix(ax, px, k); val w = mix(az, pz, k); p[j * 3] = q; p[j * 3 + 1] = ground(q, w, .012f + sin(k * PI.toFloat()) * .05f + .035f * (1 - k)); p[j * 3 + 2] = w; s[j] = k }
            beams += Beam(ribbon(listOf(p to s))); ring(ax, az, rgb(0xffd27a), .05f, .8f)
        }
    }

    private fun ring(x: Float, z: Float, col: FloatArray, big: Float = 1.6f, life: Float = 1.7f) { fxs += object : Fx {
        override val main = false; var t = 0f
        override fun step(dt: Float): Boolean { t += dt; return t > life }
        override fun draw() { Matrix.setIdentityM(m, 0); Matrix.translateM(m, 0, x, ground(x, z, .015f), z); Matrix.rotateM(m, 0, -90f, 1f, 0f, 0f); Matrix.scaleM(m, 0, big, big, big); Matrix.multiplyMM(mvp, 0, cam.vp, 0, m, 0); pRing.use().m("mvp", mvp).f("k", 1 - (1 - cl(t / life)).pow(2.4f)).f3("col", col); quad.draw() }
    } }
    private fun embers(x: Float, z: Float, col: FloatArray, n: Int = 260) {
        val d = FloatArray(n * 4); val v = FloatArray(n * 3)
        for (i in 0 until n) { val a = Random.nextFloat() * 6.28f; val s = (.05f + Random.nextFloat() * .75f).pow(1.4f); d[i * 4] = x; d[i * 4 + 1] = ground(x, z, .02f); d[i * 4 + 2] = z; d[i * 4 + 3] = .8f + Random.nextFloat() * 1.5f; v[i * 3] = cos(a) * s; v[i * 3 + 1] = (.15f + Random.nextFloat() * .85f) * .75f; v[i * 3 + 2] = sin(a) * s }
        val mesh = Mesh(d, intArrayOf(3, 1), null, GL_POINTS, true)
        fxs += object : Fx { override val main = false; var t = 0f
            override fun step(dt: Float): Boolean { t += dt; for (i in 0 until n) { v[i * 3 + 1] -= .75f * dt; for (c in 0..2) d[i * 4 + c] += v[i * 3 + c] * dt; val y = ground(d[i * 4], d[i * 4 + 2], .006f); if (d[i * 4 + 1] < y) { d[i * 4 + 1] = y; v[i * 3 + 1] *= -.3f; v[i * 3] *= .6f; v[i * 3 + 2] *= .6f } }; mesh.update(d); if (t > 2.4f) { mesh.free(); return true }; return false }
            override fun draw() { pEmber.use().m("vp", cam.vp).f("t", t).f("z", dpr).f3("col", col); mesh.draw() } }
    }
    /** The big moments. [hit] is called on the beat when the words should land. */
    fun play(kind: String, id: String, hit: () -> Unit) {
        fxs.filter { it.main }.forEach { it.end() }; fxs.removeAll { it.main }; val t = tracks.firstOrNull { it.o.id == id && !it.gone }; if (t == null || still) { hit(); return }; val base = rgb(t.o.color)
        when (kind) {
            "cancel" -> { t.rr = 0f; t.size = 1f; fxs += object : Fx { override val main = true; var f = 0f; var h = false
                override fun end() { t.rr = 99f; t.size = 1f; if (!h) { h = true; hit() } }
                override fun step(dt: Float): Boolean { f += dt
                    if (!h) { t.size = 1 + ss(.5f, 1.05f, f) * 2.6f + sin(f * 34) * .16f * f; if (f > 1.1f) { h = true; val (px, pz) = t.o.path.pos(t.s).let { it[0] to it[1] }; ring(px, pz, base, 1.5f, 1.9f); ring(px, pz, rgb(0xffb089), .7f, 1.1f); embers(px, pz, base); shake = 1f; buzz(longArrayOf(0, 90, 50, 160)); hit() } }
                    else { t.size = mix(t.size, .34f, ease(dt, 6f)); t.rr = (f - 1.1f) * 1.5f; if (f > 4) { t.rr = 99f; t.size = .34f; return true } }
                    return false } } }
            // The way that has been travelled glows once, from its start to its end.
            "done" -> { hit(); fxs += object : Fx { override val main = true; var f = 0f
                override fun end() { t.run = -1f; t.glow = false }
                override fun step(dt: Float): Boolean { f += dt; t.glow = true; t.run = ss(0f, 1.8f, f) * t.o.path.len; if (f > 2.1f) { end(); return true }; return false } } }
            "late" -> fxs += object : Fx { override val main = true; var f = 0f; var n = 0
                override fun end() { t.size = 1f; if (n == 0) { n = 1; hit() } }
                override fun step(dt: Float): Boolean { f += dt; t.size = 1 + .35f * abs(sin(f * 3)); if (f > .55f + n * .5f && n < 3) { val p = t.o.path.pos(t.s); ring(p[0], p[1], base, .55f + n * .3f, 1.5f); if (n == 0) { buzz(longArrayOf(0, 70)); hit() }; n++ }; if (f > 3.2f) { t.size = 1f; return true }; return false } }
            else -> {
                val p0 = t.o.path.pos(0f); val px = p0[0]; val pz = p0[1]; val y = ground(px, pz, .012f); val n = 46; val p = FloatArray((n + 1) * 3); val s = FloatArray(n + 1)
                for (i in 0..n) { val k = i / n.toFloat(); val e = 1 - (1 - k).pow(1.5f); p[i * 3] = mix(px + 3.4f, px, k); p[i * 3 + 1] = mix(5.2f, y, e); p[i * 3 + 2] = mix(pz - 5.5f, pz, k); s[i] = k * 3 }
                val mesh = ribbon(listOf(p to s)); t.rr = 0f; t.hide = true; t.run = 0f
                fxs += object : Fx { override val main = true; var f = 0f; var h = false
                    override fun end() { mesh.free(); t.rr = 99f; t.hide = false; t.run = -1f; t.rc = -1f; if (!h) { h = true; hit() } }
                    override fun step(dt: Float): Boolean { f += dt; if (f < 1.35f) return false
                        if (!h) { h = true; ring(px, pz, base, 1.4f, 1.7f); ring(px, pz, floatArrayOf(1f, 1f, 1f), .6f, 1f); embers(px, pz, base, 200); shake = .8f; t.hide = false; buzz(longArrayOf(0, 50, 40, 50)); hit() }
                        val r = ss(0f, 2.6f, f - 1.35f); t.run = r * t.o.path.at(t.o.km); t.rc = 0f; t.rr = t.run; if (r >= 1) { end(); return true }; return false }
                    override fun draw() { if (f >= 1.35f) return; val k = f / 1.35f; val e = k * k * (1.6f - .6f * k); Blend.premul(); line(mesh, 2, 15f, 1f, base, e * 3, 1.5f, 0f); line(mesh, 2, 5f, .9f, floatArrayOf(1f, 1f, 1f), e * 3, .9f, 0f); Blend.add() } }
            }
        }
    }

    fun step(dt: Float) {
        clock += if (still) 0f else dt; val goal = fallTo?.let { fallT += dt; if (fallT > 3.4f) { fallTo = null; null } else it } ?: this.goal; val k = if (still) 1f else ease(dt, goal.speed); val kl = if (still) 1f else ease(dt, 1.6f); val gx = mapX(goal.lon); val gz = mapZ(goal.lat)
        x = mix(x, gx, k); z = mix(z, gz, k); dist = mix(dist, goal.dist, k); pitch = mix(pitch, goal.pitch, k); cy = mix(cy, goal.cy, k); head += (((goal.head - head + 540) % 360 + 360) % 360 - 180) * k
        day = mix(day, dayTo, kl); dusk = mix(dusk, duskTo, kl); for (i in 0..2) sun[i] = mix(sun[i], sunTo[i], kl); alarm = mix(alarm, alarmTo, ease(dt, if (alarmTo < alarm) 5.5f else 3.2f)); openK = mix(openK, openTo, if (still) 1f else ease(dt, 14f)); zoom = mix(zoom, zoomTo, if (still) 1f else ease(dt, 12f)); shake *= exp(-dt * 4); orbit *= exp(-dt * .5f)
        val live = fxs.toList(); fxs.removeAll(live.filter { it.step(dt) }.toSet())
        tracks.removeAll { t -> val o = t.o; t.a = mix(t.a, if (t.gone) 0f else 1f, ease(dt, 4f)); if (t.gone && t.a < .02f) { t.mesh.free(); return@removeAll true }
            val g = o.path.at(o.km); t.s = if (t.run >= 0) t.run else if (abs(t.s - g) > .5f) g else mix(t.s, g, ease(dt, 2f)); t.c = mix(t.c, t.to, ease(dt, 4f)); t.brk = mix(t.brk, if (o.broken) 1f else 0f, ease(dt, 5f)); t.gh = mix(t.gh, if (o.ghost) 1f else 0f, ease(dt, 5f)); false }
        posts.removeAll { it.k = mix(it.k, if (it.gone) 0f else 1f, ease(dt, 5f)); it.gone && it.k < .02f }
        domeK = mix(domeK, if (domeOn) 1f else 0f, ease(dt, 4f)); domeR = mix(domeR, if (domeOn) ((dome?.km ?: 0.0) / 111).toFloat() else 0f, ease(dt, 3f))
        beams.removeAll { it.k = mix(it.k, if (it.gone) 0f else 1f, ease(dt, 5f)); if (it.gone && it.k < .02f) { it.mesh.free(); true } else false }
        moving = fxs.isNotEmpty() || fallTo != null || hypot(gx - x, gz - z) > .003f * dist || abs(goal.dist - dist) > .004f * dist || abs(goal.pitch - pitch) > .15f || abs(goal.cy - cy) > .002f || abs(alarm - alarmTo) > .01f || abs(openK - openTo) > .002f || abs(zoom - zoomTo) > .002f || abs(day - dayTo) > .004f || shake > .01f || abs(orbit) > .2f || posts.any { it.k < .98f } || tracks.any { it.a < .98f || abs(it.s - it.o.path.at(it.o.km)) > .002f }
        val ds = (dist + hypot(gx - x, gz - z) * .55f) * zoom * (1 - .15f * openK); seenDist = ds; aim(cam, x, z, ds, head, pitch, cy + .15f * openK, if (still) 0f else 1f)
        val low = 1 - ss(3.2f, 4.4f, ds); for (t in tracks) { val o = t.o; t.car = mix(t.car, if (o.star && !o.foot && !o.ghost && !o.dead && !o.broken && !o.noHead && !t.hide) low else 0f, if (still) 1f else ease(dt, 4f)) }
    }
    private fun light(p: Program) = p.f("T", clock).f("day", day).f("dusk", dusk).f3("sun", norm(sun)).f3("eye", cam.pos).f("alarm", alarm).f3("aCol", aCol)
    private fun line(g: Mesh, mode: Int, w: Float, al: Float, col: FloatArray, head: Float = 0f, len: Float = 1f, solid: Float = 0f, brk: Float = 0f, rc: Float = 0f, rr: Float = 99f, t: Float = clock, cut: Pair<Float, Float>? = null) {
        if (al < .01f) return
        pLine.use().m("vp", cam.vp).f2("R", W * dpr, H * dpr).f("w", w * dpr).f("al", al).f3("col", col).f("head", head).f("len", len).f("mode", mode.toFloat()).f("T", t).f("brk", brk).f("rc", rc).f("rr", rr).f("solid", solid).f("cutA", cut?.first ?: 1e6f).f("cutB", cut?.second ?: -1e6f); g.draw()
    }
    fun draw() {
        glDisable(GL_CULL_FACE); glDisable(GL_DEPTH_TEST); glDepthMask(false); Blend.off(); light(pSky.use().m("view", cam.view).m("proj", cam.proj)); sky.draw()
        glEnable(GL_DEPTH_TEST); glDepthMask(true); textures(); light(pGround.use().m("vp", cam.vp).i("tA", 0).i("tB", 1).f("dim", mix(.35f, 1f, ss(2.5f, 9f, seenDist))).f("near", 1 - ss(2.5f, 5f, seenDist)).f("thin", min(1f, (14 / seenDist).pow(2)))); land.draw(); glDisable(GL_DEPTH_TEST); glDepthMask(false)
        Blend.premul(); line(netLines, 0, 1.25f, mix(.26f, .55f, day) * (1 - alarm * .5f), floatArrayOf(mix(.52f, .99f, day), mix(.72f, .99f, day), mix(.98f, 1f, day)), solid = day * .7f)
        class V(val t: Track) { val o = t.o; val main = if (o.main) 1f else 0f; val a = t.a * (if (alarm > .1f && !o.star) 1 - alarm else 1f); val on = if (t.glow) 1f else if (t.hide || o.noHead) 0f else 1f; val rc = if (t.rc >= 0) t.rc else t.s; val cut = o.cut?.let { o.path.at(it.first) to o.path.at(it.second) } }
        val v = tracks.map { V(it) }
        // A dark edge keeps the line readable over the lights of a city.
        if (day < .98f) for (q in v) line(q.t.mesh, 0, 6f, q.a * q.main * .55f * (1 - day), floatArrayOf(.02f, .043f, .094f), q.t.s, solid = 1f, rc = q.rc, rr = q.t.rr)
        for (q in v) line(q.t.mesh, 1, 13f, q.a * q.main * mix(.75f, .28f, day) * (1 - q.t.gh * .7f), q.t.c, q.t.s, solid = day * .4f, brk = q.t.brk, rc = q.rc, rr = q.t.rr, cut = q.cut)
        for (q in v) line(q.t.mesh, 0, mix(2f, 3f, day), q.a * q.main * (1 - q.t.gh * .45f), q.t.c, q.t.s, solid = mix(.5f, 1f, day), brk = q.t.brk, rc = q.rc, rr = q.t.rr, cut = q.cut)
        val dm = dome; if (dm != null && domeK > .01f) { val dx = mapX(dm.lon); val dz = mapZ(dm.lat); pDome.use().m("vp", cam.vp).f3("at", floatArrayOf(dx, ground(dx, dz, .012f), dz)).f("r", max(domeR, .001f) * (1 + .015f * sin(clock * 2.4f))).f3("col", rgb(dm.color)).f3("eye", cam.pos).f("k", domeK * (1 + .4f * day)).f("T", clock).f("day", day); half.draw() }
        for (q in v) line(q.t.mesh, 3, 2.2f, q.a * q.main * (1 - q.t.brk) * (1 - q.t.gh), floatArrayOf(1f, 1f, 1f), q.t.s, rc = q.rc, rr = q.t.rr)
        for (q in v) line(q.t.mesh, 2, 7.5f * (.7f + .3f * q.t.size), q.a * q.on * (1 - q.t.gh) * (if (q.o.dead) 0f else 1f), q.t.c, q.t.s, if (q.o.star) .62f else .85f, day * .9f, rc = q.rc, rr = q.t.rr)
        for (b in beams) { val c = rgb(0xffd27a); line(b.mesh, 0, 1.2f, b.k * .5f, c, solid = day, t = clock * 6); line(b.mesh, 3, 3f, b.k, c, 0f, solid = day, t = clock * 6) }
        val yaw = Math.toDegrees(atan2((cam.pos[0] - x).toDouble(), (cam.pos[2] - z).toDouble())).toFloat(); val big = min(1.6f, dist / 7)
        for (p in posts) { val h = p.o.h * p.k * big; Matrix.setIdentityM(m, 0); /* As high as the lines and the names, or it would stand beside its station when the camera is close. */ Matrix.translateM(m, 0, p.x, ground(p.x, p.z, .012f) + h / 2, p.z); Matrix.rotateM(m, 0, yaw, 0f, 1f, 0f); Matrix.scaleM(m, 0, .075f * big, h / 2, 1f); Matrix.multiplyMM(mvp, 0, cam.vp, 0, m, 0); pPillar.use().m("mvp", mvp).f3("col", p.c).f("k", p.k).f("T", clock).f("day", day); quad.draw() }
        for (q in v) if (q.t.car > .02f) wagons(q.t, q.a)
        for (q in v) { if (q.a * q.on < .01f) continue; val p = q.o.path.pos(q.t.s); dot.update(floatArrayOf(p[0], ground(p[0], p[1], .016f), p[1])); pHead.use().m("vp", cam.vp).f("sz", (if (q.o.main || q.o.star) 92f else 62f) * q.t.size * dpr * (1 + .05f * sin(clock * 5 + q.o.path.len))).f3("col", q.t.c).f("al", q.a * q.on * (1 - .7f * q.t.car)).f("ghost", q.t.gh).f("day", day).f("T", clock).f("big", if (q.o.dead) .2f else 1f); dot.draw() }
        Blend.add(); for (f in fxs) f.draw(); Blend.off()
    }
    /** Near the ground the dot becomes a small train: an engine and seven coaches on the real curve of the line. A sign for the train, not a measured length. */
    private fun wagons(t: Track, a: Float) {
        val al = a * t.car; val night = 1 - day; val spots = (0..7).mapNotNull { i -> val d = t.s - i * .055f; if (d < .025f) null else { val p = t.o.path.pos(d + .025f); val q = t.o.path.pos(d - .025f); Triple(i, floatArrayOf((p[0] + q[0]) / 2, (p[1] + q[1]) / 2), Math.toDegrees(atan2((p[0] - q[0]).toDouble(), (p[1] - q[1]).toDouble())).toFloat()) } }; if (spots.isEmpty()) return
        fun flat(x: Float, z: Float, turn: Float, w: Float, l: Float, kind: Float, col: FloatArray, k: Float) { Matrix.setIdentityM(m, 0); Matrix.translateM(m, 0, x, ground(x, z, .0125f), z); Matrix.rotateM(m, 0, turn, 0f, 1f, 0f); Matrix.rotateM(m, 0, 90f, 1f, 0f, 0f); Matrix.scaleM(m, 0, w, l, 1f); Matrix.multiplyMM(mvp, 0, cam.vp, 0, m, 0); pFlat.use().m("mvp", mvp).f("kind", kind).f3("col", col).f("k", k); quad.draw() }
        if (day > .02f) for ((_, p, turn) in spots) flat(p[0] + .004f, p[1] + .003f, turn, .014f, .036f, 0f, floatArrayOf(.03f, .05f, .08f), .42f * al * day)
        if (night > .02f && spots[0].first == 0) { val (_, p, turn) = spots[0]; val r = Math.toRadians(turn.toDouble()); flat(p[0] + sin(r).toFloat() * .175f, p[1] + cos(r).toFloat() * .175f, turn, .075f, .15f, 1f, floatArrayOf(1f, .93f, .74f), .5f * al * night) }
        glDepthMask(true); glClear(GL_DEPTH_BUFFER_BIT); glEnable(GL_DEPTH_TEST); pBox.use().m("vp", cam.vp).f("day", day).f("dusk", dusk).f3("sun", norm(sun)).f("al", al)
        for ((i, p, turn) in spots) { Matrix.setIdentityM(m, 0); Matrix.translateM(m, 0, p[0], ground(p[0], p[1], .0195f), p[1]); Matrix.rotateM(m, 0, turn, 0f, 1f, 0f); pBox.m("M", m).f3("S", floatArrayOf(.0125f, .014f, .05f)).f("eng", if (i == 0) 1f else 0f); box.draw() }
        glDisable(GL_DEPTH_TEST); glDepthMask(false)
    }
    private fun cube(): Mesh { val v = ArrayList<Float>(); val ix = ArrayList<Int>(); for (ax in 0..2) for (sg in intArrayOf(-1, 1)) { val o = v.size / 6; for ((a, b) in listOf(-.5f to -.5f, .5f to -.5f, .5f to .5f, -.5f to .5f)) { val p = FloatArray(3); p[ax] = sg * .5f; p[(ax + 1) % 3] = a; p[(ax + 2) % 3] = b; p.forEach { v += it }; for (c in 0..2) v += if (c == ax) sg.toFloat() else 0f }; for (k in intArrayOf(0, 1, 2, 0, 2, 3)) ix += o + k }; return Mesh(v.toFloatArray(), intArrayOf(3, 3), ix.toIntArray()) }
    /** Flying through cloud between the map and a platform. */
    fun cloud(k: Float, zoom: Float) { glDisable(GL_DEPTH_TEST); glDepthMask(false); Blend.normal(); light(pCloud.use()).f("k", k).f("z", zoom).f("asp", W / H); quad.draw(); Blend.off() }
    fun screen(lat: Double, lon: Double): FloatArray? { val a = mapX(lon); val b = mapZ(lat); return cam.project(a, ground(a, b, .012f), b) }

    private fun norm(a: FloatArray): FloatArray { val l = sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]); return floatArrayOf(a[0] / l, a[1] / l, a[2] / l) }
    @android.annotation.SuppressLint("HalfFloat")
    private fun textures() {
        if (mapGen != Ctx.gen) {
            glGenTextures(2, maps, 0); val file = java.io.DataInputStream(ctx.assets.open("scene/map.bin")); val small = ShortArray(256) { Half.toHalf(it / 255f) }
            // One map after the other, and each handed over in strips, so that a phone with little memory can hold it too.
            file.use { for ((i, n) in intArrayOf(1024, 512).withIndex()) {
                val q = n * n; val b = ByteArray(q * 5).also { file.readFully(it) }; val strip = 64; val out = ByteBuffer.allocateDirect(n * strip * 8).order(ByteOrder.nativeOrder()); val s = out.asShortBuffer(); val row = ShortArray(n * 4); val h = 0; val l = q * 2; val t = l + q; val f = t + q
                glActiveTexture(GL_TEXTURE0 + i); glBindTexture(GL_TEXTURE_2D, maps[i]); glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA16F, n, n, 0, GL_RGBA, GL_HALF_FLOAT, null)
                for (j in 0 until n) { for (k in 0 until n) { val a = j * n + k; val v = (b[h + a * 2].toInt() and 255) or ((b[h + a * 2 + 1].toInt() and 255) shl 8); row[k * 4] = if (v == 0) 0 else Half.toHalf(v / 32768f); row[k * 4 + 1] = small[b[l + a].toInt() and 255]; row[k * 4 + 2] = small[b[t + a].toInt() and 255]; row[k * 4 + 3] = small[b[f + a].toInt() and 255] }; s.put(row); if ((j + 1) % strip == 0) { s.clear(); glTexSubImage2D(GL_TEXTURE_2D, 0, 0, j + 1 - strip, n, strip, GL_RGBA, GL_HALF_FLOAT, out) } }
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
            } }
            mapGen = Ctx.gen
        }
        for (i in 0..1) { glActiveTexture(GL_TEXTURE0 + i); glBindTexture(GL_TEXTURE_2D, maps[i]) }
    }
    private fun groundMesh(): Mesh {
        val n = 230; val p = FloatArray((n + 1) * (n + 1) * 3); val ix = IntArray(n * n * 6); var o = 0; var q = 0; fun w(u: Float) = 34 * (.11f * u + .89f * sign(u) * abs(u).pow(4))
        for (j in 0..n) for (k in 0..n) { val i = j * (n + 1) + k; val a = w(k / n.toFloat() * 2 - 1); val b = w(j / n.toFloat() * 2 - 1); p[o++] = a; p[o++] = ground(a, b); p[o++] = b; if (j < n && k < n) for (v in intArrayOf(i, i + n + 1, i + 1, i + 1, i + n + 1, i + n + 2)) ix[q++] = v }
        return Mesh(p, intArrayOf(3), ix)
    }
    private fun sphere(r: Float, a: Int, b: Int, top: Boolean): Mesh {
        val p = FloatArray((a + 1) * (b + 1) * 3); val ix = IntArray(a * b * 6); var o = 0; var q = 0; val vt = if (top) PI.toFloat() / 2 else PI.toFloat()
        for (j in 0..b) for (i in 0..a) { val u = i / a.toFloat() * 2 * PI.toFloat(); val v = j / b.toFloat() * vt; p[o++] = -r * cos(u) * sin(v); p[o++] = r * cos(v); p[o++] = r * sin(u) * sin(v); if (i < a && j < b) { val c = j * (a + 1) + i; for (w in intArrayOf(c, c + a + 1, c + 1, c + 1, c + a + 1, c + a + 2)) ix[q++] = w } }
        return Mesh(p, intArrayOf(3), ix)
    }
}
