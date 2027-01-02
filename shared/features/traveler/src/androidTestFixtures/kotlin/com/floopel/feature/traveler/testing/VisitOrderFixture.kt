package com.floopel.feature.traveler.testing

import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerCatalog
import com.floopel.feature.traveler.domain.repository.TravelerItineraryRepository
import java.util.concurrent.CopyOnWriteArrayList

/** The Apps reorder contract accepts coordinates only. A move into an occupied slot cannot use PATCH. */
class VisitOrderFixture {
    val base = TravelerFixture()
    val initial = base.plan.copy(
        itinerary = base.plan.itinerary.copy(days = 3, stops = 3),
        dayTitles = mapOf(3 to "Hari bebas"),
        stops = listOf(
            OwnedStop("visit-a", "park", "Taman Sari", 1, 0, "Catatan A", 0, "Tips A", "09:00", "Jalan kaki"),
            OwnedStop("visit-b", "fort", "Benteng Vredeburg", 1, 1, "Catatan B", 60, "Tips B", "12:30", "Bus"),
            OwnedStop("visit-c", "museum", "Museum Sonobudoyo", 2, 0, "Catatan C", null, "Tips C", "", "Kereta"),
        ),
    )
    init { base.plan = initial }
    val calls = CopyOnWriteArrayList<String>()
    var putFailure: CatalogResult<Nothing>? = null
    var patchFailure: CatalogResult<Nothing>? = null
    var afterPut: (OwnedItineraryDetail) -> OwnedItineraryDetail = { it }
    @Volatile var beforeRead: suspend () -> Unit = {}

    private val itinerary = object : TravelerItineraryRepository by base.itineraries {
        override suspend fun duplicateDay(id: String, day: Int): CatalogResult<OwnedItineraryDetail> {
            val current = base.plan
            check(id == current.itinerary.id)
            val next = current.stops.maxOf { it.day } + 1
            val copies = current.stops.filter { it.day == day }.map { it.copy(id = "new-" + it.id, day = next) }
            calls += "DUPLICATE $day"
            val stops = current.stops + copies
            base.plan = current.copy(itinerary = current.itinerary.copy(days = next, stops = stops.size), stops = stops)
            return CatalogResult.Ready(base.plan)
        }
        override suspend fun detail(id: String): CatalogResult<OwnedItineraryDetail> {
            beforeRead()
            return base.itineraries.detail(id)
        }

        override suspend fun removeStop(id: String, stopId: String): CatalogResult<Unit> {
            val current = base.plan
            require(id == current.itinerary.id && current.stops.count { it.id == stopId } == 1)
            calls += "DELETE $stopId"
            val kept = current.stops.filterNot { it.id == stopId }
            base.plan = current.copy(itinerary = current.itinerary.copy(stops = kept.size), stops = kept)
            return CatalogResult.Ready(Unit)
        }

        override suspend fun reorder(id: String, stops: List<OwnedStop>): CatalogResult<OwnedItineraryDetail> {
            calls += "PUT"
            putFailure?.let { return it }
            val current = base.plan
            require(id == current.itinerary.id)
            require(stops.map { it.id }.sorted() == current.stops.map { it.id }.sorted())
            require(stops.distinctBy { it.day to it.position }.size == stops.size)
            val ordered = stops.map { next ->
                current.stops.single { it.id == next.id }.copy(day = next.day, position = next.position)
            }.sortedWith(compareBy(OwnedStop::day, OwnedStop::position))
            base.plan = current.copy(stops = ordered)
            return CatalogResult.Ready(afterPut(base.plan))
        }

        override suspend fun updateStop(id: String, stop: OwnedStop): CatalogResult<OwnedItineraryDetail> {
            calls += "PATCH"
            patchFailure?.let { return it }
            val current = base.plan
            require(id == current.itinerary.id)
            val actual = current.stops.single { it.id == stop.id }
            require(actual.day == stop.day && actual.position == stop.position && actual.spotId == stop.spotId)
            base.plan = current.copy(stops = current.stops.map { if (it.id == stop.id) stop else it })
            return CatalogResult.Ready(base.plan)
        }
    }
    private val catalog = object : TravelerCatalog by base.catalog {
        override suspend fun detail(item: CatalogEntry, locale: String): CatalogResult<CatalogEntry> {
            val visit = initial.stops.firstOrNull { it.spotId == item.id } ?: return CatalogResult.InvalidResponse
            return CatalogResult.Ready(item.copy(title = visit.label, detailLoaded = true))
        }
    }
    val runtime = base.runtime.let { r -> TravelerRuntime(r.identity, catalog, itinerary, r.distribution, r.trips,
        r.notifications, r.account, r.legal, r.registration, r.publicContent, r.savedSpots, r.questGroups, r.newOperationKey, r.startup) }
}
