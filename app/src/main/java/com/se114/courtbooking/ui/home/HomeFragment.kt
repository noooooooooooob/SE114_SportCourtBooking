package com.se114.courtbooking.ui.home

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.viewpager2.widget.ViewPager2
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Facility
import com.se114.courtbooking.databinding.FragmentHomeBinding
import com.se114.courtbooking.ui.booking.BookingDetailActivity
import com.se114.courtbooking.ui.court.FacilityBookingActivity
import com.se114.courtbooking.ui.main.MainActivity
import com.se114.courtbooking.ui.notifications.NotificationsActivity

internal fun List<Facility>.featuredCourts(): List<Facility> =
    sortedByDescending { it.ratingAvg }.take(5)

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private val viewModel by lazy { ViewModelProvider(this)[HomeViewModel::class.java] }
    private var featuredAdapter: HomeFeaturedCourtAdapter? = null
    private var favoriteAdapter: HomeFeaturedCourtAdapter? = null
    private var recentAdapter: HomeFeaturedCourtAdapter? = null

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
        viewModel.loadUserDashboard()
    }

    private fun setupFeaturedCourts() {
        val openFacility: (Facility) -> Unit = { facility ->
            startActivity(FacilityBookingActivity.createIntent(requireContext(), facility))
        }
        binding.featuredCourts.layoutManager =
            LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        featuredAdapter = HomeFeaturedCourtAdapter(openFacility).also {
            binding.featuredCourts.adapter = it
        }

        binding.favoriteCourtsRecycler.layoutManager =
            LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        favoriteAdapter = HomeFeaturedCourtAdapter(openFacility).also {
            binding.favoriteCourtsRecycler.adapter = it
        }

        binding.recentCourtsRecycler.layoutManager =
            LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        recentAdapter = HomeFeaturedCourtAdapter(openFacility).also {
            binding.recentCourtsRecycler.adapter = it
        }
    }

    private fun observeViewModel() {
        viewModel.featuredCourts.observe(viewLifecycleOwner) { items ->
            featuredAdapter?.submitList(items)
        }
        viewModel.favoriteCourts.observe(viewLifecycleOwner) { items ->
            binding.favoriteSection.isVisible = items.isNotEmpty()
            favoriteAdapter?.submitList(items)
        }
        viewModel.recentCourts.observe(viewLifecycleOwner) { items ->
            binding.recentSection.isVisible = items.isNotEmpty()
            recentAdapter?.submitList(items)
        }
        viewModel.nextBooking.observe(viewLifecycleOwner) { next ->
            if (next == null) {
                binding.nextBookingContent.isVisible = false
                binding.nextBookingEmpty.isVisible = true
                binding.nextBookingCard.setOnClickListener { openCourtSearch() }
            } else {
                binding.nextBookingEmpty.isVisible = false
                binding.nextBookingContent.isVisible = true
                binding.nextBookingDate.text = getString(R.string.home_next_booking_label) + " · " + next.dateLabel
                binding.nextBookingTime.text = next.timeRange
                binding.nextBookingFacility.text = next.facilityName
                binding.nextBookingMeta.text = next.meta
                binding.nextBookingCard.setOnClickListener {
                    startActivity(BookingDetailActivity.createIntent(requireContext(), next.session.details, isDemoBooking = false))
                }
            }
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
    }

    private fun setupClickListeners() {
        binding.btnQuickBook.setOnClickListener { openCourtSearch() }
        binding.btnSeeMore.setOnClickListener { openCourtSearch() }
        binding.btnNotifications.setOnClickListener {
            startActivity(Intent(requireContext(), NotificationsActivity::class.java))
        }
    }

    private fun openCourtSearch() {
        (activity as? MainActivity)?.findViewById<ViewPager2>(R.id.mainViewPager)?.setCurrentItem(1, true)
    }

    override fun onResume() {
        super.onResume()
        viewModel.startInboxListener()
        viewModel.loadUserDashboard()
    }

    override fun onPause() {
        viewModel.stopInboxListener()
        super.onPause()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        featuredAdapter = null
        favoriteAdapter = null
        recentAdapter = null
        _binding = null
    }
}
