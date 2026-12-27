package io.github.vikramma27.railcomet

import android.app.AlarmManager
import io.github.vikramma27.railcomet.alerts.Notify
import io.github.vikramma27.railcomet.data.*
import io.github.vikramma27.railcomet.trip.Journeys
import io.github.vikramma27.railcomet.ui.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import railcomet.core.*
import java.time.LocalDate

/** Run by the script one at a time, because the phone is changed or restarted in between. */
class DeniedTest : Phone() {
    /** Notifications and location were refused in the script before this. */
    @Test fun refusalsAreExplained() { assumeTrue(!Notify.allowed(ctx)); wait { Repo.saveTicket(Made.TICKET) }; open(); shot("denied-home"); go(P.CHECKS); see("Notifications are off"); shot("denied-checks"); go(P.ALARM, "12635", Made.DAY, "MDU"); see("Notifications are off"); go(P.NEARBY); see("needs your location"); shot("denied-nearby"); go(P.ALERTS); shot("denied-alerts"); wait { Repo.saveTicket(Made.TICKET.copy(id = "n9", pnr = "4512345699", train = "12637", date = "2027-01-05", cls = "SL")) }; go(P.PLAN, "n9"); see("Be there by"); find("Use my location"); shot("denied-plan"); go(P.IRCTC); see("Sign in at IRCTC"); find("Or find them in my messages"); go(P.AUTO); see("Allow SMS"); find("Open App info"); shot("denied-auto"); wait { io.github.vikramma27.railcomet.trip.Importer.text("PNR:4512345680,TRN:12635,DOJ:05-01-27,2S,MS-MDU,DP:13:20,A KUMAR+0,D4 43,Fare:220", "share") }; until("a shared message works without SMS access") { Repo.tickets.value.any { it.pnr == "4512345680" } } }
}
class BeforeRestart : Phone() {
    @Test fun leaveAJourneyRunning() { open(); wait { Made.ALL.forEach { Repo.keepTrain(it) }; Repo.saveWatch(Watch("t", WatchType.TRAIN, "12635")); val t = Journeys.save("12635", LocalDate.parse(Made.DAY), "MS", "MDU", AlarmPlan("MDU"), "D4")!!; Repo.saveTrip(t.copy(tracking = true, lastAt = Repo.now().toString())); Repo.saveTicket(Made.TICKET); Repo.set { it.copy(ahead = true) }; Repo.saveTicket(Made.TICKET.copy(id = "t2", pnr = "4512345679", train = "12637", date = "2027-01-07", cls = "SL")) }; until("the next reminder") { io.github.vikramma27.railcomet.trip.Planner.planned != null }; until("saved") { Repo.trips.value.any { it.tracking } }; Thread.sleep(4000); assertTrue("still being followed when the phone goes off", Repo.trips.value.single().tracking); assertNotNull(ctx.getSystemService(AlarmManager::class.java).nextAlarmClock)
        // A special train that nobody has looked at yet.
        if (Repo.alerts.value.none { it.train == "06041" }) { wait { Repo.saveWatch(Watch("w-special", WatchType.SPECIALS)); Repo.post("Special Trains between Chennai Egmore and Madurai for Pongal!\n\nTrain No. 06041\nChennai Egmore - Madurai\n12 January 2027", Repo.now()) }; until("the special train") { wait { Repo.callings() }.any { it.rung > 0 } } }; Thread.sleep(1500) }
}
/** The alarm rang while the phone was still locked after a restart. Now it is unlocked. */
class AfterLockedRing {
    private val ctx = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
    @Test fun theJourneyKnowsThatItRang() { kotlinx.coroutines.runBlocking { Repo.ready.await() }; val end = System.currentTimeMillis() + 40_000; while (Repo.trips.value.singleOrNull()?.rang != true && System.currentTimeMillis() < end) Thread.sleep(500); assertTrue("noted as soon as it could be", Repo.trips.value.single().rang); io.github.vikramma27.railcomet.trip.RingService.stop(ctx) }
}
/** Android lets an app turn one of its own channels down, but never up again, so this comes last. */
class MutedTest : Phone() {
    @Test fun aMutedKindOfAlertIsSaid() { nm.createNotificationChannel(android.app.NotificationChannel(Notify.LATE, nm.getNotificationChannel(Notify.LATE).name, android.app.NotificationManager.IMPORTANCE_NONE)); assertEquals(Notify.LATE, Notify.muted(ctx)); val p = Notify.problems(ctx).single { it.fix == Notify.Fix.CHANNEL }; assertTrue(p.title, "muted" in p.title); assertFalse("less grave than a muted alarm", p.grave)
        nm.createNotificationChannel(android.app.NotificationChannel(Notify.NEWS, nm.getNotificationChannel(Notify.NEWS).name, android.app.NotificationManager.IMPORTANCE_DEFAULT)); assertEquals(Notify.NEWS, Notify.dulled(ctx)); assertEquals("New special trains come quietly", Notify.problems(ctx).single { it.fix == Notify.Fix.DULL }.title); open(false); go(P.CHECKS); find("is muted"); shot("odd-muted") }
}
/** Leaves the app the way it lies on a phone: connected, watching its routes, and closed. The script then does the rest from outside. */
class BeforeClosed : Phone() {
    @Test fun leaveItConnectedAndClosed() { wait { Repo.saveWatch(Watch("w-up", WatchType.ROUTE, from = "MDU", to = "MS")); Repo.saveWatch(Watch("w-special", WatchType.SPECIALS)); Repo.set { it.copy(server = "http://127.0.0.1:8099", token = "a-made-up-password-for-tests") }; Repo.remember { Memory(fresh = false, cursor = "0", contact = java.time.Instant.now().toString(), newsAt = java.time.Instant.now().toString()) } } }
}
class AfterRestart {
    private val ctx = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
    /** Nobody opened the app after the restart, so what is found here was put back by the app itself. */
    @Test fun everythingIsBack() { kotlinx.coroutines.runBlocking { Repo.ready.await() }; assertTrue("the watch is kept", Repo.watches.value.any { it.train == "12635" }); assertEquals("the ticket opens", "4512345678", Repo.tickets.value.first { it.id == "t1" }.pnr); val t = Repo.trips.value.single(); assertFalse("the owner is asked before GPS starts again", t.tracking); assertNotNull("the alarm is set again", ctx.getSystemService(AlarmManager::class.java).nextAlarmClock)
        val l = kotlinx.coroutines.runBlocking { Repo.callings() }; assertFalse("still not seen", l.single().seen); kotlinx.coroutines.runBlocking { io.github.vikramma27.railcomet.alerts.Specials.seen(ctx, l.single().keys.first()) } }
}
