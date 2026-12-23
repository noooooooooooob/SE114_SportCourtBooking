package com.se114.courtbooking.data.repository

/** Theo dõi thay đổi lịch đặt trong phiên chạy ứng dụng cho từng tài khoản. */
internal object BookingChanges {
    private val revisions = mutableMapOf<String, Long>()

    fun revision(uid: String): Long = revisions[uid] ?: 0L

    fun markChanged(uid: String) {
        revisions[uid] = revision(uid) + 1
    }
}

/** Giữ thông báo gần nhất của một tài khoản để hiển thị ngay khi mở lại. */
internal object BookingNoticeCache {
    private var owner: String? = null
    private var notices: List<BookingNotice>? = null

    fun get(uid: String): List<BookingNotice>? = notices.takeIf { owner == uid }

    fun put(uid: String, items: List<BookingNotice>) {
        owner = uid
        notices = items
    }

    fun clear() {
        owner = null
        notices = null
    }
}
