package com.floopel.feature.traveler.presentation.account

import com.floopel.feature.traveler.domain.model.NationalityOption
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NationalitySearchTest {
    private val search = NationalitySearch(listOf(
        NationalityOption("US", "Amerika Serikat", "United States"),
        NationalityOption("KR", "Korea Selatan", "South Korea"),
        NationalityOption("KP", "Korea Utara", "North Korea"),
        NationalityOption("GB", "Britania Raya", "United Kingdom"),
        NationalityOption("CI", "Côte d’Ivoire", "Ivory Coast"),
        NationalityOption("ID", "Indonesia"),
        NationalityOption("AS", "Samoa Amerika", "American Samoa"),
        NationalityOption("IN", "India"),
    ))

    @Test fun phoneQueriesOnlyReturnAllowedRegionsAndKeepSharedPrefixesDistinct() {
        fun regions(query: String) = search.matches(query, "", phoneRegion = true)
        assertEquals("Indonesia (+62)", regions("+62").single().phoneLabel)
        assertEquals("ID", regions("62").single().code)
        assertEquals(setOf("AS", "US"), regions("+1").map { it.code }.toSet())
        assertTrue(regions("+60").isEmpty())
        assertTrue(codes("+62").isEmpty())
        assertEquals("Other", NationalityOption("ZZ", "Other").phoneLabel)
    }

    private fun codes(query: String) = search.matches(query, selected = "ID").map { it.code }

    @Test fun selectionIsPinnedOnlyForAnEmptySearchAndExactCodesBeatAliases() {
        assertEquals("ID", codes(" ").first())
        assertEquals(listOf("AS", "US", "CI"), codes("as"))
        assertEquals("IN", codes("in").first())
        assertEquals(listOf("ID"), codes("  iDn "))
        assertEquals(listOf("KR", "KP"), codes("korea"))
        assertEquals(listOf("US", "GB"), codes("united"))
    }

    @Test fun alternateLanguageCommonNamesAndAccentsResolveToTheServerCode() {
        assertEquals(listOf("KR"), codes("south korea"))
        assertEquals(listOf("KR"), codes("KORSEL"))
        assertEquals(listOf("GB"), codes("uk"))
        assertEquals(listOf("CI"), codes("cote d'ivoire"))
        assertEquals(listOf("CI"), codes("Co\u0302te-d’Ivoire"))
        assertEquals(listOf("CI"), codes("pantai gading"))
        assertEquals(listOf("CI"), codes("ivory"))
        assertTrue(codes("!!!").isEmpty())
        assertTrue(codes("Holland").isEmpty())
        assertTrue(codes("NLD").isEmpty())
    }
}
