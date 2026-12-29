package railcomet.core

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

/** Pictures in which Southern Railway announced special trains in December 2026: the words are what the app's own reader saw in them, with all its mistakes. */
class PictureTest {
    /** The list the app carries: a file on the computer that builds it, a part of the app on a phone. */ private val stn: StationIndex = Timetable.stations(System.getProperty("rail.assets")?.let { java.io.File(it, "stations.json").readText() } ?: javaClass.classLoader!!.getResourceAsStream("assets/rail/stations.json")!!.reader().readText())
    private val pub = at("2026-12-28T18:06:08+05:30"); private val now = at("2026-12-28T21:30:00+05:30"); private val reader = PictureReader(stn); private val p = NoticeParser(stn); private val eng = AlertEngine(Matcher(Timetable(emptyList(), stn)), stn) { null }; private val quiet = Quiet(false)
    private val gm = Source("gmsr-x", "GM Southern Railway on X", Label.OFFICIAL); private val tpj = Source("drmtpj-x", "DRM Tiruchchirappalli on X", Label.OFFICIAL); private val any = Watch("w-special", WatchType.SPECIALS)
    private fun looks(n: String): List<List<Ink>> { val out = ArrayList<ArrayList<Ink>>(); javaClass.getResource("/pictures/$n.txt")!!.readText().lineSequence().filter { it.isNotBlank() }.forEach { l -> if (l == "#") out += ArrayList<Ink>() else l.split(' ', limit = 5).let { (x, y, w, h, s) -> out.last() += Ink(s, x.toFloat(), y.toFloat(), w.toFloat(), h.toFloat()) } }; return out }
    private fun seen(vararg n: String) = reader.read(n.map(::looks), pub)
    private fun say(x: Billed) = "${x.no} ${x.from}>${x.to} ${x.dates.joinToString(",") { it.drop(5) }} ${x.leaves}>${x.arrives} +${x.plus}"
    private fun post(s: String, seen: Gleaned?, src: Source = gm, id: String = "post") = p.read(NoticeParser.event(Kind.NOTICE, null, null, emptyList(), s, src, pub, pub.plusSeconds(60), parsed = false).copy(id = id, pics = listOf("HarAbcdefgh.jpg")), seen)
    private fun tell(l: List<RailEvent>, w: List<Watch> = listOf(any), had: List<Alert> = emptyList()): Pair<List<Alert>, List<Decision>> { val known = LinkedHashMap(had.associateBy { it.key }); val out = ArrayList<Decision>(); for (e in l.filter { it.parsed }) { val d = eng.decide(e, w, known.values, now, quiet) ?: continue; d.gone.forEach { known -= it }; known[d.alert.key] = d.alert; out += d }; return known.values.toList() to out }

    @Test fun everyTrainOnThePictures() {
        val want = mapOf("954056-0" to listOf("06036 TEN>TBM 12-31 00:15>13:15", "06035 TBM>TEN 12-31 19:00>08:30 +1"), "812425-0" to listOf("06036 TEN>TBM 12-31 00:15>13:15", "06035 TBM>TEN 12-31 19:00>08:30 +1"), "765962-0" to listOf("06063 MS>MDU 12-31 06:00>12:10", "06064 MDU>MS 12-31 15:30>21:45"), "981930-0" to listOf("06063 MS>MDU 12-31 06:00>12:10", "06064 MDU>MS 12-31 15:30>21:45"),
            "742972-0" to listOf("01019 LTT>CAPE 12-30 00:55>13:45", "01020 CAPE>LTT 12-31 15:45>03:55 +2"), "821749-0" to listOf("06028 PTJ>MAS 12-31,01-01,01-03 07:40>16:45", "06027 MAS>PTJ 12-31,01-01,01-03 17:45>03:00 +1"), "398767-0" to listOf("06024 CBE>MS 01-03 23:55>10:15 +1", "06023 MS>CBE 01-04 23:00>08:30 +1"))
        val got = want.mapValues { (n, l) -> reader.read(listOf(looks(n)), pub, l.map { it.take(5) }).trains.map(::say) }; println(got.entries.joinToString("\n")); val bad = want.flatMap { (n, l) -> l.filter { w -> got[n]!!.none { it.startsWith(w) } }.map { "$n: $it, but read ${got[n]}" } }; assertTrue(bad.joinToString("\n"), bad.isEmpty()); assertTrue(got.values.all { it.size == 2 })
    }
    /** Columns "From 01.01.2027" and "To 22.01.2027" beside "Friday" and "4 trips": every Friday, not the first and the last. */
    @Test fun aPeriodIsEveryWeekOfIt() { val x = seen("weekly-0"); assertTrue(x.change); assertEquals(listOf("06231 MAQ>QLN 01-01,01-08,01-15,01-22 null>null +null", "06232 QLN>MAQ 01-02,01-09,01-16,01-23 null>null +null"), x.trains.map(::say)) }
    @Test fun aTableWithoutCardsClaimsNothing() { val s = seen("981930-1"); println(s); assertTrue(s.trains.toString(), s.trains.all { it.leaves == null && it.arrives == null && it.dates.isEmpty() }) }
    @Test fun oneReadingIsNotEnough() { val s = reader.read(listOf(looks("954056-0").take(1)), pub); assertTrue(s.toString(), s.trains.all { it.leaves == null && it.arrives == null }); assertFalse(s.enough); assertEquals(Gleaned(), reader.read(emptyList(), pub)); assertEquals(Gleaned(), reader.read(listOf(listOf(emptyList(), emptyList())), pub)) }
    /** The post that names no train at all: its picture turns into one alert for each train. */
    @Test fun thePostThatSaidNothing() {
        val text = "To ensure smooth and convenient travel during the New Year celebrations, special trains will be operated to clear the extra rush of passengers."; val e = NoticeParser.event(Kind.NOTICE, null, null, emptyList(), text, tpj, pub, pub, parsed = false).copy(id = "post", pics = listOf("HarAbcdefgh.jpg")); assertTrue(p.wants(e)); assertFalse(p.wants(e.copy(pics = emptyList())))
        val vague = post(text, null, tpj); val (had, first) = tell(vague); assertEquals(1, first.size); assertEquals(listOf("post/0"), had.single().pics)
        val (now, out) = tell(post(text, seen("954056-0"), tpj), had = had); assertEquals("the empty alert is gone", listOf("06036", "06035"), now.map { it.train }); assertTrue(out.all { it.notify }); val (a, b) = now
        assertEquals("New special: ${stn.name("TEN")} - Tambaram", a.title); assertEquals("06036, ${day(a.days.single().let { java.time.LocalDate.parse(it) }, true)}. Leaves at 00:15, arrives at 13:15", a.body); assertTrue(b.body, b.body.endsWith("Leaves at 19:00, arrives at 08:30 the next day")); assertTrue(a.shown); assertEquals(listOf("post/0"), a.pics)
        val c = Special.card(now, { null }, stn); assertEquals("2 new special trains", c.title); assertEquals(listOf("06036  Thu 31 Dec  00:15 → 13:15", "06035  Thu 31 Dec  19:00 → 08:30"), c.trains); assertEquals("Tirunelveli" to "Tambaram", c.from to c.to)
        val way = Special.board(now, { null }, stn).single(); assertEquals("Tirunelveli" to "Tambaram", way.from to way.to); assertEquals(listOf("Tirunelveli" to "Tambaram", "Tambaram" to "Tirunelveli"), way.runs.map { it.from to it.to }); assertEquals(listOf("leaves 00:15, arrives 13:15", "leaves 19:00, arrives 08:30 the next day"), way.runs.map { it.time }); assertEquals("Thu 31 Dec", way.runs[0].day)
        // The General Manager's account shows the same picture later: nobody is told twice.
        val (all, again) = tell(post("New Year Special Trains between Tirunelveli and Tambaram! \uD83C\uDF89\n\nTrain Nos. 06036/06035 will operate on 31st December 2026.", seen("812425-0"), gm, "other"), had = now); assertTrue(again.toString(), again.none { it.notify }); assertEquals(2, all.size); assertEquals(now.map { it.body }, all.map { it.body })
        // And the other way round: first only the words, then the picture.
        val (words, _) = tell(post("New Year Special Trains between Tirunelveli and Tambaram!\n\nTrain Nos. 06036/06035 will operate on 31st December 2026.", null)); assertTrue(words.all { it.newTime == null }); val (rich, quietly) = tell(post("New Year Special Trains between Tirunelveli and Tambaram!\n\nTrain Nos. 06036/06035 will operate on 31st December 2026.", seen("812425-0")), had = words); assertTrue(quietly.none { it.notify }); assertEquals(listOf("00:15", "19:00"), rich.map { it.newTime }); assertTrue(rich.toString(), rich.all { '↔' !in it.title && it.body.contains("arrives at") })
    }
    @Test fun eachTrainHasItsOwnDays() {
        val l = post("Express Special Trains between Coimbatore and Chennai Egmore! \uD83D\uDE86\n\nTrain Nos. 06024/06023 will operate as a special service on 3rd and 4th January 2027.", seen("398767-0")).filter { it.kind == Kind.SPECIAL }
        assertEquals(listOf("06024" to listOf("2027-01-03"), "06023" to listOf("2027-01-04")), l.map { it.trainNo to it.dates }); assertEquals(listOf("23:55", "23:00"), l.map { it.newTime })
    }
    /** The way decides, not the words: whoever goes from Tambaram to Tirunelveli hears of one of the two. */
    @Test fun onlyMyDirection() {
        val s = "Special trains will be operated for the New Year."; val down = Watch("d", WatchType.ROUTE, from = "MS", to = "TEN"); assertEquals(listOf("06035"), tell(post(s, seen("954056-0")), listOf(down)).first.map { it.train }); assertEquals(listOf("06036"), tell(post(s, seen("954056-0")), listOf(down.copy(from = "TEN", to = "TBM"))).first.map { it.train })
        assertTrue(tell(post(s, seen("954056-0")), listOf(Watch("s", WatchType.STATION, station = "TEN"))).first.size == 2); assertTrue(tell(post(s, seen("954056-0")), listOf(Watch("s", WatchType.STATION, station = "MAQ"))).first.isEmpty())
    }
    @Test fun whatTheTextSaysWins() {
        val t = "Train No. 06036 Tirunelveli - Tambaram Special will leave Tirunelveli at 01.15 hrs on 31 December 2026"; val e = post(t, seen("954056-0")).first { it.trainNo == "06036" }; assertEquals("01:15", e.newTime); assertNull(e.arr); val x = post(t.replace("31 December", "28 December"), seen("954056-0")).first { it.trainNo == "06036" }; assertEquals(listOf("2026-12-28"), x.dates); assertNull(x.arr)
        val cut = post("Train No. 06036 Tirunelveli - Tambaram Special is cancelled on 31 December 2026", seen("954056-0").copy(change = true)); assertTrue(cut.toString(), cut.none { it.kind == Kind.SPECIAL }); assertTrue(post("Special trains of the week are listed below.", seen("954056-0").copy(change = true)).none { it.trainNo != null && it.kind == Kind.SPECIAL })
    }
    /** A picture about ordinary trains: whoever watches one of them is shown the post, without any claim. */
    @Test fun aNamedTrainInAPicture() { val l = post("Kind attention of passengers! Please see the picture for changes.", Gleaned(numbers = listOf("12635"), change = true)); val n = l.single { it.named }; assertEquals("12635", n.trainNo); assertTrue(n.shown); assertEquals(listOf("post/0"), n.pics); assertEquals(1, tell(l, listOf(Watch("t", WatchType.TRAIN, train = "12635"))).second.size); assertTrue(post("Kind attention!", Gleaned(numbers = listOf("12635")), Source("tnri-x", "x", Label.UNCONFIRMED)).none { it.named }) }
    @Test fun daysWithBadlyReadLetters() { for ((s, w) in listOf("315t December 2026" to "31 December 2026", "31* December & 015t January" to "31 December & 01 January", "3rd January 2027" to "3 January 2027")) assertEquals(NoticeParser.dates(NoticeParser.tidy(w), pub), NoticeParser.dates(NoticeParser.tidy(PictureReader.ordinals(s)), pub)) }
}
