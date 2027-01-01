package com.jmcomic3.legacy.ui.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.jmcomic3.legacy.App
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.compat.ImageLoader
import com.jmcomic3.legacy.core.Prefs
import com.jmcomic3.legacy.core.Session
import com.jmcomic3.legacy.databinding.ItemComicCarouselBinding
import com.jmcomic3.legacy.model.Comic
import com.jmcomic3.legacy.model.ReadProgress
import com.jmcomic3.legacy.ui.ComicActions
import com.jmcomic3.legacy.ui.dp

data class CarouselItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val coverUrl: String,
    val liked: Boolean = false,
    val favorite: Boolean = false,
    val updateAt: Long = 0L
) {
    companion object {
        fun fromComic(comic: Comic): CarouselItem = CarouselItem(
            id = comic.id,
            title = comic.name,
            subtitle = comic.author,
            coverUrl = Session.coverUrl(comic),
            liked = comic.liked,
            favorite = comic.favorite,
            updateAt = comic.updateAt
        )

        fun fromProgress(progress: ReadProgress): CarouselItem = CarouselItem(
            id = progress.albumId,
            title = progress.albumName.ifEmpty { "JM${progress.albumId}" },
            subtitle = progress.chapterName.ifEmpty {
                App.instance.getString(R.string.reader_page_short, progress.page)
            },
            coverUrl = progress.coverUrl
        )
    }
}

class CarouselAdapter(
    private val onClick: (CarouselItem) -> Unit
) : RecyclerView.Adapter<CarouselAdapter.Holder>() {

    private val items = ArrayList<CarouselItem>()
    private val likedIds = Prefs.likedIds().toMutableSet()
    private val favoriteIds = HashSet<String>()

    fun submit(list: List<CarouselItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemComicCarouselBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        val binding = holder.binding
        val context = binding.root.context
        ComicActions.bindCarouselTile(
            binding, item, likedIds, favoriteIds,
            onClick = { onClick(item) },
            onLike = {
                ComicActions.like(context, Comic(item.id, item.title, item.subtitle)) { ok ->
                    if (ok) {
                        likedIds.add(item.id)
                        notifyItemChanged(position)
                    }
                }
            },
            onFavorite = {
                ComicActions.favorite(context, Comic(item.id, item.title, item.subtitle)) { ok ->
                    if (ok) {
                        if (favoriteIds.contains(item.id)) favoriteIds.remove(item.id) else favoriteIds.add(item.id)
                        notifyItemChanged(position)
                    }
                }
            }
        )
        ImageLoader.get(context).loadCover(binding.cover, item.coverUrl, context.dp(154), context.dp(205))
    }

    override fun getItemCount(): Int = items.size

    class Holder(val binding: ItemComicCarouselBinding) : RecyclerView.ViewHolder(binding.root)
}
