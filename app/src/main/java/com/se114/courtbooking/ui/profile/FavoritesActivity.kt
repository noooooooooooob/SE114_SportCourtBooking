package com.se114.courtbooking.ui.profile

import android.os.Bundle
import android.widget.Toast
import androidx.activity.viewModels
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Facility
import com.se114.courtbooking.databinding.ActivityFavoritesBinding
import com.se114.courtbooking.ui.court.FacilityAdapter
import com.se114.courtbooking.ui.court.FacilityBookingActivity
import com.se114.courtbooking.utils.enableNightEdgeToEdge

class FavoritesActivity : AppCompatActivity() {
    private lateinit var binding: ActivityFavoritesBinding
    private val viewModel: FavoritesViewModel by viewModels()
    private val adapter = FacilityAdapter(
        onFacilityClicked = { startActivity(FacilityBookingActivity.createIntent(this, it)) },
        onRemoveFavorite = ::confirmRemoval
    )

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
        observeViewModel()
    }

    override fun onStart() {
        super.onStart()
        viewModel.startObserving()
    }

    override fun onStop() {
        viewModel.stopObserving()
        super.onStop()
    }

    private fun observeViewModel() {
        viewModel.state.observe(this) { state ->
            when (state) {
                FavoritesUiState.Loading -> {
                    binding.loading.isVisible = true
                    binding.state.isVisible = false
                    binding.favoritesList.isVisible = false
                }
                FavoritesUiState.Unauthenticated -> {
                    Toast.makeText(this, R.string.voyager_login_required, Toast.LENGTH_SHORT).show()
                    finish()
                }
                is FavoritesUiState.Empty -> showState(state.titleRes, state.retry)
                is FavoritesUiState.Loaded -> {
                    adapter.submitList(state.items)
                    binding.loading.isVisible = false
                    binding.state.isVisible = false
                    binding.favoritesList.isVisible = true
                }
            }
        }
        viewModel.toastRes.observe(this) { messageRes ->
            if (messageRes != null) {
                Toast.makeText(this, messageRes, Toast.LENGTH_SHORT).show()
                viewModel.consumeToast()
            }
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
                viewModel.startObserving()
            } else {
                setResult(RESULT_OK)
                finish()
            }
        }
    }

    private fun confirmRemoval(facility: Facility) {
        MaterialAlertDialogBuilder(this)
            .setMessage(getString(R.string.profile_remove_favorite_confirm, facility.name))
            .setNegativeButton(R.string.court_search_cancel, null)
            .setPositiveButton(R.string.profile_remove_favorite) { _, _ ->
                viewModel.removeFavorite(facility.id)
            }.show()
    }
}
