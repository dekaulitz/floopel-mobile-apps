package com.floopel.feature.traveler.presentation.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerCatalog
import com.floopel.feature.traveler.domain.repository.TravelerIdentity
import com.floopel.feature.traveler.domain.repository.TravelerDirectory
import com.floopel.feature.traveler.domain.repository.TravelerHits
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
    val results: ReadState<List<CatalogSearchItem>> = ReadState(),
    val showResults: Boolean = false,
    val recent: List<CatalogSearchItem> = emptyList(),
    val areaPickerOpen: Boolean = false,
    val areaQuery: String = "",
    val areaResults: ReadState<List<CatalogEntry>> = ReadState(),
    val category: SpotCategory? = null,
    val categoryPickerOpen: Boolean = false,
    val categories: ReadState<List<SpotCategory>> = ReadState(),
    val nextPage: Int? = null,
    val totalSpots: Int? = null,
    val grouped: Boolean = false,
    val pageEnds: List<Int> = emptyList(),
    val totalPages: Int? = null,
    val travelers: ReadState<TravelerHits>? = null,
    val hasDirectory: Boolean = false,
    val expandedTravelers: Boolean = false,
) {
    val page get() = pageEnds.size
    val groupedResults get() = showResults && grouped && results.value?.isNotEmpty() == true
    val appending get() = nextPage != null && results.loading
    // A rate limit on a later page must not hide results that are already readable.
    val rateLimited get() = showResults && !results.loading && results.value == null && results.failure?.status == 429
    val spotFilter get() = category?.takeIf { type == HomeSearchType.SPOT }
    val categoryOnly get() = query.isBlank() && spotFilter != null
    val keywordLength get() = searchKeywordLength(
        if (hasDirectory && type == HomeSearchType.ALL) query.trim().removePrefix("@") else query)
    val canSubmit get() = categoryOnly || keywordLength >= 3
}

/** A retained read-only Search owner. No marketplace repository or cursor belongs to this flow. */
internal val HomeSearchState.offline: Boolean get() =
    !results.loading && results.failure?.let { it.status == 0 && it.code == null && it.retryAtMillis == 0L } == true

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
        if (current.canSubmit && current.results.value == null && current.results.failure == null) search()
        else findTravelers()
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
        mutable.update { it.copy(travelers = null) }
        version++; areaVersion++
        searchJob?.cancel(); areaJob?.cancel(); categoryJob?.cancel()
    }

    fun query(value: String) {
        if (!active) return
        mutable.update { it.copy(query = value, expandedTravelers = false,
            showResults = it.showResults && (value.isNotBlank() || it.spotFilter != null)) }
        search(debounce = true)
    }

    fun moreTravelers() {
        val snapshot = state.value
        val current = snapshot.travelers ?: return
        if (!snapshot.expandedTravelers && current.value?.items.orEmpty().size > 3 && !snapshot.query.trimStart().startsWith('@')) {
            mutable.update { it.copy(expandedTravelers = true) }
            return
        }
        if (!current.loading) findTravelers(page = current.value?.nextPage ?: 1)
    }

    private fun findTravelers(debounce: Boolean = false, page: Int = 1) {
        val repo = directory ?: return
        peopleJob?.cancel()
        val snapshot = state.value
        val query = snapshot.query.trim()
        val generation = owner
        if (!active || !signedIn || generation != identity.generation || snapshot.type != HomeSearchType.ALL ||
            searchKeywordLength(query.removePrefix("@")) !in 3..100) {
            mutable.update { it.copy(travelers = null) }
            return
        }
        val previous = snapshot.travelers?.value.takeIf { page > 1 }
        mutable.update { it.copy(travelers = ReadState(previous, loading = true)) }
        peopleJob = viewModelScope.launch {
            if (debounce) delay(300)
            val response = read { repo.find(query, page) }
            ensureActive()
            if (!active || generation != identity.generation || query != state.value.query.trim()) return@launch
            val failure = response.failure
            val next = response.value?.let { result ->
                result.copy(items = (previous?.items.orEmpty() + result.items).distinctBy { it.username.lowercase() })
            }
            val retained = previous.takeUnless { failure?.status in setOf(401, 403, 404) }
            mutable.update { it.copy(travelers = if (failure?.status == 404) null else ReadState(next ?: retained, failure = failure)) }
        }
    }

    fun submit() {
        if (!active || !signedIn || !state.value.canSubmit) return
        mutable.update { it.copy(showResults = true) }
        if (state.value.results.value == null && !state.value.results.loading && state.value.results.failure == null) search()
    }

    fun backFromResults() {
        val current = state.value
        if (!current.groupedResults) return editSearch()
        if (current.results.loading || current.results.failure != null) {
            searchJob?.cancel()
            version++
            mutable.update { it.copy(results = it.results.copy(loading = false, failure = null)) }
        } else if (current.page > 1) {
            val ends = current.pageEnds.dropLast(1)
            mutable.update { it.copy(pageEnds = ends, nextPage = current.page,
                results = ReadState(current.results.value.orEmpty().take(ends.last()))) }
        } else editSearch()
    }

    fun editSearch() {
        mutable.update { it.copy(showResults = false) }
    }

    fun type(value: HomeSearchType) {
        if (!active || value == state.value.type) return
        closeCategories()
        mutable.update { it.copy(type = value, category = null, showResults = it.showResults && it.query.isNotBlank()) }
        search()
    }

    fun clearFilters() {
        if (!active) return
        closeCategories()
        mutable.update { it.copy(area = null, type = HomeSearchType.ALL, areaQuery = "", category = null,
            showResults = it.showResults && it.query.isNotBlank()) }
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
        mutable.update { it.copy(category = value, showResults = it.showResults && (value != null || it.query.isNotBlank())) }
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
        if (now() >= (current.results.failure?.retryAtMillis ?: 0)) {
            if (current.nextPage != null && current.results.failure != null) more() else search()
        }
    }

    suspend fun refreshResults() {
        val current = state.value
        if (!active || !signedIn || !current.showResults || current.results.loading ||
            now() < (current.results.failure?.retryAtMillis ?: 0)) return
        search(keepResults = true)
        searchJob?.join()
    }

    fun retryAreas() {
        if (now() >= (state.value.areaResults.failure?.retryAtMillis ?: 0)) searchAreas()
    }

    fun more() {
        val current = state.value
        val page = current.nextPage ?: return
        if (!current.showResults || current.results.loading ||
            now() < (current.results.failure?.retryAtMillis ?: 0)) return
        search(keepResults = true, page = page)
    }

    private fun search(debounce: Boolean = false, keepResults: Boolean = false, page: Int = 1) {
        if (!active || !signedIn) return
        if (page == 1) findTravelers(debounce)
        searchJob?.cancel()
        val token = ++version
        val generation = identity.generation
        val language = locale
        val request = state.value
        val query = request.query.trim()
        if (directory != null && request.type == HomeSearchType.ALL && query.startsWith('@')) {
            mutable.update { it.copy(results = ReadState(emptyList()), grouped = false, nextPage = null,
                totalPages = null, pageEnds = emptyList(), totalSpots = null) }
            return
        }
        val category = request.spotFilter?.slug
        val ready = request.canSubmit && (!request.categoryOnly || request.showResults)
        mutable.update {
            it.copy(results = ReadState(value = it.results.value.takeIf { keepResults }, loading = ready),
                nextPage = it.nextPage.takeIf { page > 1 }, totalSpots = it.totalSpots.takeIf { keepResults },
                grouped = keepResults && it.grouped, pageEnds = if (keepResults) it.pageEnds else emptyList(),
                totalPages = it.totalPages.takeIf { keepResults })
        }
        if (!ready) return
        searchJob = viewModelScope.launch {
            if (debounce) delay(300)
            val result = if (request.categoryOnly) {
                val spots = read { catalog.searchSpotPage("", request.area?.id, language, page, requireNotNull(category)) }
                ReadState(spots.value?.let { CatalogSearchPage(it.items, it.page, it.totalPages, it.total) }, failure = spots.failure)
            } else {
                val pageSize = if (request.type == HomeSearchType.ALL) 5 else 20
                read { catalog.searchPage(query, language, page, pageSize, category, request.area?.id, request.type.kind) }
            }
            ensureActive()
            if (!active || token != version || generation != identity.generation) return@launch
            mutable.update { current ->
                val data = result.value
                val previous = request.results.value.takeIf { page > 1 && result.failure?.status !in setOf(401, 403, 404) }
                if (data == null) return@update current.copy(
                    results = ReadState(previous, failure = result.failure),
                    nextPage = page.takeIf { previous != null },
                    totalSpots = request.totalSpots.takeIf { previous != null },
                    grouped = previous != null && request.grouped,
                    pageEnds = if (previous != null) request.pageEnds else emptyList(),
                    totalPages = request.totalPages.takeIf { previous != null })
                val items = (previous.orEmpty() + data.items).distinctBy { it.searchKey }
                val grouped = request.type == HomeSearchType.ALL && (
                    items.any { it !is CatalogEntry || it.kind == CatalogKind.STORY } ||
                    data.total != null && (data.totalPages > 1 || items.filterIsInstance<CatalogEntry>().map { it.kind }.distinct().size > 1))
                val ends = if (previous == null) emptyList() else request.pageEnds
                current.copy(results = ReadState(items), grouped = grouped, pageEnds = ends + items.size,
                    totalPages = data.totalPages.takeIf { data.total != null },
                    nextPage = (data.page + 1).takeIf { data.page < data.totalPages },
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
