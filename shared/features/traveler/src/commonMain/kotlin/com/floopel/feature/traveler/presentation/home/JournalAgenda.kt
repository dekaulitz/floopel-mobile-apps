package com.floopel.feature.traveler.presentation.home

import com.floopel.feature.traveler.presentation.travelerMonths
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.Media
import com.floopel.feature.traveler.presentation.s
import com.floopel.feature.traveler.presentation.trip.OpenTripAgenda
import com.floopel.feature.traveler.resources.*

@Composable
internal fun weekendLabel(query: OpenTripQuery?): String {
    val start = query?.fromDate ?: return s(Res.string.home_soon)
    val end = query.toDate ?: return s(Res.string.home_soon)
    return com.floopel.feature.traveler.presentation.trip.tripCatalogDate(start, end, travelerMonths())
}

@Composable
internal fun WeekendAgenda(page: OpenTripPage, open: (String) -> Unit) {
    if (page.items.isEmpty()) {
        JournalEmpty(s(Res.string.home_weekend_empty))
        return
    }
    OpenTripAgenda(page.items, "home-trip", open, JournalGutter)
}

@Composable
internal fun JournalArticle(entry: CatalogEntry, context: String = "home", onClick: () -> Unit) {
    val city = context == "location"
    Row(JournalGutter.fillMaxWidth().heightIn(min = 76.dp).testTag("$context-article-${entry.id}").clickable(role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(FloopelSpace.medium), verticalAlignment = Alignment.CenterVertically) {
        Media(entry.coverUrl, Modifier.size(if (city) 96.dp else 82.dp, if (city) 70.dp else 76.dp).clip(RoundedCornerShape(if (city) 12.dp else 13.dp)).testTag("$context-article-media-${entry.id}"))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(entry.title, style = if (city) FloopelCatalogTypography.toolbar.copy(
                letterSpacing = (-0.255).sp, textMotion = androidx.compose.ui.text.style.TextMotion.Animated
            ) else MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val minutes = entry.story?.readingMinutes?.takeIf { it > 0 }?.let { s(Res.string.home_time, it) }
            Text(listOfNotNull(s(if (city) Res.string.article_story_label else Res.string.home_story_type), minutes).joinToString(" · "),
                style = FloopelCatalogTypography.detailMetadata, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        JournalIcon("chevron", 20.dp, if (city) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
