package com.floopel.feature.traveler.presentation.catalog

import com.floopel.core.designsystem.component.FloopelNavigationIconButton
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.floopel.feature.traveler.presentation.home.JournalIcon
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.window.DialogProperties
import com.floopel.feature.traveler.presentation.home.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.trip.tripCatalogDate
import com.floopel.feature.traveler.resources.*
import com.floopel.feature.traveler.TravelerMapRenderer

/** Jurnal Jogja Spot 2278:71360 and 2311:80628 share the same public content. */
@Composable
internal fun SpotDetailScreen(state: TravelerState, model: TravelerViewModel, commentsSupported: Boolean,
    mapRenderer: TravelerMapRenderer? = null) {
    if (state.spotContent.report.open) { SpotReportScreen(state, model); return }
    val entry = state.detail.value?.takeIf { it.id == state.route.id }
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    val sectionStyle = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold,
        lineHeight = 22.sp, letterSpacing = (-0.27).sp, lineHeightStyle = lines)
    val noteStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, fontWeight = FontWeight.Normal,
        lineHeight = 20.sp, letterSpacing = (-0.15).sp, lineHeightStyle = lines)
    val content = state.spotContent.takeIf { it.id == state.route.id } ?: SpotContentState()
    val gutter = Modifier.fillMaxWidth().padding(horizontal = FloopelSpace.gutter)
    var photo by remember(entry?.id) { mutableStateOf<CatalogPhoto?>(null) }
    val photos = remember(entry) {
        (listOfNotNull(entry?.coverPhoto) + entry?.photos.orEmpty()).filter { it.url.isNotBlank() }
            .distinctBy { it.assetId ?: it.url }.distinctBy { it.url }
    }
    var collections by remember(entry?.id) { mutableStateOf(false) }
    val saved = state.isSpotSaved.value
    val saveDescription = s(if (saved == true) Res.string.unsave_spot else Res.string.save_spot)
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().testTag("spot-detail-content"), contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (entry == null) item {
                if (state.detail.loading) CatalogDetailLoading(345.dp, fullBleed = true) else Spacer(Modifier.height(74.dp))
            }
            if (entry == null && state.detail.failure != null) item("error") {
                ReadErrors(state.detail.failure, modifier = gutter, retry = model::refresh)
            }
            if (entry != null) {
                val cover = photos.firstOrNull()
                val gallery = photos.takeIf { it.size > 1 }.orEmpty()
                item("cover") {
                    SpotCover(entry, cover, content.location.value?.title ?: entry.nearestAreaName(),
                        { photo = cover }, {
                            entry.locationId?.let { id -> model.open(TravelerRoute(Destination.DETAIL, id, CatalogKind.LOCATION.name)) }
                        })
                }
                val failures = listOfNotNull(state.detail.failure, content.quests.failure, content.trips.failure,
                    content.articles.failure)
                if (failures.isNotEmpty()) item("error") {
                    ReadErrors(*failures.toTypedArray(), modifier = gutter, retry = model::refresh)
                }
                val summary = entry.subtitle?.takeIf { it.isNotBlank() }
                val story = entry.bodyHtml?.takeIf { it.isNotBlank() && it != summary }
                if (summary != null || story != null) item("intro") {
                    Column(gutter) {
                        if (summary != null) Text(summary, style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal,
                            letterSpacing = (-0.24).sp, lineHeightStyle = lines,
                            textMotion = androidx.compose.ui.text.style.TextMotion.Animated))
                        else story?.let { RichBody(it, MaterialTheme.typography.bodyLarge) }
                    }
                }
                item("plan") {
                    Button({ model.open(TravelerRoute(Destination.PICK_PLAN, extra = entry.id, slug = entry.slug)) },
                        gutter.heightIn(min = 48.dp), enabled = !state.busy, shape = FloopelShape.action) {
                        Text(s(Res.string.spot_add_to_plan), style = MaterialTheme.typography.labelLarge)
                    }
                }
                if (gallery.isNotEmpty()) item("gallery") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(gutter.padding(top = 4.dp).heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(s(Res.string.journal_gallery), Modifier.weight(1f), style = sectionStyle)
                            Text(s(Res.string.journal_photo_count, gallery.size), style = noteStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = FloopelSpace.gutter),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(gallery, key = { it.assetId ?: it.url }) { image ->
                                Surface({ photo = image }, Modifier.size(101.dp, 97.dp).testTag("spot-gallery-thumbnail"),
                                    shape = FloopelShape.media) {
                                    Media(image.url, Modifier.fillMaxSize(), image.alt.ifBlank { entry.title }, FloopelIcons.Image)
                                }
                            }
                        }
                    }
                }
                entry.visitNotes?.takeIf(String::isNotBlank)?.let { notes ->
                    item("notes") { Column(gutter.padding(top = 5.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(s(Res.string.journal_visit), style = sectionStyle)
                        Text(notes, style = noteStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } }
                }
                if (entry.collections.isNotEmpty()) item("collections") {
                    Box(gutter) { SpotLink(s(Res.string.journal_collections), s(Res.string.journal_collection_caption),
                        "settings_book") {
                        if (entry.collections.size == 1) model.openEntry(entry.collections.single()) else collections = true
                    } }
                }
                item("discussion") {
                    Box(gutter.testTag("spot-comments-open")) {
                        SpotLink(s(Res.string.journal_discussion), entry.commentCount?.takeIf { it >= 0 }?.let {
                            s(Res.string.spot_view_comment_count, catalogCount(it, s(Res.string.catalog_decimal_separator)))
                        } ?: s(Res.string.journal_replies),
                            "settings_chat", commentsSupported, model::openSpotComments)
                    }
                }
                if (content.quests.loading || content.quests.value?.items?.isNotEmpty() == true) item("quests") {
                    Column(gutter) {
                        ReadValue(content.quests, loading = { LoadingRows(2, avatar = true) }) { page ->
                            page.items.forEach { quest ->
                                SpotLink(quest.title, listOf(s(Res.string.quests), s(Res.string.quest_awarded_xp, quest.xp)).joinToString(" · "),
                                    "cup") { model.open(TravelerRoute(Destination.QUEST, quest.slug)) }
                            }
                        }
                    }
                }
                if (entry.related.isNotEmpty()) item("nearby") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        HorizontalDivider(gutter, color = MaterialTheme.colorScheme.outlineVariant)
                        Row(gutter, verticalAlignment = Alignment.CenterVertically) {
                            Text(s(Res.string.journal_surroundings), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Body(s(Res.string.spot_total, entry.related.size))
                        }
                        LazyRow(contentPadding = PaddingValues(horizontal = FloopelSpace.gutter),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(entry.related, key = { it.id }) { related -> NearbySpotCard(related) { model.openEntry(related) } }
                        }
                    }
                }
                if (summary != null && story != null) item("story") { Column(gutter) {
                    SpotSection(s(Res.string.about_spot)) { RichBody(story, MaterialTheme.typography.bodyLarge) }
                } }
                item("map") { CatalogMapPreview(entry, listOfNotNull(content.location.value), entry.related, mapRenderer, model::openEntry) }
                if (content.trips.loading || content.trips.value?.items?.isNotEmpty() == true) item("trips") {
                    Column(gutter) {
                        ReadValue(content.trips, loading = { SpotTripsLoading() }) { page ->
                            if (page.items.isNotEmpty()) SpotSection(s(Res.string.spot_trips_title)) {
                                page.items.forEach { trip -> SpotOpenTrip(trip, entry.title, model) }
                                if (page.nextCursor != null) NextPage(page.nextCursor, content.trips, model::moreSpotTrips) { SpotTripsLoading(append = true) }
                                FloopelButton(s(Res.string.spot_trip_catalog), { model.open(TravelerRoute(Destination.OPEN_TRIPS)) },
                                    Modifier.fillMaxWidth(), secondary = true)
                            }
                        }
                    }
                }
                if (content.articles.loading || content.articles.value?.items?.isNotEmpty() == true) item("articles") {
                    Column(gutter) {
                        ReadValue(content.articles, loading = { ExplorerRowsLoading(trips = false, heading = true) }) { page ->
                            if (page.items.isNotEmpty()) SpotSection(s(Res.string.spot_articles_title)) {
                                page.items.forEach { article -> ExplorerArticleRow(article) { model.openEntry(article) } }
                            }
                        }
                    }
                }
                item("all-spots") {
                    FloopelButton(s(Res.string.spot_all), {
                        model.open(TravelerRoute(Destination.CATALOG, extra = CatalogKind.SPOT.name))
                    }, gutter.testTag("spot-all"), enabled = !state.busy, secondary = true, inset = false)
                }
                item("report") {
                    FloopelButton(s(Res.string.spot_report), model::openSpotReport,
                        gutter.testTag("spot-report-open"), enabled = !state.busy, secondary = true, inset = false)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            FloopelNavigationIconButton(model::back, Modifier.size(48.dp), enabled = !state.busy, shape = CircleShape,
                color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.primary) {
                Box(contentAlignment = Alignment.Center) { Icon(FloopelIcons.ArrowBack, s(Res.string.back)) }
            }
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface) {
                IconToggleButton(saved == true, { model.setSaved() }, Modifier.size(48.dp).testTag("spot-save")
                    .semantics { contentDescription = saveDescription },
                    enabled = entry != null && state.canToggleSpot) {
                    Icon(if (saved == true) FloopelIcons.Bookmark else FloopelIcons.BookmarkBorder, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
    if (collections && entry != null) TravelerSheet(s(Res.string.journal_collections), { collections = false }) {
        entry.collections.forEach { collection ->
            ActionRow(collection.title, onClick = afterSheetHide { collections = false; model.openEntry(collection) },
                leading = { Media(collection.coverUrl, Modifier.size(48.dp).clip(FloopelShape.media)) })
        }
    }
    if (entry != null && photos.isNotEmpty()) photo?.let { image ->
        val index = photos.indexOfFirst { it.url == image.url }
        if (index >= 0) TravelerDialog(onDismissRequest = { photo = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) { dismiss ->
            key(entry.id, photos) { SpotPhotoViewer(entry.title, photos, index, dismiss) }
        }
    }
}

@Composable
private fun SpotCover(entry: CatalogEntry, cover: CatalogPhoto?, area: String?, enlarge: () -> Unit, openArea: () -> Unit) {
    var ready by remember(cover?.url) { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().heightIn(min = 345.dp).testTag("spot-gallery-hero"), contentAlignment = Alignment.BottomStart) {
        Media(cover?.url, Modifier.matchParentSize().clickable(enabled = cover != null, role = Role.Button, onClick = enlarge),
            cover?.alt?.ifBlank { entry.title }, FloopelIcons.Image, placeholderLabel = s(Res.string.photo_unavailable),
            onImageReady = { ready = it })
        if (ready) Spacer(Modifier.size(1.dp).testTag("spot-gallery-ready"))
        Spacer(Modifier.matchParentSize().background(Brush.verticalGradient(
            0f to Color(0x5C171542), .46f to Color(0x85181637), 1f to Color(0xF011132F))))
        val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 86.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)) {
            val meta = listOfNotNull(entry.category?.takeIf(String::isNotBlank),
                entry.visitMinutes?.let { s(Res.string.home_time, it) }).joinToString("   /   ")
            if (meta.isNotBlank()) Text(meta.uppercase(), color = Color(0xFFEEF0FF),
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp,
                    fontWeight = FontWeight.Bold, lineHeightStyle = lines, letterSpacing = 0.72.sp,
                    textMotion = androidx.compose.ui.text.style.TextMotion.Animated))
            // Match Inter's optical baseline without moving the location and rating below it.
            Text(entry.title, Modifier.semantics { heading() }.offset {
                androidx.compose.ui.unit.IntOffset(0, 1.5.sp.roundToPx())
            }, color = Color.White,
                style = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp, lineHeight = 28.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = (-0.792).sp, lineHeightStyle = lines,
                    textMotion = androidx.compose.ui.text.style.TextMotion.Animated))
            if (area != null || entry.locationId != null) {
                val label = area ?: s(Res.string.location_detail)
                Text(label, Modifier.testTag("spot-location-link").clickable(enabled = entry.locationId != null,
                    role = Role.Button, onClickLabel = s(Res.string.spot_location_named, label), onClick = openArea),
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp, lineHeight = 20.sp,
                        fontWeight = FontWeight.SemiBold, letterSpacing = (-0.15).sp, lineHeightStyle = lines,
                        textMotion = androidx.compose.ui.text.style.TextMotion.Animated), color = Color.White)
            }
            if (entry.aiReference?.suppressed != true && entry.aiReference?.score == null) {
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    JournalIcon("star_outline", 16.dp, Color.White)
                    Text(s(Res.string.travel_no_rating), color = Color.White, style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, lineHeightStyle = lines,
                        letterSpacing = (-0.14).sp, textMotion = androidx.compose.ui.text.style.TextMotion.Animated))
                }
            } else SpotReferenceBadge(entry, Modifier.padding(top = 6.dp), onCover = true)
        }
    }
}

@Composable
private fun SpotLink(title: String, description: String, icon: String, enabled: Boolean = true, action: () -> Unit) {
    ActionRow(title, description, action, enabled = enabled, minimumHeight = 66.dp,
        titleStyle = FloopelCatalogTypography.toolbar, leading = {
            Surface(Modifier.size(40.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                Box(contentAlignment = Alignment.Center) { JournalIcon(icon, 21.dp, MaterialTheme.colorScheme.primary) }
            }
        }, trailing = { Icon(FloopelIcons.ChevronRight, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary) })
}

@Composable
private fun SpotSection(title: String, body: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 27.sp))
        if (body != null) Text(body, style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp, lineHeight = 18.9.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        content()
    }
}

@Composable
private fun NearbySpotCard(spot: CatalogEntry, open: () -> Unit) {
    Column(Modifier.width(202.dp).clickable(role = Role.Button, onClick = open), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SpotPhoto(spot, Modifier.height(122.dp).testTag("nearby-spot-image-${spot.id}"))
        Text(spot.title, style = FloopelCatalogTypography.compactTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
        spot.nearestAreaName()?.let { RegionLine(it) }
    }
}

@Composable
private fun SpotTripsLoading(append: Boolean = false) {
    LoadingLayout { phase ->
        if (!append) {
            LoadingBlock(Modifier.fillMaxWidth(.6f).height(20.dp), phase)
            Spacer(Modifier.height(12.dp))
        }
        repeat(if (append) 1 else 2) {
            if (it > 0) Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LoadingBlock(Modifier.size(72.dp, 96.dp), phase, shape = FloopelShape.media)
                LoadingLines(phase, metadata = true)
            }
        }
    }
}

@Composable
private fun SpotOpenTrip(trip: OpenTrip, spotTitle: String, model: TravelerViewModel) {
    val months = travelerMonths()
    Surface(onClick = { model.open(TravelerRoute(Destination.APPLY, trip.id)) }, shape = FloopelShape.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Media(trip.banner?.url ?: trip.previewSpot?.spot?.coverUrl, Modifier.size(72.dp, 96.dp).clip(FloopelShape.media).testTag("spot-trip-image-${trip.id}"), placeholderIcon = FloopelIcons.Image)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(trip.name, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, lineHeight = 20.25.sp))
                Text(tripCatalogDate(trip.startsOn, trip.endsOn, months), style = MaterialTheme.typography.bodySmall)
                Text(trip.organizer.displayName, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Normal), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(s(Res.string.location_seats, trip.remainingParticipants), style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.primary)
                Text(s(Res.string.spot_trip_route, spotTitle), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Normal), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
