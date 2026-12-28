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
import com.jmcomic3.legacy.databinding.FragmentHomeBinding
import com.jmcomic3.legacy.model.Comic
import com.jmcomic3.legacy.ui.adapter.HomeAdapter

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding: FragmentHomeBinding get() = _binding!!
    private lateinit var adapter: HomeAdapter
    private val latest = ArrayList<Comic>()
    private var page = 0
    private var loadingMore = false
    private var hasMore = true
    private var started = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        adapter = HomeAdapter(
            onComicClick = { openDetail(it.id) },
            onCarouselClick = { openDetail(it.id) },
            onSectionMore = { group -> ComicListActivity.start(requireContext(), group.id, group.title) }
        )
        val layoutManager = GridLayoutManager(requireContext(), 3)
        layoutManager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int = if (adapter.isFullSpan(position)) 3 else 1
        }
        binding.recycler.layoutManager = layoutManager
        binding.recycler.adapter = adapter
        binding.recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy > 0 && !recyclerView.canScrollVertically(1)) {
                    loadMoreLatest()
                }
            }
        })
        binding.swipeRefresh.setColorSchemeColors(ContextCompat.getColor(requireContext(), R.color.brand_orange))
        binding.swipeRefresh.setOnRefreshListener { refreshAll() }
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
            loadInitial()
        }
    }

    private fun loadInitial() {
        binding.stateView.showLoading(getString(R.string.common_loading))
        Async.run({
            val groups = ApiClient.promote()
            val firstPage = ApiClient.latest(0)
            Pair(groups, firstPage)
        }) { result ->
            val b = _binding ?: return@run
            b.stateView.hide()
            result.onSuccess { (groups, firstPage) ->
                val usable = groups.filter {
                    it.content.isNotEmpty() && (it.type == "promote" || it.type == "category_id" || it.type == "not_in_category_id")
                }
                adapter.setSections(usable)
                latest.clear()
                latest.addAll(firstPage)
                page = 0
                hasMore = firstPage.size >= PAGE_SIZE
                adapter.setLatest(latest, hasMore)
                if (usable.isEmpty() && firstPage.isEmpty()) {
                    b.stateView.showEmpty(getString(R.string.home_empty_promote))
                }
            }.onFailure { error ->
                b.stateView.showError(error.userMessage(requireContext()), getString(R.string.common_retry)) {
                    loadInitial()
                }
            }
        }
    }

    private fun refreshAll() {
        Async.run({
            val groups = ApiClient.promote()
            val firstPage = ApiClient.latest(0)
            Pair(groups, firstPage)
        }) { result ->
            val b = _binding ?: return@run
            b.swipeRefresh.isRefreshing = false
            result.onSuccess { (groups, firstPage) ->
                val usable = groups.filter {
                    it.content.isNotEmpty() && (it.type == "promote" || it.type == "category_id" || it.type == "not_in_category_id")
                }
                adapter.setSections(usable)
                latest.clear()
                latest.addAll(firstPage)
                page = 0
                hasMore = firstPage.size >= PAGE_SIZE
                adapter.setLatest(latest, hasMore)
                b.stateView.hide()
            }.onFailure { error ->
                requireContext().toast(error.userMessage(requireContext()))
            }
        }
    }

    private fun loadMoreLatest() {
        if (loadingMore || !hasMore || latest.isEmpty()) return
        loadingMore = true
        adapter.setLoadingMore(true)
        val nextPage = page + 1
        Async.run({ ApiClient.latest(nextPage) }) { result ->
            loadingMore = false
            val b = _binding ?: return@run
            result.onSuccess { list ->
                if (list.isEmpty()) {
                    hasMore = false
                } else {
                    page = nextPage
                    latest.addAll(list)
                    hasMore = list.size >= PAGE_SIZE
                }
                adapter.appendLatest(list, hasMore)
                adapter.setLoadingMore(false)
            }.onFailure {
                adapter.setLoadingMore(false)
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
