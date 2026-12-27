package io.github.vikramma27.railcomet

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.provider.Telephony
import androidx.core.content.FileProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import io.github.vikramma27.railcomet.data.*
import io.github.vikramma27.railcomet.trip.Auto
import io.github.vikramma27.railcomet.trip.Importer
import androidx.test.uiautomator.By
import io.github.vikramma27.railcomet.ui.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import railcomet.core.*
import java.io.File
import java.time.Instant

/** Every way a booking gets into the app: from messages that are already on the phone, from words selected or copied anywhere, from files, and by its PNR alone. */
class BringTest : Phone() {
    private lateinit var sent: Sent
    @Before fun listen() { sent = Sent(ctx.packageName); ins.addMonitor(sent) }
    @After fun quiet() { ins.removeMonitor(sent) }
    private fun fine(where: String) { assertEquals("", (reachable(where) + synchronized(Ui.cut) { Ui.cut.toList() }.map { "$where: cut off: $it" }).joinToString("\n")); Ui.cut.clear() }
    private fun booking(pnr: String, day: String = "05-01-27", seat: String = "D4 42") = "PNR:$pnr,TRN:12635,DOJ:$day,2S,MS-MDU,DP:13:20,A KUMAR+0,$seat,Fare:220,C Fee:11.8+PG\n-IRCTC"
    /** Puts a message among those the phone already has. */
    private fun old(from: String, text: String, days: Long) { assertNotNull("a message could be put on the phone", ctx.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, ContentValues().apply { put("address", from); put("body", text); put("date", Instant.now().minusSeconds(days * 86_400).toEpochMilli()); put("read", 1) })) }
    private fun Ticket.seats() = riders.map { x -> x.booked.let { if (it == null) "?" else if (it.seated) "${it.coach} ${it.no}" else it.raw } }
    private fun pnrs() = Repo.tickets.value.mapNotNull { it.pnr }.toSet()
    private fun copy(s: String) = main { act.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("x", s)) }
    private fun menu(s: String) = act.startActivity(Intent(Intent.ACTION_PROCESS_TEXT).setClass(act, AddActivity::class.java).setType("text/plain").putExtra(Intent.EXTRA_PROCESS_TEXT, s))
    private fun pdf(name: String, pages: List<List<String>>): File { val f = File(File(ctx.cacheDir, "shared").apply { mkdirs() }, name); PdfDocument().apply { pages.forEachIndexed { n, l -> val p = startPage(PdfDocument.PageInfo.Builder(595, 842, n + 1).create()); val k = Paint().apply { textSize = 11f }; l.forEachIndexed { i, s -> p.canvas.drawText(s, 40f, 60f + i * 24, k) }; finishPage(p) }; f.outputStream().use { writeTo(it) }; close() }; return f }
    private fun slip(pnr: String, day: String, seat: Int) = listOf("Electronic Reservation Slip (ERS)", "Booked From          To", "CHENNAI EGMORE (MS)          MADURAI JN (MDU)", "Start Date* $day     Departure* 13:20 $day     Arrival* 21:10 $day", "PNR          Train No./Name          Class", "$pnr          12635 / VAIGAI EXPRESS          SECOND SITTING (2S)", "Quota GENERAL (GN)", "Passenger Details", "1. A KUMAR     41     M     CNF/D4/$seat/WINDOW SIDE     CNF/D4/$seat/WINDOW SIDE")
    /** A list of bookings the way an account shows it, with buttons between them. */
    private val history = "Booked Ticket History\nVAIGAI EXPRESS (12635)\nPNR: 4512345671\nTransaction ID: 100000000000001\nCHENNAI EGMORE - MS to MADURAI JN - MDU\n09-Jan-2027\nSecond Sitting (2S)\nCNF/D4/42\nPrint ERS\nCancel Ticket\nPANDIAN EXPRESS (12637)\nPNR: 4512345672\nTransaction ID: 100000000000002\nCHENNAI EGMORE - MS to MADURAI JN - MDU\n12-Jan-2027\nSleeper (SL)\nCNF/S5/23\nPrint ERS\nCancel Ticket\nVAIGAI EXPRESS (12636)\nPNR: 4512345673\nTransaction ID: 100000000000003\nMADURAI JN - MDU to CHENNAI EGMORE - MS\n11-Nov-2026\nSecond Sitting (2S)\nCNF/D2/7\nPrint ERS\n"

    // ---- Messages that are already on the phone
    @Test fun messagesFromBeforeTheAppWasHere() {
        assertTrue("reading is allowed", Auto.reads(ctx)); old("VM-IRCTCi", booking("4512345661"), 20); old("AX-IRCTCi-S", booking("4512345662", "07-01-27", "WL 4"), 12); old("AD-IRSMSa-S", "PNR-4512345662 Trn:12635 Dt:07-01-27 Dep.Time-13:20 Hrs. Frm MS to MDU Cls:2S P1-D2,17 Chart Prepared", 1)
        old("VM-IRCTCi", booking("4512345663", "10-11-26"), 60); old("VM-IRCTCi", booking("4512345664", "08-01-27"), 9); old("VM-IRCTCi", "PNR 4512345664 ticket cancelled. Amt 180 will be refunded within 3-4 days.-IRCTC", 2)
        old("+919876543210", booking("4512345665", "08-01-27"), 3); old("VM-IRCTCi", "123456 is the OTP for your IRCTC booking. PNR 4512345666", 3); old("JD-HDFCBK", "Rs 220 spent at IRCTC. PNR 4512345667", 3); old("VM-IRCTCi", booking("4512345668", "20-08-26"), 200)
        val h = wait { Auto.inbox(ctx) }!!; assertEquals("the coming journeys, and no others", setOf("4512345661", "4512345662"), wait { Repo.withTickets { it } }.map { it.pnr }.toSet()); assertEquals(2, h.added); assertEquals("only the railway's own were opened", 6, h.seen); until("the list") { Repo.tickets.value.size == 2 }
        val k = Repo.tickets.value.first { it.pnr == "4512345662" }; assertEquals("the chart came after the booking", listOf("D2 17"), k.seats()); assertEquals(true, k.chart); assertEquals(0, wait { Auto.inbox(ctx) }!!.added)
        // A ticket that was deleted stays away until somebody asks for the messages again.
        wait { Repo.drop("ticket", Repo.tickets.value.first { it.pnr == "4512345661" }.id) }; until("it is gone") { pnrs() == setOf("4512345662") }; assertEquals(0, wait { Auto.inbox(ctx) }!!.added); old("AD-IRSMSa-S", "PNR-4512345661 Trn:12635 Dt:05-01-27 Dep.Time-13:20 Hrs. Frm MS to MDU Cls:2S P1-D4,42 Chart Prepared", 0); assertEquals("nor does its chart bring it back", 0, wait { Auto.inbox(ctx) }!!.added)
        // What the owner changed by hand is not undone by a message that was read before.
        wait { Repo.changeTicket(k.id) { it.copy(date = "2027-01-08") } }; open(); main { ui.open = true }; go(P.TICKETS); find("Find them in my messages"); shot("bring-tickets"); tap("Find them in my messages"); told("1 ticket added from your messages"); assertEquals(setOf("4512345661", "4512345662"), pnrs()); assertEquals("2027-01-08", Repo.tickets.value.first { it.pnr == "4512345662" }.date)
        find("Find them in my messages"); tap("Find them in my messages"); told("Nothing new")
    }
    /** Phones that let the app sleep may hold a message back. The next look finds it. */
    @Test fun aMessageThePhoneKeptBack() { wait { Auto.inbox(ctx) }; old("VM-IRCTCi", booking("4512345661"), 0); open(); told("1 ticket added from your messages"); old("VM-IRCTCi", "PNR 4512345661 ticket cancelled. Amt 180 will be refunded within 3-4 days.-IRCTC", 0); assertEquals(1, wait { Auto.inbox(ctx) }!!.changed); until("the cancellation") { Repo.tickets.value.single().cancelled } }
    @Test fun aPhoneWithoutSuchMessages() { old("+919876543210", booking("4512345661"), 1); open(); go(P.TICKETS); find("Find them in my messages"); tap("Find them in my messages"); told("no booking messages from the railway"); assertTrue(Repo.tickets.value.isEmpty()) }

    // ---- Words from anywhere
    @Test fun addToRailcometFromAnyApp() {
        val l = ctx.packageManager.queryIntentActivities(Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain"), 0).filter { it.activityInfo.packageName == ctx.packageName }; assertEquals("Add to Railcomet", l.single().loadLabel(ctx.packageManager).toString())
        open(); menu(history); told("2 tickets are here now"); assertEquals("a journey that is over is left out", setOf("4512345671", "4512345672"), pnrs()); val a = Repo.tickets.value.first { it.pnr == "4512345671" }; val b = Repo.tickets.value.first { it.pnr == "4512345672" }
        assertEquals(listOf("12635", "2027-01-09", "MS", "MDU", "2S"), listOf(a.train, a.date, a.from, a.to, a.cls)); assertEquals(listOf("12637", "2027-01-12", "MS", "MDU", "SL"), listOf(b.train, b.date, b.from, b.to, b.cls)); assertEquals(listOf("D4 42"), a.seats()); assertEquals(listOf("S5 23"), b.seats()); main { ui.open = true }; go(P.TICKETS); see("Pandian Express"); shot("bring-two")
        menu(booking("4512345671", "09-01-27")); told("already here"); assertEquals(2, Repo.tickets.value.size); menu("   "); Thread.sleep(1500); assertEquals(2, Repo.tickets.value.size); menu(("VAIGAI EXPRESS (12636)" + history.substringAfter("VAIGAI EXPRESS (12636)")).let { it + it.replace("4512345673", "4512345674") }); told("are over or cancelled")
    }
    @Test fun pastingWhatWasCopied() {
        open(); main { act.getSystemService(ClipboardManager::class.java).clearPrimaryClip(); ui.open = true }; go(P.TICKETS); find("Paste a message"); tap("Paste a message"); told("Nothing is copied yet"); copy("my-secret-password"); tap("Paste a message"); told("There is no PNR in what you copied"); assertTrue(Repo.tickets.value.isEmpty() && Nav.page.p == P.TICKETS)
        copy("> *${booking("4512345661").replace("\n", "\n> ")}*"); tap("Paste a message"); until("the ticket") { pnrs() == setOf("4512345661") }; until("its page") { Nav.page.p == P.TICKET }; see("D4"); assertEquals("nothing went out", 0, Fake.asked.count { it.startsWith("/v1/pnr") })
    }
    /** Booking apps put their own links under a ticket. */
    @Test fun aWholeTicketWithAStrangeLink() {
        val s = booking("4512345661").replace("-IRCTC", "To cancel and get your refund click https://bookings.example.com/t/9"); wait { Importer.text(s, "share") }.let { assertTrue("$it", it is Importer.Result.Added) }; until("the ticket") { pnrs() == setOf("4512345661") }; val k = Repo.tickets.value.single(); assertEquals("linked", k.from_); open(); main { ui.open = true }; go(P.TICKET, k.id); find("It was not opened"); shot("bring-linked")
        assertTrue("but never changes a ticket that is here", wait { Importer.text(s.replace("D4 42", "D4 99"), "share") } is Importer.Result.Failed); assertEquals(listOf("D4 42"), wait { Repo.withTickets { it } }.single().seats()); assertTrue(sent.all.none { it.dataString?.contains("example") == true })
    }

    /** A friend on the same train sends a whole booking. It is theirs, whatever the owner has typed in about the same train. */
    @Test fun aFriendsBookingIsAnotherTicket() {
        wait { Repo.saveTicket(Made.TICKET.copy(id = "mine", pnr = null, date = "2027-01-05", from_ = "typed", riders = listOf(Rider("ME", "40", "CNF", "CNF", "D4", "42")))); Auto.ticket(booking("4512345661", seat = "D7 12"), true) }; until("both") { Repo.tickets.value.size == 2 }
        val k = wait { Repo.withTickets { it } }; assertEquals("the owner's ticket is as it was", listOf(null, listOf("D4 42"), "typed"), k.single { it.id == "mine" }.let { listOf(it.pnr, it.seats(), it.from_) }); assertEquals("forwarded", k.single { it.pnr == "4512345661" }.from_)
        wait { Auto.ticket(booking("4512345662")) }; until("the railway's own message about it") { Repo.tickets.value.firstOrNull { it.id == "mine" }?.pnr == "4512345662" }; assertEquals(2, Repo.tickets.value.size)
        open(); main { ui.open = true }; go(P.TICKET, k.single { it.pnr == "4512345661" }.id); find("from a private number"); Fake.pnr = Pnr("12635", "Vaigai Express", "2027-01-05", "MS", "MDU", "2S", false, listOf(PnrRider("CNF", "CNF", "D7", "12"))); find("Check the PNR now"); tap("Check the PNR now"); until("the check") { Repo.tickets.value.first { it.pnr == "4512345661" }.checkedAt != null }; up(); not("from a private number")
    }
    /** A message counts as read only when its ticket is safe. */
    @Test fun aMessageIsReadAgainWhenItsTicketCouldNotBeSaved() {
        val s = booking("4512345661"); Repo.disk = { throw android.database.sqlite.SQLiteFullException("database or disk is full (code 13 SQLITE_FULL)") }
        try { runCatching { wait { Auto.ticket(s) } } } finally { Repo.disk = {} }
        assertTrue(wait { Repo.withTickets { it } }.isEmpty()); assertTrue(Repo.memory.value.heard.isEmpty()); wait { Auto.ticket(s) }; assertEquals(listOf("4512345661"), wait { Repo.withTickets { it } }.map { it.pnr }); assertEquals(1, Repo.memory.value.heard.size)
    }
    /** Android hands over once more what the app was opened with when it comes back from the list of recent apps. */
    @Test fun nothingIsAddedTwiceFromTheRecentApps() {
        val i = Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, booking("4512345661")); open(); act.startActivity(Intent(i)); until("the ticket") { pnrs() == setOf("4512345661") }; wait { Repo.drop("ticket", Repo.tickets.value.single().id) }; until("it is gone") { Repo.tickets.value.isEmpty() }
        wait { act.handle(Intent(i).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)) }; assertTrue(wait { Repo.withTickets { it } }.isEmpty())
    }
    /** Another train has other times. What stood on the ticket about the old one goes. */
    @Test fun aCorrectedTrainNumber() {
        wait { Made.ALL.forEach { Repo.keepTrain(it) }; Repo.saveTicket(Made.TICKET.copy(id = "t9", pnr = null, train = "12635", trainName = "Vaigai Express", dep = "13:20", arr = "21:10")) }; open(); main { ui.open = true }; go(P.TICKET, "t9"); tap("Change the details"); until("the form") { Nav.page.p == P.EDIT }; not("could not read everything")
        val field = By.clazz("android.widget.EditText").text("12635"); until("the number") { dev.findObject(field) != null }; dev.findObject(field).text = "12637"; until("the name of the other train") { words().any { "Pandian Express" in it } }; tap("Save the ticket"); until("it is saved") { Repo.tickets.value.single().train == "12637" }; assertEquals(listOf("Pandian Express", null, null), Repo.tickets.value.single().let { listOf(it.trainName, it.dep, it.arr) })
    }

    // ---- Files
    /** Two scans in a row: each has its own form, and a form that is left takes its paper along. */
    @Test fun twoPapersThatCannotBeRead() {
        fun vault() = File(ctx.filesDir, "vault").list().orEmpty().filter { it.startsWith("pdf-") }.toSet()
        fun scan(n: String) = wait { Importer.file(ctx, Uri.fromFile(pdf(n, listOf(listOf("Scan $n"))))) } as Importer.Result.Fill
        open(); main { ui.open = true }; val had = vault(); val a = scan("a.pdf"); main { act.imported(a) }; until("the first form") { Nav.page.a == a.draft.id }; see("No booking could be read"); val b = scan("b.pdf"); main { act.imported(b) }; until("the second form") { Nav.page.a == b.draft.id }; until("the first paper is gone") { vault() == had + b.draft.pdf!! }
        shot("bring-scan"); fine("a paper that cannot be read"); find("This is not a ticket"); tap("This is not a ticket"); until("it is among the documents") { Repo.papers.value.any { it.id == b.draft.pdf } }; assertTrue("and still there", b.draft.pdf!! in vault())
        val c = scan("c.pdf"); main { act.imported(c) }; until("the third form") { Nav.page.a == c.draft.id }; calm(); tap("Back"); until("nothing is left behind") { c.draft.pdf!! !in vault() }
    }
    @Test fun severalTicketsInOnePdf() {
        val f = pdf("two.pdf", listOf(slip("4512345661", "05-Jan-2027", 42), slip("4512345662", "09-Jan-2027", 43))); val r = wait { Importer.file(ctx, Uri.fromFile(f)) }; assertEquals("$r", 2, (r as Importer.Result.Many).count); until("both") { pnrs() == setOf("4512345661", "4512345662") }; val (a, b) = Repo.tickets.value.sortedBy { it.pnr }; assertEquals("2027-01-05" to "2027-01-09", a.date to b.date); assertEquals(listOf("D4 42") to listOf("D4 43"), a.seats() to b.seats())
        assertNotEquals("each has its own paper", a.pdf, b.pdf); assertNotNull(Vault.load(ctx, a.pdf!!)); assertNotNull(Vault.load(ctx, b.pdf!!)); f.delete()
        val g = pdf("list.pdf", listOf(history.lines())); assertEquals(2, (wait { Importer.file(ctx, Uri.fromFile(g)) } as Importer.Result.Many).count); until("the printed list") { "4512345672" in pnrs() && "4512345673" !in pnrs() }; g.delete()
    }
    @Test fun aLockedPdfIsSaidToBeLocked() {
        PDFBoxResourceLoader.init(ctx.applicationContext); val f = pdf("open.pdf", listOf(slip("4512345661", "05-Jan-2027", 42))); val g = File(f.parentFile, "locked.pdf"); PDDocument.load(f).use { d -> d.protect(StandardProtectionPolicy("owner", "secret", AccessPermission()).apply { encryptionKeyLength = 128 }); d.save(g) }; val had = File(ctx.filesDir, "vault").list().orEmpty().size
        val r = wait { Importer.file(ctx, Uri.fromFile(g)) }; assertTrue("$r", r is Importer.Result.Failed && "password" in r.say); assertEquals("nothing is left behind", had, File(ctx.filesDir, "vault").list().orEmpty().size)
        // Locked only against printing and copying, as many tickets are: it opens without a password.
        PDDocument.load(f).use { d -> d.protect(StandardProtectionPolicy("owner", "", AccessPermission().apply { setCanPrint(false) }).apply { encryptionKeyLength = 128 }); d.save(g) }; val s = wait { Importer.file(ctx, Uri.fromFile(g)) }; assertTrue("$s", s is Importer.Result.Added); f.delete(); g.delete()
    }
    @Test fun severalFilesAtOnce() {
        val auth = ctx.packageName + ".files"; val l = arrayListOf(pdf("a.pdf", listOf(slip("4512345661", "05-Jan-2027", 42))), pdf("b.pdf", listOf(slip("4512345662", "09-Jan-2027", 43))), pdf("c.pdf", listOf(listOf("Hotel voucher")))).map { FileProvider.getUriForFile(ctx, auth, it) }; open()
        act.startActivity(Intent(act, MainActivity::class.java).setAction(Intent.ACTION_SEND_MULTIPLE).setType("application/pdf").putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(l))); until("both tickets") { pnrs() == setOf("4512345661", "4512345662") }; until("the voucher among the documents") { Repo.papers.value.size == 1 }
        val v = pdf("d.pdf", listOf(slip("4512345663", "11-Jan-2027", 44))); act.startActivity(Intent(act, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setDataAndType(FileProvider.getUriForFile(ctx, auth, v), "application/pdf")); until("a PDF opened with Railcomet") { "4512345663" in pnrs() }
        val seen = ctx.packageManager.queryIntentActivities(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://x/y.pdf"), "application/pdf"), 0).any { it.activityInfo.packageName == ctx.packageName }; assertTrue("offered under Open with", seen)
    }

    // ---- The IRCTC account, and the PNR alone
    @Test fun theWayFromAnIrctcAccount() {
        open(); go(P.TICKETS); find("From my IRCTC account"); tap("From my IRCTC account"); see("Sign in at IRCTC", "Open my browser"); shot("bring-irctc"); fine("the way from IRCTC"); tap("Open my browser"); until("the browser") { sent.all.any { it.selector?.categories?.contains(Intent.CATEGORY_APP_BROWSER) == true } }; assertTrue("no page of IRCTC is opened by the app", sent.all.none { it.dataString != null })
        calm(); copy(history); find("Paste what I copied"); shot("bring-irctc-2"); fine("the rest of the way"); tap("Paste what I copied"); until("the tickets") { pnrs() == setOf("4512345671", "4512345672") }; go(P.IRCTC); find("never asks for your password"); find("Sign out at IRCTC"); shot("bring-irctc-3"); fine("the promise")
    }
    @Test fun theRestFromThePnr() {
        Fake.pnr = Pnr("12635", "Vaigai Express", "2027-01-05", "MS", "MDU", "2S", false, listOf(PnrRider("CNF", "CNF", "D5", "11"))); open(); main { ui.open = true }; act.startActivity(Intent(act, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Ticket booked. PNR: 4512345661. Have a nice trip")); until("the form") { Nav.page.p == P.EDIT }; see("Still needed"); find("Fill in the rest from the PNR"); assertEquals("not before somebody taps", 0, Fake.asked.count { it.startsWith("/v1/pnr") }); shot("bring-pnr"); fine("the form"); tap("Fill in the rest from the PNR")
        until("the button to save") { !words().any { "Still needed" in it } }; tap("Save the ticket"); until("the ticket") { Repo.tickets.value.singleOrNull()?.train == "12635" }; val k = Repo.tickets.value.single(); assertEquals(listOf("4512345661", "2027-01-05", "MS", "MDU", "2S"), listOf(k.pnr, k.date, k.from, k.to, k.cls)); assertEquals(listOf("D5 11"), k.seats()); assertEquals(1, Fake.asked.count { it.startsWith("/v1/pnr") })
    }
    @Test fun aPnrTheServiceDoesNotKnow() { open(); main { ui.open = true }; go(P.EDIT); find("10 digits"); wait { Importer.text("PNR 4512345661 Train No. 12635", "share") }.let { r -> main { act.imported(r) } }; find("Fill in the rest from the PNR"); tap("Fill in the rest from the PNR"); find("Not accepted"); assertEquals("what was known stays", "12635", Repo.tickets.value.single().train) }
}
