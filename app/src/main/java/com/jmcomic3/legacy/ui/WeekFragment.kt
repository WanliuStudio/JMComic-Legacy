package com.jmcomic3.legacy.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.core.ApiClient
import com.jmcomic3.legacy.core.Async
import com.jmcomic3.legacy.databinding.FragmentWeekBinding
import com.jmcomic3.legacy.model.Comic
import com.jmcomic3.legacy.model.WeekData
import com.jmcomic3.legacy.ui.adapter.ComicGridAdapter
import com.jmcomic3.legacy.ui.widget.makeChip
import com.jmcomic3.legacy.ui.widget.setVisible
import java.util.Calendar

class WeekFragment : Fragment() {

    private var _binding: FragmentWeekBinding? = null
    private val binding: FragmentWeekBinding get() = _binding!!

    private lateinit var weekAdapter: ComicGridAdapter
    private lateinit var serialAdapter: ComicGridAdapter
    private val weekItems = ArrayList<Comic>()
    private val serialItems = ArrayList<Comic>()

    private var weekData: WeekData? = null
    private var selectedIssue = 0
    private var selectedWeekType = "manga"
    private var weekLoading = false

    private var selectedDay = 1
    private var selectedSerialType = "all"
    private var serialPage = 1
    private var serialTotal = 0
    private var serialHasMore = true
    private var serialLoading = false
    private var serialStarted = false
    private var started = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentWeekBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        weekAdapter = ComicGridAdapter(onClick = { openDetail(it.id) })
        serialAdapter = ComicGridAdapter(onClick = { openDetail(it.id) })
        binding.weekRecycler.layoutManager = GridLayoutManager(requireContext(), 3)
        binding.weekRecycler.adapter = weekAdapter
        binding.serialRecycler.layoutManager = GridLayoutManager(requireContext(), 3)
        binding.serialRecycler.adapter = serialAdapter

        binding.serialRecycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy > 0 && !recyclerView.canScrollVertically(1)) loadMoreSerial()
            }
        })
        val orange = ContextCompat.getColor(requireContext(), R.color.brand_orange)
        binding.weekRefresh.setColorSchemeColors(orange)
        binding.serialRefresh.setColorSchemeColors(orange)
        binding.weekRefresh.setOnRefreshListener { loadWeekFilter() }
        binding.serialRefresh.setOnRefreshListener { loadSerial(true) }
        binding.tabWeek.setOnClickListener { switchTab(0) }
        binding.tabSerial.setOnClickListener { switchTab(1) }

        selectedDay = todayColumn()
        buildDayRow()
        buildSerialTypeRow()
        switchTab(0)
        if (!started) {
            started = true
            loadWeekInfo()
        }
    }

    private fun todayColumn(): Int {
        val dow = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
        return if (dow == Calendar.SUNDAY) 7 else dow - 1
    }

    private fun switchTab(index: Int) {
        val orange = ContextCompat.getColor(requireContext(), R.color.brand_orange)
        val secondary = ContextCompat.getColor(requireContext(), R.color.text_secondary)
        val selected = if (index == 0) binding.tabWeek else binding.tabSerial
        val other = if (index == 0) binding.tabSerial else binding.tabWeek
        selected.setTextColor(orange)
        selected.setTypeface(null, android.graphics.Typeface.BOLD)
        other.setTextColor(secondary)
        other.setTypeface(null, android.graphics.Typeface.NORMAL)
        binding.weekPanel.setVisible(index == 0)
        binding.serialPanel.setVisible(index == 1)
        if (index == 1 && !serialStarted) {
            serialStarted = true
            loadSerial(true)
        }
    }

    // ---------------------------------------------------------------------
    // 每周必看
    // ---------------------------------------------------------------------

    private fun loadWeekInfo() {
        binding.weekState.showLoading(getString(R.string.common_loading))
        Async.run({ ApiClient.week() }) { result ->
            val b = _binding ?: return@run
            result.onSuccess { data ->
                weekData = data
                selectedIssue = 0
                val issues = data.issues
                val spinnerAdapter = ArrayAdapter(
                    requireContext(),
                    android.R.layout.simple_spinner_item,
                    issues.map {
                        it.time.ifEmpty {
                            getString(R.string.week_issue_value, it.id.toIntOrNull() ?: 0)
                        }
                    }
                )
                spinnerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                b.issueSpinner.adapter = spinnerAdapter
                b.issueSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                        if (position != selectedIssue) {
                            selectedIssue = position
                            loadWeekFilter()
                        }
                    }

                    override fun onNothingSelected(parent: AdapterView<*>?) {
                    }
                }
                if (data.types.isNotEmpty() && data.types.none { it.id == selectedWeekType }) {
                    selectedWeekType = data.types.first().id
                }
                buildWeekTypeRow()
                loadWeekFilter()
            }.onFailure { error ->
                b.weekState.showError(error.userMessage(requireContext()), getString(R.string.common_retry)) {
                    loadWeekInfo()
                }
            }
        }
    }

    private fun weekTypeTitle(id: String): String = when (id) {
        "manga" -> getString(R.string.week_type_manga)
        "hanman" -> getString(R.string.week_type_hanman)
        "another" -> getString(R.string.week_type_another)
        else -> id
    }

    private fun buildWeekTypeRow() {
        val b = _binding ?: return
        b.typeRow.removeAllViews()
        val types = weekData?.types ?: emptyList()
        val context = requireContext()
        for (type in types) {
            val chip = context.makeChip(weekTypeTitle(type.id), type.id == selectedWeekType) {
                if (selectedWeekType != type.id) {
                    selectedWeekType = type.id
                    buildWeekTypeRow()
                    loadWeekFilter()
                }
            }
            val params = ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.rightMargin = context.dp(8)
            b.typeRow.addView(chip, params)
        }
    }

    private fun loadWeekFilter() {
        val b = _binding ?: return
        val issue = weekData?.issues?.getOrNull(selectedIssue) ?: return
        if (weekLoading) return
        weekLoading = true
        if (weekItems.isEmpty()) {
            b.weekState.showLoading(getString(R.string.common_loading))
        }
        val type = selectedWeekType
        Async.run({ ApiClient.weekFilter(issue.id, type) }) { result ->
            weekLoading = false
            val bind = _binding ?: return@run
            bind.weekRefresh.isRefreshing = false
            result.onSuccess { list ->
                weekItems.clear()
                weekItems.addAll(list)
                weekAdapter.submit(weekItems)
                if (weekItems.isEmpty()) {
                    bind.weekState.showEmpty(getString(R.string.common_empty))
                } else {
                    bind.weekState.hide()
                }
            }.onFailure { error ->
                if (weekItems.isEmpty()) {
                    bind.weekState.showError(error.userMessage(requireContext()), getString(R.string.common_retry)) {
                        loadWeekFilter()
                    }
                } else {
                    requireContext().toast(error.userMessage(requireContext()))
                }
            }
        }
    }

    // ---------------------------------------------------------------------
    // 连载更新
    // ---------------------------------------------------------------------

    private fun buildDayRow() {
        val b = _binding ?: return
        b.dayRow.removeAllViews()
        val context = requireContext()
        val labels = listOf(
            1 to R.string.week_day_mon,
            2 to R.string.week_day_tue,
            3 to R.string.week_day_wed,
            4 to R.string.week_day_thu,
            5 to R.string.week_day_fri,
            6 to R.string.week_day_sat,
            7 to R.string.week_day_sun,
            0 to R.string.week_day_finished
        )
        for ((value, labelRes) in labels) {
            val chip = context.makeChip(context.getString(labelRes), value == selectedDay) {
                if (selectedDay != value) {
                    selectedDay = value
                    buildDayRow()
                    loadSerial(true)
                }
            }
            val params = ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.rightMargin = context.dp(8)
            b.dayRow.addView(chip, params)
        }
    }

    private fun buildSerialTypeRow() {
        val b = _binding ?: return
        b.serialTypeRow.removeAllViews()
        val context = requireContext()
        val options = listOf(
            "all" to R.string.week_type_all,
            "manga" to R.string.week_type_manga,
            "hanman" to R.string.week_type_hanman
        )
        for ((value, labelRes) in options) {
            val chip = context.makeChip(context.getString(labelRes), value == selectedSerialType) {
                if (selectedSerialType != value) {
                    selectedSerialType = value
                    buildSerialTypeRow()
                    loadSerial(true)
                }
            }
            val params = ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.rightMargin = context.dp(8)
            b.serialTypeRow.addView(chip, params)
        }
    }

    private fun loadSerial(reset: Boolean) {
        val b = _binding ?: return
        if (serialLoading) return
        if (!reset && !serialHasMore) return
        serialLoading = true
        val targetPage = if (reset) 1 else serialPage + 1
        if (reset && serialItems.isEmpty()) {
            b.serialState.showLoading(getString(R.string.common_loading))
        }
        val day = selectedDay
        val type = selectedSerialType
        Async.run({ ApiClient.serialization(type, day, targetPage) }) { result ->
            serialLoading = false
            val bind = _binding ?: return@run
            bind.serialRefresh.isRefreshing = false
            result.onSuccess { pageResult ->
                if (reset) {
                    serialItems.clear()
                    serialPage = 1
                } else {
                    serialPage = targetPage
                }
                serialItems.addAll(pageResult.list)
                serialTotal = pageResult.total
                serialHasMore = pageResult.list.isNotEmpty() && serialItems.size < serialTotal
                serialAdapter.submit(serialItems)
                if (serialItems.isEmpty()) {
                    bind.serialState.showEmpty(getString(R.string.common_empty))
                } else {
                    bind.serialState.hide()
                }
            }.onFailure { error ->
                if (serialItems.isEmpty()) {
                    bind.serialState.showError(error.userMessage(requireContext()), getString(R.string.common_retry)) {
                        loadSerial(true)
                    }
                } else {
                    requireContext().toast(error.userMessage(requireContext()))
                }
            }
        }
    }

    private fun loadMoreSerial() {
        if (serialLoading || !serialHasMore || serialItems.isEmpty()) return
        loadSerial(false)
    }

    private fun openDetail(id: String) {
        val context = context ?: return
        startActivity(Intent(context, DetailActivity::class.java).putExtra(DetailActivity.EXTRA_ID, id))
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
