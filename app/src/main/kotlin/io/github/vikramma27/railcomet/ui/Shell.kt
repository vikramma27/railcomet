package io.github.vikramma27.railcomet.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.vikramma27.railcomet.data.Repo
import io.github.vikramma27.railcomet.gl.Stage
import io.github.vikramma27.railcomet.trip.RingService
import kotlinx.coroutines.delay
import railcomet.core.*

val Ease = CubicBezierEasing(.2f, .85f, .25f, 1f)
private fun Modifier.glass(r: Int) = clip(RoundedCornerShape(r.dp)).background(Glass).border(1.dp, GlassLine, RoundedCornerShape(r.dp))
@Composable fun IconBtn(i: Ic, label: String, m: Modifier = Modifier, onClick: () -> Unit) = Box(m.size(48.dp).glass(24).clickable(role = Role.Button, onClickLabel = label, onClick = onClick).semantics { contentDescription = label }, Alignment.Center) { Icon(i, c = Color.White) }
/** The top of a deeper screen: back, its name, and up to two buttons. */
@Composable fun NavHead(title: String, sub: String? = null, vararg acts: @Composable () -> Unit) { Column { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { IconBtn(Ic.BACK, t("Back", "பின்செல்")) { Nav.back() }; Txt(title, Modifier.weight(1f).padding(horizontal = 6.dp).semantics { heading() }, 23f, 700, Color.White, true, 2, lh = 1.05f, shadow = true); acts.forEach { it() } }; if (sub != null) Txt(sub, Modifier.padding(start = 6.dp, end = 6.dp, top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, 15.5f, 500, Color.White, shadow = true) } }
@Composable fun BigHead(title: String, sub: String?) { Txt(title, Modifier.padding(start = 6.dp, end = 6.dp, top = 12.dp).semantics { heading(); liveRegion = LiveRegionMode.Polite }, 32f, 700, Color.White, true, 3, lh = 1.03f, shadow = true); if (sub != null) Txt(sub, Modifier.padding(start = 6.dp, end = 6.dp, top = 5.dp), 15.5f, 500, Color.White, shadow = true, max = 3) }

/** The body of a panel that is short enough to lay out at once. */
@Composable fun Sheet(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 118.dp + WindowInsets.ime.asPaddingValues().calculateBottomPadding()), content = content)

/** Shown only when the key to the saved data takes long. The language is not known yet, so it says both. */
@Composable fun Stuck() { val on by Repo.stuck.collectAsState(); if (on) Column(Modifier.fillMaxSize().background(Color(0xff0c1a30)).padding(28.dp), Arrangement.Center) { for (x in listOf("Android has not opened your saved data yet. If this stays, restart the phone. Nothing has been deleted.", "சேமித்த தரவை Android இன்னும் திறக்கவில்லை. இது நீடித்தால் மொபைலை மறுதொடக்கம் செய்யவும். எதுவும் நீக்கப்படவில்லை.")) androidx.compose.foundation.text.BasicText(x, Modifier.padding(vertical = 10.dp), androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 18.sp)) } }
@Composable fun Shell(ui: Ui, stage: Stage?, dir: Director?) {
    val set by Repo.settings.collectAsState(); val min = ui.now.ist().let { it.hour * 60 + it.minute }; val day = when (set.theme) { "day" -> true; "night" -> false; else -> min in 370..1019 }; val still = ui.still; val ring by RingService.ringing.collectAsState()
    val page = Nav.page; var shown by remember { mutableStateOf(page) }; val out = remember { Animatable(0f) }; val holder = rememberSaveableStateHolder(); val D = LocalDensity.current; var focus by remember { mutableStateOf<String?>(null) }
    val held = androidx.compose.ui.platform.LocalFocusManager.current; val view = androidx.compose.ui.platform.LocalView.current
    // A keyboard that is still opening ignores being closed, so it is asked again, unless someone has tapped a new field by then.
    LaunchedEffect(shown) { if (shown.p != P.SEARCH) { held.clearFocus(true); val m = view.context.getSystemService(android.view.inputmethod.InputMethodManager::class.java); for (wait in listOf(0L, 300L, 700L, 1500L, 2000L)) { delay(wait); if (!m.isAcceptingText) m.hideSoftInputFromWindow(view.windowToken, 0) } } }
    LaunchedEffect(page) { if (shown != page) { ui.big = false; focus = null; if (still) shown = page else { out.animateTo(1f, tween(260, easing = FastOutLinearInEasing)); if (shown.p.world != page.p.world) delay(420); shown = page; out.animateTo(0f, tween(550, easing = Ease)) } } else if (out.value != 0f) out.animateTo(0f, tween(300)) }
    BackHandler(enabled = ring != null || ui.moment != null || ui.big || Nav.stack.size > 1) { when { ring != null -> {}; ui.moment != null -> ui.moment = null; ui.big -> ui.big = false; else -> Nav.back() } }
    CompositionLocalProvider(LocalPal provides if (day) Day else Night) {
        BoxWithConstraints(Modifier.fillMaxSize().background(if (stage == null) Color(0xff0a1426) else Color(0xff070d18))) {
            val W = maxWidth; val H = maxHeight; val p = LocalPal.current; val bars = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal).asPaddingValues(); val foot = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(); val tabH = 68.dp + foot + (if (D.fontScale > 1.3f) 14.dp else 0.dp)
            var headH by remember { mutableStateOf(0.dp) }; val headTop = bars.calculateTopPadding() + 8.dp; val floor = headTop + headH + 62.dp; val cin = ui.moment != null || ring != null
            val rest = max(H * shown.p.top, min(floor, H * .62f)); val top by animateDpAsState(if (ui.big || (shown.p == P.SEARCH && WindowInsets.ime.getBottom(D) > 0)) headTop + min(headH, H * .3f) + 10.dp else rest, tween(if (still) 0 else 500, easing = Ease), label = "sheet"); val gone by animateFloatAsState(if (cin) 1f else 0f, tween(if (still) 0 else 400, easing = Ease), label = "cinema")
            if (stage != null) AndroidView({ (stage.parent as? android.view.ViewGroup)?.removeView(stage); stage }, Modifier.fillMaxSize().pointerInput(Unit) { detectHorizontalDragGestures { c, d -> c.consume(); stage.spin(-d / density * .25f) } })
            else Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xff0a1426), Color(0xff24405f)))))
            // Dark behind the words at the top, so they stay readable over any sky.
            Box(Modifier.fillMaxWidth().height(max(270.dp, headTop + headH + 60.dp)).graphicsLayer { alpha = 1 - gone }.background(Brush.verticalGradient(0f to (if (day) Color(0xf00a3a68) else Color(0xd9050b18)), .58f to (if (day) Color(0xb80a3a68) else Color(0x80050b18)), 1f to Color(0x000a3a68))))
            // Pointing the camera.
            val hi = with(D) { (headTop + headH + 6.dp).toPx() }; val lo = with(D) { (rest - 64.dp).toPx() }; val ver = remember { mutableIntStateOf(0) }; val lives by Repo.lives.collectAsState(); val alerts by Repo.alerts.collectAsState(); val table by Repo.table.collectAsState(); val watches by Repo.watches.collectAsState()
            LaunchedEffect(page, focus, ui.now.epochSecond / 60, lives, alerts, table, watches, Seen.legs.size, Seen.coaches[page.b ?: ""], Nav.coach, ui.open, cin, hi.toInt(), set.theme, ver.intValue, ui.drawn, dir) { if (!cin && dir != null) dir.show(page, hi, lo, focus) }
            LaunchedEffect(ring, dir) { if (ring != null) dir?.ring(Repo.trips.value.firstOrNull { it.id == ring?.trip }) }
            // The head.
            Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = headTop).graphicsLayer { alpha = (1 - out.value) * (1 - gone) }.onSizeChanged { headH = with(D) { it.height.toDp() } }.semantics { isTraversalGroup = true; traversalIndex = 0f }) { if (!cin) Column(Modifier.fillMaxWidth().heightIn(max = H * .5f)) { Head(ui, shown) } }
            // Five steps from the whole state down to a seat.
            val roomy = D.fontScale > if (Lang.tamil) 1.02f else 1.12f; val slide = rememberScrollState(); LaunchedEffect(shown.p.level, roomy, slide.maxValue) { if (roomy && slide.maxValue in 1 until Int.MAX_VALUE) slide.animateScrollTo(slide.maxValue * shown.p.level.coerceAtLeast(0) / 4) }
            if (shown.p.main && !ui.big) Row(Modifier.fillMaxWidth().offset { androidx.compose.ui.unit.IntOffset(0, (top - 50.dp).roundToPx()) }.padding(horizontal = 12.dp).graphicsLayer { alpha = 1 - gone }.clip(RoundedCornerShape(21.dp)).background(Color(0xb8081426)).border(1.dp, Color(0x33ffffff), RoundedCornerShape(21.dp)).semantics { isTraversalGroup = true; traversalIndex = 1f }.then(if (roomy) Modifier.horizontalScroll(slide) else Modifier)) {
                listOf(t("State", "மாநிலம்"), t("Route", "பாதை"), t("Train", "ரயில்"), t("Platform", "நடைமேடை"), t("Seat", "இருக்கை")).forEachIndexed { i, n -> val on = shown.p.level == i; Box((if (roomy) Modifier else Modifier.weight(if (Lang.tamil && i == 3) 1.35f else 1f)).heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp)).background(if (on) Color(0xffffd27a) else Color.Transparent).selectable(on, role = Role.Tab) { dive(i) }.padding(horizontal = if (roomy) 16.dp else 2.dp, vertical = 6.dp), Alignment.Center) { Txt(n, size = if (Lang.tamil) 12.5f else 14.5f, w = 600, c = if (on) GoldInk else Color(0xffdbe6f5), max = 1) } }
            }
            // The panel.
            val shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
            Box(Modifier.fillMaxWidth().offset { androidx.compose.ui.unit.IntOffset(0, top.roundToPx()) }.height(H - top).graphicsLayer { translationY = size.height * 1.05f * maxOf(out.value, gone) }.shadow(18.dp, shape).background(p.bg, shape).clip(shape).semantics { isTraversalGroup = true; traversalIndex = 2f }) {
                var pull by remember { mutableFloatStateOf(0f) }
                Box(Modifier.fillMaxSize().padding(top = 16.dp)) { if (!cin) holder.SaveableStateProvider(shown.toString()) { Body(ui, shown) { focus = it } } }
                Box(Modifier.align(Alignment.TopCenter).size(120.dp, 26.dp).draggable(rememberDraggableState { pull += it }, Orientation.Vertical, onDragStopped = { if (pull < -30) ui.big = true else if (pull > 30) ui.big = false; pull = 0f }).clickable(role = Role.Button, onClickLabel = if (ui.big) t("Make the panel smaller", "பலகையைச் சிறிதாக்கு") else t("Make the panel bigger", "பலகையைப் பெரிதாக்கு")) { ui.big = !ui.big }.semantics { contentDescription = t("Panel size", "பலகை அளவு") }, Alignment.TopCenter) { Box(Modifier.padding(top = 6.dp).size(36.dp, 4.dp).clip(CircleShape).background(p.dim.copy(alpha = .6f))) }
            }
            // The tabs.
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().graphicsLayer { translationY = size.height * 1.1f * gone }.background(p.bg).semantics { isTraversalGroup = true; traversalIndex = 3f }) { Box(Modifier.fillMaxWidth().height(1.dp).background(p.line)); val unread = alerts.count { !it.read }
                Row(Modifier.fillMaxWidth().height(tabH).padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = foot)) { listOf(Triple(P.HOME, Ic.HOME, t("Home", "முகப்பு")), Triple(P.TICKETS, Ic.TICKET, t("Tickets", "டிக்கெட்")), Triple(P.ALERTS, Ic.BELL, t("Alerts", "அறிவிப்பு")), Triple(P.MORE, Ic.MORE, t("More", "மேலும்"))).forEachIndexed { i, (g, ic, n) -> val on = shown.p.tab == i
                    Box(Modifier.weight(1f).fillMaxHeight().selectable(on, role = Role.Tab) { if (page.p.tab == i && page.p != g || page.p.tab != i) { if (g == P.HOME) Nav.go(Page(P.HOME)) else go(g) } }.semantics { if (g == P.ALERTS && unread > 0) stateDescription = t("$unread new", "$unread புதியவை") }, Alignment.Center) { Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) { Box(Modifier.size(56.dp, 30.dp).clip(RoundedCornerShape(15.dp)).background(if (on) p.act.copy(alpha = .26f) else Color.Transparent), Alignment.Center) { Icon(ic, c = if (on) p.ink else p.dim) }; Txt(n, size = if (Lang.tamil) 12.5f else 14f, w = 600, c = if (on) p.ink else p.dim, max = 1, lh = 1.15f) }
                        if (g == P.ALERTS && unread > 0) Box(Modifier.align(Alignment.TopCenter).offset(17.dp, 1.dp).heightIn(min = 19.dp).widthIn(min = 19.dp).clip(CircleShape).background(Color(0xffd92c20)).padding(horizontal = 5.dp), Alignment.Center) { Txt(if (unread > 9) "9+" else "$unread", size = 12.5f, w = 700, c = Color.White) } } } } }
            ui.moment?.let { m -> Full(ui, dir, m) { ver.intValue++ } }; ring?.let { Ringing(ui, it) }
            ui.say?.let { s -> LaunchedEffect(s) { delay(if (s.length > 60) 6000 else 3500); ui.say = null }; Box(Modifier.align(Alignment.BottomCenter).padding(start = 16.dp, end = 16.dp, bottom = tabH + 12.dp).clip(RoundedCornerShape(14.dp)).background(p.ink).clickable { ui.say = null }.padding(16.dp, 13.dp).semantics { liveRegion = LiveRegionMode.Assertive }) { Txt(s, size = 15.5f, w = 600, c = p.bg) } }
        }
    }
}
/** Moves the camera to one of the five levels, keeping the train you were looking at. */
fun dive(i: Int) {
    val m = Repo.mine(); when (i) { 0 -> Nav.go(Page(P.HOME)); 1 -> go(P.ROUTE, Nav.route.first, Nav.route.second)
        2 -> { val n = Nav.train ?: m?.train; if (n != null) go(P.TRAIN, n, if (n == m?.train) m.start.toString() else null) else go(P.SEARCH) }
        3 -> { val n = Nav.train ?: m?.train; go(P.PLATFORM, Nav.station ?: (if (n != null && n == m?.train) m.from else null) ?: Repo.tt.train(n)?.stops?.firstOrNull()?.c ?: Nav.route.first, n) }
        else -> go(P.TICKETS) }
}

/** One full-screen moment: the map plays it first, then the words land. */
@Composable private fun BoxScope.Full(ui: Ui, dir: Director?, m: Moment, done: () -> Unit) {
    var hit by remember(m) { mutableStateOf(false) }; LaunchedEffect(m) { if (dir != null) dir.moment(m) { hit = true } else hit = true }; LaunchedEffect(m) { delay(5000); hit = true }
    if (hit) Words(m.word, Color(0xff000000 or m.color), ui.still) { Txt(m.head, size = 22f, w = 700, c = Color.White, lh = 1.15f); if (m.line.isNotEmpty()) Txt(m.line, Modifier.padding(top = 5.dp), 17f, c = Color(0xffe3ebf7)); Txt(m.source, Modifier.padding(top = 5.dp), 15.5f, c = Color(0xffc4d1e4))
        White(t("See the details", "விவரம் பார்க்க")) { ui.moment = null; m.go?.let { Nav.go(it) }; done() }; White(t("Close", "மூடு"), true) { ui.moment = null; done() } }
}
@Composable private fun BoxScope.Ringing(ui: Ui, r: RingService.Ring) = Words(if (r.test) t("Alarm test", "அலாரம் சோதனை") else t("Wake up", "எழுந்திருங்கள்"), Color(0xffffdf9c), ui.still) {
    if (!r.test) Txt(if (r.km != null) t("${r.to} is ${r.km.toInt()} km away", "${r.to} இன்னும் ${r.km.toInt()} கி.மீ.") else t("${r.to} is near", "${r.to} அருகில்"), size = 22f, w = 700, c = Color.White); val more = listOfNotNull(r.min?.takeIf { it < 600 }?.let { t("About ${it.toInt()} min", "சுமார் ${it.toInt()} நிமிடம்") }, r.coach?.let { t("Coach $it", "பெட்டி $it") }).joinToString(". "); if (more.isNotEmpty()) Txt(more, Modifier.padding(top = 5.dp), 17f, c = Color(0xffe3ebf7)); Txt(r.why, Modifier.padding(top = 5.dp), 15.5f, c = Color(0xffc4d1e4)); White(t("Stop the alarm", "அலாரத்தை நிறுத்து")) { RingService.stop(ui.act) }
}
@Composable private fun White(s: String, alt: Boolean = false, go: () -> Unit) = Box(Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 54.dp).clip(RoundedCornerShape(27.dp)).background(if (alt) Color.Transparent else Color.White).border(2.dp, if (alt) Color(0x8cffffff) else Color.White, RoundedCornerShape(27.dp)).clickable(role = Role.Button, onClick = go).padding(14.dp, 10.dp), Alignment.Center) { Txt(s, size = 17f, w = 700, c = if (alt) Color.White else Color(0xff0b1422)) }
@Composable private fun BoxScope.Words(word: String, c: Color, still: Boolean, rest: @Composable ColumnScope.() -> Unit) {
    val a = remember { Animatable(if (still) 1f else 0f) }; val b = remember { Animatable(if (still) 1f else 0f) }; LaunchedEffect(Unit) { a.animateTo(1f, tween(700, easing = Ease)) }; LaunchedEffect(Unit) { delay(if (still) 0 else 280); b.animateTo(1f, tween(600, easing = Ease)) }
    val foot = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(); val wide = LocalConfiguration.current.screenWidthDp; val longest = word.split(' ').maxOf { it.length }; val size = (wide * 1.55f / maxOf(longest, 4)).coerceIn(38f, 96f) / LocalDensity.current.fontScale.coerceIn(1f, 1.6f)
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x99040912), .2f to Color(0x00040912), .38f to Color(0x00040912), .62f to Color(0xd9040912), 1f to Color(0xff040912))).clickable(enabled = false) {}.verticalScroll(rememberScrollState(), reverseScrolling = true).padding(start = 22.dp, end = 22.dp, bottom = 26.dp + foot, top = 60.dp), Arrangement.Bottom) {
        Txt(word, Modifier.graphicsLayer { alpha = a.value; val k = 1.5f - .5f * a.value; scaleX = k; scaleY = k; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 1f) }.semantics { heading(); liveRegion = LiveRegionMode.Assertive }, size, 800, c, true, lh = .92f); Spacer(Modifier.height(12.dp)); Column(Modifier.graphicsLayer { alpha = b.value; translationY = (1 - b.value) * 22.dp.toPx() }, content = rest)
    }
}
