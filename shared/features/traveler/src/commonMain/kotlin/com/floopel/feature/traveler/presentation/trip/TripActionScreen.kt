package com.floopel.feature.traveler.presentation.trip

import androidx.compose.runtime.Composable
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

/** Figma 315:17127, 18517, 18699, 18795, 19073, 19351 and their result states. */
@Composable
internal fun TripActionScreen(state: TravelerState, model: TravelerViewModel) {
    val action = state.tripAction ?: return
    val confirmed = action.phase == TripActionPhase.SUCCESS
    val denied = action.phase == TripActionPhase.DENIED
    val title = when {
        denied -> s(Res.string.trip_complete_unavailable)
        action.kind == TripActionKind.EDIT -> s(if (confirmed) Res.string.trip_edit_saved else Res.string.trip_edit_confirm)
        action.kind == TripActionKind.TRANSFER -> if (confirmed) s(Res.string.trip_transfer_done) else s(Res.string.trip_transfer_confirm, action.memberLabel)
        action.kind == TripActionKind.CANCEL -> s(if (confirmed) Res.string.trip_cancel_done else Res.string.trip_cancel_confirm)
        action.kind == TripActionKind.COMPLETE -> s(if (confirmed) Res.string.trip_complete_done else Res.string.trip_complete_confirm)
        else -> s(if (confirmed) Res.string.trip_leave_done else Res.string.trip_leave_confirm)
    }
    val body = when {
        denied -> s(Res.string.trip_complete_unavailable_body)
        action.kind == TripActionKind.EDIT -> s(if (state.unknownOutcome && state.mediaPartial) Res.string.trip_edit_banner_unknown
            else if (state.mediaPartial) Res.string.trip_edit_banner_partial else Res.string.trip_edit_confirm_body)
        action.kind == TripActionKind.TRANSFER -> s(Res.string.trip_transfer_body, action.memberLabel)
        action.kind == TripActionKind.CANCEL -> s(Res.string.trip_cancel_body, state.trip.value?.name.orEmpty())
        action.kind == TripActionKind.COMPLETE -> s(Res.string.trip_complete_body, state.trip.value?.name.orEmpty())
        else -> s(Res.string.trip_leave_body, state.trip.value?.name.orEmpty())
    }
    val artwork = when {
        denied -> "trip_clock.svg"
        action.kind == TripActionKind.TRANSFER -> "trip_transfer.svg"
        action.kind == TripActionKind.CANCEL -> "trip_cross.svg"
        action.kind == TripActionKind.LEAVE -> "trip_minus.svg"
        confirmed -> "trip_check.svg"
        else -> "trip_confirm.svg"
    }
    val primary = when {
        denied -> Res.string.trip_yours
        confirmed -> Res.string.trip_action_continue
        action.kind == TripActionKind.TRANSFER -> Res.string.trip_transfer
        action.kind == TripActionKind.COMPLETE -> Res.string.trip_complete
        action.kind == TripActionKind.CANCEL -> Res.string.trip_cancel
        action.kind == TripActionKind.LEAVE -> Res.string.trip_leave
        else -> Res.string.save_changes
    }
    ActionResultContent(title, body, artwork, s(primary),
        if (confirmed || denied) model::closeTripAction else model::confirmTripAction,
        secondary = if (!confirmed && !denied) s(Res.string.back) else null, onSecondary = model::closeTripAction,
        enabled = !state.busy && !state.tripMutationRecovery.required && !state.unknownOutcome,
        artworkWidth = 192, artworkHeight = 128f)
}
