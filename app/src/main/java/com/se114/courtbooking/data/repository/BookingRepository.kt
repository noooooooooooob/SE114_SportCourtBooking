package com.se114.courtbooking.data.repository

import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.QuerySnapshot
import com.se114.courtbooking.data.model.Booking
import com.se114.courtbooking.data.model.Court
import com.se114.courtbooking.data.model.RecurringBooking
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.random.Random

data class RecurringConflict(
    val dateIso: String,
    val timeRange: String
)

/** Kết quả tạo gói lịch cố định: kèm danh sách buổi con để hẹn thông báo cho từng buổi. */
data class RecurringBookingResult(
    val summaryBooking: Booking,
    val childBookings: List<Booking>
)

/** Both snapshots come from the same customer query pair. No additional reads per week. */
internal data class CustomerSchedule(
    val bookings: List<Booking>,
    val packages: List<RecurringBooking>
)

class BookingRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    fun getActiveCourts(facilityId: String?): Task<List<Court>> {
        if (facilityId.isNullOrBlank()) {
            return Tasks.forResult(defaultCourts("demo"))
        }
        return firestore.collection(COLLECTION_COURTS)
            .whereEqualTo("facilityId", facilityId)
            .whereEqualTo("status", STATUS_ACTIVE)
            .get()
            .continueWith { task ->
                if (!task.isSuccessful) {
                    return@continueWith defaultCourts(facilityId)
                }
                val courts = task.result.documents.mapNotNull { doc ->
                    doc.toObject(Court::class.java)?.apply {
                        id = id.ifBlank { doc.id }
                    }
                }.sortedBy { it.name }
                if (courts.isEmpty()) defaultCourts(facilityId) else courts
            }
    }

    fun getOccupiedSlotsForDate(courtId: String, dateIso: String): Task<Set<String>> {
        if (courtId.isBlank() || dateIso.isBlank()) {
            return Tasks.forResult(emptySet())
        }
        val weekday = weekdayCodeForIso(dateIso) ?: return Tasks.forResult(emptySet())

        val singleTask = firestore.collection(COLLECTION_BOOKINGS)
            .whereEqualTo("courtId", courtId)
            .whereEqualTo("bookingDate", dateIso)
            .get()

        val recurringTask = firestore.collection(COLLECTION_RECURRING_BOOKINGS)
            .whereEqualTo("courtId", courtId)
            .whereArrayContains("daysOfWeek", weekday)
            .get()

        return Tasks.whenAllSuccess<QuerySnapshot>(singleTask, recurringTask)
            .continueWith { task ->
                if (!task.isSuccessful) {
                    throw task.exception ?: IllegalStateException("Không thể tải lịch trống")
                }
                val snapshots = task.result
                val bookingsSnap = snapshots[0]
                val recurringSnap = snapshots[1]

                val occupied = mutableSetOf<String>()

                bookingsSnap.documents.forEach { doc ->
                    val status = doc.getString("status").orEmpty()
                    if (status in BLOCKING_STATUSES) {
                        val start = doc.getString("startTime").orEmpty()
                        val end = doc.getString("endTime").orEmpty()
                        occupied.addAll(expandSlotStarts(start, end))
                    }
                }

                recurringSnap.documents.forEach { doc ->
                    val recurring = doc.toObject(RecurringBooking::class.java) ?: return@forEach
                    if (recurring.status in BLOCKING_STATUSES &&
                        recurring.startDate.isNotBlank() &&
                        recurring.endDate.isNotBlank() &&
                        dateIso >= recurring.startDate &&
                        dateIso <= recurring.endDate
                    ) {
                        occupied.addAll(expandSlotStarts(recurring.startTime, recurring.endTime))
                    }
                }

                occupied
            }
    }

    fun checkRecurringConflicts(
        courtId: String,
        daysOfWeek: List<String>,
        startDateIso: String,
        endDateIso: String,
        startTime: String,
        endTime: String
    ): Task<List<RecurringConflict>> {
        if (courtId.isBlank() || daysOfWeek.isEmpty()) {
            return Tasks.forResult(emptyList())
        }
        val start = runCatching { LocalDate.parse(startDateIso) }.getOrNull()
            ?: return Tasks.forResult(emptyList())
        val end = runCatching { LocalDate.parse(endDateIso) }.getOrNull()
            ?: return Tasks.forResult(emptyList())
        if (end.isBefore(start)) return Tasks.forResult(emptyList())

        val singleTask = firestore.collection(COLLECTION_BOOKINGS)
            .whereEqualTo("courtId", courtId)
            .get()

        val recurringTask = firestore.collection(COLLECTION_RECURRING_BOOKINGS)
            .whereEqualTo("courtId", courtId)
            .get()

        return Tasks.whenAllSuccess<QuerySnapshot>(singleTask, recurringTask)
            .continueWith { task ->
                if (!task.isSuccessful) {
                    throw task.exception ?: IllegalStateException("Không thể kiểm tra trùng lịch")
                }
                val bookingsSnap = task.result[0]
                val recurringSnap = task.result[1]

                val activeBookings = bookingsSnap.documents.mapNotNull {
                    it.toObject(Booking::class.java)
                }.filter { it.status in BLOCKING_STATUSES }

                val activeRecurring = recurringSnap.documents.mapNotNull {
                    it.toObject(RecurringBooking::class.java)
                }.filter { it.status in BLOCKING_STATUSES }

                val selectedWeekdays = daysOfWeek.toSet()
                val conflicts = mutableListOf<RecurringConflict>()
                var cursor = start
                while (!cursor.isAfter(end)) {
                    val dateIso = cursor.toString()
                    val code = weekdayCodeForDayOfWeek(cursor.dayOfWeek)
                    if (code in selectedWeekdays) {
                        val hitSingle = activeBookings.firstOrNull { b ->
                            b.bookingDate == dateIso &&
                                intervalsOverlap(startTime, endTime, b.startTime, b.endTime)
                        }
                        if (hitSingle != null) {
                            conflicts.add(
                                RecurringConflict(dateIso, "${hitSingle.startTime} - ${hitSingle.endTime}")
                            )
                        } else {
                            val hitRecurring = activeRecurring.firstOrNull { r ->
                                dateIso >= r.startDate &&
                                    dateIso <= r.endDate &&
                                    code in r.daysOfWeek &&
                                    intervalsOverlap(startTime, endTime, r.startTime, r.endTime)
                            }
                            if (hitRecurring != null) {
                                conflicts.add(
                                    RecurringConflict(
                                        dateIso,
                                        "${hitRecurring.startTime} - ${hitRecurring.endTime}"
                                    )
                                )
                            }
                        }
                    }
                    cursor = cursor.plusDays(1)
                }
                conflicts
            }
    }

    fun getOccupiedSlotsForRecurring(
        courtId: String,
        daysOfWeek: List<String>,
        startDateIso: String,
        endDateIso: String
    ): Task<Set<String>> {
        if (courtId.isBlank() || daysOfWeek.isEmpty()) {
            return Tasks.forResult(emptySet())
        }
        val start = runCatching { LocalDate.parse(startDateIso) }.getOrNull()
            ?: return Tasks.forResult(emptySet())
        val end = runCatching { LocalDate.parse(endDateIso) }.getOrNull()
            ?: return Tasks.forResult(emptySet())
        if (end.isBefore(start)) return Tasks.forResult(emptySet())

        val singleTask = firestore.collection(COLLECTION_BOOKINGS)
            .whereEqualTo("courtId", courtId)
            .get()

        val recurringTask = firestore.collection(COLLECTION_RECURRING_BOOKINGS)
            .whereEqualTo("courtId", courtId)
            .get()

        return Tasks.whenAllSuccess<QuerySnapshot>(singleTask, recurringTask)
            .continueWith { task ->
                if (!task.isSuccessful) {
                    throw task.exception ?: IllegalStateException("Không thể tải lịch trống")
                }
                val activeBookings = task.result[0].documents.mapNotNull {
                    it.toObject(Booking::class.java)
                }.filter { it.status in BLOCKING_STATUSES }

                val activeRecurring = task.result[1].documents.mapNotNull {
                    it.toObject(RecurringBooking::class.java)
                }.filter { it.status in BLOCKING_STATUSES }

                val selectedWeekdays = daysOfWeek.toSet()
                val occupied = mutableSetOf<String>()
                var cursor = start
                while (!cursor.isAfter(end)) {
                    val dateIso = cursor.toString()
                    val code = weekdayCodeForDayOfWeek(cursor.dayOfWeek)
                    if (code in selectedWeekdays) {
                        activeBookings.filter { it.bookingDate == dateIso }.forEach { b ->
                            occupied.addAll(expandSlotStarts(b.startTime, b.endTime))
                        }
                        activeRecurring.filter { r ->
                            dateIso >= r.startDate && dateIso <= r.endDate && code in r.daysOfWeek
                        }.forEach { r ->
                            occupied.addAll(expandSlotStarts(r.startTime, r.endTime))
                        }
                    }
                    cursor = cursor.plusDays(1)
                }
                occupied
            }
    }

    fun createSingleBooking(
        customerId: String,
        facilityId: String,
        facilityName: String,
        courtId: String,
        courtName: String,
        bookingDateIso: String,
        startTime: String,
        endTime: String,
        durationHours: Double,
        courtPrice: Double,
        totalAmount: Double,
        paymentStatus: String,
        status: String = STATUS_CONFIRMED,
        bookingCode: String = generateBookingCode("BK")
    ): Task<Booking> {
        validateSingleBookingRequest(
            customerId = customerId,
            facilityId = facilityId,
            courtId = courtId,
            bookingDateIso = bookingDateIso,
            startTime = startTime,
            endTime = endTime,
            durationHours = durationHours,
            courtPrice = courtPrice,
            totalAmount = totalAmount,
            status = status
        )?.let { error ->
            return Tasks.forException(IllegalArgumentException(error))
        }

        return getOccupiedSlotsForDate(courtId, bookingDateIso).onSuccessTask { occupied ->
            val requested = expandSlotStarts(startTime, endTime)
            if (requested.any { it in occupied }) {
                throw IllegalStateException("Khung giờ bạn chọn đã có người đặt. Vui lòng chọn giờ khác.")
            }

            val bookingRef = firestore.collection(COLLECTION_BOOKINGS).document()
            val booking = Booking(
                id = bookingRef.id,
                bookingCode = bookingCode,
                customerId = customerId,
                facilityId = facilityId,
                facilityName = facilityName,
                courtId = courtId,
                courtName = courtName,
                bookingDate = bookingDateIso,
                startTime = startTime,
                endTime = endTime,
                durationHours = durationHours,
                courtPrice = courtPrice,
                totalAmount = totalAmount,
                status = status,
                paymentStatus = paymentStatus,
                recurringBookingId = null,
                createdAt = Timestamp.now()
            )
            bookingRef.set(booking).continueWith { setTask ->
                if (!setTask.isSuccessful) {
                    throw setTask.exception ?: IllegalStateException("Không thể lưu đơn đặt sân")
                }
                booking
            }
        }
    }

    fun createRecurringBooking(
        customerId: String,
        facilityId: String,
        facilityName: String,
        courtId: String,
        courtName: String,
        daysOfWeek: List<String>,
        startDateIso: String,
        endDateIso: String,
        startTime: String,
        endTime: String,
        durationHours: Double,
        courtPrice: Double,
        pricePerSession: Double,
        totalAmount: Double,
        paymentStatus: String,
        status: String = STATUS_CONFIRMED,
        bookingCode: String = generateBookingCode("RC")
    ): Task<RecurringBookingResult> {
        validateRecurringBookingRequest(
            customerId = customerId,
            facilityId = facilityId,
            courtId = courtId,
            daysOfWeek = daysOfWeek,
            startDateIso = startDateIso,
            endDateIso = endDateIso,
            startTime = startTime,
            endTime = endTime,
            durationHours = durationHours,
            courtPrice = courtPrice,
            pricePerSession = pricePerSession,
            totalAmount = totalAmount,
            status = status
        )?.let { error ->
            return Tasks.forException(IllegalArgumentException(error))
        }

        return checkRecurringConflicts(
            courtId, daysOfWeek, startDateIso, endDateIso, startTime, endTime
        ).onSuccessTask { conflicts ->
            if (conflicts.isNotEmpty()) {
                val sample = conflicts.take(3).joinToString(", ") { formatIsoToDisplay(it.dateIso) }
                throw IllegalStateException("Khung giờ bị trùng lịch vào ngày: $sample")
            }

            val recurringRef = firestore.collection(COLLECTION_RECURRING_BOOKINGS).document()
            val now = Timestamp.now()

            val sessionDates = expandRecurringSessionDates(daysOfWeek, startDateIso, endDateIso)
            val batch = firestore.batch()
            val childBookingIds = mutableListOf<String>()
            val childBookings = mutableListOf<Booking>()

            sessionDates.forEachIndexed { index, dateIso ->
                val childRef = firestore.collection(COLLECTION_BOOKINGS).document()
                childBookingIds.add(childRef.id)
                val childBooking = Booking(
                    id = childRef.id,
                    bookingCode = "$bookingCode-${index + 1}",
                    customerId = customerId,
                    facilityId = facilityId,
                    facilityName = facilityName,
                    courtId = courtId,
                    courtName = courtName,
                    bookingDate = dateIso,
                    startTime = startTime,
                    endTime = endTime,
                    durationHours = durationHours,
                    courtPrice = courtPrice,
                    totalAmount = pricePerSession,
                    status = status,
                    paymentStatus = paymentStatus,
                    recurringBookingId = recurringRef.id,
                    createdAt = now
                )
                childBookings.add(childBooking)
                batch.set(childRef, childBooking)
            }

            val recurring = RecurringBooking(
                id = recurringRef.id,
                bookingCode = bookingCode,
                customerId = customerId,
                facilityId = facilityId,
                facilityName = facilityName,
                courtId = courtId,
                courtName = courtName,
                daysOfWeek = daysOfWeek,
                startTime = startTime,
                endTime = endTime,
                startDate = startDateIso,
                endDate = endDateIso,
                pricePerSession = pricePerSession,
                totalAmount = totalAmount,
                status = status,
                bookingIds = childBookingIds,
                createdAt = now,
                discountPercent = if (courtPrice * durationHours > 0)
                    ((courtPrice * durationHours - pricePerSession) / (courtPrice * durationHours) * 100)
                        .coerceIn(0.0, 100.0) else 0.0,
                discountAmount = ((courtPrice * durationHours - pricePerSession) * sessionDates.size).coerceAtLeast(0.0)
            )
            batch.set(recurringRef, recurring)

            val summaryBooking = Booking(
                id = recurringRef.id,
                bookingCode = bookingCode,
                customerId = customerId,
                facilityId = facilityId,
                facilityName = facilityName,
                courtId = courtId,
                courtName = courtName,
                bookingDate = weekdaysDisplayLabel(daysOfWeek),
                startTime = startTime,
                endTime = endTime,
                durationHours = durationHours,
                courtPrice = pricePerSession,
                totalAmount = totalAmount,
                status = status,
                paymentStatus = paymentStatus,
                recurringBookingId = recurringRef.id,
                createdAt = now
            )

            batch.commit().continueWith { commitTask ->
                if (!commitTask.isSuccessful) {
                    throw commitTask.exception ?: IllegalStateException("Không thể lưu lịch cố định")
                }
                RecurringBookingResult(summaryBooking = summaryBooking, childBookings = childBookings)
            }
        }
    }

    /** Nạp danh sách đặt sân lẻ và gói lịch cố định của khách hàng, đồng bộ trạng thái hoàn thành. */
    internal fun loadCustomerSchedule(uid: String): Task<CustomerSchedule> {
        val bookingsTask = firestore.collection(COLLECTION_BOOKINGS)
            .whereEqualTo("customerId", uid)
            .get()
        val recurringTask = firestore.collection(COLLECTION_RECURRING_BOOKINGS)
            .whereEqualTo("customerId", uid)
            .get()

        return Tasks.whenAllSuccess<QuerySnapshot>(bookingsTask, recurringTask)
            .continueWith { task ->
                if (!task.isSuccessful) {
                    throw task.exception ?: IllegalStateException("Không thể tải lịch đặt")
                }
                val bookingsSnap = task.result[0]
                val recurringSnap = task.result[1]

                val rawBookings = bookingsSnap.documents.mapNotNull { doc ->
                    doc.toObject(Booking::class.java)?.apply { id = doc.id }
                }
                val rawRecurring = recurringSnap.documents.mapNotNull { doc ->
                    doc.toObject(RecurringBooking::class.java)?.apply { id = id.ifBlank { doc.id } }
                }

                val batch = firestore.batch()
                var hasUpdates = false

                val syncedBookings = rawBookings.map { booking ->
                    if ((booking.status == STATUS_CONFIRMED || booking.status == STATUS_PENDING) &&
                        isSlotEnded(booking.bookingDate, booking.endTime)
                    ) {
                        if (booking.id.isNotBlank()) {
                            batch.update(firestore.collection(COLLECTION_BOOKINGS).document(booking.id), "status", STATUS_COMPLETED)
                            hasUpdates = true
                        }
                        booking.copy(status = STATUS_COMPLETED)
                    } else {
                        booking
                    }
                }

                val syncedRecurring = rawRecurring.map { rec ->
                    if ((rec.status == STATUS_CONFIRMED || rec.status == STATUS_PENDING) &&
                        rec.endDate.isNotBlank() &&
                        isSlotEnded(rec.endDate, rec.endTime)
                    ) {
                        batch.update(firestore.collection(COLLECTION_RECURRING_BOOKINGS).document(rec.id), "status", STATUS_COMPLETED)
                        hasUpdates = true
                        rec.copy(status = STATUS_COMPLETED)
                    } else {
                        rec
                    }
                }

                if (hasUpdates) {
                    batch.commit()
                }

                CustomerSchedule(syncedBookings, syncedRecurring)
            }
    }

    /** Chuyển các lịch đã xác nhận sang COMPLETED nếu đã qua thời gian chơi. */
    fun syncCompletedBookings(uid: String, bookings: List<Booking>): Task<List<Booking>> {
        val activeRecurringIds = bookings
            .filter { (it.status == STATUS_CONFIRMED || it.status == STATUS_PENDING) && !it.recurringBookingId.isNullOrBlank() }
            .mapNotNull { it.recurringBookingId }
            .toSet()

        val recurringLookup: Task<Map<String, RecurringBooking>> = if (activeRecurringIds.isEmpty()) {
            Tasks.forResult(emptyMap())
        } else {
            firestore.collection(COLLECTION_RECURRING_BOOKINGS)
                .whereEqualTo("customerId", uid)
                .get()
                .continueWith { task ->
                    if (!task.isSuccessful) return@continueWith emptyMap()
                    task.result.documents.mapNotNull { doc ->
                        doc.toObject(RecurringBooking::class.java)?.apply { id = id.ifBlank { doc.id } }
                    }.associateBy { it.id }
                }
        }

        return recurringLookup.continueWith { task ->
            val recurringById = task.result ?: emptyMap()
            val batch = firestore.batch()
            var hasUpdates = false
            val completedRecurringIds = mutableSetOf<String>()

            val synced = bookings.map { booking ->
                if (booking.status != STATUS_CONFIRMED && booking.status != STATUS_PENDING) {
                    return@map booking
                }
                val recurringId = booking.recurringBookingId
                val expired = if (recurringId.isNullOrBlank()) {
                    isSlotEnded(booking.bookingDate, booking.endTime)
                } else {
                    val rec = recurringById[recurringId]
                    rec != null && isSlotEnded(rec.endDate, rec.endTime.ifBlank { booking.endTime })
                }

                if (expired) {
                    if (booking.id.isNotBlank()) {
                        batch.update(firestore.collection(COLLECTION_BOOKINGS).document(booking.id), "status", STATUS_COMPLETED)
                        hasUpdates = true
                    }
                    if (!recurringId.isNullOrBlank() && completedRecurringIds.add(recurringId)) {
                        batch.update(
                            firestore.collection(COLLECTION_RECURRING_BOOKINGS).document(recurringId),
                            "status",
                            STATUS_COMPLETED
                        )
                        hasUpdates = true
                    }
                    booking.copy(status = STATUS_COMPLETED)
                } else {
                    booking
                }
            }

            if (hasUpdates) {
                batch.commit()
            }
            synced
        }
    }

    companion object {
        private const val COLLECTION_COURTS = "courts"
        private const val COLLECTION_BOOKINGS = "bookings"
        private const val COLLECTION_RECURRING_BOOKINGS = "recurring_bookings"
        private const val STATUS_ACTIVE = "ACTIVE"
        private const val STATUS_PENDING = "PENDING"
        private const val STATUS_CONFIRMED = "CONFIRMED"
        private const val STATUS_COMPLETED = "COMPLETED"
        private val BLOCKING_STATUSES = setOf("PENDING", "CONFIRMED")
        private val VALID_WEEKDAYS = setOf("T2", "T3", "T4", "T5", "T6", "T7", "CN")
        private val VIETNAM_ZONE: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")

        fun isSlotStarted(
            dateStr: String,
            startTimeStr: String,
            now: LocalDateTime = LocalDateTime.now(VIETNAM_ZONE)
        ): Boolean {
            val date = parseFlexibleDate(dateStr) ?: return false
            val minutes = timeToMinutes(startTimeStr) ?: return false
            val startDateTime = if (minutes >= 24 * 60) {
                LocalDateTime.of(date.plusDays(1), LocalTime.MIDNIGHT)
            } else {
                LocalDateTime.of(date, LocalTime.of(minutes / 60, minutes % 60))
            }
            return !now.isBefore(startDateTime)
        }

        fun validateSingleBookingRequest(
            customerId: String,
            facilityId: String,
            courtId: String,
            bookingDateIso: String,
            startTime: String,
            endTime: String,
            durationHours: Double,
            courtPrice: Double,
            totalAmount: Double,
            status: String = STATUS_CONFIRMED,
            now: LocalDateTime = LocalDateTime.now(VIETNAM_ZONE)
        ): String? {
            if (customerId.isBlank()) return "Vui lòng đăng nhập để đặt sân."
            if (facilityId.isBlank() || courtId.isBlank()) return "Thông tin sân không hợp lệ."
            if (status !in BLOCKING_STATUSES) return "Trạng thái đặt sân không hợp lệ."
            val date = parseFlexibleDate(bookingDateIso) ?: return "Ngày đặt sân không hợp lệ."
            val today = now.toLocalDate()
            if (date.isBefore(today)) return "Không thể đặt sân cho ngày trong quá khứ."

            val startMin = timeToMinutes(startTime) ?: return "Giờ bắt đầu không hợp lệ."
            val endMin = timeToMinutes(endTime) ?: return "Giờ kết thúc không hợp lệ."
            if (endMin <= startMin) return "Giờ kết thúc phải sau giờ bắt đầu."
            if (date == today && startMin <= now.hour * 60 + now.minute) {
                return "Khung giờ này đã qua. Vui lòng chọn khung giờ khác."
            }
            if (durationHours <= 0.0 || courtPrice < 0.0 || totalAmount <= 0.0) {
                return "Thời lượng hoặc chi phí đặt sân không hợp lệ."
            }
            return null
        }

        fun validateRecurringBookingRequest(
            customerId: String,
            facilityId: String,
            courtId: String,
            daysOfWeek: List<String>,
            startDateIso: String,
            endDateIso: String,
            startTime: String,
            endTime: String,
            durationHours: Double,
            courtPrice: Double,
            pricePerSession: Double,
            totalAmount: Double,
            status: String = STATUS_CONFIRMED,
            now: LocalDateTime = LocalDateTime.now(VIETNAM_ZONE)
        ): String? {
            if (customerId.isBlank()) return "Vui lòng đăng nhập để đặt lịch cố định."
            if (facilityId.isBlank() || courtId.isBlank()) return "Thông tin sân không hợp lệ."
            if (status !in BLOCKING_STATUSES) return "Trạng thái đặt lịch không hợp lệ."
            if (daysOfWeek.isEmpty() || daysOfWeek.any { it !in VALID_WEEKDAYS }) {
                return "Vui lòng chọn thứ hợp lệ trong tuần."
            }
            val startDate = parseFlexibleDate(startDateIso) ?: return "Ngày bắt đầu không hợp lệ."
            val endDate = parseFlexibleDate(endDateIso) ?: return "Ngày kết thúc không hợp lệ."
            val today = now.toLocalDate()
            if (startDate.isBefore(today)) return "Ngày bắt đầu không được nằm trong quá khứ."
            if (endDate.isBefore(startDate)) return "Ngày kết thúc phải sau hoặc bằng ngày bắt đầu."

            val startMin = timeToMinutes(startTime) ?: return "Giờ bắt đầu không hợp lệ."
            val endMin = timeToMinutes(endTime) ?: return "Giờ kết thúc không hợp lệ."
            if (endMin <= startMin) return "Giờ kết thúc phải sau giờ bắt đầu."

            val sessionDates = expandRecurringSessionDates(daysOfWeek, startDate.toString(), endDate.toString())
            if (sessionDates.isEmpty()) return "Khoảng ngày áp dụng không có buổi nào trùng thứ đã chọn."
            val firstSessionDate = parseFlexibleDate(sessionDates.first())
            if (firstSessionDate == today && startMin <= now.hour * 60 + now.minute) {
                return "Buổi đầu tiên hôm nay đã qua giờ đặt. Vui lòng chọn từ ngày mai hoặc đổi khung giờ."
            }
            if (durationHours <= 0.0 || courtPrice < 0.0 || pricePerSession <= 0.0 || totalAmount <= 0.0) {
                return "Thời lượng hoặc chi phí đặt lịch không hợp lệ."
            }
            return null
        }

        fun isSlotEnded(dateStr: String, endTimeStr: String): Boolean {
            val date = parseFlexibleDate(dateStr) ?: return false
            val minutes = timeToMinutes(endTimeStr) ?: return false
            val endDateTime = if (minutes == 24 * 60) {
                LocalDateTime.of(date.plusDays(1), LocalTime.MIDNIGHT)
            } else {
                LocalDateTime.of(date, LocalTime.of(minutes / 60, minutes % 60))
            }
            return !LocalDateTime.now(VIETNAM_ZONE).isBefore(endDateTime)
        }

        internal fun parseFlexibleDate(value: String): LocalDate? =
            runCatching { LocalDate.parse(value) }.getOrNull()
                ?: runCatching {
                    LocalDate.parse(value, DateTimeFormatter.ofPattern("d/M/yyyy"))
                }.getOrNull()

        fun defaultCourts(facilityId: String): List<Court> = (1..4).map { number ->
            Court(
                id = "${facilityId}_$number",
                facilityId = facilityId,
                name = "Sân ${number.toString().padStart(2, '0')}",
                courtType = "STANDARD_INDOOR",
                status = STATUS_ACTIVE
            )
        }

        fun generateBookingCode(prefix: String): String {
            val datePart = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE)
            val rand = Random.nextInt(100, 999)
            return "$prefix$datePart$rand"
        }

        fun weekdayCodeForIso(dateIso: String): String? {
            val date = runCatching { LocalDate.parse(dateIso) }.getOrNull() ?: return null
            return weekdayCodeForDayOfWeek(date.dayOfWeek)
        }

        fun weekdayCodeForDayOfWeek(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
            DayOfWeek.MONDAY -> "T2"
            DayOfWeek.TUESDAY -> "T3"
            DayOfWeek.WEDNESDAY -> "T4"
            DayOfWeek.THURSDAY -> "T5"
            DayOfWeek.FRIDAY -> "T6"
            DayOfWeek.SATURDAY -> "T7"
            DayOfWeek.SUNDAY -> "CN"
        }

        fun weekdaysDisplayLabel(codes: List<String>): String {
            val labels = codes.mapNotNull {
                when (it) {
                    "T2" -> "Thứ 2"
                    "T3" -> "Thứ 3"
                    "T4" -> "Thứ 4"
                    "T5" -> "Thứ 5"
                    "T6" -> "Thứ 6"
                    "T7" -> "Thứ 7"
                    "CN" -> "Chủ nhật"
                    else -> null
                }
            }
            return if (labels.isEmpty()) "" else labels.joinToString(" và ") + " hằng tuần"
        }

        fun formatIsoToDisplay(dateIso: String): String {
            val date = runCatching { LocalDate.parse(dateIso) }.getOrNull() ?: return dateIso
            return date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
        }

        fun expandRecurringSessionDates(
            daysOfWeek: List<String>,
            startDateIso: String,
            endDateIso: String
        ): List<String> {
            val start = runCatching { LocalDate.parse(startDateIso) }.getOrNull() ?: return emptyList()
            val end = runCatching { LocalDate.parse(endDateIso) }.getOrNull() ?: return emptyList()
            if (end.isBefore(start) || daysOfWeek.isEmpty()) return emptyList()

            val selected = daysOfWeek.toSet()
            val dates = mutableListOf<String>()
            var cursor = start
            while (!cursor.isAfter(end)) {
                if (weekdayCodeForDayOfWeek(cursor.dayOfWeek) in selected) {
                    dates.add(cursor.toString())
                }
                cursor = cursor.plusDays(1)
            }
            return dates
        }

        fun durationHours(startTime: String, endTime: String): Double {
            val s = timeToMinutes(startTime) ?: return 0.0
            val e = timeToMinutes(endTime) ?: return 0.0
            if (e <= s) return 0.0
            return (e - s) / 60.0
        }

        fun timeToMinutes(time: String): Int? {
            if (time == "24:00") return 24 * 60
            val parts = time.split(":")
            if (parts.size != 2) return null
            val h = parts[0].toIntOrNull() ?: return null
            val m = parts[1].toIntOrNull() ?: return null
            if (h !in 0..23 || m !in 0..59) return null
            return h * 60 + m
        }

        fun expandSlotStarts(startTime: String, endTime: String): List<String> {
            val startMin = timeToMinutes(startTime) ?: return emptyList()
            val endMin = timeToMinutes(endTime) ?: return emptyList()
            if (endMin <= startMin) return emptyList()

            val result = mutableListOf<String>()
            var cur = (startMin / 30) * 30
            while (cur < endMin) {
                val h = cur / 60
                val m = cur % 60
                result.add("%02d:%02d".format(h, m))
                cur += 30
            }
            return result
        }

        fun intervalsOverlap(startA: String, endA: String, startB: String, endB: String): Boolean {
            val a1 = timeToMinutes(startA) ?: return false
            val a2 = timeToMinutes(endA) ?: return false
            val b1 = timeToMinutes(startB) ?: return false
            val b2 = timeToMinutes(endB) ?: return false
            return a1 < b2 && b1 < a2
        }
    }
}
