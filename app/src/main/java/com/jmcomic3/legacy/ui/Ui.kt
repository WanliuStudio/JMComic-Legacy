package com.jmcomic3.legacy.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.annotation.StringRes
import com.jmcomic3.legacy.App
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.core.ApiException
import com.jmcomic3.legacy.core.Session

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

fun Context.toast(@StringRes resId: Int) {
    Toast.makeText(this, resId, Toast.LENGTH_SHORT).show()
}

fun Context.toast(text: CharSequence?) {
    if (!text.isNullOrEmpty()) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }
}

fun Context.openUrl(url: String): Boolean {
    if (url.isBlank()) return false
    return try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: Exception) {
        false
    }
}

fun Throwable.userMessage(context: Context): String {
    if (this is ApiException && authError) {
        Session.clearAuth()
        return context.getString(R.string.toast_auth_expired)
    }
    val text = message
    return if (text.isNullOrBlank()) context.getString(R.string.toast_network_fail) else text
}

fun View.gone() {
    if (visibility != View.GONE) visibility = View.GONE
}

fun View.visible() {
    if (visibility != View.VISIBLE) visibility = View.VISIBLE
}

fun View.invisible() {
    if (visibility != View.INVISIBLE) visibility = View.INVISIBLE
}

/**
 * 把自建遮罩弹层挂到 decorView，并让返回键先关闭弹层，而不是直接退出 Activity。
 * 返回的 dismiss 函数负责移除视图与按键监听。
 */
fun Activity.attachOverlay(root: View): () -> Unit {
    val decor = window.decorView as ViewGroup
    decor.addView(
        root,
        ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    )
    fun dismiss() {
        if (root.parent === decor) decor.removeView(root)
    }
    root.isFocusable = true
    root.isFocusableInTouchMode = true
    root.requestFocus()
    root.setOnKeyListener { _, keyCode, event ->
        if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
            dismiss()
            true
        } else {
            false
        }
    }
    root.setOnClickListener { dismiss() }
    return ::dismiss
}

fun formatCount(value: Long): String {
    return when {
        value >= 100_000_000L -> String.format(
            java.util.Locale.US, "%.1f%s", value / 100_000_000.0, App.instance.getString(R.string.count_yi)
        )
        value >= 10_000L -> String.format(
            java.util.Locale.US, "%.1f%s", value / 10_000.0, App.instance.getString(R.string.count_wan)
        )
        else -> value.toString()
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(java.util.Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(java.util.Locale.US, "%.1f MB", mb)
    return String.format(java.util.Locale.US, "%.2f GB", mb / 1024.0)
}
