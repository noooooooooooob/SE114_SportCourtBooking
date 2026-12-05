package com.se114.courtbooking.data.repository

import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore

internal object FavoriteFacilities {
    const val FIELD = "favoriteFacilities"

    fun save(uid: String, facilityId: String): Task<Void> =
        profile(uid).update(FIELD, FieldValue.arrayUnion(facilityId))

    fun remove(uid: String, facilityId: String): Task<Void> =
        profile(uid).update(FIELD, FieldValue.arrayRemove(facilityId))

    private fun profile(uid: String) = FirebaseFirestore.getInstance().collection("users").document(uid)
}
