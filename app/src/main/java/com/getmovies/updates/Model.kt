package com.getmovies.updates

import org.json.JSONArray
import org.json.JSONObject

/** Labels an update can carry. One update may have several. */
object Tag {
    const val NEWS = "news"
    const val ANNOUNCEMENT = "announcement"
    const val UPCOMING = "upcoming"
    const val TRENDING = "trending"
    const val TRAILER = "trailer"
    const val STREAMING = "streaming"
    const val MOVIE = "movie"
    const val SERIES = "series"

    /** Order matters: the first match decides the label and the notification switch. */
    val KINDS = listOf(TRAILER, STREAMING, ANNOUNCEMENT, UPCOMING, TRENDING, NEWS)

    fun label(tag: String): String = when (tag) {
        NEWS -> "News"
        ANNOUNCEMENT -> "Announcement"
        UPCOMING -> "Upcoming"
        TRENDING -> "Trending"
        TRAILER -> "Trailer"
        STREAMING -> "Streaming"
        MOVIE -> "Movie"
        SERIES -> "Series"
        else -> tag
    }
}

data class Item(
    val id: String,
    val title: String,
    val summary: String,
    val link: String,
    val image: String,
    val wideImage: String,
    val source: String,
    val time: Long,
    val firstSeen: Long,
    val tags: Set<String>,
    val tmdbType: String = "",
    val tmdbId: Long = 0,
    val releaseDate: String = "",
    val videoId: String = "",
    val rank: Int = 0,
    val popularity: Double = 0.0
) {
    val isTmdb: Boolean get() = tmdbId > 0

    val kind: String get() = Tag.KINDS.firstOrNull { it in tags } ?: Tag.NEWS

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("title", title)
        .put("summary", summary)
        .put("link", link)
        .put("image", image)
        .put("wide", wideImage)
        .put("source", source)
        .put("time", time)
        .put("seen", firstSeen)
        .put("tags", JSONArray(tags.toList()))
        .put("tmdbType", tmdbType)
        .put("tmdbId", tmdbId)
        .put("release", releaseDate)
        .put("video", videoId)
        .put("rank", rank)
        .put("pop", popularity)

    companion object {
        fun fromJson(o: JSONObject): Item {
            val tags = HashSet<String>()
            val a = o.optJSONArray("tags")
            if (a != null) for (i in 0 until a.length()) tags.add(a.getString(i))
            return Item(
                id = o.getString("id"),
                title = o.optString("title"),
                summary = o.optString("summary"),
                link = o.optString("link"),
                image = o.optString("image"),
                wideImage = o.optString("wide"),
                source = o.optString("source"),
                time = o.optLong("time"),
                firstSeen = o.optLong("seen"),
                tags = tags,
                tmdbType = o.optString("tmdbType"),
                tmdbId = o.optLong("tmdbId"),
                releaseDate = o.optString("release"),
                videoId = o.optString("video"),
                rank = o.optInt("rank"),
                popularity = o.optDouble("pop", 0.0)
            )
        }
    }
}

/** A website feed or a YouTube channel the app reads. */
data class Source(
    val id: String,
    val name: String,
    val url: String,
    val media: String = "",
    val youtube: Boolean = false,
    val onByDefault: Boolean = true
)

object Sources {
    val ALL = listOf(
        Source("variety_film", "Variety Film", "https://variety.com/v/film/feed/", Tag.MOVIE),
        Source("variety_tv", "Variety TV", "https://variety.com/v/tv/feed/", Tag.SERIES),
        Source("deadline_film", "Deadline Film", "https://deadline.com/v/film/feed/", Tag.MOVIE),
        Source("deadline_tv", "Deadline TV", "https://deadline.com/v/tv/feed/", Tag.SERIES),
        Source("thr_movies", "Hollywood Reporter Movies", "https://www.hollywoodreporter.com/c/movies/movie-news/feed/", Tag.MOVIE),
        Source("thr_tv", "Hollywood Reporter TV", "https://www.hollywoodreporter.com/c/tv/tv-news/feed/", Tag.SERIES),
        Source("rotten", "Rotten Tomatoes", "https://editorial.rottentomatoes.com/feed"),
        Source("movieinsider", "Movie Insider", "https://www.movieinsider.com/rss", Tag.MOVIE, onByDefault = false),
        Source("letterboxd", "Letterboxd", "https://letterboxd.com/crew/rss/", Tag.MOVIE),
        Source("disney", "Disney Company News", "https://thewaltdisneycompany.com/feed/", onByDefault = false),
        // For YouTube, the app looks up the channel's feed from its page the first time.
        Source("yt_marvel", "Marvel", "https://www.youtube.com/@marvel", youtube = true),
        Source("yt_warner", "Warner Bros.", "https://www.youtube.com/@WarnerBrosPictures", youtube = true),
        Source("yt_sony", "Sony Pictures", "https://www.youtube.com/channel/UCz97F7dMxBNOfGYu3rx8aCw", youtube = true),
        Source("yt_universal", "Universal Pictures", "https://www.youtube.com/@UniversalPictures", youtube = true),
        Source("yt_movies", "YouTube Movies", "https://www.youtube.com/@YouTubeMovies", youtube = true)
    )

    val WEBSITES = listOf(
        "Movie Insider" to "https://www.movieinsider.com/",
        "IMDb" to "https://www.imdb.com/",
        "The Numbers" to "https://www.the-numbers.com/",
        "Variety" to "https://variety.com/",
        "Deadline" to "https://deadline.com/",
        "The Hollywood Reporter" to "https://www.hollywoodreporter.com/",
        "Netflix Tudum" to "https://www.netflix.com/tudum",
        "Amazon MGM Studios" to "https://www.amazonmgmstudios.com/",
        "Disney Newsroom" to "https://thewaltdisneycompany.com/news/",
        "Apple TV Press" to "https://www.apple.com/tv-pr/",
        "YouTube Movies" to "https://www.youtube.com/@YouTubeMovies",
        "Marvel on YouTube" to "https://www.youtube.com/@marvel",
        "Warner Bros. on YouTube" to "https://www.youtube.com/@WarnerBrosPictures",
        "Sony Pictures on YouTube" to "https://www.youtube.com/@sonypictures",
        "Universal on YouTube" to "https://www.youtube.com/@UniversalPictures",
        "TMDB" to "https://www.themoviedb.org/",
        "Rotten Tomatoes" to "https://www.rottentomatoes.com/",
        "Letterboxd" to "https://letterboxd.com/"
    )
}
