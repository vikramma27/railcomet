package railcomet.core

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import kotlin.math.abs

/** One word in a picture and the place where it stands. The longer side of the picture counts 2000. */
data class Ink(val s: String, val x: Float, val y: Float, val w: Float, val h: Float)
/** What a picture says about one special train. Whatever could not be read beyond doubt is missing. [leaves] and [arrives] are clock times, [plus] says how many days after its start it arrives. [stops] are stations on its way, in order, and need not be all. */
@Serializable data class Billed(val no: String, val from: String? = null, val to: String? = null, val dates: List<String> = emptyList(), val leaves: String? = null, val arrives: String? = null, val plus: Int? = null, val stops: List<String> = emptyList()) {
    val whole get() = from != null && to != null && dates.isNotEmpty() && leaves != null
}
/** Everything the pictures of one post say. [numbers] are the trains they name. [change] means that they speak of trains that already run: then nothing is claimed about any of them. */
@Serializable data class Gleaned(val trains: List<Billed> = emptyList(), val numbers: List<String> = emptyList(), val change: Boolean = false, val opens: String? = null) {
    /** Another look would not tell more. */
    val enough get() = trains.isNotEmpty() && trains.all { it.whole }
}

/**
 * Reads the pictures in which the railway announces special trains: cards with a number, a way, a day and two times, side by side or one below the other,
 * and tables of stops. Every picture is read several times in different ways. What the readings do not agree on, or what contradicts itself,
 * such as a date that is no Thursday although a Thursday is written beside it, is left out. Nothing is guessed.
 */
class PictureReader(private val stations: StationIndex) {
    /** Words that stand close together on one line. */
    internal class Bit(var s: String, var x0: Float, var y0: Float, var x1: Float, var y1: Float) {
        val cx get() = (x0 + x1) / 2; val cy get() = (y0 + y1) / 2; val h get() = y1 - y0; val w get() = x1 - x0
        fun copy() = Bit(s, x0, y0, x1, y1)
        fun add(o: Bit) { s = "$s ${o.s}"; x0 = minOf(x0, o.x0); y0 = minOf(y0, o.y0); x1 = maxOf(x1, o.x1); y1 = maxOf(y1, o.y1) }
    }
    /** Where a train's number stands. [prose]: it begins a sentence. */
    private class Mark(val no: String, val x: Float, val y: Float, val h: Float, val prose: Boolean)
    /** The part of a picture that belongs to one number. */
    private class Area(val no: String, val x0: Float, val y0: Float, val x1: Float, val y1: Float) { fun has(b: Bit) = b.cx > x0 && b.cx < x1 && b.cy > y0 && b.cy < y1 }
    private class Votes { private val m = HashMap<String, LinkedHashMap<Any, Int>>(); fun add(k: String, v: Any?) { if (v != null) m.getOrPut(k) { LinkedHashMap() }.merge(v, 1, Int::plus) }
        fun all(k: String) = m[k].orEmpty()
        /** What most readings say, if they are clearly more than those that say something else. */
        fun best(k: String, least: Int = 1): Any? { val l = all(k).entries.sortedByDescending { it.value }; val a = l.firstOrNull() ?: return null; val b = l.getOrNull(1)?.value ?: 0; return a.key.takeIf { a.value >= least && a.value > b && a.value >= 2 * b } } }

    /** [pictures]: for each picture its readings, each a list of words. [told]: train numbers that the text of the post gives; those need no second reading. */
    fun read(pictures: List<List<List<Ink>>>, published: Instant?, told: Collection<String> = emptyList()): Gleaned {
        val votes = LinkedHashMap<String, Votes>(); val named = HashMap<String, Int>(); val both = LinkedHashSet<Pair<String, String>>(); val calls = HashMap<String, Votes>(); val other = Votes(); var change = 0; var span = false
        for (picture in pictures) {
            val looks = picture.map(::bits); val marks = marks(looks); val areas = areas(marks, looks); val words = looks.map { l -> blocks(l).map { it.s } }
            for (l in looks) for (b in l) { val n = numbers(b.s); if (n.size == 2) both += n[0] to n[1]; for (x in n + LISTED.findAll(b.s).flatMap { NUM.findAll(it.value) }.map { it.value }) named.merge(x, 1, Int::plus) }
            if (words.count { w -> CHANGE.containsMatchIn(w.joinToString(" ")) } > 0) change++; if (words.any { w -> PERIOD.containsMatchIn(w.joinToString(" ")) }) span = true
            for (w in words) for (s in w) if (Regex("(?i)reservation|booking").containsMatchIn(s)) other.add("opens", NoticeParser.opening(s, published))
            for (a in areas) for (l in looks) hear(votes.getOrPut(a.no) { Votes() }, blocks(l.filter { a.has(it) }).map { it.s }, published)
            // A table of stops: what is read as a station in most readings.
            if (looks.any { l -> l.count { ROW.containsMatchIn(it.s) } > 2 }) { val v = Votes(); for (l in looks) l.flatMap { b -> names(b.s) }.distinct().forEach { v.add(it, "") }; for (n in marks.map { it.no }.distinct()) { val o = calls.getOrPut(n) { Votes() }; for (s in stations.all) if (v.all(s.code).values.sum() > 1) o.add("at", s.code) } }
        }
        val sure = votes.filterKeys { (named[it] ?: 0) > 1 || it in told }; val out = sure.map { (no, v) ->
            val way = v.best("way") as? Pair<*, *>; val n = v.best("services") as? Int; val w = v.best("days"); val days = v.all("dates").filterKeys { d -> val l = (d as List<*>).map { LocalDate.parse(it as String) }; (w == null || l.map { it.dayOfWeek.value }.toSortedSet().toList() == w) && (n == null || l.size == n) }.entries.sortedByDescending { it.value }
            val date = days.firstOrNull()?.takeIf { (it.value > 1 || w != null) && it.value > (days.getOrNull(1)?.value ?: 0) }?.key as? List<*>
            // Under "From" and "To" stand the first and the last day. With one weekday beside them they mean every week in between, otherwise the days stay open.
            val runs = date.orEmpty().map { it as String }.let { l -> if (!span || l.size != 2) l else { val (p, q) = l.map(LocalDate::parse); if ((w as? List<*>)?.size == 1 && p.plusDays(200) > q) generateSequence(p) { it.plusDays(7) }.takeWhile { it <= q }.map { it.toString() }.toList() else emptyList() } }
            // Read once on the card is not enough, unless the table of stops says the same.
            fun time(k: String) = (v.best(k, 2) ?: v.best(k)?.takeIf { it in v.all("$k in the table") }) as? String
            Billed(no, way?.first as? String, way?.second as? String, runs, time("dep"), time("arr"), v.best("plus") as? Int)
        }.associateBy { it.no }.toMutableMap()
        // A train and its return: when only one of the two ways could be read, the other one is the same way back.
        for ((a, b) in both) { val x = out[a] ?: continue; val y = out[b] ?: continue; if (x.from != null && y.from == null) out[b] = y.copy(from = x.to, to = x.from) else if (y.from != null && x.from == null) out[a] = x.copy(from = y.to, to = y.from) }
        val trains = out.values.filter { it.from != null || it.dates.isNotEmpty() || it.leaves != null }.map { x -> x.copy(stops = along(x, calls[x.no]?.all("at")?.keys.orEmpty().map { it as String })) }.sortedBy { x -> both.indexOfFirst { it.first == x.no }.let { if (it >= 0) "$it${x.no}" else "9${x.no}" } }
        return Gleaned(trains, named.filterValues { it > 1 }.keys.sorted(), change > 0, other.best("opens") as? String)
    }
    private fun km(p: Station, q: Station) = Geo.km(p.lat, p.lon, q.lat, q.lon)
    /** Stations between the two ends, in the order in which the train comes by. */
    private fun along(x: Billed, l: List<String>): List<String> {
        val a = stations[x.from] ?: return emptyList(); val z = stations[x.to] ?: return emptyList(); val far = km(a, z)
        val mid = l.filter { it != a.code && it != z.code }.mapNotNull { stations[it] }.filter { km(a, it) + km(it, z) < 1.8 * far + 60 }.sortedBy { km(a, it) - km(it, z) }.map { it.code }; return listOf(a.code) + mid + z.code
    }
    /** One reading of the part that belongs to one train. */
    private fun hear(v: Votes, l: List<String>, published: Instant?) {
        val all = l.joinToString(" "); v.add("way", told(all)); SERVICES.find(all)?.let { v.add("services", it.groupValues[1].toInt()) }; val dated = MONTHLY.containsMatchIn(all) && l.none { TABLE.containsMatchIn(it) }
        for (s in l) {
            ROWS.findAll(s).forEach { m -> v.add(if (m.groupValues[3].startsWith("D")) "dep in the table" else "arr in the table", m.groupValues[1] + ":" + m.groupValues[2]) }
            v.add("way", way(s)); if (dated) v.add("days", weekdays(s)); v.add("dep", clock(s, DEP, ARR)); v.add("arr", clock(s, ARR, DEP))
            if (!Regex("(?i)arriv").containsMatchIn(s) || Regex("(?i)dep").containsMatchIn(s)) v.add("dates", dates(s, published)); if (!TABLE.containsMatchIn(s)) LATER.find(s)?.let { m -> v.add("plus", when (m.groupValues[1].lowercase().take(3)) { "sam" -> 0; "nex", "sec" -> 1; "thi" -> 2; else -> 3 }) }
        }
    }

    // ---- From words to lines, from lines to blocks
    internal fun bits(words: List<Ink>): List<Bit> {
        val out = ArrayList<Bit>(); for (w in words.map { it.copy(s = it.s.trim()) }.filter { it.s.isNotEmpty() && it.h <= 140 }.sortedBy { it.x }) {
            val sign = w.s.none { it.isLetterOrDigit() }; if (sign && !JOIN.matches(w.s) && w.s != "|" && w.s != "&") continue; if (!sign && w.h < 9) continue; val cy = w.y + w.h / 2; val b = Bit(w.s, w.x, w.y, w.x + w.w, w.y + w.h)
            val at = if (w.s == "|") null else out.filter { g -> val h = if (sign) g.h else minOf(g.h, w.h); val gap = w.x - g.x1; gap >= -h * .5f && gap <= 1.35f * maxOf(g.h, if (sign) 0f else w.h) && (sign || maxOf(g.h, w.h) <= 2.2f * h) && abs(cy - g.cy) <= .5f * g.h }.maxByOrNull { it.x1 }
            // A stroke or a small sign is not as high as the line it stands in.
            if (at != null) { val y0 = at.y0; val y1 = at.y1; at.add(b); if (sign || (at.s.length > 3 && w.s.length < 2)) { at.y0 = y0; at.y1 = y1 } } else if (!sign) out += b
        }; return out
    }
    internal fun blocks(l: List<Bit>): List<Bit> {
        val out = ArrayList<Bit>(); val last = ArrayList<Bit>()
        for (g in l.sortedBy { it.cy }) {
            var at = -1; for (i in out.indices) { val b = out[i]; val e = last[i]; if (minOf(b.x1, g.x1) - maxOf(b.x0, g.x0) < .3f * minOf(b.w, g.w) || g.y0 - e.y1 > maxOf(g.h, e.h) || g.cy <= e.cy + .4f * e.h) continue; if (at < 0 || out[at].y1 < b.y1) at = i }
            if (at < 0) { out += g.copy(); last += g } else { out[at].add(g); last[at] = g }
        }; return out
    }

    // ---- Which part of the picture belongs to which train
    private fun marks(looks: List<List<Bit>>): List<Mark> {
        val pairs = looks.flatten().filter { numbers(it.s).size > 1 }; val out = ArrayList<Mark>()
        for ((no, l) in looks.flatten().mapNotNull { b -> numbers(b.s).singleOrNull()?.let { it to b } }.groupBy({ it.first }, { it.second })) {
            val groups = ArrayList<MutableList<Bit>>()
            // Half of "06036/06035" is not a place of its own.
            for (g in l) { if (pairs.any { q -> abs(q.cy - g.cy) < maxOf(q.h, g.h) && g.cx > q.x0 - q.h && g.cx < q.x1 + q.h }) continue; (groups.firstOrNull { q -> abs(q[0].cy - g.cy) < g.h && q.any { minOf(it.x1, g.x1) > maxOf(it.x0, g.x0) } } ?: mutableListOf<Bit>().also { groups += it }) += g }
            for (q in groups) out += Mark(no, q[0].cx, q[0].cy, q[0].h, q.any { it.s.length - it.s.indexOf(no) > 45 })
        }; return out.sortedBy { it.y }
    }
    private fun areas(marks: List<Mark>, looks: List<List<Bit>>): List<Area> {
        val out = ArrayList<Area>(); val ends = looks.flatten().filter { END.containsMatchIn(it.s) }.map { it.y0 }; val rows = ArrayList<MutableList<Mark>>()
        for (a in marks) (rows.firstOrNull { q -> abs(q[0].y - a.y) < 1.6f * a.h && q.none { it.no == a.no } } ?: mutableListOf<Mark>().also { rows += it }) += a
        fun alone(i: Int, no: String) = rows.getOrNull(i)?.singleOrNull()?.takeIf { it.no != no }
        for ((i, r) in rows.withIndex()) {
            r.sortBy { it.x }; val top = r.minOf { it.y }; val h = r[0].h; val next = rows.getOrNull(i + 1)?.minOf { it.y } ?: 2000f
            if (r.size > 1) { val end = (ends.filter { it > top + 2 * h } + (next - h)).min()
                for ((k, a) in r.withIndex()) { var l = r.getOrNull(k - 1)?.let { (it.x + a.x) / 2 }; var z = r.getOrNull(k + 1)?.let { (it.x + a.x) / 2 }; if (l == null) l = maxOf(0f, 2 * a.x - z!!); if (z == null) z = minOf(2000f, 2 * a.x - l); out += Area(a.no, l, top - h, z, end) }; continue }
            val a = r[0]; if (a.prose) { out += Area(a.no, 0f, top - h * .6f, 2000f, (ends.filter { it > top + h } + (next - h * .6f)).min()); continue }
            // The number is not always in the middle of its card, so the widest empty band between two numbers is the border of the two cards.
            val pre = alone(i - 1, a.no); val post = alone(i + 1, a.no); var up = pre?.let { border(it, a, looks) }; var down = post?.let { border(a, it, looks) }
            if (up == null && down == null) { up = a.y - h; down = next } else if (up == null) up = down!! - (post!!.y - a.y) else if (down == null) down = up + (a.y - pre!!.y)
            out += Area(a.no, 0f, up!!, 2000f, (ends.filter { it > a.y + h } + down!!).min())
        }; return out
    }
    private fun border(a: Mark, b: Mark, looks: List<List<Bit>>): Float {
        var end = a.y; var best = -1f; var at = (a.y + b.y) / 2; for (q in looks.flatten().filter { it.s.length > 2 && it.y1 > a.y - a.h / 2 && it.y0 < b.y + b.h / 2 }.sortedBy { it.y0 }) { if (q.y0 - end > best && q.y0 > a.y && end < b.y) { best = q.y0 - end; at = (q.y0 + end) / 2 }; end = maxOf(end, q.y1) }; return at
    }

    // ---- What the words say
    /** A station, by its name only: three capitals in a picture can be anything. */
    private fun place(s: String): String? = s.trim().takeIf { it.length > 3 && stations[it] == null }?.let(stations::resolve)
    private fun two(a: String, b: String): Pair<String, String>? { val x = place(a) ?: return null; val y = place(b) ?: return null; return if (x == y) null else x to y }
    private fun way(s: String): Pair<String, String>? = WAY.find(s)?.let { two(it.groupValues[1], it.groupValues[2]) } ?: loose(s)
    /** "Chennai Egmore Madurai Express Special": the stroke between the two was too thin to be read. Good only when there is one way to part the words. */
    private fun loose(s: String): Pair<String, String>? { val w = HEAD.find(s)?.groupValues?.get(1)?.trim()?.split(Regex(" +")) ?: return null; if (w.size > 8) return null; return (1 until w.size).mapNotNull { two(w.take(it).joinToString(" "), w.drop(it).joinToString(" ")) }.distinct().singleOrNull() }
    /** "leaves A at 10.00 ... reaches B at 20.00". */
    private fun told(s: String): Pair<String, String>? = TOLD.find(s)?.let { two(it.groupValues[1], it.groupValues[2]) }
    private fun names(s: String): List<String> = s.split('|').map { x -> x.replace(Regex("\\(?[ai]/?d\\b.*$"), "").replace(Regex("[^A-Za-z. ]"), " ").replace(Regex("\\s+"), " ").trim() }.filter { it.length > 3 && !Regex("(?i)express|special|train|station|railway").containsMatchIn(it) }.mapNotNull(::place)
    private fun clock(s: String, from: Regex, until: Regex): String? { if (TABLE.containsMatchIn(s)) return null; val m = from.find(s) ?: return null; val rest = s.substring(m.range.last + 1).let { r -> until.find(r)?.let { r.substring(0, it.range.first) } ?: r }; val (h, x) = CLOCK.find(rest)?.destructured ?: return null; return if (h.toInt() > 23) null else "%02d:%s".format(h.toInt(), x) }
    private fun weekdays(s: String): List<Int>? = WEEKDAY.findAll(s).map { WEEK.indexOf(it.groupValues[1].lowercase().take(3)) + 1 }.toSortedSet().toList().ifEmpty { null }
    private fun dates(s: String, published: Instant?): List<String>? { val d = NoticeParser.dates(NoticeParser.tidy(ordinals(s)), published)?.distinct()?.sorted(); if (d.isNullOrEmpty()) return null; val w = weekdays(s); return if (w == null || w == d.map { LocalDate.parse(it).dayOfWeek.value }.toSortedSet().toList()) d else null }
    companion object {
        /** The numbers of special trains begin with 0. */
        private val SPECIAL = Regex("(?<!\\d)(?<!\\d\\.)0\\d{4}(?!\\d|\\.\\d)"); private val NUM = Regex("\\d{5}"); private val LISTED = Regex("(?i)train\\s*nos?\\W{0,3}[1-9]\\d{4}(?!\\d)(?:\\s?[/,&]\\s?\\d{5}(?!\\d))*")
        private fun numbers(s: String) = SPECIAL.findAll(s).map { it.value }.distinct().toList()
        private val JOIN = Regex("[-–—=]*[>»]|[-–—]+|[→⇄↔]"); private const val KIND = "Express|Expr|Exp|Specials?|Vande|Amrit|Super\\w*|SF|Weekly|Unreserved|Fare|MEMU"
        private val WAY = Regex("^(?:.*?\\b0\\d{4}\\b)?\\W*([A-Z][A-Za-z. ]{2,34}?)\\s*(?:[-–—=]*[>»]|[-–—]+|→)\\s*([A-Z][A-Za-z. ]{2,34}?)\\s*(?=\\b(?:$KIND|Bi|Tri|Train|will|Dep\\w*|Arr\\w*)\\b|[^A-Za-z. ]|$)")
        private val HEAD = Regex("^(?:.*?\\b0\\d{4}\\b)?\\W*([A-Z][A-Za-z. ]{5,70}?)\\s*(?=\\b(?:$KIND)\\b)")
        private val TOLD = Regex("(?i)\\b(?:leaves?|departs?)\\s+(?:from\\s+)?([A-Za-z. ]{3,35}?)\\s+at\\s+\\d.*?\\b(?:reach(?:es)?|arrives?)\\s+(?:at\\s+)?([A-Za-z. ]{3,35}?)\\s+at\\s+\\d")
        private val DEP = Regex("(?i)\\bDep\\w*|\\bleaves?\\b"); private val ARR = Regex("(?i)\\bArr\\w*|\\breach\\w*"); private val CLOCK = Regex("(?<![\\d.:/])([0-2]?\\d)\\s?[.:]\\s?([0-5]\\d)(?!\\d|[./:]\\d)")
        /** Times in the rows of a table carry no word that says whose they are. */
        private val TABLE = Regex("\\d\\d[.:]\\d\\d\\s*/\\s*\\d\\d[.:]|\\d\\d[.:]\\d\\d\\s*\\W?(?:Dep|Arr)|(?i:dep\\W+arr)|\\(a/d"); private val ROW = Regex("\\d\\d[.:]\\s?\\d\\d\\s*/\\s*\\d\\d[.:]\\s?\\d\\d|^\\W*\\d\\d[.:]\\d\\d\\W*$")
        private val ROWS = Regex("(?<!\\d)([0-2]\\d)[.:]([0-5]\\d)\\s*\\((Dep|Arr)\\b")
        private val END = Regex("(?i)coach\\s*comp|^\\W*station\\W*$|reservation|booking"); private val SERVICES = Regex("(?i)\\b(\\d{1,2}) ?Services?\\b"); private val LATER = Regex("(?i)\\b(same|next|second|third|fourth)\\s+day\\b")
        private const val MONTH = "Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|June?|July?|Aug(?:ust)?|Sept?(?:ember)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?"
        private val MONTHLY = Regex("(?i)\\b(?:$MONTH)\\b|\\d\\d\\.\\d\\d\\.20\\d\\d"); private val WEEK = listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun"); private val WEEKDAY = Regex("(?i)\\b(mon|tues?|wednes|thurs?|fri|satur|sun)day\\b")
        /** The small letters of "31st" are often read as signs or as another figure: 315t, 31*, 03"!. */
        private val DAY = Regex("(?i)(?<![\\d.:])([0-3]?\\d)([^\\s\\d]{1,3}|\\d[^\\s\\d]{1,2}|[^\\s\\d]\\d?[^\\s\\d]?)?(?=\\s*(?:&|,|and\\b|(?:$MONTH)\\b))"); private val NTH = Regex("(?i)(\\d)[\"'°*]?(st|nd|rd|th)[°*'\"]?\\b")
        fun ordinals(s: String) = DAY.replace(NTH.replace(s, "$1$2"), "$1")
        /** A table that gives a first and a last day. */
        private val PERIOD = Regex("(?i)\\bperiod\\b|\\bdays? of (?:service|run|operation)")
        /** Words about trains that already run. */
        private val CHANGE = Regex("(?i)\\bcancel|re-?schedul|\\bdiver(?:t|sion)|\\bdelay|late\\s+(?:by|running)|terminat(?:ed|ion)|\\bexten(?:d|sion)|\\bregulat|\\bwithdraw|\\baugment")
    }
}
