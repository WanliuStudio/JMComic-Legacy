package com.jmcomic3.legacy.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.core.ApiClient
import com.jmcomic3.legacy.core.Async
import com.jmcomic3.legacy.databinding.FragmentCategoriesBinding
import com.jmcomic3.legacy.model.Category
import com.jmcomic3.legacy.model.CategoryData
import com.jmcomic3.legacy.model.Comic
import com.jmcomic3.legacy.ui.adapter.ComicGridAdapter
import com.jmcomic3.legacy.ui.widget.makeChip

class CategoriesFragment : Fragment() {

    private var _binding: FragmentCategoriesBinding? = null
    private val binding: FragmentCategoriesBinding get() = _binding!!
    private lateinit var adapter: ComicGridAdapter
    private val items = ArrayList<Comic>()
    private var categoryData: CategoryData? = null
    private var hotTags: List<String> = emptyList()
    private var selectedCategory: Category? = null
    private var selectedSub: String = ""
    private var selectedSort: String = ""
    private var page = 1
    private var total = 0
    private var hasMore = true
    private var loadingMore = false
    private var started = false

    private val sortOptions = listOf(
        "" to R.string.cat_sort_latest,
        "tf" to R.string.cat_sort_hearts,
        "mv" to R.string.cat_sort_total,
        "mv_m" to R.string.cat_sort_month,
        "mp_w" to R.string.cat_sort_week
    )

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentCategoriesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        adapter = ComicGridAdapter(onClick = { openDetail(it.id) })
        binding.recycler.layoutManager = GridLayoutManager(requireContext(), 3)
        binding.recycler.adapter = adapter
        binding.recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy > 0 && !recyclerView.canScrollVertically(1)) loadMore()
            }
        })
        binding.swipeRefresh.setColorSchemeColors(ContextCompat.getColor(requireContext(), R.color.brand_orange))
        binding.swipeRefresh.setOnRefreshListener { loadList() }
        binding.btnSearch.setOnClickListener {
            startActivity(Intent(requireContext(), SearchActivity::class.java))
        }
        binding.btnShunt.setOnClickListener {
            startActivity(Intent(requireContext(), SettingsActivity::class.java))
        }
        binding.btnWeek.setOnClickListener {
            (activity as? MainActivity)?.selectTab(2)
        }
        if (!started) {
            started = true
            loadHeader()
        }
    }

    private fun loadHeader() {
        binding.stateView.showLoading(getString(R.string.common_loading))
        Async.run({
            val categories = ApiClient.categories()
            val tags = ApiClient.hotTags()
            Pair(categories, tags)
        }) { result ->
            val b = _binding ?: return@run
            result.onSuccess { (categories, tags) ->
                categoryData = categories
                hotTags = tags
                if (selectedCategory == null) {
                    selectedCategory = categories.categories.firstOrNull()
                }
                buildCategoryRow()
                buildSortRow()
                buildSubRow()
                buildHotTags()
                loadList()
            }.onFailure { error ->
                b.stateView.showError(error.userMessage(requireContext()), getString(R.string.common_retry)) {
                    loadHeader()
                }
            }
        }
    }

    private fun buildCategoryRow() {
        val b = _binding ?: return
        b.catRow.removeAllViews()
        val categories = categoryData?.categories ?: return
        val context = requireContext()
        for (category in categories) {
            val selected = category.slug == selectedCategory?.slug && category.id == selectedCategory?.id
            val chip = context.makeChip(category.name, selected) {
                if (selectedCategory?.id != category.id) {
                    selectedCategory = category
                    selectedSub = ""
                    buildCategoryRow()
                    buildSubRow()
                    loadList()
                }
            }
            val params = ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.rightMargin = context.dp(8)
            b.catRow.addView(chip, params)
        }
    }

    private fun buildSortRow() {
        val b = _binding ?: return
        b.sortRow.removeAllViews()
        val context = requireContext()
        for ((key, labelRes) in sortOptions) {
            val chip = context.makeChip(context.getString(labelRes), key == selectedSort) {
                if (selectedSort != key) {
                    selectedSort = key
                    buildSortRow()
                    loadList()
                }
            }
            val params = ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.rightMargin = context.dp(8)
            b.sortRow.addView(chip, params)
        }
    }

    private fun buildSubRow() {
        val b = _binding ?: return
        val subs = selectedCategory?.subs ?: emptyList()
        b.subRow.removeAllViews()
        if (subs.isEmpty()) {
            b.subScroll.gone()
            return
        }
        b.subScroll.visible()
        val context = requireContext()
        val allChip = context.makeChip(context.getString(R.string.cat_all), selectedSub.isEmpty()) {
            if (selectedSub.isNotEmpty()) {
                selectedSub = ""
                buildSubRow()
                loadList()
            }
        }
        val allParams = ViewGroup.MarginLayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        allParams.rightMargin = context.dp(8)
        b.subRow.addView(allChip, allParams)
        for (sub in subs) {
            val chip = context.makeChip(sub.name, selectedSub == sub.slug) {
                if (selectedSub != sub.slug) {
                    selectedSub = sub.slug
                    buildSubRow()
                    loadList()
                }
            }
            val params = ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.rightMargin = context.dp(8)
            b.subRow.addView(chip, params)
        }
    }

    private fun buildHotTags() {
        val b = _binding ?: return
        b.hotTagRow.removeAllViews()
        val context = requireContext()
        if (hotTags.isEmpty()) {
            val empty = context.makeChip(context.getString(R.string.cat_empty_tags), false, null)
            b.hotTagRow.addView(empty)
            return
        }
        for (tag in hotTags.take(12)) {
            val chip = context.makeChip(tag, false) {
                startActivity(
                    Intent(context, SearchActivity::class.java)
                        .putExtra(SearchActivity.EXTRA_QUERY, tag)
                )
            }
            val params = ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.rightMargin = context.dp(8)
            b.hotTagRow.addView(chip, params)
        }
    }

    private fun categoryParam(): String {
        val slug = selectedCategory?.slug ?: ""
        return if (selectedSub.isEmpty()) slug else "${slug}_$selectedSub"
    }

    private fun loadList() {
        val b = _binding ?: return
        page = 1
        hasMore = true
        loadingMore = false
        if (items.isEmpty()) {
            b.stateView.showLoading(getString(R.string.common_loading))
        }
        val category = categoryParam()
        val sort = selectedSort
        Async.run({ ApiClient.categoryFilter(1, sort, category) }) { result ->
            val bind = _binding ?: return@run
            bind.swipeRefresh.isRefreshing = false
            bind.stateView.hide()
            result.onSuccess { pageResult ->
                items.clear()
                items.addAll(pageResult.list)
                total = pageResult.total
                hasMore = pageResult.list.size >= PAGE_SIZE && items.size < total
                adapter.submit(items)
                if (items.isEmpty()) {
                    bind.stateView.showEmpty(getString(R.string.common_empty))
                }
            }.onFailure { error ->
                if (items.isEmpty()) {
                    bind.stateView.showError(error.userMessage(requireContext()), getString(R.string.common_retry)) {
                        loadList()
                    }
                } else {
                    requireContext().toast(error.userMessage(requireContext()))
                }
            }
        }
    }

    private fun loadMore() {
        if (loadingMore || !hasMore || items.isEmpty()) return
        loadingMore = true
        val nextPage = page + 1
        val category = categoryParam()
        val sort = selectedSort
        Async.run({ ApiClient.categoryFilter(nextPage, sort, category) }) { result ->
            loadingMore = false
            val bind = _binding ?: return@run
            result.onSuccess { pageResult ->
                if (pageResult.list.isEmpty()) {
                    hasMore = false
                } else {
                    page = nextPage
                    items.addAll(pageResult.list)
                    hasMore = pageResult.list.size >= PAGE_SIZE && items.size < total
                    adapter.append(pageResult.list)
                }
            }
        }
    }

    private fun openDetail(id: String) {
        val context = context ?: return
        startActivity(Intent(context, DetailActivity::class.java).putExtra(DetailActivity.EXTRA_ID, id))
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val PAGE_SIZE = 30
    }
}
