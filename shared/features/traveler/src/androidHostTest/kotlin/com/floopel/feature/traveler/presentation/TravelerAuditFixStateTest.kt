package com.floopel.feature.traveler.presentation

import androidx.lifecycle.ViewModelStore
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.presentation.home.homeQuests
import com.floopel.feature.traveler.TravelerMapLocationStatus
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.quest.rewardNeedsSync
import com.floopel.feature.traveler.domain.repository.*
import com.floopel.feature.traveler.testing.TravelerFixture
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class TravelerAuditFixStateTest {
    @Test fun expiredSessionDropsPrivateReadersAndRequiresAnExplicitFreshLogin() = runTest {
        val f = TravelerFixture()
        val m = model(runtime(f))
        advanceUntilIdle()
        m.tab(Destination.PROFILE)
        advanceUntilIdle()
        f.identityState.value = TravelerIdentityView(generation = 2, failure = IdentityFailure(401, "UNAUTHORIZED", null))
        advanceUntilIdle()
        assertEquals(listOf(TravelerRoute(Destination.LOGIN)), m.state.value.stack)
        assertNull(m.state.value.profile.value)
        assertEquals(SessionExpiry.GENERAL, m.state.value.sessionExpiry)
        m.back()
        advanceUntilIdle()
        assertNull(m.state.value.sessionExpiry)
        assertFalse(m.state.value.identity.signedIn)
        assertFalse(m.state.value.canGoBack)
        m.back()
        assertEquals(listOf(TravelerRoute(Destination.LOGIN)), m.state.value.stack)
        assertFalse(m.state.value.canGoBack)
        assertNull(m.state.value.profile.value)
    }

    @Test fun aNormalLogoutDoesNotTriggerTheSessionExpiryMessage() = runTest {
        val f = TravelerFixture()
        val m = model(runtime(f))
        advanceUntilIdle()
        f.identityState.value = TravelerIdentityView(generation = 2)
        advanceUntilIdle()
        assertEquals(Destination.LOGIN, m.state.value.route.destination)
        assertNull(m.state.value.sessionExpiry)
    }

    @Test fun anAbsentApplicationRequiresAVisitorProjectionForThisTrip() {
        val offer = TravelerFixture().openTrip
        val reader = TravelerState(stack = listOf(TravelerRoute(Destination.APPLY, offer.id)),
            identity = TravelerIdentityView(signedIn = true), openTrip = ReadState(offer), applicationStatusTripId = offer.id)
        assertEquals(offer, reader.applicationStatusTrip)
        assertNull(reader.copy(openTrip = ReadState(offer, loading = true)).applicationStatusTrip)
        assertNull(reader.copy(openTrip = ReadState(offer, failure = ReadFailure(403))).applicationStatusTrip)
        assertNull(reader.copy(identity = TravelerIdentityView()).applicationStatusTrip)
        val blocked = offer.copy(canApply = false, applyUnavailableReason = "registration_closed")
        assertEquals(blocked, reader.copy(openTrip = ReadState(blocked)).applicationStatusTrip)
        listOf(offer.copy(id = "different"), offer.copy(viewer = OpenTripViewer.ORGANIZER),
            blocked.copy(applicationId = "existing"), blocked.copy(applicationStatus = TripApplicationStatus.PENDING),
            blocked.copy(applyUnavailableReason = "pending_application"), blocked.copy(applyUnavailableReason = null))
            .forEach { assertNull(reader.copy(openTrip = ReadState(it)).applicationStatusTrip) }
    }

    @Test fun ongoingHomeTripPrefersItsBannerAndOnlyUsesItsOwnPublicPreview() {
        val fixture = TravelerFixture()
        val caps = TripMemberCapabilities(TripVisibility.PUBLIC, null, null, 5, 5, false, null, false,
            schedule = OpenTripSchedule.ONGOING)
        val trip = TravelerTrip("trip", "plan", "Jakarta", "2026-12-31", "2026-12-31", "Asia/Jakarta",
            TripStatus.ACTIVE, TripCallerRole.PARTICIPANT, 1, capabilities = caps)
        val stop = OpenTripStop(fixture.spot.copy(coverUrl = "preview"), LocationReference("1", "City", "city", "city"), 1, 1)
        val detail = fixture.openTrip.copy(id = trip.id, banner = null, previewSpot = stop)
        val home = HomeState(ongoingDetails = ReadState(detail), weekend = ReadState(OpenTripPage(listOf(detail), null)))
        assertEquals(trip, listOf(trip).ongoingTrip())
        assertEquals("preview", home.ongoingPhoto(trip))
        assertEquals("banner", home.ongoingPhoto(trip.copy(bannerPhoto = CatalogPhoto("banner", ""))))
        assertNull(home.ongoingPhoto(trip.copy(id = "different")))
        assertNull(home.ongoingPhoto(trip.copy(capabilities = caps.copy(visibility = TripVisibility.PRIVATE))))
        assertNull(home.copy(ongoingDetails = ReadState(detail.copy(previewSpot = null))).ongoingPhoto(trip))
        assertNull(home.copy(ongoingDetails = ReadState(detail, failure = ReadFailure(403))).ongoingPhoto(trip))
        assertNull(home.copy(ongoingDetails = ReadState(failure = ReadFailure(404))).ongoingPhoto(trip))
    }

    @Test fun homeRefreshRevalidatesOnlyThePublicOngoingTripWithoutABanner() = runTest {
        val f = TravelerFixture()
        val caps = TripMemberCapabilities(TripVisibility.PUBLIC, null, null, 5, 5, false, null, false,
            schedule = OpenTripSchedule.ONGOING)
        f.trip = f.trip.copy(capabilities = caps, status = TripStatus.ACTIVE, bannerPhoto = null)
        val reads = mutableListOf<String>()
        var photo: String? = "old"
        val api = object : TravelerTripRepository by f.runtime.trips {
            override suspend fun mine() = CatalogResult.Ready(listOf(f.trip))
            override suspend fun openTrip(id: String): CatalogResult<OpenTrip> {
                reads += id
                val stop = photo?.let { OpenTripStop(f.spot.copy(coverUrl = it), LocationReference("1", "City", "city", "city"), 1, 1) }
                return CatalogResult.Ready(f.openTrip.copy(id = id, banner = null, previewSpot = stop))
            }
        }
        val m = model(runtime(f, trips = api))
        advanceUntilIdle()
        assertEquals("old", m.state.value.home.ongoingPhoto(f.trip))
        photo = "new"
        m.refreshContent()
        assertEquals("new", m.state.value.home.ongoingPhoto(f.trip))
        photo = null
        m.refreshContent()
        assertNull(m.state.value.home.ongoingPhoto(f.trip))
        f.trip = f.trip.copy(bannerPhoto = CatalogPhoto("banner", ""))
        m.refreshContent()
        assertEquals("banner", m.state.value.home.ongoingPhoto(f.trip))
        f.trip = f.trip.copy(bannerPhoto = null, capabilities = caps.copy(visibility = TripVisibility.PRIVATE))
        m.refreshContent()
        assertNull(m.state.value.home.ongoingPhoto(f.trip))
        assertEquals(List(3) { f.trip.id }, reads)
    }

    @Test fun theOpenTripReceiptIsBoundToANewlyCreatedActivePublicTripAndItsOrganizer() {
        val caps = TripMemberCapabilities(TripVisibility.PUBLIC, null, null, 5, 5, false, null, false)
        val trip = TravelerTrip("trip", "plan", "Jogja", "2027-01-23", "2027-01-23", "Asia/Jakarta",
            TripStatus.ACTIVE, TripCallerRole.ORGANIZER, 0, capabilities = caps)
        val reader = TravelerState(stack = listOf(TravelerRoute(Destination.TRIP, trip.id)), createdOpenTripId = trip.id,
            identity = TravelerIdentityView(signedIn = true), trip = ReadState(trip))
        assertTrue(reader.showOpenTripReceipt)
        assertFalse(reader.copy(identity = TravelerIdentityView()).showOpenTripReceipt)
        assertFalse(reader.copy(mediaPartial = true).showOpenTripReceipt)
        assertFalse(reader.copy(createdOpenTripId = null).showOpenTripReceipt)
        assertFalse(reader.copy(trip = ReadState(trip, failure = ReadFailure(403))).showOpenTripReceipt)
        listOf(trip.copy(id = "other"), trip.copy(status = TripStatus.CANCELLED), trip.copy(role = TripCallerRole.INVITEE),
            trip.copy(capabilities = null), trip.copy(capabilities = caps.copy(visibility = TripVisibility.PRIVATE)))
            .forEach { assertFalse(reader.copy(trip = ReadState(it)).showOpenTripReceipt) }
    }

    @Test fun missingRewardRequiresEvidenceOfTheSameActiveParticipationInPassport() {
        val active = QuestRunning("id", "Jelajah", "active", 0, 1, mapOf("step" to "available"))
        val done = active.copy(status = "completed", completed = 1, steps = mapOf("step" to "completed"))
        val pass = TravelerPassport(0, 1, "Explorer", emptyList(), listOf(active))
        val owner = TravelerIdentityView(signedIn = true, running = done, completed = true, passport = pass)
        val state = TravelerState(stack = listOf(TravelerRoute(Destination.QUEST_PROGRESS, done.id)), identity = owner)
        assertTrue(state.rewardNeedsSync(done))
        assertFalse(state.copy(identity = owner.copy(passport = null)).rewardNeedsSync(done))
        val other = pass.copy(running = listOf(active.copy(id = "other")))
        assertFalse(state.copy(identity = owner.copy(passport = other)).rewardNeedsSync(done))
        val granted = QuestCompletionReward("grant", done.id, "step", true, 10, "none", null)
        assertFalse(state.copy(identity = owner.copy(completionReward = granted)).rewardNeedsSync(done))
    }

    private val dispatcher = StandardTestDispatcher()
    private val owners = mutableListOf<ViewModelStore>()
    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun close() { owners.forEach(ViewModelStore::clear); dispatcher.scheduler.advanceUntilIdle(); Dispatchers.resetMain() }
    private fun runtime(f: TravelerFixture, catalog: TravelerCatalog = f.runtime.catalog, trips: TravelerTripRepository = f.runtime.trips,
        publicContent: TravelerPublicRepository = f.runtime.publicContent, identity: TravelerIdentity = f.runtime.identity,
        registration: TravelerRegistrationRepository = f.runtime.registration, comments: TravelerCommentRepository? = null,
        moderation: TravelerModerationRepository? = null, notifications: TravelerNotificationRepository = f.notifications,
        saves: TravelerSavedSpotRepository = f.runtime.savedSpots): TravelerRuntime = f.runtime.let { r ->
        TravelerRuntime(identity, catalog, r.itineraries, r.distribution, trips, notifications, r.account, r.legal,
            registration, publicContent, saves, r.questGroups, r.newOperationKey, r.startup, comments = comments, moderation = moderation)
    }
    private fun model(runtime: TravelerRuntime, now: () -> Long = { 1000L }) = TravelerViewModel(runtime, worker = dispatcher, now = now)
        .also { owners += ViewModelStore().apply { put("vm", it) } }
    private val area = CatalogEntry("area", "magelang", "Magelang", null, CatalogKind.LOCATION, null)
    private val administrativeArea = DeviceAdministrativeArea("Kota Magelang", "Jawa Tengah", "Indonesia", "ID")

    @Test fun openTripDiscussionFromInboxAndPushRequiresTheVisibleMessageBeforeAcknowledgement() = runTest {
        for (reply in listOf(false, true)) {
            val f = TravelerFixture()
            val message = "00000000-0000-4000-8000-0000000000aa"
            val root = TravelerComment(if (reply) "question" else message, "nara", "Kumpul jam berapa?",
                CommentVisibility.VISIBLE, 0, false, "2026-11-07T02:00:00Z", null, if (reply) 1 else 0, emptyList())
            val answer = root.copy(id = message, username = "dimas", parentId = root.id,
                body = "Jam delapan.", replyCount = 0, isOrganizer = true)
            val row = if (reply) root.copy(replies = listOf(answer)) else root
            val focused = CommentPage(listOf(row), null)
            assertNull(focused.copy(items = listOf(row.copy(status = CommentVisibility.HIDDEN))).focusedMessage(message))
            assertNull(focused.focusedMessage(f.inboxId))
            val notifications = object : TravelerNotificationRepository by f.notifications {
                override suspend fun notification(id: String, locale: String): CatalogResult<TravelerNotification> {
                    val time = kotlin.time.Instant.parse(root.createdAt)
                    return CatalogResult.Ready(TravelerNotification(f.inboxId,
                        if (reply) "trip.comment_replied" else "trip.comment_received", NotificationClass.ACTIVITY,
                        "Diskusi", "", "/open-trips/${f.tripId}/comments/$message", time, time, null))
                }
            }
            var hidden = true
            val comments = object : TravelerCommentRepository {
                override suspend fun page(target: CommentTarget, id: String, cursor: String?, parentId: String?, focusId: String?): CatalogResult<CommentPage> {
                    assertEquals(CommentTarget.OPEN_TRIP, target)
                    assertEquals(f.tripId, id)
                    assertNull(parentId)
                    assertNull(cursor)
                    return when {
                        focusId == null -> CatalogResult.Ready(CommentPage(listOf(root), null))
                        hidden -> CatalogResult.HttpError(404)
                        else -> { assertEquals(message, focusId); CatalogResult.Ready(focused) }
                    }
                }
                override suspend fun total(target: CommentTarget, id: String) = CatalogResult.Ready(2L)
                override suspend fun create(target: CommentTarget, id: String, body: String, parentId: String?) = CatalogResult.InvalidResponse
                override suspend fun like(id: String, liked: Boolean, key: String) = CatalogResult.InvalidResponse
                override suspend fun report(id: String, reason: CommentReportReason, details: String, key: String) = CatalogResult.InvalidResponse
            }
            val m = model(runtime(f, comments = comments, notifications = notifications))
            advanceUntilIdle()
            m.open(TravelerRoute(Destination.NOTIFICATIONS))
            advanceUntilIdle()
            m.previewInboxItem(f.inboxId)
            advanceUntilIdle()
            val route = m.state.value.route
            assertEquals(message, route.discussionMessageId)
            assertFalse(m.state.value.focusedDiscussionReady)
            m.targetVisible(route)
            advanceUntilIdle()
            assertEquals(0, f.ackCalls.get())
            m.dismissDiscussion()
            advanceUntilIdle()
            assertEquals(Destination.NOTIFICATIONS, m.state.value.route.destination)
            hidden = false
            m.openNotification(f.inboxId)
            advanceUntilIdle()
            assertTrue(m.state.value.focusedDiscussionReady)
            assertEquals(0, f.ackCalls.get())
            repeat(2) { m.targetVisible(m.state.value.route) }
            advanceUntilIdle()
            assertEquals(1, f.ackCalls.get())
            assertEquals(f.inboxId, f.lastAcknowledged)
            m.showAllTripComments()
            advanceUntilIdle()
            assertNull(m.state.value.spotContent.comments.focusId)
            m.back()
            advanceUntilIdle()
            assertEquals(Destination.NOTIFICATIONS, m.state.value.route.destination)
        }
    }

    @Test fun homeAndProfileUseTheCatalogOnlyWithPermissionAndClearTheAreaAfterRevocation() = runTest {
        val f = TravelerFixture(); var requests = 0; val points = mutableListOf<GeoPoint>()
        val catalog = object : TravelerCatalog by f.catalog {
            override suspend fun deviceAdministrativeArea(point: GeoPoint, locale: String): CatalogResult<DeviceAdministrativeArea?> { points += point; return CatalogResult.Ready(administrativeArea) }
        }
        val m = model(runtime(f, catalog)); advanceUntilIdle()
        var permission = TravelerMapLocationStatus.PERMISSION_REQUIRED
        val status = { permission }
        val source: suspend () -> GeoPoint? = {
            requests++
            permission = TravelerMapLocationStatus.READY
            GeoPoint(-7.4, 110.2)
        }
        m.locateDeviceArea(source, status); advanceUntilIdle()
        assertEquals(0, requests); assertTrue(points.isEmpty())
        m.locateDeviceArea(source, status, requested = true); advanceUntilIdle()
        assertEquals(1, requests); assertEquals(listOf(GeoPoint(-7.4, 110.2)), points)
        assertEquals(administrativeArea, m.state.value.deviceLocation.location.value)
        m.tab(Destination.PROFILE); advanceUntilIdle()
        m.locateDeviceArea(source, status); advanceUntilIdle()
        assertEquals(2, requests)
        assertEquals("Kota Magelang, Jawa Tengah", m.state.value.deviceLocation.label)
        permission = TravelerMapLocationStatus.PERMISSION_REQUIRED
        m.locateDeviceArea(source, status); advanceUntilIdle()
        assertEquals(2, requests); assertNull(m.state.value.deviceLocation.label)
    }
    @Test fun stoppedHomeRejectsEvenANonCooperatingLateLocationResponse() = runTest {
        val f = TravelerFixture(); val gate = CompletableDeferred<Unit>()
        val m = model(runtime(f)); advanceUntilIdle()
        m.locateDeviceArea({ withContext(NonCancellable) { gate.await() }; GeoPoint(1.0, 2.0) }, { TravelerMapLocationStatus.READY })
        runCurrent(); assertTrue(m.state.value.deviceLocation.locating)
        m.background(); gate.complete(Unit); advanceUntilIdle()
        assertFalse(m.state.value.deviceLocation.locating); assertNull(m.state.value.deviceLocation.location.value)
        assertNull(m.state.value.deviceLocation.location.failure)
    }
    @Test fun homeAdministrativeAreaFailureKeepsRetryAfterAndDoesNotRequestGpsAgainBeforeTheDeadline() = runTest {
        val f = TravelerFixture(); var requests = 0
        val catalog = object : TravelerCatalog by f.catalog {
            override suspend fun deviceAdministrativeArea(point: GeoPoint, locale: String): CatalogResult<DeviceAdministrativeArea?> = CatalogResult.HttpError(429, 30)
        }
        val m = model(runtime(f, catalog)); advanceUntilIdle()
        val source: suspend () -> GeoPoint? = { requests++; GeoPoint(1.0, 2.0) }
        m.locateDeviceArea(source, { TravelerMapLocationStatus.READY }); advanceUntilIdle()
        m.tab(Destination.PROFILE); advanceUntilIdle()
        m.locateDeviceArea(source, { TravelerMapLocationStatus.READY }); advanceUntilIdle()
        assertEquals(1, requests); assertEquals(31_000L, m.state.value.deviceLocation.location.failure?.retryAtMillis)
    }
    @Test fun aNewProfileLookupSupersedesAHomeLookupThatHasNotFinished() = runTest {
        val f = TravelerFixture()
        val releaseHome = CompletableDeferred<Unit>()
        val homePoint = GeoPoint(-6.1, 106.5)
        val profilePoint = GeoPoint(-7.4, 110.2)
        val catalog = object : TravelerCatalog by f.catalog {
            override suspend fun deviceAdministrativeArea(point: GeoPoint, locale: String): CatalogResult<DeviceAdministrativeArea?> {
                if (point == homePoint) {
                    withContext(NonCancellable) { releaseHome.await() }
                    return CatalogResult.Ready(DeviceAdministrativeArea(null, "Banten", "Indonesia", "ID"))
                }
                assertEquals(profilePoint, point)
                return CatalogResult.Ready(administrativeArea)
            }
        }
        val m = model(runtime(f, catalog)); advanceUntilIdle()
        val status = { TravelerMapLocationStatus.READY }
        m.locateDeviceArea({ homePoint }, status)
        runCurrent()
        assertTrue(m.state.value.deviceLocation.locating)
        m.tab(Destination.PROFILE)
        m.locateDeviceArea({ profilePoint }, status)
        runCurrent()
        assertEquals(administrativeArea, m.state.value.deviceLocation.location.value)
        releaseHome.complete(Unit); advanceUntilIdle()
        assertEquals(administrativeArea, m.state.value.deviceLocation.location.value)
        m.open(TravelerRoute(Destination.PROFILE_EDIT))
        m.locateDeviceArea({ error("Profile editor must not request a device fix") }, status)
        advanceUntilIdle()
        assertEquals(administrativeArea, m.state.value.deviceLocation.location.value)
    }
    @Test fun marketFiltersAreDraftsUntilApplyAndClearResetsEveryCriterion() = runTest {
        val f = TravelerFixture()
        val queries = mutableListOf<OpenTripQuery>()
        val trips = object : TravelerTripRepository by f.trips {
            override suspend fun openTrips(query: OpenTripQuery): CatalogResult<OpenTripPage> {
                queries += query
                return CatalogResult.Ready(OpenTripPage(emptyList(), null))
            }
        }
        val m = model(runtime(f, trips = trips)); advanceUntilIdle()
        m.tab(Destination.OPEN_TRIPS); advanceUntilIdle()
        queries.clear()
        m.openMarketFilters()
        m.selectDiscoveryLocation(area)
        m.selectDiscoveryDates("2027-01-16", "2027-01-17")
        m.marketQuery("  Keraton  "); advanceUntilIdle()
        assertTrue(queries.isEmpty())
        m.applyMarketFilters(); advanceUntilIdle()
        assertEquals("Keraton", queries.single().query)
        assertEquals(area.id, queries.single().locationId)
        assertEquals("2027-01-17", queries.single().toDate)
        m.openMarketFilters()
        m.selectDiscoveryLocation(null)
        m.marketQuery("ignored")
        m.back(); advanceUntilIdle()
        assertNull(m.state.value.marketDraft)
        assertEquals(area.id, m.state.value.discoveryFilter.locationId)
        assertEquals("Keraton", m.state.value.query)
        assertEquals(1, queries.size)
        m.openMarketFilters(); m.applyMarketFilters(clear = true); advanceUntilIdle()
        assertEquals(2, queries.size)
        assertEquals("", queries.last().query)
        assertNull(queries.last().locationId)
        assertNull(queries.last().fromDate)
        assertNull(queries.last().toDate)
    }
    @Test fun locationAndDateFiltersReachPaginationAndRemainIndependentBetweenDiscoveryTabs() = runTest {
        val f = TravelerFixture(); val queries = mutableListOf<OpenTripQuery>(); val publicLocations = mutableListOf<String?>()
        val trips = object : TravelerTripRepository by f.trips {
            override suspend fun openTrips(query: OpenTripQuery): CatalogResult<OpenTripPage> {
                queries += query; return CatalogResult.Ready(OpenTripPage(listOf(f.openTrip), if (query.cursor == null) "next" else null))
            }
        }
        val public = object : TravelerPublicRepository by f.runtime.publicContent {
            override suspend fun searchItineraries(query: String, locationId: String?, page: Int, filter: FeedFilter): CatalogResult<PublicFeedPage> {
                publicLocations += locationId; return CatalogResult.Ready(PublicFeedPage(emptyList()))
            }
        }
        val m = model(runtime(f, trips = trips, publicContent = public)); advanceUntilIdle()
        m.tab(Destination.OPEN_TRIPS); advanceUntilIdle(); m.selectDiscoveryLocation(area); advanceUntilIdle()
        m.selectDiscoveryDates("2026-12-01", "2026-12-03"); advanceUntilIdle(); m.more(); advanceUntilIdle()
        assertEquals("next", queries.last().cursor)
        assertTrue(queries.takeLast(2).all { it.locationId == area.id && it.fromDate == "2026-12-01" && it.toDate == "2026-12-03" })
        m.tab(Destination.COMMUNITY); advanceUntilIdle(); assertNull(publicLocations.last())
        m.selectDiscoveryLocation(area.copy(id = "other")); advanceUntilIdle(); assertEquals("other", publicLocations.last())
        m.tab(Destination.OPEN_TRIPS); advanceUntilIdle(); assertEquals(area.id, queries.last().locationId)
        m.selectDiscoveryDates("2026-12-05", "2026-12-01"); advanceUntilIdle(); assertEquals("2026-12-01", m.state.value.discoveryFilter.fromDate)
    }
    @Test fun resumeReadsOnceAndExplicitRefreshRechecksTheSameParticipation() = runTest {
        val f = TravelerFixture()
        val reads = mutableListOf<String>()
        val identity = object : TravelerIdentity by f.identity {
            override suspend fun continueQuest(id: String) {
                reads += id
                val result = if (id == "wrong") "different" else id
                f.identityState.value = f.identityState.value.copy(
                    running = QuestRunning(result, "Jejak kota", "active", 1, 2, emptyMap()))
            }
        }
        val m = model(runtime(f, identity = identity))
        advanceUntilIdle()
        m.open(TravelerRoute(Destination.QUESTS))
        advanceUntilIdle()
        m.continueQuest("wrong")
        advanceUntilIdle()
        assertEquals(Destination.QUESTS, m.state.value.route.destination)
        m.continueQuest("mine")
        advanceUntilIdle()
        assertEquals(TravelerRoute(Destination.QUEST_PROGRESS, "mine"), m.state.value.route)
        assertEquals(listOf("wrong", "mine"), reads)
        m.refresh()
        advanceUntilIdle()
        assertEquals(listOf("wrong", "mine", "mine"), reads)
    }

    @Test fun checkInReloadsFromPageOneAndIgnoresALateResponseAfterChangingTabs() = runTest {
        val f = TravelerFixture()
        val calls = mutableListOf<Pair<Boolean, Int>>()
        val waiting = CompletableDeferred<Unit>()
        var delayed = false
        val identity = object : TravelerIdentity by f.identity {
            override suspend fun questCatalog(filter: QuestDiscoveryFilter, page: Int): CatalogResult<QuestCatalogPage> {
                calls += filter.checkInOnly to page
                val hasGps = filter.checkInOnly
                if (hasGps && delayed) withContext(NonCancellable) { waiting.await() }
                val id = if (hasGps) "visit-$page" else "question"
                val card = QuestCard(id, id, id, 10, null, 1, emptyList(), "personal")
                val item = QuestCatalogItem(card, "active", "available", false, hasGps = hasGps)
                return CatalogResult.Ready(QuestCatalogPage(listOf(item), page, if (hasGps) 2 else 1, if (hasGps) 2 else 1))
            }
        }
        val m = model(runtime(f, identity = identity))
        advanceUntilIdle()
        m.open(TravelerRoute(Destination.QUESTS))
        advanceUntilIdle()
        fun ids() = m.state.value.quests.value?.items?.map { it.id }
        assertEquals(listOf("question"), ids())
        m.questMode(null, checkInOnly = true)
        advanceUntilIdle()
        assertEquals(listOf("visit-1"), ids())
        m.more()
        advanceUntilIdle()
        m.more()
        advanceUntilIdle()
        assertEquals(listOf("visit-1", "visit-2"), ids())
        assertEquals(2, m.state.value.quests.value?.total)
        assertEquals(listOf(false to 1, true to 1, true to 2), calls)
        m.questMode(null)
        advanceUntilIdle()
        delayed = true
        m.questMode(null, checkInOnly = true)
        runCurrent()
        assertTrue(m.state.value.quests.loading)
        assertNull(ids())
        m.questMode(null)
        advanceUntilIdle()
        assertEquals(listOf("question"), ids())
        waiting.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("question"), ids())
        assertFalse(m.state.value.questBrowse.filter.checkInOnly)
        assertEquals(listOf(false to 1, true to 1, false to 1), calls.takeLast(3))
    }

    @Test fun homeUsesAllOwnedActiveParticipationsAndNeverQueriesTheUntakenCatalog() = runTest {
        val f = TravelerFixture()
        var reads = 0
        val identity = object : TravelerIdentity by f.identity {
            override suspend fun questCatalog(filter: QuestDiscoveryFilter, page: Int): CatalogResult<QuestCatalogPage> {
                reads++
                return CatalogResult.Ready(QuestCatalogPage(emptyList(), page, 1))
            }
        }
        val active = QuestRunning("participation", "Jelajah", "active", 2, 4, emptyMap())
        val passport = TravelerPassport(50, 1, "Explorer", emptyList(), listOf(
            active.copy(id = "closed", status = "completed"), active, active.copy(id = "next", executionStatus = "suspended")))
        f.identityState.value = f.identityState.value.copy(passport = passport)
        val m = model(runtime(f, identity = identity)); advanceUntilIdle()
        assertEquals(0, reads)
        val entries = m.state.value.identity.homeQuests()
        assertEquals(listOf("participation", "next"), entries.map { it.id })
        assertEquals("suspended", entries.last().executionStatus)
        assertTrue(m.state.value.identity.copy(signedIn = false).homeQuests().isEmpty())
        assertTrue(m.state.value.identity.copy(passport = passport.copy(running = emptyList())).homeQuests().isEmpty())
    }

    @Test fun uncertainSpotWriteRequiresAConfirmedReadBeforeExplicitRetry() = runTest {
        val f = TravelerFixture()
        var lookup: CatalogResult<Boolean> = CatalogResult.Ready(false)
        val writes = mutableListOf<Boolean>()
        val repository = object : TravelerSavedSpotRepository by f.runtime.savedSpots {
            override suspend fun isSaved(spotId: String) = lookup
            override suspend fun setSaved(spotId: String, saved: Boolean): CatalogResult<Boolean> {
                assertEquals(f.spotId, spotId)
                writes += saved
                lookup = CatalogResult.NetworkError
                return CatalogResult.NetworkError
            }
        }
        val m = model(runtime(f, saves = repository))
        advanceUntilIdle()
        m.openEntry(f.spot)
        advanceUntilIdle()
        assertTrue(m.state.value.canToggleSpot)
        m.setSaved()
        advanceUntilIdle()
        assertTrue(m.state.value.unknownOutcome)
        assertFalse(m.state.value.canToggleSpot)
        m.setSaved()
        advanceUntilIdle()
        assertEquals(listOf(true), writes)
        lookup = CatalogResult.Ready(false)
        m.checkSavedStatus()
        advanceUntilIdle()
        assertFalse(m.state.value.unknownOutcome)
        assertNull(m.state.value.writeFailure)
        assertTrue(m.state.value.spotSaveReview?.retry == true)
        assertEquals(listOf(true), writes)
        m.setSaved()
        advanceUntilIdle()
        lookup = CatalogResult.Ready(true)
        m.checkSavedStatus()
        advanceUntilIdle()
        assertEquals(listOf(true, true), writes)
        assertTrue(m.state.value.isSpotSaved.value == true)
        assertNull(m.state.value.spotSaveReview)
        assertFalse(m.state.value.unknownOutcome)
    }

    @Test fun verificationRetainsAddressAndDeadlineOnlyInTheActiveAnonymousFlow() = runTest {
        val f = TravelerFixture()
        f.identityState.value = TravelerIdentityView(generation = 1)
        val identity = object : TravelerIdentity by f.identity {
            override suspend fun verifyEmail(email: String, code: String) {
                f.identityState.value = TravelerIdentityView(generation = 2, busy = true)
                yield()
                f.identityState.value = TravelerIdentityView(generation = 2,
                    failure = IdentityFailure(422, "VALIDATION", null, VerificationIssue.INVALID))
            }
        }
        val registration = object : TravelerRegistrationRepository by f.runtime.registration {
            override suspend fun resend(email: String): RegistrationResult<Int> = RegistrationResult.Ready(60)
        }
        val m = model(runtime(f, identity = identity, registration = registration))
        advanceUntilIdle()
        m.open(TravelerRoute(Destination.VERIFY))
        advanceUntilIdle()
        m.resendVerification("example@example.invalid")
        advanceUntilIdle()
        m.verify("example@example.invalid", "123456")
        advanceUntilIdle()
        assertEquals(VerificationStep.INVALID, m.state.value.verificationStep)
        assertEquals("example@example.invalid", m.state.value.verificationEmail)
        assertEquals(61000L, m.state.value.verificationRetryAt)
        m.back()
        assertEquals(VerificationStep.INPUT, m.state.value.verificationStep)
        assertEquals(Destination.VERIFY, m.state.value.route.destination)
        f.identityState.value = TravelerIdentityView(generation = 3)
        advanceUntilIdle()
        assertEquals("", m.state.value.verificationEmail)
    }

    @Test fun nearbyLookupRequiresConsentAndClearsWhenBackgrounded() = runTest {
        val f = TravelerFixture()
        var reads = 0
        val identity = object : TravelerIdentity by f.identity {
            override suspend fun revealNearby(page: Int): CatalogResult<QuestCatalogPage> {
                reads++
                val card = QuestCard("quest", "secret", "Hidden", null, null, 1, emptyList(), "personal")
                return CatalogResult.Ready(QuestCatalogPage(listOf(QuestCatalogItem(card, "active", "available", false)), 1, 1))
            }
        }
        val m = model(runtime(f, identity = identity))
        advanceUntilIdle()
        m.open(TravelerRoute(Destination.QUESTS))
        advanceUntilIdle()
        m.showNearbyStep(NearbyStep.OPTIONS)
        m.findNearbyQuests()
        m.showNearbyStep(NearbyStep.CONSENT)
        m.back()
        advanceUntilIdle()
        assertEquals(0, reads)
        m.showNearbyStep(NearbyStep.CONSENT)
        m.findNearbyQuests()
        m.findNearbyQuests()
        advanceUntilIdle()
        assertEquals("quest", m.state.value.nearbyQuests?.result?.value?.items?.single()?.id)
        m.findNearbyQuests(next = true)
        m.back()
        assertEquals(Destination.QUESTS, m.state.value.route.destination)
        assertNull(m.state.value.nearbyQuests)
        assertEquals(1, reads)
        m.showNearbyStep(NearbyStep.CONSENT)
        m.findNearbyQuests()
        advanceUntilIdle()
        assertTrue(m.state.value.nearbyQuests?.hasMatches == true)
        m.background()
        advanceUntilIdle()
        assertEquals(2, reads)
        assertNull(m.state.value.nearbyQuests)
    }

    @Test fun failedResendKeepsTheEmailAndWaitsForAnExplicitRetry() = runTest {
        val f = TravelerFixture()
        var calls = 0
        var clock = 1_000L
        val registration = object : TravelerRegistrationRepository by f.runtime.registration {
            override suspend fun resend(email: String): RegistrationResult<Int> {
                calls++
                return if (calls == 2) RegistrationResult.Failed(503) else RegistrationResult.Ready(60)
            }
        }
        val m = model(runtime(f, registration = registration), now = { clock })
        advanceUntilIdle()
        val email = "traveler@example.invalid"
        m.open(TravelerRoute(Destination.VERIFY))
        advanceUntilIdle()
        m.resendVerification(email)
        advanceUntilIdle()
        clock += 60_000
        m.reviewVerificationResend(true)
        m.resendVerification(email)
        advanceUntilIdle()
        assertTrue(m.state.value.verificationResendFailed)
        assertEquals(email, m.state.value.verificationEmail)
        m.resendVerification("other@example.invalid")
        advanceUntilIdle()
        assertEquals(2, calls)
        m.resendVerification(email)
        advanceUntilIdle()
        assertEquals(3, calls)
        assertFalse(m.state.value.verificationResendFailed)
        assertEquals(VerificationStep.INPUT, m.state.value.verificationStep)
        assertEquals(121_000L, m.state.value.verificationRetryAt)
    }

    @Test fun verificationRejectsShortOrNonAsciiCodesAndResendRespectsTheServerCooldown() = runTest {
        val f = TravelerFixture(); val verified = mutableListOf<String>(); var resends = 0; var clock = 1000L
        val identity = object : TravelerIdentity by f.identity { override suspend fun verifyEmail(email: String, code: String) { verified += code } }
        val registration = object : TravelerRegistrationRepository by f.runtime.registration {
            override suspend fun resend(email: String): RegistrationResult<Int> { resends++; return RegistrationResult.Ready(60) }
        }
        val m = model(runtime(f, identity = identity, registration = registration), now = { clock }); advanceUntilIdle()
        m.open(TravelerRoute(Destination.VERIFY)); advanceUntilIdle()
        listOf("1", "12345", "1234567", "１２３４５６", "12345x").forEach { m.verify("fixture@example.invalid", it) }; advanceUntilIdle()
        assertTrue(verified.isEmpty()); m.verify("fixture@example.invalid", "123456"); advanceUntilIdle(); assertEquals(listOf("123456"), verified)
        m.open(TravelerRoute(Destination.VERIFY)); advanceUntilIdle()
        m.resendVerification("fixture@example.invalid"); advanceUntilIdle(); m.resendVerification("fixture@example.invalid"); advanceUntilIdle()
        assertEquals(1, resends); assertEquals(61_000L, m.state.value.verificationRetryAt)
        clock = 61_000; m.resendVerification("fixture@example.invalid"); advanceUntilIdle(); assertEquals(2, resends)
    }
    @Test fun reportingNeverTargetsTheAuthorOrParentAndKeepsEditsAndRetriesScopedToTheThread() = runTest {
        val f = TravelerFixture()
        val child = TravelerComment("reply", "author", "Reply", CommentVisibility.VISIBLE, 0, false, "", "root", 0, emptyList())
        val own = child.copy(id = "own", username = "TRAVELER_SIMULASI")
        val parent = child.copy(id = "root", parentId = null, replies = listOf(child, own), replyCount = 2)
        val attempts = mutableListOf<Triple<String, String, String>>()
        val comments = object : TravelerCommentRepository {
            override suspend fun page(target: CommentTarget, id: String, cursor: String?, parentId: String?, focusId: String?) =
                CatalogResult.Ready(CommentPage(listOf(parent), null))
            override suspend fun total(target: CommentTarget, id: String) = CatalogResult.Ready(3L)
            override suspend fun create(target: CommentTarget, id: String, body: String, parentId: String?) = CatalogResult.InvalidResponse
            override suspend fun like(id: String, liked: Boolean, key: String) = CatalogResult.InvalidResponse
            override suspend fun report(id: String, reason: CommentReportReason, details: String, key: String): CatalogResult<ReportReceipt> {
                attempts += Triple(id, details, key)
                return when (attempts.size) {
                    1 -> CatalogResult.NetworkError
                    2 -> CatalogResult.HttpError(422)
                    3 -> CatalogResult.Ready(ReportReceipt("receipt", "new"))
                    else -> CatalogResult.HttpError(404)
                }
            }
        }
        val model = model(runtime(f, comments = comments))
        advanceUntilIdle()
        model.open(TravelerRoute(Destination.PUBLIC_PLAN, f.publicPlan.slug))
        advanceUntilIdle()
        model.openReaderComments()
        advanceUntilIdle()
        model.replyToSpotComment(parent)
        model.spotCommentDraft("Still editing a reply")
        fun thread() = model.state.value.spotContent.comments
        listOf(own, child.copy(id = "foreign"), child.copy(status = CommentVisibility.HIDDEN)).forEach {
            model.openCommentReport(it)
            assertNull(thread().report)
        }
        model.openCommentReport(child)
        assertEquals(child, thread().report?.target)
        model.editCommentReport(details = "x".repeat(1001))
        model.submitCommentReport()
        advanceUntilIdle()
        assertTrue(attempts.isEmpty())
        model.editCommentReport(details = "  detail  ")
        model.submitCommentReport()
        model.submitCommentReport()
        advanceUntilIdle()
        assertEquals(1, attempts.size)
        assertEquals("reply", attempts.first().first)
        assertEquals("detail", attempts.first().second)
        model.back()
        assertTrue(thread().open)
        model.openCommentReport(child)
        model.submitCommentReport()
        advanceUntilIdle()
        assertEquals(attempts.first(), attempts[1])
        assertEquals(422, thread().report?.failure?.status)
        model.editCommentReport(reason = CommentReportReason.PRIVACY)
        model.submitCommentReport()
        advanceUntilIdle()
        assertNotEquals(attempts[1].third, attempts[2].third)
        assertTrue(thread().report?.sent == true)
        model.back()
        model.openCommentReport(child)
        assertNull(thread().report)
        assertEquals("Still editing a reply", thread().draft)
        assertEquals(parent, thread().replyTo)
        model.openCommentReport(parent)
        model.submitCommentReport()
        advanceUntilIdle()
        assertEquals("root", attempts.last().first)
        assertEquals(404, thread().report?.failure?.status)
        model.submitCommentReport()
        advanceUntilIdle()
        assertEquals(4, attempts.size)
    }

    @Test fun readerCommentsUseTheCanonicalItineraryTargetAndPreserveAnUncertainDraftWithoutResending() = runTest {
        val f = TravelerFixture(); val pages = mutableListOf<Pair<CommentTarget, String>>(); var writes = 0
        val comments = object : TravelerCommentRepository {
            override suspend fun page(target: CommentTarget, id: String, cursor: String?, parentId: String?, focusId: String?): CatalogResult<CommentPage> {
                pages += target to id; return CatalogResult.Ready(CommentPage(emptyList(), null))
            }
            override suspend fun total(target: CommentTarget, id: String): CatalogResult<Long> = CatalogResult.Ready(0)
            override suspend fun create(target: CommentTarget, id: String, body: String, parentId: String?): CatalogResult<TravelerComment> { writes++; return CatalogResult.NetworkError }
            override suspend fun report(id: String, reason: CommentReportReason, details: String, key: String): CatalogResult<ReportReceipt> = CatalogResult.InvalidResponse
            override suspend fun like(id: String, liked: Boolean, key: String): CatalogResult<CommentLike> = CatalogResult.InvalidResponse
        }
        val m = model(runtime(f, comments = comments)); advanceUntilIdle()
        m.open(TravelerRoute(Destination.PUBLIC_PLAN, f.publicPlan.slug)); advanceUntilIdle(); m.openReaderComments(); advanceUntilIdle()
        assertEquals(CommentTarget.ITINERARY to f.publicPlan.id, pages.last())
        m.spotCommentDraft("Komentar simulasi"); m.sendSpotComment(); advanceUntilIdle()
        m.closeSpotComments(); m.openReaderComments(); advanceUntilIdle(); m.sendSpotComment(); advanceUntilIdle()
        assertEquals(1, writes); assertEquals("Komentar simulasi", m.state.value.spotContent.comments.draft)
        m.tab(Destination.PROFILE); advanceUntilIdle(); assertFalse(m.state.value.spotContent.comments.open)
    }
    @Test fun anUnresolvedItineraryReportKeepsItsInputAndCannotResubmitAfterLeavingAndReopening() = runTest {
        val f = TravelerFixture(); val calls = mutableListOf<Triple<String, ItineraryReportReason, String>>()
        val moderation = reportRepository { id, reason, details -> calls += Triple(id, reason, details); CatalogResult.NetworkError }
        val m = model(runtime(f, moderation = moderation)); advanceUntilIdle()
        m.open(TravelerRoute(Destination.PUBLIC_PLAN, f.publicPlan.slug)); advanceUntilIdle(); m.openItineraryReport(); advanceUntilIdle()
        assertEquals(f.publicPlan.id, m.state.value.itineraryReport.preview.value?.id)
        m.itineraryReportReason(ItineraryReportReason.UNSAFE); m.itineraryReportDetails("Rincian simulasi")
        m.submitItineraryReport(); advanceUntilIdle()
        assertTrue(m.state.value.itineraryReport.uncertain); assertEquals(1, calls.size)
        m.back(); advanceUntilIdle(); m.openItineraryReport(); advanceUntilIdle()
        m.itineraryReportDetails("Tidak boleh mengganti input belum pasti"); m.submitItineraryReport(); advanceUntilIdle()
        assertEquals(1, calls.size); assertEquals("Rincian simulasi", m.state.value.itineraryReport.details)
        assertEquals(Triple(f.publicPlan.id, ItineraryReportReason.UNSAFE, "Rincian simulasi"), calls.single())
    }
    @Test fun itineraryReportAllowsEmptyOptionalDetailsButRejectsMoreThanOneThousandCharacters() = runTest {
        val f = TravelerFixture(); val details = mutableListOf<String>()
        val moderation = reportRepository { _, _, body -> details += body; CatalogResult.Ready(ReportReceipt("receipt", "submitted")) }
        val m = model(runtime(f, moderation = moderation)); advanceUntilIdle()
        m.open(TravelerRoute(Destination.PUBLIC_PLAN, f.publicPlan.slug)); advanceUntilIdle(); m.openItineraryReport(); advanceUntilIdle()
        m.itineraryReportReason(ItineraryReportReason.PRIVACY); m.itineraryReportDetails("x".repeat(1001)); m.submitItineraryReport(); advanceUntilIdle()
        assertTrue(details.isEmpty()); m.itineraryReportDetails(""); m.submitItineraryReport(); advanceUntilIdle()
        assertEquals(listOf(""), details); assertEquals("receipt", m.state.value.itineraryReport.result.value?.id)
    }
    private fun reportRepository(send: suspend (String, ItineraryReportReason, String) -> CatalogResult<ReportReceipt>) = object : TravelerModerationRepository {
        override suspend fun itineraryPreview(id: String): CatalogResult<ItineraryReportPreview> = CatalogResult.Ready(ItineraryReportPreview(id, "Rencana simulasi", "", 1))
        override suspend fun itineraryReport(id: String, reason: ItineraryReportReason, details: String, key: String) = send(id, reason, details)
        override suspend fun catalogReport(target: CatalogReportTarget, id: String, reason: CatalogReportReason, details: String, key: String): CatalogResult<ReportReceipt> = CatalogResult.InvalidResponse
        override suspend fun actions(): CatalogResult<List<OwnerModerationAction>> = CatalogResult.Ready(emptyList())
        override suspend fun appeal(actionId: String): CatalogResult<TravelerAppeal> = CatalogResult.InvalidResponse
        override suspend fun submitAppeal(actionId: String, reason: String, key: String): CatalogResult<TravelerAppeal> = CatalogResult.InvalidResponse
    }
}
