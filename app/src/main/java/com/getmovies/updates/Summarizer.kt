package com.getmovies.updates

import android.content.Context
import org.json.JSONObject
import java.util.Locale

/** Makes a short summary by picking the most important sentences. No AI or key needed. */
object Summarizer {
    class Result(val text: String, val full: Boolean)

    private val stop = ("the a an and or but if then than that this these those with without from into onto over under " +
        "about after before between during for of on in at to by as is are was were be been being has have had do does " +
        "did will would can could should may might must not no yes it its he she they them his her their our your you " +
        "we i who whom whose which what when where why how also just more most some any each other such only own same " +
        "so too very said says say will new one two out up down off again further once here there all both few").split(" ").toSet()

    private val junk = Regex(
        "(?i)(subscribe|newsletter|sign up|follow us|click here|read more|all rights reserved|©|advertisement|" +
            "getty images|photo by|photo:|credit:|image credit|privacy policy|cookie|terms of use|affiliate|commission)"
    )

    private val abbrev = Regex("(?:\\b(?:Mr|Mrs|Ms|Dr|St|vs|Inc|Jr|Sr|No|U\\.S|U\\.K)\\.|\\b[A-Z]\\.)$")

    fun label(kind: String) = Tag.label(kind) + " summary"

    fun summarize(c: Context, item: Item, details: Tmdb.Details?, kind: String): Result {
        if (item.isTmdb) return Result(fromTmdb(c, item, details), true)
        val story = fetchStory(item.link)
        val full = story.length >= 400
        val source = if (full) story else item.summary
        val count = when (kind) {
            Tag.ANNOUNCEMENT, Tag.STREAMING, Tag.UPCOMING -> 3
            Tag.TRAILER -> 2
            else -> 4
        }
        val lines = pick(source, item.title, count)
        return Result(lines.joinToString("\n") { "• $it" }, full)
    }

    private fun fromTmdb(c: Context, item: Item, details: Tmdb.Details?): String {
        val d = details ?: try {
            Tmdb.details(c, item)
        } catch (_: Exception) {
            null
        }
        val lines = ArrayList<String>()
        if (item.rank > 0) {
            lines.add("Trending now: #${item.rank} " + (if (item.tmdbType == "tv") "series" else "movie") + " on TMDB today")
        }
        lines.addAll(pick(item.summary, item.title, 2))
        if (item.releaseDate.isNotEmpty()) {
            val word = if (item.releaseDate > Tmdb.today()) "Release date" else "Released"
            lines.add("$word: ${Ui.niceDate(item.releaseDate, "d MMMM yyyy")}")
        }
        if (d != null) {
            if (d.genres.isNotEmpty()) lines.add("Genre: ${d.genres}")
            if (d.runtime.isNotEmpty()) lines.add("Length: ${d.runtime}")
            if (d.streaming.isNotEmpty()) lines.add("Streaming on: ${d.streaming}")
        }
        return lines.joinToString("\n") { "• $it" }
    }

    // ---- getting the full story ----

    private fun fetchStory(url: String): String = try {
        val html = String(Net.get(url, mapOf("Accept" to "text/html,application/xhtml+xml"), 1_800_000, true).body,
            Charsets.UTF_8)
        val fromData = FeedParser.clean(jsonLdBody(html))
        if (fromData.length >= 400) fromData else fromParagraphs(html)
    } catch (_: Exception) {
        ""
    }

    /** Many news pages include the whole article as data for search engines. */
    private fun jsonLdBody(html: String): String {
        val k = html.indexOf("\"articleBody\"")
        if (k < 0) return ""
        val colon = html.indexOf(':', k)
        if (colon < 0) return ""
        val open = html.indexOf('"', colon + 1)
        if (open < 0) return ""
        var i = open + 1
        while (i < html.length) {
            val ch = html[i]
            if (ch == '\\') i += 2 else if (ch == '"') break else i++
        }
        if (i >= html.length) return ""
        val raw = html.substring(open + 1, i)
        return try {
            JSONObject("{\"a\":\"$raw\"}").getString("a")
        } catch (_: Exception) {
            ""
        }
    }

    private fun fromParagraphs(html: String): String {
        var body = html
        val start = body.indexOf("<article")
        if (start >= 0) {
            val end = body.lastIndexOf("</article>")
            body = body.substring(start, if (end > start) end else body.length)
        }
        body = body.replace(Regex("(?is)<(script|style|nav|aside|footer|form|noscript|svg)[^>]*>.*?</\\1>"), " ")
        val out = StringBuilder()
        for (m in Regex("(?is)<p\\b[^>]*>(.*?)</p>").findAll(body)) {
            val t = FeedParser.clean(m.groupValues[1])
            if (t.length < 50 || junk.containsMatchIn(t)) continue
            out.append(t).append(' ')
            if (out.length > 12_000) break
        }
        return out.toString()
    }

    // ---- choosing the key sentences ----

    private fun split(text: String): List<String> {
        val raw = text.replace(Regex("\\s+"), " ").trim()
        val parts = raw.split(Regex("(?<=[.!?])[\"”’']?\\s+(?=[A-Z0-9\"“‘'])"))
        val out = ArrayList<String>()
        for (p in parts) {
            val s = p.trim()
            if (s.isEmpty()) continue
            if (out.isNotEmpty() && abbrev.containsMatchIn(out.last())) {
                out[out.size - 1] = out.last() + " " + s
            } else {
                out.add(s)
            }
        }
        return out
    }

    private fun words(s: String): List<String> =
        s.lowercase(Locale.US).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 2 && it !in stop }

    private fun usable(s: String) = s.length in 35..450 && !junk.containsMatchIn(s)

    private fun shorten(s: String, max: Int): String {
        if (s.length <= max) return s
        return s.substring(0, max).substringBeforeLast(' ') + "…"
    }

    fun pick(text: String, title: String, count: Int): List<String> {
        val sentences = split(text).filter { usable(it) }.distinct()
        if (sentences.isEmpty()) return emptyList()
        val chosen: List<Int>
        if (sentences.size <= count) {
            chosen = sentences.indices.toList()
        } else {
            val tokens = sentences.map { words(it) }
            val freq = HashMap<String, Int>()
            for (t in tokens) for (w in t) freq[w] = (freq[w] ?: 0) + 1
            val titleWords = words(title).toSet()
            val scored = sentences.indices.map { i ->
                val t = tokens[i]
                var score = 0.0
                if (t.isNotEmpty()) {
                    var total = 0
                    for (w in t) total += freq[w] ?: 0
                    score = total.toDouble() / t.size
                    score += 1.5 * minOf(3, t.count { it in titleWords })
                    val n = sentences[i].split(' ').size
                    score *= if (n < 8) 0.5 else if (n > 40) 0.8 else 1.0
                }
                // News puts the main point first.
                if (i == 0) score += 3.0 else if (i == 1) score += 1.0
                i to score
            }
            chosen = scored.sortedByDescending { it.second }.take(count).map { it.first }.sorted()
        }
        val out = ArrayList<String>()
        var total = 0
        for (i in chosen) {
            val s = shorten(sentences[i], 260)
            if (total + s.length > 720 && out.isNotEmpty()) continue
            out.add(s)
            total += s.length
        }
        return out
    }
}
