package com.se114.courtbooking.ui.booking

import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.google.firebase.auth.FirebaseAuth
import com.se114.courtbooking.data.repository.BookingRepository

internal sealed class MyBookingsUiState {
    data object Loading : MyBookingsUiState()
    data class Loaded(val bookings: List<BookingSession>) : MyBookingsUiState()
    data object Failed : MyBookingsUiState()
}

internal class MyBookingsViewModel : ViewModel() {
    private val repository = BookingRepository()
    private val auth = FirebaseAuth.getInstance()
    private var request = 0

    private val _state = MutableLiveData<MyBookingsUiState>()
    val state: LiveData<MyBookingsUiState> = _state

    fun loadBookings() {
        val current = ++request
        val uid = auth.currentUser?.uid
        if (uid == null) {
            _state.value = MyBookingsUiState.Loaded(emptyList())
            return
        }
        _state.value = MyBookingsUiState.Loading
        repository.loadCustomerSchedule(uid)
            .addOnSuccessListener { schedule ->
                if (current == request) {
                    _state.value = MyBookingsUiState.Loaded(schedule.sessions())
                }
            }
            .addOnFailureListener { error ->
                if (current != request) return@addOnFailureListener
                Log.e("MyBookingsViewModel", "Unable to load bookings", error)
                _state.value = MyBookingsUiState.Failed
            }
    }

    fun cancelPendingRequests() {
        request++
    }
}
