package com.floopel.feature.traveler.presentation.account

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.component.FloopelTopBar
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.presentation.trip.BannerCropCanvas
import com.floopel.feature.traveler.resources.*
import kotlinx.coroutines.*
import kotlin.math.roundToInt

@Composable
internal fun ProfileCoverFlow(state: ProfileCoverState, model: ProfileCoverViewModel, language: String,
    picker: suspend () -> TravelerImage?, windowStyle: @Composable (Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    var picking by remember { mutableStateOf(false) }
    fun choose() {
        if (picking) return
        picking = true
        scope.launch {
            try {
                val image = picker()
                ensureActive()
                if (image != null) model.select(image)
            } catch (c: CancellationException) { throw c }
            catch (_: Exception) { ensureActive(); model.selectionFailed() }
            finally { picking = false }
        }
    }
    Dialog(onDismissRequest = model::back, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false)) {
        windowStyle(false)
        Surface(Modifier.fillMaxSize().testTag("profile-cover-editor")) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                CoverToolbar(state, model)
                key(state.step) {
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(bottom = 16.dp)) {
                        when (state.step) {
                            CoverStep.MENU, CoverStep.REMOVE, CoverStep.PREVIEW -> CoverProfilePreview(state)
                            CoverStep.SELECTED -> CoverSelection(requireNotNull(state.source))
                            CoverStep.CROP -> CoverAdjust(state, model)
                            CoverStep.SAVING, CoverStep.FAILED -> CoverProgress(state)
                            CoverStep.DONE -> Unit
                        }
                        if (state.issue == CoverIssue.IMAGE && state.step != CoverStep.FAILED)
                            Text(s(Res.string.pc_invalid), Modifier.padding(20.dp).semantics { liveRegion = LiveRegionMode.Polite },
                                color = MaterialTheme.colorScheme.error)
                    }
                }
                if (state.step != CoverStep.SAVING) Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)
                    .padding(top = 8.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CoverActions(state, model, !picking, ::choose) { model.save(language) }
                }
            }
        }
    }
}

@Composable
private fun CoverToolbar(state: ProfileCoverState, model: ProfileCoverViewModel) {
    val title = when (state.step) {
        CoverStep.MENU -> Res.string.pc_title
        CoverStep.SELECTED -> Res.string.pc_gallery
        CoverStep.CROP -> Res.string.pc_adjust
        CoverStep.PREVIEW -> Res.string.pc_preview_title
        else -> if (state.removing) Res.string.pc_remove else Res.string.pc_save
    }
    val saving = state.step == CoverStep.SAVING
    FloopelTopBar(s(title), titleStyle = MaterialTheme.typography.titleMedium.copy(
        fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
        contentPadding = PaddingValues(start = if (saving) 20.dp else 12.dp, end = 20.dp),
        navigationIcon = if (saving) null else ({
            IconButton(model::back, Modifier.testTag("cover-back"), enabled = !state.working) {
                Icon(FloopelIcons.ArrowBack, s(Res.string.back))
            }
        })) {
        if (!saving && state.step !in setOf(CoverStep.MENU, CoverStep.REMOVE))
            TextButton(model::cancel, Modifier.testTag("cover-close"), enabled = !state.working) { Text(s(Res.string.cancel)) }
    }
}

@Composable
private fun CoverLabel(text: String) {
    Text(text, Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 18.dp),
        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium.copy(
            fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = .6.sp, fontWeight = FontWeight.Bold))
}

@Composable
private fun CoverProfilePreview(state: ProfileCoverState) {
    val profile = state.owner
    val preview = state.step == CoverStep.PREVIEW
    val current = profile.bannerUrl != null
    val name = (profile.firstName + " " + profile.lastName).trim()
    val colors = MaterialTheme.colorScheme
    val draft = remember(state.prepared) { state.prepared?.bytes() }
    CoverLabel(s(when {
        state.removing -> Res.string.pc_removed
        preview -> Res.string.pc_public
        current -> Res.string.pc_current
        else -> Res.string.pc_default
    }))
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val height = maxWidth / state.crop.aspectRatio
        Box(Modifier.fillMaxWidth().height(height).background(colors.primary)) {
            ProfileCoverArtwork(profile.bannerUrl.takeUnless { state.removing }, draft = draft)
            Text(s(Res.string.public_profile), Modifier.padding(20.dp), color = Color.White,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 24.sp))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = height - 30.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(78.dp).background(colors.surface, CircleShape), contentAlignment = Alignment.Center) {
                TravelerAvatar(profileInitials(name), 70.dp, profile.avatarUrl, labelStyle = MaterialTheme.typography.titleLarge)
            }
            Column(Modifier.weight(1f).padding(top = 36.dp)) {
                Text(name, style = profileCoverNameStyle())
                Text("@${profile.username}", style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp, lineHeight = 20.sp),
                    color = colors.onSurfaceVariant)
            }
        }
    }
    Column(Modifier.padding(horizontal = 20.dp).padding(top = 30.dp)) {
        Text(s(when {
            state.removing -> Res.string.pc_remove_title
            preview -> Res.string.pc_confirm
            current -> Res.string.pc_replace
            else -> Res.string.pc_pick
        }), style = MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold))
        if (!preview) Text(s(if (state.removing) Res.string.pc_remove_detail else Res.string.pc_intro),
            Modifier.padding(top = 12.dp), color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = if (state.removing) 16.sp else 15.sp,
                lineHeight = if (state.removing) 24.sp else 22.sp))
        if (!state.removing) Row(Modifier.padding(top = if (preview) 16.dp else 26.dp).fillMaxWidth()
            .background(colors.surfaceContainerLow, RoundedCornerShape(16.dp)).padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            JournalIcon("cover_world", 22.dp, colors.primary)
            Text(s(if (preview) Res.string.pc_visibility else Res.string.pc_notice), Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 21.sp))
        }
    }
}

@Composable
private fun CoverSelection(image: TravelerImage) {
    CoverLabel(s(Res.string.pc_selected))
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(horizontal = 20.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(360f / 316f).clip(RoundedCornerShape(18.dp)).background(colors.surfaceContainerLow)) {
            AsyncImage(remember(image) { image.bytes() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.align(Alignment.TopEnd).padding(12.dp).size(36.dp).background(colors.primary, CircleShape)
                .border(2.dp, colors.surface, CircleShape), contentAlignment = Alignment.Center) {
                JournalIcon("cover_check", 22.dp, colors.onPrimary)
            }
        }
        Text(s(Res.string.pc_photo), Modifier.padding(top = 20.dp), style = MaterialTheme.typography.titleLarge)
        Text(s(Res.string.pc_next), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyLarge.copy(
            fontSize = 15.sp, lineHeight = 22.sp), color = colors.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CoverAdjust(state: ProfileCoverState, model: ProfileCoverViewModel) {
    val colors = MaterialTheme.colorScheme
    CoverLabel(s(Res.string.pc_position))
    val crop = state.crop
    val enabled = state.previewReady && !state.working
    fun zoom(value: Float) = model.transform(crop.copy(zoom = value.coerceIn(1f, 3f)))
    BannerCropCanvas(requireNotNull(state.source), crop, state.working, state.issue != null, true,
        Modifier.fillMaxWidth().aspectRatio(400f / 326f).clipToBounds().background(Color(0xFF15162D)),
        "profile", s(Res.string.pc_adjust), model::ready, model::selectionFailed, model::transform, maxZoom = 3f)
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Text(s(Res.string.pc_move), Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 18.dp), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 22.sp), color = colors.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton({ zoom(crop.zoom - .1f) }, Modifier.size(48.dp).testTag("cover-minus"),
                colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = colors.primaryContainer, contentColor = colors.primary),
                enabled = enabled && crop.zoom > 1f) {
                JournalIcon("cover_minus", 22.dp, description = s(Res.string.photo_zoom_out))
            }
            val description = s(Res.string.pc_adjust)
            Slider(value = crop.zoom, onValueChange = ::zoom, modifier = Modifier.weight(1f).padding(horizontal = 10.dp)
                .semantics { contentDescription = description; stateDescription = zoomLabel(crop.zoom) },
                enabled = enabled, valueRange = 1f..3f,
                thumb = { Box(Modifier.size(20.dp).background(colors.primary, CircleShape)) },
                track = {
                    Box(Modifier.fillMaxWidth().height(4.dp).background(colors.primaryContainer, CircleShape)) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth((crop.zoom - 1f) / 2f).background(colors.primary, CircleShape))
                    }
                })
            FilledTonalIconButton({ zoom(crop.zoom + .1f) }, Modifier.size(48.dp).testTag("cover-plus"),
                colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = colors.primaryContainer, contentColor = colors.primary),
                enabled = enabled && crop.zoom < 3f) {
                JournalIcon("cover_plus", 22.dp, description = s(Res.string.photo_zoom_in))
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(zoomLabel(crop.zoom), Modifier.weight(1f), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
            TextButton({ model.transform(TripBannerCrop(aspectRatio = crop.aspectRatio)) }, enabled = enabled,
                modifier = Modifier.testTag("cover-reset")) {
                JournalIcon("cover_reset", 18.dp)
                Spacer(Modifier.width(6.dp))
                Text(s(Res.string.pc_reset))
            }
        }
        if (state.working) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

private fun zoomLabel(value: Float) = (value * 100).roundToInt().toString() + "%"
@Composable
private fun CoverProgress(state: ProfileCoverState) {
    val colors = MaterialTheme.colorScheme
    val failed = state.step == CoverStep.FAILED
    val title = when {
        failed && state.removing -> Res.string.pc_remove_failed
        failed -> Res.string.pc_failed
        state.removing -> Res.string.pc_removing
        else -> Res.string.pc_saving
    }
    val body = when (state.issue) {
        CoverIssue.NETWORK -> if (state.removing) Res.string.pc_remove_network else Res.string.pc_network
        CoverIssue.PROCESSING -> Res.string.pc_pending
        CoverIssue.UNCERTAIN -> Res.string.pc_unknown
        CoverIssue.IMAGE -> Res.string.pc_invalid
        CoverIssue.REJECTED -> Res.string.pc_rejected
        CoverIssue.CONSENT -> Res.string.pc_consent
        null -> if (!state.removing) Res.string.pc_wait else null
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 48.dp).semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().aspectRatio(360f / 164f).clip(RoundedCornerShape(18.dp))) {
            if (state.removing) ProfileCoverArtwork(null)
            else AsyncImage(remember(state.prepared) { state.prepared?.bytes() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Spacer(Modifier.height(40.dp))
        Box(Modifier.size(54.dp).background(if (failed) colors.errorContainer else colors.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center) {
            JournalIcon(if (failed) "cover_alert" else "cover_photo", 26.dp, if (failed) colors.error else colors.primary)
        }
        Text(s(title), Modifier.padding(top = 18.dp), style = MaterialTheme.typography.headlineSmall.copy(
            fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold), textAlign = TextAlign.Center)
        if (body != null) Text(s(body), Modifier.padding(top = 12.dp), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 22.sp), color = colors.onSurfaceVariant)
        if (!failed) LinearProgressIndicator(Modifier.padding(top = 42.dp).widthIn(max = 260.dp).fillMaxWidth().testTag("cover-progress"))
    }
}

@Composable
private fun CoverActions(state: ProfileCoverState, model: ProfileCoverViewModel, enabled: Boolean,
    choose: () -> Unit, submit: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val primary = Modifier.fillMaxWidth().testTag("cover-primary")
    val secondary = Modifier.fillMaxWidth().testTag("cover-secondary")
    when (state.step) {
        CoverStep.MENU -> {
            val current = state.owner.bannerUrl != null
            FloopelButton(s(if (current) Res.string.pc_change else Res.string.pc_gallery), choose,
                primary, enabled = enabled, inset = false, leadingIcon = { JournalIcon("cover_photo", 20.dp) })
            if (current) FloopelButton(s(Res.string.pc_remove), model::confirmRemoval, enabled = enabled,
                inset = false, secondary = true, colors = ButtonDefaults.buttonColors(
                    containerColor = Color.Transparent, contentColor = colors.error),
                modifier = secondary.border(1.dp, colors.outlineVariant, RoundedCornerShape(14.dp)))
            else FloopelButton(s(Res.string.cancel), model::cancel, secondary, enabled = enabled, inset = false, secondary = true)
        }
        CoverStep.REMOVE -> {
            FloopelButton(s(Res.string.pc_remove), submit, primary, inset = false,
                colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError))
            FloopelButton(s(Res.string.cancel), model::back, secondary, inset = false, secondary = true)
        }
        CoverStep.SELECTED -> FloopelButton(s(Res.string.pc_use), model::adjust, primary, inset = false)
        CoverStep.CROP -> FloopelButton(s(Res.string.pc_preview), model::preview, primary, enabled = state.previewReady && !state.working,
            inset = false, leadingIcon = { JournalIcon("cover_view", 20.dp) })
        CoverStep.PREVIEW -> {
            FloopelButton(s(Res.string.pc_save), submit, primary, inset = false)
            FloopelButton(s(Res.string.pc_again), model::back, secondary, secondary = true, inset = false)
        }
        CoverStep.FAILED -> {
            val checking = state.issue == CoverIssue.PROCESSING || state.issue == CoverIssue.UNCERTAIN
            if (state.issue != CoverIssue.CONSENT) FloopelButton(s(if (checking) Res.string.pc_check else Res.string.retry),
                submit, primary, inset = false)
            FloopelButton(s(if (state.removing) Res.string.cancel else Res.string.pc_back), model::back,
                secondary, secondary = true, inset = false)
        }
        else -> Unit
    }
}
