package com.se114.courtbooking.ui.home

import com.se114.courtbooking.data.model.Facility
import org.junit.Assert.assertEquals
import org.junit.Test

class FeaturedCourtsTest {
    @Test
    fun selectsFiveHighestRatingsFromTheWholeList() {
        val facilities = listOf(2.1, 4.5, 3.6, 4.8, 4.2, 5.0, 4.9)
            .map { Facility(ratingAvg = it) }

        assertEquals(
            listOf(5.0, 4.9, 4.8, 4.5, 4.2),
            facilities.featuredCourts().map { it.ratingAvg }
        )
    }

    @Test
    fun showsAllAvailableCourtsWhenFewerThanFive() {
        val first = Facility(ratingAvg = 4.8)
        val second = Facility(ratingAvg = 4.3)

        assertEquals(listOf(first, second), listOf(second, first).featuredCourts())
        assertEquals(emptyList<Facility>(), emptyList<Facility>().featuredCourts())
    }
}
