package com.jmcomic3.legacy.ui.widget

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.AppCompatImageView
import androidx.core.content.ContextCompat
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.ui.dp

/** ImageView that keeps a 3:4 cover ratio based on its measured width. */
class CoverImageView @JvmOverloads constructor(
    context: Context,
    attrs: android.util.AttributeSet? = null
) : AppCompatImageView(context, attrs) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val width = measuredWidth
        if (width > 0) {
            val height = Math.round(width * 4f / 3f)
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
        }
    }
}

fun Context.makeChip(text: String, selected: Boolean = false, onClick: (() -> Unit)? = null): TextView {
    val view = TextView(this)
    view.text = text
    view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
    view.setPadding(dp(12), dp(5), dp(12), dp(5))
    view.isSingleLine = true
    view.ellipsize = TextUtils.TruncateAt.END
    view.maxWidth = dp(230)
    view.setTextColor(if (selected) Color.WHITE else ContextCompat.getColor(this, R.color.text_primary))
    view.background = ContextCompat.getDrawable(
        this,
        if (selected) R.drawable.bg_chip_selected else R.drawable.bg_chip
    )
    if (onClick != null) view.setOnClickListener { onClick() }
    return view
}

fun Context.makeSectionTab(text: String, selected: Boolean, onClick: () -> Unit): TextView {
    val view = TextView(this)
    view.text = text
    view.gravity = android.view.Gravity.CENTER
    view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
    view.isSingleLine = true
    view.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
    view.setTextColor(
        if (selected) ContextCompat.getColor(this, R.color.brand_orange)
        else ContextCompat.getColor(this, R.color.text_secondary)
    )
    view.setTypeface(null, if (selected) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
    view.setOnClickListener { onClick() }
    return view
}

fun Context.makeTextRow(text: String, textColorRes: Int, textSizeSp: Float, paddingH: Int = 0, paddingV: Int = 0): TextView {
    val view = TextView(this)
    view.text = text
    view.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp)
    view.setTextColor(ContextCompat.getColor(this, textColorRes))
    if (paddingH > 0 || paddingV > 0) view.setPadding(dp(paddingH), dp(paddingV), dp(paddingH), dp(paddingV))
    return view
}

fun Context.makeOrangeButton(text: String, onClick: () -> Unit): TextView {
    val view = TextView(this)
    view.text = text
    view.gravity = android.view.Gravity.CENTER
    view.setTextColor(Color.WHITE)
    view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
    view.setPadding(dp(18), dp(9), dp(18), dp(9))
    view.background = ContextCompat.getDrawable(this, R.drawable.bg_read_button)
    view.setOnClickListener { onClick() }
    return view
}

fun Context.makeRoundBg(color: Int, radiusDp: Int): GradientDrawable {
    val bg = GradientDrawable()
    bg.shape = GradientDrawable.RECTANGLE
    bg.cornerRadius = dp(radiusDp).toFloat()
    bg.setColor(color)
    return bg
}

fun View.setVisible(visible: Boolean) {
    visibility = if (visible) View.VISIBLE else View.GONE
}
