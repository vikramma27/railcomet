package io.github.vikramma27.railcomet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import railcomet.core.*

/** "Bay 5", "Cabin B" or "Row 9": the words for one part of a coach. */
fun bayWord(c: Coach, i: Int) = c.cabins.getOrNull(i)?.let { t("Cabin $it", "கேபின் $it") } ?: if (c.sleeps) t("Bay ${i + 1}", "பகுதி ${i + 1}") else t("Row ${i + 1}", "வரிசை ${i + 1}")
/** Lower, Middle, Upper: short enough to stand inside a berth. */
private fun shelf(s: Spot) = when (s.level) { 0 -> t("Lower", "கீழ்"); 1 -> t("Middle", "நடு"); else -> t("Upper", "மேல்") }

/** One berth or seat, seen from the aisle. Yours is lit, and those of the people on the same ticket are framed. */
@Composable private fun Place(b: Berth, word: String, mine: Boolean, near: Boolean, m: Modifier) { val p = LocalPal.current; val s = RoundedCornerShape(9.dp)
    Column(m.heightIn(min = 44.dp).clip(s).background(if (mine) Gold else if (near) Gold.copy(alpha = .16f) else p.ink.copy(alpha = if (p.day) .06f else .09f)).border(if (near && !mine) 2.dp else 1.dp, if (mine || near) Gold else p.line, s).padding(horizontal = 4.dp, vertical = 4.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Txt("${b.no}", size = 17f, w = 800, c = if (mine) GoldInk else p.ink, tab = true, lh = 1.1f); if (word.isNotEmpty()) Txt(word, size = 12.5f, w = 600, c = if (mine) GoldInk else p.dim, lh = 1.15f, align = TextAlign.Center) } }

/** The bay, cabin or row around a berth, the way it looks from the aisle: upper berths on top, side berths across the aisle. */
@Composable fun BayView(c: Coach, no: Int, with: Set<Int> = emptySet(), shared: Boolean = false) {
    val i = c.bays.indexOfFirst { b -> b.any { it.no == no } }; if (i < 0) return; val bay = c.bays[i]; val me = c.find(no)!!; val p = LocalPal.current; val near = bay.filter { it.no in with && it.no != no }
    val say = listOfNotNull(bayWord(c, i), me.spot?.let { t("Your place is number $no, ${it.word.lowercase()}", "உங்கள் இடம் எண் $no, ${it.word}") } ?: t("Your place is number $no", "உங்கள் இடம் எண் $no"), near.takeIf { it.isNotEmpty() }?.let { l -> t("With you: ", "உங்களுடன்: ") + l.joinToString(", ") { "${it.no}" } }).joinToString(". ")
    Column(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = say }, Arrangement.spacedBy(5.dp)) {
        if (c.sleeps) {
            val main = bay.filter { it.spot?.side != true }.groupBy { it.wall }.toSortedMap(); val side = bay.filter { it.spot?.side == true }.sortedByDescending { it.spot!!.level }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { main.values.forEachIndexed { k, l ->
                if (k > 0) Box(Modifier.width(20.dp).height(46.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xff8ecbff).copy(alpha = if (p.day) .45f else .28f)).border(1.dp, p.line, RoundedCornerShape(5.dp)))
                Column(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) { l.sortedByDescending { it.spot?.level ?: 0 }.forEach { b -> Place(b, b.spot?.let { shelf(it) } ?: "", b.no == no, b.no in with, Modifier.fillMaxWidth()) } } } }
            if (side.isNotEmpty()) { Aisle(); side.forEach { b -> Place(b, if (shared && b.no == no) t("Side lower, shared by two", "பக்கக் கீழ், இருவருக்கு") else when (b.spot) { Spot.SL -> t("Side lower", "பக்கக் கீழ்"); Spot.SM -> t("Side middle", "பக்க நடு"); else -> t("Side upper", "பக்க மேல்") }, b.no == no, b.no in with, Modifier.fillMaxWidth()) } }
        } else Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { bay.sortedBy { it.wall }.forEachIndexed { k, b -> if (k == c.left) Txt(t("Aisle", "நடை\nபாதை"), Modifier.padding(horizontal = 2.dp), 12.5f, 600, p.dim, align = TextAlign.Center, lh = 1.1f); Place(b, when (b.spot) { Spot.WS -> t("Window", "ஜன்னல்"); Spot.MS -> t("Middle", "நடு"); Spot.AS -> t("Aisle", "ஓரம்"); else -> "" }, b.no == no, b.no in with, Modifier.weight(1f).fillMaxHeight()) } }
    }
}
@Composable private fun Aisle() { val p = LocalPal.current; Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Box(Modifier.weight(1f).height(1.dp).background(p.line)); Txt(t("Aisle", "நடைபாதை"), size = 12.5f, w = 600, c = p.dim); Box(Modifier.weight(1f).height(1.dp).background(p.line)) } }

/** The whole coach from above, from number 1 to the last. It opens with your own part in the middle. */
@Composable fun CoachMap(c: Coach, no: Int? = null, with: Set<Int> = emptySet()) {
    val p = LocalPal.current; val k = LocalDensity.current.fontScale.coerceIn(1f, 1.6f); val mine = c.bays.indexOfFirst { b -> b.any { it.no == no } }; val sc = rememberScrollState(); val mid = remember(c) { mutableStateMapOf<Int, Int>() }
    if (mine >= 0) Bring(sc, no) { mid[mine]?.takeIf { sc.viewportSize > 0 }?.let { it - sc.viewportSize / 2 } }
    val cell: @Composable (Berth?, Modifier) -> Unit = { b, m -> val on = b != null && b.no == no; val near = b != null && b.no in with; Box(m.size((if (c.sleeps) 30 else 28).dp * k, 25.dp * k).then(if (b == null) Modifier else Modifier.clip(RoundedCornerShape(5.dp)).background(if (on) Gold else p.ink.copy(alpha = if (p.day) .07f else .1f)).border(if (near && !on) 2.dp else 0.dp, if (near && !on) Gold else Color.Transparent, RoundedCornerShape(5.dp))), Alignment.Center) { if (b != null) Txt("${b.no}", size = 13f, w = if (on) 800 else 600, c = if (on) GoldInk else p.ink, tab = true, lh = 1f) } }
    val door: @Composable () -> Unit = { Box(Modifier.height(IntrinsicSize.Max).padding(horizontal = 4.dp), Alignment.Center) { Txt(t("Doors", "கதவு"), size = 12.5f, w = 600, c = p.dim) } }
    val say = listOfNotNull(t("The whole coach, numbers 1 to ${c.berths.last().no}", "முழுப் பெட்டி, எண் 1 முதல் ${c.berths.last().no} வரை"), if (mine >= 0) t("yours is in ${bayWord(c, mine).lowercase()} of ${c.bays.size}", "உங்களுடையது ${bayWord(c, mine)}, மொத்தம் ${c.bays.size}") else null).joinToString(", ")
    Row(Modifier.bleed().fillMaxWidth().fadeEnds(sc).horizontalScroll(sc).padding(horizontal = 16.dp, vertical = 6.dp).clearAndSetSemantics { contentDescription = say }, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { door()
        c.bays.forEachIndexed { i, bay -> Column(Modifier.onPlaced { q -> val z = (q.positionInParent().x + q.size.width / 2).toInt(); if (mid[i] != z) mid[i] = z }.clip(RoundedCornerShape(9.dp)).border(if (i == mine) 1.5.dp else 1.dp, if (i == mine) Gold else p.line, RoundedCornerShape(9.dp)).padding(4.dp), Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally) {
            if (c.sleeps) { val walls = bay.filter { it.spot?.side != true }.groupBy { it.wall }.toSortedMap().values.toList(); val side = bay.filter { it.spot?.side == true }; val high = walls.maxOfOrNull { it.size } ?: 0
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { walls.forEach { l -> Column(verticalArrangement = Arrangement.spacedBy(3.dp)) { for (n in 0 until high) cell(l.getOrNull(n), Modifier) } } }
                if (side.isNotEmpty()) { Spacer(Modifier.height(5.dp)); Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { side.forEach { cell(it, Modifier) } } }
            } else bay.sortedBy { it.wall }.forEachIndexed { n, b -> if (n == c.left) Spacer(Modifier.height(9.dp)); cell(b, Modifier) } } }; door() }
}
