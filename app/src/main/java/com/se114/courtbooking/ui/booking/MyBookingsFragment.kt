package com.se114.courtbooking.ui.booking

import android.app.Activity
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.firebase.auth.FirebaseAuth
import com.google.android.material.button.MaterialButton
import com.google.firebase.firestore.FirebaseFirestore
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Booking
import com.se114.courtbooking.data.repository.BookingRepository
import com.se114.courtbooking.databinding.ActivityMyBookingsBinding
import com.se114.courtbooking.ui.notifications.bindInbox

class MyBookingsFragment : Fragment() {

    private var _binding: ActivityMyBookingsBinding? = null
    private val binding get() = _binding!!

    private lateinit var adapter: BookingAdapter
    private val auth by lazy { FirebaseAuth.getInstance() }
    private val firestore by lazy { FirebaseFirestore.getInstance() }
    private var showingDemoBookings = false
    // Nạp lại danh sách sau khi màn chi tiết báo rằng booking vừa bị hủy.
    private val bookingDetailLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val cancelledId = result.data?.getStringExtra(BookingDetailActivity.EXTRA_RESULT_BOOKING_ID)
            if (!cancelledId.isNullOrBlank()) {
                allBookings = allBookings.map { booking ->
                    if (booking.id == cancelledId) booking.copy(status = "CANCELLED") else booking
                }
                filterBookings()
            }
        }
    }

    private var allBookings = listOf<Booking>()
    private var currentTab = "UPCOMING"

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = ActivityMyBookingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.notificationButton.bindInbox(viewLifecycleOwner)
        setupRecyclerView()
        setupTabs()
        mockSampleData()
    }

    override fun onResume() {
        super.onResume()
        loadBookingsFromFirestore()
    }

    private fun setupRecyclerView() {
        adapter = BookingAdapter(emptyList()) { booking ->
            // Chuyển dữ liệu card sang màn chi tiết thường hoặc lịch cố định.
            bookingDetailLauncher.launch(
                BookingDetailActivity.createIntent(
                    requireContext(),
                    booking,
                    isDemoBooking = showingDemoBookings
                )
            )
        }
        binding.rvBookings.layoutManager = LinearLayoutManager(requireContext())
        binding.rvBookings.adapter = adapter
    }

    private fun setupTabs() {
        binding.tabUpcoming.setOnClickListener {
            currentTab = "UPCOMING"
            updateTabUI(binding.tabUpcoming)
            filterBookings()
        }
        binding.tabCompleted.setOnClickListener {
            currentTab = "COMPLETED"
            updateTabUI(binding.tabCompleted)
            filterBookings()
        }
        binding.tabCancelled.setOnClickListener {
            currentTab = "CANCELLED"
            updateTabUI(binding.tabCancelled)
            filterBookings()
        }
    }

    private fun updateTabUI(selectedButton: MaterialButton) {
        val context = requireContext()
        val activeColor = ContextCompat.getColor(context, R.color.smash_primary)
        val inactiveColor = ContextCompat.getColor(context, R.color.smash_text_sub)
        val white = ContextCompat.getColor(context, R.color.white)

        val buttons = listOf(binding.tabUpcoming, binding.tabCompleted, binding.tabCancelled)
        for (btn in buttons) {
            if (btn == selectedButton) {
                btn.backgroundTintList = ColorStateList.valueOf(activeColor)
                btn.setTextColor(white)
                btn.iconTint = ColorStateList.valueOf(white)
                btn.strokeWidth = 0
            } else {
                btn.backgroundTintList = ColorStateList.valueOf(white)
                btn.setTextColor(inactiveColor)
                btn.iconTint = ColorStateList.valueOf(inactiveColor)
                btn.strokeWidth = 2
            }
        }
    }

    private fun loadBookingsFromFirestore() {
        val userId = auth.currentUser?.uid
        if (userId == null) {
            mockSampleData()
            return
        }

        firestore.collection("bookings")
            .whereEqualTo("customerId", userId)
            .get()
            .addOnSuccessListener { snapshot ->
                if (!isAdded || _binding == null) return@addOnSuccessListener
                // Gắn document ID vào model để nút hủy và auto-complete cập nhật đúng bản ghi.
                val loaded = snapshot.documents.mapNotNull { document ->
                    document.toObject(Booking::class.java)?.apply { id = document.id }
                }
                if (loaded.isEmpty()) {
                    showingDemoBookings = false
                    allBookings = emptyList()
                    filterBookings()
                } else {
                    showingDemoBookings = false
                    BookingRepository().syncCompletedBookings(userId, loaded)
                        .addOnSuccessListener { synced ->
                            if (!isAdded || _binding == null) return@addOnSuccessListener
                            allBookings = synced
                            filterBookings()
                        }
                        .addOnFailureListener {
                            if (!isAdded || _binding == null) return@addOnFailureListener
                            allBookings = loaded
                            filterBookings()
                        }
                }
            }
            .addOnFailureListener { mockSampleData() }
    }

    private fun filterBookings() {
        val filtered = when (currentTab) {
            "UPCOMING" -> allBookings.filter { it.status == "CONFIRMED" || it.status == "PENDING" }
            "COMPLETED" -> allBookings.filter { it.status == "COMPLETED" }
            "CANCELLED" -> allBookings.filter { it.status == "CANCELLED" }
            else -> allBookings
        }
        adapter.updateList(filtered)
        binding.layoutEmpty.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun mockSampleData() {
        showingDemoBookings = true
        allBookings = listOf(
            Booking(
                id = "demo-single-pending",
                bookingCode = "BK2026120701",
                facilityName = "SmashBadminton Center",
                courtName = "Sân 01",
                bookingDate = "07/12/2026",
                startTime = "18:00",
                endTime = "20:00",
                totalAmount = 160000.0,
                status = "PENDING"
            ),
            Booking(
                id = "demo-single-confirmed",
                bookingCode = "BK2026121002",
                facilityName = "Shuttle Arena",
                courtName = "Sân 02",
                bookingDate = "10/12/2026",
                startTime = "19:00",
                endTime = "21:00",
                totalAmount = 180000.0,
                status = "CONFIRMED"
            ),
            Booking(
                id = "demo-single-completed",
                bookingCode = "BK2026120303",
                facilityName = "SmashBadminton Center",
                courtName = "Sân 03",
                bookingDate = "03/12/2026",
                startTime = "17:00",
                endTime = "19:00",
                totalAmount = 160000.0,
                status = "COMPLETED"
            ),
            Booking(
                id = "demo-single-cancelled",
                bookingCode = "BK2026120104",
                facilityName = "TopSpin Badminton Club",
                courtName = "Sân 04",
                bookingDate = "01/12/2026",
                startTime = "20:00",
                endTime = "22:00",
                totalAmount = 140000.0,
                status = "CANCELLED"
            ),
            Booking(
                id = "demo-recurring-confirmed",
                bookingCode = "RC2026121101",
                facilityName = "TopSpin Badminton Club",
                courtName = "Sân 05",
                bookingDate = "Thứ 3 và Thứ 5 hằng tuần",
                startTime = "19:00",
                endTime = "21:00",
                courtPrice = 80000.0,
                totalAmount = 160000.0,
                status = "CONFIRMED",
                recurringBookingId = "demo-recurring-confirmed"
            ),
            Booking(
                id = "demo-recurring-pending",
                bookingCode = "RC2026121202",
                facilityName = "Shuttle Arena",
                courtName = "Sân 06",
                bookingDate = "Thứ 2 và Thứ 4 hằng tuần",
                startTime = "18:30",
                endTime = "20:30",
                courtPrice = 75000.0,
                totalAmount = 150000.0,
                status = "PENDING",
                recurringBookingId = "demo-recurring-pending"
            ),
            Booking(
                id = "demo-recurring-cancelled",
                bookingCode = "RC2026121303",
                facilityName = "SmashBadminton Center",
                courtName = "Sân 07",
                bookingDate = "Thứ 7 hằng tuần",
                startTime = "08:00",
                endTime = "10:00",
                courtPrice = 70000.0,
                totalAmount = 140000.0,
                status = "CANCELLED",
                recurringBookingId = "demo-recurring-cancelled"
            )
        )
        filterBookings()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
