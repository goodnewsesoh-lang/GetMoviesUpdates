package com.getmovies.updates

import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.provider.Settings
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch

class SettingsScreen(private val a: MainActivity) : Screen {
    override val view = ScrollView(a)
    private val page = Ui.column(a)

    init {
        page.setPadding(a.dp(16), a.dp(18), a.dp(16), a.dp(24))
        view.addView(page)
    }

    private fun card(title: String): LinearLayout {
        page.addView(Ui.text(a, title, 16f, bold = true), Ui.params(a, top = 18, bottom = 8))
        val card = Ui.column(a)
        card.background = Ui.shape(Palette.surface, 18, a)
        card.setPadding(a.dp(14), a.dp(8), a.dp(14), a.dp(8))
        page.addView(card)
        return card
    }

    private fun toggle(
        parent: LinearLayout, title: String, note: String, on: Boolean,
        enabled: Boolean = true, change: (Boolean) -> Unit
    ) {
        val row = Ui.row(a)
        row.setPadding(0, a.dp(7), 0, a.dp(7))
        val words = Ui.column(a)
        words.addView(Ui.text(a, title, 14.5f))
        if (note.isNotEmpty()) words.addView(Ui.text(a, note, 12f, Palette.muted))
        row.addView(words, Ui.params(a, 0, WRAP, 1f, right = 10))
        val s = Switch(a)
        s.isChecked = on
        s.isEnabled = enabled
        s.contentDescription = title
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        s.thumbTintList = ColorStateList(states, intArrayOf(Palette.primary, 0xFFBDB8C8.toInt()))
        s.trackTintList = ColorStateList(states, intArrayOf(0x808B5CF6.toInt(), 0x60888294))
        s.setOnCheckedChangeListener { _, value -> change(value) }
        row.addView(s)
        row.alpha = if (enabled) 1f else 0.45f
        parent.addView(row)
    }

    private fun choices(parent: LinearLayout, options: List<Pair<Int, String>>, current: Int, pick: (Int) -> Unit) {
        val row = Ui.row(a)
        row.setPadding(0, a.dp(6), 0, a.dp(6))
        for ((value, label) in options) {
            val chip = Ui.chip(a, label, value == current) { pick(value) }
            if (value != current) chip.background = Ui.touchable(Palette.background, 20, a)
            chip.setPadding(a.dp(4), a.dp(9), a.dp(4), a.dp(9))
            chip.gravity = android.view.Gravity.CENTER
            row.addView(chip, Ui.params(a, 0, WRAP, 1f, left = 3, right = 3))
        }
        parent.addView(row)
    }

    private fun link(parent: LinearLayout, title: String, note: String = "", click: () -> Unit) {
        val words = Ui.column(a)
        words.setPadding(0, a.dp(10), 0, a.dp(10))
        words.addView(Ui.text(a, title, 14.5f, Palette.accentText, true))
        if (note.isNotEmpty()) words.addView(Ui.text(a, note, 12f, Palette.muted))
        words.setOnClickListener { click() }
        parent.addView(words)
    }

    override fun render() {
        page.removeAllViews()
        page.addView(Ui.text(a, "Settings", 28f, bold = true))

        val look = card("Appearance")
        choices(look, listOf(Prefs.THEME_LIGHT to "Light", Prefs.THEME_DARK to "Dark",
            Prefs.THEME_PHONE to "Phone"), Prefs.theme(a)) {
            if (it != Prefs.theme(a)) {
                Prefs.setInt(a, "theme", it)
                a.recreate()
            }
        }

        val notes = card("Notifications")
        val on = Prefs.notifications(a)
        if (on && !Notifier.allowed(a)) {
            link(notes, "Your phone is blocking notifications", "Tap here to allow them") { phoneNotifications() }
        }
        toggle(notes, "All notifications", "The main switch", on) {
            Prefs.setBool(a, "notify", it)
            UpdateJob.schedule(a, true)
            if (it) a.askForNotifications()
            view.post { render() }
        }
        for ((key, label) in Prefs.NOTIFY_KEYS) {
            toggle(notes, label, "", Prefs.notifyFor(a, key), on) { Prefs.setBool(a, "notify_$key", it) }
        }
        notes.addView(Ui.text(a, "Check for new updates every", 13f, Palette.muted), Ui.params(a, top = 8))
        choices(notes, listOf(15 to "15 min", 30 to "30 min", 60 to "1 hour", 180 to "3 hours"), Prefs.interval(a)) {
            Prefs.setInt(a, "interval", it)
            UpdateJob.schedule(a, true)
            render()
        }
        notes.addView(Ui.text(a, "Checking more often uses more data. Your phone may delay checks.",
            12f, Palette.muted))
        link(notes, "Send a test notification") {
            if (Notifier.allowed(a)) Notifier.test(a) else phoneNotifications()
        }
        link(notes, "Reduce delays", "In your phone's battery settings, let this app run without restrictions") {
            battery()
        }

        val tools = card("Tools")
        link(tools, "Post Maker", "Make pictures with captions for your posts. Works without internet") {
            a.startActivity(Intent(a, PostMakerActivity::class.java))
        }

        val copy = card("Copying and sharing")
        toggle(copy, "Add the source name", "", Prefs.bool(a, "copy_source", true)) {
            Prefs.setBool(a, "copy_source", it)
        }
        toggle(copy, "Add the story link", "Trailer links are always added", Prefs.bool(a, "copy_link", false)) {
            Prefs.setBool(a, "copy_link", it)
        }

        val database = card("Movie database (TMDB)")
        database.addView(Ui.text(a, "Status: " + Prefs.str(a, "status_tmdb", "Not checked yet"), 13f),
            Ui.params(a, top = 8))
        val own = Prefs.str(a, "tmdb_key").isNotEmpty()
        link(database, if (own) "Change or remove my TMDB key" else "Use a different TMDB key",
            if (own) "Using the key typed on this phone"
            else if (BuildConfig.TMDB_API_KEY.isNotEmpty()) "Using the key built into the app"
            else "No key was built into this app") {
            askKey("TMDB key", "tmdb_key", "Paste your TMDB API key", "tmdb_time")
        }
        val country = Prefs.country(a)
        link(database, "Country: " + (Prefs.COUNTRIES.firstOrNull { it.first == country }?.second ?: country),
            "Used for \"where to watch\"") { askCountry() }

        val youtube = card("YouTube (trailer views)")
        val hasYt = Prefs.str(a, "yt_key").isNotEmpty()
        youtube.addView(Ui.text(a, "Status: " + (if (hasYt) Prefs.str(a, "status_youtube", "Not checked yet")
        else "No key yet"), 13f), Ui.params(a, top = 8))
        link(youtube, if (hasYt) "Change or remove my YouTube key" else "Add my YouTube key",
            "Adds trailer views to the Trends scores. Free key from Google Cloud (YouTube Data API v3)") {
            askKey("YouTube key", "yt_key", "Paste your YouTube API key", "yt_time")
        }

        val sources = card("Sources")
        for (s in Sources.ALL) {
            val enabled = Prefs.sourceOn(a, s)
            val note = if (!enabled) "Off" else Prefs.str(a, "status_${s.id}", "Not checked yet")
            toggle(sources, s.name, note, enabled) {
                Prefs.setBool(a, "source_${s.id}", it)
                // A source switched back on starts quietly.
                if (it) Prefs.setBool(a, "ready_${s.id}", false)
                view.post { render() }
            }
        }
        link(sources, "Open movie websites") { a.websites() }

        val about = card("About")
        about.addView(Ui.text(a, "Get Movies Updates ${version()}\nBringing you latest movie updates and " +
            "recommendations.\n\nCheck facts and release dates before posting, and write news in your own words." +
            "\n\nThis product uses the TMDB API but is not endorsed or certified by TMDB. " +
            "Streaming availability data is provided by JustWatch.", 13f, Palette.muted),
            Ui.params(a, top = 8, bottom = 8))
    }

    private fun version(): String =
        a.packageManager.getPackageInfo(a.packageName, 0).versionName ?: ""

    private fun phoneNotifications() {
        open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, a.packageName))
    }

    private fun battery() {
        try {
            a.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        } catch (_: Exception) {
            open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.packageName}")))
        }
    }

    private fun open(intent: Intent) {
        try {
            a.startActivity(intent)
        } catch (_: Exception) {
            Actions.toast(a, "Open your phone's settings to change this.")
        }
    }

    private fun askKey(title: String, pref: String, hint: String, reset: String) {
        val input = EditText(Ui.dialog(a).context)
        input.hint = hint
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        fun use(key: String) {
            if (key.isEmpty()) Prefs.remove(a, pref) else Prefs.setStr(a, pref, key)
            Prefs.setLong(a, reset, 0)
            a.refresh()
            render()
        }
        Ui.dialog(a).setTitle(title).setView(input)
            .setPositiveButton("Save") { _, _ ->
                val key = input.text.toString().trim()
                if (key.isNotEmpty()) use(key)
            }
            .setNeutralButton("Remove my key") { _, _ -> use("") }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun askCountry() {
        val names = Prefs.COUNTRIES.map { it.second }.toTypedArray()
        Ui.dialog(a).setTitle("Country").setItems(names) { _, i ->
            Prefs.setStr(a, "country", Prefs.COUNTRIES[i].first)
            render()
        }.show()
    }
}
