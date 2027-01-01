package com.jmcomic3.legacy.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.compat.ImageLoader
import com.jmcomic3.legacy.core.ApiClient
import com.jmcomic3.legacy.core.Async
import com.jmcomic3.legacy.core.Session
import com.jmcomic3.legacy.databinding.ActivityDownloadBinding
import com.jmcomic3.legacy.model.DownloadInfo
import com.jmcomic3.legacy.ui.widget.setVisible
import java.util.Random

class DownloadActivity : BaseActivity() {

    private lateinit var binding: ActivityDownloadBinding
    private var albumId = ""
    private var info: DownloadInfo? = null
    private var answer = 0
    private var loaded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDownloadBinding.inflate(layoutInflater)
        setContentView(binding.root)
        albumId = intent.getStringExtra(EXTRA_ID).orEmpty()
        if (albumId.isEmpty()) {
            finish()
            return
        }
        binding.btnBack.setOnClickListener { finish() }
        binding.btnGoLogin.setOnClickListener {
            startActivity(Intent(this, LoginActivity::class.java))
        }
        binding.btnVerify.setOnClickListener { verifyAnswer() }
        binding.btnCopyLink.setOnClickListener { copyLink() }
        load()
        loaded = true
    }

    override fun onResume() {
        super.onResume()
        if (loaded && info?.status == "0" && Session.isLoggedIn) {
            load()
        }
    }

    private fun load() {
        binding.stateView.showLoading(getString(R.string.common_loading))
        Async.run({ ApiClient.downloadInfo(albumId) }) { result ->
            binding.stateView.hide()
            result.onSuccess { data ->
                info = data
                if (data.status == "0" || data.downloadUrl.isEmpty()) {
                    binding.contentBox.gone()
                    binding.loginBox.visible()
                    binding.tvLoginMsg.text = data.msg.ifEmpty { getString(R.string.download_need_login) }
                    binding.btnGoLogin.setVisible(!Session.isLoggedIn)
                } else {
                    binding.loginBox.gone()
                    binding.contentBox.visible()
                    binding.tvTitle.text = data.title
                    binding.tvSize.text = getString(R.string.download_file_size, data.fileSize)
                    val width = resources.displayMetrics.widthPixels
                    ImageLoader.get(this).loadCover(binding.ivCover, data.imgUrl, width, dp(200))
                    binding.tvHint.text = data.msg
                    generateProblem()
                }
            }.onFailure { error ->
                binding.stateView.showError(error.userMessage(this), getString(R.string.common_retry)) {
                    load()
                }
            }
        }
    }

    private fun generateProblem() {
        val random = Random()
        val a = random.nextInt(90) + 10
        val b = random.nextInt(9) + 1
        answer = a + b
        binding.tvProblem.text = "$a + $b ="
        binding.etAnswer.setText("")
    }

    private fun verifyAnswer() {
        val data = info ?: return
        val input = binding.etAnswer.text?.toString()?.trim()?.toIntOrNull()
        if (input == null || input != answer) {
            toast(R.string.download_wrong_answer)
            return
        }
        if (!openUrl(data.downloadUrl)) {
            copyLink()
            toast(R.string.about_open_failed)
        }
    }

    private fun copyLink() {
        val url = info?.downloadUrl.orEmpty()
        if (url.isEmpty()) return
        val manager = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        manager?.setPrimaryClip(ClipData.newPlainText("download_url", url))
        toast(R.string.download_link_copied)
    }

    companion object {
        const val EXTRA_ID = "album_id"
    }
}
