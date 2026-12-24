package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.component.FloopelTopBar
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*
import kotlin.math.max

/** Figma 134:2933 selection anatomy; interactive crop requested by the product owner. */
@Composable
internal fun TripBannerCropScreen(state: TripBannerCropState, model: TripBannerCropViewModel,
    windowStyle: @Composable (Boolean) -> Unit) {
    val image = state.image ?: return
    Dialog(onDismissRequest = model::cancel, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        windowStyle(false)
        Surface(Modifier.fillMaxSize().testTag("trip-banner-crop"), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                FloopelTopBar(s(Res.string.banner_selection_title), navigationIcon = {
                    IconButton(model::cancel, Modifier.size(48.dp)) { Icon(FloopelIcons.ArrowBack, s(Res.string.back)) }
                })
                BoxWithConstraints(Modifier.weight(1f)) {
                    val minimum = maxHeight
                    val metadata = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 17.55.sp)
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = minimum).padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
                        BannerCropPreview(image, state, model)
                        // A status is read-only; the mapped FilterChip requires a click action.
                        ReaderStatusLabel(s(Res.string.banner_selection_unsaved))
                        Text(s(Res.string.banner_for_trip), style = MaterialTheme.typography.headlineSmall.copy(
                            fontSize = 24.sp, lineHeight = 32.4.sp, fontWeight = FontWeight.Bold))
                        if (state.title.isNotBlank()) Text(state.title, style = metadata, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(s(Res.string.banner_selection_requirements), style = metadata, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(s(Res.string.banner_crop_hint), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            IconButton({ model.transform(TripBannerCrop(quarterTurns = (state.crop.quarterTurns + 3) % 4)) },
                                Modifier.size(48.dp).testTag("trip-banner-rotate"), enabled = state.previewReady && !state.applying) {
                                Icon(FloopelIcons.RotateLeft, s(Res.string.photo_rotate))
                            }
                        }
                        if (state.applying) LinearProgressIndicator(Modifier.fillMaxWidth())
                        if (state.failure) Text(s(Res.string.banner_crop_error), color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        FloopelButton(s(Res.string.banner_cancel_selection), model::cancel, Modifier.fillMaxWidth().testTag("trip-banner-crop-cancel"), secondary = true)
                        FloopelButton(s(if (state.owner?.destination == Destination.TRIP_FORM) Res.string.banner_back_to_form else Res.string.banner_use),
                            model::apply, Modifier.fillMaxWidth().testTag("trip-banner-crop-apply"), enabled = state.previewReady && !state.applying)
                        if (state.owner?.destination == Destination.TRIP_FORM) Text(s(Res.string.banner_selection_save_hint),
                            style = metadata, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun BannerCropPreview(image: TravelerImage, state: TripBannerCropState, model: TripBannerCropViewModel) {
    val bytes = remember(image) { image.bytes() }
    val context = LocalPlatformContext.current
    val request = remember(bytes, context) { ImageRequest.Builder(context).data(bytes).size(2048).build() }
    val painter = rememberAsyncImagePainter(request)
    val painterState by painter.state.collectAsState()
    val intrinsic = painter.intrinsicSize
    val loaded = painterState is AsyncImagePainter.State.Success && intrinsic.width.isFinite() && intrinsic.height.isFinite() && intrinsic.width > 0 && intrinsic.height > 0
    LaunchedEffect(loaded) { model.previewReady(loaded) }
    LaunchedEffect(painterState) { if (painterState is AsyncImagePainter.State.Error) model.previewFailed() }
    val latest by rememberUpdatedState(state)
    fun update(zoom: Float, x: Float, y: Float) {
        if (loaded && !latest.applying && zoom.isFinite() && x.isFinite() && y.isFinite())
            model.transform(clampBannerCrop(intrinsic.width, intrinsic.height, latest.crop.copy(zoom = zoom.coerceIn(1f, 8f), panX = x, panY = y)))
    }
    val zoomIn = s(Res.string.photo_zoom_in); val zoomOut = s(Res.string.photo_zoom_out)
    val left = s(Res.string.photo_pan_left); val right = s(Res.string.photo_pan_right)
    val up = s(Res.string.photo_pan_up); val down = s(Res.string.photo_pan_down)
    val description = s(Res.string.banner_crop_preview)
    val grid = MaterialTheme.colorScheme.surface.copy(alpha = .6f)
    Box(Modifier.fillMaxWidth().aspectRatio(TripBannerPolicy.AspectRatio).clip(FloopelShape.publicationCover)
        .background(MaterialTheme.colorScheme.surfaceContainerLow)) {
        Canvas(Modifier.fillMaxSize().testTag(if (loaded) "trip-banner-crop-ready" else "trip-banner-crop-loading")
            .semantics {
                contentDescription = description
                customActions = listOf(CustomAccessibilityAction(zoomIn) { update(latest.crop.zoom * 1.2f, latest.crop.panX, latest.crop.panY); loaded },
                    CustomAccessibilityAction(zoomOut) { update(latest.crop.zoom / 1.2f, latest.crop.panX, latest.crop.panY); loaded },
                    CustomAccessibilityAction(left) { update(latest.crop.zoom, latest.crop.panX - .2f, latest.crop.panY); loaded },
                    CustomAccessibilityAction(right) { update(latest.crop.zoom, latest.crop.panX + .2f, latest.crop.panY); loaded },
                    CustomAccessibilityAction(up) { update(latest.crop.zoom, latest.crop.panX, latest.crop.panY - .2f); loaded },
                    CustomAccessibilityAction(down) { update(latest.crop.zoom, latest.crop.panX, latest.crop.panY + .2f); loaded })
            }.pointerInput(loaded, intrinsic) {
                if (loaded) detectTransformGestures { _, pan, zoom, _ ->
                    val crop = latest.crop
                    update(crop.zoom * zoom, crop.panX + pan.x / size.width, crop.panY + pan.y / size.height)
                }
            }) {
            if (loaded) {
                val crop = clampBannerCrop(intrinsic.width, intrinsic.height, state.crop)
                val odd = crop.quarterTurns % 2 != 0
                val w = if (odd) intrinsic.height else intrinsic.width
                val h = if (odd) intrinsic.width else intrinsic.height
                val factor = max(size.width / w, size.height / h) * crop.zoom
                withTransform({
                    translate(size.width / 2 + crop.panX * size.width, size.height / 2 + crop.panY * size.height)
                    rotate(crop.quarterTurns * 90f, Offset.Zero); scale(factor, factor, Offset.Zero)
                    translate(-intrinsic.width / 2, -intrinsic.height / 2)
                }) { with(painter) { draw(Size(intrinsic.width, intrinsic.height)) } }
                for (part in 1..2) {
                    drawLine(grid, Offset(size.width * part / 3, 0f), Offset(size.width * part / 3, size.height), 1.dp.toPx())
                    drawLine(grid, Offset(0f, size.height * part / 3), Offset(size.width, size.height * part / 3), 1.dp.toPx())
                }
            }
        }
        if (!loaded && !state.failure) CircularProgressIndicator(Modifier.align(Alignment.Center).size(24.dp), strokeWidth = 2.dp)
    }
}
