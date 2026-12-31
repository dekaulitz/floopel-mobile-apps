package com.floopel.feature.traveler.testing

import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import java.util.concurrent.CopyOnWriteArrayList

/** Domain doubles for location/rating UI and VM tests, never included in the production runtime. */
class TravelerLocationFixture(score: Double? = 4.8, suppressed: Boolean = false, comments: Long? = 1_200,
    directory: Boolean = false) {
    val base = TravelerFixture()
    val reads = CopyOnWriteArrayList<String>()
    @Volatile var failCityPage: Int? = null
    @Volatile var failCountries = false
    @Volatile var failChildren = false
    @Volatile var emptyChildren = false
    @Volatile var failSpots = false
    @Volatile var failQuests = false
    @Volatile var failTrips = false
    @Volatile var failArticles = false
    @Volatile var questPages = 1
    var areaQuests: List<LocationQuest>? = null
    var areaSpots: List<CatalogEntry>? = null
    var beforeAreaSpots: suspend () -> Unit = {}
    var areaArticles: List<CatalogEntry>? = null
    var areaRoutes: Map<String, List<OpenTripStop>> = emptyMap()
    var areaDetail: CatalogEntry? = null
    @Volatile var tripNextCursor: String? = null
    val tripQueries = CopyOnWriteArrayList<OpenTripQuery>()
    var tripTitle: String? = null
    var visibleTrips: List<OpenTrip>? = null
    var beforeBrowse: suspend (String?) -> Unit = {}
    val indonesia = CatalogEntry("country-id", "indonesia", "Indonesia", null, CatalogKind.LOCATION, null, locationLevel = "country")
    val malaysia = indonesia.copy(id = "country-my", slug = "malaysia", title = "Malaysia")
    val centralJava = indonesia.copy(id = "region-jt", slug = "jawa-tengah", title = "Jawa Tengah", locationLevel = "region", parentLocationId = indonesia.id,
        ancestors = listOf(LocationAncestor(indonesia.id, indonesia.title, "country")))
    val yogyakarta = centralJava.copy(id = "region-diy", slug = "yogyakarta", title = "Daerah Istimewa Yogyakarta")
    val selangor = centralJava.copy(id = "region-my", slug = "selangor", title = "Selangor", parentLocationId = malaysia.id,
        ancestors = listOf(LocationAncestor(malaysia.id, malaysia.title, "country")))
    val magelang = centralJava.copy(id = "city-magelang", slug = "magelang", title = "Magelang", locationLevel = "city", parentLocationId = centralJava.id,
        ancestors = listOf(LocationAncestor(centralJava.id, centralJava.title, "region"), LocationAncestor(indonesia.id, indonesia.title, "country")))
    val cityMagelang = magelang.copy(id = "city-magelang-2", slug = "kota-magelang", title = "Kota Magelang")
    val spot = base.spot.copy(title = "Candi Borobudur", locationId = magelang.id, locationName = "Magelang", aiReference = AiReferenceRating(score, suppressed), commentCount = comments)
    val article = CatalogEntry("article", "cerita-stupa", "Cerita di balik stupa", null, CatalogKind.STORY, null, category = "article",
        story = StoryMetadata("floopel", null, 5, emptyList()), commentCount = 0,
        locations = listOf(LocationReference(magelang.id, magelang.title, magelang.slug, "city")))
    val catalog = object : TravelerCatalog by base.catalog {
        override suspend fun cityPage(locale: String, page: Int, regions: List<CatalogEntry>?): CatalogResult<CatalogPage> {
            reads += "cities:$page"
            if (page == failCityPage) return CatalogResult.NetworkError
            val second = magelang.copy(id = "yogya", title = "Yogyakarta", parentLocationId = yogyakarta.id)
            val overseas = magelang.copy(id = "klang", title = "Klang", parentLocationId = selangor.id)
            val rows = if (page == 1) listOf(magelang, overseas) else listOf(cityMagelang, second)
            return CatalogResult.Ready(CatalogPage(rows, page, 2, 4))
        }
        override suspend fun countryPage(locale: String, page: Int): CatalogResult<CatalogPage> {
            reads += "countries:$page"
            return if (failCountries) CatalogResult.HttpError(503, 2) else CatalogResult.Ready(CatalogPage(listOf(if (page == 1) indonesia else malaysia), page, 2))
        }
        override suspend fun topLocations(locale: String, perPage: Int, citiesOnly: Boolean) = CatalogResult.Ready(listOf(magelang, centralJava, yogyakarta))
        override suspend fun discoverySpots(locale: String, center: GeoPoint?, locationId: String?) = CatalogResult.Ready(listOf(spot))
        override suspend fun spotCategories(locale: String) = CatalogResult.Ready(listOf(
            SpotCategory("museum", "Museum"), SpotCategory("heritage", "Warisan"), SpotCategory("cafe", "Kafe")))
        override suspend fun searchSpotPage(query: String, locationId: String?, locale: String, page: Int,
            category: String?): CatalogResult<CatalogPage> {
            reads += "area:$locationId:$category:$page:$query"
            if (locationId != magelang.id || query.isNotEmpty() || category == null) return CatalogResult.HttpError(422)
            val places = areaSpots.orEmpty()
            if (places.isEmpty()) return CatalogResult.Ready(CatalogPage(emptyList(), 1, 0, 0))
            val result = when (category) {
                "museum" -> listOf(places.last(), spot.copy(id = "second-museum", title = "Museum Sonobudoyo"))
                "heritage" -> listOf(places.first())
                else -> emptyList()
            }
            return CatalogResult.Ready(CatalogPage(result.drop(page - 1).take(1).map {
                it.copy(categorySlug = category, category = if (category == "museum") "Museum" else "Warisan")
            }, page, result.size, result.size))
        }
        override suspend fun browse(kind: CatalogKind, locale: String, page: Int, storyType: StoryType?, locationId: String?, parentId: String?): CatalogResult<CatalogPage> {
            reads += "browse:$kind:${locationId ?: parentId}:$page:${storyType?.wireValue.orEmpty()}"
            beforeBrowse(parentId)
            val failure = when (kind) { CatalogKind.LOCATION -> failChildren; CatalogKind.SPOT -> failSpots; CatalogKind.STORY -> failArticles; else -> false }
            if (failure) return CatalogResult.NetworkError
            val items = when (kind) {
                CatalogKind.LOCATION -> if (emptyChildren) emptyList() else when (parentId) {
                    indonesia.id -> listOf(centralJava, yogyakarta); malaysia.id -> listOf(selangor); centralJava.id -> listOf(magelang, cityMagelang); else -> emptyList()
                }
                CatalogKind.SPOT -> areaSpots ?: listOf(spot)
                CatalogKind.STORY -> areaArticles ?: listOf(article)
                else -> emptyList()
            }
            return CatalogResult.Ready(CatalogPage(items, 1, 1))
        }
        override suspend fun detail(item: CatalogEntry, locale: String): CatalogResult<CatalogEntry> {
            reads += "detail:${item.id}"
            if (item.kind == CatalogKind.STORY) {
                reads += "story:${item.slug}"
                areaArticles?.firstOrNull { it.id == item.id && it.slug == item.slug }?.let {
                    return CatalogResult.Ready(it.copy(detailLoaded = true))
                }
            }
            areaDetail?.takeIf { it.id == item.id }?.let { return CatalogResult.Ready(it.copy(detailLoaded = true)) }
            return CatalogResult.Ready((listOf(indonesia, malaysia, centralJava, yogyakarta, selangor, magelang, cityMagelang, spot, article)
                .firstOrNull { it.id == item.id } ?: spot).copy(detailLoaded = true))
        }
        override suspend fun searchLocations(query: String, locale: String): CatalogResult<List<CatalogEntry>> {
            reads += "search:$query"
            return CatalogResult.Ready(listOf(indonesia, malaysia, centralJava, yogyakarta, selangor, magelang, cityMagelang).filter { it.title.contains(query, true) })
        }
        override suspend fun spots(locale: String, locationId: String?, perPage: Int): CatalogResult<List<CatalogEntry>> {
            beforeAreaSpots()
            return CatalogResult.Ready(areaSpots ?: listOf(spot))
        }
        override suspend fun untakenLocationQuests(locationId: String, locale: String, page: Int): CatalogResult<LocationQuestPage> {
            reads += "untaken:$locationId:$page"
            return if (failQuests) CatalogResult.HttpError(503, 2) else CatalogResult.Ready(LocationQuestPage(
                areaQuests ?: listOf(LocationQuest("quest-$page", "quest-simulasi", "Jejak budaya Magelang", 200, activityCount = 4)), page, questPages))
        }
    }
    val trips = object : TravelerTripRepository by base.trips {
        override suspend fun openTrip(id: String): CatalogResult<OpenTrip> {
            reads += "trip:$id"
            val trip = visibleTrips?.firstOrNull { it.id == id }
            return if (trip == null) base.trips.openTrip(id) else CatalogResult.Ready(trip)
        }
        override suspend fun openTripStops(id: String, cursor: String?): CatalogResult<OpenTripStopPage> {
            reads += "route:$id"
            return areaRoutes[id]?.let { CatalogResult.Ready(OpenTripStopPage(it, null)) } ?: base.trips.openTripStops(id, cursor)
        }
        override suspend fun openTrips(query: OpenTripQuery): CatalogResult<OpenTripPage> {
            reads += "trips:${query.locationId.orEmpty()}"
            tripQueries += query
            return if (failTrips) CatalogResult.NetworkError else CatalogResult.Ready(OpenTripPage(visibleTrips ?: listOf(base.openTrip.let { if (tripTitle != null) it.copy(name = tripTitle!!) else it }), if (query.cursor == null) tripNextCursor else null))
        }
    }
    val identity = object : TravelerIdentity by base.identity {
        override suspend fun quest(slug: String): CatalogResult<QuestReader> {
            reads += "quest:$slug"
            return base.identity.quest(slug)
        }
        override suspend fun questCatalog(filter: QuestDiscoveryFilter, page: Int): CatalogResult<QuestCatalogPage> {
            val location = filter.locationId ?: return CatalogResult.InvalidResponse
            check(filter.excludeTaken && filter.availability == "active")
            return when (val result = catalog.untakenLocationQuests(location, "id", page)) {
                is CatalogResult.Ready -> CatalogResult.Ready(QuestCatalogPage(result.value.items.map { item -> QuestCatalogItem(
                    QuestCard(item.id, item.slug, item.title, item.xp, item.badgeImage?.url, item.activityCount ?: 0, item.locations,
                        filter.participationMode ?: "personal"), "active", "available", false) }, result.value.page, result.value.totalPages))
                is CatalogResult.HttpError -> result
                is CatalogResult.Maintenance -> result
                CatalogResult.NetworkError -> CatalogResult.NetworkError
                CatalogResult.InvalidResponse -> CatalogResult.InvalidResponse
            }
        }
    }
    val runtime = base.runtime.let { r -> TravelerRuntime(identity, catalog, r.itineraries, r.distribution, trips,
        r.notifications, r.account, r.legal, r.registration, r.publicContent, r.savedSpots, r.questGroups, r.newOperationKey, r.startup,
        globalCatalogSearch = directory) }
}
