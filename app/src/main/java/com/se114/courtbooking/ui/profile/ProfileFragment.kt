package com.se114.courtbooking.ui.profile

import android.app.Activity
import android.content.ContentResolver
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.viewpager2.widget.ViewPager2
import com.google.firebase.auth.FirebaseUser
import com.se114.courtbooking.R
import com.se114.courtbooking.databinding.FragmentProfileBinding
import com.se114.courtbooking.utils.confirmLogout

class ProfileFragment : Fragment(R.layout.fragment_profile) {
    private val viewModel by lazy { ViewModelProvider(this)[ProfileViewModel::class.java] }
    private val avatar by lazy { ViewModelProvider(this)[ProfileAvatarModel::class.java] }
    private var pickingForUid: String? = null
    private val pickAvatar = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val uid = pickingForUid
        pickingForUid = null
        if (uri == null || uid == null || uid != viewModel.currentUser()?.uid) return@registerForActivityResult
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
        val user = viewModel.currentUser()
        binding.profileEmail.text = user?.email.orEmpty()
        binding.profileEmail.isVisible = !user?.email.isNullOrBlank()
        binding.btnChangePassword.isEnabled = !user?.email.isNullOrBlank()
        updatePasswordButton(binding, user)
        binding.profileCard.isEnabled = user != null
        binding.btnEditProfile.isEnabled = user != null
        binding.btnFavorites.isEnabled = user != null
        binding.btnEditProfile.setOnClickListener {
            startActivity(Intent(requireContext(), EditProfileActivity::class.java))
        }
        binding.btnChangePassword.setOnClickListener {
            startActivity(Intent(requireContext(), AccountPasswordActivity::class.java))
        }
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
        viewModel.profileInfo.observe(viewLifecycleOwner) { info ->
            if (info.error) {
                notify(R.string.profile_error)
                return@observe
            }
            binding.profileName.text = info.fullName?.takeIf { it.isNotBlank() }
                ?: getString(R.string.profile_default_name)
            binding.profileAvatar.showProfileAvatar(user, info.avatarBase64)
        }
        viewModel.startListening()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(PICKING_FOR_UID, pickingForUid)
        outState.putBoolean(AVATAR_EXPANDED, view?.findViewById<View>(R.id.avatarActions)?.isVisible == true)
    }

    override fun onResume() {
        super.onResume()
        val root = view ?: return
        updatePasswordButton(FragmentProfileBinding.bind(root), viewModel.currentUser())
    }

    private fun updatePasswordButton(binding: FragmentProfileBinding, user: FirebaseUser?) {
        binding.btnChangePassword.setText(
            if (AccountPasswordActivity.hasPasswordProvider(user)) R.string.profile_password
            else R.string.profile_add_password
        )
    }

    private fun notify(@StringRes message: Int) {
        context?.let { Toast.makeText(it, message, Toast.LENGTH_SHORT).show() }
    }

    override fun onDestroyView() {
        viewModel.stopListening()
        super.onDestroyView()
    }

    private companion object {
        const val AVATAR_EXPANDED = "avatarExpanded"
        const val PICKING_FOR_UID = "pickingForUid"
    }
}
