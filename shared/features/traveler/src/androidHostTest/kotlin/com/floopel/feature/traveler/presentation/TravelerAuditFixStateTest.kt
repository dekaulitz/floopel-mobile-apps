package com.floopel.feature.traveler.presentation

import androidx.lifecycle.ViewModelStore
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.TravelerMapLocationStatus
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import com.floopel.feature.traveler.testing.TravelerFixture
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class TravelerAuditFixStateTest {
    private val dispatcher = StandardTestDispatcher()
    private val owners = mutableListOf<ViewModelStore>()
    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun close() { owners.forEach(ViewModelStore::clear); dispatcher.scheduler.advanceUntilIdle(); Dispatchers.resetMain() }
    private fun runtime(f: TravelerFixture, catalog: TravelerCatalog = f.runtime.catalog, trips: TravelerTripRepository = f.runtime.trips,
        publicContent: TravelerPublicRepository = f.runtime.publicContent, identity: TravelerIdentity = f.runtime.identity,
        registration: TravelerRegistrationRepository = f.runtime.registration, comments: TravelerCommentRepository? = null,
        moderation: TravelerModerationRepository? = null): TravelerRuntime = f.runtime.let { r ->
        TravelerRuntime(identity, catalog, r.itineraries, r.distribution, trips, r.notifications, r.account, r.legal,
            registration, publicContent, r.savedSpots, r.questGroups, r.newOperationKey, r.startup, comments = comments, moderation = moderation)
    }
    private fun model(runtime: TravelerRuntime, now: () -> Long = { 1000L }) = TravelerViewModel(runtime, worker = dispatcher, now = now)
        .also { owners += ViewModelStore().apply { put("vm", it) } }
    private val area = CatalogEntry("area", "magelang", "Magelang", null, CatalogKind.LOCATION, null)
    private val administrativeArea = DeviceAdministrativeArea("Kota Magelang", "Jawa Tengah", "Indonesia", "ID")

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
    @Test fun locationAndDateFiltersReachPaginationAndRemainIndependentBetweenDiscoveryTabs() = runTest {
        val f = TravelerFixture(); val queries = mutableListOf<OpenTripQuery>(); val publicLocations = mutableListOf<String?>()
        val trips = object : TravelerTripRepository by f.trips {
            override suspend fun openTrips(query: OpenTripQuery): CatalogResult<OpenTripPage> {
                queries += query; return CatalogResult.Ready(OpenTripPage(listOf(f.openTrip), if (query.cursor == null) "next" else null))
            }
        }
        val public = object : TravelerPublicRepository by f.runtime.publicContent {
            override suspend fun searchItineraries(query: String, locationId: String?, page: Int): CatalogResult<List<PublicItinerarySummary>> {
                publicLocations += locationId; return CatalogResult.Ready(emptyList())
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
    @Test fun homeQuestRailRequestsUntakenActiveItemsWithAuthoritativeBadgeAndActivityMetadata() = runTest {
        val f = TravelerFixture(); val filters = mutableListOf<QuestDiscoveryFilter>()
        val identity = object : TravelerIdentity by f.identity {
            override suspend fun questCatalog(filter: QuestDiscoveryFilter, page: Int): CatalogResult<QuestCatalogPage> {
                filters += filter; return CatalogResult.Ready(QuestCatalogPage(emptyList(), page, 1))
            }
        }
        val m = model(runtime(f, identity = identity)); advanceUntilIdle()
        assertEquals(1, filters.size); assertEquals(true, filters.single().excludeTaken); assertEquals("active", filters.single().availability)
        assertTrue(m.state.value.home.quests.value?.items?.isEmpty() == true)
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
    @Test fun readerCommentsUseTheCanonicalItineraryTargetAndPreserveAnUncertainDraftWithoutResending() = runTest {
        val f = TravelerFixture(); val pages = mutableListOf<Pair<CommentTarget, String>>(); var writes = 0
        val comments = object : TravelerCommentRepository {
            override suspend fun page(target: CommentTarget, id: String, cursor: String?, parentId: String?): CatalogResult<CommentPage> {
                pages += target to id; return CatalogResult.Ready(CommentPage(emptyList(), null))
            }
            override suspend fun total(target: CommentTarget, id: String): CatalogResult<Long> = CatalogResult.Ready(0)
            override suspend fun create(target: CommentTarget, id: String, body: String, parentId: String?): CatalogResult<TravelerComment> { writes++; return CatalogResult.NetworkError }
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
