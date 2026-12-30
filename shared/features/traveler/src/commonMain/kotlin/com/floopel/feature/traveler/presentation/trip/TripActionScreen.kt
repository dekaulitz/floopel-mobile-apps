package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.feature.traveler.domain.model.TripCallerRole
import com.floopel.feature.traveler.domain.model.OpenTripSchedule
import com.floopel.feature.traveler.domain.model.TripVisibility
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

/** Confirmations and receipts keep cancellation and membership changes separate from uncertain writes. */
@Composable
internal fun TripActionScreen(state: TravelerState, model: TravelerViewModel) {
    val action = state.tripAction ?: return
    state.leftInvitedTrip?.let { trip ->
        StatusSummary(trip.name, s(Res.string.invite_not_member)) {
            FloopelButton(s(Res.string.invite_others), model::closeTripAction,
                Modifier.fillMaxWidth().testTag("invitation-others"), enabled = !state.busy, inset = false)
        }
        return
    }
    val confirmed = action.phase == TripActionPhase.SUCCESS
    val denied = action.phase == TripActionPhase.DENIED
    if (action.registrationOnly && action.kind == TripActionKind.EDIT) {
        val trip = state.trip.value?.takeIf { it.id == state.route.id } ?: return
        val months = travelerMonths()
        val period = trip.capabilities
        val opening = (if (confirmed) period?.registrationOpensAt?.toString() else action.draft?.registrationOpensAt).orEmpty()
        val closing = (if (confirmed) period?.registrationClosesAt?.toString() else action.draft?.registrationClosesAt).orEmpty()
        val range = tripRegistrationRange(opening, closing, trip.timezone, months)
        val canEdit = trip.role == TripCallerRole.ORGANIZER && period?.canEditRegistration == true &&
            !state.busy && !state.unknownOutcome && !state.trip.loading && state.trip.failure == null &&
            !state.tripMutationRecovery.required
        val info = listOfNotNull(range.takeIf(String::isNotBlank),
            if (confirmed && period?.canEditRegistration == true) s(Res.string.journal_period_waiting) else null)
        StatusSummary(trip.name, tripCatalogDate(trip.startsOn, trip.endsOn, months), info.joinToString("\n")) {
            if (!confirmed || canEdit) FloopelButton(s(if (confirmed) Res.string.journal_period_edit else Res.string.journal_period_save),
                if (confirmed) model::editRegistration else model::confirmTripAction,
                Modifier.fillMaxWidth().testTag("action-result-primary"), enabled = canEdit && range.isNotBlank(), inset = false)
            FloopelButton(s(if (confirmed) Res.string.journal_period_list else Res.string.back), model::closeTripAction,
                Modifier.fillMaxWidth().testTag("action-result-secondary"), enabled = !state.busy, inset = false, secondary = true)
        }
        return
    }
    val title = when {
        denied -> s(Res.string.trip_complete_unavailable)
        action.kind == TripActionKind.EDIT -> s(if (confirmed) Res.string.trip_edit_saved else Res.string.trip_edit_confirm)
        action.kind == TripActionKind.TRANSFER -> s(
            if (confirmed) Res.string.trip_transfer_done else Res.string.trip_transfer_confirm, action.memberLabel)
        action.kind == TripActionKind.CANCEL -> s(if (confirmed) Res.string.trip_cancel_done else Res.string.trip_cancel_confirm)
        action.kind == TripActionKind.COMPLETE -> s(if (confirmed) Res.string.trip_complete_done else Res.string.trip_complete_confirm)
        else -> s(if (confirmed) Res.string.trip_leave_done else Res.string.trip_leave_confirm)
    }
    val body = when {
        denied -> s(Res.string.trip_complete_unavailable_body)
        action.kind == TripActionKind.EDIT -> s(if (state.unknownOutcome && state.mediaPartial) Res.string.trip_edit_banner_unknown
            else if (state.mediaPartial) Res.string.trip_edit_banner_partial else Res.string.trip_edit_confirm_body)
        action.kind == TripActionKind.TRANSFER -> s(Res.string.trip_transfer_body)
        action.kind == TripActionKind.CANCEL -> s(Res.string.trip_cancel_body, state.trip.value?.name.orEmpty())
        action.kind == TripActionKind.COMPLETE && !state.trip.loading && state.trip.failure == null &&
            state.trip.value?.takeIf { it.id == state.route.id && it.role == TripCallerRole.ORGANIZER }
                ?.capabilities?.schedule == OpenTripSchedule.ENDED -> s(Res.string.trip_complete_ended)
        action.kind == TripActionKind.COMPLETE -> s(Res.string.trip_complete_body, state.trip.value?.name.orEmpty())
        else -> s(Res.string.trip_leave_body, state.trip.value?.name.orEmpty())
    }
    val primary = when {
        denied -> Res.string.trip_yours
        confirmed -> Res.string.trip_action_continue
        action.kind == TripActionKind.TRANSFER -> Res.string.review_transfer
        action.kind == TripActionKind.COMPLETE -> Res.string.trip_complete
        action.kind == TripActionKind.CANCEL -> Res.string.trip_cancel
        action.kind == TripActionKind.LEAVE -> Res.string.trip_leave
        else -> Res.string.save_changes
    }
    val enabled = !state.busy && !state.tripMutationRecovery.required && !state.unknownOutcome
    if (state.confirmingOpenCancellation) {
        val trip = requireNotNull(state.trip.value)
        StatusSummary(s(Res.string.trip_cancel_named, trip.name), s(Res.string.trip_cancel_registration),
            headingModifier = Modifier.testTag("action-result-heading")) {
            FloopelButton(s(Res.string.trip_cancel_yes), model::confirmTripAction,
                Modifier.fillMaxWidth().testTag("action-result-primary"), enabled = enabled, inset = false)
            FloopelButton(s(Res.string.trip_keep), model::closeTripAction,
                Modifier.fillMaxWidth().testTag("action-result-secondary"), enabled = !state.busy, secondary = true, inset = false)
        }
    } else if (action.kind == TripActionKind.LEAVE && !confirmed && !denied) {
        val trip = state.trip.value?.takeIf {
            it.id == state.route.id && state.trip.failure == null && it.role == TripCallerRole.PARTICIPANT
        }
        val visibility = trip?.capabilities?.visibility
        val privateTrip = visibility == TripVisibility.PRIVATE
        val approved = action.fromApprovedApplication && trip != null && !privateTrip
        val prompt = when {
            privateTrip || approved -> s(Res.string.trip_end_membership)
            trip != null && visibility == TripVisibility.PUBLIC && trip.name.isNotBlank() -> s(Res.string.trip_leave_named, trip.name)
            else -> title
        }
        val access = when {
            approved -> Res.string.trip_approved_access_ends
            privateTrip -> Res.string.trip_private_access_ends
            else -> Res.string.trip_access_ends
        }
        StatusSummary(prompt, s(access)) {
            FloopelButton(s(if (privateTrip) Res.string.trip_leave_yes else Res.string.trip_confirm_leave),
                model::confirmTripAction, Modifier.fillMaxWidth().testTag("action-result-primary"), inset = false,
                enabled = enabled && trip != null && !state.trip.loading)
            FloopelButton(s(if (approved) Res.string.trip_keep_membership else Res.string.cancel),
                model::closeTripAction, Modifier.fillMaxWidth().testTag("action-result-secondary"),
                secondary = true, enabled = !state.busy, inset = false)
        }
    } else if (action.kind == TripActionKind.EDIT || denied) {
        val artwork = when {
            denied -> "trip_clock.svg"
            confirmed -> "trip_check.svg"
            else -> "trip_confirm.svg"
        }
        val changes = action.draft?.publicChanges?.takeIf { !confirmed && !denied && !it.empty }
        ActionResultContent(title, if (changes == null) body else body + "\n\n" + publicInfoText(changes), artwork, s(primary),
            if (confirmed || denied) model::closeTripAction else model::confirmTripAction,
            secondary = if (!confirmed && !denied) s(Res.string.back) else null, onSecondary = model::closeTripAction,
            enabled = enabled, artworkWidth = 192, artworkHeight = 128f)
    } else if (!confirmed) {
        val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(title, Modifier.testTag("action-result-heading").semantics { heading() },
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 24.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, lineHeightStyle = lines))
            Text(body, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp,
                fontWeight = FontWeight.Normal, letterSpacing = (-0.24).sp, lineHeightStyle = lines))
            val label = if (action.kind == TripActionKind.TRANSFER) s(primary, action.memberLabel) else s(primary)
            FloopelButton(label, model::confirmTripAction, Modifier.fillMaxWidth().testTag("action-result-primary"),
                enabled = enabled, inset = false)
            FloopelButton(s(Res.string.back), model::closeTripAction, Modifier.fillMaxWidth().testTag("action-result-secondary"),
                secondary = true, enabled = !state.busy, inset = false)
        }
    } else {
        val trip = state.trip.value?.takeIf { it.id == state.route.id && state.trip.failure == null }
        val summary = trip?.let {
            val dates = tripCatalogDate(it.startsOn, it.endsOn, travelerMonths())
            listOf(it.name, dates).filter(String::isNotBlank).joinToString(" · ")
        } ?: s(Res.string.trip_yours)
        ActionFeedback(title, summary, caution = false) {
            FloopelButton(s(Res.string.journal_to_profile), model::tripReceiptToProfile,
                Modifier.fillMaxWidth().testTag("action-result-primary"), enabled = enabled, inset = false)
            if (action.kind == TripActionKind.TRANSFER && !state.trip.loading && trip?.role == TripCallerRole.PARTICIPANT) {
                FloopelButton(s(Res.string.journal_view_as_member), model::closeTripAction,
                    Modifier.fillMaxWidth().testTag("action-result-secondary"), enabled = enabled, inset = false)
            }
        }
    }
}
