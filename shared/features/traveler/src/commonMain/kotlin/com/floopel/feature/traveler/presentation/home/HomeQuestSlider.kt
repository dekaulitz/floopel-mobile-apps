package com.floopel.feature.traveler.presentation.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.FloopelCatalogSectionTitle
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

/** Figma Home 9:293 / 302:4984, with current owner admission facts rather than invented state. */
@Composable
internal fun HomeQuestSlider(state: TravelerState, model: TravelerViewModel) {
    Column(Modifier.fillMaxWidth().testTag("home-quests"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FloopelCatalogSectionTitle(s(Res.string.quests_for_you), s(Res.string.see_all)) { model.open(TravelerRoute(Destination.QUESTS)) }
        ReadContent(state.home.quests, model::refresh) { page ->
            if (page.items.isEmpty()) EmptyContent()
            LazyRow(Modifier.fillMaxWidth().testTag("home-quest-slider"), contentPadding = PaddingValues(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(page.items.distinctBy { it.id }, key = { it.id }) { item ->
                    val quest = item.card
                    Surface(onClick = { model.open(TravelerRoute(Destination.QUEST, quest.slug)) },
                        modifier = Modifier.width(304.dp).testTag("home-quest-" + quest.id),
                        shape = FloopelShape.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Media(quest.badgeUrl, Modifier.size(44.dp, 51.333.dp).testTag("home-quest-badge-" + quest.id),
                                description = quest.badgeName, placeholderIcon = FloopelIcons.EmojiEvents, contentScale = ContentScale.Fit)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(quest.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.25.sp, fontWeight = FontWeight.Medium))
                                val context = (quest.locations.map { it.name } + s(Res.string.home_quest_activities, quest.activityCount)).joinToString(" · ")
                                Text(context, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.2.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                val status = when (item.isTaken) {
                                    false -> s(Res.string.quest_catalog_not_taken)
                                    true -> s(Res.string.quest_catalog_taken)
                                    null -> null
                                }
                                Text(listOfNotNull(s(Res.string.home_quest_preview), status).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, lineHeight = 14.85.sp),
                                    color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}
