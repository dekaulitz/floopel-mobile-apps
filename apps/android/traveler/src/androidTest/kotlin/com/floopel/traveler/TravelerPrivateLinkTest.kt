package com.floopel.traveler

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.CatalogResult
import com.floopel.feature.traveler.domain.model.ItineraryShareLink
import com.floopel.feature.traveler.domain.model.ItineraryShareLinkStatus
import com.floopel.feature.traveler.domain.model.PendingShareLinkAction
import com.floopel.feature.traveler.domain.model.ShareLinkAction
import com.floopel.feature.traveler.domain.repository.TravelerItineraryDistributionRepository
import com.floopel.feature.traveler.testing.TravelerFixture
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class TravelerPrivateLinkTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val fixture = TravelerFixture()
    private val originalLocale = Locale.getDefault()
    private val rotations = AtomicInteger()
    private val revocations = AtomicInteger()
    private val releases = AtomicInteger()
    private val shared = AtomicReference<String?>()
    private val url = "https://fixture.invalid/id/shared-itineraries/synthetic-private-link-for-android-qa-2026"
    private val active = ItineraryShareLink("link", true, 1, "qa-hint", null)
    @Volatile private var status: CatalogResult<ItineraryShareLinkStatus> = CatalogResult.Ready(ItineraryShareLinkStatus(null))
    @Volatile private var loseNextResponse = false
    @Volatile private var replay = false

    @After fun restoreLocale() { Locale.setDefault(originalLocale) }

    private fun launch(copy: ((String) -> Boolean)? = null) {
        Locale.setDefault(Locale.forLanguageTag("id"))
        val base = fixture.runtime
        val distribution = object : TravelerItineraryDistributionRepository by base.distribution {
            override suspend fun shareLink(id: String) = status
            override suspend fun rotateShareLink(id: String, key: String): CatalogResult<ItineraryShareLink> {
                val generation = rotations.incrementAndGet()
                val created = active.copy(generation = generation)
                if (loseNextResponse) {
                    loseNextResponse = false
                    status = CatalogResult.Ready(ItineraryShareLinkStatus(created,
                        PendingShareLinkAction(ShareLinkAction.CREATE_OR_ROTATE, expired = false)))
                    return CatalogResult.NetworkError
                }
                status = CatalogResult.Ready(ItineraryShareLinkStatus(created))
                return CatalogResult.Ready(created.copy(url = if (replay) null else url))
            }
            override suspend fun revokeShareLink(id: String, key: String): CatalogResult<Unit> {
                revocations.incrementAndGet()
                status = CatalogResult.Ready(ItineraryShareLinkStatus(active.copy(active = false)))
                return CatalogResult.Ready(Unit)
            }
            override suspend fun releaseExpiredShareLinkAction(id: String): CatalogResult<Unit> {
                releases.incrementAndGet()
                status = CatalogResult.Ready(ItineraryShareLinkStatus(active))
                return CatalogResult.Ready(Unit)
            }
        }
        val runtime = TravelerRuntime(base.identity, base.catalog, base.itineraries, distribution, base.trips,
            base.notifications, base.account, base.legal, base.registration, base.publicContent, base.savedSpots,
            base.questGroups, base.newOperationKey, base.startup)
        ui.setContent { TravelerApp(runtime, shared::set, copyPrivateLink = copy, backHandler = { enabled, back -> BackHandler(enabled, back) }) }
        await("navigation-profile")
        ui.onNodeWithTag("navigation-profile").performClick()
        ui.onNodeWithText("Itinerary saya").performScrollTo().performClick()
        ui.onNodeWithText(fixture.plan.itinerary.title).performClick()
        ui.onNodeWithText("Tautan berbagi").performScrollTo()
        val observed = status
        if (observed is CatalogResult.Ready && observed.value.pending == null) {
            val expected = if (observed.value.link?.active == true) "Tautan aktif" else "Tautan belum aktif"
            ui.waitUntil(8_000) { ui.onAllNodesWithText(expected).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText(expected).assertIsDisplayed()
        } else {
            ui.onNodeWithText("Tautan aktif").assertDoesNotExist()
            ui.onNodeWithText("Tautan belum aktif").assertDoesNotExist()
        }
        ui.onNodeWithText(active.hint, substring = true).assertDoesNotExist()
        ui.onNodeWithText(url, substring = true).assertDoesNotExist()
        ui.onNodeWithText("Tautan berbagi").performClick()
        ui.onNodeWithText("Tautan pribadi").performScrollTo().performClick()
        await("private-link-screen")
    }

    private fun await(tag: String) {
        ui.waitUntil(8_000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun confirm(tag: String) {
        await(tag)
        ui.onNodeWithTag(tag).performScrollTo().assertIsEnabled().performClick()
        ui.onNodeWithTag("private-link-confirm").performClick()
    }

    @Test fun copyRequiresExplicitSuccessAndIsUnavailableForMaskedLinks() {
        val attempts = AtomicInteger()
        launch { supplied -> check(supplied == url); attempts.incrementAndGet() == 2 }
        confirm("private-link-create")
        await("private-link-copy")
        assertEquals(0, attempts.get())
        ui.onNodeWithTag("private-link-copy").performScrollTo().performClick()
        ui.onNodeWithTag("private-link-copied").assertDoesNotExist()
        ui.onNodeWithTag("private-link-copy").performScrollTo().performClick()
        await("private-link-copied")
        ui.onNodeWithTag("private-link-url").assertDoesNotExist()
        ui.onNodeWithTag("private-link-manage").performScrollTo().performClick()
        ui.onNodeWithTag("private-link-revoke").assertExists()
        assertEquals(2, attempts.get())
        assertEquals(null, shared.get())
        assertEquals(1, rotations.get())
        assertEquals(0, revocations.get())
    }

    @Test fun rotatingWithAMaskedResponseCannotReuseTheEarlierAddress() {
        val attempts = AtomicInteger()
        launch { attempts.incrementAndGet(); true }
        confirm("private-link-create")
        await("private-link-url")
        ui.onNodeWithText(url).assertExists()
        replay = true
        confirm("private-link-rotate")
        await("private-link-active-masked")
        ui.onNodeWithText(url).assertDoesNotExist()
        ui.onNodeWithTag("private-link-url").assertDoesNotExist()
        ui.onNodeWithTag("private-link-copy").assertDoesNotExist()
        ui.onNodeWithTag("private-link-share").assertDoesNotExist()
        ui.onNodeWithTag("private-link-revoke").assertIsEnabled()
        ui.onNodeWithTag("private-link-rotate").assertIsEnabled()
        assertEquals(2, rotations.get())
        assertEquals(0, attempts.get())
        assertEquals(null, shared.get())
    }

    @Test fun maskedOwnerReadNeverExposesTheCopyAction() {
        status = CatalogResult.Ready(ItineraryShareLinkStatus(active.copy(generation = 2)))
        launch { error("A masked link cannot be copied") }
        await("private-link-active-masked")
        ui.onNodeWithTag("private-link-copy").assertDoesNotExist()
        ui.onNodeWithTag("private-link-share").assertDoesNotExist()
    }

    @Test fun firstLinkCanBeSharedAndLaterRevokedFromMaskedStatus() {
        launch()
        await("private-link-empty")
        ui.onNodeWithText("Coba lagi").assertDoesNotExist()
        ui.onNodeWithTag("private-link-create").performClick()
        ui.onNodeWithText("Batal").performClick()
        assertEquals(0, rotations.get())
        confirm("private-link-create")
        await("private-link-share")
        ui.onNodeWithTag("private-link-share").performClick()
        assertEquals(url, shared.get())
        ui.onNodeWithContentDescription("Kembali").performClick()
        ui.onNodeWithText("Tautan pribadi").performClick()
        await("private-link-active-masked")
        ui.onNodeWithTag("private-link-share").assertDoesNotExist()
        confirm("private-link-revoke")
        await("private-link-revoked")
        ui.onNodeWithTag("private-link-create").assertIsEnabled()
        assertEquals(1, revocations.get())
    }

    @Test fun replacingTheLinkShowsTheReceiptAndReturningToThePlanDropsTheAddress() {
        launch()
        confirm("private-link-create")
        await("private-link-created")
        confirm("private-link-rotate")
        await("private-link-replaced")
        ui.onNodeWithTag("private-link-created").assertDoesNotExist()
        ui.onNodeWithTag("private-link-share").assertIsEnabled()
        ui.onNodeWithContentDescription("Kembali").performClick()
        ui.onNodeWithText("Tautan pribadi").performScrollTo().performClick()
        await("private-link-active-masked")
        ui.onNodeWithTag("private-link-share").assertDoesNotExist()
        ui.onNodeWithTag("private-link-url").assertDoesNotExist()
        confirm("private-link-revoke")
        await("private-link-revoked")
        ui.onNodeWithTag("private-link-back").performScrollTo().performClick()
        ui.onNodeWithText("Tautan berbagi").performScrollTo().assertExists()
        ui.onNodeWithTag("private-link-screen").assertDoesNotExist()
        assertEquals(2, rotations.get())
        assertEquals(1, revocations.get())
        assertEquals(null, shared.get())
    }

    @Test fun missingAccessBlocksWritesAndRetryReadsTheCurrentStatus() {
        status = CatalogResult.HttpError(404, code = "NOT_FOUND")
        launch()
        ui.onNodeWithText("Coba lagi").assertExists()
        ui.onNodeWithTag("private-link-empty").assertDoesNotExist()
        ui.onNodeWithTag("private-link-create").assertDoesNotExist()
        ui.onNodeWithTag("private-link-revoke").assertDoesNotExist()
        status = CatalogResult.NetworkError
        ui.onNodeWithText("Coba lagi").performClick()
        ui.onNodeWithTag("private-link-create").assertDoesNotExist()
        status = CatalogResult.Ready(ItineraryShareLinkStatus(null))
        ui.onNodeWithText("Coba lagi").performClick()
        await("private-link-empty")
        assertEquals(0, rotations.get())
    }

    @Test fun lostRotationHidesTheOldUrlAndTheUserMustReviewAndFinishThePendingAction() {
        launch()
        confirm("private-link-create")
        await("private-link-url")
        loseNextResponse = true
        confirm("private-link-rotate")
        ui.onNodeWithText("Coba lagi").assertExists()
        ui.onNodeWithTag("private-link-url").assertDoesNotExist()
        ui.onNodeWithTag("private-link-share").assertDoesNotExist()
        ui.onNodeWithTag("private-link-rotate").assertDoesNotExist()
        ui.onNodeWithText("Coba lagi").performClick()
        await("private-link-recovery")
        assertEquals(2, rotations.get())
        ui.onNodeWithTag("private-link-revoke").assertDoesNotExist()
        replay = true
        confirm("private-link-recovery")
        await("private-link-active-masked")
        ui.onNodeWithTag("private-link-share").assertDoesNotExist()
        ui.onNodeWithTag("private-link-revoke").assertIsEnabled()
        assertEquals(3, rotations.get())
    }

    @Test fun expiredRecoveryDoesNotCreateOrRevokeALinkByItself() {
        status = CatalogResult.Ready(ItineraryShareLinkStatus(active,
            PendingShareLinkAction(ShareLinkAction.REVOKE, expired = true)))
        launch()
        ui.onNodeWithTag("private-link-revoke").assertDoesNotExist()
        confirm("private-link-recovery")
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("private-link-revoke").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, releases.get())
        assertEquals(0, rotations.get())
        assertEquals(0, revocations.get())
    }
}
