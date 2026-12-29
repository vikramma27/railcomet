package io.github.vikramma27.railcomet.trip

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import io.github.vikramma27.railcomet.data.Paper
import io.github.vikramma27.railcomet.data.Repo
import io.github.vikramma27.railcomet.data.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import railcomet.core.*
import java.time.Instant
import java.util.UUID

/** Brings tickets in from a share, a file, copied words or a booking SMS. Nothing leaves the phone. */
object Importer {
    sealed interface Result { data class Added(val id: String, val merged: Boolean) : Result; data class Many(val count: Int, /** How many of them still need something filled in. */ val short: Int = 0, /** Left out because they are over or cancelled. */ val past: Int = 0, /** Left out because the words were not to be trusted. */ val left: Int = 0) : Result; data class Kept(val count: Int) : Result; data class Fill(val draft: Ticket) : Result; data class Failed(val say: String) : Result }
    /** What another app handed over. */
    data class Gift(val text: String?, val files: List<Uri>, val type: String?)
    private const val MAX = 20 * 1024 * 1024; private const val PAGES = 16
    fun size(c: Context, u: Uri) = runCatching { c.contentResolver.query(u, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst()) it.getLong(0) else null } }.getOrNull()
    fun name(c: Context, u: Uri) = runCatching { c.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull() ?: t("Document", "ஆவணம்")
    private fun bytes(c: Context, u: Uri): ByteArray? { if ((size(c, u) ?: 0) > MAX) return null; return runCatching { c.contentResolver.openInputStream(u)?.use { s -> val o = java.io.ByteArrayOutputStream(); val b = ByteArray(65536); while (true) { val n = s.read(b); if (n < 0) break; o.write(b, 0, n); if (o.size() > MAX) return null }; o.toByteArray() } }.getOrNull() }
    /** A picture by its first bytes, whatever the other app calls it. */
    internal fun picture(d: ByteArray): Boolean { val s = { a: Int, b: Int -> d.copyOfRange(a, b).toString(Charsets.ISO_8859_1) }; return d.size > 12 && (s(0, 2) == "\u00ff\u00d8" || s(1, 4) == "PNG" || (s(0, 4) == "RIFF" && s(8, 12) == "WEBP") || s(4, 8) == "ftyp") }
    internal fun pdf(d: ByteArray) = d.size > 4 && d.copyOf(4).toString(Charsets.ISO_8859_1) == "%PDF"
    /** The words of every page, once as they stand on the paper and once in the order of the file. A table is often clear in only one of the two, and which one differs from app to app. Null when a password is needed. */
    private fun words(c: Context, data: ByteArray): List<List<String>>? = try {
        PDFBoxResourceLoader.init(c.applicationContext); PDDocument.load(data).use { d -> listOf(true, false).map { sorted -> val s = PDFTextStripper().apply { sortByPosition = sorted }; (1..minOf(d.numberOfPages, PAGES)).map { p -> s.startPage = p; s.endPage = p; runCatching { s.getText(d) }.getOrDefault("") } } }
    } catch (e: InvalidPasswordException) { null } catch (e: Exception) { emptyList() } catch (e: OutOfMemoryError) { emptyList() }

    /** Files, or else words, that another app handed over. Null when there was nothing in it. */
    suspend fun take(c: Context, g: Gift): Result? {
        if (g.files.isEmpty()) return g.text?.takeIf { it.isNotBlank() }?.let { text(it, "share") }
        val (pics, docs) = g.files.take(20).partition { (c.contentResolver.getType(it) ?: g.type ?: "").startsWith("image/") }; var kept = 0; var bad: Result? = null; val done = ArrayList<Result>()
        suspend fun keep(u: Uri) { val e = paper(c, u); if (e == null) kept++ else bad = Result.Failed(e) }
        // A photo or screenshot of a ticket is a ticket. Every other picture is a paper to keep.
        for (u in pics) { val r = photo(c, u); if (r is Result.Failed) bad = r else if (r != null) done += r else keep(u) }; if (docs.size == 1 && done.isEmpty()) return file(c, docs[0])
        // Of several files, those without a ticket go to the documents. A form for each would be a maze.
        for (u in docs) { val r = file(c, u); if (r is Result.Fill && r.draft.pnr == null) { r.draft.pdf?.let { Vault.drop(c, it) }; keep(u) } else if (r is Result.Failed) bad = r else done += r }
        return if (done.isEmpty()) (if (kept > 0) Result.Kept(kept) else bad) else if (done.size == 1) done[0] else Result.Many(done.sumOf { (it as? Result.Many)?.count ?: 1 }, done.sumOf { (it as? Result.Many)?.short ?: if (it is Result.Fill) 1 else 0 }, done.sumOf { (it as? Result.Many)?.past ?: 0 })
    }
    suspend fun text(s: String, via: String): Result { val x = s.take(60_000); val (l, trap) = withContext(Dispatchers.Default) { TicketReader(Repo.stations).all(x, via, Instant.now()) to TicketReader.trap(x) }
        // Booking apps put their own links under a ticket. A whole ticket that is new here is still taken, with a warning on it, but such words never change a ticket that is already saved.
        if (trap) { val saved = Repo.withTickets { it }.mapNotNull { it.pnr }.toSet(); val whole = l.filter { it.complete && it.riders.isNotEmpty() && !it.cancelled && !it.doubt && it.pnr !in saved }.map { it.copy(from_ = "linked") }; return if (whole.isNotEmpty()) several(whole, "linked").let { r -> val left = l.size - whole.size; if (left == 0) r else if (r is Result.Many) r.copy(left = left) else if (r is Result.Added) Result.Many(1, left = left) else r } else Result.Failed(t("This message carries a link that does not belong to the railway. Such messages are used to steal money. A refund never needs a link, so nothing was read from it.", "இந்தச் செய்தியில் ரயில்வேக்குச் சொந்தமில்லாத இணைப்பு உள்ளது. பணம் திருடப் பயன்படுத்தப்படும் வகை இது. பணம் திரும்பப் பெற இணைப்பு தேவையில்லை; எதுவும் படிக்கப்படவில்லை.")) }
        return several(l, via) }
    /** A list of bookings, such as the history of an account. Journeys that are over, and cancelled ones, are left out unless they are here already. */
    private suspend fun several(l: List<Ticket>, via: String, save: () -> String? = { null }): Result {
        suspend fun one(x: Ticket?): Result { val id = save(); return add(x, id, via).also { if (it is Result.Failed && id != null) Vault.drop(Repo.app, id) } }
        if (l.size < 2) return one(l.firstOrNull())
        val saved = Repo.withTickets { it }.mapNotNull { it.pnr }.toSet(); val last = Instant.now().ist().toLocalDate().minusDays(1); val (past, due) = l.partition { it.pnr !in saved && (it.cancelled || it.day?.isBefore(last) == true) }
        if (due.isEmpty()) return Result.Failed(t("All ${l.size} journeys in it are over or cancelled, so nothing was added.", "இதில் உள்ள ${l.size} பயணங்களும் முடிந்தவை அல்லது ரத்தானவை; எதுவும் சேர்க்கப்படவில்லை."))
        val done = due.map { one(it) }; val good = done.filter { it !is Result.Failed }; return if (good.size < 2) good.firstOrNull() ?: done.first() else Result.Many(good.size, good.count { it is Result.Fill }, past.size)
    }
    suspend fun file(c: Context, u: Uri): Result = withContext(Dispatchers.IO) {
        val data = bytes(c, u) ?: return@withContext Result.Failed(t("This file could not be opened, or it is larger than 20 MB.", "கோப்பைத் திறக்க முடியவில்லை, அல்லது 20 MB-க்கு மேல் உள்ளது."))
        if (picture(data)) return@withContext photo(c, u, data) ?: several(emptyList(), "pdf") { ("pdf-" + UUID.randomUUID()).also { Vault.save(c, it, data) } }
        if (pdf(data)) { val all = tickets(c, data) ?: return@withContext Result.Failed(t("This PDF is locked with a password. Open it in the app it came from, print it to a new PDF there, and share that one.", "இந்த PDF கடவுச்சொல்லால் பூட்டப்பட்டுள்ளது. அது வந்த ஆப்பில் திறந்து, புதிய PDF ஆக அச்சிட்டு, அதைப் பகிரவும்."))
            // Every ticket keeps its own copy, so that deleting one does not take the paper away from the others.
            several(all, "pdf") { ("pdf-" + UUID.randomUUID()).also { Vault.save(c, it, data) } } }
        else { val s = data.toString(Charsets.UTF_8); if (s.count { it == '\uFFFD' } > s.length / 50) Result.Failed(t("Only tickets as PDF, picture or text can be read.", "PDF, படம் அல்லது உரை டிக்கெட்டுகளை மட்டுமே படிக்க முடியும்.")) else text(s, "file") }
    }
    /** The tickets in a PDF or a picture. Null when a password is needed. */
    private suspend fun tickets(c: Context, data: ByteArray): List<Ticket>? { val r = TicketReader(Repo.stations); val now = Instant.now(); if (!pdf(data)) return Scan.tickets(c, data, r, now); val ways = words(c, data) ?: return null
        val told = ways.map { r.pdf(it, now) }.maxByOrNull { l -> l.sumOf(r::known) }.orEmpty()
        // Some PDFs hold only a picture of the ticket, and of some only half can be read as words. Then the page is looked at.
        return if (told.isNotEmpty() && told.all(Scan::whole)) told else { val seen = Scan.tickets(c, data, r, now); if (told.isEmpty()) seen else if (told.size == 1 && told[0].pnr == null) seen.ifEmpty { told } else told.map { k -> seen.firstOrNull { it.pnr == k.pnr }?.let { TicketReader.merge(it, k) } ?: k } }
    }
    /** The tickets in a picture, or null when there is none in it. */
    private suspend fun photo(c: Context, u: Uri, had: ByteArray? = null): Result? = withContext(Dispatchers.IO) { val d = had ?: bytes(c, u)?.takeIf(::picture) ?: return@withContext null; val l = Scan.tickets(c, d, TicketReader(Repo.stations), Instant.now()); if (l.isEmpty()) null else several(l, "pdf") { ("pdf-" + UUID.randomUUID()).also { Vault.save(c, it, d) } } }
    internal suspend fun add(x: Ticket?, pdf: String?, via: String): Result {
        if (x == null) return Result.Fill(Ticket("own-" + UUID.randomUUID(), importedAt = Instant.now().toString(), from_ = via, pdf = pdf))
        // Two messages about one ticket can arrive together, so each works with what the other has saved.
        return Repo.withTickets { all -> join(x, pdf, all) }
    }
    private suspend fun join(x: Ticket, pdf: String?, all: List<Ticket>): Result {
        val old = all.firstOrNull { it.pnr == x.pnr } ?: all.singleOrNull { TicketReader.same(it, x) }; if (old == null && x.riders.isEmpty() && (x.cancelled || x.doubt)) return Result.Failed(t("This message is about a cancellation, and that ticket is not in Railcomet. There is nothing to change.", "இது ஒரு ரத்து பற்றிய செய்தி; அந்த டிக்கெட் Railcomet-இல் இல்லை. மாற்ற எதுவும் இல்லை."))
        val n = (if (old != null) TicketReader.merge(old, x.copy(pdf = pdf)).let { it.copy(pnr = it.pnr ?: x.pnr) } else x.copy(pdf = pdf)); if (old?.pdf != null && pdf != null && old.pdf != pdf) Vault.drop(Repo.app, if (n.pdf == pdf) old.pdf!! else pdf)
        n.pnr?.let(Pass::faint)?.takeIf { it in Repo.memory.value.gone }?.let { m -> Repo.remember { it.copy(gone = it.gone - m) } }
        Repo.keep(n); return if (n.complete) Result.Added(n.id, old != null) else Result.Fill(n)
    }
    /** Tickets that lack a coach or berth although their own paper is on this phone: older versions could lose the place after a PNR check, or could not read it. Each paper is read once more, once for every version of the app. */
    suspend fun again(c: Context) = withContext(Dispatchers.IO) { val today = Instant.now().ist().toLocalDate().minusDays(1)
        for (k in Repo.withTickets { it }) { val id = k.pdf ?: continue; val mark = "$id|${io.github.vikramma27.railcomet.BuildConfig.VERSION_CODE}"; if (!k.placeless || k.pnr == null || k.day?.isBefore(today) == true || mark in Repo.memory.value.reread) continue
            runCatching { Vault.load(c, id)?.let { d -> tickets(c, d) }?.firstOrNull { it.pnr == k.pnr }?.let { p -> Repo.changeTicket(k.id) { it.placed(p) } } }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
            Repo.remember { it.copy(reread = (it.reread + mark).takeLast(40)) } } }
    suspend fun paper(c: Context, u: Uri): String? = withContext(Dispatchers.IO) { val d = bytes(c, u) ?: return@withContext t("This file could not be opened, or it is larger than 20 MB.", "கோப்பைத் திறக்க முடியவில்லை, அல்லது 20 MB-க்கு மேல் உள்ளது."); val mime = c.contentResolver.getType(u) ?: if (pdf(d)) "application/pdf" else "image/*"
        if (mime != "application/pdf" && !mime.startsWith("image/")) return@withContext t("Only PDFs and pictures can be kept here.", "PDF மற்றும் படங்களை மட்டுமே இங்கு வைக்கலாம்."); val id = "doc-" + UUID.randomUUID(); Vault.save(c, id, d); Repo.put("paper", id, Paper.serializer(), Paper(id, name(c, u), mime, d.size.toLong(), Instant.now().toString())); null }
    /** Words may come with styles, several files in one go, and a file that was opened with Railcomet as its address. */
    @Suppress("DEPRECATION") fun shared(i: Intent): Gift = Gift(i.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString(), when (i.action) { Intent.ACTION_VIEW -> listOfNotNull(i.data); Intent.ACTION_SEND_MULTIPLE -> i.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty().filterNotNull(); else -> listOfNotNull(i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)) }, i.type)
}
