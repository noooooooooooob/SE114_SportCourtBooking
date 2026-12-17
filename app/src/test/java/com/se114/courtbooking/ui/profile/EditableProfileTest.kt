package com.se114.courtbooking.ui.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditableProfileTest {
    private val profile = EditableProfile("Nguyễn Minh Anh", "0901 234 567")

    @Test
    fun nameIsRequiredAndLimitedToEightyCharacters() {
        assertFalse(profile.copy(fullName = "  ").validName)
        assertTrue(profile.copy(fullName = "A".repeat(80)).validName)
        assertFalse(profile.copy(fullName = "A".repeat(81)).validName)
    }

    @Test
    fun phoneIsOptionalAndAcceptsLocalAndInternationalNumbers() {
        for (phone in listOf("", "0901 234 567", "+84 901-234-567", "028.1234.5678")) {
            assertTrue(phone, profile.copy(phone = phone).validPhone)
        }
        for (phone in listOf("1-----", "09abc123", "12+34567", "++841234567", "0".repeat(21))) {
            assertFalse(phone, profile.copy(phone = phone).validPhone)
        }
    }

    @Test
    fun onlyChangedFieldsAreWrittenAndPhoneCanBeCleared() {
        assertTrue(profile.changesFrom(profile).isEmpty())
        assertEquals(mapOf("fullName" to "Minh"), profile.copy(fullName = "Minh").changesFrom(profile))
        assertEquals(mapOf("phone" to ""), profile.copy(phone = "").changesFrom(profile))
    }
}
