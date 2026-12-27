package io.github.vikramma27.railcomet

import android.app.AlarmManager
import android.database.sqlite.SQLiteFullException
import io.github.vikramma27.railcomet.alerts.Notify
import io.github.vikramma27.railcomet.data.*
import io.github.vikramma27.railcomet.trip.*
import io.github.vikramma27.railcomet.ui.*
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Test
import railcomet.core.*
import java.time.Instant
import java.time.LocalDate

/** The rarer cases: two journeys on one train, a night train boarded after midnight, a full or silent phone, notices that come early, late or in heaps. */
class OddTest : Phone() {
    private val week = "2027-01-11"
    private fun news(vararg e: RailEvent) { Fake.events = e.toList(); wait { Repo.lookAgain(); Repo.sync() } }
    private fun keep() = wait { Made.ALL.forEach { Repo.keepTrain(it) } }
    private fun alarm(no: String = "12635", day: String = Made.DAY, from: String = "MS", to: String = "MDU", coach: String? = null) = wait { Journeys.save(no, LocalDate.parse(day), from, to, AlarmPlan(to), coach) }!!
    private fun noWatch() { wait { Repo.db.items().clear("watch") }; until("no watch") { Repo.watches.value.isEmpty() } }
    private fun word(id: Int) = title(id).orEmpty() + " " + big(id).orEmpty()

    // ---- One train, two journeys
    @Test fun twoJourneysOnOneTrainStayApart() {
        keep(); val a = alarm(coach = "D4"); val b = alarm(day = week, coach = "D9"); wait { Repo.saveTicket(Made.TICKET); Repo.saveTicket(Made.TICKET.copy(id = "t2", pnr = "4512345699", date = week, riders = listOf(Rider("A KUMAR", "41", "CNF", "CNF", "D9", "11")))) }; until("both tickets") { Repo.tickets.value.size == 2 }
        assertEquals("D4", mineCoach("12635", Made.DAY)); assertEquals("D9", mineCoach("12635", week)); Fake.rakes = mapOf("12635" to Rake("12635", listOf("ENG", "D4", "D5", "D9")))
        open(); go(P.ALARM, "12635", week); see("11 Jan 2027"); shot("odd-alarm-second"); go(P.ALARM, "12635", Made.DAY); see("4 Jan 2027")
        // What the notification and the clock on the lock screen open.
        wait { withMain { ui.follow("alarm:${b.id}") } }; calm(); assertEquals(week, Nav.page.b); see("11 Jan 2027"); go(P.PLATFORM, "MS", "12635", week); see("D9", "Your coach"); shot("odd-coach-second")
        wait { Repo.saveTrip(a.copy(tracking = true)); Journeys.end(ctx, b.id) }; until("one left") { Repo.trips.value.size == 1 }; assertTrue("ending one journey leaves the other alone", Repo.trips.value.single().let { it.id == a.id && it.tracking })
    }
    private suspend fun withMain(f: suspend () -> Unit) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { f() }
    @Test fun deletingATicketAsksAboutItsAlarm() {
        keep(); wait { Repo.saveTicket(Made.TICKET) }; alarm(); open(); main { ui.open = true }; go(P.TICKET, "t1"); find("Delete this ticket"); tap("Delete this ticket"); see("Delete the ticket and its alarm", "Delete only the ticket"); shot("odd-delete"); tap("Delete the ticket and its alarm"); until("both gone") { Repo.tickets.value.isEmpty() && Repo.trips.value.isEmpty() }
    }
    @Test fun theDayOfBoardingIsShownWhenANightTrainIsJoinedAfterMidnight() { keep(); open(); go(P.ALARM, "12637", Made.DAY, "MDU"); see("4 Jan 2027, 21:40"); alarm("12637", from = "VM"); see("5 Jan 2027, 00:10"); shot("odd-after-midnight") }
    /** The printed book leaves out small stations, and a train that runs for two days may have left the day before. */
    @Test fun theRunIsNeverGuessed() {
        val long = Train("22999", "Two Day Express", "SF", "1111111", stops = listOf(Stop("CAPE", null, 300, 0.0), Stop("MDU", 600, 605, 240.0), Stop("MS", 1500, 1510, 730.0), Stop("BZA", 1900, null, 1160.0))); wait { Repo.keepTrain(long.copy(stops = long.stops.filter { it.c != "MS" })) }; val day = LocalDate.parse("2027-01-06")
        assertNull("either day is possible", Repo.starts("22999", "MS", day)); assertEquals("the time on the ticket fits one day only", LocalDate.parse("2027-01-05"), Repo.starts("22999", "MS", day, "01:10")); assertEquals(day, Repo.starts("22999", "MDU", day))
        val k = Made.TICKET.copy(id = "t9", pnr = "4512345611", train = "22999", trainName = null, date = "2027-01-06", from = "MS", to = "BZA", dep = null); assertEquals("while it is not certain, both runs are looked out for", setOf("2027-01-05", "2027-01-06"), wait { Repo.saveTicket(k); Repo.tickets.value }.let { Repo.watched().mapNotNull { it.on } }.toSet())
        Fake.trains = Made.ALL + long; wait { Repo.forget() }; open(); main { wake(ui, k) }; until("the alarm page") { Nav.page.p == P.ALARM }; assertEquals("the full list says it left the day before", "2027-01-05", Nav.page.b); see("6 Jan 2027, 01:10"); shot("odd-two-days")
    }
    @Test fun anAlarmThatCouldNeverRingIsRefused() {
        val short = Made.VAIGAI.copy(stops = Made.VAIGAI.stops.filter { it.c != "DG" }); wait { Repo.keepTrain(short) }; Fake.trains = listOf(short); assertNull(wait { Journeys.save("12635", LocalDate.parse(Made.DAY), "MS", "DG", AlarmPlan("DG"), null) }); assertTrue(Repo.trips.value.isEmpty())
        open(false); go(P.ALARM, "12635", Made.DAY, "DG"); see("does not name Dindigul"); not("follow it"); shot("odd-no-stop")
    }

    // ---- Notices for the owner's own journeys
    @Test fun theTrainOfATicketIsWatchedByItself() {
        noWatch(); keep(); val gone = Made.event(Kind.CANCELLED, "22671", dates = listOf("2027-01-05")); news(gone, Made.event(Kind.CANCELLED, "22671", "other", dates = listOf("2027-01-08"))); Thread.sleep(800); assertEquals("nobody travels", 0, notes().size)
        // The ticket comes after the notice, and the notice still counts. The other day is none of the owner's business.
        wait { Repo.saveTicket(Made.TICKET.copy(train = "22671", trainName = "Madurai Tejas Express", date = "2027-01-05")) }; until("the alert") { notes().size == 1 }; assertEquals(listOf("2027-01-05"), Repo.alerts.value.single().dates); assertEquals("2027-01-05", Repo.watched().single().on)
    }
    @Test fun theAlarmPageSaysWhenTheTrainDoesNotRunOrStopsShort() {
        keep(); alarm(); alarm("12637"); news(Made.event(Kind.CANCELLED, "12635"), Made.event(Kind.PARTLY, "12637", from = "TPJ", to = "MDU")); until("both") { Repo.alerts.value.size == 2 }; open(); go(P.ALARM, "12635", Made.DAY); see("This train is cancelled on this day"); shot("odd-alarm-cancelled"); go(P.ALARM, "12637", Made.DAY); see("no longer reaches Madurai"); shot("odd-alarm-short")
    }
    @Test fun changesOfTheTicketReachTheAlarm() {
        keep(); wait { Repo.saveTicket(Made.TICKET) }; val t = alarm(); wait { Repo.changeTicket("t1") { it.copy(to = "DG") } }; until("the word about it") { nm.activeNotifications.any { word(it.id).contains("Your ticket has changed") } }
        wait { Repo.changeTicket("t1") { it.copy(cancelled = true) } }; until("the word about the cancellation") { nm.activeNotifications.any { word(it.id).contains("was cancelled") } }; assertTrue("only its owner switches an alarm off", Repo.trips.value.single().on); open(); go(P.ALARM, "12635", Made.DAY); see("Your ticket for this journey was cancelled"); shot("odd-ticket-cancelled"); tap("Switch this alarm off"); told("The alarm is off"); until("no alarm") { Repo.trips.value.isEmpty() }
        wait { Journeys.end(ctx, t.id) }; until("the word to go with the alarm") { nm.activeNotifications.none { word(it.id).contains("was cancelled") } }
    }
    /** A cyclone: more trains than can be asked about at once. */
    @Test fun aHeapOfUnknownTrainsLosesNone() {
        val many = (10..34).map { k -> Train("166$k", "Madurai Express $k", "EXP", "1111111", stops = listOf(Stop("MS", null, 1200 + k, 0.0), Stop("MDU", 1700, null, 493.0))) }; Fake.trains = Made.ALL + many; news(*many.map { Made.event(Kind.CANCELLED, it.no, name = it.name) }.toTypedArray())
        repeat(4) { if (Repo.alerts.value.size < 25) wait { Repo.sync() } }; until("all twenty-five") { Repo.alerts.value.size == 25 }; assertTrue("each was asked about once", many.all { x -> Fake.asked.count { it.startsWith("/v1/schedule/${x.no}") } <= 2 })
    }
    @Test fun aNumberNobodyKnowsIsSaidAndNotAskedForAllDay() {
        wait { Repo.saveWatch(Watch("t", WatchType.TRAIN, "16752")); Repo.checkWatched() }; until("it is noted") { "16752" in Repo.memory.value.unknown }; val n = Fake.asked.count { "16752" in it }; wait { Repo.forget(); Repo.checkWatched() }; assertEquals("not again today", n, Fake.asked.count { "16752" in it })
        open(false); go(P.CHECKS); find("No service knows train 16752"); shot("odd-unknown"); go(P.TRAIN, "16752"); see("Its number may have changed", "Search by its stations"); shot("odd-unknown-train"); Fake.trains = Made.ALL + Made.VAIGAI.copy(no = "16752", name = "New Express"); wait { Repo.forget(); Repo.schedule("16752") }; until("known again") { "16752" !in Repo.memory.value.unknown }
    }
    @Test fun aRumourStrikesNoStopOut() {
        keep(); news(Made.event(Kind.PARTLY, "12637", from = "TPJ", to = "MDU", src = Source("tnri-x", "Tamil Nadu Railway Info on X", Label.UNCONFIRMED))); until("the alert") { Repo.alerts.value.size == 1 }; open(); go(P.TRAIN, "12637", Made.DAY); not("No longer served today"); go(P.ALARM, "12637", Made.DAY, "MDU"); not("no longer reaches")
    }
    /** Six went out one by one. When all six run again, one notification says so and the old ones are gone. */
    @Test fun goodNewsClearsTheOldOnes() {
        val six = (1..6).map { k -> Train("1660$k", "Coast Express $k", "EXP", "1111111", stops = listOf(Stop("MS", null, 1200 + k, 0.0), Stop("MDU", 1700, null, 493.0))) }; wait { six.forEach { Repo.keepTrain(it) } }; val off = six.map { Made.event(Kind.CANCELLED, it.no, ago = 900) }
        news(*off.take(3).toTypedArray()); until("three") { notes().size == 3 }; news(*off.toTypedArray()); until("six") { notes().size == 6 }; news(*(off + six.map { Made.event(Kind.RESTORED, it.no, ago = 30) }).toTypedArray()); until("one for all") { notes().size == 1 }; assertEquals(Notify.SUMMARY, notes()[0].id); assertTrue(word(Notify.SUMMARY), word(Notify.SUMMARY).contains("again")); assertTrue(Repo.alerts.value.all { it.state == AlertState.RESTORED })
    }
    /** Cancelled on two days, then running again on one of them: the other day stays cancelled, also on the lock screen. */
    @Test fun oneDayComesBackAndTheOtherStaysCancelled() {
        keep(); val both = Made.event(Kind.CANCELLED, "12637", dates = listOf(Made.DAY, "2027-01-05"), ago = 900); news(both); until("the alert") { notes().size == 1 }; val id = notes()[0].id; news(both, Made.event(Kind.RESTORED, "12637", dates = listOf(Made.DAY), ago = 30)); until("two alerts") { Repo.alerts.value.size == 2 }
        val still = Repo.alerts.value.single { it.state != AlertState.RESTORED }; assertEquals(listOf("2027-01-05"), still.dates); until("the words on the lock screen") { !word(id).contains("4 Jan") }
    }
    @Test fun aLinkToAnAlertThatIsGoneSaysSo() { open(false); wait { withMain { ui.follow("alert:nothing-here") } }; see("This alert has been removed") }

    // ---- A phone in trouble
    @Test fun aFullPhoneStillRingsAndSaysWhy() {
        keep(); val t = alarm(); open(false); Repo.disk = { throw SQLiteFullException("database or disk is full (code 13 SQLITE_FULL)") }
        try {
            RingService.start(ctx, t.id); until("the alarm rings although nothing can be noted") { RingService.ringing.value?.trip == t.id }; Thread.sleep(1500); assertNotNull(RingService.ringing.value); RingService.stop(ctx); until("silence") { RingService.ringing.value == null }
            main { ui.run { Repo.saveTicket(Made.TICKET) } }; told("storage is full"); go(P.CHECKS); find("The phone's storage is full"); shot("odd-full"); act.startActivity(android.content.Intent(act, MainActivity::class.java).setAction(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, "PNR:4512345678,TRN:12635,DOJ:05-01-27,2S,MS-MDU,DP:13:20,A KUMAR+0,D4 42,Fare:220")); told("storage is full"); assertTrue(Repo.tickets.value.isEmpty())
        } finally { Repo.disk = {} }
        wait { Repo.saveTicket(Made.TICKET) }; assertFalse("over with the first thing that is saved", Repo.full.value)
    }
    @Test fun totalSilenceIsSaidBeforeTheAlarmIsNeeded() {
        keep(); alarm(); assertFalse(Notify.silenced(ctx)); sh("cmd notification set_dnd none"); try { until("total silence") { Notify.silenced(ctx) }; assertTrue(Notify.problems(ctx).any { it.fix == Notify.Fix.SILENCE && it.grave }); open(false); go(P.ALARM, "12635", Made.DAY); find("Do Not Disturb silences alarms"); shot("odd-silence"); sh("cmd notification set_dnd alarms"); until("alarms are let through") { !Notify.silenced(ctx) } } finally { sh("cmd notification set_dnd off") }
    }
    @Test fun aWrongDateIsNotCalledNoConnection() {
        val e = javax.net.ssl.SSLHandshakeException("Chain validation failed").apply { initCause(java.security.cert.CertificateException("x", java.security.cert.CertificateNotYetValidException("not before"))) }; val r = Server.lost(e); assertEquals("clock", r.kind); assertTrue(r.say, r.say.contains("date on this phone is wrong")); assertEquals("offline", Server.lost(java.net.UnknownHostException("x")).kind)
    }
    @Test fun theServersOwnLimitIsSaidAsOne() { open(); Fake.mode = "limit"; wait { Repo.forget() }; main { Seen.clear() }; go(P.PLATFORM, "CBE"); see("free allowance"); shot("odd-limit"); Fake.mode = "ok" }

    // ---- The alarm
    @Test fun anEarlyAlarmCanBePutOff() {
        keep(); val t = alarm(); open(false); RingService.start(ctx, t.id); until("the alarm") { RingService.ringing.value?.later != null }; until("it is noted") { Repo.trips.value.single().rang }; calm(); val n = RingService.ringing.value!!.later!!; see("Stop the alarm"); shot("odd-later"); tap("Ring again in $n minutes"); until("silence") { RingService.ringing.value == null }
        until("set once more") { Repo.trips.value.single().let { !it.rang && it.hold != null } }; assertTrue(instant(Repo.trips.value.single().hold)!!.isAfter(Repo.now().plusSeconds((n - 2) * 60L))); assertNotNull(ctx.getSystemService(AlarmManager::class.java).nextAlarmClock)
    }
    /** What the phone may know before it is unlocked: a time and a number, nothing about the journey. */
    @Test fun theEarlyListNamesNothing() {
        keep(); val t = alarm(); until("written down") { Early.times(ctx).isNotEmpty() }; val f = java.io.File(ctx.createDeviceProtectedStorageContext().dataDir, "shared_prefs/early.xml"); until("saved") { f.exists() }; val s = f.readText(); for (w in listOf("12635", "MDU", "Madurai", Made.DAY)) assertFalse(w, s.contains(w)); assertEquals(ctx.getSystemService(AlarmManager::class.java).nextAlarmClock.triggerTime.toDouble(), Early.times(ctx).values.single().toDouble(), 1500.0)
        wait { Journeys.end(ctx, t.id) }; until("gone with the journey") { Early.times(ctx).isEmpty() }
    }

    // ---- Messages and the backup
    private val sms = "PNR:4512345678,TRN:12635,DOJ:05-01-27,2S,MS-MDU,DP:13:20,A KUMAR+0,D4 42,Fare:220"
    @Test fun aBookingAndItsCancellationInTheSameSecond() {
        val jobs = listOf(sms, "PNR 4512345678 ticket cancelled. Amt 180 will be refunded within 3-4 days.-IRCTC").map { s -> Thread.sleep(30); Repo.scope.launch { Auto.ticket(s) } }; wait { jobs.forEach { it.join() } }; until("one cancelled ticket") { Repo.tickets.value.singleOrNull()?.cancelled == true }
        wait { (1..6).map { i -> Repo.scope.launch { Importer.text(sms.replace("4512345678", "4512345679").replace("D4 42", "D4 4$i"), "share") } }.forEach { it.join() } }; until("six copies make one ticket") { Repo.tickets.value.count { it.pnr == "4512345679" } == 1 }; Thread.sleep(500); assertEquals(2, Repo.tickets.value.size)
    }
    @Test fun aRailwayMessageWithAPartMissingIsKeptAndAPrivateOneIsNot() {
        val part = "PNR:4512345677,TRN:12635,DOJ:05-01-27,2S,A KUMAR+0,D4 42,Fare:220"; wait { Auto.ticket(part, true) }; assertTrue("a friend's half message is no ticket", Repo.tickets.value.isEmpty()); wait { Auto.ticket(part) }; until("the ticket") { Repo.tickets.value.size == 1 }; val k = Repo.tickets.value.single(); assertFalse(k.complete); assertEquals("2027-01-05", k.date); open(); main { ui.open = true }; go(P.TICKET, k.id); see("Some details are missing"); shot("odd-part-missing")
    }
    /** The file may be a week old. What the phone has learnt since then stays. */
    @Test fun anOldBackupUndoesNothing() {
        keep(); wait { Repo.saveTicket(Made.TICKET.copy(riders = listOf(Rider("A KUMAR", "41", "WL/5", "WL/5"), Rider("B KUMAR", "38", "WL/6", "WL/6")))) }; val t = alarm(); wait { Repo.saveTrip(t.copy(tracking = true)) }; val file = wait { Repo.backup("correct horse".toCharArray()) }
        wait { Repo.changeTicket("t1") { Made.TICKET.copy(chart = true, checkedAt = Instant.now().toString(), checkedBy = "RailRadar") }; Repo.db.items().clear("trip"); Repo.dropTrip(t.id) }; until("no journey") { Repo.trips.value.isEmpty() }; assertTrue(wait { Repo.restore(file, "correct horse".toCharArray()) }!! > 0)
        until("the journey is back") { Repo.trips.value.size == 1 }; assertFalse("nobody is followed without being asked", Repo.trips.value.single().tracking); until("its alarm") { ctx.getSystemService(AlarmManager::class.java).nextAlarmClock != null }; val k = Repo.tickets.value.single(); assertEquals("the chart is not undone", "D4", k.seat?.coach); assertEquals(true, k.chart)
    }
}
