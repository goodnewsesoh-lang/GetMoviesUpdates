package com.getmovies.updates

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Works out which movies and series are heating up, from free public data. */
object Trends {
    private const val HOUR = 3_600_000L
    private const val DAY = 24 * HOUR

    class Entry(val item: Item, val score: Int, val delta: Int, val reason: String, val hasHistory: Boolean)

    class Result(
        val all: List<Entry>,
        val hot: List<Entry>,
        val peaking: List<Entry>,
        val cooling: List<Entry>,
        val hasYoutube: Boolean
    )

    private class Parts(val points: Double, val reasons: List<String>)

    private val lock = Any()
    private val views = HashMap<String, MutableList<LongArray>>()
    private val scores = HashMap<String, MutableList<LongArray>>()
    private var loaded = false
    private lateinit var file: File

    private fun load(c: Context) {
        synchronized(lock) {
            if (loaded) return
            file = File(c.applicationContext.filesDir, "trends.json")
            try {
                if (file.exists()) {
                    val o = JSONObject(file.readText())
                    read(o.optJSONObject("views"), views)
                    read(o.optJSONObject("scores"), scores)
                }
            } catch (_: Exception) {
                // A damaged file is ignored and rebuilt.
            }
            loaded = true
        }
    }

    private fun read(o: JSONObject?, into: HashMap<String, MutableList<LongArray>>) {
        if (o == null) return
        val keys = o.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val a = o.getJSONArray(k)
            val list = ArrayList<LongArray>()
            for (i in 0 until a.length()) {
                val p = a.getJSONArray(i)
                list.add(longArrayOf(p.getLong(0), p.getLong(1)))
            }
            into[k] = list
        }
    }

    private fun write(from: HashMap<String, MutableList<LongArray>>): JSONObject {
        val o = JSONObject()
        for ((k, list) in from) {
            val a = JSONArray()
            for (p in list) a.put(JSONArray().put(p[0]).put(p[1]))
            o.put(k, a)
        }
        return o
    }

    private fun save() {
        synchronized(lock) {
            try {
                val tmp = File(file.parentFile, "trends.json.tmp")
                tmp.writeText(JSONObject().put("views", write(views)).put("scores", write(scores)).toString())
                tmp.renameTo(file)
            } catch (_: Exception) {
            }
        }
    }

    // ---- scoring ----

    private fun daysToRelease(date: String): Int? {
        if (date.isEmpty()) return null
        return try {
            val f = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val release = f.parse(date)?.time ?: return null
            val today = f.parse(Tmdb.today())?.time ?: return null
            Math.round((release - today).toDouble() / DAY).toInt()
        } catch (_: Exception) {
            null
        }
    }

    private fun mentions(title: String, news: List<String>): Int {
        val t = title.lowercase(Locale.US).trim()
        if (t.length < 4) return 0
        val re = Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(t) + "(?![\\p{L}\\p{N}])")
        return news.count { re.containsMatchIn(it) }
    }

    private fun base(item: Item, news: List<String>): Parts {
        val reasons = ArrayList<String>()
        var p = 0.0
        if (item.rank > 0) {
            p += max(4.0, 35.0 - (item.rank - 1) * 1.6)
            reasons.add("#${item.rank} trending " + if (item.tmdbType == "tv") "series" else "movie")
        }
        if (item.popularity > 0) p += 15.0 * min(1.0, ln(1 + item.popularity) / ln(801.0))
        val n = mentions(item.title, news)
        if (n > 0) {
            p += min(25.0, n * 8.0)
            reasons.add(if (n == 1) "1 news mention" else "$n news mentions")
        }
        val days = daysToRelease(item.releaseDate)
        if (days != null) {
            if (days in 0..14) {
                p += 10.0
                reasons.add(when (days) {
                    0 -> "out today"
                    1 -> "releases tomorrow"
                    else -> "releases in $days days"
                })
            } else if (days in -7..-1) {
                p += 10.0
                reasons.add("released ${-days} days ago")
            } else if (days in 15..45) {
                p += 5.0
                reasons.add("releases in $days days")
            }
        }
        return Parts(p, reasons)
    }

    private fun count(v: Long): String = when {
        v >= 1_000_000 -> String.format(Locale.US, "%.1fM", v / 1_000_000.0)
        v >= 1_000 -> "${v / 1_000}K"
        else -> v.toString()
    }

    /** Up to 15 points from the trailer's views, and how fast they are growing. */
    private fun youtube(c: Context, item: Item): Pair<Double, String?> {
        val key = Prefs.str(c, "trailer_${item.id}")
        if (key.isEmpty() || key == "-") return 0.0 to null
        synchronized(lock) {
            val h = views[key]
            if (h == null || h.isEmpty()) return 0.0 to null
            val latest = h.last()
            val v = latest[1]
            val baseline = min(6.0, 6.0 * log10(1.0 + v) / 7.0)
            val old = h.firstOrNull { latest[0] - it[0] >= 6 * HOUR && latest[0] - it[0] <= 72 * HOUR }
            if (old != null && old[1] > 0) {
                val perDay = (v - old[1]).toDouble() / old[1] / ((latest[0] - old[0]).toDouble() / DAY)
                val growth = min(15.0, 15.0 * max(0.0, perDay) / 0.10)
                val text = if (perDay >= 0.01) "trailer views +${(perDay * 100).roundToInt()}% a day"
                else "trailer: ${count(v)} views"
                return max(baseline, growth) to text
            }
            return baseline to "trailer: ${count(v)} views"
        }
    }

    private fun prior(id: String, now: Long): Int? = synchronized(lock) {
        scores[id]?.filter { now - it[0] in 6 * HOUR..72 * HOUR }
            ?.minByOrNull { abs((now - it[0]) - DAY) }?.get(1)?.toInt()
    }

    fun compute(c: Context): Result {
        load(c)
        val now = System.currentTimeMillis()
        val all = Store.all()
        val news = all.filter { !it.isTmdb && now - it.time < 7 * DAY }.map { it.title.lowercase(Locale.US) }
        val hasYt = Prefs.str(c, "yt_key").isNotEmpty() && synchronized(lock) { views.isNotEmpty() }
        val list = ArrayList<Entry>()
        for (i in all.filter { it.isTmdb }) {
            val b = base(i, news)
            var points = b.points
            val reasons = ArrayList(b.reasons)
            if (hasYt) {
                val y = youtube(c, i)
                points += y.first
                y.second?.let { reasons.add(it) }
            }
            // Without YouTube the other signals add up to 85, so stretch them to 100.
            val raw = if (hasYt) points else points * 100.0 / 85.0
            val score = min(100, max(0, raw.roundToInt()))
            if (score < 12 || reasons.isEmpty()) continue
            val before = prior(i.id, now)
            list.add(Entry(i, score, if (before == null) 0 else score - before, reasons.joinToString(" • "), before != null))
        }
        val sorted = list.sortedByDescending { it.score }
        val hot = sorted.filter { it.score >= 25 }.take(10)
        val hotIds = hot.map { it.item.id }.toSet()
        val peaking = sorted.filter {
            it.item.id !in hotIds &&
                (it.delta >= 8 || ((daysToRelease(it.item.releaseDate) ?: -1) in 0..21 && it.score >= 15))
        }.take(8)
        val cooling = sorted.filter { it.hasHistory && it.delta <= -10 && it.score - it.delta >= 30 }
            .sortedBy { it.delta }.take(6)
        return Result(sorted, hot, peaking, cooling, hasYt)
    }

    // ---- collecting data in the background ----

    fun refresh(c: Context) {
        load(c)
        val key = Prefs.str(c, "yt_key")
        if (key.isNotEmpty()) updateYoutube(c, key)
        val now = System.currentTimeMillis()
        val result = compute(c)
        synchronized(lock) {
            val present = result.all.map { it.item.id }.toSet()
            scores.keys.retainAll(present)
            for (e in result.all) {
                val l = scores.getOrPut(e.item.id) { ArrayList() }
                if (l.isEmpty() || now - l.last()[0] >= 3 * HOUR) l.add(longArrayOf(now, e.score.toLong()))
                l.removeAll { now - it[0] > 7 * DAY }
            }
        }
        save()
    }

    private fun updateYoutube(c: Context, key: String) {
        val now = System.currentTimeMillis()
        if (now - Prefs.long(c, "yt_time") < 90 * 60_000L) return
        val all = Store.all()
        val news = all.filter { !it.isTmdb && now - it.time < 7 * DAY }.map { it.title.lowercase(Locale.US) }
        val candidates = all.filter { it.isTmdb }.sortedByDescending { base(it, news).points }.take(24)
        val videos = LinkedHashSet<String>()
        var lookups = 0
        for (i in candidates) {
            var t = Prefs.str(c, "trailer_${i.id}")
            if (t.isEmpty() && lookups < 8) {
                lookups++
                val got = try {
                    Tmdb.trailerKey(c, i)
                } catch (_: Exception) {
                    null
                }
                if (got != null) {
                    t = got.ifEmpty { "-" }
                    Prefs.setStr(c, "trailer_${i.id}", t)
                }
            }
            if (t.isNotEmpty() && t != "-") videos.add(t)
        }
        if (videos.isEmpty()) {
            Prefs.setStr(c, "status_youtube", "Waiting for trailers to be found")
            return
        }
        try {
            val url = "https://www.googleapis.com/youtube/v3/videos?part=statistics&id=" +
                videos.joinToString(",") + "&key=" + URLEncoder.encode(key, "UTF-8")
            val o = JSONObject(String(Net.get(url).body, Charsets.UTF_8))
            val items = o.optJSONArray("items") ?: JSONArray()
            synchronized(lock) {
                for (n in 0 until items.length()) {
                    val v = items.getJSONObject(n)
                    val views = v.optJSONObject("statistics")?.optString("viewCount")?.toLongOrNull()
                    if (views == null) continue
                    val l = this.views.getOrPut(v.getString("id")) { ArrayList() }
                    if (l.isEmpty() || now - l.last()[0] >= 30 * 60_000L) l.add(longArrayOf(now, views))
                    l.removeAll { now - it[0] > 7 * DAY }
                }
            }
            Prefs.setStr(c, "status_youtube", "Working")
            Prefs.setLong(c, "yt_time", now)
        } catch (e: Exception) {
            val m = e.message ?: ""
            // Never show the address here: it contains the key.
            val why = if (m.contains("400") || m.contains("403"))
                "the key was not accepted, or YouTube Data API v3 is not switched on for it"
            else Refresher.reason(e)
            Prefs.setStr(c, "status_youtube", "Couldn't load: $why")
        }
    }
}
