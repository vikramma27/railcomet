package io.github.vikramma27.railcomet

import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import io.github.vikramma27.railcomet.alerts.Specials
import io.github.vikramma27.railcomet.data.*
import io.github.vikramma27.railcomet.trip.Auto
import io.github.vikramma27.railcomet.trip.Journeys
import io.github.vikramma27.railcomet.trip.Pass
import io.github.vikramma27.railcomet.trip.RingService
import io.github.vikramma27.railcomet.trip.TripService
import io.github.vikramma27.railcomet.ui.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.rules.TestName
import railcomet.core.*
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArrayList
import java.util.regex.Pattern
import kotlin.concurrent.thread

/** Made-up trains in the shape of real ones. The phone's clock is set to Monday 4 January 2027, 17:00, before the tests. */
object Made {
    const val DAY = "2027-01-04"; val RR = Source("railradar", "RailRadar", Label.THIRD_PARTY); val SR = Source("sr-press", "Southern Railway", Label.OFFICIAL, "https://sr.indianrailways.gov.in/")
    val VAIGAI = Train("12635", "Vaigai Express", "SF", "1111111", listOf("2S", "CC"), stops = listOf(Stop("MS", null, 800, 0.0), Stop("TBM", 828, 830, 25.0), Stop("CGL", 858, 860, 56.0), Stop("VM", 945, 950, 159.0), Stop("TPJ", 1100, 1105, 337.0), Stop("DG", 1185, 1187, 430.0), Stop("MDU", 1270, null, 493.0)))
    val PANDIAN = Train("12637", "Pandian Express", "SF", "1111111", listOf("SL", "3A", "2A"), stops = listOf(Stop("MS", null, 1300, 0.0), Stop("TBM", 1328, 1330, 25.0), Stop("VM", 1445, 1450, 159.0), Stop("TPJ", 1590, 1595, 337.0), Stop("MDU", 1770, null, 493.0)))
    val BACK = Train("12636", "Vaigai Express", "SF", "1111111", listOf("2S", "CC"), stops = listOf(Stop("MDU", null, 400, 0.0), Stop("DG", 450, 452, 63.0), Stop("TPJ", 540, 545, 156.0), Stop("VM", 690, 695, 334.0), Stop("MS", 850, null, 493.0)))
    val TEJAS = Train("22671", "Madurai Tejas Express", "TEJ", "1110111", listOf("CC", "EC"), stops = listOf(Stop("MS", null, 360, 0.0), Stop("TPJ", 600, 605, 337.0), Stop("MDU", 730, null, 493.0)))
    val ALL = listOf(VAIGAI, PANDIAN, BACK, TEJAS)
    fun ist(min: Int, day: String = DAY): Instant = LocalDate.parse(day).atStartOfDay(IST).toInstant().plusSeconds(min * 60L)
    fun live(no: String = "12635", delay: Int? = 18, last: String? = "VM", next: String? = "TPJ", ago: Long = 60, state: String = "running") = Live(no, null, DAY, state, delay, last, null, next, reportedAt = Instant.now().minusSeconds(ago).toString(), stops = listOf(LiveStop("TPJ", expArr = ist(1100 + (delay ?: 0)).toString(), delayMin = delay, platform = "4")))
    fun event(kind: Kind, no: String?, id: String = "$kind-$no", src: Source = SR, ago: Long = 300, dates: List<String> = listOf(DAY), delay: Int? = null, from: String? = null, to: String? = null, skips: List<String> = emptyList(), time: String? = null, name: String? = null, original: String = "Train No. $no: $kind", parsed: Boolean = true, replaces: String? = null) =
        RailEvent(id, kind, no, name, dates, from, to, skips, delay, time, "", original, src, Instant.now().minusSeconds(ago).toString(), Instant.now().minusSeconds(ago / 2).toString(), replaces, parsed)
    val TICKET = Ticket("t1", "4512345678", "12635", "Vaigai Express", DAY, "MS", "MDU", "2S", riders = listOf(Rider("A KUMAR", "41", "CNF", "CNF", "D4", "42"), Rider("B KUMAR", "38", "CNF", "CNF", "D4", "43")), importedAt = Instant.now().minusSeconds(86_400).toString(), from_ = "share")
}

/** A pretend server on the phone itself, so no test touches a railway service. */
object Fake {
    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1")); val url = "http://127.0.0.1:${socket.localPort}"
    /** ok, down, quota, key, garbage or dead */
    @Volatile var mode = "ok"; @Volatile var skew = 0L; /** Questions that begin like this wait for their answer. */ @Volatile var hold: String? = null; val asked = CopyOnWriteArrayList<String>()
    /** Like the real server, it numbers what it has: a phone that has seen everything up to now is still given whatever comes later. */
    @Volatile var rev = 0
    var events: List<RailEvent> = emptyList()
        set(v) { field = v; rev++ }
    var lives: Map<String, Live> = emptyMap(); var boards: Map<String, Board> = emptyMap(); var rakes: Map<String, Rake> = emptyMap(); var pnr: Pnr? = null; /** What Loko says. Null turns the phone away, as Loko does with whoever it does not like. */ @Volatile var loko: String? = null; /** The server cannot get any picture just now. */ @Volatile var sick = false; /** The pictures of posts, by event and place. */ @Volatile var pics: Map<String, ByteArray> = emptyMap(); val origins = CopyOnWriteArrayList<String>(); /** What the road service says. Null while no key for it is on the server. */ @Volatile var road: Drive? = null; val ways = CopyOnWriteArrayList<String>(); @Volatile var sky: Sky? = null; var legs: Map<String, Legs> = emptyMap(); /** The only pass that opens this server. Null lets anybody in. */ @Volatile var pass: String? = null; /** Nobody new is let in. */ @Volatile var closed = false; val joins = CopyOnWriteArrayList<String>(); var health = Healths(); /** How long ago the server says it last looked for news, and last read Southern Railway's posts, in minutes. */ @Volatile var looked = 4L; @Volatile var posts = 4L; var source = Made.RR; var trains = Made.ALL; @Volatile var printed = Printed(); /** The local trains, ready made. Null while the server has none. */ @Volatile var local: LocalBook? = null
    init { thread(isDaemon = true) { while (true) runCatching { val s = socket.accept(); thread(isDaemon = true) { runCatching { serve(s) }; runCatching { s.close() } } } } }
    /** The newest version on the pretend GitHub, its installer, and after how many bytes the line breaks once. */
    @Volatile var release: Release? = null; @Volatile var installer: java.io.File? = null; @Volatile var snap = 0L; val ranges = CopyOnWriteArrayList<Long>()
    private fun releases(path: String, from: Long, s: Socket) { asked += path; val o = s.getOutputStream(); val f = installer; val r = release
        if (path.endsWith("/update.json") && r != null) { val b = J.encodeToString(Release.serializer(), r).toByteArray(); o.write("HTTP/1.1 200 X\r\nContent-Length: ${b.size}\r\nConnection: close\r\n\r\n".toByteArray()); o.write(b); o.flush() }
        else if (path.endsWith(".apk") && f != null) { ranges += from; val n = f.length() - from; o.write("HTTP/1.1 ${if (from > 0) 206 else 200} X\r\nContent-Length: $n\r\nConnection: close\r\n\r\n".toByteArray()); val cut = snap; snap = 0; f.inputStream().use { i -> i.skip(from); val b = ByteArray(65_536); var done = 0L; while (cut == 0L || done < cut) { val x = i.read(b); if (x < 0) break; o.write(b, 0, x); done += x } }; o.flush() }
        else o.write("HTTP/1.1 404 X\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()) }
    fun reset() { release = null; installer = null; snap = 0; ranges.clear(); looked = 4; posts = 4; mode = "ok"; hold = null; skew = 0; pass = null; closed = false; joins.clear(); asked.clear(); events = emptyList(); lives = emptyMap(); boards = emptyMap(); rakes = emptyMap(); pnr = null; loko = null; pics = emptyMap(); sick = false; origins.clear(); road = null; ways.clear(); sky = null; legs = emptyMap(); trains = Made.ALL; source = Made.RR; printed = Printed(); local = null
        health = Healths(listOf(Health("railradar", "RailRadar", state = "ok", lastSuccess = Instant.now().minusSeconds(240).toString(), quota = Quota("month", 112, 500)), Health("irctcdev", "irctc.dev", state = "quota", message = "The free requests for today are used up"), Health("sr-press", "Southern Railway", Label.OFFICIAL, "not_configured", "Waiting for permission"), Health("railcore", "RailCore", state = "needs_attention", message = "Your key was not accepted")), FREE) }
    val FREE = listOf(Free("pnr", 308, 10_000, 10_000, ready = true), Free("live", 473, 1000, 0, Made.ist(1440 * 23).toString(), ready = true), Free("board", 781, 11_000, 10_000, Made.ist(1440 * 23).toString(), ready = true), Free("seats", 308, 10_000, 10_000, ready = true), Free("times", 781, 11_000, 10_000, Made.ist(1440 * 23).toString(), ready = true), Free("alerts", 573, 9000, 8500, Made.ist(1440 * 23).toString(), ready = true), Free("sky", 12, 2000, 0, Made.ist(1440).toString(), true, true))
    private fun serve(s: Socket) {
        if (mode == "dead") { android.util.Log.i("RailcometTest", "asked while there is no server"); return }; val r = s.getInputStream().bufferedReader(); val (_, path) = (r.readLine() ?: return).split(' '); var len = 0; var from = 0L; var key = ""; while (true) { val h = r.readLine() ?: break; if (h.isEmpty()) break; if (h.startsWith("range:", true)) from = h.substringAfter("bytes=").substringBefore('-').toLong(); if (h.startsWith("content-length:", true)) len = h.substringAfter(':').trim().toInt(); if (h.startsWith("authorization:", true)) key = h.substringAfter("Bearer "); if (h.startsWith("origin:", true)) origins += h.substringAfter(':').trim() }; val sent = buildString { repeat(len) { append(r.read().toChar()) } }; asked += path; while (hold?.let { path.startsWith(it) } == true) Thread.sleep(50); if (mode == "dead") return
        if (path.startsWith("/releases/")) return releases(path, from, s)
        val now = Instant.now().plusSeconds(skew)
        fun ok(d: String, src: Source = source, at: Instant = now) = 200 to """{"ok":true,"serverTime":"$now","source":${J.encodeToString(Source.serializer(), src)},"fetchedAt":"$at","data":$d}"""
        fun no(code: Int, e: String, m: String) = code to """{"ok":false,"serverTime":"$now","error":"$e","message":"$m"}"""
        val last = path.substringBefore('?').substringAfterLast('/'); val q = path.substringAfter('?', "").split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }; val none = no(404, "not_found", "No answer for this one.")
        pics[path.substringAfter("/v1/pic/", "")]?.takeIf { mode == "ok" }?.let { b -> s.getOutputStream().apply { write("HTTP/1.1 200 X\r\nContent-Type: image/jpeg\r\nContent-Length: ${b.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(b); flush() }; return }
        val (code, body) = when {
            path.startsWith("/loko/") -> { check(key.isEmpty()) { "the pass of the server must never go to Loko" }; 200 to (loko ?: "Have a nice day!\nBlocked? See this: https://loko.devh.in/docs#access") }
            mode == "down" -> no(503, "down", "The rail services are not answering."); mode == "quota" -> no(429, "quota", "The free requests for today are used up."); mode == "paced" && "auto=1" in path -> no(429, "paced", "The next look of its own comes later."); mode == "key" -> no(401, "unauthorized", "no"); mode == "garbage" -> 200 to "<html>Service page</html>"; mode == "limit" -> 429 to "<html>error code: 1027</html>"
            path == "/v1/hello" -> ok("{\"challenge\":\"a-question-${joins.size}\"}"); path == "/v1/join" -> { joins += sent; if (closed) no(403, "off", "New phones are not let in at the moment.") else ok("{\"pass\":\"${pass ?: "p1.anybody"}\",\"kind\":\"guest\",\"why\":null}") }
            pass != null && key != pass -> no(401, "unauthorized", "no")
            path.startsWith("/v1/events") -> ok("""{"events":${J.encodeToString(kotlinx.serialization.builtins.ListSerializer(RailEvent.serializer()), if ((q["since"]?.toIntOrNull() ?: 0) < rev) events else emptyList())},"cursor":"$rev","looked":"${now.minusSeconds(looked * 60)}","posts":"${now.minusSeconds(posts * 60)}"}"""); path.startsWith("/v1/config") -> no(503, "not_configured", "Push is not set up."); path.startsWith("/v1/health") -> ok(J.encodeToString(Healths.serializer(), health))
            path.startsWith("/v1/timetable") -> ok(J.encodeToString(Printed.serializer(), if (q["have"] == printed.version) printed.copy(trains = null) else printed))
            path.startsWith("/v1/local") -> local?.let { ok(J.encodeToString(LocalBook.serializer(), if (q["have"] == it.version) it.copy(pairs = null) else it)) } ?: no(503, "not_ready", "The local timetable is still being collected.")
            path.startsWith("/v1/pic/") -> if (sick) no(503, "down", "The picture could not be fetched.") else none
            path.startsWith("/v1/live/") -> lives[last]?.let { ok(J.encodeToString(Live.serializer(), it), at = instant(it.reportedAt) ?: now) } ?: none; path.startsWith("/v1/schedule/") -> trains.firstOrNull { it.no == last }?.let { ok(J.encodeToString(Train.serializer(), it)) } ?: none
            path.startsWith("/v1/board/") -> boards[last]?.let { ok(J.encodeToString(Board.serializer(), it)) } ?: none; path.startsWith("/v1/coach/") -> rakes[last]?.let { ok(J.encodeToString(Rake.serializer(), it)) } ?: none; path.startsWith("/v1/pnr") -> pnr?.let { ok(J.encodeToString(Pnr.serializer(), it)) } ?: no(400, "bad_request", "irctc.dev does not know this PNR. Check the ten digits. The railway also deletes a PNR some days after the journey.")
            path == "/v1/way" -> { ways += sent; road?.let { ok(J.encodeToString(Drive.serializer(), it), Source("tomtom", "TomTom", Label.THIRD_PARTY)) } ?: no(501, "not_configured", "Live traffic is not set up.") }; path.startsWith("/v1/sky") -> sky?.let { ok(J.encodeToString(Sky.serializer(), it), Source("open-meteo", "Open-Meteo", Label.THIRD_PARTY)) } ?: none
            path.startsWith("/v1/between") -> ok(J.encodeToString(Legs.serializer(), legs["${q["from"]}|${q["to"]}"] ?: Legs(trains.mapNotNull { t -> val a = t.stop(q["from"] ?: ""); val b = t.stop(q["to"] ?: ""); if (a != null && b != null && t.index(a.c) < t.index(b.c)) Leg(t.no, t.name, t.type, a.c, b.c, a.at, b.arr, t.days, t.classes) else null })))
            path.startsWith("/v1/seats") -> ok(J.encodeToString(Seats.serializer(), Seats(listOf(SeatDay("2027-01-05", "AVAILABLE-0126", 126), SeatDay("2027-01-06", "RAC 14"), SeatDay("2027-01-07", "GNWL 32"))))); path.startsWith("/v1/fare") -> ok(J.encodeToString(Fare.serializer(), Fare(215.0, listOf(FarePart("Base fare", 180.0), FarePart("Reservation", 15.0), FarePart("Superfast", 20.0))))); else -> none }
        android.util.Log.i("RailcometTest", "asked $path, answered $code, notices up to $rev")
        val b = body.toByteArray(); s.getOutputStream().apply { write("HTTP/1.1 $code X\r\nContent-Type: application/json\r\nContent-Length: ${b.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(b); flush() }
    }
}

/** Notes whatever the app hands to another app, such as the dialler or the browser, and opens nothing. */
class Sent(private val own: String) : android.app.Instrumentation.ActivityMonitor() {
    val all = CopyOnWriteArrayList<android.content.Intent>()
    override fun onStartActivity(i: android.content.Intent): android.app.Instrumentation.ActivityResult? { if (i.component?.packageName == own) return null; all += i; return android.app.Instrumentation.ActivityResult(android.app.Activity.RESULT_CANCELED, null) }
}

/** What every phone test shares: a clean app, the pretend server, screenshots and a look at the screen the way TalkBack sees it. */
abstract class Phone {
    @get:Rule val called = TestName()
    val ins = InstrumentationRegistry.getInstrumentation()!!; val ctx: Context = ins.targetContext; val dev: UiDevice = UiDevice.getInstance(ins); val nm: NotificationManager = ctx.getSystemService(NotificationManager::class.java)
    var scene: ActivityScenario<MainActivity>? = null; lateinit var act: MainActivity
    val ui get() = act.ui

    @Before fun clean() = runBlocking {
        Ui.quietForTests = true; Repo.disk = {}; Repo.full.value = false; Repo.ready.await(); RingService.stop(ctx); TripService.stop(ctx); Journeys.now.value = null; Auto.apps = Pass.X; Fake.reset(); LokoLine.base = Fake.url + "/loko"; Join.home = null; Updater.base = ""; Updater.state.value = Updater.State(Updater.Step.IDLE); Join.internet = { false }; Specials.forget(); Repo.rest = 0; for (x in Repo.db.items().all("trip")) Journeys.end(ctx, x.id); for (k in listOf("watch", "alert", "ticket", "paper", "trip", "recent", "news", "live", "legs", "board", "coach", "train", "book", "mast", "later", "calling", "city")) Repo.db.items().clear(k); Repo.db.items().drop("set", "drive"); Cloud.start(); Repo.locals.value = emptyList(); Local.a = null; Local.b = null; Local.from = null; Local.to = null; Local.at = null; Repo.forget()
        Repo.set { Settings(server = Fake.url, token = "a-made-up-password-for-tests", news = false, phone = it.phone, theme = "day", welcomed = true, ahead = false) }; io.github.vikramma27.railcomet.trip.Planner.forget(); io.github.vikramma27.railcomet.trip.Planner.look(ctx); Repo.remember { Memory(fresh = false, contact = Instant.now().toString(), newsAt = Instant.now().toString()) }; Repo.lives.value = emptyMap(); Repo.boards.value = emptyMap(); Repo.table.value++
        Repo.put("watch", "w-down", Watch.serializer(), Watch("w-down", WatchType.ROUTE, from = "MS", to = "MDU", pinned = true)); 
        // A new app looks for news at once, so some may still arrive after the clearing above.
        fun left() = mapOf("alert" to Repo.alerts.value.size, "ticket" to Repo.tickets.value.size, "trip" to Repo.trips.value.size, "news" to Repo.news.value.size, "paper" to Repo.papers.value.size).filterValues { it > 0 }
        val end = System.currentTimeMillis() + 40_000; while (left().isNotEmpty() || Repo.watches.value.size != 1) { assertTrue("still there: ${left()}, watches ${Repo.watches.value.map { it.id }}", System.currentTimeMillis() < end); left().keys.forEach { Repo.db.items().clear(it) }; Thread.sleep(400) }
        // Messages of an earlier test would become tickets again.
        sh("appops set ${ctx.packageName} WRITE_SMS allow"); runCatching { ctx.contentResolver.delete(android.provider.Telephony.Sms.CONTENT_URI, null, null) }
        nm.cancelAll(); ins.runOnMainSync { Nav.stack.clear(); Nav.stack.add(Page(P.HOME)); Nav.train = null; Nav.station = null; Nav.coach = null; Nav.route = "MS" to "MDU"; Seen.clear() }; Ui.cut.clear()
    }
    @After fun shut() { runCatching { scene?.close() }; RingService.stop(ctx); TripService.stop(ctx); sh("settings put system font_scale 1.0") }

    fun sh(c: String): String = dev.executeShellCommand(c)
    fun <T> wait(f: suspend () -> T): T = runBlocking { f() }
    fun until(what: String, sec: Int = 20, f: () -> Boolean) { val end = System.currentTimeMillis() + sec * 1000; while (!f()) { if (System.currentTimeMillis() > end) { runCatching { shot("failed-${called.methodName}") }; fail("Waited $sec s for: $what. It shows: " + words().joinToString(" | ").take(900)) }; Thread.sleep(120) } }
    fun main(f: () -> Unit) = ins.runOnMainSync(f)
    fun open(trains: Boolean = true) { if (trains) wait { Made.ALL.forEach { Repo.keepTrain(it) } }; dev.wakeUp(); sh("wm dismiss-keyguard"); Ui.said.clear(); early.clear(); scene = ActivityScenario.launch(MainActivity::class.java); scene!!.onActivity { act = it }; android.util.Log.i("RailcometTest", "the test has the screen"); until("the stage") { act.stage != null || act.dir != null }; calm(); early += Ui.said }
    /** What the app said while it opened. On a slow phone such a message can be over before the test looks for it. */
    private val early = java.util.concurrent.CopyOnWriteArrayList<String>()
    fun go(p: P, a: String? = null, b: String? = null, c: String? = null) { main { ui.say = null; ui.card = null; Nav.go(Page(p, a, b, c)) }; calm() }
    /** Waits until the picture has stopped changing. */
    fun calm() { Thread.sleep(700); val drawn = java.util.concurrent.CountDownLatch(1); act.stage?.takeIf { it.failed == null }?.let { it.settle { drawn.countDown() }; drawn.await(12, java.util.concurrent.TimeUnit.SECONDS) }; Thread.sleep(300); ins.waitForIdleSync() }
    /** The app joins a number and its unit with a space that never breaks, so either kind of space counts. */
    private fun like(s: String, whole: Boolean = false): Pattern { val w = s.split(' ', '\u00a0').joinToString("[ \\u00a0]") { Pattern.quote(it) }; return Pattern.compile(if (whole) w else ".*$w.*", Pattern.DOTALL) }
    /** Android keeps a copy of what is on the screen, and on a slow phone that copy can stay old for good. */
    private fun fresh() { if (android.os.Build.VERSION.SDK_INT >= 34) runCatching { ins.uiAutomation.clearCache() } }
    private fun shown(s: String) = dev.hasObject(By.text(like(s))) || dev.hasObject(By.desc(like(s)))
    fun sees(s: String, sec: Int = 30): Boolean { val end = System.currentTimeMillis() + sec * 1000L; while (!shown(s)) { if (System.currentTimeMillis() > end) return false; Thread.sleep(250); fresh() }; return true }
    fun see(vararg s: String) { for (x in s) if (!sees(x)) { shot("failed-${called.methodName}"); fail("\"$x\" is not on the screen. It shows: " + words().joinToString(" | ").take(900)) } }
    /** Short messages go away by themselves after a few seconds, and Android's own window system can hang longer than that on a slow test phone. So the app is asked what it is showing. It takes a message away only after it was on the screen. */
    fun told(s: String) { val before = early.any { s in it }; early.clear(); if (!before) until("the message \"$s\"", 60) { ui.say?.contains(s) == true }; until("the message to go away") { ui.say?.contains(s) != true } }
    /** A slow test phone needs a moment to draw what has changed. What stays for five seconds is really there. The status bar names every notification, also old ones, and does not count. */
    fun not(s: String) { if (!gone(5) { (dev.findObjects(By.text(like(s))) + dev.findObjects(By.desc(like(s)))).any { runCatching { it.applicationPackage }.getOrNull() == ctx.packageName } }) { shot("failed-${called.methodName}"); fail("\"$s\" should not be on the screen") } }
    fun tap(s: String) { fresh(); val o = dev.wait(Until.findObject(By.text(like(s, true))), 6000) ?: dev.wait(Until.findObject(By.desc(like(s, true))), 1500) ?: dev.wait(Until.findObject(By.text(like(s))), 1500); if (o == null) { shot("failed-${called.methodName}"); fail("Nothing to tap called \"$s\". It shows: " + words().joinToString(" | ").take(900)) }; o.click(); Thread.sleep(700) }
    private fun swipe(a: Double, b: Double) { dev.swipe(dev.displayWidth / 2, (dev.displayHeight * a).toInt(), dev.displayWidth / 2, (dev.displayHeight * b).toInt(), 14); Thread.sleep(500); fresh() }
    /** Scrolls the panel down until the words can be seen. */
    fun find(s: String) { repeat(16) { if (shown(s)) return; swipe(.76, .58) }; see(s) }
    fun up() = repeat(6) { swipe(.66, .86) }
    /** Whether something goes away by itself within a few seconds. */
    fun gone(sec: Int, still: () -> Boolean): Boolean { val end = System.currentTimeMillis() + sec * 1000; while (still()) { if (System.currentTimeMillis() > end) return false; Thread.sleep(250) }; return true }
    fun keysUp() = sh("dumpsys input_method").contains("mInputShown=true")
    fun shot(name: String) { val b = (1..4).firstNotNullOfOrNull { i -> if (i > 1) Thread.sleep(300); ins.uiAutomation.takeScreenshot() } ?: return; val f = File(ctx.getExternalFilesDir("shots"), "$name.jpg"); val h = 1300; f.outputStream().use { Bitmap.createScaledBitmap(b, b.width * h / b.height, h, true).compress(Bitmap.CompressFormat.JPEG, 82, it) } }
    fun notes() = nm.activeNotifications.filter { it.id !in setOf(11, 12, io.github.vikramma27.railcomet.alerts.Notify.HEALTH) && !(it.notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY != 0 && it.id == Int.MAX_VALUE) && it.tag == null }
    fun title(id: Int) = nm.activeNotifications.firstOrNull { it.id == id }?.notification?.extras?.getCharSequence("android.title")?.toString()
    fun big(id: Int) = nm.activeNotifications.firstOrNull { it.id == id }?.notification?.extras?.getCharSequence("android.bigText")?.toString()

    /** The part of the screen a node can be seen in: whatever scrolls around it may cut it off, which is not a fault. */
    private fun frame(n: AccessibilityNodeInfo): Rect? { var p = n.parent; while (p != null) { if (p.isScrollable) return Rect().also { r -> p!!.getBoundsInScreen(r) }; p = p.parent }; return null }
    private fun walk(n: AccessibilityNodeInfo?, f: (AccessibilityNodeInfo) -> Unit) { n ?: return; f(n); for (i in 0 until n.childCount) walk(n.getChild(i), f) }
    fun words(): List<String> { fresh(); val l = ArrayList<String>(); walk(ins.uiAutomation.rootInActiveWindow) { n -> (n.text ?: n.contentDescription)?.toString()?.takeIf { it.isNotBlank() }?.let { l += it } }; return l }
    /** Every button has a name and is big enough for a thumb, the way TalkBack would find it. */
    fun reachable(where: String): List<String> { fresh(); val bad = ArrayList<String>(); val d = ctx.resources.displayMetrics.density; val h = dev.displayHeight
        walk(ins.uiAutomation.rootInActiveWindow) { n -> if (n.isClickable && n.isVisibleToUser && n.packageName == ctx.packageName) { val r = Rect().also { n.getBoundsInScreen(it) }; var name = false; walk(n) { if (!it.text.isNullOrBlank() || !it.contentDescription.isNullOrBlank()) name = true }; val at = "$where: ${n.text ?: n.contentDescription ?: "?"} $r"; if (!name && r.bottom < h * .88) bad += "$at has no name"; val fr = frame(n); val cut = fr != null && (r.top <= fr.top || r.bottom >= fr.bottom || r.left <= fr.left || r.right >= fr.right); if (!cut && r.top > 0 && r.bottom < h * .88 && (r.height() < 39 * d || r.width() < 39 * d) && r.height() > 0) bad += "$at is too small" } }; return bad }
}
