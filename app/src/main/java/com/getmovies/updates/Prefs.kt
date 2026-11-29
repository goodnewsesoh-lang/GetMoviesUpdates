package com.getmovies.updates

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    const val THEME_LIGHT = 0
    const val THEME_DARK = 1
    const val THEME_PHONE = 2

    val NOTIFY_KEYS = listOf(
        Tag.NEWS to "News",
        Tag.ANNOUNCEMENT to "Announcements",
        Tag.UPCOMING to "Upcoming movies and series",
        Tag.TRENDING to "Trending",
        Tag.TRAILER to "Trailers",
        Tag.STREAMING to "Streaming updates",
        "reminder" to "Release reminders"
    )

    val COUNTRIES = listOf("NG" to "Nigeria", "US" to "United States", "GB" to "United Kingdom",
        "GH" to "Ghana", "ZA" to "South Africa", "KE" to "Kenya")

    private fun p(c: Context): SharedPreferences = c.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun bool(c: Context, key: String, def: Boolean) = p(c).getBoolean(key, def)
    fun setBool(c: Context, key: String, v: Boolean) = p(c).edit().putBoolean(key, v).apply()
    fun int(c: Context, key: String, def: Int) = p(c).getInt(key, def)
    fun setInt(c: Context, key: String, v: Int) = p(c).edit().putInt(key, v).apply()
    fun long(c: Context, key: String) = p(c).getLong(key, 0L)
    fun setLong(c: Context, key: String, v: Long) = p(c).edit().putLong(key, v).apply()
    fun str(c: Context, key: String, def: String = ""): String = p(c).getString(key, def) ?: def
    fun setStr(c: Context, key: String, v: String) = p(c).edit().putString(key, v).apply()
    fun remove(c: Context, key: String) = p(c).edit().remove(key).apply()

    fun theme(c: Context) = int(c, "theme", THEME_LIGHT)
    fun notifications(c: Context) = bool(c, "notify", true)
    fun notifyFor(c: Context, key: String) = bool(c, "notify_$key", true)
    fun interval(c: Context) = int(c, "interval", 15)
    fun country(c: Context) = str(c, "country", "NG")
    fun sourceOn(c: Context, s: Source) = bool(c, "source_${s.id}", s.onByDefault)

    /** A key typed in Settings wins over the one built into the app. */
    fun tmdbKey(c: Context): String = str(c, "tmdb_key").ifBlank { BuildConfig.TMDB_API_KEY }
}
