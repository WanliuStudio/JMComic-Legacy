package com.jmcomic3.legacy.ui

import android.content.Intent
import android.os.Bundle
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.core.Async
import com.jmcomic3.legacy.core.HostResolver
import com.jmcomic3.legacy.core.Session
import com.jmcomic3.legacy.databinding.ActivitySplashBinding

class SplashActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySplashBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.btnRetry.setOnClickListener { startBootstrap(null) }
        binding.btnManual.setOnClickListener { showManualHostDialog() }

        if (Session.host.isNotEmpty() && Session.setting != null) {
            openMain()
        } else {
            startBootstrap(null)
        }
    }

    private fun startBootstrap(manualHost: String?) {
        binding.splashActions.gone()
        binding.splashProgress.visible()
        binding.splashStatus.setText(R.string.splash_resolving)
        val shuntKey = Session.shuntKey
        Async.run({
            HostResolver.bootstrap(shuntKey, manualHost) { progress ->
                Async.onMain {
                    val b = _binding() ?: return@onMain
                    if (progress == "resolve") {
                        b.splashStatus.setText(R.string.splash_resolving)
                    } else {
                        b.splashStatus.text = getString(R.string.splash_probing, progress)
                    }
                }
            }
        }) { result ->
            val b = _binding() ?: return@run
            result.onSuccess {
                openMain()
            }.onFailure { error ->
                b.splashProgress.gone()
                b.splashStatus.text = error.userMessage(this)
                b.splashActions.visible()
            }
        }
    }

    private fun showManualHostDialog() {
        val input = EditText(this)
        input.setHint(R.string.splash_manual_hint)
        input.setText(Session.host)
        input.setSingleLine(true)
        AlertDialog.Builder(this)
            .setTitle(R.string.splash_manual_host)
            .setView(input)
            .setPositiveButton(R.string.common_confirm) { _, _ ->
                val raw = input.text.toString().trim()
                if (!raw.startsWith("http://") && !raw.startsWith("https://")) {
                    toast(R.string.splash_manual_invalid)
                } else {
                    startBootstrap(raw)
                }
            }
            .setNegativeButton(R.string.common_cancel, null)
            .show()
    }

    private fun _binding(): ActivitySplashBinding? = if (isFinishing || isDestroyed) null else binding

    private fun openMain() {
        if (isFinishing) return
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
