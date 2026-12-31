package com.floopel.feature.traveler.presentation.friends

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.floopel.core.designsystem.component.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.resources.*

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import kotlin.math.abs

@Composable
internal fun HomeStories(state: TravelerState, model: TravelerViewModel) {
    val controller = model.friends ?: return
    val playback = controller.playback ?: return
    val ui = controller.visible(state)
    val groups = ui.authors
    if (groups.isNotEmpty() || ui.loading) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 7.dp)) {
            FriendSectionHeader(s(Res.string.friend_stories), model::followingFeed, compact = true)
            if (groups.isEmpty()) StoryAuthorsLoading()
            else LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(groups, key = { it.author.id }) { group ->
                    val author = group.author
                    val seen = !group.unseen
                    val description = s(if (seen) Res.string.friend_viewed else Res.string.friend_unseen, author.name)
                    Column(Modifier.width(64.dp).testTag("story-author-${author.id}")
                        .semantics { contentDescription = description }.clickable(role = Role.Button) {
                            playback.open(groups, author.id, ui.next)
                        }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box {
                            val line = if (seen) Brush.linearGradient(List(2) { MaterialTheme.colorScheme.outlineVariant })
                                else Brush.linearGradient(listOf(Color(0xff4b65ff), Color(0xff6334dc), Color(0xffe26185)))
                            TravelerAvatar(profileInitials(author.name), 56.dp, author.avatar,
                                Modifier.border(2.dp, line, CircleShape).padding(4.dp))
                            if (seen) Box(Modifier.align(Alignment.BottomEnd).size(21.dp)
                                .background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape)
                                .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape), contentAlignment = Alignment.Center) {
                                JournalIcon("action_check", 12.dp, MaterialTheme.colorScheme.surface)
                            }
                        }
                        Text(author.name.substringBefore(" "), fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
                if (ui.next != null) item {
                    if (ui.failed) TextButton(controller::retry) { Text(s(Res.string.retry)) }
                    else {
                        if (ui.loading) StoryAuthorsLoading(single = true)
                        LaunchedEffect(ui.next) { controller.more() }
                    }
                }
            }
        }
    }
    val frame = playback.frame.collectAsStateWithLifecycle().value
    val opening by playback.opening.collectAsStateWithLifecycle()
    if (frame == null && !opening) return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    val resumed = lifecycleState == Lifecycle.State.RESUMED
    TravelerDialog(onDismissRequest = playback::close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) { dismiss ->
        if (frame == null) {
            StoryOpening(dismiss)
            return@TravelerDialog
        }
        val active = frame.post
        key(active.key) {
            var elapsed by remember { mutableLongStateOf(frame.resumeAt) }
            var held by remember { mutableStateOf(false) }
            var imageReady by remember(active.cover) { mutableStateOf(active.cover.isNullOrBlank()) }
            val ready = resumed && imageReady && !frame.switchingAuthor
            LaunchedEffect(ready) {
                if (ready) {
                    withFrameNanos { }
                    withFrameNanos { }
                    if (playback.frame.value == frame) playback.presented(active)
                }
            }
            LaunchedEffect(held, ready) {
                if (held || !ready) return@LaunchedEffect
                val start = withFrameMillis { it } - elapsed
                while (elapsed < StoryDurationMillis && playback.frame.value == frame) {
                    elapsed = withFrameMillis { it - start }.coerceIn(0L, StoryDurationMillis)
                    playback.checkpoint(active.key, elapsed)
                }
                if (playback.frame.value == frame) playback.move(1)
            }
            StoryCard(active, frame.index, frame.count,
                elapsed.toFloat() / StoryDurationMillis, switching = frame.switchingAuthor, pause = { held = it },
                imageReady = imageReady, onImageSettled = { imageReady = true }, move = playback::move,
                close = dismiss,
                profile = { model.open(TravelerRoute(Destination.PUBLIC_PROFILE, active.author.username)) },
                detail = { model.openPost(active) })
        }
    }
}

@Composable
private fun StoryAuthorsLoading(single: Boolean = false) {
    LoadingLayout(Modifier.then(if (single) Modifier.width(64.dp) else Modifier.fillMaxWidth())
        .testTag("story-authors-loading")) { phase ->
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), userScrollEnabled = false) {
            items(if (single) 1 else 10) {
                Column(Modifier.width(64.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    LoadingBlock(Modifier.size(64.dp), phase, shape = CircleShape)
                    Box(Modifier.height(24.dp).padding(top = 6.dp), contentAlignment = Alignment.Center) {
                        LoadingBlock(Modifier.width(46.dp).height(12.dp), phase)
                    }
                }
            }
        }
    }
}

@Composable
private fun StoryClose(close: () -> Unit) {
    IconButton(close, Modifier.background(Color(0xaa111128), CircleShape).testTag("story-close")) {
        JournalIcon("panel_close", 20.dp, Color.White, s(Res.string.friend_close))
    }
}

@Composable
private fun StoryOpening(close: () -> Unit) {
    Box(Modifier.fillMaxSize().testTag("story-viewer").background(Color(0xff101128)).safeDrawingPadding()
        .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 28.dp)) {
        LoadingLayout(Modifier.fillMaxSize().testTag("story-opening")) { phase ->
            Row(Modifier.fillMaxWidth().padding(top = 18.dp, end = 56.dp).height(48.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LoadingBlock(Modifier.size(46.dp), phase, shape = CircleShape, onDarkCover = true)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LoadingBlock(Modifier.fillMaxWidth(.72f).height(18.dp), phase, onDarkCover = true)
                    LoadingBlock(Modifier.fillMaxWidth(.9f).height(13.dp), phase, onDarkCover = true)
                }
            }
            Spacer(Modifier.weight(1f))
            LoadingBlock(Modifier.width(118.dp).height(28.dp), phase, onDarkCover = true)
            Spacer(Modifier.height(14.dp))
            LoadingBlock(Modifier.fillMaxWidth(.88f).height(24.dp), phase, onDarkCover = true)
            Spacer(Modifier.height(12.dp))
            LoadingBlock(Modifier.fillMaxWidth(.67f).height(15.dp), phase, onDarkCover = true)
            Spacer(Modifier.height(16.dp))
            LoadingBlock(Modifier.fillMaxWidth().height(52.dp), phase, onDarkCover = true)
        }
        Box(Modifier.align(Alignment.TopEnd).padding(top = 18.dp)) { StoryClose(close) }
    }
}

@Composable
private fun StoryCard(
    post: FriendPost, index: Int, count: Int, progress: Float, switching: Boolean, pause: (Boolean) -> Unit,
    imageReady: Boolean, onImageSettled: () -> Unit, move: (Int) -> Unit,
    close: () -> Unit, profile: () -> Unit, detail: () -> Unit,
) {
    val next = s(Res.string.friend_next)
    val previous = s(Res.string.friend_previous)
    val step = s(Res.string.friend_progress, index + 1, count)
    val trip = post.kind == FeedKind.OPEN_TRIP
    val author = post.author
    val moveNow by rememberUpdatedState(move)
    Box(Modifier.fillMaxSize().background(Color(0xff101128)).testTag("story-viewer")
        .semantics {
            stateDescription = step
            customActions = if (switching) emptyList() else listOf(CustomAccessibilityAction(previous) { moveNow(-1); true },
                CustomAccessibilityAction(next) { moveNow(1); true })
        }.pointerInput(post.key, switching) {
            if (switching) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                pause(true)
                try {
                    var swipe = 0
                    while (true) {
                        val pointer = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        val delta = pointer.position - down.position
                        if (abs(delta.x) > 40.dp.toPx() && abs(delta.x) > abs(delta.y)) {
                            swipe = if (delta.x < 0) 1 else -1
                            pointer.consume()
                        }
                        if (!pointer.pressed) {
                            if (swipe != 0) moveNow(swipe)
                            break
                        }
                    }
                } finally { pause(false) }
            }
        }) {
        post.cover?.takeIf(String::isNotBlank)?.let {
            AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                onSuccess = { onImageSettled() }, onError = { onImageSettled() })
        }
        if (!imageReady || switching) {
            LoadingLayout(Modifier.fillMaxSize().testTag("story-cover-loading")) { phase ->
                LoadingBlock(Modifier.fillMaxSize(), phase, shape = androidx.compose.ui.graphics.RectangleShape,
                    onDarkCover = true)
            }
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0xd010142d),
            .33f to Color.Transparent, .72f to Color(0xba0d0c25), 1f to Color(0xff0d0c21))))
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 28.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(count) { i ->
                    Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = .45f))) {
                        val fill = if (i < index) 1f else if (i == index) progress else 0f
                        Box(Modifier.fillMaxWidth(fill).fillMaxHeight().background(Color.White))
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).clickable(enabled = !switching, onClick = profile), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TravelerAvatar(profileInitials(author.name), 42.dp, author.avatar,
                        Modifier.border(2.dp, Color.White, CircleShape).padding(2.dp))
                    Column {
                        Text(author.name, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Color.White)
                        val byline = listOf(post.place, post.publishedAt.travelerTimestamp())
                            .filter(String::isNotBlank).joinToString(" · ")
                        Text(byline, Modifier.testTag("story-byline"), fontSize = 14.sp, lineHeight = 19.sp, color = Color.White)
                    }
                }
                StoryClose(close)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Bottom) {
                Text(s(if (trip) Res.string.friend_trip else Res.string.friend_public_plan),
                    Modifier.background(if (trip) Color(0xffcdf8ec) else Color(0xffeef0ff), RoundedCornerShape(12.dp))
                        .padding(14.dp, 5.dp), color = if (trip) Color(0xff00614f) else Color(0xff3730a3),
                    fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp)
                Spacer(Modifier.height(14.dp))
                Text(post.title, Modifier.testTag("story-title"), color = Color.White, fontWeight = FontWeight.Bold,
                    fontSize = 24.sp, lineHeight = 28.sp)
                Spacer(Modifier.height(12.dp))
                val facts = if (trip) listOf(post.localTripDate().orEmpty(),
                    tripOpeningLabel(post.details.ifBlank { post.badge }, travelerMonths()))
                else listOf(post.place, post.badge, post.details)
                val details = facts.filter(String::isNotBlank).distinct().joinToString(" · ")
                if (details.isNotBlank()) Text(details, Modifier.testTag("story-facts"), color = Color.White,
                    fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
                post.summary?.takeIf(String::isNotBlank)?.let {
                    Spacer(Modifier.height(14.dp))
                    Text(it, color = Color.White, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.16).sp)
                }
            }
            Spacer(Modifier.height(12.dp))
            Button(detail, Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("story-detail"), enabled = !switching,
                shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.buttonColors(Color.White, Color(0xff3730a3),
                    disabledContainerColor = Color.White, disabledContentColor = Color(0xff3730a3))) {
                Text(s(if (trip) Res.string.friend_see_trip else Res.string.friend_see_plan))
            }
        }
    }
}
