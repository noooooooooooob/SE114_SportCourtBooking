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
    val weekdays: List<String> = emptyList()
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

internal fun CustomerSchedule.sessions(): List<BookingSession> {
    val byId = packages.associateBy { it.id }
    val parents = packages.flatMap { group -> group.bookingIds.map { it to group.id } }.toMap()
    val details = packages.associate { it.id to it.asDetails() }
    val represented = mutableSetOf<String>()
    val result = bookings.mapTo(mutableListOf()) { booking ->
        val group = byId[booking.recurringBookingId?.takeIf(String::isNotBlank) ?: parents[booking.id]]
        if (group == null) {
            BookingSession(booking)
        } else {
            represented += group.id
            // A cancelled package must never show a stale active child as an upcoming session.
            val occurrence = if (group.status == "CANCELLED") booking.copy(status = "CANCELLED") else booking
            BookingSession(occurrence, details.getValue(group.id), group.daysOfWeek)
        }
    }
    // Older packages may only have a range and weekdays. Never re-create missing dates in a
    // package that has actual occurrences, e.g. a cancelled or skipped session.
    for (group in packages.filterNot { it.id in represented }) {
        val detail = details.getValue(group.id)
        val dates = BookingRepository.expandRecurringSessionDates(group.daysOfWeek, group.startDate, group.endDate)
        if (dates.isEmpty()) result += BookingSession(detail, detail, group.daysOfWeek)
        for (iso in dates) {
            val ended = group.status in listOf("PENDING", "CONFIRMED") && BookingRepository.isSlotEnded(iso, group.endTime)
            val occurrence = detail.copy(bookingDate = iso, status = if (ended) "COMPLETED" else group.status)
            result += BookingSession(occurrence, detail, group.daysOfWeek)
        }
    }
    return result.sortedWith(compareBy<BookingSession> { it.day == null }.thenBy { it.day }.thenBy { it.startMinutes })
}

internal data class BookingCalendar(
    val monday: LocalDate,
    val selected: LocalDate? = null,
    val tab: BookingTab = BookingTab.UPCOMING,
    val kind: BookingKind = BookingKind.ALL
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

    fun visible(week: List<BookingSession>) = if (selected == null) week else week.filter { it.day == selected }

    fun move(weeks: Long) = copy(monday = monday.plusWeeks(weeks), selected = null)

    fun toggleDay(day: LocalDate) = copy(selected = day.takeUnless { it == selected })

    fun focus(sessions: List<BookingSession>, today: LocalDate, preferToday: Boolean): BookingCalendar {
        val available = sessions.filter(::matches)
        val nearest = available.mapNotNull { it.day }.minByOrNull { kotlin.math.abs(it.toEpochDay() - today.toEpochDay()) }
        val week = if (available.any { it.day?.monday() == today.monday() || it.day == null }) today.monday()
            else nearest?.monday() ?: today.monday()
        return copy(monday = week, selected = today.takeIf { preferToday && available.any { row -> row.day == today } })
    }
}
