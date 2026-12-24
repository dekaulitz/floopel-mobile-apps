package com.floopel.feature.traveler.presentation.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.search.HomeSearchLauncher
import com.floopel.feature.traveler.resources.*
import com.floopel.feature.traveler.TravelerMapLocationStatus
import com.floopel.feature.traveler.presentation.trip.homeTitle
import com.floopel.feature.traveler.presentation.trip.stateLabel
import com.floopel.feature.traveler.presentation.trip.tripCatalogDate
import org.jetbrains.compose.resources.stringArrayResource

@Composable
internal fun TravelerHomeContent(state: TravelerState, model: TravelerViewModel, openSearch: () -> Unit,
    requestLocation: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize().testTag("home-content"), contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item(key = "home-cover") {
            Box(Modifier.fillMaxWidth().testTag("home-cover").background(FloopelBrand.travelerStartup)) {
                val cover = state.home.spots.value?.firstNotNullOfOrNull { it.coverUrl }
                    ?: state.home.locations.value?.firstNotNullOfOrNull { it.coverUrl }
                Box(Modifier.matchParentSize().testTag("home-cover-photo")) {
                    @Composable fun Relief() {
                        coil3.compose.AsyncImage(Res.getUri("files/home_relief.svg"), null, Modifier.fillMaxSize(),
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    }
                    if (!cover.isNullOrBlank()) coil3.compose.SubcomposeAsyncImage(cover, null,
                        modifier = Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        loading = { LoadingBlock(Modifier.fillMaxSize()) }, error = { Relief() })
                    else if (state.home.spots.loading) LoadingBlock(Modifier.fillMaxSize())
                    else Relief()
                    Spacer(Modifier.matchParentSize().background(Brush.verticalGradient(
                        listOf(Color(0xDD14182F), Color(0x5914182F), Color(0xF214182F)))))
                }
                Column(Modifier.fillMaxWidth().padding(horizontal = FloopelSpace.gutter, vertical = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val profile = state.profile.value
                        TravelerAvatar(profile?.firstName?.take(1).orEmpty() + profile?.lastName?.take(1).orEmpty(),
                            44.dp, profile?.avatarUrl)
                        Column(Modifier.weight(1f)) {
                            Text(if (profile == null) s(Res.string.greeting_guest) else s(Res.string.greeting, profile.firstName),
                                style = MaterialTheme.typography.titleSmall, color = Color.White)
                            val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
                            val months = stringArrayResource(Res.array.calendar_months_short)
                            Text(listOf(today.day, months[today.month.ordinal], today.year).joinToString(" "),
                                style = MaterialTheme.typography.labelMedium, color = Color.White)
                        }
                        val colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = Color.White, contentColor = FloopelBrand.travelerStartup)
                        FilledIconButton({ model.open(TravelerRoute(Destination.INVITATIONS)) }, colors = colors) {
                            Icon(FloopelIcons.MailOutline, s(Res.string.profile_trip_invites), Modifier.size(21.dp))
                        }
                        Box {
                            FilledIconButton({ model.open(TravelerRoute(Destination.NOTIFICATIONS)) }, colors = colors) {
                                Icon(FloopelIcons.NotificationsNone, s(Res.string.notifications), Modifier.size(21.dp))
                            }
                            state.unread.value?.takeIf { it > 0 }?.let { count ->
                                Badge(Modifier.align(Alignment.TopEnd).testTag("home-notification-badge"),
                                    containerColor = Color(0xFFEEF0FF), contentColor = FloopelBrand.travelerStartup) {
                                    Text(count.toString(), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(64.dp))
                val device = state.deviceLocation
                val location = device.location.value
                Row(Modifier.heightIn(min = 48.dp).testTag("home-device-location").clickable(enabled = !device.locating, role = androidx.compose.ui.semantics.Role.Button) {
                    if (location?.catalogLocation != null) model.openEntry(CatalogEntry(location.catalogLocation.id, location.catalogLocation.slug,
                        location.catalogLocation.name, null, CatalogKind.LOCATION, null))
                    else if (location != null) model.open(TravelerRoute(Destination.CATALOG, extra = CatalogKind.LOCATION.name))
                    else if (device.status != TravelerMapLocationStatus.UNAVAILABLE) requestLocation()
                    else model.open(TravelerRoute(Destination.CATALOG, extra = CatalogKind.LOCATION.name))
                }, verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(FloopelIcons.NearMe, null, tint = Color.White)
                    val label = location?.catalogLocation?.name ?: device.label
                        ?: s(when {
                            device.locating -> Res.string.home_location_loading
                            device.location.failure != null -> Res.string.home_location_retry
                            device.status == TravelerMapLocationStatus.PERMISSION_REQUIRED -> Res.string.home_location_permission
                            device.status == TravelerMapLocationStatus.SERVICES_DISABLED -> Res.string.home_location_services
                            device.checked && device.status == TravelerMapLocationStatus.READY -> Res.string.home_location_retry
                            else -> Res.string.location_optional
                        })
                    Text(label, style = MaterialTheme.typography.titleMedium, color = Color.White, modifier = Modifier.weight(1f, fill = false))
                    Icon(FloopelIcons.ChevronRight, null, Modifier.size(16.dp), tint = Color.White)
                }
                    HomeSearchLauncher(onClick = openSearch)
                }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = FloopelSpace.gutter)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable { model.open(TravelerRoute(Destination.PASSPORT)) },
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(FloopelIcons.Passport, null, tint = MaterialTheme.colorScheme.tertiary)
                    Text(state.identity.passport?.let { s(Res.string.level, it.level, it.levelName) } ?: "",
                        Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Text(s(Res.string.passport), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Icon(FloopelIcons.ChevronRight, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        Triple(Res.string.stop_spot_fallback, FloopelIcons.AccountBalance, TravelerRoute(Destination.CATALOG, extra = CatalogKind.SPOT.name)),
                        Triple(Res.string.map_location_field, FloopelIcons.NearMe, TravelerRoute(Destination.CATALOG, extra = CatalogKind.LOCATION.name)),
                        Triple(Res.string.open_trip, FloopelIcons.Route, TravelerRoute(Destination.OPEN_TRIPS)),
                        Triple(Res.string.quests, FloopelIcons.EmojiEvents, TravelerRoute(Destination.QUESTS)),
                    ).forEach { (label, icon, target) ->
                        Surface(onClick = { model.open(target) }, modifier = Modifier.weight(1f),
                            shape = FloopelShape.card, color = MaterialTheme.colorScheme.primaryContainer) {
                            Column(Modifier.heightIn(min = 70.dp).padding(horizontal = 2.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
                                Icon(icon, null, Modifier.size(23.dp), tint = MaterialTheme.colorScheme.primary)
                                Text(s(label), style = MaterialTheme.typography.labelMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            }
                        }
                    }
                }
            }
        }
        state.trips.value?.firstOrNull { it.status == TripStatus.ACTIVE }?.let { trip -> item { Column(Modifier.padding(horizontal = FloopelSpace.gutter)) {
            val months = stringArrayResource(Res.array.calendar_months_short)
            SectionTitle(s(trip.homeTitle()))
            Surface(shape = FloopelShape.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Media(trip.bannerPhoto?.url, Modifier.size(76.dp, 84.dp).clip(FloopelShape.media))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(s(trip.stateLabel()), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            Text(trip.name, style = MaterialTheme.typography.titleMedium)
                            Body(tripCatalogDate(trip.startsOn, trip.endsOn, months))
                        }
                    }
                    FloopelButton(s(if (trip.capabilities?.schedule == OpenTripSchedule.ONGOING) Res.string.continue_trip else Res.string.trip_view),
                        { model.open(TravelerRoute(Destination.TRIP, trip.id)) })
                }
            }
        } } }
        state.identity.passport?.running?.firstOrNull()?.let { quest -> item { Column(Modifier.padding(horizontal = FloopelSpace.gutter)) {
            SectionTitle(s(Res.string.unfinished_quest))
            Surface(shape = FloopelShape.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(quest.title, style = MaterialTheme.typography.titleMedium)
                    Body(s(Res.string.quest_progress_count, quest.completed, quest.total))
                    LinearProgressIndicator(progress = { if (quest.total > 0) quest.completed.toFloat() / quest.total else 0f }, modifier = Modifier.fillMaxWidth())
                    FloopelButton(s(Res.string.continue_quest), {
                        model.open(TravelerRoute(Destination.QUEST_PROGRESS, quest.id)); model.continueQuest(quest.id)
                    }, Modifier.fillMaxWidth(), secondary = true)
                }
            }
        } } }
        item(key = "quests") { Box(Modifier.padding(horizontal = FloopelSpace.gutter)) { HomeQuestSlider(state, model) } }
        item(key = "spots") { HomeRail(s(Res.string.recommended_spots), state.home.spots, model, CatalogKind.SPOT) }
        item(key = "collections") { HomeRail(s(Res.string.collections), state.home.collections, model, CatalogKind.COLLECTION) }
        item(key = "articles") { HomeRail(s(Res.string.stories), state.home.stories, model, CatalogKind.STORY) }
        item(key = "locations") { HomeRail(s(Res.string.explore_locations), state.home.locations, model, CatalogKind.LOCATION) }
    }
}

@Composable
private fun HomeRail(title: String, read: ReadState<List<CatalogEntry>>, model: TravelerViewModel, kind: CatalogKind) {
    Column(Modifier.padding(horizontal = FloopelSpace.gutter).testTag("home-rail-${kind.name}"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (kind == CatalogKind.LOCATION || kind == CatalogKind.STORY) FloopelCatalogSectionTitle(title, s(Res.string.see_all)) {
            model.open(TravelerRoute(Destination.CATALOG, extra = kind.name))
        } else SectionTitle(title, s(Res.string.see_all)) { model.open(TravelerRoute(Destination.CATALOG, extra = kind.name)) }
        ReadContent(read, model::refresh) { entries ->
            if (entries.isEmpty()) EmptyContent()
            if (kind == CatalogKind.STORY) {
                if (entries.isNotEmpty()) HomeArticleSlider(entries, model::openEntry)
            } else LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(entries, key = { it.id }) { entry ->
                    when (kind) {
                        CatalogKind.LOCATION -> FloopelLocationMediaCard(entry.title, entry.ancestors.firstOrNull()?.name,
                            image = { Media(entry.coverUrl, it) }, onClick = { model.openEntry(entry) }, modifier = Modifier.testTag("home-location-${entry.id}"))
                        CatalogKind.COLLECTION -> FloopelDiscoveryCard(entry.title,
                            image = { Media(entry.coverUrl, it) }, list = false,
                            onClick = { model.openEntry(entry) }, modifier = Modifier.width(260.dp).testTag("home-collection-${entry.id}"))
                        else -> Surface(onClick = { model.openEntry(entry) },
                            modifier = Modifier.width(184.dp).testTag("home-spot-${entry.id}"), shape = FloopelShape.card) {
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Media(entry.coverUrl, Modifier.fillMaxWidth().aspectRatio(1.32f).clip(FloopelShape.media))
                                Text(entry.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                val location = entry.locationName ?: entry.locations.firstOrNull()?.name
                                val score = entry.aiReference?.takeUnless { it.suppressed }?.score?.takeIf { it.isFinite() && it in 0.0..5.0 }
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(location.orEmpty(), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (score != null) {
                                        Icon(FloopelIcons.Star, null, Modifier.size(16.dp), tint = Color(0xFFE8A527))
                                        Text(com.floopel.feature.traveler.presentation.catalog.catalogScore(score, s(Res.string.catalog_decimal_separator)),
                                            style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
