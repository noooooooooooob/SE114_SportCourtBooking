package com.se114.courtbooking.ui.court

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.AdapterView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.auth.FirebaseAuth
import com.se114.courtbooking.data.model.Court
import com.se114.courtbooking.data.repository.BookingRepository
import com.se114.courtbooking.databinding.ActivitySingleBookingBinding
import com.se114.courtbooking.databinding.ItemBookingDateBinding
import com.se114.courtbooking.databinding.ItemTimeSlotBinding
import com.se114.courtbooking.ui.auth.LoginActivity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class SingleBookingFragment : Fragment() {

    private var _binding: ActivitySingleBookingBinding? = null
    private val binding get() = _binding!!

    private val repository by lazy { BookingRepository() }
    private val auth by lazy { FirebaseAuth.getInstance() }

    private var facilityId: String = "demo"
    private var facilityName: String = "SmashBadminton Center"
    private var facilityAddress: String = "123 Nguyễn Văn A, Quận 1"
    private var pricePerHour: Double = 80000.0
    private var openTime: String = "06:00"
    private var closeTime: String = "22:00"

    private val selectedDateCal = Calendar.getInstance()
    private val dateList = mutableListOf<Calendar>()
    private var selectedDateIndex = 0

    // Danh sách sân con từ Firestore
    private var courts = listOf<Court>()
    private var selectedCourt: Court? = null
    private var availabilityRequestId = 0

    // Trạng thái bộ lọc ngày
    private val filterDaysOfWeek = mutableSetOf<Int>()
    private var filterDayOfMonth: Int? = null
    private var filterMonth: Int? = null
    private var filterYear: Int? = null
    private data class DateFilter(
        val weekdays: Set<Int>,
        val day: Int?,
        val month: Int?,
        val year: Int?
    )
    private val filterHistory = mutableListOf<DateFilter>()

    private fun currentFilter() = DateFilter(filterDaysOfWeek.toSet(), filterDayOfMonth, filterMonth, filterYear)

    private fun setFilter(filter: DateFilter) {
        filterDaysOfWeek.clear()
        filterDaysOfWeek.addAll(filter.weekdays)
        filterDayOfMonth = filter.day
        filterMonth = filter.month
        filterYear = filter.year
    }

    private fun applyFilterImmediately(filter: DateFilter, remember: Boolean = true): Boolean {
        val previous = currentFilter()
        if (previous == filter) return true
        setFilter(filter)
        if (!rebuildDateList(showEmptyToast = true)) {
            setFilter(previous)
            return false
        }
        if (remember) filterHistory.add(previous)
        return true
    }

    data class TimeSlot(
        val index: Int,
        val startTime: String,
        val endTime: String,
        var isBooked: Boolean = false,
        var isPast: Boolean = false,
        var isSelected: Boolean = false
    ) {
        val label: String get() = "$startTime - $endTime"
        val isDisabled: Boolean get() = isBooked || isPast
    }

    private val allSlots = mutableListOf<TimeSlot>()
    private val selectedSlotIndices = sortedSetOf<Int>()

    private lateinit var dateAdapter: DateAdapter
    private lateinit var slotAdapter: SlotAdapter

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
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = ActivitySingleBookingBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupHeader()
        setupTimeSlots()
        setupDateStrip()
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

    private fun setupDateStrip() {
        dateAdapter = DateAdapter()
        binding.rvDates.adapter = dateAdapter
        rebuildDateList(showEmptyToast = false)
    }

    private fun rebuildDateList(showEmptyToast: Boolean = true): Boolean {
        val today = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val currentYear = today.get(Calendar.YEAR)
        val currentMonth = today.get(Calendar.MONTH)

        val startCal = (today.clone() as Calendar)
        val endCal = (today.clone() as Calendar)

        val hasAnyFilter = filterDaysOfWeek.isNotEmpty() ||
            filterDayOfMonth != null || filterMonth != null || filterYear != null

        when {
            filterYear != null && filterMonth != null -> {
                startCal.set(filterYear!!, filterMonth!!, 1)
                if (startCal.before(today)) startCal.time = today.time
                endCal.set(filterYear!!, filterMonth!!, 1)
                endCal.set(Calendar.DAY_OF_MONTH, endCal.getActualMaximum(Calendar.DAY_OF_MONTH))
            }
            filterYear != null -> {
                startCal.set(filterYear!!, Calendar.JANUARY, 1)
                if (startCal.before(today)) startCal.time = today.time
                endCal.set(filterYear!!, Calendar.DECEMBER, 31)
            }
            filterMonth != null -> {
                val targetYear = if (filterMonth!! < currentMonth) currentYear + 1 else currentYear
                startCal.set(targetYear, filterMonth!!, 1)
                if (startCal.before(today)) startCal.time = today.time
                endCal.set(targetYear, filterMonth!!, 1)
                endCal.set(Calendar.DAY_OF_MONTH, endCal.getActualMaximum(Calendar.DAY_OF_MONTH))
            }
            !hasAnyFilter -> {
                endCal.add(Calendar.DAY_OF_YEAR, 13)
            }
            filterDayOfMonth != null -> {
                endCal.add(Calendar.YEAR, 1)
            }
            else -> {
                endCal.add(Calendar.DAY_OF_YEAR, 60)
            }
        }

        val filtered = mutableListOf<Calendar>()
        val cursor = startCal.clone() as Calendar
        while (!cursor.after(endCal)) {
            val matchDay = filterDayOfMonth == null || cursor.get(Calendar.DAY_OF_MONTH) == filterDayOfMonth
            val matchDow = filterDaysOfWeek.isEmpty() || cursor.get(Calendar.DAY_OF_WEEK) in filterDaysOfWeek
            if (matchDay && matchDow) {
                filtered.add(cursor.clone() as Calendar)
            }
            cursor.add(Calendar.DAY_OF_YEAR, 1)
        }

        if (filtered.isEmpty()) {
            if (showEmptyToast) {
                Toast.makeText(requireContext(), "Không có ngày nào khớp bộ lọc!", Toast.LENGTH_SHORT).show()
            }
            return false
        }

        dateList.clear()
        dateList.addAll(filtered)
        selectedDateIndex = 0
        selectedDateCal.time = dateList[0].time
        dateAdapter.notifyDataSetChanged()
        binding.rvDates.scrollToPosition(0)
        updateFilterButtonLabel()
        clearSlotSelection()
        loadSlotAvailability()
        updateSummary()
        return true
    }

    private fun updateFilterButtonLabel() {
        val parts = mutableListOf<String>()
        if (filterDaysOfWeek.isNotEmpty()) {
            parts.add(filterDaysOfWeek.sorted().joinToString(",") { shortDayLabel(it) })
        }
        if (filterDayOfMonth != null) parts.add("Ng ${filterDayOfMonth}")
        if (filterMonth != null) parts.add("Th ${filterMonth!! + 1}")
        if (filterYear != null) parts.add("${filterYear}")

        binding.btnSelectOtherDate.text = if (parts.isEmpty()) {
            "Lọc ngày >"
        } else {
            "Lọc: ${parts.joinToString(" • ")} ▾"
        }
    }

    private fun shortDayLabel(dayOfWeek: Int): String = when (dayOfWeek) {
        Calendar.MONDAY -> "T2"
        Calendar.TUESDAY -> "T3"
        Calendar.WEDNESDAY -> "T4"
        Calendar.THURSDAY -> "T5"
        Calendar.FRIDAY -> "T6"
        Calendar.SATURDAY -> "T7"
        Calendar.SUNDAY -> "CN"
        else -> ""
    }

    private fun toggleDateFilter() {
        val panel = binding.dateFilterPanel
        if (panel.visibility == View.VISIBLE) {
            closeDateFilter()
            return
        }
        val dlg = binding.dateFilterFields
        dlg.spinnerDay.onItemSelectedListener = null
        dlg.spinnerMonth.onItemSelectedListener = null
        dlg.spinnerYear.onItemSelectedListener = null
        val dayChips = mapOf(
            Calendar.MONDAY to dlg.chipT2,
            Calendar.TUESDAY to dlg.chipT3,
            Calendar.WEDNESDAY to dlg.chipT4,
            Calendar.THURSDAY to dlg.chipT5,
            Calendar.FRIDAY to dlg.chipT6,
            Calendar.SATURDAY to dlg.chipT7,
            Calendar.SUNDAY to dlg.chipCN
        )

        dlg.chipAllDays.setOnCheckedChangeListener(null)
        dayChips.values.forEach { it.setOnCheckedChangeListener(null) }
        dlg.chipAllDays.isChecked = filterDaysOfWeek.isEmpty()
        dayChips.forEach { (dow, chip) -> chip.isChecked = dow in filterDaysOfWeek }

        var updatingChips = false
        dlg.chipAllDays.setOnCheckedChangeListener { _, checked ->
            if (updatingChips) return@setOnCheckedChangeListener
            if (checked) {
                updatingChips = true
                dayChips.values.forEach { it.isChecked = false }
                updatingChips = false
            } else if (dayChips.values.none { it.isChecked }) {
                dlg.chipAllDays.isChecked = true
            }
        }
        dayChips.values.forEach { chip ->
            chip.setOnCheckedChangeListener { _, checked ->
                if (updatingChips) return@setOnCheckedChangeListener
                updatingChips = true
                if (checked) {
                    dlg.chipAllDays.isChecked = false
                } else if (dayChips.values.none { it.isChecked }) {
                    dlg.chipAllDays.isChecked = true
                }
                updatingChips = false
            }
        }

        val dayLabels = listOf("Tất cả") + (1..31).map { "%02d".format(it) }
        dlg.spinnerDay.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, dayLabels)
        dlg.spinnerDay.setSelection(filterDayOfMonth ?: 0)

        val monthLabels = listOf("Tất cả") + (1..12).map { "Tháng $it" }
        dlg.spinnerMonth.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, monthLabels)
        dlg.spinnerMonth.setSelection(filterMonth?.plus(1) ?: 0)

        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        val years = listOf(currentYear, currentYear + 1)
        val yearLabels = listOf("Tất cả") + years.map { it.toString() }
        dlg.spinnerYear.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, yearLabels)
        dlg.spinnerYear.setSelection(filterYear?.let { years.indexOf(it) + 1 }?.coerceAtLeast(0) ?: 0)

        fun syncControls() {
            updatingChips = true
            dlg.chipAllDays.isChecked = filterDaysOfWeek.isEmpty()
            dayChips.forEach { (day, chip) -> chip.isChecked = day in filterDaysOfWeek }
            dlg.spinnerDay.setSelection(filterDayOfMonth ?: 0)
            dlg.spinnerMonth.setSelection(filterMonth?.plus(1) ?: 0)
            dlg.spinnerYear.setSelection(filterYear?.let { years.indexOf(it) + 1 }?.coerceAtLeast(0) ?: 0)
            updatingChips = false
            binding.btnUndoDateFilter.isEnabled = filterHistory.isNotEmpty()
        }

        fun applyControls() {
            if (updatingChips) return
            val day = dlg.spinnerDay.selectedItemPosition
            val month = dlg.spinnerMonth.selectedItemPosition
            val year = dlg.spinnerYear.selectedItemPosition
            val next = DateFilter(
                dayChips.filterValues { it.isChecked }.keys.toSet(),
                day.takeIf { it > 0 },
                (month - 1).takeIf { month > 0 },
                years.getOrNull(year - 1)
            )
            applyFilterImmediately(next)
            binding.btnSelectOtherDate.text = "Thu gọn ▴"
            binding.btnUndoDateFilter.isEnabled = filterHistory.isNotEmpty()
        }

        dayChips.values.forEach { chip ->
            chip.setOnClickListener { applyControls() }
        }
        dlg.chipAllDays.setOnClickListener { applyControls() }
        val selectionListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (!updatingChips) applyControls()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        dlg.spinnerDay.onItemSelectedListener = selectionListener
        dlg.spinnerMonth.onItemSelectedListener = selectionListener
        dlg.spinnerYear.onItemSelectedListener = selectionListener
        binding.btnResetDateFilter.setOnClickListener {
            applyFilterImmediately(DateFilter(emptySet(), null, null, null))
            syncControls()
        }
        binding.btnUndoDateFilter.setOnClickListener {
            val previous = filterHistory.lastOrNull() ?: return@setOnClickListener
            if (applyFilterImmediately(previous, remember = false)) filterHistory.removeAt(filterHistory.lastIndex)
            syncControls()
        }
        binding.btnUndoDateFilter.isEnabled = filterHistory.isNotEmpty()
        android.transition.TransitionManager.beginDelayedTransition(panel.parent as ViewGroup)
        panel.visibility = View.VISIBLE
        binding.btnSelectOtherDate.text = "Thu gọn ▴"
    }

    private fun closeDateFilter() {
        android.transition.TransitionManager.beginDelayedTransition(binding.dateFilterPanel.parent as ViewGroup)
        binding.dateFilterPanel.visibility = View.GONE
        updateFilterButtonLabel()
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
        val dateIso = selectedDateIso()
        val requestId = ++availabilityRequestId

        applyPastSlotState(dateIso)
        repository.getOccupiedSlotsForDate(courtId, dateIso)
            .addOnSuccessListener { occupied ->
                if (!isAdded || _binding == null || requestId != availabilityRequestId) return@addOnSuccessListener
                allSlots.forEach { slot ->
                    slot.isBooked = slot.startTime in occupied
                    if (slot.isDisabled && slot.isSelected) {
                        slot.isSelected = false
                        selectedSlotIndices.remove(slot.index)
                    }
                }
                slotAdapter.notifyDataSetChanged()
                updateSummary()
            }
            .addOnFailureListener {
                if (!isAdded || _binding == null || requestId != availabilityRequestId) return@addOnFailureListener
                allSlots.forEach { it.isBooked = false }
                slotAdapter.notifyDataSetChanged()
                updateSummary()
            }
    }

    private fun applyPastSlotState(dateIso: String) {
        val now = Calendar.getInstance()
        val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now.time)
        val isToday = (dateIso == todayIso)
        val nowMinutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)

        allSlots.forEach { slot ->
            val slotMin = BookingRepository.timeToMinutes(slot.startTime) ?: 0
            slot.isPast = isToday && slotMin <= nowMinutes
            slot.isBooked = false
            if (slot.isDisabled && slot.isSelected) {
                slot.isSelected = false
                selectedSlotIndices.remove(slot.index)
            }
        }
        slotAdapter.notifyDataSetChanged()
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
            Toast.makeText(requireContext(), "Khung giờ này đã có người đặt!", Toast.LENGTH_SHORT).show()
            return
        }
        if (slot.isPast) {
            Toast.makeText(requireContext(), "Khung giờ này đã qua!", Toast.LENGTH_SHORT).show()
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
                val allFree = (newMin..newMax).all { !allSlots[it].isDisabled }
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

    private fun updateSummary() {
        val dayName = when (selectedDateCal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> "Thứ Hai"
            Calendar.TUESDAY -> "Thứ Ba"
            Calendar.WEDNESDAY -> "Thứ Tư"
            Calendar.THURSDAY -> "Thứ Năm"
            Calendar.FRIDAY -> "Thứ Sáu"
            Calendar.SATURDAY -> "Thứ Bảy"
            Calendar.SUNDAY -> "Chủ Nhật"
            else -> ""
        }
        val dateFormat = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
        binding.tvSummaryDate.text = "$dayName, ${dateFormat.format(selectedDateCal.time)}"

        if (selectedSlotIndices.isEmpty()) {
            binding.tvSummaryTime.text = "-- : --"
            binding.tvSummaryPrice.text = "0đ"
        } else {
            val firstSlot = allSlots[selectedSlotIndices.first()]
            val lastSlot = allSlots[selectedSlotIndices.last()]
            val durationHours = selectedSlotIndices.size * 0.5
            val totalPrice = durationHours * pricePerHour

            binding.tvSummaryTime.text = "${firstSlot.startTime} – ${lastSlot.endTime} ($durationHours giờ)"
            binding.tvSummaryPrice.text = "%,.0fđ".format(totalPrice)
        }
    }

    private fun selectedDateIso(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(selectedDateCal.time)

    private fun setupListeners() {
        binding.btnSelectOtherDate.setOnClickListener {
            toggleDateFilter()
        }

        binding.btnContinue.setOnClickListener {
            val court = selectedCourt
            if (court == null) {
                Toast.makeText(requireContext(), "Vui lòng chọn sân!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (selectedSlotIndices.isEmpty()) {
                Toast.makeText(requireContext(), "Vui lòng chọn khung giờ đặt sân!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (auth.currentUser == null) {
                Toast.makeText(requireContext(), "Vui lòng đăng nhập để tiếp tục đặt sân!", Toast.LENGTH_SHORT).show()
                startActivity(Intent(requireContext(), LoginActivity::class.java))
                return@setOnClickListener
            }

            val firstSlot = allSlots[selectedSlotIndices.first()]
            val lastSlot = allSlots[selectedSlotIndices.last()]
            val durationHours = selectedSlotIndices.size * 0.5
            val totalPrice = durationHours * pricePerHour

            val payIntent = BookingPaymentActivity.createSingleIntent(
                context = requireContext(),
                facilityId = facilityId,
                facilityName = facilityName,
                facilityAddress = facilityAddress,
                courtId = court.id,
                courtName = court.name,
                bookingDateIso = selectedDateIso(),
                startTime = firstSlot.startTime,
                endTime = lastSlot.endTime,
                durationHours = durationHours,
                courtPrice = pricePerHour,
                totalAmount = totalPrice
            )
            paymentLauncher.launch(payIntent)
        }
    }

    inner class DateAdapter : RecyclerView.Adapter<DateAdapter.DateViewHolder>() {
        inner class DateViewHolder(val b: ItemBookingDateBinding) : RecyclerView.ViewHolder(b.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DateViewHolder {
            val b = ItemBookingDateBinding.inflate(layoutInflater, parent, false)
            return DateViewHolder(b)
        }

        override fun onBindViewHolder(holder: DateViewHolder, position: Int) {
            val cal = dateList[position]
            val isSelected = (position == selectedDateIndex)

            val dayOfWeekStr = shortDayLabel(cal.get(Calendar.DAY_OF_WEEK))
            val dateStr = SimpleDateFormat("dd/MM", Locale.getDefault()).format(cal.time)
            holder.b.tvDayOfWeek.text = dayOfWeekStr
            holder.b.tvDate.text = dateStr

            if (isSelected) {
                holder.b.cardDate.strokeColor = Color.parseColor("#00B578")
                holder.b.cardDate.strokeWidth = (2 * resources.displayMetrics.density).toInt()
                holder.b.cardDate.setCardBackgroundColor(Color.parseColor("#ECFDF5"))
                holder.b.tvDayOfWeek.setTextColor(Color.parseColor("#00B578"))
                holder.b.tvDate.setTextColor(Color.parseColor("#00B578"))
            } else {
                holder.b.cardDate.strokeColor = Color.parseColor("#E5E7EB")
                holder.b.cardDate.strokeWidth = (1 * resources.displayMetrics.density).toInt()
                holder.b.cardDate.setCardBackgroundColor(Color.WHITE)
                holder.b.tvDayOfWeek.setTextColor(Color.parseColor("#6B7280"))
                holder.b.tvDate.setTextColor(Color.parseColor("#1F2937"))
            }

            holder.itemView.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION) return@setOnClickListener
                val prev = selectedDateIndex
                selectedDateIndex = pos
                selectedDateCal.time = dateList[pos].time
                notifyItemChanged(prev)
                notifyItemChanged(selectedDateIndex)
                clearSlotSelection()
                loadSlotAvailability()
                updateSummary()
                if (binding.dateFilterPanel.visibility == View.VISIBLE) closeDateFilter()
            }
        }

        override fun getItemCount(): Int = dateList.size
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
                slot.isDisabled -> {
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

        fun newInstance(
            facilityId: String?,
            name: String,
            address: String,
            price: Double,
            openTime: String = "06:00",
            closeTime: String = "22:00"
        ): SingleBookingFragment {
            return SingleBookingFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_FACILITY_ID, facilityId)
                    putString(ARG_FACILITY_NAME, name)
                    putString(ARG_FACILITY_ADDRESS, address)
                    putDouble(ARG_FACILITY_PRICE, price)
                    putString(ARG_OPEN_TIME, openTime)
                    putString(ARG_CLOSE_TIME, closeTime)
                }
            }
        }
    }
}
