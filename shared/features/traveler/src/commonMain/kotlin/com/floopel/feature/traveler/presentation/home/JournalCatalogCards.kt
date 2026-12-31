package com.floopel.feature.traveler.presentation.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.Media
import com.floopel.feature.traveler.presentation.catalog.catalogScore
import com.floopel.feature.traveler.presentation.s
import com.floopel.feature.traveler.presentation.placeCount
import com.floopel.feature.traveler.presentation.travelerDate
import com.floopel.feature.traveler.resources.*

private val PhotoContrast = Brush.verticalGradient(
    0f to Color(0x000E0F28), .34f to Color(0x140E0F28), .58f to Color(0x6B0E0F28), 1f to Color(0xF50E0F28),
)

@Composable
internal fun RegionLine(label: String, onPhoto: Boolean = false, collection: Boolean = false, maxLines: Int = 1) {
    val color = if (onPhoto) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.heightIn(min = if (onPhoto) 18.dp else 20.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        JournalIcon("pin", if (onPhoto) 14.dp else 15.dp, color)
        Text(label, style = if (collection) FloopelCatalogTypography.detailScore else MaterialTheme.typography.labelMedium,
            color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun JournalRail(entries: List<CatalogEntry>, collection: Boolean, onOpen: (CatalogEntry) -> Unit) {
    if (entries.isEmpty()) {
        JournalEmpty(s(if (collection) Res.string.home_collections_empty else Res.string.home_spots_empty))
        return
    }
    LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = FloopelSpace.gutter),
        horizontalArrangement = Arrangement.spacedBy(FloopelSpace.medium)) {
        items(entries.distinctBy { it.id }, key = { it.id }) { entry ->
            val tag = if (collection) "home-collection" else "home-spot"
            Column(Modifier.width(if (collection) 274.dp else 166.dp).heightIn(min = if (collection) 200.dp else 188.dp)
                .testTag("$tag-${entry.id}").clickable(role = Role.Button) { onOpen(entry) }) {
                if (collection) CollectionMosaic(entry) else SpotPhoto(entry, Modifier.heightIn(min = 128.dp))
                Spacer(Modifier.height(FloopelSpace.small))
                Text(entry.title, style = if (collection) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                entry.regionText()?.let {
                    Spacer(Modifier.height(if (collection) 3.dp else 6.dp))
                    RegionLine(it, collection = collection)
                }
            }
        }
    }
}

@Composable
internal fun SpotPhoto(entry: CatalogEntry, modifier: Modifier = Modifier.heightIn(min = 128.dp), compactRating: Boolean = false) {
    Box(modifier.fillMaxWidth().clip(FloopelShape.media)) {
        Media(entry.coverUrl, Modifier.matchParentSize())
        SpotReferenceBadge(entry, Modifier.padding(if (compactRating) 8.dp else 10.dp), compact = compactRating)
    }
}

@Composable
internal fun SpotReferenceBadge(entry: CatalogEntry, modifier: Modifier = Modifier, onCover: Boolean = false, compact: Boolean = false) {
    val score = entry.aiReference?.takeUnless { it.suppressed }?.score?.takeIf { it.isFinite() && it in 0.0..5.0 } ?: return
    if (compact) {
        val label = s(Res.string.home_reference, catalogScore(score, s(Res.string.catalog_decimal_separator)))
        Row(modifier.testTag("catalog-rating-${entry.id}").background(Color.White, RoundedCornerShape(20.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp).semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            JournalIcon("star_outline", 13.dp, Color(0xFFFFB516))
            Text(label, color = Color(0xFF202332), style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 10.sp, lineHeight = 14.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Bold,
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
                textMotion = TextMotion.Animated))
        }
        return
    }
    val badge = if (onCover) Modifier else Modifier.background(Color.White, RoundedCornerShape(13.dp))
        .padding(horizontal = 10.dp, vertical = 5.dp)
    Row(modifier.testTag("catalog-rating-${entry.id}").then(badge).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        JournalIcon("star", if (onCover) 16.dp else 14.dp, if (onCover) Color(0xFFF6B725) else Color(0xFFFFB516))
        val value = catalogScore(score, s(Res.string.catalog_decimal_separator))
        if (onCover) {
            val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
            Text("$value / 5", color = Color.White, style = MaterialTheme.typography.labelLarge.copy(
                letterSpacing = (-0.15).sp, lineHeightStyle = lines, textMotion = TextMotion.Animated))
            Text(s(Res.string.cover_reference_source), color = Color.White,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium, lineHeight = 19.sp,
                    letterSpacing = (-0.14).sp, lineHeightStyle = lines, textMotion = TextMotion.Animated))
        } else Text(s(Res.string.home_reference, value), style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold, color = Color(0xFF1E2235))
    }
}

@Composable
internal fun CollectionMosaic(entry: CatalogEntry, modifier: Modifier = Modifier.fillMaxWidth().height(141.dp), showCount: Boolean = true) {
    val photos = entry.collectionPhotos()
    Box(modifier.clip(RoundedCornerShape(15.dp))) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Media(photos.firstOrNull(), Modifier.weight(3f).fillMaxHeight().testTag("home-mosaic-${entry.id}-0"))
            if (photos.size > 1) Column(Modifier.weight(2f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                photos.drop(1).forEachIndexed { index, url ->
                    Media(url, Modifier.weight(1f).fillMaxWidth().testTag("home-mosaic-${entry.id}-${index + 1}"))
                }
            }
        }
        val count = entry.spotCount?.let { s(Res.string.spot_total, it) }
            ?: entry.memberCount?.let { s(Res.string.home_collection_items, it) }
        if (showCount && count != null) {
            Text(count, Modifier.padding(10.dp).background(Color.White, RoundedCornerShape(13.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp), color = Color(0xFF1E2235), style = FloopelCatalogTypography.detailMetadata)
        }
    }
}

/** Routes and locations share the two-column photograph layout in 2344:81977 and 2350:82328. */
@Composable
internal fun JournalPhotoGrid(entries: List<CatalogEntry>, routes: Boolean, onOpen: (CatalogEntry) -> Unit) {
    if (entries.isEmpty()) {
        JournalEmpty(s(if (routes) Res.string.home_routes_empty else Res.string.home_locations_empty))
        return
    }
    Column(JournalGutter, verticalArrangement = Arrangement.spacedBy(FloopelSpace.medium)) {
        entries.distinctBy { it.id }.take(if (routes) 2 else 4).chunked(2).forEach { pair ->
            JournalPhotoRow(pair, routes, onOpen)
        }
    }
}

private val ProfileContrast = Brush.verticalGradient(
    .22f to Color(0x000E1022), .4f to Color(0x330F112A), .84f to Color(0xD90F102A), 1f to Color(0xF50F102A),
)

@Composable
internal fun JournalPhotoRow(
    pair: List<CatalogEntry>, routes: Boolean, onOpen: (CatalogEntry) -> Unit,
    profile: Boolean = false, compact: Boolean = false, privateSaves: Boolean = false,
    publishedDates: Map<String, kotlin.time.Instant?> = emptyMap(),
) {
    val narrow = profile && compact
    val cardPadding = when {
        narrow -> PaddingValues(10.dp)
        profile -> PaddingValues(start = 11.dp, top = 11.dp, end = 11.dp, bottom = 14.dp)
        else -> PaddingValues(12.dp)
    }
    val captionInset = if (profile && !narrow) Modifier.padding(horizontal = 1.dp) else Modifier
    val titleStyle = MaterialTheme.typography.titleMedium.let {
        if (profile) it.copy(letterSpacing = (-0.45).sp,
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))
        else it
    }
    val height = when {
        narrow -> 186.dp
        profile -> 198.dp
        routes -> 184.dp
        else -> 140.dp
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (narrow) 9.dp else FloopelSpace.medium)) {
        pair.forEach { item ->
            val tag = when {
                profile && routes -> "profile-itinerary"
                profile && privateSaves -> "private-saved"
                profile -> "profile-spot"
                routes -> "home-route"
                else -> "home-location"
            }
            Box(Modifier.weight(1f)
                .testTag("$tag-${item.id}").clip(RoundedCornerShape(17.dp)).clickable(role = Role.Button) { onOpen(item) }) {
                Media(item.coverUrl ?: item.coverPhoto?.url ?: item.previewUrls.firstOrNull()
                    ?: item.previewPhotos.firstOrNull()?.url, Modifier.matchParentSize())
                Spacer(Modifier.matchParentSize().background(if (profile) ProfileContrast else PhotoContrast))
                Column(Modifier.fillMaxWidth().heightIn(min = height).padding(cardPadding),
                    verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (routes && item.spotCount != null) {
                        Row(Modifier.background(Color(0xC20F132E), RoundedCornerShape(9.dp))
                            .padding(horizontal = if (profile) 6.dp else 9.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                            JournalIcon("route", 14.dp, Color.White)
                            val countStyle = MaterialTheme.typography.labelMedium
                            Text(placeCount(item.spotCount, places = true), style = if (profile) countStyle.copy(
                                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
                            ) else countStyle, color = Color.White)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Text(item.title, captionInset, style = titleStyle, fontSize = if (narrow) 16.sp else 18.sp,
                        lineHeight = 24.sp,
                        fontWeight = FontWeight.Bold, color = Color.White, maxLines = if (profile) 3 else 2, overflow = TextOverflow.Ellipsis)
                    val region = if (routes || profile) item.regionText() else item.spotCount?.let { s(Res.string.spot_total, it) }
                        ?: item.ancestors.firstOrNull()?.name
                    region?.let { Box(captionInset) { RegionLine(it, onPhoto = true, maxLines = if (profile) 2 else 1) } }
                    publishedDates[item.id]?.let { first ->
                        Text(first.travelerDate(), captionInset, style = MaterialTheme.typography.labelMedium, color = Color.White)
                    }
                }
            }
        }
        if (pair.size == 1) Spacer(Modifier.weight(1f))
    }
}
