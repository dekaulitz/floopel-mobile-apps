package com.floopel.traveler

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import com.floopel.feature.traveler.links.TravelerPublicLinks
import com.floopel.feature.traveler.testing.TravelerFigmaFixture
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/** Native screens only. Providers, email delivery and network calls never leave the test. */
@RunWith(AndroidJUnit4::class)
class TravelerProviderHandoffTest {
    @get:Rule val locale: org.junit.rules.TestRule = IndonesianLocaleRule()
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val f = TravelerFigmaFixture()
    private val base = f.runtime
    private val challenge = GoogleSignInChallenge("A".repeat(43), "B".repeat(42) + "A")
    private val logins = AtomicInteger()
    private val links = AtomicInteger()
    private val resets = AtomicInteger()
    private val deliveries = AtomicInteger()
    private val selections = AtomicInteger()
    private val result = CompletableDeferred<String?>()

    private fun launch(signedIn: Boolean = false, policy: TravelerAppUpdateRepository? = null,
        openUpdate: (String) -> Boolean = { error("No store expected") }) {
        if (!signedIn) f.base.identityState.value = TravelerIdentityView(generation = 2)
        val identity = object : TravelerIdentity by base.identity {
            override suspend fun googleSignInChallenge() = CatalogResult.Ready(challenge)
            override suspend fun loginGoogle(idToken: String, challengeId: String) { logins.incrementAndGet() }
        }
        val account = object : TravelerAccountRepository by base.account {
            override suspend fun security() = CatalogResult.Ready(CredentialCapabilities(true, false))
            override suspend fun requestGoogleLinkChallenge(expectedGeneration: Long) = CatalogResult.Ready(challenge)
            override suspend fun linkGoogleIdentity(currentPassword: String, idToken: String, challengeId: String,
                expectedGeneration: Long): CatalogResult<Unit> {
                links.incrementAndGet()
                return CatalogResult.InvalidResponse
            }
        }
        val registration = object : TravelerRegistrationRepository by base.registration {
            override suspend fun forgotPassword(email: String): RegistrationResult<Int> {
                assertEquals("qa@example.invalid", email)
                deliveries.incrementAndGet()
                return RegistrationResult.Ready(60)
            }
            override suspend fun resetPassword(token: String, password: String): RegistrationResult<Unit> {
                resets.incrementAndGet()
                return RegistrationResult.Ready(Unit)
            }
        }
        val app = TravelerRuntime(identity, base.catalog, base.itineraries, base.distribution, base.trips,
            base.notifications, account, base.legal, registration, base.publicContent, base.savedSpots,
            base.questGroups, base.newOperationKey, base.startup, appUpdate = policy)
        ui.runOnUiThread { WindowCompat.enableEdgeToEdge(ui.activity.window) }
        ui.setContent {
            IndonesianTestContent {
                TravelerApp(app, {}, googleSignIn = { nonce ->
                    check(nonce == challenge.nonce)
                    selections.incrementAndGet()
                    result.await()
                }, openUpdate = openUpdate, backHandler = { enabled, back -> BackHandler(enabled, back) })
            }
        }
    }

    private fun waitFor(matcher: SemanticsMatcher) {
        ui.waitUntil(8_000) { ui.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("handoffEvidence") != "true") return
        val file = requireNotNull(ui.activity.getExternalFilesDir("visual577")).resolve("$name.png")
        val bitmap = ui.onRoot().captureToImage().asAndroidBitmap()
        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    @Test fun cancelledSignInReturnsToEnabledLoginWithoutAuthentication() {
        launch()
        waitFor(hasTestTag("login-google") and isEnabled())
        val google = ui.onNodeWithTag("login-google").performScrollTo().assertIsDisplayed()
        capture("login-before")
        google.performClick()
        try {
            ui.waitUntil(5_000) { selections.get() == 1 }
            google.assertIsNotEnabled()
        } finally { result.complete(null) }
        waitFor(hasTestTag("login-google") and isEnabled())
        google.assertIsEnabled()
        ui.onNodeWithTag("login-forgot").assertIsEnabled()
        ui.onNodeWithTag("navigation-home").assertDoesNotExist()
        assertEquals(0, logins.get())
        assertFalse(f.base.identityState.value.signedIn)
        capture("login-return")
    }

    @Test fun unavailableProviderRestoresEmailAndGoogleActions() {
        result.completeExceptionally(IllegalStateException("No synthetic credential"))
        launch()
        waitFor(hasTestTag("login-google") and isEnabled())
        ui.onNodeWithTag("login-google").performScrollTo().performClick()
        waitFor(hasText("Belum bisa masuk dengan Google.", substring = true))
        ui.onNodeWithText("belum tersedia pada versi ini", substring = true).assertDoesNotExist()
        ui.onNodeWithTag("traveler-top-bar").assertDoesNotExist()
        ui.onNodeWithTag("login-google").assertIsEnabled()
        ui.onNodeWithTag("login-email").assertIsEnabled()
        assertEquals(1, selections.get())
        assertEquals(0, logins.get())
        assertFalse(f.base.identityState.value.signedIn)
        capture("login-unavailable")
    }

    /** Ask the installed package manager about routing without starting another activity. */
    @Test fun privateReaderAndEmailResetRemainOutsidePublicAppLinks() {
        val context = ui.activity
        val origin = BuildConfig.PUBLIC_WEB_ORIGIN.trimEnd('/')
        val links = TravelerPublicLinks(origin)
        fun resolves(address: String): Boolean {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(address))
                .addCategory(Intent.CATEGORY_BROWSABLE).setPackage(context.packageName)
            return context.packageManager.queryIntentActivities(intent, 0).isNotEmpty()
        }
        for (locale in listOf("id", "en")) {
            val publicReader = "$origin/$locale/public-itineraries/example"
            assertEquals(origin.isNotBlank(), resolves(publicReader))
            assertEquals(origin.isNotBlank(), links.parse(publicReader) != null)
            for (path in listOf("reset-password", "shared-itineraries/example")) {
                val address = "$origin/$locale/$path"
                assertFalse(resolves(address))
                assertNull(links.parse(address))
            }
        }
    }

    @Test fun cancelledAccountSelectionClearsPasswordAndNeverLinks() {
        launch(signedIn = true)
        waitFor(hasTestTag("navigation-profile"))
        ui.onNodeWithTag("navigation-profile").performClick()
        ui.onNodeWithContentDescription("Pengaturan").performClick()
        ui.onNodeWithText("Keamanan dan Google").performScrollTo().performClick()
        waitFor(hasText("Kelola Google"))
        ui.onNodeWithText("Kelola Google").performScrollTo().performClick()
        val select = ui.onNodeWithText("Pilih akun Google").assertIsNotEnabled()
        capture("link-before")
        assertEquals(0, selections.get())
        ui.onNode(hasSetTextAction()).performTextInput("fixture-password")
        select.performScrollTo().assertIsEnabled().performClick()
        try { ui.waitUntil(5_000) { selections.get() == 1 } }
        finally { result.complete(null) }
        waitFor(hasSetTextAction() and isEnabled())
        select.assertIsNotEnabled()
        val cleared = ui.onNode(hasSetTextAction()).fetchSemanticsNode().config[SemanticsProperties.EditableText]
        assertTrue(cleared.text.isEmpty())
        ui.runOnUiThread { androidx.core.view.WindowCompat.getInsetsController(ui.activity.window,
            ui.activity.window.decorView).hide(androidx.core.view.WindowInsetsCompat.Type.ime()) }
        ui.waitUntil(4_000) { androidx.core.view.ViewCompat.getRootWindowInsets(ui.activity.window.decorView)
            ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) != true }
        capture("link-return")
        ui.onNodeWithText("Batal").performScrollTo().performClick()
        waitFor(hasText("Kelola Google"))
        assertEquals(0, links.get())
        assertTrue(f.base.identityState.value.signedIn)
    }

    @Test fun emailRecoveryStopsAtInboxAndReturnsToLogin() {
        launch()
        waitFor(hasTestTag("login-forgot"))
        ui.onNodeWithTag("login-forgot").performScrollTo().performClick()
        val request = ui.onNodeWithText("Kirim tautan pemulihan").assertIsNotEnabled()
        capture("reset-before")
        ui.onNode(hasSetTextAction()).performTextInput("qa@example.invalid")
        request.performScrollTo().assertIsEnabled().performClick()
        waitFor(hasText("Periksa kotak masuk"))
        capture("reset-check-inbox")
        ui.onNodeWithText("Kembali ke login").performScrollTo().performClick()
        waitFor(hasTestTag("login-google") and isEnabled())
        assertEquals(1, deliveries.get())
        assertEquals(0, resets.get())
        assertFalse(f.base.identityState.value.signedIn)
    }

    @Test fun failedStoreOpenThenResumeRechecksAndKeepsRequiredGate() {
        val url = "https://play.google.com/store/apps/details?id=" + ui.activity.packageName
        val checks = AtomicInteger()
        val opened = mutableListOf<String>()
        val policy = object : TravelerAppUpdateRepository {
            override val cached = AppUpdateEvaluation.Configured(true, "fixture", url, UpdateVersionNames("2.1.0", "2.4.0"))
            override suspend fun check(): CatalogResult<AppUpdateEvaluation> {
                checks.incrementAndGet()
                return CatalogResult.Ready(cached)
            }
        }
        launch(policy = policy, openUpdate = { opened.add(it); opened.size > 1 })
        waitFor(hasText("Buka Google Play"))
        val open = ui.onNodeWithText("Buka Google Play").performScrollTo()
        capture("upgrade-before")
        open.performClick()
        waitFor(hasText("Google Play belum terbuka"))
        capture("upgrade-failure")
        open.performScrollTo().performClick()
        ui.onNodeWithText("Google Play belum terbuka").assertDoesNotExist()
        val before = checks.get()
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        ui.waitUntil(5_000) { checks.get() > before }
        waitFor(hasText("Buka Google Play"))
        ui.onNodeWithTag("system-required-update").assertIsDisplayed()
        assertEquals(listOf(url, url), opened)
        capture("upgrade-return")
    }
}
