package io.github.vikramma27.railcomet.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.vikramma27.railcomet.data.Repo
import io.github.vikramma27.railcomet.gl.Stage
import io.github.vikramma27.railcomet.trip.Journeys
import io.github.vikramma27.railcomet.trip.RingService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import railcomet.core.*
import kotlin.math.abs
import kotlin.math.roundToInt

val Ease = CubicBezierEasing(.2f, .85f, .25f, 1f)
private fun Modifier.glass(r: Int) = clip(RoundedCornerShape(r.dp)).background(Glass).border(1.dp, GlassLine, RoundedCornerShape(r.dp))
@Composable fun IconBtn(i: Ic, label: String, m: Modifier = Modifier, onClick: () -> Unit) { val src = remember { MutableInteractionSource() }; Box(m.give(src, .92f).size(48.dp).glass(24).clickable(src, LocalIndication.current, role = Role.Button, onClickLabel = label, onClick = onClick).semantics { contentDescription = label }, Alignment.Center) { Icon(i, c = Color.White) } }
/** The top of a deeper screen: back, its name, and up to two buttons. */
@Composable fun NavHead(title: String, sub: String? = null, vararg acts: @Composable () -> Unit) { val hop = LocalHop.current; Column { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { IconBtn(Ic.BACK, t("Back", "பின்செல்")) { Nav.back() }; Txt(title, Modifier.weight(1f).padding(horizontal = 6.dp).graphicsLayer { alpha = if (hop() == title) 0f else 1f }.semantics { heading() }, 23f, 700, Color.White, true, 2, lh = 1.05f, shadow = true); acts.forEach { it() } }; if (sub != null) Txt(sub, Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, 15.5f, 500, Color.White, shadow = true) } }
@Composable fun BigHead(title: String, sub: String?) { Txt(title, Modifier.padding(top = 12.dp).semantics { heading(); liveRegion = LiveRegionMode.Polite }, 32f, 700, Color.White, true, 3, lh = 1.03f, shadow = true); if (sub != null) Txt(sub, Modifier.padding(top = 5.dp), 15.5f, 500, Color.White, shadow = true, max = 3) }
/** The name that is on its way to the head right now, which the head leaves out until it has arrived. */
val LocalHop = staticCompositionLocalOf<() -> String?> { { null } }

/** What a page tells the panel it lies on: how tall it is, whose state it shows, whether a button is pinned to its foot, and what pulling it down asks for. */
class Room(last: Float = Float.MAX_VALUE) { var need by mutableFloatStateOf(last); /** True once the page has laid itself out. */ var laid by mutableStateOf(false); /** Where its parts begin and end, and how much of the foot is covered, so that the panel does not come to rest across a button. */ var parts by mutableStateOf(listOf<IntRange>()); var foot by mutableIntStateOf(0); var tone by mutableStateOf<Tone?>(null); var pin by mutableStateOf(false); var hold = false; var refresh: (suspend () -> Unit)? by mutableStateOf(null) }
val LocalRoom = staticCompositionLocalOf { Room() }
/** Lets the page be pulled down to ask again. */
@Composable fun Pull(f: suspend () -> Unit) { val r = LocalRoom.current; val g by rememberUpdatedState(f); DisposableEffect(r) { r.refresh = { g() }; onDispose { r.refresh = null } } }
/** Gives the edge of the panel the colour of the train the page is about. */
@Composable fun Lit(x: Tone?) { val r = LocalRoom.current; SideEffect { r.tone = x } }

/** The body of a panel that is short enough to lay out at once. Its parts come in one after another. [pin] stays at the foot while the rest scrolls. */
@Composable fun Sheet(pin: (@Composable () -> Unit)? = null, content: @Composable () -> Unit) { val by = LocalCredit.current; val whole: @Composable () -> Unit = if (by == null) content else { { LokoBy(by); content() } }; val room = LocalRoom.current; val k = rememberRise(); val D = LocalDensity.current; val ime = WindowInsets.ime.getBottom(D) > 0; val foot = if (ime) 0.dp else LocalTabs.current; var pinH by remember { mutableIntStateOf(0) }; var tall by remember { mutableIntStateOf(0) }; val p = LocalPal.current; LaunchedEffect(tall, pinH, ime) { if (!ime && tall > 0) { room.need = (tall + pinH).toFloat(); room.foot = if (pin != null) pinH else with(D) { foot.roundToPx() }; room.laid = true } }; val ends = remember { arrayOf(listOf<IntRange>()) }
    DisposableEffect(room, pin != null) { room.pin = pin != null; onDispose { room.pin = false } }
    Column(Modifier.fillMaxSize().imePadding()) {
        Box(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) { Layout(whole, Modifier.fillMaxWidth().onSizeChanged { tall = it.height }.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = if (pin != null) 14.dp else foot + 24.dp)) { all, c -> val q = Constraints(0, c.maxWidth); val l = all.map { it.measure(q) }; var top = 6.dp.roundToPx(); val at = l.map { val a = top; top += it.height; a..top }; if (at != ends[0]) { ends[0] = at; room.parts = at }; layout(c.maxWidth, l.sumOf { it.height }) { var y = 0; l.forEachIndexed { i, x -> if (k.value >= 1f) x.place(0, y) else x.placeWithLayer(0, y) { val ms = k.value * 410 - 30 * i.coerceAtMost(5); alpha = (ms / 120).coerceIn(0f, 1f); translationY = (1 - Ease.transform((ms / 260).coerceIn(0f, 1f))) * 16.dp.toPx() }; y += x.height } } } }
        if (pin != null) Column(Modifier.fillMaxWidth().onSizeChanged { pinH = it.height }.drawBehind { val h = 36.dp.toPx(); drawRect(Brush.verticalGradient(listOf(p.bg.copy(alpha = 0f), p.bg), -h, 0f), Offset(0f, -h), Size(size.width, h)) }.background(p.bg).padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = foot + 12.dp)) { pin() }
    } }
/** Set while the page shows what Loko said. Its rule is that its name stands on every such screen, seen without opening anything, and leads to its website. */
val LocalCredit = staticCompositionLocalOf<(() -> Unit)?> { null }
@Composable fun LokoBy(open: () -> Unit) = Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = open), Alignment.CenterStart) { Txt(Loko.credit, size = 14.5f, w = 600, c = LocalPal.current.act) }
/** Whether a seat or a status on this page came from Loko. */
@Composable private fun credited(ui: Ui, pg: Page): Boolean { val l by Repo.tickets.collectAsState(); fun by(k: Ticket?) = k != null && k.checkedBy == Loko.NAME
    if (l.none { by(it) }) return false
    return when (pg.p) { P.TICKETS -> true; P.TICKET -> ui.open && by(l.firstOrNull { it.id == pg.a }); P.TRAIN, P.ALARM -> by(Repo.ticketOn(pg.a, pg.b, l)); P.PLATFORM -> by(Repo.ticketOn(pg.b, pg.c, l)); P.PLAN -> by(l.firstOrNull { it.id == pg.a } ?: Repo.mine(ui.now)?.ticket); P.HOME, P.HELP -> by(Repo.mine(ui.now)?.ticket); else -> false } }
/** The body of a panel for long lists. */
@Composable fun Lazy(state: LazyListState = rememberLazyListState(), above: Float = 0f, content: LazyListScope.() -> Unit) { val by = LocalCredit.current; val room = LocalRoom.current; val k = rememberRise(); val still = LocalStill.current; val D = LocalDensity.current; val foot = (if (WindowInsets.ime.getBottom(D) > 0) 0.dp else LocalTabs.current) + 24.dp
    LaunchedEffect(state, room, foot, above, by != null) { snapshotFlow { val l = state.layoutInfo; if (l.totalItemsCount > 0 && l.visibleItemsInfo.size == l.totalItemsCount) l.visibleItemsInfo.last().let { it.offset + it.size } - l.viewportStartOffset + with(D) { foot.toPx() + (if (by != null) 48.dp.toPx() else 0f) } + 6 + above else Float.MAX_VALUE }.collect { if (!room.hold) room.need = it } }
    LaunchedEffect(state, room) { snapshotFlow { state.layoutInfo.totalItemsCount > 0 }.first { it }; room.laid = true }; val p = LocalPal.current
    // Above the list, not in it: a list may scroll by itself, and the credit has to stay in sight.
    Column(Modifier.fillMaxSize()) { if (by != null) Box(Modifier.padding(horizontal = 16.dp)) { LokoBy(by) }; LazyColumn(Modifier.fillMaxWidth().weight(1f).imePadding().drawWithContent { drawContent(); if (state.canScrollBackward) { val h = 18.dp.toPx(); drawRect(Brush.verticalGradient(listOf(p.bg, p.bg.copy(alpha = 0f)), 0f, h), size = Size(size.width, h)) } }, state, PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = foot)) { Entering(this, k, still).content() } } }

/** Shown only when the key to the saved data takes long. The language is not known yet, so it says both. */
@Composable fun Stuck() { val on by Repo.stuck.collectAsState(); if (on) Column(Modifier.fillMaxSize().background(Color(0xff0c1a30)).padding(28.dp), Arrangement.Center) { for (x in listOf("Android has not opened your saved data yet. If this stays, restart the phone. Nothing has been deleted.", "சேமித்த தரவை Android இன்னும் திறக்கவில்லை. இது நீடித்தால் மொபைலை மறுதொடக்கம் செய்யவும். எதுவும் நீக்கப்படவில்லை.")) androidx.compose.foundation.text.BasicText(x, Modifier.padding(vertical = 10.dp), androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 18.sp)) } }
/** The panel over the scene. It follows the finger and comes to rest in one of three places. All numbers are pixels from the top of the screen. */
class Panel(private val scope: CoroutineScope) {
    var y by mutableFloatStateOf(Float.NaN); var high = 0f; var mid = 0f; var low = 0f; var held by mutableStateOf(false); private var job: Job? = null; private var goal = Float.NaN
    fun at(s: Spot) = when (s) { Spot.LOW -> low; Spot.MID -> mid; Spot.HIGH -> high }
    fun now() = if (y.isNaN()) mid else y
    /** Moves with the finger and says how much of the way it took. */
    fun move(d: Float, a: Float = high, b: Float = low): Float { job?.cancel(); goal = Float.NaN; val was = now(); y = (was + d).coerceIn(minOf(a, was), maxOf(b, was)); return y - was }
    fun go(to: Float, how: AnimationSpec<Float>?, v: Float = 0f) { if (how == null || y.isNaN()) { job?.cancel(); goal = to; y = to; return }; if (goal == to && job?.isActive == true) return; job?.cancel(); goal = to; if (abs(y - to) < .5f) { y = to; return }; job = scope.launch { animate(y, to, v, how) { a, _ -> y = a } } }
    /** Where a finger that lets go at this speed wants the panel to be. A short pull is enough to leave [was], also a slow one, so that nobody who scrolls gently is pulled back. */
    fun near(v: Float, was: Spot, slip: Float): Spot { val to = now() + v * .12f; val d = to - at(was); if (abs(d) < slip) return was; return Spot.entries.filter { (at(it) - at(was)) * d > 0 }.minByOrNull { abs(at(it) - to) } ?: was }
}
/** How far the panel has to move so that its edge does not run through a button or a row of choices. Tall parts, such as cards and lists, may go on below the edge. */
private fun whole(r: Room, edge: Float, px: Float): Float { val k = r.parts.firstOrNull { it.first < edge - 2 * px && it.last > edge + 2 * px } ?: return 0f; if (k.last - k.first > 96 * px) return 0f; val down = edge - k.first + 2 * px; val up = k.last + 4 * px - edge; return if (up <= down && up <= 72 * px) -up else if (down <= 72 * px) down else 0f }
@Composable fun Shell(ui: Ui, stage: Stage?, dir: Director?) {
    val set by Repo.settings.collectAsState(); val min = ui.now.ist().let { it.hour * 60 + it.minute }; val day = when (set.theme) { "day" -> true; "night" -> false; else -> min in 370..1019 }; val still = ui.still; val ring by RingService.ringing.collectAsState()
    val page = Nav.page; var shown by remember { mutableStateOf(page) }; val holder = rememberSaveableStateHolder(); val D = LocalDensity.current; var focus by remember { mutableStateOf<String?>(null) }; val scope = rememberCoroutineScope(); val panel = remember { Panel(scope) }; val f = feel()
    val fade = remember { Animatable(1f) }; val dip = remember { Animatable(0f) }; val slide = remember { Animatable(0f) }; var fresh by remember { mutableStateOf(false) }; val lasts = remember { HashMap<P, Float>() }; val here = remember { arrayOfNulls<Room>(1) }
    val held = androidx.compose.ui.platform.LocalFocusManager.current; val view = androidx.compose.ui.platform.LocalView.current
    // A keyboard that is still opening ignores being closed, and on a slow phone it may open long after its page has gone. So it is closed whenever it is there without a field to write in.
    val ime = WindowInsets.ime
    LaunchedEffect(shown) { if (shown.p != P.SEARCH) { held.clearFocus(true); val m = view.context.getSystemService(android.view.inputmethod.InputMethodManager::class.java); fun close() { if (!m.isAcceptingText) m.hideSoftInputFromWindow(view.windowToken, 0) }; launch { for (wait in listOf(0L, 300L, 700L, 1500L, 2000L)) { delay(wait); close() } }; snapshotFlow { ime.getBottom(D) > 0 }.collectLatest { up -> while (up) { close(); delay(400) } } } }
    // From one page to the next. The old page fades, the new one lays itself out, and only then the panel moves, once. It dips a little between depths and while the camera flies through the clouds, so that what it says stays readable.
    LaunchedEffect(page) {
        stage?.zoom(0f); if (shown == page || still) { val new = shown != page; shown = page; fresh = false; fade.snapTo(1f); dip.snapTo(0f); slide.snapTo(0f); if (new) { panel.held = false; withFrameNanos { }; panel.held = false }; return@LaunchedEffect }
        ui.spot = Spot.MID; focus = null; val a = shown.p; val b = page.p; val far = a.world != b.world && stage != null && stage.ground != b.world; val swaps = stage?.swaps?.value ?: 0; val deep = a.tab == b.tab && a.main && b.main
        coroutineScope { launch { fade.animateTo(0f, tween(90, easing = LinearEasing)) }; launch { if (deep || far) dip.animateTo(if (far) 1.35f else 1f, tween(if (far) 160 else 90)) } }
        fresh = true; val old = here[0]; shown = page; /* The page under the finger is gone, and nobody will say any more that the finger let go. */ panel.held = false; withTimeoutOrNull(250) { snapshotFlow { shown }.first(); while (here[0] === old || here[0]?.laid != true) withFrameNanos { } }; panel.held = false; fresh = false
        if (far) coroutineScope { launch { fade.animateTo(1f, tween(160)) }; launch { withTimeoutOrNull(1300) { stage!!.swaps.first { it != swaps } }; dip.animateTo(0f, spring(.86f, 380f)) } }
        else if (deep) coroutineScope { launch { dip.animateTo(0f, spring(.86f, 380f)) }; launch { fade.animateTo(1f, tween(160)) } }
        else if (a.tab != b.tab) coroutineScope { launch { dip.animateTo(0f, tween(160)) }; launch { fade.animateTo(1f, tween(210)) } }
        else { slide.snapTo(if (Nav.backward) -1f else 1f); coroutineScope { launch { dip.animateTo(0f, tween(160)) }; launch { slide.animateTo(0f, tween(220, easing = Ease)) }; launch { fade.animateTo(1f, tween(220)) } } }
    }
    BackHandler(enabled = ring != null || ui.moment != null || ui.big || Nav.stack.size > 1) { when { ring != null -> {}; ui.moment != null -> ui.moment = null; ui.big -> ui.big = false; else -> Nav.back() } }
    val pal = shade(day, still); val room = remember(shown) { Room(lasts[shown.p] ?: Float.MAX_VALUE) }; SideEffect { here[0] = room; if (room.laid) lasts[shown.p] = room.need }; val flying = remember(ui) { { ui.hop?.text } }
    CompositionLocalProvider(LocalPal provides pal, LocalStill provides still, LocalIndication provides Press(pal.act.copy(alpha = if (day) .10f else .16f)), LocalRoom provides room, LocalHop provides flying) {
        BoxWithConstraints(Modifier.fillMaxSize().background(if (stage == null) Color(0xff0a1426) else Color(0xff070d18))) {
            val W = maxWidth; val H = maxHeight; val p = LocalPal.current; val bars = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal).asPaddingValues(); val foot = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(); val tabH = 68.dp + foot + (if (D.fontScale > 1.3f) 14.dp else 0.dp); val typing = WindowInsets.ime.getBottom(D) > 0
            var headH by remember { mutableStateOf(0.dp) }; val headTop = bars.calculateTopPadding() + 8.dp; val floor = headTop + headH + (if (page.p.steps) 62.dp else 18.dp); val starting = !set.welcomed || ui.permits; val cin = ui.moment != null || ring != null || starting
            // The three places of the panel. A short page takes only the height it needs and leaves the rest to the scene.
            val px = with(D) { 1.dp.toPx() }; val full = H.value * px; val lowPx = full - (tabH.value + 132) * px; val short = (full - room.need - 16 * px).coerceAtMost(lowPx); val plain = maxOf(minOf(maxOf(H.value * shown.p.top, minOf(floor.value, H.value * .62f)) * px, lowPx), short); val rest = (plain + whole(room, full - plain - 16 * px - room.foot, px)).coerceIn(short.coerceAtMost(lowPx), lowPx); val top = (headTop + min(headH, H * .3f) + 10.dp).value * px; /* Behind the keyboard a page that is short for a moment could never grow again, so what was found gets the whole room at once. */ val highPx = if (shown.p == P.SEARCH && typing) top else maxOf(top, short)
            val spot = if (ui.scrub != null) Spot.LOW else if (shown.p == P.SEARCH && typing) Spot.HIGH else ui.spot; panel.high = highPx; panel.mid = maxOf(rest, highPx); panel.low = lowPx; room.hold = spot != Spot.MID || panel.held
            LaunchedEffect(spot, panel.high, panel.mid, panel.low, still, fresh, panel.held) { if (!panel.held && !fresh) panel.go(panel.at(spot), if (still) null else spring(.9f, 420f)) }
            LaunchedEffect(stage, panel.mid, panel.low) { snapshotFlow { panel.now() }.collect { y -> stage?.open(((y - panel.mid) / (panel.low - panel.mid).coerceAtLeast(1f)).coerceIn(0f, 1f), panel.low - panel.mid, y < panel.high + 2) } }
            val gone by animateFloatAsState(if (cin) 1f else 0f, tween(if (still) 0 else 400, easing = Ease), label = "cinema")
            if (stage != null) AndroidView({ (stage.parent as? android.view.ViewGroup)?.removeView(stage); stage }, Modifier.fillMaxSize().pointerInput(stage) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false); stage.touch(true); do { val e = awaitPointerEvent(); val d = e.changes.filter { it.pressed }; if (d.size >= 2) { val z = e.calculateZoom(); if (z != 1f) stage.zoom(z) } else if (d.size == 1) { val x = d[0].positionChange().x; if (x != 0f) stage.spin(-x / density * .25f) }; e.changes.forEach { it.consume() } } while (e.changes.any { it.pressed }); stage.touch(false) } })
            else Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xff0a1426), Color(0xff24405f)))))
            // Dark behind the words at the top, so they stay readable over any sky, and nowhere else.
            Box(Modifier.fillMaxWidth().height(headTop + headH + 28.dp).graphicsLayer { alpha = 1 - gone }.background(if (day) Brush.verticalGradient(0f to Color(0xa80a3a68), .7f to Color(0x780a3a68), 1f to Color(0x000a3a68)) else Brush.verticalGradient(0f to Color(0xd9050b18), .62f to Color(0x80050b18), 1f to Color(0x00050b18))))
            // Pointing the camera.
            val hi = with(D) { (headTop + headH + 24.dp).toPx() }; val lo = panel.mid - (if (page.p.steps) 80 else 14) * px; val ver = remember { mutableIntStateOf(0) }; val lives by Repo.lives.collectAsState(); val alerts by Repo.alerts.collectAsState(); val table by Repo.table.collectAsState(); val watches by Repo.watches.collectAsState()
            LaunchedEffect(page, focus, ui.now.epochSecond / 60, if (page.p == P.WAY) Triple(Local.way, Local.from, Local.to) else null, lives, alerts, table, watches, Seen.legs.size, Seen.coaches[page.b ?: ""], Nav.coach, ui.open, cin, ui.scrub == null, hi.toInt(), lo.toInt(), set.theme, ver.intValue, ui.drawn, dir) { if (!cin && dir != null && ui.scrub == null) dir.show(page, hi, lo, focus) }
            LaunchedEffect(starting, ring == null, dir) { if (starting && ring == null) dir?.welcome() }
            LaunchedEffect(ring, dir) { if (ring != null) dir?.ring(Repo.trips.value.firstOrNull { it.id == ring?.trip }) }
            // The head says at once where you are going.
            Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = headTop).graphicsLayer { alpha = 1 - gone }.onSizeChanged { headH = with(D) { it.height.toDp() } }.semantics { isTraversalGroup = true; traversalIndex = 0f }.then(if (day) Modifier.drawBehind { val r = size.height * .72f; if (r > 0) scale((size.width + 80.dp.toPx()) / (2 * r), 1f) { drawCircle(Brush.radialGradient(0f to Color(0x800a3a68), .55f to Color(0x660a3a68), 1f to Color(0x000a3a68), center = center, radius = r), r) } } else Modifier)) {
                if (!cin) AnimatedContent(page, transitionSpec = { (if (still) EnterTransition.None togetherWith ExitTransition.None else fadeIn(tween(120, 90)) togetherWith fadeOut(tween(90))) using null }, contentAlignment = Alignment.TopStart, label = "head") { pg -> Column(Modifier.fillMaxWidth().heightIn(max = H * .5f)) { Head(ui, pg) } } }
            // Five steps from the whole state down to a seat. One gold light slides between them.
            if (page.p.steps && !ui.big) Steps(ui, page, panel, gone, dir)
            // The panel.
            val shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp); var pull by remember { mutableFloatStateOf(0f) }; var asking by remember { mutableStateOf(false) }; val need = 72 * px
            fun settle(v: Float) { panel.held = false; val to = panel.near(v, ui.spot, 40 * px); if (to != ui.spot) f.tick(); ui.spot = to; panel.go(panel.at(to), if (still) null else spring(.85f, 400f), v) }
            suspend fun drop() { val ask = pull >= need; val r = room.refresh; if (ask && r != null && !asking) { asking = true; scope.launch { try { r() } finally { asking = false; ui.landed++ } } }; animate(pull, 0f, 0f, if (still) snap() else spring(.8f, 500f)) { a, _ -> pull = a } }
            val nest = remember(room, panel, still) { object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset { if (source != NestedScrollSource.UserInput || available.y >= 0) return Offset.Zero; if (pull > 0) { val u = maxOf(available.y, -pull); pull += u; return Offset(0f, u) }
                    val top = if (shown.p.ride) panel.mid else panel.high; if (panel.now() <= top + .5f) return Offset.Zero; panel.held = true; return Offset(0f, panel.move(available.y, top)) }
                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset { if (source != NestedScrollSource.UserInput || available.y <= 0) return Offset.Zero; if (panel.now() < panel.mid - .5f) { panel.held = true; return Offset(0f, panel.move(available.y, b = panel.mid)) }
                    if (room.refresh == null || asking || panel.now() > panel.mid + .5f) return Offset.Zero; val was = pull; pull = (pull + available.y * .5f).coerceAtMost(need * 1.5f); if (was < need && pull >= need) f.edge(); return Offset(0f, available.y) }
                override suspend fun onPreFling(available: Velocity): Velocity { if (pull > 0) { drop(); return available }; if (!panel.held) return Velocity.Zero; settle(available.y); return available }
                override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity { if (panel.held) settle(available.y); return Velocity.Zero }
            } }
            val tone = room.tone; val edge by animateColorAsState(tone?.let { if (it == Tone.NONE) p.act else p.of(it) } ?: p.act.copy(alpha = 0f), tween(if (still) 0 else 500), label = "edge"); val sweep = remember { Animatable(1f) }; LaunchedEffect(ui.landed) { if (ui.landed > 0 && !still) { sweep.snapTo(0f); delay(200); sweep.animateTo(1f, tween(500, easing = Ease)) } }
            Box(Modifier.layout { m, c -> val y = (panel.now() + dip.value * 72 * px).roundToInt().coerceAtMost(c.maxHeight); val q = m.measure(Constraints.fixed(c.maxWidth, c.maxHeight - minOf(y, panel.low.roundToInt()))); layout(c.maxWidth, c.maxHeight) { q.place(0, y) } }.graphicsLayer { translationY = size.height * 1.05f * gone }.shadow(18.dp, shape).background(p.bg, shape).clip(shape).nestedScroll(nest).semantics { isTraversalGroup = true; traversalIndex = 2f }) {
                Box(Modifier.fillMaxSize().padding(top = 16.dp).graphicsLayer { alpha = fade.value; translationX = slide.value * 30 * px }) { val credit = remember(ui) { { ui.web(Loko.HOME); Unit } }; if (!cin) CompositionLocalProvider(LocalTabs provides tabH, LocalCredit provides credit.takeIf { credited(ui, shown) }) { holder.SaveableStateProvider(shown.toString()) { Body(ui, shown) { focus = it } } } }
                // The rim: a thin light from above, and under it the colour of the train's state.
                Box(Modifier.fillMaxWidth().height(40.dp).border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = if (day) .9f else .18f), Color.Transparent)), shape).drawBehind { if (edge.alpha > .01f) { val w = size.width / 2 * (.35f + .5f * sweep.value); val a = .7f * (1 + .4f * (1 - sweep.value)); drawRect(Brush.horizontalGradient(listOf(edge.copy(alpha = 0f), edge.copy(alpha = edge.alpha * a.coerceAtMost(1f)), edge.copy(alpha = 0f)), center.x - w, center.x + w), Offset(center.x - w, 0f), Size(2 * w, 2.dp.toPx())) } })
                // The handle. Pulled down it stretches into a line, and the comet on it charges.
                Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(22.dp).draggable(rememberDraggableState { panel.held = true; panel.move(it) }, Orientation.Vertical, onDragStopped = { settle(it) }), Alignment.TopCenter) {
                    Box(Modifier.size(120.dp, 22.dp).clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClickLabel = if (ui.big) t("Make the panel smaller", "பலகையைச் சிறிதாக்கு") else t("Make the panel bigger", "பலகையைப் பெரிதாக்கு")) { f.tick(); ui.spot = when (ui.spot) { Spot.LOW -> Spot.MID; Spot.MID -> Spot.HIGH; Spot.HIGH -> Spot.MID } }.semantics { contentDescription = t("Panel size", "பலகை அளவு") })
                    if (asking) Runner(Modifier.padding(top = 2.dp).width(W * .45f)) else Box(Modifier.padding(top = 6.dp).height(4.dp).layout { m, c -> val w = (36 * px + (W.value * .45f - 36) * px * (pull / need).coerceIn(0f, 1f)).roundToInt(); val q = m.measure(Constraints.fixed(w, c.maxHeight)); layout(w, c.maxHeight) { q.place(0, 0) } }.drawBehind { val k = (pull / need).coerceIn(0f, 1f); drawRoundRect(p.dim.copy(alpha = .6f - .3f * k), cornerRadius = CornerRadius(size.height)); if (k > 0) { drawRoundRect(Brush.horizontalGradient(listOf(p.act.copy(alpha = 0f), p.act), 0f, (size.width * k).coerceAtLeast(1f)), size = Size(size.width * k, size.height), cornerRadius = CornerRadius(size.height)); drawCircle(p.act, size.height * .9f, Offset(size.width * k, size.height / 2)) } })
                }
            }
            // The last lines of a page fade out above the tabs.
            if (!room.pin) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = tabH).fillMaxWidth().height(24.dp).graphicsLayer { alpha = 1 - gone }.background(Brush.verticalGradient(listOf(p.bg.copy(alpha = 0f), p.bg))))
            Tabs(ui, page, alerts.count { !it.read }, tabH, foot, gone, Modifier.align(Alignment.BottomCenter))
            Hopping(ui, headTop, still)
            // News that comes while the app is open slides in under the head instead of covering it.
            val news = ui.card; var last by remember { mutableStateOf(news) }; if (news != null) last = news; LaunchedEffect(news, shown) { if (news != null) { if (shown.p == P.ALERTS || (shown.p == P.ALERT && shown.a == news.key)) { ui.card = null; return@LaunchedEffect }; delay(6000); if (ui.card == news) ui.card = null } }
            AnimatedVisibility(news != null && !cin, Modifier.align(Alignment.TopCenter).padding(start = 12.dp, end = 12.dp, top = headTop + min(headH, H * .3f) + 8.dp), if (still) EnterTransition.None else slideInVertically(tween(280, easing = Ease)) { -it } + fadeIn(tween(200)), if (still) ExitTransition.None else slideOutVertically(tween(200)) { -it / 2 } + fadeOut(tween(160)), "news") { last?.let { a -> val s = RoundedCornerShape(18.dp); val c = p.of(if (a.state == AlertState.RESTORED) Tone.OK else toneOf(a.kind))
                Row(Modifier.fillMaxWidth().shadow(14.dp, s).clip(s).background(p.card).border(1.dp, c.copy(alpha = .6f), s).clickable(role = Role.Button) { ui.card = null; ui.show(a) }.heightIn(min = 60.dp).padding(12.dp, 9.dp).semantics { liveRegion = LiveRegionMode.Assertive }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Tile(kindIcon(a.kind), c, 40.dp, true); Column(Modifier.weight(1f)) { Txt(a.title, size = 16.5f, w = 700, lh = 1.15f, max = 2); Dim(Age.source(a.source, instant(a.eventAt), ui.now), size = 14f) } } } }
            // A full-screen moment takes the whole stage, and gives it back while the camera is already on its way.
            val m = ui.moment; var kept by remember { mutableStateOf(m) }; if (m != null) kept = m
            AnimatedVisibility(m != null, Modifier.fillMaxSize(), EnterTransition.None, if (still) ExitTransition.None else fadeOut(tween(180)) + slideOutVertically(tween(180)) { with(D) { 16.dp.roundToPx() } }, "moment") { kept?.let { Full(ui, dir, it) { ver.intValue++ } } }
            AnimatedVisibility(starting, Modifier.fillMaxSize(), EnterTransition.None, if (still) ExitTransition.None else fadeOut(tween(420)), "start") { Start(ui, H) }
            ring?.let { Ringing(ui, it) }
            val say = ui.say; var said by remember { mutableStateOf(say ?: "") }; if (say != null) said = say; LaunchedEffect(say) { if (say != null) { delay(if (say.length > 60) 6000 else 3500); /* A newer message may have come at this very moment. It keeps its own time. */ if (ui.say == say) ui.say = null } }; val rise = with(D) { 24.dp.roundToPx() }
            AnimatedVisibility(say != null, Modifier.align(Alignment.TopCenter).padding(start = 16.dp, end = 16.dp, top = headTop + (if (cin) 0.dp else headH) + 12.dp), if (still) EnterTransition.None else slideInVertically(tween(220, easing = Ease)) { rise } + fadeIn(tween(220)), if (still) ExitTransition.None else fadeOut(tween(160)), "say") { Box(Modifier.shadow(10.dp, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp)).background(p.ink).clickable { ui.say = null }.padding(16.dp, 13.dp).semantics { liveRegion = LiveRegionMode.Assertive }) { Txt(said, size = 15.5f, w = 600, c = p.bg) } }
        }
    }
}
/** The five depths of the one shot. Letters that are large, and Tamil, get a row that scrolls. */
@Composable private fun BoxScope.Steps(ui: Ui, page: Page, panel: Panel, gone: Float, dir: Director?) { val D = LocalDensity.current; val still = LocalStill.current; val f = feel(); val roomy = Lang.tamil || D.fontScale > 1.12f; val sc = rememberScrollState(); val at = remember(roomy) { mutableStateMapOf<Int, Pair<Float, Float>>() }; val v = ui.scrub; val i = v?.roundToInt() ?: page.p.level; val spot = if (v == null) at[i] else { val a = at[v.toInt().coerceIn(0, 4)]; val b = at[(v.toInt() + 1).coerceIn(0, 4)]; val k = v - v.toInt(); if (a == null || b == null) null else a.first + (b.first - a.first) * k to a.second + (b.second - a.second) * k }; val scope = rememberCoroutineScope(); val x = remember(roomy) { Animatable(Float.NaN, Float.VectorConverter) }; val w = remember(roomy) { Animatable(0f) }
    LaunchedEffect(spot, still) { val (a, b) = spot ?: return@LaunchedEffect; if (still || v != null || x.value.isNaN()) { x.snapTo(a); w.snapTo(b) } else coroutineScope { launch { x.animateTo(a, spring(.78f, 520f)) }; launch { w.animateTo(b, spring(.78f, 520f)) } } }
    Bring(sc, spot to roomy) { spot?.let { (it.first - with(D) { 60.dp.toPx() }).roundToInt() } }
    Row(Modifier.fillMaxWidth().offset { IntOffset(0, (panel.now() - 50.dp.toPx()).roundToInt()) }.padding(horizontal = 12.dp).graphicsLayer { alpha = (1 - gone) * ((panel.now() - panel.high) / 40.dp.toPx()).coerceIn(0f, 1f) }.clip(RoundedCornerShape(21.dp)).background(Color(0xb8081426)).border(1.dp, Color(0x33ffffff), RoundedCornerShape(21.dp)).semantics { isTraversalGroup = true; traversalIndex = 1f }.then(if (roomy) Modifier.fadeEnds(sc).horizontalScroll(sc) else if (still || dir == null) Modifier else Modifier.pointerInput(dir) {
            // A finger that slides along the steps carries the camera with it, from the whole state down to the seat.
            var on = 0f; fun spot(x: Float) = (x / size.width * 5 - .5f).coerceIn(0f, 4f)
            detectHorizontalDragGestures({ on = spot(it.x); ui.scrub = on; ui.spot = Spot.MID; dir.scrub(on); scope.launch { dir.grab() } }, { val to = on.roundToInt(); dir.scrub(null); f.yes(); dive(to); ui.scrub = null }, { dir.scrub(null); ui.scrub = null }) { e, _ -> e.consume(); val n = spot(e.position.x); if (n.roundToInt() != on.roundToInt()) f.tick(); on = n; ui.scrub = n; dir.scrub(n) }
        })
        .drawBehind { if (!x.value.isNaN() && w.value > 0) { val far = if (spot == null) 0f else (abs(x.value - spot.first) / w.value).coerceIn(0f, 1f); val k = w.value * (1 + .15f * far); drawRoundRect(Color(0xffffd27a), Offset(x.value - (k - w.value) / 2, 0f), Size(k, size.height), CornerRadius(20.dp.toPx())) } }) {
        listOf(t("State", "மாநிலம்"), t("Route", "பாதை"), t("Train", "ரயில்"), t("Platform", "நடைமேடை"), t("Seat", "இருக்கை")).forEachIndexed { k, n -> val on = i == k; val c by animateColorAsState(if (on) GoldInk else Color(0xffdbe6f5), if (still) snap() else tween(150), label = "step")
            Box((if (roomy) Modifier else Modifier.weight(1f)).onPlaced { val q = it.positionInParent().x to it.size.width.toFloat(); if (at[k] != q) at[k] = q }.heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp)).selectable(on, role = Role.Tab) { f.tick(); dive(k) }.padding(horizontal = if (roomy) 16.dp else 2.dp, vertical = 6.dp), Alignment.Center) { Txt(n, size = if (Lang.tamil) 14f else 14.5f, w = 600, c = c, max = 1) } }
    }
}
@Composable private fun Tabs(ui: Ui, page: Page, unread: Int, tabH: androidx.compose.ui.unit.Dp, foot: androidx.compose.ui.unit.Dp, gone: Float, m: Modifier) { val p = LocalPal.current; val still = LocalStill.current; val f = feel(); val grow = LocalDensity.current.fontScale.coerceIn(1f, 1.35f); val at = remember { mutableStateMapOf<Int, Float>() }; val x = remember { Animatable(Float.NaN, Float.VectorConverter) }; val spot = at[page.p.tab]
    LaunchedEffect(spot, still) { val a = spot ?: return@LaunchedEffect; if (still || x.value.isNaN()) x.snapTo(a) else x.animateTo(a, spring(.78f, 520f)) }
    Column(m.fillMaxWidth().graphicsLayer { translationY = size.height * 1.1f * gone }.background(p.bg).semantics { isTraversalGroup = true; traversalIndex = 3f }) { Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
        Row(Modifier.fillMaxWidth().height(tabH).padding(start = 8.dp, end = 8.dp, top = 9.dp, bottom = foot).drawBehind { if (!x.value.isNaN()) { val far = if (spot == null) 0f else (abs(x.value - spot) / 60.dp.toPx()).coerceIn(0f, 1f); val w = 56.dp.toPx() * grow * (1 + .15f * far); drawRoundRect(p.act.copy(alpha = .26f), Offset(x.value - w / 2, 0f), Size(w, 30.dp.toPx() * grow), CornerRadius(20.dp.toPx())) } }) { listOf(Triple(P.HOME, Ic.HOME, t("Home", "முகப்பு")), Triple(P.TICKETS, Ic.TICKET, t("Tickets", "டிக்கெட்")), Triple(P.ALERTS, Ic.BELL, t("Alerts", "அறிவிப்பு")), Triple(P.MORE, Ic.MORE, t("More", "மேலும்"))).forEachIndexed { i, (g, ic, n) -> val on = page.p.tab == i; val c by animateColorAsState(if (on) p.ink else p.dim, if (still) snap() else tween(150), label = "tab"); val src = remember { MutableInteractionSource() }
            Box(Modifier.weight(1f).fillMaxHeight().onPlaced { val a = it.positionInParent().x + it.size.width / 2f; if (at[i] != a) at[i] = a }.clip(RoundedCornerShape(16.dp)).selectable(on, src, LocalIndication.current, role = Role.Tab) { f.tick(); if (page.p.tab == i && page.p != g || page.p.tab != i) { if (g == P.HOME) Nav.go(Page(P.HOME)) else go(g) } }.semantics { if (g == P.ALERTS && unread > 0) stateDescription = t("$unread new", "$unread புதியவை") }, Alignment.TopCenter) { Column(Modifier.give(src, .92f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) { Box(Modifier.size(56.dp * grow, 30.dp * grow), Alignment.Center) { Icon(ic, c = c) }; Txt(n, size = if (Lang.tamil) 12.5f else 14f, w = 600, c = c, max = 1, lh = 1.15f) }
                if (g == P.ALERTS && unread > 0) Box(Modifier.align(Alignment.TopCenter).offset(17.dp * grow, 0.dp).heightIn(min = 19.dp).widthIn(min = 19.dp).clip(CircleShape).background(Color(0xffd92c20)).padding(horizontal = 5.dp), Alignment.Center) { Txt(if (unread > 9) "9+" else "$unread", size = 12.5f, w = 700, c = Color.White) } } } } }
}
/** The name on the card you tapped travels to the top of the page it opens. */
@Composable private fun Hopping(ui: Ui, headTop: androidx.compose.ui.unit.Dp, still: Boolean) { val h = ui.hop ?: return; val k = remember(h) { Animatable(0f) }; val ink = LocalPal.current.ink; LaunchedEffect(h) { if (!still) k.animateTo(1f, tween(380, easing = Ease)); ui.hop = null }
    Txt(h.text, Modifier.graphicsLayer { val v = k.value; val s = 1 + v * (23f / 20 - 1); transformOrigin = TransformOrigin(0f, 0f); scaleX = s; scaleY = s; translationX = h.from.x + (78.dp.toPx() - h.from.x) * v; translationY = h.from.y + ((headTop + 10.dp).toPx() - h.from.y) * v }.clearAndSetSemantics {}, 20f, 700, lerp(ink, Color.White, k.value), true, 1, shadow = k.value > .4f) }
/** Moves the camera to one of the five levels, keeping the train you were looking at. */
fun dive(i: Int) {
    val m = Repo.mine(); when (i) { 0 -> Nav.go(Page(P.HOME)); 1 -> go(P.ROUTE, Nav.route.first, Nav.route.second)
        2 -> { val n = Nav.train ?: m?.train; if (n != null) go(P.TRAIN, n, if (n == m?.train) m.start.toString() else null) else go(P.SEARCH) }
        3 -> { val n = Nav.train ?: m?.train; go(P.PLATFORM, Nav.station ?: (if (n != null && n == m?.train) m.from else null) ?: Repo.tt.train(n)?.stops?.firstOrNull()?.c ?: Nav.route.first, n, m?.start?.toString()?.takeIf { n == m.train }) }
        else -> go(P.TICKETS) }
}


/** One full-screen moment: the map plays it first, then the words land. */
@Composable private fun Full(ui: Ui, dir: Director?, m: Moment, done: () -> Unit) {
    var hit by remember(m) { mutableStateOf(false) }; LaunchedEffect(m) { if (dir != null) dir.moment(m) { hit = true } else hit = true }; LaunchedEffect(m) { delay(5000); hit = true }
    if (hit) Words(m.word, Color(0xff000000 or m.color), ui.still) { Txt(m.head, size = 22f, w = 700, c = Color.White, lh = 1.15f); if (m.line.isNotEmpty()) Txt(m.line, Modifier.padding(top = 5.dp), 17f, c = Color(0xffe3ebf7)); Txt(m.source, Modifier.padding(top = 5.dp), 15.5f, c = Color(0xffc4d1e4))
        White(t("See the details", "விவரம் பார்க்க")) { ui.moment = null; m.go?.let { Nav.go(it) }; done() }; if (m.kind == "cancel") Repo.tt.train(m.train)?.let { x -> val k = Repo.ticketOn(x.no, null); val a = k?.from ?: x.stops.first().c; val b = k?.to ?: x.stops.last().c; White(t("Other trains", "வேறு ரயில்கள்"), true) { ui.moment = null; go(P.ROUTE, a, b, k?.date); done() } }; White(t("Close", "மூடு"), true) { ui.moment = null; done() } }
}
@Composable private fun Ringing(ui: Ui, r: RingService.Ring) = Words(if (r.test) t("Alarm test", "அலாரம் சோதனை") else t("Wake up", "எழுந்திருங்கள்"), Color(0xffffdf9c), ui.still) {
    if (!r.test) Txt(if (r.km != null) t("${r.to} is ${r.km.toInt()} km away", "${r.to} இன்னும் ${r.km.toInt()} கி.மீ.") else if ((r.min ?: 0.0) > 60) t("${r.to} is still to come", "${r.to} இனிமேல் வரும்") else t("${r.to} is near", "${r.to} அருகில்"), size = 22f, w = 700, c = Color.White); val more = listOfNotNull(r.min?.takeIf { it < 600 }?.let { t("About ${Ahead.span(it.toInt())}", "சுமார் ${Ahead.span(it.toInt())}") + if (it > 60) t(", by the timetable", ", அட்டவணைப்படி") else "" }, r.coach?.let { t("Coach $it", "பெட்டி $it") }).joinToString(". "); if (more.isNotEmpty()) Txt(more, Modifier.padding(top = 5.dp), 17f, c = Color(0xffe3ebf7)); Txt(r.why, Modifier.padding(top = 5.dp), 15.5f, c = Color(0xffc4d1e4)); White(t("Stop the alarm", "அலாரத்தை நிறுத்து")) { RingService.stop(ui.act) }
    // It went by the clock or by a mast and may be early. Whoever is awake now can go on sleeping for a while.
    r.later?.let { n -> White(t("Ring again in $n minutes", "$n நிமிடத்தில் மீண்டும் ஒலி"), true) { val id = r.trip; RingService.stop(ui.act); if (id != null) ui.run { Journeys.later(ui.act.applicationContext, id, n) } } }
}
@Composable private fun White(s: String, alt: Boolean = false, go: () -> Unit) { val src = remember { MutableInteractionSource() }; Box(Modifier.fillMaxWidth().padding(top = 12.dp).give(src).heightIn(min = 54.dp).clip(RoundedCornerShape(27.dp)).background(if (alt) Color.Transparent else Color.White).border(2.dp, if (alt) Color(0x8cffffff) else Color.White, RoundedCornerShape(27.dp)).clickable(src, LocalIndication.current, role = Role.Button, onClick = go).padding(14.dp, 10.dp), Alignment.Center) { Txt(s, size = 17f, w = 700, c = if (alt) Color.White else Color(0xff0b1422)) } }
@Composable private fun Words(word: String, c: Color, still: Boolean, rest: @Composable ColumnScope.() -> Unit) {
    val a = remember { Animatable(if (still) 1f else 0f) }; val b = remember { Animatable(if (still) 1f else 0f) }; val l = remember { Animatable(if (still) 1f else 0f) }; LaunchedEffect(Unit) { a.animateTo(1f, tween(700, easing = Ease)) }; LaunchedEffect(Unit) { delay(if (still) 0 else 280); launch { l.animateTo(1f, tween(420, easing = Ease)) }; b.animateTo(1f, tween(600, easing = Ease)) }
    val foot = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(); val wide = LocalConfiguration.current.screenWidthDp; val longest = word.split(' ').maxOf { it.length }; val size = (wide * 1.55f / maxOf(longest, 4)).coerceIn(38f, 96f) / LocalDensity.current.fontScale.coerceIn(1f, 1.6f)
    val veil = remember { Animatable(if (still) 1f else 0f) }; LaunchedEffect(Unit) { veil.animateTo(1f, tween(240)) }
    Column(Modifier.fillMaxSize().drawBehind { drawRect(Brush.verticalGradient(0f to Color(0x99040912), .2f to Color(0x00040912), .38f to Color(0x00040912), .62f to Color(0xd9040912), 1f to Color(0xff040912)), alpha = veil.value) }.clickable(enabled = false) {}.verticalScroll(rememberScrollState(), reverseScrolling = true).padding(start = 22.dp, end = 22.dp, bottom = 26.dp + foot, top = 60.dp), Arrangement.Bottom) {
        Txt(word, Modifier.graphicsLayer { alpha = a.value; val k = 1.5f - .5f * a.value; scaleX = k; scaleY = k; transformOrigin = TransformOrigin(0f, 1f); val r = (1 - a.value) * 14.dp.toPx(); renderEffect = if (android.os.Build.VERSION.SDK_INT >= 31 && r > .5f) BlurEffect(r, r, TileMode.Decal) else null }.semantics { heading(); liveRegion = LiveRegionMode.Assertive }, size, 800, c, true, lh = .92f)
        Box(Modifier.padding(top = 10.dp, bottom = 12.dp).fillMaxWidth().height(2.dp).drawBehind { drawRect(Brush.horizontalGradient(listOf(c, c.copy(alpha = 0f)), 0f, this.size.width), size = Size(this.size.width * l.value, this.size.height)) }); Column(Modifier.graphicsLayer { alpha = b.value; translationY = (1 - b.value) * 22.dp.toPx() }, content = rest)
    }
}
