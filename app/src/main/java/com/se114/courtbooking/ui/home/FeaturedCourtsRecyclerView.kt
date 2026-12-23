package com.se114.courtbooking.ui.home

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs

/** Danh sách sân nổi bật, ưu tiên vuốt ngang khi nằm trong ViewPager2 của trang chủ. */
class FeaturedCourtsRecyclerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : RecyclerView(context, attrs, defStyleAttr) {

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var directionChosen = false

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                directionChosen = false
                // Giữ sự kiện ở danh sách từ đầu để ViewPager2 không bắt mất lần vuốt.
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!directionChosen) {
                    val distanceX = abs(event.x - downX)
                    val distanceY = abs(event.y - downY)
                    if (maxOf(distanceX, distanceY) > touchSlop) {
                        directionChosen = true
                        // Vuốt dọc được chuyển lại cho ScrollView của trang chủ.
                        if (distanceY > distanceX) {
                            parent?.requestDisallowInterceptTouchEvent(false)
                        }
                    }
                }
            }
        }

        val handled = super.dispatchTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            // Kết thúc cử chỉ, kể cả khi hệ thống hủy chạm, để các tab nhận vuốt trở lại.
            parent?.requestDisallowInterceptTouchEvent(false)
            directionChosen = false
        }
        return handled
    }
}
