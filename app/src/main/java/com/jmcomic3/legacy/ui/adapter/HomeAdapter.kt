package com.jmcomic3.legacy.ui.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.jmcomic3.legacy.App
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.compat.ImageLoader
import com.jmcomic3.legacy.core.Session
import com.jmcomic3.legacy.databinding.ItemComicGridBinding
import com.jmcomic3.legacy.databinding.ItemHomeFooterBinding
import com.jmcomic3.legacy.databinding.ItemHomeHeaderBinding
import com.jmcomic3.legacy.databinding.ItemHomeSectionBinding
import com.jmcomic3.legacy.core.Prefs
import com.jmcomic3.legacy.model.Comic
import com.jmcomic3.legacy.model.PromoteGroup
import com.jmcomic3.legacy.ui.ComicActions
import com.jmcomic3.legacy.ui.dp
import com.jmcomic3.legacy.ui.gone
import com.jmcomic3.legacy.ui.visible

class HomeAdapter(
    private val onComicClick: (Comic) -> Unit,
    private val onCarouselClick: (CarouselItem) -> Unit,
    private val onSectionMore: (PromoteGroup) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private sealed class Row {
        class Section(val group: PromoteGroup) : Row()
        class Header(val title: String) : Row()
        class ComicRow(val comic: Comic) : Row()
        class Footer(val loading: Boolean, val hasMore: Boolean) : Row()
    }

    private val rows = ArrayList<Row>()
    private val sections = ArrayList<PromoteGroup>()
    private val latest = ArrayList<Comic>()
    private val likedIds = Prefs.likedIds().toMutableSet()
    private val favoriteIds = HashSet<String>()
    private var loadingMore = false
    private var hasMore = true

    fun setSections(list: List<PromoteGroup>) {
        sections.clear()
        sections.addAll(list)
        rebuild()
    }

    fun setLatest(list: List<Comic>, more: Boolean) {
        latest.clear()
        latest.addAll(list)
        hasMore = more
        rebuild()
    }

    fun appendLatest(list: List<Comic>, more: Boolean) {
        latest.addAll(list)
        hasMore = more
        rebuild()
    }

    fun setLoadingMore(loading: Boolean) {
        if (loadingMore == loading) return
        loadingMore = loading
        rebuild()
    }

    fun latestCount(): Int = latest.size

    fun isFullSpan(position: Int): Boolean = rows.getOrNull(position) !is Row.ComicRow

    private fun rebuild() {
        rows.clear()
        for (group in sections) rows.add(Row.Section(group))
        if (latest.isNotEmpty()) {
            rows.add(Row.Header(App.instance.getString(R.string.home_latest)))
            for (comic in latest) rows.add(Row.ComicRow(comic))
            rows.add(Row.Footer(loadingMore, hasMore))
        }
        notifyDataSetChanged()
    }

    override fun getItemViewType(position: Int): Int = when (rows[position]) {
        is Row.Section -> TYPE_SECTION
        is Row.Header -> TYPE_HEADER
        is Row.ComicRow -> TYPE_COMIC
        is Row.Footer -> TYPE_FOOTER
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_SECTION -> SectionHolder(ItemHomeSectionBinding.inflate(inflater, parent, false))
            TYPE_HEADER -> HeaderHolder(ItemHomeHeaderBinding.inflate(inflater, parent, false))
            TYPE_COMIC -> ComicHolder(ItemComicGridBinding.inflate(inflater, parent, false))
            else -> FooterHolder(ItemHomeFooterBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is Row.Section -> (holder as SectionHolder).bind(row.group)
            is Row.Header -> (holder as HeaderHolder).binding.headerTitle.text = row.title
            is Row.ComicRow -> (holder as ComicHolder).bind(row.comic)
            is Row.Footer -> (holder as FooterHolder).bind(row.loading, row.hasMore)
        }
    }

    override fun getItemCount(): Int = rows.size

    inner class SectionHolder(val binding: ItemHomeSectionBinding) : RecyclerView.ViewHolder(binding.root) {
        private val adapter = CarouselAdapter { onCarouselClick(it) }

        init {
            binding.sectionList.layoutManager =
                LinearLayoutManager(binding.root.context, LinearLayoutManager.HORIZONTAL, false)
            binding.sectionList.adapter = adapter
        }

        fun bind(group: PromoteGroup) {
            binding.sectionTitle.text = group.title
            binding.sectionMore.setOnClickListener { onSectionMore(group) }
            adapter.submit(group.content.map { CarouselItem.fromComic(it) })
        }
    }

    class HeaderHolder(val binding: ItemHomeHeaderBinding) : RecyclerView.ViewHolder(binding.root)

    inner class ComicHolder(val binding: ItemComicGridBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(comic: Comic) {
            val context = binding.root.context
            ComicActions.bindGridTile(
                binding = binding,
                comic = comic,
                likedIds = likedIds,
                favoriteIds = favoriteIds,
                onClick = { onComicClick(comic) },
                onLike = {
                    ComicActions.like(context, comic) { ok ->
                        if (ok) {
                            likedIds.add(comic.id)
                            notifyItemChanged(bindingAdapterPosition)
                        }
                    }
                },
                onFavorite = {
                    ComicActions.favorite(context, comic) { ok ->
                        if (ok) {
                            if (favoriteIds.contains(comic.id)) favoriteIds.remove(comic.id) else favoriteIds.add(comic.id)
                            notifyItemChanged(bindingAdapterPosition)
                        }
                    }
                }
            )
            ImageLoader.get(context).loadCover(binding.cover, Session.coverUrl(comic), context.dp(160), context.dp(213))
        }
    }

    class FooterHolder(val binding: ItemHomeFooterBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(loading: Boolean, hasMore: Boolean) {
            if (loading) {
                binding.footerProgress.visible()
                binding.footerText.setText(R.string.common_loading)
            } else {
                binding.footerProgress.gone()
                binding.footerText.setText(if (hasMore) R.string.home_pull_refresh else R.string.common_no_more)
            }
        }
    }

    companion object {
        private const val TYPE_SECTION = 0
        private const val TYPE_HEADER = 1
        private const val TYPE_COMIC = 2
        private const val TYPE_FOOTER = 3
    }
}
