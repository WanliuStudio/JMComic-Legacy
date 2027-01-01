package com.jmcomic3.legacy.ui

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.core.ApiClient
import com.jmcomic3.legacy.core.Async
import com.jmcomic3.legacy.core.Session
import com.jmcomic3.legacy.databinding.ActivityHistoryBinding
import com.jmcomic3.legacy.model.Comic
import com.jmcomic3.legacy.ui.adapter.ComicGridAdapter

class HistoryActivity : BaseActivity() {

    private lateinit var binding: ActivityHistoryBinding
    private lateinit var adapter: ComicGridAdapter
    private val items = ArrayList<Comic>()
    private var page = 1
    private var total = 0
    private var hasMore = true
    private var loading = false
    private var loadedOnce = false
    private var showingLoginPrompt = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHistoryBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.btnBack.setOnClickListener { finish() }
        adapter = ComicGridAdapter(
            onClick = {
                startActivity(Intent(this, DetailActivity::class.java).putExtra(DetailActivity.EXTRA_ID, it.id))
            },
            onLongClick = { comic -> confirmDelete(comic) }
        )
        binding.recycler.layoutManager = GridLayoutManager(this, 3)
        binding.recycler.adapter = adapter
        binding.recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy > 0 && !recyclerView.canScrollVertically(1)) load(false)
            }
        })
        binding.swipeRefresh.setColorSchemeColors(ContextCompat.getColor(this, R.color.brand_orange))
        binding.swipeRefresh.setOnRefreshListener { load(true) }
        showLoginPromptIfNeeded()
    }

    override fun onResume() {
        super.onResume()
        if (Session.isLoggedIn) {
            if (!loadedOnce || showingLoginPrompt) load(true)
        } else {
            showLoginPromptIfNeeded()
        }
    }

    private fun showLoginPromptIfNeeded() {
        if (Session.isLoggedIn) return
        showingLoginPrompt = true
        binding.stateView.showError(
            getString(R.string.history_need_login),
            getString(R.string.mine_login_register)
        ) {
            startActivity(Intent(this, LoginActivity::class.java))
        }
    }

    private fun load(reset: Boolean) {
        if (!Session.isLoggedIn) {
            showLoginPromptIfNeeded()
            return
        }
        if (loading) return
        if (!reset && (items.isEmpty() || !hasMore)) return
        loading = true
        val targetPage = if (reset) 1 else page + 1
        if (reset && items.isEmpty()) {
            binding.stateView.showLoading(getString(R.string.common_loading))
        }
        Async.run({ ApiClient.watchList(targetPage) }) { result ->
            loading = false
            binding.swipeRefresh.isRefreshing = false
            result.onSuccess { pageResult ->
                if (reset) {
                    items.clear()
                    page = 1
                } else {
                    page = targetPage
                }
                items.addAll(pageResult.list)
                total = pageResult.total
                hasMore = pageResult.list.isNotEmpty() && items.size < total
                adapter.submit(items)
                loadedOnce = true
                showingLoginPrompt = false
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

    private fun confirmDelete(comic: Comic) {
        AlertDialog.Builder(this)
            .setMessage(R.string.history_delete_confirm)
            .setPositiveButton(R.string.common_confirm) { _, _ ->
                Async.run({ ApiClient.deleteWatch(comic.id) }) { result ->
                    result.onSuccess { action ->
                        toast(action.msg.ifEmpty { getString(R.string.history_deleted) })
                        load(true)
                    }.onFailure { error ->
                        toast(error.userMessage(this))
                    }
                }
            }
            .setNegativeButton(R.string.common_cancel, null)
            .show()
    }
}
