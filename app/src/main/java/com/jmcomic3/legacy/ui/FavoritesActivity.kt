package com.jmcomic3.legacy.ui

import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.core.ApiClient
import com.jmcomic3.legacy.core.Async
import com.jmcomic3.legacy.core.Session
import com.jmcomic3.legacy.databinding.ActivityFavoritesBinding
import com.jmcomic3.legacy.model.Comic
import com.jmcomic3.legacy.model.FavoriteFolder
import com.jmcomic3.legacy.ui.adapter.ComicGridAdapter
import com.jmcomic3.legacy.ui.widget.makeChip
import com.jmcomic3.legacy.ui.widget.setVisible

class FavoritesActivity : BaseActivity() {

    private lateinit var binding: ActivityFavoritesBinding
    private lateinit var adapter: ComicGridAdapter
    private val items = ArrayList<Comic>()
    private val folders = ArrayList<FavoriteFolder>()
    private var selectedFolder = ""
    private var page = 1
    private var total = 0
    private var count = 0
    private var hasMore = true
    private var loadingMore = false
    private var loading = false
    private var loadedOnce = false
    private var showingLoginPrompt = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityFavoritesBinding.inflate(layoutInflater)
        setContentView(binding.root)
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
        showLoginPromptIfNeeded()
    }

    override fun onResume() {
        super.onResume()
        if (Session.isLoggedIn) {
            if (!loadedOnce || showingLoginPrompt) {
                load(true)
            }
        } else {
            showLoginPromptIfNeeded()
        }
    }

    private fun showLoginPromptIfNeeded() {
        if (Session.isLoggedIn) return
        showingLoginPrompt = true
        binding.stateView.showError(
            getString(R.string.favorites_need_login),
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
        if (!reset && (loadingMore || !hasMore)) return
        loading = true
        val targetPage = if (reset) 1 else page + 1
        if (reset && items.isEmpty()) {
            binding.stateView.showLoading(getString(R.string.common_loading))
        }
        val folder = selectedFolder
        Async.run({ ApiClient.favorites(targetPage, folder, "mr") }) { result ->
            loading = false
            binding.swipeRefresh.isRefreshing = false
            result.onSuccess { data ->
                if (reset) {
                    items.clear()
                    page = 1
                    folders.clear()
                    folders.addAll(data.folders)
                    buildFolderRow()
                } else {
                    page = targetPage
                }
                items.addAll(data.list)
                total = data.total
                count = data.count
                hasMore = data.list.isNotEmpty() && items.size < total
                adapter.submit(items)
                binding.tvCount.text = getString(R.string.favorites_count, total, count)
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

    private fun buildFolderRow() {
        binding.folderRow.removeAllViews()
        val allChip = makeChip(getString(R.string.favorites_all), selectedFolder.isEmpty()) {
            if (selectedFolder.isNotEmpty()) {
                selectedFolder = ""
                buildFolderRow()
                load(true)
            }
        }
        val allParams = ViewGroup.MarginLayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        allParams.rightMargin = dp(8)
        binding.folderRow.addView(allChip, allParams)
        for (folder in folders) {
            val chip = makeChip(folder.name, selectedFolder == folder.fid) {
                if (selectedFolder != folder.fid) {
                    selectedFolder = folder.fid
                    buildFolderRow()
                    load(true)
                }
            }
            val params = ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.rightMargin = dp(8)
            binding.folderRow.addView(chip, params)
        }
        binding.folderRow.setVisible(true)
    }

    private fun loadMore() {
        if (!hasMore || loadingMore || items.isEmpty()) return
        load(false)
    }
}
