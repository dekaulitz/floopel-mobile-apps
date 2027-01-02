package com.floopel.feature.traveler.presentation.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.SubcomposeAsyncImage
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.PersonalProfile
import com.floopel.feature.traveler.domain.model.TravelerPassport
import com.floopel.feature.traveler.presentation.DeviceLocationState
import com.floopel.feature.traveler.presentation.LoadingBlock
import com.floopel.feature.traveler.presentation.rememberTravelerImageRequest
import com.floopel.feature.traveler.presentation.TravelerAvatar
import com.floopel.feature.traveler.presentation.s
import com.floopel.feature.traveler.presentation.trip.fullVisitDate
import com.floopel.feature.traveler.resources.*
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

private val SearchHeight = 56.dp
private val CoverOverlay = Brush.verticalGradient(
    0f to Color(0xDB101337), .25f to Color(0xAD161836), .48f to Color(0x29141430),
    .84f to Color(0xD610142E), 1f to Color(0xE610142E),
)

@Composable
internal fun JournalIcon(name: String, size: Dp, tint: Color = LocalContentColor.current, description: String? = null) {
    AsyncImage(Res.getUri("files/journal_$name.svg"), description, Modifier.size(size), colorFilter = ColorFilter.tint(tint))
}

/** Jurnal Jogja 2291:79039. The photograph grows with the text, keeping the search field on its edge. */
@Composable
internal fun HomeHeader(
    profile: PersonalProfile?,
    unread: Int,
    device: DeviceLocationState,
    cover: String?,
    loading: Boolean,
    onProfile: () -> Unit,
    onInvitations: () -> Unit,
    onNotifications: () -> Unit,
    onLocation: () -> Unit,
    onSearch: () -> Unit,
    partial: Boolean = false,
    directoryAvailable: Boolean = false,
) {
    Box(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().padding(bottom = SearchHeight / 2).testTag("home-cover")
            .background(FloopelBrand.travelerStartup)) {
            Box(Modifier.matchParentSize().testTag("home-cover-photo")) {
                HomeCoverPhoto(cover, loading)
                Spacer(Modifier.matchParentSize().background(CoverOverlay))
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = FloopelSpace.gutter)
                .padding(top = FloopelSpace.large, bottom = SearchHeight / 2 + 6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).heightIn(min = FloopelControlSize.touchTarget).testTag("home-profile")
                        .clickable(role = Role.Button, onClickLabel = s(Res.string.profile), onClick = onProfile),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        TravelerAvatar(profile?.firstName?.take(1).orEmpty() + profile?.lastName?.take(1).orEmpty(),
                            40.dp, profile?.avatarUrl, Modifier.background(Color.White, CircleShape).padding(2.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(if (profile == null) s(Res.string.greeting_guest) else s(Res.string.greeting, profile.firstName),
                                style = MaterialTheme.typography.titleMedium, color = Color.White,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
                            Text(fullVisitDate(today.toString()), style = MaterialTheme.typography.labelMedium, color = Color.White)
                        }
                    }
                    HeaderAction("mail", s(Res.string.profile_trip_invites), onInvitations)
                    Box {
                        HeaderAction("bell", s(Res.string.notifications), onNotifications)
                        if (unread > 0) {
                            Box(Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-3).dp)
                                .testTag("home-notification-badge").sizeIn(minWidth = 20.dp, minHeight = 20.dp)
                                .background(Color(0xFFEEF0FF), CircleShape).padding(horizontal = 3.dp),
                                contentAlignment = Alignment.Center) {
                                Text(unread.toString(), style = FloopelCatalogTypography.mediaParent,
                                    fontWeight = FontWeight.Bold, color = FloopelBrand.travelerStartup)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(79.dp))
                HomeLocation(device, onLocation)
            }
        }
        JournalSearch(Modifier.align(Alignment.BottomCenter).padding(horizontal = FloopelSpace.gutter), onSearch,
            label = s(when {
                partial -> Res.string.home_search_hint
                directoryAvailable -> Res.string.home_search_with_travelers
                else -> Res.string.home_cover_search
            }))
    }
}

@Composable
private fun HomeCoverPhoto(cover: String?, loading: Boolean) {
    @Composable fun Relief() {
        AsyncImage(Res.getUri("files/home_relief.svg"), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
    val request = rememberTravelerImageRequest(cover)
    when {
        request != null -> SubcomposeAsyncImage(request, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
            loading = { LoadingBlock(Modifier.fillMaxSize()) }, error = { Relief() })
        loading -> LoadingBlock(Modifier.fillMaxSize())
        else -> Relief()
    }
}

@Composable
private fun HeaderAction(icon: String, label: String, onClick: () -> Unit) {
    Surface(onClick, modifier = Modifier.size(FloopelControlSize.touchTarget), shape = CircleShape,
        color = Color.White, contentColor = FloopelBrand.travelerStartup) {
        Box(contentAlignment = Alignment.Center) { JournalIcon(icon, 22.dp, description = label) }
    }
}

@Composable
private fun HomeLocation(device: DeviceLocationState, onClick: () -> Unit) {
    val label = device.location.value?.catalogLocation?.name?.takeIf(String::isNotBlank)
        ?: device.label?.takeIf(String::isNotBlank)

    Row(Modifier.heightIn(min = FloopelControlSize.touchTarget).testTag("home-device-location")
        .clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        JournalIcon("location", 20.dp, Color.White)
        if (device.locating && label == null) {
            val locatingLabel = s(Res.string.home_location_loading)
            LoadingBlock(Modifier.weight(1f, fill = false).width(128.dp).height(20.dp)
                .semantics { contentDescription = locatingLabel }, onDarkCover = true)
        } else Text(label ?: s(Res.string.quest_filter_choose_location), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold, color = Color.White, fontSize = 18.sp, lineHeight = 24.sp)
        JournalIcon("chevron", 17.dp, Color.White)
    }
}

@Composable
internal fun JournalSearch(modifier: Modifier, onClick: () -> Unit,
    label: String = s(Res.string.home_cover_search), tag: String = "home-search-launcher") {
    val colors = MaterialTheme.colorScheme
    Surface(onClick, modifier.fillMaxWidth().testTag(tag), shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, colors.outlineVariant), shadowElevation = 4.dp, color = colors.surface) {
        Row(Modifier.heightIn(min = SearchHeight).padding(start = 18.dp, end = FloopelSpace.small),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            JournalIcon("search", 22.dp, colors.primary)
            Text(label, Modifier.weight(1f), style = FloopelCatalogTypography.detailScore,
                color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.size(40.dp).background(colors.primaryContainer, RoundedCornerShape(13.dp)),
                contentAlignment = Alignment.Center) { JournalIcon("go", 20.dp, colors.primary) }
        }
    }
}

@Composable
internal fun HomeQuickAccess(
    passport: TravelerPassport?,
    showShortcuts: Boolean,
    onPassport: () -> Unit,
    onSpots: () -> Unit,
    onLocations: () -> Unit,
    onOpenTrips: () -> Unit,
    onQuests: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(horizontal = FloopelSpace.gutter).padding(top = if (showShortcuts) FloopelSpace.medium else 14.dp),
        verticalArrangement = Arrangement.spacedBy(FloopelSpace.medium)) {
        Row(Modifier.fillMaxWidth().heightIn(min = FloopelControlSize.touchTarget).testTag("home-passport")
            .clickable(role = Role.Button, onClick = onPassport), horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalAlignment = Alignment.CenterVertically) {
            JournalIcon("passport", 22.dp, colors.tertiary)
            Text(passport?.let { s(Res.string.level, it.level, it.levelName) + " · " + s(Res.string.xp, it.xp) }.orEmpty(),
                Modifier.weight(1f), style = FloopelCatalogTypography.detailScore, color = colors.onSurfaceVariant)
            Text(s(Res.string.passport), style = MaterialTheme.typography.labelLarge, color = colors.primary)
            JournalIcon("passport_chevron", 18.dp, colors.primary)
        }
        if (showShortcuts) Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).testTag("home-shortcuts"),
            horizontalArrangement = Arrangement.spacedBy(FloopelSpace.small)) {
            Shortcut("spot", s(Res.string.stop_spot_fallback), onSpots)
            Shortcut("pin", s(Res.string.map_location_field), onLocations)
            Shortcut("route", s(Res.string.open_trip), onOpenTrips)
            Shortcut("quest", s(Res.string.quests), onQuests)
        }
    }
}

@Composable
private fun RowScope.Shortcut(icon: String, label: String, onClick: () -> Unit) {
    Surface(onClick, modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 70.dp),
        shape = FloopelShape.control, color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.primary) {
        Column(Modifier.padding(horizontal = 2.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
            JournalIcon(icon, 23.dp)
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                lineHeight = 17.sp, textAlign = TextAlign.Center)
        }
    }
}
