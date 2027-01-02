package com.floopel.feature.traveler.data.repository

import com.floopel.feature.traveler.core.network.AppPlatform
import com.floopel.feature.traveler.data.remote.NativeApi
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.RefreshCredentialStore
import com.floopel.feature.traveler.feature.auth.TravelerSession
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import kotlin.test.*

/** Raw Apps 5.10 examples in androidHostTest only, with independent synthetic authenticated clients. */
class NativeTravelerFeedApiTest {
    private val path = "/api/apps/v1/mobile/follows"
    private fun fixture(file: String) = requireNotNull(javaClass.getResourceAsStream("/traveler-feed/$file"))
        .bufferedReader().use { it.readText() }
    private fun JsonObject.text(field: String) = getValue(field).jsonPrimitive.content
    private val cases = Json.parseToJsonElement(fixture("index.json")).jsonObject.getValue("cases")
        .jsonArray.map { it.jsonObject }.associateBy { it.text("id") }
    private val ayu = "00000000-0000-4000-8000-000000000101"
    private val first = "00000000-0000-4000-8000-000000000001"

    internal inner class Viewer(val name: String, storyLimit: Int = 20, locale: String = "id") : AutoCloseable {
        val requests = mutableListOf<String>()
        private var example: JsonObject? = null
        var rawResponse: String? = null
        var status = HttpStatusCode.OK
        fun serve(id: String, change: (String) -> String = { it }) {
            val case = cases.getValue(id)
            assertEquals(name, case.text("actor"))
            example = case
            rawResponse = change(fixture(case.text("file")))
            status = HttpStatusCode.fromValue(case.getValue("status").jsonPrimitive.int)
        }
        private val client = HttpClient(MockEngine { req ->
            val url = req.url.encodedPath
            val payload = when {
                url.endsWith("/login") -> """{"meta":{"code":"OK"},"data":{"tokens":{"token_type":"Bearer","access_token":"fake-$name","access_expires_at":"2099-01-01T00:00:00Z","refresh_token":"fixture","refresh_expires_at":"2099-02-01T00:00:00Z"}}}"""
                url.endsWith("/progress") -> """{"meta":{"code":"OK"},"data":{"xp_total":0,"level":{"level":1,"code":"explorer","name":"Explorer","xp_floor":0,"xp_to_next_level":1000,"policy_revision":1},"badges":[]}}"""
                else -> {
                    assertEquals("Bearer fake-$name", req.headers[HttpHeaders.Authorization])
                    assertEquals("ANDROID", req.headers["X-App-Platform"])
                    assertNull(req.headers[HttpHeaders.Cookie])
                    if (req.method == HttpMethod.Get) {
                        assertEquals(locale, req.headers[HttpHeaders.AcceptLanguage])
                        assertEquals("no-store", req.headers[HttpHeaders.CacheControl])
                    }
                    assertTrue(url.startsWith("$path/"))
                    requests += req.method.value + " " + req.url.fullPath.removePrefix(path)
                    example?.let {
                        val expected = Url("https://fixture.invalid" + it.text("url"))
                        assertEquals(it.text("method"), req.method.value)
                        assertEquals(expected.encodedPath, url)
                        val expectedParams = expected.parameters
                        val params = req.url.parameters
                        assertEquals(expectedParams["limit"] ?: "20", params["limit"] ?: "20")
                        assertEquals(expectedParams["kind"] ?: "all", params["kind"] ?: "all")
                        assertEquals(expectedParams["cursor"], params["cursor"])
                        assertTrue(params.names().all { key -> key in listOf("kind", "limit", "cursor") && params.getAll(key)?.size == 1 })
                        if (req.method == HttpMethod.Put) assertEquals(0, req.body.toByteArray().size)
                    }
                    checkNotNull(rawResponse)
                }
            }
            respond(payload, status, Headers.build {
                append(HttpHeaders.ContentType, if (status.value >= 400) "application/problem+json" else "application/json")
                append(HttpHeaders.CacheControl, "private, no-store")
            })
        })
        private val api = NativeApi(client, "https://fixture.invalid", AppPlatform.ANDROID)
        private val session = TravelerSession(api, object : RefreshCredentialStore {
            override fun read(): String? = null
            override fun write(credential: String) = Unit
            override fun clear() = Unit
        }, locale)
        private val rest = api.catalogTransport()
        val feed = NativeTravelerFeedApi(NativeFollowApi(rest, session), rest, storyLimit)
        suspend fun login() { session.login("$name@example.invalid", "fixture-password") }
        override fun close() = client.close()
    }

    private fun <T> CatalogResult<T>.ready() = assertIs<CatalogResult.Ready<T>>(this).value

    @Test fun aRevisionKeepsItsFirstDateFeedKeySeenAndServerPosition() = runTest {
        Viewer("nara").use { viewer ->
            viewer.login()
            viewer.serve("feed-1")
            val before = viewer.feed.feed(null, null, 2).ready().items
            val original = "2026-11-01T10:00:00Z"
            viewer.serve("feed-1") { body ->
                body.replaceFirst("\"published_at\":", """"first_published_at":"$original","last_published_at":"2027-01-05T00:00:00Z","published_at":""")
            }
            val after = viewer.feed.feed(null, null, 2).ready().items
            assertEquals(before.first().copy(publishedAt = kotlin.time.Instant.parse(original)), after.first())
            assertEquals(before.drop(1), after.drop(1))
        }
    }

    @Test fun profileMatchesThreeFeedPagesAndBothFilters() = runTest {
        Viewer("nara").use { a ->
            a.login()
            val posts = mutableListOf<FriendPost>()
            var cursor: String? = null
            for (i in 1..3) {
                a.serve("feed-$i")
                val page = a.feed.feed(null, cursor, 2).ready()
                assertEquals(2, page.items.size)
                posts += page.items
                cursor = page.next
            }
            assertNull(cursor)
            assertEquals(listOf("ayu", "dimas", "bayu", "ayu", "sita", "intan"), posts.map { it.author.username })
            assertEquals(6, posts.distinctBy { it.key }.size)
            assertEquals("dari-gang-kota-ke-pesisir", posts.first().destination)
            assertEquals("00000000-0000-4000-8000-000000000302", posts[1].destination)
            assertEquals("2027-01-20", posts[1].tripDate)
            assertNull(posts.first().cover)
            assertEquals("Yogyakarta", posts[0].place)
            assertEquals("3 Spot", posts[0].details)
            assertEquals("1 hari", posts[0].badge)
            assertEquals("Prambanan", posts[1].place)
            assertEquals("3 kursi tersisa", posts[1].details)
            assertEquals("Pendaftaran dibuka", posts[1].badge)
            a.serve("profile")
            assertEquals(posts.take(3), a.feed.feed(null, null, 3).ready().items)
            for (kind in FeedKind.entries) {
                a.serve(kind.name.lowercase())
                assertEquals(posts.filter { it.kind == kind }, a.feed.feed(kind, null).ready().items)
            }
        }
        Viewer("no-follow", locale = "en").use {
            it.login()
            it.serve("empty")
            assertTrue(it.feed.feed(null, null).ready().items.isEmpty())
        }
    }

    @Test fun groupsSeparateViewerStateAcrossDevicesAndSeenReplay() = runTest {
        Viewer("nara", storyLimit = 2).use { a ->
            a.login()
            val groups = mutableListOf<StoryAuthor>()
            var cursor: String? = null
            for (i in 1..3) {
                a.serve("stories-$i")
                val page = a.feed.storyAuthors(cursor).ready()
                groups += page.items
                cursor = page.next
            }
            assertNull(cursor)
            assertEquals(listOf("ayu", "dimas", "bayu", "sita", "intan"), groups.map { it.author.username })
            assertEquals(listOf(true, true, true, false, false), groups.map { it.unseen })
            assertEquals(2, groups.first().count)
            assertTrue(a.requests.all { it.startsWith("GET /stories?") })
        }
        Viewer("nara").use { a ->
            a.login()
            a.serve("ayu")
            val group = a.feed.storyItems(ayu, null).ready()
            assertEquals(2, group.items.size)
            assertEquals("Belum dibuka", group.items.last().badge)
            assertEquals("Buka 12/01/2027 09:00 WIB", group.items.last().details)
            assertTrue(group.items.all { !it.seen && it.author.id == ayu })
            val times = listOf("seen", "retry").map { id ->
                a.serve(id)
                a.feed.seen(FeedKind.ITINERARY, first).ready()
                Json.parseToJsonElement(checkNotNull(a.rawResponse)).jsonObject.getValue("data").jsonObject.text("seen_at")
            }
            assertEquals(times.first(), times.last())
            a.serve("revoked")
            assertEquals(404, assertIs<CatalogResult.HttpError>(a.feed.seen(FeedKind.ITINERARY, first)).status)
        }
        Viewer("nara").use { second ->
            second.login()
            second.serve("refreshed")
            val groups = second.feed.storyAuthors(null).ready().items
            assertEquals(listOf("dimas","bayu","ayu","sita","intan"), groups.map { it.author.username })
            assertFalse(groups.single { it.author.id == ayu }.unseen)
        }
        Viewer("rani").use {
            it.login()
            it.serve("rani")
            assertTrue(it.feed.storyAuthors(null).ready().items.all { author -> author.unseen })
        }
    }

    @Test fun rejectMixedVisibilityInvalidTargetsAndCursors() = runTest {
        Viewer("nara").use { a ->
            a.login()
            val page = fixture("feed-1.json")
            a.rawResponse = page.replace("\"Yogyakarta\"", "null").replace("\"3 Spot\"", "null").replace("\"1 hari\"", "null")
            val noLabels = a.feed.feed(null, null, 2).ready().items.first()
            assertEquals(listOf("", "", ""), listOf(noLabels.place, noLabels.details, noLabels.badge))
            val bad = listOf(
                page.replaceFirst("\"kind\"", "\"visibility\":\"private\",\"kind\""),
                page.replace("itinerary", "draft"), page.replace("dari-gang-kota-ke-pesisir", "../private"),
                page.replace("open_trip", "private"), page.replace("published_at", "updated_at"),
                page.replace("2027-01-20", "2027-02-30"), page.replace("trip_id", "slug"),
                page.replace("00000000-0000-4000-8000-000000000302", "bad-id"),
                page.replace("author_ref", "user_ref"), page.replace("next_cursor", "cursor"),
                page.replace("feed1", "bad+/="), page.replace("feed1", "bad cursor"),
                page.replaceFirst("\"meta\": {", "\"meta\": {\"next_cursor\":\"conflict\",")
            )
            for (invalid in bad) {
                assertNotEquals(page, invalid)
                a.rawResponse = invalid
                assertEquals(CatalogResult.InvalidResponse, a.feed.feed(null, null, 2))
            }
            a.rawResponse = page
            assertEquals(CatalogResult.InvalidResponse, a.feed.feed(null, "feed1", 2))
            assertEquals(CatalogResult.InvalidResponse, a.feed.feed(FeedKind.OPEN_TRIP, null))
            a.rawResponse = fixture("ayu.json")
            assertEquals(CatalogResult.InvalidResponse, a.feed.storyItems(first, null))
            a.rawResponse = fixture("seen.json")
            assertEquals(CatalogResult.InvalidResponse, a.feed.seen(FeedKind.ITINERARY, ayu))
            val count = a.requests.size
            assertEquals(CatalogResult.InvalidResponse, a.feed.feed(null, "invalid/cursor"))
            assertEquals(CatalogResult.InvalidResponse, a.feed.storyItems("../author", null))
            assertEquals(CatalogResult.InvalidResponse, a.feed.seen(FeedKind.ITINERARY, "p1/seen"))
            assertEquals(count, a.requests.size)
        }
    }
}
