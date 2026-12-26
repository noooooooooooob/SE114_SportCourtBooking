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
import com.se114.courtbooking.data.repository.BookingRepository
import com.se114.courtbooking.data.repository.CustomerSchedule
import com.se114.courtbooking.data.repository.FacilityRepository
import com.se114.courtbooking.data.repository.FavoriteFacilities
import com.se114.courtbooking.ui.booking.BookingSession
import com.se114.courtbooking.ui.booking.BookingTab
import com.se114.courtbooking.ui.booking.sessions
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class HomeNextBooking(
    val session: BookingSession,
    val dateLabel: String,
    val timeRange: String,
    val facilityName: String,
    val meta: String
)

internal class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val facilityRepository = FacilityRepository()
    private val bookingRepository = BookingRepository()
    private var inboxListener: ListenerRegistration? = null
    private var listeningUid: String? = null
    private var favoriteListener: ListenerRegistration? = null
    private var favoriteUid: String? = null

    private var rawFacilities: List<Facility>? = null
    private var favoriteIds: List<String>? = null
    private var latestSchedule: CustomerSchedule? = null

    private val _featuredCourts = MutableLiveData<List<HomeFeaturedCourt>>()
    val featuredCourts: LiveData<List<HomeFeaturedCourt>> = _featuredCourts

    private val _favoriteCourts = MutableLiveData<List<HomeFeaturedCourt>>(emptyList())
    val favoriteCourts: LiveData<List<HomeFeaturedCourt>> = _favoriteCourts

    private val _recentCourts = MutableLiveData<List<HomeFeaturedCourt>>(emptyList())
    val recentCourts: LiveData<List<HomeFeaturedCourt>> = _recentCourts

    private val _nextBooking = MutableLiveData<HomeNextBooking?>(null)
    val nextBooking: LiveData<HomeNextBooking?> = _nextBooking

    private val _featuredError = MutableLiveData<String?>()
    val featuredError: LiveData<String?> = _featuredError

    private val _hasUnreadNotifications = MutableLiveData(false)
    val hasUnreadNotifications: LiveData<Boolean> = _hasUnreadNotifications

    private val _selectedDate = MutableLiveData<LocalDate?>(null)
    val selectedDate: LiveData<LocalDate?> = _selectedDate

    private val _selectedDistrict = MutableLiveData<String?>(null)
    val selectedDistrict: LiveData<String?> = _selectedDistrict

    fun currentFacilities(): List<Facility>? = rawFacilities

    private fun Facility.toHomeCard() = HomeFeaturedCourt(
        facility = this,
        name = name,
        address = address,
        price = minPrice?.let {
            String.format(Locale("vi", "VN"), "%,.0f", it)
        } ?: "—",
        rating = String.format(
            Locale("vi", "VN"), "%.1f (%d)",
            ratingAvg, ratingCount
        ),
        imageUrl = images.firstOrNull()
    )

    fun loadFeaturedCourts() {
        facilityRepository.getActiveFacilities()
            .addOnSuccessListener { facilities ->
                rawFacilities = facilities
                _featuredCourts.value = facilities.featuredCourts().map { it.toHomeCard() }
                _featuredError.value = null
                recomputeFavorites()
                recomputeRecentCourts()
            }
            .addOnFailureListener { error ->
                Log.w("HomeViewModel", "Unable to load featured facilities", error)
                _featuredCourts.value = emptyList()
                _featuredError.value = "Không tải được danh sách sân nổi bật."
            }
    }

    fun loadUserDashboard() {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        if (uid == null) {
            latestSchedule = null
            favoriteIds = null
            _nextBooking.value = null
            _favoriteCourts.value = emptyList()
            _recentCourts.value = emptyList()
            stopFavoriteListener()
            return
        }
        startFavoriteListener(uid)
        bookingRepository.loadCustomerSchedule(uid)
            .addOnSuccessListener { schedule ->
                if (FirebaseAuth.getInstance().currentUser?.uid != uid) return@addOnSuccessListener
                latestSchedule = schedule
                recomputeNextBooking(schedule)
                recomputeRecentCourts()
            }
            .addOnFailureListener { error ->
                Log.w("HomeViewModel", "Unable to load user schedule", error)
            }
    }

    private fun startFavoriteListener(uid: String) {
        if (favoriteListener != null && favoriteUid == uid) return
        stopFavoriteListener()
        favoriteUid = uid
        favoriteListener = FavoriteFacilities.listen(uid) { ids ->
            favoriteIds = ids
            recomputeFavorites()
        }
    }

    private fun stopFavoriteListener() {
        favoriteListener?.remove()
        favoriteListener = null
        favoriteUid = null
    }

    private fun recomputeFavorites() {
        val facilities = rawFacilities ?: return
        val ids = favoriteIds.orEmpty()
        _favoriteCourts.value = FavoriteFacilities.newestFirst(ids, facilities).take(5).map { it.toHomeCard() }
    }

    private fun recomputeRecentCourts() {
        val facilities = rawFacilities ?: return
        val schedule = latestSchedule ?: return
        val byId = facilities.associateBy { it.id }
        val recentIds = schedule.bookings
            .sortedWith(
                compareByDescending<com.se114.courtbooking.data.model.Booking> { it.createdAt?.seconds ?: 0L }
                    .thenByDescending { it.bookingDate }
            )
            .map { it.facilityId }
            .filter { it.isNotBlank() }
            .distinct()
            .take(5)
        _recentCourts.value = recentIds.mapNotNull(byId::get).map { it.toHomeCard() }
    }

    private fun recomputeNextBooking(schedule: CustomerSchedule) {
        val today = LocalDate.now(VIETNAM_ZONE)
        val next = schedule.sessions()
            .asSequence()
            .filter { session ->
                session.tab == BookingTab.UPCOMING &&
                    session.day != null &&
                    !session.day.isBefore(today) &&
                    !(session.day == today && BookingRepository.isSlotEnded(session.booking.bookingDate, session.booking.endTime))
            }
            .sortedWith(compareBy<BookingSession> { it.day }.thenBy { it.startMinutes })
            .firstOrNull()

        if (next == null || next.day == null) {
            _nextBooking.value = null
            return
        }
        val dayName = when {
            next.day == today -> "Hôm nay"
            next.day == today.plusDays(1) -> "Ngày mai"
            next.day.dayOfWeek.value == 7 -> "Chủ nhật"
            else -> "Thứ ${next.day.dayOfWeek.value + 1}"
        }
        val dateLabel = "$dayName · ${next.day.format(DAY_MONTH)}"
        val facilityName = next.booking.facilityName.ifBlank { next.details.facilityName.ifBlank { "Cụm sân" } }
        val courtName = next.booking.courtName.ifBlank { next.details.courtName }
        val kind = if (next.fixed) "Lịch cố định" else "Đặt lẻ"
        val meta = listOf(courtName, kind).filter { it.isNotBlank() }.joinToString(" · ")
        _nextBooking.value = HomeNextBooking(
            session = next,
            dateLabel = dateLabel,
            timeRange = "${next.booking.startTime} – ${next.booking.endTime}",
            facilityName = facilityName,
            meta = meta
        )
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
        stopFavoriteListener()
        super.onCleared()
    }

    companion object {
        val VIETNAM_ZONE: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")
        private val DAY_MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM")
    }
}
