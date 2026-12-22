package com.se114.courtbooking.ui.home

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.viewpager2.widget.ViewPager2
import android.widget.Toast
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import com.se114.courtbooking.MainActivity
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Facility
import com.se114.courtbooking.databinding.FragmentHomeBinding
import com.se114.courtbooking.data.repository.BookingInbox
import com.se114.courtbooking.data.repository.FacilityRepository
import com.se114.courtbooking.ui.notifications.NotificationsActivity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun List<Facility>.featuredCourts(): List<Facility> =
    sortedByDescending { it.ratingAvg }.take(5)

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private var inboxListener: ListenerRegistration? = null
    private var featuredAdapter: HomeFeaturedCourtAdapter? = null

    private var selectedDate: LocalDate = LocalDate.now(VIETNAM_ZONE)
    private var selectedDistrict: String = "Quận 1"

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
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
        val selection = selectedDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val picker = MaterialDatePicker.Builder.datePicker()
            .setTitleText(R.string.home_date_picker_title)
            .setSelection(selection)
            .build()
        picker.addOnPositiveButtonClickListener { timestamp ->
            selectedDate = Instant.ofEpochMilli(timestamp).atZone(ZoneOffset.UTC).toLocalDate()
            updateSearchSelections()
        }
        picker.show(childFragmentManager, "home_date_picker")
    }

    private fun showDistrictPicker() {
        val districts = arrayOf("Quận 1", "Quận 3", "Quận 5", "Quận 7", "Bình Thạnh", "Thủ Đức")
        val selectedIndex = districts.indexOf(selectedDistrict).coerceAtLeast(0)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.home_district_picker_title)
            .setSingleChoiceItems(districts, selectedIndex) { dialog, index ->
                selectedDistrict = districts[index]
                updateSearchSelections()
                dialog.dismiss()
            }
            .setNegativeButton(R.string.court_search_cancel, null)
            .show()
    }

    private fun updateSearchSelections() {
        val today = LocalDate.now(VIETNAM_ZONE)
        binding.btnChooseDate.text = if (selectedDate == today) {
            getString(R.string.home_today)
        } else {
            selectedDate.format(DATE_LABEL)
        }
        binding.btnChooseDistrict.text = selectedDistrict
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
        val VIETNAM_ZONE: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")
        val DATE_LABEL: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM", Locale.forLanguageTag("vi-VN"))
    }
}
