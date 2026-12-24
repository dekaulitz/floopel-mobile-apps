package com.floopel.feature.traveler.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.floopel.feature.traveler.domain.repository.TravelerSystemMaintenance
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal data class SystemAvailabilityState(val blocked: Boolean = false, val checking: Boolean = false, val seconds: Long = 0)

/** Availability probes are read-only; no captured user command is replayed after recovery. */
internal class SystemAvailabilityViewModel(private val maintenance: TravelerSystemMaintenance) : ViewModel() {
    private val mutable = MutableStateFlow(SystemAvailabilityState(maintenance.maintenance.value != null,
        seconds = maintenance.maintenanceRetrySecondsRemaining()))
    val state = mutable.asStateFlow()
    init {
        viewModelScope.launch {
            maintenance.maintenance.collectLatest { notice ->
                mutable.update { it.copy(blocked = notice != null, seconds = maintenance.maintenanceRetrySecondsRemaining()) }
                if (notice != null) while (isActive && maintenance.maintenanceRetrySecondsRemaining() > 0) {
                    delay(1_000)
                    mutable.update { it.copy(seconds = maintenance.maintenanceRetrySecondsRemaining()) }
                }
            }
        }
    }
    fun recheck() {
        if (!mutable.value.blocked || mutable.value.checking || maintenance.maintenanceRetrySecondsRemaining() > 0) return
        mutable.update { it.copy(checking = true) }
        viewModelScope.launch {
            try { maintenance.recheckSystemMaintenance() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { /* The existing authoritative latch remains in force. */ }
            finally { mutable.update { it.copy(checking = false, blocked = maintenance.maintenance.value != null,
                seconds = maintenance.maintenanceRetrySecondsRemaining()) } }
        }
    }
}
