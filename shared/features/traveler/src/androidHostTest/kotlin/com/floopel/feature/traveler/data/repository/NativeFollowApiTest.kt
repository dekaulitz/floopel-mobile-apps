package com.floopel.feature.traveler.data.repository

import com.floopel.feature.traveler.core.network.AppPlatform
import com.floopel.feature.traveler.core.network.FloopelRestClient
import com.floopel.feature.traveler.data.remote.NativeApi
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.RefreshCredentialStore
import com.floopel.feature.traveler.feature.auth.TravelerSession
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import io.ktor.http.content.TextContent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import kotlin.test.*

/** Synthetic Follow Friend cases and native Apps 6.3 search responses. No runtime files, accounts, network or push. */
class NativeFollowApiTest {
    private fun resource(name: String) = checkNotNull(javaClass.getResourceAsStream("/follow-friend/$name"))
        .bufferedReader().use { it.readText() }
    private fun social(name: String) = checkNotNull(javaClass.getResourceAsStream("/traveler-social/$name.json"))
        .bufferedReader().use { it.readText() }
    private fun cursorOf(name: String) = Json.parseToJsonElement(social(name)).jsonObject.getValue("meta").jsonObject.text("next_cursor")
    private val cases = Json.parseToJsonElement(resource("index.json")).jsonObject.getValue("cases")
        .jsonArray.map { it.jsonObject }.associateBy { it.text("id") }
    private fun JsonObject.text(field: String) = getValue(field).jsonPrimitive.content

    private inner class Actor(val name: String, pageSize: Int = 1) : AutoCloseable {
        val calls = mutableListOf<String>()
        lateinit var case: JsonObject
        var transform: (String) -> String = { it }
        fun expect(id: String) {
            case = cases.getValue(id)
            assertEquals(name, case.text("actor"))
        }
        val key get() = case.text("idempotency_key")
        var retryAfter: String? = null
        val client = HttpClient(MockEngine { request ->
            val path = request.url.encodedPath
            val content = when {
                path.endsWith("/login") -> """{"tokens":{"token_type":"Bearer","access_token":"qa-$name","access_expires_at":"2099-01-01T00:00:00Z","refresh_token":"test","refresh_expires_at":"2099-02-01T00:00:00Z"}}"""
                path.endsWith("/progress") -> """{"xp_total":0,"level":{"level":1,"code":"explorer","name":"Explorer","xp_floor":0,"xp_to_next_level":1000,"policy_revision":1},"badges":[]}"""
                path == "/api/apps/v1/mobile/travelers/search" -> {
                    assertEquals(HttpMethod.Get, request.method)
                    assertEquals("Bearer qa-$name", request.headers[HttpHeaders.Authorization])
                    assertEquals("no-store", request.headers[HttpHeaders.CacheControl])
                    val body = when (request.url.parameters["q"]) {
                        "@ayu" -> when (request.url.parameters["cursor"]) {
                            null -> social("traveler-cursor-first")
                            cursorOf("traveler-cursor-first") -> social("traveler-cursor-last")
                            else -> error("Unexpected Traveler cursor")
                        }
                        "@kosong" -> {
                            assertNull(request.url.parameters["cursor"])
                            val empty = Json.parseToJsonElement(social("empty")).jsonObject
                            val meta = empty.getValue("meta").jsonObject - "pagination" + ("next_cursor" to JsonNull)
                            JsonObject(empty + ("meta" to JsonObject(meta))).toString()
                        }
                        else -> error("Unexpected Traveler keyword")
                    }
                    assertNull(request.url.parameters["page"])
                    assertNull(request.url.parameters["per_page"])
                    assertEquals("20", request.url.parameters["limit"])
                    assertEquals("cursor", request.url.parameters["pagination"])
                    calls += "directory"
                    return@MockEngine respond(transform(body), headers = headersOf(HttpHeaders.ContentType, "application/json"))
                }
                else -> {
                    calls += case.text("id")
                    assertEquals("Bearer qa-$name", request.headers[HttpHeaders.Authorization])
                    assertEquals("ANDROID", request.headers["X-App-Platform"])
                    assertNull(request.headers[HttpHeaders.Cookie])
                    assertEquals(case.text("method"), request.method.value)
                    assertEquals(case.text("url"), request.url.fullPath)
                    assertEquals(case["idempotency_key"]?.jsonPrimitive?.content, request.headers["Idempotency-Key"])
                    assertEquals(case["request"], (request.body as? TextContent)?.text?.let(Json::parseToJsonElement))
                    val headers = Headers.build {
                        append(HttpHeaders.ContentType, case.text("content_type"))
                        case["response_headers"]?.jsonObject?.forEach { (k, v) -> append(k, if (k.equals("Retry-After", true)) retryAfter ?: v.jsonPrimitive.content else v.jsonPrimitive.content) }
                    }
                    return@MockEngine respond(transform(resource(case.text("file"))),
                        HttpStatusCode.fromValue(case.text("status").toInt()), headers)
                }
            }
            respond("""{"meta":{"code":"OK"},"data":$content}""", headers = headersOf(HttpHeaders.ContentType, "application/json"))
        })
        private val api = NativeApi(client, "https://fixture.invalid", AppPlatform.ANDROID)
        private val session = TravelerSession(api, object : RefreshCredentialStore {
            private var stored: String? = null
            override fun read() = stored
            override fun write(credential: String) { stored = credential }
            override fun clear() { stored = null }
        }, "id")
        val repo = NativeFollowApi(api.catalogTransport(), session, pageSize = pageSize)
        suspend fun login() { session.login("$name@example.invalid", "fixture-password") }
        override fun close() = client.close()
    }

    private fun <T> CatalogResult<T>.value() = assertIs<CatalogResult.Ready<T>>(this).value

    @Test fun profileSearchUsesTheNativeSessionAndRejectsInvalidCounts() = runTest {
        Actor("nara", 20).use { reader ->
            reader.login()
            assertEquals(CatalogResult.InvalidResponse, reader.repo.searchTravelers("@ay", null))
            val hits = reader.repo.searchTravelers(" @ayu ", null).value()
            assertEquals(cursorOf("traveler-cursor-first"), hits.nextCursor)
            assertEquals(listOf("directory"), reader.calls)
            val last = reader.repo.searchTravelers("@ayu", hits.nextCursor).value()
            assertNull(last.nextCursor)
            assertEquals(listOf("ayu", "ayulestari"), (hits.items + last.items).map { it.username })
            assertEquals(listOf(0, 2), (hits.items + last.items).map { it.followers })
            assertTrue(reader.repo.searchTravelers("@kosong", null).value().items.isEmpty())
            reader.transform = { it.replace("\"followers_count\": 0", "\"followers_count\": -1") }
            assertEquals(CatalogResult.InvalidResponse, reader.repo.searchTravelers("@ayu", null))
        }
    }

    @Test fun globalCatalogFollowsTheBackendCursorUntilExplicitNull() = runTest {
        val token = cursorOf("catalog-cursor-first")
        val calls = mutableListOf<String?>()
        val client = FloopelRestClient("https://fixture.invalid", HttpClient(MockEngine { request ->
            assertEquals("/api/apps/v1/search", request.url.encodedPath)
            val params = request.url.parameters
            assertEquals("sample", params["q"])
            assertEquals("cursor", params["pagination"])
            assertEquals("20", params["limit"])
            assertNull(params["page"])
            assertNull(params["per_page"])
            calls += params["cursor"]
            respond(social(if (params["cursor"] == null) "catalog-cursor-first" else "catalog-cursor-last"))
        }))
        try {
            val catalog = AppsTravelerCatalog(client)
            val first = catalog.searchPage("sample", "id", null, 20, kind = CatalogKind.SPOT).value()
            assertEquals(token, first.nextCursor)
            val last = catalog.searchPage("sample", "id", first.nextCursor, 20, kind = CatalogKind.SPOT).value()
            assertNull(last.nextCursor)
            assertEquals(listOf("Sample Spot", "Sample Spot B"), (first.items + last.items).map { it.title })
            assertEquals(listOf(null, token), calls)
        } finally {
            client.close()
        }
    }

    @Test fun bothViewerSessionsFollowTheThirteenWireCases() = runTest {
        Actor("rani").use { sender ->
            Actor("dimas").use { recipient ->
                sender.login()
                recipient.login()
                sender.expect("empty")
                assertEquals(FollowStats(0, 0, 0, 0), sender.repo.totals().value())
                sender.expect("before")
                val initial = sender.repo.relation("dimas").value()
                assertEquals(FollowState.NONE, initial.state)
                assertTrue(initial.canRequest)
                assertNull(initial.followers)
                assertNull(initial.incoming)
                val dimas = initial.person
                sender.expect("pending")
                sender.repo.change(dimas, null, FriendAction.REQUEST, sender.key).value()
                recipient.expect("incoming")
                val page = recipient.repo.people(FriendList.INCOMING, null).value()
                assertNull(page.next)
                val row = page.items.single()
                assertEquals("rani", row.person?.username)
                sender.expect("crossed")
                val crossed = sender.repo.relation("dimas").value()
                assertEquals(row.id, crossed.relationId)
                assertEquals(FollowState.PENDING, crossed.state)
                assertEquals(FollowState.PENDING, crossed.incoming?.state)
                assertNotEquals(crossed.relationId, crossed.incoming?.requestId)
                recipient.expect("accepted")
                recipient.repo.change(row.person, row.id, FriendAction.APPROVE, recipient.key).value()
                sender.expect("after")
                val after = sender.repo.relation("dimas").value()
                assertEquals(FollowState.FOLLOWING, after.state)
                assertEquals(crossed.incoming, after.incoming)
                assertFalse(after.canRequest)

                // Alternate server outcomes are separate fixture cases, not additional live actions.
                recipient.expect("rejected")
                recipient.repo.change(row.person, row.id, FriendAction.DECLINE, recipient.key).value()
                recipient.expect("expired")
                assertEquals(409, assertIs<CatalogResult.HttpError>(
                    recipient.repo.change(row.person, row.id, FriendAction.APPROVE, recipient.key)).status)
                sender.expect("wrong-role")
                assertEquals(403, assertIs<CatalogResult.HttpError>(
                    sender.repo.change(dimas, row.id, FriendAction.APPROVE, sender.key)).status)
                sender.expect("conflict")
                assertEquals(409, assertIs<CatalogResult.HttpError>(
                    sender.repo.change(dimas, row.id, FriendAction.CANCEL, sender.key)).status)
                sender.expect("unavailable")
                assertEquals(404, assertIs<CatalogResult.HttpError>(
                    sender.repo.change(dimas, null, FriendAction.REQUEST, sender.key)).status)
                sender.expect("limited")
                val limited = assertIs<CatalogResult.HttpError>(sender.repo.change(dimas, null, FriendAction.REQUEST, sender.key))
                assertEquals(429, limited.status)
                assertEquals(840L, limited.retryAfterSeconds)
                // The transport must not dispatch a second write within Retry-After.
                assertEquals(429, assertIs<CatalogResult.HttpError>(
                    sender.repo.change(dimas, null, FriendAction.REQUEST, sender.key)).status)
                val requests = sender.calls + recipient.calls
                assertEquals(13, requests.size)
                assertEquals(cases.keys, requests.toSet())
            }
        }
    }

    @Test fun longPairLimitsDoNotBlockProfileOrSummaryReads() = runTest {
        for (seconds in listOf(86400L, 604800L)) Actor("rani").use { actor ->
            actor.login()
            actor.expect("before")
            val target = actor.repo.relation("dimas").value().person
            actor.expect("limited")
            actor.retryAfter = seconds.toString()
            val key = actor.key
            val limit = assertIs<CatalogResult.HttpError>(actor.repo.change(target, null, FriendAction.REQUEST, key))
            assertEquals(429, limit.status)
            assertEquals(seconds, limit.retryAfterSeconds)
            actor.expect("empty")
            assertEquals(0, actor.repo.totals().value().sent)
            actor.expect("before")
            actor.repo.relation("dimas").value()
            val repeat = assertIs<CatalogResult.HttpError>(actor.repo.change(target, null, FriendAction.REQUEST, key))
            assertEquals(429, repeat.status)
            assertTrue(checkNotNull(repeat.retryAfterSeconds) in (seconds - 10)..seconds)
            assertEquals(listOf("before", "limited", "empty", "before"), actor.calls)
        }
    }

    @Test fun retryAfterIsScopedToTheOpaqueTargetAndOtherRequestsReachTheServer() = runTest {
        Actor("rani").use { reader ->
            reader.login()
            reader.expect("before")
            val first = reader.repo.relation("dimas").value().person
            reader.expect("limited")
            assertEquals(429, assertIs<CatalogResult.HttpError>(
                reader.repo.change(first, null, FriendAction.REQUEST, reader.key)).status)
            val other = first.copy(id = "00000000-0000-4000-8000-000000000987", username = "bayu")
            reader.expect("pending")
            reader.case = JsonObject(reader.case + ("request" to buildJsonObject {
                put("target_ref", other.id)
                put("username", other.username)
            }))
            reader.repo.change(other, null, FriendAction.REQUEST, reader.key).value()
            reader.expect("before")
            assertNotNull(reader.repo.relation("dimas").value().retryAt)
            reader.expect("limited")
            assertEquals(429, assertIs<CatalogResult.HttpError>(
                reader.repo.change(first.copy(username = "renamed"), null, FriendAction.REQUEST, reader.key)).status)
            assertEquals(listOf("before", "limited", "pending", "before"), reader.calls)
        }
    }

    @Test fun suspendedRowIgnoresUnexpectedIdentityAndPreservesOnlyDirectionAndRequestId() = runTest {
        Actor("dimas").use { viewer ->
            viewer.login()
            viewer.expect("incoming")
            // Additional defensive case derived locally. It is not one of the thirteen server examples.
            viewer.case = JsonObject(viewer.case + ("url" to JsonPrimitive(
                viewer.case.text("url").replace("/incoming?", "/suspended?"))))
            viewer.transform = { it.replace("pending", "suspended") }
            val incoming = viewer.repo.people(FriendList.SUSPENDED, null).value().items.single()
            assertNull(incoming.person)
            assertEquals(true, incoming.suspendedIncoming)
            viewer.transform = { it.replace("pending", "suspended").replace("incoming", "outgoing") }
            val outgoing = viewer.repo.people(FriendList.SUSPENDED, null).value().items.single()
            assertNull(outgoing.person)
            assertEquals(false, outgoing.suspendedIncoming)
            assertEquals(incoming.id, outgoing.id)
        }
    }

    @Test fun unboundOrWrongDirectionNeverBecomesAnActionableProfile() = runTest {
        Actor("dimas").use { viewer ->
            viewer.login()
            viewer.expect("incoming")
            viewer.transform = { it.replace("incoming", "outgoing") }
            assertEquals(CatalogResult.InvalidResponse, viewer.repo.people(FriendList.INCOMING, null))
            viewer.transform = { it.replace("pending", "suspended") }
            assertEquals(CatalogResult.InvalidResponse, viewer.repo.people(FriendList.INCOMING, null))
            assertEquals(CatalogResult.InvalidResponse, viewer.repo.relation("../other"))
            assertEquals(CatalogResult.InvalidResponse, viewer.repo.people(FriendList.SENT, "1&other"))
            assertEquals(CatalogResult.InvalidResponse,
                viewer.repo.change(FriendAccount("value", "name", "Name"), null, FriendAction.REQUEST, "invalid"))
            assertEquals(2, viewer.calls.size)
        }
    }
}
