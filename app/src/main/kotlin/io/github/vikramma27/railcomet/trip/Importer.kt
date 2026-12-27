package io.github.vikramma27.railcomet.trip

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import io.github.vikramma27.railcomet.data.Paper
import io.github.vikramma27.railcomet.data.Repo
import io.github.vikramma27.railcomet.data.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import railcomet.core.*
import java.time.Instant
import java.util.UUID

/** Brings tickets in from a share, a file or the add-on. Nothing leaves the phone. */
object Importer {
    sealed interface Result { data class Added(val id: String, val merged: Boolean) : Result; data class Fill(val draft: Ticket) : Result; data class Failed(val say: String) : Result }
    private const val MAX = 20 * 1024 * 1024
    fun size(c: Context, u: Uri) = runCatching { c.contentResolver.query(u, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst()) it.getLong(0) else null } }.getOrNull()
    fun name(c: Context, u: Uri) = runCatching { c.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull() ?: t("Document", "ஆவணம்")
    private fun bytes(c: Context, u: Uri): ByteArray? { if ((size(c, u) ?: 0) > MAX) return null; return runCatching { c.contentResolver.openInputStream(u)?.use { s -> val o = java.io.ByteArrayOutputStream(); val b = ByteArray(65536); while (true) { val n = s.read(b); if (n < 0) break; o.write(b, 0, n); if (o.size() > MAX) return null }; o.toByteArray() } }.getOrNull() }
    fun pdfText(c: Context, data: ByteArray): String = runCatching { PDFBoxResourceLoader.init(c.applicationContext); PDDocument.load(data).use { PDFTextStripper().apply { sortByPosition = true; endPage = 4 }.getText(it) } }.getOrDefault("")

    suspend fun text(s: String, via: String): Result = add(TicketReader(Repo.stations).read(s.take(20_000), via, Instant.now()), null, via)
    suspend fun file(c: Context, u: Uri): Result = withContext(Dispatchers.IO) {
        val data = bytes(c, u) ?: return@withContext Result.Failed(t("This file could not be opened, or it is larger than 20 MB.", "கோப்பைத் திறக்க முடியவில்லை, அல்லது 20 MB-க்கு மேல் உள்ளது."))
        if (data.size > 4 && data.copyOf(4).toString(Charsets.ISO_8859_1) == "%PDF") { val id = "pdf-" + UUID.randomUUID(); Vault.save(c, id, data); val x = TicketReader(Repo.stations).read(pdfText(c, data), "pdf", Instant.now()); add(x, id, "pdf") }
        else { val s = data.toString(Charsets.UTF_8); if (s.count { it == '\uFFFD' } > s.length / 50) Result.Failed(t("Only tickets as PDF or text can be read. You can keep a picture in Documents.", "PDF அல்லது உரை டிக்கெட்டுகளை மட்டுமே படிக்க முடியும். படத்தை 'ஆவணங்கள்' பகுதியில் வைக்கலாம்.")) else text(s, "file") }
    }
    private suspend fun add(x: Ticket?, pdf: String?, via: String): Result {
        if (x == null) return Result.Fill(Ticket("own-" + UUID.randomUUID(), importedAt = Instant.now().toString(), from_ = via, pdf = pdf))
        val old = Repo.tickets.value.firstOrNull { it.pnr == x.pnr }; val n = (if (old != null) TicketReader.merge(old, x.copy(pdf = pdf)) else x.copy(pdf = pdf)); if (old?.pdf != null && pdf != null && old.pdf != pdf) Vault.drop(Repo.app, if (n.pdf == pdf) old.pdf!! else pdf)
        Repo.saveTicket(n); return if (n.complete) Result.Added(n.id, old != null) else Result.Fill(n)
    }
    suspend fun paper(c: Context, u: Uri): String? = withContext(Dispatchers.IO) { val d = bytes(c, u) ?: return@withContext t("This file could not be opened, or it is larger than 20 MB.", "கோப்பைத் திறக்க முடியவில்லை, அல்லது 20 MB-க்கு மேல் உள்ளது."); val mime = c.contentResolver.getType(u) ?: if (d.copyOf(4).toString(Charsets.ISO_8859_1) == "%PDF") "application/pdf" else "image/*"
        if (mime != "application/pdf" && !mime.startsWith("image/")) return@withContext t("Only PDFs and pictures can be kept here.", "PDF மற்றும் படங்களை மட்டுமே இங்கு வைக்கலாம்."); val id = "doc-" + UUID.randomUUID(); Vault.save(c, id, d); Repo.put("paper", id, Paper.serializer(), Paper(id, name(c, u), mime, d.size.toLong(), Instant.now().toString())); null }
    @Suppress("DEPRECATION") fun shared(i: Intent): Pair<String?, Uri?> = i.getStringExtra(Intent.EXTRA_TEXT) to (i.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)
}

/** Messages from the optional add-on. Only an app signed with the same key can send them. */
class AddonReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val text = i.getStringExtra("text")?.take(20_000) ?: return; val kind = i.getStringExtra("kind"); val done = goAsync()
        val job = Repo.scope.launch { Repo.ready.await(); if (kind == "sms") { val x = TicketReader(Repo.stations).read(text, "sms", Instant.now()); if (x != null) Importer.text(text, "sms") } else if (kind == "x") Repo.post(text, Instant.ofEpochMilli(i.getLongExtra("at", System.currentTimeMillis()))) }
        Repo.scope.launch { withTimeoutOrNull(9_000) { job.join() }; done.finish() }
    }
}
