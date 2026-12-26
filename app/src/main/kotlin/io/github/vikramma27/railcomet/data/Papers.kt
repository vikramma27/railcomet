package io.github.vikramma27.railcomet.data

import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import railcomet.core.NewsItem
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** Reads the public news feed about special trains, straight from the phone. */
object Papers {
    private const val FEED = "https://news.google.com/rss/search?q=%22Southern+Railway%22+special+train+when:7d&hl=en-IN&gl=IN&ceid=IN:en"
    suspend fun fetch(): List<NewsItem>? = withContext(Dispatchers.IO) {
        runCatching { val c = URL(FEED).openConnection() as HttpURLConnection; c.connectTimeout = 12_000; c.readTimeout = 20_000; try { if (c.responseCode != 200) null else c.inputStream.use { read(it) } } finally { c.disconnect() } }.getOrNull()
    }
    fun read(s: java.io.InputStream): List<NewsItem> {
        val p = Xml.newPullParser(); p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false); p.setInput(s, null); val out = ArrayList<NewsItem>(); var title = ""; var link = ""; var date = ""; var paper = ""; var inside = false
        while (p.next() != XmlPullParser.END_DOCUMENT && out.size < 60) when (p.eventType) {
            XmlPullParser.START_TAG -> when (p.name) { "item" -> { inside = true; title = ""; link = ""; date = ""; paper = "" }; "title" -> if (inside) title = p.nextText(); "link" -> if (inside) link = p.nextText(); "pubDate" -> if (inside) date = p.nextText(); "source" -> if (inside) paper = p.nextText() }
            XmlPullParser.END_TAG -> if (p.name == "item") { inside = false; val at = runCatching { ZonedDateTime.parse(date, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant() }.getOrNull(); if (title.isNotBlank() && at != null && link.startsWith("https://")) out += NewsItem(id(link), title.removeSuffix(" - $paper").trim(), paper.ifBlank { "News" }, link, at.toString()) }
        }
        return out
    }
    private fun id(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
}
