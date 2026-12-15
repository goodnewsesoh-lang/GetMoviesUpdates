package com.getmovies.updates

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout

class MainActivity : Activity() {
    private lateinit var content: FrameLayout
    private lateinit var nav: LinearLayout
    private val screens = HashMap<Int, Screen>()
    private var tab = 0

    private val tabs = listOf(
        "Home" to R.drawable.ic_home, "Discover" to R.drawable.ic_discover,
        "Trends" to R.drawable.ic_trends, "Saved" to R.drawable.ic_bookmark,
        "Settings" to R.drawable.ic_settings
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Palette.apply(this)
        val root = Ui.column(this)
        content = FrameLayout(this)
        root.addView(content, Ui.params(this, MATCH, 0, 1f))
        val line = View(this)
        line.setBackgroundColor(Palette.surface)
        root.addView(line, Ui.params(this, MATCH, dp(1)))
        nav = Ui.row(this)
        nav.setPadding(dp(10), dp(8), dp(10), dp(8))
        root.addView(nav)
        setContentView(root)
        showTab(savedInstanceState?.getInt("tab") ?: 0)
        UpdateJob.schedule(this)
        if (savedInstanceState == null && !Prefs.bool(this, "asked_notifications", false)) {
            Prefs.setBool(this, "asked_notifications", true)
            askForNotifications()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", tab)
    }

    override fun onResume() {
        super.onResume()
        Refresher.listener = { screens[tab]?.render() }
        if (System.currentTimeMillis() - Prefs.long(this, "last_refresh") > 10 * 60_000L) Refresher.start(this)
        screens[tab]?.render()
    }

    override fun onPause() {
        Refresher.listener = null
        super.onPause()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (tab != 0) showTab(0) else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    private fun screen(index: Int): Screen = screens.getOrPut(index) {
        when (index) {
            1 -> DiscoverScreen(this)
            2 -> TrendsScreen(this)
            3 -> SavedScreen(this)
            4 -> SettingsScreen(this)
            else -> HomeScreen(this)
        }
    }

    fun showTab(index: Int) {
        tab = index
        val s = screen(index)
        currentFocus?.clearFocus()
        getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(content.windowToken, 0)
        content.removeAllViews()
        content.addView(s.view, FrameLayout.LayoutParams(MATCH, MATCH))
        s.render()
        drawNav()
    }

    /** Bottom bar: the current page shows as a purple pill with its name. */
    private fun drawNav() {
        nav.removeAllViews()
        tabs.forEachIndexed { i, (name, icon) ->
            val on = i == tab
            val holder = FrameLayout(this)
            val pill = Ui.row(this)
            pill.gravity = Gravity.CENTER
            pill.background = Ui.touchable(if (on) Palette.primary else Color.TRANSPARENT, 24, this)
            pill.setPadding(dp(if (on) 12 else 10), dp(11), dp(if (on) 12 else 10), dp(11))
            pill.addView(Ui.icon(this, icon, if (on) Color.WHITE else Palette.muted),
                LinearLayout.LayoutParams(dp(22), dp(22)))
            if (on) pill.addView(Ui.lines(Ui.text(this, name, 12.5f, Color.WHITE, true), 1),
                Ui.params(this, WRAP, left = 7))
            pill.contentDescription = name
            pill.setOnClickListener { showTab(i) }
            holder.addView(pill, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER))
            nav.addView(holder, Ui.params(this, 0, WRAP, if (on) 1.9f else 1f))
        }
    }

    fun openDiscover(filter: String, search: Boolean = false) {
        showTab(1)
        val s = screen(1) as DiscoverScreen
        s.choose(filter)
        if (search) s.focusSearch()
    }

    fun openNewUpdates() = startActivity(Intent(this, NewUpdatesActivity::class.java))

    fun refresh() {
        Prefs.setLong(this, "tmdb_time", 0)
        Refresher.start(this)
    }

    fun menu() {
        val options = arrayOf("Movie websites", "Refresh now", "Notification settings", "Saved updates")
        Ui.dialog(this).setTitle("Get Movies Updates").setItems(options) { _, i ->
            when (i) {
                0 -> websites()
                1 -> refresh()
                2 -> showTab(4)
                else -> showTab(3)
            }
        }.show()
    }

    fun websites() {
        val names = Sources.WEBSITES.map { it.first }.toTypedArray()
        Ui.dialog(this).setTitle("Movie websites").setItems(names) { _, i ->
            Actions.openLink(this, Sources.WEBSITES[i].second)
        }.setNegativeButton("Close", null).show()
    }

    fun askForNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        screens[tab]?.render()
    }
}
