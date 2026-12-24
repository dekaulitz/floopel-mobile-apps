package com.floopel.feature.traveler.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.floopel.feature.traveler.domain.model.CatalogResult
import com.floopel.feature.traveler.domain.repository.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal data class AppUpdateState(val requirement: AppUpdateEvaluation.Configured? = null, val checking: Boolean = false,
    val storeFailed: Boolean = false, val unavailable: Boolean = false, val unconfigured: Boolean = false) {
    val required get() = requirement?.required == true
}

/** Store cancellation/unavailability can never turn a backend-required update into supported. */
internal class AppUpdateViewModel(private val repository: TravelerAppUpdateRepository) : ViewModel() {
    private val mutable = MutableStateFlow(AppUpdateState(requirement = repository.cached))
    val state = mutable.asStateFlow()
    private var read: Job? = null
    init { check() }
    fun check() {
        if (read?.isActive == true) return
        mutable.update { it.copy(checking = true) }
        read = viewModelScope.launch {
            try {
                when (val result = repository.check()) {
                    is CatalogResult.Ready -> when (val verdict = result.value) {
                        is AppUpdateEvaluation.Configured -> mutable.update { it.copy(requirement = verdict, unavailable = false, unconfigured = false) }
                        AppUpdateEvaluation.Unconfigured -> mutable.update { it.copy(unconfigured = true, unavailable = false) }
                    }
                    else -> mutable.update { it.copy(unavailable = true, unconfigured = false) }
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { mutable.update { it.copy(unavailable = true) } }
            finally { mutable.update { it.copy(checking = false) } }
        }
    }
    fun openStore(open: (String) -> Boolean) {
        val requirement = mutable.value.requirement?.takeIf { it.required } ?: return
        val opened = runCatching { open(requirement.updateUrl) }.getOrDefault(false)
        mutable.update { it.copy(storeFailed = !opened) }
    }
}
