package com.se114.courtbooking.ui.auth

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.se114.courtbooking.data.model.enums.Role
import com.se114.courtbooking.data.repository.AuthRepository
import com.se114.courtbooking.utils.SessionManager

sealed class AuthUiState {
    data object Idle : AuthUiState()
    data class Loading(val message: String = "") : AuthUiState()
    data class LoginSuccess(val role: Role) : AuthUiState()
    data object RegisterSuccess : AuthUiState()
    data object ResetEmailSent : AuthUiState()
    data class Error(val message: String) : AuthUiState()
}

class AuthViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = AuthRepository()
    private val sessionManager = SessionManager(application)

    private val _state = MutableLiveData<AuthUiState>(AuthUiState.Idle)
    val state: LiveData<AuthUiState> = _state

    fun resolveInitialDestination(): Role? =
        if (sessionManager.isLoggedIn()) sessionManager.getUserRole() else null

    fun loginWithEmail(email: String, password: String) {
        if (_state.value is AuthUiState.Loading) return
        _state.value = AuthUiState.Loading("Đang đăng nhập...")
        repository.signInWithEmail(email, password)
            .addOnSuccessListener { result ->
                sessionManager.saveUserSession(result.uid, result.role)
                _state.value = AuthUiState.LoginSuccess(result.role)
            }
            .addOnFailureListener { e ->
                _state.value = AuthUiState.Error("Đăng nhập thất bại: ${e.message}")
            }
    }

    fun loginWithGoogleToken(idToken: String) {
        if (_state.value is AuthUiState.Loading) return
        _state.value = AuthUiState.Loading("Đang kết nối Google...")
        repository.signInWithGoogleToken(idToken)
            .addOnSuccessListener { result ->
                sessionManager.saveUserSession(result.uid, result.role)
                _state.value = AuthUiState.LoginSuccess(result.role)
            }
            .addOnFailureListener { e ->
                _state.value = AuthUiState.Error("Xác thực Firebase với Google thất bại: ${e.message}")
            }
    }

    fun register(fullName: String, email: String, password: String) {
        if (_state.value is AuthUiState.Loading) return
        _state.value = AuthUiState.Loading("Đang xử lý...")
        repository.registerWithEmail(fullName, email, password)
            .addOnSuccessListener {
                _state.value = AuthUiState.RegisterSuccess
            }
            .addOnFailureListener { e ->
                _state.value = AuthUiState.Error("Đăng ký thất bại: ${e.message}")
            }
    }

    fun sendPasswordReset(email: String) {
        if (_state.value is AuthUiState.Loading) return
        _state.value = AuthUiState.Loading("Đang gửi...")
        repository.sendPasswordResetEmail(email)
            .addOnSuccessListener {
                _state.value = AuthUiState.ResetEmailSent
            }
            .addOnFailureListener { e ->
                val message = if (e is FirebaseAuthInvalidUserException) {
                    "Email này chưa có tài khoản trên hệ thống."
                } else {
                    "Không gửi được email: ${e.message}"
                }
                _state.value = AuthUiState.Error(message)
            }
    }

    fun resetState() {
        _state.value = AuthUiState.Idle
    }
}
