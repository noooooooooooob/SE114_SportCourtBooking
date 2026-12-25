package com.se114.courtbooking.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Booking
import com.se114.courtbooking.data.repository.BookingRepository
import com.se114.courtbooking.ui.booking.BookingDetailActivity
import com.se114.courtbooking.ui.notifications.NotificationsActivity

/**
 * Tạo kênh thông báo và hiển thị các thông báo hệ thống trên điện thoại:
 * - Nhắc trước giờ chơi 2 giờ
 * - Báo khi buổi chơi đã hoàn thành (kèm lời mời đánh giá)
 * - Báo ngay khi đặt sân thành công hoặc hủy lịch thành công
 */
internal object BookingNotificationHelper {

    const val CHANNEL_ID = "smashflow_booking_updates"

    private const val ID_TAG_UPCOMING = 1001
    private const val ID_TAG_COMPLETED = 1002
    private const val ID_TAG_BOOKED = 1003
    private const val ID_TAG_CANCELLED = 1004
    private const val ID_TAG_REVIEW_THANKS = 1005

    /** Khởi tạo notification channel (bắt buộc từ Android 8.0 / API 26 trở lên). */
    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notification_channel_desc)
        }
        manager.createNotificationChannel(channel)
    }

    /** Kiểm tra quyền POST_NOTIFICATIONS trên Android 13+; dưới API 33 mặc định được phép. */
    fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    /** Thông báo tức thì ngay sau khi đặt sân lẻ hoặc gói lịch cố định thành công. */
    fun showBookingBooked(context: Context, booking: Booking, isRecurring: Boolean) {
        val facility = booking.facilityName.ifBlank { context.getString(R.string.inbox_facility) }
        val dateText = if (isRecurring) booking.bookingDate else displayDate(booking.bookingDate)
        val title = context.getString(
            if (isRecurring) R.string.notification_booked_recurring_title
            else R.string.notification_booked_title
        )
        val body = context.getString(
            if (isRecurring) R.string.notification_booked_recurring_body
            else R.string.notification_booked_body,
            booking.bookingCode,
            facility,
            dateText,
            booking.startTime,
            booking.endTime
        )
        val intent = BookingDetailActivity.createIntent(
            context = context,
            booking = booking,
            isDemoBooking = false,
            isRecurringPackage = isRecurring
        )
        notify(
            context = context,
            notificationId = buildNotificationId(ID_TAG_BOOKED, booking.id),
            title = title,
            body = body,
            targetIntent = intent
        )
    }

    /** Thông báo tức thì ngay sau khi người dùng hủy lịch lẻ hoặc cả gói cố định. */
    fun showBookingCancelled(
        context: Context,
        bookingId: String,
        facilityName: String,
        dateText: String,
        startTime: String,
        endTime: String,
        isRecurring: Boolean
    ) {
        val facility = facilityName.ifBlank { context.getString(R.string.inbox_facility) }
        val formattedDate = if (isRecurring) dateText else displayDate(dateText)
        val title = context.getString(R.string.notification_cancelled_title)
        val body = context.getString(
            if (isRecurring) R.string.notification_cancelled_recurring_body
            else R.string.notification_cancelled_body,
            facility,
            formattedDate,
            startTime,
            endTime
        )
        val intent = Intent(context, NotificationsActivity::class.java)
        notify(
            context = context,
            notificationId = buildNotificationId(ID_TAG_CANCELLED, bookingId),
            title = title,
            body = body,
            targetIntent = intent
        )
    }

    /** Thông báo nhắc trước giờ bắt đầu chơi 2 giờ. */
    fun showUpcomingReminder(context: Context, booking: Booking) {
        val facility = booking.facilityName.ifBlank { context.getString(R.string.inbox_facility) }
        val title = context.getString(R.string.notification_upcoming_title)
        val body = context.getString(
            R.string.notification_upcoming_body,
            facility,
            displayDate(booking.bookingDate),
            booking.startTime,
            booking.endTime
        )
        val intent = BookingDetailActivity.createIntent(
            context = context,
            booking = booking,
            isDemoBooking = false,
            isRecurringPackage = false
        )
        notify(
            context = context,
            notificationId = buildNotificationId(ID_TAG_UPCOMING, booking.id),
            title = title,
            body = body,
            targetIntent = intent
        )
    }

    /** Thông báo khi hết giờ chơi (buổi chơi chuyển sang COMPLETED) để mời đánh giá. */
    fun showCompletedNotice(context: Context, booking: Booking) {
        val facility = booking.facilityName.ifBlank { context.getString(R.string.inbox_facility) }
        val title = context.getString(R.string.notification_completed_title)
        val body = context.getString(
            R.string.notification_completed_body,
            facility,
            displayDate(booking.bookingDate),
            booking.startTime,
            booking.endTime
        )
        val intent = BookingDetailActivity.createIntent(
            context = context,
            booking = booking.copy(status = STATUS_COMPLETED),
            isDemoBooking = false,
            isRecurringPackage = false
        )
        notify(
            context = context,
            notificationId = buildNotificationId(ID_TAG_COMPLETED, booking.id),
            title = title,
            body = body,
            targetIntent = intent
        )
    }

    /** Thông báo cảm ơn ngay sau khi người dùng gửi đánh giá lần đầu (không bắn khi sửa). */
    fun showReviewThanks(context: Context, bookingId: String, facilityName: String, rating: Int) {
        val facility = facilityName.ifBlank { context.getString(R.string.inbox_facility) }
        val title = context.getString(R.string.notification_review_thanks_title)
        val body = context.getString(R.string.notification_review_thanks_body, rating, facility)
        val intent = Intent(context, NotificationsActivity::class.java)
        notify(
            context = context,
            notificationId = buildNotificationId(ID_TAG_REVIEW_THANKS, bookingId),
            title = title,
            body = body,
            targetIntent = intent
        )
    }

    @SuppressLint("MissingPermission")
    private fun notify(
        context: Context,
        notificationId: Int,
        title: String,
        body: String,
        targetIntent: Intent
    ) {
        ensureChannel(context)
        if (!canPostNotifications(context)) return

        targetIntent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            targetIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_home_bell)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(context).notify(notificationId, notification)
    }

    private fun displayDate(rawDate: String): String =
        BookingRepository.formatIsoToDisplay(rawDate)

    private fun buildNotificationId(tag: Int, bookingId: String): Int =
        31 * tag + bookingId.hashCode()

    private const val STATUS_COMPLETED = "COMPLETED"
}
