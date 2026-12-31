package com.floopel.feature.traveler.presentation.account

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import coil3.compose.AsyncImage
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toLocalDateTime

@Composable
internal fun PasswordInput(value: String, change: (String) -> Unit, enabled: Boolean = true, label: String = s(Res.string.password),
    modifier: Modifier = Modifier, visibilityWhileEditing: Boolean = false) {
    FloopelPasswordField(
        label = label,
        value = value,
        onValueChange = change,
        showPasswordLabel = s(Res.string.show_password),
        hidePasswordLabel = s(Res.string.hide_password),
        modifier = modifier.fillMaxWidth(),
        enabled = enabled, iconModifier = Modifier.padding(end = 6.dp), outlinedVisibility = true,
        visibilityWhileEditing = visibilityWhileEditing,
        labelStyle = if (visibilityWhileEditing) MaterialTheme.typography.labelMedium.copy(
            fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold) else MaterialTheme.typography.labelMedium,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
    )
}

@Composable
internal fun LoginScreen(state: TravelerState, model: TravelerViewModel, google: (() -> Unit)?, googleBusy: Boolean) {
    if (state.passwordChanged) {
        StatusSummary(s(Res.string.password_change_saved), s(Res.string.password_change_sign_in),
            modifier = Modifier.testTag("password-change-success")) {
            FloopelButton(s(Res.string.sign_in), model::back,
                Modifier.fillMaxWidth().testTag("password-change-login"), inset = false)
        }
        return
    }
    state.sessionExpiry?.let { reason ->
        val readingTrips = reason == SessionExpiry.READING_TRIPS
        val resumeLogin: @Composable () -> Unit = {
            FloopelButton(s(if (readingTrips) Res.string.session_login_continue else Res.string.session_login_again),
                model::acknowledgeExpiredSession, Modifier.fillMaxWidth().testTag("login-expired-continue"), inset = false)
        }
        if (readingTrips) {
            StatusSummary(s(Res.string.session_login_again), s(Res.string.session_trips_expired)) { resumeLogin() }
        } else {
            ActionFeedback(s(Res.string.session_login_again), s(Res.string.session_expired_body),
                bodyTracking = (-0.32).sp) { resumeLogin() }
        }
        return
    }
    var email by rememberSaveable { mutableStateOf("") }
    // Credentials deliberately never enter a Bundle/SavedStateHandle or route.
    var password by remember { mutableStateOf("") }
    val enabled = !state.busy && !state.identity.busy && !googleBusy
    val focus = LocalFocusManager.current
    if (state.loginRejected) {
        LaunchedEffect(Unit) { password = "" }
        TravelerFormLayout(contentSpacing = 14.dp, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
            StatusHeading(s(Res.string.login_rejected_title), s(Res.string.login_rejected_help),
                Modifier.testTag("login-rejected").semantics { liveRegion = LiveRegionMode.Polite })
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                    contentAlignment = Alignment.CenterStart) {
                    Text(s(Res.string.login_rejected_message), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp,
                            letterSpacing = (-0.14).sp, fontWeight = FontWeight.Medium))
                }
            }
            FloopelButton(s(Res.string.login_check_again), model::back,
                Modifier.fillMaxWidth().testTag("login-review"), inset = false)
            FloopelButton(s(Res.string.login_recover), { model.back(); model.open(TravelerRoute(Destination.FORGOT)) },
                Modifier.fillMaxWidth().testTag("login-forgot"), secondary = true, inset = false)
        }
        return
    }
    TravelerFormLayout(
        contentSpacing = 14.dp,
        contentPadding = PaddingValues(start = 20.dp, top = 39.dp, end = 20.dp, bottom = 20.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(bottom = 27.dp).testTag("login-brand"),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically) {
            val logoTint = if (MaterialTheme.colorScheme.surface.luminance() < .5f) ColorFilter.tint(Color.White) else null
            AsyncImage(Res.getUri("files/floopel_mark.svg"), null, Modifier.size(48.dp),
                colorFilter = logoTint, contentScale = ContentScale.Fit)
            AsyncImage(Res.getUri("files/floopel_wordmark.svg"), s(Res.string.app_name),
                Modifier.size(112.dp, 48.dp), colorFilter = logoTint, contentScale = ContentScale.Fit)
        }
        Text(s(Res.string.login_title), Modifier.testTag("login-welcome"),
            style = MaterialTheme.typography.titleLarge.copy(lineHeight = 24.sp, letterSpacing = (-0.5).sp))
        val typography = MaterialTheme.typography
        MaterialTheme(typography = typography.copy(labelMedium = typography.labelMedium.copy(
            fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold))) {
            FloopelInsetField(email, { email = it }, Modifier.fillMaxWidth().testTag("login-email"),
                label = s(Res.string.email),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                enabled = enabled)
            PasswordInput(password, { password = it }, enabled, s(Res.string.account_password), Modifier.testTag("login-password"))
        }
        FloopelButton(s(Res.string.sign_in), { focus.clearFocus(); model.login(email.trim(), password) },
            Modifier.fillMaxWidth().testTag("login-submit"), enabled = enabled && email.contains('@') && password.isNotBlank(),
            inset = false)
        if (state.identity.accountRecoveryRequired) InfoCard(s(Res.string.account_recovery))
        GoogleLoginButton(google != null && enabled) { focus.clearFocus(); google?.invoke() }
        if (google == null) Body(s(Res.string.google_unavailable))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FloopelButton(s(Res.string.forgot_password), { model.open(TravelerRoute(Destination.FORGOT)) },
                Modifier.weight(1f).testTag("login-forgot"), enabled = enabled, secondary = true, inset = false)
            FloopelButton(s(Res.string.sign_up), { model.open(TravelerRoute(Destination.REGISTER, extra = "email")) },
                Modifier.weight(1f).testTag("login-register"), enabled = enabled, secondary = true, inset = false)
        }
    }
}

@Composable
private fun GoogleLoginButton(enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val borderColor = when {
        !enabled -> colors.outlineVariant
        colors.surface.luminance() < .5f -> colors.outline
        else -> Color(0xFF555B6B)
    }
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("login-google"),
        enabled = enabled,
        shape = FloopelShape.pill,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
        border = BorderStroke(1.dp, borderColor),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    ) {
        AsyncImage(Res.getUri("files/google_mark.svg"), null, Modifier.size(20.dp), contentScale = ContentScale.Fit)
        Spacer(Modifier.width(12.dp))
        Text(s(Res.string.google_continue), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp, lineHeight = 19.sp, letterSpacing = 0.sp,
                fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif, fontWeight = FontWeight.Medium))
    }
}

internal fun normalizedUsername(raw: String) = raw.trim().map { it.lowercaseChar() }.joinToString("")
internal val accountUsernamePattern = Regex("[a-z0-9_]{3,20}")

@Composable
internal fun RegistrationScreen(state: TravelerState, model: TravelerViewModel, review: Boolean, setReview: (Boolean) -> Unit) {
    val refs = state.references.value
    if (refs == null) {
        ReadContent(state.references, model::refresh, loading = {
            LoadingLayout(Modifier.padding(horizontal = FloopelSpace.gutter, vertical = 12.dp)) { phase ->
                repeat(5) {
                    if (it > 0) Spacer(Modifier.height(14.dp))
                    LoadingBlock(Modifier.fillMaxWidth().height(72.dp), phase)
                }
            }
        }) {}
        return
    }
    val google = state.identity.googleOnboardingRequired && state.route.extra != "email"
    key(google, state.identity.generation) { RegistrationForm(state, refs, google, model, review, setReview) }
}

@Composable
private fun RegistrationForm(
    state: TravelerState,
    refs: RegistrationReferences,
    google: Boolean,
    model: TravelerViewModel,
    review: Boolean,
    setReview: (Boolean) -> Unit,
) {
    var first by rememberSaveable { mutableStateOf("") }
    var last by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var dob by rememberSaveable { mutableStateOf("") }
    var nationality by rememberSaveable { mutableStateOf("") }
    var terms by rememberSaveable { mutableStateOf<String?>(null) }
    var privacy by rememberSaveable { mutableStateOf<String?>(null) }
    var attempted by remember { mutableStateOf(false) }
    val normalized = normalizedUsername(username)
    val validUsername = accountUsernamePattern.matches(normalized)
    var checking by remember(normalized) { mutableStateOf(false) }
    var availability by remember(normalized) { mutableStateOf<RegistrationResult<UsernameAvailability>?>(null) }
    val available = (availability as? RegistrationResult.Ready<UsernameAvailability>)?.value?.available
    val validEmail = email.trim().let { it.count { char -> char == '@' } == 1 &&
        !it.startsWith('@') && !it.endsWith('@') && it.none(Char::isWhitespace) }
    val today = Clock.System.now().toLocalDateTime(TimeZone.UTC).date
    val validBirthdate = isAdultTraveler(dob, today.toString())
    val validCountry = refs.nationalities.any { it.code == nationality }
    val valid = first.isNotBlank() && last.isNotBlank() && validUsername && available != false &&
        validBirthdate && validCountry && (google || validEmail && validTravelerPassword(password))
    val enabled = !state.busy && !state.identity.busy && !state.unknownOutcome
    val focus = LocalFocusManager.current
    val scroll = rememberScrollState()

    // A change in the normalized name cancels the outstanding read and invalidates the previous answer.
    val canReview by rememberUpdatedState(!google && valid && enabled && !state.references.loading &&
        state.references.failure == null && state.registrationDocument == null)
    LaunchedEffect(normalized, checking) {
        if (checking) {
            availability = model.checkRegistrationUsername(normalized)
            checking = false
            if (canReview && (availability as? RegistrationResult.Ready<UsernameAvailability>)?.value?.available == true)
                setReview(true)
        }
    }
    val termsAccepted = terms == refs.terms.edition
    val privacyAccepted = privacy == refs.privacy.edition
    val reviewing = review && valid && available == true && !google
    LaunchedEffect(reviewing, review) { if (review && !reviewing) setReview(false) }
    val reviewScroll = rememberScrollState()
    val fieldLabel = MaterialTheme.typography.labelMedium.copy(
        fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold)
    if (state.registrationUsernameConflict) {
        LaunchedEffect(Unit) {
            setReview(false)
            availability = RegistrationResult.Ready(UsernameAvailability(false, emptyList()))
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = FloopelSpace.gutter, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            StatusHeading(s(Res.string.registration_fix_heading), s(Res.string.registration_fix_hint))
            FloopelInsetField(s(Res.string.registration_fix_username, normalized), {},
                Modifier.fillMaxWidth().testTag("registration-rejected-username"),
                label = s(Res.string.account_username), readOnly = true, labelStyle = fieldLabel)
            FloopelButton(s(Res.string.registration_fix_edit), model::editRejectedRegistration,
                Modifier.fillMaxWidth().testTag("registration-fix"), inset = false)
            FloopelButton(s(Res.string.registration_fix_login), {
                if (state.stack.getOrNull(state.stack.lastIndex - 1)?.destination == Destination.LOGIN) model.back()
                else model.open(TravelerRoute(Destination.LOGIN))
            }, Modifier.fillMaxWidth().testTag("registration-login"), secondary = true, inset = false)
        }
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(if (reviewing) reviewScroll else scroll)
        .padding(horizontal = FloopelSpace.gutter, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        state.references.failure?.let { ErrorPanel(it, model::refresh) }
        if (reviewing) {
            val country = refs.nationalities.first { it.code == nationality }.label
            val date = LocalDate.parse(dob).travelerDate()
            StatusHeading(s(Res.string.registration_review_available), "@$normalized · $country")
            StatusMessage(s(Res.string.registration_review_age, date))
        } else {
            FloopelInsetField(first, { first = it }, Modifier.fillMaxWidth().testTag("registration-first"),
                label = s(Res.string.first_name), enabled = enabled, labelStyle = fieldLabel,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), isError = attempted && first.isBlank())
            if (attempted && first.isBlank()) AccountHint(s(Res.string.account_required), error = true)
            FloopelInsetField(last, { last = it }, Modifier.fillMaxWidth().testTag("registration-last"),
                label = s(Res.string.last_name), enabled = enabled, labelStyle = fieldLabel,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), isError = attempted && last.isBlank())
            if (attempted && last.isBlank()) AccountHint(s(Res.string.account_required), error = true)
            if (!google) {
                FloopelInsetField(email, { email = it }, Modifier.fillMaxWidth().testTag("registration-email"),
                    label = s(Res.string.email), enabled = enabled, labelStyle = fieldLabel,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                    isError = attempted && !validEmail)
                if (attempted && !validEmail) AccountHint(s(Res.string.account_invalid_email), error = true)
                PasswordInput(password, { password = it }, enabled, s(Res.string.account_password),
                    Modifier.testTag("registration-password"), visibilityWhileEditing = true)
                if (!validTravelerPassword(password)) AccountHint(s(Res.string.registration_password_hint), error = attempted)
            }
            val verifiedGoogle = google && available == true && validBirthdate && validCountry
            var editingUsername by remember { mutableStateOf(false) }
            val suffix = s(Res.string.registration_available_short)
            FloopelInsetField(username, { username = it }, Modifier.fillMaxWidth()
                .onFocusChanged { editingUsername = it.isFocused }.testTag("registration-username"),
                label = s(Res.string.account_username), enabled = enabled, labelStyle = fieldLabel,
                visualTransformation = if (verifiedGoogle && !editingUsername) usernameStatus(suffix)
                    else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
                isError = attempted && !validUsername || available == false)
            if (!validUsername) AccountHint(s(Res.string.account_username_hint), error = attempted)
            if (!verifiedGoogle) FloopelButton(s(if (checking) Res.string.account_checking_username else Res.string.account_check_username), {
                focus.clearFocus()
                availability = null
                checking = true
            }, Modifier.fillMaxWidth().testTag("registration-check-username"),
                enabled = enabled && validUsername && !checking, secondary = true, inset = false)
            when {
                available == true && !verifiedGoogle -> AccountHint(s(Res.string.account_username_available), success = true)
                available == false -> AccountHint(s(Res.string.account_username_taken), error = true)
                availability is RegistrationResult.Failed -> AccountHint(s(Res.string.account_username_failed), error = true)
            }
            BirthDateField(dob, today, enabled) { dob = it }
            if (attempted && !validBirthdate) AccountHint(s(Res.string.registration_adult_hint), error = true)
            NationalityField(nationality, refs.nationalities, enabled, { nationality = it }, plainIcon = true, registration = true)
            if (attempted && !validCountry) AccountHint(s(Res.string.registration_choose_nationality), error = true)
        }

        RegistrationConsent(refs, termsAccepted, privacyAccepted, enabled,
            open = state.registrationDocument, onOpen = model::registrationDocument,
            onTerms = { terms = if (it) refs.terms.edition else null },
            onPrivacy = { privacy = if (it) refs.privacy.edition else null })
        if (attempted && !valid) AccountHint(s(Res.string.registration_invalid), error = true)
        FloopelButton(s(if (google) Res.string.account_finish_signup else Res.string.account_send_code), {
            focus.clearFocus()
            attempted = true
            if (valid) model.register(RegistrationDraft(email.trim(), password, first.trim(), last.trim(),
                normalized, dob, nationality, refs))
        }, Modifier.fillMaxWidth().testTag("registration-continue"), inset = false,
            colors = ButtonDefaults.buttonColors(
                disabledContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.48f),
                disabledContentColor = MaterialTheme.colorScheme.onPrimary),
            enabled = enabled && termsAccepted && privacyAccepted && !checking && available != false &&
                !state.references.loading && state.references.failure == null)
        if (reviewing) FloopelButton(s(Res.string.registration_review_edit), { setReview(false) },
            Modifier.fillMaxWidth().testTag("registration-edit"), secondary = true, enabled = enabled, inset = false)
        if (google) FloopelButton(s(Res.string.cancel), model::back, Modifier.fillMaxWidth(),
            secondary = true, enabled = enabled, inset = false)
    }
}

// The status is never editable, copied into the username, or sent with registration.
private fun usernameStatus(status: String) = VisualTransformation { value ->
    TransformedText(value + AnnotatedString(" · $status"), object : OffsetMapping {
        override fun originalToTransformed(offset: Int) = offset
        override fun transformedToOriginal(offset: Int) = offset.coerceAtMost(value.length)
    })
}

@Composable
internal fun AccountHint(message: String, error: Boolean = false, success: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodySmall,
        color = if (error) colors.error else if (success) colors.tertiary else colors.onSurfaceVariant)
}

@Composable
internal fun VerificationScreen(state: TravelerState, model: TravelerViewModel) {
    val typography = MaterialTheme.typography
    val action = typography.labelLarge.copy(letterSpacing = (-0.225).sp,
        textMotion = androidx.compose.ui.text.style.TextMotion.Animated)
    MaterialTheme(typography = typography.copy(labelLarge = action)) {
        VerificationEmailContent(state, model)
    }
}

@Composable
internal fun ForgotScreen(state: TravelerState, model: TravelerViewModel) {
    if (state.saved) {
        ActionFeedback(s(Res.string.recovery_check_inbox), s(Res.string.recovery_sent), caution = false) {
            val returningToLogin = state.stack.getOrNull(state.stack.lastIndex - 1)?.destination == Destination.LOGIN
            FloopelButton(s(if (returningToLogin) Res.string.verification_back_login else Res.string.back),
                model::back, Modifier.fillMaxWidth(), inset = false)
        }
        return
    }
    var email by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    TravelerFormLayout(contentSpacing = 14.dp, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
        StatusTitle(s(Res.string.account_reset_password))
        FloopelInsetField(email, { email = it }, Modifier.fillMaxWidth(), label = s(Res.string.journal_email_address),
            enabled = !state.busy, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        FloopelButton(s(Res.string.send_recovery), { focus.clearFocus(); model.forgot(email.trim()) },
            Modifier.fillMaxWidth(), inset = false, enabled = !state.busy && email.contains('@'))
    }
}
