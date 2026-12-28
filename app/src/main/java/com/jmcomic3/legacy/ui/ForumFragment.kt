package com.jmcomic3.legacy.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.core.ApiClient
import com.jmcomic3.legacy.core.Async
import com.jmcomic3.legacy.databinding.FragmentForumBinding
import com.jmcomic3.legacy.databinding.ItemCommentBinding
import com.jmcomic3.legacy.model.CommentItem

class ForumFragment : Fragment() {

    private var _binding: FragmentForumBinding? = null
    private val binding: FragmentForumBinding get() = _binding!!
    private lateinit var adapter: ForumAdapter
    private val items = ArrayList<CommentItem>()
    private var mode = "all"
    private var page = 1
    private var hasMore = true
    private var loading = false
    private var started = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentForumBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        adapter = ForumAdapter { item ->
            if (item.aid.isNotEmpty()) {
                startActivity(Intent(requireContext(), DetailActivity::class.java).putExtra(DetailActivity.EXTRA_ID, item.aid))
            }
        }
        binding.recycler.layoutManager = LinearLayoutManager(requireContext())
        binding.recycler.adapter = adapter
        binding.recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy > 0 && !recyclerView.canScrollVertically(1)) load(false)
            }
        })
        binding.swipeRefresh.setColorSchemeColors(ContextCompat.getColor(requireContext(), R.color.brand_orange))
        binding.swipeRefresh.setOnRefreshListener { load(true) }
        binding.tabAll.setOnClickListener { selectMode("all") }
        binding.tabManhua.setOnClickListener { selectMode("manhua") }
        binding.tabChat.setOnClickListener { selectMode("chat") }
        selectMode("all")
        if (!started) {
            started = true
            load(true)
        }
    }

    private fun selectMode(newMode: String) {
        if (mode == newMode && items.isEmpty()) {
            updateTabs()
            return
        }
        mode = newMode
        updateTabs()
        if (started) load(true)
    }

    private fun updateTabs() {
        val b = _binding ?: return
        val orange = ContextCompat.getColor(requireContext(), R.color.brand_orange)
        val secondary = ContextCompat.getColor(requireContext(), R.color.text_secondary)
        val tabs = arrayOf(b.tabAll, b.tabManhua, b.tabChat)
        val modes = arrayOf("all", "manhua", "chat")
        for (i in tabs.indices) {
            val selected = modes[i] == mode
            tabs[i].setTextColor(if (selected) orange else secondary)
            tabs[i].setTypeface(null, if (selected) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        }
    }

    private fun load(reset: Boolean) {
        val b = _binding ?: return
        if (loading) return
        if (!reset && (!hasMore || items.isEmpty())) return
        loading = true
        val targetPage = if (reset) 1 else page + 1
        if (reset && items.isEmpty()) {
            b.stateView.showLoading(getString(R.string.common_loading))
        }
        val currentMode = mode
        Async.run({ ApiClient.forum("", targetPage, currentMode) }) { result ->
            loading = false
            val bind = _binding ?: return@run
            bind.swipeRefresh.isRefreshing = false
            result.onSuccess { pageResult ->
                if (reset) {
                    items.clear()
                    page = 1
                } else {
                    page = targetPage
                }
                items.addAll(pageResult.list)
                hasMore = pageResult.list.size >= PAGE_SIZE
                adapter.submit(items)
                if (items.isEmpty()) {
                    bind.stateView.showEmpty(getString(R.string.forum_empty))
                } else {
                    bind.stateView.hide()
                }
            }.onFailure { error ->
                if (items.isEmpty()) {
                    bind.stateView.showError(error.userMessage(requireContext()), getString(R.string.common_retry)) {
                        load(true)
                    }
                } else {
                    requireContext().toast(error.userMessage(requireContext()))
                }
            }
        }
    }

    private inner class ForumAdapter(
        private val onOpen: (CommentItem) -> Unit
    ) : RecyclerView.Adapter<ForumAdapter.Holder>() {
        private val list = ArrayList<CommentItem>()

        fun submit(items: List<CommentItem>) {
            list.clear()
            list.addAll(items)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val binding = ItemCommentBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return Holder(binding)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val item = list[position]
            CommentViews.bind(holder.binding, item) { onOpen(item) }
            holder.binding.root.setOnClickListener { onOpen(item) }
        }

        override fun getItemCount(): Int = list.size

        inner class Holder(val binding: ItemCommentBinding) : RecyclerView.ViewHolder(binding.root)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val PAGE_SIZE = 20
    }
}
