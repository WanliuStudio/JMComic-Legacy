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
import com.jmcomic3.legacy.core.Session
import com.jmcomic3.legacy.databinding.ActivityAgeGateBinding
import com.jmcomic3.legacy.model.AgeGateBanner
import com.jmcomic3.legacy.model.AgeGateData

/**
 * Age confirmation cover shown after a line has been chosen and verified.
 *
 * <p>The top banner, rotating sub-banner and 3x3 link grid all come from the
 * {@code advertise_all} endpoint (same data the reference cover page uses).
 * The main screen is only started after the user taps the confirmation
 * button; the back key is intentionally ignored.</p>
 */
class AgeGateActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAgeGateBinding
    private val handler = Handler(Looper.getMainLooper())
    private val banners = ArrayList<AgeGateBanner>()
    private var bannerIndex = 0
    private var entering = false

    private val rotateBanner = object : Runnable {
        override fun run() {
            if (banners.size <= 1 || isFinishing) return
            bannerIndex = (bannerIndex + 1) % banners.size
            showBanner(bannerIndex)
            handler.postDelayed(this, BANNER_INTERVAL)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAgeGateBinding.inflate(layoutInflater)
        setContentView(binding.root)
        val version = Session.setting?.version?.takeIf { it.isNotEmpty() }
            ?: ApiClient.appVersion
        binding.tvVersion.text = getString(R.string.age_version, version)
        binding.btnConfirm.setOnClickListener { enterMain() }
        loadData()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // The confirmation is mandatory; stay on this page.
    }

    private fun loadData() {
        Async.run({ ApiClient.fetchAgeGate() }) { result ->
            if (isFinishing || isDestroyed) return@run
            val data = result.getOrNull() ?: return@run
            bind(data)
        }
    }

    private fun bind(data: AgeGateData) {
        if (data.topImageUrl.isNotEmpty()) {
            binding.topBox.visibility = View.VISIBLE
            binding.topBadge.visibility = if (data.topIsAd) View.VISIBLE else View.GONE
            binding.topBox.setOnClickListener {
                if (data.topLink.isNotEmpty()) openUrl(data.topLink)
            }
            ImageLoader.get(this).loadCover(binding.topImage, data.topImageUrl, dp(300), dp(300))
        } else {
            binding.topBox.visibility = View.GONE
        }

        banners.clear()
        banners.addAll(data.banners)
        if (banners.isEmpty()) {
            binding.bannerBox.visibility = View.GONE
        } else {
            binding.bannerBox.visibility = View.VISIBLE
            bannerIndex = 0
            showBanner(0)
            binding.bannerBox.setOnClickListener {
                val banner = banners.getOrNull(bannerIndex) ?: return@setOnClickListener
                if (banner.link.isNotEmpty()) openUrl(banner.link)
            }
            handler.removeCallbacks(rotateBanner)
            if (banners.size > 1) {
                handler.postDelayed(rotateBanner, BANNER_INTERVAL)
            }
        }

        buildGrid(data)
    }

    private fun showBanner(index: Int) {
        val banner = banners.getOrNull(index) ?: return
        binding.bannerBadge.visibility = if (banner.isAd) View.VISIBLE else View.GONE
        ImageLoader.get(this).loadCover(binding.bannerImage, banner.imageUrl, dp(360), dp(84))
    }

    private fun buildGrid(data: AgeGateData) {
        val grid = binding.linkGrid
        grid.removeAllViews()
        val links = data.links
        var index = 0
        while (index < links.size) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
            }
            for (column in 0 until 3) {
                val params = LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                    if (column > 0) leftMargin = dp(10)
                }
                if (index < links.size) {
                    val item = links[index]
                    index++
                    val cell = TextView(this).apply {
                        text = item.text
                        textSize = 14f
                        gravity = Gravity.CENTER
                        setBackgroundResource(R.drawable.bg_age_link)
                        setTextColor(parseColor(item.color))
                        isClickable = true
                        layoutParams = params
                        setOnClickListener {
                            if (item.link.isNotEmpty()) openUrl(item.link)
                        }
                    }
                    row.addView(cell)
                } else {
                    row.addView(View(this).apply { layoutParams = params })
                }
            }
            grid.addView(row)
        }
    }

    private fun parseColor(raw: String): Int {
        if (raw.isEmpty()) return ContextCompat.getColor(this, R.color.brand_orange)
        return try {
            Color.parseColor(raw)
        } catch (e: Exception) {
            ContextCompat.getColor(this, R.color.brand_orange)
        }
    }

    private fun enterMain() {
        if (entering) return
        entering = true
        handler.postDelayed({
            if (isFinishing || isDestroyed) return@postDelayed
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }, ENTER_DELAY)
    }

    companion object {
        private const val BANNER_INTERVAL = 5000L
        private const val ENTER_DELAY = 220L
    }
}
