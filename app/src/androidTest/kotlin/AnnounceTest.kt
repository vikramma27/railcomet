package io.github.vikramma27.railcomet

import android.app.Notification
import android.app.NotificationManager
import android.graphics.Bitmap
import io.github.vikramma27.railcomet.alerts.*
import io.github.vikramma27.railcomet.data.*
import io.github.vikramma27.railcomet.ui.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import railcomet.core.*
import java.io.File
import java.time.Instant

/** New special trains while the app is closed: what they look like, when they come, and that nobody can miss them. And what the phone says when the server is silent. */
class AnnounceTest : Phone() {
    private val gm = Source("gmsr-x", "GM Southern Railway on X", Label.OFFICIAL, "https://x.com/GMSRailway"); private val fan = Source("tnri-x", "Tamil Nadu Railway Info on X", Label.UNCONFIRMED, "https://x.com/")
    private val pair = "\uD83C\uDF89\uD83D\uDE86 Pongal Special Trains between Tambaram and Madurai!\n\nTo clear the extra rush of passengers, Southern Railway has notified the following Express Special Trains:\n\n\uD83D\uDE86 Train No. 06019\nTambaram – Madurai\n\uD83D\uDCC5 08 January 2027\n\n\uD83D\uDE86 Train No. 06020\nMadurai – Tambaram\n\uD83D\uDCC5 10 January 2027\n\n\uD83C\uDF9F️ Advance reservation opens at 08:00 hrs on 05.01.2027 from all counters."
    private val far = "Special Trains between Mangaluru and Kollam!\n\nBooking opens on 05.01.2027 at 08:00 hrs"
    private fun post(s: String, src: Source = gm, id: String = "p${s.hashCode()}") = Made.event(Kind.NOTICE, null, id = id, src = src, ago = 120 - Fake.skew, dates = emptyList(), original = s, parsed = false)
    private fun come(vararg e: RailEvent) { Fake.events = e.toList(); assertTrue(wait { Repo.sync("push") } is Ok) }
    private fun said() = nm.activeNotifications.filter { it.notification.channelId == Notify.NEWS }.map { it.notification }
    private fun title(n: Notification) = n.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    private fun one(): Notification { until("the special train") { said().isNotEmpty() }; return said().single() }
    private fun onTop() = sh("dumpsys activity activities").lineSequence().any { "ResumedActivity" in it && "SpecialActivity" in it }
    /** Moves the clock everybody goes by, which is the server's, to this hour of 4 January. Hours beyond 24 are the next day. */
    private fun hour(h: Int, m: Int = 0) { Fake.skew = Instant.parse("2027-01-03T18:30:00Z").epochSecond + (h * 60 + m) * 60L - Instant.now().epochSecond; assertTrue(wait { Repo.sync() } is Ok); wait { Specials.look(ctx) } }
    /** The arrow on the first notification in the list. */
    private fun pullOpen() { dev.findObjects(androidx.test.uiautomator.By.res("android:id/expand_button")).minByOrNull { it.visibleBounds.top }?.click(); Thread.sleep(1500) }
    @Before fun watchAll() { wait { Repo.saveWatch(Watch("w-up", WatchType.ROUTE, from = "MDU", to = "MS")); Repo.saveWatch(Watch("w-special", WatchType.SPECIALS)) }; dev.wakeUp(); sh("wm dismiss-keyguard"); dev.pressHome(); Thread.sleep(600) }
    @After fun awake() { Ui.quietForTests = true; dev.wakeUp(); sh("wm dismiss-keyguard"); dev.pressHome() }

    @Test fun itLooksLikeNothingElse() {
        come(post(pair)); val n = one(); assertEquals("2 new special trains: Tambaram ⇄ Madurai", title(n)); val text = n.extras.getCharSequence(Notification.EXTRA_TEXT).toString(); assertTrue(text, "06019" in text && "Booking opens Tue 5 Jan, 08:00" in text)
        for ((k, v) in listOf("closed" to n.contentView, "over others" to n.headsUpContentView, "open" to n.bigContentView)) assertNotNull(k, v); assertEquals(Notification.VISIBILITY_PUBLIC, n.visibility); assertNotNull("the locked screen", n.fullScreenIntent); assertNotNull("noticed when it is put away", n.deleteIntent); assertEquals(listOf("See it", "Share"), n.actions.map { it.title.toString() })
        val ch = nm.getNotificationChannel(Notify.NEWS); assertEquals(NotificationManager.IMPORTANCE_HIGH, ch.importance); assertTrue(ch.sound.toString(), ch.sound.toString().endsWith("/raw/special")); assertTrue(ch.shouldVibrate()); assertTrue(ctx.contentResolver.openAssetFileDescriptor(ch.sound, "r")!!.use { it.length } > 100_000); assertNull("the old, plain kind is gone", nm.getNotificationChannel("news"))
        assertFalse("nobody is torn out of another app", onTop()); shot("special-over-home-1"); Thread.sleep(900); shot("special-over-home-2"); dev.openNotification(); Thread.sleep(1600); shot("special-shade"); pullOpen(); shot("special-shade-open"); dev.pressHome()
        assertEquals("again in half an hour", 30L, (Specials.planned!!.epochSecond - Repo.now().epochSecond + 30) / 60)
    }
    @Test fun itFillsTheLockedScreen() {
        Ui.quietForTests = false; dev.sleep(); Thread.sleep(1500); assertFalse(dev.isScreenOn); come(post(pair)); until("the locked screen") { onTop() }; until("the screen to be on", 5) { dev.isScreenOn }; for (i in 1..6) { shot("special-locked-$i"); Thread.sleep(350) }; Thread.sleep(3000); shot("special-locked-7"); see("Later", "See it")
        tap("Later"); until("it goes away") { !onTop() }; assertEquals("but it stays in the list", 1, said().size); assertFalse(wait { Repo.callings() }.single().seen)
        // Somebody taps it open.
        dev.wakeUp(); sh("wm dismiss-keyguard"); one().contentIntent.send()
        // A real tap comes from Android and may always open it. This one comes from the app itself, which Android refuses once its last page has been gone for a moment. Then the app is brought to the front first.
        if (gone(8) { !wait { Repo.callings() }.single().seen }.not()) { sh("am start -W -n ${ctx.packageName}/.MainActivity"); said().firstOrNull()?.contentIntent?.send() }
        until("the alert is open", 40) { wait { Repo.callings() }.single().seen }; until("the notification is gone") { said().isEmpty() }; until("only the booking is left") { Specials.planned?.ist()?.toLocalDateTime()?.toString() == "2027-01-05T07:50" }; Thread.sleep(2500); shot("special-opened"); sh("am start -W -c android.intent.category.HOME -a android.intent.action.MAIN")
    }
    @Test fun lessMotionShowsTheFinishedPicture() { wait { Repo.set { it.copy(calm = true) } }; dev.sleep(); Thread.sleep(1500); come(post("Special Train between Thiruvananthapuram Central and Visakhapatnam Junction for Pongal!\n\nBooking NOW OPEN"), post(pair)); until("the locked screen") { onTop() }; Thread.sleep(2500); shot("special-locked-calm") }
    @Test fun nobodyThereMeansItGoesAwayByItself() { dev.sleep(); Thread.sleep(1200); come(post(pair)); until("the locked screen") { onTop() }; until("it lets the phone sleep", 60) { !onTop() }; assertEquals(1, said().size) }
    @Test fun aRumourSaysThatItIsOne() {
        dev.sleep(); Thread.sleep(1200); come(post("Special trains between Tambaram and Madurai for Pongal", fan)); val n = one(); assertTrue(title(n), "not confirmed yet" in title(n)); assertNull("not the whole screen", n.fullScreenIntent); Thread.sleep(1500); assertFalse(onTop()); dev.wakeUp(); Thread.sleep(1200); shot("special-rumour-locked")
        // The railway confirms it: now it gets everything.
        dev.sleep(); Thread.sleep(1200); come(post(pair)); until("confirmed") { said().any { "not confirmed" !in title(it) } }; until("the locked screen") { onTop() }
    }
    @Test fun anotherWayIsOneTapToBeReminded() {
        come(post(far)); val n = one(); assertNull(n.fullScreenIntent); assertEquals(listOf("See it", "Remind me before booking", "Share"), n.actions.map { it.title.toString() }); Thread.sleep(1500); shot("special-far"); assertEquals("again in three hours", 180L, (Specials.planned!!.epochSecond - Repo.now().epochSecond + 30) / 60)
        n.actions[1].actionIntent.send(); until("the reminder") { Specials.planned?.ist()?.toLocalDateTime()?.toString() == "2027-01-05T07:50" }; until("a word that it was understood") { nm.activeNotifications.any { it.notification.extras.getCharSequence("android.title") == "You will be reminded" } }; assertTrue(said().isEmpty())
    }
    @Test fun theNightIsQuietAndTheMorningIsNot() {
        hour(23, 10); come(post(pair)); until("a silent note") { nm.activeNotifications.any { it.notification.channelId == Notify.HUSH } }; assertTrue(said().isEmpty()); assertFalse(wait { Repo.callings() }.single().let { it.rung > 0 }); val q = Repo.settings.value.quiet; assertEquals(q.to, Specials.planned!!.ist().let { it.hour * 60 + it.minute }); hour(24 + q.to / 60, q.to % 60 + 1); one(); assertEquals(1, wait { Repo.callings() }.single().rung)
    }
    @Test fun itComesAgainAndThenBookingOpens() {
        hour(18); come(post(pair)); one(); hour(18, 31); until("told again") { said().any { "Not seen yet" in title(it) } }; hour(21, 5); assertEquals(3, wait { Repo.callings() }.single().rung); hour(24 + 7, 51); until("the reminder") { said().any { "Booking opens in" in title(it) } }; Thread.sleep(700); shot("special-booking"); dev.openNotification(); Thread.sleep(2500); shot("special-booking-shade"); pullOpen(); shot("special-booking-open"); dev.pressHome()
        hour(24 + 8, 1); until("it has begun") { nm.activeNotifications.any { "Booking is open" in it.notification.extras.getCharSequence("android.title").toString() } }; assertTrue("nothing more to say", wait { Repo.callings() }.isEmpty()); assertNull(Specials.planned)
    }
    /** One number pair with a line for each train below. Each card names its own way and time, and an alert that an older version misread is put right. */
    @Test fun aTrainAndItsReturnInOnePost() {
        val both = "NEW YEAR SPECIAL TRAINS BETWEEN LOKMANYA TILAK TERMINUS AND KANNIYAKUMARI\n\nTRAIN NO. 01019/01020\n01019 DEPARTS: Lokmanya Tilak Terminus at 00.55 hrs on 8th January 2027 (Friday)\nARRIVES: Kanniyakumari at 13.45 hrs the next day\n01020 DEPARTS: Kanniyakumari at 15.45 hrs on 9th January 2027 (Saturday)\nARRIVES: Lokmanya Tilak Terminus at 03.55 hrs the third day\n\nPlan your journey accordingly."
        fun titles() = Repo.alerts.value.filter { it.kind == Kind.SPECIAL }.sortedBy { it.train }.map { it.title to it.newTime }
        val right = listOf("New special: Lokmanya Tilak Terminus - Kanniyakumari" to "00:55", "New special: Kanniyakumari - Lokmanya Tilak Terminus" to "15:45")
        come(post(both)); assertEquals("2 new special trains: Lokmanya Tilak Terminus ⇄ Kanniyakumari", title(one())); until("both trains") { titles() == right }; shot("special-pair")
        val junk = "01019 DEPARTS: Lokmanya Tilak Terminus at"; wait { for (a in Repo.alerts.value) Repo.put("alert", a.key, Alert.serializer(), a.copy(name = junk, title = "New special: $junk", newTime = "00:55")) }; until("the old mistake") { titles().all { junk in it.first } }; wait { Repo.mend() }; until("it is mended") { titles() == right }
        open(); go(P.ALERTS); see("New special trains: 2", "Kanniyakumari → Lokmanya Tilak Terminus", "Leaves 15:45"); shot("special-pair-list") }
    /** A picture in the way the railway makes them, about trains that do not exist. */
    private fun drawn(): ByteArray { val b = Bitmap.createBitmap(1200, 1200, Bitmap.Config.ARGB_8888); val k = android.graphics.Canvas(b); k.drawColor(0xfff4efe2.toInt()); val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textAlign = android.graphics.Paint.Align.CENTER; typeface = android.graphics.Typeface.DEFAULT_BOLD }
        fun say(s: String, y: Float, size: Float, c: Int) { p.color = c; p.textSize = size; k.drawText(s, 600f, y, p) }; fun box(y: Float, h: Float, c: Int) { p.color = c; k.drawRect(60f, y, 1140f, y + h, p) }; say("PONGAL SPECIAL TRAINS", 110f, 62f, 0xff7a1020.toInt()); var y = 190f
        for ((no, way, l) in listOf(Triple("06019", "Tambaram - Madurai Express Special", listOf("Dep: Tambaram 21.15 hrs on 8th January 2027 (Friday)", "Arr: Madurai 06.10 hrs, Next Day")), Triple("06020", "Madurai - Tambaram Express Special", listOf("Dep: Madurai 19.30 hrs on 10th January 2027 (Sunday)", "Arr: Tambaram 04.45 hrs, Next Day")))) { box(y, 90f, 0xff123a7a.toInt()); say("Train No. $no", y + 63f, 50f, -1); box(y + 90f, 300f, -1); say(way, y + 165f, 44f, 0xff101010.toInt()); say(l[0], y + 245f, 36f, 0xff101010.toInt()); say(l[1], y + 310f, 36f, 0xff101010.toInt()); y += 470f }
        return java.io.ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray() }
    private val bare = "Special trains will be operated to clear the extra rush of passengers during Pongal."
    /** The post says nothing but "special trains"; everything else stands in its picture. */
    @Test fun thePictureOfAPostIsRead() {
        val e = post(bare, id = "aabbccddeeff00112233").copy(pics = listOf("HarAbcdefgh.jpg")); val at = System.currentTimeMillis(); Fake.pics = mapOf("aabbccddeeff00112233/0" to drawn()); come(e); android.util.Log.i("RailcometTest", "read the picture in ${System.currentTimeMillis() - at} ms"); val n = one(); assertEquals("2 new special trains: Tambaram ⇄ Madurai", title(n))
        val l = Repo.alerts.value.filter { it.kind == Kind.SPECIAL }.sortedBy { it.train }; assertEquals(l.toString(), listOf("06019" to "21:15", "06020" to "19:30"), l.map { it.train to it.newTime }); assertEquals(listOf(listOf("2027-01-08"), listOf("2027-01-10")), l.map { it.dates }); assertEquals(listOf("06:10" to 1, "04:45" to 1), l.map { it.arr to it.plus }); assertTrue(l.all { it.shown && it.mine }); dev.openNotification(); Thread.sleep(1800); pullOpen(); shot("picture-shade"); dev.pressHome()
        open(); go(P.ALERTS); see("New special trains: 2", "Tambaram → Madurai", "Fri 8 Jan", "Leaves 21:15, arrives 06:10 the next day", "Madurai → Tambaram"); shot("picture-list"); go(P.ALERT, l[0].key); find("The railway's picture"); until("the picture") { Fake.asked.any { it.startsWith("/v1/pic/") } }; Thread.sleep(1500); shot("picture-page"); assertEquals("fetched only once", 1, Fake.asked.count { it.startsWith("/v1/pic/") })
    }
    /** While the picture cannot be had, the words are told; as soon as it is there, its trains take the place of the empty alert. */
    @Test fun thePictureComesLater() {
        val e = post(bare, id = "aabbccddeeff00112244").copy(pics = listOf("HarAbcdefgh.jpg")); come(e); one(); assertNull(Repo.alerts.value.single { it.kind == Kind.SPECIAL }.train); Fake.pics = mapOf("aabbccddeeff00112244/0" to drawn()); val left: Int = wait { Repo.db.items().count("unseen") }; assertEquals("a picture that does not exist is not waited for", 0, left)
        val x = post("$bare Book early!", id = "aabbccddeeff00112255").copy(pics = listOf("HarAbcdefgh.jpg")); Fake.pics = emptyMap(); Fake.hold = null; Fake.sick = true; come(x); assertEquals(1, wait { Repo.db.items().count("unseen") }); Fake.sick = false; Fake.pics = mapOf("aabbccddeeff00112255/0" to drawn()); wait { Repo.look() }; until("both trains") { Repo.alerts.value.filter { it.kind == Kind.SPECIAL }.mapNotNull { it.train }.sorted() == listOf("06019", "06020") }; assertEquals(0, wait { Repo.db.items().count("unseen") }); assertTrue(Repo.alerts.value.none { it.kind == Kind.SPECIAL && it.train == null && it.original == x.original })
    }
    /** Two real pictures of December 2026, straight from the railway's posts. They are not kept in this project, so the test is left out when they cannot be fetched. */
    @Test fun realPicturesAreRead() {
        fun get(n: String) = runCatching { val c = java.net.URL("https://pbs.twimg.com/media/$n?name=large").openConnection() as java.net.HttpURLConnection; c.connectTimeout = 10_000; c.readTimeout = 15_000; c.setRequestProperty("User-Agent", "feed-reader/1.0"); c.inputStream.use { it.readBytes() } }.getOrNull()
        val r = PictureReader(Repo.stations); val pub = Instant.parse("2026-12-29T06:00:00Z")
        for ((n, want) in REAL) { val d = get(n); org.junit.Assume.assumeTrue("no internet", d != null); val t = System.currentTimeMillis(); val s = r.read(listOf(wait { io.github.vikramma27.railcomet.trip.Scan.looks(ctx, d!!) { it.size > 1 && r.read(listOf(it), pub).enough } }!!), pub); val got = s.trains.map { "${it.no} ${it.from}>${it.to} ${it.dates.joinToString(",") { x -> x.drop(5) }} ${it.leaves}>${it.arrives} ${it.plus ?: 0}" }; android.util.Log.i("RailcometTest", "$n in ${System.currentTimeMillis() - t} ms: $got"); assertEquals(n, want, got) }
    }
    private val REAL = mapOf("Har9pDfaMAAHp3w.jpg" to listOf("06036 TEN>TBM 12-31 00:15>13:15 0", "06035 TBM>TEN 12-31 19:00>08:30 1"), "HaovDrGbAAAp_VX.jpg" to listOf("06024 CBE>MS 01-03 23:55>10:15 1", "06023 MS>CBE 01-04 23:00>08:30 1"))
    @Test fun puttingItAwayIsAnAnswer() { come(post(pair)); one().deleteIntent.send(); until("noted") { wait { Repo.callings() }.singleOrNull()?.seen == true }; until("only the booking is left") { Specials.planned?.ist()?.toLocalDateTime()?.toString() == "2027-01-05T07:50" } }
    @Test fun manyAtOnceAreOneCard() { come(*(1..7).map { Made.event(Kind.SPECIAL, "0605$it", id = "s$it", dates = listOf("2027-01-1$it"), name = "Kochuveli - Yesvantpur Special", src = gm) }.toTypedArray(), post(pair)); until("both cards") { said().size == 2 }; assertTrue(said().map { title(it) }.toString(), said().any { "7 new special trains" in title(it) }); dev.openNotification(); Thread.sleep(2800); shot("special-many"); dev.pressHome() }
    @Test fun theOpenAppShowsItInside() { open(); come(post(pair)); until("the card in the app") { ui.card != null }; assertTrue(said().single().let { it.fullScreenIntent == null }); Thread.sleep(1200); shot("special-inside"); until("read in the list") { wait { Repo.readAll(); Specials.look(ctx); Repo.callings() }.all { it.seen } }; go(P.ALERT, Repo.alerts.value.first { it.train == "06019" }.key); see("Booking opens Tue 5 Jan, 08:00", "Railcomet calls you ten minutes before"); shot("special-page"); go(P.SETTINGS); find("Show me how it looks"); see("Fill the locked screen"); shot("special-settings") }
    @Test fun aTrialShowsTheRealThing() { Specials.tryOut(ctx, 4); dev.sleep(); until("the trial", 40) { onTop() }; Thread.sleep(5000); shot("special-trial"); assertTrue(said().any { "Only a trial" in title(it) }); assertTrue(wait { Repo.callings() }.isEmpty()); tap("Later") }
    @Test fun switchedOffItLeavesTheScreenAlone() { wait { Repo.set { it.copy(fill = false) } }; dev.sleep(); Thread.sleep(1200); come(post(pair)); assertNull(one().fullScreenIntent) }
    @Test fun refusedNotificationsAreMadeUpFor() { Notify.may = { false }; try { come(post(pair)); assertTrue(Specials.unsaid); assertNull(Specials.planned) } finally { Notify.may = { true } }; wait { Specials.look(ctx) }; one(); assertFalse(Specials.unsaid) }
    /** Every shape of announcement, drawn as a file, in both languages and for three widths. */
    @Test fun everyPictureHoldsItsWords() {
        val d = ctx.resources.displayMetrics.density; fun card(a: String?, b: String?, head: String = "", both: Boolean = false, l: List<String> = listOf("06019  Fri 8 Jan  21:15", "06020  Sun 10 Jan  19:30"), book: String? = "Booking opens Tue 5 Jan, 08:00", loose: Boolean = false): Special.Card { return Special.Card("New special train", a, b, both, head, l, book, true, loose, 0) }
        val src = "Official · GM Southern Railway on X · 16:58"; val all = listOf("pair" to Words("New special train", card("Tambaram", "Madurai", both = true), src, "Booking opens Tue 5 Jan, 08:00"), "long" to Words("New special train", card("Thiruvananthapuram Central", "Visakhapatnam", l = listOf("06019  5 Jan - 27 Feb, Mon, Wed, Fri  21:15")), src, "Booking is open"), "words" to Words("New special train, not confirmed yet", card(null, null, "Southern Railway to run Pongal special trains from Chennai to the southern districts from 12 January", l = emptyList(), book = null, loose = true), "Unconfirmed · The Hindu · 16:58", null), "clock" to Words("Booking opens in", card("Tambaram", "Madurai"), src, "Booking opens at 08:00", true),
            "tamil" to Words("புதிய சிறப்பு ரயில்", card("தாம்பரம்", "மதுரை", both = true, l = listOf("06019  வெள்ளி 8 ஜன  21:15")), "அதிகாரப்பூர்வம் · GM Southern Railway on X · 16:58", "முன்பதிவு தொடக்கம் செவ்வாய் 5 ஜன, 08:00"))
        for ((n, w) in all) { Lang.tamil = n == "tamil"; try { val p = Poster(ctx, d); for (wide in if (n == "pair" || n == "long") listOf(250, 330, 420) else listOf(330)) { val l = Poster.Cut.entries.map { p.draw(w, it, (wide * d).toInt()) }; val b = Bitmap.createBitmap(l.maxOf { it.width }, l.sumOf { it.height + 20 }, Bitmap.Config.ARGB_8888); val k = android.graphics.Canvas(b); k.drawColor(0xff777777.toInt()); var y = 0f; l.forEach { k.drawBitmap(it, 0f, y, null); y += it.height + 20 }; File(ctx.getExternalFilesDir("shots"), "poster-$n-$wide.jpg").outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 88, it) }; for (x in l) assertTrue("$n is ${x.byteCount} bytes", x.byteCount < 4_000_000) } } finally { Lang.tamil = false } }
    }

    // ---- The phone watches the server
    private fun silent(min: Long) = wait { Repo.remember { it.copy(pulse = Pulse(Fault.SILENT, Instant.now().minusSeconds(min * 60).toString(), Instant.now().minusSeconds(min * 30).toString(), 2)) } }
    private fun still() = nm.activeNotifications.firstOrNull { it.id == Notify.STILL }?.notification
    @Test fun aSilentServerIsSaidAndItsReturnToo() {
        Join.internet = { true }; Fake.mode = "down"; wait { Repo.sync() }; assertNull("one missed answer is nothing", still()); silent(40); wait { Repo.sync() }; until("the word") { still()?.let { title(it) } == "Alerts are held up" }; assertEquals(Notify.CARE, still()!!.channelId); dev.openNotification(); Thread.sleep(2800); shot("watch-down"); dev.pressHome(); wait { Repo.sync() }; assertTrue("said once", Repo.memory.value.pulse.told)
        open(false); go(P.CHECKS); find("Alerts are held up"); shot("watch-checks"); scene!!.close(); scene = null
        Fake.mode = "ok"; wait { Repo.sync() }; until("it is back") { still()?.let { title(it) } == "Alerts are running again" }; assertEquals("without a sound", Notify.HUSH, still()!!.channelId); assertEquals(Pulse(), Repo.memory.value.pulse)
    }
    @Test fun aPhoneWithoutInternetBlamesNobody() { Join.internet = { false }; Fake.mode = "dead"; silent(300); wait { Repo.sync() }; assertNull(still()); assertFalse(Repo.memory.value.pulse.told) }
    @Test fun aServerThatStoppedLookingIsNoticed() { Fake.looked = 90; wait { Repo.sync() }; assertEquals(Fault.ASLEEP, Repo.memory.value.pulse.fault); Fake.looked = 4; Fake.posts = 400; wait { Repo.sync() }; assertEquals(Fault.POSTS, Repo.memory.value.pulse.fault); silent(40); wait { Repo.sync() }; until("the word") { still() != null }; assertTrue(still()!!.extras.getCharSequence("android.bigText").toString().contains("Southern Railway's posts")); Fake.mode = "limit"; wait { Repo.sync() }; assertEquals(Fault.SPENT, Repo.memory.value.pulse.fault) }
    @Test fun aPhoneThatStoppedTheAppIsNamed() { wait { Repo.remember { it.copy(cut = 11) } }; val p = Notify.problems(ctx).single { it.fix == Notify.Fix.START }; assertTrue(p.title, "11 hours" in p.title); assertTrue(p.say, Notify.brand() in p.say) }
}
