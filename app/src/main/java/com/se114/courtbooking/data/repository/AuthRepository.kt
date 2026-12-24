package com.se114.courtbooking.data.repository

import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.se114.courtbooking.data.model.User
import com.se114.courtbooking.data.model.enums.Role

data class AuthSessionResult(
    val uid: String,
    val role: Role
)

class AuthRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    fun currentUser(): FirebaseUser? = auth.currentUser

    fun signInWithEmail(email: String, password: String): Task<AuthSessionResult> =
        auth.signInWithEmailAndPassword(email, password).continueWithTask { task ->
            if (!task.isSuccessful) throw (task.exception ?: IllegalStateException("Đăng nhập thất bại"))
            val user = task.result?.user ?: throw IllegalStateException("Không tìm thấy thông tin người dùng")
            ensureUserRole(user)
        }

    fun signInWithGoogleToken(idToken: String): Task<AuthSessionResult> =
        auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).continueWithTask { task ->
            if (!task.isSuccessful) throw (task.exception ?: IllegalStateException("Xác thực Google thất bại"))
            val user = task.result?.user ?: throw IllegalStateException("Không lấy được tài khoản Google")
            ensureUserRole(user)
        }

    fun registerWithEmail(fullName: String, email: String, password: String): Task<Void> =
        auth.createUserWithEmailAndPassword(email, password).continueWithTask { task ->
            if (!task.isSuccessful) throw (task.exception ?: IllegalStateException("Đăng ký thất bại"))
            val uid = task.result?.user?.uid ?: throw IllegalStateException("Không tạo được tài khoản")
            val newUser = User(
                id = uid,
                fullName = fullName,
                email = email,
                role = Role.CUSTOMER
            )
            firestore.collection(COLLECTION_USERS).document(uid).set(newUser)
        }

    fun sendPasswordResetEmail(email: String): Task<Void> =
        auth.sendPasswordResetEmail(email)

    fun getUserDocument(uid: String): Task<DocumentSnapshot> =
        firestore.collection(COLLECTION_USERS).document(uid).get()

    private fun ensureUserRole(firebaseUser: FirebaseUser): Task<AuthSessionResult> {
        val uid = firebaseUser.uid
        val docRef = firestore.collection(COLLECTION_USERS).document(uid)
        return docRef.get().continueWithTask { docTask ->
            if (!docTask.isSuccessful) throw (docTask.exception ?: IllegalStateException("Lỗi lấy dữ liệu tài khoản"))
            val document = docTask.result
            if (document != null && document.exists()) {
                val role = Role.fromString(document.getString("role"))
                Tasks.forResult(AuthSessionResult(uid, role))
            } else {
                val newUser = User(
                    id = uid,
                    fullName = firebaseUser.displayName.orEmpty().ifBlank { "Người dùng Google" },
                    email = firebaseUser.email.orEmpty(),
                    role = Role.CUSTOMER
                )
                docRef.set(newUser).continueWith { saveTask ->
                    if (!saveTask.isSuccessful) throw (saveTask.exception ?: IllegalStateException("Lỗi tạo hồ sơ tài khoản"))
                    AuthSessionResult(uid, Role.CUSTOMER)
                }
            }
        }
    }

    private companion object {
        const val COLLECTION_USERS = "users"
    }
}
