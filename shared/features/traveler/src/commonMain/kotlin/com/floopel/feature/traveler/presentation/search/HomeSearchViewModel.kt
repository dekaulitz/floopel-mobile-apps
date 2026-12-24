package com.floopel.feature.traveler.presentation.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerCatalog
import com.floopel.feature.traveler.domain.repository.TravelerIdentity
import com.floopel.feature.traveler.presentation.ReadState
import com.floopel.feature.traveler.presentation.result
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.time.Clock

internal enum class HomeSearchType(val kind: CatalogKind?) {
    ALL(null), LOCATION(CatalogKind.LOCATION), SPOT(CatalogKind.SPOT), COLLECTION(CatalogKind.COLLECTION)
}

internal data class HomeSearchState(
    val query: String = "",
    val type: HomeSearchType = HomeSearchType.ALL,
    val area: CatalogEntry? = null,
    val results: ReadState<List<CatalogEntry>> = ReadState(),
    val areaPickerOpen: Boolean = false,
    val areaQuery: String = "",
    val areaResults: ReadState<List<CatalogEntry>> = ReadState(),
)

/** A retained read-only Search owner. No marketplace repository or cursor belongs to this flow. */
internal class HomeSearchViewModel(
    private val catalog: TravelerCatalog,
    private val identity: TravelerIdentity,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : ViewModel() {
    private val mutable = MutableStateFlow(HomeSearchState())
    val state = mutable.asStateFlow()
    private var owner = identity.generation
    private var locale = "id"
    private var active = false
    private var signedIn = false
    private var version = 0L
    private var areaVersion = 0L
    private var searchJob: Job? = null
    private var areaJob: Job? = null
    private var sourceKey = ""
    private var initialType = HomeSearchType.ALL
    private val savedSearches = mutableMapOf<String, HomeSearchState>()

    init {
        viewModelScope.launch {
            identity.view.collect { current ->
                signedIn = current.signedIn
                if (current.generation != owner || !current.signedIn) {
                    cancelReads()
                    savedSearches.clear()
                    owner = current.generation
                    mutable.value = HomeSearchState(type = initialType)
                }
            }
        }
    }

    fun attach(language: String, source: String = "", type: HomeSearchType = HomeSearchType.ALL) {
        val changed = locale != language || owner != identity.generation
        if (changed) {
            cancelReads(); locale = language; owner = identity.generation
            savedSearches.clear()
            mutable.value = HomeSearchState(type = type)
        } else if (sourceKey != source) {
            cancelReads()
            savedSearches[sourceKey] = state.value
            mutable.value = savedSearches.remove(source) ?: HomeSearchState(type = type)
        }
        sourceKey = source
        initialType = type
        active = true
        val current = state.value
        if (searchKeywordLength(current.query) >= 3 && current.results.value == null && current.results.failure == null) search()
        if (current.areaPickerOpen) searchAreas()
    }

    fun detach() {
        active = false
        cancelReads()
        mutable.update { it.copy(results = it.results.copy(loading = false), areaResults = it.areaResults.copy(loading = false)) }
    }

    fun resetForLaunch(source: String, type: HomeSearchType) {
        savedSearches.remove(source)
        if (source != sourceKey) return
        cancelReads()
        initialType = type
        mutable.value = HomeSearchState(type = type)
    }

    private fun cancelReads() {
        version++; areaVersion++
        searchJob?.cancel(); areaJob?.cancel()
    }

    fun query(value: String) {
        if (!active) return
        mutable.update { it.copy(query = value) }
        search(debounce = true)
    }

    fun submit() = search()

    fun type(value: HomeSearchType) {
        if (!active || value == state.value.type) return
        mutable.update { it.copy(type = value) }
        search()
    }

    fun clearArea() {
        if (!active) return
        mutable.update { it.copy(area = null) }
        search()
    }

    fun selectArea(value: CatalogEntry) {
        if (!active || value.kind != CatalogKind.LOCATION || value.id.isBlank()) return
        closeArea()
        mutable.update { it.copy(area = value) }
        search()
    }

    fun openArea() {
        if (!active) return
        mutable.update { it.copy(areaPickerOpen = true) }
        searchAreas()
    }

    fun closeArea() {
        areaVersion++; areaJob?.cancel()
        mutable.update { it.copy(areaPickerOpen = false, areaResults = it.areaResults.copy(loading = false)) }
    }

    fun areaQuery(value: String) {
        if (!active) return
        mutable.update { it.copy(areaQuery = value) }
        searchAreas(debounce = true)
    }

    fun retry() {
        if (now() >= (state.value.results.failure?.retryAtMillis ?: 0)) search()
    }

    fun retryAreas() {
        if (now() >= (state.value.areaResults.failure?.retryAtMillis ?: 0)) searchAreas()
    }

    private fun search(debounce: Boolean = false) {
        if (!active || !signedIn) return
        searchJob?.cancel()
        val token = ++version
        val generation = identity.generation
        val request = state.value
        val query = request.query.trim()
        mutable.update { it.copy(results = ReadState(loading = searchKeywordLength(query) >= 3)) }
        if (searchKeywordLength(query) < 3) return
        searchJob = viewModelScope.launch {
            if (debounce) delay(300)
            val result = read { catalog.search(query, locale, locationScope = request.area?.id, kind = request.type.kind) }
            ensureActive()
            if (active && token == version && generation == identity.generation) {
                mutable.update { it.copy(results = result) }
            }
        }
    }

    private fun searchAreas(debounce: Boolean = false) {
        if (!active || !state.value.areaPickerOpen || !signedIn) return
        areaJob?.cancel()
        val token = ++areaVersion
        val generation = identity.generation
        val query = state.value.areaQuery.trim()
        mutable.update { it.copy(areaResults = ReadState(loading = query.isEmpty() || searchKeywordLength(query) >= 3)) }
        if (query.isNotEmpty() && searchKeywordLength(query) < 3) return
        areaJob = viewModelScope.launch {
            if (debounce) delay(300)
            val result = read {
                if (query.isEmpty()) catalog.topLocations(locale)
                else catalog.search(query, locale, kind = CatalogKind.LOCATION)
            }
            ensureActive()
            if (active && state.value.areaPickerOpen && token == areaVersion && generation == identity.generation) {
                mutable.update { it.copy(areaResults = result) }
            }
        }
    }

    private suspend fun <T> read(call: suspend () -> CatalogResult<T>): ReadState<T> {
        val result = try { withContext(worker) { call() } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { CatalogResult.NetworkError }
        currentCoroutineContext().ensureActive()
        return ReadState<T>().result(result, now())
    }
}
