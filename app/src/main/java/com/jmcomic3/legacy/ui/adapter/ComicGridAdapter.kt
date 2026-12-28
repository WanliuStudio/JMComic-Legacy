package com.jmcomic3.legacy.ui.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.jmcomic3.legacy.compat.ImageLoader
import com.jmcomic3.legacy.core.Prefs
import com.jmcomic3.legacy.core.Session
import com.jmcomic3.legacy.databinding.ItemComicGridBinding
import com.jmcomic3.legacy.model.Comic
import com.jmcomic3.legacy.ui.ComicActions
import com.jmcomic3.legacy.ui.dp
import com.jmcomic3.legacy.ui.gone

class ComicGridAdapter(
    private val onClick: (Comic) -> Unit,
    private val onLongClick: ((Comic) -> Unit)? = null,
    private val showBadge: Boolean = true
) : RecyclerView.Adapter<ComicGridAdapter.Holder>() {

    private val items = ArrayList<Comic>()
    private val likedIds = Prefs.likedIds().toMutableSet()
    private val favoriteIds = HashSet<String>()

    fun submit(list: List<Comic>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    fun append(list: List<Comic>) {
        if (list.isEmpty()) return
        val start = items.size
        items.addAll(list)
        notifyItemRangeInserted(start, list.size)
    }

    fun clear() {
        items.clear()
        notifyDataSetChanged()
    }

    fun size(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemComicGridBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val comic = items[position]
        val binding = holder.binding
        val context = binding.root.context
        ComicActions.bindGridTile(
            binding = binding,
            comic = comic,
            likedIds = likedIds,
            favoriteIds = favoriteIds,
            onClick = { onClick(comic) },
            onLike = {
                ComicActions.like(context, comic) { ok ->
                    if (ok) {
                        likedIds.add(comic.id)
                        notifyItemChanged(position)
                    }
                }
            },
            onFavorite = {
                ComicActions.favorite(context, comic) { ok ->
                    if (ok) {
                        if (favoriteIds.contains(comic.id)) favoriteIds.remove(comic.id) else favoriteIds.add(comic.id)
                        notifyItemChanged(position)
                    }
                }
            }
        )
        if (!showBadge) binding.badge.gone()
        binding.root.setOnLongClickListener {
            if (onLongClick != null) {
                onLongClick(comic)
                true
            } else {
                false
            }
        }
        ImageLoader.get(context).loadCover(binding.cover, Session.coverUrl(comic), context.dp(160), context.dp(213))
    }

    override fun getItemCount(): Int = items.size

    class Holder(val binding: ItemComicGridBinding) : RecyclerView.ViewHolder(binding.root)
}
