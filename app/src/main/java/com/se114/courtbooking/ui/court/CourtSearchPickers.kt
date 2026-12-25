package com.se114.courtbooking.ui.court

import android.app.DatePickerDialog
import android.content.Context
import android.content.DialogInterface
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Facility
import java.text.Collator
import java.time.LocalDate
import java.time.ZoneId

/** Dùng chung hộp chọn ngày và khu vực cho Trang chủ và màn Tìm sân. */
internal fun showCourtDatePicker(context: Context, selected: LocalDate?, onSelected: (LocalDate?) -> Unit) {
    val today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"))
    val initial = selected?.coerceAtLeast(today) ?: today
    val picker = DatePickerDialog(context, { _, year, month, day ->
        onSelected(LocalDate.of(year, month + 1, day))
    }, initial.year, initial.monthValue - 1, initial.dayOfMonth)
    picker.datePicker.minDate = today.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    picker.setButton(DialogInterface.BUTTON_POSITIVE, context.getString(R.string.court_search_apply), picker)
    picker.setButton(DialogInterface.BUTTON_NEGATIVE, context.getString(R.string.court_search_cancel), picker)
    picker.setButton(DialogInterface.BUTTON_NEUTRAL, context.getString(R.string.court_search_any_date)) { _, _ ->
        onSelected(null)
    }
    picker.show()
}

internal fun showCourtDistrictPicker(
    context: Context,
    facilities: List<Facility>,
    selected: String?,
    onSelected: (String?) -> Unit
) {
    val districts = facilities.map { it.district }.filter { it.isNotBlank() }.distinct()
        .sortedWith(Collator.getInstance(vietnameseLocale))
    val labels = listOf(context.getString(R.string.court_search_all_districts)) + districts
    MaterialAlertDialogBuilder(context)
        .setTitle(R.string.court_search_district)
        .setSingleChoiceItems(labels.toTypedArray(), districts.indexOf(selected) + 1) { dialog, index ->
            onSelected(districts.getOrNull(index - 1))
            dialog.dismiss()
        }
        .setNegativeButton(R.string.court_search_cancel, null)
        .show()
}
