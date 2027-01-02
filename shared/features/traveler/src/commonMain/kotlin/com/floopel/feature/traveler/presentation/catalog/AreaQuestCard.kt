package com.floopel.feature.traveler.presentation.catalog

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.floopel.core.designsystem.theme.FloopelBrand
import com.floopel.feature.traveler.domain.model.LocationQuest
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.presentation.s
import com.floopel.feature.traveler.resources.*

/** Discovery uses catalog rewards only. Participation progress belongs to Home and Passport. */
@Composable
internal fun AreaQuestCard(quest: LocationQuest, modifier: Modifier, explorer: Boolean, primary: Boolean, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val xp = quest.xp.takeIf { it > 0 }?.let { s(Res.string.quest_awarded_xp, it) }
    val count = quest.activityCount?.takeIf { it > 0 }?.let { s(Res.string.location_activity_count, it) }
    val tag = if (explorer) "explorer-quest" else "location-quest"
    Surface(open, modifier.testTag("$tag-${quest.id}"), shape = RoundedCornerShape(16.dp),
        color = if (primary) FloopelBrand.travelerStartup else if (explorer) colors.primaryContainer else colors.surfaceContainerLow,
        contentColor = if (primary) Color.White else colors.onSurface) {
        Row(Modifier.heightIn(min = if (explorer) 78.dp else 72.dp).padding(horizontal = if (explorer) 13.dp else 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (explorer && primary) {
                Box(Modifier.size(45.dp), contentAlignment = Alignment.Center) {
                    AsyncImage(Res.getUri("files/journal_cup.svg"), null, Modifier.requiredSize(65.dp, 49.dp))
                }
            } else Box(Modifier.size(if (explorer) 45.dp else 40.dp)
                .background(if (primary || explorer) Color.White else colors.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center) {
                JournalIcon(if (explorer) "spot" else "medal", if (explorer) 25.dp else 22.dp,
                    if (primary || explorer) FloopelBrand.travelerStartup else colors.primary)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (explorer) Text(listOfNotNull(s(Res.string.quest_singular).uppercase(), xp).joinToString("  ·  "),
                    style = MaterialTheme.typography.labelSmall, fontSize = 11.sp, lineHeight = 15.sp,
                    color = if (primary) Color.White else colors.primary)
                Text(quest.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (!explorer && (count != null || xp != null)) Text(listOfNotNull(count, xp).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, fontSize = 13.sp, lineHeight = 18.sp,
                    color = if (primary) Color.White else colors.onSurfaceVariant)
            }
            JournalIcon("chevron", 18.dp)
        }
    }
}
