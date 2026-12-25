package com.se114.courtbooking.notifications

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.se114.courtbooking.data.model.Booking
import com.se114.courtbooking.data.repository.BookingRepository
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * Điều phối việc đặt, đồng bộ và hủy các lịch thông báo cục bộ qua WorkManager:
 * - Nhắc trước giờ bắt đầu chơi 2 giờ (UPCOMING)
 * - Báo khi hết giờ chơi và chuyển trạng thái COMPLETED (COMPLETED)
 * Hỗ trợ đặt cho cả lịch lẻ và từng buổi con của gói lịch cố định.
 */
internal object BookingReminderScheduler {

    private const val UPCOMING_PREFIX = "booking_upcoming_"
    private const val COMPLETED_PREFIX = "booking_completed_"
    private const val TAG_ALL_REMINDERS = "smashflow_booking_reminders"
    private const val STATUS_CONFIRMED = "CONFIRMED"
    private const val REMINDER_HOURS_BEFORE = 2L
    private val VIETNAM_ZONE: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")

    /** Hẹn thông báo nhắc trước 2 giờ và thông báo hoàn thành cho 1 lịch đơn / buổi con. */
    fun scheduleForBooking(
        context: Context,
        ownerUid: String,
        booking: Booking,
        replaceExisting: Boolean = true
    ) {
        if (booking.id.isBlank() || booking.status != STATUS_CONFIRMED) return
        val date = BookingRepository.parseFlexibleDate(booking.bookingDate) ?: return
        val startDateTime = parseDateTime(date, booking.startTime) ?: return
        val endDateTime = parseDateTime(date, booking.endTime) ?: return

        val policy = if (replaceExisting) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
        val now = LocalDateTime.now(VIETNAM_ZONE)
        val workManager = WorkManager.getInstance(context.applicationContext)

        val upcomingAt = startDateTime.minusHours(REMINDER_HOURS_BEFORE)
        val upcomingDelayMs = Duration.between(now, upcomingAt).toMillis()
        if (upcomingDelayMs > 0L) {
            enqueueReminder(
                workManager = workManager,
                uniqueName = UPCOMING_PREFIX + booking.id,
                type = BookingReminderWorker.TYPE_UPCOMING,
                ownerUid = ownerUid,
                booking = booking,
                delayMs = upcomingDelayMs,
                policy = policy
            )
        } else {
            workManager.cancelUniqueWork(UPCOMING_PREFIX + booking.id)
        }

        val completedDelayMs = Duration.between(now, endDateTime).toMillis()
        if (completedDelayMs > 0L) {
            enqueueReminder(
                workManager = workManager,
                uniqueName = COMPLETED_PREFIX + booking.id,
                type = BookingReminderWorker.TYPE_COMPLETED,
                ownerUid = ownerUid,
                booking = booking,
                delayMs = completedDelayMs,
                policy = policy
            )
        } else {
            workManager.cancelUniqueWork(COMPLETED_PREFIX + booking.id)
        }
    }

    /** Hẹn thông báo cho nhiều buổi (dùng sau khi tạo gói lịch cố định). */
    fun scheduleForBookings(context: Context, ownerUid: String, bookings: List<Booking>) {
        bookings.forEach { scheduleForBooking(context, ownerUid, it, replaceExisting = true) }
    }

    /** Đồng bộ lịch nhắc trên máy theo danh sách booking mới nhất từ Firestore. */
    fun syncFromBookings(context: Context, ownerUid: String, bookings: List<Booking>) {
        bookings.forEach { booking ->
            if (booking.status == STATUS_CONFIRMED) {
                scheduleForBooking(context, ownerUid, booking, replaceExisting = false)
            } else if (booking.id.isNotBlank()) {
                cancelForBooking(context, booking.id)
            }
        }
    }

    /** Hủy toàn bộ thông báo đã hẹn của 1 booking. */
    fun cancelForBooking(context: Context, bookingId: String) {
        if (bookingId.isBlank()) return
        val workManager = WorkManager.getInstance(context.applicationContext)
        workManager.cancelUniqueWork(UPCOMING_PREFIX + bookingId)
        workManager.cancelUniqueWork(COMPLETED_PREFIX + bookingId)
    }

    /** Hủy toàn bộ thông báo đã hẹn của nhiều buổi con (khi hủy gói lịch cố định). */
    fun cancelForBookings(context: Context, bookingIds: List<String>) {
        bookingIds.forEach { cancelForBooking(context, it) }
    }

    /** Hủy mọi lịch nhắc trên máy khi người dùng đăng xuất. */
    fun cancelAll(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelAllWorkByTag(TAG_ALL_REMINDERS)
    }

    private fun enqueueReminder(
        workManager: WorkManager,
        uniqueName: String,
        type: String,
        ownerUid: String,
        booking: Booking,
        delayMs: Long,
        policy: ExistingWorkPolicy
    ) {
        val data = workDataOf(
            BookingReminderWorker.KEY_TYPE to type,
            BookingReminderWorker.KEY_OWNER_UID to ownerUid,
            BookingReminderWorker.KEY_BOOKING_ID to booking.id,
            BookingReminderWorker.KEY_BOOKING_CODE to booking.bookingCode,
            BookingReminderWorker.KEY_FACILITY_ID to booking.facilityId,
            BookingReminderWorker.KEY_FACILITY_NAME to booking.facilityName,
            BookingReminderWorker.KEY_COURT_ID to booking.courtId,
            BookingReminderWorker.KEY_COURT_NAME to booking.courtName,
            BookingReminderWorker.KEY_BOOKING_DATE to booking.bookingDate,
            BookingReminderWorker.KEY_START_TIME to booking.startTime,
            BookingReminderWorker.KEY_END_TIME to booking.endTime,
            BookingReminderWorker.KEY_DURATION_HOURS to booking.durationHours,
            BookingReminderWorker.KEY_COURT_PRICE to booking.courtPrice,
            BookingReminderWorker.KEY_TOTAL_AMOUNT to booking.totalAmount,
            BookingReminderWorker.KEY_RECURRING_ID to (booking.recurringBookingId ?: "")
        )
        val request = OneTimeWorkRequestBuilder<BookingReminderWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setInputData(data)
            .addTag(TAG_ALL_REMINDERS)
            .build()

        workManager.enqueueUniqueWork(uniqueName, policy, request)
    }

    private fun parseDateTime(date: LocalDate, timeStr: String): LocalDateTime? {
        val minutes = BookingRepository.timeToMinutes(timeStr) ?: return null
        return if (minutes == 24 * 60) {
            LocalDateTime.of(date.plusDays(1), LocalTime.MIDNIGHT)
        } else {
            LocalDateTime.of(date, LocalTime.of(minutes / 60, minutes % 60))
        }
    }
}
