package com.floopel.traveler.platform.maps

import android.Manifest
import android.annotation.SuppressLint
import android.content.ComponentCallbacks2
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.RectF
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.material3.MaterialTheme
import com.floopel.feature.traveler.*
import com.floopel.feature.traveler.domain.model.GeoPoint
import com.google.android.gms.maps.*
import com.google.android.gms.maps.model.*
import kotlinx.coroutines.delay
import java.util.UUID
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import androidx.core.content.ContextCompat

/** One SDK view per composition. Recomposition updates pins/padding, never recreates the map or camera. */
@Composable
fun AndroidTravelerMap(request: TravelerMapRequest, modifier: Modifier, events: TravelerMapEvents) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val registry = LocalSavedStateRegistryOwner.current.savedStateRegistry
    val savedStateKey = rememberSaveable { "traveler-map-${UUID.randomUUID()}" }
    val latestEvents by rememberUpdatedState(events)
    val latestUserLocation by rememberUpdatedState(request.showUserLocation)
    val primary = MaterialTheme.colorScheme.primary.toArgb()
    val labelSurface = MaterialTheme.colorScheme.surface.toArgb()
    val onPrimary = MaterialTheme.colorScheme.onPrimary.toArgb()
    val foreground = MaterialTheme.colorScheme.onSurface.toArgb()
    val density = LocalDensity.current.density
    val labelStyle = MaterialTheme.typography.labelLarge
    val face = LocalFontFamilyResolver.current.resolve(labelStyle.fontFamily, requireNotNull(labelStyle.fontWeight)).value as Typeface
    val spotLabel = SpotLabel(face, with(LocalDensity.current) { labelStyle.fontSize.toPx() })
    var map by remember { mutableStateOf<GoogleMap?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val view = remember(context) { GestureMapView(context, GoogleMapOptions().mapType(GoogleMap.MAP_TYPE_NORMAL)
        .compassEnabled(false).mapToolbarEnabled(false).zoomControlsEnabled(false).tiltGesturesEnabled(false).rotateGesturesEnabled(false)) }
    var cameraKey by remember { mutableStateOf<String?>(null) }
    // Viewport callbacks replace camera.points with the SDK centre. Preserve the requested
    // Spot while the sheet settles, but release it as soon as the user moves the map.
    var focusTarget by remember { mutableStateOf<GeoPoint?>(null) }
    var renderedPins by remember { mutableStateOf<List<TravelerMapPin>?>(null) }
    var renderedLabels by remember { mutableStateOf<Boolean?>(null) }
    var renderedLabelStyle by remember { mutableStateOf<SpotLabel?>(null) }
    var renderedColors by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val markers = remember { mutableMapOf<String, Marker>() }
    val icons = remember { linkedMapOf<Pair<TravelerMapPin, Boolean>, BitmapDescriptor>() }
    // Keep descriptors, not a second decoded-bitmap cache. SDK markers retain assigned icons
    // when an item leaves this bounded cache; Coil owns reusable decoded/network media.
    val photoIcons = remember(density) { linkedMapOf<String, BitmapDescriptor>() }
    val assignedPhotos = remember { mutableMapOf<String, String>() }
    var gestureInProgress by remember(view) { mutableStateOf(false) }
    var appliedPadding by remember(view) { mutableStateOf<Pair<Int, Int>?>(null) }
    val visibleLabels = remember(view) { mutableSetOf<String>() }
    val compactPins = remember(view) { mutableSetOf<String>() }
    val compactIcons = remember(view, density) { linkedMapOf<Pair<ExplorerSpotMarker, Boolean>, BitmapDescriptor>() }
    val visibleSpots = remember(view) { mutableListOf<SpotTarget>() }
    val latestLabelStyle by rememberUpdatedState(spotLabel)
    val latestPins by rememberUpdatedState(request.pins)
    val latestLabels by rememberUpdatedState(request.labels)
    val latestPadding by rememberUpdatedState(request.bottomPaddingDp)
    val latestTop by rememberUpdatedState(request.topPaddingDp)
    // Keep the selected label readable in dense streets. Omitted labels return on zoom.
    fun layoutLabels(google: GoogleMap) {
        if (gestureInProgress) return
        visibleSpots.clear()
        if (!latestLabels || latestPins.any { it.imageUrl != null }) {
            visibleLabels.clear()
            return
        }
        val projection = google.projection
        val used = mutableListOf<RectF>()
        val font = pinText(density, null)
        val spotFont = pinText(density, latestLabelStyle)
        // A newly arrived neighbour should not evict a visible label solely due to response order.
        val order = compareByDescending<TravelerMapPin> { it.selected }.thenByDescending { it.id in visibleLabels }
        val ordered = latestPins.sortedWith(order)
        visibleLabels.clear()
        for (pin in ordered) {
            val marker = markers[pin.id] ?: continue
            val point = projection.toScreenLocation(marker.position)
            val paint = if (pin.spotMarker != null && !pin.location) spotFont else font
            val label = paint.fitLabel(pin.title, density)
            val bounds = pin.labelBounds(paint.measureText(label) / density)
            val half = bounds.width * density / 2f
            val box = RectF(point.x - half, point.y - bounds.anchor * density, point.x + half,
                point.y + (bounds.height - bounds.anchor) * density)
            val spot = pin.spotMarker?.takeUnless { pin.location }
            val symbol = spot?.let {
                val side = categoryMarkerSize(pin.selected) * density
                RectF(point.x - side / 2, box.bottom - side, point.x + side / 2, box.bottom)
            }
            val visible = visiblePinArea(box, symbol, used, view.width.toFloat(), latestTop * density,
                view.height - latestPadding * density)
            if (visible != null) {
                used += visible
                val compact = visible !== box
                if (!compact) visibleLabels += pin.id
                if (spot != null) {
                    if (compact && compactPins.add(pin.id)) {
                        val icon = compactIcons.getOrPut(spot to pin.selected) {
                            val side = categoryMarkerSize(pin.selected)
                            val pixels = (side * density).toInt().coerceAtLeast(1)
                            val bitmap = createBitmap(pixels, pixels)
                            Canvas(bitmap).apply {
                                scale(density, density)
                                drawCategoryMarker(side / 2, 0f, spot, pin.selected)
                            }
                            BitmapDescriptorFactory.fromBitmap(bitmap)
                        }
                        if (compactIcons.size > 64) compactIcons.remove(compactIcons.keys.first())
                        marker.setIcon(icon)
                        marker.setAnchor(.5f, 1f - 1f / categoryMarkerSize(pin.selected))
                    } else if (!compact && compactPins.remove(pin.id)) {
                        marker.setIcon(icons[pin to true] ?: BitmapDescriptorFactory.fromBitmap(
                            pinBitmap(pin, true, density, primary, foreground, labelSurface, onPrimary, latestLabelStyle)))
                        marker.setAnchor(.5f, bounds.anchorRatio)
                    }
                    // A compact pin has no tappable label above its icon.
                    visibleSpots += SpotTarget(pin.id, point.x / density, box.top / density,
                        if (compact) 0f else bounds.width, pin.selected)
                }
            }
            if (marker.isVisible != (visible != null)) marker.isVisible = visible != null
        }
    }
    fun settleViewport(google: GoogleMap) {
        if (cameraKey == null || gestureInProgress && view.touching) return
        gestureInProgress = false
        layoutLabels(google)
        val projection = google.projection
        val bounds = projection.visibleRegion.latLngBounds
        val camera = google.cameraPosition
        var south = bounds.southwest.latitude
        var north = bounds.northeast.latitude
        if (latestLabels && latestTop > 0f) {
            // The SDK's full view extends behind both the search bar and the bottom sheet.
            val top = ((latestTop + categoryMarkerSize(false)) * density).toInt()
            val bottom = view.height - (latestPadding * density).toInt()
            if (bottom <= top || view.width == 0) return
            north = projection.fromScreenLocation(android.graphics.Point(view.width / 2, top)).latitude
            south = projection.fromScreenLocation(android.graphics.Point(view.width / 2, bottom)).latitude
        }
        latestEvents.viewport(TravelerMapViewport(GeoPoint(camera.target.latitude, camera.target.longitude), camera.zoom,
            bounds.southwest.longitude, south, bounds.northeast.longitude, north))
    }

    // With tiles unavailable, the SDK can omit the idle callback. Never leave updates
    // suspended after touch-up. Wait for a stationary camera, including inertial scrolling.
    LaunchedEffect(map, gestureInProgress) {
        val google = map ?: return@LaunchedEffect
        while (gestureInProgress) {
            val before = google.cameraPosition
            delay(300)
            if (gestureInProgress && !view.touching && before == google.cameraPosition) settleViewport(google)
        }
    }

    val photoPins = remember(request.pins) {
        request.pins.mapNotNull { pin ->
            pin.imageUrl?.takeIf { !pin.location && it.isNotBlank() }?.let { pin.id to it }
        }.sortedBy { it.first }
    }
    LaunchedEffect(map, photoPins, density) {
        if (map == null) return@LaunchedEffect
        val permits = Semaphore(4)
        coroutineScope {
            photoPins.map { it.second }.distinct().forEach { url -> launch {
                permits.withPermit {
                    if (photoPins.filter { it.second == url }.all { assignedPhotos[it.first] == url }) return@withPermit
                    val icon = photoIcons.remove(url)?.also { photoIcons[url] = it } ?: run {
                        val result = SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(url)
                            .size((38 * density).toInt()).allowHardware(false).build())
                        currentCoroutineContext().ensureActive()
                        if (result !is SuccessResult) return@withPermit
                        val bitmap = result.image.toBitmap(result.image.width, result.image.height)
                        BitmapDescriptorFactory.fromBitmap(photoPinBitmap(bitmap, density)).also {
                            photoIcons[url] = it
                            while (photoIcons.size > 128) photoIcons.remove(photoIcons.keys.first())
                        }
                    }
                    currentCoroutineContext().ensureActive()
                    latestPins.filter { !it.location && it.imageUrl == url }.forEach { pin ->
                        markers[pin.id]?.let { marker -> marker.setIcon(icon); assignedPhotos[pin.id] = url }
                    }
                }
            } }
        }
    }
    LaunchedEffect(map, size, request.topPaddingDp, request.bottomPaddingDp, request.pins, loaded, focusTarget) {
        if (request.labels) {
            // Read projection after the SDK has applied insets and the IME has finished resizing.
            delay(120)
            val google = map ?: return@LaunchedEffect
            // The previous viewport can exclude the requested Spot entirely. Waiting for a
            // pin in that response would leave the map empty until a manual pan.
            val target = focusTarget
            if (target != null && cameraKey == request.camera.key) {
                val tip = google.projection.toScreenLocation(LatLng(target.latitude, target.longitude))
                val shift = categoryBounds(0f, selected = true).verticalCorrection(
                    tip.y / density, request.topPaddingDp, size.height / density - request.bottomPaddingDp)
                if (shift != 0f) google.moveCamera(CameraUpdateFactory.scrollBy(0f, shift * density))
            }
            if (!gestureInProgress && request.topPaddingDp > 0f) settleViewport(google) else layoutLabels(google)
        }
    }
    DisposableEffect(view, lifecycle, registry) {
        var disposed = false
        var started = false
        var resumed = false
        fun synchronize() {
            val shouldResume = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            val shouldStart = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            if (!shouldResume && resumed) { view.onPause(); resumed = false }
            if (!shouldStart && started) { view.onStop(); started = false }
            if (shouldStart && !started) { view.onStart(); started = true }
            if (shouldResume && !resumed) { view.onResume(); resumed = true }
            map?.showUserPosition(context, latestUserLocation && shouldResume)
        }
        view.onCreate(registry.consumeRestoredStateForKey(savedStateKey))
        registry.registerSavedStateProvider(savedStateKey) { Bundle().also(view::onSaveInstanceState) }
        synchronize()
        val observer = LifecycleEventObserver { _, _ -> if (!disposed) synchronize() }
        lifecycle.addObserver(observer)
        val callbacks = object : ComponentCallbacks2 {
            override fun onConfigurationChanged(newConfig: Configuration) {}
            @Deprecated("Retained for Maps SDK on older Android versions")
            override fun onLowMemory() { if (!disposed) view.onLowMemory() }
            @Suppress("DEPRECATION")
            override fun onTrimMemory(level: Int) { if (!disposed && level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) view.onLowMemory() }
        }
        context.registerComponentCallbacks(callbacks)
        view.getMapAsync { google ->
            if (!disposed) {
                google.isIndoorEnabled = false
                google.isBuildingsEnabled = false
                google.uiSettings.isMapToolbarEnabled = false
                google.uiSettings.isMyLocationButtonEnabled = false
                // Basic basemap only. The application owns every discoverable Spot and location.
                google.setMapStyle(MapStyleOptions("""[{"featureType":"poi","stylers":[{"visibility":"off"}]},{"featureType":"transit","stylers":[{"visibility":"off"}]}]"""))
                // Maps gives the highest z-index priority even when its transparent touch padding
                // overlaps another pin. Resolve the visible shape first, only on completed SDK taps.
                fun tappedSpot(): String? = view.takeTap()?.takeUnless { gestureInProgress }?.let { tap ->
                    visibleSpots.spotAt(tap.x / density, tap.y / density)
                }
                google.setOnMarkerClickListener { marker ->
                    (tappedSpot() ?: marker.tag as? String)?.let(latestEvents.selected)
                    true
                }
                google.setOnMapClickListener { tappedSpot()?.let(latestEvents.selected) }
                google.setOnMapLoadedCallback { if (!disposed) { loaded = true; latestEvents.status(TravelerMapStatus.READY) } }
                google.setOnCameraMoveStartedListener { reason ->
                    visibleSpots.clear()
                    if (reason == GoogleMap.OnCameraMoveStartedListener.REASON_GESTURE) {
                        gestureInProgress = true
                        focusTarget = null
                        latestEvents.gestureStarted()
                    }
                }
                google.setOnCameraIdleListener { if (!disposed) settleViewport(google) }
                map = google
            }
        }
        onDispose {
            disposed = true
            lifecycle.removeObserver(observer)
            context.unregisterComponentCallbacks(callbacks)
            registry.unregisterSavedStateProvider(savedStateKey)
            map?.apply {
                showUserPosition(context, false)
                setOnCameraMoveStartedListener(null); setOnCameraIdleListener(null); setOnMarkerClickListener(null); setOnMapLoadedCallback(null)
                setOnMapClickListener(null)
            }
            if (resumed) view.onPause()
            if (started) view.onStop()
            view.onDestroy()
        }
    }
    LaunchedEffect(view) {
        latestEvents.status(if (loaded) TravelerMapStatus.READY else TravelerMapStatus.LOADING)
        delay(25_000)
        if (!loaded) latestEvents.status(TravelerMapStatus.UNAVAILABLE)
    }
    AndroidView(factory = { view }, modifier = modifier.onSizeChanged { size = it }, update = {
        val google = map ?: return@AndroidView
        google.showUserPosition(context, request.showUserLocation && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        val budget = (size.height - 96 * density).toInt().coerceAtLeast(0)
        val bottom = (request.bottomPaddingDp * density).toInt().coerceIn(0, budget)
        val top = (request.cameraTopInset() * density).toInt().coerceIn(0, budget - bottom)
        // Leave native markers anchored while the SDK pans. Apply the newest frame at idle.
        if (gestureInProgress && request.labels && cameraKey == request.camera.key) return@AndroidView
        if (appliedPadding != (top to bottom)) {
            google.setPadding(0, top, 0, bottom)
            appliedPadding = top to bottom
        }
        val sameStyle = renderedLabels == request.labels && renderedColors == (primary to foreground) && renderedLabelStyle == spotLabel
        if (renderedPins != request.pins || !sameStyle) {
            if (!sameStyle) icons.clear()
            val old = if (sameStyle) renderedPins.orEmpty().associateBy { it.id } else emptyMap()
            val incoming = request.pins.map { it.id }.toSet()
            compactPins.retainAll(incoming)
            markers.keys.filter { it !in incoming }.forEach { id -> markers.remove(id)?.remove(); assignedPhotos.remove(id) }
            val checkCollisions = request.labels && request.pins.none { it.imageUrl != null }
            request.pins.forEach { pin ->
                if (old[pin.id] != pin || markers[pin.id] == null) {
                    compactPins.remove(pin.id)
                    val existing = markers[pin.id]
                    val cachedPhoto = pin.imageUrl?.let(photoIcons::get)
                    val keepPhoto = existing != null && pin.imageUrl != null && assignedPhotos[pin.id] == pin.imageUrl
                    val icon = cachedPhoto ?: if (keepPhoto) null else icons.getOrPut(pin to request.labels) {
                        BitmapDescriptorFactory.fromBitmap(pinBitmap(pin, request.labels, density, primary, foreground, labelSurface, onPrimary, spotLabel))
                    }
                    while (icons.size > 128) icons.remove(icons.keys.first())
                    val z = if (pin.selected) 2f else if (pin.location) 1f else 0f
                    val anchor = if (request.labels && pin.imageUrl == null) pin.labelBounds(0f).anchorRatio else .5f
                    if (existing == null) google.addMarker(MarkerOptions().position(LatLng(pin.point.latitude, pin.point.longitude)).title(pin.title)
                        .anchor(.5f, anchor).visible(!checkCollisions).zIndex(z).icon(icon))?.let { it.tag = pin.id; markers[pin.id] = it }
                    else {
                        if (old[pin.id]?.point != pin.point) existing.position = LatLng(pin.point.latitude, pin.point.longitude)
                        if (old[pin.id]?.title != pin.title) existing.title = pin.title
                        existing.zIndex = z
                        if (icon != null) existing.setIcon(icon)
                        existing.setAnchor(.5f, anchor)
                        if (!checkCollisions) existing.isVisible = true
                    }
                    if (cachedPhoto != null) assignedPhotos[pin.id] = pin.imageUrl!! else if (!keepPhoto) assignedPhotos.remove(pin.id)
                }
            }
            layoutLabels(google)
            renderedLabelStyle = spotLabel
            renderedPins = request.pins; renderedLabels = request.labels; renderedColors = primary to foreground
        }
        if (cameraKey != request.camera.key && size.width > 0 && size.height > 0 && request.camera.points.isNotEmpty()) {
            val points = request.camera.points.distinct()
            val update = if (points.size == 1) CameraUpdateFactory.newLatLngZoom(LatLng(points[0].latitude, points[0].longitude), request.camera.zoom)
            else CameraUpdateFactory.newLatLngBounds(LatLngBounds.builder().apply { points.forEach { include(LatLng(it.latitude, it.longitude)) } }.build(), (32 * density).toInt())
            cameraKey = request.camera.key
            focusTarget = points.singleOrNull()?.takeIf { request.camera.focusOnSpot }
            google.moveCamera(update)
        }
    })
}

/** The SDK location layer is separate from catalog pins and never requests permission itself. */
@SuppressLint("MissingPermission")
private fun GoogleMap.showUserPosition(context: Context, requested: Boolean) {
    val permitted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    try {
        val enabled = requested && permitted
        if (isMyLocationEnabled != enabled) isMyLocationEnabled = enabled
    } catch (_: SecurityException) {
        // Permission can be revoked between the check and the SDK call.
        isMyLocationEnabled = false
    }
    // Explorer owns the position button and camera; enabling the dot must not add a second control.
    uiSettings.isMyLocationButtonEnabled = false
}

/** Keep category artwork visible when only the larger label collides. Never move the tip. */
internal fun visiblePinArea(label: RectF, icon: RectF?, used: List<RectF>, width: Float, top: Float, bottom: Float): RectF? {
    fun fits(box: RectF) = box.left >= 0 && box.right <= width && box.top >= top && box.bottom <= bottom &&
        used.none { RectF.intersects(it, box) }
    return if (fits(label)) label else icon?.takeIf { fits(it) }
}

/** Map-local dp, with the same label and icon geometry used by pinBitmap. */
internal data class SpotTarget(val id: String, val centerX: Float, val top: Float, val width: Float, val selected: Boolean)

internal fun List<SpotTarget>.spotAt(x: Float, y: Float): String? {
    var expanded: String? = null
    for (spot in this) {
        val dx = kotlin.math.abs(x - spot.centerX)
        val dy = y - spot.top
        val radius = categoryMarkerSize(spot.selected) / 2f
        val iconY = kotlin.math.abs(dy - CATEGORY_TOP - radius)
        if ((dy in 3f..51f && dx <= spot.width / 2f - 4f) || (dx <= radius && iconY <= radius)) return spot.id
        if (expanded == null && dx <= 24f && iconY <= 24f) expanded = spot.id
    }
    return expanded
}

private data class MapTap(val x: Float, val y: Float, val time: Long)

private class GestureMapView(context: Context, options: GoogleMapOptions) : MapView(context, options) {
    constructor(context: Context) : this(context, GoogleMapOptions())
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var tap: MapTap? = null
    private var down: MapTap? = null
    var touching = false
        private set

    fun takeTap(): MapTap? {
        val last = tap
        tap = null
        return last?.takeIf { SystemClock.uptimeMillis() - it.time <= ViewConfiguration.getDoubleTapTimeout() + 100L }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touching = true
                parent?.requestDisallowInterceptTouchEvent(true)
                tap = null
                down = MapTap(event.x, event.y, event.eventTime)
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> down?.let {
                if (kotlin.math.hypot(event.x - it.x, event.y - it.y) > slop) down = null
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    if (down != null && event.eventTime - it.time < ViewConfiguration.getLongPressTimeout()) {
                        tap = MapTap(event.x, event.y, event.eventTime)
                    }
                    down = null
                }
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> { down = null; tap = null }
        }
        val ended = event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL
        if (ended) touching = false
        val handled = super.dispatchTouchEvent(event)
        if (ended) parent?.requestDisallowInterceptTouchEvent(false)
        return handled
    }
}

// Drawing, collision detection and Google Maps anchors must use the same dimensions.
private const val CATEGORY_TOP = 55f

// Google centers the tip, not the whole bitmap. Bias the camera so the label and the tip
// share the visible map between search and the sheet, even before the first viewport read.
internal fun TravelerMapRequest.cameraTopInset(): Float {
    if (!labels || topPaddingDp <= 0f) return topPaddingDp
    return topPaddingDp + CATEGORY_TOP + categoryMarkerSize(selected = true) - 2f
}

// Transparent shadow gutters are outside the hit/collision box. Keep the tip at its map coordinate.
private const val SHADOW_TOP = 14f
private const val SHADOW_SIDE = 16f
internal data class MarkerBounds(val width: Float, val height: Float, val anchor: Float, val topGutter: Float = 0f) {
    val anchorRatio get() = (anchor + topGutter) / (height + topGutter)

    /** Camera scroll in dp. Leave a visible marker alone, including when the sheet collapses. */
    fun verticalCorrection(tip: Float, top: Float, bottom: Float): Float {
        val minTip = top + anchor
        val maxTip = bottom - (height - anchor)
        if (maxTip <= minTip || tip in minTip..maxTip) return 0f
        return tip - (minTip + maxTip) / 2f
    }
}

internal fun TravelerMapPin.labelBounds(textWidth: Float): MarkerBounds {
    if (spotMarker == null || location || imageUrl != null) return MarkerBounds(textWidth + 70f, 72f, 64f)
    return categoryBounds(textWidth, selected)
}

private fun categoryBounds(textWidth: Float, selected: Boolean): MarkerBounds {
    val size = categoryMarkerSize(selected)
    val height = CATEGORY_TOP + size
    return MarkerBounds(maxOf(textWidth + 38f, size + 8f), height, height - 1f, SHADOW_TOP)
}

internal data class SpotLabel(val face: Typeface, val textSizePx: Float)

private fun pinText(density: Float, style: SpotLabel?) = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
    textSize = style?.textSizePx ?: (15 * density)
    typeface = style?.face ?: Typeface.create("sans-serif-medium", Typeface.NORMAL)
    if (style != null) letterSpacing = -.01f
}

private fun android.text.TextPaint.fitLabel(title: String, density: Float): String =
    android.text.TextUtils.ellipsize(title, this, 146 * density, android.text.TextUtils.TruncateAt.END).toString()

internal fun pinBitmap(pin: TravelerMapPin, showLabels: Boolean, density: Float, primary: Int, foreground: Int,
    surface: Int, onPrimary: Int, spotLabel: SpotLabel): Bitmap {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = primary }
    if (!showLabels || pin.imageUrl != null) {
        val diameter = (if (pin.selected || pin.imageUrl != null) 38 else 20) * density
        val bitmap = createBitmap(diameter.toInt(), diameter.toInt())
        val canvas = Canvas(bitmap)
        val r = diameter / 2f
        canvas.drawCircle(r, r, r, paint)
        paint.color = Color.WHITE
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3 * density
        canvas.drawCircle(r, r, r - 1.5f * density, paint)
        return bitmap
    }
    val spot = pin.spotMarker?.takeUnless { pin.location }
    val text = pinText(density, spot?.let { spotLabel })
    val label = text.fitLabel(pin.title, density)
    val bounds = pin.labelBounds(text.measureText(label) / density)
    val width = bounds.width
    val side = if (spot != null) SHADOW_SIDE else 0f
    val bitmap = createBitmap(((width + 2 * side) * density).toInt(), ((bounds.height + bounds.topGutter) * density).toInt())
    val canvas = Canvas(bitmap)
    canvas.translate(side * density, bounds.topGutter * density)
    paint.color = if (pin.selected) primary else surface
    if (spot != null) {
        // Figma blur 14 dp corresponds to sigma 7 dp. Paint takes a blur radius in pixels.
        paint.setShadowLayer((7f * density - .5f) / .57735f, 0f, 4f * density, 0x2617183A)
        canvas.drawRoundRect(4f * density, 3f * density, (width - 4) * density, 51f * density,
            16f * density, 16f * density, paint)
        canvas.scale(density, density)
    } else {
        canvas.scale(density, density)
        paint.setShadowLayer(3f, 0f, 2f, 0x40000000)
        canvas.drawRoundRect(4f, 3f, width - 4, 51f, 16f, 16f, paint)
    }
    paint.clearShadowLayer()
    text.textSize /= density
    text.color = if (pin.selected) onPrimary else foreground
    val baseline = 27f - (text.ascent() + text.descent()) / 2
    if (spot != null) {
        text.textAlign = Paint.Align.CENTER
        canvas.drawText(label, width / 2, baseline, text)
        canvas.drawCategoryMarker(width / 2, CATEGORY_TOP, spot, pin.selected)
        return bitmap
    }
    paint.color = Color.WHITE
    canvas.drawCircle(width / 2, bounds.anchor, 7f, paint)
    paint.color = primary
    canvas.drawCircle(width / 2, bounds.anchor, 6f, paint)
    canvas.translate(7f, 0f)
    paint.color = if (pin.selected) onPrimary else primary
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 1.6f
    canvas.drawPath(Path().apply {
        moveTo(24f, 35f)
        cubicTo(22f, 33f, 17.8f, 29f, 17.8f, 25.5f)
        cubicTo(17.8f, 17f, 30.2f, 17f, 30.2f, 25.5f)
        cubicTo(30.2f, 29f, 26f, 33f, 24f, 35f)
        close()
    }, paint)
    canvas.drawCircle(24f, 25.5f, 2f, paint)
    canvas.drawText(label, 37f, baseline, text)
    return bitmap
}

private fun photoPinBitmap(photo: Bitmap, density: Float): Bitmap {
    val size = (38 * density).toInt().coerceAtLeast(1)
    val bitmap = createBitmap(size, size)
    val canvas = Canvas(bitmap)
    val center = size / 2f
    val radius = center - 1.5f * density
    val side = minOf(photo.width, photo.height)
    val left = (photo.width - side) / 2
    val top = (photo.height - side) / 2
    canvas.withClip(Path().apply { addCircle(center, center, radius, Path.Direction.CW) }) {
        drawBitmap(photo, Rect(left, top, left + side, top + side), RectF(0f, 0f, size.toFloat(), size.toFloat()),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    }
    canvas.drawCircle(center, center, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 3 * density })
    return bitmap
}
