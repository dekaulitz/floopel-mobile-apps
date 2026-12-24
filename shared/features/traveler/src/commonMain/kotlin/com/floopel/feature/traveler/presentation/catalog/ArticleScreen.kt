package com.floopel.feature.traveler.presentation.catalog

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

/** Article reader 276:7976; content, imagery and metadata remain API-owned. */
@Composable
internal fun ArticleScreen(state: TravelerState, model: TravelerViewModel) {
    val read = state.detail
    LazyColumn(Modifier.fillMaxSize().testTag("article-content"),
        contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (read.loading) item { LoadingRows(if (read.value == null) 3 else 1) }
        read.failure?.let { item { ErrorPanel(it, model::refresh) } }
        read.value?.let { entry ->
            item { Media(entry.coverUrl, Modifier.fillMaxWidth().height(184.dp).clip(FloopelShape.card).testTag("article-cover"),
                placeholderIcon = FloopelIcons.Image) }
            entry.story?.tags?.takeIf { it.isNotEmpty() }?.let { tags -> item {
                Text(tags.joinToString(" · ").uppercase(), style = FloopelCatalogTypography.metadata, color = MaterialTheme.colorScheme.primary)
            } }
            item { Text(entry.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium) }
            item {
                val metadata = buildList {
                    if (entry.locations.isNotEmpty()) add(entry.locations.joinToString(" · ") { it.name })
                    entry.story?.readingMinutes?.let { add(s(Res.string.location_reading_minutes, it)) }
                    add(s(Res.string.catalog_comments_label, entry.commentCount?.let { catalogCount(it, s(Res.string.catalog_decimal_separator)) } ?: s(Res.string.spot_rating_unknown)))
                }
                Text(metadata.joinToString(" · "), style = FloopelCatalogTypography.detailMetadata, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            entry.subtitle?.takeIf(String::isNotBlank)?.let { intro -> item { Text(intro, Modifier.testTag("article-intro"), style = MaterialTheme.typography.titleMedium) } }
            item { Box(Modifier.fillMaxWidth().testTag("article-comments")) { ReaderCommentsButton(entry.commentCount, model) } }
            entry.bodyHtml?.takeIf(String::isNotBlank)?.let { html -> item { RichBody(html, MaterialTheme.typography.bodyLarge.copy(lineHeight = 21.6.sp)) } }
            val spots = entry.related.filter { it.kind == CatalogKind.SPOT }
            if (spots.isNotEmpty()) {
                item { SectionTitle(s(Res.string.article_spots)) }
                items(spots, key = { "spot-" + it.id }) { spot -> CatalogCard(spot, { model.openEntry(spot) }, framed = false) }
            }
            val locations = entry.related.filter { it.kind == CatalogKind.LOCATION }
            if (locations.isNotEmpty()) {
                item { SectionTitle(s(Res.string.article_locations)) }
                items(locations, key = { "location-" + it.id }) { location -> CatalogCard(location, { model.openEntry(location) }, framed = false) }
            }
        }
    }
}
