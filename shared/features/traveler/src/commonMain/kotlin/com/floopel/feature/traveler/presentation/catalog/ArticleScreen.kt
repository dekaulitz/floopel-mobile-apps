package com.floopel.feature.traveler.presentation.catalog

import com.floopel.core.designsystem.component.FloopelNavigationIconButton
import com.floopel.core.designsystem.component.FloopelButton
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.floopel.feature.traveler.presentation.home.JournalIcon
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

/** Jurnal Jogja 2278:71384. The byline uses only public metadata from this article. */
@Composable
internal fun ArticleScreen(state: TravelerState, model: TravelerViewModel) {
    val read = state.detail
    val gutter = Modifier.padding(horizontal = FloopelSpace.gutter)
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().testTag("article-content"), contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (read.loading || read.failure != null) item {
                Column(gutter.padding(top = 76.dp)) {
                    if (read.loading) LoadingRows(1)
                    read.failure?.let { ErrorPanel(it, model::refresh) }
                }
            }
            read.value?.let { entry ->
                item("cover") { ArticleCover(entry) }
                val story = entry.story
                if (story != null) item("author") { ArticleByline(story, gutter) { username ->
                    model.open(TravelerRoute(Destination.PUBLIC_PROFILE, username))
                } }
                entry.subtitle?.takeIf(String::isNotBlank)?.let { intro -> item {
                    Text(intro, gutter.testTag("article-intro"), style = MaterialTheme.typography.bodyLarge)
                } }
                entry.bodyHtml?.takeIf(String::isNotBlank)?.let { html -> item {
                    Column(gutter) {
                        RichBody(html, MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp,
                            lineHeight = 22.sp, letterSpacing = (-0.24).sp,
                            textMotion = androidx.compose.ui.text.style.TextMotion.Animated,
                            lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
                                androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
                                androidx.compose.ui.text.style.LineHeightStyle.Trim.None)), blockSpacing = 14.dp)
                    }
                } }
                val target = entry.related.singleOrNull()?.takeIf { it.kind == CatalogKind.SPOT || it.kind == CatalogKind.LOCATION }
                if (target != null) item("destination") {
                    Box(gutter) {
                        FloopelButton(s(Res.string.article_view_target, target.title), { model.openEntry(target) },
                            Modifier.fillMaxWidth().testTag("article-target"), inset = false, enabled = !state.busy)
                    }
                }
                if (target == null && state.canReturnToCollection(entry)) item("source-collection") {
                    Box(gutter) {
                        FloopelButton(s(Res.string.article_source_collection), model::back,
                            Modifier.fillMaxWidth().testTag("article-collection"), inset = false, enabled = !state.busy)
                    }
                }
                item { Box(gutter.fillMaxWidth().testTag("article-comments")) { ItineraryDiscussion(entry.commentCount, model.commentsAvailable && !state.busy, model::openReaderComments) } }
                val spots = entry.related.filter { it.kind == CatalogKind.SPOT && it != target }
                if (spots.isNotEmpty()) {
                    item { Box(gutter) { SectionTitle(s(Res.string.article_spots)) } }
                    items(spots, key = { "spot-" + it.id }) { spot ->
                        Box(gutter) { CatalogCard(spot, { model.openEntry(spot) }, framed = false) }
                    }
                }
                val locations = entry.related.filter { it.kind == CatalogKind.LOCATION && it != target }
                if (locations.isNotEmpty()) {
                    item { Box(gutter) { SectionTitle(s(Res.string.article_locations)) } }
                    items(locations, key = { "location-" + it.id }) { location ->
                        Box(gutter) { CatalogCard(location, { model.openEntry(location) }, framed = false) }
                    }
                }
            }
        }
        FloopelNavigationIconButton(model::back, Modifier.padding(14.dp).size(48.dp).testTag("article-back"), shape = CircleShape,
            color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.primary) {
            Box(contentAlignment = Alignment.Center) { Icon(FloopelIcons.ArrowBack, s(Res.string.back)) }
        }
    }
}

@Composable
private fun ArticleCover(entry: CatalogEntry) {
    val minutes = entry.story?.readingMinutes?.takeIf { it > 0 }?.let { s(Res.string.home_time, it) }
    // Attachments are destinations. Only the article's published locations describe its coverage.
    val labels = entry.locations.map { it.name.trim() }.filter(String::isNotEmpty).distinct()
    Box(Modifier.fillMaxWidth().heightIn(min = if (labels.isEmpty()) 264.dp else 284.dp).testTag("article-cover"), contentAlignment = Alignment.BottomStart) {
        Media(entry.coverUrl, Modifier.matchParentSize(), placeholderIcon = FloopelIcons.Image)
        val contrast = if (labels.isEmpty()) Brush.verticalGradient(
            0f to Color(0x5C171542), .46f to Color(0x85181637), 1f to Color(0xF011132F))
        else Brush.verticalGradient(0f to Color(0x0A06071F), .35f to Color(0x3006071F), 1f to Color(0xEB06071F))
        Spacer(Modifier.matchParentSize().background(contrast))
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 86.dp, bottom = if (labels.isEmpty()) 32.dp else 24.dp),
            verticalArrangement = Arrangement.spacedBy(if (labels.isEmpty()) 6.dp else 4.dp)) {
            Text(listOfNotNull(s(Res.string.article_story_label), minutes).joinToString("   /   ").uppercase(),
                style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                fontSize = 13.sp, lineHeight = 18.sp, color = Color.White)
            Text(entry.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge, color = Color.White)
            if (labels.isNotEmpty()) Text(labels.joinToString(" · "), Modifier.testTag("article-coverage"),
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Normal,
                fontSize = 15.sp, lineHeight = 20.sp, color = Color.White)
        }
    }
}

@Composable
private fun ArticleByline(story: StoryMetadata, modifier: Modifier, open: (String) -> Unit) {
    val username = story.authorUsername?.trim()?.takeIf { it.isNotBlank() && !it.equals("deleted_user", ignoreCase = true) }
    val date = story.publishedAt?.let {
        try { Instant.parse(it).toLocalDateTime(TimeZone.currentSystemDefault()).date }
        catch (_: IllegalArgumentException) { null }
    }
    val profile = username?.takeIf(com.floopel.feature.traveler.presentation.account.accountUsernamePattern::matches)
    val link = if (profile == null) Modifier else Modifier.clickable(role = Role.Button) { open(profile) }
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("article-author").then(link),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (username != null) TravelerAvatar(profileInitials(username), 40.dp, story.authorAvatarUrl, Modifier.testTag("article-avatar"))
        else Surface(Modifier.size(40.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
            Box(contentAlignment = Alignment.Center) { Icon(FloopelIcons.PersonOutline, null) }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(profile?.let { "@$it" } ?: username ?: s(Res.string.article_by_anonymous), style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (date != null) {
                Text(s(Res.string.article_published, date.travelerDate()), Modifier.testTag("article-published"),
                    style = MaterialTheme.typography.bodyMedium, fontSize = 14.sp, lineHeight = 19.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (profile != null) JournalIcon("chevron", 18.dp, MaterialTheme.colorScheme.primary)
    }
}
