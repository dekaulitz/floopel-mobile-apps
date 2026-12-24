package com.floopel.feature.traveler.presentation.account

import com.floopel.feature.traveler.presentation.ConfirmationSheet
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.feature.traveler.presentation.Body
import com.floopel.feature.traveler.presentation.ErrorPanel
import com.floopel.feature.traveler.presentation.InfoCard
import com.floopel.feature.traveler.presentation.TravelerState
import com.floopel.feature.traveler.presentation.TravelerViewModel
import com.floopel.feature.traveler.presentation.s
import com.floopel.feature.traveler.resources.*
import kotlinx.coroutines.launch

@Composable
internal fun ProfileGoogleLink(
    state: TravelerState,
    model: TravelerViewModel,
    connected: Boolean,
    signIn: suspend (String) -> String?,
) {
    val scope = rememberCoroutineScope()
    var confirm by remember(state.identity.generation) { mutableStateOf(false) }
    val link = state.googleLink
    val available = !state.busy && !state.identity.busy && !state.security.loading && state.security.failure == null
    when {
        connected -> InfoCard(s(Res.string.profile_google_connected))
        link.inProgress -> LinearProgressIndicator(Modifier.fillMaxWidth())
        link.awaitingStatus -> {
            InfoCard(s(Res.string.google_link_check_pending))
            FloopelButton(s(Res.string.google_link_check_status), model::refresh, Modifier.fillMaxWidth(),
                enabled = !state.busy && !state.security.loading, secondary = true)
        }
        link.failure != null -> ErrorPanel(link.failure, if (available) ({ confirm = true }) else null)
        else -> FloopelButton(s(Res.string.google_link_action), { confirm = true }, Modifier.fillMaxWidth(),
            enabled = available, secondary = true)
    }
    if (confirm && available && !connected && !link.inProgress && !link.awaitingStatus) {
        // The confirmation and its password are local to this composition.
        var password by remember { mutableStateOf("") }
        ConfirmationSheet(
            onDismissRequest = { confirm = false },
            title = { Text(s(Res.string.google_link_action)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Body(s(Res.string.google_link_confirm))
                    PasswordInput(password, { password = it }, label = s(Res.string.profile_password_current))
                }
            },
            confirmButton = {
                FloopelButton(s(Res.string.google_link_continue), {
                    val entered = password
                    password = ""
                    confirm = false
                    scope.launch { model.linkProfileGoogle(entered, signIn) }
                }, enabled = password.isNotEmpty() && password.length <= 128)
            },
            dismissButton = { TextButton({ confirm = false }) { Text(s(Res.string.cancel)) } },
        )
    }
}
