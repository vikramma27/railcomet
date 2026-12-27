package io.github.vikramma27.railcomet.addon

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** One page: what the add-on reads, whether it is allowed to, and when it last passed something on. */
class AddonActivity : Activity() {
    private lateinit var box: LinearLayout
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    override fun onCreate(b: Bundle?) {
        super.onCreate(b); box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val s = ScrollView(this).apply { background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xff0a1730.toInt(), 0xff14305a.toInt(), 0xff5a3f4c.toInt())); isFillViewport = true; clipToPadding = false; addView(box) }
        // Up to Android 14 the system keeps its bars clear itself and never calls the listener below.
        s.setPadding(dp(20), dp(20), dp(20), dp(20))
        s.setOnApplyWindowInsetsListener { v, i -> val (t, m) = if (Build.VERSION.SDK_INT >= 30) i.getInsets(WindowInsets.Type.systemBars()).let { it.top to it.bottom } else @Suppress("DEPRECATION") (i.systemWindowInsetTop to i.systemWindowInsetBottom); v.setPadding(dp(20), t + dp(20), dp(20), m + dp(20)); i }; setContentView(s)
    }
    override fun onResume() { super.onResume(); draw() }
    override fun onRequestPermissionsResult(r: Int, p: Array<out String>, g: IntArray) { super.onRequestPermissionsResult(r, p, g); if (g.firstOrNull() == PackageManager.PERMISSION_DENIED && !shouldShowRequestPermissionRationale(Manifest.permission.RECEIVE_SMS)) details() }
    private fun draw() {
        box.removeAllViews(); text(getString(R.string.app_name), 30f, true); text(getString(R.string.intro), 17f); val main = runCatching { packageManager.getPackageInfo(Pass.MAIN, 0) }.isSuccess
        if (!main) card(getString(R.string.no_main), getString(R.string.no_main_say), false, null) {} else if (checkSelfPermission("${Pass.MAIN}.permission.ADDON") != PackageManager.PERMISSION_GRANTED) card(getString(R.string.no_match), getString(R.string.no_match_say), false, null) {}
        val sms = checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED; val post = Settings.Secure.getString(contentResolver, "enabled_notification_listeners").orEmpty().contains(packageName); if (post) PostListener.back(this)
        card(getString(R.string.sms), getString(R.string.sms_say) + last("sms"), sms, getString(if (sms) R.string.change else R.string.allow)) { if (sms) details() else requestPermissions(arrayOf(Manifest.permission.RECEIVE_SMS), 1) }
        card(getString(R.string.posts), getString(R.string.posts_say) + last("x"), post, getString(if (post) R.string.change else R.string.allow)) { val one = if (Build.VERSION.SDK_INT >= 30) Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(this, PostListener::class.java).flattenToString()) else null; runCatching { startActivity(one ?: Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }.onFailure { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } }
        if (!sms || !post) card(getString(R.string.greyed), getString(R.string.greyed_say), null, getString(R.string.open_info)) { details() }; text(getString(R.string.privacy), 15f)
    }
    private fun details() = startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    private fun last(k: String): String { val at = getSharedPreferences("last", MODE_PRIVATE).getLong(k, 0); return if (at == 0L) "" else "\n" + getString(R.string.last, DateUtils.getRelativeTimeSpanString(at)) }
    private fun text(s: String, size: Float, bold: Boolean = false, into: LinearLayout = box, c: Int = Color.WHITE) = TextView(this).apply { text = s; textSize = size; setTextColor(c); if (bold) typeface = Typeface.DEFAULT_BOLD; setPadding(0, 0, 0, dp(8)); if (bold && Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true }.also(into::addView)
    private fun card(title: String, say: String, on: Boolean?, btn: String?, tap: () -> Unit) { val v = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = GradientDrawable().apply { cornerRadius = dp(20).toFloat(); setColor(0xff1d3454.toInt()) }; setPadding(dp(16), dp(14), dp(16), dp(14)) }
        box.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8); bottomMargin = dp(8) }); text(title, 19f, true, v); if (on != null) text((if (on) "\u2713 " else "\u2715 ") + getString(if (on) R.string.on else R.string.off), 16f, false, v, if (on) 0xff7be0a6.toInt() else 0xffffc46b.toInt()); text(say, 16f, false, v, 0xffd6e2f2.toInt())
        if (btn != null) v.addView(Button(this).apply { text = btn; isAllCaps = false; textSize = 17f; setTextColor(0xff251203.toInt()); background = GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(0xffffbe3d.toInt()) }; gravity = Gravity.CENTER; stateListAnimator = null; setOnClickListener { tap() } }, LinearLayout.LayoutParams(-1, dp(52))) }
}
