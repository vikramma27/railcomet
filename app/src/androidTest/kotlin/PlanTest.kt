package io.github.vikramma27.railcomet

import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import io.github.vikramma27.railcomet.alerts.Notify
import io.github.vikramma27.railcomet.data.*
import io.github.vikramma27.railcomet.trip.Planner
import io.github.vikramma27.railcomet.ui.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import railcomet.core.*
import java.time.Instant
import java.time.LocalDate
import kotlin.concurrent.thread

/** The day of a journey, lived through on the phone: the clock is moved, the phone is carried to other places, and what it says and shows is read. */
class PlanTest : Phone() {
    private val lm by lazy { ctx.getSystemService(LocationManager::class.java) }; private val kinds = listOf("gps", "network", "fused"); @Volatile private var at: Pair<Double, Double>? = null; @Volatile private var alive = true; private lateinit var sent: Sent
    private val night = Made.TICKET.copy(id = "n1", pnr = "4512345688", train = "12637", trainName = "Pandian Express", cls = "SL", riders = listOf(Rider("A KUMAR", "41", "CNF", "CNF", "S5", "42")))
    private val guindy = 13.0100 to 80.2140; private val central = 13.0825 to 80.2750; private val egmore = 13.0790 to 80.2600; private val outing = "12637|${Made.DAY}|MS"
    /** Every way Android can learn its place says the same, and keeps saying it. */
    @Before fun carry() {
        sent = Sent(ctx.packageName); ins.addMonitor(sent); sh("appops set ${ctx.packageName} android:mock_location allow"); at = null; alive = true
        for (k in kinds) { runCatching { lm.removeTestProvider(k) }; runCatching { lm.addTestProvider(k, false, false, false, false, true, true, true, 1, 1); lm.setTestProviderEnabled(k, true) } }
        thread(isDaemon = true) { while (alive) { at?.let { (a, b) -> for (k in kinds) runCatching { lm.setTestProviderLocation(k, Location(k).apply { latitude = a; longitude = b; accuracy = 5f; time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos() }) } }; Thread.sleep(400) } }
    }
    @After fun drop() { alive = false; ins.removeMonitor(sent); Thread.sleep(500); for (k in kinds) runCatching { lm.removeTestProvider(k) }; Lang.tamil = false }
    private fun stand(p: Pair<Double, Double>) { at = p; Planner.forget(); Thread.sleep(1200) }
    /** Moves the app's clock, the way a server does that knows the time better than the phone. */
    private fun clock(h: Int, m: Int, day: String = Made.DAY) { Fake.skew = Made.ist(h * 60 + m, day).epochSecond - Instant.now().epochSecond; wait { Repo.checkHealth() }; if (scene != null) main { ui.now = Repo.now() } }
    private fun ready(k: Ticket = night, f: (Settings) -> Settings = { it }) { wait { Made.ALL.forEach { Repo.keepTrain(it) }; Repo.saveTicket(k); Repo.set { f(it.copy(ahead = true)) } }; until("the ticket") { Repo.tickets.value.any { it.id == k.id } } }
    private fun look() = wait { Planner.look(ctx) }
    private fun said(what: String): Int { until("the reminder \"$what\", not ${notes().map { title(it.id) }}") { notes().any { title(it.id)?.contains(what) == true } }; return notes().first { title(it.id)?.contains(what) == true }.id }
    private fun fine(where: String) { assertEquals("", (reachable(where) + synchronized(Ui.cut) { Ui.cut.toList() }.map { "$where: cut off: $it" }).joinToString("\n")); Ui.cut.clear() }

    // ---- What is said while the app is closed
    @Test fun theDaysBefore() {
        stand(guindy); ready(night.copy(date = "2027-01-06")); clock(17, 30); look(); val a = said("In 2 days: Pandian Express"); assertTrue(big(a), "Chennai Egmore, not MGR Chennai Central" in big(a)!! && "S5" in big(a)!!); assertFalse("a locked phone names no berth", "42" in big(a)!!); assertEquals(Notify.AHEAD, notes().single().notification.channelId)
        assertEquals("the next look is the evening before", Made.ist(19 * 60, "2027-01-05"), Planner.planned); look(); assertEquals("said once", 1, notes().size)
        clock(19, 1, "2027-01-05"); look(); val b = said("Tomorrow: Pandian Express, 21:40"); assertEquals("in place of the older one", 1, notes().size); assertEquals(a, b); assertTrue(big(b), "Leave by about" in big(b)!! && "ID card" in big(b)!!)
        wait { Repo.set { it.copy(ahead = false) } }; look(); until("silence") { notes().isEmpty() }; assertEquals("no more reminders, but the platform is still looked for", Made.ist(1300 - 120, "2027-01-06"), Planner.planned)
    }
    @Test fun timeToLeave() {
        stand(guindy); ready(); clock(20, 12); look(); val n = said("Time to leave for Chennai Egmore"); assertTrue(big(n), "by road" in big(n)!! && "Not from MGR Chennai Central" in big(n)!! && "21:40" in big(n)!!); val k = notes().single().notification; assertEquals(Notify.GO, k.channelId); assertEquals(listOf("Directions", "I'm on my way"), k.actions.map { it.title.toString() })
        assertNotNull("another look before the train leaves", Planner.planned); assertTrue(Planner.planned!!.isBefore(Made.ist(1300))); k.actions[1].actionIntent.send(); until("the answer") { Planner.isLeft(outing) && notes().isEmpty() }; look(); Thread.sleep(800); assertEquals("left in peace", 0, notes().size)
    }
    @Test fun aTicketForSomebodyElse() {
        stand(guindy); ready(night.copy(date = "2027-01-06")); clock(17, 30); look(); said("In 2 days: Pandian Express"); val n = notes().single().notification; assertEquals("I'm not travelling", n.actions.single().title.toString()); n.actions[0].actionIntent.send(); until("silence") { notes().isEmpty() && Repo.tickets.value.single().hush && Planner.planned == null }
        clock(20, 12, "2027-01-06"); look(); Thread.sleep(500); assertEquals(0, notes().size); open(); go(P.HOME); not("Time to leave"); go(P.PLAN, "n1"); see("Be there by", "for somebody else"); not("Getting there"); find("Reminders for this journey"); tap("Reminders for this journey"); find("Remind me about this journey"); shot("plan-other"); fine("somebody else's"); tap("Remind me about this journey"); until("on again") { !Repo.tickets.value.single().hush }; until("the reminder") { notes().any { title(it.id)?.contains("Time to leave") == true } }
    }
    @Test fun aDeletedTicketTakesItsRemindersWithIt() { stand(guindy); ready(); clock(20, 12); look(); said("Time to leave for Chennai Egmore"); wait { Repo.drop("ticket", "n1") }; until("silence") { notes().isEmpty() && Planner.planned == null }; open(); go(P.HOME); not("for Chennai Egmore") }
    @Test fun atTheWrongStationAndThenAtTheRightOne() {
        stand(central); ready(); clock(20, 40); look(); val n = said("This is MGR Chennai Central. Your train leaves from Chennai Egmore"); assertTrue(big(n), "21:40" in big(n)!!); open(); go(P.PLAN, "n1"); see("You are at MGR Chennai Central", "to go to Chennai Egmore"); shot("plan-wrong"); fine("wrong station")
        Fake.boards = mapOf("MS" to Board("MS", listOf(BoardRow("12637", "Pandian Express", "MS", "MDU", schDep = Made.ist(1300).toString(), platform = "7", platformConfirmed = true)))); wait { Repo.board("MS") }; clock(21, 5); stand(egmore); look(); val b = said("You are at Chennai Egmore"); assertEquals("one reminder about leaving, never two", n, b); assertTrue(big(b), "Platform 7 announced" in big(b)!!)
        main { ui.now = Repo.now() }; see("You are here", "Where my coach stops"); calm(); shot("plan-there"); fine("right station"); tap("Where my coach stops"); until("the platform") { Nav.page.p == P.PLATFORM && Nav.page.a == "MS" }
    }
    /** Tambaram or Egmore can be on the way home. Whoever only passed by still has to hear when to leave. */
    @Test fun passingTheStationOnTheWayHome() {
        stand(egmore); ready(); clock(19, 0); look(); val n = said("You are at Chennai Egmore"); stand(guindy); clock(20, 12); look(); assertEquals(n, said("Time to leave for Chennai Egmore")); open(); go(P.PLAN, "n1"); see("Leave now"); not("You are here")
    }
    /** While notifications are off nothing counts as said, and it is heard once they are on. */
    @Test fun notificationsSwitchedOnInTime() {
        val was = Notify.may; try { Notify.may = { false }; stand(guindy); ready(); clock(20, 12); look(); assertEquals(0, notes().size); assertTrue(Planner.unsaid); assertTrue(Repo.memory.value.told.keys.none { it.endsWith("GO") }); Notify.may = was; look(); said("Time to leave for Chennai Egmore"); assertFalse(Planner.unsaid) } finally { Notify.may = was }
    }
    /** What others report about a late train is told beside the timetable, never in place of it. */
    @Test fun aReportedDelay() {
        stand(guindy); ready(); clock(20, 57); Fake.lives = mapOf("12637" to Made.live("12637", 60, null, null, -Fake.skew, "not_started")); wait { Repo.live("12637", LocalDate.parse(Made.DAY)) }; until("the report") { Planner.journeys().single { it.train.no == "12637" }.late == 60 }; look(); val n = said("Time to leave for Chennai Egmore"); assertTrue(big(n), "leaves at 21:40. It is reported 1 h late, so perhaps around 22:40." in big(n)!!); open(); go(P.PLAN, "n1"); find("reported 1 h late"); shot("plan-late"); fine("a late train")
    }
    @Test fun aCancelledTrainCallsNobodyToTheStation() {
        stand(guindy); ready(); clock(20, 12); look(); val n = said("Time to leave"); Fake.events = listOf(Made.event(Kind.CANCELLED, "12637")); wait { Repo.sync() }; until("the reminder to go away") { notes().none { it.id == n } }; until("the notice itself") { notes().any { title(it.id)?.contains("cancelled") == true } }
        open(); main { ui.card = null }; go(P.PLAN, outing); see("Do not go", "What happened", "Find another train"); shot("plan-off"); fine("cancelled")
    }
    @Test fun aNewTimeMovesEverything() {
        stand(guindy); ready(); clock(18, 0); Fake.events = listOf(Made.event(Kind.RESCHEDULED, "12637", time = "23:40")); wait { Repo.sync() }; until("the notice") { Repo.alerts.value.isNotEmpty() }; val o = Planner.journeys().single { it.train.no == "12637" }; assertEquals(Made.ist(1420), o.leaves); clock(20, 12); look(); Thread.sleep(500); assertTrue("two hours too early now", notes().none { title(it.id)?.contains("Time to leave") == true }); clock(22, 20); look(); said("Time to leave")
    }
    @Test fun theChartIsLookedUpOnlyWithAYes() {
        val k = night.copy(riders = listOf(Rider("A KUMAR", "41", "GNWL/12", "GNWL/12")), cls = "SL"); stand(guindy); Fake.pnr = Pnr("12637", "Pandian Express", Made.DAY, "MS", "MDU", "SL", true, listOf(PnrRider("GNWL/12", "CNF", "S5", "42"))); ready(k); clock(17, 40); look(); said("The chart for Pandian Express should be ready"); assertTrue("not without its owner's word", Fake.asked.none { it.startsWith("/v1/pnr") })
        wait { Repo.set { it.copy(chart = true, quiet = Quiet(true, 17 * 60, 19 * 60)) }; Repo.remember { it.copy(told = emptyMap()) } }; look(); val n = said("The chart for Pandian Express is ready"); assertEquals("it wakes nobody", Notify.HUSH, notes().first { it.id == n }.notification.channelId); assertEquals("Your coach is S5. Tap to see your berth on the ticket.", big(n)); look(); assertEquals("asked once", 1, Fake.asked.count { it.startsWith("/v1/pnr") }); assertEquals("42", Repo.tickets.value.single().riders[0].berth)
    }

    // ---- The page
    @Test fun theWayToTheRightStation() {
        stand(guindy); Fake.sky = Sky(Made.ist(17 * 60).toString(), List(60) { if (it in 1..4) 80 else 5 }, List(60) { if (it in 1..4) 2.0 else 0.0 }, List(60) { 27.0 }); ready(); clock(18, 0); open(); see("for Chennai Egmore", "Not MGR Chennai Central"); shot("plan-home"); tap("for Chennai Egmore"); until("the page") { Nav.page.p == P.PLAN }; calm()
        see("Not MGR Chennai Central", "Leave in", "Directions"); shot("plan-way"); fine("the way"); tap("Directions"); until("the map") { sent.all.any { it.dataString?.startsWith("geo:13.07") == true } }; not("Use live traffic?"); find("Getting there"); find("by local train"); see("Guindy to"); find("Where you usually start"); shot("plan-ways"); tap("Where you usually start"); until("the place") { Repo.settings.value.home != null }
        find("Rain is likely"); find("Weather data by Open-Meteo.com"); tap("Weather data by Open-Meteo.com"); until("the source of the weather") { sent.all.any { it.dataString == "https://open-meteo.com/" } }; find("What to take"); tap("What to take"); find("Umbrella"); tap("Water"); until("the bottle") { Repo.memory.value.packed == setOf("$outing|water") }; shot("plan-pack"); find("Reminders for this journey"); tap("Reminders for this journey"); find("When it is time to leave"); find("Tell the family"); shot("plan-end"); fine("the end of the way"); tap("Tell the family")
        until("the message") { sent.all.any { i -> (i.getParcelableExtra(android.content.Intent.EXTRA_INTENT, android.content.Intent::class.java)?.getStringExtra(android.content.Intent.EXTRA_TEXT) ?: "").let { "Pandian Express (12637)" in it && "S5 42" !in it && "4512345688" !in it } } }; up(); find("15 min"); tap("15 min"); until("the choice") { Repo.settings.value.early == 15 }
    }
    @Test fun liveTrafficOnlyAfterAYes() {
        stand(guindy); Fake.road = Drive(4500, 2700, 11200); ready(); clock(18, 0); Fake.health = Healths(Fake.health.sources + Health("tomtom", "TomTom", state = "ok")); wait { Repo.checkHealth() }; look(); open(); go(P.PLAN, "n1"); find("Use live traffic?"); assertTrue("no place leaves before the yes", Fake.ways.isEmpty()); shot("plan-ask"); fine("the question"); find("Use it"); tap("Use it"); until("the road") { Fake.ways.isNotEmpty() }
        val w = Fake.ways[0]; assertTrue(w, Regex("\"from\":\\[13\\.\\d{1,3},80\\.\\d{1,3}\\]").containsMatchIn(w)); assertFalse("no name and no ticket", "KUMAR" in w || "4512" in w || "12637" in w); up(); see("1 h 15 min"); find("30 min more than usual"); find("TomTom"); shot("plan-traffic"); fine("the traffic"); wait { repeat(4) { Planner.look(ctx) } }; assertTrue("measured again only after some minutes: ${Fake.ways.size}", Fake.ways.size <= 3)
        wait { Repo.set { it.copy(traffic = false) }; Planner.forget() }; val n = Fake.ways.size; look(); assertEquals("a no is a no", n, Fake.ways.size)
    }
    @Test fun aServerWithoutTheKeyIsNotAskedAgainAndAgain() { stand(guindy); ready { it.copy(traffic = true) }; clock(19, 30); repeat(4) { look() }; assertEquals(1, Fake.ways.size); val o = Planner.journeys(); val v = wait { Planner.outlook(o.first { it.train.no == "12637" }, o) }; assertFalse(v.f.way!!.live); assertTrue(v.f.way!!.min in 30..90) }
    @Test fun aTicketWithoutASeatAndAJourneyThatIsOver() {
        stand(guindy); ready(night.copy(chart = true, riders = listOf(Rider("A KUMAR", "41", "GNWL/12", "GNWL/4")))); clock(20, 12); look(); Thread.sleep(500); assertTrue("nobody without a seat is sent off", notes().none { title(it.id)?.contains("Time to leave") == true }); open(); go(P.PLAN, "n1"); see("No seat", "You have no seat"); shot("plan-stuck"); fine("no seat")
        clock(22, 30); see("Your train has left", "See where the train is"); fine("gone"); go(P.PLAN, "nothing"); see("This journey is over")
    }
    @Test fun twoTrainsInARow() {
        val a = Made.TICKET.copy(id = "a1", pnr = "4512345689", train = "12636", trainName = "Vaigai Express", from = "MDU", to = "MS"); stand(9.9194 to 78.1111); wait { Repo.saveTicket(a) }; ready(night.copy(from = "TBM")); clock(13, 0); look(); assertTrue(notes().none { title(it.id)?.contains("Time to leave") == true }); open(); go(P.PLAN, "n1"); see("First you arrive at Chennai Egmore", "14:10"); shot("plan-change"); fine("two trains")
    }
    @Test fun anEarlyTrain() {
        val k = Made.TICKET.copy(id = "e1", pnr = "4512345690", train = "22671", trainName = "Madurai Tejas Express", date = "2027-01-06"); stand(guindy); clock(19, 1, "2027-01-05"); wait { Planner.locate(ctx) }; until("the place") { Planner.spot.value?.let { Repo.now().epochSecond - it.time.epochSecond < 600 } == true }; /* The app looks by itself as soon as a ticket is there. It must know the place by then, or it reckons with an hour. */ ready(k); look(); val n = said("Tomorrow: Madurai Tejas Express, 06:00"); val at = Regex("Set an alarm for (0\\d:\\d\\d)").find(big(n)!!)!!.groupValues[1]; open(); go(P.PLAN, "e1"); see("Leave tomorrow by", "Set an alarm for $at"); shot("plan-early"); fine("an early train"); tap("Set an alarm for $at")
        until("the clock app") { sent.all.any { it.action == android.provider.AlarmClock.ACTION_SET_ALARM && "%02d:%02d".format(it.getIntExtra(android.provider.AlarmClock.EXTRA_HOUR, -1), it.getIntExtra(android.provider.AlarmClock.EXTRA_MINUTES, -1)) == at } }; find("Add to calendar"); tap("Add to calendar"); until("the calendar") { sent.all.any { it.action == android.content.Intent.ACTION_INSERT && it.getLongExtra("beginTime", 0) == Made.ist(360, "2027-01-06").toEpochMilli() && it.getStringExtra("eventLocation") == "Chennai Egmore" } }
    }
    @Test fun inTamilWithLargeLettersAndAtNight() {
        sh("settings put system font_scale 1.5"); Lang.tamil = true; stand(guindy); ready { it.copy(tamil = true, theme = "night") }; clock(18, 0); open(); shot("plan-tamil-home"); go(P.PLAN, "n1"); shot("plan-tamil"); fine("Tamil"); repeat(3) { dev.swipe(dev.displayWidth / 2, (dev.displayHeight * .8).toInt(), dev.displayWidth / 2, (dev.displayHeight * .35).toInt(), 20); calm(); shot("plan-tamil-$it"); fine("Tamil $it") }
    }
    @Test fun withTheLargestLetters() {
        sh("settings put system font_scale 2.0"); stand(guindy); ready(); clock(18, 0); open(); shot("plan-large-home"); go(P.PLAN, "n1"); shot("plan-large"); fine("large"); repeat(3) { dev.swipe(dev.displayWidth / 2, (dev.displayHeight * .8).toInt(), dev.displayWidth / 2, (dev.displayHeight * .35).toInt(), 20); calm(); shot("plan-large-$it"); fine("large $it") }
    }
    /** The flight from the phone's place to the station, caught on its way. */
    @Test fun theCameraFliesAlongTheWay() { Ui.quietForTests = false; stand(guindy); ready(); clock(18, 0); open(); Thread.sleep(2500); main { Nav.go(Page(P.PLAN, "n1")) }; repeat(9) { Thread.sleep(420); shot("fly-plan-$it") } }
    @Test fun farFromEveryStation() { stand(37.4220 to -122.0841); open(); go(P.NEARBY); see("You're far from the stations this app knows", "The nearest is"); not(" m away"); shot("plan-far"); wait { Repo.saveTicket(night.copy(date = "2027-01-09")) }; ready(night.copy(date = "2027-01-09")); go(P.PLAN, "n1"); see("Be there by", "away from it now"); shot("plan-abroad"); fine("abroad") }
}
