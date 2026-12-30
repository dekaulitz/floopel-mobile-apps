package com.floopel.feature.traveler.presentation.quest

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import com.floopel.core.designsystem.component.*
import com.floopel.feature.traveler.TravelerMapCamera
import com.floopel.feature.traveler.TravelerMapPin
import com.floopel.feature.traveler.TravelerMapRenderer
import com.floopel.feature.traveler.TravelerMapRequest
import com.floopel.feature.traveler.presentation.catalog.TravelerMapContent
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.resources.*

@Composable
internal fun QuestProgress(state: TravelerState, model: TravelerViewModel, reduceMotion: Boolean = true) {
    if (state.expiredParticipation()) {
        ParticipationExpired(model)
        return
    }
    state.completedQuest()?.let { QuestCompletionContent(state, it, model, reduceMotion); return }
    state.pausedParticipation()?.let { PausedParticipation(it, model); return }
    val running = state.identity.running?.takeIf { it.id == state.route.id }
    val colors = MaterialTheme.colorScheme
    val lineStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    val heading = MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold,
        lineHeight = 22.sp, letterSpacing = (-0.5).sp)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 17.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(s(if (state.identity.completed) Res.string.quest_complete_title else Res.string.quest_progress_title), style = heading)
            Text(s(if (state.identity.completed) Res.string.quest_complete_body else Res.string.quest_progress_body),
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 25.25.sp,
                    lineHeightStyle = lineStyle, letterSpacing = (-0.2).sp))
        }
        if (running != null) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(running.title, style = heading)
                Text(s(Res.string.quest_progress_count, running.completed, running.total),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.3.sp,
                        lineHeightStyle = lineStyle, fontWeight = FontWeight.Normal), color = colors.onSurfaceVariant)
            }
            // Always follow the order and permissions of the current participation revision.
            running.steps.entries.forEachIndexed { index, entry ->
                val locked = entry.value == "locked"
                val title = running.stepTitles[entry.key]?.takeUnless { locked || it.isBlank() }
                    ?: s(Res.string.journal_activity_step, index + 1)
                if (entry.value == "available") {
                    QuestShortcut(title, "profile_quest", s(Res.string.quest_ready),
                        enabled = !state.identity.busy && !state.busy) { model.activity(entry.key) }
                } else {
                    val text = when (entry.value) {
                        "completed" -> title + " · " + s(Res.string.passport_finished)
                        "pending" -> title + " · " + s(Res.string.quest_pending)
                        "locked" -> title + "\n" + s(Res.string.quest_locked)
                        else -> title
                    }
                    val review = entry.value == "completed" || entry.value == "pending"
                    val action = if (review) Modifier.clickable(enabled = !state.identity.busy && !state.busy) {
                        model.activity(entry.key)
                    } else Modifier
                    Surface(Modifier.fillMaxWidth().then(action), shape = FloopelShape.card, color = colors.surfaceContainerLow) {
                        Text(text, Modifier.padding(horizontal = 16.dp, vertical = 15.dp),
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.Normal,
                                letterSpacing = (-0.15).sp, lineHeight = 22.55.sp, lineHeightStyle = lineStyle))
                    }
                }
            }
        } else if (state.identity.busy) Text(s(Res.string.loading))
        if (state.identity.completed) FloopelButton(s(Res.string.passport), { model.open(TravelerRoute(Destination.PASSPORT)) }, Modifier.fillMaxWidth())
    }
}

@Composable
internal fun QuestActivity(state: TravelerState, model: TravelerViewModel, reduceMotion: Boolean = true,
    renderer: TravelerMapRenderer? = null,
    locationStatus: () -> com.floopel.feature.traveler.TravelerMapLocationStatus = {
        com.floopel.feature.traveler.TravelerMapLocationStatus.UNAVAILABLE
    }) {
    DisposableEffect(model, state.identity.generation, state.route.id, state.route.extra) {
        onDispose { model.stopLocationEvidence() }
    }
    if (state.expiredParticipation()) {
        ParticipationExpired(model)
        return
    }
    state.completedQuest()?.let { QuestCompletionContent(state, it, model, reduceMotion); return }
    state.pausedParticipation()?.let { PausedParticipation(it, model); return }
    val question = state.identity.question?.takeIf { it.id == state.route.id }
    val submittedAnswer = state.identity.submittedAnswer
    var answer by rememberSaveable(state.identity.generation, state.identity.running?.id, question?.id) {
        mutableStateOf(submittedAnswer.orEmpty())
    }
    LaunchedEffect(submittedAnswer) {
        if (submittedAnswer != null) answer = submittedAnswer
    }
    val shownAnswer = if (state.identity.busy) submittedAnswer ?: answer else answer
    var editingAgain by rememberSaveable(state.identity.generation, state.route.extra, state.route.id, submittedAnswer) {
        mutableStateOf(false)
    }
    LaunchedEffect(state.identity.busy, state.identity.answerOutcome) {
        if (state.identity.busy || state.identity.answerOutcome == null) editingAgain = false
    }
    if (question?.kind == QuestActivityKind.QUESTION && !editingAgain && !state.identity.busy &&
        state.identity.failure == null && state.identity.answerOutcome == "incorrect" && submittedAnswer != null &&
        (question.participationId == null || question.participationId == state.route.extra)) {
        IncorrectAnswer(question.options.isEmpty(), submittedAnswer, state.identity.explanation) { editingAgain = true }
        return
    }
    var retryAllowed by remember(state.identity.retryAtMillis) { mutableStateOf(state.identity.retryAtMillis <= kotlin.time.Clock.System.now().toEpochMilliseconds()) }
    LaunchedEffect(state.identity.retryAtMillis) {
        val remaining = (state.identity.retryAtMillis - kotlin.time.Clock.System.now().toEpochMilliseconds()).coerceAtLeast(0)
        if (remaining > 0) kotlinx.coroutines.delay(remaining)
        retryAllowed = true
    }
    if (question?.kind == QuestActivityKind.GPS && state.identity.gpsOutcome == null &&
        state.activityContext()?.running?.steps?.get(question.id) == "completed") {
        ActionFeedback(s(Res.string.gps_step_complete), s(Res.string.gps_progress_updated)) {
            FloopelButton(s(Res.string.quest_progress), model::back, Modifier.fillMaxWidth(), inset = false)
        }
        return
    }
    if (question?.kind == QuestActivityKind.GPS &&
        (question.participationId == null || question.participationId == state.route.extra) &&
        (state.identity.gpsCollecting || state.identity.gpsReady || state.identity.gpsOutcome != null ||
            state.identity.gpsSubmissionPending || state.identity.locationUnavailable)) {
        if (state.identity.locationUnavailable && state.identity.failure?.code == "LOCATION_DENIED" &&
            !state.identity.gpsSubmissionPending && !state.identity.gpsReady) {
            ActionFeedback(s(Res.string.map_denied), s(Res.string.gps_denied_explanation)) {
                FloopelButton(s(Res.string.retry), { model.gps() }, Modifier.fillMaxWidth().testTag("quest-gps-collect"),
                    enabled = state.identity.executionConfigured && !state.identity.busy && retryAllowed &&
                        !state.identity.gpsCollectionBlocked, inset = false)
            }
        } else GpsEvidence(state, model, renderer, retryAllowed)
        return
    }
    if (question?.kind == QuestActivityKind.GPS && question.participationId == state.route.extra &&
        state.identity.executionConfigured && !state.identity.gpsCollectionBlocked &&
        locationStatus() == com.floopel.feature.traveler.TravelerMapLocationStatus.PERMISSION_REQUIRED) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            StatusTitle(s(Res.string.gps_ask_title))
            Text(s(Res.string.gps_ask_explanation), style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.24).sp,
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
            FloopelButton(s(Res.string.gps_ask_allow), { model.gps() },
                Modifier.fillMaxWidth().testTag("quest-gps-collect"), inset = false,
                enabled = !state.identity.busy && retryAllowed)
            FloopelButton(s(Res.string.near_decline), model::back, Modifier.fillMaxWidth(), secondary = true, inset = false)
        }
        return
    }
    val context = state.activityContext()
    val quiz = context != null && question?.kind == QuestActivityKind.QUESTION
    val written = quiz && question?.options?.isEmpty() == true
    val input = remember { FocusRequester() }
    var focused by remember(state.route) { mutableStateOf(false) }
    val reviewing = written && shownAnswer.isNotBlank() && !focused && !state.identity.busy
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
        .padding(top = if (quiz) 12.dp else 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(if (quiz) 14.dp else 16.dp)) {
        if (question == null) {
            if (state.identity.busy) Text(s(Res.string.loading))
            else FloopelButton(s(Res.string.retry), model::refresh, Modifier.testTag("quest-activity-retry"))
            return@Column
        }
        val spot = context?.question?.spotId?.let { id ->
            state.questSpots[id]?.takeIf { it.failure == null }?.value
                ?.takeIf { it.id == id && it.kind == CatalogKind.SPOT }
        }
        if (quiz && context != null) {
            if (written) {
                val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
                Text(context.running.title.uppercase(), Modifier.testTag("quest-activity-context"),
                    style = MaterialTheme.typography.labelMedium.copy(lineHeightStyle = lines),
                    fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.72.sp,
                    color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                if (!reviewing && spot != null) QuestionSpot(spot) { model.openEntry(spot) }
                Text(question.title, style = MaterialTheme.typography.titleLarge.copy(lineHeightStyle = lines),
                    fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 24.sp, letterSpacing = (-0.5).sp)
                RichBody(question.instructions, MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.24).sp, lineHeightStyle = lines))
            } else {
                Column(Modifier.testTag("quest-activity-context"), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    RichBody(question.instructions.ifBlank { question.title }, MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 24.sp))
                    val running = context.running
                    val count = s(Res.string.quest_step_progress, running.completed, running.total)
                    val finished = running.steps.entries.singleOrNull { it.value == "completed" }
                        ?.takeIf { running.completed == 1 && it.key != question.id && running.steps[question.id] == "available" }
                        ?.let { running.stepTitles[it.key]?.takeIf(String::isNotBlank) }
                    Body(if (finished == null) running.title + " · " + count
                        else s(Res.string.quest_step_after_completion, count, finished))
                }
            }
        } else {
            context?.let {
                Column(Modifier.fillMaxWidth().testTag("quest-activity-context"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(it.running.title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 21.6.sp))
                    FloopelLabeledProgressIndicator(it.running.completed.toFloat() / it.running.total,
                        s(Res.string.quest_progress_count, it.running.completed, it.running.total), compact = true)
                }
                Text(s(Res.string.quest_activity_ordinal, it.ordinal.toString().padStart(2, '0'), it.running.total),
                    Modifier.testTag("quest-activity-ordinal"), style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 12.sp, lineHeight = 16.2.sp), color = MaterialTheme.colorScheme.primary)
            }
            Text(question.title, style = MaterialTheme.typography.headlineMedium)
            if (spot != null) CatalogCard(spot, { model.openEntry(spot) }, Modifier.testTag("quest-activity-spot"), framed = false)
            RichBody(question.instructions, MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 17.55.sp))
        }
        if (question.kind == QuestActivityKind.GPS) {
            Surface(shape = FloopelShape.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(s(Res.string.quest_location_required), style = MaterialTheme.typography.titleMedium)
                    Text(s(Res.string.quest_location_required_body), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 18.9.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            FloopelButton(s(Res.string.quest_start_verification), { model.gps() },
                Modifier.fillMaxWidth().testTag("quest-gps-collect"), inset = false,
                enabled = state.identity.executionConfigured && !state.identity.busy && !state.identity.gpsCollectionBlocked &&
                    retryAllowed && (question.participationId == null || question.participationId == state.route.extra))
        } else if (question.kind == QuestActivityKind.QUESTION) {
            if (question.options.isNotEmpty()) {
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    question.options.forEach { (id, label) ->
                        FloopelButton(label, { answer = id }, Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .testTag("quest-answer-option-$id").semantics { selected = shownAnswer == id; role = Role.RadioButton },
                            secondary = shownAnswer != id, enabled = !state.identity.busy, inset = false)
                    }
                }
            } else JournalTextArea(shownAnswer, { if (!state.identity.busy) answer = it },
                Modifier.fillMaxWidth().focusRequester(input).onFocusChanged { focused = it.hasFocus }
                    .testTag("quest-answer-input"), enabled = !state.identity.busy, label = s(Res.string.quest_your_answer))
            if (written && answer.isBlank()) {
                FloopelButton(s(Res.string.quest_fill_answer), { input.requestFocus() },
                    Modifier.fillMaxWidth().testTag("quest-enter-answer"), inset = false, enabled = !state.identity.busy)
            } else {
                val canSubmit = answer.isNotBlank() && !state.identity.busy && state.identity.executionConfigured
                FloopelButton(s(Res.string.quest_submit), { model.answer(answer) },
                    Modifier.fillMaxWidth().testTag("quest-answer-submit"), inset = false,
                    colors = questActionColors(reviewing && canSubmit), enabled = canSubmit)
            }
            // Only completed steps are retained by the server. Never leave with an unsent choice or text.
            if (answer.isEmpty() && submittedAnswer == null && context?.running?.status == "active" &&
                (written || context.running.completed > 0) && context.running.steps[question.id] == "available" &&
                state.identity.signedIn && state.identity.failure == null && !state.identity.completed) {
                FloopelButton(s(if (written) Res.string.quest_continue_later else Res.string.quest_resume_later),
                    { model.tab(Destination.HOME) }, Modifier.fillMaxWidth().testTag("quest-continue-later"),
                    secondary = true, inset = false, enabled = !state.busy && !state.identity.busy)
            }
            if (reviewing) FloopelButton(s(Res.string.quest_edit_answer), { input.requestFocus() },
                Modifier.fillMaxWidth().testTag("quest-answer-edit"), secondary = true, inset = false)
        } else InfoCard(s(Res.string.error_unavailable))
        state.identity.answerOutcome?.takeIf {
            !editingAgain && !state.identity.busy && (submittedAnswer == null || answer == submittedAnswer)
        }?.let { outcome ->
            InfoCard(s(if (outcome == "correct" || outcome == "accepted") Res.string.quest_result_correct else Res.string.quest_result_incorrect))
            state.identity.explanation?.let { Text(it) }
            FloopelButton(s(Res.string.quest_progress), model::back, Modifier.fillMaxWidth(), secondary = true)
        }
        if (state.identity.completed) InfoCard(s(Res.string.quest_complete_body))
    }
}


@Composable
private fun QuestionSpot(spot: CatalogEntry, open: () -> Unit) {
    val target = Modifier.fillMaxWidth().testTag("quest-activity-spot")
    if (spot.coverUrl.isNullOrBlank()) {
        TextButton(open, target) { Text(s(Res.string.quest_view_activity_spot)) }
    } else {
        Media(spot.coverUrl, target.aspectRatio(360f / 152f).clip(FloopelShape.publicationCover)
            .clickable(role = Role.Button, onClick = open), s(Res.string.quest_view_activity_spot))
    }
}

@Composable
internal fun TravelerState.activityToolbarLabel(): String? {
    completedQuest()?.let {
        if (it.mode == "group" && !rewardRevoked(it) && !rewardNeedsSync(it)) return it.title.takeIf(String::isNotBlank)
    }
    val context = activityContext() ?: return null
    if (context.question.kind != QuestActivityKind.QUESTION || completedQuest() != null ||
        expiredParticipation() || pausedParticipation() != null) return null
    return if (context.question.options.isEmpty()) {
        s(Res.string.quest_question_ordinal, context.ordinal, context.running.total)
    } else context.question.title
}

@Composable
private fun GpsEvidence(state: TravelerState, model: TravelerViewModel, renderer: TravelerMapRenderer?, retryAllowed: Boolean) {
    val proof = state.identity
    val enabled = !proof.busy && retryAllowed && !proof.gpsCollectionBlocked
    val spot = state.activityContext()?.question?.spotId?.let { id ->
        state.questSpots[id]?.takeIf { it.failure == null && !it.loading }?.value
            ?.takeIf { it.kind == CatalogKind.SPOT && it.id == id }
    }
    if (proof.gpsOutcome == "verified") {
        val detail = spot?.title?.takeIf(String::isNotBlank)?.let { s(Res.string.quest_verified_at, it) }
        ActionFeedback(s(Res.string.gps_verified_title), detail ?: s(Res.string.quest_gps_verified), caution = false,
            bodyTracking = (-0.24).sp, bodyInset = 14.dp) {
            FloopelButton(s(Res.string.quest_catalog_again), { model.open(TravelerRoute(Destination.QUESTS)) },
                Modifier.fillMaxWidth().testTag("gps-to-catalog"), inset = false, enabled = !proof.busy)
        }
        return
    }
    if (!proof.gpsSubmissionPending && !proof.gpsReady && !proof.gpsCollecting &&
        (proof.locationUnavailable || proof.gpsOutcome in setOf("expired", "rejected"))) {
        val expired = proof.gpsOutcome == "expired"
        val rejected = proof.gpsOutcome == "rejected"
        val title = when {
            expired -> Res.string.gps_retake
            rejected -> Res.string.gps_not_verified
            else -> Res.string.gps_missing
        }
        val description = when {
            expired -> Res.string.gps_expired_details
            rejected -> Res.string.quest_gps_rejected
            else -> Res.string.gps_not_sent
        }
        StatusSummary(s(title), s(description), if (rejected) s(Res.string.gps_no_reward) else null) {
            FloopelButton(s(if (expired || rejected) Res.string.gps_new else Res.string.retry),
                { model.gps() }, Modifier.fillMaxWidth().testTag("quest-gps-collect"), inset = false,
                enabled = enabled && proof.executionConfigured)
            if (expired || rejected) {
                FloopelButton(s(if (expired) Res.string.cancel else Res.string.gps_catalog),
                    { model.open(TravelerRoute(Destination.QUESTS)) }, Modifier.fillMaxWidth().testTag("gps-to-catalog"),
                    secondary = true, inset = false, enabled = !proof.busy)
            }
        }
        return
    }
    if (proof.gpsSubmissionPending) {
        val disconnected = proof.failure?.status == 0
        val canRetry = proof.gpsRetryAvailable
        StatusSummary(s(if (disconnected) Res.string.search_disconnected else Res.string.gps_wait_title),
            s(if (canRetry) Res.string.gps_still_open else Res.string.quest_gps_pending)) {
            if (canRetry) {
                FloopelButton(s(Res.string.retry), { model.gps(true) },
                    Modifier.fillMaxWidth().testTag("quest-gps-submit"), inset = false, enabled = enabled)
            } else {
                FloopelButton(s(Res.string.gps_check_status), model::checkGpsStatus,
                    Modifier.fillMaxWidth().testTag("quest-gps-check"), inset = false, enabled = enabled)
            }
            FloopelButton(s(Res.string.gps_catalog), { model.open(TravelerRoute(Destination.QUESTS)) },
                Modifier.fillMaxWidth().testTag("gps-to-catalog"), secondary = true, inset = false, enabled = !proof.busy)
        }
        return
    }
    val collecting = proof.gpsCollecting || proof.gpsReady
    val gutter = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (collecting && renderer != null && spot?.geo != null) {
            TravelerMapContent(TravelerMapRequest(TravelerMapCamera("proof-" + spot.id, listOf(spot.geo), 16f),
                listOf(TravelerMapPin(spot.id, spot.title, spot.geo, selected = true)), labels = true),
                renderer, Modifier.fillMaxWidth().height(332.dp), selected = {})
        }
        val title = when {
            proof.gpsCollecting -> Res.string.gps_collect_title
            proof.gpsReady -> Res.string.gps_evidence
            else -> Res.string.gps_not_verified
        }
        Text(s(title), gutter, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            fontSize = 20.sp, lineHeight = 24.sp, letterSpacing = (-0.5).sp)
        val description = when {
            proof.gpsReady -> Res.string.gps_observed
            proof.gpsCollecting -> Res.string.quest_gps_collecting
            else -> Res.string.quest_gps_rejected
        }
        Text(s(description), gutter, style = if (collecting) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium)
        Column(gutter, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (collecting) {
                FloopelButton(s(Res.string.gps_send),
                    { model.gps(true) }, Modifier.fillMaxWidth().testTag("quest-gps-submit"), inset = false,
                    enabled = enabled && proof.gpsReady)
            } else {
                FloopelButton(s(Res.string.gps_new),
                    { model.gps() }, Modifier.fillMaxWidth().testTag("quest-gps-collect"), inset = false,
                    enabled = enabled && proof.executionConfigured)
            }
            FloopelButton(s(if (collecting) Res.string.gps_cancel_capture else Res.string.quest_progress), model::back,
                Modifier.fillMaxWidth(), secondary = true, inset = false, enabled = !proof.busy)
        }
    }
}

@Composable
private fun PausedParticipation(running: QuestRunning, model: TravelerViewModel) {
    StatusSummary(running.title, s(Res.string.quest_paused_details), s(Res.string.quest_saved_progress)) {
        FloopelButton(s(Res.string.quest_catalog_again), { model.open(TravelerRoute(Destination.QUESTS)) },
            Modifier.fillMaxWidth().testTag("paused-to-catalog"), inset = false)
    }
}

@Composable
private fun ParticipationExpired(model: TravelerViewModel) {
    StatusSummary(s(Res.string.quest_expired_title), s(Res.string.quest_expired_detail)) {
        FloopelButton(s(Res.string.quest_catalog_again), { model.open(TravelerRoute(Destination.QUESTS)) },
            Modifier.fillMaxWidth().testTag("expired-to-catalog"), inset = false)
    }
}
