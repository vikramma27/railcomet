package io.github.vikramma27.railcomet.trip

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.os.Build
import android.os.ParcelFileDescriptor
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.multi.qrcode.QRCodeMultiReader
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import railcomet.core.*
import java.io.File
import java.nio.ByteBuffer
import java.time.Instant
import zxingcpp.BarcodeReader

/**
 * Reads a ticket that is only a picture: a scan, a flattened PDF, a photo or a screenshot. The square code on a ticket holds the whole booking, so it is read
 * first; the printed words are read when there is no code or when it leaves something open. Both happen on this phone, and neither library talks to anybody.
 */
object Scan {
    private const val WIDE = 1800; private const val PAGES = 6; private const val LONG = 3200; private val turn = Mutex()

    /** Nothing about the journey or about anybody's place is missing. */
    fun whole(k: Ticket) = k.complete && k.riders.isNotEmpty() && k.riders.all { r -> r.booked?.let { it.seated || it.stand == Stand.GONE } == true }

    suspend fun tickets(c: Context, data: ByteArray, r: TicketReader, now: Instant): List<Ticket> = withContext(Dispatchers.Default) { turn.withLock {
        try {
            val n = if (Importer.pdf(data)) pages(c, data) else 1; if (n == 0) return@withLock emptyList()
            // Page by page, because several large pictures at once can be too much for a phone.
            val code = (0 until n).map { i -> page(c, data, i)?.let { b -> codes(b) { r.read(it, "pdf", now) != null }.mapNotNull { r.read(it, "pdf", now) }.also { b.recycle() } }.orEmpty() }; val from = code.flatten()
            if (from.isNotEmpty() && from.all(::whole)) return@withLock from.groupBy { it.pnr }.map { (_, l) -> l.reduce { a, b -> TicketReader.merge(a, b) } }
            val look = (0 until n).filter { from.isEmpty() || code[it].any { k -> !whole(k) } }; val said = words(c, data, look, r, now).map { it.copy(from_ = "scan") }
            from.map { k -> said.firstOrNull { it.pnr == k.pnr }?.let { join(k, it) } ?: k } + said.filter { s -> from.none { it.pnr == s.pnr } }.takeIf { from.isEmpty() }.orEmpty()
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { emptyList() } catch (e: OutOfMemoryError) { emptyList() } catch (e: UnsatisfiedLinkError) { emptyList() }
    } }
    /** The code knows how it was booked, the paper also how it stands on the day it was printed. */
    private fun join(code: Ticket, paper: Ticket): Ticket { val m = TicketReader.merge(paper, code); return if (paper.riders.size != code.riders.size) m else m.copy(riders = m.riders.mapIndexed { i, x -> x.copy(current = x.current ?: paper.riders[i].current) }) }

    private fun <T> render(c: Context, data: ByteArray, f: (PdfRenderer) -> T): T { val file = File.createTempFile("scan", ".pdf", c.cacheDir); try { file.writeBytes(data); return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> file.delete(); PdfRenderer(fd).use(f) } } finally { file.delete() } }
    private fun pages(c: Context, data: ByteArray) = render(c, data) { minOf(it.pageCount, PAGES) }
    private fun page(c: Context, data: ByteArray, i: Int): Bitmap? = if (Importer.pdf(data)) render(c, data) { d -> d.openPage(i).use { p -> val h = (WIDE.toLong() * p.height / p.width).toInt().coerceIn(1, 2 * LONG); Bitmap.createBitmap(WIDE, h, Bitmap.Config.ARGB_8888).also { it.eraseColor(-1); p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT) } } } else picture(data)
    /** Upright, and neither too large for the phone nor too small for the reader. */
    private fun picture(d: ByteArray): Bitmap? {
        fun size(w: Int, h: Int): Float { val k = LONG / maxOf(w, h).toFloat(); return if (k < 1) k else if (w < 1400) minOf(k, 1400f / w, 3f) else 1f }
        if (Build.VERSION.SDK_INT >= 28) return ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(d))) { x, info, _ -> x.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; val k = size(info.size.width, info.size.height); x.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1)) }.plain()
        val q = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(d, 0, d.size, q); if (q.outWidth <= 0) return null
        val b = BitmapFactory.decodeByteArray(d, 0, d.size, BitmapFactory.Options().apply { inSampleSize = generateSequence(1) { it * 2 }.first { maxOf(q.outWidth, q.outHeight) / it <= 2 * LONG } }) ?: return null; val k = size(b.width, b.height)
        val way = when (runCatching { ExifInterface(d.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f }
        return Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postScale(k, k); postRotate(way) }, true).plain()
    }
    private fun Bitmap.plain() = if (config == Bitmap.Config.ARGB_8888) this else copy(Bitmap.Config.ARGB_8888, false)

    /**
     * Every square code on a page, until one is a ticket: an advertisement on it has a code too. Each look costs more than the one before, so a clear picture
     * is done after the first. A code carries its own check, so what is read is what was printed, or nothing is read at all.
     */
    internal fun codes(b: Bitmap, ticket: (String) -> Boolean = { "PNR" in it }): List<String> {
        if (!native) return old(b); val out = LinkedHashSet<String>(); out += quick(b); if (!native) return old(b); if (out.any(ticket)) return out.toList()
        // A small, blurred or far away code: larger, first with sharper edges. A phone without room for that goes on without it.
        try { val w = b.width; val h = b.height; val p = ByteArray(w * h); val row = IntArray(w); for (y in 0 until h) { b.getPixels(row, 0, w, 0, y, w, 1); for (x in 0 until w) { val c = row[x]; p[y * w + x] = (((c shr 16 and 255) * 77 + (c shr 8 and 255) * 150 + (c and 255) * 29) shr 8).toByte() } }
            val (q, nw, nh) = Clear.larger(p, w, h, Clear.times(w, h)); out += grey(Clear.sharper(q, nw, nh), nw, nh); if (out.any(ticket)) return out.toList(); if (nw != w) out += grey(q, nw, nh) } catch (e: OutOfMemoryError) { }
        return out.toList()
    }
    /** ZXing-C++ also finds codes that are turned, tilted, bent, or white on black. */
    internal fun quick(b: Bitmap): List<String> = try { BarcodeReader(BarcodeReader.Options(formats = setOf(BarcodeReader.Format.QR_CODE), tryHarder = true, tryRotate = true, tryInvert = true, tryDownscale = true)).read(b).mapNotNull { it.text } } catch (e: Exception) { emptyList() } catch (e: LinkageError) { native = false; emptyList() }
    @Volatile private var native = true
    private fun grey(p: ByteArray, w: Int, h: Int): List<String> { val b = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8); try { if (b.rowBytes == w) b.copyPixelsFromBuffer(ByteBuffer.wrap(p)) else { val all = ByteBuffer.allocate(b.rowBytes * h); for (y in 0 until h) { all.position(y * b.rowBytes); all.put(p, y * w, w) }; all.rewind(); b.copyPixelsFromBuffer(all) }; return quick(b) } finally { b.recycle() } }
    /** The reader without native code, for a phone on which the other one does not start. */
    internal fun old(b: Bitmap): List<String> = try { val p = IntArray(b.width * b.height); b.getPixels(p, 0, b.width, 0, 0, b.width, b.height); val s = RGBLuminanceSource(b.width, b.height, p); val how = mapOf(DecodeHintType.TRY_HARDER to true)
        listOf(HybridBinarizer(s), GlobalHistogramBinarizer(s)).flatMap { z -> runCatching { QRCodeMultiReader().decodeMultiple(BinaryBitmap(z), how).mapNotNull { it.text } }.getOrDefault(emptyList()) }.distinct() } catch (e: OutOfMemoryError) { emptyList() }

    /** Where the shapes of the letters lie. The reader wants them as a file. */
    private fun letters(c: Context): File {
        val home = File(c.noBackupFilesDir, "tess"); val f = File(home, "tessdata/eng.traineddata"); val size = c.assets.openFd("tess/tessdata/eng.traineddata").use { it.length }
        if (f.length() != size) { f.parentFile!!.mkdirs(); val half = File(f.path + ".new"); c.assets.open("tess/tessdata/eng.traineddata").use { i -> half.outputStream().use { i.copyTo(it) } }; check(half.renameTo(f)) }; return home
    }
    /** Four ways to look at a picture with coloured boxes: loose words or one block, each with a border between ink and paper of its own for every spot, and with one for the whole picture. */
    private val LOOKS = listOf(TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT to "2", TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK to "2", TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT to "0", TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK to "0")
    /**
     * The words of a picture and where they stand, read again in another way until [enough] says that nothing more will come of it.
     * Null when this phone cannot read it just now.
     */
    suspend fun looks(c: Context, data: ByteArray, enough: (List<List<Ink>>) -> Boolean): List<List<Ink>>? = withContext(Dispatchers.Default) { turn.withLock {
        try {
            val raw = picture(data) ?: return@withLock emptyList(); val k = 2000f / maxOf(raw.width, raw.height); val b = Bitmap.createScaledBitmap(raw, (raw.width * k).toInt().coerceAtLeast(1), (raw.height * k).toInt().coerceAtLeast(1), true); if (b !== raw) raw.recycle()
            val api = TessBaseAPI(); try {
                check(api.init(letters(c).path, "eng", TessBaseAPI.OEM_LSTM_ONLY)); val out = ArrayList<List<Ink>>()
                for ((mode, edge) in LOOKS) { ensureActive(); api.pageSegMode = mode; api.setVariable("thresholding_method", edge); api.setImage(b); api.utF8Text; val l = ArrayList<Ink>(); val word = TessBaseAPI.PageIteratorLevel.RIL_WORD
                    api.resultIterator?.let { i -> i.begin(); do { val s = i.getUTF8Text(word)?.trim(); if (!s.isNullOrEmpty() && i.confidence(word) >= 20) i.getBoundingRect(word).let { r -> l += Ink(s, r.left.toFloat(), r.top.toFloat(), r.width().toFloat(), r.height().toFloat()) } } while (i.next(word)); i.delete() }
                    api.clear(); out += l; if (enough(out)) break }
                out
            } finally { api.recycle(); b.recycle() }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null } catch (e: OutOfMemoryError) { null } catch (e: UnsatisfiedLinkError) { null }
    } }

    private val RAIL = Regex("(?i)PNR|IRCTC|Reservation|Train|CNF|RAC\\b|WL\\b")
    private fun words(c: Context, data: ByteArray, at: List<Int>, r: TicketReader, now: Instant): List<Ticket> {
        val home = letters(c); val api = TessBaseAPI(); try {
            check(api.init(home.path, "eng", TessBaseAPI.OEM_LSTM_ONLY)); api.setVariable("preserve_interword_spaces", "1")
            // One look sees the page as a block of lines, which keeps tables together. The others look for columns, and cost time, so they are for pages about trains only.
            fun read(mode: Int) = at.map { i -> page(c, data, i)?.let { b -> api.pageSegMode = mode; api.setImage(b); val s = api.utF8Text.orEmpty(); api.clear(); b.recycle(); TicketReader.mend(s) }.orEmpty() }
            fun score(l: List<Ticket>) = l.sumOf(r::known)
            val one = read(TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK); var best = r.pdf(one, now); if (best.isNotEmpty() && best.all(::whole)) return best; if (one.none { RAIL.containsMatchIn(it) }) return best
            for (m in listOf(TessBaseAPI.PageSegMode.PSM_SINGLE_COLUMN, TessBaseAPI.PageSegMode.PSM_AUTO)) { val l = r.pdf(read(m), now); if (score(l) > score(best)) best = l; if (best.isNotEmpty() && best.all(::whole)) break }
            return best
        } finally { api.recycle() }
    }
}
