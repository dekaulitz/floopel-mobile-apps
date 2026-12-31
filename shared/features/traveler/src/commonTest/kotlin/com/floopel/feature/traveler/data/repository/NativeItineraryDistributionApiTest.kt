package com.floopel.feature.traveler.data.repository

import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import com.floopel.feature.traveler.core.network.*
import com.floopel.feature.traveler.data.dto.*
import com.floopel.feature.traveler.data.remote.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import com.floopel.feature.traveler.domain.repository.*
import com.floopel.feature.traveler.feature.auth.*
import com.floopel.feature.traveler.feature.legal.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import io.ktor.http.content.TextContent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import kotlin.test.*
import com.floopel.feature.traveler.testing.problemFixture

class NativeItineraryDistributionApiTest {
    @Test fun onlyAnExplicitRestoreOfTheReviewedPublicSnapshotUsesTheDraftToken() = runTest {
        val f = DistributionFixture()
        val plan = "10000000-0000-4000-8000-000000000001"
        val operation = "10000000-0000-4000-8000-000000000099"
        try {
            f.login()
            f.versionResponse = historyList
            val versions = assertIs<CatalogResult.Ready<PublicVersionPage>>(f.repository.versions(plan, 1)).value
            assertEquals(listOf(3, 2), versions.items.map { it.version })
            assertEquals("1", f.versionRequest?.parameters?.get("page"))
            assertEquals("20", f.versionRequest?.parameters?.get("per_page"))
            val id = versions.items.last().publicationId
            f.versionResponse = historyPreview
            val preview = assertIs<CatalogResult.Ready<PublicVersionPreview>>(f.repository.version(plan, id)).value
            assertEquals("/api/apps/v1/itineraries/$plan/versions/$id", f.versionRequest?.encodedPath)
            assertEquals("Kota Lama", preview.days[1])
            assertEquals(1, preview.stops.size)
            assertFalse(preview.toString().contains(preview.draftToken))
            assertEquals(CatalogResult.InvalidResponse, f.repository.version(plan, versions.items.first().publicationId))
            f.versionResponse = historyPreview.replace("draft_token", "other")
            assertEquals(CatalogResult.InvalidResponse, f.repository.version(plan, id))
            assertEquals(0, f.writes)
            f.versionResponse = historyRestore
            val restored = assertIs<CatalogResult.Ready<ItineraryDistribution>>(f.repository.restoreVersion(preview, operation)).value
            assertEquals(plan, restored.id)
            assertEquals("kota-lama", restored.publicSlug)
            assertEquals(3, restored.activeVersion)
            assertEquals(1, f.writes)
            assertEquals("/api/apps/v1/itineraries/$plan/versions/$id/restore", f.versionRequest?.encodedPath)
            assertEquals(operation, f.key)
            assertEquals(buildJsonObject { put("confirm", true); put("draft_token", preview.draftToken) },
                Json.parseToJsonElement(requireNotNull(f.body)))
            f.status = HttpStatusCode.Conflict
            f.versionResponse = historyStale
            val rejected = assertIs<CatalogResult.HttpError>(f.repository.restoreVersion(preview, operation))
            assertEquals(409, rejected.status)
            assertEquals("CONFLICT", rejected.code)
            assertEquals(2, f.writes)
        } finally { f.client.close() }
    }


    @Test fun publicationLabelRequiresAPairOfOwnerFieldsAndAnActivePublicRoute() = runTest {
        val f = DistributionFixture()
        try {
            f.login()
            val data = Json.parseToJsonElement(f.owner).jsonObject.toMutableMap()
            suspend fun read(): ItineraryDistribution {
                f.response = JsonObject(data).toString()
                return assertIs<CatalogResult.Ready<ItineraryDistribution>>(f.repository.read("plan")).value
            }
            assertNull(read().activeVersion)
            data["visibility"] = JsonPrimitive("public")
            data["public_slug"] = JsonPrimitive("city")
            data["publication_version"] = JsonPrimitive(2)
            assertNull(read().activeVersion)
            data["current_publication_id"] = JsonPrimitive("00000000-0000-4000-8000-000000000099")
            val publication = read()
            assertEquals(2, publication.activeVersion)
            assertNull(publication.copy(visibility = "private").activeVersion)
            assertNull(publication.copy(distributionStatus = "moderation_hidden").activeVersion)
            assertNull(publication.copy(publicSlug = null).activeVersion)
            assertNull(publication.copy(publicationVersion = 0).activeVersion)
            data["is_owner"] = JsonPrimitive(false)
            assertNull(read().activeVersion)
            data["is_owner"] = JsonPrimitive(true)
            data["publication_version"] = JsonNull
            data["current_publication_id"] = JsonNull
            assertNull(read().activeVersion)
        } finally { f.client.close() }
    }

    @Test fun missingMutationCountsAreUnknownWhileAnExplicitZeroIsPreserved() = runTest {
        val f = DistributionFixture()
        try {
            f.login()
            for (count in listOf(null, 0, -1)) {
                val data = Json.parseToJsonElement(f.owner).jsonObject.toMutableMap().apply {
                    remove("updated_at"); remove("stop_count")
                    if (count != null) put("stop_count", JsonPrimitive(count))
                }
                f.response = JsonObject(data).toString()
                val result = f.repository.publish("plan", ItineraryPublicationReview("revision", true, true, true), "key")
                if (count == -1) assertIs<CatalogResult.InvalidResponse>(result)
                else assertEquals(count, assertIs<CatalogResult.Ready<ItineraryDistribution>>(result).value.stopCount)
            }
        } finally { f.client.close() }
    }
    @Test fun spotPreviewImagesNeverCountAsTheRequiredItineraryCover() = runTest {
        val f = DistributionFixture()
        try {
            f.login()
            val payload = Json.parseToJsonElement(f.owner).jsonObject.toMutableMap()
            payload["cover_image"] = JsonNull
            payload["preview_images"] = JsonArray(listOf(Json.parseToJsonElement("""{"variants":{"medium":{"url":"https://media.invalid/spot"}}}""")))
            f.response = JsonObject(payload).toString()
            val state = assertIs<CatalogResult.Ready<ItineraryDistribution>>(f.repository.read("plan")).value
            assertTrue(state.coverUrls.isEmpty())
            assertTrue(state.coverPhotos.isEmpty())
            assertEquals(2, state.stopCount)
        } finally { f.client.close() }
    }
    @Test fun publicationUsesReviewedVersionAndOwnerMutationsDoNotInventReadiness() = runTest {
        val f = DistributionFixture()
        try {
            f.login()
            val state = assertIs<CatalogResult.Ready<ItineraryDistribution>>(f.repository.read("plan")).value
            assertEquals(listOf("https://media.invalid/cover"), state.coverUrls)
            assertEquals("2026-10-16T00:00:00Z", state.updatedAt)
            assertEquals(2, state.stopCount)
            val review = ItineraryPublicationReview(state.updatedAt!!, true, true, true)
            assertEquals(CatalogResult.HttpError(422), f.repository.publish("plan", review.copy(notesReviewed = false), "key"))
            assertEquals(0, f.writes)
            val published = assertIs<CatalogResult.Ready<ItineraryDistribution>>(f.repository.publish("plan", review, "key")).value
            assertEquals("public", published.visibility)
            assertNull(published.updatedAt)
            val payload = Json.parseToJsonElement(f.body!!).jsonObject
            assertEquals(setOf("visibility", "allow_clone", "public_note_reviewed", "pii_acknowledged", "readiness_policy_version", "expected_updated_at"), payload.keys)
            assertEquals("v1", payload["readiness_policy_version"]!!.jsonPrimitive.content)
            assertEquals(state.updatedAt, payload["expected_updated_at"]!!.jsonPrimitive.content)
            assertEquals("key", f.key)
            assertIs<CatalogResult.Ready<*>>(f.repository.clonePolicy("plan", false, "key"))
            assertEquals("""{"allow_clone":false}""", f.body)
            assertEquals("private", assertIs<CatalogResult.Ready<ItineraryDistribution>>(f.repository.unpublish("plan", "key")).value.visibility)
            f.response = f.owner.replace("\"allow_clone\":true", "\"allow_clone\":\"true\"")
            assertEquals(CatalogResult.InvalidResponse, f.repository.read("plan"))
            f.response = null; f.status = HttpStatusCode.Conflict
            val before = f.writes
            assertEquals(CatalogResult.HttpError(409), f.repository.publish("plan", review, "key"))
            assertEquals(before + 1, f.writes)
            assertTrue(f.session.view.value.signedIn)
        } finally { f.client.close() }
    }
    @Test fun shareUrlIsOneTimeAndNeverIncludedInModelStringOrStatusReplay() = runTest {
        val f = DistributionFixture()
        try {
            f.login()
            assertNull(assertIs<CatalogResult.Ready<ItineraryShareLinkStatus>>(f.repository.shareLink("plan")).value.link?.url)
            val created = assertIs<CatalogResult.Ready<ItineraryShareLink>>(f.repository.rotateShareLink("plan", "key")).value
            assertEquals(f.canonicalUrl, created.url)
            assertFalse(created.toString().contains(f.canonicalUrl))
            f.response = f.link
            assertNull(assertIs<CatalogResult.Ready<ItineraryShareLink>>(f.repository.rotateShareLink("plan", "key")).value.url)
            assertEquals(CatalogResult.Ready(Unit), f.repository.revokeShareLink("plan", "key"))
            f.response = f.link.dropLast(1) + ",\"url\":\"javascript:secret\"}"
            assertEquals(CatalogResult.InvalidResponse, f.repository.shareLink("plan"))
            f.response = null; f.status = HttpStatusCode.ServiceUnavailable
            val before = f.writes
            assertEquals(CatalogResult.Maintenance(), f.repository.rotateShareLink("plan", "key"))
            assertEquals(before + 1, f.writes)
            assertTrue(f.session.view.value.signedIn)
            f.status = HttpStatusCode.Forbidden
            assertEquals(CatalogResult.HttpError(403), f.repository.shareLink("plan"))
            f.networkFailure = true
            assertEquals(CatalogResult.NetworkError, f.repository.read("plan"))
        } finally { f.client.close() }
    }

    @Test fun canonicalNotFoundIsEmptyOnlyAfterOwnerAndSourceAreVerified() = runTest {
        val f = DistributionFixture()
        try {
            f.login()
            f.linkMissing = true
            assertEquals(CatalogResult.Ready(ItineraryShareLinkStatus(null)), f.repository.shareLink("plan"))
            assertEquals(1, f.ownerReads)

            for (invalid in listOf(
                f.owner.replace("\"is_owner\":true", "\"is_owner\":false"),
                f.owner.replace("user_created", "curated"),
            )) {
                f.ownerResponse = invalid
                assertEquals(CatalogResult.HttpError(404, code = "NOT_FOUND"), f.repository.shareLink("plan"))
            }
            f.ownerResponse = f.owner.replace("\"id\":\"plan\"", "\"id\":\"other\"")
            assertEquals(CatalogResult.InvalidResponse, f.repository.shareLink("plan"))
            f.ownerStatus = HttpStatusCode.NotFound
            assertEquals(CatalogResult.HttpError(404, code = "NOT_FOUND"), f.repository.shareLink("plan"))
        } finally { f.client.close() }
    }

    @Test fun unrecognized404AndForbiddenNeverBecomeAnEmptyOwnedLink() = runTest {
        val f = DistributionFixture()
        try {
            assertEquals(CatalogResult.HttpError(401), f.repository.shareLink("plan"))
            f.login()
            f.status = HttpStatusCode.NotFound
            assertEquals(CatalogResult.HttpError(404), f.repository.shareLink("plan"))
            f.status = HttpStatusCode.Forbidden
            assertEquals(CatalogResult.HttpError(403), f.repository.shareLink("plan"))
            assertEquals(0, f.ownerReads)
        } finally { f.client.close() }
    }

    @Test fun readBackAcceptsRevokedStateButRejectsTokensAndInvalidGenerations() = runTest {
        val f = DistributionFixture()
        try {
            f.login()
            f.response = f.link.replace("active", "revoked")
            val revoked = assertIs<CatalogResult.Ready<ItineraryShareLinkStatus>>(f.repository.shareLink("plan")).value.link
            assertFalse(assertNotNull(revoked).active)
            assertNull(revoked.url)
            f.response = f.withUrl(f.canonicalUrl)
            assertEquals(CatalogResult.InvalidResponse, f.repository.shareLink("plan"))
            f.response = f.link.replace("\"generation\":1", "\"generation\":0")
            assertEquals(CatalogResult.InvalidResponse, f.repository.shareLink("plan"))
        } finally { f.client.close() }
    }

    @Test fun ownerWriteAcceptsOnlyTheCanonicalShareRouteAndDocumentedStatuses() = runTest {
        val f = DistributionFixture()
        try {
            f.login()
            for (url in listOf(
                "https://traveler.invalid/id/itineraries/${f.syntheticSuffix}",
                "https://traveler.invalid/id/shared-itineraries/too_short",
                f.canonicalUrl + "?extra=parameter",
                f.canonicalUrl + "#fragment",
                f.canonicalUrl.replace("traveler.invalid", "user@traveler.invalid"),
                f.canonicalUrl.replace("https", "http"),
            )) {
                f.response = f.withUrl(url)
                assertEquals(CatalogResult.InvalidResponse, f.repository.rotateShareLink("plan", "key"))
            }
            val local = f.canonicalUrl.replace("https://traveler.invalid", "http://localhost:3000")
            f.response = f.withUrl(local)
            f.status = HttpStatusCode.Created
            assertEquals(local, assertIs<CatalogResult.Ready<ItineraryShareLink>>(f.repository.rotateShareLink("plan", "key")).value.url)
            assertEquals(CatalogResult.InvalidResponse, f.repository.revokeShareLink("plan", "key"))
        } finally { f.client.close() }
    }

    @Test fun lostCreateResponseUsesFrozenKeyAfterReadBackAndRecreation() = runTest {
        val f = DistributionFixture()
        try {
            f.login()
            f.loseLinkWrite = true
            assertEquals(CatalogResult.NetworkError, f.withJournal().rotateShareLink("plan", "first-key"))
            assertNotNull(f.record)
            assertFalse(f.record.orEmpty().contains(f.syntheticSuffix))
            f.loseLinkWrite = false
            f.response = f.link
            val recreated = f.withJournal()
            val inspected = assertIs<CatalogResult.Ready<ItineraryShareLinkStatus>>(recreated.shareLink("plan")).value
            assertEquals(PendingShareLinkAction(ShareLinkAction.CREATE_OR_ROTATE, expired = false), inspected.pending)
            assertEquals(listOf("first-key"), f.linkWriteKeys)
            assertEquals(CatalogResult.HttpError(409, code = "PENDING_OPERATION"), recreated.revokeShareLink("plan", "opposite-key"))
            assertNull(assertIs<CatalogResult.Ready<ItineraryShareLink>>(recreated.rotateShareLink("plan", "second-key")).value.url)
            assertEquals(listOf("first-key", "first-key"), f.linkWriteKeys)
            assertNull(f.record)
        } finally { f.client.close() }
    }

    @Test fun expiredRevokeRequiresAReadBeforeReleasingTheOriginalIntent() = runTest {
        val f = DistributionFixture()
        try {
            f.login()
            f.loseLinkWrite = true
            val repo = f.withJournal()
            assertEquals(CatalogResult.NetworkError, repo.revokeShareLink("plan", "first-key"))
            f.loseLinkWrite = false
            assertEquals(CatalogResult.HttpError(409), repo.releaseExpiredShareLinkAction("plan"))
            f.time += CommandReplayWindowMillis
            val inspected = assertIs<CatalogResult.Ready<ItineraryShareLinkStatus>>(repo.shareLink("plan")).value
            assertEquals(PendingShareLinkAction(ShareLinkAction.REVOKE, expired = true), inspected.pending)
            assertEquals(CatalogResult.HttpError(409, code = "EXPIRED_OPERATION"), repo.revokeShareLink("plan", "new-key"))
            f.status = HttpStatusCode.Forbidden
            assertEquals(CatalogResult.HttpError(403), repo.releaseExpiredShareLinkAction("plan"))
            assertNotNull(f.record)
            f.status = HttpStatusCode.OK
            assertEquals(CatalogResult.Ready(Unit), repo.releaseExpiredShareLinkAction("plan"))
            assertNull(f.record)
            assertEquals(listOf("first-key"), f.linkWriteKeys)
        } finally { f.client.close() }
    }

    @Test fun definitiveFirstAttemptRejectionReleasesOnlyItsOwnJournalEntry() = runTest {
        val f = DistributionFixture()
        try {
            f.login()
            val repo = f.withJournal()
            f.status = HttpStatusCode.Forbidden
            assertEquals(CatalogResult.HttpError(403), repo.rotateShareLink("plan", "denied-key"))
            assertNull(f.record)
            f.status = HttpStatusCode.OK
            assertEquals(CatalogResult.Ready(Unit), repo.revokeShareLink("plan", "new-key"))
            assertEquals(listOf("denied-key", "new-key"), f.linkWriteKeys)
        } finally { f.client.close() }
    }
    @Test fun coverUploadIsBoundedParentScopedMultipartAndNeverAutomaticallyReplayed() = runTest {
        val f = DistributionFixture()
        try {
            assertEquals(CatalogResult.HttpError(401), f.repository.uploadCover("plan", byteArrayOf(1), "image/png", "key"))
            f.login()
            assertEquals(CatalogResult.HttpError(422), f.repository.uploadCover("plan", byteArrayOf(), "image/png", "key"))
            assertEquals(CatalogResult.HttpError(422), f.repository.uploadCover("plan", ByteArray(5 * 1024 * 1024 + 1), "image/png", "key"))
            assertEquals(CatalogResult.HttpError(422), f.repository.uploadCover("plan", byteArrayOf(1), "image/svg+xml", "key"))
            val uploaded = assertIs<CatalogResult.Ready<ItineraryCoverStatus>>(f.repository.uploadCover("plan", byteArrayOf(1,2,3), "image/png", "key")).value
            assertEquals(CoverProcessing.PROCESSING, uploaded.processing)
            assertTrue(f.multipart)
            assertEquals("key", f.key)
            assertEquals(CoverProcessing.READY, assertIs<CatalogResult.Ready<ItineraryCoverStatus>>(f.repository.cover("plan")).value.processing)
            f.status = HttpStatusCode.ServiceUnavailable
            val before = f.writes
            assertEquals(CatalogResult.Maintenance(), f.repository.uploadCover("plan", byteArrayOf(1), "image/jpeg", "key"))
            assertEquals(before + 1, f.writes)
            assertTrue(f.session.view.value.signedIn)
            f.status = HttpStatusCode.PayloadTooLarge
            assertEquals(CatalogResult.HttpError(413), f.repository.uploadCover("plan", byteArrayOf(1), "image/webp", "key"))
            f.networkFailure = true
            assertEquals(CatalogResult.NetworkError, f.repository.uploadCover("plan", byteArrayOf(1), "image/webp", "key"))
        } finally { f.client.close() }
    }
}
private class DistributionFixture {
    var versionRequest: Url? = null
    var versionResponse: String? = null
    var status = HttpStatusCode.OK
    var response: String? = null
    var networkFailure = false
    var writes = 0
    var body: String? = null
    var key: String? = null
    var multipart = false
    val owner = """{"id":"plan","is_owner":true,"source":"user_created","locations":[],"title":"Plan","description":"Public description","visibility":"private","allow_clone":true,"distribution_status":"active","has_unpublished_changes":false,"stop_count":2,"updated_at":"2026-10-16T00:00:00Z","cover_image":{"variants":{"medium":{"url":"https://media.invalid/cover"}}}}"""
    val link = """{"id":"link","status":"active","generation":1,"token_hint":"hint"}"""
    val syntheticSuffix = "syntheticTestOnly".repeat(3)
    val canonicalUrl = "https://traveler.invalid/id/shared-itineraries/$syntheticSuffix"
    fun withUrl(url: String) = link.dropLast(1) + ",\"url\":\"$url\"}"
    var linkMissing = false
    var ownerResponse = owner
    var ownerStatus = HttpStatusCode.OK
    var ownerReads = 0
    var loseLinkWrite = false
    var time = 1_000L
    var record: String? = null
    val linkWriteKeys = mutableListOf<String>()
    val client = HttpClient(MockEngine { request ->
        val path = request.url.encodedPath
        val data = when {
            path.endsWith("/login") -> """{"tokens":{"token_type":"Bearer","access_token":"fixture","access_expires_at":"2099-01-01T00:00:00Z","refresh_token":"protected","refresh_expires_at":"2099-02-01T00:00:00Z"}}"""
            path.endsWith("/progress") -> """{"xp_total":0,"level":{"level":1,"code":"explorer","name":"Explorer","xp_floor":0,"xp_to_next_level":1000,"policy_revision":1},"badges":[]}"""
            path.endsWith("/me") -> """{"profile":{"id":"fixture-owner"}}"""
            else -> {
                assertEquals("Bearer fixture", request.headers[HttpHeaders.Authorization])
                assertNull(request.headers[HttpHeaders.Cookie])
                body = (request.body as? TextContent)?.text
                key = request.headers["Idempotency-Key"]
                if (request.method != HttpMethod.Get) writes++
                if ("/versions" in path) {
                    versionRequest = request.url
                    return@MockEngine respond(requireNotNull(versionResponse), status, headersOf(HttpHeaders.ContentType,
                        if (status == HttpStatusCode.OK) "application/json" else "application/problem+json"))
                }
                if (path.endsWith("/share-link") && request.method != HttpMethod.Get) {
                    linkWriteKeys += requireNotNull(key)
                    if (loseLinkWrite) error("Synthetic lost share-link acknowledgement")
                }
                if (networkFailure) error("Fixture network failure")
                if (linkMissing && path.endsWith("/share-link") && request.method == HttpMethod.Get)
                    return@MockEngine respond(problemFixture(404, "NOT_FOUND"), HttpStatusCode.NotFound,
                        headersOf(HttpHeaders.ContentType, "application/problem+json"))
                if (linkMissing && path.endsWith("/itineraries/plan") && request.method == HttpMethod.Get) {
                    ownerReads++
                    if (ownerStatus != HttpStatusCode.OK)
                        return@MockEngine respond(problemFixture(ownerStatus.value, "NOT_FOUND"), ownerStatus,
                            headersOf(HttpHeaders.ContentType, "application/problem+json"))
                    return@MockEngine respond("""{"meta":{"code":"OK"},"data":$ownerResponse}""",
                        headers = headersOf(HttpHeaders.ContentType, "application/json"))
                }
                val payload = response ?: when {
                    path.endsWith("/cover") -> {
                        if (request.method == HttpMethod.Post) multipart = request.body.contentType?.match(ContentType.MultiPart.FormData) == true
                        """{"media_id":"media","processing_status":"${if (request.method == HttpMethod.Post) "processing" else "ready"}","retryable":false}"""
                    }
                    path.endsWith("/share-link") -> if (request.method == HttpMethod.Post) withUrl(canonicalUrl) else link
                    path.endsWith("/publish") -> owner.replace("\"visibility\":\"private\"", "\"visibility\":\"public\"").replace(",\"updated_at\":\"2026-10-16T00:00:00Z\"", "")
                    else -> owner
                }
                val actualStatus = if (status == HttpStatusCode.OK && request.method == HttpMethod.Delete) HttpStatusCode.NoContent else status
                return@MockEngine respond("""{"meta":{"code":"OK"},"data":$payload}""", actualStatus, headersOf(HttpHeaders.ContentType, "application/json"))
            }
        }
        respond("""{"meta":{"code":"OK"},"data":$data}""", headers = headersOf(HttpHeaders.ContentType, "application/json"))
    })
    val api = NativeApi(client, "https://fixture.invalid", AppPlatform.ANDROID)
    val session = TravelerSession(api, object : RefreshCredentialStore {
        override fun read(): String? = null
        override fun write(credential: String) = Unit
        override fun clear() = Unit
    }, "en")
    val repository = NativeItineraryDistributionApi(api.catalogTransport(), session)
    fun withJournal() = NativeItineraryDistributionApi(api.catalogTransport(), session, object : TripRecoveryStore {
        override fun read() = record
        override fun write(record: String) { this@DistributionFixture.record = record }
        override fun clear() { record = null }
    }, now = { time })
    suspend fun login() { session.login("fixture@example.invalid", "fixture-password") }
}

// Synthetic Apps 6.1 examples from api/testdata/itinerary-history.
private const val historyList = """{"data":[{"publication_id":"10000000-0000-4000-8000-000000000003","publication_version":3,"title":"Kota Lama dan Museum","published_at":"2026-12-25T10:00:00Z","stop_count":1,"is_current":true},{"publication_id":"10000000-0000-4000-8000-000000000002","publication_version":2,"title":"Pagi di Kota Lama","published_at":"2026-12-20T07:10:00Z","stop_count":1,"is_current":false}],"meta":{"request_id":"10000000-0000-4000-8000-000000000100","timestamp":1798761601000,"code":"ITINERARY_VERSIONS","pagination":{"page":1,"per_page":20,"total":2,"total_pages":1}}}"""
private const val historyPreview = """{"data":{"publication_id":"10000000-0000-4000-8000-000000000002","publication_version":2,"title":"Pagi di Kota Lama","published_at":"2026-12-20T07:10:00Z","stop_count":1,"is_current":false,"description":"Jalan kaki ke museum.","stops":[{"id":"10000000-0000-4000-8000-000000000004","day":1,"position":0,"spot_id":"10000000-0000-4000-8000-000000000005","spot":{"id":"10000000-0000-4000-8000-000000000005","slug":"museum-kota","name":"Museum Kota","geo":null},"public_note":null,"public_tips":null,"public_travel_note":null,"arrive_time":"09:00","duration_minutes":60}],"days":[{"day":1,"title":"Kota Lama"}],"draft_token":"abababababababababababababababababababababababababababababababab"},"meta":{"request_id":"10000000-0000-4000-8000-000000000101","timestamp":1798761601000,"code":"ITINERARY_VERSION"}}"""
private const val historyRestore = """{"data":{"id":"10000000-0000-4000-8000-000000000001","title":"Pagi di Kota Lama","description":"Jalan kaki ke museum.","visibility":"public","public_slug":"kota-lama","locations":[],"allow_clone":true,"distribution_status":"active","current_publication_id":"10000000-0000-4000-8000-000000000003","publication_version":3,"has_unpublished_changes":true,"cloned_from_itinerary_id":null,"cloned_from_publication_id":null,"cover_image":null},"meta":{"request_id":"10000000-0000-4000-8000-000000000102","timestamp":1798761601000,"code":"ITINERARY_VERSION_RESTORED"}}"""
private const val historyStale = """{"type":"about:blank","title":"Conflict","status":409,"code":"CONFLICT"}"""
