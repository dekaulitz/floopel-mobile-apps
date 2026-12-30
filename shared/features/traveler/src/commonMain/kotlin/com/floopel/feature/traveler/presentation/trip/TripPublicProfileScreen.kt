package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.theme.FloopelSpace
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.feature.traveler.presentation.StatusSummary
import com.floopel.feature.traveler.presentation.ActionResultContent
import com.floopel.feature.traveler.presentation.TravelerState
import com.floopel.feature.traveler.presentation.TravelerViewModel
import com.floopel.feature.traveler.presentation.TripPublicProfilePhase
import com.floopel.feature.traveler.presentation.s
import com.floopel.feature.traveler.resources.*

/** Figma 525:8565–8811. A profile update and confirmation of the Trip are separate actions. */
@Composable
internal fun TripPublicProfileScreen(state: TravelerState, model: TravelerViewModel, tripName: String, schedule: String) {
    val current = state.tripPublicProfilePhase ?: return
    val phase = when {
        state.busy -> TripPublicProfilePhase.UPDATING
        current == TripPublicProfilePhase.CONFIRM && state.writeFailure != null -> TripPublicProfilePhase.FAILED
        else -> current
    }
    val (title, body, primary) = when (phase) {
        TripPublicProfilePhase.REQUIRED -> Triple(Res.string.trip_profile_required, Res.string.trip_profile_required_body, Res.string.trip_profile_setup)
        TripPublicProfilePhase.CONFIRM -> Triple(Res.string.trip_profile_confirm, Res.string.trip_profile_confirm_body, Res.string.trip_profile_make_public)
        TripPublicProfilePhase.UPDATING -> Triple(Res.string.trip_profile_updating, Res.string.trip_profile_updating_body, Res.string.trip_profile_check)
        TripPublicProfilePhase.SUCCESS -> Triple(Res.string.trip_profile_success, Res.string.trip_profile_success_body, Res.string.trip_profile_return)
        TripPublicProfilePhase.FAILED -> Triple(Res.string.trip_profile_failed, Res.string.trip_profile_failed_body, Res.string.retry)
        TripPublicProfilePhase.UNKNOWN -> Triple(Res.string.trip_profile_unknown, Res.string.trip_profile_unknown_body, Res.string.trip_profile_check)
        TripPublicProfilePhase.CHECKING -> Triple(Res.string.trip_profile_checking, Res.string.trip_profile_checking_body, Res.string.trip_profile_wait)
    }
    val onPrimary: () -> Unit = {
        when (phase) {
            TripPublicProfilePhase.REQUIRED -> model.confirmTripPublicProfile()
            TripPublicProfilePhase.CONFIRM, TripPublicProfilePhase.FAILED -> model.makeTripProfilePublic()
            TripPublicProfilePhase.SUCCESS -> model.back()
            TripPublicProfilePhase.UPDATING, TripPublicProfilePhase.UNKNOWN -> model.checkTripPublicProfile()
            TripPublicProfilePhase.CHECKING -> Unit
        }
    }
    val checking = phase == TripPublicProfilePhase.CHECKING
    Column(Modifier.fillMaxSize().testTag("trip-public-profile")) {
        if (phase == TripPublicProfilePhase.REQUIRED) {
            StatusSummary(s(title), s(body), s(Res.string.trip_profile_change_hint)) {
                FloopelButton(s(primary), onPrimary, Modifier.fillMaxWidth().testTag("action-result-primary"), inset = false)
                FloopelButton(s(Res.string.trip_profile_back_draft), model::back,
                    Modifier.fillMaxWidth().testTag("trip-profile-back"), secondary = true, inset = false)
            }
            return@Column
        }
        Column(Modifier.fillMaxWidth().padding(start = FloopelSpace.gutter, end = FloopelSpace.gutter, top = FloopelSpace.gutter),
            verticalArrangement = Arrangement.spacedBy(FloopelSpace.medium)) {
            Text(tripName, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
            Text(schedule, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            ActionResultContent(s(title), s(body), "trip_public_profile.svg", s(primary), onPrimary,
                enabled = !checking, artworkWidth = 168, artworkHeight = 112f, textAlign = TextAlign.Center, spacing = 12.dp,
                primaryColors = if (checking) ButtonDefaults.buttonColors(
                    disabledContainerColor = MaterialTheme.colorScheme.primary,
                    disabledContentColor = MaterialTheme.colorScheme.onPrimary,
                ) else null)
        }
    }
}
