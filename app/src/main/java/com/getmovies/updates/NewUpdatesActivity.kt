package com.getmovies.updates

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.widget.FrameLayout

/** Everything that arrived recently, newest arrival first. Opened from the bell. */
class NewUpdatesActivity : Activity() {
    private lateinit var adapter: ItemAdapter
    private lateinit var empty: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Palette.apply(this)
        val page = Ui.column(this)
        val bar = Ui.row(this)
        bar.setPadding(dp(16), dp(10), dp(16), dp(8))
        bar.addView(Ui.circle(this, R.drawable.ic_back, "Back") { finish() })
        bar.addView(Ui.text(this, "New updates", 20f, bold = true), Ui.params(this, left = 14))
        page.addView(bar)
        val body = FrameLayout(this)
        val list = ItemAdapter.list(this)
        adapter = ItemAdapter(this)
        list.adapter = adapter
        body.addView(list, FrameLayout.LayoutParams(MATCH, MATCH))
        val message = Ui.emptyMessage(this)
        message.text = "No updates yet."
        empty = message
        body.addView(message)
        page.addView(body, Ui.params(this, MATCH, 0, 1f))
        setContentView(page)
    }

    override fun onResume() {
        super.onResume()
        val items = Store.all().sortedByDescending { it.firstSeen }.take(80)
        adapter.show(items)
        empty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        Prefs.setLong(this, "bell_opened", System.currentTimeMillis())
    }
}
