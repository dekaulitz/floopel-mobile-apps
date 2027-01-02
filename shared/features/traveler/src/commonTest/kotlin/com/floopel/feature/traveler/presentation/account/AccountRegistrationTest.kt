package com.floopel.feature.traveler.presentation.account

import com.floopel.feature.traveler.domain.model.LegalDocument
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class AccountRegistrationTest {
    @Test fun usernamesMatchTheAvailabilityAndRegistrationContract() {
        val normalized = normalizedUsername("  Travel_2027  ")
        assertEquals("travel_2027", normalized)
        assertTrue(accountUsernamePattern.matches(normalized))
        assertTrue(accountUsernamePattern.matches("a".repeat(20)))
        assertFalse(accountUsernamePattern.matches("a".repeat(21)))
        assertFalse(accountUsernamePattern.matches("ab"))
        assertFalse(accountUsernamePattern.matches("a-b"))
    }

    @Test fun anApprovalOnlyAppliesToTheSameDocumentLanguageVersionAndHash() {
        val terms = LegalDocument("terms", "1", "id", "Terms", "a")
        assertEquals(terms.edition, terms.copy().edition)
        listOf(terms.copy(type = "privacy"), terms.copy(version = "2"), terms.copy(hash = "b"),
            terms.copy(locale = "en")).forEach { assertNotEquals(terms.edition, it.edition) }
    }
}
