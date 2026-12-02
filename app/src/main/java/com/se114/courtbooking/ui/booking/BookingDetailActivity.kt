package com.se114.courtbooking.ui.booking

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.bumptech.glide.Glide
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.firestore.FirebaseFirestore
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Booking
import com.se114.courtbooking.data.model.RecurringBooking
import com.se114.courtbooking.databinding.ActivityBookingDetailBinding
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Hiển thị chi tiết đặt sân thường hoặc lịch cố định theo cùng một mẫu giao diện. */
class BookingDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBookingDetailBinding
    private val firestore by lazy { FirebaseFirestore.getInstance() }

    private var bookingId = ""
    private var recurringBookingId: String? = null
    private var facilityId = ""
    private var isRecurring = false
    private var status = "CONFIRMED"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBookingDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Thêm khoảng trống cho system bars để màn cuộn không bị che nội dung.
        ViewCompat.setOnApplyWindowInsetsListener(binding.detailRoot) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.updatePadding(top = bars.top, bottom = bars.bottom)
            insets
        }

        bindBookingFromIntent()
        loadFacilityDetails()
        loadRecurringDetails()
        binding.btnBack.setOnClickListener { finish() }
        binding.btnCancelBooking.setOnClickListener { confirmCancellation() }
    }

    private fun bindBookingFromIntent() {
        // Các trường có sẵn từ thẻ danh sách được hiển thị ngay, không chờ Firestore.
        bookingId = intent.getStringExtra(EXTRA_BOOKING_ID).orEmpty()
        recurringBookingId = intent.getStringExtra(EXTRA_RECURRING_ID)
        facilityId = intent.getStringExtra(EXTRA_FACILITY_ID).orEmpty()
        isRecurring = intent.getBooleanExtra(EXTRA_IS_RECURRING, false)
        status = intent.getStringExtra(EXTRA_STATUS) ?: STATUS_CONFIRMED

        binding.tvScreenTitle.setText(
            if (isRecurring) R.string.booking_detail_recurring_title else R.string.booking_detail_title
        )
        binding.tvFacilityName.text = intent.getStringExtra(EXTRA_FACILITY_NAME).orEmpty()
        binding.tvFacilityAddress.setText(R.string.booking_detail_facility_address_missing)
        binding.tvCourtName.text = intent.getStringExtra(EXTRA_COURT_NAME).orEmpty()
        binding.tvBookingDate.text = intent.getStringExtra(EXTRA_BOOKING_DATE).orEmpty()
        binding.tvStartTime.text = intent.getStringExtra(EXTRA_START_TIME).orEmpty()
        binding.tvEndTime.text = intent.getStringExtra(EXTRA_END_TIME).orEmpty()

        val duration = intent.getDoubleExtra(EXTRA_DURATION, 2.0)
        binding.tvDuration.text = getString(R.string.booking_detail_hours, formatNumber(duration))
        binding.tvHourlyPrice.text = getString(
            R.string.booking_detail_price_per_hour,
            money(intent.getDoubleExtra(EXTRA_HOURLY_PRICE, 0.0))
        )
        binding.tvTotalPrice.text = money(intent.getDoubleExtra(EXTRA_TOTAL_PRICE, 0.0))

        renderBookingType()
        renderStatus()
    }

    private fun renderBookingType() {
        val recurring = isRecurring
        binding.tvScreenTitle.setText(
            if (recurring) R.string.booking_detail_recurring_title else R.string.booking_detail_title
        )
        binding.tvBookingInfoTitle.setText(
            if (recurring) R.string.booking_detail_recurring_info else R.string.booking_detail_booking_info
        )
        binding.rowBookingDate.visibility = if (recurring) View.GONE else View.VISIBLE
        binding.rowWeekdays.visibility = if (recurring) View.VISIBLE else View.GONE
        binding.rowDateRange.visibility = if (recurring) View.VISIBLE else View.GONE
        binding.cardBookingInfo.setCardBackgroundColor(
            getColor(if (recurring) R.color.home_mint else R.color.booking_detail_card)
        )

        if (recurring) {
            // Dữ liệu tuần có sẵn ở thẻ; ngày bắt đầu/kết thúc sẽ được nạp từ bản ghi recurring.
            binding.tvWeekdays.text = intent.getStringExtra(EXTRA_BOOKING_DATE).orEmpty()
            binding.tvDateRange.text = intent.getStringExtra(EXTRA_DATE_RANGE).orEmpty()
            binding.tvDurationLabel.setText(R.string.booking_detail_duration_per_session)
            binding.tvHourlyPriceLabel.setText(R.string.booking_detail_price_per_session)
            binding.tvTotalLabel.setText(R.string.booking_detail_total_per_session)
            binding.btnCancelBooking.setText(R.string.booking_detail_cancel_recurring)
            binding.tvCancelHint.setText(R.string.booking_detail_recurring_cancel_hint)
        } else {
            binding.tvDurationLabel.setText(R.string.booking_detail_duration)
            binding.tvHourlyPriceLabel.setText(R.string.booking_detail_hourly_price)
            binding.tvTotalLabel.setText(R.string.booking_detail_total)
            binding.btnCancelBooking.setText(R.string.booking_detail_cancel_booking)
            binding.tvCancelHint.setText(R.string.booking_detail_cancel_hint)
        }
    }

    private fun loadFacilityDetails() {
        if (facilityId.isBlank()) return

        // Facility giữ địa chỉ và ảnh; fallback trong layout vẫn được dùng nếu thiếu dữ liệu.
        firestore.collection(COLLECTION_FACILITIES).document(facilityId).get()
            .addOnSuccessListener { document ->
                document.getString("address")?.takeIf(String::isNotBlank)?.let {
                    binding.tvFacilityAddress.text = it
                }
                val imageUrl = (document.get("images") as? List<*>)
                    ?.filterIsInstance<String>()
                    ?.firstOrNull { it.startsWith("https://", ignoreCase = true) }
                if (imageUrl != null) {
                    Glide.with(this)
                        .load(imageUrl)
                        .placeholder(R.drawable.court_photo_placeholder)
                        .error(R.drawable.court_photo_placeholder)
                        .into(binding.ivFacilityImage)
                }
            }
    }

    private fun loadRecurringDetails() {
        val id = recurringBookingId?.takeIf(String::isNotBlank) ?: return

        // Lịch cố định là một bản ghi riêng nên tải ngày áp dụng và giá theo buổi tại đây.
        firestore.collection(COLLECTION_RECURRING_BOOKINGS).document(id).get()
            .addOnSuccessListener { document ->
                val recurring = document.toObject(RecurringBooking::class.java) ?: return@addOnSuccessListener
                status = recurring.status
                if (recurring.facilityName.isNotBlank()) binding.tvFacilityName.text = recurring.facilityName
                if (recurring.facilityId.isNotBlank() && facilityId.isBlank()) {
                    facilityId = recurring.facilityId
                    loadFacilityDetails()
                }
                binding.tvWeekdays.text = recurring.daysOfWeek
                    .mapNotNull(::weekdayLabel)
                    .distinct()
                    .joinToString(getString(R.string.booking_detail_weekday_joiner))
                    .ifBlank { intent.getStringExtra(EXTRA_BOOKING_DATE).orEmpty() }
                binding.tvDateRange.text = getString(
                    R.string.booking_detail_date_range,
                    formatDate(recurring.startDate),
                    formatDate(recurring.endDate)
                )
                binding.tvStartTime.text = recurring.startTime
                binding.tvEndTime.text = recurring.endTime
                if (recurring.courtName.isNotBlank()) binding.tvCourtName.text = recurring.courtName

                val duration = durationHours(recurring.startTime, recurring.endTime)
                binding.tvDuration.text = getString(R.string.booking_detail_hours, formatNumber(duration))
                binding.tvTotalPrice.text = money(recurring.pricePerSession)
                val hourlyRate = if (duration > 0.0) recurring.pricePerSession / duration else 0.0
                binding.tvHourlyPrice.text = getString(
                    R.string.booking_detail_price_per_session_hour,
                    money(hourlyRate)
                )
                renderStatus()
            }
    }

    private fun renderStatus() {
        val (label, icon) = when (status.uppercase(Locale.ROOT)) {
            STATUS_PENDING -> getString(R.string.booking_status_pending) to 0
            STATUS_CANCELLED -> getString(R.string.booking_status_cancelled) to 0
            STATUS_COMPLETED -> getString(R.string.booking_status_completed) to 0
            else -> getString(R.string.booking_status_confirmed) to R.drawable.ic_check
        }
        binding.tvStatus.text = label
        binding.tvStatus.setCompoundDrawablesWithIntrinsicBounds(icon, 0, 0, 0)

        // Chỉ lịch chưa hoàn tất và chưa hủy mới còn thao tác hủy.
        val canCancel = status.equals(STATUS_CONFIRMED, true) || status.equals(STATUS_PENDING, true)
        binding.btnCancelBooking.visibility = if (canCancel) View.VISIBLE else View.GONE
        binding.tvCancelHint.visibility = if (canCancel) View.VISIBLE else View.GONE
        binding.tvCancelHintContainer.visibility = if (canCancel) View.VISIBLE else View.GONE
    }

    private fun confirmCancellation() {
        val message = if (isRecurring) {
            R.string.booking_detail_cancel_recurring_confirm
        } else {
            R.string.booking_detail_cancel_confirm
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.booking_detail_cancel_title)
            .setMessage(message)
            .setNegativeButton(R.string.court_search_cancel, null)
            .setPositiveButton(R.string.booking_detail_cancel_action) { _, _ -> cancelBooking() }
            .show()
    }

    private fun cancelBooking() {
        // Gửi cập nhật vào collection tương ứng sau khi người dùng xác nhận trong hộp thoại.
        val collection = if (isRecurring) COLLECTION_RECURRING_BOOKINGS else COLLECTION_BOOKINGS
        val documentId = if (isRecurring) recurringBookingId.orEmpty() else bookingId
        if (documentId.isBlank()) {
            Toast.makeText(this, R.string.booking_detail_cancel_missing_id, Toast.LENGTH_SHORT).show()
            return
        }

        binding.btnCancelBooking.isEnabled = false
        firestore.collection(collection).document(documentId).update("status", STATUS_CANCELLED)
            .addOnSuccessListener {
                status = STATUS_CANCELLED
                renderStatus()
                Toast.makeText(this, R.string.booking_detail_cancel_success, Toast.LENGTH_SHORT).show()
                setResult(RESULT_OK)
                finish()
            }
            .addOnFailureListener {
                binding.btnCancelBooking.isEnabled = true
                Toast.makeText(this, R.string.booking_detail_cancel_error, Toast.LENGTH_SHORT).show()
            }
    }

    private fun durationHours(start: String, end: String): Double {
        val startMinutes = timeMinutes(start) ?: return 0.0
        val endMinutes = timeMinutes(end) ?: return 0.0
        if (endMinutes <= startMinutes) return 0.0
        return (endMinutes - startMinutes) / 60.0
    }

    private fun timeMinutes(value: String): Int? {
        val parts = value.split(":")
        if (parts.size != 2) return null
        val hour = parts[0].toIntOrNull() ?: return null
        val minute = parts[1].toIntOrNull() ?: return null
        return hour * 60 + minute
    }

    private fun formatDate(value: String): String = runCatching {
        LocalDate.parse(value).format(DateTimeFormatter.ofPattern("dd/MM/yyyy", vietnameseLocale))
    }.getOrDefault(value)

    private fun formatNumber(value: Double): String =
        NumberFormat.getNumberInstance(vietnameseLocale)
            .apply { maximumFractionDigits = 1 }
            .format(value)

    private fun money(value: Double): String = getString(
        R.string.booking_detail_money,
        NumberFormat.getIntegerInstance(vietnameseLocale).format(value)
    )

    private fun weekdayLabel(code: String): String? = when (code.uppercase(Locale.ROOT)) {
        "CN" -> getString(R.string.booking_detail_sunday)
        "T2" -> getString(R.string.booking_detail_monday)
        "T3" -> getString(R.string.booking_detail_tuesday)
        "T4" -> getString(R.string.booking_detail_wednesday)
        "T5" -> getString(R.string.booking_detail_thursday)
        "T6" -> getString(R.string.booking_detail_friday)
        "T7" -> getString(R.string.booking_detail_saturday)
        else -> null
    }

    companion object {
        private const val COLLECTION_BOOKINGS = "bookings"
        private const val COLLECTION_RECURRING_BOOKINGS = "recurring_bookings"
        private const val COLLECTION_FACILITIES = "facilities"
        private const val STATUS_CONFIRMED = "CONFIRMED"
        private const val STATUS_PENDING = "PENDING"
        private const val STATUS_CANCELLED = "CANCELLED"
        private const val STATUS_COMPLETED = "COMPLETED"

        private const val EXTRA_BOOKING_ID = "booking_id"
        private const val EXTRA_RECURRING_ID = "recurring_booking_id"
        private const val EXTRA_FACILITY_ID = "facility_id"
        private const val EXTRA_IS_RECURRING = "is_recurring"
        private const val EXTRA_STATUS = "booking_status"
        private const val EXTRA_FACILITY_NAME = "facility_name"
        private const val EXTRA_COURT_NAME = "court_name"
        private const val EXTRA_BOOKING_DATE = "booking_date"
        private const val EXTRA_START_TIME = "start_time"
        private const val EXTRA_END_TIME = "end_time"
        private const val EXTRA_DURATION = "duration_hours"
        private const val EXTRA_HOURLY_PRICE = "hourly_price"
        private const val EXTRA_TOTAL_PRICE = "total_price"
        private const val EXTRA_DATE_RANGE = "date_range"
        private val vietnameseLocale = Locale("vi", "VN")

        // Chỉ truyền các trường cần hiển thị để Activity không phụ thuộc vào toàn bộ model.
        fun createIntent(context: Context, booking: Booking): Intent =
            Intent(context, BookingDetailActivity::class.java).apply {
                val recurring = !booking.recurringBookingId.isNullOrBlank()
                putExtra(EXTRA_BOOKING_ID, booking.id)
                putExtra(EXTRA_RECURRING_ID, booking.recurringBookingId)
                putExtra(EXTRA_FACILITY_ID, booking.facilityId)
                putExtra(EXTRA_IS_RECURRING, recurring)
                putExtra(EXTRA_STATUS, booking.status)
                putExtra(EXTRA_FACILITY_NAME, booking.facilityName)
                putExtra(EXTRA_COURT_NAME, booking.courtName)
                putExtra(EXTRA_BOOKING_DATE, booking.bookingDate)
                putExtra(EXTRA_START_TIME, booking.startTime)
                putExtra(EXTRA_END_TIME, booking.endTime)
                putExtra(EXTRA_DURATION, booking.durationHours)
                putExtra(EXTRA_HOURLY_PRICE, booking.courtPrice)
                putExtra(EXTRA_TOTAL_PRICE, booking.totalAmount)
            }
    }
}
