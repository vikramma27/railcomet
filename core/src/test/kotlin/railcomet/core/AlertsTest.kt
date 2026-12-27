package railcomet.core

import org.junit.Assert.*
import org.junit.Test

class AlertsTest {
    private val eng = AlertEngine(Matcher(TT), STN) { TT.train(it)?.name }
    private val now = at("2027-01-04T12:00:00+05:30"); private val quiet = Quiet()
    private fun ev(kind: Kind, no: String?, dates: List<String> = listOf("2027-01-05"), src: Source = SR, delay: Int? = null, from: String? = null, to: String? = null, skips: List<String> = emptyList(), time: String? = null, pub: String = "2027-01-04T11:30:00+05:30", orig: String = "o") = NoticeParser.event(kind, no, null, dates, orig, src, at(pub), at(pub).plusSeconds(60), from, to, skips, delay, time)
    private val train = Watch("a", WatchType.TRAIN, "12635"); private fun d(e: RailEvent, w: List<Watch> = listOf(train), known: List<Alert> = emptyList(), t: java.time.Instant = now) = eng.decide(e, w, known, t, quiet)

    @Test fun everyKindMakesAnAlertWithSourceAndTime() {
        for (e in listOf(ev(Kind.CANCELLED, "12635"), ev(Kind.PARTLY, "12635", from = "TPJ", to = "MDU"), ev(Kind.DELAYED, "12635", listOf("2027-01-04"), RR, 25), ev(Kind.RESCHEDULED, "12635", time = "15:00"), ev(Kind.DIVERTED, "12635", skips = listOf("DG")), ev(Kind.REGULATED, "12635", delay = 30), ev(Kind.SPECIAL, "12635"), ev(Kind.PLATFORM, "12635", time = "4"))) {
            val x = d(e); assertNotNull(e.kind.name, x); assertTrue(x!!.notify); assertTrue(x.alert.source.name.isNotEmpty()); assertNotNull(instant(x.alert.eventAt)); assertTrue(x.alert.title.isNotBlank())
        }
    }
    @Test fun mutingATrainWinsOverItsRoute() { val route = Watch("r", WatchType.ROUTE, from = "MS", to = "MDU"); assertNotNull(d(ev(Kind.CANCELLED, "12635"), listOf(route))); assertNull(d(ev(Kind.CANCELLED, "12635"), listOf(route, train.copy(muted = true)))); assertNotNull(d(ev(Kind.CANCELLED, "12637"), listOf(route, train.copy(muted = true)))) }
    @Test fun sameNoticeTwiceIsOneAlert() { val e = ev(Kind.CANCELLED, "12635"); val a = d(e)!!.alert; assertNull(d(e, known = listOf(a))); assertFalse(d(ev(Kind.CANCELLED, "12635", src = RR), known = listOf(a))!!.notify) }
    @Test fun cancellationReversedUpdatesTheSameNotification() { val a = d(ev(Kind.CANCELLED, "12635"))!!.alert; val b = d(ev(Kind.RESTORED, "12635", pub = "2027-01-04T11:50:00+05:30"), known = listOf(a))!!; assertEquals(a.notif, b.alert.notif); assertTrue(b.notify); assertEquals(AlertState.RESTORED, b.alert.state) }
    /** The printed book names only the bigger stops. A watched small station must still be matched when the server's list knows it, and a full list must still say no. */
    @Test fun aStopMissingFromThePrintedBookIsStillMatched() {
        val book = DAYTRAIN.copy(src = "tag2026:21", stops = DAYTRAIN.stops.filter { it.c in setOf("MS", "TPJ", "MDU") }); val tt = Timetable(listOf(book), STN); val cgl = Watch("s", WatchType.STATION, station = "CGL"); val leg = Watch("r", WatchType.ROUTE, from = "CGL", to = "MDU"); val e = ev(Kind.CANCELLED, "12635")
        fun m(spare: Train?, w: Watch): Match? { return Matcher(tt) { spare }.match(e, w) }
        assertNotNull(m(DAYTRAIN, cgl)); assertNotNull(m(DAYTRAIN, leg)); assertNull("nobody knows more", m(null, cgl)); assertNotNull("the book is enough", m(null, Watch("m", WatchType.ROUTE, from = "MS", to = "MDU")))
        assertNull("a full list is trusted", Matcher(TT) { DAYTRAIN.copy(stops = DAYTRAIN.stops + Stop("CBE", 1400)) }.match(e, Watch("c", WatchType.STATION, station = "CBE")))
    }
    @Test fun restoredWithoutACancellationSaysNothing() = assertNull(d(ev(Kind.RESTORED, "12635")))
    @Test fun changedTimeUpdatesTheSameNotification() { val a = d(ev(Kind.RESCHEDULED, "12635", time = "15:00"))!!.alert; val b = d(ev(Kind.RESCHEDULED, "12635", time = "16:30", pub = "2027-01-04T11:50:00+05:30"), known = listOf(a))!!; assertEquals(a.notif, b.alert.notif); assertTrue(b.alert.title.contains("16:30")) }
    @Test fun aNewTimeIsWrittenAsPeopleSayIt() {
        val a = d(ev(Kind.RESCHEDULED, "12635", src = RR, time = "2027-01-05T15:00:00+05:30"))!!.alert; assertTrue(a.title, a.title.endsWith("now leaves at 15:00")); assertFalse(a.body, "T15" in a.body)
        val same = d(ev(Kind.RESCHEDULED, "12635", time = "15:00"), known = listOf(a))!!; assertFalse("the same time in another spelling", same.notify); assertNull(same.alert.conflict); assertEquals(Label.OFFICIAL, same.alert.source.label)
        assertTrue(d(ev(Kind.RESCHEDULED, "12635", time = "2027-01-06T00:30+05:30"))!!.alert.title.endsWith("now leaves at 00:30 on 6 Jan"))
    }
    @Test fun aSpecialTrainToldByThreeOfficesIsOneAlert() {
        val w = listOf(Watch("s", WatchType.SPECIALS)); fun sp(s: String, src: Source, pub: String = "2027-01-04T11:30:00+05:30") = NoticeParser.event(Kind.SPECIAL, null, s, emptyList(), s, src, at(pub), at(pub))
        val x = Source("tvc-x", "Trivandrum Division on X", Label.OFFICIAL); val a = d(sp("Pongal special trains between Tambaram and Tirunelveli announced", NEWS), w)!!.alert; assertEquals(Label.UNCONFIRMED, a.source.label)
        val b = d(sp("Pongal Special Trains between Tambaram and Tirunelveli!\n#Train", x), w, listOf(a))!!; assertFalse(b.notify); assertEquals(a.key, b.alert.key); assertEquals("the railway's own word is on top", x, b.alert.source); assertEquals(1, b.alert.also.size)
        assertFalse(d(sp("Southern Railway has notified special trains\nTirunelveli - Tambaram via Madurai, Dindigul", SR), w, listOf(b.alert))!!.notify); assertTrue("another pair of places", d(sp("Pongal Special Trains between Kollam and Tirunelveli!", x), w, listOf(a))!!.notify)
        assertNull("a week old and without a day", d(sp("Special Trains between Kollam and Erode!", x, "2026-12-29T11:30:00+05:30"), w)); assertTrue("a month later it is new again", d(sp("Special Trains between Tambaram and Tirunelveli!", x), w, listOf(a.copy(eventAt = "2026-12-01T10:00:00+05:30")))!!.notify)
    }
    @Test fun officialWinsAndTheConflictShows() {
        val third = d(ev(Kind.CANCELLED, "12635", src = RR))!!.alert; val off = d(ev(Kind.PARTLY, "12635", from = "TPJ", to = "MDU", pub = "2027-01-04T11:00:00+05:30"), known = listOf(third))!!
        assertEquals(Label.OFFICIAL, off.alert.source.label); assertNotNull(off.alert.conflict)
        val back = d(ev(Kind.DIVERTED, "12635", src = RR, pub = "2027-01-04T11:55:00+05:30"), known = listOf(off.alert))!!; assertFalse(back.notify); assertEquals(Kind.PARTLY, back.alert.kind); assertNotNull(back.alert.conflict)
    }
    @Test fun aSecondSourceIsNamedWithoutASecondAlert() {
        val a = d(ev(Kind.CANCELLED, "12635", src = RR))!!.alert; assertTrue(a.also.isEmpty())
        val b = d(ev(Kind.CANCELLED, "12635"), known = listOf(a))!!; assertFalse(b.notify); assertEquals(SR, b.alert.source); assertEquals(listOf(RR), b.alert.also)
        assertNull("already heard", d(ev(Kind.CANCELLED, "12635", src = RR, pub = "2027-01-04T11:50:00+05:30"), known = listOf(b.alert)))
        val first = d(ev(Kind.CANCELLED, "12635"))!!.alert; val c = d(ev(Kind.CANCELLED, "12635", src = RR, pub = "2027-01-04T11:50:00+05:30"), known = listOf(first))!!; assertFalse(c.notify); assertEquals(SR, c.alert.source); assertEquals(listOf(RR), c.alert.also)
        val e = ev(Kind.CANCELLED, "12637", src = RR).copy(otherSources = listOf(RR, SR)); assertEquals(listOf(SR), d(e, listOf(train.copy(train = "12637")))!!.alert.also)
        // Someone who said something else does not confirm the new word.
        assertTrue(d(ev(Kind.PARTLY, "12635", from = "TPJ", to = "MDU", pub = "2027-01-04T11:55:00+05:30"), known = listOf(b.alert))!!.alert.also.isEmpty())
    }
    @Test fun delayAlertsOnlyOnARealChange() {
        val day = listOf("2027-01-04"); assertNull(d(ev(Kind.DELAYED, "12635", day, RR, 8))); val a = d(ev(Kind.DELAYED, "12635", day, RR, 20))!!.alert
        assertFalse(d(ev(Kind.DELAYED, "12635", day, RR, 26, pub = "2027-01-04T11:40:00+05:30"), known = listOf(a))!!.notify)
        assertTrue(d(ev(Kind.DELAYED, "12635", day, RR, 45, pub = "2027-01-04T11:45:00+05:30"), known = listOf(a))!!.notify)
    }
    private val fan = Source("tnri-x", "Tamil Nadu Railway Info on X", Label.UNCONFIRMED)
    /** Words of somebody who is not the railway: said as such, quiet at night, and loud once when the railway says the same. */
    @Test fun aRumourIsCalledOneUntilTheRailwaySaysIt() {
        val x = d(ev(Kind.CANCELLED, "12635", src = fan))!!; assertTrue(x.notify); assertTrue(x.alert.title, x.alert.title.startsWith("Not confirmed: ")); assertTrue(x.alert.loose); val night = at("2027-01-04T23:30:00+05:30"); assertFalse("not in the night", d(ev(Kind.CANCELLED, "12635", src = fan, pub = "2027-01-04T23:20:00+05:30"), t = night)!!.sound)
        for (src in listOf(SR, RR)) { val y = d(ev(Kind.CANCELLED, "12635", src = src, pub = "2027-01-04T11:50:00+05:30"), known = listOf(x.alert))!!; assertTrue("confirming it is news", y.notify); assertTrue(y.sound); assertEquals("the same notification", x.alert.notif, y.alert.notif); assertFalse(y.alert.loose); assertFalse(y.alert.title, "Not confirmed" in y.alert.title); assertEquals(src, y.alert.source); assertEquals(listOf(fan), y.alert.also); assertFalse(y.alert.read)
            val z = d(ev(Kind.CANCELLED, "12635", src = if (src == SR) RR else SR, pub = "2027-01-04T11:55:00+05:30"), known = listOf(y.alert)); assertTrue("only once", z == null || !z.notify) }
        assertNull(d(ev(Kind.CANCELLED, "12635", src = fan), known = listOf(x.alert))) }
    @Test fun aRumourNeverOverrulesTheRailway() {
        val a = d(ev(Kind.CANCELLED, "12635"))!!.alert; val b = d(ev(Kind.RESTORED, "12635", src = fan, pub = "2027-01-04T11:55:00+05:30"), known = listOf(a))!!; assertFalse(b.notify); assertEquals(Kind.CANCELLED, b.alert.kind); assertEquals(SR, b.alert.source); assertNotNull(b.alert.conflict)
        val r = d(ev(Kind.CANCELLED, "12635", src = fan))!!.alert; val c = d(ev(Kind.PARTLY, "12635", from = "TPJ", to = "MDU", pub = "2027-01-04T11:20:00+05:30"), known = listOf(r))!!; assertTrue(c.notify); assertEquals(Kind.PARTLY, c.alert.kind); assertEquals(SR, c.alert.source); assertFalse("Not confirmed" in c.alert.title) }
    private fun named(no: String, words: String = "சேலம் எக்ஸ்பிரஸ் ($no) இன்று தாமதம்!", src: Source = fan, pub: String = "2027-01-04T11:30:00+05:30") = NoticeParser(STN).read(NoticeParser.event(Kind.NOTICE, null, null, emptyList(), words, src, at(pub), at(pub).plusSeconds(60), parsed = false)).first { it.named && it.trainNo == no }
    /** A post in Tamil, or one that is not clear: the owner reads it, and the app says nothing of its own. */
    @Test fun aPostThatNamesYourTrainReachesYouInItsOwnWords() {
        val x = d(named("12635"))!!; assertTrue(x.notify); assertTrue(x.sound); assertEquals(Kind.NOTICE, x.alert.kind); assertTrue(x.alert.title, x.alert.title.endsWith("is named in a post")); assertEquals("சேலம் எக்ஸ்பிரஸ் (12635) இன்று தாமதம்!", x.alert.body)
        assertNull("the same post again", d(named("12635"), known = listOf(x.alert))); val y = d(named("12635", "வைகை (12635) இன்னும் தாமதம்"), known = listOf(x.alert))!!; assertTrue("the next post is news", y.notify); assertNotEquals("and does not wipe out the first", x.alert.key, y.alert.key)
        val route = Watch("r", WatchType.ROUTE, from = "MS", to = "MDU"); val spot = Watch("s", WatchType.STATION, station = "MS"); assertNull("only for whoever watches the train itself", d(named("12635"), listOf(route, spot, Watch("p", WatchType.SPECIALS)))); assertNull(d(named("12637"))); assertNull(d(named("12635"), listOf(train.copy(muted = true)))); assertNull("yesterday's", d(named("12635", pub = "2027-01-03T09:00:00+05:30")))
        assertFalse("not in the night", d(named("12635", pub = "2027-01-04T23:20:00+05:30"), t = at("2027-01-04T23:30:00+05:30"))!!.sound)
        val o = d(ev(Kind.RESCHEDULED, "12635", listOf("2027-01-04"), time = "15:00"))!!.alert; val z = d(named("12635"), known = listOf(o))!!; assertTrue(z.notify); assertFalse("the railway has already said it aloud", z.sound); assertNotEquals(o.key, z.alert.key); assertTrue("what the railway says later is loud", d(ev(Kind.CANCELLED, "12635", listOf("2027-01-04")), known = listOf(x.alert))!!.sound) }
    @Test fun aSpecialTrainWithAndWithoutItsDays() { val w = listOf(Watch("s", WatchType.SPECIALS)); val a = d(ev(Kind.SPECIAL, "06193", emptyList(), fan), w)!!; assertTrue(a.notify); val b = d(ev(Kind.SPECIAL, "06193", listOf("2027-01-07"), SR, time = "23:55"), w, listOf(a.alert))!!; assertFalse("told once", b.notify); assertEquals(SR, b.alert.source); assertEquals(listOf("2027-01-07"), b.alert.dates); assertEquals(a.alert.notif, b.alert.notif); assertEquals(listOf(fan), b.alert.also)
        val c = d(ev(Kind.SPECIAL, "06193", emptyList(), fan, pub = "2027-01-04T11:50:00+05:30", orig = "x"), w, listOf(b.alert)); assertTrue(c == null || (!c.notify && c.alert.dates == listOf("2027-01-07") && c.alert.source == SR)) }
    @Test fun aSpecialTrainNeedsNoWarningWords() = assertFalse("Not confirmed" in d(ev(Kind.SPECIAL, "12635", src = fan))!!.alert.title)
    @Test fun quietHoursHoldLatenessButNotCancellations() { val night = at("2027-01-04T23:30:00+05:30"); assertFalse(d(ev(Kind.DELAYED, "12637", listOf("2027-01-04"), RR, 40, pub = "2027-01-04T23:20:00+05:30"), listOf(Watch("b", WatchType.TRAIN, "12637")), t = night)!!.sound); assertTrue(d(ev(Kind.CANCELLED, "12635"), t = night)!!.sound) }
    @Test fun overnightTrainUsesTheDayAtTheWatchedStation() {
        val w = Watch("c", WatchType.STATION, station = "TPJ", days = "0100000") // Tuesday
        assertNotNull("leaves Monday, reaches Tiruchchirappalli on Tuesday", d(ev(Kind.CANCELLED, "12637", listOf("2027-01-04")), listOf(w))); assertNull(d(ev(Kind.CANCELLED, "12637", listOf("2027-01-05")), listOf(w)))
        assertEquals(listOf("2027-01-05"), d(ev(Kind.CANCELLED, "12637", listOf("2027-01-04")), listOf(w))!!.alert.days)
    }
    @Test fun partCancelledPastTheWatchedStation() {
        val e = ev(Kind.PARTLY, "12635", from = "TPJ", to = "MDU"); assertTrue(d(e, listOf(Watch("d", WatchType.STATION, station = "DG")))!!.alert.title.contains("no longer stops at Dindigul"))
        assertNull("Villupuram is still served", d(e, listOf(Watch("e", WatchType.STATION, station = "VM")))); assertNull("so is the last stop it reaches", d(e, listOf(Watch("f", WatchType.STATION, station = "TPJ"))))
    }
    @Test fun cutTrainNamesTheStopItReallyMisses() { val route = Watch("r", WatchType.ROUTE, from = "MS", to = "MDU"); val x = d(ev(Kind.PARTLY, "12635", from = "TPJ", to = "MDU"), listOf(route))!!.alert; assertTrue(x.title, x.title.contains("Madurai") && !x.title.contains("Egmore")); val y = d(ev(Kind.PARTLY, "12635", from = "MS", to = "TBM"), listOf(route))!!.alert; assertTrue(y.title, y.title.contains("Egmore")) }
    @Test fun anUndatedListSaysFirstSeen() { val e = ev(Kind.CANCELLED, "12635", src = RR); assertTrue(d(e)!!.alert.dated); val u = d(e.copy(id = "u", publishedAt = null))!!.alert; assertFalse(u.dated); assertEquals(instant(e.fetchedAt), instant(u.eventAt)) }
    @Test fun divertedPastTheWatchedStation() { val e = ev(Kind.DIVERTED, "12635", skips = listOf("DG")); assertTrue(d(e, listOf(Watch("g", WatchType.STATION, station = "DG")))!!.alert.lost); assertNull(d(e, listOf(Watch("h", WatchType.STATION, station = "TPJ")))) }
    @Test fun routeAndTimeWindow() { val e = ev(Kind.CANCELLED, "12635"); assertNotNull(d(e, listOf(Watch("i", WatchType.ROUTE, from = "MS", to = "MDU", fromMin = 720, toMin = 900)))); assertNull(d(e, listOf(Watch("j", WatchType.ROUTE, from = "MS", to = "MDU", fromMin = 300, toMin = 600)))); assertNull(d(e, listOf(Watch("k", WatchType.ROUTE, from = "MDU", to = "MS")))) }
    @Test fun expiredAndLateNews() { assertNull("the day is over", d(ev(Kind.CANCELLED, "12635", listOf("2027-01-02")))); assertNull("an old delay", d(ev(Kind.DELAYED, "12635", listOf("2027-01-04"), RR, 40, pub = "2027-01-04T03:00:00+05:30"))); assertTrue(d(ev(Kind.CANCELLED, "12635", pub = "2027-01-04T06:00:00+05:30"))!!.alert.late) }
    @Test fun mutedAndUnreadStaySilent() { assertNull(d(ev(Kind.CANCELLED, "12635"), listOf(train.copy(muted = true)))); assertNull(d(ev(Kind.CANCELLED, "12635").copy(parsed = false))) }
    @Test fun aCycloneIsOneSummary() { val l = (1..6).map { Decision(d(ev(Kind.CANCELLED, "12635"))!!.alert, true, true, "new") }; assertTrue(eng.summary(l)!!.contains("6")); assertNull(eng.summary(l.take(3))) }
    @Test fun aSummaryCountsOnlyTrainsInTrouble() { fun x(k: Kind, src: Source = SR) = d(ev(k, "12635", src = src, time = "15:00", from = "TPJ", to = "MDU"), listOf(train, Watch("s", WatchType.SPECIALS)))!!.let { it.copy(notify = true) }
        assertEquals("6 new special trains", eng.summary(List(6) { x(Kind.SPECIAL) })); assertEquals("2 of your trains are affected, 1 cancelled, and 5 more alerts", eng.summary(List(5) { x(Kind.SPECIAL) } + x(Kind.CANCELLED) + x(Kind.RESCHEDULED))); assertEquals("a rumour is not counted as cancelled", "5 of your trains are affected", eng.summary(List(5) { x(Kind.CANCELLED, fan) })) }
    @Test fun onePostAboutManyTrainsIsOneAlert() { val s = "57 ரயில்களின் நிறுத்தம் நீட்டிப்பு\n12635/36, 12637/38"; val w = listOf("12635", "12636", "12637").map { Watch(it, WatchType.TRAIN, it) }; val a = d(named("12635", s), w)!!; val b = d(named("12636", s), w, listOf(a.alert))!!; assertFalse(b.notify); assertEquals(a.alert.key, b.alert.key); val c = d(named("12637", s), w, listOf(b.alert))!!; assertTrue(c.alert.title, "and 2 more of your trains" in c.alert.title); assertNull(d(named("12636", s), w, listOf(c.alert))) }
    /** Most long trains here run through the night. What is late at one in the morning is still on its way. */
    @Test fun anOvernightTrainIsNotOverAtMidnight() {
        val w = listOf(Watch("n", WatchType.TRAIN, "12637")); val t = at("2027-01-05T01:00:00+05:30"); val a = d(ev(Kind.DELAYED, "12637", listOf("2027-01-04"), RR, 40, pub = "2027-01-05T00:50:00+05:30"), w, t = t)!!; assertTrue(a.notify); assertTrue(a.alert.live(t)); assertTrue("until it is in Madurai", a.alert.live(at("2027-01-05T06:30:00+05:30"))); assertFalse(a.alert.live(at("2027-01-05T08:00:00+05:30")))
        assertNull("nobody waits for it any more", d(ev(Kind.CANCELLED, "12637", listOf("2027-01-04"), pub = "2027-01-05T08:00:00+05:30"), w, t = at("2027-01-05T08:05:00+05:30")))
        assertNotNull("leaves ten hours late", d(ev(Kind.RESCHEDULED, "12637", listOf("2027-01-04"), time = "2027-01-05T07:40:00+05:30", pub = "2027-01-05T10:00:00+05:30"), w, t = at("2027-01-05T12:00:00+05:30")))
        assertNull("a station the train left before midnight", d(ev(Kind.CANCELLED, "12637", listOf("2027-01-04"), pub = "2027-01-05T00:50:00+05:30"), listOf(Watch("s", WatchType.STATION, station = "MS")), t = t)); assertNotNull(d(ev(Kind.CANCELLED, "12637", listOf("2027-01-04"), pub = "2027-01-05T00:50:00+05:30"), listOf(Watch("r", WatchType.ROUTE, from = "MS", to = "MDU")), t = t))
        assertTrue("a train nobody knows may still be running the day after", d(ev(Kind.CANCELLED, "19999", listOf("2027-01-04"), pub = "2027-01-05T00:50:00+05:30"), listOf(Watch("x", WatchType.TRAIN, "19999")), t = t)!!.notify)
    }
    private val ten = (1..10).map { "2027-01-%02d".format(it) }
    @Test fun aWordAboutOneDayLeavesTheOthersAlone() {
        val a = d(ev(Kind.CANCELLED, "12635", ten))!!.alert; val b = d(ev(Kind.RESTORED, "12635", listOf("2027-01-05"), pub = "2027-01-04T11:50:00+05:30"), known = listOf(a))!!
        assertTrue(b.notify); assertEquals(AlertState.RESTORED, b.alert.state); assertEquals(listOf("2027-01-05"), b.alert.dates); assertNotEquals("its own notification", a.notif, b.alert.notif); val left = b.rest.single(); assertEquals(a.key, left.key); assertEquals(Kind.CANCELLED, left.kind); assertEquals(ten - "2027-01-05", left.dates); assertTrue(left.body, "9 dates" in left.body); assertTrue(b.gone.isEmpty())
        val known = listOf(left, b.alert); assertNull("the first notice read again changes nothing", d(ev(Kind.CANCELLED, "12635", ten), known = known))
        val c = d(ev(Kind.DIVERTED, "12635", listOf("2027-01-04", "2027-01-05", "2027-01-06"), pub = "2027-01-04T11:55:00+05:30"), known = known)!!; assertEquals(Kind.DIVERTED, c.alert.kind); assertEquals(ten - listOf("2027-01-04", "2027-01-05", "2027-01-06"), c.rest.single().dates); assertEquals("the word about the 5th is out of date", listOf(b.alert.key), c.gone)
        val all = d(ev(Kind.RESTORED, "12635", ten, pub = "2027-01-04T11:58:00+05:30"), known = known)!!; assertEquals("all days: the same notification", a.notif, all.alert.notif); assertTrue(all.rest.isEmpty())
        val night = d(ev(Kind.CANCELLED, "12637", ten), listOf(Watch("s", WatchType.STATION, station = "TPJ")))!!.alert; assertEquals(1, night.shift); assertEquals("the days at the station move with it", listOf("2027-01-02", "2027-01-03"), night.without(ten.drop(2))!!.days)
    }
    @Test fun moreDaysForTheSameMatterAreAdded() {
        val a = d(ev(Kind.CANCELLED, "12635", ten.take(6)))!!.alert; val b = d(ev(Kind.CANCELLED, "12635", ten.drop(4), pub = "2027-01-04T11:50:00+05:30"), known = listOf(a))!!; assertTrue(b.notify); assertEquals(ten, b.alert.dates); assertEquals(a.notif, b.alert.notif)
        val c = d(ev(Kind.CANCELLED, "12635", listOf("2027-01-05"), pub = "2027-01-04T11:55:00+05:30"), known = listOf(b.alert))!!; assertFalse("one of the days it already had", c.notify); assertEquals(ten, c.alert.dates)
        val o = d(ev(Kind.CANCELLED, "12635", listOf("2027-01-05")))!!.alert; val e = d(ev(Kind.CANCELLED, "12635", listOf("2027-01-05", "2027-01-06"), RR, pub = "2027-01-04T11:55:00+05:30"), known = listOf(o))!!; assertTrue("a day the railway has not spoken of", e.notify); assertEquals(listOf("2027-01-06"), e.alert.dates); assertEquals(RR, e.alert.source); assertEquals(SR, e.rest.single().source)
    }
    @Test fun cancelledAgainAfterRunningAgain() {
        val one = ev(Kind.CANCELLED, "12635"); val a = d(one)!!.alert; val b = d(ev(Kind.RESTORED, "12635", pub = "2027-01-04T11:40:00+05:30"), known = listOf(a))!!.alert; assertNull("the old notice is read again", d(one, known = listOf(b)))
        val c = d(ev(Kind.CANCELLED, "12635", pub = "2027-01-04T11:50:00+05:30"), known = listOf(b))!!; assertTrue(c.notify); assertEquals(Kind.CANCELLED, c.alert.kind); assertEquals(a.notif, c.alert.notif); assertNull("a list without a time cannot say so", d(one.copy(publishedAt = null, fetchedAt = "2027-01-04T11:55:00+05:30"), known = listOf(b)))
    }
    @Test fun aTrainThatMakesUpTimeLosesTheOldNumber() {
        val day = listOf("2027-01-04"); fun late(n: Int, at: String) = ev(Kind.DELAYED, "12635", day, RR, n, pub = "2027-01-04T$at:00+05:30")
        val a = d(late(60, "11:00"))!!.alert
        val b = d(late(4, "11:30"), known = listOf(a))!!; assertFalse("worth no sound", b.notify); assertTrue(b.fresh); assertEquals(4, b.alert.delayMin); assertTrue(b.alert.title, "4 min late" in b.alert.title); assertTrue(d(late(0, "11:40"), known = listOf(b.alert))!!.alert.title.endsWith("is on time now"))
        assertTrue("late again", d(late(60, "11:50"), known = listOf(b.alert))!!.notify); assertNull("on time from the start is no news", d(late(0, "11:30"))); assertTrue("still very late is news", d(late(25, "11:30"), known = listOf(a))!!.notify)
    }
    /** A ticket or an alarm watches its own train by itself, on its own day only. */
    @Test fun aTicketWatchesItsOwnRun() {
        val w = listOf(Watch("ticket:1", WatchType.TRAIN, "12637", from = "TPJ", to = "MDU", on = "2027-01-06")); fun at(k: Kind, dates: List<String>, pub: String = "2027-01-04T11:30:00+05:30", from: String? = null, to: String? = null) = d(ev(k, "12637", dates, pub = pub, from = from, to = to), w)
        val a = at(Kind.CANCELLED, ten)!!.alert; assertEquals("the day you board", listOf("2027-01-07"), a.days); assertNull("another day's train", at(Kind.CANCELLED, listOf("2027-01-05")))
        assertTrue(at(Kind.PARTLY, listOf("2027-01-06"), from = "MS", to = "TPJ")!!.alert.let { !it.lost }); val cut = at(Kind.PARTLY, listOf("2027-01-06"), from = "TPJ", to = "MDU")!!.alert; assertTrue(cut.lost); assertTrue(cut.title, "Madurai" in cut.title); assertTrue(at(Kind.PARTLY, listOf("2027-01-06"), from = "MS", to = "MDU")!!.alert.lost)
        assertNotNull("a post without a day, two days before", d(named("12637"), w)); assertNull("weeks before", d(named("12637"), w.map { it.copy(on = "2027-01-20") })); assertNull("only its own train", d(ev(Kind.CANCELLED, "12635", ten), w))
        assertNotNull("the boarding stop is not in the list on this phone", d(ev(Kind.CANCELLED, "12637", ten), w.map { it.copy(from = "KPD") })); assertNull("a muted train stays silent", d(ev(Kind.CANCELLED, "12637", ten), w + Watch("m", WatchType.TRAIN, "12637", muted = true)))
    }
    @Test fun goodNewsIsNotCountedAsTrouble() { fun x(k: Kind) = Decision(d(ev(Kind.CANCELLED, "12635"))!!.alert.copy(kind = k), true, true, "x")
        assertEquals("6 of your trains run again", eng.summary(List(6) { x(Kind.RESTORED) })); assertEquals("3 of your trains are affected, 3 cancelled, 2 run again", eng.summary(List(3) { x(Kind.CANCELLED) } + List(2) { x(Kind.RESTORED) })) }
    @Test fun correctionByReference() { val e = ev(Kind.CANCELLED, "12635"); val a = d(e)!!.alert; val fix = ev(Kind.CANCELLED, "12635", listOf("2027-01-08"), pub = "2027-01-04T11:50:00+05:30").copy(replaces = e.id); val b = d(fix, known = listOf(a))!!; assertEquals(a.notif, b.alert.notif); assertEquals(listOf("2027-01-08"), b.alert.dates) }
    @Test fun freshness() { assertEquals(Fresh.LIVE, Age.of(now.minusSeconds(299), now)); assertEquals(Fresh.STALE, Age.of(now.minusSeconds(600), now)); assertEquals(Fresh.OLD, Age.of(now.minusSeconds(901), now)); assertEquals(Fresh.OLD, Age.of(null, now)); assertNull(Age.skew(now, now.plusSeconds(60))); assertEquals(3600L, Age.skew(now.plusSeconds(3600), now)) }
    @Test fun indianTimeAnywhere() { val z = java.util.TimeZone.getDefault(); try { java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("America/New_York")); assertEquals("17:42", hm(at("2026-12-27T12:12:00Z"))) } finally { java.util.TimeZone.setDefault(z) } }
    @Test fun aTrainKnownOnlyFromTheRouteListStillAlerts() {
        val stub = Train("20635", "Ananthapuri Superfast Express", "SF", null, src = "leg", stops = listOf(Stop("MS", null, 1190, 0.0), Stop("MDU", 1635, null, null))); val w = Watch("r", WatchType.ROUTE, from = "MS", to = "MDU"); val e = ev(Kind.CANCELLED, "20635")
        assertNull(AlertEngine(Matcher(TT), STN) { null }.decide(e, listOf(w), emptyList(), now, quiet)); val x = AlertEngine(Matcher(TT) { if (it == "20635") stub else null }, STN) { stub.name }.decide(e, listOf(w), emptyList(), now, quiet)!!; assertTrue(x.notify); assertTrue(x.alert.title.contains("Ananthapuri"))
        assertNull(AlertEngine(Matcher(TT) { stub }, STN) { null }.decide(e, listOf(w.copy(from = "MDU", to = "MS")), emptyList(), now, quiet))
    }
}
