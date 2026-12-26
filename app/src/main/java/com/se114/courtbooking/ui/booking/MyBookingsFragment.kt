package com.se114.courtbooking.ui.booking

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import com.se114.courtbooking.R
import com.se114.courtbooking.databinding.ActivityMyBookingsBinding
import java.time.LocalDate
import java.time.ZoneId

class MyBookingsFragment : Fragment(R.layout.activity_my_bookings) {

    private val viewModel by lazy { ViewModelProvider(this)[MyBookingsViewModel::class.java] }
    private var screen: BookingWeekUi? = null
    private var calendar: BookingCalendar? = null
    private val today get() = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"))

    private val details = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringExtra(BookingDetailActivity.EXTRA_RESULT_BOOKING_ID)?.let { id ->
                screen?.cancelled(id)
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        if (savedInstanceState?.containsKey("monday") == true) {
            val monday = LocalDate.ofEpochDay(savedInstanceState.getLong("monday"))
            calendar = BookingCalendar(
                monday = monday,
                selected = savedInstanceState.getString("selected")?.let(LocalDate::parse),
                tab = BookingTab.valueOf(savedInstanceState.getString("tab")!!),
                kind = BookingKind.valueOf(savedInstanceState.getString("kind")!!),
                mode = savedInstanceState.getString("mode")?.let(CalendarViewMode::valueOf) ?: CalendarViewMode.WEEK,
                month = savedInstanceState.getString("month")?.let(LocalDate::parse) ?: monday.withDayOfMonth(1)
            )
        }
        screen = BookingWeekUi(
            ActivityMyBookingsBinding.bind(view),
            calendar,
            today,
            { viewModel.loadBookings(today, force = true) }
        ) { booking ->
            details.launch(BookingDetailActivity.createIntent(requireContext(), booking, isDemoBooking = false))
        }

        viewModel.state.observe(viewLifecycleOwner) { state ->
            when (state) {
                MyBookingsUiState.Loading -> screen?.loading()
                is MyBookingsUiState.Loaded -> screen?.show(state.bookings, today, state.packages)
                is MyBookingsUiState.Failed -> {
                    screen?.failed(state.keepSessions)
                    if (state.keepSessions && isAdded) {
                        Toast.makeText(requireContext(), R.string.schedule_error, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.loadBookings(today)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        (screen?.selection ?: calendar)?.let {
            outState.putLong("monday", it.monday.toEpochDay())
            outState.putString("selected", it.selected?.toString())
            outState.putString("tab", it.tab.name)
            outState.putString("kind", it.kind.name)
            outState.putString("mode", it.mode.name)
            outState.putString("month", it.month.toString())
        }
    }

    override fun onDestroyView() {
        viewModel.cancelPendingRequests()
        calendar = screen?.selection
        screen = null
        super.onDestroyView()
    }
}
