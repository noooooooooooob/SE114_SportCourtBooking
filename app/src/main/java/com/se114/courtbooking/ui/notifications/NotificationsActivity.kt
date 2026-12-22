package com.se114.courtbooking.ui.notifications

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import com.se114.courtbooking.R
import com.se114.courtbooking.data.repository.BookingInbox
import com.se114.courtbooking.data.repository.BookingNotice
import com.se114.courtbooking.databinding.ActivityNotificationsBinding
import com.se114.courtbooking.databinding.ItemBookingNoticeBinding
import com.se114.courtbooking.ui.booking.BookingStatusUi
import com.se114.courtbooking.utils.enableNightEdgeToEdge

class NotificationsActivity : AppCompatActivity() {
    private lateinit var binding: ActivityNotificationsBinding
    private val adapter = NoticeAdapter(::openNotice)
    private var notices = emptyList<BookingNotice>()
    private var inbox: BookingInbox? = null
    private var listener: ListenerRegistration? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableNightEdgeToEdge()
        binding = ActivityNotificationsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val gap = (20 * resources.displayMetrics.density).toInt()
            view.updatePadding(bars.left + gap, bars.top + gap, bars.right + gap, bars.bottom)
            insets
        }
        binding.btnBack.setOnClickListener { finish() }
        binding.inboxList.layoutManager = LinearLayoutManager(this)
        binding.inboxList.adapter = adapter
    }

    override fun onStart() {
        super.onStart()
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        if (uid == null) {
            binding.inboxState.setText(R.string.voyager_login_required)
            return
        }
        inbox = BookingInbox(this, uid)
        listener = inbox?.listen(
            onError = {
                binding.inboxState.setText(R.string.inbox_error)
                binding.inboxState.isVisible = true
            },
            onNotices = { updated ->
                notices = updated
                adapter.submitList(updated)
                binding.inboxState.setText(R.string.inbox_empty)
                binding.inboxState.isVisible = updated.isEmpty()
            }
        )
    }

    override fun onStop() {
        listener?.remove()
        listener = null
        super.onStop()
    }

    private fun openNotice(notice: BookingNotice) {
        inbox?.markRead(notice)
        notices = notices.map { if (it.id == notice.id && it.booking.status == notice.booking.status) {
            it.copy(unread = false)
        } else it }
        adapter.submitList(notices)

        val booking = notice.booking
        val details = buildList {
            if (booking.facilityName.isNotBlank()) add(booking.facilityName)
            if (booking.courtName.isNotBlank()) add(booking.courtName)
            if (booking.bookingDate.isNotBlank()) {
                add(if (booking.startTime.isBlank() || booking.endTime.isBlank()) booking.bookingDate
                    else getString(R.string.inbox_slot, booking.bookingDate, booking.startTime, booking.endTime))
            }
            if (booking.bookingCode.isNotBlank()) add(getString(R.string.inbox_booking_code, booking.bookingCode))
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(notice.title)
            .setMessage(details.joinToString("\n"))
            .setPositiveButton(R.string.voyager_close, null)
            .show()
    }

    private class NoticeAdapter(private val open: (BookingNotice) -> Unit) :
        ListAdapter<BookingNotice, NoticeAdapter.Holder>(object : DiffUtil.ItemCallback<BookingNotice>() {
            override fun areItemsTheSame(old: BookingNotice, new: BookingNotice) = old.id == new.id
            override fun areContentsTheSame(old: BookingNotice, new: BookingNotice) = old == new
        }) {

        class Holder(val binding: ItemBookingNoticeBinding) : RecyclerView.ViewHolder(binding.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(ItemBookingNoticeBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val notice = getItem(position)
            with(holder.binding) {
                val status = BookingStatusUi.styleFor(notice.booking.status)
                noticeIcon.imageTintList = root.context.getColorStateList(status.textColorRes)
                noticeTitle.setText(notice.title)
                noticeBody.text = notice.booking.facilityName.ifBlank {
                    root.context.getString(R.string.inbox_facility)
                }
                noticeUnread.isVisible = notice.unread
                root.setOnClickListener { open(notice) }
            }
        }
    }
}
