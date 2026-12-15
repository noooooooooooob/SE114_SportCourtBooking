package com.se114.courtbooking

import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.viewpager2.widget.ViewPager2
import com.se114.courtbooking.databinding.ButtonNotificationsBinding
import com.se114.courtbooking.ui.notifications.showUnreadCount
import org.hamcrest.Matchers.allOf
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotificationButtonTest {
    @Test
    fun openInboxFromHomeAndBookings() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            for (tab in listOf(0, 2)) {
                scenario.onActivity {
                    it.findViewById<ViewPager2>(R.id.mainViewPager).setCurrentItem(tab, false)
                }
                onView(allOf(withId(R.id.btnNotifications), isDisplayed())).perform(click())
                onView(withText(R.string.inbox_subtitle)).check(matches(isDisplayed()))
                onView(withId(R.id.btnBack)).perform(click())
            }
        }
    }

    @Test
    fun unreadBadgeCapsVisualCountAndKeepsExactAccessibleCount() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val button = ButtonNotificationsBinding.inflate(activity.layoutInflater)
                button.showUnreadCount(3)
                assertEquals(View.VISIBLE, button.unreadBadge.visibility)
                assertEquals("3", button.unreadBadge.text.toString())
                button.showUnreadCount(12)
                assertEquals("9+", button.unreadBadge.text.toString())
                assertEquals(activity.getString(R.string.notifications_unread_count, 12),
                    button.btnNotifications.contentDescription)
                button.showUnreadCount(0)
                assertEquals(View.GONE, button.unreadBadge.visibility)
                assertEquals(activity.getString(R.string.home_notifications),
                    button.btnNotifications.contentDescription)
            }
        }
    }
}
