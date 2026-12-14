package com.se114.courtbooking.ui.booking

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Booking
import com.se114.courtbooking.databinding.ActivityBookingDetailBinding
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Hiển thị chi tiết đặt sân thường hoặc lịch cố định theo cùng một mẫu giao diện. */
class BookingDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBookingDetailBinding

    private var bookingId = ""
    private var isRecurring = false
    private var status = "CONFIRMED"
    private var selectedRating = 0
    private var savedReview: BookingReview? = null
    private lateinit var reviewStarViews: List<TextView>
    private val reviewStore = BookingReviewStore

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
        setupReviewForm()
        binding.btnBack.setOnClickListener { finish() }
        binding.btnCancelBooking.setOnClickListener { confirmCancellation() }
    }

    private fun bindBookingFromIntent() {
        // Màn mẫu lấy toàn bộ thông tin từ thẻ, không tải dữ liệu từ server.
        bookingId = intent.getStringExtra(EXTRA_BOOKING_ID).orEmpty()
        isRecurring = intent.getBooleanExtra(EXTRA_IS_RECURRING, false)
        status = intent.getStringExtra(EXTRA_STATUS) ?: STATUS_CONFIRMED

        binding.tvScreenTitle.setText(
            if (isRecurring) R.string.booking_detail_recurring_title else R.string.booking_detail_title
        )
        binding.tvFacilityName.text = intent.getStringExtra(EXTRA_FACILITY_NAME).orEmpty()
        val fallbackAddress = intent.getStringExtra(EXTRA_FACILITY_ADDRESS)
        if (fallbackAddress.isNullOrBlank()) {
            binding.tvFacilityAddress.setText(R.string.booking_detail_facility_address_missing)
        } else {
            binding.tvFacilityAddress.text = fallbackAddress
        }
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
            // Ngày áp dụng sẽ lấy từ lịch gốc hoặc được đề xuất nếu dữ liệu cũ còn thiếu.
            binding.tvWeekdays.text = intent.getStringExtra(EXTRA_BOOKING_DATE).orEmpty()
            showDefaultDateRange()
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

    private fun showDefaultDateRange() {
        val codes = weekdayCodesFromLabel()
        val (start, end) = defaultDateRange(codes)
        binding.tvWeekdays.text = codes.mapNotNull(::weekdayLabel).joinToString(" và ")
            .ifBlank { getString(R.string.booking_detail_weekdays_missing) }
        showDateRange(start, end, generated = true)
    }

    private fun showDateRange(start: LocalDate, end: LocalDate, generated: Boolean) {
        binding.tvDateRange.text = getString(
            R.string.booking_detail_date_range,
            formatDate(start.toString()),
            formatDate(end.toString())
        )
        binding.tvDateRangeHint.visibility = View.VISIBLE
        if (generated) binding.tvDateRangeHint.setText(R.string.booking_detail_date_range_default_hint)
        else binding.tvDateRangeHint.visibility = View.GONE
    }

    private fun defaultDateRange(weekdayCodes: List<String>): Pair<LocalDate, LocalDate> {
        val today = LocalDate.now()
        val weekdayNumbers = weekdayCodes.mapNotNull(::weekdayNumber).toSet()
        val firstDate = if (weekdayNumbers.isEmpty()) {
            today.plusDays(1)
        } else {
            (0L..6L)
                .map { offset -> today.plusDays(offset) }
                .firstOrNull { it.dayOfWeek.value % 7 in weekdayNumbers }
                ?: today.plusDays(1)
        }
        return firstDate to firstDate.plusMonths(1).minusDays(1)
    }

    private fun weekdayCodesFromLabel(): List<String> {
        val label = intent.getStringExtra(EXTRA_BOOKING_DATE).orEmpty()
        val codes = Regex("Thứ\\s*([2-7])|Chủ nhật", RegexOption.IGNORE_CASE)
            .findAll(label)
            .map { match ->
                if (match.value.contains("Chủ", ignoreCase = true)) "CN" else "T${match.groupValues[1]}"
            }
            .distinct()
            .toList()
        return codes
    }

    private fun weekdayNumber(code: String): Int? = when (code.uppercase(Locale.ROOT)) {
        "CN" -> 0
        "T2" -> 1
        "T3" -> 2
        "T4" -> 3
        "T5" -> 4
        "T6" -> 5
        "T7" -> 6
        else -> null
    }

    private fun renderStatus() {
        val style = BookingStatusUi.applyBadge(binding.tvStatus, status)
        binding.tvStatusMessage.setText(style.messageRes)
        binding.tvStatusMessage.setTextColor(getColor(style.textColorRes))
        binding.tvStatusMessage.setBackgroundResource(style.backgroundRes)

        // Chỉ lịch chưa hoàn tất và chưa hủy mới còn thao tác hủy.
        val canCancel = status.equals(STATUS_CONFIRMED, true) || status.equals(STATUS_PENDING, true)
        binding.btnCancelBooking.visibility = if (canCancel) View.VISIBLE else View.GONE
        binding.tvCancelHint.visibility = if (canCancel) View.VISIBLE else View.GONE
        binding.tvCancelHintContainer.visibility = if (canCancel) View.VISIBLE else View.GONE
        binding.cardReview.visibility = if (status.equals(STATUS_COMPLETED, true)) View.VISIBLE else View.GONE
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
            .setNegativeButton(R.string.booking_detail_keep_booking, null)
            .setPositiveButton(R.string.booking_detail_cancel_action) { _, _ -> cancelBooking() }
            .show()
    }

    private fun cancelBooking() {
        completeCancellation()
    }

    private fun completeCancellation() {
        status = STATUS_CANCELLED
        setResult(RESULT_OK, Intent().putExtra(EXTRA_RESULT_BOOKING_ID, bookingId))
        Toast.makeText(this, R.string.booking_detail_cancel_demo_success, Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun setupReviewForm() {
        reviewStarViews = listOf(
            binding.reviewStar1,
            binding.reviewStar2,
            binding.reviewStar3,
            binding.reviewStar4,
            binding.reviewStar5
        )
        reviewStarViews.forEachIndexed { index, star ->
            star.contentDescription = getString(R.string.booking_review_star_accessibility, index + 1)
            star.setOnClickListener {
                selectedRating = index + 1
                renderRatingSelection()
            }
        }

        savedReview = reviewStore.load(bookingId)
        savedReview?.let { review ->
            selectedRating = review.rating
            binding.etReviewComment.setText(review.comment)
            showSavedReview(review)
        }
        renderRatingSelection()

        binding.btnEditReview.setOnClickListener {
            val review = savedReview ?: return@setOnClickListener
            selectedRating = review.rating
            binding.etReviewComment.setText(review.comment)
            binding.reviewSummary.visibility = View.GONE
            binding.reviewForm.visibility = View.VISIBLE
            binding.btnSubmitReview.setText(R.string.booking_review_update)
            renderRatingSelection()
        }

        binding.btnSubmitReview.setOnClickListener {
            if (selectedRating !in 1..5) {
                Toast.makeText(this, R.string.booking_review_rating_required, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val comment = binding.etReviewComment.text?.toString()?.trim().orEmpty()
            if (comment.isEmpty()) {
                binding.etReviewComment.error = getString(R.string.booking_review_comment_required)
                return@setOnClickListener
            }
            binding.etReviewComment.error = null

            val review = BookingReview(selectedRating, comment)
            reviewStore.save(bookingId, review)
            savedReview = review
            showSavedReview(review)
            Toast.makeText(this, R.string.booking_review_demo_submitted, Toast.LENGTH_SHORT).show()
        }
    }

    private fun renderRatingSelection() {
        reviewStarViews.forEachIndexed { index, star ->
            val isSelected = index < selectedRating
            star.text = if (isSelected) "★" else "☆"
            star.setTextColor(
                getColor(if (isSelected) R.color.smash_primary else R.color.home_hint)
            )
        }
        binding.tvRatingValue.text = if (selectedRating == 0) {
            getString(R.string.booking_review_rating_prompt)
        } else {
            getString(R.string.booking_review_rating_selected, selectedRating)
        }
    }

    private fun showSavedReview(review: BookingReview) {
        binding.tvSavedReviewStars.text = "★".repeat(review.rating) + "☆".repeat(5 - review.rating)
        binding.tvSavedReviewStars.contentDescription =
            getString(R.string.booking_review_rating_summary, review.rating)
        binding.tvSavedReviewRating.text = getString(R.string.booking_review_rating_summary, review.rating)
        binding.tvSavedReviewComment.text = review.comment
        binding.reviewForm.visibility = View.GONE
        binding.reviewSummary.visibility = View.VISIBLE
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
        parseDate(value)?.format(DateTimeFormatter.ofPattern("dd/MM/yyyy", vietnameseLocale))
            ?: value
    }.getOrDefault(value)

    private fun parseDate(value: String): LocalDate? = runCatching {
        LocalDate.parse(value)
    }.getOrNull() ?: runCatching {
        LocalDate.parse(value, DateTimeFormatter.ofPattern("d/M/yyyy", vietnameseLocale))
    }.getOrNull()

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
        private const val STATUS_CONFIRMED = "CONFIRMED"
        private const val STATUS_PENDING = "PENDING"
        private const val STATUS_CANCELLED = "CANCELLED"
        private const val STATUS_COMPLETED = "COMPLETED"

        private const val EXTRA_BOOKING_ID = "booking_id"
        private const val EXTRA_IS_RECURRING = "is_recurring"
        private const val EXTRA_STATUS = "booking_status"
        private const val EXTRA_FACILITY_NAME = "facility_name"
        private const val EXTRA_FACILITY_ADDRESS = "facility_address"
        private const val EXTRA_COURT_NAME = "court_name"
        private const val EXTRA_BOOKING_DATE = "booking_date"
        private const val EXTRA_START_TIME = "start_time"
        private const val EXTRA_END_TIME = "end_time"
        private const val EXTRA_DURATION = "duration_hours"
        private const val EXTRA_HOURLY_PRICE = "hourly_price"
        private const val EXTRA_TOTAL_PRICE = "total_price"
        const val EXTRA_RESULT_BOOKING_ID = "cancelled_booking_id"
        private val vietnameseLocale = Locale("vi", "VN")

        // Chỉ truyền các trường cần hiển thị để Activity không phụ thuộc vào toàn bộ model.
        fun createIntent(context: Context, booking: Booking): Intent =
            Intent(context, BookingDetailActivity::class.java).apply {
                val recurring = !booking.recurringBookingId.isNullOrBlank()
                putExtra(EXTRA_BOOKING_ID, booking.id)
                putExtra(EXTRA_IS_RECURRING, recurring)
                putExtra(EXTRA_STATUS, booking.status)
                putExtra(EXTRA_FACILITY_NAME, booking.facilityName)
                val address = when {
                    booking.facilityName.contains("TopSpin", ignoreCase = true) -> "456 Lê Lợi, Quận Bình Thạnh"
                    booking.facilityName.contains("Shuttle", ignoreCase = true) -> "45 Lê Văn Sỹ, Quận 3"
                    booking.facilityName.contains("Smash", ignoreCase = true) -> "123 Nguyễn Văn A, Quận 1"
                    else -> ""
                }
                putExtra(EXTRA_FACILITY_ADDRESS, address)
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
