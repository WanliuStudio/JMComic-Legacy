package com.jmcomic3.legacy.ui

import android.os.Bundle
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.jmcomic3.legacy.BuildConfig
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.core.ApiClient
import com.jmcomic3.legacy.core.AnnouncementClient
import com.jmcomic3.legacy.core.Async
import com.jmcomic3.legacy.core.Prefs
import com.jmcomic3.legacy.core.Session
import com.jmcomic3.legacy.databinding.ActivityMainBinding
import com.jmcomic3.legacy.model.Announcement

class MainActivity : BaseActivity() {

    private lateinit var binding: ActivityMainBinding
    private var currentTab = -1
    private lateinit var navIcons: Array<ImageView>
    private lateinit var navLabels: Array<TextView>
    private var activeAnnouncement: Announcement? = null
    private var exitDialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        navIcons = arrayOf(
            binding.ivNavHome, binding.ivNavCategories, binding.ivNavWeek,
            binding.ivNavForum, binding.ivNavMine
        )
        navLabels = arrayOf(
            binding.tvNavHome, binding.tvNavCategories, binding.tvNavWeek,
            binding.tvNavForum, binding.tvNavMine
        )
        binding.navHome.setOnClickListener { selectTab(0) }
        binding.navCategories.setOnClickListener { selectTab(1) }
        binding.navWeek.setOnClickListener { selectTab(2) }
        binding.navForum.setOnClickListener { selectTab(3) }
        binding.navMine.setOnClickListener { selectTab(4) }
        binding.announcementBanner.setOnClickListener {
            activeAnnouncement?.let { showAnnouncementDialog(it, false) }
        }
        binding.btnAnnouncementClose.setOnClickListener {
            activeAnnouncement?.let { Prefs.markAnnouncementRead(it.id) }
            activeAnnouncement = null
            binding.announcementBanner.gone()
        }
        selectTab(savedInstanceState?.getInt(KEY_TAB, 0) ?: 0)
        if (Session.setting == null) {
            refreshSetting()
        }
        checkAnnouncements()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_TAB, currentTab)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (exitDialog?.isShowing == true) {
            exitDialog?.dismiss()
            return
        }
        exitDialog = AlertDialog.Builder(this)
            .setTitle(R.string.exit_confirm_title)
            .setMessage(R.string.exit_confirm_message)
            .setNegativeButton(R.string.common_cancel, null)
            .setPositiveButton(R.string.exit_confirm_ok) { _, _ -> finish() }
            .show()
    }

    override fun onDestroy() {
        exitDialog?.dismiss()
        exitDialog = null
        super.onDestroy()
    }

    fun selectTab(index: Int) {
        if (index == currentTab) return
        val fm = supportFragmentManager
        val tx = fm.beginTransaction()
        for (i in 0 until TAB_COUNT) {
            val tag = "tab_$i"
            val existing = fm.findFragmentByTag(tag)
            if (existing == null) {
                if (i == index) {
                    tx.add(R.id.fragmentContainer, createFragment(i), tag)
                }
            } else if (i == index) {
                tx.show(existing)
            } else {
                tx.hide(existing)
            }
        }
        tx.commitAllowingStateLoss()
        currentTab = index
        updateNav(index)
    }

    private fun createFragment(index: Int): Fragment = when (index) {
        0 -> HomeFragment()
        1 -> CategoriesFragment()
        2 -> WeekFragment()
        3 -> ForumFragment()
        else -> MineFragment()
    }

    private fun updateNav(selected: Int) {
        val active = ContextCompat.getColor(this, R.color.brand_orange)
        val normal = 0xFF9E9E9E.toInt()
        for (i in 0 until TAB_COUNT) {
            val color = if (i == selected) active else normal
            navIcons[i].setColorFilter(color)
            navLabels[i].setTextColor(color)
        }
    }

    private fun refreshSetting() {
        val shunt = Session.shuntKey
        Async.run({ ApiClient.fetchSetting(shunt) }) { result ->
            result.onSuccess { Session.updateSetting(it) }
        }
    }

    /** Pulls repository notices from GitHub Raw and shows unread ones. */
    private fun checkAnnouncements() {
        Async.run({ AnnouncementClient.fetchIfNeeded() }) { result ->
            val notices = result.getOrDefault(emptyList())
            val read = Prefs.readAnnouncementIds()
            val pending = notices.filter {
                it.appliesTo(BuildConfig.VERSION_CODE) && !read.contains(it.id)
            }
            val mandatory = pending.firstOrNull { it.mandatory }
            if (mandatory != null) {
                showAnnouncementDialog(mandatory, required = true)
                return@run
            }
            pending.firstOrNull()?.let { showBanner(it) }
        }
    }

    private fun showBanner(notice: Announcement) {
        activeAnnouncement = notice
        binding.tvAnnouncementTitle.text = notice.title.ifEmpty { notice.content }
        binding.announcementBanner.visible()
    }

    private fun showAnnouncementDialog(notice: Announcement, required: Boolean) {
        Prefs.markAnnouncementRead(notice.id)
        activeAnnouncement = null
        binding.announcementBanner.gone()
        val builder = AlertDialog.Builder(this)
            .setTitle(
                if (notice.title.isNotEmpty()) notice.title
                else getString(R.string.announcement_required_title)
            )
            .setMessage(notice.content)
            .setPositiveButton(R.string.announcement_ack, null)
        if (notice.url.isNotEmpty()) {
            builder.setNeutralButton(
                notice.urlLabel.ifEmpty { getString(R.string.announcement_open_link) }
            ) { _, _ -> openUrl(notice.url) }
        }
        if (required) builder.setCancelable(false)
        builder.show()
    }

    companion object {
        private const val TAB_COUNT = 5
        private const val KEY_TAB = "selected_tab"
    }
}
