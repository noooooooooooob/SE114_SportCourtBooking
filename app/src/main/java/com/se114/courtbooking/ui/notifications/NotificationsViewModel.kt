package com.se114.courtbooking.ui.notifications

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import com.se114.courtbooking.R
import com.se114.courtbooking.data.repository.BookingInbox
import com.se114.courtbooking.data.repository.BookingNotice

internal class NotificationsViewModel(application: Application) : AndroidViewModel(application) {
    private var inbox: BookingInbox? = null
    private var listener: ListenerRegistration? = null

    private val _notices = MutableLiveData<List<BookingNotice>>(emptyList())
    val notices: LiveData<List<BookingNotice>> = _notices

    private val _emptyOrErrorRes = MutableLiveData<Int?>(null)
    val emptyOrErrorRes: LiveData<Int?> = _emptyOrErrorRes

    fun startListening() {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        if (uid == null) {
            _emptyOrErrorRes.value = R.string.voyager_login_required
            return
        }
        stopListening()
        val bookingInbox = BookingInbox(getApplication(), uid)
        inbox = bookingInbox
        listener = bookingInbox.listen(
            onError = { _emptyOrErrorRes.value = R.string.inbox_error },
            onNotices = { updated ->
                _notices.value = updated
                _emptyOrErrorRes.value = if (updated.isEmpty()) R.string.inbox_empty else null
            }
        )
    }

    fun stopListening() {
        listener?.remove()
        listener = null
    }

    fun markRead(notice: BookingNotice) {
        inbox?.markRead(notice)
        _notices.value = _notices.value.orEmpty().map {
            if (it.id == notice.id && it.booking.status == notice.booking.status) {
                it.copy(unread = false)
            } else it
        }
    }

    override fun onCleared() {
        stopListening()
        super.onCleared()
    }
}
