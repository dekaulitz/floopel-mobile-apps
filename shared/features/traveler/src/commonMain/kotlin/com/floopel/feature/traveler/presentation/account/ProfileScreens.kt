package com.floopel.feature.traveler.presentation.account

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.core.designsystem.theme.FloopelBrand
import com.floopel.core.designsystem.theme.FloopelSpace
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.catalog.groupedProfileNumber
import com.floopel.feature.traveler.resources.*
import kotlin.time.Clock

/** Returns per-level progress only when authoritative bounds are supplied. */
internal fun profileXpProgress(xp: Long, floor: Long?, remaining: Long?): Pair<Long, Long>? {
    if (floor == null || remaining == null || floor < 0 || remaining < 0 || xp < floor) return null
    val earned = xp - floor
    if (remaining > Long.MAX_VALUE - earned || earned + remaining == 0L) return null
    return earned to earned + remaining
}

@Composable
internal fun ProfileOverview(state: TravelerState, model: TravelerViewModel) {
    fun open(destination: Destination) = model.open(TravelerRoute(destination))
    val profile = state.profile.value
    Column(Modifier.fillMaxSize()) {
        FloopelTopBar(Modifier.testTag("traveler-top-bar").background(FloopelBrand.travelerStartup),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp)) {
            Text(s(Res.string.account_profile_title), Modifier.weight(1f).testTag("profile-heading"), color = Color.White,
                style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            IconButton({ open(Destination.PROFILE_SETTINGS) }, Modifier.size(48.dp)
                .background(Color.Black.copy(alpha = .14f), CircleShape)) {
                Icon(FloopelIcons.Settings, s(Res.string.profile_settings), tint = Color.White)
            }
        }
        Column(Modifier.weight(1f).fillMaxWidth().testTag("personal-profile-content").verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().clipToBounds().background(FloopelBrand.travelerStartup)) {
                BoxWithConstraints(Modifier.matchParentSize()) {
                    AsyncImage(Res.getUri("files/home_relief.svg"), null, Modifier.align(Alignment.TopEnd)
                        .fillMaxWidth(.94f).aspectRatio(2f).offset(x = maxWidth * .33f).alpha(.34f),
                        contentScale = ContentScale.Fit)
                }
                Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(28.dp)) {
                    if (profile != null) ProfileIdentity(profile, state.deviceLocation.label)
                    ProfilePassport(state.identity.passport) { open(Destination.PASSPORT) }
                }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = FloopelSpace.gutter, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                ReadContent(state.profile, model::refresh) { owner ->
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FloopelButton(s(Res.string.profile_edit), { open(Destination.PROFILE_EDIT) },
                            Modifier.weight(1f).fillMaxHeight(), secondary = true)
                        FloopelButton(s(Res.string.public_profile), {
                            model.open(TravelerRoute(Destination.PUBLIC_PROFILE, owner.username))
                        }, Modifier.weight(1f).fillMaxHeight(), secondary = true)
                    }
                }
                Text(s(Res.string.account_profile_journeys), style = MaterialTheme.typography.titleLarge)
                ProfileShortcuts(state, model)
                Column {
                    ProfileLink(s(Res.string.profile_trip_invites), FloopelIcons.MailOutline) { open(Destination.INVITATIONS) }
                    ProfileLink(s(Res.string.quest_groups), FloopelIcons.EmojiEvents) { open(Destination.QUEST_GROUPS) }
                    ProfileLink(s(Res.string.profile_settings), FloopelIcons.Settings) { open(Destination.PROFILE_SETTINGS) }
                    ProfileLink(s(Res.string.profile_security_short), FloopelIcons.Shield) { open(Destination.PROFILE_SECURITY) }
                    ProfileLink(s(Res.string.profile_interests_short), FloopelIcons.FavoriteBorder) { open(Destination.PROFILE_INTERESTS) }
                }
            }
        }
    }
}

@Composable
private fun ProfileIdentity(profile: PersonalProfile, location: String?) {
    val name = "${profile.firstName} ${profile.lastName}".trim()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        TravelerAvatar(profileInitials(name), 72.dp, profile.avatarUrl, Modifier.testTag("profile-avatar"),
            labelStyle = MaterialTheme.typography.titleLarge)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(name, style = MaterialTheme.typography.headlineMedium, color = Color.White)
            Text("@${profile.username}", style = MaterialTheme.typography.bodySmall, color = Color.White)
            if (location != null) Text(location, Modifier.testTag("profile-device-location"),
                style = MaterialTheme.typography.bodySmall, color = Color.White)
        }
    }
}

@Composable
private fun ProfilePassport(passport: TravelerPassport?, open: () -> Unit) {
    Surface(onClick = open, modifier = Modifier.fillMaxWidth().testTag("profile-passport"),
        shape = FloopelShape.card, color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onSurface) {
        Row(Modifier.heightIn(min = 84.dp).padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(FloopelIcons.Passport, null, Modifier.size(30.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(s(Res.string.passport), style = MaterialTheme.typography.titleMedium)
                Text(if (passport == null) s(Res.string.account_profile_passport_hint)
                    else s(Res.string.account_profile_passport, s(Res.string.level, passport.level, passport.levelName),
                        groupedProfileNumber(passport.xp)), style = MaterialTheme.typography.bodySmall)
                if (passport != null) profileXpProgress(passport.xp, passport.xpFloor, passport.xpToNextLevel)?.let { (earned, needed) ->
                    Text(s(Res.string.profile_xp_progress, groupedProfileNumber(earned), groupedProfileNumber(needed)),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LinearProgressIndicator(progress = { (earned.toDouble() / needed).toFloat() },
                        Modifier.fillMaxWidth().height(4.dp), color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surface, gapSize = 0.dp, drawStopIndicator = {})
                }
            }
            Icon(FloopelIcons.ChevronRight, null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun ProfileShortcuts(state: TravelerState, model: TravelerViewModel) {
    // Counts are useful only when this account has complete data. Never infer totals from a partial page.
    val plans = state.itineraries.value?.takeIf { list -> list.all { it.visibility == "private" || it.visibility == "public" } }
    val saved = state.savedSpots.value?.takeIf { it.page >= it.totalPages }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ProfileShortcut(s(Res.string.itinerary_yours), FloopelIcons.Route,
                if (plans == null) s(Res.string.account_profile_plans) else s(Res.string.account_profile_plans_summary,
                    plans.count { it.visibility == "private" }, plans.count { it.visibility == "public" }), true) {
                model.open(TravelerRoute(Destination.ITINERARIES))
            }
            ProfileShortcut(s(Res.string.account_profile_saved), FloopelIcons.BookmarkBorder,
                if (saved == null) s(Res.string.account_profile_saved_hint) else s(Res.string.account_profile_saved_count, saved.spots.size)) {
                model.open(TravelerRoute(Destination.SAVED_SPOTS))
            }
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ProfileShortcut(s(Res.string.trip_yours), FloopelIcons.Route, s(Res.string.account_profile_trips)) {
                model.open(TravelerRoute(Destination.TRIPS))
            }
            ProfileShortcut(s(Res.string.account_profile_requests), FloopelIcons.MailOutline,
                s(Res.string.account_profile_requests_hint), true) { model.open(TravelerRoute(Destination.APPLICATIONS)) }
        }
    }
}

@Composable
private fun RowScope.ProfileShortcut(
    title: String,
    icon: ImageVector,
    subtitle: String,
    accent: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(onClick = onClick, modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 106.dp),
        shape = FloopelShape.card, contentColor = MaterialTheme.colorScheme.onSurface,
        color = if (accent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, null, Modifier.size(23.dp), tint = MaterialTheme.colorScheme.primary)
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ProfileLink(title: String, icon: ImageVector, subtitle: String? = null, enabled: Boolean = true,
    destructive: Boolean = false, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    ActionRow(title, subtitle, onClick = open, enabled = enabled, leading = {
        val background = if (destructive) colors.errorContainer else colors.primaryContainer
        Icon(icon, null, Modifier.size(48.dp).background(background, CircleShape)
            .padding(13.dp), tint = if (destructive) colors.error else colors.primary)
    })
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
internal fun ProfileAccountScreen(state: TravelerState, model: TravelerViewModel, language: String = "id",
    selectLanguage: ((String) -> Unit)? = null, erasure: (() -> Unit)? = null, photo: (() -> Unit)? = null,
    googleSignIn: (suspend (String) -> String?)? = null) {
    val hasResult = state.route.destination in setOf(Destination.PROFILE_EDIT, Destination.PROFILE_INTERESTS,
        Destination.PROFILE_EMERGENCY, Destination.PROFILE_PREFERENCES) && (state.saved || state.writeFailure?.let {
            it.status == 0 || it.status >= 500 || state.unknownOutcome } == true)
    val focus = LocalFocusManager.current
    LaunchedEffect(hasResult) { if (hasResult) focus.clearFocus() }
    val title = when (state.route.destination) {
        Destination.PROFILE_EDIT -> Res.string.profile_edit
        Destination.PROFILE_INTERESTS -> Res.string.profile_interests
        Destination.PROFILE_SECURITY -> when {
            state.security.value?.hasPassword == true -> Res.string.profile_password_change
            state.security.value?.googleConnected == true -> Res.string.profile_security_google
            else -> Res.string.profile_security
        }
        Destination.PROFILE_EMERGENCY -> Res.string.profile_emergency
        Destination.PROFILE_PREFERENCES -> Res.string.profile_preferences
        else -> Res.string.profile_settings
    }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().then(if (hasResult) Modifier.alpha(0f).clearAndSetSemantics {} else Modifier)) {
        FloopelTopBar(s(title), Modifier.testTag("traveler-top-bar"), navigationIcon = {
            IconButton(model::back, Modifier.size(48.dp), enabled = !state.busy) { Icon(FloopelIcons.ArrowBack, s(Res.string.back)) }
        })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            when (state.route.destination) {
                Destination.PROFILE_EDIT -> ProfileEditor(state, model, photo)
                Destination.PROFILE_INTERESTS -> ProfileInterests(state, model)
                Destination.PROFILE_SECURITY -> ProfileSecurity(state, model, googleSignIn)
                Destination.PROFILE_EMERGENCY -> ProfileEmergency(state, model)
                Destination.PROFILE_PREFERENCES -> ProfilePreferences(state, model)
                else -> ProfileSettings(state, model, language, selectLanguage, erasure)
            }
            if (state.unknownOutcome) FloopelButton(s(Res.string.refresh), model::checkProfileSaveOutcome,
                Modifier.fillMaxWidth(), secondary = true, enabled = !state.busy)
        }
    }
    if (hasResult) Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        val heading = if (!state.saved) (if (state.unknownOutcome) Res.string.profile_save_unknown else Res.string.profile_save_failed) else when (state.route.destination) {
            Destination.PROFILE_INTERESTS -> Res.string.profile_interests_saved
            Destination.PROFILE_EMERGENCY -> Res.string.profile_emergency_saved
            Destination.PROFILE_PREFERENCES -> Res.string.profile_preferences_saved
            else -> Res.string.profile_saved
        }
        Column(Modifier.fillMaxSize()) {
            FloopelTopBar(s(heading), navigationIcon = {
                IconButton(if (state.saved) model::back else model::dismissProfileResult) { Icon(FloopelIcons.ArrowBack, s(Res.string.back)) }
            })
            ActionResultContent(s(heading), s(if (state.saved) Res.string.profile_saved_body else if (state.unknownOutcome) Res.string.unknown_outcome else Res.string.profile_save_failed_body),
                if (state.saved) "action_success.svg" else "action_progress.svg",
                s(if (state.saved) Res.string.profile_back_settings else Res.string.profile_back_form),
                if (state.saved) model::back else model::dismissProfileResult,
                secondary = if (!state.saved) s(if (state.unknownOutcome) Res.string.refresh else Res.string.profile_save_retry) else null,
                onSecondary = if (state.unknownOutcome) model::checkProfileSaveOutcome else model::retryProfileSave,
                enabled = !state.busy)
        }
    }
    }
}

@Composable
private fun ProfileEditor(state: TravelerState, model: TravelerViewModel, photo: (() -> Unit)?) {
    ReadContent(state.profile, model::refresh) { profile ->
        // Only small, non-secret draft fields are saved; a different account invalidates the draft.
        var first by rememberSaveable(state.identity.generation, profile.profileId) { mutableStateOf(profile.firstName) }
        var last by rememberSaveable(state.identity.generation, profile.profileId) { mutableStateOf(profile.lastName) }
        var username by rememberSaveable(state.identity.generation, profile.profileId) { mutableStateOf(profile.username) }
        var nationality by rememberSaveable(state.identity.generation, profile.profileId) { mutableStateOf(profile.nationalityCode) }
        val currentOwner = "${state.identity.generation}:${profile.profileId?.takeIf { it.isNotBlank() } ?: profile.username}"
        var restoredOwner by rememberSaveable { mutableStateOf(currentOwner) }
        if (restoredOwner != currentOwner) {
            first = profile.firstName; last = profile.lastName; username = profile.username; nationality = profile.nationalityCode
            restoredOwner = currentOwner
        }
        Surface(Modifier.fillMaxWidth(), color = FloopelBrand.travelerStartup, shape = FloopelShape.hero) {
            Box(Modifier.padding(16.dp)) { ProfileIdentity(profile, null) }
        }
        FloopelButton(s(Res.string.profile_photo_change), { photo?.invoke() },
            Modifier.fillMaxWidth().testTag("profile-edit-photo"), secondary = true, enabled = photo != null && !state.busy)
        FloopelFormTextField(first, { first = it }, Modifier.fillMaxWidth(), enabled = !state.busy,
            label = { Text(s(Res.string.first_name)) }, singleLine = true)
        FloopelFormTextField(last, { last = it }, Modifier.fillMaxWidth(), enabled = !state.busy,
            label = { Text(s(Res.string.last_name)) }, singleLine = true)
        val normalized = if (username == profile.username) username else normalizedUsername(username)
        val validUsername = normalized == profile.username || accountUsernamePattern.matches(normalized)
        FloopelFormTextField(username, { username = it }, Modifier.fillMaxWidth().testTag("profile-edit-username"),
            enabled = !state.busy, label = { Text(s(Res.string.account_username)) }, singleLine = true,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false), isError = !validUsername)
        if (!validUsername) AccountHint(s(Res.string.account_username_hint), error = true)
        ReadContent(state.nationalities, model::refresh) { options ->
            NationalityField(nationality, options, !state.busy, { nationality = it })
        }
        AccountHint(s(Res.string.profile_nationality_hint))
        val draft = profile.copy(firstName = first.trim(), lastName = last.trim(), username = normalized,
            nationalityCode = nationality)
        FloopelButton(s(Res.string.profile_save), { model.saveProfile(draft) },
            Modifier.fillMaxWidth(), enabled = !state.busy && !state.unknownOutcome && first.isNotBlank() &&
                last.isNotBlank() && validUsername && state.nationalities.value?.any { it.code == nationality } == true &&
                draft != profile)
    }
}

@Composable
private fun ProfileInterests(state: TravelerState, model: TravelerViewModel) {
    ReadContent(state.interests, model::refresh) { interests ->
        var selected by remember(interests) { mutableStateOf(interests.selected) }
        Text(s(Res.string.profile_interests_heading), style = MaterialTheme.typography.headlineMedium)
        Body(s(Res.string.profile_interests_body))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            interests.options.forEach { option -> FloopelFilterChip(option.id in selected,
                { selected = if (option.id in selected) selected - option.id else selected + option.id }, { Text(option.label) }, enabled = !state.busy) }
        }
        Body(s(Res.string.profile_interests_count, selected.size))
        FloopelButton(s(Res.string.profile_interests_save), { model.saveProfileInterests(selected) }, Modifier.fillMaxWidth(), enabled = !state.busy && !state.unknownOutcome && selected.size >= 3 && selected != interests.selected)
        if (state.saved) Body(s(Res.string.profile_saved))
    }
}

@Composable
private fun ProfileEmergency(state: TravelerState, model: TravelerViewModel) {
    val read = state.emergency
    if (read.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    read.failure?.let { ErrorPanel(it, model::refresh) }
    if (!read.loading && read.failure == null) {
        val previous = read.value
        var name by remember(previous) { mutableStateOf(previous?.name.orEmpty()) }
        var relationship by remember(previous) { mutableStateOf(previous?.relationship.orEmpty()) }
        var number by remember(previous) { mutableStateOf(previous?.nationalNumber.orEmpty()) }
        var region by remember(previous) { mutableStateOf(previous?.region.orEmpty()) }
        InfoCard(s(Res.string.profile_emergency_private))
        Body(s(Res.string.profile_emergency_private_body))
        FloopelFormTextField(name, { name = it }, Modifier.fillMaxWidth(), enabled = !state.busy, label = { Text(s(Res.string.profile_contact_name)) })
        FloopelFormTextField(relationship, { relationship = it }, Modifier.fillMaxWidth(), enabled = !state.busy, label = { Text(s(Res.string.profile_contact_relationship)) })
        ReadContent(state.nationalities, model::refresh) { options ->
            NationalityField(region, options, !state.busy, { region = it }, phoneRegion = true)
        }
        FloopelFormTextField(number, { number = it }, Modifier.fillMaxWidth(), enabled = !state.busy, label = { Text(s(Res.string.profile_contact_phone)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
        Body(s(Res.string.profile_contact_phone_hint))
        FloopelButton(s(Res.string.profile_emergency_save), { model.saveEmergency(EmergencyContact(name.trim(), relationship.trim(), region, number.trim())) }, Modifier.fillMaxWidth(),
            enabled = !state.busy && !state.unknownOutcome && name.isNotBlank() && number.isNotBlank() && state.nationalities.value?.any { it.code == region } == true)
        if (state.saved) Body(s(Res.string.profile_saved))
    }
}

@Composable
private fun ProfileSecurity(state: TravelerState, model: TravelerViewModel, googleSignIn: (suspend (String) -> String?)?) {
    ReadContent(state.security, model::refresh) { security ->
        if (security.hasPassword) {
            val passwordEnabled = !state.busy && !state.googleLink.inProgress
            var current by remember { mutableStateOf("") }; var replacement by remember { mutableStateOf("") }; var confirmation by remember { mutableStateOf("") }
            Text(s(Res.string.profile_password_heading), style = MaterialTheme.typography.headlineMedium)
            PasswordInput(current, { current = it }, passwordEnabled, s(Res.string.profile_password_current))
            PasswordInput(replacement, { replacement = it }, passwordEnabled, s(Res.string.profile_password_new))
            PasswordInput(confirmation, { confirmation = it }, passwordEnabled, s(Res.string.profile_password_confirm))
            Body(s(Res.string.profile_password_hint)); Body(s(Res.string.profile_password_different)); InfoCard(s(Res.string.profile_password_relogin))
            FloopelButton(s(Res.string.profile_password_save), { model.changeProfilePassword(current, replacement) }, Modifier.fillMaxWidth(),
                enabled = passwordEnabled && current.isNotBlank() && validTravelerPassword(replacement) && replacement == confirmation && current != replacement)
            if (googleSignIn != null) ProfileGoogleLink(state, model, security.googleConnected, googleSignIn)
        } else {
            if (security.googleConnected) InfoCard(s(Res.string.profile_google_connected))
            Body(s(Res.string.profile_password_missing))
            Text(s(Res.string.profile_password_setup), style = MaterialTheme.typography.titleLarge)
            Body(s(Res.string.profile_password_setup_body))
            var remaining by remember(state.passwordSetupRetryAt) { mutableLongStateOf((state.passwordSetupRetryAt - Clock.System.now().toEpochMilliseconds()).coerceAtLeast(0)) }
            LaunchedEffect(state.passwordSetupRetryAt) { while (remaining > 0) { kotlinx.coroutines.delay(500); remaining = (state.passwordSetupRetryAt - Clock.System.now().toEpochMilliseconds()).coerceAtLeast(0) } }
            FloopelButton(s(Res.string.profile_password_setup_send), model::setupProfilePassword, Modifier.fillMaxWidth(), enabled = !state.busy && remaining == 0L)
            if (state.saved) Body(s(Res.string.profile_password_setup_sent))
        }
    }
}

@Composable
private fun ProfilePreferences(state: TravelerState, model: TravelerViewModel) {
    ActionRow(s(Res.string.notification_device), s(Res.string.profile_device_body), { model.open(TravelerRoute(Destination.NOTIFICATION_DEVICE)) })
    ReadContent(state.preferences, model::refresh) { previous ->
        var changed by remember(previous) { mutableStateOf(previous) }
        Text(s(Res.string.notifications), style = MaterialTheme.typography.titleLarge); Body(s(Res.string.profile_preferences_notifications_body))
        changed.tripUpdates?.let { FloopelSwitchRow(s(Res.string.profile_trip_updates), it, !state.busy) { changed = changed.copy(tripUpdates = it) } }
        changed.marketing?.let { FloopelSwitchRow(s(Res.string.profile_marketing), it, !state.busy) { changed = changed.copy(marketing = it) } }
        changed.product?.let { FloopelSwitchRow(s(Res.string.profile_product_updates), it, !state.busy) { changed = changed.copy(product = it) } }
        Text(s(Res.string.profile_privacy), style = MaterialTheme.typography.titleLarge); Body(s(Res.string.profile_preferences_body))
        changed.profileDiscoverable?.let { FloopelSwitchRow(s(Res.string.profile_discoverable), it, !state.busy) { changed = changed.copy(profileDiscoverable = it) } }
        FloopelButton(s(Res.string.profile_preferences_save), { model.saveProfilePreferences(changed) }, Modifier.fillMaxWidth(), enabled = !state.busy && !state.unknownOutcome && changed != previous)
        if (state.saved) Body(s(Res.string.profile_saved))
    }
}

@Composable
private fun ProfileSettings(state: TravelerState, model: TravelerViewModel, language: String,
    selectLanguage: ((String) -> Unit)?, erasure: (() -> Unit)?) {
    var languageOpen by rememberSaveable { mutableStateOf(false) }
    fun open(destination: Destination) = model.open(TravelerRoute(destination))
    ReadContent(state.profile, model::refresh) { profile ->
        Surface(Modifier.fillMaxWidth(), color = FloopelBrand.travelerStartup, shape = FloopelShape.hero) {
            Box(Modifier.padding(16.dp)) { ProfileIdentity(profile, null) }
        }
    }
    Column {
        ProfileLink(s(Res.string.profile_private_identity), FloopelIcons.PersonOutline,
            s(Res.string.profile_private_identity_body)) { open(Destination.PROFILE_EDIT) }
        ProfileLink(s(Res.string.notification_device), FloopelIcons.NotificationsNone) {
            open(Destination.NOTIFICATION_DEVICE)
        }
        ProfileLink(s(Res.string.profile_interests), FloopelIcons.Explore) { open(Destination.PROFILE_INTERESTS) }
        ProfileLink(s(Res.string.profile_language), FloopelIcons.Language,
            s(if (language == "en") Res.string.language_english else Res.string.profile_language_id),
            enabled = selectLanguage != null && !state.busy) { languageOpen = true }
        ProfileLink(s(Res.string.profile_preferences), FloopelIcons.Lock) { open(Destination.PROFILE_PREFERENCES) }
        ProfileLink(s(Res.string.profile_emergency), FloopelIcons.ContactPhone,
            s(Res.string.profile_emergency_subtitle)) { open(Destination.PROFILE_EMERGENCY) }
        ProfileLink(s(Res.string.profile_security), FloopelIcons.Shield) { open(Destination.PROFILE_SECURITY) }
        if (model.itineraryReportsAvailable) ProfileLink(s(Res.string.moderation_title), FloopelIcons.ChatBubbleOutline) {
            open(Destination.OWNER_MODERATION)
        }
        ProfileLink(s(Res.string.profile_documents), FloopelIcons.CollectionsBookmark) {
            model.open(TravelerRoute(Destination.LEGAL, extra = "settings"))
        }
        ProfileLink(s(Res.string.profile_erasure), FloopelIcons.DeleteOutline, s(Res.string.profile_erasure_body),
            enabled = erasure != null && !state.busy, destructive = true) { erasure?.invoke() }
    }
    FloopelButton(s(Res.string.sign_out), model::logout, Modifier.fillMaxWidth(), secondary = true, enabled = !state.busy)
    if (languageOpen && selectLanguage != null) LanguageDialog(language, selectLanguage) { languageOpen = false }
}
