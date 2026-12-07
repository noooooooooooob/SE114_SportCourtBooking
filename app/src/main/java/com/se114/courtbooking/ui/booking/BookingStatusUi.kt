package com.se114.courtbooking.ui.booking

import android.widget.TextView
import androidx.core.content.ContextCompat
import com.se114.courtbooking.R
import java.util.Locale

internal data class BookingStatusStyle(
    val labelRes: Int,
    val messageRes: Int,
    val textColorRes: Int,
    val backgroundRes: Int
)

/** Shares the same badge palette between the booking list and its detail screen. */
internal object BookingStatusUi {
    fun styleFor(status: String): BookingStatusStyle = when (status.uppercase(Locale.ROOT)) {
        "PENDING" -> BookingStatusStyle(
            R.string.booking_status_pending,
            R.string.booking_status_message_pending,
            R.color.booking_status_pending_text,
            R.drawable.bg_badge_pending
        )
        "CONFIRMED" -> BookingStatusStyle(
            R.string.booking_status_confirmed,
            R.string.booking_status_message_confirmed,
            R.color.booking_status_confirmed_text,
            R.drawable.bg_badge_confirmed
        )
        "COMPLETED" -> BookingStatusStyle(
            R.string.booking_status_completed,
            R.string.booking_status_message_completed,
            R.color.booking_status_completed_text,
            R.drawable.bg_badge_completed
        )
        "CANCELLED" -> BookingStatusStyle(
            R.string.booking_status_cancelled,
            R.string.booking_status_message_cancelled,
            R.color.booking_status_cancelled_text,
            R.drawable.bg_badge_cancelled
        )
        else -> styleFor("PENDING")
    }

    fun applyBadge(view: TextView, status: String): BookingStatusStyle {
        val style = styleFor(status)
        view.setText(style.labelRes)
        view.setTextColor(ContextCompat.getColor(view.context, style.textColorRes))
        view.setBackgroundResource(style.backgroundRes)
        return style
    }
}
