package com.se114.courtbooking.ui.booking

internal data class BookingReview(
    val rating: Int,
    val comment: String
)

/** Keeps demo reviews in memory for the current app process only. */
internal object BookingReviewStore {
    private val reviewsByBookingId = mutableMapOf<String, BookingReview>()

    fun load(bookingId: String): BookingReview? {
        if (bookingId.isBlank()) return null
        return reviewsByBookingId[bookingId]
    }

    fun save(bookingId: String, review: BookingReview) {
        if (bookingId.isBlank()) return
        reviewsByBookingId[bookingId] = review.copy(
            rating = review.rating.coerceIn(1, 5),
            comment = review.comment.trim()
        )
    }
}
