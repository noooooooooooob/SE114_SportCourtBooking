package com.se114.courtbooking.ui.booking

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.view.LayoutInflater
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Booking
import com.se114.courtbooking.data.repository.BookingRepository
import com.se114.courtbooking.databinding.ActivityMyBookingsBinding
import com.se114.courtbooking.databinding.ItemWeekDayBinding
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
    private val days = List(7) { offset ->
        ItemWeekDayBinding.inflate(LayoutInflater.from(context), binding.weekDays, true).apply {
            root.setOnClickListener { select(calendar.toggleDay(calendar.monday.plusDays(offset.toLong()))) }
        }
    }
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
    private var calendar = initial ?: BookingCalendar(today.monday())
    private var autoFocus = initial == null
    private var isLoading = true
    private var failed = false
    val selection get() = calendar.takeUnless { autoFocus }

    init {
        binding.rvBookings.layoutManager = LinearLayoutManager(context)
        binding.rvBookings.adapter = adapter
        binding.previousWeek.setOnClickListener { select(calendar.move(-1)) }
        binding.nextWeek.setOnClickListener { select(calendar.move(1)) }
        binding.filterType.setOnClickListener { showTypes() }
        tabs.forEach { (view, tab) ->
            view.setOnClickListener {
                select(calendar.copy(tab = tab).focus(sessions, today, preferToday = false))
            }
        }
        render()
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

    fun show(items: List<BookingSession>, now: LocalDate) {
        isLoading = false
        failed = false
        sessions = items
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
        if (!keepSessions) sessions = emptyList()
        render()
    }

    fun cancelled(id: String) {
        sessions = sessions.map { row ->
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
        val week = calendar.week(sessions, today)
        val visible = calendar.visible(week)
        val start = calendar.monday
        val end = start.plusDays(6)
        month.text = if (start.month == end.month) {
            context.getString(R.string.schedule_month, start.monthValue, start.year)
        } else {
            "${start.format(dayMonth)} – ${end.format(dayMonth)}"
        }
        val active = calendar.kind != BookingKind.ALL
        filterType.setBackgroundResource(if (active) R.drawable.bg_week_date else R.drawable.bg_night_filter)
        filterType.imageTintList = ColorStateList.valueOf(
            context.getColor(if (active) R.color.night_on_accent else R.color.night_accent)
        )
        val kind = kinds.first { it.first == calendar.kind }.second
        filterType.contentDescription = context.getString(R.string.schedule_filter_description, kind)
        tabs.forEach { (button, tab) -> button.isSelected = tab == calendar.tab }
        days.forEachIndexed { index, day ->
            val date = start.plusDays(index.toLong())
            bindDay(day, date, week.count { it.day == date })
        }
        period.text = calendar.selected?.label(context, today) ?: when (start) {
            today.monday() -> context.getString(R.string.schedule_current)
            today.monday().minusWeeks(1) -> context.getString(R.string.schedule_previous)
            today.monday().plusWeeks(1) -> context.getString(R.string.schedule_next)
            else -> "${start.format(dayMonth)} – ${end.format(dayMonth)}"
        }
        val singleDay = calendar.selected != null
        summary.text = if (singleDay) context.getString(R.string.schedule_whole_week) else totals(week)
        summary.setTextColor(context.getColor(if (singleDay) R.color.night_accent else R.color.home_muted))
        summary.setTypeface(null, if (singleDay) Typeface.BOLD else Typeface.NORMAL)
        summary.setOnClickListener { select(calendar.copy(selected = null)) }
        summary.isClickable = singleDay
        summary.isFocusable = singleDay
        adapter.show(visible, today)
        loading.isVisible = isLoading && visible.isEmpty()
        layoutEmpty.isVisible = visible.isEmpty() && !isLoading
        if (layoutEmpty.isVisible) showEmpty(singleDay)
    }

    private fun bindDay(view: ItemWeekDayBinding, date: LocalDate, count: Int) = with(view) {
        val selected = calendar.selected == date
        val lit = selected || (calendar.selected == null && date == today)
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
        emptyMessage.setText(when {
            failed -> R.string.schedule_error
            singleDay -> R.string.schedule_empty_day
            else -> R.string.schedule_empty_week
        })
        val nearest = calendar.focus(sessions, today, preferToday = false)
        val action = when {
            failed -> R.string.court_search_retry
            singleDay -> R.string.schedule_whole_week
            sessions.any(calendar::matches) && nearest.monday != calendar.monday -> R.string.schedule_nearest
            calendar.kind != BookingKind.ALL -> R.string.schedule_clear
            else -> null
        }
        emptyAction.isVisible = action != null
        if (action != null) {
            emptyAction.setText(action)
            emptyAction.setOnClickListener {
                when (action) {
                    R.string.court_search_retry -> retry()
                    R.string.schedule_whole_week -> select(calendar.copy(selected = null))
                    R.string.schedule_clear -> select(calendar.copy(kind = BookingKind.ALL))
                    else -> select(nearest)
                }
            }
        }
    }
}
