package io.github.vikramma27.railcomet.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import io.github.vikramma27.railcomet.alerts.Notify
import io.github.vikramma27.railcomet.data.Repo
import railcomet.core.ist
import railcomet.core.t
import java.time.LocalDate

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
    /** Whether Android may still switch the app off. Android itself is asked, so this holds on every version, wherever its settings keep the switch. */
    fun risk(c: Context) = Build.VERSION.SDK_INT >= 30 && !c.packageManager.isAutoRevokeWhitelisted
    /** The same as something to fix: not where the owner has found no switch. A newer Android is a new chance. */
    fun fixable(c: Context) = risk(c) && Repo.memory.value.noSwitch != Build.VERSION.SDK_INT
    suspend fun opened() { Repo.ready.await(); val day = Repo.now().ist().toLocalDate().toString(); if (Repo.memory.value.opened != day) Repo.remember { it.copy(opened = day) } }
    /** Android acts after about three months without the app being opened, and opening it once starts that time again. So with or without a switch, its owner is asked in time: after [QUIET] days, and every two weeks from then on. */
    suspend fun remind(c: Context) {
        val now = Repo.now().ist(); if (now.hour !in 9..20 || !risk(c)) return; val day = now.toLocalDate(); val m = Repo.memory.value; val seen = m.opened?.let { LocalDate.parse(it) }; if (seen == null) { Repo.remember { it.copy(opened = day.toString()) }; return }
        if (seen.isAfter(day.minusDays(QUIET)) || m.nudged?.let { LocalDate.parse(it).isAfter(day.minusDays(14)) } == true) return; Repo.remember { it.copy(nudged = day.toString()) }
        Notify.care(c, t("You have not opened it for a while. Android stops apps that stay closed for some months, and then no alert could reach you. Opening it once is enough.", "சில காலமாக நீங்கள் இதைத் திறக்கவில்லை. சில மாதங்கள் திறக்காத ஆப்களை Android நிறுத்திவிடும்; அதன் பின் எந்த அறிவிப்பும் வராது. ஒருமுறை திறந்தாலே போதும்."), t("Please open Railcomet once", "Railcomet-ஐ ஒருமுறை திறக்கவும்"))
    }
    private const val QUIET = 45L
    fun open(a: Activity) {
        val me = Uri.parse("package:${a.packageName}"); val page = lit(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, me), "hibernation_switch"); val i = if (Build.VERSION.SDK_INT >= 30) Intent(Intent.ACTION_AUTO_REVOKE_PERMISSIONS, me) else page
        Toast.makeText(a, hint(a), Toast.LENGTH_LONG).show(); runCatching { a.startActivity(i) }.onFailure { runCatching { a.startActivity(page) } }
    }
}
