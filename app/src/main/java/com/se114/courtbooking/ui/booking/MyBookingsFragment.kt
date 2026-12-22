package com.se114.courtbooking.ui.booking

import android.app.Activity
import android.os.Bundle
import android.util.Log
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import com.google.firebase.auth.FirebaseAuth
import com.se114.courtbooking.R
import com.se114.courtbooking.data.repository.BookingRepository
import com.se114.courtbooking.databinding.ActivityMyBookingsBinding
import java.time.LocalDate
import java.time.ZoneId

class MyBookingsFragment : Fragment(R.layout.activity_my_bookings) {

    private var screen: BookingWeekUi? = null
    private var calendar: BookingCalendar? = null
    private var request = 0
    private val today get() = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"))

    private val details = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            // Clear a cancelled occurrence before the refresh in onResume.
            result.data?.getStringExtra(BookingDetailActivity.EXTRA_RESULT_BOOKING_ID)?.let { id ->
                screen?.cancelled(id)
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        if (savedInstanceState?.containsKey("monday") == true) {
            calendar = BookingCalendar(
                monday = LocalDate.ofEpochDay(savedInstanceState.getLong("monday")),
                selected = savedInstanceState.getString("selected")?.let(LocalDate::parse),
                tab = BookingTab.valueOf(savedInstanceState.getString("tab")!!),
                kind = BookingKind.valueOf(savedInstanceState.getString("kind")!!)
            )
        }
        screen = BookingWeekUi(ActivityMyBookingsBinding.bind(view), calendar, today, ::load) { booking ->
            details.launch(BookingDetailActivity.createIntent(requireContext(), booking, isDemoBooking = false))
        }
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        val current = ++request
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        if (uid == null) {
            screen?.show(emptyList(), today)
            return
        }
        screen?.loading()
        BookingRepository().loadCustomerSchedule(uid)
            .addOnSuccessListener { schedule ->
                if (current == request) screen?.show(schedule.sessions(), today)
            }
            .addOnFailureListener { error ->
                if (current != request) return@addOnFailureListener
                Log.e("MyBookings", "Unable to load bookings", error)
                screen?.failed()
            }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        (screen?.selection ?: calendar)?.let {
            outState.putLong("monday", it.monday.toEpochDay())
            outState.putString("selected", it.selected?.toString())
            outState.putString("tab", it.tab.name)
            outState.putString("kind", it.kind.name)
        }
    }

    override fun onDestroyView() {
        request++
        calendar = screen?.selection
        screen = null
        super.onDestroyView()
    }
}
