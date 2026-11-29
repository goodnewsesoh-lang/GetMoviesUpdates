package com.getmovies.updates

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import kotlin.math.roundToInt

/** The sliding "Breaking News" cards with dots underneath. */
class Carousel(private val c: Context) : LinearLayout(c) {
    private val screen = c.resources.displayMetrics.widthPixels
    private val cardWidth = screen - c.dp(68)
    private val step = cardWidth + c.dp(12)
    private val cards = Ui.row(c)
    private val dots = Ui.row(c)
    private var count = 0
    private var shown = ""
    private var marked = -1

    @SuppressLint("ClickableViewAccessibility")
    private inner class Snap : HorizontalScrollView(c) {
        private var startX = 0f

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) startX = ev.x
            return super.onInterceptTouchEvent(ev)
        }

        override fun onTouchEvent(ev: MotionEvent): Boolean {
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) startX = ev.x
            if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
                val moved = ev.x - startX
                var page = (scrollX.toFloat() / step).roundToInt()
                // A short flick is enough to move one card.
                val nearest = page * step
                if (moved < -c.dp(30) && nearest <= scrollX) page++
                if (moved > c.dp(30) && nearest >= scrollX) page--
                super.onTouchEvent(ev)
                val target = page.coerceIn(0, maxOf(0, count - 1)) * step
                post { smoothScrollTo(target, 0) }
                return true
            }
            return super.onTouchEvent(ev)
        }

        override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
            super.onScrollChanged(l, t, oldl, oldt)
            mark((l.toFloat() / step).roundToInt())
        }
    }

    private val scroller = Snap()

    init {
        orientation = VERTICAL
        scroller.isHorizontalScrollBarEnabled = false
        scroller.clipToPadding = false
        val side = (screen - step) / 2
        cards.setPadding(side, 0, side, 0)
        scroller.addView(cards)
        addView(scroller, LinearLayout.LayoutParams(MATCH, WRAP))
        dots.gravity = Gravity.CENTER
        addView(dots, Ui.params(c, top = 10))
    }

    fun show(items: List<Item>) {
        val key = items.joinToString { it.id + it.image }
        if (key == shown) return
        shown = key
        count = items.size
        cards.removeAllViews()
        dots.removeAllViews()
        for (item in items) {
            cards.addView(card(item), LinearLayout.LayoutParams(cardWidth, c.dp(196)).apply {
                setMargins(c.dp(6), 0, c.dp(6), 0)
            })
            dots.addView(View(c))
        }
        scroller.scrollTo(0, 0)
        marked = -1
        mark(0)
    }

    private fun mark(page: Int) {
        val current = page.coerceIn(0, maxOf(0, count - 1))
        // Redraw the dots only when the card changes, so sliding stays smooth.
        if (current == marked) return
        marked = current
        for (i in 0 until dots.childCount) {
            val on = i == current
            val dot = dots.getChildAt(i)
            dot.background = Ui.shape(if (on) Palette.primary else Palette.surface, 4, c)
            dot.layoutParams = LinearLayout.LayoutParams(c.dp(if (on) 18 else 7), c.dp(7)).apply {
                setMargins(c.dp(3), 0, c.dp(3), 0)
            }
        }
    }

    private fun card(item: Item): View {
        val frame = FrameLayout(c)
        Ui.rounded(frame, 22)
        val picture = ImageView(c)
        picture.scaleType = ImageView.ScaleType.CENTER_CROP
        Images.load(item.wideImage.ifEmpty { item.image }, picture, cardWidth)
        frame.addView(picture, FrameLayout.LayoutParams(MATCH, MATCH))
        val shade = View(c)
        shade.background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
            intArrayOf(0xE6000000.toInt(), 0x55000000, 0x00000000))
        frame.addView(shade, FrameLayout.LayoutParams(MATCH, MATCH))
        frame.addView(Ui.badge(c, Tag.label(item.kind)),
            FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.START).apply {
                setMargins(c.dp(14), c.dp(14), 0, 0)
            })
        val words = Ui.column(c)
        words.setPadding(c.dp(16), 0, c.dp(16), c.dp(14))
        words.addView(Ui.lines(Ui.text(c, "${item.source}  •  ${Ui.ago(item.time)}", 11.5f, 0xDDFFFFFF.toInt()), 1))
        words.addView(Ui.lines(Ui.text(c, item.title, 16.5f, Color.WHITE, true), 2), Ui.params(c, top = 4))
        frame.addView(words, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
        frame.setOnClickListener { ItemAdapter.open(c, item) }
        return frame
    }
}
