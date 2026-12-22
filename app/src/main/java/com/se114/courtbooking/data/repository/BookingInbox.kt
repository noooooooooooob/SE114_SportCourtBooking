package com.se114.courtbooking.data.repository

import android.content.Context
import androidx.annotation.StringRes
import androidx.core.content.edit
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Booking
import com.se114.courtbooking.data.model.RecurringBooking
import com.se114.courtbooking.notifications.BookingReminderScheduler
import java.text.NumberFormat
import java.util.Locale

/** Các loại thông báo hiển thị trong màn Thông báo (không còn PENDING và không có lý do hủy). */
internal enum class NoticeKind(val sortOrder: Int) {
    REVIEW_THANKS(0),
    REVIEW_PROMPT(1),
    BOOKING_CANCELLED(2),
    BOOKING_COMPLETED(3),
    BOOKING_CONFIRMED(4),
    RECURRING_CANCELLED(5),
    RECURRING_COMPLETED(6),
    RECURRING_CONFIRMED(7),
    PAYMENT_PAID(8)
}

internal data class BookingNotice(
    val id: String,
    val readToken: String,
    val kind: NoticeKind,
    @get:StringRes val title: Int,
    val body: String,
    val booking: Booking,
    val isRecurringPackage: Boolean,
    val recurringRange: String,
    val createdAtMillis: Long,
    val unread: Boolean
)

/**
 * Lắng nghe dữ liệu đặt sân của người dùng từ Firestore (bookings, recurring_bookings, reviews)
 * để tạo danh sách thông báo trong app. Đợi cả 3 nguồn tải xong rồi mới hiển thị để tránh
 * nháy dòng mời đánh giá hoặc nhảy dòng gói cố định.
 * Trạng thái đã đọc lưu theo từng tài khoản trên thiết bị.
 */
internal class BookingInbox(
    context: Context,
    private val uid: String,
    private val syncReminders: Boolean = false
) {
    private val appContext = context.applicationContext
    private val seen = appContext.getSharedPreferences("booking_inbox_$uid", Context.MODE_PRIVATE)
    private val viLocale = Locale.forLanguageTag("vi-VN")

    private data class ReviewInfo(
        val rating: Int,
        val createdAtMillis: Long
    )

    fun listen(onError: () -> Unit, onNotices: (List<BookingNotice>) -> Unit): ListenerRegistration {
        val firestore = FirebaseFirestore.getInstance()
        var bookingsLoaded = false
        var recurringLoaded = false
        var reviewsLoaded = false
        // Chỉ bật true khi đọc collection reviews thành công (tránh đoán sai nếu bị lỗi mạng).
        var reviewsReady = false
        var latestBookings = emptyList<Booking>()
        var latestRecurring = emptyList<RecurringBooking>()
        var reviewsByBookingId = emptyMap<String, ReviewInfo>()

        fun emit() {
            if (!bookingsLoaded || !recurringLoaded || !reviewsLoaded) return
            onNotices(buildNotices(latestBookings, latestRecurring, reviewsByBookingId, reviewsReady))
        }

        val bookingsReg = firestore.collection(COLLECTION_BOOKINGS)
            .whereEqualTo("customerId", uid)
            .addSnapshotListener { snapshot, error ->
                if (snapshot == null || error != null) {
                    onError()
                    return@addSnapshotListener
                }
                latestBookings = snapshot.documents.mapNotNull { document ->
                    // Đọc thẳng field status từ Firestore thay vì dùng giá trị mặc định của model.
                    val storedStatus = document.getString("status") ?: return@mapNotNull null
                    val booking = document.toObject(Booking::class.java) ?: return@mapNotNull null
                    booking.copy(id = document.id, status = storedStatus)
                }
                bookingsLoaded = true
                if (syncReminders) {
                    BookingReminderScheduler.syncFromBookings(appContext, uid, latestBookings)
                }
                emit()
            }

        val recurringReg = firestore.collection(COLLECTION_RECURRING_BOOKINGS)
            .whereEqualTo("customerId", uid)
            .addSnapshotListener { snapshot, error ->
                if (snapshot == null || error != null) {
                    recurringLoaded = true
                    emit()
                    return@addSnapshotListener
                }
                latestRecurring = snapshot.documents.mapNotNull { document ->
                    val storedStatus = document.getString("status") ?: return@mapNotNull null
                    val recurring = document.toObject(RecurringBooking::class.java) ?: return@mapNotNull null
                    recurring.copy(id = recurring.id.ifBlank { document.id }, status = storedStatus)
                }
                recurringLoaded = true
                emit()
            }

        val reviewsReg = firestore.collection(COLLECTION_REVIEWS)
            .whereEqualTo("customerId", uid)
            .addSnapshotListener { snapshot, error ->
                if (snapshot == null || error != null) {
                    reviewsLoaded = true
                    emit()
                    return@addSnapshotListener
                }
                reviewsByBookingId = buildMap {
                    snapshot.documents.forEach { doc ->
                        val info = ReviewInfo(
                            rating = (doc.getDouble("rating") ?: 5.0).toInt().coerceIn(1, 5),
                            createdAtMillis = doc.getTimestamp("createdAt")?.toDate()?.time ?: 0L
                        )
                        put(doc.id, info)
                        doc.getString("bookingId")?.takeIf(String::isNotBlank)?.let { put(it, info) }
                    }
                }
                reviewsReady = true
                reviewsLoaded = true
                emit()
            }

        return ListenerRegistration {
            bookingsReg.remove()
            recurringReg.remove()
            reviewsReg.remove()
        }
    }

    fun markRead(notice: BookingNotice) {
        seen.edit { putString(notice.id, notice.readToken) }
    }

    /** Đánh dấu tất cả thông báo hiện tại là đã đọc để tắt chấm đỏ trên chuông khi quay lại trang chủ. */
    fun markAllRead(notices: List<BookingNotice>) {
        if (notices.isEmpty()) return
        seen.edit {
            notices.forEach { notice ->
                putString(notice.id, notice.readToken)
            }
        }
    }

    private fun buildNotices(
        bookings: List<Booking>,
        recurringList: List<RecurringBooking>,
        reviewsByBookingId: Map<String, ReviewInfo>,
        reviewsReady: Boolean
    ): List<BookingNotice> {
        val notices = mutableListOf<BookingNotice>()
        val fallbackFacility = appContext.getString(R.string.inbox_facility)

        bookings.forEach { booking ->
            val createdMs = booking.createdAt?.toDate()?.time ?: 0L
            val facility = booking.facilityName.ifBlank { fallbackFacility }

            // 1, 2, 3: Trạng thái đặt sân (chỉ CONFIRMED, COMPLETED, CANCELLED).
            val statusNotice = when (booking.status) {
                STATUS_CONFIRMED -> NoticeKind.BOOKING_CONFIRMED to R.string.inbox_status_confirmed
                STATUS_COMPLETED -> NoticeKind.BOOKING_COMPLETED to R.string.inbox_status_completed
                STATUS_CANCELLED -> NoticeKind.BOOKING_CANCELLED to R.string.inbox_status_cancelled
                else -> null
            }
            if (statusNotice != null) {
                val (kind, titleRes) = statusNotice
                val id = "booking_${booking.id}_status"
                notices.add(
                    BookingNotice(
                        id = id,
                        readToken = booking.status,
                        kind = kind,
                        title = titleRes,
                        body = facility,
                        booking = booking,
                        isRecurringPackage = false,
                        recurringRange = "",
                        createdAtMillis = createdMs,
                        unread = isUnread(id, booking.status)
                    )
                )
            }

            // 4: Thanh toán thành công.
            if (booking.paymentStatus == PAYMENT_PAID) {
                val id = "booking_${booking.id}_paid"
                val amountText = formatMoney(booking.totalAmount)
                notices.add(
                    BookingNotice(
                        id = id,
                        readToken = PAYMENT_PAID,
                        kind = NoticeKind.PAYMENT_PAID,
                        title = R.string.inbox_payment_paid,
                        body = appContext.getString(R.string.inbox_payment_body, facility, amountText),
                        booking = booking,
                        isRecurringPackage = false,
                        recurringRange = "",
                        createdAtMillis = createdMs,
                        unread = isUnread(id, PAYMENT_PAID)
                    )
                )
            }

            // 6: Chỉ tạo mục đánh giá khi collection reviews đã tải thành công.
            // Dùng chung id "booking_<id>_review" để khi đánh giá xong, dòng mời đánh giá
            // được thay trực tiếp thành dòng "Cảm ơn bạn đã đánh giá" (không bị trùng dòng).
            if (booking.status == STATUS_COMPLETED && reviewsReady) {
                val id = "booking_${booking.id}_review"
                val review = reviewsByBookingId[booking.id]
                if (review == null) {
                    val slotText = if (
                        booking.bookingDate.isNotBlank() &&
                        booking.startTime.isNotBlank() &&
                        booking.endTime.isNotBlank()
                    ) {
                        appContext.getString(
                            R.string.inbox_slot,
                            BookingRepository.formatIsoToDisplay(booking.bookingDate),
                            booking.startTime,
                            booking.endTime
                        )
                    } else {
                        booking.courtName
                    }
                    val body = if (slotText.isNotBlank()) {
                        appContext.getString(R.string.inbox_review_body, facility, slotText)
                    } else {
                        facility
                    }
                    notices.add(
                        BookingNotice(
                            id = id,
                            readToken = REVIEW_PROMPT_TOKEN,
                            kind = NoticeKind.REVIEW_PROMPT,
                            title = R.string.inbox_review_prompt,
                            body = body,
                            booking = booking,
                            isRecurringPackage = false,
                            recurringRange = "",
                            createdAtMillis = createdMs,
                            unread = isUnread(id, REVIEW_PROMPT_TOKEN)
                        )
                    )
                } else {
                    notices.add(
                        BookingNotice(
                            id = id,
                            readToken = REVIEW_THANKS_TOKEN,
                            kind = NoticeKind.REVIEW_THANKS,
                            title = R.string.inbox_review_thanks,
                            body = appContext.getString(R.string.inbox_review_thanks_body, facility, review.rating),
                            booking = booking,
                            isRecurringPackage = false,
                            recurringRange = "",
                            createdAtMillis = review.createdAtMillis.takeIf { it > 0L } ?: createdMs,
                            unread = isUnread(id, REVIEW_THANKS_TOKEN)
                        )
                    )
                }
            }
        }

        // 5: Gói đặt lịch cố định (CONFIRMED, COMPLETED, CANCELLED).
        recurringList.forEach { recurring ->
            val recurringNotice = when (recurring.status) {
                STATUS_CONFIRMED -> NoticeKind.RECURRING_CONFIRMED to R.string.inbox_recurring_confirmed
                STATUS_COMPLETED -> NoticeKind.RECURRING_COMPLETED to R.string.inbox_recurring_completed
                STATUS_CANCELLED -> NoticeKind.RECURRING_CANCELLED to R.string.inbox_recurring_cancelled
                else -> null
            } ?: return@forEach

            val (kind, titleRes) = recurringNotice
            val createdMs = recurring.createdAt?.toDate()?.time ?: 0L
            val facility = recurring.facilityName.ifBlank { fallbackFacility }
            val weekdaysText = BookingRepository.weekdaysDisplayLabel(recurring.daysOfWeek)
            val body = if (weekdaysText.isNotBlank()) {
                appContext.getString(R.string.inbox_recurring_body, facility, weekdaysText)
            } else {
                facility
            }
            val rangeText = if (recurring.startDate.isNotBlank() && recurring.endDate.isNotBlank()) {
                appContext.getString(
                    R.string.inbox_recurring_range,
                    BookingRepository.formatIsoToDisplay(recurring.startDate),
                    BookingRepository.formatIsoToDisplay(recurring.endDate)
                )
            } else {
                ""
            }
            val id = "recurring_${recurring.id}_status"
            val summary = Booking(
                id = recurring.id,
                bookingCode = recurring.bookingCode,
                customerId = recurring.customerId,
                facilityId = recurring.facilityId,
                facilityName = recurring.facilityName,
                courtId = recurring.courtId,
                courtName = recurring.courtName,
                bookingDate = weekdaysText,
                startTime = recurring.startTime,
                endTime = recurring.endTime,
                durationHours = BookingRepository.durationHours(recurring.startTime, recurring.endTime),
                courtPrice = recurring.pricePerSession,
                totalAmount = recurring.totalAmount,
                status = recurring.status,
                paymentStatus = PAYMENT_PAID,
                recurringBookingId = recurring.id,
                createdAt = recurring.createdAt
            )
            notices.add(
                BookingNotice(
                    id = id,
                    readToken = recurring.status,
                    kind = kind,
                    title = titleRes,
                    body = body,
                    booking = summary,
                    isRecurringPackage = true,
                    recurringRange = rangeText,
                    createdAtMillis = createdMs,
                    unread = isUnread(id, recurring.status)
                )
            )
        }

        return notices.sortedWith(
            compareByDescending<BookingNotice> { it.createdAtMillis }
                .thenBy { it.kind.sortOrder }
        )
    }

    private fun isUnread(id: String, token: String): Boolean =
        seen.getString(id, null) != token

    private fun formatMoney(amount: Double): String {
        val formatted = NumberFormat.getIntegerInstance(viLocale).format(amount.toLong())
        return "${formatted}đ"
    }

    private companion object {
        const val COLLECTION_BOOKINGS = "bookings"
        const val COLLECTION_RECURRING_BOOKINGS = "recurring_bookings"
        const val COLLECTION_REVIEWS = "reviews"
        const val STATUS_CONFIRMED = "CONFIRMED"
        const val STATUS_COMPLETED = "COMPLETED"
        const val STATUS_CANCELLED = "CANCELLED"
        const val PAYMENT_PAID = "PAID"
        const val REVIEW_PROMPT_TOKEN = "REVIEW_PROMPT"
        const val REVIEW_THANKS_TOKEN = "REVIEW_THANKS"
    }
}
