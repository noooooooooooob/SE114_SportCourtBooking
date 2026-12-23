package com.se114.courtbooking.ui.booking

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.bumptech.glide.Glide
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FirebaseFirestore
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Booking
import com.se114.courtbooking.data.model.RecurringBooking
import com.se114.courtbooking.data.model.Review
import com.se114.courtbooking.data.repository.BookingRepository
import com.se114.courtbooking.data.repository.BookingChanges
import com.se114.courtbooking.databinding.ActivityBookingDetailBinding
import com.se114.courtbooking.databinding.ItemRecurringSessionBinding
import com.se114.courtbooking.notifications.BookingNotificationHelper
import com.se114.courtbooking.notifications.BookingReminderScheduler
import com.se114.courtbooking.utils.enableNightEdgeToEdge
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Hiển thị chi tiết đặt sân thường hoặc lịch cố định theo cùng một mẫu giao diện. */
class BookingDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBookingDetailBinding

    private var bookingId = ""
    private var facilityId = ""
    private var recurringBookingId: String? = null
    private var isRecurring = false
    private var isDemoBooking = false
    private var status = "CONFIRMED"
    private var recurringDocumentRef: DocumentReference? = null
    private val firestore by lazy { FirebaseFirestore.getInstance() }
    private var childSessions = listOf<Booking>()
    private lateinit var sessionAdapter: RecurringSessionAdapter
    private var selectedRating = 0
    private var savedReview: BookingReview? = null
    private var savedReviewCreatedAt: Timestamp? = null
    private lateinit var reviewStarViews: List<TextView>
    private val reviewStore = BookingReviewStore
    private val auth by lazy { FirebaseAuth.getInstance() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableNightEdgeToEdge()
        binding = ActivityBookingDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Thêm khoảng trống cho system bars để màn cuộn không bị che nội dung.
        ViewCompat.setOnApplyWindowInsetsListener(binding.detailRoot) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime()
            )
            view.updatePadding(left = bars.left, top = bars.top, right = bars.right, bottom = bars.bottom)
            insets
        }

        bindBookingFromIntent()
        setupRecurringSessionsList()
        setupReviewForm()
        binding.btnBack.setOnClickListener { finish() }
        binding.btnCancelBooking.setOnClickListener { confirmCancellation() }
    }

    private fun bindBookingFromIntent() {
        // Màn mẫu lấy toàn bộ thông tin từ thẻ, không tải dữ liệu từ server.
        bookingId = intent.getStringExtra(EXTRA_BOOKING_ID).orEmpty()
        facilityId = intent.getStringExtra(EXTRA_FACILITY_ID).orEmpty()
        recurringBookingId = intent.getStringExtra(EXTRA_RECURRING_BOOKING_ID)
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
        val rawDate = intent.getStringExtra(EXTRA_BOOKING_DATE).orEmpty()
        binding.tvBookingDate.text = if (isRecurring) rawDate else BookingRepository.formatIsoToDisplay(rawDate)
        binding.tvStartTime.text = intent.getStringExtra(EXTRA_START_TIME).orEmpty()
        binding.tvEndTime.text = intent.getStringExtra(EXTRA_END_TIME).orEmpty()

        val duration = intent.getDoubleExtra(EXTRA_DURATION, 2.0)
        binding.tvDuration.text = getString(R.string.booking_detail_hours, formatNumber(duration))
        binding.tvHourlyPrice.text = getString(
            R.string.booking_detail_price_per_hour,
            money(intent.getDoubleExtra(EXTRA_HOURLY_PRICE, 0.0))
        )
        binding.tvTotalPrice.text = money(intent.getDoubleExtra(EXTRA_TOTAL_PRICE, 0.0))

        loadFacilityDetails()
        renderBookingType()
        if (isRecurring) loadRecurringDetails()
        if (!isDemoBooking && !isRecurring &&
            (status.equals(STATUS_CONFIRMED, true) || status.equals(STATUS_PENDING, true)) &&
            BookingRepository.isSlotEnded(
                rawDate,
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
        binding.cardRecurringSessions.visibility = if (recurring) View.VISIBLE else View.GONE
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
            showDefaultDateRange(sourceMissing = true)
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
            showDefaultDateRange(sourceMissing = true)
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
        loadChildBookingsForRecurring(recurring.id, recurring.bookingIds)
    }

    private fun setupRecurringSessionsList() {
        sessionAdapter = RecurringSessionAdapter { session ->
            startActivity(createIntent(this, session, isDemoBooking = isDemoBooking, isRecurringPackage = false))
        }
        binding.rvRecurringSessions.layoutManager = LinearLayoutManager(this)
        binding.rvRecurringSessions.adapter = sessionAdapter
    }

    private fun loadChildBookingsForRecurring(recurringId: String, bookingIds: List<String>) {
        if (!isRecurring) return
        binding.tvSessionsEmpty.visibility = View.VISIBLE
        binding.tvSessionsEmpty.text = "Đang tải danh sách buổi đặt..."

        val queryTask = if (bookingIds.isNotEmpty() && bookingIds.size <= 30) {
            firestore.collection(COLLECTION_BOOKINGS)
                .whereIn(FieldPath.documentId(), bookingIds)
                .get()
        } else {
            firestore.collection(COLLECTION_BOOKINGS)
                .whereEqualTo("recurringBookingId", recurringId)
                .get()
        }

        queryTask.addOnSuccessListener { snapshot ->
            val list = snapshot.documents.mapNotNull { doc ->
                doc.toObject(Booking::class.java)?.apply { id = doc.id }
            }.sortedBy { it.bookingDate }

            childSessions = list
            sessionAdapter.submitList(list)
            binding.tvSessionCountBadge.text = "${list.size} buổi"
            binding.tvSessionsEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
            if (list.isEmpty()) {
                binding.tvSessionsEmpty.text = "Chưa có buổi đặt con nào được liên kết."
            }
        }.addOnFailureListener {
            binding.tvSessionsEmpty.visibility = View.VISIBLE
            binding.tvSessionsEmpty.text = "Không tải được danh sách buổi đặt."
        }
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

    private fun showDefaultDateRange(sourceMissing: Boolean = false) {
        val codes = weekdayCodesFromLabel()
        val (start, end) = defaultDateRange(codes)
        binding.tvWeekdays.text = codes.mapNotNull(::weekdayLabel).joinToString(" và ")
            .ifBlank { getString(R.string.booking_detail_weekdays_missing) }
        showDateRange(start, end, generated = true)
        if (sourceMissing) {
            binding.tvDateRangeHint.setText(R.string.booking_detail_date_range_missing_hint)
        }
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
        if (isDemoBooking) {
            status = STATUS_CANCELLED
            renderStatus()
            setResult(RESULT_OK, Intent().putExtra(EXTRA_RESULT_BOOKING_ID, bookingId))
            Toast.makeText(this, R.string.booking_detail_cancel_demo_success, Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        if (bookingId.isBlank()) {
            Toast.makeText(this, R.string.booking_detail_cancel_missing_id, Toast.LENGTH_SHORT).show()
            return
        }

        binding.btnCancelBooking.isEnabled = false
        if (isRecurring) {
            val targetRecurringId = recurringBookingId?.takeIf(String::isNotBlank) ?: bookingId
            val recurringRef = recurringDocumentRef
                ?: firestore.collection(COLLECTION_RECURRING_BOOKINGS).document(targetRecurringId)

            firestore.collection(COLLECTION_BOOKINGS)
                .whereEqualTo("recurringBookingId", targetRecurringId)
                .get()
                .addOnSuccessListener { snapshot ->
                    val batch = firestore.batch()
                    batch.update(recurringRef, "status", STATUS_CANCELLED)
                    snapshot.documents.forEach { doc ->
                        batch.update(doc.reference, "status", STATUS_CANCELLED)
                    }
                    batch.commit()
                        .addOnSuccessListener {
                            status = STATUS_CANCELLED
                            FirebaseAuth.getInstance().currentUser?.uid?.let(BookingChanges::markChanged)
                            // Hủy toàn bộ thông báo của các buổi con thuộc gói và báo ngay đã hủy.
                            val cancelledIds = snapshot.documents.map { it.id }
                            BookingReminderScheduler.cancelForBookings(this, cancelledIds)
                            BookingNotificationHelper.showBookingCancelled(
                                context = this,
                                bookingId = targetRecurringId,
                                facilityName = binding.tvFacilityName.text.toString(),
                                dateText = binding.tvWeekdays.text.toString(),
                                startTime = binding.tvStartTime.text.toString(),
                                endTime = binding.tvEndTime.text.toString(),
                                isRecurring = true
                            )
                            setResult(RESULT_OK, Intent().putExtra(EXTRA_RESULT_BOOKING_ID, bookingId))
                            Toast.makeText(this, R.string.booking_detail_cancel_success, Toast.LENGTH_SHORT).show()
                            finish()
                        }
                        .addOnFailureListener {
                            binding.btnCancelBooking.isEnabled = true
                            Toast.makeText(this, R.string.booking_detail_cancel_error, Toast.LENGTH_SHORT).show()
                        }
                }
                .addOnFailureListener {
                    binding.btnCancelBooking.isEnabled = true
                    Toast.makeText(this, R.string.booking_detail_cancel_error, Toast.LENGTH_SHORT).show()
                }
            return
        }

        val batch = firestore.batch()
        batch.update(
            firestore.collection(COLLECTION_BOOKINGS).document(bookingId),
            "status",
            STATUS_CANCELLED
        )
        batch.commit()
            .addOnSuccessListener {
                status = STATUS_CANCELLED
                FirebaseAuth.getInstance().currentUser?.uid?.let(BookingChanges::markChanged)
                // Hủy thông báo nhắc/hoàn thành đã hẹn của lịch này và báo ngay đã hủy.
                BookingReminderScheduler.cancelForBooking(this, bookingId)
                BookingNotificationHelper.showBookingCancelled(
                    context = this,
                    bookingId = bookingId,
                    facilityName = binding.tvFacilityName.text.toString(),
                    dateText = intent.getStringExtra(EXTRA_BOOKING_DATE).orEmpty(),
                    startTime = binding.tvStartTime.text.toString(),
                    endTime = binding.tvEndTime.text.toString(),
                    isRecurring = false
                )
                setResult(RESULT_OK, Intent().putExtra(EXTRA_RESULT_BOOKING_ID, bookingId))
                Toast.makeText(this, R.string.booking_detail_cancel_success, Toast.LENGTH_SHORT).show()
                finish()
            }
            .addOnFailureListener {
                binding.btnCancelBooking.isEnabled = true
                Toast.makeText(this, R.string.booking_detail_cancel_error, Toast.LENGTH_SHORT).show()
            }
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

        if (!isDemoBooking && bookingId.isNotBlank()) {
            loadReviewFromFirestore()
        }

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

            if (isDemoBooking || bookingId.isBlank()) {
                val review = BookingReview(selectedRating, comment)
                reviewStore.save(bookingId, review)
                savedReview = review
                showSavedReview(review)
            } else {
                saveReviewToFirestore(selectedRating, comment)
            }
        }
    }

    private fun loadReviewFromFirestore() {
        firestore.collection(COLLECTION_REVIEWS).document(bookingId).get()
            .addOnSuccessListener { doc ->
                if (!doc.exists() || isDestroyed || isFinishing) return@addOnSuccessListener
                val rating = (doc.getDouble("rating") ?: 5.0).toInt().coerceIn(1, 5)
                val comment = doc.getString("comment").orEmpty()
                if (comment.isBlank()) return@addOnSuccessListener
                savedReviewCreatedAt = doc.getTimestamp("createdAt")
                val review = BookingReview(rating, comment)
                reviewStore.save(bookingId, review)
                savedReview = review
                selectedRating = rating
                binding.etReviewComment.setText(comment)
                showSavedReview(review)
                renderRatingSelection()
            }
    }

    private fun saveReviewToFirestore(rating: Int, comment: String) {
        val user = auth.currentUser
        if (user == null) {
            Toast.makeText(this, R.string.voyager_login_required, Toast.LENGTH_SHORT).show()
            return
        }
        if (facilityId.isBlank()) {
            Toast.makeText(this, R.string.booking_review_error, Toast.LENGTH_SHORT).show()
            return
        }

        // Ghi nhận đánh giá mới hay chỉnh sửa để chỉ bắn thông báo cảm ơn ở lần đánh giá đầu.
        val isNewReview = savedReview == null
        binding.btnSubmitReview.isEnabled = false
        firestore.collection(COLLECTION_USERS).document(user.uid).get()
            .continueWithTask { userTask ->
                val customerName = userTask.takeIf { it.isSuccessful }?.result?.getString("fullName")
                    ?.takeIf { it.isNotBlank() }
                    ?: user.displayName?.takeIf { it.isNotBlank() }
                    ?: getString(R.string.profile_default_name)

                val createdAt = savedReviewCreatedAt ?: Timestamp.now()
                val reviewDoc = Review(
                    id = bookingId,
                    bookingId = bookingId,
                    customerId = user.uid,
                    customerName = customerName,
                    facilityId = facilityId,
                    rating = rating.toDouble(),
                    comment = comment,
                    createdAt = createdAt
                )
                savedReviewCreatedAt = createdAt
                firestore.collection(COLLECTION_REVIEWS).document(bookingId).set(reviewDoc)
            }
            .addOnSuccessListener {
                if (isDestroyed || isFinishing) return@addOnSuccessListener
                binding.btnSubmitReview.isEnabled = true
                val review = BookingReview(rating, comment)
                reviewStore.save(bookingId, review)
                savedReview = review
                showSavedReview(review)
                if (isNewReview) {
                    BookingNotificationHelper.showReviewThanks(
                        context = this,
                        bookingId = bookingId,
                        facilityName = binding.tvFacilityName.text.toString(),
                        rating = rating
                    )
                }
                updateFacilityRating()
            }
            .addOnFailureListener {
                if (isDestroyed || isFinishing) return@addOnFailureListener
                binding.btnSubmitReview.isEnabled = true
                Toast.makeText(this, R.string.booking_review_error, Toast.LENGTH_SHORT).show()
            }
    }

    private fun updateFacilityRating() {
        if (facilityId.isBlank()) return
        firestore.collection(COLLECTION_REVIEWS)
            .whereEqualTo("facilityId", facilityId)
            .get()
            .addOnSuccessListener { snapshot ->
                val ratings = snapshot.documents.mapNotNull { it.getDouble("rating") }
                if (ratings.isEmpty()) return@addOnSuccessListener
                val avg = kotlin.math.round((ratings.average()) * 10.0) / 10.0
                val values = mapOf("ratingAvg" to avg, "ratingCount" to ratings.size)
                val facilities = firestore.collection(COLLECTION_FACILITIES)
                facilities.document(facilityId).get().addOnSuccessListener { document ->
                    if (document.exists()) {
                        document.reference.update(values)
                            .addOnFailureListener { Log.w("BookingDetail", "Unable to update facility rating", it) }
                    } else {
                        facilities.whereEqualTo("id", facilityId).limit(1).get()
                            .addOnSuccessListener { matches ->
                                matches.documents.firstOrNull()?.reference?.update(values)
                                    ?.addOnFailureListener { Log.w("BookingDetail", "Unable to update facility rating", it) }
                            }
                            .addOnFailureListener { Log.w("BookingDetail", "Unable to resolve facility", it) }
                    }
                }.addOnFailureListener { Log.w("BookingDetail", "Unable to resolve facility", it) }
            }
            .addOnFailureListener { Log.w("BookingDetail", "Unable to load reviews for rating", it) }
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

    private inner class RecurringSessionAdapter(
        private val onSessionClick: (Booking) -> Unit
    ) : RecyclerView.Adapter<RecurringSessionAdapter.SessionHolder>() {

        private var items: List<Booking> = emptyList()

        fun submitList(newList: List<Booking>) {
            items = newList
            notifyDataSetChanged()
        }

        inner class SessionHolder(val b: ItemRecurringSessionBinding) : RecyclerView.ViewHolder(b.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SessionHolder {
            val b = ItemRecurringSessionBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return SessionHolder(b)
        }

        override fun onBindViewHolder(holder: SessionHolder, position: Int) {
            val session = items[position]
            holder.b.tvSessionIndex.text = "${position + 1}"

            val parsed = parseDate(session.bookingDate)
            val dayLabel = parsed?.let {
                when (it.dayOfWeek) {
                    java.time.DayOfWeek.MONDAY -> "Thứ 2"
                    java.time.DayOfWeek.TUESDAY -> "Thứ 3"
                    java.time.DayOfWeek.WEDNESDAY -> "Thứ 4"
                    java.time.DayOfWeek.THURSDAY -> "Thứ 5"
                    java.time.DayOfWeek.FRIDAY -> "Thứ 6"
                    java.time.DayOfWeek.SATURDAY -> "Thứ 7"
                    java.time.DayOfWeek.SUNDAY -> "Chủ nhật"
                }
            }
            val dateDisplay = formatDate(session.bookingDate)
            holder.b.tvSessionDate.text = if (dayLabel != null) "$dayLabel, $dateDisplay" else dateDisplay
            holder.b.tvSessionTimePrice.text = "${session.startTime} - ${session.endTime} • ${money(session.totalAmount)}"

            BookingStatusUi.applyBadge(holder.b.tvSessionStatus, session.status)
            holder.itemView.setOnClickListener { onSessionClick(session) }
        }

        override fun getItemCount(): Int = items.size
    }

    companion object {
        private const val STATUS_CONFIRMED = "CONFIRMED"
        private const val STATUS_PENDING = "PENDING"
        private const val STATUS_CANCELLED = "CANCELLED"
        private const val STATUS_COMPLETED = "COMPLETED"

        private const val EXTRA_BOOKING_ID = "booking_id"
        private const val EXTRA_FACILITY_ID = "facility_id"
        private const val EXTRA_RECURRING_BOOKING_ID = "recurring_booking_id"
        private const val EXTRA_IS_DEMO = "is_demo_booking"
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
        private const val COLLECTION_BOOKINGS = "bookings"
        private const val COLLECTION_RECURRING_BOOKINGS = "recurring_bookings"
        private const val COLLECTION_FACILITIES = "facilities"
        private const val COLLECTION_REVIEWS = "reviews"
        private const val COLLECTION_USERS = "users"

        fun createIntent(
            context: Context,
            booking: Booking,
            isDemoBooking: Boolean = booking.id.startsWith("demo-"),
            isRecurringPackage: Boolean = !booking.recurringBookingId.isNullOrBlank()
        ): Intent =
            Intent(context, BookingDetailActivity::class.java).apply {
                val recurring = isRecurringPackage
                putExtra(EXTRA_BOOKING_ID, booking.id)
                putExtra(EXTRA_FACILITY_ID, booking.facilityId)
                putExtra(EXTRA_RECURRING_BOOKING_ID, booking.recurringBookingId)
                putExtra(EXTRA_IS_DEMO, isDemoBooking)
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
