package com.se114.courtbooking.notifications

import android.content.Context
import android.util.Log
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.se114.courtbooking.data.model.Booking
import java.util.concurrent.TimeUnit

/**
 * Tác vụ nền của WorkManager chạy khi đến giờ nhắc:
 * - TYPE_UPCOMING: bắn thông báo nhắc trước giờ chơi 2 giờ.
 * - TYPE_COMPLETED: cập nhật trạng thái booking sang COMPLETED lên Firestore (nếu có mạng)
 *   và bắn thông báo hoàn thành kèm lời mời đánh giá.
 */
class BookingReminderWorker(
    context: Context,
    params: WorkerParameters
) : Worker(context, params) {

    override fun doWork(): Result {
        val type = inputData.getString(KEY_TYPE) ?: return Result.success()
        val ownerUid = inputData.getString(KEY_OWNER_UID).orEmpty()
        val currentUid = FirebaseAuth.getInstance().currentUser?.uid
        // Không gửi thông báo nếu người dùng đã đăng xuất hoặc đổi sang tài khoản khác.
        if (currentUid == null || (ownerUid.isNotBlank() && currentUid != ownerUid)) {
            return Result.success()
        }

        val booking = readBookingFromInput() ?: return Result.success()
        val firestore = FirebaseFirestore.getInstance()
        val docRef = firestore.collection(COLLECTION_BOOKINGS).document(booking.id)

        // Nếu có mạng, kiểm tra trạng thái mới nhất trên Firestore để tránh báo nhầm lịch đã hủy.
        val remoteStatus = runCatching {
            Tasks.await(docRef.get(), NETWORK_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .getString("status")
        }.getOrElse { error ->
            Log.w(TAG, "Unable to verify booking status for ${booking.id}", error)
            null
        }

        if (remoteStatus == STATUS_CANCELLED) {
            return Result.success()
        }

        when (type) {
            TYPE_UPCOMING -> {
                if (remoteStatus == null || remoteStatus == STATUS_CONFIRMED) {
                    BookingNotificationHelper.showUpcomingReminder(applicationContext, booking)
                }
            }

            TYPE_COMPLETED -> {
                if (remoteStatus == STATUS_CONFIRMED) {
                    runCatching {
                        Tasks.await(
                            docRef.update("status", STATUS_COMPLETED),
                            NETWORK_TIMEOUT_SECONDS,
                            TimeUnit.SECONDS
                        )
                    }.onFailure { error ->
                        Log.w(TAG, "Unable to mark booking completed: ${booking.id}", error)
                    }
                }
                BookingNotificationHelper.showCompletedNotice(applicationContext, booking)
            }
        }

        return Result.success()
    }

    private fun readBookingFromInput(): Booking? {
        val id = inputData.getString(KEY_BOOKING_ID)?.takeIf(String::isNotBlank) ?: return null
        return Booking(
            id = id,
            bookingCode = inputData.getString(KEY_BOOKING_CODE).orEmpty(),
            customerId = inputData.getString(KEY_OWNER_UID).orEmpty(),
            facilityId = inputData.getString(KEY_FACILITY_ID).orEmpty(),
            facilityName = inputData.getString(KEY_FACILITY_NAME).orEmpty(),
            courtId = inputData.getString(KEY_COURT_ID).orEmpty(),
            courtName = inputData.getString(KEY_COURT_NAME).orEmpty(),
            bookingDate = inputData.getString(KEY_BOOKING_DATE).orEmpty(),
            startTime = inputData.getString(KEY_START_TIME).orEmpty(),
            endTime = inputData.getString(KEY_END_TIME).orEmpty(),
            durationHours = inputData.getDouble(KEY_DURATION_HOURS, 1.0),
            courtPrice = inputData.getDouble(KEY_COURT_PRICE, 0.0),
            totalAmount = inputData.getDouble(KEY_TOTAL_AMOUNT, 0.0),
            status = STATUS_CONFIRMED,
            paymentStatus = PAYMENT_PAID,
            recurringBookingId = inputData.getString(KEY_RECURRING_ID)?.takeIf(String::isNotBlank)
        )
    }

    companion object {
        const val TYPE_UPCOMING = "UPCOMING"
        const val TYPE_COMPLETED = "COMPLETED"

        const val KEY_TYPE = "type"
        const val KEY_OWNER_UID = "owner_uid"
        const val KEY_BOOKING_ID = "booking_id"
        const val KEY_BOOKING_CODE = "booking_code"
        const val KEY_FACILITY_ID = "facility_id"
        const val KEY_FACILITY_NAME = "facility_name"
        const val KEY_COURT_ID = "court_id"
        const val KEY_COURT_NAME = "court_name"
        const val KEY_BOOKING_DATE = "booking_date"
        const val KEY_START_TIME = "start_time"
        const val KEY_END_TIME = "end_time"
        const val KEY_DURATION_HOURS = "duration_hours"
        const val KEY_COURT_PRICE = "court_price"
        const val KEY_TOTAL_AMOUNT = "total_amount"
        const val KEY_RECURRING_ID = "recurring_id"

        private const val COLLECTION_BOOKINGS = "bookings"
        private const val STATUS_CONFIRMED = "CONFIRMED"
        private const val STATUS_COMPLETED = "COMPLETED"
        private const val STATUS_CANCELLED = "CANCELLED"
        private const val PAYMENT_PAID = "PAID"
        private const val NETWORK_TIMEOUT_SECONDS = 5L
        private const val TAG = "BookingReminderWorker"
    }
}
