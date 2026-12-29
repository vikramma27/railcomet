package io.github.vikramma27.railcomet

import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import io.github.vikramma27.railcomet.alerts.MuteReceiver
import io.github.vikramma27.railcomet.alerts.Notify
import io.github.vikramma27.railcomet.alerts.Work
import io.github.vikramma27.railcomet.data.*
import io.github.vikramma27.railcomet.trip.Importer
import io.github.vikramma27.railcomet.trip.Journeys
import io.github.vikramma27.railcomet.ui.*
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Test
import railcomet.core.*
import java.io.File
import java.time.Instant

/** The PRD's edge cases for alerts, sources, tickets and saved data, on a real Android system. */
class EdgeTest : Phone() {
    private fun news(vararg e: RailEvent) { Fake.events = e.toList(); wait { Repo.lookAgain(); Repo.sync() } }
    private fun keep() = wait { Made.ALL.forEach { Repo.keepTrain(it) } }

    // ---- Alerts
    @Test fun sameNoticeTwiceIsOneAlertWithSourceAndTime() { keep(); val e = Made.event(Kind.CANCELLED, "12637"); news(e); until("the alert") { notes().size == 1 }; val id = notes()[0].id; val text = big(id)!!; assertTrue(text, text.contains("Southern Railway")); assertTrue(text, text.contains("ago") || Regex("\\d\\d:\\d\\d").containsMatchIn(text)); nm.cancelAll(); news(e); Thread.sleep(1200); assertEquals("a replayed notice must stay silent", 0, notes().size); assertEquals(1, Repo.alerts.value.size) }
    @Test fun cancellationReversedUpdatesTheSameNotification() { keep(); news(Made.event(Kind.CANCELLED, "12637", ago = 900)); until("the alert") { notes().size == 1 }; val id = notes()[0].id; val before = title(id); news(Made.event(Kind.CANCELLED, "12637", ago = 900), Made.event(Kind.RESTORED, "12637", ago = 60)); until("the change") { title(id) != before }; assertEquals(1, notes().size); assertEquals(AlertState.RESTORED, Repo.alerts.value.single().state) }
    @Test fun revisedTimeUpdatesTheSameNotification() { keep(); news(Made.event(Kind.RESCHEDULED, "12637", "r1", time = "22:30", ago = 900)); until("the alert") { notes().size == 1 }; val id = notes()[0].id; news(Made.event(Kind.RESCHEDULED, "12637", "r1", time = "22:30", ago = 900), Made.event(Kind.RESCHEDULED, "12637", "r2", time = "23:45", ago = 60)); until("the new time") { (title(id) + big(id)).contains("23:45") }; assertEquals(1, notes().size) }
    @Test fun anUnknownTrainOnMyRouteStillAlerts() { Fake.legs = mapOf("MS|MDU" to Legs(listOf(Leg("20635", "Ananthapuri Express", "SF", "MS", "MDU", 1190, 1635, "1111111")))); wait { Repo.fillBooks(8) }; news(Made.event(Kind.CANCELLED, "20635"), Made.event(Kind.CANCELLED, "12951", name = "Mumbai Rajdhani")); until("the alert") { notes().isNotEmpty() }; Thread.sleep(500); assertEquals(1, notes().size); assertTrue(title(notes()[0].id)!!, title(notes()[0].id)!!.contains("Ananthapuri")) }
    @Test fun cycloneMakesOneSummary() { val many = (1..9).map { k -> Train("1660$k", "Coast Express $k", "EXP", "1111111", stops = listOf(Stop("MS", null, 1200 + k, 0.0), Stop("MDU", 1700, null, 493.0))) }; wait { many.forEach { Repo.keepTrain(it) } }; news(*many.map { Made.event(Kind.CANCELLED, it.no) }.toTypedArray()); until("the summary") { title(Notify.SUMMARY) != null }; assertEquals("one summary instead of nine", 1, notes().size); assertEquals(9, Repo.alerts.value.size); open(); go(P.ALERTS); see("Coast Express"); shot("edge-cyclone") }
    /** Every change is saved by itself while the screen is watching, so a slow reading could bring an older state back. */
    @Test fun theListsNeverStepBack() {
        val trains = (1..9).map { k -> Train("1660$k", "Coast Express $k", "EXP", "1111111", stops = listOf(Stop("MS", null, 1200 + k, 0.0), Stop("MDU", 1700, null, 493.0))) }; wait { (trains + Made.ALL).forEach { Repo.keepTrain(it) } }
        val sizes = java.util.concurrent.CopyOnWriteArrayList<Int>(); val km = java.util.concurrent.CopyOnWriteArrayList<Double>(); val a = Repo.scope.launch { Repo.alerts.collect { sizes += it.size } }; val b = Repo.scope.launch { Repo.trips.collect { l -> l.firstOrNull()?.let { km += it.plan.km } } }
        try {
            news(*trains.map { Made.event(Kind.CANCELLED, it.no) }.toTypedArray()); until("all nine") { Repo.alerts.value.size == 9 }
            for (k in 1..40) { wait { io.github.vikramma27.railcomet.trip.Journeys.save("12635", java.time.LocalDate.parse(Made.DAY), "MS", "MDU", AlarmPlan("MDU", k.toDouble(), 5, false), null) }; assertEquals("known at once", k.toDouble(), Repo.trips.value.single().plan.km, .0) }; Thread.sleep(1500)
        } finally { a.cancel(); b.cancel() }
        assertEquals("alerts on the screen", sizes.sorted(), sizes.toList()); assertEquals("distance of the alarm", km.sorted(), km.toList())
    }
    @Test fun lateNewsIsMarkedOldAndPastDaysStaySilent() { keep(); news(Made.event(Kind.CANCELLED, "12637", ago = 9 * 3600), Made.event(Kind.CANCELLED, "12635", "old", dates = listOf("2027-01-02"), ago = 2 * 86_400)); until("the alert") { notes().size == 1 }; val x = nm.activeNotifications.first { it.id == notes()[0].id }; assertTrue(big(x.id)!!, big(x.id)!!.contains("late news")); assertTrue("shows when it happened", Instant.now().toEpochMilli() - x.notification.`when` > 8 * 3_600_000) }
    @Test fun quietHoursHoldBackLatenessOnly() { keep(); Fake.skew = 6 * 3600; wait { Repo.set { it.copy(quiet = Quiet(true, 22 * 60, 6 * 60)) }; Repo.checkHealth() }; news(Made.event(Kind.DELAYED, "12637", delay = 40, ago = -6 * 3600), Made.event(Kind.CANCELLED, "12635", dates = listOf("2027-01-05"), ago = -6 * 3600)); until("both") { notes().size == 2 }; val ch = notes().associate { title(it.id)!! to it.notification.channelId }; assertTrue(ch.toString(), ch.entries.any { it.value == Notify.HUSH } && ch.entries.any { it.value == Notify.URGENT }) }
    @Test fun muteActionStopsOneTrain() { keep(); news(Made.event(Kind.DELAYED, "12637", "d1", delay = 20)); until("the alert") { notes().size == 1 }; ctx.sendBroadcast(Intent(ctx, MuteReceiver::class.java).putExtra("train", "12637").putExtra("notif", notes()[0].id)); until("it to go away") { notes().isEmpty() }; until("the mute") { Repo.watches.value.any { it.train == "12637" && it.muted } }; news(Made.event(Kind.DELAYED, "12637", "d2", delay = 90, ago = 10)); Thread.sleep(1000); assertEquals(0, notes().size) }
    @Test fun aNoticeNobodyCanReadKeepsItsWords() { keep(); wait { Repo.post("ரயில் எண் 12637 நாளை முதல் மறு அறிவிப்பு வரும் வரை மாற்றியமைக்கப்பட்ட நேரத்தில்", Instant.now()) }; until("the notice") { Repo.news.value.any { it.official } }; assertEquals("no guessed alert", 0, notes().size); open(); go(P.ALERTS); see("மறு அறிவிப்பு"); shot("edge-unread-notice") }
    @Test fun aPostedCancellationBecomesAnAlert() { keep(); wait { Repo.post("Train No.12637 Chennai Egmore - Madurai Pandian Express scheduled to leave Chennai Egmore at 21.40 hrs on 04.01.2027 is fully cancelled.", Instant.now().minusSeconds(120)) }; until("the alert") { notes().size == 1 }; assertTrue(big(notes()[0].id)!!.contains("GM Southern Railway on X")) }
    @Test fun partCancelledPastMyStationSaysWhatIsLost() { keep(); news(Made.event(Kind.PARTLY, "12637", from = "TPJ", to = "MDU")); until("the alert") { notes().size == 1 }; open(); assertTrue(title(notes()[0].id)!!, title(notes()[0].id)!!.contains("Madurai")); go(P.ALERT, Repo.alerts.value.single().key); see("Madurai"); shot("edge-partly"); go(P.TRAIN, "12637", Made.DAY); find("No longer served today"); shot("edge-partly-train") }
    @Test fun sourcesThatDisagreeShowBoth() { keep(); news(Made.event(Kind.CANCELLED, "12637", "a", src = Made.RR, ago = 600), Made.event(Kind.PARTLY, "12637", "b", from = "TPJ", to = "MDU", ago = 300)); until("the conflict") { Repo.alerts.value.any { it.conflict != null } }; open(); go(P.ALERT, Repo.alerts.value.first { it.conflict != null }.key); shot("edge-conflict"); assertEquals(Label.OFFICIAL, Repo.alerts.value.first { it.conflict != null }.source.label) }
    @Test fun channelsSayWhenTheyAreOff() { nm.deleteNotificationChannel(Notify.URGENT); try { nm.createNotificationChannel(android.app.NotificationChannel("urgent-off-test", "x", 0)); assertTrue(Notify.problems(ctx).none { it.fix == Notify.Fix.LINK }) } finally { nm.deleteNotificationChannel("urgent-off-test"); Notify.channels(ctx) }; assertNotNull(nm.getNotificationChannel(Notify.URGENT)) }

    // ---- Sources and freshness
    @Test fun staleOldAndTimetableOnlyAreNeverCurrent() {
        Fake.lives = mapOf("12635" to Made.live(ago = 7 * 60)); open(); go(P.TRAIN, "12635", Made.DAY); see("18 min late"); shot("state-stale"); Fake.lives = mapOf("12635" to Made.live(ago = 25 * 60)); wait { Repo.forget(); Repo.live("12635") }; main { ui.card = null }; calm(); see("no recent data"); not("18 min late"); shot("state-old")
        Repo.lives.value = emptyMap(); Fake.lives = emptyMap(); wait { Repo.forget(); Repo.db.items().clear("live") }; go(P.HOME); go(P.TRAIN, "12635", Made.DAY); see("timetable only", "Should be about here"); not("On time"); not("on time"); shot("state-timetable")
    }
    @Test fun everyKindOfFailureIsExplained() { open(); for ((m, say) in listOf("down" to "not answering", "quota" to "used up", "key" to "did not let this phone in", "garbage" to "could not be read", "dead" to "No connection")) { Fake.mode = m; wait { Repo.forget() }; main { Seen.clear() }; go(P.HOME); go(P.PLATFORM, "CBE"); see(say); shot("error-$m") }; Fake.mode = "ok" }
    @Test fun offlineForHoursThenBack() { keep(); Fake.boards = mapOf("MS" to Board("MS", listOf(BoardRow("12637", "Pandian Express", "MS", "MDU", schDep = Made.ist(1300).toString(), delayMin = 0)))); wait { Repo.board("MS"); Repo.checkHealth(); Repo.saveTicket(Made.TICKET) }; Thread.sleep(1500); wait { Repo.sync() }; until("everything has been read once") { Repo.memory.value.cursor != null }; Fake.mode = "dead"; sh("cmd connectivity airplane-mode enable"); try { open(); until("offline", 100) { !Repo.online.value }; go(P.TRAIN, "12635", Made.DAY); see("Tiruch"); shot("offline-train"); main { ui.open = true }; go(P.TICKET, "t1"); see("D4", "451-2345678"); shot("offline-ticket"); go(P.HOME); shot("offline-home"); go(P.SOURCES); see("Offline") ; Fake.events = listOf(Made.event(Kind.CANCELLED, "12637"), Made.event(Kind.DELAYED, "12635", "stale-delay", delay = 30, ago = 8 * 3600)) } finally { sh("cmd connectivity airplane-mode disable") }; until("online", 100) { Repo.online.value }; Thread.sleep(2500); assertEquals("the first questions fail", 0, notes().size); Fake.mode = "ok"; until("what was missed", 60) { notes().isNotEmpty() }; Thread.sleep(500); assertEquals("only what still matters", 1, notes().size); assertTrue("asked only for what is new", Fake.asked.any { it.startsWith("/v1/events?since=") }); until("the sources page is up to date again", 15) { (Repo.health.value as? Ok)?.kept?.time?.isAfter(Instant.now().minusSeconds(60)) == true } }
    @Test fun aSourceThatNeedsYouIsMentionedOnceADay() { fun there() = nm.activeNotifications.any { it.id == Notify.HEALTH }
        wait { Work.health(ctx) }; until("the notice") { there() }; nm.cancel(Notify.HEALTH); until("it to go") { !there() }; wait { Repo.sync(); Work.health(ctx) }; Thread.sleep(1200); assertFalse("not again today", there()) }
    private fun unknown(no: String) = Train(no, "${Repo.stations["MDU"]!!.name} Night Express", "EXP", "1111111", stops = listOf(Stop("MS", null, 1200, 0.0), Stop("MDU", 1700, null, 493.0)))
    /** A push gives the app a few seconds only. What it had not finished by then must come again. */
    @Test fun stoppedHalfwayNothingIsLost() {
        val x = unknown("16001"); Fake.trains = Made.ALL + x; Fake.events = listOf(Made.event(Kind.CANCELLED, x.no, name = x.name)); Fake.hold = "/v1/schedule/${x.no}"; wait { Repo.lookAgain() }
        val job = Repo.scope.launch { Repo.sync("push") }; until("the question about the train") { Fake.asked.any { it.startsWith("/v1/schedule/${x.no}") } }; job.cancel(); Fake.hold = null; wait { job.join() }
        assertEquals("not told yet", 0, notes().size); assertNull("so not marked as read", Repo.memory.value.cursor); wait { Repo.sync() }; until("the alert") { notes().size == 1 }; assertEquals("now it is", "${Fake.rev}", Repo.memory.value.cursor)
    }
    /** The server passes a post by the railway on as it was written. The phone reads it, tells about my train, and keeps what it cannot read. */
    private val FAN = Source("tnri-x", "Tamil Nadu Railway Info on X", Label.UNCONFIRMED, "https://x.com/TNRailinfo/status/9")
    /** Words of an account that is not the railway's: seen as such everywhere, and never mixed with the railway's own. */
    @Test fun unconfirmedNewsLooksUnconfirmed() { val many = (1..6).map { k -> Train("1660$k", "Coast Express $k", "EXP", "1111111", stops = listOf(Stop("MS", null, 1200 + k, 0.0), Stop("MDU", 1700, null, 493.0))) }; wait { many.forEach { Repo.keepTrain(it) }; Repo.saveWatch(Watch("v", WatchType.TRAIN, "12635")) }; keep()
        news(*many.mapIndexed { i, x -> Made.event(Kind.CANCELLED, x.no, src = if (i < 3) Made.SR else FAN) }.toTypedArray()); until("the alerts") { Repo.alerts.value.size == 6 }; assertNotEquals("a rumour does not cancel a train", Phase.OFF, Repo.statusOf(many[5], java.time.LocalDate.parse(Made.DAY)).phase); assertEquals(Phase.OFF, Repo.statusOf(many[0], java.time.LocalDate.parse(Made.DAY)).phase); open(); go(P.ALERTS); see("3 trains cancelled"); find("Not confirmed: 3 trains"); shot("alerts-unconfirmed")
        news(Made.event(Kind.NOTICE, null, "p1", FAN, ago = 600, dates = emptyList(), original = "வைகை எக்ஸ்பிரஸ் (12635) இன்று 40 நிமி. தாமதம்!\n\nசென்னை எழும்பூரிலிருந்து புறப்பாடு 14:00", parsed = false)); until("the post about the train") { Repo.alerts.value.any { it.kind == Kind.NOTICE && it.train == "12635" } }; val a = Repo.alerts.value.first { it.kind == Kind.NOTICE }
        go(P.ALERTS); see("is named in a post"); shot("alerts-named"); go(P.ALERT, a.key); see("Not confirmed by the railway", "Tamil Nadu Railway Info on X"); shot("alert-named") }
    @Test fun aPostReadByTheServerBecomesAnAlert() {
        keep(); fun post(n: Int, words: String) = Made.event(Kind.NOTICE, null, "p$n", Source("gmsr-x", "GM Southern Railway on X", Label.OFFICIAL, "https://x.com/GMSRailway/status/$n"), ago = 300, dates = emptyList(), original = words, parsed = false)
        news(post(1, "RESCHEDULING OF TRAIN SERVICE\n\n\uD83D\uDE86 TRAIN NO. 12637 Chennai Egmore – Madurai Pandian Superfast Express\n\u2028\uD83D\uDCC5 Scheduled to leave Chennai Egmore at 21.40 hrs on 4th January 2027 (Today)\n\u2028⏱️ Rescheduled to leave at 00.30 hrs on 5th January 2027 (Tomorrow) (Late by 2 hours 50 mins) due to late running of pairing train.\n\n#SouthernRailway"),
            post(2, "Additional stoppage at Lalgudi for Train Nos. 16127/16128 Chennai Egmore–Guruvayur Express with effect from 06.01.2027 on an experimental basis."), post(3, "Train No. 12951 Mumbai Rajdhani scheduled to leave at 17.00 hrs on 04.01.2027 is fully cancelled."))
        until("the alert") { notes().isNotEmpty() }; Thread.sleep(800); assertEquals("only my train", 1, notes().size); val a = Repo.alerts.value.single(); assertEquals(Kind.RESCHEDULED, a.kind); assertEquals("12637", a.train); assertTrue(a.title, a.title.contains("00:30 on 5 Jan")); assertEquals("https://x.com/GMSRailway/status/1", a.source.url)
        assertEquals("the other post is kept in its own words", listOf("o:p2"), Repo.news.value.filter { it.official }.map { it.id }); open(); go(P.ALERT, a.key); see("00:30 on 5 Jan", "GM Southern Railway on X"); shot("edge-post")
    }
    /** A post reaches the app only once, so it must survive the app being stopped while it looks up the train. */
    @Test fun aPostSurvivesTheAppBeingStopped() {
        val x = unknown("16005"); Fake.trains = Made.ALL + x; Fake.hold = "/v1/schedule/${x.no}"; val from = Repo.stations["MS"]!!.name
        val job = Repo.scope.launch { Repo.post("Train No.${x.no} $from - ${x.name} scheduled to leave $from at 20.00 hrs on 04.01.2027 is fully cancelled.", Instant.now().minusSeconds(120)) }
        until("the question about the train") { Fake.asked.any { it.startsWith("/v1/schedule/${x.no}") } }; job.cancel(); Fake.hold = null; wait { job.join() }; assertEquals("not told yet", 0, notes().size); wait { Repo.sync() }; until("the alert") { notes().size == 1 }
    }
    @Test fun aNoticeWaitsForItsTrainWhenTheLineDrops() {
        val x = unknown("16003"); Fake.trains = Made.ALL + x; Fake.hold = "/v1/schedule/${x.no}"
        val job = Repo.scope.launch { Repo.post("Train No.${x.no} ${Repo.stations["MS"]!!.name} - ${x.name} scheduled to leave ${Repo.stations["MS"]!!.name} at 20.00 hrs on 04.01.2027 is fully cancelled.", Instant.now().minusSeconds(120)) }
        until("the question about the train") { Fake.asked.any { it.startsWith("/v1/schedule/${x.no}") } }; Fake.mode = "dead"; Fake.hold = null; wait { job.join() }; assertEquals("nothing is known about this train yet", 0, notes().size)
        Fake.mode = "ok"; Thread.sleep(2300); wait { Repo.sync() }; until("the alert") { notes().size == 1 }; val left: Int = wait { Repo.db.items().count("later") }; assertEquals("nothing is left waiting", 0, left)
    }
    @Test fun wrongClockUsesTheServersTime() { Fake.skew = 2 * 3600; keep(); wait { Repo.checkHealth() }; assertEquals(19, Repo.now().ist().hour); open(); go(P.CHECKS); see("clock is wrong"); shot("edge-clock") }
/** Only when the free services have nothing left is that said, and it goes away again. When it is merely early for another look, nobody is bothered. */
    @Test fun usedUpAllowanceSaysSo() {
        Fake.skew = Instant.now().ist().toLocalDate().atTime(12, 0).atZone(IST).toEpochSecond() - Instant.now().epochSecond; keep(); wait { Repo.sync() }; Fake.mode = "paced"; wait { Repo.saveWatch(Watch("t", WatchType.STATION, station = "MDU")); Repo.forget(); Repo.checkWatched() }
        assertTrue("${Fake.asked}", Fake.asked.any { it.endsWith("?auto=1") }); assertFalse(Repo.memory.value.dry); assertEquals(0, Repo.memory.value.autoUsed); Fake.mode = "quota"; wait { Repo.forget(); Repo.checkWatched() }; assertTrue(Repo.memory.value.dry); open(); go(P.CHECKS); see("used up until midnight", "special trains still arrive"); shot("edge-quota")
        Fake.mode = "ok"; Fake.boards = mapOf("MDU" to Board("MDU", emptyList())); wait { Repo.forget(); Repo.checkWatched() }; assertFalse(Repo.memory.value.dry); not("used up until midnight")
    }
    /** The notice about unused apps names the switch as this phone calls it and says where it stands, and it really stands there. */
    @Test fun theSwitchForUnusedAppsIsShown() {
        val me = ctx.packageName; sh("cmd appops set $me AUTO_REVOKE_PERMISSIONS_IF_UNUSED allow"); try {
            val name = Unused.label(ctx); assertNotNull("the phone's own word for it", name); open(); go(P.CHECKS); find("Android may switch this app off"); tap("Android may switch this app off"); val yes = dev.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.res("android", "button1")), 15_000); assertNotNull(yes); shot("unused-guide"); yes!!.click(); Thread.sleep(4000); val far = androidx.test.uiautomator.UiScrollable(androidx.test.uiautomator.UiSelector().scrollable(true)).scrollToEnd(6)
            val row = dev.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.text(name!!)), 20_000); Thread.sleep(1500); shot("unused-page"); assertNotNull("the switch is at the end of the page ($far)", row); assertTrue(dev.currentPackageName, "settings" in dev.currentPackageName || "permissioncontroller" in dev.currentPackageName)
            sh("cmd appops set $me AUTO_REVOKE_PERMISSIONS_IF_UNUSED ignore"); dev.pressBack(); until("the notice is gone") { Notify.problems(ctx).none { it.fix == Notify.Fix.UNUSED } }; Thread.sleep(1500); not("Android may switch this app off")
        } finally { sh("cmd appops set $me AUTO_REVOKE_PERMISSIONS_IF_UNUSED default") }
    }
    /** An Android without that switch, or with it somewhere else: the notice can be put away, and the app asks to be opened long before Android would act. */
    @Test fun withoutTheSwitchTheAppAsksToBeOpened() {
        val me = ctx.packageName; sh("cmd appops set $me AUTO_REVOKE_PERMISSIONS_IF_UNUSED allow"); try {
            open(); go(P.CHECKS); find("Android may switch this app off"); tap("Android may switch this app off"); val no = dev.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.res("android", "button3")), 15_000); assertNotNull(no); shot("unused-none"); no!!.click(); until("it is put away") { Notify.problems(ctx).none { it.fix == Notify.Fix.UNUSED } }; assertTrue("Android could still do it", Unused.risk(ctx))
            wait { Repo.remember { it.copy(noSwitch = 29) } }; assertTrue("a newer Android is a new chance", Notify.problems(ctx).any { it.fix == Notify.Fix.UNUSED })
            Fake.skew = Instant.now().ist().toLocalDate().atTime(12, 0).atZone(IST).toEpochSecond() - Instant.now().epochSecond; wait { Repo.checkHealth() }; val day = Repo.now().ist().toLocalDate()
            fun closed(days: Long, asked: Long?) = wait { nm.cancel(Notify.HEALTH); Repo.remember { it.copy(opened = day.minusDays(days).toString(), nudged = asked?.let { a -> day.minusDays(a).toString() }) }; Unused.remind(ctx) }
            closed(44, null); Thread.sleep(800); assertNull("too early", title(Notify.HEALTH)); closed(45, null); until("the request") { title(Notify.HEALTH) == "Please open Railcomet once" }; closed(50, 5); Thread.sleep(800); assertNull("asked five days ago", title(Notify.HEALTH)); closed(60, 14); until("the second request") { title(Notify.HEALTH) == "Please open Railcomet once" }; nm.cancel(Notify.HEALTH)
        } finally { sh("cmd appops set $me AUTO_REVOKE_PERMISSIONS_IF_UNUSED default") }
    }
    @Test fun repeatedQuestionsAreAskedOnce() { keep(); Fake.lives = mapOf("12635" to Made.live()); wait { repeat(5) { Repo.live("12635") } }; assertEquals(1, Fake.asked.count { it.startsWith("/v1/live/12635") }) }
    @Test fun longSilenceFromTheServerShows() { wait { Repo.remember { it.copy(contact = Instant.now().minusSeconds(9 * 3600).toString()) } }; Fake.mode = "dead"; open(); go(P.CHECKS); see("9 hours"); shot("edge-silence") }
    /** Nobody pairs, types or scans anything: a new phone is let in by itself, a pass that has run out is renewed on the way, and a refusal is said once instead of being asked for again and again. */
    @Test fun connectsByItselfAndRenewsItsPass() {
        Fake.pass = "p1.first"; Fake.lives = mapOf("12635" to Made.live()); Join.home = Fake.url; wait { Repo.set { it.copy(server = null, token = null) } }; open(); until("the pass") { Repo.settings.value.token == "p1.first" }; assertEquals(Fake.url, Repo.settings.value.server); assertEquals("asked for once, however many screens ask at the same time", 1, Fake.joins.size)
        val sent = Fake.joins[0]; assertTrue(sent, Regex("\"phone\":\"[0-9a-f]{64}\"").containsMatchIn(sent) && "\"challenge\":\"a-question-0\"" in sent && "\"chain\":[" in sent); go(P.LINK); see("Connected", "There is nothing to set up"); not("Scan"); shot("edge-link")
        Fake.pass = "p1.second"; assertTrue(wait { Repo.forget(); Repo.live("12635") } is Ok); assertEquals("p1.second", Repo.settings.value.token); assertEquals(2, Fake.joins.size)
        Repo.rest = 60_000; Fake.closed = true; Fake.pass = "p1.third"; wait { Repo.set { it.copy(token = null) } }; repeat(4) { val r = wait { Repo.forget(); Repo.live("12635") }; assertTrue(r is No && "not let in" in r.say) }; assertEquals("a refusal is not asked for again at once", 3, Fake.joins.size); go(P.LINK); see("Not connected", "not let in"); shot("edge-link-closed")
        Fake.closed = false; tap("Try again"); until("the pass") { Repo.settings.value.token == "p1.third" }; see("Connected")
    }
    /** One button walks through everything that is missing, and the page closes by itself when nothing is left. */
    @Test fun oneButtonAsksForEverything() {
        val me = ctx.packageName; for (p in listOf("POST_NOTIFICATIONS", "ACCESS_COARSE_LOCATION", "ACCESS_FINE_LOCATION", "ACCESS_BACKGROUND_LOCATION", "RECEIVE_SMS")) sh("pm grant $me android.permission.$p"); sh("dumpsys deviceidle whitelist -$me"); sh("cmd appops set $me AUTO_REVOKE_PERMISSIONS_IF_UNUSED allow")
        try {
            wait { Repo.set { it.copy(welcomed = false) } }; open(); see("Allow all and start"); assertFalse(Need.BATTERY.have(ctx)); shot("start-some"); tap("Allow all and start"); val yes = dev.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.res("android", "button1")), 15_000); assertNotNull("Android's own question about the battery", yes); shot("start-battery"); yes!!.click()
            until("the battery answer") { Need.BATTERY.have(ctx) }; until("the page for unused apps") { ui.asking == Need.KEEP && dev.currentPackageName?.let { it.contains("settings") || it.contains("permissioncontroller") } == true }; Thread.sleep(1200); shot("start-unused"); sh("cmd appops set $me AUTO_REVOKE_PERMISSIONS_IF_UNUSED ignore"); Thread.sleep(800); dev.pressBack()
            until("the page to close by itself") { Repo.settings.value.welcomed }; calm(); shot("start-done")
            // Opened again from More, it can be left with the back key.
            main { ui.walked = false; ui.permits = true }; see("Know before your train changes"); dev.pressBack(); until("it to close") { !ui.permits }
        } finally { sh("dumpsys deviceidle whitelist -$me"); sh("cmd appops set $me AUTO_REVOKE_PERMISSIONS_IF_UNUSED default") }
    }

    // ---- Tickets and documents
    private val sms = "PNR:4512345678,TRN:12635,DOJ:05-01-27,2S,MS-MDU,DP:13:20,A KUMAR+1,D4 42,D4 43,Fare:440,SC:17.7+PG CHGS"
    private fun share(text: String) = act.startActivity(Intent(act, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text))
    @Test fun newsWhileTheAppIsOpenShowsInside() { keep(); open(); news(Made.event(Kind.CANCELLED, "12637")); until("the news inside the app") { ui.card?.train == "12637" }; see("Pandian"); shot("news-inside"); until("the notification") { notes().size == 1 }; val n = notes()[0].notification; assertEquals("it does not cover the app", android.app.Notification.GROUP_ALERT_SUMMARY, n.groupAlertBehavior); assertEquals("but stays on its own channel", Notify.URGENT, n.channelId); until("the news to leave by itself") { ui.card == null }
        dev.pressHome(); until("the app to be behind") { Notify.here == null }; news(Made.event(Kind.CANCELLED, "12637"), Made.event(Kind.CANCELLED, "22671", dates = listOf("2027-01-05"))); until("the second") { notes().size == 2 }; assertTrue("loud when the app is closed", notes().any { it.notification.groupAlertBehavior == android.app.Notification.GROUP_ALERT_ALL }); assertNull(ui.card) }
    /** The time of the first is up in the same moment the second arrives. The second must not go away with it. */
    @Test fun aNewerMessageIsNotTakenAwayWithTheOldOne() { keep(); open(); news(Made.event(Kind.CANCELLED, "12637"), Made.event(Kind.CANCELLED, "22671", dates = listOf("2027-01-05"))); until("both") { Repo.alerts.value.size == 2 }; val (one, two) = Repo.alerts.value
        main { ui.card = null; ui.toast("the first") }; Thread.sleep(1500); main { Thread.sleep(4000); ui.toast("the second") }; Thread.sleep(700); assertEquals("the second", ui.say); until("it goes by itself") { ui.say == null }
        main { ui.card = one }; Thread.sleep(3000); main { Thread.sleep(5000); ui.card = two }; Thread.sleep(700); assertEquals(two.key, ui.card?.key); until("it goes by itself") { ui.card == null } }
    @Test fun sharedMessageBecomesATicketOnce() { open(); share(sms); until("the ticket") { Repo.tickets.value.size == 1 }; val k = Repo.tickets.value[0]; assertEquals(listOf("4512345678", "12635", "2027-01-05", "MS", "MDU"), listOf(k.pnr, k.train, k.date, k.from, k.to)); main { ui.open = true }; see("D4"); shot("ticket-shared"); share(sms); told("already here"); assertEquals(1, Repo.tickets.value.size) }
    /** The app is opened for the first time by a shared message, and Android rebuilds the screen before it has finished starting. */
    @Test fun aSharedTicketSurvivesARebuiltScreen() {
        wait { Made.ALL.forEach { Repo.keepTrain(it) } }; dev.wakeUp(); sh("wm dismiss-keyguard"); val hold = kotlinx.coroutines.CompletableDeferred<Unit>(); MainActivity.holdForTests = hold
        try { scene = androidx.test.core.app.ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, sms)); scene!!.recreate(); assertEquals("nothing is read before the app is ready", 0, Repo.tickets.value.size) } finally { hold.complete(Unit); MainActivity.holdForTests = null }
        scene!!.onActivity { act = it }; until("the ticket") { Repo.tickets.value.size == 1 }; until("its page") { Nav.page.p == P.TICKET }; assertEquals("4512345678", Repo.tickets.value[0].pnr)
        // Rebuilt once more, it is not taken a second time: a ticket deleted meanwhile stays deleted.
        wait { Repo.tickets.value.forEach { Repo.drop("ticket", it.id) } }; until("no ticket") { Repo.tickets.value.isEmpty() }
        // The scenario knows its screen by the intent, and the app has emptied that one, so the screen is rebuilt directly.
        val before = act; var after: MainActivity? = null; main { before.recreate() }
        until("the rebuilt screen") { main { after = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).filterIsInstance<MainActivity>().firstOrNull { it !== before } }; after != null }
        act = after!!; Thread.sleep(2500); assertEquals(0, Repo.tickets.value.size); main { act.finish() }
    }
    @Test fun unreadableMessageOpensTheForm() { open(); share("Your booking is done, see the attachment. Thank you."); see("Still needed"); shot("ticket-form"); assertEquals(0, Repo.tickets.value.size) }
    @Test fun ticketPdfIsReadAndKeptEncrypted() {
        val f = File(ctx.cacheDir, "t.pdf"); PdfDocument().apply { val p = startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create()); val k = Paint().apply { textSize = 11f }; listOf("Electronic Reservation Slip (ERS)", "Booked From          To", "CHENNAI EGMORE (MS)          MADURAI JN (MDU)", "Start Date* 05-Jan-2027     Departure* 13:20 05-Jan-2027     Arrival* 21:10 05-Jan-2027", "PNR          Train No./Name          Class", "4512345678          12635 / VAIGAI EXPRESS          SECOND SITTING (2S)", "Quota GENERAL (GN)", "Passenger Details", "1. A KUMAR     41     M     CNF/D4/42/WINDOW SIDE     CNF/D4/42/WINDOW SIDE").forEachIndexed { i, s -> p.canvas.drawText(s, 40f, 60f + i * 24, k) }; finishPage(p); f.outputStream().use { writeTo(it) }; close() }
        val r = wait { Importer.file(ctx, Uri.fromFile(f)) }; assertTrue("$r", r is Importer.Result.Added); until("the ticket") { Repo.tickets.value.size == 1 }; val k = Repo.tickets.value[0]; assertEquals("12635", k.train); assertEquals("MS", k.from); val raw = File(ctx.filesDir, "vault/${k.pdf}").readBytes(); assertFalse("the saved file must not be a readable PDF", raw.toString(Charsets.ISO_8859_1).contains("%PDF")); assertTrue(Vault.load(ctx, k.pdf!!)!!.toString(Charsets.ISO_8859_1).startsWith("%PDF"))
        open(); main { ui.open = true }; go(P.TICKET, k.id); find("Show the original ticket"); tap("Show the original ticket"); Thread.sleep(2500); shot("ticket-pdf"); f.delete()
    }
    @Test fun damagedAndForeignFilesAreRefused() { val f = File(ctx.cacheDir, "bad.pdf").apply { writeText("%PDF-1.4 nothing here") }; val r = wait { Importer.file(ctx, Uri.fromFile(f)) }; assertTrue("$r", r is Importer.Result.Fill); f.writeBytes(ByteArray(4000) { (it * 31).toByte() }); assertTrue(wait { Importer.file(ctx, Uri.fromFile(f)) } is Importer.Result.Failed); f.delete() }
    @Test fun aLateAnswerNeverUndoesWhatYouDidToTheTicket() {
        wait { Repo.saveTicket(Made.TICKET); Repo.saveTicket(Made.TICKET.copy(id = "t2", pnr = "4512345679")) }; Fake.pnr = Pnr("12635", "Vaigai Express", Made.DAY, "MS", "MDU", "2S", true); Fake.hold = "/v1/pnr"
        val a = Repo.scope.launch { Repo.checkTicket(Made.TICKET) }; val b = Repo.scope.launch { Repo.checkTicket(Made.TICKET.copy(id = "t2", pnr = "4512345679")) }; until("both questions") { Fake.asked.count { it.startsWith("/v1/pnr") } == 2 }
        wait { Repo.drop("ticket", "t1"); Repo.saveTicket(Made.TICKET.copy(id = "t2", pnr = "4512345679", riders = listOf(Rider("C KUMAR", "50")))) }; Fake.hold = null; wait { a.join(); b.join() }
        until("the answer") { Repo.tickets.value.any { it.id == "t2" && it.chart == true } }; assertEquals("the deleted ticket stays deleted", listOf("t2"), Repo.tickets.value.map { it.id }); assertEquals("the change is kept", "C KUMAR", Repo.tickets.value.single().riders.first().name)
    }
    @Test fun pnrCheckUpdatesAndFailsPolitely() { wait { Repo.saveTicket(Made.TICKET) }; open(); main { ui.open = true }; go(P.TICKET, "t1"); see("As imported"); Fake.pnr = null; find("Check the PNR now"); tap("Check the PNR now"); see("Not accepted"); shot("ticket-pnr-failed"); find("Call 139"); Fake.pnr = Pnr("12635", "Vaigai Express", Made.DAY, "MS", "MDU", "2S", true, listOf(PnrRider("CNF", "CNF", "D5", "11"), PnrRider("CNF", "CNF", "D5", "12"))); find("Check the PNR now"); tap("Check the PNR now"); up(); see("D5", "Chart prepared"); shot("ticket-pnr") }
    private fun seat(id: String, cls: String, vararg s: String, train: String = "12637", more: (Ticket) -> Ticket = { it }) = wait { Repo.saveTicket(more(Ticket(id, "45123456" + (10 + id.length + id[0].code % 80), train, null, Made.DAY, "MS", "MDU", cls, riders = s.mapIndexed { i, x -> Rider(listOf("A KUMAR", "B DEVI", "C KUMAR")[i], "4$i", current = x, nth = i + 1) }, importedAt = Instant.now().toString()))) }
    /** Every kind of place and status, on the page the owner looks at while walking along the platform. */
    @Test fun everyBerthIsShownInItsPlace() { open(); main { ui.open = true }
        fun page(id: String, name: String, vararg say: String) { go(P.TICKET, id); see(say[0]); shot("seat-$name"); for (x in say.drop(1)) find(x); shot("seat-$name-2") }
        seat("sleeper", "SL", "CNF/S5/42/MIDDLE", "CNF/S5/43/UPPER"); page("sleeper", "sleeper", "Coach S5, berth 42", "Middle berth. Bay 6", "Where you sit", "Passengers"); find("B DEVI"); tap("B DEVI"); until("the other passenger") { Repo.tickets.value.first { it.id == "sleeper" }.me == 1 }; up(); see("Coach S5, berth 43", "Upper berth"); shot("seat-me")
        seat("side", "3A", "RAC/B2/47/SIDE LOWER"); page("side", "rac", "Coach B2, berth 47", "Side lower berth", "share it with one other passenger"); seat("queue", "SL", "RAC/12"); page("queue", "rac-queue", "RAC 12", "not a seat number"); not("Where you sit"); seat("wait", "SL", "CNF/S5/41/LB", "RAC/9", "WL/3") { it.copy(chart = false) }; page("wait", "mixed", "1 confirmed, 1 RAC, 1 waiting", "Passengers")
        seat("late", "SL", "WL/3") { it.copy(chart = true) }; page("late", "waiting", "Waiting list 3", "no berth was given"); seat("first", "1A", "CNF"); page("first", "first", "Confirmed", "come with the chart"); seat("coupe", "1A", "CNF/H1/7/LOWER"); page("coupe", "cabin", "Coach H1, berth 7", "Where you sit"); seat("two", "2A", "CNF/A1/45"); page("two", "uncertain", "Coach A1, berth 45", "built in more than one way")
        seat("chair", "CC", "CNF/C5/20/WINDOW SIDE"); page("chair", "chair", "Coach C5, seat 20", "Window seat", "Where you sit"); seat("up", "SL", "CNF/B2/17/LB") { it.copy(was = "SL") }; page("up", "moved", "Coach B2, berth 17", "Another class than booked"); seat("doubt", "SL", "CNF/S1/1/LB", "CNF/S1/2/MB") { it.copy(doubt = true, said = "PNR 4512345678 ticket cancelled. Amt 410 will be refunded.-IRCTC", saidAt = it.importedAt, saidBy = "sms") }; page("doubt", "doubt", "Is this ticket cancelled?", "The railway's last message"); up(); tap("No, it is valid"); until("the answer") { !Repo.tickets.value.first { it.id == "doubt" }.doubt } }
    @Test fun pastesWithSeveralTicketsAndTraps() { open(); share(sms + " -IRCTC\n" + sms.replace("4512345678", "4512345679").replace("DOJ:05-01-27", "DOJ:09-01-27")); until("both tickets") { Repo.tickets.value.size == 2 }; told("2 tickets"); share("IRCTC: PNR 4512345690 cancelled. Claim your refund now: http://irctc.co.in.refund-help.example.com/a"); told("does not belong to the railway"); assertEquals(2, Repo.tickets.value.size); share("PNR 4512345691 ticket cancelled. Amt 100 will be refunded within 3-4 days.-IRCTC"); told("not in Railcomet"); assertEquals(2, Repo.tickets.value.size) }
    @Test fun cancelledTicketIsShownAsCancelled() { wait { Repo.saveTicket(Made.TICKET.copy(cancelled = true)) }; open(); main { ui.open = true }; go(P.TICKET, "t1"); see("cancelled"); shot("ticket-cancelled") }
    /** Types into Android's own PIN window. A slow test phone throws typed digits away, so they go one by one, and once more if some were lost. */
    private fun pin() {
        fun asks() = dev.hasObject(androidx.test.uiautomator.By.text("Open your tickets"))
        for (turn in 1..3) {
            for (d in 1..4) { sh("input keyevent ${7 + d}"); Thread.sleep(700) }
            sh("input keyevent 66"); if (gone(12) { asks() }) return
        }
    }
    @Test fun phonePinOpensTicketsWhenThereIsNoFingerprint() { wait { Repo.saveTicket(Made.TICKET) }; sh("locksettings set-pin 1234"); try { open(); go(P.TICKETS); see("Your tickets are locked"); not("D4"); shot("tickets-locked"); tap("Unlock"); Thread.sleep(2500); shot("tickets-pin"); pin(); see("Vaigai", "Coach D4, Seat 42"); assertTrue(ui.open) } finally { sh("locksettings clear --old 1234") } }
    @Test fun databaseAndSettingsAreNotReadable() { wait { Repo.saveTicket(Made.TICKET) }; for (n in listOf("railcomet.db", "railcomet.db-wal")) { val f = ctx.getDatabasePath(n); if (f.exists() && f.length() > 0) { val s = f.readBytes().toString(Charsets.ISO_8859_1); assertFalse(n, s.startsWith("SQLite format 3") || s.contains("4512345678") || s.contains("a-made-up-password")) } }; File(ctx.applicationInfo.dataDir, "shared_prefs").listFiles().orEmpty().forEach { assertFalse(it.name, it.readText().contains("4512345678") || it.readText().contains("a-made-up-password")) } }
    /** The list of masts comes with the app. What this phone has learnt by GPS counts more. */
    @Test fun theMastListIsThereFromTheStartAndOwnFindingsWin() {
        val n = wait { Repo.mastCount() }; if (n.first > 0) assertTrue("a list for the whole state: ${n.first}", n.first > 50_000); assertEquals(0, n.second)
        val s = Repo.stations["VM"]!!; wait { Repo.learn("LTE-404-40-1234-7", s.lat, s.lon) }; assertEquals(1, wait { Repo.mastCount() }.second); val own = wait { Repo.masts(listOf("LTE-404-40-1234-7", "LTE-1-1-1-1")) }.single(); assertEquals("own", own.src); assertEquals(s.lat, own.lat, .001)
        assertFalse("backups leave the list out", wait { Repo.backup("correct horse".toCharArray()) }.isEmpty())
    }
    /** A file with as many trains as the railways' own book, read while the screens are using the list. */
    @Test fun aTimetableFileIsAddedInOneStepAndAWrongOneChangesNothing() {
        open(); val many = (0 until 540).map { Made.VAIGAI.copy(no = "${30001 + it}", name = "Own Train ${it + 1}", stops = Made.VAIGAI.stops.mapIndexed { i, s -> if (i == 0) s else s.copy(km = null) }) }; val text = kotlinx.serialization.json.Json.encodeToString(kotlinx.serialization.builtins.ListSerializer(Train.serializer()), many)
        val from = System.currentTimeMillis(); go(P.ROUTE, "MS", "MDU"); assertEquals(540, wait { Repo.addTimetable(text) }); val took = System.currentTimeMillis() - from; android.util.Log.i("RailcometTest", "540 trains took $took ms"); assertTrue("$took ms", took < 20_000)
        assertEquals("Own Train 540", Repo.tt.train("30540")!!.name); assertEquals(540, Repo.db.items().let { d -> wait { d.all("train") } }.count { it.id.startsWith("30") }); val size = Repo.tt.size
        for (bad in listOf("", "hello", "{}", "[]", "[{\"no\":\"12\",\"name\":\"x\"}]")) assertNull(bad, wait { Repo.addTimetable(bad) }); assertEquals(size, Repo.tt.size)
    }
    /** The owner's private timetable arrives by itself, works without internet, gives way to fuller lists and goes when it is taken off the server. */
    @Test fun thePrivateTimetableComesAndGoesByItself() {
        val stops = listOf(Stop("MS", null, 1200, 0.0), Stop("TPJ", 1500, 1505, 337.0), Stop("MDU", 1640, null, 493.0)); val book = listOf(Train("16009", "Printed Night Express", "EXP", "1111111", listOf("SL"), "2026-01-01", null, "tag2026:21", stops), Train("16010", "Second Printed Express", "EXP", "1111111", listOf("SL"), "2026-01-01", null, "tag2026:21", stops), Made.VAIGAI.copy(name = "Printed Vaigai", src = "tag2026:21", stops = stops)); Fake.trains = emptyList()
        try {
            open(); wait { Repo.keepTrain(Made.VAIGAI.copy(src = "railradar")) }; Fake.printed = Printed("v1", book); wait { Repo.fetchTimetable(true) }; assertEquals("Printed Night Express", Repo.tt.train("16009")!!.name); assertEquals("a fuller list stays", 7, Repo.tt.train("12635")!!.stops.size)
            // A closed phone keeps it, and it can be searched and read without internet.
            assertEquals(2, wait { Repo.db.items().all("train") }.count { "tag2026" in it.json }); Fake.mode = "dead"; go(P.TRAIN, "16009"); see("Printed Night Express", "printed timetable of 2026"); assertTrue(Repo.tt.search("printed nigt").any { it.no == "16009" }); assertTrue(Repo.tt.between("MS", "MDU", java.time.LocalDate.parse("2027-01-05")).any { it.train.no == "16010" }); go(P.SOURCES); find("Trains at a Glance 2026")
            // A server in trouble, or an answer nobody can read, changes nothing.
            for (m in listOf("dead", "down", "garbage", "key")) { Fake.mode = m; wait { Repo.fetchTimetable(true) }; assertNotNull(m, Repo.tt.train("16009")) }; Fake.mode = "ok"; Fake.printed = Printed("bad", listOf(Train("1", "x"))); wait { Repo.fetchTimetable(true) }; assertNotNull(Repo.tt.train("16009")); assertEquals("v1", Repo.memory.value.table)
            // The same edition is not sent again, and the next one replaces it as a whole.
            Fake.printed = Printed("v1", book); Fake.asked.clear(); wait { Repo.fetchTimetable(true); Repo.fetchTimetable() }; assertEquals("asked once, and not again on the same day", listOf("/v1/timetable?have=v1"), Fake.asked.filter { "timetable" in it }); Fake.printed = Printed("v2", listOf(book[0].copy(name = "Printed Again Express", src = "tag2027:21"))); wait { Repo.fetchTimetable(true) }; assertEquals("Printed Again Express", Repo.tt.train("16009")!!.name); assertNull("no longer printed", Repo.tt.train("16010")); assertEquals("Trains at a Glance 2027", Repo.source(Repo.tt.train("16009")!!).name)
            // Opening a train asks for its full list, which then stays.
            Fake.trains = listOf(book[0].copy(name = "Full Night Express", src = null, stops = stops + Stop("TEN", 1800, null, 650.0))); wait { Repo.forget() }; go(P.TRAIN, "16009"); until("the full list") { Repo.tt.train("16009")!!.stops.size == 4 }; Fake.printed = Printed(); wait { Repo.fetchTimetable(true) }; assertEquals("Full Night Express", Repo.tt.train("16009")!!.name); assertNull(Repo.memory.value.table)
        } finally { Fake.mode = "ok"; Fake.printed = Printed(); wait { Repo.fetchTimetable(true) } }
    }
    /** The page for booking messages and posts, before and after they are allowed. */
    @Test fun theAutomaticPageSaysWhatIsOn() { val me = "${ctx.packageName}/io.github.vikramma27.railcomet.trip.PostListener"; try { open(); go(P.AUTO); see("Tickets from booking SMS", "Allow notifications to be read"); find("Allow restricted settings"); go(P.MORE); find("Messages on, posts off"); sh("cmd notification allow_listener $me"); go(P.AUTO); main { ui.now = Repo.now() }; see("Change notification access", "The X app is not on this phone"); not("restricted settings"); shot("auto-on") } finally { sh("cmd notification disallow_listener $me") } }
    /** Storage made by an earlier version opens with everything in it, and new storage does not make the first moments wait for its key again and again. */
    @Test fun storageOfEarlierVersionsStillOpensAndNewStorageIsQuick() {
        val key = (Vault.look(ctx, "db") as Vault.Look.Here).key; val p = ctx.getSharedPreferences("storage", 0); val names = listOf("old-test.db", "new-test.db")
        fun busy(d: Db): Long { val from = System.currentTimeMillis(); wait { kotlinx.coroutines.coroutineScope { repeat(12) { launch(kotlinx.coroutines.Dispatchers.IO) { if (it % 3 == 0) d.items().put(Item("test", "$it", "x", it.toLong())) else d.items().count("ticket") } } } }; return System.currentTimeMillis() - from }
        try {
            System.loadLibrary("sqlcipher"); val made = Db.make(ctx, "old-test.db", key); wait { made.items().put(Item("ticket", "a", "kept", 1)) }; made.close()
            val old = wait { Db.open(ctx, "old-test.db") }; assertEquals("kept", wait { old.items().get("ticket", "a") }!!.json); assertFalse("it stays as it was made", p.getBoolean("old-test.db", false)); val slow = busy(old); old.close()
            val new = wait { Db.open(ctx, "new-test.db") }; assertTrue(p.getBoolean("new-test.db", false)); wait { new.items().put(Item("ticket", "b", "kept too", 1)) }; val quick = busy(new); new.close()
            val again = wait { Db.open(ctx, "new-test.db") }; assertEquals("kept too", wait { again.items().get("ticket", "b") }!!.json); again.close(); assertFalse("not readable", ctx.getDatabasePath("new-test.db").readBytes().toString(Charsets.ISO_8859_1).let { "SQLite format" in it || "kept too" in it })
            // The key itself used as a password must not open it.
            val wrong = Db.make(ctx, "new-test.db", key); assertTrue(runCatching { wait { wrong.items().count("ticket") } }.isFailure); runCatching { wrong.close() }; assertFalse(Db.lost); android.util.Log.i("RailcometTest", "storage: password $slow ms, key $quick ms"); assertTrue("password $slow ms, key $quick ms", quick <= slow + 25)
        } finally { Db.lost = false; names.forEach { ctx.deleteDatabase(it) }; p.edit().remove("old-test.db").remove("new-test.db").commit() }
    }
    /** Some phones' key stores do not answer for a moment, often right after starting. That must never cost the owner their tickets. */
    @Test fun aBusyKeyStoreNeverCostsTheTickets() {
        wait { Repo.saveTicket(Made.TICKET) }; until("saved") { Repo.tickets.value.size == 1 }; val real = Vault.kept; val before = ctx.getSharedPreferences("wrapped", 0).all.toString(); var asked = 0
        fun opens(): Int = wait { val d = Db.open(ctx); val n = d.items().count("ticket"); d.close(); n }
        try {
            Vault.kept = { throw java.security.ProviderException("Keystore operation failed") }; assertEquals(Vault.Look.Busy, Vault.look(ctx, "db")); assertEquals(Vault.Look.Busy, Vault.look(ctx, "a-new-one"))
            Vault.kept = { null }; assertEquals("only a missing key is final", Vault.Look.Gone, Vault.look(ctx, "db")); assertEquals("and no new one takes its place", Vault.Look.Busy, Vault.look(ctx, "a-new-one"))
            Vault.kept = { if (++asked <= 5) throw java.security.ProviderException("Keystore operation failed") else real() }; val a = opens(); assertEquals(1, a)
            asked = 0; Vault.kept = { if (++asked <= 3) null else real() }; val b = opens(); assertEquals(1, b)
        } finally { Vault.kept = real }
        assertFalse(Db.lost); assertEquals("the saved secrets are untouched", before, ctx.getSharedPreferences("wrapped", 0).all.toString())
    }
    @Test fun aDamagedFileIsPutAsideAndTheAppStarts() {
        val f = ctx.getDatabasePath("broken-test.db"); f.parentFile!!.mkdirs(); f.writeBytes(ByteArray(20_000) { (it * 7).toByte() })
        try { val n: Int = wait { val d = Db.open(ctx, "broken-test.db"); val c = d.items().count("ticket"); d.close(); c }; assertEquals(0, n); assertTrue("the owner is told", Notify.problems(ctx).any { it.title == "Saved data could not be opened" }); assertTrue("nothing is thrown away", File(f.path + ".damaged").length() == 20_000L) } finally { Db.lost = false; ctx.deleteDatabase("broken-test.db"); File(f.path + ".damaged").delete() }
    }
    /** It may happen at night. The owner must still hear of it the next morning, after the app was started again. */
    @Test fun lostDataIsSaidUntilItIsRead() {
        wait { Repo.remember { it.copy(lost = true) } }; main { Notify.lost(ctx) }; until("the notification") { title(Notify.HEALTH) == "Saved data could not be opened" }; assertTrue(big(Notify.HEALTH)!!, big(Notify.HEALTH)!!.contains("Restore your backup file"))
        open(); see("Saved data could not be opened"); go(P.CHECKS); see("Saved data could not be opened"); shot("edge-lost"); tap("I have read this"); until("it is gone") { !Repo.memory.value.lost }; until("the notification to go too") { title(Notify.HEALTH) == null }; not("Saved data could not be opened")
    }
    @Test fun backupBringsEverythingBack() { wait { Repo.saveTicket(Made.TICKET.copy(pdf = "pdf-abc")); Vault.save(ctx, "pdf-abc", "%PDF hello".toByteArray()); Repo.saveWatch(Watch("t", WatchType.TRAIN, "12635")) }; until("saved") { Repo.tickets.value.size == 1 }; val file = wait { Repo.backup("correct horse".toCharArray()) }; assertFalse(file.toString(Charsets.ISO_8859_1).contains("4512345678")); wait { Repo.db.items().clear("ticket"); Repo.db.items().clear("watch"); Vault.drop(ctx, "pdf-abc") }; assertNull(wait { Repo.restore(file, "wrong password".toCharArray()) }); assertNull(wait { Repo.restore(file.copyOf(file.size - 5), "correct horse".toCharArray()) }); assertTrue(wait { Repo.restore(file, "correct horse".toCharArray()) }!! > 0); until("the ticket") { Repo.tickets.value.any { it.pnr == "4512345678" } }; assertEquals("%PDF hello", Vault.load(ctx, "pdf-abc")!!.toString(Charsets.UTF_8)); until("the watch") { Repo.watches.value.any { it.train == "12635" } } }
    @Test fun pageStateSurvivesTheSystemClosingTheScreen() { open(); go(P.TRAIN, "12635", Made.DAY); scene!!.recreate(); scene!!.onActivity { act = it }; Thread.sleep(2500); see("Vaigai"); assertEquals(P.TRAIN, Nav.page.p) }
    @Test fun notificationsOpenTheRightPage() { keep(); news(Made.event(Kind.CANCELLED, "12637")); until("the alert") { notes().size == 1 }; open(); notes()[0].notification.contentIntent.send(null as android.content.Context?, 0, null, null, null, null, android.app.ActivityOptions.makeBasic().apply { if (android.os.Build.VERSION.SDK_INT >= 34) setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED) }.toBundle() ?: Bundle()); see("Cancelled"); tap("See the details"); see("Southern Railway") }
    @Test fun widgetShowsTheNextTrain() {
        wait { Repo.saveTicket(Made.TICKET) }; keep(); Fake.lives = mapOf("12635" to Made.live()); wait { Repo.live("12635") }; sh("appwidget grantbind --package ${ctx.packageName} --user 0"); open(); val m = android.appwidget.AppWidgetManager.getInstance(ctx); val h = android.appwidget.AppWidgetHost(ctx, 77); val id = h.allocateAppWidgetId(); val c = android.content.ComponentName(ctx, "io.github.vikramma27.railcomet.widget.NextTrainReceiver")
        try { assertTrue("the widget could not be placed", m.bindAppWidgetIdIfAllowed(id, c, Bundle().apply { putInt("appWidgetMinWidth", 340); putInt("appWidgetMaxWidth", 340); putInt("appWidgetMinHeight", 150); putInt("appWidgetMaxHeight", 150) })); main { h.startListening(); val d = act.resources.displayMetrics.density; act.addContentView(h.createView(act, id, m.getAppWidgetInfo(id)), android.widget.FrameLayout.LayoutParams((350 * d).toInt(), (160 * d).toInt(), android.view.Gravity.CENTER)) }; see("Vaigai Express, 12635"); Thread.sleep(800); shot("widget") } finally { main { h.stopListening() }; h.deleteAppWidgetId(id) }
    }
}
