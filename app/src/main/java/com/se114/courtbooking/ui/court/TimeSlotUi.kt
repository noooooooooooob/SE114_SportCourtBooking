package com.se114.courtbooking.ui.court

import com.se114.courtbooking.databinding.ItemTimeSlotBinding

internal fun ItemTimeSlotBinding.showTimeSlot(label: String, selected: Boolean, unavailable: Boolean) {
    // Keep the card clickable so the existing handler can explain why the time is unavailable.
    cardSlot.isSelected = selected && !unavailable
    tvSlotTime.isEnabled = !unavailable
    tvSlotTime.paint.isStrikeThruText = unavailable
    tvSlotTime.text = label
}
