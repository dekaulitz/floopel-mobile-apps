package com.floopel.feature.traveler.presentation.catalog

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

@Composable
internal fun TravelerMapContent(request: TravelerMapRequest, renderer: TravelerMapRenderer?,
    modifier: Modifier = Modifier, selected: (String) -> Unit, gestureStarted: () -> Unit = {},
    viewport: (TravelerMapViewport) -> Unit = {}) {
    var attempt by remember { mutableIntStateOf(0) }
    var status by remember(attempt) { mutableStateOf(TravelerMapStatus.LOADING) }
    Box(modifier) {
        if (renderer != null) key(attempt) {
            renderer(request, Modifier.fillMaxSize().testTag("traveler-map"),
                TravelerMapEvents(selected, viewport, gestureStarted) { status = it })
        }
        if (renderer != null && status == TravelerMapStatus.LOADING) {
            LoadingLayout(Modifier.align(androidx.compose.ui.Alignment.TopCenter).padding(16.dp)) { phase ->
                LoadingBlock(Modifier.width(112.dp).height(14.dp), phase)
            }
        }
        if (renderer == null || status == TravelerMapStatus.UNAVAILABLE) Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(s(Res.string.maps_unavailable), style = MaterialTheme.typography.bodySmall)
                if (renderer != null) FloopelButton(s(Res.string.retry), { attempt++ }, secondary = true)
            }
        }
    }
}

/** Figma 54:1001 / 53:1054. Content pins are catalog records, never provider POIs. */
@Composable
internal fun CatalogMapPreview(entry: CatalogEntry, locations: List<CatalogEntry>, spots: List<CatalogEntry>,
    renderer: TravelerMapRenderer?, open: (CatalogEntry) -> Unit) {
    val entries = (locations + listOf(entry) + spots).filter { it.geo?.validMapPoint() == true }.distinctBy { it.id }
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(s(Res.string.map_location_nearby), style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp))
        if (entries.isEmpty()) {
            Text(s(Res.string.map_coordinates_unavailable), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            var latitude by rememberSaveable(entry.id) { mutableStateOf<Double?>(null) }
            var longitude by rememberSaveable(entry.id) { mutableStateOf<Double?>(null) }
            var zoom by rememberSaveable(entry.id) { mutableFloatStateOf(13f) }
            val points = if (latitude != null && longitude != null) listOf(GeoPoint(latitude!!, longitude!!)) else entries.mapNotNull { it.geo }
            TravelerMapContent(TravelerMapRequest(TravelerMapCamera(entry.id, points, zoom), entries.map {
                TravelerMapPin(it.id, it.title, it.geo!!, it.kind == CatalogKind.LOCATION, it.id == entry.id,
                    imageUrl = it.coverUrl.takeIf { _ -> it.kind == CatalogKind.SPOT })
            }, labels = true), renderer, Modifier.fillMaxWidth().height(238.dp).clip(FloopelShape.card).testTag("catalog-map-preview"),
                selected = { id -> entries.firstOrNull { it.id == id && it.id != entry.id }?.let(open) },
                viewport = { latitude = it.center.latitude; longitude = it.center.longitude; zoom = it.zoom })
        }
    }
}

internal fun GeoPoint.validMapPoint() = latitude.isFinite() && longitude.isFinite() &&
    latitude in -90.0..90.0 && longitude in -180.0..180.0
