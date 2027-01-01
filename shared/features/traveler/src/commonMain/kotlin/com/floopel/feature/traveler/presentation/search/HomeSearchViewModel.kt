package com.floopel.feature.traveler.presentation.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerCatalog
import com.floopel.feature.traveler.domain.repository.TravelerIdentity
import com.floopel.feature.traveler.domain.repository.TravelerDirectory
import com.floopel.feature.traveler.domain.repository.TravelerHits
import com.floopel.feature.traveler.presentation.ReadFailure
import com.floopel.feature.traveler.presentation.ReadState
import com.floopel.feature.traveler.presentation.result
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.time.Clock

internal enum class HomeSearchType(val kind: CatalogKind?) {
    ALL(null), LOCATION(CatalogKind.LOCATION), SPOT(CatalogKind.SPOT), COLLECTION(CatalogKind.COLLECTION)
}

// A refresh keeps the last complete page set visible, but must retry from the first page.
internal enum class SearchLoad { REPLACE, REFRESH, APPEND }

internal data class HomeSearchState(
    val query: String = "",
    val type: HomeSearchType = HomeSearchType.ALL,
    val area: CatalogEntry? = null,
    val results: ReadState<List<CatalogSearchItem>> = ReadState(),
    val submitted: Boolean = false,
    val recent: List<CatalogSearchItem> = emptyList(),
    val areaPickerOpen: Boolean = false,
    val areaQuery: String = "",
    val areaResults: ReadState<List<CatalogEntry>> = ReadState(),
    val category: SpotCategory? = null,
    val categoryPickerOpen: Boolean = false,
    val categories: ReadState<List<SpotCategory>> = ReadState(),
    val nextCursor: String? = null,
    // Browsing /spots by category without a keyword uses the separate catalog contract.
    val nextCategoryPage: Int? = null,
    val totalSpots: Int? = null,
    val grouped: Boolean = false,
    val consumedCursors: Set<String> = emptySet(),
    val consumedTravelerCursors: Set<String> = emptySet(),
    val catalogLoad: SearchLoad = SearchLoad.REPLACE,
    val directoryLoad: SearchLoad = SearchLoad.REPLACE,
    val travelers: ReadState<TravelerHits>? = null,
    val hasDirectory: Boolean = false,
    val expandedTravelers: Boolean = false,
) {
    // A directory can be opened from suggestions before a catalog query is submitted.
    val showResults get() = submitted || expandedTravelers
    val groupedResults get() = showResults && !expandedTravelers && grouped && results.value?.isNotEmpty() == true
    val continuation get() = nextCursor ?: nextCategoryPage
    val appending get() = catalogLoad == SearchLoad.APPEND && results.loading
    val fullDirectory get() = expandedTravelers || query.trimStart().startsWith('@') ||
        showResults && !results.loading && results.value.isNullOrEmpty()
    // A rate limit on a later page must not hide results that are already readable.
    val rateLimited get() = showResults && !results.loading && results.value == null && results.failure?.status == 429
    val spotFilter get() = category?.takeIf { type == HomeSearchType.SPOT }
    val categoryOnly get() = query.isBlank() && spotFilter != null
    val keywordLength get() = searchKeywordLength(
        if (hasDirectory && type == HomeSearchType.ALL) query.trim().removePrefix("@") else query)
    val canSubmit get() = categoryOnly || keywordLength >= 3
}

internal val HomeSearchState.offline: Boolean get() =
    !results.loading && results.failure?.let { it.status == 0 && it.code == null && it.retryAtMillis == 0L } == true

// A stale cursor cannot be retried against a different catalog snapshot.
private val ReadFailure.restartSearch get() = status == 400 || status == 409 || status == 410 || status == 422

internal class HomeSearchViewModel(
    private val catalog: TravelerCatalog,
    private val identity: TravelerIdentity,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
    private val directory: TravelerDirectory? = null,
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
    private var peopleJob: Job? = null
    private var areaJob: Job? = null
    private var categoryJob: Job? = null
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
        mutable.update { it.copy(hasDirectory = directory != null) }
        val current = state.value
        // Either request may have finished before navigation interrupted the other.
        if (current.canSubmit && current.results.value == null && current.results.failure == null) searchCatalog()
        if (current.travelers == null) findTravelers()
        if (current.areaPickerOpen) searchAreas()
    }

    fun detach() {
        active = false
        cancelReads()
        mutable.update { it.copy(results = it.results.copy(loading = false), areaResults = it.areaResults.copy(loading = false),
            categoryPickerOpen = false, categories = it.categories.copy(loading = false)) }
    }

    fun opened(entry: CatalogSearchItem) {
        if (!active || !signedIn || identity.generation != owner) return
        mutable.update { state ->
            state.copy(recent = (listOf(entry) + state.recent).distinctBy { it.searchKey }.take(2))
        }
    }

    fun resetForLaunch(source: String, type: HomeSearchType, category: SpotCategory? = null, language: String = locale) {
        if (locale != language || owner != identity.generation) {
            cancelReads()
            locale = language
            owner = identity.generation
            savedSearches.clear()
            mutable.value = HomeSearchState()
        }
        val selected = category.takeIf { type == HomeSearchType.SPOT }
        if (source != sourceKey) {
            val previous = savedSearches.remove(source)
            savedSearches[source] = HomeSearchState(type = type, recent = previous?.recent.orEmpty(), category = selected)
            return
        }
        cancelReads()
        initialType = type
        mutable.value = HomeSearchState(type = type, recent = state.value.recent, category = selected, hasDirectory = directory != null)
    }

    private fun cancelReads() {
        peopleJob?.cancel()
        mutable.update { state ->
            val people = state.travelers?.takeUnless { it.loading && it.value == null }
            state.copy(travelers = people?.copy(loading = false), results = state.results.copy(loading = false))
        }
        version++; areaVersion++
        searchJob?.cancel(); areaJob?.cancel(); categoryJob?.cancel()
    }

    fun query(value: String) {
        if (!active) return
        mutable.update { it.copy(query = value, expandedTravelers = false,
            submitted = it.showResults && (value.isNotBlank() || it.spotFilter != null)) }
        search(debounce = true)
    }

    fun showAllTravelers() {
        if (active && signedIn && state.value.travelers?.value != null && !state.value.fullDirectory) {
            mutable.update { it.copy(expandedTravelers = true) }
        }
    }

    fun moreTravelers() {
        val current = state.value.travelers ?: return
        if (!current.loading && current.failure == null && current.value?.nextCursor != null &&
            state.value.fullDirectory) findTravelers(load = SearchLoad.APPEND)
    }

    fun retryTravelers() {
        val current = state.value.travelers ?: return
        val failure = current.failure ?: return
        if (!current.loading && now() >= failure.retryAtMillis) {
            findTravelers(load = if (failure.restartSearch || current.value == null) SearchLoad.REPLACE else state.value.directoryLoad)
        }
    }

    private fun findTravelers(debounce: Boolean = false, load: SearchLoad = SearchLoad.REPLACE) {
        val repo = directory ?: return
        val snapshot = state.value
        val query = snapshot.query.trim()
        val generation = owner
        if (!active || !signedIn || generation != identity.generation) return
        peopleJob?.cancel()
        if (snapshot.type != HomeSearchType.ALL || searchKeywordLength(query.removePrefix("@")) !in 3..100) {
            mutable.update { it.copy(travelers = null, consumedTravelerCursors = emptySet()) }
            return
        }
        val previous = snapshot.travelers?.value.takeUnless { load == SearchLoad.REPLACE }
        val cursor = previous?.nextCursor.takeIf { load == SearchLoad.APPEND }
        val consumed = if (cursor == null) emptySet() else snapshot.consumedTravelerCursors + cursor
        mutable.update { it.copy(travelers = ReadState(previous, loading = true), directoryLoad = load) }
        peopleJob = viewModelScope.launch {
            if (debounce) delay(300)
            val response = read { repo.find(query, cursor) }
            ensureActive()
            if (!active || generation != identity.generation || query != state.value.query.trim()) return@launch
            val failure = response.failure
            val next = response.value?.let { result ->
                val prefix = previous?.items.takeIf { load == SearchLoad.APPEND }.orEmpty()
                result.copy(items = (prefix + result.items).distinctBy { it.username.lowercase() },
                    nextCursor = result.nextCursor?.takeUnless { it in consumed })
            }
            val retained = previous.takeUnless { failure?.status in setOf(401, 403, 404) }
            mutable.update { it.copy(
                travelers = if (failure?.status == 404) null else ReadState(next ?: retained, failure = failure),
                consumedTravelerCursors = when {
                    failure != null && retained != null -> snapshot.consumedTravelerCursors
                    next?.nextCursor != null -> consumed
                    else -> emptySet()
                },
                expandedTravelers = it.expandedTravelers && failure?.status != 404,
            ) }
        }
    }

    fun submit() {
        if (!active || !signedIn || !state.value.canSubmit) return
        mutable.update { it.copy(submitted = true) }
        if (state.value.results.value == null && !state.value.results.loading && state.value.results.failure == null) searchCatalog()
    }

    fun backFromResults() {
        if (state.value.expandedTravelers) mutable.update { it.copy(expandedTravelers = false) }
        else editSearch()
    }

    fun editSearch() {
        if (state.value.appending) {
            searchJob?.cancel()
            version++
        }
        mutable.update { it.copy(submitted = false, expandedTravelers = false,
            results = if (it.appending) it.results.copy(loading = false) else it.results) }
    }

    fun type(value: HomeSearchType) {
        if (!active || value == state.value.type) return
        closeCategories()
        mutable.update { it.copy(type = value, category = null, submitted = it.showResults && it.query.isNotBlank()) }
        search()
    }

    fun clearFilters() {
        if (!active) return
        closeCategories()
        mutable.update { it.copy(area = null, type = HomeSearchType.ALL, areaQuery = "", category = null,
            submitted = it.showResults && it.query.isNotBlank()) }
        search()
    }

    fun openCategories() {
        val current = state.value
        if (!active || !signedIn || current.type != HomeSearchType.SPOT || current.areaPickerOpen) return
        mutable.update { it.copy(categoryPickerOpen = true) }
        if (current.categories.loading || now() < (current.categories.failure?.retryAtMillis ?: 0)) return
        val generation = identity.generation
        val language = locale
        mutable.update { it.copy(categories = ReadState(loading = true)) }
        categoryJob = viewModelScope.launch {
            val options = read { catalog.spotCategories(language) }
            ensureActive()
            if (active && generation == identity.generation && state.value.categoryPickerOpen) {
                mutable.update { it.copy(categories = options) }
            }
        }
    }

    fun closeCategories() {
        categoryJob?.cancel()
        mutable.update { it.copy(categoryPickerOpen = false, categories = it.categories.copy(loading = false)) }
    }

    fun category(value: SpotCategory?) {
        val current = state.value
        if (!active || !signedIn || current.type != HomeSearchType.SPOT) return
        if (value != null && (!current.categoryPickerOpen || value !in current.categories.value.orEmpty())) return
        closeCategories()
        if (value == current.category) return
        mutable.update { it.copy(category = value, submitted = it.showResults && (value != null || it.query.isNotBlank())) }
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
        val current = state.value
        val failure = current.results.failure ?: return
        if (!current.results.loading && now() >= failure.retryAtMillis) {
            searchCatalog(load = if (failure.restartSearch || current.results.value == null) SearchLoad.REPLACE else current.catalogLoad)
        }
    }

    suspend fun refreshResults() {
        val current = state.value
        if (!active || !signedIn || !current.showResults) return
        val time = now()
        val catalogRefresh = if (!current.expandedTravelers && !current.results.loading &&
            time >= (current.results.failure?.retryAtMillis ?: 0)) {
            searchCatalog(load = SearchLoad.REFRESH)
            searchJob
        } else null
        if (current.travelers?.loading != true && time >= (current.travelers?.failure?.retryAtMillis ?: 0)) {
            findTravelers(load = SearchLoad.REFRESH)
            peopleJob?.join()
        }
        catalogRefresh?.join()
    }

    fun retryAreas() {
        if (now() >= (state.value.areaResults.failure?.retryAtMillis ?: 0)) searchAreas()
    }

    fun more() {
        val current = state.value
        if (current.continuation != null && current.showResults && !current.results.loading &&
            current.results.failure == null && !current.expandedTravelers) searchCatalog(load = SearchLoad.APPEND)
    }

    private fun search(debounce: Boolean = false) {
        findTravelers(debounce)
        searchCatalog(debounce)
    }

    // Continuing or restarting the catalog must not reset the independent directory read.
    private fun searchCatalog(debounce: Boolean = false, load: SearchLoad = SearchLoad.REPLACE) {
        if (!active || !signedIn || owner != identity.generation) return
        searchJob?.cancel()
        val token = ++version
        val generation = owner
        val language = locale
        val request = state.value
        val query = request.query.trim()
        val peopleOnly = directory != null && request.type == HomeSearchType.ALL && query.startsWith('@')
        val category = request.spotFilter?.slug
        val ready = !peopleOnly && request.canSubmit && (!request.categoryOnly || request.showResults)
        val append = load == SearchLoad.APPEND
        val retain = load != SearchLoad.REPLACE
        val cursor = request.nextCursor.takeIf { append }
        val consumed = if (cursor == null) emptySet() else request.consumedCursors + cursor
        mutable.update {
            if (retain) it.copy(results = ReadState(it.results.value, loading = ready), catalogLoad = load)
            else it.copy(results = ReadState(value = if (peopleOnly) emptyList() else null, loading = ready),
                catalogLoad = load, nextCursor = null, nextCategoryPage = null,
                totalSpots = null, grouped = false, consumedCursors = emptySet())
        }
        if (!ready) return
        searchJob = viewModelScope.launch {
            if (debounce) delay(300)
            var nextCategoryPage: Int? = null
            val result = if (request.categoryOnly) {
                val page = request.nextCategoryPage.takeIf { append } ?: 1
                val spots = read { catalog.searchSpotPage("", request.area?.id, language, page, requireNotNull(category)) }
                ReadState(spots.value?.let {
                    if (page < it.totalPages) nextCategoryPage = page + 1
                    CatalogSearchPage(it.items, null, it.total)
                }, failure = spots.failure)
            } else {
                read { catalog.searchPage(query, language, cursor, 20, category, request.area?.id, request.type.kind) }
            }
            ensureActive()
            if (!active || token != version || generation != identity.generation) return@launch
            mutable.update { current ->
                val data = result.value
                if (data == null) {
                    if (result.failure?.status in setOf(401, 403, 404)) return@update current.copy(
                        results = ReadState(failure = result.failure), nextCursor = null, nextCategoryPage = null,
                        totalSpots = null, grouped = false, consumedCursors = emptySet())
                    return@update current.copy(results = ReadState(current.results.value, failure = result.failure))
                }
                val prefix = request.results.value.takeIf { append }.orEmpty()
                val items = (prefix + data.items).distinctBy { it.searchKey }
                val grouped = request.type == HomeSearchType.ALL && (
                    append && request.grouped || data.nextCursor != null ||
                    items.any { it !is CatalogEntry || it.kind == CatalogKind.STORY } ||
                    data.total != null && items.filterIsInstance<CatalogEntry>().map { it.kind }.distinct().size > 1)
                val next = data.nextCursor?.takeUnless { it in consumed }
                current.copy(results = ReadState(items), grouped = grouped,
                    nextCursor = next, nextCategoryPage = nextCategoryPage,
                    consumedCursors = if (next == null) emptySet() else consumed,
                    totalSpots = data.total.takeUnless { grouped })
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
