package com.jmcomic3.legacy.ui

import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.jmcomic3.legacy.BuildConfig
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.compat.ImageLoader
import com.jmcomic3.legacy.core.ApiClient
import com.jmcomic3.legacy.core.Async
import com.jmcomic3.legacy.core.HostResolver
import com.jmcomic3.legacy.core.LocaleHelper
import com.jmcomic3.legacy.core.Prefs
import com.jmcomic3.legacy.core.Session
import com.jmcomic3.legacy.databinding.ActivitySettingsBinding
import com.jmcomic3.legacy.model.ServerEntry
import com.jmcomic3.legacy.model.Shunt
import com.jmcomic3.legacy.ui.widget.makeChip

class SettingsActivity : BaseActivity() {

    private lateinit var binding: ActivitySettingsBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.btnBack.setOnClickListener { finish() }
        binding.tvLineCustom.setOnClickListener { showCustomHostDialog() }
        binding.rowReaderMode.setOnClickListener { showReaderModeDialog() }
        binding.swVolume.isChecked = Prefs.volumeKeyPage
        binding.swVolume.setOnCheckedChangeListener { _, checked -> Prefs.volumeKeyPage = checked }
        binding.rowClearCache.setOnClickListener { clearCache() }
        binding.rowReload.setOnClickListener { reloadSetting() }
        binding.rowLanguage.setOnClickListener { LanguagePicker.show(this) }
        binding.rowAbout.setOnClickListener {
            startActivity(Intent(this, AboutActivity::class.java))
        }
        binding.tvVersion.text = getString(R.string.settings_version, BuildConfig.VERSION_NAME)
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
    }

    private fun refreshUi() {
        binding.tvCurrentLine.text = getString(R.string.settings_line_current, Session.host)
        val lines = Session.servers.map { entry ->
            val url = Session.normalizeHost(entry.host)
            val prefix = if (url == Session.host) "● " else "○ "
            val label = if (!entry.label.isNullOrEmpty()) "${entry.label}  " else ""
            prefix + label + url
        }
        binding.tvServerList.text = lines.joinToString("\n")
        buildShuntRow()
        binding.tvImgHost.text = getString(R.string.settings_img_host, Session.imgHost.ifEmpty { "-" })
        binding.tvReaderMode.setText(
            if (Prefs.readerHorizontal) R.string.settings_reader_mode_horizontal
            else R.string.settings_reader_mode_vertical
        )
        binding.tvLanguage.setText(
            if (LocaleHelper.isTraditional(this)) R.string.language_name_traditional
            else R.string.language_name_simplified
        )
        refreshCacheSize()
    }

    private fun buildShuntRow() {
        binding.shuntFlow.removeAllViews()
        val shunts = Session.setting?.shunts ?: listOf("1", "2", "3", "4").map {
            Shunt(getString(R.string.settings_shunt_default, it.toInt()), it)
        }
        val selectedKey = Session.shuntKey
        for (shunt in shunts) {
            val chip = makeChip(shunt.title, shunt.key == selectedKey) {
                if (shunt.key != Prefs.shuntKey) switchShunt(shunt.key)
            }
            val params = ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.rightMargin = dp(8)
            params.bottomMargin = dp(8)
            binding.shuntFlow.addView(chip, params)
        }
    }

    private fun switchShunt(key: String) {
        Prefs.shuntKey = key
        Async.run({ ApiClient.fetchSetting(key) }) { result ->
            result.onSuccess { setting ->
                Session.updateSetting(setting)
                refreshUi()
                toast(R.string.settings_reload_done)
            }.onFailure { error ->
                refreshUi()
                toast(error.userMessage(this))
            }
        }
    }

    private fun showCustomHostDialog() {
        val input = EditText(this)
        input.setSingleLine(true)
        input.setHint(R.string.splash_manual_hint)
        input.setText(Session.host)
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_line_custom)
            .setView(input)
            .setPositiveButton(R.string.common_confirm) { _, _ ->
                val base = Session.normalizeHost(input.text?.toString().orEmpty())
                if (base.isEmpty()) {
                    toast(R.string.splash_manual_invalid)
                } else {
                    probeAndSwitch(base)
                }
            }
            .setNegativeButton(R.string.common_cancel, null)
            .show()
    }

    private fun probeAndSwitch(base: String) {
        val shunt = Session.shuntKey
        toast(R.string.settings_probing)
        Async.run({ HostResolver.probe(base, shunt) }) { result ->
            result.onSuccess { setting ->
                if (setting == null) {
                    toast(getString(R.string.settings_line_switch_fail, base))
                    return@onSuccess
                }
                val updated = ArrayList<ServerEntry>()
                updated.add(ServerEntry(base, getString(R.string.settings_line_manual)))
                for (entry in Session.servers) {
                    if (Session.normalizeHost(entry.host) != base) updated.add(entry)
                }
                Session.updateServers(updated)
                Session.updateHost(base)
                Session.updateSetting(setting)
                toast(getString(R.string.settings_line_switch_ok, base))
                refreshUi()
            }.onFailure {
                toast(getString(R.string.settings_line_switch_fail, base))
            }
        }
    }

    private fun showReaderModeDialog() {
        val options = arrayOf(
            getString(R.string.settings_reader_mode_vertical),
            getString(R.string.settings_reader_mode_horizontal)
        )
        val checked = if (Prefs.readerHorizontal) 1 else 0
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_reader_mode)
            .setSingleChoiceItems(options, checked) { dialog, which ->
                Prefs.readerHorizontal = which == 1
                refreshUi()
                dialog.dismiss()
            }
            .setNegativeButton(R.string.common_cancel, null)
            .show()
    }

    private fun clearCache() {
        Async.background {
            ImageLoader.get(this).clearDiskCache()
            Async.onMain {
                refreshCacheSize()
                toast(R.string.settings_cache_cleared)
            }
        }
    }

    private fun reloadSetting() {
        val shunt = Session.shuntKey
        Async.run({ ApiClient.fetchSetting(shunt) }) { result ->
            result.onSuccess { setting ->
                Session.updateSetting(setting)
                refreshUi()
                toast(R.string.settings_reload_done)
            }.onFailure { error ->
                toast(error.userMessage(this))
            }
        }
    }

    private fun refreshCacheSize() {
        binding.tvCacheSize.setText(R.string.settings_cache_calculating)
        Async.background {
            val size = ImageLoader.get(this).diskCacheSize()
            Async.onMain {
                if (!isFinishing) binding.tvCacheSize.text = formatBytes(size)
            }
        }
    }
}
