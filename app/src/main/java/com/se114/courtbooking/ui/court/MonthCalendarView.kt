package com.se114.courtbooking.ui.court

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.se114.courtbooking.R
import java.time.LocalDate
import java.time.YearMonth

class MonthCalendarView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {
    var onDateSelected: ((LocalDate) -> Unit)? = null
    var onMonthSwiped: ((Long) -> Unit)? = null
    private var month = YearMonth.now()
    private var start: LocalDate? = null
    private var end: LocalDate? = null
    private var weekdays = emptySet<Int>()
    private var downX = 0f
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    init { orientation = VERTICAL }

    fun display(month: YearMonth, start: LocalDate?, end: LocalDate?, weekdays: Set<Int>) {
        this.month = month
        this.start = start
        this.end = end
        this.weekdays = weekdays
        removeAllViews()
        fun row() = LinearLayout(context).apply { orientation = HORIZONTAL }
        fun cell(label: String) = TextView(context).apply {
            text = label
            gravity = android.view.Gravity.CENTER
            textSize = 13f
            setTextColor(context.getColor(R.color.home_ink))
        }
        fun add(row: LinearLayout, view: View) {
            row.addView(view, LayoutParams(0, dp(38), 1f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
        }
        val labels = row()
        listOf("T2", "T3", "T4", "T5", "T6", "T7", "CN").forEach {
            add(labels, cell(it).apply { setTextColor(context.getColor(R.color.home_muted)) })
        }
        addView(labels)
        val offset = month.atDay(1).dayOfWeek.value - 1
        val rows = (offset + month.lengthOfMonth() + 6) / 7
        repeat(rows) { week ->
            val line = row()
            repeat(7) { column ->
                val number = week * 7 + column - offset + 1
                val view = cell(if (number in 1..month.lengthOfMonth()) number.toString() else "")
                if (number in 1..month.lengthOfMonth()) {
                    val date = month.atDay(number)
                    val dayCode = date.dayOfWeek.value % 7 + 1
                    val active = start != null && end != null && !date.isBefore(start) && !date.isAfter(end) && dayCode in weekdays
                    val boundary = date == start || date == end
                    if (active || boundary) {
                        view.background = GradientDrawable().apply {
                            cornerRadius = dp(18).toFloat()
                            setColor(context.getColor(if (active) R.color.night_accent else R.color.home_mint))
                            if (boundary) setStroke(dp(1), context.getColor(R.color.night_mint))
                        }
                        view.setTextColor(context.getColor(if (active) R.color.night_on_accent else R.color.night_mint))
                        view.setTypeface(null, Typeface.BOLD)
                    }
                    view.contentDescription = "${date.dayOfMonth}/${date.monthValue}/${date.year}" +
                        if (active) ", ngày đặt" else ""
                    if (!date.isBefore(LocalDate.now())) view.setOnClickListener { onDateSelected?.invoke(date) }
                    else view.alpha = 0.35f
                }
                add(line, view)
            }
            addView(line)
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_CANCEL -> parent?.requestDisallowInterceptTouchEvent(false)
            MotionEvent.ACTION_UP -> if (kotlin.math.abs(event.x - downX) > dp(60)) {
                val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                super.dispatchTouchEvent(cancel)
                cancel.recycle()
                onMonthSwiped?.invoke(if (event.x < downX) 1 else -1)
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        super.dispatchTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP) parent?.requestDisallowInterceptTouchEvent(false)
        return true
    }
}
