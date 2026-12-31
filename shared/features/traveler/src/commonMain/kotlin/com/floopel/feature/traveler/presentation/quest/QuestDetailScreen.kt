package com.floopel.feature.traveler.presentation.quest

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.catalog.catalogCount
import com.floopel.feature.traveler.presentation.catalog.catalogScore
import com.floopel.feature.traveler.resources.*
import com.floopel.feature.traveler.links.*
import com.floopel.feature.traveler.presentation.trip.registrationDateTime
import com.floopel.feature.traveler.presentation.trip.tripZoneAbbreviation
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

@Composable
internal fun questActionColors(emphasized: Boolean) =
    if (emphasized && MaterialTheme.colorScheme.surface.luminance() > 0.5f)
        ButtonDefaults.buttonColors(containerColor = Color(0xFF30278E), contentColor = MaterialTheme.colorScheme.onPrimary)
    else null

/** Public checkpoint previews never fetch activity answers or proof. */
@Composable
internal fun QuestDetail(state: TravelerState, model: TravelerViewModel, share: (String) -> Unit,
    publicLinks: TravelerPublicLinks, language: String) {
    val quest = state.quest.value
    if (quest != null && state.rejectedQuestAdmission == quest.card.id && !state.quest.loading &&
        state.quest.failure == null && quest.boundOwner()?.status == "not_completed") {
        Column(Modifier.fillMaxSize()) {
            QuestToolbar(s(Res.string.quest_start_declined), model::back)
            val limit = quest.limit?.takeIf { it > 0 }
            StatusSummary(s(Res.string.quest_no_places),
                if (limit == null) s(Res.string.quest_no_places_generic) else s(Res.string.quest_capacity_reached, limit),
                s(Res.string.quest_enrolment_closed)) {
                FloopelButton(s(Res.string.quest_return_catalog), model::returnToQuestCatalog,
                    Modifier.fillMaxWidth().testTag("quest-full-catalog"), inset = false)
            }
        }
        return
    }
    if (quest?.availability == "upcoming" && quest.boundOwner()?.status == "not_completed" &&
        quest.boundOwner()?.participation == null && !state.quest.loading && state.quest.failure == null) {
        val months = travelerMonths()
        val start = quest.startsAt?.let { instant ->
            val zone = TimeZone.currentSystemDefault()
            val zoneLabel = tripZoneAbbreviation(zone, instant)
            val date = registrationDateTime(instant.toLocalDateTime(zone), months)
            s(Res.string.quest_upcoming_start, date, zoneLabel)
        }
        Column(Modifier.fillMaxSize()) {
            QuestToolbar(s(Res.string.quest_upcoming_title), model::back)
            StatusSummary(quest.card.title, start ?: questAvailability(quest.availability),
                s(Res.string.quest_upcoming_message)) {
                FloopelButton(s(Res.string.quest_upcoming_catalog), {
                    if (state.stack.dropLast(1).lastOrNull()?.destination == Destination.QUESTS) model.back()
                    else model.open(TravelerRoute(Destination.QUESTS))
                }, Modifier.fillMaxWidth().testTag("upcoming-to-catalog"), inset = false, enabled = !state.busy)
            }
        }
        return
    }
    // A catalog deadline cannot close an existing owner's participation on a different revision.
    if (quest?.availability == "ended" && quest.boundOwner()?.status == "not_completed" &&
        !state.quest.loading && state.quest.failure == null) {
        Column(Modifier.fillMaxSize()) {
            QuestToolbar(s(Res.string.quest_ended_heading), model::back)
            StatusSummary(quest.card.title, s(Res.string.quest_ended_details)) {
                FloopelButton(s(Res.string.quest_others), {
                    if (state.stack.dropLast(1).lastOrNull()?.destination == Destination.QUESTS) model.back()
                    else model.open(TravelerRoute(Destination.QUESTS))
                }, Modifier.fillMaxWidth().testTag("ended-to-catalog"), inset = false)
                FloopelButton(s(Res.string.quest_my_history), {
                    model.open(TravelerRoute(Destination.PASSPORT))
                    model.passportCompleted(true)
                }, Modifier.fillMaxWidth().testTag("ended-to-passport"), secondary = true, inset = false)
            }
        }
        return
    }
    val sharedText = quest?.let { publicLinks.text(TravelerPublicTarget.Quest(it.card.slug), language,
        s(Res.string.quest_share_text, it.card.title, it.card.locations.joinToString(" \u00B7 ") { location -> location.name })) }
    val cover = currentQuestCover(quest?.card?.covers.orEmpty())
    val onShare = sharedText?.let { text -> { share(text) } }
    // Only a single public GPS step can use the dedicated pre-admission view.
    val gpsStart = quest != null && quest.card.mode == "personal" && quest.availability == "active" &&
        quest.card.activityCount == 1 && quest.steps.singleOrNull()?.kind == "gps" &&
        quest.boundOwner()?.let { it.status == "not_completed" && it.participation == null } == true
    val sequence = if (cover == null && state.identity.signedIn && state.identity.executionConfigured &&
        !state.quest.loading && state.quest.failure == null) quest?.admissionSequence() else null
    val headerLocation = quest?.card?.locations?.singleOrNull()?.takeIf {
        (gpsStart || cover != null) && it.name.isNotBlank() && it.id.isNotBlank()
    }
    val openLocation = headerLocation?.let { location ->
        { model.open(TravelerRoute(Destination.DETAIL, location.id, CatalogKind.LOCATION.name)) }
    }
    val compactStep = quest?.steps?.singleOrNull()?.takeIf {
        quest.card.activityCount == 1 && it.spotId == null && it.status == null &&
            (gpsStart || (cover != null && it.kind == "question" && quest.boundOwner()?.status == "not_completed"))
    }
    Column(Modifier.fillMaxSize()) {
        val inProgress = quest?.boundOwner()?.status == "active"
        val plainPersonal = cover == null && quest?.card?.mode == "personal"
        val gap = if (inProgress || plainPersonal) 12.dp else 14.dp
        val deviceRequired = plainPersonal && !state.identity.executionConfigured && quest.boundOwner()?.status == "not_completed"
        if (sequence != null && quest != null) QuestToolbar(quest.card.title, model::back, onShare)
        else if (cover == null || gpsStart) QuestToolbar(s(if (gpsStart) Res.string.quest_checkin_label else Res.string.quest_detail_title),
            model::back, onShare, showBackSurface = false, neutralBack = gpsStart)
        LazyColumn(Modifier.fillMaxSize().testTag("quest-detail"),
            contentPadding = PaddingValues(top = when { gpsStart || sequence != null -> 12.dp; cover == null -> 16.dp; else -> 0.dp }, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(when { sequence != null -> 14.dp; gpsStart -> 10.dp; cover == null -> gap; else -> 16.dp })) {
            if (state.quest.loading && quest == null) questSection("loading") {
                LoadingLayout { phase ->
                    LoadingBlock(Modifier.fillMaxWidth(.52f).height(14.dp), phase)
                    Spacer(Modifier.height(14.dp))
                    LoadingBlock(Modifier.fillMaxWidth(.82f).height(28.dp), phase)
                    Spacer(Modifier.height(14.dp))
                    LoadingBlock(Modifier.fillMaxWidth(.68f).height(18.dp), phase)
                    Spacer(Modifier.height(24.dp))
                    repeat(3) {
                        LoadingBlock(Modifier.fillMaxWidth(if (it == 2) .58f else 1f).height(15.dp), phase)
                        Spacer(Modifier.height(8.dp))
                    }
                    Spacer(Modifier.height(12.dp))
                    LoadingListItems(phase, 1, avatar = true)
                    Spacer(Modifier.height(14.dp))
                    LoadingBlock(Modifier.fillMaxWidth().height(48.dp), phase)
                }
            }
            if (quest != null) {
                if (sequence != null) questSection("heading") { SequencePreview(quest, sequence, state, model) }
                else if (gpsStart) questSection("heading") { CheckInHeading(quest, cover, openLocation, compactStep) }
                else item("heading") { QuestHeading(quest, cover, model::back, onShare, openLocation, compactStep) }
            }
            state.quest.failure?.let { questSection("failure") { ErrorPanel(it, model::refresh) } }
            if (quest != null) {
                if (quest.availability != "active") questSection("availability") {
                    Body(if (quest.availability == "owner_snapshot") s(Res.string.quest_owner_snapshot)
                        else questAvailability(quest.availability))
                }
                if (quest.description.isNotBlank()) questSection("description") {
                    RichBody(quest.description, MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 16.sp, lineHeight = when {
                            sequence != null -> 21.sp
                            gpsStart -> 25.25.sp
                            cover != null -> 25.sp
                            inProgress || plainPersonal -> 23.sp
                            else -> 26.sp
                        }, letterSpacing = when { gpsStart -> (-0.184).sp; cover != null -> (-0.32).sp; else -> (-0.24).sp },
                        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
                }
                if (sequence == null) questSection("owner-action") {
                    val rewardGap = when {
                        deviceRequired -> 8.dp
                        cover != null -> 10.dp
                        else -> gap
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(rewardGap)) {
                        quest.card.xp?.takeIf { !gpsStart || it > 0 || !quest.badgeName.isNullOrBlank() }?.let { xp ->
                            QuestRewardPreview(quest, xp, cover != null && !gpsStart, inProgress)
                        }
                        // Inset buttons already provide vertical space around both adjoining touch targets.
                        Column(verticalArrangement = Arrangement.spacedBy(gap - 8.dp)) actions@{
                            QuestOwnerAction(quest, state, model, covered = cover != null && !gpsStart, checkIn = gpsStart)
                            if (gpsStart) return@actions
                            FloopelButton(s(Res.string.journal_see_passport), { model.open(TravelerRoute(Destination.PASSPORT)) },
                                Modifier.fillMaxWidth().padding(top = if (deviceRequired) 4.dp else 0.dp), secondary = true, inset = true,
                                outlineColor = if (cover == null) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.primaryContainer)
                            TextButton({
                                if (state.stack.dropLast(1).lastOrNull()?.destination == Destination.QUESTS) model.back()
                                else model.open(TravelerRoute(Destination.QUESTS))
                            }, Modifier.fillMaxWidth().padding(top = 4.dp)) { Text(s(Res.string.journal_all_quests)) }
                        }
                    }
                }
                if (quest.travelerPreviews.isNotEmpty() || quest.travelers.isNotEmpty()) questSection("travelers") {
                    Column(Modifier.padding(top = if (cover == null) 2.dp else 0.dp),
                        verticalArrangement = Arrangement.spacedBy(if (quest.travelerPreviews.isEmpty()) 12.dp else 8.dp)) {
                        Text(s(Res.string.quest_travelers), Modifier.heightIn(min = 28.dp), style = MaterialTheme.typography.titleMedium,
                            fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold)
                        if (quest.travelerPreviews.isEmpty()) {
                            val names = quest.travelers
                            Body(if (names.size == 2) s(Res.string.quest_two_travelers, names[0], names[1])
                                else names.joinToString(", "))
                        }
                        else quest.travelerPreviews.forEach { traveler ->
                            val username = traveler.username.trim().removePrefix("@")
                            val public = username.isNotBlank() && !username.equals("deleted_user", true)
                            if (public) {
                                val name = traveler.displayName.ifBlank { "@$username" }
                                ActionRow(name, "@$username".takeIf { it != name },
                                    onClick = { model.open(TravelerRoute(Destination.PUBLIC_PROFILE, username)) },
                                    leading = {
                                        if (traveler.avatarUrl.isNullOrBlank()) Box(Modifier.size(40.dp).background(
                                            MaterialTheme.colorScheme.primaryContainer, androidx.compose.foundation.shape.CircleShape),
                                            contentAlignment = Alignment.Center) { JournalIcon("quest_person", 21.dp, MaterialTheme.colorScheme.primary) }
                                        else TravelerAvatar(profileInitials(name), 40.dp, traveler.avatarUrl)
                                    },
                                    minimumHeight = 68.dp, verticalPadding = 8.dp, titleStyle = MaterialTheme.typography.titleMedium,
                                    trailing = { Icon(FloopelIcons.ChevronRight, null, tint = MaterialTheme.colorScheme.primary) })
                            } else if (traveler.displayName.isNotBlank()) Body(traveler.displayName)
                        }
                    }
                }
                if (headerLocation == null && quest.card.locations.isNotEmpty()) questSection("locations") {
                    Column {
                        quest.card.locations.forEach { location ->
                            ActionRow(location.name, minimumHeight = if (sequence == null && quest.travelerPreviews.isEmpty()) 69.dp else 68.dp, onClick = {
                                model.open(TravelerRoute(Destination.DETAIL, location.id, CatalogKind.LOCATION.name))
                            }, titleStyle = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 21.sp,
                                fontWeight = FontWeight.SemiBold, letterSpacing = (-0.24).sp), leading = {
                                Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.primaryContainer,
                                    androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                                    JournalIcon("area_target", 21.dp, MaterialTheme.colorScheme.primary)
                                }
                            }, trailing = { JournalIcon("settings_arrow", 20.dp, MaterialTheme.colorScheme.primary) })
                        }
                    }
                }
                if (quest.instructions.isNotBlank()) questSection("instructions") {
                    val ordered = sequence != null
                    Column(Modifier.padding(top = if (ordered) 0.dp else 2.dp),
                        verticalArrangement = Arrangement.spacedBy(if (ordered) 14.dp else 12.dp)) {
                        Text(s(Res.string.quest_how), Modifier.heightIn(min = if (ordered) 23.dp else 26.dp), style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 23.sp, letterSpacing = (-0.255).sp))
                        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
                            val body = MaterialTheme.typography.bodyMedium
                            RichBody(quest.instructions, if (ordered) body.copy(
                                fontSize = 14.sp, lineHeight = 19.sp, letterSpacing = (-0.21).sp
                            ) else body)
                        }
                    }
                }
                if (compactStep != null || (sequence != null && sequence.none { it.spotId != null })) return@LazyColumn
                questSection("steps-title") { Text(s(Res.string.quest_steps, quest.steps.size), style = MaterialTheme.typography.titleLarge) }
                items(quest.steps.sortedBy { it.ordinal }, key = { it.id }) { step ->
                    Box(Modifier.padding(horizontal = 20.dp)) { QuestCheckpoint(step, quest, state, model) }
                }
            }
        }
    }
}

@Composable
private fun SequencePreview(quest: QuestReader, steps: List<QuestStep>, state: TravelerState, model: TravelerViewModel) {
    val title = s(Res.string.quest_sequential_summary, steps.size)
    val first = s(Res.string.quest_catalog_available)
    val locked = s(Res.string.quest_stage_locked)
    val lines = steps.mapIndexed { index, step ->
        listOf(step.ordinal, step.title, if (index == 0) first else locked).joinToString(" · ")
    }
    val reward = listOfNotNull(quest.card.xp?.let { "$it XP" }, quest.badgeName?.takeIf(String::isNotBlank))
    val preview = if (reward.isEmpty()) lines else lines + (listOf(s(Res.string.journal_quest_reward)) + reward).joinToString(" · ")
    Column(Modifier.fillMaxWidth().testTag("quest-sequence"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        when (val count = quest.remaining) {
            null -> StatusTitle(title)
            1 -> StatusHeading(title, s(Res.string.quest_one_place_left))
            else -> StatusHeading(title, s(Res.string.travel_open_places, count))
        }
        StatusMessage(preview.joinToString("\n"))
        if (quest.card.mode == "personal") {
            FloopelButton(s(Res.string.quest_start_solo), model::takeQuest, Modifier.fillMaxWidth().testTag("quest-take"),
                enabled = quest.canTake(state.identity) && !state.busy, inset = false)
        } else {
            // Group membership must be checked before offering creation or resuming the existing group.
            FloopelButton(s(Res.string.quest_groups), {
                model.open(TravelerRoute(Destination.QUEST_GROUPS, quest.card.id, quest.card.slug))
            }, Modifier.fillMaxWidth().testTag("quest-sequence-groups"), enabled = !state.busy, inset = false)
            StatusMessage(s(Res.string.quest_group_note))
        }
    }
}

/** A single GPS preview is still a Quest. Only the ordinary, authorized admission action starts it. */
@Composable
private fun CheckInHeading(quest: QuestReader, cover: QuestCoverVariant?, openLocation: (() -> Unit)?, step: QuestStep?) {
    val colors = MaterialTheme.colorScheme
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    // The primary button includes a 4 dp visual inset. Keep a full 14 dp between the panel and text.
    Column(Modifier.fillMaxWidth().testTag("quest-checkin-detail").padding(bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (cover != null) Media(cover.url, Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(18.dp))
            .testTag("quest-cover"), placeholderIcon = FloopelIcons.Image)
        val link = if (openLocation == null) Modifier else Modifier.testTag("quest-cover-location")
            .clickable(role = Role.Button, onClick = openLocation)
        Column(Modifier.fillMaxWidth().then(link), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(quest.card.title, style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 22.sp,
                fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, lineHeightStyle = lines))
            if (openLocation != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                JournalIcon("pin", 16.dp, colors.onSurfaceVariant)
                Text(quest.card.locations.single().name, color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 21.sp,
                        letterSpacing = 0.sp, lineHeightStyle = lines))
            }
        }
        val expanded = rememberSaveable(quest.card.id, step?.id) { mutableStateOf(false) }
        val reveal = if (step?.title.isNullOrBlank()) Modifier else Modifier.clickable(role = Role.Button,
            onClickLabel = s(Res.string.quest_activity)) { expanded.value = !expanded.value }
        Surface(shape = RoundedCornerShape(16.dp), color = colors.surfaceContainerLow) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).then(reveal).padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                JournalIcon("area_target", 19.dp, colors.primary)
                val label = s(Res.string.quest_location_verification)
                Text(if (expanded.value && step != null) "$label · ${step.title}" else label, Modifier.weight(1f),
                    fontSize = 15.sp, lineHeight = 19.sp, letterSpacing = 0.sp)
                Text(s(Res.string.quest_gps_acronym), color = colors.primary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Keep the heading readable over photography and allow tall titles at large font scales. */
@Composable
private fun QuestHeading(quest: QuestReader, cover: QuestCoverVariant?, back: () -> Unit, share: (() -> Unit)?,
    openLocation: (() -> Unit)?, compactStep: QuestStep?) {
    val mode = s(if (quest.card.mode == "group") Res.string.quest_mode_group_upper else Res.string.quest_mode_personal_detail)
    val area = quest.card.locations.joinToString(" · ") { it.name }
    val heading: @Composable (Modifier) -> Unit = { modifier ->
        val running = quest.boundOwner()?.status == "active"
        val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
        val spacing = if (cover != null) 5.dp else if (running || quest.card.mode == "personal") 12.dp else 14.dp
        Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing)) {
            Text(listOf(area, mode).filter(String::isNotBlank).joinToString("  /  ").uppercase(),
                modifier = if (openLocation == null) Modifier else Modifier.testTag("quest-cover-location")
                    .clickable(role = Role.Button, onClick = openLocation),
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    lineHeight = if (cover == null) 18.sp else 16.sp, lineHeightStyle = lines),
                color = if (cover == null) MaterialTheme.colorScheme.primary else Color.White)
            Text(quest.card.title, style = MaterialTheme.typography.headlineSmall.copy(
                fontSize = if (running && cover == null) 23.sp else 24.sp, fontWeight = FontWeight.Bold,
                lineHeight = if (cover == null) 32.sp else 28.sp, lineHeightStyle = lines, letterSpacing = (-0.79).sp))
            val count = if (quest.card.activityCount == 1) s(Res.string.group_one_activity)
                else s(Res.string.location_activity_count, quest.card.activityCount)
            val kind = if (cover != null && quest.steps.size == quest.card.activityCount) {
                when (quest.steps.map { it.kind }.distinct().singleOrNull()) {
                    "question" -> s(Res.string.quest_question_kind)
                    "gps" -> s(Res.string.quest_gps_kind)
                    else -> null
                }
            } else null
            val activity = listOfNotNull(count, kind).joinToString(" · ")
            val expanded = rememberSaveable(quest.card.id, compactStep?.id) { mutableStateOf(false) }
            Text(if (expanded.value && compactStep != null) "$activity · ${compactStep.title}" else activity,
                modifier = if (compactStep?.title.isNullOrBlank()) Modifier else Modifier.testTag("quest-cover-step")
                    .clickable(role = Role.Button, onClickLabel = s(Res.string.quest_activity)) { expanded.value = !expanded.value },
                color = if (cover == null) MaterialTheme.colorScheme.onSurfaceVariant else Color.White,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = if (cover == null) 14.sp else 15.sp,
                    fontWeight = if (cover == null) FontWeight.Normal else FontWeight.SemiBold,
                    lineHeight = if (cover == null) 21.sp else 20.sp, lineHeightStyle = lines))
        }
    }
    if (cover == null) {
        heading(Modifier.padding(horizontal = 20.dp))
        return
    }
    Box(Modifier.fillMaxWidth().heightIn(min = 292.dp).testTag("quest-cover")) {
        Media(cover.url, Modifier.matchParentSize(), placeholderIcon = FloopelIcons.Image)
        Spacer(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color(0x5C171542),
            .46f to Color(0x85181637), 1f to Color(0xF011132F))))
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            heading(Modifier.align(Alignment.BottomStart).padding(start = 20.dp, end = 20.dp, top = 84.dp, bottom = 24.dp))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp).testTag("quest-toolbar"), horizontalArrangement = Arrangement.SpaceBetween) {
            FloopelNavigationIconButton(back, color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.primary) {
                Icon(FloopelIcons.ArrowBack, s(Res.string.back))
            }
            if (share != null) FloopelNavigationIconButton(share, color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary) {
                Icon(FloopelIcons.Share, s(Res.string.quest_share))
            }
        }
    }
}

@Composable
private fun QuestRewardPreview(quest: QuestReader, xp: Long, covered: Boolean, inProgress: Boolean) {
    Surface(Modifier.fillMaxWidth().testTag("quest-reward-preview"), shape = FloopelShape.card,
        color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onSurface) {
        Row(Modifier.heightIn(min = 76.dp).padding(horizontal = if (!covered) 16.dp else 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (quest.card.badgeUrl != null) Media(quest.card.badgeUrl, Modifier.size(40.dp), quest.badgeName,
                FloopelIcons.EmojiEvents, ContentScale.Fit)
            else if (covered) {
                Box(Modifier.size(48.dp).background(Color(0xFFFFF0D2),
                    androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                    JournalIcon("medal", 22.dp, Color(0xFF985600))
                }
            } else JournalIcon(if (quest.card.mode == "group") "medal" else "profile_quest",
                if (quest.card.mode == "group") 30.dp else 22.dp, MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(s(Res.string.journal_quest_reward), style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = if (!covered) 16.sp else 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold))
                Text(listOfNotNull(s(Res.string.xp, xp), quest.badgeName).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (covered || !inProgress) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
private fun QuestOwnerAction(quest: QuestReader, state: TravelerState, model: TravelerViewModel, covered: Boolean, checkIn: Boolean) {
    val owner = quest.boundOwner()
    val running = owner?.participation?.takeIf { owner.status == "active" && it.status == "active" }
    val actionSpacing = when {
        running != null -> 8.dp
        quest.card.mode == "group" -> 10.dp
        !state.identity.executionConfigured -> 8.dp
        else -> 12.dp
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(actionSpacing)) {
        when {
            running != null -> {
                Text(s(Res.string.quest_in_progress), Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 16.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold,
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
                QuestProgressLabel(running)
                FloopelButton(s(Res.string.quest_taken), model::continueQuest, Modifier.fillMaxWidth().testTag("quest-continue"),
                    enabled = !state.busy && !state.identity.busy && !state.quest.loading && state.quest.failure == null)
            }
            owner?.status == "completed" -> InfoCard(s(Res.string.quest_complete_title))
            quest.card.mode == "group" -> {
                Surface(Modifier.fillMaxWidth().heightIn(min = 94.dp), shape = FloopelShape.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Text(s(Res.string.quest_group_note), Modifier.wrapContentHeight().padding(16.dp),
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = (-0.15).sp))
                }
                FloopelButton(s(Res.string.quest_groups), { model.open(TravelerRoute(Destination.QUEST_GROUPS, quest.card.id, quest.card.slug)) }, Modifier.fillMaxWidth(), enabled = !state.busy)
            }
            else -> {
                if (quest.remaining != null && quest.limit != null) Text(s(Res.string.quest_detail_quota, quest.remaining, quest.limit),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp, lineHeight = 18.9.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                val canStart = quest.canTake(state.identity) && !state.busy && !state.quest.loading && state.quest.failure == null
                FloopelButton(s(if (checkIn) Res.string.quest_begin_checkin else Res.string.journal_begin_quest), model::takeQuest, Modifier.fillMaxWidth().testTag("quest-take"), inset = true,
                    enabled = canStart,
                    colors = questActionColors(canStart && covered))
                if (!state.identity.executionConfigured && owner?.status == "not_completed") {
                    Surface(Modifier.fillMaxWidth().heightIn(min = 88.dp), shape = FloopelShape.card,
                        color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Text(s(Res.string.quest_provider_missing), Modifier.wrapContentHeight().padding(16.dp),
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 20.sp,
                                letterSpacing = (-0.15).sp))
                    }
                }
            }
        }
    }
}

@Composable
private fun QuestCheckpoint(step: QuestStep, quest: QuestReader, state: TravelerState, model: TravelerViewModel) {
    val owner = quest.boundOwner()
    val status = owner?.participation?.takeIf { owner.status == "active" }?.steps?.get(step.id) ?: step.status
    Surface(Modifier.fillMaxWidth().testTag("quest-checkpoint-${step.id}"), shape = FloopelShape.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(step.ordinal.toString().padStart(2, '0'), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text(step.title.ifBlank { s(Res.string.quest_activity) }, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            }
            if (status != null) Text(s(when (status) { "completed" -> Res.string.quest_checkpoint_complete
                "locked", "available", "ready", "pending" -> Res.string.quest_checkpoint_incomplete
                else -> Res.string.quest_progress_unavailable }), style = MaterialTheme.typography.labelSmall,
                color = if (status == "completed") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            step.spotId?.let { id ->
                val read = state.questSpots[id]
                if (read?.loading == true) LoadingRows(1)
                read?.failure?.let { ErrorPanel(it, { model.loadQuestSpot(id) }) }
                read?.value?.let { spot ->
                    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { model.openEntry(spot) }.testTag("quest-checkpoint-spot-$id"),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Media(spot.coverUrl, Modifier.size(72.dp).clip(FloopelShape.media), placeholderIcon = FloopelIcons.Image)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(spot.title, style = MaterialTheme.typography.titleSmall)
                            spot.locationName?.let { Text(it, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Normal), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            val decimal = s(Res.string.catalog_decimal_separator)
                            val score = spot.aiReference?.takeUnless { it.suppressed }?.score?.takeIf { it.isFinite() && it in 0.0..5.0 }
                            val count = spot.commentCount?.takeIf { it >= 0 }
                            val description = listOfNotNull(score?.let { s(Res.string.reference_rating, catalogScore(it, decimal)) },
                                count?.let { s(Res.string.comments_count, it) }).joinToString(", ")
                            FloopelCheckpointRating(score, score?.let { catalogScore(it, decimal) }, count?.let { catalogCount(it, decimal) }, description,
                                Modifier.testTag("quest-checkpoint-rating-$id"))
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.questSection(key: String, content: @Composable () -> Unit) {
    item(key) { Box(Modifier.padding(horizontal = 20.dp)) { content() } }
}
