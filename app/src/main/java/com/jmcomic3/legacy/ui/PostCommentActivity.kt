package com.jmcomic3.legacy.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.core.ApiClient
import com.jmcomic3.legacy.core.Async
import com.jmcomic3.legacy.core.Session
import com.jmcomic3.legacy.databinding.ActivityPostCommentBinding

/**
 * 「开启新话题」发表页（图1 样式，无广告）：书号 + 多行评论 + 有剧透 + 发表。
 * 点发表后先弹本地算术验证，答对才真正调用接口发送，成功后顶部绿色通知。
 */
class PostCommentActivity : BaseActivity() {

    private lateinit var binding: ActivityPostCommentBinding
    private var spoiler = false
    private var sending = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPostCommentBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val albumId = intent.getStringExtra(EXTRA_AID).orEmpty()
        val replyCid = intent.getStringExtra(EXTRA_REPLY_CID).orEmpty()
        val prefix = intent.getStringExtra(EXTRA_PREFIX).orEmpty()

        binding.btnBack.setOnClickListener { finish() }
        binding.etBookId.setText(albumId)
        if (prefix.isNotEmpty()) {
            binding.etComment.setText(prefix)
            binding.etComment.setSelection(prefix.length)
        }
        binding.spoilerBox.setOnClickListener {
            spoiler = !spoiler
            binding.spoilerMark.visibility = if (spoiler) View.VISIBLE else View.GONE
            binding.spoilerCheck.setBackgroundResource(
                if (spoiler) R.drawable.bg_checkbox_square_checked else R.drawable.bg_checkbox_square
            )
        }
        binding.btnAddBook.setOnClickListener {
            val book = binding.etBookId.text?.toString()?.trim().orEmpty()
            if (book.isEmpty()) {
                toast(R.string.post_comment_book_id_hint)
            } else {
                toast(getString(R.string.post_comment_book_added, book))
            }
        }
        binding.btnPublish.setOnClickListener { publish(replyCid) }
        binding.etComment.requestFocus()
    }

    private fun publish(replyCid: String) {
        if (sending) return
        if (!Session.isLoggedIn) {
            toast(R.string.toast_need_login)
            startActivity(Intent(this, LoginActivity::class.java))
            return
        }
        val text = binding.etComment.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) {
            toast(R.string.post_comment_empty)
            return
        }
        val aid = binding.etBookId.text?.toString()?.trim().orEmpty()
        if (aid.isEmpty()) {
            toast(R.string.post_comment_book_id_hint)
            return
        }
        val finalText = if (spoiler && !text.contains("[剧透]")) "[剧透] $text" else text
        MathCaptchaDialog.show(this) {
            sending = true
            Async.run({ ApiClient.sendComment(aid, finalText, replyCid.ifEmpty { null }) }) { result ->
                sending = false
                if (isFinishing) return@run
                result.onSuccess { action ->
                    if (action.status == "ok" || action.status.isEmpty()) {
                        val msg = action.msg.ifEmpty { getString(R.string.post_comment_success) }
                        Notify.successPending(msg)
                        setResult(RESULT_OK)
                        finish()
                    } else {
                        toast(action.msg.ifEmpty { getString(R.string.toast_network_fail) })
                    }
                }.onFailure { error ->
                    toast(error.userMessage(this))
                }
            }
        }
    }

    companion object {
        const val EXTRA_AID = "aid"
        const val EXTRA_REPLY_CID = "reply_cid"
        const val EXTRA_PREFIX = "prefix"

        fun intent(context: Context, aid: String, replyCid: String? = null, prefix: String? = null): Intent =
            Intent(context, PostCommentActivity::class.java)
                .putExtra(EXTRA_AID, aid)
                .putExtra(EXTRA_REPLY_CID, replyCid.orEmpty())
                .putExtra(EXTRA_PREFIX, prefix.orEmpty())
    }
}
