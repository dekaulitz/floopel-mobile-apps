package com.floopel.feature.traveler.presentation

import androidx.lifecycle.ViewModelStore
import com.floopel.feature.traveler.TravelerMapViewport
import com.floopel.feature.traveler.TravelerMapLocationStatus
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerCatalog
import com.floopel.feature.traveler.presentation.catalog.*
import com.floopel.feature.traveler.testing.TravelerFixture
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class ExplorerStateTest {
    private val dispatcher = StandardTestDispatcher()
    private val owners = mutableListOf<ViewModelStore>()
    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun close() { owners.forEach(ViewModelStore::clear); Dispatchers.resetMain() }
    private fun model(f: Fixture, now: () -> Long = { 0L }) = ExplorerViewModel(f.catalog, f.base.trips, f.base.identity, dispatcher, now)
        .also { owners += ViewModelStore().apply { put("explorer", it) }; it.attach("id") }
    private fun viewport(west: Double = 106.0, east: Double = 108.0) = TravelerMapViewport(GeoPoint(-6.0, 107.0), 12f, west, -7.0, east, -5.0)

    @Test fun rapidCameraMovesDebounceToTheLatestBoundsWithoutReloadingLocationRails() = runTest {
        val f = Fixture(); val m = model(f); advanceUntilIdle(); val details = f.details.size
        m.viewport(viewport()); advanceTimeBy(100); m.viewport(viewport(107.0, 109.0)); advanceTimeBy(299)
        assertTrue(f.boxes.isEmpty()); advanceUntilIdle()
        assertEquals(listOf("107.0,-7.0,109.0,-5.0"), f.boxes)
        assertEquals(details, f.details.size); assertEquals(f.a.id, m.state.value.location.value?.id)
        assertEquals(listOf(f.spot.id), m.state.value.markers.value?.markers?.map { it.id })
        assertEquals(listOf(GeoPoint(-6.0, 107.0)), m.state.value.camera.points)
    }
    @Test fun aCancelledOldViewportCannotOverwriteTheNewViewport() = runTest {
        val f = Fixture(); val barrier = CompletableDeferred<Unit>(); val old = CompletableDeferred<Unit>()
        f.markers = { box ->
            if (box.startsWith("106.")) { old.complete(Unit); withContext(NonCancellable) { barrier.await() }; CatalogMapPage(listOf(f.spot.copy(id = "old")), false) }
            else CatalogMapPage(listOf(f.spot.copy(id = "new")), false)
        }
        val m = model(f); advanceUntilIdle(); m.viewport(viewport()); advanceTimeBy(300); runCurrent(); assertTrue(old.isCompleted)
        m.viewport(viewport(107.0, 109.0)); advanceTimeBy(300); runCurrent()
        assertEquals("new", m.state.value.markers.value?.markers?.single()?.id)
        barrier.complete(Unit); advanceUntilIdle()
        assertEquals("new", m.state.value.markers.value?.markers?.single()?.id)
    }
    @Test fun changingLocationRejectsOldDetailAndPreservesTheNewContextAndCamera() = runTest {
        val f = Fixture(); val barrier = CompletableDeferred<Unit>()
        val m = model(f); advanceUntilIdle()
        f.beforeDetail = { if (it.id == f.a.id) withContext(NonCancellable) { barrier.await() } }
        m.select(f.a); runCurrent(); m.select(f.b); runCurrent()
        assertEquals(f.b.id, m.state.value.location.value?.id)
        assertEquals(listOf(f.b.geo), m.state.value.camera.points)
        barrier.complete(Unit); advanceUntilIdle()
        assertEquals(f.b.id, m.state.value.location.value?.id)
        assertEquals(listOf(f.b.geo), m.state.value.camera.points)
        assertEquals(f.b.id, f.spotScopes.last())
    }
    @Test fun clearingSearchAndChangingOwnerNeverAcceptOldResults() = runTest {
        val f = Fixture(); val barrier = CompletableDeferred<Unit>(); val m = model(f); advanceUntilIdle()
        f.search = { withContext(NonCancellable) { barrier.await() }; listOf(f.a) }
        m.openSearch(); m.query("old"); advanceTimeBy(300); runCurrent()
        m.closeOverlay(); f.base.identityState.value = f.base.identityState.value.copy(generation = 2)
        m.detach(); m.attach("id"); runCurrent()
        barrier.complete(Unit); advanceUntilIdle()
        assertEquals("", m.state.value.query); assertNull(m.state.value.results.value)
        assertEquals(ExplorerOverlay.NONE, m.state.value.overlay)
        assertEquals(0, f.base.createCalls.get()); assertEquals(0, f.base.tripCreateCalls.get())
    }
    @Test fun cancellingTheDeviceOverlayCannotMoveTheCameraAfterALateFix() = runTest {
        val f = Fixture(); val barrier = CompletableDeferred<Unit>(); val m = model(f); advanceUntilIdle()
        val before = m.state.value.camera
        m.openDeviceLocation(); m.locate { withContext(NonCancellable) { barrier.await() }; GeoPoint(1.0, 1.0) }; runCurrent()
        m.closeOverlay(); barrier.complete(Unit); advanceUntilIdle()
        assertEquals(before, m.state.value.camera); assertFalse(m.state.value.locating)
        assertEquals(ExplorerOverlay.NONE, m.state.value.overlay)
    }
    @Test fun deviceFixUsesNearestCatalogContextWithoutRecenteringOnItsCentroid() = runTest {
        val f = Fixture(); val m = model(f); advanceUntilIdle(); val point = GeoPoint(-6.15, 106.72)
        m.openDeviceLocation(); m.locate { point }; advanceUntilIdle()
        assertEquals(f.b.id, m.state.value.location.value?.id)
        assertEquals(listOf(point), m.state.value.camera.points)
        assertEquals(ExplorerOverlay.NONE, m.state.value.overlay)
        m.openDeviceLocation(); m.locate { null }; advanceUntilIdle()
        assertEquals(ExplorerOverlay.UNAVAILABLE, m.state.value.overlay)
        assertEquals(listOf(point), m.state.value.camera.points)
    }
    @Test fun lifecycleCancellationOfDeviceLocationClearsTheBusyStateAndCanBeRetried() = runTest {
        val f = Fixture(); val m = model(f); advanceUntilIdle()
        m.openDeviceLocation(); m.locate { throw CancellationException("Host stopped") }; advanceUntilIdle()
        assertFalse(m.state.value.locating); assertEquals(ExplorerOverlay.DEVICE, m.state.value.overlay)
        m.locate { GeoPoint(-6.1, 107.2) }; advanceUntilIdle()
        assertEquals(ExplorerOverlay.NONE, m.state.value.overlay)
    }
    @Test fun positionWithPermissionAndEnabledLocationStaysInExplorerAndNeverReloadsTheSameContext() = runTest {
        val f = Fixture(); f.nearest = f.a; val m = model(f); advanceUntilIdle()
        val initialReads = f.details.size; var calls = 0; val point = GeoPoint(-6.12, 107.21)
        val fix = CompletableDeferred<GeoPoint?>()
        m.position(TravelerMapLocationStatus.READY) { calls++; fix.await() }; runCurrent()
        assertTrue(m.state.value.locating); assertEquals(ExplorerOverlay.NONE, m.state.value.overlay)
        m.position(TravelerMapLocationStatus.READY) { calls++; point }; runCurrent(); assertEquals(1, calls)
        fix.complete(point); advanceUntilIdle()
        assertEquals(listOf(point), m.state.value.camera.points); assertEquals(ExplorerOverlay.NONE, m.state.value.overlay)
        assertEquals(initialReads, f.details.size)
        m.position(TravelerMapLocationStatus.READY) { calls++; point }; advanceUntilIdle()
        assertEquals(2, calls); assertEquals(ExplorerOverlay.NONE, m.state.value.overlay); assertEquals(initialReads, f.details.size)
    }
    @Test fun positionOnlyOpensActivationWhenLocationServicesAreDisabled() = runTest {
        val f = Fixture(); val m = model(f); advanceUntilIdle(); var calls = 0
        for (status in listOf(TravelerMapLocationStatus.SERVICES_DISABLED)) {
            m.position(status) { calls++; GeoPoint(-6.0, 107.0) }; advanceUntilIdle()
            assertEquals(0, calls); assertEquals(ExplorerOverlay.DEVICE, m.state.value.overlay)
            assertFalse(m.state.value.locating); m.closeOverlay()
        }
    }
    @Test fun firstPositionRequestUsesTheNativePermissionFlowAndDenialKeepsExplorerOpen() = runTest {
        val f = Fixture(); val m = model(f); advanceUntilIdle(); var nativeRequests = 0
        m.position(TravelerMapLocationStatus.PERMISSION_REQUIRED) { nativeRequests++; null }; advanceUntilIdle()
        assertEquals(1, nativeRequests); assertEquals(ExplorerOverlay.NONE, m.state.value.overlay)
        assertFalse(m.state.value.locating); assertTrue(m.state.value.locationUnavailable)
    }
    @Test fun aTemporaryFixFailureStaysOnTheMapAndPreservesItsCamera() = runTest {
        val f = Fixture(); val m = model(f); advanceUntilIdle(); val camera = m.state.value.camera
        m.position(TravelerMapLocationStatus.READY) { null }; advanceUntilIdle()
        assertEquals(ExplorerOverlay.NONE, m.state.value.overlay); assertEquals(camera, m.state.value.camera)
        assertTrue(m.state.value.locationUnavailable); assertFalse(m.state.value.locating)
    }
    @Test fun openingManualSearchCancelsAPositionRequestWithoutALateCameraOrNavigationChange() = runTest {
        val f = Fixture(); val m = model(f); advanceUntilIdle(); val before = m.state.value.camera
        val barrier = CompletableDeferred<Unit>()
        m.position(TravelerMapLocationStatus.READY) { withContext(NonCancellable) { barrier.await() }; GeoPoint(-6.1, 107.2) }; runCurrent()
        m.openSearch(); barrier.complete(Unit); advanceUntilIdle()
        assertEquals(ExplorerOverlay.SEARCH, m.state.value.overlay); assertEquals(before, m.state.value.camera); assertFalse(m.state.value.locating)
    }
    @Test fun datelineBoundsSplitAndDeduplicateWhileInvalidBoundsNeverReachTheRepository() = runTest {
        val f = Fixture(); val m = model(f); advanceUntilIdle()
        m.viewport(viewport(Double.NaN, 108.0)); advanceUntilIdle(); assertTrue(f.boxes.isEmpty())
        m.viewport(viewport(170.0, -170.0)); advanceUntilIdle()
        assertEquals(listOf("170.0,-7.0,180.0,-5.0", "-180.0,-7.0,-170.0,-5.0"), f.boxes)
        assertEquals(1, m.state.value.markers.value?.markers?.size)
        assertTrue(viewport().copy(south = 6.0, north = 5.0).boundingBoxes().isEmpty())
        assertEquals(listOf("-180.0,-7.0,-170.0,-5.0"), viewport(180.0, -170.0).boundingBoxes())
    }
    @Test fun retryAfterIsRespectedAndBackRetainsTheCameraAndCompletedRails() = runTest {
        val f = Fixture(); var now = 0L; f.topFailure = true
        val m = model(f) { now }; advanceUntilIdle(); assertEquals(503, m.state.value.location.failure?.status)
        val count = f.topCalls; f.topFailure = false; m.retry(); advanceUntilIdle(); assertEquals(count, f.topCalls)
        now = 2_000; m.retry(); advanceUntilIdle(); assertEquals(f.a.id, m.state.value.location.value?.id)
        m.viewport(viewport()); advanceUntilIdle(); val camera = m.state.value.camera; val details = f.details.size
        m.detach(); m.attach("id"); advanceUntilIdle()
        assertEquals(camera, m.state.value.camera); assertEquals(details, f.details.size)
        assertNotNull(m.state.value.spots.value)
    }

    private class Fixture {
        val base = TravelerFixture()
        val a = CatalogEntry("location-a", "a", "Location A", null, CatalogKind.LOCATION, null, geo = GeoPoint(-6.0, 107.0), locationLevel = "city")
        val b = a.copy(id = "location-b", slug = "b", title = "Location B", geo = GeoPoint(-7.0, 108.0))
        val spot = base.spot.copy(geo = GeoPoint(-6.1, 107.1))
        var nearest: CatalogEntry? = b
        val boxes = mutableListOf<String>(); val details = mutableListOf<String>(); val spotScopes = mutableListOf<String?>()
        var topCalls = 0; var topFailure = false
        var beforeDetail: suspend (CatalogEntry) -> Unit = {}
        var search: suspend (String) -> List<CatalogEntry> = { listOf(a, b) }
        var markers: suspend (String) -> CatalogMapPage = { CatalogMapPage(listOf(spot), false) }
        val catalog = object : TravelerCatalog by base.catalog {
            override suspend fun topLocations(locale: String, perPage: Int): CatalogResult<List<CatalogEntry>> {
                topCalls++; return if (topFailure) CatalogResult.Maintenance(2) else CatalogResult.Ready(listOf(a))
            }
            override suspend fun detail(item: CatalogEntry, locale: String): CatalogResult<CatalogEntry> {
                details += item.id; beforeDetail(item); return CatalogResult.Ready(item)
            }
            override suspend fun childRegions(parentId: String, locale: String) = CatalogResult.Ready(emptyList<CatalogEntry>())
            override suspend fun spots(locale: String, locationId: String?, perPage: Int): CatalogResult<List<CatalogEntry>> {
                spotScopes += locationId; return CatalogResult.Ready(listOf(spot))
            }
            override suspend fun mapMarkers(bbox: String): CatalogResult<CatalogMapPage> { boxes += bbox; return CatalogResult.Ready(markers(bbox)) }
            override suspend fun searchLocations(query: String, locale: String) = CatalogResult.Ready(search(query))
            override suspend fun nearestLocation(point: GeoPoint) = CatalogResult.Ready(nearest)
        }
    }
}
