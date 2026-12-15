package com.se114.courtbooking.ui.notifications

import android.content.Intent
import androidx.core.view.isVisible
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import com.se114.courtbooking.R
import com.se114.courtbooking.data.repository.BookingInbox
import com.se114.courtbooking.databinding.ButtonNotificationsBinding

internal fun ButtonNotificationsBinding.bindInbox(owner: LifecycleOwner) {
    val context = root.context
    btnNotifications.setOnClickListener {
        context.startActivity(Intent(context, NotificationsActivity::class.java))
    }

    // ViewPager2 keeps adjacent tabs started. Only listen on the visible tab.
    owner.lifecycle.addObserver(object : DefaultLifecycleObserver {
        private var listener: ListenerRegistration? = null

        override fun onResume(owner: LifecycleOwner) {
            val uid = FirebaseAuth.getInstance().currentUser?.uid
            if (uid == null) {
                showUnreadCount(0)
                return
            }
            listener = BookingInbox(context, uid).listen(
                onError = { showUnreadCount(0) },
                onNotices = { notices -> showUnreadCount(notices.count { it.unread }) }
            )
        }

        override fun onPause(owner: LifecycleOwner) {
            listener?.remove()
            listener = null
        }
    })
}

internal fun ButtonNotificationsBinding.showUnreadCount(count: Int) {
    unreadBadge.isVisible = count > 0
    unreadBadge.text = if (count > 9) root.context.getString(R.string.notifications_badge_overflow)
        else count.toString()
    btnNotifications.contentDescription = if (count > 0) {
        root.context.getString(R.string.notifications_unread_count, count)
    } else {
        root.context.getString(R.string.home_notifications)
    }
}
