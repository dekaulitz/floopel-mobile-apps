package com.floopel.feature.traveler.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.component.FloopelAvatar
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.component.FloopelCompactButton
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.resources.*
import org.jetbrains.compose.resources.StringResource

internal typealias TravelerImageSelection = ((TravelerImage) -> Unit) -> Unit

internal fun profileInitials(name: String): String =
    name.trim().removePrefix("@").split(Regex("\\s+")).filter(String::isNotEmpty).take(2).joinToString("") { it.take(1) }

/** Shares the Traveler photo fallback while keeping image loading out of the design system. */
@Composable
internal fun TravelerAvatar(
    initials: String,
    size: Dp,
    avatarUrl: String?,
    modifier: Modifier = Modifier,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    labelStyle: TextStyle = MaterialTheme.typography.titleSmall,
) {
    FloopelAvatar(
        initials = initials,
        size = size,
        modifier = modifier,
        image = avatarUrl?.takeIf(String::isNotBlank)?.let { url ->
            { Media(url, Modifier.fillMaxSize(), placeholderIcon = FloopelIcons.PersonOutline) }
        },
        contentColor = contentColor,
        labelStyle = labelStyle,
    )
}

internal val TravelerState.canChooseCover: Boolean get() =
    !busy && !media.loading && media.value !in setOf(CoverProcessing.UPLOADED, CoverProcessing.PROCESSING) &&
        (route.destination != Destination.PUBLICATION || (!unknownOutcome && !pendingPublication.loading &&
            pendingPublication.failure == null && pendingPublication.value == null && distribution.value?.id == route.id &&
            !distribution.loading && distribution.failure == null))

@Composable
internal fun ImageEditor(state: TravelerState, select: TravelerImageSelection?, retry: () -> Unit,
    chooseLabel: StringResource = Res.string.choose_image,
    compact: Boolean = false,
    editingItinerary: Boolean = false,
    upload: (TravelerImage) -> Unit) {
    var replacing by rememberSaveable(state.route.id) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(if (editingItinerary) 20.dp else 8.dp)) {
        val showReady = !compact && (!editingItinerary || replacing)
        state.media.value?.takeIf { showReady || it != CoverProcessing.READY }?.let { status ->
            Text(s(when (status) {
                CoverProcessing.UPLOADED, CoverProcessing.PROCESSING -> Res.string.image_processing
                CoverProcessing.READY -> Res.string.image_ready
                CoverProcessing.FAILED, CoverProcessing.REUPLOAD_REQUIRED -> Res.string.image_failed
            }))
        }
        if (state.mediaPartial) InfoCard(s(Res.string.trip_banner_partial))
        state.media.failure?.let { ErrorPanel(it, retry) }
        if (state.media.loading && state.media.value == null) LoadingTextBlock(1)
        if (select != null) {
            val modifier = Modifier.fillMaxWidth().testTag("choose-cover")
            if (compact) FloopelCompactButton(s(chooseLabel), { select(upload) }, modifier,
                secondary = true, enabled = state.canChooseCover)
            else FloopelButton(s(chooseLabel), { select { image ->
                replacing = true
                upload(image)
            } }, modifier, secondary = true, inset = !editingItinerary,
                outlineColor = MaterialTheme.colorScheme.primaryContainer, enabled = state.canChooseCover)
        }
        if (state.media.value in setOf(CoverProcessing.UPLOADED, CoverProcessing.PROCESSING))
            FloopelButton(s(Res.string.check_image), retry, secondary = true, enabled = !state.busy && !state.media.loading)
        if (!compact) Text(s(Res.string.image_requirements))
    }
}
