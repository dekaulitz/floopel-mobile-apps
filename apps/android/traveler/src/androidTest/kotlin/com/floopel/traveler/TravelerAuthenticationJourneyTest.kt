package com.floopel.traveler

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerRegistrationRepository
import com.floopel.feature.traveler.testing.TravelerFixture
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.Assert.assertTrue
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(AndroidJUnit4::class)
class TravelerAuthenticationJourneyTest {
    @get:Rule val locale: org.junit.rules.TestRule = IndonesianLocaleRule()
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun loginIsRequiredAfterColdLaunchAndLogout() {
        val fixture = TravelerFixture()
        val hostBack = AtomicBoolean(false)
        fixture.identityState.value = TravelerIdentityView(generation = 1)
        ui.setContent {
            IndonesianTestContent {
                BackHandler { hostBack.set(true) }
                TravelerApp(fixture.runtime, {}, backHandler = { enabled, back ->
                    BackHandler(enabled, back)
                })
            }
        }
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Selamat datang kembali").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("traveler-navigation").assertDoesNotExist()
        fun systemBack() = ui.runOnIdle { ui.activity.onBackPressedDispatcher.onBackPressed() }
        fun assertLoginRoot() {
            ui.onNodeWithContentDescription("Kembali").assertDoesNotExist()
            ui.onNodeWithTag("traveler-top-bar").assertDoesNotExist()
            ui.onNodeWithTag("login-submit").assertHasClickAction()
            ui.onNodeWithTag("login-email").assertExists()
            ui.onNodeWithTag("login-register").assertHasClickAction()
            ui.onNodeWithTag("welcome-login").assertDoesNotExist()
            ui.onNodeWithTag("traveler-navigation").assertDoesNotExist()
            systemBack()
            assertTrue(hostBack.getAndSet(false))
            ui.onNodeWithTag("login-submit").assertIsNotEnabled()
        }
        assertLoginRoot()
        ui.onNodeWithText("Halo, penjelajah").assertDoesNotExist()
        capture("login-required")
        ui.onNodeWithTag("login-forgot").performScrollTo().performClick()
        ui.onNodeWithTag("traveler-navigation").assertDoesNotExist()
        ui.onNodeWithContentDescription("Kembali").performClick()
        ui.onNodeWithTag("login-email").performTextInput("fixture@example.test")
        ui.onNodeWithTag("login-password").performTextInput("synthetic-password")
        ui.onNodeWithTag("login-submit").performScrollTo().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("traveler-navigation").fetchSemanticsNodes().isNotEmpty() }
        ui.onAllNodesWithText("Profile").onLast().performClick()
        ui.onNodeWithContentDescription("Pengaturan").performClick()
        ui.onNodeWithTag("profile-sign-out").performScrollTo().performClick()
        ui.onNodeWithText("Keluar", substring = false).performScrollTo().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Selamat datang kembali").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("traveler-navigation").assertDoesNotExist()
        assertLoginRoot()
        capture("login-after-logout")
        ui.onNodeWithTag("login-email").performTextReplacement("fixture@example.test")
        ui.onNodeWithTag("login-password").performTextInput("synthetic-password")
        ui.onNodeWithTag("login-submit").performScrollTo().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("traveler-navigation").fetchSemanticsNodes().isNotEmpty() }
        ui.onAllNodesWithText("Home").onLast().assertIsSelected()
        ui.onAllNodesWithText("Profile").onLast().assertIsNotSelected()
    }

    @Test fun registrationKeepsBothLocalChoicesWhileScrollingAndResumingWithoutSending() {
        val fixture = TravelerFixture()
        fixture.identityState.value = TravelerIdentityView(generation = 1)
        val r = fixture.runtime
        val refs = RegistrationReferences(
            LegalDocument("terms", "v1", "id", "<p>Ketentuan contoh.</p>", "0".repeat(64)),
            LegalDocument("privacy", "v1", "id", "<p>Privasi contoh.</p>", "1".repeat(64)),
            listOf(NationalityOption("ID", "Indonesia")),
        )
        val registration = object : TravelerRegistrationRepository by r.registration {
            override suspend fun references(locale: String) = RegistrationResult.Ready(refs)
        }
        val runtime = TravelerRuntime(r.identity, r.catalog, r.itineraries, r.distribution, r.trips, r.notifications,
            r.account, r.legal, registration, r.publicContent, r.savedSpots, r.questGroups, r.newOperationKey, r.startup)
        ui.setContent { IndonesianTestContent {
            TravelerApp(runtime, {}, backHandler = { enabled, back -> BackHandler(enabled, back) })
        } }
        fun await(tag: String) = ui.waitUntil(10_000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        await("login-register")
        ui.onNodeWithTag("login-register").performScrollTo().performClick()
        await("registration-accept-terms")
        val terms = ui.onNodeWithTag("registration-accept-terms")
        val privacy = ui.onNodeWithTag("registration-accept-privacy")
        terms.performScrollTo().assertIsOff().performClick()
        ui.onNodeWithTag("registration-continue").assertIsNotEnabled()
        privacy.performScrollTo().assertIsOff().performClick()
        val submit = ui.onNodeWithTag("registration-continue")
        repeat(3) {
            ui.onNodeWithTag("registration-first").performScrollTo().assertIsDisplayed()
            submit.performScrollTo().assertIsDisplayed()
        }
        ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED)
        ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        submit.performScrollTo().assertIsDisplayed()
        terms.assertIsOn()
        privacy.assertIsOn()
        ui.onNodeWithTag("registration-consent-count").assertTextEquals("2 dari 2")
        capture("registration-both-checked")
        ui.onNodeWithContentDescription("Kembali").performClick()
        await("login-register")
        ui.onNodeWithTag("traveler-navigation").assertDoesNotExist()
        assertTrue(!fixture.identityState.value.signedIn)
    }

    private fun capture(name: String) {
        val output = ui.activity.getExternalFilesDir("audit")!!.resolve("$name.png")
        output.parentFile?.mkdirs()
        output.outputStream().use { ui.onRoot().captureToImage().asAndroidBitmap()
            .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
