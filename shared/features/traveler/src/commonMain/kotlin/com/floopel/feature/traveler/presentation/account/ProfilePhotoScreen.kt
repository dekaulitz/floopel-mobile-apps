package com.floopel.feature.traveler.presentation.account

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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import com.floopel.feature.traveler.presentation.home.JournalIcon
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.*
import kotlin.time.Clock

/** Figma 04 Â· Foto profil 2280:71574 and 2280:71576. */
@Composable
internal fun ProfilePhotoScreen(state: ProfilePhotoState, model: ProfilePhotoViewModel, choose: () -> Unit,
    close: () -> Unit, profile: () -> Unit) {
    val cropping = state.stage == ProfilePhotoStage.CROP
    val background = MaterialTheme.colorScheme.surface
    val foreground = MaterialTheme.colorScheme.onSurface
    val picking = state.stage == ProfilePhotoStage.CURRENT || state.stage == ProfilePhotoStage.SELECTING
    val title = s(when (state.stage) {
        ProfilePhotoStage.CROP -> Res.string.photo_crop_title
        ProfilePhotoStage.CURRENT, ProfilePhotoStage.SELECTING -> Res.string.photo_select_title
        ProfilePhotoStage.CHECKING -> Res.string.photo_check_title
        ProfilePhotoStage.REVIEW, ProfilePhotoStage.UNCERTAIN -> Res.string.photo_review_title
        ProfilePhotoStage.FAILED -> Res.string.photo_failed_title
        else -> Res.string.photo_title
    })
    val retryAt = state.failure?.retryAtMillis ?: 0
    var retryAllowed by remember(retryAt) { mutableStateOf(retryAt <= Clock.System.now().toEpochMilliseconds()) }
    LaunchedEffect(retryAt) {
        val remaining = (retryAt - Clock.System.now().toEpochMilliseconds()).coerceAtLeast(0)
        if (remaining > 0) delay(remaining)
        retryAllowed = true
    }
    CompositionLocalProvider(LocalContentColor provides foreground) {
        Column(Modifier.fillMaxSize().background(background).testTag("profile-photo-flow")) {
            if (state.stage == ProfilePhotoStage.PROCESSING || state.stage == ProfilePhotoStage.UPLOADING) {
                JournalProgress(s(Res.string.photo_title), s(if (state.stage == ProfilePhotoStage.UPLOADING)
                    Res.string.photo_upload_heading else Res.string.photo_processing_heading), onBack = close.takeUnless { state.busy },
                    tag = "profile-photo-progress")
                return@Column
            }
            val processed = state.stage == ProfilePhotoStage.READY
            val rejected = state.stage == ProfilePhotoStage.FAILED && state.failure?.code == "PHOTO_PROCESSING_FAILED"
            if (processed || rejected) {
                JournalToolbar(s(Res.string.photo_title), close, enabled = !state.busy)
                ActionFeedback(
                    s(if (processed) Res.string.photo_ready_title else Res.string.photo_failed_heading),
                    s(if (processed) Res.string.photo_ready_body else Res.string.photo_processing_retry),
                    caution = rejected,
                ) {
                    if (processed) FloopelButton(s(Res.string.photo_open_profile), profile,
                        Modifier.fillMaxWidth().testTag("profile-photo-return"), enabled = !state.busy, inset = false)
                    else FloopelButton(s(Res.string.retry), choose,
                        Modifier.fillMaxWidth().testTag("profile-photo-choose-again"), enabled = !state.busy && retryAllowed, inset = false)
                }
                return@Column
            }
            JournalToolbar(title, close, enabled = !state.busy)
            if (cropping || picking) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (cropping) PhotoCrop(state, model, retryAllowed, choose)
                    else {
                        PhotoPickerCard(choose, state.stage == ProfilePhotoStage.CURRENT && state.profile.value != null && retryAllowed)
                        PhotoBody(s(Res.string.photo_choose_hint))
                        state.profile.value?.let { owner ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                TravelerAvatar(profileInitials("${owner.firstName} ${owner.lastName}"), 64.dp, owner.avatarUrl,
                                    Modifier.testTag("profile-photo-current-avatar"))
                                Text(s(Res.string.photo_current), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        ReadErrors(state.failure, state.profile.failure, retry = model::check)
                        TextButton(close, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !state.busy) {
                            Text(s(Res.string.photo_return))
                        }
                    }
                }
                return@Column
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight)
                    .padding(horizontal = 20.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
                    when (state.stage) {
                        ProfilePhotoStage.CHECKING -> PhotoArtwork("profile_photo_check.svg", 148f, 98.6667f)
                        ProfilePhotoStage.REVIEW, ProfilePhotoStage.UNCERTAIN, ProfilePhotoStage.FAILED -> PhotoArtwork("profile_photo_auth.svg", 176f, 117.333f)
                        else -> Unit
                    }
                    if (state.stage != ProfilePhotoStage.CHECKING) {
                        val owner = state.profile.value
                        TravelerAvatar(profileInitials(owner?.let { "${it.firstName} ${it.lastName}" }.orEmpty()), 64.dp, owner?.avatarUrl,
                            Modifier.testTag("profile-photo-current-avatar"))
                        Text(s(Res.string.photo_current), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    when (state.stage) {
                        ProfilePhotoStage.CHECKING -> { PhotoHeading(s(Res.string.photo_check_title)); PhotoBody(s(Res.string.photo_check_body)) }
                        ProfilePhotoStage.REVIEW, ProfilePhotoStage.UNCERTAIN -> {
                            PhotoHeading(s(Res.string.photo_not_ready)); PhotoBody(s(Res.string.photo_old_kept))
                            PhotoBody(s(if (state.stage == ProfilePhotoStage.UNCERTAIN) Res.string.unknown_outcome else Res.string.photo_review_body))
                            FloopelButton(s(Res.string.photo_check), model::check, Modifier.fillMaxWidth().testTag("profile-photo-check"), secondary = true, enabled = retryAllowed)
                            if (state.stage == ProfilePhotoStage.UNCERTAIN) FloopelButton(s(Res.string.photo_choose_again), choose,
                                Modifier.fillMaxWidth(), secondary = true, enabled = retryAllowed)
                        }
                        ProfilePhotoStage.FAILED -> {
                            PhotoHeading(s(Res.string.photo_failed_heading)); PhotoBody(s(Res.string.photo_old_kept))
                            Text(photoError(state.failure), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                            FloopelButton(s(Res.string.photo_choose_again), choose, Modifier.fillMaxWidth().testTag("profile-photo-choose-again"),
                                enabled = retryAllowed, inset = false)
                        }
                        else -> Unit
                    }
                    if (state.stage != ProfilePhotoStage.FAILED) {
                        val hasCheckButton = state.stage == ProfilePhotoStage.REVIEW || state.stage == ProfilePhotoStage.UNCERTAIN
                        ReadErrors(state.failure, state.profile.failure, retry = if (hasCheckButton) null else model::check)
                    }
                }
            }
        }
    }
}

@Composable
private fun PhotoPickerCard(choose: () -> Unit, enabled: Boolean) {
    val shape = RoundedCornerShape(18.dp)
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().heightIn(min = 166.dp).clip(shape).background(colors.primaryContainer)
        .drawBehind {
            drawRoundRect(colors.primary, cornerRadius = CornerRadius(18.dp.toPx()),
                style = Stroke(width = 2.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))))
        }
        .testTag("profile-photo-choose").clickable(enabled = enabled, role = Role.Button, onClick = choose)
        .padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(52.dp).background(colors.surface, CircleShape), contentAlignment = Alignment.Center) {
            JournalIcon("photo_attach", 28.dp, colors.primary)
            Box(Modifier.align(Alignment.BottomEnd).size(22.dp).background(colors.primary, CircleShape)
                .border(2.dp, colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                JournalIcon("photo_plus", 14.dp, colors.onPrimary)
            }
        }
        Spacer(Modifier.height(13.dp))
        Text(s(Res.string.photo_choose), color = colors.primary, fontSize = 17.sp, lineHeight = 23.sp,
            fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(s(Res.string.photo_limits, ProfilePhotoPolicy.MaxBytes / (1024 * 1024)),
            fontSize = 14.sp, lineHeight = 19.sp, color = colors.onSurfaceVariant,
            fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    }
}

@Composable private fun PhotoHeading(text: String) = Text(text, style = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp, lineHeight = 32.4.sp, fontWeight = FontWeight.Bold))
@Composable private fun PhotoBody(text: String) = Text(text, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 17.55.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
@Composable private fun PhotoArtwork(file: String, width: Float, height: Float) {
    var ready by remember(file) { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        AsyncImage(Res.getUri("files/$file"), null, Modifier.size(width.dp, height.dp)
            .testTag(if (ready) "profile-photo-artwork-ready" else "profile-photo-artwork-loading"),
            contentScale = ContentScale.Fit, onSuccess = { ready = true })
    }
}

@Composable private fun photoError(failure: ReadFailure?): String {
    if (failure?.code == "PHOTO_SOURCE_TOO_LARGE") return s(Res.string.photo_source_large, ProfilePhotoPolicy.MaxSourceMiB)
    return s(when {
    failure?.code == "PHOTO_RESOURCE_LIMITED" -> Res.string.photo_resource_limited
    failure?.code == "PHOTO_SELECTION_INVALID" -> Res.string.photo_invalid
    failure?.code == "PHOTO_SELECTION_UNAVAILABLE" -> Res.string.image_unavailable
    failure?.code == ProfilePhotoCodes.ChangeLimited -> Res.string.photo_change_limited
    failure?.status == 413 -> Res.string.photo_too_large
    failure?.status == 422 -> Res.string.photo_processing_failed
    failure?.status == 429 -> Res.string.photo_throttled
    failure?.status == 401 -> Res.string.error_session
    failure?.status == 403 || failure?.status == 404 -> Res.string.error_unavailable
    failure?.status == 502 -> Res.string.error_contract
    else -> Res.string.photo_failed_body
    })
}

@Composable
private fun PhotoCropLoading(frame: Modifier) {
    LoadingLayout(frame.testTag("profile-photo-crop-loading")) { phase ->
        LoadingBlock(Modifier.fillMaxSize(), phase, shape = CircleShape)
    }
}

@Composable
private fun ColumnScope.PhotoCrop(state: ProfilePhotoState, model: ProfilePhotoViewModel, retryAllowed: Boolean, choose: () -> Unit) {
    val source = state.source ?: return
    val frame = Modifier.align(Alignment.CenterHorizontally).widthIn(max = 280.dp).fillMaxWidth().aspectRatio(1f).clip(CircleShape)
    val bytes by produceState<ByteArray?>(null, source) {
        try { value = withContext(Dispatchers.Default) { source.bytes } }
        catch (_: OutOfMemoryError) { model.previewUnavailable(true) }
    }
    val content = bytes
    if (content == null) {
        PhotoCropLoading(frame)
        return
    }
    val context = LocalPlatformContext.current
    val request = remember(content, context) { ImageRequest.Builder(context).data(content).size(2048).build() }
    val painter = rememberAsyncImagePainter(request)
    val painterState by painter.state.collectAsState()
    LaunchedEffect(painterState) { if (painterState is AsyncImagePainter.State.Error) model.previewUnavailable() }
    val intrinsic = painter.intrinsicSize
    val loaded = painterState is AsyncImagePainter.State.Success && intrinsic.width.isFinite() && intrinsic.height.isFinite() && intrinsic.width > 0 && intrinsic.height > 0
    fun transform(current: ProfilePhotoCrop, zoom: Float, x: Float, y: Float): ProfilePhotoCrop {
        val rotated = current.quarterTurns % 2 != 0
        val w = if (rotated) intrinsic.height else intrinsic.width
        val h = if (rotated) intrinsic.width else intrinsic.height
        val z = zoom.coerceIn(1f, 8f)
        val side = min(w, h) / z
        val maxX = ((w / side - 1f) / 2f).coerceAtLeast(0f)
        val maxY = ((h / side - 1f) / 2f).coerceAtLeast(0f)
        return current.copy(zoom = z, panX = x.coerceIn(-maxX, maxX), panY = y.coerceIn(-maxY, maxY))
    }
    val zoomIn = s(Res.string.photo_zoom_in); val zoomOut = s(Res.string.photo_zoom_out)
    val panLeft = s(Res.string.photo_pan_left); val panRight = s(Res.string.photo_pan_right)
    val panUp = s(Res.string.photo_pan_up); val panDown = s(Res.string.photo_pan_down)
    val cropDescription = s(Res.string.photo_preview)
    val rotateLabel = s(Res.string.photo_rotate)
    val uploadHint = s(Res.string.photo_crop_upload_hint)
    var toolsVisible by remember(source) { mutableStateOf(false) }
    fun rotatePhoto() {
        model.transform(ProfilePhotoCrop(quarterTurns = (model.state.value.crop.quarterTurns + 3) % 4))
    }
    if (!loaded) PhotoCropLoading(frame)
    else Canvas(frame.background(MaterialTheme.colorScheme.onSurfaceVariant)
        .testTag("profile-photo-crop-ready")
        .clickable(enabled = loaded, role = Role.Button, onClickLabel = s(
            if (toolsVisible) Res.string.photo_tools_hide else Res.string.photo_tools_show
        )) { toolsVisible = !toolsVisible }
        .semantics {
            contentDescription = cropDescription
            customActions = listOf(
                CustomAccessibilityAction(rotateLabel) { if (loaded) rotatePhoto(); loaded },
                CustomAccessibilityAction(zoomIn) { if (loaded) model.transform(transform(state.crop, state.crop.zoom * 1.2f, state.crop.panX, state.crop.panY)); loaded },
                CustomAccessibilityAction(zoomOut) { if (loaded) model.transform(transform(state.crop, state.crop.zoom / 1.2f, state.crop.panX, state.crop.panY)); loaded },
                CustomAccessibilityAction(panLeft) { if (loaded) model.transform(transform(state.crop, state.crop.zoom, state.crop.panX - .1f, state.crop.panY)); loaded },
                CustomAccessibilityAction(panRight) { if (loaded) model.transform(transform(state.crop, state.crop.zoom, state.crop.panX + .1f, state.crop.panY)); loaded },
                CustomAccessibilityAction(panUp) { if (loaded) model.transform(transform(state.crop, state.crop.zoom, state.crop.panX, state.crop.panY - .1f)); loaded },
                CustomAccessibilityAction(panDown) { if (loaded) model.transform(transform(state.crop, state.crop.zoom, state.crop.panX, state.crop.panY + .1f)); loaded })
        }.pointerInput(loaded, intrinsic) {
            if (loaded) detectTransformGestures { _, pan, zoom, _ ->
                val current = model.state.value.crop
                model.transform(transform(current, current.zoom * zoom, current.panX + pan.x / size.width, current.panY + pan.y / size.height))
            }
        }) {
        if (loaded) {
            val odd = state.crop.quarterTurns % 2 != 0
            val rotatedW = if (odd) intrinsic.height else intrinsic.width
            val rotatedH = if (odd) intrinsic.width else intrinsic.height
            val scale = max(size.width / rotatedW, size.height / rotatedH) * state.crop.zoom
            withTransform({
                translate(size.width / 2 + state.crop.panX * size.width, size.height / 2 + state.crop.panY * size.height)
                rotate(state.crop.quarterTurns * 90f, Offset.Zero); scale(scale, scale, Offset.Zero)
                translate(-intrinsic.width / 2, -intrinsic.height / 2)
            }) { with(painter) { draw(Size(intrinsic.width, intrinsic.height)) } }
        }
    }
    Text(s(Res.string.photo_crop_hint), style = MaterialTheme.typography.bodyLarge.copy(
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)),
        fontSize = 16.sp, lineHeight = 22.sp,
        letterSpacing = (-0.24).sp)
    if (toolsVisible) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(::rotatePhoto, Modifier.size(48.dp).testTag("profile-photo-rotate"), enabled = loaded) {
                Icon(FloopelIcons.RotateLeft, rotateLabel)
            }
            Text(uploadHint, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    FloopelButton(s(Res.string.photo_crop_done), model::finishCrop, Modifier.fillMaxWidth().testTag("profile-photo-crop-done")
        .semantics { onClick(label = uploadHint, action = null) },
        enabled = loaded && retryAllowed, inset = false)
    FloopelButton(s(Res.string.photo_reselect), choose, Modifier.fillMaxWidth().testTag("profile-photo-reselect"),
        secondary = true, enabled = retryAllowed, inset = false)
    state.failure?.let {
        ErrorPanel(it, model::finishCrop)
    }
}
