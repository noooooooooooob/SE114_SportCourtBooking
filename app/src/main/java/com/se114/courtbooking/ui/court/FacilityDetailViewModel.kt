package com.se114.courtbooking.ui.court

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.se114.courtbooking.data.repository.FavoriteFacilities

data class FacilityReviewItem(
    val reviewerName: String,
    val rating: Int,
    val comment: String
)

data class FacilityReviewsUiState(
    val pageText: String = "Trang 1",
    val reviews: List<FacilityReviewItem> = emptyList(),
    val statusText: String = "",
    val canPrevious: Boolean = false,
    val canNext: Boolean = false,
    val isError: Boolean = false,
    val showPagination: Boolean = true
)

class FacilityDetailViewModel : ViewModel() {
    private val auth = FirebaseAuth.getInstance()
    private val firestore = FirebaseFirestore.getInstance()

    private val reviewCursors = mutableListOf<DocumentSnapshot>()
    private var reviewPageIndex = 0
    private var reviewRequest = 0
    private var lastReviewPage = Int.MAX_VALUE
    private var currentFacilityId: String? = null
    private var favoriteListener: ListenerRegistration? = null

    private val _reviewsState = MutableLiveData(FacilityReviewsUiState())
    val reviewsState: LiveData<FacilityReviewsUiState> = _reviewsState

    private val _isFavorite = MutableLiveData(false)
    val isFavorite: LiveData<Boolean> = _isFavorite

    private val _isUpdatingFavorite = MutableLiveData(false)
    val isUpdatingFavorite: LiveData<Boolean> = _isUpdatingFavorite

    private val _toastMessage = MutableLiveData<String?>(null)
    val toastMessage: LiveData<String?> = _toastMessage

    fun initFacility(facilityId: String?) {
        currentFacilityId = facilityId
        loadReviews()
        observeFavoriteState(facilityId)
    }

    fun previousReviews() {
        if (reviewPageIndex > 0) {
            reviewPageIndex--
            loadReviews()
        }
    }

    fun nextReviews() {
        if (reviewCursors.size > reviewPageIndex) {
            reviewPageIndex++
            loadReviews()
        }
    }

    fun loadReviews() {
        val id = currentFacilityId?.takeIf { it.isNotBlank() } ?: run {
            _reviewsState.value = FacilityReviewsUiState(
                statusText = "Chưa có thông tin đánh giá.",
                showPagination = false
            )
            return
        }
        val request = ++reviewRequest
        _reviewsState.value = FacilityReviewsUiState(
            pageText = "Trang ${reviewPageIndex + 1}",
            reviews = emptyList(),
            statusText = "Đang tải đánh giá...",
            canPrevious = false,
            canNext = false
        )
        var query = firestore.collection("reviews")
            .whereEqualTo("facilityId", id)
            .orderBy(FieldPath.documentId())
            .limit(REVIEW_PAGE_SIZE.toLong())
        if (reviewPageIndex > 0) query = query.startAfter(reviewCursors[reviewPageIndex - 1])
        query.get().addOnSuccessListener { snapshot ->
            if (request != reviewRequest) return@addOnSuccessListener
            if (snapshot.isEmpty && reviewPageIndex > 0) {
                reviewPageIndex--
                lastReviewPage = reviewPageIndex
                while (reviewCursors.size > reviewPageIndex) reviewCursors.removeAt(reviewCursors.lastIndex)
                loadReviews()
                return@addOnSuccessListener
            }
            val items = snapshot.documents.map { document ->
                FacilityReviewItem(
                    reviewerName = document.getString("customerName").orEmpty().ifBlank { "Khách hàng" },
                    rating = (document.get("rating") as? Number)?.toInt()?.coerceIn(1, 5) ?: 0,
                    comment = document.getString("comment").orEmpty()
                )
            }
            if (reviewCursors.size > reviewPageIndex) {
                while (reviewCursors.size > reviewPageIndex) reviewCursors.removeAt(reviewCursors.lastIndex)
            }
            if (snapshot.size() == REVIEW_PAGE_SIZE) {
                reviewCursors.add(snapshot.documents.last())
            }
            _reviewsState.value = FacilityReviewsUiState(
                pageText = "Trang ${reviewPageIndex + 1}",
                reviews = items,
                statusText = if (snapshot.isEmpty) "Chưa có đánh giá." else "",
                canPrevious = reviewPageIndex > 0,
                canNext = snapshot.size() == REVIEW_PAGE_SIZE && reviewPageIndex < lastReviewPage,
                isError = false
            )
        }.addOnFailureListener {
            if (request != reviewRequest) return@addOnFailureListener
            _reviewsState.value = FacilityReviewsUiState(
                pageText = "Trang ${reviewPageIndex + 1}",
                reviews = emptyList(),
                statusText = "Không tải được đánh giá. Nhấn để thử lại.",
                canPrevious = reviewPageIndex > 0,
                canNext = false,
                isError = true
            )
        }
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
        const val REVIEW_PAGE_SIZE = 5
    }
}
