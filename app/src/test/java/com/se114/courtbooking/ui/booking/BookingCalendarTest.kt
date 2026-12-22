package com.se114.courtbooking.ui.booking

import com.se114.courtbooking.data.model.Booking
import com.se114.courtbooking.data.model.RecurringBooking
import com.se114.courtbooking.data.repository.CustomerSchedule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class BookingCalendarTest {
    private val monday = LocalDate.of(2026, 12, 28)
    private val today = LocalDate.of(2027, 1, 1)
    private val calendar = BookingCalendar(monday)
    private val single = Booking(
        id = "single", bookingDate = today.toString(), startTime = "18:00", endTime = "20:00"
    )
    private val group = RecurringBooking(
        id = "package", startDate = "2026-12-28", endDate = "2027-01-10",
        daysOfWeek = listOf("T2", "CN"), startTime = "07:30", endTime = "09:00",
        bookingIds = listOf("first", "second"), totalAmount = 640000.0
    )
    private val child = Booking(
        id = "first", recurringBookingId = group.id, bookingDate = group.startDate,
        startTime = group.startTime, endTime = group.endTime
    )

    @Test
    fun weekIncludesMondayThroughSundayAcrossNewYearAndSortsByLocalTime() {
        val sessions = CustomerSchedule(
            listOf(
                single.copy(bookingDate = "2027-01-03"),
                single.copy(bookingDate = "2026-12-27"),
                single,
                single.copy(bookingDate = "1/1/2027", startTime = "9:30", endTime = "11:00"),
                single.copy(bookingDate = "2027-01-04"),
                single.copy(bookingDate = "2026-12-28")
            ), emptyList()
        ).sessions()

        val week = calendar.week(sessions, today)
        assertEquals(listOf(monday, today, today, monday.plusDays(6)), week.map { it.day })
        val selected = calendar.toggleDay(today)
        assertEquals(listOf("9:30", "18:00"), selected.visible(week).map { it.booking.startTime })
        assertEquals(week, selected.toggleDay(today).visible(week))
        assertEquals(BookingCalendar(LocalDate.of(2027, 1, 4)), selected.move(1))
        assertEquals(monday, monday.plusDays(6).monday())
    }

    @Test
    fun focusSelectsTodayOnlyWhenRequestedAndMatchingTheCurrentFilters() {
        val rows = CustomerSchedule(listOf(single, child), listOf(group)).sessions()
        val previous = calendar.move(-1)
        assertEquals(calendar.copy(selected = today), previous.focus(rows, today, preferToday = true))
        assertEquals(calendar, previous.focus(rows, today, preferToday = false))

        val fixed = calendar.copy(kind = BookingKind.FIXED)
        assertEquals(fixed, fixed.focus(rows, today, preferToday = true))
        assertEquals("first", fixed.week(rows, today).single().booking.id)
        val singles = calendar.copy(kind = BookingKind.SINGLE)
        assertEquals(single, singles.week(rows, today).single().booking)
    }

    @Test
    fun emptyWeekFocusesNearestMatchingWeekWithoutSelectingAnArbitraryDay() {
        val later = today.plusWeeks(4)
        val earlier = today.plusWeeks(2)
        val sessions = listOf(
            BookingSession(single.copy(bookingDate = later.toString())),
            BookingSession(single.copy(status = "COMPLETED")),
            BookingSession(single.copy(bookingDate = earlier.toString(), status = "PENDING"))
        )
        val focused = calendar.focus(sessions, today, preferToday = true)
        assertEquals(BookingCalendar(earlier.monday()), focused)
        assertEquals(earlier, focused.week(sessions, today).single().day)
        val completed = calendar.copy(tab = BookingTab.COMPLETED)
        assertEquals(today, completed.week(sessions, today).single().day)
        assertEquals(calendar, focused.focus(emptyList(), today, preferToday = true))
    }

    @Test
    fun concreteChildrenReplaceTheRangeAndOpenTheirPackageEvenWhenLinkedOnlyById() {
        val cancelled = child.copy(
            id = "second", bookingDate = "2027-01-03", recurringBookingId = null, status = "CANCELLED"
        )
        val rows = CustomerSchedule(listOf(cancelled, child), listOf(group)).sessions()

        assertEquals(2, rows.size)
        assertEquals(child, calendar.week(rows, today).single().booking)
        val cancelledTab = calendar.copy(tab = BookingTab.CANCELLED, kind = BookingKind.FIXED)
        assertEquals(cancelled, cancelledTab.week(rows, today).single().booking)
        assertTrue(calendar.move(1).week(rows, today).isEmpty())
        rows.forEach { row ->
            assertEquals(group.id, row.details.id)
            assertEquals(group.id, row.details.recurringBookingId)
            assertEquals(group.totalAmount, row.details.totalAmount, 0.0)
            assertEquals(group.daysOfWeek, row.weekdays)
        }
    }

    @Test
    fun blankRecurringReferenceStillUsesThePackageBookingIds() {
        val legacyChild = child.copy(recurringBookingId = " ")
        val row = CustomerSchedule(listOf(legacyChild), listOf(group)).sessions().single()
        assertTrue(row.fixed)
        assertEquals(group.id, row.details.id)
        assertEquals(monday, row.day)
    }

    @Test
    fun cancellationOfThePackageHidesStaleConfirmedChildrenWithoutMutatingThem() {
        val cancelled = group.copy(status = "CANCELLED")
        val rows = CustomerSchedule(listOf(child), listOf(cancelled)).sessions()
        assertTrue(calendar.week(rows, today).isEmpty())
        assertEquals(BookingTab.CANCELLED, rows.single().tab)
        assertEquals("CONFIRMED", child.status)
    }

    @Test
    fun packageWithoutChildrenExpandsOnlyItsWeekdaysIncludingRangeEndpoints() {
        val completed = group.copy(bookingIds = emptyList(), status = "COMPLETED")
        val sessions = CustomerSchedule(emptyList(), listOf(completed)).sessions()
        assertEquals(
            listOf("2026-12-28", "2027-01-03", "2027-01-04", "2027-01-10"),
            sessions.map { it.booking.bookingDate }
        )
        assertTrue(sessions.all { it.fixed && it.tab == BookingTab.COMPLETED })
        val week = calendar.copy(tab = BookingTab.COMPLETED).week(sessions, today)
        assertEquals(180, week.sumOf { it.durationMinutes })
    }

    @Test
    fun legacyBookingsStayReachableWithoutInventingDatesOrPackageDetails() {
        val orphan = child.copy(recurringBookingId = "missing")
        val undated = group.copy(bookingIds = emptyList(), startDate = "")
        val sessions = CustomerSchedule(listOf(orphan), listOf(undated)).sessions()
        val week = calendar.week(sessions, today)
        assertEquals(2, week.size)
        assertSame(orphan, week.first().details)
        assertTrue(week.first().fixed)
        assertNull(week.last().day)
        assertEquals(group.id, week.last().details.id)
        assertEquals(1, calendar.toggleDay(monday).visible(week).size)
        assertTrue(calendar.move(1).week(sessions, today).isEmpty())
    }

    @Test
    fun unrecognizedStatusesDoNotAppearAsUpcomingSessions() {
        val rows = CustomerSchedule(listOf(single.copy(status = "UNKNOWN")), emptyList()).sessions()
        assertTrue(calendar.week(rows, today).isEmpty())
    }

    @Test
    fun durationsUseTheActualTimeRangeAndSupportMidnightClosing() {
        assertEquals(90, BookingSession(child).durationMinutes)
        assertEquals(123, BookingSession(single.copy(endTime = "20:03")).durationMinutes)
        assertEquals(30, BookingSession(single.copy(startTime = "23:30", endTime = "24:00")).durationMinutes)
        assertEquals(0, BookingSession(single.copy(endTime = "invalid")).durationMinutes)
    }
}
