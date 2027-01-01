package com.jmcomic3.legacy.ui

import android.app.Activity
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.view.animation.AlphaAnimation
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.jmcomic3.legacy.R

/**
 * 顶部绿色成功通知：多条纵向叠加，自动消失。
 * 发表评论等需要跨页面显示时先用 [successPending] 暂存，回到目标页面后由 [flush] 弹出。
 */
object Notify {
    private const val TAG = "jm_notify_container"
    private const val MAX_VISIBLE = 4
    private const val DURATION_MS = 2600L
    private val handler = Handler(Looper.getMainLooper())
    private var pending: String? = null

    fun success(activity: Activity, message: String?) {
        val body = normalize(message)
        if (body.isEmpty() || activity.isFinishing) return
        val decor = activity.window.decorView as ViewGroup
        var container = decor.findViewWithTag<LinearLayout>(TAG)
        if (container == null) {
            container = LinearLayout(activity).apply {
                tag = TAG
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP
                ).apply {
                    topMargin = statusBarHeight(activity) + activity.dp(10)
                }
            }
            decor.addView(container)
        }
        while (container.childCount >= MAX_VISIBLE) {
            container.removeViewAt(0)
        }
        val bubble = TextView(activity).apply {
            text = body
            textSize = 14f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_notify_success)
            setPadding(activity.dp(18), activity.dp(10), activity.dp(18), activity.dp(10))
            maxWidth = activity.resources.displayMetrics.widthPixels - activity.dp(48)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = activity.dp(8) }
        }
        container.addView(bubble)
        bubble.startAnimation(AlphaAnimation(0f, 1f).apply { duration = 180 })
        handler.postDelayed({
            if (bubble.parent === container) {
                container.removeView(bubble)
                if (container.childCount == 0 && container.parent === decor) {
                    decor.removeView(container)
                }
            }
        }, DURATION_MS)
    }

    /** 记录一条待显示通知（例如发表评论成功后立刻关闭当前页）。 */
    fun successPending(message: String?) {
        val text = normalize(message)
        if (text.isNotEmpty()) pending = text
    }

    /** 在目标页面恢复时弹出暂存的通知。 */
    fun flush(activity: Activity) {
        val text = pending ?: return
        pending = null
        success(activity, text)
    }

    private fun normalize(message: String?): String {
        return message.orEmpty()
            .replace("<br/>", "\n")
            .replace("<br />", "\n")
            .replace("<br>", "\n")
            .trim()
    }

    private fun statusBarHeight(activity: Activity): Int {
        val resId = activity.resources.getIdentifier("statusBarHeight", "dimen", "android")
        return if (resId > 0) activity.resources.getDimensionPixelSize(resId) else activity.dp(24)
    }
}
