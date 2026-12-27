package railcomet.core

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate

@Serializable enum class WatchType { TRAIN, STATION, ROUTE, SPECIALS }
/** What the owner asked to be told about. It never leaves the phone. */
@Serializable data class Watch(
    val id: String, val type: WatchType, val train: String? = null, val station: String? = null, val from: String? = null, val to: String? = null,
    val days: String = "1111111", val fromMin: Int? = null, val toMin: Int? = null, val delayMin: Int = 10, val muted: Boolean = false, val pinned: Boolean = false,
)
/** Days are the days at the watched station, not the day the train started. */
data class Match(val watch: Watch, val days: List<LocalDate>, val station: String?, val lost: Boolean = false, /** The watched stop the train no longer reaches. */ val gone: String? = station)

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
        if (e.named) return if (w.type == WatchType.TRAIN && w.train == e.trainNo) Match(w, emptyList(), null) else null
        if (e.kind == Kind.DELAYED && (e.delayMin ?: 0) < w.delayMin) return null
        val days = e.days; val own = tt.train(e.trainNo, days.firstOrNull())
        // The printed book leaves out small stops. If the watched place is missing there, whatever else is known about the train decides.
        val short = own != null && Timetable.edition(own) != null && listOfNotNull(w.station, w.from, w.to).any { own.index(it) < 0 }
        val tr = if (own == null || short) e.trainNo?.let(spare) ?: own else own
        fun at(code: String?): Match? {
            val s = code?.let { tr?.stop(it) }; if (code != null && tr != null && s == null) return null
            val off = (s?.dayOffset ?: 0).toLong(); val here = days.map { it.plusDays(off) }
            val okDays = here.filter { w.days.getOrNull(it.dayOfWeek.value - 1) != '0' }
            if (days.isNotEmpty() && okDays.isEmpty()) return null
            val m = s?.at?.let { it % 1440 }
            if (m != null && w.fromMin != null && w.toMin != null && !within(m, w.fromMin, w.toMin)) return null
            val lost = code != null && code in lost(e, tr)
            // A cut or diversion elsewhere on the way does not touch this stop.
            if (code != null && !lost && tr != null && (e.kind == Kind.PARTLY || (e.kind == Kind.DIVERTED && e.skips.isNotEmpty())) && w.type == WatchType.STATION) return null
            return Match(w, okDays, code, lost)
        }
        return when (w.type) {
            WatchType.SPECIALS -> if (e.kind == Kind.SPECIAL) Match(w, days, null) else null
            WatchType.TRAIN -> if (e.trainNo != null && e.trainNo == w.train) at(w.station) else null
            WatchType.STATION -> if (e.kind == Kind.BLOCK) Match(w, days, w.station).takeIf { e.original.contains(tt.stations[w.station]?.name ?: "\u0000", true) }
                else if (tr != null) at(w.station) else if (e.kind == Kind.SPECIAL && mentions(e, w.station)) Match(w, days, w.station) else null
            WatchType.ROUTE -> if (tr != null) { if (tr.index(w.from ?: "") in 0 until tr.index(w.to ?: "")) { val a = at(w.from); val l = lost(e, tr); a?.copy(lost = w.from in l || w.to in l, gone = if (w.to in l && w.from !in l) w.to else w.from) } else null }
                else if (e.kind == Kind.SPECIAL && mentions(e, w.from) && mentions(e, w.to)) Match(w, days, w.from) else null
        }
    }
    private fun mentions(e: RailEvent, code: String?): Boolean { val s = tt.stations[code] ?: return false; val o = " " + Fuzzy.norm(e.original + " " + (e.trainName ?: "")) + " "; val key = Fuzzy.sound(s.name); return key.length >= 4 && (Fuzzy.sound(o).contains(key) || o.contains(" " + Fuzzy.norm(s.name) + " ")) }
    companion object { fun within(m: Int, a: Int, b: Int) = if (a <= b) m in a..b else m >= a || m <= b }
}

@Serializable enum class AlertState { ACTIVE, RESTORED, UPDATED }
@Serializable data class Alert(
    val key: String, val notif: Int, val kind: Kind, val train: String?, val name: String?, val title: String, val body: String, val source: Source, val eventAt: String, val fetchedAt: String,
    val dates: List<String> = emptyList(), val days: List<String> = emptyList(), val delayMin: Int? = null, val newTime: String? = null, val from: String? = null, val to: String? = null, val skips: List<String> = emptyList(),
    val events: List<String> = emptyList(), val state: AlertState = AlertState.ACTIVE, val conflict: String? = null, val read: Boolean = false, val original: String = "", val lost: Boolean = false, val late: Boolean = false, /** Whether the source said when it was announced. If not, [eventAt] is when it was first seen. */ val dated: Boolean = true, /** Others that say the same. */ val also: List<Source> = emptyList(),
)
/** Said by somebody who does not speak for the railway, and by nobody else so far. Such words never decide what the app says about a train. */
val Alert.loose get() = source.label == Label.UNCONFIRMED
data class Decision(val alert: Alert, val notify: Boolean, val sound: Boolean, val why: String)
@Serializable data class Quiet(val on: Boolean = true, val from: Int = 22 * 60, val to: Int = 6 * 60)

/** Turns events into as few notifications as possible: one per train and matter, updated in place. */
class AlertEngine(private val matcher: Matcher, private val stations: StationIndex, private val trainName: (String?) -> String?) {
    fun decide(e: RailEvent, watches: List<Watch>, known: Collection<Alert>, now: Instant, quiet: Quiet): Decision? {
        // Muting one train wins over every route or station it also runs on.
        if (e.trainNo != null && watches.any { it.muted && it.type == WatchType.TRAIN && it.train == e.trainNo }) return null
        val hits = watches.mapNotNull { matcher.match(e, it) }; if (hits.isEmpty()) return null
        val hit = hits.firstOrNull { it.lost } ?: hits.first()
        val today = now.ist().toLocalDate()
        // The phone was off, or the notice is about days that are over.
        if (hit.days.isNotEmpty() && hit.days.all { it.isBefore(today) }) return null
        if (e.kind in listOf(Kind.DELAYED, Kind.PLATFORM, Kind.REGULATED) && now.epochSecond - e.at.epochSecond > 6 * 3600) return null
        if (e.named && now.epochSecond - e.at.epochSecond > 86_400) return null
        known.firstOrNull { e.id in it.events }?.let { o ->
            // The same news again, now from a better source.
            if (says(e) != says(o)) return null
            if (rank(e.source.label) > rank(o.source.label)) return better(o, o.copy(source = e.source, eventAt = e.at.toString(), fetchedAt = e.fetchedAt, dated = e.publishedAt != null, also = also(o, e, e.source)), title(e, hit), hush(e, now, quiet), "better source")
            val more = also(o, e, o.source); return if (more.size > o.also.size) Decision(o.copy(also = more), false, false, "also") else null
        }
        // One post that names several of your trains is one alert.
        if (e.named) known.firstOrNull { it.kind == Kind.NOTICE && it.train != e.trainNo && it.original == e.original && it.source.id == e.source.id }?.let { o -> val more = o.events.size; return Decision(o.copy(events = o.events + e.id, title = t("${o.name ?: o.train} and $more more of your trains are named in a post", "${o.name ?: o.train} மற்றும் உங்கள் மேலும் $more ரயில்கள் பற்றி ஒரு பதிவு")), false, false, "same post") }
        if (e.kind == Kind.SPECIAL && e.dates.isEmpty() && now.epochSecond - e.at.epochSecond > 3 * 86_400) return null
        // The same special train without its number, announced by another office or first seen in the news.
        if (e.kind == Kind.SPECIAL && e.trainNo == null) known.firstOrNull { it.kind == Kind.SPECIAL && kotlin.math.abs(e.at.epochSecond - (instant(it.eventAt)?.epochSecond ?: 0)) < 5 * 86_400 && News.samePlaces(it.original, e.original) }?.let { o ->
            val up = rank(e.source.label) > rank(o.source.label); val top = if (up) e.source else o.source
            return Decision((if (up) o.copy(source = e.source, eventAt = e.at.toString(), fetchedAt = e.fetchedAt, original = e.original, dated = e.publishedAt != null) else o).copy(events = o.events + e.id, also = also(o, e, top)), false, false, "same special")
        }
        val old = known.firstOrNull { related(it, e) }
        if (old == null && e.kind == Kind.RESTORED) return null
        if (old == null && e.kind == Kind.DELAYED && (e.delayMin ?: 0) < hit.watch.delayMin) return null
        val key = old?.key ?: listOfNotNull(e.trainNo ?: e.id, group(e.kind), e.dates.firstOrNull() ?: "null", e.id.takeIf { e.named }).joinToString("|")
        val title = title(e, hit).let { if (e.source.label == Label.UNCONFIRMED && e.kind in REPORTED) t("Not confirmed: $it", "உறுதியாகவில்லை: $it") else it }; val made = Alert(
            key, old?.notif ?: (key.hashCode() and 0x7fffffff), e.kind, e.trainNo, name(e), title, body(e, hit), e.source, e.at.toString(), e.fetchedAt, e.dates, hit.days.map { it.toString() }, e.delayMin, e.newTime, e.from, e.to, e.skips,
            (old?.events ?: emptyList()) + e.id, if (e.kind == Kind.RESTORED) AlertState.RESTORED else if (old != null) AlertState.UPDATED else AlertState.ACTIVE, null, false, e.original, hit.lost, now.epochSecond - e.at.epochSecond > 3600, e.publishedAt != null, e.otherSources.filter { it.id != e.source.id })
        // When the same train already has an alert that says more, a post that only names it comes without a sound.
        val hush = hush(e, now, quiet) || (e.named && known.any { it.train == e.trainNo && it.kind != Kind.NOTICE && rank(it.source.label) >= rank(e.source.label) && kotlin.math.abs(e.at.epochSecond - (instant(it.eventAt)?.epochSecond ?: 0)) < 12 * 3600 })
        if (old == null) return Decision(made, true, !hush, "new")
        val rankNew = rank(e.source.label); val rankOld = rank(old.source.label)
        // The same special train, once with its days and once without: the fuller word stays, and nobody is told twice.
        if (e.kind == Kind.SPECIAL && old.kind == Kind.SPECIAL && e.dates.isEmpty() != old.dates.isEmpty()) return if (old.dates.isEmpty() && rankNew >= rankOld) Decision(made.copy(also = also(old, e, e.source), read = old.read), false, false, "same special") else Decision(old.copy(events = old.events + e.id, also = also(old, e, old.source)), false, false, "same special")
        // Sources disagree: the official word stays on top and the other one is shown beside it.
        if (rankNew < rankOld && says(e) != says(old)) return Decision(old.copy(events = old.events + e.id, conflict = "${e.source.name}: $title"), false, false, "conflict")
        if (rankNew < rankOld || (rankNew == rankOld && e.at.isBefore(instant(old.eventAt)))) return Decision(old.copy(events = old.events + e.id, also = if (says(e) == says(old)) also(old, e, old.source) else old.also), false, false, "older")
        val merged = made.copy(conflict = if (rankNew > rankOld && says(e) != says(old)) "${old.source.name}: ${old.title}" else null)
        val same = says(e) == says(old) && e.dates == old.dates
        if (same) return better(old, old.copy(events = old.events + e.id, source = if (rankNew > rankOld) e.source else old.source, fetchedAt = e.fetchedAt, eventAt = if (rankNew > rankOld) made.eventAt else old.eventAt, dated = if (rankNew > rankOld) made.dated else old.dated, also = also(old, e, if (rankNew > rankOld) e.source else old.source)), title, hush, "same")
        if (e.kind == Kind.DELAYED && old.kind == Kind.DELAYED) {
            val a = old.delayMin ?: 0; val b = e.delayMin ?: 0; val step = maxOf(10, a / 4)
            if (kotlin.math.abs(a - b) < step) return Decision(old.copy(events = old.events + e.id, fetchedAt = e.fetchedAt), false, false, "small change")
        }
        return Decision(merged, true, !hush, "changed")
    }

    /** What a rumour may get wrong at the traveller's cost. */
    private val REPORTED = setOf(Kind.CANCELLED, Kind.PARTLY, Kind.DIVERTED, Kind.RESCHEDULED, Kind.REGULATED, Kind.DELAYED, Kind.RESTORED, Kind.PLATFORM)
    /** The same fact again. It is news only when it was a rumour until now and somebody who knows says it. */
    private fun better(was: Alert, now: Alert, title: String, hush: Boolean, why: String): Decision = if (was.source.label == Label.UNCONFIRMED && now.source.label != Label.UNCONFIRMED && was.kind in REPORTED) Decision(now.copy(title = title, state = AlertState.UPDATED, read = false), true, !hush, "confirmed") else Decision(now, false, false, why)
    /** Unconfirmed words never break the silence of the night. */
    private fun hush(e: RailEvent, now: Instant, quiet: Quiet) = quiet.on && Matcher.within(now.ist().let { it.hour * 60 + it.minute }, quiet.from, quiet.to) && (!e.kind.urgent || e.source.label == Label.UNCONFIRMED)

    /** Everyone who said the same, apart from [top], which is shown as the source. */
    private fun also(a: Alert, e: RailEvent, top: Source) = (a.also + a.source + e.source + e.otherSources).distinctBy { it.id }.filter { it.id != top.id }

    /** During a cyclone or a big block, one summary instead of a flood. */
    fun summary(list: List<Decision>): String? {
        val all = list.filter { it.notify }.map { it.alert }; if (all.size < 5) return null
        val n = all.filter { it.kind != Kind.SPECIAL && it.kind != Kind.NOTICE }; val c = n.count { !it.loose && (it.kind == Kind.CANCELLED || it.kind == Kind.PARTLY) }; val rest = all.size - n.size
        val head = if (c > 0) t("${n.size} of your trains are affected, $c cancelled", "உங்கள் ${n.size} ரயில்கள் பாதிப்பு, $c ரத்து") else if (n.isNotEmpty()) t("${n.size} of your trains are affected", "உங்கள் ${n.size} ரயில்கள் பாதிப்பு") else null
        // New special trains and posts that only name a train are not trains in trouble.
        return if (head == null) (if (all.all { it.kind == Kind.SPECIAL }) t("${all.size} new special trains", "${all.size} புதிய சிறப்பு ரயில்கள்") else t("${all.size} new alerts", "${all.size} புதிய அறிவிப்புகள்")) else if (rest > 0) head + t(", and $rest more alerts", ", மேலும் $rest அறிவிப்புகள்") else head
    }

    private fun related(a: Alert, e: RailEvent): Boolean {
        if (e.replaces != null && e.replaces in a.events) return true
        if (a.train == null || a.train != e.trainNo) return false
        if (e.named || a.kind == Kind.NOTICE) return e.named && a.kind == Kind.NOTICE && a.original == e.original
        if (e.kind == Kind.SPECIAL && a.kind == Kind.SPECIAL && (a.dates.isEmpty() || e.dates.isEmpty())) return true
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
            Kind.DELAYED -> t("$n is ${e.delayMin} min late", "$n ${e.delayMin} நிமிடம் தாமதம்"); Kind.RESCHEDULED -> if (e.newTime != null) newTime(e.newTime, e.dates).let { t("$n now leaves at $it", "$n புறப்பாடு $it") } else t("$n leaves ${e.delayMin} min later", "$n ${e.delayMin} நிமிடம் தாமதமாகப் புறப்படும்")
            Kind.DIVERTED -> t("$n is diverted", "$n வேறு பாதையில்"); Kind.SPECIAL -> if (e.trainNo == null) e.trainName ?: e.text else t("New special: $n", "புதிய சிறப்பு ரயில்: $n"); Kind.REGULATED -> t("$n will be held on the way", "$n வழியில் நிறுத்தப்படும்")
            Kind.PLATFORM -> t("$n: platform ${e.newTime}", "$n: நடைமேடை ${e.newTime}"); Kind.RESTORED -> t("$n runs again", "$n மீண்டும் ஓடும்"); Kind.BLOCK -> t("Work on the line near $st", "$st அருகே பாதைப் பணி"); Kind.NOTICE -> if (e.named) t("$n is named in a post", "$n பற்றி ஒரு பதிவு") else n
        }
    }
    private fun body(e: RailEvent, m: Match): String {
        if (e.named) return e.text
        val d = if (m.days.isEmpty()) t("Dates are not in the notice", "அறிவிப்பில் தேதி இல்லை") else span(m.days); val at = m.station?.let { stations.name(it) }
        val head = listOfNotNull(e.trainNo, d).joinToString(", ") + if (at != null && m.days.isNotEmpty() && m.watch.station != null && m.days != e.days) t(" at $at", ", $at") else ""
        return when (e.kind) { Kind.PARTLY, Kind.DIVERTED, Kind.REGULATED -> if (e.text.isBlank()) head else "$head. ${e.text}"; Kind.RESCHEDULED, Kind.SPECIAL -> head + (newTime(e.newTime, e.dates)?.let { t(". Leaves at $it", ". புறப்பாடு $it") } ?: ""); else -> head }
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
