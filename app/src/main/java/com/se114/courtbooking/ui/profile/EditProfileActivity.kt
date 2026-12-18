package com.se114.courtbooking.ui.profile

import android.os.Bundle
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.ViewModel
import com.google.android.gms.tasks.Task
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.se114.courtbooking.R
import com.se114.courtbooking.databinding.ActivityEditProfileBinding

class EditProfileActivity : AppCompatActivity() {
    private lateinit var binding: ActivityEditProfileBinding
    private lateinit var profile: DocumentReference
    private val state: EditProfileState by viewModels()
    private var original: EditableProfile? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val user = FirebaseAuth.getInstance().currentUser
        if (user == null || (savedInstanceState != null && savedInstanceState.getString("uid") != user.uid)) {
            Toast.makeText(this, R.string.voyager_login_required, Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        profile = FirebaseFirestore.getInstance().collection("users").document(user.uid)
        enableEdgeToEdge()
        binding = ActivityEditProfileBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.updatePadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, keyboard.bottom))
            insets
        }
        binding.profileAvatar.showProfileAvatar(user)
        binding.accountCard.isVisible = !user.email.isNullOrBlank()
        binding.profileEmail.text = user.email
        binding.btnBack.setOnClickListener { finish() }
        binding.btnSaveProfile.setOnClickListener { save() }
        binding.btnRetryProfile.setOnClickListener { load() }
        binding.editFullName.doAfterTextChanged { binding.nameField.error = null }
        binding.editPhone.doAfterTextChanged { binding.phoneField.error = null }

        // Android restores the editable text separately. Keep its original values for comparison.
        savedInstanceState?.getString("fullName")?.let { name ->
            original = EditableProfile(name, savedInstanceState.getString("phone").orEmpty())
            binding.profileForm.isVisible = true
            binding.loading.isVisible = false
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("uid", profile.id)
        original?.let {
            outState.putString("fullName", it.fullName)
            outState.putString("phone", it.phone)
        }
    }

    override fun onStart() {
        super.onStart()
        if (original == null) load()
        state.pendingSave?.let(::watchSave)
    }

    private fun load() = with(binding) {
        original = null
        loading.isVisible = true
        profileForm.isVisible = false
        profileError.isVisible = false
        btnRetryProfile.isVisible = false
        profile.get().addOnCompleteListener(this@EditProfileActivity) { task ->
            loading.isVisible = false
            if (!task.isSuccessful || !task.result.exists()) {
                showError(R.string.edit_profile_load_error, R.string.court_search_retry)
                return@addOnCompleteListener
            }
            val values = task.result.editableProfile()
            original = values
            editFullName.setText(values.fullName)
            editPhone.setText(values.phone)
            profileForm.isVisible = true
            btnSaveProfile.isEnabled = true
        }
    }

    private fun save() = with(binding) {
        val before = original ?: return@with
        val edited = EditableProfile(editFullName.text.toString().trim(), editPhone.text.toString().trim())
        if (!edited.validName) {
            nameField.error = getString(R.string.edit_profile_name_error)
            editFullName.requestFocus()
            return@with
        }
        if (!edited.validPhone) {
            phoneField.error = getString(R.string.edit_profile_phone_error)
            editPhone.requestFocus()
            return@with
        }
        val changes = edited.changesFrom(before)
        if (changes.isEmpty()) {
            finish()
            return@with
        }
        val ref = profile
        val pending = ref.firestore.runTransaction { transaction ->
            val latest = transaction.get(ref)
            if (!latest.exists() || latest.editableProfile().changesFrom(before).keys.any { it in changes }) {
                return@runTransaction false
            }
            transaction.update(ref, changes)
            true
        }
        state.pendingSave = pending
        watchSave(pending)
    }

    private fun watchSave(pending: Task<Boolean>) = with(binding) {
        profileError.isVisible = false
        nameField.isEnabled = false
        phoneField.isEnabled = false
        btnSaveProfile.isEnabled = false
        btnSaveProfile.setText(R.string.edit_profile_saving)
        pending.addOnCompleteListener(this@EditProfileActivity) { task ->
            state.pendingSave = null
            nameField.isEnabled = true
            phoneField.isEnabled = true
            btnSaveProfile.isEnabled = true
            btnSaveProfile.setText(R.string.edit_profile_save)
            when {
                !task.isSuccessful -> showError(R.string.edit_profile_save_error)
                !task.result -> {
                    btnSaveProfile.isEnabled = false
                    showError(R.string.edit_profile_conflict, R.string.edit_profile_reload)
                }
                else -> {
                    Toast.makeText(this@EditProfileActivity, R.string.profile_updated, Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
        }
    }

    private fun showError(@StringRes message: Int, @StringRes retry: Int? = null) = with(binding) {
        profileError.setText(message)
        profileError.isVisible = true
        btnRetryProfile.isVisible = retry != null
        if (retry != null) btnRetryProfile.setText(retry)
    }
}

internal class EditProfileState : ViewModel() {
    var pendingSave: Task<Boolean>? = null
}

private fun DocumentSnapshot.editableProfile() = EditableProfile(
    getString("fullName").orEmpty(),
    getString("phone") ?: getString("phoneNumber").orEmpty()
)

internal data class EditableProfile(val fullName: String, val phone: String) {
    val validName get() = fullName.isNotBlank() && fullName.length <= 80
    val validPhone get() = phone.isEmpty() ||
        (phone.length <= 20 && phonePattern.matches(phone) && phone.count(Char::isDigit) >= 6)

    fun changesFrom(original: EditableProfile): Map<String, String> = buildMap {
        if (fullName != original.fullName) put("fullName", fullName)
        if (phone != original.phone) put("phone", phone)
    }

    private companion object {
        val phonePattern = Regex("[+]?[0-9][0-9 .()-]*")
    }
}
