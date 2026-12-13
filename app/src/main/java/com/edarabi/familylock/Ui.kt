package com.edarabi.familylock

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** رنگ‌های برنامه */
object Pal {
    val BG = Color.parseColor("#F4F6FB")
    val PRIMARY = Color.parseColor("#4F46E5")
    val PRIMARY2 = Color.parseColor("#7C3AED")
    val SOFT = Color.parseColor("#EEF2FF")
    val TEXT = Color.parseColor("#1F2937")
    val MUTED = Color.parseColor("#6B7280")
    val GREEN = Color.parseColor("#16A34A")
    val GREEN_SOFT = Color.parseColor("#DCFCE7")
    val RED = Color.parseColor("#DC2626")
    val RED_SOFT = Color.parseColor("#FEE2E2")
    val AMBER = Color.parseColor("#B45309")
    val AMBER_SOFT = Color.parseColor("#FEF3C7")
    val FIELD = Color.parseColor("#F3F4F6")
}

const val ST_PRIMARY = 0
const val ST_DANGER = 1
const val ST_SUCCESS = 2
const val ST_WARN = 3
const val ST_SOFT = 4
const val ST_OK = 5

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

fun Context.uiBg(color: Int, radiusDp: Int): GradientDrawable {
    val g = GradientDrawable()
    g.setColor(color)
    g.cornerRadius = dp(radiusDp).toFloat()
    return g
}

fun Context.uiText(
    text: String,
    size: Float = 16f,
    bold: Boolean = false,
    center: Boolean = false,
    ltr: Boolean = false,
    color: Int = Pal.TEXT,
    top: Int = 8
): TextView {
    val t = TextView(this)
    t.text = text
    t.textSize = size
    t.setTextColor(color)
    if (bold) t.setTypeface(t.typeface, Typeface.BOLD)
    t.textDirection = if (ltr) View.TEXT_DIRECTION_LTR else View.TEXT_DIRECTION_RTL
    t.gravity = if (center) Gravity.CENTER_HORIZONTAL else Gravity.START
    val lp = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
    lp.topMargin = dp(top)
    t.layoutParams = lp
    return t
}

fun Context.uiButton(text: String, style: Int = ST_PRIMARY, onClick: () -> Unit): Button {
    val fill: Int
    val fg: Int
    when (style) {
        ST_DANGER -> {
            fill = Pal.RED; fg = Color.WHITE
        }
        ST_SUCCESS -> {
            fill = Pal.GREEN; fg = Color.WHITE
        }
        ST_WARN -> {
            fill = Pal.AMBER_SOFT; fg = Pal.AMBER
        }
        ST_SOFT -> {
            fill = Pal.SOFT; fg = Pal.PRIMARY
        }
        ST_OK -> {
            fill = Pal.GREEN_SOFT; fg = Pal.GREEN
        }
        else -> {
            fill = Pal.PRIMARY; fg = Color.WHITE
        }
    }
    val b = Button(this)
    b.text = text
    b.textSize = 16f
    b.isAllCaps = false
    b.setTypeface(b.typeface, Typeface.BOLD)
    b.setTextColor(fg)
    b.stateListAnimator = null
    b.minHeight = dp(52)
    b.minimumHeight = dp(52)
    b.background = RippleDrawable(
        ColorStateList.valueOf(Color.parseColor("#22000000")),
        uiBg(fill, 14),
        null
    )
    b.setOnClickListener { onClick() }
    val lp = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
    lp.topMargin = dp(8)
    b.layoutParams = lp
    return b
}

/** ردیف افقی با ستون‌های هم‌اندازه */
fun Context.uiRow(vararg items: View): LinearLayout {
    val row = LinearLayout(this)
    row.orientation = LinearLayout.HORIZONTAL
    for (v in items) {
        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        lp.setMargins(dp(4), dp(8), dp(4), 0)
        v.layoutParams = lp
        row.addView(v)
    }
    row.layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
    return row
}

/** کارت سفید با گوشه‌های گرد */
fun Context.uiCard(content: LinearLayout.() -> Unit): LinearLayout {
    val c = LinearLayout(this)
    c.orientation = LinearLayout.VERTICAL
    c.background = uiBg(Color.WHITE, 18)
    c.elevation = dp(2).toFloat()
    c.setPadding(dp(16), dp(14), dp(16), dp(14))
    val lp = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
    lp.topMargin = dp(12)
    c.layoutParams = lp
    c.content()
    return c
}

/** نوار رنگی برای نمایش وضعیت */
fun Context.uiChip(text: String, fill: Int, fg: Int): TextView {
    val t = TextView(this)
    t.text = text
    t.textSize = 14f
    t.setTypeface(t.typeface, Typeface.BOLD)
    t.setTextColor(fg)
    t.gravity = Gravity.CENTER
    t.textDirection = View.TEXT_DIRECTION_RTL
    t.background = uiBg(fill, 20)
    t.setPadding(dp(14), dp(10), dp(14), dp(10))
    val lp = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
    lp.topMargin = dp(12)
    t.layoutParams = lp
    return t
}

/** کاشی وضعیت: آیکون، عنوان و مقدار. مقدار بعداً عوض می‌شود. */
fun Context.uiTile(emoji: String, label: String): Pair<LinearLayout, TextView> {
    val t = LinearLayout(this)
    t.orientation = LinearLayout.VERTICAL
    t.gravity = Gravity.CENTER
    t.background = uiBg(Color.WHITE, 18)
    t.elevation = dp(2).toFloat()
    t.setPadding(dp(8), dp(14), dp(8), dp(14))

    val e = TextView(this)
    e.text = emoji
    e.textSize = 26f
    e.gravity = Gravity.CENTER

    val l = TextView(this)
    l.text = label
    l.textSize = 12f
    l.setTextColor(Pal.MUTED)
    l.gravity = Gravity.CENTER

    val v = TextView(this)
    v.text = "—"
    v.textSize = 18f
    v.setTypeface(v.typeface, Typeface.BOLD)
    v.setTextColor(Pal.TEXT)
    v.gravity = Gravity.CENTER

    t.addView(e)
    t.addView(l)
    t.addView(v)
    return Pair(t, v)
}

fun Context.uiInput(hint: String): EditText {
    val e = EditText(this)
    e.hint = hint
    e.textSize = 18f
    e.setTextColor(Pal.TEXT)
    e.inputType = InputType.TYPE_CLASS_TEXT
    e.layoutDirection = View.LAYOUT_DIRECTION_LTR
    e.textDirection = View.TEXT_DIRECTION_LTR
    e.background = uiBg(Pal.FIELD, 12)
    e.setPadding(dp(14), dp(12), dp(14), dp(12))
    val lp = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
    lp.topMargin = dp(10)
    e.layoutParams = lp
    return e
}

/** صفحه استاندارد: سربرگ رنگی گرد + محتوای قابل اسکرول و راست‌چین */
@Suppress("DEPRECATION")
fun Context.screen(title: String, subtitle: String = "", content: LinearLayout.() -> Unit): ScrollView {
    val root = LinearLayout(this)
    root.orientation = LinearLayout.VERTICAL

    val header = LinearLayout(this)
    header.orientation = LinearLayout.VERTICAL
    header.setPadding(dp(24), dp(36), dp(24), dp(28))
    val g = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(Pal.PRIMARY, Pal.PRIMARY2)
    )
    val r = dp(28).toFloat()
    g.cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r)
    header.background = g
    header.addView(uiText(title, 26f, true, color = Color.WHITE, top = 0))
    if (subtitle.isNotEmpty()) {
        header.addView(uiText(subtitle, 14f, color = Color.parseColor("#E0E7FF"), top = 6))
    }

    val body = LinearLayout(this)
    body.orientation = LinearLayout.VERTICAL
    body.setPadding(dp(16), dp(4), dp(16), dp(28))
    body.content()

    root.addView(
        header,
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    )
    root.addView(
        body,
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    )

    val sv = ScrollView(this)
    sv.layoutDirection = View.LAYOUT_DIRECTION_RTL
    sv.setBackgroundColor(Pal.BG)
    sv.addView(root)
    (this as? Activity)?.window?.statusBarColor = Pal.PRIMARY
    return sv
}

/** کاشی منوی صفحه اصلی: آیکون بزرگ + عنوان؛ با لمس صفحهٔ خودش باز می‌شود */
fun Context.uiMenuTile(emoji: String, title: String, onClick: () -> Unit): LinearLayout {
    val t = LinearLayout(this)
    t.orientation = LinearLayout.VERTICAL
    t.gravity = Gravity.CENTER
    t.background = uiBg(Color.WHITE, 18)
    t.elevation = dp(2).toFloat()
    t.setPadding(dp(8), dp(18), dp(8), dp(18))

    val e = TextView(this)
    e.text = emoji
    e.textSize = 30f
    e.gravity = Gravity.CENTER

    val l = TextView(this)
    l.text = title
    l.textSize = 14f
    l.setTypeface(l.typeface, Typeface.BOLD)
    l.setTextColor(Pal.TEXT)
    l.gravity = Gravity.CENTER
    l.setPadding(0, dp(6), 0, 0)

    t.addView(e)
    t.addView(l)
    t.isClickable = true
    t.setOnClickListener { onClick() }
    return t
}
