package com.floopel.feature.traveler.presentation.catalog

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.home.CollectionMosaic
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.resources.*

private fun directoryImage(kind: CatalogKind, saved: Boolean = false) = when {
    kind == CatalogKind.COLLECTION -> Modifier.fillMaxWidth(.32f).widthIn(max = 115.dp).height(90.dp)
    kind == CatalogKind.LOCATION -> Modifier.size(80.dp, 68.dp)
    saved -> Modifier.size(82.dp, 76.dp)
    else -> Modifier.size(88.dp, 82.dp)
}

// Keep the image centered in its reserved slot. A fourth text line (comments) can
// use the inner margin before the row needs to grow for wrapping or larger fonts.
private fun directoryFrame(kind: CatalogKind, saved: Boolean = false, suggestion: Boolean = false) = when {
    saved -> Modifier
    suggestion -> Modifier.heightIn(min = 114.dp).padding(vertical = 8.dp)
    kind == CatalogKind.COLLECTION -> Modifier.heightIn(min = 118.dp).padding(vertical = 12.dp)
    kind == CatalogKind.SPOT -> Modifier.heightIn(min = 110.dp).padding(vertical = 8.dp)
    else -> Modifier.padding(vertical = 14.dp)
}

@Composable
internal fun DirectoryLoading(kind: CatalogKind, heading: Boolean = true, belowFilters: Boolean = false,
    continuation: Boolean = false, rows: Int = 4) {
    LoadingLayout { phase ->
        if (heading && !continuation) Row(Modifier.fillMaxWidth().padding(top = if (belowFilters) 3.dp else 14.dp).height(48.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            LoadingBlock(Modifier.width(100.dp).height(19.dp), phase)
            LoadingBlock(Modifier.width(60.dp).height(14.dp), phase)
        }
        if (!continuation && kind == CatalogKind.LOCATION) LoadingBlock(Modifier.padding(vertical = 12.dp).width(112.dp).height(16.dp), phase)
        repeat(if (continuation) 1 else rows) {
            Row(Modifier.fillMaxWidth().then(directoryFrame(kind)), horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                LoadingBlock(directoryImage(kind).testTag("directory-loading-media"), phase,
                    shape = if (kind == CatalogKind.COLLECTION) FloopelShape.publicationCover else RoundedCornerShape(15.dp))
                LoadingLines(phase, metadata = kind != CatalogKind.LOCATION)
                Spacer(Modifier.size(18.dp))
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
internal fun CatalogDetailLoading(height: androidx.compose.ui.unit.Dp, fullBleed: Boolean = false) {
    LoadingLayout { phase ->
        LoadingBlock(Modifier.fillMaxWidth().height(height), phase,
            shape = if (fullBleed) androidx.compose.ui.graphics.RectangleShape else FloopelShape.card)
        val inset = if (fullBleed) 20.dp else 0.dp
        Column(Modifier.fillMaxWidth().padding(horizontal = inset, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LoadingBlock(Modifier.fillMaxWidth(.4f).height(15.dp), phase)
            LoadingBlock(Modifier.fillMaxWidth(.8f).height(24.dp), phase)
            repeat(3) { line ->
                LoadingBlock(Modifier.fillMaxWidth(if (line == 2) .66f else 1f).height(14.dp), phase)
            }
        }
    }
}

@Composable
internal fun DirectoryHeading(title: String, target: String, belowFilters: Boolean = false, navigate: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = if (belowFilters) 3.dp else 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp))
        TextButton(navigate, contentPadding = PaddingValues(0.dp)) {
            Text(target)
            Icon(FloopelIcons.ChevronRight, null, Modifier.size(18.dp))
        }
    }
}

@Composable
internal fun CatalogEntry.displayCategory(): String? {
    val value = category?.takeIf(String::isNotBlank) ?: categorySlug ?: return null
    return when (value) {
        "heritage" -> s(Res.string.journal_heritage)
        "culture" -> s(Res.string.journal_culture)
        "religious-site" -> s(Res.string.journal_religion)
        "lake" -> s(Res.string.journal_lake)
        "park" -> s(Res.string.journal_park)
        "nature" -> s(Res.string.journal_nature)
        "waterfall" -> s(Res.string.journal_waterfall)
        "beach" -> s(Res.string.journal_beach)
        else -> value.replace('-', ' ').replace('_', ' ').replaceFirstChar { it.uppercase() }
    }
}

@Composable
internal fun CatalogEntry.directoryLabel(): String? = when (kind) {
    CatalogKind.SPOT -> listOfNotNull(displayCategory(),
        visitMinutes?.let { s(Res.string.journal_duration, it) }).joinToString(" · ").ifBlank { null }
    CatalogKind.COLLECTION, CatalogKind.LOCATION -> spotCount?.let { s(Res.string.spot_total, it) }
        ?: memberCount?.let { s(Res.string.home_collection_items, it) }
    CatalogKind.ITINERARY -> if (itineraryDays != null && spotCount != null)
        itinerarySummary(itineraryDays, spotCount, places = true) else null
    else -> null
}

@Composable
internal fun DirectoryRow(entry: CatalogEntry, modifier: Modifier = Modifier, saved: Boolean = false, suggestion: Boolean = false,
    collectionMember: Boolean = false, showDivider: Boolean = !suggestion, open: () -> Unit) {
    val collection = entry.kind == CatalogKind.COLLECTION
    val location = entry.kind == CatalogKind.LOCATION
    val colors = MaterialTheme.colorScheme
    Surface(open, modifier.fillMaxWidth()) {
        Row(directoryFrame(entry.kind, saved, suggestion),
            horizontalArrangement = Arrangement.spacedBy(if (suggestion || saved) 12.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (collection) CollectionMosaic(entry, directoryImage(entry.kind), showCount = false)
            else Media(entry.coverUrl, (if (suggestion) Modifier.size(82.dp, 84.dp) else directoryImage(entry.kind, saved))
                .clip(RoundedCornerShape(if (saved) 12.dp else 15.dp)).testTag("all-spot-image-${entry.id}"),
                placeholderIcon = if (location) FloopelIcons.Map else FloopelIcons.NearMe)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (suggestion) 7.dp else 4.dp)) {
                val label = if (suggestion && entry.kind == CatalogKind.SPOT) entry.displayCategory() else entry.directoryLabel()
                val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
                if (!location && !saved && label != null) Text(label, style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = if (collection || collectionMember) 14.sp else 13.sp,
                    lineHeight = if (collection || collectionMember) 19.sp else 18.sp,
                    lineHeightStyle = lines, fontWeight = FontWeight.Normal, letterSpacing = (-0.14).sp),
                    color = colors.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(entry.title, Modifier.testTag("all-spot-title-${entry.id}"),
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 23.sp,
                        lineHeightStyle = lines, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.255).sp),
                    maxLines = 3, overflow = TextOverflow.Ellipsis)
                val area = when {
                    location -> label
                    collection -> entry.locations.joinToString(" · ") { it.name }.ifBlank { entry.locationName }
                    saved -> listOfNotNull(entry.nearestAreaName()?.takeIf(String::isNotBlank),
                        entry.visitMinutes?.let { s(Res.string.journal_duration, it) }).joinToString(" · ")
                    entry.kind == CatalogKind.SPOT && !suggestion && !collectionMember ->
                        entry.directoryAreaName()
                    else -> entry.nearestAreaName()
                }
                if (!area.isNullOrBlank()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (collection) JournalIcon("pin", 14.dp, colors.primary)
                    Text(area, style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = if (collectionMember) 15.sp else 14.sp, lineHeight = if (collectionMember) 20.sp else 19.sp,
                        fontWeight = if (collection) FontWeight.Medium else FontWeight.Normal,
                        lineHeightStyle = lines, letterSpacing = (-0.14).sp),
                        color = colors.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (!saved && !collectionMember && entry.kind == CatalogKind.SPOT &&
                    ((entry.commentCount ?: 0) > 0 || (suggestion && entry.aiReference?.takeUnless { it.suppressed }?.score != null))) {
                    Rating(entry, starTint = if (suggestion) Color(0xFFFFB516) else colors.primary)
                }
            }
            JournalIcon("directory_arrow", 18.dp, colors.primary)
        }
    }
    if (showDivider) HorizontalDivider(color = colors.outlineVariant)
}
