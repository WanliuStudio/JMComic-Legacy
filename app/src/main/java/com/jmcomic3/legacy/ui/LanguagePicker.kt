package com.jmcomic3.legacy.ui

import android.app.Activity
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.core.LocaleHelper
import com.jmcomic3.legacy.core.Prefs

/** 设置页「切换语言」弹窗：简中第一、繁中第二，确认后立即全量生效，无需重启。 */
object LanguagePicker {

    fun show(activity: Activity) {
        if (activity.isFinishing) return
        val root = FrameLayout(activity).apply {
            setBackgroundColor(0x99000000.toInt())
            isClickable = true
            isFocusable = true
        }
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_search_sort_dialog)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            ).apply {
                leftMargin = activity.dp(24)
                rightMargin = activity.dp(24)
            }
        }
        root.addView(card)
        val dismiss = activity.attachOverlay(root)
        card.setOnClickListener { }

        val header = FrameLayout(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                activity.dp(56)
            )
        }
        header.addView(TextView(activity).apply {
            text = activity.getString(R.string.language_dialog_title)
            textSize = 17f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        })
        header.addView(ImageView(activity).apply {
            setImageResource(R.drawable.ic_close)
            setColorFilter(Color.WHITE)
            setPadding(activity.dp(10), activity.dp(10), activity.dp(10), activity.dp(10))
            layoutParams = FrameLayout.LayoutParams(
                activity.dp(40),
                activity.dp(40),
                Gravity.CENTER_VERTICAL or Gravity.END
            ).apply { rightMargin = activity.dp(8) }
            setOnClickListener { dismiss() }
        })
        card.addView(header)
        card.addView(View(activity).apply {
            setBackgroundColor(0xFF3A3A3A.toInt())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                activity.dp(1)
            ).apply {
                leftMargin = activity.dp(16)
                rightMargin = activity.dp(16)
            }
        })

        // 语言名称固定用简体写法（这两个资源只存在于默认 values，繁体环境下自动回退到简体）。
        val options = listOf(
            LocaleHelper.SIMPLIFIED to R.string.language_name_simplified,
            LocaleHelper.TRADITIONAL to R.string.language_name_traditional
        )
        var selected = LocaleHelper.current(activity)
        val buttons = ArrayList<TextView>()
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = activity.dp(20) }
        }
        for ((code, labelRes) in options) {
            val button = TextView(activity).apply {
                text = activity.getString(labelRes)
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setBackgroundResource(
                    if (code == selected) R.drawable.bg_filter_pill_selected else R.drawable.bg_filter_pill
                )
                layoutParams = LinearLayout.LayoutParams(0, activity.dp(46), 1f).apply {
                    leftMargin = activity.dp(16)
                    rightMargin = activity.dp(16)
                }
                setOnClickListener {
                    selected = code
                    for ((index, btn) in buttons.withIndex()) {
                        btn.setBackgroundResource(
                            if (options[index].first == selected) R.drawable.bg_filter_pill_selected
                            else R.drawable.bg_filter_pill
                        )
                    }
                }
            }
            buttons.add(button)
            row.addView(button)
        }
        card.addView(row)

        card.addView(TextView(activity).apply {
            text = activity.getString(R.string.language_confirm)
            textSize = 15f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_favorite_confirm)
            layoutParams = LinearLayout.LayoutParams(activity.dp(130), activity.dp(44)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = activity.dp(24)
                bottomMargin = activity.dp(26)
            }
            setOnClickListener {
                val changed = selected != LocaleHelper.current(activity)
                Prefs.language = selected
                dismiss()
                if (changed) activity.recreate()
            }
        })
    }
}
