package com.se114.courtbooking.ui.auth

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.se114.courtbooking.MainActivity
import com.se114.courtbooking.data.model.User
import com.se114.courtbooking.data.model.enums.Role
import com.se114.courtbooking.databinding.ActivityLoginBinding
import com.se114.courtbooking.ui.admin.AdminActivity
import com.se114.courtbooking.utils.SessionManager
import com.se114.courtbooking.utils.applyFormInsets
import com.se114.courtbooking.utils.enableNightEdgeToEdge

class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding
    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }
    private val firestore: FirebaseFirestore by lazy { FirebaseFirestore.getInstance() }
    private val sessionManager: SessionManager by lazy { SessionManager(this) }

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
            signInWithGoogleToken(idToken)
        } catch (e: ApiException) {
            setLoginLoading(false)
            Toast.makeText(this, "Đăng nhập Google thất bại (${e.statusCode})", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableNightEdgeToEdge()
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applyFormInsets()

        // Bấm chuyển sang Đăng ký
        binding.tvGoToRegister.setOnClickListener {
            startActivity(Intent(this, RegisterActivity::class.java))
        }

        // Bấm "Quên mật khẩu?"
        binding.tvForgotPassword.setOnClickListener {
            val intent = Intent(this, ForgotPasswordActivity::class.java).apply {
                putExtra(ForgotPasswordActivity.EXTRA_EMAIL, binding.etEmail.text?.toString()?.trim().orEmpty())
            }
            startActivity(intent)
        }

        // Bấm nút "Đăng nhập"
        binding.btnLogin.setOnClickListener {
            handleLogin()
        }

        // Bấm nút "Tiếp tục với Google"
        binding.btnGoogleLogin.setOnClickListener {
            startGoogleSignIn()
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

        setLoginLoading(true, "Đang đăng nhập...")

        auth.signInWithEmailAndPassword(email, password)
            .addOnSuccessListener { authResult ->
                val user = authResult.user
                if (user == null) {
                    setLoginLoading(false)
                    Toast.makeText(this, "Không tìm thấy thông tin người dùng", Toast.LENGTH_SHORT).show()
                    return@addOnSuccessListener
                }
                completeLogin(user)
            }
            .addOnFailureListener { e ->
                setLoginLoading(false)
                Toast.makeText(this, "Đăng nhập thất bại: ${e.message}", Toast.LENGTH_LONG).show()
            }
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

    private fun signInWithGoogleToken(idToken: String) {
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        auth.signInWithCredential(credential)
            .addOnSuccessListener { authResult ->
                val user = authResult.user
                if (user == null) {
                    setLoginLoading(false)
                    Toast.makeText(this, "Không lấy được tài khoản sau khi đăng nhập Google", Toast.LENGTH_SHORT).show()
                    return@addOnSuccessListener
                }
                completeLogin(user)
            }
            .addOnFailureListener { e ->
                setLoginLoading(false)
                Toast.makeText(this, "Xác thực Firebase với Google thất bại: ${e.message}", Toast.LENGTH_LONG).show()
            }
    }

    private fun completeLogin(firebaseUser: FirebaseUser) {
        val uid = firebaseUser.uid
        firestore.collection("users").document(uid).get()
            .addOnSuccessListener { document ->
                if (document.exists()) {
                    val role = Role.fromString(document.getString("role"))
                    finishLoginNavigation(uid, role)
                } else {
                    val newUser = User(
                        id = uid,
                        fullName = firebaseUser.displayName.orEmpty().ifBlank { "Người dùng Google" },
                        email = firebaseUser.email.orEmpty(),
                        role = Role.CUSTOMER
                    )
                    firestore.collection("users").document(uid).set(newUser)
                        .addOnSuccessListener {
                            finishLoginNavigation(uid, Role.CUSTOMER)
                        }
                        .addOnFailureListener { e ->
                            setLoginLoading(false)
                            Toast.makeText(this, "Lỗi tạo hồ sơ tài khoản: ${e.message}", Toast.LENGTH_SHORT).show()
                        }
                }
            }
            .addOnFailureListener { e ->
                setLoginLoading(false)
                Toast.makeText(this, "Lỗi lấy dữ liệu tài khoản: ${e.message}", Toast.LENGTH_SHORT).show()
            }
    }

    private fun finishLoginNavigation(uid: String, role: Role) {
        setLoginLoading(false)
        sessionManager.saveUserSession(uid, role)
        Toast.makeText(this, "Đăng nhập thành công!", Toast.LENGTH_SHORT).show()

        val targetActivity = when (role) {
            Role.ADMIN, Role.STAFF -> AdminActivity::class.java
            Role.CUSTOMER -> MainActivity::class.java
        }

        val intent = Intent(this, targetActivity)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }

    private fun setLoginLoading(isLoading: Boolean, buttonText: String = "Đăng nhập") {
        binding.btnLogin.isEnabled = !isLoading
        binding.btnGoogleLogin.isEnabled = !isLoading
        binding.btnLogin.text = if (isLoading) buttonText else "Đăng nhập"
    }
}