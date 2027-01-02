package com.floopel.feature.traveler.presentation

import androidx.lifecycle.ViewModelStore
import com.floopel.feature.traveler.domain.model.SystemMaintenanceNotice
import com.floopel.feature.traveler.domain.repository.TravelerSystemMaintenance
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class SystemAvailabilityStateTest {
    private val dispatcher = StandardTestDispatcher()
    private val stores = mutableListOf<ViewModelStore>()
    @BeforeTest fun before() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun after() { stores.forEach(ViewModelStore::clear); Dispatchers.resetMain() }
    private class Port : TravelerSystemMaintenance {
        override val maintenance = MutableStateFlow<SystemMaintenanceNotice?>(SystemMaintenanceNotice(1, 1_000))
        var remaining = 1L
        var probes = 0
        var release: suspend () -> Unit = {}
        var available = false
        override fun maintenanceRetrySecondsRemaining() = remaining
        override suspend fun recheckSystemMaintenance(): Boolean {
            probes++; release()
            if (available) maintenance.value = null
            return available
        }
    }
    private fun model(port: Port) = SystemAvailabilityViewModel(port).also { stores += ViewModelStore().apply { put("test", it) } }
    @Test fun countdownAndConcurrentTapsCannotBypassTheSingleReadOnlyProbe() = runTest {
        val port = Port(); val model = model(port); runCurrent()
        model.recheck(); assertEquals(0, port.probes)
        port.remaining = 0; advanceTimeBy(1_000); runCurrent(); assertEquals(0L, model.state.value.seconds)
        val gate = CompletableDeferred<Unit>(); port.release = { gate.await() }
        model.recheck(); model.recheck(); runCurrent()
        assertEquals(1, port.probes); assertTrue(model.state.value.checking)
        gate.complete(Unit); runCurrent()
        assertTrue(model.state.value.blocked); assertFalse(model.state.value.checking)
        port.available = true; model.recheck(); runCurrent()
        assertFalse(model.state.value.blocked); assertEquals(2, port.probes)
    }
    @Test fun networkFailureKeepsTheAuthoritativeLatchAndAllowsAUserRetry() = runTest {
        val port = Port(); port.remaining = 0; port.release = { error("Synthetic offline") }
        val model = model(port); runCurrent(); model.recheck(); runCurrent()
        assertTrue(model.state.value.blocked); assertFalse(model.state.value.checking)
        port.release = {}; port.available = true; model.recheck(); runCurrent()
        assertFalse(model.state.value.blocked); assertEquals(2, port.probes)
    }
}
