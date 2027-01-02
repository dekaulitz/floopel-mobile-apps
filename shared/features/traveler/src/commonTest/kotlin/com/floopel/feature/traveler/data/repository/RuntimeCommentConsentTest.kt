package com.floopel.feature.traveler.data.repository

import com.floopel.feature.traveler.core.network.AppPlatform
import com.floopel.feature.traveler.data.remote.NativeApi
import com.floopel.feature.traveler.domain.model.CatalogResult
import com.floopel.feature.traveler.domain.model.CommentReportReason
import com.floopel.feature.traveler.domain.model.CommentTarget
import com.floopel.feature.traveler.domain.model.OperationResult
import com.floopel.feature.traveler.domain.repository.*
import com.floopel.feature.traveler.travelerRuntime
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlin.test.*

/** Only the transport and device storage are substitutes. Use the gate actually installed by Traveler. */
class RuntimeCommentConsentTest {
    @Test fun concurrentWritesRecheckConsentAndNeverAutoAccept() = runTest {
        withRuntime {
            assertEquals(CatalogResult.Ready(emptyList()), runtime.legal.pending("id"))
            val release = CompletableDeferred<Unit>()
            val firstRead = CompletableDeferred<Unit>()
            val secondRead = CompletableDeferred<Unit>()
            edition = {
                if (!firstRead.complete(Unit)) secondRead.complete(Unit)
                release.await()
            }
            pending = true
            val create = async { comments.create(CommentTarget.SPOT, "spot", "Hello", null) }
            val like = async { comments.like(commentId, true, key) }
            try {
                secondRead.await()
                assertTrue(writes.isEmpty())
            } finally {
                release.complete(Unit)
            }
            val expected = OperationResult.NotSent(CatalogResult.HttpError(409, code = "LEGAL_CONSENT_REQUIRED"))
            assertEquals(expected, create.await())
            assertEquals(expected, like.await())
            assertEquals(expected, comments.report(commentId, CommentReportReason.SPAM, "", key))
            assertTrue(writes.isEmpty())

            // A separate review has completed. Only a new explicit action may write.
            pending = false
            assertIs<CatalogResult.Ready<*>>(comments.like(commentId, true, key))
            val request = writes.single()
            assertEquals("/api/apps/v1/comments/$commentId/like", request.url.encodedPath)
            assertEquals(key, request.headers["Idempotency-Key"])
        }
    }

    @Test fun anEarlierAccountsPendingDocumentCannotBlockTheNextAccount() = runTest {
        withRuntime {
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            pending = true
            edition = { started.complete(Unit); release.await() }
            val old = async { comments.like(commentId, true, key) }
            try {
                started.await()
                val before = runtime.identity.generation
                runtime.identity.login("second@example.invalid", "fixture")
                assertNotEquals(before, runtime.identity.generation)
                pending = false
            } finally {
                release.complete(Unit)
            }
            assertEquals(OperationResult.NotSent(CatalogResult.HttpError(401)), old.await())
            assertTrue(writes.isEmpty())
            assertIs<CatalogResult.Ready<*>>(comments.like(commentId, true, key))
            assertEquals("Bearer second", writes.single().headers[HttpHeaders.Authorization])
        }
    }

    @Test fun invalidPendingDocumentCannotAuthorizeAWrite() = runTest {
        withRuntime {
            pending = true
            servedVersion = "3.0"
            assertEquals(OperationResult.NotSent(CatalogResult.InvalidResponse), comments.like(commentId, true, key))
            assertTrue(writes.isEmpty())
        }
    }

    @Test fun cancellationDuringReviewDoesNotWriteOrReplay() = runTest {
        withRuntime {
            val started = CompletableDeferred<Unit>()
            pending = true
            edition = { started.complete(Unit); kotlinx.coroutines.awaitCancellation() }
            val cancelled = async { comments.create(CommentTarget.SPOT, "spot", "Hello", null) }
            started.await()
            cancelled.cancel()
            cancelled.join()
            assertTrue(cancelled.isCancelled)
            assertTrue(writes.isEmpty())
        }
    }

    private suspend fun withRuntime(test: suspend CommentFixture.() -> Unit) {
        val fixture = CommentFixture()
        try {
            fixture.runtime.identity.login("first@example.invalid", "fixture")
            fixture.test()
        } finally {
            fixture.runtime.close()
        }
    }
}

internal class CommentFixture {
    val commentId = "00000000-0000-4000-8000-000000000001"
    val key = "00000000-0000-4000-8000-000000000002"
    var pending = false
    var servedVersion = "2.0"
    var createConflict: String? = null
    var edition: suspend () -> Unit = {}
    private var account = "first"
    private val engine = MockEngine { request ->
        val data = when (val path = request.url.encodedPath) {
            "/api/apps/v1/me" -> if (pending) """{"pending_reconsent":[{"doc_type":"terms","version":"2.0"}]}"""
                else """{"pending_reconsent":[]}"""
            "/api/apps/v1/legal/terms/2.0" -> {
                edition()
                """{"doc_type":"terms","version":"$servedVersion","locale_served":"id","content_html":"Terms","content_hash":"served-hash"}"""
            }
            "/api/apps/v1/comments/$commentId/like" -> """{"comment_id":"$commentId","like_count":1,"liked":true}"""
            else -> when {
                path.startsWith("/api/apps/v1/comment-threads/") && request.method == HttpMethod.Post -> {
                    createConflict?.let { code ->
                        return@MockEngine respond(
                            """{"type":"about:blank","title":"Conflict","status":409,"code":"$code"}""",
                            HttpStatusCode.Conflict, headersOf(HttpHeaders.ContentType, "application/problem+json"))
                    }
                    """{"id":"$commentId","author":{"username":"fixture"},"body":"Hello","status":"visible","like_count":0,"liked":false,"created_at":"2026-01-01T00:00:00Z"}"""
                }
                path.endsWith("/login") -> {
                    val token = account
                    account = "second"
                    """{"tokens":{"token_type":"Bearer","access_token":"$token","access_expires_at":"2099-01-01T00:00:00Z","refresh_token":"fixture","refresh_expires_at":"2099-02-01T00:00:00Z"}}"""
                }
                path.endsWith("/progress") -> """{"xp_total":0,"level":{"level":1,"code":"explorer","name":"Explorer","xp_floor":0,"xp_to_next_level":1000,"policy_revision":1},"badges":[]}"""
                else -> error("Unexpected endpoint $path")
            }
        }
        respond("""{"meta":{"code":"OK"},"data":$data}""", headers = headersOf(HttpHeaders.ContentType, "application/json"))
    }
    val writes get() = engine.requestHistory.filter { it.method != HttpMethod.Get && !it.url.encodedPath.endsWith("/login") }
    val runtime = travelerRuntime(
        NativeApi(HttpClient(engine), "https://fixture.invalid", AppPlatform.ANDROID),
        refreshStore = object : RefreshCredentialStore {
            override fun read(): String? = null
            override fun write(credential: String) = Unit
            override fun clear() = Unit
        },
        itineraryStore = object : ItineraryRecoveryStore {
            override fun read(): String? = null
            override fun write(record: String) = error("Unexpected itinerary write")
            override fun clear() = Unit
        },
        tripStore = TripTestRecoveryStore(), distributionStore = TripTestRecoveryStore(),
        questGroupStore = TripTestRecoveryStore(), mediaStore = TripTestRecoveryStore(),
        creationRouteStore = TripTestRecoveryStore(), newOperationKey = { key },
        startup = object : TravelerStartupRepository {
            override suspend fun read() = TravelerIntroProgress(completed = true)
            override suspend fun saveStep(step: Int) = error("Unexpected onboarding")
            override suspend fun complete() = error("Unexpected onboarding")
        },
    )
    val comments = requireNotNull(runtime.comments)
}
