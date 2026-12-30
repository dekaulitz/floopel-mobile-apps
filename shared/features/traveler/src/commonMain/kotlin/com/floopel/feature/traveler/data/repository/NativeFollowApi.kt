package com.floopel.feature.traveler.data.repository

import com.floopel.feature.traveler.core.network.*
import com.floopel.feature.traveler.data.dto.AppsMetaDto
import com.floopel.feature.traveler.data.remote.canonicalAppsFailureCode
import com.floopel.feature.traveler.data.remote.isAppsSuccessEnvelope
import com.floopel.feature.traveler.data.remote.requireCanonical
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerFollowRepository
import com.floopel.feature.traveler.domain.repository.TravelerHit
import com.floopel.feature.traveler.domain.repository.TravelerHits
import io.ktor.http.encodeURLParameter
import com.floopel.feature.traveler.feature.auth.TravelerSession
import io.ktor.http.encodeURLPathPart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.*
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** Apps 5.9. Private reads and writes use the native session. The server resolves each direction. */
internal class NativeFollowApi(
    private val rest: FloopelRestClient,
    private val session: TravelerSession,
    private val pageSize: Int = 20,
) : TravelerFollowRepository {
    private val requests = NativeAuthorizedRequests(rest, session)
    private data class Recipient(val owner: Long, val ref: String)
    private val sendLimits = MutableStateFlow<Map<Recipient, Instant>>(emptyMap())
    private val json = Json { ignoreUnknownKeys = true }
    init { require(pageSize in 1..100) }

    override suspend fun totals(): CatalogResult<FollowStats> = request("/summary", "FOLLOW_SUMMARY") { envelope ->
        val data = envelope.getValue("data").jsonObject
        FollowStats(data.count("followers"), data.count("following"), data.count("incoming"), data.count("outgoing"))
    }

    override suspend fun relation(username: String): CatalogResult<PublicFollow> {
        if (!validUsername(username)) return CatalogResult.InvalidResponse
        val owner = session.identityGeneration
        return request("/profiles/" + username.encodeURLPathPart(), "FOLLOW_STATE") { envelope ->
            val data = envelope.getValue("data").jsonObject
            fun direction(field: String): FollowDirection? {
                val value = data.getValue(field).takeUnless { it is JsonNull }?.jsonObject ?: return null
                return FollowDirection(value.id("request_id"), when (value.text("status")) {
                    "active" -> FollowState.FOLLOWING
                    "pending" -> FollowState.PENDING
                    else -> error("Invalid follow direction")
                })
            }
            val outgoing = direction("outgoing")
            val incoming = direction("incoming")
            require(outgoing == null || outgoing.requestId != incoming?.requestId)
            val canRequest = data.getValue("can_request").jsonPrimitive.also { require(!it.isString) }.boolean
            require(outgoing == null || !canRequest)
            val target = data.id("target_ref")
            val until = sendLimits.value[Recipient(owner, target)]?.takeIf { it > Clock.System.now() }
            PublicFollow(FriendAccount(target, username, username), null,
                outgoing?.state ?: FollowState.NONE, relationId = outgoing?.requestId, canRequest = canRequest,
                retryAt = until, incoming = incoming)
        }
    }

    override suspend fun people(list: FriendList, cursor: String?): CatalogResult<FriendPage<FollowRow>> {
        val page = if (cursor == null) 1 else cursor.toIntOrNull()?.takeIf { it in 1..100000 }
            ?: return CatalogResult.InvalidResponse
        val name = when (list) {
            FriendList.FOLLOWERS -> "followers"
            FriendList.FOLLOWING -> "following"
            FriendList.INCOMING -> "incoming"
            FriendList.SENT -> "outgoing"
            FriendList.BLOCKED -> "blocked"
            FriendList.SUSPENDED -> "suspended"
            FriendList.PREFERENCES -> return CatalogResult.InvalidResponse
        }
        val direction = when (list) {
            FriendList.SUSPENDED -> null
            FriendList.FOLLOWING, FriendList.SENT -> "outgoing"
            else -> "incoming"
        }
        val status = when (list) {
            FriendList.BLOCKED, FriendList.SUSPENDED -> name
            FriendList.INCOMING, FriendList.SENT -> "pending"
            else -> "active"
        }
        return request("/lists/$name?page=$page&per_page=$pageSize", "FOLLOW_LIST") { envelope ->
            val meta = envelope.getValue("meta").jsonObject.getValue("pagination").jsonObject
            require(meta.count("page") == page && meta.count("per_page") == pageSize)
            val pages = meta.count("total_pages")
            val data = envelope.getValue("data").jsonArray
            require(data.size <= pageSize && data.size <= meta.count("total"))
            val rows = data.map { item ->
                val row = item.jsonObject
                val actual = row.text("direction")
                require(actual in setOf("incoming", "outgoing") && (direction == null || actual == direction))
                require(row.text("status") == status)
                val id = row.id("request_id")
                val projection = row.getValue("person")
                if (list == FriendList.SUSPENDED) return@map FollowRow(id, null, suspendedIncoming = actual == "incoming")
                if (projection is JsonNull) return@map FollowRow(id, null)
                val person = projection.jsonObject
                val username = person.text("username").also { require(validUsername(it)) }
                val nameLabel = person.optional("display_name") ?: username
                val avatar = rest.resolveMediaUrl(person.optional("avatar_url"))
                // A list row is keyed by request_id. It is never a target_ref for a new request.
                FollowRow(id, FriendAccount(id, username, nameLabel, avatar),
                    createdAt = Instant.parse(row.text("created_at")))
            }
            require(rows.distinctBy { it.id }.size == rows.size)
            FriendPage(rows, if (page < pages && page < 100000) (page + 1).toString() else null)
        }
    }

    override suspend fun change(person: FriendAccount?, relationId: String?, action: FriendAction,
        operation: String): CatalogResult<Unit> {
        if (!uuid(operation)) return CatalogResult.InvalidResponse
        if (action == FriendAction.REQUEST) {
            if (person == null || relationId != null || !uuid(person.id) || !validUsername(person.username)) return CatalogResult.InvalidResponse
            val body = buildJsonObject { put("target_ref", person.id); put("username", person.username) }
            // The server enforces sender-wide quotas on every new target. A 429 does not
            // disclose which limit fired, so only suppress repeats for this recipient.
            val recipient = Recipient(session.identityGeneration, person.id)
            val now = Clock.System.now()
            sendLimits.update { limits -> limits.filter { it.key.owner == recipient.owner && it.value > now } }
            sendLimits.value[recipient]?.let { until ->
                val seconds = ((until - now).inWholeMilliseconds + 999) / 1000
                return CatalogResult.HttpError(429, seconds.coerceAtLeast(1), "RATE_LIMITED")
            }
            val result = request("/requests", "FOLLOW_CREATE", RestMethod.POST, body, operation) {
                receipt(it, null, "pending")
            }
            if (result is CatalogResult.HttpError && result.status == 429 && recipient.owner == session.identityGeneration) {
                result.retryAfterSeconds?.let { seconds ->
                    val until = Clock.System.now() + seconds.seconds
                    sendLimits.update { it + (recipient to maxOf(until, it[recipient] ?: until)) }
                }
            }
            return result
        }
        if (relationId == null || !uuid(relationId)) return CatalogResult.InvalidResponse
        val transition = when (action) {
            FriendAction.CANCEL -> "cancel"
            FriendAction.APPROVE -> "accept"
            FriendAction.DECLINE -> "reject"
            FriendAction.UNFOLLOW -> "unfollow"
            FriendAction.REMOVE -> "remove"
            FriendAction.BLOCK -> "block"
            FriendAction.UNBLOCK -> "unblock"
            else -> return CatalogResult.InvalidResponse
        }
        val body = buildJsonObject { put("action", transition) }
        return request("/requests/$relationId", "FOLLOW_TRANSITION", RestMethod.PUT, body, operation) {
            receipt(it, relationId, when (action) {
                FriendAction.APPROVE -> "active"
                FriendAction.BLOCK -> "blocked"
                else -> "closed"
            })
        }
    }

    private fun receipt(envelope: JsonObject, expected: String?, status: String) {
        val data = envelope.getValue("data").jsonObject
        val id = data.id("request_id")
        require(expected == null || id == expected)
        require(data.text("status") == status)
        Instant.parse(data.text("changed_at"))
    }

    internal suspend fun searchTravelers(query: String, page: Int): CatalogResult<TravelerHits> {
        val q = query.trim()
        if (searchKeywordLength(q.removePrefix("@")) !in 3..100 || page !in 1..100000) return CatalogResult.InvalidResponse
        val path = "/travelers/search?q=${q.encodeURLParameter()}&page=$page&per_page=$pageSize"
        return mobile(path, "TRAVELER_SEARCH", RestMethod.GET, null, null) { envelope ->
            val pagination = envelope.getValue("meta").jsonObject.getValue("pagination").jsonObject
            require(pagination.count("page") == page && pagination.count("per_page") == pageSize)
            val pages = pagination.count("total_pages")
            val items = envelope.getValue("data").jsonArray
            require(items.size <= pageSize && items.size <= pagination.count("total"))
            val rows = items.map { raw ->
                val item = raw.jsonObject
                val username = item.text("username").also { require(validUsername(it) && !it.startsWith('@')) }
                TravelerHit(username, item.optional("display_name") ?: username,
                    rest.resolveMediaUrl(item.optional("avatar_url")),
                    item["followers_count"]?.takeUnless { it is JsonNull }?.let { item.count("followers_count") })
            }
            require(rows.distinctBy { it.username.lowercase() }.size == rows.size)
            TravelerHits(rows, (page + 1).takeIf { page < pages && page < 100000 && rows.isNotEmpty() })
        }
    }

    internal suspend fun <T> request(path: String, code: String, method: RestMethod = RestMethod.GET,
        body: JsonObject? = null, key: String? = null, decode: (JsonObject) -> T): CatalogResult<T> =
        mobile("/follows$path", code, method, body, key, decode)

    private suspend fun <T> mobile(path: String, code: String, method: RestMethod,
        body: JsonObject?, key: String?, decode: (JsonObject) -> T): CatalogResult<T> {
        val headers = buildMap {
            key?.let { put("Idempotency-Key", it) }
            if (method == RestMethod.GET) {
                put("Accept-Language", session.currentLanguage)
                put("Cache-Control", "no-store")
            }
        }
        // Apps 5.9 can limit new requests for up to seven days. Other operations stay available.
        val sending = method == RestMethod.POST
        val owner = session.identityGeneration
        val outcome = requests.execute(method, "/api/apps/v1/mobile$path", body?.toString(), headers,
            expectedGeneration = owner, rateLimit = if (sending) RateLimit.OPERATION else RateLimit.SESSION)
        return when (outcome) {
            is ApiOutcome.Success -> try {
                require(outcome.status == if (method == RestMethod.POST) 201 else 200)
                val envelope = json.parseToJsonElement(outcome.responseBody).jsonObject
                val meta = json.decodeFromJsonElement<AppsMetaDto>(envelope.getValue("meta"))
                meta.requireCanonical()
                require(envelope.isAppsSuccessEnvelope() && meta.code == code)
                CatalogResult.Ready(decode(envelope))
            } catch (_: IllegalArgumentException) { CatalogResult.InvalidResponse }
              catch (_: IllegalStateException) { CatalogResult.InvalidResponse }
              catch (_: NoSuchElementException) { CatalogResult.InvalidResponse }
            is ApiOutcome.HttpFailure -> CatalogResult.HttpError(outcome.status, outcome.retryAfterSeconds,
                outcome.code ?: canonicalAppsFailureCode(outcome.jsonErrorBody, outcome.status))
            is ApiOutcome.Unavailable -> CatalogResult.Maintenance(outcome.retryAfterSeconds)
            ApiOutcome.NetworkFailure -> CatalogResult.NetworkError
        }
    }

    private fun validUsername(name: String) = name.isNotBlank() && name !in setOf(".", "..") &&
        name.none { it.isWhitespace() || it.isISOControl() || it in "/\\?#%" }
    @OptIn(ExperimentalUuidApi::class)
    private fun uuid(value: String) = value.length == 36 && runCatching { Uuid.parse(value) }.isSuccess
    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.also { require(it.isString) }.content.also { require(it.isNotBlank()) }
    private fun JsonObject.optional(key: String) = getValue(key).takeUnless { it is JsonNull }?.let { text(key) }
    private fun JsonObject.id(key: String) = text(key).also { require(uuid(it)) }
    private fun JsonObject.count(key: String) = getValue(key).jsonPrimitive.also { require(!it.isString) }.int.also { require(it >= 0) }
}
