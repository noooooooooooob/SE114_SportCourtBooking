package com.se114.courtbooking.ui.booking

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.widget.TextViewCompat
import androidx.recyclerview.widget.RecyclerView
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Booking
import com.se114.courtbooking.data.repository.BookingRepository
import com.se114.courtbooking.databinding.ItemBookingCardBinding
import com.se114.courtbooking.databinding.ItemBookingFeatureBinding
import java.time.LocalDate
import java.time.format.DateTimeFormatter

internal val dayMonth: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM")

internal fun LocalDate.label(context: Context, today: LocalDate): String {
    val name = when {
        this == today -> context.getString(R.string.home_today)
        dayOfWeek.value == 7 -> context.getString(R.string.booking_detail_sunday)
        else -> "Thứ ${dayOfWeek.value + 1}"
    }
    return "$name · ${format(dayMonth)}"
}

internal class BookingAdapter(private val onClick: (Booking) -> Unit) : RecyclerView.Adapter<BookingAdapter.Holder>() {
    private var items = emptyList<BookingSession>()
    private lateinit var today: LocalDate

    fun show(sessions: List<BookingSession>, currentDay: LocalDate) {
        items = sessions
        today = currentDay
        // Changing the selected week also changes which occurrence has the featured layout.
        notifyDataSetChanged()
    }

    override fun getItemCount() = items.size

    override fun getItemViewType(position: Int): Int =
        if (position == 0 && items[position].tab == BookingTab.UPCOMING && items[position].day != null)
            R.layout.item_booking_feature else R.layout.item_booking_card

    class Holder(
        view: View,
        val time: TextView,
        val facility: TextView,
        val court: TextView,
        val status: TextView,
        val bindDay: (LocalDate?, LocalDate) -> Unit
    ) : RecyclerView.ViewHolder(view)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val inflater = LayoutInflater.from(parent.context)
        if (viewType == R.layout.item_booking_feature) {
            with(ItemBookingFeatureBinding.inflate(inflater, parent, false)) {
                root.clipToOutline = true
                return Holder(root, time, facility, court, status) { day, now ->
                    bookingDay.text = day?.label(root.context, now)
                }
            }
        }
        with(ItemBookingCardBinding.inflate(inflater, parent, false)) {
            return Holder(root, time, facility, court, status) { day, _ ->
                weekday.text = day?.let { BookingRepository.weekdayCodeForDayOfWeek(it.dayOfWeek) }
                number.text = day?.dayOfMonth?.toString()?.padStart(2, '0') ?: "–"
            }
        }
    }

    override fun onBindViewHolder(holder: Holder, position: Int) = with(holder) {
        val row = items[position]
        val booking = row.booking
        val context = itemView.context
        bindDay(row.day, today)
        val kind = if (row.fixed) context.getString(R.string.schedule_fixed)
            else context.getString(R.string.schedule_single)
        val courtName = booking.courtName.ifBlank { row.details.courtName }
        val type = listOf(kind, row.weekdays.joinToString(", ")).filter(String::isNotBlank).joinToString(" ")
        court.text = listOf(courtName, type).filter(String::isNotBlank).joinToString(" · ")
        facility.text = booking.facilityName.ifBlank { row.details.facilityName.ifBlank { context.getString(R.string.inbox_facility) } }
        time.text = if (row.day == null) context.getString(R.string.schedule_undated)
            else "${booking.startTime} – ${booking.endTime}"
        val style = BookingStatusUi.applyBadge(status, booking.status)
        val icon = when (booking.status) {
            "PENDING" -> R.drawable.ic_status_pending
            "CANCELLED" -> R.drawable.ic_status_cancelled
            else -> R.drawable.ic_status_checked
        }
        status.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
        TextViewCompat.setCompoundDrawableTintList(status, ContextCompat.getColorStateList(context, style.textColorRes))
        itemView.setOnClickListener { onClick(row.details) }
    }
}
