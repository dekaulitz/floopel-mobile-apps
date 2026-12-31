package com.floopel.feature.traveler.presentation.itinerary

import com.floopel.core.designsystem.component.FloopelNavigationIconButton
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.floopel.feature.traveler.presentation.account.reasonText
import com.floopel.feature.traveler.presentation.account.statusText
import com.floopel.feature.traveler.presentation.trip.*
import com.floopel.core.designsystem.icons.FloopelIcons
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import com.floopel.feature.traveler.presentation.home.JournalIcon
import androidx.compose.ui.platform.testTag
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

@Composable
internal fun ItineraryList(state: TravelerState, model: TravelerViewModel) {
    if (state.route.destination == Destination.PICK_PLAN) { SpotPlanPicker(state, model); return }
    val read = state.itineraries
    val plans = read.value.orEmpty()
    val grouped = remember(plans) {
        plans.groupBy { plan ->
            when {
                !plan.isOwner -> Res.string.journal_shared
                plan.visibility == "public" -> Res.string.published
                plan.visibility == "private" -> Res.string.trip_kind_private
                plan.visibility == "unlisted" -> Res.string.private_link
                else -> Res.string.travel_mine
            }
        }
    }
    LazyColumn(Modifier.fillMaxSize().testTag("itinerary-list"), contentPadding = PaddingValues(FloopelSpace.gutter, 16.dp, FloopelSpace.gutter, 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (!read.loading && read.failure == null && read.value != null && plans.isEmpty()) {
            item { Text(s(Res.string.journal_begin), style = MaterialTheme.typography.titleLarge) }
            item { Body(s(Res.string.journal_begin_body)) }
        }
        item {
            FloopelButton(s(Res.string.new_itinerary), { model.open(TravelerRoute(Destination.ITINERARY_FORM)) },
                Modifier.fillMaxWidth().testTag("owned-plan-create"), inset = false)
        }
        state.pendingStop.value?.let { pending ->
            item { InfoCard(s(Res.string.pending_stop_body, pending.day)) }
            item { FloopelButton(s(Res.string.resume_action), { model.addSpot(pending.itineraryId, pending.spotId, pending.day, pending.arriveTime, pending.note) }, enabled = !state.busy) }
        }
        if (read.loading && read.value == null) item {
            LoadingLayout { phase ->
                Column(Modifier.height(53.dp), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
                    LoadingBlock(Modifier.width(83.dp).height(18.dp), phase)
                    LoadingBlock(Modifier.width(64.dp).height(12.dp), phase)
                }
                Spacer(Modifier.height(14.dp))
                LoadingListItems(phase, 3)
            }
        }
        read.failure?.let { item { ErrorPanel(it, model::refresh) } }
        listOf(Res.string.trip_kind_private, Res.string.published, Res.string.private_link, Res.string.travel_mine, Res.string.journal_shared).forEach { label ->
            val group = grouped[label].orEmpty()
            if (group.isNotEmpty()) item {
                Column(Modifier.heightIn(min = 53.dp), verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                    Text(s(label), Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold,
                            fontSize = 20.sp, lineHeight = 24.sp, lineHeightStyle = itineraryLines))
                    Text(s(Res.string.journal_itineraries, group.size), style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 14.sp, lineHeight = 19.sp, lineHeightStyle = itineraryLines),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(group, key = { it.id }) { plan ->
                Surface(onClick = {
                    model.open(TravelerRoute(Destination.ITINERARY, plan.id))
                },
                    modifier = Modifier.fillMaxWidth().testTag("owned-plan-${plan.id}"), color = MaterialTheme.colorScheme.surface) {
                    Row(Modifier.fillMaxWidth().testTag("owned-plan-action-${plan.id}"),
                        horizontalArrangement = Arrangement.spacedBy(FloopelSpace.medium),
                        verticalAlignment = Alignment.CenterVertically) {
                        Media(plan.coverUrl ?: plan.previewUrls.firstOrNull(), Modifier.size(82.dp, 76.dp).clip(FloopelShape.media))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(plan.title, style = FloopelCatalogTypography.toolbar.copy(letterSpacing = (-0.255).sp))
                            val areas = plan.locations.map { it.name }.filter(String::isNotBlank).distinct()
                            Body(if (plan.visibility == "public" && areas.isNotEmpty()) {
                                s(Res.string.journal_places, plan.stops) + " · " + areas.joinToString(" & ")
                            } else itinerarySummary(plan.days, plan.stops, places = true))
                        }
                    }
                }
            }
        }
        if (plans.isEmpty() && !read.loading && read.failure == null) item { ActionRow(s(Res.string.itinerary_find_inspiration), onClick = {
            model.open(TravelerRoute(Destination.COMMUNITY)); model.communityTab(2)
        }) }
    }
}

@Composable
private fun CreatedItinerary(state: TravelerState, model: TravelerViewModel) {
    Column(Modifier.fillMaxSize()) {
        JournalToolbar(s(Res.string.itinerary_yours), model::back)
        if (state.route.extra == "copy-ready") {
            ActionFeedback(s(Res.string.copy_ready), s(Res.string.copy_ready_hint), caution = false) {
                FloopelButton(s(Res.string.copy_schedule), model::openCreatedCopy,
                    Modifier.fillMaxWidth().testTag("copy-schedule"), inset = false)
                FloopelButton(s(Res.string.itinerary_yours), model::reviewCreatedCopy,
                    Modifier.fillMaxWidth().testTag("copy-review"), secondary = true, inset = false)
            }
        } else {
            val plans: @Composable () -> Unit = {
                FloopelButton(s(Res.string.copy_plans), { model.open(TravelerRoute(Destination.ITINERARIES)) },
                    Modifier.fillMaxWidth(), secondary = true, inset = false)
            }
            val read = state.itinerary
            val plan = read.value?.itinerary?.takeIf { it.id == state.route.id && it.isOwner }
            if (plan != null && read.failure == null) {
                val meta = itinerarySummary(plan.days, plan.stops)
                val privateCopy = plan.visibility == "private"
                StatusSummary(s(if (privateCopy) Res.string.copy_personal else Res.string.copy_ready), plan.title,
                    if (privateCopy) s(Res.string.copy_owner_only, meta) else meta) {
                    FloopelButton(s(Res.string.copy_open), model::openCreatedCopy,
                        Modifier.fillMaxWidth().testTag("copy-open"), inset = false, enabled = !state.busy && !read.loading)
                    plans()
                }
            } else {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = FloopelSpace.gutter, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    read.failure?.let { ErrorPanel(it, model::refresh) }
                    if (read.loading && read.value == null) LoadingRows()
                    plans()
                }
            }
        }
    }
}

@Composable
private fun DuplicateDaySheet(day: Int, dismiss: () -> Unit, confirm: () -> Unit) {
    TravelSheet(s(Res.string.travel_day_duplicate), dismiss) {
        Body(s(Res.string.travel_day_duplicate_confirm, day))
        FloopelButton(s(Res.string.travel_day_duplicate), confirm,
            Modifier.fillMaxWidth().testTag("duplicate-day-confirm"))
        FloopelButton(s(Res.string.cancel), dismiss, Modifier.fillMaxWidth().testTag("duplicate-day-cancel"), secondary = true)
    }
}

@Composable
private fun AddedVisitSummary(state: TravelerState, model: TravelerViewModel, plan: OwnedItinerary, visit: OwnedStop) {
    var removing by remember(plan.id, visit.id) { mutableStateOf(false) }
    val enabled = !state.busy && !state.itineraryMutationRecovery.required && !state.unknownOutcome
    val name = state.profile.value?.firstName?.takeIf(String::isNotBlank)
    val title = state.stopCards[visit.spotId]?.takeIf { it.id == visit.spotId }?.title ?: visit.label
    Column(Modifier.fillMaxSize().testTag("added-visit")) {
        JournalToolbar(plan.title, model::back)
        StatusSummary(s(Res.string.day, visit.day) + " · " + s(Res.string.journal_places, plan.stops),
            listOfNotNull(visitClockLabel(visit.arriveTime).takeIf(String::isNotBlank), title).joinToString(" · "),
            name?.let { s(Res.string.journal_private_owner, it) } ?: s(Res.string.private_plan)) {
            FloopelButton(s(Res.string.journal_edit_place), {
                model.open(TravelerRoute(Destination.STOP_FORM, plan.id, visit.id))
            }, Modifier.fillMaxWidth().testTag("added-visit-edit"), enabled = enabled, inset = false)
            FloopelButton(s(Res.string.journal_remove_last_place), { removing = true },
                Modifier.fillMaxWidth().testTag("added-visit-remove"), enabled = enabled, secondary = true, inset = false)
            FloopelButton(s(Res.string.journal_add_place), {
                if (plan.isFirstVisit && visit.day == 1) {
                    model.open(TravelerRoute(Destination.ITINERARY, plan.id, extra = "first-visit"))
                } else model.open(TravelerRoute(Destination.ADD_SPOT, plan.id, CatalogKind.SPOT.name, visit.day))
            }, Modifier.fillMaxWidth().testTag("added-visit-more"), enabled = enabled, secondary = true, inset = false)
        }
    }
    if (removing) ConfirmationSheet({ removing = false }, title = { Text(s(Res.string.remove_spot)) },
        text = { Text(title) }, confirmButton = {
            TextButton(afterSheetHide { removing = false; model.removeStop(visit.id) }, enabled = enabled) { Text(s(Res.string.confirm)) }
        }, dismissButton = { TextButton(afterSheetHide { removing = false }) { Text(s(Res.string.cancel)) } })
}

@Composable
internal fun ItineraryScreen(state: TravelerState, model: TravelerViewModel, backHandler: @Composable (Boolean, () -> Unit) -> Unit) {
    val detail = state.itinerary.value
    if (detail != null && detail.itinerary.id == state.route.id && detail.itinerary.isOwner &&
        detail.stopsLoaded && state.itinerary.failure == null && !state.itineraryMutationRecovery.required &&
        !state.unknownOutcome) {
        if (state.route.extra == "last-visit-removed" && detail.stops.isEmpty() && detail.itinerary.days <= 1 &&
            !state.itinerary.loading) {
            Column(Modifier.fillMaxSize()) {
                JournalToolbar(s(Res.string.day, 1), model::back, !state.busy)
                StatusSummary(s(Res.string.profile_no_places), s(Res.string.journal_empty_visit_day)) {
                    FloopelButton(s(Res.string.journal_add_place), {
                        model.open(TravelerRoute(Destination.ADD_SPOT, detail.itinerary.id, CatalogKind.SPOT.name, 1))
                    }, Modifier.fillMaxWidth().testTag("travel-add-spot"), enabled = !state.busy, inset = false)
                    FloopelButton(s(Res.string.itinerary_yours), model::back,
                        Modifier.fillMaxWidth(), enabled = !state.busy, secondary = true, inset = false)
                }
            }
            return
        }
        if (detail.itinerary.visibility == "private" && !detail.itinerary.isCurated &&
            !state.itinerary.loading && detail.stops.size == detail.itinerary.stops) {
            val single = detail.stops.singleOrNull()
            if (state.route.extra == "first-visit" && detail.itinerary.isFirstVisit && single?.day == 1) {
                FirstVisitScreen(state, model, detail, single)
                return
            }
            val origin = state.route.copiedFrom
            if (state.route.extra == "copy-private" && origin != null) {
                PrivateCopyScreen(state, model, detail, origin)
                return
            }
        }
        val copy = state.route.dayCopy
        if (copy != null && copy.matches(detail)) {
            DayCopyScreen(state, model, detail, copy)
            return
        }
    }
    val added = detail?.stops?.singleOrNull()
    if (state.route.addedVisitId != null && detail != null && added != null && added.id == state.route.addedVisitId &&
        detail.itinerary.id == state.route.id && detail.itinerary.isOwner && detail.itinerary.visibility == "private" &&
        detail.itinerary.stops == 1 && detail.stopsLoaded && !state.itinerary.loading && state.itinerary.failure == null) {
        AddedVisitSummary(state, model, detail.itinerary, added)
        return
    }
    if (state.route.extra == "copy-ready" || state.route.extra == "copy-summary") {
        CreatedItinerary(state, model)
        return
    }
    val scroll = rememberScrollState()
    var selected by rememberSaveable(state.identity.generation, state.route.id) {
        mutableIntStateOf((state.feedback?.takeIf { it.itineraryId == state.route.id }?.day ?: state.route.day) - 1)
    }
    var ordering by remember(state.identity.generation, detail, state.route.extra) {
        mutableStateOf(state.route.extra == "order-from-picker")
    }
    var removeId by remember(state.identity.generation, detail) { mutableStateOf<String?>(null) }
    val savedOrder = state.route.savedVisitOrder
    if (!ordering && !savedOrder.isNullOrEmpty() && detail != null && detail.itinerary.id == state.route.id &&
        detail.itinerary.isOwner && detail.stopsLoaded && state.itinerary.failure == null &&
        !state.itineraryMutationRecovery.required && !state.unknownOutcome) {
        val day = state.route.day
        val visits = detail.stops.filter { it.day == day }.sortedBy { it.position }
        if (visits.map { it.id } == savedOrder) {
            val ready = !state.busy && !state.itinerary.loading
            val close = { model.tab(Destination.PROFILE) }
            backHandler(true, close)
            Column(Modifier.fillMaxSize().testTag("order-saved")) {
                JournalToolbar(s(Res.string.visit_order_saved), close, enabled = !state.busy)
                val rows = visits.mapIndexed { index, visit ->
                    val name = state.stopCards[visit.spotId]?.title?.takeIf(String::isNotBlank) ?: visit.label
                    listOfNotNull((index + 1).toString().padStart(2, '0'), name.takeIf(String::isNotBlank),
                        visit.arriveTime.takeIf(String::isNotBlank)?.replace(':', '.')).joinToString(" · ")
                }
                StatusSummary(s(Res.string.day, day) + " · " + s(Res.string.journal_places, visits.size),
                    s(Res.string.visit_order_hint), rows.joinToString("\n")) {
                    FloopelButton(s(Res.string.visit_order_again), {
                        selected = day - 1
                        ordering = true
                        model.inspectSavedOrder()
                    }, Modifier.fillMaxWidth().testTag("order-again"), enabled = ready, inset = false)
                    FloopelButton(s(Res.string.visit_order_inspect), model::inspectSavedOrder,
                        Modifier.fillMaxWidth().testTag("order-inspect"), enabled = ready, secondary = true, inset = false)
                }
            }
            return
        }
    }
    if (ordering && detail != null && detail.itinerary.id == state.route.id && detail.itinerary.isOwner &&
        detail.stopsLoaded && !state.busy && !state.itinerary.loading && state.itinerary.failure == null &&
        !state.itineraryMutationRecovery.required && !state.unknownOutcome) {
        val visit = detail.stops.singleOrNull { it.id == removeId }
        val close = { if (visit == null) ordering = false else removeId = null }
        backHandler(true, close)
        if (visit == null) {
            val plan = remember(detail) { detail.schedule() }
            var copying by remember(state.identity.generation, detail) { mutableStateOf<Int?>(null) }
            OrderSheet(plan, selected.coerceIn(plan.days.indices), state.stopCards, "", close,
                duplicateDay = { copying = it + 1 },
                removeVisit = { removeId = it.id }, backHandler = backHandler,
                editArrival = { visitToEdit ->
                    // Editing starts from the saved stop. Only the explicit save action submits a new order.
                    if (detail.stops.singleOrNull { it.id == visitToEdit.id } != null) {
                        ordering = false
                        model.open(TravelerRoute(Destination.STOP_FORM, state.route.id, visitToEdit.id))
                    }
                }) { revised, focus ->
                ordering = false
                selected = focus
                if (revised != plan) model.editItineraryDays(detail, revised, reorderedDay = focus + 1)
            }
            copying?.let { day ->
                DuplicateDaySheet(day, { copying = null }) {
                    copying = null
                    ordering = false
                    selected = day - 1
                    model.duplicateItineraryDay(day)
                }
            }
        } else {
            VisitRemoval(visit, detail, state.stopCards, close, {
                removeId = null
                ordering = false
                model.open(TravelerRoute(Destination.STOP_FORM, state.route.id, visit.id))
            }) {
                removeId = null
                ordering = false
                model.removeStop(visit.id)
            }
        }
        return
    }
    // Visibility describes distribution. The same owner editor is used before and after publication.
    val dayCards = detail?.itinerary?.let {
        it.isOwner && it.id == state.route.id && !it.isCurated
    } == true
    BoxWithConstraints(Modifier.fillMaxSize().then(if (dayCards) Modifier.verticalScroll(scroll) else Modifier)) {
        val narrow = maxWidth <= 365.dp
        Column(if (dayCards) Modifier.fillMaxWidth() else Modifier.fillMaxSize().verticalScroll(scroll)) {
            if (state.itinerary.failure != null) Spacer(Modifier.height(76.dp))
            ReadContent(state.itinerary, model::refresh, errorModifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 14.dp),
                loading = { EditorLoading(narrow) }) { detail ->
                val itinerary = detail.itinerary
                if (itinerary.id != state.route.id) return@ReadContent
                val plan = remember(detail) { detail.schedule() }
                val owner = itinerary.isOwner
                val editable = owner && detail.stopsLoaded && !state.busy && !state.itinerary.loading &&
                    state.itinerary.failure == null && !state.itineraryMutationRecovery.required && !state.unknownOutcome
                var duplicate by rememberSaveable(itinerary.id) { mutableStateOf(false) }
                val day = selected.coerceIn(plan.days.indices)
                val free = s(Res.string.travel_free)
                val cover = itinerary.coverUrl?.takeIf(String::isNotBlank)
                    ?: itinerary.previewUrls.firstOrNull(String::isNotBlank)
                    ?: (if (dayCards) detail.spotCoverUrls[plan.first?.spotId]?.takeIf(String::isNotBlank) else null)
                    ?: state.stopCards[plan.first?.spotId]?.coverUrl?.takeIf(String::isNotBlank)
                val coverlessEditor = dayCards && cover == null
                val cardLayout = if (narrow) DraftDayCards.COMPACT else DraftDayCards.REGULAR
                val gutter = if (dayCards) cardLayout.gutter else 20.dp
                val coverHeight = when {
                    coverlessEditor -> 184.dp
                    cover == null -> 168.dp
                    !dayCards -> 264.dp
                    narrow -> 242.dp
                    else -> 292.dp
                }
                Box(Modifier.fillMaxWidth().heightIn(min = coverHeight)) {
                    if (cover != null) Media(cover, Modifier.matchParentSize().testTag("itinerary-cover"))
                    val background = if (cover != null) Modifier.background(Brush.verticalGradient(
                        listOf(Color(0x5C171542), Color(0x87181637), Color(0xF011132F)))) else Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow)
                    Box(Modifier.matchParentSize().then(background))
                    val color = if (cover != null) Color.White else MaterialTheme.colorScheme.onSurface
                    // Reserve the top row for the independent back and owner edit controls.
                    val bottomInset = when {
                        coverlessEditor -> 22.dp
                        dayCards -> 24.dp
                        else -> 35.dp
                    }
                    Column(Modifier.align(Alignment.BottomStart).padding(start = gutter, end = gutter,
                        top = if (coverlessEditor) 76.dp else 86.dp, bottom = bottomInset),
                        verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (dayCards) {
                            val visibilityLabel = when (itinerary.visibility) {
                                "private" -> Res.string.journal_plan_draft
                                "public" -> Res.string.published
                                "unlisted" -> Res.string.private_link
                                else -> null
                            }
                            if (visibilityLabel != null) Text(s(visibilityLabel), Modifier.testTag("itinerary-visibility"),
                                color = color, fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelMedium.copy(lineHeightStyle = itineraryLines))
                            Text(itinerary.title, Modifier.testTag("itinerary-title"), color = color, fontWeight = FontWeight.Bold,
                                fontSize = 24.sp, lineHeight = 28.sp, letterSpacing = (-.79).sp,
                                style = MaterialTheme.typography.headlineMedium.copy(lineHeightStyle = itineraryLines))
                            val placeCount = if (detail.stopsLoaded) detail.stops.size else itinerary.stops
                            Text(itinerarySummary(plan.days.size, placeCount, places = true), Modifier.testTag("itinerary-summary"),
                                color = color, fontSize = 15.sp, lineHeight = if (coverlessEditor) 19.sp else 20.sp,
                                style = MaterialTheme.typography.bodyMedium.copy(lineHeightStyle = itineraryLines))
                        } else {
                            if (itinerary.visibility in setOf("private", "public"))
                                Text(s(if (itinerary.visibility == "public") Res.string.published else Res.string.journal_plan_draft),
                                    color = if (cover == null) color else Color(0xFFEEF0FF),
                                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp,
                                        letterSpacing = 0.72.sp, fontWeight = FontWeight.Bold, lineHeightStyle = itineraryLines))
                            Text(itinerary.title, Modifier.testTag("itinerary-title"), color = color,
                                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 24.sp, lineHeight = 28.sp,
                                    letterSpacing = (-.79).sp, fontWeight = FontWeight.Bold, lineHeightStyle = itineraryLines))
                            val current = plan.days[day]
                            Text(listOfNotNull(s(Res.string.day, day + 1), current.title.takeIf(String::isNotBlank),
                                s(Res.string.journal_places, current.visits.size)).joinToString("  ·  "),
                                color = color, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp,
                                    lineHeight = 20.sp, letterSpacing = (-.15).sp, lineHeightStyle = itineraryLines, fontWeight = FontWeight.SemiBold))
                        }
                    }
                    if (dayCards) {
                        val label = s(Res.string.edit_info)
                        val openEditor = { model.open(TravelerRoute(Destination.ITINERARY_FORM, itinerary.id)) }
                        Box(Modifier.matchParentSize().testTag("itinerary-edit-info")
                            .semantics { contentDescription = label }
                            .clickable(enabled = editable, role = Role.Button,
                                onClickLabel = s(Res.string.plan_open_editor), onClick = openEditor))
                        Surface(
                            onClick = openEditor, enabled = editable, shape = FloopelShape.pill,
                            color = Color.White, contentColor = Color(0xFF3730A3),
                            modifier = Modifier.align(Alignment.TopEnd).padding(top = 15.dp, end = 20.dp)
                                .testTag("itinerary-edit-button").semantics { role = Role.Button },
                        ) {
                            Row(Modifier.sizeIn(minWidth = 84.dp, minHeight = 48.dp).padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                                JournalIcon("plan_edit", 18.dp)
                                Text(s(Res.string.plan_edit_button), fontSize = 14.sp, lineHeight = 20.sp,
                                    fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                Column(Modifier.fillMaxWidth().padding(start = gutter, top = if (dayCards) 10.dp else 14.dp, end = gutter, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (state.writeFailureJournal == MutationJournal.ITINERARY && state.writeFailure != null)
                        InfoCard(s(Res.string.travel_edits_incomplete))
                    val addSpot = {
                        model.open(TravelerRoute(Destination.ADD_SPOT, itinerary.id, CatalogKind.SPOT.name, day + 1))
                    }
                    val emptyDay = plan.days[day].visits.isEmpty()
                    TravelDays(plan, day, state.stopCards, if (owner) editable else !state.busy,
                        select = { index ->
                            if (dayCards && index == day) {
                                if (editable) model.editDayTitle(day + 1)
                            } else selected = index
                        },
                        dayActionLabel = if (dayCards) s(Res.string.day_title) else null,
                        coverlessEditor = coverlessEditor,
                        change = { revised, focus ->
                            if (editable) {
                                selected = focus
                                model.editItineraryDays(detail, revised)
                            }
                        },
                        addDay = if (!owner) null else ({
                            selected = plan.days.size
                            model.editItineraryDays(detail, plan.copy(days = plan.days + VisitDay(free)))
                        }),
                        addSpot = addSpot.takeIf { owner && (emptyDay || dayCards) },
                        draftCards = cardLayout.takeIf { dayCards },
                        editStop = { stop ->
                            if (editable) model.open(TravelerRoute(Destination.STOP_FORM, itinerary.id, stop.id))
                            else if (!owner) model.openEntry(stopPreview(stop, state.stopCards[stop.spotId], stop.label))
                        },
                        duplicate = if (!owner) null else ({ duplicate = true }),
                        manageVisits = if (!owner) null else ({ ordering = true }))
                    if (duplicate && editable) DuplicateDaySheet(day + 1, { duplicate = false }) {
                        duplicate = false
                        model.duplicateItineraryDay(day + 1)
                    }
                    if (owner) {
                        val hasStops = editable && detail.stops.isNotEmpty()
                        if (detail.stops.isEmpty()) InfoCard(s(Res.string.itinerary_empty_body))
                        val review = { model.open(TravelerRoute(Destination.PUBLICATION, itinerary.id)) }
                        val privateTrip = { model.open(TravelerRoute(Destination.TRIP_FORM, itinerary.id)) }
                        val publicTrip = { model.open(TravelerRoute(Destination.TRIP_FORM, itinerary.id, "public")) }
                        val privateTarget = Modifier.fillMaxWidth().testTag("itinerary-create-private")
                        val publicTarget = Modifier.fillMaxWidth().testTag("itinerary-create-public")
                        if (dayCards) {
                            val reviewLabel = if (itinerary.visibility == "public") Res.string.manage_publication else Res.string.review_publication
                            FloopelCompactButton(s(reviewLabel), review, enabled = hasStops)
                            FloopelCompactButton(s(Res.string.travel_private), privateTrip, privateTarget, hasStops, secondary = true)
                            FloopelCompactButton(s(Res.string.travel_public), publicTrip, publicTarget, hasStops, secondary = true)
                        } else {
                            FloopelButton(s(Res.string.review_publication), review,
                                Modifier.fillMaxWidth(), enabled = hasStops, inset = false)
                            FloopelButton(s(Res.string.journal_make_private), privateTrip,
                                privateTarget, secondary = true, enabled = hasStops, inset = false)
                        }
                        JournalLink(s(Res.string.journal_sharing), "send", linkSubtitle(state, itinerary.id), compact = true) {
                            model.open(TravelerRoute(Destination.SHARE, itinerary.id))
                        }
                        if (!dayCards) {
                            FloopelButton(s(Res.string.travel_public), publicTrip,
                                publicTarget, secondary = true, enabled = hasStops, inset = false)
                            if (!emptyDay) AddVisitButton(day, addSpot, editable, secondary = true)
                            PlanAction(s(Res.string.day_title), editable) { model.editDayTitle(day + 1) }
                            ActionRow(s(Res.string.edit_info), onClick = { model.open(TravelerRoute(Destination.ITINERARY_FORM, itinerary.id)) })
                        }
                    }
                    if (!dayCards && itinerary.description.isNotBlank()) Body(itinerary.description)
                    state.dayTitleDraft?.takeIf { it.itineraryId == itinerary.id && itinerary.isOwner }?.let { draft ->
                        val retryAt = state.writeFailure?.retryAtMillis ?: 0
                        var retryAllowed by remember(retryAt) { mutableStateOf(retryAt <= kotlin.time.Clock.System.now().toEpochMilliseconds()) }
                        LaunchedEffect(retryAt) {
                            val remaining = (retryAt - kotlin.time.Clock.System.now().toEpochMilliseconds()).coerceAtLeast(0)
                            if (remaining > 0) kotlinx.coroutines.delay(remaining)
                            retryAllowed = true
                        }
                        ConfirmationSheet(model::cancelDayTitle, modifier = Modifier.testTag("day-title-editor"), title = { Text(s(Res.string.day_title)) }, text = {
                            Column(Modifier.verticalScroll(rememberScrollState())) {
                                FloopelFormTextField(draft.value, model::dayTitleValue, Modifier.fillMaxWidth().testTag("day-title-input"),
                                    enabled = !state.busy, label = { Text(s(Res.string.day, draft.day)) }, singleLine = true)
                                if (state.unknownOutcome) InfoCard(s(Res.string.unknown_outcome))
                                state.writeFailure?.let { ErrorPanel(it, retry = null) }
                            }
                        }, confirmButton = { TextButton(model::saveDayTitle, Modifier.testTag("day-title-save"), enabled = !state.busy && retryAllowed) { Text(s(Res.string.save)) } },
                            dismissButton = { TextButton(afterSheetHide(model::cancelDayTitle), Modifier.testTag("day-title-cancel"), enabled = !state.busy) { Text(s(Res.string.cancel)) } })
                    }
                }
            }
        }
        FloopelNavigationIconButton(model::back, Modifier.padding(horizontal = if (dayCards && !narrow) 20.dp else 15.dp,
            vertical = if (dayCards) 15.dp else 14.dp).size(48.dp)
            .testTag("itinerary-back"), enabled = !state.busy, shape = FloopelShape.pill,
            color = if (dayCards) Color.White else MaterialTheme.colorScheme.surface,
            contentColor = if (dayCards) Color(0xFF3730A3) else MaterialTheme.colorScheme.primary) {
            Box(contentAlignment = Alignment.Center) { Icon(FloopelIcons.ArrowBack, s(Res.string.back)) }
        }
    }
}

@Composable
internal fun ItineraryForm(state: TravelerState, model: TravelerViewModel, selectPhoto: TravelerImageSelection? = null) {
    if (state.route.id.isBlank() && state.route.extra.isNotBlank()) { CreatePlanWithSpot(state, model); return }
    val initial = state.itinerary.value?.itinerary
    val pending = state.itineraryDraft.value
    if (state.route.id.isNotBlank() && initial == null) {
        TravelerFormLayout(footer = {
            if (state.itinerary.loading) LoadingLayout { phase ->
                LoadingBlock(Modifier.fillMaxWidth().height(48.dp), phase)
            }
        }) {
            ReadContent(state.itinerary, model::refresh, loading = {
                LoadingLayout { phase ->
                    LoadingBlock(Modifier.fillMaxWidth().height(72.dp), phase)
                    Spacer(Modifier.height(20.dp))
                    LoadingBlock(Modifier.fillMaxWidth().height(96.dp), phase)
                    Spacer(Modifier.height(20.dp))
                    LoadingBlock(Modifier.fillMaxWidth().height(154.dp), phase)
                    Spacer(Modifier.height(20.dp))
                    LoadingBlock(Modifier.fillMaxWidth().height(48.dp), phase)
                }
            }) {}
        }
        return
    }
    var title by rememberSaveable(state.route.id, initial?.id, pending) { mutableStateOf(initial?.title ?: pending?.title.orEmpty()) }
    var description by rememberSaveable(state.route.id, initial?.id, pending) { mutableStateOf(initial?.description ?: pending?.description.orEmpty()) }
    var submitted by remember { mutableStateOf(false) }
    TravelerFormLayout(footer = {
        FloopelButton(s(if (initial == null) Res.string.new_itinerary else Res.string.save), {
            submitted = true
            if (title.isNotBlank()) model.saveItinerary(pending ?: ItineraryDraft(title.trim(), description, initial?.coverMediaId))
        }, Modifier.fillMaxWidth(), inset = initial == null,
            enabled = !state.busy && !state.itineraryDraft.loading && state.itineraryDraft.failure == null)
    }) {
        if (pending != null) InfoCard(s(Res.string.trip_frozen_draft))
        state.itineraryDraft.failure?.let { ErrorPanel(it, model::refresh) }
        ItineraryField(s(Res.string.itinerary_title), title, { title = it }, !state.busy && pending == null,
            invalid = submitted && title.isBlank())
        ItineraryField(s(Res.string.description), description, { description = it }, !state.busy && pending == null,
            multiline = true)
        if (initial == null) InfoCard(s(Res.string.journal_private_only))
        if (initial != null) {
            if (!initial.coverUrl.isNullOrBlank()) Media(initial.coverUrl, Modifier.fillMaxWidth().height(154.dp).testTag("itinerary-edit-cover"))
            ImageEditor(state, selectPhoto, model::refresh, editingItinerary = true) { model.uploadImage(it) }
        }
    }
}

@Composable
private fun DayCopyScreen(state: TravelerState, model: TravelerViewModel, detail: OwnedItineraryDetail, copy: CopiedDay) {
    val plan = remember(detail) { detail.schedule() }
    val day = copy.day - 1
    val enabled = !state.busy && !state.itinerary.loading
    var removing by remember(detail) { mutableStateOf(false) }
    if (copy.overview && detail.itinerary.visibility == "private") {
        val item = detail.itinerary
        Column(Modifier.fillMaxSize()) {
            JournalToolbar(item.title, model::back, !state.busy)
            StatusSummary(itinerarySummary(item.days, detail.stops.size, places = true),
                s(Res.string.journal_plan_draft), modifier = Modifier.testTag("copy-overview")) {
                for ((number, visits) in detail.stops.groupBy { it.day }.entries.sortedBy { it.key }) {
                    val lines = visits.sortedBy { it.position }.map { stop ->
                        val title = state.stopCards[stop.spotId]?.takeIf { it.id == stop.spotId }?.title ?: stop.label
                        listOf(visitClockLabel(stop.arriveTime), title).filter(String::isNotBlank).joinToString(" ")
                    }
                    StatusMessage(s(Res.string.day, number) + " · " + lines.joinToString("\n"))
                }
                FloopelButton(s(Res.string.review_publication), {
                    model.open(TravelerRoute(Destination.PUBLICATION, item.id))
                }, Modifier.fillMaxWidth().testTag("copy-review"), enabled = enabled, inset = false)
                FloopelButton(s(Res.string.journal_manage_day, copy.day), {
                    model.showCopiedDay(copy.copy(overview = false))
                }, Modifier.fillMaxWidth().testTag("copy-manage"), enabled = enabled, secondary = true, inset = false)
                FloopelButton(s(Res.string.journal_remove_day, copy.day), { removing = true },
                    Modifier.fillMaxWidth().testTag("copy-remove"), enabled = enabled, secondary = true, inset = false)
            }
        }
    } else Column(Modifier.fillMaxSize()) {
        JournalToolbar(s(Res.string.journal_day_copy), model::back, !state.busy)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(s(Res.string.journal_copy_number, copy.day), Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 24.sp,
                        fontWeight = FontWeight.Bold, letterSpacing = (-.5).sp, lineHeightStyle = itineraryLines))
                Column {
                    plan.days[day].visits.forEachIndexed { index, visit ->
                        val entry = state.stopCards[visit.spotId]?.takeIf { it.id == visit.spotId }
                        Box(Modifier.fillMaxWidth().testTag("copied-visit-${visit.id}").clickable(
                            enabled = enabled, role = Role.Button,
                            onClick = { model.open(TravelerRoute(Destination.STOP_FORM, detail.itinerary.id,
                                visit.id, day = copy.day, dayCopy = copy)) })) {
                            OrderTimelineVisit(visit, entry, entry?.title ?: visit.label, last = index == plan.days[day].visits.lastIndex)
                        }
                    }
                }
                StatusMessage(if (copy.source == 1) s(Res.string.journal_first_copy_independent)
                    else s(Res.string.journal_copy_independent, copy.source))
            }
            FloopelButton(s(Res.string.journal_open_day, copy.source), { model.showCopiedDay(null) },
                Modifier.fillMaxWidth().testTag("copy-open-original"), enabled = enabled, inset = false)
            FloopelButton(s(Res.string.journal_remove_copy), { removing = true },
                Modifier.fillMaxWidth().testTag("copy-remove"), enabled = enabled, secondary = true, inset = false)
        }
    }
    if (removing && enabled) RemoveDaySheet(plan, day, "", state.stopCards, { removing = false }) { revised, _ ->
        removing = false
        model.editItineraryDays(detail, revised)
    }
}

@Composable
internal fun StopForm(state: TravelerState, model: TravelerViewModel, backHandler: @Composable (Boolean, () -> Unit) -> Unit) {
    val detail = state.itinerary.value?.takeIf { it.itinerary.id == state.route.id }
    val stop = detail?.stops?.firstOrNull { it.id == state.route.extra }
    val editorScroll = rememberScrollState()
    var remove by remember(state.identity.generation, detail, stop?.id) { mutableStateOf(false) }
    var positioning by rememberSaveable(state.identity.generation, state.route.id, state.route.extra) { mutableStateOf(false) }
    val goBack = { if (remove) remove = false else if (positioning) positioning = false else model.back() }
    backHandler(positioning || remove, goBack)
    if (stop == null) {
        JournalToolbar(s(Res.string.journal_edit_place), goBack, !state.busy, showBackSurface = false)
        ReadContent(state.itinerary, model::refresh, errorModifier = PageErrorInset, loading = {
            LoadingLayout(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) { phase ->
                if (state.route.dayCopy == null) {
                    LoadingListItems(phase, 1)
                    Spacer(Modifier.height(14.dp))
                }
                repeat(2) {
                    LoadingBlock(Modifier.fillMaxWidth().height(72.dp), phase)
                    Spacer(Modifier.height(14.dp))
                }
                LoadingBlock(Modifier.fillMaxWidth(.7f).height(16.dp), phase)
                Spacer(Modifier.height(14.dp))
                LoadingBlock(Modifier.fillMaxWidth().height(96.dp), phase)
            }
        }) {}
        return
    }
    val originalOrder = detail.stops.count { it.day == stop.day && it.position < stop.position } + 1
    val canEdit = detail.itinerary.isOwner && detail.stopsLoaded && !state.busy && !state.itinerary.loading &&
        state.itinerary.failure == null && !state.itineraryMutationRecovery.required && !state.unknownOutcome
    var day by rememberSaveable(state.identity.generation, detail, stop.id) { mutableIntStateOf(stop.day) }
    var order by rememberSaveable(state.identity.generation, detail, stop.id) { mutableIntStateOf(originalOrder) }
    val card = stopPreview(stop, state.stopCards[stop.spotId], s(Res.string.stop_spot_fallback))
    var arrival by rememberSaveable(state.identity.generation, state.route.id, stop.id) { mutableStateOf(stop.arriveTime) }
    var duration by rememberSaveable(state.identity.generation, state.route.id, stop.id) { mutableStateOf(stop.durationMinutes?.toString().orEmpty()) }
    var note by rememberSaveable(state.identity.generation, state.route.id, stop.id) { mutableStateOf(stop.note) }
    var tips by rememberSaveable(state.identity.generation, state.route.id, stop.id) { mutableStateOf(stop.tips) }
    var travel by rememberSaveable(state.identity.generation, state.route.id, stop.id) { mutableStateOf(stop.travelNote) }
    var invalid by remember { mutableStateOf(false) }
    val copied = state.route.dayCopy?.let { stop.day == it.day && stop.id in it.visitIds } == true
    // The regular day editor still opens the full form for every visit, including this copy.
    val quickEdit = copied
    if (remove && canEdit) {
        VisitRemoval(stop, detail, state.stopCards, goBack, goBack) {
            remove = false
            model.removeStop(stop.id)
        }
        return
    }
    JournalToolbar(if (quickEdit && !positioning) s(Res.string.day, day) + " · " + card.title
        else s(if (positioning) Res.string.journal_position else Res.string.journal_edit_place),
        goBack, !state.busy, showBackSurface = positioning || quickEdit)
    if (positioning) {
        val preview = stop.copy(arriveTime = arrival, durationMinutes = duration.toIntOrNull())
        VisitPositionPicker(detail, preview, day, order, state.stopCards, canEdit, goBack) { targetDay, targetOrder ->
            day = targetDay
            order = targetOrder
            positioning = false
        }
        return
    }
    Column(Modifier.fillMaxSize().testTag("stop-editor").verticalScroll(editorScroll)
        .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (quickEdit) {
            VisitArrivalField(card.title, arrival, canEdit, spotZone = card.timezone, clearInPicker = true) { arrival = it }
            VisitPickerField(s(Res.string.stop_order), order.toString(), canEdit, "stop-position", { positioning = true })
            if (stop.tips.isNotBlank()) FloopelInsetField(tips, { tips = it }, label = s(Res.string.journal_visit_tips),
                enabled = canEdit, multiline = true, minLines = 1, labelStyle = itineraryLabel(),
                contentPadding = PaddingValues(start = 15.dp, top = 16.dp, end = 15.dp, bottom = 10.dp))
            FloopelButton(if (day == 2) s(Res.string.journal_save_second_day) else s(Res.string.journal_save_day, day), {
                model.saveStop(detail, stop.copy(arriveTime = arrival, tips = tips), day, order - 1)
            }, Modifier.fillMaxWidth().testTag("stop-save"), enabled = canEdit, inset = false)
            FloopelButton(s(Res.string.cancel), goBack, Modifier.fillMaxWidth(), enabled = !state.busy, secondary = true, inset = false)
            return@Column
        }
        val publicSpot = state.stopCards[stop.spotId]?.takeIf { it.kind == CatalogKind.SPOT && it.id == stop.spotId }
        val previewAction = if (publicSpot != null) Modifier.clickable(
            enabled = !state.busy, role = Role.Button, onClick = { model.openEntry(publicSpot) }
        ) else Modifier
        Row(Modifier.fillMaxWidth().testTag("stop-spot-preview").then(previewAction),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Media(card.coverUrl, Modifier.size(82.dp, 76.dp).clip(FloopelShape.publicationCover))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(card.title, style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold, lineHeightStyle = itineraryLines))
                Body(s(Res.string.day, day) + " · " + s(Res.string.stop_order) + " " + order)
            }
            if (publicSpot != null) Box(Modifier.padding(end = 4.dp)) {
                JournalIcon("settings_arrow", 20.dp, MaterialTheme.colorScheme.primary)
            }
        }
        VisitArrivalField(card.title, arrival, !state.busy, clockInput = true) { arrival = it }
        if (invalid) Text(s(Res.string.stop_validation), color = MaterialTheme.colorScheme.error)
        ItineraryField(s(Res.string.duration), duration, { duration = it; invalid = false }, !state.busy, invalid = invalid)
        val helpStyle = MaterialTheme.typography.bodyMedium.copy(
            fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium,
            letterSpacing = (-0.21).sp, lineHeightStyle = itineraryLines
        )
        Text(s(Res.string.journal_duration_help), style = helpStyle.copy(
            textMotion = androidx.compose.ui.text.style.TextMotion.Animated, letterSpacing = (-0.28).sp),
            color = MaterialTheme.colorScheme.primary)
        // Visibility describes distribution, not the publication permissions of individual fields.
        val privateDraft = detail.itinerary.isOwner && detail.itinerary.visibility == "private"
        val noteLabel = if (privateDraft) Res.string.journal_private_note else Res.string.notes
        JournalTextArea(note, { note = it }, label = s(noteLabel), enabled = !state.busy)
        JournalTextArea(tips, { tips = it }, label = s(Res.string.journal_visit_tips), enabled = !state.busy)
        JournalTextArea(travel, { travel = it }, label = s(Res.string.travel_notes), enabled = !state.busy)
        val help = listOfNotNull(s(Res.string.journal_travel_note_help),
            if (privateDraft) s(Res.string.journal_draft_notes_sharing) else null).joinToString(" ")
        Text(help, style = helpStyle, color = MaterialTheme.colorScheme.primary)
        FloopelButton(s(Res.string.journal_save_day, day), {
            val time = arrival.trim(); val minutes = duration.trim()
            invalid = day < 1 || order < 1 ||
                time.isNotEmpty() && !Regex("(?:[01][0-9]|2[0-3]):[0-5][0-9]").matches(time) ||
                minutes.isNotEmpty() && minutes.toIntOrNull()?.let { it >= 0 } != true
            if (!invalid) model.saveStop(detail, stop.copy(arriveTime = time, durationMinutes = minutes.toIntOrNull(),
                note = note, tips = tips, travelNote = travel), day, order - 1)
        }, Modifier.fillMaxWidth().testTag("stop-save"), enabled = canEdit, inset = false)
        FloopelButton(s(Res.string.journal_place_position), { positioning = true },
            Modifier.fillMaxWidth().testTag("stop-position"), enabled = canEdit, secondary = true, inset = false)
        TextButton({ remove = true }, enabled = canEdit) { Text(s(Res.string.remove_spot)) }
    }
}

@Composable
private fun linkSubtitle(state: TravelerState, id: String): String? {
    val read = state.linkIndicator
    if (read.loading || read.failure != null || state.route.id != id || state.itinerary.failure != null ||
        state.itinerary.value?.itinerary?.let { it.id == id && it.isOwner && !it.isCurated } != true) return null
    return when (read.value?.takeIf { it.itineraryId == id }?.active) {
        true -> s(Res.string.private_link_active)
        false -> s(Res.string.private_link_inactive)
        null -> null
    }
}

@Composable
internal fun ShareHub(state: TravelerState, model: TravelerViewModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ReadContent(state.distribution, model::refresh, loading = { LoadingSummary() }) { item ->
            Text(item.title, style = MaterialTheme.typography.headlineMedium)
            Body(s(if (item.visibility == "public") Res.string.journal_published else Res.string.share_hub_body))
            FloopelButton(s(Res.string.private_link), { model.open(TravelerRoute(Destination.SHARE_LINK, item.id)) }, Modifier.fillMaxWidth())
            FloopelButton(s(Res.string.review_publication), { model.open(TravelerRoute(Destination.PUBLICATION, item.id)) },
                Modifier.fillMaxWidth(), secondary = true,
                enabled = state.publicationHasSpots ?: (item.stopCount?.let { it > 0 } == true))
            HistoryEntry(state, model)
            FloopelButton(s(Res.string.back_to_plan), model::back, Modifier.fillMaxWidth(), secondary = true)
        }
    }
}

@Composable
private fun PublicationManagement(state: TravelerState, model: TravelerViewModel, item: ItineraryDistribution,
    selectPhoto: TravelerImageSelection?) {
    val ready = !state.busy && !state.unknownOutcome && !state.distribution.loading && state.distribution.failure == null &&
        !state.pendingPublication.loading && state.pendingPublication.failure == null
    val slug = item.publicSlug?.takeIf { it.isNotBlank() && item.distributionStatus == "active" }
    var unpublish by remember(item.id) { mutableStateOf(false) }
    fun preview(copy: Boolean) {
        model.open(TravelerRoute(Destination.PUBLICATION, item.id, if (copy) "allow-copy" else "deny-copy"))
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp, 12.dp)
        .testTag("publication-management"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (state.distribution.loading || state.pendingPublication.loading) LoadingTextBlock()
        (state.distribution.failure ?: state.pendingPublication.failure)?.let { ErrorPanel(it, model::refresh) }
        if (state.saved) InfoCard(s(Res.string.publication_done))
        val detail = state.itinerary.value?.takeIf { it.itinerary.id == item.id && it.stopsLoaded }
        val version = item.activeVersion
        val summary = when {
            version != null -> s(Res.string.publication_snapshot_version, version, s(Res.string.journal_published_state))
            detail != null && state.media.value == CoverProcessing.READY ->
                s(Res.string.publication_ready_summary, detail.itinerary.days, detail.stops.size)
            else -> s(Res.string.journal_published_state)
        }
        val chooseCover = if (selectPhoto == null) Modifier else Modifier.testTag("choose-cover").clickable(
            enabled = ready && state.canChooseCover, role = Role.Button,
            onClickLabel = s(Res.string.publication_upload_cover),
        ) { selectPhoto { model.uploadImage(it) } }
        // The title opens the live public page. Version and reader previews below remain separate.
        ActionRow(item.title, summary, {
            if (slug != null) model.open(TravelerRoute(Destination.PUBLIC_PLAN, slug))
            else model.returnToLinkedItinerary()
        }, leading = {
            Media(item.coverUrls.firstOrNull(), Modifier.size(82.dp, 76.dp).clip(FloopelShape.publicationCover)
                .then(chooseCover), description = if (selectPhoto == null) null else s(Res.string.publication_upload_cover))
        }, enabled = ready, verticalPadding = 0.dp,
            titleStyle = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 23.sp,
                fontWeight = FontWeight.SemiBold, letterSpacing = (-0.255).sp, lineHeightStyle = itineraryLines),
            onClickLabel = if (slug == null) s(Res.string.publication_open_draft) else s(Res.string.publication_full_reader),
            trailing = { JournalIcon("settings_arrow", 20.dp, MaterialTheme.colorScheme.primary) })
        if (state.mediaPartial || state.media.loading || state.media.failure != null ||
            state.media.value?.let { it != CoverProcessing.READY } == true) {
            ImageEditor(state, null, model::refresh, compact = true) { model.uploadImage(it) }
            Body(s(Res.string.publication_replace_cover_hint))
        }
        JournalLink(s(Res.string.share_link), "send", linkSubtitle(state, item.id), enabled = ready, compact = true) {
            model.open(TravelerRoute(Destination.SHARE_LINK, item.id))
        }
        // Copy permission belongs to the published snapshot. It must go through the same review as other edits.
        FloopelSwitchRow(s(Res.string.journal_review_clone), item.allowClone, ready) { preview(it) }
        FloopelButton(s(Res.string.unpublish), { unpublish = true }, Modifier.fillMaxWidth().testTag("publication-unpublish"), enabled = ready, inset = false)
        if (slug != null) FloopelButton(s(Res.string.journal_publication_public),
            {
                val reference = version?.let { number ->
                    item.currentPublicationId?.let { PublicationReference(it, number) }
                }
                model.open(TravelerRoute(Destination.PUBLIC_PLAN, slug,
                    publicationView = PublicationView.VERSION, publicationReference = reference))
            },
            Modifier.fillMaxWidth().testTag("publication-open"), secondary = true, enabled = ready, inset = false)
        HistoryEntry(state, model)
        FloopelButton(s(Res.string.journal_publish_again), { preview(item.allowClone) },
            Modifier.fillMaxWidth().testTag("publication-edit"), secondary = true, enabled = ready, inset = false)
        if (slug != null) {
            FloopelButton(s(Res.string.publication_reader_preview),
                { model.open(TravelerRoute(Destination.PUBLIC_PLAN, slug, publicationView = PublicationView.READER_PREVIEW)) },
                Modifier.fillMaxWidth().testTag("publication-preview-reader"), secondary = true, enabled = ready, inset = false)
        }
    }
    if (unpublish) ConfirmationSheet({ unpublish = false },
        title = { Text(s(Res.string.unpublish)) }, text = { Text(s(Res.string.unpublish_body)) },
        confirmButton = { TextButton(afterSheetHide { if (ready) model.unpublish(); unpublish = false }, enabled = ready) { Text(s(Res.string.confirm)) } },
        dismissButton = { TextButton(afterSheetHide { unpublish = false }) { Text(s(Res.string.cancel)) } })
}

@Composable
internal fun PublicationScreen(state: TravelerState, model: TravelerViewModel, selectPhoto: TravelerImageSelection?,
    privacyReview: Boolean, showReview: (Boolean) -> Unit) {
    val item = state.distribution.value
    if (item == null) {
        ReadContent(state.distribution, model::refresh, errorModifier = PageErrorInset, loading = {
            LoadingLayout(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) { phase ->
                LoadingBlock(Modifier.fillMaxWidth().aspectRatio(360f / 186f), phase)
                Spacer(Modifier.height(7.dp))
                LoadingBlock(Modifier.fillMaxWidth(.42f).height(16.dp), phase)
                Spacer(Modifier.height(7.dp))
                LoadingBlock(Modifier.fillMaxWidth(.76f).height(24.dp), phase)
                repeat(3) {
                    Spacer(Modifier.height(14.dp))
                    LoadingBlock(Modifier.fillMaxWidth().height(48.dp), phase)
                }
            }
        }) {}
        return
    }
    val hasSpots = state.publicationHasSpots == true
    val pending = state.pendingPublication.value
    val readyCover = state.media.value == CoverProcessing.READY && !state.media.loading && state.media.failure == null
    if (state.route.extra == "check-moderation" || item.distributionStatus == "moderation_hidden") {
        if (state.distribution.loading || state.pendingPublication.loading) {
            LoadingTextBlock()
            return
        }
        val failure = state.distribution.failure ?: state.pendingPublication.failure
        if (failure != null || item.id != state.route.id) {
            ReadErrors(failure ?: ReadFailure(), modifier = PageErrorInset, retry = model::refresh)
            return
        }
        // An old hide notice can outlive the publication. A private plan opens its editor.
        if (item.visibility == "private" && !state.hiddenPublication && pending == null && !state.unknownOutcome) {
            LaunchedEffect(state.route, state.busy) {
                if (!state.busy && model.state.value.route == state.route) model.returnToLinkedItinerary()
            }
            LoadingTextBlock()
            return
        }
    }
    if (state.hiddenPublication) {
        val decision = state.publicationDecision
        val message = s(Res.string.publication_hidden_notice) + (decision?.let { "\n\n" + it.reasonText() } ?: "")
        val fromHistory = state.route.extra == "check-moderation" &&
            state.stack.getOrNull(state.stack.lastIndex - 1)?.destination == Destination.OWNER_MODERATION
        StatusSummary(item.title, s(Res.string.publication_moderation_review), message,
            modifier = Modifier.testTag("publication-hidden")) {
            if (state.ownerModeration.loading) LoadingTextBlock()
            if (decision?.appeal != null) {
                val status = decision.statusText()
                StatusMessage(s(status.first) + "\n" + s(status.second))
            }
            if (decision?.canAppeal == true) {
                FloopelButton(s(Res.string.appeal_start), { model.openAppeal(decision.id) },
                    Modifier.fillMaxWidth().testTag("appeal-start-${decision.id}"), enabled = !state.busy, inset = false)
            }
            if (fromHistory || !state.ownerModeration.loading && decision?.canAppeal != true) {
                FloopelButton(s(Res.string.publication_decision), {
                    if (fromHistory) model.back() else model.open(TravelerRoute(Destination.OWNER_MODERATION))
                }, Modifier.fillMaxWidth().testTag("publication-decision"), enabled = !state.busy, inset = false)
            }
            FloopelButton(s(Res.string.publication_open_draft), model::returnToLinkedItinerary,
                Modifier.fillMaxWidth().testTag("publication-draft"), enabled = !state.busy, secondary = true, inset = false)
        }
        return
    }
    if (state.publicationConflict) {
        val previouslyPublished = item.id == state.route.id && item.visibility == "public" &&
            item.distributionStatus == "active" && !item.publicSlug.isNullOrBlank()
        StatusSummary(s(Res.string.publication_draft_changed),
            s(if (previouslyPublished) Res.string.publication_previous else Res.string.publication_reload)) {
            FloopelButton(s(Res.string.publication_review_draft), model::refreshAfterWriteFailure,
                Modifier.fillMaxWidth().testTag("publication-reload"), inset = false, enabled = !state.busy)
            FloopelButton(s(Res.string.publication_return_draft), model::returnToLinkedItinerary,
                Modifier.fillMaxWidth(), secondary = true, inset = false, enabled = !state.busy)
        }
        return
    }
    if (state.managingPublication) {
        PublicationManagement(state, model, item, selectPhoto)
        return
    }
    var notes by rememberSaveable(item.updatedAt, pending) { mutableStateOf(pending?.notesReviewed ?: false) }
    var pii by rememberSaveable(item.updatedAt, pending) { mutableStateOf(pending?.piiAcknowledged ?: false) }
    var clone by rememberSaveable(item.updatedAt, pending) { mutableStateOf(pending?.allowClone ?: when (state.route.extra) {
        "allow-copy" -> true
        "deny-copy" -> false
        else -> item.allowClone
    }) }
    val scroll = rememberScrollState()
    val detail = state.itinerary.value?.takeIf { it.itinerary.id == item.id && it.stopsLoaded }
    val canPublish = notes && pii && hasSpots && readyCover && !state.busy && item.updatedAt != null &&
        !state.distribution.loading && state.distribution.failure == null && item.id == state.route.id &&
        !state.pendingPublication.loading && state.pendingPublication.failure == null && (!state.unknownOutcome || pending != null)
    val canReturn = !state.busy && pending == null && !state.pendingPublication.loading &&
        state.pendingPublication.failure == null && !state.unknownOutcome
    if (privacyReview && detail != null) {
        val previous = state.previousPublicationSlug
        val visits = detail.stops.sortedWith(compareBy(OwnedStop::day, OwnedStop::position))
        if (previous != null && visits.isNotEmpty()) {
            // A private visit's tips are never a source of public tips. Show only confirmed route fields.
            StatusSummary(item.title, s(Res.string.publication_unpublished_changes)) {
                val privateReminder = s(Res.string.publication_private_reminder)
                val otherVisits = mutableListOf<String>()
                visits.forEach { stop ->
                    val name = state.stopCards[stop.spotId]?.takeIf { it.id == stop.spotId }?.title ?: stop.label
                    val label = if (detail.itinerary.days > 1) s(Res.string.day, stop.day) + " · " + name else name
                    val duration = stop.durationMinutes?.let { s(Res.string.itinerary_duration_minutes, it) }
                    val time = visitClockLabel(stop.arriveTime)
                    if (time.isNotBlank()) {
                        Surface(Modifier.fillMaxWidth(), shape = FloopelShape.publicationCover,
                            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                            Column(Modifier.fillMaxWidth().heightIn(min = 74.dp).padding(15.dp, 12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                                Text(s(Res.string.publication_arrival_at, label), style = itineraryLabel(),
                                    color = MaterialTheme.colorScheme.primary)
                                Text(listOfNotNull(time, duration).joinToString(" · "), style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    } else otherVisits.add(listOfNotNull(label, duration).joinToString(" · "))
                }
                ItineraryInfo((otherVisits + privateReminder).joinToString("\n"))
                FloopelButton(s(Res.string.publication_confirm_again), {
                    val latest = model.state.value
                    if (canPublish && latest.previousPublicationSlug == previous &&
                        latest.distribution.value?.updatedAt == item.updatedAt && latest.itinerary.value == detail &&
                        latest.identity.generation == state.identity.generation && !latest.busy) {
                        showReview(false)
                        model.publish(clone, notes, pii)
                    }
                }, Modifier.fillMaxWidth().testTag("publication-confirm"), enabled = canPublish, inset = false)
                FloopelButton(s(Res.string.publication_previous_version), {
                    if (model.state.value.previousPublicationSlug == previous)
                        model.open(TravelerRoute(Destination.PUBLIC_PLAN, previous))
                }, Modifier.fillMaxWidth().testTag("publication-previous"), secondary = true, enabled = canReturn, inset = false)
            }
            return
        }
        val route = visits.groupBy(OwnedStop::day).map { (day, stops) ->
                val prefix = if (detail.itinerary.days > 1) s(Res.string.day, day) + " · " else ""
                prefix + stops.map { stop ->
                    val name = state.stopCards[stop.spotId]?.takeIf { it.id == stop.spotId }?.title ?: stop.label
                    listOf(visitClockLabel(stop.arriveTime), name).filter(String::isNotBlank).joinToString(" ")
                }.joinToString(" → ")
            }.joinToString("\n")
        val multiDay = detail.itinerary.days > 1
        val summary = itinerarySummary(detail.itinerary.days, detail.stops.size, places = true)
        StatusSummary(if (multiDay) summary else item.title, if (multiDay) item.title else summary) {
            val message = if (multiDay) route else route + "\n" + s(Res.string.publication_visible_route)
            if (message.isNotBlank()) StatusMessage(message, letterSpacing = (-0.15).sp, contentPadding = 15.5.dp,
                textMotion = androidx.compose.ui.text.style.TextMotion.Animated)
            if (multiDay) StatusMessage(s(Res.string.publication_public_notes))
            FloopelButton(s(Res.string.publication_accept), {
                if (canPublish) {
                    showReview(false)
                    model.publish(clone, notes, pii)
                }
            }, Modifier.fillMaxWidth().testTag("publication-confirm"), enabled = canPublish, inset = false)
            if (canReturn) FloopelButton(s(if (multiDay) Res.string.cancel else Res.string.publication_save_draft), model::returnToLinkedItinerary,
                Modifier.fillMaxWidth().testTag("publication-keep-draft"), secondary = true, inset = false)
        }
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (state.distribution.loading && state.distribution.failure == null && state.pendingPublication.failure == null) LoadingTextBlock()
        ReadErrors(state.distribution.failure, state.pendingPublication.failure, state.itinerary.failure, retry = model::refresh)
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            val pickCover = if (selectPhoto != null) Modifier.clickable(enabled = state.canChooseCover,
                role = Role.Button, onClickLabel = s(Res.string.publication_upload_cover)) {
                selectPhoto { model.uploadImage(it) }
            } else Modifier
            Media(item.coverUrls.firstOrNull(), Modifier.fillMaxWidth().aspectRatio(360f / 186f)
                .clip(FloopelShape.publicationCover).testTag("publication-cover").then(pickCover))
            ReadValue(state.itinerary, loading = { LoadingTextBlock(1) }) { detail ->
                if (detail.itinerary.id == item.id && detail.stopsLoaded) {
                    Text((dayTotal(detail.itinerary.days) + "    /    " + placeCount(detail.stops.size, true)).uppercase(),
                        style = MaterialTheme.typography.labelMedium.copy(lineHeightStyle = itineraryLines),
                        fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = .72.sp, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary)
                }
            }
            Text(item.title, style = MaterialTheme.typography.titleLarge.copy(lineHeightStyle = itineraryLines),
                fontSize = 20.sp, lineHeight = 24.sp, letterSpacing = (-0.5).sp, fontWeight = FontWeight.Bold)
            if (state.itinerary.value?.itinerary?.let { it.id == item.id && it.isOwner } == true) {
                state.profile.value?.takeIf { it.username.isNotBlank() }?.let { owner ->
                    val name = listOf(owner.firstName, owner.lastName).filter(String::isNotBlank).joinToString(" ")
                    val author = listOf(name, "@" + owner.username.removePrefix("@")).filter(String::isNotBlank).joinToString("   ·   ")
                    Text(author, style = MaterialTheme.typography.bodyMedium.copy(lineHeightStyle = itineraryLines),
                        fontSize = 15.sp, lineHeight = 20.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (item.description.isNotBlank()) Text(item.description, style = MaterialTheme.typography.bodyLarge.copy(
            fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.24).sp, lineHeightStyle = itineraryLines))
        if (!readyCover) InfoCard(s(Res.string.publication_cover_required))
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            ImageEditor(state, selectPhoto, model::refresh, chooseLabel = Res.string.publication_upload_cover, compact = true) { model.uploadImage(it) }
            if (state.publicationHasSpots == false) InfoCard(s(Res.string.publication_empty))
            FloopelSwitchRow(s(Res.string.journal_review_clone), clone, pending == null && !state.busy) { clone = it }
            if (item.visibility == "public" && clone != item.allowClone) {
                Body(s(Res.string.journal_clone_changes))
            }
        }
        ItineraryInfo(s(Res.string.publication_body))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column {
                val label = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp,
                    fontWeight = FontWeight.Normal, letterSpacing = (-.21).sp, lineHeightStyle = itineraryLines)
                FloopelCheckboxRow(notes, s(Res.string.publication_notes), { notes = it }, Modifier.heightIn(min = 52.dp),
                    enabled = pending == null && !state.busy, rounded = true, compact = true, labelStyle = label)
                FloopelCheckboxRow(pii, s(Res.string.publication_pii), { pii = it }, Modifier.heightIn(min = 52.dp),
                    enabled = pending == null && !state.busy, rounded = true, compact = true, labelStyle = label)
            }
            val colors = MaterialTheme.colorScheme
            FloopelButton(s(Res.string.journal_publish_community), { showReview(true) },
                Modifier.fillMaxWidth().testTag("publication-submit"), enabled = canPublish,
                colors = ButtonDefaults.buttonColors(
                    disabledContainerColor = androidx.compose.ui.graphics.lerp(colors.outlineVariant, colors.surface, .2f),
                    disabledContentColor = colors.onSurfaceVariant))
        }
        if (canReturn) FloopelCompactButton(s(Res.string.publication_save_as_draft), model::returnToLinkedItinerary,
            Modifier.testTag("publication-save-draft"), secondary = true)
        Text(s(Res.string.publication_ack_hint), style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 17.55.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (state.saved) InfoCard(s(Res.string.publication_done))
        HistoryEntry(state, model)
    }
}

@Composable
internal fun EditorLoading(narrow: Boolean) {
    val cards = if (narrow) DraftDayCards.COMPACT else DraftDayCards.REGULAR
    LoadingLayout { phase ->
        LoadingBlock(Modifier.fillMaxWidth().height(if (narrow) 242.dp else 292.dp), phase,
            shape = androidx.compose.ui.graphics.RectangleShape)
        Column(Modifier.padding(horizontal = cards.gutter).padding(top = 10.dp)) {
            Row(Modifier.fillMaxWidth().height(48.dp), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                LoadingBlock(Modifier.width(123.dp).height(16.dp), phase)
                LoadingBlock(Modifier.width(82.dp).height(14.dp), phase)
            }
            Spacer(Modifier.height(3.dp))
            LoadingBlock(Modifier.fillMaxWidth().height(cards.minHeight), phase)
            Spacer(Modifier.height(14.dp))
            repeat(2) { index ->
                if (index > 0) Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth().height(68.dp).padding(start = if (narrow) 45.dp else 49.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (narrow) 6.dp else 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    LoadingBlock(if (narrow) Modifier.size(36.dp, 40.dp) else Modifier.size(48.dp, 46.dp), phase)
                    LoadingLines(phase)
                }
            }
        }
    }
}
