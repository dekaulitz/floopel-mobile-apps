package com.floopel.feature.traveler.presentation.catalog

import com.floopel.feature.traveler.presentation.friends.*

import com.floopel.core.designsystem.component.FloopelNavigationIconButton
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.FloopelCatalogTypography
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.core.designsystem.theme.FloopelBrand
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.presentation.home.JournalPhotoRow
import com.floopel.feature.traveler.resources.*

/** Only derive a saved count from the owner's read, never from their published itineraries. */
internal fun SavedSpotPage.displayCount(): String = total?.coerceAtLeast(spots.size)?.toString()
    ?: if (page >= totalPages) spots.size.toString() else "${spots.size}+"

@Composable
internal fun PublicProfileContent(state: TravelerState, model: TravelerViewModel) {
    val identityOnly = state.currentPublicProfile()?.takeIf { it.restricted }
    if (identityOnly != null) {
        BoxWithConstraints(Modifier.fillMaxSize().testTag("public-profile-restricted")) {
            val compact = maxWidth <= 365.dp
            val scroll = rememberScrollState()
            Column(Modifier.verticalScroll(scroll)) { PublicProfileHeader(state, identityOnly, compact, model::refresh) }
            PublicProfileToolbar(compact, scroll.value != 0, model::back, null)
        }
        return
    }
    if (state.route.extra == "my-publications") {
        MyPublications(state, model)
        return
    }
    if (state.publicProfile.failure?.status in setOf(401, 403, 404)) {
        RestrictedProfile(model::back)
        return
    }
    if (state.route.extra == "badge-gallery") {
        PublicBadgeGallery(state, model)
        return
    }
    val profile = state.currentPublicProfile()
    if (state.organizerSourceId != null) {
        OrganizerProfile(state, model, profile)
        return
    }
    // The application's reader links only to the public projection. Never fall back to its private payload.
    if (state.route.applicantPreview && state.stack.getOrNull(state.stack.lastIndex - 1)?.destination == Destination.APPLICATION) {
        ApplicantProfile(state, model, profile)
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxWidth <= 365.dp
        val scroll = rememberLazyListState()
        val threshold = with(LocalDensity.current) { 72.dp.roundToPx() }
        val solidBar by remember(scroll, threshold) {
            derivedStateOf { scroll.firstVisibleItemIndex > 0 || scroll.firstVisibleItemScrollOffset >= threshold }
        }
        val spots = state.route.extra == "spots"
        val own = state.viewingOwnPublicProfile
        val privatePage = state.savedSpots.value.takeIf {
            own && !state.savedSpotsChanged && state.savedSpots.failure?.status !in setOf(401, 403, 404)
        }
        val published = if (spots) state.profileSpots else state.profilePlans
        val privateTab = spots && own
        val hidden = spots && !own && profile?.savedSpotsVisible != true
        val showPrivateNotice = privateTab && (state.preferences.takeUnless { it.loading || it.failure != null }
            ?.value?.showSavedSpots ?: profile?.savedSpotsVisible) != true
        val panel = if (privateTab) state.savedSpots else published
        val currentPage = if (privateTab) privatePage?.page else published.value?.page
        val lastPage = if (privateTab) privatePage?.totalPages else published.value?.totalPages
        val cards = remember(panel.value, profile, spots, privateTab, privatePage, hidden) {
            if (privateTab) privatePage?.spots.orEmpty().distinctBy { it.id }
            else if (hidden) emptyList()
            else if (spots) state.profileSpots.value?.items.orEmpty()
            else state.profilePlans.value?.items.orEmpty().filter { it.ownerUsername == profile?.username }.map { plan ->
                CatalogEntry(plan.id, plan.slug, plan.title, null, CatalogKind.ITINERARY,
                    plan.coverUrl ?: plan.coverPhoto?.url, locations = plan.locations, spotCount = plan.stopCount,
                    previewUrls = plan.previewUrls.ifEmpty { plan.previewPhotos.map { it.url } })
            }
        }
        val publishedDates = remember(state.profilePlans.value, profile?.username, spots) {
            if (spots) emptyMap() else state.profilePlans.value?.items.orEmpty()
                .filter { it.ownerUsername == profile?.username }.associate { it.id to it.publishedAt }
        }
        val rows = (cards.size + 1) / 2
        // Revalidate the public data on back. Restore only the scroll anchor, never the previous identity or photos.
        val restorePage = rememberSaveable { mutableIntStateOf(1) }
        val needsPage = currentPage != null && lastPage != null && currentPage < minOf(restorePage.intValue, lastPage)
        val gap = if (compact) 9.dp else 12.dp
        val minRowHeight = if (compact) 186.dp else 198.dp
        // Keep the tab anchor even when switching from a tall gallery to an empty or loading one.
        val footerHeight = (maxHeight - 76.dp - 74.dp - 24.dp - (minRowHeight + gap) * rows).coerceAtLeast(0.dp)
        if (profile == null) {
            PublicProfileHeader(state, null, compact, model::refresh)
        } else if (!hidden && restorePage.intValue > 1 && (currentPage == null || needsPage) && panel.failure == null) {
            if (needsPage && !panel.loading) LaunchedEffect(currentPage, spots) { model.more() }
            Column(Modifier.fillMaxSize()) {
                PublicProfileHeader(state, profile, compact, model::refresh)
                ProfileGalleryLoading(compact, Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
            }
        } else {
            LaunchedEffect(currentPage, panel.failure) { restorePage.intValue = 1 }
            LazyColumn(Modifier.fillMaxSize().testTag("public-profile-content"), state = scroll,
                contentPadding = PaddingValues(bottom = 24.dp)) {
                item("identity") { PublicProfileHeader(state, profile, compact, model::refresh) }
                if (model.friends != null) item("follow") { PublicFollowActions(state, model, profile) }
                item("tabs") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 12.dp)) {
                        ProfileTab(s(Res.string.itinerary), "tab_route", (state.profilePlans.value?.total ?: profile.itineraries)?.toString(),
                            !spots, compact, "profile-tab-itineraries") { model.publicProfileTab("") }
                        ProfileTab(s(Res.string.stop_spot_fallback), "tab_pin",
                            if (own) privatePage?.displayCount() else if (profile.savedSpotsVisible == true)
                                (state.profileSpots.value?.total ?: profile.spots)?.toString() else null,
                            spots, compact, "profile-tab-spots") { model.publicProfileTab("spots") }
                    }
                }
                if (showPrivateNotice) item("saved-visibility") {
                    Text(s(Res.string.public_saved_private),
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 12.dp),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
                        color = MaterialTheme.colorScheme.onSurface)
                }
                items(rows, key = { "gallery-$spots-${cards[it * 2].id}" }) { row ->
                    Box(Modifier.padding(horizontal = 20.dp).padding(bottom = gap)) {
                        JournalPhotoRow(cards.subList(row * 2, minOf(row * 2 + 2, cards.size)), !spots, { card ->
                            restorePage.intValue = currentPage ?: 1
                            if (spots) model.openEntry(card) else model.open(TravelerRoute(Destination.PUBLIC_PLAN, card.slug))
                        }, profile = true, compact = compact,
                            privateSaves = privateTab, publishedDates = publishedDates)
                    }
                }
                item("gallery-status-$spots") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).heightIn(min = footerHeight).testTag("public-profile-tab-content")) {
                        when {
                            !own && spots && state.profile.loading -> ProfileGalleryLoading(compact)
                            hidden -> Text(s(Res.string.public_spots_hidden), Modifier.fillMaxWidth().padding(top = 24.dp),
                                textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface)
                            panel.failure != null -> ErrorPanel(panel.failure, model::refreshPublicProfileTab)
                            currentPage == null -> ProfileGalleryLoading(compact)
                            cards.isEmpty() -> Body(s(when {
                                privateTab -> Res.string.journal_no_saved
                                spots -> Res.string.public_spots_empty
                                else -> Res.string.public_plans_empty
                            }))
                            lastPage != null && currentPage < lastPage -> NextPage(currentPage, panel, model::more) { ProfileGalleryLoading(compact) }
                        }
                        if (privateTab && currentPage != null && panel.failure == null && currentPage >= (lastPage ?: 0)) {
                            Column(Modifier.fillMaxWidth().padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                OpenSavedSpots(model)
                            }
                        }
                    }
                }
            }
        }
        PublicProfileToolbar(
            compact = compact, solid = solidBar, onBack = model::back,
            onBadges = if (profile == null) null else { { model.open(state.route.copy(extra = "badge-gallery")) } },
        )
    }
}

@Composable
private fun ProfileGalleryLoading(compact: Boolean, modifier: Modifier = Modifier) {
    LoadingLayout(modifier) { phase ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (compact) 9.dp else 12.dp)) {
            repeat(2) { LoadingBlock(Modifier.weight(1f).height(if (compact) 186.dp else 198.dp), phase) }
        }
    }
}

@Composable
private fun OpenSavedSpots(model: TravelerViewModel) {
    FloopelButton(s(Res.string.public_spots_open_saved), { model.open(TravelerRoute(Destination.SAVED_SPOTS, extra = "collection")) },
        Modifier.fillMaxWidth().testTag("profile-open-saved-spots"), secondary = true, inset = false)
}

@Composable
private fun ApplicantProfile(state: TravelerState, model: TravelerViewModel, profile: TravelerPublicProfile?) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        JournalToolbar(s(Res.string.trip_applicant_profile), model::back)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) content@{
            if (profile == null) {
                state.publicProfile.failure?.let { ErrorPanel(it, model::refresh) }
                if (state.publicProfile.loading) LoadingRows(1, avatar = true)
                return@content
            }
            val name = profile.displayName?.takeIf(String::isNotBlank) ?: profile.username
            Surface(onClick = { model.open(TravelerRoute(Destination.PUBLIC_PROFILE, profile.username)) },
                enabled = !state.busy, shape = RoundedCornerShape(20.dp), color = colors.primary,
                contentColor = colors.onPrimary, modifier = Modifier.fillMaxWidth().testTag("applicant-public-card")) {
                Row(Modifier.heightIn(min = 94.dp).padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    TravelerAvatar(profileInitials(name), 60.dp, profile.avatarUrl, labelStyle = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                            fontSize = 20.sp, lineHeight = 24.sp, letterSpacing = (-.5).sp)
                        Text("@" + profile.username, style = MaterialTheme.typography.bodyMedium,
                            fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = (-.15).sp)
                        state.publicProfileLevel()?.let { level ->
                            Box(Modifier.padding(top = 3.dp)) { PublicProfileLevelChip(level) }
                        }
                    }
                }
            }
            Text(s(Res.string.public_profile).uppercase(), color = colors.primary, fontWeight = FontWeight.Bold,
                fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = .72.sp)
            FloopelButton(s(Res.string.trip_return_application), model::back, Modifier.fillMaxWidth()
                .testTag("applicant-return"), enabled = !state.busy, inset = false)
        }
    }
}

@Composable
private fun OrganizerProfile(state: TravelerState, model: TravelerViewModel, profile: TravelerPublicProfile?) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        JournalToolbar(s(Res.string.public_profile), model::back)
        if (profile == null) {
            ReadContent(state.publicProfile, model::refresh, loading = { LoadingRows(1, Modifier.padding(20.dp), avatar = true) }) {}
            return@Column
        }
        StatusSummary(profile.displayName?.takeIf(String::isNotBlank) ?: "@${profile.username}", "@${profile.username}") {
            ReadContent(state.openTrip, model::refresh, loading = { LoadingSummary(withAvatar = true) }) { trip ->
                if (trip.id != state.organizerSourceId || trip.organizer.username.removePrefix("@") != profile.username)
                    return@ReadContent
                Text(s(Res.string.journal_org_label).uppercase(), color = colors.primary,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp,
                        letterSpacing = 0.72.sp, fontWeight = FontWeight.Bold))
                Row(Modifier.fillMaxWidth().testTag("organizer-trip").clickable(role = Role.Button, onClick = model::back),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Media(trip.banner?.url ?: trip.previewSpot?.spot?.coverUrl,
                        Modifier.size(82.dp, 76.dp).clip(RoundedCornerShape(12.dp)))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(trip.name, style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 17.sp, lineHeight = 23.sp, letterSpacing = (-0.255).sp, fontWeight = FontWeight.SemiBold))
                        val dates = if (trip.startsOn == trip.endsOn)
                            com.floopel.feature.traveler.presentation.trip.fullVisitDate(trip.startsOn)
                        else com.floopel.feature.traveler.presentation.trip.tripCatalogDate(trip.startsOn, trip.endsOn,
                            travelerMonths())
                        Text(dates, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 14.sp, lineHeight = 19.sp, letterSpacing = (-0.14).sp))
                    }
                    JournalIcon("chevron", 18.dp, colors.primary)
                }
            }
            FloopelButton(s(Res.string.journal_open_public_profile), {
                model.open(TravelerRoute(Destination.PUBLIC_PROFILE, profile.username))
            }, Modifier.fillMaxWidth().testTag("organizer-full"), secondary = true, inset = false)
        }
    }
}

private fun TravelerState.currentPublicProfile(): TravelerPublicProfile? =
    publicProfile.value?.takeIf { route.destination == Destination.PUBLIC_PROFILE && route.id.isNotBlank() &&
        it.username == route.id && !publicProfile.loading && publicProfile.failure == null }

/** Only the confirmed cover returned for this exact public identity may be shown. */
internal fun TravelerState.publicProfileCover(): String? =
    currentPublicProfile()?.bannerUrl?.takeIf(String::isNotBlank)

@Composable
private fun PublicProfileToolbar(compact: Boolean, solid: Boolean, onBack: () -> Unit,
    onBadges: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val iconOnly = LocalDensity.current.fontScale > 1.15f
    Row(
        Modifier.fillMaxWidth().testTag("traveler-top-bar")
            .background(if (solid) colors.surface else Color.Transparent)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
    ) {
        FloopelNavigationIconButton(onBack, Modifier.size(48.dp), shape = CircleShape, color = colors.surface, contentColor = colors.primary) {
            Box(contentAlignment = Alignment.Center) { Icon(FloopelIcons.ArrowBack, s(Res.string.back)) }
        }
        Text(s(Res.string.public_profile), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
            color = if (solid) colors.onSurface else Color.White)
        if (onBadges != null) Surface(onBadges, Modifier.testTag("public-profile-badges").sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            shape = FloopelShape.pill, color = colors.surface, contentColor = colors.primary) {
            Row(Modifier.padding(horizontal = if (iconOnly) 14.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                JournalIcon("medal", 19.dp, description = if (iconOnly) s(Res.string.badges) else null)
                if (!iconOnly) Text(s(Res.string.badges), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun PublicProfileHeader(state: TravelerState, profile: TravelerPublicProfile?, compact: Boolean, retry: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val height = if (compact) 146.dp else 164.dp
    val overlap = if (compact) 27.dp else 34.dp
    val avatar = if (compact) 84.dp else 96.dp
    Box(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(height).testTag("public-profile-cover").background(colors.primary)) {
            if (profile == null && state.publicProfile.loading) {
                LoadingBlock(Modifier.fillMaxSize().background(FloopelBrand.travelerStartup),
                    shape = androidx.compose.ui.graphics.RectangleShape, onDarkCover = true)
            } else ProfileCoverArtwork(state.publicProfileCover())
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = height - overlap)) {
            if (profile == null) {
                state.publicProfile.failure?.let { failure ->
                    Spacer(Modifier.height(overlap + 12.dp))
                    ErrorPanel(failure, retry)
                }
                if (state.publicProfile.loading && state.publicProfile.failure == null) LoadingLayout { phase ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 14.dp)) {
                        LoadingBlock(Modifier.size(avatar), phase, shape = CircleShape)
                        Column(Modifier.weight(1f).padding(top = overlap + 12.dp),
                            verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            LoadingBlock(Modifier.fillMaxWidth(.75f).height(18.dp), phase)
                            LoadingBlock(Modifier.fillMaxWidth(.52f).height(14.dp), phase)
                        }
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 14.dp)) {
                    Box(Modifier.size(avatar).testTag("public-profile-avatar").background(colors.surface, CircleShape),
                        contentAlignment = Alignment.Center) {
                        TravelerAvatar(profileInitials(profile.displayName ?: profile.username), avatar - 8.dp,
                            profile.avatarUrl, labelStyle = MaterialTheme.typography.headlineSmall)
                    }
                    Column(Modifier.weight(1f).padding(top = overlap + 12.dp)) {
                        if (profile.restricted) {
                            Text("@${profile.username}", Modifier.testTag("public-profile-name"), style = MaterialTheme.typography.titleLarge)
                            return@Column
                        }
                        Text(profile.displayName ?: profile.username, Modifier.testTag("public-profile-name"),
                            style = profileCoverNameStyle().copy(
                                lineHeightStyle = FloopelCatalogTypography.metadata.lineHeightStyle))
                        Spacer(Modifier.height(3.dp))
                        Text("@${profile.username}", style = FloopelCatalogTypography.detailMetadata.copy(fontSize = 14.sp, lineHeight = 19.sp),
                            color = colors.onSurfaceVariant)
                        state.publicProfileLevel()?.let { level ->
                            Spacer(Modifier.height(6.dp))
                            PublicProfileLevelChip(level)
                        }
                    }
                }
                profile.bio?.trim()?.takeIf(String::isNotEmpty)?.let {
                    Text(it, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.24).sp,
                        textMotion = androidx.compose.ui.text.style.TextMotion.Animated,
                        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
                }
            }
        }
    }
}

internal data class PublicProfileLevel(val number: Int, val name: String?)

/** Progress is scoped to the requested route. A retained value during refresh is not a public identity. */
internal fun TravelerState.publicProfileLevel(): PublicProfileLevel? {
    if (currentPublicProfile()?.restricted != false || publicProgress.loading || publicProgress.failure != null) return null
    val progress = publicProgress.value?.takeIf { it.level in 1..10 } ?: return null
    return PublicProfileLevel(progress.level, progress.levelName.trim().takeIf(String::isNotEmpty))
}

@Composable
private fun PublicProfileLevelChip(level: PublicProfileLevel) {
    val label = if (level.name == null) s(Res.string.passport_level_only, level.number)
        else s(Res.string.level, level.number, level.name)
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.testTag("public-profile-level").background(colors.primaryContainer, FloopelShape.card)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        JournalIcon("medal", 14.dp, tint = colors.onPrimaryContainer)
        Text(label, style = FloopelCatalogTypography.metadata.copy(fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.12).sp, textMotion = androidx.compose.ui.text.style.TextMotion.Animated),
            color = colors.onPrimaryContainer)
    }
}

@Composable
private fun RowScope.ProfileTab(label: String, icon: String, count: String?, active: Boolean, compact: Boolean,
    tag: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.weight(1f).heightIn(min = 50.dp).testTag(tag).semantics { selected = active }
        .clickable(role = Role.Tab, indication = null,
            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
            onClick = onClick), contentAlignment = Alignment.Center) {
        Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 7.dp)) {
            JournalIcon(icon, 19.dp, colors.primary)
            Text(label, Modifier.weight(1f, fill = false), color = colors.onSurface, style = MaterialTheme.typography.titleSmall,
                fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
            if (count != null) Box(Modifier.padding(bottom = 2.dp).sizeIn(minWidth = 23.dp, minHeight = 21.dp)
                .background(colors.primaryContainer, RoundedCornerShape(7.dp)).padding(horizontal = 5.dp),
                contentAlignment = Alignment.Center) {
                Text(count, color = colors.primary, style = MaterialTheme.typography.labelLarge,
                    fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
            }
        }
        HorizontalDivider(Modifier.align(Alignment.BottomCenter), if (active) 3.dp else 1.dp,
            if (active) colors.primary else colors.outlineVariant)
    }
}

@Composable
private fun RestrictedProfile(back: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        FloopelTopBar(s(Res.string.public_profile), Modifier.testTag("traveler-top-bar"), contentPadding = PaddingValues(horizontal = 14.dp), navigationIcon = {
            JournalBackButton(back)
        }) {}
        Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp).fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.extraLarge)
            .padding(horizontal = 20.dp, vertical = 38.dp).testTag("public-profile-restricted"),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            JournalIcon("profile_lock", 34.dp, MaterialTheme.colorScheme.primary)
            Text(s(Res.string.public_profile_missing), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text(s(Res.string.public_profile_restricted), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

internal fun groupedProfileNumber(value: Long, separator: String = "."): String = value.toString().reversed().chunked(3).joinToString(separator).reversed()

@Composable
private fun PublicBadgeGallery(state: TravelerState, model: TravelerViewModel) {
    Column(Modifier.fillMaxSize()) {
        JournalToolbar(s(Res.string.profile_badges_title), model::back)
        Column(Modifier.fillMaxWidth().weight(1f).testTag("public-badge-gallery").verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            ReadContent(state.publicProfile, model::refresh, loading = { LoadingRows(1, avatar = true) }) { profile ->
                if (profile.username == state.route.id && state.publicProfile.failure == null) {
                    val name = profile.displayName ?: profile.username
                    val badges = state.publicBadges
                    if (!badges.loading && badges.failure == null && badges.value?.let { it.total == 0 && it.items.isEmpty() } == true) {
                        PublicBadgeEmpty(name, model::back)
                        return@ReadContent
                    }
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
                    ReadContent(state.publicBadges, model::refreshPublicProfileTab, loading = { LoadingRows(avatar = true) }) { page ->
                        if (page.items.isNotEmpty()) BadgeTiles(page.items)
                        if (page.page < page.totalPages) NextPage(page.page, state.publicBadges, model::more) { LoadingRows(1, avatar = true) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PublicBadgeEmpty(name: String, back: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 300.dp).clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        JournalIcon("medal", 56.dp, MaterialTheme.colorScheme.primary)
        Text(s(Res.string.profile_no_public_badges), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(s(Res.string.public_badge_explanation, name), textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 22.sp, letterSpacing = (-0.24).sp))
    }
    FloopelButton(s(Res.string.photo_return), back, Modifier.fillMaxWidth()
        .testTag("public-badges-back"), secondary = true, inset = false)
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
