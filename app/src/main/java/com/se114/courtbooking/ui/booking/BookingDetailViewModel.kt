package com.se114.courtbooking.ui.booking

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FirebaseFirestore
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Booking
import com.se114.courtbooking.data.model.Review
import com.se114.courtbooking.data.repository.BookingChanges
import com.se114.courtbooking.notifications.BookingReminderScheduler
import kotlin.math.round

sealed class CancelBookingUiState {
    data object Idle : CancelBookingUiState()
    data object Cancelling : CancelBookingUiState()
    data class Success(val targetId: String) : CancelBookingUiState()
    data object Error : CancelBookingUiState()
}

internal sealed class ReviewSubmitUiState {
    data object Idle : ReviewSubmitUiState()
    data object Submitting : ReviewSubmitUiState()
    data class Success(val review: BookingReview, val isNewReview: Boolean) : ReviewSubmitUiState()
    data class Error(val messageRes: Int) : ReviewSubmitUiState()
}

internal class BookingDetailViewModel(application: Application) : AndroidViewModel(application) {
    private val firestore = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()

    private var recurringDocumentRef: DocumentReference? = null
    private var savedReviewCreatedAt: Timestamp? = null

    private val _facilityDoc = MutableLiveData<DocumentSnapshot?>()
    val facilityDoc: LiveData<DocumentSnapshot?> = _facilityDoc

    private val _recurringDoc = MutableLiveData<DocumentSnapshot?>()
    val recurringDoc: LiveData<DocumentSnapshot?> = _recurringDoc

    private val _recurringMissing = MutableLiveData(false)
    val recurringMissing: LiveData<Boolean> = _recurringMissing

    private val _dateRangeSaved = MutableLiveData(false)
    val dateRangeSaved: LiveData<Boolean> = _dateRangeSaved

    private val _childBookings = MutableLiveData<List<Booking>>()
    val childBookings: LiveData<List<Booking>> = _childBookings

    private val _cancelState = MutableLiveData<CancelBookingUiState>(CancelBookingUiState.Idle)
    val cancelState: LiveData<CancelBookingUiState> = _cancelState

    private val _loadedReview = MutableLiveData<BookingReview?>()
    val loadedReview: LiveData<BookingReview?> = _loadedReview

    private val _reviewSubmitState = MutableLiveData<ReviewSubmitUiState>(ReviewSubmitUiState.Idle)
    val reviewSubmitState: LiveData<ReviewSubmitUiState> = _reviewSubmitState

    fun loadFacilityDetails(facilityId: String, facilityName: String = "") {
        val trimmedId = facilityId.trim()
        val trimmedName = facilityName.trim()
        if (trimmedId.isBlank() && trimmedName.isBlank()) return

        val facilities = firestore.collection(COLLECTION_FACILITIES)
        fun findInActiveFacilities() {
            facilities.whereEqualTo("status", "ACTIVE").get()
                .addOnSuccessListener { snapshot ->
                    val docs = snapshot.documents
                    val match = docs.firstOrNull { doc ->
                        trimmedId.isNotBlank() && (doc.id == trimmedId || doc.getString("id") == trimmedId)
                    } ?: docs.firstOrNull { doc ->
                        trimmedName.isNotBlank() &&
                            doc.getString("name")?.trim()?.equals(trimmedName, ignoreCase = true) == true
                    }
                    if (match != null) {
                        _facilityDoc.value = match
                    }
                }
        }

        if (trimmedId.isBlank()) {
            findInActiveFacilities()
            return
        }

        facilities.document(trimmedId).get()
            .addOnSuccessListener { document ->
                if (document.exists()) {
                    _facilityDoc.value = document
                } else {
                    findInActiveFacilities()
                }
            }
            .addOnFailureListener { findInActiveFacilities() }
    }

    fun markBookingCompleted(bookingId: String) {
        if (bookingId.isBlank()) return
        firestore.collection(COLLECTION_BOOKINGS).document(bookingId)
            .update("status", STATUS_COMPLETED)
    }

    fun loadRecurringDetails(recurringId: String) {
        if (recurringId.isBlank()) return
        val collection = firestore.collection(COLLECTION_RECURRING_BOOKINGS)
        collection.document(recurringId).get()
            .addOnSuccessListener { document ->
                if (document.exists()) {
                    recurringDocumentRef = document.reference
                    _recurringDoc.value = document
                } else {
                    collection.whereEqualTo("id", recurringId).limit(1).get()
                        .addOnSuccessListener { result ->
                            val found = result.documents.firstOrNull()
                            if (found != null) {
                                recurringDocumentRef = found.reference
                                _recurringDoc.value = found
                            } else {
                                _recurringMissing.value = true
                            }
                        }
                        .addOnFailureListener { _recurringMissing.value = true }
                }
            }
            .addOnFailureListener { _recurringMissing.value = true }
    }

    fun updateRecurringDateRange(docRef: DocumentReference, startIso: String, endIso: String) {
        docRef.update(mapOf("startDate" to startIso, "endDate" to endIso))
            .addOnSuccessListener { _dateRangeSaved.value = true }
    }

    fun markRecurringCompleted(docRef: DocumentReference, bookingId: String) {
        docRef.update("status", STATUS_COMPLETED)
        if (bookingId.isNotBlank()) {
            firestore.collection(COLLECTION_BOOKINGS).document(bookingId)
                .update("status", STATUS_COMPLETED)
        }
    }

    fun loadChildBookings(recurringId: String, bookingIds: List<String>) {
        val queryTask = if (bookingIds.isNotEmpty() && bookingIds.size <= 30) {
            firestore.collection(COLLECTION_BOOKINGS)
                .whereIn(FieldPath.documentId(), bookingIds)
                .get()
        } else {
            firestore.collection(COLLECTION_BOOKINGS)
                .whereEqualTo("recurringBookingId", recurringId)
                .get()
        }

        queryTask.addOnSuccessListener { snapshot ->
            val list = snapshot.documents.mapNotNull { doc ->
                doc.toObject(Booking::class.java)?.apply { id = doc.id }
            }.sortedBy { it.bookingDate }
            _childBookings.value = list
        }.addOnFailureListener {
            _childBookings.value = emptyList()
        }
    }

    fun cancelBooking(isRecurring: Boolean, bookingId: String, recurringBookingId: String?) {
        if (_cancelState.value is CancelBookingUiState.Cancelling) return
        _cancelState.value = CancelBookingUiState.Cancelling

        if (isRecurring) {
            val targetRecurringId = recurringBookingId?.takeIf(String::isNotBlank) ?: bookingId
            val recurringRef = recurringDocumentRef
                ?: firestore.collection(COLLECTION_RECURRING_BOOKINGS).document(targetRecurringId)

            firestore.collection(COLLECTION_BOOKINGS)
                .whereEqualTo("recurringBookingId", targetRecurringId)
                .get()
                .addOnSuccessListener { snapshot ->
                    val batch = firestore.batch()
                    batch.update(recurringRef, "status", STATUS_CANCELLED)
                    snapshot.documents.forEach { doc ->
                        batch.update(doc.reference, "status", STATUS_CANCELLED)
                    }
                    batch.commit()
                        .addOnSuccessListener {
                            auth.currentUser?.uid?.let(BookingChanges::markChanged)
                            val cancelledIds = snapshot.documents.map { it.id }
                            BookingReminderScheduler.cancelForBookings(getApplication(), cancelledIds)
                            _cancelState.value = CancelBookingUiState.Success(targetRecurringId)
                        }
                        .addOnFailureListener { _cancelState.value = CancelBookingUiState.Error }
                }
                .addOnFailureListener { _cancelState.value = CancelBookingUiState.Error }
            return
        }

        val batch = firestore.batch()
        batch.update(
            firestore.collection(COLLECTION_BOOKINGS).document(bookingId),
            "status",
            STATUS_CANCELLED
        )
        batch.commit()
            .addOnSuccessListener {
                auth.currentUser?.uid?.let(BookingChanges::markChanged)
                BookingReminderScheduler.cancelForBooking(getApplication(), bookingId)
                _cancelState.value = CancelBookingUiState.Success(bookingId)
            }
            .addOnFailureListener { _cancelState.value = CancelBookingUiState.Error }
    }

    fun loadReview(bookingId: String) {
        if (bookingId.isBlank()) return
        firestore.collection(COLLECTION_REVIEWS).document(bookingId).get()
            .addOnSuccessListener { doc ->
                if (!doc.exists()) return@addOnSuccessListener
                val rating = (doc.getDouble("rating") ?: 5.0).toInt().coerceIn(1, 5)
                val comment = doc.getString("comment").orEmpty()
                if (comment.isBlank()) return@addOnSuccessListener
                savedReviewCreatedAt = doc.getTimestamp("createdAt")
                _loadedReview.value = BookingReview(rating, comment)
            }
    }

    fun saveReview(
        bookingId: String,
        facilityId: String,
        rating: Int,
        comment: String,
        defaultName: String,
        isNewReview: Boolean
    ) {
        val user = auth.currentUser
        if (user == null) {
            _reviewSubmitState.value = ReviewSubmitUiState.Error(R.string.voyager_login_required)
            return
        }
        if (facilityId.isBlank()) {
            _reviewSubmitState.value = ReviewSubmitUiState.Error(R.string.booking_review_error)
            return
        }
        if (_reviewSubmitState.value is ReviewSubmitUiState.Submitting) return
        _reviewSubmitState.value = ReviewSubmitUiState.Submitting

        val createdAt = savedReviewCreatedAt ?: Timestamp.now()
        val reviewDoc = Review(
            id = bookingId,
            bookingId = bookingId,
            customerId = user.uid,
            facilityId = facilityId,
            rating = rating.toDouble(),
            comment = comment,
            createdAt = createdAt
        )
        savedReviewCreatedAt = createdAt
        firestore.collection(COLLECTION_REVIEWS).document(bookingId).set(reviewDoc)
            .addOnSuccessListener {
                _reviewSubmitState.value = ReviewSubmitUiState.Success(BookingReview(rating, comment), isNewReview)
                updateFacilityRating(facilityId)
            }
            .addOnFailureListener {
                _reviewSubmitState.value = ReviewSubmitUiState.Error(R.string.booking_review_error)
            }
    }

    private fun updateFacilityRating(facilityId: String) {
        if (facilityId.isBlank()) return
        firestore.collection(COLLECTION_REVIEWS)
            .whereEqualTo("facilityId", facilityId)
            .get()
            .addOnSuccessListener { snapshot ->
                val ratings = snapshot.documents.mapNotNull { it.getDouble("rating") }
                if (ratings.isEmpty()) return@addOnSuccessListener
                val avg = round((ratings.average()) * 10.0) / 10.0
                val facilities = firestore.collection(COLLECTION_FACILITIES)
                val payload = mapOf("ratingAvg" to avg, "ratingCount" to ratings.size)
                facilities.document(facilityId).update(payload)
                    .addOnFailureListener {
                        facilities.whereEqualTo("id", facilityId).limit(1).get()
                            .addOnSuccessListener { matches ->
                                matches.documents.firstOrNull()?.reference?.update(payload)
                            }
                    }
            }
    }

    fun resetCancelState() {
        _cancelState.value = CancelBookingUiState.Idle
    }

    fun resetReviewSubmitState() {
        _reviewSubmitState.value = ReviewSubmitUiState.Idle
    }

    private companion object {
        const val STATUS_CANCELLED = "CANCELLED"
        const val STATUS_COMPLETED = "COMPLETED"
        const val COLLECTION_BOOKINGS = "bookings"
        const val COLLECTION_RECURRING_BOOKINGS = "recurring_bookings"
        const val COLLECTION_FACILITIES = "facilities"
        const val COLLECTION_REVIEWS = "reviews"
        const val COLLECTION_USERS = "users"
    }
}
