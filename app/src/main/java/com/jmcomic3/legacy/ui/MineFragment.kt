package com.jmcomic3.legacy.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.jmcomic3.legacy.BuildConfig
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.compat.ImageLoader
import com.jmcomic3.legacy.core.ApiClient
import com.jmcomic3.legacy.core.Async
import com.jmcomic3.legacy.core.Prefs
import com.jmcomic3.legacy.core.Session
import com.jmcomic3.legacy.databinding.FragmentMineBinding
import com.jmcomic3.legacy.ui.adapter.CarouselAdapter
import com.jmcomic3.legacy.ui.widget.setVisible
import com.jmcomic3.legacy.ui.adapter.CarouselItem

class MineFragment : Fragment() {

    private var _binding: FragmentMineBinding? = null
    private val binding: FragmentMineBinding get() = _binding!!
    private lateinit var recentAdapter: CarouselAdapter

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentMineBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        recentAdapter = CarouselAdapter { item ->
            startActivity(Intent(requireContext(), DetailActivity::class.java).putExtra(DetailActivity.EXTRA_ID, item.id))
        }
        binding.recentRecycler.layoutManager =
            LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        binding.recentRecycler.adapter = recentAdapter

        binding.rowFavorites.title.setText(R.string.mine_favorites)
        binding.rowFavorites.icon.setImageResource(R.drawable.ic_bookmark)
        binding.rowFavorites.root.setOnClickListener { requireLoginThen { FavoritesActivity::class.java } }

        binding.rowHistory.title.setText(R.string.mine_history)
        binding.rowHistory.icon.setImageResource(R.drawable.ic_history)
        binding.rowHistory.root.setOnClickListener { requireLoginThen { HistoryActivity::class.java } }

        binding.rowSettings.title.setText(R.string.mine_settings)
        binding.rowSettings.icon.setImageResource(R.drawable.ic_settings)
        binding.rowSettings.root.setOnClickListener {
            startActivity(Intent(requireContext(), SettingsActivity::class.java))
        }

        binding.rowAbout.title.setText(R.string.mine_about)
        binding.rowAbout.icon.setImageResource(R.drawable.ic_info)
        binding.rowAbout.root.setOnClickListener {
            startActivity(Intent(requireContext(), AboutActivity::class.java))
        }

        binding.rowLogout.title.setText(R.string.mine_logout)
        binding.rowLogout.icon.setImageResource(R.drawable.ic_logout)
        binding.rowLogout.root.setOnClickListener { confirmLogout() }

        binding.btnLogin.setOnClickListener {
            startActivity(Intent(requireContext(), LoginActivity::class.java))
        }
        binding.btnClearRecent.setOnClickListener {
            AlertDialog.Builder(requireContext())
                .setMessage(R.string.mine_recent_clear)
                .setPositiveButton(R.string.common_confirm) { _, _ ->
                    Prefs.clearRecentReads()
                    loadRecent()
                    requireContext().toast(R.string.mine_recent_cleared)
                }
                .setNegativeButton(R.string.common_cancel, null)
                .show()
        }
        binding.footerText.text =
            "JMComicL v${BuildConfig.VERSION_NAME}\nhttps://github.com/WanliuStudio/JMComic-Legacy"
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
        loadRecent()
    }

    private fun requireLoginThen(target: () -> Class<*>?) {
        val context = context ?: return
        if (Session.isLoggedIn) {
            startActivity(Intent(context, target()))
        } else {
            context.toast(R.string.toast_need_login)
            startActivity(Intent(context, LoginActivity::class.java))
        }
    }

    private fun confirmLogout() {
        AlertDialog.Builder(requireContext())
            .setMessage(R.string.mine_logout_confirm)
            .setPositiveButton(R.string.common_confirm) { _, _ ->
                Async.run({
                    ApiClient.logout()
                }) {
                    Session.clearAuth()
                    refreshUi()
                }
            }
            .setNegativeButton(R.string.common_cancel, null)
            .show()
    }

    private fun refreshUi() {
        val b = _binding ?: return
        val user = Session.user
        if (Session.isLoggedIn && user != null) {
            b.userName.text = user.username
            b.userLevel.text = getString(R.string.mine_level, user.level, user.levelName)
            b.expBar.setVisible(true)
            b.expBar.progress = user.expPercent.coerceIn(0, 100)
            b.userStats.setVisible(true)
            b.userStats.text = getString(R.string.mine_coin, user.coin) + "  ·  " +
                getString(R.string.mine_exp, user.expPercent)
            b.btnLogin.setVisible(false)
            b.rowLogout.root.setVisible(true)
            val photo = user.photo
            val context = context ?: return
            if (photo.isNotEmpty() && !photo.startsWith("nopic")) {
                val avatarUrl = Session.avatarUrl(photo)
                if (avatarUrl.isNotEmpty()) {
                    b.avatar.scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
                    b.avatar.setPadding(0, 0, 0, 0)
                    b.avatar.clearColorFilter()
                    ImageLoader.get(context).loadCover(b.avatar, avatarUrl, context.dp(56), context.dp(56))
                } else {
                    showDefaultAvatar()
                }
            } else {
                showDefaultAvatar()
            }
        } else {
            b.userName.setText(R.string.mine_not_logged_in)
            b.userLevel.setText(R.string.mine_login_hint)
            b.expBar.setVisible(false)
            b.userStats.setVisible(false)
            b.btnLogin.setVisible(true)
            b.rowLogout.root.setVisible(false)
            showDefaultAvatar()
        }
    }

    private fun showDefaultAvatar() {
        val b = _binding ?: return
        val context = context ?: return
        b.avatar.setImageResource(R.drawable.ic_person)
        b.avatar.setColorFilter(0xFF707070.toInt())
        b.avatar.scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        val pad = context.dp(10)
        b.avatar.setPadding(pad, pad, pad, pad)
    }

    private fun loadRecent() {
        val b = _binding ?: return
        val recent = Prefs.recentReads()
        recentAdapter.submit(recent.map { CarouselItem.fromProgress(it) })
        b.recentEmpty.setVisible(recent.isEmpty())
        b.recentRecycler.setVisible(recent.isNotEmpty())
        b.btnClearRecent.setVisible(recent.isNotEmpty())
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
