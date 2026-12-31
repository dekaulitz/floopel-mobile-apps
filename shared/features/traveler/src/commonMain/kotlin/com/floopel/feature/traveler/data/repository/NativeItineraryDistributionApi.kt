package com.floopel.feature.traveler.data.repository

import com.floopel.feature.traveler.data.remote.isAppsSuccessEnvelope

import com.floopel.feature.traveler.core.network.*
import com.floopel.feature.traveler.feature.auth.*

import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import com.floopel.feature.traveler.feature.auth.TravelerSession
import io.ktor.http.Url
import io.ktor.http.encodeURLPathPart
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*
import com.floopel.feature.traveler.data.remote.canonicalAppsFailureCode
import com.floopel.feature.traveler.data.remote.canonicalAppsFailureIssues
import kotlin.time.Clock

private val ShareLinkDefiniteRejections = setOf(400, 401, 403, 404, 422, 429)
private val ShareLinkPath = Regex("/(?:id|en)/shared-itineraries/[A-Za-z0-9_-]{32,256}")

private val DraftToken = Regex("[0-9a-f]{64}")
private val OperationKey = Regex("[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")

/** Owner-only publication, sharing, media and history. Writes require an explicit action. */
internal class NativeItineraryDistributionApi(private val rest: FloopelRestClient, private val session: TravelerSession,
    private val recovery: TripRecoveryStore? = null,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val mediaUploads: NativeMediaUploads? = null) : TravelerItineraryDistributionRepository {
    private val http = NativeAuthorizedRequests(rest, session)
    private val json = Json { ignoreUnknownKeys = true }
    private val journal = recovery?.let { NativeCommandJournal(http, session, it, now) }
    override suspend fun pendingPublication(id: String): CatalogResult<ItineraryPublicationReview?> {
        val actor = actor()
        if (actor !is CatalogResult.Ready) return actor.failure()
        return runCatching {
            val record = recovery?.read()?.let { json.parseToJsonElement(it).jsonObject }
            if (record == null || record.text("profile_id") != actor.value || record.text("path") != path(id) + "/publish") CatalogResult.Ready(null)
            else {
                val body = json.parseToJsonElement(record.text("body")).jsonObject
                CatalogResult.Ready(ItineraryPublicationReview(body.text("expected_updated_at"), body.flag("allow_clone"),
                    body.flag("public_note_reviewed"), body.flag("pii_acknowledged")))
            }
        }.getOrElse { CatalogResult.InvalidResponse }
    }
    override suspend fun read(id: String) = request(RestMethod.GET, path(id), decode = ::distribution)

    override suspend fun versions(id: String, page: Int): CatalogResult<PublicVersionPage> {
        if (page <= 0 || id.isBlank()) return CatalogResult.HttpError(422)
        val route = "/api/apps/v1" + path(id) + "/versions?page=$page&per_page=20"
        return decode(http.execute(RestMethod.GET, route, expectedGeneration = session.identityGeneration),
            setOf(200), "ITINERARY_VERSIONS", envelopeReader = true) { envelope ->
            val obj = envelope.jsonObject
            val pagination = obj.getValue("meta").jsonObject.getValue("pagination").jsonObject
            val count = requireNotNull(pagination.number("total")).also { require(it >= 0) }
            val pages = requireNotNull(pagination.number("total_pages")).also { require(it >= 0) }
            require(pagination.number("page") == page && pagination.number("per_page") == 20)
            val items = obj.getValue("data").jsonArray.map { it.jsonObject.versionRow(id) }
            require(items.size <= minOf(count, 20) && items.distinctBy { it.publicationId }.size == items.size)
            require(if (count == 0) items.isEmpty() && page == 1 else pages >= page && items.isNotEmpty())
            PublicVersionPage(items, page, count, pages)
        }
    }

    private fun JsonObject.versionRow(id: String) = PublicVersion(
        id, text("publication_id").also { require(it.isNotBlank()) },
        requireNotNull(number("publication_version")).also { require(it > 0) },
        kotlin.time.Instant.parse(text("published_at")), text("title"),
        requireNotNull(number("stop_count")).also { require(it >= 0) }, flag("is_current"),
    )

    private fun versionPath(id: String, publicationId: String) =
        "/api/apps/v1" + path(id) + "/versions/" + publicationId.encodeURLPathPart()

    override suspend fun version(id: String, publicationId: String): CatalogResult<PublicVersionPreview> {
        if (id.isBlank() || publicationId.isBlank() || publicationId in setOf(".", "..")) return CatalogResult.HttpError(422)
        return decode(http.execute(RestMethod.GET, versionPath(id, publicationId), expectedGeneration = session.identityGeneration),
            setOf(200), "ITINERARY_VERSION") { element ->
            val obj = element.jsonObject
            val item = obj.versionRow(id)
            require(item.publicationId == publicationId)
            val days = obj.getValue("days").jsonArray.map { day ->
                val row = day.jsonObject
                requireNotNull(row.number("day")).also { require(it > 0) } to row.text("title")
            }
            val stops = obj.publicStops()
            require(days.distinctBy { it.first }.size == days.size && stops.size == item.stopCount)
            require(stops.distinctBy { it.id }.size == stops.size)
            val token = obj.text("draft_token").also { require(DraftToken.matches(it)) }
            PublicVersionPreview(item, obj.text("description"), days.toMap(), stops, token)
        }
    }

    override suspend fun restoreVersion(preview: PublicVersionPreview, key: String): CatalogResult<ItineraryDistribution> {
        val source = preview.version
        if (!DraftToken.matches(preview.draftToken) || !OperationKey.matches(key) || source.itineraryId.isBlank() ||
            source.publicationId.isBlank() || source.publicationId in setOf(".", "..")) return CatalogResult.HttpError(422)
        val body = buildJsonObject { put("confirm", true); put("draft_token", preview.draftToken) }
        // The confirmation is bound to this exact draft. Never persist its token or replay it on sign-in.
        val outcome = http.execute(RestMethod.POST, versionPath(source.itineraryId, source.publicationId) + "/restore",
            body.toString(), mapOf("Idempotency-Key" to key), expectedGeneration = session.identityGeneration)
        return decode(outcome, setOf(200), "ITINERARY_VERSION_RESTORED") {
            require(it.jsonObject["is_owner"] == null || it.jsonObject.flag("is_owner"))
            distribution(it).also { restored -> require(restored.id == source.itineraryId) }
        }
    }
    override suspend fun publish(id: String, review: ItineraryPublicationReview, key: String): CatalogResult<ItineraryDistribution> {
        if (!review.notesReviewed || !review.piiAcknowledged || review.expectedUpdatedAt.isBlank()) return CatalogResult.HttpError(422)
        return request(RestMethod.POST, path(id) + "/publish", buildJsonObject {
            put("visibility", "public"); put("allow_clone", review.allowClone); put("public_note_reviewed", review.notesReviewed)
            put("pii_acknowledged", review.piiAcknowledged); put("readiness_policy_version", "v1"); put("expected_updated_at", review.expectedUpdatedAt)
        }.toString(), key, decode = ::distribution)
    }
    override suspend fun unpublish(id: String, key: String) = request(RestMethod.POST, path(id) + "/unpublish", key = key, decode = ::distribution)
    override suspend fun clonePolicy(id: String, allow: Boolean, key: String) = request(RestMethod.PUT, path(id) + "/clone-policy", buildJsonObject { put("allow_clone", allow) }.toString(), key, decode = ::distribution)
    override suspend fun shareLink(id: String): CatalogResult<ItineraryShareLinkStatus> {
        val epoch = session.identityGeneration
        val current = readShareLink(id, epoch)
        if (current !is CatalogResult.Ready) return current.failure()
        val record = shareLinkRecord(id)
        if (record !is CatalogResult.Ready) return record.failure()
        val pending = record.value?.let {
            val actor = actor(epoch)
            if (actor !is CatalogResult.Ready) return actor.failure()
            pendingShareAction(it, actor.value) ?: return CatalogResult.InvalidResponse
        }
        if (session.identityGeneration != epoch) return CatalogResult.HttpError(401)
        return CatalogResult.Ready(ItineraryShareLinkStatus(current.value, pending))
    }

    private suspend fun readShareLink(id: String, epoch: Long): CatalogResult<ItineraryShareLink?> {
        val result = decode(http.execute(RestMethod.GET, "/api/apps/v1" + path(id) + "/share-link",
            expectedGeneration = epoch), expectedStatuses = setOf(200)) { link(it, created = false) }
        if (result !is CatalogResult.HttpError || result.status != 404 || result.code != "NOT_FOUND") return result
        // The API conceals inaccessible itineraries with the same 404 used before the first link.
        val owner = decode(http.execute(RestMethod.GET, "/api/apps/v1" + path(id), expectedGeneration = epoch),
            expectedStatuses = setOf(200)) {
            val itinerary = it.jsonObject
            require(itinerary.text("id") == id)
            itinerary.flag("is_owner") && itinerary.text("source") == "user_created"
        }
        if (owner !is CatalogResult.Ready) return owner.failure()
        return if (owner.value) CatalogResult.Ready(null) else result
    }

    override suspend fun rotateShareLink(id: String, key: String) =
        request(RestMethod.POST, path(id) + "/share-link", key = key, expectedStatuses = setOf(200, 201)) {
            link(it, created = true)
        }

    override suspend fun revokeShareLink(id: String, key: String) =
        request(RestMethod.DELETE, path(id) + "/share-link", key = key, expectedStatuses = setOf(204)) { Unit }

    override suspend fun releaseExpiredShareLinkAction(id: String): CatalogResult<Unit> {
        val commandJournal = journal ?: return CatalogResult.HttpError(409)
        val epoch = session.identityGeneration
        val review = commandJournal.review { actor ->
            val record = shareLinkRecord(id)
            if (record !is CatalogResult.Ready) return@review record.failure()
            val pending = record.value?.let { pendingShareAction(it, actor) }
            if (pending?.expired != true) return@review CatalogResult.HttpError(409)
            val status = readShareLink(id, epoch)
            if (status is CatalogResult.Ready) CatalogResult.Ready(Unit) else status.failure()
        }
        return if (review is CatalogResult.Ready) commandJournal.startNewAction() else review
    }

    private suspend fun shareLinkRecord(id: String): CatalogResult<JsonObject?> = try {
        val record = recovery?.read()?.let { json.parseToJsonElement(it).jsonObject }
        CatalogResult.Ready(record?.takeIf { it.text("path") == path(id) + "/share-link" })
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        CatalogResult.InvalidResponse
    }

    private fun pendingShareAction(record: JsonObject, actor: String): PendingShareLinkAction? = runCatching {
        require(record.text("profile_id") == actor && record.text("body").isEmpty() && record.text("key").isNotBlank())
        val action = when (record.text("method")) {
            RestMethod.POST.name -> ShareLinkAction.CREATE_OR_ROTATE
            RestMethod.DELETE.name -> ShareLinkAction.REVOKE
            else -> error("Invalid share link action")
        }
        val age = now() - record.getValue("created_at").jsonPrimitive.long
        PendingShareLinkAction(action, expired = age !in 0 until CommandReplayWindowMillis)
    }.getOrNull()

    override suspend fun cover(id: String) = request(RestMethod.GET, path(id) + "/cover", decode = ::coverState)
    override suspend fun uploadCover(id: String, bytes: ByteArray, mimeType: String, key: String): CatalogResult<ItineraryCoverStatus> {
        if (bytes.isEmpty() || bytes.size > 5 * 1024 * 1024 || mimeType !in setOf("image/jpeg", "image/png", "image/webp") || key.isBlank()) return CatalogResult.HttpError(422)
        if (mediaUploads != null) return mediaUploads.upload(path(id) + "/cover", bytes, mimeType, key) { decode(it, mapper = ::coverState) }
        return decode(http.upload("/api/apps/v1" + path(id) + "/cover", bytes, mimeType, key), mapper = ::coverState)
    }
    private fun path(id: String): String { require(id.isNotBlank()); return "/itineraries/" + id.encodeURLPathPart() }
    /** Reads publication controls without treating removed scalar geography as current data. */
    private fun distribution(element: JsonElement): ItineraryDistribution {
        val value = element.jsonObject
        val visibility = value.text("visibility").also { require(it in setOf("private", "public", "unlisted")) }
        val status = value.optional("distribution_status") ?: "active"
        require(status in setOf("active", "moderation_hidden"))
        val cover = media(value["cover_image"])
        val owner = !value.containsKey("is_owner") || value.flag("is_owner")
        return ItineraryDistribution(value.text("id"), value.text("title"), value.optional("description") ?: "", visibility,
            value.flagOrMissing("allow_clone"), status, value.flagOrMissing("has_unpublished_changes"), value.optional("public_slug"),
            value.optional("updated_at"), if (cover != null) listOf(cover) else emptyList(), value.number("stop_count")?.also { require(it >= 0) },
            coverPhotos = catalogMediaPhoto(value["cover_image"], rest, value.text("title"))?.let(::listOf).orEmpty(), locations = value.readLocations(),
            currentPublicationId = if (owner) value.optional("current_publication_id") else null,
            publicationVersion = if (owner) value.number("publication_version") else null)
    }
    private fun media(element: JsonElement?): String? {
        return catalogMediaPhoto(element, rest, "")?.url
    }
    private fun link(element: JsonElement, created: Boolean) = element.jsonObject.let {
        val status = it.text("status").also { state -> require(state in setOf("active", "revoked")) }
        val url = it.optional("url")
        require(!created || status == "active")
        require(url == null || created && validShareUrl(url))
        ItineraryShareLink(it.text("id").also { id -> require(id.isNotBlank()) }, status == "active",
            requireNotNull(it.number("generation")).also { generation -> require(generation >= 1) }, it.text("token_hint"), url)
    }
    private fun validShareUrl(raw: String): Boolean {
        if (raw.any { it.isWhitespace() || it.isISOControl() } || '?' in raw || '#' in raw || '\\' in raw) return false
        val parsed = Url(raw)
        if (parsed.host.isBlank() || parsed.user != null || parsed.password != null ||
            !ShareLinkPath.matches(parsed.encodedPath)) return false
        return raw.startsWith("https://") && parsed.protocol.name == "https" ||
            raw.startsWith("http://") && parsed.protocol.name == "http" && parsed.host in setOf("localhost", "127.0.0.1")
    }
    private fun coverState(element: JsonElement) = element.jsonObject.let {
        ItineraryCoverStatus(it.text("media_id"), CoverProcessing.entries.single { state -> state.wire == it.text("processing_status") }, it.flag("retryable"))
    }
    private suspend fun <T> request(method: RestMethod, path: String, body: String? = null, key: String? = null,
        expectedStatuses: Set<Int>? = null, decode: (JsonElement) -> T): CatalogResult<T> {
        if (key != null && key.isBlank()) return CatalogResult.HttpError(422)
        if (method == RestMethod.GET || journal == null)
            return decode(http.execute(method, "/api/apps/v1$path", body, key?.let { mapOf("Idempotency-Key" to it) }
                ?: emptyMap()), expectedStatuses, mapper = decode)
        val send: suspend (String, Long) -> CatalogResult<T> = { frozen, epoch ->
            decode(http.execute(method, "/api/apps/v1$path", body, mapOf("Idempotency-Key" to frozen),
                expectedGeneration = epoch), expectedStatuses, mapper = decode)
        }
        return if (path.endsWith("/share-link")) journal.execute(method, path, body, key.orEmpty(), ShareLinkDefiniteRejections, send)
        else journal.execute(method, path, body, key.orEmpty(), send = send)
    }
    private suspend fun actor(epoch: Long? = null): CatalogResult<String> =
        decode(http.execute(RestMethod.GET, "/api/apps/v1/me", expectedGeneration = epoch)) {
        it.jsonObject.getValue("profile").jsonObject.text("id")
    }
    private fun <T> decode(result: ApiOutcome, expectedStatuses: Set<Int>? = null,
        metaCode: String? = null, envelopeReader: Boolean = false,
        mapper: (JsonElement) -> T): CatalogResult<T> = when (result) {
        is ApiOutcome.Success -> runCatching {
            require(expectedStatuses == null || result.status in expectedStatuses)
            if (result.status == 204) CatalogResult.Ready(mapper(JsonNull)) else {
                val envelope = json.parseToJsonElement(result.responseBody).jsonObject
                require(envelope.isAppsSuccessEnvelope() && envelope["meta"]!!.jsonObject.text("code").isNotBlank())
                if (metaCode != null) require(envelope.getValue("meta").jsonObject.text("code") == metaCode)
                CatalogResult.Ready(mapper(if (envelopeReader) envelope else envelope.getValue("data")))
            }
        }.getOrElse { CatalogResult.InvalidResponse }
        is ApiOutcome.HttpFailure -> CatalogResult.HttpError(result.status, result.retryAfterSeconds,
            result.code ?: canonicalAppsFailureCode(result.jsonErrorBody, result.status), canonicalAppsFailureIssues(result.jsonErrorBody, result.status))
        is ApiOutcome.Unavailable -> CatalogResult.Maintenance(result.retryAfterSeconds)
        ApiOutcome.NetworkFailure -> CatalogResult.NetworkError
    }
}
private fun <T> CatalogResult<T>.failure(): CatalogResult<Nothing> = when (this) {
    is CatalogResult.HttpError -> this
    is CatalogResult.Maintenance -> this
    CatalogResult.InvalidResponse -> CatalogResult.InvalidResponse
    CatalogResult.NetworkError -> CatalogResult.NetworkError
    is CatalogResult.Ready -> error("Expected failure")
}
private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.also { require(it.isString) }.content
private fun JsonObject.optional(key: String) = get(key)?.takeUnless { it is JsonNull }?.let { text(key) }
private fun JsonObject.flag(key: String) = getValue(key).jsonPrimitive.also { require(!it.isString) }.boolean
private fun JsonObject.flagOrMissing(key: String) = if (containsKey(key)) flag(key) else false
private fun JsonObject.number(key: String) = get(key)?.takeUnless { it is JsonNull }?.jsonPrimitive?.also { require(!it.isString) }?.int
