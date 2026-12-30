package com.floopel.feature.traveler.testing

import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Instant

/** Test-only domain doubles, shared by host and emulator suites. Never packaged in the application. */
class TravelerFixture {
    val planId = "00000000-0000-4000-8000-000000000021"
    val spotId = "00000000-0000-4000-8000-000000000031"
    val tripId = "00000000-0000-4000-8000-000000000041"
    val noticeId = "00000000-0000-4000-8000-000000000051"
    val inboxId = "00000000-0000-4000-8000-000000000061"
    val publicationCalls = AtomicInteger()
    val createCalls = AtomicInteger()
    val ackCalls = AtomicInteger()
    val stopCalls = AtomicInteger()
    val workingPlanCalls = AtomicInteger()
    val tripCreateCalls = AtomicInteger()
    @Volatile var createdTripDraft: TripDraft? = null
    val bannerCalls = AtomicInteger()
    val cloneCalls = AtomicInteger()
    @Volatile var introProgress = TravelerIntroProgress(completed = true)
    @Volatile var startupSaveFails = false
    val startupWrites = AtomicInteger()
    val featureReads = AtomicInteger()
    val startup = object : TravelerStartupRepository {
        override suspend fun read() = introProgress
        override suspend fun saveStep(step: Int) {
            if (startupSaveFails) error("Fixture storage unavailable")
            startupWrites.incrementAndGet(); introProgress = TravelerIntroProgress(step = step)
        }
        override suspend fun complete() {
            if (startupSaveFails) error("Fixture storage unavailable")
            startupWrites.incrementAndGet(); introProgress = TravelerIntroProgress(completed = true, step = 3)
        }
    }
    @Volatile var lastCloneId: String? = null
    @Volatile var pendingCreatedTrip: TravelerTrip? = null
    @Volatile var routeCreatedTrip: TravelerTrip? = null
    @Volatile var pendingTripDraft: TripDraft? = null
    @Volatile var bannerResult: CatalogResult<TripBannerStatus> = CatalogResult.Ready(TripBannerStatus("banner", CoverProcessing.READY, false))
    @Volatile var coverProcessing = CoverProcessing.READY
    @Volatile var activityKind = QuestActivityKind.QUESTION
    @Volatile var gpsSubmissionPending = false
    @Volatile var lastAcknowledged: String? = null
    @Volatile var plan = OwnedItineraryDetail(OwnedItinerary(planId, "Rencana budaya simulasi", 1, 1, emptyList(),
        "Rencana untuk pengujian UI", isOwner = true, visibility = "private"),
        listOf(OwnedStop("00000000-0000-4000-8000-000000000071", spotId, "Spot simulasi", 1, 0)))
    val spot = CatalogEntry(spotId, "spot-simulasi", "Spot simulasi", "Magelang", CatalogKind.SPOT, null,
        detailLoaded = true, locationName = "Magelang", timezone = "Asia/Jakarta")
    val notice = TripOutcomeNotice(noticeId, tripId, TripNoticeOutcome.MEMBER_REMOVED, "Trip simulasi",
        "2026-11-14", "2026-11-15", "Asia/Jakarta", Instant.parse("2026-11-07T00:00:00Z"), TripStatus.ACTIVE,
        "00000000-0000-4000-8000-000000000081", null, TripNoticeMembership.REMOVED, null, false)
    @Volatile var noticeResult: CatalogResult<TripOutcomeNotice> = CatalogResult.Ready(notice)
    val identityState = MutableStateFlow(TravelerIdentityView(signedIn = true, generation = 1,
        passport = TravelerPassport(100, 1, "Penjelajah", emptyList(), emptyList()), executionConfigured = true))
    @Volatile var trip = TravelerTrip(tripId, planId, "Trip simulasi", "2026-11-14", "2026-11-15", "Asia/Jakarta",
        TripStatus.ACTIVE, TripCallerRole.ORGANIZER, 0)
    val publicPlan = PublicItinerarySummary("public-plan", "rute-publik-simulasi", "Rute publik simulasi", "Inspirasi perjalanan untuk pengujian UI.",
        null, "publication", 1, 6, "arif_simulasi", ownerDisplayName = "Arif Simulasi", dayCount = 2, allowClone = true,
        locations = listOf(LocationReference("location", "Magelang", "magelang", "city")))
    val publicSnapshot = PublicItinerarySnapshot(publicPlan.id, publicPlan.slug, publicPlan.title, publicPlan.description, null,
        true, publicPlan.publicationId, 1, publicPlan.ownerUsername, "Arif Simulasi", emptyList())
    val curatedPlan = CatalogEntry("curated-plan", "rute-kurasi-simulasi", "Dua hari menjelajah Magelang", "Rute budaya untuk menikmati cerita di sepanjang perjalanan.",
        CatalogKind.ITINERARY, null, itineraryDays = 2, spotCount = 6, locations = publicPlan.locations, allowClone = true)
    val openTrip = OpenTrip(tripId, "Jelajah Magelang bersama", "2026-11-14", "2026-11-16", "Asia/Jakarta", OpenTripSchedule.UPCOMING,
        null, null, 2, 5, 1, 3, OpenTripOrganizer("organizer", "arif_simulasi", "Arif Simulasi"), publicPlan.locations, false,
        null, null, OpenTripViewer.VISITOR, null, null, true, null)
    private val identities = AtomicInteger(100)
    private val quest = QuestReader(QuestCard("quest", "quest-simulasi", "Jejak budaya simulasi", 200, null, 1, emptyList(), "personal"),
        "Pelajari cerita perjalanan.", "Selesaikan aktivitas sesuai petunjuk.", null, 5, 10, "active", "available",
        listOf(QuestStep("activity", "Pelajari cerita Spot", "question", 1)), emptyList())
    var passwordLoginResponse: (() -> IdentityFailure)? = null
    val identity: TravelerIdentity = double { name, args -> when (name) {
        "getView" -> identityState
        "getGeneration" -> identityState.value.generation
        "quest" -> CatalogResult.Ready(quest.copy(owner = QuestReaderOwner(quest.card.id, identityState.value.ownerStatus ?: "not_completed", identityState.value.running)))
        "questCatalog" -> CatalogResult.Ready(QuestCatalogPage(listOf(QuestCatalogItem(quest.card, "active", "available", false)), 1, 1))
        "takenQuests" -> CatalogResult.Ready(identityState.value.passport?.running.orEmpty())
        "takeQuest", "continueQuest" -> {
            identityState.value = identityState.value.copy(running = QuestRunning("participation", quest.card.title, "active", 0, 1, mapOf("activity" to "available")), ownerStatus = "active"); Unit
        }
        "activity" -> { identityState.value = identityState.value.copy(question = QuestQuestion(args[0] as String,
            "Pelajari cerita Spot", activityKind, "Pilih jawaban.", listOf("a" to "Jawaban A", "b" to "Jawaban B"), "choice"),
            gpsSubmissionPending = gpsSubmissionPending); Unit }
        "answer" -> { identityState.value = identityState.value.copy(answerOutcome = "correct", completed = true); Unit }
        "logout" -> { identityState.value = TravelerIdentityView(generation = 2); Unit }
        "login" -> {
            val epoch = identityState.value.generation + 1
            val reject = passwordLoginResponse
            if (reject == null) identityState.value = TravelerIdentityView(signedIn = true, generation = epoch,
                passport = TravelerPassport(100, 1, "Penjelajah", emptyList(), emptyList()))
            else {
                identityState.value = TravelerIdentityView(busy = true, generation = epoch)
                identityState.value = TravelerIdentityView(generation = epoch, failure = reject())
            }
            Unit
        }
        else -> Unit
    } }
    val catalog: TravelerCatalog = double { name, args -> featureReads.incrementAndGet(); when (name) {
        "browse", "searchSpotPage", "countryPage", "nearbySpots" -> CatalogResult.Ready(CatalogPage(listOf(spot), 1, 1))
        "curatedItineraries" -> CatalogResult.Ready(CatalogPage(listOf(curatedPlan), 1, 1))
        "activeQuests", "locationQuests", "spotQuests", "untakenLocationQuests" -> CatalogResult.Ready(LocationQuestPage(
            listOf(LocationQuest("quest", "quest-simulasi", quest.card.title, 200)), 1, 1))
        "detail" -> CatalogResult.Ready(spot.copy(id = (args[0] as CatalogEntry).id))
        "topLocations", "regions", "collections", "stories", "childRegions" -> CatalogResult.Ready(emptyList<CatalogEntry>())
        "search", "spots", "discoverySpots" -> CatalogResult.Ready(listOf(spot))
        else -> CatalogResult.NetworkError
    } }
    val itineraries: TravelerItineraryRepository = double { name, args -> when (name) {
        "mine" -> CatalogResult.Ready(listOf(plan.itinerary))
        "detail" -> CatalogResult.Ready(plan)
        "create" -> {
            createCalls.incrementAndGet(); val draft = args[0] as ItineraryDraft
            plan = OwnedItineraryDetail(plan.itinerary.copy(title = draft.title, description = draft.description, days = 0, stops = 0), emptyList())
            ItineraryWriteResult.Completed(plan)
        }
        "clone" -> { cloneCalls.incrementAndGet(); lastCloneId = args[0] as String; ItineraryWriteResult.Completed(plan) }
        "addStop" -> {
            stopCalls.incrementAndGet(); val day = args[2] as Int
            plan = plan.copy(itinerary = plan.itinerary.copy(stops = plan.stops.size + 1, days = maxOf(plan.itinerary.days, day)),
                stops = plan.stops + OwnedStop("added-stop", args[1] as String, spot.title, day, 1,
                    arriveTime = args[3] as String, note = args[4] as String))
            ItineraryWriteResult.Completed(plan)
        }
        "updateStop" -> { val stop = args[1] as OwnedStop; plan = plan.copy(stops = plan.stops.map { if (it.id == stop.id) stop else it }); CatalogResult.Ready(plan) }
        "removeStop" -> { plan = plan.copy(stops = plan.stops.filterNot { it.id == args[1] }); CatalogResult.Ready(Unit) }
        "update" -> { val draft = args[1] as ItineraryDraft; plan = plan.copy(itinerary = plan.itinerary.copy(title = draft.title, description = draft.description)); CatalogResult.Ready(plan) }
        "titleDay" -> {
            val day = args[1] as Int
            val title = args[2] as String
            val titles = if (title.isBlank()) plan.dayTitles - day else plan.dayTitles + (day to title)
            val days = maxOf(titles.keys.maxOrNull() ?: 0, plan.stops.maxOfOrNull { it.day } ?: 0)
            plan = plan.copy(itinerary = plan.itinerary.copy(days = days), dayTitles = titles)
            CatalogResult.Ready(plan)
        }
        "pendingDraft", "pendingStop" -> CatalogResult.Ready(null)
        else -> CatalogResult.Ready(Unit)
    } }
    val distribution: TravelerItineraryDistributionRepository = double { name, _ -> when (name) {
        "pendingPublication" -> CatalogResult.Ready(null)
        "publish" -> { publicationCalls.incrementAndGet(); CatalogResult.Ready(distributionValue("public")) }
        "read" -> CatalogResult.Ready(distributionValue("private"))
        "cover", "uploadCover" -> CatalogResult.Ready(ItineraryCoverStatus("cover", coverProcessing, false))
        "shareLink" -> CatalogResult.Ready(ItineraryShareLinkStatus(ItineraryShareLink("link", true, 1, "hint", null)))
        "rotateShareLink" -> CatalogResult.Ready(ItineraryShareLink("link", true, 1, "hint",
            "https://fixture.invalid/id/shared-itineraries/synthetic-only-qa-token-abc0123456789"))
        else -> CatalogResult.NetworkError
    } }
    val trips: TravelerTripRepository = double { name, args -> when (name) {
        "mine" -> CatalogResult.Ready(listOf(trip))
        "detail" -> CatalogResult.Ready(trip)
        "workingPlan" -> { workingPlanCalls.incrementAndGet(); CatalogResult.Ready(TripWorkingPlan(plan.itinerary.title, plan.stops)) }
        "pendingDraft" -> CatalogResult.Ready(pendingTripDraft)
        "pendingCreatedTrip" -> CatalogResult.Ready(pendingCreatedTrip)
        "createdTripForOperation" -> CatalogResult.Ready(routeCreatedTrip)
        "rememberTripCreationRoute" -> CatalogResult.Ready(Unit)
        "create" -> {
            createdTripDraft = args[1] as TripDraft
            tripCreateCalls.incrementAndGet()
            CatalogResult.Ready(trip)
        }
        "completeTripCreation" -> { pendingCreatedTrip = null; CatalogResult.Ready(Unit) }
        "uploadBanner" -> { bannerCalls.incrementAndGet(); bannerResult }
        "bannerStatus" -> CatalogResult.HttpError(404)
        "pendingOpenTripApplication" -> CatalogResult.Ready(null)
        "ownedTripNotice" -> noticeResult
        "members" -> CatalogResult.Ready(emptyList<TripMember>())
        "openTrips" -> CatalogResult.Ready(OpenTripPage(listOf(openTrip), null))
        "openTrip" -> CatalogResult.Ready(openTrip.copy(participants = listOf(
            OpenTripParticipant("Mira Sari", null), OpenTripParticipant("Bayu Aji", null))))
        "openTripStops" -> CatalogResult.Ready(OpenTripStopPage(emptyList(), null))
        else -> CatalogResult.NetworkError
    } }
    val notifications: TravelerNotificationRepository = double { name, args -> when (name) {
        "notifications" -> CatalogResult.Ready(NotificationPage(listOf(notification()), 1, 20, 1, 1))
        "notification" -> CatalogResult.Ready(notification())
        "unreadNotifications" -> CatalogResult.Ready(1)
        "markNotificationRead" -> { ackCalls.incrementAndGet(); lastAcknowledged = args[0] as String; CatalogResult.Ready(Instant.parse("2026-11-07T01:00:00Z")) }
        else -> CatalogResult.NetworkError
    } }
    private val account: TravelerAccountRepository = double { name, _ -> when (name) {
        "profile" -> CatalogResult.Ready(PersonalProfile("Traveler", "Simulasi", "traveler_simulasi", "ID"))
        else -> CatalogResult.NetworkError
    } }
    private val legal: TravelerLegalRepository = double { name, _ -> if (name == "pending") CatalogResult.Ready(emptyList<LegalDocument>()) else CatalogResult.Ready(Unit) }
    private val registration: TravelerRegistrationRepository = double { _, _ -> RegistrationResult.Failed(503) }
    private val publicContent: TravelerPublicRepository = double { name, args -> when (name) {
        "searchItineraries" -> CatalogResult.Ready(PublicFeedPage(listOf(publicPlan), 1, 1))
        "profileItineraries" -> {
            val first = publicPlan.copy(ownerUsername = args[0] as String)
            CatalogResult.Ready(PublicGalleryPage(listOf(first, first.copy(id = "second-public-plan", slug = "rute-kedua", title = "Rute publik kedua", allowClone = false)), 1, 2, 1))
        }
        "profileSpots" -> CatalogResult.Ready(PublicGalleryPage(listOf(spot), 1, 1, 1))
        "profile" -> CatalogResult.Ready(TravelerPublicProfile(args[0] as String, "Arif Simulasi", null, null, 2026, 2, 1, 0, null))
        "progress" -> CatalogResult.Ready(PublicProfileProgress(1, "Penjelajah", 100))
        "itinerary" -> CatalogResult.Ready(publicSnapshot)
        else -> CatalogResult.NetworkError
    } }
    private val savedSpots: TravelerSavedSpotRepository = double { _, _ -> CatalogResult.NetworkError }
    private val questGroups: TravelerQuestGroupRepository = double { method, _ ->
        if (method == "history") CatalogResult.Ready(QuestGroupBatch<QuestGroupHistoryItem>(emptyList(), 1, 0, 0))
        else CatalogResult.NetworkError
    }
    val runtime = TravelerRuntime(identity, catalog, itineraries, distribution, trips, notifications, account, legal, registration, publicContent, savedSpots, questGroups,
        { "00000000-0000-4000-8000-${identities.incrementAndGet().toString().padStart(12, '0')}" }, startup)

    private fun distributionValue(visibility: String) = ItineraryDistribution(planId, plan.itinerary.title, plan.itinerary.description,
        visibility, true, "active", false, null, "2026-11-06T00:00:00Z", emptyList(), plan.stops.size)
    private fun notification() = TravelerNotification(inboxId, "trip.member_removed", NotificationClass.ACTIVITY,
        "Keanggotaan Trip diakhiri", "Periksa status pribadimu.", "/me/trip-notices/$noticeId",
        Instant.parse("2026-11-07T00:00:00Z"), Instant.parse("2026-11-07T00:00:00Z"), null)
}

/** JVM reflection is confined to test boundaries to keep unrelated repository operations explicit failures. */
private inline fun <reified T : Any> double(crossinline answer: (String, Array<out Any?>) -> Any?): T {
    val type = T::class.java
    return requireNotNull(type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args ->
        when (method.name) { "toString" -> "Synthetic ${type.simpleName}"; "hashCode" -> type.hashCode(); "equals" -> false
            else -> answer(method.name, args ?: emptyArray()) }
    }))
}
