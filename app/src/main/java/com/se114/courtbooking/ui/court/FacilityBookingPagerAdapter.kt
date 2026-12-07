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
    private val ratingAvg: Double,
    private val ratingCount: Int,
    private val description: String,
    private val openTime: String,
    private val closeTime: String,
    private val images: List<String>,
    private val amenities: List<String>
) : FragmentStateAdapter(activity) {

    override fun getItemCount(): Int = 3

    override fun createFragment(position: Int): Fragment {
        return when (position) {
            0 -> FacilityDetailFragment.newInstance(
                facilityId = facilityId,
                name = facilityName,
                address = facilityAddress,
                price = facilityPrice,
                ratingAvg = ratingAvg,
                ratingCount = ratingCount,
                description = description,
                openTime = openTime,
                closeTime = closeTime,
                images = images,
                amenities = amenities
            )
            1 -> SingleBookingFragment.newInstance(facilityId, facilityName, facilityAddress, facilityPrice)
            2 -> RecurringBookingFragment.newInstance(facilityId, facilityName, facilityAddress, facilityPrice)
            else -> throw IndexOutOfBoundsException("Invalid page position: $position")
        }
    }
}
