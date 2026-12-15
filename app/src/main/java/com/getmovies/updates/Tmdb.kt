package com.getmovies.updates

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Trending and upcoming titles, plus extra details, from The Movie Database. */
object Tmdb {
    private const val BASE = "https://api.themoviedb.org/3/"
    private const val POSTER = "https://image.tmdb.org/t/p/w500"
    private const val WIDE = "https://image.tmdb.org/t/p/w780"

    class Details(
        val genres: String,
        val runtime: String,
        val status: String,
        val trailerKey: String,
        val streaming: String,
        val rentOrBuy: String
    )

    private fun call(c: Context, path: String, query: String): JSONObject {
        val key = Prefs.tmdbKey(c)
        var url = "$BASE$path?language=en-US$query"
        val headers = HashMap<String, String>()
        // Works with either the short API key or the long Read Access Token.
        if (key.startsWith("eyJ")) headers["Authorization"] = "Bearer $key"
        else url += "&api_key=" + URLEncoder.encode(key, "UTF-8")
        return JSONObject(String(Net.get(url, headers).body, Charsets.UTF_8))
    }

    fun today(daysAhead: Int = 0): String {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, daysAhead)
        return format(cal.time)
    }

    private fun format(d: Date) = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(d)

    fun trending(c: Context): List<Item> =
        list(c, "trending/movie/day", "", "movie", setOf(Tag.TRENDING), true) +
            list(c, "trending/tv/day", "", "tv", setOf(Tag.TRENDING), true)

    fun upcoming(c: Context): List<Item> {
        val cal = Calendar.getInstance()
        cal.set(Calendar.DAY_OF_MONTH, cal.getActualMaximum(Calendar.DAY_OF_MONTH))
        val monthEnd = format(cal.time)
        cal.set(Calendar.DAY_OF_MONTH, 1)
        val monthStart = format(cal.time)
        val from = today()
        val to = today(120)
        val sort = "&sort_by=popularity.desc&include_adult=false"
        val coming = list(c, "discover/movie",
            "$sort&primary_release_date.gte=$from&primary_release_date.lte=$to", "movie", setOf(Tag.UPCOMING)) +
            list(c, "discover/tv",
                "$sort&first_air_date.gte=$from&first_air_date.lte=$to", "tv", setOf(Tag.UPCOMING))
        // Everything released this month, including days already past, for the monthly list.
        val month = list(c, "discover/movie",
            "$sort&primary_release_date.gte=$monthStart&primary_release_date.lte=$monthEnd", "movie", emptySet()) +
            list(c, "discover/tv",
                "$sort&first_air_date.gte=$monthStart&first_air_date.lte=$monthEnd", "tv", emptySet())
        val all = LinkedHashMap<String, Item>()
        for (i in coming) all[i.id] = i
        for (i in month) if (i.id !in all) {
            val kind = if (i.releaseDate >= from) Tag.UPCOMING else Tag.ANNOUNCEMENT
            all[i.id] = i.copy(tags = i.tags + kind)
        }
        return all.values.toList()
    }

    private fun list(
        c: Context, path: String, query: String, type: String, kinds: Set<String>, ranked: Boolean = false
    ): List<Item> {
        val results = call(c, path, query).getJSONArray("results")
        val out = ArrayList<Item>()
        val now = System.currentTimeMillis()
        for (n in 0 until results.length()) {
            val o = results.getJSONObject(n)
            val id = o.optLong("id")
            val title = text(o, "title").ifEmpty { text(o, "name") }
            val poster = text(o, "poster_path")
            if (id == 0L || title.isEmpty() || poster.isEmpty() || o.optBoolean("adult")) continue
            val wide = text(o, "backdrop_path")
            val release = text(o, "release_date").ifEmpty { text(o, "first_air_date") }
            val media = if (type == "movie") Tag.MOVIE else Tag.SERIES
            out.add(Item(
                id = "tmdb-$type-$id",
                title = title,
                summary = text(o, "overview"),
                link = "https://www.themoviedb.org/$type/$id",
                image = POSTER + poster,
                wideImage = if (wide.isEmpty()) "" else WIDE + wide,
                source = "TMDB",
                time = now,
                firstSeen = now,
                tags = kinds + media,
                tmdbType = type,
                tmdbId = id,
                releaseDate = release,
                rank = if (ranked) n + 1 else 0,
                popularity = o.optDouble("popularity", 0.0)
            ))
        }
        return out
    }

    private fun text(o: JSONObject, key: String) = if (o.isNull(key)) "" else o.optString(key)

    private fun pickTrailer(a: JSONArray?): String {
        if (a == null) return ""
        var trailer = ""
        var score = -1
        for (i in 0 until a.length()) {
            val v = a.getJSONObject(i)
            if (v.optString("site") != "YouTube") continue
            val s = when (v.optString("type")) {
                "Trailer" -> 3
                "Teaser" -> 2
                else -> 0
            } + if (v.optBoolean("official")) 1 else 0
            if (s >= 2 && s > score) {
                score = s
                trailer = v.optString("key")
            }
        }
        return trailer
    }

    fun trailerKey(c: Context, item: Item): String =
        pickTrailer(call(c, "${item.tmdbType}/${item.tmdbId}/videos", "").optJSONArray("results"))

    fun details(c: Context, item: Item): Details {
        val o = call(c, "${item.tmdbType}/${item.tmdbId}", "&append_to_response=videos,watch/providers")
        val genres = ArrayList<String>()
        o.optJSONArray("genres")?.let { a ->
            for (i in 0 until a.length()) genres.add(a.getJSONObject(i).optString("name"))
        }
        var runtime = ""
        val minutes = o.optInt("runtime")
        if (minutes > 0) runtime = "${minutes / 60}h ${minutes % 60}m"
        val seasons = o.optInt("number_of_seasons")
        if (item.tmdbType == "tv" && seasons > 0) runtime = if (seasons == 1) "1 season" else "$seasons seasons"

        val trailer = pickTrailer(o.optJSONObject("videos")?.optJSONArray("results"))

        val country = o.optJSONObject("watch/providers")?.optJSONObject("results")
            ?.optJSONObject(Prefs.country(c))
        fun names(vararg keys: String): String {
            val set = LinkedHashSet<String>()
            for (k in keys) country?.optJSONArray(k)?.let { a ->
                for (i in 0 until a.length()) set.add(a.getJSONObject(i).optString("provider_name"))
            }
            return set.joinToString(", ")
        }
        return Details(genres.joinToString(", "), runtime, text(o, "status"), trailer,
            names("flatrate", "free", "ads"), names("rent", "buy"))
    }
}
