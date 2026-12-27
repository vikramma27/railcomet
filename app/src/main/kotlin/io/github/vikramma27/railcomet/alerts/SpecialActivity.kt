package io.github.vikramma27.railcomet.alerts

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import io.github.vikramma27.railcomet.MainActivity
import io.github.vikramma27.railcomet.data.Repo
import io.github.vikramma27.railcomet.ui.Ui
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import railcomet.core.Alert
import railcomet.core.Lang
import railcomet.core.Special
import railcomet.core.t
import kotlin.math.max
import kotlin.math.min

/**
 * A new special train on the owner's own way, on a phone that lies there locked: a headlight comes along the track, a comet writes the way into the sky.
 * It says nothing about its owner. A tap opens the alert behind the phone's own lock. Left alone, it goes away and lets the phone sleep again.
 */
class SpecialActivity : Activity() {
    private val scope = MainScope(); private lateinit var scene: Scene; private var key = ""
    override fun onCreate(b: Bundle?) {
        super.onCreate(b); if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) } else { @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON) }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); WindowCompat.setDecorFitsSystemWindows(window, false); if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false; @Suppress("DEPRECATION") if (Build.VERSION.SDK_INT < 35) { window.statusBarColor = 0; window.navigationBarColor = 0 }
        val d = resources.displayMetrics.density; fun dp(n: Int): Int { return (n * d).toInt() }; scene = Scene(this, d)
        fun button(s: String, gold: Boolean, f: () -> Unit) = TextView(this).apply { text = s; textSize = 19f; maxLines = 2; setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER; minimumHeight = dp(60); setPadding(dp(10), dp(8), dp(10), dp(8)); setTextColor(if (gold) Color.rgb(28, 18, 2) else Color.WHITE); background = RippleDrawable(ColorStateList.valueOf(Color.argb(70, 255, 255, 255)), GradientDrawable().apply { cornerRadius = dp(22).toFloat(); if (gold) setColor(Color.rgb(255, 190, 61)) else { setColor(Color.argb(150, 10, 20, 44)); setStroke(dp(1), Color.argb(150, 255, 255, 255)) } }, null); isClickable = true; isFocusable = true; setOnClickListener { f() } }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; addView(button(t("Later", "பிறகு"), false) { finish() }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(12) }); addView(button(t("See it", "பார்"), true) { see() }, LinearLayout.LayoutParams(0, -2, 1.5f)) }
        val all = FrameLayout(this).apply { setBackgroundColor(Color.rgb(5, 11, 25)); addView(scene, FrameLayout.LayoutParams(-1, -1)); addView(row, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(dp(20), 0, dp(20), dp(26)) }) }
        ViewCompat.setOnApplyWindowInsetsListener(all) { _, i -> val s = i.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()); scene.roof = s.top; (row.layoutParams as FrameLayout.LayoutParams).bottomMargin = dp(26) + s.bottom; row.requestLayout(); i }
        setContentView(all); take(intent)
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); take(i) }
    private fun take(i: Intent) {
        key = i.getStringExtra("key").orEmpty(); scope.launch { Repo.ready.await(); val (w, _) = Specials.poster(key) ?: return@launch finish(); scene.tell(w, Repo.settings.value.calm || Ui.quietForTests || android.provider.Settings.Global.getFloat(contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f) }
        // Nobody is there. The notification stays, and says it again later.
        scope.launch { delay(STAY); finish() }
    }
    private fun see() {
        val go = Intent(this, MainActivity::class.java).setAction("open").putExtra("go", if (key == Specials.TRIAL) "checks" else "alert:$key").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP); if (key == Specials.TRIAL) Specials.trialOver(this)
        fun open() { startActivity(go); finish() }; val k = getSystemService(KeyguardManager::class.java); if (!k.isKeyguardLocked) return open()
        k.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() { override fun onDismissSucceeded() = open(); override fun onDismissError() = open() })
    }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
    companion object { /** How long it stays when nobody touches it. */ const val STAY = 45_000L }

    /** The picture. It moves for as long as it is there, and stands still for whoever wants less motion. */
    private class Scene(c: Context, private val d: Float) : View(c) {
        private val p = Poster(c, d); private val grow = resources.configuration.fontScale.coerceIn(1f, 1.3f); private var w: Words? = null; private var still = false; private var from = SystemClock.uptimeMillis(); var roof = 0; /** Where the words end. The train needs room below them. */ private var tall = 0f; private val words = android.graphics.RectF()
        fun tell(x: Words, still: Boolean) { w = x; this.still = still; from = SystemClock.uptimeMillis(); contentDescription = x.aloud(p.way(x.card)); announce(); invalidate() }
        private fun announce() { sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED) }
        override fun onDraw(k: Canvas) {
            val x = w; val s = if (still) 60f else (SystemClock.uptimeMillis() - from) / 1000f; val W = width.toFloat(); val H = height.toFloat(); val pad = 24 * d; val room = W - 2 * pad; val eye = max(H * .66f, min(H * .76f, tall + 98 * d))
            // It comes out of the dark, brakes and stands there; from then on only its light breathes.
            val gone = 1 - Poster.part(s, 0f, 6.5f); val near = 1 / (7.7f + 120 * gone * gone)
            p.sky(k, W, H, 11, .5f, eye / H, 150, words) { i -> if (still) 1f else .55f + .45f * Poster.wave(s * (.13f + i % 7 * .03f) + i * .37f) }; p.hills(k, W, eye + 2 * d, H * .075f, 5, 0xff0b1430.toInt(), eye + 4 * d)
            p.track(k, W, H, eye, near, 9 * (1 - gone * gone), if (still) 0f else Poster.wave(s * .22f).let { it * it * it }); if (x == null) { if (!still) postInvalidateOnAnimation(); return }
            val c = x.card; var y = roof + H * .075f; val a = Poster.ease(Poster.part(s, .1f, .7f)); fun shade(col: Int, v: Float) = Color.argb((Color.alpha(col) * v).toInt().coerceIn(0, 255), Color.red(col), Color.green(col), Color.blue(col))
            val lab = p.fit(if (Lang.tamil) x.label else x.label.uppercase(), room, 17f * grow, 11f, 800, shade(0xffffbe3d.toInt(), a), .1f); p.put(k, lab, pad, y); y += 14 * d
            if (c.from != null && c.to != null) {
                // The first name, the line the comet draws, the second name when it has arrived.
                val one = Poster.ease(Poster.part(s, .25f, .85f)); val fly = Poster.part(s, .55f, 1.9f).let { it * it * (3 - 2 * it) }; val two = Poster.ease(Poster.part(s, 1.75f, 2.3f)); val big = minOf(size(c.from!!, room), size(c.to!!, room)); val dy = big * .86f * d
                y += dy; p.ink(big, 850, shade(Color.WHITE, one), -.015f); p.put(k, c.from!!, pad - (1 - one) * 18 * d, y, shade(0x88ffbe3d.toInt(), one)); val ly = y + 32 * d; p.line(k, pad + 5 * d, W - pad - 5 * d, ly, fly, c.both); if (!still && fly in .001f.. .999f) p.comet(k, pad + 5 * d + (room - 10 * d) * fly, ly, 6.5f * d, 170 * d * (.4f + .6f * (1 - fly)))
                y = ly + 20 * d + dy; p.ink(big, 850, shade(Color.WHITE, two), -.015f); p.put(k, c.to!!, pad + (1 - two) * 18 * d, y, shade(0x88ffbe3d.toInt(), two)); if (!still) p.comet(k, W - pad - 5 * d, ly, 3.4f * d, 10 * d, light = Poster.part(s, 1.9f, 2.1f) * (.5f + .5f * Poster.wave(s * .4f)))
            } else for (l in p.wrap(c.head, room, 34f * grow, 4)) { y += 40 * d * grow; p.ink(34f * grow, 820, shade(Color.WHITE, a)); p.put(k, l, pad, y, shade(0x66ffbe3d, a)) }
            y += 14 * d; for ((i, l) in c.trains.withIndex()) { val v = Poster.ease(Poster.part(s, 2.1f + i * .16f, 2.6f + i * .16f)); y += 29 * d * grow; val u = p.fit(l, room, 22f * grow, 14f, 700, shade(0xfff2f6fd.toInt(), v)); p.put(k, u, pad, y + (1 - v) * 14 * d) }
            x.booking?.let { l -> val v = Poster.ease(Poster.part(s, 2.5f, 3f)); y += 22 * d; if (v > 0) { k.save(); k.scale(.9f + .1f * v, .9f + .1f * v, pad, y + 18 * d); p.plate(k, l, pad, y, room, 20f * grow, if (still) -1f else (s - 3.2f) % 4.5f / 1.1f); k.restore() }; y += 20f * grow * 1.75f * d }
            if (c.more > 0) { y += 26 * d; p.put(k, p.fit(t("and ${c.more} more", "மேலும் ${c.more}"), room, 17f, 13f, 650, 0xffffd27a.toInt()), pad, y) }
            y += 8 * d; for (l in p.wrap(x.source, room, 14.5f * grow, 2, 600, 0xffc6d3ea.toInt())) { y += 19 * d * grow; p.ink(14.5f * grow, 600, 0xffc6d3ea.toInt()); p.put(k, l, pad, y) }; if (tall != y) { tall = y; words.set(0f, roof + H * .04f, W * .82f, y); invalidate() }; if (!still) postInvalidateOnAnimation()
        }
        private fun size(s: String, room: Float): Float { p.fit(s, room, 54f * grow, 24f, 850, Color.WHITE, -.015f); var z = 54f * grow; while (z > 24f) { p.ink(z, 850, Color.WHITE, -.015f); if (p.wide(s) <= room) break; z -= 1f }; return z }
    }
}
