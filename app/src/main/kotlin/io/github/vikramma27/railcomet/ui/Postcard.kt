package io.github.vikramma27.railcomet.ui

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import io.github.vikramma27.railcomet.R
import io.github.vikramma27.railcomet.data.Repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import railcomet.core.*
import java.io.File
import kotlin.math.cos

/** A picture of a finished journey, made on the phone. It shows the line, the facts and who reported them, and nothing about the traveller. */
object Postcard {
    suspend fun share(act: Activity, x: Train, s: Status, facts: List<Pair<String, String>>, who: String) {
        val f = withContext(Dispatchers.IO) { val b = draw(act, x, s, facts, who); File(act.cacheDir, "shared").apply { mkdirs() }.resolve("journey.png").also { o -> o.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } }
        val u = FileProvider.getUriForFile(act, act.packageName + ".files", f); act.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, u).apply { clipData = ClipData.newRawUri(null, u) }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
    }
    private fun draw(act: Activity, x: Train, s: Status, facts: List<Pair<String, String>>, who: String): Bitmap {
        val w = 1080; val h = 1350; val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b); val q = Paint(Paint.ANTI_ALIAS_FLAG); val face = ResourcesCompat.getFont(act, if (Lang.tamil) R.font.anek_tamil else R.font.anek_latin) ?: Typeface.DEFAULT
        q.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), intArrayOf(0xff050b18.toInt(), 0xff10233f.toInt(), 0xff0b1728.toInt()), null, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), q); q.shader = null
        fun text(t: String, y: Float, size: Float, color: Int, bold: Boolean, lines: Int = 2, left: Float = 72f, wide: Int = w - 144): Float { val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(face, if (bold) Typeface.BOLD else Typeface.NORMAL); textSize = size; this.color = color }; val l = StaticLayout.Builder.obtain(t, 0, t.length, p, wide).setAlignment(Layout.Alignment.ALIGN_NORMAL).setMaxLines(lines).setEllipsize(android.text.TextUtils.TruncateAt.END).build(); c.save(); c.translate(left, y); l.draw(c); c.restore(); return y + l.height }
        Repo.route(x)?.let { r -> val pts = (0..240).map { r.at(r.length * it / 240) }; val k = cos(Math.toRadians(pts[0][0])); val xs = pts.map { it[1] * k }; val ys = pts.map { -it[0] }; val sx = xs.max() - xs.min(); val sy = ys.max() - ys.min(); val z = minOf(760 / sx.coerceAtLeast(.01), 560 / sy.coerceAtLeast(.01)); fun px(i: Int) = (w / 2 + (xs[i] - (xs.max() + xs.min()) / 2) * z).toFloat()
        fun py(i: Int) = (380 + (ys[i] - (ys.max() + ys.min()) / 2) * z).toFloat()
            q.style = Paint.Style.STROKE; q.strokeCap = Paint.Cap.ROUND; for ((th, a) in listOf(40f to 0x18, 18f to 0x40, 7f to 0xff)) { q.strokeWidth = th; q.color = (a shl 24) or 0x7fe0ff; for (i in 1..240) c.drawLine(px(i - 1), py(i - 1), px(i), py(i), q) }; q.style = Paint.Style.FILL; for (i in intArrayOf(0, 240)) { q.color = 0xff0b1728.toInt(); c.drawCircle(px(i), py(i), 17f, q); q.color = 0xffffbe3d.toInt(); c.drawCircle(px(i), py(i), 12f, q) } }
        var y = text(x.name, 740f, 78f, -1, true); y = text(trip(x.stops.first().c, x.stops.last().c) + ". " + day(s.start, true), y + 10, 40f, 0xffc8d6ea.toInt(), false); y += 40; val each = (w - 144) / facts.size.coerceAtLeast(1)
        val bottom = facts.mapIndexed { i, (a, v) -> val l = 72f + i * each; text(v, text(a, y, 32f, 0xffaebdd4.toInt(), false, 1, l, each - 20) + 4, 50f, 0xffffd27a.toInt(), true, 2, l, each - 20) }.maxOrNull() ?: y
        text(who, bottom + 40, 32f, 0xffaebdd4.toInt(), false, 3); text(t("Railcomet, an unofficial app", "Railcomet, அதிகாரப்பூர்வமற்ற ஆப்"), h - 100f, 32f, 0xffaebdd4.toInt(), false, 1); return b
    }
}
