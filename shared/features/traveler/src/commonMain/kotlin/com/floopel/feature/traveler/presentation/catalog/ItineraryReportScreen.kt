package com.floopel.feature.traveler.presentation.catalog

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.component.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

/** Figma 445:11106 / 445:11453. Optional detail is memory-only and frozen on unresolved submission. */
@Composable
internal fun ItineraryReportScreen(state: TravelerState, model: TravelerViewModel) {
    val report = state.itineraryReport
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ReadContent(report.preview, model::refresh) { preview ->
            Text(preview.title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold))
            when {
                report.result.value != null -> { SectionTitle(s(Res.string.report_received)); Body(s(Res.string.report_received_body)) }
                report.uncertain -> InfoCard(s(Res.string.unknown_outcome))
                report.reason == null -> {
                    Body(s(Res.string.report_intro))
                    ItineraryReportReason.entries.forEach { reason ->
                        FloopelRadioRow(false, { model.itineraryReportReason(reason) }, enabled = !state.busy) {
                            Text(itineraryReasonLabel(reason), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    Body(s(Res.string.itinerary_report_optional))
                }
                else -> {
                    Text(s(Res.string.report_reason, itineraryReasonLabel(report.reason)), color = MaterialTheme.colorScheme.primary)
                    val label = s(Res.string.itinerary_report_details)
                    Text(label, style = MaterialTheme.typography.labelLarge)
                    FloopelMultilineField(report.details, model::itineraryReportDetails, label, Modifier.testTag("itinerary-report-details"),
                        placeholder = s(Res.string.itinerary_report_placeholder),
                        enabled = !state.busy && !report.result.loading, isError = visibleCharacterCount(report.details) > 1000)
                    Body(s(Res.string.itinerary_report_privacy_hint))
                    FloopelButton(s(Res.string.report_submit), model::submitItineraryReport, Modifier.fillMaxWidth().testTag("itinerary-report-send"),
                        enabled = !state.busy && !report.result.loading && visibleCharacterCount(report.details) <= 1000)
                }
            }
        }
        FloopelButton(s(if (report.result.value != null || report.uncertain) Res.string.report_return else Res.string.cancel), model::back,
            Modifier.fillMaxWidth(), secondary = true, enabled = !state.busy && !report.result.loading)
    }
}

@Composable
private fun itineraryReasonLabel(reason: ItineraryReportReason) = s(when (reason) {
    ItineraryReportReason.PRIVACY -> Res.string.itinerary_report_privacy
    ItineraryReportReason.UNSAFE -> Res.string.itinerary_report_unsafe
    ItineraryReportReason.HARASSMENT -> Res.string.itinerary_report_harassment
    ItineraryReportReason.FRAUD -> Res.string.itinerary_report_fraud
    ItineraryReportReason.SPAM -> Res.string.itinerary_report_spam
    ItineraryReportReason.INTELLECTUAL_PROPERTY -> Res.string.itinerary_report_ip
    ItineraryReportReason.OTHER -> Res.string.itinerary_report_other
})

@Composable
internal fun ReaderCommentsButton(count: Long?, model: TravelerViewModel) {
    FloopelButton(count?.let { s(Res.string.catalog_comments_label, catalogCount(it, s(Res.string.catalog_decimal_separator))) } ?: s(Res.string.spot_comments),
        model::openReaderComments, Modifier.fillMaxWidth().testTag("reader-comments"), secondary = true, enabled = model.commentsAvailable)
}
