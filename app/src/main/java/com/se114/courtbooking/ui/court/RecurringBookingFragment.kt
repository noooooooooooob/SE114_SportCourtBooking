package com.se114.courtbooking.ui.court

import android.app.DatePickerDialog
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.se114.courtbooking.databinding.ActivityRecurringBookingBinding
import com.se114.courtbooking.databinding.ItemRecurringDayBinding
import com.se114.courtbooking.databinding.ItemTimeSlotBinding
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class RecurringBookingFragment : Fragment() {

    private var _binding: ActivityRecurringBookingBinding? = null
    private val binding get() = _binding!!

    private var facilityId: String? = null
    private var facilityName: String = "SmashBadminton Center"
    private var facilityAddress: String = "123 Nguyễn Văn A, Quận 1"
    private var pricePerHour: Double = 80000.0

    data class DayOfWeekItem(
        val dayNumber: Int,
        val shortName: String,
        val fullName: String,
        var isSelected: Boolean = false
    )

    private val daysOfWeek = listOf(
        DayOfWeekItem(Calendar.MONDAY, "T2", "Thứ 2"),
        DayOfWeekItem(Calendar.TUESDAY, "T3", "Thứ 3", isSelected = true),
        DayOfWeekItem(Calendar.WEDNESDAY, "T4", "Thứ 4"),
        DayOfWeekItem(Calendar.THURSDAY, "T5", "Thứ 5", isSelected = true),
        DayOfWeekItem(Calendar.FRIDAY, "T6", "Thứ 6"),
        DayOfWeekItem(Calendar.SATURDAY, "T7", "Thứ 7"),
        DayOfWeekItem(Calendar.SUNDAY, "CN", "Chủ nhật")
    )

    data class TimeSlot(
        val index: Int,
        val startTime: String,
        val endTime: String,
        var isSelected: Boolean = false
    ) {
        val label: String get() = "$startTime - $endTime"
    }

    private val allSlots = mutableListOf<TimeSlot>()
    private val selectedSlotIndices = sortedSetOf<Int>()
    private var isExpandedSlots = false
    private lateinit var slotAdapter: SlotAdapter

    private val startDateCal = Calendar.getInstance()
    private val endDateCal = Calendar.getInstance().apply { add(Calendar.MONTH, 1) }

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
        _binding = ActivityRecurringBookingBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupHeader()
        setupDaysOfWeekRow()
        setupTimeSlots()
        setupDateRangePickers()
        setupListeners()
        updateSummary()
    }

    private fun setupHeader() {
        binding.tvCourtName.text = facilityName
        binding.tvCourtAddress.text = facilityAddress
        binding.tvCourtPrice.text = "%,.0fđ/giờ".format(pricePerHour)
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
        var startHour = 6
        var startMin = 0
        var idx = 0
        while (startHour < 22) {
            val endMin = if (startMin == 0) 30 else 0
            val endHour = if (startMin == 30) startHour + 1 else startHour

            val startStr = "%02d:%02d".format(startHour, startMin)
            val endStr = "%02d:%02d".format(endHour, endMin)

            allSlots.add(TimeSlot(idx, startStr, endStr))
            idx++
            startHour = endHour
            startMin = endMin
        }

        slotAdapter = SlotAdapter()
        binding.rvTimeSlots.layoutManager = GridLayoutManager(requireContext(), 3)
        binding.rvTimeSlots.adapter = slotAdapter

        binding.btnToggleMoreSlots.setOnClickListener {
            isExpandedSlots = !isExpandedSlots
            binding.btnToggleMoreSlots.text = if (isExpandedSlots) "∧ Thu gọn khung giờ" else "∨ Xem thêm khung giờ"
            slotAdapter.notifyDataSetChanged()
        }
    }

    private fun onSlotClicked(position: Int) {
        if (position == RecyclerView.NO_POSITION) return
        val slot = allSlots[position]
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

    private fun setupDateRangePickers() {
        val dateFormat = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
        binding.tvStartDate.text = dateFormat.format(startDateCal.time)
        binding.tvEndDate.text = dateFormat.format(endDateCal.time)

        binding.btnStartDate.setOnClickListener {
            DatePickerDialog(
                requireContext(),
                { _, y, m, d ->
                    startDateCal.set(y, m, d)
                    binding.tvStartDate.text = dateFormat.format(startDateCal.time)
                    updateSummary()
                },
                startDateCal.get(Calendar.YEAR),
                startDateCal.get(Calendar.MONTH),
                startDateCal.get(Calendar.DAY_OF_MONTH)
            ).show()
        }

        binding.btnEndDate.setOnClickListener {
            DatePickerDialog(
                requireContext(),
                { _, y, m, d ->
                    endDateCal.set(y, m, d)
                    binding.tvEndDate.text = dateFormat.format(endDateCal.time)
                    updateSummary()
                },
                endDateCal.get(Calendar.YEAR),
                endDateCal.get(Calendar.MONTH),
                endDateCal.get(Calendar.DAY_OF_MONTH)
            ).show()
        }
    }

    private fun updateSummary() {
        val selectedDays = daysOfWeek.filter { it.isSelected }.map { it.fullName }
        binding.tvSummaryDays.text = if (selectedDays.isEmpty()) {
            "Chưa chọn thứ"
        } else {
            selectedDays.joinToString(" và ") + " hằng tuần"
        }

        if (selectedSlotIndices.isEmpty()) {
            binding.tvSummaryTimeRange.text = "-- : --"
            binding.tvSummaryPrice.text = "0đ"
        } else {
            val first = allSlots[selectedSlotIndices.first()]
            val last = allSlots[selectedSlotIndices.last()]
            val slotCount = selectedSlotIndices.size
            val hoursPerDay = slotCount * 0.5
            binding.tvSummaryTimeRange.text = "${first.startTime} – ${last.endTime} ($slotCount khung)"

            val selectedDayNumbers = daysOfWeek.filter { it.isSelected }.map { it.dayNumber }.toSet()
            var totalSessions = 0
            val tempCal = Calendar.getInstance()
            tempCal.time = startDateCal.time

            while (!tempCal.after(endDateCal)) {
                if (tempCal.get(Calendar.DAY_OF_WEEK) in selectedDayNumbers) {
                    totalSessions++
                }
                tempCal.add(Calendar.DAY_OF_YEAR, 1)
            }

            val totalPrice = totalSessions * (hoursPerDay * pricePerHour)
            binding.tvSummaryPrice.text = "%,.0fđ".format(totalPrice)
        }
    }

    private fun setupListeners() {
        binding.btnConfirmRecurring.setOnClickListener {
            val selectedDays = daysOfWeek.filter { it.isSelected }
            if (selectedDays.isEmpty()) {
                Toast.makeText(requireContext(), "Vui lòng chọn ít nhất 1 ngày trong tuần!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (selectedSlotIndices.isEmpty()) {
                Toast.makeText(requireContext(), "Vui lòng chọn khung giờ!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            Toast.makeText(requireContext(), "Xác nhận đặt lịch cố định thành công!", Toast.LENGTH_LONG).show()
            requireActivity().finish()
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

            if (slot.isSelected) {
                holder.b.cardSlot.setCardBackgroundColor(Color.parseColor("#00B578"))
                holder.b.cardSlot.strokeColor = Color.parseColor("#00B578")
                holder.b.tvSlotTime.setTextColor(Color.WHITE)
            } else {
                holder.b.cardSlot.setCardBackgroundColor(Color.WHITE)
                holder.b.cardSlot.strokeColor = Color.parseColor("#E5E7EB")
                holder.b.tvSlotTime.setTextColor(Color.parseColor("#374151"))
            }

            holder.itemView.setOnClickListener {
                onSlotClicked(holder.bindingAdapterPosition)
            }
        }

        override fun getItemCount(): Int {
            return if (isExpandedSlots) allSlots.size else minOf(12, allSlots.size)
        }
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
        ): RecurringBookingFragment {
            return RecurringBookingFragment().apply {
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
