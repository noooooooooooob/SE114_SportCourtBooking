package com.se114.courtbooking.ui.court

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.se114.courtbooking.data.repository.FavoriteFacilities
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class FacilityReviewEntry(
    val rating: Int,
    val comment: String,
    val dateLabel: String
)

internal data class FacilityReviewItem(
    val reviewerKey: String,
    val reviewerName: String,
    val initial: String,
    val avatarBase64: String = "",
    val avatarUrl: String = "",
    val isCurrentUser: Boolean = false,
    val rating: Int,
    val comment: String,
    val dateLabel: String,
    val entries: List<FacilityReviewEntry> = emptyList()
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

        val currentUser = auth.currentUser
        firestore.collection("reviews")
            .whereEqualTo("facilityId", id)
            .get()
            .addOnSuccessListener { snapshot ->
                if (request != reviewRequest) return@addOnSuccessListener

                val customerIds = snapshot.documents
                    .mapNotNull { it.getString("customerId")?.takeIf(String::isNotBlank) }
                    .distinct()

                val applyReviews: (Map<String, Pair<String, String>>) -> Unit = { userById ->
                    if (request == reviewRequest) {
                        val sortedDocs = snapshot.documents.sortedByDescending {
                            it.getTimestamp("createdAt")?.seconds ?: 0L
                        }

                        val counts = IntArray(5)
                        var ratingSum = 0.0
                        val fallbackUrl = currentUser?.photoUrl?.takeIf { it.scheme == "https" }?.toString().orEmpty()
                        data class RawReview(
                            val key: String,
                            val name: String,
                            val initial: String,
                            val avatarBase64: String,
                            val avatarUrl: String,
                            val isCurrentUser: Boolean,
                            val entry: FacilityReviewEntry
                        )
                        val rawItems = sortedDocs.map { document ->
                            val rating = (document.get("rating") as? Number)?.toInt()?.coerceIn(1, 5) ?: 5
                            counts[5 - rating]++
                            ratingSum += rating

                            val customerId = document.getString("customerId").orEmpty()
                            val isMine = currentUser != null && customerId == currentUser.uid
                            val profile = userById[customerId]
                            val name = profile?.first?.takeIf { it.isNotBlank() }
                                ?: (if (isMine) currentUser?.displayName?.takeIf { it.isNotBlank() } else null)
                                ?: document.getString("customerName").orEmpty().takeIf { it.isNotBlank() }
                                ?: "Khách hàng"
                            val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "K"
                            val comment = document.getString("comment").orEmpty()
                            val dateLabel = formatTimestamp(document.getTimestamp("createdAt"))
                            val avatarBase64 = profile?.second.orEmpty()
                                .ifBlank { document.getString("customerAvatarBase64").orEmpty() }
                            val avatarUrl = document.getString("customerAvatarUrl").orEmpty()
                                .ifBlank { if (isMine) fallbackUrl else "" }

                            RawReview(
                                key = customerId.ifBlank { "name:$name" },
                                name = name,
                                initial = initial,
                                avatarBase64 = avatarBase64,
                                avatarUrl = avatarUrl,
                                isCurrentUser = isMine,
                                entry = FacilityReviewEntry(
                                    rating = rating,
                                    comment = comment,
                                    dateLabel = dateLabel
                                )
                            )
                        }

                        val groupedItems = rawItems
                            .groupBy { it.key }
                            .values
                            .map { group ->
                                val latest = group.first()
                                FacilityReviewItem(
                                    reviewerKey = latest.key,
                                    reviewerName = latest.name,
                                    initial = latest.initial,
                                    avatarBase64 = latest.avatarBase64,
                                    avatarUrl = latest.avatarUrl,
                                    isCurrentUser = latest.isCurrentUser,
                                    rating = latest.entry.rating,
                                    comment = latest.entry.comment,
                                    dateLabel = latest.entry.dateLabel,
                                    entries = group.map { it.entry }
                                )
                            }

                        val total = rawItems.size
                        val avg = if (total > 0) ratingSum / total else fallbackRatingAvg
                        _reviewsState.value = FacilityReviewsUiState(
                            isLoading = false,
                            isError = false,
                            statusText = if (total == 0) "Chưa có bài đánh giá nào." else "",
                            averageRating = avg,
                            totalCount = if (total > 0) total else fallbackRatingCount,
                            starCounts = counts.toList(),
                            reviews = groupedItems
                        )
                    }
                }

                if (customerIds.isEmpty()) {
                    applyReviews(emptyMap())
                } else {
                    val userTasks = customerIds.map { uid ->
                        firestore.collection("users").document(uid).get()
                    }
                    Tasks.whenAllComplete(userTasks).addOnCompleteListener {
                        val userById = buildMap {
                            customerIds.forEachIndexed { index, uid ->
                                val task = userTasks[index]
                                if (task.isSuccessful) {
                                    val snap = task.result as? DocumentSnapshot
                                    val fullName = snap?.getString("fullName").orEmpty()
                                    val base64 = snap?.getString("avatarBase64").orEmpty()
                                    if (fullName.isNotBlank() || base64.isNotBlank()) {
                                        put(uid, fullName to base64)
                                    }
                                }
                            }
                        }
                        applyReviews(userById)
                    }
                }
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
