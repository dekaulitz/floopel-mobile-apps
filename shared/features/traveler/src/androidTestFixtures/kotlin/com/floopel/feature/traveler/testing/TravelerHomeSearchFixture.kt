package com.floopel.feature.traveler.testing

import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/** Deterministic read-only Search fixture, never included in a production source set. */
class TravelerHomeSearchFixture(directory: TravelerDirectory? = null) {
    val base = TravelerFixture()
    data class Request(val query: String, val locale: String, val kind: CatalogKind?, val area: String?, val category: String? = null, val page: Int? = null, val cursor: String? = null)
    val requests = CopyOnWriteArrayList<Request>()
    val categoryReads = CopyOnWriteArrayList<String>()
    val heritage = SpotCategory("heritage", "Warisan")
    val museum = SpotCategory("museum", "Museum")
    val options = listOf(heritage, museum, SpotCategory("beach", "Pantai"), SpotCategory("park", "Taman"),
        SpotCategory("nature", "Alam"), SpotCategory("lake", "Danau"), SpotCategory("waterfall", "Air terjun"))
    var beforeCategories: suspend () -> Unit = {}
    @Volatile var failVocabulary = false
    @Volatile var failPage: Int? = null
    val marketplaceReads = AtomicInteger()
    val homePreviewReads = AtomicInteger()
    val area = CatalogEntry("00000000-0000-4000-8000-000000000201", "magelang", "Magelang", null, CatalogKind.LOCATION, null)
    @Volatile var fails = false
    @Volatile var retryAfterSeconds: Long? = null
    @Volatile var empty = false
    var beforeSearch: suspend (String) -> Unit = {}
    var pagedSearch: (suspend (String?) -> CatalogResult<CatalogSearchPage>)? = null
    val catalog = object : TravelerCatalog by base.catalog {
        override suspend fun spotCategories(locale: String): CatalogResult<List<SpotCategory>> {
            categoryReads += locale
            beforeCategories()
            return if (failVocabulary) CatalogResult.NetworkError else CatalogResult.Ready(options)
        }
        override suspend fun searchSpotPage(query: String, locationId: String?, locale: String, page: Int, category: String?): CatalogResult<CatalogPage> {
            requests += Request(query, locale, CatalogKind.SPOT, locationId, category, page)
            beforeSearch(query)
            if (failPage == page) return CatalogResult.NetworkError
            return CatalogResult.Ready(if (empty) CatalogPage(emptyList(), 1, 0, 0)
                else CatalogPage(listOf(base.spot.copy(id = "spot-$page", title = "Spot $page", categorySlug = category)), page, 2, 2))
        }
        override suspend fun topLocations(locale: String, perPage: Int, citiesOnly: Boolean) = CatalogResult.Ready(listOf(area))
        override suspend fun searchPage(query: String, locale: String, cursor: String?, limit: Int, category: String?,
            locationScope: String?, kind: CatalogKind?): CatalogResult<CatalogSearchPage> {
            pagedSearch?.let { read ->
                requests += Request(query, locale, kind, locationScope, category, cursor = cursor)
                return read(cursor)
            }
            require(cursor == null)
            return when (val result = search(query, locale, SearchSort.RELEVANCE, category, locationScope, kind)) {
                is CatalogResult.Ready -> CatalogResult.Ready(CatalogSearchPage(result.value, null))
                is CatalogResult.HttpError -> result
                is CatalogResult.Maintenance -> result
                CatalogResult.InvalidResponse -> CatalogResult.InvalidResponse
                CatalogResult.NetworkError -> CatalogResult.NetworkError
            }
        }
        override suspend fun search(query: String, locale: String, sort: SearchSort, category: String?, locationScope: String?, kind: CatalogKind?): CatalogResult<List<CatalogEntry>> {
            requests += Request(query, locale, kind, locationScope, category)
            beforeSearch(query)
            retryAfterSeconds?.let { return CatalogResult.HttpError(429, retryAfterSeconds = it) }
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
            if (query.limit == 3 && query.fromDate != null && query.toDate != null && query.query.isEmpty())
                homePreviewReads.incrementAndGet()
            else marketplaceReads.incrementAndGet()
            return CatalogResult.Ready(OpenTripPage(emptyList(), null))
        }
    }
    val runtime = base.runtime.let { r -> TravelerRuntime(r.identity, catalog, r.itineraries, r.distribution, trips,
        r.notifications, r.account, r.legal, r.registration, r.publicContent, r.savedSpots, r.questGroups,
        r.newOperationKey, r.startup, globalCatalogSearch = true, directory = directory) }
}
