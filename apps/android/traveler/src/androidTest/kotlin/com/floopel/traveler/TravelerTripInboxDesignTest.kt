package com.floopel.traveler

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.LocaleList
import android.os.ParcelFileDescriptor
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.testing.TravelerTripInboxFixture
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale

/** Production Root/VM/Compose; writes and account changes use only domain fixtures. */
@RunWith(AndroidJUnit4::class)
class TravelerTripInboxDesignTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val originalLocale = Locale.getDefault()
    private var originalFont: Float? = null
    private val files = mutableListOf<File>()
    private fun shell(command: String) {
        ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)).use { it.readBytes() }
    }
    @After fun cleanup() { Locale.setDefault(originalLocale); originalFont?.let { shell("settings put system font_scale $it") }; files.forEach { check(it.delete()) } }
    private fun launch(f: TravelerTripInboxFixture = TravelerTripInboxFixture(), scale: Float = 1f, language: String = "id"): TravelerTripInboxFixture {
        if (scale != 1f) {
            originalFont = Settings.System.getFloat(ui.activity.contentResolver, Settings.System.FONT_SCALE, 1f)
            shell("settings put system font_scale $scale"); ui.activityRule.scenario.recreate()
            ui.waitUntil(8_000) { ui.activity.resources.configuration.fontScale == scale }
        }
        Locale.setDefault(Locale.forLanguageTag(language))
        ui.setContent {
            val density = LocalDensity.current.density; val context = LocalContext.current; val configuration = LocalConfiguration.current
            val localizedConfig = remember(configuration, language) { Configuration(configuration).apply { setLocales(LocaleList.forLanguageTags(language)); fontScale = scale; publicationTestTheme() } }
            val localized = remember(context, localizedConfig) { context.createConfigurationContext(localizedConfig) }
            CompositionLocalProvider(LocalDensity provides Density(density, scale), LocalContext provides localized, LocalConfiguration provides localizedConfig) {
                TravelerApp(f.runtime, {}, language = language, backHandler = { enabled, back -> BackHandler(enabled, back) })
            }
        }
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("navigation-profile").fetchSemanticsNodes().isNotEmpty() }
        return f
    }
    private fun inbox(f: TravelerTripInboxFixture) {
        ui.onNodeWithTag("navigation-profile").performClick(); ui.onNodeWithTag("profile-invitations").performScrollTo().performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("trip-invitation-${f.invitations.first().id}").fetchSemanticsNodes().isNotEmpty() }
    }
    private fun back() { ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() } }
    private fun moreInvitations() {
        // The continuation follows the two shortcuts and all 20 server rows.
        ui.onNodeWithTag("trip-invitation-list").performScrollToIndex(22)
    }
    private fun openInvitation(item: TripInvitation) {
        ui.onNodeWithTag("trip-invitation-list").performScrollToNode(hasTestTag("trip-invitation-${item.id}"))
        ui.onNodeWithTag("trip-invitation-${item.id}")
            .assertTextContains(item.tripName, substring = true).assertHasClickAction().performClick()
    }

    private fun invitation(id: String) {
        ui.onNodeWithTag("trip-invitation-list").performScrollToNode(hasTestTag("trip-invitation-$id"))
        ui.onNodeWithTag("trip-invitation-$id").assertIsDisplayed()
    }
    private fun noDecisions(f: TravelerTripInboxFixture) { assertTrue(f.decisions.isEmpty()); assertTrue(f.invitationDecisions.isEmpty()) }

    @Test fun homeShowsTwoInvitationsEvenWithoutACatalogMatchAndCountsOneSenderOnlyOnce() {
        val fixture = TravelerTripInboxFixture()
        val original = fixture.invitations.last()
        fixture.invitations = List(5) { i -> original.copy(id = "entry-$i", tripId = "trip-$i", tripName = "Jelajah $i") }
        fixture.marketPage = { OpenTripPage(emptyList(), null) }
        launch(fixture)
        ui.onNodeWithContentDescription("Undangan trip").performClick()
        waitForInvitation("trip-invitation-entry-0")
        for (index in 0..1) {
            ui.onNodeWithTag("invitation-route-entry-$index", useUnmergedTree = true).assertIsDisplayed()
            ui.onNodeWithTag("invitation-cover-entry-$index", useUnmergedTree = true).assertDoesNotExist()
            ui.onNodeWithTag("trip-invitation-entry-$index").assertTextContains("@arif_simulasi", substring = true)
        }
        ui.onNodeWithTag("open-group-invitations").assertIsDisplayed()
        back()
        ui.onNodeWithTag("navigation-open_trips").performClick()
        waitForInvitation("market-trip-invitations")
        ui.onNodeWithText("5 undangan Trip").assertIsDisplayed()
        ui.onNodeWithTag("market-inviter-0", useUnmergedTree = true).assertIsDisplayed()
        ui.onNodeWithTag("market-inviter-1", useUnmergedTree = true).assertDoesNotExist()
        noDecisions(fixture)
    }

    @Test fun uniformInboxRowsKeepDatesAndStatusWhenArtIsAbsentOrCannotDecode() {
        val f = TravelerTripInboxFixture()
        val rows = List(4) { index -> f.invitations.last().copy(id = "row-$index", tripId = "trip-$index",
            tripName = "Jalan $index", startsOn = "2027-01-16", endsOn = "2027-01-16") }
        val corrupt = File.createTempFile("invalid-cover", ".png", ui.activity.cacheDir)
        files += corrupt
        corrupt.writeText("not an image")
        val covers = listOf(CatalogPhoto(corrupt.toURI().toString(), "Invalid"), banner(), null)
        val catalog = rows.take(3).mapIndexed { i, row ->
            f.publicTrip.copy(id = row.tripId, name = row.tripName, startsOn = row.startsOn, endsOn = row.endsOn,
                banner = covers[i], timezone = "Asia/Jakarta",
                routePreview = OpenTripRoutePreview(listOf("Taman"), if (i == 2) null else "09:00"))
        }
        f.invitations = rows
        f.marketPage = { OpenTripPage(catalog, null) }
        launch(f)
        inbox(f)
        for (i in rows.indices) {
            val id = rows[i].id
            invitation(id)
            val row = ui.onNodeWithTag("trip-invitation-$id").assertHasClickAction()
            val status = if (i == 3) "Menunggu jawaban" else "Open Trip · Menunggu jawaban"
            val tag = if (i == 1) "invitation-cover-$id" else "invitation-route-$id"
            ui.waitUntil(8_000) {
                ui.onAllNodes(hasTestTag("trip-invitation-$id") and hasText(status)).fetchSemanticsNodes().isNotEmpty() &&
                    ui.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            val bounds = ui.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertEquals(82f, (bounds.right - bounds.left).value, 0.5f)
            assertEquals(76f, (bounds.bottom - bounds.top).value, 0.5f)
            row.assertTextContains("16\u00a0Jan", substring = true)
            row.assert(hasText("09.00 WIB", substring = true).let { if (i < 2) it else !it })
            row.assert(!hasText("Lihat undangan", substring = true))
            row.assert(!hasText("Trip privat", substring = true))
        }
        assertTrue(f.accessReads.isEmpty())
        assertEquals(0, f.offerReads.get())
        noDecisions(f)
    }

    @Test fun mixedInboxShowsOnlyTheSignedInRecipientsSinglePendingQuest() {
        val fixture = TravelerTripInboxFixture()
        val invitation = QuestGroupInvitation("invite", "group", "quest", "Jejak Kota", "fixture-person", "sender",
            "pending", kotlin.time.Instant.parse("2027-01-09T03:00:00Z"), null, "traveler_simulasi", "dimasaruna")
        fixture.incomingGroupInvite = invitation
        launch(fixture)
        inbox(fixture)
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Jejak Kota").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("open-group-invitations").assertTextContains("@dimasaruna", substring = true)
        ui.onNodeWithTag("open-group-invitations").performClick()
        waitForInvitation("quest-group-invitation-accept")
        ui.onNodeWithTag("quest-group-invitation-inviter")
            .assert(hasAnyDescendant(hasText("@dimasaruna", substring = true)))
        assertEquals(listOf(invitation.id), fixture.groupDetailReads.toList())
        back()
        waitForInvitation("open-group-invitations")
        assertTrue(fixture.groupDecisions.isEmpty())
        // Counts on the private profile and the recipient inbox are separate authorized reads.
        val firstReads = fixture.groupInboxReads.get()
        assertTrue(firstReads >= 1)
        back()
        fixture.incomingGroupInvite = invitation.copy(profileId = "other-person", questTitle = "Unavailable Quest")
        ui.onNodeWithTag("profile-invitations").performScrollTo().performClick()
        ui.waitUntil(8_000) { fixture.groupInboxReads.get() > firstReads }
        waitForInvitation("open-group-invitations")
        ui.onNodeWithTag("open-group-invitations").assertTextContains("Undangan kelompok")
        ui.onNodeWithText("Unavailable Quest").assertDoesNotExist()
        ui.onNodeWithText("Jejak Kota").assertDoesNotExist()
        ui.onNodeWithTag("open-group-invitations").performClick()
        ui.waitUntil(8_000) { fixture.groupInboxReads.get() > firstReads + 1 }
        assertEquals(listOf(invitation.id), fixture.groupDetailReads.toList())
        assertTrue(fixture.groupDecisions.isEmpty())
        noDecisions(fixture)
    }
    private fun pending(f: TravelerTripInboxFixture, existing: Boolean = false, query: String? = null, message: String? = null) {
        if (existing) f.publicTrip = f.publicTrip.copy(applicationId = f.application.id, canApply = false)
        ui.onNodeWithTag("navigation-open_trips").performClick()
        if (query != null) {
            ui.onNodeWithTag("market-filter").performClick()
            ui.onNodeWithTag("discovery-location-filter").performClick()
            val field = ui.onNode(hasSetTextAction() and (hasTestTag("catalog-search") or hasAnyAncestor(hasTestTag("catalog-search"))), true)
            field.performTextReplacement(query)
            ui.onNodeWithContentDescription("Tutup").performClick()
            ui.waitUntil(5_000) { ui.onAllNodesWithTag("catalog-search").fetchSemanticsNodes().isEmpty() }
            ui.onNodeWithTag("market-apply").performScrollTo().performClick()
        }
        // Large fonts push the card beyond the initial lazy composition. Scroll the list to materialize it.
        ui.onNodeWithTag("market-agenda").performScrollToNode(hasTestTag("trip-catalog-action"))
        ui.onNodeWithTag("trip-catalog-action").performScrollTo().performClick()
        if (existing) ui.onNodeWithTag("open-trip-application-status").performScrollTo().performClick()
        else {
            ui.onNodeWithTag("trip-application-open-form").assertIsDisplayed().performClick()
            if (message != null) {
                ui.onNode(hasSetTextAction() and (hasTestTag("trip-application-message") or
                    hasAnyAncestor(hasTestTag("trip-application-message"))), true).performScrollTo().performTextReplacement(message)
            }
            ui.onNodeWithTag("trip-application-review").performScrollTo().performClick()
            assertEquals(0, f.applyCalls.get())
            ui.onNodeWithTag("trip-application-edit").performScrollTo().performClick()
            ui.onNodeWithTag("trip-application-send").assertDoesNotExist()
            ui.onNodeWithTag("trip-application-review").performScrollTo().performClick()
            assertEquals(0, f.applyCalls.get())
            ui.onNodeWithTag("trip-application-send").performScrollTo().performClick()
        }
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("trip-application-pending").fetchSemanticsNodes().isNotEmpty() }
    }
    private fun capture(name: String) {
        val output = File(ui.activity.getExternalFilesDir(null), "trip-inbox-audit/$name.png"); output.parentFile?.mkdirs()
        output.outputStream().use { check(ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
    private fun banner(): CatalogPhoto {
        val file = File.createTempFile("trip-context-fixture-", ".png", ui.activity.cacheDir); files += file
        val bitmap = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888); Canvas(bitmap).drawColor(Color.rgb(67, 123, 83))
        try { file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) } } finally { bitmap.recycle() }
        return CatalogPhoto(file.toURI().toString(), "Banner simulasi")
    }
    private fun openMyApplications(f: TravelerTripInboxFixture) {
        launch(f)
        ui.onNodeWithTag("navigation-open_trips").performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("market-applications").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("market-applications").performClick()
    }

    @Test fun mixedApplicationCoversUseTheMatchingTripAndEqualFrames() = checkApplicationRows(false)

    @Test fun profileShortcutLoadsOneBatchOfCovers() = checkApplicationRows(true)

    private fun checkApplicationRows(fromProfile: Boolean) {
        val f = TravelerTripInboxFixture()
        val first = f.application.copy(tripName = "Pagi di Malioboro", startsOn = "2027-01-04",
            endsOn = "2027-01-04", status = TripApplicationStatus.REJECTED, canWithdraw = false)
        val next = first.copy(id = "request-b", tripId = "unavailable", tripName = "Tur gerbang kerajaan",
            startsOn = "2027-01-11", endsOn = "2027-01-11", status = TripApplicationStatus.PENDING)
        val last = next.copy(id = "request-c", tripId = "another",
            tripName = "Menyusuri jejak sejarah di kawasan Kota Lama", status = TripApplicationStatus.WITHDRAWN)
        val approved = next.copy(id = "request-d", tripId = "fourth", tripName = "Jelajah Sumur Gumuling",
            status = TripApplicationStatus.APPROVED, currentMember = true)
        f.application = first
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val cover = if ("malioboro-local.jpg" in assets.list("").orEmpty()) {
            val file = File.createTempFile("application-cover-", ".jpg", ui.activity.cacheDir)
            files += file
            assets.open("malioboro-local.jpg").use { input -> file.outputStream().use { input.copyTo(it) } }
            CatalogPhoto(file.toURI().toString(), first.tripName)
        } else banner()
        val trip = f.publicTrip.copy(id = first.tripId, name = first.tripName,
            startsOn = first.startsOn, endsOn = first.endsOn, banner = cover)
        f.marketPage = { OpenTripPage(listOf(trip), null) }
        f.applicationPage = { TripApplicationPage(listOf(first, next, last, approved), null) }
        launch(f)
        if (fromProfile) {
            ui.onNodeWithTag("navigation-profile").performClick()
            ui.onNodeWithText("Permohonan").performScrollTo().performClick()
        } else {
            ui.onNodeWithTag("navigation-open_trips").performClick()
            ui.waitUntil(10_000) { ui.onAllNodesWithText(first.tripName, substring = true).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag("market-applications").performClick()
        }
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("application-photo-${first.id}", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        if (fromProfile) {
            // The Home weekend rail loads its own dated query before Profile is opened.
            assertEquals(listOf(OpenTripQuery(limit = 20)), f.marketRequests.filter { it.fromDate == null })
        }
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("applications-count").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("applications-count").assertTextEquals("4")
        ui.onNodeWithTag("my-application-${first.id}").assert(hasText("Ditolak · 4 Jan 2027", substring = true))
        listOf("application-photo-${first.id}", "application-route-${next.id}", "application-route-${last.id}").forEach {
            ui.onNodeWithTag(it, useUnmergedTree = true).assertWidthIsEqualTo(82.dp).assertHeightIsEqualTo(76.dp)
        }
        capturePublicationProof(if (fromProfile) "applications-profile" else "applications")
        ui.onNodeWithTag("my-application-${first.id}").performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("application-history").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText(first.tripName).assertIsDisplayed()
        noDecisions(f)
    }

    @Test fun applicationsOpenTheSelectedRequestAndExploreWithoutSending() {
        val f = TravelerTripInboxFixture()
        openMyApplications(f)
        val tag = "my-application-${f.application.id}"
        ui.waitUntil(8_000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Semua permohonan").assertIsDisplayed()
        ui.onNodeWithTag("applications-count").assertTextEquals("1")
        ui.onNodeWithText("Menunggu persetujuan", substring = true).assertExists()
        ui.onNodeWithText("Simulasi organizer").assertDoesNotExist()
        ui.onNodeWithTag(tag).performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("trip-application-context").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("trip-application-context").assert(hasText(f.application.tripName))
        ui.onNodeWithTag("trip-application-title", useUnmergedTree = true).assertTextEquals(f.application.tripName)
        back()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("applications-explore").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("applications-explore").performScrollTo().performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("market-applications").fetchSemanticsNodes().isNotEmpty() }
        noDecisions(f)
        assertEquals(0, f.applyCalls.get())
    }

    @Test fun pastApprovalIsNotAnActiveMembershipAndPaginationCountsUniqueRequests() {
        val f = TravelerTripInboxFixture()
        val past = f.application.copy(status = TripApplicationStatus.APPROVED, currentMember = false)
        val active = past.copy(id = "another", tripId = "next", tripName = "Perjalanan berikut", currentMember = true)
        f.applicationPage = { cursor -> if (cursor == null) TripApplicationPage(listOf(past), "after")
            else TripApplicationPage(listOf(past, active), null) }
        openMyApplications(f)
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("applications-count").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("applications-count").assertTextEquals("2")
        ui.onNodeWithTag("my-application-${past.id}").assert(hasText("Keanggotaan berakhir", substring = true))
        ui.onNodeWithTag("my-application-${active.id}").assert(hasText("Diterima", substring = true))
            .assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "Anggota aktif"))
        noDecisions(f)
    }

    @Test fun withdrawnRequestCanReturnToAnEmptyListWithoutSubmittingAgain() {
        val f = TravelerTripInboxFixture()
        f.application = f.application.copy(status = TripApplicationStatus.WITHDRAWN, canWithdraw = false)
        f.publicTrip = f.publicTrip.copy(applicationId = f.application.id, canApply = false)
        f.applicationPage = { TripApplicationPage(emptyList(), null) }
        launch(f)
        ui.onNodeWithTag("navigation-open_trips").performClick()
        ui.onNodeWithTag("trip-catalog-action").performScrollTo().performClick()
        ui.onNodeWithTag("open-trip-application-status").performScrollTo().performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("application-history").fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(hasText("Permohonan saya") and hasClickAction()).performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("applications-explore").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Belum ada permohonan").assertDoesNotExist()
        ui.onNodeWithTag("applications-count").assertDoesNotExist()
        ui.onNodeWithTag("applications-explore").assertIsDisplayed().performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("market-applications").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, f.applyCalls.get())
        noDecisions(f)
    }

    @Test fun emptyApplicationsHaveAnExploreActionAndNoRequestRows() {
        val f = TravelerTripInboxFixture()
        f.applicationPage = { TripApplicationPage(emptyList(), null) }
        openMyApplications(f)
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("no-applications-explore").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Belum ada permohonan").assertIsDisplayed()
        ui.onNodeWithTag("applications-count").assertDoesNotExist()
        ui.onNodeWithTag("no-applications-explore").performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("market-applications").fetchSemanticsNodes().isNotEmpty() }
        noDecisions(f)
    }

    @Test fun marketActionsAt320() = checkMarketActions(320)
    @Test fun marketActionsAt360() = checkMarketActions(360)
    @Test fun marketActionsAt400() = checkMarketActions(400)
    @Test fun marketActionsAt411() = checkMarketActions(411)
    @Test fun marketActionsAt320WithLargeText() = checkMarketActions(320, 2f)

    private fun checkMarketActions(width: Int, scale: Float = 1f) {
        val today = java.time.LocalDate.now()
        val tomorrow = today.plusDays(1).toString()
        val f = TravelerTripInboxFixture().apply {
            invitations = listOf(invitations.last())
            marketPage = { query ->
                val date = query.fromDate ?: today.toString()
                com.floopel.feature.traveler.domain.model.OpenTripPage(
                    listOf(publicTrip.copy(startsOn = date, endsOn = date)), null)
            }
        }
        val pxPerDp = ui.activity.resources.displayMetrics.widthPixels.toFloat() / width
        ui.setContent {
            IndonesianTestContent {
                CompositionLocalProvider(LocalDensity provides Density(pxPerDp, scale)) {
                    TravelerApp(f.runtime, {}, backHandler = { enabled, action -> BackHandler(enabled, action) })
                }
            }
        }
        fun awaitTag(tag: String) = ui.waitUntil(10_000) {
            ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
        awaitTag("navigation-open_trips")
        ui.onNodeWithTag("navigation-open_trips").performClick()
        val pending = "Undangan dari @arif_simulasi"
        ui.waitUntil(10_000) { ui.onAllNodesWithText(pending).fetchSemanticsNodes().isNotEmpty() }
        val mine = ui.onNodeWithTag("market-applications").assertIsEnabled()
        val create = ui.onNodeWithTag("open-trip-new").assertIsEnabled()
        val left = mine.fetchSemanticsNode().boundsInRoot
        val right = create.fetchSemanticsNode().boundsInRoot
        assertTrue(left.height >= 48 * pxPerDp - 1 && right.height >= 48 * pxPerDp - 1)
        if (scale == 1f) {
            assertEquals(48 * pxPerDp, left.height, 1f)
            assertTrue(right.left - left.right >= 8 * pxPerDp - 1)
            assertEquals(left.top, right.top, 1f)
        } else {
            assertTrue(left.height >= 48 * pxPerDp - 1)
            assertTrue(right.top >= left.bottom || right.left > left.right)
        }
        assertTrue(ui.onNodeWithText(pending).fetchSemanticsNode().boundsInRoot.top > right.bottom)
        val area = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        ui.onNodeWithText("Semua lokasi", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(area) }
        val areaLayout = area.single()
        capture("market-$width-" + (scale * 100).toInt())
        assertEquals("Semua lokasi".length, areaLayout.getLineEnd(areaLayout.lineCount - 1, visibleEnd = true))
        for (line in 0 until areaLayout.lineCount) {
            assertTrue("Area ends with an ellipsis", !areaLayout.isLineEllipsized(line))
            assertTrue("Area runs outside its box", areaLayout.getLineRight(line) <= areaLayout.size.width + 1)
        }
        ui.onNodeWithTag("market-inviter-0", useUnmergedTree = true).assertIsDisplayed()
        ui.onNodeWithText("Trip undangan 21 · 14–16 Nov 2026").assertExists()
        for ((label, button) in listOf("Permohonan" to left, "Buat trip" to right)) {
            val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            val text = ui.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
            text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            val bounds = text.fetchSemanticsNode().boundsInRoot
            assertEquals(1, layout.lineCount)
            assertEquals(label.length, layout.getLineEnd(0, visibleEnd = true))
            assertTrue("Label escapes button: $bounds in $button",
                bounds.left >= button.left && bounds.right <= button.right &&
                    bounds.top >= button.top && bounds.bottom <= button.bottom)
            assertTrue("Clipped text: $label, $bounds", layout.getLineRight(0) - layout.getLineLeft(0) <= bounds.width + 1)
        }
        val week = ui.onNodeWithTag("market-week")
        ui.onNodeWithText("Trip undangan 21 · 14–16 Nov 2026").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("market-agenda").performScrollToIndex(0)
        ui.onNodeWithTag("market-day-${today.minusDays(1)}").assertDoesNotExist()
        ui.onNodeWithTag("market-today-indicator", true).assertIsDisplayed()
        val baselines = mutableSetOf<Float>()
        for (index in 0..6) {
            val date = today.plusDays(index.toLong())
            val tag = "market-day-$date"
            week.performScrollToIndex(index)
            ui.waitUntil(5_000) { ui.onNodeWithTag(tag).isDisplayed() }
            ui.onNodeWithTag(tag).assertIsDisplayed()
            val labels = ui.onAllNodes(hasAnyAncestor(hasTestTag(tag)) and
                SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), true)
            labels.assertCountEquals(2)
            for (line in 0..1) {
                val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                labels[line].performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                val layout = layouts.single()
                assertEquals(1, layout.lineCount)
                assertEquals(scale, layout.layoutInput.density.fontScale, 0.01f)
                assertEquals(layout.layoutInput.text.length, layout.getLineEnd(0, visibleEnd = true))
                baselines.add(labels[line].fetchSemanticsNode().positionInRoot.y + layout.firstBaseline)
            }
            if (date.dayOfWeek == java.time.DayOfWeek.SUNDAY) {
                ui.onNodeWithTag(tag).assert(hasText("Min"))
                if (scale > 1f) capture("market-$width-sunday")
            }
        }
        assertEquals(2, baselines.size)
        week.performScrollToIndex(0)
        ui.onNodeWithTag("market-day-$today").performClick().assertIsSelected()
        ui.onNodeWithTag("market-today-indicator", true).assertIsDisplayed()
        ui.onNodeWithTag("market-day-${today.plusDays(1)}").performClick().assertIsSelected()
        ui.onNodeWithTag("market-day-$today").assertIsNotSelected()
        ui.onNodeWithTag("market-today-indicator", true).assertIsDisplayed()
        ui.waitUntil(10_000) { f.marketRequests.any { it.fromDate == tomorrow && it.toDate == tomorrow } }
        ui.waitForIdle()
        capture("market-$width-tomorrow")
        val nextMonth = today.withDayOfMonth(1).plusMonths(1)
        week.performScrollToIndex(java.time.temporal.ChronoUnit.DAYS.between(today, nextMonth).toInt())
        ui.onNodeWithTag("market-day-$nextMonth").assertIsDisplayed()
        week.performScrollToIndex(0)
        ui.onNodeWithTag("market-day-${today.plusDays(1)}").performClick().assertIsNotSelected()
        mine.performClick()
        ui.waitUntil(10_000) { ui.onAllNodesWithText(f.application.tripName).fetchSemanticsNodes().isNotEmpty() }
        back()
        awaitTag("open-trip-new")
        create.performClick()
        awaitTag("trip-create-form")
        noDecisions(f)
        assertEquals(0, f.applyCalls.get())
    }

    private fun showTripWithAccess(access: CatalogResult<TravelerTrip>): TravelerTripInboxFixture {
        val f = TravelerTripInboxFixture()
        f.tripAccess = access
        launch(f)
        ui.onNodeWithTag("navigation-open_trips").performClick()
        ui.onNodeWithTag("trip-catalog-action").performScrollTo().performClick()
        return f
    }

    @Test fun tripApplicationDoesNotFlashBeforeInviteeAccessResolves() {
        val f = TravelerTripInboxFixture()
        val trip = f.publicTrip
        val gate = CompletableDeferred<Unit>()
        f.tripAccess = CatalogResult.Ready(TravelerTrip(trip.id, "", trip.name, trip.startsOn, trip.endsOn,
            trip.timezone, TripStatus.ACTIVE, TripCallerRole.INVITEE, 0, invitationId = "one"))
        f.beforeAccess = { gate.await() }
        launch(f)
        try {
            ui.onNodeWithTag("navigation-open_trips").performClick()
            waitForInvitation("trip-catalog-action")
            ui.onNodeWithTag("trip-catalog-action").performScrollTo().performClick()
            ui.waitUntil(8_000) {
                ui.onAllNodesWithTag("trip-access-loading", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            ui.onNodeWithTag("trip-application-open-form").assertDoesNotExist()
            ui.onNodeWithTag("trip-visitor-status").assertDoesNotExist()
        } finally { gate.complete(Unit) }
        waitForInvitation("open-trip-invitation")
        ui.onNodeWithTag("trip-application-open-form").assertDoesNotExist()
        noDecisions(f)
    }

    @Test fun inviteeCanDismissAndReopenWithoutMakingADecision() {
        val sample = TravelerTripInboxFixture().publicTrip
        val invitation = TravelerTrip(sample.id, "", sample.name, sample.startsOn, sample.endsOn, sample.timezone,
            TripStatus.ACTIVE, TripCallerRole.INVITEE, 0, invitationId = "only-this-invitation")
        val f = showTripWithAccess(CatalogResult.Ready(invitation))
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("open-trip-invitation").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("trip-application-open-form").assertDoesNotExist()
        ui.onNodeWithTag("open-trip-invitation").assertTextEquals("Lihat undangan Arif")
        fun show() {
            ui.onNodeWithTag("open-trip-invitation").performScrollTo().performClick()
            val accept = ui.onNodeWithTag("open-trip-invitation-accept").assertIsEnabled().getUnclippedBoundsInRoot()
            val decline = ui.onNodeWithTag("open-trip-invitation-decline").assertIsEnabled().getUnclippedBoundsInRoot()
            assertTrue((accept.bottom - accept.top).value >= 47.5f && (decline.bottom - decline.top).value >= 47.5f)
            assertEquals(12f, (decline.top - accept.bottom).value, 0.5f)
        }
        show()
        ui.onNodeWithContentDescription("Tutup").performClick()
        ui.onNodeWithTag("open-trip-invitation-sheet").assertDoesNotExist()
        noDecisions(f)
        show()
        ui.onNodeWithTag("open-trip-invitation-decline").performScrollTo().performClick()
        ui.waitUntil(8_000) { f.invitationDecisions.isNotEmpty() }
        assertEquals(listOf("only-this-invitation" to InvitationDecision.DECLINE), f.invitationDecisions.toList())
        assertEquals(0, f.applyCalls.get())
    }

    @Test fun noPrivateTripRelationshipKeepsPublicDetailAvailable() {
        val f = showTripWithAccess(CatalogResult.HttpError(404))
        ui.onNodeWithTag("open-trip-invitation").assertDoesNotExist()
        ui.onNodeWithTag("trip-application-open-form").assertIsDisplayed().assertIsEnabled()
        ui.onNodeWithTag("open-trip-other").performScrollTo().performClick()
        ui.onNodeWithTag("trip-catalog-action").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("trip-application-open-form").assertDoesNotExist()
        noDecisions(f)
    }

    @Test fun anotherTripsInvitationCannotBeOpenedHere() {
        val wrongTrip = TravelerTrip("unrelated", "", "Other", "2027-01-01", "2027-01-01", "Asia/Jakarta",
            TripStatus.ACTIVE, TripCallerRole.INVITEE, 0, invitationId = "wrong")
        val f = showTripWithAccess(CatalogResult.Ready(wrongTrip))
        ui.onNodeWithTag("trip-application-open-form").assertIsDisplayed().assertIsEnabled()
        ui.onNodeWithTag("open-trip-invitation").assertDoesNotExist()
        noDecisions(f)
    }

    private fun inviteRouteFixture(withPhoto: Boolean): TravelerTripInboxFixture {
        val f = TravelerTripInboxFixture()
        val row = f.invitations.last()
        f.invitations = listOf(row, row.copy(id = "other", tripId = "other-trip", tripName = "Perjalanan lain"))
        f.tripAccess = CatalogResult.Ready(TravelerTrip(row.tripId, "route", row.tripName, row.startsOn, row.endsOn,
            "Asia/Makassar", TripStatus.ACTIVE, TripCallerRole.INVITEE, 0,
            bannerPhoto = if (withPhoto) banner() else null, invitationId = row.id))
        f.routePlan = CatalogResult.Ready(TripWorkingPlan("Rute", listOf(
            OwnedStop("three", "a", "Taman", 2, 0, note = "Pribadi"),
            OwnedStop("two", "b", "Benteng", 1, 2, tips = "Rahasia"),
            OwnedStop("one", "a", "Taman", 1, 1, travelNote = "Privat")
        ), coverPhoto = banner(), itineraryId = "route"))
        launch(f)
        inbox(f)
        assertTrue(f.routeReads.isEmpty())
        return f
    }

    private fun TripInvitation.publicAccess() = TravelerTrip(tripId, "plan", tripName, startsOn, endsOn,
        "Asia/Jakarta", TripStatus.ACTIVE, TripCallerRole.INVITEE, 0, invitationId = id,
        capabilities = TripMemberCapabilities(TripVisibility.PUBLIC, null, null, 5, 5, false, null, false))

    @Test fun selectedPublicInvitationOpensItsTripEvenOutsideTheCatalogThenReturnsToTheList() {
        val f = TravelerTripInboxFixture()
        val row = f.invitations.last()
        f.invitations = listOf(row)
        f.marketPage = { OpenTripPage(emptyList(), null) }
        f.tripAccess = CatalogResult.Ready(row.publicAccess())
        f.publicTrip = f.publicTrip.copy(id = row.tripId, name = row.tripName,
            organizer = f.publicTrip.organizer.copy(username = "different_host"))
        launch(f)
        inbox(f)
        assertTrue(f.accessReads.isEmpty())
        assertEquals(0, f.offerReads.get())
        openInvitation(row)
        waitForInvitation("open-trip-invitation")
        ui.onNodeWithTag("invitation-decline").assertDoesNotExist()
        ui.onNodeWithTag("open-trip-invitation").assertTextEquals("Lihat undangan").performScrollTo().performClick()
        waitForInvitation("open-trip-invitation-sheet")
        ui.onNodeWithTag("open-trip-invitation-accept").assertIsEnabled()
        ui.onNodeWithContentDescription("Tutup").performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("open-trip-invitation-sheet").fetchSemanticsNodes().isEmpty() }
        back()
        waitForInvitation("trip-invitation-list")
        ui.onNodeWithTag("trip-invitation-${row.id}").assertIsDisplayed()
        assertEquals(listOf(row.tripId), f.accessReads.toList())
        assertEquals(1, f.offerReads.get())
        assertTrue(f.routeReads.isEmpty())
        noDecisions(f)
    }

    @Test fun inconsistentOrRevokedPublicDetailsStayOnTheRecipientReader() {
        val f = inviteRouteFixture(false)
        val row = f.invitations.first()
        val access = row.publicAccess()
        fun checkFallback(expectedOffers: Int) {
            openInvitation(row)
            waitForInvitation("invitation-decline")
            ui.onNodeWithTag("open-trip-invitation").assertDoesNotExist()
            ui.onNodeWithTag("open-trip-application-status").assertDoesNotExist()
            assertEquals(expectedOffers, f.offerReads.get())
            back()
            waitForInvitation("trip-invitation-list")
        }
        f.tripAccess = CatalogResult.Ready(access.copy(invitationId = "other"))
        checkFallback(0)
        f.tripAccess = CatalogResult.Ready(access.copy(role = TripCallerRole.PARTICIPANT))
        checkFallback(0)
        f.tripAccess = CatalogResult.Ready(access.copy(id = "different"))
        checkFallback(0)
        f.tripAccess = CatalogResult.Ready(access)
        f.publicTrip = f.publicTrip.copy(id = "different")
        checkFallback(1)
        f.publicTrip = f.publicTrip.copy(id = row.tripId, viewer = OpenTripViewer.ORGANIZER)
        checkFallback(2)
        f.publicFailure = CatalogResult.HttpError(404)
        checkFallback(3)
        assertTrue(f.routeReads.isEmpty())
        noDecisions(f)
    }

    @Test fun leavingBeforeThePublicReaderResolvesCannotOpenItOverAnotherInvitation() {
        val f = inviteRouteFixture(false)
        val gate = CompletableDeferred<Unit>()
        f.tripAccess = CatalogResult.Ready(f.invitations.first().publicAccess())
        f.beforeOffer = { withContext(NonCancellable) { gate.await() } }
        try {
            openInvitation(f.invitations.first())
            ui.waitUntil(8_000) { f.offerReads.get() == 1 }
            back()
            waitForInvitation("trip-invitation-list")
            openInvitation(f.invitations.last())
            waitForInvitation("invitation-decline")
        } finally { gate.complete(Unit) }
        ui.waitForIdle()
        ui.onNodeWithTag("open-trip-invitation").assertDoesNotExist()
        ui.onNodeWithText("Perjalanan lain", substring = true).assertExists()
        noDecisions(f)
    }

    @Test fun decliningInTheInboxShowsOneReceiptThenBackReadsHistoryWithoutResubmitting() {
        val f = inviteRouteFixture(false)
        val item = f.invitations.first()
        openInvitation(item)
        waitForInvitation("invitation-decline")
        ui.onNodeWithTag("invitation-decline").performScrollTo().performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("invitation-declined-back").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Undangan ditolak").assertIsDisplayed()
        ui.onNodeWithTag("invitation-decline").assertDoesNotExist()
        f.invitations = listOf(item.copy(status = "declined"))
        back()
        waitForInvitation("trip-invitation-list")
        ui.onNodeWithTag("invitation-others").assertDoesNotExist()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("trip-invitation-${item.id}").fetchSemanticsNodes().isNotEmpty() }
        openInvitation(item)
        ui.onNodeWithTag("invitation-others").assertExists()
        ui.onNodeWithTag("invitation-declined-back").assertDoesNotExist()
        ui.onNodeWithTag("invitation-decline").assertDoesNotExist()
        assertEquals(listOf(item.id to InvitationDecision.DECLINE), f.invitationDecisions.toList())
    }

    @Test fun failedDeclineDoesNotShowAReceiptOrRepeatTheDecision() {
        val f = inviteRouteFixture(false)
        f.invitationDecisionResult = CatalogResult.InvalidResponse
        val item = f.invitations.first()
        openInvitation(item)
        waitForInvitation("invitation-decline")
        ui.onNodeWithTag("invitation-decline").performScrollTo().performClick()
        ui.waitUntil(8_000) { f.invitationDecisions.isNotEmpty() }
        ui.waitForIdle()
        ui.onNodeWithTag("invitation-declined-back").assertDoesNotExist()
        ui.onNodeWithText("Undangan ditolak").assertDoesNotExist()
        assertEquals(listOf(item.id to InvitationDecision.DECLINE), f.invitationDecisions.toList())
    }

    private fun waitForInvitation(tag: String) {
        ui.waitUntil(8_000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun agendaCountsOnlyPendingTripInvitationsAcrossFullPages() {
        val f = TravelerTripInboxFixture()
        val item = f.invitations.last()
        f.invitations = List(100) { item.copy(id = "done-$it", status = "declined") } +
            List(14) { item.copy(id = "pending-$it", tripId = "trip-$it", status = "pending",
                inviterUsername = listOf("ayu", "dimas", "nara")[it % 3], inviterAvatarUrl = null) }
        launch(f)
        ui.onNodeWithTag("navigation-open_trips").performClick()
        waitForInvitation("market-trip-invitations")
        ui.onNodeWithText("14 undangan Trip").assertIsDisplayed()
        ui.onNodeWithTag("market-inviter-2", useUnmergedTree = true).assertIsDisplayed()
        ui.onNodeWithTag("market-inviter-3", useUnmergedTree = true).assertDoesNotExist()
        assertTrue(f.cursors.contains("done-99"))
        ui.onNodeWithTag("market-trip-invitations").performClick()
        waitForInvitation("trip-invitation-pending-0")
        ui.onNodeWithText("14").assertIsDisplayed()
        ui.onNodeWithTag("trip-invitation-list").performScrollToNode(hasTestTag("trip-invitation-pending-13"))
        ui.onNodeWithTag("trip-invitation-pending-13").assertIsDisplayed()
        assertEquals(0, f.groupInboxReads.get())
        ui.onNodeWithTag("trip-invitation-list").performScrollToNode(hasTestTag("all-received-invitations"))
        ui.onNodeWithTag("all-received-invitations").performClick()
        waitForInvitation("open-group-invitations")
        ui.waitUntil(8_000) { f.groupInboxReads.get() == 1 }
        noDecisions(f)
    }

    @Test fun singleInvitationFromAgendaWaitsForRefreshWithoutShowingTheInbox() {
        val f = TravelerTripInboxFixture()
        f.invitations = listOf(f.invitations.last())
        launch(f)
        ui.onNodeWithTag("navigation-open_trips").performClick()
        waitForInvitation("market-trip-invitations")
        val gate = CompletableDeferred<Unit>()
        val before = f.cursors.size
        f.beforeInvitations = { gate.await() }
        try {
            ui.onNodeWithTag("market-trip-invitations").performClick()
            ui.waitUntil(8_000) { f.cursors.size > before }
            ui.onNodeWithTag("loading-rows", useUnmergedTree = true).assertIsDisplayed()
            ui.onNodeWithTag("trip-invitation-list").assertDoesNotExist()
            ui.onNodeWithTag("invitation-decline").assertDoesNotExist()
        } finally { gate.complete(Unit) }
        waitForInvitation("invitation-decline")
        back()
        waitForInvitation("market-week")
        noDecisions(f)
    }

    @Test fun pendingRouteDoesNotFlashFallbackOrExposeDecisions() {
        val f = inviteRouteFixture(true)
        val gate = CompletableDeferred<Unit>()
        f.beforeRoute = { gate.await() }
        try {
            val row = f.invitations.first()
            openInvitation(row)
            ui.waitUntil(8_000) { row.tripId in f.routeReads }
            ui.onNodeWithTag("loading-rows", useUnmergedTree = true).assertIsDisplayed()
            ui.onNodeWithTag("invitation-decline").assertDoesNotExist()
            ui.onNodeWithText("Terima undangan").assertDoesNotExist()
            ui.onNodeWithTag("trip-invitation-list").assertDoesNotExist()
            capture("invitation-loading")
        } finally { gate.complete(Unit) }
        waitForInvitation("invitation-open-route")
        ui.onNodeWithTag("loading-rows", useUnmergedTree = true).assertDoesNotExist()
        ui.onNodeWithText("Terima undangan").assertIsEnabled()
        back()
        waitForInvitation("trip-invitation-list")
        assertEquals(1, f.routeReads.size)
        noDecisions(f)
    }

    @Test fun authorizedInviteShowsOrderedDaysAndNeverPrivateNotes() {
        val f = inviteRouteFixture(false)
        openInvitation(f.invitations.first())
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("invitation-route-summary").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Hari 1 · Taman → Benteng\nHari 2 · Taman").assertExists()
        ui.onNodeWithText("WITA", substring = true).assertExists()
        ui.onNodeWithText("Terima dan lihat Trip").assertIsEnabled()
        ui.onNodeWithTag("invitation-open-route").assertDoesNotExist() // A plan cover is not a Trip banner.
        for (privateText in listOf("Pribadi", "Rahasia", "Privat")) {
            ui.onNodeWithText(privateText, substring = true).assertDoesNotExist()
        }
        assertEquals(listOf(f.base.tripId), f.routeReads.toList())
        noDecisions(f)
    }

    @Test fun invitationPhotoReturnsToThePendingReaderWithoutSubmitting() {
        val f = inviteRouteFixture(true)
        val name = f.invitations.first().tripName
        ui.onNodeWithText(name).performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("invitation-open-route").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("invitation-open-route").performClick()
        ui.onNodeWithTag("invitation-route-detail").assertIsDisplayed()
        ui.onNodeWithText("Terima undangan").assertDoesNotExist()
        back()
        ui.onNodeWithTag("invitation-open-route").performClick()
        ui.onNodeWithTag("invitation-route-back").performClick()
        ui.onNodeWithText("Terima undangan").assertIsEnabled()
        assertEquals(1, f.routeReads.size)
        noDecisions(f)
    }

    @Test fun mismatchedInvitationCannotLoadAPrivateRoute() {
        val f = inviteRouteFixture(false)
        val row = f.invitations.first()
        f.tripAccess = CatalogResult.Ready(TravelerTrip(row.tripId, "route", row.tripName, row.startsOn, row.endsOn,
            "Asia/Jakarta", TripStatus.ACTIVE, TripCallerRole.INVITEE, 0, invitationId = "different"))
        openInvitation(row)
        ui.waitUntil(8_000) { row.tripId in f.accessReads }
        ui.onNodeWithTag("invitation-route-summary").assertDoesNotExist()
        assertTrue(f.routeReads.isEmpty())
        noDecisions(f)
    }

    @Test fun mismatchedWorkingPlanExposesNeitherCoverNorStops() {
        val f = inviteRouteFixture(true)
        val row = f.invitations.first()
        f.routePlan = CatalogResult.Ready(TripWorkingPlan("Plan lain",
            listOf(OwnedStop("other", "spot", "Rute milik orang lain", 1, 1)), banner(), itineraryId = "another-route"))
        openInvitation(row)
        ui.waitUntil(8_000) { row.tripId in f.routeReads }
        waitForInvitation("invitation-decline")
        ui.waitForIdle()
        ui.onNodeWithTag("invitation-open-route").assertDoesNotExist()
        ui.onNodeWithTag("invitation-route-summary").assertDoesNotExist()
        ui.onNodeWithText("Rute milik orang lain", substring = true).assertDoesNotExist()
        ui.onNodeWithText("Terima undangan").assertExists()
        noDecisions(f)
    }

    @Test fun lateInvitationPreviewDoesNotCrossOverToAnotherInvitation() {
        val f = inviteRouteFixture(false)
        val gate = CompletableDeferred<Unit>()
        f.beforeRoute = { withContext(NonCancellable) { gate.await() } }
        try {
            openInvitation(f.invitations.first())
            ui.waitUntil(8_000) { f.routeReads.size == 1 }
            back()
            openInvitation(f.invitations.last())
            ui.waitUntil(8_000) { "other-trip" in f.accessReads }
        } finally { gate.complete(Unit) }
        ui.waitForIdle()
        ui.onNodeWithTag("invitation-route-summary").assertDoesNotExist()
        assertEquals(1, f.routeReads.size)
        noDecisions(f)
    }

    @Test fun recipientCanReachTheOlderPendingInvitationAfterTwentyHistoryRows() {
        val f = launch(); inbox(f); moreInvitations(); invitation(f.invitations.last().id)
        ui.onNodeWithText("Terima undangan").assertDoesNotExist()
        ui.onNodeWithTag("trip-invitation-${f.invitations.last().id}").performTouchInput { click() }
        waitForInvitation("invitation-decline")
        ui.onNodeWithText("Terima undangan").assertExists(); ui.onNodeWithTag("list-continuation").assertDoesNotExist()
        assertEquals(listOf(null, f.invitations[19].id), f.cursors.toList()); noDecisions(f); capture("invitations-page-two")
    }
    @Test fun appendReadFailureKeepsHistoryAndRetriesTheSameCursor() {
        val f = launch(); inbox(f); f.appendFailure = CatalogResult.NetworkError
        moreInvitations(); invitation(f.invitations.first().id)
        ui.onNodeWithTag("trip-invitation-list").performScrollToNode(hasText("Coba lagi"))
        ui.onNodeWithText("Coba lagi").assertIsDisplayed(); capture("invitations-append-error")
        f.appendFailure = null; ui.onNodeWithText("Coba lagi").performClick()
        invitation(f.invitations.last().id)
        assertEquals(listOf(null, f.invitations[19].id, f.invitations[19].id), f.cursors.toList()); noDecisions(f)
    }
    @Test fun exactlyTwentyRowsEndThroughAnEmptyReadWithoutErasingTheRows() {
        val f = TravelerTripInboxFixture(); f.invitations = f.invitations.take(20); launch(f); inbox(f)
        moreInvitations(); invitation(f.invitations.last().id)
        ui.onNodeWithTag("list-continuation").assertDoesNotExist()
        ui.onNodeWithText("Belum ada hasil").assertDoesNotExist(); noDecisions(f)
    }
    @Test fun lateAppendCannotAppearAfterBack() {
        val f = launch(); inbox(f); val gate = CompletableDeferred<Unit>()
        f.beforeInvitations = { withContext(NonCancellable) { gate.await() } }
        moreInvitations(); ui.waitUntil(5_000) { f.cursors.size == 2 }
        back(); gate.complete(Unit); ui.waitForIdle(); ui.onNodeWithTag("list-continuation").assertDoesNotExist(); noDecisions(f)
    }
    @Test fun actorResetDuringAppendClearsThePreviousRecipientRows() {
        val f = launch(); inbox(f); val gate = CompletableDeferred<Unit>()
        f.beforeInvitations = { withContext(NonCancellable) { gate.await() } }
        moreInvitations(); ui.waitUntil(5_000) { f.cursors.size == 2 }
        ui.runOnUiThread { f.base.identityState.value = TravelerIdentityView(generation = 2) }; gate.complete(Unit); ui.waitForIdle()
        ui.onNodeWithTag("trip-invitation-list").assertDoesNotExist(); noDecisions(f)
    }
    @Test fun applyAcknowledgementUsesTheExactPendingHierarchyAndKnownTripContext() {
        val f = TravelerTripInboxFixture(); f.publicTrip = f.publicTrip.copy(banner = banner()); launch(f)
        pending(f, message = "Saya ingin belajar bersama.")
        ui.onNodeWithText("Saya ingin belajar bersama.").assertExists()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("trip-application-banner", true).fetchSemanticsNodes().isNotEmpty() }
        val d = ui.activity.resources.displayMetrics.density
        val viewport = ui.onNodeWithTag("traveler-viewport").fetchSemanticsNode().boundsInRoot
        val context = ui.onNodeWithTag("trip-application-context").fetchSemanticsNode().boundsInRoot
        val feedback = ui.onNodeWithTag("trip-application-feedback").fetchSemanticsNode().boundsInRoot
        assertEquals(20f*d, context.left-viewport.left, 1f)
        assertEquals(viewport.width-40f*d, context.width, 1f)
        assertTrue(context.height >= 76f*d-1)
        assertTrue(feedback.top >= context.bottom)
        for (tag in listOf("withdraw", "check", "catalog")) {
            ui.onNodeWithTag("trip-application-$tag").performScrollTo().assertIsDisplayed().assertIsEnabled()
        }
        ui.onNodeWithTag("trip-application-banner", true).assertExists(); ui.onNodeWithText("Catatan privat simulasi").assertDoesNotExist()
        assertEquals(1, f.applyCalls.get()); noDecisions(f); capture("pending-application")
    }
    @Test fun checkOnlyReadsAndCancelingWithdrawalDoesNotSubmit() {
        val f = launch(); pending(f, true); val reads = f.applicationReads.get()
        ui.onNodeWithTag("trip-application-check").performScrollTo().performClick(); ui.waitUntil(5_000) { f.applicationReads.get() > reads }
        ui.onNodeWithTag("trip-application-withdraw").performScrollTo().performClick()
        ui.onNodeWithTag("decision-cancel").performScrollTo().assertIsEnabled().performClick()
        ui.onNodeWithTag("trip-application-pending").assertExists(); assertEquals(0, f.applyCalls.get()); noDecisions(f)
    }
    @Test fun serverCapabilityCanRemoveTheWithdrawalAction() {
        val f = TravelerTripInboxFixture(); f.application = f.application.copy(canWithdraw = false); launch(f); pending(f, true)
        ui.onNodeWithTag("trip-application-withdraw").assertDoesNotExist(); ui.onNodeWithTag("trip-application-check").assertIsEnabled(); noDecisions(f)
    }
    @Test fun refreshedMembershipLeavesThePendingVariantAndOffersTheActualTrip() {
        val f = launch(); pending(f, true); f.application = f.application.copy(status = TripApplicationStatus.APPROVED, currentMember = true, canWithdraw = false)
        ui.onNodeWithTag("trip-application-check").performScrollTo().performClick(); ui.waitForIdle()
        ui.onNodeWithTag("trip-application-pending").assertDoesNotExist(); ui.onNodeWithText("Buka Trip").assertExists(); noDecisions(f)
    }
    @Test fun activeApplicantReviewsLeavingOnlyAfterTheTripRoleIsConfirmed() {
        val f = launch()
        pending(f, true)
        val trip = f.publicTrip
        val member = TravelerTrip(trip.id, "plan", trip.name, trip.startsOn, trip.endsOn,
            trip.timezone, TripStatus.ACTIVE, TripCallerRole.PARTICIPANT, 1)
        f.application = f.application.copy(status = TripApplicationStatus.APPROVED, currentMember = true, canWithdraw = false)
        f.tripAccess = CatalogResult.Ready(member)
        ui.onNodeWithTag("trip-application-check").performScrollTo().performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("application-member-leave").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("application-member-leave").performScrollTo().performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("action-result-primary").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("action-result-primary").assertIsEnabled()
        ui.onNodeWithText("Akhiri keanggotaan?").assertIsDisplayed()
        ui.onNodeWithTag("action-result-secondary").assertTextEquals("Pertahankan keanggotaan")
        back()
        ui.onNodeWithTag("action-result-primary").assertDoesNotExist()
        assertEquals(0, f.applyCalls.get())
        noDecisions(f)
    }

    @Test fun aDifferentTripCannotSupplyAnApprovedApplicantsMemberActions() {
        val f = launch()
        pending(f, true)
        val trip = f.publicTrip
        f.application = f.application.copy(status = TripApplicationStatus.APPROVED, currentMember = true, canWithdraw = false)
        f.tripAccess = CatalogResult.Ready(TravelerTrip("different", "plan", trip.name, trip.startsOn, trip.endsOn,
            trip.timezone, TripStatus.ACTIVE, TripCallerRole.PARTICIPANT, 1))
        val reads = f.accessReads.size
        ui.onNodeWithTag("trip-application-check").performScrollTo().performClick()
        ui.waitUntil(8_000) { f.accessReads.size > reads }
        ui.onNodeWithTag("application-member-leave").assertDoesNotExist()
        ui.onNodeWithTag("application-member-route").assertDoesNotExist()
        noDecisions(f)
    }

    @Test fun newApplicationWithoutMessageShowsReceiptOnlyAfterSubmission() {
        val f = launch()
        pending(f)
        ui.onNodeWithTag("trip-application-feedback").assertExists()
        ui.onNodeWithText("Lihat Open Trip lain").assertExists()
        ui.onNodeWithTag("trip-application-check").performScrollTo().assertIsEnabled()
        ui.onNodeWithTag("trip-application-withdraw").performScrollTo().performClick()
        ui.onNodeWithTag("decision-cancel").performScrollTo().performClick()
        ui.onNodeWithTag("trip-application-pending").assertExists()
        assertEquals(1, f.applyCalls.get())
        noDecisions(f)
    }
    @Test fun toolbarBackReturnsToThePublicReaderWithoutAnotherApplication() {
        val f = launch(); pending(f); back()
        ui.onNodeWithTag("open-trip-application-status").performScrollTo().assertExists(); assertEquals(1, f.applyCalls.get()); noDecisions(f)
    }
    @Test fun catalogReturnKeepsTheOriginalSearch() {
        val f = launch(); pending(f, query = "Magelang")
        ui.onNodeWithTag("trip-application-catalog").performScrollTo().performClick()
        ui.onNodeWithTag("market-filter").performClick()
        ui.onNodeWithTag("discovery-location-filter").performClick()
        ui.onNode(hasSetTextAction() and (hasTestTag("catalog-search") or hasAnyAncestor(hasTestTag("catalog-search"))), true).assertTextContains("Magelang")
        assertEquals(1, f.applyCalls.get()); noDecisions(f)
    }
    @Test fun longTitleAt130PercentKeepsTheContextAndActionsInsideTheGutters() {
        val f = TravelerTripInboxFixture(); f.application = f.application.copy(tripName = "Jelajah Magelang bersama menikmati perjalanan budaya dan cerita warga di sepanjang kota")
        f.publicTrip = f.publicTrip.copy(name = f.application.tripName); launch(f, 1.3f); pending(f, true)
        ui.onNodeWithTag("trip-application-catalog").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("trip-application-withdraw").performScrollTo().assertIsDisplayed(); capture("pending-font130-long-title"); noDecisions(f)
    }
    @Test fun actualEnglishFont200KeepsCheckWithdrawalAndCatalogReachable() {
        val f = launch(scale = 2f, language = "en"); pending(f, true)
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        ui.onNodeWithText("Awaiting approval").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(2f, layouts.single().layoutInput.density.fontScale, 0f)
        for (tag in listOf("trip-application-check", "trip-application-withdraw", "trip-application-catalog")) ui.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().assertIsEnabled()
        capture("pending-en-font200"); noDecisions(f)
    }
    @Test fun lateStatusAfterActorChangeCannotRestoreTheApplicantReader() {
        val f = launch(); pending(f, true); val gate = CompletableDeferred<Unit>(); val reads = f.applicationReads.get()
        f.beforeApplication = { withContext(NonCancellable) { gate.await() } }
        ui.onNodeWithTag("trip-application-check").performScrollTo().performClick(); ui.waitUntil(5_000) { f.applicationReads.get() > reads }
        ui.runOnUiThread { f.base.identityState.value = TravelerIdentityView(generation = 2) }; gate.complete(Unit); ui.waitForIdle()
        ui.onNodeWithTag("trip-application-pending").assertDoesNotExist(); noDecisions(f)
    }
    @Test fun organizerPendingProjectionKeepsItsOwnDecisionReader() {
        val f = TravelerTripInboxFixture(); f.application = f.application.copy(viewer = TripApplicationViewer.ORGANIZER, canApprove = true, canWithdraw = false)
        launch(f)
        f.publicTrip = f.publicTrip.copy(applicationId = f.application.id, canApply = false)
        ui.onNodeWithTag("navigation-open_trips").performClick(); ui.onNodeWithTag("trip-catalog-action").performScrollTo().performClick()
        ui.onNodeWithTag("open-trip-application-status").performScrollTo().performClick()
        ui.onNodeWithTag("trip-application-pending").assertDoesNotExist(); ui.onNodeWithText("Terima Traveler").assertExists()
        for (action in listOf("approve", "reject")) {
            ui.onNodeWithTag("application-$action").performScrollTo().performClick()
            ui.onNodeWithTag("decision-submit").assertIsEnabled()
            ui.onNodeWithText(if (action == "approve") "Terima Traveler Simulasi?" else "Tolak permohonan Traveler Simulasi?").assertExists()
            noDecisions(f)
            ui.onNodeWithTag("decision-cancel").performScrollTo().performClick()
            ui.onNodeWithTag("decision-submit").assertDoesNotExist()
            noDecisions(f)
        }
    }
}
