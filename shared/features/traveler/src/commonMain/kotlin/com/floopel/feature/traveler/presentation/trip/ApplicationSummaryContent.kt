package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.stringArrayResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

internal val TravelerState.decisionOrganizerName: String? get() {
    if (applicationSummary != ApplicationSummary.REJECTED || profile.loading || profile.failure != null) return null
    val item = application.value ?: return null
    return profile.value?.takeIf {
        it.username.isNotBlank() && !it.username.equals(item.applicantUsername, ignoreCase = true) &&
            (it.profileId == null || it.profileId != item.profileId)
    }?.firstName?.trim()?.takeIf(String::isNotEmpty)
}

internal fun ApplicationSummary.titleResource() = when (this) {
    ApplicationSummary.ACCESS_CHANGED -> Res.string.application_access_changed
    ApplicationSummary.CONFLICT -> Res.string.application_changed
    ApplicationSummary.FULL -> Res.string.application_capacity_changed
    ApplicationSummary.CLOSED -> Res.string.application_period_ended
    ApplicationSummary.WITHDRAWN -> Res.string.review_withdrawn
    ApplicationSummary.ENDED -> Res.string.notice_membership
    ApplicationSummary.ACCEPTED -> Res.string.manage_members
    ApplicationSummary.REJECTED -> Res.string.application_recorded
}

@Composable
internal fun ApplicationSummaryContent(
    outcome: ApplicationSummary, state: TravelerState, model: TravelerViewModel,
) {
    val enabled = !state.busy
    val market = { model.tab(Destination.OPEN_TRIPS) }
    // Neither failed writes nor revoked access provide evidence of the current capacity or applicant.
    if (outcome == ApplicationSummary.ACCESS_CHANGED || outcome == ApplicationSummary.CONFLICT) {
        val lostAccess = outcome == ApplicationSummary.ACCESS_CHANGED
        val offer = state.openTrip.value?.takeIf {
            !lostAccess && state.route.destination == Destination.APPLY && state.route.id == it.id
        }
        val closed = state.registrationClosedAfterConflict
        val explanation = s(when {
            lostAccess -> Res.string.application_check_access
            closed -> Res.string.application_closed_at_submission
            else -> Res.string.error_conflict
        })
        StatusSummary(s(when {
            lostAccess -> Res.string.application_check_role
            closed -> Res.string.trip_registration_closed
            else -> Res.string.application_changed
        }),
            offer?.name ?: explanation, if (offer != null) explanation else null) {
            FloopelButton(s(if (lostAccess) Res.string.trip_yours else Res.string.application_check_current),
                {
                    when {
                        lostAccess -> model.open(TravelerRoute(Destination.TRIPS))
                        closed -> model.open(TravelerRoute(Destination.APPLICATIONS))
                        else -> model.refreshAfterWriteFailure()
                    }
                },
                Modifier.fillMaxWidth().testTag("application-resolve"), enabled = enabled, inset = false)
            FloopelButton(s(if (lostAccess) Res.string.applications_yours else Res.string.application_browse_others),
                { if (lostAccess) model.open(TravelerRoute(Destination.APPLICATIONS)) else market() },
                Modifier.fillMaxWidth(), enabled = enabled, secondary = true, inset = false)
        }
        return
    }
    val item = state.application.value ?: return
    val applicant = item.applicantDisplayName.ifBlank { item.applicantUsername }
    when (outcome) {
        ApplicationSummary.ENDED -> StatusSummary(s(Res.string.notice_application_approved),
            s(Res.string.notice_membership_ended), s(Res.string.notice_access_ended)) {
            FloopelButton(s(Res.string.notice_back_open_trip), market, Modifier.fillMaxWidth(), inset = false)
        }
        ApplicationSummary.ACCEPTED, ApplicationSummary.REJECTED -> {
            val accepted = outcome == ApplicationSummary.ACCEPTED
            val currentTrip = state.trip.value?.takeIf {
                !state.trip.loading && state.trip.failure == null && it.id == item.tripId &&
                    it.role == com.floopel.feature.traveler.domain.model.TripCallerRole.ORGANIZER
            }
            val approvedTrip = currentTrip?.takeIf { accepted }
            val remaining = currentTrip?.capabilities?.let { it.remainingParticipants.takeIf { count -> count in 0..it.participantLimit } }
            val organizer = state.profile.value?.takeIf {
                approvedTrip != null && !state.profile.loading && state.profile.failure == null &&
                    it.firstName.isNotBlank() && !it.username.equals(item.applicantUsername, ignoreCase = true)
            }?.let { it.firstName.trim() + " · " + s(Res.string.journal_org_label) }
            val occupancy = approvedTrip?.capabilities?.takeIf {
                it.participantLimit > 0 && approvedTrip.participantCount in 0..it.participantLimit
            }?.let { s(Res.string.trip_occupied_seats, approvedTrip.participantCount, it.participantLimit) }
            val title = if (accepted && applicant.isNotBlank()) s(Res.string.application_accepted_name, applicant.trim().substringBefore(' '))
                else s(Res.string.application_recorded)
            val detail = if (accepted && applicant.isNotBlank() && occupancy != null)
                listOfNotNull(organizer, occupancy + " " + s(Res.string.application_confirmed_member, applicant)).joinToString("\n")
            else if (!accepted && applicant.isNotBlank() && remaining != null)
                s(Res.string.application_declined_name, applicant.trim().substringBefore(' ')) + " " +
                    (stringArrayResource(Res.array.application_places_remaining).getOrNull(remaining)
                        ?: (s(Res.string.home_left, remaining) + "."))
            else s(if (accepted) Res.string.application_member_added else Res.string.application_denied, applicant, item.tripName)
            ActionFeedback(title, detail, caution = false) {
                FloopelButton(s(if (accepted) Res.string.application_members else Res.string.manage_applications),
                    { model.open(TravelerRoute(if (accepted) Destination.MEMBERS else Destination.TRIP_APPLICATIONS, item.tripId)) },
                    Modifier.fillMaxWidth().testTag("application-after-decision"), enabled = enabled, inset = false)
            }
        }
        ApplicationSummary.FULL, ApplicationSummary.CLOSED, ApplicationSummary.WITHDRAWN -> {
            val firstName = applicant.trim().substringBefore(' ')
            val (title, explanation, detail) = when (outcome) {
                ApplicationSummary.FULL -> Triple(Res.string.application_last_seat, Res.string.application_no_approval,
                    if (!item.currentMember && item.membershipId == null && firstName.isNotBlank())
                        s(Res.string.application_no_seat_named, firstName)
                    else s(Res.string.trip_registration_full))
                ApplicationSummary.CLOSED -> Triple(Res.string.application_cannot_approve, Res.string.application_ended_before,
                    s(Res.string.application_closed_pending))
                else -> Triple(Res.string.application_already_withdrawn, Res.string.application_withdrawn_hint, null)
            }
            StatusSummary(s(title), s(explanation), detail) {
                FloopelButton(s(if (outcome == ApplicationSummary.FULL) Res.string.application_check_current else Res.string.application_reload),
                    {
                        val list = TravelerRoute(Destination.TRIP_APPLICATIONS, item.tripId)
                        if (outcome == ApplicationSummary.WITHDRAWN || item.tripId.isBlank()) model.refresh()
                        else if (state.stack.getOrNull(state.stack.lastIndex - 1) == list) model.back()
                        else model.open(list)
                    },
                    Modifier.fillMaxWidth().testTag("application-reload"), enabled = enabled, inset = false)
                if (outcome == ApplicationSummary.FULL)
                    FloopelButton(s(Res.string.open_trip), market, Modifier.fillMaxWidth(), secondary = true, inset = false)
            }
        }
        ApplicationSummary.ACCESS_CHANGED, ApplicationSummary.CONFLICT -> Unit
    }
}
