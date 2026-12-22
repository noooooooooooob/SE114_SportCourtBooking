package com.se114.courtbooking.ui.court

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.google.firebase.auth.FirebaseAuth
import com.se114.courtbooking.data.model.Booking
import com.se114.courtbooking.data.repository.BookingRepository

sealed class BookingPaymentUiState {
    data object Idle : BookingPaymentUiState()
    data object Submitting : BookingPaymentUiState()
    data object RequireLogin : BookingPaymentUiState()
    data class Success(val booking: Booking) : BookingPaymentUiState()
    data class Error(val message: String) : BookingPaymentUiState()
}

class BookingPaymentViewModel : ViewModel() {
    private val repository = BookingRepository()
    private val auth = FirebaseAuth.getInstance()

    private val _state = MutableLiveData<BookingPaymentUiState>(BookingPaymentUiState.Idle)
    val state: LiveData<BookingPaymentUiState> = _state

    fun submitBooking(
        isRecurring: Boolean,
        facilityId: String,
        facilityName: String,
        courtId: String,
        courtName: String,
        bookingDateIso: String,
        weekdays: List<String>,
        startDateIso: String,
        endDateIso: String,
        startTime: String,
        endTime: String,
        durationHours: Double,
        courtPrice: Double,
        pricePerSession: Double,
        totalAmount: Double,
        paymentStatus: String,
        bookingCode: String
    ) {
        if (_state.value is BookingPaymentUiState.Submitting) return
        val user = auth.currentUser
        if (user == null) {
            _state.value = BookingPaymentUiState.RequireLogin
            return
        }

        _state.value = BookingPaymentUiState.Submitting
        val task = if (isRecurring) {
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
                bookingCode = bookingCode
            )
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
                bookingCode = bookingCode
            )
        }

        task.addOnSuccessListener { created ->
            _state.value = BookingPaymentUiState.Success(created)
        }.addOnFailureListener { error ->
            _state.value = BookingPaymentUiState.Error(
                error.message ?: "Không thể lưu lịch đặt. Vui lòng thử lại!"
            )
        }
    }

    fun resetState() {
        _state.value = BookingPaymentUiState.Idle
    }
}
