package com.floopel.feature.traveler.presentation.itinerary

import com.floopel.feature.traveler.presentation.afterSheetHide
import com.floopel.feature.traveler.presentation.ConfirmationSheet
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.CircleShape
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.presentation.home.JournalIcon
import androidx.compose.ui.platform.testTag
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.theme.FloopelSpace
import com.floopel.feature.traveler.domain.model.ShareLinkAction
import com.floopel.feature.traveler.presentation.Body
import com.floopel.feature.traveler.presentation.Destination
import com.floopel.feature.traveler.presentation.InfoCard
import com.floopel.feature.traveler.presentation.LoadingSummary
import com.floopel.feature.traveler.presentation.ReadContent
import com.floopel.feature.traveler.presentation.TravelerState
import com.floopel.feature.traveler.presentation.TravelerViewModel
import com.floopel.feature.traveler.presentation.s
import com.floopel.feature.traveler.resources.*
import org.jetbrains.compose.resources.StringResource

private enum class LinkConfirmation(val title: StringResource, val body: StringResource) {
    CREATE(Res.string.private_link_create, Res.string.private_link_create_body),
    ROTATE(Res.string.rotate_link, Res.string.link_rotation_body),
    REVOKE(Res.string.revoke_link, Res.string.private_link_revoke_body),
    RESUME(Res.string.private_link_resume, Res.string.private_link_resume_body),
    RELEASE(Res.string.private_link_release, Res.string.private_link_release_body),
}

// Reopening a private link from the sharing hub is distinct from managing a publication.
private fun TravelerState.fromSharingHub() = stack.getOrNull(stack.lastIndex - 1)?.let {
    it.destination == Destination.SHARE && it.id == route.id
} == true

internal fun TravelerState.shareLinkTitle(): StringResource {
    val current = shareLink.value
    val link = current?.link
    return when {
        shareLink.loading || shareLink.failure != null || writeFailure != null || current?.pending != null ||
            link == null || busy -> Res.string.private_link_title
        !link.active -> Res.string.private_link_revoked_title
        link.url == null && fromSharingHub() -> Res.string.private_link
        link.url == null -> Res.string.private_link_active
        link.generation > 1 -> Res.string.private_link_changed
        else -> Res.string.private_link_sharing
    }
}

private val LinkLines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

@Composable
private fun LinkHeading(label: StringResource, tag: String) {
    Text(s(label), Modifier.testTag(tag), style = MaterialTheme.typography.titleLarge.copy(lineHeightStyle = LinkLines),
        fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 24.sp, letterSpacing = (-0.5).sp)
}

@Composable
private fun LinkDescription(label: StringResource, centered: Boolean = false) {
    Text(s(label), style = MaterialTheme.typography.bodyLarge.copy(lineHeightStyle = LinkLines,
        textMotion = androidx.compose.ui.text.style.TextMotion.Animated),
        fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.24).sp,
        textAlign = if (centered) TextAlign.Center else TextAlign.Start,
        color = if (centered) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun LinkCaption(text: String, modifier: Modifier = Modifier, firstAddress: Boolean = false) {
    Text(text, modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium.copy(lineHeightStyle = LinkLines),
        fontSize = if (firstAddress) 15.sp else 14.sp,
        lineHeight = if (firstAddress) 22.sp else 19.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = if (firstAddress) (-0.15).sp else (-0.14).sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun LinkStatus(title: StringResource, tag: String, description: String, selectable: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        LinkHeading(title, tag)
        val caption: @Composable () -> Unit = {
            LinkCaption(description, if (selectable) Modifier.testTag("private-link-url") else Modifier)
        }
        if (selectable) SelectionContainer(content = caption) else caption()
    }
}

@Composable
internal fun ShareLinkScreen(state: TravelerState, model: TravelerViewModel, share: (String) -> Unit,
    copyPrivateLink: ((String) -> Boolean)?, backHandler: @Composable (Boolean, () -> Unit) -> Unit) {
    var confirmation by remember(state.route, state.identity.generation) { mutableStateOf<LinkConfirmation?>(null) }
    val enabled = !state.busy && state.writeFailure == null
    // The active-link management view starts with a caption instead of a heading.
    val captionFirst = state.shareLink.value?.let { overview ->
        val link = overview.link
        !state.fromSharingHub() &&
            overview.pending == null && link?.active == true && link.url == null && link.generation > 0
    } == true
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = FloopelSpace.gutter)
            .padding(top = if (captionFirst) 8.dp else 12.dp, bottom = 28.dp)
            .testTag("private-link-screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ReadContent(state.shareLink, model::refresh, loading = { LoadingSummary() }) { overview ->
            if (state.shareLink.failure != null) return@ReadContent
            if (state.shareLink.loading) {
                LoadingSummary()
                return@ReadContent
            }
            val link = overview.link
            val pending = overview.pending
            if (link?.active != true && pending == null && state.writeFailure?.status == 422)
                InfoCard(s(Res.string.private_link_validation))
            val url = link?.url?.takeIf { link.active && pending == null && enabled }
            var copied by remember(state.identity.generation, state.route, link?.id, link?.generation, url != null) {
                mutableStateOf<Boolean?>(null)
            }
            if (state.fromSharingHub() && link?.active == true && link.url == null && pending == null) {
                val copyStyle = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Normal,
                    lineHeightStyle = LinkLines)
                Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(s(Res.string.link_body), Modifier.heightIn(min = 66.dp).wrapContentHeight(), style = copyStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(s(Res.string.private_link_active_masked),
                        Modifier.heightIn(min = 46.dp).wrapContentHeight().testTag("private-link-active-masked"), style = copyStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    // Inset actions already reserve 48 dp. Keep the visible control at 40 dp.
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 40.dp) {
                        FloopelButton(s(Res.string.rotate_link), { confirmation = LinkConfirmation.ROTATE },
                            Modifier.fillMaxWidth().testTag("private-link-rotate"), enabled = enabled, inset = true)
                        FloopelButton(s(Res.string.revoke_link), { confirmation = LinkConfirmation.REVOKE },
                            Modifier.fillMaxWidth().testTag("private-link-revoke"), secondary = true, enabled = enabled,
                            inset = true, outlineColor = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
                return@ReadContent
            }
            if (url != null && copied == true) {
                backHandler(true) { copied = null }
                LinkReceipt(Res.string.private_link_copied, Res.string.private_link_copy_help, "private-link-copied")
                FloopelButton(s(Res.string.share_link), { model.sendShareLink(share) },
                    Modifier.fillMaxWidth().testTag("private-link-share"), inset = false)
                FloopelButton(s(Res.string.private_link_manage), { copied = null },
                    Modifier.fillMaxWidth().testTag("private-link-manage"), secondary = true, inset = false)
                return@ReadContent
            }
            when {
                pending != null -> Body(s(Res.string.link_body))
                link == null -> {
                    LinkHeading(Res.string.private_link_intro, "private-link-empty")
                    LinkDescription(Res.string.private_link_audience)
                }
                !link.active -> LinkStatus(Res.string.private_link_stopped, "private-link-revoked",
                    s(Res.string.private_link_retained))
                url != null -> {
                    if (link.generation > 1) {
                        LinkStatus(Res.string.private_link_previous, "private-link-replaced", url, selectable = true)
                    } else {
                        LinkReceipt(Res.string.private_link_active, Res.string.private_link_once, "private-link-created",
                            followedByAddress = true)
                        SelectionContainer {
                            LinkCaption(url, Modifier.testTag("private-link-url"), firstAddress = true)
                        }
                    }
                    if (copied == false) InfoCard(s(Res.string.private_link_copy_failed))
                    if (copyPrivateLink != null) FloopelButton(s(Res.string.private_link_copy), {
                        model.sendShareLink { current ->
                            if (url == current) copied = copyPrivateLink(current)
                        }
                    }, Modifier.fillMaxWidth().testTag("private-link-copy"), inset = false)
                    FloopelButton(s(Res.string.share_link), { model.sendShareLink(share) },
                        Modifier.fillMaxWidth().testTag("private-link-share"), secondary = copyPrivateLink != null, inset = false)
                }
                else -> {
                    if (link.generation > 0) LinkCaption(s(Res.string.private_link_generation, link.generation))
                    Surface(shape = FloopelShape.publicationCover, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Text(s(Res.string.private_link_active_masked),
                            Modifier.fillMaxWidth().padding(16.dp).testTag("private-link-active-masked"),
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeightStyle = LinkLines),
                            color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Normal,
                            fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = (-0.15).sp)
                    }
                }
            }
            if (pending != null) {
                InfoCard(s(if (pending.expired) Res.string.private_link_expired else Res.string.private_link_pending))
                FloopelButton(s(if (pending.expired) Res.string.private_link_release else Res.string.private_link_resume),
                    { confirmation = if (pending.expired) LinkConfirmation.RELEASE else LinkConfirmation.RESUME },
                    Modifier.fillMaxWidth().testTag("private-link-recovery"), enabled = enabled)
            } else if (link?.active == true) {
                FloopelButton(s(Res.string.revoke_link), { confirmation = LinkConfirmation.REVOKE },
                    Modifier.fillMaxWidth().testTag("private-link-revoke"), secondary = url != null, enabled = enabled, inset = false)
                FloopelButton(s(Res.string.rotate_link), { confirmation = LinkConfirmation.ROTATE },
                    Modifier.fillMaxWidth().testTag("private-link-rotate"), secondary = true, enabled = enabled, inset = false)
            } else {
                FloopelButton(s(if (link == null) Res.string.private_link_create else Res.string.private_link_new),
                    { confirmation = LinkConfirmation.CREATE }, Modifier.fillMaxWidth().testTag("private-link-create"),
                    enabled = enabled, inset = false)
                FloopelButton(s(Res.string.private_link_back), model::returnToLinkedItinerary,
                    Modifier.fillMaxWidth().testTag("private-link-back"), secondary = true, enabled = !state.busy, inset = false)
            }
        }
    }
    confirmation?.let { choice ->
        ConfirmationSheet(
            onDismissRequest = { confirmation = null },
            title = { Text(s(choice.title)) },
            text = { Text(s(choice.body)) },
            confirmButton = {
                TextButton(afterSheetHide {
                    confirmation = null
                    when (choice) {
                        LinkConfirmation.CREATE, LinkConfirmation.ROTATE -> model.changeShareLink(ShareLinkAction.CREATE_OR_ROTATE)
                        LinkConfirmation.REVOKE -> model.changeShareLink(ShareLinkAction.REVOKE)
                        LinkConfirmation.RESUME -> state.shareLink.value?.pending?.action?.let { model.changeShareLink(it, resumePending = true) }
                        LinkConfirmation.RELEASE -> model.releaseExpiredShareLink()
                    }
                }, Modifier.testTag("private-link-confirm"), enabled = enabled) { Text(s(Res.string.confirm)) }
            },
            dismissButton = { TextButton(afterSheetHide { confirmation = null }) { Text(s(Res.string.cancel)) } },
        )
    }
}

@Composable
private fun LinkReceipt(title: StringResource, body: StringResource, tag: String, followedByAddress: Boolean = false) {
    val bottom = if (followedByAddress) 6.dp else 8.dp
    Column(Modifier.fillMaxWidth().heightIn(min = 244.dp + bottom)
        .padding(top = 72.dp, start = 18.dp, end = 18.dp, bottom = bottom),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
            Box(Modifier.size(76.dp), contentAlignment = Alignment.Center) {
                JournalIcon("action_check", 32.dp, MaterialTheme.colorScheme.primary)
            }
        }
        LinkHeading(title, tag)
        LinkDescription(body, centered = true)
    }
}
