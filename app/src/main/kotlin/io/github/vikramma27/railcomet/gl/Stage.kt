package io.github.vikramma27.railcomet.gl

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.opengl.EGL14
import android.opengl.GLES30.*
import android.opengl.GLSurfaceView
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import kotlinx.coroutines.flow.MutableStateFlow
import railcomet.core.Network
import java.util.concurrent.ConcurrentLinkedQueue
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.max
import kotlin.math.min

/** The whole 3D stage behind the app, and the only door to it. Every call is safe from the main thread. */
@SuppressLint("ViewConstructor")
class Stage(ctx: Context, net: Network, font: Typeface, private val still: Boolean) : FrameLayout(ctx) {
    private val main = Handler(Looper.getMainLooper()); private val jobs = ConcurrentLinkedQueue<() -> Unit>(); private val map = MapScene(ctx.applicationContext, net).also { it.still = still }; private val station = StationScene(font).also { it.still = still }
    private class Wipe(var t: Float, val into: Boolean, var done: Boolean = false)
    /** Counts the moments when the map gives way to a platform or the other way round. */
    val swaps = MutableStateFlow(0)
    /** How far the train has come in to the platform, from 0 to 1. */
    val arrival = MutableStateFlow(1f)
    @Volatile private var hand = false; @Volatile private var covered = false; @Volatile private var quiet = 0f; private var above: Look? = null; private var openK = 0f; private var lowBy = 0f; private var scrub: Float? = null; private var poses = listOf<Look>()
    private var inStation = false; private var wipe: Wipe? = null; private var tags = listOf<Tag>(); private var tagTop = 0f; private var tagBottom = 1e9f; private var seatTag: String? = null; private var seatGone = false
    private val density = resources.displayMetrics.density; private var scale = 1f; private var frames = 0; @Volatile var failed: String? = null; private set
    @Volatile var ready = false; private set
    var onFail: () -> Unit = {}; var onBuzz: (LongArray) -> Unit = {}
    private val labels = Labels(ctx, font); private val surface = Surface(ctx)

    init { map.buzz = { p -> main.post { onBuzz(p) } }; addView(surface, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)); addView(labels, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)); importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }
    private fun run(f: () -> Unit) { jobs += f; surface.requestRender() }
    fun look(l: Look, now: Boolean = false) = run { map.look(l, now) }
    fun clock(min: Int, now: Boolean = false) = run { map.setClock(min, now) }
    fun trains(l: List<Comet>) = run { map.setTrains(l) }
    fun pillars(l: List<Pillar>) = run { map.pillars(l) }
    fun dome(d: Dome?) = run { map.dome(d) }
    fun beams(id: String, n: Int) = run { map.beams(id, n) }
    fun alarm(v: Float, c: Long? = null) = run { map.alarm(v, c) }
    fun spin(d: Float) = run { map.spin(d) }
    /** Finds the distance from which every one of these places can be seen between the head and the panel. */
    fun fit(l: Look, pts: List<DoubleArray>, topPx: Float, bottomPx: Float) = run { map.fit(l, pts, topPx / density, bottomPx / density) }
    /** The panel is lowered by [k] of its way, which opens the view. [cover] when it hides nearly all of it. */
    fun open(k: Float, byPx: Float, cover: Boolean) { covered = cover; run { openK = k; lowBy = byPx; map.openTo = k } }
    fun touch(on: Boolean) { hand = on; if (on) { quiet = 0f; run { station.hurry(); map.touched() } } }
    /** Two fingers bring the map nearer or further. 0 lets go of it. */
    fun zoom(by: Float) = run { map.zoomTo = if (by == 0f) 1f else cl(map.zoomTo / by, .5f, 1.6f) }
    /** A ring of light where something has just changed. */
    fun light(lat: Double, lon: Double, color: Long, big: Float = 1f) = run { map.light(lat, lon, color, big) }
    fun landed(id: String) = run { map.landed(id) }
    fun fall(l: Look) = run { map.fall(l) }
    fun hurry() = run { station.hurry() }
    /** Whether the ground world is what can be seen now. */
    @Volatile var ground = false; private set
    /** The camera goes where a finger on the five steps has it: 0 the state, 1 the route, 2 the train, 3 the platform, 4 the seat. */
    fun scrub(v: Float?) = run { scrub = v; if (v != null) wipe = null else map.settleHere() }
    fun prepare(looks: List<Look>, p: Platform) = run { station.set(p); poses = looks }
    fun tags(l: List<Tag>, topPx: Float, bottomPx: Float) = run { tags = l; tagTop = topPx; tagBottom = bottomPx; seatTag = null }
    fun seatTag(s: String?, gone: Boolean = false) = run { seatTag = s; seatGone = gone; tags = emptyList() }
    fun play(kind: String, id: String, hit: () -> Unit) = run { map.play(kind, id) { main.post(hit) } }
    /** Down to a platform, or up again with null. The camera first flies to [over], the place on the map above it, and on the way back starts from there. */
    fun platform(p: Platform?, cy: Float = .33f, over: Look? = null) = run {
        station.cy = cy; if (p != null) station.set(p)
        val into = p != null; val going = wipe?.into ?: inStation; if (into && over != null && (into != going || wipe?.done == false)) map.look(over); if (into) above = over
        if (into != going) { station.leaving = !into; if (still) { inStation = into; if (into) station.enter() } else { wipe = Wipe(wipe?.let { min(it.t, .5f) } ?: if (into && over != null && map.far(over)) -.35f else 0f, into) } }
    }
    /** Jumps to the finished picture. Used for reduced motion and for screenshots in tests. */
    fun settle(done: () -> Unit = {}) = run { repeat(90) { tick(.05f) }; seen = 3; onSeen = done }
    private var seen = 0; private var onSeen: () -> Unit = {}
    fun resume() { surface.onResume(); surface.live = true; surface.next() }
    fun pause() { surface.live = false; surface.onPause() }

    private fun tick(dt: Float) {
        val v = scrub; if (v != null && poses.size > 2) { drag(v, dt); return }
        map.step(dt); ground = inStation; wipe?.let { w -> w.t += dt; if (w.t > .62f && !w.done) { w.done = true; inStation = w.into; if (inStation) station.enter() else above?.let { map.from(it) }; swaps.value++ }; if (w.t > 1.5f) wipe = null }; if (inStation) station.step(dt, map.W, map.H)
        if (inStation && arrival.value != station.arr) arrival.value = station.arr
    }
    private var dragWipe = 0f
    private fun drag(v: Float, dt: Float) {
        val i = v.toInt().coerceIn(0, poses.lastIndex - 1); val f = cl(v - i); dragWipe = if (v in 2f..3f) (v - 2) * 1.5f else 0f
        map.pose(if (v >= poses.lastIndex) poses.last() else blend(poses[i], poses[i + 1], if (i == 2) ss(0f, .41f, f) else f)); map.step(dt); inStation = v > 2.413f; ground = inStation; if (inStation) station.pose(1 - ss(.41f, 1f, v - 2), cl(v - 3), dt, map.W, map.H)
    }
    /** Between two views, distance is felt as doubling and halving, and the camera turns the short way. */
    private fun blend(a: Look, b: Look, k: Float) = Look(a.lat + (b.lat - a.lat) * k, a.lon + (b.lon - a.lon) * k, a.dist * Math.pow((b.dist / a.dist).toDouble(), k.toDouble()).toFloat(), mix(a.pitch, b.pitch, k), a.head + (((b.head - a.head + 540) % 360 + 360) % 360 - 180) * k, mix(a.cy, b.cy, k))
    private fun idle(dt: Float) { quiet = if (hand || wipe != null || scrub != null || map.moving || inStation && station.moving) 0f else quiet + dt
    }

    @SuppressLint("ViewConstructor")
    private inner class Surface(c: Context) : GLSurfaceView(c), GLSurfaceView.Renderer {
        var live = false; private var last = 0L; private var pw = 1; private var ph = 1; private var slow = 0; private var saver = false
        init {
            setEGLContextClientVersion(3); setEGLConfigChooser { egl, d -> pick(egl, d) }; preserveEGLContextOnPause = true; setRenderer(this); renderMode = RENDERMODE_WHEN_DIRTY
        }
        private fun pick(egl: EGL10, d: javax.microedition.khronos.egl.EGLDisplay): EGLConfig {
            for (s in intArrayOf(4, 0)) { val a = intArrayOf(EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8, EGL10.EGL_DEPTH_SIZE, 24, EGL10.EGL_RENDERABLE_TYPE, 0x40, EGL10.EGL_SAMPLE_BUFFERS, if (s > 0) 1 else 0, EGL10.EGL_SAMPLES, s, EGL10.EGL_NONE); val o = arrayOfNulls<EGLConfig>(1); val n = IntArray(1); if (egl.eglChooseConfig(d, a, o, 1, n) && n[0] > 0) return o[0]!! }
            val o = arrayOfNulls<EGLConfig>(1); val n = IntArray(1); egl.eglChooseConfig(d, intArrayOf(EGL10.EGL_DEPTH_SIZE, 16, EGL10.EGL_RENDERABLE_TYPE, 0x40, EGL10.EGL_NONE), o, 1, n); return o[0] ?: error("no graphics mode")
        }
        fun next() { if (!live) return; removeCallbacks(beat); postOnAnimation(beat) }
        private val beat = object : Runnable { override fun run() { if (!live) return; val now = System.nanoTime(); val gap = if (covered) 100_000_000L else if (still || saver || quiet > 1.5f) 33_000_000L else 6_000_000L; if (now - last >= gap) requestRender(); postOnAnimation(this) } }
        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { super.onSizeChanged(w, h, ow, oh); resize(w, h) }
        private fun resize(w: Int, h: Int) { if (w == 0 || h == 0) return; val s = min(1f, 2.6f * scale / density); holder.setFixedSize(max(2, (w * s).toInt()), max(2, (h * s).toInt())) }
        override fun onSurfaceCreated(gl: GL10?, c: EGLConfig?) {
            Ctx.gen++; val name = glGetString(GL_RENDERER) ?: ""; Log.i("Railcomet", "graphics: $name"); if (Regex("(?i)swiftshader|llvmpipe|software").containsMatchIn(name)) { scale = .45f; post { resize(width, height) } }
        }
        override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) { pw = w; ph = h; map.W = this@Stage.width / density; map.H = this@Stage.height / density; map.dpr = w / max(1f, map.W); glViewport(0, 0, w, h) }
        override fun onDrawFrame(gl: GL10?) {
            if (failed != null) { glClearColor(.03f, .05f, .09f, 1f); glClear(GL_COLOR_BUFFER_BIT); return }
            try {
                val now = System.nanoTime(); val real = if (last == 0L) .016f else (now - last) / 1e9f; last = now
                while (true) (jobs.poll() ?: break)()
                // A slow frame is split, so animations keep their real length on any phone.
                var dt = min(real, .4f); while (dt > 0) { tick(min(dt, .05f)); dt -= .05f }; idle(min(real, .4f))
                saver = context.getSystemService(android.os.PowerManager::class.java)?.isPowerSaveMode == true
                glClearColor(0f, 0f, 0f, 1f); glDepthMask(true); glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT); if (inStation) station.draw(pw, ph, map.day, map.dusk) else map.draw()
                if (scrub != null) { if (dragWipe > 0) map.cloud(if (dragWipe < .62f) ss(0f, .6f, dragWipe) else 1 - ss(.7f, 1.5f, dragWipe), dragWipe) } else wipe?.let { val k = if (it.t < .62f) ss(0f, .6f, it.t) else 1 - ss(.7f, 1.5f, it.t); map.cloud(k, (if (it.into) 1 else -1) * it.t) }
                place(); frames++; if (frames == 2) ready = true; if (seen > 0 && --seen == 0) onSeen()
                // A phone that cannot keep up gets a slightly softer picture instead of a jerky one.
                if (real > .034f && real < .5f && scale > .5f && frames > 30 && quiet < 1f && !covered) { if (++slow > 40) { scale *= .85f; slow = 0; post { resize(width, height) } } } else if (slow > 0) slow--
            } catch (e: Exception) { Log.e("Railcomet", "3D stopped", e); failed = e.message ?: e.toString(); main.post { onFail() } }
        }
        private fun place() {
            val out = ArrayList<Spot>(); val w = map.W * density; val h = map.H * density
            if (wipe == null && scrub == null) { if (inStation) seatTag?.let { s -> val q = station.seatPoint(); station.cam.project(q[0], q[1], q[2])?.let { out += Spot(s, (it[0] * .5f + .5f) * w, (.5f - it[1] * .5f) * h, true, true, seatGone) } } else for (t in tags) map.screen(t.lat, t.lon)?.let { if (it[2] < 16) out += Spot(t.text, (it[0] * .5f + .5f) * w, (.5f - it[1] * .5f) * h, t.hot, false) } }
            labels.show(out, tagTop, tagBottom + openK * lowBy)
        }
    }
    private class Spot(val text: String, val x: Float, val y: Float, val hot: Boolean, val chip: Boolean, val gone: Boolean = false)
    private class Labels(c: Context, font: Typeface) : View(c) {
        @Volatile private var spots = listOf<Spot>(); @Volatile private var hi = 0f; @Volatile private var lo = 0f; private val d = resources.displayMetrics.density; private val sp = d * min(resources.configuration.fontScale, 1.5f)
        private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(font, Typeface.BOLD) }; private val back = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xffffbe3d.toInt() }
        fun show(s: List<Spot>, t: Float, b: Float) { if (s.isEmpty() && spots.isEmpty()) return; spots = s; hi = t; lo = b; postInvalidateOnAnimation() }
        override fun onDraw(c: Canvas) {
            val used = ArrayList<RectF>()
            for (s in spots) {
                ink.textSize = (if (s.hot || s.chip) 16 else 14) * sp; val w = ink.measureText(s.text); val left = s.x + w + 14 * d > width; val x = if (left) s.x - w - 9 * d else s.x + 9 * d; val r = RectF(x, s.y - 11 * d, x + w, s.y + 11 * d)
                if (!s.chip && (s.x < 6 * d || s.x > width - 6 * d || s.y < hi || s.y > lo || x < 4 * d || used.any { it.left < r.right + 6 * d && r.left < it.right + 6 * d && kotlin.math.abs(it.centerY() - r.centerY()) < ink.fontSpacing * .86f + 6 * d })) continue
                used += r; if (s.chip) { ink.clearShadowLayer(); c.drawRoundRect(r.left - 10 * d, r.top - 5 * d, r.right + 10 * d, r.bottom + 5 * d, 7 * d, 7 * d, back.apply { color = if (s.gone) 0xffc3cad4.toInt() else 0xffffbe3d.toInt() }); ink.color = 0xff1c1202.toInt() } else { ink.setShadowLayer(5 * d, 0f, d, 0xff04101f.toInt()); ink.color = if (s.hot) 0xffffe3a6.toInt() else -1 }
                ink.isStrikeThruText = s.gone; c.drawText(s.text, x, s.y + 5 * d, ink)
            }
        }
    }
    @SuppressLint("ClickableViewAccessibility")
    override fun onInterceptTouchEvent(e: MotionEvent) = false
}
