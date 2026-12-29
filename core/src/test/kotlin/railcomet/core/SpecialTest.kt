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
        val c = Special.card(alerts(PAIR).map { it.alert }, { null }, STN); assertEquals("2 new special trains", c.title); assertEquals("Tambaram" to "Madurai", c.from to c.to); assertTrue(c.both); assertTrue(c.mine); assertFalse(c.loose); assertEquals(0, c.more)
        assertEquals(listOf("06019  Mon 28 Dec", "06020  Tue 29 Dec"), c.trains); assertEquals("Booking opens Sun 27 Dec, 08:00", c.booking)
        val far = alerts("Special trains between Mangaluru and Kollam!").single().alert; val two = Special.card(listOf(far) + alerts(PAIR).map { it.alert }, { null }, STN); assertEquals("3 new special trains", two.title); assertEquals("mine comes first", "Tambaram", two.from); assertEquals(1, two.more)
    }
    @Test fun theCardNeverInventsPlaces() {
        val c = Special.card(listOf(alerts("Pongal Special Trains!\n\nNumbers and timings in the picture.\nTrains to several places", gm).single().alert), { null }, STN); assertNull(c.from); assertTrue(c.head.startsWith("Pongal Special Trains!")); assertTrue(c.trains.isEmpty()); assertNull(c.booking)
        val ta = alerts("மும்பை LTT ↔ கன்னியாகுமரி கிறிஸ்துமஸ் சிறப்பு ரயில் (01019/01020)! 🚆🎄", fan).single().alert; val k = Special.card(listOf(ta), { null }, STN); assertEquals("மும்பை LTT" to "கன்னியாகுமரி", k.from to k.to); assertTrue(k.loose); assertEquals("மும்பை LTT", Special.ends(ta.copy(original = "📢இன்று காலை 8 மணிக்கு முன்பதிவு! மும்பை LTT ↔ கன்னியாகுமரி கிறிஸ்துமஸ் சிறப்பு ரயில் (01019/01020)! 🚆"), null, STN)?.first)
        for (x in listOf("Special trains from Monday to Friday", "Special Trains\nBooking offices open from morning to evening", "Extra special trains to Madurai")) assertNull(x, Special.card(listOf(alerts(x).single().alert), { null }, STN).from); assertEquals("the words between them", "Tambaram" to "Madurai", Special.card(listOf(alerts("Pongal special trains between Tambaram and Madurai announced").single().alert), { null }, STN).let { it.from to it.to })
        val t = Train("06019", "x", stops = listOf(Stop("TBM", null, 1275), Stop("MDU", 1700, null))); assertEquals("its timetable knows best", "Tambaram" to "Madurai", Special.ends(ta.copy(train = "06019"), t, STN)!!.let { it.first to it.second.removeSuffix(" Junction") })
    }
    @Test fun aRumourAboutMyWayIsToldAgainWhenTheRailwaySaysIt() {
        val s = "Special trains between Tambaram and Madurai for Pongal"; val r = alerts(s, fan).single(); assertTrue(r.notify); assertTrue(r.alert.loose); val x = alerts(s + "!\nBooking opens tomorrow at 08:00 hrs", gm, known = listOf(r.alert.copy(read = true))).single()
        assertTrue(x.notify); assertTrue(x.sound); assertEquals(gm, x.alert.source); assertFalse(x.alert.read); assertNotNull(x.alert.opens); assertFalse("and only once", alerts(s, SR, known = listOf(x.alert)).any { it.notify })
        val far = "Special trains between Mangaluru and Kollam for Pongal"; val q = alerts(far, fan).single(); assertFalse("one that is not on my way is not told twice", alerts(far + "!", gm, known = listOf(q.alert)).single().notify)
    }

    // Posts of December 2026, as the railway wrote them.
    private val LTT = "NEW YEAR SPECIAL TRAINS BETWEEN LOKMANYA TILAK TERMINUS AND KANNIYAKUMARI\n\n\uD83D\uDE86 TRAIN NO. 01019/01020\n\u2028\uD83D\uDCC5 01019 DEPARTS: Lokmanya Tilak Terminus at 00.55 hrs on 30th December 2026 (Wednesday)\n\u2028\uD83D\uDCCD ARRIVES: Kanniyakumari at 13.45 hrs the next day\n\u2028\uD83D\uDCC5 01020 DEPARTS: Kanniyakumari at 15.45 hrs on 31st December 2026 (Thursday)\n\u2028\uD83D\uDCCD ARRIVES: Lokmanya Tilak Terminus at 03.55 hrs the third day\n\n\uD83D\uDECF\uFE0F 18 coaches including AC Two Tier, AC Three Tier, Sleeper, General, a Divyangjan friendly coach and a Luggage cum Brake Van\n\nPlan your journey accordingly.\n\n#SouthernRailway #NewYearSpecial #IndianRailways"
    private val TEN = "New Year Special Trains between Tirunelveli and Tambaram! \uD83C\uDF89\uD83D\uDE86\n\nTrain Nos. 06036/06035 will operate on 31st December 2026. \n\nCheck the detailed timings, stoppages and coach composition.\n\n#SouthernRailway #NewYearSpecialTrains #TrainUpdate"
    private val PTJ = "3 Days-a-Week Express Special Trains between Podanur and Dr MGR Chennai Central! \uD83D\uDE86\n\nTrain Nos. 06028/06027 will operate on Thursdays, Fridays and Sundays. \n\nCheck the detailed timings, stoppages and coach composition.\n\n#SouthernRailway #ExpressSpecials #TrainUpdate"
    private val CBE = "Express Special Trains between Coimbatore and Chennai Egmore! \uD83D\uDE86\n\nTrain Nos. 06024/06023 will operate as a special service on 3rd and 4th January 2027. \n\nCheck the detailed timings, stoppages and coach composition.\n#SouthernRailway #ExpressSpecialTrains #TrainUpdate"
    private val VANDE = "New Year Vande Bharat Special Trains\n\nTrain No: 06063/06064\n\nVande Bharat Special Trains (Trains on Demand) will operate between Chennai Egmore and Madurai on 31.12.2026 to clear the extra rush of passengers during New Year.\n\nThe trains will stop at Tambaram, Tiruchchirappalli and Dindigul.\n\nAdvance reservation opens at 14.00 hrs on 29.12.2026."
    private fun told(s: String) = post(s, t = at("2026-12-28T18:06:08+05:30")).filter { it.kind == Kind.SPECIAL }
    /** One number pair above, a line for each train below: every train has its own way, day and time, and the words of the timetable are not its name. */
    @Test fun aTrainAndItsReturnEachHaveTheirOwnLine() {
        val l = told(LTT); assertEquals(listOf("01019", "01020"), l.map { it.trainNo }); assertEquals(listOf("Lokmanya Tilak Terminus - Kanniyakumari", "Kanniyakumari - Lokmanya Tilak Terminus"), l.map { it.trainName })
        assertEquals(listOf(listOf("2026-12-30"), listOf("2026-12-31")), l.map { it.dates }); assertEquals(listOf("00:55", "15:45"), l.map { it.newTime })
        val a = alerts(LTT, t = at("2026-12-28T18:10:00+05:30")).map { it.alert }; assertEquals("New special: Lokmanya Tilak Terminus - Kanniyakumari", a[0].title); val c = Special.card(a, { null }, STN); assertEquals("Lokmanya Tilak Terminus" to "Kanniyakumari", c.from to c.to); assertTrue(c.both); assertEquals(listOf("01019  Wed 30 Dec  00:55", "01020  Thu 31 Dec  15:45"), c.trains)
    }
    /** "Train Nos. 06036/06035 will operate": the places stand only in the heading, and which train goes which way is not said. */
    @Test fun theHeadingNamesTheWay() {
        for ((s, n) in listOf(TEN to "Tirunelveli ↔ Tambaram", PTJ to "Podanur ↔ Dr MGR Chennai Central", CBE to "Coimbatore ↔ Chennai Egmore", VANDE to "Chennai Egmore ↔ Madurai Vande Bharat Special")) { val l = told(s); assertEquals(s, 2, l.size); assertTrue(l.toString(), l.all { it.trainName == n && it.newTime == null }) }
        assertEquals(listOf("2027-01-03", "2027-01-04"), told(CBE)[0].dates); assertEquals(listOf("2026-12-31"), told(VANDE)[1].dates); assertTrue("Thursdays, Fridays and Sundays", told(PTJ).all { it.dates.isEmpty() })
        val t = at("2026-12-28T21:30:00+05:30"); val v = alerts(VANDE, t = t).map { it.alert }; assertTrue("on my way", v.isNotEmpty() && v.all { it.mine }); val c = Special.card(v, { null }, STN); assertEquals("Chennai Egmore" to "Madurai", c.from to c.to); assertTrue(c.both)
        assertTrue("only the heading says that it concerns me", alerts(TEN, w = listOf(Watch("w", WatchType.ROUTE, from = "TBM", to = "TEN")), t = t).let { l -> l.size == 2 && l.all { it.alert.mine } })
        assertEquals("two ways in one post: no guess", listOf<String?>(null), told("Special Trains between Tambaram and Madurai!\nSpecial Trains between Tambaram and Tirunelveli!\n\nTrain No. 06036 will operate on 31 December 2026").map { it.trainName })
        assertEquals("one time for two trains belongs to the first", listOf("10:15", null), told("Train No. 06151/06152 Tambaram - Madurai Special will leave Tambaram at 10.15 hrs on 31 December 2026").map { it.newTime })
    }
    /** What an older version had saved is put right, and what is right stays untouched. */
    @Test fun oldAlertsAreMended() {
        val good = alerts(LTT, t = at("2026-12-28T18:10:00+05:30")).map { it.alert }; val bad = good.map { it.copy(name = "01019 DEPARTS: Lokmanya Tilak Terminus at", title = "New special: 01019 DEPARTS: Lokmanya Tilak Terminus at", dates = listOf("2026-12-30", "2026-12-31"), days = listOf("2026-12-30", "2026-12-31"), newTime = "00:55", body = "x", read = true) }
        assertEquals(good.map { it.copy(read = true) }, bad.map { eng.mend(it, p) }); for (a in good) assertSame(a, eng.mend(a, p))
        val b = alerts(TEN, t = at("2026-12-28T21:30:00+05:30")).first().alert.copy(name = "will operate", title = "New special: will operate"); assertEquals("its own words name no place", "New special: 06036", eng.mend(b, p).title)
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
    @Test fun switchedOnAtNightItWaitsForTheMorning() {
        val c = call("26 17:00").copy(rung = 1, last = ist("26 17:00").toString()); val night = ist("26 23:30"); assertNull(Special.due(c, night, quiet)); assertEquals(ist("27 06:00"), Special.next(c, night, quiet)); assertEquals(Special.Say.AGAIN, Special.due(c, ist("27 06:00"), quiet))
        val first = call("26 17:00"); assertNull("never heard, and now it is night", Special.due(first, night, quiet)); assertEquals(ist("27 06:00"), Special.next(first, night, quiet)); assertEquals(Special.Say.NEW, Special.due(first, ist("27 06:00"), quiet)); assertEquals("quiet hours are off", Special.Say.AGAIN, Special.due(c, night, Quiet(on = false)))
        assertEquals("a booking at midnight is worth waking up for", Special.Say.BOOKING, Special.due(c.copy(opens = ist("26 23:35").toString()), night, quiet))
    }
    @Test fun aSingleTrainUnderAHeadlineKeepsItsNumber() {
        val down1 = "Special Trains between Chennai Egmore and Madurai for Pongal!\n\n🚆 Train No. 06041\nChennai Egmore – Madurai\n📅 12 January 2027\n\nBooking NOW OPEN"; val a = alerts(down1).single().alert; assertEquals("06041", a.train); assertEquals(listOf("2027-01-12"), a.dates)
        assertEquals(listOf("06041  Tue 12 Jan"), Special.card(listOf(a), { null }, STN).trains)
        val back = alerts("Special Train between Madurai and Chennai Egmore after Pongal!\n\n🚆 Train No. 06042\nMadurai – Chennai Egmore\n📅 17 January 2027", known = listOf(a)).single(); assertEquals("06042", back.alert.train); assertTrue(back.notify)
        assertTrue("an ordinary train named in such a post is no special train", alerts("Pongal special trains!\n\nTrain No. 12635\nChennai Egmore - Madurai has a connection").none { it.alert.train == "12635" })
        for (x in listOf("Special trains between Chennai Egmore and Madurai CANCELLED\n\nTrain No. 06041\n12 January 2027", "Special Trains EXTENDED!\n\nTrain No. 06041\nChennai Egmore - Madurai\n12 January 2027")) assertTrue(x, alerts(x).isEmpty())
    }
    @Test fun anotherTrainBetweenTheSamePlacesIsNews() {
        val one = alerts("Pongal special train 06041 between Chennai Egmore and Madurai announced").single().alert; assertEquals(listOf("06041"), Special.card(listOf(one), { null }, STN).trains)
        assertTrue("another number", alerts("Special train 06042 between Madurai and Chennai Egmore announced", known = listOf(one)).single().notify); assertFalse("the same one, told by another office", alerts("Special train 06041 announced between Chennai Egmore and Madurai", src = fan, known = listOf(one)).single().notify)
        val bare = alerts("Pongal special trains between Chennai Egmore and Madurai announced").single().alert; assertFalse("the same day, in other words", alerts("Good news! Special trains between Chennai Egmore and Madurai for Pongal", known = listOf(bare)).single().notify)
        fun later(s: String) = post(s, gm).filter { it.kind == Kind.SPECIAL }.map { it.copy(publishedAt = "2026-12-28T10:00:00+05:30", fetchedAt = "2026-12-28T10:01:00+05:30") }.mapNotNull { eng.decide(it, watches, listOf(bare), at("2026-12-28T10:02:00+05:30"), quiet) }
        assertTrue("two days later", later("More special trains between Chennai Egmore and Madurai for Pongal").single().notify); assertFalse("only about the booking", later("Booking for special trains between Chennai Egmore and Madurai is on").single().notify)
        val day = alerts("Special train between Chennai Egmore and Madurai on 12 January 2027").single().alert; assertTrue("another day", alerts("Special train between Chennai Egmore and Madurai on 19 January 2027", known = listOf(day)).single().notify)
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
