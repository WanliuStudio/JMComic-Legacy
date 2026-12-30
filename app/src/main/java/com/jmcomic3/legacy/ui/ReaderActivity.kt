package com.jmcomic3.legacy.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.compat.ImageLoader
import com.jmcomic3.legacy.core.ApiClient
import com.jmcomic3.legacy.core.Async
import com.jmcomic3.legacy.core.Prefs
import com.jmcomic3.legacy.core.Session
import com.jmcomic3.legacy.databinding.ActivityReaderBinding
import com.jmcomic3.legacy.model.AlbumDetail
import com.jmcomic3.legacy.model.ChapterData
import com.jmcomic3.legacy.model.ChapterImage
import com.jmcomic3.legacy.model.ReadProgress
import com.jmcomic3.legacy.model.SeriesItem
import com.jmcomic3.legacy.model.Shunt
import com.jmcomic3.legacy.ui.widget.PageImageView
import com.jmcomic3.legacy.ui.widget.setVisible

class ReaderActivity : AppCompatActivity() {

    private lateinit var binding: ActivityReaderBinding
    private lateinit var adapter: PageAdapter
    private val snapHelper = PagerSnapHelper()

    private var albumId = ""
    private var chapterId = ""
    private var horizontal = false
    private var chapter: ChapterData? = null
    private var album: AlbumDetail? = null
    private var series: List<SeriesItem> = emptyList()
    private var total = 0
    private var currentPage = 0
    private var overlayVisible = true
    private var seekTracking = false
    private var isFavorite = false
    private var isLiked = false
    private var actionRunning = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityReaderBinding.inflate(layoutInflater)
        setContentView(binding.root)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        albumId = intent.getStringExtra(EXTRA_ALBUM_ID).orEmpty()
        chapterId = intent.getStringExtra(EXTRA_CHAPTER_ID).orEmpty().ifEmpty { albumId }
        if (chapterId.isEmpty()) {
            finish()
            return
        }
        horizontal = Prefs.readerHorizontal

        adapter = PageAdapter()
        binding.readerRecycler.adapter = adapter
        binding.readerRecycler.itemAnimator = null
        binding.readerRecycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (horizontal || total <= 0) return
                val lm = recyclerView.layoutManager as? LinearLayoutManager ?: return
                val pos = lm.findFirstVisibleItemPosition()
                if (pos != RecyclerView.NO_POSITION && pos != currentPage) {
                    currentPage = pos.coerceIn(0, total - 1)
                    updateProgressUi()
                }
            }

            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState != RecyclerView.SCROLL_STATE_IDLE) return
                if (horizontal) {
                    val lm = recyclerView.layoutManager as? LinearLayoutManager ?: return
                    val snap = snapHelper.findSnapView(lm)
                    if (snap != null) {
                        val pos = lm.getPosition(snap)
                        if (pos != RecyclerView.NO_POSITION && pos != currentPage) {
                            currentPage = pos.coerceIn(0, total - 1)
                            updateProgressUi()
                        }
                    }
                }
                if (total > 0) saveProgress()
            }
        })

        binding.btnBack.setOnClickListener { finish() }
        binding.btnShare.setOnClickListener { shareComic() }
        binding.btnFlash.setOnClickListener { showSourceDialog() }
        binding.btnCloseSource.setOnClickListener { hideSourceDialog() }
        binding.sourceDialogRoot.setOnClickListener { hideSourceDialog() }
        binding.sourceDialogCard.setOnClickListener { }
        binding.btnDirection.setOnClickListener { toggleMode() }
        binding.btnChapters.setOnClickListener { showChapterDialog() }
        binding.btnComments.setOnClickListener { openComments() }
        binding.btnFavorite.setOnClickListener { doFavorite() }
        binding.btnLike.setOnClickListener { doLike() }
        binding.btnRetryError.setOnClickListener { loadChapter(chapterId, null) }
        binding.seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser && total > 1) {
                    goToPage(progress)
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                seekTracking = true
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                seekTracking = false
                saveProgress()
            }
        })

        updateDirectionUi()
        updateProgressUi()
        updateSocialUi()

        val progress = Prefs.readProgress(albumId)
        val resumePage = if (progress != null && progress.chapterId == chapterId) progress.page else null
        loadChapter(chapterId, resumePage)
        if (albumId.isNotEmpty()) {
            loadAlbum()
        }
    }

    override fun onPause() {
        super.onPause()
        saveProgress()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (Prefs.volumeKeyPage && event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    turnPage(-1)
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    turnPage(1)
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun loadAlbum() {
        val id = albumId
        if (id.isEmpty()) return
        Async.run({ ApiClient.album(id) }) { result ->
            result.onSuccess { data ->
                album = data
                series = data.series
                isFavorite = data.favorite
                isLiked = data.liked || Prefs.likedIds().contains(id)
                updateSocialUi()
                if (chapter != null) saveProgress()
            }
        }
    }

    private fun loadChapter(id: String, resumePage: Int?) {
        chapterId = id
        binding.loadingBox.visible()
        binding.errorBox.gone()
        binding.readerRecycler.gone()
        Async.run({ ApiClient.chapterRead(id, Session.shuntKey) }) { result ->
            result.onSuccess { data ->
                chapter = data
                isFavorite = data.favorite
                isLiked = data.liked || Prefs.likedIds().contains(effectiveAlbumId())
                updateSocialUi()
                val pages = data.images
                total = pages.size
                if (pages.isEmpty()) {
                    binding.loadingBox.gone()
                    binding.errorBox.visible()
                    binding.tvError.setText(R.string.reader_empty)
                    return@run
                }
                binding.tvTitle.text = data.name.ifEmpty { "JM${data.id}" }
                adapter.setData(pages, data.id, data.scrambleId)
                setupLayoutManager()
                val start = ((resumePage ?: 1) - 1).coerceIn(0, total - 1)
                currentPage = start
                binding.loadingBox.gone()
                binding.errorBox.gone()
                binding.readerRecycler.visible()
                binding.readerRecycler.post { goToPage(start) }
                updateProgressUi()
                saveProgress()
                if (albumId.isEmpty() && data.seriesId.isNotEmpty()) {
                    albumId = data.seriesId
                    loadAlbum()
                }
            }.onFailure { error ->
                binding.loadingBox.gone()
                binding.errorBox.visible()
                binding.tvError.text = error.userMessage(this)
            }
        }
    }

    private fun setupLayoutManager() {
        val rv = binding.readerRecycler
        if (horizontal) {
            rv.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
            snapHelper.attachToRecyclerView(rv)
        } else {
            snapHelper.attachToRecyclerView(null)
            rv.layoutManager = LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false)
        }
    }

    private fun toggleMode() {
        horizontal = !horizontal
        Prefs.readerHorizontal = horizontal
        updateDirectionUi()
        adapter.notifyDataSetChanged()
        setupLayoutManager()
        val target = currentPage
        binding.readerRecycler.post { goToPage(target) }
    }

    private fun updateDirectionUi() {
        binding.tvDirection.setText(
            if (horizontal) R.string.reader_direction_vertical else R.string.reader_direction_horizontal
        )
    }

    private fun goToPage(index: Int) {
        if (total <= 0) return
        val target = index.coerceIn(0, total - 1)
        currentPage = target
        val lm = binding.readerRecycler.layoutManager as? LinearLayoutManager
        if (lm != null) {
            if (horizontal) {
                lm.scrollToPositionWithOffset(target, 0)
            } else {
                binding.readerRecycler.scrollToPosition(target)
            }
        }
        updateProgressUi()
    }

    private fun turnPage(delta: Int) {
        if (total <= 1) return
        val target = (currentPage + delta).coerceIn(0, total - 1)
        if (target != currentPage) {
            goToPage(target)
        }
    }

    private fun updateProgressUi() {
        val b = binding
        if (total <= 0) {
            b.tvPageCurrent.text = ""
            b.tvPageTotal.text = ""
            b.seekBar.max = 0
            return
        }
        val index = currentPage.coerceIn(0, total - 1)
        b.tvPageCurrent.text = (index + 1).toString()
        b.tvPageTotal.text = total.toString()
        if (!seekTracking) {
            b.seekBar.max = (total - 1).coerceAtLeast(0)
            b.seekBar.progress = index
        }
    }

    private fun effectiveAlbumId(): String {
        if (albumId.isNotEmpty()) return albumId
        return chapter?.seriesId.orEmpty()
    }

    private fun updateSocialUi() {
        val accent = ContextCompat.getColor(this, R.color.brand_orange)
        val white = Color.WHITE
        ImageViewCompat.setImageTintList(binding.icFavorite, ColorStateList.valueOf(if (isFavorite) accent else white))
        ImageViewCompat.setImageTintList(binding.icLike, ColorStateList.valueOf(if (isLiked) accent else white))
        binding.tvFavorite.setTextColor(if (isFavorite) accent else white)
        binding.tvLike.setTextColor(if (isLiked) accent else white)
    }

    private fun showSourceDialog() {
        val list = ArrayList<Shunt>(Session.setting?.shunts.orEmpty())
        if (list.isEmpty()) {
            for (i in 1..4) list.add(Shunt("图源$i", i.toString()))
        }
        val selected = Prefs.shuntKey.ifEmpty { "1" }.toIntOrNull() ?: 1
        binding.sourceList.removeAllViews()
        for (item in list) {
            val active = (item.key.toIntOrNull() ?: -1) == selected
            val button = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(46)
                ).apply { topMargin = dp(12) }
                gravity = android.view.Gravity.CENTER
                text = item.title
                textSize = 14f
                setTextColor(Color.WHITE)
                background = ContextCompat.getDrawable(
                    this@ReaderActivity,
                    if (active) R.drawable.bg_source_option_selected else R.drawable.bg_source_option
                )
                setOnClickListener { changeSource(item) }
            }
            binding.sourceList.addView(button)
        }
        binding.sourceDialogRoot.visible()
    }

    private fun hideSourceDialog() {
        binding.sourceDialogRoot.gone()
    }

    private fun changeSource(item: Shunt) {
        hideSourceDialog()
        if (item.key == Prefs.shuntKey) return
        val key = item.key
        val express = if (key == "0") "on" else ""
        binding.loadingBox.visible()
        binding.errorBox.gone()
        binding.readerRecycler.gone()
        Async.run({
            val setting = ApiClient.fetchSetting(key, express)
            Session.updateSetting(setting)
            ApiClient.chapterRead(chapterId, key)
        }) { result ->
            result.onSuccess { data ->
                Prefs.shuntKey = key
                chapter = data
                val pages = data.images
                total = pages.size
                if (pages.isEmpty()) {
                    binding.loadingBox.gone()
                    binding.errorBox.visible()
                    binding.tvError.setText(R.string.reader_empty)
                    return@run
                }
                binding.tvTitle.text = data.name.ifEmpty { "JM${data.id}" }
                adapter.setData(pages, data.id, data.scrambleId)
                setupLayoutManager()
                val keep = currentPage.coerceIn(0, total - 1)
                binding.loadingBox.gone()
                binding.errorBox.gone()
                binding.readerRecycler.visible()
                binding.readerRecycler.post { goToPage(keep) }
                updateProgressUi()
                toast(getString(R.string.reader_source_changed, item.title))
            }.onFailure { error ->
                binding.loadingBox.gone()
                binding.errorBox.visible()
                binding.tvError.text = error.userMessage(this)
            }
        }
    }

    private fun showChapterDialog() {
        if (series.isEmpty()) {
            toast(R.string.detail_no_series)
            return
        }
        val names = series.map {
            if (it.name.isNotEmpty()) {
                getString(R.string.detail_episode_with_name, it.sort, it.name)
            } else {
                getString(R.string.detail_episode, it.sort)
            }
        }.toTypedArray()
        val checked = series.indexOfFirst { it.id == chapterId }
        AlertDialog.Builder(this)
            .setTitle(R.string.reader_chapters)
            .setSingleChoiceItems(names, checked) { dialog, which ->
                dialog.dismiss()
                switchChapter(series[which])
            }
            .setNegativeButton(R.string.common_close, null)
            .show()
    }

    private fun switchChapter(item: SeriesItem) {
        if (item.id == chapterId) return
        saveProgress()
        loadChapter(item.id, null)
    }

    private fun openComments() {
        val aid = effectiveAlbumId()
        if (aid.isEmpty()) {
            toast(R.string.detail_no_series)
            return
        }
        startActivity(
            Intent(this, DetailActivity::class.java)
                .putExtra(DetailActivity.EXTRA_ID, aid)
                .putExtra(DetailActivity.EXTRA_TAB, 2)
        )
    }

    private fun doFavorite() {
        val aid = effectiveAlbumId()
        if (aid.isEmpty()) return
        if (!Session.isLoggedIn) {
            toast(R.string.toast_need_login)
            startActivity(Intent(this, LoginActivity::class.java))
            return
        }
        if (actionRunning) return
        actionRunning = true
        Async.run({ ApiClient.addFavorite(aid) }) { result ->
            actionRunning = false
            result.onSuccess { toggle ->
                if (toggle.status == "ok") {
                    val added = toggle.type == "add" || toggle.type == "edit" || toggle.type == "move"
                    isFavorite = added
                    updateSocialUi()
                    toast(
                        toggle.msg.ifEmpty {
                            getString(if (added) R.string.detail_favorite_added else R.string.detail_favorite_removed)
                        }
                    )
                } else {
                    toast(toggle.msg.ifEmpty { getString(R.string.toast_network_fail) })
                }
            }.onFailure { error ->
                toast(error.userMessage(this))
            }
        }
    }

    private fun doLike() {
        val aid = effectiveAlbumId()
        if (aid.isEmpty()) return
        if (isLiked || Prefs.likedIds().contains(aid)) {
            toast(R.string.detail_liked)
            return
        }
        if (actionRunning) return
        actionRunning = true
        Async.run({ ApiClient.like(aid) }) { result ->
            actionRunning = false
            result.onSuccess { like ->
                Prefs.addLikedId(aid)
                isLiked = true
                updateSocialUi()
                toast(like.msg.ifEmpty { getString(R.string.detail_liked) })
            }.onFailure { error ->
                toast(error.userMessage(this))
            }
        }
    }

    private fun shareComic() {
        val aid = effectiveAlbumId()
        val text = (binding.tvTitle.text.toString() + "\n" + Session.shareUrl(aid)).trim()
        val intent = Intent(Intent.ACTION_SEND)
        intent.type = "text/plain"
        intent.putExtra(Intent.EXTRA_TEXT, text)
        startActivity(Intent.createChooser(intent, getString(R.string.common_share)))
    }

    private fun saveProgress() {
        val data = chapter ?: return
        val aid = effectiveAlbumId()
        if (aid.isEmpty()) return
        val progress = ReadProgress(
            albumId = aid,
            albumName = album?.name ?: data.name,
            coverUrl = Session.coverUrl(aid, "", album?.addTime ?: 0L),
            chapterId = data.id,
            chapterName = data.name,
            page = (currentPage + 1).coerceAtLeast(1),
            total = total.coerceAtLeast(1),
            updatedAt = System.currentTimeMillis()
        )
        Session.saveProgress(progress)
    }

    private fun toggleOverlay() {
        overlayVisible = !overlayVisible
        if (overlayVisible) {
            binding.topBar.visible()
            binding.bottomBar.visible()
            binding.topBar.animate().alpha(1f).setDuration(180).start()
            binding.bottomBar.animate().alpha(1f).setDuration(180).start()
        } else {
            binding.topBar.animate().alpha(0f).setDuration(180).withEndAction { binding.topBar.gone() }.start()
            binding.bottomBar.animate().alpha(0f).setDuration(180).withEndAction { binding.bottomBar.gone() }.start()
        }
    }

    private inner class PageAdapter : RecyclerView.Adapter<PageAdapter.PageHolder>() {
        private var pages: List<ChapterImage> = emptyList()
        private var aid: String = ""
        private var scrambleId: Int = 0
        private val failed = HashSet<Int>()
        private var placeholderHeight = 0

        fun setData(list: List<ChapterImage>, chapterAid: String, scramble: Int) {
            pages = list
            aid = chapterAid
            scrambleId = scramble
            failed.clear()
            placeholderHeight = (resources.displayMetrics.widthPixels * 4 / 3).coerceAtLeast(1)
            notifyDataSetChanged()
        }

        override fun getItemViewType(position: Int): Int = if (horizontal) TYPE_HORIZONTAL else TYPE_VERTICAL

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageHolder {
            val view = PageImageView(parent.context)
            view.scaleType = ImageView.ScaleType.FIT_CENTER
            view.setBackgroundColor(if (viewType == TYPE_HORIZONTAL) Color.BLACK else Color.WHITE)
            val params = if (viewType == TYPE_HORIZONTAL) {
                RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            } else {
                RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    placeholderHeight
                )
            }
            view.layoutParams = params
            return PageHolder(view)
        }

        override fun onBindViewHolder(holder: PageHolder, position: Int) {
            val image = holder.image
            val page = pages[position]
            val horizontalMode = horizontal
            image.autoHeight = !horizontalMode
            image.containerWidth = resources.displayMetrics.widthPixels
            val params = image.layoutParams
            val targetHeight = if (horizontalMode) ViewGroup.LayoutParams.MATCH_PARENT else placeholderHeight
            if (params.height != targetHeight) {
                params.height = targetHeight
                image.layoutParams = params
            }
            image.alpha = if (failed.contains(position)) 0.35f else 1f
            ImageLoader.get(this@ReaderActivity).loadPage(image, page.url, aid, scrambleId, true) {
                if (holder.bindingAdapterPosition == position) {
                    failed.add(position)
                    image.alpha = 0.35f
                    toast(getString(R.string.reader_retry_page))
                }
            }
            image.setOnClickListener {
                if (failed.contains(position)) {
                    failed.remove(position)
                    image.alpha = 1f
                    notifyItemChanged(position)
                } else {
                    toggleOverlay()
                }
            }
        }

        override fun getItemCount(): Int = pages.size

        inner class PageHolder(val image: PageImageView) : RecyclerView.ViewHolder(image)
    }

    companion object {
        const val EXTRA_ALBUM_ID = "album_id"
        const val EXTRA_CHAPTER_ID = "chapter_id"
        private const val TYPE_VERTICAL = 0
        private const val TYPE_HORIZONTAL = 1
    }
}
