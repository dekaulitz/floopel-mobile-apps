package com.floopel.feature.traveler.presentation

import androidx.lifecycle.ViewModelStore
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.account.profileXpProgress
import com.floopel.feature.traveler.testing.TravelerFigmaFixture
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class TravelerFigmaStateTest {
    private val dispatcher = StandardTestDispatcher()
    private val owners = mutableListOf<ViewModelStore>()
    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun close() { owners.forEach(ViewModelStore::clear); Dispatchers.resetMain() }
    private fun model(f: TravelerFigmaFixture) = TravelerViewModel(f.runtime, worker = dispatcher).also { owners += ViewModelStore().apply { put("test", it) } }
    private fun inbox(m: TravelerViewModel) = m.open(TravelerRoute(Destination.NOTIFICATIONS))
    private fun ownProfile(m: TravelerViewModel, f: TravelerFigmaFixture) = m.open(TravelerRoute(Destination.PUBLIC_PROFILE, f.profile.username))
    private fun spot(m: TravelerViewModel, f: TravelerFigmaFixture) = m.openEntry(f.spot)

    @Test fun openTripDiscussionUsesThePublicTripAndKeepsDraftsOutOfOtherReaders() = runTest {
        val f = TravelerFigmaFixture()
        val m = model(f)
        advanceUntilIdle()
        m.openTrip(f.base.tripId)
        advanceUntilIdle()
        m.openReaderComments()
        advanceUntilIdle()
        val comments = m.state.value.spotContent.comments
        assertTrue(comments.open)
        assertEquals(CommentTarget.OPEN_TRIP, comments.scope?.target)
        assertEquals(f.base.tripId, comments.scope?.id)
        assertEquals(f.base.openTrip.name, comments.scope?.title)
        assertEquals(1201L, comments.total)
        val root = assertNotNull(comments.page.value).items.single()
        m.spotCommentReplies(root.id)
        advanceUntilIdle()
        assertEquals(root.id, m.state.value.spotContent.comments.replyPages[root.id]?.value?.items?.single()?.parentId)
        m.replyToSpotComment(root)
        m.spotCommentDraft("Titik kumpulnya di mana?")
        m.sendSpotComment()
        advanceUntilIdle()
        assertEquals(1, f.commentCreates.get())
        assertEquals("", m.state.value.spotContent.comments.draft)
        m.spotCommentDraft("Khusus trip")
        m.back()
        m.openReaderComments()
        advanceUntilIdle()
        assertEquals("Khusus trip", m.state.value.spotContent.comments.draft)
        m.closeSpotComments()
        spot(m, f)
        advanceUntilIdle()
        m.openReaderComments()
        advanceUntilIdle()
        assertEquals(CommentTarget.SPOT, m.state.value.spotContent.comments.scope?.target)
        assertEquals("", m.state.value.spotContent.comments.draft)
    }

    @Test fun organizerDiscussionNeedsAnActivePublicTripAndMatchingPublicReader() = runTest {
        val f = TravelerFigmaFixture()
        val m = model(f)
        advanceUntilIdle()
        val capabilities = TripMemberCapabilities(TripVisibility.PUBLIC, null, null, 5, 3, true, null, false)
        val trip = f.base.trip.copy(capabilities = capabilities)
        val publicTrip = f.base.openTrip.copy(viewer = OpenTripViewer.ORGANIZER)
        val state = m.state.value.copy(stack = listOf(TravelerRoute(Destination.TRIP, trip.id, tripArrival = TripArrival.ORGANIZER)),
            trip = ReadState(trip), openTrip = ReadState(publicTrip))
        assertEquals(publicTrip, state.discussionTrip)
        assertNull(state.copy(openTrip = ReadState(publicTrip.copy(id = "different"))).discussionTrip)
        assertNull(state.copy(openTrip = ReadState(publicTrip, failure = ReadFailure(404))).discussionTrip)
        assertNull(state.copy(trip = ReadState(trip.copy(status = TripStatus.COMPLETED))).discussionTrip)
        assertNull(state.copy(trip = ReadState(trip.copy(capabilities = capabilities.copy(visibility = TripVisibility.PRIVATE)))).discussionTrip)
    }

    @Test fun filteringAndAppendingTheInboxAreReadsAndAppendFailurePreservesExistingItems() = runTest {
        val f = TravelerFigmaFixture(); val m = model(f); advanceUntilIdle()
        f.notificationResult = CatalogResult.Ready(NotificationPage(listOf(f.unread), 1, 2, 3, 2)); f.nextNotificationResult = CatalogResult.NetworkError
        inbox(m); advanceUntilIdle(); m.more(); advanceUntilIdle()
        assertEquals(listOf(f.unread.id), m.state.value.notifications.value?.items?.map { it.id }); assertNotNull(m.state.value.notifications.failure)
        f.nextNotificationResult = CatalogResult.Ready(NotificationPage(listOf(f.unread, f.read), 2, 2, 3, 2)); m.more(); advanceUntilIdle()
        assertEquals(listOf(f.unread.id, f.read.id), m.state.value.notifications.value?.items?.map { it.id })
        m.notificationFilter(NotificationClass.SYSTEM); advanceUntilIdle()
        assertTrue(f.reads.contains("inbox:1:system")); assertEquals(0, f.base.ackCalls.get())
    }
    @Test fun aGroupInvitationNeedsExplicitActionAndFreshAccessBeforeAcknowledging() = runTest {
        val f = TravelerFigmaFixture(); val m = model(f); advanceUntilIdle(); inbox(m); advanceUntilIdle()
        val id = "34000000-1234-4000-8000-000000000001"
        val item = f.unread.copy(targetUrl = "/quest-group-invitations/$id")
        f.lookupResult = CatalogResult.Ready(item)
        m.previewInboxItem(item.id); advanceUntilIdle()
        assertEquals(Destination.NOTIFICATION_DETAIL, m.state.value.route.destination)
        m.targetVisible(m.state.value.route); advanceUntilIdle()
        assertEquals(0, f.base.ackCalls.get())
        val hold = CompletableDeferred<Unit>()
        f.beforeLookup = { hold.await() }
        f.lookupResult = CatalogResult.Ready(item.copy(targetUrl = "/quest-group-invitations/${id.dropLast(1)}2"))
        m.checkGroupInvitation(); m.checkGroupInvitation(); runCurrent()
        assertTrue(m.state.value.route.checkingGroupInvitation)
        hold.complete(Unit); advanceUntilIdle()
        assertEquals(404, m.state.value.notification.failure?.status)
        assertEquals(0, f.base.ackCalls.get())
        f.lookupResult = CatalogResult.Ready(item)
        m.back(); advanceUntilIdle()
        assertEquals(Destination.NOTIFICATION_DETAIL, m.state.value.route.destination)
        m.checkGroupInvitation(); advanceUntilIdle()
        assertEquals(Destination.QUEST_GROUP_INVITATION, m.state.value.route.destination)
        assertEquals(id, m.state.value.route.id)
        assertEquals(item.id, m.state.value.route.inboxId)
        assertEquals(0, f.base.ackCalls.get())
    }

    @Test fun aLateInboxLookupCannotNavigateAfterBack() = runTest {
        val f = TravelerFigmaFixture(); val m = model(f); advanceUntilIdle(); inbox(m); advanceUntilIdle()
        val gate = CompletableDeferred<Unit>(); f.beforeLookup = { withContext(NonCancellable) { gate.await() } }
        m.openNotification(f.unread.id); runCurrent(); assertEquals(Destination.NOTIFICATION_OPEN, m.state.value.route.destination)
        m.back(); runCurrent(); gate.complete(Unit); advanceUntilIdle()
        assertEquals(Destination.NOTIFICATIONS, m.state.value.route.destination); assertEquals(0, f.base.ackCalls.get())
    }
    @Test fun aLateInboxLookupCannotRestoreContentAfterAnActorChange() = runTest {
        val f = TravelerFigmaFixture(); val m = model(f); advanceUntilIdle(); inbox(m); advanceUntilIdle()
        val gate = CompletableDeferred<Unit>(); f.beforeLookup = { withContext(NonCancellable) { gate.await() } }
        m.openNotification(f.unread.id); runCurrent(); f.base.identityState.value = TravelerIdentityView(generation = 2); runCurrent()
        gate.complete(Unit); advanceUntilIdle()
        assertEquals(Destination.LOGIN, m.state.value.route.destination); assertNull(m.state.value.notification.value); assertEquals(0, f.base.ackCalls.get())
    }
    @Test fun aNullTargetPreviewNeverAcknowledgesEvenAfterVisibleRefreshAndBack() = runTest {
        val f = TravelerFigmaFixture(); val m = model(f); advanceUntilIdle(); inbox(m); advanceUntilIdle()
        f.lookupResult = CatalogResult.Ready(f.unread.copy(targetUrl = null)); m.openNotification(f.unread.id); advanceUntilIdle()
        assertEquals(Destination.NOTIFICATION_DETAIL, m.state.value.route.destination)
        m.targetVisible(m.state.value.route); m.refresh(); advanceUntilIdle(); m.targetVisible(m.state.value.route)
        m.returnToNotifications(); advanceUntilIdle(); assertEquals(0, f.base.ackCalls.get())
    }
    @Test fun unavailableMalformedAndFailedInboxTargetsNeverAcknowledge() = runTest {
        val f = TravelerFigmaFixture(); val m = model(f); advanceUntilIdle(); inbox(m); advanceUntilIdle()
        for (result in listOf(CatalogResult.Ready(f.unread.copy(targetUrl = "https://untrusted.invalid/path")), CatalogResult.HttpError(403), CatalogResult.HttpError(404), CatalogResult.NetworkError)) {
            f.lookupResult = result; m.openNotification(f.unread.id); advanceUntilIdle()
            m.targetVisible(m.state.value.route); assertEquals(0, f.base.ackCalls.get()); m.returnToNotifications(); advanceUntilIdle()
        }
    }
    @Test fun onlyAVisibleAuthorizedDestinationAcknowledgesTheOriginalInboxIdentifierOnce() = runTest {
        val f = TravelerFigmaFixture(); val m = model(f); advanceUntilIdle(); inbox(m); advanceUntilIdle()
        m.openNotification(f.unread.id); advanceUntilIdle()
        val route = m.state.value.route
        assertEquals(Destination.NOTICE, route.destination); assertEquals(f.base.noticeId, route.id); assertEquals(f.base.inboxId, route.inboxId)
        assertEquals(0, f.base.ackCalls.get()); m.targetVisible(route); m.targetVisible(route); advanceUntilIdle()
        assertEquals(1, f.base.ackCalls.get()); assertEquals(f.base.inboxId, f.base.lastAcknowledged)
    }
    @Test fun anInboxItemForADifferentIdentifierIsRejectedBeforeNavigation() = runTest {
        val f = TravelerFigmaFixture(); val m = model(f); advanceUntilIdle(); inbox(m); advanceUntilIdle()
        f.lookupResult = CatalogResult.Ready(f.read); m.openNotification(f.unread.id); advanceUntilIdle()
        assertEquals(Destination.NOTIFICATION_OPEN, m.state.value.route.destination); assertEquals(502, m.state.value.notification.failure?.status); assertEquals(0, f.base.ackCalls.get())
    }
    @Test fun savedReadsAreLimitedToTheVerifiedOwnersSpotTabAndNeverEnterThePublicGallery() = runTest {
        val f = TravelerFigmaFixture(); val m = model(f); advanceUntilIdle()
        for (username in listOf(f.profile.username, "arif_simulasi")) {
            val readsBefore = f.reads.count { it.startsWith("saved-spots:") }
            m.open(TravelerRoute(Destination.PUBLIC_PROFILE, username)); advanceUntilIdle()
            m.publicProfileTab("private"); m.publicProfileTab("saved"); advanceUntilIdle()
            assertEquals("", m.state.value.route.extra)
            assertEquals(username, m.state.value.profilePlans.value?.items?.single()?.ownerUsername)
            m.publicProfileTab("spots"); advanceUntilIdle()
            val owner = username == f.profile.username
            if (owner) assertNull(m.state.value.profileSpots.value)
            else assertEquals(f.spot.id, m.state.value.profileSpots.value?.items?.single()?.id)
            assertEquals(owner, m.state.value.viewingOwnSpots)
            assertEquals(readsBefore + (if (owner) 1 else 0), f.reads.count { it.startsWith("saved-spots:") })
            if (owner) assertEquals(f.spot.id, m.state.value.savedSpots.value?.spots?.single()?.id)
            assertTrue(f.reads.none { it == "private-plans" })
            m.publicProfileTab("")
            assertFalse(m.state.value.viewingOwnSpots)
        }
    }
    @Test fun myPublicationsReadsOnlyThePublicGalleryAndReturnsToTheList() = runTest {
        val f = TravelerFigmaFixture()
        val m = model(f)
        advanceUntilIdle()
        m.open(TravelerRoute(Destination.PROFILE))
        advanceUntilIdle()
        val countReads = f.reads.count { it.startsWith("saved-spots:") }
        assertEquals(1, countReads) // The owner's dashboard requested its saved Spot count.
        val username = f.profile.username
        val list = TravelerRoute(Destination.PUBLIC_PROFILE, username, "my-publications")
        m.open(list)
        advanceUntilIdle()
        assertEquals(list, m.state.value.route)
        assertEquals(username, m.state.value.profilePlans.value?.items?.single()?.ownerUsername)
        assertNull(m.state.value.publicProgress.value)
        assertEquals(1, f.reads.count { it == "public-plans:$username" })
        assertEquals(countReads, f.reads.count { it.startsWith("saved-spots:") })
        m.open(TravelerRoute(Destination.PUBLIC_PROFILE, username))
        advanceUntilIdle()
        assertNotNull(m.state.value.publicProgress.value)
        val savedReads = f.reads.count { it.startsWith("saved-spots:") }
        assertEquals(countReads + 1, savedReads)
        m.back()
        advanceUntilIdle()
        assertEquals(list, m.state.value.route)
        assertNull(m.state.value.publicProgress.value)
        assertEquals(savedReads, f.reads.count { it.startsWith("saved-spots:") })
        assertTrue(f.reads.none { it == "private-plans" || it.startsWith("public-spots:") })
    }

    @Test fun switchingDuringIdentityLoadingUsesOnlyOnePublicRead() = runTest {
        val f = TravelerFigmaFixture(); val m = model(f); advanceUntilIdle()
        val gate = CompletableDeferred<Unit>(); val requests = AtomicInteger()
        f.beforePublicProfile = { if (requests.incrementAndGet() == 1) withContext(NonCancellable) { gate.await() } }
        ownProfile(m, f); runCurrent(); assertTrue(m.state.value.publicProfile.loading)
        m.publicProfileTab("spots"); runCurrent(); gate.complete(Unit); advanceUntilIdle()
        assertEquals("spots", m.state.value.route.extra)
        assertEquals(1, requests.get())
        assertFalse(m.state.value.publicProfile.loading)
        assertNotNull(m.state.value.savedSpots.value)
        assertNull(m.state.value.profileSpots.value)
    }
    @Test fun aProgressReadAndRapidTabChangesRemainBoundToTheLatestSelection() = runTest {
        val f = TravelerFigmaFixture(); val m = model(f); advanceUntilIdle()
        val gate = CompletableDeferred<Unit>(); val calls = AtomicInteger()
        f.beforePublicProgress = { if (calls.incrementAndGet() == 1) withContext(NonCancellable) { gate.await() } }
        ownProfile(m, f); runCurrent(); m.publicProfileTab("spots"); runCurrent(); m.publicProfileTab(""); runCurrent()
        gate.complete(Unit); advanceUntilIdle()
        assertEquals("", m.state.value.route.extra); assertFalse(m.state.value.publicProgress.loading); assertNotNull(m.state.value.publicProgress.value); assertNotNull(m.state.value.profilePlans.value); assertEquals(1, calls.get())
    }
    @Test fun anUnavailableAccountProfileDoesNotBlockPublicProfileContentOrGrantOwnerControls() = runTest {
        val f = TravelerFigmaFixture(); val m = model(f); advanceUntilIdle(); f.profileResult = CatalogResult.NetworkError
        ownProfile(m, f); advanceUntilIdle()
        assertNotNull(m.state.value.profilePlans.value)
        m.open(m.state.value.route.copy(extra = "badge-gallery")); advanceUntilIdle()
        assertEquals(3, m.state.value.publicBadges.value?.items?.size)
    }
    @Test fun anEmptyScopedSpotListNeverFallsBackToAnotherLocation() = runTest {
        val f = TravelerFigmaFixture(); val m = model(f); advanceUntilIdle()
        m.open(TravelerRoute(Destination.CATALOG, "empty-location", CatalogKind.SPOT.name)); advanceUntilIdle()
        assertEquals("empty-location", m.state.value.route.id); assertEquals(0, m.state.value.catalog.value?.items?.size)
        assertTrue(f.reads.contains("browse:SPOT:empty-location:1")); m.query("Borobudur"); advanceUntilIdle()
        assertTrue(f.reads.contains("search:Borobudur:empty-location:1")); m.spotScope(false); advanceUntilIdle()
        assertEquals("", m.state.value.route.id); assertEquals("empty-location", m.state.value.route.locationContextId)
        assertTrue(f.reads.contains("search:Borobudur:null:1")); m.spotScope(true); advanceUntilIdle(); assertEquals("empty-location", m.state.value.route.id)
    }
    @Test fun togglingSpotScopeWhileTheLocationIsLoadingRestartsTheContextRead() = runTest {
        val f = TravelerFigmaFixture(); val m = model(f); advanceUntilIdle()
        val gate = CompletableDeferred<Unit>(); val calls = AtomicInteger()
        f.beforeLocation = { if (calls.incrementAndGet() == 1) withContext(NonCancellable) { gate.await() } }
        m.open(TravelerRoute(Destination.CATALOG, f.location.id, CatalogKind.SPOT.name)); runCurrent(); m.spotScope(false); runCurrent()
        gate.complete(Unit); advanceUntilIdle(); assertFalse(m.state.value.spotScopeLocation.loading); assertEquals(f.location.id, m.state.value.spotScopeLocation.value?.id)
    }
    @Test fun relatedSpotReadsCarryTheSpotIdentifierInsteadOfItsGeographicLocation() = runTest {
        val f = TravelerFigmaFixture(); val m = model(f); advanceUntilIdle(); spot(m, f); advanceUntilIdle()
        assertEquals(f.spot.id, m.state.value.spotContent.id); assertTrue(f.reads.contains("quests:${f.spot.id}")); assertTrue(f.reads.contains("articles:${f.spot.id}"))
        assertEquals(f.spot.id, f.tripQueries.last().spotId); assertNull(f.tripQueries.last().locationId)
    }
    @Test fun closingACommentSheetPreservesItsDraftAndReplyWithoutPersistingEitherInNavigation() = runTest {
        val f = TravelerFigmaFixture(); val m = model(f); advanceUntilIdle(); spot(m, f); advanceUntilIdle()
        m.openSpotComments(); advanceUntilIdle(); m.spotCommentDraft("Draft simulasi pribadi"); m.replyToSpotComment(f.comment)
        assertEquals("", m.state.value.spotContent.comments.draft)
        m.spotCommentDraft("Draf balasan")
        val second = f.comment.copy(id = "another")
        m.replyToSpotComment(second)
        assertEquals("", m.state.value.spotContent.comments.draft)
        m.spotCommentDraft("Untuk komentar kedua")
        m.replyToSpotComment(f.comment)
        m.closeSpotComments(); assertFalse(m.state.value.spotContent.comments.open); m.openSpotComments(); advanceUntilIdle()
        assertEquals("Draf balasan", m.state.value.spotContent.comments.draft)
        assertEquals(f.comment.id, m.state.value.spotContent.comments.replyTo?.id)
        m.replyToSpotComment(null)
        assertEquals("Draft simulasi pribadi", m.state.value.spotContent.comments.draft)
        assertFalse(m.savedStack().contains("Draft simulasi pribadi")); assertEquals(0, f.commentCreates.get())
        m.replyToSpotComment(second)
        assertEquals("Untuk komentar kedua", m.state.value.spotContent.comments.draft)
        m.sendSpotComment(); advanceUntilIdle()
        assertEquals("Draft simulasi pribadi", m.state.value.spotContent.comments.draft)
        m.replyToSpotComment(second)
        assertEquals("", m.state.value.spotContent.comments.draft)
        m.replyToSpotComment(f.comment)
        assertEquals("Draf balasan", m.state.value.spotContent.comments.draft)
    }
    @Test fun commentSubmissionIsNotDuplicatedAndUsesTheConfirmedServerTotal() = runTest {
        val f = TravelerFigmaFixture(); val m = model(f); advanceUntilIdle(); spot(m, f); advanceUntilIdle(); m.openSpotComments(); advanceUntilIdle()
        val gate = CompletableDeferred<Unit>(); f.beforeCreateComment = { gate.await() }
        m.spotCommentDraft("Komentar simulasi"); m.sendSpotComment(); m.sendSpotComment(); runCurrent(); assertEquals(1, f.commentCreates.get())
        m.back(); m.closeSpotComments(); m.replyToSpotComment(f.comment); m.spotCommentDraft("Jangan ubah")
        assertTrue(m.state.value.spotContent.comments.open)
        assertNull(m.state.value.spotContent.comments.replyTo)
        assertEquals("Komentar simulasi", m.state.value.spotContent.comments.draft)
        gate.complete(Unit); advanceUntilIdle(); assertEquals("", m.state.value.spotContent.comments.draft); assertEquals(1201L, m.state.value.detail.value?.commentCount)
    }
    @Test fun unknownCommentOutcomesRetainTheDraftAndBlockReplayingTheSameIntent() = runTest {
        for (throwException in listOf(false, true)) {
            val f = TravelerFigmaFixture(); val m = model(f); advanceUntilIdle(); spot(m, f); advanceUntilIdle(); m.openSpotComments(); advanceUntilIdle()
            f.commentResult = CatalogResult.NetworkError; f.commentThrows = throwException
            m.spotCommentDraft("Pengiriman simulasi tidak pasti"); m.sendSpotComment(); advanceUntilIdle(); m.sendSpotComment(); advanceUntilIdle()
            assertEquals(1, f.commentCreates.get()); assertEquals("Pengiriman simulasi tidak pasti", m.state.value.spotContent.comments.draft)
        }
    }
    @Test fun commentReportConsentKeepsTheReportOpenWithoutReportingOrReplaying() = runTest {
        val f = TravelerFigmaFixture()
        val m = model(f)
        advanceUntilIdle()
        spot(m, f)
        advanceUntilIdle()
        m.openSpotComments()
        advanceUntilIdle()
        m.openCommentReport(f.comment)
        m.editCommentReport(details = "Contoh laporan")
        f.reportComment = { _, _, _, _ -> CatalogResult.HttpError(409, code = "LEGAL_CONSENT_REQUIRED") }
        m.submitCommentReport()
        advanceUntilIdle()
        assertEquals(Destination.LEGAL, m.state.value.route.destination)
        m.back()
        advanceUntilIdle()
        val discussion = m.state.value.spotContent.comments
        val report = assertNotNull(discussion.report)
        assertEquals("Contoh laporan", report.details)
        assertNull(report.failure)
        assertFalse(report.sent)
        assertTrue(discussion.reportedIds.isEmpty())
        assertEquals(1, f.commentReports.get())
    }
    @Test fun aReplyLikeUpdatesTheLoadedReplyThreadFromTheServerResponse() = runTest {
        val f = TravelerFigmaFixture(); val m = model(f); advanceUntilIdle(); spot(m, f); advanceUntilIdle(); m.openSpotComments(); advanceUntilIdle()
        m.spotCommentReplies(f.comment.id); advanceUntilIdle(); m.likeSpotComment(f.reply); advanceUntilIdle()
        val confirmed = m.state.value.spotContent.comments.replyPages[f.comment.id]?.value?.items?.single()
        assertEquals(true, confirmed?.liked); assertEquals(4, confirmed?.likeCount)
    }
    @Test fun changingNotificationsCannotPublishSavedSpotsOrOverwriteAnExistingChoice() = runTest {
        val f = TravelerFigmaFixture()
        val m = model(f)
        advanceUntilIdle()
        f.preferences = TravelerSettings(true, false, true, true, true)
        m.open(TravelerRoute(Destination.PROFILE_PREFERENCES))
        advanceUntilIdle()
        m.saveProfilePreferences(f.preferences.copy(tripUpdates = false))
        advanceUntilIdle()
        assertEquals(TravelerSettings(false, null, null, null), f.savedPreferenceInput)
        assertEquals(true, m.state.value.preferences.value?.showSavedSpots)
        m.dismissProfileResult()
        m.saveProfilePreferences(f.preferences.copy(showSavedSpots = false))
        advanceUntilIdle()
        assertEquals(TravelerSettings(null, null, null, null, false), f.savedPreferenceInput)
        assertEquals(false, m.state.value.preferences.value?.showSavedSpots)
    }

    @Test fun profileWritesKeepTheConfirmedIdentityAndNeverInventMissingPreferences() = runTest {
        val f = TravelerFigmaFixture(); val m = model(f); advanceUntilIdle(); m.open(TravelerRoute(Destination.PROFILE_EDIT)); advanceUntilIdle()
        m.saveProfile(f.profile.copy(username = "traveler_baru")); advanceUntilIdle()
        assertEquals(1, f.profileWrites.get()); assertEquals("traveler_baru", m.state.value.profile.value?.username)
        f.preferences = TravelerSettings(null, false, true, null); m.open(TravelerRoute(Destination.PROFILE_PREFERENCES)); advanceUntilIdle()
        m.saveProfilePreferences(TravelerSettings(true, true, false, true, true)); advanceUntilIdle()
        assertEquals(TravelerSettings(null, true, false, null), f.savedPreferenceInput)
        m.open(TravelerRoute(Destination.PROFILE_INTERESTS)); advanceUntilIdle(); m.saveProfileInterests(setOf("interest-1", "interest-2")); advanceUntilIdle()
        assertEquals(0, f.interestWrites.get()); m.saveProfileInterests(setOf("interest-1", "interest-2", "unknown")); advanceUntilIdle(); assertEquals(0, f.interestWrites.get())
    }
    @Test fun profileProgressUsesAuthoritativeLevelBoundsAndRejectsUnknownOrOverflowingValues() {
        assertEquals(250L to 1000L, profileXpProgress(1250, 1000, 750))
        assertNull(profileXpProgress(1250, null, 750)); assertNull(profileXpProgress(1250, 1000, null))
        assertNull(profileXpProgress(100, 101, 1)); assertNull(profileXpProgress(Long.MAX_VALUE, 0, 1))
    }
    @Test fun notificationTimeUsesTheDeviceZoneAndLocalizedMonthAcrossMidnight() {
        val previous = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Jakarta"))
            val months = listOf("Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des")
            assertEquals("8 Nov 2026 · 01.10", Instant.parse("2026-11-07T18:10:00Z").travelerTimestamp(months))
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
            assertEquals("7 Nov 2026 · 18.10", Instant.parse("2026-11-07T18:10:00Z").travelerTimestamp(months))
        } finally { TimeZone.setDefault(previous) }
    }
}
