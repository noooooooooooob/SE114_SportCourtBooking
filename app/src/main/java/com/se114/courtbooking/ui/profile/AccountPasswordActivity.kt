package com.se114.courtbooking.ui.profile

import android.os.Bundle
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseUser
import com.se114.courtbooking.R
import com.se114.courtbooking.databinding.ActivityAccountPasswordBinding
import com.se114.courtbooking.utils.applyFormInsets
import com.se114.courtbooking.utils.enableNightEdgeToEdge

class AccountPasswordActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAccountPasswordBinding
    private val viewModel: AccountPasswordViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val user = viewModel.currentUser()
        val email = user?.email
        if (user == null || email.isNullOrBlank()) {
            Toast.makeText(this, R.string.voyager_login_required, Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        enableNightEdgeToEdge()
        binding = ActivityAccountPasswordBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applyFormInsets()

        binding.profileAvatar.showProfileAvatar(user)
        com.google.firebase.firestore.FirebaseFirestore.getInstance()
            .collection("users")
            .document(user.uid)
            .get()
            .addOnSuccessListener(this) { snapshot ->
                binding.profileAvatar.showProfileAvatar(user, snapshot.getString("avatarBase64"))
            }
        binding.profileEmail.text = email
        binding.btnBack.setOnClickListener { finish() }

        val hasPassword = hasPasswordProvider(user)
        binding.tvHeaderTitle.setText(if (hasPassword) R.string.profile_password else R.string.profile_add_password)
        binding.resetPasswordSection.isVisible = hasPassword
        binding.addPasswordSection.isVisible = !hasPassword

        binding.editNewPassword.doAfterTextChanged { binding.newPasswordField.error = null }
        binding.editConfirmPassword.doAfterTextChanged { binding.confirmPasswordField.error = null }

        binding.btnSavePassword.setOnClickListener { submitAddPassword() }
        binding.btnSendResetEmail.setOnClickListener { viewModel.sendResetEmail(email) }

        observeViewModel()
    }

    private fun observeViewModel() {
        viewModel.state.observe(this) { state ->
            when (state) {
                AccountPasswordUiState.Idle -> {
                    binding.btnSavePassword.isEnabled = true
                    binding.btnSendResetEmail.isEnabled = true
                }
                AccountPasswordUiState.Loading -> {
                    binding.btnSavePassword.isEnabled = false
                    binding.btnSendResetEmail.isEnabled = false
                }
                AccountPasswordUiState.AddSuccess -> {
                    binding.btnSavePassword.isEnabled = true
                    Toast.makeText(this, R.string.profile_add_password_success, Toast.LENGTH_LONG).show()
                    viewModel.resetState()
                    finish()
                }
                AccountPasswordUiState.ResetSent -> {
                    binding.btnSendResetEmail.isEnabled = true
                    binding.btnSendResetEmail.setText(R.string.profile_password_reset_resend)
                    binding.cardResetSent.isVisible = true
                    viewModel.resetState()
                }
                is AccountPasswordUiState.Error -> {
                    binding.btnSavePassword.isEnabled = true
                    binding.btnSendResetEmail.isEnabled = true
                    val duration = if (state.isLong) Toast.LENGTH_LONG else Toast.LENGTH_SHORT
                    Toast.makeText(this, state.messageRes, duration).show()
                    viewModel.resetState()
                }
            }
        }
    }

    private fun submitAddPassword() {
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

        viewModel.addPassword(newPassword)
    }

    companion object {
        fun hasPasswordProvider(user: FirebaseUser?): Boolean =
            user?.providerData?.any { it.providerId == EmailAuthProvider.PROVIDER_ID } == true
    }
}
