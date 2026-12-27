package io.github.vikramma27.railcomet.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.location.LocationManager
import android.os.Looper
import android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS
import androidx.compose.animation.core.*
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.vikramma27.railcomet.data.*
import io.github.vikramma27.railcomet.trip.Ear
import io.github.vikramma27.railcomet.trip.Planner
import railcomet.core.*
import java.time.Instant

/** The journey in front of its owner, with everything known about the way there. The page, its head and the map look at the same one. */
object Plans { var now by mutableStateOf<Planner.Outlook?>(null) }

/** The page's own outlook, worked out again every minute and whenever something changes. Only the page itself [ask]s for the traffic and the weather. */
@Composable fun rememberOutlook(ui: Ui, id: String?, ask: Boolean): Pair<Planner.Outlook?, Boolean> {
    val tk by Repo.tickets.collectAsState(); val al by Repo.alerts.collectAsState(); val lives by Repo.lives.collectAsState(); val tab by Repo.table.collectAsState(); val set by Repo.settings.collectAsState(); val mem by Repo.memory.collectAsState(); val here by Planner.spot.collectAsState(); val on by Repo.online.collectAsState(); val trips by Repo.trips.collectAsState()
    val v by produceState<Pair<Planner.Outlook?, Boolean>>(null to false, id, ui.now.epochSecond / 60, tk, al, lives, tab, set, mem.told, here, on, trips) {
        val all = Planner.journeys(Repo.now()); val o = Planner.journey(id, all); if (o == null) { value = null to true; return@produceState }
        // First what is known already, so that the page is never empty while the road is measured.
        if (value.first?.o?.id != o.id) value = Planner.outlook(o, all, Repo.now(), false) to true; if (ask) value = Planner.outlook(o, all, Repo.now()) to true else value = Planner.outlook(o, all, Repo.now(), false) to true
    }
    return v
}

// ---- What the page says
/** Three lines over the map: what this is about, the one thing that matters, and what to know about it. */
private data class Big(val label: String, val value: String, val line: String, val tone: Tone = Tone.OK)
private fun big(v: Planner.Outlook, s: Step, now: Instant): Big { val o = v.o; val f = v.f; val go = v.go; val w = f.way; val loose = !o.sure && o.late >= 5; val left = Ahead.span(((o.leaves.epochSecond - now.epochSecond) / 60).toInt()); val soon = Ahead.span(Ahead.remaining(o, now)); val by = w?.let { t("About ${Ahead.span(it.min)} ${Ahead.name(it.by)}", "${Ahead.name(it.by)} சுமார் ${Ahead.span(it.min)}") + f.from.orEmpty().let { x -> if (x.isEmpty()) "" else " $x" } }.orEmpty()
    return when (s) {
        Step.OFF -> Big(t("This train is cancelled", "இந்த ரயில் ரத்து"), t("Stay home", "செல்ல வேண்டாம்"), t("There is nothing to catch at ${o.from.label} that day.", "அன்று ${o.from.label} நிலையத்தில் இந்த ரயில் இல்லை."), Tone.BAD)
        Step.STUCK -> Big(t("The chart is made", "அட்டவணை தயார்"), t("No seat", "இடம் இல்லை"), t("This ticket is still on the waiting list.", "இந்த டிக்கெட் இன்னும் காத்திருப்பில்."), Tone.BAD)
        Step.GONE -> Big(t("Your train has left", "உங்கள் ரயில் புறப்பட்டது"), hm(o.leaves), o.from.label, Tone.NONE)
        Step.RIDING -> f.link!!.a.let { a -> Big(t("First you arrive at ${a.to!!.label}", "முதலில் ${a.to!!.label} வருகை"), hm(a.reach!!), t("Then ${o.train.name} at ${hm(o.plan)} from ${o.from.label}.", "பின் ${o.train.name}, ${hm(o.plan)}, ${o.from.label}.")) }
        Step.THERE -> Big(if (loose) t("You are here. It is late, and leaves in about", "வந்துவிட்டீர்கள். ரயில் தாமதம்; புறப்பட சுமார்") else t("You are here. It leaves in", "வந்துவிட்டீர்கள். புறப்பட இன்னும்"), left, listOfNotNull(f.platform?.trimEnd('.'), o.ticket.seat?.let { t("coach ${it.coach}", "பெட்டி ${it.coach}") }).joinToString(", ").ifEmpty { t("${o.train.name}, ${hm(o.leaves)}", "${o.train.name}, ${hm(o.leaves)}") })
        Step.WRONG -> v.found.let { x -> Big(t("You are at ${x?.station?.label}. That is the wrong station", "${x?.station?.label}: இது தவறான நிலையம்"), Ahead.dist(x?.km ?: 0.0), t("to go to ${o.from.label}. The train leaves in $soon.", "தொலைவில் ${o.from.label}. ரயில் புறப்பட $soon."), Tone.BAD) }
        Step.RISK -> Big(t("It is getting too late", "நேரம் போதாமல் போகலாம்"), if (w!!.km > Ahead.FAR) Ahead.dist(w.km) else Ahead.span(w.min), if (loose) t("to go. The train is late, but it can leave in $soon.", "ஆகும். ரயில் தாமதம்; ஆனால் $soon-இல் புறப்படலாம்.") else t("to go, and the train leaves in $soon.", "ஆகும்; ரயில் புறப்பட $soon."), Tone.BAD)
        Step.LEFT -> Big(t("On your way. Be there by", "வழியில் உள்ளீர்கள். சேர வேண்டிய நேரம்"), hm(Ahead.goal(o, f.early)), by.ifEmpty { o.from.label })
        Step.NOW -> Big(t("Time to leave", "புறப்படும் நேரம்"), t("Leave now", "இப்போதே"), "$by. " + if (loose) t("The train is late, but it can leave in $soon.", "ரயில் தாமதம்; ஆனால் $soon-இல் புறப்படலாம்.") else t("The train leaves in $soon.", "ரயில் புறப்பட $soon."), Tone.LATE)
        // Hours ahead the clock time is what somebody plans by. The countdown takes over when it is time to get ready.
        Step.SOON -> if (go!!.epochSecond - now.epochSecond > 4 * 3600) Big(if (go.ist().toLocalDate() == now.ist().toLocalDate()) t("Leave today by", "இன்று புறப்பட வேண்டிய நேரம்") else t("Leave tomorrow by", "நாளை புறப்பட வேண்டிய நேரம்"), hm(go), t("In ${Ahead.span(((go.epochSecond - now.epochSecond + 59) / 60).toInt())}. ", "${Ahead.span(((go.epochSecond - now.epochSecond + 59) / 60).toInt())} கழித்து. ") + "$by.") else Big(t("Leave in", "புறப்பட இன்னும்"), Ahead.span(((go.epochSecond - now.epochSecond + 59) / 60).toInt()), t("by ${hm(go)}. ", "${hm(go)}-க்குள். ") + "$by.")
        Step.LATER -> Big(t("Leave by, on ${Ahead.date(go!!.ist().toLocalDate())}", "${Ahead.date(go!!.ist().toLocalDate())} புறப்பட வேண்டிய நேரம்"), hm(go), "$by.")
        Step.BLIND -> if (o.timed) Big(t("Be there by, on ${Ahead.date(Ahead.goal(o, f.early).ist().toLocalDate())}", "${Ahead.date(Ahead.goal(o, f.early).ist().toLocalDate())} சேர வேண்டிய நேரம்"), hm(Ahead.goal(o, f.early)), if (o.hush) t("${o.train.name}, for somebody else.", "${o.train.name}, வேறொருவருக்காக.") else if (w != null) t("You are about ${Ahead.dist(w.km)} away from it now.", "இப்போது அங்கிருந்து சுமார் ${Ahead.dist(w.km)} தொலைவில் உள்ளீர்கள்.") else Ahead.departs(o)) else Big(o.train.name, Ahead.date(o.day), t("Its time is not known yet. Look at your ticket.", "நேரம் இன்னும் தெரியவில்லை. டிக்கெட்டைப் பார்க்கவும்."), Tone.NONE)
    } }
private fun ink(t: Tone) = when (t) { Tone.BAD -> Color(0xffff9d94); Tone.LATE -> Gold; else -> Color.White }
@Composable fun PlanHead(ui: Ui, pg: Page) { val v = Plans.now?.takeIf { it.o.id == pg.a || it.o.tickets.any { k -> k.id == pg.a } }; val o = v?.o; val x = o?.let { Ahead.mixedUp(it, Repo.stations) }
    NavHead(o?.from?.label ?: t("The day you travel", "பயண நாள்"), x?.let { t("Not ${it.label}", "${it.label} அல்ல") }); if (v == null) return; val b = big(v, Ahead.step(o!!, v.f.copy(now = ui.now), Repo.stations), ui.now)
    Column(Modifier.padding(start = 6.dp, end = 6.dp, top = 10.dp).semantics(true) { liveRegion = LiveRegionMode.Polite }) { Txt(b.label, size = 16.5f, w = 600, c = ink(b.tone), shadow = true, max = 2); Roll(b.value, size = 46f, w = 800, c = ink(b.tone), tight = true, lh = 1.05f, shadow = true); Txt(b.line, size = 15.5f, w = 500, c = Color.White, shadow = true, max = 3) } }

// ---- The line of the day
private class Point(val at: Instant?, val title: String, val sub: String?, val tone: Tone = Tone.OK, val go: (() -> Unit)? = null, val say: String? = null)
/** The day as a line from the front door to the last station. The gold light on it is now. */
@Composable private fun DayLine(l: List<Point>, now: Instant) { val p = LocalPal.current; val still = LocalStill.current; val glow = if (still) null else rememberInfiniteTransition(label = "now").animateFloat(.45f, .95f, infiniteRepeatable(tween(1200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "now")
    Column(Modifier.fillMaxWidth().padding(top = 2.dp)) { l.forEachIndexed { i, s -> val last = i == l.lastIndex; val next = l.drop(i + 1).firstOrNull { it.at != null }; val past = (s.at ?: next?.at)?.let { !now.isBefore(it) } ?: false; val here = s.at != null && past && next != null && now.isBefore(next.at); val first = i == 0 && s.at != null && !past
        val part = if (here) ((now.epochSecond - s.at!!.epochSecond).toFloat() / (next!!.at!!.epochSecond - s.at.epochSecond).coerceAtLeast(1)).coerceIn(0f, 1f) else 0f; val c = p.of(s.tone).let { if (s.tone == Tone.OK) p.act else it }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).then(if (s.go != null) Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClickLabel = s.say, onClick = s.go) else Modifier)) {
            Txt(s.at?.let { hm(it) } ?: "", Modifier.widthIn(min = 54.dp).padding(top = 9.dp), 17.5f, 700, if (past) p.dim else p.ink, tab = true)
            Box(Modifier.width(26.dp).fillMaxHeight().drawBehind { val x = size.width / 2; val y = 20.dp.toPx(); val w = 2.5.dp.toPx(); val end = size.height + y
                if (!last) { if (s.at == null || next?.at == null || past && !here) drawLine(if (past) p.act else p.line, Offset(x, y), Offset(x, end), w) else { drawLine(p.line, Offset(x, y), Offset(x, end), w); if (here) drawLine(p.act, Offset(x, y), Offset(x, y + (end - y) * part), w) } }
                drawCircle(p.bg, 8.dp.toPx(), Offset(x, y)); if (past || s.at == null) drawCircle(c, (if (s.at == null) 3.5.dp else 5.5.dp).toPx(), Offset(x, y)) else drawCircle(c, 5.5.dp.toPx(), Offset(x, y), style = Stroke(2.5.dp.toPx()))
                if (here || first) { val q = Offset(x, if (here) y + (end - y) * part else y); val r = 13.dp.toPx(); drawCircle(Brush.radialGradient(listOf(Gold.copy(alpha = glow?.value ?: .75f), Gold.copy(alpha = 0f)), q, r), r, q); drawCircle(Gold, 4.dp.toPx(), q) } })
            Column(Modifier.weight(1f).padding(start = 4.dp, top = 8.dp, bottom = 14.dp)) { Txt(s.title, size = 17f, w = 600, lh = 1.18f, c = if (s.tone == Tone.BAD) p.bad else p.ink); if (!s.sub.isNullOrEmpty()) Dim(s.sub) }; if (s.go != null) Box(Modifier.padding(top = 11.dp)) { Icon(Ic.GO, size = 16.dp, c = p.dim) } } } } }
/** One way to the station. The chosen one decides when to leave. */
@Composable private fun WayRow(w: Way, go: Instant?, on: Boolean, last: Boolean, pick: () -> Unit) { val p = LocalPal.current; val f = feel(); val src = remember { MutableInteractionSource() }; val icon = when (w.by) { By.ROAD -> Ic.CAR; By.METRO -> Ic.CITY; By.LOCAL -> Ic.COACH; By.WALK -> Ic.WALK }
    Row(Modifier.fillMaxWidth().background(if (on) p.act.copy(alpha = .10f) else Color.Transparent).selectable(on, src, LocalIndication.current, role = Role.RadioButton) { f.tick(); pick() }.drawBehind { if (!last) drawLine(p.line, Offset(62.dp.toPx(), size.height), Offset(size.width, size.height), 1.dp.toPx()) }.heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Tile(icon, if (on) p.act else p.dim)
        Column(Modifier.weight(1f)) { Txt(Ahead.span(w.min) + " " + Ahead.name(w.by), size = 17f, w = 700, lh = 1.18f)
            Dim(when { w.on != null -> t("${w.on!!.label} to ${w.off!!.label}, about ${Ahead.span(w.ride)} on the train. Estimate.", "${w.on!!.label} முதல் ${w.off!!.label}, ரயிலில் சுமார் ${Ahead.span(w.ride)}. மதிப்பீடு."); w.live -> Ahead.dist(w.km) + "." + (w.more?.let { m -> " " + if (m >= 5) t("${Ahead.span(m)} more than usual.", "வழக்கத்தை விட ${Ahead.span(m)} அதிகம்.") else t("Traffic as usual.", "வழக்கமான போக்குவரத்து.") } ?: ""); else -> Ahead.dist(w.km) + ". " + t("Estimate.", "மதிப்பீடு.") }) }
        if (go != null) Column(horizontalAlignment = Alignment.End) { Dim(t("leave", "புறப்பாடு"), size = 13f); Txt(hm(go), size = 17f, w = 700, c = if (on) p.act else p.ink, tab = true) } } }
/** Words that open a page outside the app. */
@Composable private fun Out(text: String, open: () -> Unit) = Row(Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = open).heightIn(min = 48.dp).padding(vertical = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { val p = LocalPal.current; Txt(text, Modifier.weight(1f, false), 14.5f, 600, p.act); Icon(Ic.OUT, size = 15.dp, c = p.act) }
private fun cue(w: Tell) = when (w) { Tell.TWO -> t("Two days before", "இரண்டு நாள் முன்"); Tell.ONE -> t("The evening before", "முந்தைய மாலை"); Tell.TODAY -> t("On the morning of the day", "பயண நாள் காலை"); Tell.TATKAL -> t("Before Tatkal opens, as you are on the waiting list", "தத்கால் திறக்கும் முன்; நீங்கள் காத்திருப்பில் உள்ளீர்கள்"); Tell.CHART -> t("When the chart should be out", "அட்டவணை வரும் நேரம்"); Tell.READY -> t("To get ready", "தயாராக"); Tell.GO -> t("When it is time to leave", "புறப்படும் நேரம்"); Tell.WAKE -> t("To set the alarm for your stop", "இறங்கும் நிலையத்துக்கு அலாரம் வைக்க"); else -> "" }

/** The day of a journey, thought through: which station, when to leave, how to get there, what to take, and what can go wrong. */
@SuppressLint("MissingPermission") @Composable fun PlanBody(ui: Ui, pg: Page) {
    val (v, known) = rememberOutlook(ui, pg.a, true); val set by Repo.settings.collectAsState(); val mem by Repo.memory.collectAsState(); val health by Repo.health.collectAsState(); val on by Repo.online.collectAsState(); val now = ui.now; val act = ui.act; val lm = remember { act.getSystemService(LocationManager::class.java) }
    var may by remember { mutableStateOf(act.has(Manifest.permission.ACCESS_COARSE_LOCATION)) }; LaunchedEffect(now) { may = act.has(Manifest.permission.ACCESS_COARSE_LOCATION) }; val lit = remember(now, may) { androidx.core.location.LocationManagerCompat.isLocationEnabled(lm) }; val o = v?.o; var askedHealth by remember { mutableStateOf(false) }
    DisposableEffect(may) { val ear = Ear { l -> Planner.heard(l)?.let { s -> ui.run { Planner.seen(s) } } }; if (may) { ui.run { Planner.locate(act) }; for (p in runCatching { lm.getProviders(true) }.getOrDefault(emptyList())) if (p != LocationManager.PASSIVE_PROVIDER) runCatching { lm.requestLocationUpdates(p, 15_000, 60f, ear, Looper.getMainLooper()) } }; onDispose { lm.removeUpdates(ear) } }
    LaunchedEffect(v) { Plans.now = v; ui.redraw() }; LaunchedEffect(v?.place != null) { if (v?.place != null) act.dir?.finish("way") }; DisposableEffect(Unit) { onDispose { if (Nav.page.p != P.PLAN) Plans.now = null } }; LaunchedEffect(on) { if (on && health !is Ok && !askedHealth) { askedHealth = true; Repo.checkHealth() } }; LaunchedEffect(o?.train?.no) { o?.train?.no?.let { Repo.schedule(it) } }; Pull { o?.let { Repo.live(it.train.no, it.start) }; Planner.locate(act); Repo.sync(); ui.now = Repo.now() }
    if (v == null || o == null) return Sheet { if (!known) Wait(t("Looking at your day", "உங்கள் நாளைப் பார்க்கிறது")) else { Txt(t("This journey is over, or its ticket was deleted", "இந்தப் பயணம் முடிந்தது அல்லது டிக்கெட் நீக்கப்பட்டது"), size = 20f, w = 700); Btn(t("See your tickets", "டிக்கெட்டுகளைப் பார்"), icon = Ic.TICKET) { go(P.TICKETS) } } }
    val f = v.f.copy(now = now); val s = Ahead.step(o, f, Repo.stations); val go = if (o.hush) null else Ahead.go(o, f); val start = o.start.toString(); val goal = Ahead.goal(o, set.early); val near = go != null && now.isAfter(go.minusSeconds(4 * 3600)); fun keep(g: (Settings) -> Settings) = ui.run { Repo.set(g); Planner.look(act) }
    // An early start. A clock app rings at the next such hour, so it is offered only on the evening and the night before. It is the one thing to do then, so it stands in front.
    val rise = Ahead.rise(o, f)?.takeIf { !o.hush && s in setOf(Step.SOON, Step.LATER, Step.BLIND) && it.isAfter(now) && it.epochSecond - now.epochSecond < 23 * 3600 }; val dirs: @Composable (Modifier, Boolean) -> Unit = { m, quiet -> Btn(t("Directions", "வழி காட்டு"), m, Ic.PIN, alt = quiet, top = 0.dp) { ui.map(o.from.lat, o.from.lon, o.from.name) } }
    val sky2 by produceState<Kept<Sky>?>(null, o.id, on) { val a = o.arrive; val b = o.to; if (a != null && b != null && a.epochSecond - Repo.now().epochSecond in 0..70 * 3600) value = (Repo.sky(b) as? Ok)?.kept }
    Sheet(pin = {
        when (s) {
            Step.OFF, Step.STUCK -> Btn(t("Find another train", "வேறு ரயிலைத் தேடு"), icon = Ic.FIND, top = 0.dp) { go(P.ROUTE, o.from.code, o.to?.code ?: o.train.stops.lastOrNull()?.c ?: "MDU", o.day.toString()) }
            Step.THERE -> Btn(t("Where my coach stops", "என் பெட்டி நிற்கும் இடம்"), icon = Ic.COACH, top = 0.dp) { go(P.PLATFORM, o.from.code, o.train.no, start) }
            Step.GONE -> Btn(t("See where the train is", "ரயில் எங்கே என்று பார்"), icon = Ic.PIN, top = 0.dp) { go(P.TRAIN, o.train.no, start) }
            else -> { val way: @Composable (Modifier) -> Unit = { m -> dirs(m, false) }
                if (rise != null) Btn(t("Set an alarm for ${hm(rise)}", "${hm(rise)}-க்கு அலாரம் வை"), icon = Ic.ALARM, top = 0.dp) { ui.clock(rise, t("Get up for ${o.train.name}", "${o.train.name}-க்கு எழுந்திருங்கள்")) } else if (near && s != Step.WRONG && s != Step.RIDING) Two(way) { m -> val left = s == Step.LEFT || Planner.isLeft(o.id); Btn(if (left) t("Not yet", "இன்னும் இல்லை") else t("I'm on my way", "புறப்பட்டேன்"), m, if (left) Ic.X else Ic.CHECK, alt = true, top = 0.dp) { ui.run { Planner.left(act, o.id, !left); ui.now = Repo.now() } } } else way(Modifier) }
        }
    }) {
        // What cannot wait
        if (s == Step.OFF) Note(t("The railway has cancelled ${o.train.name} for this day, or it does not come to ${o.from.label}. The refund rules are on IRCTC.", "இந்த நாளில் ${o.train.name} ரத்து, அல்லது ${o.from.label} வராது. பணம் திரும்பப் பெறும் விதிகள் IRCTC-யில் உள்ளன."), Tone.BAD, t("Do not go to the station", "நிலையத்துக்குச் செல்ல வேண்டாம்")) { go(P.TRAIN, o.train.no, start) }
        if (s == Step.STUCK) Note(Ahead.status(o), Tone.BAD, t("You have no seat", "உங்களுக்கு இடம் இல்லை"))
        if (s == Step.RISK && f.spot != null) { val l = Ahead.later(o, f.spot!!, now, Repo.stations); Note((if (l.isEmpty()) t("Ask 139 what is still possible, or look for a later train.", "இனி என்ன செய்யலாம் என 139-இல் கேட்கவும், அல்லது பின்னர் வரும் ரயிலைத் தேடவும்.") else l.joinToString(" ") { t("You could still catch it at ${it.at.label}: it is due there at ${hm(it.train)}, and you could be there around ${hm(it.you)}.", "${it.at.label}-இல் ஏறலாம்: அங்கு ரயில் ${hm(it.train)}, நீங்கள் சுமார் ${hm(it.you)}.") } + " " + Ahead.moveRule()), Tone.BAD, t("You may miss it at ${o.from.label}", "${o.from.label}-இல் தவறவிடலாம்")) }
        o.tickets.firstNotNullOfOrNull { Ahead.differs(it, o.train) }?.let { (a, b) -> if (s != Step.GONE) Note(Ahead.times(o, a, b), Tone.LATE, t("Two different times", "இரண்டு வேறு நேரங்கள்")) }
        f.link?.takeIf { it.tight && s != Step.GONE }?.let { Note(Ahead.change(it), Tone.LATE, t("Little time to change", "மாற நேரம் குறைவு")) }
        // The day
        val lates = Ahead.counts(o.late, o.sure) * 60L; val alarm = f.alarm
        if (s != Step.OFF && s != Step.STUCK) DayLine(listOfNotNull(
            f.link?.a?.let { a -> Point(a.reach, t("Arrive at ${a.to!!.label}", "${a.to!!.label} வருகை"), a.train.name + (if (a.late >= 5) t(", ${Ahead.span(a.late)} late", ", ${Ahead.span(a.late)} தாமதம்") else "")) },
            if (go != null && s != Step.GONE && !f.riding) Point(go, if (o.night && go.ist().toLocalDate() != o.day) t("Leave on the evening of ${Ahead.date(go.ist().toLocalDate())}", "${Ahead.date(go.ist().toLocalDate())} மாலையே புறப்படவும்") else t("Leave", "புறப்பாடு"), f.way!!.let { w -> t("About ${Ahead.span(w.min)} ${Ahead.name(w.by)}, and ${Ahead.span(Ahead.spare(w, f.rain))} in reserve", "${Ahead.name(w.by)} சுமார் ${Ahead.span(w.min)}, கையிருப்பு ${Ahead.span(Ahead.spare(w, f.rain))}") }, if (s == Step.NOW || s == Step.RISK) Tone.LATE else Tone.OK) else null,
            f.way?.on?.takeIf { go != null && s != Step.GONE && !f.riding }?.let { Point(null, t("Get on at ${it.label}", "${it.label}-இல் ஏறவும்"), t("Off at ${f.way!!.off!!.label}", "${f.way!!.off!!.label}-இல் இறங்கவும்")) },
            if (o.timed) Point(goal, t("Be at ${o.from.label}", "${o.from.label} சேரவும்"), t("${set.early} min before it leaves", "புறப்பட ${set.early} நிமிடம் முன்") + (if (lates > 0) t(", counted from the late train", ", தாமதத்தைக் கணக்கிட்டு") else "")) else null,
            Point(o.leaves.takeIf { o.timed }, t("${o.train.name} leaves", "${o.train.name} புறப்பாடு"), listOfNotNull(if (o.late <= 0) null else if (o.sure) t("${Ahead.span(o.late)} late", "${Ahead.span(o.late)} தாமதம்") else t("reported ${Ahead.span(o.late)} late, by the timetable ${hm(o.due)}", "${Ahead.span(o.late)} தாமதம் எனத் தகவல், அட்டவணை ${hm(o.due)}"), f.platform?.trimEnd('.') ?: t("Platform not known yet", "நடைமேடை இன்னும் தெரியவில்லை"), o.ticket.seat?.let { t("coach ${it.coach}", "பெட்டி ${it.coach}") }).joinToString(", "), if (o.late > 0) Tone.LATE else Tone.OK, { go(P.PLATFORM, o.from.code, o.train.no, start) }, t("See the platform", "நடைமேடையைப் பார்")),
            o.reach?.let { a -> Point(a, t("Arrive at ${o.to?.label}", "${o.to?.label} வருகை"), (if (a.ist().toLocalDate() != o.day) Ahead.date(a.ist().toLocalDate()) + ". " else "") + if (alarm) t("Your alarm is set.", "அலாரம் வைக்கப்பட்டது.") else t("Tap to be woken before it.", "வருமுன் எழுப்பத் தட்டவும்."), Tone.OK, { if (alarm) go(P.ALARM, o.train.no, start, o.to?.code) else wake(ui, o.ticket) }, t("Open the alarm", "அலாரத்தைத் திற")) }), now)
        // The way
        if (s !in setOf(Step.OFF, Step.STUCK, Step.GONE, Step.THERE) && o.timed && !o.hush) {
            Sec(t("Getting there", "செல்லும் வழி"))
            if (v.ways.isNotEmpty() && v.ways[0].km <= Ahead.FAR) { Group { v.ways.forEachIndexed { i, w -> WayRow(w, Ahead.go(o, f.copy(way = w)), w.by == f.way?.by, i == v.ways.lastIndex) { keep { it.copy(by = w.by) } } } }
                if (v.ways.any { it.live }) Out(t("Live traffic © TomTom, ", "நேரலைப் போக்குவரத்து © TomTom, ") + Age.text(v.measured, now)) { ui.web("https://www.tomtom.com/en-gb/legal/third-party-product-terms/") } else Dim(t("Worked out from the usual speed of the roads at that hour. Look at your maps app before you leave.", "அந்த நேரத்தின் வழக்கமான வேகத்தின்படி. புறப்படும் முன் வரைபட ஆப்பைப் பார்க்கவும்."), size = 14f) }
            if (rise != null) dirs(Modifier, true)
            if (!may) { Txt(t("Where will you start from?", "எங்கிருந்து புறப்படுவீர்கள்?"), size = 18f, w = 700); Dim(t("With your location Railcomet tells you when to leave, and warns you at the wrong station.", "இருப்பிடம் தெரிந்தால் எப்போது புறப்படுவது என்று Railcomet சொல்லும்; தவறான நிலையத்தில் எச்சரிக்கும்.")); Btn(t("Use my location", "என் இருப்பிடத்தைப் பயன்படுத்து"), icon = Ic.PIN) { act.need(Need.PLACE.asks) { may = act.has(Manifest.permission.ACCESS_COARSE_LOCATION); if (!may) ui.toast(t("Without it, the page shows when to be there.", "இது இல்லாமல் சேர வேண்டிய நேரம் மட்டும் காட்டப்படும்.")) } } }
            else if (!lit) Note(t("Switch it on and come back.", "இயக்கிவிட்டுத் திரும்பி வரவும்."), Tone.LATE, t("Location is off on this phone", "மொபைலில் இருப்பிடம் அணைந்துள்ளது")) { runCatching { act.startActivity(Intent(ACTION_LOCATION_SOURCE_SETTINGS)) } } else if (v.place == null) Wait(t("Finding where you are", "உங்கள் இடத்தைக் கண்டறிகிறது"))
            // The traffic is asked for only when the server can answer, and only once.
            val can = (health as? Ok)?.kept?.data?.sources?.any { it.id == "tomtom" && it.state != "not_configured" } == true
            if (can && set.traffic == null && may) Card { Txt(t("Use live traffic?", "நேரலைப் போக்குவரத்தைப் பயன்படுத்தலாமா?"), size = 18f, w = 700); Dim(t("When a way is worked out, your place, rounded to about 100 m, goes through Railcomet's server to TomTom. Neither your name nor your ticket goes with it, and the server keeps nothing.", "வழியைக் கணக்கிடும்போது, சுமார் 100 மீட்டருக்குச் சுருக்கிய உங்கள் இடம் Railcomet சர்வர் வழியாக TomTom-க்குச் செல்லும். பெயரோ டிக்கெட்டோ செல்லாது; சர்வர் எதையும் வைத்திருக்காது."), Modifier.padding(top = 4.dp)); Two({ m -> Btn(t("Use it", "பயன்படுத்து"), m, Ic.CAR) { keep { it.copy(traffic = true) } } }) { m -> Btn(t("No, thanks", "வேண்டாம்"), m, alt = true) { keep { it.copy(traffic = false) } } } }
            val spot = f.spot?.takeIf { f.from == null }; val home = set.home
            if (home != null || spot != null) Line(Ic.HOME, t("Where you usually start", "வழக்கமாகப் புறப்படும் இடம்"), if (home != null) t("Saved on this phone. Reminders use it when they cannot see where you are.", "இந்த மொபைலில் உள்ளது. உங்கள் இடம் தெரியாதபோது நினைவூட்டல்கள் இதைப் பயன்படுத்தும்.") else t("Save this place, so that reminders know the way even when they cannot see where you are.", "இந்த இடத்தைச் சேமித்தால், உங்கள் இடம் தெரியாதபோதும் நினைவூட்டல்களுக்கு வழி தெரியும்."), onClick = if (home == null && spot != null) { { keep { it.copy(home = spot) }; ui.done(t("Saved on this phone", "இந்த மொபைலில் சேமிக்கப்பட்டது")) } } else null) { if (home != null) IconPlain(Ic.X, t("Forget this place", "இந்த இடத்தை மற")) { keep { it.copy(home = null) } } else Icon(Ic.PLUS, c = LocalPal.current.act) }
            if (may && set.ahead && Need.ALWAYS.fits(act) && !Need.ALWAYS.have(act)) Line(Need.ALWAYS.icon, t("Watch the clock while Railcomet is closed", "Railcomet மூடியிருக்கும்போதும் நேரத்தைக் கவனி"), Need.ALWAYS.why, onClick = { act.allow(Need.ALWAYS) }) { Icon(Ic.GO, size = 16.dp, c = LocalPal.current.dim) }
            Lab(t("Be at the station this long before", "நிலையத்தில் இருக்க வேண்டிய நேரம்")); Chips(listOf(15, 30, 45, 60).map { it to t("$it min", "$it நிமிடம்") }, set.early, label = t("Minutes before the train", "ரயிலுக்கு முன் நிமிடங்கள்")) { m -> keep { it.copy(early = m) } }
        }
        // The weather
        val there = v.sky?.data?.let { k -> val at = if (go != null && now.isBefore(go)) go else maxOf(now, minOf(goal, o.leaves)); k.temp(at)?.let { d -> Triple(o.from.label, at, d to k.rain(at)) } }; val end = sky2?.data?.let { k -> o.arrive?.let { a -> k.temp(a)?.let { d -> Triple(o.to!!.label, a, d to k.rain(a)) } } }
        if ((there != null || end != null) && s !in setOf(Step.OFF, Step.STUCK)) { Sec(t("Weather", "வானிலை")); val l = listOfNotNull(there?.takeIf { s != Step.GONE }, end); l.forEachIndexed { i, (n, at, k) -> val wet = (k.second ?: 0) >= 50; Line(if (wet) Ic.RAIN else Ic.SUN, "$n, ${hm(at)}", "${k.first}°. " + (k.second?.let { r -> if (wet) t("Rain is likely, $r%", "மழை வரலாம், $r%") else t("Rain is unlikely, $r%", "மழை வாய்ப்பு குறைவு, $r%") } ?: ""), last = i == l.lastIndex) }; Out(t("Weather data by Open-Meteo.com, ", "வானிலைத் தரவு: Open-Meteo.com, ") + Age.text((v.sky ?: sky2)?.time, now)) { ui.web("https://open-meteo.com/") } }
        // The chart
        if (o.open && s != Step.OFF && s != Step.GONE) { Sec(t("Your place on the train", "ரயிலில் உங்கள் இடம்")); Txt(Ahead.status(o), size = 17f, w = 600); Ahead.chart(o.train, o.start)?.let { c -> Dim(if (now.isBefore(c)) t("The chart should come around ${hm(c)} on ${Ahead.date(c.ist().toLocalDate())}.", "அட்டவணை ${Ahead.date(c.ist().toLocalDate())} சுமார் ${hm(c)}-க்கு வரலாம்.") else t("The chart should be out by now.", "அட்டவணை இப்போது வந்திருக்கும்.")) }
            if (o.tickets.any { it.pnr != null }) Toggle(Ic.SYNC, t("Check the PNR when the chart is out", "அட்டவணை வந்ததும் PNR-ஐச் சரிபார்"), t("The PNR then goes through Railcomet's server to irctc.dev, a third party, three times at most.", "அப்போது PNR, Railcomet சர்வர் வழியாக irctc.dev-க்குச் (மூன்றாம் தரப்பு) செல்லும்; அதிகபட்சம் மூன்று முறை."), set.chart == true, true) { on1 -> keep { it.copy(chart = on1) } } }
        // What to take
        if (s !in setOf(Step.OFF, Step.STUCK, Step.GONE) && !o.hush) { val wet = ((there?.third?.second ?: 0) >= 50) || ((end?.third?.second ?: 0) >= 50); val night = o.arrive != null && (o.arrive!!.ist().toLocalDate() != o.day || o.night)
            val l = listOfNotNull("id" to t("Original ID card", "அசல் அடையாள அட்டை"), "phone" to t("Charger", "சார்ஜர்"), "water" to t("Water", "தண்ணீர்"), "pills" to t("Medicines", "மருந்துகள்"), if (night && o.ticket.cls in setOf("SL", "2S", "GN")) "sheet" to t("Sheet and pillow", "போர்வை, தலையணை") else null, if (wet) "rain" to t("Umbrella", "குடை") else null); val k = { x: String -> "${o.id}|$x" }; val done = l.count { k(it.first) in mem.packed }; val fl = feel()
            Sec(t("What to take", "எடுத்துச் செல்ல வேண்டியவை"), action = if (done == 0) null else t("$done of ${l.size}", "$done/${l.size}")); FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) { for ((x, w) in l) { val got = k(x) in mem.packed; Pick(w, if (got) Ic.CHECK else Ic.PLUS, got, if (got) t("$w, packed", "$w, எடுத்தாயிற்று") else t("$w, not packed yet", "$w, இன்னும் எடுக்கவில்லை")) { fl.turn(!got); ui.run { Repo.remember { m -> m.copy(packed = (if (got) m.packed - k(x) else m.packed + k(x)).let { q -> if (q.size > 60) q.drop(q.size - 60).toSet() else q }) } } } } }
            Dim(t("One person on the ticket has to show an original ID card on the train. The ticket itself is in Railcomet, also without internet.", "டிக்கெட்டில் உள்ள ஒருவர் ரயிலில் அசல் அடையாள அட்டையைக் காட்ட வேண்டும். டிக்கெட் இணையம் இல்லாமலும் Railcomet-இல் உள்ளது."), Modifier.padding(top = 8.dp), 14f) }
        // What will be said
        if (s != Step.GONE) { val l = Ahead.upcoming(o, f.copy(quiet = set.quiet)); Sec(t("Reminders for this journey", "இந்தப் பயணத்தின் நினைவூட்டல்கள்"), action = t("Settings", "அமைப்புகள்"), onAction = { go(P.SETTINGS) }); if (!set.ahead) { Dim(t("They are switched off.", "அவை அணைக்கப்பட்டுள்ளன.")); Btn(t("Switch reminders on", "நினைவூட்டல்களை இயக்கு"), icon = Ic.BELL, alt = true) { keep { it.copy(ahead = true) } } }
            if (set.ahead) Toggle(Ic.BELL, t("Remind me about this journey", "இந்தப் பயணத்தை எனக்கு நினைவூட்டு"), t("Switch it off if somebody else travels with this ticket. Changes to the train still reach you.", "இந்த டிக்கெட்டில் வேறொருவர் பயணித்தால் அணைக்கவும். ரயில் மாற்றங்கள் தொடர்ந்து வரும்."), !o.hush, true) { yes -> ui.run { Planner.hush(act, o.id, !yes) } }
            if (!set.ahead || o.hush) Unit else if (l.isEmpty()) Dim(t("Nothing more is due. Changes to your train still reach you.", "இனி எதுவும் இல்லை. ரயில் மாற்றங்கள் தொடர்ந்து வரும்."))
            else l.forEachIndexed { i, (w, at) -> Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), Arrangement.spacedBy(12.dp)) { Txt(Ahead.date(at.ist().toLocalDate()) + ", " + hm(at), Modifier.widthIn(min = 118.dp), 15.5f, 600, tab = true); Dim(cue(w), Modifier.weight(1f), 15.5f) } } }
        val tell: @Composable (Modifier) -> Unit = { m -> Btn(t("Tell the family", "குடும்பத்துக்குச் சொல்"), m, Ic.SHARE, alt = true) { ui.share(Ahead.share(o, ui.open)) } }
        if (!o.timed || s == Step.GONE || s == Step.OFF) tell(Modifier) else Two(tell) { m -> Btn(t("Add to calendar", "நாட்காட்டியில் சேர்"), m, Ic.CLOCK, alt = true) { ui.calendar(t("Train: ${o.train.name}", "ரயில்: ${o.train.name}"), o.from.name, o.leaves, o.reach, Ahead.share(o, false)) } }
    }
}

/** One line about leaving in time, for the pages that are about something else. */
@Composable fun PlanLine(ui: Ui, id: String?, m: Modifier = Modifier) { val (v, _) = rememberOutlook(ui, id, false); if (v == null || v.o.hush) return; val o = v.o; val f = v.f.copy(now = ui.now); val s = Ahead.step(o, f, Repo.stations); if (s == Step.GONE || s == Step.STUCK || s == Step.OFF) return; val p = LocalPal.current; val go = Ahead.go(o, f); val x = Ahead.mixedUp(o, Repo.stations)
    val (tone, head) = when (s) { Step.THERE -> Tone.OK to t("You are at ${o.from.label}", "${o.from.label} வந்துவிட்டீர்கள்"); Step.WRONG -> Tone.BAD to t("Wrong station. Go to ${o.from.label}", "தவறான நிலையம். ${o.from.label} செல்லவும்"); Step.RISK -> Tone.BAD to t("You may miss it", "தவறவிடலாம்"); Step.NOW -> Tone.LATE to t("Leave now for ${o.from.label}", "${o.from.label} நோக்கி இப்போதே புறப்படவும்"); Step.LEFT -> Tone.OK to t("On your way to ${o.from.label}", "${o.from.label} செல்லும் வழியில்"); Step.SOON -> Tone.OK to t("Leave by ${hm(go!!)} for ${o.from.label}", "${hm(go!!)}-க்குள் ${o.from.label} நோக்கிப் புறப்படவும்"); else -> Tone.OK to t("Go to ${o.from.label}", "${o.from.label} செல்லவும்") }
    val sub = when { s == Step.WRONG || s == Step.RISK -> t("Tap to see what you can do", "என்ன செய்யலாம் என்று பார்க்கத் தட்டவும்"); s == Step.THERE -> f.platform ?: t("Platform not known yet", "நடைமேடை இன்னும் தெரியவில்லை"); (s == Step.NOW || s == Step.SOON || s == Step.LEFT) && f.way != null -> t("About ${Ahead.span(f.way!!.min)} ${Ahead.name(f.way!!.by)}", "${Ahead.name(f.way!!.by)} சுமார் ${Ahead.span(f.way!!.min)}"); else -> t("When to leave, and what to take", "எப்போது புறப்படுவது, எதை எடுப்பது") }; val c = p.of(tone).let { if (tone == Tone.OK) p.act else it }
    Row(m.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.copy(alpha = .12f)).clickable(role = Role.Button) { go(P.PLAN, o.id) }.heightIn(min = 60.dp).padding(12.dp, 9.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Icon(when (s) { Step.THERE -> Ic.CHECK; Step.WRONG, Step.RISK -> Ic.WARN; else -> Ic.CAR }, size = 24.dp, c = c, w = 2.2f); Column(Modifier.weight(1f)) { Txt(head, size = 16.5f, w = 700, c = if (tone == Tone.OK) p.ink else c, lh = 1.18f); Dim(listOfNotNull(x?.takeIf { s != Step.WRONG && s != Step.THERE }?.let { t("Not ${it.label}", "${it.label} அல்ல") }, sub).joinToString(". "), size = 14.5f) }; Icon(Ic.GO, size = 16.dp, c = p.dim) } }
