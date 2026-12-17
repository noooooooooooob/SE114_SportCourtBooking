package com.se114.courtbooking.ui.profile

import android.app.Activity
import android.content.ContentResolver
import android.content.Intent
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.se114.courtbooking.R
import com.se114.courtbooking.databinding.FragmentProfileBinding
import com.se114.courtbooking.utils.confirmLogout

class ProfileFragment : Fragment(R.layout.fragment_profile) {
    private val auth by lazy { FirebaseAuth.getInstance() }
    private val firestore by lazy { FirebaseFirestore.getInstance() }
    private var listener: ListenerRegistration? = null
    private var dialog: AlertDialog? = null
    private val avatar by lazy { ViewModelProvider(this)[ProfileAvatarModel::class.java] }
    private var pickingForUid: String? = null
    private val pickAvatar = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val uid = pickingForUid
        pickingForUid = null
        if (uri == null || uid == null || uid != auth.currentUser?.uid) return@registerForActivityResult
        if (uri.scheme == ContentResolver.SCHEME_CONTENT) avatar.save(uid, uri)
        else notify(R.string.profile_avatar_error)
    }
    private val favorites = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            requireActivity().findViewById<ViewPager2>(R.id.mainViewPager).setCurrentItem(1, true)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentProfileBinding.bind(view)
        binding.profileContent.layoutTransition?.setAnimateParentHierarchy(false)
        val user = auth.currentUser
        binding.profileEmail.text = user?.email.orEmpty()
        binding.profileEmail.isVisible = !user?.email.isNullOrBlank()
        binding.btnChangePassword.isEnabled = user?.email != null
        binding.profileCard.isEnabled = user != null
        binding.btnEditProfile.isEnabled = user != null
        binding.btnFavorites.isEnabled = user != null
        binding.btnEditProfile.setOnClickListener {
            startActivity(Intent(requireContext(), EditProfileActivity::class.java))
        }
        binding.btnChangePassword.setOnClickListener { changePassword() }
        binding.btnFavorites.setOnClickListener {
            favorites.launch(Intent(requireContext(), FavoritesActivity::class.java))
        }
        binding.btnLogout.setOnClickListener { requireActivity().confirmLogout() }

        if (user == null) {
            notify(R.string.voyager_login_required)
            return
        }
        binding.profileAvatar.showProfileAvatar(user)
        pickingForUid = savedInstanceState?.getString(PICKING_FOR_UID)
        fun showAvatarActions(expanded: Boolean) {
            binding.avatarActions.isVisible = expanded
            binding.profileChevron.rotation = if (expanded) 90f else 0f
            ViewCompat.setStateDescription(binding.profileCard, getString(
                if (expanded) R.string.profile_avatar_expanded else R.string.profile_avatar_collapsed
            ))
        }
        showAvatarActions(savedInstanceState?.getBoolean(AVATAR_EXPANDED) == true)
        binding.profileCard.setOnClickListener {
            showAvatarActions(!binding.avatarActions.isVisible)
        }
        binding.btnUpdateAvatar.setOnClickListener {
            pickingForUid = user.uid
            pickAvatar.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        avatar.state.observe(viewLifecycleOwner) { state ->
            binding.btnUpdateAvatar.isEnabled = state != AvatarState.SAVING
            binding.btnEditProfile.isEnabled = state != AvatarState.SAVING
            if (state == AvatarState.SAVED || state == AvatarState.ERROR) {
                if (state == AvatarState.SAVED) {
                    binding.profileAvatar.showProfileAvatar(user)
                    notify(R.string.profile_avatar_saved)
                } else {
                    notify(R.string.profile_avatar_error)
                }
                avatar.acknowledge()
            }
        }
        listener = firestore.collection("users").document(user.uid).addSnapshotListener { snapshot, error ->
            if (this.view !== view) return@addSnapshotListener
            if (error != null || snapshot?.exists() != true) {
                notify(R.string.profile_error)
                return@addSnapshotListener
            }
            binding.profileName.text = snapshot.getString("fullName")?.takeIf { it.isNotBlank() }
                ?: getString(R.string.profile_default_name)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(PICKING_FOR_UID, pickingForUid)
        outState.putBoolean(AVATAR_EXPANDED, view?.findViewById<View>(R.id.avatarActions)?.isVisible == true)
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
        super.onDestroyView()
    }

    private companion object {
        const val AVATAR_EXPANDED = "avatarExpanded"
        const val PICKING_FOR_UID = "pickingForUid"
    }
}
