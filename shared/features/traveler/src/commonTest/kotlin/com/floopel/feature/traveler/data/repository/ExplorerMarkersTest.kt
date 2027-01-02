package com.floopel.feature.traveler.data.repository

import com.floopel.feature.traveler.core.network.*

import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class ExplorerMarkersTest {
    @Test fun repeatedViewportReadUpdatesStyleWithoutChangingCategoryOrFetchingMoreData() = runTest {
        var fields = ""
        var reads = 0
        val client = HttpClient(MockEngine { request ->
            assertEquals("/api/apps/v1/map/markers", request.url.encodedPath)
            reads++
            respond("""{"meta":{"code":"OK"},"data":{"markers":[{"id":"spot","kind":"spot","name":"Taman","category_slug":"heritage","geo":{"lat":-7.8,"lng":110.36}$fields}],"truncated":false}}""")
        })
        try {
            val catalog = AppsTravelerCatalog(FloopelRestClient("https://fixture.invalid", client))
            suspend fun read(): SpotMarkerStyle? {
                val page = assertIs<CatalogResult.Ready<CatalogMapPage>>(catalog.mapMarkers("110.34,-7.82,110.40,-7.76"))
                val spot = page.value.markers.single()
                assertEquals("heritage", spot.categorySlug)
                return spot.markerStyle
            }
            assertNull(read())
            fields = ""","marker_icon_key":"museum","marker_color":"#A95416""""
            assertEquals(SpotMarkerStyle("museum", "#A95416"), read())
            fields = ""","marker_icon_key":"heritage","marker_color":"#00000000""""
            assertEquals(SpotMarkerStyle("heritage"), read())
            fields = ""","marker_icon_key":"https://invalid.example/icon.svg","marker_color":"#177245""""
            assertEquals(SpotMarkerStyle(null, "#177245"), read())
            fields = ""","marker_icon_key":null,"marker_color":null"""
            assertNull(read())
            fields = ""","marker_icon_key":{},"marker_color":1"""
            assertNull(read())
            assertEquals(6, reads)
        } finally { client.close() }
    }

    @Test fun categoriesSupportOldAndNewRowsInOnePage() = runTest {
        val client = HttpClient(MockEngine { request ->
            assertEquals("/api/apps/v1/categories", request.url.encodedPath)
            respond("""{"meta":{"code":"OK","pagination":{"page":1,"total_pages":1,"total":3}},"data":[
                {"slug":"heritage","label":"Sejarah","marker_icon_key":"heritage","marker_color":"#A95416"},
                {"slug":"museum","label":"Museum"},
                {"slug":"nature","label":"Alam","marker_icon_key":"nature","marker_color":null}]}""")
        })
        try {
            val catalog = AppsTravelerCatalog(FloopelRestClient("https://fixture.invalid", client))
            val categories = assertIs<CatalogResult.Ready<List<SpotCategory>>>(catalog.spotCategories("id")).value
            assertEquals(listOf(SpotMarkerStyle("heritage", "#A95416"), null, SpotMarkerStyle("nature")),
                categories.map { it.markerStyle })
        } finally { client.close() }
    }

    @Test fun publicCoversForEveryMarkerComeFromOneViewportReadWithoutDetailFanOut() = runTest {
        var calls = 0
        val markers = (1..12).joinToString(",") { index ->
            """{"id":"spot-$index","kind":"spot","name":"Spot $index","category_slug":null,"geo":{"lat":-6.9,"lng":107.6},"cover_url":"https://media.example.test/spot-$index.webp"}"""
        }
        val client = HttpClient(MockEngine { request ->
            calls++; assertEquals("/api/apps/v1/map/markers", request.url.encodedPath)
            respond("""{"meta":{"code":"OK"},"data":{"markers":[$markers],"truncated":false}}""")
        })
        try {
            val catalog = AppsTravelerCatalog(FloopelRestClient("https://fixture.invalid", client))
            val page = assertIs<CatalogResult.Ready<CatalogMapPage>>(catalog.mapMarkers("107,-7,108,-6")).value
            assertEquals(1, calls); assertEquals(12, page.markers.size)
            assertEquals((1..12).map { "https://media.example.test/spot-$it.webp" }, page.markers.map { it.coverUrl })
            assertTrue(page.markers.all { it.bodyHtml == null && !it.detailLoaded })
        } finally { client.close() }
    }
    @Test fun missingNullOrUnsafeCoverStillAllowsAMarkerButMalformedCoverTypesFailTheContract() = runTest {
        var cover = ""
        val client = HttpClient(MockEngine {
            respond("""{"meta":{"code":"OK"},"data":{"markers":[{"id":"spot","kind":"spot","name":"Museum","geo":{"lat":-6.9,"lng":107.6}$cover}],"truncated":false}}""")
        })
        try {
            val catalog = AppsTravelerCatalog(FloopelRestClient("https://fixture.invalid", client))
            for (field in listOf("", "null", "\"\"", "\"http://media.example.test/photo.jpg\"", "\"data:image/png;base64,AAAA\"")) {
                cover = if (field.isEmpty()) "" else ",\"cover_url\":$field"
                assertNull(assertIs<CatalogResult.Ready<CatalogMapPage>>(catalog.mapMarkers("107,-7,108,-6")).value.markers.single().coverUrl)
            }
            for (field in listOf("42", "{}", "[]", "true")) {
                cover = ",\"cover_url\":$field"
                assertEquals(CatalogResult.InvalidResponse, catalog.mapMarkers("107,-7,108,-6"))
            }
        } finally { client.close() }
    }
    @Test fun viewportFeedIsLeanDeduplicatedAndNeverLoadsAllDetails() = runTest {
        var calls = 0
        val marker = """{"id":"spot","kind":"spot","name":"Museum","category_slug":"museum","geo":{"lat":-6.9,"lng":107.6}}"""
        var data = """{"markers":[$marker,$marker],"truncated":true}"""
        val client = HttpClient(MockEngine { request ->
            calls++
            assertEquals("/api/apps/v1/map/markers", request.url.encodedPath)
            assertEquals("spot", request.url.parameters["kind"])
            assertEquals("107,-7,108,-6", request.url.parameters["bbox"])
            respond("""{"meta":{"code":"OK"},"data":$data}""")
        })
        try {
            val catalog = AppsTravelerCatalog(FloopelRestClient("https://fixture.invalid", client))
            val result = assertIs<CatalogResult.Ready<CatalogMapPage>>(catalog.mapMarkers("107,-7,108,-6")).value
            assertEquals(1,calls); assertEquals(1,result.markers.size); assertTrue(result.truncated)
            assertEquals(GeoPoint(-6.9,107.6), result.markers.single().geo)
            assertEquals("museum", result.markers.single().categorySlug)
            assertNull(result.markers.single().bodyHtml); assertNull(result.markers.single().coverUrl)
            for (bad in listOf("""{"markers":[],"truncated":"false"}""", """{"markers":[{}],"truncated":false}""", """{"markers":[]} """)) {
                data=bad
                assertEquals(CatalogResult.InvalidResponse,catalog.mapMarkers("107,-7,108,-6"))
            }
        } finally { client.close() }
    }
}
