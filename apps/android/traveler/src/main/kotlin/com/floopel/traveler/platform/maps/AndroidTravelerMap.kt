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
import android.graphics.RectF
import android.graphics.Rect
import android.os.Bundle
import android.content.Context
import android.view.MotionEvent
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
    var map by remember { mutableStateOf<GoogleMap?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val view = remember(context) { GestureMapView(context, GoogleMapOptions().mapType(GoogleMap.MAP_TYPE_NORMAL)
        .compassEnabled(false).mapToolbarEnabled(false).zoomControlsEnabled(false).tiltGesturesEnabled(false).rotateGesturesEnabled(false)) }
    var cameraKey by remember { mutableStateOf<String?>(null) }
    var renderedPins by remember { mutableStateOf<List<TravelerMapPin>?>(null) }
    var renderedLabels by remember { mutableStateOf<Boolean?>(null) }
    var renderedColors by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val markers = remember { mutableMapOf<String, Marker>() }
    val icons = remember { linkedMapOf<Pair<TravelerMapPin, Boolean>, BitmapDescriptor>() }
    // Keep descriptors, not a second decoded-bitmap cache. SDK markers retain assigned icons
    // when an item leaves this bounded cache; Coil owns reusable decoded/network media.
    val photoIcons = remember(density) { linkedMapOf<String, BitmapDescriptor>() }
    val assignedPhotos = remember { mutableMapOf<String, String>() }
    val latestPins by rememberUpdatedState(request.pins)
    val latestLabels by rememberUpdatedState(request.labels)
    val latestPadding by rememberUpdatedState(request.bottomPaddingDp)
    val latestTop by rememberUpdatedState(request.topPaddingDp)
    // Keep the selected label readable in dense streets. Omitted labels return on zoom.
    fun layoutLabels(google: GoogleMap) {
        if (!latestLabels || latestPins.any { it.imageUrl != null }) return
        val projection = google.projection
        val used = mutableListOf<RectF>()
        val font = pinText(density)
        for (pin in latestPins.sortedByDescending { it.selected }) {
            val marker = markers[pin.id] ?: continue
            val point = projection.toScreenLocation(marker.position)
            val half = (minOf(font.measureText(pin.title), 146 * density) + LABEL_SIDE_SPACE * density) / 2f
            val box = RectF(point.x - half, point.y - LABEL_DOT_Y * density, point.x + half, point.y + 7 * density)
            val fits = box.right <= view.width && box.left >= 0 && box.top >= (latestTop - 30f).coerceAtLeast(0f) * density &&
                box.bottom <= view.height - latestPadding * density && used.none { RectF.intersects(it, box) }
            if (fits) used += box
            if (marker.isVisible != fits) marker.isVisible = fits
        }
    }
    val photoPins = request.pins.filter { !it.location && !it.imageUrl.isNullOrBlank() }.map { it.id to it.imageUrl!! }.sortedBy { it.first }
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
    LaunchedEffect(map, size, request.topPaddingDp, request.bottomPaddingDp, request.pins, loaded) {
        if (request.labels) {
            // Read projection after the SDK has applied insets and the IME has finished resizing.
            delay(120)
            map?.let(::layoutLabels)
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
                google.setOnMarkerClickListener { marker -> (marker.tag as? String)?.let(latestEvents.selected); true }
                google.setOnMapLoadedCallback { if (!disposed) { loaded = true; latestEvents.status(TravelerMapStatus.READY) } }
                google.setOnCameraIdleListener {
                    if (!disposed && cameraKey != null) {
                        layoutLabels(google)
                        val bounds = google.projection.visibleRegion.latLngBounds
                        val camera = google.cameraPosition
                        latestEvents.viewport(TravelerMapViewport(GeoPoint(camera.target.latitude, camera.target.longitude), camera.zoom,
                            bounds.southwest.longitude, bounds.southwest.latitude, bounds.northeast.longitude, bounds.northeast.latitude))
                    }
                }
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
                setOnCameraIdleListener(null); setOnMarkerClickListener(null); setOnMapLoadedCallback(null)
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
        val budget = (view.height - 96 * density).toInt().coerceAtLeast(0)
        val bottom = (request.bottomPaddingDp * density).toInt().coerceIn(0, budget)
        val top = (request.topPaddingDp * density).toInt().coerceIn(0, budget - bottom)
        google.setPadding(0, top, 0, bottom)
        if (renderedPins != request.pins || renderedLabels != request.labels || renderedColors != (primary to foreground)) {
            val sameStyle = renderedLabels == request.labels && renderedColors == (primary to foreground)
            if (!sameStyle) icons.clear()
            val old = if (sameStyle) renderedPins.orEmpty().associateBy { it.id } else emptyMap()
            val incoming = request.pins.map { it.id }.toSet()
            markers.keys.filter { it !in incoming }.forEach { id -> markers.remove(id)?.remove(); assignedPhotos.remove(id) }
            request.pins.forEach { pin ->
                if (old[pin.id] != pin || markers[pin.id] == null) {
                    val existing = markers[pin.id]
                    val cachedPhoto = pin.imageUrl?.let(photoIcons::get)
                    val keepPhoto = existing != null && pin.imageUrl != null && assignedPhotos[pin.id] == pin.imageUrl
                    val icon = cachedPhoto ?: if (keepPhoto) null else icons.getOrPut(pin to request.labels) {
                        BitmapDescriptorFactory.fromBitmap(pinBitmap(pin, request.labels, density, primary, foreground, labelSurface, onPrimary))
                    }
                    while (icons.size > 128) icons.remove(icons.keys.first())
                    val z = if (pin.selected) 2f else if (pin.location) 1f else 0f
                    if (existing == null) google.addMarker(MarkerOptions().position(LatLng(pin.point.latitude, pin.point.longitude)).title(pin.title)
                        .anchor(.5f, .5f).zIndex(z).icon(icon))?.let { it.tag = pin.id; markers[pin.id] = it }
                    else { existing.position = LatLng(pin.point.latitude, pin.point.longitude); existing.title = pin.title; existing.zIndex = z; if (icon != null) existing.setIcon(icon) }
                    markers[pin.id]?.setAnchor(.5f, if (request.labels && pin.imageUrl == null) LABEL_DOT_Y / LABEL_HEIGHT else .5f)
                    if (cachedPhoto != null) assignedPhotos[pin.id] = pin.imageUrl!! else if (!keepPhoto) assignedPhotos.remove(pin.id)
                }
            }
            layoutLabels(google)
            renderedPins = request.pins; renderedLabels = request.labels; renderedColors = primary to foreground
        }
        if (cameraKey != request.camera.key && size.width > 0 && size.height > 0 && request.camera.points.isNotEmpty()) {
            val points = request.camera.points.distinct()
            val update = if (points.size == 1) CameraUpdateFactory.newLatLngZoom(LatLng(points[0].latitude, points[0].longitude), request.camera.zoom)
            else CameraUpdateFactory.newLatLngBounds(LatLngBounds.builder().apply { points.forEach { include(LatLng(it.latitude, it.longitude)) } }.build(), (32 * density).toInt())
            cameraKey = request.camera.key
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

private class GestureMapView(context: Context, options: GoogleMapOptions) : MapView(context, options) {
    constructor(context: Context) : this(context, GoogleMapOptions())
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) parent?.requestDisallowInterceptTouchEvent(true)
        val handled = super.dispatchTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) parent?.requestDisallowInterceptTouchEvent(false)
        return handled
    }
}

// Bitmap dimensions include the shadow gutter. The marker anchors at the center of the dot.
private const val LABEL_SIDE_SPACE = 70f
private const val LABEL_DOT_Y = 64f
private const val LABEL_HEIGHT = 72f

private fun pinText(density: Float) = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
    textSize = 15 * density
    typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
}

private fun pinBitmap(pin: TravelerMapPin, showLabels: Boolean, density: Float, primary: Int, foreground: Int,
    surface: Int, onPrimary: Int): Bitmap {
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
    val text = pinText(density)
    val label = android.text.TextUtils.ellipsize(pin.title, text, 146 * density, android.text.TextUtils.TruncateAt.END).toString()
    val width = text.measureText(label) / density + LABEL_SIDE_SPACE
    val bitmap = createBitmap((width * density).toInt(), (LABEL_HEIGHT * density).toInt())
    val canvas = Canvas(bitmap)
    canvas.scale(density, density)
    paint.color = if (pin.selected) primary else surface
    paint.setShadowLayer(3f, 0f, 2f, 0x40000000)
    canvas.drawRoundRect(4f, 3f, width - 4, 51f, 16f, 16f, paint)
    paint.clearShadowLayer()
    paint.color = Color.WHITE
    canvas.drawCircle(width / 2, LABEL_DOT_Y, 7f, paint)
    paint.color = primary
    canvas.drawCircle(width / 2, LABEL_DOT_Y, 6f, paint)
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
    text.textSize = 15f
    text.color = if (pin.selected) onPrimary else foreground
    canvas.drawText(label, 37f, 27f - (text.ascent() + text.descent()) / 2, text)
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
