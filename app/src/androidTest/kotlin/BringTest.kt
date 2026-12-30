package io.github.vikramma27.railcomet

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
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
import io.github.vikramma27.railcomet.trip.Scan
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
    /** A ticket the way IRCTC prints it since 2026, as a picture. Everything on it is made up. */
    private fun printed(code: Boolean, wide: Int = 1786, coach: String = "S1", no: Int = 40, word: String = "SIDE UPPER"): Bitmap { val b = Bitmap.createBitmap(wide, wide * 1300 / 920, Bitmap.Config.ARGB_8888); b.eraseColor(-1); val c = Canvas(b); c.scale(wide / 920f, wide / 920f); val k = Paint(Paint.ANTI_ALIAS_FLAG)
        fun at(x: Float, y: Float, s: String, size: Float = 15f, bold: Boolean = false, color: Int = 0xff000000.toInt()) { k.textSize = size; k.isFakeBoldText = bold; k.color = color; k.textAlign = Paint.Align.CENTER; c.drawText(s, x, y, k) }
        at(460f, 56f, "Electronic Reservation Slip (ERS)-Normal User", 17f, true); for ((x, s) in listOf(163f to "Booked From", 460f to "Boarding At", 762f to "To")) at(x, 188f, s, 15f, true)
        for ((x, s) in listOf(163f to "CHENNAI EGMORE (MS)", 460f to "CHENNAI EGMORE (MS)", 762f to "MADURAI JN. (MDU)")) at(x, 226f, s); for ((x, s) in listOf(163f to "Start Date* 05-Jan-2027", 460f to "Departure* 21:40 05-Jan-2027", 762f to "Arrival* 05:30 06-Jan-2027")) at(x, 253f, s)
        for ((x, s) in listOf(130f to "PNR", 463f to "Train No./Name", 796f to "Class")) at(x, 283f, s, 15f, true); for ((x, s) in listOf(130f to "4512345691", 463f to "12637 / PANDIAN SF EXP", 790f to "SLEEPER CLASS (SL)")) at(x, 312f, s, 17f, true, 0xff2e74b5.toInt())
        for ((x, s) in listOf(130f to "Quota", 463f to "Distance", 796f to "Booking Date")) at(x, 340f, s, 15f, true); for ((x, s) in listOf(130f to "GENERAL (GN)", 463f to "493 KM", 790f to "02-Dec-2026 09:10:11 HRS")) at(x, 363f, s, 14f)
        at(117f, 391f, "Passenger Details", 17f, true); for ((x, s) in listOf(85f to "# Name", 265f to "Age", 347f to "Gender", 478f to "Booking Status", 715f to "Current Status")) at(x, 416f, s, 15f, true); c.drawRect(60f, 425f, 190f, 445f, k)
        for ((x, s) in listOf(50f to "1.", 268f to "41", 340f to "M", 495f to "CNF/$coach/$no/$word", 738f to "CNF /$coach/$no/$word")) at(x, 440f, s); at(163f, 503f, "Transaction ID: 100000000000001", 14f, true); at(100f, 585f, "Ticket Fare", 14f); at(440f, 585f, "640.00", 14f)
        fun square(s: String, x: Float, y: Float, w: Float) { val m = QRCodeWriter().encode(s, BarcodeFormat.QR_CODE, 0, 0); val u = w / m.width; k.color = 0xff000000.toInt(); k.isAntiAlias = false; for (i in 0 until m.width) for (j in 0 until m.height) if (m[i, j]) c.drawRect(x + i * u, y + j * u, x + (i + 1) * u, y + (j + 1) * u, k); k.isAntiAlias = true }
        if (code) square("PNR No.:4512345691,\nTXN ID:100000000000001,\nPassenger Name:A KUMAR,\n\t\tGender:M,\n\t\tAge:41,\n\t\tStatus:CNF$coach/$no${word.split(' ').joinToString("") { it.take(1) }},\nQuota:GENERAL (GN),\nTrain No.:12637,\nTrain Name:PANDIAN SF EXP,\nScheduled Departure:05-Jan-2027 21:40,\nDate Of Journey:05-Jan-2027,\nBoarding Station:CHENNAI EGMORE - MS,\nClass:SLEEPER_CLASS (SL),\nFrom:CHENNAI EGMORE - MS,\nTo:MADURAI JN. - MDU,\nTicket Fare: Rs640.0,\nIRCTC C Fee: Rs11.8+PG Charges Extra\n", 676f, 508f, 192f)
        square("https://example.org/an-advertisement", 735f, 935f, 90f); return b }
    private fun shared(name: String, f: (java.io.OutputStream) -> Unit) = File(File(ctx.cacheDir, "shared").apply { mkdirs() }, name).also { it.outputStream().use(f) }
    private fun flat(name: String, b: Bitmap) = shared(name) { o -> PdfDocument().apply { val p = startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create()); p.canvas.drawBitmap(b, null, Rect(0, 0, 595, 841), Paint(Paint.FILTER_BITMAP_FLAG)); finishPage(p); writeTo(o); close() } }
    /** A PDF without a single word in it, a photo and a screenshot: the code is read, and without a code the print. Then the page shows a sleeper coach with the berth lit. */
    @Test fun ticketsThatArePictures() { open(); main { ui.open = true }; val turned = printed(true).let { Bitmap.createBitmap(it, 0, 0, it.width, it.height, Matrix().apply { postRotate(7f) }, true) }
        val l = listOf("code.pdf" to flat("code.pdf", printed(true)), "print.pdf" to flat("print.pdf", printed(false)), "screen.png" to shared("screen.png") { printed(false, 1080).compress(Bitmap.CompressFormat.PNG, 100, it) }, "photo.jpg" to shared("photo.jpg") { turned.compress(Bitmap.CompressFormat.JPEG, 70, it) })
        for ((n, f) in l) { val t0 = System.currentTimeMillis(); val x = wait { Importer.file(ctx, Uri.fromFile(f)) }; assertTrue("$n: $x", x is Importer.Result.Added); android.util.Log.i("RailcometTime", "$n read in ${System.currentTimeMillis() - t0} ms"); until("$n is a ticket") { "4512345691" in pnrs() }; val k = Repo.tickets.value.single { it.pnr == "4512345691" }
            assertEquals(n, listOf("12637", "2027-01-05", "MS", "MDU", "SL"), listOf(k.train, k.date, k.from, k.to, k.cls)); assertEquals(n, "21:40", k.dep); assertEquals(n, listOf("S1 40"), k.seats()); assertEquals(n, Spot.SU, k.where(k.seat)!!.spot); assertEquals(n, if (n == "print.pdf" || n == "screen.png") "scan" else "pdf", k.from_)
            val i = Inside.of(k); assertTrue(n, i.coach!!.sleeps); assertEquals(n, 40, i.no)
            main { act.imported(x) }; until("$n: its page") { Nav.page.p == P.TICKET && Nav.page.a == k.id }; see("Coach S1, berth 40"); if (k.from_ == "scan") see("compare the PNR"); if (n == "print.pdf" || n == "photo.jpg") { calm(); shot("bring-picture-${n.substringBefore('.')}"); fine(n) }
            if (n == "photo.jpg") { find("Show the original ticket"); tap("Show the original ticket"); see("Two fingers make it larger"); Thread.sleep(800); shot("bring-picture-original"); tap("Close"); go(P.TICKETS); calm(); shot("bring-picture-list") }
            wait { k.pdf?.let { Vault.drop(ctx, it) }; Repo.drop("ticket", k.id) }; until("$n is gone") { "4512345691" !in pnrs() }; f.delete() } }
    /** Forwarded, photographed or shown in dark mode: the code is read all the same, and exactly. */
    @Test fun codesInBadPictures() {
        val whole = Scan.quick(printed(true)).single { "PNR" in it }; assertTrue(whole, "4512345691" in whole && "S1/40" in whole)
        fun draw(w: Int, h: Int, back: Int, f: (Canvas) -> Unit) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { it.eraseColor(back); f(Canvas(it)) }
        val soft = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        fun jpeg(b: Bitmap, q: Int): Bitmap { val o = java.io.ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.JPEG, q, o); return android.graphics.BitmapFactory.decodeByteArray(o.toByteArray(), 0, o.size()) }
        fun sized(b: Bitmap, w: Int) = Bitmap.createScaledBitmap(b, w, b.height * w / b.width, true)
        val p = printed(true)
        val dark = draw(p.width, p.height, -1) { c -> c.drawBitmap(p, 0f, 0f, Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(floatArrayOf(-1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f)) }) }
        val tilted = draw(p.width, p.height, 0xff667080.toInt()) { c -> val w = p.width.toFloat(); val h = p.height.toFloat(); c.drawBitmap(p, Matrix().apply { setPolyToPoly(floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h), 0, floatArrayOf(w * .1f, h * .03f, w * .97f, h * .12f, w * .9f, h * .95f, w * .02f, h * .88f), 0, 4) }, soft) }
        val turned = Bitmap.createBitmap(p, 0, 0, p.width, p.height, Matrix().apply { postRotate(143f) }, true); val small = sized(p, 720); val twice = sized(jpeg(sized(jpeg(sized(p, 1000), 40), 860), 40), 1400)
        val pale = draw(p.width, p.height, -1) { c -> c.drawBitmap(p, 0f, 0f, Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(floatArrayOf(.2f, 0f, 0f, 0f, 140f, 0f, .2f, 0f, 0f, 140f, 0f, 0f, .2f, 0f, 140f, 0f, 0f, 0f, 1f, 0f)) }) }
        val bad = listOf("dark" to dark, "tilted" to tilted, "turned" to turned, "small" to small, "forwarded twice" to twice, "pale" to pale).mapNotNull { (n, b) -> val t0 = System.currentTimeMillis(); val l = Scan.codes(b).filter { "PNR" in it }; android.util.Log.i("RailcometTime", "code, $n: ${System.currentTimeMillis() - t0} ms"); if (l == listOf(whole)) null else "$n: $l" }; assertEquals(emptyList<String>(), bad)
        // Nothing but an advertisement: every look is taken, and nothing is made up.
        val t1 = System.currentTimeMillis(); assertEquals(listOf("https://example.org/an-advertisement"), Scan.codes(printed(false))); val took = System.currentTimeMillis() - t1
        android.util.Log.i("RailcometTime", "code, none of a ticket: $took ms"); assertTrue("a page without a ticket's code took $took ms", took < 6000); assertEquals("the reader without native code", whole, Scan.old(printed(true)).single { "PNR" in it })
        open(); val f = shared("dark.png") { dark.compress(Bitmap.CompressFormat.PNG, 100, it) }; val x = wait { Importer.file(ctx, Uri.fromFile(f)) }; assertTrue("$x", x is Importer.Result.Added); until("the ticket") { "4512345691" in pnrs() }; assertEquals(listOf("S1 40"), Repo.tickets.value.single { it.pnr == "4512345691" }.seats())
    }
    /** The ticket was here before, checked by its PNR, and the answer said only "CNF": a sleeper coach without a light. The paper added afterwards lights the berth up, and another bare answer does not put it out. */
    @Test fun thePaperLightsTheBerthUp() { open(); main { ui.open = true }; val none = Pnr("12637", "PANDIAN SF EXP", "2027-01-05", "MS", "MDU", "SL", false, listOf(PnrRider("CNF", "CNF")));
        fun mine() = Repo.tickets.value.single { it.pnr == "4512345691" }
        fun lit() = Inside.of(mine()).no
        wait { Repo.saveTicket(Ticket("pnr-4512345691", "4512345691", importedAt = Instant.now().minusSeconds(900).toString()).checked(none, Instant.now().minusSeconds(600).toString(), "Loko")) }; until("the ticket") { "4512345691" in pnrs() }; assertNull(lit()); go(P.TICKET, "pnr-4512345691"); see("Add your coach and berth"); not("In first class"); shot("bring-dark"); fine("a berth nobody named")
        val f = flat("late.pdf", printed(true, coach = "S4", no = 79, word = "SIDE LOWER")); val x = wait { Importer.file(ctx, Uri.fromFile(f)) }; assertTrue("$x", x is Importer.Result.Added && x.merged); until("the berth") { lit() == 79 }; main { act.imported(x) }; see("Coach S4, berth 79"); not("Add your coach and berth"); calm(); shot("bring-lit"); fine("the berth from the paper")
        Fake.pnr = none.copy(chart = true); find("Check the PNR now"); tap("Check the PNR now"); until("the answer") { mine().chart == true }; assertEquals(79, lit()); up(); find("This is the seat from your booking")
        // What an older version had already lost comes back from the paper on this phone, without its owner doing anything.
        wait { Repo.changeTicket(mine().id) { k -> k.copy(riders = listOf(Rider(booking = "CNF", current = "CNF", nth = 1))) } }; until("the berth is lost") { lit() == null }; wait { Importer.again(ctx) }; until("the berth is back") { lit() == 79 }; f.delete() }
    /** The answer says "CNF 79" and leaves the coach out. The berth is lit all the same, and the paper kept on this phone adds the coach without its owner doing anything. */
    @Test fun aNumberWithoutItsCoachIsLit() { open(); main { ui.open = true }; val odd = Pnr("12637", "PANDIAN SF EXP", "2027-01-05", "MS", "MDU", "SL", false, listOf(PnrRider("CNF 79", "CNF 79")))
        fun mine() = Repo.tickets.value.single { it.pnr == "4512345691" }
        wait { Repo.saveTicket(Ticket("pnr-4512345691", "4512345691", importedAt = Instant.now().minusSeconds(900).toString()).checked(odd, Instant.now().minusSeconds(600).toString(), "Loko")) }; until("the ticket") { "4512345691" in pnrs() }; go(P.TICKETS); see("Confirmed, number 79"); calm(); shot("bring-number-list"); assertEquals(79, Inside.of(mine()).no); go(P.TICKET, "pnr-4512345691"); see("but not your coach", "Add your coach and berth"); find("Where you sit"); calm(); shot("bring-number-alone"); fine("a number alone")
        val f = flat("kept.pdf", printed(true, coach = "S4", no = 79, word = "SIDE LOWER")); val x = wait { Importer.file(ctx, Uri.fromFile(f)) }; assertTrue("$x", x is Importer.Result.Added && x.merged); until("the coach") { mine().seat?.coach == "S4" }
        wait { Repo.changeTicket(mine().id) { it.copy(riders = listOf(Rider(booking = "CNF 79", current = "CNF 79", nth = 1))) } }; until("as 1.0.7 left it") { mine().seat == null }; wait { Importer.again(ctx) }; until("the coach is back") { mine().seat?.let { it.coach to it.no } == "S4" to 79 }
        Fake.pnr = odd.copy(chart = true); find("Check the PNR now"); tap("Check the PNR now"); until("the answer") { mine().chart == true }; assertEquals("S4" to 79, mine().seat?.let { it.coach to it.no }); up(); see("Coach S4, berth 79"); calm(); shot("bring-number-paper"); go(P.TICKETS); calm(); shot("bring-number-list-lit"); f.delete() }
    /** The light stands on the right berth from one end of a coach to the other. */
    @Test fun everyCornerOfACoach() { open(); main { ui.open = true }; for ((c, cls, n) in listOf(Triple("S4", "SL", 1), Triple("S4", "SL", 8), Triple("S4", "SL", 38), Triple("S4", "SL", 72), Triple("S4", "SL", 79), Triple("S4", "SL", 80), Triple("B2", "3A", 71), Triple("A1", "2A", 6))) {
        wait { Repo.saveTicket(Made.TICKET.copy(id = "c$c$n", pnr = null, train = "12637", trainName = "Pandian Express", date = "2027-01-05", cls = cls, riders = listOf(Rider(current = "CNF/$c/$n")))) }; go(P.TICKET, "c$c$n"); see("Coach $c, berth $n"); shot("bring-corner-$c-$n"); wait { Repo.drop("ticket", "c$c$n") } } }
    /** A picture that is no ticket stays a paper, and one that is shared as a ticket is one. */
    @Test fun picturesOfOtherThings() { open(); val auth = ctx.packageName + ".files"; val had = Repo.papers.value.size; val cat = shared("cat.png") { Bitmap.createBitmap(900, 700, Bitmap.Config.ARGB_8888).apply { eraseColor(0xff88aa66.toInt()); Canvas(this).drawText("Library card 2231 0098 7712", 80f, 300f, Paint().apply { textSize = 40f }) }.compress(Bitmap.CompressFormat.PNG, 100, it) }; val slip = shared("slip.png") { printed(true).compress(Bitmap.CompressFormat.PNG, 100, it) }
        val r = wait { Importer.take(ctx, Importer.Gift(null, listOf(cat, slip).map { FileProvider.getUriForFile(ctx, auth, it) }, "image/*")) }; assertTrue("$r", r is Importer.Result.Added); until("both are where they belong") { Repo.papers.value.size == had + 1 && "4512345691" in pnrs() }; val k = wait { Importer.take(ctx, Importer.Gift(null, listOf(FileProvider.getUriForFile(ctx, auth, cat)), "image/*")) }; assertEquals(1, (k as Importer.Result.Kept).count); cat.delete(); slip.delete() }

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
        calm(); copy(history); find("Paste what I copied"); shot("bring-irctc-2"); fine("the rest of the way"); tap("Paste what I copied"); until("the tickets") { pnrs() == setOf("4512345671", "4512345672") }; until("the app to open them") { Nav.page.p == P.TICKETS }; go(P.IRCTC); find("never asks for your password"); find("Sign out at IRCTC"); shot("bring-irctc-3"); fine("the promise")
    }
    @Test fun theRestFromThePnr() {
        Fake.pnr = Pnr("12635", "Vaigai Express", "2027-01-05", "MS", "MDU", "2S", false, listOf(PnrRider("CNF", "CNF", "D5", "11"))); open(); main { ui.open = true }; act.startActivity(Intent(act, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Ticket booked. PNR: 4512345661. Have a nice trip")); until("the form") { Nav.page.p == P.EDIT }; see("Still needed"); find("Fill in the rest from the PNR"); assertEquals("not before somebody taps", 0, Fake.asked.count { it.startsWith("/v1/pnr") }); shot("bring-pnr"); fine("the form"); tap("Fill in the rest from the PNR")
        until("the button to save") { !words().any { "Still needed" in it } }; tap("Save the ticket"); until("the ticket") { Repo.tickets.value.singleOrNull()?.train == "12635" }; val k = Repo.tickets.value.single(); assertEquals(listOf("4512345661", "2027-01-05", "MS", "MDU", "2S"), listOf(k.pnr, k.date, k.from, k.to, k.cls)); assertEquals(listOf("D5 11"), k.seats()); assertEquals(1, Fake.asked.count { it.startsWith("/v1/pnr") })
    }
    @Test fun aPnrTheServiceDoesNotKnow() { open(); main { ui.open = true }; go(P.EDIT); find("10 digits"); wait { Importer.text("PNR 4512345661 Train No. 12635", "share") }.let { r -> main { act.imported(r) } }; find("Fill in the rest from the PNR"); tap("Fill in the rest from the PNR"); find("Not accepted"); assertEquals("what was known stays", "12635", Repo.tickets.value.single().train) }
}
