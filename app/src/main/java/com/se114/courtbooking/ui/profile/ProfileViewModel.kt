package com.se114.courtbooking.ui.profile

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

data class ProfileInfoUiState(
    val fullName: String? = null,
    val avatarBase64: String? = null,
    val error: Boolean = false
)

class ProfileViewModel : ViewModel() {
    private val auth = FirebaseAuth.getInstance()
    private val firestore = FirebaseFirestore.getInstance()
    private var listener: ListenerRegistration? = null
    private var listeningUid: String? = null

    private val _profileInfo = MutableLiveData<ProfileInfoUiState>()
    val profileInfo: LiveData<ProfileInfoUiState> = _profileInfo

    fun currentUser(): FirebaseUser? = auth.currentUser

    fun startListening() {
        val uid = auth.currentUser?.uid ?: return
        if (listener != null && listeningUid == uid) return
        stopListening()
        listeningUid = uid
        listener = firestore.collection("users").document(uid).addSnapshotListener { snapshot, error ->
            if (error != null || snapshot?.exists() != true) {
                _profileInfo.value = ProfileInfoUiState(error = true)
                return@addSnapshotListener
            }
            _profileInfo.value = ProfileInfoUiState(
                fullName = snapshot.getString("fullName"),
                avatarBase64 = snapshot.getString("avatarBase64"),
                error = false
            )
        }
    }

    fun stopListening() {
        listener?.remove()
        listener = null
        listeningUid = null
    }

    override fun onCleared() {
        stopListening()
        super.onCleared()
    }
}
