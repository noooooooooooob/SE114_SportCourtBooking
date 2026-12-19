package com.se114.courtbooking.ui.profile

import android.os.Bundle
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseUser
import com.se114.courtbooking.R
import com.se114.courtbooking.databinding.ActivityAccountPasswordBinding

class AccountPasswordActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAccountPasswordBinding
    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val user = auth.currentUser
        val email = user?.email
        if (user == null || email.isNullOrBlank()) {
            Toast.makeText(this, R.string.voyager_login_required, Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        enableEdgeToEdge()
        binding = ActivityAccountPasswordBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.updatePadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, keyboard.bottom))
            insets
        }

        binding.profileAvatar.showProfileAvatar(user)
        binding.profileEmail.text = email
        binding.btnBack.setOnClickListener { finish() }

        val hasPassword = hasPasswordProvider(user)
        binding.tvHeaderTitle.setText(if (hasPassword) R.string.profile_password else R.string.profile_add_password)
        binding.resetPasswordSection.isVisible = hasPassword
        binding.addPasswordSection.isVisible = !hasPassword

        binding.editNewPassword.doAfterTextChanged { binding.newPasswordField.error = null }
        binding.editConfirmPassword.doAfterTextChanged { binding.confirmPasswordField.error = null }

        binding.btnSavePassword.setOnClickListener { submitAddPassword(user, email) }
        binding.btnSendResetEmail.setOnClickListener { sendResetEmail(email) }
    }

    private fun submitAddPassword(user: FirebaseUser, email: String) {
        val newPassword = binding.editNewPassword.text?.toString().orEmpty()
        val confirmPassword = binding.editConfirmPassword.text?.toString().orEmpty()

        if (newPassword.length < 6) {
            binding.newPasswordField.error = getString(R.string.profile_add_password_invalid)
            binding.editNewPassword.requestFocus()
            return
        }
        if (newPassword != confirmPassword) {
            binding.confirmPasswordField.error = getString(R.string.profile_add_password_invalid)
            binding.editConfirmPassword.requestFocus()
            return
        }

        binding.btnSavePassword.isEnabled = false
        user.linkWithCredential(EmailAuthProvider.getCredential(email, newPassword))
            .addOnCompleteListener(this) { task ->
                binding.btnSavePassword.isEnabled = true
                if (task.isSuccessful) {
                    Toast.makeText(this, R.string.profile_add_password_success, Toast.LENGTH_LONG).show()
                    finish()
                } else if (task.exception is FirebaseAuthRecentLoginRequiredException) {
                    Toast.makeText(this, R.string.profile_add_password_relogin, Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this, R.string.profile_add_password_error, Toast.LENGTH_SHORT).show()
                }
            }
    }

    private fun sendResetEmail(email: String) {
        binding.btnSendResetEmail.isEnabled = false
        auth.sendPasswordResetEmail(email)
            .addOnCompleteListener(this) { task ->
                binding.btnSendResetEmail.isEnabled = true
                if (task.isSuccessful) {
                    binding.btnSendResetEmail.setText(R.string.profile_password_reset_resend)
                    binding.cardResetSent.isVisible = true
                } else {
                    Toast.makeText(this, R.string.profile_password_reset_error, Toast.LENGTH_SHORT).show()
                }
            }
    }

    companion object {
        fun hasPasswordProvider(user: FirebaseUser?): Boolean =
            user?.providerData?.any { it.providerId == EmailAuthProvider.PROVIDER_ID } == true
    }
}
