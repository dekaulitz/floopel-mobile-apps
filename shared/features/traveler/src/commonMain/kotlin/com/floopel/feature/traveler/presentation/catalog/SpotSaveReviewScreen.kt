package com.floopel.feature.traveler.presentation.catalog

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

@Composable
internal fun SpotSaveReviewScreen(state: TravelerState, model: TravelerViewModel) {
    val review = state.spotSaveReview ?: return
    val title = state.detail.value?.title ?: return
    // Only a successful read-back can authorize another save after HTTP 503.
    if (review.serviceUnavailable && review.target && review.retry && state.isSpotSaved.value == false &&
        !state.unknownOutcome && state.isSpotSaved.failure == null) {
        JournalToolbar(s(Res.string.save_failed_heading), model::back)
        StatusSummary(title, s(Res.string.save_service_unavailable), s(Res.string.save_keep_selection)) {
            FloopelButton(s(Res.string.retry), model::setSaved, Modifier.fillMaxWidth().testTag("spot-save-retry"),
                enabled = state.canToggleSpot, inset = false)
            FloopelButton(s(Res.string.save_check_result), model::checkSavedStatus,
                Modifier.fillMaxWidth().testTag("spot-save-check-result"), enabled = state.canToggleSpot,
                secondary = true, inset = false)
        }
        return
    }
    val heading = when {
        !review.retry -> Res.string.save_check_heading
        review.target -> Res.string.save_not_saved
        else -> Res.string.save_not_removed
    }
    JournalToolbar(s(heading), model::back)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        StatusHeading(title, s(when {
            !review.retry -> Res.string.save_uncertain
            review.target -> Res.string.save_absent
            else -> Res.string.save_present
        }))
        if (review.retry) {
            FloopelButton(s(if (review.target) Res.string.save_again else Res.string.save_remove_again),
                model::setSaved, Modifier.fillMaxWidth().testTag("spot-save-retry"), enabled = state.canToggleSpot, inset = false)
            FloopelButton(s(Res.string.save_return), model::back,
                Modifier.fillMaxWidth().testTag("spot-save-return"), secondary = true, inset = false)
        } else {
            val failure = state.isSpotSaved.failure
            val disconnected = failure?.status == 0 && failure.code == null && failure.retryAtMillis == 0L
            Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                StatusMessage(s(if (disconnected) Res.string.save_check_offline else Res.string.save_prevent_duplicate))
            }
            if (failure != null && failure.retryAtMillis > 0) ErrorPanel(failure, model::checkSavedStatus)
            else {
                if (failure != null && !disconnected) ErrorPanel(failure, null)
                FloopelButton(s(Res.string.trip_application_check), model::checkSavedStatus,
                    Modifier.fillMaxWidth().testTag("spot-save-status"), enabled = !state.isSpotSaved.loading, inset = false)
            }
        }
    }
}
