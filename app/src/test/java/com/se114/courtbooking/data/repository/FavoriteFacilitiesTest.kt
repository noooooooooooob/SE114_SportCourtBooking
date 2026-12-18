package com.se114.courtbooking.data.repository

import com.se114.courtbooking.data.model.Facility
import org.junit.Assert.assertEquals
import org.junit.Test

class FavoriteFacilitiesTest {
    private val first = Facility(id = "first")
    private val last = Facility(id = "last")
    private val active = listOf(first, Facility(id = "other"), last)

    @Test
    fun includesOnlySavedActiveFacilitiesStartingWithTheMostRecent() {
        val ids = listOf("first", "unavailable", "last")

        assertEquals(listOf(last, first), FavoriteFacilities.newestFirst(ids, active))
    }

    @Test
    fun emptyOrUnavailableFavoritesDoNotShowUnrelatedFacilities() {
        assertEquals(emptyList<Facility>(), FavoriteFacilities.newestFirst(emptyList(), active))
        assertEquals(emptyList<Facility>(), FavoriteFacilities.newestFirst(listOf("missing"), active))
    }
}
