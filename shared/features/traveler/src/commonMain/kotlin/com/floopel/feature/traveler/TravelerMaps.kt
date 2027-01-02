package com.floopel.feature.traveler

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.floopel.feature.traveler.domain.model.GeoPoint
import com.floopel.feature.traveler.domain.model.SpotMarkerStyle

/** Platform-neutral map boundary. Provider objects and location permissions belong to the native host. */
data class TravelerMapPin(val id: String, val title: String, val point: GeoPoint,
    val location: Boolean = false, val selected: Boolean = false, val imageUrl: String? = null,
    val spotMarker: ExplorerSpotMarker? = null)

/** Explorer opts into category artwork even when the catalog has no category for a Spot. */
data class ExplorerSpotMarker(val categorySlug: String?, val style: SpotMarkerStyle? = null)

/** A new key requests a camera move; updating points with the same key only saves its current position. */
data class TravelerMapCamera(val key: String, val points: List<GeoPoint>, val zoom: Float = 13f,
    /** A search result must fit above the sheet even before its marker page has arrived. */
    val focusOnSpot: Boolean = false)
data class TravelerMapViewport(val center: GeoPoint, val zoom: Float,
    val west: Double, val south: Double, val east: Double, val north: Double) {
    /** The marker endpoint limits each non-crossing bounding box to 1,600 square degrees. */
    internal fun exceedsMarkerLimit(): Boolean {
        val widest = if (west <= east) east - west else maxOf(180.0 - west, east + 180.0)
        return widest * (north - south) > 1600.0
    }

    /** The API accepts non-crossing west,south,east,north bounds. Split a dateline viewport. */
    fun boundingBoxes(): List<String> {
        if (!listOf(west, south, east, north).all(Double::isFinite) || south >= north ||
            south < -90 || north > 90 || west !in -180.0..180.0 || east !in -180.0..180.0) return emptyList()
        return if (west < east) listOf("$west,$south,$east,$north")
        else if (west > east) buildList {
            if (west < 180) add("$west,$south,180.0,$north")
            if (east > -180) add("-180.0,$south,$east,$north")
        }
        else emptyList()
    }
}

data class TravelerMapRequest(val camera: TravelerMapCamera, val pins: List<TravelerMapPin>,
    val labels: Boolean = false, val bottomPaddingDp: Float = 0f,
    /** Native host draws the real device position only while foregrounded and permitted. */
    val showUserLocation: Boolean = false,
    /** Map overlays in front of the SDK, excluded from the camera's usable area. */
    val topPaddingDp: Float = 0f)
enum class TravelerMapStatus { LOADING, READY, UNAVAILABLE }
enum class TravelerMapLocationStatus { READY, PERMISSION_REQUIRED, SERVICES_DISABLED, UNAVAILABLE }
class TravelerMapEvents(val selected: (String) -> Unit, val viewport: (TravelerMapViewport) -> Unit = {},
    val gestureStarted: () -> Unit = {}, val status: (TravelerMapStatus) -> Unit = {})
typealias TravelerMapRenderer = @Composable (TravelerMapRequest, Modifier, TravelerMapEvents) -> Unit
