package com.getmovies.updates

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** Checks every source for new updates. */
object Refresher {
    private const val DAY = 86_400_000L
    private val lock = Any()
    private val busy = AtomicBoolean(false)
    private val main = Handler(Looper.getMainLooper())

    @Volatile
    var listener: (() -> Unit)? = null

    val isBusy: Boolean get() = busy.get()

    private class Fetched(
        val source: Source,
        val items: List<Item>?,
        val unchanged: Boolean,
        val etag: String = "",
        val modified: String = "",
        val error: String = ""
    )

    /** Used by the screens: refresh without freezing the app. */
    fun start(context: Context) {
        val c = context.applicationContext
        if (!busy.compareAndSet(false, true)) return
        listener?.invoke()
        thread {
            try {
                run(c, false)
            } catch (_: Exception) {
                // A failed check must never close the app; the next one tries again.
            } finally {
                busy.set(false)
                main.post { listener?.invoke() }
            }
        }
    }

    fun id(link: String): String =
        MessageDigest.getInstance("MD5").digest(link.toByteArray())
            .joinToString("") { "%02x".format(it) }

    /** Fetches everything. In the background it also sends notifications. */
    fun run(c: Context, background: Boolean) {
        synchronized(lock) {
            val fresh = ArrayList<Item>()
            val enabled = Sources.ALL.filter { Prefs.sourceOn(c, it) }
            val pool = Executors.newFixedThreadPool(2)
            val results = try {
                pool.invokeAll(enabled.map { s -> Callable { fetch(c, s) } }).map { it.get() }
            } finally {
                pool.shutdown()
            }
            var worked = 0
            for (r in results) {
                val s = r.source
                val found = r.items
                if (found != null) {
                    val added = Store.addNews(found)
                    // The first load of a source is not "news", so it stays quiet.
                    if (Prefs.bool(c, "ready_${s.id}", false)) fresh.addAll(added)
                    Prefs.setBool(c, "ready_${s.id}", true)
                    Prefs.setStr(c, "status_${s.id}", "Working")
                    Prefs.setStr(c, "etag_${s.id}", r.etag)
                    Prefs.setStr(c, "modified_${s.id}", r.modified)
                    worked++
                } else if (r.unchanged) {
                    Prefs.setStr(c, "status_${s.id}", "Working")
                    worked++
                } else {
                    Prefs.setStr(c, "status_${s.id}", "Couldn't load: ${r.error}")
                }
            }
            fresh.addAll(tmdb(c, background))
            Store.finishRefresh()
            try {
                Trends.refresh(c)
            } catch (_: Exception) {
                // Trends are a bonus; a problem here must not stop the rest.
            }
            if (worked > 0) Prefs.setLong(c, "last_refresh", System.currentTimeMillis())
            fillPictures(c)
            if (background) {
                Notifier.updates(c, fresh.filter { Prefs.notifyFor(c, it.kind) })
            }
            reminders(c)
        }
    }

    private fun fetch(c: Context, s: Source): Fetched {
        var r = fetchOnce(c, s)
        // One more try for slow or unstable connections, unless the site said no.
        if (r.items == null && !r.unchanged && !r.error.contains("answered 4")) {
            try {
                Thread.sleep(1500)
            } catch (_: InterruptedException) {
            }
            r = fetchOnce(c, s)
        }
        return r
    }

    fun reason(e: Throwable): String {
        val m = e.message ?: ""
        val code = Regex("answered (\\d{3})").find(m)?.groupValues?.get(1)
        return when {
            e is java.net.UnknownHostException -> "can't reach the site (internet problem or site blocked)"
            e is java.net.SocketTimeoutException -> "the site is too slow to answer"
            e is javax.net.ssl.SSLException -> "secure connection failed"
            e is java.net.ConnectException -> "connection refused"
            code != null -> "the site answered $code"
            m.contains("no updates found") -> "no updates found in the feed"
            e is org.xmlpull.v1.XmlPullParserException -> "the feed could not be read"
            else -> m.take(60).ifEmpty { e.javaClass.simpleName }
        }
    }

    private fun fetchOnce(c: Context, s: Source): Fetched {
        return try {
            var url = s.url
            if (s.youtube) url = youtubeFeed(c, s)
            val headers = mapOf(
                "If-None-Match" to Prefs.str(c, "etag_${s.id}"),
                "If-Modified-Since" to Prefs.str(c, "modified_${s.id}")
            )
            // Without any stored items there is nothing to keep, so ask for the full file.
            val haveItems = Store.all().any { it.source == s.name }
            val response = Net.get(url, if (haveItems) headers else emptyMap())
            if (response.code == 304) return Fetched(s, null, true)
            val now = System.currentTimeMillis()
            val entries = FeedParser.parse(response.body)
            if (entries.isEmpty()) throw IllegalStateException("no updates found in the feed")
            val items = entries
                .filter { !s.youtube || Classifier.isPreview(it.title) }
                .map { e ->
                    val time = if (e.time in 1..now) e.time else now
                    val tags = if (s.youtube) {
                        setOf(Tag.TRAILER) + (Classifier.tags(e.title, "", "") - Tag.NEWS)
                    } else {
                        Classifier.tags(e.title, e.summary, s.media)
                    }
                    Item(id(e.link), e.title, e.summary, e.link, e.image, "", s.name, time, now, tags,
                        videoId = e.videoId)
                }
                // Trailers stay useful for longer than news.
                .filter { now - it.time < 14 * DAY }
            Fetched(s, items, false, response.etag, response.modified)
        } catch (e: Exception) {
            Fetched(s, null, false, error = reason(e))
        }
    }

    private fun youtubeFeed(c: Context, s: Source): String {
        var channel = Prefs.str(c, "channel_${s.id}")
        if (channel.isEmpty()) {
            channel = s.url.substringAfter("/channel/", "")
            if (channel.isEmpty()) {
                val page = String(Net.get(s.url, mapOf("Cookie" to "SOCS=CAI"), 3_000_000, true).body)
                val patterns = listOf(
                    "feeds/videos\\.xml\\?channel_id=(UC[A-Za-z0-9_-]{22})",
                    "\"externalId\":\"(UC[A-Za-z0-9_-]{22})\"",
                    "<link rel=\"canonical\" href=\"https://www\\.youtube\\.com/channel/(UC[A-Za-z0-9_-]{22})\""
                )
                channel = patterns.firstNotNullOfOrNull { Regex(it).find(page)?.groupValues?.get(1) }
                    ?: throw IllegalStateException("channel not found")
            }
            Prefs.setStr(c, "channel_${s.id}", channel)
        }
        return "https://www.youtube.com/feeds/videos.xml?channel_id=$channel"
    }

    private fun tmdb(c: Context, background: Boolean): List<Item> {
        if (Prefs.tmdbKey(c).isEmpty()) {
            Prefs.setStr(c, "status_tmdb", "No TMDB key yet")
            return emptyList()
        }
        val now = System.currentTimeMillis()
        // These lists change slowly, so they are checked less often to save data.
        val wait = if (background) 3 * 3_600_000L else 20 * 60_000L
        if (now - Prefs.long(c, "tmdb_time") < wait) return emptyList()
        val fresh = ArrayList<Item>()
        return try {
            for (group in listOf("trending", "upcoming")) {
                val list = if (group == "trending") Tmdb.trending(c) else Tmdb.upcoming(c)
                val added = Store.replaceTmdb(group, list)
                if (Prefs.bool(c, "ready_tmdb_$group", false)) {
                    // Past releases in the monthly list are not announced again.
                    fresh.addAll(added.filter { Tag.UPCOMING in it.tags || Tag.TRENDING in it.tags })
                }
                Prefs.setBool(c, "ready_tmdb_$group", true)
            }
            Prefs.setStr(c, "status_tmdb", "Working")
            Prefs.setLong(c, "tmdb_time", now)
            fresh.distinctBy { it.id }
        } catch (e: Exception) {
            // Never show the address here: it contains the key.
            val why = if (e.message?.contains("401") == true) "the key was not accepted" else reason(e)
            Prefs.setStr(c, "status_tmdb", "Couldn't load: $why")
            fresh
        }
    }

    /** Some feeds send no picture; take the preview picture from the article page. */
    private fun fillPictures(c: Context) {
        val missing = Store.all().filter {
            it.image.isEmpty() && !it.isTmdb && !Prefs.bool(c, "nopic_${it.id}", false)
        }.take(6)
        for (item in missing) {
            val picture = try {
                val page = String(Net.get(item.link, maxBytes = 400_000, stopAtLimit = true).body)
                val tag = Regex("(?i)<meta[^>]+(?:property|name)=[\"']og:image[\"'][^>]*>").find(page)?.value ?: ""
                Regex("(?i)content=[\"'](https://[^\"']+)[\"']").find(tag)?.groupValues?.get(1)
                    ?.replace("&amp;", "&") ?: ""
            } catch (_: Exception) {
                ""
            }
            if (picture.isNotEmpty()) Store.setImage(item.id, picture)
            else Prefs.setBool(c, "nopic_${item.id}", true)
        }
    }

    /** Reminds the day before and on the day of a release. */
    private fun reminders(c: Context) {
        if (!Prefs.notifications(c) || !Prefs.notifyFor(c, "reminder")) return
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val today = format.parse(Tmdb.today())?.time ?: return
        for (k in Store.keptList().filter { it.remind && it.item.releaseDate.isNotEmpty() }) {
            val release = try {
                format.parse(k.item.releaseDate)?.time
            } catch (_: Exception) {
                null
            } ?: continue
            val days = Math.round((release - today).toDouble() / DAY).toInt()
            val stage = when (days) {
                0 -> 2
                1 -> 1
                else -> 0
            }
            if (stage > k.reminded) {
                if (Notifier.reminder(c, k.item, stage == 2)) Store.setReminded(k.item.id, stage)
            }
        }
    }
}
