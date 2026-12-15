package com.getmovies.updates

import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar

/** One of the four pages reached from the bottom bar. */
interface Screen {
    val view: View
    fun render()
}

class HomeScreen(private val a: MainActivity) : Screen {
    override val view = Ui.column(a)
    private val bellDot = View(a)
    private val status = Ui.row(a)
    private val statusText = Ui.text(a, "", 12.5f, Palette.muted)
    private val spinner = ProgressBar(a)
    private val list = ItemAdapter.list(a)
    private val adapter = ItemAdapter(a)
    private val carousel = Carousel(a)
    private val breakingHeader = Ui.header(a, "Breaking News", "View all") { a.openDiscover("News") }
    private val latestHeader = Ui.header(a, "Latest Updates", "View all") { a.openDiscover("All") }
    private val empty = Ui.emptyMessage(a)

    init {
        val bar = Ui.row(a)
        bar.setPadding(a.dp(16), a.dp(10), a.dp(16), a.dp(4))
        bar.addView(Ui.circle(a, R.drawable.ic_menu, "Menu") { a.menu() })
        bar.addView(View(a), Ui.params(a, 0, 1, 1f))
        bar.addView(Ui.circle(a, R.drawable.ic_refresh, "Refresh") { a.refresh() })
        bar.addView(Ui.circle(a, R.drawable.ic_search, "Search") { a.openDiscover("All", true) },
            Ui.params(a, a.dp(44), a.dp(44), left = 8))
        val bell = FrameLayout(a)
        bell.addView(Ui.circle(a, R.drawable.ic_bell, "New updates") { a.openNewUpdates() },
            FrameLayout.LayoutParams(a.dp(44), a.dp(44)))
        bellDot.background = Ui.shape(0xFFFF3B6B.toInt(), 5, a)
        bell.addView(bellDot, FrameLayout.LayoutParams(a.dp(9), a.dp(9), Gravity.TOP or Gravity.END).apply {
            setMargins(0, a.dp(9), a.dp(10), 0)
        })
        bar.addView(bell, Ui.params(a, a.dp(44), a.dp(44), left = 8))
        view.addView(bar)

        status.setPadding(a.dp(16), a.dp(4), a.dp(16), 0)
        status.addView(spinner, LinearLayout.LayoutParams(a.dp(16), a.dp(16)))
        status.addView(statusText, Ui.params(a, left = 8))
        view.addView(status)

        val top = Ui.column(a)
        top.addView(breakingHeader)
        top.addView(carousel, Ui.params(a))
        top.addView(latestHeader)
        top.addView(empty)
        list.addHeaderView(top, null, false)
        list.adapter = adapter
        view.addView(list, Ui.params(a, MATCH, 0, 1f))
    }

    override fun render() {
        val all = Store.all()
        val news = all.filter { !it.isTmdb }
        val breaking = news.filter { Tag.NEWS in it.tags && it.image.isNotEmpty() }.take(6)
        val used = breaking.map { it.id }.toSet()
        // If the news sites cannot be reached, show the movie database titles instead.
        val latest = if (news.isEmpty()) all.take(30) else news.filter { it.id !in used }.take(30)

        val showBreaking = if (breaking.isEmpty()) View.GONE else View.VISIBLE
        breakingHeader.visibility = showBreaking
        carousel.visibility = showBreaking
        carousel.show(breaking)
        adapter.show(latest)
        empty.visibility = if (all.isEmpty()) View.VISIBLE else View.GONE
        empty.text = if (Refresher.isBusy) "Getting the latest movie updates…"
        else "No updates yet. Check your internet connection, then tap the refresh button."

        status.visibility = if (Refresher.isBusy) View.VISIBLE else View.GONE
        statusText.text = "Checking for new updates…"
        val opened = Prefs.long(a, "bell_opened")
        bellDot.visibility = if (all.any { it.firstSeen > opened }) View.VISIBLE else View.GONE
    }
}

class DiscoverScreen(private val a: MainActivity) : Screen {
    override val view = Ui.column(a)
    private val search = EditText(a)
    private val chips = Ui.row(a)
    private val chipScroll = HorizontalScrollView(a)
    private val list = ItemAdapter.list(a)
    private val adapter = ItemAdapter(a)
    private val empty = Ui.emptyMessage(a)
    private var chosen = "All"

    private val filters = listOf(
        "All" to "", "News" to Tag.NEWS, "Announcements" to Tag.ANNOUNCEMENT, "Upcoming" to Tag.UPCOMING,
        "This Month" to "month", "Trending" to Tag.TRENDING, "Trailers" to Tag.TRAILER,
        "Streaming" to Tag.STREAMING, "Movies" to Tag.MOVIE, "Series" to Tag.SERIES
    )

    init {
        // Stops the keyboard opening until the search box is tapped.
        view.isFocusableInTouchMode = true
        val bar = Ui.row(a)
        bar.setPadding(a.dp(16), a.dp(10), a.dp(16), 0)
        bar.addView(Ui.circle(a, R.drawable.ic_back, "Back") { a.showTab(0) })
        view.addView(bar)
        view.addView(Ui.text(a, "Discover", 28f, bold = true), Ui.params(a, left = 16, top = 10))
        view.addView(Ui.text(a, "Movie and series news from everywhere", 12.5f, Palette.muted),
            Ui.params(a, left = 16))

        val box = Ui.row(a)
        box.background = Ui.shape(Palette.surface, 24, a)
        box.setPadding(a.dp(16), 0, a.dp(8), 0)
        box.addView(Ui.icon(a, R.drawable.ic_search, Palette.muted), LinearLayout.LayoutParams(a.dp(20), a.dp(20)))
        search.hint = "Search"
        search.setSingleLine()
        search.textSize = 15f
        search.background = null
        search.setTextColor(Palette.text)
        search.setHintTextColor(Palette.muted)
        search.imeOptions = EditorInfo.IME_ACTION_SEARCH
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = render()
        })
        box.addView(search, Ui.params(a, 0, a.dp(48), 1f, left = 8))
        view.addView(box, Ui.params(a, left = 16, top = 14, right = 16))

        chipScroll.isHorizontalScrollBarEnabled = false
        chips.setPadding(a.dp(16), a.dp(12), a.dp(8), a.dp(8))
        chipScroll.addView(chips)
        view.addView(chipScroll)

        val body = FrameLayout(a)
        body.addView(list, FrameLayout.LayoutParams(MATCH, MATCH))
        body.addView(empty)
        list.adapter = adapter
        view.addView(body, Ui.params(a, MATCH, 0, 1f))
        drawChips()
    }

    private fun drawChips() {
        chips.removeAllViews()
        for ((name, _) in filters) {
            chips.addView(Ui.chip(a, name, name == chosen) { choose(name) }, Ui.params(a, WRAP, right = 8))
        }
    }

    fun choose(name: String) {
        chosen = name
        drawChips()
        render()
        list.setSelection(0)
        // Bring the chosen button into view.
        val index = filters.indexOfFirst { it.first == name }
        chipScroll.post {
            chips.getChildAt(index)?.let { chipScroll.smoothScrollTo(it.left - a.dp(60), 0) }
        }
    }

    fun focusSearch() {
        search.requestFocus()
        search.postDelayed({
            a.getSystemService(InputMethodManager::class.java)
                ?.showSoftInput(search, InputMethodManager.SHOW_IMPLICIT)
        }, 200)
    }

    override fun render() {
        val tag = filters.first { it.first == chosen }.second
        val month = Tmdb.today().take(7)
        var items = Store.all().filter {
            when (tag) {
                "" -> true
                "month" -> it.releaseDate.startsWith(month)
                else -> tag in it.tags
            }
        }
        val words = search.text.toString().trim().lowercase().split(' ').filter { it.isNotEmpty() }
        if (words.isNotEmpty()) {
            items = items.filter { item ->
                val all = "${item.title} ${item.summary} ${item.source}".lowercase()
                words.all { it in all }
            }
        }
        items = when (tag) {
            "month" -> items.sortedBy { it.releaseDate }
            // The release calendar first, soonest at the top, then news about what is coming.
            Tag.UPCOMING -> items.filter { it.isTmdb }.sortedBy { it.releaseDate } + items.filter { !it.isTmdb }
            "" -> items.sortedByDescending { if (it.isTmdb) it.time - 43_200_000L else it.time }
            else -> items
        }
        adapter.show(items)
        empty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        val needsKey = tag in listOf("month", Tag.UPCOMING, Tag.TRENDING) && Prefs.tmdbKey(a).isEmpty()
        empty.text = when {
            words.isNotEmpty() -> "Nothing matches your search."
            needsKey -> "Add your TMDB key in Settings to see these titles."
            Refresher.isBusy -> "Checking for new updates…"
            else -> "Nothing here yet."
        }
    }
}

class SavedScreen(private val a: MainActivity) : Screen {
    override val view = Ui.column(a)
    private val chips = Ui.row(a)
    private val list = ItemAdapter.list(a)
    private val adapter = ItemAdapter(a)
    private val empty = Ui.emptyMessage(a)
    private var chosen = "Saved"

    init {
        view.addView(Ui.text(a, "Saved", 28f, bold = true), Ui.params(a, left = 16, top = 18))
        chips.setPadding(a.dp(16), a.dp(12), a.dp(8), a.dp(8))
        val chipScroll = HorizontalScrollView(a)
        chipScroll.isHorizontalScrollBarEnabled = false
        chipScroll.addView(chips)
        view.addView(chipScroll)
        val body = FrameLayout(a)
        body.addView(list, FrameLayout.LayoutParams(MATCH, MATCH))
        body.addView(empty)
        list.adapter = adapter
        view.addView(body, Ui.params(a, MATCH, 0, 1f))
    }

    override fun render() {
        chips.removeAllViews()
        for (name in listOf("Saved", "Summaries", "Reminders", "Posted")) {
            chips.addView(Ui.chip(a, name, name == chosen) {
                chosen = name
                render()
            }, Ui.params(a, WRAP, right = 8))
        }
        val items = Store.keptList().filter {
            when (chosen) {
                "Summaries" -> it.summary.isNotEmpty()
                "Reminders" -> it.remind
                "Posted" -> it.posted
                else -> it.saved
            }
        }.let { list -> if (chosen == "Summaries") list.sortedByDescending { it.summarized } else list }
            .map { it.item }
        adapter.show(if (chosen == "Reminders") items.sortedBy { it.releaseDate } else items)
        empty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        empty.text = when (chosen) {
            "Summaries" -> "Open an update and tap the summary button. Your summaries are kept here."
            "Reminders" -> "Open an upcoming title and tap \"Remind me\"."
            "Posted" -> "Updates you mark as posted appear here."
            else -> "Tap the bookmark on an update to keep it here."
        }
    }
}
