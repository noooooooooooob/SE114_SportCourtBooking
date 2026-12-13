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
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Booking
import com.se114.courtbooking.data.model.RecurringBooking
import com.se114.courtbooking.data.repository.BookingRepository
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
    private var isDemoBooking = false
    private var recurringDocumentRef: DocumentReference? = null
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
        isDemoBooking = intent.getBooleanExtra(EXTRA_IS_DEMO, false)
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
        if (!isDemoBooking && !isRecurring &&
            (status.equals(STATUS_CONFIRMED, true) || status.equals(STATUS_PENDING, true)) &&
            BookingRepository.isSlotEnded(
                binding.tvBookingDate.text.toString(),
                binding.tvEndTime.text.toString()
            )
        ) {
            status = STATUS_COMPLETED
            if (bookingId.isNotBlank()) {
                firestore.collection(COLLECTION_BOOKINGS).document(bookingId)
                    .update("status", STATUS_COMPLETED)
            }
        }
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
            showDefaultDateRange(isPersisted = false)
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

        val facilities = firestore.collection(COLLECTION_FACILITIES)
        facilities.document(facilityId).get().addOnSuccessListener { document ->
            if (document.exists()) {
                bindFacility(document)
            } else {
                // Hỗ trợ ERD lưu id riêng thay vì dùng id đó làm document key.
                facilities.whereEqualTo("id", facilityId).limit(1).get()
                    .addOnSuccessListener { matches -> matches.documents.firstOrNull()?.let(::bindFacility) }
            }
        }
    }

    private fun loadRecurringDetails() {
        val id = recurringBookingId?.takeIf(String::isNotBlank) ?: return

        // Tìm bằng document key trước, rồi thử trường id để tương thích dữ liệu ERD hiện có.
        resolveRecurringDocument(id, ::bindRecurringDetails) {
            showDefaultDateRange(isPersisted = false, sourceMissing = true)
        }
    }

    private fun resolveRecurringDocument(
        id: String,
        onFound: (DocumentSnapshot) -> Unit,
        onMissing: () -> Unit
    ) {
        val collection = firestore.collection(COLLECTION_RECURRING_BOOKINGS)
        collection.document(id).get()
            .addOnSuccessListener { document ->
                if (document.exists()) {
                    onFound(document)
                } else {
                    collection.whereEqualTo("id", id).limit(1).get()
                        .addOnSuccessListener { result ->
                            result.documents.firstOrNull()?.let(onFound) ?: onMissing()
                        }
                        .addOnFailureListener { onMissing() }
                }
            }
            .addOnFailureListener { onMissing() }
    }

    private fun bindRecurringDetails(document: DocumentSnapshot) {
        val recurring = document.toObject(RecurringBooking::class.java)
        if (recurring == null) {
            showDefaultDateRange(isPersisted = false, sourceMissing = true)
            return
        }
        recurringDocumentRef = document.reference
        status = recurring.status
        if (recurring.facilityName.isNotBlank()) binding.tvFacilityName.text = recurring.facilityName
        if (recurring.facilityId.isNotBlank() && facilityId.isBlank()) {
            facilityId = recurring.facilityId
            loadFacilityDetails()
        }

        val weekdayCodes = recurring.daysOfWeek.ifEmpty { weekdayCodesFromLabel() }
        binding.tvWeekdays.text = weekdayCodes
            .mapNotNull(::weekdayLabel)
            .distinct()
            .joinToString(" và ")
            .ifBlank { getString(R.string.booking_detail_weekdays_missing) }
        binding.tvStartTime.text = recurring.startTime.ifBlank { binding.tvStartTime.text }
        binding.tvEndTime.text = recurring.endTime.ifBlank { binding.tvEndTime.text }
        if (recurring.courtName.isNotBlank()) binding.tvCourtName.text = recurring.courtName

        val duration = durationHours(binding.tvStartTime.text.toString(), binding.tvEndTime.text.toString())
        binding.tvDuration.text = getString(R.string.booking_detail_hours, formatNumber(duration))
        binding.tvTotalPrice.text = money(recurring.pricePerSession)
        val hourlyRate = if (duration > 0.0) recurring.pricePerSession / duration else 0.0
        binding.tvHourlyPrice.text = getString(R.string.booking_detail_price_per_session_hour, money(hourlyRate))

        val generatedRange = resolveDateRange(recurring.startDate, recurring.endDate, weekdayCodes)
        showDateRange(generatedRange.first, generatedRange.second, generatedRange.third)
        if (generatedRange.third) {
            // Tự bổ sung chu kỳ một tháng cho bản ghi thiếu ngày; giữ định dạng ISO trong Firestore.
            document.reference.update(
                mapOf("startDate" to generatedRange.first.toString(), "endDate" to generatedRange.second.toString())
            ).addOnSuccessListener {
                binding.tvDateRangeHint.setText(R.string.booking_detail_date_range_saved_hint)
            }
        }
        if (!isDemoBooking &&
            (status.equals(STATUS_CONFIRMED, true) || status.equals(STATUS_PENDING, true)) &&
            BookingRepository.isSlotEnded(
                generatedRange.second.toString(),
                binding.tvEndTime.text.toString()
            )
        ) {
            status = STATUS_COMPLETED
            document.reference.update("status", STATUS_COMPLETED)
            if (bookingId.isNotBlank()) {
                firestore.collection(COLLECTION_BOOKINGS).document(bookingId)
                    .update("status", STATUS_COMPLETED)
            }
        }
        renderStatus()
    }

    private fun bindFacility(document: DocumentSnapshot) {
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

    private fun resolveDateRange(
        startValue: String,
        endValue: String,
        weekdayCodes: List<String>
    ): Triple<LocalDate, LocalDate, Boolean> {
        val generated = defaultDateRange(weekdayCodes)
        val start = parseDate(startValue) ?: generated.first
        val end = parseDate(endValue)?.takeIf { !it.isBefore(start) }
            ?: start.plusMonths(1).minusDays(1)
        val needsPersistence = parseDate(startValue) == null || parseDate(endValue) == null
        return Triple(start, end, needsPersistence)
    }

    private fun showDefaultDateRange(isPersisted: Boolean, sourceMissing: Boolean = false) {
        val codes = weekdayCodesFromLabel()
        val (start, end) = defaultDateRange(codes)
        binding.tvWeekdays.text = codes.mapNotNull(::weekdayLabel).joinToString(" và ")
            .ifBlank { getString(R.string.booking_detail_weekdays_missing) }
        showDateRange(start, end, generated = true)
        binding.tvDateRangeHint.setText(
            if (sourceMissing) R.string.booking_detail_date_range_missing_hint
            else if (isPersisted) R.string.booking_detail_date_range_saved_hint
            else R.string.booking_detail_date_range_default_hint
        )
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
        // Dữ liệu mẫu không có bản ghi server, nên cho hủy cục bộ để người dùng thử được luồng.
        if (isDemoBooking) {
            completeCancellation()
            return
        }
        binding.btnCancelBooking.isEnabled = false

        if (isRecurring) {
            val id = recurringBookingId?.takeIf(String::isNotBlank)
            if (id == null) {
                showCancelFailure(R.string.booking_detail_cancel_missing_id)
                return
            }
            val cancelResolvedRecord: (DocumentSnapshot) -> Unit = { document ->
                cancelRecurringAndOccurrences(document.reference)
            }
            val existingReference = recurringDocumentRef
            if (existingReference != null) {
                cancelRecurringAndOccurrences(existingReference)
            } else {
                resolveRecurringDocument(id, cancelResolvedRecord) {
                    showCancelFailure(R.string.booking_detail_cancel_missing_id)
                }
            }
            return
        }

        if (bookingId.isBlank()) {
            showCancelFailure(R.string.booking_detail_cancel_missing_id)
            return
        }
        firestore.collection(COLLECTION_BOOKINGS).document(bookingId)
            .update("status", STATUS_CANCELLED)
            .addOnSuccessListener { completeCancellation() }
            .addOnFailureListener { showCancelFailure(R.string.booking_detail_cancel_error) }
    }

    private fun cancelRecurringAndOccurrences(recurringReference: DocumentReference) {
        val recurringId = recurringBookingId.orEmpty()
        firestore.collection(COLLECTION_BOOKINGS)
            .whereEqualTo("recurringBookingId", recurringId)
            .get()
            .addOnSuccessListener { snapshot ->
                // Một batch giữ trạng thái lịch gốc và các lượt sinh từ lịch đồng bộ với nhau.
                val batch = firestore.batch()
                batch.update(recurringReference, "status", STATUS_CANCELLED)
                snapshot.documents.forEach { document ->
                    batch.update(document.reference, "status", STATUS_CANCELLED)
                }
                batch.commit()
                    .addOnSuccessListener { completeCancellation() }
                    .addOnFailureListener { showCancelFailure(R.string.booking_detail_cancel_error) }
            }
            .addOnFailureListener { showCancelFailure(R.string.booking_detail_cancel_error) }
    }

    private fun completeCancellation() {
        status = STATUS_CANCELLED
        setResult(RESULT_OK, Intent().putExtra(EXTRA_RESULT_BOOKING_ID, bookingId))
        val message = if (isDemoBooking) {
            R.string.booking_detail_cancel_demo_success
        } else {
            R.string.booking_detail_cancel_success
        }
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun showCancelFailure(message: Int) {
        binding.btnCancelBooking.isEnabled = true
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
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
        private const val EXTRA_IS_DEMO = "is_demo_booking"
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
        fun createIntent(context: Context, booking: Booking, isDemoBooking: Boolean = false): Intent =
            Intent(context, BookingDetailActivity::class.java).apply {
                val recurring = !booking.recurringBookingId.isNullOrBlank()
                putExtra(EXTRA_BOOKING_ID, booking.id)
                putExtra(EXTRA_RECURRING_ID, booking.recurringBookingId)
                putExtra(EXTRA_FACILITY_ID, booking.facilityId)
                putExtra(EXTRA_IS_RECURRING, recurring)
                putExtra(EXTRA_IS_DEMO, isDemoBooking)
                putExtra(EXTRA_STATUS, booking.status)
                putExtra(EXTRA_FACILITY_NAME, booking.facilityName)
                if (isDemoBooking) {
                    val address = when {
                        booking.facilityName.contains("TopSpin", ignoreCase = true) -> "456 Lê Lợi, Quận Bình Thạnh"
                        booking.facilityName.contains("Smash", ignoreCase = true) -> "123 Nguyễn Văn A, Quận 1"
                        else -> ""
                    }
                    putExtra(EXTRA_FACILITY_ADDRESS, address)
                }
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
