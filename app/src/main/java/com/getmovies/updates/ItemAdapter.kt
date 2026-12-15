package com.getmovies.updates

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

/** The rows of updates used on every list. */
class ItemAdapter(private val c: Context) : BaseAdapter() {
    private var list: List<Item> = emptyList()

    private class Holder(
        val picture: ImageView, val category: TextView, val title: TextView,
        val initial: TextView, val meta: TextView, val posted: TextView
    )

    fun show(items: List<Item>) {
        list = items
        notifyDataSetChanged()
    }

    override fun getCount() = list.size
    override fun getItem(position: Int): Item = list[position]
    override fun getItemId(position: Int) = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val view = convertView ?: create()
        val h = view.tag as Holder
        val item = list[position]
        Images.load(item.image, h.picture, c.dp(104))
        h.category.text = Ui.category(item)
        h.title.text = item.title
        Ui.setInitial(h.initial, item.source)
        h.meta.text = "${item.source}  •  ${Ui.whenText(item)}"
        val k = Store.kept(item.id)
        val flags = listOfNotNull(
            if (k?.posted == true) "✓ Posted" else null,
            if (k != null && k.summary.isNotEmpty()) "Summary saved" else null
        ).joinToString("  •  ")
        h.posted.text = flags
        h.posted.visibility = if (flags.isEmpty()) View.GONE else View.VISIBLE
        return view
    }

    private fun create(): View {
        val row = Ui.row(c)
        row.setPadding(c.dp(16), c.dp(8), c.dp(16), c.dp(8))
        val picture = ImageView(c)
        picture.scaleType = ImageView.ScaleType.CENTER_CROP
        Ui.rounded(picture, 16)
        row.addView(picture, LinearLayout.LayoutParams(c.dp(104), c.dp(104)))

        val words = Ui.column(c)
        words.gravity = Gravity.CENTER_VERTICAL
        val category = Ui.lines(Ui.text(c, "", 12f, Palette.muted), 1)
        val title = Ui.lines(Ui.text(c, "", 15f, bold = true), 3)
        val meta = Ui.lines(Ui.text(c, "", 11.5f, Palette.muted), 1)
        val initial = Ui.initial(c, 18)
        val posted = Ui.text(c, "✓ Posted", 11.5f, Palette.accentText, true)
        val bottom = Ui.row(c)
        bottom.addView(initial)
        bottom.addView(meta, Ui.params(c, 0, WRAP, 1f, left = 6))
        words.addView(category)
        words.addView(title, Ui.params(c, top = 4, bottom = 6))
        words.addView(bottom)
        words.addView(posted, Ui.params(c, top = 3))
        row.addView(words, Ui.params(c, 0, WRAP, 1f, left = 14))
        row.tag = Holder(picture, category, title, initial, meta, posted)
        return row
    }

    companion object {
        fun open(c: Context, item: Item, kind: String = "") {
            c.startActivity(Intent(c, DetailActivity::class.java).putExtra("id", item.id).putExtra("kind", kind))
        }

        /** A plain list with no divider lines that opens an update when tapped. */
        fun list(c: Context) = ListView(c).apply {
            divider = null
            setSelector(Ui.shape(Color.TRANSPARENT, 0, c))
            cacheColorHint = Color.TRANSPARENT
            clipToPadding = false
            setPadding(0, 0, 0, c.dp(12))
            setOnItemClickListener { parent, _, position, _ ->
                (parent.getItemAtPosition(position) as? Item)?.let { open(c, it) }
            }
        }
    }
}
