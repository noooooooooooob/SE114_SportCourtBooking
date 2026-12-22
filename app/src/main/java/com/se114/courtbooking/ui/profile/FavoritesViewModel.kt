package com.se114.courtbooking.ui.profile

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.google.android.gms.tasks.Task
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Facility
import com.se114.courtbooking.data.repository.FacilityRepository
import com.se114.courtbooking.data.repository.FavoriteFacilities
import com.se114.courtbooking.ui.court.FacilityResult

internal sealed class FavoritesUiState {
    data object Loading : FavoritesUiState()
    data object Unauthenticated : FavoritesUiState()
    data class Empty(val titleRes: Int, val retry: Boolean) : FavoritesUiState()
    data class Loaded(val items: List<FacilityResult>) : FavoritesUiState()
}

internal class FavoritesViewModel : ViewModel() {
    private val auth = FirebaseAuth.getInstance()
    private val facilityRepository = FacilityRepository()

    private var listener: ListenerRegistration? = null
    private var catalog: Task<List<Facility>>? = null
    private var favoriteIds: List<String>? = null

    private val _state = MutableLiveData<FavoritesUiState>(FavoritesUiState.Loading)
    val state: LiveData<FavoritesUiState> = _state

    private val _toastRes = MutableLiveData<Int?>(null)
    val toastRes: LiveData<Int?> = _toastRes

    fun startObserving() {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            _state.value = FavoritesUiState.Unauthenticated
            return
        }
        stopObserving()
        _state.value = FavoritesUiState.Loading
        listener = FavoriteFacilities.listen(uid) { ids ->
            favoriteIds = ids
            when {
                ids == null -> _state.value = FavoritesUiState.Empty(R.string.profile_favorites_error, retry = true)
                ids.isEmpty() -> _state.value = FavoritesUiState.Empty(R.string.profile_empty_favorites, retry = false)
                else -> loadFavorites(ids)
            }
        }
    }

    fun stopObserving() {
        listener?.remove()
        listener = null
        catalog = null
    }

    private fun loadFavorites(ids: List<String>) {
        val request = catalog ?: facilityRepository.getActiveFacilities().also { catalog = it }
        request.addOnCompleteListener { task ->
            if (favoriteIds != ids) return@addOnCompleteListener
            if (!task.isSuccessful) {
                catalog = null
                _state.value = FavoritesUiState.Empty(R.string.profile_favorites_error, retry = true)
                return@addOnCompleteListener
            }
            val saved = FavoriteFacilities.newestFirst(ids, task.result)
            if (saved.isEmpty()) {
                _state.value = FavoritesUiState.Empty(R.string.profile_favorites_unavailable, retry = false)
                return@addOnCompleteListener
            }
            _state.value = FavoritesUiState.Loaded(saved.map { FacilityResult(it, distanceKm = null) })
        }
    }

    fun removeFavorite(facilityId: String) {
        val uid = auth.currentUser?.uid ?: return
        FavoriteFacilities.remove(uid, facilityId).addOnCompleteListener { task ->
            _toastRes.value = if (task.isSuccessful) R.string.profile_favorite_removed else R.string.favorite_update_error
        }
    }

    fun consumeToast() {
        _toastRes.value = null
    }

    override fun onCleared() {
        stopObserving()
        super.onCleared()
    }
}
