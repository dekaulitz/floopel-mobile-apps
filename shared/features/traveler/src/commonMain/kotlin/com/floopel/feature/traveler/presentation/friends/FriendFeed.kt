package com.floopel.feature.traveler.presentation.friends

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.floopel.feature.traveler.presentation.trip.tripCatalogDate
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.floopel.core.designsystem.component.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.catalog.CommunityCardText
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.resources.*

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage

@Composable
internal fun FriendPost.localTripDate(): String? {
    val date = tripDate?.takeIf { kind == FeedKind.OPEN_TRIP } ?: return null
    return tripCatalogDate(date, date, travelerMonths())
}

@Composable
internal fun FriendSectionHeader(title: String, all: () -> Unit, compact: Boolean = false) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 22.sp)
        Text(s(Res.string.friend_see_all), Modifier.testTag("friend-all").clickable(role = Role.Button, onClick = all)
            .padding(horizontal = 6.dp, vertical = if (compact) 5.dp else 3.dp), color = MaterialTheme.colorScheme.primary,
            fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
    }
    Spacer(Modifier.height(if (compact) 8.dp else 12.dp))
}

@Composable
internal fun FollowingPreview(state: TravelerState, model: TravelerViewModel) {
    val controller = model.friends?.takeIf { it.activityAvailable } ?: return
    val ui = controller.visible(state)
    if (ui.unavailable || state.route.destination != Destination.PROFILE) return
    if (ui.loading && ui.posts.isEmpty()) {
        Column {
            FriendSectionHeader(s(Res.string.friend_preview), model::followingFeed)
            LoadingLayout(Modifier.testTag("profile-preview-loading")) { phase ->
                repeat(3) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 68.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LoadingBlock(Modifier.size(44.dp).clip(CircleShape), phase)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            LoadingBlock(Modifier.fillMaxWidth(.86f).height(16.dp), phase)
                            LoadingBlock(Modifier.fillMaxWidth(.68f).height(13.dp), phase)
                        }
                    }
                }
            }
        }
        return
    }
    if (ui.source?.destination != Destination.PROFILE) return
    // A failed summary already has its own retry next to the follow counts.
    if (ui.failed && ui.posts.isEmpty()) return
    Column {
        FriendSectionHeader(s(Res.string.friend_preview), model::followingFeed)
        when {
            ui.previewFailed -> {
                Text(s(Res.string.friend_failed), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium)
                TextButton(controller::retry, Modifier.testTag("friend-preview-retry")) { Text(s(Res.string.retry)) }
            }
            ui.posts.isEmpty() -> {
                val message = if (ui.totals?.following == 0) Res.string.friend_no_following else Res.string.friend_empty_feed
                Text(s(message), Modifier.testTag("friend-preview-empty"),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (ui.totals?.following == 0) TextButton(model::exploreCommunity, Modifier.testTag("friend-explore")) {
                    Text(s(Res.string.friend_explore_community))
                }
            }
        }
        val ring = Brush.linearGradient(listOf(Color(0xFF4B65FF), Color(0xFF6334DC), Color(0xFFE26185)))
        ui.posts.take(3).forEach { post ->
            val author = post.author
            val trip = post.kind == FeedKind.OPEN_TRIP
            val kind = s(if (trip) Res.string.friend_trip else Res.string.friend_public_plan)
            val openAuthor = { model.open(TravelerRoute(Destination.PUBLIC_PROFILE, author.username)) }
            val openPost = { model.openPost(post) }
            val profileLabel = s(Res.string.public_profile)
            Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).testTag("friend-preview-${post.key}")
                .clickable(role = Role.Button, onClickLabel = s(if (trip) Res.string.friend_see_trip else Res.string.friend_see_plan),
                    onClick = openPost).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                TravelerAvatar(profileInitials(author.name), 38.dp, author.avatar,
                    Modifier.size(44.dp).testTag("friend-preview-avatar-${post.key}").clip(CircleShape)
                        .semantics { contentDescription = author.name }
                        .clickable(role = Role.Button, onClickLabel = profileLabel, onClick = openAuthor)
                        .border(1.5.dp, ring, CircleShape).padding(3.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    // An explicit hit inside the title wins over the author's expanded touch target.
                    // The parent row exposes this same action to accessibility services.
                    Text(post.title, Modifier.fillMaxWidth().pointerInput(model, post) { detectTapGestures { openPost() } },
                        fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = (-.2).sp, fontWeight = FontWeight.Bold)
                    Text("${author.name} · $kind", Modifier.testTag("friend-preview-author-${post.key}")
                        .clickable(role = Role.Button, onClickLabel = profileLabel, onClick = openAuthor),
                        fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = (-.2).sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
internal fun FollowingFeed(state: TravelerState, model: TravelerViewModel, height: Dp) {
    val controller = model.friends ?: return
    val ui = controller.visible(state)
    var filterHeight by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    Column {
        BoxWithConstraints(Modifier.fillMaxWidth().onSizeChanged { filterHeight = it.height }) {
            val compact = maxWidth < 290.dp
            val filters = listOf(
                Triple(null, Res.string.friend_all, if (compact) 73.dp else 77.dp),
                Triple(FeedKind.ITINERARY, Res.string.friend_plan, if (compact) 91.dp else 95.dp),
                Triple(FeedKind.OPEN_TRIP, Res.string.friend_trip, if (compact) 98.dp else 102.dp),
            )
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((kind, name, width) in filters) {
                    val active = ui.filter == kind
                    Box(Modifier.widthIn(min = width).heightIn(min = 36.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(selectionColor(if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow))
                        .testTag("feed-filter-${kind?.name ?: "all"}").semantics { selected = active }
                        .clickable(role = Role.Button) { controller.filter(kind) }
                        .padding(horizontal = if (compact) 12.dp else 14.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                        Text(s(name), fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 19.sp,
                            color = selectionColor(if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant))
                    }
                }
            }
        }
        if (filterHeight == 0) return@Column
        // Both the filters and the scrollable list share the space below the Community header.
        val viewport = (height - with(density) { filterHeight.toDp() }).coerceAtLeast(160.dp)
        key(ui.filter) {
            val list = rememberLazyListState()
            LaunchedEffect(ui.source, ui.loading, ui.failed, ui.posts.size, ui.next) {
                val position = controller.returnPosition ?: return@LaunchedEffect
                if (ui.source == null || ui.loading || ui.failed) return@LaunchedEffect
                if (position.viewer == ui.source.owner && position.filter == ui.filter) {
                    // Re-read only as far as the previous viewport, using fresh cursors.
                    if (ui.posts.size < position.size && ui.next != null) {
                        controller.more()
                        return@LaunchedEffect
                    }
                    if (ui.posts.isNotEmpty()) list.scrollToItem(minOf(position.index, ui.posts.lastIndex), position.offset)
                }
                controller.returnPosition = null
            }
            LazyColumn(Modifier.fillMaxWidth().height(viewport).testTag("friend-feed"), state = list) {
                if (ui.posts.isEmpty() && ui.loading) item {
                    LoadingLayout(Modifier.fillMaxWidth().testTag("friend-feed-loading")) { phase ->
                        repeat(2) { PublicationLoadingCard(phase) }
                    }
                }
                if (ui.posts.isEmpty() && !ui.loading && !ui.failed) item {
                    val empty = when {
                        ui.filter != null -> Res.string.friend_empty_filter
                        ui.totals?.following == 0 -> Res.string.friend_no_following
                        else -> Res.string.friend_empty_feed
                    }
                    Text(s(empty), Modifier.padding(vertical = 18.dp))
                    if (ui.filter != null) TextButton({ controller.filter(null) }) { Text(s(Res.string.friend_all)) }
                    else if (ui.totals?.following == 0) TextButton({ model.communityTab(0) }) {
                        Text(s(Res.string.friend_open_community))
                    }
                }
                items(ui.posts, key = { it.key }) { post ->
                      Column(resultMotion()) {
                      FeedCard(post, model) {
                            val first = list.firstVisibleItemIndex
                            val last = list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: first
                            controller.returnPosition = FriendController.Position(state.identity.generation,
                                ui.filter, first, list.firstVisibleItemScrollOffset, minOf(ui.posts.size, last + 1))
                        }
                          }
              }
                if (ui.loading && ui.posts.isNotEmpty()) item {
                    LoadingLayout { phase -> PublicationLoadingCard(phase) }
                }
                item { FriendFeedback(ui, controller) }
                if (!ui.locked && ui.next != null) item {
                    TextButton(controller::more, Modifier.testTag("feed-more")) { Text(s(Res.string.friend_more)) }
                }
            }
        }
    }
}

@Composable
private fun FeedCard(post: FriendPost, model: TravelerViewModel, rememberPosition: () -> Unit) {
    val author = post.author
    val trip = post.kind == FeedKind.OPEN_TRIP
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 9.dp).heightIn(min = 48.dp)
        .testTag("feed-author-${post.key}").clickable {
            rememberPosition()
            model.open(TravelerRoute(Destination.PUBLIC_PROFILE, author.username))
        }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        TravelerAvatar(profileInitials(author.name), 40.dp, author.avatar)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(author.name, style = CommunityCardText.author)
            Text("@${author.username}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = CommunityCardText.metadata)
        }
        Text(post.publishedAt.travelerDate(), Modifier.testTag("feed-published-${post.key}").widthIn(max = 108.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = CommunityCardText.metadata)
    }
    Box(Modifier.fillMaxWidth().heightIn(min = if (post.cover == null) 110.dp else 184.dp)
        .clip(RoundedCornerShape(16.dp)).background(Color(0xff1a1a35))
        .testTag("feed-post-${post.key}").clickable(
            role = Role.Button, onClickLabel = s(if (trip) Res.string.friend_see_trip else Res.string.friend_see_plan)
        ) { rememberPosition(); model.openPost(post) }) {
        post.cover?.let { AsyncImage(it, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            0f to Color(0x0d0e0f28), .5f to Color(0x260e0f28), 1f to Color(0xe00e0f28))))
        Column(Modifier.fillMaxWidth().align(Alignment.BottomStart).padding(16.dp)
            .padding(top = if (post.badge.isBlank()) 0.dp else 42.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val kindLabel = s(if (trip) Res.string.friend_trip else Res.string.friend_public_plan)
            Text(kindLabel.uppercase(), color = Color.White, fontWeight = FontWeight.Bold,
                fontSize = 11.sp, lineHeight = 15.sp)
            Text(post.title, color = Color.White, style = CommunityCardText.title)
            val info = listOfNotNull(post.localTripDate(), post.place.takeIf { it.isNotBlank() })
            if (info.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (!trip) JournalIcon("feed_pin", 16.dp, Color.White)
                Text(info.joinToString("  ·  "), color = Color.White, style = if (trip)
                    CommunityCardText.location.copy(fontSize = 14.sp, lineHeight = 18.sp, letterSpacing = 0.sp)
                    else CommunityCardText.location)
            }
        }
        if (post.badge.isNotBlank()) Text(post.badge, Modifier.align(Alignment.TopEnd).padding(13.dp)
            .background(Color(0xD610142B), RoundedCornerShape(10.dp)).padding(10.dp, 6.dp),
            color = Color.White, style = CommunityCardText.badge)
    }
    Spacer(Modifier.height(13.dp))
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}
