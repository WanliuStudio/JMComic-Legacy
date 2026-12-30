package com.jmcomic3.legacy.ui

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.compat.ImageLoader
import com.jmcomic3.legacy.core.ApiClient
import com.jmcomic3.legacy.core.Async
import com.jmcomic3.legacy.core.Prefs
import com.jmcomic3.legacy.core.Session
import com.jmcomic3.legacy.model.Shunt

/**
 * Shared "切换图源" picker used by the reader's lightning button and the home
 * screen's source button. No ads are shown.
 */
object SourcePicker {

    fun show(
        activity: Activity,
        onBeforeSwitch: (() -> Unit)? = null,
        onChanged: ((Shunt) -> Unit)? = null
    ) {
        val root = activity.layoutInflater.inflate(R.layout.dialog_source_picker, null) as FrameLayout
        val card: View = root.findViewById(R.id.sourceDialogCard)
        val list: LinearLayout = root.findViewById(R.id.sourceList)
        val decor = activity.window.decorView as ViewGroup
        decor.addView(
            root,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        fun dismiss() {
            if (root.parent === decor) decor.removeView(root)
        }
        root.setOnClickListener { dismiss() }
        card.setOnClickListener { }
        root.findViewById<View>(R.id.btnCloseSource).setOnClickListener { dismiss() }

        val shunts = ArrayList<Shunt>(Session.setting?.shunts.orEmpty())
        if (shunts.isEmpty()) {
            for (i in 1..4) shunts.add(Shunt("图源$i", i.toString()))
        }
        val selected = Prefs.shuntKey.ifEmpty { "1" }.toIntOrNull() ?: 1
        for (item in shunts) {
            val active = (item.key.toIntOrNull() ?: -1) == selected
            val button = TextView(activity).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    activity.dp(46)
                ).apply { topMargin = activity.dp(12) }
                gravity = Gravity.CENTER
                text = item.title
                textSize = 14f
                setTextColor(android.graphics.Color.WHITE)
                background = ContextCompat.getDrawable(
                    activity,
                    if (active) R.drawable.bg_source_option_selected else R.drawable.bg_source_option
                )
                setOnClickListener {
                    dismiss()
                    if (item.key == Prefs.shuntKey) return@setOnClickListener
                    onBeforeSwitch?.invoke()
                    switch(activity, item, onChanged)
                }
            }
            list.addView(button)
        }
    }

    private fun switch(activity: Activity, item: Shunt, onChanged: ((Shunt) -> Unit)?) {
        val key = item.key
        val express = if (key == "0") "on" else ""
        Async.run({
            val setting = ApiClient.fetchSetting(key, express)
            Session.updateSetting(setting)
            ImageLoader.get(activity).clearMemory()
            setting
        }) { result ->
            result.onSuccess {
                Prefs.shuntKey = key
                activity.toast(activity.getString(R.string.reader_source_changed, item.title))
                onChanged?.invoke(item)
            }.onFailure { error ->
                activity.toast(error.userMessage(activity))
            }
        }
    }
}
