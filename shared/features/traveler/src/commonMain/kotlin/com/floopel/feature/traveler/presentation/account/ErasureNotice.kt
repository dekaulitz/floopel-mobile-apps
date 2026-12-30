package com.floopel.feature.traveler.presentation.account

import com.floopel.feature.traveler.presentation.travelerTimestamp
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.feature.traveler.presentation.StatusSummary
import com.floopel.feature.traveler.presentation.s
import com.floopel.feature.traveler.presentation.trip.tripZoneAbbreviation
import com.floopel.feature.traveler.resources.*
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.StringResource
import kotlin.time.Instant

internal enum class ErasureNotice(val toolbar: StringResource, val title: StringResource, val subtitle: StringResource) {
    TRIP(Res.string.erase_trip_bar, Res.string.erase_trip_title, Res.string.erase_trip_hint),
    PROFILE(Res.string.erase_profile_bar, Res.string.erase_profile_title, Res.string.erase_profile_hint),
    READ(Res.string.erase_read_bar, Res.string.erase_read_title, Res.string.erase_read_hint),
    CONFLICT(Res.string.application_changed, Res.string.erase_conflict_title, Res.string.erase_conflict_hint),
    RESTRICTED(Res.string.erase_received, Res.string.erase_no_cancel, Res.string.erase_limited),
    RUNNING(Res.string.erase_running_bar, Res.string.erase_limited, Res.string.erasure_running_heading),
    CANCELLED(Res.string.account, Res.string.erasure_active_heading, Res.string.erasure_sign_in_again),
}

// An uncertain request or cancellation must keep its own recovery UI, even if the next read fails.
internal fun ErasureUiState.notice(normalSession: Boolean): ErasureNotice? {
    if (busy || unknownOutcome || cancellationRetry) return null
    if (failure != null) return when {
        !normalSession || failure.status == 401 || failure.retryAtMillis > 0 -> null
        operation == ErasureOperation.READ && phase == ErasurePhase.VERIFY && status == null -> ErasureNotice.READ
        operation == ErasureOperation.REQUEST && failure.status == 409 -> ErasureNotice.CONFLICT
        else -> null
    }
    return when (phase) {
        ErasurePhase.BLOCKED -> if (!normalSession) null else when (status?.blockingReason) {
            "ACCOUNT_HAS_ACTIVE_TRIPS" -> ErasureNotice.TRIP
            "ACCOUNT_HAS_OTHER_ACTIVE_PROFILES" -> ErasureNotice.PROFILE
            else -> null
        }
        ErasurePhase.PENDING -> ErasureNotice.RESTRICTED.takeIf { status?.canCancel == false }
        ErasurePhase.ERASING -> ErasureNotice.RUNNING
        ErasurePhase.CANCELLED -> ErasureNotice.CANCELLED
        else -> null
    }
}

internal fun erasureZone(deadline: Instant, zone: TimeZone): String = tripZoneAbbreviation(zone, deadline)

@Composable
internal fun ErasureNoticeContent(notice: ErasureNotice, state: ErasureUiState,
    close: () -> Unit, trips: () -> Unit, check: () -> Unit) {
    val detail = when (notice) {
        ErasureNotice.RESTRICTED -> state.status?.deadline?.let {
            val instant = Instant.parse(it)
            val time = instant.travelerTimestamp()
            s(Res.string.erase_grace, time, erasureZone(instant, TimeZone.currentSystemDefault()))
        }
        ErasureNotice.RUNNING -> s(Res.string.erasure_running_body)
        else -> null
    }
    Box(Modifier.fillMaxSize().testTag("erasure-notice")) {
        StatusSummary(s(notice.title), s(notice.subtitle), detail) {
            val button = Modifier.fillMaxWidth()
            when (notice) {
                ErasureNotice.TRIP -> {
                    FloopelButton(s(Res.string.trip_yours), trips, button, inset = false)
                    FloopelButton(s(Res.string.profile_settings), close, button, inset = false, secondary = true)
                }
                ErasureNotice.PROFILE -> FloopelButton(s(Res.string.profile_back_settings), close, button, inset = false)
                ErasureNotice.READ, ErasureNotice.CONFLICT -> {
                    FloopelButton(s(Res.string.erase_recheck), check, button.testTag("erasure-feedback-action"), inset = false)
                    if (notice == ErasureNotice.READ)
                        FloopelButton(s(Res.string.profile_settings), close, button, inset = false, secondary = true)
                    else FloopelButton(s(Res.string.trip_yours), trips, button, inset = false, secondary = true)
                }
                ErasureNotice.RESTRICTED -> FloopelButton(s(Res.string.erase_view_status), check,
                    button.testTag("erasure-feedback-action"), inset = false)
                ErasureNotice.RUNNING -> FloopelButton(s(Res.string.sign_out), close, button, inset = false, secondary = true)
                ErasureNotice.CANCELLED -> FloopelButton(s(Res.string.sign_in), close, button.testTag("erasure-return-login"), inset = false)
            }
        }
    }
}
