package com.se114.courtbooking.ui.auth

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.se114.courtbooking.ui.main.MainActivity
import com.se114.courtbooking.data.model.enums.Role
import com.se114.courtbooking.databinding.ActivityLoginBinding
import com.se114.courtbooking.ui.admin.AdminActivity

class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding
    private val viewModel: AuthViewModel by viewModels()

    @Suppress("DEPRECATION")
    private val googleSignInLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != RESULT_OK) {
            setLoginLoading(false)
            return@registerForActivityResult
        }

        val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
        try {
            val account = task.getResult(ApiException::class.java)
            val idToken = account?.idToken
            if (idToken.isNullOrBlank()) {
                setLoginLoading(false)
                Toast.makeText(this, "Không lấy được mã xác thực Google", Toast.LENGTH_LONG).show()
                return@registerForActivityResult
            }
            viewModel.loginWithGoogleToken(idToken)
        } catch (e: ApiException) {
            setLoginLoading(false)
            Toast.makeText(this, "Đăng nhập Google thất bại (${e.statusCode})", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.tvGoToRegister.setOnClickListener {
            startActivity(Intent(this, RegisterActivity::class.java))
        }

        binding.tvForgotPassword.setOnClickListener {
            val intent = Intent(this, ForgotPasswordActivity::class.java).apply {
                putExtra(ForgotPasswordActivity.EXTRA_EMAIL, binding.etEmail.text?.toString()?.trim().orEmpty())
            }
            startActivity(intent)
        }

        binding.btnLogin.setOnClickListener { handleLogin() }
        binding.btnGoogleLogin.setOnClickListener { startGoogleSignIn() }

        observeAuthState()
    }

    private fun observeAuthState() {
        viewModel.state.observe(this) { state ->
            when (state) {
                is AuthUiState.Idle -> setLoginLoading(false)
                is AuthUiState.Loading -> setLoginLoading(true, state.message.ifBlank { "Đang đăng nhập..." })
                is AuthUiState.LoginSuccess -> {
                    setLoginLoading(false)
                    Toast.makeText(this, "Đăng nhập thành công!", Toast.LENGTH_SHORT).show()
                    val targetActivity = when (state.role) {
                        Role.ADMIN, Role.STAFF -> AdminActivity::class.java
                        Role.CUSTOMER -> MainActivity::class.java
                    }
                    val intent = Intent(this, targetActivity).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    }
                    startActivity(intent)
                    finish()
                }
                is AuthUiState.Error -> {
                    setLoginLoading(false)
                    Toast.makeText(this, state.message, Toast.LENGTH_LONG).show()
                    viewModel.resetState()
                }
                else -> Unit
            }
        }
    }

    private fun handleLogin() {
        val email = binding.etEmail.text.toString().trim()
        val password = binding.etPassword.text.toString().trim()

        if (email.isEmpty()) {
            binding.etEmail.error = "Vui lòng nhập email"
            binding.etEmail.requestFocus()
            return
        }
        if (password.isEmpty()) {
            binding.etPassword.error = "Vui lòng nhập mật khẩu"
            binding.etPassword.requestFocus()
            return
        }

        viewModel.loginWithEmail(email, password)
    }

    @Suppress("DEPRECATION", "DiscouragedApi")
    private fun startGoogleSignIn() {
        val webClientIdRes = resources.getIdentifier("default_web_client_id", "string", packageName)
        val webClientId = if (webClientIdRes != 0) getString(webClientIdRes) else ""
        if (webClientId.isBlank()) {
            Toast.makeText(
                this,
                "Chưa cấu hình Google Sign-In (thiếu SHA-1 hoặc chưa cập nhật google-services.json)",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        setLoginLoading(true, "Đang kết nối Google...")
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(webClientId)
            .requestEmail()
            .build()
        val client = GoogleSignIn.getClient(this, gso)
        client.signOut().addOnCompleteListener {
            googleSignInLauncher.launch(client.signInIntent)
        }
    }

    private fun setLoginLoading(isLoading: Boolean, buttonText: String = "Đăng nhập") {
        binding.btnLogin.isEnabled = !isLoading
        binding.btnGoogleLogin.isEnabled = !isLoading
        binding.btnLogin.text = if (isLoading) buttonText else "Đăng nhập"
    }
}
