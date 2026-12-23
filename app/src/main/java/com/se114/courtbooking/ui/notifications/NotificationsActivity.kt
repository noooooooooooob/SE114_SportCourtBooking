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
import com.se114.courtbooking.data.repository.BookingNoticeCache
import com.se114.courtbooking.data.repository.BookingRepository
import com.se114.courtbooking.data.repository.NoticeKind
import com.se114.courtbooking.databinding.ActivityNotificationsBinding
import com.se114.courtbooking.databinding.ItemBookingNoticeBinding
import com.se114.courtbooking.ui.booking.BookingDetailActivity
import com.se114.courtbooking.utils.enableNightEdgeToEdge
import java.text.NumberFormat
import java.util.Locale

/**
 * Màn Thông báo hiển thị các cập nhật từ lịch đặt sân của người dùng:
 * trạng thái đơn (CONFIRMED/COMPLETED/CANCELLED), thanh toán thành công,
 * gói lịch cố định và lời mời đánh giá cho buổi chơi đã hoàn thành.
 */
class NotificationsActivity : AppCompatActivity() {
    private lateinit var binding: ActivityNotificationsBinding
    private val adapter = NoticeAdapter(::openNotice)
    private var notices = emptyList<BookingNotice>()
    // Giữ lại các dòng chưa đọc trong phiên mở hiện tại để người dùng vẫn thấy chấm đỏ,
    // trong khi SharedPreferences đã được đánh dấu đã đọc để chuông ở trang chủ tắt chấm đỏ khi quay ra.
    private val highlightedUnread = mutableMapOf<String, String>()
    private var inbox: BookingInbox? = null
    private var listener: ListenerRegistration? = null
    private var activeUid: String? = null
    private val viLocale = Locale.forLanguageTag("vi-VN")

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
            BookingNoticeCache.clear()
            activeUid = null
            notices = emptyList()
            adapter.submitList(notices)
            binding.inboxState.setText(R.string.voyager_login_required)
            binding.inboxState.isVisible = true
            return
        }
        if (activeUid != uid) {
            activeUid = uid
            highlightedUnread.clear()
            val cached = BookingNoticeCache.get(uid)
            notices = cached.orEmpty()
            adapter.submitList(notices)
            binding.inboxState.setText(if (cached == null) R.string.voyager_loading else R.string.inbox_empty)
            binding.inboxState.isVisible = notices.isEmpty()
        }
        inbox = BookingInbox(this, uid)
        listener = inbox?.listen(
            onError = {
                if (notices.isEmpty()) {
                    binding.inboxState.setText(R.string.inbox_error)
                    binding.inboxState.isVisible = true
                }
            },
            onNotices = { updated ->
                updated.filter { it.unread }.forEach { notice ->
                    highlightedUnread[notice.id] = notice.readToken
                }
                inbox?.markAllRead(updated)
                val displayList = updated.map { notice ->
                    notice.copy(unread = highlightedUnread[notice.id] == notice.readToken)
                }
                notices = displayList
                // Khi mở lần sau, các thông báo đã được đánh dấu đọc.
                BookingNoticeCache.put(uid, displayList.map { it.copy(unread = false) })
                adapter.submitList(displayList)
                binding.inboxState.setText(R.string.inbox_empty)
                binding.inboxState.isVisible = displayList.isEmpty()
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
        highlightedUnread.remove(notice.id)
        notices = notices.map {
            if (it.id == notice.id && it.readToken == notice.readToken) it.copy(unread = false) else it
        }
        adapter.submitList(notices)

        val booking = notice.booking
        val details = buildList {
            if (booking.facilityName.isNotBlank()) add(booking.facilityName)
            if (booking.courtName.isNotBlank()) add(booking.courtName)
            if (notice.recurringRange.isNotBlank()) add(notice.recurringRange)
            if (booking.bookingDate.isNotBlank()) {
                val dateLabel = if (notice.isRecurringPackage) booking.bookingDate
                else BookingRepository.formatIsoToDisplay(booking.bookingDate)
                add(
                    if (booking.startTime.isBlank() || booking.endTime.isBlank()) dateLabel
                    else getString(R.string.inbox_slot, dateLabel, booking.startTime, booking.endTime)
                )
            }
            if (notice.kind == NoticeKind.PAYMENT_PAID) {
                val formatted = NumberFormat.getIntegerInstance(viLocale).format(booking.totalAmount.toLong())
                add("${formatted}đ")
            }
            if (booking.bookingCode.isNotBlank()) {
                add(getString(R.string.inbox_booking_code, booking.bookingCode))
            }
        }

        val actionLabelRes = if (notice.kind == NoticeKind.REVIEW_PROMPT) {
            R.string.inbox_review_action
        } else {
            R.string.inbox_view_detail
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(notice.title)
            .setMessage(details.joinToString("\n"))
            .setNegativeButton(R.string.voyager_close, null)
            .setPositiveButton(actionLabelRes) { _, _ ->
                startActivity(
                    BookingDetailActivity.createIntent(
                        context = this,
                        booking = booking,
                        isDemoBooking = false,
                        isRecurringPackage = notice.isRecurringPackage
                    )
                )
            }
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
                val (iconRes, tintColorRes) = iconAndColorFor(notice.kind)
                noticeIcon.setImageResource(iconRes)
                noticeIcon.imageTintList = root.context.getColorStateList(tintColorRes)
                noticeTitle.setText(notice.title)
                noticeBody.text = notice.body.ifBlank {
                    root.context.getString(R.string.inbox_facility)
                }
                noticeUnread.isVisible = notice.unread
                root.setOnClickListener { open(notice) }
            }
        }

        private fun iconAndColorFor(kind: NoticeKind): Pair<Int, Int> = when (kind) {
            NoticeKind.BOOKING_CONFIRMED ->
                R.drawable.ic_status_checked to R.color.booking_status_confirmed_text
            NoticeKind.BOOKING_COMPLETED ->
                R.drawable.ic_status_checked to R.color.booking_status_completed_text
            NoticeKind.BOOKING_CANCELLED ->
                R.drawable.ic_status_cancelled to R.color.booking_status_cancelled_text
            NoticeKind.PAYMENT_PAID ->
                R.drawable.ic_cash to R.color.night_accent
            NoticeKind.RECURRING_CONFIRMED ->
                R.drawable.ic_repeat to R.color.booking_status_confirmed_text
            NoticeKind.RECURRING_COMPLETED ->
                R.drawable.ic_repeat to R.color.booking_status_completed_text
            NoticeKind.RECURRING_CANCELLED ->
                R.drawable.ic_repeat to R.color.booking_status_cancelled_text
            NoticeKind.REVIEW_PROMPT ->
                R.drawable.ic_star to R.color.night_warning
            NoticeKind.REVIEW_THANKS ->
                R.drawable.ic_star to R.color.booking_status_confirmed_text
        }
    }
}
