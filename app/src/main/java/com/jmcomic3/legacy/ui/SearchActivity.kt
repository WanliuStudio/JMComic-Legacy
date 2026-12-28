package com.jmcomic3.legacy.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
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
import com.jmcomic3.legacy.ui.widget.setVisible
import com.jmcomic3.legacy.ui.adapter.CarouselItem
import com.jmcomic3.legacy.ui.adapter.ComicGridAdapter
import com.jmcomic3.legacy.ui.widget.makeChip

class SearchActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySearchBinding
    private lateinit var resultAdapter: ComicGridAdapter
    private lateinit var recommendAdapter: CarouselAdapter
    private val results = ArrayList<Comic>()
    private var hotTags: List<String> = emptyList()
    private var activeQuery: String = ""
    private var sortOrder: String = ""
    private var page = 1
    private var total = 0
    private var hasMore = false
    private var loadingMore = false
    private var searching = false
    private var metaLoaded = false

    private val sortOptions = listOf(
        "" to R.string.cat_sort_latest,
        "mv" to R.string.cat_sort_views,
        "mp" to R.string.cat_sort_images,
        "tf" to R.string.cat_sort_hearts
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySearchBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.btnBack.setOnClickListener { finish() }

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
        binding.btnSearch.setOnClickListener { submitInput() }
        binding.searchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                submitInput()
                true
            } else {
                false
            }
        }
        binding.btnClearHistory.setOnClickListener {
            AlertDialog.Builder(this)
                .setMessage(R.string.search_clear_confirm)
                .setPositiveButton(R.string.common_confirm) { _, _ ->
                    Prefs.clearSearchHistory()
                    buildHistory()
                }
                .setNegativeButton(R.string.common_cancel, null)
                .show()
        }

        buildSortRow()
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

    private fun buildSortRow() {
        binding.sortRow.removeAllViews()
        for ((key, labelRes) in sortOptions) {
            val chip = makeChip(getString(labelRes), key == sortOrder) {
                if (sortOrder != key) {
                    sortOrder = key
                    buildSortRow()
                    if (activeQuery.isNotEmpty()) {
                        doSearch(activeQuery, false)
                    }
                }
            }
            val params = android.view.ViewGroup.MarginLayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.rightMargin = dp(8)
            binding.sortRow.addView(chip, params)
        }
    }

    private fun buildHistory() {
        binding.historyFlow.removeAllViews()
        val history = Prefs.searchHistory
        binding.btnClearHistory.setVisible(history.isNotEmpty())
        for (query in history) {
            val chip = makeChip(query, false) {
                binding.searchInput.setText(query)
                binding.searchInput.setSelection(query.length)
                doSearch(query, false)
            }
            val params = android.view.ViewGroup.MarginLayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.rightMargin = dp(8)
            params.bottomMargin = dp(8)
            binding.historyFlow.addView(chip, params)
        }
    }

    private fun buildHotFlow() {
        binding.hotFlow.removeAllViews()
        for (tag in hotTags) {
            val chip = makeChip(tag, false) {
                binding.searchInput.setText(tag)
                binding.searchInput.setSelection(tag.length)
                doSearch(tag, false)
            }
            val params = android.view.ViewGroup.MarginLayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.rightMargin = dp(8)
            params.bottomMargin = dp(8)
            binding.hotFlow.addView(chip, params)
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
        Async.run({ ApiClient.search(trimmed, 1, order) }) { result ->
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
                binding.resultCount.text = getString(R.string.search_result_total, total)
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
        Async.run({ ApiClient.search(query, nextPage, order) }) { result ->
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
                    binding.resultCount.text = getString(R.string.search_result_total, total)
                }
            }
        }
    }

    private fun openDetail(id: String) {
        startActivity(Intent(this, DetailActivity::class.java).putExtra(DetailActivity.EXTRA_ID, id))
    }

    companion object {
        const val EXTRA_QUERY = "search_query"
    }
}
