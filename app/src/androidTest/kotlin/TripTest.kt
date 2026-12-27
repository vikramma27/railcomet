package io.github.vikramma27.railcomet

import android.app.Notification
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.SystemClock
import io.github.vikramma27.railcomet.alerts.Notify
import io.github.vikramma27.railcomet.data.*
import io.github.vikramma27.railcomet.trip.*
import io.github.vikramma27.railcomet.ui.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import railcomet.core.*

/** The wake-up alarm and tracking, with GPS on, lost and wrong, mobile data off, and the phone silent or asleep. */
class TripTest : Phone() {
    private val lm get() = ctx.getSystemService(LocationManager::class.java); private val am get() = ctx.getSystemService(AudioManager::class.java)
    @Before fun gps() { sh("appops set ${ctx.packageName} android:mock_location allow"); runCatching { lm.removeTestProvider("gps") }; lm.addTestProvider("gps", false, false, false, false, true, true, true, 1, 1); lm.setTestProviderEnabled("gps", true) }
    @After fun noGps() { runCatching { lm.removeTestProvider("gps") }; sh("cmd notification set_dnd off"); sh("cmd connectivity airplane-mode disable"); dev.wakeUp() }
    private fun here(lat: Double, lon: Double, speed: Float = 25f, acc: Float = 8f) = lm.setTestProviderLocation("gps", Location("gps").apply { latitude = lat; longitude = lon; accuracy = acc; this.speed = speed; time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos() })
    private fun near(code: String, f: Double = 0.0, to: String = code) { val a = Repo.stations[code]!!; val b = Repo.stations[to]!!; here(a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f) }
    /** Keeps sending a position until the service, which may still be starting, has heard one. */
    private fun fix(code: String) = until("GPS", 40) { near(code); Thread.sleep(700); Journeys.now.value?.where?.guide == Guide.GPS }
    /** Rides to a point. A real train cannot jump, so the app wants to hear the new place several times before it believes it. */
    private fun ride(left: Double) { val r = Repo.route(Repo.tt.train("12635")!!)!!; val km = r.km("MDU")!! - left; val at = r.at(km); until("the train $left km before Madurai", 70) { here(at[0], at[1]); Thread.sleep(1100); val w = Journeys.now.value?.where; w != null && w.guide == Guide.GPS && Math.abs(w.km - km) < 6 } }
    /** A trip whose timetable puts the train [left] minutes before Madurai right now. */
    private fun trip(left: Int, km: Double = 30.0, min: Int = 25): Trip { wait { Made.ALL.forEach { Repo.keepTrain(it) } }; val now = Repo.now().ist().let { it.hour * 60 + it.minute }; val shift = now + left - 1270; wait { Repo.keepTrain(Made.VAIGAI.copy(stops = Made.VAIGAI.stops.map { it.copy(a = it.a?.plus(shift), d = it.d?.plus(shift)) })) }; return wait { Journeys.save("12635", java.time.LocalDate.parse(Made.DAY), "MS", "MDU", AlarmPlan("MDU", km, min, true), "D4") }!! }
    private fun sounding() = am.activePlaybackConfigurations.any { it.audioAttributes.usage == AudioAttributes.USAGE_ALARM }

    @Test fun ringsFromTheTimetableWithSilentModeNoDataAndAnotherAppOpen() {
        am.setStreamVolume(AudioManager.STREAM_ALARM, 1, 0); sh("cmd notification set_dnd priority"); sh("cmd connectivity airplane-mode enable"); open(false); val t = trip(20); dev.pressHome(); until("the alarm", 60) { RingService.ringing.value != null }
        until("the sound", 10) { sounding() }; val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM); assertTrue("loud enough", am.getStreamVolume(AudioManager.STREAM_ALARM) >= max * 6 / 10); until("the notice") { nm.activeNotifications.any { it.id == Notify.ALARM_ID } }; val n = nm.activeNotifications.first { it.id == Notify.ALARM_ID }.notification; assertNotNull(n.fullScreenIntent); assertEquals(Notify.ALARM, n.channelId);
        val button = dev.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.text(java.util.regex.Pattern.compile("stop the alarm", java.util.regex.Pattern.CASE_INSENSITIVE))), 15_000); shot("alarm-over-other-app"); assertNotNull("a Stop button over the other app", button); until("marked") { Repo.trips.value.first { it.id == t.id }.rang }; button!!.click(); until("silence") { RingService.ringing.value == null && !sounding() }; assertEquals("the old volume is back", 1, am.getStreamVolume(AudioManager.STREAM_ALARM))
    }
    @Test fun ringsInDeepSleepAndLightsTheScreen() { open(false); trip(20); dev.sleep(); sh("dumpsys battery unplug"); sh("dumpsys deviceidle force-idle deep"); try { until("the alarm", 70) { RingService.ringing.value != null }; until("the screen", 15) { dev.isScreenOn }; Thread.sleep(3500); shot("alarm-locked"); see("Wake up", "Stop the alarm"); tap("Stop the alarm"); until("silence") { RingService.ringing.value == null } } finally { sh("dumpsys deviceidle unforce"); sh("dumpsys battery reset") } }
    @Test fun gpsGuidesAndRingsAtTheDistance() {
        val t = trip(120, km = 30.0); open(false); main { act.track(t) }; until("tracking") { Repo.trips.value.any { it.tracking } }; fix("TPJ"); go(P.ALARM, "12635", Made.DAY, "MDU"); see("GPS is guiding the alarm"); shot("trip-gps"); assertNull(RingService.ringing.value); go(P.SPEED, "12635"); see("90"); shot("trip-speed")
        ride(60.0); assertNull("60 km away is too early", RingService.ringing.value); ride(28.0); until("the alarm") { RingService.ringing.value != null }; calm(); see("Wake up", "Madurai"); shot("alarm-gps"); RingService.stop(ctx)
    }
    @Test fun farAwayFixesAreIgnoredAndTheWrongLineIsSaid() { val t = trip(200); open(false); main { act.track(t) }; fix("TPJ"); val km = Journeys.now.value!!.where.km; repeat(6) { near("CBE"); Thread.sleep(700) }; assertEquals("one jump across the state must not move the train", km, Journeys.now.value!!.where.km, 40.0); go(P.ALARM, "12635", Made.DAY, "MDU"); shot("trip-off-route"); assertNull(RingService.ringing.value) }
    @Test fun mastsTakeOverInATunnelAndTheTimetableAfterThat() {
        val t = trip(200); open(false); main { act.track(t) }; fix("VM"); repeat(3) { near("VM"); Thread.sleep(1200) }; val known = wait { Repo.mastCount() }.second; Fake.skew = 200; wait { Repo.checkHealth() }
        // Far from the stop the app looks only once a minute, to save the battery.
        if (known > 0) until("the masts", 100) { Journeys.now.value?.where?.guide == Guide.TOWER } else until("the timetable", 100) { Journeys.now.value?.where?.guide != Guide.GPS }; go(P.ALARM, "12635", Made.DAY, "MDU"); shot("trip-no-gps"); android.util.Log.i("RailcometTest", "masts learnt: $known"); wait { Repo.set { it.copy(towers = false) } }; Fake.skew = 1500; wait { Repo.checkHealth() }; until("the timetable", 100) { Journeys.now.value?.where?.guide == Guide.TIMETABLE }; calm(); see("rings early"); shot("trip-timetable")
    }
    @Test fun lostSignalNearTheStopRingsEarly() { val t = trip(45, km = 30.0, min = 25); open(false); main { act.track(t) }; Thread.sleep(3000); val early = Journeys.backstop(t, Repo.now()); assertNotNull(early); assertTrue("without any signal it rings before the chosen 25 minutes", early!!.isBefore(Repo.now().plusSeconds((45 - 25) * 60L))) }
    @Test fun aLateTrainMovesTheAlarm() { val t = trip(200); val before = Journeys.backstop(t, Repo.now())!!; Fake.lives = mapOf("12635" to Made.live(delay = 60)); wait { Repo.forget(); Repo.live("12635") }; until("the delay") { Repo.trips.value.first().delay == 60 }; val after = Journeys.backstop(Repo.trips.value.first(), Repo.now())!!; val moved = (after.epochSecond - before.epochSecond) / 60; assertTrue("later, but not by all of an hour that may be made up on the way: $moved", moved in 10..60) }
    @Test fun anotherStationChosenOnTheWayIsUsedAtOnce() {
        val t = trip(200); open(false); main { act.track(t) }; fix("TPJ"); main { act.track(t) }; Thread.sleep(2500); assertEquals("started twice, GPS is still known", Guide.GPS, Journeys.now.value?.where?.guide)
        wait { Journeys.save("12635", java.time.LocalDate.parse(Made.DAY), "MS", "DG", AlarmPlan("DG", 20.0, 15, true), "D4") }; until("the new station", 10) { Journeys.now.value?.trip?.plan?.stop == "DG" }; assertNull(RingService.ringing.value)
        Thread.sleep(66_000); val s = Repo.trips.value.single(); assertEquals("the journey service saves every minute and must not bring the old choice back", "DG", s.plan.stop); assertEquals(20.0, s.plan.km, .0); assertTrue(s.tracking)
        until("the alarm for the new station", 60) { near("DG"); Thread.sleep(900); RingService.ringing.value != null }; assertEquals(Journeys.place("DG"), RingService.ringing.value!!.to); RingService.stop(ctx)
        wait { Journeys.end(ctx, t.id) }; Thread.sleep(3000); assertTrue("an ended journey stays gone", Repo.trips.value.isEmpty())
    }
    /** The list on the screen follows a moment after the saving, and an ending may come before it. */
    @Test fun aJourneyEndedAtOnceIsGoneWithItsAlarm() {
        val clock = ctx.getSystemService(android.app.AlarmManager::class.java); val t = trip(200); until("the alarm is set") { clock.nextAlarmClock != null }
        Repo.trips.value = emptyList(); wait { Journeys.end(ctx, t.id) }; assertNull("still saved", wait { Repo.trip(t.id) }); until("the alarm is taken back") { clock.nextAlarmClock == null }; assertTrue(Repo.trips.value.isEmpty())
    }
    /** Right after a restart the encrypted storage may still be opening when the alarm is due. */
    @Test fun ringsEvenWhileTheStorageIsStillOpening() {
        val t = trip(90); open(false); val before = AlarmReceiver.opened; AlarmReceiver.opened = { kotlinx.coroutines.awaitCancellation() }
        try { ctx.sendBroadcast(Journeys.call(ctx, t.id)); until("the alarm", 40) { RingService.ringing.value != null }; until("marked") { Repo.trips.value.first { it.id == t.id }.rang }; RingService.stop(ctx); until("silence") { RingService.ringing.value == null }
            RingService.start(ctx, "a journey nobody can name"); until("the alarm without a name") { RingService.ringing.value != null }; calm(); see("Wake up", "Your station"); shot("alarm-no-name") } finally { AlarmReceiver.opened = before; RingService.stop(ctx) }
    }
    @Test fun theAlarmMessageIsUrgent() { assertTrue(Journeys.call(ctx, "x").flags and Intent.FLAG_RECEIVER_FOREGROUND != 0); assertEquals(0, Journeys.call(ctx, "x", "board").flags and Intent.FLAG_RECEIVER_FOREGROUND) }
    @Test fun aNewJourneyIsFollowedAtOnce() { trip(200); wait { Journeys.end(ctx, "12635|${Made.DAY}") }; until("none") { Repo.trips.value.isEmpty() }; open(false); repeat(3) { val t = wait { Journeys.save("12635", java.time.LocalDate.parse(Made.DAY), "MS", "MDU", AlarmPlan("MDU", 30.0, 25, true), "D4").also { x -> TripService.start(act, x!!.id) } }!!; until("following, time ${it + 1}") { Repo.trips.value.any { x -> x.tracking } && Journeys.now.value?.trip?.id == t.id }; wait { Journeys.end(ctx, t.id) }; until("ended") { Repo.trips.value.isEmpty() && Journeys.now.value == null }; Thread.sleep(800) } }
    @Test fun followingEndsAtTheStationWithTheAlarmOff() { val t = trip(90); wait { Journeys.save("12635", java.time.LocalDate.parse(Made.DAY), "MS", "MDU", AlarmPlan("MDU", 30.0, 25, false), "D4") }; open(false); main { act.track(t) }; until("following") { Repo.trips.value.any { it.tracking } }; until("the end of the journey", 60) { near("MDU"); Thread.sleep(900); Repo.trips.value.none { it.tracking } }; assertNull(RingService.ringing.value); until("sleep again", 20) { !awake() } }
    /** The phone slept or lost its signal long ago, so what it last knew may not postpone the alarm. */
    @Test fun anOldPositionDoesNotHoldTheAlarmBack() {
        val t = trip(90); open(false); val k = Journeys.tracker(t)!!; val w = k.now(Repo.now()).copy(guide = Guide.GPS); val c = WakeRule.check(k, t.plan, Repo.now()).copy(ring = false, guide = Guide.GPS, minLeft = 90.0)
        fun ring() = ctx.sendBroadcast(Journeys.call(ctx, t.id))
        Journeys.now.value = Now(t, w, c, null, null, null, null); ring(); Thread.sleep(3000); assertNull("a position from just now knows better", RingService.ringing.value)
        Journeys.now.value = Now(t, w, c, null, null, null, null, SystemClock.elapsedRealtime() - 20 * 60_000); ring(); until("the alarm") { RingService.ringing.value != null }; RingService.stop(ctx)
    }
    @Test fun thePhoneStaysAwakeOnlyWhileFollowing() { val t = trip(200); open(false); main { act.track(t) }; until("staying awake", 30) { awake() }; wait { Journeys.end(ctx, t.id) }; until("sleep again", 20) { !awake() } }
    /** Only what is held now. The rest of the report also lists what was held before. */
    private fun awake() = sh("dumpsys power").substringAfter("Wake Locks:", "").substringBefore("Suspend Blockers").contains("railcomet:trip")
    @Test fun startingAndStoppingAtTheSameMomentIsSafe() {
        val t = trip(200); open(false); repeat(12) { main { TripService.start(act, t.id); TripService.stop(act) }; Thread.sleep(it * 25L) }; main { TripService.start(act, t.id); TripService.stop(act); TripService.start(act, t.id) }; until("following after all") { Journeys.now.value?.trip?.id == t.id && awake() }
        repeat(6) { main { RingService.start(act, null); RingService.stop(act) }; Thread.sleep(it * 40L) }; until("silence") { RingService.ringing.value == null }; main { RingService.start(act, null); RingService.stop(act); RingService.start(act, t.id) }; until("the real alarm") { RingService.ringing.value?.trip == t.id && sounding() }; Thread.sleep(2000); assertEquals("it goes on ringing", t.id, RingService.ringing.value?.trip); RingService.stop(ctx); until("silence again") { RingService.ringing.value == null && !sounding() }
    }
    @Test fun aStoppedJourneyOffersToGoOn() { val t = trip(200); wait { Repo.saveTrip(t.copy(tracking = true, lastAt = Repo.now().minusSeconds(1800).toString())) }; until("saved") { Repo.trips.value.any { it.tracking } }; wait { Journeys.rearm(ctx) }; until("the question") { title(Notify.START_ID) == "Continue your journey?" }; assertTrue(big(Notify.START_ID)!!, big(Notify.START_ID)!!.contains("still set")); until("not following") { Repo.trips.value.none { it.tracking } } }
    @Test fun ringsEvenWhenThePhoneHasNoAlarmSound() {
        val keys = listOf("alarm_alert", "ringtone", "notification_sound"); val old = keys.associateWith { sh("settings get system $it").trim() }
        try { keys.forEach { sh("settings put system $it content://media/internal/audio/media/999999") }; open(false); main { RingService.start(act, null) }; until("a sound", 15) { sounding() }; RingService.stop(ctx); until("silence") { !sounding() } } finally { old.forEach { (k, v) -> if (v == "null" || v.isEmpty()) sh("settings delete system $k") else sh("settings put system $k $v") } }
    }
    @Test fun theTestSoundCanBeStopped() { trip(200); open(false); go(P.ALARM, "12635", Made.DAY, "MDU"); shot("alarm-page"); main { RingService.start(act, null) }; until("the sound", 10) { sounding() }; calm(); see("Alarm test"); shot("alarm-test"); tap("Stop the alarm"); until("silence") { !sounding() } }
    @Test fun aLowBatteryOnTheWayIsSaidOnce() {
        val t = trip(200); open(false)
        try {
            sh("dumpsys battery unplug"); sh("dumpsys battery set level 12"); main { act.track(t) }
            until("the warning", 40) { nm.activeNotifications.any { it.notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.contains("12%") == true } }; go(P.ALARM, "12635", Made.DAY, "MDU"); see("Battery at 12%"); shot("trip-battery")
        } finally { sh("dumpsys battery reset") }
    }
    /** A real SMS: the script beside this phone sends whatever is written to the log under this name. */
    private fun text(s: String) { android.util.Log.i("RailcometSms", s) }
    private val booking = "PNR:4512345678,TRN:12635,DOJ:05-01-27,2S,MS-MDU,DP:13:20,A KUMAR+0,D4 42,Fare:220"
    @Test fun aRealBookingSmsBecomesATicketByItself() {
        assertTrue("SMS is allowed", Auto.sms(ctx)); wait { Made.ALL.forEach { Repo.keepTrain(it) } }; text(booking); until("the ticket", 90) { Repo.tickets.value.size == 1 }
        val k = Repo.tickets.value.single(); assertEquals("4512345678", k.pnr); assertEquals("sms", k.from_); until("the time it was read") { Repo.memory.value.smsAt != null }
        text("123456 is the OTP for your IRCTC booking. PNR 4512345699"); text("Your parcel is on its way"); text(booking.replace("4512345678", "4512345680")); until("the second ticket", 90) { Repo.tickets.value.any { it.pnr == "4512345680" } }
        assertEquals("nothing else was read", setOf("4512345678", "4512345680"), Repo.tickets.value.map { it.pnr }.toSet())
        // A private number may add a ticket, marked as passed on, but never change one.
        text("[5556767] " + booking.replace("4512345678", "4512345681")); until("the ticket a friend passed on", 90) { Repo.tickets.value.any { it.pnr == "4512345681" } }; assertEquals("forwarded", Repo.tickets.value.first { it.pnr == "4512345681" }.from_)
        text("[5556767] PNR 4512345678 ticket cancelled. Amt 100 will be refunded within 3-4 days."); text("[5556767] PNR 4512345682 cancelled, claim refund at http://irctc-refund.example.com"); text("PNR 4512345680 ticket cancelled. Amt 180 will be refunded within 3-4 days.-IRCTC"); until("the railway's own cancellation", 90) { Repo.tickets.value.first { it.pnr == "4512345680" }.cancelled }
        assertFalse("a stranger cannot cancel a ticket", Repo.tickets.value.first { it.pnr == "4512345678" }.let { it.cancelled || it.doubt }); assertEquals(3, Repo.tickets.value.size)
    }
    private fun post(id: Int, title: String, text: String) = nm.notify("post", id, android.app.Notification.Builder(ctx, io.github.vikramma27.railcomet.alerts.Notify.NEWS).setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(title).setContentText(text.take(40)).setStyle(android.app.Notification.BigTextStyle().bigText(text)).build())
    /** The real way in: Android's own access switch, a real notification, and Android calling the listener. */
    @Test fun aRailwayPostOnTheScreenBecomesAnAlert() {
        val me = "${ctx.packageName}/${PostListener::class.java.name}"; wait { Made.ALL.forEach { Repo.keepTrain(it) }; Repo.saveWatch(Watch("t", WatchType.TRAIN, "12635")) }; Auto.apps = setOf(ctx.packageName)
        val words = "Train No.12635 Chennai Egmore - Madurai Vaigai Express scheduled to leave Chennai Egmore at 13.20 hrs on 05.01.2027 is fully cancelled."
        try {
            assertFalse("off at first", Auto.posts(ctx)); post(1, "GM, Southern Railway @GMSRailway", words); Thread.sleep(1500); assertEquals("nothing is read before it is allowed", 0, notes().size)
            sh("cmd notification allow_listener $me"); until("the access") { Auto.posts(ctx) }; until("the alert for a post that was already there", 60) { notes().size == 1 }; val a = Repo.alerts.value.single(); assertEquals(Kind.CANCELLED, a.kind); assertEquals("gmsr-x", a.source.id); assertNotNull(Repo.memory.value.postAt)
            post(2, "A friend", words.replace("12635", "12636")); post(3, "Southern Railway", "Southern Railway liked your post about trains"); post(4, "GM, Southern Railway @GMSRailway", words); Thread.sleep(3000); assertEquals("no second alert, and nobody else's words", 1, notes().size); assertEquals(1, Repo.alerts.value.size)
        } finally { sh("cmd notification disallow_listener $me"); (1..4).forEach { nm.cancel("post", it) } }
    }
    /** An alarm set by the printed times moves when the newer ones come, and never disappears because a newer list lacks its station. */
    @Test fun newerTimesMoveTheAlarmAndNeverLoseIt() {
        val book = Made.VAIGAI.copy(src = "tag2026:21", stops = Made.VAIGAI.stops.filter { it.c in setOf("MS", "TPJ", "MDU") }); val am = ctx.getSystemService(android.app.AlarmManager::class.java); fun due() = am.nextAlarmClock?.triggerTime ?: 0
        wait { Repo.tt.swap(Repo.tt.all.map { it.no }.toSet(), emptyList()) }; Fake.trains = emptyList(); Fake.printed = Printed("v1", listOf(book)); wait { Repo.fetchTimetable(true) }; assertEquals(3, Repo.tt.train("12635")!!.stops.size); assertNotNull(wait { Journeys.save("12635", java.time.LocalDate.parse("2027-01-05"), "MS", "MDU", AlarmPlan("MDU"), null) }); until("the alarm") { due() > 0 }; val first = due(); assertTrue("it is tomorrow's alarm", first > Made.ist(0, "2027-01-05").toEpochMilli())
        Fake.trains = listOf(Made.VAIGAI.copy(stops = Made.VAIGAI.stops.filter { it.c != "MDU" })); Thread.sleep(21_000); wait { Repo.schedule("12635") }; Thread.sleep(2500); assertEquals("the list without the station is not taken", 3, Repo.tt.train("12635")!!.stops.size); assertEquals(first, due())
        Fake.trains = listOf(Made.VAIGAI.copy(stops = Made.VAIGAI.stops.map { s -> s.copy(a = s.a?.plus(30), d = s.d?.plus(30)) })); wait { Repo.forget(); Repo.schedule("12635") }; until("the full list") { Repo.tt.train("12635")!!.stops.size == 7 }; until("the alarm to move with the train") { due() - first in 10 * 60_000L..50 * 60_000L }
        // The same holds when the printed list changes or is taken off the server while an alarm depends on it.
        val pandian = Made.PANDIAN.copy(src = "tag2026:21"); Fake.trains = emptyList(); Fake.printed = Printed("v2", listOf(pandian)); wait { Repo.db.items().clear("train"); Repo.tt.swap(setOf("12635", "12637"), emptyList()); Repo.forget(); Repo.fetchTimetable(true) }
        assertNotNull(wait { Journeys.save("12637", java.time.LocalDate.parse("2027-01-05"), "MS", "MDU", AlarmPlan("MDU"), null) }); Fake.printed = Printed(); wait { Repo.fetchTimetable(true) }; assertNotNull("kept while the alarm needs it", Repo.tt.train("12637")); assertNotNull(Journeys.tracker(Repo.trips.value.first { it.train == "12637" }))
        wait { Repo.trips.value.forEach { Journeys.end(ctx, it.id) }; Repo.fetchTimetable(true) }; assertNull("gone afterwards", Repo.tt.train("12637")); assertNull(Repo.memory.value.table)
    }
}
