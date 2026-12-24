package com.floopel.feature.traveler.presentation

import androidx.lifecycle.ViewModelStore
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TripBannerCropper
import com.floopel.feature.traveler.presentation.trip.TripBannerCropViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class TripBannerCropStateTest {
    private val dispatcher = StandardTestDispatcher()
    private val stores = mutableListOf<ViewModelStore>()
    private val source = TravelerImage(byteArrayOf(1), "image/jpeg")
    private val output = TravelerImage(byteArrayOf(2), "image/jpeg")
    private val route = TravelerRoute(Destination.TRIP_FORM, "plan", operationKey = "create-one")
    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun close() { stores.forEach(ViewModelStore::clear); dispatcher.scheduler.advanceUntilIdle(); Dispatchers.resetMain() }
    private fun model(cropper: TripBannerCropper) = TripBannerCropViewModel(cropper).also { m -> stores += ViewModelStore().apply { put("crop", m) } }
    @Test fun selectingAndCancelingNeverExportsOrDeliversBytes() = runTest {
        var exports = 0; var deliveries = 0
        val m = model { _, _ -> exports++; TripBannerCropResult.Ready(output) }
        m.open(source, route, 1, "Trip") { deliveries++ }
        m.apply(); advanceUntilIdle(); assertEquals(0, exports) // preview is not ready
        m.previewReady(true); m.cancel(); m.apply(); advanceUntilIdle()
        assertEquals(0, exports); assertEquals(0, deliveries); assertNull(m.state.value.image)
    }
    @Test fun confirmationExportsTheSelectedTransformAndDeliversExactlyOnce() = runTest {
        var exports = 0; val received = mutableListOf<TravelerImage>(); val selected = TripBannerCrop(panY = 1.5f)
        val m = model { image, crop -> assertSame(source, image); assertEquals(selected, crop); exports++; delay(10); TripBannerCropResult.Ready(output) }
        m.open(source, route, 1, "Trip", received::add); m.previewReady(true); m.transform(selected)
        m.apply(); m.apply(); advanceUntilIdle()
        assertEquals(1, exports); assertEquals(listOf(output), received); assertNull(m.state.value.image)
    }
    @Test fun routeOrAccountChangeDiscardsEvenANoncancellableLateExport() = runTest {
        for (changeAccount in listOf(false, true)) {
            val release = CompletableDeferred<Unit>(); var delivered = 0
            val m = model { _, _ -> withContext(NonCancellable) { release.await(); TripBannerCropResult.Ready(output) } }
            m.open(source, route, 1, "Trip") { delivered++ }; m.previewReady(true); m.apply(); runCurrent()
            m.invalidate(if (changeAccount) route else TravelerRoute(Destination.PROFILE), if (changeAccount) 2 else 1)
            release.complete(Unit); advanceUntilIdle()
            assertEquals(0, delivered); assertNull(m.state.value.image)
        }
    }
    @Test fun resourceFailurePreservesTheSelectionForRetryWithoutConfirmingIt() = runTest {
        var calls = 0; var delivered = 0
        val m = model { _, _ -> if (++calls == 1) TripBannerCropResult.ResourceLimited else TripBannerCropResult.Ready(output) }
        m.open(source, route, 1, "Trip") { delivered++ }; m.previewReady(true); m.apply(); advanceUntilIdle()
        assertTrue(m.state.value.failure); assertSame(source, m.state.value.image); assertEquals(0, delivered)
        m.apply(); advanceUntilIdle(); assertEquals(1, delivered)
    }
}
