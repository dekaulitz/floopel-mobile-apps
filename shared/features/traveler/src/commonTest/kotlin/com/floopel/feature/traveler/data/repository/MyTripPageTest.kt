package com.floopel.feature.traveler.data.repository

import com.floopel.feature.traveler.domain.model.*
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class MyTripPageTest {
    private val cursor = "00000000-0000-4000-8000-000000000001"
    private fun page(rows: String, next: String) = """{"meta":{"code":"TRIPS","next_cursor":$next},"data":[$rows]}"""

    @Test fun followsServerCursorAndStopsOnAFullLastPage() = runTest {
        val f = TripFixture()
        try {
            f.login()
            val row = f.trip.replace("\"trip\"", "\"$cursor\"")
            f.overrideBody = page(row, "\"$cursor\"")
            val first = assertIs<CatalogResult.Ready<MyTripPage>>(f.repository.myTripPage()).value
            assertEquals(cursor, first.nextCursor)
            f.overrideBody = page((2..21).joinToString { index ->
                row.replace(cursor, cursor.dropLast(2) + index.toString().padStart(2, '0'))
            }, "null")
            val last = assertIs<CatalogResult.Ready<MyTripPage>>(f.repository.myTripPage(first.nextCursor)).value
            assertNull(last.nextCursor)
            assertEquals(20, last.items.size)
            assertEquals(mapOf("limit" to "20", "cursor" to cursor), f.queryValues.last())
        } finally { f.client.close() }
    }

    @Test fun rejectsAbsentInconsistentOrRepeatedCursors() = runTest {
        val f = TripFixture()
        try {
            f.login()
            f.overrideBody = """{"data":[],"meta":{"code":"TRIPS"}}"""
            assertIs<CatalogResult.InvalidResponse>(f.repository.myTripPage())
            f.overrideBody = page("", "\"$cursor\"")
            assertIs<CatalogResult.InvalidResponse>(f.repository.myTripPage())
            f.overrideBody = page(f.trip.replace("\"trip\"", "\"$cursor\""), "\"$cursor\"")
            assertIs<CatalogResult.InvalidResponse>(f.repository.myTripPage(cursor))
        } finally { f.client.close() }
    }
}
