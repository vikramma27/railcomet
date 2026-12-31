package io.github.vikramma27.railcomet.ui

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.vikramma27.railcomet.MainActivity
import io.github.vikramma27.railcomet.alerts.Notify
import io.github.vikramma27.railcomet.data.Repo
import io.github.vikramma27.railcomet.data.Updater
import io.github.vikramma27.railcomet.trip.Auto
import io.github.vikramma27.railcomet.trip.Planner
import kotlinx.coroutines.delay
import railcomet.core.Lang
import railcomet.core.Tone
import railcomet.core.t

/** Everything Railcomet may need from the phone, why, and how to ask. The app works without any one of them, only with less. */
enum class Need(val icon: Ic, /** What Android asks in its own small window. The others open a page of the phone's settings. */ val asks: List<String> = emptyList()) {
    NOTICES(Ic.BELL, if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList()),
    PLACE(Ic.PIN, listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)),
    /** Only when the place was allowed at all. Android asks for this one by itself, on a page where "all the time" is chosen. */
    ALWAYS(Ic.WAY, if (Build.VERSION.SDK_INT >= 29) listOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION) else emptyList()),
    SMS(Ic.TICKET, Auto.ASK),
    BATTERY(Ic.SYNC), EXACT(Ic.ALARM), FULL(Ic.ALARM), KEEP(Ic.SHIELD), AUTOSTART(Ic.FLAG), /** Its own new versions, and nothing else. */ UPDATES(Ic.STAR), POSTS(Ic.CHAT);

    val title get() = when (this) { UPDATES -> t("Install its own updates", "தன் புதுப்பிப்புகளை நிறுவ"); NOTICES -> t("Notifications", "அறிவிப்புகள்"); PLACE -> t("Precise location", "துல்லிய இருப்பிடம்"); ALWAYS -> t("Location all the time", "எந்நேரமும் இருப்பிடம்"); SMS -> t("Booking messages", "முன்பதிவுச் செய்திகள்"); BATTERY -> t("Work while the phone sleeps", "மொபைல் உறங்கும்போதும் இயங்க"); EXACT -> t("Alarms on the minute", "சரியான நிமிடத்தில் அலாரம்"); FULL -> t("Alarm over the lock screen", "பூட்டுத் திரை மேல் அலாரம்"); KEEP -> t("Keep these permissions", "இந்த அனுமதிகளைத் தக்கவை"); AUTOSTART -> t("Start by itself", "தானாகத் தொடங்க"); POSTS -> t("Railway posts in the X app", "X ஆப்பின் ரயில்வே பதிவுகள்") }
    val why get() = when (this) {
        NOTICES -> t("Tells you at once when your train is cancelled, late or changed.", "உங்கள் ரயில் ரத்து, தாமதம் அல்லது மாற்றம் என்றால் உடனே தெரிவிக்கும்.")
        PLACE -> t("Wakes you before your station and finds stations near you. It leaves the phone only if you turn on live traffic.", "உங்கள் நிலையத்திற்கு முன் எழுப்பும்; அருகிலுள்ள நிலையங்களைக் காட்டும். நேரலைப் போக்குவரத்தை இயக்கினால் மட்டுமே மொபைலை விட்டு வெளியேறும்.")
        ALWAYS -> t("Tells you when to leave for your train, and warns you at the wrong station, while Railcomet is closed. Looked at only in the hours before a train on your ticket.", "Railcomet மூடியிருக்கும்போதும் எப்போது புறப்படுவது என்று சொல்லும்; தவறான நிலையத்தில் எச்சரிக்கும். உங்கள் டிக்கெட்டின் ரயிலுக்கு முந்தைய சில மணி நேரம் மட்டுமே பார்க்கப்படும்.")
        SMS -> t("Finds your tickets in the railway's booking messages, those already here and new ones. Codes are never read, and nothing else is kept.", "ரயில்வே முன்பதிவுச் செய்திகளில் (ஏற்கனவே உள்ளவை, புதியவை) உங்கள் டிக்கெட்டுகளைக் கண்டறியும். OTP படிக்கப்படாது; வேறு எதுவும் சேமிக்கப்படாது.")
        BATTERY -> t("Without it, Android may hold alerts back for hours.", "இது இல்லாமல் Android அறிவிப்புகளை மணிக்கணக்கில் தாமதிக்கலாம்.")
        EXACT -> t("The wake-up alarm would otherwise ring late.", "இல்லையெனில் எழுப்பும் அலாரம் தாமதமாக ஒலிக்கும்.")
        FULL -> t("Shows the wake-up alarm on the whole screen.", "எழுப்பும் அலாரத்தை முழுத்திரையில் காட்டும்.")
        KEEP -> t("Stops Android from switching the app off after a few quiet months. The next page has one switch to turn off.", "சில மாதங்கள் திறக்காவிட்டால் Android ஆப்பை நிறுத்துவதைத் தடுக்கும். அடுத்த பக்கத்தில் ஒரு சுவிட்சை அணைக்க வேண்டும்.")
        AUTOSTART -> Notify.brand()
        UPDATES -> t("New versions come from GitHub and install over this one. Your tickets stay.", "புதிய பதிப்புகள் GitHub-இலிருந்து வந்து இதன் மேல் நிறுவப்படும். உங்கள் டிக்கெட்டுகள் அப்படியே இருக்கும்.")
        POSTS -> t("A second way to hear of changes. Only posts by the railway are looked at.", "மாற்றங்களை அறிய இரண்டாவது வழி. ரயில்வே பதிவுகள் மட்டுமே பார்க்கப்படும்.")
    }
    /** What to do on the page of the settings that opens. */
    val hint get() = when (this) { BATTERY, NOTICES, PLACE, SMS -> null; ALWAYS -> t("Tap Permissions, Location, then \"Allow all the time\"", "Permissions, Location, பின் \"Allow all the time\" என்பதைத் தட்டவும்"); KEEP -> Unused.hint(Repo.app); else -> t("Turn it on for Railcomet, then go back", "Railcomet-க்கு இயக்கிவிட்டு, திரும்பி வரவும்") }
    /** Whether this phone has it at all. */
    fun fits(c: Context): Boolean = when (this) {
        NOTICES, PLACE, BATTERY -> true; UPDATES -> Updater.there; ALWAYS -> Build.VERSION.SDK_INT >= 29; SMS -> c.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY); EXACT -> Build.VERSION.SDK_INT in 31..32; KEEP -> Build.VERSION.SDK_INT >= 30; AUTOSTART -> starters() != null; POSTS -> Auto.apps.any { Auto.has(c, it) } || Auto.posts(c)
        // Given to every app that is installed by hand, so it is shown only when somebody took it away.
        FULL -> Build.VERSION.SDK_INT >= 34 && !c.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
    }
    fun have(c: Context): Boolean = when (this) {
        NOTICES -> c.getSystemService(NotificationManager::class.java).areNotificationsEnabled() && asks.all { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        PLACE -> c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED; ALWAYS -> Planner.always(c); SMS -> Auto.sms(c) && Auto.reads(c)
        BATTERY -> c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)
        EXACT -> Build.VERSION.SDK_INT < 31 || Build.VERSION.SDK_INT > 32 || c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms(); FULL -> Build.VERSION.SDK_INT < 34 || c.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
        UPDATES -> Updater.allowed(c); KEEP -> !Unused.fixable(c); AUTOSTART -> Repo.settings.value.autostart; POSTS -> Auto.posts(c)
    }
    /** Opens the page of the settings where this is switched on. */
    fun open(a: MainActivity) { when (this) { NOTICES -> a.fix(Notify.Fix.NOTIFICATIONS); PLACE, ALWAYS, SMS -> a.details(); BATTERY -> a.fix(Notify.Fix.BATTERY); EXACT -> a.fix(Notify.Fix.EXACT); FULL -> a.fix(Notify.Fix.FULLSCREEN); KEEP -> Unused.open(a); UPDATES -> runCatching { a.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:${a.packageName}"))) }.onFailure { a.details() }; POSTS -> a.allowPosts()
        // Android has no way to ask whether this is on, so having been on the page counts.
        AUTOSTART -> { a.ui.run { Repo.set { it.copy(autostart = true) } }; if (starters().orEmpty().none { n -> runCatching { a.startActivity(Intent().setComponent(n)) }.isSuccess }) a.details() } } }
    companion object {
        fun all(c: Context) = entries.filter { it.fits(c) }
        /** The page for this is different on every make of phone. Samsung has none; the battery question covers it. */
        private fun starters(): List<ComponentName>? = when (Build.MANUFACTURER.lowercase()) {
            "xiaomi", "redmi", "poco" -> listOf(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"))
            "oppo", "realme", "oneplus" -> listOf(ComponentName("com.oplus.safecenter", "com.oplus.safecenter.startupapp.view.StartupAppListActivity"), ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"))
            "vivo", "iqoo" -> listOf(ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"))
            else -> null
        }
    }
}

/** The first thing anyone sees: the map at dusk with a train on its way, what the app will ask for and why, and one button for all of it. */
@Composable fun Start(ui: Ui, high: Dp) {
    val a = ui.act; val still = LocalStill.current; val set by Repo.settings.collectAsState(); val mem by Repo.memory.collectAsState(); val on by Repo.online.collectAsState(); val f = feel()
    val had = remember { Need.entries.filter { it.fits(a) && it.have(a) }.toSet() }; val all = remember(ui.now, ui.drawn) { Need.all(a).sortedBy { it in had } }; val have = remember(ui.now, ui.drawn, set.autostart) { all.associateWith { it.have(a) } }; val left = all.count { have[it] != true }; val busy = ui.asking != null
    fun end() { f.yes(); ui.run { Repo.set { it.copy(welcomed = true) }; ui.permits = false } }
    // Between two questions the page is only passing by, and a back key meant for the page before must not close the app.
    BackHandler { if (busy) Unit else if (set.welcomed) ui.permits = false else a.moveTaskToBack(true) }
    // Everything was allowed and nothing is left to ask: go straight in, after the last tick has been seen.
    LaunchedEffect(left, busy, ui.walked) { if (left == 0 && !busy && ui.walked) { delay(if (still) 0 else 900); end() } }
    CompositionLocalProvider(LocalPal provides Night) {
        val p = LocalPal.current; val sc = rememberScrollState(); val rise = remember { Animatable(if (still) 1f else 0f) }; LaunchedEffect(Unit) { if (!still) rise.animateTo(1f, tween(1500, easing = LinearEasing)) }
        fun Modifier.at(ms: Int) = graphicsLayer { val k = ((rise.value * 1500 - ms) / 420f).coerceIn(0f, 1f); val e = 1 - (1 - k) * (1 - k) * (1 - k); alpha = e; translationY = (1 - e) * 26.dp.toPx() }
        val ink = Color(0xff070f1f)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to ink.copy(alpha = .30f), .20f to ink.copy(alpha = .10f), .44f to ink.copy(alpha = .80f), .60f to ink.copy(alpha = .97f), 1f to ink)).clickable(enabled = false) {}.windowInsetsPadding(WindowInsets.safeDrawing)) {
            Column(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).fadeFoot().verticalScroll(sc).padding(horizontal = 20.dp)) {
                    Spacer(Modifier.height(high * .17f))
                    Txt("Railcomet", Modifier.at(0).semantics { heading() }, 46f, 700, Color.White, true, 1, lh = 1.05f, shadow = true); Trail(Modifier.at(120).padding(top = 2.dp, bottom = 10.dp), still)
                    Txt(t("Know before your train changes.", "உங்கள் ரயில் மாறும் முன்பே அறியுங்கள்."), Modifier.at(200), 20f, 600, Color(0xffe8f1fc), lh = 1.25f, shadow = true)
                    val word = if (mem.contact != null && set.token != null) t("Connected. Nothing to set up.", "இணைக்கப்பட்டது. வேறு அமைப்பு தேவையில்லை.") else if (!on) t("Connects by itself when there is internet.", "இணையம் வந்ததும் தானாக இணையும்.") else t("Connecting by itself", "தானாக இணைகிறது")
                    Row(Modifier.at(300).padding(top = 12.dp).heightIn(min = 26.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(9.dp), Alignment.CenterVertically) { if (set.token != null) Icon(Ic.CHECK, size = 19.dp, c = p.ok, w = 2.8f) else if (on) Runner(Modifier.width(24.dp), Gold) else Icon(Ic.CLOCK, size = 19.dp, c = p.dim); Txt(word, size = 15.5f, w = 600, c = if (set.token != null) p.ok else Color(0xffc9d6e8)) }
                    Box(Modifier.at(380).padding(top = 14.dp)) { Chips(listOf(false to "English", true to "தமிழ்"), set.tamil) { v -> if (v != set.tamil) ui.run { Repo.set { it.copy(tamil = v) }; Notify.channels(a); a.recreate() } } }
                    Txt(t("What it asks for, and why", "எதைக் கேட்கிறது, ஏன்"), Modifier.at(460).padding(top = 20.dp, bottom = 8.dp).semantics { heading() }, 16f, 700, Color(0xffc9d6e8))
                    all.forEachIndexed { i, n -> Ask(n, have[n] == true, ui.asking == n, Modifier.at(520 + 70 * i), last = i == all.lastIndex) { a.allow(n) } }
                    // A phone may refuse an app that did not come from a shop, before the person is even asked.
                    if (Build.VERSION.SDK_INT >= 33 && ui.walked && !busy && listOf(Need.SMS, Need.POSTS).any { it in all && have[it] != true }) Note(t("If Android says \"Restricted setting\", open App info, tap the three dots at the top, choose Allow restricted settings, and come back.", "\"Restricted setting\" என்று Android சொன்னால்: App info-ஐத் திறந்து, மேலே உள்ள மூன்று புள்ளிகளைத் தட்டி, Allow restricted settings தேர்வு செய்து, திரும்பி வரவும்."), Tone.NONE, t("Android held one back", "Android ஒன்றைத் தடுத்தது"), Modifier.padding(top = 12.dp), Ic.SHIELD) { a.details() }
                    Txt(t("You can change any of this later in More. Railcomet is unofficial and not part of Indian Railways. No registration, no adverts.", "எதையும் பின்னர் 'மேலும்' பகுதியில் மாற்றலாம். Railcomet அதிகாரப்பூர்வமற்றது; இந்திய ரயில்வேயின் பகுதி அல்ல. பதிவு இல்லை, விளம்பரம் இல்லை."), Modifier.padding(top = 14.dp, bottom = 22.dp), 14f, c = p.dim)
                }
                Column(Modifier.at(700).padding(start = 20.dp, end = 20.dp, bottom = 8.dp)) {
                    val done = all.size - left
                    Btn(if (busy) t("$done of ${all.size} allowed", "${all.size} இல் $done அனுமதிக்கப்பட்டது") else if (left == 0) t("Start", "தொடங்கு") else if (ui.walked) t("Start with what I allowed", "அனுமதித்தவற்றுடன் தொடங்கு") else t("Allow all and start", "அனைத்தையும் அனுமதித்துத் தொடங்கு"), icon = if (busy) null else Ic.CHECK, busy = busy, enabled = !busy, top = 6.dp) { if (left == 0 || ui.walked) end() else a.allowAll() }
                    if (!busy) Box(Modifier.fillMaxWidth().padding(top = 2.dp).clip(RoundedCornerShape(24.dp)).clickable(role = Role.Button) { if (ui.walked && left > 0) a.allowAll() else end() }.heightIn(min = 48.dp), Alignment.Center) { Txt(if (ui.walked && left > 0) t("Ask me again", "மீண்டும் கேள்") else if (set.welcomed) t("Close", "மூடு") else t("Not now", "இப்போது வேண்டாம்"), size = 16f, w = 600, c = Color(0xffc9d6e8)) }
                }
            }
        }
    }
}
/** The list runs out softly above the buttons instead of being cut. */
private fun Modifier.fadeFoot() = graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent { drawContent(); val h = 26.dp.toPx(); drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), size.height - h, size.height), Offset(0f, size.height - h), size.copy(height = h), blendMode = BlendMode.DstIn) }
/** One thing that is asked for. A tick draws itself when it is allowed. */
@Composable private fun Ask(n: Need, have: Boolean, now: Boolean, m: Modifier, last: Boolean, tap: () -> Unit) {
    val p = LocalPal.current; val still = LocalStill.current; val k by animateFloatAsState(if (have) 1f else 0f, if (still) snap() else spring(.55f, 420f), label = "allowed"); val s = RoundedCornerShape(16.dp); val say = if (have) t("Allowed", "அனுமதிக்கப்பட்டது") else t("Not allowed yet", "இன்னும் அனுமதி இல்லை")
    Row(m.fillMaxWidth().padding(bottom = if (last) 0.dp else 8.dp).clip(s).background(Color.White.copy(alpha = if (now) .13f else .065f)).border(1.dp, if (now) Gold.copy(alpha = .8f) else Color.White.copy(alpha = .08f), s).clickable(enabled = !have, role = Role.Button, onClick = tap).semantics { stateDescription = say }.heightIn(min = 64.dp).padding(12.dp, 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Tile(n.icon, if (have) p.ok else Gold, 38.dp, true); Column(Modifier.weight(1f)) { Txt(n.title, size = 16.5f, w = 700, lh = 1.18f); Dim(n.why, size = 14.5f) }
        Box(Modifier.size(26.dp), Alignment.Center) { if (have || k > .01f) Icon(Ic.CHECK, Modifier.graphicsLayer { scaleX = k; scaleY = k }, 24.dp, p.ok, 2.8f) else Icon(Ic.GO, size = 20.dp, c = p.dim) }
    }
}
/** The comet that gives the app its name, drawn as the line under it. */
@Composable private fun Trail(m: Modifier, still: Boolean) {
    val k = remember { Animatable(if (still) 1f else 0f) }; LaunchedEffect(Unit) { if (!still) { delay(350); k.animateTo(1f, tween(1100, easing = FastOutSlowInEasing)) } }
    Box(m.fillMaxWidth(.62f).height(10.dp).drawBehind { val y = size.height / 2; val x = size.width * k.value; if (x > 1f) { drawLine(Brush.horizontalGradient(listOf(Gold.copy(alpha = 0f), Gold), 0f, x), Offset(0f, y), Offset(x, y), 2.5.dp.toPx()); drawCircle(Brush.radialGradient(listOf(Color.White, Gold.copy(alpha = .75f), Gold.copy(alpha = 0f)), Offset(x, y), 9.dp.toPx()), 9.dp.toPx(), Offset(x, y)) } })
}
