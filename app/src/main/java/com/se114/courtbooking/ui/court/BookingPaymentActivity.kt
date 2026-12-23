package com.se114.courtbooking.ui.court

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
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.app.Dialog
import android.view.Window
import android.view.WindowManager
import com.google.firebase.auth.FirebaseAuth
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Booking
import com.se114.courtbooking.data.repository.BookingRepository
import com.se114.courtbooking.data.repository.BookingChanges
import com.se114.courtbooking.databinding.ActivityBookingPaymentBinding
import com.se114.courtbooking.databinding.DialogBookingSuccessBinding
import com.se114.courtbooking.notifications.BookingNotificationHelper
import com.se114.courtbooking.notifications.BookingReminderScheduler
import com.se114.courtbooking.ui.auth.LoginActivity
import com.se114.courtbooking.ui.booking.BookingDetailActivity
import com.se114.courtbooking.utils.enableNightEdgeToEdge
import java.net.URLEncoder
import java.text.NumberFormat
import java.util.Locale

class BookingPaymentActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBookingPaymentBinding
    private val repository by lazy { BookingRepository() }
    private val auth by lazy { FirebaseAuth.getInstance() }
    private val viLocale = Locale.forLanguageTag("vi-VN")

    private var isRecurring = false
    private var facilityId = ""
    private var facilityName = ""
    private var facilityAddress = ""
    private var courtId = ""
    private var courtName = ""
    private var bookingDateIso = ""
    private var startDateIso = ""
    private var endDateIso = ""
    private var weekdays = arrayListOf<String>()
    private var startTime = ""
    private var endTime = ""
    private var durationHours = 1.0
    private var courtPrice = 80000.0
    private var pricePerSession = 80000.0
    private var totalSessions = 1
    private var totalAmount = 80000.0
    private var generatedCode = ""

    private var isSubmitting = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableNightEdgeToEdge()
        binding = ActivityBookingPaymentBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.paymentRoot) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.updatePadding(left = bars.left, top = bars.top, right = bars.right, bottom = bars.bottom)
            insets
        }

        readExtras()
        bindSummary()
        bindQrCard()
        setupListeners()
    }

    private fun readExtras() {
        isRecurring = intent.getBooleanExtra(EXTRA_IS_RECURRING, false)
        facilityId = intent.getStringExtra(EXTRA_FACILITY_ID).orEmpty()
        facilityName = intent.getStringExtra(EXTRA_FACILITY_NAME) ?: "SmashBadminton Center"
        facilityAddress = intent.getStringExtra(EXTRA_FACILITY_ADDRESS).orEmpty()
        courtId = intent.getStringExtra(EXTRA_COURT_ID).orEmpty()
        courtName = intent.getStringExtra(EXTRA_COURT_NAME) ?: "Sân 01"
        bookingDateIso = intent.getStringExtra(EXTRA_BOOKING_DATE_ISO).orEmpty()
        startDateIso = intent.getStringExtra(EXTRA_START_DATE_ISO).orEmpty()
        endDateIso = intent.getStringExtra(EXTRA_END_DATE_ISO).orEmpty()
        weekdays = intent.getStringArrayListExtra(EXTRA_WEEKDAYS) ?: arrayListOf()
        startTime = intent.getStringExtra(EXTRA_START_TIME).orEmpty()
        endTime = intent.getStringExtra(EXTRA_END_TIME).orEmpty()
        durationHours = intent.getDoubleExtra(EXTRA_DURATION_HOURS, 1.0)
        courtPrice = intent.getDoubleExtra(EXTRA_COURT_PRICE, 80000.0)
        pricePerSession = intent.getDoubleExtra(EXTRA_PRICE_PER_SESSION, courtPrice * durationHours)
        totalSessions = intent.getIntExtra(EXTRA_TOTAL_SESSIONS, 1)
        totalAmount = intent.getDoubleExtra(EXTRA_TOTAL_AMOUNT, pricePerSession * totalSessions)
        generatedCode = BookingRepository.generateBookingCode(if (isRecurring) "RC" else "BK")
    }

    private fun bindSummary() {
        binding.tvFacilityName.text = facilityName
        binding.tvFacilityAddress.text = facilityAddress.ifBlank { getString(R.string.booking_detail_facility_address_missing) }
        binding.tvBookingTypeBadge.text = if (isRecurring) "Đặt lịch cố định" else "Đặt sân lẻ"
        binding.tvBookingCode.text = generatedCode
        binding.tvCourtName.text = courtName

        val hoursText = formatNumber(durationHours)
        binding.tvTimeValue.text = "$startTime - $endTime ($hoursText giờ)"

        if (isRecurring) {
            binding.tvDateLabel.text = "Lịch lặp lại"
            binding.tvDateValue.text = BookingRepository.weekdaysDisplayLabel(weekdays)
            binding.rowDateRange.visibility = View.VISIBLE
            binding.tvDateRangeValue.text =
                "${BookingRepository.formatIsoToDisplay(startDateIso)} – ${BookingRepository.formatIsoToDisplay(endDateIso)} ($totalSessions buổi)"
        } else {
            binding.tvDateLabel.text = "Ngày đặt"
            binding.tvDateValue.text = BookingRepository.formatIsoToDisplay(bookingDateIso)
            binding.rowDateRange.visibility = View.GONE
        }

        binding.tvTotalAmount.text = formatMoney(totalAmount)
        val originalTotal = courtPrice * durationHours * totalSessions
        val saving = (originalTotal - totalAmount).coerceAtLeast(0.0)
        binding.tvDiscountDetail.visibility = if (isRecurring && saving > 0) View.VISIBLE else View.GONE
        if (isRecurring && saving > 0 && originalTotal > 0) {
            val percent = formatNumber(saving / originalTotal * 100)
            binding.tvDiscountDetail.text = "Trước giảm: ${formatMoney(originalTotal)}\nGiảm $percent%: −${formatMoney(saving)}"
        }
    }

    private fun bindQrCard() {
        val amountInt = totalAmount.toLong().coerceAtLeast(0L)
        val encodedInfo = URLEncoder.encode(generatedCode, "UTF-8")
        val encodedAccountName = URLEncoder.encode("SMASHFLOW COURT", "UTF-8")
        val qrUrl = "https://img.vietqr.io/image/MB-0901234567-compact2.png?amount=$amountInt&addInfo=$encodedInfo&accountName=$encodedAccountName"

        Glide.with(this)
            .load(qrUrl)
            .placeholder(R.drawable.ic_qr_placeholder)
            .error(R.drawable.ic_qr_placeholder)
            .into(binding.ivQrCode)

        binding.tvBankInfo.text =
            "Ngân hàng: MB Bank\n" +
                "Số tài khoản: 0901234567\n" +
                "Chủ tài khoản: SMASHFLOW COURT\n" +
                "Số tiền: ${formatMoney(totalAmount)}\n" +
                "Nội dung CK: $generatedCode"
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }
        binding.btnConfirmPayment.setOnClickListener { submitBooking() }
    }

    private fun submitBooking() {
        if (isSubmitting) return
        val user = auth.currentUser
        if (user == null) {
            Toast.makeText(this, "Vui lòng đăng nhập để đặt sân!", Toast.LENGTH_SHORT).show()
            startActivity(Intent(this, LoginActivity::class.java))
            return
        }

        isSubmitting = true
        binding.btnConfirmPayment.isEnabled = false
        binding.btnConfirmPayment.text = "Đang xử lý..."

        val paymentStatus = PAYMENT_PAID

        if (isRecurring) {
            repository.createRecurringBooking(
                customerId = user.uid,
                facilityId = facilityId,
                facilityName = facilityName,
                courtId = courtId,
                courtName = courtName,
                daysOfWeek = weekdays,
                startDateIso = startDateIso,
                endDateIso = endDateIso,
                startTime = startTime,
                endTime = endTime,
                durationHours = durationHours,
                courtPrice = courtPrice,
                pricePerSession = pricePerSession,
                totalAmount = totalAmount,
                paymentStatus = paymentStatus,
                bookingCode = generatedCode
            ).addOnSuccessListener { result ->
                isSubmitting = false
                BookingChanges.markChanged(user.uid)
                // Báo ngay đặt thành công và hẹn thông báo nhắc/hoàn thành cho từng buổi con.
                BookingNotificationHelper.showBookingBooked(this, result.summaryBooking, isRecurring = true)
                BookingReminderScheduler.scheduleForBookings(this, user.uid, result.childBookings)
                showSuccessDialog(result.summaryBooking)
            }.addOnFailureListener(::handleBookingFailure)
        } else {
            repository.createSingleBooking(
                customerId = user.uid,
                facilityId = facilityId,
                facilityName = facilityName,
                courtId = courtId,
                courtName = courtName,
                bookingDateIso = bookingDateIso,
                startTime = startTime,
                endTime = endTime,
                durationHours = durationHours,
                courtPrice = courtPrice,
                totalAmount = totalAmount,
                paymentStatus = paymentStatus,
                bookingCode = generatedCode
            ).addOnSuccessListener { createdBooking ->
                isSubmitting = false
                BookingChanges.markChanged(user.uid)
                // Báo ngay đặt thành công và hẹn thông báo nhắc trước 2 giờ + hoàn thành.
                BookingNotificationHelper.showBookingBooked(this, createdBooking, isRecurring = false)
                BookingReminderScheduler.scheduleForBooking(this, user.uid, createdBooking)
                showSuccessDialog(createdBooking)
            }.addOnFailureListener(::handleBookingFailure)
        }
    }

    private fun handleBookingFailure(error: Exception) {
        isSubmitting = false
        binding.btnConfirmPayment.isEnabled = true
        binding.btnConfirmPayment.text = "Tôi đã thanh toán"
        Toast.makeText(
            this,
            error.message ?: "Không thể lưu lịch đặt. Vui lòng thử lại!",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun showSuccessDialog(booking: Booking) {
        val dlgBinding = DialogBookingSuccessBinding.inflate(layoutInflater)
        dlgBinding.tvSuccessTitle.text = if (isRecurring) {
            "Đặt lịch cố định thành công!"
        } else {
            "Đặt sân thành công!"
        }
        val paymentLabel = "Đã thanh toán"
        val scheduleText = if (isRecurring) {
            "${booking.bookingDate} • $startTime - $endTime"
        } else {
            "${BookingRepository.formatIsoToDisplay(bookingDateIso)} • $startTime - $endTime"
        }
        dlgBinding.tvSuccessDetails.text =
            "Mã vé: ${booking.bookingCode}\n" +
                "Sân: ${booking.facilityName} (${booking.courtName})\n" +
                "Thời gian: $scheduleText\n" +
                "Tổng tiền: ${formatMoney(booking.totalAmount)}\n" +
                "Thanh toán: $paymentLabel"

        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(dlgBinding.root)
        dialog.setCancelable(false)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.55f)
        }

        dlgBinding.btnViewBookingDetail.setOnClickListener {
            dialog.dismiss()
            val detailIntent = BookingDetailActivity.createIntent(this, booking, isDemoBooking = false)
            startActivity(detailIntent)
            setResult(RESULT_OK)
            finish()
        }
        dlgBinding.btnBackToSearch.setOnClickListener {
            dialog.dismiss()
            setResult(RESULT_OK)
            finish()
        }
        dialog.show()
        val width = (resources.displayMetrics.widthPixels - 32 * resources.displayMetrics.density).toInt()
            .coerceAtMost((420 * resources.displayMetrics.density).toInt())
        dialog.window?.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT)
    }

    private fun formatMoney(amount: Double): String {
        val formatted = NumberFormat.getIntegerInstance(viLocale).format(amount.toLong())
        return "${formatted}đ"
    }

    private fun formatNumber(value: Double): String =
        NumberFormat.getNumberInstance(viLocale).apply { maximumFractionDigits = 1 }.format(value)

    companion object {
        private const val PAYMENT_PAID = "PAID"

        private const val EXTRA_IS_RECURRING = "EXTRA_IS_RECURRING"
        private const val EXTRA_FACILITY_ID = "EXTRA_FACILITY_ID"
        private const val EXTRA_FACILITY_NAME = "EXTRA_FACILITY_NAME"
        private const val EXTRA_FACILITY_ADDRESS = "EXTRA_FACILITY_ADDRESS"
        private const val EXTRA_COURT_ID = "EXTRA_COURT_ID"
        private const val EXTRA_COURT_NAME = "EXTRA_COURT_NAME"
        private const val EXTRA_BOOKING_DATE_ISO = "EXTRA_BOOKING_DATE_ISO"
        private const val EXTRA_START_DATE_ISO = "EXTRA_START_DATE_ISO"
        private const val EXTRA_END_DATE_ISO = "EXTRA_END_DATE_ISO"
        private const val EXTRA_WEEKDAYS = "EXTRA_WEEKDAYS"
        private const val EXTRA_START_TIME = "EXTRA_START_TIME"
        private const val EXTRA_END_TIME = "EXTRA_END_TIME"
        private const val EXTRA_DURATION_HOURS = "EXTRA_DURATION_HOURS"
        private const val EXTRA_COURT_PRICE = "EXTRA_COURT_PRICE"
        private const val EXTRA_PRICE_PER_SESSION = "EXTRA_PRICE_PER_SESSION"
        private const val EXTRA_TOTAL_SESSIONS = "EXTRA_TOTAL_SESSIONS"
        private const val EXTRA_TOTAL_AMOUNT = "EXTRA_TOTAL_AMOUNT"

        fun createSingleIntent(
            context: Context,
            facilityId: String,
            facilityName: String,
            facilityAddress: String,
            courtId: String,
            courtName: String,
            bookingDateIso: String,
            startTime: String,
            endTime: String,
            durationHours: Double,
            courtPrice: Double,
            totalAmount: Double
        ): Intent = Intent(context, BookingPaymentActivity::class.java).apply {
            putExtra(EXTRA_IS_RECURRING, false)
            putExtra(EXTRA_FACILITY_ID, facilityId)
            putExtra(EXTRA_FACILITY_NAME, facilityName)
            putExtra(EXTRA_FACILITY_ADDRESS, facilityAddress)
            putExtra(EXTRA_COURT_ID, courtId)
            putExtra(EXTRA_COURT_NAME, courtName)
            putExtra(EXTRA_BOOKING_DATE_ISO, bookingDateIso)
            putExtra(EXTRA_START_TIME, startTime)
            putExtra(EXTRA_END_TIME, endTime)
            putExtra(EXTRA_DURATION_HOURS, durationHours)
            putExtra(EXTRA_COURT_PRICE, courtPrice)
            putExtra(EXTRA_TOTAL_AMOUNT, totalAmount)
        }

        fun createRecurringIntent(
            context: Context,
            facilityId: String,
            facilityName: String,
            facilityAddress: String,
            courtId: String,
            courtName: String,
            weekdays: List<String>,
            startDateIso: String,
            endDateIso: String,
            startTime: String,
            endTime: String,
            durationHours: Double,
            courtPrice: Double,
            pricePerSession: Double,
            totalSessions: Int,
            totalAmount: Double
        ): Intent = Intent(context, BookingPaymentActivity::class.java).apply {
            putExtra(EXTRA_IS_RECURRING, true)
            putExtra(EXTRA_FACILITY_ID, facilityId)
            putExtra(EXTRA_FACILITY_NAME, facilityName)
            putExtra(EXTRA_FACILITY_ADDRESS, facilityAddress)
            putExtra(EXTRA_COURT_ID, courtId)
            putExtra(EXTRA_COURT_NAME, courtName)
            putStringArrayListExtra(EXTRA_WEEKDAYS, ArrayList(weekdays))
            putExtra(EXTRA_START_DATE_ISO, startDateIso)
            putExtra(EXTRA_END_DATE_ISO, endDateIso)
            putExtra(EXTRA_START_TIME, startTime)
            putExtra(EXTRA_END_TIME, endTime)
            putExtra(EXTRA_DURATION_HOURS, durationHours)
            putExtra(EXTRA_COURT_PRICE, courtPrice)
            putExtra(EXTRA_PRICE_PER_SESSION, pricePerSession)
            putExtra(EXTRA_TOTAL_SESSIONS, totalSessions)
            putExtra(EXTRA_TOTAL_AMOUNT, totalAmount)
        }
    }
}
