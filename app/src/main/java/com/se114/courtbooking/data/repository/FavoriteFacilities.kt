package com.se114.courtbooking.data.repository

import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

internal object FavoriteFacilities {
    private const val FIELD = "favoriteFacilities"

    fun ids(profile: DocumentSnapshot?): List<String> =
        (profile?.get(FIELD) as? List<*>)?.filterIsInstance<String>().orEmpty()

    fun observe(uid: String, facilityId: String, onChanged: (Boolean?) -> Unit): ListenerRegistration =
        profile(uid).addSnapshotListener { snapshot, _ ->
            val existingProfile = snapshot?.takeIf { it.exists() }
            onChanged(existingProfile?.let { facilityId in ids(it) })
        }

    fun save(uid: String, facilityId: String): Task<Void> =
        profile(uid).update(FIELD, FieldValue.arrayUnion(facilityId))

    fun remove(uid: String, facilityId: String): Task<Void> =
        profile(uid).update(FIELD, FieldValue.arrayRemove(facilityId))

    private fun profile(uid: String) = FirebaseFirestore.getInstance().collection("users").document(uid)
}
