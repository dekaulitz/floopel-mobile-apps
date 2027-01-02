package com.floopel.feature.traveler.presentation.quest

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

/** Figma 04 2823:93277. Current identity and server outcomes stay repository-owned. */
@Composable
internal fun QuestGroupRecoveryScreen(state: TravelerState, model: TravelerViewModel) {
    val recovery = state.questGroupMutationRecovery
    val read = recovery.review
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp)
        .testTag("quest-group-mutation-recovery").semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        recovery.title?.let {
            Text(it, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 22.sp,
                lineHeightStyle = lines, letterSpacing = (-0.24).sp, fontWeight = FontWeight.Bold))
        }
        Text(s(Res.string.quest_group_kind), style = MaterialTheme.typography.bodySmall.copy(
            fontSize = 14.sp, lineHeight = 21.sp, letterSpacing = (-0.21).sp, lineHeightStyle = lines),
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        RecoveryArtwork()
        Text(s(if (read.loading) Res.string.quest_group_recovery_checking else Res.string.quest_group_recovery_unknown),
            Modifier.fillMaxWidth(), style = MaterialTheme.typography.headlineMedium.copy(
                fontSize = 24.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.768).sp,
                textMotion = TextMotion.Animated, lineHeightStyle = lines), textAlign = TextAlign.Center)
        Box(Modifier.fillMaxWidth().heightIn(min = 38.dp), contentAlignment = Alignment.Center) {
            Text(s(if (read.loading) Res.string.quest_group_recovery_checking_body else Res.string.quest_group_recovery_unknown_body),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp,
                    letterSpacing = (-0.195).sp, textMotion = TextMotion.Animated, lineHeightStyle = lines),
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        if (read.failure != null) ErrorPanel(read.failure, model::reviewQuestGroupMutation)
        else if (read.loading) LoadingRows(2, avatar = true)
        else FloopelButton(s(Res.string.quest_group_recovery_review), model::reviewQuestGroupMutation,
            Modifier.fillMaxWidth().testTag("quest-group-recovery-review"), enabled = !state.busy)
    }
    val review = read.value
    val rows = review?.let {
        it.groups.map { group -> (group.questTitle ?: s(Res.string.quest_groups)) + " · ${group.memberCount}/${group.sizeLimit} · " +
            s(if (group.managerProfileId == it.profileId) Res.string.quest_group_manager_role else Res.string.quest_group_member_role) + " · " +
            s(if (group.available) Res.string.trip_active else Res.string.quest_group_unavailable) } +
            it.invitations.map { invitation -> (invitation.username?.trim()?.removePrefix("@")?.takeIf(String::isNotBlank)?.let { "@$it" }
                ?: invitation.questTitle ?: s(Res.string.quest_group_invitations)) + " · " + groupInvitationStatus(invitation.status) }
    }
    if (rows != null && read.failure == null) GroupStatusReview(rows, !state.busy && !read.loading,
        model::startNewQuestGroupAction, model::closeQuestGroupMutationReview)
}

@Composable
private fun RecoveryArtwork() {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().height(239.dp).padding(bottom = 9.dp), contentAlignment = Alignment.BottomCenter) {
        Column(Modifier.size(80.dp, 94.dp).align(Alignment.BottomCenter).offset(y = (-3).dp)
            .border(4.dp, colors.primaryContainer, RoundedCornerShape(13.dp)).padding(start = 16.dp, top = 18.dp)) {
            for (width in listOf(48, 48, 28)) {
                Spacer(Modifier.size(width.dp, 5.dp).background(colors.primaryContainer, CircleShape))
                Spacer(Modifier.height(8.dp))
            }
            Row(Modifier.padding(top = 12.dp, start = 1.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                repeat(3) { i ->
                    Spacer(Modifier.size(9.dp).background(if (i == 2) Color(0xFFFFDE87) else colors.primary, CircleShape))
                }
            }
        }
        var ready by remember { mutableStateOf(false) }
        AsyncImage(Res.getUri("files/quest_group_recheck.svg"), null,
            Modifier.size(133.757.dp, 99.dp).testTag(if (ready) "quest-group-artwork-ready" else "quest-group-artwork-loading"),
            contentScale = ContentScale.Fit, onSuccess = { ready = true })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupStatusReview(rows: List<String>, enabled: Boolean, release: () -> Unit, dismiss: () -> Unit) {
    val title = s(Res.string.quest_group_recovery_title)
    val exit = rememberSheetExit(dismiss)
    ModalBottomSheet(onDismissRequest = exit::hidden, sheetState = exit.state,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { Box(Modifier.fillMaxWidth().height(36.dp), contentAlignment = Alignment.Center) {
            Spacer(Modifier.size(36.dp, 4.dp).background(MaterialTheme.colorScheme.outlineVariant, CircleShape))
        } }) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp)
            .semantics { paneTitle = title }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                .testTag("quest-group-recovery-review-content"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title, Modifier.heightIn(min = 32.dp).wrapContentHeight().semantics { heading() }, style = MaterialTheme.typography.titleLarge,
                    fontSize = 22.sp, lineHeight = 29.sp, letterSpacing = (-0.33).sp, fontWeight = FontWeight.Bold)
                Text(s(Res.string.quest_group_recovery_confirm_body), Modifier.heightIn(min = 108.dp).wrapContentHeight(),
                    style = MaterialTheme.typography.bodyLarge, fontSize = 16.sp, lineHeight = 21.sp, letterSpacing = (-0.24).sp)
                if (rows.isEmpty()) Text(s(Res.string.empty_title))
                rows.forEachIndexed { index, row ->
                    Text(row, Modifier.heightIn(min = if (index == 0) 44.dp else 24.dp).wrapContentHeight(),
                        fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = (-0.225).sp)
                }
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically) {
                TextButton(exit::close, Modifier.weight(1f, fill = false).widthIn(min = 113.dp)) { Text(s(Res.string.back)) }
                TextButton({ exit.finish(release) }, Modifier.weight(1.6f, fill = false).widthIn(min = 189.dp)
                    .testTag("quest-group-recovery-continue"), enabled = enabled) { Text(s(Res.string.mutation_recovery_continue)) }
            }
        }
    }
}

@Composable
internal fun groupInvitationStatus(status: String): String = s(when (status) {
    "pending" -> Res.string.quest_group_invitation_pending
    "accepted" -> Res.string.quest_group_invitation_accepted
    "declined" -> Res.string.quest_group_invitation_declined
    else -> Res.string.quest_group_invitation_cancelled
})
