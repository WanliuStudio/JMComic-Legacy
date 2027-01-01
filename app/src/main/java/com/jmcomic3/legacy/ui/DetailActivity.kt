package com.jmcomic3.legacy.ui

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.TextUtils
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.compat.HtmlCompat
import com.jmcomic3.legacy.compat.ImageLoader
import com.jmcomic3.legacy.core.ApiClient
import com.jmcomic3.legacy.core.ApiException
import com.jmcomic3.legacy.core.Async
import com.jmcomic3.legacy.core.Prefs
import com.jmcomic3.legacy.core.Session
import com.jmcomic3.legacy.databinding.ActivityDetailBinding
import com.jmcomic3.legacy.databinding.ItemCommentBinding
import com.jmcomic3.legacy.model.AlbumDetail
import com.jmcomic3.legacy.model.CommentItem
import com.jmcomic3.legacy.model.ReadProgress
import com.jmcomic3.legacy.ui.adapter.CarouselAdapter
import com.jmcomic3.legacy.ui.adapter.CarouselItem
import com.jmcomic3.legacy.ui.widget.makeChip
import com.jmcomic3.legacy.ui.widget.setVisible

class DetailActivity : BaseActivity() {

    private lateinit var binding: ActivityDetailBinding
    private lateinit var relatedAdapter: CarouselAdapter
    private var albumId = ""
    private var detail: AlbumDetail? = null
    private var currentTab = 0
    private var tagsExpanded = false
    private var actionRunning = false
    private var seriesExpandedGroup = -1
    private var readChapters: Set<String> = emptySet()
    private var readProgress: ReadProgress? = null

    private val comments = ArrayList<CommentItem>()
    private var commentPage = 0
    private var commentHasMore = true
    private var commentsLoaded = false
    private var loadingComments = false
    private var replyCid = ""
    private var replyPrefix = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)
        albumId = intent.getStringExtra(EXTRA_ID) ?: ""
        if (albumId.isEmpty()) {
            finish()
            return
        }

        relatedAdapter = CarouselAdapter { openDetail(it.id) }
        binding.relatedRecycler.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        binding.relatedRecycler.adapter = relatedAdapter

        binding.btnBack.setOnClickListener { finish() }
        binding.btnShare.setOnClickListener { shareComic() }
        binding.tabDescBox.setOnClickListener { switchTab(0) }
        binding.tabSeriesBox.setOnClickListener { switchTab(1) }
        binding.tabCommentBox.setOnClickListener { switchTab(2) }
        binding.commentBox.setOnClickListener { switchTab(2) }
        binding.btnRead.setOnClickListener { handleReadClick() }
        binding.likeBox.setOnClickListener { doLike() }
        binding.favoriteBox.setOnClickListener { doFavorite() }
        binding.downloadBox.setOnClickListener {
            startActivity(Intent(this, DownloadActivity::class.java).putExtra(DownloadActivity.EXTRA_ID, albumId))
        }
        binding.btnSendComment.setOnClickListener { openPostComment() }
        binding.commentInputBox.setOnClickListener { openPostComment() }
        binding.commentInput.setOnClickListener { openPostComment() }
        binding.commentLoginHint.setOnClickListener {
            startActivity(Intent(this, LoginActivity::class.java))
        }
        binding.btnMoreComments.setOnClickListener { loadComments(false) }

        switchTab(intent.getIntExtra(EXTRA_TAB, 0).coerceIn(0, 2))
        loadDetail()
    }

    override fun onResume() {
        super.onResume()
        val data = detail ?: return
        refreshReadState(data)
        buildSeries(data)
        updateCommentLoginState()
    }

    private fun loadDetail() {
        binding.stateView.showLoading(getString(R.string.common_loading))
        Async.run({ ApiClient.album(albumId) }) { result ->
            result.onSuccess { album ->
                detail = album
                binding.stateView.hide()
                bindDetail(album)
            }.onFailure { error ->
                binding.stateView.showError(error.userMessage(this), getString(R.string.common_retry)) {
                    loadDetail()
                }
            }
        }
    }

    private fun bindDetail(d: AlbumDetail) {
        binding.detailName.text = d.name
        binding.detailAuthor.text = d.author.joinToString(" / ")
        val screenWidth = resources.displayMetrics.widthPixels
        ImageLoader.get(this).loadCover(
            binding.coverImage,
            Session.coverUrl(d.id, "", d.addTime),
            screenWidth,
            dp(300)
        )
        refreshReadState(d)
        binding.tvLike.text = formatCount(d.likes)
        binding.tvComment.text = formatCount(d.commentTotal.toLong())
        binding.tvViews.text = formatCount(d.totalViews)
        binding.tvJmId.text = getString(R.string.detail_jm_id, d.id)
        binding.tvDescription.text = d.description.ifBlank { "—" }
        binding.btnRead.setOnClickListener { handleReadClick() }

        updateLikeUi(d.liked || Prefs.likedIds().contains(d.id))
        updateFavoriteUi(d.favorite)

        buildTags(d)
        buildFlowChips(binding.authorFlow, d.author) { openSearch(it) }
        binding.authorBox.setVisible(d.author.isNotEmpty())
        buildFlowChips(binding.actorsFlow, d.actors) { openSearch(it) }
        binding.actorsBox.setVisible(d.actors.isNotEmpty())
        buildFlowChips(binding.worksFlow, d.works) { openSearch(it) }
        binding.worksBox.setVisible(d.works.isNotEmpty())

        binding.relatedRecycler.setVisible(d.related.isNotEmpty())
        relatedAdapter.submit(d.related.map { CarouselItem.fromComic(it) })

        buildSeries(d)
        updateCommentLoginState()
    }

    private fun refreshReadState(d: AlbumDetail) {
        readProgress = Prefs.readProgress(d.id)
        readChapters = Prefs.readChapters(d.id)
        binding.btnRead.setText(
            if (readProgress != null) R.string.detail_continue_read else R.string.detail_start_read
        )
    }

    private fun updateLikeUi(liked: Boolean) {
        val color = ContextCompat.getColor(this, if (liked) R.color.heart_red else R.color.text_secondary)
        binding.ivLike.setColorFilter(color)
    }

    private fun updateFavoriteUi(favorite: Boolean) {
        val color = ContextCompat.getColor(this, if (favorite) R.color.brand_orange else R.color.text_secondary)
        binding.ivFavorite.setColorFilter(color)
    }

    private fun buildTags(d: AlbumDetail) {
        binding.tagFlow.removeAllViews()
        if (d.tags.isEmpty()) {
            binding.tvTagsTitle.gone()
            binding.tagFlow.gone()
            return
        }
        binding.tvTagsTitle.visible()
        binding.tagFlow.visible()
        val shown = if (tagsExpanded) d.tags else d.tags.take(8)
        for (tag in shown) {
            val chip = makeChip("#$tag", false) { openSearch(tag) }
            val params = ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.rightMargin = dp(8)
            params.bottomMargin = dp(8)
            binding.tagFlow.addView(chip, params)
        }
        if (d.tags.size > 8) {
            val label = getString(if (tagsExpanded) R.string.detail_collapse_tags else R.string.detail_expand_tags)
            val toggle = makeChip(label, true) {
                tagsExpanded = !tagsExpanded
                buildTags(d)
            }
            val params = ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.rightMargin = dp(8)
            params.bottomMargin = dp(8)
            binding.tagFlow.addView(toggle, params)
        }
    }

    private fun buildFlowChips(container: com.jmcomic3.legacy.ui.widget.FlowLayout, values: List<String>, onClick: (String) -> Unit) {
        container.removeAllViews()
        for (value in values) {
            val chip = makeChip("#$value", false) { onClick(value) }
            val params = ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.rightMargin = dp(8)
            params.bottomMargin = dp(8)
            container.addView(chip, params)
        }
    }

    private fun buildSeries(d: AlbumDetail) {
        val container = binding.seriesContainer
        container.removeAllViews()
        if (d.series.isEmpty()) {
            val hint = TextView(this)
            hint.text = getString(R.string.detail_no_series)
            hint.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
            hint.textSize = 13f
            hint.setPadding(dp(4), dp(10), dp(4), dp(10))
            container.addView(hint)
            return
        }
        val groups = d.series.chunked(10)
        if (seriesExpandedGroup < 0 || seriesExpandedGroup >= groups.size) {
            val targetId = readProgress?.chapterId
            val found = groups.indexOfFirst { chunk -> chunk.any { it.id == targetId } }
            seriesExpandedGroup = if (found >= 0) found else 0
        }
        val primary = ContextCompat.getColor(this, R.color.text_primary)
        val orange = ContextCompat.getColor(this, R.color.brand_orange)
        groups.forEachIndexed { index, chunk ->
            val header = TextView(this)
            header.text = getString(
                R.string.detail_episode_range,
                chunk.first().sort,
                chunk.last().sort
            )
            header.textSize = 14f
            header.setPadding(dp(12), dp(10), dp(12), dp(10))
            val expanded = index == seriesExpandedGroup
            if (expanded) {
                header.setBackgroundResource(R.drawable.bg_read_button)
                header.setTextColor(Color.WHITE)
            } else {
                header.setBackgroundResource(R.drawable.bg_chip)
                header.setTextColor(primary)
            }
            header.setOnClickListener {
                seriesExpandedGroup = if (seriesExpandedGroup == index) -1 else index
                buildSeries(d)
            }
            val headerParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            headerParams.bottomMargin = dp(8)
            container.addView(header, headerParams)

            if (expanded) {
                val grid = LinearLayout(this)
                grid.orientation = LinearLayout.VERTICAL
                chunk.chunked(2).forEach { pair ->
                    val row = LinearLayout(this)
                    row.orientation = LinearLayout.HORIZONTAL
                    pair.forEach { item ->
                        val tv = TextView(this)
                        tv.text = if (item.name.isNotEmpty()) {
                            getString(R.string.detail_episode_with_name, item.sort, item.name)
                        } else {
                            getString(R.string.detail_episode, item.sort)
                        }
                        tv.textSize = 13f
                        tv.isSingleLine = true
                        tv.ellipsize = TextUtils.TruncateAt.END
                        tv.setPadding(dp(10), dp(10), dp(10), dp(10))
                        val selected = readProgress?.chapterId == item.id
                        val read = readChapters.contains(item.id)
                        if (selected) {
                            tv.setBackgroundResource(R.drawable.bg_read_button)
                            tv.setTextColor(Color.WHITE)
                        } else {
                            tv.setBackgroundResource(R.drawable.bg_chip)
                            tv.setTextColor(if (read) orange else primary)
                        }
                        tv.setOnClickListener { openReader(item.id) }
                        val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        lp.rightMargin = dp(6)
                        lp.bottomMargin = dp(6)
                        row.addView(tv, lp)
                    }
                    if (pair.size == 1) {
                        val filler = android.view.View(this)
                        val lp = LinearLayout.LayoutParams(0, 1, 1f)
                        lp.rightMargin = dp(6)
                        row.addView(filler, lp)
                    }
                    grid.addView(row)
                }
                val gridParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                gridParams.bottomMargin = dp(12)
                container.addView(grid, gridParams)
            }
        }
    }

    private fun switchTab(index: Int) {
        currentTab = index
        binding.panelDesc.setVisible(index == 0)
        binding.panelSeries.setVisible(index == 1)
        binding.panelComment.setVisible(index == 2)
        val orange = ContextCompat.getColor(this, R.color.brand_orange)
        val secondary = ContextCompat.getColor(this, R.color.text_secondary)
        val tabs = arrayOf(binding.tabDesc, binding.tabSeries, binding.tabComment)
        val indicators = arrayOf(binding.indDesc, binding.indSeries, binding.indComment)
        for (i in tabs.indices) {
            val selected = i == index
            tabs[i].setTextColor(if (selected) orange else secondary)
            tabs[i].setTypeface(null, if (selected) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
            indicators[i].visibility = if (selected) android.view.View.VISIBLE else android.view.View.INVISIBLE
        }
        if (index == 2 && !commentsLoaded) {
            commentsLoaded = true
            loadComments(true)
        }
    }

    private fun handleReadClick() {
        val d = detail ?: return
        val progress = readProgress
        val chapterId = progress?.chapterId?.takeIf { id ->
            d.series.isEmpty() || d.series.any { it.id == id }
        } ?: d.series.firstOrNull()?.id ?: d.id
        openReader(chapterId)
    }

    private fun openReader(chapterId: String) {
        startActivity(
            Intent(this, ReaderActivity::class.java)
                .putExtra(ReaderActivity.EXTRA_ALBUM_ID, albumId)
                .putExtra(ReaderActivity.EXTRA_CHAPTER_ID, chapterId)
        )
    }

    private fun openDetail(id: String) {
        startActivity(Intent(this, DetailActivity::class.java).putExtra(EXTRA_ID, id))
    }

    private fun openSearch(query: String) {
        startActivity(Intent(this, SearchActivity::class.java).putExtra(SearchActivity.EXTRA_QUERY, query))
    }

    private fun shareComic() {
        val d = detail ?: return
        val text = "${d.name}\n${Session.shareUrl(albumId)}"
        val intent = Intent(Intent.ACTION_SEND)
        intent.type = "text/plain"
        intent.putExtra(Intent.EXTRA_TEXT, text)
        startActivity(Intent.createChooser(intent, getString(R.string.common_share)))
    }

    private fun doLike() {
        val d = detail ?: return
        if (Prefs.likedIds().contains(albumId) || d.liked) {
            toast(R.string.detail_liked)
            return
        }
        if (actionRunning) return
        actionRunning = true
        Async.run({ ApiClient.like(albumId) }) { result ->
            actionRunning = false
            result.onSuccess { like ->
                Prefs.addLikedId(albumId)
                updateLikeUi(true)
                binding.tvLike.text = formatCount(d.likes + 1)
                Notify.success(this, like.msg.ifEmpty { getString(R.string.detail_liked) })
            }.onFailure { error ->
                toast(error.userMessage(this))
            }
        }
    }

    private fun doFavorite() {
        val d = detail
        val tags = ArrayList<String>()
        if (d != null) {
            tags.addAll(d.tags)
            tags.addAll(d.author)
        }
        FavoriteFlow.toggle(this, albumId, tags) { nowFavorite ->
            updateFavoriteUi(nowFavorite)
        }
    }

    private fun updateCommentLoginState() {
        val loggedIn = Session.isLoggedIn
        binding.commentInputBox.setVisible(loggedIn)
        binding.commentLoginHint.setVisible(!loggedIn)
        // 输入框仅作入口，点击后进入「开启新话题」页发表。
        binding.commentInput.isFocusable = false
        binding.commentInput.isFocusableInTouchMode = false
        binding.commentInput.isCursorVisible = false
    }

    private fun loadComments(reset: Boolean) {
        if (loadingComments) return
        if (!reset && !commentHasMore) return
        loadingComments = true
        val targetPage = if (reset) 1 else commentPage + 1
        if (reset && comments.isEmpty()) {
            binding.btnMoreComments.setText(R.string.common_loading)
            binding.btnMoreComments.visible()
        }
        Async.run({ ApiClient.forum(albumId, targetPage) }) { result ->
            loadingComments = false
            result.onSuccess { pageResult ->
                if (reset) {
                    comments.clear()
                    binding.commentList.removeAllViews()
                    commentPage = 1
                } else {
                    commentPage = targetPage
                }
                comments.addAll(pageResult.list)
                for (item in pageResult.list) {
                    val itemBinding = ItemCommentBinding.inflate(layoutInflater, binding.commentList, false)
                    bindComment(itemBinding, item)
                    binding.commentList.addView(itemBinding.root)
                }
                commentHasMore = pageResult.list.size >= COMMENT_PAGE_SIZE
                if (comments.isEmpty()) {
                    binding.btnMoreComments.setText(R.string.detail_comment_empty)
                    binding.btnMoreComments.visible()
                    binding.btnMoreComments.setOnClickListener(null)
                } else {
                    binding.btnMoreComments.setOnClickListener { loadComments(false) }
                    if (commentHasMore) {
                        binding.btnMoreComments.setText(R.string.common_load_more)
                        binding.btnMoreComments.visible()
                    } else {
                        binding.btnMoreComments.gone()
                    }
                }
            }.onFailure { error ->
                if (comments.isEmpty()) {
                    binding.btnMoreComments.setText(R.string.common_retry)
                    binding.btnMoreComments.visible()
                    binding.btnMoreComments.setOnClickListener { loadComments(true) }
                }
                toast(error.userMessage(this))
            }
        }
    }

    private fun bindComment(itemBinding: ItemCommentBinding, item: CommentItem) {
        CommentViews.bind(itemBinding, item) { replyItem ->
            val name = replyItem.nickname.ifEmpty { replyItem.username }
            replyCid = replyItem.cid
            replyPrefix = "@$name "
            openPostComment()
        }
    }

    private fun openPostComment() {
        if (!Session.isLoggedIn) {
            toast(R.string.toast_need_login)
            startActivity(Intent(this, LoginActivity::class.java))
            return
        }
        startActivityForResult(
            PostCommentActivity.intent(
                this,
                albumId,
                replyCid.ifEmpty { null },
                replyPrefix.ifEmpty { null }
            ),
            REQUEST_POST_COMMENT
        )
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_POST_COMMENT && resultCode == RESULT_OK) {
            replyCid = ""
            replyPrefix = ""
            loadComments(true)
        }
    }

    companion object {
        const val EXTRA_ID = "album_id"
        const val EXTRA_TAB = "tab"
        private const val COMMENT_PAGE_SIZE = 20
        private const val REQUEST_POST_COMMENT = 1001
    }
}
