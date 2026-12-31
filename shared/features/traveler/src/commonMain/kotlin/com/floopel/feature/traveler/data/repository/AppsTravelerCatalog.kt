package com.floopel.feature.traveler.data.repository

import com.floopel.feature.traveler.data.remote.isAppsSuccessEnvelope

import com.floopel.feature.traveler.core.network.*
import com.floopel.feature.traveler.data.remote.canonicalAppsFailureCode
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*

import com.floopel.feature.traveler.domain.model.AiReferenceRating
import com.floopel.feature.traveler.domain.model.CatalogPhoto
import com.floopel.feature.traveler.domain.model.localizedCuratedCopy
import com.floopel.feature.traveler.domain.model.TravelerDiscoveryLimits
import com.floopel.feature.traveler.domain.model.StoryMetadata
import com.floopel.feature.traveler.domain.model.CatalogPage
import com.floopel.feature.traveler.domain.model.CatalogEntry
import com.floopel.feature.traveler.domain.model.CatalogKind
import com.floopel.feature.traveler.domain.model.CatalogResult
import com.floopel.feature.traveler.domain.model.GeoPoint
import com.floopel.feature.traveler.domain.repository.TravelerCatalog
import com.floopel.feature.traveler.domain.model.StoryType
import com.floopel.feature.traveler.domain.model.SearchSort
import com.floopel.feature.traveler.domain.model.LocationQuest
import com.floopel.feature.traveler.domain.model.LocationQuestPage
import com.floopel.feature.traveler.domain.model.CatalogMapPage
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import io.ktor.http.encodeURLParameter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Public read adapter for application/api-contract/openapi-apps.json.
 * Android/iOS use identical request paths, envelope and failure handling.
 */
internal class AppsTravelerCatalog(private val rest: FloopelRestClient) : TravelerCatalog {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun nearbySpots(point: GeoPoint, locale: String, page: Int, radiusMeters: Int): CatalogResult<CatalogPage> {
        if (radiusMeters !in TravelerExploreRadius.OPTIONS_METERS || page < 1 || !point.latitude.isFinite() || !point.longitude.isFinite() || point.latitude !in -90.0..90.0 || point.longitude !in -180.0..180.0) return CatalogResult.HttpError(422)
        return catalogPage("/spots?locale=${localeParam(locale)}&lat=${point.latitude}&lng=${point.longitude}&radius_m=$radiusMeters&page=$page&per_page=${TravelerDiscoveryLimits.SPOTS}", CatalogKind.SPOT, locale, page)
    }

    // The backend selects a public catalog node. Its actual parents supply the wider area.
    override suspend fun deviceAdministrativeArea(point: GeoPoint, locale: String): CatalogResult<DeviceAdministrativeArea?> =
        when (val result = nearestLocation(point)) {
            is CatalogResult.Ready -> CatalogResult.Ready(result.value?.let { entry ->
                val parents = locationAncestors(entry) { readLocationObject(it, locale) }
                fun nameAt(level: String): String? = if (entry.locationLevel == level) entry.title
                    else parents.firstOrNull { it.level == level }?.name
                DeviceAdministrativeArea(
                    city = nameAt("city"), region = nameAt("region"), country = nameAt("country").orEmpty(),
                    countryCode = "", catalogLocation = LocationReference(entry.id, entry.title, entry.slug, entry.locationLevel.orEmpty()),
                    source = DeviceAreaSource.NEARBY_CATALOG,
                )
            })
            is CatalogResult.HttpError -> result
            is CatalogResult.Maintenance -> result
            CatalogResult.NetworkError -> CatalogResult.NetworkError
            CatalogResult.InvalidResponse -> CatalogResult.InvalidResponse
        }

    override suspend fun nearestLocation(point: GeoPoint): CatalogResult<CatalogEntry?> {
        if (!point.latitude.isFinite() || !point.longitude.isFinite() || point.latitude !in -90.0..90.0 || point.longitude !in -180.0..180.0) return CatalogResult.HttpError(422)
        return when (val response = readEnvelope("/locations/nearest?lat=${point.latitude}&lng=${point.longitude}")) {
            is CatalogResult.Ready -> {
                val data = response.value.getValue("data")
                if (data is JsonNull) CatalogResult.Ready(null)
                else readEntry(data, CatalogKind.LOCATION)?.takeIf { it.geo != null }?.let { CatalogResult.Ready(it) } ?: CatalogResult.InvalidResponse
            }
            is CatalogResult.HttpError -> response
            is CatalogResult.Maintenance -> response
            CatalogResult.NetworkError -> CatalogResult.NetworkError
            CatalogResult.InvalidResponse -> CatalogResult.InvalidResponse
        }
    }

    override suspend fun discoverySpots(locale: String, center: GeoPoint?, locationId: String?): CatalogResult<List<CatalogEntry>> {
        if (center != null && (!center.latitude.isFinite() || !center.longitude.isFinite() || center.latitude !in -90.0..90.0 || center.longitude !in -180.0..180.0)) return CatalogResult.HttpError(422)
        val proximity = center?.let { "&lat=${it.latitude}&lng=${it.longitude}&radius_m=5000" }.orEmpty()
        val scope = locationId?.let { "&location_id=" + it.encodeURLParameter() }.orEmpty()
        return list("/spots?locale=" + localeParam(locale) + "&per_page=15" + proximity + scope, CatalogKind.SPOT, locale)
    }

    override suspend fun mapMarkers(bbox: String): CatalogResult<CatalogMapPage> =
        decode("/map/markers?kind=spot&bbox=" + bbox.encodeURLParameter()) { data ->
            runCatching {
                val value = requireNotNull(data.obj())
                val truncated = (value.getValue("truncated") as JsonPrimitive).also { require(!it.isString) }.booleanOrNull!!
                val markers = (value.getValue("markers") as JsonArray).map { item ->
                    val marker = requireNotNull(item.obj())
                    require(marker.string("kind") == "spot")
                    val id = requireNotNull(marker.string("id"))
                    val cover = marker["cover_url"]?.takeUnless { it is JsonNull }?.let {
                        val primitive = it as? JsonPrimitive ?: error("Invalid marker cover")
                        require(primitive.isString)
                        rest.resolveMediaUrl(primitive.content)
                    }
                    CatalogEntry(id, id, requireNotNull(marker.string("name")), null, CatalogKind.SPOT, cover,
                        geo = requireNotNull(readGeo(marker["geo"])), categorySlug = marker.markerText("category_slug"),
                        markerStyle = marker.markerStyle())
                }.distinctBy { it.id }
                CatalogMapPage(markers, truncated)
            }.getOrNull()
        }

    override suspend fun curatedItineraries(query: String, locationId: String?, locale: String, page: Int, oneDayOnly: Boolean, sortByTitle: Boolean): CatalogResult<CatalogPage> {
        if (page < 1 || query.length > 160) return CatalogResult.HttpError(422)
        val text = query.trim().takeIf(String::isNotEmpty)?.let { "&q=" + it.encodeURLParameter() }.orEmpty()
        val region = locationId?.takeIf(String::isNotBlank)?.let { "&location_id=" + it.encodeURLParameter() }.orEmpty()
        val duration = if (oneDayOnly) "&day_count=1" else ""
        val order = if (sortByTitle) "&sort=title_asc" else ""
        return catalogPage("/itineraries?source=curated&locale=${localeParam(locale)}&page=$page&per_page=20$text$region$duration$order",
            CatalogKind.ITINERARY, locale, page, enrich = !oneDayOnly)
    }

    override suspend fun cityPage(locale: String, page: Int, regions: List<CatalogEntry>?): CatalogResult<CatalogPage> {
        if (page < 1) return CatalogResult.HttpError(422)
        val path = "/locations?locale=" + localeParam(locale)
        val limit = if (regions == null) 20 else 100
        val cities = catalogPage("$path&level=city&page=$page&per_page=$limit", CatalogKind.LOCATION, locale, page, enrich = false)
        if (cities !is CatalogResult.Ready) return cities
        if (cities.value.items.any { it.locationLevel != "city" }) return CatalogResult.InvalidResponse
        // parent_id only covers direct children. Reuse the directory's region IDs for all city pages.
        if (regions != null) {
            val parents = regions.associateBy { it.id }
            return CatalogResult.Ready(cities.value.copy(items = cities.value.items.map { city ->
                city.copy(locationName = parents[city.parentLocationId]?.title)
            }))
        }
        // Resolve province labels in batches. A missing label must never hide a public city.
        val missing = cities.value.items.mapNotNull { it.parentLocationId }.toMutableSet()
        val labels = mutableMapOf<String, String>()
        var index = 1
        while (missing.isNotEmpty()) {
            val regionPage = catalogPage("$path&level=region&page=$index&per_page=100", CatalogKind.LOCATION, locale, index, enrich = false)
            if (regionPage !is CatalogResult.Ready) break
            regionPage.value.items.filter { it.locationLevel == "region" && missing.remove(it.id) }
                .forEach { labels[it.id] = it.title }
            if (index >= regionPage.value.totalPages || regionPage.value.items.isEmpty() || index >= 10) break
            index++
        }
        return CatalogResult.Ready(cities.value.copy(items = cities.value.items.map { city ->
            city.copy(locationName = labels[city.parentLocationId])
        }))
    }

    override suspend fun countryPage(locale: String, page: Int): CatalogResult<CatalogPage> {
        if (page < 1) return CatalogResult.HttpError(422)
        return catalogPage("/locations?level=country&locale=" + localeParam(locale) + "&page=$page&per_page=20",
            CatalogKind.LOCATION, locale, page)
    }

    override suspend fun spotCategories(locale: String): CatalogResult<List<SpotCategory>> {
        val categories = linkedMapOf<String, SpotCategory>()
        var page = 1
        while (true) {
            val path = "/categories?locale=" + localeParam(locale) + "&page=$page&per_page=100"
            val envelope = when (val result = readEnvelope(path)) {
                is CatalogResult.Ready -> result.value
                is CatalogResult.HttpError -> return result
                is CatalogResult.Maintenance -> return result
                CatalogResult.InvalidResponse -> return CatalogResult.InvalidResponse
                CatalogResult.NetworkError -> return CatalogResult.NetworkError
            }
            val pagination = envelope["meta"].obj()?.get("pagination").obj() ?: return CatalogResult.InvalidResponse
            fun number(key: String) = (pagination[key] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
            val pages = number("total_pages") ?: return CatalogResult.InvalidResponse
            val rows = envelope["data"] as? JsonArray ?: return CatalogResult.InvalidResponse
            if (number("page") != page || pages < 0 || (page > pages && !(page == 1 && pages == 0 && rows.isEmpty())) ||
                (page < pages && rows.isEmpty())) return CatalogResult.InvalidResponse
            for (row in rows) {
                fun text(key: String) = (row.obj()?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
                    ?.takeIf { it.isNotBlank() }
                val slug = text("slug") ?: return CatalogResult.InvalidResponse
                val label = text("label") ?: return CatalogResult.InvalidResponse
                if (categories.put(slug, SpotCategory(slug, label, row.obj()?.markerStyle())) != null) return CatalogResult.InvalidResponse
            }
            if (page >= pages) return CatalogResult.Ready(categories.values.toList())
            page++
        }
    }

    override suspend fun searchSpotPage(query: String, locationId: String?, locale: String, page: Int, category: String?): CatalogResult<CatalogPage> {
        if (page < 1) return CatalogResult.HttpError(422)
        if (category?.isBlank() == true || locationId?.isBlank() == true) return CatalogResult.InvalidResponse
        val path = buildString {
            append("/spots?locale=").append(localeParam(locale)).append("&page=$page&per_page=").append(TravelerDiscoveryLimits.SPOTS)
            if (query.isNotBlank()) append("&q=").append(query.trim().encodeURLParameter())
            locationId?.let { append("&location_id=").append(it.encodeURLParameter()) }
            category?.let { append("&category=").append(it.encodeURLParameter()) }
        }
        val result = catalogPage(path, CatalogKind.SPOT, locale, page, enrich = category == null)
        // Older deployments silently ignore category. Do not label an unrelated page as filtered.
        if (category != null && result is CatalogResult.Ready && result.value.items.any { it.categorySlug != category })
            return CatalogResult.InvalidResponse
        return result
    }

    override suspend fun browse(kind: CatalogKind, locale: String, page: Int, storyType: StoryType?, locationId: String?, parentId: String?): CatalogResult<CatalogPage> {
        if (page < 1) return CatalogResult.HttpError(422)
        val base = when (kind) { CatalogKind.LOCATION -> "/locations"; CatalogKind.SPOT -> "/spots"; CatalogKind.COLLECTION -> "/collections"; CatalogKind.STORY -> locationId?.let { "/locations/" + it.encodeURLParameter() + "/content" } ?: "/content"; CatalogKind.ITINERARY -> "/itineraries" }
        val filters = when (kind) {
            CatalogKind.LOCATION -> parentId?.let { "&parent_id=" + it.encodeURLParameter() } ?: "&level=region"
            CatalogKind.SPOT -> locationId?.let { "&location_id=" + it.encodeURLParameter() }.orEmpty()
            CatalogKind.COLLECTION -> locationId?.let { "&location_id=" + it.encodeURLParameter() }.orEmpty()
            CatalogKind.STORY -> storyType?.let { "&type=" + it.wireValue }.orEmpty()
            CatalogKind.ITINERARY -> "&source=curated" + locationId?.let { "&location_id=" + it.encodeURLParameter() }.orEmpty()
        }
        val perPage = if (kind == CatalogKind.SPOT) TravelerDiscoveryLimits.SPOTS else 20
        val result = catalogPage(base + "?locale=" + localeParam(locale) + "&page=$page&per_page=$perPage" + filters, kind, locale, page)
        return if (kind == CatalogKind.STORY && storyType != null && result is CatalogResult.Ready &&
            result.value.items.any { it.category != storyType.wireValue }) CatalogResult.InvalidResponse else result
    }

    private suspend fun catalogPage(path: String, kind: CatalogKind, locale: String, page: Int,
        enrich: Boolean = true): CatalogResult<CatalogPage> {
        val result = when (val result = readEnvelope(path)) {
            is CatalogResult.Ready -> runCatching {
                val envelope = result.value
                val pagination = envelope.getValue("meta").obj()!!.getValue("pagination").obj()!!
                fun integer(key: String) = (pagination.getValue(key) as JsonPrimitive).also { require(!it.isString) }.content.toInt()
                val served = integer("page"); val total = integer("total_pages")
                require(served == page && total >= 0 && (served <= total || total == 0 && served == 1))
                val items = envelope.getValue("data").let { it as JsonArray }.map { requireNotNull(readEntry(it, kind, locale = locale)) }
                val count = pagination["total"]?.let { raw -> (raw as JsonPrimitive).also { require(!it.isString) }.content.toInt().also { require(it >= 0) } }
                CatalogResult.Ready(CatalogPage(items, served, total, count))
            }.getOrElse { CatalogResult.InvalidResponse }
            is CatalogResult.HttpError -> result
            CatalogResult.InvalidResponse -> CatalogResult.InvalidResponse
            is CatalogResult.Maintenance -> result
            CatalogResult.NetworkError -> CatalogResult.NetworkError
        }
        return if (enrich && result is CatalogResult.Ready) CatalogResult.Ready(
            result.value.copy(items = withStoryLevels(withSpotLocations(result.value.items, locale)))) else result
    }

    override suspend fun activeQuests(locale: String, page: Int): CatalogResult<LocationQuestPage> = questPage(locale, page)

    override suspend fun locationQuests(locationId: String, locale: String, page: Int): CatalogResult<LocationQuestPage> {
        if (locationId.isBlank()) return CatalogResult.HttpError(422)
        return questPage(locale, page, locationId)
    }

    override suspend fun spotArticles(spotId: String, locale: String, page: Int): CatalogResult<CatalogPage> {
        if (spotId.isBlank() || page < 1) return CatalogResult.HttpError(422)
        val result = catalogPage("/spots/" + spotId.encodeURLParameter() + "/content?type=article&locale=" + localeParam(locale) +
            "&page=$page&per_page=8", CatalogKind.STORY, locale, page)
        return if (result is CatalogResult.Ready && result.value.items.any { it.category != "article" }) CatalogResult.InvalidResponse else result
    }

    override suspend fun spotQuests(spotId: String, locale: String, page: Int): CatalogResult<LocationQuestPage> {
        if (spotId.isBlank()) return CatalogResult.HttpError(422)
        return questPage(locale, page, spotId = spotId)
    }

    private suspend fun questPage(locale: String, page: Int, locationId: String? = null, spotId: String? = null): CatalogResult<LocationQuestPage> {
        if (page < 1) return CatalogResult.HttpError(422)
        val scope = locationId?.let { "&location_id=" + it.encodeURLParameter() }.orEmpty() +
            spotId?.let { "&spot_id=" + it.encodeURLParameter() }.orEmpty()
        return when (val result = readEnvelope("/gamification/quests?locale=" + localeParam(locale) +
            "&status=active$scope&page=$page&per_page=8")) {
            is CatalogResult.Ready -> runCatching {
                val envelope = result.value
                val pagination = envelope.getValue("meta").obj()!!.getValue("pagination").obj()!!
                fun integer(key: String) = (pagination.getValue(key) as JsonPrimitive).also { require(!it.isString) }.content.toInt()
                val served = integer("page"); val total = integer("total_pages")
                require(served == page && total >= 0 && (served <= total || total == 0 && served == 1))
                val quests = (envelope.getValue("data") as JsonArray).map { value ->
                    val obj = requireNotNull(value.obj())
                    val reward = obj.getValue("reward_preview").obj()!!
                    val xp = (reward.getValue("xp") as JsonPrimitive).also { require(!it.isString) }.content.toLong()
                    require(xp >= 0)
                    val badge = reward["badge"].obj()
                    val badgeImage = badge?.get("image").obj()?.string("url")?.let { rest.resolveMediaUrl(it) }
                        ?.let { CatalogPhoto(it, badge?.string("name").orEmpty()) }
                    LocationQuest(requireNotNull(obj.string("id")), requireNotNull(obj.string("slug")), requireNotNull(obj.string("title")), xp,
                        badgeImage, obj.readLocations(), participationMode = obj.string("participation_mode"))
                }
                CatalogResult.Ready(LocationQuestPage(quests, served, total,
                    pagination["total"]?.let { integer("total") }?.takeIf { it >= quests.size }))
            }.getOrElse { CatalogResult.InvalidResponse }
            is CatalogResult.HttpError -> result
            CatalogResult.InvalidResponse -> CatalogResult.InvalidResponse
            is CatalogResult.Maintenance -> result
            CatalogResult.NetworkError -> CatalogResult.NetworkError
        }
    }

    override suspend fun regions(locale: String) =
        list("/locations?level=region&locale=" + localeParam(locale) + "&per_page=20", CatalogKind.LOCATION)

    override suspend fun topLocations(locale: String, perPage: Int, citiesOnly: Boolean): CatalogResult<List<CatalogEntry>> {
        require(perPage in 1..100) { "per_page must be within OpenAPI bounds" }
        val city = if (citiesOnly) "&level=city" else ""
        return list("/locations?locale=" + localeParam(locale) + "&per_page=$perPage$city",
            CatalogKind.LOCATION, enrich = !citiesOnly)
    }

    override suspend fun childRegions(parentId: String, locale: String) =
        list("/locations?parent_id=" + parentId.encodeURLParameter() + "&locale=" + localeParam(locale), CatalogKind.LOCATION)

    override suspend fun spots(locale: String, locationId: String?, perPage: Int): CatalogResult<List<CatalogEntry>> {
        require(perPage in 1..100) { "per_page must be within OpenAPI bounds" }
        val filter = locationId?.let { "&location_id=" + it.encodeURLParameter() }.orEmpty()
        return list("/spots?locale=" + localeParam(locale) + "&per_page=" + perPage + filter, CatalogKind.SPOT, locale)
    }

    override suspend fun collections(locale: String, perPage: Int): CatalogResult<List<CatalogEntry>> {
        require(perPage in 1..100) { "per_page must be within OpenAPI bounds" }
        return list("/collections?locale=" + localeParam(locale) + "&per_page=" + perPage, CatalogKind.COLLECTION)
    }

    override suspend fun stories(locale: String, type: StoryType?, perPage: Int): CatalogResult<List<CatalogEntry>> {
        require(perPage in 1..100) { "per_page must be within OpenAPI bounds" }
        val filter = type?.let { "&type=" + it.wireValue }.orEmpty()
        return list("/content?locale=" + localeParam(locale) + "&per_page=" + perPage + filter, CatalogKind.STORY)
    }

    override suspend fun curatedItineraries(locale: String) =
        list("/itineraries?source=curated&featured=true&per_page=6", CatalogKind.ITINERARY)

    override suspend fun searchPage(
        query: String, locale: String, page: Int, perPage: Int, category: String?, locationScope: String?, kind: CatalogKind?,
    ): CatalogResult<CatalogSearchPage> {
        val trimmed = query.trim()
        val scope = locationScope?.trim()
        if (searchKeywordLength(trimmed) < 3 || page < 1 || perPage !in 1..50 || scope == "" ||
            (category != null && (category.isBlank() || kind != CatalogKind.SPOT))) return CatalogResult.InvalidResponse
        val facet = when (kind) {
            null -> null
            CatalogKind.SPOT -> "spot"
            CatalogKind.LOCATION -> "location"
            CatalogKind.COLLECTION -> "collection"
            CatalogKind.STORY -> "article"
            CatalogKind.ITINERARY -> return CatalogResult.InvalidResponse
        }
        val path = buildString {
            append("/search?q=").append(trimmed.encodeURLParameter())
            append("&locale=").append(localeParam(locale)).append("&sort=relevance")
            append("&page=").append(page).append("&per_page=").append(perPage)
            if (facet != null) append("&kinds=").append(facet)
            if (category != null) append("&category=").append(category.encodeURLParameter())
            if (scope != null) append("&location_scope=").append(scope.encodeURLParameter())
        }
        val envelope = when (val reply = readEnvelope(path)) {
            is CatalogResult.Ready -> reply.value
            is CatalogResult.HttpError -> return reply
            is CatalogResult.Maintenance -> return reply
            else -> return if (reply == CatalogResult.NetworkError) CatalogResult.NetworkError else CatalogResult.InvalidResponse
        }
        val data = envelope["data"].obj() ?: return CatalogResult.InvalidResponse
        if (!scopeMatches(data, scope)) return CatalogResult.InvalidResponse
        val rawPages = envelope["meta"].obj()?.get("pagination")
        val groups = data["groups"] as? JsonArray ?: return CatalogResult.InvalidResponse
        val items = mutableListOf<CatalogSearchItem>()
        for (group in groups) {
            val entries = group.obj()?.get("items") as? JsonArray ?: return CatalogResult.InvalidResponse
            for (hit in entries) {
                val record = hit.obj() ?: return CatalogResult.InvalidResponse
                val family = record.string("kind") ?: return CatalogResult.InvalidResponse
                if (family != group.obj()?.string("kind") || facet != null && family != facet) return CatalogResult.InvalidResponse
                fun text(field: String) = (record[field] as? JsonPrimitive)?.takeIf { it.isString }?.content
                    ?.takeUnless { it.isBlank() || it == "null" }
                val id = text("id") ?: return CatalogResult.InvalidResponse
                val title = text("name") ?: return CatalogResult.InvalidResponse
                if (family == "open_trip") {
                    if (!validNotificationId(id)) return CatalogResult.InvalidResponse
                    items += OpenTripSearchItem(id, title)
                    continue
                }
                val slug = text("slug") ?: return CatalogResult.InvalidResponse
                if (slug == "." || slug == ".." || slug.any { it in "/?#\\" }) return CatalogResult.InvalidResponse
                if (category != null && text("type") != category) return CatalogResult.InvalidResponse
                items += when (family) {
                    "quest" -> QuestSearchItem(id, slug, title)
                    "article" -> CatalogEntry(id, slug, title, null, CatalogKind.STORY, null)
                    else -> searchEntry(record, kind) ?: return CatalogResult.InvalidResponse
                }
            }
        }
        // An older deployment may ignore page parameters. Never claim a total or repeat an unpaged response.
        if (rawPages == null && page == 1) return CatalogResult.Ready(CatalogSearchPage(items, 1, 1, null))
        val pages = rawPages.obj() ?: return CatalogResult.InvalidResponse
        fun number(field: String) = (pages[field] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
        val total = number("total") ?: return CatalogResult.InvalidResponse
        val count = number("total_pages") ?: return CatalogResult.InvalidResponse
        if (number("page") != page || number("per_page") != perPage || total < 0 ||
            (total == 0 && count !in 0..1) || (total > 0 && count != (total - 1) / perPage + 1) ||
            items.size > minOf(perPage, total) || (items.isEmpty() && page <= count && total > 0) ||
            (page > count && items.isNotEmpty())) return CatalogResult.InvalidResponse
        return CatalogResult.Ready(CatalogSearchPage(items, page, count, total))
    }

    private fun scopeMatches(body: JsonObject, scope: String?): Boolean {
        if (scope == null) return true
        val applied = (body["location_scope"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return false
        return validNotificationId(applied) && (!validNotificationId(scope) || scope == applied)
    }

    private fun searchEntry(hit: JsonObject, filter: CatalogKind?): CatalogEntry? {
        val kind = when (hit.string("kind")) {
            "location" -> CatalogKind.LOCATION
            "spot" -> CatalogKind.SPOT
            "collection" -> CatalogKind.COLLECTION
            else -> return null
        }
        if (filter != null && kind != filter) return null
        return readEntry(hit, kind, titleOverride = hit.string("name"), requiresLocations = false)?.copy(
            category = if (kind == CatalogKind.SPOT) hit.string("type")?.takeUnless { it == "null" } else null,
            locationName = (hit["breadcrumb"] as? JsonArray)
                ?.mapNotNull { it.obj()?.string("name")?.takeIf(String::isNotBlank) }
                ?.takeIf { it.isNotEmpty() }?.joinToString(" · "),
            locationLevel = if (kind == CatalogKind.LOCATION) hit.string("type") else null,
        )
    }

    override suspend fun search(
        query: String,
        locale: String,
        sort: SearchSort,
        category: String?,
        locationScope: String?,
        kind: CatalogKind?,
    ): CatalogResult<List<CatalogEntry>> {
        val trimmed = query.trim()
        if (searchKeywordLength(trimmed) < 3) return CatalogResult.Ready(emptyList())
        val kindParam = when (kind) {
            null -> ""
            CatalogKind.LOCATION -> "&kinds=location"
            CatalogKind.SPOT -> "&kinds=spot"
            CatalogKind.COLLECTION -> "&kinds=collection"
            else -> return CatalogResult.InvalidResponse
        }
        val scope = locationScope?.trim()
        val scopeParam = scope?.let {
            if (it.isEmpty()) return CatalogResult.InvalidResponse
            "&location_scope=" + it.encodeURLParameter()
        }.orEmpty()
        val categoryParam = category?.takeIf { it.isNotBlank() && (kind == null || kind == CatalogKind.SPOT) }
            ?.let { "&category=" + it.encodeURLParameter() }.orEmpty()
        val result = decode(
            "/search?q=" + trimmed.encodeURLParameter() +
                "&locale=" + localeParam(locale) +
                "&sort=" + sort.wireValue + categoryParam + scopeParam + kindParam,
        ) { data ->
            val body = data.obj() ?: return@decode null
            if (!scopeMatches(body, scope)) return@decode null
            val groups = body["groups"] as? JsonArray ?: return@decode null
            groups.flatMap { group ->
                val hits = group.obj()?.get("items") as? JsonArray ?: return@flatMap emptyList()
                hits.mapNotNull { hit -> hit.obj()?.let { searchEntry(it, kind) } }
            }
        }
        if (kind == CatalogKind.SPOT && !category.isNullOrBlank() && result is CatalogResult.Ready &&
            result.value.any { it.category != category }) return CatalogResult.InvalidResponse
        return if (result is CatalogResult.Ready) CatalogResult.Ready(withStoryLevels(withCommentTotals(result.value))) else result
    }

    override suspend fun searchLocations(query: String, locale: String): CatalogResult<List<CatalogEntry>> =
        search(query, locale, kind = CatalogKind.LOCATION)

    override suspend fun detail(item: CatalogEntry, locale: String): CatalogResult<CatalogEntry> {
        val segment = when (item.kind) {
            CatalogKind.LOCATION, CatalogKind.ITINERARY -> item.id
            CatalogKind.SPOT, CatalogKind.COLLECTION, CatalogKind.STORY -> item.slug
        }
        val prefix = when (item.kind) {
            CatalogKind.LOCATION -> "/locations/"
            CatalogKind.SPOT -> "/spots/"
            CatalogKind.COLLECTION -> "/collections/"
            CatalogKind.STORY -> "/content/"
            CatalogKind.ITINERARY -> "/itineraries/"
        }
        val query = if (item.kind == CatalogKind.ITINERARY) "" else "?locale=" + localeParam(locale)
        val result = decode(prefix + segment.encodeURLParameter() + query) { data ->
            val obj = data.obj() ?: return@decode null
            val main = readEntry(data, item.kind, locale = locale) ?: return@decode null
            val related = when (item.kind) {
                CatalogKind.SPOT -> (obj["nearby"] as? JsonArray)?.mapNotNull { readEntry(it, CatalogKind.SPOT) }.orEmpty()
                CatalogKind.COLLECTION -> (obj["members"] as? JsonArray)?.mapNotNull { member ->
                    val nested = member.obj() ?: return@mapNotNull null
                    val nestedKind = when (nested.string("target_type")) {
                        "spot" -> CatalogKind.SPOT
                        "itinerary" -> CatalogKind.ITINERARY
                        "article" -> CatalogKind.STORY
                        else -> return@mapNotNull null
                    }
                    val target = nested["target"] ?: return@mapNotNull null
                    if (nestedKind == CatalogKind.STORY && target.obj()?.string("slug").isNullOrBlank()) return@mapNotNull null
                    readEntry(target, nestedKind, titleOverride = target.obj()?.string("name"), requiresLocations = false, locale = locale)
                }.orEmpty()
                CatalogKind.STORY -> (obj["attachments"] as? JsonArray)?.mapNotNull { attachment ->
                    val value = attachment.obj() ?: return@mapNotNull null
                    val spotId = value.string("spot_id")?.takeIf { it.isNotBlank() && it != "null" }
                    val locationId = value.string("location_id")?.takeIf { it.isNotBlank() && it != "null" }
                    val id = spotId ?: locationId ?: return@mapNotNull null
                    if (spotId != null && locationId != null) return@mapNotNull null
                    // A cached attachment is only a lookup hint. Its old slug and label may be private now.
                    CatalogEntry(id, "", "", null, if (spotId != null) CatalogKind.SPOT else CatalogKind.LOCATION, null)
                }.orEmpty()
                else -> emptyList()
            }
            val stops = if (item.kind == CatalogKind.ITINERARY) readItineraryStops(obj, locale) ?: return@decode null else emptyList()
            main.copy(detailLoaded = true, related = related, itineraryStops = stops,
                itineraryDayTitles = if (main.isCurated) curatedDayTitles(obj, stops) else emptyMap(),
                locationName = main.locationName ?: item.locationName,
                visitNotes = if (item.kind == CatalogKind.SPOT) obj.string("visit_notes")?.takeUnless { it == "null" } else null,
                collections = if (item.kind == CatalogKind.SPOT) (obj["collections"] as? JsonArray)?.mapNotNull { appearance -> appearance.obj()?.get("collection")?.let { readEntry(it, CatalogKind.COLLECTION) } }.orEmpty() else emptyList(),
                bodyHtml = normalizeBodyImages(when (item.kind) {
                CatalogKind.STORY -> obj.string("body_html")
                CatalogKind.SPOT -> obj.string("story")
                CatalogKind.LOCATION -> obj.string("why_it_matters")
                CatalogKind.COLLECTION -> obj.string("intro")
                CatalogKind.ITINERARY -> null
            }))
        }
        if (result !is CatalogResult.Ready) return result
        if (item.kind == CatalogKind.ITINERARY) {
            // The itinerary endpoint supplies navigation identity/cover. Reuse the bounded public
            // card reader for localized Location/rating metadata, retaining stops if a card fails.
            val cards = withCommentTotals(publicSpotCards(result.value.itineraryStops.map { it.spot }, locale)).associateBy { it.id }
            return CatalogResult.Ready(result.value.copy(itineraryStops = result.value.itineraryStops.map {
                it.copy(spot = cards[it.spot.id] ?: it.spot)
            }))
        }
        // SpotCollectionSummary intentionally omits media. Resolve the cover from its public parent.
        val collections = result.value.collections.map { collection ->
            if (collection.coverUrl != null) collection else {
                when (val parent = decode("/collections/" + collection.slug.encodeURLParameter() +
                    "?locale=" + localeParam(locale)) { readEntry(it, CatalogKind.COLLECTION) }) {
                    is CatalogResult.Ready -> collection.copy(
                        coverUrl = parent.value.coverUrl,
                        photos = parent.value.photos,
                    )
                    else -> collection // An unavailable optional cover must not fail the Spot detail.
                }
            }
        }
        // Resolve only public targets and never show an unverified or stale attachment.
        val related = if (item.kind == CatalogKind.STORY) result.value.related.distinctBy { it.kind to it.id }.mapNotNull { attachment ->
            val prefix = if (attachment.kind == CatalogKind.LOCATION) "/locations/" else "/spots/"
            val path = prefix + attachment.id.encodeURLParameter() + "?locale=" + localeParam(locale)
            when (val parent = decode(path) { readEntry(it, attachment.kind) }) {
                is CatalogResult.Ready -> parent.value.takeIf { it.id == attachment.id }
                else -> null
            }
        } else result.value.related
        val enriched = withStoryLevels(withSpotLocations(listOf(result.value) + related, locale))
        return CatalogResult.Ready(enriched.first().copy(collections = collections, related = enriched.drop(1)))
    }

    /** Only names sent with this published route can label its visible days. */
    private fun curatedDayTitles(obj: JsonObject, stops: List<PublicItineraryStop>): Map<Int, String> {
        val days = obj["days"] as? JsonArray ?: return emptyMap()
        val visibleDays = stops.mapTo(mutableSetOf()) { it.day }
        return days.mapNotNull { item ->
            val day = item.obj() ?: return@mapNotNull null
            val number = (day["day"] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
                ?.takeIf { it in visibleDays } ?: return@mapNotNull null
            val title = (day["title"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
                ?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
            number to title
        }.toMap()
    }

    private fun readItineraryStops(obj: JsonObject, locale: String): List<PublicItineraryStop>? {
        val values = obj["stops"] as? JsonArray ?: return null
        val stops = values.map { element ->
            val stop = element.obj() ?: return null
            val id = stop.string("id")?.takeIf { it.isNotBlank() && it != "null" } ?: return null
            val spot = readEntry(stop["spot"] ?: return null, CatalogKind.SPOT, locale = locale) ?: return null
            if (spot.id != stop.string("spot_id")) return null
            val day = (stop["day"] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull?.takeIf { it >= 1 } ?: return null
            val position = (stop["position"] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull?.takeIf { it >= 0 } ?: return null
            val duration = stop["override_duration_min"]?.takeUnless { it is JsonNull }?.let {
                (it as? JsonPrimitive)?.takeUnless { value -> value.isString }?.intOrNull?.takeIf { value -> value >= 0 } ?: return null
            }
            fun text(key: String) = stop.string(key)?.takeUnless { it.isBlank() || it == "null" }
            PublicItineraryStop(id, spot, day, position, text("override_note"), text("override_tips"), duration,
                text("arrive_time"), text("travel_note"))
        }
        if (stops.distinctBy { it.id }.size != stops.size) return null
        return stops.sortedWith(compareBy(PublicItineraryStop::day, PublicItineraryStop::position))
    }

    /** Editorial author badges share the same bounded lookup as other traveler identities. */
    private suspend fun withStoryLevels(entries: List<CatalogEntry>): List<CatalogEntry> {
        val identities = TravelerAvatarIdentities(rest).read(entries.mapNotNull { it.story?.authorUsername })
        return entries.map { entry -> entry.copy(story = entry.story?.let { it.copy(authorLevel = identities[it.authorUsername]?.level) }) }
    }

    /** Home city and day-route cards use only summary fields, without ancestor or comment requests. */
    private suspend fun list(path: String, kind: CatalogKind, locale: String = "id",
        enrich: Boolean = true): CatalogResult<List<CatalogEntry>> {
        val result = decode(path) { data -> (data as? JsonArray)?.let { values ->
            val entries = values.map { readEntry(it, kind, locale = locale) }
            if (entries.any { it == null }) null else entries.filterNotNull()
        } }
        return if (enrich && result is CatalogResult.Ready) CatalogResult.Ready(withStoryLevels(withSpotLocations(result.value, locale))) else result
    }

    /** Resolve each distinct public Location once per result, never render UUIDs as place labels. */
    internal suspend fun withSpotLocations(entries: List<CatalogEntry>, locale: String): List<CatalogEntry> {
        val resolved = mutableMapOf<String, JsonObject?>()
        val names = entries.filter { it.kind == CatalogKind.SPOT && (it.locationName == null || it.detailLoaded && it.timezone == null) }
            .mapNotNull { it.locationId }.distinct().associateWith { id ->
                val trail = mutableListOf<String>()
                val visited = mutableSetOf<String>()
                var current: String? = id
                while (current != null && visited.add(current)) {
                    val key = current
                    if (!resolved.containsKey(key)) {
                        resolved[key] = when (val location = decode("/locations/" + key.encodeURLParameter() +
                            "?locale=" + localeParam(locale)) { it.obj() }) {
                            is CatalogResult.Ready -> {
                                // The UUID aggregate omits timezone; the by-slug public detail owns that field.
                                val slug = location.value.string("slug")
                                if ("timezone" !in location.value && !slug.isNullOrBlank() && slug != key &&
                                    entries.any { it.kind == CatalogKind.SPOT && it.detailLoaded && it.locationId == key }) {
                                    when (val detail = decode("/locations/" + slug.encodeURLParameter() + "?locale=" + localeParam(locale)) { it.obj() }) {
                                        is CatalogResult.Ready -> if (detail.value.string("id") == key) detail.value else location.value
                                        else -> location.value
                                    }
                                } else location.value
                            }
                            else -> null
                        }
                    }
                    val location = resolved[key] ?: break
                    location.string("name")?.takeIf { it.isNotBlank() && it != "null" }?.let(trail::add)
                    if (location.string("level") == "country") break
                    current = location.string("parent_id")?.takeUnless { it.isBlank() || it == "null" }
                }
                trail.takeIf { it.isNotEmpty() }?.joinToString(" · ")
            }
        val hydrated = entries.map { entry ->
            val ancestors = if (entry.kind == CatalogKind.LOCATION) locationAncestors(entry) { id ->
                if (!resolved.containsKey(id)) resolved[id] = readLocationObject(id, locale)
                resolved[id]
            } else entry.ancestors
            entry.copy(
            locationName = entry.locationName ?: names[entry.locationId],
            // Trip creation asserts the first Spot's own Location, never an ancestor or device zone.
            timezone = entry.timezone ?: if (entry.kind == CatalogKind.SPOT) resolved[entry.locationId]?.string("timezone")
                ?.takeUnless { it.isBlank() || it == "null" } else null,
            ancestors = ancestors,
        ) }
        return withCommentTotals(hydrated)
    }

    private suspend fun readLocationObject(id: String, locale: String): JsonObject? =
        when (val result = decode("/locations/" + id.encodeURLParameter() + "?locale=" + localeParam(locale)) { it.obj() }) {
            is CatalogResult.Ready -> result.value
            else -> null
        }

    private suspend fun locationAncestors(entry: CatalogEntry, read: suspend (String) -> JsonObject?): List<LocationAncestor> {
        val ancestors = mutableListOf<LocationAncestor>()
        val visited = mutableSetOf(entry.id)
        var parent = entry.parentLocationId.takeUnless { entry.locationLevel == "country" }
        while (parent != null && ancestors.size < 8 && visited.add(parent)) {
            val value = read(parent) ?: break
            if (value.string("id") != parent) break
            val name = value.string("name")?.takeUnless { it.isBlank() || it == "null" } ?: break
            val level = value.string("level")?.takeUnless { it.isBlank() || it == "null" } ?: break
            ancestors += LocationAncestor(parent, name, level)
            if (level == "country") break
            parent = value.string("parent_id")?.takeUnless { it.isBlank() || it == "null" }
        }
        return ancestors
    }

    /** Only distinct public stops are hydrated, with four requests at most in flight. */
    internal suspend fun publicSpotCards(entries: List<CatalogEntry>, locale: String): List<CatalogEntry> = coroutineScope {
        val limit = Semaphore(4)
        val cards = entries.distinctBy { it.id }.map { original -> async {
            limit.withPermit {
                val result = decode("/spots/${original.slug.encodeURLParameter()}?locale=${localeParam(locale)}") { readEntry(it,CatalogKind.SPOT) }
                when (result) {
                    is CatalogResult.Ready -> result.value.copy(title = original.title, geo = original.geo ?: result.value.geo,
                        coverUrl = result.value.coverUrl ?: original.coverUrl,
                        photos = result.value.photos.ifEmpty { original.photos })
                    else -> original
                }
            }
        } }.awaitAll()
        withSpotLocations(cards,locale)
    }

    /** One bounded counter read per public target family, without fetching comment threads. */
    internal suspend fun withCommentTotals(entries: List<CatalogEntry>): List<CatalogEntry> {
        val totals = mutableMapOf<Pair<CatalogKind,String>,Long>()
        val types = mapOf(CatalogKind.SPOT to "spot",CatalogKind.LOCATION to "location",CatalogKind.ITINERARY to "itinerary",CatalogKind.STORY to "content")
        val reader = AppsCommentTotals(rest)
        entries.filter { it.commentCount == null && it.kind in types }.groupBy { it.kind }.forEach { (kind,items) ->
            reader.read(types.getValue(kind),items.map { it.id }).forEach { (id,total) -> totals[kind to id] = total }
        }
        return entries.map { entry -> entry.copy(commentCount = entry.commentCount ?: totals[entry.kind to entry.id]) }
    }

    /** HTTP 200 with malformed envelope is an error, not an empty catalog. */
    private suspend fun <T> decode(path: String, project: (JsonElement) -> T?): CatalogResult<T> = when (val result = readEnvelope(path)) {
        is CatalogResult.Ready -> project(result.value.getValue("data"))?.let { CatalogResult.Ready(it) } ?: CatalogResult.InvalidResponse
        is CatalogResult.HttpError -> result
        CatalogResult.InvalidResponse -> CatalogResult.InvalidResponse
        is CatalogResult.Maintenance -> result
        CatalogResult.NetworkError -> CatalogResult.NetworkError
    }
    /** Preserves canonical failure metadata through catalog reads without exposing diagnostic messages. */
    private suspend fun readEnvelope(path: String): CatalogResult<JsonObject> = when (val result = rest.execute(RestMethod.GET, "/api/apps/v1$path")) {
        is ApiOutcome.Success -> {
            val envelope = runCatching { json.parseToJsonElement(result.responseBody).obj() }.getOrNull()
            if (envelope == null || envelope["meta"].obj()?.string("code").isNullOrBlank() || !envelope.isAppsSuccessEnvelope() || !envelope.containsKey("data")) CatalogResult.InvalidResponse
            else CatalogResult.Ready(envelope)
        }
        is ApiOutcome.Unavailable -> CatalogResult.Maintenance(result.retryAfterSeconds)
        is ApiOutcome.HttpFailure -> CatalogResult.HttpError(result.status, result.retryAfterSeconds,
            result.code ?: canonicalAppsFailureCode(result.jsonErrorBody, result.status))
        ApiOutcome.NetworkFailure -> CatalogResult.NetworkError
    }

    /** The already authorized For-You projection must not be refetched anonymously by its reserved slug. */
    internal fun readRecommendation(element: JsonElement): CatalogEntry? {
        val value = element.obj() ?: return null
        val entry = readEntry(element, CatalogKind.COLLECTION) ?: return null
        val members = value["members"] as? JsonArray ?: return null
        val related = members.map { member ->
            val item = member.obj() ?: return null
            val kind = when (item.string("target_type")) { "spot" -> CatalogKind.SPOT; "itinerary" -> CatalogKind.ITINERARY; else -> return null }
            val target = item["target"] ?: return null
            readEntry(target, kind, titleOverride = target.obj()?.string("name"), requiresLocations = false) ?: return null
        }
        return entry.copy(bodyHtml = normalizeBodyImages(value.string("intro")), related = related, detailLoaded = true)
    }

    /** Internal reuse for authed saved Spot projection. */
    internal fun readSavedSpot(element: JsonElement): CatalogEntry? = readEntry(element, CatalogKind.SPOT)

    /** Retains canonical entity coverage while Spot and Location keep their own scalar identities. */
    private fun readEntry(element: JsonElement, kind: CatalogKind, titleOverride: String? = null, requiresLocations: Boolean = true,
        locale: String = "id"): CatalogEntry? {
        val obj = element.obj() ?: return null
        val id = obj.string("id")?.takeIf { it.isNotBlank() } ?: return null
        val title = (titleOverride ?: obj.string(if (kind == CatalogKind.COLLECTION || kind == CatalogKind.STORY || kind == CatalogKind.ITINERARY) "title" else "name"))
            ?.takeIf { it.isNotBlank() } ?: return null
        val slug = obj.string("slug") ?: obj.string("public_slug") ?: id
        val locations = if (requiresLocations && kind in setOf(CatalogKind.COLLECTION, CatalogKind.STORY, CatalogKind.ITINERARY))
            runCatching { obj.readLocations() }.getOrNull() ?: return null else emptyList()
        val subtitle = when (kind) {
            CatalogKind.SPOT -> obj.string("why_snippet")
            CatalogKind.STORY -> obj.string("snippet")
            CatalogKind.COLLECTION -> null  // intro is sanitized HTML, not plain-text card copy
            CatalogKind.LOCATION -> obj.string("level")
            CatalogKind.ITINERARY -> obj.string("description")
        }
        val copy = if (kind == CatalogKind.ITINERARY && obj.string("source") == "curated" && subtitle != null)
            localizedCuratedCopy(title, subtitle, locale) else title to subtitle
        val entry = CatalogEntry(id, slug, copy.first, copy.second, kind,
            mediaUrl(obj["cover_hero_image"] ?: obj["cover_image"]), locations = locations)
        return readEntryMetadata(entry, obj)
    }

    /** Optional display metadata never supplies or replaces an entity's canonical coverage. */
    private fun readEntryMetadata(entry: CatalogEntry, obj: JsonObject): CatalogEntry {
        val kind = entry.kind
        val title = entry.title
        val previews = (obj["preview_images"] as? JsonArray).orEmpty().mapNotNull { asset ->
            val photo = catalogMediaPhoto(asset, rest, title) ?: return@mapNotNull null
            if (kind != CatalogKind.COLLECTION) return@mapNotNull photo
            val variants = asset.obj()?.get("variants").obj()
            val thumbnail = listOf("small", "thumb").firstNotNullOfOrNull { size ->
                rest.resolveMediaUrl(variants?.get(size).obj()?.string("url"))
            }
            if (thumbnail == null) photo else photo.copy(url = thumbnail)
        }.distinctBy { it.url }.take(if (kind == CatalogKind.COLLECTION) 3 else 4)
        return entry.copy(
            isCurated = kind == CatalogKind.ITINERARY && obj.string("source") == "curated",
            allowClone = if (kind == CatalogKind.ITINERARY) (obj["allow_clone"] as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull else null,
            commentCount = (obj["comment_count"] as? JsonPrimitive)?.takeUnless { it.isString }?.content?.toLongOrNull()?.takeIf { it >= 0 },
            itineraryDays = (obj["day_count"] as? JsonPrimitive)?.content?.toIntOrNull()?.takeIf { it >= 0 },
            spotCount = (when (kind) {
                CatalogKind.LOCATION -> obj["counts"].obj()?.get("spots")
                CatalogKind.COLLECTION -> obj["spot_count"]
                CatalogKind.ITINERARY -> obj["stop_count"]
                else -> null
            } as? JsonPrimitive)?.takeUnless { it.isString }?.content?.toIntOrNull()?.takeIf { it >= 0 },
            memberCount = if (kind == CatalogKind.COLLECTION) (obj["member_count"] as? JsonPrimitive)
                ?.takeUnless { it.isString }?.intOrNull?.takeIf { it >= 0 } else null,
            previewUrls = previews.map { it.url },
            previewPhotos = previews,
            locationId = obj.string("location_id")?.takeUnless { it.isBlank() || it == "null" },
            timezone = if (kind == CatalogKind.LOCATION) obj.string("timezone")?.takeUnless { it.isBlank() || it == "null" } else null,
            locationLevel = if (kind == CatalogKind.LOCATION) obj.string("level") else null,
            parentLocationId = if (kind == CatalogKind.LOCATION) obj.string("parent_id")?.takeUnless { it.isBlank() || it == "null" } else null,
            visitMinutes = (obj["typical_duration_min"] as? JsonPrimitive)?.takeUnless { it.isString }?.content?.toIntOrNull()?.takeIf { it > 0 },
            tags = if (kind == CatalogKind.SPOT) (obj["tags"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { tag -> tag.isString }?.content?.takeIf(String::isNotBlank) }.orEmpty() else emptyList(),
            geo = readGeo(obj["geo"]),
            aiReference = readAiReference(obj["reference_rating"]),
            photos = (listOfNotNull(obj["cover_hero_image"] ?: obj["cover_image"]) + ((obj["media"] as? JsonArray)?.toList().orEmpty()))
                .filter { it.obj()?.string("kind") in listOf(null, "image") }.mapNotNull { asset -> catalogMediaPhoto(asset, rest, title) }
                .distinctBy { it.assetId ?: it.url }.distinctBy { it.url },
            story = if (kind == CatalogKind.STORY) StoryMetadata(
                obj["author"].obj()?.string("username"), obj.string("published_at")?.takeUnless { it == "null" },
                (obj["reading_time_minutes"] as? JsonPrimitive)?.content?.toIntOrNull()?.takeIf { it >= 1 },
                (obj["tags"] as? JsonArray)?.mapNotNull { tag -> tag.obj()?.string("label") ?: tag.obj()?.string("name") ?: tag.obj()?.string("slug") }.orEmpty(),
                authorAvatarUrl = rest.resolveMediaUrl(obj["author"].obj()?.string("avatar_url"))) else null,
            categorySlug = if (kind == CatalogKind.SPOT) obj.string("category_slug") else null,
            category = when (kind) {
                CatalogKind.SPOT -> obj.string("category_label") ?: obj.string("category_slug")
                CatalogKind.STORY -> obj.string("type")
                else -> null
            },
        )
    }

    private fun normalizeBodyImages(html: String?): String? = html?.let { body ->
        Regex("""(<img\b[^>]*?\bsrc\s*=\s*)(["'])(.*?)\2""", RegexOption.IGNORE_CASE).replace(body) { match ->
            val url = rest.resolveMediaUrl(match.groupValues[3]) ?: ""
            match.groupValues[1] + match.groupValues[2] + url + match.groupValues[2]
        }
    }

    /** Use authorized responsive descriptor URLs only; never build provider storage keys. */
    private fun mediaUrl(asset: JsonElement?): String? {
        return catalogMediaPhoto(asset, rest, "")?.url
    }

    /**
     * Read the public AI provisional reference only. Suppression never leaks a
     * score and a missing/unsupported origin must not appear as human rating.
     */
    private fun readAiReference(value: JsonElement?): AiReferenceRating? {
        val reference = value.obj() ?: return null
        if (reference.string("origin") != "ai") return null
        val suppressed = (reference["suppressed"] as? JsonPrimitive)?.booleanOrNull ?: true
        val score = (reference["score"] as? JsonPrimitive)?.doubleOrNull
            ?.takeIf { it.isFinite() && it in 0.0..5.0 }
        return AiReferenceRating(
            score = if (suppressed) null else score,
            suppressed = suppressed,
        )
    }

    /** Only server-issued geo can drive real markers; reject invalid coordinates. */
    private fun readGeo(value: JsonElement?): GeoPoint? {
        val data = value.obj() ?: return null
        val latitude = (data["lat"] as? JsonPrimitive)?.doubleOrNull ?: return null
        val longitude = (data["lng"] as? JsonPrimitive)?.doubleOrNull ?: return null
        if (!latitude.isFinite() || !longitude.isFinite() || latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
        return GeoPoint(latitude, longitude)
    }

    private fun localeParam(locale: String) = if (locale == "en") "en" else "id"
}

private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
private fun JsonObject.markerText(key: String): String? =
    (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }

private val markerKey = Regex("[a-z0-9-]{1,64}")

private fun JsonObject.markerStyle(): SpotMarkerStyle? {
    val key = markerText("marker_icon_key")?.takeIf(markerKey::matches)
    val color = markerText("marker_color")?.takeIf { SpotMarkerStyle.validColor(it) }
    return if (key == null && color == null) null else SpotMarkerStyle(key, color)
}

private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.content
