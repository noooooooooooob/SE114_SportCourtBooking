package com.se114.courtbooking.ui.auth

import android.os.Bundle
import android.util.Patterns
import android.view.View
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import com.se114.courtbooking.databinding.ActivityForgotPasswordBinding

class ForgotPasswordActivity : AppCompatActivity() {

    private lateinit var binding: ActivityForgotPasswordBinding
    private val viewModel: AuthViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityForgotPasswordBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val prefilledEmail = intent.getStringExtra(EXTRA_EMAIL).orEmpty()
        if (prefilledEmail.isNotBlank()) {
            binding.etEmail.setText(prefilledEmail)
        }

        binding.btnBack.setOnClickListener { finish() }
        binding.btnBackToLogin.setOnClickListener { finish() }
        binding.btnSendReset.setOnClickListener { sendResetEmail() }

        observeAuthState()
    }

    private fun observeAuthState() {
        viewModel.state.observe(this) { state ->
            when (state) {
                is AuthUiState.Idle -> {
                    binding.btnSendReset.isEnabled = true
                }
                is AuthUiState.Loading -> {
                    binding.btnSendReset.isEnabled = false
                    binding.btnSendReset.text = state.message.ifBlank { "Đang gửi..." }
                }
                is AuthUiState.ResetEmailSent -> {
                    binding.btnSendReset.isEnabled = true
                    binding.btnSendReset.text = "Gửi lại email khôi phục"
                    binding.cardSentInfo.visibility = View.VISIBLE
                    viewModel.resetState()
                }
                is AuthUiState.Error -> {
                    binding.btnSendReset.isEnabled = true
                    binding.btnSendReset.text = "Gửi email khôi phục"
                    Toast.makeText(this, state.message, Toast.LENGTH_LONG).show()
                    viewModel.resetState()
                }
                else -> Unit
            }
        }
    }

    private fun sendResetEmail() {
        val email = binding.etEmail.text?.toString()?.trim().orEmpty()
        if (email.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            binding.etEmail.error = "Vui lòng nhập email hợp lệ"
            binding.etEmail.requestFocus()
            return
        }

        viewModel.sendPasswordReset(email)
    }

    companion object {
        const val EXTRA_EMAIL = "extra_email"
    }
}
