package com.se114.courtbooking.ui.booking

import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.google.firebase.auth.FirebaseAuth
import com.se114.courtbooking.data.repository.BookingChanges
import com.se114.courtbooking.data.repository.BookingRepository
import java.time.LocalDate

internal sealed class MyBookingsUiState {
    data object Loading : MyBookingsUiState()
    data class Loaded(val bookings: List<BookingSession>) : MyBookingsUiState()
    data class Failed(val keepSessions: Boolean) : MyBookingsUiState()
}

internal class MyBookingsViewModel : ViewModel() {
    private val repository = BookingRepository()
    private val auth = FirebaseAuth.getInstance()
    private var request = 0

    private data class LoadKey(val uid: String, val revision: Long, val day: LocalDate)
    private var cachedSessions: List<BookingSession>? = null
    private var loadedKey: LoadKey? = null
    private var loadingKey: LoadKey? = null

    private val _state = MutableLiveData<MyBookingsUiState>()
    val state: LiveData<MyBookingsUiState> = _state

    fun loadBookings(today: LocalDate, force: Boolean = false) {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            request++
            cachedSessions = null
            loadedKey = null
            loadingKey = null
            _state.value = MyBookingsUiState.Loaded(emptyList())
            return
        }

        val key = LoadKey(uid, BookingChanges.revision(uid), today)
        if (loadingKey == key || (!force && loadedKey == key)) {
            cachedSessions?.let { _state.value = MyBookingsUiState.Loaded(it) }
            return
        }
        if (loadedKey?.uid != uid) {
            cachedSessions = null
            loadedKey = null
            _state.value = MyBookingsUiState.Loaded(emptyList())
        }

        val current = ++request
        loadingKey = key
        _state.value = MyBookingsUiState.Loading
        repository.loadCustomerSchedule(uid)
            .addOnSuccessListener { schedule ->
                if (current != request || auth.currentUser?.uid != uid) return@addOnSuccessListener
                loadingKey = null
                val sessions = schedule.sessions()
                cachedSessions = sessions
                loadedKey = key
                _state.value = MyBookingsUiState.Loaded(sessions)
            }
            .addOnFailureListener { error ->
                if (current != request) return@addOnFailureListener
                loadingKey = null
                Log.e("MyBookingsViewModel", "Unable to load bookings", error)
                _state.value = MyBookingsUiState.Failed(keepSessions = cachedSessions != null)
            }
    }

    fun cancelPendingRequests() {
        request++
        loadingKey = null
    }
}
