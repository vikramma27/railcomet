package io.github.vikramma27.railcomet.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import io.github.vikramma27.railcomet.data.*
import kotlinx.coroutines.delay
import railcomet.core.*

/** The kinds of questions, as people know them. A kind this version has no words for is left out. */
private fun kindOf(id: String): Triple<Ic, String, String?>? = when (id) {
    "pnr" -> Triple(Ic.TICKET, t("PNR status", "PNR நிலை"), t("${Loko.NAME} is asked first and has no limit. These are for when it does not answer.", "முதலில் ${Loko.NAME} கேட்கப்படும்; அதற்கு வரம்பு இல்லை. அது பதிலளிக்காதபோது இவை."))
    "live" -> Triple(Ic.COACH, t("Live running and coach order", "ரயிலின் இருப்பிடம், பெட்டி வரிசை"), null)
    "board" -> Triple(Ic.BOARD, t("Station boards and platforms", "நிலையப் பலகை, நடைமேடை"), null)
    "seats" -> Triple(Ic.SEAT, t("Seats and fares", "இடங்கள், கட்டணம்"), null)
    "times" -> Triple(Ic.CAL, t("Timetables and trains between stations", "அட்டவணை, நிலையங்களுக்கு இடையிலான ரயில்கள்"), null)
    "way" -> Triple(Ic.CAR, t("Live traffic", "நேரடிப் போக்குவரத்து நெரிசல்"), null)
    "alerts" -> Triple(Ic.BELL, t("Cancelled and changed trains", "ரத்தான, மாறிய ரயில்கள்"), t("Looked up by the server itself, all day", "சர்வரே நாள் முழுதும் பார்க்கிறது"))
    "sky" -> Triple(Ic.RAIN, t("Weather", "வானிலை"), null)
    else -> null
}

fun freeName(id: String) = kindOf(id)?.second

/** How many free checks each kind has, all services together. Counted anew while the page is open. */
@Composable fun FreeBody(ui: Ui) {
    val h by Repo.health.collectAsState(); val on by Repo.online.collectAsState(); val set by Repo.settings.collectAsState()
    LaunchedEffect(on) { while (true) { if (ui.act.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) Repo.checkHealth(); delay(30_000) } }
    Pull { Repo.checkHealth() }
    Sheet { when (val r = h) { null -> Wait(); is No -> Why(r); is Ok -> { val l = r.kept.data.checks.mapNotNull { c -> kindOf(c.id)?.let { c to it } }; val shut = l.count { !it.first.ready }
        Txt(if (l.isEmpty()) t("Nothing is counted yet", "இன்னும் எதுவும் எண்ணப்படவில்லை") else if (shut == 0) t("Everything is available", "எல்லாவற்றையும் கேட்கலாம்") else if (shut == l.size) t("Everything rests for now", "இப்போது எல்லாம் ஓய்வில்") else t("${l.size - shut} of ${l.size} are available", "${l.size}-இல் ${l.size - shut} கேட்கலாம்"), size = 24f, w = 700)
        Dim((if (on) "" else t("Offline. ", "இணைப்பில்லை. ")) + t("Counted ${Age.text(r.kept.time, ui.now)}.", "எண்ணியது: ${Age.text(r.kept.time, ui.now)}."), Modifier.padding(bottom = 10.dp))
        val next = Refill.next(l.map { it.first }, ui.now); if (next.isNotEmpty()) NextRefills(ui, next)
        l.forEachIndexed { i, (c, k) -> FreeCard(ui, c, k, i, on) }
        Dim(t("Several kinds share the same services, so one check can lower more than one number. The numbers are for all phones that use Railcomet together.", "பல வகைகள் ஒரே சேவைகளைப் பகிர்கின்றன; ஒரு சோதனை ஒன்றுக்கு மேற்பட்ட எண்களைக் குறைக்கலாம். Railcomet பயன்படுத்தும் எல்லா மொபைல்களுக்கும் சேர்த்த எண்கள் இவை."), Modifier.padding(top = 4.dp, bottom = 6.dp))
        Dim(t("When little is left, it is kept for journeys that start within three hours.", "குறைவாக இருக்கும்போது, மூன்று மணி நேரத்தில் தொடங்கும் பயணங்களுக்காக வைக்கப்படும்."), Modifier.padding(bottom = 6.dp))
        Toggle(Ic.BELL, t("Tell me when they refill", "நிரம்பும்போது சொல்"), t("One quiet notification a month. Never at night.", "மாதம் ஒரு அமைதியான அறிவிப்பு. இரவில் வராது."), set.refill) { v -> ui.run { Repo.set { it.copy(refill = v) } } }
        Line(Ic.SAT, t("Each service by itself", "ஒவ்வொரு சேவையும் தனியாக"), last = true, onClick = { go(P.SOURCES) }) } } }
}

@Composable private fun FreeCard(ui: Ui, c: Free, k: Triple<Ic, String, String?>, i: Int, on: Boolean) { val p = LocalPal.current; val tone = if (!on) Tone.NONE else if (!c.ready) Tone.BAD else if (c.left < c.limit * .15f) Tone.LATE else Tone.OK
    Card { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Tile(k.first); Txt(k.second, Modifier.weight(1f), 17f, 600, lh = 1.18f) }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Roll(t("${count(c.used)} of ${count(c.limit)} used", "${count(c.limit)}-இல் ${count(c.used)} பயன்பட்டது"), Modifier.weight(1f), 19f, 700, p.ink); Tag(tone, if (!on) t("Offline", "இணைப்பில்லை") else if (c.ready) t("Ready", "தயார்") else c.opens(ui.now)) }
        Coaches(c.share, p.of(tone), i, Modifier.fillMaxWidth().height(34.dp).padding(top = 6.dp))
        Txt(t("${count(c.left)} left", "${count(c.left)} மீதம்"), Modifier.padding(top = 4.dp), 16f, 700)
        c.refills(ui.now)?.let { Row(Modifier.fillMaxWidth().padding(top = 2.dp), Arrangement.spacedBy(7.dp)) { if (c.again > 0) Icon(Ic.SYNC, Modifier.padding(top = 2.dp), 17.dp, p.act, 2.4f); if (c.again > 0) Txt(it, Modifier.weight(1f), 15f, 600, p.act) else Dim(it, Modifier.weight(1f)) } }
        k.third?.let { Dim(it, Modifier.padding(top = 2.dp)) } } }

/** The next refills as stops on a line, with a light on its way to the first one. At most two, so it is read at a glance. */
@Composable private fun NextRefills(ui: Ui, l: List<Pair<java.time.Instant, List<Free>>>) { val p = LocalPal.current; val still = LocalStill.current; val stops = l.take(2); val run = if (still) null else rememberInfiniteTransition(label = "refill").animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing)), label = "refill")
    Card { Txt(t("Next refills", "அடுத்து நிரம்புபவை"), size = 17f, w = 700)
        Canvas(Modifier.fillMaxWidth().height(26.dp).padding(top = 6.dp)) { val y = size.height / 2; val r = 6.dp.toPx(); val part = size.width / stops.size; drawLine(p.line, Offset(0f, y), Offset(size.width, y), 3.dp.toPx(), StrokeCap.Round)
            // Each stop stands above its own words, and the light runs up to the first.
            val first = part * .5f; val x = first * (run?.value ?: .55f); drawLine(p.act.copy(alpha = .55f), Offset(0f, y), Offset(x, y), 3.dp.toPx(), StrokeCap.Round); drawCircle(Gold, 4.5.dp.toPx(), Offset(x, y))
            for (i in stops.indices) { val at = Offset(part * (i + .5f), y); drawCircle(p.card, r + 2.dp.toPx(), at); drawCircle(p.act, r, at, style = Stroke(3.dp.toPx())) } }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { for ((at, k) in stops) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Txt(Refill.until(at, ui.now).replaceFirstChar(Char::uppercase), size = 18f, w = 700, c = p.act, align = TextAlign.Center); Dim(if (k.all { it.daily }) t("At midnight", "நள்ளிரவில்") else t("On ${day(at.ist().toLocalDate())}", "${day(at.ist().toLocalDate())} அன்று")); Txt(if (k.size == 1) freeName(k[0].id) ?: "" else t("${k.size} kinds", "${k.size} வகைகள்"), size = 15f, w = 600, align = TextAlign.Center) } } } }

/** A train that pulls in: as many of its coaches are lit as there are checks left, and they go dark from the tail. */
@Composable private fun Coaches(left: Float, c: Color, i: Int, m: Modifier) { val p = LocalPal.current; val still = LocalStill.current; val come = remember { Animatable(if (still) 1f else 0f) }; val lit = remember { Animatable(if (still) left else 0f) }
    LaunchedEffect(Unit) { if (!still) { delay(70L * i); come.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) } }
    LaunchedEffect(left) { if (still) lit.snapTo(left) else { if (come.value < 1f) delay(70L * i + 650); lit.animateTo(left, tween(700)) } }
    Canvas(m) { val rail = size.height - 2.dp.toPx(); drawLine(p.line, Offset(0f, rail), Offset(size.width, rail), 2.dp.toPx()); val n = 10; val gap = 3.dp.toPx(); val w = (size.width - gap * n) / (n + 1); val top = 4.dp.toPx(); val high = rail - 4.dp.toPx() - top; val r = CornerRadius(4.dp.toPx())
        clipRect { val off = (1f - come.value) * size.width
            for (j in 0..n) { val x = off + j * (w + gap); val part = if (j == 0) (if (left > 0f) 1f else 0f) else (lit.value * n - (j - 1)).coerceIn(0f, 1f)
                drawRoundRect(p.dim.copy(alpha = .22f), Offset(x, top), Size(w, high), r); if (part > 0f) clipRect(x, 0f, x + w * part, size.height) { drawRoundRect(c, Offset(x, top), Size(w, high), r) }
                val pane = if (part > 0f) (if (p.day) Color.White else p.bg) else p.card; val y = top + high * .24f; val t = high * .3f
                if (j == 0) drawRoundRect(pane, Offset(x + w * .14f, y), Size(w * .3f, t), CornerRadius(2.dp.toPx())) else for (q in 0..2) drawRect(pane, Offset(x + w * (.14f + .28f * q), y), Size(w * .17f, t))
                for (q in listOf(.24f, .76f)) drawCircle(p.dim, 2.2.dp.toPx(), Offset(x + w * q, rail - 3.dp.toPx())) } } } }
