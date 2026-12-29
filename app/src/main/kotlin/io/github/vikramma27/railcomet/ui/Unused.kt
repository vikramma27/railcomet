package io.github.vikramma27.railcomet.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import railcomet.core.t

/**
 * After some months without being opened, Android takes an app's permissions away and stops it. One switch prevents that. It stands at the
 * end of the app's own settings page. Android has an address for it (AUTO_REVOKE_PERMISSIONS), but Android 14 answers with the top of that same page and
 * does not scroll either when asked, so the owner is told where to look before the page opens.
 */
object Unused {
    private const val SETTINGS = "com.android.settings"
    /** Some makers move the switch to the page of the permissions. */
    val deep get() = Build.MANUFACTURER.lowercase() in setOf("samsung", "oppo", "realme", "oneplus", "xiaomi", "redmi", "poco", "vivo")
    /** What the phone's own settings call it, in the phone's language. Null when they do not say. */
    fun label(c: Context): String? = if (Build.VERSION.SDK_INT < 31) null else runCatching { c.packageManager.getResourcesForApplication(SETTINGS).let { r -> listOf("unused_apps_switch", "unused_apps_switch_v2").map { r.getIdentifier(it, "string", SETTINGS) }.firstOrNull { it != 0 }?.let(r::getString) } }.getOrNull()?.takeIf { it.isNotBlank() }
    fun hint(c: Context) = label(c)?.let { t("Scroll to the end and turn off \"$it\"", "கடைசி வரை நகர்த்தி, \"$it\" என்பதை அணைக்கவும்") } ?: t("Turn off the switch about unused apps, then go back", "பயன்படுத்தாத ஆப்கள் பற்றிய சுவிட்சை அணைத்து, திரும்பி வரவும்")
    /** Asks the settings to scroll to one line and to light it up. A phone that does not know the line shows the page as always. */
    fun lit(i: Intent, line: String): Intent = i.putExtra(":settings:fragment_args_key", line).putExtra(":settings:show_fragment_args", Bundle().apply { putString(":settings:fragment_args_key", line) })
    fun open(a: Activity) {
        val me = Uri.parse("package:${a.packageName}"); val page = lit(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, me), "hibernation_switch"); val i = if (Build.VERSION.SDK_INT >= 30) Intent(Intent.ACTION_AUTO_REVOKE_PERMISSIONS, me) else page
        Toast.makeText(a, hint(a), Toast.LENGTH_LONG).show(); runCatching { a.startActivity(i) }.onFailure { runCatching { a.startActivity(page) } }
    }
}
