package com.jmcomic3.legacy.ui

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.core.ApiClient
import com.jmcomic3.legacy.core.Async
import com.jmcomic3.legacy.model.FavoriteFolder
import com.jmcomic3.legacy.ui.widget.FlowLayout

/**
 * White "请选择收藏文件夹" dialog shown after a comic is added to favorites.
 * Lets the user move it into a folder and optionally favorite tags.
 */
object FavoriteFolderDialog {

    fun show(
        activity: Activity,
        aid: String,
        tags: List<String>,
        onDone: (() -> Unit)? = null
    ) {
        if (activity.isFinishing) return
        val decor = activity.window.decorView as ViewGroup
        val root = FrameLayout(activity).apply {
            setBackgroundColor(0x99000000.toInt())
            isClickable = true
            isFocusable = true
        }
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_favorite_dialog)
            setPadding(activity.dp(20), activity.dp(16), activity.dp(20), activity.dp(20))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            ).apply {
                leftMargin = activity.dp(22)
                rightMargin = activity.dp(22)
            }
        }
        root.addView(card)
        decor.addView(root, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

        fun dismiss() {
            if (root.parent === decor) decor.removeView(root)
        }
        root.setOnClickListener { dismiss() }
        card.setOnClickListener { }

        // Header
        val header = FrameLayout(activity).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(40))
        }
        header.addView(TextView(activity).apply {
            text = activity.getString(R.string.favorite_dialog_title)
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(0xFF212121.toInt())
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        })
        header.addView(ImageView(activity).apply {
            setImageResource(R.drawable.ic_close)
            setColorFilter(0xFF757575.toInt())
            setPadding(activity.dp(8), activity.dp(8), activity.dp(8), activity.dp(8))
            layoutParams = FrameLayout.LayoutParams(activity.dp(36), activity.dp(36), Gravity.CENTER_VERTICAL or Gravity.END)
            setOnClickListener { dismiss() }
        })
        card.addView(header)

        // Folder selector
        val folderRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(46)).apply {
                topMargin = activity.dp(8)
            }
        }
        val tvFolder = TextView(activity).apply {
            text = activity.getString(R.string.favorite_select_folder)
            textSize = 16f
            setTextColor(0xFF9E9E9E.toInt())
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val ivArrow = ImageView(activity).apply {
            setImageResource(R.drawable.ic_arrow_drop_down)
            setColorFilter(ContextCompat.getColor(activity, R.color.brand_orange))
            layoutParams = LinearLayout.LayoutParams(activity.dp(26), activity.dp(26))
        }
        folderRow.addView(tvFolder)
        folderRow.addView(ivArrow)
        card.addView(folderRow)
        card.addView(View(activity).apply {
            setBackgroundColor(0xFFDDDDDD.toInt())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(1))
        })

        // Tags section
        val tagsBox = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = activity.dp(14)
            }
        }
        val selectedTags = LinkedHashSet<String>()
        val chipViews = ArrayList<Pair<String, TextView>>()
        var allSelected = false
        val checkBox = FrameLayout(activity).apply {
            setBackgroundResource(R.drawable.bg_checkbox_square)
            layoutParams = LinearLayout.LayoutParams(activity.dp(20), activity.dp(20))
        }
        val checkMark = ImageView(activity).apply {
            setImageResource(R.drawable.ic_check)
            setColorFilter(Color.WHITE)
            setPadding(activity.dp(3), activity.dp(3), activity.dp(3), activity.dp(3))
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        checkBox.addView(checkMark)
        val checkRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
        }
        checkRow.addView(checkBox)
        checkRow.addView(TextView(activity).apply {
            text = activity.getString(R.string.favorite_all_tags)
            textSize = 15f
            setTextColor(0xFF212121.toInt())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = activity.dp(8)
            }
        })
        val chipFlow = FlowLayout(activity).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = activity.dp(10)
            }
        }
        fun refreshChips() {
            for ((tag, view) in chipViews) {
                val on = selectedTags.contains(tag)
                view.setBackgroundResource(if (on) R.drawable.bg_tag_chip_selected else R.drawable.bg_tag_chip)
                view.setTextColor(if (on) Color.WHITE else 0xFF9E9E9E.toInt())
            }
            checkMark.visibility = if (allSelected) View.VISIBLE else View.GONE
            checkBox.setBackgroundResource(
                if (allSelected) R.drawable.bg_checkbox_square_checked else R.drawable.bg_checkbox_square
            )
        }
        if (tags.isNotEmpty()) {
            tagsBox.addView(checkRow)
            tagsBox.addView(chipFlow)
            for (tag in tags) {
                if (tag.isBlank()) continue
                val chip = TextView(activity).apply {
                    text = "#$tag"
                    textSize = 14f
                    setPadding(activity.dp(10), activity.dp(6), activity.dp(10), activity.dp(6))
                    setBackgroundResource(R.drawable.bg_tag_chip)
                    setTextColor(0xFF9E9E9E.toInt())
                    setOnClickListener {
                        allSelected = false
                        if (!selectedTags.remove(tag)) selectedTags.add(tag)
                        refreshChips()
                    }
                }
                val lp = ViewGroup.MarginLayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                lp.setMargins(activity.dp(2), activity.dp(4), activity.dp(4), activity.dp(4))
                chipFlow.addView(chip, lp)
                chipViews.add(tag to chip)
            }
            checkRow.setOnClickListener {
                allSelected = !allSelected
                selectedTags.clear()
                if (allSelected) selectedTags.addAll(tags.filter { it.isNotBlank() })
                refreshChips()
            }
            refreshChips()
        } else {
            tagsBox.visibility = View.GONE
        }
        card.addView(tagsBox)

        // Confirm button
        val confirm = TextView(activity).apply {
            text = activity.getString(R.string.favorite_confirm)
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_favorite_confirm)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(44)).apply {
                topMargin = activity.dp(22)
            }
        }
        card.addView(confirm)

        var folders: List<FavoriteFolder> = emptyList()
        var chosenFolder: FavoriteFolder? = null
        folderRow.setOnClickListener {
            if (folders.isEmpty()) {
                activity.toast(R.string.favorite_no_folder)
                return@setOnClickListener
            }
            val popup = PopupMenu(activity, folderRow)
            for (folder in folders) {
                popup.menu.add(folder.name.ifEmpty { folder.fid })
            }
            popup.setOnMenuItemClickListener { item ->
                val index = item.itemId
                val folder = folders.getOrNull(index)
                if (folder != null) {
                    chosenFolder = folder
                    tvFolder.text = folder.name
                    tvFolder.setTextColor(0xFF212121.toInt())
                }
                true
            }
            popup.show()
        }
        confirm.setOnClickListener {
            val tagsToSend = selectedTags.joinToString(",")
            val folder = chosenFolder
            dismiss()
            if (tagsToSend.isEmpty() && folder == null) {
                activity.toast(R.string.favorite_added_default)
                onDone?.invoke()
                return@setOnClickListener
            }
            Async.run({
                var message = ""
                if (tagsToSend.isNotEmpty()) {
                    val tagsRes = ApiClient.tagsFavoriteUpdate("add", tagsToSend)
                    if (tagsRes.msg.isNotEmpty()) message = tagsRes.msg
                }
                if (folder != null) {
                    val folderRes = ApiClient.editFavoriteFolder("move", folder.fid, folder.name, aid)
                    if (folderRes.msg.isNotEmpty()) message = folderRes.msg
                }
                message
            }) { result ->
                val msg = result.getOrNull().orEmpty()
                activity.toast(msg.ifEmpty { activity.getString(R.string.favorite_added_default) })
                onDone?.invoke()
            }
        }

        Async.run({ ApiClient.favorites(1, "", "mr").folders }) { result ->
            if (root.parent !== decor) return@run
            result.onSuccess { folders = it }
        }
    }
}

/** Shared favorite click flow: API call first, then open the folder dialog. */
object FavoriteFlow {
    fun toggle(
        activity: Activity,
        comicId: String,
        tags: List<String>,
        onState: (Boolean) -> Unit
    ) {
        if (comicId.isEmpty()) return
        if (!com.jmcomic3.legacy.core.Session.isLoggedIn) {
            activity.toast(R.string.toast_need_login)
            activity.startActivity(android.content.Intent(activity, LoginActivity::class.java))
            return
        }
        Async.run({ ApiClient.addFavorite(comicId) }) { result ->
            result.onSuccess { toggle ->
                if (toggle.status == "ok") {
                    val added = toggle.type == "add" || toggle.type == "edit" || toggle.type == "move"
                    activity.toast(
                        toggle.msg.ifEmpty {
                            activity.getString(
                                if (added) R.string.detail_favorite_added else R.string.detail_favorite_removed
                            )
                        }
                    )
                    onState(added)
                    if (added) {
                        FavoriteFolderDialog.show(activity, comicId, tags)
                    }
                } else {
                    activity.toast(toggle.msg.ifEmpty { activity.getString(R.string.toast_network_fail) })
                }
            }.onFailure { error ->
                activity.toast(error.userMessage(activity))
            }
        }
    }
}
