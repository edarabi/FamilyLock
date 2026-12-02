package com.edarabi.familylock

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

fun Context.uiText(
    text: String,
    size: Float = 16f,
    bold: Boolean = false,
    center: Boolean = false,
    ltr: Boolean = false
): TextView {
    val t = TextView(this)
    t.text = text
    t.textSize = size
    t.setTextColor(Color.parseColor("#222222"))
    if (bold) t.setTypeface(t.typeface, Typeface.BOLD)
    t.textDirection = if (ltr) View.TEXT_DIRECTION_LTR else View.TEXT_DIRECTION_RTL
    t.gravity = if (center) Gravity.CENTER_HORIZONTAL else Gravity.START
    val lp = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
    lp.topMargin = dp(10)
    t.layoutParams = lp
    return t
}

fun Context.uiButton(text: String, onClick: () -> Unit): Button {
    val b = Button(this)
    b.text = text
    b.textSize = 16f
    b.setOnClickListener { onClick() }
    val lp = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
    lp.topMargin = dp(8)
    b.layoutParams = lp
    return b
}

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

fun Context.screen(content: LinearLayout.() -> Unit): ScrollView {
    val col = LinearLayout(this)
    col.orientation = LinearLayout.VERTICAL
    col.setPadding(dp(20), dp(28), dp(20), dp(28))
    col.content()
    val sv = ScrollView(this)
    sv.layoutDirection = View.LAYOUT_DIRECTION_RTL
    sv.setBackgroundColor(Color.WHITE)
    sv.addView(col)
    return sv
}
