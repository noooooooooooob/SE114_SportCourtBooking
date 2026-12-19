package com.se114.courtbooking.ui.court

import android.app.Activity
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth
import com.se114.courtbooking.data.model.Court
import com.se114.courtbooking.data.repository.BookingRepository
import com.se114.courtbooking.databinding.ActivityRecurringBookingBinding
import com.se114.courtbooking.databinding.ItemRecurringDayBinding
import com.se114.courtbooking.databinding.ItemTimeSlotBinding
import com.se114.courtbooking.ui.auth.LoginActivity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class RecurringBookingFragment : Fragment() {

    private var _binding: ActivityRecurringBookingBinding? = null
    private val binding get() = _binding!!

    private val repository by lazy { BookingRepository() }
    private val auth by lazy { FirebaseAuth.getInstance() }

    private var facilityId: String = "demo"
    private var facilityName: String = "SmashBadminton Center"
    private var facilityAddress: String = "123 Nguyễn Văn A, Quận 1"
    private var pricePerHour: Double = 80000.0
    private var discounts: Map<Int, Double> = emptyMap()
    private var openTime: String = "06:00"
    private var closeTime: String = "22:00"

    private var courts = listOf<Court>()
    private var selectedCourt: Court? = null
    private var availabilityRequestId = 0
    private var isCheckingConflicts = false

    data class DayOfWeekItem(
        val dayNumber: Int,
        val code: String,
        val shortName: String,
        val fullName: String,
        var isSelected: Boolean = false
    )

    private val daysOfWeek = listOf(
        DayOfWeekItem(Calendar.MONDAY, "T2", "T2", "Thứ 2"),
        DayOfWeekItem(Calendar.TUESDAY, "T3", "T3", "Thứ 3"),
        DayOfWeekItem(Calendar.WEDNESDAY, "T4", "T4", "Thứ 4"),
        DayOfWeekItem(Calendar.THURSDAY, "T5", "T5", "Thứ 5"),
        DayOfWeekItem(Calendar.FRIDAY, "T6", "T6", "Thứ 6"),
        DayOfWeekItem(Calendar.SATURDAY, "T7", "T7", "Thứ 7"),
        DayOfWeekItem(Calendar.SUNDAY, "CN", "CN", "Chủ nhật")
    )

    data class TimeSlot(
        val index: Int,
        val startTime: String,
        val endTime: String,
        var isBooked: Boolean = false,
        var isSelected: Boolean = false
    ) {
        val label: String get() = "$startTime - $endTime"
    }

    private val allSlots = mutableListOf<TimeSlot>()
    private val selectedSlotIndices = sortedSetOf<Int>()
    private lateinit var slotAdapter: SlotAdapter

    private val startDateCal = Calendar.getInstance()
    private val endDateCal = Calendar.getInstance().apply { add(Calendar.MONTH, 1) }
    private var calendarMonth = YearMonth.now()
    private var selectingEnd = false
    private var hasDateRange = false
    private val vietnamZone = ZoneId.of("Asia/Ho_Chi_Minh")

    private val paymentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            requireActivity().finish()
        } else {
            loadSlotAvailability()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        arguments?.let {
            facilityId = it.getString(ARG_FACILITY_ID).orEmpty().ifBlank { "demo" }
            facilityName = it.getString(ARG_FACILITY_NAME) ?: facilityName
            facilityAddress = it.getString(ARG_FACILITY_ADDRESS) ?: facilityAddress
            pricePerHour = it.getDouble(ARG_FACILITY_PRICE, 80000.0)
            openTime = it.getString(ARG_OPEN_TIME).orEmpty().ifBlank { "06:00" }
            closeTime = it.getString(ARG_CLOSE_TIME).orEmpty().ifBlank { "22:00" }
            discounts = it.getBundle(ARG_DISCOUNTS)?.let { bundle ->
                bundle.keySet().mapNotNull { key -> key.toIntOrNull()?.let { it to bundle.getDouble(key) } }.toMap()
            }.orEmpty()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = ActivityRecurringBookingBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupHeader()
        setupDaysOfWeekRow()
        setupTimeSlots()
        setupDateRangePickers()
        loadCourts()
        setupListeners()
        updateSummary()
    }

    private fun setupHeader() {
        binding.tvCourtName.text = facilityName
        binding.tvCourtAddress.text = facilityAddress
        binding.tvCourtPrice.text = "%,.0fđ/giờ".format(pricePerHour)
    }

    private fun loadCourts() {
        courts = BookingRepository.defaultCourts(facilityId)
        selectedCourt = courts.firstOrNull()
        loadSlotAvailability()

        repository.getActiveCourts(facilityId).addOnSuccessListener { loaded ->
            if (!isAdded || _binding == null) return@addOnSuccessListener
            courts = loaded
            selectedCourt = courts.firstOrNull()
            loadSlotAvailability()
        }
    }

    private fun setupDaysOfWeekRow() {
        binding.layoutDaysOfWeek.removeAllViews()
        daysOfWeek.forEach { dayItem ->
            val itemBinding = ItemRecurringDayBinding.inflate(layoutInflater, binding.layoutDaysOfWeek, false)
            itemBinding.tvDayShort.text = dayItem.shortName
            itemBinding.tvDayFull.text = dayItem.fullName

            updateDayItemView(itemBinding, dayItem.isSelected)

            itemBinding.cardDay.setOnClickListener {
                dayItem.isSelected = !dayItem.isSelected
                updateDayItemView(itemBinding, dayItem.isSelected)
                loadSlotAvailability()
                renderMonthCalendar()
                updateSummary()
            }
            binding.layoutDaysOfWeek.addView(itemBinding.root)
        }
    }

    private fun updateDayItemView(b: ItemRecurringDayBinding, isSelected: Boolean) {
        if (isSelected) {
            b.cardDay.setCardBackgroundColor(Color.parseColor("#00B578"))
            b.cardDay.strokeColor = Color.parseColor("#00B578")
            b.tvDayShort.setTextColor(Color.WHITE)
            b.tvDayFull.setTextColor(Color.WHITE)
            b.ivCheckBadge.visibility = View.VISIBLE
        } else {
            b.cardDay.setCardBackgroundColor(Color.WHITE)
            b.cardDay.strokeColor = Color.parseColor("#E5E7EB")
            b.tvDayShort.setTextColor(Color.parseColor("#1F2937"))
            b.tvDayFull.setTextColor(Color.parseColor("#6B7280"))
            b.ivCheckBadge.visibility = View.GONE
        }
    }

    private fun setupTimeSlots() {
        allSlots.clear()
        val openMin = BookingRepository.timeToMinutes(openTime) ?: (6 * 60)
        val closeMin = BookingRepository.timeToMinutes(closeTime) ?: (22 * 60)
        val firstSlot = ((openMin + 29) / 30) * 30

        var cursor = firstSlot
        var idx = 0
        while (cursor + 30 <= closeMin) {
            val startStr = "%02d:%02d".format(cursor / 60, cursor % 60)
            val endTotal = cursor + 30
            val endStr = "%02d:%02d".format(endTotal / 60, endTotal % 60)
            allSlots.add(TimeSlot(idx, startStr, endStr))
            idx++
            cursor += 30
        }

        slotAdapter = SlotAdapter()
        binding.rvTimeSlots.layoutManager = GridLayoutManager(requireContext(), 3)
        binding.rvTimeSlots.adapter = slotAdapter
    }

    private fun loadSlotAvailability() {
        val courtId = selectedCourt?.id ?: return
        val weekdayCodes = daysOfWeek.filter { it.isSelected }.map { it.code }
        val requestId = ++availabilityRequestId

        if (weekdayCodes.isEmpty() || !hasDateRange || selectingEnd) {
            allSlots.forEach { it.isBooked = false }
            if (::slotAdapter.isInitialized) slotAdapter.notifyDataSetChanged()
            return
        }

        repository.getOccupiedSlotsForRecurring(
            courtId = courtId,
            daysOfWeek = weekdayCodes,
            startDateIso = toIsoDate(startDateCal),
            endDateIso = toIsoDate(endDateCal)
        ).addOnSuccessListener { occupied ->
            if (!isAdded || _binding == null || requestId != availabilityRequestId) return@addOnSuccessListener
            allSlots.forEach { slot ->
                slot.isBooked = slot.startTime in occupied
                if (slot.isBooked && slot.isSelected) {
                    slot.isSelected = false
                    selectedSlotIndices.remove(slot.index)
                }
            }
            slotAdapter.notifyDataSetChanged()
            updateSummary()
        }.addOnFailureListener {
            if (!isAdded || _binding == null || requestId != availabilityRequestId) return@addOnFailureListener
            allSlots.forEach { it.isBooked = false }
            slotAdapter.notifyDataSetChanged()
        }
    }

    private fun clearSlotSelection() {
        selectedSlotIndices.clear()
        allSlots.forEach { it.isSelected = false }
        if (::slotAdapter.isInitialized) slotAdapter.notifyDataSetChanged()
    }

    private fun onSlotClicked(position: Int) {
        if (position == RecyclerView.NO_POSITION) return
        val slot = allSlots[position]
        if (slot.isBooked) {
            Toast.makeText(
                requireContext(),
                "Khung giờ này đã có người đặt trong lịch đã chọn!",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        if (selectedSlotIndices.isEmpty()) {
            selectedSlotIndices.add(position)
            slot.isSelected = true
        } else {
            val min = selectedSlotIndices.first()
            val max = selectedSlotIndices.last()
            if (position in selectedSlotIndices) {
                when {
                    min == max -> clearSlotSelection()
                    position == min -> {
                        selectedSlotIndices.remove(min)
                        allSlots[min].isSelected = false
                    }
                    position == max -> {
                        selectedSlotIndices.remove(max)
                        allSlots[max].isSelected = false
                    }
                    else -> {
                        clearSlotSelection()
                        selectedSlotIndices.add(position)
                        slot.isSelected = true
                    }
                }
            } else {
                val newMin = minOf(min, position)
                val newMax = maxOf(max, position)
                val allFree = (newMin..newMax).all { !allSlots[it].isBooked }
                if (allFree) {
                    for (i in newMin..newMax) {
                        selectedSlotIndices.add(i)
                        allSlots[i].isSelected = true
                    }
                } else {
                    Toast.makeText(
                        requireContext(),
                        "Khoảng giờ bị ngắt bởi ô đã đặt, đã chọn lại từ khung này.",
                        Toast.LENGTH_SHORT
                    ).show()
                    clearSlotSelection()
                    selectedSlotIndices.add(position)
                    slot.isSelected = true
                }
            }
        }
        slotAdapter.notifyDataSetChanged()
        updateSummary()
    }

    private fun setupDateRangePickers() {
        calendarMonth = YearMonth.from(startDateCal.toInstant().atZone(vietnamZone))
        binding.btnPreviousMonth.setOnClickListener { changeCalendarMonth(-1) }
        binding.btnNextMonth.setOnClickListener { changeCalendarMonth(1) }
        binding.monthCalendar.onMonthSwiped = { changeCalendarMonth(it) }
        binding.monthCalendar.onDateSelected = { date ->
            if (!selectingEnd) {
                startDateCal.set(date.year, date.monthValue - 1, date.dayOfMonth)
                endDateCal.time = startDateCal.time
                hasDateRange = true
                selectingEnd = true
            } else {
                val start = calendarDate(startDateCal)
                if (date.isBefore(start)) {
                    startDateCal.set(date.year, date.monthValue - 1, date.dayOfMonth)
                    endDateCal.time = java.util.Date.from(start.atStartOfDay(vietnamZone).toInstant())
                } else {
                    endDateCal.set(date.year, date.monthValue - 1, date.dayOfMonth)
                }
                selectingEnd = false
            }
            renderMonthCalendar()
            loadSlotAvailability()
            updateSummary()
        }
        renderMonthCalendar()
    }

    private fun calendarDate(calendar: Calendar): LocalDate = calendar.toInstant().atZone(vietnamZone).toLocalDate()

    private fun changeCalendarMonth(amount: Long) {
        val next = calendarMonth.plusMonths(amount)
        if (next.isBefore(YearMonth.now(vietnamZone))) return
        calendarMonth = next
        renderMonthCalendar()
    }

    private fun renderMonthCalendar() {
        val b = _binding ?: return
        b.tvCalendarMonth.text = "Tháng ${calendarMonth.monthValue} / ${calendarMonth.year}"
        b.btnPreviousMonth.isEnabled = calendarMonth.isAfter(YearMonth.now(vietnamZone))
        val start = calendarDate(startDateCal)
        val end = calendarDate(endDateCal)
        b.monthCalendar.display(
            calendarMonth, start.takeIf { hasDateRange }, end.takeIf { hasDateRange && !selectingEnd },
            daysOfWeek.filter { it.isSelected }.map { it.dayNumber }.toSet()
        )
        val format = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")
        b.tvCalendarRange.text = when {
            !hasDateRange -> "Chưa chọn thời gian áp dụng"
            selectingEnd -> "${start.format(format)} · Chọn ngày kết thúc"
            else -> "${start.format(format)} – ${end.format(format)}"
        }
    }


    private fun countSessionsInRange(): Int {
        if (!hasDateRange || selectingEnd) return 0
        val selectedDayNumbers = daysOfWeek.filter { it.isSelected }.map { it.dayNumber }.toSet()
        if (selectedDayNumbers.isEmpty()) return 0

        var totalSessions = 0
        val tempCal = Calendar.getInstance().apply { time = startDateCal.time }
        val endClone = Calendar.getInstance().apply { time = endDateCal.time }

        listOf(tempCal, endClone).forEach {
            it.set(Calendar.HOUR_OF_DAY, 0)
            it.set(Calendar.MINUTE, 0)
            it.set(Calendar.SECOND, 0)
            it.set(Calendar.MILLISECOND, 0)
        }

        while (!tempCal.after(endClone)) {
            if (tempCal.get(Calendar.DAY_OF_WEEK) in selectedDayNumbers) {
                totalSessions++
            }
            tempCal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return totalSessions
    }

    private fun updateSummary() {
        val selectedDays = daysOfWeek.filter { it.isSelected }.map { it.fullName }
        binding.tvSummaryDays.text = if (selectedDays.isEmpty()) {
            "Chưa chọn thứ"
        } else {
            selectedDays.joinToString(" và ") + " hằng tuần"
        }

        val sessions = countSessionsInRange()
        val discount = discountFor(sessions)
        binding.tvSummaryDiscount.text = if (discount > 0) "Giảm ${formatPercent(discount)}% · $sessions buổi" else "Chưa áp dụng giảm giá"
        if (selectedSlotIndices.isEmpty()) {
            binding.tvSummaryTimeRange.text = "-- : --"
            binding.tvSummaryPrice.text = "0đ"
        } else {
            val first = allSlots[selectedSlotIndices.first()]
            val last = allSlots[selectedSlotIndices.last()]
            val slotCount = selectedSlotIndices.size
            val hoursPerDay = slotCount * 0.5
            binding.tvSummaryTimeRange.text = "${first.startTime} – ${last.endTime} ($slotCount khung)"

            val totalPrice = sessions * discountedSessionPrice(hoursPerDay, discount)
            binding.tvSummaryPrice.text = "%,.0fđ".format(totalPrice)
        }
    }

    private fun discountFor(sessions: Int): Double = discounts.entries
        .filter { it.key > 0 && it.key <= sessions && it.value in 0.0..100.0 }
        .maxByOrNull { it.key }?.value ?: 0.0

    private fun discountedSessionPrice(hours: Double, percent: Double): Double =
        kotlin.math.round(hours * pricePerHour * (1 - percent / 100))

    private fun formatPercent(value: Double): String =
        java.text.NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN")).apply {
            maximumFractionDigits = 2
        }.format(value)

    private fun toIsoDate(cal: Calendar): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)

    private fun setupListeners() {
        binding.btnConfirmRecurring.setOnClickListener {
            if (isCheckingConflicts) return@setOnClickListener

            val court = selectedCourt
            if (court == null) {
                Toast.makeText(requireContext(), "Vui lòng chọn sân!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val selectedDays = daysOfWeek.filter { it.isSelected }
            if (selectedDays.isEmpty()) {
                Toast.makeText(requireContext(), "Vui lòng chọn ít nhất 1 ngày trong tuần!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (!hasDateRange || selectingEnd) {
                Toast.makeText(requireContext(), "Vui lòng chọn ngày bắt đầu và kết thúc!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (selectedSlotIndices.isEmpty()) {
                Toast.makeText(requireContext(), "Vui lòng chọn khung giờ!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val totalSessions = countSessionsInRange()
            if (totalSessions <= 0) {
                Toast.makeText(
                    requireContext(),
                    "Khoảng ngày áp dụng không có buổi nào trùng thứ đã chọn!",
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }
            if (auth.currentUser == null) {
                Toast.makeText(requireContext(), "Vui lòng đăng nhập để đặt lịch cố định!", Toast.LENGTH_SHORT).show()
                startActivity(Intent(requireContext(), LoginActivity::class.java))
                return@setOnClickListener
            }

            val first = allSlots[selectedSlotIndices.first()]
            val last = allSlots[selectedSlotIndices.last()]
            val durationHours = selectedSlotIndices.size * 0.5
            val pricePerSession = discountedSessionPrice(durationHours, discountFor(totalSessions))
            val totalAmount = totalSessions * pricePerSession
            val weekdayCodes = selectedDays.map { it.code }
            val startIso = toIsoDate(startDateCal)
            val endIso = toIsoDate(endDateCal)

            isCheckingConflicts = true
            binding.btnConfirmRecurring.isEnabled = false
            binding.btnConfirmRecurring.text = "Đang kiểm tra lịch trống..."

            repository.checkRecurringConflicts(
                courtId = court.id,
                daysOfWeek = weekdayCodes,
                startDateIso = startIso,
                endDateIso = endIso,
                startTime = first.startTime,
                endTime = last.endTime
            ).addOnSuccessListener { conflicts ->
                if (!isAdded || _binding == null) return@addOnSuccessListener
                isCheckingConflicts = false
                binding.btnConfirmRecurring.isEnabled = true
                binding.btnConfirmRecurring.text = "Xác nhận đặt lịch"

                if (conflicts.isNotEmpty()) {
                    val lines = conflicts.take(5).joinToString("\n") {
                        "• ${BookingRepository.formatIsoToDisplay(it.dateIso)} (${it.timeRange})"
                    }
                    val extra = if (conflicts.size > 5) "\n... và ${conflicts.size - 5} buổi khác" else ""
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle("Lịch bị trùng giờ")
                        .setMessage("Các buổi sau đã có người đặt trên ${court.name}:\n\n$lines$extra\n\nVui lòng chọn khung giờ khác hoặc đổi ngày.")
                        .setPositiveButton("Đã hiểu", null)
                        .show()
                } else {
                    val payIntent = BookingPaymentActivity.createRecurringIntent(
                        context = requireContext(),
                        facilityId = facilityId,
                        facilityName = facilityName,
                        facilityAddress = facilityAddress,
                        courtId = court.id,
                        courtName = court.name,
                        weekdays = weekdayCodes,
                        startDateIso = startIso,
                        endDateIso = endIso,
                        startTime = first.startTime,
                        endTime = last.endTime,
                        durationHours = durationHours,
                        courtPrice = pricePerHour,
                        pricePerSession = pricePerSession,
                        totalSessions = totalSessions,
                        totalAmount = totalAmount
                    )
                    paymentLauncher.launch(payIntent)
                }
            }.addOnFailureListener { error ->
                if (!isAdded || _binding == null) return@addOnFailureListener
                isCheckingConflicts = false
                binding.btnConfirmRecurring.isEnabled = true
                binding.btnConfirmRecurring.text = "Xác nhận đặt lịch"
                Toast.makeText(
                    requireContext(),
                    error.message ?: "Không kiểm tra được lịch trống. Vui lòng thử lại!",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    inner class SlotAdapter : RecyclerView.Adapter<SlotAdapter.SlotViewHolder>() {
        inner class SlotViewHolder(val b: ItemTimeSlotBinding) : RecyclerView.ViewHolder(b.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SlotViewHolder {
            val b = ItemTimeSlotBinding.inflate(layoutInflater, parent, false)
            return SlotViewHolder(b)
        }

        override fun onBindViewHolder(holder: SlotViewHolder, position: Int) {
            val slot = allSlots[position]
            holder.b.tvSlotTime.text = slot.label

            when {
                slot.isBooked -> {
                    holder.b.cardSlot.setCardBackgroundColor(Color.parseColor("#F3F4F6"))
                    holder.b.cardSlot.strokeColor = Color.parseColor("#E5E7EB")
                    holder.b.tvSlotTime.setTextColor(Color.parseColor("#9CA3AF"))
                }
                slot.isSelected -> {
                    holder.b.cardSlot.setCardBackgroundColor(Color.parseColor("#00B578"))
                    holder.b.cardSlot.strokeColor = Color.parseColor("#00B578")
                    holder.b.tvSlotTime.setTextColor(Color.WHITE)
                }
                else -> {
                    holder.b.cardSlot.setCardBackgroundColor(Color.WHITE)
                    holder.b.cardSlot.strokeColor = Color.parseColor("#E5E7EB")
                    holder.b.tvSlotTime.setTextColor(Color.parseColor("#374151"))
                }
            }

            holder.itemView.setOnClickListener {
                onSlotClicked(holder.bindingAdapterPosition)
            }
        }

        override fun getItemCount(): Int = allSlots.size
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_FACILITY_ID = "FACILITY_ID"
        private const val ARG_FACILITY_NAME = "FACILITY_NAME"
        private const val ARG_FACILITY_ADDRESS = "FACILITY_ADDRESS"
        private const val ARG_FACILITY_PRICE = "FACILITY_PRICE"
        private const val ARG_OPEN_TIME = "OPEN_TIME"
        private const val ARG_CLOSE_TIME = "CLOSE_TIME"
        private const val ARG_DISCOUNTS = "DISCOUNTS"

        fun newInstance(
            facilityId: String?,
            name: String,
            address: String,
            price: Double,
            openTime: String = "06:00",
            closeTime: String = "22:00",
            discounts: Map<Int, Double> = emptyMap()
        ): RecurringBookingFragment {
            return RecurringBookingFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_FACILITY_ID, facilityId)
                    putString(ARG_FACILITY_NAME, name)
                    putString(ARG_FACILITY_ADDRESS, address)
                    putDouble(ARG_FACILITY_PRICE, price)
                    putString(ARG_OPEN_TIME, openTime)
                    putString(ARG_CLOSE_TIME, closeTime)
                    putBundle(ARG_DISCOUNTS, Bundle().apply {
                        discounts.forEach { (count, percent) -> putDouble(count.toString(), percent) }
                    })
                }
            }
        }
    }
}
