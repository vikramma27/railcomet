package railcomet.core

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

/** New special trains, and the phone's own watch over the server. */
class SpecialTest {
    private val p = NoticeParser(STN); private val eng = AlertEngine(Matcher(TT), STN) { TT.train(it)?.name }; private val quiet = Quiet(); private val pub = at("2026-12-26T19:40:00+05:30"); private val now = at("2026-12-26T19:45:00+05:30")
    private val gm = Source("gmsr-x", "GM Southern Railway on X", Label.OFFICIAL); private val fan = Source("tnri-x", "Tamil Nadu Railway Info on X", Label.UNCONFIRMED)
    private val down = Watch("w-down", WatchType.ROUTE, from = "MS", to = "MDU"); private val up = Watch("w-up", WatchType.ROUTE, from = "MDU", to = "MS"); private val any = Watch("w-special", WatchType.SPECIALS); private val watches = listOf(down, up, any)
    private val PAIR = "\uD83C\uDF84\uD83D\uDE86 Christmas Special Trains between Tambaram and Madurai!\n\nTo clear the extra rush of passengers, Southern Railway has notified the following Express Special Trains:\n\n\uD83D\uDE86 Train No. 06019\nTambaram – Madurai\n\uD83D\uDCC5 28 December 2026\n\n\uD83D\uDE86 Train No. 06020\nMadurai – Tambaram\n\uD83D\uDCC5 29 December 2026\n\n\uD83C\uDF9F️ Advance reservation opens at 08:00 hrs on 27.12.2026 from all counters."
    private fun post(s: String, src: Source = gm, t: Instant = pub) = p.read(NoticeParser.event(Kind.NOTICE, null, null, emptyList(), s, src, t, t.plusSeconds(60), parsed = false))
    private fun alerts(s: String, src: Source = gm, w: List<Watch> = watches, t: Instant = now, known: List<Alert> = emptyList()) = post(s, src).filter { it.kind == Kind.SPECIAL }.mapNotNull { eng.decide(it, w, known, t, quiet) }
    private fun ist(s: String) = at("2026-12-${s.replace(' ', 'T')}:00+05:30")

    @Test fun whenBookingOpens() {
        fun o(s: String): String? { return NoticeParser.opening(s, pub) }; fun full(d: String, h: String): String { return "2026-12-${d}T$h+05:30" }
        for ((s, w) in listOf("Advance reservation opens at 08:00 hrs on 27.12.2026 from all counters." to full("27", "08:00"), "Advance Reservation for the above special trains will open at 08.00 hrs on 27th December 2026 (Sunday)" to full("27", "08:00"), "Booking opens on 27.12.2026 at 8 AM" to full("27", "08:00"), "Booking opens tomorrow at 08:00 hrs" to full("27", "08:00"), "Bookings start today, 20:00 hrs" to full("26", "20:00"),
            "Reservation opens on 28 December 2026" to "2026-12-28", "\uD83C\uDF9F️ Booking NOW OPEN\n\n#SouthernRailway" to Special.NOW, "Booking is open for 06019" to Special.NOW)) assertEquals(s, w, o(s)?.let { v -> if (v.length > 12) at(v).ist().toOffsetDateTime().toString() else v })
        for (s in listOf("Booking opens shortly", "Booking opens soon. Train leaves on 28.12.2026 at 21.15 hrs", "Train leaves at 21.15 hrs on 28.12.2026", "Booking opens at 08:00 hrs", "Reservation opens on 27.12.2025", "Special Trains EXTENDED!")) assertNull(s, o(s))
        val ta = "\uD83D\uDD39முன்பதிவு தொடக்கம்: தெற்கு ரயில்வே தரப்பிலிருந்து நாளை (டிச. 27, ஞாயிறு) காலை 08:00 மணிக்கு!"; assertEquals(at("2026-12-27T08:00:00+05:30"), at(o("மும்பை சிறப்பு ரயில் (01019)\n$ta")!!)); assertNull("two days on one line", o(ta + " டிச. 28"))
    }
    @Test fun aSpecialFromAnotherStationOfTheCityIsOnMyWay() {
        val l = alerts(PAIR); assertEquals(listOf("06019", "06020"), l.map { it.alert.train }); assertTrue(l.all { it.alert.mine && it.notify && it.sound }); assertTrue(l.all { it.alert.opens?.let { o -> at(o) } == at("2026-12-27T08:00:00+05:30") })
        for (s in listOf("New Year Special Trains!\n\nChennai Egmore – Madurai (both directions), ONE TRIP each\n\nBooking NOW OPEN", "Pongal special trains between Tambaram and Madurai announced", "Chennai - Madurai special trains for Pongal")) assertTrue(s, alerts(s).single().alert.mine)
        for (s in listOf("Pongal special trains between Tambaram and Tirunelveli announced", "Special trains between Mangaluru and Kollam!")) assertFalse(s, alerts(s).single().alert.mine)
        assertTrue("nobody asked for all of them", alerts("Special trains between Mangaluru and Kollam!", w = listOf(down)).isEmpty())
        val t = Train("06019", "Tambaram Madurai Special", stops = listOf(Stop("TBM", null, 1275), Stop("TPJ", 1500, 1505), Stop("MDU", 1700, null))); val m = Matcher(Timetable(listOf(t), STN)); val e = NoticeParser.event(Kind.SPECIAL, "06019", null, listOf("2026-12-28"), "x", gm, pub, pub)
        assertNotNull(m.match(e, down)); assertNull("the other way", m.match(e, up)); assertNull("its days count too", m.match(e, down.copy(days = "0111111"))); assertNull("a cancelled one from Tambaram is not about Egmore", m.match(e.copy(kind = Kind.CANCELLED), down))
    }
    @Test fun oneCardForATrainAndItsReturn() {
        val c = Special.card(alerts(PAIR).map { it.alert }, { null }, STN); assertEquals("New special train", c.title); assertEquals("Tambaram" to "Madurai", c.from to c.to); assertTrue(c.both); assertTrue(c.mine); assertFalse(c.loose); assertEquals(0, c.more)
        assertEquals(listOf("06019  Mon 28 Dec", "06020  Tue 29 Dec"), c.trains); assertEquals("Booking opens Sun 27 Dec, 08:00", c.booking)
        val far = alerts("Special trains between Mangaluru and Kollam!").single().alert; val two = Special.card(listOf(far) + alerts(PAIR).map { it.alert }, { null }, STN); assertEquals("3 new special trains", two.title); assertEquals("mine comes first", "Tambaram", two.from); assertEquals(1, two.more)
    }
    @Test fun theCardNeverInventsPlaces() {
        val c = Special.card(listOf(alerts("Pongal Special Trains!\n\nNumbers and timings in the picture.\nTrains to several places", gm).single().alert), { null }, STN); assertNull(c.from); assertTrue(c.head.startsWith("Pongal Special Trains!")); assertTrue(c.trains.isEmpty()); assertNull(c.booking)
        val ta = alerts("மும்பை LTT ↔ கன்னியாகுமரி கிறிஸ்துமஸ் சிறப்பு ரயில் (01019/01020)! 🚆🎄", fan).single().alert; val k = Special.card(listOf(ta), { null }, STN); assertEquals("மும்பை LTT" to "கன்னியாகுமரி", k.from to k.to); assertTrue(k.loose); assertEquals("மும்பை LTT", Special.ends(ta.copy(original = "📢இன்று காலை 8 மணிக்கு முன்பதிவு! மும்பை LTT ↔ கன்னியாகுமரி கிறிஸ்துமஸ் சிறப்பு ரயில் (01019/01020)! 🚆"), null, STN)?.first)
        for (x in listOf("Special trains from Monday to Friday", "Special Trains\nBooking counters open from morning to evening", "Extra special trains to Madurai")) assertNull(x, Special.card(listOf(alerts(x).single().alert), { null }, STN).from); assertEquals("the words between them", "Tambaram" to "Madurai", Special.card(listOf(alerts("Pongal special trains between Tambaram and Madurai announced").single().alert), { null }, STN).let { it.from to it.to })
        val t = Train("06019", "x", stops = listOf(Stop("TBM", null, 1275), Stop("MDU", 1700, null))); assertEquals("its timetable knows best", "Tambaram" to "Madurai", Special.ends(ta.copy(train = "06019"), t, STN)!!.let { it.first to it.second.removeSuffix(" Junction") })
    }
    @Test fun aRumourAboutMyWayIsToldAgainWhenTheRailwaySaysIt() {
        val s = "Special trains between Tambaram and Madurai for Pongal"; val r = alerts(s, fan).single(); assertTrue(r.notify); assertTrue(r.alert.loose); val x = alerts(s + "!\nBooking opens tomorrow at 08:00 hrs", gm, known = listOf(r.alert.copy(read = true))).single()
        assertTrue(x.notify); assertTrue(x.sound); assertEquals(gm, x.alert.source); assertFalse(x.alert.read); assertNotNull(x.alert.opens); assertFalse("and only once", alerts(s, SR, known = listOf(x.alert)).any { it.notify })
        val far = "Special trains between Mangaluru and Kollam for Pongal"; val q = alerts(far, fan).single(); assertFalse("one that is not on my way is not told twice", alerts(far + "!", gm, known = listOf(q.alert)).single().notify)
    }

    // ---- When it makes itself heard
    private fun rings(c: Calling, from: String, hours: Int): List<Pair<String, Special.Say>> { var x = c; val out = ArrayList<Pair<String, Special.Say>>(); val z = ist(from); for (m in 0..hours * 60) { val t = z.plusSeconds(m * 60L); Special.due(x, t, quiet)?.let { out += t.ist().let { i -> "%02d %02d:%02d".format(i.dayOfMonth, i.hour, i.minute) } to it; x = Special.done(x, it, t) } }; assertTrue("it comes to an end", Special.over(x, z.plusSeconds(hours * 3600L), quiet)); return out }
    private fun call(at: String, mine: Boolean = true, opens: String? = null) = Calling(listOf("k"), ist(at).toString(), mine = mine, opens = opens)
    @Test fun itSpeaksUpAgainUntilSomebodyLooks() {
        assertEquals(listOf("26 12:00", "26 12:30", "26 15:00"), rings(call("26 12:00"), "26 12:00", 40).map { it.first }); assertEquals(listOf("26 12:00", "26 15:00"), rings(call("26 12:00", false), "26 12:00", 40).map { it.first }); assertTrue(rings(call("26 12:00").copy(seen = true), "26 12:00", 40).isEmpty())
        assertEquals("a rumour about somebody else's way is told once", 1, rings(call("26 12:00", false).copy(loose = true), "26 12:00", 40).size); assertEquals(2, rings(call("26 12:00").copy(loose = true), "26 12:00", 40).size)
    }
    @Test fun theNightIsQuietAndTheMorningIsNot() {
        assertEquals(listOf("27 06:00" to Special.Say.NEW, "27 06:30" to Special.Say.AGAIN, "27 09:00" to Special.Say.AGAIN), rings(call("26 23:10"), "26 23:10", 40)); assertEquals("the second time would fall into the night", listOf("26 21:45", "27 06:00", "27 08:30"), rings(call("26 21:45"), "26 21:45", 40).map { it.first })
        assertEquals("quiet hours are off", ist("26 23:10"), Special.next(call("26 23:10"), ist("26 23:10"), Quiet(on = false)))
    }
    @Test fun bookingIsRemembered() {
        val o = ist("27 08:00").toString(); assertEquals(listOf("26 19:45" to Special.Say.NEW, "26 20:15" to Special.Say.AGAIN, "27 06:00" to Special.Say.AGAIN, "27 07:50" to Special.Say.BOOKING, "27 08:00" to Special.Say.OPEN), rings(call("26 19:45", opens = o), "26 19:45", 40)); assertEquals("looked at already", listOf("27 07:50" to Special.Say.BOOKING, "27 08:00" to Special.Say.OPEN), rings(call("26 19:45", opens = o).copy(seen = true), "26 19:45", 40))
        assertEquals("only the day is known", listOf("28 07:30"), rings(call("26 19:45", opens = "2026-12-28").copy(seen = true), "26 19:45", 60).map { it.first })
        assertTrue(Special.remindable(o, ist("27 07:30"))); assertFalse(Special.remindable(o, ist("27 07:48"))); assertFalse(Special.remindable(Special.NOW, now)); assertNull("the phone was off until noon", Special.due(call("26 19:45", opens = o).copy(seen = true), ist("27 12:00"), quiet)); assertTrue(Special.over(call("26 19:45", opens = o).copy(seen = true), ist("27 12:00"), quiet))
        assertEquals("a missed booking does not swallow the alert itself", Special.Say.NEW, Special.due(call("26 23:10", opens = ist("27 05:00").toString()), ist("27 09:00"), quiet))
    }
    @Test fun aPhoneThatWasOffStillTells() { assertEquals(Special.Say.NEW, Special.due(call("26 12:00"), ist("26 20:00"), quiet)); assertEquals("switched on the next day", Special.Say.NEW, Special.due(call("26 12:00"), ist("27 11:00"), quiet)) }

    // ---- The phone watches the server
    @Test fun aShortSilenceIsNormal() { var s = Pulse(); for (m in listOf(0, 15)) { val (n, say) = Watchman.next(s, Fault.SILENT, now.plusSeconds(m * 60L)); assertEquals(Watchman.Say.NOTHING, say); s = n }; val (n, say) = Watchman.next(s, null, now.plusSeconds(1800)); assertEquals(Pulse(), n); assertEquals(Watchman.Say.NOTHING, say) }
    @Test fun aLongSilenceIsToldOnceAndSoIsItsEnd() {
        var s = Pulse(); val said = (0..8).map { k -> val (n, say) = Watchman.next(s, Fault.SILENT, now.plusSeconds(k * 900L)); s = n; say }; assertEquals(listOf(2), said.indices.filter { said[it] == Watchman.Say.DOWN }); assertTrue("19:45" in Watchman.words(s))
        val (n, say) = Watchman.next(s, null, now.plusSeconds(9000)); assertEquals(Watchman.Say.BACK, say); assertEquals(Pulse(), n); assertEquals(Watchman.Say.NOTHING, Watchman.next(n, null, now.plusSeconds(9900)).second)
    }
    @Test fun pullingTheListDownIsNotAnAlarm() { var s = Pulse(); repeat(30) { k -> val (n, say) = Watchman.next(s, Fault.SILENT, now.plusSeconds(k * 20L)); s = n; assertEquals(Watchman.Say.NOTHING, say) }; assertEquals(2, s.looks) }
    @Test fun aServerThatAnswersButSleepsIsNoticed() {
        val t = now; fun ago(min: Long): String { return t.minusSeconds(min * 60).toString() }; assertNull(Watchman.judge(ago(6), ago(6), t)); assertEquals(Fault.ASLEEP, Watchman.judge(ago(45), ago(6), t)); assertEquals(Fault.POSTS, Watchman.judge(ago(6), ago(200), t)); assertNull("an older server says nothing about it", Watchman.judge(null, null, t))
        for (f in Fault.entries) for (ta in listOf(false, true)) { Lang.tamil = ta; try { assertTrue(Watchman.words(Pulse(f, t.toString())).length > 40) } finally { Lang.tamil = false } }
    }
}
