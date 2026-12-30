package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.component.FloopelFormTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.domain.model.OpenTrip
import com.floopel.feature.traveler.domain.model.visibleCharacterCount
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.resources.*
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

@Composable
internal fun VisitorApplicationStatus(trip: OpenTrip, state: TravelerState, model: TravelerViewModel) {
    if (!trip.canApply && trip.applyUnavailableReason == "registration_not_open") {
        val months = travelerMonths()
        val tripDate = tripCatalogDate(trip.startsOn, trip.endsOn, months)
        val opening = trip.registrationOpensAt?.let { instant ->
            runCatching { instant.toLocalDateTime(TimeZone.of(trip.timezone)).date.toString() }.getOrNull()
        }
        val subtitle = if (opening != null) {
            val date = tripCatalogDate(opening, opening, months)
            s(Res.string.application_registration_starts, tripDate, date)
        } else tripDate
        StatusSummary(trip.name, subtitle, s(Res.string.application_wait_for_schedule)) {
            FloopelButton(s(Res.string.review_another), model::back,
                Modifier.fillMaxWidth().testTag("trip-status-browse"), enabled = !state.busy, inset = false)
        }
        return
    }
    val date = if (trip.startsOn == trip.endsOn) fullVisitDate(trip.startsOn)
        else tripCatalogDate(trip.startsOn, trip.endsOn, travelerMonths())
    val applicant = s(Res.string.application_applicant)
    val role = state.profile.value?.firstName?.takeIf(String::isNotBlank)?.let { "$it   /   $applicant" } ?: applicant
    StatusSummary(trip.name, if (trip.canApply) date else s(trip.registrationLabel()),
        role = role.takeIf { trip.canApply }) {
        StatusMessage(s(if (trip.canApply) Res.string.journal_no_applications else Res.string.application_access_help),
            letterSpacing = (-0.32).sp)
        FloopelButton(s(if (trip.canApply) Res.string.application_trip_details else Res.string.trip_application_check),
            { if (trip.canApply) model.back() else model.open(TravelerRoute(Destination.APPLICATIONS)) },
            Modifier.fillMaxWidth().testTag("trip-status-primary"), inset = false, enabled = !state.busy)
        FloopelButton(s(if (trip.canApply) Res.string.notice_back_open_trip else Res.string.application_browse_others),
            { model.tab(Destination.OPEN_TRIPS) }, Modifier.fillMaxWidth(), secondary = true, inset = false, enabled = !state.busy)
    }
}

@Composable
internal fun TripApplicationForm(state: TravelerState, model: TravelerViewModel, trip: OpenTrip) {
    if (state.applicationNeedsReload) return
    val applicant = state.profile.value
    val organizer = tripIdentityLabel(trip.organizer.displayName, trip.organizer.username, s(Res.string.trip_organizer))
    val date = if (trip.startsOn == trip.endsOn) fullVisitDate(trip.startsOn)
        else tripCatalogDate(trip.startsOn, trip.endsOn, travelerMonths())
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val message = state.applicationMessage
    val reviewing = state.applicationEditor.review != null
    val arrival = state.visibleRoutePreview(trip)?.firstArriveTime?.takeIf(String::isNotBlank)
    if (reviewing && arrival != null && trip.canApply && state.applicationDraft.value == null &&
        !state.applicationDraft.loading && state.applicationDraft.failure == null && state.applicationEditor.review == trip) {
        val compactDate = tripCatalogDate(trip.startsOn, trip.endsOn, travelerMonths())
        val time = listOf(arrival.replace(':', '.'), tripZoneAbbreviation(trip.timezone)).filter(String::isNotBlank).joinToString(" ")
        val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
        StatusSummary(trip.name, listOf(organizer, compactDate, time).joinToString(" · ")) {
            message.trim().takeIf(String::isNotEmpty)?.let { text ->
                Column(Modifier.fillMaxWidth().heightIn(min = 74.dp)
                    .border(1.dp, colors.outlineVariant, FloopelShape.control)
                    .padding(horizontal = 15.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                    Text(s(Res.string.application_message_label), color = colors.primary, fontWeight = FontWeight.Bold,
                        style = type.labelMedium.copy(lineHeightStyle = lines), fontSize = 13.sp, lineHeight = 18.sp)
                    Text(text, style = type.bodyLarge.copy(lineHeightStyle = lines), fontSize = 16.sp, lineHeight = 22.sp)
                }
            }
            StatusMessage(s(Res.string.application_remaining_info, trip.remainingParticipants))
            FloopelButton(s(Res.string.application_send), model::sendApplication,
                Modifier.fillMaxWidth().testTag("trip-application-send"), enabled = state.canReviewApplication, inset = false)
            FloopelButton(s(Res.string.application_update_plan), model::back,
                Modifier.fillMaxWidth().testTag("trip-application-edit"), enabled = !state.busy, secondary = true, inset = false)
        }
        return
    }
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        state.applicationDraft.failure?.let { ErrorPanel(it, model::refresh) }
        if (state.applicationDraft.value != null) InfoCard(s(Res.string.trip_frozen_draft))
        if (!trip.canApply) InfoCard(s(Res.string.trip_apply_unavailable))
        if (reviewing) {
            val role = s(Res.string.application_applicant)
            ApplicationRole(listOfNotNull(applicant?.firstName?.takeIf(String::isNotBlank), role).joinToString("   /   "))
            StatusHeading(trip.name, date)
            Text(s(Res.string.application_organizer, organizer), Modifier.fillMaxWidth(),
                style = type.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.24).sp,
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
            message.trim().takeIf(String::isNotEmpty)?.let { text ->
                StatusMessage(text)
            }
            FloopelButton(s(Res.string.application_send), model::sendApplication,
                Modifier.fillMaxWidth().testTag("trip-application-send"), inset = false,
                enabled = state.canReviewApplication && state.applicationEditor.review == trip)
            FloopelButton(s(if (state.applicationDraft.value == null) Res.string.application_edit else Res.string.application_back),
                model::back, Modifier.fillMaxWidth().testTag("trip-application-edit"), inset = false, enabled = !state.busy, secondary = true)
        } else {
            Row(Modifier.fillMaxWidth().heightIn(min = 76.dp).clickable(role = Role.Button, onClick = model::back),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                val cover = trip.banner?.url ?: trip.previewSpot?.spot?.coverUrl
                if (cover != null) Media(cover, Modifier.size(82.dp, 76.dp).clip(FloopelShape.media))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(trip.name, style = type.titleMedium)
                    Body(date)
                }
                JournalIcon("chevron", 18.dp, colors.primary)
            }
            if (applicant != null && applicant.username.isNotBlank()) {
                JournalLinkContent(listOf(applicant.firstName, applicant.lastName).joinToString(" ").trim(),
                    s(Res.string.application_applicant) + "  ·  @" + applicant.username, !state.busy, Modifier,
                    open = { model.open(TravelerRoute(Destination.PUBLIC_PROFILE, applicant.username)) }, compact = true) {
                    JournalIcon("nav_profile", 21.dp, colors.primary)
                }
            }
            val recipient = organizer.substringBefore(' ')
            val formLines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
            FloopelFormTextField(message, model::changeApplicationMessage,
                Modifier.fillMaxWidth().heightIn(min = 96.dp).testTag("trip-application-message"),
                insetLabel = s(Res.string.application_message_for, recipient),
                insetLabelStyle = type.labelMedium.copy(fontSize = 13.sp, lineHeight = 18.sp,
                    fontWeight = FontWeight.Bold, lineHeightStyle = formLines),
                textStyle = type.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp,
                    lineHeightStyle = formLines, letterSpacing = (-0.24).sp),
                minLines = 2, shape = FloopelShape.publicationCover,
                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = colors.outlineVariant),
                contentPadding = PaddingValues(start = 15.dp, top = 15.dp, end = 15.dp, bottom = 13.dp),
                isError = visibleCharacterCount(message) > 500,
                enabled = !state.busy && !state.applicationDraft.loading && state.applicationDraft.value == null)
            StatusMessage(s(Res.string.application_admission, recipient))
            FloopelButton(s(Res.string.application_review), model::reviewApplication,
                Modifier.fillMaxWidth().testTag("trip-application-review"), inset = false, enabled = state.canReviewApplication)
            FloopelButton(s(Res.string.cancel), model::back, Modifier.fillMaxWidth(), inset = false, secondary = true)
        }
    }
}
