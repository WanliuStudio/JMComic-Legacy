package com.jmcomic3.legacy.ui

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.jmcomic3.legacy.BuildConfig
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.databinding.ActivityAboutBinding

class AboutActivity : BaseActivity() {

    private lateinit var binding: ActivityAboutBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAboutBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.btnBack.setOnClickListener { finish() }
        binding.tvVersion.text = getString(R.string.settings_version, BuildConfig.VERSION_NAME)
        val repoUrl = getString(R.string.about_repo_url)
        val ackUrl = getString(R.string.about_ack_url)
        binding.tvRepoLink.text = repoUrl
        binding.tvRepoLink.setOnClickListener {
            if (!openUrl(repoUrl)) toast(R.string.about_open_failed)
        }
        binding.tvAck.setOnClickListener {
            if (!openUrl(ackUrl)) toast(R.string.about_open_failed)
        }
    }
}
