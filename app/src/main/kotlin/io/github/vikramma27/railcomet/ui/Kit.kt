package io.github.vikramma27.railcomet.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.vikramma27.railcomet.R
import railcomet.core.Kind
import railcomet.core.Lang
import railcomet.core.Tone

// ---- Colours. Every pair used for text passes 4.5 to 1.
@Immutable data class Pal(val day: Boolean, val bg: Color, val card: Color, val line: Color, val ink: Color, val dim: Color, val act: Color, val on: Color, val ok: Color, val late: Color, val bad: Color, val new: Color, val none: Color) {
    fun of(t: Tone) = when (t) { Tone.OK -> ok; Tone.LATE -> late; Tone.BAD -> bad; Tone.NEW -> new; Tone.NONE -> none }
}
val Night = Pal(false, Color(0xff0d1728), Color(0xff17243b), Color(0xff2a3a56), Color(0xfff1f6fd), Color(0xffaebdd4), Color(0xff9fdcff), Color(0xff08131f), Color(0xff62e2a4), Color(0xffffbe46), Color(0xffff7d72), Color(0xff8ccaff), Color(0xffc3ccd9))
val Day = Pal(true, Color(0xfff3f7fb), Color(0xffffffff), Color(0xffd3dde8), Color(0xff0f1c2e), Color(0xff4a5b72), Color(0xff0b5c9e), Color(0xffffffff), Color(0xff0a7344), Color(0xff8f5300), Color(0xffbd2219), Color(0xff1259a6), Color(0xff4a5768))
val LocalPal = staticCompositionLocalOf { Night }
val Gold = Color(0xffffbe3d); val GoldInk = Color(0xff1c1202); val Glass = Color(0xc70c1a30); val GlassLine = Color(0x3dffffff)
/** Comet colours on the map, by day and by night. */
fun mapColor(t: Tone, day: Boolean): Long = if (day) when (t) { Tone.OK -> 0x0a78e6; Tone.LATE -> 0xd97400; Tone.BAD -> 0xd92c20; Tone.NEW -> 0x4757e6; Tone.NONE -> 0x42536b } else when (t) { Tone.OK -> 0x7fe0ff; Tone.LATE -> 0xffb02e; Tone.BAD -> 0xff4534; Tone.NEW -> 0x6fb8ff; Tone.NONE -> 0xc9d4e2 }

// ---- Type
private fun face(id: Int, w: Int, wd: Float) = Font(id, FontWeight(w), FontStyle.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(w), FontVariation.width(wd)))
private fun family(id: Int, wd: Float) = FontFamily(listOf(400, 500, 600, 700, 800).map { face(id, it, wd) })
private val latin = family(R.font.anek_latin, 100f); private val latinTight = family(R.font.anek_latin, 84f); private val tamil = family(R.font.anek_tamil, 100f); private val tamilTight = family(R.font.anek_tamil, 84f)
fun fontOf(tight: Boolean) = if (Lang.tamil) (if (tight) tamilTight else tamil) else (if (tight) latinTight else latin)

@Composable fun Txt(s: String, m: Modifier = Modifier, size: Float = 16f, w: Int = 400, c: Color = LocalPal.current.ink, tight: Boolean = false, max: Int = Int.MAX_VALUE, align: TextAlign = TextAlign.Unspecified, lh: Float = 1.3f, strike: Boolean = false, tab: Boolean = false, shadow: Boolean = false) =
    BasicText(s, m, TextStyle(color = c, fontSize = size.sp, fontWeight = FontWeight(w), fontFamily = fontOf(tight), lineHeight = (size * if (Lang.tamil) lh + .12f else lh).sp, textAlign = align, textDecoration = if (strike) TextDecoration.LineThrough else null, fontFeatureSettings = if (tab) "tnum" else null, shadow = if (shadow) Shadow(Color(0xcc04101f), Offset(0f, 1f), 10f) else null), maxLines = max, overflow = TextOverflow.Ellipsis, onTextLayout = if (Ui.quietForTests) { { if (it.hasVisualOverflow) Ui.cut += s } } else null)
@Composable fun Dim(s: String, m: Modifier = Modifier, size: Float = 15f, max: Int = Int.MAX_VALUE) = Txt(s, m, size, c = LocalPal.current.dim, max = max)
@Composable fun Sec(s: String, m: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) = Row(m.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp, start = 2.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { Txt(s, Modifier.weight(1f).semantics { heading() }, 16f, 700); if (action != null) Txt(action, Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onAction).padding(horizontal = 10.dp, vertical = 12.dp), 16f, 600, LocalPal.current.act) }

// ---- Icons, drawn as lines on a 24-unit grid
enum class Ic(val d: String) {
    FIND("M4.5 11a6.5 6.5 0 1 0 13 0a6.5 6.5 0 1 0 -13 0M16 16l4.5 4.5"), BACK("M15 5l-7 7 7 7"), HOME("M4 11l8 -7 8 7v9h-5v-6H9v6H4z"), TICKET("M4 7h16v3.5a1.8 1.8 0 0 0 0 3.5V17H4v-3a1.8 1.8 0 0 0 0 -3.5zM14 7v10"), BELL("M6 16V11a6 6 0 0 1 12 0v5l1.5 2h-15zM10 21h4"), MORE("M4 7h16M4 12h16M4 17h16"),
    PIN("M12 21s7 -6.2 7 -11.5A7 7 0 0 0 5 9.5C5 14.8 12 21 12 21zM9.7 9.5a2.3 2.3 0 1 0 4.6 0a2.3 2.3 0 1 0 -4.6 0"), COACH("M5.5 6h13a2.5 2.5 0 0 1 2.5 2.5v5a2.5 2.5 0 0 1 -2.5 2.5h-13a2.5 2.5 0 0 1 -2.5 -2.5v-5a2.5 2.5 0 0 1 2.5 -2.5zM7 9.5h3M14 9.5h3M7 19.5h.01M17 19.5h.01"), SEAT("M7 4v9h9l1 5M7 13v5M5 20h14"),
    ALARM("M5 13a7 7 0 1 0 14 0a7 7 0 1 0 -14 0M12 9v4l2.5 2M4 5l2.5 -2M20 5l-2.5 -2"), CHECK("M4.5 12.5l5 5 10 -11"), CLOCK("M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0M12 7v5.5l3.5 2"), X("M6 6l12 12M18 6L6 18"), STAR("M12 3v18M3 12h18M6 6l12 12M18 6L6 18"), ASK("M12 7.5v6M12 17v.01M3.5 12a8.5 8.5 0 0 1 3 -6.5M9 4.1a8.5 8.5 0 0 1 6 0M17.5 5.5a8.5 8.5 0 0 1 3 6.5M19.6 15.8a8.5 8.5 0 0 1 -3.6 3.7M12.5 20.5a8.500 8.5 0 0 1 -5 -1.3M5 16.800a8.5 8.5 0 0 1 -1.2 -2.300"),
    SWAP("M7 20V5M3.5 8.5L7 5l3.5 3.5M17 4v15M13.5 15.5L17 19l3.5 -3.5"), FINGER("M6 11a6 6 0 0 1 12 0v2M9 20c-1 -2.5 -1 -5 -1 -8a4 4 0 0 1 8 0c0 3 0 6 -1 8.5M12 12c0 4 0 6 -.6 9M4.5 16c.4 -1.5 .5 -3 .5 -5"), CALL("M6 3h3l1.5 5 -2 1.5a12 12 0 0 0 6 6l1.5 -2 5 1.5v3a2 2 0 0 1 -2 2C11 20 4 13 4 5a2 2 0 0 1 2 -2z"),
    BOARD("M5 4h14a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-8a2 2 0 0 1 2 -2zM7 8h6M7 12h10M9 20h6M12 16v4"), CITY("M4 20h16M6 20V10l5 -3v13M11 11l7 2v7"), TOWER("M12 9v11M8.5 20h7M8 5a5.5 5.5 0 0 0 0 8M16 5a5.5 5.5 0 0 1 0 8M12 9v.01"), SAT("M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0M12 2v4M12 18v4M2 12h4M18 12h4"),
    SHARE("M12 15V4M8 7.5L12 3.500l4 4M5 12v7h14v-7"), EYE("M2.500 12s3.500 -6.500 9.500 -6.500 9.500 6.500 9.500 6.500 -3.500 6.500 -9.500 6.500 -9.500 -6.500 -9.500 -6.500zM9.500 12a2.500 2.500 0 1 0 5 0a2.500 2.500 0 1 0 -5 0"), PLUS("M12 5v14M5 12h14"), MOON("M19.500 14.500A8 8 0 0 1 9.500 4.500a8 8 0 1 0 10 10z"), DOC("M6 3h8l4 4v14H6zM14 3v4h4M9 12h6M9 16h6"), LINK("M10 14a4 4 0 0 0 6 .4l3 -3a4 4 0 0 0 -5.600 -5.600l-1 1M14 10a4 4 0 0 0 -6 -.4l-3 3a4 4 0 0 0 5.600 5.600l1 -1"), SPEED("M4 17a8.500 8.500 0 1 1 16 0M12 15l4 -5M12 15v.01"),
    SHIELD("M12 3l7 3v5c0 5 -3 8 -7 10c-4 -2 -7 -5 -7 -10V6zM9 12l2.200 2.200L15 10.200"), EDIT("M4 20h4.200L19.500 8.700a1.900 1.900 0 0 0 0 -2.700l-1.500 -1.500a1.900 1.900 0 0 0 -2.700 0L4 15.800zM13.500 6.300l4.200 4.200"), WORD("M4 6h9M8.500 6v-2M11 6c-1 4 -3.500 7 -7 9M6 9.500c1.500 2.500 3.500 4 6 5M12.500 20l4 -9 4 9M14 17h5"), MUTE("M6 16V11a6 6 0 0 1 9 -5.200M18 11v5l1.500 2h-15M10 21h4M4 3l16 18"), SYNC("M19 12a7 7 0 0 1 -12.500 4.300M5 12a7 7 0 0 1 12.500 -4.300M18 4v4h-4M6 20v-4h4"), RUPEE("M7 4h10M7 8.500h10M7 4c7 0 7 9 0 9l7 7"), BIN("M5 7h14M9 7V4h6v3M7 7l1 13h8l1 -13"), CAR("M12 21V8M7 12l5 -5 5 5"), CHAT("M5.500 4.500h13a2 2 0 0 1 2 2v7.500a2 2 0 0 1 -2 2H12l-4.500 4v-4h-2a2 2 0 0 1 -2 -2v-7.500a2 2 0 0 1 2 -2zM8 8.700h8M8 12h5"), GO("M9 5l7 7 -7 7");
    val path: Path by lazy { PathParser().parsePathString(d).toPath() }
}
@Composable fun Icon(i: Ic, m: Modifier = Modifier, size: Dp = 22.dp, c: Color = LocalPal.current.ink, w: Float = 2f) = Canvas(m.size(size)) { scale(this.size.width / 24f, Offset.Zero) { drawPath(i.path, c, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round)) } }

fun toneIcon(t: Tone) = when (t) { Tone.OK -> Ic.CHECK; Tone.LATE -> Ic.CLOCK; Tone.BAD -> Ic.X; Tone.NEW -> Ic.STAR; Tone.NONE -> Ic.ASK }
fun toneOf(k: Kind) = when (k) { Kind.CANCELLED, Kind.PARTLY -> Tone.BAD; Kind.DELAYED, Kind.RESCHEDULED, Kind.DIVERTED, Kind.REGULATED, Kind.BLOCK -> Tone.LATE; Kind.RESTORED -> Tone.OK; Kind.SPECIAL, Kind.PLATFORM -> Tone.NEW; Kind.NOTICE -> Tone.NONE }
/** A state is always a shape and a word, never a colour alone. */
@Composable fun Tag(t: Tone, word: String, m: Modifier = Modifier) = Row(m, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Icon(toneIcon(t), size = 18.dp, c = LocalPal.current.of(t), w = 2.6f); if (word.isNotEmpty()) Txt(word, size = 15.5f, w = 700, c = LocalPal.current.of(t)) }

// ---- Pieces
@Composable fun Card(m: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) { val p = LocalPal.current; val s = RoundedCornerShape(18.dp); Column(m.fillMaxWidth().padding(bottom = 10.dp).clip(s).background(p.card).border(1.dp, p.line, s).then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).padding(14.dp), content = content) }
@Composable fun Line(icon: Ic?, title: String, sub: String? = null, m: Modifier = Modifier, last: Boolean = false, onClick: (() -> Unit)? = null, end: @Composable (() -> Unit)? = null) {
    val p = LocalPal.current
    Row(m.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).drawBehind { if (!last) drawLine(p.line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }.heightIn(min = 58.dp).padding(vertical = 9.dp, horizontal = 2.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if (icon != null) Icon(icon, c = p.act); Column(Modifier.weight(1f)) { Txt(title, size = 17f, w = 600, lh = 1.18f); if (!sub.isNullOrEmpty()) Dim(sub) }; end?.invoke()
    }
}
@Composable fun Switch(on: Boolean) { val p = LocalPal.current; val x by animateDpAsState(if (on) 24.dp else 4.dp, label = "switch"); val c by animateColorAsState(if (on) p.act else p.line, label = "switchColour"); Box(Modifier.size(52.dp, 32.dp).clip(RoundedCornerShape(16.dp)).background(c)) { Box(Modifier.offset(x, 4.dp).size(24.dp).clip(CircleShape).background(Color.White), Alignment.Center) { if (on) Icon(Ic.CHECK, size = 14.dp, c = Color(0xff0b5c9e), w = 3.4f) } } }
@Composable fun Toggle(icon: Ic?, title: String, sub: String?, on: Boolean, last: Boolean = false, set: (Boolean) -> Unit) = Line(icon, title, sub, Modifier.toggleable(on, role = Role.Switch, onValueChange = set), last) { Switch(on) }
@Composable fun <T> Chips(all: List<Pair<T, String>>, now: T?, m: Modifier = Modifier, label: String = "", pick: (T) -> Unit) { val p = LocalPal.current; val st = rememberScrollState()
    Row(m.fillMaxWidth().horizontalScroll(st).padding(vertical = 3.dp).semantics { if (label.isNotEmpty()) contentDescription = label }, Arrangement.spacedBy(6.dp)) { for ((v, w) in all) { val on = v == now; val s = RoundedCornerShape(22.dp); Box(Modifier.heightIn(min = 48.dp).clip(s).background(if (on) p.act else p.card).border(1.dp, if (on) p.act else p.line, s).selectable(on, role = Role.RadioButton) { pick(v) }.padding(horizontal = 15.dp, vertical = 8.dp), Alignment.Center) { Txt(w, size = 16f, w = 600, c = if (on) p.on else p.ink) } } } }
/** Several choices at once, such as days. One line while the letters are normal, more when they are large. */
@Composable fun Toggles(all: List<String>, on: (Int) -> Boolean, tap: (Int) -> Unit) { val p = LocalPal.current; val normal = androidx.compose.ui.platform.LocalDensity.current.fontScale < 1.2f; val s = RoundedCornerShape(22.dp)
    val one: @Composable (Int, Modifier) -> Unit = { i, m -> val o = on(i); Box(m.heightIn(min = 48.dp).clip(s).background(if (o) p.act else p.card).border(1.dp, if (o) p.act else p.line, s).toggleable(o, role = Role.Checkbox) { tap(i) }.padding(horizontal = if (normal) 1.dp else 15.dp, vertical = 8.dp), Alignment.Center) { Txt(all[i], size = if (normal) 15f else 16f, w = 600, c = if (o) p.on else p.ink) } }
    if (normal) Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), Arrangement.spacedBy(4.dp)) { for (i in all.indices) one(i, Modifier.weight(1f)) } else FlowRow(Modifier.padding(vertical = 3.dp), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) { for (i in all.indices) one(i, Modifier) } }
@Composable fun Btn(text: String, m: Modifier = Modifier, icon: Ic? = null, alt: Boolean = false, danger: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) { val p = LocalPal.current; val s = RoundedCornerShape(26.dp); val main = if (danger) p.bad else p.act; val ink = if (alt) main else p.on
    Row(m.fillMaxWidth().padding(top = 12.dp).heightIn(min = 52.dp).clip(s).background(if (alt) Color.Transparent else main.copy(alpha = if (enabled) 1f else .35f)).then(if (alt) Modifier.border(2.dp, main, s) else Modifier).clickable(enabled, role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { if (icon != null) Icon(icon, c = ink); Txt(text, size = 17f, w = 700, c = ink, align = TextAlign.Center) } }
@Composable fun Note(text: String, tone: Tone = Tone.LATE, title: String? = null, m: Modifier = Modifier, onClick: (() -> Unit)? = null) { val p = LocalPal.current; val s = RoundedCornerShape(14.dp); val c = p.of(tone); Row(m.fillMaxWidth().padding(bottom = 12.dp).clip(s).background(c.copy(alpha = .15f).compositeOver(p.card)).border(1.dp, c, s).then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).padding(13.dp, 11.dp), Arrangement.spacedBy(10.dp)) { Icon(toneIcon(tone), Modifier.padding(top = 1.dp), 18.dp, c, 2.6f); Column(Modifier.weight(1f)) { if (title != null) Txt(title, size = 15.5f, w = 700); if (text.isNotEmpty()) Txt(text, size = 15.5f) } } }
@Composable fun Act(icon: Ic, text: String, m: Modifier = Modifier, on: Boolean = false, onClick: () -> Unit) { val p = LocalPal.current; Column(m.clip(RoundedCornerShape(14.dp)).background(p.act.copy(alpha = if (on) .32f else .13f)).clickable(role = Role.Button, onClick = onClick).heightIn(min = 66.dp).padding(3.dp, 10.dp), Arrangement.spacedBy(5.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { Icon(icon, c = p.act); Txt(text, size = 14f, w = 600, align = TextAlign.Center, lh = 1.1f) } }
@Composable fun Field(value: String, set: (String) -> Unit, hint: String, m: Modifier = Modifier, keys: KeyboardOptions = KeyboardOptions.Default, acts: KeyboardActions = KeyboardActions.Default, secret: VisualTransformation = VisualTransformation.None, single: Boolean = true, label: String? = null) { val p = LocalPal.current; val s = RoundedCornerShape(16.dp)
    Column(m.fillMaxWidth().padding(bottom = 10.dp)) { if (label != null) Txt(label, Modifier.padding(start = 2.dp, bottom = 4.dp), 15f, 600)
        BasicTextField(value, set, Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(s).background(p.card).border(1.5.dp, p.dim, s).padding(14.dp, 14.dp).semantics { contentDescription = label ?: hint }, textStyle = TextStyle(color = p.ink, fontSize = 17.sp, fontFamily = fontOf(false)), singleLine = single, keyboardOptions = keys, keyboardActions = acts, visualTransformation = secret, cursorBrush = SolidColor(p.act)) { inner -> Box { if (value.isEmpty()) Txt(hint, c = p.dim, size = 17f, max = 1); inner() } } } }
/** Progress of a train: solid when reported, a dashed ring when only the timetable knows. */
@Composable fun Prog(left: String, right: String, f: Float, tone: Tone, dot: Boolean, ghost: Boolean) { val p = LocalPal.current; val c = p.of(tone)
    Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Txt(left, size = 19f, w = 700, tab = true)
        Canvas(Modifier.weight(1f).height(18.dp)) { val y = size.height / 2; val h = 4.dp.toPx(); val r = CornerRadius(h); drawRoundRect(p.line, Offset(0f, y - h / 2), Size(size.width, h), r); if (dot) { val x = (size.width * f).coerceIn(7.dp.toPx(), size.width - 7.dp.toPx()); drawRoundRect(Brush.horizontalGradient(listOf(c.copy(alpha = 0f), c), 0f, x), Offset(0f, y - h / 2), Size(x, h), r)
            if (ghost) drawCircle(c, 6.dp.toPx(), Offset(x, y), style = Stroke(2.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))) else { drawCircle(Brush.radialGradient(listOf(c.copy(alpha = .7f), c.copy(alpha = 0f)), Offset(x, y), 14.dp.toPx()), 14.dp.toPx(), Offset(x, y)); drawCircle(c, 7.dp.toPx(), Offset(x, y)); drawCircle(Color.White, 4.dp.toPx(), Offset(x, y)) } } }
        Txt(right, size = 19f, w = 700, tab = true) } }
val Border = BorderStroke(1.dp, Color(0x3dffffff))
