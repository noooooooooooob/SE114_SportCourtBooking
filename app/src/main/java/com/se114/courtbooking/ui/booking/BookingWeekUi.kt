package com.se114.courtbooking.ui.booking

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.transition.ChangeBounds
import android.transition.Fade
import android.transition.TransitionManager
import android.transition.TransitionSet
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Booking
import com.se114.courtbooking.data.repository.BookingRepository
import com.se114.courtbooking.databinding.ActivityMyBookingsBinding
import com.se114.courtbooking.databinding.ItemWeekDayBinding
import java.time.DayOfWeek
import java.time.LocalDate

/** The view owns the day controls and the current filters. Paging never triggers another read. */
internal class BookingWeekUi(
    private val binding: ActivityMyBookingsBinding,
    initial: BookingCalendar?,
    private var today: LocalDate,
    private val retry: () -> Unit,
    open: (Booking) -> Unit
) {
    private val context = binding.root.context
    private val adapter = BookingAdapter(open)
    private val featuredAdapter = FeaturedPackageAdapter(open)
    private val featuredSnap = PagerSnapHelper()
    private val featuredLayoutManager = LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)
    private var featuredCount = 0
    private val days = List(7) { offset ->
        ItemWeekDayBinding.inflate(LayoutInflater.from(context), binding.weekDays, true).apply {
            root.setOnClickListener { select(calendar.toggleDay(calendar.monday.plusDays(offset.toLong()))) }
        }
    }
    private val monthRows: List<LinearLayout>
    private val monthCells: List<ItemWeekDayBinding>

    init {
        val inflater = LayoutInflater.from(context)
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = (4 * context.resources.displayMetrics.density).toInt()
            }
        }
        DayOfWeek.entries.forEach { dayOfWeek ->
            headerRow.addView(TextView(context).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                gravity = Gravity.CENTER
                text = BookingRepository.weekdayCodeForDayOfWeek(dayOfWeek)
                textSize = 11f
                setTypeface(null, Typeface.BOLD)
                setTextColor(context.getColor(R.color.home_muted))
            })
        }
        binding.monthGrid.addView(headerRow)

        val rows = mutableListOf<LinearLayout>()
        val cells = mutableListOf<ItemWeekDayBinding>()
        repeat(6) { rowIndex ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            binding.monthGrid.addView(row)
            rows.add(row)
            repeat(7) { colIndex ->
                val cellIndex = rowIndex * 7 + colIndex
                val cell = ItemWeekDayBinding.inflate(inflater, row, true).apply {
                    weekday.isVisible = false
                    root.setOnClickListener {
                        val date = calendar.monthGridStart().plusDays(cellIndex.toLong())
                        if (date.month != calendar.month.month || date.year != calendar.month.year) {
                            select(calendar.copy(month = date.withDayOfMonth(1), monday = date.monday(), selected = date))
                        } else {
                            select(calendar.toggleDay(date))
                        }
                    }
                }
                cells.add(cell)
            }
        }
        monthRows = rows
        monthCells = cells
    }

    private val kindButtons = mapOf(
        binding.btnKindAll to BookingKind.ALL,
        binding.btnKindSingle to BookingKind.SINGLE,
        binding.btnKindFixed to BookingKind.FIXED
    )
    private val tabs = mapOf(
        binding.tabUpcoming to BookingTab.UPCOMING,
        binding.tabCompleted to BookingTab.COMPLETED,
        binding.tabCancelled to BookingTab.CANCELLED
    )
    private val kinds = listOf(
        BookingKind.ALL to context.getString(R.string.schedule_all),
        BookingKind.SINGLE to context.getString(R.string.schedule_single),
        BookingKind.FIXED to context.getString(R.string.schedule_fixed)
    )
    private var sessions = emptyList<BookingSession>()
    private var packages = emptyList<BookingSession>()
    private var calendar = initial ?: BookingCalendar(today.monday())
    private var autoFocus = initial == null
    private var isLoading = true
    private var failed = false
    val selection get() = calendar.takeUnless { autoFocus }

    init {
        binding.rvFeatured.layoutManager = featuredLayoutManager
        binding.rvFeatured.adapter = featuredAdapter
        featuredSnap.attachToRecyclerView(binding.rvFeatured)
        binding.rvFeatured.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                if (e.action == MotionEvent.ACTION_DOWN) {
                    rv.parent?.requestDisallowInterceptTouchEvent(true)
                }
                return false
            }
        })
        binding.rvFeatured.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                val snapView = featuredSnap.findSnapView(featuredLayoutManager) ?: return
                val position = featuredLayoutManager.getPosition(snapView)
                if (position >= 0) updateFeaturedDots(featuredCount, position)
            }
        })
        binding.rvBookings.layoutManager = LinearLayoutManager(context)
        binding.rvBookings.adapter = adapter
        binding.previousWeek.setOnClickListener { select(calendar.move(-1)) }
        binding.nextWeek.setOnClickListener { select(calendar.move(1)) }
        binding.btnModeWeek.setOnClickListener { switchCalendarMode(CalendarViewMode.WEEK) }
        binding.btnModeMonth.setOnClickListener { switchCalendarMode(CalendarViewMode.MONTH) }
        kindButtons.forEach { (view, kind) ->
            view.setOnClickListener { select(calendar.copy(kind = kind)) }
        }
        tabs.forEach { (view, tab) ->
            view.setOnClickListener {
                select(calendar.copy(tab = tab).focus(sessions, today, preferToday = false))
            }
        }
        render()
    }

    private fun switchCalendarMode(target: CalendarViewMode) {
        if (calendar.mode == target) return
        val transition = TransitionSet().apply {
            ordering = TransitionSet.ORDERING_TOGETHER
            addTransition(ChangeBounds())
            addTransition(Fade(Fade.IN))
            addTransition(Fade(Fade.OUT))
            duration = 260L
            interpolator = PathInterpolator(0.22f, 1f, 0.36f, 1f)
        }
        TransitionManager.beginDelayedTransition(binding.bookingsRoot, transition)
        select(calendar.switchMode(target, today))
    }

    private fun select(value: BookingCalendar) {
        calendar = value
        autoFocus = false
        render()
    }

    fun loading() {
        isLoading = true
        failed = false
        render()
    }

    fun show(items: List<BookingSession>, now: LocalDate, packageItems: List<BookingSession> = emptyList()) {
        isLoading = false
        failed = false
        sessions = items
        packages = packageItems
        if (autoFocus || (today != now && calendar.selected == today)) {
            calendar = calendar.focus(sessions, now, preferToday = true)
            autoFocus = false
        }
        today = now
        render()
    }

    fun failed(keepSessions: Boolean = false) {
        failed = true
        isLoading = false
        if (!keepSessions) {
            sessions = emptyList()
            packages = emptyList()
        }
        render()
    }

    fun cancelled(id: String) {
        sessions = sessions.map { row ->
            if (row.details.id == id || row.booking.id == id) row.copy(
                booking = row.booking.copy(status = "CANCELLED"),
                details = row.details.copy(status = "CANCELLED")
            ) else row
        }
        packages = packages.map { row ->
            if (row.details.id == id || row.booking.id == id) row.copy(
                booking = row.booking.copy(status = "CANCELLED"),
                details = row.details.copy(status = "CANCELLED")
            ) else row
        }
        render()
    }

    private fun showTypes() {
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.schedule_filter)
            .setSingleChoiceItems(
                kinds.map { it.second }.toTypedArray(),
                kinds.indexOfFirst { it.first == calendar.kind }
            ) { dialog, index ->
                select(calendar.copy(kind = kinds[index].first))
                dialog.dismiss()
            }
            .show()
    }

    private fun render() = with(binding) {
        val isMonth = calendar.mode == CalendarViewMode.MONTH
        val periodSessions = calendar.periodSessions(sessions, today)
        val start = calendar.monday
        val end = start.plusDays(6)

        weekDays.isVisible = !isMonth
        monthGrid.isVisible = isMonth

        if (isMonth) {
            btnModeMonth.setBackgroundResource(R.drawable.bg_mode_toggle_active)
            btnModeMonth.setTextColor(context.getColor(R.color.night_on_accent))
            btnModeWeek.background = null
            btnModeWeek.setTextColor(context.getColor(R.color.home_muted))
            month.text = context.getString(R.string.schedule_month, calendar.month.monthValue, calendar.month.year)
        } else {
            btnModeWeek.setBackgroundResource(R.drawable.bg_mode_toggle_active)
            btnModeWeek.setTextColor(context.getColor(R.color.night_on_accent))
            btnModeMonth.background = null
            btnModeMonth.setTextColor(context.getColor(R.color.home_muted))
            month.text = if (start.month == end.month) {
                context.getString(R.string.schedule_month, start.monthValue, start.year)
            } else {
                "${start.format(dayMonth)} – ${end.format(dayMonth)}"
            }
        }

        kindButtons.forEach { (button, kind) ->
            val selectedKind = kind == calendar.kind
            if (selectedKind) {
                button.setBackgroundResource(R.drawable.bg_mode_toggle_active)
                button.setTextColor(context.getColor(R.color.night_on_accent))
            } else {
                button.background = null
                button.setTextColor(context.getColor(R.color.home_muted))
            }
        }
        tabs.forEach { (button, tab) -> button.isSelected = tab == calendar.tab }

        if (isMonth) {
            val gridStart = calendar.monthGridStart()
            val rowCount = calendar.monthRowCount()
            monthRows.forEachIndexed { rowIndex, row -> row.isVisible = rowIndex < rowCount }
            monthCells.forEachIndexed { index, cell ->
                if (index < rowCount * 7) {
                    val date = gridStart.plusDays(index.toLong())
                    val inMonth = date.month == calendar.month.month && date.year == calendar.month.year
                    bindDay(cell, date, periodSessions.count { it.day == date }, inMonth)
                }
            }
        } else {
            days.forEachIndexed { index, day ->
                val date = start.plusDays(index.toLong())
                bindDay(day, date, periodSessions.count { it.day == date })
            }
        }

        val visible = calendar.visible(periodSessions)

        val featuredPackages = if (calendar.tab == BookingTab.UPCOMING) {
            packages.filter { it.tab == BookingTab.UPCOMING }
        } else {
            emptyList()
        }
        featuredCount = featuredPackages.size
        rvFeatured.isVisible = featuredPackages.isNotEmpty()
        featuredDots.isVisible = featuredPackages.size > 1
        if (featuredPackages.isNotEmpty()) {
            featuredAdapter.show(featuredPackages)
            val snapView = featuredSnap.findSnapView(featuredLayoutManager)
            val currentPos = snapView?.let { featuredLayoutManager.getPosition(it) }?.coerceIn(0, featuredPackages.lastIndex) ?: 0
            updateFeaturedDots(featuredPackages.size, currentPos)
        }

        period.text = calendar.selected?.label(context, today) ?: if (isMonth) {
            context.getString(R.string.schedule_month, calendar.month.monthValue, calendar.month.year)
        } else {
            when (start) {
                today.monday() -> context.getString(R.string.schedule_current)
                today.monday().minusWeeks(1) -> context.getString(R.string.schedule_previous)
                today.monday().plusWeeks(1) -> context.getString(R.string.schedule_next)
                else -> "${start.format(dayMonth)} – ${end.format(dayMonth)}"
            }
        }

        val singleDay = calendar.selected != null
        val wholePeriodLabel = if (isMonth) R.string.schedule_whole_month else R.string.schedule_whole_week
        summary.text = if (singleDay) context.getString(wholePeriodLabel) else totals(periodSessions)
        summary.setTextColor(context.getColor(if (singleDay) R.color.night_accent else R.color.home_muted))
        summary.setTypeface(null, if (singleDay) Typeface.BOLD else Typeface.NORMAL)
        summary.setOnClickListener { select(calendar.copy(selected = null)) }
        summary.isClickable = singleDay
        summary.isFocusable = singleDay
        adapter.show(visible, today, useFeatureCard = featuredPackages.isEmpty())
        loading.isVisible = isLoading && visible.isEmpty()
        layoutEmpty.isVisible = visible.isEmpty() && !isLoading
        if (layoutEmpty.isVisible) showEmpty(singleDay)
    }

    private fun bindDay(
        view: ItemWeekDayBinding,
        date: LocalDate,
        count: Int,
        inCurrentMonth: Boolean = true
    ) = with(view) {
        val selected = calendar.selected == date
        val lit = selected || (calendar.selected == null && date == today)
        root.alpha = if (inCurrentMonth) 1f else 0.34f
        root.isSelected = selected
        root.setBackgroundResource(if (selected) R.drawable.bg_week_day else 0)
        weekday.text = BookingRepository.weekdayCodeForDayOfWeek(date.dayOfWeek)
        weekday.setTextColor(context.getColor(if (lit) R.color.night_accent else R.color.home_muted))
        number.text = date.dayOfMonth.toString()
        number.setTextColor(context.getColor(if (lit) R.color.night_on_accent else R.color.home_ink))
        number.setBackgroundResource(when {
            lit -> R.drawable.bg_week_date
            date == today -> R.drawable.bg_week_today
            else -> 0
        })
        dot.alpha = if (!selected && count > 0) 1f else 0f
        val dotColorRes = when (calendar.tab) {
            BookingTab.UPCOMING -> R.color.night_accent
            BookingTab.COMPLETED -> R.color.booking_status_completed_text
            BookingTab.CANCELLED -> R.color.booking_status_cancelled_text
        }
        dot.backgroundTintList = ColorStateList.valueOf(context.getColor(dotColorRes))
        root.contentDescription = date.label(context, today) + ", " + context.getString(R.string.schedule_count, count)
    }

    private fun totals(week: List<BookingSession>): String {
        if (week.isEmpty()) return ""
        val minutes = week.sumOf { it.durationMinutes }
        val duration = listOfNotNull(
            (minutes / 60).takeIf { it > 0 }?.let { context.getString(R.string.schedule_hours, it) },
            (minutes % 60).takeIf { it > 0 }?.let { context.getString(R.string.schedule_minutes, it) }
        ).joinToString(" ")
        val count = context.getString(R.string.schedule_count, week.size)
        return if (duration.isEmpty()) count else "$count · $duration"
    }

    private fun showEmpty(singleDay: Boolean) = with(binding) {
        val isMonth = calendar.mode == CalendarViewMode.MONTH
        emptyMessage.setText(when {
            failed -> R.string.schedule_error
            singleDay -> R.string.schedule_empty_day
            isMonth -> R.string.schedule_empty_month
            else -> R.string.schedule_empty_week
        })
        val nearest = calendar.focus(sessions, today, preferToday = false)
        val hasDifferentPeriod = if (isMonth) nearest.month != calendar.month else nearest.monday != calendar.monday
        val action = when {
            failed -> R.string.court_search_retry
            singleDay -> if (isMonth) R.string.schedule_whole_month else R.string.schedule_whole_week
            sessions.any(calendar::matches) && hasDifferentPeriod -> R.string.schedule_nearest
            calendar.kind != BookingKind.ALL -> R.string.schedule_clear
            else -> null
        }
        emptyAction.isVisible = action != null
        if (action != null) {
            emptyAction.setText(action)
            emptyAction.setOnClickListener {
                when (action) {
                    R.string.court_search_retry -> retry()
                    R.string.schedule_whole_week, R.string.schedule_whole_month -> select(calendar.copy(selected = null))
                    R.string.schedule_clear -> select(calendar.copy(kind = BookingKind.ALL))
                    else -> select(nearest)
                }
            }
        }
    }

    private fun updateFeaturedDots(count: Int, activeIndex: Int) {
        val container = binding.featuredDots
        if (count <= 1) {
            container.removeAllViews()
            return
        }
        val density = context.resources.displayMetrics.density
        val dotSize = (6 * density).toInt()
        val activeWidth = (18 * density).toInt()
        val gap = (5 * density).toInt()
        if (container.childCount != count) {
            container.removeAllViews()
            repeat(count) {
                container.addView(View(context).apply {
                    setBackgroundResource(R.drawable.bg_week_dot)
                })
            }
        }
        for (i in 0 until count) {
            val dot = container.getChildAt(i)
            val isActive = i == activeIndex
            val lp = LinearLayout.LayoutParams(if (isActive) activeWidth else dotSize, dotSize).apply {
                marginStart = gap / 2
                marginEnd = gap / 2
            }
            dot.layoutParams = lp
            dot.alpha = if (isActive) 1f else 0.28f
        }
    }
}
