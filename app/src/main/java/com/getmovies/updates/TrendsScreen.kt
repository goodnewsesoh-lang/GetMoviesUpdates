package com.getmovies.updates

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView

class TrendsScreen(private val a: MainActivity) : Screen {
    override val view = Ui.column(a)
    private val page = Ui.column(a)

    init {
        val bar = Ui.row(a)
        bar.setPadding(a.dp(16), a.dp(14), a.dp(16), a.dp(4))
        val words = Ui.column(a)
        words.addView(Ui.text(a, "Trends", 28f, bold = true))
        words.addView(Ui.text(a, "What is heating up in movies and series", 12.5f, Palette.muted))
        bar.addView(words, Ui.params(a, 0, WRAP, 1f))
        bar.addView(Ui.circle(a, R.drawable.ic_refresh, "Refresh") { a.refresh() })
        view.addView(bar)
        val scroll = ScrollView(a)
        scroll.addView(page)
        view.addView(scroll, Ui.params(a, MATCH, 0, 1f))
    }

    private fun message(text: String, click: (() -> Unit)? = null) {
        val t = Ui.text(a, text, 14f, Palette.muted)
        t.gravity = Gravity.CENTER
        t.setPadding(a.dp(32), a.dp(40), a.dp(32), a.dp(40))
        if (click != null) t.setOnClickListener { click() }
        page.addView(t)
    }

    override fun render() {
        page.removeAllViews()
        if (Prefs.tmdbKey(a).isEmpty()) {
            message("Add your TMDB key in Settings to see trends.") { a.showTab(4) }
            return
        }
        val result = try {
            Trends.compute(a)
        } catch (_: Exception) {
            null
        }
        if (result == null || result.all.isEmpty()) {
            message(if (Refresher.isBusy) "Working out what is trending…"
            else "No trends yet. Tap the refresh button and wait a moment.")
            return
        }
        if (!result.hasYoutube) {
            val note = Ui.text(a, "Trailer views are not included yet. Add a YouTube key in Settings to improve the scores.",
                12f, Palette.accentText)
            note.background = Ui.shape(Palette.surface, 14, a)
            note.setPadding(a.dp(14), a.dp(10), a.dp(14), a.dp(10))
            note.setOnClickListener { a.showTab(4) }
            page.addView(note, Ui.params(a, left = 16, top = 8, right = 16))
        }
        section("Hot now", "Highest scores right now", result.hot, true)
        section("About to peak", "Rising fast or releasing soon", result.peaking, false)
        section("Cooling off", "Losing attention since yesterday", result.cooling, false)
        val legend = Ui.text(a, "The score is out of 100. It combines TMDB trending, news mentions, release timing " +
            "and trailer views. It is a guide, not a promise.", 11.5f, Palette.muted)
        legend.setPadding(a.dp(16), a.dp(20), a.dp(16), a.dp(28))
        page.addView(legend)
    }

    private fun section(title: String, note: String, list: List<Trends.Entry>, numbered: Boolean) {
        if (list.isEmpty()) return
        page.addView(Ui.text(a, title, 18f, bold = true), Ui.params(a, left = 16, top = 18))
        page.addView(Ui.text(a, note, 12f, Palette.muted), Ui.params(a, left = 16, bottom = 4))
        list.forEachIndexed { index, e -> page.addView(row(e, if (numbered) index + 1 else 0)) }
    }

    private fun heat(score: Int): Int = when {
        score >= 70 -> 0xFFE11D48.toInt()
        score >= 45 -> 0xFFEA580C.toInt()
        else -> Palette.primary
    }

    private fun row(e: Trends.Entry, number: Int): View {
        val item = e.item
        val row = Ui.row(a)
        row.setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(8))
        row.background = Ui.touchable(Color.TRANSPARENT, 0, a)
        if (number > 0) {
            val n = Ui.text(a, number.toString(), 15f, Palette.muted, true)
            n.gravity = Gravity.CENTER
            row.addView(n, LinearLayout.LayoutParams(a.dp(24), WRAP))
        }
        val poster = ImageView(a)
        poster.scaleType = ImageView.ScaleType.CENTER_CROP
        Ui.rounded(poster, 12)
        Images.load(item.image, poster, a.dp(64))
        row.addView(poster, Ui.params(a, a.dp(64), a.dp(92), left = if (number > 0) 4 else 0))

        val words = Ui.column(a)
        words.addView(Ui.lines(Ui.text(a, item.title, 15f, bold = true), 2))
        val media = if (item.tmdbType == "tv") "Series" else "Movie"
        val date = if (item.releaseDate.isEmpty()) "" else "  •  ${Ui.niceDate(item.releaseDate)}"
        words.addView(Ui.text(a, media + date, 11.5f, Palette.muted), Ui.params(a, top = 2))
        words.addView(Ui.lines(Ui.text(a, e.reason, 12.5f, Palette.accentText), 3), Ui.params(a, top = 5))
        row.addView(words, Ui.params(a, 0, WRAP, 1f, left = 12, right = 8))

        val side = Ui.column(a)
        side.gravity = Gravity.CENTER_HORIZONTAL
        val badge = Ui.text(a, e.score.toString(), 15f, Color.WHITE, true)
        badge.gravity = Gravity.CENTER
        badge.background = Ui.shape(heat(e.score), 22, a)
        side.addView(badge, LinearLayout.LayoutParams(a.dp(44), a.dp(44)))
        if (e.hasHistory && Math.abs(e.delta) >= 3) {
            val up = e.delta > 0
            side.addView(Ui.text(a, (if (up) "▲ " else "▼ ") + Math.abs(e.delta), 11f,
                if (up) 0xFF16A34A.toInt() else 0xFFDC2626.toInt(), true), Ui.params(a, WRAP, top = 3))
        }
        row.addView(side)
        row.setOnClickListener { ItemAdapter.open(a, item, Tag.TRENDING) }
        return row
    }
}
