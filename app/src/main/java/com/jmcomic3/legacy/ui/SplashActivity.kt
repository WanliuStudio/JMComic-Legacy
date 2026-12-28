package com.jmcomic3.legacy.ui

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.core.Async
import com.jmcomic3.legacy.core.HostResolver
import com.jmcomic3.legacy.core.Session
import com.jmcomic3.legacy.databinding.ActivitySplashBinding
import com.jmcomic3.legacy.model.ServerEntry
import com.jmcomic3.legacy.model.SettingData
import com.jmcomic3.legacy.ui.widget.setVisible

/**
 * Startup page with a real line selector.
 *
 * <p>All known lines are probed in parallel with the {@code setting}
 * endpoint. The first working line is auto-selected and entered after a short
 * grace period; tapping any line re-probes it for real and switches the
 * session to it. If a chosen line is unreachable the page automatically falls
 * back to the next working line.</p>
 */
class SplashActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySplashBinding
    private val handler = Handler(Looper.getMainLooper())

    private val lines = ArrayList<ServerEntry>()
    private val statuses = HashMap<String, Int>()
    private val settings = HashMap<String, SettingData>()
    private val rows = LinkedHashMap<String, LineRow>()

    private var selectedHost: String? = null
    private var manualTarget: String? = null
    private var generation = 0
    private var entering = false
    private var pendingEnter: Runnable? = null

    private class LineRow(
        val root: LinearLayout,
        val label: TextView,
        val host: TextView,
        val status: TextView
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.btnRetry.setOnClickListener { startFlow(null) }
        binding.btnManual.setOnClickListener { showManualHostDialog() }
        startFlow(null)
    }

    override fun onDestroy() {
        super.onDestroy()
        generation++
        cancelPendingEnter()
    }

    private fun startFlow(manualHost: String?) {
        generation++
        val gen = generation
        entering = false
        cancelPendingEnter()
        manualTarget = null
        selectedHost = null
        lines.clear()
        statuses.clear()
        settings.clear()
        rows.clear()
        binding.lineContainer.removeAllViews()
        binding.splashActions.setVisible(false)
        binding.splashProgress.setVisible(true)
        binding.splashStatus.setText(R.string.splash_resolving)

        val shunt = Session.shuntKey
        Async.run({
            if (!manualHost.isNullOrEmpty()) {
                val normalized = Session.normalizeHost(manualHost)
                val manual = ServerEntry(normalized, "手動線路")
                listOf(manual) + HostResolver.collectCandidates(null)
                    .filter { Session.normalizeHost(it.host) != normalized }
            } else {
                HostResolver.collectCandidates(null)
            }
        }) { result ->
            if (gen != generation) return@run
            result.onSuccess { list ->
                lines.addAll(list)
                renderLines()
                if (lines.isEmpty()) {
                    showAllFailed(getString(R.string.toast_no_host))
                } else {
                    probeAll(gen)
                }
            }.onFailure { error ->
                showAllFailed(error.userMessage(this))
            }
        }
    }

    private fun renderLines() {
        val b = _binding() ?: return
        b.lineContainer.removeAllViews()
        rows.clear()
        for (entry in lines) {
            val host = Session.normalizeHost(entry.host)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(10), dp(14), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
            }
            val texts = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val label = TextView(this).apply {
                text = entry.label?.takeIf { it.isNotEmpty() } ?: getString(R.string.splash_choose_line)
                setTextColor(ContextCompat.getColor(this@SplashActivity, R.color.white))
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
            }
            val hostView = TextView(this).apply {
                text = host.removePrefix("https://").removePrefix("http://")
                setTextColor(0xFFAAAAAA.toInt())
                textSize = 12f
                setPadding(0, dp(2), 0, 0)
            }
            texts.addView(label)
            texts.addView(hostView)
            val status = TextView(this).apply {
                textSize = 13f
                gravity = Gravity.END
                setPadding(dp(8), 0, 0, 0)
            }
            row.addView(texts)
            row.addView(status)
            row.setOnClickListener { onLineClicked(host) }
            b.lineContainer.addView(row)
            rows[host] = LineRow(row, label, hostView, status)
            statuses[host] = STATUS_IDLE
            updateRow(host)
        }
    }

    private fun probeAll(gen: Int) {
        binding.splashStatus.setText(R.string.splash_probing_all)
        for (entry in lines) {
            probeLine(Session.normalizeHost(entry.host), gen)
        }
    }

    private fun probeLine(host: String, gen: Int) {
        if (statuses[host] == STATUS_OK && settings[host] != null && manualTarget != host) {
            updateRow(host)
            return
        }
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
                onLineOk(host, gen)
            } else {
                statuses[host] = STATUS_FAIL
                settings.remove(host)
                updateRow(host)
                onLineFail(host, gen)
            }
        }
    }

    private fun onLineOk(host: String, gen: Int) {
        val manual = manualTarget == host
        if (manual) {
            manualTarget = null
            selectAndEnter(host, gen, MANUAL_ENTER_DELAY)
            return
        }
        if (manualTarget != null) {
            // The user is waiting on a specific line; don't hijack the selection.
            updateStatusText()
            return
        }
        if (selectedHost == null) {
            selectAndEnter(host, gen, AUTO_ENTER_DELAY)
        } else {
            updateStatusText()
        }
    }

    private fun onLineFail(host: String, gen: Int) {
        if (manualTarget == host) {
            manualTarget = null
            toast(getString(R.string.splash_line_fail_toast, labelOf(host)))
            val fallback = selectedHost?.takeIf { statuses[it] == STATUS_OK }
                ?: lines.map { Session.normalizeHost(it.host) }
                    .firstOrNull { statuses[it] == STATUS_OK }
            if (fallback != null) {
                selectAndEnter(fallback, gen, MANUAL_ENTER_DELAY)
                return
            }
            // Nothing is known-good yet: wait for the remaining probes, or force
            // the next idle line so a dead line never blocks the flow.
            val nextIdle = lines.map { Session.normalizeHost(it.host) }
                .firstOrNull { statuses[it] == STATUS_IDLE }
            if (nextIdle != null) {
                manualTarget = nextIdle
                probeLine(nextIdle, gen)
            } else {
                updateStatusText()
            }
            return
        }
        if (selectedHost == null) {
            if (allFailed()) {
                showAllFailed(getString(R.string.splash_failed))
            } else {
                updateStatusText()
            }
        }
    }

    private fun onLineClicked(host: String) {
        if (entering) return
        val gen = generation
        manualTarget = host
        cancelPendingEnter()
        binding.splashStatus.text = getString(R.string.splash_switching, labelOf(host))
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
                onLineOk(host, gen)
            } else {
                settings.remove(host)
                statuses[host] = STATUS_FAIL
                updateRow(host)
                onLineFail(host, gen)
            }
        }
    }

    private fun selectAndEnter(host: String, gen: Int, delayMs: Long) {
        if (entering) return
        selectedHost = host
        for (key in rows.keys) updateRow(key)
        binding.splashStatus.text = getString(
            if (delayMs <= MANUAL_ENTER_DELAY) R.string.splash_line_selected
            else R.string.splash_auto_entering,
            labelOf(host)
        )
        cancelPendingEnter()
        val runnable = Runnable {
            if (gen == generation) enterMain(host)
        }
        pendingEnter = runnable
        handler.postDelayed(runnable, delayMs)
    }

    private fun enterMain(host: String) {
        if (entering || isFinishing) return
        val setting = settings[host] ?: return
        entering = true
        Session.updateServers(lines)
        Session.updateHost(host)
        Session.updateSetting(setting)
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    private fun updateRow(host: String) {
        val row = rows[host] ?: return
        val status = statuses[host] ?: STATUS_IDLE
        val context = this
        val selected = selectedHost == host
        val orange = ContextCompat.getColor(context, R.color.brand_orange)
        val white = ContextCompat.getColor(context, R.color.white)
        val gray = ContextCompat.getColor(context, R.color.text_secondary)
        val red = 0xFFE57373.toInt()
        row.root.setBackgroundResource(if (selected) R.drawable.bg_line_selected else R.drawable.bg_line_item)
        row.label.setTextColor(
            when {
                selected -> orange
                status == STATUS_FAIL -> gray
                else -> white
            }
        )
        row.host.setTextColor(if (status == STATUS_FAIL) 0xFF777777.toInt() else gray)
        when {
            selected && status == STATUS_OK -> {
                row.status.text = getString(R.string.splash_line_current)
                row.status.setTextColor(orange)
            }
            status == STATUS_PROBING -> {
                row.status.setText(R.string.splash_line_probing)
                row.status.setTextColor(gray)
            }
            status == STATUS_OK -> {
                row.status.setText(R.string.splash_line_ok)
                row.status.setTextColor(orange)
            }
            status == STATUS_FAIL -> {
                row.status.setText(R.string.splash_line_fail)
                row.status.setTextColor(red)
            }
            else -> {
                row.status.setText(R.string.splash_line_idle)
                row.status.setTextColor(gray)
            }
        }
    }

    private fun updateStatusText() {
        val b = _binding() ?: return
        if (entering) return
        val selected = selectedHost
        val target = manualTarget
        b.splashStatus.text = when {
            target != null -> getString(R.string.splash_switching, labelOf(target))
            selected != null -> getString(R.string.splash_auto_entering, labelOf(selected))
            allFailed() -> getString(R.string.splash_failed)
            else -> getString(R.string.splash_probing_all)
        }
        b.splashProgress.setVisible(!allFailed())
    }

    private fun allFailed(): Boolean {
        if (lines.isEmpty()) return true
        return lines.all { statuses[Session.normalizeHost(it.host)] == STATUS_FAIL }
    }

    private fun showAllFailed(message: String) {
        val b = _binding() ?: return
        cancelPendingEnter()
        b.splashProgress.setVisible(false)
        b.splashStatus.text = message
        b.splashActions.setVisible(true)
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
                    startFlow(raw)
                }
            }
            .setNegativeButton(R.string.common_cancel, null)
            .show()
    }

    private fun _binding(): ActivitySplashBinding? = if (isFinishing || isDestroyed) null else binding

    companion object {
        private const val STATUS_IDLE = 0
        private const val STATUS_PROBING = 1
        private const val STATUS_OK = 2
        private const val STATUS_FAIL = 3
        private const val AUTO_ENTER_DELAY = 2800L
        private const val MANUAL_ENTER_DELAY = 450L
    }
}
