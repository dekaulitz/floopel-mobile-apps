package com.floopel.feature.traveler.presentation.account

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.feature.traveler.domain.model.validGoogleLinkPassword
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*
import kotlinx.coroutines.launch

internal val TravelerState.googleAccountConflict: Boolean get() =
    googleLink.failure?.status == 409 && !googleLink.awaitingStatus && !googleLink.inProgress

@Composable
internal fun ProfileGoogleLink(
    state: TravelerState,
    model: TravelerViewModel,
    connected: Boolean,
    signIn: suspend (String) -> String?,
) {
    val scope = rememberCoroutineScope()
    val link = state.googleLink
    val remaining = retrySecondsRemaining(maxOf(state.identity.retryAtMillis, link.failure?.retryAtMillis ?: 0L))
    val available = !state.busy && !state.identity.busy && !state.security.loading &&
        state.security.failure == null && state.security.value?.hasPassword == true
    val name = state.profile.value?.let { listOf(it.firstName, it.lastName).filter(String::isNotBlank)
        .joinToString(" ").takeIf(String::isNotEmpty) }
    when {
        connected -> {
            StatusHeading(s(Res.string.gl_linked), name ?: s(Res.string.profile_google_connected))
            FloopelButton(s(Res.string.profile_settings), model::back, Modifier.fillMaxWidth(),
                secondary = true, inset = false)
        }
        link.inProgress -> LinearProgressIndicator(Modifier.fillMaxWidth())
        link.awaitingStatus -> {
            InfoCard(s(Res.string.google_link_check_pending))
            FloopelButton(s(Res.string.google_link_check_status), model::refresh, Modifier.fillMaxWidth(),
                enabled = !state.busy && !state.security.loading, secondary = true)
        }
        state.googleAccountConflict -> {
            // A generic conflict cannot establish whether the two email addresses differ.
            StatusHeading(s(Res.string.gl_not_linked), s(Res.string.gl_unchanged))
            FloopelButton(s(Res.string.gl_retry), model::retryGoogleConfirmation, Modifier.fillMaxWidth(),
                enabled = available && remaining == 0, inset = false)
            FloopelButton(s(Res.string.cancel), model::back, Modifier.fillMaxWidth(), secondary = true, inset = false)
        }
        else -> {
            // Only this screen owns the password. Never save it across sessions or provider requests.
            var password by remember(state.identity.generation) { mutableStateOf("") }
            StatusHeading(s(Res.string.gl_identity), listOfNotNull(name, s(Res.string.email)).joinToString(" · "))
            link.failure?.let { ErrorPanel(it, null) }
            PasswordInput(password, { password = it }, available, s(Res.string.gl_current),
                Modifier.testTag("google-confirm-password"), visibilityWhileEditing = true)
            if (password.isNotEmpty() && !validGoogleLinkPassword(password))
                Text(s(Res.string.google_current_password_max), color = MaterialTheme.colorScheme.error)
            FloopelButton(s(Res.string.gl_pick), {
                val entered = password
                password = ""
                scope.launch { model.linkProfileGoogle(entered, signIn) }
            }, Modifier.fillMaxWidth(), enabled = available && remaining == 0 && validGoogleLinkPassword(password),
                inset = false)
            FloopelButton(s(Res.string.cancel), model::back, Modifier.fillMaxWidth(), secondary = true, inset = false)
        }
    }
}
