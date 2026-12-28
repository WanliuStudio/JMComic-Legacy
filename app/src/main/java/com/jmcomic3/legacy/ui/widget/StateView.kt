package com.jmcomic3.legacy.ui.widget

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.jmcomic3.legacy.R

/**
 * Full size loading / empty / error overlay used by list screens.
 */
class StateView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    private val progress: ProgressBar
    private val messageView: TextView
    private val actionView: TextView
    private var actionListener: (() -> Unit)? = null

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        setBackgroundColor(context.getColorCompat(R.color.bg_light))
        visibility = View.GONE

        progress = ProgressBar(context)
        addView(progress, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))

        messageView = TextView(context)
        messageView.setTextColor(context.getColorCompat(R.color.text_secondary))
        messageView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        messageView.gravity = Gravity.CENTER
        val messageParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
        messageParams.topMargin = dp(12)
        messageParams.leftMargin = dp(24)
        messageParams.rightMargin = dp(24)
        addView(messageView, messageParams)

        actionView = TextView(context)
        actionView.setTextColor(Color.WHITE)
        actionView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        actionView.gravity = Gravity.CENTER
        actionView.setPadding(dp(24), dp(8), dp(24), dp(8))
        val bg = GradientDrawable()
        bg.shape = GradientDrawable.RECTANGLE
        bg.cornerRadius = dp(4).toFloat()
        bg.setColor(context.getColorCompat(R.color.brand_orange))
        actionView.background = bg
        val actionParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
        actionParams.topMargin = dp(16)
        addView(actionView, actionParams)
        actionView.setOnClickListener { actionListener?.invoke() }
    }

    fun showLoading(text: CharSequence? = null) {
        visibility = View.VISIBLE
        progress.visibility = View.VISIBLE
        messageView.visibility = if (text.isNullOrEmpty()) View.GONE else View.VISIBLE
        messageView.text = text
        actionView.visibility = View.GONE
    }

    fun showError(text: CharSequence, actionText: CharSequence? = null, onAction: (() -> Unit)? = null) {
        visibility = View.VISIBLE
        progress.visibility = View.GONE
        messageView.visibility = View.VISIBLE
        messageView.text = text
        actionListener = onAction
        if (actionText.isNullOrEmpty() || onAction == null) {
            actionView.visibility = View.GONE
        } else {
            actionView.visibility = View.VISIBLE
            actionView.text = actionText
        }
    }

    fun showEmpty(text: CharSequence, actionText: CharSequence? = null, onAction: (() -> Unit)? = null) {
        showError(text, actionText, onAction)
    }

    fun hide() {
        visibility = View.GONE
        actionListener = null
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun Context.getColorCompat(resId: Int): Int {
        return if (android.os.Build.VERSION.SDK_INT >= 23) getColor(resId) else resources.getColor(resId)
    }
}
