package com.getmovies.updates

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Locale

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

/** White and purple, with a dark version. */
object Palette {
    var dark = false
        private set

    val primary get() = Color.parseColor(if (dark) "#8B5CF6" else "#6D28D9")
    val accentText get() = Color.parseColor(if (dark) "#B79CFF" else "#6D28D9")
    val background get() = Color.parseColor(if (dark) "#0F0B17" else "#FFFFFF")
    val surface get() = Color.parseColor(if (dark) "#1E182B" else "#F4F2F8")
    val text get() = Color.parseColor(if (dark) "#F4F1FA" else "#15111F")
    val muted get() = Color.parseColor(if (dark) "#A49DB8" else "#6F6A7E")

    fun apply(activity: Activity) {
        val night = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        dark = when (Prefs.theme(activity)) {
            Prefs.THEME_DARK -> true
            Prefs.THEME_PHONE -> night == Configuration.UI_MODE_NIGHT_YES
            else -> false
        }
        val window = activity.window
        window.setBackgroundDrawable(ColorDrawable(background))
        window.statusBarColor = background
        window.navigationBarColor = background
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (dark) 0 else
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
    }
}

object Ui {
    fun shape(color: Int, radius: Int, c: Context) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = c.dp(radius).toFloat()
    }

    fun touchable(color: Int, radius: Int, c: Context) = RippleDrawable(
        ColorStateList.valueOf(Color.argb(50, 139, 92, 246)),
        shape(color, radius, c), shape(Color.WHITE, radius, c)
    )

    fun text(c: Context, value: CharSequence, size: Float, color: Int = Palette.text, bold: Boolean = false) =
        TextView(c).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }

    fun lines(view: TextView, count: Int): TextView {
        view.maxLines = count
        view.ellipsize = TextUtils.TruncateAt.END
        return view
    }

    fun column(c: Context) = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }

    fun row(c: Context) = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    fun params(
        c: Context, width: Int = MATCH, height: Int = WRAP, weight: Float = 0f,
        left: Int = 0, top: Int = 0, right: Int = 0, bottom: Int = 0
    ) = LinearLayout.LayoutParams(width, height, weight).apply {
        setMargins(c.dp(left), c.dp(top), c.dp(right), c.dp(bottom))
    }

    fun icon(c: Context, res: Int, color: Int = Palette.text) = ImageView(c).apply {
        setImageResource(res)
        imageTintList = ColorStateList.valueOf(color)
    }

    /** The round buttons at the top of each screen. */
    fun circle(
        c: Context, res: Int, label: String, fill: Int = Palette.surface,
        tint: Int = Palette.text, onClick: () -> Unit
    ): ImageView = icon(c, res, tint).apply {
        background = touchable(fill, 22, c)
        val p = c.dp(11)
        setPadding(p, p, p, p)
        contentDescription = label
        layoutParams = LinearLayout.LayoutParams(c.dp(44), c.dp(44))
        setOnClickListener { onClick() }
    }

    fun chip(c: Context, label: String, selected: Boolean, onClick: () -> Unit) =
        text(c, label, 13.5f, if (selected) Color.WHITE else Palette.muted, selected).apply {
            background = touchable(if (selected) Palette.primary else Palette.surface, 20, c)
            setPadding(c.dp(18), c.dp(9), c.dp(18), c.dp(9))
            setOnClickListener { onClick() }
        }

    fun button(c: Context, label: String, filled: Boolean = true, onClick: () -> Unit) =
        text(c, label, 14.5f, if (filled) Color.WHITE else Palette.accentText, true).apply {
            gravity = Gravity.CENTER
            background = touchable(if (filled) Palette.primary else Palette.surface, 24, c)
            setPadding(c.dp(18), c.dp(13), c.dp(18), c.dp(13))
            setOnClickListener { onClick() }
        }

    fun badge(c: Context, label: String) = text(c, label, 11.5f, Color.WHITE, true).apply {
        background = shape(Palette.primary, 14, c)
        setPadding(c.dp(12), c.dp(5), c.dp(12), c.dp(5))
    }

    /** A coloured circle with the first letter of the source. */
    fun initial(c: Context, size: Int) = text(c, "", size / 2.2f, Color.WHITE, true).apply {
        gravity = Gravity.CENTER
        includeFontPadding = false
        layoutParams = LinearLayout.LayoutParams(c.dp(size), c.dp(size))
    }

    fun setInitial(view: TextView, source: String) {
        val colors = intArrayOf(0xFF6D28D9.toInt(), 0xFFB91C5C.toInt(), 0xFF0F766E.toInt(),
            0xFFB45309.toInt(), 0xFF1D4ED8.toInt())
        view.text = source.take(1).uppercase()
        view.background = shape(colors[Math.floorMod(source.hashCode(), colors.size)], 40, view.context)
    }

    fun rounded(view: View, radius: Int) {
        view.background = shape(Palette.surface, radius, view.context)
        view.clipToOutline = true
    }

    fun header(c: Context, title: String, action: String? = null, onClick: () -> Unit = {}): LinearLayout =
        row(c).apply {
            setPadding(c.dp(16), c.dp(14), c.dp(16), c.dp(10))
            addView(text(c, title, 18f, bold = true), params(c, 0, WRAP, 1f))
            if (action != null) addView(text(c, action, 13f, Palette.accentText, true).apply {
                setPadding(c.dp(10), c.dp(6), 0, c.dp(6))
                setOnClickListener { onClick() }
            }, params(c, WRAP))
        }

    fun emptyMessage(c: Context) = text(c, "", 14.5f, Palette.muted).apply {
        gravity = Gravity.CENTER
        setPadding(c.dp(36), c.dp(48), c.dp(36), c.dp(48))
        layoutParams = FrameLayout.LayoutParams(MATCH, WRAP)
    }

    fun dialog(c: Context) = AlertDialog.Builder(
        c, if (Palette.dark) android.R.style.Theme_Material_Dialog_Alert
        else android.R.style.Theme_Material_Light_Dialog_Alert
    )

    fun ago(time: Long): String {
        val minutes = (System.currentTimeMillis() - time) / 60_000
        return when {
            minutes < 2 -> "Just now"
            minutes < 60 -> "$minutes minutes ago"
            minutes < 120 -> "1 hour ago"
            minutes < 1440 -> "${minutes / 60} hours ago"
            minutes < 2880 -> "1 day ago"
            else -> "${minutes / 1440} days ago"
        }
    }

    fun niceDate(date: String, pattern: String = "d MMM yyyy"): String = try {
        val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(date)
        if (d == null) date else SimpleDateFormat(pattern, Locale.US).format(d)
    } catch (_: Exception) {
        date
    }

    fun whenText(item: Item): String = when {
        item.releaseDate.isEmpty() -> ago(item.time)
        item.releaseDate > Tmdb.today() -> "Releases ${niceDate(item.releaseDate)}"
        else -> "Released ${niceDate(item.releaseDate)}"
    }

    fun category(item: Item): String {
        val media = when {
            Tag.MOVIE in item.tags && Tag.SERIES !in item.tags -> " • Movie"
            Tag.SERIES in item.tags && Tag.MOVIE !in item.tags -> " • Series"
            else -> ""
        }
        return Tag.label(item.kind) + media
    }
}
