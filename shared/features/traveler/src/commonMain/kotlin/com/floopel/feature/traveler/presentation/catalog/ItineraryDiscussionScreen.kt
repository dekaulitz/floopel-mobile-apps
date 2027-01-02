package com.floopel.feature.traveler.presentation.catalog

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.FloopelFormTextField
import com.floopel.core.designsystem.component.FloopelNavigationIconButton
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.resources.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.datetime.TimeZone
import kotlin.time.Clock
import kotlin.time.Instant

/** The reader stays mounted. The draft and any uncertain write belong to the current source. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderCommentSheet(state: TravelerState, model: TravelerViewModel, windowStyle: @Composable (Boolean) -> Unit) {
    val comments = state.spotContent.comments
    val scope = comments.scope ?: return
    // A single clock for the visible thread, including expanded replies.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val clock = produceState(Clock.System.now(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = Clock.System.now()
                delay(15_000L)
            }
        }
    }
    val busy by rememberUpdatedState(state.busy)
    val sending = state.foregroundWrite?.takeIf {
        busy && (it == ForegroundWrite.COMMENT || it == ForegroundWrite.REPLY)
    }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || !busy })
    val colors = MaterialTheme.colorScheme
    val exit = rememberSheetExit(model::dismissDiscussion, sheet)
    ModalBottomSheet(
        onDismissRequest = exit::hidden,
        sheetState = sheet, dragHandle = null,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        scrimColor = Color(0xFF10101A).copy(alpha = .44f),
        containerColor = colors.surface,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().imePadding()) {
            val cap = maxHeight * .8f
            Column(Modifier.fillMaxWidth().heightIn(max = cap)
                .testTag(when (scope.target) {
                    CommentTarget.ITINERARY -> "itinerary-discussion"
                    CommentTarget.OPEN_TRIP -> "open-trip-discussion"
                    else -> "spot-comments-sheet"
                })) {
                Spacer(Modifier.padding(top = 10.dp).size(40.dp, 4.dp).align(Alignment.CenterHorizontally)
                    .background(colors.onSurfaceVariant.copy(alpha = .28f), CircleShape))
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, top = 10.dp, end = 10.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    val headerLines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(s(Res.string.journal_plan_discussion), Modifier.weight(1f, fill = false).semantics { heading() },
                                style = MaterialTheme.typography.titleLarge.copy(lineHeight = 24.sp, lineHeightStyle = headerLines))
                            comments.total?.let { count ->
                                Box(Modifier.padding(start = 8.dp, bottom = 2.dp).sizeIn(minWidth = 23.dp, minHeight = 21.dp)
                                    .background(colors.primaryContainer, RoundedCornerShape(7.dp)).padding(horizontal = 7.dp),
                                    contentAlignment = Alignment.Center) {
                                    Text(catalogCount(count, s(Res.string.catalog_decimal_separator)),
                                        color = colors.primary, style = MaterialTheme.typography.labelMedium.copy(
                                            fontSize = 13.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
                                            lineHeightStyle = headerLines))
                                }
                            }
                        }
                        Text(scope.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp, lineHeightStyle = headerLines))
                    }
                    if (sending != null) Spacer(Modifier.size(48.dp))
                    else FloopelNavigationIconButton(exit::close, enabled = !state.busy) {
                        Icon(FloopelIcons.Close, s(Res.string.spot_comments_close))
                    }
                }
                HorizontalDivider(color = colors.outlineVariant)
                if (state.busy && state.submittingWrite && state.foregroundWrite == null) TravelerProgressBar()
                val page = comments.page
                val composer = page.value != null && page.failure == null
                val floor = when {
                    !composer -> 333.dp
                    comments.replyTo != null -> 256.dp
                    else -> 260.dp
                }
                LazyColumn(
                    Modifier.weight(1f, fill = false).fillMaxWidth()
                        .heightIn(min = floor).testTag("discussion-list"),
                    contentPadding = PaddingValues(start = 20.dp, top = 16.dp, end = 20.dp, bottom = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(15.dp),
                ) {
                    if (comments.writeFailure != null || page.failure != null) item {
                        ReadErrors(comments.writeFailure, page.failure) { model.loadSpotComments() }
                    } else if (page.loading && page.value == null) item { LoadingRows(avatar = true) }
                    if (!page.loading && page.failure == null && comments.writeFailure == null &&
                        page.value?.items?.isEmpty() == true && page.value.nextCursor == null) {
                        item("empty-discussion") { EmptyDiscussion() }
                    }
                    val rows = page.value?.items.orEmpty()
                    items(rows, key = { it.id }) { comment ->
                        CompositionLocalProvider(LocalSheetExit provides exit) {
                            CommentThread(comment, state, model, clock.value, sheet.currentValue == SheetValue.Expanded)
                        }
                        if (comment.id != rows.lastOrNull()?.id)
                            HorizontalDivider(Modifier.padding(start = 52.dp, top = 4.dp), color = colors.outlineVariant)
                    }
                    if (comments.focusId != null) item("all-comments") {
                        TextButton(onClick = model::showAllTripComments, enabled = !state.busy,
                            modifier = Modifier.fillMaxWidth().testTag("discussion-all-comments")) {
                            Text(s(Res.string.discussion_all_comments))
                        }
                    }
                    page.value?.nextCursor?.let { cursor -> item { NextPage(cursor, page, { model.loadSpotComments(true) }) { LoadingRows(1, avatar = true) } } }
                }
                if (comments.awaitingConfirmation) {
                    Text(s(Res.string.unknown_outcome), Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("spot-comment-unknown").semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodySmall, color = colors.error)
                }
                if (composer) CommentComposer(state, model, sending)
            }
        }
        comments.report?.let { CommentReportDialog(it, state, model, windowStyle) }
    }
}

@Composable
private fun EmptyDiscussion() {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 200.dp).testTag("discussion-empty"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Icon(FloopelIcons.ChatBubbleOutline, null, Modifier.padding(bottom = 4.dp).size(32.dp),
            tint = MaterialTheme.colorScheme.primary)
        Text(s(Res.string.journal_no_comments), style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold, fontSize = 16.sp, textAlign = TextAlign.Center)
        Text(s(Res.string.discussion_empty_prompt), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun DiscussionAvatar(initials: String, url: String?) {
    TravelerAvatar(initials, 32.dp, url, labelStyle = MaterialTheme.typography.labelMedium.copy(
        fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium))
}

@Composable
private fun CommentComposer(state: TravelerState, model: TravelerViewModel, sending: ForegroundWrite?) {
    val comments = state.spotContent.comments
    val colors = MaterialTheme.colorScheme
    val tooLong = visibleCharacterCount(comments.draft) > 100
    val enabled = !state.busy && comments.canSubmit
    HorizontalDivider(color = colors.outlineVariant)
    comments.replyTo?.let { reply ->
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            val name = reply.username.removePrefix("@")
            val caption = s(Res.string.spot_replying_to, name)
            Text(buildAnnotatedString {
                append(caption)
                val start = caption.indexOf("@$name")
                if (start >= 0 && name.isNotBlank()) addStyle(
                    SpanStyle(color = colors.primary, fontWeight = FontWeight.SemiBold), start, start + name.length + 1)
            }, Modifier.weight(1f).padding(top = 6.dp), color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp, lineHeight = 19.sp),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sending != null) Spacer(Modifier.size(48.dp))
            else FloopelNavigationIconButton({ model.replyToSpotComment(null) }, enabled = !state.busy) {
                Icon(FloopelIcons.Close, s(Res.string.spot_reply_cancel), Modifier.padding(top = 6.dp).size(22.dp))
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = if (comments.replyTo == null) 12.dp else 0.dp,
        end = 16.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val profile = state.profile.value.takeIf { state.profile.failure == null }
        DiscussionAvatar(profile?.let { profileInitials("${it.firstName} ${it.lastName}") }.orEmpty(), profile?.avatarUrl)
        val density = LocalDensity.current
        val draftStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 22.sp)
        var draftHeight by remember(comments.scope?.id, comments.replyParentId) { mutableStateOf(48.dp) }
        if (sending != null) {
            Box(Modifier.weight(1f).heightIn(min = draftHeight)
                .background(colors.surfaceContainerLow, RoundedCornerShape(24.dp)).padding(horizontal = 16.dp, vertical = 6.dp),
                contentAlignment = Alignment.CenterStart) {
                Text(s(sending.text), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = draftStyle, color = colors.onSurfaceVariant)
            }
            Box(Modifier.size(48.dp).background(colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                TravelerSpinner(Modifier.size(20.dp), strokeWidth = 2.dp, color = colors.primary)
            }
            return@Row
        }
        val hint = s(Res.string.spot_comment_placeholder)
        FloopelFormTextField(comments.draft, model::spotCommentDraft,
            Modifier.weight(1f).heightIn(min = 48.dp).onSizeChanged { draftHeight = with(density) { it.height.toDp() } }
                .testTag("spot-comment-draft").semantics { contentDescription = hint },
            placeholder = { Text(hint, style = MaterialTheme.typography.bodySmall) }, shape = RoundedCornerShape(24.dp),
            enabled = !state.busy, maxLines = 4, isError = tooLong,
            textStyle = draftStyle,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = colors.surfaceContainerLow, focusedContainerColor = colors.surfaceContainerLow,
                unfocusedBorderColor = Color.Transparent, focusedBorderColor = colors.primary,
            ))
        val focus = LocalFocusManager.current
        FilledIconButton({ focus.clearFocus(); model.sendSpotComment() },
            Modifier.size(48.dp).testTag("discussion-send"), enabled = enabled,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = colors.primary, contentColor = colors.onPrimary,
                disabledContainerColor = colors.primaryContainer, disabledContentColor = colors.onSurfaceVariant)) {
            JournalIcon("send", 20.dp, description = s(Res.string.spot_comment_send))
        }
    }
    if (tooLong) Text(s(Res.string.spot_comment_limit), Modifier.padding(horizontal = 20.dp).semantics { liveRegion = LiveRegionMode.Polite },
        color = colors.error, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun CommentThread(comment: TravelerComment, state: TravelerState, model: TravelerViewModel, now: Instant, sheetExpanded: Boolean) {
    val preview = comment.replies.filter { it.parentId == comment.id }
    var expanded by rememberSaveable(comment.id) { mutableStateOf(false) }
    Column {
        CommentRow(comment, state, model, now, sheetExpanded)
        if (comment.status == CommentVisibility.VISIBLE && comment.parentId == null && (comment.replyCount > 0 || preview.isNotEmpty())) {
            if (comment.replyCount > preview.size) TextButton({
                expanded = !expanded
                if (expanded) model.spotCommentReplies(comment.id)
            }, Modifier.padding(start = 52.dp), enabled = !state.busy) {
                Text(s(Res.string.spot_comment_replies, comment.replyCount))
            }
            if (expanded || preview.isNotEmpty()) Column(Modifier.padding(start = 52.dp, top = if (comment.replyCount > preview.size) 0.dp else 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val read = state.spotContent.comments.replyPages[comment.id].takeIf { expanded }
                if (read?.loading == true && read.value == null) LoadingRows(1, avatar = true)
                read?.failure?.let { ErrorPanel(it, { model.spotCommentReplies(comment.id) }) }
                (read?.value?.items ?: preview).forEach { child ->
                    if (child.parentId == comment.id) CommentRow(child, state, model, now, sheetExpanded, parent = comment)
                }
                read?.value?.nextCursor?.let { NextPage(it, read, { model.spotCommentReplies(comment.id, true) }) { LoadingRows(1, avatar = true) } }
            }
        }
    }
}

@Composable
private fun CommentTimestamp(comment: TravelerComment, now: Instant) {
    val time = remember(comment.createdAt, now) { discussionTime(comment.createdAt, now, TimeZone.currentSystemDefault()) }
    val text = when (time) {
        null -> return
        DiscussionTime.JustNow -> s(Res.string.discussion_now)
        is DiscussionTime.Minutes -> if (time.value == 1) s(Res.string.discussion_minute)
            else s(Res.string.discussion_minutes, time.value)
        is DiscussionTime.Hours -> if (time.value == 1) s(Res.string.discussion_hour)
            else s(Res.string.discussion_hours, time.value)
        is DiscussionTime.Date -> time.value.travelerDate()
    }
    Text(text, Modifier.testTag("discussion-time-${comment.id}"), color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 21.sp, fontWeight = FontWeight.Normal,
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
}

@Composable
private fun CommentRow(comment: TravelerComment, state: TravelerState, model: TravelerViewModel, now: Instant, sheetExpanded: Boolean, parent: TravelerComment? = null) {
    val busy = state.busy
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    val reply = parent != null
    if (comment.status != CommentVisibility.VISIBLE) {
        Body(s(Res.string.journal_comment_unavailable))
        return
    }
    val author = comment.username.takeUnless { it.isBlank() || it.equals("deleted_user", ignoreCase = true) }
    val scope = state.spotContent.comments.scope
    val isOrganizer = author != null && comment.isOrganizer && scope?.target == CommentTarget.OPEN_TRIP
    // Other organizers may also comment. Only reuse the public host identity for the same author and Trip.
    val host = if (isOrganizer) state.discussionTrip?.takeIf { it.id == scope?.id }?.organizer
        ?.takeIf { it.username.equals(author, ignoreCase = true) } else null
    val name = host?.displayName?.takeIf { it.isNotBlank() } ?: author ?: s(Res.string.article_by_anonymous)
    val colors = MaterialTheme.colorScheme
    val link = if (author == null) Modifier else Modifier.clickable(enabled = !busy, role = Role.Button, onClick = afterSheetHide {
        model.closeSpotComments()
        model.open(TravelerRoute(Destination.PUBLIC_PROFILE, author))
    })
    val connector = if (!reply) Modifier else Modifier.drawBehind {
        val branch = Path().apply {
            moveTo(-32.dp.toPx(), -4.dp.toPx())
            lineTo(-32.dp.toPx(), 16.dp.toPx())
            lineTo(-10.dp.toPx(), 16.dp.toPx())
        }
        drawPath(branch, colors.outlineVariant, style = Stroke(1.dp.toPx()))
    }
    val focus = if (comment.id == state.spotContent.comments.focusId && state.focusedDiscussionReady) {
        val requester = remember(comment.id) { BringIntoViewRequester() }
        // The sheet can compose its rows before the opening animation makes them visible.
        if (sheetExpanded) LaunchedEffect(state.route, comment.id) {
            withFrameNanos { }
            requester.bringIntoView()
            model.targetVisible(state.route)
        }
        Modifier.bringIntoViewRequester(requester).testTag("discussion-focus-${comment.id}")
            .background(colors.primaryContainer.copy(alpha = .36f), RoundedCornerShape(12.dp)).padding(8.dp)
    } else Modifier
    Row(connector.then(focus).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (reply) 10.dp else 12.dp)) {
        val self = state.profile.value?.takeIf {
            author != null && state.identity.signedIn && state.profile.failure == null && !state.profile.loading &&
                it.username.equals(author, ignoreCase = true)
        }
        val initials = self?.let { profileInitials("${it.firstName} ${it.lastName}") }?.takeIf { it.isNotEmpty() }
            ?: profileInitials(name).uppercase()
        val photo = comment.avatarUrl?.takeIf { author != null && it.isNotBlank() } ?: host?.photoUrl
        if (reply) DiscussionAvatar(initials, photo) else TravelerAvatar(initials, 40.dp, photo)
        Column(Modifier.weight(1f)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(name, link, style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = if (reply) 15.sp else 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 21.sp,
                    lineHeightStyle = lines))
                if (isOrganizer) {
                    Text(s(Res.string.trip_organizer),
                        Modifier.testTag("discussion-organizer-${comment.id}")
                            .background(colors.primaryContainer, RoundedCornerShape(7.dp)).padding(horizontal = 7.dp),
                        color = colors.primary, style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold, lineHeight = 21.sp, lineHeightStyle = lines))
                }
                CommentTimestamp(comment, now)
                parent?.username?.takeUnless { it.isBlank() || it.equals("deleted_user", true) }?.let {
                    Text(s(Res.string.discussion_reply_parent, it), color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Normal, lineHeight = 22.sp,
                            lineHeightStyle = lines))
                }
            }
            Text(comment.body, Modifier.padding(top = 3.dp),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 22.sp,
                    fontWeight = FontWeight.Normal, letterSpacing = (-0.225).sp, lineHeightStyle = lines))
            val likeLabel = s(Res.string.spot_comment_like)
            val likeColor = if (comment.liked) colors.primary else colors.onSurfaceVariant
            val actionStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp, lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    Row(Modifier.heightIn(min = 48.dp).toggleable(comment.liked, enabled = !busy,
                        role = Role.Checkbox, onValueChange = { model.likeSpotComment(comment) })
                        .semantics { contentDescription = likeLabel }, verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(if (comment.liked) FloopelIcons.Favorite else FloopelIcons.FavoriteBorder,
                            null, Modifier.size(18.dp), tint = likeColor)
                        Text(s(Res.string.journal_like_comment), style = actionStyle, color = likeColor)
                        if (comment.likeCount > 0) Text(comment.likeCount.toString(), style = MaterialTheme.typography.bodySmall, color = likeColor)
                    }
                    if (!reply) Row(Modifier.heightIn(min = 48.dp).clickable(enabled = !busy, role = Role.Button) { model.replyToSpotComment(comment) },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        JournalIcon("settings_chat", 18.dp, colors.onSurfaceVariant)
                        Text(s(Res.string.spot_comment_reply), style = actionStyle, color = colors.onSurfaceVariant)
                    }
                }
                if (!busy && state.canReportComment(comment)) {
                    val description = s(if (reply) Res.string.reply_report_action else Res.string.comment_report_action, name)
                    FloopelNavigationIconButton({ model.openCommentReport(comment) },
                        Modifier.size(48.dp).testTag("report-comment-${comment.id}")) {
                        JournalIcon("flag", 18.dp, colors.onSurfaceVariant, description = description)
                    }
                }
            }
        }
    }
}
