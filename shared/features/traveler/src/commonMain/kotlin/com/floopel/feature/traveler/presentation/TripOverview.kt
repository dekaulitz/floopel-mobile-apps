package com.floopel.feature.traveler.presentation

import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerQuestGroupRepository
import com.floopel.feature.traveler.domain.repository.TravelerTripRepository
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.time.Clock
import kotlin.time.Instant

internal data class ProfileTotals(
    val savedPlans: Pair<Int, Int>? = null,
    val invitations: Int? = null,
    val groupInvitations: Int? = null,
    val requests: Int? = null,
    val managedTripId: String? = null,
    val incoming: Int? = null,
)

internal fun TripInvitationPage.pendingTrips(): List<TripInvitation> {
    val now = Clock.System.now()
    return items.filter { row ->
        row.status == "pending" && row.id.isNotBlank() &&
            runCatching { Instant.parse(row.expiresAt) > now }.getOrDefault(false)
    }.distinctBy { it.id }
}

internal val TravelerTrip.isHistory: Boolean
    get() = status != TripStatus.ACTIVE || capabilities?.schedule == OpenTripSchedule.ENDED

internal fun List<TravelerTrip>.singleManagedOpenTrip() = singleOrNull {
    !it.isHistory && it.role == TripCallerRole.ORGANIZER && it.capabilities?.visibility == TripVisibility.PUBLIC
}

private fun CatalogResult<*>.pageFailure(): CatalogResult<Nothing> = when (this) {
    is CatalogResult.HttpError -> this
    is CatalogResult.Maintenance -> this
    CatalogResult.NetworkError -> CatalogResult.NetworkError
    else -> CatalogResult.InvalidResponse
}

/** A cursor is a continuation, never a total. Fail closed on duplicate rows and stalled cursors. */
private suspend fun <P,T> collectCursor(
    load: suspend (String?) -> CatalogResult<P>, rows: (P) -> List<T>, next: (P) -> String?, id: (T) -> String,
): CatalogResult<List<T>> {
    val visited = mutableSetOf<String>()
    val result = linkedMapOf<String, T>()
    var cursor: String? = null
    do {
        currentCoroutineContext().ensureActive()
        val page = load(cursor)
        if (page !is CatalogResult.Ready) return page.pageFailure()
        val items = rows(page.value)
        for (item in items) {
            val key = id(item)
            if (key.isBlank() || result.put(key, item) != null) return CatalogResult.InvalidResponse
        }
        cursor = next(page.value) ?: break
        if (cursor.isBlank() || !visited.add(cursor) || items.isEmpty()) return CatalogResult.InvalidResponse
    } while (true)
    return CatalogResult.Ready(result.values.toList())
}

internal suspend fun TravelerTripRepository.allMyTrips(): CatalogResult<MyTripPage> {
    val rows = collectCursor(::myTripPage, MyTripPage::items, MyTripPage::nextCursor, TravelerTrip::id)
    if (rows !is CatalogResult.Ready) return rows.pageFailure()
    return CatalogResult.Ready(MyTripPage(rows.value, null))
}

internal suspend fun TravelerTripRepository.allTripInvitations(): CatalogResult<TripInvitationPage> {
    val rows = collectCursor({ myInvitations(it, 100) }, TripInvitationPage::items, TripInvitationPage::nextCursor, TripInvitation::id)
    if (rows !is CatalogResult.Ready) return rows.pageFailure()
    return CatalogResult.Ready(TripInvitationPage(rows.value, null))
}

/** Read one authorized collection, never an application endpoint per Trip card. */
internal suspend fun TravelerTripRepository.applicationCount(managedId: String? = null): Int? {
    val rows = collectCursor(
        { if (managedId == null) myTripApplications(cursor = it) else tripApplications(managedId, it) },
        TripApplicationPage::items, TripApplicationPage::nextCursor, TripApplication::id,
    )
    if (rows !is CatalogResult.Ready) return null
    if (managedId == null) return rows.value.size.takeIf { rows.value.all { it.viewer == TripApplicationViewer.APPLICANT } }
    if (rows.value.any { it.viewer != TripApplicationViewer.ORGANIZER || it.tripId != managedId }) return null
    return rows.value.count { it.status == TripApplicationStatus.PENDING }
}

internal suspend fun TravelerQuestGroupRepository.pendingGroups(profileId: String, locale: String): Int? {
    val ids = mutableSetOf<String>()
    var count = 0
    var page = 1
    var firstTotal: Int? = null
    while (true) {
        currentCoroutineContext().ensureActive()
        val read = invitations(page, locale)
        if (read !is CatalogResult.Ready) return null
        val batch = read.value
        if (firstTotal == null) firstTotal = batch.total
        if (batch.page != page || batch.total != firstTotal) return null
        for (invite in batch.items) {
            if (invite.profileId != profileId || !ids.add(invite.id)) return null
            if (invite.status == "pending") count++
        }
        if (page >= batch.totalPages) return count.takeIf { ids.size == firstTotal }
        if (batch.items.isEmpty() || ids.size >= batch.total) return null
        page++
    }
}
