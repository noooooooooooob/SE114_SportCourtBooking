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
import com.se114.courtbooking.data.repository.BookingNoticeCache

internal class NotificationsViewModel(application: Application) : AndroidViewModel(application) {
    private var inbox: BookingInbox? = null
    private var listener: ListenerRegistration? = null
    private var activeUid: String? = null
    private val highlightedUnread = mutableMapOf<String, String>()

    private val _notices = MutableLiveData<List<BookingNotice>>(emptyList())
    val notices: LiveData<List<BookingNotice>> = _notices

    private val _emptyOrErrorRes = MutableLiveData<Int?>(null)
    val emptyOrErrorRes: LiveData<Int?> = _emptyOrErrorRes

    fun startListening() {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        if (uid == null) {
            BookingNoticeCache.clear()
            activeUid = null
            _notices.value = emptyList()
            _emptyOrErrorRes.value = R.string.voyager_login_required
            return
        }
        if (activeUid != uid) {
            activeUid = uid
            highlightedUnread.clear()
            val cached = BookingNoticeCache.get(uid)
            val list = cached.orEmpty()
            _notices.value = list
            _emptyOrErrorRes.value = when {
                cached == null -> R.string.voyager_loading
                list.isEmpty() -> R.string.inbox_empty
                else -> null
            }
        }

        stopListening()
        val bookingInbox = BookingInbox(getApplication(), uid)
        inbox = bookingInbox
        listener = bookingInbox.listen(
            onError = {
                if (_notices.value.isNullOrEmpty()) {
                    _emptyOrErrorRes.value = R.string.inbox_error
                }
            },
            onNotices = { updated ->
                updated.filter { it.unread }.forEach { notice ->
                    highlightedUnread[notice.id] = notice.readToken
                }
                bookingInbox.markAllRead(updated)
                val displayList = updated.map { notice ->
                    notice.copy(unread = highlightedUnread[notice.id] == notice.readToken)
                }
                BookingNoticeCache.put(uid, displayList.map { it.copy(unread = false) })
                _notices.value = displayList
                _emptyOrErrorRes.value = if (displayList.isEmpty()) R.string.inbox_empty else null
            }
        )
    }

    fun stopListening() {
        listener?.remove()
        listener = null
    }

    fun markRead(notice: BookingNotice) {
        inbox?.markRead(notice)
        highlightedUnread.remove(notice.id)
        _notices.value = _notices.value.orEmpty().map {
            if (it.id == notice.id && it.readToken == notice.readToken) it.copy(unread = false) else it
        }
    }

    override fun onCleared() {
        stopListening()
        super.onCleared()
    }
}
