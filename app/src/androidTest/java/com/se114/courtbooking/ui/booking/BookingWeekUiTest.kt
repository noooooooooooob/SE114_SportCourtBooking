package com.se114.courtbooking.ui.booking

import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Booking
import com.se114.courtbooking.data.model.RecurringBooking
import com.se114.courtbooking.data.repository.CustomerSchedule
import com.se114.courtbooking.databinding.ActivityMyBookingsBinding
import com.se114.courtbooking.databinding.ActivityMainBinding
import com.se114.courtbooking.ui.auth.LoginActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class BookingWeekUiTest {
    @Test
    fun selectingDayAndTypeKeepsOccurrencesLinkedToTheirOwnDetailScreen() {
        val today = LocalDate.of(2026, 12, 21)
        val single = Booking(id = "once", bookingDate = today.toString(), startTime = "18:00", endTime = "20:00")
        val child = single.copy(id = "child", bookingDate = "2026-12-22", recurringBookingId = "group")
        val group = RecurringBooking(id = "group", daysOfWeek = listOf("T3"))
        val sessions = CustomerSchedule(listOf(single, child), listOf(group)).sessions()
        val opened = mutableListOf<String>()

        // Use the app theme and window without signing in or querying a customer account.
        ActivityScenario.launch(LoginActivity::class.java).use { scenario ->
            lateinit var binding: ActivityMyBookingsBinding
            scenario.onActivity { activity ->
                binding = ActivityMyBookingsBinding.inflate(activity.layoutInflater)
                val main = ActivityMainBinding.inflate(activity.layoutInflater)
                main.mainRoot.removeView(main.mainViewPager)
                main.mainRoot.addView(binding.root, 0, main.mainViewPager.layoutParams)
                main.navBookings.isSelected = true
                // The host has already received its first insets before swapping the content view.
                val bars = requireNotNull(ViewCompat.getRootWindowInsets(activity.window.decorView))
                    .getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
                main.root.updatePadding(top = bars.top, bottom = bars.bottom)
                activity.setContentView(main.root)
                val screen = BookingWeekUi(binding, null, today, {}) { opened += it.id }
                screen.show(sessions, today)
                assertEquals(1, binding.rvBookings.adapter!!.itemCount)
            }
            onView(withId(R.id.bookingDay)).perform(click())
            onView(withId(R.id.summary)).perform(click())
            scenario.onActivity { assertEquals(2, binding.rvBookings.adapter!!.itemCount) }
            onView(withId(R.id.filterType)).perform(click())
            onView(withText(R.string.schedule_fixed)).perform(click())
            scenario.onActivity { assertEquals(1, binding.rvBookings.adapter!!.itemCount) }
            onView(withId(R.id.bookingDay)).perform(click())
            assertEquals(listOf("once", "group"), opened)
            onView(withId(R.id.nextWeek)).perform(click())
            scenario.onActivity { assertEquals(0, binding.rvBookings.adapter!!.itemCount) }
            onView(withId(R.id.previousWeek)).perform(click())
            scenario.onActivity {
                assertEquals(1, binding.rvBookings.adapter!!.itemCount)
                binding.weekDays.getChildAt(1).performClick()
                assertEquals("Thứ 3 · 22/12", binding.period.text.toString())
                assertEquals(1, binding.rvBookings.adapter!!.itemCount)
                binding.tabCancelled.performClick()
                assertEquals(0, binding.rvBookings.adapter!!.itemCount)
            }
        }
    }
}
