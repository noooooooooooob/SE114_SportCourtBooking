package com.se114.courtbooking.ui.home

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.viewpager2.widget.ViewPager2
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Facility
import com.se114.courtbooking.databinding.FragmentHomeBinding
import com.se114.courtbooking.ui.court.CourtSearchCriteria
import com.se114.courtbooking.ui.court.showCourtDatePicker
import com.se114.courtbooking.ui.court.showCourtDistrictPicker
import com.se114.courtbooking.ui.main.MainActivity
import com.se114.courtbooking.ui.notifications.NotificationsActivity
import java.time.LocalDate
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
        savedInstanceState?.let {
            if (it.containsKey("selectedDate")) {
                viewModel.selectDate(it.getString("selectedDate")?.let(LocalDate::parse))
            }
            if (it.containsKey("selectedDistrict")) {
                viewModel.selectDistrict(it.getString("selectedDistrict"))
            }
        }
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
            binding.btnChooseDate.text = selectedDate?.format(DATE_LABEL)
                ?: getString(R.string.court_search_date)
        }
        viewModel.selectedDistrict.observe(viewLifecycleOwner) { district ->
            binding.btnChooseDistrict.text = district
                ?: getString(R.string.court_search_district)
        }
    }

    private fun setupClickListeners() {
        binding.btnChooseDate.setOnClickListener { showDatePicker() }
        binding.btnChooseDistrict.setOnClickListener { showDistrictPicker() }
        binding.btnFindCourts.setOnClickListener { submitSearch() }
        binding.btnSeeMore.setOnClickListener { openCourtSearch() }
        binding.btnNotifications.setOnClickListener {
            startActivity(Intent(requireContext(), NotificationsActivity::class.java))
        }
        binding.etHomeSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                submitSearch()
                true
            } else false
        }
    }

    private fun showDatePicker() {
        showCourtDatePicker(requireContext(), viewModel.selectedDate.value) {
            viewModel.selectDate(it)
        }
    }

    private fun showDistrictPicker() {
        val catalog = viewModel.currentFacilities()
        if (catalog != null) {
            showCourtDistrictPicker(requireContext(), catalog, viewModel.selectedDistrict.value) {
                viewModel.selectDistrict(it)
            }
            return
        }
        binding.btnChooseDistrict.isEnabled = false
        viewModel.reloadFacilities { loaded ->
            _binding?.btnChooseDistrict?.isEnabled = true
            if (loaded != null && _binding != null && isResumed) {
                showDistrictPicker()
            } else if (loaded == null && isAdded && _binding != null) {
                Toast.makeText(requireContext(), R.string.court_search_error, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun submitSearch() {
        val criteria = CourtSearchCriteria(
            binding.etHomeSearch.text.toString().trim(),
            viewModel.selectedDate.value,
            viewModel.selectedDistrict.value
        )
        requireContext().getSystemService(InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(binding.etHomeSearch.windowToken, 0)
        binding.etHomeSearch.clearFocus()
        parentFragmentManager.setFragmentResult(CourtSearchCriteria.RESULT_KEY, criteria.toBundle())
        openCourtSearch()
    }

    private fun openCourtSearch() {
        (activity as? MainActivity)?.findViewById<ViewPager2>(R.id.mainViewPager)?.setCurrentItem(1, true)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("selectedDate", viewModel.selectedDate.value?.toString())
        outState.putString("selectedDistrict", viewModel.selectedDistrict.value)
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
