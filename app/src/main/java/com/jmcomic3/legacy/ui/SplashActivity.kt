package com.jmcomic3.legacy.ui

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.compat.ImageLoader
import com.jmcomic3.legacy.core.ApiClient
import com.jmcomic3.legacy.core.Async
import com.jmcomic3.legacy.core.HostResolver
import com.jmcomic3.legacy.core.Session
import com.jmcomic3.legacy.databinding.ActivitySplashBinding
import com.jmcomic3.legacy.model.ServerEntry
import com.jmcomic3.legacy.model.SettingData
import com.jmcomic3.legacy.model.SplashAd

/**
 * Startup page: a manual line selector.
 *
 * <p>Every known line is probed in parallel with the {@code setting} endpoint
 * and rendered as a pill showing its live status. Nothing is selected or
 * entered automatically: the user has to tap a line, which re-verifies it and
 * only enters the main screen when it really answers. A dead line is marked
 * "不通" and can be tapped again to retry.</p>
 */
class SplashActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySplashBinding
    private val handler = Handler(Looper.getMainLooper())

    private val lines = ArrayList<ServerEntry>()
    private val statuses = HashMap<String, Int>()
    private val settings = HashMap<String, SettingData>()
    private val rows = LinkedHashMap<String, LineRow>()

    private var selectedHost: String? = null
    private var generation = 0
    private var entering = false
    private var adRequested = false
    private var pendingEnter: Runnable? = null

    private class LineRow(
        val root: LinearLayout,
        val label: TextView,
        val dot: View,
        val status: TextView
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(binding.root)
        startFlow()
    }

    override fun onDestroy() {
        super.onDestroy()
        generation++
        cancelPendingEnter()
    }

    private fun startFlow() {
        generation++
        val gen = generation
        entering = false
        selectedHost = null
        adRequested = false
        cancelPendingEnter()
        lines.clear()
        statuses.clear()
        settings.clear()
        rows.clear()
        binding.lineContainer.removeAllViews()
        binding.adBox.visibility = View.GONE

        Async.run({ HostResolver.collectCandidates(null) }) { result ->
            if (gen != generation) return@run
            result.onSuccess { list ->
                lines.addAll(list)
                renderLines()
                if (lines.isEmpty()) {
                    toast(R.string.toast_no_host)
                } else {
                    probeAll(gen)
                }
            }.onFailure { error ->
                toast(error.userMessage(this))
            }
        }
    }

    private fun renderLines() {
        val b = _binding() ?: return
        b.lineContainer.removeAllViews()
        rows.clear()
        for (entry in lines) {
            val host = Session.normalizeHost(entry.host)
            val pill = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                isClickable = true
                setBackgroundResource(R.drawable.bg_line_pill)
                layoutParams = LinearLayout.LayoutParams(dp(190), dp(52)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    bottomMargin = dp(10)
                }
            }
            val label = TextView(this).apply {
                text = entry.label?.takeIf { it.isNotEmpty() } ?: getString(R.string.splash_choose_line)
                textSize = 15f
            }
            val dot = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply {
                    leftMargin = dp(8)
                }
                setBackgroundResource(R.drawable.bg_dot_gray)
            }
            val status = TextView(this).apply {
                textSize = 14f
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { leftMargin = dp(6) }
            }
            pill.addView(label)
            pill.addView(dot)
            pill.addView(status)
            pill.setOnClickListener { onLineClicked(host) }
            b.lineContainer.addView(pill)
            rows[host] = LineRow(pill, label, dot, status)
            statuses[host] = STATUS_IDLE
            updateRow(host)
        }
    }

    private fun probeAll(gen: Int) {
        for (entry in lines) {
            probeLine(Session.normalizeHost(entry.host), gen)
        }
    }

    private fun probeLine(host: String, gen: Int) {
        statuses[host] = STATUS_PROBING
        updateRow(host)
        val shunt = Session.shuntKey
        Async.run({ HostResolver.probe(host, shunt) }) { result ->
            if (gen != generation) return@run
            val setting = result.getOrNull()
            if (setting != null) {
                settings[host] = setting
                statuses[host] = STATUS_OK
                updateRow(host)
                maybeLoadAd(host, gen)
                if (selectedHost == host) {
                    enterMain(host)
                }
            } else {
                settings.remove(host)
                statuses[host] = STATUS_FAIL
                val wasSelected = selectedHost == host
                if (wasSelected) {
                    selectedHost = null
                }
                updateRow(host)
                if (wasSelected) {
                    toast(getString(R.string.splash_line_fail_toast, labelOf(host)))
                }
            }
        }
    }

    private fun onLineClicked(host: String) {
        if (entering) return
        val gen = generation
        if (selectedHost == host && statuses[host] == STATUS_PROBING) return
        val previous = selectedHost
        selectedHost = host
        if (previous != null && previous != host) {
            updateRow(previous)
        }
        updateRow(host)
        val cached = settings[host]
        if (statuses[host] == STATUS_OK && cached != null) {
            enterMain(host)
            return
        }
        // Unknown or previously failed line: probe it for real before entering.
        probeLine(host, gen)
    }

    private fun enterMain(host: String) {
        if (entering || isFinishing) return
        val setting = settings[host] ?: return
        entering = true
        cancelPendingEnter()
        val runnable = Runnable {
            if (isFinishing || isDestroyed) return@Runnable
            Session.updateServers(lines)
            Session.updateHost(host)
            Session.updateSetting(setting)
            startActivity(Intent(this, AgeGateActivity::class.java))
            finish()
        }
        pendingEnter = runnable
        handler.postDelayed(runnable, ENTER_DELAY)
    }

    private fun updateRow(host: String) {
        val row = rows[host] ?: return
        val status = statuses[host] ?: STATUS_IDLE
        val selected = selectedHost == host
        val orange = ContextCompat.getColor(this, R.color.brand_orange)
        val white = Color.WHITE
        val muted = 0xFFBDBDBD.toInt()
        when {
            selected -> {
                row.root.setBackgroundResource(R.drawable.bg_line_pill_selected)
                row.label.setTextColor(white)
                row.status.setTextColor(white)
            }
            status == STATUS_FAIL -> {
                row.root.setBackgroundResource(R.drawable.bg_line_pill_fail)
                row.label.setTextColor(muted)
                row.status.setTextColor(muted)
            }
            else -> {
                row.root.setBackgroundResource(R.drawable.bg_line_pill)
                row.label.setTextColor(orange)
                row.status.setTextColor(orange)
            }
        }
        val dotRes: Int
        val textRes: Int
        when (status) {
            STATUS_OK -> {
                dotRes = R.drawable.bg_dot_green
                textRes = R.string.splash_line_ok
            }
            STATUS_PROBING -> {
                dotRes = R.drawable.bg_dot_orange
                textRes = R.string.splash_line_probing
            }
            STATUS_FAIL -> {
                dotRes = R.drawable.bg_dot_red
                textRes = R.string.splash_line_fail
            }
            else -> {
                dotRes = R.drawable.bg_dot_gray
                textRes = R.string.splash_line_idle
            }
        }
        row.dot.setBackgroundResource(dotRes)
        row.status.setText(textRes)
    }

    private fun maybeLoadAd(host: String, gen: Int) {
        if (adRequested) return
        adRequested = true
        Async.run({ ApiClient.fetchSplashAd(host) }) { result ->
            if (gen != generation) return@run
            val ad = result.getOrNull() ?: return@run
            showAd(ad)
        }
    }

    private fun showAd(ad: SplashAd) {
        val b = _binding() ?: return
        b.adBox.visibility = View.VISIBLE
        b.adBox.setOnClickListener {
            if (ad.clickUrl.isNotEmpty()) {
                openUrl(ad.clickUrl)
            }
        }
        ImageLoader.get(this).loadCover(b.adImage, ad.imageUrl, dp(300), dp(250))
    }

    private fun labelOf(host: String): String {
        val normalized = Session.normalizeHost(host)
        val entry = lines.firstOrNull { Session.normalizeHost(it.host) == normalized }
        val label = entry?.label?.takeIf { it.isNotEmpty() }
        return if (label != null) label else normalized.removePrefix("https://").removePrefix("http://")
    }

    private fun cancelPendingEnter() {
        pendingEnter?.let { handler.removeCallbacks(it) }
        pendingEnter = null
    }

    private fun _binding(): ActivitySplashBinding? = if (isFinishing || isDestroyed) null else binding

    companion object {
        private const val STATUS_IDLE = 0
        private const val STATUS_PROBING = 1
        private const val STATUS_OK = 2
        private const val STATUS_FAIL = 3
        private const val ENTER_DELAY = 260L
    }
}
