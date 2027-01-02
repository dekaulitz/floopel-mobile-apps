package com.floopel.feature.traveler.presentation.home

import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.HomeState
import kotlinx.datetime.*
import kotlin.time.Instant

internal fun weekendQuery(nowMillis: Long, zone: TimeZone = TimeZone.currentSystemDefault()): OpenTripQuery {
    val today = Instant.fromEpochMilliseconds(nowMillis).toLocalDateTime(zone).date
    val saturday = today.plus(DayOfWeek.SATURDAY.ordinal - today.dayOfWeek.ordinal, DateTimeUnit.DAY)
    return OpenTripQuery(limit = 3, fromDate = saturday.toString(), toDate = saturday.plus(1, DateTimeUnit.DAY).toString())
}

/** A failed or pending local query does not prove there are no nearby Spots. */
internal fun HomeState.showAreaSpots(locationId: String?): Boolean =
    locationId != null && areaId == locationId &&
        (areaSpots.loading || areaSpots.failure != null || !areaSpots.value.isNullOrEmpty())

/** The discovery list can arrive before the local list. Match by public location ID. */
internal fun HomeState.homeCover(local: Boolean): String? {
    val feed = if (local) areaSpots else spots
    feed.value?.firstNotNullOfOrNull { it.coverUrl?.takeIf(String::isNotBlank) }?.let { return it }
    val id = areaId?.takeIf { local && it.isNotBlank() }
    if (id != null && feed.loading && feed.value == null) {
        spots.value?.firstNotNullOfOrNull { item ->
            item.coverUrl?.takeIf { it.isNotBlank() && item.kind == CatalogKind.SPOT &&
                (item.locationId == id || item.locations.any { location -> location.id == id }) }
        }?.let { return it }
    }
    return locations.value?.firstNotNullOfOrNull { it.coverUrl?.takeIf(String::isNotBlank) }
}

/** Keep any available content or retry controls during partial loads and refreshes. */
internal fun HomeState.awaitingFirstSections(local: Boolean): Boolean =
    listOf(if (local) areaSpots else spots, locations, collections, stories, weekend, routes)
        .all { it.loading && it.value == null && it.failure == null }

internal fun TravelerIdentityView.homeQuests(): List<QuestRunning> =
    if (!signedIn) emptyList() else passport?.running.orEmpty().filter { it.status == "active" && it.id.isNotBlank() }.distinctBy { it.id }

internal fun List<CatalogEntry>.dayRoutes() =
    filter { it.isCurated && it.kind == CatalogKind.ITINERARY && it.itineraryDays == 1 }.distinctBy { it.id }.take(2)

internal fun CatalogEntry.regionText(): String? = locations.map { it.name }.filter(String::isNotBlank)
    .distinct().joinToString(" & ").ifBlank { locationName.orEmpty() }.takeIf(String::isNotBlank)

internal fun CatalogEntry.collectionPhotos() =
    (previewPhotos.map { it.url } + previewUrls).filter(String::isNotBlank).distinct().take(3)
        .ifEmpty { listOfNotNull(coverUrl?.takeIf(String::isNotBlank)) }
