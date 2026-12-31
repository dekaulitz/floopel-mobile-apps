package com.floopel.feature.traveler.data.repository

import com.floopel.feature.traveler.core.network.FloopelRestClient
import com.floopel.feature.traveler.core.network.RestMethod
import com.floopel.feature.traveler.data.remote.validAppsId
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerFeedRepository
import com.floopel.feature.traveler.domain.repository.TravelerFollowRepository
import io.ktor.http.encodeURLParameter
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.json.*
import kotlin.time.Instant

/**
 * Development-only integration for the Apps 5.10 projection. Reads use the
 * authenticated follow transport, never public catalog pages or locally inferred follow dates.
 */
internal class NativeTravelerFeedApi(
    private val follow: NativeFollowApi,
    private val rest: FloopelRestClient,
    private val storyLimit: Int = 20,
) : TravelerFeedRepository, TravelerFollowRepository by follow {
    init { require(storyLimit in 1..20) }
    override suspend fun feed(kind: FeedKind?, cursor: String?, limit: Int): CatalogResult<FriendPage<FriendPost>> {
        if (limit !in 1..20) return CatalogResult.InvalidResponse
        val filter = when (kind) {
            null -> "all"
            FeedKind.ITINERARY -> "itinerary"
            FeedKind.OPEN_TRIP -> "open_trip"
        }
        return page("/feed?kind=$filter&limit=$limit", cursor, "FOLLOW_FEED", limit) { item ->
            post(item).also { require(kind == null || it.kind == kind) }
        }
    }

    override suspend fun storyAuthors(cursor: String?) =
        page("/stories?limit=$storyLimit", cursor, "FOLLOW_STORIES", storyLimit) { item ->
            val count = item.getValue("story_count").jsonPrimitive
            val unseen = item.getValue("has_unseen").jsonPrimitive
            require(!count.isString && count.int > 0 && !unseen.isString)
            StoryAuthor(author(item, item.id("author_ref")), count.int, unseen.boolean,
                Instant.parse(item.text("latest_published_at")))
        }

    override suspend fun storyItems(authorRef: String, cursor: String?): CatalogResult<FriendPage<FriendPost>> {
        if (!validAppsId(authorRef)) return CatalogResult.InvalidResponse
        return page("/stories/${authorRef.encodeURLPathPart()}?limit=$storyLimit", cursor, "FOLLOW_STORY_ITEMS", storyLimit) { item ->
            post(item, authorRef)
        }
    }

    override suspend fun seen(kind: FeedKind, publicationId: String): CatalogResult<Unit> {
        if (!validAppsId(publicationId)) return CatalogResult.InvalidResponse
        return follow.request("/stories/items/${publicationId.encodeURLPathPart()}/seen", "FOLLOW_STORY_SEEN",
            RestMethod.PUT) { envelope ->
            val receipt = envelope.getValue("data").jsonObject
            require(receipt.id("publication_ref") == publicationId)
            Instant.parse(receipt.text("seen_at"))
            Unit
        }
    }

    private suspend fun <T> page(path: String, cursor: String?, code: String, limit: Int,
        decode: (JsonObject) -> T): CatalogResult<FriendPage<T>> {
        if (cursor != null && !cursor.validCursor()) return CatalogResult.InvalidResponse
        val query = cursor?.let { "&cursor=" + it.encodeURLParameter() }.orEmpty()
        return follow.request(path + query, code) { envelope ->
            val data = envelope.getValue("data").jsonObject
            // Apps 5.10 puts the continuation in data, not meta.pagination.
            require("next_cursor" !in envelope.getValue("meta").jsonObject)
            val next = data.nullableText("next_cursor")
            require(next == null || (next.validCursor() && next != cursor))
            val items = data.getValue("items").jsonArray
            require(items.size <= limit && (items.isNotEmpty() || next == null))
            FriendPage(items.map { decode(it.jsonObject) }, next)
        }
    }

    private fun author(item: JsonObject, ref: String): FriendAccount {
        val person = item.getValue("author").jsonObject
        val username = person.identifier("username")
        require(!username.startsWith('@'))
        return FriendAccount(ref, username, person.nullableText("display_name") ?: username,
            rest.resolveMediaUrl(person.nullableText("avatar_url")))
    }

    private fun post(item: JsonObject, expectedAuthor: String? = null): FriendPost {
        val kind = when (item.text("kind")) {
            "itinerary" -> FeedKind.ITINERARY
            "open_trip" -> FeedKind.OPEN_TRIP
            else -> error("Unsupported activity")
        }
        // Never promote an explicitly restricted item, even on a malformed successful page.
        require("visibility" !in item)
        val target = item.getValue("target").jsonObject
        require(target.size == 1)
        val destination = when (kind) {
            FeedKind.ITINERARY -> target.identifier("slug").also { require("trip_date" !in item) }
            FeedKind.OPEN_TRIP -> target.id("trip_id")
        }
        val tripDate = if (kind == FeedKind.OPEN_TRIP) item.text("trip_date").also { require(validTripDate(it)) } else null
        val ref = item.id("author_ref")
        if (expectedAuthor != null) require(ref == expectedAuthor)
        // Keep server order and publication_ref across edits, including story playback and seen state.
        val dateField = if (kind == FeedKind.ITINERARY && "first_published_at" in item) "first_published_at" else "published_at"
        val published = Instant.parse(item.text(dateField))
        val title = item.text("title")
        val seen = item.nullableText("seen_at")?.let { Instant.parse(it) } != null
        return FriendPost(item.id("publication_ref"), kind, author(item, ref), destination,
            title, published, place = item.nullableText("place").orEmpty(),
            details = item.nullableText("details").orEmpty(), badge = item.nullableText("badge").orEmpty(),
            summary = item.nullableText("summary"), cover = catalogMediaPhoto(item.getValue("cover_image"), rest, title)?.url,
            seen = seen, tripDate = tripDate)
    }

    private fun String.validCursor() = length in 1..4096 && all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '_' }
    private fun safe(value: String) = value.isNotBlank() && value.length <= 256 && value !in setOf(".", "..") &&
        value.none { it.isWhitespace() || it.isISOControl() || it in "/\\?#%" }
    private fun JsonObject.text(field: String) = getValue(field).jsonPrimitive
        .also { require(it.isString && it.content.isNotBlank()) }.content
    private fun JsonObject.nullableText(field: String) = getValue(field).takeUnless { it is JsonNull }?.let { text(field) }
    private fun JsonObject.id(field: String) = text(field).also { require(validAppsId(it)) }
    private fun JsonObject.identifier(field: String) = text(field).also { require(safe(it)) }
}
