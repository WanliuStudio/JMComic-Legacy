package com.jmcomic3.legacy.ui

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.core.ApiClient
import com.jmcomic3.legacy.core.Async
import com.jmcomic3.legacy.core.Prefs
import com.jmcomic3.legacy.databinding.ActivitySearchBinding
import com.jmcomic3.legacy.model.Comic
import com.jmcomic3.legacy.ui.adapter.CarouselAdapter
import com.jmcomic3.legacy.ui.adapter.CarouselItem
import com.jmcomic3.legacy.ui.adapter.ComicGridAdapter
import com.jmcomic3.legacy.ui.widget.makeChip

/**
 * Search page mirroring the legacy orange-header layout: keyword box, content
 * type radio (成人A漫), search mode radios (站内搜索 / 作品 / 作者 / 标签 /
 * 登场人物), hot topics, search history rows and filtered/sorted results.
 */
class SearchActivity : BaseActivity() {

    private lateinit var binding: ActivitySearchBinding
    private lateinit var resultAdapter: ComicGridAdapter
    private lateinit var recommendAdapter: CarouselAdapter
    private val results = ArrayList<Comic>()
    private var hotTags: List<String> = emptyList()
    private var activeQuery: String = ""
    private var sortOrder: String = ""
    private var filterYear: String = ""
    private var filterMonth: String = ""
    private var page = 1
    private var total = 0
    private var hasMore = false
    private var loadingMore = false
    private var searching = false
    private var metaLoaded = false
    private var typeIndex = 0
    private var modeIndex = 0

    private val sortOptions = listOf(
        "" to R.string.search_sort_latest,
        "mv" to R.string.search_sort_views,
        "mp" to R.string.search_sort_images,
        "tf" to R.string.search_sort_hearts,
        "old" to R.string.search_sort_oldest
    )

    private val modeKeys = listOf("site", "work", "author", "tag", "character")

    private val typeLabels = intArrayOf(
        R.string.search_type_adult
    )

    private val modeLabels = intArrayOf(
        R.string.search_mode_site,
        R.string.search_mode_work,
        R.string.search_mode_author,
        R.string.search_mode_tag,
        R.string.search_mode_character
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySearchBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.btnBack.setOnClickListener { goBack() }
        binding.btnHelp.setOnClickListener { showHelp() }

        resultAdapter = ComicGridAdapter(onClick = { openDetail(it.id) })
        binding.resultRecycler.layoutManager = GridLayoutManager(this, 3)
        binding.resultRecycler.adapter = resultAdapter
        binding.resultRecycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy > 0 && !recyclerView.canScrollVertically(1)) loadMore()
            }
        })
        recommendAdapter = CarouselAdapter { openDetail(it.id) }
        binding.recommendRecycler.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        binding.recommendRecycler.adapter = recommendAdapter

        binding.resultRefresh.setColorSchemeColors(ContextCompat.getColor(this, R.color.brand_orange))
        binding.resultRefresh.setOnRefreshListener { doSearch(activeQuery, false) }
        binding.searchInput.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH ||
                actionId == EditorInfo.IME_NULL ||
                event?.keyCode == android.view.KeyEvent.KEYCODE_ENTER
            ) {
                submitInput()
                true
            } else {
                false
            }
        }
        binding.searchInput.setOnKeyListener { _, keyCode, event ->
            if (keyCode == android.view.KeyEvent.KEYCODE_ENTER &&
                event.action == android.view.KeyEvent.ACTION_UP
            ) {
                submitInput()
                true
            } else {
                false
            }
        }
        binding.searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                binding.btnClearInput.visibility =
                    if (s.isNullOrEmpty()) View.GONE else View.VISIBLE
            }
        })
        binding.btnClearInput.setOnClickListener {
            binding.searchInput.setText("")
            showDiscover()
        }

        rebuildTypeRow()
        rebuildModeRow()
        bindFilterButtons()
        buildHistory()
        loadMeta()

        val initialQuery = intent.getStringExtra(EXTRA_QUERY)?.trim().orEmpty()
        if (initialQuery.isNotEmpty()) {
            binding.searchInput.setText(initialQuery)
            binding.searchInput.setSelection(initialQuery.length)
            doSearch(initialQuery, true)
        } else {
            showDiscover()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        goBack()
    }

    private fun goBack() {
        if (binding.resultPanel.visibility == View.VISIBLE) {
            binding.searchInput.setText("")
            showDiscover()
        } else {
            finish()
        }
    }

    // ---------------------------------------------------------------------
    // Header radios
    // ---------------------------------------------------------------------

    private fun rebuildTypeRow() {
        val row = binding.typeGroup
        row.removeAllViews()
        for (i in typeLabels.indices) {
            val item = makeRadioItem(getString(typeLabels[i]), typeIndex == i, true) {
                if (typeIndex != i) {
                    typeIndex = i
                    rebuildTypeRow()
                    reSearchIfNeeded()
                }
            }
            row.addView(item)
        }
    }

    private fun rebuildModeRow() {
        val flow = binding.modeFlow
        flow.removeAllViews()
        for (i in modeLabels.indices) {
            val item = makeRadioItem(getString(modeLabels[i]), modeIndex == i, false) {
                if (modeIndex != i) {
                    modeIndex = i
                    rebuildModeRow()
                    reSearchIfNeeded()
                }
            }
            flow.addView(item)
        }
    }

    private fun makeRadioItem(text: String, selected: Boolean, spaced: Boolean, onClick: () -> Unit): LinearLayout {
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            setPadding(dp(2), dp(6), dp(2), dp(6))
            if (spaced) {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { rightMargin = dp(8) }
            }
            setOnClickListener { onClick() }
        }
        val circle = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
            setImageResource(if (selected) R.drawable.radio_on else R.drawable.radio_off)
        }
        val label = TextView(this).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(6) }
        }
        item.addView(circle)
        item.addView(label)
        return item
    }

    private fun reSearchIfNeeded() {
        if (activeQuery.isNotEmpty() && binding.resultPanel.visibility == View.VISIBLE) {
            doSearch(activeQuery, false)
        }
    }

    private fun showHelp() {
        AlertDialog.Builder(this)
            .setTitle(R.string.search_help_title)
            .setMessage(R.string.search_help_body)
            .setPositiveButton(R.string.common_confirm, null)
            .show()
    }

    // ---------------------------------------------------------------------
    // Search actions
    // ---------------------------------------------------------------------

    private fun submitInput() {
        val text = binding.searchInput.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) {
            showDiscover()
        } else {
            doSearch(text, true)
        }
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(binding.searchInput.windowToken, 0)
    }

    private fun showDiscover() {
        activeQuery = ""
        sortOrder = ""
        filterYear = ""
        filterMonth = ""
        updateFilterLabels()
        results.clear()
        resultAdapter.submit(results)
        binding.discoverPanel.visible()
        binding.resultPanel.gone()
        binding.stateView.hide()
        buildHistory()
    }

    private fun loadMeta() {
        if (metaLoaded) return
        metaLoaded = true
        Async.run({
            val tags = ApiClient.hotTags()
            val recommend = ApiClient.randomRecommend()
            Pair(tags, recommend)
        }) { result ->
            result.onSuccess { (tags, recommend) ->
                hotTags = tags
                buildHotFlow()
                recommendAdapter.submit(recommend.map { CarouselItem.fromComic(it) })
            }.onFailure {
                metaLoaded = false
            }
        }
    }

    private fun bindFilterButtons() {
        updateFilterLabels()
        binding.btnYearFilter.setOnClickListener { showYearPicker() }
        binding.btnMonthFilter.setOnClickListener { showMonthPicker() }
        binding.btnSort.setOnClickListener { showSortDialog() }
    }

    private fun updateFilterLabels() {
        binding.tvYear.text = if (filterYear.isEmpty()) {
            getString(R.string.search_filter_all_years)
        } else {
            getString(R.string.search_year_value, filterYear.toIntOrNull() ?: 0)
        }
        binding.tvMonth.text = if (filterMonth.isEmpty()) {
            getString(R.string.search_filter_all_months)
        } else {
            getString(R.string.search_month_value, filterMonth.toIntOrNull() ?: 1)
        }
        val labelRes = sortOptions.firstOrNull { it.first == sortOrder }?.second
            ?: R.string.search_sort_latest
        binding.tvSort.setText(labelRes)
    }

    private fun showYearPicker() {
        val current = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        val years = ArrayList<String>()
        for (y in current downTo 2017) years.add(y.toString())
        val labels = ArrayList<String>()
        labels.add(getString(R.string.search_filter_all_years))
        labels.addAll(years.map { getString(R.string.search_year_value, it.toIntOrNull() ?: 0) })
        val checked = if (filterYear.isEmpty()) 0 else years.indexOf(filterYear) + 1
        AlertDialog.Builder(this)
            .setTitle(R.string.search_filter_all_years)
            .setSingleChoiceItems(labels.toTypedArray(), checked) { dialog, which ->
                dialog.dismiss()
                filterYear = if (which == 0) "" else years[which - 1]
                updateFilterLabels()
                if (activeQuery.isNotEmpty()) doSearch(activeQuery, false)
            }
            .setNegativeButton(R.string.common_cancel, null)
            .show()
    }

    private fun showMonthPicker() {
        val labels = ArrayList<String>()
        labels.add(getString(R.string.search_filter_all_months))
        for (m in 1..12) labels.add(getString(R.string.search_month_value, m))
        val checked = if (filterMonth.isEmpty()) 0 else (filterMonth.toIntOrNull() ?: 1)
        AlertDialog.Builder(this)
            .setTitle(R.string.search_filter_all_months)
            .setSingleChoiceItems(labels.toTypedArray(), checked) { dialog, which ->
                dialog.dismiss()
                filterMonth = if (which == 0) "" else which.toString()
                updateFilterLabels()
                if (activeQuery.isNotEmpty()) doSearch(activeQuery, false)
            }
            .setNegativeButton(R.string.common_cancel, null)
            .show()
    }

    private fun showSortDialog() {
        val root = FrameLayout(this).apply {
            setBackgroundColor(0x99000000.toInt())
            isClickable = true
            isFocusable = true
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_search_sort_dialog)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            ).apply {
                leftMargin = dp(24)
                rightMargin = dp(24)
            }
        }
        root.addView(card)
        val dismiss = attachOverlay(root)
        card.setOnClickListener { }

        val header = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56))
        }
        header.addView(TextView(this).apply {
            text = getString(R.string.search_sort_title)
            textSize = 17f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        })
        header.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_close)
            setColorFilter(Color.WHITE)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            layoutParams = FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER_VERTICAL or Gravity.END).apply {
                rightMargin = dp(8)
            }
            setOnClickListener { dismiss() }
        })
        card.addView(header)
        card.addView(View(this).apply {
            setBackgroundColor(0xFF3A3A3A.toInt())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
                leftMargin = dp(16)
                rightMargin = dp(16)
            }
        })

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(26))
        }
        var row: LinearLayout? = null
        for ((index, option) in sortOptions.withIndex()) {
            if (index % 4 == 0) {
                row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        bottomMargin = dp(12)
                    }
                }
                content.addView(row)
            }
            val selected = option.first == sortOrder
            val cell = TextView(this).apply {
                text = getString(option.second)
                textSize = 14f
                gravity = Gravity.CENTER
                maxLines = 2
                setTextColor(Color.WHITE)
                setBackgroundResource(if (selected) R.drawable.bg_filter_pill_selected else R.drawable.bg_filter_pill)
                layoutParams = LinearLayout.LayoutParams(0, dp(64), 1f).apply {
                    leftMargin = dp(5)
                    rightMargin = dp(5)
                }
                setOnClickListener {
                    dismiss()
                    if (sortOrder != option.first) {
                        sortOrder = option.first
                        updateFilterLabels()
                        if (activeQuery.isNotEmpty()) doSearch(activeQuery, false)
                    }
                }
            }
            row?.addView(cell)
        }
        // Fill unused columns so the last row keeps the 4-column grid width.
        val lastRowCount = sortOptions.size % 4
        if (lastRowCount in 1..3) {
            for (i in lastRowCount until 4) {
                row?.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(64), 1f).apply {
                        leftMargin = dp(5)
                        rightMargin = dp(5)
                    }
                })
            }
        }
        card.addView(content)
    }

    private fun buildHistory() {
        val list = binding.historyList
        list.removeAllViews()
        val history = Prefs.searchHistory
        binding.historySection.visible(history.isNotEmpty())
        for (query in history) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            val label = TextView(this).apply {
                text = query
                setTextColor(Color.WHITE)
                textSize = 15f
                setPadding(dp(12), dp(15), dp(8), dp(15))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    binding.searchInput.setText(query)
                    binding.searchInput.setSelection(query.length)
                    doSearch(query, true)
                }
            }
            val delete = ImageView(this).apply {
                setImageResource(R.drawable.ic_close)
                setColorFilter(0xFF9E9E9E.toInt())
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setPadding(dp(12), dp(12), dp(12), dp(12))
                layoutParams = LinearLayout.LayoutParams(dp(46), dp(46))
                setOnClickListener {
                    Prefs.removeSearchHistory(query)
                    buildHistory()
                }
            }
            row.addView(label)
            row.addView(delete)
            list.addView(row)
            list.addView(View(this).apply {
                setBackgroundColor(0xFF3D3D3D.toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(1)
                )
            })
        }
    }

    private fun buildHotFlow() {
        binding.hotFlow.removeAllViews()
        for (tag in hotTags) {
            val chip = TextView(this).apply {
                text = "#$tag"
                setTextColor(Color.WHITE)
                textSize = 13f
                setPadding(dp(10), dp(6), dp(10), dp(6))
                setBackgroundResource(R.drawable.bg_search_tag)
                setOnClickListener {
                    binding.searchInput.setText(tag)
                    binding.searchInput.setSelection(tag.length)
                    doSearch(tag, true)
                }
            }
            binding.hotFlow.addView(chip)
        }
    }

    private fun doSearch(query: String, remember: Boolean) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        hideKeyboard()
        activeQuery = trimmed
        if (remember) {
            Prefs.addSearchHistory(trimmed)
            buildHistory()
        }
        searching = true
        page = 1
        hasMore = false
        loadingMore = false
        binding.discoverPanel.gone()
        binding.resultPanel.visible()
        binding.resultCount.setText(R.string.common_loading)
        if (results.isEmpty()) {
            binding.stateView.showLoading(getString(R.string.common_loading))
        }
        val order = sortOrder
        val searchType = modeKeys.getOrElse(modeIndex) { "site" }
        val y = filterYear
        val m = filterMonth
        Async.run({ ApiClient.search(trimmed, 1, order, searchType, y, m) }) { result ->
            searching = false
            binding.resultRefresh.isRefreshing = false
            result.onSuccess { searchResult ->
                val redirect = searchResult.redirectAid
                if (!redirect.isNullOrEmpty()) {
                    binding.stateView.hide()
                    binding.resultCount.text = ""
                    openDetail(redirect)
                    return@run
                }
                results.clear()
                results.addAll(searchResult.content)
                total = searchResult.total
                hasMore = searchResult.content.size >= 40 && results.size < total
                resultAdapter.submit(results)
                binding.resultCount.text =
                    getString(R.string.search_result_header, activeQuery, total)
                if (results.isEmpty()) {
                    binding.stateView.showEmpty(getString(R.string.search_empty))
                } else {
                    binding.stateView.hide()
                }
            }.onFailure { error ->
                if (results.isEmpty()) {
                    binding.resultCount.text = ""
                    binding.stateView.showError(error.userMessage(this), getString(R.string.common_retry)) {
                        doSearch(trimmed, false)
                    }
                } else {
                    toast(error.userMessage(this))
                }
            }
        }
    }

    private fun loadMore() {
        if (searching || loadingMore || !hasMore || activeQuery.isEmpty()) return
        loadingMore = true
        val nextPage = page + 1
        val order = sortOrder
        val query = activeQuery
        val searchType = modeKeys.getOrElse(modeIndex) { "site" }
        val y = filterYear
        val m = filterMonth
        Async.run({ ApiClient.search(query, nextPage, order, searchType, y, m) }) { result ->
            loadingMore = false
            result.onSuccess { searchResult ->
                if (searchResult.content.isEmpty()) {
                    hasMore = false
                } else {
                    page = nextPage
                    results.addAll(searchResult.content)
                    total = searchResult.total
                    hasMore = searchResult.content.size >= 40 && results.size < total
                    resultAdapter.append(searchResult.content)
                    binding.resultCount.text =
                        getString(R.string.search_result_header, activeQuery, total)
                }
            }.onFailure { error ->
                toast(error.userMessage(this))
            }
        }
    }

    private fun openDetail(id: String) {
        startActivity(Intent(this, DetailActivity::class.java).putExtra(DetailActivity.EXTRA_ID, id))
    }

    private fun View.visible(show: Boolean) {
        visibility = if (show) View.VISIBLE else View.GONE
    }

    companion object {
        const val EXTRA_QUERY = "search_query"
    }
}
