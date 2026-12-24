package com.se114.courtbooking.ui.court

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.se114.courtbooking.data.repository.FavoriteFacilities
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class FacilityReviewItem(
    val reviewerName: String,
    val initial: String,
    val rating: Int,
    val comment: String,
    val dateLabel: String
)

internal data class FacilityReviewsUiState(
    val isLoading: Boolean = true,
    val isError: Boolean = false,
    val statusText: String = "",
    val averageRating: Double = 0.0,
    val totalCount: Int = 0,
    val starCounts: List<Int> = listOf(0, 0, 0, 0, 0), // index 0 -> 5 sao, ..., index 4 -> 1 sao
    val reviews: List<FacilityReviewItem> = emptyList()
)

internal class FacilityDetailViewModel : ViewModel() {
    private val auth = FirebaseAuth.getInstance()
    private val firestore = FirebaseFirestore.getInstance()

    private var reviewRequest = 0
    private var currentFacilityId: String? = null
    private var fallbackRatingAvg: Double = 0.0
    private var fallbackRatingCount: Int = 0
    private var favoriteListener: ListenerRegistration? = null

    private val _reviewsState = MutableLiveData(FacilityReviewsUiState())
    val reviewsState: LiveData<FacilityReviewsUiState> = _reviewsState

    private val _isFavorite = MutableLiveData(false)
    val isFavorite: LiveData<Boolean> = _isFavorite

    private val _isUpdatingFavorite = MutableLiveData(false)
    val isUpdatingFavorite: LiveData<Boolean> = _isUpdatingFavorite

    private val _toastMessage = MutableLiveData<String?>(null)
    val toastMessage: LiveData<String?> = _toastMessage

    fun initFacility(facilityId: String?, initialAvg: Double, initialCount: Int) {
        currentFacilityId = facilityId
        fallbackRatingAvg = initialAvg
        fallbackRatingCount = initialCount
        loadReviews()
        observeFavoriteState(facilityId)
    }

    fun loadReviews() {
        val id = currentFacilityId?.takeIf { it.isNotBlank() } ?: run {
            _reviewsState.value = FacilityReviewsUiState(
                isLoading = false,
                statusText = "Chưa có thông tin đánh giá.",
                averageRating = fallbackRatingAvg,
                totalCount = fallbackRatingCount
            )
            return
        }

        val request = ++reviewRequest
        _reviewsState.value = FacilityReviewsUiState(
            isLoading = true,
            statusText = "Đang tải đánh giá...",
            averageRating = fallbackRatingAvg,
            totalCount = fallbackRatingCount
        )

        firestore.collection("reviews")
            .whereEqualTo("facilityId", id)
            .get()
            .addOnSuccessListener { snapshot ->
                if (request != reviewRequest) return@addOnSuccessListener

                val sortedDocs = snapshot.documents.sortedByDescending {
                    it.getTimestamp("createdAt")?.seconds ?: 0L
                }

                val counts = IntArray(5)
                var ratingSum = 0.0
                val items = sortedDocs.map { document ->
                    val rating = (document.get("rating") as? Number)?.toInt()?.coerceIn(1, 5) ?: 5
                    counts[5 - rating]++
                    ratingSum += rating

                    val name = document.getString("customerName").orEmpty().ifBlank { "Khách hàng" }
                    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "K"
                    val comment = document.getString("comment").orEmpty()
                    val dateLabel = formatTimestamp(document.getTimestamp("createdAt"))

                    FacilityReviewItem(
                        reviewerName = name,
                        initial = initial,
                        rating = rating,
                        comment = comment,
                        dateLabel = dateLabel
                    )
                }

                val total = items.size
                val avg = if (total > 0) ratingSum / total else fallbackRatingAvg
                _reviewsState.value = FacilityReviewsUiState(
                    isLoading = false,
                    isError = false,
                    statusText = if (total == 0) "Chưa có bài đánh giá nào." else "",
                    averageRating = avg,
                    totalCount = if (total > 0) total else fallbackRatingCount,
                    starCounts = counts.toList(),
                    reviews = items
                )
            }
            .addOnFailureListener {
                if (request != reviewRequest) return@addOnFailureListener
                _reviewsState.value = FacilityReviewsUiState(
                    isLoading = false,
                    isError = true,
                    statusText = "Không tải được đánh giá. Nhấn để thử lại.",
                    averageRating = fallbackRatingAvg,
                    totalCount = fallbackRatingCount
                )
            }
    }

    private fun formatTimestamp(timestamp: Timestamp?): String {
        if (timestamp == null) return ""
        return timestamp.toDate().toInstant()
            .atZone(VIETNAM_ZONE)
            .toLocalDate()
            .format(DATE_FORMAT)
    }

    private fun observeFavoriteState(facilityId: String?) {
        favoriteListener?.remove()
        val uid = auth.currentUser?.uid
        val id = facilityId
        if (uid == null || id.isNullOrBlank()) {
            _isFavorite.value = false
            return
        }
        favoriteListener = FavoriteFacilities.listen(uid) { ids ->
            _isFavorite.value = id in ids.orEmpty()
        }
    }

    fun toggleFavorite(facilityId: String?, facilityName: String) {
        if (_isUpdatingFavorite.value == true) return
        val uid = auth.currentUser?.uid
        if (uid == null) {
            _toastMessage.value = "Vui lòng đăng nhập để lưu sân yêu thích"
            return
        }
        if (facilityId.isNullOrBlank()) {
            _toastMessage.value = "Chưa thể lưu sân mẫu này"
            return
        }
        val shouldSave = !(_isFavorite.value ?: false)
        _isFavorite.value = shouldSave
        _isUpdatingFavorite.value = true
        val task = if (shouldSave) FavoriteFacilities.save(uid, facilityId)
        else FavoriteFacilities.remove(uid, facilityId)

        task.addOnCompleteListener { result ->
            _isUpdatingFavorite.value = false
            if (result.isSuccessful) {
                _toastMessage.value = if (shouldSave) "Đã thêm $facilityName vào yêu thích"
                else "Đã bỏ khỏi danh sách yêu thích"
            } else {
                _isFavorite.value = !shouldSave
                _toastMessage.value = "Không thể cập nhật yêu thích"
            }
        }
    }

    fun consumeToast() {
        _toastMessage.value = null
    }

    override fun onCleared() {
        favoriteListener?.remove()
        favoriteListener = null
        super.onCleared()
    }

    private companion object {
        val VIETNAM_ZONE: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")
        val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.forLanguageTag("vi-VN"))
    }
}
