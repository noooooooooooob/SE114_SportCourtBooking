package com.se114.courtbooking.ui.court

import android.graphics.Typeface
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.widget.ListPopupWindow
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Facility
import com.se114.courtbooking.databinding.ItemTimeSlotBinding
import java.text.Collator
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId

internal data class SearchTimeSlot(val startTime: String, val endTime: String) {
    val label: String get() = "$startTime - $endTime"
}

internal fun formatSearchTimeRanges(ranges: List<SearchTimeSlot>): String =
    ranges.joinToString(", ") { it.label }

internal fun showCourtTimeSlotPicker(
    anchor: View,
    selectedDate: LocalDate?,
    selectedRanges: List<SearchTimeSlot>,
    matchWholeRange: Boolean,
    onSelected: (List<SearchTimeSlot>, Boolean) -> Unit
) {
    val context = anchor.context
    val density = context.resources.displayMetrics.density
    val dp: (Int) -> Int = { (it * density).toInt() }
    val zone = ZoneId.of("Asia/Ho_Chi_Minh")
    val today = LocalDate.now(zone)
    val isTodaySelected = selectedDate == today
    val nowTime = LocalTime.now(zone)
    val nowMinutes = nowTime.hour * 60 + nowTime.minute
    var wholeRangeMode = matchWholeRange

    data class SlotCell(val index: Int, val startMin: Int, val startTime: String, val endTime: String, val isPast: Boolean) {
        val label: String get() = "$startTime - $endTime"
    }

    val slots = mutableListOf<SlotCell>()
    var curMin = 5 * 60 + 30
    var idx = 0
    while (curMin + 30 <= 23 * 60) {
        val sH = curMin / 60
        val sM = curMin % 60
        val eMin = curMin + 30
        val eH = eMin / 60
        val eM = eMin % 60
        slots.add(
            SlotCell(
                index = idx++,
                startMin = curMin,
                startTime = "%02d:%02d".format(sH, sM),
                endTime = "%02d:%02d".format(eH, eM),
                isPast = isTodaySelected && curMin <= nowMinutes
            )
        )
        curMin = eMin
    }

    val selectedIndices = sortedSetOf<Int>()
    selectedRanges.forEach { range ->
        val startIdx = slots.indexOfFirst { it.startTime == range.startTime }
        val endIdx = slots.indexOfLast { it.endTime == range.endTime }
        if (startIdx >= 0 && endIdx >= startIdx) {
            for (i in startIdx..endIdx) {
                if (!slots[i].isPast) selectedIndices.add(i)
            }
        }
    }

    fun buildMergedRanges(): List<SearchTimeSlot> {
        if (selectedIndices.isEmpty()) return emptyList()
        val result = mutableListOf<SearchTimeSlot>()
        var blockStart = selectedIndices.first()
        var blockEnd = blockStart
        for (i in selectedIndices.drop(1)) {
            if (i == blockEnd + 1) {
                blockEnd = i
            } else {
                result.add(SearchTimeSlot(slots[blockStart].startTime, slots[blockEnd].endTime))
                blockStart = i
                blockEnd = i
            }
        }
        result.add(SearchTimeSlot(slots[blockStart].startTime, slots[blockEnd].endTime))
        return result
    }

    val container = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundResource(R.drawable.bg_night_panel)
        setPadding(dp(12), dp(12), dp(12), dp(10))
        elevation = dp(8).toFloat()
    }

    val headerRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(4), 0, dp(4), dp(8))
    }
    val tvTitle = TextView(context).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        text = context.getString(R.string.court_search_time_slot)
        setTextColor(ContextCompat.getColor(context, R.color.court_ink))
        textSize = 15f
        setTypeface(null, Typeface.BOLD)
    }
    val tvRange = TextView(context).apply {
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(10)
        }
        gravity = Gravity.END
        maxLines = 2
        setTextColor(ContextCompat.getColor(context, R.color.night_accent))
        textSize = 12f
        setTypeface(null, Typeface.BOLD)
    }
    headerRow.addView(tvTitle)
    headerRow.addView(tvRange)
    container.addView(headerRow)

    val modeToggle = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setBackgroundResource(R.drawable.bg_mode_toggle)
        setPadding(dp(2), dp(2), dp(2), dp(2))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(34)
        ).apply {
            bottomMargin = dp(8)
        }
    }
    val btnSmallMode = TextView(context).apply {
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        gravity = Gravity.CENTER
        text = context.getString(R.string.court_search_slot_mode_small)
        textSize = 12f
        setTypeface(null, Typeface.BOLD)
    }
    val btnLargeMode = TextView(context).apply {
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        gravity = Gravity.CENTER
        text = context.getString(R.string.court_search_slot_mode_large)
        textSize = 12f
        setTypeface(null, Typeface.BOLD)
    }
    modeToggle.addView(btnSmallMode)
    modeToggle.addView(btnLargeMode)
    container.addView(modeToggle)

    fun renderModeToggle() {
        if (wholeRangeMode) {
            btnLargeMode.setBackgroundResource(R.drawable.bg_mode_toggle_active)
            btnLargeMode.setTextColor(ContextCompat.getColor(context, R.color.night_on_accent))
            btnSmallMode.background = null
            btnSmallMode.setTextColor(ContextCompat.getColor(context, R.color.home_muted))
        } else {
            btnSmallMode.setBackgroundResource(R.drawable.bg_mode_toggle_active)
            btnSmallMode.setTextColor(ContextCompat.getColor(context, R.color.night_on_accent))
            btnLargeMode.background = null
            btnLargeMode.setTextColor(ContextCompat.getColor(context, R.color.home_muted))
        }
    }
    renderModeToggle()
    btnSmallMode.setOnClickListener {
        wholeRangeMode = false
        renderModeToggle()
    }
    btnLargeMode.setOnClickListener {
        wholeRangeMode = true
        renderModeToggle()
    }

    fun refreshRangeLabel() {
        val merged = buildMergedRanges()
        tvRange.text = if (merged.isEmpty()) {
            context.getString(R.string.court_search_any_time_slot)
        } else {
            formatSearchTimeRanges(merged)
        }
    }
    refreshRangeLabel()

    lateinit var slotAdapter: RecyclerView.Adapter<RecyclerView.ViewHolder>
    val recycler = RecyclerView(context).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(250)
        )
        layoutManager = GridLayoutManager(context, 3)
        overScrollMode = View.OVER_SCROLL_NEVER
    }

    slotAdapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        inner class Holder(val b: ItemTimeSlotBinding) : RecyclerView.ViewHolder(b.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
            Holder(ItemTimeSlotBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun getItemCount() = slots.size

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val b = (holder as Holder).b
            val cell = slots[position]
            b.showTimeSlot(cell.label, cell.index in selectedIndices, cell.isPast)
            b.cardSlot.setOnClickListener {
                if (cell.isPast) {
                    Toast.makeText(context, "Khung giờ này đã qua!", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                if (cell.index in selectedIndices) {
                    selectedIndices.remove(cell.index)
                } else {
                    selectedIndices.add(cell.index)
                }
                refreshRangeLabel()
                notifyItemChanged(position)
            }
        }
    }
    recycler.adapter = slotAdapter
    container.addView(recycler)

    val footerRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(8)
        }
    }
    val btnAny = TextView(context).apply {
        text = context.getString(R.string.court_search_any_time_slot)
        setTextColor(ContextCompat.getColor(context, R.color.court_muted))
        textSize = 13f
        setTypeface(null, Typeface.BOLD)
        setPadding(dp(12), dp(8), dp(12), dp(8))
    }
    val btnApply = MaterialButton(context).apply {
        text = context.getString(R.string.court_search_apply)
        isAllCaps = false
        textSize = 13f
        setTypeface(null, Typeface.BOLD)
        setTextColor(ContextCompat.getColor(context, R.color.night_on_accent))
        backgroundTintList = ContextCompat.getColorStateList(context, R.color.night_accent)
        cornerRadius = dp(18)
        minHeight = dp(38)
        setPadding(dp(16), 0, dp(16), 0)
    }
    footerRow.addView(btnAny)
    footerRow.addView(btnApply)
    container.addView(footerRow)

    val maxPopupWidth = (context.resources.displayMetrics.widthPixels - dp(36)).coerceAtLeast(dp(300))
    val popupWidth = minOf(maxOf(anchor.width * 2 + dp(8), dp(320)), maxPopupWidth)
    val popup = PopupWindow(container, popupWidth, ViewGroup.LayoutParams.WRAP_CONTENT, true).apply {
        isOutsideTouchable = true
        elevation = dp(8).toFloat()
    }

    btnAny.setOnClickListener {
        popup.dismiss()
        onSelected(emptyList(), wholeRangeMode)
    }
    btnApply.setOnClickListener {
        popup.dismiss()
        onSelected(buildMergedRanges(), wholeRangeMode)
    }

    val xOffset = -(popupWidth - anchor.width)
    popup.showAsDropDown(anchor, xOffset, dp(6))
}

/** Dùng chung hộp chọn ngày và khu vực dạng sổ xuống cho màn Tìm sân. */
internal fun showCourtDatePicker(anchor: View, selected: LocalDate?, onSelected: (LocalDate?) -> Unit) {
    val context = anchor.context
    val density = context.resources.displayMetrics.density
    val dp: (Int) -> Int = { (it * density).toInt() }
    val today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"))
    var currentMonth = YearMonth.from(selected?.coerceAtLeast(today) ?: today)
    val minMonth = YearMonth.from(today)

    val container = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundResource(R.drawable.bg_night_panel)
        setPadding(dp(14), dp(12), dp(14), dp(10))
        elevation = dp(8).toFloat()
    }

    val headerRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val btnPrev = ImageButton(context).apply {
        layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
        setImageResource(R.drawable.ic_week_previous)
        background = ContextCompat.getDrawable(context, R.drawable.bg_night_filter)
        imageTintList = ContextCompat.getColorStateList(context, R.color.court_ink)
        contentDescription = context.getString(R.string.schedule_previous)
    }
    val tvMonth = TextView(context).apply {
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        gravity = Gravity.CENTER
        setTextColor(ContextCompat.getColor(context, R.color.court_ink))
        textSize = 15f
        setTypeface(null, Typeface.BOLD)
    }
    val btnNext = ImageButton(context).apply {
        layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
        setImageResource(R.drawable.ic_court_next)
        background = ContextCompat.getDrawable(context, R.drawable.bg_night_filter)
        imageTintList = ContextCompat.getColorStateList(context, R.color.court_ink)
        contentDescription = context.getString(R.string.schedule_next)
    }
    headerRow.addView(btnPrev)
    headerRow.addView(tvMonth)
    headerRow.addView(btnNext)
    container.addView(headerRow)

    val calendarView = MonthCalendarView(context).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(8)
        }
    }
    container.addView(calendarView)

    val footerRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.END
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(6)
        }
    }
    val btnAnyDate = TextView(context).apply {
        text = context.getString(R.string.court_search_any_date)
        setTextColor(ContextCompat.getColor(context, R.color.night_accent))
        textSize = 13f
        setTypeface(null, Typeface.BOLD)
        setPadding(dp(10), dp(8), dp(10), dp(8))
    }
    footerRow.addView(btnAnyDate)
    container.addView(footerRow)

    val popupWidth = maxOf(anchor.width * 2, dp(312))
    val popup = PopupWindow(container, popupWidth, ViewGroup.LayoutParams.WRAP_CONTENT, true).apply {
        isOutsideTouchable = true
        elevation = dp(8).toFloat()
    }

    val allWeekdays = setOf(1, 2, 3, 4, 5, 6, 7)
    fun renderMonth() {
        tvMonth.text = context.getString(R.string.schedule_month, currentMonth.monthValue, currentMonth.year)
        val canGoPrev = currentMonth.isAfter(minMonth)
        btnPrev.isEnabled = canGoPrev
        btnPrev.alpha = if (canGoPrev) 1f else 0.35f
        calendarView.display(currentMonth, selected, selected, allWeekdays)
    }

    btnPrev.setOnClickListener {
        if (currentMonth.isAfter(minMonth)) {
            currentMonth = currentMonth.minusMonths(1)
            renderMonth()
        }
    }
    btnNext.setOnClickListener {
        currentMonth = currentMonth.plusMonths(1)
        renderMonth()
    }
    calendarView.onMonthSwiped = { delta ->
        val next = currentMonth.plusMonths(delta)
        if (!next.isBefore(minMonth)) {
            currentMonth = next
            renderMonth()
        }
    }
    calendarView.onDateSelected = { picked ->
        popup.dismiss()
        onSelected(picked)
    }
    btnAnyDate.setOnClickListener {
        popup.dismiss()
        onSelected(null)
    }

    renderMonth()
    popup.showAsDropDown(anchor, 0, dp(6))
}

internal fun showCourtDistrictPicker(
    anchor: View,
    facilities: List<Facility>,
    selected: String?,
    onSelected: (String?) -> Unit
) {
    val context = anchor.context
    val districts = facilities.map { it.resolvedDistrict() }.filter { it.isNotBlank() }.distinct()
        .sortedWith(Collator.getInstance(vietnameseLocale))
    val labels = listOf(context.getString(R.string.court_search_all_districts)) + districts
    val selectedIndex = districts.indexOf(selected) + 1
    showCourtDropdown(anchor, labels, selectedIndex) { index ->
        onSelected(districts.getOrNull(index - 1))
    }
}

internal fun showCourtDropdown(
    anchor: View,
    items: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit
) {
    val context = anchor.context
    val density = context.resources.displayMetrics.density
    val popup = ListPopupWindow(context)
    val adapter = object : ArrayAdapter<String>(context, android.R.layout.simple_list_item_1, items) {
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = (convertView as? TextView) ?: TextView(context).apply {
                val h = (16 * density).toInt()
                val v = (12 * density).toInt()
                setPadding(h, v, h, v)
                textSize = 14f
            }
            val isSelected = position == selectedIndex
            view.text = if (isSelected) "✓  ${items[position]}" else items[position]
            view.setTextColor(
                ContextCompat.getColor(context, if (isSelected) R.color.night_accent else R.color.court_ink)
            )
            view.setTypeface(null, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
            return view
        }
    }
    popup.setAdapter(adapter)
    popup.anchorView = anchor
    popup.isModal = true
    popup.setBackgroundDrawable(ContextCompat.getDrawable(context, R.drawable.bg_night_panel))
    popup.width = maxOf(anchor.width, (210 * density).toInt())
    popup.verticalOffset = (6 * density).toInt()
    popup.setOnItemClickListener { _, _, position, _ ->
        popup.dismiss()
        onSelected(position)
    }
    popup.show()
}
