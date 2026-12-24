package com.se114.courtbooking.ui.home

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import com.se114.courtbooking.data.model.Facility
import com.se114.courtbooking.data.repository.BookingInbox
import com.se114.courtbooking.data.repository.FacilityRepository
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

internal class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val facilityRepository = FacilityRepository()
    private var inboxListener: ListenerRegistration? = null
    private var listeningUid: String? = null

    private var rawFacilities: List<Facility>? = null

    private val _featuredCourts = MutableLiveData<List<HomeFeaturedCourt>>()
    val featuredCourts: LiveData<List<HomeFeaturedCourt>> = _featuredCourts

    private val _featuredError = MutableLiveData<String?>()
    val featuredError: LiveData<String?> = _featuredError

    private val _hasUnreadNotifications = MutableLiveData(false)
    val hasUnreadNotifications: LiveData<Boolean> = _hasUnreadNotifications

    private val _selectedDate = MutableLiveData<LocalDate?>(null)
    val selectedDate: LiveData<LocalDate?> = _selectedDate

    private val _selectedDistrict = MutableLiveData<String?>(null)
    val selectedDistrict: LiveData<String?> = _selectedDistrict

    fun currentFacilities(): List<Facility>? = rawFacilities

    fun loadFeaturedCourts() {
        facilityRepository.getActiveFacilities()
            .addOnSuccessListener { facilities ->
                rawFacilities = facilities
                _featuredCourts.value = facilities.featuredCourts().map { facility ->
                    HomeFeaturedCourt(
                        name = facility.name,
                        address = facility.address,
                        price = facility.minPrice?.let {
                            String.format(Locale("vi", "VN"), "%,.0f", it)
                        } ?: "—",
                        rating = String.format(
                            Locale("vi", "VN"), "%.1f (%d)",
                            facility.ratingAvg, facility.ratingCount
                        ),
                        imageUrl = facility.images.firstOrNull()
                    )
                }
                _featuredError.value = null
            }
            .addOnFailureListener { error ->
                Log.w("HomeViewModel", "Unable to load featured facilities", error)
                _featuredCourts.value = emptyList()
                _featuredError.value = "Không tải được danh sách sân nổi bật."
            }
    }

    fun reloadFacilities(onComplete: (List<Facility>?) -> Unit) {
        facilityRepository.getActiveFacilities()
            .addOnSuccessListener { facilities ->
                rawFacilities = facilities
                onComplete(facilities)
            }
            .addOnFailureListener {
                onComplete(null)
            }
    }

    fun selectDate(date: LocalDate?) {
        _selectedDate.value = date
    }

    fun selectDistrict(district: String?) {
        _selectedDistrict.value = district
    }

    fun startInboxListener() {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        if (uid == null) {
            stopInboxListener()
            _hasUnreadNotifications.value = false
            return
        }
        if (inboxListener != null && listeningUid == uid) return
        stopInboxListener()
        listeningUid = uid
        inboxListener = BookingInbox(getApplication(), uid, syncReminders = true).listen(
            onError = { _hasUnreadNotifications.value = false },
            onNotices = { notices -> _hasUnreadNotifications.value = notices.any { it.unread } }
        )
    }

    fun stopInboxListener() {
        inboxListener?.remove()
        inboxListener = null
        listeningUid = null
    }

    fun consumeError() {
        _featuredError.value = null
    }

    override fun onCleared() {
        stopInboxListener()
        super.onCleared()
    }

    companion object {
        val VIETNAM_ZONE: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")
    }
}
