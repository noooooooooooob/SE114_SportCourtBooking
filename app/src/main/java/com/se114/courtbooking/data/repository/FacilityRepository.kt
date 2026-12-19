package com.se114.courtbooking.data.repository

import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import com.se114.courtbooking.data.model.Court
import com.se114.courtbooking.data.model.Facility

class FacilityRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val functions: FirebaseFunctions = FirebaseFunctions.getInstance("asia-southeast1")
) {
    fun createFacility(facility: Facility, courtCount: Int): Task<Void> {
        require(courtCount in 1..MAX_COURTS)
        val facilityRef = firestore.collection("facilities").document()
        val batch = firestore.batch()
        batch.set(facilityRef, facility.copy(id = facilityRef.id).toFirestore())
        for (number in 1..courtCount) {
            val courtId = "${facilityRef.id}_$number"
            val court = Court(
                id = courtId,
                facilityId = facilityRef.id,
                name = "Sân ${number.toString().padStart(2, '0')}"
            )
            batch.set(firestore.collection("courts").document(courtId), court)
        }
        return batch.commit()
    }

    fun getActiveFacilities(): Task<List<Facility>> =
        firestore.collection("facilities")
            .whereEqualTo("status", "ACTIVE")
            .get()
            .continueWithTask { task ->
                if (!task.isSuccessful) {
                    return@continueWithTask Tasks.forException<List<Facility>>(
                        task.exception ?: IllegalStateException("Không tải được danh sách cơ sở")
                    )
                }
                val facilities = task.result.documents.mapNotNull { document ->
                    document.data?.let { Facility.fromDocument(document.id, it) }
                }
                if (facilities.isEmpty()) return@continueWithTask Tasks.forResult(facilities)

                // Reviews are the source of truth, including edits to existing reviews.
                val ratings = facilities.map { facility ->
                    firestore.collection("reviews")
                        .whereEqualTo("facilityId", facility.id)
                        .get()
                        .continueWith { reviewTask ->
                            if (!reviewTask.isSuccessful) return@continueWith facility
                            val values = reviewTask.result.documents.mapNotNull {
                                (it.get("rating") as? Number)?.toDouble()?.takeIf { rating -> rating in 1.0..5.0 }
                            }
                            facility.copy(
                                ratingAvg = if (values.isEmpty()) 0.0 else kotlin.math.round(values.average() * 10) / 10,
                                ratingCount = values.size
                            )
                        }
                }
                Tasks.whenAllSuccess<Facility>(ratings).continueWith { results ->
                    results.result.toList()
                }
            }

    fun getAvailableFacilityIds(date: String): Task<Set<String>> =
        functions.getHttpsCallable("getAvailableFacilities")
            .call(mapOf("date" to date))
            .continueWith { task ->
                val payload = task.result.getData() as? Map<*, *>
                val ids = payload?.get("facilityIds") as? List<*>
                    ?: error("Missing facilityIds in availability response")
                ids.filterIsInstance<String>().toSet()
            }

    companion object {
        // At most two rule document reads per write and one atomic request.
        const val MAX_COURTS = 9
    }
}
