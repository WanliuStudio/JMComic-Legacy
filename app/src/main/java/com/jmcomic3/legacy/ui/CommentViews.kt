package com.jmcomic3.legacy.ui

import android.content.Context
import android.view.View
import com.jmcomic3.legacy.compat.HtmlCompat
import com.jmcomic3.legacy.compat.ImageLoader
import com.jmcomic3.legacy.core.Session
import com.jmcomic3.legacy.databinding.ItemCommentBinding
import com.jmcomic3.legacy.model.CommentItem

object CommentViews {
    fun bind(
        binding: ItemCommentBinding,
        item: CommentItem,
        onReply: ((CommentItem) -> Unit)? = null
    ) {
        val context: Context = binding.root.context
        binding.userName.text = item.nickname.ifEmpty { item.username }
        binding.userMeta.text = listOf(item.levelName, item.addTime)
            .filter { it.isNotEmpty() }
            .joinToString(" · ")
        binding.aidText.text = if (item.aid.isNotEmpty()) "JM${item.aid}" else ""
        binding.content.text = HtmlCompat.fromHtml(item.contentHtml)
        binding.reply.visibility = if (onReply == null) View.GONE else View.VISIBLE
        binding.reply.setOnClickListener { onReply?.invoke(item) }

        val photo = item.photo
        if (!photo.isNullOrEmpty() && !photo.contains("nopic")) {
            val url = Session.avatarUrl(photo)
            if (url.isNotEmpty()) {
                ImageLoader.get(context).loadCover(binding.avatar, url, context.dp(36), context.dp(36))
                return
            }
        }
        binding.avatar.setImageDrawable(null)
    }
}
