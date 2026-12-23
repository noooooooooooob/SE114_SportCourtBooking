package com.se114.courtbooking.ui.home

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.viewpager2.widget.ViewPager2
import android.widget.Toast
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import com.se114.courtbooking.MainActivity
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Facility
import com.se114.courtbooking.databinding.FragmentHomeBinding
import com.se114.courtbooking.data.repository.BookingInbox
import com.se114.courtbooking.data.repository.FacilityRepository
import com.se114.courtbooking.ui.court.CourtSearchCriteria
import com.se114.courtbooking.ui.court.showCourtDatePicker
import com.se114.courtbooking.ui.court.showCourtDistrictPicker
import com.se114.courtbooking.ui.notifications.NotificationsActivity
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun List<Facility>.featuredCourts(): List<Facility> =
    sortedByDescending { it.ratingAvg }.take(5)

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private var inboxListener: ListenerRegistration? = null
    private var featuredAdapter: HomeFeaturedCourtAdapter? = null

    private var selectedDate: LocalDate? = null
    private var selectedDistrict: String? = null
    private var facilities: List<Facility>? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        savedInstanceState?.let {
            selectedDate = it.getString("selectedDate")?.let(LocalDate::parse)
            selectedDistrict = it.getString("selectedDistrict")
        }
        setupFeaturedCourts()
        updateSearchSelections()
        setupClickListeners()
    }

    private fun setupFeaturedCourts() {
        binding.featuredCourts.layoutManager =
            LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        val adapter = HomeFeaturedCourtAdapter()
        featuredAdapter = adapter
        binding.featuredCourts.adapter = adapter

        FacilityRepository().getActiveFacilities()
            .addOnSuccessListener { facilities ->
                if (!isAdded || _binding == null || featuredAdapter !== adapter) return@addOnSuccessListener
                this@HomeFragment.facilities = facilities
                adapter.submitList(
                    facilities.featuredCourts()
                        .map { facility ->
                            HomeFeaturedCourt(
                                name = facility.name,
                                address = facility.address,
                                price = facility.minPrice?.let {
                                    String.format(Locale("vi", "VN"), "%,.0f", it)
                                } ?: "—",
                                rating = String.format(
                                    Locale("vi", "VN"), "%.1f (%d)",
                                    facility.ratingAvg, facility.ratingCount
                                ),
                                imageUrl = facility.images.firstOrNull()
                            )
                        }
                )
            }
            .addOnFailureListener { error ->
                if (!isAdded || _binding == null || featuredAdapter !== adapter) return@addOnFailureListener
                Log.w("HomeFragment", "Unable to load featured facilities", error)
                adapter.submitList(emptyList())
                Toast.makeText(requireContext(), "Không tải được danh sách sân nổi bật.", Toast.LENGTH_SHORT).show()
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
        showCourtDatePicker(requireContext(), selectedDate) {
            selectedDate = it
            updateSearchSelections()
        }
    }

    private fun showDistrictPicker() {
        val catalog = facilities
        if (catalog != null) {
            showCourtDistrictPicker(requireContext(), catalog, selectedDistrict) {
                selectedDistrict = it
                updateSearchSelections()
            }
            return
        }
        // Thử tải lại khu vực nếu danh sách Trang chủ chưa có dữ liệu.
        binding.btnChooseDistrict.isEnabled = false
        FacilityRepository().getActiveFacilities()
            .addOnSuccessListener {
                facilities = it
                if (_binding != null && isResumed) {
                    binding.btnChooseDistrict.isEnabled = true
                    showDistrictPicker()
                } else {
                    _binding?.btnChooseDistrict?.isEnabled = true
                }
            }
            .addOnFailureListener {
                _binding?.btnChooseDistrict?.isEnabled = true
                if (isAdded && _binding != null) {
                    Toast.makeText(requireContext(), R.string.court_search_error, Toast.LENGTH_SHORT).show()
                }
            }
    }

    private fun updateSearchSelections() {
        binding.btnChooseDate.text = selectedDate?.format(DATE_LABEL) ?: getString(R.string.court_search_date)
        binding.btnChooseDistrict.text = selectedDistrict ?: getString(R.string.court_search_district)
    }

    private fun submitSearch() {
        val criteria = CourtSearchCriteria(binding.etHomeSearch.text.toString().trim(), selectedDate, selectedDistrict)
        requireContext().getSystemService(InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(binding.etHomeSearch.windowToken, 0)
        binding.etHomeSearch.clearFocus()
        parentFragmentManager.setFragmentResult(CourtSearchCriteria.RESULT_KEY, criteria.toBundle())
        openCourtSearch()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("selectedDate", selectedDate?.toString())
        outState.putString("selectedDistrict", selectedDistrict)
    }

    private fun openCourtSearch() {
        // Tự động trượt sang Tab 1 (Tìm sân) trên MainActivity
        (activity as? MainActivity)?.findViewById<ViewPager2>(R.id.mainViewPager)?.setCurrentItem(1, true)
    }

    override fun onResume() {
        super.onResume()
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        // Đồng bộ lịch nhắc trên máy khi người dùng quay lại trang chủ.
        inboxListener = BookingInbox(requireContext(), uid, syncReminders = true).listen(
            onError = { _binding?.notificationDot?.isVisible = false },
            onNotices = { notices -> _binding?.notificationDot?.isVisible = notices.any { it.unread } }
        )
    }

    override fun onPause() {
        inboxListener?.remove()
        inboxListener = null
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
