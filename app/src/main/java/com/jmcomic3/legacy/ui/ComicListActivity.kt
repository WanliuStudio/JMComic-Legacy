package com.jmcomic3.legacy.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.core.ApiClient
import com.jmcomic3.legacy.core.Async
import com.jmcomic3.legacy.databinding.ActivityComicListBinding
import com.jmcomic3.legacy.model.Comic
import com.jmcomic3.legacy.ui.adapter.ComicGridAdapter

class ComicListActivity : BaseActivity() {

    private lateinit var binding: ActivityComicListBinding
    private lateinit var adapter: ComicGridAdapter
    private val items = ArrayList<Comic>()
    private var listId = ""
    private var page = 0
    private var total = 0
    private var hasMore = true
    private var loadingMore = false
    private var started = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityComicListBinding.inflate(layoutInflater)
        setContentView(binding.root)
        listId = intent.getStringExtra(EXTRA_ID) ?: ""
        binding.toolbarTitle.text = intent.getStringExtra(EXTRA_TITLE) ?: getString(R.string.common_more)
        binding.btnBack.setOnClickListener { finish() }

        adapter = ComicGridAdapter(onClick = {
            startActivity(Intent(this, DetailActivity::class.java).putExtra(DetailActivity.EXTRA_ID, it.id))
        })
        binding.recycler.layoutManager = GridLayoutManager(this, 3)
        binding.recycler.adapter = adapter
        binding.recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy > 0 && !recyclerView.canScrollVertically(1)) loadMore()
            }
        })
        binding.swipeRefresh.setColorSchemeColors(ContextCompat.getColor(this, R.color.brand_orange))
        binding.swipeRefresh.setOnRefreshListener { load(true) }
        if (!started) {
            started = true
            load(true)
        }
    }

    private fun load(reset: Boolean) {
        if (!reset && (loadingMore || !hasMore)) return
        val targetPage = if (reset) 0 else page + 1
        loadingMore = true
        if (reset && items.isEmpty()) {
            binding.stateView.showLoading(getString(R.string.common_loading))
        }
        val id = listId
        Async.run({ ApiClient.promoteList(id, targetPage) }) { result ->
            loadingMore = false
            binding.swipeRefresh.isRefreshing = false
            result.onSuccess { pageResult ->
                if (reset) {
                    items.clear()
                    page = 0
                } else {
                    page = targetPage
                }
                items.addAll(pageResult.list)
                total = pageResult.total
                hasMore = pageResult.list.isNotEmpty() && items.size < total
                adapter.submit(items)
                if (items.isEmpty()) {
                    binding.stateView.showEmpty(getString(R.string.common_empty))
                } else {
                    binding.stateView.hide()
                }
            }.onFailure { error ->
                if (items.isEmpty()) {
                    binding.stateView.showError(error.userMessage(this), getString(R.string.common_retry)) {
                        load(true)
                    }
                } else {
                    toast(error.userMessage(this))
                }
            }
        }
    }

    private fun loadMore() {
        if (loadingMore || !hasMore || items.isEmpty()) return
        load(false)
    }

    companion object {
        private const val EXTRA_ID = "promote_id"
        private const val EXTRA_TITLE = "promote_title"

        fun start(context: Context, id: String, title: String) {
            context.startActivity(
                Intent(context, ComicListActivity::class.java)
                    .putExtra(EXTRA_ID, id)
                    .putExtra(EXTRA_TITLE, title)
            )
        }
    }
}
