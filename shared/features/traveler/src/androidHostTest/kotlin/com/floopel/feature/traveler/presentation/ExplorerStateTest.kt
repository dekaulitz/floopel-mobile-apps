package com.floopel.feature.traveler.presentation

import androidx.lifecycle.ViewModelStore
import com.floopel.feature.traveler.TravelerMapViewport
import com.floopel.feature.traveler.TravelerMapLocationStatus
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerCatalog
import com.floopel.feature.traveler.domain.repository.TravelerTripRepository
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
    private fun model(f: Fixture, now: () -> Long = { 0L }) = ExplorerViewModel(f.catalog, f.trips, f.base.identity, dispatcher, now)
        .also { owners += ViewModelStore().apply { put("explorer", it) }; it.attach("id") }
    private fun viewport(west: Double = 106.0, east: Double = 108.0) = TravelerMapViewport(GeoPoint(-6.0, 107.0), 12f, west, -7.0, east, -5.0)

    @Test fun deviceFixWinsBeforeAnyCatalogDefaultAndReturningPreservesPan() = runTest {
        val f = Fixture()
        val m = ExplorerViewModel(f.catalog, f.trips, f.base.identity, dispatcher)
        owners += ViewModelStore().apply { put("explorer", m) }
        val fix = CompletableDeferred<GeoPoint>()
        m.attach("id") { fix.await() }
        runCurrent()
        assertTrue(m.state.value.locating)
        assertEquals(0, f.topCalls)
        val point = GeoPoint(-6.83, 107.55)
        fix.complete(point)
        advanceUntilIdle()
        assertEquals(0, f.topCalls)
        assertEquals(f.b.id, f.spotScopes.single())
        assertEquals(point, m.state.value.camera.points.single())
        assertEquals(16f, m.state.value.camera.zoom)
        m.viewport(viewport(), cameraKey = "initial")
        assertEquals(point, m.state.value.camera.points.single())
        m.viewport(viewport())
        val pan = m.state.value.camera
        m.detach()
        m.attach("id") { error("Returning from detail should not recenter") }
        advanceUntilIdle()
        assertEquals(pan, m.state.value.camera)
        m.position(TravelerMapLocationStatus.READY) { point }
        advanceUntilIdle()
        assertEquals(point, m.state.value.camera.points.single())
        assertEquals(16f, m.state.value.camera.zoom)
    }

    @Test fun explicitSearchWinsOverAutoLocationAndPendingFixCannotOverrideSelection() = runTest {
        val f = Fixture()
        val m = ExplorerViewModel(f.catalog, f.trips, f.base.identity, dispatcher)
        owners += ViewModelStore().apply { put("explorer", m) }
        val slow = CompletableDeferred<GeoPoint>()
        m.attach("id") { withContext(NonCancellable) { slow.await() } }
        runCurrent()
        m.select(f.a)
        slow.complete(GeoPoint(-6.83, 107.55))
        advanceUntilIdle()
        assertEquals(f.a.geo, m.state.value.camera.points.single())
        m.detach()
        m.selectFromSearch(f.spot)
        var attempts = 0
        m.attach("id") { attempts++; null }
        advanceUntilIdle()
        assertEquals(0, attempts)
        assertEquals(f.spot.geo, m.state.value.camera.points.single())
        assertEquals(f.spot.id, m.state.value.focusedSpot)
        assertTrue(m.state.value.camera.focusOnSpot)
        val firstKey = m.state.value.camera.key
        m.viewport(viewport())
        advanceUntilIdle()
        assertFalse(m.state.value.camera.focusOnSpot)
        m.detach()
        m.selectFromSearch(f.spot)
        m.attach("id")
        advanceUntilIdle()
        assertNotEquals(firstKey, m.state.value.camera.key)
        assertTrue(m.state.value.camera.focusOnSpot)
        assertEquals(f.spot.geo, m.state.value.camera.points.single())
    }

    @Test fun rapidCameraMovesDebounceToTheLatestBoundsWithoutReloadingLocationRails() = runTest {
        val f = Fixture(); val m = model(f); advanceUntilIdle(); val details = f.details.size
        m.viewport(viewport()); advanceTimeBy(100); m.viewport(viewport(107.0, 109.0)); advanceTimeBy(299)
        assertTrue(f.boxes.isEmpty()); advanceUntilIdle()
        assertEquals(listOf("107.0,-7.0,109.0,-5.0"), f.boxes)
        assertEquals(details, f.details.size); assertEquals(f.a.id, m.state.value.location.value?.id)
        assertEquals(listOf(f.spot.id), m.state.value.markers.value?.markers?.map { it.id })
        assertEquals(listOf(GeoPoint(-6.0, 107.0)), m.state.value.camera.points)
    }
    @Test fun panFreezesVisibleMarkersAndResumesEvenWhenBoundsReturnToTheSameArea() = runTest {
        val f = Fixture()
        val m = model(f)
        advanceUntilIdle()
        val other = f.spot.copy(id = "second")
        f.markers = { CatalogMapPage(listOf(f.spot, other), false) }
        m.viewport(viewport()); advanceUntilIdle()
        val first = m.state.value.markers.value
        val delayed = CompletableDeferred<Unit>()
        f.markers = {
            withContext(NonCancellable) { delayed.await() }
            CatalogMapPage(listOf(other), false)
        }
        val shifted = viewport(107.0, 109.0)
        m.viewport(shifted); advanceTimeBy(310); runCurrent()
        assertTrue(m.state.value.markers.loading)
        m.gestureStarted()
        delayed.complete(Unit); advanceUntilIdle()
        assertEquals(first, m.state.value.markers.value)
        assertFalse(m.state.value.markers.loading)
        f.markers = { CatalogMapPage(listOf(other, f.spot), false) }
        m.viewport(shifted); advanceUntilIdle()
        assertEquals(3, f.boxes.size)
        assertEquals(f.spot.id, m.state.value.fallbackMarkerId)
        assertEquals(other, m.state.value.markers.value!!.markers.first())
        f.markers = { CatalogMapPage(listOf(other), false) }
        m.viewport(viewport()); advanceUntilIdle()
        assertEquals(other.id, m.state.value.fallbackMarkerId)
    }

    @Test fun reenteringExplorerRefreshesMarkerHintsOnceWithoutRecenteringOrRefetchingDetails() = runTest {
        val f = Fixture()
        val m = model(f)
        advanceUntilIdle()
        var style: SpotMarkerStyle? = null
        f.markers = { CatalogMapPage(listOf(f.spot.copy(categorySlug = "heritage", markerStyle = style)), false) }
        m.viewport(viewport())
        advanceUntilIdle()
        val camera = m.state.value.camera
        val detailReads = f.details.size
        assertNull(m.previewSpots(f.spot.id, "id").single().markerStyle)
        m.detach()
        style = SpotMarkerStyle("museum", "#A95416")
        m.attach("id")
        m.viewport(viewport())
        advanceUntilIdle()
        assertEquals(style, m.previewSpots(f.spot.id, "id").single().markerStyle)
        assertEquals(2, f.boxes.size)
        assertEquals(camera, m.state.value.camera)
        assertEquals(detailReads, f.details.size)
    }

    @Test fun oversizedMapCancelsQueuedMarkersThenZoomingInRestoresThemAtTheAllowedLimit() = runTest {
        val f = Fixture(); val m = model(f); advanceUntilIdle()
        val limit = viewport(90.0, 130.0).copy(south = -20.0, north = 20.0)
        m.viewport(viewport()); advanceTimeBy(100)
        m.viewport(limit.copy(east = 130.01)); advanceUntilIdle()
        assertTrue(m.state.value.zoomRequired)
        assertFalse(m.state.value.markers.loading)
        assertNull(m.state.value.markers.failure)
        assertTrue(f.boxes.isEmpty())
        m.viewport(limit); advanceUntilIdle()
        assertFalse(m.state.value.zoomRequired)
        assertEquals(listOf("90.0,-20.0,130.0,20.0"), f.boxes)
        assertEquals(f.spot.id, m.state.value.markers.value?.markers?.single()?.id)
        m.viewport(limit.copy(west = 170.0, east = -130.0)); advanceUntilIdle()
        assertTrue(m.state.value.zoomRequired)
        assertNull(m.state.value.markers.value)
        assertEquals(1, f.boxes.size)
        m.viewport(limit.copy(west = 150.0, east = -150.0)); advanceUntilIdle()
        assertFalse(m.state.value.zoomRequired)
        assertEquals(3, f.boxes.size)
    }
    @Test fun bandungPanMovesCardsWithThePinsEvenWhenTheCityStaysTheSame() = runTest {
        val f = Fixture()
        val m = model(f)
        advanceUntilIdle()
        f.nearest = f.a
        val braga = f.spot.copy(title = "Jalan Braga", geo = GeoPoint(-6.9179137, 107.609448))
        val asia = braga.copy(id = "museum", title = "Museum KAA", geo = GeoPoint(-6.92114, 107.60922))
        val sate = braga.copy(id = "sate", title = "Museum Gedung Sate", geo = GeoPoint(-6.902459, 107.61873))
        val first = TravelerMapViewport(braga.geo!!, 15f, 107.60, -6.93, 107.612, -6.91)
        f.markers = { CatalogMapPage(listOf(asia, braga), false) }
        m.viewport(first)
        advanceUntilIdle()
        assertEquals(listOf(braga.id, asia.id), m.state.value.nearbySpots().map { it.id })
        m.gestureStarted()
        m.viewport(first.copy(center = asia.geo!!, south = -6.932))
        advanceUntilIdle()
        assertEquals(asia.id, m.state.value.nearbySpots().first().id)
        f.markers = { CatalogMapPage(listOf(sate), false) }
        m.gestureStarted()
        m.viewport(first.copy(center = sate.geo!!, north = -6.89, east = 107.63))
        advanceUntilIdle()
        assertEquals(listOf(sate), m.state.value.nearbySpots())
        assertEquals(listOf<String?>(f.a.id), f.spotScopes)
        f.markers = { CatalogMapPage(emptyList(), false) }
        m.gestureStarted()
        m.viewport(first.copy(center = GeoPoint(-6.9, 107.66), west = 107.65, east = 107.67))
        advanceUntilIdle()
        assertTrue(m.state.value.nearbySpots().isEmpty())
        m.widenArea()
        assertEquals(14f, m.state.value.camera.zoom)
    }

    @Test fun crossingToAnotherCityUpdatesContextOnlyAfterSettlingAndDoesNotRecenter() = runTest {
        val f = Fixture()
        val m = model(f)
        advanceUntilIdle()
        val cameraKey = m.state.value.camera.key
        m.viewport(viewport())
        advanceUntilIdle()
        m.gestureStarted()
        m.viewport(viewport().copy(center = GeoPoint(-6.3, 107.0), north = -5.3))
        advanceTimeBy(180)
        m.gestureStarted()
        val point = GeoPoint(-6.9, 108.05)
        m.viewport(viewport().copy(center = point, west = 107.9, east = 108.2))
        advanceUntilIdle()
        assertEquals(listOf<String?>(f.a.id, f.b.id), f.spotScopes)
        assertEquals(f.b.id, m.state.value.location.value?.id)
        assertEquals(cameraKey, m.state.value.camera.key)
        assertEquals(listOf(point), m.state.value.camera.points)
        f.nearest = null
        m.gestureStarted()
        m.viewport(viewport().copy(center = GeoPoint(-6.6, 107.7)))
        advanceUntilIdle()
        assertNull(m.state.value.location.value)
        assertTrue(m.state.value.viewportOnly)
        assertEquals(listOf(f.spot), m.state.value.nearbySpots())
    }

    @Test fun failedPanKeepsThePinsAndRecoversTheCityOnRetryOrRefresh() = runTest {
        for (refresh in listOf(false, true)) {
            val f = Fixture()
            val m = model(f)
            advanceUntilIdle()
            m.viewport(viewport())
            advanceUntilIdle()
            val point = GeoPoint(-6.9, 108.05)
            val target = viewport().copy(center = point, west = 107.9, east = 108.2)
            val spot = f.spot.copy(id = "spot-b", geo = point)
            f.markers = { CatalogMapPage(listOf(spot), false) }
            f.lookup = { CatalogResult.NetworkError }
            m.gestureStarted()
            m.viewport(target)
            advanceUntilIdle()
            val failed = m.state.value
            assertEquals(listOf(spot), failed.nearbySpots())
            assertTrue(failed.viewportOnly)
            assertNotNull(failed.location.failure)
            assertNull(failed.location.value)
            assertNull(failed.quests.value)
            assertNull(failed.trips.value)
            assertNull(failed.stories.value)
            f.lookup = { CatalogResult.Ready(f.b) }
            m.viewport(target)
            advanceUntilIdle()
            assertEquals(listOf(point), f.lookups)
            if (refresh) m.refreshContent() else m.retry()
            advanceUntilIdle()
            assertEquals(listOf(point, point), f.lookups)
            assertEquals(listOf<String?>(f.a.id, f.b.id), f.spotScopes)
            assertEquals(f.b.id, m.state.value.location.value?.id)
            assertNull(m.state.value.location.failure)
            assertEquals(failed.camera, m.state.value.camera)
        }
    }

    @Test fun panRetryRespectsRateLimitAndUsesOnlyTheLatestCenter() = runTest {
        val f = Fixture()
        var now = 0L
        val m = model(f) { now }
        advanceUntilIdle()
        f.lookup = { CatalogResult.HttpError(429, 2) }
        val first = GeoPoint(-6.8, 107.9)
        val last = GeoPoint(-6.9, 108.0)
        m.gestureStarted()
        m.viewport(viewport().copy(center = first))
        advanceUntilIdle()
        f.lookup = { CatalogResult.Ready(f.b) }
        m.gestureStarted()
        m.viewport(viewport().copy(center = last))
        m.retry()
        m.refreshContent()
        advanceUntilIdle()
        assertEquals(listOf(first), f.lookups)
        now = 2_000
        m.retry()
        m.retry()
        advanceUntilIdle()
        assertEquals(listOf(first, last), f.lookups)
        assertEquals(f.b.id, m.state.value.location.value?.id)
        assertEquals(listOf(last), m.state.value.camera.points)
    }

    @Test fun pendingPanDoesNotDismissNewSearchOrLoadItsOldCity() = runTest {
        val f = Fixture()
        val m = model(f)
        advanceUntilIdle()
        m.gestureStarted()
        m.viewport(viewport().copy(center = f.b.geo!!))
        m.openSearch()
        advanceUntilIdle()
        assertEquals(ExplorerOverlay.SEARCH, m.state.value.overlay)
        assertEquals(f.a.id, m.state.value.location.value?.id)
        assertEquals(listOf<String?>(f.a.id), f.spotScopes)
        m.closeOverlay()
        advanceUntilIdle()
        assertEquals(f.b.id, m.state.value.location.value?.id)
        assertEquals(listOf<String?>(f.a.id, f.b.id), f.spotScopes)
    }

    @Test fun cityAndNearbyStayInSyncAfterZoomOrAQuickVisitToDetails() = runTest {
        for (returnFromDetail in listOf(false, true)) {
            val f = Fixture()
            val m = model(f)
            advanceUntilIdle()
            m.viewport(viewport())
            advanceUntilIdle()
            val target = TravelerMapViewport(requireNotNull(f.b.geo), 14f, 107.9, -7.1, 108.1, -6.9)
            val spot = f.spot.copy(id = "spot-b", geo = target.center)
            f.markers = { CatalogMapPage(listOf(spot), false) }
            m.gestureStarted()
            m.viewport(target)
            advanceTimeBy(350)
            assertEquals(spot, m.state.value.nearbySpots().single())
            assertEquals(f.a.id, m.state.value.location.value?.id)
            if (returnFromDetail) {
                m.detach()
                advanceUntilIdle()
                m.attach("id")
            } else {
                m.gestureStarted()
                m.viewport(target.copy(zoom = 15f, west = 107.95, east = 108.05))
            }
            advanceUntilIdle()
            assertEquals(spot, m.state.value.nearbySpots().single())
            assertEquals(f.b.id, m.state.value.location.value?.id)
            assertEquals(listOf<String?>(f.a.id, f.b.id), f.spotScopes)
            assertEquals(target.center, m.state.value.camera.points.single())
        }
    }

    @Test fun explicitLocationOrSessionChangeReplacesAPausedPan() = runTest {
        for (changeSession in listOf(false, true)) {
            val f = Fixture()
            val m = model(f)
            advanceUntilIdle()
            m.gestureStarted()
            m.viewport(viewport().copy(center = requireNotNull(f.b.geo)))
            m.openSearch()
            advanceUntilIdle()
            if (changeSession) {
                m.detach()
                f.base.identityState.value = f.base.identityState.value.copy(generation = 2)
                m.attach("id")
            } else m.select(f.a)
            advanceUntilIdle()
            m.viewport(viewport())
            advanceUntilIdle()
            assertEquals(f.a.id, m.state.value.location.value?.id)
            assertFalse(f.b.id in f.spotScopes)
        }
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
    @Test fun gpsOutsideCatalogNeverKeepsCountryOrPreviousAreaRecommendations() = runTest {
        val f = Fixture()
        val m = model(f)
        advanceUntilIdle()
        assertNotNull(m.state.value.spots.value)
        for (fallback in listOf(f.a.copy(locationLevel = "country"), null)) {
            f.nearest = fallback
            m.position(TravelerMapLocationStatus.READY) { GeoPoint(37.42, -122.08) }
            advanceUntilIdle()
            assertTrue(m.state.value.viewportOnly)
            assertNull(m.state.value.location.value)
            assertNull(m.state.value.spots.value)
            assertNull(m.state.value.quests.value)
            f.markers = { CatalogMapPage(emptyList(), false) }
            m.viewport(TravelerMapViewport(GeoPoint(37.42, -122.08), 14f, -123.0, 37.0, -122.0, 38.0))
            advanceUntilIdle()
            assertTrue(m.state.value.markers.value!!.markers.isEmpty())
            m.detach()
            m.attach("id")
            advanceUntilIdle()
            assertTrue(m.state.value.viewportOnly)
            m.select(f.b)
            advanceUntilIdle()
            assertFalse(m.state.value.viewportOnly)
            assertEquals(f.b.id, m.state.value.location.value?.id)
        }
    }

    @Test fun positionOnlyOpensActivationWhenLocationServicesAreDisabled() = runTest {
        val f = Fixture(); val m = model(f); advanceUntilIdle(); var calls = 0
        for (status in listOf(TravelerMapLocationStatus.SERVICES_DISABLED)) {
            m.position(status) { calls++; GeoPoint(-6.0, 107.0) }; advanceUntilIdle()
            assertEquals(0, calls); assertEquals(ExplorerOverlay.DEVICE, m.state.value.overlay)
            assertFalse(m.state.value.locating); m.closeOverlay()
        }
    }
    @Test fun firstPositionRequestExplainsAccessBeforeCallingTheNativeProvider() = runTest {
        val f = Fixture(); val m = model(f); advanceUntilIdle(); var nativeRequests = 0
        m.position(TravelerMapLocationStatus.PERMISSION_REQUIRED) { nativeRequests++; null }; advanceUntilIdle()
        assertEquals(0, nativeRequests); assertEquals(ExplorerOverlay.PERMISSION, m.state.value.overlay)
        m.declinePosition()
        m.confirmPosition(TravelerMapLocationStatus.PERMISSION_REQUIRED) { nativeRequests++; GeoPoint(-6.12, 107.21) }
        advanceUntilIdle()
        assertEquals(0, nativeRequests); assertEquals(ExplorerOverlay.DENIED, m.state.value.overlay)
        m.closeOverlay()
        m.position(TravelerMapLocationStatus.PERMISSION_REQUIRED) { nativeRequests++; null }
        m.confirmPosition(TravelerMapLocationStatus.PERMISSION_REQUIRED) { nativeRequests++; null }
        m.confirmPosition(TravelerMapLocationStatus.PERMISSION_REQUIRED) { nativeRequests++; GeoPoint(-6.12, 107.21) }
        advanceUntilIdle()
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

    @Test fun areaPreviewComesFromThePageAndCannotFollowAnAreaChange() = runTest {
        val f = Fixture()
        val preview = OpenTripRoutePreview(listOf("Benteng", "Benteng"), "08:00")
        val requests = mutableListOf<String?>()
        val details = mutableListOf<String>()
        f.trips = object : TravelerTripRepository by f.base.trips {
            override suspend fun openTrips(query: OpenTripQuery): CatalogResult<OpenTripPage> {
                requests += query.locationId
                val trip = f.base.openTrip.copy(routePreview = preview.takeIf { query.locationId == f.a.id })
                return CatalogResult.Ready(OpenTripPage(listOf(trip), null))
            }
            override suspend fun openTripStops(id: String, cursor: String?): CatalogResult<OpenTripStopPage> {
                details += id
                return CatalogResult.NetworkError
            }
        }
        val m = model(f)
        advanceUntilIdle()
        assertEquals(preview, m.state.value.trips.value!!.items.single().routePreview)
        m.select(f.b)
        advanceUntilIdle()
        assertNull(m.state.value.trips.value!!.items.single().routePreview)
        assertEquals(listOf(f.a.id, f.b.id), requests.toList())
        assertTrue(details.isEmpty())
    }

    private class Fixture {
        val base = TravelerFixture()
        var trips: TravelerTripRepository = base.trips
        val a = CatalogEntry("location-a", "a", "Location A", null, CatalogKind.LOCATION, null, geo = GeoPoint(-6.0, 107.0), locationLevel = "city")
        val b = a.copy(id = "location-b", slug = "b", title = "Location B", geo = GeoPoint(-7.0, 108.0))
        val spot = base.spot.copy(geo = GeoPoint(-6.1, 107.1))
        var nearest: CatalogEntry? = b
        val lookups = mutableListOf<GeoPoint>()
        var lookup: suspend (GeoPoint) -> CatalogResult<CatalogEntry?> = { CatalogResult.Ready(nearest) }
        val boxes = mutableListOf<String>(); val details = mutableListOf<String>(); val spotScopes = mutableListOf<String?>()
        var topCalls = 0; var topFailure = false
        var beforeDetail: suspend (CatalogEntry) -> Unit = {}
        var search: suspend (String) -> List<CatalogEntry> = { listOf(a, b) }
        var markers: suspend (String) -> CatalogMapPage = { CatalogMapPage(listOf(spot), false) }
        val catalog = object : TravelerCatalog by base.catalog {
            override suspend fun topLocations(locale: String, perPage: Int, citiesOnly: Boolean): CatalogResult<List<CatalogEntry>> {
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
            override suspend fun nearestLocation(point: GeoPoint): CatalogResult<CatalogEntry?> {
                lookups += point
                return lookup(point)
            }
        }
    }
}
