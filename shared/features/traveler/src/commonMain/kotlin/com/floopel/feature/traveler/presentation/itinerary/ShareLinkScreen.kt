package com.floopel.feature.traveler.presentation.itinerary

import com.floopel.feature.traveler.presentation.ConfirmationSheet
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.platform.testTag
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.theme.FloopelSpace
import com.floopel.feature.traveler.domain.model.ShareLinkAction
import com.floopel.feature.traveler.presentation.Body
import com.floopel.feature.traveler.presentation.InfoCard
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

@Composable
internal fun ShareLinkScreen(state: TravelerState, model: TravelerViewModel, share: (String) -> Unit) {
    var confirmation by remember(state.route, state.identity.generation) { mutableStateOf<LinkConfirmation?>(null) }
    val enabled = !state.busy && state.writeFailure == null
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(FloopelSpace.gutter)
            .testTag("private-link-screen"),
        verticalArrangement = Arrangement.spacedBy(FloopelSpace.large),
    ) {
        Body(s(Res.string.link_body))
        ReadContent(state.shareLink, model::refresh) { overview ->
            if (state.shareLink.loading || state.shareLink.failure != null) return@ReadContent
            val link = overview.link
            val pending = overview.pending
            if (link?.active != true && pending == null && state.writeFailure?.status == 422)
                InfoCard(s(Res.string.private_link_validation))
            val url = link?.url?.takeIf { link.active && pending == null && enabled }
            when {
                link == null -> Body(s(Res.string.link_unavailable), Modifier.testTag("private-link-empty"))
                !link.active -> Body(s(Res.string.private_link_revoked), Modifier.testTag("private-link-revoked"))
                url != null -> {
                    SelectionContainer {
                        Text(url, Modifier.testTag("private-link-url"), style = MaterialTheme.typography.bodyMedium)
                    }
                    FloopelButton(s(Res.string.share_link), { model.sendShareLink(share) },
                        Modifier.fillMaxWidth().testTag("private-link-share"))
                }
                else -> Body(s(Res.string.private_link_active_masked), Modifier.testTag("private-link-active-masked"))
            }
            if (pending != null) {
                InfoCard(s(if (pending.expired) Res.string.private_link_expired else Res.string.private_link_pending))
                FloopelButton(s(if (pending.expired) Res.string.private_link_release else Res.string.private_link_resume),
                    { confirmation = if (pending.expired) LinkConfirmation.RELEASE else LinkConfirmation.RESUME },
                    Modifier.fillMaxWidth().testTag("private-link-recovery"), enabled = enabled)
            } else if (link?.active == true) {
                FloopelButton(s(Res.string.rotate_link), { confirmation = LinkConfirmation.ROTATE },
                    Modifier.fillMaxWidth().testTag("private-link-rotate"), enabled = enabled)
                FloopelButton(s(Res.string.revoke_link), { confirmation = LinkConfirmation.REVOKE },
                    Modifier.fillMaxWidth().testTag("private-link-revoke"), secondary = true, enabled = enabled)
            } else {
                FloopelButton(s(Res.string.private_link_create), { confirmation = LinkConfirmation.CREATE },
                    Modifier.fillMaxWidth().testTag("private-link-create"), enabled = enabled)
            }
        }
    }
    confirmation?.let { choice ->
        ConfirmationSheet(
            onDismissRequest = { confirmation = null },
            title = { Text(s(choice.title)) },
            text = { Text(s(choice.body)) },
            confirmButton = {
                TextButton({
                    confirmation = null
                    when (choice) {
                        LinkConfirmation.CREATE, LinkConfirmation.ROTATE -> model.changeShareLink(ShareLinkAction.CREATE_OR_ROTATE)
                        LinkConfirmation.REVOKE -> model.changeShareLink(ShareLinkAction.REVOKE)
                        LinkConfirmation.RESUME -> state.shareLink.value?.pending?.action?.let { model.changeShareLink(it, resumePending = true) }
                        LinkConfirmation.RELEASE -> model.releaseExpiredShareLink()
                    }
                }, Modifier.testTag("private-link-confirm"), enabled = enabled) { Text(s(Res.string.confirm)) }
            },
            dismissButton = { TextButton({ confirmation = null }) { Text(s(Res.string.cancel)) } },
        )
    }
}
