package com.se114.courtbooking.ui.auth

import android.os.Bundle
import android.util.Patterns
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.se114.courtbooking.databinding.ActivityForgotPasswordBinding
import com.se114.courtbooking.utils.applyFormInsets
import com.se114.courtbooking.utils.enableNightEdgeToEdge

class ForgotPasswordActivity : AppCompatActivity() {

    private lateinit var binding: ActivityForgotPasswordBinding
    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableNightEdgeToEdge()
        binding = ActivityForgotPasswordBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applyFormInsets()

        val prefilledEmail = intent.getStringExtra(EXTRA_EMAIL).orEmpty()
        if (prefilledEmail.isNotBlank()) {
            binding.etEmail.setText(prefilledEmail)
        }

        binding.btnBack.setOnClickListener { finish() }
        binding.btnBackToLogin.setOnClickListener { finish() }
        binding.btnSendReset.setOnClickListener { sendResetEmail() }
    }

    private fun sendResetEmail() {
        val email = binding.etEmail.text?.toString()?.trim().orEmpty()
        if (email.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            binding.etEmail.error = "Vui lòng nhập email hợp lệ"
            binding.etEmail.requestFocus()
            return
        }

        binding.btnSendReset.isEnabled = false
        binding.btnSendReset.text = "Đang gửi..."

        auth.sendPasswordResetEmail(email)
            .addOnSuccessListener {
                binding.btnSendReset.isEnabled = true
                binding.btnSendReset.text = "Gửi lại email khôi phục"
                binding.cardSentInfo.visibility = View.VISIBLE
            }
            .addOnFailureListener { e ->
                binding.btnSendReset.isEnabled = true
                binding.btnSendReset.text = "Gửi email khôi phục"
                if (e is FirebaseAuthInvalidUserException) {
                    Toast.makeText(this, "Email này chưa có tài khoản trên hệ thống.", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Không gửi được email: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
    }

    companion object {
        const val EXTRA_EMAIL = "extra_email"
    }
}
