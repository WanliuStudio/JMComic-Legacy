package com.jmcomic3.legacy.ui

import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageView
import android.widget.SeekBar
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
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
        binding.btnMode.setOnClickListener { toggleMode() }
        binding.btnChapters.setOnClickListener { showChapterDialog() }
        binding.btnPrev.setOnClickListener {
            val prev = prevChapter()
            if (prev == null) toast(R.string.reader_first_chapter) else switchChapter(prev)
        }
        binding.btnNext.setOnClickListener {
            val next = nextChapter()
            if (next == null) toast(R.string.reader_last_chapter) else switchChapter(next)
        }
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

        updateModeLabel()
        updateProgressUi()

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
                updateChapterButtons()
                updateProgressUi()
                if (chapter != null) saveProgress()
            }
        }
    }

    private fun loadChapter(id: String, resumePage: Int?) {
        chapterId = id
        binding.loadingBox.visible()
        binding.errorBox.gone()
        binding.readerRecycler.gone()
        Async.run({ ApiClient.chapterRead(id) }) { result ->
            result.onSuccess { data ->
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
                val start = ((resumePage ?: 1) - 1).coerceIn(0, total - 1)
                currentPage = start
                binding.loadingBox.gone()
                binding.errorBox.gone()
                binding.readerRecycler.visible()
                binding.readerRecycler.post { goToPage(start) }
                updateProgressUi()
                updateChapterButtons()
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
        updateModeLabel()
        adapter.notifyDataSetChanged()
        setupLayoutManager()
        val target = currentPage
        binding.readerRecycler.post { goToPage(target) }
    }

    private fun updateModeLabel() {
        binding.btnMode.setText(if (horizontal) R.string.reader_horizontal else R.string.reader_vertical)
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
            b.tvProgress.text = ""
            b.tvPageInfo.text = ""
            return
        }
        val index = currentPage.coerceIn(0, total - 1)
        b.tvProgress.text = getString(R.string.reader_page_indicator, index + 1, total)
        if (!seekTracking) {
            b.seekBar.max = (total - 1).coerceAtLeast(0)
            b.seekBar.progress = index
        }
        val current = series.firstOrNull { it.id == chapterId }
        b.tvPageInfo.text = if (current != null) getString(R.string.detail_episode, current.sort) else ""
        updateChapterButtons()
    }

    private fun updateChapterButtons() {
        val hasPrev = prevChapter() != null
        val hasNext = nextChapter() != null
        binding.btnPrev.alpha = if (hasPrev) 1f else 0.35f
        binding.btnNext.alpha = if (hasNext) 1f else 0.35f
    }

    private fun prevChapter(): SeriesItem? {
        val index = series.indexOfFirst { it.id == chapterId }
        return if (index > 0) series[index - 1] else null
    }

    private fun nextChapter(): SeriesItem? {
        val index = series.indexOfFirst { it.id == chapterId }
        return if (index >= 0 && index < series.size - 1) series[index + 1] else null
    }

    private fun switchChapter(item: SeriesItem) {
        if (item.id == chapterId) return
        saveProgress()
        loadChapter(item.id, null)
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

    private fun saveProgress() {
        val data = chapter ?: return
        val aid = albumId.ifEmpty { data.seriesId }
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
            view.setBackgroundColor(if (viewType == TYPE_HORIZONTAL) Color.BLACK else 0xFF111111.toInt())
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
