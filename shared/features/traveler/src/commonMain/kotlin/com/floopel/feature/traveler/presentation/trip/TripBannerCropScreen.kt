package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*
import kotlin.math.max

/** The 360:204 editor shows the crop sent to the server inside its guides. */
@Composable
internal fun TripBannerCropScreen(state: TripBannerCropState, model: TripBannerCropViewModel,
    privateTrip: Boolean = false, windowStyle: @Composable (Boolean) -> Unit) {
    val image = state.image ?: return
    TravelerDialog(onDismissRequest = model::cancel, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) { dismiss ->
        windowStyle(false)
        Surface(Modifier.fillMaxSize().testTag("trip-banner-crop"), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                JournalToolbar(s(Res.string.banner_selection_title), dismiss)
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    var editing by remember(image) { mutableStateOf(false) }
                    BannerCropPreview(image, state, model, editing) { editing = it }
                    Text(s(if (privateTrip) Res.string.banner_preview_private else Res.string.banner_preview_trip),
                        modifier = Modifier.heightIn(min = 22.dp).wrapContentHeight(),
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.24).sp))
                    if (state.applying) TravelerProgressBar()
                    if (state.failure) Text(s(Res.string.banner_crop_error), color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    FloopelButton(s(Res.string.banner_use), model::apply, Modifier.fillMaxWidth().testTag("trip-banner-crop-apply"),
                        enabled = state.previewReady && !state.applying, inset = false)
                    FloopelButton(s(Res.string.cancel), dismiss, Modifier.fillMaxWidth().testTag("trip-banner-crop-cancel"),
                        secondary = true, inset = false)
                    if (editing) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(s(Res.string.banner_crop_hint), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        IconButton({ model.transform(TripBannerCrop(quarterTurns = (state.crop.quarterTurns + 3) % 4)) },
                            Modifier.size(48.dp).testTag("trip-banner-rotate"), enabled = state.previewReady && !state.applying) {
                            Icon(FloopelIcons.RotateLeft, s(Res.string.photo_rotate))
                        }
                    }
                    if (state.owner?.destination == Destination.TRIP_FORM) Text(s(Res.string.banner_selection_save_hint),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun BannerCropPreview(image: TravelerImage, state: TripBannerCropState, model: TripBannerCropViewModel,
    editing: Boolean, setEditing: (Boolean) -> Unit) {
    BannerCropCanvas(image, state.crop, state.applying, state.failure, editing,
        Modifier.fillMaxWidth().aspectRatio(360f / 204f).clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow),
        "trip-banner", s(Res.string.banner_crop_preview), model::previewReady, model::previewFailed, model::transform,
        setEditing = setEditing)
}

/** Preview, gestures, accessibility actions and native export use the same crop coordinates. */
@Composable
internal fun BannerCropCanvas(image: TravelerImage, crop: TripBannerCrop, applying: Boolean, failure: Boolean,
    editing: Boolean, modifier: Modifier, tag: String, description: String, ready: (Boolean) -> Unit,
    failed: () -> Unit, transform: (TripBannerCrop) -> Unit, maxZoom: Float = 8f,
    setEditing: ((Boolean) -> Unit)? = null) {
    val bytes = remember(image) { image.bytes() }
    val context = LocalPlatformContext.current
    val request = remember(bytes, context) { ImageRequest.Builder(context).data(bytes).size(2048).build() }
    val painter = rememberAsyncImagePainter(request)
    val painterState by painter.state.collectAsState()
    val intrinsic = painter.intrinsicSize
    val loaded = painterState is AsyncImagePainter.State.Success && intrinsic.width.isFinite() && intrinsic.height.isFinite() && intrinsic.width > 0 && intrinsic.height > 0
    LaunchedEffect(loaded) { ready(loaded) }
    LaunchedEffect(painterState) { if (painterState is AsyncImagePainter.State.Error) failed() }
    val latest by rememberUpdatedState(crop)
    val busy by rememberUpdatedState(applying)
    fun update(zoom: Float, x: Float, y: Float) {
        if (loaded && !busy && zoom.isFinite() && x.isFinite() && y.isFinite())
            transform(clampBannerCrop(intrinsic.width, intrinsic.height, latest.copy(zoom = zoom.coerceIn(1f, maxZoom), panX = x, panY = y)))
    }
    val zoomIn = s(Res.string.photo_zoom_in); val zoomOut = s(Res.string.photo_zoom_out)
    val left = s(Res.string.photo_pan_left); val right = s(Res.string.photo_pan_right)
    val up = s(Res.string.photo_pan_up); val down = s(Res.string.photo_pan_down)
    val grid = androidx.compose.ui.graphics.Color.White.copy(alpha = .6f)
    val toggle = s(if (editing) Res.string.banner_hide_tools else Res.string.banner_show_tools)
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize().testTag(if (loaded) "$tag-crop-ready" else "$tag-crop-loading")
            .then(if (setEditing == null) Modifier else Modifier.clickable(enabled = loaded && !applying, onClickLabel = toggle) { setEditing(!editing) })
            .semantics {
                contentDescription = description
                customActions = listOf(CustomAccessibilityAction(zoomIn) { update(latest.zoom * 1.2f, latest.panX, latest.panY); loaded },
                    CustomAccessibilityAction(zoomOut) { update(latest.zoom / 1.2f, latest.panX, latest.panY); loaded },
                    CustomAccessibilityAction(left) { update(latest.zoom, latest.panX - .2f, latest.panY); loaded },
                    CustomAccessibilityAction(right) { update(latest.zoom, latest.panX + .2f, latest.panY); loaded },
                    CustomAccessibilityAction(up) { update(latest.zoom, latest.panX, latest.panY - .2f); loaded },
                    CustomAccessibilityAction(down) { update(latest.zoom, latest.panX, latest.panY + .2f); loaded })
            }.pointerInput(loaded, intrinsic) {
                if (loaded) detectTransformGestures { _, pan, zoom, _ ->
                    setEditing?.invoke(true)
                    val crop = latest
                    val exportHeight = size.width / crop.aspectRatio
                    update(crop.zoom * zoom, crop.panX + pan.x / size.width, crop.panY + pan.y / exportHeight)
                }
            }) {
            if (loaded) {
                val crop = clampBannerCrop(intrinsic.width, intrinsic.height, crop)
                val odd = crop.quarterTurns % 2 != 0
                val w = if (odd) intrinsic.height else intrinsic.width
                val h = if (odd) intrinsic.width else intrinsic.height
                // Keep pan in export coordinates. The taller preview can show the image beyond the guides.
                val exportHeight = size.width / crop.aspectRatio
                val exportScale = max(size.width / w, exportHeight / h) * crop.zoom
                val factor = if (editing) exportScale else max(exportScale, size.height / h)
                val maxPanY = ((h * factor - size.height) / 2f).coerceAtLeast(0f)
                val panY = crop.panY * exportHeight
                withTransform({
                    translate(size.width / 2 + crop.panX * size.width,
                        size.height / 2 + if (editing) panY else panY.coerceIn(-maxPanY, maxPanY))
                    rotate(crop.quarterTurns * 90f, Offset.Zero); scale(factor, factor, Offset.Zero)
                    translate(-intrinsic.width / 2, -intrinsic.height / 2)
                }) { with(painter) { draw(Size(intrinsic.width, intrinsic.height)) } }
                if (editing) {
                    val shade = androidx.compose.ui.graphics.Color.Black.copy(alpha = .55f)
                    val margin = (size.height - exportHeight) / 2f
                    drawRect(shade, Offset.Zero, Size(size.width, margin))
                    drawRect(shade, Offset(0f, size.height - margin), Size(size.width, margin))
                    if (setEditing == null) {
                        drawLine(grid, Offset(0f, margin), Offset(size.width, margin), 1.dp.toPx())
                        drawLine(grid, Offset(0f, margin + exportHeight), Offset(size.width, margin + exportHeight), 1.dp.toPx())
                    }
                    for (part in 1..2) {
                        val x = size.width * part / 3
                        val y = margin + exportHeight * part / 3
                        drawLine(grid, Offset(x, margin), Offset(x, margin + exportHeight), 1.dp.toPx())
                        drawLine(grid, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                    }
                }
            }
        }
        if (!loaded && !failure) LoadingLayout(Modifier.matchParentSize()) { phase ->
            LoadingBlock(Modifier.fillMaxSize(), phase, shape = androidx.compose.ui.graphics.RectangleShape)
        }
    }
}
