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

class NativeItineraryRecoveryTest {
    @Test fun createAndAddUsesTwoDurablePhasesAndNeverSendsLocalContinuationFields() = runTest {
        val fixture = ItineraryFixture()
        try {
            fixture.login(); fixture.sequentialKeys = true
            val draft = ItineraryDraft("My plan", "Description", initialSpotId = "spot")
            val result = assertIs<ItineraryWriteResult.Completed<OwnedItineraryDetail>>(fixture.repository.create(draft)).value
            assertEquals("plan", result.itinerary.id)
            assertEquals(listOf("/api/apps/v1/itineraries", "/api/apps/v1/itineraries/plan/stops"), fixture.postPaths)
            assertEquals(2, fixture.keys.distinct().size)
            assertTrue(fixture.bodies.none { "initial_spot_id" in it || "create_body" in it })
            val stop = Json.parseToJsonElement(fixture.bodies.last()).jsonObject
            assertEquals("spot", stop.getValue("spot_id").jsonPrimitive.content)
            assertEquals(1, stop.getValue("day").jsonPrimitive.int)
            assertNull(fixture.record)
        } finally { fixture.client.close() }
    }
    @Test fun lostStopResponseRestoresTheCreateDraftAndReplaysOnlyTheSameStopKey() = runTest {
        val fixture = ItineraryFixture()
        try {
            fixture.login(); fixture.sequentialKeys = true; fixture.loseStopResponse = true
            val draft = ItineraryDraft("My plan", "Description", initialSpotId = "spot")
            assertIs<ItineraryWriteResult.Failed>(fixture.repository.create(draft))
            assertEquals(CatalogResult.Ready(draft), fixture.newRepository().pendingDraft())
            assertEquals(CatalogResult.Ready(null), fixture.repository.pendingStop())
            assertEquals(ItineraryWriteResult.PendingDifferentAction, fixture.repository.create(draft.copy(initialSpotId = null)))
            fixture.loseStopResponse = false
            assertIs<ItineraryWriteResult.Completed<*>>(fixture.newRepository().create(draft))
            assertEquals(1, fixture.postPaths.count { it == "/api/apps/v1/itineraries" })
            assertEquals(2, fixture.postPaths.count { it.endsWith("/stops") })
            assertEquals(fixture.keys[1], fixture.keys[2]); assertEquals(2, fixture.generatedKeys)
            assertNull(fixture.record)
        } finally { fixture.client.close() }
    }
    @Test fun aFailedPhaseCheckpointRetainsTheCreateKeyUntilItCanSafelyContinue() = runTest {
        val fixture = ItineraryFixture()
        try {
            fixture.login(); fixture.sequentialKeys = true; fixture.failSecondStorageWrite = true
            val draft = ItineraryDraft("My plan", "Description", initialSpotId = "spot")
            assertEquals(ItineraryWriteResult.StorageFailure, fixture.repository.create(draft))
            assertEquals(1, fixture.postPaths.size)
            assertEquals(CatalogResult.Ready(draft), fixture.repository.pendingDraft())
            assertIs<ItineraryWriteResult.Completed<*>>(fixture.newRepository().create(draft))
            assertEquals(fixture.keys[0], fixture.keys[1])
            assertEquals(1, fixture.postPaths.count { it.endsWith("/stops") })
            assertNull(fixture.record)
        } finally { fixture.client.close() }
    }
    @Test fun workingItineraryCoverageRetainsServerOrderAndMissingCoverageIsAnError() = runTest {
        val fixture = ItineraryFixture()
        try {
            fixture.login()
            val canonical = fixture.response.replace("\"locations\":[]", "\"locations\":$coverage")
            fixture.response = canonical
            assertEquals(coverageLocations, assertIs<CatalogResult.Ready<OwnedItineraryDetail>>(
                fixture.repository.detail("plan")).value.itinerary.locations)
            fixture.response = canonical.replace("\"locations\":$coverage,", "")
            assertEquals(CatalogResult.InvalidResponse, fixture.repository.detail("plan"))
            fixture.response = canonical.replace("\"locations\":$coverage", "\"locations\":null")
            assertEquals(CatalogResult.InvalidResponse, fixture.repository.detail("plan"))
            fixture.response = canonical.replace("\"locations\":$coverage", "\"locations\":[]")
            assertTrue(assertIs<CatalogResult.Ready<OwnedItineraryDetail>>(
                fixture.repository.detail("plan")).value.itinerary.locations.isEmpty())
        } finally { fixture.client.close() }
    }
    @Test fun privateItineraryUsesOnlyMatchingSpotPhotosAndDoesNotRequireDayTitles() = runTest {
        val fixture = ItineraryFixture()
        try {
            fixture.login()
            val photo = "https://cdn.example.test/temple.webp"
            for (dayCount in 1..3) {
                fixture.response = """
                    {"id":"00000000-0000-4000-8000-000000000001","title":"Temple route","visibility":"private","source":"user_created",
                     "locations":[],"is_owner":true,"cover_image":null,"preview_images":[],
                     "day_count":$dayCount,"stop_count":2,"days":[],"stops":[
                      {"id":"00000000-0000-4000-8000-000000000002","day":1,"position":0,"spot_id":"00000000-0000-4000-8000-000000000004","arrive_time":"09:00",
                       "override_duration_min":90,"override_note":"Private note","spot":{"id":"00000000-0000-4000-8000-000000000004",
                       "name":"Temple","slug":"temple","cover_hero_image":{
                       "id":"00000000-0000-4000-8000-000000000006","kind":"image","alt":"Temple",
                       "aspect_ratio":1.5,"capabilities":["small"],"placeholder":{},"variants":{"small":{
                       "url":"$photo","width":480,"height":320,"byte_size":12345,"format":"webp","expires_at":null}}}}},
                      {"id":"00000000-0000-4000-8000-000000000003","day":$dayCount,"position":${if (dayCount == 1) 1 else 0},"spot_id":"00000000-0000-4000-8000-000000000005","arrive_time":"11:00",
                       "override_duration_min":null,"override_note":null,"spot":{"id":"00000000-0000-4000-8000-000000000005",
                       "name":"Gate","slug":"gate","cover_hero_image":null}}]}
                """.trimIndent()
                suspend fun read() = assertIs<CatalogResult.Ready<OwnedItineraryDetail>>(
                    fixture.repository.detail("00000000-0000-4000-8000-000000000001")).value
                val detail = read()
                assertEquals(dayCount, detail.itinerary.days)
                assertTrue(detail.dayTitles.isEmpty())
                assertEquals("Private note", detail.stops.first().note)
                assertNull(detail.stops.last().durationMinutes)
                assertEquals(mapOf("00000000-0000-4000-8000-000000000004" to photo), detail.spotCoverUrls)
                val source = fixture.response
                fixture.response = source.replace(photo, "http://untrusted.example.test/temple.webp")
                assertTrue(read().spotCoverUrls.isEmpty())
                fixture.response = source.replace("\"id\":\"00000000-0000-4000-8000-000000000004\"", "\"id\":\"00000000-0000-4000-8000-000000000006\"")
                assertTrue(read().spotCoverUrls.isEmpty())
            }
        } finally { fixture.client.close() }
    }

    @Test fun curatedDetailMapsAuthorizedCoverWithoutChangingClonePolicy() = runTest {
        val fixture=ItineraryFixture()
        try {
            fixture.login()
            fixture.response=fixture.response.replace("\"is_owner\":true", "\"is_owner\":false,\"source\":\"curated\",\"cover_image\":{\"variants\":{\"medium\":{\"url\":\"http://untrusted.test/image.webp\"},\"small\":{\"url\":\"https://cdn.example.test/cover.webp\"}}}")
            val detail=assertIs<CatalogResult.Ready<OwnedItineraryDetail>>(fixture.repository.detail("plan")).value
            assertTrue(detail.itinerary.isCurated); assertTrue(detail.itinerary.canClone); assertFalse(detail.itinerary.isOwner)
            assertEquals("https://cdn.example.test/cover.webp",detail.itinerary.coverUrl)
            assertEquals("Note",detail.stops.single().note)
        } finally { fixture.client.close() }
    }
    @Test fun uncertainCreateSurvivesAdapterRecreationAndReusesExactlyTheSameKeyAndInput() = runTest {
        val fixture = ItineraryFixture()
        try {
            fixture.login()
            fixture.networkFailure = true
            val draft = ItineraryDraft("My plan", "Description")
            assertIs<ItineraryWriteResult.Failed>(fixture.repository.create(draft))
            assertNotNull(fixture.record)
            assertEquals(CatalogResult.Ready(draft), fixture.repository.pendingDraft())
            assertEquals(ItineraryWriteResult.PendingDifferentAction, fixture.repository.create(draft.copy(title = "Other plan")))
            assertEquals(1, fixture.writes)
            fixture.networkFailure = false
            val recreated = fixture.newRepository()
            assertIs<ItineraryWriteResult.Completed<OwnedItineraryDetail>>(recreated.create(draft))
            assertEquals<List<String?>>(listOf(fixture.key, fixture.key), fixture.keys)
            assertEquals(fixture.bodies[0], fixture.bodies[1])
            assertNull(fixture.record)
            assertEquals(1, fixture.generatedKeys)
        } finally { fixture.client.close() }
    }

    @Test fun summaryMutationResponsesCompleteWithoutPretendingThatStopsWereLoaded() = runTest {
        val fixture = ItineraryFixture()
        try {
            fixture.login()
            fixture.response = """{"id":"plan","locations":[],"title":"My plan","description":"Description","source":"user_created","visibility":"private","is_owner":true,"cover_media_id":"cover"}"""
            val created = assertIs<ItineraryWriteResult.Completed<OwnedItineraryDetail>>(fixture.repository.create(ItineraryDraft("My plan", "Description"))).value
            assertFalse(created.stopsLoaded)
            assertEquals("cover", created.itinerary.coverMediaId)
            assertNull(fixture.record)
            val updated = assertIs<CatalogResult.Ready<OwnedItineraryDetail>>(fixture.repository.update("plan", ItineraryDraft("New title", "Description", "cover"))).value
            assertFalse(updated.stopsLoaded)
            assertTrue(fixture.bodies.last().contains("\"cover_media_id\":\"cover\""))
            assertFalse(assertIs<ItineraryWriteResult.Completed<OwnedItineraryDetail>>(fixture.repository.clone("plan")).value.stopsLoaded)
            assertEquals(CatalogResult.InvalidResponse, fixture.repository.detail("plan")) // A detail read still requires its Stop projection.
        } finally { fixture.client.close() }
    }
    @Test fun consentWaitCannotMoveAnOldItineraryIntentIntoTheSuccessorIdentity() = runTest {
        val fixture = ItineraryFixture()
        try {
            fixture.login()
            val initial = fixture.session.identityGeneration
            val gate = object : TravelerConsentGate {
                override suspend fun ensure(): CatalogResult<Unit> { fixture.session.login("successor@example.invalid", "fixture-password"); return CatalogResult.Ready(Unit) }
            }
            val repository = fixture.newRepository(gate)
            val result = assertIs<ItineraryWriteResult.Failed>(repository.create(ItineraryDraft("Old actor plan", "Description")))
            assertEquals(CatalogResult.HttpError(401), result.cause)
            assertEquals(0, fixture.writes)
            assertNull(fixture.record)
            assertTrue(fixture.session.identityGeneration > initial)
            assertTrue(fixture.session.view.value.signedIn)
        } finally { fixture.client.close() }
    }

    @Test fun addVisitReplaysTheSamePrivateNoteAndTimeAfterAnUncertainWrite() = runTest {
        val fixture = ItineraryFixture()
        try {
            fixture.login()
            val note = "Kunjungan pribadi 🗺"
            assertIs<ItineraryWriteResult.Failed>(fixture.repository.addStop("plan", "spot", 2, "24:00", note))
            assertEquals(0, fixture.generatedKeys)
            fixture.networkFailure = true
            assertIs<ItineraryWriteResult.Failed>(fixture.repository.addStop("plan", "spot", 2, "09:30", note))
            val repository = fixture.newRepository()
            val pending = assertIs<CatalogResult.Ready<PendingItineraryStop?>>(repository.pendingStop()).value!!
            assertEquals(PendingItineraryStop("plan", "spot", 2, "09:30", note), pending)
            assertFalse(pending.toString().contains(note))
            fixture.networkFailure = false
            repository.addStop("plan", "spot", 2, "09:30", "Perubahan")
            assertEquals(1, fixture.writes)
            assertIs<ItineraryWriteResult.Completed<*>>(repository.addStop(
                pending.itineraryId, pending.spotId, pending.day, pending.arriveTime, pending.note,
            ))
            assertEquals(1, fixture.generatedKeys)
            assertEquals(2, fixture.writes)
            assertEquals(fixture.bodies.first(), fixture.bodies.last())
            val sent = Json.parseToJsonElement(fixture.bodies.last()).jsonObject
            assertEquals("09:30", sent.getValue("arrive_time").jsonPrimitive.content)
            assertEquals(note, sent.getValue("override_note").jsonPrimitive.content)
            assertEquals(CatalogResult.Ready(null), repository.pendingStop())
        } finally { fixture.client.close() }
    }

    @Test fun pendingStopRetainsItsOriginalTargetAndDayAcrossAdapterRecreation() = runTest {
        val fixture = ItineraryFixture()
        try {
            fixture.login()
            assertEquals(CatalogResult.Ready(null), fixture.repository.pendingStop())
            fixture.networkFailure = true
            assertIs<ItineraryWriteResult.Failed>(fixture.repository.addStop("plan", "spot", 2))
            assertEquals(CatalogResult.Ready(PendingItineraryStop("plan", "spot", 2)), fixture.newRepository().pendingStop())
            fixture.networkFailure = false
            assertIs<ItineraryWriteResult.Completed<*>>(fixture.newRepository().addStop("plan", "spot", 2))
            assertEquals(1, fixture.generatedKeys)
            assertEquals(CatalogResult.Ready(null), fixture.repository.pendingStop())
        } finally { fixture.client.close() }
    }

    @Test fun boundedRecoveryNeverReplacesExpiredOrCorruptIntentsAutomatically() = runTest {
        val fixture = ItineraryFixture()
        try {
            fixture.login()
            fixture.networkFailure = true
            val draft = ItineraryDraft("My plan", "Description")
            fixture.repository.create(draft)
            fixture.now += 86_400_001L
            assertEquals(ItineraryWriteResult.Expired, fixture.repository.create(draft))
            assertEquals(1, fixture.writes)
            assertEquals(CatalogResult.HttpError(409), fixture.repository.startNewAction())
            fixture.networkFailure = false
            assertIs<CatalogResult.Ready<*>>(fixture.repository.reviewPendingMutation())
            assertEquals(CatalogResult.Ready(Unit), fixture.repository.startNewAction())
            fixture.record = "corrupt"
            assertEquals(ItineraryWriteResult.StorageFailure, fixture.repository.create(draft))
            assertEquals(CatalogResult.InvalidResponse, fixture.repository.pendingDraft())
            fixture.storageFailure = true
            assertEquals(ItineraryWriteResult.StorageFailure, fixture.repository.create(draft))
            assertEquals(CatalogResult.InvalidResponse, fixture.repository.reviewPendingMutation())
            assertEquals(CatalogResult.HttpError(409), fixture.repository.startNewAction())
            assertEquals("corrupt", fixture.record)
            fixture.storageFailure = false
            fixture.record = null
            assertEquals(CatalogResult.Ready(null), fixture.repository.pendingDraft())
            fixture.record = """{"profile_id":"another-owner","path":"/itineraries","body":"{}","key":"old"}"""
            assertEquals(CatalogResult.Ready(null), fixture.repository.pendingDraft())
            fixture.now = 1_800_000_000_000L
            fixture.networkFailure = false
            assertIs<ItineraryWriteResult.Completed<OwnedItineraryDetail>>(fixture.repository.create(draft))
            fixture.response = "[]"
            assertEquals(CatalogResult.InvalidResponse, fixture.repository.detail("plan"))
            assertEquals(CatalogResult.HttpError(422), fixture.repository.detail(""))
        } finally { fixture.client.close() }
    }

    @Test fun ownerEditsDayOperationsAndStopFieldsUseTheContractAndDoNotRetry() = runTest {
        val fixture = ItineraryFixture()
        try {
            fixture.login()
            val stop = OwnedStop("stop", "spot", "Spot", 1, 0, "Note", 45, "Tips", "09:30", "Walk")
            assertIs<CatalogResult.Ready<*>>(fixture.repository.update("plan", ItineraryDraft("My plan", "Description")))
            assertEquals(HttpMethod.Put, fixture.method)
            assertIs<CatalogResult.Ready<*>>(fixture.repository.updateStop("plan", stop))
            assertTrue(fixture.bodies.last().contains("\"position\":0"))
            assertTrue(fixture.bodies.last().contains("\"arrive_time\":\"09:30\""))
            assertIs<CatalogResult.Ready<*>>(fixture.repository.updateStop("plan", stop.copy(note = "", tips = "", durationMinutes = null, arriveTime = "", travelNote = "")))
            assertTrue(fixture.bodies.last().contains("\"override_note\":null"))
            assertIs<CatalogResult.Ready<*>>(fixture.repository.reorder("plan", listOf(stop)))
            assertIs<CatalogResult.Ready<*>>(fixture.repository.titleDay("plan", 1, "City day"))
            assertIs<CatalogResult.Ready<*>>(fixture.repository.duplicateDay("plan", 1))
            assertIs<ItineraryWriteResult.Completed<*>>(fixture.repository.addStop("plan", "spot", 1))
            assertIs<ItineraryWriteResult.Completed<*>>(fixture.repository.clone("plan"))
            fixture.status = HttpStatusCode.NoContent
            assertEquals(CatalogResult.Ready(Unit), fixture.repository.removeStop("plan", "stop"))
            assertEquals(CatalogResult.Ready(Unit), fixture.repository.delete("plan"))
            fixture.status = HttpStatusCode.ServiceUnavailable
            val count = fixture.writes
            assertEquals(CatalogResult.Maintenance(), fixture.repository.update("plan", ItineraryDraft("My plan", "Description")))
            assertEquals(count + 1, fixture.writes)
            assertTrue(fixture.session.view.value.signedIn)
            fixture.status = HttpStatusCode.Conflict
            assertEquals(CatalogResult.HttpError(409), fixture.repository.removeStop("plan", "stop"))
            assertEquals(CatalogResult.HttpError(422), fixture.repository.updateStop("plan", stop.copy(day = 0)))
            assertEquals(CatalogResult.HttpError(422), fixture.repository.updateStop("plan", stop.copy(position = -1)))
            assertEquals(CatalogResult.HttpError(422), fixture.repository.titleDay("plan", 0, ""))
            assertEquals(CatalogResult.HttpError(422), fixture.repository.duplicateDay("plan", 0))
            assertIs<ItineraryWriteResult.Failed>(fixture.repository.create(ItineraryDraft("", "")))
            assertIs<ItineraryWriteResult.Failed>(fixture.repository.addStop("plan", "", 0))
            assertIs<ItineraryWriteResult.Failed>(fixture.repository.clone(""))
        } finally { fixture.client.close() }
    }
}

internal class ItineraryFixture {
    var record: String? = null
    var storageFailure = false
    var networkFailure = false
    var loseStopResponse = false
    var sequentialKeys = false
    var failSecondStorageWrite = false
    var storageWrites = 0
    var status = HttpStatusCode.OK
    var now = 1_800_000_000_000L
    var owner = "owner"
    var acceptedCloneResponseLost = false
    var nextKey: String? = null
    var beforeMine: suspend () -> Unit = {}
    var beforeMinePage: suspend (Int) -> Unit = {}
    var ownedPlanIds = listOf("plan")
    var transformMineResponse: (Int, String) -> String = { _, envelope -> envelope }
    val minePages = mutableListOf<Int>()
    val postPaths = mutableListOf<String>()
    private val receipts = mutableMapOf<String, String>()
    private val ownedCopies = mutableMapOf<String, String>()
    val key = "01a3185c-5000-7000-8000-000000000001"
    var generatedKeys = 0
    var writes = 0
    val keys = mutableListOf<String?>()
    val bodies = mutableListOf<String>()
    var method = HttpMethod.Get
    var response = """{"id":"plan","locations":[],"title":"My plan","description":"Description","is_owner":true,"day_count":1,"stop_count":1,"stops":[{"id":"stop","spot_id":"spot","day":1,"position":1,"override_note":"Note","override_duration_min":45,"override_tips":"Tips","arrive_time":"09:30","travel_note":"Walk","spot":{"name":"Spot"}}],"days":[{"day":1,"title":"City day"}]}"""
    val client = HttpClient(MockEngine { request ->
        val path = request.url.encodedPath
        val data = when {
            path.endsWith("/login") -> """{"tokens":{"token_type":"Bearer","access_token":"fixture","access_expires_at":"2099-01-01T00:00:00Z","refresh_token":"protected","refresh_expires_at":"2099-02-01T00:00:00Z"}}"""
            path.endsWith("/progress") -> """{"xp_total":0,"level":{"level":1,"code":"explorer","name":"Explorer","xp_floor":0,"xp_to_next_level":1000,"policy_revision":1},"badges":[]}"""
            path.endsWith("/me") -> """{"profile":{"id":"$owner"}}"""
            else -> {
                assertEquals("Bearer fixture", request.headers[HttpHeaders.Authorization])
                method = request.method
                if (request.method != HttpMethod.Get) {
                    writes++; keys.add(request.headers["Idempotency-Key"])
                    bodies.add((request.body as? TextContent)?.text ?: "")
                }
                val key = request.headers["Idempotency-Key"]
                if (request.method == HttpMethod.Post) postPaths += path
                if (request.method == HttpMethod.Post && path.endsWith("/clone") && acceptedCloneResponseLost) {
                    val receipt = receipts.getOrPut(requireNotNull(key)) {
                        response.replace("\"id\":\"plan\"", "\"id\":\"copy-a\"").replace("My plan", "Saved copy A")
                    }
                    ownedCopies["copy-a"] = receipt
                    error("Synthetic accepted clone with lost response")
                }
                if (request.method == HttpMethod.Get && path == "/api/apps/v1/me/itineraries") {
                    val page = requireNotNull(request.url.parameters["page"]).toInt()
                    val perPage = requireNotNull(request.url.parameters["per_page"]).toInt()
                    assertEquals(20, perPage)
                    minePages += page
                    beforeMine()
                    beforeMinePage(page)
                    if (networkFailure) error("Fixture response lost")
                    val all = ownedPlanIds.map { id -> response.replace("\"id\":\"plan\"", "\"id\":\"$id\"") } + ownedCopies.values
                    val totalPages = (all.size + perPage - 1) / perPage
                    val pageData = all.drop((page - 1) * perPage).take(perPage).joinToString(prefix = "[", postfix = "]")
                    val envelope = """{"meta":{"code":"ITINERARIES","pagination":{"page":$page,"per_page":$perPage,"total":${all.size},"total_pages":$totalPages}},"data":$pageData}"""
                    return@MockEngine respond(transformMineResponse(page, envelope), status, headersOf(HttpHeaders.ContentType, "application/json"))
                }
                if (networkFailure) error("Fixture response lost")
                if (request.method == HttpMethod.Post && path.endsWith("/stops") && loseStopResponse) error("Synthetic lost Stop response")
                val result = when {
                    key != null && receipts.containsKey(key) -> receipts.getValue(key)
                    request.method == HttpMethod.Post && ownedCopies.isNotEmpty() -> {
                        val target = if (path.endsWith("/stops")) path.substringAfter("/itineraries/").substringBefore('/') else "plan-b"
                        val title = (request.body as? TextContent)?.text?.let { runCatching { Json.parseToJsonElement(it).jsonObject["title"]?.jsonPrimitive?.content }.getOrNull() } ?: "Plan B"
                        val created = JsonObject(Json.parseToJsonElement(response).jsonObject + mapOf("id" to JsonPrimitive(target), "title" to JsonPrimitive(title))).toString()
                        ownedCopies[target] = created
                        if (key != null) receipts[key] = created
                        created
                    }
                    request.method == HttpMethod.Get && ownedCopies.containsKey(path.substringAfterLast('/')) -> ownedCopies.getValue(path.substringAfterLast('/'))
                    else -> response
                }
                return@MockEngine respond("""{"meta":{"code":"OK"},"data":$result}""", status, headersOf(HttpHeaders.ContentType, "application/json"))
            }
        }
        respond("""{"meta":{"code":"OK"},"data":$data}""", headers = headersOf(HttpHeaders.ContentType, "application/json"))
    })
    private val api = NativeApi(client, "https://fixture.invalid", AppPlatform.ANDROID)
    val session = TravelerSession(api, object : RefreshCredentialStore {
        var credential: String? = null
        override fun read() = credential
        override fun write(credential: String) { this.credential = credential }
        override fun clear() { credential = null }
    }, "en")
    private val storage = object : ItineraryRecoveryStore {
        override fun read(): String? { check(!storageFailure); return record }
        override fun write(record: String) { check(!storageFailure); storageWrites++; check(!failSecondStorageWrite || storageWrites != 2); this@ItineraryFixture.record = record }
        override fun clear() { check(!storageFailure); record = null }
    }
    fun freshKey() {
        val time = now.toString(16).padStart(12, '0')
        nextKey = "${time.take(8)}-${time.drop(8)}-7000-8000-000000000002"
    }
    fun newRepository(consent: TravelerConsentGate? = null) = NativeItineraryApi(api.catalogTransport(), session, storage, {
        generatedKeys++; if (sequentialKeys) key.dropLast(4) + generatedKeys.toString().padStart(4, '0') else nextKey ?: key
    }, { now }, consent)
    val repository = newRepository()
    suspend fun login() { session.login("fixture@example.invalid", "fixture-password") }
}
