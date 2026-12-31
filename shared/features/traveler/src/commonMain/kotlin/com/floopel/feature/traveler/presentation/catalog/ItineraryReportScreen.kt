package com.floopel.feature.traveler.presentation.catalog

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.component.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

/** Figma 04 reportPlan. Optional detail is memory-only and frozen on unresolved submission. */
@Composable
internal fun ItineraryReportScreen(state: TravelerState, model: TravelerViewModel) {
    val report = state.itineraryReport
    if (report.result.value != null && report.id == state.route.id) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val title = report.preview.value?.takeIf { it.id == report.id }?.title
            if (report.result.value.status == "open") {
                ReportHeader(s(Res.string.plan_report_wait), title)
            } else if (title != null) {
                ReportHeader(title, report.reason?.let { itineraryReasonLabel(it) })
            }
            FloopelButton(s(Res.string.plan_report_return), model::back,
                Modifier.fillMaxWidth().testTag("plan-report-return"), inset = false)
        }
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp, 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ReadContent(report.preview, model::refresh, loading = { LoadingTextBlock(3) }) { preview ->
            val category = s(Res.string.public_itinerary)
            ReportHeader(preview.title, if (state.route.extra == "curated") "$category · Floopel" else category)
            when {
                report.uncertain -> InfoCard(s(Res.string.unknown_outcome))
                else -> {
                    val editable = !state.busy && !report.result.loading
                    ReportReasonField(ItineraryReportReason.entries, report.reason, editable,
                        { itineraryReasonLabel(it) }, showChangeHint = false, select = model::itineraryReportReason)
                    OptionalReportDetails(report.details, model::itineraryReportDetails, editable,
                        Modifier.testTag("itinerary-report-details"), optionalInLabel = true)
                    FloopelButton(s(Res.string.report_submit), model::submitItineraryReport, Modifier.fillMaxWidth().testTag("itinerary-report-send"),
                        enabled = editable && report.reason != null && visibleCharacterCount(report.details) <= 1000, inset = false)
                }
            }
        }
        FloopelButton(s(if (report.uncertain) Res.string.report_return else Res.string.report_cancel), model::back,
            Modifier.fillMaxWidth(), secondary = true, enabled = !state.busy && !report.result.loading, inset = false)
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
internal fun ItineraryDiscussion(count: Long?, enabled: Boolean, open: () -> Unit, inset: Boolean = false) {
    val total = count?.let { s(Res.string.catalog_comments_label, catalogCount(it, s(Res.string.catalog_decimal_separator))) }
    val target = Modifier.fillMaxWidth().testTag("reader-comments").semantics {
        if (total != null) stateDescription = total
    }
    FloopelButton(s(Res.string.journal_review), open, target.heightIn(min = if (inset) 56.dp else 48.dp),
        secondary = true, enabled = enabled, inset = inset)
}

@Composable
internal fun ReaderCommentsButton(count: Long?, model: TravelerViewModel) {
    FloopelButton(count?.let { s(Res.string.catalog_comments_label, catalogCount(it, s(Res.string.catalog_decimal_separator))) } ?: s(Res.string.spot_comments),
        model::openReaderComments, Modifier.fillMaxWidth().testTag("reader-comments"), secondary = true, enabled = model.commentsAvailable)
}
