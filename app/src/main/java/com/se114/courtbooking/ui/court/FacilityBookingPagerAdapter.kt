package com.se114.courtbooking.ui.court

import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.viewpager2.adapter.FragmentStateAdapter

class FacilityBookingPagerAdapter(
    activity: FragmentActivity,
    private val facilityId: String?,
    private val facilityName: String,
    private val facilityAddress: String,
    private val facilityPrice: Double,
    private val openTime: String,
    private val closeTime: String,
    private val description: String,
    private val ratingAvg: Double,
    private val ratingCount: Int,
    private val imageUrl: String?,
    private val usingDemo: Boolean
) : FragmentStateAdapter(activity) {

    override fun getItemCount(): Int = 3

    override fun createFragment(position: Int): Fragment {
        return when (position) {
            0 -> FacilityDetailFragment.newInstance(
                facilityId = facilityId,
                name = facilityName,
                address = facilityAddress,
                price = facilityPrice,
                openTime = openTime,
                closeTime = closeTime,
                description = description,
                ratingAvg = ratingAvg,
                ratingCount = ratingCount,
                imageUrl = imageUrl,
                usingDemo = usingDemo
            )
            1 -> SingleBookingFragment.newInstance(
                facilityId = facilityId,
                name = facilityName,
                address = facilityAddress,
                price = facilityPrice,
                openTime = openTime,
                closeTime = closeTime
            )
            2 -> RecurringBookingFragment.newInstance(
                facilityId = facilityId,
                name = facilityName,
                address = facilityAddress,
                price = facilityPrice,
                openTime = openTime,
                closeTime = closeTime
            )
            else -> FacilityDetailFragment.newInstance(
                facilityId = facilityId,
                name = facilityName,
                address = facilityAddress,
                price = facilityPrice,
                openTime = openTime,
                closeTime = closeTime,
                description = description,
                ratingAvg = ratingAvg,
                ratingCount = ratingCount,
                imageUrl = imageUrl,
                usingDemo = usingDemo
            )
        }
    }
}
