package com.floopel.traveler

import android.content.Intent
import android.os.SystemClock
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.CatalogResult
import com.floopel.traveler.platform.storage.AndroidRefreshCredentialStore
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Explicit live-development check after the user completes Google Login.
 * Uses the default Activity owner and encrypted store, without logging in, logging out,
 * changing clocks/TTLs, or copying credentials out of the app process.
 */
@RunWith(AndroidJUnit4::class)
class TravelerLiveGoogleSessionTest {
    @Test fun coldOwnersRotateTheStoredSessionAndPreserveItsAbsoluteExpiry(): Unit = runBlocking {
        val arguments = InstrumentationRegistry.getArguments()
        assumeTrue("Opt in only after an authorized development sign-in",
            arguments.getString("floopelLiveGoogleSession") == "true")
        check(BuildConfig.DEBUG && BuildConfig.APPLICATION_ID.endsWith(".dev"))
        check(arguments.getString("floopelExpectedOrigin") == BuildConfig.API_ORIGIN)

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val scope = MessageDigest.getInstance("SHA-256").digest(BuildConfig.API_ORIGIN.toByteArray())
            .take(8).joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
        val store = AndroidRefreshCredentialStore(context, scope)
        val beforeLaunch = store.read()
        assertTrue("Complete the authorized Google sign-in before this test", !beforeLaunch.isNullOrBlank())

        val first = restoreAndRead()
        assertTrue("Cold restore must rotate the previous credential", first.refreshToken != beforeLaunch)
        assertTrue("Owner must persist its successor before exposing the session", store.read() == first.refreshToken)

        // Real JWT issuers can use whole-second timestamps. No server/client clock is changed.
        SystemClock.sleep(1_100)
        val second = restoreAndRead()
        assertTrue("Refresh must rotate again through the next owner", second.refreshToken != first.refreshToken)
        assertTrue("Refresh must issue a changed access token", second.accessToken != first.accessToken)
        assertTrue("Refresh expiry is absolute, not sliding", second.refreshExpiry == first.refreshExpiry)
        assertTrue("The encrypted store must contain the current successor", store.read() == second.refreshToken)
        assertTrue("Native sessions require Bearer tokens", first.tokenType == "Bearer" && second.tokenType == "Bearer")
        assertTrue("Access must remain valid", second.accessExpiry.isAfter(Instant.now()))
        assertTrue("Refresh must remain valid", second.refreshExpiry.isAfter(Instant.now()))
        if (arguments.getString("floopelExpectAvatar") == "true") {
            assertTrue("The confirmed profile photo must be present", second.avatarAvailable)
        }

        // Only booleans, public build metadata and expiry timestamps leave memory.
        val report = JSONObject().apply {
            put("application_id", BuildConfig.APPLICATION_ID)
            put("owner_restore_count", 2)
            put("protected_profile_reads", 2)
            put("refresh_rotated_on_each_restore", true)
            put("access_token_changed", true)
            put("secure_store_matches_current_refresh", true)
            put("absolute_refresh_expiry_preserved", true)
            put("token_type", second.tokenType)
            put("access_expires_at", second.accessExpiry.toString())
            put("refresh_expires_at", second.refreshExpiry.toString())
            put("avatar_url_present", second.avatarAvailable)
        }
        File(context.getExternalFilesDir(null), "audit/live-google-session.json").apply {
            parentFile?.mkdirs()
            writeText(report.toString(2))
        }
    }

    private suspend fun restoreAndRead(): TokenSnapshot {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        return ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use { scenario ->
            var runtime: TravelerRuntime? = null
            scenario.onActivity { activity ->
                runtime = ViewModelProvider(activity)[TravelerRuntimeOwner::class.java].runtime
            }
            val current = checkNotNull(runtime)
            val identity = withTimeout(30_000) {
                current.identity.view.first { it.signedIn || !it.busy && it.failure != null }
            }
            assertTrue("The real persisted session must restore successfully", identity.signedIn)
            val profile = current.account.profile()
            assertTrue("Protected profile read must succeed after rotation", profile is CatalogResult.Ready)
            val avatarAvailable = profile is CatalogResult.Ready && !profile.value.avatarUrl.isNullOrBlank()
            TokenSnapshot.read(current, avatarAvailable)
        }
    }

    /** Test-only read access avoids adding a credential/debug API to production code. */
    private class TokenSnapshot(
        val tokenType: String,
        val accessToken: String,
        val refreshToken: String,
        val accessExpiry: Instant,
        val refreshExpiry: Instant,
        val avatarAvailable: Boolean,
    ) {
        override fun toString() = "TokenSnapshot([REDACTED])"

        companion object {
            fun read(runtime: TravelerRuntime, avatarAvailable: Boolean): TokenSnapshot {
                val session = checkNotNull(field(runtime.identity, "session"))
                val tokens = checkNotNull(field(session, "tokens"))
                return TokenSnapshot(text(tokens, "tokenType"), text(tokens, "accessToken"),
                    text(tokens, "refreshToken"), Instant.parse(text(tokens, "accessExpiresAt")),
                    Instant.parse(text(tokens, "refreshExpiresAt")), avatarAvailable)
            }

            private fun field(owner: Any, name: String): Any? =
                owner.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(owner)

            private fun text(owner: Any, name: String): String = checkNotNull(field(owner, name) as? String)
        }
    }
}
