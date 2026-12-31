package com.jmcomic3.legacy.ui

import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.core.ApiClient
import com.jmcomic3.legacy.core.Async
import com.jmcomic3.legacy.core.Prefs
import com.jmcomic3.legacy.core.Session
import com.jmcomic3.legacy.databinding.ItemComicCarouselBinding
import com.jmcomic3.legacy.databinding.ItemComicGridBinding
import com.jmcomic3.legacy.model.Comic
import com.jmcomic3.legacy.ui.adapter.CarouselItem
import com.jmcomic3.legacy.ui.widget.setVisible

/** Shared like/favorite actions and cover decoration for comic tiles. */
object ComicActions {

    fun like(context: Context, comic: Comic, onResult: (Boolean) -> Unit) {
        if (Prefs.likedIds().contains(comic.id) || comic.liked) {
            context.toast(R.string.detail_liked)
            onResult(true)
            return
        }
        Async.run({ ApiClient.like(comic.id) }) { result ->
            result.onSuccess { action ->
                Prefs.addLikedId(comic.id)
                context.toast(action.msg.ifEmpty { context.getString(R.string.detail_liked) })
                onResult(true)
            }.onFailure { error ->
                context.toast(error.userMessage(context))
                onResult(false)
            }
        }
    }

    fun favorite(context: Context, comic: Comic, onResult: (Boolean) -> Unit) {
        if (context is android.app.Activity) {
            FavoriteFlow.toggle(context, comic.id, emptyList()) { onResult(it) }
            return
        }
        if (!Session.isLoggedIn) {
            context.toast(R.string.toast_need_login)
            context.startActivity(Intent(context, LoginActivity::class.java))
            onResult(false)
            return
        }
        Async.run({ ApiClient.addFavorite(comic.id) }) { result ->
            result.onSuccess { toggle ->
                if (toggle.status == "ok") {
                    val isFavorite = toggle.type == "add" || toggle.type == "edit" || toggle.type == "move"
                    context.toast(
                        toggle.msg.ifEmpty {
                            context.getString(
                                if (isFavorite) R.string.detail_favorite_added
                                else R.string.detail_favorite_removed
                            )
                        }
                    )
                    onResult(isFavorite)
                } else {
                    context.toast(toggle.msg.ifEmpty { context.getString(R.string.toast_network_fail) })
                    onResult(false)
                }
            }.onFailure { error ->
                context.toast(error.userMessage(context))
                onResult(false)
            }
        }
    }

    fun isRecentUpdate(updateAt: Long): Boolean {
        if (updateAt <= 0L) return false
        val now = System.currentTimeMillis() / 1000L
        return now - updateAt <= 3L * 24L * 3600L
    }

    fun bindGridTile(
        binding: ItemComicGridBinding,
        comic: Comic,
        likedIds: Set<String>,
        favoriteIds: Set<String>,
        onClick: () -> Unit,
        onLike: () -> Unit,
        onFavorite: () -> Unit
    ) {
        binding.name.text = comic.name
        binding.author.text = comic.author
        val category = comic.categorySub?.takeIf { it.isNotEmpty() } ?: comic.category
        binding.badge.setVisible(!category.isNullOrEmpty())
        binding.badge.text = category.orEmpty()
        binding.updateBadge.setVisible(isRecentUpdate(comic.updateAt))
        applyButtonTints(
            binding.btnLike,
            binding.btnFavorite,
            comic.liked || likedIds.contains(comic.id),
            comic.favorite || favoriteIds.contains(comic.id),
            binding.root.context
        )
        binding.root.setOnClickListener { onClick() }
        binding.btnLike.setOnClickListener { onLike() }
        binding.btnFavorite.setOnClickListener { onFavorite() }
    }

    fun bindCarouselTile(
        binding: ItemComicCarouselBinding,
        item: CarouselItem,
        likedIds: Set<String>,
        favoriteIds: Set<String>,
        onClick: () -> Unit,
        onLike: () -> Unit,
        onFavorite: () -> Unit
    ) {
        binding.name.text = item.title
        binding.author.text = item.subtitle
        binding.updateBadge.setVisible(isRecentUpdate(item.updateAt) && item.id.isNotEmpty())
        applyButtonTints(
            binding.btnLike,
            binding.btnFavorite,
            item.liked || likedIds.contains(item.id),
            item.favorite || favoriteIds.contains(item.id),
            binding.root.context
        )
        binding.root.setOnClickListener { onClick() }
        binding.btnLike.setOnClickListener { onLike() }
        binding.btnFavorite.setOnClickListener { onFavorite() }
    }

    private fun applyButtonTints(
        like: ImageView,
        favorite: ImageView,
        liked: Boolean,
        favorited: Boolean,
        context: Context
    ) {
        like.setColorFilter(
            ContextCompat.getColor(context, if (liked) R.color.heart_red else R.color.brand_orange)
        )
        favorite.setColorFilter(
            ContextCompat.getColor(context, if (favorited) R.color.brand_orange else R.color.white)
        )
    }

    fun setUpdateBadge(badge: TextView, visible: Boolean) {
        badge.visibility = if (visible) View.VISIBLE else View.GONE
    }
}
