package com.floopel.feature.traveler.testing

import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/** Deterministic read-only Search fixture, never included in a production source set. */
class TravelerHomeSearchFixture {
    val base = TravelerFixture()
    data class Request(val query: String, val locale: String, val kind: CatalogKind?, val area: String?)
    val requests = CopyOnWriteArrayList<Request>()
    val marketplaceReads = AtomicInteger()
    val area = CatalogEntry("00000000-0000-4000-8000-000000000201", "magelang", "Magelang", null, CatalogKind.LOCATION, null)
    @Volatile var fails = false
    @Volatile var empty = false
    var beforeSearch: suspend (String) -> Unit = {}
    val catalog = object : TravelerCatalog by base.catalog {
        override suspend fun topLocations(locale: String, perPage: Int) = CatalogResult.Ready(listOf(area))
        override suspend fun search(query: String, locale: String, sort: SearchSort, category: String?, locationScope: String?, kind: CatalogKind?): CatalogResult<List<CatalogEntry>> {
            requests += Request(query, locale, kind, locationScope)
            beforeSearch(query)
            if (fails) return CatalogResult.NetworkError
            if (empty) return CatalogResult.Ready(emptyList())
            if (kind == CatalogKind.LOCATION && query == "magelang") return CatalogResult.Ready(listOf(area))
            return CatalogResult.Ready(listOf(
                area.copy(id = "location-result", title = "Lokasi hasil $query"),
                base.spot.copy(title = "Spot hasil $query"),
                CatalogEntry("collection-result", "koleksi", "Koleksi hasil $query", null, CatalogKind.COLLECTION, null),
            ).filter { kind == null || it.kind == kind })
        }
        override suspend fun detail(item: CatalogEntry, locale: String) = CatalogResult.Ready(item.copy(
            title = if (item.id == "location-result") item.title else "Detail simulasi", detailLoaded = true))
    }
    private val trips = object : TravelerTripRepository by base.runtime.trips {
        override suspend fun openTrips(query: OpenTripQuery): CatalogResult<OpenTripPage> {
            marketplaceReads.incrementAndGet()
            return CatalogResult.Ready(OpenTripPage(emptyList(), null))
        }
    }
    val runtime = base.runtime.let { r -> TravelerRuntime(r.identity, catalog, r.itineraries, r.distribution, trips,
        r.notifications, r.account, r.legal, r.registration, r.publicContent, r.savedSpots, r.questGroups,
        r.newOperationKey, r.startup, globalCatalogSearch = true) }
}
