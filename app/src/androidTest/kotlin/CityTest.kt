package io.github.vikramma27.railcomet

import android.view.WindowManager
import io.github.vikramma27.railcomet.alerts.Notify
import io.github.vikramma27.railcomet.alerts.Work
import io.github.vikramma27.railcomet.data.*
import io.github.vikramma27.railcomet.ui.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import railcomet.core.*
import java.io.IOException
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/** Local trains that nobody runs, for the tests. */
object CityMade {
    private fun pair(a: String, b: String, sunday: Boolean, first: Int, gap: Int, took: Int, no: Int) = LocalPair(a, b, sunday, "2027-01-04T02:00:00+05:30", Made.RR, (0 until (1430 - first) / gap).map { i -> LocalRun("${no + 2 * i}", "", first + i * gap, first + i * gap + took, "1111111") })
    val BOOK = LocalBook("made-1", listOf(false, true).flatMap { s -> listOf(pair("MSB", "TBM", s, 240, 15, 58, 40101), pair("TBM", "MSB", s, 245, 15, 58, 40102), pair("MASS", "AVD", s, 250, 20, 50, 43001), pair("AVD", "MASS", s, 255, 20, 50, 43002)) })
}

/** The city pages, journeys that are over, pictures of tickets, and the copy in the owner's Drive. */
class CityTest : Phone() {
    private val sent by lazy { Sent(ctx.packageName).also { ins.addMonitor(it) } }
    /** A Google Drive that exists only in this test. */
    private val files = ConcurrentHashMap<String, ByteArray>(); @Volatile private var broken: (() -> Exception)? = null; private val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
    private val realMe = Cloud.me; private val realPass = Cloud.pass; private val realWeb = Cloud.web
    private fun google() { Cloud.me = { "one" }; Cloud.pass = { "a-pass" }; Cloud.web = { method, url, _, body, _ -> broken?.let { throw it() }; calls += "$method ${url.substringAfter("googleapis.com")}"; val id = url.substringBefore('?').substringAfterLast('/')
        when { "/about" in url -> """{"user":{"emailAddress":"owner@example.com"}}""".toByteArray()
            "spaces=" in url -> files.keys.joinToString(",", "{\"files\":[", "]}") { """{"id":"$it","name":"$it"}""" }.toByteArray()
            method == "DELETE" -> { files.remove(id); ByteArray(0) }; "alt=media" in url -> files[id]!!
            else -> { val s = body!!.toString(Charsets.ISO_8859_1); val n = Regex("\"name\":\"([^\"]+)\"").find(s)!!.groupValues[1]; val edge = s.substringAfter("--").substringBefore("\r\n"); files[n] = s.substringAfter("octet-stream\r\n\r\n").substringBeforeLast("\r\n--$edge--").toByteArray(Charsets.ISO_8859_1); """{"id":"$n"}""".toByteArray() } } } }
    @After fun away() { Cloud.me = realMe; Cloud.pass = realPass; Cloud.web = realWeb; Cloud.ready.value = true; Cloud.problem.value = null; Cloud.asks.value = false; ins.removeMonitor(sent) }
    private fun times() { Fake.local = CityMade.BOOK; wait { Repo.fetchLocal(true) }; assertTrue("local trains", Repo.locals.value.size > 200) }

    @Test fun localTimesWithoutInternet() {
        times(); Fake.mode = "down"; Fake.asked.clear(); open(); go(P.LOCAL, null, "south"); see("First train", "last train"); find("Towards Tambaram"); assertTrue("nothing was asked: ${Fake.asked}", Fake.asked.none { "from=MSB" in it }); shot("city-line"); up()
        tap("Towards Tambaram"); until("the train") { Nav.page.p == P.RUN }; calm(); see("Chennai Beach"); find("Guindy"); find("Set the alarm"); shot("city-run"); tap("Set the alarm"); until("the alarm") { Nav.page.p == P.ALARM && Nav.page.c == "TBM" }
        go(P.PLATFORM, "GDY"); find("Local trains, next 4 hours"); find("time worked out"); shot("city-station"); find("Change here"); find("Find a way from here")
        // The server says "nothing new" and the list stays.
        Fake.mode = "ok"; val n = Repo.locals.value.size; wait { Repo.fetchLocal(true) }; assertTrue(Fake.asked.any { "have=made-1" in it }); assertEquals(n, Repo.locals.value.size)
        // A server with half a list does not take the good one away.
        Fake.local = LocalBook("made-2", CityMade.BOOK.pairs!!.take(1)); wait { Repo.fetchLocal(true) }; assertEquals(n, Repo.locals.value.size) }
    @Test fun aWayThroughTheCity() { times(); open(); go(P.WAY); see("Where I am now"); dev.findObject(androidx.test.uiautomator.By.clazz("android.widget.EditText")).text = "Tambaram"; find("Tambaram Sanatorium"); calm(); tap("Local train"); until("from") { Local.from != null }; calm(); see("Change")
        val s = wait { Repo.finder() }.spots; main { Local.to = s.first { it.id == "MSB" }; Local.at = 600 }; calm(); find("Leaving at 10:00"); until("a way") { Local.way != null }; assertTrue(Local.way!!.rides.isNotEmpty()); assertTrue(Local.way!!.dep >= 600 && Local.way!!.arr > Local.way!!.dep); find("Local train to"); shot("city-way"); find("estimates")
        tap("Swap".also { up() }); until("the other way round") { Local.from?.id == "MSB" }; main { Local.at = 120 }; calm(); find("Leaving at"); shot("city-way-night") }
    @Test fun faresAndTickets() { open(); go(P.FARES); main { Local.a = "MSB"; Local.b = "TBM" }; calm(); find("One journey"); find("Second class"); find("₹"); shot("city-fares"); find("Season ticket, 3 months"); find("measured on the map"); up(); main { Local.b = "MSB" }; see("Choose two different stations")
        sent; go(P.GENERAL); see("RailOne"); shot("city-general"); tap("Get RailOne"); until("the store") { sent.all.any { Ui.RAILONE in it.dataString.orEmpty() } }; sent.all.clear(); go(P.RULES); find("Platform ticket"); find("Free luggage"); find("139"); shot("city-rules") }
    @Test fun journeysThatAreOver() { wait { Repo.saveTicket(Made.TICKET); Repo.saveTicket(Made.TICKET.copy(id = "p1", pnr = "4512345677", date = "2026-11-14")); Repo.saveTicket(Made.TICKET.copy(id = "p2", pnr = "4512345678", date = "2026-10-02")); Repo.saveTicket(Made.TICKET.copy(id = "p3", pnr = "4512345679", date = "2026-10-01", cancelled = true)) }
        open(); go(P.PAST); see("Your journeys are locked"); not("Vaigai Express"); main { ui.open = true }; calm(); see("2 journeys", "November 2026".substringBefore(' ').take(3)); find("Same trip again"); shot("city-past"); tap("The way back"); until("the way back") { Nav.page.p == P.ROUTE && Nav.page.a == "MDU" && Nav.page.b == "MS" }; go(P.TICKETS); find("All past journeys"); tap("All past journeys"); until("the page") { Nav.page.p == P.PAST } }
    @Test fun picturesOfTicketsAreTheOwnersChoice() { wait { Repo.saveTicket(Made.TICKET) }; open(); val secret = { act.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0 }; go(P.TICKETS); see("Your tickets are locked"); main { ui.open = true }; calm(); assertFalse("allowed at first", secret())
        go(P.SETTINGS); find("There is nothing to set up"); tap("Allow screenshots of tickets"); until("the switch") { !Repo.settings.value.shots }; go(P.TICKET, "t1"); until("pictures are refused") { secret() }; go(P.HOME); until("elsewhere they are fine") { !secret() }; wait { Repo.set { it.copy(shots = true) } }; go(P.TICKET, "t1"); Thread.sleep(1500); assertFalse(secret()) }
    /** While nothing happens the window is left alone. Laying it out again and again would cost battery and make every movement stutter. */
    @Test fun aQuietPageStaysQuiet() { open(); go(P.RULES); Thread.sleep(2500); var n = 0; val l = android.view.ViewTreeObserver.OnGlobalLayoutListener { n++ }; main { act.window.decorView.viewTreeObserver.addOnGlobalLayoutListener(l) }; Thread.sleep(5000); main { act.window.decorView.viewTreeObserver.removeOnGlobalLayoutListener(l) }; assertTrue("laid out $n times in five quiet seconds", n < 6) }
    @Test fun nothingLooksBrokenThatIsNot() { Fake.health = Healths(listOf(Health("railradar", "RailRadar", state = "ok"), Health("sr-press", "Southern Railway", Label.OFFICIAL, "not_configured"), Health("x-embed", "X's own page", state = "stale"), Health("railkit", "RailKit", state = "not_configured"), Health("tomtom", "TomTom", state = "not_configured"), Health("indianrailapi", "IndianRailAPI", state = "ok"), Health("railcore", "RailCore", state = "down")))
        times(); open(); go(P.SOURCES); see("At work", "Loko"); find("Not answering"); find("Resting, and why"); find("Asked for"); find("Optional"); shot("city-sources"); not("Not set up"); not("Not used yet"); find("They come from the server by themselves"); go(P.SETTINGS); find("There is nothing to set up"); not("Add a timetable file") }

    /** All free checks in a few kinds, with the numbers of the server and nothing technical. They are counted anew while the page is open. */
    @Test fun freeChecksAreCountedAnew() {
        open(); go(P.MORE); find("Free checks"); tap("Free checks"); until("the page") { Nav.page.p == P.FREE }; see("Everything is available", "Counted just now", "Next refills", "At midnight", "Weather", "In 23 days", "4 kinds"); shot("city-free"); find("PNR status"); find("473 of 1,000 used"); find("527 left"); find("Refills on 27 Jan, in 23 days"); find("Came once, does not refill"); find("1,000 refill on 27 Jan, in 23 days"); not("credits"); not("HTTP")
        // Somebody asks something, and one kind runs dry.
        val l = Fake.FREE.map { if (it.id == "live") it.copy(used = 1000, ready = false, opensAt = it.resetAt) else if (it.id == "sky") it.copy(used = 2000, ready = false, opensAt = it.resetAt) else it }; Fake.health = Fake.health.copy(checks = l); Fake.asked.clear()
        until("counted by itself", 50) { "/v1/health" in Fake.asked }; calm(); up(); see("5 of 7 are available"); find("1,000 of 1,000 used"); find("0 left"); find("From midnight"); shot("city-free-dry"); go(P.HOME); Thread.sleep(1500); Fake.asked.clear(); Thread.sleep(32_000); val counts = Fake.asked.count { it == "/v1/health" }; val back = Fake.asked.count { it.startsWith("/v1/events") }
        // When the network drops and returns, the app catches up: it asks for news and counts once with it. The page itself is silent.
        assertTrue("a closed page asks nothing: ${Fake.asked}", counts <= back)
    }
    /** The month begins anew: one quiet notification, only when the server really counts anew, and only once. */
    @Test fun aRefillIsToldOnce() {
        fun told() = nm.activeNotifications.firstOrNull { it.id == Notify.REFILL }
        nm.cancel(Notify.REFILL); Fake.health = Healths(emptyList(), Fake.FREE); wait { Work.health(ctx) }; Thread.sleep(800); assertNull("nothing came back yet", told()); val due = Made.ist(1440 * 23)
        // The day has come, but the server still counts the old month.
        Fake.skew = due.epochSecond + 3600 * 9 - Instant.now().epochSecond; wait { Repo.checkHealth(); Work.health(ctx) }; Thread.sleep(800); assertNull("a date alone is no refill", told())
        val anew = Fake.FREE.map { if (it.resetAt == due.toString()) it.copy(used = it.used - minOf(it.used, 473), resetAt = Made.ist(1440 * 54).toString()) else it }; Fake.health = Healths(emptyList(), anew); wait { Work.health(ctx) }; until("the notification") { told() != null }
        val n = told()!!.notification; assertEquals(Notify.FULL, n.channelId); val text = n.extras.getCharSequence("android.bigText").toString(); assertTrue(text, "Live running and coach order: 1,000 left" in text && "Next refill on 27 Feb" in text && "PNR" !in text && "Weather" !in text)
        open(); main { ui.run { ui.follow("free") } }; until("the page") { Nav.page.p == P.FREE }; nm.cancel(Notify.REFILL); wait { Work.health(ctx) }; Thread.sleep(800); assertNull("only once", told())
    }
    @Test fun driveBringsEverythingBack() { google(); wait { Repo.saveTicket(Made.TICKET.copy(pdf = "pdf-abc")); Vault.save(ctx, "pdf-abc", "%PDF hello".toByteArray()) }; open(); main { ui.open = true }; go(P.BACKUP); see("Sign in with Google"); shot("city-drive-out"); tap("Sign in with Google"); until("signed in") { Cloud.state.value.email == "owner@example.com" }; assertFalse(Cloud.state.value.found)
        wait { Cloud.daily() }; assertEquals(setOf("railcomet-backup-one", "railcomet-key-one"), files.keys.toSet()); assertFalse("encrypted", files["railcomet-backup-one"]!!.toString(Charsets.ISO_8859_1).contains("4512345678")); calm(); see("Saved"); shot("city-drive-in"); assertTrue("the key goes first", calls.filter { "upload" in it }.size == 2)
        // A new phone: nothing is there but the Google account.
        val old = files["railcomet-backup-one"]!!; wait { Repo.db.items().clear("ticket"); Repo.db.items().drop("set", "drive"); Cloud.start() }; until("an empty phone") { Repo.tickets.value.isEmpty() }; wait { Cloud.signIn(act) }; assertTrue(Cloud.state.value.found); wait { Cloud.daily() }; assertTrue("nothing is saved over the old copy", files["railcomet-backup-one"].contentEquals(old))
        calm(); see("An older copy was found"); shot("city-drive-found"); tap("Bring my things back"); until("the ticket", 60) { Repo.tickets.value.singleOrNull()?.pnr == "4512345678" }; until("no longer waiting") { !Cloud.state.value.found }; assertEquals("%PDF hello", Vault.load(ctx, "pdf-abc")!!.toString(Charsets.UTF_8))
        wait { Cloud.delete() }; assertTrue(files.isEmpty()); assertNull(Cloud.state.value.email) }
    @Test fun driveWithAPasswordOfYourOwn() { google(); wait { Repo.saveTicket(Made.TICKET) }; open(); wait { Cloud.signIn(act); Cloud.backUp(); Cloud.lock("a long password") }; assertEquals("a password gets the slow lock", "RCB1", files["railcomet-backup-one"]!!.copyOf(4).toString(Charsets.US_ASCII)); assertEquals("no key is left behind", setOf("railcomet-backup-one"), files.keys.toSet()); wait { Repo.db.items().clear("ticket"); Repo.db.items().drop("set", "drive"); Cloud.start(); Cloud.signIn(act) }
        assertNull(wait { Cloud.restore() }); assertTrue(Cloud.asks.value); assertNull(wait { Cloud.restore("not that one") }); assertTrue(Cloud.problem.value!!.contains("not the password")); assertTrue(Repo.tickets.value.isEmpty()); assertNotNull(wait { Cloud.restore("a long password") }); until("the ticket") { Repo.tickets.value.size == 1 }; assertTrue(Cloud.state.value.own); wait { Cloud.lock(null) }; assertTrue(files.containsKey("railcomet-key-one")) }
    /** Two phones with one Google account. Neither writes over the other, and a third gets what both had. */
    @Test fun driveWithTwoPhones() { google(); wait { Repo.saveTicket(Made.TICKET) }; open(); wait { Cloud.signIn(act); Cloud.backUp() }; val first = files["railcomet-backup-one"]!!
        fun other(name: String) { Cloud.me = { name }; wait { Repo.db.items().clear("ticket"); Repo.db.items().drop("set", "drive"); Cloud.start() }; until("an empty phone") { Repo.tickets.value.isEmpty() }; wait { Cloud.signIn(act) }; assertTrue(Cloud.state.value.found) }
        other("two"); wait { Cloud.replace(); Repo.saveTicket(Made.TICKET.copy(id = "x2", pnr = "4123456781", date = "2027-01-09")); Cloud.backUp(); Cloud.lock("a long password") }; assertTrue(files["railcomet-backup-one"].contentEquals(first)); assertEquals(setOf("railcomet-backup-one", "railcomet-key-one", "railcomet-backup-two"), files.keys.toSet())
        other("three"); wait { Cloud.restore() }; assertTrue("one of them has a password", Cloud.asks.value && Cloud.state.value.found); until("the first ticket") { Repo.tickets.value.size == 1 }; wait { Cloud.restore("a long password") }; until("both tickets") { Repo.tickets.value.map { it.pnr }.toSet() == setOf("4512345678", "4123456781") }; assertFalse(Cloud.state.value.found)
        // Days without a copy are said, a single miss is not.
        wait { Cloud.backUp() }; val at = Cloud.state.value.at; broken = { IOException("cut") }; wait { Cloud.daily(at + 24 * 3_600_000L) }; assertNull(Cloud.problem.value); wait { Cloud.daily(at + 80 * 3_600_000L) }; assertNotNull(Cloud.problem.value); assertTrue(Cloud.late(at + 80 * 3_600_000L)); main { ui.open = true }; go(P.BACKUP); see("Sign in once more"); shot("city-drive-late"); broken = null; wait { Cloud.signIn(act) }; assertFalse("the copy is known already", Cloud.state.value.found) }
    @Test fun driveInTrouble() { google(); wait { Repo.saveTicket(Made.TICKET) }; open(); main { ui.open = true }; go(P.BACKUP)
        broken = { com.google.android.gms.common.api.ApiException(com.google.android.gms.common.api.Status(10)) }; wait { Cloud.signIn(act) }; assertNull(Cloud.state.value.email); see("does not know this version"); not("Sign in with Google"); find("Or a file of your own"); up(); broken = null; Cloud.ready.value = true
        wait { Cloud.signIn(act); Cloud.backUp() }; val good = files["railcomet-backup-one"]!!; val at = Cloud.state.value.at
        for (e in listOf({ IOException("cut") }, { java.net.UnknownHostException() }, { Cloud.Again() }, { Cloud.Refused(403) }, { Cloud.Refused(500) }, { com.google.android.gms.common.api.ApiException(com.google.android.gms.common.api.Status(16)) })) { broken = e; assertNull(wait { Cloud.backUp() }); assertNotNull(Cloud.problem.value); assertNull(wait { Cloud.restore() }); assertEquals(1, Repo.tickets.value.size) }
        broken = null; assertEquals(at, Cloud.state.value.at); assertTrue(files["railcomet-backup-one"].contentEquals(good)); files["railcomet-backup-one"] = good.copyOf(40); assertNull(wait { Cloud.restore() }); assertTrue(Cloud.problem.value!!, Cloud.problem.value!!.contains("damaged")); assertEquals(1, Repo.tickets.value.size); files.clear(); assertNull(wait { Cloud.restore() }); assertTrue(Cloud.problem.value!!.contains("no copy")) }
}
