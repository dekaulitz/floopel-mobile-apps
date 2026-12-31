package com.floopel.feature.traveler.presentation.quest

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.floopel.feature.traveler.presentation.home.JournalIcon
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.delay
import kotlin.time.Clock

@Composable
internal fun QuestToolbar(title: String, onBack: () -> Unit, share: (() -> Unit)? = null, showBackSurface: Boolean = true,
    neutralBack: Boolean = !showBackSurface) {
    JournalToolbar(title, onBack, tag = "quest-toolbar", showBackSurface = showBackSurface, neutralBack = neutralBack) {
        if (share != null) IconButton(share) { Icon(FloopelIcons.Share, s(Res.string.quest_share)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QuestList(state: TravelerState, model: TravelerViewModel) {
    if (state.route.extra == GroupQuestPicker) {
        QuestGroupPicker(state, model)
        return
    }
    val browse = state.questBrowse
    val read = state.quests
    val checkIn = browse.filter.checkInOnly
    val page = read.value
    val scroll = rememberLazyListState()
    var lastRevision by rememberSaveable { mutableStateOf(browse.revision) }
    var lastCheckIn by rememberSaveable { mutableStateOf(checkIn) }
    state.nearbyQuests?.let { nearby ->
        NearbyQuestContent(nearby, state.identity.executionConfigured, model,
            page?.items.orEmpty().filter { it.availability == "active" && it.card.mode == "group" })
        return
    }
    LaunchedEffect(browse.revision, checkIn) {
        if (lastRevision != browse.revision || lastCheckIn != checkIn) scroll.scrollToItem(0)
        lastRevision = browse.revision
        lastCheckIn = checkIn
    }
    LaunchedEffect(browse.revision, page?.page, read.loading, read.failure, browse.taken, checkIn) {
        if (!browse.taken && page != null && page.page < page.totalPages && !read.loading && read.failure == null)
            snapshotFlow { (scroll.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1) >= scroll.layoutInfo.totalItemsCount - 3 }
                .distinctUntilChanged().collect { if (it) model.more() }
    }
    Column(Modifier.fillMaxSize()) {
        JournalToolbar(s(if (browse.taken) Res.string.journal_running else Res.string.quests), model::back,
            tag = "quest-toolbar", showBackSurface = false, neutralBack = true) {
            if (!browse.taken) FilledTonalButton(model::openQuestFilter, Modifier.widthIn(min = 92.dp).heightIn(min = 48.dp).testTag("quest-filter-open"),
                contentPadding = PaddingValues(horizontal = 14.dp),
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.primary)) {
                JournalIcon("filter", 18.dp)
                Spacer(Modifier.width(7.dp))
                Text(s(Res.string.journal_filter), fontSize = 15.sp, lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold, letterSpacing = (-0.15).sp)
            }
        }
        val showRunning = browse.taken && !browse.takenRows.value.isNullOrEmpty() && browse.takenRows.failure == null
        LazyColumn(Modifier.fillMaxSize().testTag("quest-catalog"), state = scroll,
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = if (browse.taken) 16.dp else 0.dp, bottom = 28.dp),
            verticalArrangement = when {
                showRunning -> Arrangement.Top
                // The compact catalogue button adds a 4 dp inset above its visible surface.
                browse.taken && browse.takenRows.value?.isEmpty() == true -> Arrangement.spacedBy(11.dp)
                else -> Arrangement.spacedBy(14.dp)
            }) {
            if (!browse.taken) item(key = "controls") {
                Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    JournalTab(s(Res.string.all), !checkIn && browse.filter.participationMode != "group",
                        Modifier.testTag("quest-mode-all")) { model.questMode(null) }
                    JournalTab(s(Res.string.quest_checkin_tab), checkIn,
                        Modifier.testTag("quest-mode-checkin")) {
                        model.questMode(browse.filter.participationMode?.takeIf { it == "personal" }, checkInOnly = true)
                    }
                    JournalTab(s(Res.string.journal_group), browse.filter.participationMode == "group",
                        Modifier.testTag("quest-mode-group")) { model.open(TravelerRoute(Destination.QUEST_GROUPS)) }
                }
                Spacer(Modifier.height(1.dp))
                val filter = browse.filter
                if (filter.locationId != null || filter.minXP != null || filter.maxXP != null || filter.participationMode == "personal") {
                    val summary = listOfNotNull(filter.locationName,
                        if (filter.participationMode == "personal") s(Res.string.quest_catalog_personal) else null,
                        filter.minXP?.let { s(Res.string.quest_filter_min_summary, it) },
                        filter.maxXP?.let { s(Res.string.quest_filter_max_summary, it) }).joinToString(" · ")
                    Body(summary)
                    TextButton(model::clearQuestFilters) { Text(s(Res.string.quest_filter_remove)) }
                }
            }
            if (!browse.taken) {
                if (checkIn && state.identity.signedIn) item("check-in-area") {
                    QuestShortcut(s(Res.string.near_check), "area_target", s(Res.string.quest_checkin_hint),
                        Modifier.testTag("quest-checkin-area")) { model.showNearbyStep(NearbyStep.CONSENT) }
                }
                if (read.loading && page == null) item(key = "loading") {
                    LoadingLayout { phase ->
                        repeat(3) { index ->
                            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                LoadingBlock(Modifier.fillMaxWidth(.5f).height(15.dp), phase)
                                LoadingBlock(Modifier.fillMaxWidth(.89f).height(21.dp), phase)
                                LoadingBlock(Modifier.fillMaxWidth(.7f).height(21.dp), phase)
                                LoadingBlock(Modifier.fillMaxWidth(.44f).height(16.dp), phase)
                            }
                            if (index == 0) repeat(3) {
                                Row(Modifier.fillMaxWidth().height(68.dp), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    LoadingBlock(Modifier.size(40.dp), phase)
                                    LoadingLines(phase)
                                }
                            }
                        }
                    }
                }
                read.failure?.let { item(key = "error") { ErrorPanel(it, model::retryQuestCatalog) } }
                if (page != null) {
                    val entries = page.items
                    if (entries.isEmpty() && !read.loading && read.failure == null) {
                        item(key = "empty") {
                            if (checkIn) {
                                Text(s(Res.string.quest_checkin_empty))
                                TextButton({ model.questMode(null) }) { Text(s(Res.string.quest_catalog_all_kinds)) }
                            } else QuestCatalogEmpty(browse.filter.participationMode, model)
                        }
                    }
                    entries.firstOrNull()?.let { first ->
                        item(key = first.id) {
                            QuestAvailableCard(first, browse.known(first.card)) { model.open(TravelerRoute(Destination.QUEST, first.card.slug)) }
                        }
                    }
                    item("links") {
                        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            QuestShortcut(s(Res.string.quest_groups), "nav_profile", s(Res.string.quest_groups_hint)) {
                                model.open(TravelerRoute(Destination.QUEST_GROUPS))
                            }
                            QuestShortcut(s(Res.string.passport), "passport",
                                state.identity.passport?.let { s(Res.string.level, it.level, it.levelName) + " · " + s(Res.string.xp, it.xp) },
                                divided = true) { model.open(TravelerRoute(Destination.PASSPORT)) }
                            QuestShortcut(s(Res.string.journal_running), "profile_quest", s(Res.string.quest_mine_hint),
                                Modifier.testTag("quest-tab-taken"), divided = true) { model.questCollection(true) }
                        }
                    }
                    items(entries.drop(1), key = { it.id }) { entry ->
                        QuestAvailableCard(entry, browse.known(entry.card)) { model.open(TravelerRoute(Destination.QUEST, entry.card.slug)) }
                    }
                    if (state.identity.signedIn && (checkIn || browse.filter.participationMode == null)) item("nearby") {
                        TextButton({ model.showNearbyStep(NearbyStep.OPTIONS) },
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("quest-nearby")) {
                            Text(s(Res.string.quest_discover_more), fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            } else {
                val rows = browse.takenRows.value
                if (browse.takenRows.loading && rows == null) item(key = "loading") {
                    LoadingLayout { phase ->
                        LoadingBlock(Modifier.width(152.dp).height(24.dp), phase)
                        LoadingBlock(Modifier.padding(top = 8.dp).width(72.dp).height(16.dp), phase)
                        repeat(3) {
                            Row(Modifier.fillMaxWidth().height(81.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                LoadingBlock(Modifier.size(48.dp).clip(androidx.compose.foundation.shape.CircleShape), phase)
                                LoadingLines(phase)
                            }
                        }
                    }
                }
                browse.takenRows.failure?.let { item(key = "error") { ErrorPanel(it, model::refresh) } }
                if (rows != null && browse.takenRows.failure == null) {
                    if (rows.isEmpty() && !browse.takenRows.loading) item(key = "empty") {
                        val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(Modifier.heightIn(min = 28.dp), contentAlignment = Alignment.CenterStart) {
                                Text(s(Res.string.quest_mine_empty), style = MaterialTheme.typography.headlineSmall.copy(
                                    fontSize = 20.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold,
                                    letterSpacing = (-0.3).sp, lineHeightStyle = lines))
                            }
                            Text(s(Res.string.quest_mine_start), style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Normal,
                                letterSpacing = (-0.24).sp, lineHeightStyle = lines),
                                color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    if (rows.isNotEmpty()) item(key = "heading") {
                        Text(s(Res.string.quest_mine_active), Modifier.heightIn(min = 27.dp),
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp, lineHeight = 27.sp))
                        Text(s(Res.string.quest_mine_total, rows.size), Modifier.heightIn(min = 19.dp),
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(16.dp))
                    }
                    items(rows, key = { it.id }) { running ->
                        val progress = if (running.validProgress()) s(Res.string.home_activity_count, running.completed, running.total)
                            else s(Res.string.quest_progress_unavailable)
                        val paused = running.executionStatus == "suspended"
                        val subtitle = if (paused) progress + " · " + s(Res.string.home_paused) else progress
                        val divided = running.id != rows.first().id
                        if (divided) Spacer(Modifier.height(9.dp))
                        QuestShortcut(running.title, "profile_quest", subtitle,
                            Modifier.testTag("quest-taken-${running.id}"), divided = divided,
                            enabled = !state.busy) { model.continueQuest(running.id) }
                    }
                    if (rows.isNotEmpty() || !browse.takenRows.loading) item(key = "explore") {
                        if (rows.isNotEmpty()) Spacer(Modifier.height(10.dp))
                        FloopelButton(s(Res.string.journal_available), { model.questCollection(false) },
                            Modifier.fillMaxWidth().testTag("quest-tab-available"), secondary = rows.isNotEmpty(),
                            outlineColor = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}

@Composable
internal fun currentQuestCover(covers: List<QuestCoverVariant>): QuestCoverVariant? {
    if (covers.isEmpty()) return null
    var now by remember(covers) { mutableStateOf(Clock.System.now()) }
    val cover = covers.firstOrNull { it.availableAt(now) } ?: return null
    cover.expiresAt?.let { expires ->
        LaunchedEffect(covers, expires, now) {
            delay(expires - now)
            now = Clock.System.now()
        }
    }
    return cover
}

@Composable
internal fun QuestCover(covers: List<QuestCoverVariant>) {
    val cover = currentQuestCover(covers) ?: return
    Media(cover.url, Modifier.fillMaxWidth().aspectRatio(360f / 186f).clip(FloopelShape.card).testTag("quest-cover"),
        placeholderIcon = FloopelIcons.Image)
}

@Composable
internal fun QuestShortcut(title: String, icon: String, hint: String?, modifier: Modifier = Modifier,
    divided: Boolean = false, enabled: Boolean = true, emphasizeArrow: Boolean = false, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = open, enabled = enabled, modifier = modifier.fillMaxWidth()) {
        Box {
            if (divided) HorizontalDivider(color = colors.outlineVariant)
            Row(Modifier.fillMaxWidth().padding(top = if (divided) 16.dp else 8.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).background(colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                    JournalIcon(icon, 22.dp, colors.primary)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.8.sp,
                        fontWeight = FontWeight.SemiBold, lineHeight = 22.3.sp, letterSpacing = (-0.2).sp))
                    hint?.let { Text(it, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp,
                        fontWeight = FontWeight.Normal, lineHeight = 20.3.sp), color = colors.onSurfaceVariant) }
                }
                JournalIcon("settings_arrow", 20.dp, if (emphasizeArrow) colors.primary else colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun QuestAvailableCard(entry: QuestCatalogItem, activity: KnownQuestActivities?, open: () -> Unit) {
    val checkIn = entry.hasGps ?: (activity?.gps == true)
    val card = entry.card
    val cover = currentQuestCover(card.covers)
    val colors = MaterialTheme.colorScheme
    val title = MaterialTheme.typography.titleMedium.copy(
        fontSize = if (cover == null) 18.sp else 20.sp, lineHeight = if (cover == null) 23.4.sp else 22.sp,
        fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp,
        lineHeightStyle = if (cover == null) LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None) else null)
    val overline = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp,
        letterSpacing = 0.sp, lineHeight = 16.8.sp)
    val body = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.3.sp,
        fontWeight = FontWeight.Normal, letterSpacing = 0.sp)
    Surface(onClick = open, modifier = Modifier.fillMaxWidth().testTag("quest-available-${card.id}")) {
        Box {
            Column(Modifier.fillMaxWidth().heightIn(min = when {
                cover == null -> 90.5.dp
                checkIn -> 246.dp
                else -> 269.dp
            }).padding(top = if (cover == null) 9.dp else 0.dp, bottom = if (cover == null) 6.dp else 9.dp),
                verticalArrangement = Arrangement.spacedBy(if (cover == null) 5.dp else if (checkIn) 6.dp else 4.dp)) {
                if (cover != null) {
                    Box(Modifier.padding(bottom = if (checkIn) 5.dp else 8.dp)) {
                        Media(cover.url, Modifier.fillMaxWidth().height(174.dp).clip(RoundedCornerShape(18.dp))
                            .testTag("quest-cover"), placeholderIcon = FloopelIcons.Image)
                        if (checkIn) Surface(Modifier.padding(12.dp), color = Color.White, contentColor = FloopelBrand.travelerStartup, shape = CircleShape) {
                            Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                JournalIcon("area_target", 16.dp)
                                Text(s(Res.string.quest_checkin_label), style = overline.copy(fontSize = 13.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold))
                            }
                        }
                    }
                }
                val location = card.locations.joinToString(" · ") { it.name }.takeIf(String::isNotBlank)
                val caption = listOfNotNull(location?.uppercase(), if (checkIn) s(Res.string.quest_checkin_label)
                    else card.xp?.let { s(Res.string.xp, it) }).joinToString(" / ")
                if (caption.isNotBlank() && !(checkIn && cover != null)) {
                    Text(if (checkIn) caption else caption.uppercase(), Modifier.heightIn(min = 17.dp), style = overline, color = colors.primary)
                }
                Text(card.title, Modifier.padding(bottom = if (cover != null && !checkIn) 4.dp else 0.dp).heightIn(min = 22.dp), style = title)
                val activities = when {
                    !checkIn && activity?.questionsOnly == true && card.activityCount == 1 -> s(Res.string.quest_question_single)
                    !checkIn && activity?.questionsOnly == true -> s(Res.string.quest_question_many, card.activityCount)
                    card.activityCount == 1 -> s(Res.string.group_one_activity)
                    else -> s(Res.string.location_activity_count, card.activityCount)
                }
                val description = listOfNotNull(
                    location.takeIf { checkIn && cover != null },
                    activities,
                    card.badgeName?.takeIf(String::isNotBlank)?.let { s(Res.string.quest_catalog_badge, it) },
                    if (card.mode == "group") s(Res.string.quest_group_eligible) else null,
                    if (entry.isTaken == true) s(Res.string.quest_catalog_taken) else null,
                    if (entry.availability != "active") questAvailability(entry.availability) else null
                ).joinToString(" · ")
                if (description.isNotBlank()) Text(description, Modifier.heightIn(min = 20.dp),
                    style = body, color = colors.onSurfaceVariant)
            }
            if (cover == null) HorizontalDivider(Modifier.align(Alignment.BottomCenter), color = colors.outlineVariant)
        }
    }
}

@Composable
internal fun QuestModeLabel(mode: String) = Text(s(if (mode == "group") Res.string.quest_mode_group_upper else Res.string.quest_mode_personal_upper),
    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
internal fun QuestProgressLabel(running: QuestRunning) {
    if (running.validProgress()) FloopelLabeledProgressIndicator(running.completed.toFloat() / running.total,
        s(Res.string.quest_progress_count, running.completed, running.total), Modifier.fillMaxWidth().heightIn(min = 32.dp).testTag("quest-owner-progress"))
    else Body(s(Res.string.quest_progress_unavailable))
}

@Composable
private fun QuestCatalogEmpty(mode: String?, model: TravelerViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Text(s(when (mode) { "group" -> Res.string.quest_catalog_group_empty; "personal" -> Res.string.quest_catalog_personal_empty; else -> Res.string.quest_catalog_empty }), style = MaterialTheme.typography.headlineMedium)
        if (mode != null) Body(s(Res.string.quest_catalog_empty_body))
        if (mode != null) FloopelButton(s(Res.string.quest_catalog_all_kinds), { model.questMode(null) }, Modifier.fillMaxWidth())
    }
}

@Composable
internal fun questAvailability(value: String): String = s(when (value) {
    "active" -> Res.string.quest_status_active; "upcoming" -> Res.string.quest_status_upcoming; "ended" -> Res.string.quest_status_ended
    else -> Res.string.quest_status_unavailable
})

/** Figma 2280:71340. The retained draft changes the applied catalog only after Apply. */
@Composable
internal fun QuestFilterScreen(state: TravelerState, model: TravelerViewModel) {
    val draft = state.questBrowse.draft ?: QuestFilterDraft()
    Column(Modifier.fillMaxSize()) {
        QuestToolbar(s(Res.string.quest_filter_title), model::back, showBackSurface = false)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Surface(model::openQuestLocationPicker, Modifier.fillMaxWidth().testTag("quest-filter-location"),
                shape = FloopelShape.publicationCover, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Column(Modifier.heightIn(min = 72.dp).padding(horizontal = 14.dp, vertical = 13.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(s(Res.string.quest_filter_location), style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
                    Text(draft.location?.name?.takeIf(String::isNotBlank) ?: s(Res.string.quest_filter_choose_location))
                }
            }
            QuestXpInput(s(Res.string.journal_minimum), draft.minimum, { model.questXpDraft(minimum = it) }, "quest-filter-min")
            QuestXpInput(s(Res.string.journal_maximum), draft.maximum, { model.questXpDraft(maximum = it) }, "quest-filter-max")
            // Count the button's 4 dp visual insets in the spaces between surfaces.
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (state.questBrowse.filter.participationMode != "group") FloopelSwitchRow(s(Res.string.quest_catalog_personal),
                    draft.personal, !state.busy, compact = true, onChange = model::personalQuestDraft)
                if (!draft.valid) Text(s(Res.string.quest_filter_invalid), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FloopelButton(s(Res.string.journal_quest_show), model::applyQuestFilter,
                        Modifier.fillMaxWidth().testTag("quest-filter-apply"), enabled = draft.valid && !state.busy)
                    FloopelButton(s(Res.string.quest_filter_reset), model::resetQuestFilterDraft, Modifier.fillMaxWidth(),
                        secondary = true, outlineColor = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
    if (state.questBrowse.pickerOpen) TravelerSheet(s(Res.string.quest_filter_choose_location), model::closeQuestLocationPicker) {
        Column(Modifier.heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FloopelSearchField(state.questBrowse.pickerQuery, model::questLocationQuery, s(Res.string.quest_filter_search_location), Modifier.fillMaxWidth())
            ReadContent(state.questBrowse.pickerRows, model::loadQuestPickerLocations, loading = { LoadingTextRows() }) { rows ->
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    items(rows, key = { it.id }) { location -> ActionRow(location.title, location.ancestors.joinToString(" \u00B7 ") { it.name }, afterSheetHide { model.selectQuestFilterLocation(location) }) }
                    if (rows.isEmpty()) item { EmptyContent() }
                }
            }
        }
        TextButton(afterSheetHide { model.selectQuestFilterLocation(null) }) { Text(s(Res.string.quest_filter_remove_location)) }
    }
}

@Composable
private fun QuestXpInput(label: String, value: String, change: (String) -> Unit, tag: String) {
    BasicTextField(value, change, Modifier.fillMaxWidth().testTag(tag).semantics { contentDescription = label },
        singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) { field ->
        Surface(shape = FloopelShape.publicationCover, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
            Column(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                Text(label, style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
                field()
            }
        }
    }
}
