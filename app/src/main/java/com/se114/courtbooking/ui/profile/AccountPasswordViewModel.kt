package com.se114.courtbooking.ui.profile

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseUser

sealed class AccountPasswordUiState {
    data object Idle : AccountPasswordUiState()
    data object Loading : AccountPasswordUiState()
    data object AddSuccess : AccountPasswordUiState()
    data object ResetSent : AccountPasswordUiState()
    data class Error(val messageRes: Int, val isLong: Boolean = false) : AccountPasswordUiState()
}

class AccountPasswordViewModel : ViewModel() {
    private val auth = FirebaseAuth.getInstance()

    private val _state = MutableLiveData<AccountPasswordUiState>(AccountPasswordUiState.Idle)
    val state: LiveData<AccountPasswordUiState> = _state

    fun currentUser(): FirebaseUser? = auth.currentUser

    fun addPassword(newPassword: String) {
        val user = auth.currentUser ?: return
        val email = user.email ?: return
        if (_state.value is AccountPasswordUiState.Loading) return
        _state.value = AccountPasswordUiState.Loading
        user.linkWithCredential(EmailAuthProvider.getCredential(email, newPassword))
            .addOnCompleteListener { task ->
                _state.value = when {
                    task.isSuccessful -> AccountPasswordUiState.AddSuccess
                    task.exception is FirebaseAuthRecentLoginRequiredException ->
                        AccountPasswordUiState.Error(com.se114.courtbooking.R.string.profile_add_password_relogin, isLong = true)
                    else ->
                        AccountPasswordUiState.Error(com.se114.courtbooking.R.string.profile_add_password_error)
                }
            }
    }

    fun sendResetEmail(email: String) {
        if (_state.value is AccountPasswordUiState.Loading) return
        _state.value = AccountPasswordUiState.Loading
        auth.sendPasswordResetEmail(email)
            .addOnCompleteListener { task ->
                _state.value = if (task.isSuccessful) {
                    AccountPasswordUiState.ResetSent
                } else {
                    AccountPasswordUiState.Error(com.se114.courtbooking.R.string.profile_password_reset_error)
                }
            }
    }

    fun resetState() {
        _state.value = AccountPasswordUiState.Idle
    }
}
