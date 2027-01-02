package com.floopel.feature.traveler.presentation

import androidx.lifecycle.ViewModelStore
import com.floopel.feature.traveler.domain.model.CatalogResult
import com.floopel.feature.traveler.domain.repository.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class AppUpdateStateTest {
    private val dispatcher = StandardTestDispatcher()
    private val stores = mutableListOf<ViewModelStore>()
    @BeforeTest fun before() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun after() { stores.forEach(ViewModelStore::clear); Dispatchers.resetMain() }
    private val required = AppUpdateEvaluation.Configured(true, "fixture-r1", "https://play.google.com/store/apps/details?id=com.example.fixture")
    private class Port(override val cached: AppUpdateEvaluation.Configured?) : TravelerAppUpdateRepository {
        var result: CatalogResult<AppUpdateEvaluation> = CatalogResult.NetworkError
        var reads = 0
        var gate: suspend () -> Unit = {}
        override suspend fun check(): CatalogResult<AppUpdateEvaluation> { reads++; gate(); return result }
    }
    private fun model(port: Port) = AppUpdateViewModel(port).also { stores += ViewModelStore().apply { put("test", it) } }
    @Test fun cacheAndServerRequiredCannotBeBypassedByFailedChecksOrOpeningTheStore() = runTest {
        val port = Port(required); val model = model(port); advanceUntilIdle()
        assertTrue(model.state.value.required); assertTrue(model.state.value.unavailable)
        model.openStore { false }; assertTrue(model.state.value.storeFailed); assertTrue(model.state.value.required)
        model.openStore { true }; assertFalse(model.state.value.storeFailed); assertTrue(model.state.value.required)
        port.result = CatalogResult.Ready(required.copy(required = false, revision = "fixture-r2")); model.check(); advanceUntilIdle()
        assertFalse(model.state.value.required); assertFalse(model.state.value.unavailable)
    }
    @Test fun unconfiguredRemainsDistinctFromSupportedAndDoesNotInventAMinimum() = runTest {
        val port = Port(null); port.result = CatalogResult.Ready(AppUpdateEvaluation.Unconfigured)
        val model = model(port); advanceUntilIdle()
        assertFalse(model.state.value.required); assertTrue(model.state.value.unconfigured)
        assertNull(model.state.value.requirement); assertFalse(model.state.value.unavailable)
    }
    @Test fun concurrentResumeEventsJoinTheSingleActiveRead() = runTest {
        val port = Port(null); val gate = CompletableDeferred<Unit>(); port.gate = { gate.await() }
        val model = model(port); model.check(); model.check(); runCurrent(); assertEquals(1, port.reads)
        gate.complete(Unit); advanceUntilIdle(); assertFalse(model.state.value.checking)
    }
}
