package io.github.vikramma27.railcomet

import io.github.vikramma27.railcomet.alerts.Notify
import io.github.vikramma27.railcomet.data.*
import io.github.vikramma27.railcomet.data.Updater.Step
import io.github.vikramma27.railcomet.ui.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import railcomet.core.*
import java.io.File
import java.security.MessageDigest
import java.time.Instant

/** New versions of the app itself, from a pretend GitHub. That one version really replaces another is tried from outside, by .github/update-check.sh. */
class UpdateTest : Phone() {
    private val mine = BuildConfig.VERSION_CODE; private val own get() = File(ctx.packageCodePath); private val dir get() = File(ctx.noBackupFilesDir, "update")
    private fun hash(f: File): String { val d = MessageDigest.getInstance("SHA-256"); f.inputStream().use { i -> val b = ByteArray(65_536); while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n) } }; return d.digest().joinToString("") { "%02x".format(it) } }
    private fun release(code: Int = mine + 1, version: String = "1.0.99", sum: String = hash(own)) = Release(code, version, "railcomet-$version.apk", own.length(), sum, notes = "**A made-up novelty.** It does nothing.")
    @Before fun github() { dir.deleteRecursively(); Updater.base = Fake.url + "/releases"; Fake.installer = own; nm.cancel(Notify.UPDATE); wait { Repo.set { it.copy(updateAuto = false) } } }

    @Test fun nothingNew() { Fake.release = release(mine); open(); go(P.UPDATE); see("Railcomet is up to date", BuildConfig.VERSION_NAME, "Look again"); shot("update-none"); Fake.release = null; tap("Look again"); until("an answer") { Updater.state.value.step == Step.LATEST }; see("Railcomet is up to date") }
    @Test fun aNewVersionIsShown() {
        Fake.release = release(); open(); go(P.MORE); find("1.0.99 is here"); find("About Railcomet"); tap("Updates"); until("the page") { Nav.page.p == P.UPDATE }; see("Railcomet 1.0.99 is here", "Update now, ${release().mb} MB", "Android wants to know once"); shot("update-new"); find("A made-up novelty. It does nothing."); find("Install them"); find("Install this version again"); shot("update-new-end")
    }
    @Test fun eachVersionIsAnnouncedOnce() {
        Fake.release = release(); wait { Updater.look(ctx) }; until("the notification", 20) { title(Notify.UPDATE) == "Railcomet 1.0.99 is here" }; nm.cancel(Notify.UPDATE); val n = Fake.asked.count { it.endsWith("update.json") }
        wait { Updater.look(ctx) }; Thread.sleep(800); assertNull("only once", title(Notify.UPDATE)); assertEquals("GitHub is not asked at every look", n, Fake.asked.count { it.endsWith("update.json") }); assertTrue("nothing is fetched without a tap", Fake.ranges.isEmpty())
        wait { Repo.remember { it.copy(lookedAt = Instant.now().minusSeconds(7 * 3600).toString()) } }; Fake.release = release(mine + 2, "1.0.100"); wait { Updater.look(ctx) }; until("the notification", 20) { title(Notify.UPDATE) == "Railcomet 1.0.100 is here" }
    }
    @Test fun switchedOffItAsksNobody() { Fake.release = release(); wait { Repo.set { it.copy(updates = false) } }; wait { Updater.look(ctx) }; assertTrue(Fake.asked.none { "/releases/" in it }); assertNull(title(Notify.UPDATE)) }
    /** The line breaks in the middle. The rest is fetched, not all of it again. This installer is whole, but it is not the version it is said to be. */
    @Test fun aBrokenDownloadGoesOnAndAFalseOneIsRefused() {
        Fake.release = release(); Fake.snap = own.length() / 2; open(); go(P.UPDATE); see("Railcomet 1.0.99 is here"); tap("Update now, ${release().mb} MB"); until("the end of it", 120) { Updater.state.value.step == Step.FAILED }; see("This file is not a genuine Railcomet"); shot("update-false")
        assertEquals("${Fake.ranges}", 2, Fake.ranges.size); assertEquals(0L, Fake.ranges[0]); assertTrue("it starts again from ${Fake.ranges[1]}", Fake.ranges[1] in 1..own.length() / 2 + 65_536); assertTrue("thrown away: ${dir.list()?.toList()}", dir.listFiles().orEmpty().isEmpty())
    }
    /** A long, quick swipe that begins on a switch scrolls. It must never turn the switch: "Only on Wi-Fi" guards somebody's mobile data. */
    // Not "input swipe": on a slow phone that lifts the finger far away without ever having moved it, which no finger can do.
    private fun fling(a: Double, b: Double) { val w = dev.displayWidth / 3; val h = dev.displayHeight; dev.swipe(w, (h * a).toInt(), w, (h * b).toInt(), 8) }
    @Test fun swipingTurnsNothing() { open(); go(P.UPDATE); see("Railcomet is up to date"); val was = Repo.settings.value; repeat(6) { fling(.7, .37); Thread.sleep(400); fling(.37, .7); Thread.sleep(400) }; assertEquals(was, Repo.settings.value); repeat(4) { fling(.7, .37); Thread.sleep(600) }; see("Install this version again"); assertEquals(P.UPDATE, Nav.page.p); assertEquals(was, Repo.settings.value) }
    /** A file that ends too early must not be fetched for ever: that would eat up somebody's mobile data. */
    @Test fun aShortFileIsGivenUp() { val f = File(ctx.cacheDir, "short.apk").apply { writeBytes(ByteArray(300_000)) }; Fake.installer = f; Fake.release = release(); try { open(); go(P.UPDATE); see("Railcomet 1.0.99 is here"); tap("Update now, ${release().mb} MB"); until("it gives up", 60) { Updater.state.value.step == Step.FAILED }; see("The download stopped"); val n = Fake.ranges.size; assertTrue("$n times", n in 2..12); Thread.sleep(3000); assertEquals("and it stays so", n, Fake.ranges.size) } finally { f.delete() } }
    @Test fun aChangedFileIsRefused() { val r = release(sum = "ab".repeat(32)); assertEquals("The file did not arrive whole, so it was thrown away. Try again.", Updater.examine(ctx, own, r)); assertNull("this very version is genuine", Updater.examine(ctx, own, release(mine, BuildConfig.VERSION_NAME))) }
    @Test fun withoutInternet() { Updater.base = "http://127.0.0.1:1/releases"; open(); go(P.UPDATE); see("Could not look for a new version", "GitHub could not be reached", "Look again"); shot("update-offline") }
    /** Fetched in the background. This phone has not allowed the installation, so one tap is asked for, once. */
    @Test fun fetchedByItselfAndWaiting() {
        sh("appops set ${ctx.packageName} REQUEST_INSTALL_PACKAGES deny"); val r = release(mine + 1); Fake.release = r; wait { Repo.remember { it.copy(found = r, lookedAt = Instant.now().toString()) } }; dir.mkdirs(); own.copyTo(File(dir, r.apk), true)
        wait { Repo.set { it.copy(updateAuto = true) } }; wait { Updater.look(ctx) }; until("the notification", 20) { title(Notify.UPDATE) == "Railcomet 1.0.99 is here" }; assertTrue(big(Notify.UPDATE)!!.startsWith("Tap to install it")); assertTrue("it is here already", Fake.ranges.isEmpty())
        Updater.state.value = Updater.State(Step.IDLE); open(); main { ui.run { ui.follow("update") } }; see("1.0.99 is ready to install", "Allow and install"); shot("update-ready")
    }
    @Test fun neverWhileTheAppIsNeeded() {
        assertFalse("nothing is going on", Updater.busy()); wait { Made.ALL.forEach { Repo.keepTrain(it) }; Repo.saveTicket(Made.TICKET.copy(date = Made.DAY)) }; Fake.lives = emptyMap()
        // It is five in the afternoon, and the Vaigai is on its way since twenty past one.
        until("a journey that is under way") { Repo.tickets.value.isNotEmpty() && Updater.needed() }; wait { Repo.saveTicket(Made.TICKET.copy(date = "2027-01-06")) }; until("a journey of the day after tomorrow") { !Updater.needed() }; assertFalse(Updater.busy())
        open(); until("somebody looks at it") { Updater.busy() }; assertFalse(Updater.needed())
    }
    @Test fun afterwardsItSaysSo() {
        val r = release(mine, BuildConfig.VERSION_NAME); wait { Repo.remember { it.copy(ran = mine - 1, found = r) } }; dir.mkdirs(); File(dir, "old.apk").writeText("x"); wait { Updater.landed(ctx, true) }; until("the notification", 20) { title(Notify.UPDATE) == "Railcomet was updated to ${BuildConfig.VERSION_NAME}" }; assertTrue(dir.listFiles().orEmpty().isEmpty()); assertNull(Repo.memory.value.found)
        nm.cancel(Notify.UPDATE); wait { Updater.landed(ctx, true) }; Thread.sleep(600); assertNull("only once", title(Notify.UPDATE)); Fake.release = r; open(); go(P.UPDATE); see("Railcomet is up to date"); find("New in ${BuildConfig.VERSION_NAME}"); shot("update-done")
    }
    /** The new version finds the saved data damaged. The copy from just before the update takes its place, and goes after three days. */
    @Test fun aDamagedStoreComesBackFromTheCopy() {
        val f = "trial-update.db"; val p = ctx.getDatabasePath(f); fun away() { ctx.deleteDatabase(f); p.parentFile!!.listFiles { x -> x.name.startsWith(f) }?.forEach { it.delete() } }; away(); val lost = Db.lost; Db.back = null
        try { val a = wait { Db.open(ctx, f) }; wait { a.items().put(Item("ticket", "one", "{\"x\":1}", 5)); Db.keep(ctx, a, f); a.items().put(Item("ticket", "two", "{}", 6)) }; a.close(); File(p.path + "-wal").delete(); File(p.path + "-shm").delete(); p.writeBytes(ByteArray(8192) { 7 })
            val b = wait { Db.open(ctx, f) }; assertEquals("{\"x\":1}", wait { b.items().get("ticket", "one") }?.json); assertNotNull("the owner is told", Db.back); assertEquals("nothing had to start empty", lost, Db.lost)
            wait { Db.keep(ctx, b, f) }; val k = File(p.path + ".before"); assertTrue(k.exists()); Db.forget(ctx, f); assertTrue("not yet", k.exists()); Db.forget(ctx, f, System.currentTimeMillis() + 4 * 86_400_000L); assertFalse("what is deleted must really go", k.exists()); b.close()
        } finally { Db.back = null; away() }
    }
}
