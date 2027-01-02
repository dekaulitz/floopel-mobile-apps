package com.floopel.feature.traveler.data.repository

import com.floopel.feature.traveler.core.network.AppPlatform
import com.floopel.feature.traveler.data.remote.NativeApi
import com.floopel.feature.traveler.domain.repository.RefreshCredentialStore
import com.floopel.feature.traveler.feature.auth.TravelerSession
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class NativeIdentityRestoreCoordinationTest {
    @Test fun foregroundAndBackgroundRestoreAwaitOneRefreshRotation() = runTest {
        val gate = CompletableDeferred<Unit>()
        var refreshes = 0
        val client = HttpClient(MockEngine(MockEngineConfig().apply {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler { request ->
                if (request.url.encodedPath.endsWith("/refresh")) {
                    refreshes++; gate.await()
                    respond("""{"meta":{},"data":{"token_type":"Bearer","access_token":"fixture","access_expires_at":"2099-01-01T00:00:00Z","refresh_token":"rotated-fixture","refresh_expires_at":"2099-02-01T00:00:00Z"}}""")
                } else respond("""{"meta":{},"data":{"xp_total":0,"level":{"level":1,"code":"explorer","name":"Explorer","xp_floor":0,"xp_to_next_level":1000,"policy_revision":1},"badges":[]}}""")
            }
        }))
        val store = object : RefreshCredentialStore {
            var credential: String? = "saved-fixture"
            override fun read() = credential
            override fun write(credential: String) { this.credential = credential }
            override fun clear() { credential = null }
        }
        try {
            val api = NativeApi(client, "https://fixture.invalid", AppPlatform.ANDROID)
            val identity = NativeTravelerIdentity(TravelerSession(api, store, "en", { 0L }), api)
            val background = async { identity.restore() }
            runCurrent()
            val foreground = async { identity.restore() }
            runCurrent()
            assertFalse(background.isCompleted); assertFalse(foreground.isCompleted)
            gate.complete(Unit); awaitAll(background, foreground)
            assertEquals(1, refreshes)
            assertEquals("rotated-fixture", store.credential)
            assertTrue(identity.view.first().signedIn)
        } finally { gate.complete(Unit); client.close() }
    }
}
