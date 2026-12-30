package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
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
    Column(Modifier.fillMaxWidth().testTag("public-trip-fields"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ActionRow(s(Res.string.market_public_info), onClick = { inputs.expanded = !inputs.expanded }, enabled = enabled)
        if (inputs.expanded || !inputs.changes.valid) {
            Body(s(Res.string.market_public_optional))
            PublicTripText(inputs.area, { inputs.area = it }, s(Res.string.market_public_area), 120, "meeting-area", enabled)
            PublicTripText(inputs.activity, { inputs.activity = it }, s(Res.string.market_public_activity), 64, "activity-label", enabled)
            Text(s(Res.string.market_public_solo_choice), style = MaterialTheme.typography.titleSmall)
            FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(null, true, false).forEach { choice ->
                    val selected = inputs.solo == choice
                    Row(Modifier.heightIn(min = 48.dp).testTag("solo-friendly-$choice")
                        .selectable(selected, enabled, Role.RadioButton) { inputs.solo = choice }.padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RadioButton(selected, null, enabled = enabled)
                        Text(publicChoice(choice))
                    }
                }
            }
        }
    }
}

@Composable
private fun PublicTripText(value: String, update: (String) -> Unit, label: String, max: Int, tag: String, enabled: Boolean) {
    val invalid = visibleCharacterCount(value) > max || value.trim().any { it.isISOControl() }
    FloopelFormTextField(value, update, Modifier.fillMaxWidth().testTag(tag), enabled = enabled, singleLine = true,
        insetLabel = label, isError = invalid, supportingText = if (!invalid) null else {
            { Text(s(Res.string.market_public_invalid, max)) }
        })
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
