package com.getmovies.updates

/** Sorts an article into categories by the words in its headline. */
object Classifier {
    private fun words(pattern: String) = Regex("(?i)(?<![A-Za-z])($pattern)(?![A-Za-z])")

    private val trailer = words("trailers?|teasers?|sneak peek")
    private val streaming = words(
        "netflix|prime video|disney\\+|disney plus|hulu|apple tv\\+?|hbo max|peacock|paramount\\+|streaming|showmax"
    )
    private val announcement = words(
        "announces?|announced|announcement|release date|joins|to star|to direct|cast as|casting|first look|" +
            "greenlights?|greenlit|renewed|renews|canceled|cancelled|sets|in the works|confirmed|confirms|" +
            "reveals?|unveils?|lands|boards|acquires|picks up"
    )
    private val upcoming = words(
        "upcoming|release date|premiere date|coming soon|coming to|set for release|sets release|new season"
    )
    private val series = words("series|season|episodes?|showrunner|sitcom|miniseries|tv show")
    private val movie = words("movie|film|films|movies|box office|feature|sequel|prequel")

    fun tags(title: String, summary: String, sourceMedia: String): Set<String> {
        val out = HashSet<String>()
        out.add(Tag.NEWS)
        if (trailer.containsMatchIn(title)) out.add(Tag.TRAILER)
        if (streaming.containsMatchIn(title)) out.add(Tag.STREAMING)
        if (announcement.containsMatchIn(title)) out.add(Tag.ANNOUNCEMENT)
        if (upcoming.containsMatchIn(title)) out.add(Tag.UPCOMING)
        if (sourceMedia.isNotEmpty()) {
            out.add(sourceMedia)
        } else {
            val text = "$title $summary"
            if (series.containsMatchIn(text)) out.add(Tag.SERIES)
            if (movie.containsMatchIn(text)) out.add(Tag.MOVIE)
        }
        return out
    }

    /** Studio channels post many things; keep only videos that are movie or series previews. */
    private val preview = words("trailers?|teasers?|sneak peek|first look|official clip|tv spot")

    fun isPreview(title: String) = preview.containsMatchIn(title)

    fun keywords(title: String): Set<String> =
        title.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 2 }.toSet()

    /** True when two headlines are nearly the same story. */
    fun sameStory(a: Set<String>, b: Set<String>): Boolean {
        if (a.size < 4 || b.size < 4) return false
        val shared = a.count { it in b }
        return shared.toDouble() / (a.size + b.size - shared) >= 0.75
    }
}
