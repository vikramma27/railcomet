package railcomet.core

import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate

/**
 * Reads railway notices written in English. It would rather say "I can't read this" than guess:
 * anything unclear comes back with parsed = false and the original words, and raises no inferred alert.
 */
class NoticeParser(private val stations: StationIndex) {
    fun parse(raw: String, source: Source, publishedAt: Instant?, fetchedAt: Instant): List<RailEvent> {
        val text = pairs(tidy(raw)); if (text.isBlank()) return emptyList()
        fun plain(why: String) = listOf(event(Kind.NOTICE, null, null, emptyList(), raw.trim(), source, publishedAt, fetchedAt, text = why, parsed = false))
        val letters = text.count { it.isLetter() }; val latin = text.count { it in 'a'..'z' || it in 'A'..'Z' }
        if (letters == 0) return plain(t("This notice has no text the app can read.", "இந்த அறிவிப்பில் செயலி படிக்கக்கூடிய எழுத்து இல்லை."))
        if (latin < letters * .8) return plain(t("This notice is not in English, so the app shows it as it is.", "இந்த அறிவிப்பு ஆங்கிலத்தில் இல்லை. அப்படியே காட்டப்படுகிறது."))
        val marks = TRAIN.findAll(text).toList()
        if (marks.isEmpty()) {
            if (BLOCK.containsMatchIn(text)) return listOf(event(Kind.BLOCK, null, null, dates(text, publishedAt).orEmpty(), raw.trim(), source, publishedAt, fetchedAt, text = t("Work on the line", "பாதைப் பணி")))
            return plain(t("The app could not find a train number in this notice.", "இந்த அறிவிப்பில் ரயில் எண் இல்லை."))
        }
        // "Special Trains between A and B!" with a bare list below: the headline says what the trains are. The numbers of special trains begin with 0.
        val news = News.announces(raw); val way = ends(raw)
        // A list of trains belongs to the heading above it, until the next heading starts another list.
        var head = text.substring(0, marks.first().range.first); val parts = ArrayList<Pair<String, String>>()
        marks.forEachIndexed { i, m -> val all = text.substring(m.range.first, marks.getOrNull(i + 1)?.range?.first ?: text.length); val cut = LIST.find(all, m.value.length)?.range?.first
            parts += all.substring(0, cut ?: all.length).trim().removeSuffix(";").replace(Regex("\\s*\\b\\d{1,2}[.)]\\s*$"), "") to head; if (cut != null) head = all.substring(cut) }
        return marks.flatMapIndexed { i, m ->
            val (part, top) = parts[i]; val list = LIST.findAll(top).lastOrNull()?.let { top.substring(it.range.first) }.orEmpty(); val whole = kind(list) ?: kind(top)
            // A list such as "Train Nos. 12635 & 12636 are cancelled": earlier numbers share the last one's words.
            val rest = if (kind(part) == null && part.length < 28) (i + 1..marks.lastIndex).takeWhile { parts[it].second == top }.firstNotNullOfOrNull { k -> parts[k].first.takeIf { s -> kind(s) != null } }?.takeIf { whole == null || kind(it) == whole } else null
            NUM.findAll(m.value).map { it.value }.toList().map { one(it, part, rest ?: part, whole ?: if (news && it.startsWith("0")) Kind.SPECIAL else null, list, text.substring(maxOf(0, m.range.first - 60), m.range.first), way, source, publishedAt, fetchedAt) }
        }.distinctBy { it.id }
    }

    /**
     * An official notice as the server passes it on, in its own words, becomes what it says about each train.
     * Whatever could not be read, and work on a line, is also kept as it was written. A train that such words name
     * is noted without a claim, so that whoever watches it can read them. Accounts that are not the railway's go the same way.
     * [seen] is what the pictures of the post say. They fill in what the text leaves open, and the text wins where the two disagree.
     */
    fun read(e: RailEvent, seen: Gleaned? = null): List<RailEvent> {
        val l = words(e); if (e.pics.isEmpty() || l.singleOrNull() === e && e.parsed) return l; val at = e.pics.indices.map { "${e.id}/$it" }; return (if (seen == null) l else shown(e, l, seen)).map { if (it.id == e.id) it else it.copy(pics = at) }
    }
    /** Whether the pictures of a post may say more than its text: about special trains always, otherwise when the railway names no train in the text. */
    fun wants(e: RailEvent): Boolean = e.pics.isNotEmpty() && !e.parsed && e.kind == Kind.NOTICE && e.source.label != Label.THIRD_PARTY && (special(e) || (e.source.label == Label.OFFICIAL && numbers(e.original).isEmpty()))
    private fun special(e: RailEvent) = News.announces(e.original) || News.special(e.original) != null || words(e).any { it.kind == Kind.SPECIAL }
    private fun shown(e: RailEvent, l: List<RailEvent>, seen: Gleaned): List<RailEvent> {
        val pub = instant(e.publishedAt); val got = instant(e.fetchedAt) ?: return l; val trains = if (seen.change || !special(e)) emptyList() else seen.trains; val opens = opening(e.original, pub) ?: seen.opens
        val fresh = trains.filter { x -> l.none { it.kind == Kind.SPECIAL && it.trainNo == x.no } && numbers(e.original).none { it == x.no && l.any { q -> q.trainNo == it && !q.named } } }.map { x ->
            event(Kind.SPECIAL, x.no, named(x, e), x.dates, e.original, e.source, pub, got, time = x.leaves, text = News.headline(e.original)).copy(id = id(e.id, x.no, "pic"), opens = opens, arr = x.arrives, plus = x.plus, stops = x.stops, shown = true) }
        val out = l.filter { it.kind != Kind.SPECIAL || it.trainNo != null || fresh.isEmpty() }.filter { q -> !q.named || fresh.none { it.trainNo == q.trainNo } }.map { q -> val x = trains.firstOrNull { it.no == q.trainNo }
            // The text often gives one list of days for a train and its return, and the picture each train its own.
            // Another day in the text than in the picture: then the picture may be about another run, and nothing of it is taken over.
            if (q.kind != Kind.SPECIAL || x == null || (q.dates.isNotEmpty() && !q.dates.containsAll(x.dates)) || (q.newTime != null && x.leaves != null && q.newTime != x.leaves)) q
            else q.copy(trainName = q.trainName?.takeIf { '↔' !in it && !Special.plain(it) } ?: named(x, e) ?: q.trainName, dates = x.dates.ifEmpty { q.dates }, newTime = q.newTime ?: x.leaves, arr = x.arrives, plus = x.plus, stops = x.stops, opens = q.opens ?: opens, shown = true) }
        val done = (out + fresh).mapNotNull { it.trainNo }.toSet(); val more = if (e.source.label != Label.OFFICIAL) emptyList() else seen.numbers.filter { it !in done }
        return fresh + out + more.map { no -> event(Kind.NOTICE, no, null, emptyList(), e.original, e.source, pub, got, text = News.first(e.original)).copy(id = id(e.id, no, "named"), shown = true) }
    }
    private fun named(x: Billed, e: RailEvent) = if (x.from == null || x.to == null) null else "${stations.name(x.from)} - ${stations.name(x.to)}" + (Regex("(?i)\\b(vande|amrit) bharat\\b").find(e.original)?.let { " ${it.groupValues[1].lowercase().replaceFirstChar { c -> c.uppercase() }} Bharat Special" } ?: "")
    private fun words(e: RailEvent): List<RailEvent> {
        if (e.parsed || e.kind != Kind.NOTICE || e.source.label == Label.THIRD_PARTY || e.original.isBlank()) return listOf(e)
        val pub = instant(e.publishedAt); val got = instant(e.fetchedAt) ?: return listOf(e); val all = parse(e.original, e.source, pub, got); val sure = all.filter { it.parsed }
        val out = if (sure.isNotEmpty()) { if (sure.size == all.size && sure.none { it.kind == Kind.BLOCK }) sure else sure + e } else special(e, pub, got) + e
        val opens = if (out.any { it.kind == Kind.SPECIAL }) opening(e.original, pub) else null; val done = out.mapNotNull { it.trainNo }.toSet(); return out.map { if (it.kind == Kind.SPECIAL) it.copy(opens = opens) else it } + numbers(e.original).filter { it !in done }.map { no -> event(Kind.NOTICE, no, null, emptyList(), e.original, e.source, pub, got, text = News.about(e.original, no)).copy(id = id(e.id, no, "named")) }
    }
    /** "New Year special trains between A and B!" with the numbers only in a picture is still news worth an alert. In Tamil the number must be there, and the numbers of special trains begin with 0. */
    private fun special(e: RailEvent, pub: Instant?, got: Instant): List<RailEvent> {
        val head = News.headline(e.original); val tamil = News.special(e.original); val s = tidy(e.original); if (tamil == null && !News.announces(e.original)) return emptyList()
        return listOf(event(Kind.SPECIAL, tamil, if (tamil == null) head else null, if (tamil == null) dates(OPENS.find(s)?.let { s.substring(0, it.range.first) } ?: s, pub).orEmpty() else emptyList(), e.original, e.source, pub, got, text = head).copy(id = id(e.id, "special")))
    }

    /** The two ends that a post about special trains gives in its heading or text. Null when it speaks of several ways, or of no place that is known. */
    private fun ends(raw: String): Pair<String, String>? = raw.lines().map { tidy(it) }.filter { TRAINS.containsMatchIn(it) }.mapNotNull { Special.BETWEEN.find(it) }.map { cased(it.groupValues[1].trim()) to cased(it.groupValues[2].trim()) }
        .filter { (a, b) -> (a + b).none { it.isDigit() } && !same(a, b) && (stations.resolve(a) != null || stations.resolve(b) != null) }.distinctBy { (a, b) -> Fuzzy.norm(a) to Fuzzy.norm(b) }.singleOrNull()
    private fun same(a: String, b: String): Boolean { val x = stations.resolve(a); return if (x != null) x == stations.resolve(b) else Fuzzy.norm(a) == Fuzzy.norm(b) }
    /** What a post says about one special train. */
    class Run(val name: String?, val dates: List<String>, val time: String?)
    /**
     * A train and its return are often announced as "01019/01020", with a line for each of them below. Then each has only the day and the time of its own line.
     * A time that stands there once belongs to the first of the two. [own] begins with the number, [d] are the days of the whole text.
     */
    fun run(no: String, own: String, words: String, d: List<String>, way: Pair<String, String>?, pub: Instant?): Run {
        val mark = TRAIN.find(own); val all = mark?.let { m -> NUM.findAll(m.value).map { it.value }.toList() }.orEmpty(); val tail = own.substring((mark?.range?.last ?: -1) + 1)
        val at = all.map { Regex("(?<!\\d)$it(?!\\d)").find(tail)?.range?.first ?: -1 }; val split = no in all && all.size > 1 && at.all { it >= 0 }
        fun part(i: Int) = tail.substring(at[i] + 5, at.filter { it > at[i] }.minOrNull() ?: tail.length)
        fun days(s: String) = dates(OPENS.find(s)?.let { s.substring(0, it.range.first) } ?: s, pub)
        val line = if (split) part(all.indexOf(no)) else null; val each = if (split) all.indices.map { days(part(it)) } else emptyList()
        val time = if (line == null && all.size > 1 && no != all.first()) null else LEAVE.find(line ?: words)?.let { clock(it.groupValues[1], it.groupValues[2], it.groupValues[3]) }?.let { hm(it) }
        val a = DEPARTS.find(line ?: words)?.groupValues?.get(1)?.let { cased(it) }; val z = ARRIVES.find(line ?: words)?.groupValues?.get(1)?.let { cased(it) }
        val route = if (a != null && z != null && !same(a, z) && (line != null || all.size < 2)) "$a - $z" else way?.let { (x, y) -> if (a == null || (line == null && all.size > 1)) "$x ↔ $y" else if (same(a, x)) "$x - $y" else if (same(a, y)) "$y - $x" else "$x ↔ $y" }
        val given = named(own); val sort = given?.replace(Regex("(?i)\\bspecial trains\\b"), "Special")
        val name = if (line != null && a != null && route != null) route else if (given == null) route else if (route != null && Special.plain(given)) "$route $sort" else given
        return Run(name, if (each.any { it == null || it.isNotEmpty() }) each[all.indexOf(no)].orEmpty() else d, time)
    }

    /** [list] is the heading of the list the train stands in, [before] what comes right before its number, [way] the two ends that the post gives for all its special trains. */
    private fun one(no: String, own: String, words: String, heading: Kind?, list: String, before: String, way: Pair<String, String>?, src: Source, pub: Instant?, got: Instant): RailEvent {
        val name = named(own)
        fun unread(why: String) = event(Kind.NOTICE, no, name, emptyList(), own, src, pub, got, text = why, parsed = false)
        val unclear = t("The app could not read this notice with confidence. The original is below.", "இந்த அறிவிப்பை உறுதியாகப் படிக்க முடியவில்லை. மூலம் கீழே உள்ளது.")
        // "The rescheduling of Train No. 12635 stands cancelled" is the opposite of a cancelled train.
        val off = OF.find(before)?.groupValues?.get(1)?.let { what -> if (Regex("(?i)\\b(?:withdrawn|revoked)\\b").containsMatchIn(own)) Kind.RESTORED else if (!Regex("(?i)\\bcancelled\\b").containsMatchIn(own)) null else if (what.contains("cancel", true)) return unread(unclear) else Kind.RESTORED }
        if (off == null && clash(words)) return unread(unclear)
        val said = kind(words); val k = off ?: said ?: heading ?: return unread(unclear)
        if (k == Kind.RESTORED && PART.containsMatchIn(before.substringAfterLast(". ") + words)) return unread(unclear)
        // The day booking opens is not a day the train runs, and a train that leaves after midnight still belongs to the day it was due.
        val plain = OPENS.find(words)?.let { words.substring(0, it.range.first) } ?: words; val whole = dates(plain, pub); val due = if (k == Kind.RESCHEDULED) MOVED.find(plain)?.let { dates(plain.substring(0, it.range.first), pub) } else null
        val seen = if (due.isNullOrEmpty()) whole else due
        // "The following trains are cancelled on 5 January:" gives its day to every train below it.
        val days = if (seen != null && seen.isEmpty() && said == null && off == null) dates(list, pub) else seen; val d = days.orEmpty()
        if (d.isEmpty() && k != Kind.SPECIAL) return unread(t("The dates in this notice are not clear. The original is below.", "இந்த அறிவிப்பில் தேதிகள் தெளிவாக இல்லை. மூலம் கீழே உள்ளது."))
        val ev = { kd: Kind, from: String?, to: String?, skips: List<String>, delay: Int?, time: String?, s: String -> event(kd, no, name, d, own, src, pub, got, from, to, skips, delay, time, s) }
        return when (k) {
            Kind.PARTLY -> {
                val sect = section(words) ?: return unread(unclear)
                ev(k, sect.first, sect.second, emptyList(), null, null, t("Does not run between ${stations.name(sect.first)} and ${stations.name(sect.second)}", "${stations.name(sect.first)} - ${stations.name(sect.second)} இடையே ஓடாது"))
            }
            Kind.DIVERTED -> {
                val s = SKIP.find(words)?.groupValues?.get(1)?.let { places(it) }
                if (s != null && s.any { it == null }) return unread(unclear)
                val sk = s.orEmpty().filterNotNull()
                ev(k, null, null, sk, null, null, if (sk.isEmpty()) t("Diverted. The notice does not list the stops it skips.", "வேறு பாதையில் செல்லும். தவிர்க்கும் நிறுத்தங்கள் குறிப்பிடப்படவில்லை.") else t("Diverted. Does not stop at ${sk.joinToString(", ") { stations.name(it) }}", "வேறு பாதை. நிற்காத இடங்கள்: ${sk.joinToString(", ") { stations.name(it) }}"))
            }
            Kind.RESCHEDULED -> {
                val m = RETIME.find(words); val nt = m?.let { clock(it.groupValues[1], it.groupValues[2], it.groupValues[3]) }; val by = minutes(BY.find(words))
                if (nt == null && by == null) return unread(unclear)
                val after = m?.let { words.substring(it.range.last + 1) }.orEmpty()
                // A post that was cut short may have lost the day of the new time.
                if (nt != null && words.trimEnd().endsWith("…") && !Regex("(?i)late\\s+by|due\\s+to").containsMatchIn(after)) return unread(unclear)
                val was = d.singleOrNull()?.let { LocalDate.parse(it) }; var on = dates(after.take(26), pub)?.singleOrNull()?.let { LocalDate.parse(it) }
                val first = MOVED.find(plain)?.let { LEAVE.findAll(plain.substring(0, it.range.first)).lastOrNull() }?.let { clock(it.groupValues[1], it.groupValues[2], it.groupValues[3]) }
                // Earlier on the clock than the old time, and no day given: the next day only if the notice's own "late by" says so.
                if (on == null && nt != null && first != null && nt < first) { if (by == null || (first + by) % 1440 != nt) return unread(unclear); on = was?.plusDays(((first + by) / 1440).toLong()) }
                if (on != null && was != null && (on.isBefore(was) || on.isAfter(was.plusDays(3)))) return unread(unclear)
                val time = if (nt == null) null else if (on == null || was == null || on == was) hm(nt) else on.atStartOfDay(IST).plusMinutes(nt.toLong()).toOffsetDateTime().toString(); val say = newTime(time, d)
                ev(k, null, null, emptyList(), by, time, if (say != null) t("Now leaves at $say", "புதிய புறப்பாடு $say") else t("Leaves $by min later", "$by நிமிடம் தாமதமாகப் புறப்படும்"))
            }
            Kind.DELAYED, Kind.REGULATED -> { val by = minutes(BY.find(words)) ?: return unread(unclear); ev(k, null, null, emptyList(), by, null, if (k == Kind.DELAYED) t("$by min late", "$by நிமிடம் தாமதம்") else t("Held on the way for $by min", "வழியில் $by நிமிடம் நிறுத்தப்படும்")) }
            Kind.PLATFORM -> { val p = Regex("(?i)platform\\s*(?:no\\.?|number)?\\s*(\\d{1,2}[A-Z]?)").find(words)?.groupValues?.get(1) ?: return unread(unclear); ev(k, null, null, emptyList(), null, p, t("Platform $p", "நடைமேடை $p")) }
            Kind.SPECIAL -> { val r = run(no, own, words, d, way, pub); event(k, no, r.name, r.dates, own, src, pub, got, time = r.time, text = r.name ?: t("New special train", "புதிய சிறப்பு ரயில்")) }
            Kind.RESTORED -> ev(k, null, null, emptyList(), null, null, t("Runs again as usual", "வழக்கம்போல் ஓடும்"))
            Kind.CANCELLED -> ev(k, null, null, emptyList(), null, null, t("Cancelled", "ரத்து"))
            else -> ev(k, null, null, emptyList(), null, null, own.take(120))
        }
    }

    /** The part that does not run: "between A and B", or short-terminated at A / starting from A. */
    private fun section(s: String): Pair<String, String>? {
        BETWEEN.find(s)?.let { m -> val a = stations.resolve(m.groupValues[1]); val b = stations.resolve(m.groupValues[2].substringBefore(" on ")); if (a != null && b != null && a != b) return a to b; return null }
        val ends = NAME.find(s)?.groupValues?.get(1)?.split(Regex("\\s+(?:-|to)\\s+"), 2)?.map { it.replace(WORDS, " ").trim() } ?: return null
        if (ends.size < 2) return null
        SHORT.find(s)?.let { val at = stations.resolve(it.groupValues[1]); val z = stations.resolve(ends[1]); return if (at != null && z != null && at != z) at to z else null }
        START.find(s)?.let { val at = stations.resolve(it.groupValues[1]); val a = stations.resolve(ends[0]); return if (at != null && a != null && at != a) a to at else null }
        return null
    }
    private fun places(s: String) = s.split(Regex("\\s*(?:,|&|\\band\\b)\\s*")).map { it.trim(' ', '.') }.filter { it.isNotEmpty() }.map { stations.resolve(it) }

    companion object {
        private val TRAIN = Regex("(?i)\\bTrain\\s*(?:No|Number)s?\\s*[.:]*\\s*\\d{5}(?:\\s*(?:/|,|&|and)\\s*\\d{5})*")
        private val NUM = Regex("\\d{5}")
        /** What starts a new list of trains. */
        private val LIST = Regex("(?i)\\b(?:(?:the\\s+)?following\\s+(?:\\w+\\s+){0,4}trains?|(?:(?:fully|partially|partly|short[- ]?)\\s*)?(?:cancelled|diverted|rescheduled|regulated|terminated|restored)\\s+trains?|(?:(?:full|partial|part|short)\\s+)?(?:cancellation|diversion|rescheduling|regulation|termination|extension|introduction|restoration)\\s+of\\s+(?:\\w+\\s+){0,2}trains?)\\b(?!\\s*no)")
        private val OF = Regex("(?i)\\b(cancellation|rescheduling|diversion|regulation|(?:short[- ]?)?termination|delay)\\s+of\\s*(?:the\\s+)?$")
        /** Words that take a change back. */
        private val BACK = Regex("(?i)\\brestored\\b|\\bnot\\s+(?:be\\s+|been\\s+)?(?:fully\\s+|partially\\s+|partly\\s+)?(?:cancelled|diverted|rescheduled|regulated|short[- ]?terminated)\\b|\\bcancellation\\b.{0,80}\\b(?:withdrawn|revoked)\\b|\\b(?:run|operate)\\s+(?:as\\s+per\\s+(?:its\\s+|the\\s+|their\\s+)?(?:normal\\s+|usual\\s+|regular\\s+|original\\s+)?(?:schedule|timings?)\\b(?!\\s*(?:below|given|mentioned|attached|shown|:))|as\\s+(?:scheduled|usual|normal)\\b|normally\\b)")
        /** Words that make one. */
        private val CHANGED = Regex("(?i)\\bcancelled\\b|\\bdiverted\\b|\\bre-?scheduled\\b|\\bretimed\\b|\\bregulated\\b|\\bshort[- ]?(?:terminat|originat)|\\blate\\s+by\\b|\\bdelayed\\b")
        /** An earlier change that is only being recalled. */
        private val TOLD = Regex("(?i)\\b(?:(?:notified|announced|published|shown|declared|communicated|advised|intimated|informed)\\s+(?:earlier\\s+|already\\s+|previously\\s+)?(?:as|to\\s+be)|earlier|previously|already)\\s+(?:fully\\s+|partially\\s+|partly\\s+)?(?:cancelled|diverted|re-?scheduled|regulated|short[- ]?terminated)\\b")
        /** A sentence about all the trains the notice does not name. */
        private val OTHERS = Regex("(?i)\\b(?:all\\s+)?(?:the\\s+)?(?:other|remaining|rest\\s+of\\s+the)\\s+(?:\\w+\\s+){0,2}(?:trains?|services?)\\s+(?:will|shall|are|is)\\b[^.\\d]*?\\b(?:run|operate|running)\\s+(?:as\\s+(?:per|usual|scheduled|normal)|normally)\\b[^.\\d]*")
        /** Something about the train is back, not the train. */
        private val PART = Regex("(?i)\\b(?:stoppages?|halts?|coach(?:es)?|pantry|catering|reservations?)\\b.{0,60}\\brestored\\b|\\brestor\\w+\\s+of\\s+(?:the\\s+)?(?:stoppage|halt|coach)")
        /** The words say that a train changes and that it runs as usual. Which day is which is for the reader to see. */
        private fun clash(s: String): Boolean { val x = OTHERS.replace(s, " "); return BACK.containsMatchIn(x) && CHANGED.containsMatchIn(TOLD.replace(BACK.replace(x, " "), " ")) }
        private val NAME = Regex("(?i)^Train\\s*(?:No|Number)s?\\s*[.:]*\\s*\\d{5}(?:\\s*/\\s*\\d{5})?\\s*[,:-]?\\s*(.+?)(?=\\s+(?:scheduled|sch\\.|leaving|will|is|are|has|have|shall|stands?|of|on|from|which|that)\\b|\\(|\\s+\\d|$)")
        /** Words that go on with the sentence, or with the train's number once more, are not its name. */
        private val VERB = Regex("(?i)^(?:\\d{5}|will|shall|is|are|was|were|has|have|had|departs?|departure|arrives?|arrival|leaves?|leaving|runs?|running|operates?|operating|stands?|between|and|to|from|on|at|of|for|as|with)\\b")
        fun fit(name: String) = !VERB.containsMatchIn(name)
        private fun named(own: String) = NAME.find(own)?.groupValues?.get(1)?.trim()?.trim(',', '-', ' ')?.takeIf { it.length in 3..90 && fit(it) }
        private val DEPARTS = Regex("\\b(?i:departs?|departing|leaves?|leaving)\\b\\s*:?\\s*(?i:from\\s+)?([A-Z][A-Za-z. ]{2,39}?)\\s+(?i:at|on)\\s+\\d"); private val ARRIVES = Regex("\\b(?i:arrives?|arriving|arrival|reach(?:es)?)\\b\\s*:?\\s*(?i:at\\s+)?([A-Z][A-Za-z. ]{2,39}?)\\s+(?i:at|on)\\s+\\d")
        private val TRAINS = Regex("(?i)\\b(?:specials?|trains?)\\b")
        /** "LOKMANYA TILAK TERMINUS" as people write it. Short names without a vowel, such as MGR, stay. */
        private fun cased(s: String) = if (s.any { it.isLowerCase() }) s else s.split(' ').joinToString(" ") { w -> if (w.length <= 4 && w.none { it in "AEIOUY" }) w else w.lowercase().replaceFirstChar { it.uppercase() } }
        private val WORDS = Regex("(?i)\\b(weekly|bi-?weekly|tri-?weekly|daily|superfast|super fast|express|exp|mail|special|unreserved|fare|festival|passenger|memu|vande bharat|intercity|humsafar|sf|garib rath|duronto|rajdhani|shatabdi|jan)\\b")
        private val BLOCK = Regex("(?i)\\b(?:line|power|traffic|mega|corridor)\\s+block")
        private val BETWEEN = Regex("(?i)(?:partially|partly)\\s+cancelled\\s+between\\s+(.+?)\\s+(?:and|&|-|to)\\s+(.+?)(?=[.,;(]|\\s+(?:and|will|due|the|from|for|on|stations?)\\b|$)")
        private val SHORT = Regex("(?i)short[- ]?terminated\\s+at\\s+(.+?)(?=[.,;(]|\\s+(?:and|will|due|on|from|instead|station)\\b|$)")
        private val START = Regex("(?i)(?:short[- ]?originate|originate|commence(?:\\s+(?:its\\s+)?(?:service|journey))?|start(?:\\s+(?:its\\s+)?(?:service|journey))?)\\s+(?:from|at)\\s+(.+?)(?=[.,;(]|\\s+(?:and|at|due|on|instead|station|with)\\b|$)")
        private val SKIP = Regex("(?i)(?:skipping|avoiding|omitting|will\\s+not\\s+(?:touch|stop\\s+at|halt\\s+at))\\s+(?:the\\s+)?(?:stoppages?\\s+(?:at\\s+)?|halts?\\s+(?:at\\s+)?)?(.+?)(?=[.;(]|\\s+(?:due|will|on|stations?|with|additional|for)\\b|$)")
        private val RETIME = Regex("(?i)(?:rescheduled|re-scheduled|retimed)\\s+to\\s+(?:leave|depart|start)?.*?(?:at\\s+)?(\\d{1,2})[.:](\\d{2})\\s*(hrs|hours|am|pm|a\\.m\\.|p\\.m\\.)?")
        private val LEAVE = Regex("(?i)(?:leave|depart|leaving).{0,60}?\\s(?:at\\s+)?(\\d{1,2})[.:](\\d{2})\\s*(hrs|hours|am|pm|a\\.m\\.|p\\.m\\.)?")
        /** About trains that already run. */
        val CHANGE = Regex("(?i)\\b(?:exten[ds]|cancel|withdr|augment|re-?schedul|late\\s+running|(?:additional|extra)\\s+(?:\\w+\\s+)?(?:coach|stop|halt)|(?:temporary|experimental|provision\\s+of)\\s+(?:\\w+\\s+){0,2}(?:stoppage|halt)|(?:stoppages?|halts?)\\s+(?:at|for|provided))")
        private val MOVED = Regex("(?i)\\b(?:re-?scheduled|retimed)\\s+to\\b"); private val OPENS = Regex("(?i)\\b(?:advance\\s+)?(?:reservations?|bookings?)\\b.{0,40}?\\b(?:opens?|open|starts?|commences?)\\b")
        private val BY = Regex("(?i)(?:by|for|late(?:\\s+by)?|delay(?:ed)?(?:\\s+(?:by|of))?)\\s+(?:about\\s+|around\\s+)?(?:(\\d{1,2})(?:[.:](\\d{2}))?\\s*(?:hours?|hrs?)\\.?(?:\\s*(?:and\\s*)?(\\d{1,3})\\s*min\\w*)?|(\\d{1,3})\\s*min\\w*)")
        private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
        private val DAYS = listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")
        private val DATE = Regex("(?i)\\b(\\d{1,2})[./-](\\d{1,2})[./-](20\\d{2}|\\d{2})\\b|\\b(20\\d{2})\\b|\\b(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sept?(?:ember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)\\b|\\b(\\d{1,2})\\b|\\b(to|till|until|upto|up to)\\b")
        private const val WEEKDAY = "(?:mon|tues?|wed(?:nes)?|thu(?:rs?)?|fri|sat(?:ur)?|sun)(?:day)?"
        /** What may stand between a date and the "to" of a range. */
        private val NEXT = Regex("(?i)(?:[\\s,.;()\\-]|\\b(?:at|of|the|$WEEKDAY)\\b)*"); private val SINGLE = Regex("(?i)\\b$WEEKDAY\\b")
        /** Why a train changes. The days of the work on the line are not the days of the train. */
        private val WHY = Regex("(?i)\\b(?:due\\s+to|owing\\s+to|in\\s+view\\s+of|on\\s+account\\s+of|because\\s+of)\\b[^,;!:]*?(?=[,;!:]|\\.\\s|\\.?$)"); private val DAYISH = Regex("(?i)\\b\\d{1,2}[./-]\\d{1,2}[./-](?:20)?\\d{2}\\b|\\b\\d{1,2}\\s*(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)")
        private val FROM = Regex("(?i)(?:\\b(?:from|since|after|before|wef)|\\bw\\.\\s?e\\.\\s?f\\.?)\\s*:?\\s*$")
        /** Days that are left out, or an end that is not given. */
        private val LOOSE = Regex("(?i)\\b(?:except(?:ing)?|excluding|other\\s+than|barring|alternate\\s+days?|onwards?)\\b|\\bfurther\\s+(?:advice|notice|orders?|instructions?|intimation)\\b")

        private val PAIR = Regex("""(?<![\d/])(\d{3})(\d{2})\s*/\s*(\d{2})(?![\d/.:-])""")
        /** "12635/36" means 12635 and 12636. Only for neighbours, so that a day after a number is left alone. */
        fun pairs(s: String) = PAIR.replace(s) { m -> val (a, b, c) = m.destructured; if (kotlin.math.abs(b.toInt() - c.toInt()) == 1) "$a$b/$a$c" else m.value }
        private val NO = Regex("""(?<![\d.,₹/-])(?:\d{5}/)?\d{5}(?![\d.,]\d|\d)"""); private val MONEY = Regex("""(?i)(?:₹|\brs\.?|\binr)\s*\d+""")
        /** Every train number in a text, whatever the language. */
        fun numbers(s: String): List<String> = NO.findAll(MONEY.replace(pairs(tidy(s)), " ")).flatMap { it.value.split('/') }.distinct().toList()
        fun tidy(s: String) = s.replace(Regex("[\\u00a0\\u2000-\\u200b\\u2028\\u2029\\u202f]"), " ").replace(Regex("[\\u2010-\\u2015\\u2212]"), "-").replace(Regex("[\\p{So}\\p{Sk}\\uFE0F\\u200D\\u20E3]"), " ").replace(Regex("(?i)(\\d{1,2})\\s*(?:st|nd|rd|th)\\b"), "$1").replace(Regex("\\s+"), " ").trim()

        fun kind(text: String): Kind? { val s = OTHERS.replace(text, " "); return when {
            BACK.containsMatchIn(s) -> if (clash(s)) null else Kind.RESTORED
            Regex("(?i)(?:partially|partly)\\s+cancelled|short[- ]?terminated|short[- ]?originat|commence\\s+(?:its\\s+)?(?:service|journey)\\s+(?:from|at)").containsMatchIn(s) -> Kind.PARTLY
            Regex("(?i)\\bcancelled\\b").containsMatchIn(s) -> Kind.CANCELLED
            Regex("(?i)\\bdiverted\\b|diverted\\s+route").containsMatchIn(s) -> Kind.DIVERTED
            Regex("(?i)re-?scheduled\\s+(?:to|by)|\\bretimed\\b").containsMatchIn(s) -> Kind.RESCHEDULED
            Regex("(?i)\\bregulated\\b").containsMatchIn(s) -> Kind.REGULATED
            Regex("(?i)(?:running|is|will\\s+be)\\s+(?:late|delayed)|late\\s+by|delayed\\s+by").containsMatchIn(s) -> Kind.DELAYED
            // Longer running, more stops or a delay of a special train is not a new special train.
            Regex("(?i)\\bspecials?\\b").containsMatchIn(s) && Regex("(?i)\\b(?:leav|depart|operat|introduc|notified)|\\bruns?\\b").containsMatchIn(s) && !CHANGE.containsMatchIn(s) -> Kind.SPECIAL
            Regex("(?i)\\bplatform\\s*(?:no\\.?|number)?\\s*\\d").containsMatchIn(s) -> Kind.PLATFORM
            else -> null
        } }
        private fun clock(h: String, m: String, half: String): Int? { var a = h.toInt(); val b = m.toInt(); val p = half.lowercase(); if (p.startsWith("p") && a < 12) a += 12; if (p.startsWith("a") && a == 12) a = 0; return if (a in 0..23 && b in 0..59) a * 60 + b else null }
        private fun minutes(m: MatchResult?): Int? { if (m == null) return null; val g = m.groupValues; val v = if (g[4].isNotEmpty()) g[4].toInt() else g[1].toInt() * 60 + (g[2].toIntOrNull() ?: 0) + (g[3].toIntOrNull() ?: 0); return v.takeIf { it in 1..2880 } }

        private const val MONTH = "(?:jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sept?(?:ember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"
        private const val ADAY = "\\d{1,2}[./-]\\d{1,2}[./-](?:20)?\\d{2}|\\d{1,2}\\s+$MONTH(?:\\s*,?\\s*20\\d{2})?|\\b(?:today|tomorrow)\\b"; private const val ACLOCK = "\\b\\d{1,2}[.:]\\d{2}(?![./-]?\\d)\\s*(?:hrs|hours|am|pm|a\\.m\\.|p\\.m\\.)?|\\b\\d{1,2}\\s*(?:am|pm|a\\.m\\.|p\\.m\\.)"
        /** Only what says when, right after "booking opens". The first other word ends it. */
        private val WHEN = Regex("(?i)^(?:[\\s,:()@-]|$ADAY|$ACLOCK|\\b(?:on|from|at|by|the|hrs|hours|ist|with\\s+effect\\s+from|w\\.?e\\.?f|$WEEKDAY)\\b\\.?)*"); private val ONDAY = Regex("(?i)$ADAY"); private val ATCLOCK = Regex("(?i)\\b(\\d{1,2})(?:[.:](\\d{2})(?![./-]?\\d))?\\s*(hrs|hours|am|pm|a\\.m\\.|p\\.m\\.)?")
        private val TA_MONTHS = listOf("ஜன", "பிப்", "மார்", "ஏப்", "மே", "ஜூன்", "ஜூலை", "ஆக", "செப்", "அக்", "நவ", "டிச"); private val TA_DAY = Regex("(${TA_MONTHS.joinToString("|")})\\p{L}*\\p{M}*\\.?\\s*(\\d{1,2})(?!\\d)")
        /** When booking for a special train opens. A time, only a day, "now", or null when the notice does not say it beyond doubt. */
        fun opening(raw: String, published: Instant?): String? {
            fun on(day: LocalDate?, min: Int?): String? { if (day == null || published == null) return null; val p = published.ist().toLocalDate(); if (day.isBefore(p.minusDays(3)) || day.isAfter(p.plusDays(130))) return null; return if (min == null) day.toString() else day.atStartOfDay(IST).plusMinutes(min.toLong()).toOffsetDateTime().toString() }
            raw.lineSequence().firstOrNull { "முன்பதிவு" in it && TA_DAY.containsMatchIn(it) }?.let { l ->
                val d = TA_DAY.findAll(l).map { it.groupValues[1] to it.groupValues[2].toInt() }.distinct().toList().singleOrNull() ?: return null; val p = published?.ist()?.toLocalDate() ?: return null
                val at = Regex("(காலை|மாலை|இரவு|மதியம்)?\\s*(\\d{1,2}):(\\d{2})").findAll(l).toList(); val c = at.singleOrNull()?.let { m -> clock(m.groupValues[2], m.groupValues[3], if (m.groupValues[2].toInt() < 12 && m.groupValues[1] in listOf("மாலை", "இரவு")) "pm" else "") }
                val day = (0..1).firstNotNullOfOrNull { y -> runCatching { LocalDate.of(p.year + y, TA_MONTHS.indexOf(d.first) + 1, d.second) }.getOrNull()?.takeIf { !it.isBefore(p.minusDays(3)) } }; return on(day, c) }
            val s = tidy(raw); val m = OPENS.find(s) ?: return null; val said = WHEN.find(s.substring(m.range.last + 1))?.value.orEmpty(); val p = published?.ist()?.toLocalDate()
            val l = ONDAY.findAll(said).map { it.value.lowercase() }.toList(); if (l.isEmpty()) return if (Regex("(?i)\\b(?:now|already|is|are)\\s+open$").containsMatchIn(m.value)) Special.NOW else null
            val day = l.map { d -> when (d) { "today" -> p; "tomorrow" -> p?.plusDays(1); else -> dates(d, published)?.singleOrNull()?.let { LocalDate.parse(it) } } }.distinct().singleOrNull() ?: return null
            val c = ATCLOCK.findAll(ONDAY.replace(said, " ; ")).mapNotNull { g -> if (g.groupValues[2].isEmpty() && g.groupValues[3].lowercase().let { it.isEmpty() || it.startsWith("h") }) null else clock(g.groupValues[1], g.groupValues[2].ifEmpty { "0" }, g.groupValues[3]) }.distinct().toList(); return on(day, c.singleOrNull())
        }

        /** [at]: where it stands in the text. */
        private class Group(val days: MutableList<Int>, var month: Int?, var year: Int?, val upTo: Boolean, val at: Int)

        /** Dates in a notice. Null means they are there but not clear; empty means there are none. */
        fun dates(s: String, published: Instant?): List<String>? {
            // Clock times and train numbers are not dates.
            var x = s.replace(TRAIN, " ").replace(Regex("(?i)\\b\\d{1,2}[.:]\\d{2}\\s*(?:hrs|hours|am|pm|a\\.m\\.|p\\.m\\.)\\.?"), " ; ").replace(Regex("(?i)\\b\\d{1,3}\\s*(?:min\\w*|hours?|hrs?|coach\\w*|km\\w*|trips?|services?|sleeper|general|ac)\\b"), " ").replace(Regex("(?i)platform\\s*(?:no\\.?|number)?\\s*\\d+"), " ").replace(Regex("\\b\\d{5}\\b"), " ").replace(Regex("(?i)press release.{0,30}\\d{3,}/\\d{4}-\\d{2}"), " ")
            x = x.replace(Regex("\\bmay\\s+(?:be|not|have|also|please|kindly)\\b"), " ")
            val why = WHY.findAll(x).filter { DAYISH.containsMatchIn(it.value) }.toList()
            if (why.isNotEmpty()) { val rest = StringBuilder(x).also { b -> why.asReversed().forEach { b.replace(it.range.first, it.range.last + 1, " ; ") } }.toString()
                if (DAYISH.containsMatchIn(rest)) { if (why.any { w -> Regex("^\\s*,\\s*\\d").containsMatchIn(x.substring(w.range.last + 1)) }) return null; x = rest } }
            val groups = mutableListOf<Group>(); var days = mutableListOf<Int>(); var to = false; var lastYearAt = -1; var bad = false; var first = 0; var end = 0; var toEnd = 0; var till = -1
            for (m in DATE.findAll(x)) {
                val g = m.groupValues; val here = end; if (g[7].isEmpty()) end = m.range.last + 1
                // Between "to" and the date that ends the range nothing else may stand.
                if (to && days.isEmpty() && (g[1].isNotEmpty() || g[5].isNotEmpty() || g[6].isNotEmpty()) && !NEXT.matches(x.substring(toEnd, m.range.first))) bad = true
                if (till >= 0 && g[7].isEmpty()) { if (NEXT.matches(x.substring(till, m.range.first))) bad = true; till = -1 }
                when {
                    g[1].isNotEmpty() -> { if (days.isNotEmpty()) bad = true; val y = g[3].toInt().let { if (it < 100) 2000 + it else it }; groups += Group(mutableListOf(g[1].toInt()), g[2].toInt(), y, to, m.range.first); to = false; days = mutableListOf(); lastYearAt = groups.lastIndex }
                    g[4].isNotEmpty() -> { if (groups.isEmpty()) continue; val y = g[4].toInt(); var later = groups.last().month ?: continue; var yy = y; for (i in groups.lastIndex downTo lastYearAt + 1) { val q = groups[i]; if ((q.month ?: 1) > later) yy--; q.year = yy; later = q.month ?: later }; lastYearAt = groups.lastIndex }
                    g[5].isNotEmpty() -> { val mo = MONTHS.indexOf(g[5].lowercase().take(3)) + 1
                        if (days.isEmpty()) { val after = Regex("^\\s*(\\d{1,2})\\s*,?\\s*(20\\d{2})").find(x.substring(m.range.last + 1)); if (after == null) continue; groups += Group(mutableListOf(after.groupValues[1].toInt()), mo, null, to, m.range.first) } else groups += Group(days, mo, null, to, first)
                        days = mutableListOf(); to = false }
                    g[6].isNotEmpty() -> { if (groups.isNotEmpty() && groups.last().year == null && groups.last().days.size == 1 && x.substring(m.range.last + 1).matches(Regex("^\\s*,?\\s*20\\d{2}.*")) && x.substring(0, m.range.first).trimEnd().lowercase().let { a -> MONTHS.any { a.endsWith(it) } || a.endsWith("ary") || a.endsWith("ber") }) continue; if (days.isEmpty()) first = m.range.first; days += g[6].toInt() }
                    // "from Madurai to Chennai" and "due to" say nothing about days.
                    !NEXT.matches(x.substring(here, m.range.first)) -> { if (groups.isNotEmpty() && !m.value.equals("to", true)) till = m.range.last + 1 }
                    else -> { toEnd = m.range.last + 1; if (days.isNotEmpty()) { groups += Group(days, null, null, to && groups.isNotEmpty(), first); days = mutableListOf(); to = true } else to = groups.isNotEmpty() }
                }
            }
            if (groups.none { it.month != null }) return if (Regex("(?i)\\b(?:today|tomorrow|until\\s+further|till\\s+further)\\b").containsMatchIn(s)) null else emptyList()
            // "5 to 9 January": the first part borrows the month.
            for (i in groups.lastIndex - 1 downTo 0) if (groups[i].month == null) { groups[i].month = groups[i + 1].month; if (groups[i].year == null) groups[i].year = groups[i + 1].year }
            groups.removeAll { it.month == null }
            if (bad || LOOSE.containsMatchIn(s)) return null
            // "From 5 January" without an end is not one day, and "every Sunday from 5 to 30 January" is not 26 days.
            if (groups.indices.any { i -> !groups[i].upTo && groups.getOrNull(i + 1)?.upTo != true && FROM.containsMatchIn(x.substring(0, groups[i].at)) }) return null
            if (groups.any { it.upTo } && SINGLE.containsMatchIn(x.replace(Regex("(?i)\\(\\s*$WEEKDAY\\s*\\)"), " "))) return null
            val base = published?.ist()?.toLocalDate()
            val out = sortedSetOf<LocalDate>(); var prev: LocalDate? = null
            val wd = DAYS.indices.filter { Regex("(?i)\\b${DAYS[it]}s\\b").containsMatchIn(s) }.map { it + 1 }
            for (g in groups) {
                val list = g.days.map { d ->
                    val y = g.year ?: run { val b = base ?: return null; val c = date(b.year, g.month!!, d) ?: return null; if (c.isBefore(b.minusDays(45))) b.year + 1 else b.year }
                    date(y, g.month!!, d) ?: return null
                }
                if (g.upTo) { val a = prev ?: return null; val z = list.firstOrNull() ?: return null; if (z.isBefore(a) || a.plusDays(400).isBefore(z)) return null; var q: LocalDate = a; while (!q.isAfter(z)) { out += q; q = q.plusDays(1) }; out += list } else out += list
                prev = list.lastOrNull() ?: prev
            }
            val res = if (wd.isEmpty() || groups.none { it.upTo }) out else out.filter { it.dayOfWeek.value in wd }
            return res.map { it.toString() }.takeIf { it.isNotEmpty() }
        }
        private fun date(y: Int, m: Int, d: Int) = runCatching { LocalDate.of(y, m, d) }.getOrNull()

        fun id(vararg parts: Any?) = MessageDigest.getInstance("SHA-256").digest(parts.joinToString("|") { it?.toString() ?: "" }.toByteArray()).joinToString("") { "%02x".format(it) }.take(32)
        fun event(kind: Kind, no: String?, name: String?, dates: List<String>, original: String, src: Source, pub: Instant?, got: Instant, from: String? = null, to: String? = null, skips: List<String> = emptyList(), delay: Int? = null, time: String? = null, text: String = "", parsed: Boolean = true) =
            RailEvent(id(src.id, no, kind, dates, from, to, skips, delay, time, if (parsed) "" else original), kind, no, name, dates, from, to, skips, delay, time, text, original, src, pub?.toString(), got.toString(), null, parsed)
    }
}
