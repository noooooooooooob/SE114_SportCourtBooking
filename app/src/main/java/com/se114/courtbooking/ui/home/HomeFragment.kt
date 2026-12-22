package com.se114.courtbooking.ui.home

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.se114.courtbooking.ui.main.MainActivity
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Facility
import com.se114.courtbooking.databinding.FragmentHomeBinding
import com.se114.courtbooking.ui.notifications.NotificationsActivity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun List<Facility>.featuredCourts(): List<Facility> =
    sortedByDescending { it.ratingAvg }.take(5)

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private val viewModel by lazy { ViewModelProvider(this)[HomeViewModel::class.java] }
    private var featuredAdapter: HomeFeaturedCourtAdapter? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupFeaturedCourts()
        observeViewModel()
        setupClickListeners()
        viewModel.loadFeaturedCourts()
    }

    private fun setupFeaturedCourts() {
        binding.featuredCourts.layoutManager =
            LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        val adapter = HomeFeaturedCourtAdapter()
        featuredAdapter = adapter
        binding.featuredCourts.adapter = adapter
    }

    private fun observeViewModel() {
        viewModel.featuredCourts.observe(viewLifecycleOwner) { items ->
            featuredAdapter?.submitList(items)
        }
        viewModel.featuredError.observe(viewLifecycleOwner) { error ->
            if (!error.isNullOrBlank()) {
                Toast.makeText(requireContext(), error, Toast.LENGTH_SHORT).show()
                viewModel.consumeError()
            }
        }
        viewModel.hasUnreadNotifications.observe(viewLifecycleOwner) { unread ->
            binding.notificationDot.isVisible = unread
        }
        viewModel.selectedDate.observe(viewLifecycleOwner) { selectedDate ->
            val today = LocalDate.now(HomeViewModel.VIETNAM_ZONE)
            binding.btnChooseDate.text = if (selectedDate == today) {
                getString(R.string.home_today)
            } else {
                selectedDate.format(DATE_LABEL)
            }
        }
        viewModel.selectedDistrict.observe(viewLifecycleOwner) { district ->
            binding.btnChooseDistrict.text = district
        }
    }

    private fun setupClickListeners() {
        binding.btnChooseDate.setOnClickListener { showDatePicker() }
        binding.btnChooseDistrict.setOnClickListener { showDistrictPicker() }
        binding.btnFindCourts.setOnClickListener { openCourtSearch() }
        binding.btnSeeMore.setOnClickListener { openCourtSearch() }
        binding.btnNotifications.setOnClickListener {
            startActivity(Intent(requireContext(), NotificationsActivity::class.java))
        }
        binding.etHomeSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                openCourtSearch()
                true
            } else false
        }
    }

    private fun showDatePicker() {
        val current = viewModel.selectedDate.value ?: LocalDate.now(HomeViewModel.VIETNAM_ZONE)
        val selection = current.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val picker = MaterialDatePicker.Builder.datePicker()
            .setTitleText(R.string.home_date_picker_title)
            .setSelection(selection)
            .build()
        picker.addOnPositiveButtonClickListener { timestamp ->
            val picked = Instant.ofEpochMilli(timestamp).atZone(ZoneOffset.UTC).toLocalDate()
            viewModel.selectDate(picked)
        }
        picker.show(childFragmentManager, "home_date_picker")
    }

    private fun showDistrictPicker() {
        val districts = arrayOf("Quận 1", "Quận 3", "Quận 5", "Quận 7", "Bình Thạnh", "Thủ Đức")
        val selectedIndex = districts.indexOf(viewModel.selectedDistrict.value).coerceAtLeast(0)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.home_district_picker_title)
            .setSingleChoiceItems(districts, selectedIndex) { dialog, index ->
                viewModel.selectDistrict(districts[index])
                dialog.dismiss()
            }
            .setNegativeButton(R.string.court_search_cancel, null)
            .show()
    }

    private fun openCourtSearch() {
        (activity as? MainActivity)?.findViewById<ViewPager2>(R.id.mainViewPager)?.setCurrentItem(1, true)
    }

    override fun onResume() {
        super.onResume()
        viewModel.startInboxListener()
    }

    override fun onPause() {
        viewModel.stopInboxListener()
        super.onPause()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        featuredAdapter = null
        _binding = null
    }

    private companion object {
        val DATE_LABEL: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM", Locale.forLanguageTag("vi-VN"))
    }
}
