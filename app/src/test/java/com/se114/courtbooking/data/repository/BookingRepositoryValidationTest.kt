package com.se114.courtbooking.data.repository

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class BookingRepositoryValidationTest {

    private val now = LocalDateTime.of(2026, 12, 25, 16, 30)

    @Test
    fun singleBookingRejectsPastDateAndPastSlotToday() {
        assertNotNull(
            BookingRepository.validateSingleBookingRequest(
                customerId = "u1",
                facilityId = "f1",
                courtId = "c1",
                bookingDateIso = "2026-12-24",
                startTime = "18:00",
                endTime = "19:00",
                durationHours = 1.0,
                courtPrice = 80000.0,
                totalAmount = 80000.0,
                now = now
            )
        )
        assertNotNull(
            BookingRepository.validateSingleBookingRequest(
                customerId = "u1",
                facilityId = "f1",
                courtId = "c1",
                bookingDateIso = "2026-12-25",
                startTime = "16:30",
                endTime = "17:30",
                durationHours = 1.0,
                courtPrice = 80000.0,
                totalAmount = 80000.0,
                now = now
            )
        )
        assertNull(
            BookingRepository.validateSingleBookingRequest(
                customerId = "u1",
                facilityId = "f1",
                courtId = "c1",
                bookingDateIso = "2026-12-25",
                startTime = "17:00",
                endTime = "18:00",
                durationHours = 1.0,
                courtPrice = 80000.0,
                totalAmount = 80000.0,
                now = now
            )
        )
    }

    @Test
    fun recurringBookingRejectsPastDatesInvalidRangeAndPastFirstSession() {
        assertNotNull(
            BookingRepository.validateRecurringBookingRequest(
                customerId = "u1",
                facilityId = "f1",
                courtId = "c1",
                daysOfWeek = listOf("T6"),
                startDateIso = "2026-12-24",
                endDateIso = "2027-01-24",
                startTime = "18:00",
                endTime = "19:00",
                durationHours = 1.0,
                courtPrice = 80000.0,
                pricePerSession = 72000.0,
                totalAmount = 360000.0,
                now = now
            )
        )
        assertNotNull(
            BookingRepository.validateRecurringBookingRequest(
                customerId = "u1",
                facilityId = "f1",
                courtId = "c1",
                daysOfWeek = listOf("T6"),
                startDateIso = "2026-12-25",
                endDateIso = "2027-01-25",
                startTime = "16:00",
                endTime = "17:00",
                durationHours = 1.0,
                courtPrice = 80000.0,
                pricePerSession = 72000.0,
                totalAmount = 360000.0,
                now = now
            )
        )
        assertNull(
            BookingRepository.validateRecurringBookingRequest(
                customerId = "u1",
                facilityId = "f1",
                courtId = "c1",
                daysOfWeek = listOf("T6"),
                startDateIso = "2026-12-25",
                endDateIso = "2027-01-25",
                startTime = "17:00",
                endTime = "18:00",
                durationHours = 1.0,
                courtPrice = 80000.0,
                pricePerSession = 72000.0,
                totalAmount = 360000.0,
                now = now
            )
        )
    }
}
