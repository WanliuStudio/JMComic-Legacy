package com.jmcomic3.legacy.ui

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.core.ApiClient
import com.jmcomic3.legacy.core.Async
import com.jmcomic3.legacy.core.Prefs
import com.jmcomic3.legacy.core.Session
import com.jmcomic3.legacy.databinding.ItemCommentBinding
import com.jmcomic3.legacy.model.CommentItem
import com.jmcomic3.legacy.model.SeriesItem

/** Reader bottom sheets for comments and chapter list (90% height, dark). */
object ReaderSheets {

    private class SheetHost(
        val root: FrameLayout,
        val sheet: LinearLayout,
        val dismiss: () -> Unit
    )

    private fun createSheet(activity: Activity, title: String): SheetHost {
        val decor = activity.window.decorView as ViewGroup
        val root = FrameLayout(activity).apply {
            setBackgroundColor(0x99000000.toInt())
            isClickable = true
            isFocusable = true
        }
        val screenHeight = activity.resources.displayMetrics.heightPixels
        val sheet = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF121212.toInt())
            isClickable = true
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (screenHeight * 0.9f).toInt() - activity.dp(48),
                Gravity.BOTTOM
            ).apply { bottomMargin = activity.dp(48) }
        }
        val topBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(0xFF1E1E1E.toInt())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(48))
        }
        val close = ImageView(activity).apply {
            setImageResource(R.drawable.ic_close)
            setColorFilter(Color.WHITE)
            setPadding(activity.dp(12), activity.dp(12), activity.dp(12), activity.dp(12))
            layoutParams = LinearLayout.LayoutParams(activity.dp(44), activity.dp(44))
        }
        val tvTitle = TextView(activity).apply {
            text = title
            textSize = 15f
            setTextColor(Color.WHITE)
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = activity.dp(4)
                rightMargin = activity.dp(12)
            }
        }
        topBar.addView(close)
        topBar.addView(tvTitle)
        sheet.addView(topBar)
        root.addView(sheet)

        fun dismiss() {
            if (root.parent === decor) decor.removeView(root)
        }
        close.setOnClickListener { dismiss() }
        root.setOnClickListener { dismiss() }
        decor.addView(root, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        return SheetHost(root, sheet, ::dismiss)
    }

    // ---------------------------------------------------------------------
    // Comments
    // ---------------------------------------------------------------------

    fun showComments(activity: Activity, aid: String, title: String) {
        if (activity.isFinishing || aid.isEmpty()) return
        val host = createSheet(activity, title)

        val rules = LinearLayout(activity).apply {
            setBackgroundColor(0xFF2B2B2B.toInt())
            setPadding(activity.dp(12), activity.dp(10), activity.dp(12), activity.dp(10))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val rulesText = SpannableString(
            activity.getString(R.string.reader_comments_rules_prefix) +
                activity.getString(R.string.reader_comments_rules_link) +
                activity.getString(R.string.reader_comments_rules_suffix)
        )
        val prefixLen = activity.getString(R.string.reader_comments_rules_prefix).length
        val linkLen = activity.getString(R.string.reader_comments_rules_link).length
        rulesText.setSpan(
            ForegroundColorSpan(ContextCompat.getColor(activity, R.color.brand_orange)),
            prefixLen,
            prefixLen + linkLen,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        rulesText.setSpan(
            StyleSpan(Typeface.BOLD),
            prefixLen,
            prefixLen + linkLen,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        rules.addView(TextView(activity).apply {
            text = rulesText
            textSize = 13f
            setTextColor(0xFFE0E0E0.toInt())
            setLineSpacing(1.2f * activity.resources.displayMetrics.scaledDensity, 1f)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        })
        host.sheet.addView(rules)

        val recycler = RecyclerView(activity).apply {
            layoutManager = LinearLayoutManager(activity)
            setBackgroundColor(0xFF121212.toInt())
            clipToPadding = false
            setPadding(0, activity.dp(8), 0, activity.dp(8))
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        host.sheet.addView(recycler)

        val adapter = CommentAdapter(activity, aid)
        recycler.adapter = adapter
        recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (dy > 0 && !rv.canScrollVertically(1)) adapter.loadMore()
            }
        })

        // Footer input
        val footer = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(0xFF1E1E1E.toInt())
            setPadding(activity.dp(10), activity.dp(8), activity.dp(10), activity.dp(8))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(60))
        }
        val hint = TextView(activity).apply {
            text = activity.getString(R.string.reader_new_topic)
            textSize = 14f
            setTextColor(0xFF9E9E9E.toInt())
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bg_sheet_input)
            setPadding(activity.dp(12), 0, activity.dp(12), 0)
            layoutParams = LinearLayout.LayoutParams(0, activity.dp(42), 1f)
        }
        val send = ImageView(activity).apply {
            setImageResource(R.drawable.ic_send)
            setColorFilter(Color.WHITE)
            setBackgroundResource(R.drawable.bg_sheet_send_circle)
            setPadding(activity.dp(11), activity.dp(11), activity.dp(11), activity.dp(11))
            layoutParams = LinearLayout.LayoutParams(activity.dp(42), activity.dp(42)).apply {
                leftMargin = activity.dp(10)
            }
        }
        footer.addView(hint)
        footer.addView(send)
        host.sheet.addView(footer)

        val compose: (CommentItem?) -> Unit = { replyTo ->
            if (!Session.isLoggedIn) {
                activity.toast(R.string.toast_need_login)
                activity.startActivity(android.content.Intent(activity, LoginActivity::class.java))
            } else {
                showComposeDialog(activity, aid, replyTo) { adapter.refresh() }
            }
        }
        hint.setOnClickListener { compose(null) }
        send.setOnClickListener { compose(null) }
        adapter.onReply = { compose(it) }
        adapter.refresh()
    }

    private fun showComposeDialog(activity: Activity, aid: String, replyTo: CommentItem?, onSent: () -> Unit) {
        val input = EditText(activity).apply {
            hint = activity.getString(
                if (replyTo == null) R.string.reader_new_topic else R.string.reader_comment_hint
            )
            setTextColor(0xFF212121.toInt())
            setHintTextColor(0xFF9E9E9E.toInt())
            maxLines = 4
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setPadding(activity.dp(16), activity.dp(12), activity.dp(16), activity.dp(12))
        }
        val container = FrameLayout(activity).apply {
            setPadding(activity.dp(8), activity.dp(4), activity.dp(8), 0)
            addView(input, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        AlertDialog.Builder(activity)
            .setTitle(R.string.reader_comment_publish)
            .setView(container)
            .setNegativeButton(R.string.common_cancel, null)
            .setPositiveButton(R.string.reader_comment_publish) { _, _ ->
                val text = input.text?.toString()?.trim().orEmpty()
                if (text.isEmpty()) return@setPositiveButton
                Async.run({ ApiClient.sendComment(aid, text, replyTo?.cid) }) { result ->
                    result.onSuccess { action ->
                        activity.toast(action.msg.ifEmpty { activity.getString(R.string.detail_comment_send) })
                        onSent()
                    }.onFailure { error ->
                        activity.toast(error.userMessage(activity))
                    }
                }
            }
            .show()
    }

    private class CommentAdapter(
        private val activity: Activity,
        private val aid: String
    ) : RecyclerView.Adapter<CommentAdapter.Holder>() {
        private val items = ArrayList<CommentItem>()
        private var page = 0
        private var total = 0
        private var loading = false
        var onReply: ((CommentItem) -> Unit)? = null

        fun refresh() {
            if (loading) return
            loading = true
            Async.run({ ApiClient.forum(aid, 1, "all") }) { result ->
                loading = false
                result.onSuccess { pageResult ->
                    items.clear()
                    items.addAll(pageResult.list)
                    total = pageResult.total
                    page = 1
                    notifyDataSetChanged()
                }
            }
        }

        fun loadMore() {
            if (loading || items.size >= total) return
            loading = true
            val next = page + 1
            Async.run({ ApiClient.forum(aid, next, "all") }) { result ->
                loading = false
                result.onSuccess { pageResult ->
                    if (pageResult.list.isNotEmpty()) {
                        val start = items.size
                        items.addAll(pageResult.list)
                        page = next
                        total = pageResult.total
                        notifyItemRangeInserted(start, pageResult.list.size)
                    }
                }
            }
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val binding = ItemCommentBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return Holder(binding)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val item = items[position]
            CommentViews.bind(holder.binding, item, onReply = { onReply?.invoke(item) })
        }

        override fun getItemCount(): Int = items.size

        class Holder(val binding: ItemCommentBinding) : RecyclerView.ViewHolder(binding.root)
    }

    // ---------------------------------------------------------------------
    // Chapters
    // ---------------------------------------------------------------------

    fun showChapters(
        activity: Activity,
        title: String,
        albumId: String,
        series: List<SeriesItem>,
        currentChapterId: String,
        onSelect: (SeriesItem) -> Unit
    ) {
        if (activity.isFinishing) return
        val host = createSheet(activity, title)
        val scroll = ScrollView(activity).apply {
            setBackgroundColor(0xFF121212.toInt())
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(activity.dp(12), activity.dp(8), activity.dp(12), activity.dp(24))
        }
        scroll.addView(container)
        host.sheet.addView(scroll)

        if (series.isEmpty()) {
            val emptyBox = FrameLayout(activity).apply {
                setBackgroundColor(Color.BLACK)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(160)).apply {
                    leftMargin = activity.dp(4)
                    rightMargin = activity.dp(4)
                    topMargin = activity.dp(4)
                }
            }
            emptyBox.addView(TextView(activity).apply {
                text = activity.getString(R.string.reader_chapters_empty)
                textSize = 14f
                setTextColor(0xFF9E9E9E.toInt())
                gravity = Gravity.CENTER
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
            })
            container.addView(emptyBox)
            return
        }

        val sorted = series.sortedBy { it.sort }
        val groups = sorted.groupBy { (it.sort - 1).coerceAtLeast(0) / 10 }.toSortedMap()
        val currentGroup = groups.entries.firstOrNull { entry -> entry.value.any { it.id == currentChapterId } }?.key
            ?: groups.keys.first()
        var expanded = currentGroup
        val readIds = Prefs.readChapters(albumId)

        fun build() {
            container.removeAllViews()
            for ((groupIndex, chapters) in groups) {
                val first = chapters.first().sort
                val last = chapters.last().sort
                val header = TextView(activity).apply {
                    text = "第${first}话~第${last}话"
                    textSize = 15f
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(activity.dp(12), activity.dp(12), activity.dp(12), activity.dp(12))
                    setBackgroundResource(
                        if (expanded == groupIndex) R.drawable.bg_filter_pill_selected else R.drawable.bg_chapter_group
                    )
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        bottomMargin = activity.dp(8)
                    }
                }
                header.setOnClickListener {
                    expanded = if (expanded == groupIndex) -1 else groupIndex
                    build()
                }
                container.addView(header)
                if (expanded != groupIndex) continue

                var row: LinearLayout? = null
                for ((index, item) in chapters.withIndex()) {
                    if (index % 2 == 0) {
                        row = LinearLayout(activity).apply {
                            orientation = LinearLayout.HORIZONTAL
                            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                                bottomMargin = activity.dp(8)
                            }
                        }
                        container.addView(row)
                    }
                    val selected = item.id == currentChapterId
                    val read = readIds.contains(item.id)
                    val label = if (item.name.isNotEmpty()) {
                        activity.getString(R.string.detail_episode, item.sort) + " " + item.name
                    } else {
                        activity.getString(R.string.detail_episode, item.sort)
                    }
                    val cell = TextView(activity).apply {
                        text = label
                        textSize = 13f
                        isSingleLine = true
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(activity.dp(10), activity.dp(11), activity.dp(10), activity.dp(11))
                        when {
                            selected -> {
                                setBackgroundResource(R.drawable.bg_chapter_item_selected)
                                setTextColor(Color.WHITE)
                            }
                            read -> {
                                setBackgroundResource(R.drawable.bg_chapter_item_read)
                                setTextColor(ContextCompat.getColor(activity, R.color.brand_orange))
                            }
                            else -> {
                                setBackgroundResource(R.drawable.bg_chapter_item)
                                setTextColor(0xFFCCCCCC.toInt())
                            }
                        }
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                            if (index % 2 == 0) rightMargin = activity.dp(8) else leftMargin = activity.dp(8)
                        }
                        setOnClickListener {
                            host.dismiss()
                            onSelect(item)
                        }
                    }
                    row?.addView(cell)
                }
            }
        }
        build()
    }
}
