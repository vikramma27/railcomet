package io.github.vikramma27.railcomet.ui

import android.view.View
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import io.github.vikramma27.railcomet.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import railcomet.core.Age
import railcomet.core.Kind
import railcomet.core.Label
import railcomet.core.Lang
import railcomet.core.Source
import railcomet.core.Tone
import railcomet.core.t

// ---- Colours. Every pair used for text passes 4.5 to 1.
@Immutable data class Pal(val day: Boolean, val bg: Color, val card: Color, val line: Color, val ink: Color, val dim: Color, val act: Color, val on: Color, val ok: Color, val late: Color, val bad: Color, val new: Color, val none: Color) {
    fun of(t: Tone) = when (t) { Tone.OK -> ok; Tone.LATE -> late; Tone.BAD -> bad; Tone.NEW -> new; Tone.NONE -> none }
}
val Night = Pal(false, Color(0xff0d1728), Color(0xff17243b), Color(0xff2a3a56), Color(0xfff1f6fd), Color(0xffaebdd4), Color(0xff9fdcff), Color(0xff08131f), Color(0xff62e2a4), Color(0xffffbe46), Color(0xffff7d72), Color(0xff8ccaff), Color(0xffc3ccd9))
val Day = Pal(true, Color(0xfff3f7fb), Color(0xffffffff), Color(0xffd3dde8), Color(0xff0f1c2e), Color(0xff4a5b72), Color(0xff0b5c9e), Color(0xffffffff), Color(0xff0a7344), Color(0xff8f5300), Color(0xffbd2219), Color(0xff1259a6), Color(0xff4a5768))
val LocalPal = staticCompositionLocalOf { Night }
/** True when nothing should move: the owner's choice, the phone's setting, or a test taking pictures. */
val LocalStill = staticCompositionLocalOf { false }
/** How high the tabs stand, so that what lies above them can keep clear. */
val LocalTabs = staticCompositionLocalOf { 68.dp }
/** Dawn and dusk take a moment inside the panel too. */
@Composable fun shade(day: Boolean, still: Boolean): Pal { val k by animateFloatAsState(if (day) 1f else 0f, if (still) snap() else tween(600), label = "shade"); if (k == 1f) return Day; if (k == 0f) return Night
    fun m(f: (Pal) -> Color) = lerp(f(Night), f(Day), k)
    return Pal(k > .5f, m { it.bg }, m { it.card }, m { it.line }, m { it.ink }, m { it.dim }, m { it.act }, m { it.on }, m { it.ok }, m { it.late }, m { it.bad }, m { it.new }, m { it.none }) }

// ---- Touch
/** What the hand feels. Android itself leaves these out when the owner has switched touch feedback off. */
class Feel(private val v: View) {
    private fun f(k: Int) { ViewCompat.performHapticFeedback(v, k) }
    fun tick() = f(HapticFeedbackConstantsCompat.SEGMENT_TICK); fun turn(on: Boolean) = f(if (on) HapticFeedbackConstantsCompat.TOGGLE_ON else HapticFeedbackConstantsCompat.TOGGLE_OFF)
    fun yes() = f(HapticFeedbackConstantsCompat.CONFIRM); fun no() = f(HapticFeedbackConstantsCompat.REJECT); fun hold() = f(HapticFeedbackConstantsCompat.LONG_PRESS); fun edge() = f(HapticFeedbackConstantsCompat.GESTURE_THRESHOLD_ACTIVATE)
}
@Composable fun feel(): Feel { val v = LocalView.current; return remember(v) { Feel(v) } }
/** The tint a pressed thing takes on. How far it gives way under the finger is up to [give]. */
class Press(private val tint: Color) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = Tint(interactionSource, tint)
    override fun equals(other: Any?) = other is Press && other.tint == tint
    override fun hashCode() = tint.hashCode()
    private class Tint(private val src: InteractionSource, private val tint: Color) : Modifier.Node(), DrawModifierNode {
        private val k = Animatable(0f)
        override fun onAttach() { coroutineScope.launch { src.interactions.collect { i -> val to = if (i is PressInteraction.Press) 1f else if (i is PressInteraction.Release || i is PressInteraction.Cancel) 0f else return@collect; launch { k.animateTo(to, tween(if (to > 0f) 50 else 220)) } } } }
        override fun ContentDrawScope.draw() { drawContent(); if (k.value > .01f) drawRect(tint.copy(alpha = tint.alpha * k.value)) }
    }
}
@Composable fun Modifier.give(src: InteractionSource, to: Float = .97f): Modifier { if (LocalStill.current) return this; val down by src.collectIsPressedAsState(); val k = animateFloatAsState(if (down) to else 1f, spring(.6f, 900f), label = "give"); return graphicsLayer { scaleX = k.value; scaleY = k.value } }
val Gold = Color(0xffffbe3d); val GoldInk = Color(0xff1c1202); val Glass = Color(0xc70c1a30); val GlassLine = Color(0x3dffffff)
/** Comet colours on the map, by day and by night. */
fun mapColor(t: Tone, day: Boolean): Long = if (day) when (t) { Tone.OK -> 0x0a78e6; Tone.LATE -> 0xd97400; Tone.BAD -> 0xd92c20; Tone.NEW -> 0x4757e6; Tone.NONE -> 0x42536b } else when (t) { Tone.OK -> 0x7fe0ff; Tone.LATE -> 0xff9a3c; Tone.BAD -> 0xff4534; Tone.NEW -> 0x6fb8ff; Tone.NONE -> 0xc9d4e2 }

// ---- Type
private fun face(id: Int, w: Int, wd: Float) = Font(id, FontWeight(w), FontStyle.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(w), FontVariation.width(wd)))
private fun family(id: Int, wd: Float) = FontFamily(listOf(400, 500, 600, 700, 800).map { face(id, it, wd) })
private val latin = family(R.font.anek_latin, 100f); private val latinTight = family(R.font.anek_latin, 84f); private val tamil = family(R.font.anek_tamil, 100f); private val tamilTight = family(R.font.anek_tamil, 84f)
/** Keeps a number and its unit on one line: "1 min ago" must not end in a lonely "ago". */
private val pairs = listOf(Regex("(\\d) (min|h|km|m|KB|hours?|days?|stations|trains)\\b") to "$1\u00a0$2", Regex("(\\d) (நிமிட|மணி|நாள|நிலைய|ரயில்|கி\\.)") to "$1\u00a0$2", Regex(" (ago|முன்)(?![\\p{L}\\p{M}])") to "\u00a0$1", Regex("([Jj]ust) now") to "$1\u00a0now",
    Regex("\\b(at|by|platform|Platform|coach|Coach|PF|day) (\\d|[A-Z]{1,2}\\d)") to "$1\u00a0$2", Regex("\\b(\\d{1,2}) (Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)") to "$1\u00a0$2", Regex("(?<!\\d)(\\d{1,2}) (ஜன|பிப்|மார்|ஏப்|மே|ஜூன்|ஜூலை|ஆக|செப்|அக்|நவ|டிச)(?![\\p{L}\\p{M}])") to "$1\u00a0$2", Regex("(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec|ஜன|பிப்|மார்|ஏப்|மே|ஜூன்|ஜூலை|ஆக|செப்|அக்|நவ|டிச) (20\\d\\d)\\b") to "$1\u00a0$2", Regex("\\bby (road|metro|local|train)\\b") to "by\u00a0$1")
/** The last word of a longer text does not stand alone on a line, unless the two are so long that they would not fit side by side. */
private fun last(s: String): String { if (s.length < 30) return s; val i = s.lastIndexOf(' '); if (i < 2 || s.length - i > 12) return s; val j = s.lastIndexOf(' ', i - 1); return if (s.length - j > 20) s else s.substring(0, i) + "\u00a0" + s.substring(i + 1) }
fun tie(s: String) = last(pairs.fold(s) { a, (r, w) -> r.replace(a, w) })
fun fontOf(tight: Boolean) = if (Lang.tamil) (if (tight) tamilTight else tamil) else (if (tight) latinTight else latin)

@Composable fun Txt(s: String, m: Modifier = Modifier, size: Float = 16f, w: Int = 400, c: Color = LocalPal.current.ink, tight: Boolean = false, max: Int = Int.MAX_VALUE, align: TextAlign = TextAlign.Unspecified, lh: Float = 1.3f, strike: Boolean = false, tab: Boolean = false, shadow: Boolean = false) =
    BasicText(remember(s) { tie(s) }, m, TextStyle(color = c, fontSize = size.sp, fontWeight = FontWeight(w), fontFamily = fontOf(tight), lineHeight = (size * if (Lang.tamil) lh + .12f else lh).sp, textAlign = align, lineBreak = if (tight || align == TextAlign.Center) LineBreak.Heading else LineBreak.Paragraph, textDecoration = if (strike) TextDecoration.LineThrough else null, fontFeatureSettings = if (tab) "tnum" else null, shadow = if (shadow) Shadow(Color(0xcc04101f), Offset(0f, 1f), 10f) else null), maxLines = max, overflow = TextOverflow.Ellipsis, onTextLayout = if (Ui.quietForTests) { { if (it.hasVisualOverflow) Ui.cut += s } } else null)
@Composable fun Dim(s: String, m: Modifier = Modifier, size: Float = 15f, max: Int = Int.MAX_VALUE) = Txt(s, m, size, c = LocalPal.current.dim, max = max)
@Composable fun Sec(s: String, m: Modifier = Modifier, action: String? = null, first: Boolean = false, onAction: () -> Unit = {}) = Row(m.fillMaxWidth().padding(top = if (first) 0.dp else 18.dp, bottom = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { Txt(s, Modifier.weight(1f).semantics { heading() }, 16f, 700); if (action != null) Txt(action, Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onAction).padding(horizontal = 10.dp, vertical = 12.dp), 16f, 600, LocalPal.current.act) }
/** The name of a field or a row of choices. */
@Composable fun Lab(s: String, first: Boolean = false) = Txt(s, Modifier.padding(top = if (first) 0.dp else 14.dp, bottom = 6.dp), 15f, 600)

// ---- Icons, drawn as lines on a 24-unit grid
enum class Ic(val d: String) {
    WALK("M12.2 4.600a1.600 1.600 0 1 0 3.200 0a1.600 1.600 0 1 0 -3.200 0M12.500 8.500l-1.500 5.500 3.500 2.500 1 4.500M11 14l-1 3.500 -2.500 3.500M12.500 8.500L9 10l-1.500 3M12.500 8.500l3 3 2.500 .800"), RAIN("M7.500 14.500a3.800 3.800 0 0 1 .200 -7.600a5 5 0 0 1 9.500 1.300a3.200 3.200 0 0 1 -.200 6.300zM9 17.500l-1 3M13 17.500l-1 3M17 17.500l-1 3"), SUN("M8 12a4 4 0 1 0 8 0a4 4 0 1 0 -8 0M12 3v2M12 19v2M3 12h2M19 12h2M5.600 5.600l1.400 1.400M17 17l1.400 1.400M18.400 5.600l-1.400 1.400M7 17l-1.400 1.400"),
    FIND("M4.5 11a6.5 6.5 0 1 0 13 0a6.5 6.5 0 1 0 -13 0M16 16l4.5 4.5"), BACK("M15 5l-7 7 7 7"), HOME("M4 11l8 -7 8 7v9h-5v-6H9v6H4z"), TICKET("M4 7h16v3.5a1.8 1.8 0 0 0 0 3.5V17H4v-3a1.8 1.8 0 0 0 0 -3.5zM14 7v10"), BELL("M6 16V11a6 6 0 0 1 12 0v5l1.5 2h-15zM10 21h4"), MORE("M4 7h16M4 12h16M4 17h16"),
    PIN("M12 21s7 -6.2 7 -11.5A7 7 0 0 0 5 9.5C5 14.8 12 21 12 21zM9.7 9.5a2.3 2.3 0 1 0 4.6 0a2.3 2.3 0 1 0 -4.6 0"), COACH("M5.5 6h13a2.5 2.5 0 0 1 2.5 2.5v5a2.5 2.5 0 0 1 -2.5 2.5h-13a2.5 2.5 0 0 1 -2.5 -2.5v-5a2.5 2.5 0 0 1 2.5 -2.5zM7 9.5h3M14 9.5h3M7 19.5h.01M17 19.5h.01"), SEAT("M7.5 4v9M7.5 13h8a2 2 0 0 1 2 2v2.500M7.5 13l-1 4.500M5 17.500h14M8 17.500v3M16.500 17.500v3M11.500 9.500h5"),
    ALARM("M5 13a7 7 0 1 0 14 0a7 7 0 1 0 -14 0M12 9v4l2.5 2M4 5l2.5 -2M20 5l-2.5 -2"), CHECK("M4.5 12.5l5 5 10 -11"), CLOCK("M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0M12 7v5.5l3.5 2"), X("M6 6l12 12M18 6L6 18"), STAR("M12 3.500l2.600 5.400 5.900 .8 -4.300 4.100 1 5.900 -5.200 -2.800 -5.200 2.800 1 -5.900 -4.300 -4.100 5.900 -.8z"), WARN("M12 4L21 19.500H3zM12 10v4.500M12 17v.01"), FLAG("M6 21V4M6 4.500h11.500l-2.500 4 2.500 4H6"), FILTER("M4 7h16M7 12h10M10 17h4"), OUT("M14 4h6v6M20 4l-9 9M18 14v5a1 1 0 0 1 -1 1H5a1 1 0 0 1 -1 -1V7a1 1 0 0 1 1 -1h5"), ASK("M12 7.5v6M12 17v.01M3.5 12a8.5 8.5 0 0 1 3 -6.5M9 4.1a8.5 8.5 0 0 1 6 0M17.5 5.5a8.5 8.5 0 0 1 3 6.5M19.6 15.8a8.5 8.5 0 0 1 -3.6 3.7M12.5 20.5a8.500 8.5 0 0 1 -5 -1.3M5 16.800a8.5 8.5 0 0 1 -1.2 -2.300"),
    SWAP("M7 20V5M3.5 8.5L7 5l3.5 3.5M17 4v15M13.5 15.5L17 19l3.5 -3.5"), FINGER("M6 11a6 6 0 0 1 12 0v2M9 20c-1 -2.5 -1 -5 -1 -8a4 4 0 0 1 8 0c0 3 0 6 -1 8.5M12 12c0 4 0 6 -.6 9M4.5 16c.4 -1.5 .5 -3 .5 -5"), CALL("M6 3h3l1.5 5 -2 1.5a12 12 0 0 0 6 6l1.5 -2 5 1.5v3a2 2 0 0 1 -2 2C11 20 4 13 4 5a2 2 0 0 1 2 -2z"),
    BOARD("M5 4h14a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-8a2 2 0 0 1 2 -2zM7 8h6M7 12h10M9 20h6M12 16v4"), CITY("M4 20h16M6 20V10l5 -3v13M11 11l7 2v7"), TOWER("M12 9v11M8.5 20h7M8 5a5.5 5.5 0 0 0 0 8M16 5a5.5 5.5 0 0 1 0 8M12 9v.01"), SAT("M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0M12 2v4M12 18v4M2 12h4M18 12h4"),
    SHARE("M12 15V4M8 7.5L12 3.500l4 4M5 12v7h14v-7"), EYE("M2.500 12s3.500 -6.500 9.500 -6.500 9.500 6.500 9.500 6.500 -3.500 6.500 -9.500 6.500 -9.500 -6.500 -9.500 -6.500zM9.500 12a2.500 2.500 0 1 0 5 0a2.500 2.500 0 1 0 -5 0"), PLUS("M12 5v14M5 12h14"), MOON("M19.500 14.500A8 8 0 0 1 9.500 4.500a8 8 0 1 0 10 10z"), DOC("M6 3h8l4 4v14H6zM14 3v4h4M9 12h6M9 16h6"), LINK("M9.500 14.500l5 -5M11 7.500l1.800 -1.800a3.700 3.700 0 0 1 5.300 5.300L16.300 12.800M13 16.500l-1.800 1.800a3.700 3.700 0 0 1 -5.300 -5.300L7.700 11.200"), SPEED("M4 17a8.500 8.500 0 1 1 16 0M12 15l4 -5M12 15v.01"),
    SHIELD("M12 3l7 3v5c0 5 -3 8 -7 10c-4 -2 -7 -5 -7 -10V6zM9 12l2.200 2.200L15 10.200"), EDIT("M4 20h4.200L19.500 8.700a1.900 1.900 0 0 0 0 -2.700l-1.500 -1.500a1.900 1.900 0 0 0 -2.700 0L4 15.800zM13.500 6.300l4.200 4.200"), WORD("M4 6h9M8.500 6v-2M11 6c-1 4 -3.500 7 -7 9M6 9.500c1.500 2.500 3.500 4 6 5M12.500 20l4 -9 4 9M14 17h5"), MUTE("M6 16V11a6 6 0 0 1 9 -5.200M18 11v5l1.500 2h-15M10 21h4M4 3l16 18"), SYNC("M19 12a7 7 0 0 1 -12.500 4.300M5 12a7 7 0 0 1 12.500 -4.300M18 4v4h-4M6 20v-4h4"), RUPEE("M7 4h10M7 8.500h10M7 4c7 0 7 9 0 9l7 7"), BIN("M5 7h14M9 7V4h6v3M7 7l1 13h8l1 -13"), CAR("M4 16v-3.5l2 -5.5h12l2 5.500v3.500zM4 12.500h16M7 16v2.500M17 16v2.500"), WAY("M20 4L4 10.500l7 2.500 2.500 7z"), CAL("M5 6h14v14H5zM5 10h14M9 3.500v4M15 3.500v4"), CLIP("M8 5H6v16h12V5h-2M9 3.500h6v3H9zM9 12h6M9 16h4"), SELF("M8 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0M4.500 20.500c.8 -4 3.500 -6 7.500 -6s6.700 2 7.500 6"), CALM("M4 9c2.700 -2.500 5.300 -2.500 8 0s5.300 2.500 8 0M4 15h16"), CHAT("M5.500 4.500h13a2 2 0 0 1 2 2v7.500a2 2 0 0 1 -2 2H12l-4.500 4v-4h-2a2 2 0 0 1 -2 -2v-7.500a2 2 0 0 1 2 -2zM8 8.700h8M8 12h5"), GO("M9 5l7 7 -7 7");
    val path: Path by lazy { PathParser().parsePathString(d).toPath() }
}
@Composable fun Icon(i: Ic, m: Modifier = Modifier, size: Dp = 22.dp, c: Color = LocalPal.current.ink, w: Float = 2f) = Canvas(m.size(size * LocalDensity.current.fontScale.coerceIn(1f, 1.35f))) { scale(this.size.width / 24f, Offset.Zero) { drawPath(i.path, c, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round)) } }

fun toneIcon(t: Tone) = when (t) { Tone.OK -> Ic.CHECK; Tone.LATE -> Ic.CLOCK; Tone.BAD -> Ic.X; Tone.NEW -> Ic.STAR; Tone.NONE -> Ic.ASK }
fun toneOf(k: Kind) = when (k) { Kind.CANCELLED, Kind.PARTLY -> Tone.BAD; Kind.DELAYED, Kind.RESCHEDULED, Kind.DIVERTED, Kind.REGULATED, Kind.BLOCK -> Tone.LATE; Kind.RESTORED -> Tone.OK; Kind.SPECIAL, Kind.PLATFORM -> Tone.NEW; Kind.NOTICE -> Tone.NONE }
fun kindIcon(k: Kind) = when (k) { Kind.CANCELLED, Kind.PARTLY -> Ic.X; Kind.DELAYED, Kind.RESCHEDULED, Kind.REGULATED -> Ic.CLOCK; Kind.DIVERTED -> Ic.SWAP; Kind.SPECIAL -> Ic.STAR; Kind.RESTORED -> Ic.CHECK; Kind.PLATFORM -> Ic.BOARD; Kind.BLOCK -> Ic.WARN; Kind.NOTICE -> Ic.DOC }
/** A state is always a shape and a word, never a colour alone. */
@Composable fun Tag(t: Tone, word: String, m: Modifier = Modifier) = Row(m, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Icon(toneIcon(t), size = 18.dp, c = LocalPal.current.of(t), w = 2.6f); if (word.any(Char::isDigit) && word.length < 24) Roll(word, size = 15.5f, w = 700, c = LocalPal.current.of(t)) else if (word.isNotEmpty()) Txt(word, size = 15.5f, w = 700, c = LocalPal.current.of(t)) }

// ---- Pieces
/** A card. [edge] marks the few that cannot wait. */
@Composable fun Card(m: Modifier = Modifier, edge: Color? = null, onClick: (() -> Unit)? = null, tight: Boolean = false, strip: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) { val p = LocalPal.current; val s = RoundedCornerShape(18.dp); val src = remember { MutableInteractionSource() }; val navy = Color(0xff0a2a50)
    Column(m.fillMaxWidth().padding(bottom = if (tight) 8.dp else 10.dp).then(if (onClick != null) Modifier.give(src) else Modifier).then(if (p.day) Modifier.shadow(6.dp, s, ambientColor = navy.copy(alpha = .35f), spotColor = navy.copy(alpha = .35f)) else Modifier).clip(s).background(p.card).then(if (p.day) Modifier else Modifier.border(1.dp, p.line, s)).then(if (onClick != null) Modifier.clickable(src, LocalIndication.current, role = Role.Button, onClick = onClick) else Modifier)) { strip?.invoke(); Column(Modifier.fillMaxWidth().padding(14.dp, if (tight) 9.dp else 14.dp), content = content) } }
@Composable fun Line(icon: Ic?, title: String, sub: String? = null, m: Modifier = Modifier, last: Boolean = false, onClick: (() -> Unit)? = null, end: @Composable (() -> Unit)? = null) {
    val p = LocalPal.current
    Row(m.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).drawBehind { if (!last) drawLine(p.line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }.heightIn(min = 58.dp).padding(vertical = 9.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if (icon != null) Icon(icon, c = p.act); Column(Modifier.weight(1f)) { Txt(title, size = 17f, w = 600, lh = 1.18f); if (!sub.isNullOrEmpty()) Dim(sub) }; end?.invoke()
    }
}
/** The small square behind an icon, in the colour of what it stands for. */
@Composable fun Tile(i: Ic, c: Color = LocalPal.current.act, size: Dp = 36.dp, round: Boolean = false) { val k = LocalDensity.current.fontScale.coerceIn(1f, 1.35f); Box(Modifier.size(size * k).clip(if (round) CircleShape else RoundedCornerShape(11.dp)).background(c.copy(alpha = .15f)), Alignment.Center) { Icon(i, size = size * .56f, c = c, w = 2.2f) } }
/** One line of a grouped card: a tile, a name, and how things stand right now on the right. */
@Composable fun Row2(icon: Ic, title: String, sub: String? = null, state: String? = null, tone: Tone = Tone.NONE, last: Boolean = false, onClick: () -> Unit) { val p = LocalPal.current; val large = LocalDensity.current.fontScale > 1.3f
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).drawBehind { if (!last) drawLine(p.line, Offset(62.dp.toPx(), size.height), Offset(size.width, size.height), 1.dp.toPx()) }.heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 9.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Tile(icon)
        Column(Modifier.weight(1f)) { Txt(title, size = 17f, w = 600, lh = 1.18f); if (!sub.isNullOrEmpty()) Dim(sub); if (large && state != null) Txt(state, size = 15f, w = 700, c = p.of(tone)) }; if (!large && state != null) Txt(state, Modifier.widthIn(max = 116.dp), 15f, 700, p.of(tone), align = TextAlign.End); Icon(Ic.GO, size = 16.dp, c = p.dim) } }
/** Rows that belong together, on one card. */
@Composable fun Group(content: @Composable ColumnScope.() -> Unit) { val p = LocalPal.current; val s = RoundedCornerShape(18.dp); val navy = Color(0xff0a2a50); Column(Modifier.fillMaxWidth().padding(bottom = 14.dp).then(if (p.day) Modifier.shadow(6.dp, s, ambientColor = navy.copy(alpha = .35f), spotColor = navy.copy(alpha = .35f)) else Modifier).clip(s).background(p.card).then(if (p.day) Modifier else Modifier.border(1.dp, p.line, s)), content = content) }
@Composable fun Switch(on: Boolean) { val p = LocalPal.current; val still = LocalStill.current; val x by animateDpAsState(if (on) 24.dp else 4.dp, if (still) snap() else spring(.7f, 700f), label = "switch"); val c by animateColorAsState(if (on) p.act else p.line, if (still) snap() else spring(), label = "switchColour"); Box(Modifier.size(52.dp, 32.dp).clip(RoundedCornerShape(16.dp)).background(c)) { Box(Modifier.offset(x, 4.dp).size(24.dp).clip(CircleShape).background(Color.White), Alignment.Center) { if (on) Icon(Ic.CHECK, size = 14.dp, c = Color(0xff0b5c9e), w = 3.4f) } } }
@Composable fun Toggle(icon: Ic?, title: String, sub: String?, on: Boolean, last: Boolean = false, set: (Boolean) -> Unit) { val f = feel(); Line(icon, title, sub, Modifier.toggleable(on, role = Role.Switch, onValueChange = { f.turn(it); set(it) }), last) { Switch(on) } }
/** Lets a row that scrolls sideways run to the very edges of the screen, past the margin of the page. */
fun Modifier.bleed(by: Dp = 16.dp) = layout { m, c -> val e = by.roundToPx(); val q = m.measure(c.copy(minWidth = (c.minWidth + 2 * e).coerceAtMost(c.maxWidth + 2 * e), maxWidth = c.maxWidth + 2 * e)); layout(q.width - 2 * e, q.height) { q.place(-e, 0) } }
/** Fades a sideways row where there is more to come, instead of cutting it. */
fun Modifier.fadeEnds(st: ScrollState, by: Dp = 24.dp) = graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent { drawContent(); val w = by.toPx(); val a = (st.value / w).coerceIn(0f, 1f); val b = ((st.maxValue - st.value) / w).coerceIn(0f, 1f)
    if (a > 0) drawRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 1 - a), Color.Black), 0f, w), size = Size(w, size.height), blendMode = BlendMode.DstIn); if (b > 0) drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Black.copy(alpha = 1 - b)), size.width - w, size.width), Offset(size.width - w, 0f), Size(w, size.height), blendMode = BlendMode.DstIn) }
/** Brings the chosen one of a sideways row to where [at] says, at once the first time and gliding after that. */
@Composable fun Bring(st: ScrollState, key: Any?, spot: () -> Int?) { val still = LocalStill.current; var seen by remember { mutableStateOf(false) }; LaunchedEffect(key) { val x = snapshotFlow { spot()?.takeIf { st.maxValue in 0 until Int.MAX_VALUE } }.filterNotNull().first(); if (seen && !still) st.animateScrollTo(x.coerceAtLeast(0), tween(300, easing = Ease)) else st.scrollTo(x.coerceAtLeast(0)); seen = true } }
@Composable fun <T> Chips(all: List<Pair<T, String>>, now: T?, m: Modifier = Modifier, label: String = "", pick: (T) -> Unit) { val p = LocalPal.current; val st = rememberScrollState(); val f = feel(); val spots = remember(all.size) { mutableStateMapOf<Int, Int>() }; val i = all.indexOfFirst { it.first == now }; val still = LocalStill.current
    Bring(st, i to all.size) { if (i < 0) 0 else spots[i] }
    Row(m.bleed().fillMaxWidth().fadeEnds(st).horizontalScroll(st).padding(horizontal = 16.dp, vertical = 3.dp).semantics { if (label.isNotEmpty()) contentDescription = label }, Arrangement.spacedBy(6.dp)) { all.forEachIndexed { k, (v, w) -> val on = v == now; val s = RoundedCornerShape(24.dp); val src = remember { MutableInteractionSource() }; val c by animateColorAsState(if (on) p.act else p.card, if (still) snap() else tween(150), label = "chip"); val ink by animateColorAsState(if (on) p.on else p.ink, if (still) snap() else tween(150), label = "chipInk"); val rim by animateColorAsState(if (on) p.act else p.line, if (still) snap() else tween(150), label = "chipRim")
        Box(Modifier.onPlaced { val x = it.positionInParent().x.toInt(); if (spots[k] != x) spots[k] = x }.give(src).heightIn(min = 48.dp).clip(s).background(c).border(1.dp, rim, s).selectable(on, src, LocalIndication.current, role = Role.RadioButton) { f.tick(); pick(v) }.padding(horizontal = 15.dp, vertical = 8.dp), Alignment.Center) { Txt(w, size = 16f, w = 600, c = ink) } } } }
/** A small button that opens something or takes something away. */
@Composable fun Pick(text: String, icon: Ic, on: Boolean, say: String = text, onClick: () -> Unit) { val p = LocalPal.current; val s = RoundedCornerShape(24.dp); val src = remember { MutableInteractionSource() }; val f = feel(); Row(Modifier.give(src).heightIn(min = 44.dp).clip(s).background(if (on) p.act.copy(alpha = .16f) else p.card).border(1.dp, if (on) p.act else p.line, s).clickable(src, LocalIndication.current, role = Role.Button) { f.tick(); onClick() }.semantics { contentDescription = say }.padding(14.dp, 7.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(icon, size = 17.dp, c = p.act, w = 2.3f); Txt(text, size = 15.5f, w = 600, c = if (on) p.act else p.ink) } }
/** Scrolls something into view when it appears because of a tap, so that the answer to the tap is never below the edge. */
fun Modifier.comeUp(on: Boolean): Modifier = composed { val r = remember { BringIntoViewRequester() }; val tabs = with(LocalDensity.current) { LocalTabs.current.toPx() }; var size by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }; LaunchedEffect(on) { if (on) { withFrameNanos { }; withFrameNanos { }; r.bringIntoView(androidx.compose.ui.geometry.Rect(0f, 0f, size.width.toFloat(), size.height + tabs)) } }; onSizeChanged { size = it }.bringIntoViewRequester(r) }
/** Several choices at once, such as days. One line while the letters are normal, more when they are large. */
@Composable fun Toggles(all: List<String>, on: (Int) -> Boolean, tap: (Int) -> Unit) { val p = LocalPal.current; val normal = LocalDensity.current.fontScale < 1.2f; val s = RoundedCornerShape(24.dp); val f = feel()
    val one: @Composable (Int, Modifier) -> Unit = { i, m -> val o = on(i); val src = remember { MutableInteractionSource() }; Box(m.give(src).heightIn(min = 48.dp).clip(s).background(if (o) p.act else p.card).border(1.dp, if (o) p.act else p.line, s).toggleable(o, src, LocalIndication.current, role = Role.Checkbox) { f.turn(!o); tap(i) }.padding(horizontal = if (normal) 1.dp else 15.dp, vertical = 8.dp), Alignment.Center) { Txt(all[i], size = if (normal) 15f else 16f, w = 600, c = if (o) p.on else p.ink) } }
    if (normal) Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), Arrangement.spacedBy(4.dp)) { for (i in all.indices) one(i, Modifier.weight(1f)) } else FlowRow(Modifier.padding(vertical = 3.dp), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) { for (i in all.indices) one(i, Modifier) } }
/** Three kinds of button. The one thing this page is for is a lit pill; [alt] is a quiet second choice; [alt] with [danger] is a plain line of words. */
@Composable fun Btn(text: String, m: Modifier = Modifier, icon: Ic? = null, alt: Boolean = false, danger: Boolean = false, enabled: Boolean = true, busy: Boolean = false, top: Dp = 12.dp, onClick: () -> Unit) { val p = LocalPal.current; val s = RoundedCornerShape(27.dp); val src = remember { MutableInteractionSource() }; val main = if (danger) p.bad else p.act; val lit = !alt; val row = alt && danger; val ink = if (!enabled && !busy) p.dim else if (alt) main else p.on
    val face = if (row) Modifier else if (alt) Modifier.clip(s).background(if (enabled || busy) main.copy(alpha = .13f) else p.line.copy(alpha = .6f)) else if (!enabled && !busy) Modifier.clip(s).background(p.line) else Modifier.shadow(10.dp, s, ambientColor = main.copy(alpha = .5f), spotColor = main.copy(alpha = .5f)).clip(s).background(Brush.verticalGradient(listOf(lerp(main, Color.White, .10f), main))).drawBehind { val y = .75.dp.toPx(); drawLine(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = .4f), Color.Transparent)), Offset(18.dp.toPx(), y), Offset(size.width - 18.dp.toPx(), y), 1.dp.toPx()) }
    Row(m.fillMaxWidth().padding(top = if (row) 4.dp else top).give(src).then(face).clickable(src, LocalIndication.current, enabled && !busy, role = Role.Button, onClick = onClick).heightIn(min = if (lit) 54.dp else 48.dp).padding(horizontal = if (row) 0.dp else 16.dp, vertical = 9.dp), if (row) Arrangement.spacedBy(12.dp) else Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { if (busy) Runner(Modifier.width(26.dp), ink) else if (icon != null) Icon(icon, c = ink); Txt(text, size = if (lit) 17f else 16f, w = 700, c = ink, align = if (row) TextAlign.Start else TextAlign.Center, lh = 1.15f) } }
/** Two buttons side by side, or one above the other when the letters are large. */
@Composable fun Two(a: @Composable (Modifier) -> Unit, b: @Composable (Modifier) -> Unit) { if (LocalDensity.current.fontScale > 1.3f) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { a(Modifier); b(Modifier) } else Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) { a(Modifier.weight(1f).fillMaxHeight()); b(Modifier.weight(1f).fillMaxHeight()) } }
@Composable fun Note(text: String, tone: Tone = Tone.LATE, title: String? = null, m: Modifier = Modifier, icon: Ic = when (tone) { Tone.OK -> Ic.CHECK; Tone.NEW -> Ic.STAR; Tone.NONE -> Ic.ASK; else -> Ic.WARN }, onClick: (() -> Unit)? = null) { val p = LocalPal.current; val s = RoundedCornerShape(14.dp); val c = p.of(tone); val src = remember { MutableInteractionSource() }; Row(m.fillMaxWidth().padding(bottom = 12.dp).then(if (onClick != null) Modifier.give(src) else Modifier).clip(s).background(c.copy(alpha = .13f).compositeOver(p.card)).border(1.dp, c.copy(alpha = .55f), s).then(if (onClick != null) Modifier.clickable(src, LocalIndication.current, role = Role.Button, onClick = onClick) else Modifier).padding(13.dp, 11.dp), Arrangement.spacedBy(10.dp)) { Icon(icon, Modifier.padding(top = 1.dp), 19.dp, c, 2.3f); Column(Modifier.weight(1f)) { if (title != null) Txt(title, size = 15.5f, w = 700); if (text.isNotEmpty()) Txt(text, size = 15.5f) }; if (onClick != null) Icon(Ic.GO, Modifier.align(Alignment.CenterVertically), 16.dp, p.dim) } }
/** Who says so: a shield for the railway itself, plain grey for others, and a broken outline for what nobody has confirmed. */
@Composable fun Badge(s: Source, m: Modifier = Modifier) { val p = LocalPal.current; val own = s.label == Label.OFFICIAL; val loose = s.label == Label.UNCONFIRMED; val c = if (own) p.ok else p.none
    Row(m.then(if (loose) Modifier.drawBehind { drawRoundRect(c, cornerRadius = CornerRadius(13.dp.toPx()), style = Stroke(1.3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())))) } else Modifier.clip(RoundedCornerShape(13.dp)).background(c.copy(alpha = .13f))).padding(horizontal = 9.dp, vertical = 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Icon(if (own) Ic.SHIELD else if (loose) Ic.ASK else Ic.CHAT, size = 15.dp, c = c, w = 2.3f); Txt(Age.label(s.label) + ", " + s.name, size = 14f, w = 600, c = c, lh = 1.15f) } }
@Composable fun Act(icon: Ic, text: String, m: Modifier = Modifier, on: Boolean = false, low: Boolean = false, onClick: () -> Unit) { val p = LocalPal.current; val src = remember { MutableInteractionSource() }; Column(m.give(src).clip(RoundedCornerShape(14.dp)).background(p.act.copy(alpha = if (on) .32f else .13f)).clickable(src, LocalIndication.current, role = Role.Button, onClick = onClick).heightIn(min = if (low) 58.dp else 66.dp).padding(5.dp, if (low) 6.dp else 10.dp), Arrangement.spacedBy(if (low) 3.dp else 5.dp, Alignment.Top), Alignment.CenterHorizontally) { Icon(icon, c = p.act); Txt(text, size = 14f, w = 600, align = TextAlign.Center, lh = 1.1f) } }
/** A part of a page that opens in place. Closed, it says in one line what is inside. */
@Composable fun Fold(title: String, note: String?, key: String, content: @Composable ColumnScope.() -> Unit) { var open by rememberSaveable(key) { mutableStateOf(false) }; val p = LocalPal.current; val still = LocalStill.current; val k by animateFloatAsState(if (open) 90f else 0f, if (still) snap() else tween(180), label = "fold"); val f = feel(); val word = if (open) t("Open", "திறந்துள்ளது") else t("Closed", "மூடியுள்ளது")
    Row(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { f.tick(); open = !open }.semantics { stateDescription = word }.heightIn(min = 58.dp).padding(vertical = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Txt(title, size = 16.5f, w = 700, lh = 1.18f); if (!note.isNullOrEmpty()) Dim(note, size = 14.5f) }; Icon(Ic.GO, Modifier.graphicsLayer { rotationZ = k }, 16.dp, p.dim) }
    if (open) Column(Modifier.fillMaxWidth().padding(bottom = 6.dp), content = content) }
/** Two to four things to do with what stands above, in one row, or two by two when the letters are large. */
class Do(val icon: Ic, val text: String, val on: Boolean = false, val go: () -> Unit)
@Composable fun Acts(l: List<Do>, m: Modifier = Modifier, low: Boolean = false) { val per = if (l.size > 2 && LocalDensity.current.fontScale > 1.3f) 2 else l.size.coerceAtLeast(1); Column(m.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { l.chunked(per).forEach { r -> Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) { r.forEach { Act(it.icon, it.text, Modifier.weight(1f).fillMaxHeight(), it.on, low, it.go) }; repeat(per - r.size) { Spacer(Modifier.weight(1f)) } } } } }
@Composable fun Field(value: String, set: (String) -> Unit, hint: String, m: Modifier = Modifier, keys: KeyboardOptions = KeyboardOptions.Default, acts: KeyboardActions = KeyboardActions.Default, secret: VisualTransformation = VisualTransformation.None, single: Boolean = true, label: String? = null) { val p = LocalPal.current; val s = RoundedCornerShape(16.dp)
    Column(m.fillMaxWidth()) { if (label != null) Lab(label)
        BasicTextField(value, set, Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(s).background(p.card).border(1.5.dp, p.dim, s).padding(14.dp, 14.dp).semantics { contentDescription = label ?: hint }, textStyle = TextStyle(color = p.ink, fontSize = 17.sp, fontFamily = fontOf(false)), singleLine = single, keyboardOptions = keys, keyboardActions = acts, visualTransformation = secret, cursorBrush = SolidColor(p.act)) { inner -> Box { if (value.isEmpty()) Txt(hint, c = p.dim, size = 17f, max = 1); inner() } } } }

// ---- Things that move while you look
/** Progress of a train: solid when reported, a dashed ring when only the timetable knows. It draws itself once, then follows the train. */
@Composable fun Prog(left: String, right: String, f: Float, tone: Tone, dot: Boolean, ghost: Boolean, fresh: Boolean = dot && !ghost) { val p = LocalPal.current; val still = LocalStill.current; val c = p.of(tone); var was by rememberSaveable { mutableFloatStateOf(0f) }; val v = remember { Animatable(if (still) f else was) }
    LaunchedEffect(f, still) { if (still) v.snapTo(f) else v.animateTo(f, tween(if (was == 0f) 700 else 600, easing = Ease)); was = f }
    val glow = if (still || !fresh) null else rememberInfiniteTransition(label = "breath").animateFloat(.5f, .9f, infiniteRepeatable(tween(1200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath")
    Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Roll(left, size = 19f, w = 700)
        Canvas(Modifier.weight(1f).height(18.dp)) { val y = size.height / 2; val h = 4.dp.toPx(); val r = CornerRadius(h); drawRoundRect(p.line, Offset(0f, y - h / 2), Size(size.width, h), r); if (dot) { val x = (size.width * v.value).coerceIn(7.dp.toPx(), size.width - 7.dp.toPx()); drawRoundRect(Brush.horizontalGradient(listOf(c.copy(alpha = 0f), c), 0f, x), Offset(0f, y - h / 2), Size(x, h), r)
            if (ghost) drawCircle(c, 6.dp.toPx(), Offset(x, y), style = Stroke(2.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))) else { drawCircle(Brush.radialGradient(listOf(c.copy(alpha = glow?.value ?: .7f), c.copy(alpha = 0f)), Offset(x, y), 14.dp.toPx()), 14.dp.toPx(), Offset(x, y)); drawCircle(c, 7.dp.toPx(), Offset(x, y)); drawCircle(Color.White, 4.dp.toPx(), Offset(x, y)) } } }
        Roll(right, size = 19f, w = 700) } }
/** Numbers whose digits roll when they change, like the boards at a station. A screen reader hears the finished number only. */
@Composable fun Roll(s: String, m: Modifier = Modifier, size: Float = 16f, w: Int = 400, c: Color = LocalPal.current.ink, tight: Boolean = false, lh: Float = 1.3f, shadow: Boolean = false) { if (LocalStill.current) { Txt(s, m, size, w, c, tight, tab = true, lh = lh, shadow = shadow); return }
    val parts = remember(s) { Regex("\\d|\\D+").findAll(tie(s)).map { it.value }.toList() }
    Row(m.clearAndSetSemantics { text = AnnotatedString(s) }) { parts.forEachIndexed { i, ch -> key(parts.size - i) { AnimatedContent(ch, transitionSpec = { (slideInVertically(tween(320, easing = Ease)) { it * 2 / 3 } + fadeIn(tween(220))) togetherWith (slideOutVertically(tween(320, easing = Ease)) { -it * 2 / 3 } + fadeOut(tween(180))) using SizeTransform(clip = false) }, label = "digit") { d -> Txt(d, size = size, w = w, c = c, tight = tight, tab = true, lh = lh, shadow = shadow) } } } } }
/** The little comet that runs while the app is waiting for an answer. */
@Composable fun Runner(m: Modifier = Modifier, c: Color = LocalPal.current.act) { val k = if (LocalStill.current) null else rememberInfiniteTransition(label = "runner").animateFloat(0f, 1f, infiniteRepeatable(tween(1200, easing = FastOutSlowInEasing)), label = "runner")
    Canvas(m.height(12.dp)) { val y = size.height / 2; val w = 2.dp.toPx(); drawLine(c.copy(alpha = .22f), Offset(0f, y), Offset(size.width, y), w, StrokeCap.Round); val tail = minOf(36.dp.toPx(), size.width * .6f); val x = (size.width + tail) * (k?.value ?: .55f); val a = (x - tail).coerceIn(0f, size.width); val b = x.coerceIn(0f, size.width); if (b > a) drawLine(Brush.horizontalGradient(listOf(c.copy(alpha = 0f), c), x - tail, x), Offset(a, y), Offset(b, y), 3.dp.toPx(), StrokeCap.Round); if (x <= size.width) drawCircle(c, 3.5.dp.toPx(), Offset(x, y)) } }
/** Two cards that are still to be filled in, with a light passing over them. */
@Composable fun Bones(n: Int = 2) { val p = LocalPal.current; val k = if (LocalStill.current) null else rememberInfiniteTransition(label = "bones").animateFloat(-1f, 2f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "bones"); val s = RoundedCornerShape(8.dp)
    Column(Modifier.fillMaxWidth().padding(top = 6.dp).clearAndSetSemantics {}) { repeat(n) { Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(18.dp)).background(p.card).drawWithContent { drawContent(); k?.let { val x = size.width * it.value; val w = size.width * .5f; drawRect(Brush.horizontalGradient(listOf(Color.Transparent, p.card.copy(alpha = .65f), Color.Transparent), x, x + w), Offset(x, 0f), Size(w, size.height)) } }.padding(14.dp), Arrangement.spacedBy(10.dp)) { for ((w, h) in listOf(.62f to 18.dp, 1f to 6.dp, .8f to 13.dp)) Box(Modifier.fillMaxWidth(w).height(h).clip(s).background(p.line.copy(alpha = .6f))) } } } }
/** Waiting, said and shown. Quick answers never get to see it. */
@Composable fun Wait(what: String = t("Asking the server", "சர்வரைக் கேட்கிறது"), bones: Int = 2) { val still = LocalStill.current; var on by remember { mutableStateOf(still) }; LaunchedEffect(Unit) { delay(150); on = true }; if (on) Column(Modifier.fillMaxWidth().padding(top = 12.dp)) { Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Runner(Modifier.width(if (LocalDensity.current.fontScale > 1.3f) 60.dp else 120.dp)); Txt(what, Modifier.weight(1f), w = 600) }; if (bones > 0) Bones(bones) } }

/** Pieces of a page come in one after another, the first at once. Only when the page opens, never while scrolling. */
@Composable fun rememberRise(): Animatable<Float, AnimationVector1D> { val still = LocalStill.current; val k = remember { Animatable(if (still) 1f else 0f) }; LaunchedEffect(Unit) { if (!still) k.animateTo(1f, tween(410, easing = LinearEasing)) }; return k }
fun Modifier.enter(k: Animatable<Float, AnimationVector1D>, i: Int) = graphicsLayer { val ms = k.value * 410 - 30 * i.coerceAtMost(5); alpha = (ms / 120).coerceIn(0f, 1f); translationY = (1 - Ease.transform((ms / 260).coerceIn(0f, 1f))) * 16.dp.toPx() }
@Composable private fun LazyItemScope.Enters(k: Animatable<Float, AnimationVector1D>, still: Boolean, i: Int, f: @Composable LazyItemScope.() -> Unit) { val s = this; Column((if (still) Modifier else Modifier.animateItem()).fillMaxWidth().then(if (i > 9) Modifier else Modifier.enter(k, i))) { s.f() } }
/** Wraps every row of a list so that it enters in turn, and glides to its new place when the list changes. */
class Entering(private val to: LazyListScope, private val rise: Animatable<Float, AnimationVector1D>, private val still: Boolean) : LazyListScope by to {
    private var n = 0
    override fun item(key: Any?, contentType: Any?, content: @Composable LazyItemScope.() -> Unit) { val i = n++; val k = rise; val st = still; to.item(key, contentType) { Enters(k, st, i, content) } }
    override fun items(count: Int, key: ((index: Int) -> Any)?, contentType: (index: Int) -> Any?, itemContent: @Composable LazyItemScope.(index: Int) -> Unit) { val a = n; n += count; val k = rise; val st = still; to.items(count, key, contentType) { i -> Enters(k, st, a + i) { itemContent(i) } } }
}
