package com.se114.courtbooking.data.repository

import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.se114.courtbooking.data.model.Facility

internal object FavoriteFacilities {
    private const val FIELD = "favoriteFacilities"

    fun listen(uid: String, onChange: (List<String>?) -> Unit): ListenerRegistration =
        profile(uid).addSnapshotListener { snapshot, error ->
            if (error != null || snapshot?.exists() != true) {
                onChange(null)
            } else {
                val ids = (snapshot.get(FIELD) as? List<*>).orEmpty()
                    .filterIsInstance<String>()
                    .filter(String::isNotBlank)
                    .distinct()
                onChange(ids)
            }
        }

    fun newestFirst(ids: List<String>, activeFacilities: List<Facility>): List<Facility> {
        val activeById = activeFacilities.associateBy { it.id }
        return ids.asReversed().mapNotNull(activeById::get)
    }

    fun save(uid: String, facilityId: String): Task<Void> =
        profile(uid).update(FIELD, FieldValue.arrayUnion(facilityId))

    fun remove(uid: String, facilityId: String): Task<Void> =
        profile(uid).update(FIELD, FieldValue.arrayRemove(facilityId))

    private fun profile(uid: String) = FirebaseFirestore.getInstance().collection("users").document(uid)
}
