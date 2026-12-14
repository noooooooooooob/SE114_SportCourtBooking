package com.se114.courtbooking.ui.profile

import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Facility
import com.se114.courtbooking.data.repository.FacilityRepository
import com.se114.courtbooking.data.repository.FavoriteFacilities
import com.se114.courtbooking.databinding.FragmentProfileBinding
import com.se114.courtbooking.ui.court.FacilityBookingActivity
import com.se114.courtbooking.utils.confirmLogout

class ProfileFragment : Fragment(R.layout.fragment_profile) {
    private val auth by lazy { FirebaseAuth.getInstance() }
    private val firestore by lazy { FirebaseFirestore.getInstance() }
    private var listener: ListenerRegistration? = null
    private var profile: DocumentSnapshot? = null
    private var dialog: AlertDialog? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentProfileBinding.bind(view)
        val user = auth.currentUser
        binding.profileEmail.text = user?.email.orEmpty()
        binding.profileEmail.isVisible = !user?.email.isNullOrBlank()
        binding.btnChangePassword.isEnabled = user?.email != null
        binding.profileCard.isEnabled = false
        binding.btnEditProfile.isEnabled = false
        binding.btnFavorites.isEnabled = false
        binding.profileCard.setOnClickListener { editProfile() }
        binding.btnEditProfile.setOnClickListener { editProfile() }
        binding.btnChangePassword.setOnClickListener { changePassword() }
        binding.btnFavorites.setOnClickListener { showFavorites() }
        binding.btnLogout.setOnClickListener { requireActivity().confirmLogout() }

        if (user == null) {
            notify(R.string.voyager_login_required)
            return
        }
        listener = firestore.collection("users").document(user.uid).addSnapshotListener { snapshot, error ->
            if (this.view !== view) return@addSnapshotListener
            if (error != null || snapshot?.exists() != true) {
                notify(R.string.profile_error)
                return@addSnapshotListener
            }
            profile = snapshot
            binding.profileName.text = snapshot.getString("fullName")?.takeIf { it.isNotBlank() }
                ?: getString(R.string.profile_default_name)
            binding.profileCard.isEnabled = true
            binding.btnEditProfile.isEnabled = true
            binding.btnFavorites.isEnabled = true
        }
    }

    private fun editProfile() {
        val info = profile ?: return
        val content = form()
        val name = field(content, R.string.profile_name, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS, 80)
        val phone = field(content, R.string.profile_phone, InputType.TYPE_CLASS_PHONE, 20)
        name.setText(info.getString("fullName").orEmpty())
        phone.setText(info.getString("phone") ?: info.getString("phoneNumber").orEmpty())

        showForm(R.string.profile_edit, content) { form, save ->
            val fullName = name.text.toString().trim()
            val phoneNumber = phone.text.toString().trim()
            if (fullName.isEmpty() || (phoneNumber.isNotEmpty() && !phonePattern.matches(phoneNumber))) {
                notify(R.string.profile_info_invalid)
                return@showForm
            }
            save.isEnabled = false
            info.reference.update(mapOf("fullName" to fullName, "phone" to phoneNumber))
                .addOnCompleteListener { task ->
                    if (!form.isShowing) return@addOnCompleteListener
                    save.isEnabled = true
                    if (task.isSuccessful) form.dismiss()
                    notify(if (task.isSuccessful) R.string.profile_updated else R.string.profile_error)
                }
        }
    }

    private fun changePassword() {
        val user = auth.currentUser ?: return
        val email = user.email ?: return
        val content = form()
        val passwordType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        val current = field(content, R.string.profile_current_password, passwordType, 256)
        val next = field(content, R.string.profile_new_password, passwordType, 256)
        val confirm = field(content, R.string.profile_confirm_password, passwordType, 256)
        showForm(R.string.profile_password, content) { form, save ->
            val oldPassword = current.text.toString()
            val newPassword = next.text.toString()
            if (oldPassword.isEmpty() || newPassword.length < 6 || newPassword != confirm.text.toString()) {
                notify(R.string.profile_password_invalid)
                return@showForm
            }
            save.isEnabled = false
            user.reauthenticate(EmailAuthProvider.getCredential(email, oldPassword))
                .onSuccessTask { user.updatePassword(newPassword) }
                .addOnCompleteListener { task ->
                    if (!form.isShowing) return@addOnCompleteListener
                    save.isEnabled = true
                    if (task.isSuccessful) form.dismiss()
                    notify(if (task.isSuccessful) R.string.profile_password_updated else R.string.profile_password_error)
                }
        }
    }

    private fun showFavorites() {
        val user = auth.currentUser ?: return
        val ids = FavoriteFacilities.ids(profile)
        if (ids.isEmpty()) {
            favoritesDialog(emptyList(), user.uid)
            return
        }
        val loading = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.profile_favorites)
            .setMessage(R.string.voyager_loading)
            .setNegativeButton(R.string.voyager_close, null)
            .show()
        dialog = loading
        FacilityRepository().getActiveFacilities().addOnCompleteListener { task ->
            if (!loading.isShowing) return@addOnCompleteListener
            loading.dismiss()
            if (task.isSuccessful) {
                val facilitiesById = task.result.associateBy(Facility::id)
                favoritesDialog(ids.mapNotNull(facilitiesById::get), user.uid)
            } else {
                notify(R.string.profile_error)
            }
        }
    }

    private fun favoritesDialog(facilities: List<Facility>, uid: String) {
        val builder = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.profile_favorites)
            .setNegativeButton(R.string.voyager_close, null)
        if (facilities.isEmpty()) builder.setMessage(R.string.profile_empty_favorites)
        else builder.setItems(facilities.map { it.name }.toTypedArray()) { _, index ->
            showFavoriteActions(facilities[index], uid)
        }
        dialog = builder.show()
    }

    private fun showFavoriteActions(facility: Facility, uid: String) {
        dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(facility.name)
            .setItems(arrayOf(getString(R.string.profile_open_favorite), getString(R.string.profile_remove_favorite))) { _, index ->
                if (index == 0) {
                    startActivity(FacilityBookingActivity.createIntent(requireContext(), facility))
                } else {
                    dialog = MaterialAlertDialogBuilder(requireContext())
                        .setMessage(getString(R.string.profile_remove_favorite_confirm, facility.name))
                        .setNegativeButton(R.string.court_search_cancel, null)
                        .setPositiveButton(R.string.profile_remove_favorite) { _, _ ->
                            FavoriteFacilities.remove(uid, facility.id).addOnCompleteListener { task ->
                                notify(if (task.isSuccessful) R.string.profile_favorite_removed else R.string.favorite_update_error)
                            }
                        }.show()
                }
            }
            .setNegativeButton(R.string.voyager_close, null)
            .show()
    }

    private fun form(): LinearLayout = LinearLayout(requireContext()).apply {
        orientation = LinearLayout.VERTICAL
        val padding = (24 * resources.displayMetrics.density).toInt()
        setPadding(padding, 0, padding, padding / 2)
    }

    private fun field(form: LinearLayout, @StringRes title: Int, type: Int, limit: Int): TextInputEditText {
        val container = TextInputLayout(form.context).apply {
            hint = getString(title)
            boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
        }
        val input = TextInputEditText(container.context).apply {
            inputType = type
            setSingleLine()
            isSaveEnabled = false
            filters = arrayOf(InputFilter.LengthFilter(limit))
        }
        container.addView(input)
        form.addView(container, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = (10 * resources.displayMetrics.density).toInt()
        })
        return input
    }

    private fun showForm(
        @StringRes title: Int, content: LinearLayout, onSubmit: (AlertDialog, View) -> Unit
    ) {
        val scroll = ScrollView(requireContext()).apply { addView(content) }
        val form = MaterialAlertDialogBuilder(requireContext())
            .setTitle(title)
            .setView(scroll)
            .setNegativeButton(R.string.court_search_cancel, null)
            .setPositiveButton(R.string.voyager_save, null)
            .show()
        val save = form.getButton(AlertDialog.BUTTON_POSITIVE)
        save.setOnClickListener { onSubmit(form, save) }
        dialog = form
    }

    private fun notify(@StringRes message: Int) {
        context?.let { Toast.makeText(it, message, Toast.LENGTH_SHORT).show() }
    }

    override fun onDestroyView() {
        dialog?.dismiss()
        dialog = null
        listener?.remove()
        listener = null
        profile = null
        super.onDestroyView()
    }

    private companion object {
        val phonePattern = Regex("[+0-9][0-9 .()-]{5,19}")
    }
}
