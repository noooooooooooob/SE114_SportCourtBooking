package com.se114.courtbooking.data.repository

import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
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
        batch.set(facilityRef, facility.copy(id = facilityRef.id))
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
        activeFacilitiesQuery()
            .get()
            .continueWith { task ->
                task.result.documents.mapNotNull { it.toFacility() }
            }

    fun getFeaturedFacilities(): Task<List<Facility>> =
        activeFacilitiesQuery()
            .orderBy("ratingAvg", Query.Direction.DESCENDING)
            .orderBy(FieldPath.documentId(), Query.Direction.DESCENDING)
            .limit(FEATURED_LIMIT.toLong())
            .get(Source.SERVER)
            .continueWithTask { task ->
                val error = task.exception as? FirebaseFirestoreException
                if (error?.code == FirebaseFirestoreException.Code.FAILED_PRECONDITION) {
                    return@continueWithTask rankActiveFacilities()
                }

                val documents = task.result.documents
                // Firestore orderBy skips legacy documents with no rating field.
                if (documents.size < FEATURED_LIMIT) {
                    rankActiveFacilities()
                } else {
                    Tasks.forResult(documents.mapNotNull { it.toFacility() })
                }
            }

    private fun rankActiveFacilities(): Task<List<Facility>> =
        activeFacilitiesQuery()
            .get(Source.SERVER)
            .continueWith { task ->
                task.result.documents
                    .sortedWith(
                        compareByDescending<DocumentSnapshot> { it.getDouble("ratingAvg") }
                            .thenByDescending { it.id }
                    )
                    .take(FEATURED_LIMIT)
                    .mapNotNull { it.toFacility() }
            }

    private fun activeFacilitiesQuery(): Query =
        firestore.collection("facilities").whereEqualTo("status", "ACTIVE")

    private fun DocumentSnapshot.toFacility(): Facility? =
        toObject(Facility::class.java)?.also { facility ->
            facility.id = facility.id.ifBlank { id }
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
        private const val FEATURED_LIMIT = 5

        // At most two rule document reads per write and one atomic request.
        const val MAX_COURTS = 9
    }
}
