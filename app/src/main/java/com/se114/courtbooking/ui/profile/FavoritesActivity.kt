package com.se114.courtbooking.ui.profile

import android.os.Bundle
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import com.google.android.gms.tasks.Task
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Facility
import com.se114.courtbooking.data.repository.FacilityRepository
import com.se114.courtbooking.data.repository.FavoriteFacilities
import com.se114.courtbooking.databinding.ActivityFavoritesBinding
import com.se114.courtbooking.ui.court.FacilityAdapter
import com.se114.courtbooking.ui.court.FacilityBookingActivity
import com.se114.courtbooking.ui.court.FacilityResult
import com.se114.courtbooking.utils.enableNightEdgeToEdge

class FavoritesActivity : AppCompatActivity() {
    private lateinit var binding: ActivityFavoritesBinding
    private val adapter = FacilityAdapter(
        onFacilityClicked = { startActivity(FacilityBookingActivity.createIntent(this, it)) },
        onRemoveFavorite = ::confirmRemoval
    )
    private var listener: ListenerRegistration? = null
    private var catalog: Task<List<Facility>>? = null
    private var favoriteIds: List<String>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableNightEdgeToEdge()
        binding = ActivityFavoritesBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.updatePadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        binding.btnBack.setOnClickListener { finish() }
        binding.favoritesList.adapter = adapter
    }

    override fun onStart() {
        super.onStart()
        observeFavorites()
    }

    override fun onStop() {
        listener?.remove()
        listener = null
        catalog = null
        super.onStop()
    }

    private fun observeFavorites() {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        if (uid == null) {
            Toast.makeText(this, R.string.voyager_login_required, Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        listener?.remove()
        listener = FavoriteFacilities.listen(uid) { ids ->
            favoriteIds = ids
            when {
                ids == null -> showState(R.string.profile_favorites_error, retry = true)
                ids.isEmpty() -> showState(R.string.profile_empty_favorites)
                else -> loadFavorites(ids)
            }
        }
    }

    private fun loadFavorites(ids: List<String>) {
        val request = catalog ?: FacilityRepository().getActiveFacilities().also { catalog = it }
        request.addOnCompleteListener(this) { task ->
            if (favoriteIds != ids) return@addOnCompleteListener
            if (!task.isSuccessful) {
                catalog = null
                showState(R.string.profile_favorites_error, retry = true)
                return@addOnCompleteListener
            }
            val saved = FavoriteFacilities.newestFirst(ids, task.result)
            if (saved.isEmpty()) {
                showState(R.string.profile_favorites_unavailable)
                return@addOnCompleteListener
            }
            adapter.submitList(saved.map { FacilityResult(it, distanceKm = null) })
            binding.loading.isVisible = false
            binding.state.isVisible = false
            binding.favoritesList.isVisible = true
        }
    }

    private fun showState(@StringRes title: Int, retry: Boolean = false) {
        binding.loading.isVisible = false
        binding.favoritesList.isVisible = false
        adapter.submitList(emptyList())
        binding.state.isVisible = true
        binding.stateTitle.setText(title)
        binding.stateHint.setText(if (retry) R.string.court_search_error_hint else R.string.profile_empty_favorites_hint)
        binding.stateAction.setText(if (retry) R.string.court_search_retry else R.string.court_search_title)
        binding.stateAction.setOnClickListener {
            if (retry) {
                binding.state.isVisible = false
                binding.loading.isVisible = true
                observeFavorites()
            } else {
                setResult(RESULT_OK)
                finish()
            }
        }
    }

    private fun confirmRemoval(facility: Facility) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        MaterialAlertDialogBuilder(this)
            .setMessage(getString(R.string.profile_remove_favorite_confirm, facility.name))
            .setNegativeButton(R.string.court_search_cancel, null)
            .setPositiveButton(R.string.profile_remove_favorite) { _, _ ->
                FavoriteFacilities.remove(uid, facility.id).addOnCompleteListener(this) { task ->
                    val message = if (task.isSuccessful) R.string.profile_favorite_removed else R.string.favorite_update_error
                    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                }
            }.show()
    }
}
