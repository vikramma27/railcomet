package io.github.vikramma27.railcomet.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import io.github.vikramma27.railcomet.MainActivity
import io.github.vikramma27.railcomet.alerts.Notify
import io.github.vikramma27.railcomet.alerts.Specials
import io.github.vikramma27.railcomet.data.Repo
import io.github.vikramma27.railcomet.trip.Auto
import io.github.vikramma27.railcomet.trip.Importer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import railcomet.core.*
import java.time.Instant
import java.time.LocalDate

/** Every screen: where its panel starts, which tab it belongs to, and how deep the camera has dived. */
enum class P(val top: Float, val tab: Int, val level: Int, val world: Boolean = false, val main: Boolean = false) {
    HOME(.52f, 0, 0, main = true), ROUTE(.45f, 0, 1, main = true), TRAIN(.47f, 0, 2, main = true), PLATFORM(.52f, 0, 3, true, true), TICKETS(.5f, 1, 4, true, true), TICKET(.5f, 1, 4, true, true), ALARM(.5f, 0, 2, main = true), PLAN(.5f, 0, 2, main = true), LOCAL(.5f, 0, 1, main = true), ALERTS(.44f, 2, 0, main = true), ALERT(.44f, 2, 0, main = true), SEARCH(.4f, 0, 0), MORE(.3f, 3, 0, main = true),
    SEATS(.36f, 0, 2), NEARBY(.42f, 0, 1), SPEED(.5f, 0, 2), WATCHES(.3f, 2, 0), WATCH(.24f, 2, 0), LINK(.24f, 3, 0), CHECKS(.24f, 3, 0), HELP(.24f, 3, 0), PAPERS(.24f, 1, 4), BACKUP(.24f, 3, 0), SETTINGS(.24f, 3, 0), SOURCES(.24f, 3, 0), ABOUT(.24f, 3, 0), EDIT(.2f, 1, 4), IRCTC(.24f, 1, 4), HISTORY(.24f, 2, 0), AUTO(.24f, 3, 0), RUN(.45f, 0, 1), WAY(.42f, 0, 1), FARES(.3f, 0, 1), GENERAL(.3f, 0, 1), RULES(.24f, 0, 1), PAST(.24f, 1, 4), FREE(.24f, 3, 0), UPDATE(.24f, 3, 0);
    /** Where the five steps from the state down to a seat mean something. */
    val steps get() = main && this != MORE && this != ALERTS && this != ALERT && this != PLAN
    /** Here the list itself flies the camera along the line, so scrolling must not cover the map. */
    val ride get() = this == TRAIN
}
/** The three places where the panel rests: a strip at the foot, its usual height, and all the way up. */
enum class Spot { LOW, MID, HIGH }
data class Page(val p: P, val a: String? = null, val b: String? = null, val c: String? = null)

/** Where the owner is in the app. Kept outside the activity so a rotation or a theme change loses nothing. */
object Nav {
    /** Which way the last step went, so that pages can slide the right way. */
    var backward = false; private set
    val stack = mutableStateListOf(Page(P.HOME)); val page get() = stack.last()
    /** What the five levels of the dive talk about. */
    var train by mutableStateOf<String?>(null); var station by mutableStateOf<String?>(null); var route by mutableStateOf("MS" to "MDU"); var coach by mutableStateOf<Int?>(null)
    fun go(p: Page) {
        if (p == page) return; backward = false; when (p.p) { P.TRAIN -> train = p.a; P.ROUTE -> if (p.a != null && p.b != null) route = p.a to p.b; P.PLATFORM -> { if (p.a != station || p.b != train) coach = null; station = p.a; if (p.b != null) train = p.b }; else -> {} }
        if (p.p.main && p.p.tab != page.p.tab && p.a == null) stack.removeRange(1, stack.size); if (p.p == P.HOME) { stack.removeRange(1, stack.size); return }
        val same = stack.indexOfLast { it == p }; if (same > 0) stack.removeRange(same + 1, stack.size) else if (page.p == p.p) stack[stack.lastIndex] = p else stack += p
    }
    fun back(): Boolean { if (stack.size < 2) return false; backward = true; stack.removeAt(stack.lastIndex); page.let { if (it.p == P.TRAIN) train = it.a; if (it.p == P.PLATFORM) station = it.a }; return true }
}
fun go(p: P, a: String? = null, b: String? = null, c: String? = null) = Nav.go(Page(p, a, b, c))

/** One full-screen moment, when something really changes. */
data class Moment(val kind: String, val train: String?, val word: String, val head: String, val line: String, val source: String, val color: Long, val go: Page?)

data class Hop(val text: String, val from: androidx.compose.ui.geometry.Offset)
class Ui(val act: MainActivity) {
    var now by mutableStateOf<Instant>(Repo.now()); var moment by mutableStateOf<Moment?>(null); var open by mutableStateOf(false); var spot by mutableStateOf(Spot.MID); var big: Boolean get() = spot == Spot.HIGH; set(v) { spot = if (v) Spot.HIGH else Spot.MID }; var draft: Ticket? = null; var watchDraft: Watch? = null; var say by mutableStateOf<String?>(null)
    private var left = 0L
    val still: Boolean get() = Repo.settings.value.calm || android.provider.Settings.Global.getFloat(act.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f || quietForTests
    var drawn by mutableIntStateOf(0); private set
    /** The start page with every permission, opened again from More. What is being asked for right now, and whether everything was asked once. */
    var permits by mutableStateOf(false); var asking by mutableStateOf<Need?>(null); var walked by mutableStateOf(false)
    /** Asks for the scene to be drawn again after a small change on the same screen. */
    fun redraw() { drawn++ }
    fun toast(s: String) { say = s; if (quietForTests) { said += s; android.util.Log.i("RailcometTest", "said: $s") } }
    /** The tickets were unlocked a moment ago, so the next one shown comes out of its slot. */
    var fresh = false
    private val hand by lazy { Feel(act.window.decorView) }
    /** Something was kept, opened or connected. */
    fun done(s: String) { hand.yes(); toast(s) }
    /** Something did not work. */
    fun fail(s: String) { hand.no(); toast(s) }
    /** News that came while the app was open, shown inside it instead of over it. */
    var card by mutableStateOf<Alert?>(null)
    /** Counts the answers that brought something new, so that what they changed can light up for a moment. */
    var landed by mutableIntStateOf(0)
    /** The name of a train on its way from the card that was tapped to the top of its page. */
    var hop by mutableStateOf<Hop?>(null)
    /** Where a finger holds the camera between the five steps, or null when none does. */
    var scrub by mutableStateOf<Float?>(null)
    private val look get() = if (clockDay()) android.R.style.Theme_DeviceDefault_Light_Dialog_Alert else android.R.style.Theme_DeviceDefault_Dialog_Alert
    private fun clockDay() = Repo.settings.value.theme.let { it == "day" || (it == "auto" && now.ist().let { z -> z.hour * 60 + z.minute } in 370..1019) }
    fun pickDate(d: LocalDate, then: (LocalDate) -> Unit) = DatePickerDialog(act, look, { _, y, m, k -> then(LocalDate.of(y, m + 1, k)) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
    fun pickTime(m: Int, then: (Int) -> Unit) = TimePickerDialog(act, look, { _, h, k -> then(h * 60 + k) }, m / 60, m % 60, true).show()
    /** The one switch that keeps Android from putting the app to rest, by the very name it has on this phone. */
    fun unused() { val n = Unused.label(act); val steps = listOfNotNull(if (n != null) t("Android opens Railcomet's settings page at the top. Scroll down to the end. There is the switch \"$n\".", "Android இந்த ஆப்பின் அமைப்புப் பக்கத்தை மேலிருந்து திறக்கும். கடைசி வரை கீழே நகர்த்தவும். அங்கே \"$n\" என்ற சுவிட்ச் இருக்கும்.") else t("Android opens Railcomet's settings page at the top. Scroll down to the end. There is a switch about unused apps, such as \"Manage app if unused\" or \"Pause app activity if unused\".", "Android இந்த ஆப்பின் அமைப்புப் பக்கத்தை மேலிருந்து திறக்கும். கடைசி வரை கீழே நகர்த்தவும். அங்கே பயன்படுத்தாத ஆப்கள் பற்றிய சுவிட்ச் இருக்கும்; எ.கா. \"Manage app if unused\" அல்லது \"Pause app activity if unused\"."),
            if (Unused.deep) t("If it is not there, tap \"Permissions\" on that page. On some phones the switch is below that list.", "அங்கே இல்லையெனில், அந்தப் பக்கத்தில் \"Permissions\" என்பதைத் தொடவும். சில போன்களில் சுவிட்ச் அந்தப் பட்டியலுக்குக் கீழே இருக்கும்.") else null, t("Turn it off.", "அதை அணைக்கவும்."), t("Come back. The notice here is then gone.", "திரும்பி வரவும். இங்குள்ள அறிவிப்பு மறைந்துவிடும்."))
        android.app.AlertDialog.Builder(act, look).setTitle(t("One switch to turn off", "ஒரு சுவிட்சை அணைக்க வேண்டும்")).setMessage(steps.mapIndexed { i, s -> "${i + 1}. $s" }.joinToString("\n\n")).setPositiveButton(t("Take me there", "அங்கே செல்")) { _, _ -> Unused.open(act) }.setNegativeButton(t("Later", "பிறகு"), null)
            // A later Android may keep the switch elsewhere or have none. Nobody is left with a notice that cannot be cleared.
            .setNeutralButton(t("No such switch", "சுவிட்ச் இல்லை")) { _, _ -> run { Repo.remember { it.copy(noSwitch = android.os.Build.VERSION.SDK_INT) }; redraw(); toast(t("All right. If you do not open Railcomet for 45 days, it asks you to. That keeps it running.", "சரி. 45 நாட்கள் திறக்காவிட்டால் Railcomet நினைவூட்டும். அதுவே போதும்.")) } }.show() }
    fun map(lat: Double, lon: Double, name: String) = runCatching { act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lon?q=$lat,$lon(" + Uri.encode(name) + ")"))) }.onFailure { toast(t("No maps app found on this phone.", "வரைபட ஆப் இல்லை.")) }
    fun web(url: String) = runCatching { act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).putExtras(Bundle().apply { putBinder("android.support.customtabs.extra.SESSION", null) })) }.onFailure { toast(t("No browser found on this phone.", "இந்த மொபைலில் உலாவி இல்லை.")) }
    /** The owner's own browser, on whatever page it was. Railcomet opens no page of IRCTC itself: IRCTC wants nobody to link to its site without being asked, and nothing of this app has any business there. */
    fun browser() = runCatching { act.startActivity(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER)) }.onFailure { toast(t("No browser found on this phone.", "இந்த மொபைலில் உலாவி இல்லை.")) }
    /** Whether the phone must refuse pictures of what it shows now. */
    fun hidden() = open && !Repo.settings.value.shots && Nav.page.p in setOf(P.TICKETS, P.TICKET, P.PAPERS, P.EDIT, P.PAST)
    /** The railway's own app for tickets without a reservation. It took the place of UTS on 1 March 2026. */
    fun railOne() { if (Auto.has(act, RAILONE)) start(RAILONE) else web("https://play.google.com/store/apps/details?id=$RAILONE") }
    /** The railway's own booking apps on this phone. */
    fun railApps(): List<Pair<String, String>> = listOf("cris.org.in.prs.ima" to t("the IRCTC app", "IRCTC ஆப்"), RAILONE to "RailOne").filter { Auto.has(act, it.first) }
    fun start(pkg: String) { val i = act.packageManager.getLaunchIntentForPackage(pkg); if (i == null || runCatching { act.startActivity(i) }.isFailure) toast(t("That app could not be opened.", "அந்த ஆப்பைத் திறக்க முடியவில்லை.")) }
    /** Looks at what was copied last, and only when somebody taps for it. */
    fun paste() = run { val d = act.getSystemService(android.content.ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0); val s = d?.text?.toString() ?: d?.htmlText?.let { android.text.Html.fromHtml(it, android.text.Html.FROM_HTML_MODE_LEGACY).toString() }; val u = d?.uri
        if (s.isNullOrBlank() && u == null) toast(t("Nothing is copied yet. Copy the message or the page first, then tap here.", "இன்னும் எதுவும் நகலெடுக்கப்படவில்லை. முதலில் செய்தியை நகலெடுத்து, பின் இங்கே தட்டவும்."))
        else { val r = if (s.isNullOrBlank()) Importer.file(act, u!!) else Importer.text(s, "paste"); if (r is Importer.Result.Fill && r.draft.pnr == null && r.draft.pdf == null) fail(t("There is no PNR in what you copied. Nothing of it was kept. Copy the whole ticket or message and try again.", "நகலெடுத்ததில் PNR இல்லை; எதுவும் சேமிக்கப்படவில்லை. முழு டிக்கெட் அல்லது செய்தியை நகலெடுத்து மீண்டும் முயலவும்.")) else act.imported(r) } }
    fun openPdf() = act.pick(arrayOf("application/pdf", "image/*", "text/plain")) { u -> run { toast(t("Reading the ticket", "டிக்கெட்டைப் படிக்கிறது")); act.imported(Importer.file(act, u)) } }
    /** Goes through all the railway's messages because somebody asked for it, and says what came of it. */
    fun searchMessages() = act.need(Auto.ASK) { if (!Auto.reads(act)) { go(P.AUTO); toast(t("Railcomet may not read messages yet. This page says how to allow it.", "செய்திகளைப் படிக்க இன்னும் அனுமதி இல்லை. அனுமதிப்பது எப்படி என்று இந்தப் பக்கம் சொல்லும்.")) } else run { val h = Auto.inbox(act, true)
        if (h == null) fail(t("The messages could not be read. Share or paste the booking message instead.", "செய்திகளைப் படிக்க முடியவில்லை. முன்பதிவுச் செய்தியைப் பகிரவும் அல்லது ஒட்டவும்."))
        else if (h.added > 0) done(if (h.added == 1) t("1 ticket added from your messages", "உங்கள் செய்திகளிலிருந்து 1 டிக்கெட் சேர்க்கப்பட்டது") else t("${h.added} tickets added from your messages", "உங்கள் செய்திகளிலிருந்து ${h.added} டிக்கெட்டுகள் சேர்க்கப்பட்டன"))
        else if (h.seen == 0) toast(t("There are no booking messages from the railway on this phone. Tickets booked in another app may have come by email or WhatsApp; share those.", "இந்த மொபைலில் ரயில்வே முன்பதிவுச் செய்திகள் இல்லை. மின்னஞ்சல் அல்லது WhatsApp-இல் வந்திருந்தால் அதைப் பகிரவும்."))
        else toast(t("Nothing new. Every coming journey in the railway's messages is here already.", "புதிதாக எதுவும் இல்லை. ரயில்வே செய்திகளில் உள்ள வரவிருக்கும் பயணங்கள் அனைத்தும் ஏற்கனவே உள்ளன.")) } }
    /** Hands the time to the phone's own clock app, where it can be seen and changed. */
    fun clock(at: java.time.Instant, name: String) = runCatching { val h = at.atZone(java.time.ZoneId.systemDefault()); act.startActivity(Intent(android.provider.AlarmClock.ACTION_SET_ALARM).putExtra(android.provider.AlarmClock.EXTRA_HOUR, h.hour).putExtra(android.provider.AlarmClock.EXTRA_MINUTES, h.minute).putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, name)) }.onFailure { toast(t("No clock app took it. Please set the alarm by hand.", "கடிகார ஆப் ஏற்கவில்லை. அலாரத்தை நீங்களே வைக்கவும்.")) }
    /** Opens the phone's calendar with the journey filled in. Nothing is saved until the owner says so there. */
    fun calendar(title: String, place: String, from: java.time.Instant, to: java.time.Instant?, text: String) = runCatching { act.startActivity(Intent(Intent.ACTION_INSERT, android.provider.CalendarContract.Events.CONTENT_URI).putExtra(android.provider.CalendarContract.Events.TITLE, title).putExtra(android.provider.CalendarContract.Events.EVENT_LOCATION, place).putExtra(android.provider.CalendarContract.Events.DESCRIPTION, text).putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, from.toEpochMilli()).putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, (to ?: from.plusSeconds(3600)).toEpochMilli())) }.onFailure { toast(t("No calendar app found on this phone.", "இந்த மொபைலில் நாட்காட்டி ஆப் இல்லை.")) }
    fun dial(no: String) = runCatching { act.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$no"))) }.onFailure { toast(t("This device cannot make calls. The number is $no.", "இந்தச் சாதனத்தில் அழைக்க முடியாது. எண்: $no.")) }
    fun share(text: String) = act.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
    fun copy(text: String, private: Boolean = false) { val c = act.getSystemService(android.content.ClipboardManager::class.java); c.setPrimaryClip(android.content.ClipData.newPlainText("Railcomet", text).apply { if (private && android.os.Build.VERSION.SDK_INT >= 33) description.extras = android.os.PersistableBundle().apply { putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true) } }); toast(t("Copied", "நகலெடுக்கப்பட்டது")) }
    fun run(f: suspend () -> Unit) = Repo.scope.launch(Dispatchers.Main) { runCatching { f() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; android.util.Log.e("Railcomet", "action failed", it); fail(Repo.trouble(it)) } }

    /** Fingerprint or face, with the phone's own PIN as the way in when those fail or have changed. */
    fun unlock(then: () -> Unit = {}) {
        if (open) return then(); val need = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        if (BiometricManager.from(act).canAuthenticate(need) != BiometricManager.BIOMETRIC_SUCCESS && !act.getSystemService(android.app.KeyguardManager::class.java).isDeviceSecure) { open = true; toast(t("This phone has no screen lock, so anyone holding it can open your tickets.", "இந்த மொபைலில் திரைப் பூட்டு இல்லை; யார் வேண்டுமானாலும் டிக்கெட்டுகளைத் திறக்கலாம்.")); return then() }
        BiometricPrompt(act, ContextCompat.getMainExecutor(act), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) { open = true; fresh = true; hand.yes(); then() }
            override fun onAuthenticationError(c: Int, s: CharSequence) { if (c != BiometricPrompt.ERROR_USER_CANCELED && c != BiometricPrompt.ERROR_NEGATIVE_BUTTON && c != BiometricPrompt.ERROR_CANCELED) toast(s.toString()) }
        }).authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(t("Open your tickets", "உங்கள் டிக்கெட்டுகளைத் திற")).setSubtitle(t("They stay encrypted on this phone", "அவை இந்த மொபைலில் குறியாக்கத்துடன் உள்ளன")).setAllowedAuthenticators(need).setConfirmationRequired(false).build())
    }
    fun paused() { Notify.here = null; left = android.os.SystemClock.elapsedRealtime() }
    /** Locks again after a minute away. */
    fun resumed() { Notify.here = this; now = Repo.now(); if (left > 0 && android.os.SystemClock.elapsedRealtime() - left > 60_000) open = false }

    /** Opens what a notification or a widget pointed at. */
    suspend fun follow(where: String) {
        Repo.ready.await(); val k = where.substringBefore(':'); val v = where.substringAfter(':', "")
        when (k) { "alert" -> { val a = Repo.alerts.value.firstOrNull { it.key == v } ?: kotlinx.coroutines.withTimeoutOrNull(3000) { Repo.alerts.first { l -> l.any { it.key == v } }.first { it.key == v } }; if (a != null) show(a) else go(P.ALERT, v) }; "alerts" -> go(P.ALERTS); "checks" -> go(P.CHECKS); "free" -> go(P.FREE); "update" -> go(P.UPDATE); "auto" -> go(P.AUTO); "train" -> go(P.TRAIN, v); "alarm" -> go(P.ALARM, v.substringBefore('|'), v.substringAfter('|', "").ifEmpty { null }); "track" -> { val t = Repo.trips.value.firstOrNull { it.id == v } ?: return; go(P.ALARM, t.train, t.start); act.track(t) }; "ticket" -> go(P.TICKET, v); "plan" -> go(P.PLAN, v); "tickets" -> go(P.TICKETS) }
    }
    /** An unread alert gets its full-screen moment once. After that it opens as a plain page. */
    fun show(a: Alert) {
        act.dir?.pulse(a); val page = Page(P.ALERT, a.key); if (a.kind == Kind.SPECIAL) run { Specials.seen(act, a.key) }; if (a.read || a.kind == Kind.NOTICE) return Nav.go(page); run { Repo.put("alert", a.key, Alert.serializer(), a.copy(read = true)) }; if (a.loose) return Nav.go(page)
        val kind = when (toneOf(a.kind)) { Tone.BAD -> "cancel"; Tone.LATE -> "late"; else -> "special" }; val src = Age.source(a.source, instant(a.eventAt), Repo.now()); val wordy = a.kind in setOf(Kind.PARTLY, Kind.DIVERTED, Kind.REGULATED); val head = if (a.train == null || wordy) a.title else a.name ?: a.train!!
        val word = when (a.kind) { Kind.CANCELLED -> t("Cancelled", "ரத்து"); Kind.PARTLY -> t("Cut short", "பகுதி ரத்து"); Kind.DELAYED -> t("${a.delayMin} min late", "${a.delayMin} நிமிடம் தாமதம்"); Kind.RESCHEDULED -> t("New time", "புதிய நேரம்"); Kind.DIVERTED -> t("Diverted", "மாற்றுப் பாதை"); Kind.REGULATED -> t("Held up", "நிறுத்தம்"); Kind.SPECIAL -> t("New special", "புதிய சிறப்பு ரயில்"); Kind.RESTORED -> t("Running again", "மீண்டும் ஓடும்"); Kind.PLATFORM -> t("Platform ${a.newTime}", "நடைமேடை ${a.newTime}"); Kind.BLOCK -> t("Line work", "பாதைப் பணி"); Kind.NOTICE -> t("Notice", "அறிவிப்பு") }
        moment = Moment(kind, a.train, word, head, if (a.train == null) "" else if (wordy) a.body.substringBefore(". ") else a.body, src, when (kind) { "cancel" -> 0xff6a5b; "late" -> 0xffb02e; else -> 0xa9d6ff }, page)
    }
    companion object { const val RAILONE = "org.cris.aikyam"
        /** Set by the phone tests so that screenshots show the finished picture. */ @Volatile var quietForTests = false
        /** What the app said, noted only during the phone tests: a slow phone may have taken the words away again before a test could look. */ val said = java.util.concurrent.CopyOnWriteArrayList<String>()
        /** Words that did not fit, noted only during the phone tests. */ val cut: MutableSet<String> = java.util.Collections.synchronizedSet(LinkedHashSet()) }
}
