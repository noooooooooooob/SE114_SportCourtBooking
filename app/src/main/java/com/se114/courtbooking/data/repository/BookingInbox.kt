package com.se114.courtbooking.data.repository

import android.content.Context
import androidx.annotation.StringRes
import androidx.core.content.edit
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Booking

internal data class BookingNotice(
    val id: String,
    val booking: Booking,
    @get:StringRes val title: Int,
    val unread: Boolean
)

internal class BookingInbox(context: Context, private val uid: String) {
    private val seen = context.getSharedPreferences("booking_inbox_$uid", Context.MODE_PRIVATE)

    fun listen(onError: () -> Unit, onNotices: (List<BookingNotice>) -> Unit): ListenerRegistration =
        FirebaseFirestore.getInstance().collection("bookings")
            .whereEqualTo("customerId", uid)
            .addSnapshotListener { snapshot, error ->
                if (snapshot == null || error != null) {
                    onError()
                    return@addSnapshotListener
                }
                val notices = snapshot.documents.mapNotNull { document ->
                    // Map the stored status instead of the model's default status.
                    val title = when (document.getString("status")) {
                        "PENDING" -> R.string.inbox_status_pending
                        "CONFIRMED" -> R.string.inbox_status_confirmed
                        "COMPLETED" -> R.string.inbox_status_completed
                        "CANCELLED" -> R.string.inbox_status_cancelled
                        else -> return@mapNotNull null
                    }
                    val booking = document.toObject(Booking::class.java) ?: return@mapNotNull null
                    BookingNotice(document.id, booking, title, seen.getString(document.id, null) != booking.status)
                }.sortedByDescending { it.booking.createdAt }
                onNotices(notices)
            }

    fun markRead(notice: BookingNotice) {
        seen.edit { putString(notice.id, notice.booking.status) }
    }
}
