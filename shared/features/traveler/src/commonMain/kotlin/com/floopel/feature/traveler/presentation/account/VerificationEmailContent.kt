package com.floopel.feature.traveler.presentation.account

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.domain.model.validVerificationCode
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*
import kotlinx.coroutines.delay
import kotlin.time.Clock

/** One native editor keeps paste/keyboard semantics across six visual slots. */
@Composable
internal fun VerificationEmailContent(state: TravelerState, model: TravelerViewModel) {
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    fun dismissKeyboard() { focus.clearFocus(); keyboard?.hide() }
    val email = rememberSaveable(state.identity.generation) { state.verificationEmail }
    var code by remember(email) { mutableStateOf("") }
    val deadline = maxOf(state.verificationRetryAt, state.writeFailure?.retryAtMillis ?: 0)
    var current by remember(deadline) { mutableLongStateOf(Clock.System.now().toEpochMilliseconds()) }
    LaunchedEffect(deadline) { while (current < deadline) { delay(1000); current = Clock.System.now().toEpochMilliseconds() } }
    val remaining = ((deadline - current + 999) / 1000).coerceAtLeast(0).toInt()
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(s(Res.string.verification_heading), style = MaterialTheme.typography.titleLarge)
        val masked = email.substringBefore('@').take(1) + "***@" + email.substringAfter('@', "")
        Body(if (email.contains('@')) s(Res.string.verification_sent_to, masked) else s(Res.string.verification_context_missing))
        if (email.contains('@')) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(s(Res.string.verification_code_label), style = MaterialTheme.typography.labelLarge)
                VerificationCodeInput(code, { code = it }, !state.busy && !state.identity.busy)
            }
            if (state.verificationResent) Text(s(Res.string.verification_resent), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary)
            FloopelButton(s(Res.string.verify), { dismissKeyboard(); model.verify(email, code) },
                Modifier.fillMaxWidth().testTag("verification-submit"), enabled = !state.busy && !state.identity.busy && validVerificationCode(code))
            FloopelButton(if (remaining > 0) s(Res.string.verification_resend_countdown, remaining) else s(Res.string.verification_resend),
                { dismissKeyboard(); model.resendVerification(email) }, Modifier.fillMaxWidth().testTag("verification-resend"),
                secondary = true, enabled = !state.busy && !state.identity.busy && remaining == 0)
        }
        FloopelButton(s(Res.string.verification_back_login), { dismissKeyboard(); model.open(TravelerRoute(Destination.LOGIN)) },
            Modifier.fillMaxWidth(), secondary = true, enabled = !state.busy)
    }
}

@Composable
private fun VerificationCodeInput(value: String, change: (String) -> Unit, enabled: Boolean) {
    var focused by remember { mutableStateOf(false) }
    val label = s(Res.string.verification_code_label)
    BasicTextField(value, { input -> change(input.filter { it in '0'..'9' }.take(6)) }, enabled = enabled, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), cursorBrush = SolidColor(Color.Transparent),
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.Transparent),
        modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }.testTag("verification-code").semantics { contentDescription = label },
        decorationBox = { editor ->
            Box {
                Box(Modifier.matchParentSize().alpha(0f)) { editor() }
                Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(6) { index ->
                        val active = focused && index == value.length.coerceAtMost(5)
                        Box(Modifier.weight(1f).heightIn(min = 56.dp).border(if (active) 2.dp else 1.dp,
                            if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, FloopelShape.action),
                            contentAlignment = Alignment.Center) {
                            Text(value.getOrNull(index)?.toString().orEmpty(), Modifier.padding(vertical = 8.dp),
                                style = MaterialTheme.typography.titleLarge.copy(fontSize = 24.sp, lineHeight = 32.4.sp))
                        }
                    }
                }
            }
        })
}
