package com.floopel.feature.traveler.presentation.account

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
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
import kotlinx.datetime.toLocalDateTime

@Composable
internal fun LoginGate(model: TravelerViewModel) {
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically)) {
        Text(s(Res.string.greeting_guest), style = MaterialTheme.typography.headlineMedium)
        Body(s(Res.string.sign_in_body))
        FloopelButton(s(Res.string.sign_in), { model.open(TravelerRoute(Destination.LOGIN)) }, Modifier.fillMaxWidth())
        FloopelButton(s(Res.string.sign_up), { model.open(TravelerRoute(Destination.REGISTER, extra = "email")) }, Modifier.fillMaxWidth(), secondary = true)
    }
}

@Composable
internal fun PasswordInput(value: String, change: (String) -> Unit, enabled: Boolean = true, label: String = s(Res.string.password),
    modifier: Modifier = Modifier) {
    FloopelPasswordField(
        label = label,
        value = value,
        onValueChange = change,
        showPasswordLabel = s(Res.string.show_password),
        hidePasswordLabel = s(Res.string.hide_password),
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
    )
}

@Composable
internal fun LoginScreen(state: TravelerState, model: TravelerViewModel, google: (() -> Unit)?, googleBusy: Boolean) {
    var email by rememberSaveable { mutableStateOf("") }
    // Credentials deliberately never enter a Bundle/SavedStateHandle or route.
    var password by remember { mutableStateOf("") }
    val enabled = !state.busy && !state.identity.busy && !googleBusy
    val focus = LocalFocusManager.current
    TravelerFormLayout(contentSpacing = 14.dp) {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(Res.getUri("files/floopel_mark.svg"), null, Modifier.size(44.dp), contentScale = ContentScale.Fit)
            AsyncImage(Res.getUri("files/floopel_wordmark.svg"), s(Res.string.app_name),
                Modifier.size(108.dp, 45.dp), contentScale = ContentScale.Fit)
        }
        Text(s(Res.string.login_title), style = MaterialTheme.typography.titleLarge)
        FloopelFormTextField(email, { email = it }, Modifier.fillMaxWidth().testTag("login-email"),
            label = { Text(s(Res.string.email)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            singleLine = true, enabled = enabled)
        PasswordInput(password, { password = it }, enabled, modifier = Modifier.testTag("login-password"))
        FloopelButton(s(Res.string.sign_in), { focus.clearFocus(); model.login(email.trim(), password) },
            Modifier.fillMaxWidth(), enabled = enabled && email.contains('@') && password.isNotBlank())
        if (state.identity.accountRecoveryRequired) InfoCard(s(Res.string.account_recovery))
        FloopelButton(s(Res.string.google_continue), { focus.clearFocus(); google?.invoke() },
            Modifier.fillMaxWidth(), enabled = google != null && enabled, secondary = true,
            leadingIcon = {
                AsyncImage(Res.getUri("files/google_mark.svg"), null, Modifier.size(20.dp), contentScale = ContentScale.Fit)
            })
        if (google == null) Body(s(Res.string.google_unavailable))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FloopelButton(s(Res.string.forgot_password), { model.open(TravelerRoute(Destination.FORGOT)) },
                Modifier.weight(1f), enabled = enabled, secondary = true)
            FloopelButton(s(Res.string.sign_up), { model.open(TravelerRoute(Destination.REGISTER, extra = "email")) },
                Modifier.weight(1f), enabled = enabled, secondary = true)
        }
    }
}

internal fun normalizedUsername(raw: String) = raw.trim().map { it.lowercaseChar() }.joinToString("")
internal val accountUsernamePattern = Regex("[a-z0-9_]{3,20}")

@Composable
internal fun RegistrationScreen(state: TravelerState, model: TravelerViewModel) {
    val refs = state.references.value
    if (refs == null) {
        ReadContent(state.references, model::refresh) {}
        return
    }
    val google = state.identity.googleOnboardingRequired && state.route.extra != "email"
    key(google, state.identity.generation) { RegistrationForm(state, refs, google, model) }
}

@Composable
private fun RegistrationForm(
    state: TravelerState,
    refs: RegistrationReferences,
    google: Boolean,
    model: TravelerViewModel,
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
    LaunchedEffect(normalized, checking) {
        if (checking) {
            availability = model.checkRegistrationUsername(normalized)
            checking = false
        }
    }
    val termsAccepted = terms == refs.terms.edition
    val privacyAccepted = privacy == refs.privacy.edition
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(FloopelSpace.gutter),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (state.references.failure != null || state.references.loading) ReadContent(state.references, model::refresh) {}
        FloopelFormTextField(first, { first = it }, Modifier.fillMaxWidth().testTag("registration-first"),
            label = { Text(s(Res.string.first_name)) }, singleLine = true, enabled = enabled,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), isError = attempted && first.isBlank())
        if (attempted && first.isBlank()) AccountHint(s(Res.string.account_required), error = true)
        FloopelFormTextField(last, { last = it }, Modifier.fillMaxWidth().testTag("registration-last"),
            label = { Text(s(Res.string.last_name)) }, singleLine = true, enabled = enabled,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), isError = attempted && last.isBlank())
        if (attempted && last.isBlank()) AccountHint(s(Res.string.account_required), error = true)
        if (google) {
            InfoCard(s(Res.string.account_google_signup))
        } else {
            FloopelFormTextField(email, { email = it }, Modifier.fillMaxWidth().testTag("registration-email"),
                label = { Text(s(Res.string.email)) }, singleLine = true, enabled = enabled,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                isError = attempted && !validEmail)
            if (attempted && !validEmail) AccountHint(s(Res.string.account_invalid_email), error = true)
            PasswordInput(password, { password = it }, enabled, s(Res.string.account_password),
                Modifier.testTag("registration-password"))
            if (!validTravelerPassword(password)) AccountHint(s(Res.string.registration_password_hint), error = attempted)
        }
        FloopelFormTextField(username, { username = it }, Modifier.fillMaxWidth().testTag("registration-username"),
            label = { Text(s(Res.string.account_username)) }, singleLine = true, enabled = enabled,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
            isError = attempted && !validUsername || available == false)
        if (!validUsername) AccountHint(s(Res.string.account_username_hint), error = attempted)
        FloopelButton(s(if (checking) Res.string.account_checking_username else Res.string.account_check_username), {
            focus.clearFocus()
            availability = null
            checking = true
        }, Modifier.fillMaxWidth().testTag("registration-check-username"),
            enabled = enabled && validUsername && !checking, secondary = true)
        when {
            available == true -> AccountHint(s(Res.string.account_username_available), success = true)
            available == false -> AccountHint(s(Res.string.account_username_taken), error = true)
            availability is RegistrationResult.Failed -> AccountHint(s(Res.string.account_username_failed), error = true)
        }
        BirthDateField(dob, today, enabled) { dob = it }
        if (attempted && !validBirthdate) AccountHint(s(Res.string.registration_adult_hint), error = true)
        NationalityField(nationality, refs.nationalities, enabled, { nationality = it })
        if (attempted && !validCountry) AccountHint(s(Res.string.registration_choose_nationality), error = true)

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
        }, Modifier.fillMaxWidth().testTag("registration-continue"),
            enabled = enabled && termsAccepted && privacyAccepted && !checking && available != false &&
                !state.references.loading && state.references.failure == null)
    }
}

@Composable
internal fun AccountHint(message: String, error: Boolean = false, success: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodySmall,
        color = if (error) colors.error else if (success) colors.tertiary else colors.onSurfaceVariant)
}

@Composable
internal fun VerificationScreen(state: TravelerState, model: TravelerViewModel) {
    VerificationEmailContent(state, model)
}

@Composable
internal fun ForgotScreen(state: TravelerState, model: TravelerViewModel) {
    var email by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    TravelerFormLayout(contentSpacing = 14.dp) {
        Text(s(Res.string.account_reset_password), style = MaterialTheme.typography.titleLarge)
        Body(s(Res.string.forgot_body))
        FloopelFormTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text(s(Res.string.email)) },
            singleLine = true, enabled = !state.busy, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        FloopelButton(s(Res.string.send_recovery), { focus.clearFocus(); model.forgot(email.trim()) },
            Modifier.fillMaxWidth(), enabled = !state.busy && email.contains('@'))
        if (state.saved) InfoCard(s(Res.string.recovery_sent))
    }
}
