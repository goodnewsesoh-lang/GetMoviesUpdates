package com.getmovies.updates

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import kotlin.concurrent.thread

/** One update: large picture, summary and the posting buttons. */
class DetailActivity : Activity() {
    private lateinit var item: Item
    private var details: Tmdb.Details? = null
    private var trailer = ""
    private var kindOverride = ""
    private var working = false
    private lateinit var summaryBox: LinearLayout

    private lateinit var bookmark: ImageView
    private lateinit var bar: LinearLayout
    private lateinit var facts: LinearLayout
    private lateinit var extras: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Palette.apply(this)
        val id = intent.getStringExtra("id") ?: intent.data?.lastPathSegment ?: ""
        val found = Store.find(id)
        if (found == null) {
            Actions.toast(this, "This update is no longer available.")
            startActivity(Intent(this, MainActivity::class.java))
            finish()
            return
        }
        item = found
        kindOverride = intent.getStringExtra("kind") ?: ""
        if (item.videoId.isNotEmpty()) trailer = item.link

        // Let the picture run up behind the status bar.
        window.statusBarColor = 0x55000000
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            (if (Palette.dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)

        val root = Ui.column(this)
        val area = FrameLayout(this)
        val scroll = ScrollView(this)
        val page = Ui.column(this)
        page.addView(picture(), Ui.params(this, MATCH, dp(360)))
        page.addView(sheet(), Ui.params(this, top = -26))
        scroll.addView(page)
        area.addView(scroll, FrameLayout.LayoutParams(MATCH, MATCH))
        area.addView(topButtons(), FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))
        root.addView(area, Ui.params(this, MATCH, 0, 1f))
        bar = Ui.row(this)
        bar.setPadding(dp(8), dp(8), dp(8), dp(8))
        bar.setBackgroundColor(Palette.background)
        root.addView(bar)
        setContentView(root)
        drawBar()
        drawSummary()
        drawExtras()
        if (item.isTmdb) loadDetails()
    }

    private fun picture(): View {
        val frame = FrameLayout(this)
        frame.setBackgroundColor(Palette.surface)
        val image = ImageView(this)
        image.scaleType = ImageView.ScaleType.CENTER_CROP
        Images.load(item.wideImage.ifEmpty { item.image }, image, resources.displayMetrics.widthPixels)
        frame.addView(image, FrameLayout.LayoutParams(MATCH, MATCH))
        val shade = View(this)
        shade.background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
            intArrayOf(0xEE000000.toInt(), 0x55000000, 0x22000000))
        frame.addView(shade, FrameLayout.LayoutParams(MATCH, MATCH))
        val words = Ui.column(this)
        words.setPadding(dp(20), 0, dp(20), dp(46))
        words.addView(Ui.badge(this, Tag.label(kind())), Ui.params(this, WRAP))
        words.addView(Ui.lines(Ui.text(this, item.title, 22f, Color.WHITE, true), 5), Ui.params(this, top = 10))
        words.addView(Ui.text(this, "${Ui.category(item)}  •  ${Ui.whenText(item)}", 12f, 0xDDFFFFFF.toInt()),
            Ui.params(this, top = 8))
        frame.addView(words, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
        return frame
    }

    private fun topButtons(): View {
        val row = Ui.row(this)
        val res = resources.getIdentifier("status_bar_height", "dimen", "android")
        val statusBar = if (res > 0) resources.getDimensionPixelSize(res) else dp(24)
        row.setPadding(dp(16), statusBar + dp(8), dp(16), 0)
        val glass = 0x88000000.toInt()
        row.addView(Ui.circle(this, R.drawable.ic_back, "Back", glass, Color.WHITE) { goBack() })
        row.addView(View(this), Ui.params(this, 0, 1, 1f))
        bookmark = Ui.circle(this, R.drawable.ic_bookmark, "Save", glass, Color.WHITE) { toggleSaved() }
        row.addView(bookmark)
        row.addView(Ui.circle(this, R.drawable.ic_more, "More", glass, Color.WHITE) { more() },
            Ui.params(this, dp(44), dp(44), left = 8))
        drawBookmark()
        return row
    }

    private fun sheet(): View {
        val sheet = Ui.column(this)
        val corner = dp(26).toFloat()
        sheet.background = GradientDrawable().apply {
            setColor(Palette.background)
            cornerRadii = floatArrayOf(corner, corner, corner, corner, 0f, 0f, 0f, 0f)
        }
        sheet.setPadding(dp(20), dp(20), dp(20), dp(24))
        val source = Ui.row(this)
        val circle = Ui.initial(this, 36)
        Ui.setInitial(circle, item.source)
        source.addView(circle)
        source.addView(Ui.text(this, item.source, 16f, bold = true), Ui.params(this, left = 10))
        sheet.addView(source)
        val summary = Ui.text(this, item.summary.ifEmpty { "No summary was provided. Open the full story to read it." },
            15.5f)
        summary.setLineSpacing(0f, 1.35f)
        summary.setTextIsSelectable(true)
        sheet.addView(summary, Ui.params(this, top = 14))
        facts = Ui.column(this)
        sheet.addView(facts)
        summaryBox = Ui.column(this)
        sheet.addView(summaryBox, Ui.params(this, top = 14))
        extras = Ui.column(this)
        sheet.addView(extras, Ui.params(this, top = 8))
        return sheet
    }

    private fun drawFacts() {
        facts.removeAllViews()
        val d = details ?: return
        val country = Prefs.country(this)
        val name = Prefs.COUNTRIES.firstOrNull { it.first == country }?.second ?: country
        val rows = listOf(
            "Release date" to (if (item.releaseDate.isEmpty()) "" else Ui.niceDate(item.releaseDate, "d MMMM yyyy")),
            "Genre" to d.genres,
            "Length" to d.runtime,
            "Status" to d.status,
            "Streaming in $name" to d.streaming.ifEmpty { "Not listed yet" },
            "Rent or buy in $name" to d.rentOrBuy
        )
        for ((label, value) in rows) {
            if (value.isEmpty()) continue
            facts.addView(Ui.text(this, label, 12f, Palette.muted), Ui.params(this, top = 12))
            facts.addView(Ui.text(this, value, 15f))
        }
    }

    private fun drawExtras() {
        extras.removeAllViews()
        if (trailer.isNotEmpty()) {
            extras.addView(Ui.button(this, "▶  Watch trailer") { Actions.openLink(this, trailer) },
                Ui.params(this, top = 10))
        }
        if (item.releaseDate > Tmdb.today()) {
            val on = Store.kept(item.id)?.remind == true
            extras.addView(Ui.button(this, if (on) "Reminder on ✓" else "Remind me", false) {
                Store.change(item) { it.copy(remind = !on, reminded = 0) }
                if (!on) Actions.toast(this,
                    if (Prefs.notifications(this) && Prefs.notifyFor(this, "reminder"))
                        "You'll be reminded the day before and on release day."
                    else "Saved. Turn on release reminders in Settings to be notified.")
                drawExtras()
            }, Ui.params(this, top = 10))
        }
        if (item.videoId.isEmpty()) {
            val label = if (item.isTmdb) "Open on TMDB" else "Read full story"
            extras.addView(Ui.button(this, label, trailer.isEmpty()) { Actions.openLink(this, item.link) },
                Ui.params(this, top = 10))
        }
    }

    private fun drawBar() {
        bar.removeAllViews()
        val posted = Store.isPosted(item.id)
        action(R.drawable.ic_copy, "Copy", false) { Actions.copy(this, text()) }
        action(R.drawable.ic_send, "WhatsApp", true) {
            choosePicture("Share which picture?") { Actions.share(this, text(), it) }
        }
        action(R.drawable.ic_download, "Picture", false) {
            if (item.image.isEmpty() && item.wideImage.isEmpty()) Actions.toast(this, "This update has no picture.")
            else choosePicture("Save which picture?") { Actions.savePicture(this, it) }
        }
        action(R.drawable.ic_check, if (posted) "Posted ✓" else "Mark posted", posted) {
            Store.change(item) { it.copy(posted = !posted) }
            drawBar()
        }
    }

    private fun action(icon: Int, label: String, strong: Boolean, click: () -> Unit) {
        val box = Ui.column(this)
        box.gravity = Gravity.CENTER
        box.background = Ui.touchable(if (strong) Palette.primary else Palette.surface, 18, this)
        box.setPadding(dp(2), dp(9), dp(2), dp(8))
        val color = if (strong) Color.WHITE else Palette.text
        box.addView(Ui.icon(this, icon, color), LinearLayout.LayoutParams(dp(22), dp(22)))
        box.addView(Ui.lines(Ui.text(this, label, 11.5f, color, true), 1), Ui.params(this, WRAP, top = 3))
        box.contentDescription = label
        box.setOnClickListener { click() }
        bar.addView(box, Ui.params(this, 0, WRAP, 1f, left = 4, right = 4))
    }

    private fun text() =
        Actions.compose(this, item, details, trailer, Store.kept(item.id)?.summary ?: "")

    private fun kind(): String = kindOverride.ifEmpty { item.kind }

    private fun drawSummary() {
        summaryBox.removeAllViews()
        val label = Summarizer.label(kind())
        val kept = Store.kept(item.id)
        val summary = kept?.summary ?: ""
        if (summary.isEmpty()) {
            if (working) {
                summaryBox.addView(Ui.text(this, "Making the summary…", 14f, Palette.muted))
            } else {
                summaryBox.addView(Ui.button(this, "Get " + label.lowercase(java.util.Locale.US)) { summarize() })
            }
            return
        }
        val card = Ui.column(this)
        card.background = Ui.shape(Palette.surface, 18, this)
        card.setPadding(dp(16), dp(14), dp(16), dp(14))
        val head = Ui.row(this)
        head.addView(Ui.text(this, kept?.summaryLabel?.ifEmpty { label } ?: label, 15f, Palette.accentText, true),
            Ui.params(this, 0, WRAP, 1f))
        head.addView(Ui.text(this, Ui.ago(kept?.summarized ?: 0L), 11.5f, Palette.muted))
        card.addView(head)
        val body = Ui.text(this, summary, 15f)
        body.setLineSpacing(0f, 1.3f)
        body.setTextIsSelectable(true)
        card.addView(body, Ui.params(this, top = 8))
        card.addView(Ui.text(this, "Copy and WhatsApp below now use this summary.", 11.5f, Palette.muted),
            Ui.params(this, top = 8))
        val row = Ui.row(this)
        val buttons = listOf<Pair<String, () -> Unit>>(
            "Copy" to { Actions.copy(this, summary) },
            "Edit" to { editSummary(summary) },
            "Redo" to { summarize() },
            "Delete" to { deleteSummary() }
        )
        for ((name, click) in buttons) {
            val b = Ui.button(this, name, false, click)
            b.setPadding(dp(4), dp(10), dp(4), dp(10))
            row.addView(b, Ui.params(this, 0, WRAP, 1f, left = 3, right = 3))
        }
        card.addView(row, Ui.params(this, top = 12))
        summaryBox.addView(card)
        if (working) summaryBox.addView(Ui.text(this, "Making a new summary…", 12.5f, Palette.muted),
            Ui.params(this, top = 8))
    }

    private fun summarize() {
        if (working) return
        working = true
        drawSummary()
        val c = applicationContext
        val label = Summarizer.label(kind())
        val chosen = kind()
        thread {
            val result = try {
                Summarizer.summarize(c, item, details, chosen)
            } catch (_: Exception) {
                null
            }
            runOnUiThread {
                working = false
                if (result == null || result.text.isBlank()) {
                    Actions.toast(c, "Couldn't make a summary. Check your connection and try again.")
                } else {
                    Store.change(item) {
                        it.copy(summary = result.text, summaryLabel = label, summarized = System.currentTimeMillis())
                    }
                    if (!result.full) {
                        Actions.toast(c, "The full story couldn't be opened, so this summary uses the short description.")
                    }
                }
                if (!isDestroyed) drawSummary()
            }
        }
    }

    private fun editSummary(current: String) {
        val input = android.widget.EditText(Ui.dialog(this).context)
        input.setText(current)
        input.minLines = 5
        input.gravity = Gravity.TOP
        Ui.dialog(this).setTitle("Edit summary").setView(input)
            .setPositiveButton("Save") { _, _ ->
                val text = input.text.toString().trim()
                if (text.isNotEmpty()) {
                    Store.change(item) { it.copy(summary = text) }
                    drawSummary()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun deleteSummary() {
        Ui.dialog(this).setMessage("Delete this summary?")
            .setPositiveButton("Delete") { _, _ ->
                Store.change(item) { it.copy(summary = "", summaryLabel = "", summarized = 0) }
                drawSummary()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** Movie database titles have two pictures: the poster and a wide scene. */
    private fun choosePicture(title: String, use: (String) -> Unit) {
        if (item.image.isNotEmpty() && item.wideImage.isNotEmpty()) {
            Ui.dialog(this).setTitle(title).setItems(arrayOf("Poster", "Wide picture")) { _, i ->
                // The saved and shared copies use the larger size.
                val chosen = if (i == 0) item.image.replace("/w500/", "/w780/")
                else item.wideImage.replace("/w780/", "/w1280/")
                use(chosen)
            }.show()
        } else {
            use(item.image.ifEmpty { item.wideImage })
        }
    }

    private fun toggleSaved() {
        val saved = Store.kept(item.id)?.saved == true
        Store.change(item) { it.copy(saved = !saved) }
        drawBookmark()
        Actions.toast(this, if (saved) "Removed from Saved" else "Saved")
    }

    private fun drawBookmark() {
        val saved = Store.kept(item.id)?.saved == true
        bookmark.setImageResource(if (saved) R.drawable.ic_bookmark_filled else R.drawable.ic_bookmark)
    }

    private fun more() {
        val options = arrayOf("Copy title only", "Copy link", "Open original page", "Share to another app")
        Ui.dialog(this).setItems(options) { _, i ->
            when (i) {
                0 -> Actions.copy(this, item.title)
                1 -> Actions.copy(this, item.link)
                2 -> Actions.openLink(this, item.link)
                else -> Actions.share(this, text(), item.image.ifEmpty { item.wideImage }, true)
            }
        }.show()
    }

    private fun loadDetails() {
        val c = applicationContext
        thread {
            val result = try {
                Tmdb.details(c, item)
            } catch (_: Exception) {
                null
            }
            runOnUiThread {
                if (result == null || isDestroyed) return@runOnUiThread
                details = result
                if (result.trailerKey.isNotEmpty()) trailer = "https://www.youtube.com/watch?v=${result.trailerKey}"
                drawFacts()
                drawExtras()
            }
        }
    }

    private fun goBack() {
        // Opened from a notification: go to the app's home page instead of leaving.
        if (isTaskRoot) startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = goBack()
}
