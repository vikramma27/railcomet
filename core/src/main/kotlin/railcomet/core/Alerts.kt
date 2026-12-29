package railcomet.core

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate

@Serializable enum class WatchType { TRAIN, STATION, ROUTE, SPECIALS }
/** What the owner asked to be told about. It never leaves the phone. */
@Serializable data class Watch(
    val id: String, val type: WatchType, val train: String? = null, val station: String? = null, val from: String? = null, val to: String? = null,
    val days: String = "1111111", val fromMin: Int? = null, val toMin: Int? = null, val delayMin: Int = 10, val muted: Boolean = false, val pinned: Boolean = false,
    /** Only the run that starts on this day: the train of a ticket, or of a journey with an alarm. */ val on: String? = null,
)
/** Days are the days at the watched station, not the day the train started. */
data class Match(val watch: Watch, val days: List<LocalDate>, val station: String?, val lost: Boolean = false, /** The watched stop the train no longer reaches. */ val gone: String? = station,
    /** How many days after its start the train is at the watched station. */ val shift: Int = 0, /** When the last of these runs is over for whoever watches it. An overnight train is not over at midnight. */ val till: Instant? = null)

class Matcher(private val tt: Timetable, /** A shorter stand-in for a train whose full timetable is not on the phone. */ private val spare: (String) -> Train? = { null }) {
    /** Stops the train does not serve because of this event. Ends of the running part still count as served. */
    fun lost(e: RailEvent, t: Train?): List<String> {
        if (e.kind == Kind.DIVERTED) return e.skips
        if (e.kind != Kind.PARTLY || t == null || e.from == null || e.to == null) return emptyList()
        val a = t.index(e.from); val b = t.index(e.to); if (a < 0 || b < 0) return emptyList()
        val lo = minOf(a, b); val hi = maxOf(a, b)
        return t.stops.subList(if (lo == 0) 0 else lo + 1, if (hi == t.stops.lastIndex) hi + 1 else hi).map { it.c }
    }
    fun match(e: RailEvent, w: Watch): Match? {
        if (w.muted || !e.parsed) return null
        // Words nobody has read for certain only concern whoever watches this very train.
        val run = w.on?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        // One run only: a notice with other days is about another run, and one without days counts when it comes at the right time.
        if (run != null && (if (e.days.isEmpty()) e.at.ist().toLocalDate().let { it.isBefore(run.minusDays(3)) || it.isAfter(run.plusDays(2)) } else run !in e.days)) return null
        if (e.named) return if (w.type == WatchType.TRAIN && w.train == e.trainNo) Match(w, emptyList(), null) else null
        val days = if (run != null && e.days.isNotEmpty()) listOf(run) else e.days; val own = tt.train(e.trainNo, days.firstOrNull())
        // The printed book leaves out small stops. If the watched place is missing there, whatever else is known about the train decides.
        val short = own != null && Timetable.edition(own) != null && listOfNotNull(w.station, w.from, w.to).any { own.index(it) < 0 }
        val tr = if (own == null || short) e.trainNo?.let(spare) ?: own else own
        fun at(code: String?, end: String? = code): Match? {
            val s = code?.let { tr?.stop(it) }; if (code != null && tr != null && s == null) return null
            val off = (s?.dayOffset ?: 0).toLong(); val here = days.map { it.plusDays(off) }
            val okDays = here.filter { w.days.getOrNull(it.dayOfWeek.value - 1) != '0' }
            if (days.isNotEmpty() && okDays.isEmpty()) return null
            val m = s?.at?.let { it % 1440 }
            if (m != null && w.fromMin != null && w.toMin != null && !within(m, w.fromMin, w.toMin)) return null
            val lost = code != null && code in lost(e, tr)
            // A cut or diversion elsewhere on the way does not touch this stop.
            if (code != null && !lost && tr != null && (e.kind == Kind.PARTLY || (e.kind == Kind.DIVERTED && e.skips.isNotEmpty())) && w.type == WatchType.STATION) return null
            // Lateness and a new leaving time make the run end later. When nobody knows the arrival, the next day still counts.
            val first = tr?.stops?.firstOrNull()?.at; val leaves = if (e.kind == Kind.RESCHEDULED) instant(e.newTime)?.let { n -> days.lastOrNull()?.let { d -> ((n.epochSecond - d.atStartOfDay(IST).toEpochSecond()) / 60).toInt() } } ?: e.newTime?.split(':')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 }?.let { it[0] * 60 + it[1] } else null
            val late = maxOf(e.delayMin ?: 0, if (leaves != null && first != null) leaves - first else 0).coerceIn(0, 2880)
            val last = if (code != null && code == end) s?.at else (tr?.stop(end ?: "") ?: tr?.stops?.lastOrNull())?.arr
            return Match(w, okDays, code, lost, shift = off.toInt(), till = okDays.maxOrNull()?.minusDays(off)?.atStartOfDay(IST)?.plusMinutes((last ?: 2820) + late + 60L)?.toInstant())
        }
        return when (w.type) {
            WatchType.SPECIALS -> if (e.kind == Kind.SPECIAL) Match(w, days, null) else null
            WatchType.TRAIN -> if (e.trainNo == null || e.trainNo != w.train) null else if (w.from == null || tr?.stop(w.from) == null) at(w.station, w.station ?: w.to)
                else { val l = lost(e, tr); at(w.from, w.to)?.copy(lost = w.from in l || w.to in l, gone = if (w.to in l && w.from !in l) w.to else w.from) }
            WatchType.STATION -> if (e.kind == Kind.BLOCK) Match(w, days, w.station).takeIf { e.original.contains(tt.stations[w.station]?.name ?: "\u0000", true) }
                else if (tr != null) at(w.station) else if (e.kind == Kind.SPECIAL && (w.station in e.stops || mentions(e, w.station))) Match(w, days, w.station) else null
            WatchType.ROUTE -> if (tr != null) { if (tr.index(w.from ?: "") in 0 until tr.index(w.to ?: "")) { val a = at(w.from, w.to); val l = lost(e, tr); a?.copy(lost = w.from in l || w.to in l, gone = if (w.to in l && w.from !in l) w.to else w.from) }
                    else if (e.kind == Kind.SPECIAL) { val a = city(w.from).firstOrNull { tr.index(it) >= 0 }; val b = city(w.to).firstOrNull { tr.index(it) >= 0 }; if (a != null && b != null && tr.index(a) < tr.index(b)) at(a, b) else null } else null }
                else if (e.kind == Kind.SPECIAL && (way(e, w.from, w.to) ?: (about(e, w.from) && about(e, w.to)))) Match(w, days, w.from) else null
        }
    }
    private fun mentions(e: RailEvent, code: String?): Boolean { val s = tt.stations[code] ?: return false; val o = " " + Fuzzy.norm(e.original + " " + (e.trainName ?: "")) + " "; val key = Fuzzy.sound(s.name); return (key.length >= 4 && (Fuzzy.sound(o).contains(key) || o.contains(" " + Fuzzy.norm(s.name) + " "))) || s.ta?.removeSuffix(" சந்திப்பு")?.let { it.length > 3 && it in e.original } == true }
    /** Whether a special train without a timetable goes from the one place to the other. Null when its known stops do not say it. */
    private fun way(e: RailEvent, from: String?, to: String?): Boolean? { val a = e.stops.indexOfFirst { it in city(from) }; val b = e.stops.indexOfFirst { it in city(to) }; return if (a < 0 || b < 0) null else a < b }
    /** The big stations of one city, the watched one first. A special train from Tambaram is news for whoever goes from Egmore. */
    private fun city(c: String?) = if (c == null) emptyList() else listOf(c) + Ahead.CITIES.firstOrNull { c in it }.orEmpty().filter { it != c }
    private fun about(e: RailEvent, c: String?) = city(c).let { l -> l.any { mentions(e, it) } || ("MS" in l && Regex("(?i)\\bchennai\\b|சென்னை").containsMatchIn(e.original + " " + e.trainName.orEmpty())) }
    companion object { fun within(m: Int, a: Int, b: Int) = if (a <= b) m in a..b else m >= a || m <= b }
}

@Serializable enum class AlertState { ACTIVE, RESTORED, UPDATED }
@Serializable data class Alert(
    val key: String, val notif: Int, val kind: Kind, val train: String?, val name: String?, val title: String, val body: String, val source: Source, val eventAt: String, val fetchedAt: String,
    val dates: List<String> = emptyList(), val days: List<String> = emptyList(), val delayMin: Int? = null, val newTime: String? = null, val from: String? = null, val to: String? = null, val skips: List<String> = emptyList(),
    val events: List<String> = emptyList(), val state: AlertState = AlertState.ACTIVE, val conflict: String? = null, val read: Boolean = false, val original: String = "", val lost: Boolean = false, val late: Boolean = false, /** Whether the source said when it was announced. If not, [eventAt] is when it was first seen. */ val dated: Boolean = true, /** Others that say the same. */ val also: List<Source> = emptyList(),
    /** When it stops being about anything: the end of the last run it is about. */ val till: String? = null, /** The days at the watched station are this many days after [dates]. */ val shift: Int = 0,
    /** It is about a train, route or station its owner picked, and not only one of all the new special trains. */ val mine: Boolean = false, /** As [RailEvent.opens]. */ val opens: String? = null,
    /** The pictures of the post, as the server hands them out, and what a picture said about a special train: see [RailEvent]. */ val pics: List<String> = emptyList(), val arr: String? = null, val plus: Int? = null, val stops: List<String> = emptyList(), val shown: Boolean = false,
) {
    /** Whether it is still about a train that runs, is due, or should have run. */
    fun live(now: Instant): Boolean { val end = instant(till); val last = days.maxOrNull(); return if (last != null) last >= now.ist().toLocalDate().toString() || (end != null && now.isBefore(end)) else instant(eventAt)?.isAfter(now.minusSeconds(4 * 86_400)) ?: false }
    /** The same alert without some of its days. Null when none is left that matters. */
    fun without(d: Collection<String>): Alert? { val left = dates.filter { it !in d }; val out = d.map { day(it, shift.toLong()) }; val at = days.filter { it !in out }; return if (left.isEmpty() || (days.isNotEmpty() && at.isEmpty())) null else copy(dates = left, days = at) }
    private fun day(s: String, plus: Long) = runCatching { LocalDate.parse(s).plusDays(plus).toString() }.getOrDefault(s)
}
/** Said by somebody who does not speak for the railway, and by nobody else so far. Such words never decide what the app says about a train. */
val Alert.loose get() = source.label == Label.UNCONFIRMED
/** [rest]: other alerts that lose or change something with it, silently. [gone]: keys of alerts it takes the place of. [fresh]: a notification that is already on the screen gets the new words, without a sound. */
data class Decision(val alert: Alert, val notify: Boolean, val sound: Boolean, val why: String, val rest: List<Alert> = emptyList(), val gone: List<String> = emptyList(), val fresh: Boolean = false)
@Serializable data class Quiet(val on: Boolean = true, val from: Int = 22 * 60, val to: Int = 6 * 60)

/** Turns events into as few notifications as possible: one per train and matter, updated in place. */
class AlertEngine(private val matcher: Matcher, private val stations: StationIndex, private val trainName: (String?) -> String?) {
    /** The same two places, but another train: other numbers, other days, or the same office speaking of it again a day later. Told twice is better than never told. */
    private fun another(o: Alert, e: RailEvent): Boolean {
        fun nos(s: String): Set<String> { return NoticeParser.numbers(s).filter { it.startsWith("0") }.toSet() }; val a = nos(o.original) + listOfNotNull(o.train); val b = nos(e.original); if (a.isNotEmpty() && b.isNotEmpty()) return a.intersect(b).isEmpty()
        if (o.dates.isNotEmpty() && e.dates.isNotEmpty()) return o.dates.intersect(e.dates.toSet()).isEmpty()
        return o.source.id == e.source.id && e.at.epochSecond - (instant(o.eventAt)?.epochSecond ?: 0) > 86_400 && Fuzzy.norm(o.original) != Fuzzy.norm(e.original) && !Regex("(?i)booking|reservation").containsMatchIn(News.first(e.original))
    }
    fun decide(e: RailEvent, watches: List<Watch>, known: Collection<Alert>, now: Instant, quiet: Quiet): Decision? {
        // Muting one train wins over every route or station it also runs on.
        if (e.trainNo != null && watches.any { it.muted && it.type == WatchType.TRAIN && it.train == e.trainNo }) return null
        val today = now.ist().toLocalDate(); fun told(o: Alert, up: Boolean) = up && o.kind == Kind.SPECIAL && o.loose && o.mine // the railway itself now says what was a rumour about the owner's way
        // The phone was off, or the notice is about days that are over. A train that is still on its way after midnight is not over.
        val hits = watches.mapNotNull { matcher.match(e, it) }.filter { h -> h.days.isEmpty() || h.days.any { !it.isBefore(today) } || h.till?.isAfter(now) == true }; if (hits.isEmpty()) return null
        val hit = hits.firstOrNull { it.lost } ?: hits.first(); val limit = hits.minOf { it.watch.delayMin }; val till = hits.mapNotNull { it.till }.maxOrNull()?.toString()
        if (e.kind in listOf(Kind.DELAYED, Kind.PLATFORM, Kind.REGULATED) && now.epochSecond - e.at.epochSecond > 6 * 3600) return null
        if (e.named && now.epochSecond - e.at.epochSecond > 86_400) return null
        val near = known.filter { related(it, e) }
        // Cancelled, then running, and now cancelled once more: the same words again are news, if they really were said later.
        val back = e.publishedAt != null && near.any { says(it) != says(e) && rank(e.source.label) >= rank(it.source.label) && e.at.isAfter(instant(it.eventAt)) }
        if (!back) known.firstOrNull { e.id in it.events }?.let { o ->
            // Meanwhile a picture was read, and more is known.
            if (e.kind == Kind.SPECIAL && o.kind == Kind.SPECIAL && e.trainNo != null && e.trainNo == o.train && alike(o, e)) fuller(o, e, hit).let { if (it != o) return Decision(it, false, false, "fuller", fresh = true) }
            // The same news again, now from a better source.
            if (says(e) != says(o)) return null
            if (rank(e.source.label) > rank(o.source.label)) return better(o, o.copy(source = e.source, eventAt = e.at.toString(), fetchedAt = e.fetchedAt, dated = e.publishedAt != null, opens = e.opens ?: o.opens, also = also(o, e, e.source)), title(e, hit), hush(e, now, quiet), "better source")
            val more = also(o, e, o.source); return if (more.size > o.also.size) Decision(o.copy(also = more), false, false, "also") else null
        }
        // One post that names several of your trains is one alert.
        if (e.named) known.firstOrNull { it.kind == Kind.NOTICE && it.train != e.trainNo && it.original == e.original && it.source.id == e.source.id }?.let { o -> val more = o.events.size; return Decision(o.copy(events = o.events + e.id, title = t("${o.name ?: o.train} and $more more of your trains are named in a post", "${o.name ?: o.train} மற்றும் உங்கள் மேலும் $more ரயில்கள் பற்றி ஒரு பதிவு")), false, false, "same post") }
        if (e.kind == Kind.SPECIAL && e.dates.isEmpty() && now.epochSecond - e.at.epochSecond > 3 * 86_400) return null
        // The same special train without its number, announced by another office or first seen in the news.
        if (e.kind == Kind.SPECIAL && e.trainNo == null) known.firstOrNull { it.kind == Kind.SPECIAL && kotlin.math.abs(e.at.epochSecond - (instant(it.eventAt)?.epochSecond ?: 0)) < 5 * 86_400 && News.samePlaces(it.original, e.original) && !another(it, e) }?.let { o ->
            val up = rank(e.source.label) > rank(o.source.label); val top = if (up) e.source else o.source
            return Decision((if (up) o.copy(source = e.source, eventAt = e.at.toString(), fetchedAt = e.fetchedAt, original = e.original, dated = e.publishedAt != null, read = o.read && !told(o, up)) else o).copy(events = o.events + e.id, opens = e.opens ?: o.opens, also = also(o, e, top)), told(o, up), told(o, up) && !hush(e, now, quiet), "same special")
        }
        val title = title(e, hit).let { if (e.source.label == Label.UNCONFIRMED && e.kind in REPORTED) t("Not confirmed: $it", "உறுதியாகவில்லை: $it") else it }
        val fix = e.replaces?.let { r -> near.firstOrNull { r in it.events } }
        // Each day of a train is a matter of its own. A word about one day changes nothing about the others.
        val byDay = fix == null && e.dates.isNotEmpty() && group(e.kind).let { it == "run" || it == "time" }
        val sure = if (byDay) near.filter { over(it, e) } else emptyList()
        if (sure.isNotEmpty()) {
            val side = aside(sure.first(), e, title); val free = e.dates - sure.flatMap { it.dates }.toSet(); if (free.isEmpty()) return side
            return decide(e.copy(dates = free), watches, known - sure.toSet(), now, quiet)?.let { it.copy(rest = it.rest + side.alert) } ?: side
        }
        val open = near.sortedBy { if (group(it.kind) == "run") 0 else 1 }; val old = fix ?: open.firstOrNull()
        if (old == null && e.kind == Kind.RESTORED) return null
        if (e.kind == Kind.DELAYED && (e.delayMin ?: 0) < limit && old?.kind != Kind.DELAYED) return null
        fun key(): String { val k = listOfNotNull(e.trainNo ?: e.id, group(e.kind), e.dates.firstOrNull() ?: "null", e.id.takeIf { e.named }).joinToString("|"); return if (known.none { it.key == k }) k else "$k|${e.id.take(8)}" }
        val key = old?.key ?: key(); val state = if (e.kind == Kind.RESTORED) AlertState.RESTORED else if (old != null) AlertState.UPDATED else AlertState.ACTIVE
        // "Runs again" without a day is about the days of the alert it answers.
        val whole = if (e.kind == Kind.RESTORED && e.dates.isEmpty()) old else null; val seen = whole?.days?.map { LocalDate.parse(it) } ?: hit.days
        val made = Alert(
            key, old?.notif ?: notif(key), e.kind, e.trainNo, name(e), title, body(e, hit.copy(days = seen)), e.source, e.at.toString(), e.fetchedAt, whole?.dates ?: e.dates, seen.map { it.toString() }, e.delayMin, e.newTime, e.from, e.to, e.skips,
            heard(old, e), state, null, false, e.original, hit.lost, now.epochSecond - e.at.epochSecond > 3600, e.publishedAt != null, e.otherSources.filter { it.id != e.source.id }, whole?.till ?: till, whole?.shift ?: hit.shift, hits.any { it.watch.type != WatchType.SPECIALS }, e.opens ?: old?.opens, e.pics, e.arr, e.plus, e.stops, e.shown)
        // When the same train already has an alert that says more, a post that only names it comes without a sound.
        val hush = hush(e, now, quiet) || (e.named && known.any { it.train == e.trainNo && it.kind != Kind.NOTICE && rank(it.source.label) >= rank(e.source.label) && kotlin.math.abs(e.at.epochSecond - (instant(it.eventAt)?.epochSecond ?: 0)) < 12 * 3600 })
        // Now the train has a number: the alert that only spoke of special trains on this way has done its work.
        val vague = if (e.kind != Kind.SPECIAL || e.trainNo == null) emptyList() else known.filter { it.kind == Kind.SPECIAL && it.train == null && ((it.source.id == e.source.id && it.original == e.original) || (rank(it.source.label) <= rank(e.source.label) && kotlin.math.abs(e.at.epochSecond - (instant(it.eventAt)?.epochSecond ?: 0)) < 5 * 86_400 && News.samePlaces(it.original, e.original) && !another(it, e))) }.map { it.key }
        if (old == null) return Decision(made, true, !hush, "new", gone = vague)
        val rankNew = rank(e.source.label); val rankOld = rank(old.source.label)
        // The same special train, once with its days and once without: the fuller word stays, and nobody is told twice.
        if (e.kind == Kind.SPECIAL && old.kind == Kind.SPECIAL && e.dates.isEmpty() != old.dates.isEmpty()) return if (old.dates.isEmpty() && rankNew >= rankOld) Decision(made.copy(also = also(old, e, e.source), read = old.read && !told(old, rankNew > rankOld), newTime = made.newTime ?: old.newTime), told(old, rankNew > rankOld), told(old, rankNew > rankOld) && !hush, "same special") else Decision(old.copy(events = heard(old, e), also = also(old, e, old.source)), false, false, "same special")
        if (over(old, e)) return aside(old, e, title)
        val alike = says(e) == says(old)
        // Two offices show the same train, one of them without its time or without one of its days. Nobody needs to hear that twice.
        if (e.kind == Kind.SPECIAL && old.kind == Kind.SPECIAL && alike(old, e) && (old.dates.containsAll(e.dates) || e.dates.containsAll(old.dates)) && old.source.label != Label.UNCONFIRMED) return Decision(fuller(old, e, hit).copy(events = heard(old, e), also = also(old, e, old.source), fetchedAt = e.fetchedAt), false, false, "same special", fresh = true)
        if (alike && (byDay || e.dates == old.dates)) {
            val up = rankNew > rankOld; val dates = (old.dates + e.dates).distinct().sorted(); val days = (old.days + made.days).distinct().sorted(); val end = listOfNotNull(instant(old.till), instant(made.till)).maxOrNull()?.toString(); val body = if (dates == old.dates) old.body else body(e, hit.copy(days = days.map { LocalDate.parse(it) }))
            // More days for the same matter are news. The days it already had stay.
            if (made.days.any { it !in old.days } && byDay) return Decision(made.copy(dates = dates, days = days, body = body, till = end, also = also(old, e, e.source)), true, !hush, "more days")
            return better(old, old.copy(events = heard(old, e), source = if (up) e.source else old.source, fetchedAt = e.fetchedAt, eventAt = if (up) made.eventAt else old.eventAt, dated = if (up) made.dated else old.dated, also = also(old, e, if (up) e.source else old.source), dates = dates, days = days, body = body, till = end), title, hush, "same")
        }
        if (e.kind == Kind.DELAYED && old.kind == Kind.DELAYED) {
            val a = old.delayMin ?: 0; val b = e.delayMin ?: 0; val step = maxOf(10, a / 4)
            // It made up time. Whoever still counts on the old lateness would miss it, so the old number must not stay. It is not worth a sound.
            if (b < limit && b < a) return Decision(made.copy(read = old.read), false, false, "less late", fresh = true)
            if (kotlin.math.abs(a - b) < step) return Decision(old.copy(events = heard(old, e), fetchedAt = e.fetchedAt), false, false, "small change")
        }
        val news = made.copy(conflict = if (rankNew > rankOld && !alike) "${old.source.name}: ${old.title}" else null); if (!byDay) return Decision(news, true, !hush, "changed")
        val rest = open.mapNotNull { a -> a.without(e.dates)?.let { less(a, it) } }; val own = if (rest.any { it.key == old.key }) key() else key
        return Decision(news.copy(key = own, notif = if (own == key) old.notif else notif(own), events = if (own == key) news.events else listOf(e.id)), true, !hush, "changed", rest, open.map { it.key } - rest.map { it.key }.toSet() - own)
    }
    /** Nothing that two words about a special train say contradicts the other. */
    private fun alike(a: Alert, e: RailEvent) = (a.newTime == null || e.newTime == null || a.newTime == e.newTime) && (a.arr == null || e.arr == null || a.arr == e.arr) && (a.dates.isEmpty() || e.dates.isEmpty() || a.dates.any { it in e.dates })
    /** What is known about a special train, together with what somebody else says about it. */
    private fun fuller(a: Alert, e: RailEvent, m: Match): Alert {
        // A post gives one list of days for a train and its return, a picture gives each train its own.
        val mine = m.days.map { it.toString() }; val left = if (a.shown && !e.shown && e.dates.containsAll(a.dates) && a.dates.isNotEmpty()) a.dates to a.days else if (e.shown && !a.shown && a.dates.containsAll(e.dates) && e.dates.isNotEmpty()) e.dates to mine else (a.dates + e.dates).distinct().sorted() to (a.days + mine).distinct().sorted(); val (dates, days) = left; val n = a.copy(newTime = a.newTime ?: e.newTime, arr = a.arr ?: e.arr, plus = a.plus ?: e.plus, stops = if (e.stops.size > a.stops.size) e.stops else a.stops, pics = a.pics.ifEmpty { e.pics }, shown = a.shown || e.shown, opens = a.opens ?: e.opens, dates = dates, days = days)
        val better = a.name == null || '↔' in a.name || (Special.plain(a.name) && e.trainName != null); val name = if (better) name(e) ?: a.name else a.name; if (n == a && name == a.name) return a
        return n.copy(name = name, title = if (name != a.name) title(e, m) else a.title, body = body(e.copy(dates = dates, newTime = n.newTime, arr = n.arr, plus = n.plus), m.copy(days = days.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() })))
    }
    private fun notif(key: String) = key.hashCode() and 0x7fffffff
    private fun heard(a: Alert?, e: RailEvent) = (a?.events.orEmpty() - e.id) + e.id
    /** Whether what is already known counts more: said by somebody who knows better, or said later. */
    private fun over(a: Alert, e: RailEvent): Boolean { val n = rank(e.source.label); val o = rank(a.source.label); return n < o || (n == o && e.at.isBefore(instant(a.eventAt))) }
    /** Sources disagree: the better word stays on top and the other one is shown beside it. */
    private fun aside(a: Alert, e: RailEvent, title: String) = if (rank(e.source.label) < rank(a.source.label) && says(e) != says(a)) Decision(a.copy(events = heard(a, e), conflict = "${e.source.name}: $title"), false, false, "conflict")
        else Decision(a.copy(events = heard(a, e), also = if (says(e) == says(a)) also(a, e, a.source) else a.also), false, false, "older")
    /** The words of an alert that lost some of its days. */
    private fun less(was: Alert, now: Alert): Alert {
        fun say(a: Alert) = span(a.days.map { LocalDate.parse(it) })
        return now.copy(body = if (say(was) in was.body) was.body.replace(say(was), say(now)) else listOfNotNull(now.train, say(now)).joinToString(", "))
    }

    /** What a rumour may get wrong at the traveller's cost. */
    private val REPORTED = setOf(Kind.CANCELLED, Kind.PARTLY, Kind.DIVERTED, Kind.RESCHEDULED, Kind.REGULATED, Kind.DELAYED, Kind.RESTORED, Kind.PLATFORM)
    /** The same fact again. It is news only when it was a rumour until now and somebody who knows says it. */
    private fun better(was: Alert, now: Alert, title: String, hush: Boolean, why: String): Decision = if (was.source.label == Label.UNCONFIRMED && now.source.label != Label.UNCONFIRMED && (was.kind in REPORTED || (was.kind == Kind.SPECIAL && was.mine))) Decision(now.copy(title = title, state = AlertState.UPDATED, read = false), true, !hush, "confirmed") else Decision(now, false, false, why)
    /** Unconfirmed words never break the silence of the night. A new platform for the train the owner is about to board does. */
    private fun hush(e: RailEvent, now: Instant, quiet: Quiet) = quiet.on && Matcher.within(now.ist().let { it.hour * 60 + it.minute }, quiet.from, quiet.to) && (!(e.kind.urgent || (e.kind == Kind.PLATFORM && e.from != null)) || e.source.label == Label.UNCONFIRMED)

    /** Everyone who said the same, apart from [top], which is shown as the source. */
    private fun also(a: Alert, e: RailEvent, top: Source) = (a.also + a.source + e.source + e.otherSources).distinctBy { it.id }.filter { it.id != top.id }

    /** During a cyclone or a big block, one summary instead of a flood. */
    fun summary(list: List<Decision>): String? {
        val all = list.filter { it.notify }.map { it.alert }; if (all.size < 5) return null
        val again = all.count { it.kind == Kind.RESTORED }; val n = all.filter { it.kind != Kind.SPECIAL && it.kind != Kind.NOTICE && it.kind != Kind.RESTORED }; val c = n.count { !it.loose && (it.kind == Kind.CANCELLED || it.kind == Kind.PARTLY) }; val rest = all.size - n.size - again
        val bad = if (c > 0) t("${n.size} of your trains are affected, $c cancelled", "உங்கள் ${n.size} ரயில்கள் பாதிப்பு, $c ரத்து") else if (n.isNotEmpty()) t("${n.size} of your trains are affected", "உங்கள் ${n.size} ரயில்கள் பாதிப்பு") else null
        // Good news is not trouble.
        val good = if (again > 0) (if (bad == null) t("$again of your trains run again", "உங்கள் $again ரயில்கள் மீண்டும் ஓடும்") else t("$again run again", "$again மீண்டும் ஓடும்")) else null; val head = listOfNotNull(bad, good).joinToString(", ").ifEmpty { null }
        // New special trains and posts that only name a train are not trains in trouble.
        return if (head == null) (if (all.all { it.kind == Kind.SPECIAL }) t("${all.size} new special trains", "${all.size} புதிய சிறப்பு ரயில்கள்") else t("${all.size} new alerts", "${all.size} புதிய அறிவிப்புகள்")) else if (rest > 0) head + t(", and $rest more alerts", ", மேலும் $rest அறிவிப்புகள்") else head
    }

    private fun related(a: Alert, e: RailEvent): Boolean {
        if (e.replaces != null && e.replaces in a.events) return true
        if (a.train == null || a.train != e.trainNo) return false
        if (e.named || a.kind == Kind.NOTICE) return e.named && a.kind == Kind.NOTICE && a.original == e.original
        if (e.kind == Kind.SPECIAL && a.kind == Kind.SPECIAL && (a.dates.isEmpty() || e.dates.isEmpty())) return true
        // A notice about the platforms of a station for weeks, and the board there today, are two matters.
        if (e.kind == Kind.PLATFORM && a.kind == Kind.PLATFORM && a.from != e.from) return false
        if (e.kind == Kind.RESTORED) return a.state != AlertState.RESTORED && a.kind != Kind.SPECIAL && (e.dates.isEmpty() || a.dates.any { it in e.dates })
        val ga = if (a.kind == Kind.RESTORED) "run" else group(a.kind)
        return ga == group(e.kind) && (a.dates.any { it in e.dates } || (a.dates.isEmpty() && e.dates.isEmpty()))
    }
    /** Whether it runs, when it runs, and extras are three separate matters. */
    private fun group(k: Kind) = when (k) { Kind.CANCELLED, Kind.PARTLY, Kind.DIVERTED, Kind.RESTORED -> "run"; Kind.DELAYED, Kind.RESCHEDULED, Kind.REGULATED -> "time"; else -> k.name }
    private fun rank(l: Label) = when (l) { Label.OFFICIAL -> 2; Label.THIRD_PARTY -> 1; Label.UNCONFIRMED -> 0 }
    /** One source writes "18:55", another the full date and time. On the train's own day they mean the same. */
    private fun time(v: String?, dates: List<String>) = instant(v)?.let { if (it.ist().toLocalDate().toString() == dates.firstOrNull()) hm(it) else it.toString() } ?: v
    private fun says(e: RailEvent) = listOf(e.kind, e.from, e.to, e.skips, time(e.newTime, e.dates), e.delayMin)
    private fun says(a: Alert) = listOf(a.kind, a.from, a.to, a.skips, time(a.newTime, a.dates), a.delayMin)
    private fun name(e: RailEvent) = trainName(e.trainNo) ?: e.trainName
    private fun title(e: RailEvent, m: Match): String {
        val n = name(e) ?: e.trainNo ?: t("Railway notice", "ரயில்வே அறிவிப்பு"); val st = stations.name(m.station)
        if (m.lost) { val g = stations.name(m.gone); return t("$n no longer stops at $g", "$n இனி $g இல் நிற்காது") }
        return when (e.kind) {
            Kind.CANCELLED -> t("$n cancelled", "$n ரத்து"); Kind.PARTLY -> t("$n runs only part of the way", "$n பகுதி தூரம் மட்டுமே ஓடும்")
            Kind.DELAYED -> if ((e.delayMin ?: 0) <= 0) t("$n is on time now", "$n இப்போது சரியான நேரத்தில்") else t("$n is ${e.delayMin} min late", "$n ${e.delayMin} நிமிடம் தாமதம்"); Kind.RESCHEDULED -> if (e.newTime != null) newTime(e.newTime, e.dates).let { t("$n now leaves at $it", "$n புறப்பாடு $it") } else t("$n leaves ${e.delayMin} min later", "$n ${e.delayMin} நிமிடம் தாமதமாகப் புறப்படும்")
            Kind.DIVERTED -> t("$n is diverted", "$n வேறு பாதையில்"); Kind.SPECIAL -> if (e.trainNo == null) e.trainName ?: e.text else t("New special: $n", "புதிய சிறப்பு ரயில்: $n"); Kind.REGULATED -> t("$n will be held on the way", "$n வழியில் நிறுத்தப்படும்")
            Kind.PLATFORM -> e.newTime.orEmpty().let { if (e.from != null && Platforms.BEFORE in e.original) t("$n: now platform ${it.replace("/", " or ")}", "$n: இப்போது நடைமேடை ${it.replace("/", " அல்லது ")}") else t("$n: platform ${it.replace("/", " or ")}", "$n: நடைமேடை ${it.replace("/", " அல்லது ")}") }; Kind.RESTORED -> t("$n runs again", "$n மீண்டும் ஓடும்"); Kind.BLOCK -> t("Work on the line near $st", "$st அருகே பாதைப் பணி"); Kind.NOTICE -> if (e.named) t("$n is named in a post", "$n பற்றி ஒரு பதிவு") else n
        }
    }
    /** An older version could take the words after a special train's number for its name, and the time of the first train for its return. Such an alert is read once more from its own post. All others stay as they are. */
    fun mend(a: Alert, p: NoticeParser): Alert {
        val was = a.name; if (a.kind != Kind.SPECIAL || a.train == null || was == null || NoticeParser.fit(was)) return a; val r = p.run(a.train, a.original, a.original, a.dates, null, instant(a.eventAt)); val dates = r.dates.ifEmpty { a.dates }; val days = a.days.filter { it in dates }.ifEmpty { a.days }
        val e = NoticeParser.event(Kind.SPECIAL, a.train, r.name, dates, a.original, a.source, instant(a.eventAt), instant(a.eventAt) ?: Instant.EPOCH, time = r.time); return a.copy(name = name(e), title = a.title.replace(was, name(e) ?: a.train), dates = dates, days = days, newTime = r.time, body = body(e, Match(Watch("", WatchType.SPECIALS), days.map { LocalDate.parse(it) }, null)))
    }
    private fun body(e: RailEvent, m: Match): String {
        if (e.named) return e.text
        val d = if (m.days.isEmpty()) t("The notice gives no clear dates", "அறிவிப்பில் தெளிவான தேதி இல்லை") else span(m.days); val at = m.station?.let { stations.name(it) }
        val head = listOfNotNull(e.trainNo, d).joinToString(", ") + if (at != null && m.days.isNotEmpty() && m.watch.station != null && m.days != e.days) t(" at $at", ", $at") else ""
        return when (e.kind) { Kind.PLATFORM -> if (e.from == null) head else "$head. ${e.text}"; Kind.PARTLY, Kind.DIVERTED, Kind.REGULATED -> if (e.text.isBlank()) head else "$head. ${e.text}"; Kind.RESCHEDULED -> head + (newTime(e.newTime, e.dates)?.let { t(". Leaves at $it", ". புறப்பாடு $it") } ?: ""); Kind.SPECIAL -> head + (newTime(e.newTime, e.dates)?.let { t(". Leaves at $it", ". புறப்பாடு $it") } ?: "") + (Special.arrival(e.arr, e.plus)?.let { if (e.newTime != null) t(", arrives at $it", ", வருகை $it") else t(". Arrives at $it", ". வருகை $it") } ?: ""); else -> head }
    }
}

/** How old information is, in words, and whether it may still be shown as current. */
enum class Fresh { LIVE, STALE, OLD }
object Age {
    fun of(at: Instant?, now: Instant): Fresh { if (at == null) return Fresh.OLD; val s = now.epochSecond - at.epochSecond; return if (s <= 5 * 60) Fresh.LIVE else if (s <= 15 * 60) Fresh.STALE else Fresh.OLD }
    fun text(at: Instant?, now: Instant): String {
        if (at == null) return t("time not known", "நேரம் தெரியவில்லை"); val m = (now.epochSecond - at.epochSecond) / 60
        return when { m < 1 -> t("just now", "இப்போது"); m < 60 -> t("$m min ago", "$m நிமிடம் முன்"); m < 24 * 60 -> t("${m / 60} h ${m % 60} min ago", "${m / 60} மணி ${m % 60} நிமிடம் முன்"); else -> t("on ", "") + day(at.ist().toLocalDate(), true) }
    }
    fun label(l: Label) = when (l) { Label.OFFICIAL -> t("Official", "அதிகாரப்பூர்வம்"); Label.THIRD_PARTY -> t("Third-party", "மூன்றாம் தரப்பு"); Label.UNCONFIRMED -> t("Unconfirmed", "உறுதியாகவில்லை") }
    fun source(s: Source, at: Instant?, now: Instant) = "${label(s.label)}, ${s.name}. " + text(at, now).replaceFirstChar { it.uppercase() }
    /** A wrong phone clock must not make old data look new. */
    fun skew(server: Instant, phone: Instant): Long? = (server.epochSecond - phone.epochSecond).takeIf { kotlin.math.abs(it) > 120 }
}
