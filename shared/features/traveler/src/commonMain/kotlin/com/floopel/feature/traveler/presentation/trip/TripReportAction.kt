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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** The toolbar owns the report entry. No second report link is rendered below the itinerary. */
@Composable
internal fun TripReportAction(state: TravelerState, model: TravelerViewModel, language: String,
    windowStyle: @Composable (Boolean) -> Unit, floating: Boolean = false) {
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
    val background = if (floating) Modifier.background(MaterialTheme.colorScheme.surface, CircleShape) else Modifier
    IconButton({ open = true }, Modifier.size(48.dp).then(background).testTag("trip-report")
        .semantics { contentDescription = label }, enabled = !state.busy) {
        val ink = if (floating) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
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
    val chosen = report.intent?.reason ?: reason
    val text = report.intent?.details ?: details
    val completed = report.receipt != null
    fun close() {
        if (report.busy) return
        if (completed) planner.acknowledgeReport(id)
        open = false
    }
    LaunchedEffect(id) { planner.openReport(id) }
    androidx.compose.ui.window.Dialog(onDismissRequest = ::close,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false, dismissOnClickOutside = false)) {
        windowStyle(MaterialTheme.colorScheme.surface.luminance() < .5f)
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
                JournalToolbar(s(if (completed) Res.string.report_received else Res.string.journal_report_trip),
                    ::close, enabled = !report.busy)
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(20.dp, 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    val subtitle = if (completed) {
                        val receiptStatus = when (report.receipt?.status) {
                            "new" -> Res.string.plan_report_wait
                            "in_review" -> Res.string.report_in_review
                            "resolved" -> Res.string.report_resolved
                            "dismissed" -> Res.string.report_dismissed
                            else -> null
                        }
                        listOfNotNull(report.intent?.reason?.let { reportReason(it) }, receiptStatus?.let { s(it) })
                            .joinToString(" · ")
                    } else state.openTrip.value?.takeIf { it.id == id }?.let { trip ->
                        listOfNotNull(trip.organizer.displayName.takeIf(String::isNotBlank),
                            tripCatalogDate(trip.startsOn, trip.endsOn, travelerMonths()))
                            .joinToString(" · ")
                    }
                    ReportHeader(report.intent?.title ?: name, subtitle)
                    if (report.busy) LoadingRows(1)
                    report.failure?.let { ErrorPanel(it, if (!report.loaded) ({ planner.openReport(id) }) else null) }
                    if (!completed && report.loaded) {
                        if (report.intent != null) InfoCard(s(Res.string.unknown_outcome))
                        val editable = report.intent == null && !report.busy
                        ReportReasonField(listOf(ItineraryReportReason.UNSAFE, ItineraryReportReason.PRIVACY,
                            ItineraryReportReason.SPAM, ItineraryReportReason.HARASSMENT), chosen, editable, { reportReason(it) }) { reason = it }
                        OptionalReportDetails(text, { details = it }, editable, Modifier.testTag("trip-report-details"))
                        FloopelButton(s(when {
                            report.retrySameIntent -> Res.string.retry
                            report.intent == null -> Res.string.report_submit
                            else -> Res.string.travel_report_status
                        }),
                            { planner.sendReport(id, name, chosen, text, language) }, Modifier.fillMaxWidth().testTag("trip-report-submit"),
                            enabled = !report.busy && chosen != null && visibleCharacterCount(text) <= 1000, inset = false)
                    }
                    FloopelButton(s(if (completed) Res.string.plan_report_return else Res.string.report_cancel),
                        ::close, Modifier.fillMaxWidth(), secondary = !completed, enabled = !report.busy, inset = false)
                }
            }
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
