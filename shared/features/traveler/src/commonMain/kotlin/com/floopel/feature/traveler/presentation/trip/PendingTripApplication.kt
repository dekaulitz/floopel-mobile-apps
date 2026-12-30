package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.resources.*
import kotlinx.coroutines.delay
import kotlin.time.Clock

/** Figma 04 pending. Pending applications are not memberships; all commands retain server capability gates. */
@Composable
internal fun ApplicationHistory(item: TripApplication, trip: OpenTrip?, enabled: Boolean, explore: () -> Unit, history: () -> Unit) {
    val withdrawn = item.status == TripApplicationStatus.WITHDRAWN
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)
        .testTag("application-history"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(item.tripName, style = MaterialTheme.typography.titleLarge)
            if (withdrawn) Body(s(Res.string.review_no_member))
            else if (trip != null) Body(listOfNotNull(trip.organizer.displayName.takeIf(String::isNotBlank),
                s(Res.string.home_left, trip.remainingParticipants)).joinToString(" · "))
        }
        if (!withdrawn) StatusMessage(s(Res.string.review_not_joined))
        FloopelButton(s(Res.string.applications_yours), history, Modifier.fillMaxWidth(), enabled = enabled, inset = false)
        FloopelButton(s(if (withdrawn) Res.string.review_another else Res.string.open_trip), explore,
            Modifier.fillMaxWidth().testTag("application-explore"), enabled = enabled, secondary = true, inset = false)
    }
}

@Composable
internal fun PendingTripApplication(state: TravelerState, model: TravelerViewModel, item: TripApplication, withdraw: () -> Unit) {
    val context = state.applicationTrip
    val dates = if (item.startsOn == item.endsOn && validTripDates(item.startsOn, item.endsOn)) fullVisitDate(item.startsOn)
        else tripCatalogDate(item.startsOn, item.endsOn, travelerMonths())
    val receipt = state.route.extra == "submitted" && item.message.isNullOrBlank()
    val receiptColors = if (receipt) ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    ) else null
    val openTrip = { model.open(TravelerRoute(Destination.APPLY, item.tripId)) }
    val deadline = state.application.failure?.retryAtMillis ?: 0
    var retryAllowed by remember(deadline) { mutableStateOf(deadline <= Clock.System.now().toEpochMilliseconds()) }
    LaunchedEffect(deadline) { delay((deadline - Clock.System.now().toEpochMilliseconds()).coerceAtLeast(0)); retryAllowed = true }
    val idle = !state.busy && !state.application.loading
    Column(Modifier.fillMaxSize().testTag("trip-application-pending").verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (receipt) {
            ApplicationReceipt(item, dates, context, idle, openTrip)
            val returnToCatalog = state.applicationCatalogIndex != null
            FloopelButton(s(Res.string.trip_another_open), {
                if (returnToCatalog) model.returnApplicationCatalog() else model.tab(Destination.OPEN_TRIPS)
            }, Modifier.fillMaxWidth().testTag("trip-application-catalog"), colors = receiptColors, enabled = idle, inset = false)
        } else {
            ApplicationRole(s(Res.string.journal_applicant))
            Surface(onClick = openTrip,
                modifier = Modifier.fillMaxWidth().testTag("trip-application-context"), enabled = idle) {
                Row(Modifier.heightIn(min = 76.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    (context?.banner?.url ?: context?.previewSpot?.spot?.coverUrl)?.let { url ->
                        Media(url, Modifier.size(82.dp, 76.dp).clip(RoundedCornerShape(12.dp)).testTag("trip-application-banner"))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(item.tripName, Modifier.testTag("trip-application-title"), style = MaterialTheme.typography.titleMedium)
                        Body(dates)
                    }
                    Icon(FloopelIcons.ChevronRight, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
            Column(Modifier.fillMaxWidth().testTag("trip-application-feedback"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(s(Res.string.journal_pending), style = MaterialTheme.typography.titleLarge, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
                Text(s(Res.string.journal_apply_body), color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.24).sp, fontWeight = FontWeight.Normal)
                item.message?.takeIf(String::isNotBlank)?.let { message ->
                    Surface(shape = FloopelShape.publicationCover, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Text(message, Modifier.fillMaxWidth().padding(16.dp), color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = (-0.15).sp, fontWeight = FontWeight.Normal)
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (item.canWithdraw) FloopelButton(s(Res.string.journal_withdraw), withdraw,
                Modifier.fillMaxWidth().testTag("trip-application-withdraw"), secondary = true, enabled = idle,
                colors = receiptColors, inset = false)
            val check = Modifier.fillMaxWidth().testTag("trip-application-check")
            if (receipt) {
                FloopelButton(s(Res.string.trip_application_check), model::refresh, check,
                    enabled = idle && retryAllowed, inset = false)
            } else {
                TextButton(model::refresh, check, enabled = idle && retryAllowed) {
                    Text(s(Res.string.trip_application_check))
                }
            }
            if (!receipt && state.applicationCatalogIndex != null) FloopelButton(s(Res.string.trip_application_catalog), model::returnApplicationCatalog,
                Modifier.fillMaxWidth().testTag("trip-application-catalog"), secondary = true, enabled = idle)
            state.application.failure?.let { ErrorPanel(it, model::refresh) }
        }
    }
}

@Composable
internal fun ApplicationRole(label: String) {
    Text(label.uppercase(), style = MaterialTheme.typography.labelMedium.copy(
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    ), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 12.sp,
        lineHeight = 16.sp, letterSpacing = 0.72.sp)
}

/** Only after a confirmed submission. The applicant can reopen the detail or check its current status. */
@Composable
private fun ApplicationReceipt(
    item: TripApplication, dates: String, trip: OpenTrip?, enabled: Boolean, open: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val organizer = trip?.organizer?.displayName?.trim()?.takeIf { it.isNotEmpty() }
    val time = trip?.routePreview?.firstArriveTime?.takeIf { trip.startsOn == item.startsOn }?.let {
        listOf(it.replace(':', '.'), tripZoneAbbreviation(trip.timezone)).filter(String::isNotBlank).joinToString(" ")
    }
    ApplicationRole(s(Res.string.open_trip))
    Column(Modifier.fillMaxWidth().testTag("trip-application-context")
        .clickable(enabled = enabled, onClickLabel = s(Res.string.view_open_trip), onClick = open),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(item.tripName, Modifier.testTag("trip-application-title"), style = type.titleLarge,
            fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
        Text(listOfNotNull(dates, time).joinToString(" · "), color = colors.onSurfaceVariant, fontSize = 15.sp, lineHeight = 20.sp)
    }
    Surface(Modifier.fillMaxWidth().testTag("trip-application-feedback"), shape = FloopelShape.card, color = colors.surfaceContainerLow) {
        Column(Modifier.heightIn(min = 220.dp).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
            JournalIcon("action_check", 32.dp, colors.primary)
            Text(s(Res.string.journal_pending), style = type.titleMedium, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center)
            Text(if (organizer == null) s(Res.string.trip_pending_generic) else s(Res.string.trip_pending_reviewer, organizer),
                color = colors.onSurfaceVariant, textAlign = TextAlign.Center, fontSize = 16.sp, lineHeight = 22.sp)
        }
    }
}
