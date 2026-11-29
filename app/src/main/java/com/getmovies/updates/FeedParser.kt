package com.getmovies.updates

import android.text.Html
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale

/** One entry exactly as a feed describes it. */
class Entry {
    var title = ""
    var link = ""
    var summary = ""
    var content = ""
    var image = ""
    var time = 0L
    var videoId = ""
}

/** Reads both RSS (news sites) and Atom (YouTube) feeds. */
object FeedParser {
    fun parse(bytes: ByteArray, limit: Int = 25): List<Entry> {
        var start = 0
        // Skip a byte-order mark or blank lines that would upset the parser.
        while (start < bytes.size && bytes[start] != '<'.code.toByte()) start++
        val result = ArrayList<Entry>()
        try {
            val p = Xml.newPullParser()
            // Keep prefixes such as "media:content" in the tag names.
            p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            try {
                p.setFeature("http://xmlpull.org/v1/doc/features.html#relaxed", true)
            } catch (_: Exception) {
            }
            p.setInput(ByteArrayInputStream(bytes, start, bytes.size - start), null)
            var entry: Entry? = null
            var event = p.eventType
            while (event != XmlPullParser.END_DOCUMENT && result.size < limit) {
                if (event == XmlPullParser.START_TAG) {
                    val name = p.name.lowercase(Locale.US)
                    val e = entry
                    if (name == "item" || name == "entry") {
                        entry = Entry()
                    } else if (e != null) {
                        when (name) {
                            "title" -> e.title = clean(text(p))
                            "link" -> {
                                val href = p.getAttributeValue(null, "href")
                                if (href != null) {
                                    val rel = p.getAttributeValue(null, "rel")
                                    if (rel == null || rel == "alternate") e.link = href.trim()
                                } else {
                                    val t = text(p).trim()
                                    if (t.isNotEmpty()) e.link = t
                                }
                            }
                            "description", "summary", "media:description" -> {
                                val raw = text(p)
                                if (e.summary.isEmpty()) {
                                    if (e.image.isEmpty()) e.image = firstImage(raw)
                                    e.summary = clean(raw)
                                }
                            }
                            "content:encoded", "content" -> e.content = text(p)
                            "pubdate", "published", "dc:date" -> e.time = date(text(p))
                            "updated" -> {
                                val t = date(text(p))
                                if (e.time == 0L) e.time = t
                            }
                            "media:content", "media:thumbnail", "enclosure" -> {
                                val url = p.getAttributeValue(null, "url") ?: ""
                                val type = p.getAttributeValue(null, "type") ?: ""
                                val medium = p.getAttributeValue(null, "medium") ?: ""
                                val picture = name == "media:thumbnail" || medium == "image" ||
                                    type.startsWith("image") || looksLikeImage(url)
                                if (picture && e.image.isEmpty() && url.isNotEmpty()) e.image = url
                            }
                            "yt:videoid" -> e.videoId = text(p).trim()
                        }
                    }
                } else if (event == XmlPullParser.END_TAG) {
                    val name = p.name.lowercase(Locale.US)
                    val e = entry
                    if ((name == "item" || name == "entry") && e != null) {
                        finish(e)
                        if (e.title.isNotEmpty() && e.link.startsWith("http")) result.add(e)
                        entry = null
                    }
                }
                event = p.next()
            }
        } catch (ex: Exception) {
            // A broken tail should not throw away the entries already read.
            if (result.isEmpty()) throw ex
        }
        return result
    }

    private fun finish(e: Entry) {
        if (e.image.isEmpty()) e.image = firstImage(e.content)
        if (e.summary.length < 40 && e.content.isNotEmpty()) e.summary = clean(e.content)
        e.summary = shorten(e.summary, 700)
        if (e.image.startsWith("//")) e.image = "https:" + e.image
        e.image = e.image.replaceFirst("http://", "https://")
        e.content = ""
    }

    /** All the text inside the current tag, leaving the parser on its closing tag. */
    private fun text(p: XmlPullParser): String {
        val out = StringBuilder()
        var depth = 1
        while (depth > 0) {
            when (p.next()) {
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.TEXT -> out.append(p.text)
                XmlPullParser.END_DOCUMENT -> depth = 0
            }
        }
        return out.toString()
    }

    fun clean(html: String): String {
        if (html.isEmpty()) return ""
        val noScript = html.replace(Regex("(?is)<(script|style|figure|figcaption)[^>]*>.*?</\\1>"), " ")
        return Html.fromHtml(noScript, Html.FROM_HTML_MODE_LEGACY).toString()
            .replace("￼", " ")
            .replace(' ', ' ')
            .replace(Regex("The post .{0,300}? appeared first on .{0,100}?\\."), "")
            .replace(Regex("\\[(…|\\.\\.\\.)]"), "…")
            .replace(Regex("[ \\t\\r]+"), " ")
            .replace(Regex(" ?\\n[ \\n]*"), "\n\n")
            .trim()
    }

    private fun shorten(s: String, max: Int): String {
        if (s.length <= max) return s
        val cut = s.substring(0, max)
        val stop = cut.lastIndexOf(". ")
        return if (stop > max / 2) cut.substring(0, stop + 1) else cut.substringBeforeLast(' ') + "…"
    }

    private fun looksLikeImage(url: String) =
        Regex("(?i)\\.(jpe?g|png|webp)(\\?.*)?$").containsMatchIn(url)

    private fun firstImage(html: String): String =
        Regex("(?i)<img[^>]+src=[\"'](https?://[^\"']+)[\"']").find(html)
            ?.groupValues?.get(1)?.replace("&amp;", "&")
            ?.takeUnless { it.contains("pixel") || it.contains("feedburner") } ?: ""

    private val patterns = listOf(
        "EEE, dd MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm:ss zzz",
        "EEE, dd MMM yyyy HH:mm Z",
        "dd MMM yyyy HH:mm:ss Z",
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd"
    )

    fun date(s: String): Long {
        val t = s.trim()
        for (pattern in patterns) {
            val position = ParsePosition(0)
            val d = SimpleDateFormat(pattern, Locale.US).parse(t, position)
            if (d != null && position.index > 0) return d.time
        }
        return 0L
    }
}
