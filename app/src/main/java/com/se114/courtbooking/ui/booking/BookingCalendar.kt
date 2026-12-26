package com.se114.courtbooking.ui.booking

import com.se114.courtbooking.data.model.Booking
import com.se114.courtbooking.data.model.RecurringBooking
import com.se114.courtbooking.data.repository.BookingRepository
import com.se114.courtbooking.data.repository.CustomerSchedule
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

internal enum class BookingTab { UPCOMING, COMPLETED, CANCELLED }
internal enum class BookingKind { ALL, SINGLE, FIXED }

internal fun LocalDate.monday(): LocalDate = with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

/** A calendar row represents one occurrence. Its detail screen still belongs to the package. */
internal data class BookingSession(
    val booking: Booking,
    val details: Booking = booking,
    val weekdays: List<String> = emptyList(),
    val packageStartDate: String = "",
    val packageEndDate: String = "",
    val packageSessionCount: Int = 0,
    val isPackageSummary: Boolean = false
) {
    val day = BookingRepository.parseFlexibleDate(booking.bookingDate)
    val startMinutes = BookingRepository.timeToMinutes(booking.startTime) ?: 0
    val durationMinutes = BookingRepository.timeToMinutes(booking.startTime)?.let { start ->
        BookingRepository.timeToMinutes(booking.endTime)?.let { end -> (end - start).coerceAtLeast(0) }
    } ?: 0
    val fixed = !details.recurringBookingId.isNullOrBlank()
    val tab = when (booking.status) {
        "CANCELLED" -> BookingTab.CANCELLED
        "COMPLETED" -> BookingTab.COMPLETED
        "CONFIRMED", "PENDING" -> BookingTab.UPCOMING
        else -> null
    }
}

private fun RecurringBooking.asDetails() = Booking(
    id = id, bookingCode = bookingCode, customerId = customerId,
    facilityId = facilityId, facilityName = facilityName, courtId = courtId, courtName = courtName,
    bookingDate = BookingRepository.weekdaysDisplayLabel(daysOfWeek),
    startTime = startTime, endTime = endTime,
    durationHours = BookingRepository.durationHours(startTime, endTime),
    courtPrice = pricePerSession, totalAmount = totalAmount, status = status,
    paymentStatus = "PAID", recurringBookingId = id, createdAt = createdAt
)

private fun RecurringBooking.sessionCount(linkedCount: Int): Int {
    if (bookingIds.isNotEmpty()) return bookingIds.size
    if (linkedCount > 0) return linkedCount
    return BookingRepository.expandRecurringSessionDates(daysOfWeek, startDate, endDate).size
}

internal fun CustomerSchedule.sessions(): List<BookingSession> {
    val byId = packages.associateBy { it.id }
    val parents = packages.flatMap { group -> group.bookingIds.map { it to group.id } }.toMap()
    val details = packages.associate { it.id to it.asDetails() }
    val linkedCounts = bookings.mapNotNull {
        it.recurringBookingId?.takeIf(String::isNotBlank) ?: parents[it.id]
    }.groupingBy { it }.eachCount()
    val represented = mutableSetOf<String>()
    val result = bookings.mapTo(mutableListOf()) { booking ->
        val group = byId[booking.recurringBookingId?.takeIf(String::isNotBlank) ?: parents[booking.id]]
        if (group == null) {
            BookingSession(booking)
        } else {
            represented += group.id
            // A cancelled package must never show a stale active child as an upcoming session.
            val occurrence = if (group.status == "CANCELLED") booking.copy(status = "CANCELLED") else booking
            BookingSession(
                booking = occurrence,
                details = details.getValue(group.id),
                weekdays = group.daysOfWeek,
                packageStartDate = group.startDate,
                packageEndDate = group.endDate,
                packageSessionCount = group.sessionCount(linkedCounts[group.id] ?: 0)
            )
        }
    }
    // Older packages may only have a range and weekdays. Never re-create missing dates in a
    // package that has actual occurrences, e.g. a cancelled or skipped session.
    for (group in packages.filterNot { it.id in represented }) {
        val detail = details.getValue(group.id)
        val dates = BookingRepository.expandRecurringSessionDates(group.daysOfWeek, group.startDate, group.endDate)
        val count = group.sessionCount(dates.size)
        if (dates.isEmpty()) {
            result += BookingSession(
                booking = detail,
                details = detail,
                weekdays = group.daysOfWeek,
                packageStartDate = group.startDate,
                packageEndDate = group.endDate,
                packageSessionCount = count
            )
        }
        for (iso in dates) {
            val ended = group.status in listOf("PENDING", "CONFIRMED") && BookingRepository.isSlotEnded(iso, group.endTime)
            val occurrence = detail.copy(bookingDate = iso, status = if (ended) "COMPLETED" else group.status)
            result += BookingSession(
                booking = occurrence,
                details = detail,
                weekdays = group.daysOfWeek,
                packageStartDate = group.startDate,
                packageEndDate = group.endDate,
                packageSessionCount = count
            )
        }
    }
    return result.sortedWith(compareBy<BookingSession> { it.day == null }.thenBy { it.day }.thenBy { it.startMinutes })
}

internal fun CustomerSchedule.packageSessions(): List<BookingSession> {
    val parents = packages.flatMap { group -> group.bookingIds.map { it to group.id } }.toMap()
    val linkedCounts = bookings.mapNotNull {
        it.recurringBookingId?.takeIf(String::isNotBlank) ?: parents[it.id]
    }.groupingBy { it }.eachCount()
    return packages.map { group ->
        val detail = group.asDetails()
        val displayBooking = detail.copy(bookingDate = group.startDate.ifBlank { detail.bookingDate })
        BookingSession(
            booking = displayBooking,
            details = detail,
            weekdays = group.daysOfWeek,
            packageStartDate = group.startDate,
            packageEndDate = group.endDate,
            packageSessionCount = group.sessionCount(linkedCounts[group.id] ?: 0),
            isPackageSummary = true
        )
    }.sortedWith(compareBy<BookingSession> { it.day == null }.thenBy { it.day }.thenBy { it.startMinutes })
}

internal enum class CalendarViewMode { WEEK, MONTH }

internal data class BookingCalendar(
    val monday: LocalDate,
    val selected: LocalDate? = null,
    val tab: BookingTab = BookingTab.UPCOMING,
    val kind: BookingKind = BookingKind.ALL,
    val mode: CalendarViewMode = CalendarViewMode.WEEK,
    val month: LocalDate = monday.withDayOfMonth(1)
) {
    fun matches(session: BookingSession) = session.tab == tab && when (kind) {
        BookingKind.ALL -> true
        BookingKind.FIXED -> session.fixed
        BookingKind.SINGLE -> !session.fixed
    }

    fun week(sessions: List<BookingSession>, today: LocalDate): List<BookingSession> {
        val sunday = monday.plusDays(6)
        return sessions.filter { row ->
            matches(row) && (row.day?.let { it in monday..sunday } ?: (monday == today.monday()))
        }
    }

    fun monthSessions(sessions: List<BookingSession>, today: LocalDate): List<BookingSession> {
        val firstOfMonth = month.withDayOfMonth(1)
        val todayMonth = today.withDayOfMonth(1)
        return sessions.filter { row ->
            matches(row) && (row.day?.let { it.year == firstOfMonth.year && it.month == firstOfMonth.month }
                ?: (firstOfMonth == todayMonth))
        }
    }

    fun periodSessions(sessions: List<BookingSession>, today: LocalDate): List<BookingSession> =
        if (mode == CalendarViewMode.MONTH) monthSessions(sessions, today) else week(sessions, today)

    fun visible(week: List<BookingSession>) = if (selected == null) week else week.filter { it.day == selected }

    fun move(delta: Long): BookingCalendar = if (mode == CalendarViewMode.MONTH) {
        val nextMonth = month.withDayOfMonth(1).plusMonths(delta)
        copy(month = nextMonth, monday = nextMonth.monday(), selected = null)
    } else {
        val nextMonday = monday.plusWeeks(delta)
        copy(monday = nextMonday, month = nextMonday.withDayOfMonth(1), selected = null)
    }

    fun switchMode(target: CalendarViewMode, today: LocalDate): BookingCalendar {
        if (target == mode) return this
        return copy(
            mode = target,
            monday = today.monday(),
            month = today.withDayOfMonth(1),
            selected = null
        )
    }

    fun monthGridStart(): LocalDate = month.withDayOfMonth(1).monday()

    fun monthRowCount(): Int {
        val start = monthGridStart()
        val end = month.withDayOfMonth(month.lengthOfMonth())
        val days = java.time.temporal.ChronoUnit.DAYS.between(start, end).toInt() + 1
        return ((days + 6) / 7).coerceIn(4, 6)
    }

    fun toggleDay(day: LocalDate) = copy(selected = day.takeUnless { it == selected })

    fun focus(sessions: List<BookingSession>, today: LocalDate, preferToday: Boolean): BookingCalendar {
        val available = sessions.filter(::matches)
        val nearest = available.mapNotNull { it.day }.minByOrNull { kotlin.math.abs(it.toEpochDay() - today.toEpochDay()) }
        val week = if (available.any { it.day?.monday() == today.monday() || it.day == null }) today.monday()
            else nearest?.monday() ?: today.monday()
        val targetMonth = if (mode == CalendarViewMode.MONTH) {
            if (available.any { it.day?.withDayOfMonth(1) == today.withDayOfMonth(1) || it.day == null }) today.withDayOfMonth(1)
            else nearest?.withDayOfMonth(1) ?: today.withDayOfMonth(1)
        } else {
            week.withDayOfMonth(1)
        }
        return copy(
            monday = week,
            month = targetMonth,
            selected = today.takeIf { preferToday && available.any { row -> row.day == today } }
        )
    }
}
