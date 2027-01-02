package com.floopel.feature.traveler.presentation.account

import com.floopel.feature.traveler.presentation.friends.*

import com.floopel.core.designsystem.component.FloopelNavigationIconButton
import androidx.compose.foundation.background
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import com.floopel.core.designsystem.component.FloopelCompactAction
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.core.designsystem.theme.FloopelBrand
import com.floopel.core.designsystem.theme.FloopelSpace
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.catalog.groupedProfileNumber
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.resources.*
import kotlinx.coroutines.flow.first
import kotlin.time.Clock

/** Returns per-level progress only when authoritative bounds are supplied. */
internal fun profileXpProgress(xp: Long, floor: Long?, remaining: Long?): Pair<Long, Long>? {
    if (floor == null || remaining == null || floor < 0 || remaining < 0 || xp < floor) return null
    val earned = xp - floor
    if (remaining > Long.MAX_VALUE - earned || earned + remaining == 0L) return null
    return earned to earned + remaining
}

@Composable
internal fun ProfileOverview(state: TravelerState, model: TravelerViewModel, onCover: (() -> Unit)? = null) {
    fun open(destination: Destination) = model.open(TravelerRoute(destination))
    val profile = state.profile.value
    val scroll = rememberScrollState()
    // Profile counters and the feed are revalidated on return. The first, shorter
    // layout can clamp the saved offset before the cards have arrived.
    val savedOffset = remember(scroll) { scroll.value }
    LaunchedEffect(scroll) {
        if (savedOffset == 0) return@LaunchedEffect
        val (_, interrupted) = snapshotFlow { scroll.maxValue to scroll.isScrollInProgress }
            .first { (max, moving) -> moving || max != Int.MAX_VALUE && max >= savedOffset }
        if (!interrupted && scroll.value < savedOffset) scroll.scrollTo(savedOffset)
    }
    Box(Modifier.fillMaxSize().background(FloopelBrand.travelerStartup)) {
        Box(Modifier.fillMaxWidth().height(168.dp)) {
            if (profile == null && state.profile.loading) {
                LoadingBlock(Modifier.fillMaxSize(), shape = androidx.compose.ui.graphics.RectangleShape, onDarkCover = true)
            } else ProfileCoverArtwork(profile?.bannerUrl, owner = true)
        }
        Column(Modifier.fillMaxSize()) {
            val solid by remember { derivedStateOf { scroll.value > 0 } }
            FloopelTopBar(Modifier.testTag("traveler-top-bar").background(if (solid) FloopelBrand.travelerStartup else Color.Transparent),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp), spacing = 8.dp) {
                Text(s(Res.string.account_profile_title), Modifier.weight(1f).testTag("profile-heading"), color = Color.White,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = .6.sp), fontWeight = FontWeight.Bold)
                if (profile != null && onCover != null) ProfileCoverButton(onCover)
                FloopelNavigationIconButton({ open(Destination.PROFILE_SETTINGS) }, Modifier.size(48.dp)
                    .background(FloopelBrand.travelerStartup.copy(alpha = .92f), CircleShape)) {
                    JournalIcon("gear", 22.dp, Color.White, s(Res.string.profile_settings))
                }
            }
            Column(Modifier.weight(1f).fillMaxWidth().testTag("personal-profile-content").verticalScroll(scroll)) {
                Box(Modifier.fillMaxWidth().heightIn(min = 104.dp)
                    .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 22.dp)) {
                    if (profile != null) ProfileIdentity(profile, state.deviceLocation.label)
                    else if (state.profile.loading) ProfileIdentityPlaceholder(state.deviceLocation.label != null)
                }
                Box(Modifier.fillMaxWidth().background(FloopelBrand.travelerStartup)
                    .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 20.dp)) {
                    if (state.identity.passport == null && state.identity.busy) {
                        LoadingBlock(Modifier.fillMaxWidth().height(84.dp).testTag("profile-passport"),
                            shape = RoundedCornerShape(18.dp), onDarkCover = true)
                    } else ProfilePassport(state.identity.passport) { open(Destination.PASSPORT) }
                }
                Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = FloopelSpace.gutter, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    state.profile.failure?.let { ErrorPanel(it, model::refresh) }
                    if (profile != null || state.profile.loading) OwnerFollowStats(state, model)
                    if (profile != null || state.profile.loading) {
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FloopelCompactAction(s(Res.string.profile_edit), Modifier.testTag("profile-edit-action"), profile != null, outlined = true) { open(Destination.PROFILE_EDIT) }
                            FloopelCompactAction(s(Res.string.public_profile), Modifier.testTag("profile-public-action"), profile != null, outlined = true) {
                                profile?.let { model.open(TravelerRoute(Destination.PUBLIC_PROFILE, it.username)) }
                            }
                        }
                    }
                    if (profile != null || state.profile.loading) FollowingPreview(state, model)
                    Text(s(Res.string.account_profile_journeys), style = MaterialTheme.typography.titleLarge)
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        ProfileShortcuts(state, model)
                        Column {
                            JournalLink(s(Res.string.profile_invitation_hub), "settings_mail",
                                state.profileTotals.value?.invitations?.let { s(Res.string.pending_invite_total, it) }
                                    ?: s(Res.string.profile_invitation_kinds),
                                modifier = Modifier.testTag("profile-invitations")) { open(Destination.INVITATIONS) }
                            JournalLink(s(Res.string.profile_quest_groups), "profile_quest",
                                modifier = Modifier.testTag("profile-quest-groups")) { open(Destination.QUEST_GROUPS) }
                        }
                    }
                }
            }
        }
    }
}

private val ProfileAvatarSize = 70.dp

@Composable
private fun ProfileIdentityPlaceholder(hasLocation: Boolean) {
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    val nameLine = with(density) { typography.headlineMedium.lineHeight.toDp() }
    val detailLine = with(density) { typography.bodySmall.lineHeight.toDp() }
    LoadingLayout { phase ->
        Row(Modifier.fillMaxWidth().testTag("profile-identity-loading"),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LoadingBlock(Modifier.size(ProfileAvatarSize).clip(CircleShape), phase)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.height(nameLine), contentAlignment = Alignment.CenterStart) {
                    LoadingBlock(Modifier.fillMaxWidth(.76f).height(nameLine * .65f), phase)
                }
                repeat(if (hasLocation) 2 else 1) { line ->
                    Box(Modifier.height(detailLine), contentAlignment = Alignment.CenterStart) {
                        LoadingBlock(Modifier.fillMaxWidth(if (line == 0) .56f else .4f).height(detailLine * .65f), phase)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileIdentity(profile: PersonalProfile, location: String?, compact: Boolean = false) {
    val name = "${profile.firstName} ${profile.lastName}".trim()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        TravelerAvatar(profileInitials(name), if (compact) 62.dp else ProfileAvatarSize, profile.avatarUrl, Modifier.testTag("profile-avatar"),
            labelStyle = MaterialTheme.typography.titleLarge)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(name, style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium, color = Color.White)
            Text("@${profile.username}", style = MaterialTheme.typography.bodySmall, color = Color.White)
            if (location != null) Text(location, Modifier.testTag("profile-device-location"),
                style = MaterialTheme.typography.bodySmall, color = Color.White)
        }
    }
}

@Composable
private fun ProfilePassport(passport: TravelerPassport?, open: () -> Unit) {
    Surface(onClick = open, modifier = Modifier.fillMaxWidth().testTag("profile-passport"),
        shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onSurface) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val narrow = maxWidth <= 325.dp
            val type = MaterialTheme.typography
            Row(Modifier.fillMaxWidth().heightIn(min = 84.dp)
                .padding(horizontal = if (narrow) 13.dp else 18.dp, vertical = if (narrow) 13.dp else 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (narrow) 10.dp else 14.dp)) {
                JournalIcon("passport", 31.dp, MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(s(Res.string.passport), style = type.titleMedium.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold))
                    Text(if (passport == null) s(Res.string.account_profile_passport_hint)
                        else s(Res.string.account_profile_passport, s(Res.string.level, passport.level, passport.levelName),
                            groupedProfileNumber(passport.xp)),
                        style = if (narrow) type.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 18.sp) else type.bodySmall,
                        color = MaterialTheme.colorScheme.primary)
                }
                JournalIcon("go", 24.dp, MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun ProfileShortcuts(state: TravelerState, model: TravelerViewModel) {
    // Counts are useful only when this account has complete data. Never infer totals from a partial page.
    val totals = state.profileTotals.value
    val plans = totals?.savedPlans ?: state.itineraries.value?.takeIf { list ->
        !state.itineraries.loading && state.itineraries.failure == null && list.all { it.visibility == "private" || it.visibility == "public" }
    }?.let { list -> list.count { it.visibility == "private" } to list.count { it.visibility == "public" } }
    val savedCount = state.savedSpots.value?.takeIf {
        !state.savedSpotsChanged && state.savedSpots.failure == null && !state.savedSpots.loading
    }?.let { page ->
        page.total?.takeIf { it >= page.spots.size }
            ?: page.spots.size.takeIf { page.page == 1 && page.totalPages <= 1 }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ProfileShortcut(s(Res.string.itinerary_yours), "profile_route",
                if (plans == null) s(Res.string.account_profile_plans) else if (plans.first + plans.second == 0) s(Res.string.profile_no_places)
                else s(Res.string.account_profile_plans_summary, plans.first, plans.second), true,
                loading = plans == null && (state.profileTotals.loading || state.itineraries.loading)) {
                model.open(TravelerRoute(Destination.ITINERARIES))
            }
            ProfileShortcut(s(Res.string.account_profile_saved), "save",
                savedCount?.let { s(Res.string.account_profile_saved_count, it) },
                loading = savedCount == null && state.savedSpots.loading) {
                model.open(TravelerRoute(Destination.SAVED_SPOTS))
            }
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ProfileShortcut(s(Res.string.trip_yours), "profile_route",
                totals?.incoming?.let { s(Res.string.trip_incoming_total, it) },
                loading = totals?.incoming == null && state.profileTotals.loading) {
                model.open(TravelerRoute(Destination.TRIPS))
            }
            ProfileShortcut(s(Res.string.account_profile_requests), "mail",
                totals?.requests?.let { if (it == 0) s(Res.string.journal_no_applications) else s(Res.string.application_history_total, it) }
                    ?: if (!state.applicationsForOrganizer && !state.applications.loading && state.applications.failure == null &&
                    state.applications.value?.items?.isEmpty() == true && state.applications.value.nextCursor == null)
                    s(Res.string.journal_no_applications) else s(Res.string.account_profile_requests_hint), true,
                loading = totals?.requests == null && (state.profileTotals.loading || state.applications.loading)) {
                model.open(TravelerRoute(Destination.APPLICATIONS))
            }
        }
    }
}

@Composable
private fun RowScope.ProfileShortcut(
    title: String,
    icon: String,
    subtitle: String?,
    accent: Boolean = false,
    loading: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(onClick = onClick, modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 106.dp),
        shape = FloopelShape.card, contentColor = MaterialTheme.colorScheme.onSurface,
        color = if (accent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            JournalIcon(icon, 22.dp, MaterialTheme.colorScheme.primary)
            Text(title, style = MaterialTheme.typography.labelLarge)
            if (loading) Box(Modifier.height(16.dp), contentAlignment = Alignment.CenterStart) {
                LoadingBlock(Modifier.fillMaxWidth(.72f).height(12.dp))
            } else subtitle?.let { Text(it, style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
internal fun ProfileAccountScreen(state: TravelerState, model: TravelerViewModel, signOut: () -> Unit, language: String = "id",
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
        Destination.PROFILE_SECURITY -> when (state.route.extra) {
            "password" -> if (state.security.value?.hasPassword == true) Res.string.profile_password_change else Res.string.profile_password_setup
            "google" -> when {
                state.security.value?.googleConnected == true -> Res.string.journal_security_title
                state.googleAccountConflict -> Res.string.gl_title
                else -> Res.string.gl_password
            }
            else -> Res.string.journal_security_title
        }
        Destination.PROFILE_EMERGENCY -> Res.string.profile_emergency
        Destination.PROFILE_PREFERENCES -> Res.string.journal_privacy_title
        Destination.PROFILE_SETTINGS -> if (state.route.extra == "language") Res.string.journal_language else Res.string.profile_settings
        else -> Res.string.profile_settings
    }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().then(if (hasResult) Modifier.alpha(0f).clearAndSetSemantics {} else Modifier)) {
        JournalToolbar(s(title), model::back, enabled = !state.busy,
            showBackSurface = state.route.destination != Destination.PROFILE_EDIT)
        key(state.route) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp,
            top = if (state.route.destination == Destination.PROFILE_SETTINGS && state.route.extra != "language") 5.dp else 12.dp,
            bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            when (state.route.destination) {
                Destination.PROFILE_EDIT -> ProfileEditor(state, model, photo)
                Destination.PROFILE_INTERESTS -> ProfileInterests(state, model)
                Destination.PROFILE_SECURITY -> ProfileSecurity(state, model, googleSignIn)
                Destination.PROFILE_EMERGENCY -> ProfileEmergency(state, model)
                Destination.PROFILE_PREFERENCES -> ProfilePreferences(state, model)
                else -> if (state.route.extra == "language" && selectLanguage != null) LanguageScreen(language, selectLanguage)
                    else ProfileSettings(state, model, language, selectLanguage, erasure, signOut)
            }
            }
            if (state.unknownOutcome) FloopelButton(s(Res.string.refresh), model::checkProfileSaveOutcome,
                Modifier.fillMaxWidth(), secondary = true, enabled = !state.busy)
        }
    }
    if (hasResult) Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        if (state.route.destination == Destination.PROFILE_PREFERENCES && !state.unknownOutcome) {
            PrivacySaveResult(state, model)
            return@Surface
        }
        val heading = if (!state.saved) (if (state.unknownOutcome) Res.string.profile_save_unknown else Res.string.profile_save_failed) else when (state.route.destination) {
            Destination.PROFILE_INTERESTS -> Res.string.profile_interests_saved
            Destination.PROFILE_EMERGENCY -> Res.string.profile_emergency_saved
            else -> Res.string.profile_saved
        }
        Column(Modifier.fillMaxSize()) {
            FloopelTopBar(s(heading), navigationIcon = {
                JournalBackButton(if (state.saved) model::back else model::dismissProfileResult)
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
private fun PrivacySaveResult(state: TravelerState, model: TravelerViewModel) {
    val saved = state.saved
    val ready = !state.busy
    val title = s(if (saved) Res.string.journal_privacy_saved else Res.string.privacy_unsaved)
    val contact = state.emergency.value?.takeIf {
        saved && state.identity.signedIn && !state.emergency.loading && state.emergency.failure == null
    }
    val digits = contact?.nationalNumber?.filter(Char::isDigit)
    val masked = if (contact != null && !contact.name.isBlank() && digits != null && digits.length > 4)
        s(Res.string.privacy_contact_summary, contact.name.trim(), digits.takeLast(4)) else null
    Column(Modifier.fillMaxSize()) {
        JournalToolbar(title, if (saved) model::back else model::dismissProfileResult, enabled = ready)
        if (saved) {
            val privacy = s(Res.string.privacy_saved_choices)
            StatusSummary(if (masked == null) title else s(Res.string.privacy_contact_saved),
                if (masked == null) privacy else s(Res.string.privacy_owner_only),
                masked?.let { "$it\n$privacy" }) {
                FloopelButton(s(Res.string.trip_action_continue), model::back,
                    Modifier.fillMaxWidth(), enabled = ready, inset = false)
                FloopelButton(s(Res.string.publication_privacy_check), model::dismissProfileResult,
                    Modifier.fillMaxWidth().testTag("privacy-review"), enabled = ready, secondary = true, inset = false)
            }
        } else {
            // Return to the retained form for review. Never replay a contact or privacy write here.
            StatusSummary(s(Res.string.privacy_connection_issue), s(Res.string.privacy_check_contact)) {
                FloopelButton(s(Res.string.retry), model::dismissProfileResult,
                    Modifier.fillMaxWidth().testTag("privacy-review"), enabled = ready, inset = false)
                FloopelButton(s(Res.string.report_cancel), {
                    model.dismissProfileResult()
                    model.back()
                }, Modifier.fillMaxWidth().testTag("privacy-cancel"), enabled = ready, secondary = true, inset = false)
            }
        }
    }
}

@Composable
private fun ProfileEditor(state: TravelerState, model: TravelerViewModel, photo: (() -> Unit)?) {
    ReadContent(state.profile, model::refresh, loading = {
        LoadingLayout { phase ->
            LoadingBlock(Modifier.fillMaxWidth().height(88.dp), phase, shape = FloopelShape.hero)
            Spacer(Modifier.height(14.dp))
            LoadingBlock(Modifier.fillMaxWidth().height(48.dp), phase)
        }
        LoadingFormFields(3)
    }) { profile ->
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
            Box(Modifier.padding(16.dp)) { ProfileIdentity(profile, null, compact = true) }
        }
        FloopelButton(s(Res.string.journal_choose_photo), { photo?.invoke() },
            Modifier.fillMaxWidth().testTag("profile-edit-photo"), secondary = true, inset = false, enabled = photo != null && !state.busy)
        val labelStyle = MaterialTheme.typography.labelMedium.copy(
            fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.sp,
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))
        FloopelInsetField(first, { first = it }, Modifier.fillMaxWidth(), enabled = !state.busy,
            label = s(Res.string.first_name), labelStyle = labelStyle)
        FloopelInsetField(last, { last = it }, Modifier.fillMaxWidth(), enabled = !state.busy,
            label = s(Res.string.last_name), labelStyle = labelStyle)
        val normalized = if (username == profile.username) username else normalizedUsername(username)
        val validUsername = normalized == profile.username || accountUsernamePattern.matches(normalized)
        FloopelInsetField(username, { username = it }, Modifier.fillMaxWidth().testTag("profile-edit-username"),
            enabled = !state.busy, label = s(Res.string.account_username), labelStyle = labelStyle,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false), isError = !validUsername)
        if (!validUsername) AccountHint(s(Res.string.account_username_hint), error = true)
        ReadContent(state.nationalities, model::refresh, loading = { LoadingFormFields(1) }) { options ->
            NationalityField(nationality, options, !state.busy, { nationality = it }, plainIcon = true)
        }
        Box(Modifier.heightIn(min = 25.dp), contentAlignment = Alignment.CenterStart) {
            Text(s(Res.string.profile_nationality_hint), style = MaterialTheme.typography.bodySmall,
                fontSize = 14.sp, lineHeight = 19.sp, letterSpacing = (-0.21).sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val draft = profile.copy(firstName = first.trim(), lastName = last.trim(), username = normalized,
            nationalityCode = nationality)
        val labels = state.interests.value?.let { interests ->
            interests.options.filter { it.id in interests.selected }.joinToString(" · ") { it.label }.ifBlank { null }
        }
        JournalLink(s(Res.string.profile_interests), "settings_book", labels, enabled = !state.busy, compact = true) {
            model.open(TravelerRoute(Destination.PROFILE_INTERESTS))
        }
        FloopelButton(s(Res.string.profile_save), { model.saveProfile(draft) },
            Modifier.fillMaxWidth(), inset = false, enabled = !state.busy && !state.unknownOutcome && first.isNotBlank() &&
                last.isNotBlank() && validUsername && state.nationalities.value?.any { it.code == nationality } == true &&
                draft != profile)
    }
}

@Composable
private fun ProfileInterests(state: TravelerState, model: TravelerViewModel) {
    ReadContent(state.interests, model::refresh, loading = { LoadingTextRows(4) }) { interests ->
        var selected by remember(interests) { mutableStateOf(interests.selected) }
        interests.options.forEach { option ->
            FloopelSwitchRow(option.label, option.id in selected, !state.busy) { on ->
                selected = if (on) selected + option.id else selected - option.id
            }
        }
        if (selected.size < 3) Body(s(Res.string.profile_interests_body))
        FloopelButton(s(Res.string.profile_interests_save), { model.saveProfileInterests(selected) }, Modifier.fillMaxWidth().testTag("interests-save"), inset = false,
            enabled = !state.busy && !state.unknownOutcome && selected.size >= 3 && selected != interests.selected)
        if (state.saved) Body(s(Res.string.profile_saved))
    }
}

@Composable
private fun ProfileEmergency(state: TravelerState, model: TravelerViewModel) {
    val read = state.emergency
    if (read.loading && read.failure == null) LoadingFormFields(4)
    read.failure?.let { ErrorPanel(it, model::refresh) }
    if (!read.loading && read.failure == null) {
        val previous = read.value
        var name by remember(previous) { mutableStateOf(previous?.name.orEmpty()) }
        var relationship by remember(previous) { mutableStateOf(previous?.relationship.orEmpty()) }
        var number by remember(previous) { mutableStateOf(previous?.nationalNumber.orEmpty()) }
        var region by remember(previous) { mutableStateOf(previous?.region.orEmpty()) }
        val fieldLabel = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 18.sp)
        StatusMessage(s(Res.string.journal_privacy_note))
        FloopelInsetField(name, { name = it }, Modifier.fillMaxWidth(), enabled = !state.busy, labelStyle = fieldLabel, label = s(Res.string.profile_contact_name))
        FloopelInsetField(relationship, { relationship = it }, Modifier.fillMaxWidth(), enabled = !state.busy, labelStyle = fieldLabel, label = s(Res.string.profile_contact_relationship))
        ReadContent(state.nationalities, model::refresh, loading = { LoadingFormFields(1) }) { options ->
            NationalityField(region, options, !state.busy, { region = it }, phoneRegion = true,
                preferredRegion = state.profile.value?.nationalityCode.orEmpty())
        }
        FloopelInsetField(number, { number = it }, Modifier.fillMaxWidth(), enabled = !state.busy, labelStyle = fieldLabel, label = s(Res.string.profile_contact_phone), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(s(Res.string.profile_contact_phone_hint), color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp, lineHeight = 23.sp,
                    letterSpacing = (-0.21).sp, fontWeight = FontWeight.Normal,
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
            FloopelButton(s(Res.string.profile_emergency_save), { model.saveEmergency(EmergencyContact(name.trim(), relationship.trim(), region, number.trim())) }, Modifier.fillMaxWidth(),
                enabled = !state.busy && !state.unknownOutcome && name.isNotBlank() && number.isNotBlank() &&
                    state.nationalities.value?.any { it.code == region } == true &&
                    previous != EmergencyContact(name.trim(), relationship.trim(), region, number.trim()))
        }
        if (state.saved) Body(s(Res.string.profile_saved))
    }
}

@Composable
private fun ProfileSecurity(state: TravelerState, model: TravelerViewModel, googleSignIn: (suspend (String) -> String?)?) {
    ReadContent(state.security, model::refresh, loading = { LoadingTextRows() }) { security ->
        if (state.route.extra == "google" && googleSignIn != null) {
            ProfileGoogleLink(state, model, security.googleConnected, googleSignIn)
        } else if (state.route.extra != "password") {
            Text(s(Res.string.journal_method), style = MaterialTheme.typography.titleLarge)
            val methods = listOfNotNull(s(Res.string.email).takeIf { security.hasPassword },
                s(Res.string.profile_google_connected).takeIf { security.googleConnected })
            if (methods.isNotEmpty()) StatusMessage(methods.joinToString(" · "))
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                FloopelButton(s(if (security.hasPassword) Res.string.profile_password_change else Res.string.profile_password_setup),
                    { model.open(TravelerRoute(Destination.PROFILE_SECURITY, extra = "password")) },
                    Modifier.fillMaxWidth(), enabled = !state.busy, secondary = true, inset = false)
                if (googleSignIn != null && (security.hasPassword || security.googleConnected)) {
                    FloopelButton(s(Res.string.journal_google), { model.open(TravelerRoute(Destination.PROFILE_SECURITY, extra = "google")) },
                        Modifier.fillMaxWidth(), enabled = !state.busy, inset = false)
                }
            }
        } else if (security.hasPassword) {
            val passwordEnabled = !state.busy && !state.googleLink.inProgress
            var current by remember { mutableStateOf("") }; var replacement by remember { mutableStateOf("") }; var confirmation by remember { mutableStateOf("") }
            StatusTitle(s(Res.string.profile_password_heading))
            PasswordInput(current, { current = it }, passwordEnabled, s(Res.string.profile_password_current))
            PasswordInput(replacement, { replacement = it }, passwordEnabled, s(Res.string.profile_password_new))
            PasswordInput(confirmation, { confirmation = it }, passwordEnabled, s(Res.string.profile_password_confirm))
            val hintStyle = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.24).sp, fontWeight = FontWeight.Normal,
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))
            Text(s(Res.string.profile_password_hint), style = hintStyle)
            Text(s(Res.string.profile_password_different), style = hintStyle)
            StatusMessage(s(Res.string.profile_password_relogin))
            FloopelButton(s(Res.string.profile_password_save), { model.changeProfilePassword(current, replacement) }, Modifier.fillMaxWidth(),
                inset = false, enabled = passwordEnabled && current.isNotBlank() && validTravelerPassword(replacement) && replacement == confirmation && current != replacement)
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
    ReadContent(state.preferences, model::refresh, loading = { LoadingTextRows(4) }) { previous ->
        var changed by remember(previous) { mutableStateOf(previous) }
        var reviewRestriction by remember(previous, state.identity.generation) { mutableStateOf(false) }
        changed.profileDiscoverable?.let {
            FloopelSwitchRow(s(Res.string.journal_limit_profile), !it, !state.busy) { restricted ->
                changed = changed.copy(profileDiscoverable = !restricted)
            }
        }
        changed.showSavedSpots?.let { visible ->
            FloopelSwitchRow(s(Res.string.profile_show_saved_spots), visible, !state.busy) {
                changed = changed.copy(showSavedSpots = it)
            }
        }
        // Contact details and preferences use independent writes with separate readback on retry.
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { ProfileEmergency(state, model) }
            Text(s(Res.string.notifications), Modifier.heightIn(min = 29.dp).wrapContentHeight(),
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 20.sp, lineHeight = 27.sp, letterSpacing = (-0.3).sp, fontWeight = FontWeight.Bold,
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
        }
        Text(s(Res.string.profile_preferences_notifications_body), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Normal, fontSize = 14.sp,
                lineHeight = 21.sp, letterSpacing = (-0.21).sp,
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
        changed.tripUpdates?.let { FloopelSwitchRow(s(Res.string.profile_trip_updates), it, !state.busy) { changed = changed.copy(tripUpdates = it) } }
        changed.marketing?.let { FloopelSwitchRow(s(Res.string.profile_marketing), it, !state.busy) { changed = changed.copy(marketing = it) } }
        changed.product?.let { FloopelSwitchRow(s(Res.string.profile_product_updates), it, !state.busy) { changed = changed.copy(product = it) } }
        val restricting = model.friends != null && previous.profileDiscoverable == true && changed.profileDiscoverable == false
        val canSave = !state.busy && !state.unknownOutcome && changed != previous
        FloopelButton(s(Res.string.journal_privacy_save), {
            if (restricting) reviewRestriction = true else model.saveProfilePreferences(changed)
        }, Modifier.fillMaxWidth().testTag("profile-settings-save"), enabled = canSave)
          if (reviewRestriction && restricting) {
            val motion = rememberDialogMotion()
            val cancel = motion.exit { reviewRestriction = false }
            AlertDialog(
                onDismissRequest = cancel, modifier = motion.layer,
                title = { Text(s(Res.string.friend_restrict_title)) },
                text = { Text(s(Res.string.friend_restrict_impact)) },
                confirmButton = {
                    TextButton(motion.exit {
                        reviewRestriction = false
                        model.saveProfilePreferences(changed)
                    }, Modifier.testTag("profile-restrict-confirm"), enabled = canSave) { Text(s(Res.string.friend_restrict_save)) }
                },
                dismissButton = {
                    TextButton(cancel, Modifier.testTag("profile-restrict-cancel")) {
                        Text(s(Res.string.friend_cancel_dialog))
                    }
                },
            )
        }
      if (state.saved) Body(s(Res.string.profile_saved))
    }
}

@Composable
private fun ProfileSettings(state: TravelerState, model: TravelerViewModel, language: String,
    selectLanguage: ((String) -> Unit)?, erasure: (() -> Unit)?, signOut: () -> Unit) {
    fun open(destination: Destination) = model.open(TravelerRoute(destination))
    Column {
        JournalLink(s(Res.string.notification_device), "settings_mail") {
            open(Destination.NOTIFICATION_DEVICE)
        }
        JournalLink(s(Res.string.profile_interests), "settings_book") { open(Destination.PROFILE_INTERESTS) }
        JournalLink(s(Res.string.journal_language), "settings_book",
            s(if (language == "en") Res.string.language_english else Res.string.profile_language_id),
            enabled = selectLanguage != null && !state.busy) {
            model.open(TravelerRoute(Destination.PROFILE_SETTINGS, extra = "language"))
        }
        JournalLink(s(Res.string.journal_privacy_contact), "settings_lock") { open(Destination.PROFILE_PREFERENCES) }
        JournalLink(s(Res.string.journal_security), "settings_lock") { open(Destination.PROFILE_SECURITY) }
        if (model.friends != null) {
            JournalLink(s(Res.string.friend_blocked), "settings_lock") { model.friendList(FriendList.BLOCKED) }
            JournalLink(s(Res.string.friend_suspended), "settings_lock") { model.friendList(FriendList.SUSPENDED) }
        }
        if (model.itineraryReportsAvailable) JournalLink(s(Res.string.journal_reports), "settings_chat") {
            open(Destination.OWNER_MODERATION)
        }
        JournalLink(s(Res.string.journal_legal), "settings_book") {
            model.open(TravelerRoute(Destination.LEGAL, extra = "settings"))
        }
        JournalLink(s(Res.string.profile_erasure), "settings_lock", enabled = erasure != null && !state.busy) { erasure?.invoke() }
        Spacer(Modifier.height(7.dp))
        FloopelButton(s(Res.string.journal_logout), signOut, Modifier.fillMaxWidth().testTag("profile-sign-out"),
            secondary = true, enabled = !state.busy, inset = false)
    }
}
