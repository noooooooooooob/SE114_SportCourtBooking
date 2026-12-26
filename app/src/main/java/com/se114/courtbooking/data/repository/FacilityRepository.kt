package com.se114.courtbooking.data.repository

import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import com.se114.courtbooking.data.model.Court
import com.se114.courtbooking.data.model.Facility

class FacilityRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val functions: FirebaseFunctions = FirebaseFunctions.getInstance("asia-southeast1")
) {
    fun createFacility(facility: Facility, courtCount: Int): Task<Void> {
        require(courtCount in 1..MAX_COURTS)
        val facilityRef = firestore.collection("facilities").document()
        val batch = firestore.batch()
        batch.set(facilityRef, facility.copy(id = facilityRef.id).toFirestore())
        for (number in 1..courtCount) {
            val courtId = "${facilityRef.id}_$number"
            val court = Court(
                id = courtId,
                facilityId = facilityRef.id,
                name = "Sân ${number.toString().padStart(2, '0')}"
            )
            batch.set(firestore.collection("courts").document(courtId), court)
        }
        return batch.commit()
    }

    fun getActiveFacilities(): Task<List<Facility>> =
        firestore.collection("facilities")
            .whereEqualTo("status", "ACTIVE")
            .get()
            .continueWithTask { task ->
                if (!task.isSuccessful) {
                    return@continueWithTask Tasks.forException<List<Facility>>(
                        task.exception ?: IllegalStateException("Không tải được danh sách cơ sở")
                    )
                }
                val facilities = task.result.documents.mapNotNull { document ->
                    document.data?.let { Facility.fromDocument(document.id, it) }
                }
                if (facilities.isEmpty()) return@continueWithTask Tasks.forResult(facilities)

                // Reviews are the source of truth, including edits to existing reviews.
                val ratings = facilities.map { facility ->
                    firestore.collection("reviews")
                        .whereEqualTo("facilityId", facility.id)
                        .get()
                        .continueWith { reviewTask ->
                            if (!reviewTask.isSuccessful) return@continueWith facility
                            val values = reviewTask.result.documents.mapNotNull {
                                (it.get("rating") as? Number)?.toDouble()?.takeIf { rating -> rating in 1.0..5.0 }
                            }
                            facility.copy(
                                ratingAvg = if (values.isEmpty()) 0.0 else kotlin.math.round(values.average() * 10) / 10,
                                ratingCount = values.size
                            )
                        }
                }
                Tasks.whenAllSuccess<Facility>(ratings).continueWith { results ->
                    results.result.toList()
                }
            }

    fun getAvailableFacilityIds(date: String, facilities: List<Facility>): Task<Set<String>> =
        getAvailableFacilityIdsForSlots(dateIso = date, ranges = emptyList(), facilities = facilities)

    fun getAvailableFacilityIdsForSlots(
        dateIso: String,
        ranges: List<Pair<String, String>>,
        facilities: List<Facility>,
        matchWholeRange: Boolean = true
    ): Task<Set<String>> {
        val validRanges = ranges.mapNotNull { (startTime, endTime) ->
            val reqStart = BookingRepository.timeToMinutes(startTime) ?: return@mapNotNull null
            val reqEnd = BookingRepository.timeToMinutes(endTime) ?: return@mapNotNull null
            if (reqEnd <= reqStart) null else Triple(startTime, endTime, reqStart to reqEnd)
        }
        if (ranges.isNotEmpty() && validRanges.isEmpty()) return Tasks.forResult(emptySet())

        val courtsTask = firestore.collection("courts")
            .whereEqualTo("status", "ACTIVE")
            .get()
        val bookingsTask = firestore.collection("bookings")
            .whereEqualTo("bookingDate", dateIso)
            .get()
        val weekday = BookingRepository.weekdayCodeForIso(dateIso)
        val recurringTask = if (weekday != null) {
            firestore.collection("recurring_bookings")
                .whereArrayContains("daysOfWeek", weekday)
                .get()
        } else {
            null
        }

        val tasks = listOfNotNull(courtsTask, bookingsTask, recurringTask)
        return Tasks.whenAllComplete(tasks).continueWith {
            if (!courtsTask.isSuccessful || !bookingsTask.isSuccessful) {
                throw courtsTask.exception ?: bookingsTask.exception
                    ?: IllegalStateException("Không thể kiểm tra khung giờ trống")
            }

            val courtsByFacility = courtsTask.result.documents.mapNotNull { doc ->
                val court = doc.toObject(Court::class.java)?.apply { id = id.ifBlank { doc.id } }
                court?.takeIf { it.facilityId.isNotBlank() }
            }.groupBy { it.facilityId }

            val blockingStatuses = setOf("PENDING", "CONFIRMED")
            val bookingsByCourt = mutableMapOf<String, MutableList<Pair<String, String>>>()

            bookingsTask.result.documents.forEach { doc ->
                val status = doc.getString("status") ?: return@forEach
                if (status !in blockingStatuses) return@forEach
                val courtId = doc.getString("courtId").orEmpty()
                val bStart = doc.getString("startTime").orEmpty()
                val bEnd = doc.getString("endTime").orEmpty()
                if (courtId.isNotBlank() && bStart.isNotBlank() && bEnd.isNotBlank()) {
                    bookingsByCourt.getOrPut(courtId) { mutableListOf() }.add(bStart to bEnd)
                }
            }

            if (recurringTask != null && recurringTask.isSuccessful) {
                recurringTask.result.documents.forEach { doc ->
                    val status = doc.getString("status") ?: return@forEach
                    if (status !in blockingStatuses) return@forEach
                    val recStart = doc.getString("startDate").orEmpty()
                    val recEnd = doc.getString("endDate").orEmpty()
                    if (recStart.isNotBlank() && dateIso < recStart) return@forEach
                    if (recEnd.isNotBlank() && dateIso > recEnd) return@forEach
                    val courtId = doc.getString("courtId").orEmpty()
                    val rStart = doc.getString("startTime").orEmpty()
                    val rEnd = doc.getString("endTime").orEmpty()
                    if (courtId.isNotBlank() && rStart.isNotBlank() && rEnd.isNotBlank()) {
                        bookingsByCourt.getOrPut(courtId) { mutableListOf() }.add(rStart to rEnd)
                    }
                }
            }

            val vietnamZone = java.time.ZoneId.of("Asia/Ho_Chi_Minh")
            val now = java.time.LocalDateTime.now(vietnamZone)
            val isToday = dateIso == now.toLocalDate().toString()
            val nowMin = now.hour * 60 + now.minute

            facilities.filter { facility ->
                val openMin = BookingRepository.timeToMinutes(facility.openTime) ?: (6 * 60)
                val closeMin = BookingRepository.timeToMinutes(facility.closeTime) ?: (22 * 60)
                // Kiểm tra đúng sân mặc định (sân đầu tiên theo tên) mà màn Đặt sân mở ra.
                val primaryCourt = courtsByFacility[facility.id]
                    ?.sortedBy { it.name }
                    ?.firstOrNull()
                    ?: BookingRepository.defaultCourts(facility.id).first()
                val courtIntervals = bookingsByCourt[primaryCourt.id].orEmpty()

                if (validRanges.isNotEmpty()) {
                    if (matchWholeRange) {
                        validRanges.any { (startTime, endTime, bounds) ->
                            val (reqStart, reqEnd) = bounds
                            reqStart >= openMin &&
                                reqEnd <= closeMin &&
                                courtIntervals.none { (bStart, bEnd) ->
                                    BookingRepository.intervalsOverlap(startTime, endTime, bStart, bEnd)
                                }
                        }
                    } else {
                        validRanges.any { (startTime, endTime, _) ->
                            BookingRepository.expandSlotStarts(startTime, endTime).any { slotStartStr ->
                                val sMin = BookingRepository.timeToMinutes(slotStartStr) ?: return@any false
                                val eMin = sMin + 30
                                val slotEndStr = "%02d:%02d".format(eMin / 60, eMin % 60)
                                sMin >= openMin &&
                                    eMin <= closeMin &&
                                    courtIntervals.none { (bStart, bEnd) ->
                                        BookingRepository.intervalsOverlap(slotStartStr, slotEndStr, bStart, bEnd)
                                    }
                            }
                        }
                    }
                } else {
                    // Chỉ chọn ngày: kiểm tra còn ít nhất 1 khung 30 phút chưa qua và chưa bị đặt.
                    var slotStart = openMin
                    var hasFreeSlot = false
                    while (slotStart + 30 <= closeMin) {
                        val notPast = !isToday || slotStart > nowMin
                        if (notPast) {
                            val sTime = "%02d:%02d".format(slotStart / 60, slotStart % 60)
                            val eTime = "%02d:%02d".format((slotStart + 30) / 60, (slotStart + 30) % 60)
                            val free = courtIntervals.none { (bStart, bEnd) ->
                                BookingRepository.intervalsOverlap(sTime, eTime, bStart, bEnd)
                            }
                            if (free) {
                                hasFreeSlot = true
                                break
                            }
                        }
                        slotStart += 30
                    }
                    hasFreeSlot
                }
            }.map { it.id }.toSet()
        }
    }

    companion object {
        // At most two rule document reads per write and one atomic request.
        const val MAX_COURTS = 9
    }
}
