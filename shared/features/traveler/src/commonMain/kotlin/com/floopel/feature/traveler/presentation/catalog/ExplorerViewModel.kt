package com.floopel.feature.traveler.presentation.catalog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.floopel.feature.traveler.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import com.floopel.feature.traveler.presentation.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.Clock

internal enum class ExplorerOverlay { NONE, SEARCH, DEVICE, UNAVAILABLE }
internal data class ExplorerState(val camera: TravelerMapCamera = TravelerMapCamera("initial", listOf(GeoPoint(0.0, 0.0)), 2f),
    val location: ReadState<CatalogEntry> = ReadState(), val markers: ReadState<CatalogMapPage> = ReadState(),
    val children: ReadState<List<CatalogEntry>> = ReadState(), val spots: ReadState<List<CatalogEntry>> = ReadState(),
    val quests: ReadState<LocationQuestPage> = ReadState(), val trips: ReadState<OpenTripPage> = ReadState(),
    val stories: ReadState<CatalogPage> = ReadState(), val query: String = "",
    val results: ReadState<List<CatalogEntry>> = ReadState(), val locating: Boolean = false, val locationUnavailable: Boolean = false,
    val overlay: ExplorerOverlay = ExplorerOverlay.NONE)

/** Independent viewport/search/context lifetimes prevent panning or a rail read from resetting the map. */
internal class ExplorerViewModel(private val catalog: TravelerCatalog, private val trips: TravelerTripRepository,
    private val identity: TravelerIdentity, private val worker: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() }) : ViewModel() {
    private val mutable = MutableStateFlow(ExplorerState())
    val state = mutable.asStateFlow()
    private var active = false
    private var owner = identity.generation
    private var locale = ""
    private var epoch = 0L
    private var contextVersion = 0L
    private var searchVersion = 0L
    private var viewportVersion = 0L
    private var locationVersion = 0L
    private var cameraVersion = 0L
    private var contextJob: Job? = null
    private var markerJob: Job? = null
    private var searchJob: Job? = null
    private var locationJob: Job? = null
    private var lastViewport: TravelerMapViewport? = null
    private var lastBoxes: List<String> = emptyList()
    private var searchSelection: Pair<Long, CatalogEntry>? = null
    private fun valid(token: Long) = active && token == epoch && owner == identity.generation

    fun attach(language: String) {
        if (active && locale == language && owner == identity.generation) return
        val reset = locale != language || owner != identity.generation
        detach()
        owner = identity.generation; locale = language; active = true
        if (reset) { mutable.value = ExplorerState(); lastViewport = null; lastBoxes = emptyList() }
        val selection = searchSelection?.takeIf { it.first == owner }?.second
        searchSelection = null
        val location = mutable.value.location.value
        if (selection != null) select(selection)
        else if (location == null) initial() else if (mutable.value.location.loading || mutable.value.spots.value == null ||
            listOf(mutable.value.children.loading, mutable.value.quests.loading, mutable.value.trips.loading, mutable.value.stories.loading).any { it }) select(location)
        if (mutable.value.query.isNotBlank()) query(mutable.value.query)
        lastViewport?.let { viewport(it, force = mutable.value.markers.value == null || mutable.value.markers.loading) }
    }

    fun selectFromSearch(location: CatalogEntry) {
        if (location.kind == CatalogKind.LOCATION) searchSelection = identity.generation to location
    }

    fun detach() {
        active = false; epoch++
        contextJob?.cancel(); markerJob?.cancel(); searchJob?.cancel(); locationJob?.cancel()
        mutable.update { it.copy(locating = false) }
    }

    private fun initial() {
        if (!active) return
        val token = epoch
        mutable.update { it.copy(location = ReadState(loading = true)) }
        contextJob = viewModelScope.launch(worker) {
            val result = read { catalog.topLocations(locale) }
            if (!valid(token)) return@launch
            val entry = result.value?.firstOrNull()
            if (entry != null) select(entry)
            else mutable.update { it.copy(location = ReadState(failure = result.failure)) }
        }
    }

    fun select(location: CatalogEntry, moveCamera: Boolean = true) {
        if (!active || location.kind != CatalogKind.LOCATION) return
        contextJob?.cancel(); locationJob?.cancel(); searchJob?.cancel(); contextVersion++; searchVersion++; locationVersion++
        val version = contextVersion; val token = epoch
        mutable.update { it.copy(location = ReadState(location, loading = true), query = "", results = ReadState(),
            children = ReadState(loading = true), spots = ReadState(loading = true), quests = ReadState(loading = true),
            trips = ReadState(loading = true), stories = ReadState(loading = true), locating = false, locationUnavailable = false, overlay = ExplorerOverlay.NONE) }
        contextJob = viewModelScope.launch(worker) {
            val detail = read { catalog.detail(location, locale) }
            if (!valid(token) || version != contextVersion) return@launch
            val selected = detail.value ?: location
            mutable.update { it.copy(location = ReadState(selected, failure = detail.failure)) }
            selected.geo?.takeIf { moveCamera && it.validMapPoint() }?.let { point ->
                cameraVersion++
                mutable.update { it.copy(camera = TravelerMapCamera("location-$cameraVersion", listOf(point),
                    if (selected.locationLevel == "country") 5f else if (selected.locationLevel == "region") 8f else 12f)) }
            }
            supervisorScope {
                launch { val value = read { catalog.childRegions(selected.id, locale) }; if (valid(token) && version == contextVersion) mutable.update { it.copy(children = value) } }
                launch { val value = read { catalog.spots(locale, selected.id, 10) }; if (valid(token) && version == contextVersion) {
                    mutable.update { it.copy(spots = value) }
                    if (moveCamera && selected.geo?.validMapPoint() != true && value.value.orEmpty().any { it.geo?.validMapPoint() == true }) {
                        cameraVersion++; mutable.update { it.copy(camera = TravelerMapCamera("location-$cameraVersion", value.value.orEmpty().mapNotNull { it.geo }.filter { it.validMapPoint() })) }
                    }
                } }
                launch { val value = read { catalog.untakenLocationQuests(selected.id, locale, 1) }; if (valid(token) && version == contextVersion) mutable.update { it.copy(quests = value) } }
                launch { val value = read { trips.openTrips(OpenTripQuery(locationId = selected.id, limit = 5)) }; if (valid(token) && version == contextVersion) mutable.update { it.copy(trips = value) } }
                launch { val value = read { catalog.browse(CatalogKind.STORY, locale, 1, StoryType.ARTICLE, locationId = selected.id) }; if (valid(token) && version == contextVersion) mutable.update { it.copy(stories = value) } }
            }
        }
    }

    fun query(value: String) {
        if (!active) return
        searchJob?.cancel(); val version = ++searchVersion; val token = epoch
        mutable.update { it.copy(query = value, results = ReadState(loading = value.trim().length >= 3)) }
        if (value.trim().length < 3) return
        searchJob = viewModelScope.launch(worker) {
            delay(300)
            val result = read { catalog.searchLocations(value.trim(), locale) }
            if (valid(token) && version == searchVersion) mutable.update { it.copy(results = result) }
        }
    }

    fun openSearch() { if (active) {
        locationJob?.cancel(); locationVersion++
        mutable.update { it.copy(overlay = ExplorerOverlay.SEARCH, locating = false) }
    } }
    fun openDeviceLocation() { if (active) mutable.update { it.copy(overlay = ExplorerOverlay.DEVICE) } }
    fun position(status: TravelerMapLocationStatus, source: suspend () -> GeoPoint?) {
        if (!active || mutable.value.locating) return
        when (status) {
            TravelerMapLocationStatus.READY, TravelerMapLocationStatus.PERMISSION_REQUIRED -> locate(source)
            TravelerMapLocationStatus.SERVICES_DISABLED -> openDeviceLocation()
            TravelerMapLocationStatus.UNAVAILABLE -> mutable.update { it.copy(locationUnavailable = true) }
        }
    }
    fun closeOverlay() {
        searchJob?.cancel(); locationJob?.cancel(); searchVersion++; locationVersion++
        mutable.update { it.copy(overlay = ExplorerOverlay.NONE, query = "", results = ReadState(), locating = false) }
    }

    fun viewport(value: TravelerMapViewport, force: Boolean = false) {
        if (!active) return
        val boxes = value.boundingBoxes()
        if (boxes.isEmpty() || !value.center.validMapPoint() || !value.zoom.isFinite()) return
        lastViewport = value
        mutable.update { it.copy(camera = it.camera.copy(points = listOf(value.center), zoom = value.zoom)) }
        if (!force && boxes == lastBoxes) return
        lastBoxes = boxes; markerJob?.cancel(); val version = ++viewportVersion; val token = epoch
        mutable.update { it.copy(markers = it.markers.copy(loading = true, failure = null)) }
        markerJob = viewModelScope.launch(worker) {
            delay(300)
            val pages = boxes.map { read { catalog.mapMarkers(it) } }
            if (!valid(token) || version != viewportVersion) return@launch
            val failure = pages.firstNotNullOfOrNull { it.failure }
            if (failure != null) mutable.update { it.copy(markers = it.markers.copy(loading = false, failure = failure)) }
            else mutable.update { it.copy(markers = ReadState(CatalogMapPage(pages.flatMap { it.value?.markers.orEmpty() }
                .filter { it.geo?.validMapPoint() == true }.distinctBy { it.id }, pages.any { it.value?.truncated == true }))) }
        }
    }

    fun locate(source: suspend () -> GeoPoint?) {
        if (!active || mutable.value.locating) return
        locationJob?.cancel()
        val fromPrompt = mutable.value.overlay == ExplorerOverlay.DEVICE
        val token = epoch; val version = ++locationVersion
        mutable.update { it.copy(locating = true, locationUnavailable = false) }
        locationJob = viewModelScope.launch(worker) {
            try {
            val point = try { source()?.takeIf { it.validMapPoint() } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { null }
            currentCoroutineContext().ensureActive()
            if (!valid(token) || version != locationVersion) return@launch
            if (point == null) { mutable.update { it.copy(locating = false, locationUnavailable = true,
                overlay = if (fromPrompt) ExplorerOverlay.UNAVAILABLE else it.overlay) }; return@launch }
            cameraVersion++
            mutable.update { it.copy(locating = false, overlay = ExplorerOverlay.NONE, camera = TravelerMapCamera("position-$cameraVersion", listOf(point), 14f)) }
            val nearest = read { catalog.nearestLocation(point) }
            if (valid(token) && version == locationVersion && nearest.value != null && nearest.value.id != mutable.value.location.value?.id)
                select(nearest.value, moveCamera = false)
            } finally {
                if (valid(token) && version == locationVersion) mutable.update { it.copy(locating = false) }
            }
        }
    }

    fun retry() {
        if (!active) return
        val current = mutable.value
        if (current.query.isNotBlank()) { if (retryAllowed(current.results.failure)) query(current.query); return }
        if (current.location.failure != null && retryAllowed(current.location.failure)) current.location.value?.let(::select) ?: initial()
        else if (listOf(current.spots.failure, current.children.failure, current.quests.failure, current.trips.failure, current.stories.failure).any { it != null && retryAllowed(it) }) current.location.value?.let(::select)
        if (current.markers.failure != null && retryAllowed(current.markers.failure)) lastViewport?.let { viewport(it, force = true) }
    }
    private fun retryAllowed(failure: ReadFailure?) = failure == null || now() >= failure.retryAtMillis
    private suspend fun <T> read(block: suspend () -> CatalogResult<T>): ReadState<T> {
        val result = try { block() } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { CatalogResult.NetworkError }
        currentCoroutineContext().ensureActive()
        return when (result) {
            is CatalogResult.Ready -> ReadState(result.value)
            is CatalogResult.HttpError -> ReadState(failure = ReadFailure(result.status, result.code, now() + (result.retryAfterSeconds ?: 0) * 1000))
            is CatalogResult.Maintenance -> ReadState(failure = ReadFailure(503, retryAtMillis = now() + (result.retryAfterSeconds ?: 0) * 1000))
            CatalogResult.NetworkError -> ReadState(failure = ReadFailure())
            CatalogResult.InvalidResponse -> ReadState(failure = ReadFailure(code = "INVALID_RESPONSE"))
        }
    }
}
