package com.se114.courtbooking.ui.admin

import android.os.Bundle
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import androidx.core.view.isVisible
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Facility
import com.se114.courtbooking.data.repository.FacilityRepository
import com.se114.courtbooking.databinding.ActivityAdminBinding
import com.se114.courtbooking.utils.applyFormInsets
import com.se114.courtbooking.utils.confirmLogout
import com.se114.courtbooking.utils.enableNightEdgeToEdge

class AdminActivity : AppCompatActivity() {
    private lateinit var binding: ActivityAdminBinding
    private val viewModel: AdminViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableNightEdgeToEdge()
        binding = ActivityAdminBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applyFormInsets()

        binding.btnAdminLogout.setOnClickListener { confirmLogout() }
        binding.btnRetryRole.setOnClickListener { viewModel.checkRole() }
        binding.btnCreateFacility.setOnClickListener { createFacility() }

        observeViewModel()
    }

    override fun onStart() {
        super.onStart()
        viewModel.checkRole()
    }

    private fun observeViewModel() {
        viewModel.roleState.observe(this) { state ->
            when (state) {
                AdminRoleState.Checking -> {
                    binding.adminStatus.isVisible = true
                    binding.adminStatus.setText(R.string.admin_check_role)
                    binding.btnRetryRole.isVisible = false
                    binding.facilityForm.isVisible = false
                }
                AdminRoleState.Authorized -> {
                    binding.adminStatus.isVisible = false
                    binding.btnRetryRole.isVisible = false
                    binding.facilityForm.isVisible = true
                }
                AdminRoleState.Forbidden -> {
                    binding.adminStatus.isVisible = true
                    binding.adminStatus.setText(R.string.admin_forbidden)
                    binding.btnRetryRole.isVisible = false
                    binding.facilityForm.isVisible = false
                }
                AdminRoleState.Unauthenticated -> {
                    binding.adminStatus.isVisible = true
                    binding.adminStatus.setText(R.string.voyager_login_required)
                    binding.btnRetryRole.isVisible = false
                    binding.facilityForm.isVisible = false
                }
                AdminRoleState.Error -> {
                    binding.adminStatus.isVisible = true
                    binding.adminStatus.setText(R.string.admin_role_error)
                    binding.btnRetryRole.isVisible = true
                    binding.facilityForm.isVisible = false
                }
            }
        }

        viewModel.creationState.observe(this) { state ->
            when (state) {
                AdminCreationState.Idle -> setFormEnabled(true)
                AdminCreationState.Saving -> {
                    setFormEnabled(false)
                    binding.creationStatus.isVisible = true
                    binding.creationStatus.setText(R.string.admin_saving)
                }
                is AdminCreationState.Created -> {
                    setFormEnabled(true)
                    clearForm()
                    binding.creationStatus.isVisible = true
                    binding.creationStatus.text = getString(R.string.admin_created, state.facilityName, state.courts)
                    viewModel.resetCreationState()
                }
                AdminCreationState.Error -> {
                    setFormEnabled(true)
                    binding.creationStatus.isVisible = true
                    binding.creationStatus.setText(R.string.admin_create_error)
                    viewModel.resetCreationState()
                }
            }
        }
    }

    private fun clearForm() = with(binding) {
        facilityName.text?.clear()
        facilityAddress.text?.clear()
        facilityDistrict.text?.clear()
        facilityPrice.text?.clear()
        courtCount.setText(R.string.admin_default_count)
        latitude.text?.clear()
        longitude.text?.clear()
        photo.text?.clear()
        description.text?.clear()
        facilityDiscounts.text?.clear()
    }

    private fun createFacility() = with(binding) {
        if (viewModel.creationState.value is AdminCreationState.Saving) return@with
        for (field in listOf(facilityName, facilityAddress, facilityDistrict)) {
            if (field.value().isEmpty()) return@with invalid(field, getString(R.string.admin_required))
        }

        val price = facilityPrice.value().toLongOrNull()
        if (price == null || price !in 1L..100_000_000L) {
            return@with invalid(facilityPrice, getString(R.string.admin_invalid_price))
        }
        val courts = courtCount.value().toIntOrNull()
        if (courts == null || courts !in 1..FacilityRepository.MAX_COURTS) {
            return@with invalid(courtCount, getString(R.string.admin_invalid_count, FacilityRepository.MAX_COURTS))
        }
        val opens = minutes(openTime.value())
        val closes = minutes(closeTime.value())
        if (opens == null || closes == null || ((opens + 29) / 30) * 30 + 30 > closes) {
            return@with invalid(closeTime, getString(R.string.admin_invalid_hours))
        }

        val hasCoordinates = latitude.value().isNotEmpty() || longitude.value().isNotEmpty()
        val lat = latitude.value().replace(',', '.').toDoubleOrNull()
        val lon = longitude.value().replace(',', '.').toDoubleOrNull()
        if (hasCoordinates && (lat == null || lat !in -90.0..90.0 || lon == null || lon !in -180.0..180.0)) {
            return@with invalid(latitude, getString(R.string.admin_invalid_coordinates))
        }
        val photoUrl = photo.value()
        if (photoUrl.isNotEmpty() && (!photoUrl.startsWith("https://") || photoUrl.toUri().host.isNullOrBlank())) {
            return@with invalid(photo, getString(R.string.admin_invalid_photo))
        }
        val discounts = parseDiscounts(facilityDiscounts.value())
            ?: return@with invalid(facilityDiscounts, "Nhập theo mẫu 5:5, 10:10 (phần trăm từ 0 đến 100)")

        val facility = Facility(
            name = facilityName.value(),
            address = facilityAddress.value(),
            district = facilityDistrict.value(),
            latitude = lat ?: 0.0,
            longitude = lon ?: 0.0,
            openTime = openTime.value(),
            closeTime = closeTime.value(),
            minPrice = price.toDouble(),
            images = listOf(photoUrl).filter(String::isNotEmpty),
            description = description.value(),
            discounts = discounts
        )
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(root.windowToken, 0)
        viewModel.createFacility(facility, courts)
    }

    private fun setFormEnabled(enabled: Boolean) = with(binding) {
        btnCreateFacility.isEnabled = enabled
        btnAdminLogout.isEnabled = enabled
        listOf(facilityName, facilityAddress, facilityDistrict, facilityPrice, courtCount, openTime,
            closeTime, latitude, longitude, photo, description, facilityDiscounts).forEach { it.isEnabled = enabled }
    }

    private fun EditText.value() = text.toString().trim()

    private fun parseDiscounts(value: String): Map<Int, Double>? {
        if (value.isBlank()) return emptyMap()
        val result = mutableMapOf<Int, Double>()
        for (entry in value.split(',')) {
            val parts = entry.split(':').map(String::trim)
            if (parts.size != 2) return null
            val count = parts[0].toIntOrNull() ?: return null
            val percent = parts[1].toDoubleOrNull() ?: return null
            if (count <= 0 || percent !in 0.0..100.0 || result.containsKey(count)) return null
            result[count] = percent
        }
        return result
    }

    private fun invalid(field: EditText, message: String) {
        field.error = message
        field.requestFocus()
    }

    private fun minutes(time: String): Int? {
        if (time == "24:00") return 24 * 60
        if (!timePattern.matches(time)) return null
        return time.substring(0, 2).toInt() * 60 + time.substring(3).toInt()
    }

    private companion object {
        val timePattern = Regex("(?:[01][0-9]|2[0-3]):[0-5][0-9]")
    }
}
