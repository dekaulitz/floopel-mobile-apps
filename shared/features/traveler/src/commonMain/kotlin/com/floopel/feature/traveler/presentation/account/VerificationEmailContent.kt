package com.floopel.feature.traveler.presentation.account

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.component.FloopelInsetField
import com.floopel.feature.traveler.domain.model.validVerificationCode
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

/** The six digits stay in memory only. A complete code still requires explicit submission. */
@Composable
internal fun VerificationEmailContent(state: TravelerState, model: TravelerViewModel) {
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    fun dismissKeyboard() { focus.clearFocus(); keyboard?.hide() }
    val email = state.verificationEmail
    var code by remember(email, state.verificationRetryAt) { mutableStateOf("") }
    val deadline = maxOf(state.verificationRetryAt, state.writeFailure?.retryAtMillis ?: 0)
    val remaining = retrySecondsRemaining(deadline)
    // Keep the same layout when the countdown finishes or the code is edited.
    val hasResendDeadline = state.verificationRetryAt > 0L
    if (state.verificationStep != VerificationStep.INPUT && email.contains('@')) {
        VerificationDecision(state, model, remaining)
        return
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = if (hasResendDeadline) 12.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(if (hasResendDeadline) 14.dp else 10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
            Text(s(Res.string.verification_heading), style = MaterialTheme.typography.titleLarge.copy(
                fontSize = if (hasResendDeadline) 20.sp else 22.sp,
                lineHeight = if (hasResendDeadline) 24.sp else 32.sp, fontWeight = FontWeight.Bold, lineHeightStyle = lines))
            val masked = email.substringBefore('@').take(1) + "•••@" + email.substringAfter('@', "")
            Text(if (email.contains('@')) s(Res.string.verification_sent_to, masked) else s(Res.string.verification_context_missing),
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = if (hasResendDeadline) 22.sp else 23.sp, letterSpacing = (-0.24).sp,
                    lineHeightStyle = lines, textMotion = androidx.compose.ui.text.style.TextMotion.Animated),
                color = if (hasResendDeadline) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            if (email.contains('@')) {
                FloopelInsetField(code, { input -> code = input.filter { it in '0'..'9' }.take(6) },
                    Modifier.fillMaxWidth().testTag("verification-code"), label = s(Res.string.verification_code_label),
                    labelStyle = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    enabled = !state.busy && !state.identity.busy)
                if (state.verificationResent) Text(s(Res.string.verification_resent), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(if (hasResendDeadline) 0.dp else 10.dp)) {
            if (email.contains('@')) {
                FloopelButton(s(Res.string.verify), { dismissKeyboard(); model.verify(email, code) },
                    Modifier.fillMaxWidth().testTag("verification-submit"), inset = !hasResendDeadline && !validVerificationCode(code),
                    enabled = !state.busy && !state.identity.busy && validVerificationCode(code))
                TextButton({ dismissKeyboard(); model.reviewVerificationResend(true) },
                    Modifier.fillMaxWidth().testTag("verification-resend"),
                    colors = if (remaining > 0) ButtonDefaults.textButtonColors(
                        disabledContentColor = MaterialTheme.colorScheme.primary) else ButtonDefaults.textButtonColors(),
                    enabled = !state.busy && !state.identity.busy && remaining == 0) {
                    Text(if (remaining > 0) s(Res.string.verification_resend_countdown, remaining) else s(Res.string.verification_resend))
                }
            }
            val minimum = if (hasResendDeadline) 40.dp else LocalMinimumInteractiveComponentSize.current
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides minimum) {
                FloopelButton(s(Res.string.verification_back_login), { dismissKeyboard(); model.open(TravelerRoute(Destination.LOGIN)) },
                    Modifier.fillMaxWidth(), secondary = true, enabled = !state.busy,
                    outlineColor = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
private fun VerificationDecision(state: TravelerState, model: TravelerViewModel, remaining: Int) {
    val step = state.verificationStep
    val review = step == VerificationStep.RESEND
    val invalid = step == VerificationStep.INVALID
    val ready = !state.busy && !state.identity.busy
    val resend = if (remaining > 0) s(Res.string.verification_resend_countdown, remaining)
        else s(if (step == VerificationStep.EXPIRED) Res.string.verify_request else Res.string.verification_resend)
    if (state.verificationResendFailed) {
        StatusSummary(s(Res.string.verify_resend_paused),
            s(if (state.unknownOutcome) Res.string.verify_resend_uncertain else Res.string.verify_resend_hint)) {
            FloopelButton(if (remaining > 0) resend else s(Res.string.verify_resend_retry),
                { model.resendVerification(state.verificationEmail) },
                Modifier.fillMaxWidth().testTag("verification-primary"), inset = false,
                enabled = ready && remaining == 0)
            FloopelButton(s(Res.string.verify_resend_check), model::correctVerificationEmail,
                Modifier.fillMaxWidth().testTag("verification-secondary"), secondary = true,
                inset = false, enabled = ready)
        }
        return
    }
    val editCode = { model.reviewVerificationResend(false) }
    val request = { model.reviewVerificationResend(true) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
        .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (review) {
            val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
            Text(s(Res.string.verify_new), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge.copy(
                fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, lineHeightStyle = lines))
            Text(s(Res.string.verify_new_body), style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.24).sp, lineHeightStyle = lines,
                textMotion = androidx.compose.ui.text.style.TextMotion.Animated))
        } else StatusHeading(s(if (invalid) Res.string.verify_check else Res.string.verify_replace),
            s(if (invalid) Res.string.verify_check_body else Res.string.verify_expired_body))
        FloopelButton(if (invalid) s(Res.string.retry) else resend, {
            when {
                invalid -> editCode()
                review -> model.resendVerification(state.verificationEmail)
                else -> request()
            }
        }, Modifier.fillMaxWidth().testTag("verification-primary"), inset = false,
            enabled = ready && (invalid || remaining == 0))
        FloopelButton(when {
            invalid -> resend
            review -> s(Res.string.verify_existing)
            else -> s(Res.string.verify_correct)
        }, {
            when {
                invalid -> request()
                review -> editCode()
                else -> model.correctVerificationEmail()
            }
        }, Modifier.fillMaxWidth().testTag("verification-secondary"), secondary = true,
            inset = false, enabled = ready && (!invalid || remaining == 0))
    }
}
