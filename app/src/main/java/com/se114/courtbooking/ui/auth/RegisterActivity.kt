package com.se114.courtbooking.ui.auth

import android.os.Bundle
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import com.se114.courtbooking.databinding.ActivityRegisterBinding

class RegisterActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRegisterBinding
    private val viewModel: AuthViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRegisterBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finish() }
        binding.tvGoToLogin.setOnClickListener { finish() }
        binding.btnRegister.setOnClickListener { handleRegister() }

        observeAuthState()
    }

    private fun observeAuthState() {
        viewModel.state.observe(this) { state ->
            when (state) {
                is AuthUiState.Idle -> {
                    binding.btnRegister.isEnabled = true
                    binding.btnRegister.text = "Đăng ký"
                }
                is AuthUiState.Loading -> {
                    binding.btnRegister.isEnabled = false
                    binding.btnRegister.text = state.message.ifBlank { "Đang xử lý..." }
                }
                is AuthUiState.RegisterSuccess -> {
                    Toast.makeText(this, "Đăng ký thành công! Hãy đăng nhập.", Toast.LENGTH_SHORT).show()
                    finish()
                }
                is AuthUiState.Error -> {
                    binding.btnRegister.isEnabled = true
                    binding.btnRegister.text = "Đăng ký"
                    Toast.makeText(this, state.message, Toast.LENGTH_LONG).show()
                    viewModel.resetState()
                }
                else -> Unit
            }
        }
    }

    private fun handleRegister() {
        val fullName = binding.etFullName.text.toString().trim()
        val email = binding.etEmail.text.toString().trim()
        val password = binding.etPassword.text.toString().trim()
        val confirmPassword = binding.etConfirmPassword.text.toString().trim()

        if (fullName.isEmpty()) {
            binding.etFullName.error = "Vui lòng nhập họ và tên"
            binding.etFullName.requestFocus()
            return
        }
        if (email.isEmpty()) {
            binding.etEmail.error = "Vui lòng nhập email"
            binding.etEmail.requestFocus()
            return
        }
        if (password.length < 6) {
            binding.etPassword.error = "Mật khẩu tối thiểu 6 ký tự"
            binding.etPassword.requestFocus()
            return
        }
        if (password != confirmPassword) {
            binding.etConfirmPassword.error = "Mật khẩu xác nhận không khớp"
            binding.etConfirmPassword.requestFocus()
            return
        }

        viewModel.register(fullName, email, password)
    }
}
