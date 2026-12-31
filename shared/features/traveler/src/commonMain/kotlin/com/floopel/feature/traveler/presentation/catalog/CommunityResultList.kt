package com.floopel.feature.traveler.presentation.catalog

import com.floopel.feature.traveler.presentation.trip.dayTotal
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.FloopelCatalogTypography
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

private val resultLines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

@Composable
internal fun publicPlanCount(total: Int?, shown: Int): String = when {
    total == 1 -> s(Res.string.feed_one_itinerary)
    total != null -> s(Res.string.journal_itineraries, total)
    shown == 1 -> s(Res.string.feed_one_shown)
    else -> s(Res.string.journal_itineraries_shown, shown)
}

@Composable
internal fun curatedPlanCount(count: Int, directory: Boolean = false): String =
    if (count == 1) s(if (directory) Res.string.feed_one_route else Res.string.feed_one_curated)
    else s(if (directory) Res.string.feed_curated_routes else Res.string.journal_curation, count)

internal fun resultAreas(names: List<String>): String {
    val areas = names.filter(String::isNotBlank).distinct()
    return if (areas.size <= 2) areas.joinToString(" & ")
    else areas.dropLast(1).joinToString(", ") + " & " + areas.last()
}

@Composable
internal fun CommunityResultList(
    state: TravelerState, model: TravelerViewModel, back: () -> Unit, filters: () -> Unit,
) {
    val type = MaterialTheme.typography
    // Use fractional glyph advances for the Inter text on the result list.
    MaterialTheme(typography = type.copy(
        titleLarge = type.titleLarge.copy(textMotion = TextMotion.Animated),
        titleMedium = type.titleMedium.copy(textMotion = TextMotion.Animated),
        bodyMedium = type.bodyMedium.copy(textMotion = TextMotion.Animated),
        labelLarge = type.labelLarge.copy(letterSpacing = (-0.225).sp, textMotion = TextMotion.Animated),
    )) {
        if (state.route.communityPage == CommunityPage.FILTER_RESULTS) {
            key(state.discoveryFilter, state.query) { FilteredCommunityResults(state, model, back, filters) }
        } else CommunityResultContent(state, model, back, filters)
    }
}

@Composable
private fun resultHeading(filter: DiscoveryFilter, query: String): String {
    val duration = when (filter.feed.duration) {
        1 -> s(Res.string.journal_one)
        2 -> s(Res.string.journal_two)
        3 -> s(Res.string.journal_three)
        else -> null
    }
    val order = when (filter.feed.order) {
        FeedOrder.TITLE -> s(Res.string.feed_alphabetical)
        FeedOrder.SHORTEST -> s(Res.string.journal_shortest)
        FeedOrder.STOPS -> s(Res.string.journal_most)
        FeedOrder.DEFAULT -> null
    }
    return listOfNotNull(query.trim().takeIf(String::isNotEmpty),
        filter.locationName?.takeIf { filter.locationId != null && it.isNotBlank() }, duration, order)
        .joinToString(" · ").ifBlank { s(Res.string.feed_sort_filter) }
}

@Composable
private fun FilteredCommunityResults(
    state: TravelerState, model: TravelerViewModel, back: () -> Unit, filters: () -> Unit,
) {
    val curated = state.communityTab == 2
    val title = s(if (curated) Res.string.feed_curated else Res.string.public_itinerary)
    val plans = state.publicPlans.value
    val query = state.query.trim()
    val author = if (!curated && query.startsWith('@')) plans?.items?.firstOrNull {
        it.ownerUsername.equals(query.drop(1), ignoreCase = true)
    }?.ownerDisplayName?.takeIf(String::isNotBlank) else null
    val heading = resultHeading(state.discoveryFilter, author ?: query)
    val catalog = state.catalog.value
    Column(Modifier.fillMaxSize().testTag("community-results")) {
        JournalToolbar(title, back, titleStyle = FloopelCatalogTypography.toolbar.copy(
            letterSpacing = (-0.255).sp, textMotion = TextMotion.Animated))
        LazyColumn(Modifier.fillMaxSize().testTag("community-result-list"),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
            item(key = "options") {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(heading, style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp,
                        lineHeight = 24.sp, letterSpacing = (-0.5).sp, lineHeightStyle = resultLines,
                        fontWeight = FontWeight.Bold))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FloopelButton(s(Res.string.feed_edit_filter), filters, Modifier.weight(1f)
                            .testTag("community-filter"), enabled = !state.busy, inset = false,
                            horizontalContentPadding = 8.dp)
                        FloopelButton(s(Res.string.journal_reset), model::resetCommunityResults,
                            Modifier.weight(1f).testTag("community-results-reset"), enabled = !state.busy,
                            inset = false, horizontalContentPadding = 8.dp, colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.primary))
                    }
                    if (curated) {
                        CommunityFeedContent(state.catalog, { it.items.isEmpty() }, s(Res.string.community_no_curated),
                            210.dp, model::refresh, curated = true, resultsLoading = { ResultSkeleton(curated = true) }) { page ->
                            val count = page.total ?: page.items.size.takeIf { page.page >= page.totalPages }
                            if (count != null) ResultMetadata(curatedPlanCount(count))
                        }
                    } else {
                        CommunityFeedContent(state.publicPlans, { it.items.isEmpty() }, s(Res.string.community_no_public),
                            210.dp, model::refresh, resultsLoading = { ResultSkeleton(curated = false) }) { page -> ResultMetadata(publicPlanCount(page.total, page.items.size)) }
                    }
                }
            }
            if (curated && catalog != null) {
                items(catalog.items, key = { "curated-${it.id}" }) { plan ->
                    val area = resultAreas(plan.locations.map { it.name }).ifBlank { plan.locationName.orEmpty() }
                    FilteredRouteRow(plan.title, plan.coverUrl ?: plan.previewUrls.firstOrNull(), area,
                        plan.itineraryDays, modifier = resultMotion(), open = { model.openEntry(plan) })
                }
                if (catalog.page < catalog.totalPages) item { NextPage(catalog.page, state.catalog, model::more) { ResultSkeleton(curated = true, append = true) } }
            } else if (!curated && plans != null) {
                items(plans.items, key = { "public-${it.id}" }) { plan ->
                    FilteredRouteRow(plan.title, plan.coverUrl ?: plan.previewUrls.firstOrNull(),
                        resultAreas(plan.locations.map { it.name }), plan.dayCount, plan,
                        modifier = resultMotion(),
                        open = { model.open(TravelerRoute(Destination.PUBLIC_PLAN, plan.slug)) },
                        openAuthor = { model.open(TravelerRoute(Destination.PUBLIC_PROFILE, plan.ownerUsername)) })
                }
                if (state.publicCanRequestNext) item { NextPage(state.publicPage, state.publicPlans, model::more) { ResultSkeleton(curated = false, append = true) } }
            }
        }
    }
}

@Composable
private fun ResultMetadata(value: String) {
    Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp,
            letterSpacing = (-0.15).sp, lineHeightStyle = resultLines, fontWeight = FontWeight.Normal))
}

@Composable
private fun FilteredRouteRow(
    title: String, photo: String?, area: String, days: Int?, publication: PublicItinerarySummary? = null,
    modifier: Modifier, open: () -> Unit, openAuthor: (() -> Unit)? = null,
) {
    val heading = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 23.sp,
        lineHeightStyle = resultLines, letterSpacing = (-0.45).sp, fontWeight = FontWeight.Bold)
    val metadata = listOfNotNull(area.takeIf(String::isNotBlank),
        days?.let { dayTotal(it).replace(' ', '\u00a0') },
        publication?.let { placeCount(it.stopCount).replace(' ', '\u00a0') }).joinToString(" · ")
    Column(modifier.fillMaxWidth().padding(top = 16.dp, bottom = if (publication == null) 16.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth().clickable(onClick = open)
            .testTag(if (publication == null) "curated-plan-action" else "public-plan-action"),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Media(photo, Modifier.size(if (publication == null) 80.dp else 84.dp, 76.dp)
                .clip(RoundedCornerShape(12.dp)).testTag("community-result-photo"))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = heading)
                if (metadata.isNotEmpty()) ResultMetadata(metadata)
            }
            if (publication == null) Icon(FloopelIcons.ChevronRight, null, Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (publication != null && openAuthor != null) {
            val name = publication.ownerDisplayName?.takeIf(String::isNotBlank) ?: publication.ownerUsername
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = openAuthor)
                .testTag("community-result-author"), horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                TravelerAvatar(profileInitials(name), 40.dp, publication.ownerAvatarUrl)
                Column(Modifier.weight(1f)) {
                    Text(name, style = heading)
                    ResultMetadata("@${publication.ownerUsername}")
                }
                publication.publishedAt?.let {
                    ResultMetadata(it.travelerDate())
                }
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun CommunityResultContent(
    state: TravelerState, model: TravelerViewModel, back: () -> Unit, filters: () -> Unit,
) {
    val page = state.catalog.value
    Column(Modifier.fillMaxSize().testTag("community-results")) {
        JournalToolbar(s(Res.string.feed_curated), back,
            titleStyle = FloopelCatalogTypography.toolbar.copy(letterSpacing = (-0.255).sp, textMotion = TextMotion.Animated))
        LazyColumn(Modifier.fillMaxSize().testTag("community-result-list"),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
            item(key = "options") {
                FloopelButton(s(Res.string.feed_sort_filter), filters,
                    Modifier.fillMaxWidth().testTag("community-filter"), inset = false,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.primary))
                Spacer(Modifier.height(14.dp))
                CommunityFeedContent(state.catalog, { it.items.isEmpty() }, s(Res.string.community_no_curated),
                    210.dp, model::refresh, curated = true, resultsLoading = { ResultSkeleton(curated = true, directory = true) }) { rows ->
                    val count = rows.total ?: rows.items.size.takeIf { rows.page >= rows.totalPages }
                    if (count != null) Text(curatedPlanCount(count, directory = true),
                        style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 24.sp,
                            letterSpacing = (-0.5).sp, lineHeightStyle = resultLines, fontWeight = FontWeight.Bold))
                }
            }
            if (page != null) {
                items(page.items, key = { "curated-${it.id}" }) { plan ->
                    val area = resultAreas(plan.locations.map { it.name }).ifBlank { plan.locationName.orEmpty() }
                    val days = plan.itineraryDays?.let { dayTotal(it).replace(' ', '\u00a0') }
                    val count = plan.spotCount?.let { placeCount(it, places = true).replace(' ', '\u00a0') }
                    ResultRow(plan.title, plan.coverUrl ?: plan.previewUrls.firstOrNull(), listOfNotNull(days, count),
                        eyebrow = area) { model.openEntry(plan) }
                    if (plan.id != page.items.last().id || page.page < page.totalPages)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                if (page.page < page.totalPages) item { NextPage(page.page, state.catalog, model::more) { ResultSkeleton(curated = true, directory = true, append = true) } }
                item {
                    FloopelButton(s(Res.string.journal_carousel), back,
                        Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 56.dp).testTag("community-gallery"),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.primary))
                }
            }
        }
    }
}

@Composable
private fun ResultRow(title: String, image: String?, meta: List<String>, eyebrow: String, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = open).testTag("community-result-row")
        .padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Media(image, Modifier.size(100.dp, 96.dp).clip(RoundedCornerShape(15.dp)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (eyebrow.isNotBlank()) Text(eyebrow, style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, lineHeightStyle = resultLines), color = MaterialTheme.colorScheme.primary)
            Text(title, style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 17.sp, lineHeight = 23.sp, letterSpacing = (-0.255).sp,
                fontWeight = FontWeight.SemiBold, lineHeightStyle = resultLines))
            val subtitle = meta.filter(String::isNotBlank).joinToString(" · ")
            if (subtitle.isNotEmpty()) {
                Text(subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp, letterSpacing = (-0.14).sp,
                        lineHeightStyle = resultLines), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Icon(FloopelIcons.ChevronRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun ResultSkeleton(curated: Boolean, directory: Boolean = false, append: Boolean = false) {
    LoadingLayout { phase ->
        if (!append) LoadingBlock(Modifier.width(96.dp).height(if (directory) 24.dp else 19.dp), phase)
        repeat(if (append) 1 else 3) {
            val gap = if (directory) 14.dp else 16.dp
            Row(Modifier.fillMaxWidth().padding(top = gap),
                horizontalArrangement = Arrangement.spacedBy(if (directory) 14.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                val media = when {
                    directory -> Modifier.size(100.dp, 96.dp)
                    curated -> Modifier.size(80.dp, 76.dp)
                    else -> Modifier.size(84.dp, 76.dp)
                }
                LoadingBlock(media, phase, shape = RoundedCornerShape(if (directory) 15.dp else 12.dp))
                LoadingLines(phase, metadata = directory)
                if (curated) Spacer(Modifier.width(20.dp))
            }
            if (!curated) {
                Row(Modifier.fillMaxWidth().padding(top = 16.dp).height(48.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    LoadingBlock(Modifier.size(40.dp), phase, shape = androidx.compose.foundation.shape.CircleShape)
                    LoadingLines(phase)
                    LoadingBlock(Modifier.width(74.dp).height(14.dp), phase)
                }
            }
            Spacer(Modifier.height(if (curated) gap else 14.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}
