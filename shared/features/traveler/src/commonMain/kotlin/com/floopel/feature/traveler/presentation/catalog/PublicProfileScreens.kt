package com.floopel.feature.traveler.presentation.catalog

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*
import com.floopel.feature.traveler.links.*

@Composable
internal fun PublicProfileContent(state: TravelerState, model: TravelerViewModel, share: (String) -> Unit,
    publicLinks: TravelerPublicLinks, language: String) {
    val owner = state.ownsPublicProfile
    val selection = state.route.extra.takeUnless { !owner && it in setOf("saved", "private") }.orEmpty()
    if (selection == "badge-gallery") {
        PublicBadgeGallery(state, model)
        return
    }
    Column(Modifier.fillMaxSize()) {
        FloopelTopBar(s(Res.string.public_profile), Modifier.testTag("traveler-top-bar"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), spacing = 8.dp, navigationIcon = {
            IconButton(model::back, Modifier.size(48.dp)) { Icon(FloopelIcons.ArrowBack, s(Res.string.back)) }
        }) {
            val publicProfile = state.publicProfile.value?.takeIf { it.username == state.route.id }
            val sharedIdentity = publicProfile?.let { publicLinks.text(TravelerPublicTarget.Profile(it.username), language,
                s(Res.string.profile_share_identity, it.displayName ?: it.username, it.username)) }
            IconButton({ sharedIdentity?.let(share) }, Modifier.size(48.dp), enabled = sharedIdentity != null) { Icon(FloopelIcons.Share, s(Res.string.profile_share)) }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        // Keep the visible tab anchor when a long list becomes a short/loading/empty panel.
        val tabViewport = (maxHeight - 48.dp).coerceAtLeast(0.dp)
        Column(Modifier.fillMaxWidth().testTag("public-profile-content").verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ReadContent(state.publicProfile, model::refresh) { profile ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                TravelerAvatar(profileInitials(profile.displayName ?: profile.username), 64.dp, profile.avatarUrl,
                    Modifier.testTag("public-profile-avatar"))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(profile.displayName ?: profile.username, style = MaterialTheme.typography.titleLarge.copy(fontSize = 23.sp, lineHeight = 31.05.sp))
                    Text("@${profile.username}", style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp, lineHeight = 18.9.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        ReadContent(state.publicProgress, model::refresh) { progress ->
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(FloopelIcons.Passport, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(s(Res.string.level, progress.level, progress.levelName), style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.primary)
                }
                Text(s(Res.string.profile_xp, groupedProfileNumber(progress.totalXP)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (owner) FloopelButton(s(Res.string.profile_manage), { model.tab(Destination.PROFILE) }, Modifier.fillMaxWidth().testTag("public-profile-manage"), secondary = true)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProfileTab(s(Res.string.itinerary), selection !in setOf("saved", "badges"), { model.publicProfileTab("") }, "profile-tab-itineraries")
            if (owner) ProfileTab(s(Res.string.profile_saved_tab), selection == "saved", { model.publicProfileTab("saved") }, "profile-tab-saved")
            ProfileTab(s(Res.string.badges), selection == "badges", { model.publicProfileTab("badges") }, "profile-tab-badges")
        }
        Column(Modifier.fillMaxWidth().heightIn(min = tabViewport).testTag("public-profile-tab-content"), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        when (selection) {
            "badges" -> ReadContent(state.publicBadges, model::refreshPublicProfileTab) { page ->
                if (page.items.isEmpty()) PublicBadgeEmpty()
                else {
                    BadgeTiles(page.items.take(3))
                    FloopelButton(s(Res.string.passport_all_badges) + " (" + page.total + ")",
                        { model.open(state.route.copy(extra = "badge-gallery")) },
                        Modifier.fillMaxWidth().testTag("all-public-badges"), secondary = true)
                }
            }
            "saved" -> if (owner) {
                PrivateProfileNote(s(Res.string.profile_saved_private))
                ReadContent(state.savedSpots, model::refreshPublicProfileTab) { page ->
                    if (page.spots.isEmpty()) EmptyContent()
                    page.spots.forEach { spot -> ProfileSavedSpot(spot, state.busy, { model.openEntry(spot) }, { model.removeProfileSavedSpot(spot.id) }) }
                    if (page.page < page.totalPages) NextPage(page.page, state.savedSpots, model::more)
                }
            }
            else -> {
                if (owner) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FloopelFilterChip(selection != "private", { model.publicProfileTab("") }, { Text(s(Res.string.profile_published)) })
                    FloopelFilterChip(selection == "private", { model.publicProfileTab("private") }, { Text(s(Res.string.profile_private)) })
                }
                if (selection == "private" && owner) {
                    PrivateProfileNote(s(Res.string.profile_plans_private))
                    ReadContent(state.publicPrivatePlans, model::refreshPublicProfileTab) { plans ->
                        if (plans.isEmpty()) EmptyContent()
                        plans.forEach { plan -> PrivateProfileItinerary(plan) { model.open(TravelerRoute(Destination.ITINERARY, plan.id)) } }
                    }
                } else ReadContent(state.publicPlans, model::refreshPublicProfileTab) { plans ->
                    if (plans.isEmpty()) EmptyContent()
                    plans.forEach { ProfileItineraryCard(it, model, visitor = !owner) }
                }
            }
        }
        }
        }
        }
    }
}

@Composable
private fun ProfileTab(label: String, active: Boolean, onClick: () -> Unit, tag: String) {
    FloopelTab(label, active, onClick, Modifier.testTag(tag), emphasized = true, horizontalPadding = 14.dp)
}

@Composable
private fun PrivateProfileNote(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(FloopelIcons.Lock, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Body(text)
    }
}

@Composable
private fun PrivateProfileItinerary(plan: OwnedItinerary, open: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Media(plan.coverUrl ?: plan.previewUrls.firstOrNull(), Modifier.fillMaxWidth().height(180.dp).clip(FloopelShape.publicationCover))
        Text(plan.title, style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp, lineHeight = 25.65.sp))
        if (plan.locations.isNotEmpty()) Body(plan.locations.joinToString(" · ") { it.name })
        Text(s(Res.string.catalog_itinerary_summary, plan.days, plan.stops), style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.primary)
        FloopelButton(s(Res.string.view_public_itinerary), open, Modifier.fillMaxWidth(), secondary = true)
    }
}

@Composable
private fun ProfileSavedSpot(spot: CatalogEntry, busy: Boolean, open: () -> Unit, remove: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Media(spot.coverUrl, Modifier.size(88.dp).clip(FloopelShape.media).clickable(role = Role.Button, onClick = open))
            Column(Modifier.weight(1f).clickable(role = Role.Button, onClick = open), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(spot.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                spot.locationName?.let { Body(it) }
                Rating(spot, list = true, compactComments = true)
            }
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                IconButton(remove, Modifier.requiredSize(48.dp), enabled = !busy) { Icon(FloopelIcons.Bookmark, s(Res.string.unsave_spot), tint = MaterialTheme.colorScheme.primary) }
            }
        }
    }
}

internal fun groupedProfileNumber(value: Long, separator: String = "."): String = value.toString().reversed().chunked(3).joinToString(separator).reversed()

@Composable
private fun PublicBadgeGallery(state: TravelerState, model: TravelerViewModel) {
    Column(Modifier.fillMaxSize()) {
        FloopelTopBar(s(Res.string.profile_badges_title), Modifier.testTag("traveler-top-bar"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), spacing = 8.dp, navigationIcon = {
                IconButton(model::back, Modifier.size(48.dp)) { Icon(FloopelIcons.ArrowBack, s(Res.string.back)) }
            }) {}
        Column(Modifier.fillMaxWidth().weight(1f).testTag("public-badge-gallery").verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            ReadContent(state.publicProfile, model::refresh) { profile ->
                if (profile.username == state.route.id && state.publicProfile.failure == null) {
                    val name = profile.displayName ?: profile.username
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        TravelerAvatar(profileInitials(name), 52.dp, profile.avatarUrl)
                        Column(Modifier.weight(1f)) {
                            Text(name, style = MaterialTheme.typography.titleMedium)
                            Body("@" + profile.username)
                        }
                        state.publicBadges.value?.let { page ->
                            Text(s(Res.string.profile_public_badge_count, page.total),
                                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    ReadContent(state.publicBadges, model::refreshPublicProfileTab) { page ->
                        if (page.items.isEmpty()) PublicBadgeEmpty() else BadgeTiles(page.items)
                        if (page.page < page.totalPages) NextPage(page.page, state.publicBadges, model::more)
                    }
                }
            }
        }
    }
}

@Composable
private fun PublicBadgeEmpty() {
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(FloopelIcons.EmojiEvents, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.primary)
        Text(s(Res.string.profile_no_public_badges), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}

@Composable
private fun BadgeTiles(badges: List<PublicProfileBadge>) {
    val selected = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth < 310.dp || androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f) 2 else 3
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            badges.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { badge ->
                        Surface(onClick = { selected.value = badge.id },
                            modifier = Modifier.weight(1f).fillMaxHeight().testTag("public-badge-" + badge.id),
                            shape = FloopelShape.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                BadgeArtwork(badge, Modifier.size(72.dp))
                                Text(badge.name, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                            }
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
    badges.firstOrNull { it.id == selected.value }?.let { badge ->
        TravelerSheet(badge.name, { selected.value = null }, Modifier.testTag("public-badge-detail")) {
            BadgeArtwork(badge, Modifier.align(Alignment.CenterHorizontally).size(176.dp))
            badge.image.alt.trim().takeIf { it.isNotBlank() && it != badge.name }?.let {
                Text(it, Modifier.fillMaxWidth().padding(bottom = 12.dp), textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun BadgeArtwork(badge: PublicProfileBadge, modifier: Modifier) {
    Media(badge.image.url, modifier, placeholderIcon = FloopelIcons.EmojiEvents,
        contentScale = androidx.compose.ui.layout.ContentScale.Fit, placeholderIconSize = 44.dp)
}
