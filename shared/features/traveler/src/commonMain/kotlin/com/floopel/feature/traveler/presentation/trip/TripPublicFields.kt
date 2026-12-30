package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.icons.FloopelIcons
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.component.FloopelFormTextField
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

/** Keep only explicit edits while navigating to calendar or review. Null and false have different wire meanings. */
internal class PublicTripInputs(
    private val initial: TripPublicInfo,
    private val areaEdit: MutableState<String?>,
    private val activityEdit: MutableState<String?>,
    private val soloEdit: MutableState<Int?>,
    private val expandedState: MutableState<Boolean>,
) {
    var expanded by expandedState
    var area: String
        get() = areaEdit.value ?: initial.meetingArea.orEmpty()
        set(value) { areaEdit.value = value }
    var activity: String
        get() = activityEdit.value ?: initial.activityLabel.orEmpty()
        set(value) { activityEdit.value = value }
    var solo: Boolean?
        get() = when (soloEdit.value) { 0 -> null; 1 -> true; 2 -> false; else -> initial.soloFriendly }
        set(value) { soloEdit.value = when (value) { null -> 0; true -> 1; false -> 2 } }
    val changes get() = TripPublicInfo(area.trim().ifBlank { null }, activity.trim().ifBlank { null }, solo).changesFrom(initial)
}

@Composable
internal fun rememberPublicTripInputs(initial: TripPublicInfo = TripPublicInfo()): PublicTripInputs =
    PublicTripInputs(initial, rememberSaveable { mutableStateOf(null) }, rememberSaveable { mutableStateOf(null) },
        rememberSaveable { mutableStateOf(null) }, rememberSaveable { mutableStateOf(false) })

@Composable
private fun publicChoice(value: Boolean?) = s(when (value) {
    true -> Res.string.market_public_yes
    false -> Res.string.market_public_no
    null -> Res.string.market_public_unset
})

@Composable
internal fun PublicTripFields(inputs: PublicTripInputs, enabled: Boolean) {
    val titleStyle = MaterialTheme.typography.titleMedium.copy(
        fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp, letterSpacing = (-0.27).sp,
    )
    val expanded = inputs.expanded || !inputs.changes.valid
    Column(Modifier.fillMaxWidth().testTag("public-trip-fields"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(
                enabled = enabled && inputs.changes.valid, role = Role.Button,
                onClickLabel = s(if (expanded) Res.string.market_public_collapse else Res.string.market_public_expand),
            ) { inputs.expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(s(Res.string.market_public_header), Modifier.weight(1f), style = titleStyle)
            Icon(FloopelIcons.ChevronRight, null, Modifier.padding(end = 4.dp).size(20.dp)
                .rotate(if (expanded) -90f else 90f), tint = MaterialTheme.colorScheme.primary)
        }
        if (expanded) {
            Text(s(Res.string.market_public_optional), Modifier.heightIn(min = 38.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                fontSize = 14.sp, lineHeight = 19.sp, letterSpacing = (-0.14).sp)
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                PublicTripText(inputs.area, { inputs.area = it }, s(Res.string.market_public_area),
                    s(Res.string.market_public_area_hint), 120, "meeting-area", enabled)
                PublicTripText(inputs.activity, { inputs.activity = it }, s(Res.string.market_public_activity),
                    s(Res.string.market_public_activity_hint), 64, "activity-label", enabled)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(s(Res.string.market_public_solo_choice), Modifier.heightIn(min = 24.dp).semantics { heading() }, style = titleStyle)
            SoloChoices(inputs, enabled)
        }
    }
}

@Composable
private fun SoloChoices(inputs: PublicTripInputs, enabled: Boolean) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(19.dp)
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(null, true, false).forEach { choice ->
            val selected = inputs.solo == choice
            Surface(
                modifier = Modifier.weight(if (choice == null) 160f else 92f).fillMaxHeight()
                    .heightIn(min = 48.dp).clip(shape).testTag("solo-friendly-$choice")
                    .selectable(selected, enabled, Role.RadioButton) { inputs.solo = choice },
                shape = shape,
                color = if (selected) colors.primary else colors.surfaceContainerLowest,
                contentColor = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                border = if (selected) null else BorderStroke(1.dp, colors.outlineVariant),
            ) {
                Box(Modifier.padding(horizontal = 4.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                    Text(publicChoice(choice), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 19.sp, letterSpacing = (-0.14).sp)
                }
            }
        }
    }
}

@Composable
private fun PublicTripText(value: String, update: (String) -> Unit, label: String, hint: String,
    max: Int, tag: String, enabled: Boolean) {
    val invalid = visibleCharacterCount(value) > max || value.trim().any { it.isISOControl() }
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, Modifier.heightIn(min = 24.dp), style = MaterialTheme.typography.titleMedium, fontSize = 18.sp, lineHeight = 24.sp,
            fontWeight = FontWeight.Bold, letterSpacing = (-0.27).sp)
        FloopelFormTextField(value, update,
            Modifier.fillMaxWidth().heightIn(min = 52.dp).semantics { contentDescription = label }.testTag(tag),
            enabled = enabled, singleLine = true, shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = colors.surfaceContainerLowest,
                unfocusedContainerColor = colors.surfaceContainerLowest, unfocusedBorderColor = colors.outlineVariant,
            ),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            placeholder = { Text(hint, style = MaterialTheme.typography.bodyLarge, color = colors.onSurface) },
            trailingIcon = { TripEditIcon(colors.primary) },
            isError = invalid, supportingText = if (!invalid) null else {
                { Text(s(Res.string.market_public_invalid, max)) }
            })
    }
}

@Composable
internal fun PublicInfoReview(changes: TripPublicChanges) {
    if (changes.empty) return
    Column(Modifier.fillMaxWidth().testTag("trip-public-info-review"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(s(Res.string.market_public_info), style = MaterialTheme.typography.titleSmall)
        Body(publicInfoText(changes))
    }
}

@Composable
internal fun publicInfoText(changes: TripPublicChanges): String {
    val clear = s(Res.string.market_public_clear)
    return listOfNotNull(
        changes.meetingArea?.let { s(Res.string.market_public_area) + " · " + (it.value ?: clear) },
        changes.activityLabel?.let { s(Res.string.market_public_activity) + " · " + (it.value ?: clear) },
        changes.soloFriendly?.let { s(Res.string.market_public_solo_choice) + " " + publicChoice(it.value) },
    ).joinToString("\n")
}
