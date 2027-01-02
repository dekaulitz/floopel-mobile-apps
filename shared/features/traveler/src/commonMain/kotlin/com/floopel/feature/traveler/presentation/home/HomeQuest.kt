package com.floopel.feature.traveler.presentation.home

import com.floopel.feature.traveler.presentation.afterSheetHide
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import com.floopel.feature.traveler.presentation.JournalActionSheet
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.theme.FloopelBrand
import com.floopel.core.designsystem.theme.FloopelSpace
import com.floopel.feature.traveler.domain.model.QuestRunning
import com.floopel.feature.traveler.presentation.s
import com.floopel.feature.traveler.resources.*

@Composable
internal fun HomeQuests(quests: List<QuestRunning>, onResume: (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scroll = rememberLazyListState()
        val width = maxWidth - if (quests.size == 1) 40.dp else 80.dp
        LazyRow(Modifier.fillMaxWidth().testTag("home-quests"), state = scroll,
            flingBehavior = rememberSnapFlingBehavior(scroll, SnapPosition.Start),
            horizontalArrangement = Arrangement.spacedBy(FloopelSpace.medium),
            contentPadding = PaddingValues(horizontal = FloopelSpace.gutter)) {
            items(quests, key = { it.id }) { quest ->
                HomeQuest(quest, Modifier.width(width)) { onResume(quest.id) }
            }
        }
    }
}

@Composable
private fun HomeQuest(quest: QuestRunning, modifier: Modifier, onResume: () -> Unit) {
    val available = quest.executionStatus == "available"
    var showStatus by remember(quest.id, available) { mutableStateOf(false) }
    if (showStatus) JournalActionSheet(s(Res.string.home_paused_title), { showStatus = false }, footer = {
        FloopelButton(s(Res.string.close), afterSheetHide { showStatus = false }, Modifier.fillMaxWidth().testTag("quest-status-close"), inset = false)
    }) {
        val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(quest.title, style = MaterialTheme.typography.titleMedium.copy(lineHeightStyle = lines),
                fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.27).sp)
            if (quest.total > 0 && quest.completed in 0..quest.total) {
                Text(s(Res.string.home_activity_count, quest.completed, quest.total),
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeightStyle = lines), fontSize = 15.sp, lineHeight = 20.sp,
                    letterSpacing = (-0.15).sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(s(Res.string.home_paused_body), Modifier.testTag("home-quest-status"),
            style = MaterialTheme.typography.bodyLarge.copy(lineHeightStyle = lines), fontSize = 16.sp, lineHeight = 22.sp,
            letterSpacing = (-0.24).sp)
    }
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    val progressStyle = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp, lineHeight = 20.sp,
        letterSpacing = (-0.15).sp, lineHeightStyle = lines)
    Surface({ if (available) onResume() else showStatus = true }, modifier = modifier.testTag("home-quest-${quest.id}"),
        shape = RoundedCornerShape(18.dp), color = FloopelBrand.travelerStartup, contentColor = Color.White) {
        Row(Modifier.heightIn(min = 124.dp).padding(start = FloopelSpace.large, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Column(Modifier.weight(1f).padding(vertical = FloopelSpace.medium), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(s(Res.string.home_running), style = MaterialTheme.typography.labelMedium.copy(lineHeightStyle = lines),
                    fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Bold)
                Text(quest.title, style = MaterialTheme.typography.titleMedium.copy(lineHeightStyle = lines),
                    fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp, letterSpacing = (-0.27).sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                val progress = if (quest.total > 0 && quest.completed in 0..quest.total)
                    s(if (available) Res.string.home_activity_count else Res.string.home_short_progress,
                        quest.completed, quest.total) else null
                val status = listOfNotNull(progress, if (available) null else s(Res.string.home_paused)).joinToString(" · ")
                if (status.isNotEmpty()) Text(status, style = progressStyle, fontWeight = FontWeight.Normal)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(s(if (available) Res.string.home_resume else Res.string.home_status), Modifier.weight(1f, fill = false),
                        style = progressStyle, fontWeight = FontWeight.SemiBold)
                    JournalIcon("chevron", 15.dp, Color.White)
                }
            }
            AsyncImage(Res.getUri("files/journal_cup.svg"), null, Modifier.heightIn(max = 77.dp)
                .fillMaxWidth(.34f).aspectRatio(102f / 77.273f), contentScale = ContentScale.Fit)
        }
    }
}
