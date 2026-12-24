package com.floopel.feature.traveler.presentation.itinerary

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.floopel.feature.traveler.presentation.trip.*
import com.floopel.core.designsystem.icons.FloopelIcons
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.testTag
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

@Composable
internal fun ItineraryList(state: TravelerState, model: TravelerViewModel) {
    if (state.route.destination == Destination.PICK_PLAN) { SpotPlanPicker(state, model); return }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        FloopelButton(s(Res.string.new_itinerary), { model.open(TravelerRoute(Destination.ITINERARY_FORM)) },
            Modifier.fillMaxWidth(), leadingIcon = { TravelPlus() })
        state.pendingStop.value?.let { pending ->
            InfoCard(s(Res.string.pending_stop_body, pending.day))
            FloopelButton(s(Res.string.resume_action), { model.addSpot(pending.itineraryId, pending.spotId, pending.day) }, enabled = !state.busy)
        }
        ReadContent(state.itineraries, model::refresh) { items ->
            if (items.isEmpty()) EmptyContent(s(Res.string.itinerary_empty), s(Res.string.itinerary_start_body))
            items.forEach { item ->
                Surface(onClick = { model.open(TravelerRoute(Destination.ITINERARY, item.id)) },
                    modifier = Modifier.fillMaxWidth().testTag("owned-plan-${item.id}"), color = MaterialTheme.colorScheme.surface) {
                    Row(Modifier.fillMaxWidth().testTag("owned-plan-action-${item.id}"),
                        horizontalArrangement = Arrangement.spacedBy(FloopelSpace.medium),
                        verticalAlignment = Alignment.CenterVertically) {
                        Media(item.coverUrl ?: item.previewUrls.firstOrNull(), Modifier.size(80.dp).clip(FloopelShape.publicationCover))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(item.title, style = MaterialTheme.typography.titleMedium)
                            Body(s(Res.string.itinerary_summary, item.days, item.stops))
                            if (item.visibility == "public") Body(s(Res.string.published))
                        }
                        Icon(FloopelIcons.ChevronRight, null)
                    }
                }
            }
        }
        ActionRow(s(Res.string.itinerary_find_inspiration), onClick = {
            model.open(TravelerRoute(Destination.COMMUNITY)); model.communityTab(2)
        })
    }
}
@Composable
internal fun ItineraryScreen(state: TravelerState, model: TravelerViewModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ReadContent(state.itinerary, model::refresh) { detail ->
            val itinerary = detail.itinerary
            if (itinerary.id != state.route.id) return@ReadContent
            val plan = remember(detail) { detail.schedule() }
            val owner = itinerary.isOwner
            val editable = owner && detail.stopsLoaded && !state.busy && !state.itinerary.loading &&
                state.itinerary.failure == null && !state.itineraryMutationRecovery.required && !state.unknownOutcome
            var selected by rememberSaveable(state.identity.generation, itinerary.id) {
                mutableIntStateOf((state.feedback?.takeIf { it.itineraryId == itinerary.id }?.day ?: 1) - 1)
            }
            var duplicate by rememberSaveable(itinerary.id) { mutableStateOf(false) }
            val day = selected.coerceIn(plan.days.indices)
            val free = s(Res.string.travel_free)
            val cover = itinerary.coverUrl ?: itinerary.previewUrls.firstOrNull() ?: state.stopCards[plan.first?.spotId]?.coverUrl
            Box(Modifier.fillMaxWidth().heightIn(min = if (cover.isNullOrBlank()) 132.dp else 220.dp)) {
                if (cover != null) Media(cover, Modifier.matchParentSize().testTag("itinerary-cover"))
                val background = if (cover != null) Modifier.background(Brush.verticalGradient(
                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f)))) else Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow)
                Box(Modifier.matchParentSize().then(background))
                val color = if (cover != null) Color.White else MaterialTheme.colorScheme.onSurface
                Column(Modifier.align(Alignment.BottomStart).padding(20.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (itinerary.visibility in setOf("private", "public"))
                        Text(s(if (itinerary.visibility == "public") Res.string.published else Res.string.private_plan),
                            color = color, style = MaterialTheme.typography.labelMedium)
                    Text(itinerary.title, Modifier.testTag("itinerary-title"), style = MaterialTheme.typography.headlineMedium, color = color)
                    Text(s(Res.string.itinerary_summary, plan.days.size, detail.stops.size),
                        color = color, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, top = 10.dp, end = 20.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (state.writeFailureJournal == MutationJournal.ITINERARY && state.writeFailure != null)
                    InfoCard(s(Res.string.travel_edits_incomplete))
                TravelDays(plan, day, state.stopCards, if (owner) editable else !state.busy,
                    select = { selected = it },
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
                    addSpot = if (!owner) null else ({
                        model.open(TravelerRoute(Destination.ADD_SPOT, itinerary.id, CatalogKind.SPOT.name, day + 1))
                    }),
                    editStop = { stop ->
                        if (editable) model.open(TravelerRoute(Destination.STOP_FORM, itinerary.id, stop.id))
                        else if (!owner) model.openEntry(stopPreview(stop, state.stopCards[stop.spotId], stop.label))
                    },
                    editTitle = if (!owner) null else ({ model.editDayTitle(day + 1) }),
                    duplicate = if (!owner) null else ({ duplicate = true }))
                if (duplicate && editable) TravelSheet(s(Res.string.travel_day_duplicate), { duplicate = false }) {
                    Body(s(Res.string.travel_day_duplicate_confirm, day + 1))
                    FloopelButton(s(Res.string.travel_day_duplicate), {
                        duplicate = false
                        selected = plan.days.size
                        model.duplicateItineraryDay(day + 1)
                    }, Modifier.fillMaxWidth())
                    FloopelButton(s(Res.string.cancel), { duplicate = false }, Modifier.fillMaxWidth(), secondary = true)
                }
                if (owner) {
                    val hasStops = editable && detail.stops.isNotEmpty()
                    if (detail.stops.isEmpty()) InfoCard(s(Res.string.itinerary_empty_body))
                    FloopelButton(s(Res.string.review_publication), { model.open(TravelerRoute(Destination.PUBLICATION, itinerary.id)) },
                        Modifier.fillMaxWidth(), enabled = hasStops)
                    FloopelButton(s(Res.string.travel_private), { model.open(TravelerRoute(Destination.TRIP_FORM, itinerary.id)) },
                        Modifier.fillMaxWidth().testTag("itinerary-create-private"), secondary = true, enabled = hasStops)
                    FloopelButton(s(Res.string.travel_public), { model.open(TravelerRoute(Destination.TRIP_FORM, itinerary.id, "public")) },
                        Modifier.fillMaxWidth().testTag("itinerary-create-public"), secondary = true, enabled = hasStops)
                    ActionRow(s(Res.string.share_plan), onClick = { model.open(TravelerRoute(Destination.SHARE, itinerary.id)) },
                        leading = { Icon(FloopelIcons.Send, null, tint = MaterialTheme.colorScheme.primary) })
                    ActionRow(s(Res.string.edit_info), onClick = { model.open(TravelerRoute(Destination.ITINERARY_FORM, itinerary.id)) })
                }
                if (itinerary.description.isNotBlank()) Body(itinerary.description)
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
                            FloopelFormTextField(draft.value, model::dayTitleValue, Modifier.testTag("day-title-input"),
                                enabled = !state.busy, label = { Text(s(Res.string.day, draft.day)) }, singleLine = true)
                            if (state.unknownOutcome) InfoCard(s(Res.string.unknown_outcome))
                            state.writeFailure?.let { ErrorPanel(it, model::saveDayTitle) }
                        }
                    }, confirmButton = { TextButton(model::saveDayTitle, Modifier.testTag("day-title-save"), enabled = !state.busy && retryAllowed) { Text(s(Res.string.save)) } },
                        dismissButton = { TextButton(model::cancelDayTitle, Modifier.testTag("day-title-cancel"), enabled = !state.busy) { Text(s(Res.string.cancel)) } })
                }
            }
        }
    }
}

@Composable
internal fun ItineraryForm(state: TravelerState, model: TravelerViewModel, selectPhoto: TravelerImageSelection? = null) {
    if (state.route.id.isBlank() && state.route.extra.isNotBlank()) { CreatePlanWithSpot(state, model); return }
    val initial = state.itinerary.value?.itinerary
    val pending = state.itineraryDraft.value
    if (state.route.id.isNotBlank() && initial == null) { ReadContent(state.itinerary, model::refresh) {}; return }
    var title by rememberSaveable(state.route.id, initial?.id, pending) { mutableStateOf(initial?.title ?: pending?.title.orEmpty()) }
    var description by rememberSaveable(state.route.id, initial?.id, pending) { mutableStateOf(initial?.description ?: pending?.description.orEmpty()) }
    var submitted by remember { mutableStateOf(false) }
    TravelerFormLayout(footer = {
        FloopelButton(s(if (initial == null) Res.string.new_itinerary else Res.string.save), {
            submitted = true
            if (title.isNotBlank()) model.saveItinerary(pending ?: ItineraryDraft(title.trim(), description, initial?.coverMediaId))
        }, Modifier.fillMaxWidth(), enabled = !state.busy && !state.itineraryDraft.loading && state.itineraryDraft.failure == null)
    }) {
        if (initial == null) Body(s(Res.string.itinerary_start_body))
        if (pending != null) InfoCard(s(Res.string.trip_frozen_draft))
        state.itineraryDraft.failure?.let { ErrorPanel(it, model::refresh) }
        FloopelFormTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text(s(Res.string.itinerary_title)) },
            singleLine = true, isError = submitted && title.isBlank(), enabled = !state.busy && pending == null)
        FloopelFormTextField(description, { description = it }, Modifier.fillMaxWidth(), label = { Text(s(Res.string.description)) },
            minLines = 4, enabled = !state.busy && pending == null)
        if (initial != null) {
            if (!initial.coverUrl.isNullOrBlank()) Media(initial.coverUrl, Modifier.fillMaxWidth().height(154.dp).testTag("itinerary-edit-cover"))
            ImageEditor(state, selectPhoto, model::refresh) { model.uploadImage(it) }
        }
    }
}

@Composable
internal fun StopForm(state: TravelerState, model: TravelerViewModel) {
    val stop = state.itinerary.value?.takeIf { it.itinerary.id == state.route.id }?.stops?.firstOrNull { it.id == state.route.extra }
    if (stop == null) { ReadContent(state.itinerary, model::refresh) {}; return }
    var day by rememberSaveable(state.identity.generation, state.route.id, stop.id) { mutableStateOf(stop.day.toString()) }
    var order by rememberSaveable(state.identity.generation, state.route.id, stop.id) { mutableStateOf((stop.position + 1).toString()) }
    var arrival by rememberSaveable(state.identity.generation, state.route.id, stop.id) { mutableStateOf(stop.arriveTime) }
    var duration by rememberSaveable(state.identity.generation, state.route.id, stop.id) { mutableStateOf(stop.durationMinutes?.toString().orEmpty()) }
    var note by rememberSaveable(state.identity.generation, state.route.id, stop.id) { mutableStateOf(stop.note) }
    var tips by rememberSaveable(state.identity.generation, state.route.id, stop.id) { mutableStateOf(stop.tips) }
    var travel by rememberSaveable(state.identity.generation, state.route.id, stop.id) { mutableStateOf(stop.travelNote) }
    var invalid by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf(false) }
    var chooseTime by rememberSaveable(stop.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().testTag("stop-editor").verticalScroll(rememberScrollState())
        .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val card = stopPreview(stop, state.stopCards[stop.spotId], s(Res.string.stop_spot_fallback))
        Row(Modifier.fillMaxWidth().testTag("stop-spot-preview"), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Media(card.coverUrl, Modifier.size(76.dp).clip(FloopelShape.publicationCover))
            Column(Modifier.weight(1f)) {
                PlanHeading(card.title)
                Body(s(Res.string.day, stop.day) + " · " + s(Res.string.stop_order) + " " + (stop.position + 1))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            PlanHeading(s(Res.string.arrival_time), Modifier.weight(1f))
            if (arrival.isNotEmpty()) PlanAction(s(Res.string.travel_clear_time), !state.busy) { arrival = "" }
            VisitClock(arrival, card.title, !state.busy) { chooseTime = true }
        }
        if (chooseTime) VisitTimeSheet(stop.copy(label = card.title, arriveTime = arrival), { chooseTime = false }) {
            arrival = it
            chooseTime = false
        }
        if (invalid) Text(s(Res.string.stop_validation), color = MaterialTheme.colorScheme.error)
        listOf(Triple(day, Res.string.stop_day, { v: String -> day = v }),
            Triple(order, Res.string.stop_order, { v: String -> order = v }),
            Triple(duration, Res.string.duration, { v: String -> duration = v })).forEach { (value, label, change) ->
            FloopelFormTextField(value, change, Modifier.fillMaxWidth(), label = { Text(s(label)) }, singleLine = true, enabled = !state.busy)
        }
        listOf(Triple(note, Res.string.notes, { v: String -> note = v }), Triple(tips, Res.string.tips, { v: String -> tips = v }),
            Triple(travel, Res.string.travel_notes, { v: String -> travel = v })).forEach { (value, label, change) ->
            val caption = s(label)
            Text(caption, style = MaterialTheme.typography.labelLarge)
            FloopelMultilineField(value, change, caption, enabled = !state.busy)
        }
        FloopelButton(s(Res.string.save_stop), {
            val time = arrival.trim(); val minutes = duration.trim()
            invalid = day.toIntOrNull()?.let { it >= 1 } != true || order.toIntOrNull()?.let { it >= 1 } != true ||
                time.isNotEmpty() && !Regex("(?:[01][0-9]|2[0-3]):[0-5][0-9]").matches(time) ||
                minutes.isNotEmpty() && minutes.toIntOrNull()?.let { it >= 0 } != true
            if (!invalid) model.saveStop(stop.copy(day = day.toInt(), position = order.toInt() - 1,
                arriveTime = time, durationMinutes = minutes.toIntOrNull(), note = note, tips = tips, travelNote = travel))
        }, Modifier.fillMaxWidth().testTag("stop-save"), enabled = !state.busy)
        TextButton({ remove = true }, enabled = !state.busy) { Text(s(Res.string.remove_spot)) }
        if (remove) ConfirmationSheet({ remove = false }, title = { Text(s(Res.string.remove_spot)) }, text = { Text(card.title) },
            confirmButton = { TextButton({ model.removeStop(stop.id); remove = false }) { Text(s(Res.string.confirm)) } },
            dismissButton = { TextButton({ remove = false }) { Text(s(Res.string.cancel)) } })
    }
}

@Composable
internal fun ShareHub(state: TravelerState, model: TravelerViewModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ReadContent(state.distribution, model::refresh) { item ->
            Text(item.title, style = MaterialTheme.typography.headlineMedium)
            Body(s(Res.string.share_hub_body))
            FloopelButton(s(Res.string.private_link), { model.open(TravelerRoute(Destination.SHARE_LINK, item.id)) }, Modifier.fillMaxWidth())
            FloopelButton(s(Res.string.review_publication), { model.open(TravelerRoute(Destination.PUBLICATION, item.id)) },
                Modifier.fillMaxWidth(), secondary = true,
                enabled = state.publicationHasSpots ?: (item.stopCount?.let { it > 0 } == true))
            FloopelButton(s(Res.string.back_to_plan), model::back, Modifier.fillMaxWidth(), secondary = true)
        }
    }
}

@Composable
internal fun PublicationScreen(state: TravelerState, model: TravelerViewModel, selectPhoto: TravelerImageSelection? = null) {
    val item = state.distribution.value
    if (item == null) { ReadContent(state.distribution, model::refresh) {}; return }
    val hasSpots = state.publicationHasSpots == true
    val pending = state.pendingPublication.value
    val readyCover = state.media.value == CoverProcessing.READY && !state.media.loading && state.media.failure == null
    var notes by rememberSaveable(item.updatedAt, pending) { mutableStateOf(pending?.notesReviewed ?: false) }
    var pii by rememberSaveable(item.updatedAt, pending) { mutableStateOf(pending?.piiAcknowledged ?: false) }
    var clone by rememberSaveable(item.updatedAt, pending) { mutableStateOf(pending?.allowClone ?: item.allowClone) }
    var confirm by remember { mutableStateOf(false) }
    val canPublish = notes && pii && hasSpots && readyCover && !state.busy && item.updatedAt != null &&
        !state.distribution.loading && state.distribution.failure == null && (!state.unknownOutcome || pending != null)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (state.distribution.loading) LoadingRows(1)
        state.distribution.failure?.let { ErrorPanel(it, model::refresh) }
        Surface(shape = FloopelShape.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(s(Res.string.publication_review_heading), style = MaterialTheme.typography.titleLarge)
                Text(s(Res.string.publication_body), style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 17.55.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Media(item.coverUrls.firstOrNull(), Modifier.fillMaxWidth().height(128.dp).clip(FloopelShape.publicationCover))
        ImageEditor(state, selectPhoto, model::refresh, chooseLabel = Res.string.publication_upload_cover, compact = true) { model.uploadImage(it) }
        Text(item.title, style = MaterialTheme.typography.titleLarge)
        if (!readyCover) InfoCard(s(Res.string.publication_cover_required))
        ReadContent(state.itinerary, model::refresh) { detail ->
            if (detail.itinerary.id == item.id && detail.stopsLoaded)
                Text(s(if (readyCover) Res.string.publication_ready_summary else Res.string.itinerary_summary, detail.itinerary.days, detail.stops.size),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 17.55.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (state.publicationHasSpots == false) InfoCard(s(Res.string.publication_empty))
        FloopelSwitchRow(s(Res.string.allow_clone), clone, pending == null && !state.busy,
            containerColor = MaterialTheme.colorScheme.surface, onChange = { clone = it })
        FloopelCheckboxRow(notes, s(Res.string.publication_notes), { notes = it }, enabled = pending == null && !state.busy)
        FloopelCheckboxRow(pii, s(Res.string.publication_pii), { pii = it }, enabled = pending == null && !state.busy)
        FloopelButton(s(Res.string.publish), { confirm = true }, Modifier.fillMaxWidth().testTag("publication-submit"), enabled = canPublish)
        Text(s(Res.string.publication_ack_hint), style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 17.55.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (state.saved) InfoCard(s(Res.string.publication_done))
        if (item.visibility == "public") {
            var unpublish by remember { mutableStateOf(false) }
            FloopelButton(s(Res.string.unpublish), { unpublish = true }, Modifier.fillMaxWidth(), secondary = true, enabled = !state.busy)
            if (unpublish) ConfirmationSheet({ unpublish = false }, title = { Text(s(Res.string.unpublish)) }, text = { Text(s(Res.string.unpublish_body)) },
                confirmButton = { TextButton({ model.unpublish(); unpublish = false }) { Text(s(Res.string.confirm)) } },
                dismissButton = { TextButton({ unpublish = false }) { Text(s(Res.string.cancel)) } })
        }
    }
    if (confirm) ConfirmationSheet({ confirm = false }, title = { Text(s(Res.string.confirm_publish)) }, text = { Text(item.title) },
        confirmButton = { TextButton({ if (canPublish) model.publish(clone, notes, pii); confirm = false },
            Modifier.testTag("publication-confirm"), enabled = canPublish) { Text(s(Res.string.publish)) } },
        dismissButton = { TextButton({ confirm = false }) { Text(s(Res.string.cancel)) } })
}
