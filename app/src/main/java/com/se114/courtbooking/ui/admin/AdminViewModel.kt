package com.se114.courtbooking.ui.admin

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.se114.courtbooking.data.model.Facility
import com.se114.courtbooking.data.model.enums.Role
import com.se114.courtbooking.data.repository.FacilityRepository

sealed class AdminRoleState {
    data object Checking : AdminRoleState()
    data object Authorized : AdminRoleState()
    data object Forbidden : AdminRoleState()
    data object Unauthenticated : AdminRoleState()
    data object Error : AdminRoleState()
}

sealed class AdminCreationState {
    data object Idle : AdminCreationState()
    data object Saving : AdminCreationState()
    data class Created(val facilityName: String, val courts: Int) : AdminCreationState()
    data object Error : AdminCreationState()
}

class AdminViewModel : ViewModel() {
    private val repository = FacilityRepository()
    private val auth = FirebaseAuth.getInstance()
    private val firestore = FirebaseFirestore.getInstance()

    private val _roleState = MutableLiveData<AdminRoleState>(AdminRoleState.Checking)
    val roleState: LiveData<AdminRoleState> = _roleState

    private val _creationState = MutableLiveData<AdminCreationState>(AdminCreationState.Idle)
    val creationState: LiveData<AdminCreationState> = _creationState

    fun checkRole() {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            _roleState.value = AdminRoleState.Unauthenticated
            return
        }
        _roleState.value = AdminRoleState.Checking
        firestore.collection("users").document(uid).get(Source.SERVER)
            .addOnCompleteListener { task ->
                _roleState.value = when {
                    !task.isSuccessful -> AdminRoleState.Error
                    task.result.getString("role") == Role.ADMIN.name -> AdminRoleState.Authorized
                    else -> AdminRoleState.Forbidden
                }
            }
    }

    fun createFacility(facility: Facility, courts: Int) {
        if (_creationState.value is AdminCreationState.Saving) return
        _creationState.value = AdminCreationState.Saving
        repository.createFacility(facility, courts)
            .addOnCompleteListener { task ->
                _creationState.value = if (task.isSuccessful) {
                    AdminCreationState.Created(facility.name, courts)
                } else {
                    AdminCreationState.Error
                }
            }
    }

    fun resetCreationState() {
        _creationState.value = AdminCreationState.Idle
    }
}
