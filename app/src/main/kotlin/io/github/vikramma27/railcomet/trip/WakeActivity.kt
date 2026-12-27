package io.github.vikramma27.railcomet.trip

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import io.github.vikramma27.railcomet.R
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * The alarm on a phone that nobody has unlocked since it was switched on. The app itself cannot open then, because everything it has saved is still closed.
 * This page needs none of it, not even the chosen language, so it speaks both.
 */
class WakeActivity : Activity() {
    private val scope = MainScope()
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) } else { @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON) }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val d = resources.displayMetrics.density; fun dp(n: Int) = (n * d).toInt()
        fun say(s: String, size: Float, c: Int, bold: Boolean = false) = TextView(this).apply { text = s; textSize = size; setTextColor(c); gravity = Gravity.CENTER; if (bold) typeface = Typeface.DEFAULT_BOLD }
        val gold = Color.rgb(255, 190, 61); val ink = Color.rgb(28, 18, 2); val soft = Color.rgb(195, 208, 228)
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            addView(ImageView(context).apply { setImageResource(R.mipmap.ic_launcher); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(dp(84), dp(84)).apply { bottomMargin = dp(26) })
            addView(say("Wake up", 46f, Color.WHITE, true)); addView(say("Your station is near", 22f, Color.WHITE)); addView(say("எழுந்திருங்கள். உங்கள் நிலையம் அருகில்", 18f, soft), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
            addView(say("From the timetable, so it may be early. Unlock the phone to see your train.", 16f, soft), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(22) })
        }
        val stop = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; minimumHeight = dp(92); isClickable = true; isFocusable = true; contentDescription = "Stop the alarm"
            background = RippleDrawable(ColorStateList.valueOf(Color.argb(70, 0, 0, 0)), GradientDrawable().apply { setColor(gold); cornerRadius = dp(26).toFloat() }, null)
            addView(say("Stop the alarm", 24f, ink, true)); addView(say("அலாரத்தை நிறுத்து", 16f, ink)); setOnClickListener { RingService.stop(this@WakeActivity) }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.rgb(7, 13, 24)); fitsSystemWindows = true; val side = dp(24)
            addView(top, LinearLayout.LayoutParams(-1, 0, 1f).apply { setMargins(side, side, side, 0) }); addView(stop, LinearLayout.LayoutParams(-1, -2).apply { setMargins(side, side, side, dp(44)) })
        })
        scope.launch { RingService.ringing.collect { if (it == null) finish() } }
    }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
