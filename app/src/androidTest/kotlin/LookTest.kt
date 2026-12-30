package io.github.vikramma27.railcomet

import io.github.vikramma27.railcomet.data.*
import io.github.vikramma27.railcomet.ui.*
import org.junit.Assert.*
import org.junit.Test
import railcomet.core.*
import java.time.Instant

/** Opens every screen in its main states, checks what it says and keeps a picture. */
class LookTest : Phone() {
    private fun full() {
        Fake.local = CityMade.BOOK; wait { Repo.fetchLocal(true); Repo.saveTicket(Made.TICKET.copy(id = "t0", pnr = "4512345677", date = "2026-11-14")); val s = Repo.finder().spots; Local.from = s.first { it.id == "TBM" }; Local.to = s.first { it.id == "MSB" } }; Local.a = "MSB"; Local.b = "TBM"
        Fake.lives = mapOf("12635" to Made.live()); Fake.rakes = mapOf("12635" to Rake("12635", listOf("ENG", "SLR", "GS", "D1", "D2", "D3", "D4", "D5", "C1", "C2", "GS", "SLR")))
        Fake.boards = mapOf("MS" to Board("MS", listOf(BoardRow("12637", "Pandian Express", "MS", "MDU", schDep = Made.ist(1300).toString(), expDep = Made.ist(1300).toString(), delayMin = 0, platform = "7", platformConfirmed = true), BoardRow("12661", "Pothigai Express", "MS", "TPJ", schDep = Made.ist(1175).toString(), expDep = Made.ist(1200).toString(), delayMin = 25, platform = "5"), BoardRow("16127", "Guruvayur Express", "MS", "MDU", schDep = Made.ist(1240).toString(), state = "cancelled"))))
        Fake.events = listOf(Made.event(Kind.CANCELLED, "12637", original = "Train No.12637 Chennai Egmore - Madurai Pandian Express of 04.01.2027 is fully cancelled due to line work."), Made.event(Kind.SPECIAL, "06051", name = "Chennai Egmore - Madurai Special", dates = listOf("2027-01-09"), original = "Train No.06051 Chennai Egmore - Madurai Special will leave at 22.45 hrs on 09.01.2027"), Made.event(Kind.RESCHEDULED, "12635", dates = listOf("2027-01-05"), time = "14:10"))
        wait { Repo.saveTicket(Made.TICKET); Repo.put("news", "n1", NewsItem.serializer(), NewsItem("n1", "Southern Railway to run Pongal special trains from Chennai to Madurai", "The Hindu", "https://example.com/1", Instant.now().minusSeconds(7200).toString())); Repo.put("news", "n2", NewsItem.serializer(), NewsItem("n2", "ரயில் எண் 12635 நாளை நேரம் மாற்றப்பட்டுள்ளது", "GM Southern Railway on X", "https://x.com/GMSRailway", Instant.now().minusSeconds(3600).toString(), true)) }
        open(); wait { Repo.sync(); Repo.live("12635") }; until("the alerts") { Repo.alerts.value.size >= 2 }
    }
    private val pages = listOf("home" to Page(P.HOME), "route" to Page(P.ROUTE, "MS", "MDU"), "train" to Page(P.TRAIN, "12635", Made.DAY), "platform" to Page(P.PLATFORM, "MS", "12635"), "station" to Page(P.PLATFORM, "MS"), "tickets" to Page(P.TICKETS), "ticket" to Page(P.TICKET, "t1"), "alarm" to Page(P.ALARM, "12635", Made.DAY, "MDU"), "local" to Page(P.LOCAL), "line" to Page(P.LOCAL, null, "south"), "metro" to Page(P.LOCAL, "metro"),
        "alerts" to Page(P.ALERTS), "alert" to Page(P.ALERT, "?"), "search" to Page(P.SEARCH), "more" to Page(P.MORE), "seats" to Page(P.SEATS, "12635", "MS", "MDU"), "nearby" to Page(P.NEARBY), "speed" to Page(P.SPEED, "12635"), "watches" to Page(P.WATCHES), "watch" to Page(P.WATCH, "w-down"), "link" to Page(P.LINK), "checks" to Page(P.CHECKS), "help" to Page(P.HELP), "papers" to Page(P.PAPERS), "backup" to Page(P.BACKUP), "settings" to Page(P.SETTINGS), "sources" to Page(P.SOURCES), "about" to Page(P.ABOUT), "edit" to Page(P.EDIT), "irctc" to Page(P.IRCTC), "history" to Page(P.HISTORY), "auto" to Page(P.AUTO), "run" to Page(P.RUN, "40101", "2027-01-04", "MSB"), "way" to Page(P.WAY), "fares" to Page(P.FARES), "general" to Page(P.GENERAL), "rules" to Page(P.RULES), "past" to Page(P.PAST), "free" to Page(P.FREE))
    /** Every page, with a picture, the words that did not fit and the buttons that are hard to hit. */
    private fun tour(prefix: String, only: Set<String>? = null): List<String> { val bad = ArrayList<String>(); main { ui.open = true }
        for ((n, p) in pages) { if (only != null && n !in only) continue; val q = if (p.a == "?") p.copy(a = Repo.alerts.value.first { it.train == "12637" }.key) else p; Ui.cut.clear(); go(q.p, q.a, q.b, q.c); if (n != "search" && keysUp() && !gone(6) { keysUp() }) bad += "$prefix $n: the keyboard is still open"; shot("$prefix-$n"); bad += reachable("$prefix $n"); bad += synchronized(Ui.cut) { Ui.cut.toList() }.map { "$prefix $n: cut off: $it" }; assertTrue("$n is empty", words().size > 4) }; return bad }

    @Test fun a_firstRun() { wait { Repo.set { it.copy(server = null, token = null, welcomed = false) } }; open(false); see("Know before your train changes", "Not now"); shot("start"); assertEquals("", (reachable("start") + synchronized(Ui.cut) { Ui.cut.toList() }).joinToString("\n")); tap("Not now"); until("the start page to close") { Repo.settings.value.welcomed }; calm(); shot("first-home"); go(P.ROUTE, "MS", "MDU"); shot("first-route"); go(P.TICKETS); see("No tickets yet"); shot("first-tickets"); go(P.ALERTS); shot("first-alerts"); go(P.MORE); find("Not yet"); go(P.CHECKS); see("Not connected"); shot("first-checks"); go(P.LINK); see("Not connected", "Try again"); shot("first-link"); go(P.TRAIN, "12667"); see("Not connected", "Try again"); shot("first-train") }
    /** The start page once more: in Tamil, with large letters and on its way in, the way people meet it. */
    @Test fun a_startInTamilAndLarge() { sh("settings put system font_scale 1.5"); Lang.tamil = true; wait { Repo.set { it.copy(tamil = true, welcomed = false) } }; try { open(false); shot("start-tamil"); assertEquals("", (reachable("start") + synchronized(Ui.cut) { Ui.cut.toList() }).joinToString("\n")); find("அதிகாரப்பூர்வமற்றது"); shot("start-tamil-end") } finally { Lang.tamil = false } }
    @Test fun a_startMoves() { Ui.quietForTests = false; wait { Repo.set { it.copy(welcomed = false, theme = "auto") } }; open(false); repeat(4) { shot("fly-start-$it"); Thread.sleep(900) }; tap("Not now"); repeat(5) { Thread.sleep(250); shot("fly-start-in-$it") } }
    @Test fun b_day() { full(); val bad = tour("day"); assertEquals("", bad.joinToString("\n")) }
    @Test fun c_night() { full(); wait { Repo.set { it.copy(theme = "night") } }; assertEquals("", tour("night", setOf("home", "route", "train", "platform", "tickets", "ticket", "alarm", "line", "alerts", "alert", "more", "seats", "sources", "run", "way", "past", "free")).joinToString("\n")) }
    @Test fun d_tamil() { Lang.tamil = true; wait { Repo.set { it.copy(tamil = true) } }; try { full(); assertEquals("", tour("tamil").joinToString("\n")) } finally { Lang.tamil = false } }
    @Test fun e_largeLetters() { sh("settings put system font_scale 2.0"); full(); assertEquals("", tour("large", setOf("home", "route", "train", "platform", "tickets", "ticket", "alarm", "line", "alerts", "alert", "more", "seats", "watch", "checks", "settings", "sources", "help", "auto", "irctc", "run", "way", "fares", "general", "rules", "past", "backup", "free")).joinToString("\n")) }
    @Test fun f_largeTamil() { sh("settings put system font_scale 1.5"); Lang.tamil = true; wait { Repo.set { it.copy(tamil = true, theme = "night") } }; try { full(); assertEquals("", tour("large-tamil", setOf("home", "train", "platform", "ticket", "alarm", "alerts", "more", "auto", "free")).joinToString("\n")) } finally { Lang.tamil = false } }

    @Test fun g_moments() {
        full(); for ((kind, no) in listOf("cancel" to "12637", "special" to "06051", "late" to "12635")) { val a = Repo.alerts.value.first { it.train == no && !it.read }; main { ui.show(a) }; Thread.sleep(6500); shot("moment-$kind"); see("min ago", if (kind == "late") "RailRadar" else "Southern Railway"); tap("Close"); calm() }
    }
    /** The camera flight, caught several times on its way, because only moving pictures show whether it is smooth. */
    @Test fun h_flight() { Ui.quietForTests = false; full(); Thread.sleep(3000)
        fun leg(name: String, n: Int, gap: Long, p: Page) { main { ui.card = null; Nav.go(p) }; repeat(n) { Thread.sleep(gap); shot("fly-$name-$it") }; Thread.sleep(2000); shot("fly-$name-end") }
        leg("train", 5, 250, Page(P.TRAIN, "12635", Made.DAY)); leg("platform", 6, 350, Page(P.PLATFORM, "MS", "12635")); main { Nav.back() }; repeat(4) { Thread.sleep(300); shot("fly-back-$it") }; Thread.sleep(2000); leg("route", 4, 300, Page(P.ROUTE, "MS", "MDU"))
        main { ui.open = true; ui.fresh = true }; leg("ticket", 3, 120, Page(P.TICKET, "t1")); main { ui.show(Repo.alerts.value.first { it.train == "12637" }) }; repeat(6) { Thread.sleep(500); shot("fly-moment-$it") }
    }
    /** States that the tour does not meet: bad news about the owner's own train, the filters, a cancelled ticket, a locked one and news that comes while the app is open. */
    @Test fun i_states() { full(); val bad = ArrayList<String>(); fun keep(n: String) { shot("state-$n"); bad += reachable("state $n"); bad += synchronized(Ui.cut) { Ui.cut.toList() }.map { "state $n: cut off: $it" }; Ui.cut.clear() }
        go(P.ROUTE, "MS", "MDU"); tap("Filter"); see("Time of leaving"); tap("06-12"); see("Remove the filter 06-12"); keep("filters")
        main { Nav.go(Page(P.HOME)); ui.card = Repo.alerts.value.first { it.train == "12637" } }; calm(); keep("news-inside"); main { ui.card = null }
        Fake.events = Fake.events + Made.event(Kind.CANCELLED, "12635", ago = 30); wait { Repo.sync() }; until("the bad news") { Repo.alerts.value.any { it.train == "12635" && it.kind == Kind.CANCELLED } }; main { ui.card = null }; go(P.HOME); see("Cancelled", "Other trains", "Call 139"); not("Wake me"); keep("home-cancelled"); go(P.ALERTS); keep("alerts-cancelled"); go(P.TRAIN, "12635", Made.DAY); keep("train-cancelled"); go(P.PLATFORM, "MS", "12635"); see("It does not come to Chennai Egmore", "Find another train"); not("Stand under"); keep("platform-cancelled")
        wait { Repo.saveTicket(Made.TICKET.copy(cancelled = true)) }; main { ui.open = true }; go(P.TICKETS); keep("tickets-cancelled"); go(P.TICKET, "t1"); keep("ticket-cancelled"); main { ui.open = false }; go(P.TICKETS); keep("tickets-locked"); assertEquals("", bad.joinToString("\n")) }
}
