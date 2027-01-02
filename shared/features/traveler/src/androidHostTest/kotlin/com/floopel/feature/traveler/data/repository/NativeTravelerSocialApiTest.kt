package com.floopel.feature.traveler.data.repository

import com.floopel.feature.traveler.core.network.AppPlatform
import com.floopel.feature.traveler.data.remote.NativeApi
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.RefreshCredentialStore
import com.floopel.feature.traveler.feature.auth.TravelerSession
import com.floopel.feature.traveler.presentation.Destination
import com.floopel.feature.traveler.presentation.friends.routeOrNull
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import io.ktor.http.content.TextContent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import kotlin.test.*

/** Apps 5.11 response bodies, native bearer requests only. No account or delivery service. */
class NativeTravelerSocialApiTest {
    private val key = "00000000-0000-4000-8000-000000000915"
    private val muteKey = "00000000-0000-4000-8000-000000000916"
    private val relation = "00000000-0000-4000-8000-000000000001"
    private fun fixture(file: String) = checkNotNull(javaClass.getResourceAsStream("/$file.json"))
        .bufferedReader().use { it.readText() }

    private inner class Reader : AutoCloseable {
        var prefs = "preferences"
        var mute = "mute"
        val calls = mutableListOf<String>()
        val client = HttpClient(MockEngine { request ->
            val path = request.url.encodedPath
            val headers = headersOf(HttpHeaders.ContentType, "application/json")
            if (path.endsWith("/login")) return@MockEngine respond(
                """{"meta":{"code":"OK"},"data":{"tokens":{"token_type":"Bearer","access_token":"test-viewer","access_expires_at":"2099-01-01T00:00:00Z","refresh_token":"test","refresh_expires_at":"2099-02-01T00:00:00Z"}}}""", headers = headers)
            if (path.endsWith("/progress")) return@MockEngine respond(
                """{"meta":{"code":"OK"},"data":{"xp_total":0,"level":{"level":1,"code":"explorer","name":"Explorer","xp_floor":0,"xp_to_next_level":1000,"policy_revision":1},"badges":[]}}""", headers = headers)
            assertEquals("Bearer test-viewer", request.headers[HttpHeaders.Authorization])
            assertNull(request.headers[HttpHeaders.Cookie])
            calls += request.method.value + " " + path
            val write = request.method == HttpMethod.Put
            assertEquals(when {
                !write -> null
                path.endsWith("/mute") -> muteKey
                else -> key
            }, request.headers["Idempotency-Key"])
            val body = (request.body as? TextContent)?.text?.let(Json::parseToJsonElement)
            val file = when (path) {
                "/api/apps/v1/mobile/follows/preferences" -> {
                    if (write) {
                        assertEquals(Json.parseToJsonElement(fixture("traveler-social/preferences-on")).jsonObject["data"], body)
                        prefs = "preferences-on"
                    }
                    prefs
                }
                "/api/apps/v1/mobile/follows/profiles/ayu" -> return@MockEngine respond(fixture("follow-friend/after"), headers = headers)
                "/api/apps/v1/mobile/follows/requests/$relation/mute" -> {
                    if (write) {
                        assertEquals(buildJsonObject { put("muted", true) }, body)
                        mute = "mute-on"
                    }
                    mute
                }
                "/api/apps/v1/notifications" -> {
                    assertEquals(HttpMethod.Get, request.method)
                    assertEquals("20", request.url.parameters["per_page"])
                    "inbox"
                }
                else -> error("Unexpected endpoint")
            }
            respond(fixture("traveler-social/$file"), headers = headers)
        })
        val api = NativeApi(client, "https://fixture.invalid", AppPlatform.ANDROID)
        val session = TravelerSession(api, object : RefreshCredentialStore {
            private var stored: String? = null
            override fun read() = stored
            override fun write(credential: String) { stored = credential }
            override fun clear() { stored = null }
        }, "id")
        val rest = api.catalogTransport()
        val follow = NativeFollowApi(rest, session)
        val repo = NativeTravelerSocialApi(follow, NativeTravelerFeedApi(follow, rest), session)
        suspend fun login() = session.login("viewer@example.invalid", "synthetic")
        override fun close() = client.close()
    }
    private fun <T> CatalogResult<T>.ready() = assertIs<CatalogResult.Ready<T>>(this).value

    @Test fun preferenceAndMuteAreIndependentAndUseTheOutgoingRelation() = runTest {
        Reader().use { r ->
            r.login()
            val original = r.repo.preferences().ready()
            assertEquals(FriendPush(true, true, false, true), original)
            assertIs<CatalogResult.InvalidResponse>(r.repo.savePreferences(original, "bad-key"))
            r.repo.savePreferences(original.copy(itinerary = true), key).ready()
            val profile = r.repo.relation("ayu").ready()
            assertEquals(false, profile.muted)
            assertEquals(FollowState.PENDING, profile.incoming?.state)
            r.repo.change(profile.person, profile.relationId, FriendAction.MUTE, muteKey).ready()
            assertEquals(true, r.repo.relation("ayu").ready().muted)
            assertEquals(original.copy(itinerary = true), r.repo.preferences().ready())
            assertEquals(2, r.calls.count { it.startsWith("PUT ") })
        }
    }

    @Test fun inboxUsesRegisteredTargetsWithoutProfileLookupsOrWritesAndCanBeDisabled() = runTest {
        Reader().use { r ->
            r.login()
            val page = NativeNotificationApi(r.rest, r.session, true).notifications(1, null, "id").ready()
            assertEquals(1, r.calls.size)
            val targets = page.items.map { checkNotNull(it.friend?.routeOrNull()) }
            assertEquals(listOf(Destination.FRIENDS, Destination.PUBLIC_PROFILE, Destination.PUBLIC_PLAN,
                Destination.APPLY), targets.map { it.destination })
            assertEquals("ayulestari", targets[1].id)
            assertEquals("jelajah-kota", targets[2].id)
            assertTrue(targets.zip(page.items).all { (route, notice) -> route.id != notice.id })
            assertTrue(NativeNotificationApi(r.rest, r.session).notifications(1, null, "id").ready().items.all { it.friend == null })
            assertEquals(2, r.calls.size)
        }
    }

    @Test fun revokedMismatchedAndUnsafeTargetsNeverOpenOrRetainSubject() {
        val raw = Json.parseToJsonElement(fixture("traveler-social/inbox")).jsonObject.getValue("data").jsonArray
        for (item in raw) {
            val dto = decodeNotification(item.jsonObject)
            for (url in listOf(null, "/profiles/../b", "/profiles/%2F", "https://invalid.test", dto.targetUrl + "?id=1",
                if (dto.kind == "follow.approved") "/public-itineraries/wrong" else "/profiles/wrong")) {
                val event = checkNotNull(dto.copy(targetUrl = url).toDomain(true).friend)
                assertNull(event.routeOrNull())
                assertTrue(event.subject.isEmpty())
            }
        }
    }
}
