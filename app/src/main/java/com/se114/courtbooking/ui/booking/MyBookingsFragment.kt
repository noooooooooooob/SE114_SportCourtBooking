package com.se114.courtbooking.ui.booking

import android.app.Activity
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import com.google.firebase.auth.FirebaseAuth
import com.se114.courtbooking.R
import com.se114.courtbooking.data.repository.BookingRepository
import com.se114.courtbooking.data.repository.BookingChanges
import com.se114.courtbooking.databinding.ActivityMyBookingsBinding
import java.time.LocalDate
import java.time.ZoneId

class MyBookingsFragment : Fragment(R.layout.activity_my_bookings) {

    private var screen: BookingWeekUi? = null
    private var calendar: BookingCalendar? = null
    private var request = 0
    private var cachedSessions: List<BookingSession>? = null
    private var loadedKey: LoadKey? = null
    private var loadingKey: LoadKey? = null
    private val today get() = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"))

    private data class LoadKey(val uid: String, val revision: Long, val day: LocalDate)

    private val details = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            // Cập nhật ngay dòng vừa hủy trong lúc chờ tải dữ liệu mới.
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
        screen = BookingWeekUi(ActivityMyBookingsBinding.bind(view), calendar, today, { load(force = true) }) { booking ->
            details.launch(BookingDetailActivity.createIntent(requireContext(), booking, isDemoBooking = false))
        }
        if (loadedKey?.uid == FirebaseAuth.getInstance().currentUser?.uid) {
            cachedSessions?.let { screen?.show(it, today) }
        }
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load(force: Boolean = false) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        if (uid == null) {
            request++
            cachedSessions = null
            loadedKey = null
            loadingKey = null
            screen?.show(emptyList(), today)
            return
        }
        val key = LoadKey(uid, BookingChanges.revision(uid), today)
        if (loadingKey == key || (!force && loadedKey == key)) return
        if (loadedKey?.uid != uid) {
            cachedSessions = null
            loadedKey = null
            screen?.show(emptyList(), today)
        }
        val current = ++request
        loadingKey = key
        screen?.loading()
        BookingRepository().loadCustomerSchedule(uid)
            .addOnSuccessListener { schedule ->
                if (current != request || FirebaseAuth.getInstance().currentUser?.uid != uid) return@addOnSuccessListener
                loadingKey = null
                val sessions = schedule.sessions()
                cachedSessions = sessions
                loadedKey = key
                screen?.show(sessions, today)
            }
            .addOnFailureListener { error ->
                if (current != request) return@addOnFailureListener
                loadingKey = null
                Log.e("MyBookings", "Unable to load bookings", error)
                val keepSessions = cachedSessions != null
                screen?.failed(keepSessions)
                if (keepSessions && isAdded) {
                    Toast.makeText(requireContext(), R.string.schedule_error, Toast.LENGTH_SHORT).show()
                }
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
        loadingKey = null
        calendar = screen?.selection
        screen = null
        super.onDestroyView()
    }
}
