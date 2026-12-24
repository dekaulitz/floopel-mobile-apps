package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*
import org.jetbrains.compose.resources.stringArrayResource
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** The toolbar owns the report entry. No second report link is rendered below the itinerary. */
@Composable
internal fun TripReportAction(state: TravelerState, model: TravelerViewModel, language: String) {
    if (!state.identity.signedIn || !model.itineraryReportsAvailable || state.tripAction != null) return
    val id = state.route.id
    val name = when (state.route.destination) {
        Destination.APPLY -> state.openTrip.value?.takeIf { it.id == id && it.viewer in
            setOf(OpenTripViewer.VISITOR, OpenTripViewer.PARTICIPANT) }?.name
        Destination.TRIP -> state.trip.value?.takeIf { it.id == id && it.role == TripCallerRole.PARTICIPANT &&
            it.capabilities?.visibility == TripVisibility.PUBLIC }?.name
        else -> null
    } ?: return
    val planner = model.tripPlanner
    var open by rememberSaveable(id, state.identity.generation) { mutableStateOf(false) }
    val label = s(Res.string.travel_report)
    IconButton({ open = true }, Modifier.size(48.dp).testTag("trip-report")
        .semantics { contentDescription = label }, enabled = !state.busy) {
        val ink = MaterialTheme.colorScheme.onSurface
        Canvas(Modifier.size(22.dp)) {
            val w = size.width
            val h = size.height
            val stroke = 1.7.dp.toPx()
            drawLine(ink, Offset(w * .18f, h * .14f), Offset(w * .18f, h * .92f), stroke)
            drawPath(Path().apply {
                moveTo(w * .18f, h * .14f)
                cubicTo(w * .46f, -h * .04f, w * .55f, h * .34f, w * .84f, h * .14f)
                lineTo(w * .84f, h * .6f)
                cubicTo(w * .55f, h * .8f, w * .46f, h * .42f, w * .18f, h * .6f)
            }, ink, style = Stroke(stroke))
        }
    }
    if (!open) return
    val read by planner.report.collectAsStateWithLifecycle()
    val report = read.takeIf { it.tripId == id } ?: TripReportState(id, busy = true)
    var reason by remember(id, state.identity.generation) { mutableStateOf<ItineraryReportReason?>(null) }
    var details by remember(id, state.identity.generation) { mutableStateOf("") }
    var selecting by remember(id) { mutableStateOf(false) }
    val chosen = report.intent?.reason ?: reason
    val text = report.intent?.details ?: details
    val completed = report.receipt != null
    fun close() {
        if (report.busy) return
        if (completed) planner.acknowledgeReport(id)
        open = false
    }
    LaunchedEffect(id) { planner.openReport(id) }
    TravelSheet(label, ::close) {
        PlanHeading(report.intent?.title ?: name)
        if (report.busy) LoadingRows(1)
        report.failure?.let { ErrorPanel(it, if (!report.loaded) ({ planner.openReport(id) }) else null) }
        if (completed) {
            PlanHeading(s(Res.string.report_received))
            Body(s(Res.string.report_received_body))
        } else if (report.loaded) {
            if (report.intent != null) InfoCard(s(Res.string.unknown_outcome))
            val editable = report.intent == null && !report.busy
            ActionRow(s(Res.string.travel_reason), chosen?.let { reportReason(it) }, { selecting = true }, enabled = editable)
            val title = s(Res.string.itinerary_report_details)
            Text(title, style = MaterialTheme.typography.labelLarge)
            FloopelMultilineField(text, { details = it }, title, Modifier.testTag("trip-report-details"),
                enabled = editable, isError = visibleCharacterCount(text) > 1000)
            Body(s(Res.string.report_privacy))
            FloopelButton(s(when {
                report.retrySameIntent -> Res.string.retry
                report.intent == null -> Res.string.report_submit
                else -> Res.string.travel_report_status
            }),
                { planner.sendReport(id, name, chosen, text, language) }, Modifier.fillMaxWidth().testTag("trip-report-submit"),
                enabled = !report.busy && chosen != null && visibleCharacterCount(text) <= 1000)
        }
        FloopelButton(s(if (completed) Res.string.report_return else Res.string.cancel), ::close, Modifier.fillMaxWidth(),
            secondary = !completed, enabled = !report.busy)
    }
    if (selecting) TravelSheet(s(Res.string.travel_reason), { selecting = false }) {
        // The Trip endpoint accepts safety reasons. Incorrect information is catalog-only.
        listOf(ItineraryReportReason.UNSAFE, ItineraryReportReason.PRIVACY,
            ItineraryReportReason.SPAM, ItineraryReportReason.HARASSMENT).forEach { option ->
            FloopelRadioRow(chosen == option, { reason = option; selecting = false }) { Text(reportReason(option)) }
        }
    }
}

@Composable
private fun reportReason(reason: ItineraryReportReason) = s(when (reason) {
    ItineraryReportReason.PRIVACY -> Res.string.itinerary_report_privacy
    ItineraryReportReason.UNSAFE -> Res.string.itinerary_report_unsafe
    ItineraryReportReason.HARASSMENT -> Res.string.itinerary_report_harassment
    ItineraryReportReason.FRAUD -> Res.string.itinerary_report_fraud
    ItineraryReportReason.SPAM -> Res.string.itinerary_report_spam
    ItineraryReportReason.INTELLECTUAL_PROPERTY -> Res.string.itinerary_report_ip
    ItineraryReportReason.OTHER -> Res.string.itinerary_report_other
})
