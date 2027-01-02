package com.floopel.feature.traveler.presentation.passport

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.CircleShape
import com.floopel.feature.traveler.presentation.home.JournalIcon
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.catalog.groupedProfileNumber
import com.floopel.feature.traveler.presentation.account.profileXpProgress
import com.floopel.feature.traveler.resources.*
import kotlinx.coroutines.delay
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Figma 04, Passport 2280:71368–71378. Only the signed-in traveler's progress can supply a result. */
@Composable
internal fun PassportScreen(state: TravelerState, model: TravelerViewModel, share: (String) -> Unit) {
    val passport = state.identity.passport
    val ui = state.passportContent
    val profile = state.profile.value.takeIf { state.profile.failure == null }
    val username = profile?.username?.takeIf(String::isNotBlank)
    val loading = state.identity.busy || state.profile.loading || passport == null && state.identity.failure == null ||
        passport != null && profile == null && state.profile.failure == null
    val payload = remember(username, passport?.level, passport?.xp) {
        if (username != null && passport != null) runCatching { passportSummaryJson(username, passport.level, passport.xp) }.getOrNull() else null
    }
    val focused = passport?.badges?.firstOrNull { it.id == ui.badgeId }
    val revoked = passport?.completions?.firstOrNull {
        it.id.isNotBlank() && it.id == state.route.id && it.rewardStatus == "revoked"
    }
    LaunchedEffect(state.profile.failure, ui.expandedQr) {
        if (state.profile.failure != null && ui.expandedQr) model.closePassportDetail()
    }
    LaunchedEffect(ui.badgeId, focused, loading) {
        if (!loading && ui.badgeId != null && focused == null) model.closePassportDetail()
    }
    Column(Modifier.fillMaxSize().testTag("passport-screen")) {
        JournalToolbar(s(when {
            ui.expandedQr -> Res.string.journal_qr
            ui.completed && focused == null -> Res.string.passport_history_title
            else -> Res.string.passport
        }), model::back)
        when {
            loading -> PassportLoading(ui.completed, ui.expandedQr)
            passport == null || state.identity.failure != null -> PassportFailure(model::refresh, state.identity.retryAtMillis)
            focused != null -> PassportBadgeFocus(focused) { model.closePassportDetail() }
            ui.expandedQr && payload != null && username != null -> PassportExpandedQr(username, profile, passport, payload, model::closePassportDetail)
            ui.completed -> PassportHistory(state, passport, model, share)
            profile != null && payload == null -> MissingPassportIdentity(model)
            revoked != null && payload != null && profile != null -> {
                StatusSummary("${profile.firstName} ${profile.lastName}".trim().ifBlank { "@${profile.username}" },
                    passport.identityLine(profile.username), s(Res.string.passport_revoked_history, revoked.title),
                    modifier = Modifier.testTag("passport-completed-${revoked.id}")) {
                    FloopelButton(s(Res.string.journal_qr_enlarge), model::expandPassportQr,
                        Modifier.fillMaxWidth().testTag("passport-enlarge"), inset = false)
                    FloopelButton(s(Res.string.passport_return_quest), { model.open(TravelerRoute(Destination.QUESTS)) },
                        Modifier.fillMaxWidth(), secondary = true, inset = false)
                }
            }
            else -> PassportOverview(state, passport, profile, payload, model)
        }
    }
}

@Composable
private fun ColumnScope.PassportLoading(history: Boolean, expanded: Boolean) {
    LoadingLayout(Modifier.weight(1f).verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp, vertical = 12.dp)) { phase ->
        when {
            expanded -> LoadingBlock(Modifier.align(Alignment.CenterHorizontally).size(287.dp), phase)
            history -> LoadingListItems(phase, 3, avatar = true)
            else -> {
                Column(Modifier.fillMaxWidth().height(190.dp).padding(20.dp)) {
                    LoadingBlock(Modifier.width(95.dp).height(16.dp), phase)
                    Spacer(Modifier.height(18.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LoadingLines(phase, metadata = true)
                        LoadingBlock(Modifier.size(114.dp), phase)
                    }
                }
                LoadingBlock(Modifier.fillMaxWidth().height(48.dp), phase)
                Spacer(Modifier.height(14.dp))
                LoadingBlock(Modifier.fillMaxWidth().height(48.dp), phase)
                Spacer(Modifier.height(14.dp))
                LoadingBlock(Modifier.fillMaxWidth(.56f).height(20.dp), phase)
                Spacer(Modifier.height(8.dp))
                LoadingBlock(Modifier.fillMaxWidth(.77f).height(14.dp), phase)
                Spacer(Modifier.height(20.dp))
                LoadingListItems(phase, 2, avatar = true)
            }
        }
    }
}

@Composable
private fun ColumnScope.PassportFailure(retry: () -> Unit, retryAt: Long) {
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val viewport = maxHeight
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = viewport).padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
            PassportArtwork("passport_failed.svg", 192.dp, 128.dp)
            PassportHeading(s(Res.string.passport_failed))
            PassportBody(s(Res.string.passport_failed_body))
        }
    }
    PassportFooter(s(Res.string.retry), retry, retryAt)
}

@Composable
private fun MissingPassportIdentity(model: TravelerViewModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PassportSectionHeading(s(Res.string.passport_identity_missing))
        StatusMessage(s(Res.string.passport_identity_hidden))
        FloopelButton(s(Res.string.passport_check_profile), { model.open(TravelerRoute(Destination.PROFILE_EDIT)) },
            Modifier.fillMaxWidth().testTag("passport-check-profile"), inset = false)
    }
}

@Composable
private fun TravelerPassport.identityLine(username: String) =
    "@$username  ·  ${s(Res.string.passport_level_only, level)}  ·  ${s(Res.string.passport_xp_total, passportNumber(xp))}"

@Composable
private fun PassportHistory(state: TravelerState, passport: TravelerPassport, model: TravelerViewModel, share: (String) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (passport.completions.isEmpty()) StatusMessage(s(Res.string.passport_no_completed))
        passport.completions.forEach { completion ->
            val granted = completion.rewardStatus == "granted"
            val badge = passport.badges.firstOrNull { granted && it.id == completion.earnedBadgeId }
            if (badge != null) {
                PassportBadgeRow(badge, completion, model, inHistory = true)
            }
            val running = state.identity.running?.takeIf { run ->
                run.status == "completed" && state.identity.completed && granted &&
                    state.identity.completionReward?.let { it.participationId == run.id &&
                        it.completionId.isNotBlank() && it.completionId == completion.id && it.granted } == true
            }
            val progress = running?.let {
                if (it.completed == 1) s(Res.string.passport_completed_one)
                else s(Res.string.passport_completed_count, it.completed)
            }
            val points = completion.xpAwarded?.takeIf { granted }?.let { s(Res.string.passport_xp_total, passportNumber(it.toLong())) }
            val detail = if (!granted) completion.rewardLabel() ?: s(Res.string.passport_completed_meta)
            else listOfNotNull(if (badge == null) completion.historyDate() else null, progress, points).joinToString("  ·  ").ifBlank {
                completion.rewardLabel() ?: s(Res.string.passport_completed_meta)
            }
            StatusHeading(completion.title, detail, Modifier.testTag("passport-completed-${completion.id}"))
            if (running != null) {
                FloopelButton(s(Res.string.passport_view_result), { model.open(TravelerRoute(Destination.QUEST_PROGRESS, running.id)) },
                    Modifier.fillMaxWidth(), inset = false)
            } else completion.slug?.takeIf(String::isNotBlank)?.let { slug ->
                FloopelButton(s(Res.string.passport_open_quest), { model.open(TravelerRoute(Destination.QUEST, slug)) },
                    Modifier.fillMaxWidth(), inset = false)
            }
            if (completion.shareAvailable == true) {
                val text = s(Res.string.passport_share_text, completion.title)
                FloopelButton(s(Res.string.passport_share), { share(text) }, Modifier.fillMaxWidth(), secondary = true, inset = false)
            }
        }
        FloopelButton(s(Res.string.passport_return), model::back, Modifier.fillMaxWidth().testTag("passport-history-back"),
            secondary = true, inset = false)
    }
}

@Composable
private fun ColumnScope.PassportOverview(state: TravelerState, passport: TravelerPassport, profile: PersonalProfile?, payload: String?, model: TravelerViewModel) {
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
        .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PassportCard(passport, profile, payload, model::expandPassportQr)
            if (payload != null) FloopelButton(s(Res.string.journal_qr_enlarge), model::expandPassportQr, Modifier.fillMaxWidth().testTag("passport-enlarge"), secondary = true, inset = false)
            else {
                Surface(shape = FloopelShape.card, color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(s(Res.string.passport_identity_failed_body), style = passportBodyStyle())
                    }
                }
                FloopelButton(s(Res.string.passport_identity_retry), model::refreshPassportIdentity, Modifier.fillMaxWidth(), secondary = true, enabled = !state.profile.loading)
            }
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                PassportSectionHeading(passport.levelText())
                passport.xpToNextLevel?.takeIf { it >= 0 }?.let { PassportBody(s(Res.string.journal_next_level, passportNumber(it))) }
                profileXpProgress(passport.xp, passport.xpFloor, passport.xpToNextLevel)?.let { (earned, needed) ->
                    val fraction = (earned.toDouble() / needed).toFloat()
                    Box(Modifier.fillMaxWidth().padding(top = 4.dp).height(8.dp).clip(FloopelShape.pill)
                        .progressSemantics(fraction).testTag("passport-level-progress")
                        .background(MaterialTheme.colorScheme.primaryContainer)) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction)
                            .background(MaterialTheme.colorScheme.primary, FloopelShape.pill))
                    }
                }
            }
            passport.badges.forEach { badge ->
                val award = passport.completions.firstOrNull { it.earnedBadgeId == badge.id && it.rewardStatus == "granted" }
                PassportBadgeRow(badge, award, model)
            }
            if (passport.completions.isNotEmpty()) {
                JournalLink(s(Res.string.journal_completion_history), "profile_quest",
                    passport.completions.first().title, modifier = Modifier.testTag("passport-history"), compact = true) {
                    model.passportCompleted(true)
                }
            } else if (passport.running.isEmpty() && passport.xp == 0L && !state.quests.loading && state.quests.failure == null) {
                state.quests.value?.items?.firstOrNull {
                    it.isTaken == false && it.availability == "active" && it.executionStatus == "available" && it.card.slug.isNotBlank()
                }?.card?.let { card ->
                    val open = { model.open(TravelerRoute(Destination.QUEST, card.slug)) }
                    val detail = listOfNotNull(s(Res.string.location_activity_count, card.activityCount),
                        card.xp?.let { s(Res.string.passport_reward_preview, it) }).joinToString("  ·  ")
                    JournalLink(card.title, "profile_quest", detail, compact = true, open = open)
                    FloopelButton(s(Res.string.passport_open_quest), open, Modifier.fillMaxWidth(), inset = false)
                }
            }
            if (passport.running.isNotEmpty()) PassportSectionHeading(s(Res.string.passport_continue_heading))
            passport.running.forEach { quest ->
                JournalLink(quest.title, "profile_quest", s(Res.string.quest_progress_count, quest.completed, quest.total),
                    modifier = Modifier.testTag("passport-running-${quest.id}")) { model.continueQuest(quest.id) }
            }
            TextButton({ model.open(TravelerRoute(Destination.QUESTS)) }, Modifier.fillMaxWidth()) {
                Text(s(Res.string.journal_all_quests), style = MaterialTheme.typography.labelLarge)
            }
    }
}

@Composable
private fun PassportBadgeRow(badge: TravelerPassportBadge, award: TravelerPassportCompletion?, model: TravelerViewModel,
    inHistory: Boolean = false) {
    Surface(onClick = { model.focusPassportBadge(badge.id) },
        Modifier.fillMaxWidth().testTag("passport-badge-${badge.id}"), shape = FloopelShape.card,
        color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onSurface) {
        Row(Modifier.heightIn(min = 77.dp).padding(horizontal = 12.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (badge.imageUrl.isNullOrBlank()) {
                Box(Modifier.size(40.dp).background(Color(0xFFFFF0D2), CircleShape), contentAlignment = Alignment.Center) {
                    JournalIcon("profile_quest", 22.dp, Color(0xFF3730A3))
                }
            } else PassportBadgeArt(badge, 40.dp, 40.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(badge.name, style = passportLabelStyle())
                val caption = if (inHistory) award?.historyDate() else award?.rewardLabel()
                PassportBody(caption ?: s(Res.string.passport_awarded))
            }
        }
    }
}

@Composable
private fun TravelerPassportCompletion.historyDate(): String? {
    val zone = TimeZone.currentSystemDefault()
    val completion = completedAt ?: return null
    val local = completion.toLocalDateTime(zone)
    val timeZone = com.floopel.feature.traveler.presentation.trip.tripZoneAbbreviation(zone, completion)
    return "${local.travelerTimestamp(travelerMonths())} $timeZone"
}

@Composable
private fun TravelerPassportCompletion.rewardLabel(): String? {
    val date = completedAt?.travelerDate()
    val xp = xpAwarded?.takeIf { rewardStatus == "granted" }?.let { "+" + s(Res.string.passport_xp_total, passportNumber(it.toLong())) }
    val revoked = if (rewardStatus == "revoked") s(Res.string.quest_revoked_heading) else null
    return listOfNotNull(date, xp, revoked).joinToString(" · ").ifBlank { null }
}

@Composable
private fun TravelerPassport.levelText() = if (levelName.isBlank()) s(Res.string.passport_level_only, level)
    else s(Res.string.level, level, levelName)

@Composable
private fun PassportCard(passport: TravelerPassport, profile: PersonalProfile?, payload: String?, expand: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val enlarge = s(Res.string.journal_qr_enlarge)
    Column(Modifier.fillMaxWidth().testTag("passport-card").clip(RoundedCornerShape(22.dp))
        .then(if (payload != null) Modifier.clickable(role = Role.Button, onClickLabel = enlarge, onClick = expand) else Modifier)) {
        Surface(color = colors.primary, contentColor = colors.onPrimary) {
            Column(Modifier.fillMaxWidth().heightIn(min = 190.dp).padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Text(s(Res.string.passport_brand), style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp,
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).heightIn(min = 114.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom)) {
                        Text(if (payload != null && profile != null) "${profile.firstName} ${profile.lastName}".trim()
                            else s(Res.string.passport_identity_failed), style = passportSectionStyle())
                        if (payload != null && profile != null) Text("@${profile.username}", style = passportBodyStyle())
                        Text(passport.levelText(), Modifier.padding(top = 8.dp), style = passportBodyStyle())
                    }
                    if (payload != null && profile != null) PassportQr(payload, profile.username, passport, false)
                }
            }
        }
        Surface(color = colors.primaryContainer, contentColor = colors.onSurface) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 18.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                JournalIcon("medal", 22.dp, colors.primary)
                Text(s(Res.string.passport_xp_total, passportNumber(passport.xp)), style = MaterialTheme.typography.labelLarge)
                val badgeCount = s(Res.string.journal_badges, passport.badges.size)
                val onlyBadge = passport.badges.singleOrNull()?.name?.takeIf { it.isNotBlank() }
                Text(listOfNotNull(badgeCount, onlyBadge).joinToString("  ·  "), Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.End, style = passportBodyStyle())
            }
        }
    }
}

@Composable
private fun PassportQr(payload: String, username: String, passport: TravelerPassport, large: Boolean) {
    // The encoder already reserves four modules of quiet zone on all sides.
    Surface(Modifier.size(if (large) 287.dp else 114.dp).testTag(if (large) "passport-qr-expanded" else "passport-qr-preview"), shape = RoundedCornerShape(12.dp), color = Color.White) {
        Box(contentAlignment = Alignment.Center) {
            FloopelQrCode(payload, s(Res.string.passport_qr_description, username, passport.level, passportNumber(passport.xp)),
                Modifier.size(if (large) 287.dp else 108.dp).testTag("passport-qr-code"),
                loading = { LoadingBlock(Modifier.fillMaxSize()) }) {
                Text(s(Res.string.passport_qr_unavailable), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun ColumnScope.PassportExpandedQr(username: String, profile: PersonalProfile?, passport: TravelerPassport, payload: String, close: () -> Unit) {
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { PassportQr(payload, username, passport, true) }
        StatusHeading(profile?.let { "${it.firstName} ${it.lastName}".trim() }.orEmpty().ifBlank { "@$username" },
            passport.identityLine(username))
        Text(s(Res.string.journal_qr_info), style = MaterialTheme.typography.bodyLarge.copy(
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)),
            color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp, lineHeight = 22.sp,
            fontWeight = FontWeight.Normal, letterSpacing = (-0.24).sp)
        FloopelButton(s(Res.string.journal_qr_close), close, Modifier.fillMaxWidth(), inset = false)
    }
}

@Composable
private fun ColumnScope.PassportBadgeFocus(badge: TravelerPassportBadge, close: () -> Unit) {
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val viewport = maxHeight
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = viewport).padding(horizontal = 20.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { PassportBadgeArt(badge, 128.dp, 149.333.dp) }
            PassportHeading(badge.name); PassportBody(s(Res.string.passport_badge_body))
            Surface(shape = FloopelShape.card, color = MaterialTheme.colorScheme.surfaceContainerLow) { Text(s(Res.string.passport_recorded), Modifier.fillMaxWidth().padding(16.dp), style = passportLabelStyle()) }
        }
    }
    PassportFooter(s(Res.string.passport_all_badges), close)
}

@Composable
private fun PassportBadgeArt(badge: TravelerPassportBadge, width: Dp, height: Dp) {
    if (badge.imageUrl != null) Media(badge.imageUrl, Modifier.size(width, height), contentScale = ContentScale.Fit, placeholderIcon = FloopelIcons.WorkspacePremium)
    else Icon(FloopelIcons.WorkspacePremium, null, if (width == 48.dp) Modifier.size(32.dp) else Modifier.size(width, height), tint = MaterialTheme.colorScheme.primary)
}

@Composable
private fun PassportArtwork(file: String, width: Dp, height: Dp) {
    var ready by remember(file) { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        AsyncImage(Res.getUri("files/$file"), null, Modifier.size(width, height).testTag(if (ready) "passport-artwork-ready" else "passport-artwork-loading"), onSuccess = { ready = true })
    }
}

@Composable
private fun PassportFooter(label: String, action: () -> Unit, retryAt: Long = 0) {
    var now by remember { mutableLongStateOf(Clock.System.now().toEpochMilliseconds()) }
    LaunchedEffect(retryAt) { while (now < retryAt) { delay(1000); now = Clock.System.now().toEpochMilliseconds() } }
    FloopelButton(label, action, Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp), enabled = now >= retryAt)
}

@Composable private fun passportNumber(value: Long): String = groupedProfileNumber(value, if (s(Res.string.catalog_decimal_separator) == ",") "." else ",")
@Composable private fun passportLabelStyle() = MaterialTheme.typography.titleSmall.copy(fontSize = 16.sp, lineHeight = 21.6.sp)
@Composable private fun passportBodyStyle() = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp,
    letterSpacing = (-0.14).sp, lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))
@Composable private fun passportSectionStyle() = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 24.sp,
    letterSpacing = (-0.5).sp, fontWeight = FontWeight.Bold,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))
@Composable private fun PassportBody(value: String) { Text(value, style = passportBodyStyle(), color = MaterialTheme.colorScheme.onSurfaceVariant) }
@Composable private fun PassportHeading(value: String) { Text(value, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium) }
@Composable private fun PassportSectionHeading(value: String) { Text(value, Modifier.semantics { heading() }, style = passportSectionStyle()) }
