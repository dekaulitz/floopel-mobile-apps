package com.floopel.traveler

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.DeviceNotificationState
import com.floopel.feature.traveler.domain.repository.DeviceNotificationStatus
import com.floopel.feature.traveler.domain.repository.TravelerDeviceNotifications
import com.floopel.feature.traveler.domain.repository.TravelerPushTap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TravelerFriendTest {
    @get:Rule val locale: org.junit.rules.TestRule = IndonesianLocaleRule()
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val qa get() = InstrumentationRegistry.getArguments().getString("friendEvidence") == "true"
    private val fixture by lazy {
        FriendFixture { name ->
            if (!qa) null else {
                val path = if (name.startsWith("story")) "$name.svg" else "$name-local.jpg"
                val assets = InstrumentationRegistry.getInstrumentation().context.assets
                val file = ui.activity.cacheDir.resolve("friends-$path")
                assets.open(path).use { input -> file.outputStream().use { output -> input.copyTo(output) } }
                android.net.Uri.fromFile(file).toString()
            }
        }
    }
    private var pendingTap by mutableStateOf<TravelerPushTap?>(null)

    private fun start(enabled: Boolean = true, width: Int = 400, onlyRelations: Boolean = false, feedOnly: Boolean = false,
        device: TravelerDeviceNotifications? = null, reduceMotion: Boolean = true) {
        val app = fixture.runtime(enabled, onlyRelations, feedOnly)
        ui.runOnUiThread { WindowCompat.enableEdgeToEdge(ui.activity.window) }
        val dark = InstrumentationRegistry.getArguments().getString("friendDark") == "true"
        ui.setContent {
            IndonesianTestContent {
                val config = Configuration(LocalConfiguration.current)
                if (dark) config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
                CompositionLocalProvider(LocalConfiguration provides config) {
                    val background = if (androidx.compose.foundation.isSystemInDarkTheme()) Color(0xff14141d) else Color.White
                    Box(Modifier.size(width.dp, 900.dp).testTag("fixture").background(background)
                        .consumeWindowInsets(WindowInsets.safeDrawing).padding(top = 32.dp, bottom = 13.dp)) {
                        TravelerApp(app, {}, deviceNotifications = device, pushTap = pendingTap, reduceMotion = reduceMotion,
                            onPushConsumed = { if (pendingTap?.requestId == it) pendingTap = null },
                            backHandler = { active, back -> BackHandler(active, back) })
                    }
                }
            }
        }
        waitFor(hasTestTag("navigation-home"))
    }

    private fun waitFor(matcher: SemanticsMatcher) {
        ui.waitUntil(6_000) {
            if (!ui.mainClock.autoAdvance) ui.mainClock.advanceTimeByFrame()
            ui.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun tap(tag: String) {
        waitFor(hasTestTag(tag) and isEnabled())
        ui.onNodeWithTag(tag).performClick()
        if (!ui.mainClock.autoAdvance) ui.mainClock.advanceTimeBy(160)
    }

    private fun openPublicationPush(notice: String) {
        val binding = "test-binding"
        start(device = object : TravelerDeviceNotifications {
            override val state = MutableStateFlow(DeviceNotificationState(DeviceNotificationStatus.ENABLED, binding))
            override fun refresh() = Unit
            override fun activate() = error("A notification tap cannot request permission")
            override fun openSettings() = error("A notification tap cannot open system settings")
        })
        assertEquals(0, fixture.fixture.base.ackCalls.get())
        ui.runOnIdle { pendingTap = TravelerPushTap(1L, notice, binding) }
        ui.waitUntil(5_000) { pendingTap == null }
    }

    @Test fun itineraryPushOpensTheMatchingPublicItinerary() {
        openPublicationPush("notice-3")
        waitFor(hasText("Dari gang kota ke pesisir"))
        ui.waitUntil(5_000) { fixture.fixture.base.ackCalls.get() == 1 }
        capture("push-public-itinerary")
        assertTrue(fixture.operations.isEmpty())
        assertTrue(fixture.seen.isEmpty())
    }

    @Test fun registrationPushOpensTripReaderWithoutApplying() {
        openPublicationPush("notice-2")
        waitFor(hasText("Pagi di Candi Prambanan"))
        waitFor(hasText("Minta bergabung"))
        ui.waitUntil(5_000) { fixture.fixture.base.ackCalls.get() == 1 }
        capture("push-open-trip")
        assertTrue(fixture.operations.isEmpty())
        assertTrue(fixture.seen.isEmpty())
    }

    @Test fun revokedPublicationPushCannotOpenOrAcknowledgeAPreviousTarget() {
        fixture.revoked = true
        openPublicationPush("notice-3")
        waitFor(hasText("Tujuan tidak tersedia") or hasText("Notifikasi tidak tersedia"))
        ui.onNodeWithText("Dari gang kota ke pesisir").assertDoesNotExist()
        assertEquals(0, fixture.fixture.base.ackCalls.get())
        assertTrue(fixture.operations.isEmpty())
    }

    private fun capture(key: String, story: Boolean = false) {
        if (!qa && InstrumentationRegistry.getArguments().getString("profileEvidence") != "true") return
        ui.waitForIdle()
        val root = if (story) ui.onNodeWithTag("story-viewer") else ui.onNodeWithTag("fixture")
        val bitmap = root.captureToImage().asAndroidBitmap()
        requireNotNull(ui.activity.getExternalFilesDir("visual577")).resolve("$key.png").outputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    private fun back() = ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }

    @Test fun loadingProfileReservesCountersPreviewAndRelationUntilAuthorized() {
        val summary = CompletableDeferred<Unit>()
        val relation = CompletableDeferred<Unit>()
        fixture.beforeSummary = { summary.await() }
        fixture.beforeRelation = { relation.await() }
        start(reduceMotion = false)
        try {
            tap("navigation-profile")
            waitFor(hasTestTag("profile-follow-loading"))
            waitFor(hasTestTag("profile-avatar"))
            ui.mainClock.advanceTimeBy(450)
            val loading = ui.onNodeWithTag("profile-follow-loading")
            loading.assertIsDisplayed().assertHasNoClickAction().assertHeightIsEqualTo(56.dp)
            ui.onNodeWithTag("profile-preview-loading").assertIsDisplayed().assertHasNoClickAction()
            ui.onNodeWithTag("friend-count-FOLLOWERS").assertDoesNotExist()
            ui.onNodeWithTag("friend-preview-empty").assertDoesNotExist()
            val edit = ui.onNodeWithTag("profile-edit-action")
            val before = edit.fetchSemanticsNode().boundsInRoot
            capture("profile-shimmer")
            summary.complete(Unit)
            waitFor(hasTestTag("friend-count-INCOMING"))
            loading.assertDoesNotExist()
            assertEquals(before, edit.fetchSemanticsNode().boundsInRoot)
            capture("profile-ready")
            tap("friend-count-INCOMING")
            waitFor(hasTestTag("friend-APPROVE-request-1"))
            ui.onNodeWithText("Rani Putri").performClick()
            waitFor(hasTestTag("public-follow-loading"))
            ui.mainClock.advanceTimeBy(400)
            ui.onNodeWithTag("friend-relation").assertDoesNotExist()
            ui.onNodeWithTag("public-follow-loading").assertIsDisplayed().assertHasNoClickAction()
            capture("public-follow-shimmer")
            relation.complete(Unit)
            waitFor(hasTestTag("friend-relation"))
            ui.onNodeWithTag("public-follow-loading").assertDoesNotExist()
            assertTrue(fixture.operations.isEmpty())
        } finally {
            summary.complete(Unit)
            relation.complete(Unit)
        }
    }

    // The test clock advances playback, while Coil may still be decoding a real local image.
    private fun awaitStoryDisplay(id: String) {
        ui.waitUntil(6_000) {
            ui.mainClock.advanceTimeByFrame()
            id in fixture.seen
        }
        ui.onNodeWithTag("story-cover-loading").assertDoesNotExist()
    }

    @Test fun storyRequestsWaitForRealContentBeforeSeenAndAutoplay() {
        val authors = CompletableDeferred<Unit>()
        val items = CompletableDeferred<Unit>()
        fixture.beforeAuthors = { authors.await() }
        fixture.beforeStoryRead = { items.await() }
        start(reduceMotion = false)
        try {
            waitFor(hasTestTag("story-authors-loading"))
            ui.mainClock.advanceTimeBy(500)
            ui.onNodeWithTag("story-authors-loading").assertIsDisplayed().assertHasNoClickAction()
            ui.onNodeWithTag("story-author-ayu").assertDoesNotExist()
            capture("stories-shimmer")
            authors.complete(Unit)
            waitFor(hasTestTag("story-author-ayu"))
            ui.onNodeWithTag("story-authors-loading").assertDoesNotExist()
            ui.mainClock.autoAdvance = false
            tap("story-author-ayu")
            waitFor(hasTestTag("story-opening"))
            ui.mainClock.advanceTimeBy(8_000)
            ui.onNodeWithTag("story-opening").assertIsDisplayed()
            ui.onNodeWithTag("story-close").assertIsEnabled()
            ui.onNodeWithTag("story-detail").assertDoesNotExist()
            assertTrue(fixture.seen.isEmpty())
            assertEquals(listOf(fixture.ayu.id), fixture.storyReads)
            val opening = ui.onNodeWithTag("story-opening")
            val firstBand = opening.captureToImage().asAndroidBitmap()
            capture("story-opening", true)
            ui.mainClock.advanceTimeBy(500)
            assertFalse(firstBand.sameAs(opening.captureToImage().asAndroidBitmap()))
            items.complete(Unit)
            waitFor(hasText(fixture.all.first().title))
            awaitStoryDisplay("publication-1")
            assertEquals(setOf("publication-1"), fixture.seen)
            capture("story-ready", true)
            ui.mainClock.advanceTimeBy(6_000)
            ui.onNodeWithTag("story-title").assertTextEquals(fixture.all.first().title)
            tap("story-close")
        } finally {
            authors.complete(Unit)
            items.complete(Unit)
            ui.mainClock.autoAdvance = true
        }
    }

    @Test fun closingDuringAnOpeningReadNeverMarksOrReopensTheStory() {
        val items = CompletableDeferred<Unit>()
        fixture.beforeStoryRead = { items.await() }
        start(reduceMotion = true)
        try {
            tap("story-author-ayu")
            waitFor(hasTestTag("story-opening"))
            val opening = ui.onNodeWithTag("story-opening")
            val still = opening.captureToImage().asAndroidBitmap()
            ui.mainClock.advanceTimeBy(500)
            assertTrue(still.sameAs(opening.captureToImage().asAndroidBitmap()))
            tap("story-close")
            items.complete(Unit)
            ui.waitForIdle()
            ui.onNodeWithTag("story-viewer").assertDoesNotExist()
            ui.onNodeWithTag("story-author-ayu").assertIsDisplayed()
            assertTrue(fixture.seen.isEmpty())
        } finally {
            items.complete(Unit)
        }
    }

    @Test fun failedCoverFallsBackToTheStoryInsteadOfShimmeringForever() {
        val missing = android.net.Uri.fromFile(ui.activity.cacheDir.resolve("missing-story-photo.png")).toString()
        fixture.all = fixture.all.mapIndexed { index, post -> if (index == 0) post.copy(cover = missing) else post }
        start()
        waitFor(hasTestTag("story-author-ayu"))
        ui.mainClock.autoAdvance = false
        try {
            tap("story-author-ayu")
            waitFor(hasTestTag("story-title"))
            awaitStoryDisplay("publication-1")
            ui.onNodeWithTag("story-title").assertTextEquals(fixture.all.first().title)
            ui.onNodeWithTag("story-detail").assertIsEnabled()
            assertEquals(setOf("publication-1"), fixture.seen)
            capture("story-fallback", true)
            tap("story-close")
        } finally {
            ui.mainClock.autoAdvance = true
        }
    }

    @Test fun oldRuntimeHidesSocialSurfaces() {
        start(enabled = false)
        ui.onNodeWithText("Cerita traveler").assertDoesNotExist()
        tap("navigation-profile")
        ui.onNodeWithTag("friend-count-FOLLOWERS").assertDoesNotExist()
        tap("navigation-community")
        ui.onNodeWithTag("friend-tab").assertDoesNotExist()
    }

    @Test fun relationsAloneDoNotEnableActivityFeedStoriesOrPush() {
        start(onlyRelations = true)
        ui.onNodeWithTag("story-author-ayu").assertDoesNotExist()
        tap("navigation-profile")
        waitFor(hasTestTag("friend-count-INCOMING"))
        ui.onNodeWithTag("friend-all").assertDoesNotExist()
        capture("relations")
        tap("friend-count-INCOMING")
        waitFor(hasTestTag("friend-APPROVE-request-1"))
        tap("friend-APPROVE-request-1")
        waitFor(hasText("Masuk (2)"))
        back()
        tap("navigation-community")
        ui.onNodeWithTag("friend-tab").assertDoesNotExist()
        tap("navigation-home")
        ui.onNodeWithContentDescription("Notifikasi").performClick()
        tap("notification-enable")
        ui.onNodeWithText("Itinerary publik baru").assertDoesNotExist()
        assertTrue(fixture.pushes.isEmpty())
    }

    @Test fun recipientCanBlockAndUnblockWithoutShowingHiddenIdentity() {
        start(onlyRelations = true)
        tap("navigation-profile")
        tap("friend-count-INCOMING")
        tap("friend-DECLINE-request-1")
        tap("friend-block")
        assertTrue(fixture.operations.isEmpty())
        tap("friend-confirm")
        waitFor(hasText("Masuk (2)"))
        assertEquals(listOf(FriendAction.BLOCK), fixture.operations)
        back()
        ui.onNodeWithContentDescription("Pengaturan").performClick()
        waitFor(hasText("Permintaan yang diblokir"))
        ui.onNodeWithText("Permintaan yang diblokir").performScrollTo().performClick()
        waitFor(hasText("@raniputri"))
        capture("blocked")
        tap("friend-UNBLOCK-request-1")
        tap("friend-confirm")
        waitFor(hasText("Belum ada relasi di sini."))
        assertEquals(listOf(FriendAction.BLOCK, FriendAction.UNBLOCK), fixture.operations)
        back()
        ui.onNodeWithText("Relasi yang ditangguhkan").performScrollTo().performClick()
        waitFor(hasText("Profil tidak tersedia"))
        ui.onNodeWithText("@raniputri").assertDoesNotExist()
        ui.onAllNodesWithText("Profil tidak tersedia").assertCountEquals(2)
        ui.onAllNodesWithText("Profil tidak tersedia")[0].assertHasNoClickAction()
        capture("suspended")
        tap("friend-REMOVE-suspended-1")
        tap("friend-confirm")
        tap("friend-UNFOLLOW-suspended-2")
        tap("friend-confirm")
        waitFor(hasText("Belum ada relasi di sini."))
        assertEquals(listOf(FriendAction.REMOVE, FriendAction.UNFOLLOW), fixture.operations.takeLast(2))
    }

    @Test fun revokedNotificationDoesNotAcknowledgeOrOpenOldTarget() {
        start()
        ui.onNodeWithContentDescription("Notifikasi").performClick()
        waitFor(hasTestTag("notification-card-notice-0"))
        fixture.revoked = true
        tap("notification-card-notice-0")
        waitFor(hasText("Tujuan tidak tersedia") or hasText("Notifikasi tidak tersedia"))
        ui.onNodeWithTag("friend-APPROVE-request-1").assertDoesNotExist()
        assertEquals(0, fixture.fixture.base.ackCalls.get())
        assertTrue(fixture.operations.isEmpty())
        capture("revoked")
    }

    @Test fun ownPublicCountReloadsIncludingZeroAndMissingWithoutSelfRelation() {
        start(onlyRelations = true)
        tap("navigation-profile")
        for (count in listOf(1, 0, null)) {
            fixture.publicFollowers = count
            tap("profile-public-action")
            waitFor(hasTestTag("profile-tab-itineraries"))
            val label = ui.onNodeWithTag("public-profile-followers")
            if (count == null) label.assertDoesNotExist()
            else label.assertTextEquals("$count Pengikut").assertIsDisplayed().assertHasNoClickAction()
            ui.onNodeWithTag("friend-relation").assertDoesNotExist()
            ui.onNode(hasProgressBarRangeInfo(androidx.compose.ui.semantics.ProgressBarRangeInfo.Indeterminate))
                .assertDoesNotExist()
            capture("followers-owner-${count ?: "missing"}")
            back()
            waitFor(hasTestTag("profile-public-action"))
        }
        assertTrue(fixture.relationReads.isEmpty())
        assertTrue(fixture.operations.isEmpty())
    }

    @Test fun publicCountSurvivesUnavailableFollowActions() {
        fixture.publicFollowers = 12
        fixture.relationUnavailable = true
        start(onlyRelations = true)
        tap("navigation-profile")
        tap("friend-count-INCOMING")
        waitFor(hasTestTag("friend-APPROVE-request-1"))
        ui.onNodeWithText("Rani Putri").performClick()
        waitFor(hasText("12 Pengikut"))
        ui.onNodeWithTag("friend-relation").assertDoesNotExist()
        ui.onNodeWithTag("public-profile-followers").assertIsDisplayed().assertHasNoClickAction()
        capture("followers-visitor-unavailable")
        assertEquals(listOf("raniputri"), fixture.relationReads)
        assertTrue(fixture.operations.isEmpty())
    }

    @Test fun incomingAndOutgoingRemainIndependent() {
        start()
        tap("navigation-profile")
        waitFor(hasTestTag("friend-count-INCOMING"))
        capture("owner")
        tap("friend-count-INCOMING")
        waitFor(hasTestTag("friend-APPROVE-request-1"))
        capture("requests")
        ui.onNodeWithText("Rani Putri").performClick()
        waitFor(hasTestTag("friend-relation"))
        ui.onNodeWithTag("public-profile-followers").assertTextEquals("128 Pengikut")
        capture("public")
        tap("friend-relation")
        assertTrue(fixture.operations.isEmpty())
        fixture.publicFollowers = 129
        tap("friend-confirm")
        waitFor(hasText("Menunggu"))
        waitFor(hasText("129 Pengikut"))
        capture("pending")
        back()
        tap("friend-APPROVE-request-1")
        waitFor(hasText("Masuk (2)"))
        capture("accepted")
        tap("friend-tab-SENT")
        waitFor(hasTestTag("friend-CANCEL-back-rani"))
        capture("sent")
        back()
        tap("friend-count-FOLLOWERS")
        waitFor(hasText("129 PENGIKUT"))
        capture("followers")
        assertEquals(listOf(FriendAction.REQUEST, FriendAction.APPROVE), fixture.operations)
    }

    private fun openIncomingProfile(name: String = "Rani Putri") {
        tap("navigation-profile")
        tap("friend-count-INCOMING")
        waitFor(hasText(name))
        ui.onNodeWithText(name).performClick()
        waitFor(hasTestTag("friend-review-incoming"))
    }

    @Test fun crossedRequestReviewTargetsOnlyIncomingAndBackDoesNotWrite() {
        start(width = 320)
        openIncomingProfile("Fajar Wibowo")
        ui.onNodeWithTag("friend-relation").assertTextEquals("Menunggu")
        ui.onNodeWithTag("friend-review-incoming").performScrollTo()
        capture("crossed-profile")
        tap("friend-review-incoming")
        waitFor(hasTestTag("friend-APPROVE-request-2"))
        ui.onNodeWithTag("friend-APPROVE-request-1").assertDoesNotExist()
        ui.onNodeWithTag("friend-DECLINE-request-2").assertIsDisplayed()
        capture("review-incoming")
        back()
        waitFor(hasTestTag("friend-review-incoming"))
        ui.onNodeWithTag("friend-relation").assertTextEquals("Menunggu")
        assertEquals(0, fixture.fixture.base.ackCalls.get())
        assertTrue(fixture.operations.isEmpty())
    }

    @Test fun aWithdrawnRequestCannotBeReplacedByAnotherWhenReviewingFromProfile() {
        start(onlyRelations = true)
        openIncomingProfile()
        fixture.withdrawIncoming("request-1")
        tap("friend-review-incoming")
        waitFor(hasText("Aktivitas ini sudah tidak tersedia."))
        ui.onNodeWithTag("friend-APPROVE-request-1").assertDoesNotExist()
        ui.onNodeWithTag("friend-APPROVE-request-2").assertDoesNotExist()
        ui.onNodeWithText("Fajar Wibowo").assertDoesNotExist()
        back()
        waitFor(hasTestTag("friend-relation"))
        ui.onNodeWithTag("friend-review-incoming").assertDoesNotExist()
        assertTrue(fixture.operations.isEmpty())
    }

    @Test fun returningFromBackgroundRechecksProfileAndDropsRevokedIdentityAndActions() {
        start()
        openIncomingProfile()
        val scenario = ui.activityRule.scenario
        val before = fixture.profileReads
        scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        fixture.publicFollowers = 0
        scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        waitFor(hasText("0 Pengikut"))
        assertTrue(fixture.profileReads > before)
        scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        fixture.profileUnavailable = true
        scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        waitFor(hasTestTag("public-profile-restricted"))
        ui.onNodeWithText("Rani Putri").assertDoesNotExist()
        ui.onNodeWithTag("public-profile-followers").assertDoesNotExist()
        ui.onNodeWithTag("friend-review-incoming").assertDoesNotExist()
        ui.onNodeWithTag("friend-relation").assertDoesNotExist()
        capture("profile-revoked")
        scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        fixture.withdrawIncoming("request-1")
        fixture.publicFollowers = 3
        fixture.profileUnavailable = false
        scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        waitFor(hasText("3 Pengikut"))
        waitFor(hasTestTag("friend-relation"))
        ui.onNodeWithTag("friend-review-incoming").assertDoesNotExist()
        ui.onNodeWithTag("public-profile-restricted").assertDoesNotExist()
        assertTrue(fixture.operations.isEmpty())
    }

    @Test fun restrictingRequiresExplicitConfirmationAndPreservesOtherPrivacyChoices() = restrictProfile(true)

    @Test fun doubleTapDuringDialogExitWritesOnce() = restrictProfile(false)

    private fun restrictProfile(reduce: Boolean) {
        start(reduceMotion = reduce)
        tap("navigation-profile")
        waitFor(hasContentDescription("Pengaturan"))
        ui.onNodeWithContentDescription("Pengaturan").performClick()
        ui.onNodeWithText("Privasi dan kontak darurat").performScrollTo().performClick()
        waitFor(hasText("Batasi profil publik"))
        ui.onNodeWithText("Batasi profil publik").performScrollTo().performClick()
        ui.onNodeWithTag("profile-settings-save").performScrollTo().performClick()
        waitFor(hasTestTag("profile-restrict-cancel"))
        ui.onNodeWithText("Hubungan mengikuti", substring = true).assertIsDisplayed()
        tap("profile-restrict-cancel")
        assertTrue(fixture.settingsWrites.isEmpty())
        tap("profile-settings-save")
        waitFor(hasTestTag("profile-restrict-confirm"))
        ui.waitForIdle()
        if (reduce) tap("profile-restrict-confirm") else {
            ui.mainClock.autoAdvance = false
            try {
                repeat(2) { ui.onNodeWithTag("profile-restrict-confirm").performClick() }
                ui.mainClock.advanceTimeBy(50)
                assertTrue(fixture.settingsWrites.isEmpty())
            } finally {
                ui.mainClock.autoAdvance = true
            }
        }
        ui.waitUntil(6_000) { fixture.settingsWrites.isNotEmpty() }
        assertEquals(listOf(TravelerSettings(null, null, null, false)), fixture.settingsWrites)
    }

    @Test fun followingUsesPublicItineraryTypographyWithAndWithoutPhotos() = compareCommunityCards(384)

    @Test fun followingMatchesPublicItinerariesAtFullWidth() = compareCommunityCards(400)

    private fun compareCommunityCards(width: Int) {
        fun textLayout(label: String): androidx.compose.ui.text.TextLayoutResult {
            val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            val node = ui.onAllNodesWithText(label, useUnmergedTree = true)[0].assertIsDisplayed()
            node.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val bounds = node.fetchSemanticsNode().boundsInRoot
            return layouts.single().also { layout ->
                assertEquals(label.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
                for (line in 0 until layout.lineCount) {
                    assertFalse(layout.isLineEllipsized(line))
                    assertTrue("Clipped: $label", layout.getLineRight(line) - layout.getLineLeft(line) <= bounds.width + 1)
                }
                assertTrue(layout.getLineBottom(layout.lineCount - 1) <= bounds.height + 1)
            }
        }
        val longDate = "29 Des 2026"
        val published = kotlin.time.Instant.fromEpochMilliseconds(
            java.util.GregorianCalendar(2026, java.util.Calendar.DECEMBER, 29, 14, 38).timeInMillis
        )
        val longName = "Android QA member4 Fixture"
        fixture.feedAuthorName = longName
        // Regular instrumented builds do not bundle the visual QA photos. Keep
        // the first card illustrated and the Trip explicitly coverless in both.
        val cover = fixture.all.first().cover ?: "android.resource://android/${android.R.drawable.ic_menu_gallery}"
        fixture.publicPublication = fixture.fixture.base.publicPlan.copy(publishedAt = published, coverUrl = cover)
        fixture.all = fixture.all.map { post ->
            if (post.kind == FeedKind.OPEN_TRIP) post.copy(publishedAt = published, cover = null)
            else post.copy(publishedAt = published, cover = post.cover ?: cover)
        }
        start(width = width)
        tap("navigation-community")
        waitFor(hasText("Arif Simulasi"))
        val name = textLayout("Arif Simulasi").layoutInput.style
        val handle = textLayout("@arif_simulasi").layoutInput.style
        val title = textLayout("Rute publik simulasi").layoutInput.style
        val publicDate = textLayout(longDate).layoutInput.style
        val publicDateBounds = ui.onNodeWithTag("community-published-public-plan", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val publicHeader = ui.onNodeWithTag("community-card-options-public-plan").getUnclippedBoundsInRoot()
        val publicCover = ui.onNodeWithTag("public-plan-action").getUnclippedBoundsInRoot()
        capture("community-public")
        tap("friend-tab")
        waitFor(hasText(longDate))
        fixture.all.take(2).forEach { post ->
            ui.onNodeWithTag("feed-published-${post.key}", useUnmergedTree = true)
                .assertIsDisplayed().assertTextEquals(longDate)
        }
        val feedDate = textLayout(longDate).layoutInput.style
        assertEquals(publicDate.fontSize, feedDate.fontSize)
        assertEquals(publicDate.fontWeight, feedDate.fontWeight)
        assertEquals(publicDate.lineHeight, feedDate.lineHeight)
        val key = fixture.all.first().key
        val feedDateBounds = ui.onNodeWithTag("feed-published-$key", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val feedHeader = ui.onNodeWithTag("feed-author-$key").getUnclippedBoundsInRoot()
        val feedCover = ui.onNodeWithTag("feed-post-$key").getUnclippedBoundsInRoot()
        val tabs = listOf("community-public-tab", "community-curated-tab", "friend-tab")
            .map { ui.onNodeWithTag(it).getUnclippedBoundsInRoot() }
        assertTrue(tabs.all { it.bottom == tabs.first().bottom && it.top == tabs.first().top })
        val end = ui.onNodeWithTag("feed-filter-OPEN_TRIP").getUnclippedBoundsInRoot()
        assertTrue("Open Trip filter outside gutter", end.right <= tabs.last().right)
        assertEquals(publicDateBounds.right.value, feedDateBounds.right.value, 1f)
        assertEquals((publicCover.top - publicHeader.bottom).value, (feedCover.top - feedHeader.bottom).value, 1f)
        assertEquals((publicCover.right - publicCover.left).value, (feedCover.right - feedCover.left).value, 1f)
        assertEquals((publicCover.bottom - publicCover.top).value, (feedCover.bottom - feedCover.top).value, 1f)
        for (author in listOf(longName, "Dimas Aruna")) {
            val actual = textLayout(author).layoutInput.style
            assertEquals(name.fontSize, actual.fontSize)
            assertEquals(name.fontWeight, actual.fontWeight)
            assertEquals(name.lineHeight, actual.lineHeight)
        }
        for (text in listOf("@ayulestari", longDate)) {
            val actual = textLayout(text).layoutInput.style
            assertEquals(handle.fontSize, actual.fontSize)
            assertEquals(handle.lineHeight, actual.lineHeight)
        }
        for (text in listOf("Dari gang kota ke pesisir", "Pagi di Candi Prambanan")) {
            val actual = textLayout(text).layoutInput.style
            assertEquals(title.fontSize, actual.fontSize)
            assertEquals(title.letterSpacing, actual.letterSpacing)
        }
        capture("community-following")
    }

    @Test fun profilePreviewRecoversAndOnlyShowsThreeAccessiblePublications() {
        fixture.previewOffline = true
        start()
        tap("navigation-profile")
        waitFor(hasTestTag("friend-preview-retry"))
        ui.onNodeWithTag("friend-count-FOLLOWING").assertExists()
        ui.onNodeWithTag("friend-preview-empty").assertDoesNotExist()
        capture("preview-retry")
        fixture.previewOffline = false
        tap("friend-preview-retry")
        val first = "friend-preview-ITINERARY/publication-1"
        val trip = "friend-preview-OPEN_TRIP/publication-2"
        waitFor(hasTestTag(first))
        ui.onNodeWithTag(first).assert(hasText(fixture.all[0].title)).assertHasClickAction()
        ui.onNodeWithTag(trip).assert(hasText(fixture.all[1].title)).assertHasClickAction()
        ui.onNodeWithTag("friend-preview-author-ITINERARY/publication-1")
            .assertTextEquals("${fixture.all[0].author.name} · Itinerary publik").assertHasClickAction()
        ui.onNodeWithTag("friend-preview-author-OPEN_TRIP/publication-2")
            .assertTextEquals("${fixture.all[1].author.name} · Open Trip").assertHasClickAction()
        ui.onNodeWithTag("friend-preview-avatar-ITINERARY/publication-1").assertWidthIsEqualTo(44.dp).assertHasClickAction()
        ui.onNodeWithTag("friend-preview-OPEN_TRIP/publication-4").assertDoesNotExist()
        ui.onNodeWithTag("friend-preview-ITINERARY/publication-3").performScrollTo().assertIsDisplayed()
        capture("preview-ready")
        tap("friend-preview-avatar-ITINERARY/publication-1")
        waitFor(hasTestTag("friend-mute"))
        capture("preview-avatar-profile")
        back()
        waitFor(hasTestTag(first))
        ui.onNodeWithTag("friend-preview-author-ITINERARY/publication-1")
            .performScrollTo().performTouchInput { click() }
        waitFor(hasTestTag("friend-mute"))
        capture("preview-name-profile")
        fixture.withdrawn += "publication-1"
        back()
        waitFor(hasTestTag(trip))
        ui.onNodeWithTag(first).assertDoesNotExist()
        ui.onNodeWithText(fixture.all[1].title, useUnmergedTree = true)
            .performScrollTo().assertIsDisplayed().performTouchInput { click() }
        waitFor(hasText(fixture.all[1].title))
        waitFor(hasText("Minta bergabung"))
        capture("preview-trip-detail")
        assertTrue(fixture.operations.isEmpty())
    }

    @Test fun followingFromProfileRestoresScrollAndDoesNotHijackTabBack() {
        start()
        tap("navigation-profile")
        waitFor(hasTestTag("friend-all"))
        ui.onNodeWithTag("personal-profile-content").performTouchInput {
            swipe(center, center.copy(y = center.y - 160f), durationMillis = 600)
        }
        val all = ui.onNodeWithTag("friend-all").assertIsDisplayed()
        val before = all.getUnclippedBoundsInRoot().top
        all.performClick()
        waitFor(hasTestTag("friend-feed"))
        back()
        waitFor(hasTestTag("friend-all"))
        assertEquals(before.value, all.getUnclippedBoundsInRoot().top.value, 1f)
        tap("navigation-community")
        waitFor(hasTestTag("friend-feed"))
        back()
        waitFor(hasTestTag("home-profile"))
    }

    @Test fun profilePreviewDistinguishesNoPublicationsFromNoFollowing() {
        fixture.noContent = true
        start()
        tap("navigation-profile")
        waitFor(hasTestTag("friend-preview-empty"))
        ui.onNodeWithTag("friend-preview-empty").assertTextEquals("Belum ada itinerary atau Open Trip baru.")
        capture("preview-no-publications")
        tap("friend-all")
        waitFor(hasTestTag("friend-feed"))
        fixture.clearFollowing()
        tap("navigation-profile")
        waitFor(hasText("Kamu belum mengikuti siapa pun."))
        ui.onNodeWithTag("friend-preview-empty").assertTextEquals("Kamu belum mengikuti siapa pun.")
        capture("preview-no-following")
        tap("friend-explore")
        waitFor(hasTestTag("catalog-search"))
        ui.onNodeWithTag("friend-feed").assertDoesNotExist()
    }

    @Test fun previewOpensFilteredFeedAndPublicProfile() {
        start()
        tap("navigation-profile")
        tap("friend-all")
        waitFor(hasTestTag("feed-author-ITINERARY/publication-1"))
        capture("following")
        tap("feed-filter-OPEN_TRIP")
        waitFor(hasText("Pagi di Candi Prambanan"))
        capture("trip")
        ui.onNodeWithText("Dari gang kota ke pesisir").assertDoesNotExist()
        tap("feed-author-OPEN_TRIP/publication-2")
        waitFor(hasTestTag("friend-mute"))
        capture("followed")
        tap("friend-mute")
        ui.waitUntil(5_000) { fixture.operations == listOf(FriendAction.MUTE) }
        back()
        waitFor(hasText("Pagi di Candi Prambanan"))
        ui.onNodeWithTag("feed-filter-OPEN_TRIP").assertIsSelected()
        tap("feed-filter-ITINERARY")
        waitFor(hasText("Dari gang kota ke pesisir"))
        capture("itinerary")
        tap("feed-post-ITINERARY/publication-1")
        waitFor(hasText("Dari gang kota ke pesisir"))
        ui.onNodeWithTag("friend-feed").assertDoesNotExist()
        back()
        waitFor(hasTestTag("friend-feed"))
        ui.onNodeWithTag("feed-filter-ITINERARY").assertIsSelected()
    }

    @Test fun feedDoesNotUnlockNotificationsAndStoryReaderRevalidatesAfterBack() {
        start(feedOnly = true)
        waitFor(hasTestTag("story-author-ayu"))
        assertTrue(fixture.storyReads.isEmpty())
        assertTrue(fixture.seen.isEmpty())
        capture("feed-home")
        // Advancing to idle would also advance the seven-second story clock.
        ui.mainClock.autoAdvance = false
        tap("story-author-ayu")
        waitFor(hasTestTag("story-title"))
        ui.mainClock.advanceTimeUntil(1_500) { fixture.seen.isNotEmpty() }
        assertEquals(setOf("publication-1"), fixture.seen)
        capture("feed-story", true)
        tap("story-detail")
        ui.mainClock.autoAdvance = true
        waitFor(hasText(fixture.all.first().title))
        ui.onNodeWithTag("story-viewer").assertDoesNotExist()
        ui.mainClock.autoAdvance = false
        back()
        ui.mainClock.advanceTimeBy(600)
        waitFor(hasTestTag("story-title"))
        ui.onNodeWithTag("story-title").assertTextEquals(fixture.all.first().title)
        assertEquals(listOf("ayu", "ayu"), fixture.storyReads)
        tap("story-close")
        ui.mainClock.autoAdvance = true
        tap("navigation-profile")
        waitFor(hasTestTag("friend-preview-ITINERARY/publication-1"))
        capture("feed-owner")
        tap("friend-all")
        waitFor(hasTestTag("feed-author-ITINERARY/publication-1"))
        capture("feed-all")
        tap("feed-author-ITINERARY/publication-1")
        waitFor(hasTestTag("friend-relation"))
        ui.onNodeWithTag("friend-mute").assertDoesNotExist()
        back()
        tap("navigation-home")
        ui.onNodeWithContentDescription("Notifikasi").performClick()
        tap("notification-enable")
        ui.onNodeWithText("Aktivitas Teman").assertDoesNotExist()
        assertTrue(fixture.pushes.isEmpty())
        assertEquals(0, fixture.fixture.base.ackCalls.get())
    }

    @Test fun feedAndStoryRenderPublicFieldsWithNoCoverAndNoProfileLookups() {
        // Same nullable display projection as the Apps 5.10 test responses. No catalog hydration.
        fixture.all = fixture.all.mapIndexed { i, item ->
            when (i) {
                0 -> item.copy(place = "Yogyakarta", details = "3 Spot", badge = "1 hari", cover = null, summary = null)
                1 -> item.copy(place = "Prambanan", details = "3 kursi tersisa", badge = "Pendaftaran dibuka",
                    tripDate = "2027-01-20", cover = null, summary = null)
                else -> item
            }
        }
        start(feedOnly = true)
        ui.mainClock.autoAdvance = false
        try {
            tap("story-author-ayu")
            waitFor(hasTestTag("story-facts"))
            ui.onNodeWithTag("story-facts").assertTextEquals("Yogyakarta · 1 hari · 3 Spot")
            ui.onNodeWithTag("story-byline", useUnmergedTree = true).assert(hasText("Yogyakarta · ", substring = true)).assertIsDisplayed()
            capture("wire-story", true)
            tap("story-close")
        } finally { ui.mainClock.autoAdvance = true }
        tap("navigation-community")
        tap("friend-tab")
        waitFor(hasText("1 hari"))
        ui.onNodeWithTag("feed-post-ITINERARY/publication-1").assert(hasText("ITINERARY PUBLIK")).assertHasClickAction()
        ui.onNodeWithTag("feed-post-OPEN_TRIP/publication-2").assert(hasText("OPEN TRIP")).assertHasClickAction()
        ui.onNodeWithText("Yogyakarta").assertIsDisplayed()
        ui.onNodeWithText("Pendaftaran dibuka").assertIsDisplayed()
        ui.onNodeWithText("20 Jan 2027", substring = true).assertIsDisplayed()
        ui.onNode(hasText("20 Jan 2027", substring = true) and hasText("Prambanan", substring = true)).assertIsDisplayed()
        capture("wire-feed")
        assertEquals(listOf("ayu"), fixture.storyReads)
        assertTrue(fixture.operations.isEmpty())
    }

    @Test fun withdrawnItemKeepsTheOtherStoryUntilItTooIsWithdrawn() {
        start(feedOnly = true)
        waitFor(hasTestTag("story-author-ayu"))
        ui.mainClock.autoAdvance = false
        try {
            fixture.withdrawOnView = fixture.all[0].publicationId
            tap("story-author-ayu")
            ui.mainClock.advanceTimeUntil(2_000) { fixture.withdrawn.size == 1 }
            ui.mainClock.advanceTimeBy(360)
            ui.onNodeWithTag("story-viewer").assertDoesNotExist()
            waitFor(hasTestTag("story-author-ayu"))
            capture("one-remaining")
            fixture.withdrawOnView = fixture.all[3].publicationId
            tap("story-author-ayu")
            ui.mainClock.advanceTimeUntil(2_000) { fixture.withdrawn.size == 2 }
            ui.mainClock.advanceTimeBy(360)
            waitFor(hasTestTag("story-author-dimas"))
            ui.onNodeWithTag("story-author-ayu").assertDoesNotExist()
            ui.onNodeWithTag("story-viewer").assertDoesNotExist()
            assertTrue(fixture.seen.isEmpty())
            capture("group-removed")
        } finally { ui.mainClock.autoAdvance = true }
    }

    @Test fun revalidatesFilteredPagesAndRestoresScrollOnBack() {
        fixture.pageSize = 2
        start(feedOnly = true)
        tap("navigation-community")
        tap("friend-tab")
        tap("feed-filter-ITINERARY")
        val list = ui.onNodeWithTag("friend-feed")
        waitFor(hasTestTag("feed-post-ITINERARY/publication-1"))
        list.performScrollToNode(hasTestTag("feed-more"))
        tap("feed-more")
        ui.waitUntil(5_000) { fixture.feedRequests.lastOrNull()?.second == "next-2" }
        val last = "feed-post-ITINERARY/publication-6"
        list.performScrollToNode(hasTestTag(last))
        ui.onNodeWithTag(last).performScrollTo().assertIsDisplayed()
        val before = ui.onNodeWithTag(last).getUnclippedBoundsInRoot().top
        capture("page-before")
        tap(last)
        waitFor(hasTestTag("public-itinerary-author"))
        back()
        waitFor(hasTestTag(last))
        ui.waitForIdle()
        ui.onNodeWithTag("feed-filter-ITINERARY").assertIsSelected()
        ui.onNodeWithTag(last).assertIsDisplayed()
        val after = ui.onNodeWithTag(last).getUnclippedBoundsInRoot().top
        capture("page-after")
        assertEquals(before.value, after.value, 1f)
        assertEquals(listOf(null, "next-2"), fixture.feedRequests.takeLast(2).map { it.second })
        assertTrue(fixture.feedRequests.takeLast(2).all { it.first == FeedKind.ITINERARY })
        assertTrue(fixture.seen.isEmpty())
    }

    @Test fun revokedStoryNeverDisplaysOrMarksAView() {
        start(feedOnly = true)
        waitFor(hasTestTag("story-author-ayu"))
        fixture.revoked = true
        tap("story-author-ayu")
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("story-author-ayu").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithTag("story-viewer").assertDoesNotExist()
        assertTrue(fixture.seen.isEmpty())
        assertTrue(fixture.operations.isEmpty())
    }

    @Test fun storiesResumeAndCrossAuthorBoundaries() {
        start()
        waitFor(hasTestTag("story-author-ayu"))
        assertTrue(fixture.seen.isEmpty())
        capture("stories")
        ui.mainClock.autoAdvance = false
        tap("story-author-ayu")
        waitFor(hasTestTag("story-title"))
        ui.mainClock.advanceTimeUntil(1_500) { fixture.seen.contains("publication-1") }
        ui.onNodeWithTag("story-byline", useUnmergedTree = true).assert(hasText("Jogja & Bantul · ", substring = true))
        ui.onNodeWithTag("story-facts").assertTextEquals("Jogja & Bantul · 2 hari · 4 Spot")
        capture("story1", true)
        ui.onNodeWithTag("story-title").assertTextEquals(fixture.all[0].title)
        tap("story-close")
        tap("story-author-ayu")
        waitFor(hasText(fixture.all[3].title))
        ui.mainClock.advanceTimeUntil(1_500) { fixture.seen.contains("publication-4") }
        capture("story2", true)
        ui.onNodeWithTag("story-viewer").performTouchInput { swipeLeft() }
        ui.mainClock.advanceTimeBy(160)
        waitFor(hasText(fixture.all[1].title))
        ui.onNodeWithTag("story-byline", useUnmergedTree = true).assert(hasText("Sleman, Yogyakarta · ", substring = true))
        ui.onNodeWithTag("story-facts").assertTextEquals("16 Jan 2027 · 3 kursi tersisa")
        capture("story3", true)
        ui.onNodeWithTag("story-viewer").performTouchInput { swipeRight() }
        ui.mainClock.advanceTimeBy(160)
        waitFor(hasText(fixture.all[3].title))
        tap("story-close")
        ui.mainClock.autoAdvance = true
        ui.onNodeWithContentDescription("Semua cerita Ayu Lestari sudah dilihat").assertExists()
        assertEquals(0, fixture.fixture.base.ackCalls.get())
        capture("seen")
    }

    @Test fun autoplayKeepsOneViewerWhileNextAuthorIsLoading() {
        val nextAuthor = kotlinx.coroutines.CompletableDeferred<Unit>()
        fixture.withdrawn += fixture.all.drop(2).map { it.publicationId }
        fixture.beforeStoryRead = { if (it == fixture.dimas.id) nextAuthor.await() }
        start()
        ui.mainClock.autoAdvance = false
        try {
            tap("story-author-ayu")
            waitFor(hasText(fixture.all[0].title))
            val viewer = ui.onNodeWithTag("story-viewer")
            val dialog = ui.onNode(isDialog())
            val viewerId = dialog.fetchSemanticsNode().id
            awaitStoryDisplay("publication-1")
            ui.mainClock.advanceTimeBy(7_200)
            ui.waitUntil(5_000) { fixture.dimas.id in fixture.storyReads }
            ui.mainClock.advanceTimeBy(1_200)
            viewer.assertIsDisplayed()
            ui.onNodeWithTag("story-cover-loading").assertIsDisplayed()
            ui.onNodeWithTag("story-title").assertTextEquals(fixture.all[0].title)
            ui.onNodeWithTag("story-detail").assertIsNotEnabled()
            ui.onNodeWithTag("story-close").assertIsEnabled()
            assertEquals(setOf("publication-1"), fixture.seen)
            assertEquals(viewerId, dialog.fetchSemanticsNode().id)
            capture("switch-wait", true)
            nextAuthor.complete(Unit)
            waitFor(hasText(fixture.all[1].title))
            awaitStoryDisplay("publication-2")
            assertEquals(viewerId, dialog.fetchSemanticsNode().id)
            ui.onNodeWithTag("story-detail").assertIsEnabled()
            assertEquals(setOf("publication-1", "publication-2"), fixture.seen)
            capture("switch-next", true)
            ui.mainClock.advanceTimeBy(6_000)
            viewer.assertIsDisplayed()
            ui.mainClock.advanceTimeBy(1_100)
            viewer.assertDoesNotExist()
            ui.onNodeWithTag("navigation-home").assertIsDisplayed()
        } finally {
            nextAuthor.complete(Unit)
            ui.mainClock.autoAdvance = true
        }
    }

    @Test fun holdPausesAutoplayAndLastStoryCloses() {
        start()
        ui.mainClock.autoAdvance = false
        try {
            tap("story-author-ayu")
            val story = ui.onNodeWithTag("story-viewer")
            story.performTouchInput { down(center) }
            ui.mainClock.advanceTimeBy(8_000)
            ui.onNodeWithTag("story-title").assertTextEquals(fixture.all[0].title)
            assertEquals(setOf("publication-1"), fixture.seen)
            story.performTouchInput { up() }
            ui.mainClock.advanceTimeBy(7_200)
            ui.onNodeWithTag("story-title").assertTextEquals(fixture.all[3].title)
            tap("story-close")
            ui.onNodeWithTag("story-author-intan").performScrollTo()
            ui.mainClock.advanceTimeBy(300)
            tap("story-author-intan")
            ui.onNodeWithTag("story-title").assertTextEquals(fixture.all.last().title)
            ui.mainClock.advanceTimeBy(7_200)
            // Returning to Home placed the viewed author after unseen authors.
            ui.onNodeWithTag("story-title").assertTextEquals(fixture.all[0].title)
            ui.mainClock.advanceTimeBy(7_200)
            ui.onNodeWithTag("story-title").assertTextEquals(fixture.all[3].title)
            ui.mainClock.advanceTimeBy(7_200)
            story.assertDoesNotExist()
            assertEquals(0, fixture.fixture.base.ackCalls.get())
        } finally { ui.mainClock.autoAdvance = true }
    }

    @Test fun emptyFilterAndRevocationRevalidateWhenReturning() {
        fixture.onlyPlans = true
        start()
        tap("navigation-community")
        tap("friend-tab")
        tap("feed-filter-OPEN_TRIP")
        waitFor(hasText("Tidak ada publikasi untuk filter ini."))
        capture("empty-filter")
        tap("feed-filter-all")
        tap("feed-author-ITINERARY/publication-1")
        waitFor(hasTestTag("friend-mute"))
        fixture.revoked = true
        back()
        waitFor(hasText("Belum ada itinerary atau Open Trip baru."))
        ui.onNodeWithText(fixture.all.first().title).assertDoesNotExist()
        capture("empty-feed")
        tap("navigation-home")
        ui.onNodeWithTag("story-author-ayu").assertDoesNotExist()
        fixture.clearFollowing()
        tap("navigation-community")
        tap("friend-tab")
        waitFor(hasText("Kamu belum mengikuti siapa pun."))
        capture("no-following")
        ui.onNodeWithText("Buka Community").performClick()
        waitFor(hasTestTag("catalog-search"))
    }

    @Test fun tripRechecksRegistrationWithoutCreatingAnotherPublication() {
        start()
        tap("navigation-community")
        tap("friend-tab")
        tap("feed-filter-OPEN_TRIP")
        waitFor(hasText("Belum dibuka"))
        tap("feed-post-OPEN_TRIP/publication-4")
        waitFor(hasText("Akhir pekan di Borobudur"))
        ui.onNodeWithText("Minta bergabung").assertDoesNotExist()
        capture("trip-scheduled")
        fixture.registrationOpen = true
        back()
        waitFor(hasTestTag("feed-post-OPEN_TRIP/publication-4"))
        ui.onAllNodesWithText("Akhir pekan di Borobudur").assertCountEquals(1)
        ui.onNodeWithText("Belum dibuka").assertDoesNotExist()
        tap("feed-post-OPEN_TRIP/publication-4")
        waitFor(hasText("Minta bergabung"))
        capture("trip-open")
        assertTrue(fixture.seen.isEmpty())
        assertEquals(0, fixture.fixture.base.ackCalls.get())
    }

    @Test fun pendingRequestsReserveAvatarRowsUntilTheDirectoryArrives() {
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        fixture.beforePeople = { release.await() }
        start()
        try {
            tap("navigation-profile")
            tap("friend-count-INCOMING")
            waitFor(hasTestTag("friend-directory-loading"))
            ui.onNodeWithTag("friend-directory-loading").assertIsDisplayed()
            ui.onNodeWithTag("action-progress").assertDoesNotExist()
            ui.onNodeWithTag("action-spinner").assertDoesNotExist()
            ui.onNodeWithTag("friend-DECLINE-request-1").assertDoesNotExist()
            capture("requests-loading")
        } finally { release.complete(Unit) }
        waitFor(hasTestTag("friend-DECLINE-request-1"))
        ui.onNodeWithTag("friend-directory-loading").assertDoesNotExist()
    }

    @Test fun emptyHomeAndNarrowRequests() {
        fixture.noContent = true
        start(width = 320)
        ui.onNodeWithText("Cerita traveler").assertDoesNotExist()
        tap("navigation-profile")
        tap("friend-count-INCOMING")
        waitFor(hasTestTag("friend-DECLINE-request-1"))
        capture("requests320")
        tap("friend-DECLINE-request-1")
        tap("friend-confirm")
        waitFor(hasText("Masuk (2)"))
        assertEquals(listOf(FriendAction.DECLINE), fixture.operations)
    }

    @Test fun inboxClickRevalidatesAndPushTogglesSaveImmediately() {
        start()
        ui.onNodeWithContentDescription("Notifikasi").performClick()
        waitFor(hasTestTag("notification-card-notice-0"))
        capture("inbox")
        assertEquals(0, fixture.fixture.base.ackCalls.get())
        tap("notification-card-notice-0")
        waitFor(hasTestTag("friend-APPROVE-request-1"))
        ui.waitUntil(5_000) { fixture.fixture.base.ackCalls.get() == 1 }
        assertTrue(fixture.operations.isEmpty())
        back()
        tap("notification-enable")
        waitFor(hasText("Itinerary publik baru"))
        ui.onNodeWithText("Itinerary publik baru").performScrollTo().performClick()
        ui.waitUntil(5_000) { fixture.pushes.size == 1 }
        assertTrue(fixture.prefs.itinerary)
        capture("preferences")
    }
}
