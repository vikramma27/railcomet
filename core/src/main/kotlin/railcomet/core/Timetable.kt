package railcomet.core

import kotlinx.serialization.builtins.ListSerializer
import java.time.LocalDate

data class Hit(val train: Train, val start: LocalDate, val from: Stop, val to: Stop) {
    val dep get() = from.at ?: 0; val arr get() = to.arr ?: 0; val minutes get() = arr - dep
    /** Minutes after midnight on the day it leaves [from]. */
    val depToday get() = dep % 1440
}
data class Call(val train: Train, val start: LocalDate, val stop: Stop, val first: Boolean, val last: Boolean)

/** Timetables on the phone: whatever shipped, was imported, or was fetched and kept. */
class Timetable(trains: List<Train>, val stations: StationIndex) {
    /** Replaced as a whole, never changed in place, so a screen can read it while new trains come in. */
    @Volatile private var map: Map<String, List<Train>> = trains.groupBy { it.no }
    val all: List<Train> get() = map.values.flatten()
    val size get() = map.size
    fun plus(t: Train) = plus(listOf(t))
    @Synchronized fun plus(l: Collection<Train>) { map = map + l.groupBy { it.no } }
    /** Takes trains away and adds others in one step, so no screen ever sees half of a new edition. */
    @Synchronized fun swap(drop: Set<String>, add: Collection<Train>) { map = (map - drop) + add.groupBy { it.no } }
    /** A number can have two versions, for example a holiday timetable. The one valid on the date wins. */
    fun train(no: String?, on: LocalDate? = null): Train? { val l = map[no] ?: return null; return if (on == null) l.last() else l.filter { valid(it, on) }.maxByOrNull { it.validFrom ?: "" } ?: l.last() }

    fun search(q: String, limit: Int = 8): List<Train> {
        val n = q.trim(); if (n.isEmpty()) return emptyList()
        Asked.number(n)?.let { n -> return all.filter { it.no.startsWith(n) || (n.length >= 3 && it.no.contains(n)) }.sortedBy { if (it.no.startsWith(n)) 0 else 1 }.distinctBy { it.no }.take(limit) }
        Asked.train(n)?.let { no -> return (all.filter { it.no == no } + Asked.without(n, no).let { if (it.length < 3) emptyList() else named(it, limit) }).distinctBy { it.no }.take(limit) }
        return named(n, limit)
    }
    private val plain = Regex("(?i)\\b(sf|superfast|express|exp|mail|special)\\b"); private val bare = java.util.concurrent.ConcurrentHashMap<String, String>()
    private fun named(n: String, limit: Int): List<Train> {
        return all.mapNotNull { t -> Fuzzy.score(n, bare.getOrPut(t.name) { t.name.replace(plain, " ").ifBlank { t.name } })?.let { it to t } ?: Fuzzy.score(n, t.name)?.let { it to t } }.sortedWith(compareBy({ it.first }, { it.second.no })).map { it.second }.distinctBy { it.no }.take(limit)
    }

    /** Trains from one station to another that leave [from] on [date]. */
    fun between(from: String, to: String, date: LocalDate, cls: String? = null, window: IntRange? = null): List<Hit> = map.values.flatten().mapNotNull { t ->
        val i = t.index(from); val j = t.index(to); if (i < 0 || j <= i) return@mapNotNull null
        val a = t.stops[i]; val m = a.at ?: return@mapNotNull null; val start = date.minusDays((m / 1440).toLong())
        if (!runs(t, start) || (cls != null && t.classes.isNotEmpty() && cls !in t.classes) || (window != null && m % 1440 !in window)) null else Hit(t, start, a, t.stops[j])
    }.sortedBy { it.depToday }

    /** Everything due at a station on a calendar day, including overnight trains that started the day before. */
    fun board(code: String, date: LocalDate): List<Call> = map.values.flatten().mapNotNull { t ->
        val i = t.index(code); if (i < 0) return@mapNotNull null; val s = t.stops[i]; val m = s.at ?: return@mapNotNull null; val start = date.minusDays((m / 1440).toLong())
        if (runs(t, start)) Call(t, start, s, i == 0, i == t.stops.lastIndex) else null
    }.sortedBy { (it.stop.at ?: 0) % 1440 }

    companion object {
        fun valid(t: Train, d: LocalDate) = (t.validFrom == null || d.toString() >= t.validFrom) && (t.validTo == null || d.toString() <= t.validTo)
        /** Days are for leaving the first station. An unknown pattern counts as running, and the screen says so. */
        fun runs(t: Train, d: LocalDate) = valid(t, d) && (t.days == null || t.days.getOrNull(d.dayOfWeek.value - 1) == '1')
        /** The year of the printed book a train was read from, or null when it came from anywhere else. The book names only the bigger stops, so a fuller list always goes before it. */
        fun edition(t: Train): Int? = t.src?.let { Regex("^tag(\\d{4})(:|$)").find(it) }?.groupValues?.get(1)?.toInt()
        fun parse(json: String) = J.decodeFromString(ListSerializer(Train.serializer()), json)
        fun stations(json: String) = StationIndex(J.decodeFromString(ListSerializer(Station.serializer()), json))
        fun daysText(d: String?): String {
            if (d == null) return t("Running days not known", "ஓடும் நாட்கள் தெரியவில்லை"); if (d == "1111111") return t("Runs every day", "தினமும் ஓடும்")
            val n = if (Lang.tamil) listOf("திங்", "செவ்", "புத", "வியா", "வெள்", "சனி", "ஞாயி") else listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
            val on = d.indices.filter { d[it] == '1' }
            if (on.size == 6) return t("Every day except ${n[d.indexOf('0')]}", "${n[d.indexOf('0')]} தவிர தினமும்")
            return on.joinToString(", ") { n[it] }
        }
    }
}

/** Suburban and metro times. */
@kotlinx.serialization.Serializable data class CityLine(val id: String, val name: String, val stations: List<String> = emptyList(), val src: String? = null, val ta: String? = null, val color: String? = null)
@kotlinx.serialization.Serializable data class CityStop(val c: String, val t: Int? = null, /** Worked out from the stations before and after. */ val about: Boolean = false, /** The train may run through here. */ val fast: Boolean = false)
@kotlinx.serialization.Serializable data class CityService(val no: String, val line: String, val days: String = "daily", val validFrom: String? = null, val validTo: String? = null, val stops: List<CityStop> = emptyList(), val fast: Boolean = false)
@kotlinx.serialization.Serializable data class Every(val line: String, val days: String = "daily", val from: Int, val to: Int, val everyMin: Int)
@kotlinx.serialization.Serializable data class City(val lines: List<CityLine> = emptyList(), val services: List<CityService> = emptyList(), val frequency: List<Every> = emptyList(), val note: String? = null, val stations: List<Station> = emptyList()) {
    /** Holiday and temporary timetables count only on their own dates. */
    fun on(d: LocalDate, holiday: Boolean = false): List<CityService> {
        val sunday = d.dayOfWeek.value == 7 || holiday
        val ok = services.filter { s -> (s.validFrom == null || d.toString() >= s.validFrom) && (s.validTo == null || d.toString() <= s.validTo) && when (s.days) { "daily" -> true; "weekday" -> !sunday; "sunday" -> sunday; else -> s.days.length == 7 && s.days[d.dayOfWeek.value - 1] == '1' } }
        val temp = ok.filter { it.validTo != null }.map { it.line to it.days }.toSet()
        return if (temp.isEmpty()) ok else { val lines = temp.map { it.first }.toSet(); ok.filter { it.validTo != null || it.line !in lines } }
    }
    fun next(from: String, to: String?, d: LocalDate, now: Int, holiday: Boolean = false, limit: Int = 8): List<Pair<CityService, Int>> = on(d, holiday).mapNotNull { s ->
        val i = s.stops.indexOfFirst { it.c == from }; val m = s.stops.getOrNull(i)?.t ?: return@mapNotNull null
        if (m < now || (to != null && s.stops.indexOfFirst { it.c == to } <= i) || (to == null && i == s.stops.lastIndex)) null else s to m
    }.sortedBy { it.second }.take(limit)
}
