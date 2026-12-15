package com.se114.courtbooking.ui.booking

import android.app.Activity
import android.content.res.ColorStateList
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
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

class MyBookingsFragment : Fragment() {

    private var _binding: ActivityMyBookingsBinding? = null
    private val binding get() = _binding!!

    private lateinit var adapter: BookingAdapter
    private val auth by lazy { FirebaseAuth.getInstance() }
    private val firestore by lazy { FirebaseFirestore.getInstance() }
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

        setupRecyclerView()
        setupTabs()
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
                    isDemoBooking = false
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
            allBookings = emptyList()
            filterBookings()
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
                    allBookings = emptyList()
                    filterBookings()
                } else {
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
            .addOnFailureListener { error ->
                if (!isAdded || _binding == null) return@addOnFailureListener
                Log.e("MyBookings", "Unable to load bookings from Firestore", error)
                allBookings = emptyList()
                filterBookings()
                Toast.makeText(
                    requireContext(),
                    "Không tải được lịch đặt. Kiểm tra kết nối rồi thử lại.",
                    Toast.LENGTH_LONG
                ).show()
            }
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

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
