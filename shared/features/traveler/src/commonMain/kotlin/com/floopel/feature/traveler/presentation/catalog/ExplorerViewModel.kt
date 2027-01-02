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
import kotlin.math.cos
import kotlin.math.sin
import kotlin.time.Clock

internal enum class ExplorerOverlay { NONE, SEARCH, DEVICE, UNAVAILABLE, PERMISSION, DENIED, EMPTY, LIMITED }
internal const val ExplorerPreviewCount = 2
internal data class ExplorerState(val focusedSpot: String? = null, val fallbackMarkerId: String? = null,
    val camera: TravelerMapCamera = TravelerMapCamera("initial", listOf(GeoPoint(0.0, 0.0)), 2f),
    val location: ReadState<CatalogEntry> = ReadState(), val markers: ReadState<CatalogMapPage> = ReadState(),
    val children: ReadState<List<CatalogEntry>> = ReadState(), val spots: ReadState<List<CatalogEntry>> = ReadState(),
    val quests: ReadState<LocationQuestPage> = ReadState(), val trips: ReadState<OpenTripPage> = ReadState(),
    val stories: ReadState<CatalogPage> = ReadState(), val query: String = "",
    val results: ReadState<List<CatalogEntry>> = ReadState(), val locating: Boolean = false, val locationUnavailable: Boolean = false,
    val overlay: ExplorerOverlay = ExplorerOverlay.NONE, val viewportOnly: Boolean = false, val zoomRequired: Boolean = false)

/** The viewport determines membership, including an empty area. The city list only enriches matching IDs. */
internal fun ExplorerState.nearbySpots(): List<CatalogEntry> {
    val pins = markers.value?.markers ?: return if (viewportOnly || zoomRequired) emptyList() else spots.value.orEmpty()
    val center = camera.points.singleOrNull()
    val cards = spots.value.orEmpty().associateBy { it.id }
    val radians = kotlin.math.PI / 180.0
    val latitudeScale = center?.let { cos(it.latitude * radians) } ?: 0.0
    return pins.mapNotNull { pin ->
        val point = pin.geo?.takeIf { it.validMapPoint() && pin.kind == CatalogKind.SPOT } ?: return@mapNotNull null
        val card = cards[pin.id]?.let { it.copy(geo = point, coverUrl = pin.coverUrl ?: it.coverUrl) } ?: pin
        val distance = when {
            pin.id == focusedSpot -> -1.0
            center == null -> 0.0
            else -> {
                // Haversine without the final monotone conversion, including antimeridian crossings.
                val lat = sin((point.latitude - center.latitude) * radians / 2)
                val lng = sin((point.longitude - center.longitude) * radians / 2)
                lat * lat + latitudeScale * cos(point.latitude * radians) * lng * lng
            }
        }
        card to distance
    }.sortedWith(compareBy({ it.second }, { it.first.id })).map { it.first }
}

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
    private var panAreaJob: Job? = null
    private var pendingPan = false
    // The camera can settle before the city lookup finishes. Keep its target across interruptions.
    private var pendingAreaCenter: GeoPoint? = null
    private var searchJob: Job? = null
    private var locationJob: Job? = null
    private var pendingLookup: GeoPoint? = null
    private var lastViewport: TravelerMapViewport? = null
    private var lastBoxes: List<String> = emptyList()
    private var searchSelection: Pair<Long, CatalogEntry>? = null
    private fun valid(token: Long) = active && token == epoch && owner == identity.generation

    fun attach(language: String, initialPosition: (suspend () -> GeoPoint?)? = null) {
        if (active && locale == language && owner == identity.generation) return
        val reset = locale != language || owner != identity.generation
        detach()
        owner = identity.generation; locale = language; active = true
        if (reset) {
            pendingAreaCenter = null; pendingLookup = null
            mutable.value = ExplorerState(); lastViewport = null; lastBoxes = emptyList()
        }
        val selection = searchSelection?.takeIf { it.first == owner }?.second
        searchSelection = null
        val location = mutable.value.location.value
        if (selection?.kind == CatalogKind.SPOT && selection.geo?.validMapPoint() == true) {
            val point = selection.geo
            pendingAreaCenter = null
            cameraVersion++
            lastViewport = null
            lastBoxes = emptyList()
            mutable.value = ExplorerState(focusedSpot = selection.id, viewportOnly = true,
                camera = TravelerMapCamera("search-$cameraVersion", listOf(point), 16f, focusOnSpot = true))
            resolvePosition(point)
        } else if (selection != null) select(selection)
        else if (mutable.value.viewportOnly) {
            if (mutable.value.location.loading) pendingLookup?.let(::resolvePosition)
        } else if (location == null && initialPosition != null && mutable.value.camera.key == "initial") {
            // Resolve the device first. A catalog read racing the fix could move us to an unrelated city.
            locate(initialPosition)
        } else if (location == null) initial() else if (mutable.value.location.loading || mutable.value.spots.value == null ||
            listOf(mutable.value.children.loading, mutable.value.quests.loading, mutable.value.trips.loading, mutable.value.stories.loading).any { it })
            select(location, moveCamera = mutable.value.camera.key == "initial")
        if (mutable.value.query.isNotBlank()) query(mutable.value.query)
        // Revalidate marker artwork and short-lived covers on return, even for a stationary camera.
        if (retryAllowed(mutable.value.markers.failure)) lastViewport?.let { viewport(it, force = true) }
        resumePanArea()
    }

    /** Reuse only the authorized map page that contained this selection. */
    fun previewSpots(spotId: String, language: String): List<CatalogEntry> {
        if (owner != identity.generation || locale != language) return emptyList()
        val page = mutable.value.markers
        if (page.loading || page.failure != null) return emptyList()
        val spots = page.value?.markers.orEmpty().filter { it.kind == CatalogKind.SPOT }
        return spots.takeIf { rows -> rows.any { it.id == spotId } }.orEmpty()
    }

    fun selectFromSearch(location: CatalogEntry) {
        if (location.kind == CatalogKind.LOCATION || location.kind == CatalogKind.SPOT && location.geo?.validMapPoint() == true) searchSelection = identity.generation to location
    }

    fun detach() {
        active = false; epoch++
        panAreaJob?.cancel(); pendingPan = false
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

    suspend fun refreshContent() {
        val current = state.value
        if (!active || owner != identity.generation || current.locating || current.overlay != ExplorerOverlay.NONE) return
        if (pendingAreaCenter != null) {
            resumePanArea(retryFailure = true)
        } else if (!current.viewportOnly && listOf(current.location, current.children, current.spots, current.quests,
                current.trips, current.stories).all { retryAllowed(it.failure) }) {
            if (current.location.value != null) loadArea(current.location.value, moveCamera = false, refreshing = true)
            else if (!current.location.loading) initial()
        }
        if (retryAllowed(current.markers.failure)) lastViewport?.let { viewport(it, force = true) }
        // Resolving the center can start a new city read. Wait for that job, not the previous city's.
        panAreaJob?.join()
        listOfNotNull(contextJob, markerJob).joinAll()
    }

    fun select(location: CatalogEntry, moveCamera: Boolean = true) =
        loadArea(location, moveCamera, refreshing = false)

    private fun loadArea(location: CatalogEntry, moveCamera: Boolean, refreshing: Boolean) {
        if (!active || location.kind != CatalogKind.LOCATION) return
        if (moveCamera) {
            panAreaJob?.cancel(); pendingPan = false; pendingAreaCenter = null
            markerJob?.cancel(); viewportVersion++
            lastBoxes = emptyList(); lastViewport = null
            mutable.update { it.copy(markers = ReadState(), zoomRequired = false, fallbackMarkerId = null) }
        }
        pendingLookup = null
        contextJob?.cancel(); locationJob?.cancel(); searchJob?.cancel(); contextVersion++; searchVersion++; locationVersion++
        val version = contextVersion; val token = epoch
        if (!refreshing) mutable.update { it.copy(focusedSpot = if (moveCamera) null else it.focusedSpot, viewportOnly = false, location = ReadState(location, loading = true), query = "", results = ReadState(),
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
                launch { val value = read { trips.openTrips(OpenTripQuery(locationId = selected.id, limit = ExplorerPreviewCount)) }; if (valid(token) && version == contextVersion) mutable.update { it.copy(trips = value) } }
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
        if (!active || mutable.value.locating || owner != identity.generation || mutable.value.overlay != ExplorerOverlay.NONE) return
        when (status) {
            TravelerMapLocationStatus.READY -> locate(source)
            TravelerMapLocationStatus.PERMISSION_REQUIRED -> mutable.update { it.copy(overlay = ExplorerOverlay.PERMISSION) }
            TravelerMapLocationStatus.SERVICES_DISABLED -> openDeviceLocation()
            TravelerMapLocationStatus.UNAVAILABLE -> mutable.update { it.copy(locationUnavailable = true) }
        }
    }
    fun confirmPosition(status: TravelerMapLocationStatus, source: suspend () -> GeoPoint?) {
        if (!active || owner != identity.generation || mutable.value.overlay != ExplorerOverlay.PERMISSION) return
        closeOverlay()
        // Only the platform source may request access. It can still return a denial.
        if (status == TravelerMapLocationStatus.PERMISSION_REQUIRED) locate(source) else position(status, source)
    }

    fun declinePosition() {
        if (mutable.value.overlay == ExplorerOverlay.PERMISSION)
            mutable.update { it.copy(overlay = ExplorerOverlay.DENIED) }
    }

    fun showPositionFeedback(denied: Boolean) {
        if (!active || mutable.value.overlay != ExplorerOverlay.NONE) return
        mutable.update { it.copy(overlay = if (denied) ExplorerOverlay.DENIED else ExplorerOverlay.EMPTY) }
    }

    fun showLimit() {
        val current = state.value
        if (active && current.overlay == ExplorerOverlay.NONE &&
            (current.zoomRequired || current.markers.value?.truncated == true &&
                !current.markers.loading && current.markers.failure == null)) {
            mutable.update { it.copy(overlay = ExplorerOverlay.LIMITED) }
        }
    }

    /** Zoom around the last visible center. The map will report new bounds before the next marker read. */
    fun narrowArea() {
        val current = state.value
        if (!active || current.overlay != ExplorerOverlay.LIMITED) return
        val center = current.camera.points.singleOrNull()?.takeIf { it.validMapPoint() } ?: return
        if (current.camera.zoom >= 21f) return
        cameraVersion++
        markerJob?.cancel()
        viewportVersion++
        lastBoxes = emptyList()
        lastViewport = null
        mutable.update { it.copy(overlay = ExplorerOverlay.NONE, zoomRequired = false, markers = ReadState(),
            camera = TravelerMapCamera("narrower-$cameraVersion", listOf(center),
                (current.camera.zoom + 1f).coerceAtMost(21f))) }
    }

    fun widenArea() {
        val current = mutable.value
        if (!active || current.zoomRequired || current.markers.loading || current.markers.value?.markers?.isEmpty() != true) return
        val center = current.camera.points.firstOrNull() ?: return
        val zoom = (current.camera.zoom - 1f).coerceAtLeast(2f)
        if (zoom >= current.camera.zoom) return
        cameraVersion++
        mutable.update { it.copy(overlay = ExplorerOverlay.NONE,
            camera = TravelerMapCamera("wider-$cameraVersion", listOf(center), zoom)) }
    }

    fun closeOverlay() {
        searchJob?.cancel(); locationJob?.cancel(); searchVersion++; locationVersion++
        mutable.update { it.copy(overlay = ExplorerOverlay.NONE, query = "", results = ReadState(), locating = false) }
        resumePanArea()
    }

    // The SDK reports the next bounds only after the camera stops. Invalidate the previous
    // request at gesture start so it cannot replace the visible pins halfway through a pan.
    fun gestureStarted() {
        if (!active) return
        pendingPan = true
        panAreaJob?.cancel()
        if (!state.value.markers.loading) return
        viewportVersion++
        markerJob?.cancel()
        lastBoxes = emptyList()
        mutable.update { it.copy(markers = it.markers.copy(loading = false)) }
    }

    fun viewport(value: TravelerMapViewport, force: Boolean = false, cameraKey: String = state.value.camera.key) {
        if (!active || cameraKey != state.value.camera.key) return
        val boxes = value.boundingBoxes()
        if (boxes.isEmpty() || !value.center.validMapPoint() || !value.zoom.isFinite()) return
        val moved = pendingPan && value.center != lastViewport?.center
        pendingPan = false
        lastViewport = value
        mutable.update { it.copy(camera = it.camera.copy(points = listOf(value.center), zoom = value.zoom, focusOnSpot = false),
            focusedSpot = if (moved) null else it.focusedSpot) }
        if (moved) pendingAreaCenter = value.center
        if (value.exceedsMarkerLimit()) panAreaJob?.cancel() else resumePanArea(retryFailure = moved)
        if (!force && boxes == lastBoxes) return
        lastBoxes = boxes; markerJob?.cancel(); val version = ++viewportVersion; val token = epoch
        if (value.exceedsMarkerLimit()) {
            mutable.update { it.copy(markers = ReadState(), zoomRequired = true) }
            return
        }
        mutable.update { it.copy(markers = it.markers.copy(loading = true, failure = null), zoomRequired = false) }
        markerJob = viewModelScope.launch(worker) {
            delay(300)
            val pages = boxes.map { read { catalog.mapMarkers(it) } }
            if (!valid(token) || version != viewportVersion) return@launch
            val failure = pages.firstNotNullOfOrNull { it.failure }
            if (failure != null) mutable.update { it.copy(markers = it.markers.copy(loading = false, failure = failure)) }
            else {
                val pins = pages.flatMap { it.value?.markers.orEmpty() }
                    .filter { it.geo?.validMapPoint() == true }.distinctBy { it.id }
                val page = CatalogMapPage(pins, pages.any { it.value?.truncated == true })
                mutable.update { current ->
                    // A different server ordering must not switch the active icon (32 ↔ 40 dp).
                    val fallback = current.fallbackMarkerId?.takeIf { id -> pins.any { it.id == id } }
                    current.copy(markers = ReadState(page), fallbackMarkerId = fallback ?: pins.firstOrNull()?.id)
                }
            }
        }
    }

    // Do not refetch the whole city on every map idle or recenter on its centroid.
    private fun resumePanArea(retryFailure: Boolean = false) {
        val center = pendingAreaCenter ?: return
        if (!valid(epoch) || pendingPan || panAreaJob?.isActive == true || lastViewport?.exceedsMarkerLimit() != false ||
            state.value.overlay != ExplorerOverlay.NONE || state.value.locating) return
        // Repeated camera-idle callbacks must not automatically replay a failed lookup.
        val failure = state.value.location.failure
        if (state.value.viewportOnly && failure != null && (!retryFailure || !retryAllowed(failure))) return
        val token = epoch
        panAreaJob = viewModelScope.launch(worker) {
            delay(450)
            if (!valid(token) || pendingAreaCenter != center || state.value.overlay != ExplorerOverlay.NONE) return@launch
            val result = read { catalog.nearestLocation(center) }
            if (!valid(token) || pendingAreaCenter != center ||
                state.value.overlay != ExplorerOverlay.NONE || state.value.locating) return@launch
            if (result.failure == null) pendingAreaCenter = null
            val area = result.value?.takeIf { it.locationLevel !in setOf("country", "region") }
            val current = state.value
            if (area != null) {
                if (current.viewportOnly || area.id != current.location.value?.id) select(area, moveCamera = false)
            } else {
                // Keep viewport pins available, but never pair them with rails for a stale city.
                contextJob?.cancel(); contextVersion++; pendingLookup = null
                mutable.update { it.copy(viewportOnly = true, location = ReadState(failure = result.failure), children = ReadState(),
                    spots = ReadState(), quests = ReadState(), trips = ReadState(), stories = ReadState()) }
            }
        }
    }

    fun locate(source: suspend () -> GeoPoint?) {
        if (!active || mutable.value.locating) return
        panAreaJob?.cancel(); pendingPan = false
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
            pendingAreaCenter = null
            contextJob?.cancel()
            contextVersion++
            markerJob?.cancel()
            viewportVersion++
            lastBoxes = emptyList()
            lastViewport = null
            mutable.update {
                it.copy(focusedSpot = null, locating = false, overlay = ExplorerOverlay.NONE, markers = ReadState(loading = true), zoomRequired = false,
                    camera = TravelerMapCamera("position-$cameraVersion", listOf(point), 16f), viewportOnly = true)
            }
            resolvePosition(point)
            } finally {
                if (valid(token) && version == locationVersion) {
                    mutable.update { it.copy(locating = false) }
                    resumePanArea()
                }
            }
        }
    }

    // A country fallback is not evidence of nearby content. Until a city is resolved,
    // only use the backend's actual map bounds, never rails from the previous area.
    private fun resolvePosition(point: GeoPoint) {
        pendingLookup = point
        val token = epoch
        val version = ++contextVersion
        mutable.update { it.copy(location = it.location.copy(loading = true, failure = null)) }
        contextJob = viewModelScope.launch(worker) {
            val nearest = read { catalog.nearestLocation(point) }
            if (!valid(token) || version != contextVersion) return@launch
            val area = nearest.value
            if (nearest.failure != null) {
                mutable.update { it.copy(location = it.location.copy(loading = false, failure = nearest.failure)) }
                return@launch
            }
            pendingLookup = null
            val current = mutable.value
            when {
                area == null || area.locationLevel in setOf("country", "region") -> mutable.update {
                    ExplorerState(focusedSpot = it.focusedSpot, fallbackMarkerId = it.fallbackMarkerId, camera = it.camera, markers = it.markers, viewportOnly = true, zoomRequired = it.zoomRequired)
                }
                area.id == current.location.value?.id && current.spots.value != null &&
                    !current.quests.loading && !current.trips.loading && !current.stories.loading && !current.children.loading ->
                    mutable.update { it.copy(viewportOnly = false, location = ReadState(area)) }
                else -> select(area, moveCamera = false)
            }
        }
    }

    fun retry() {
        if (!valid(epoch)) return
        val current = mutable.value
        if (current.query.isNotBlank()) { if (retryAllowed(current.results.failure)) query(current.query); return }
        if (pendingAreaCenter != null) {
            resumePanArea(retryFailure = true)
        } else if (current.location.failure != null && retryAllowed(current.location.failure)) {
            pendingLookup?.let(::resolvePosition) ?: current.location.value?.let(::select) ?: initial()
        }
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
