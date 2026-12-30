package com.floopel.feature.traveler.presentation.trip

import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerItineraryRepository
import com.floopel.feature.traveler.presentation.ReadFailure
import com.floopel.feature.traveler.presentation.ReadState
import com.floopel.feature.traveler.presentation.result
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.time.Clock

/** Scoped to the Traveler owner. An unfinished route is independent of the trip creation journal. */
internal class TripPlanner(
    private val runtime: TravelerRuntime,
    private val scope: CoroutineScope,
    private val worker: CoroutineDispatcher,
) {
    private val repository get() = runtime.itineraries
    private data class WorkingCopy(val operation: String, val schedule: TripSchedule, val id: String)
    private val working = MutableStateFlow<WorkingCopy?>(null)
    private val reports = MutableStateFlow(TripReportState())
    val report = reports.asStateFlow()
    private var reporting: Job? = null
    private var session: Pair<String, RouteEditor>? = null

    fun editor(operation: String): RouteEditor = session?.takeIf { it.first == operation }?.second
        ?: RouteEditor().also { session = operation to it }

    fun takeReviewReturn(operation: String): RouteEditor.ReviewReturn? {
        val editor = session?.takeIf { it.first == operation }?.second ?: return null
        return editor.reviewReturn.also { editor.reviewReturn = null }
    }

    fun clear() {
        reporting?.cancel()
        reports.value = TripReportState()
        session = null
        working.value = null
    }

    private suspend fun <T> read(call: suspend () -> CatalogResult<T>): ReadState<T> {
        val owner = runtime.identity.generation
        val result = try { withContext(worker) { call() } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { CatalogResult.NetworkError }
        if (runtime.identity.generation != owner) throw CancellationException()
        return ReadState<T>().result(result, Clock.System.now().toEpochMilliseconds())
    }

    suspend fun itineraries() = read { repository.mine() }
    suspend fun source(id: String) = read {
        when (val response = repository.detail(id)) {
            is CatalogResult.Ready -> if (response.value.itinerary.id == id && response.value.itinerary.isOwner &&
                response.value.stopsLoaded && response.value.stops.isNotEmpty()) response else CatalogResult.InvalidResponse
            else -> response
        }
    }
    suspend fun spots(query: String, language: String, page: Int) = read {
        if (query.isBlank()) runtime.catalog.browse(CatalogKind.SPOT, language, page)
        else runtime.catalog.searchSpotPage(query.trim(), null, language, page)
    }

    suspend fun spot(visit: OwnedStop, language: String, known: CatalogEntry? = null) = read {
        val card = known?.takeIf { it.id == visit.spotId && it.kind == CatalogKind.SPOT }
            ?: CatalogEntry(visit.spotId, visit.spotId, visit.label, null, CatalogKind.SPOT, null)
        when (val response = runtime.catalog.detail(card, language)) {
            is CatalogResult.Ready -> if (response.value.id == visit.spotId && response.value.kind == CatalogKind.SPOT)
                response else CatalogResult.InvalidResponse
            else -> response
        }
    }

    /**
     * Called inside the owner's consent and mutation guards. Reuse only an unchanged authorized
     * source. Otherwise append to a new itinerary and verify every returned stop before creating
     * the Trip. A retry re-reads the acknowledged prefix instead of sending a second create.
     */
    suspend fun save(operation: String, name: String, plan: TripSchedule): CatalogResult<OwnedItineraryDetail> {
        val owner = runtime.identity.generation
        if (plan.first == null || plan.invalidDay >= 0 || operation.isBlank()) return CatalogResult.HttpError(422)
        val origin = plan.source
        if (origin != null && origin.schedule().days == plan.days) {
            val latest = repository.detail(origin.itinerary.id)
            if (latest !is CatalogResult.Ready) return latest
            if (!latest.value.matchesSource(origin))
                return CatalogResult.HttpError(409)
            return latest
        }
        val previous = working.value?.takeIf { it.operation == operation && it.schedule == plan }
        val description = origin?.itinerary?.description.orEmpty()
        val initial = if (previous != null) repository.detail(previous.id) else
            repository.create(ItineraryDraft(name, description)).asResult()
        if (initial !is CatalogResult.Ready) return initial
        var saved = initial.value
        val id = saved.itinerary.id
        if (id.isBlank() || id == origin?.itinerary?.id || !saved.itinerary.isOwner ||
            previous != null && (previous.id != id || !saved.stopsLoaded)) return CatalogResult.InvalidResponse
        ensureOwner(owner)
        working.value = WorkingCopy(operation, plan, id)
        val expected = plan.stops
        if (saved.stops.size > expected.size || saved.stops.indices.any { i ->
                val stop = saved.stops[i]
                stop.spotId != expected[i].spotId || stop.day != expected[i].day
            }) return CatalogResult.HttpError(409)
        for (index in saved.stops.size until expected.size) {
            val visit = expected[index]
            ensureOwner(owner)
            val added = repository.addStop(id, visit.spotId, visit.day).asResult()
            if (added !is CatalogResult.Ready) return added
            saved = added.value
            val last = saved.stops.lastOrNull()
            if (saved.itinerary.id != id || saved.stops.size != index + 1 ||
                last?.spotId != visit.spotId || last.day != visit.day) return CatalogResult.InvalidResponse
        }
        val desired = expected.mapIndexed { i, visit -> visit.copy(id = saved.stops[i].id) }
        return applyChanges(owner, saved, desired, plan.days)
    }

    /** Owner-only edits are based on an exact read. A changed itinerary must be reviewed afresh. */
    suspend fun revise(source: OwnedItineraryDetail, schedule: TripSchedule,
                       owner: Long = runtime.identity.generation): CatalogResult<OwnedItineraryDetail> {
        ensureOwner(owner)
        val id = source.itinerary.id
        val before = repository.detail(id)
        ensureOwner(owner)
        if (before !is CatalogResult.Ready) return before
        if (!before.value.matchesSource(source) || schedule.source != source)
            return CatalogResult.HttpError(409)
        val previous = source.stops.associateBy { it.id }
        if (previous.size != source.stops.size) return CatalogResult.InvalidResponse
        val ordered = schedule.stops
        // Deletions may leave gaps. Editing the fields of an unmoved visit must not renumber it.
        val desired = if (ordered.size == source.stops.size && ordered.indices.all {
                ordered[it].id == source.stops[it].id && ordered[it].day == source.stops[it].day
            }) ordered.mapIndexed { i, visit -> visit.copy(position = source.stops[i].position) }
            else ordered
        if (desired.distinctBy { it.id }.size != desired.size ||
            desired.any { it.spotId != previous[it.id]?.spotId }) return CatalogResult.HttpError(422)
        val removed = source.stops.filter { old -> desired.none { it.id == old.id } }
        for (stop in removed) {
            ensureOwner(owner)
            when (val response = repository.removeStop(id, stop.id)) {
                is CatalogResult.Ready -> Unit
                else -> return response.asFailure()
            }
        }
        val remaining = if (removed.isEmpty()) before else repository.detail(id)
        if (remaining !is CatalogResult.Ready) return remaining
        return applyChanges(owner, remaining.value, desired, schedule.days)
    }

    // Media delivery URLs may rotate between reads without changing any editable schedule fields.
    private fun OwnedItineraryDetail.matchesSource(source: OwnedItineraryDetail): Boolean =
        itinerary.isOwner && source.itinerary.isOwner && stopsLoaded && source.stopsLoaded &&
            itinerary.id == source.itinerary.id && itinerary.title == source.itinerary.title &&
            itinerary.description == source.itinerary.description && itinerary.visibility == source.itinerary.visibility &&
            dayTitles == source.dayTitles && stops == source.stops

    private suspend fun applyChanges(owner: Long, initial: OwnedItineraryDetail, desired: List<OwnedStop>,
                                    days: List<VisitDay>): CatalogResult<OwnedItineraryDetail> {
        var current = initial
        val id = initial.itinerary.id
        if (desired.map { it.id }.toSet() != initial.stops.map { it.id }.toSet()) return CatalogResult.HttpError(409)
        if (desired.isNotEmpty() && desired.indices.any { i ->
                val stop = current.stops[i]
                stop.id != desired[i].id || stop.day != desired[i].day || stop.position != desired[i].position
            }) {
            ensureOwner(owner)
            val ordered = repository.reorder(id, desired)
            ensureOwner(owner)
            if (ordered !is CatalogResult.Ready) return ordered
            current = ordered.value
            // PUT only moves stops. Never PATCH an unconfirmed slot or overwrite a concurrent edit.
            val previous = initial.stops.associateBy { it.id }
            if (current.itinerary.id != id || !current.itinerary.isOwner || !current.stopsLoaded ||
                current.stops.size != desired.size || desired.indices.any { index ->
                    val next = desired[index]
                    val actual = current.stops[index]
                    previous[next.id]?.copy(day = next.day, position = next.position, label = actual.label) != actual
                }) return CatalogResult.HttpError(409)
        }
        for ((index, visit) in desired.withIndex()) {
            val actual = current.stops.getOrNull(index) ?: return CatalogResult.InvalidResponse
            if (current.itinerary.id != id || actual.id != visit.id || actual.spotId != visit.spotId ||
                actual.day != visit.day || actual.position != visit.position) return CatalogResult.InvalidResponse
            val patch = visit.copy(label = actual.label, position = actual.position)
            if (actual == patch) continue
            ensureOwner(owner)
            val updated = repository.updateStop(id, patch)
            if (updated !is CatalogResult.Ready) return updated
            current = updated.value
            if (current.stops.getOrNull(index)?.copy(label = patch.label) != patch) return CatalogResult.InvalidResponse
        }
        val changedDays = (initial.dayTitles.keys + (1..days.size)).sorted()
        for (n in changedDays) {
            val title = days.getOrNull(n - 1)?.title.orEmpty()
            if (title == current.dayTitles[n].orEmpty()) continue
            ensureOwner(owner)
            val updated = repository.titleDay(id, n, title)
            if (updated !is CatalogResult.Ready) return updated
            current = updated.value
            if (current.dayTitles[n].orEmpty() != title) return CatalogResult.InvalidResponse
        }
        ensureOwner(owner)
        return if (current.itinerary.id == id && current.stops.size == desired.size)
            CatalogResult.Ready(current) else CatalogResult.InvalidResponse
    }

    private suspend fun ensureOwner(owner: Long) {
        currentCoroutineContext().ensureActive()
        if (runtime.identity.generation != owner) throw CancellationException()
    }

    fun openReport(id: String) {
        val moderation = runtime.moderation ?: return
        if (reports.value.tripId == id && (reports.value.busy || reports.value.receipt != null)) return
        reporting?.cancel()
        reports.value = TripReportState(id, busy = true)
        reporting = scope.launch {
            val pending = read { moderation.pendingTripReport(id) }
            reports.value = TripReportState(id, intent = pending.value, failure = pending.failure, loaded = pending.failure == null)
        }
    }

    fun sendReport(id: String, name: String, reason: ItineraryReportReason?, details: String, language: String) {
        val moderation = runtime.moderation ?: return
        val old = reports.value
        if (old.tripId != id || old.busy || !old.loaded || old.receipt != null || visibleCharacterCount(details.trim()) > 1000 ||
            (old.failure?.retryAtMillis ?: 0L) > Clock.System.now().toEpochMilliseconds()) return
        val intent = old.intent ?: TripReportIntent(id, name, reason ?: return, details.trim(), runtime.newOperationKey())
        reports.value = old.copy(busy = true, failure = null)
        reporting = scope.launch {
            val checking = old.intent != null && !old.retrySameIntent
            val result = read {
                if (checking) moderation.checkTripReport(intent)
                else {
                    when (val legal = runtime.legal.pending(language)) {
                        is CatalogResult.Ready -> if (legal.value.isEmpty()) moderation.submitTripReport(intent)
                            else CatalogResult.HttpError(409, code = "LEGAL_CONSENT_REQUIRED")
                        else -> legal.asFailure()
                    }
                }
            }
            val pending = if (result.failure != null) read { moderation.pendingTripReport(id) } else null
            reports.value = old.copy(intent = if (result.value != null) intent else pending?.value,
                receipt = result.value, failure = result.failure, loaded = pending?.failure == null,
                retrySameIntent = checking && pending?.value == intent &&
                    result.failure?.status == 404 && result.failure.code == "NOT_FOUND")
        }
    }

    fun acknowledgeReport(id: String) {
        val state = reports.value
        val moderation = runtime.moderation ?: return
        val intent = state.intent ?: return
        if (state.tripId != id || state.busy || state.receipt == null) return
        reports.value = state.copy(busy = true)
        reporting = scope.launch {
            val result = read { moderation.completeTripReport(intent) }
            reports.value = if (result.failure == null) TripReportState() else state.copy(failure = result.failure)
        }
    }
}

internal data class TripReportState(val tripId: String = "", val busy: Boolean = false, val loaded: Boolean = false,
    val intent: TripReportIntent? = null, val receipt: ReportReceipt? = null, val failure: ReadFailure? = null,
    val retrySameIntent: Boolean = false)

private fun <T> ItineraryWriteResult<T>.asResult(): CatalogResult<T> = when (this) {
    is ItineraryWriteResult.Completed -> CatalogResult.Ready(value)
    is ItineraryWriteResult.Failed -> cause
    ItineraryWriteResult.PendingDifferentAction -> CatalogResult.HttpError(409, code = TravelerItineraryRepository.PENDING_MUTATION_CODE)
    ItineraryWriteResult.Expired -> CatalogResult.HttpError(409, code = TravelerItineraryRepository.EXPIRED_MUTATION_CODE)
    ItineraryWriteResult.StorageFailure -> CatalogResult.InvalidResponse
}

private fun CatalogResult<*>.asFailure(): CatalogResult<Nothing> = when (this) {
    is CatalogResult.HttpError -> this
    is CatalogResult.Maintenance -> this
    else -> if (this === CatalogResult.NetworkError) CatalogResult.NetworkError else CatalogResult.InvalidResponse
}
