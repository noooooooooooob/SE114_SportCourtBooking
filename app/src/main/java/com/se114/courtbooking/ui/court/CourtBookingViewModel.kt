package com.se114.courtbooking.ui.court

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.google.firebase.auth.FirebaseAuth
import com.se114.courtbooking.data.model.Court
import com.se114.courtbooking.data.repository.BookingRepository
import com.se114.courtbooking.data.repository.RecurringConflict

sealed class RecurringCheckResult {
    data object Idle : RecurringCheckResult()
    data object Checking : RecurringCheckResult()
    data object Available : RecurringCheckResult()
    data class Conflict(val conflicts: List<RecurringConflict>) : RecurringCheckResult()
    data class Error(val message: String) : RecurringCheckResult()
}

class CourtBookingViewModel : ViewModel() {
    private val repository = BookingRepository()
    private val auth = FirebaseAuth.getInstance()

    private var availabilityRequestId = 0

    private val _courts = MutableLiveData<List<Court>>()
    val courts: LiveData<List<Court>> = _courts

    private val _bookedSlotStarts = MutableLiveData<Set<String>>(emptySet())
    val bookedSlotStarts: LiveData<Set<String>> = _bookedSlotStarts

    private val _recurringCheck = MutableLiveData<RecurringCheckResult>(RecurringCheckResult.Idle)
    val recurringCheck: LiveData<RecurringCheckResult> = _recurringCheck

    fun isSignedIn(): Boolean = auth.currentUser != null

    fun loadCourts(facilityId: String) {
        _courts.value = BookingRepository.defaultCourts(facilityId)
        if (facilityId.isBlank() || facilityId == "demo") return
        repository.getActiveCourts(facilityId)
            .addOnSuccessListener { loaded ->
                if (loaded.isNotEmpty()) {
                    _courts.value = loaded
                }
            }
    }

    fun loadSlotAvailability(courtId: String, dateIso: String) {
        val requestId = ++availabilityRequestId
        repository.getOccupiedSlotsForDate(courtId, dateIso)
            .addOnSuccessListener { occupied ->
                if (requestId == availabilityRequestId) {
                    _bookedSlotStarts.value = occupied
                }
            }
            .addOnFailureListener {
                if (requestId == availabilityRequestId) {
                    _bookedSlotStarts.value = emptySet()
                }
            }
    }

    fun loadRecurringSlotAvailability(
        courtId: String,
        weekdays: List<String>,
        startDateIso: String,
        endDateIso: String
    ) {
        val requestId = ++availabilityRequestId
        if (weekdays.isEmpty()) {
            _bookedSlotStarts.value = emptySet()
            return
        }
        repository.getOccupiedSlotsForRecurring(
            courtId = courtId,
            daysOfWeek = weekdays,
            startDateIso = startDateIso,
            endDateIso = endDateIso
        ).addOnSuccessListener { occupied ->
            if (requestId == availabilityRequestId) {
                _bookedSlotStarts.value = occupied
            }
        }.addOnFailureListener {
            if (requestId == availabilityRequestId) {
                _bookedSlotStarts.value = emptySet()
            }
        }
    }

    fun checkRecurringConflicts(
        courtId: String,
        weekdays: List<String>,
        startDateIso: String,
        endDateIso: String,
        startTime: String,
        endTime: String
    ) {
        if (_recurringCheck.value is RecurringCheckResult.Checking) return
        _recurringCheck.value = RecurringCheckResult.Checking
        repository.checkRecurringConflicts(
            courtId = courtId,
            daysOfWeek = weekdays,
            startDateIso = startDateIso,
            endDateIso = endDateIso,
            startTime = startTime,
            endTime = endTime
        ).addOnSuccessListener { conflicts ->
            _recurringCheck.value = if (conflicts.isEmpty()) {
                RecurringCheckResult.Available
            } else {
                RecurringCheckResult.Conflict(conflicts)
            }
        }.addOnFailureListener { error ->
            _recurringCheck.value = RecurringCheckResult.Error(
                error.message ?: "Không kiểm tra được lịch trống. Vui lòng thử lại!"
            )
        }
    }

    fun resetRecurringCheck() {
        _recurringCheck.value = RecurringCheckResult.Idle
    }
}
