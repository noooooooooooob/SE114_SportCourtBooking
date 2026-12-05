package com.se114.courtbooking.ui.court

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.se114.courtbooking.databinding.ActivitySingleBookingBinding
import com.se114.courtbooking.databinding.DialogDateFilterBinding
import com.se114.courtbooking.databinding.ItemBookingDateBinding
import com.se114.courtbooking.databinding.ItemTimeSlotBinding
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class SingleBookingFragment : Fragment() {

    private var _binding: ActivitySingleBookingBinding? = null
    private val binding get() = _binding!!

    private var facilityId: String? = null
    private var facilityName: String = "SmashBadminton Center"
    private var facilityAddress: String = "123 Nguyễn Văn A, Quận 1"
    private var pricePerHour: Double = 80000.0

    private val selectedDateCal = Calendar.getInstance()
    private val dateList = mutableListOf<Calendar>()
    private var selectedDateIndex = 0

    // Trạng thái bộ lọc ngày
    private val filterDaysOfWeek = mutableSetOf<Int>() // Rỗng = tất cả các thứ
    private var filterDayOfMonth: Int? = null          // null = tất cả ngày
    private var filterMonth: Int? = null               // null = tất cả tháng (0..11)
    private var filterYear: Int? = null                // null = tất cả năm

    data class TimeSlot(
        val index: Int,
        val startTime: String,
        val endTime: String,
        val isBooked: Boolean = false,
        var isSelected: Boolean = false
    ) {
        val label: String get() = "$startTime - $endTime"
    }

    private val allSlots = mutableListOf<TimeSlot>()
    private val selectedSlotIndices = sortedSetOf<Int>()

    private lateinit var dateAdapter: DateAdapter
    private lateinit var slotAdapter: SlotAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        arguments?.let {
            facilityId = it.getString(ARG_FACILITY_ID)
            facilityName = it.getString(ARG_FACILITY_NAME) ?: facilityName
            facilityAddress = it.getString(ARG_FACILITY_ADDRESS) ?: facilityAddress
            pricePerHour = it.getDouble(ARG_FACILITY_PRICE, 80000.0)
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
        setupDateStrip()
        setupTimeSlots()
        setupListeners()
        updateSummary()
    }

    private fun setupHeader() {
        binding.tvCourtName.text = facilityName
        binding.tvCourtAddress.text = facilityAddress
        binding.tvCourtPrice.text = "%,.0fđ/giờ".format(pricePerHour)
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
                // Mặc định hiện 14 ngày tới
                endCal.add(Calendar.DAY_OF_YEAR, 13)
            }
            filterDayOfMonth != null -> {
                // Lọc theo ngày cụ thể trong 12 tháng tới
                endCal.add(Calendar.YEAR, 1)
            }
            else -> {
                // Chỉ lọc theo Thứ (ví dụ Chủ nhật) -> quét 60 ngày tới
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

    private fun showDateFilterDialog() {
        val dlg = DialogDateFilterBinding.inflate(layoutInflater)
        val dayChips = mapOf(
            Calendar.MONDAY to dlg.chipT2,
            Calendar.TUESDAY to dlg.chipT3,
            Calendar.WEDNESDAY to dlg.chipT4,
            Calendar.THURSDAY to dlg.chipT5,
            Calendar.FRIDAY to dlg.chipT6,
            Calendar.SATURDAY to dlg.chipT7,
            Calendar.SUNDAY to dlg.chipCN
        )

        // Khôi phục trạng thái chip Thứ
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

        // Spinner Ngày (0 = Tất cả, 1..31)
        val dayLabels = listOf("Tất cả") + (1..31).map { "%02d".format(it) }
        dlg.spinnerDay.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, dayLabels)
        dlg.spinnerDay.setSelection(filterDayOfMonth ?: 0)

        // Spinner Tháng (0 = Tất cả, 1..12)
        val monthLabels = listOf("Tất cả") + (1..12).map { "Tháng $it" }
        dlg.spinnerMonth.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, monthLabels)
        dlg.spinnerMonth.setSelection(filterMonth?.plus(1) ?: 0)

        // Spinner Năm (0 = Tất cả, năm hiện tại, năm sau)
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        val years = listOf(currentYear, currentYear + 1)
        val yearLabels = listOf("Tất cả") + years.map { it.toString() }
        dlg.spinnerYear.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, yearLabels)
        dlg.spinnerYear.setSelection(filterYear?.let { years.indexOf(it) + 1 }?.coerceAtLeast(0) ?: 0)

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Lọc ngày đặt sân")
            .setView(dlg.root)
            .setNegativeButton("Hủy", null)
            .setNeutralButton("Đặt lại") { _, _ ->
                filterDaysOfWeek.clear()
                filterDayOfMonth = null
                filterMonth = null
                filterYear = null
                rebuildDateList(showEmptyToast = false)
            }
            .setPositiveButton("Áp dụng") { _, _ ->
                val oldDays = filterDaysOfWeek.toSet()
                val oldDay = filterDayOfMonth
                val oldMonth = filterMonth
                val oldYear = filterYear

                filterDaysOfWeek.clear()
                dayChips.forEach { (dow, chip) ->
                    if (chip.isChecked) filterDaysOfWeek.add(dow)
                }
                val dayPos = dlg.spinnerDay.selectedItemPosition
                filterDayOfMonth = if (dayPos == 0) null else dayPos
                val monthPos = dlg.spinnerMonth.selectedItemPosition
                filterMonth = if (monthPos == 0) null else monthPos - 1
                val yearPos = dlg.spinnerYear.selectedItemPosition
                filterYear = if (yearPos == 0) null else years[yearPos - 1]

                // Nếu bộ lọc không có ngày nào khớp thì giữ nguyên bộ lọc cũ
                if (!rebuildDateList(showEmptyToast = true)) {
                    filterDaysOfWeek.clear()
                    filterDaysOfWeek.addAll(oldDays)
                    filterDayOfMonth = oldDay
                    filterMonth = oldMonth
                    filterYear = oldYear
                }
            }
            .show()
    }

    private fun setupTimeSlots() {
        allSlots.clear()
        var startHour = 6
        var startMin = 0
        var idx = 0
        while (startHour < 22) {
            val endMin = if (startMin == 0) 30 else 0
            val endHour = if (startMin == 30) startHour + 1 else startHour

            val startStr = "%02d:%02d".format(startHour, startMin)
            val endStr = "%02d:%02d".format(endHour, endMin)
            val booked = (startStr == "12:30")

            allSlots.add(TimeSlot(idx, startStr, endStr, isBooked = booked))
            idx++
            startHour = endHour
            startMin = endMin
        }

        slotAdapter = SlotAdapter()
        binding.rvTimeSlots.layoutManager = GridLayoutManager(requireContext(), 3)
        binding.rvTimeSlots.adapter = slotAdapter
    }

    private fun onSlotClicked(position: Int) {
        if (position == RecyclerView.NO_POSITION) return
        val slot = allSlots[position]
        if (slot.isBooked) {
            Toast.makeText(requireContext(), "Khung giờ này đã có người đặt!", Toast.LENGTH_SHORT).show()
            return
        }

        if (selectedSlotIndices.contains(position)) {
            selectedSlotIndices.remove(position)
            slot.isSelected = false
        } else {
            if (selectedSlotIndices.isNotEmpty()) {
                val min = selectedSlotIndices.first()
                val max = selectedSlotIndices.last()
                if (position == min - 1 || position == max + 1) {
                    selectedSlotIndices.add(position)
                    slot.isSelected = true
                } else {
                    selectedSlotIndices.forEach { allSlots[it].isSelected = false }
                    selectedSlotIndices.clear()
                    selectedSlotIndices.add(position)
                    slot.isSelected = true
                }
            } else {
                selectedSlotIndices.add(position)
                slot.isSelected = true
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

    private fun setupListeners() {
        binding.btnSelectOtherDate.setOnClickListener {
            showDateFilterDialog()
        }

        binding.btnContinue.setOnClickListener {
            if (selectedSlotIndices.isEmpty()) {
                Toast.makeText(requireContext(), "Vui lòng chọn khung giờ đặt sân!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            Toast.makeText(requireContext(), "Chuyển sang bước thanh toán/xác nhận!", Toast.LENGTH_SHORT).show()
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
                updateSummary()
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

        fun newInstance(
            facilityId: String?,
            name: String,
            address: String,
            price: Double
        ): SingleBookingFragment {
            return SingleBookingFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_FACILITY_ID, facilityId)
                    putString(ARG_FACILITY_NAME, name)
                    putString(ARG_FACILITY_ADDRESS, address)
                    putDouble(ARG_FACILITY_PRICE, price)
                }
            }
        }
    }
}
