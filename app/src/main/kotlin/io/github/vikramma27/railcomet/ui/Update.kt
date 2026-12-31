package io.github.vikramma27.railcomet.ui

import android.os.Build
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.vikramma27.railcomet.BuildConfig
import io.github.vikramma27.railcomet.data.Repo
import io.github.vikramma27.railcomet.data.Updater
import io.github.vikramma27.railcomet.data.Updater.Step
import kotlinx.coroutines.delay
import railcomet.core.*

/** One word for the list in More: nothing new, or what is waiting. */
@Composable fun updateWord(): Pair<String, Tone> { val s by Updater.state.collectAsState(); val c = Repo.app; LaunchedEffect(Unit) { Updater.recall(c) }
    return when (s.step) { Step.FOUND, Step.READY, Step.FAILED -> s.of?.let { t("${it.version} is here", "${it.version} வந்துள்ளது") to Tone.NEW } ?: (BuildConfig.VERSION_NAME to Tone.NONE); Step.LOADING, Step.INSTALLING -> t("Updating", "புதுப்பிக்கிறது") to Tone.NEW; else -> BuildConfig.VERSION_NAME to Tone.NONE } }

/** New versions of Railcomet: what is here, what is coming, and how much of it happens by itself. */
@Composable fun UpdateBody(ui: Ui) {
    val s by Updater.state.collectAsState(); val set by Repo.settings.collectAsState(); val mem by Repo.memory.collectAsState(); val c = ui.act.applicationContext; val r = s.of; val busy = s.step == Step.LOOKING || s.step == Step.LOADING || s.step == Step.INSTALLING
    val may = remember(ui.now, ui.drawn) { Updater.allowed(c) }; val needed = remember(ui.now, s.step) { Updater.needed() }
    LaunchedEffect(Unit) { Updater.recall(c); if (Updater.state.value.let { it.of == null && it.step != Step.LOADING && it.step != Step.INSTALLING }) Updater.check(c) }
    // Whoever has just allowed the installation wants it to go on, not to look for the button again.
    var went by remember { mutableStateOf(false) }; LaunchedEffect(may) { if (went && may && Updater.state.value.step == Step.READY) { went = false; Updater.go(c) } }
    Pull { if (!busy) Updater.check(c) }
    Sheet {
        val head = when (s.step) { Step.IDLE, Step.LOOKING -> t("Looking for a new version", "புதிய பதிப்பைத் தேடுகிறது"); Step.LATEST -> t("Railcomet is up to date", "Railcomet புதுப்பித்த நிலையில் உள்ளது"); Step.FOUND -> t("Railcomet ${r!!.version} is here", "Railcomet ${r!!.version} வந்துள்ளது"); Step.LOADING -> t("Fetching ${r!!.version}", "${r!!.version} பதிவிறங்குகிறது"); Step.READY -> t("${r?.version ?: ""} is ready to install", "${r?.version ?: ""} நிறுவத் தயார்"); Step.INSTALLING -> t("Installing ${r!!.version}", "${r!!.version} நிறுவப்படுகிறது"); Step.FAILED -> if (r != null) t("${r.version} is not installed yet", "${r.version} இன்னும் நிறுவப்படவில்லை") else t("Could not look for a new version", "புதிய பதிப்பைத் தேட முடியவில்லை") }
        Txt(head, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, 24f, 700)
        Dim(when (s.step) { Step.LOADING -> t("${s.got / 1_048_576} of ${r!!.mb} MB", "${r!!.mb} MB-இல் ${s.got / 1_048_576} MB"); Step.INSTALLING -> t("Railcomet closes for a moment. A notification tells you when it is back.", "Railcomet சிறிது நேரம் மூடும். திரும்பியதும் அறிவிப்பு வரும்."); else -> facts(listOf(t("You have ${BuildConfig.VERSION_NAME}", "உங்களிடம் ${BuildConfig.VERSION_NAME}"), instant(mem.lookedAt)?.let { t("Looked ${Age.text(it, ui.now)}", "பார்த்தது: ${Age.text(it, ui.now)}") })) + "." }, Modifier.padding(bottom = 10.dp))
        val next = r?.takeIf { it.code != BuildConfig.VERSION_CODE }
        Card { Journey(when (s.step) { Step.LATEST -> 1f; Step.LOADING -> if (r == null) 0f else s.got.toFloat() / r.size; Step.READY, Step.INSTALLING -> 1f; else -> 0f }, s.step == Step.LOOKING || s.step == Step.INSTALLING, next != null, Modifier.fillMaxWidth().height(58.dp))
            Row(Modifier.fillMaxWidth()) { if (next != null) { Stopped(BuildConfig.VERSION_NAME, t("On this phone", "இந்த மொபைலில்"), Modifier.weight(1f)); Stopped(next.version, t("New", "புதியது"), Modifier.weight(1f)) } else Stopped(BuildConfig.VERSION_NAME, t("On this phone", "இந்த மொபைலில்"), Modifier.weight(1f)) } }
        s.say?.let { Note(it, if (s.step == Step.FAILED) Tone.LATE else Tone.NONE, m = Modifier.padding(top = 8.dp)) }
        if (r != null && needed && !busy) Note(t("An alarm or a journey of yours is close. Better install it afterwards. By itself Railcomet waits until then.", "உங்கள் அலாரம் அல்லது பயணம் நெருங்குகிறது. பிறகு நிறுவுவது நல்லது. தானாக நிறுவும்போது Railcomet அதுவரை காத்திருக்கும்."), Tone.LATE, m = Modifier.padding(top = 8.dp))
        // The phone asks this once. It opens a page of the settings, so it says first why.
        if (!may && r != null && !busy) Note(t("Android wants to know once whether Railcomet may install its own new versions. It installs nothing else.", "Railcomet தன் புதிய பதிப்புகளை நிறுவலாமா என்று Android ஒருமுறை கேட்கும். வேறு எதையும் அது நிறுவாது."), Tone.NONE, m = Modifier.padding(top = 8.dp))
        when { s.step == Step.LOADING -> Btn(t("Stop", "நிறுத்து"), icon = Ic.X, alt = true) { Updater.stop() }
            busy || s.step == Step.IDLE -> Unit
            r == null -> Btn(t("Look again", "மீண்டும் பார்"), icon = Ic.SYNC, alt = true) { ui.run { Updater.check(c) } }
            s.step == Step.READY && !may -> Btn(t("Allow and install", "அனுமதித்து நிறுவு"), icon = Ic.CHECK) { went = true; ui.act.allow(Need.UPDATES) }
            else -> Btn(if (s.step == Step.READY) t("Install now", "இப்போது நிறுவு") else t("Update now, ${r.mb} MB", "இப்போது புதுப்பி, ${r.mb} MB"), icon = Ic.CHECK) { Updater.go(c, r.code == BuildConfig.VERSION_CODE) } }
        val tell = next ?: mem.news; tell?.words?.takeIf { it.isNotEmpty() }?.let { Sec(t("New in ${tell.version}", "${tell.version}-இல் புதியவை")); Txt(it) }
        Sec(t("By itself", "தானாக"))
        Toggle(Ic.SYNC, t("Look for new versions", "புதிய பதிப்புகளைத் தேடு"), t("A few times a day, on GitHub", "நாளில் சில முறை, GitHub-இல்"), set.updates) { v -> ui.run { Repo.set { it.copy(updates = v) } } }
        if (set.updates) { Toggle(Ic.CHECK, t("Install them", "அவற்றை நிறுவு"), if (Build.VERSION.SDK_INT >= 31) t("While you are not using the app. Never during a journey, or when one is near.", "நீங்கள் ஆப்பைப் பயன்படுத்தாதபோது. பயணத்தின்போதோ, பயணம் நெருங்கும்போதோ இல்லை.") else t("They are fetched. This Android version then asks for one tap.", "பதிவிறங்கும். பின் இந்த Android பதிப்பு ஒருமுறை தட்டச் சொல்லும்."), set.updateAuto) { v -> ui.run { Repo.set { it.copy(updateAuto = v) }; if (v && !Updater.allowed(c)) ui.act.allow(Need.UPDATES) } }
            if (set.updateAuto) Toggle(Ic.TOWER, t("Only on Wi-Fi", "Wi-Fi-இல் மட்டும்"), t("Each one is about 50 MB", "ஒவ்வொன்றும் சுமார் 50 MB"), set.updateWifi, true) { v -> ui.run { Repo.set { it.copy(updateWifi = v) } } }
            if (set.updateAuto && !may && r == null) Line(Need.UPDATES.icon, Need.UPDATES.title, t("Not allowed yet, so each one needs a tap. Tap here to allow it.", "இன்னும் அனுமதி இல்லை; ஒவ்வொன்றுக்கும் ஒருமுறை தட்ட வேண்டும். அனுமதிக்க இங்கே தட்டவும்."), last = true, onClick = { ui.act.allow(Need.UPDATES) }) }
        Sec(t("Your data", "உங்கள் தரவு")); Txt(t("A new version goes over the old one. Tickets, journeys, alarms, documents, settings and permissions stay. Every file is checked first: it must be whole and signed by Railcomet's own key.", "புதிய பதிப்பு பழையதன் மேல் நிறுவப்படும். டிக்கெட்டுகள், பயணங்கள், அலாரங்கள், ஆவணங்கள், அமைப்புகள், அனுமதிகள் அப்படியே இருக்கும். ஒவ்வொரு கோப்பும் முதலில் சரிபார்க்கப்படும்: முழுமையாகவும் Railcomet-இன் சொந்தக் கையொப்பத்துடனும் இருக்க வேண்டும்."))
        Txt(t("If you ever uninstall Railcomet, tick \"Keep app data\" when Android asks. Or save a backup first.", "Railcomet-ஐ நீக்க நேர்ந்தால், Android கேட்கும்போது \"Keep app data\" என்பதைத் தேர்ந்தெடுக்கவும். அல்லது முதலில் காப்பு நகல் எடுக்கவும்."), Modifier.padding(top = 6.dp, bottom = 6.dp))
        Line(Ic.SHIELD, t("Backup", "காப்பு நகல்"), onClick = { go(P.BACKUP) })
        Line(Ic.SYNC, t("Install this version again", "இந்தப் பதிப்பை மீண்டும் நிறுவு"), t("If something in the app does not work as it should. Your data stays.", "ஆப்பில் ஏதேனும் சரியாக இயங்காவிட்டால். உங்கள் தரவு அப்படியே இருக்கும்."), onClick = if (busy) null else ({ Updater.go(c, true) }))
        Line(Ic.OUT, t("All versions on GitHub", "GitHub-இல் எல்லாப் பதிப்புகளும்"), last = true, onClick = { ui.web("https://github.com/vikramma27/railcomet/releases") }) }
    // Whoever dismisses Android's question by leaving never answers it. The button must come back.
    LaunchedEffect(s.step) { if (s.step == Step.INSTALLING) { delay(120_000); Updater.waited() } }
}
@Composable private fun Stopped(v: String, word: String, m: Modifier) = Column(m, horizontalAlignment = Alignment.CenterHorizontally) { Txt(v, size = 20f, w = 700, align = TextAlign.Center); Txt(word, size = 15f, c = LocalPal.current.dim, align = TextAlign.Center) }

/** The way from the version that is here to the new one, as a line with a train on it. It moves as much as has really arrived. */
@Composable private fun Journey(part: Float, wait: Boolean, two: Boolean, m: Modifier) { val p = LocalPal.current; val still = LocalStill.current
    val at by animateFloatAsState(part.coerceIn(0f, 1f), if (still) snap() else tween(450, easing = LinearEasing), label = "fetched"); val run = if (still || !wait) null else rememberInfiniteTransition(label = "wait").animateFloat(0f, 1f, infiniteRepeatable(tween(1700, easing = FastOutSlowInEasing)), label = "wait")
    Canvas(m) { val y = size.height * .72f; val a = if (two) size.width * .25f else size.width * .5f; val b = if (two) size.width * .75f else a; val w = 44.dp.toPx(); val h = 20.dp.toPx(); drawLine(p.line, Offset(0f, y), Offset(size.width, y), 3.dp.toPx(), StrokeCap.Round)
        val x = if (two) a + (b - a) * at else a; if (two && at > 0f) drawLine(Brush.horizontalGradient(listOf(Gold.copy(alpha = .15f), Gold), a, x + 1f), Offset(a, y), Offset(x, y), 4.dp.toPx(), StrokeCap.Round)
        for (q in listOf(a, b).distinct()) { drawCircle(p.card, 8.dp.toPx(), Offset(q, y)); drawCircle(p.act, 6.dp.toPx(), Offset(q, y), style = Stroke(3.dp.toPx())) }
        run?.value?.let { k -> val c = size.width * k; drawLine(Brush.horizontalGradient(listOf(Gold.copy(alpha = 0f), Gold), c - 60.dp.toPx(), c), Offset((c - 60.dp.toPx()).coerceAtLeast(0f), y), Offset(c, y), 4.dp.toPx(), StrokeCap.Round) }
        // The train stands on the line above its stop.
        val top = y - h - 6.dp.toPx(); val left = (x - w / 2).coerceIn(0f, size.width - w); drawRoundRect(p.act, Offset(left, top), Size(w, h), CornerRadius(6.dp.toPx())); val pane = if (p.day) Color.White else p.bg; for (i in 0..3) drawRoundRect(pane, Offset(left + w * (.09f + .22f * i), top + h * .24f), Size(w * .15f, h * .3f), CornerRadius(1.5.dp.toPx())); for (i in listOf(.24f, .76f)) drawCircle(p.dim, 3.dp.toPx(), Offset(left + w * i, y - 5.dp.toPx())) } }
