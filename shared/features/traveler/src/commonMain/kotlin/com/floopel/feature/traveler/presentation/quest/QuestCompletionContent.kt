package com.floopel.feature.traveler.presentation.quest

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.component.FloopelNavigationIconButton
import com.floopel.core.designsystem.component.FloopelTopBar
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.FloopelCatalogTypography
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.resources.*

private fun TravelerState.verifiedAnswerQuestion() = activityContext()?.question?.takeIf {
    it.kind == QuestActivityKind.QUESTION && identity.answerOutcome == "correct"
}

/** The journal answer receipt, group summary and pending rewards keep their own toolbar. */
internal fun TravelerState.isPersonalCelebration(): Boolean = completedQuest()?.let {
    it.mode != "group" && confirmedReward(it) != null && verifiedAnswerQuestion() == null
} == true

@Composable
internal fun QuestCelebrationToolbar(back: (() -> Unit)?, enabled: Boolean) {
    FloopelTopBar(s(Res.string.quest_complete_title), Modifier.testTag("traveler-top-bar"),
        titleStyle = FloopelCatalogTypography.toolbar.copy(
            fontFamily = FontFamily.SansSerif, fontSize = 20.sp, lineHeight = 27.sp,
            fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
        minimumHeight = 56.dp,
        contentPadding = PaddingValues(start = 12.dp, top = 4.dp, end = 32.dp, bottom = 4.dp),
        navigationIcon = if (back == null) null else { {
            FloopelNavigationIconButton(back, Modifier.size(48.dp), enabled = enabled,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant) {
                JournalIcon("nav_back", 24.dp, description = s(Res.string.back))
            }
        } })
}

/** Figma 220:3121. Reward facts come only from the matching, granted mutation receipt. */
@Composable
internal fun QuestCompletionContent(state: TravelerState, running: QuestRunning, model: TravelerViewModel, reduceMotion: Boolean) {
    state.revokedReceipt(running)?.let { receipt ->
        val detail = when {
            receipt.xp <= 0 -> s(Res.string.quest_revoked_detail)
            receipt.badge != null && receipt.badgeEffect in setOf("granted", "revoked") ->
                s(Res.string.quest_revoked_badge_xp, receipt.xp)
            else -> s(Res.string.quest_revoked_xp, receipt.xp)
        }
        StatusSummary(s(Res.string.quest_revoked_title), detail) {
            FloopelButton(s(Res.string.quest_reward_passport), { model.open(TravelerRoute(Destination.PASSPORT, receipt.completionId)) },
                Modifier.fillMaxWidth().testTag("revoked-to-passport"), inset = false)
        }
        return
    }
    if (state.rewardNeedsSync(running)) {
        val answered = state.activityContext()?.question?.kind == QuestActivityKind.QUESTION
        StatusSummary(s(if (answered) Res.string.quest_sync_accepted else Res.string.quest_complete_title),
            s(Res.string.quest_sync_status), s(if (answered) Res.string.quest_sync_body else Res.string.quest_sync_visit_body)) {
            FloopelButton(s(Res.string.quest_sync_check), model::checkRewardProgress,
                Modifier.fillMaxWidth().testTag("quest-reward-check"), inset = false,
                enabled = !state.syncingReward && !state.busy && !state.identity.busy)
        }
        return
    }
    val reward = state.confirmedReward(running)
    if (running.mode == "group") {
        StatusSummary(s(Res.string.quest_progress_count, running.completed, running.total),
            reward?.let { s(Res.string.quest_group_reward_received, it.xp) } ?: s(Res.string.quest_complete_body),
            modifier = Modifier.testTag("quest-completion"), headingModifier = Modifier.testTag("quest-completion-heading")) {
            FloopelButton(s(Res.string.quest_view_groups), { model.open(TravelerRoute(Destination.QUEST_GROUPS)) },
                Modifier.fillMaxWidth().testTag("quest-completion-groups"), inset = false)
            FloopelButton(s(Res.string.passport), { model.open(TravelerRoute(Destination.PASSPORT)) },
                Modifier.fillMaxWidth().testTag("quest-completion-summary"), secondary = true, inset = false)
        }
        return
    }
    val question = state.verifiedAnswerQuestion()
    if (reward != null && question != null) {
        val answer = state.identity.submittedAnswer?.takeIf { it.isNotBlank() }?.let { value ->
            if (question.options.isEmpty()) value else question.options.firstOrNull { it.first == value }?.second
        }
        VerifiedAnswer(running, reward, answer, model, reduceMotion)
        return
    }
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    val xpOnly = reward?.badgeEffect == "none" && reward.badge == null
    val owned = reward?.badgeEffect == "already_owned" && reward.badge != null
    val continueToCatalog = xpOnly || owned
    BoxWithConstraints(Modifier.fillMaxSize().testTag("quest-completion")) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight)
            .padding(start = 20.dp, end = 20.dp, top = if (reward == null) 16.dp else 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
            Column(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                var replay by remember(running.id) { mutableIntStateOf(0) }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    key(running.id, reward?.activityId, replay) {
                        QuestCelebrationArt(reduceMotion || reward == null)
                    }
                    if (reward != null && !reduceMotion) MedalReplay(Modifier.size(128.dp)) { replay++ }
                }
                Text(s(if (reward == null) Res.string.quest_complete_title else Res.string.quest_celebration_title),
                    Modifier.fillMaxWidth().testTag("quest-completion-heading"), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.headlineMedium.copy(lineHeightStyle = lines, fontSize = 30.sp, lineHeight = 40.5.sp, fontWeight = FontWeight.Bold))
                Text(running.title, Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleLarge.copy(lineHeightStyle = lines, fontSize = 20.sp, lineHeight = 27.sp, fontWeight = FontWeight.Medium))
                Text(if (reward == null) s(Res.string.quest_progress_count, running.completed, running.total)
                    else when (running.total) {
                        1 -> s(Res.string.quest_celebration_single)
                        4 -> s(Res.string.quest_celebration_four)
                        else -> s(Res.string.quest_celebration_count, running.total)
                    }, Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeightStyle = lines, fontSize = 14.sp, lineHeight = 18.9.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (reward != null) Surface(Modifier.fillMaxWidth().testTag("quest-completion-reward"), shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(s(Res.string.quest_awarded_xp, reward.xp), Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.headlineLarge.copy(lineHeightStyle = lines, fontSize = 32.sp, lineHeight = 43.2.sp, fontWeight = FontWeight.Bold))
                    if (xpOnly) Text(s(Res.string.quest_xp_only), Modifier.fillMaxWidth().testTag("quest-xp-only"),
                        textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium.copy(
                            lineHeightStyle = lines, fontSize = 14.sp, lineHeight = 18.9.sp, fontWeight = FontWeight.Normal))
                    reward.badge?.takeIf { reward.badgeEffect in setOf("granted", "already_owned") }?.let { badge ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            badge.imageUrl?.takeIf { it.isNotBlank() }?.let { url ->
                                AsyncImage(url, null, Modifier.size(48.dp, 56.dp).testTag("quest-reward-badge"), contentScale = ContentScale.Fit)
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(s(if (reward.badgeEffect == "granted") Res.string.quest_new_badge else Res.string.quest_owned_badge),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 14.85.sp, fontWeight = FontWeight.Medium))
                                Text(badge.name, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, lineHeight = 20.25.sp))
                            }
                        }
                    }
                }
            }
            CelebrationAction(s(if (continueToCatalog) Res.string.trip_action_continue else Res.string.quest_view_summary),
                Modifier.testTag("quest-completion-summary")) {
                model.open(TravelerRoute(if (continueToCatalog) Destination.QUESTS else Destination.PASSPORT))
            }
            CelebrationAction(s(Res.string.quest_explore_others), Modifier.testTag("quest-completion-others"), secondary = true) {
                model.open(TravelerRoute(Destination.QUESTS))
            }
        }
    }
}

/** Center the action on the medal while keeping the touch target independent of its animation. */
@Composable
private fun MedalReplay(modifier: Modifier, onReplay: () -> Unit) {
    val label = s(Res.string.quest_replay_animation)
    Box(modifier.clip(CircleShape).testTag("quest-replay-animation")
        .clickable(role = Role.Button, onClick = onReplay)
        .semantics { contentDescription = label })
}

@Composable
private fun CelebrationAction(label: String, modifier: Modifier, secondary: Boolean = false, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Button(onClick = open, modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = RoundedCornerShape(24.dp),
        colors = if (secondary) ButtonDefaults.buttonColors(containerColor = colors.surfaceContainerLow,
            contentColor = colors.primary) else ButtonDefaults.buttonColors()) {
        Text(label, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge.copy(
            fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 18.9.sp))
    }
}

@Composable
private fun VerifiedAnswer(running: QuestRunning, reward: QuestCompletionReward, answer: String?,
    model: TravelerViewModel, reduceMotion: Boolean) {
    val colors = MaterialTheme.colorScheme
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    val badge = reward.badge?.takeIf { reward.badgeEffect in setOf("granted", "already_owned") }
    val progress = s(Res.string.quest_progress_count, running.completed, running.total)
    var replay by remember(reward.completionId) { mutableIntStateOf(0) }
    var celebrating by remember(reward.completionId, replay) { mutableStateOf(!reduceMotion) }
    Column(Modifier.fillMaxSize().testTag("quest-completion").verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Surface(Modifier.fillMaxWidth().testTag("quest-completion-reward"),
            shape = RoundedCornerShape(24.dp), color = colors.primary, contentColor = colors.onPrimary) {
            Box(contentAlignment = Alignment.Center) {
                Column(Modifier.fillMaxWidth().heightIn(min = 265.dp).padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
                    Box(Modifier.fillMaxWidth().height(100.dp), contentAlignment = Alignment.Center) {
                        if (celebrating && !reduceMotion) {
                            Box(Modifier.wrapContentSize(unbounded = true).graphicsLayer { scaleX = .55f; scaleY = .55f }) {
                                key(reward.completionId, replay) {
                                    QuestCelebrationArt(false, compact = true) { celebrating = false }
                                }
                            }
                        } else {
                            AsyncImage(badge?.imageUrl?.takeIf(String::isNotBlank) ?: Res.getUri("files/quest_confirmed_badge.svg"),
                                null, Modifier.size(86.dp, 100.dp).testTag("quest-settled-medal"), contentScale = ContentScale.Fit)
                        }
                        if (!reduceMotion) MedalReplay(Modifier.size(86.dp, 100.dp)) { replay++ }
                    }
                    Text(s(Res.string.quest_awarded_xp, reward.xp), fontWeight = FontWeight.Bold,
                        fontSize = 28.sp, lineHeight = 31.sp, letterSpacing = (-0.42).sp,
                        style = MaterialTheme.typography.titleLarge.copy(lineHeightStyle = lines))
                    badge?.let {
                        Text(it.name, textAlign = TextAlign.Center, fontWeight = FontWeight.Medium, fontSize = 16.sp,
                            lineHeight = 21.sp, letterSpacing = (-0.24).sp,
                            style = MaterialTheme.typography.bodyLarge.copy(lineHeightStyle = lines))
                    }
                }
            }
        }
        StatusHeading(s(Res.string.quest_answer_correct), answer?.let { s(Res.string.quest_answer_verified, it) }
            ?: running.title, Modifier.testTag("quest-completion-heading"))
        Surface(Modifier.fillMaxWidth(), shape = FloopelShape.publicationCover, color = colors.primaryContainer) {
            Text(s(Res.string.quest_progress_reward_confirmed, progress), Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodyMedium.copy(lineHeightStyle = lines), fontWeight = FontWeight.Normal,
                fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = (-0.15).sp, color = colors.tertiary)
        }
        FloopelButton(s(Res.string.quest_reward_passport), { model.open(TravelerRoute(Destination.PASSPORT)) },
            Modifier.fillMaxWidth().testTag("quest-completion-summary"), inset = false)
        FloopelButton(s(Res.string.notification_home), { model.tab(Destination.HOME) },
            Modifier.fillMaxWidth().testTag("quest-completion-home"), secondary = true, inset = false)
    }
}

private val cssEaseOut = CubicBezierEasing(0f, 0f, .58f, 1f)
private val cssEaseIn = CubicBezierEasing(.42f, 0f, 1f, 1f)
private val cssEaseInOut = CubicBezierEasing(.42f, 0f, .58f, 1f)
private fun interpolate(time: Float, fromTime: Float, toTime: Float, from: Float, to: Float, easing: Easing = LinearEasing): Float =
    from + (to - from) * easing.transform(((time - fromTime) / (toTime - fromTime)).coerceIn(0f, 1f))

private data class Confetti(val x: Float, val y: Float, val round: Boolean, val designAngle: Float, val fromX: Float, val fromY: Float)
// Figma 220:3215..3226; fixed artwork coordinates, not generated/random particles.
private val confetti = listOf(
    Confetti(45.5f, 86.5f, true, 0f, 63.700001f, 0f),
    Confetti(40.548f, 48.477f, false, -29f, 68.1129f, 25.35f),
    Confetti(97.837f, 26.3045f, false, -58f, 31.85f, 37.715408f),
    Confetti(143.6785f, 1.6885f, true, -87f, 0f, 50.700001f),
    Confetti(193.748f, 19.8765f, false, -116f, -31.85f, 37.715408f),
    Confetti(246.466f, 37.2385f, false, -145f, -68.1129f, 25.35f),
    Confetti(234.8865f, 79.1565f, true, -174f, -63.700001f, 0f),
    Confetti(239.951f, 116.99f, false, 157f, -68.1129f, -25.35f),
    Confetti(182.341f, 138.992f, false, 128f, -31.85f, -37.715405f),
    Confetti(135.9945f, 163.9045f, true, 99f, 0f, -50.700001f),
    Confetti(85.743f, 145.5925f, false, 70f, 31.85f, -37.715405f),
    Confetti(32.831f, 128.546f, false, 41f, 68.1129f, -25.35f))

@Composable
internal fun QuestCelebrationArt(reduceMotion: Boolean, compact: Boolean = false, onFinished: () -> Unit = {}) {
    val timeline = remember(reduceMotion) { Animatable(0f) }
    LaunchedEffect(timeline) {
        if (!reduceMotion) timeline.animateTo(1400f, tween(1400, easing = LinearEasing))
        onFinished()
    }
    val time = timeline.value
    Box(Modifier.size(280.dp, 188.dp).testTag("quest-celebration-art")) {
        AsyncImage(Res.getUri("files/quest_completion_halo.svg"), null,
            Modifier.offset(48.dp, 2.dp).size(184.dp).testTag("quest-celebration-halo").graphicsLayer {
                val scale = if (reduceMotion) 1f else if (time < 480) interpolate(time, 0f, 480f, .6f, 1.12f, cssEaseOut)
                    else interpolate(time, 480f, 800f, 1.12f, 1f, cssEaseInOut)
                scaleX = scale; scaleY = scale; alpha = if (reduceMotion) 1f else interpolate(time, 0f, 250f, 0f, 1f, cssEaseOut)
            }, contentScale = ContentScale.Fit)
        Box(Modifier.offset(76.dp, 30.dp).size(128.dp).graphicsLayer {
            val scale = when { reduceMotion -> 1f; time < 380 -> interpolate(time, 0f, 380f, .12f, 1.12f, cssEaseOut)
                time < 540 -> interpolate(time, 380f, 540f, 1.12f, .96f, cssEaseInOut)
                else -> interpolate(time, 540f, 720f, .96f, 1f, cssEaseOut) }
            scaleX = scale; scaleY = scale
            rotationZ = when { reduceMotion -> 0f; time < 270 -> interpolate(time, 0f, 270f, 0f, 10f, cssEaseOut)
                time < 430 -> interpolate(time, 270f, 430f, 10f, -8f, cssEaseInOut)
                time < 580 -> interpolate(time, 430f, 580f, -8f, 3f, cssEaseInOut)
                else -> interpolate(time, 580f, 800f, 3f, 0f, cssEaseOut) }
            alpha = if (reduceMotion) 1f else interpolate(time, 0f, 120f, 0f, 1f, cssEaseOut)
        }.background(MaterialTheme.colorScheme.tertiaryContainer, CircleShape), Alignment.Center) {
            Icon(FloopelIcons.WorkspacePremium, null, Modifier.size(if (compact) 44.dp else 24.dp), tint = MaterialTheme.colorScheme.onTertiaryContainer)
        }
        if (reduceMotion) return@Box
        confetti.forEach { piece ->
            val width = if (piece.round) 7f else 5f; val height = if (piece.round) 7f else 13f
            Box(Modifier.offset((piece.x - width / 2).dp, (piece.y - height / 2).dp).size(width.dp, height.dp).graphicsLayer {
                rotationZ = piece.designAngle + interpolate(time, 0f, 1400f, 30f, -30f, cssEaseInOut)
                translationX = interpolate(time, 0f, 700f, piece.fromX, 0f, cssEaseOut).dp.toPx()
                translationY = (if (time < 700) interpolate(time, 0f, 700f, piece.fromY, -18f, cssEaseOut)
                    else interpolate(time, 700f, 1350f, -18f, 0f, cssEaseIn)).dp.toPx()
                alpha = if (time < 850) interpolate(time, 0f, 160f, 0f, 1f, cssEaseOut)
                    else interpolate(time, 850f, 1400f, 1f, .8f, cssEaseOut)
            }.background(if (piece.round) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primary,
                RoundedCornerShape(if (piece.round) 3.dp else 1.dp)))
        }
    }
}
