package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.domain.model.OpenTrip
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.resources.*
import kotlinx.datetime.LocalDate

@Composable
internal fun MarketHeading(showTitle: Boolean, area: String, date: LocalDate, months: List<String>, enabled: Boolean,
    selectArea: () -> Unit, filter: () -> Unit, applications: () -> Unit, create: () -> Unit) {
    val color = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = LocalDensity.current.fontScale
        val stacked = showTitle && maxWidth < 344.dp * scale
        val fullActions = maxWidth < 230.dp * scale
        val separateArea = maxWidth < 252.dp * scale
        Column {
            if (stacked) Text(s(Res.string.open_trip), style = type.headlineMedium)
            FlowRow(Modifier.fillMaxWidth(), itemVerticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (showTitle && !stacked) Text(s(Res.string.open_trip), Modifier.weight(1f), style = type.headlineMedium)
                val mine = s(Res.string.applications_yours)
                val actionWidth = if (fullActions) Modifier.fillMaxWidth() else Modifier
                TextButton(applications, actionWidth.heightIn(min = 48.dp).testTag("market-applications")
                    .semantics { contentDescription = mine }, enabled = enabled, contentPadding = PaddingValues(horizontal = 10.dp)) {
                    Text(s(Res.string.market_public_applications), style = type.labelMedium.copy(fontSize = 13.sp),
                        fontWeight = FontWeight.Bold)
                }
                if (!fullActions && (stacked || !showTitle)) Spacer(Modifier.weight(1f))
                val newTrip = s(Res.string.journal_new_open_trip)
                Surface(create, actionWidth.heightIn(min = 48.dp).widthIn(min = 114.dp).testTag("open-trip-new")
                    .semantics { contentDescription = newTrip }, enabled = enabled, shape = FloopelShape.pill,
                    color = color.primaryContainer, contentColor = color.primary) {
                    Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                        TravelPlus(Modifier.size(17.dp))
                        Text(s(Res.string.market_public_create), style = type.labelLarge.copy(fontSize = 15.sp))
                    }
                }
            }
            FlowRow(Modifier.fillMaxWidth(), itemVerticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val areaWidth = if (separateArea) Modifier.fillMaxWidth() else Modifier.weight(1f)
                Row(areaWidth.heightIn(min = 48.dp).testTag("market-location")
                    .clickable(enabled = enabled, role = Role.Button, onClick = selectArea),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    JournalIcon("pin", 18.dp, color.primary)
                    Text(area, Modifier.weight(1f, fill = false), style = type.labelLarge, color = color.primary,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Box(Modifier.rotate(90f)) { JournalIcon("chevron", 15.dp, color.primary) }
                }
                Box(Modifier.heightIn(min = 48.dp).clickable(enabled = enabled, role = Role.Button,
                    onClick = filter), contentAlignment = Alignment.Center) {
                    Text(months[date.month.ordinal] + " " + date.year, style = type.bodySmall.copy(fontSize = 14.sp),
                        color = color.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
internal fun MarketFilters(solo: Boolean, enabled: Boolean, open: () -> Unit, change: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(48.dp).testTag("market-filter").clickable(enabled = enabled, role = Role.Button, onClick = open),
            contentAlignment = Alignment.Center) {
            Box(Modifier.size(42.dp, 38.dp).background(colors.primaryContainer, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center) { JournalIcon("filter", 20.dp, colors.primary, s(Res.string.feed_filter)) }
        }
        listOf(false, true).forEach { onlySolo ->
            val active = solo == onlySolo
            Box(Modifier.heightIn(min = 48.dp).testTag(if (onlySolo) "market-solo" else "market-all")
                .semantics { selected = active }.clickable(enabled = enabled, role = Role.RadioButton) { change(onlySolo) },
                contentAlignment = Alignment.Center) {
                Surface(shape = FloopelShape.pill, border = if (active) null else BorderStroke(1.dp, colors.outlineVariant),
                    color = selectionColor(if (active) colors.primary else colors.surface),
                    contentColor = selectionColor(if (active) colors.onPrimary else colors.onSurfaceVariant)) {
                    Box(Modifier.heightIn(min = 38.dp).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                        Text(s(if (onlySolo) Res.string.market_public_solo else Res.string.market_public_all),
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp))
                    }
                }
            }
        }
    }
}

private val marketCardShape = RoundedCornerShape(18.dp)

@Composable
internal fun marketDateStyle() = MaterialTheme.typography.titleMedium.copy(
    fontSize = 20.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold)

@Composable
private fun marketTitleStyle() = MaterialTheme.typography.titleMedium.copy(
    fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold)

@Composable
private fun marketRouteStyle() = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp)

@Composable
internal fun MarketLoadingCards(continuation: Boolean = false) {
    // Match the trimmed line box, including the user's font scale and rounding to physical pixels.
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    fun lineHeight(style: androidx.compose.ui.text.TextStyle) =
        with(density) { measurer.measure("0", style).size.height.toDp() }
    val dateHeight = lineHeight(marketDateStyle())
    val titleHeight = lineHeight(marketTitleStyle())
    val routeHeight = lineHeight(marketRouteStyle())
    // The agenda already owns the horizontal gutter. Match its heading and card insets.
    LoadingLayout { phase ->
        if (!continuation) Row(Modifier.padding(top = 18.dp).height(dateHeight).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            LoadingBlock(Modifier.width(156.dp).height(19.dp), phase)
            LoadingBlock(Modifier.width(42.dp).height(12.dp), phase)
        }
        repeat(if (continuation) 1 else 2) {
            Column(Modifier.fillMaxWidth().padding(top = 16.dp).clip(marketCardShape)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, marketCardShape)) {
                LoadingBlock(Modifier.fillMaxWidth().height(120.dp).testTag("market-loading-cover"), phase,
                    shape = androidx.compose.ui.graphics.RectangleShape)
                Column(Modifier.padding(horizontal = 14.dp, vertical = 13.dp)) {
                    Box(Modifier.height(titleHeight), contentAlignment = Alignment.CenterStart) {
                        LoadingBlock(Modifier.fillMaxWidth(.68f).height(16.dp), phase)
                    }
                    Box(Modifier.padding(top = 4.dp).height(routeHeight), contentAlignment = Alignment.CenterStart) {
                        LoadingBlock(Modifier.fillMaxWidth(.84f).height(12.dp), phase)
                    }
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        LoadingBlock(Modifier.size(26.dp), phase, shape = androidx.compose.foundation.shape.CircleShape)
                        LoadingBlock(Modifier.width(76.dp).height(12.dp), phase)
                    }
                }
            }
        }
    }
}

@Composable
internal fun MarketDetailLoading() {
    LoadingLayout { phase ->
        LoadingBlock(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
            .height(232.dp), phase, shape = androidx.compose.ui.graphics.RectangleShape)
        Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.height(58.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                LoadingBlock(Modifier.size(46.dp), phase, shape = androidx.compose.foundation.shape.CircleShape)
                LoadingLines(phase)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            LoadingListItems(phase, 3, avatar = true)
            LoadingBlock(Modifier.fillMaxWidth().height(72.dp), phase, shape = marketCardShape)
        }
    }
}

@Composable
internal fun MarketTripRow(trip: OpenTrip, dates: String, open: () -> Unit) {
    val name = tripIdentityLabel(trip.organizer.displayName, trip.organizer.username, s(Res.string.trip_organizer))
    val first = trip.previewSpot
    val time = trip.routePreview?.firstArriveTime?.let { it.replace(':', '.') + " " + tripZoneAbbreviation(trip.timezone) }
    val route = trip.routePreview?.spotNames?.joinToString(" → ") ?: first?.spot?.title ?: trip.locations.joinToString(" · ") { it.name }
    val color = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val shape = marketCardShape
    val left = when (trip.remainingParticipants) {
        0 -> s(Res.string.trip_registration_full)
        1 -> s(Res.string.market_public_seat)
        else -> s(Res.string.market_public_seats, trip.remainingParticipants)
    }
    Column(Modifier.fillMaxWidth().padding(top = 16.dp).clip(shape).border(1.dp, color.outlineVariant, shape)
        .testTag("trip-catalog-action").clickable(role = Role.Button) {
            focus.clearFocus(force = true)
            keyboard?.hide()
            open()
        }) {
        Box(Modifier.fillMaxWidth().heightIn(min = 120.dp)) {
            Media(trip.banner?.url ?: first?.spot?.coverUrl, Modifier.matchParentSize())
            FlowRow(Modifier.fillMaxWidth().padding(12.dp).testTag("trip-catalog-schedule"),
                horizontalArrangement = if (time == null) Arrangement.End else Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (time != null) MarketPill(time, false)
                MarketPill(left, true)
            }
        }
        Column(Modifier.padding(horizontal = 14.dp, vertical = 13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(trip.name, Modifier.weight(1f), style = marketTitleStyle(),
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                JournalIcon("chevron", 18.dp, color.primary)
            }
            if (trip.startsOn != trip.endsOn) Body(dates)
            if (route.isNotBlank()) Text(route, Modifier.padding(top = 4.dp), style = marketRouteStyle(),
                color = color.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TravelerAvatar(profileInitials(name), 26.dp, trip.organizer.photoUrl ?: trip.organizer.appearance?.avatarUrl,
                    labelStyle = type.labelSmall)
                Text(name, Modifier.weight(1f), style = type.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp),
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (trip.publicInfo.soloFriendly == true) Text(s(Res.string.market_public_solo),
                    style = type.labelMedium.copy(fontSize = 13.sp), fontWeight = FontWeight.Bold, color = color.tertiary)
            }
        }
    }
}

@Composable
private fun MarketPill(label: String, capacity: Boolean) {
    Surface(shape = FloopelShape.pill, color = MaterialTheme.colorScheme.surface,
        contentColor = if (capacity) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface) {
        Text(label, Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, lineHeight = 18.sp), fontWeight = FontWeight.Bold)
    }
}
