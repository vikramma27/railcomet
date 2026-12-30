package io.github.vikramma27.railcomet

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.SystemClock
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import io.github.vikramma27.railcomet.data.*
import io.github.vikramma27.railcomet.trip.Importer
import io.github.vikramma27.railcomet.ui.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import railcomet.core.*
import java.io.File
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArrayList

/** Every feature, used the way its owner uses it: typed, tapped, read and changed. */
class UseTest : Phone() {
    private lateinit var sent: Sent
    @Before fun listen() { sent = Sent(ctx.packageName); ins.addMonitor(sent) }
    @After fun deaf() { ins.removeMonitor(sent) }
    private fun hands(what: String, f: (Intent) -> Boolean) { until(what, 10) { sent.all.any { runCatching { f(it) }.getOrDefault(false) } }; sent.all.clear(); calm() }
    private fun keep(vararg x: Train) = wait { (Made.ALL + x).forEach { Repo.keepTrain(it) } }
    private fun hide() { if (keysUp()) { main { act.window.insetsController?.hide(android.view.WindowInsets.Type.ime()) }; gone(6) { keysUp() } } }
    /** Types into the search box and waits until the answer belongs to what was typed. */
    private fun ask(q: String) {
        if (Nav.page.p != P.SEARCH) go(P.SEARCH); val box = dev.wait(Until.findObject(By.clazz("android.widget.EditText")), 8000) ?: throw AssertionError("no search box: ${words()}")
        box.text = q; until("the words in the box") { Find.q == q }; hide(); Thread.sleep(600); calm()
    }
    private fun opened(p: P, a: String?) { until("$p $a, not ${Nav.page}") { Nav.page.p == p && Nav.page.a == a }; calm() }
    private val night = Made.TICKET.copy(id = "n1", pnr = "4512345688", train = "12637", trainName = "Pandian Express", cls = "SL", riders = listOf(Rider("A KUMAR", "41", "CNF", "CNF", "S5", "42")))

    // ---- Search
    @Test fun aTrainIsFoundByItsNumberAndItsName() {
        open(); for (q in listOf("12635", "126-35", "Train No. 12635", "VAIGAI EXP (12635)", "vaigi")) { main { Find.q = "" }; until("an empty list") { act.dir?.foundTrain == null }; ask(q); until("the train for \"$q\"") { act.dir?.foundTrain == "12635" }; see("Vaigai Express") }
        shot("use-search-train"); tap("Vaigai Express"); opened(P.TRAIN, "12635"); see("Vaigai Express", "12635"); find("Dindigul"); find("Madurai"); go(P.SEARCH); main { Find.q = "" }; calm(); hide(); see("Recent", "Vaigai Express")
    }
    @Test fun aTrainThisPhoneDoesNotKnowIsAskedFor() {
        Fake.trains = Made.ALL + Train("16999", "Valley Test Express", "EXP", "1111111", listOf("SL"), stops = listOf(Stop("CBE", null, 1100, 0.0), Stop("ED", 1190, 1195, 100.0), Stop("SA", 1260, null, 162.0))); open()
        ask("16999"); see("Look up train 16999"); shot("use-search-lookup"); tap("Look up train 16999"); opened(P.TRAIN, "16999"); see("Valley Test Express"); find("Erode"); ask("16998"); tap("Look up train 16998"); see("No service knows train 16998"); shot("use-search-unknown")
        ask("1263512"); see("Nothing matches", "You typed 7 digits"); ask("qqqqqq"); see("Nothing matches", "Check the spelling")
    }
    @Test fun aPnrIsFoundHoweverItIsTyped() {
        Fake.pnr = Pnr("12635", "Vaigai Express", Made.DAY, "MS", "MDU", "2S", true, listOf(PnrRider("CNF", "CNF", "D4", "42"), PnrRider("RAC 12", "CNF", "D7", "18"))); open()
        for (q in listOf("4512345678", "PNR: 451 234 5678", "451-2345678")) { ask(q); see("PNR ending 5678", "The number goes to Loko, a third party") }; assertTrue("nothing leaves before the button is pressed", Fake.asked.none { "pnr" in it })
        tap("Check this PNR"); see("Vaigai Express", "D4"); find("Chart prepared"); shot("use-pnr"); assertTrue("the number is never part of an address", Fake.asked.none { "4512345678" in it }); find("Save as a ticket"); tap("Save as a ticket"); until("the ticket") { Repo.tickets.value.any { it.pnr == "4512345678" && it.train == "12635" && it.riders.size == 2 } }
        Fake.pnr = null; ask("0000000000"); tap("Check this PNR"); see("Not accepted", "Check the ten digits"); find("Open the official PNR page"); shot("use-pnr-unknown"); tap("Open the official PNR page"); hands("the official page") { it.dataString!!.startsWith("https://www.indianrail.gov.in/") }
    }
    @Test fun lokoIsAskedFirstAndNamed() {
        fun says(no: String, now: String, coach: String, berth: String) = """{"pnr":"$no","train_number":"12635","train_name":"VAIGAI EXP","doj":"04-01-2027","class":"2S","chart_prepared":true,"boarding_station":{"code":"MS"},"destination_station":{"code":"MDU"},"passenger_count":1,"passengers":[{"number":1,"booking_status":"GNWL 12","current_status":"$now","coach":"$coach","berth":"$berth","berth_type":"Window"}]}"""
        Fake.loko = says("4512345678", "CNF", "D4", "42"); open(); ask("4512345678"); tap("Check this PNR"); see("D4", "Train data by Loko"); shot("use-pnr-loko"); assertEquals("its credits are not touched", 0, Fake.asked.count { it.startsWith("/v1/pnr") }); assertEquals(listOf("https://io.github.vikramma27.railcomet"), Fake.origins.toList()); assertTrue("the number is never part of an address", Fake.asked.none { "4512345678" in it })
        tap("Train data by Loko"); hands("its website") { it.dataString == "https://loko.devh.in" }; find("Save as a ticket"); tap("Save as a ticket"); until("the ticket") { Repo.tickets.value.any { it.checkedBy == "Loko" && it.seat?.coach == "D4" } }; val id = Repo.tickets.value.single().id; main { ui.open = true }
        for ((p, a, b, c) in listOf(listOf(P.TICKETS, null, null, null), listOf(P.TICKET, id, null, null), listOf(P.HOME, null, null, null), listOf(P.TRAIN, "12635", Made.DAY, null), listOf(P.PLATFORM, "MS", "12635", Made.DAY), listOf(P.PLAN, id, null, null))) { go(p as P, a as String?, b as String?, c as String?); see("Train data by Loko"); shot("use-loko-${p.name.lowercase()}") }
        // It turns the phone away, or its answer is about another ticket: irctc.dev is asked, and gets the credit for its own answer.
        Fake.pnr = Pnr("12635", "Vaigai Express", Made.DAY, "MS", "MDU", "2S", true, listOf(PnrRider("CNF", "CNF", "D7", "18"))); for (odd in listOf(null, says("4512345679", "CNF", "D1", "1"), "{}")) { Fake.loko = odd; val r = wait { Repo.pnr("4512345678") } as Ok; assertEquals("D7", r.kept.data.passengers.single().coach) }
        val k = Repo.tickets.value.single(); wait { Repo.checkTicket(k) }; until("the other source") { Repo.tickets.value.single().checkedBy != "Loko" }; go(P.TICKETS); not("Train data by Loko")
        // Nobody waits for the check after the chart, so Loko is left alone.
        Fake.loko = says("4512345678", "CNF", "D4", "42"); val n = Fake.asked.count { it.startsWith("/loko/") }; wait { Repo.checkTicket(k, waiting = false) }; assertEquals(n, Fake.asked.count { it.startsWith("/loko/") })
    }
    @Test fun stationsAndPairsAreFound() {
        Fake.boards = mapOf("TPJ" to Board("TPJ", listOf(BoardRow("12635", "Vaigai Express", "MS", "MDU", schDep = Made.ist(1105).toString(), delayMin = 18, platform = "4", platformConfirmed = true), BoardRow("12638", "Pandian Express", "MDU", "MS", schDep = Made.ist(1435).toString(), platform = "0"), BoardRow("16105", "Coast Express", "MS", "TCN", schDep = Made.ist(1300).toString(), platform = "2", state = "cancelled")))); open()
        ask("trichi"); see("Tiruchchirappalli Junction"); tap("Tiruchchirappalli Junction"); opened(P.PLATFORM, "TPJ"); find("Vaigai Express"); see("platform 4 announced"); find("Coast Express"); see("Cancelled"); not("platform 2"); not("platform 0"); find("Directions to Tiruchchirappalli Junction"); tap("Directions to Tiruchchirappalli Junction"); hands("the map") { it.dataString!!.startsWith("geo:10.7") }
        ask("Chennai to Madurai"); see("Trains between", "Chennai Egmore (MS)", "(MAS)"); shot("use-search-pair"); tap("Chennai Egmore (MS)"); opened(P.ROUTE, "MS"); assertEquals("MS" to "MDU", Nav.route); see("Vaigai Express"); ask("Chennai"); see("Chennai Egmore", "MGR Chennai Central"); assertEquals("MS", act.dir?.found?.first())
    }
    @Test fun trainsAreFilteredByTimeAndClass() {
        open(); go(P.ROUTE, "MS", "MDU", "2027-01-05"); see("Madurai Tejas Express"); find("Pandian Express"); up(); tap("Filter"); tap("12-18"); find("Vaigai Express"); not("Pandian Express"); up(); tap("Any time"); tap("AC chair"); find("Vaigai Express"); not("Pandian Express"); shot("use-filter"); up(); tap("06-12"); see("Filter, 2 set"); find("Madurai Tejas Express"); not("Vaigai Express")
        up(); tap("00-06"); see("No trains match", "Clear the time or class filter"); up(); tap("Swap direction"); opened(P.ROUTE, "MDU")
    }

    // ---- Platforms and coaches
    private fun board(p: String?, said: Boolean = false, usual: Boolean = false, no: String = "12637", at: Int = 1300) { Fake.boards = mapOf("MS" to Board("MS", listOf(BoardRow(no, "Pandian Express", "MS", "MDU", schDep = Made.ist(at).toString(), platform = p, platformConfirmed = said, platformUsual = usual)))); wait { Repo.forget(); Repo.board("MS") } }
    @Test fun thePlatformSaysHowSureItIs() {
        Fake.lives = mapOf("12637" to Made.live("12637", null, null, null, state = "not_started").copy(stops = listOf(LiveStop("MS", platform = "5")))); keep(); wait { Repo.live("12637", LocalDate.parse(Made.DAY)) }; board("0"); open(); go(P.PLATFORM, "MS", "12637", Made.DAY); see("Platform 5 expected", "RailRadar"); shot("use-platform-expected")
        board("4", said = true); main { ui.now = Repo.now() }; see("Platform 4 announced", "Another report says platform 5"); shot("use-platform-announced"); go(P.TRAIN, "12637", Made.DAY); find("Platform 4 announced"); go(P.PLATFORM, "TBM", "12637", Made.DAY); see("Platform not known yet", "Nobody has named the platform yet"); shot("use-platform-unknown")
        Fake.lives = emptyMap(); wait { Repo.db.items().clear("live") }; Repo.lives.value = emptyMap(); board("5", usual = true); go(P.PLATFORM, "MS", "12637", Made.DAY); see("Platform 5 usual, not announced", "Today it can be another")
        board("5", said = true); Fake.events = listOf(Made.event(Kind.CANCELLED, "12637")); wait { Repo.sync() }; main { ui.now = Repo.now(); ui.card = null }; until("no platform for a train that does not run") { words().none { "platform 5" in it.lowercase() } }; see("Cancelled")
    }
    /** Whoever knows only one of the two stands in the wrong place, so both are said together wherever the journey is shown. */
    @Test fun thePlatformStandsBesideTheCoach() {
        keep(); wait { Repo.saveTicket(night) }; until("the ticket") { Repo.tickets.value.size == 1 }; open(); rakes("12637", Rake("12637", rake)); board("5"); wait { Repo.board("MS"); Seen.coach("12637") }; main { ui.open = true; ui.now = Repo.now() }; see("Platform 5 expected. Your coach S5"); shot("use-pair-home")
        go(P.TICKET, "n1"); find("Where to stand at Chennai Egmore"); see("Platform 5 expected. Your coach S5"); shot("use-pair-ticket"); go(P.TICKETS); see("Platform 5?, Coach S5, Berth 42"); shot("use-pair-tickets")
        board("5", said = true); main { ui.now = Repo.now() }; go(P.PLATFORM, "MS", "12637", Made.DAY); see("Platform 5 announced. Your coach S5, 7 of 11"); shot("use-pair-platform"); go(P.HOME); see("Platform 5 announced. Your coach S5"); tap("Platform 5 announced. Your coach S5"); opened(P.PLATFORM, "MS")
        // Two days ahead nobody can name a platform, so nobody is made to look for one.
        wait { Repo.saveTicket(night.copy(date = "2027-01-07")) }; until("the later day") { Repo.tickets.value.single().date == "2027-01-07" }; go(P.TICKET, "n1"); not("Where to stand"); go(P.TICKETS); see("Coach S5, Berth 42")
    }
    @Test fun aLateChangeOfPlatformIsTold() {
        keep(); wait { Repo.saveTicket(night) }; until("the ticket") { Repo.tickets.value.size == 1 }; fun word() = notes().singleOrNull()?.let { title(it.id).orEmpty() + ". " + big(it.id).orEmpty() }.orEmpty()
        board("5"); board("0"); board(null); assertEquals("a guess is no news", 0, notes().size); board("4", said = true); until("the change") { "now platform 4" in word() }; assertTrue(word(), "At Chennai Egmore, not on platform 5 as before" in word()); assertTrue(word(), "RailRadar" in word())
        board("6"); assertEquals("the page keeps the announcement", "4", Repo.track(Repo.tt.train("12637")!!, LocalDate.parse(Made.DAY), "MS")?.no); board("4", said = true); Thread.sleep(800); assertTrue("a guess takes nothing back: ${word()}", "now platform 4" in word()); board("7/8", said = true); until("the second change") { "now platform 7 or 8" in word() }; assertEquals(1, notes().size)
        open(); go(P.PLATFORM, "MS", "12637", Made.DAY); see("Platform 7 or 8 announced"); shot("use-platform-changed"); go(P.ALERTS); see("now platform 7 or 8"); shot("use-platform-alert")
    }
    /** An answer that names only the number leaves the coach open. The coach in the middle of the train once looked like the owner's own. */
    @Test fun aCoachNobodyNamedIsNotMarked() {
        keep(); wait { Repo.saveTicket(night.copy(riders = listOf(Rider("A KUMAR", "41", "CNF", "CNF 42")))) }; until("the ticket") { Repo.tickets.value.size == 1 }; open(); rakes("12637", Rake("12637", rake)); board("5"); go(P.PLATFORM, "MS", "12637", Made.DAY); find("Your coach is not known here"); shot("use-coach-unknown"); not("Your coach S"); not("Inside S"); not("Stand under"); assertNull(coachAt(rake, "12637", Made.DAY))
        fun train(mark: Boolean) = io.github.vikramma27.railcomet.gl.Platform("Chennai Egmore", null, rake, 6, null, null, io.github.vikramma27.railcomet.gl.Platform.Mode.PLATFORM, true, false, mark = mark)
        assertEquals("the board above the platform names nobody's coach either", listOf("?", "S3"), listOf(train(false).over(6), train(false).over(5))); assertEquals("S4", train(true).over(6)); find("Add your coach"); tap("Add your coach"); opened(P.TICKET, "n1")
    }
    /** The app is closed and nobody looks. The phone wakes up by itself, asks once, and says it. */
    @Test fun theAnnouncedPlatformComesByItself() {
        val m = Repo.now().ist().let { it.hour * 60 + it.minute } + 50; keep(Train("16101", "Evening Test Express", "EXP", "1111111", listOf("SL"), stops = listOf(Stop("MS", null, m, 0.0), Stop("VM", m + 150, m + 155, 159.0), Stop("MDU", m + 470, null, 493.0))))
        fun names(p: String, said: Boolean) { Fake.boards = mapOf("MS" to Board("MS", listOf(BoardRow("16101", schDep = Made.ist(m).toString(), platform = p, platformConfirmed = said)))) }
        fun asked() = Fake.asked.count { it == "/v1/board/MS?track=1" }
        fun word() = notes().firstOrNull { "platform" in title(it.id).orEmpty() }?.let { title(it.id).orEmpty() + ". " + big(it.id).orEmpty() }.orEmpty()
        names("4", false); wait { Repo.set { it.copy(ahead = false) }; Repo.saveTicket(night.copy(train = "16101", trainName = "Evening Test Express")) }; until("the ticket") { Repo.tickets.value.size == 1 }; wait { io.github.vikramma27.railcomet.trip.Planner.look(ctx) }; until("the first question") { asked() == 1 }; assertEquals("only expected, so nothing is said", "", word()); assertEquals("the next question", Made.ist(m - 45), io.github.vikramma27.railcomet.trip.Planner.planned)
        names("6", true); Fake.skew += 330; wait { Repo.checkHealth(); Repo.forget(); io.github.vikramma27.railcomet.trip.Planner.look(ctx) }; until("the announcement") { "now platform 6" in word() }; assertEquals(2, asked()); wait { Repo.forget(); io.github.vikramma27.railcomet.trip.Planner.look(ctx) }; assertEquals("nothing is wasted", 2, asked()); assertEquals("once more for a late change", Made.ist(m - 30), io.github.vikramma27.railcomet.trip.Planner.planned)
    }
    /** In the last hour before boarding the app asks the station by itself, a few times only. */
    @Test fun beforeBoardingTheStationIsAskedByItself() {
        val m = Repo.now().ist().let { it.hour * 60 + it.minute } + 30; keep(Train("16101", "Evening Test Express", "EXP", "1111111", listOf("SL"), stops = listOf(Stop("MS", null, m, 0.0), Stop("VM", m + 150, m + 155, 159.0), Stop("MDU", m + 470, null, 493.0)))); wait { Repo.saveTicket(night.copy(train = "16101", trainName = "Evening Test Express")) }; until("the ticket") { Repo.tickets.value.size == 1 }
        Fake.boards = mapOf("MS" to Board("MS", listOf(BoardRow("16101", schDep = Made.ist(m).toString(), platform = "3", platformConfirmed = true))))
        fun asked() = Fake.asked.count { it.startsWith("/v1/board/MS") }
        wait { Repo.checkWatched() }; assertEquals(1, asked()); assertEquals("3", Repo.track(Repo.tt.train("16101")!!, LocalDate.parse(Made.DAY), "MS")?.no)
        wait { Repo.forget(); Repo.checkWatched() }; assertEquals("asked a moment ago", 1, asked()); wait { Repo.forget(); Repo.remember { it.copy(tracks = emptyMap()) }; Repo.boards.value = emptyMap(); val l = List(3) { Repo.scope.launch { Repo.checkWatched() } }; l.forEach { it.join() } }; assertEquals("three looks at the same moment are one question", 2, asked()); wait { Repo.saveTicket(night) }; until("the later train") { Repo.tickets.value.single().train == "12637" }; Repo.boards.value = emptyMap(); wait { Repo.checkWatched() }; assertEquals("it is hours until boarding", 2, asked())
    }
    /** Within three hours of the owner's own train, and on the way, a question says so. Any other question does not. */
    @Test fun aJourneyAboutToStartIsNotPaced() {
        keep(); Fake.lives = mapOf("12637" to Made.live(no = "12637"), "12635" to Made.live()); val x = Repo.tt.train("12637")!!; val leaves = LocalDate.parse(Made.DAY).atTime(21, 40).atZone(IST).toEpochSecond()
        fun clock(before: Long) { Fake.skew = leaves - before - Instant.now().epochSecond; wait { Repo.checkHealth(); Repo.forget() }; Fake.asked.clear() }
        fun said(p: String) = Fake.asked.filter { it.startsWith(p) }
        clock(5 * 3600L); wait { Repo.saveTicket(night) }; until("the ticket") { Repo.tickets.value.size == 1 }
        wait { Repo.live(x.no); Repo.board("MS"); Repo.coach(x.no) }; assertTrue("${Fake.asked}", Fake.asked.none { "near" in it })
        clock(2 * 3600L); wait { Repo.live(x.no); Repo.live("12635"); Repo.board("MS"); Repo.board("TBM"); Repo.coach(x.no) }
        assertEquals("${Fake.asked}", listOf(true, false, true, false, true), listOf("/v1/live/12637", "/v1/live/12635", "/v1/board/MS", "/v1/board/TBM", "/v1/coach/12637").map { p -> val l = said(p).filter { "track=1" !in it }; assertTrue("$p was not asked", l.isNotEmpty()); assertEquals("$p, always the same", 1, l.map { "near=1" in it }.distinct().size); "near=1" in l[0] }); assertTrue(Fake.asked.none { "4512345691" in it })
    }
    private val rake = listOf("ENG", "SLRD", "GEN", "S1", "S2", "S3", "S4", "S5", "S6", "B1", "GEN", "LPR")
    private fun rakes(no: String, r: Rake) { Fake.rakes = mapOf(no to r); wait { Repo.forget() }; main { Seen.clear(); Nav.go(Page(P.HOME)) }; calm() }
    @Test fun theCoachOrderSaysHowSureItIs() {
        keep(); wait { Repo.saveTicket(night) }; until("the ticket") { Repo.tickets.value.size == 1 }; open(); main { ui.open = true }; fun page() { go(P.PLATFORM, "MS", "12637", Made.DAY); see("Your coach") }
        rakes("12637", Rake("12637", rake, second = Second("RailCore", rake, "same"))); page(); find("Coach 7 of 11 behind the engine"); see("Two services give this order", "not confirmed"); not("other way round"); shot("use-coach-same")
        rakes("12637", Rake("12637", rake, second = Second("RailCore", Rakes.turned(rake), "reversed"))); page(); find("Another service shows this train the other way round"); shot("use-coach-reversed")
        rakes("12637", Rake("12637", rake - "S5", second = Second("RailCore", rake, "different"))); page(); find("This order is from RailCore"); see("Another service gives a different order"); shot("use-coach-second")
        rakes("12637", Rake("12637", rake - "S5")); go(P.PLATFORM, "MS", "12637", Made.DAY); find("Your coach S5 is not in this list"); shot("use-coach-missing"); rakes("12637", Rake("12637")); go(P.PLATFORM, "MS", "12637", Made.DAY); find("The coach order is not known")
        rakes("22671", Rake("22671", listOf("C1", "C2", "C3", "E1"))); go(P.PLATFORM, "MS", "22671", Made.DAY); find("Order of the coaches"); not("of 4 from"); find("C2"); tap("C2"); find("Coach 2 of 4 from the front"); shot("use-coach-no-engine")
    }
    /** On the real map: trains go back the way they came at Kollam, and run straight through Dindigul, whatever a service says. */
    @Test fun theOrderTurnsWhereTheTrainTurns() {
        val x = Train("16791", "Palaruvi Express", "EXP", "1111111", listOf("SL"), stops = listOf(Stop("TEN", null, 1400, 0.0), Stop("SCT", 1500, 1505, 72.0), Stop("QLN", 1690, 1700, 168.0), Stop("KYJ", 1740, 1742, 209.0), Stop("ERS", 1880, null, 310.0))); keep(x); val r = Rake("16791", rake, turns = listOf("QLN"))
        val way = Repo.route(x)!!; assertTrue("Kollam ${way.bend("QLN")}", way.bend("QLN")!! > 120); assertEquals(rake, Repo.standing(r, x, "TEN", null).coaches); assertEquals(Rakes.turned(rake), Repo.standing(r, x, "ERS", null).coaches); assertTrue(Repo.standing(r, x, "QLN", null).here)
        val dg = Repo.route(Made.VAIGAI)!!.bend("DG"); assertTrue("Dindigul $dg", dg == null || dg < 60); if (dg != null) assertEquals(rake, Repo.standing(Rake("12635", rake, turns = listOf("DG")), Made.VAIGAI, "MDU", null).coaches)
        open(); rakes("16791", r); go(P.PLATFORM, "ERS", "16791", Made.DAY); find("The train turns round at Kollam"); shot("use-coach-turned"); go(P.PLATFORM, "TEN", "16791", Made.DAY); find("Tap a coach to walk there"); not("behind the engine"); not("turns round"); find("Coach S1"); tap("Coach S1"); find("Coach 3 of 11 behind the engine")
    }

    // ---- Around the train
    @Test fun seatsFaresAndSharing() {
        Fake.lives = mapOf("12635" to Made.live()); keep(); wait { Repo.live("12635", LocalDate.parse(Made.DAY)) }; open(); go(P.SEATS, "12635", "MS", "MDU"); tap("Check seats and fare"); find("126"); find("RAC"); find("215"); find("Railcomet does not book tickets"); shot("use-seats"); find("Open my browser"); tap("Open my browser"); hands("the owner's own browser, on no page of IRCTC") { it.dataString == null && it.selector?.categories?.contains(Intent.CATEGORY_APP_BROWSER) == true }
        go(P.TRAIN, "12635", Made.DAY); tap("Share"); hands("the words to share") { i -> (i.extras?.get(Intent.EXTRA_INTENT) as? Intent)?.getStringExtra(Intent.EXTRA_TEXT)!!.let { "Vaigai Express (12635)" in it && "18 min late" in it && "Expected at Madurai" in it } }
    }
    @Test fun localTrainsAndTheMetro() {
        val m = Repo.now().ist().let { it.hour * 60 + it.minute }; Fake.legs = mapOf("MSB|TBM" to Legs(listOf(Leg("40101", "Chennai Beach - Tambaram Local", "SUB", "MSB", "TBM", m + 12, m + 66), Leg("40099", "Chennai Beach - Tambaram Local", "SUB", "MSB", "TBM", m - 40, m + 14))), "TBM|MSB" to Legs(listOf(Leg("40102", "Tambaram - Chennai Beach Local", "SUB", "TBM", "MSB", m + 20, m + 75))))
        open(); go(P.LOCAL); see("South line", "West line", "North line"); find("MRTS"); up(); tap("South line"); find(hm(m + 12)); see("Towards Tambaram", "40101"); not("40099"); shot("use-local"); up(); tap("Choose other stations"); see("From", "To"); tap("Done"); tap("Swap"); find("40102"); up(); tap("See tomorrow"); find("40102"); up()
        // Local trains from Chennai Central have a station code of their own. Whoever types "Chennai Central" gets both.
        Fake.legs = mapOf("MASS|AVD" to Legs(listOf(Leg("43001", "Chennai Central Suburban - Avadi EMU", "SUB", "MASS", "AVD", m + 9, m + 59))), "MAS|AVD" to Legs(listOf(Leg("12685", "Mangaluru Central Express", "SF", "MAS", "AVD", m + 30, m + 56))))
        ask("Chennai Central to Avadi"); see("(MAS)", "(MASS)"); tap("(MAS)"); opened(P.ROUTE, "MAS"); find("Mangaluru Central Express"); find("Local trains"); shot("use-central"); tap("Local trains"); opened(P.ROUTE, "MASS"); find("Chennai Central Suburban - Avadi EMU")
        go(P.LOCAL, "metro"); find("The metro publishes no open timetable"); find("Open the metro's site"); tap("Open the metro's site"); hands("the metro's site") { "chennaimetrorail.org" in it.dataString!! }; go(P.LOCAL, "metro", "blue"); find("Airport")
    }
    /** A page can change while a finger still pulls the old one. The panel must not wait for that finger, or the keyboard covers what was found. */
    @Test fun aPageThatChangesUnderTheFinger() {
        open(); go(P.TRAIN, "12635", Made.DAY); val t = android.os.SystemClock.uptimeMillis(); val x = dev.displayWidth * .5f; val h = dev.displayHeight
        fun touch(a: Int, y: Float) { val e = android.view.MotionEvent.obtain(t, android.os.SystemClock.uptimeMillis(), a, x, y, 0); e.source = android.view.InputDevice.SOURCE_TOUCHSCREEN; ins.uiAutomation.injectInputEvent(e, true); e.recycle() }
        for (still in listOf(false, true)) { Ui.quietForTests = still; go(P.TRAIN, "12635", Made.DAY); touch(android.view.MotionEvent.ACTION_DOWN, h * .84f); for (i in 1..8) { touch(android.view.MotionEvent.ACTION_MOVE, h * (.84f - i * .02f)); Thread.sleep(16) }
            main { Nav.go(Page(P.SEARCH)) }; Thread.sleep(900); touch(android.view.MotionEvent.ACTION_UP, h * .68f); ask("Chennai Central to Avadi"); see("(MAS)", "(MASS)"); up() }
    }
    @Test fun stationsNearby() {
        val lm = ctx.getSystemService(LocationManager::class.java); sh("appops set ${ctx.packageName} android:mock_location allow"); runCatching { lm.removeTestProvider("gps") }; lm.addTestProvider("gps", false, false, false, false, true, true, true, 1, 1); lm.setTestProviderEnabled("gps", true)
        try { open(); go(P.NEARBY); val s = Repo.stations["TPJ"]!!; until("where the phone is", 30) { lm.setTestProviderLocation("gps", Location("gps").apply { latitude = s.lat + .004; longitude = s.lon; accuracy = 8f; time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos() }); Thread.sleep(700); act.dir?.found?.firstOrNull() == "TPJ" }; see("Tiruchchirappalli Junction", "m away"); shot("use-nearby"); tap("Directions to Tiruchchirappalli Junction"); hands("the map") { it.dataString!!.startsWith("geo:") } } finally { runCatching { lm.removeTestProvider("gps") } }
    }
    @Test fun helpIsOneTapAway() {
        wait { Repo.saveTicket(Made.TICKET) }; open(); main { ui.open = true }; go(P.HELP); tap("139, Railway help, all matters"); hands("139") { it.action == Intent.ACTION_DIAL && it.dataString == "tel:139" }; tap("112, Any emergency"); hands("112") { it.dataString == "tel:112" }; find("Open Rail Madad"); tap("Open Rail Madad"); hands("Rail Madad") { "railmadad.indianrailways.gov.in" in it.dataString!! }
        find("Copy my journey details"); tap("Copy my journey details"); var c = ""; until("the details") { main { c = ctx.getSystemService(android.content.ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString().orEmpty() }; c.isNotEmpty() }; assertTrue(c, "Train 12635" in c && "D4" in c && "4512345678" in c)
    }

    // ---- What the owner keeps and chooses
    @Test fun documentsAreKeptAndLocked() {
        val f = File(ctx.cacheDir, "id-card.png"); f.outputStream().use { Bitmap.createBitmap(320, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(0xff2a6fdb.toInt()) }.compress(Bitmap.CompressFormat.PNG, 100, it) }; open(); go(P.PAPERS); see("Nothing kept yet"); assertNull(wait { Importer.paper(ctx, Uri.fromFile(f)) }); until("the document") { Repo.papers.value.size == 1 }
        main { ui.open = false }; go(P.HOME); go(P.PAPERS); see("Your documents are locked"); not(" KB"); main { ui.open = true }; go(P.HOME); go(P.PAPERS); see(" KB"); shot("use-papers"); val id = Repo.papers.value.single().id; val head = f.readBytes().copyOf(8); assertTrue("encrypted on the disk", ctx.filesDir.walk().filter { id in it.name }.toList().let { l -> l.isNotEmpty() && l.none { it.readBytes().copyOf(8).contentEquals(head) } })
        find("Open DigiLocker"); tap("Open DigiLocker"); hands("DigiLocker's own page") { "digilocker.gov.in" in it.dataString!! }; f.delete()
    }
    @Test fun aWatchHasItsOwnDaysTimesAndLimit() {
        open(); go(P.WATCHES); tap("Chennai to Madurai"); opened(P.WATCH, "w-down"); find("Morning"); tap("Morning"); find("30 min"); tap("30 min"); shot("use-watch"); tap("Save"); until("the choice") { Repo.watches.value.single().let { it.fromMin == 300 && it.toMin == 720 && it.delayMin == 30 } }
        Fake.events = listOf(Made.event(Kind.CANCELLED, "12637"), Made.event(Kind.CANCELLED, "22671", dates = listOf("2027-01-05"))); wait { Repo.sync() }; until("the morning train") { Repo.alerts.value.any { it.train == "22671" } }; assertTrue("the evening train is not watched", Repo.alerts.value.none { it.train == "12637" })
        main { ui.card = null }; go(P.TRAIN, "12637", Made.DAY); tap("Alert me about this train"); opened(P.WATCH, "t-12637"); tap("Start watching"); until("two watches") { Repo.watches.value.any { it.type == WatchType.TRAIN && it.train == "12637" } }; go(P.HOME); find("Pandian Express")
    }
    @Test fun languageAndQuietHoursAreOneTap() {
        open(); go(P.SETTINGS); tap("தமிழ்"); until("Tamil") { Lang.tamil }; Thread.sleep(2500); scene!!.onActivity { act = it }; calm(); see("மொழி"); tap("English"); until("English") { !Lang.tamil }; Thread.sleep(2500); scene!!.onActivity { act = it }; calm(); see("Language"); find("22:00 - 06:00"); tap("22:00 - 06:00"); until("no quiet hours") { !Repo.settings.value.quiet.on }
    }
    @Test fun pastAlertsStayInTheHistory() {
        keep(); Fake.events = listOf(Made.event(Kind.CANCELLED, "12637")); wait { Repo.sync() }; until("the alert") { Repo.alerts.value.size == 1 }; wait { Repo.alerts.value.single().let { a -> Repo.put("alert", a.key, Alert.serializer(), a.copy(dates = listOf("2027-01-01"), days = listOf("2027-01-01"), eventAt = "2027-01-01T10:00:00+05:30", till = null)) } }
        until("three days later") { Repo.alerts.value.single().days == listOf("2027-01-01") }; open(); go(P.HISTORY); see("Pandian Express cancelled"); shot("use-history"); go(P.HOME); not("Pandian Express cancelled")
    }
}
