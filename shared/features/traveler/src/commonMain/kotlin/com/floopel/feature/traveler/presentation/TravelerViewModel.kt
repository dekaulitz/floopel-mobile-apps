package com.floopel.feature.traveler.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.floopel.feature.traveler.presentation.friends.*
import com.floopel.feature.traveler.presentation.quest.activityContext
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.TravelerMapLocationStatus
import com.floopel.feature.traveler.links.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.ConsentRequiredCode
import com.floopel.feature.traveler.domain.repository.TravelerIntroProgress
import com.floopel.feature.traveler.domain.repository.TravelerTripRepository
import com.floopel.feature.traveler.domain.repository.TravelerItineraryRepository
import com.floopel.feature.traveler.domain.repository.TravelerQuestGroupRepository
import com.floopel.feature.traveler.presentation.catalog.LocationBrowserPage
import com.floopel.feature.traveler.presentation.catalog.LocationContentState
import com.floopel.feature.traveler.presentation.catalog.SpotContentState
import com.floopel.feature.traveler.presentation.catalog.SpotReportState
import com.floopel.feature.traveler.presentation.catalog.CommentReportAttempt
import com.floopel.feature.traveler.presentation.catalog.CommentReportForm
import com.floopel.feature.traveler.presentation.catalog.ReaderCommentScope
import com.floopel.feature.traveler.presentation.catalog.SpotCommentsState
import com.floopel.feature.traveler.presentation.catalog.canReportComment
import com.floopel.feature.traveler.presentation.quest.*
import com.floopel.feature.traveler.presentation.passport.*
import com.floopel.feature.traveler.presentation.trip.TripPlanner
import com.floopel.feature.traveler.presentation.trip.organizerOverview
import com.floopel.feature.traveler.presentation.trip.RouteEditor
import com.floopel.feature.traveler.presentation.trip.TripSchedule
import com.floopel.feature.traveler.presentation.trip.ScheduleSharing
import com.floopel.feature.traveler.presentation.trip.schedule
import com.floopel.feature.traveler.presentation.trip.scheduleChangedIssue
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import com.floopel.feature.traveler.presentation.home.weekendQuery
import kotlin.time.Clock

private const val DEVICE_LOCATION_READ = "device-location"
private val Destination.showsDeviceArea: Boolean get() = this == Destination.HOME || this == Destination.PROFILE

/** One retained screen state owner; every remote operation crosses a domain repository boundary. */
internal class TravelerViewModel(
    private val runtime: TravelerRuntime,
    restoredStack: String = "",
    private val worker: CoroutineDispatcher = Dispatchers.Default,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    autoStart: Boolean = true,
) : ViewModel() {
    private val restored = runCatching { Json.decodeFromString<List<TravelerRoute>>(restoredStack) }
        .getOrNull()?.takeIf { routes -> routes.isNotEmpty() && routes.size <= 40 && routes.all {
            it.id.length <= 200 && it.extra.length <= 200 && it.operationKey.length <= 128 && it.countryId.length <= 200 && it.locationContextId.length <= 200
        } }?.map { route ->
            // A pre-key saved route must recover to the same identity on every restoration.
            if (route.destination == Destination.TRIP_FORM && route.operationKey.isBlank())
                route.copy(operationKey = "restored-trip-create:${route.id}") else route
        }
    private val mutable = MutableStateFlow(TravelerState(tab = restored?.firstOrNull()?.destination?.takeIf { it in rootTabs } ?: Destination.HOME,
        stack = restored ?: listOf(TravelerRoute(Destination.HOME)),
        questGroupMutationRecovery = QuestGroupMutationRecoveryState(required = restored?.lastOrNull()?.destination == Destination.QUEST_GROUP_RECOVERY),
        identityRestored = !autoStart))
    val state = mutable.asStateFlow()
    val directoryAvailable = runtime.globalCatalogSearch && runtime.directory != null
    val friends = runtime.friends?.let {
        FriendController(it, viewModelScope, { runtime.identity.generation }, runtime.newOperationKey, ::refreshPublicCount)
    }
    fun friendRequestTab(list: FriendList) {
        val route = state.value.route
        if (friends == null || route.destination != Destination.FRIENDS ||
            list !in setOf(FriendList.INCOMING, FriendList.SENT)) return
        mutable.update { it.copy(stack = it.stack.dropLast(1) + TravelerRoute(Destination.FRIENDS, extra = list.name)) }
    }
    fun followingFeed() {
        if (friends?.activityAvailable != true || state.value.busy || !state.value.identity.signedIn) return
        friends.resetFilter()
        mutable.update { it.copy(communityTab = FollowingTab) }
        selectTab(Destination.COMMUNITY, null, followingFromProfile = state.value.route.destination == Destination.PROFILE)
    }
    fun exploreCommunity() {
        if (state.value.busy || !state.value.identity.signedIn) return
        mutable.update { it.copy(communityTab = 0) }
        tab(Destination.COMMUNITY)
    }
    val commentsAvailable get() = runtime.comments != null
    val itineraryReportsAvailable get() = runtime.moderation != null
    private val reads = mutableMapOf<String, Job>()
    private var deviceLocationVersion = 0L
    private val acknowledgements = mutableSetOf<Pair<Long, String>>()
    internal val tripPlanner = TripPlanner(runtime, viewModelScope, worker)
    private var writeJob: Job? = null
    private var queuedTripProfileCheck: Job? = null
    private var registrationKey: String? = null
    private var startupJob: Job? = null
    private val locationQueries = mutableMapOf<TravelerRoute, String>()
    private val spotQueries = mutableMapOf<TravelerRoute, String>()
    private val discoveryQueries = mutableMapOf<DiscoverySearchOrigin, String>()
    private val dayTitleValues = mutableMapOf<Pair<String, Int>, String>()
    private var groupInvitationsRoute: TravelerRoute? = null

    private var language = "id"
    private val spotReports = mutableMapOf<Pair<Long, String>, SpotReportState>()
    private val itineraryReports = mutableMapOf<Pair<Long, String>, ItineraryReportState>()

    init {
        if (autoStart) {
            viewModelScope.launch {
                runtime.identity.view.collect { identity ->
                    if (state.value.identity.generation != identity.generation || state.value.identity.signedIn != identity.signedIn) {
                        reads.values.forEach(Job::cancel); reads.clear()
                        writeJob?.cancel()
                        stopLocationEvidence()
                        acknowledgements.clear()
                        locationQueries.clear(); spotQueries.clear(); discoveryQueries.clear(); dayTitleValues.clear(); tripPlanner.clear(); spotReports.clear(); itineraryReports.clear()
                        groupInvitationsRoute = null
                        profileRetry = null; profileReadback = null
                    }
                    mutable.update { current ->
                        if (current.identity.generation != identity.generation) {
                            val routeStack = if (current.identity.signedIn && !identity.signedIn)
                                listOf(TravelerRoute(Destination.LOGIN)) else current.stack
                            // Password sign-in rotates the identity generation before the server responds.
                            val signingIn = !identity.signedIn && current.passwordLogin == PasswordLoginPhase.SUBMITTING
                            // Verification rotates the anonymous session before the result arrives.
                            val verifying = current.busy && current.route.destination == Destination.VERIFY &&
                                !current.identity.signedIn && !identity.signedIn
                            TravelerState(tab = rootTab(routeStack), stack = routeStack, identity = identity, identityRestored = current.identityRestored,
                                sessionExpiry = when {
                                    !current.identity.signedIn || identity.signedIn || identity.failure?.status != 401 -> null
                                    !current.busy && current.route.destination == Destination.TRIPS && current.trips.loading ->
                                        SessionExpiry.READING_TRIPS
                                    else -> SessionExpiry.GENERAL
                                },
                                busy = signingIn || verifying,
                                verificationEmail = if (verifying) current.verificationEmail else "",
                                verificationRetryAt = if (verifying) current.verificationRetryAt else 0,
                                passwordLogin = when {
                                    signingIn -> current.passwordLogin
                                    current.identity.signedIn && !identity.signedIn && identity.passwordChanged &&
                                        !identity.busy && identity.failure == null -> PasswordLoginPhase.PASSWORD_CHANGED
                                    else -> PasswordLoginPhase.IDLE
                                },
                                intro = current.intro, introSaving = current.introSaving, startupFailure = current.startupFailure)
                        } else if (current.identityRestored && !identity.signedIn && !current.route.destination.isAuthenticationScreen())
                            TravelerState(stack = listOf(TravelerRoute(Destination.LOGIN)), identity = identity, identityRestored = true,
                                intro = current.intro, introSaving = current.introSaving, startupFailure = current.startupFailure)
                        else current.copy(identity = identity)
                    }
                    if (state.value.identityRestored && !identity.signedIn) requireLogin()
                    state.value.activityContext()?.question?.spotId?.takeIf { state.value.questSpots[it] == null }?.let(::loadQuestSpot)
                }
            }
            startupJob = viewModelScope.launch {
                try { withContext(worker) { runtime.identity.restore() } }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { mutable.update { it.copy(writeFailure = ReadFailure()) } }
                val identity = runtime.identity.view.first()
                mutable.update { current ->
                    val stack = if (identity.signedIn) signedInStack(current.stack) else authenticationStack(current.stack)
                    current.copy(identity = identity, identityRestored = true, stack = stack, tab = rootTab(stack),
                        questGroupMutationRecovery = if (identity.signedIn && stack.last().destination == Destination.QUEST_GROUP_RECOVERY)
                            QuestGroupMutationRecoveryState(required = true) else current.questGroupMutationRecovery)
                }
                loadIntro()
            }
        }
    }

    suspend fun changeLanguage(value: String) {
        require(value in setOf("id", "en"))
        groupInvitationsRoute = null
        withContext(worker) { runtime.identity.setLanguage(value) }
        if (language == value) return
        language = value
        reads.values.forEach(Job::cancel); reads.clear()
        mutable.update { it.copy(home = HomeState(),
            deviceLocation = DeviceLocationState(), nationalities = ReadState(), interests = ReadState(),
            catalog = ReadState(), areaCategories = ReadState(), spotScopeLocation = ReadState(), detail = ReadState(), regionPickerOpen = false, locationBrowser = ReadState(),
            locationCountries = ReadState(), locationContent = LocationContentState(), spotContent = SpotContentState(),
            quests = ReadState(), quest = ReadState(), groupChoices = ReadState(), groupInboxPreview = ReadState(),
            questBrowse = it.questBrowse.copy(activities = emptyMap()),
            questSpots = emptyMap(), publicBadges = ReadState(),
            notifications = ReadState(), notification = ReadState(), noticeDocument = ReadState(), ownerModeration = ReadState(), appealDraft = null, appealReceiptId = null, references = ReadState(),
            group = ReadState(), groupInvitations = ReadState(), groupInvitation = ReadState()) }
        refresh()
    }

    // Report drafts are memory-only and actor-bound. An uncertain catalog POST is never repeated.
    fun openSpotReport() {
        val id = state.value.route.id
        val prior = spotReports[runtime.identity.generation to id] ?: SpotReportState()
        mutable.update { it.copy(spotContent = it.spotContent.copy(report = prior.copy(open = true))) }
    }
    fun closeSpotReport() {
        if (state.value.spotContent.report.result.loading) return
        mutable.update { it.copy(spotContent = it.spotContent.copy(report = it.spotContent.report.copy(open = false))) }
    }
    fun spotReportReason(value: CatalogReportReason) {
        val current = state.value.spotContent.report
        if (!current.uncertain && !current.result.loading && current.result.value == null)
            mutable.update { it.copy(spotContent = it.spotContent.copy(report = current.copy(reason = value))) }
    }
    fun spotReportDetails(value: String) {
        val current = state.value.spotContent.report
        if (!current.uncertain && !current.result.loading && current.result.value == null)
            mutable.update { it.copy(spotContent = it.spotContent.copy(report = current.copy(details = value))) }
    }
    fun submitSpotReport() {
        val current = state.value.spotContent.report
        val reason = current.reason ?: return
        if (current.result.loading || current.result.value != null || current.uncertain || visibleCharacterCount(current.details.trim()) !in 3..1000) return
        val epoch = runtime.identity.generation
        val id = state.value.route.id
        val key = runtime.newOperationKey()
        mutable.update { it.copy(spotContent = it.spotContent.copy(report = current.copy(result = ReadState(loading = true)))) }
        viewModelScope.launch {
            val result = try { withContext(worker) { runtime.moderation?.catalogReport(CatalogReportTarget.SPOT, id, reason, current.details, key) ?: CatalogResult.HttpError(503) } }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { CatalogResult.NetworkError }
            ensureActive()
            if (epoch != runtime.identity.generation) return@launch
            val updated = current.copy(result = ReadState<ReportReceipt>().result(result, now()),
                uncertain = result is CatalogResult.NetworkError || result is CatalogResult.InvalidResponse || result is CatalogResult.Maintenance || result is CatalogResult.HttpError && result.status >= 500)
            spotReports[epoch to id] = updated
            if (state.value.spotContent.id == id) mutable.update { it.copy(spotContent = it.spotContent.copy(report = updated)) }
        }
    }

    fun openItineraryReport() {
        if (!itineraryReportsAvailable) return
        val s = state.value
        val id = when (s.route.destination) {
            Destination.PUBLIC_PLAN -> s.publicPlan.value?.id?.takeIf { s.canRequestPublicReport }
            Destination.DETAIL -> s.detail.value?.takeIf { it.kind == CatalogKind.ITINERARY }?.id
            else -> null
        } ?: return
        val curated = s.route.destination == Destination.DETAIL && s.detail.value?.isCurated == true
        open(TravelerRoute(Destination.READER_REPORT, id, if (curated) "curated" else ""))
    }
    fun itineraryReportReason(reason: ItineraryReportReason?) {
        val current = state.value.itineraryReport
        if (!current.uncertain && !current.result.loading && current.result.value == null)
            mutable.update { it.copy(itineraryReport = current.copy(reason = reason)) }
    }
    fun itineraryReportDetails(details: String) {
        val current = state.value.itineraryReport
        if (!current.uncertain && !current.result.loading && current.result.value == null)
            mutable.update { it.copy(itineraryReport = current.copy(details = details)) }
    }
    fun submitItineraryReport() {
        val s = state.value; val current = s.itineraryReport; val reason = current.reason ?: return
        if (s.busy || (s.writeFailure?.retryAtMillis ?: 0) > now() || s.route.destination != Destination.READER_REPORT || s.route.id != current.id || current.preview.value == null ||
            current.preview.loading || current.preview.failure != null || current.uncertain || current.result.loading ||
            current.result.value != null || visibleCharacterCount(current.details) > 1000) return
        val epoch = runtime.identity.generation
        val key = runtime.newOperationKey()
        write({
            mutable.update { it.copy(itineraryReport = current.copy(result = ReadState(loading = true))) }
            val result = try { runtime.moderation?.itineraryReport(current.id, reason, current.details.trim(), key) ?: CatalogResult.HttpError(503) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { CatalogResult.NetworkError }
            if (runtime.identity.generation == epoch && result !is CatalogResult.Ready) {
                val failed = current.copy(result = ReadState<ReportReceipt>().result(result.failure(), now()), uncertain = result.uncertainWriteResult())
                itineraryReports[epoch to current.id] = failed
                mutable.update { it.copy(itineraryReport = failed) }
            }
            result
        }) {
            val updated = current.copy(result = ReadState(it))
            itineraryReports[epoch to current.id] = updated
            mutable.update { state -> state.copy(itineraryReport = updated) }
        }
    }
    // Search terms and filter drafts are intentionally transient. Restore to the feed
    // instead of showing unfiltered results under an old filtered-list title.
    fun savedStack(): String = Json.encodeToString(state.value.stack.filter { it.communityPage == CommunityPage.FEED })
    private suspend fun loadIntro() {
        mutable.update { it.copy(startupFailure = null) }
        try {
            var progress = withContext(worker) { runtime.startup.read() }
            if (!progress.completed && (state.value.identity.signedIn || state.value.intro?.completed == true)) {
                // An authenticated installation is already returning. A local write failure must
                // not turn logout into first-install onboarding during the same session.
                progress = TravelerIntroProgress(completed = true, step = 3)
                try { withContext(worker) { runtime.startup.complete() } }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { mutable.update { it.copy(startupFailure = ReadFailure(code = "STARTUP_STORAGE")) } }
            }
            mutable.update { it.copy(intro = progress) }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { mutable.update { it.copy(startupFailure = ReadFailure(code = "STARTUP_STORAGE")) } }
        refresh()
    }

    fun retryStartup() {
        if (startupJob?.isActive == true) return
        startupJob = viewModelScope.launch {
            mutable.update { it.copy(introSaving = true) }
            try { loadIntro() } finally { mutable.update { it.copy(introSaving = false) } }
        }
    }

    fun nextIntro() = moveIntro(1)
    fun previousIntro() = moveIntro(-1)
    private fun moveIntro(direction: Int) {
        val current = state.value
        val progress = current.intro ?: return
        if (!current.showIntro || current.introSaving || startupJob?.isActive == true || direction < 0 && progress.step == 0) return
        val next = if (direction > 0 && progress.step == 3) TravelerIntroProgress(completed = true, step = 3)
            else progress.copy(step = (progress.step + direction).coerceIn(0, 3))
        mutable.update { it.copy(introSaving = true, startupFailure = null) }
        startupJob = viewModelScope.launch {
            try {
                withContext(worker) { if (next.completed) runtime.startup.complete() else runtime.startup.saveStep(next.step) }
                mutable.update { it.copy(intro = next) }
                if (next.completed) { requireLogin(); refresh() }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { mutable.update { it.copy(startupFailure = ReadFailure(code = "STARTUP_STORAGE")) } }
            finally { mutable.update { it.copy(introSaving = false) } }
        }
    }

    private fun resetToLogin() {
        reads.values.forEach(Job::cancel)
        reads.clear()
        mutable.update { current ->
            TravelerState(stack = listOf(TravelerRoute(Destination.LOGIN)), identity = current.identity,
                identityRestored = current.identityRestored, intro = current.intro,
                introSaving = current.introSaving, startupFailure = current.startupFailure)
        }
    }

    private fun requireLogin() {
        if (!state.value.identity.signedIn && !state.value.route.destination.isAuthenticationScreen()) {
            resetToLogin()
        } else if (!state.value.identity.signedIn && state.value.identityRestored) {
            mutable.update { it.copy(tab = Destination.HOME, stack = authenticationStack(it.stack)) }
        }
    }
    fun openEntry(entry: CatalogEntry) = open(state.value.entryRoute(entry))
    private fun creationRoute(route: TravelerRoute): TravelerRoute =
        if (route.destination == Destination.TRIP_FORM && route.operationKey.isBlank()) route.copy(operationKey = runtime.newOperationKey()) else route
    fun open(requested: TravelerRoute) = openRoute(requested, loadedParticipationId = null)

    private fun openRoute(requested: TravelerRoute, loadedParticipationId: String?, invitation: InvitationReader? = null,
        appeal: ModerationAppealDraft? = null) {
        if (!state.value.identityRestored || state.value.intro == null || state.value.showIntro) return
        if (!state.value.identity.signedIn && !requested.destination.isAuthenticationScreen()) { requireLogin(); return }
        if (state.value.busy || state.value.route == requested ||
            requested.destination == Destination.TRIP_FORM && state.value.route.destination == Destination.TRIP_FORM && state.value.route.id == requested.id) return
        if (!state.value.identity.signedIn && requested.destination == Destination.LOGIN) {
            // Returning from verification or registration must not stack another login form.
            resetToLogin()
            return
        }
        val route = creationRoute(if (requested.destination == Destination.CATALOG && requested.extra == CatalogKind.SPOT.name &&
            requested.id.isNotBlank() && requested.locationContextId.isBlank()) requested.copy(locationContextId = requested.id) else requested)
        if (route.destination in rootTabs && route.id.isEmpty() && route.extra.isEmpty()) { tab(route.destination); return }
        state.value.discoverySearchOrigin?.let { discoveryQueries[it] = state.value.query }
        reads.values.forEach(Job::cancel); reads.clear()
        closeSpotComments()
        val invitedTrip = invitation as? InvitationReader.Trip
        val invitedQuest = (invitation as? InvitationReader.Quest)?.detail
        mutable.update { it.copy(stack = it.stack + route, writeFailure = null, saved = false,
            invitationLink = ReadState(), openTripAccess = ReadState(invitedTrip?.access?.takeIf { invitedTrip.offer != null }),
            passportContent = if (route.destination == Destination.PASSPORT)
                com.floopel.feature.traveler.presentation.passport.PassportContentState() else it.passportContent,
            inviteRecipient = it.inviteRecipient?.takeIf { _ ->
                route.destination == Destination.PUBLIC_PROFILE && it.inviteUsername == route.id
            }, processingInvitationTripId = null, invitations = ReadState(),
            // New catalog entries start fresh. Returning from a detail or the filter retains its context.
            nearbyQuests = it.nearbyQuests?.takeIf { nearby ->
                (route.destination == Destination.QUEST && route.extra == NearbyQuestReader) ||
                    (nearby.step == NearbyStep.OPTIONS && it.route.destination == Destination.QUESTS &&
                        route.destination in setOf(Destination.QUEST, Destination.QUEST_GROUPS))
            },
            questBrowse = if (route.destination == Destination.QUESTS && route.extra != GroupQuestPicker) QuestBrowseState() else it.questBrowse,
            groupChoices = if (route.extra == GroupQuestPicker) ReadState() else it.groupChoices,
            groupInboxPreview = ReadState(),
            marketDraft = null, discoveryLocationPickerOpen = false, discoveryDatesOpen = false,
            tripCalendar = null, tripCreationPanels = emptyList(), tripPublicProfilePhase = null,
            query = spotQueries[route].orEmpty(), feedback = null, detail = ReadState(), spotScopeLocation = ReadState(), quest = if (route.destination == Destination.QUEST) ReadState(invitedQuest) else it.quest,
            questSpots = if (route.destination == Destination.QUEST) emptyMap() else it.questSpots, itinerary = ReadState(),
            reloadingVisitDay = null, confirmedPublication = null, editingRegistration = false,
            distribution = ReadState(), shareLink = ReadState(), linkIndicator = ReadState(),
            versionHistory = VersionHistoryState(page = if (route.isVersionHistory && it.route.isVersionHistory &&
                route.id == it.route.id) it.versionHistory.page else 1),
            trip = ReadState(invitedTrip?.access?.takeIf { invitedTrip.offer == null && it.role == TripCallerRole.INVITEE }),
            plan = ReadState(), members = ReadState(),
            openTrip = invitedTrip?.offer?.let { offer -> ReadState(offer) } ?: it.openTrip.takeIf { previous -> route.destination == Destination.APPLICATION &&
                it.route.destination == Destination.APPLY && previous.value?.applicationId == route.id } ?: ReadState(),
            openTripStops = ReadState(), application = ReadState(), notice = ReadState(), notification = ReadState(), noticeDocument = ReadState(), ownerModeration = ReadState(), appealDraft = appeal, appealReceiptId = null, tripTimezone = null,
            applicationOffers = ReadState(),
            applications = if (route.destination == Destination.APPLICATIONS || route.destination == Destination.TRIP_APPLICATIONS)
                ReadState() else it.applications,
            tripRecovery = ReadState(), tripFormBanner = null, tripAction = null, createdOpenTripId = null, applicationStatusTripId = null,
            media = ReadState(), mediaPartial = false,
            firstDayRetry = null, itineraryDraft = ReadState(), planSpot = ReadState(), pendingStop = ReadState(), applicationDraft = ReadState(),
            applicationEditor = if (route.destination == Destination.APPLY) ApplicationEditor() else it.applicationEditor,
            pendingPublication = ReadState(), isSpotSaved = ReadState(), publicPlan = ReadState(), publicProfile = ReadState(),
            publicProgress = ReadState(), publicPlans = if (route.destination == Destination.PUBLIC_PROFILE) ReadState() else it.publicPlans,
            publicBadges = ReadState(), profilePlans = ReadState(), profileSpots = ReadState(),
            group = ReadState(), groupMembers = ReadState(), groupInvitation = ReadState(),
            groupManagementDraft = if (route.isQuestGroupManagement && it.groupManagementDraft.groupId != route.id) QuestGroupManagementDraft(route.id) else it.groupManagementDraft,
            groupInvitations = if (route.destination in setOf(Destination.QUEST_GROUP_INVITATION, Destination.QUEST_GROUP_RECOVERY)) it.groupInvitations else ReadState(),
            groupInvitationsAppending = false, groupInvitationsAppendFailure = null,
            regionPickerOpen = false, locationBrowser = ReadState(), locationContent = LocationContentState()) }
        if (invitedQuest != null) {
            invitedQuest.steps.mapNotNull { it.spotId }.distinct().forEach(::loadQuestSpot)
            return
        }
        if (invitedTrip?.offer != null) {
            fetch("openTripStops", { it.openTripStops }, { s, r -> s.copy(openTripStops = r) }) {
                runtime.trips.openTripStops(route.id)
            }
            return
        }
        // The recipient detail is the authorized private reader. It grants no member or working-plan reads.
        if (invitedTrip?.access?.role == TripCallerRole.INVITEE) return
        // A resume already read this exact participation. Restores, explicit refresh and Back still revalidate.
        if (route.destination != Destination.QUEST_PROGRESS || route.id != loadedParticipationId) refresh()
    }
    fun tab(destination: Destination) = selectTab(destination, null)
    private fun selectTab(destination: Destination, publication: ConfirmedPublication?, followingFromProfile: Boolean = false) {
        if (!state.value.identityRestored || state.value.intro == null || state.value.showIntro || !state.value.identity.signedIn) { requireLogin(); return }
        if (state.value.busy) return
        reads.values.forEach(Job::cancel); reads.clear()
        closeSpotComments()
        if (publication != null) discoveryQueries.remove(DiscoverySearchOrigin(TravelerRoute(Destination.COMMUNITY), 0))
        mutable.update { it.copy(tab = destination, stack = listOf(TravelerRoute(destination)), createdOpenTripId = null,
            confirmedPublication = publication, editingRegistration = false,
            communityTab = if (publication != null) 0 else it.communityTab, followingFromProfile = followingFromProfile,
            discoveryFilters = if (publication != null) it.discoveryFilters - "community:0" else it.discoveryFilters,
            nearbyQuests = null, regionPickerOpen = false, applicationStatusTripId = null, applicationEditor = ApplicationEditor(), applicationDraft = ReadState(), appealDraft = null, appealReceiptId = null, query = spotQueries[TravelerRoute(destination)].orEmpty(),
            marketDraft = null, discoveryLocationPickerOpen = false, discoveryDatesOpen = false,
            tripCalendar = null, tripCreationPanels = emptyList(), tripPublicProfilePhase = null,
            writeFailure = null, saved = false, feedback = null, shareLink = ReadState()) }
        refresh()
    }
    fun showVisitorApplicationStatus() = mutable.update { current ->
        val trip = current.tripWithoutApplication
        if (current.busy || trip == null || current.identity.generation != runtime.identity.generation) current
        else current.copy(applicationStatusTripId = trip.id)
    }

    fun showCopiedDay(copy: CopiedDay?) {
        mutable.update { current ->
            val route = current.route
            val existing = route.dayCopy
            if (current.busy || route.destination != Destination.ITINERARY || existing == null ||
                (copy != null && copy != existing.copy(overview = copy.overview))) current
            else current.copy(stack = current.stack.dropLast(1) + route.copy(dayCopy = copy))
        }
    }

    fun back() {
        if (state.value.showOpenTripReceipt && state.value.tripAction == null && !state.value.busy) {
            mutable.update { current ->
                if (!current.showOpenTripReceipt || current.tripAction != null || current.busy) current
                else current.copy(createdOpenTripId = null, stack = current.stack.dropLast(1) +
                    current.route.copy(tripArrival = TripArrival.ORGANIZER))
            }
            state.value.organizerOverview?.let { loadOrganizerPublication(it) }
            return
        }
        if (state.value.submittedAppeal != null) {
            mutable.update { it.copy(appealReceiptId = null) }
            return
        }
        if (state.value.groupArchive != null) {
            mutable.update { it.copy(groupArchiveId = null) }
            return
        }
        if (state.value.regionPickerOpen) {
            mutable.update { it.copy(regionPickerOpen = false) }
            return
        }
        if (state.value.route.extra == QuestInvitationSent && state.value.isSentGroupInvitation) {
            returnToSendingGroup()
            return
        }
        if (state.value.route.groupChange != null) {
            closeGroupChange(openTransferredGroup = false)
            return
        }
        if (state.value.route.destination == Destination.INVITATIONS && state.value.inviteRecipient != null) {
            if (!state.value.busy) mutable.update { it.copy(inviteRecipient = null) }
            return
        }
        state.value.applicationStatusTrip?.let { trip ->
            mutable.update { it.copy(applicationStatusTripId = null) }
            if (trip.canApply) return
            // A restricted application cannot return to a form. Keep an existing agenda when possible.
            if (state.value.stack.dropLast(1).lastOrNull()?.destination != Destination.OPEN_TRIPS) {
                tab(Destination.OPEN_TRIPS)
                return
            }
        }
        if (state.value.spotSaveReview?.retry == true) {
            mutable.update { it.copy(spotSaveReview = null) }
            return
        }
        if (state.value.spotSaveReview != null) {
            mutable.update { it.copy(spotSaveReview = null, unknownOutcome = false, writeFailure = null) }
        }
        val nearby = state.value.nearbyQuests
        if (state.value.route.destination == Destination.QUESTS && nearby != null) {
            showNearbyStep(if (nearby.step == NearbyStep.OPTIONS || nearby.hasMatches) null else NearbyStep.OPTIONS)
            return
        }
        if (state.value.route.destination == Destination.VERIFY && state.value.verificationStep != VerificationStep.INPUT) {
            if (state.value.verificationResendFailed) correctVerificationEmail() else reviewVerificationResend(false)
            return
        }
        if (state.value.loginRejected || state.value.passwordChanged) {
            mutable.update { it.copy(passwordLogin = PasswordLoginPhase.REVIEWED) }
            return
        }
        if (state.value.route.communityPage != CommunityPage.FEED) { closeCommunityList(); return }
        if (state.value.route.destination == Destination.APPLY && state.value.applicationEditor.review != null) {
            if (!state.value.busy) mutable.update { it.copy(applicationEditor = it.applicationEditor.copy(review = null)) }
            return
        }
        if (state.value.route.destination == Destination.OWNER_MODERATION && state.value.appealDraft != null) {
            if (!state.value.busy) mutable.update { it.copy(appealDraft = null, appealReceiptId = null, writeFailure = null, unknownOutcome = false) }
            return
        }
        if (state.value.route.destination == Destination.QUESTS && state.value.route.extra !in setOf(QuestParticipationList, GroupQuestPicker) &&
            state.value.questBrowse.taken) {
            questCollection(false)
            return
        }
        if (state.value.tripAction != null && !state.value.busy) { closeTripAction(); return }
        if (state.value.route.destination in setOf(Destination.PROFILE_EDIT, Destination.PROFILE_INTERESTS,
                Destination.PROFILE_EMERGENCY, Destination.PROFILE_PREFERENCES) && state.value.writeFailure != null) {
            dismissProfileResult(); return
        }
        if (state.value.route.destination == Destination.REGISTER && state.value.registrationDocument != null) {
            registrationDocument(null); return
        }
        if (state.value.discoveryLocationPickerOpen) { closeDiscoveryLocations(); return }
        if (state.value.discoveryDatesOpen) { closeDiscoveryDates(); return }
        if (state.value.marketDraft != null) { mutable.update { it.copy(marketDraft = null) }; return }
        if (state.value.tripCalendar != null) { tripCalendar(null); return }
        if (state.value.editingRegistration) {
            mutable.update { it.copy(editingRegistration = false) }
            return
        }
        if (state.value.tripCreationPanel != null && !state.value.busy) {
            mutable.update {
                when {
                    it.tripCreationPanel == TripCreationPanel.REVIEW && it.writeFailure?.tripDescriptionChanged == true ->
                        it.copy(tripCreationPanels = it.tripCreationPanels.dropLast(1), writeFailure = null, writeFailureJournal = null)
                    it.tripCreationPanel != TripCreationPanel.PUBLIC_PROFILE -> it.copy(tripCreationPanels = it.tripCreationPanels.dropLast(1))
                    it.tripPublicProfilePhase == TripPublicProfilePhase.CONFIRM ->
                        it.copy(tripPublicProfilePhase = TripPublicProfilePhase.REQUIRED, writeFailure = null)
                    else -> it.copy(tripCreationPanels = it.tripCreationPanels.dropLast(1), tripPublicProfilePhase = null, writeFailure = null)
                }
            }
            return
        }
        if (state.value.route.destination == Destination.PASSPORT &&
            (state.value.passportContent.expandedQr || state.value.passportContent.badgeId != null)) {
            closePassportDetail(); return
        }
        if (state.value.route.destination == Destination.PASSPORT && state.value.passportContent.completed) {
            passportCompleted(false); return
        }
        if (state.value.spotContent.report.open) { closeSpotReport(); return }
        if (state.value.questBrowse.pickerOpen) { closeQuestLocationPicker(); return }
        val discussion = state.value.spotContent.comments
        if (discussion.open && discussion.scope?.route == state.value.route && !state.value.busy) { dismissDiscussion(); return }
        if (state.value.busy) return
        reads.remove("invitation-target")?.cancel()
        if (state.value.invitationLink != ReadState<InvitationReader>()) mutable.update { it.copy(invitationLink = ReadState()) }
        val current = state.value
        if (current.sessionExpiry != null && current.route.destination == Destination.LOGIN) {
            acknowledgeExpiredSession()
            return
        }
        if (current.route.destination == Destination.LOGIN && current.stack.size == 1) return
        val previous = current.stack.dropLast(1).lastOrNull()
        if (current.route.destination == Destination.PROFILE_SECURITY && current.route.extra == "google" &&
            current.security.value?.googleConnected == true) {
            val settings = current.stack.indexOfLast { it.destination == Destination.PROFILE_SETTINGS }
            if (settings >= 0) {
                mutable.update { it.copy(stack = current.stack.take(settings + 1)) }
                return
            }
        }
        if (current.route.destination == Destination.ITINERARY && current.route.dayCopy != null) {
            val copy = current.route.dayCopy
            val detail = current.itinerary.value
            val canSummarize = copy != null && !copy.overview && detail != null && detail.itinerary.id == current.route.id &&
                detail.itinerary.visibility == "private" && copy.matches(detail) && current.itinerary.failure == null &&
                !current.itineraryMutationRecovery.required && !current.unknownOutcome
            showCopiedDay(if (canSummarize) copy.copy(overview = true) else null)
            return
        }
        val backToCopy = previous?.destination == Destination.ITINERARY && previous.id == current.route.id &&
            previous.copiedFrom != null && previous.copiedFrom == current.route.copiedFrom &&
            previous.extra == "copy-summary" && current.route.extra == "copy-private"
        if (current.route.destination == Destination.ITINERARY && !backToCopy && previous?.destination !in setOf(Destination.OWNER_MODERATION, Destination.TRIP) &&
            !(previous?.destination == Destination.DETAIL && previous.extra == CatalogKind.SPOT.name)) {
            mutable.update { it.copy(stack = listOf(TravelerRoute(it.tab), TravelerRoute(Destination.ITINERARIES)),
                writeFailure = null, saved = false, feedback = null) }
        } else if (current.stack.size > 1) mutable.update { it.copy(stack = it.stack.dropLast(1), createdOpenTripId = null, writeFailure = null, saved = false, feedback = null,
            applicationEditor = if (current.route.destination == Destination.APPLY) ApplicationEditor() else it.applicationEditor,
            versionHistory = if (current.route.isVersionHistory) VersionHistoryState(
                page = if (previous?.isVersionHistory == true) current.versionHistory.page else 1) else it.versionHistory,
            shareLink = if (current.route.destination == Destination.SHARE_LINK) ReadState() else it.shareLink) }
        else if (current.followingFromProfile && current.tab == Destination.COMMUNITY && current.communityTab == FollowingTab) {
            tab(Destination.PROFILE)
            return
        } else if (current.tab != Destination.HOME) tab(Destination.HOME)
        if (state.value.route.retainsSpotQuery) mutable.update { it.copy(query = spotQueries[it.route].orEmpty()) }
        else if (state.value.discoverySearchOrigin != null)
            mutable.update { it.copy(query = discoveryQueries[it.discoverySearchOrigin].orEmpty()) }
        else if (state.value.route.destination == Destination.COUNTRIES ||
            state.value.route.destination == Destination.CATALOG && state.value.route.extra == CatalogKind.LOCATION.name)
            mutable.update { it.copy(query = locationQueries[it.route].orEmpty()) }
        val returned = state.value.route
        if (returned.destination == Destination.TRIP_FORM && returned != current.route) {
            tripPlanner.takeReviewReturn(returned.operationKey)?.let { draft ->
                mutable.update { it.copy(tripCreationPanels = listOf(TripCreationPanel.REVIEW), tripFormBanner = draft.banner) }
            }
        }
        val returningToInvitations = current.route.destination == Destination.QUEST_GROUP_INVITATION &&
            state.value.route.destination == Destination.QUEST_GROUP_INVITATIONS &&
            state.value.route == groupInvitationsRoute && state.value.groupInvitations.value != null
        // Revalidate the first page in place. Avoid replacing a paginated directory with page one on Back.
        val returningToSpots = returned.isSpotDirectory && current.route.destination == Destination.DETAIL &&
            current.route.extra == CatalogKind.SPOT.name && current.catalog.value != null &&
            !current.catalog.loading && current.catalog.failure == null && !current.areaCategories.loading
        when {
            returningToInvitations -> Unit
            returningToSpots -> if (current.catalog.value?.page == 1) catalog(keepContent = true)
            else -> refresh()
        }
    }
    private var pausedProfile: Pair<Long, TravelerRoute>? = null

    fun pausePublicProfile() {
        val s = state.value
        if (s.route.destination != Destination.PUBLIC_PROFILE || !s.identity.signedIn) return
        pausedProfile = s.identity.generation to s.route
        friends?.bind(null)
        listOf("publicProfile", "profilePlans", "profileSpots", "publicProgress", "publicBadges")
            .forEach { reads.remove(it)?.cancel() }
        mutable.update { it.copy(publicProfile = ReadState(loading = true), publicProgress = ReadState(),
            publicBadges = ReadState(), profilePlans = ReadState(), profileSpots = ReadState()) }
    }

    fun resumePublicProfile(): Boolean {
        val paused = pausedProfile ?: return false
        pausedProfile = null
        val s = state.value
        if (paused.second != s.route || paused.first != runtime.identity.generation ||
            paused.first != s.identity.generation || !s.identity.signedIn) return false
        loadPublicProfile(s.route.id)
        return true
    }

    fun background() {
        friends?.bind(null)
        reads.remove("nearby-quests")?.cancel()
        if (state.value.nearbyQuests != null) {
            reads.remove("quest")?.cancel()
            mutable.update {
                val concealed = it.route.destination == Destination.QUEST && it.route.extra == NearbyQuestReader
                it.copy(nearbyQuests = null, stack = if (concealed && it.stack.size > 1) it.stack.dropLast(1) else it.stack,
                    quest = if (concealed) ReadState() else it.quest, questSpots = if (concealed) emptyMap() else it.questSpots)
            }
        }
        reads.remove(DEVICE_LOCATION_READ)?.cancel()
        deviceLocationVersion++
        mutable.update { it.copy(deviceLocation = it.deviceLocation.copy(locating = false,
            location = it.deviceLocation.location.copy(loading = false))) }
        viewModelScope.launch(worker) { runtime.identity.background() }
    }
    fun clearFeedback() { mutable.update { it.copy(feedback = null, saved = false) } }
    fun refreshAfterWriteFailure() {
        val current = state.value
        if (current.busy || (current.writeFailure?.retryAtMillis ?: 0) > now()) return
        if (!current.unknownOutcome && !current.itineraryMutationRecovery.required &&
            !current.tripMutationRecovery.required && !current.questGroupMutationRecovery.required)
            mutable.update { it.copy(writeFailure = null, writeFailureJournal = null) }
        refresh()
    }

    fun passportCompleted(value: Boolean) { mutable.update { it.copy(passportContent = it.passportContent.copy(completed = value)) } }
    fun expandPassportQr() {
        val current = state.value
        if (current.profile.failure == null && !current.profile.loading && !current.identity.busy &&
            current.profile.value?.username?.isNotBlank() == true && current.identity.passport != null)
            mutable.update { it.copy(passportContent = it.passportContent.copy(expandedQr = true, badgeId = null)) }
    }
    fun focusPassportBadge(id: String) {
        if (state.value.identity.passport?.badges?.any { it.id == id } == true)
            mutable.update { it.copy(passportContent = it.passportContent.copy(badgeId = id, expandedQr = false)) }
    }
    fun closePassportDetail() { mutable.update { it.copy(passportContent = it.passportContent.copy(expandedQr = false, badgeId = null)) } }
    fun profileCoverConfirmed(generation: Long, owner: PersonalProfile) {
        val current = state.value
        if (generation != runtime.identity.generation || generation != current.identity.generation ||
            current.route.destination != Destination.PROFILE || owner.username != current.profile.value?.username) return
        reads.remove("profile")?.cancel()
        reads.remove("passport-profile")?.cancel()
        mutable.update { it.copy(profile = ReadState(owner), publicProfile = ReadState()) }
    }

    fun refreshPassportIdentity() = fetch("passport-profile", { it.profile }, { s, r -> s.copy(profile = r) }) { runtime.account.profile() }

    /** Wait for this reload and any follow-up reads it starts, not unrelated work such as GPS. */
    suspend fun refreshContent() {
        val current = state.value
        if (!current.canRefreshContent() || current.identity.generation != runtime.identity.generation) return
        val previous = reads.values.toSet()
        val friendsRead = friends?.refreshVisible(current.friendSource())
        refreshRoute(keepContent = true)
        friendsRead?.join()
        while (state.value.route == current.route && runtime.identity.generation == current.identity.generation) {
            val pending = reads.values.filter { it !in previous && it.isActive }
            if (pending.isEmpty()) break
            pending.joinAll()
        }
    }

    fun refresh() {
        val link = state.value.invitationLink
        if (link.loading || (link.failure != null && link.failure.retryAtMillis <= now())) {
            reads.remove("invitation-target")?.cancel()
            mutable.update { it.copy(invitationLink = ReadState()) }
        }
        refreshRoute(keepContent = false)
    }

    private fun refreshRoute(keepContent: Boolean) {
        if (!state.value.identityRestored || state.value.intro == null || state.value.showIntro) return
        if (!state.value.identity.signedIn && !state.value.route.destination.isAuthenticationScreen()) { requireLogin(); return }
        val route = state.value.route
        when (route.destination) {
            Destination.READER_REPORT -> {
                if (state.value.itineraryReport.id != route.id) mutable.update { it.copy(itineraryReport =
                    itineraryReports[runtime.identity.generation to route.id] ?: ItineraryReportState(route.id)) }
                fetch("itinerary-report-preview", { it.itineraryReport.preview }, { old, r -> old.copy(itineraryReport = old.itineraryReport.copy(preview = r)) }) {
                    val result = runtime.moderation?.itineraryPreview(route.id) ?: CatalogResult.HttpError(503)
                    when {
                        result !is CatalogResult.Ready -> result
                        result.value.id != route.id -> CatalogResult.InvalidResponse
                        route.extra == "curated" -> CatalogResult.Ready(result.value.localizedCurated(language))
                        else -> result
                    }
                }
            }
            Destination.HOME -> home()
            Destination.PROFILE -> {
                mutable.update { it.copy(profileTotals = ReadState()) }
                fetch("profile", { it.profile }, { s, r -> s.copy(profile = r) }, ready = { owner ->
                    owner.profileId?.takeIf(String::isNotBlank)?.let { loadProfileTotals(it) }
                }) { runtime.account.profile() }
                loadSaved(summary = true)
            }
            Destination.PROFILE_SETTINGS -> Unit
            Destination.PROFILE_EDIT -> {
                fetch("interests", { it.interests }, { s, r -> s.copy(interests = r) }) { runtime.account.interests(language) }
                fetch("profile", { it.profile }, { s, r -> s.copy(profile = r) }) { runtime.account.profile() }
                fetch("nationalities", { it.nationalities }, { s, r -> s.copy(nationalities = r) }) { runtime.account.nationalities(language) }
            }
            Destination.PROFILE_INTERESTS -> fetch("interests", { it.interests }, { s, r -> s.copy(interests = r) }) { runtime.account.interests(language) }
            Destination.PROFILE_SECURITY -> loadProfileSecurity()
            Destination.PROFILE_EMERGENCY, Destination.PROFILE_PREFERENCES -> {
                if (route.destination == Destination.PROFILE_PREFERENCES) {
                    fetch("preferences", { it.preferences }, { s, r -> s.copy(preferences = r) }) {
                        runtime.settings?.load() ?: CatalogResult.HttpError(503)
                    }
                }
                fetch("emergency", { it.emergency }, { s, r -> s.copy(emergency = r) }) { runtime.account.emergencyContact() }
                fetch("nationalities", { it.nationalities }, { s, r -> s.copy(nationalities = r) }) { runtime.account.nationalities(language) }
            }
            Destination.COMMUNITY -> {
                if (state.value.profile.value == null) fetch("profile", { it.profile }, { s, r -> s.copy(profile = r) }) { runtime.account.profile() }
                when (state.value.communityTab) {
                    0 -> publicPlans(keepContent = keepContent)
                    1 -> loadOpenTrips(keepContent = keepContent)
                    FollowingTab -> Unit
                    else -> catalog(keepContent = keepContent)
                }
            }
            Destination.EXPLORER, Destination.ADD_SPOT -> catalog(keepContent = keepContent)
            Destination.CATALOG -> if (route.extra == CatalogKind.LOCATION.name) loadLocationBrowser() else {
                catalog(keepContent = keepContent)
                if (route.isSpotDirectory) loadAreaCategories()
                if (route.extra == CatalogKind.SPOT.name && route.locationContextId.isNotBlank())
                    fetch("spot-scope", { it.spotScopeLocation }, { s, r -> s.copy(spotScopeLocation = r) }) {
                        runtime.catalog.detail(CatalogEntry(route.locationContextId, route.locationContextId, "", null, CatalogKind.LOCATION, null), language)
                    }
            }
            Destination.COUNTRIES -> fetch("locationCountries", { it.locationCountries }, { s, r -> s.copy(locationCountries = r) }) { locationCountries() }
            Destination.DETAIL -> {
                fetch("detail", { it.detail }, { s, r -> s.copy(detail = r) }, ready = { entry ->
                    if (entry.kind == CatalogKind.LOCATION && entry.locationLevel in setOf("city", "district")) {
                        loadLocationChildren(entry.id)
                    }
                    if (entry.kind == CatalogKind.SPOT) {
                        canonicalPublicReaderIdentity(entry.id, entry.slug)
                        loadSpotContent(entry)
                        if (state.value.identity.signedIn) readSavedStatus(entry.id)
                    }
                }) {
                runtime.catalog.detail(CatalogEntry(route.id, route.slug.ifBlank { route.id }, "", null,
                    CatalogKind.entries.firstOrNull { it.name == route.extra } ?: CatalogKind.SPOT, null), language) }
                if (route.extra == CatalogKind.LOCATION.name) loadLocationContent(route.id)
            }
            Destination.QUESTS -> if (route.extra == GroupQuestPicker) loadGroupChoices()
                else { initializeQuestCatalog(); loadQuestCatalog(); loadQuestFilterLocation() }
            Destination.QUEST_FILTER -> loadQuestFilterLocation()
            Destination.QUEST -> fetch("quest", { it.quest }, { s, r -> s.copy(quest = r, rejectedQuestAdmission = null) }, ready = { quest ->
                canonicalPublicReaderIdentity(quest.card.id, quest.card.slug)
                if (route.extra != NearbyQuestReader) mutable.update { old ->
                    val fromCatalog = old.stack.dropLast(1).lastOrNull()?.destination == Destination.QUESTS
                    if (fromCatalog && old.route.destination == Destination.QUEST &&
                        old.quests.value?.items?.any { it.id == quest.card.id && it.card.slug == quest.card.slug } == true)
                        old.copy(questBrowse = old.questBrowse.withActivities(quest)) else old
                }
                quest.steps.mapNotNull { it.spotId }.distinct().forEach(::loadQuestSpot)
            }) {
                // A canonical route pins the original ID but both readers still require the slug.
                // A reassigned slug must not switch the current Quest on Back or refresh.
                val slug = route.slug.ifBlank { route.id }
                val expectedId = route.invitedQuestId ?: route.id.takeIf { route.slug.isNotBlank() && it != slug }
                when {
                    slug.isBlank() || route.invitedQuestId != null && route.slug.isBlank() -> CatalogResult.HttpError(404)
                    else -> {
                        val result = if (route.extra == NearbyQuestReader) runtime.identity.revealedQuest(slug)
                            else runtime.identity.quest(slug)
                        if (result is CatalogResult.Ready && (result.value.card.slug != slug ||
                                expectedId != null && result.value.card.id != expectedId)) CatalogResult.HttpError(404)
                        else result
                    }
                }
            }
            Destination.PASSPORT -> {
                refreshPassportIdentity()
                reads.remove("passport")?.cancel()
                reads["passport"] = viewModelScope.launch(worker) { runtime.identity.passport() }
            }
            Destination.QUEST_PROGRESS -> identityAction { runtime.identity.continueQuest(route.id) }
            Destination.QUEST_ACTIVITY -> if (route.extra.isNotBlank()) identityAction {
                if (state.value.identity.running?.id != route.extra) runtime.identity.continueQuest(route.extra)
                val running = runtime.identity.view.first().running
                if (running?.id == route.extra && running.status != "expired" && running.executionStatus != "suspended") {
                    runtime.identity.activity(route.id)
                }
            }
            Destination.ITINERARIES, Destination.PICK_PLAN -> {
                fetch("itineraries", { it.itineraries }, { s, r -> s.copy(itineraries = r) }) { runtime.itineraries.mine() }
                fetch("pendingStop", { it.pendingStop }, { s, r -> s.copy(pendingStop = r) }) { runtime.itineraries.pendingStop() }
                if (route.destination == Destination.PICK_PLAN) {
                    loadPlanSpot(route.extra, route.slug)
                    if (route.id.isNotBlank()) loadItinerary(route.id)
                }
            }
            Destination.ITINERARY, Destination.STOP_FORM -> loadItinerary(route.id)
            Destination.ITINERARY_FORM -> if (route.id.isNotBlank()) { loadItinerary(route.id); loadMedia(false) }
                else {
                    fetch("itineraryDraft", { it.itineraryDraft }, { s, r -> s.copy(itineraryDraft = r) }) { runtime.itineraries.pendingDraft() }
                    if (route.extra.isNotBlank()) loadPlanSpot(route.extra, route.slug)
                }
            Destination.SHARE, Destination.PUBLICATION -> if (route.isVersionHistory) {
                loadVersionHistory()
            } else {
                loadItinerary(route.id)
                if (route.destination == Destination.PUBLICATION) {
                    loadMedia(false)
                    if (state.value.profile.value == null)
                        fetch("profile", { it.profile }, { s, r -> s.copy(profile = r) }) { runtime.account.profile() }
                }
                loadDistribution(route.id)
                fetch("pendingPublication", { it.pendingPublication }, { s, r -> s.copy(pendingPublication = r) }) { runtime.distribution.pendingPublication(route.id) }
            }
            Destination.SHARE_LINK -> loadShareLink(route.id)
            Destination.TRIPS -> {
                mutable.update { it.copy(profileTotals = ReadState()) }
                loadMyTrips()
                loadRecipientInvitations()
            }
            Destination.TRIP -> {
                fetch("trip", { it.trip }, { s, r -> s.copy(trip = r) }, ready = { trip ->
                    if (route.extra == "review-leave" && state.value.route == route && trip.id == route.id) {
                        mutable.update { it.copy(stack = it.stack.dropLast(1) + route.copy(extra = "")) }
                        requestTripLifecycle(TripLifecycleAction.LEAVE, fromApprovedApplication = true)
                    }
                    if (trip.id != route.id) return@fetch
                    if (trip.role != TripCallerRole.INVITEE) {
                        fetch("plan", { ReadState() }, { s, r -> s.copy(plan = r) }) readPlan@{
                            val plan = runtime.trips.workingPlan(route.id)
                            if (plan is CatalogResult.Ready) {
                                if (plan.value.itineraryId.isNotEmpty() && plan.value.itineraryId != trip.workingItineraryId)
                                    return@readPlan CatalogResult.InvalidResponse
                                hydrate(plan.value.stops)
                            }
                            plan
                        }
                        fetch("members", { ReadState() }, { s, r -> s.copy(members = r) }) { runtime.trips.members(route.id) }
                        if (trip.role == TripCallerRole.ORGANIZER && route.tripArrival == TripArrival.ORGANIZER &&
                            route.extra.isEmpty() && trip.status == TripStatus.ACTIVE && trip.participantCount == 0 &&
                            trip.capabilities?.visibility == TripVisibility.PRIVATE &&
                            trip.capabilities.schedule == OpenTripSchedule.UPCOMING) {
                            fetch("invitations", { ReadState() }, { s, r -> s.copy(invitations = r) }) {
                                runtime.trips.invitations(trip.id)
                            }
                        }
                        if (route.extra.isEmpty() && (route.tripArrival == TripArrival.ORGANIZER ||
                                (route.tripArrival == null && commentsAvailable))) {
                            loadOrganizerPublication(trip)
                        }
                        if (trip.role == TripCallerRole.PARTICIPANT && trip.status == TripStatus.ACTIVE &&
                            trip.capabilities?.visibility == TripVisibility.PUBLIC && route.tripArrival == null) {
                            fetch("openTrip", { ReadState() }, { s, r -> s.copy(openTrip = r) }) { runtime.trips.openTrip(route.id) }
                        }
                    } else mutable.update { it.copy(plan = ReadState(), members = ReadState()) }
                    if (trip.role == TripCallerRole.ORGANIZER) {
                        if (state.value.createdOpenTripId == trip.id && trip.capabilities?.registrationOpenAtRead == true) {
                            fetch("receipt-applications", { ReadState() }, { s, r -> s.copy(emptyApplicationsForReceipt = r) }) {
                                when (val result = runtime.trips.tripApplications(trip.id)) {
                                    is CatalogResult.Ready -> CatalogResult.Ready(
                                        result.value.items.isEmpty() && result.value.nextCursor == null)
                                    else -> result.failure()
                                }
                            }
                        }
                        loadMedia(true)
                    }
                }) {
                    val detail = runtime.trips.detail(route.id)
                    if (detail is CatalogResult.Ready && detail.value.id != route.id) CatalogResult.InvalidResponse else detail
                }
            }
            Destination.TRIP_FORM -> if (route.extra == "edit") {
                fetch("trip", { it.trip }, { s, r -> s.copy(trip = r) }) { runtime.trips.detail(route.id) }
                fetch("plan", { it.plan }, { s, r -> s.copy(plan = r) }) { runtime.trips.workingPlan(route.id) }
                fetch("tripRecovery", { it.tripRecovery }, { s, r -> s.copy(tripRecovery = r) }) {
                    when (val result = runtime.trips.pendingDraft(route.id, false)) {
                        is CatalogResult.Ready -> CatalogResult.Ready(TripCreationRecovery(result.value, null))
                        else -> result.failure()
                    }
                }
                loadMedia(true)
            } else if (route.id.isBlank()) {
                // A fresh route has no server itinerary or mutation recovery record yet.
                mutable.update { it.copy(tripRecovery = ReadState(TripCreationRecovery(null, null)), itinerary = ReadState()) }
            } else {
                loadItinerary(route.id)
                fetch("tripRecovery", { it.tripRecovery }, { s, r ->
                    val frozen = r.value?.let { it.draft != null || it.trip != null } == true
                    s.copy(tripRecovery = r, tripCreationPanels = if (frozen) emptyList() else s.tripCreationPanels)
                }) {
                    val draft = runtime.trips.pendingDraft(route.id, true)
                    if (draft !is CatalogResult.Ready) draft.failure()
                    else when (val trip = createdTrip(route)) {
                        is CatalogResult.Ready -> CatalogResult.Ready(TripCreationRecovery(draft.value.takeIf { trip.value == null }, trip.value))
                        else -> trip.failure()
                    }
                }
                viewModelScope.launch(worker) {
                    val result = runtime.itineraries.detail(route.id)
                    val spot = (result as? CatalogResult.Ready)?.value?.stops?.firstOrNull()
                    val detail = spot?.let { runtime.catalog.detail(CatalogEntry(it.spotId, it.spotId, it.label,
                        null, CatalogKind.SPOT, null), language) }
                    val timezone = (detail as? CatalogResult.Ready)?.value?.timezone
                    if (state.value.route == route) mutable.update { it.copy(tripTimezone = timezone) }
                }
            }
            Destination.MEMBERS -> {
                fetch("members", { it.members }, { s, r -> s.copy(members = r) }) { runtime.trips.members(route.id) }
                fetch("trip", { it.trip }, { s, r -> s.copy(trip = r) }) { runtime.trips.detail(route.id) }
            }
            Destination.INVITATIONS -> {
                if (route.id.isBlank()) {
                    if (!route.recipientDeclineConfirmed) loadRecipientInvitations()
                    if (route.extra.isBlank() && state.value.identity.signedIn) {
                        if (!route.pendingTripsOnly) {
                            if (state.value.profile.value?.profileId == null) refreshPassportIdentity()
                            loadGroupInboxPreview()
                        }
                        // The Home shortcut does not pass through the Open Trip catalog. Match one
                        // public batch by id and dates, independently of the user's agenda filters.
                        fetch("recipient-offers", { ReadState() }, { s, r -> s.copy(recipientOffers = r) }) {
                            runtime.trips.openTrips(OpenTripQuery(limit = 20))
                        }
                    }
                } else fetch("invitations", { it.invitations }, { s, r -> s.copy(invitations = r) }) { runtime.trips.invitations(route.id) }
                if (route.id.isNotBlank()) {
                    fetch("trip", { it.trip }, { s, r -> s.copy(trip = r) }) { runtime.trips.detail(route.id) }
                    fetch("members", { it.members }, { s, r -> s.copy(members = r) }) { runtime.trips.members(route.id) }
                }
            }
            Destination.OPEN_TRIPS -> {
                loadOpenTrips(keepContent = keepContent)
                if (route.id.isBlank() && state.value.identity.signedIn) loadRecipientInvitations()
            }
            Destination.APPLY -> if (route.extra == "form" && state.value.identity.signedIn) {
                if (state.value.profile.value == null) fetch("profile", { it.profile }, { s, r -> s.copy(profile = r) }) { runtime.account.profile() }
                fetch("applicationDraft", { it.applicationDraft }, { s, r ->
                    s.copy(applicationDraft = r, applicationEditor = if (r.value != s.applicationDraft.value)
                        s.applicationEditor.copy(review = null) else s.applicationEditor)
                }) { runtime.trips.pendingOpenTripApplication(route.id) }
            }
            Destination.APPLICATIONS, Destination.TRIP_APPLICATIONS -> {
                if (route.destination == Destination.TRIP_APPLICATIONS) {
                    fetch("trip", { it.trip }, { s, r -> s.copy(trip = r) }) { runtime.trips.detail(route.id) }
                }
                fetch("applications", { it.applications }, { s, r -> s.copy(applications = r,
                    applicationsForOrganizer = route.destination == Destination.TRIP_APPLICATIONS) }, ready = { page ->
                    // The Profile shortcut can bypass the market entirely. One public batch, no per-trip requests.
                    val market = state.value.openTrips
                    if (route.destination == Destination.APPLICATIONS && page.items.isNotEmpty() &&
                        (market.loading || market.failure != null || market.value == null)) {
                        fetch("application-offers", { ReadState() }, { s, r -> s.copy(applicationOffers = r) }) {
                            runtime.trips.openTrips(OpenTripQuery(limit = 20))
                        }
                    }
                }) {
                    if (route.destination == Destination.APPLICATIONS) runtime.trips.myTripApplications() else runtime.trips.tripApplications(route.id)
                }
            }
            Destination.APPLICATION -> fetch("application", { it.application }, { s, r -> s.copy(application = r) }, ready = { item ->
                if (item.id == route.id && item.tripId.isNotBlank() && item.viewer == TripApplicationViewer.ORGANIZER &&
                    item.status == TripApplicationStatus.PENDING) {
                    fetch("trip", { ReadState() }, { s, r -> s.copy(trip = r) }) { runtime.trips.detail(item.tripId) }
                } else if (state.value.approvedMembership != null) {
                    fetch("trip", { ReadState() }, { s, r -> s.copy(trip = r) }) { runtime.trips.detail(item.tripId) }
                    fetch("openTrip", { ReadState() }, { s, r -> s.copy(openTrip = r) }) { runtime.trips.openTrip(item.tripId) }
                } else if ((state.value.pendingOwnApplication || state.value.pastApplication?.status == TripApplicationStatus.REJECTED) &&
                    item.tripId.isNotBlank()) {
                    fetch("openTrip", { ReadState() }, { s, r -> s.copy(openTrip = r) }) { runtime.trips.openTrip(item.tripId) }
                }
            }) { runtime.trips.tripApplication(route.id) }
            Destination.NOTICE -> fetch("notice", { it.notice }, { s, r -> s.copy(notice = r) }) { runtime.trips.ownedTripNotice(route.id) }
            Destination.FRIENDS -> if (friends == null || FriendList.entries.none { it.name == route.extra }) tab(Destination.PROFILE)
            Destination.NOTIFICATIONS -> {
                loadNotifications()
                fetch("unread", { it.unread }, { s, r -> s.copy(unread = r) }) { runtime.notifications.unreadNotifications() }
            }
            Destination.NOTIFICATION_OPEN -> fetch("notification-open", { it.notification }, { s, r -> s.copy(notification = r) }, ready = ready@ { notice ->
                if (notice.id != route.id) {
                    mutable.update { it.copy(notification = ReadState(failure = ReadFailure(502))) }
                    return@ready
                }
                if (notice.isDiscussionNotice) {
                    val target = notice.discussionReader
                    if (route.checkingGroupInvitation || target == null || runtime.comments == null) {
                        mutable.update { it.copy(notification = ReadState(failure = ReadFailure(404, "TARGET_UNAVAILABLE"))) }
                    } else replace(target)
                    return@ready
                }
                if (notice.kind == ReconsentNoticeKind) {
                    val reader = notice.legalReader
                    if (route.checkingGroupInvitation || reader == null) {
                        mutable.update { it.copy(notification = ReadState(failure = ReadFailure(404, "TARGET_UNAVAILABLE"))) }
                    } else {
                        val preview = TravelerRoute(Destination.NOTIFICATION_DETAIL, route.id,
                            LegalNoticeOrigin, slug = reader.id + "/" + reader.slug)
                        mutable.update { it.copy(stack = it.stack.dropLast(1) + preview) }
                    }
                    return@ready
                }
                if (notice.friend != null) {
                    val target = notice.friend.routeOrNull()
                    if (friends?.notificationsAvailable != true || target == null || route.checkingGroupInvitation) {
                        mutable.update { it.copy(notification = ReadState(failure = ReadFailure(404, "TARGET_UNAVAILABLE"))) }
                    } else replace(target.copy(inboxId = route.id))
                    return@ready
                }
                val target = notificationRoute(notice.targetUrl)
                if (route.checkingGroupInvitation &&
                    (target?.destination != Destination.QUEST_GROUP_INVITATION || target.id != route.extra)) {
                    // Access may have changed since preview. Never follow a substituted target.
                    mutable.update { it.copy(notification = ReadState(failure = ReadFailure(404, "TARGET_UNAVAILABLE"))) }
                } else if (route.extra == PreviewInboxTarget && (target?.destination == Destination.QUEST_GROUP_INVITATION ||
                        notice.invitationTarget != null)) {
                    val detail = TravelerRoute(Destination.NOTIFICATION_DETAIL, route.id)
                    mutable.update { it.copy(stack = it.stack.dropLast(1) + detail) }
                } else if (target != null) replace(target.copy(inboxId = route.id))
                // A generic inbox preview is not proof that an authorized destination rendered.
                else if (notice.targetUrl == null) replace(TravelerRoute(Destination.NOTIFICATION_DETAIL, route.id))
                else mutable.update { it.copy(notification = ReadState(failure = ReadFailure(404, "TARGET_UNAVAILABLE"))) }
            }) { runtime.notifications.notification(route.id, language) }
            Destination.NOTIFICATION_DETAIL -> fetch("notification-detail", { it.notification }, { s, r -> s.copy(notification = r) }) {
                when (val result = runtime.notifications.notification(route.id, language)) {
                    is CatalogResult.Ready -> when {
                        result.value.id != route.id -> CatalogResult.HttpError(502)
                        route.extra == LegalNoticeOrigin && !route.matchesNotice(result.value) -> CatalogResult.HttpError(404)
                        else -> result
                    }
                    else -> result
                }
            }
            Destination.LEGAL -> if (route.extra == LegalNoticeOrigin) {
                val inboxId = route.inboxId ?: return
                fetch("notice-edition", { it.noticeDocument }, { s, r -> s.copy(noticeDocument = r) }) {
                    // A newer edition or consent on another device can supersede this item.
                    when (val item = runtime.notifications.notification(inboxId, language)) {
                        is CatalogResult.Ready -> if (item.value.legalReader != route) CatalogResult.HttpError(404)
                            else runtime.legalDocuments?.edition(route.id, route.slug, language) ?: CatalogResult.InvalidResponse
                        else -> item.failure()
                    }
                }
            }
            Destination.OWNER_MODERATION -> loadOwnerModeration()
            Destination.PUBLIC_PLAN -> {
                loadPublicPlan(route)
                if (state.value.profile.value == null)
                    fetch("profile", { it.profile }, { s, r -> s.copy(profile = r) }) { runtime.account.profile() }
            }
            Destination.PUBLIC_PROFILE -> loadPublicProfile(route.id)
            Destination.SAVED_SPOTS -> loadSaved()
            Destination.QUEST_GROUPS -> if (route.groupChange == null) loadGroups()
            Destination.QUEST_GROUP -> {
                fetch("group", { it.group }, { s, r -> s.copy(group = r) }) { runtime.questGroups.group(route.id, language) }
                fetch("groupMembers", { it.groupMembers }, { s, r -> s.copy(groupMembers = r) }) { runtime.questGroups.members(route.id, 1) }
                fetch("profile", { it.profile }, { s, r -> s.copy(profile = r) }) { runtime.account.profile() }
            }
            Destination.QUEST_GROUP_INVITATIONS -> loadGroupInvitations()
            Destination.QUEST_GROUP_RECOVERY -> Unit // Review is explicit; entering/refreshing never releases or replays.
            Destination.QUEST_GROUP_INVITATION -> {
                state.value.stack.getOrNull(state.value.stack.lastIndex - 1)?.takeIf {
                    it.destination == Destination.QUEST_GROUP_INVITATIONS && it.id.isNotBlank()
                }?.let { sent ->
                    fetch("group", { ReadState() }, { s, r -> s.copy(group = r) }) { runtime.questGroups.group(sent.id, language) }
                }
                fetch("groupInvitation", { it.groupInvitation }, { s, r -> s.copy(groupInvitation = r) }, ready = ::reconcileGroupInvitation) { runtime.questGroups.invitation(route.id, language) }
                fetch("profile", { it.profile }, { s, r -> s.copy(profile = r) }) { runtime.account.profile() }
            }
            Destination.REGISTER -> fetch("references", { it.references }, { s, r -> s.copy(references = r) }) {
                when (val r = runtime.registration.references(language)) {
                    is RegistrationResult.Ready -> CatalogResult.Ready(r.value)
                    is RegistrationResult.Failed -> CatalogResult.HttpError(r.status, r.retryAfterSeconds, r.code)
                }
            }
            else -> Unit
        }
        if (route.destination == Destination.APPLY) loadOpenTrip(route.id, includeStops = route.extra != "form")
    }

    fun openTrip(id: String) {
        open(TravelerRoute(Destination.APPLY, id, "reader"))
    }
    /** Called only for a validated public URL after session/intro recovery; it never submits an action. */
    fun openPublicLink(link: TravelerPublicLink): Boolean {
        val s = state.value
        if (!s.identityRestored || !s.identity.signedIn || s.identity.accountRecoveryRequired || s.busy ||
            s.unknownOutcome || s.tripMutationRecovery.required || s.itineraryMutationRecovery.required ||
            s.questGroupMutationRecovery.required) return false
        val route = when (val target = link.target) {
            is TravelerPublicTarget.OpenTrip -> TravelerRoute(Destination.APPLY, target.id, "reader")
            is TravelerPublicTarget.Spot -> {
                if (s.route.destination == Destination.DETAIL && s.route.extra == CatalogKind.SPOT.name &&
                    s.detail.value?.slug == target.slug && s.detail.failure == null) return true
                TravelerRoute(Destination.DETAIL, target.slug, CatalogKind.SPOT.name, slug = target.slug)
            }
            is TravelerPublicTarget.Quest -> {
                if (s.route.destination == Destination.QUEST && s.quest.value?.card?.slug == target.slug && s.quest.failure == null) return true
                TravelerRoute(Destination.QUEST, target.slug, slug = target.slug)
            }
            is TravelerPublicTarget.Profile -> TravelerRoute(Destination.PUBLIC_PROFILE, target.username)
            is TravelerPublicTarget.Publication -> TravelerRoute(Destination.PUBLIC_PLAN, target.slug)
        }
        if (s.route != route) open(route)
        return state.value.route == route
    }
    private fun canonicalPublicReaderIdentity(id: String, slug: String) {
        val route = state.value.route
        if (route.destination != Destination.QUEST &&
            !(route.destination == Destination.DETAIL && route.extra == CatalogKind.SPOT.name)) return
        if (id.isBlank() || route.id == id && route.slug == slug) return
        mutable.update { current -> if (current.route != route) current else current.copy(
            stack = current.stack.dropLast(1) + route.copy(id = id, slug = slug)) }
    }
    /** The member response does not say whether the itinerary description was published. */
    private fun loadOrganizerPublication(trip: TravelerTrip) {
        if (trip.role != TripCallerRole.ORGANIZER || trip.status != TripStatus.ACTIVE ||
            trip.capabilities?.visibility != TripVisibility.PUBLIC) return
        fetch("openTrip", { ReadState() }, { s, r -> s.copy(openTrip = r) }) {
            val result = runtime.trips.openTrip(trip.id)
            if (result is CatalogResult.Ready &&
                (result.value.id != trip.id || result.value.viewer != OpenTripViewer.ORGANIZER))
                CatalogResult.InvalidResponse else result
        }
    }

    private fun loadOpenTrip(id: String, includeStops: Boolean = true) {
        fetch("openTrip", { it.openTrip }, { s, r ->
            val editor = s.applicationEditor
            s.copy(openTrip = r, applicationEditor = if (editor.review != null && r.value != editor.review)
                editor.copy(review = null) else editor)
        }, ready = { trip ->
            val route = state.value.route
            if (trip.id == route.id && route.inboxId != null && route.discussionMessageId != null &&
                !state.value.spotContent.comments.open) openReaderComments(route.discussionMessageId)
        }) { runtime.trips.openTrip(id) }
        // Detail only. An absent private relationship (404) must not replace the public reader.
        if (includeStops && state.value.identity.signedIn) {
            fetch("openTripAccess", { it.openTripAccess }, { s, r -> s.copy(openTripAccess = r) }) {
                runtime.trips.detail(id)
            }
        }
        if (includeStops) fetch("openTripStops", { it.openTripStops }, { s, r -> s.copy(openTripStops = r) }) { runtime.trips.openTripStops(id) }
    }
    private fun loadItinerary(id: String) = fetch("itinerary", { it.itinerary }, { s, r ->
        s.copy(itinerary = r, reloadingVisitDay = null, linkIndicator = ReadState())
    }, ready = { detail ->
        val current = state.value
        val route = current.route
        if (current.identity.signedIn && route.id == id && detail.itinerary.id == id && detail.itinerary.isOwner &&
            !detail.itinerary.isCurated && ((route.destination == Destination.ITINERARY && route.extra.isBlank()) ||
                (route.destination == Destination.PUBLICATION && detail.itinerary.visibility == "public"))) {
            fetch("itinerary-link-indicator", { it.linkIndicator }, { s, r -> s.copy(linkIndicator = r) }) {
                when (val result = runtime.distribution.shareLink(id)) {
                    is CatalogResult.Ready -> {
                        val status = result.value
                        val active = if (status.pending == null) status.link?.active == true else null
                        CatalogResult.Ready(ItineraryLinkIndicator(id, active))
                    }
                    else -> result.failure()
                }
            }
        }
    }, routeKey = { route ->
        // Switching between the copy and its overview does not change the requested itinerary.
        if (route.destination == Destination.ITINERARY) route.copy(dayCopy = null) else route
    }) {
        runtime.itineraries.detail(id).also { if (it is CatalogResult.Ready) hydrate(it.value.stops) }
    }
    private fun hydrate(stops: List<OwnedStop>) {
        val route = state.value.route; val epoch = runtime.identity.generation
        viewModelScope.launch(worker) {
            stops.distinctBy { it.spotId }.chunked(4).forEach { group ->
                coroutineScope { group.map { stop -> async {
                    val result = runtime.catalog.detail(CatalogEntry(stop.spotId, stop.spotId, stop.label,
                        null, CatalogKind.SPOT, null), language)
                    if (result is CatalogResult.Ready && result.value.id == stop.spotId && result.value.kind == CatalogKind.SPOT &&
                        state.value.route == route && runtime.identity.generation == epoch)
                        mutable.update { it.copy(stopCards = it.stopCards + (stop.spotId to result.value)) }
                } }.awaitAll() }
            }
        }
    }
    private fun home() {
        HomeSection.entries.forEach(::loadHomeSection)
        if (state.value.identity.signedIn) {
            reads.remove("homeProgress")?.cancel()
            reads["homeProgress"] = viewModelScope.launch(worker) { runtime.identity.refreshPassportProgress() }
            fetch("profile", { it.profile }, { s, r -> s.copy(profile = r) }) { runtime.account.profile() }
            reads.remove("homeTripCover")?.cancel()
            fetch("trips", { it.trips }, { s, r ->
                val trip = r.value?.ongoingTrip()
                val details = s.home.ongoingDetails.takeIf {
                    trip?.capabilities?.visibility == TripVisibility.PUBLIC && trip.bannerPhoto?.url.isNullOrBlank() &&
                        trip.id == s.trips.value?.ongoingTrip()?.id
                } ?: ReadState()
                s.copy(trips = r, home = s.home.copy(ongoingDetails = details))
            }, ready = { items ->
                // Revalidate the public preview even when the same Trip is still in progress.
                val trip = items.ongoingTrip()
                if (trip?.capabilities?.visibility == TripVisibility.PUBLIC && trip.bannerPhoto?.url.isNullOrBlank()) {
                    fetch("homeTripCover", { it.home.ongoingDetails }, { s, r ->
                        s.copy(home = s.home.copy(ongoingDetails = r))
                    }) { runtime.trips.openTrip(trip.id) }
                }
            }) { runtime.trips.mine() }
            fetch("unread", { it.unread }, { s, r -> s.copy(unread = r) }) { runtime.notifications.unreadNotifications() }
        }
    }

    /** Retry just the failed section. Home previews never change marketplace filters or cursors. */
    fun loadHomeSection(section: HomeSection) {
        if (state.value.route.destination != Destination.HOME || !state.value.identity.signedIn) return
        when (section) {
            HomeSection.SPOTS -> {
                fetch("homeSpots", { it.home.spots }, { s, r -> s.copy(home = s.home.copy(spots = r)) }) {
                    runtime.catalog.discoverySpots(language)
                }
                loadHomeArea(state.value.deviceLocation.location.value?.catalogLocation?.id)
            }
            HomeSection.LOCATIONS -> fetch("homeLocations", { it.home.locations }, { s, r -> s.copy(home = s.home.copy(locations = r)) }) {
                runtime.catalog.topLocations(language, perPage = 4, citiesOnly = true)
            }
            HomeSection.COLLECTIONS -> fetch("homeCollections", { it.home.collections }, { s, r -> s.copy(home = s.home.copy(collections = r)) }) {
                runtime.catalog.collections(language, 6)
            }
            HomeSection.ARTICLES -> fetch("homeStories", { it.home.stories }, { s, r -> s.copy(home = s.home.copy(stories = r)) }) {
                runtime.catalog.stories(language, type = StoryType.ARTICLE, perPage = 1)
            }
            HomeSection.WEEKEND -> {
                val query = weekendQuery(now())
                if (state.value.home.weekendQuery != query) mutable.update {
                    it.copy(home = it.home.copy(weekendQuery = query, weekend = ReadState()))
                }
                fetch("homeWeekend", { it.home.weekend }, { s, r -> s.copy(home = s.home.copy(weekend = r)) }) {
                    runtime.trips.openTrips(query)
                }
            }
            HomeSection.ROUTES -> fetch("homeRoutes", { it.home.routes }, { s, r -> s.copy(home = s.home.copy(routes = r)) }) {
                runtime.catalog.curatedItineraries("", null, language, 1, oneDayOnly = true)
            }
        }
    }

    private fun loadHomeArea(id: String?) {
        if (state.value.route.destination != Destination.HOME) return
        if (state.value.home.areaId != id) {
            reads.remove("homeAreaSpots")?.cancel()
            mutable.update { it.copy(home = it.home.copy(areaId = id, areaSpots = ReadState())) }
        }
        if (id != null) fetch("homeAreaSpots", { it.home.areaSpots }, { s, r -> s.copy(home = s.home.copy(areaSpots = r)) }) {
            runtime.catalog.discoverySpots(language, locationId = id)
        }
    }

    /** Home and Profile share a foreground-only area. Only an explicit action may launch a native prompt. */
    fun locateDeviceArea(source: (suspend () -> GeoPoint?)?, status: () -> TravelerMapLocationStatus, requested: Boolean = false) {
        val initial = state.value
        if (!initial.identity.signedIn || !initial.route.destination.showsDeviceArea || reads[DEVICE_LOCATION_READ]?.isActive == true) return
        val current = status()
        if (source == null || current != TravelerMapLocationStatus.READY && !requested) {
            mutable.update { it.copy(deviceLocation = DeviceLocationState(current, checked = true)) }
            loadHomeArea(null)
            return
        }
        if ((initial.deviceLocation.location.failure?.retryAtMillis ?: 0) > now()) return
        val generation = runtime.identity.generation
        val version = ++deviceLocationVersion
        fun ownsRequest(): Boolean {
            val state = state.value
            return runtime.identity.generation == generation && version == deviceLocationVersion &&
                state.identity.signedIn && state.route.destination.showsDeviceArea
        }
        mutable.update { it.copy(deviceLocation = DeviceLocationState(current, locating = true, checked = true,
            location = it.deviceLocation.location.copy(loading = true, failure = null))) }
        reads[DEVICE_LOCATION_READ] = viewModelScope.launch {
            try {
                val point = source()
                ensureActive()
                if (!ownsRequest()) return@launch
                val result = if (point == null || status() != TravelerMapLocationStatus.READY) CatalogResult.Ready(null)
                    else withContext(worker) { runtime.catalog.deviceAdministrativeArea(point, language) }
                ensureActive()
                if (!ownsRequest()) return@launch
                val latestStatus = status()
                val area = if (latestStatus == TravelerMapLocationStatus.READY) ReadState<DeviceAdministrativeArea?>().result(result, now())
                    else ReadState()
                mutable.update { it.copy(deviceLocation = DeviceLocationState(latestStatus, checked = true, location = area)) }
                if (area.value?.catalogLocation?.id != state.value.home.areaId) loadHomeArea(area.value?.catalogLocation?.id)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                ensureActive()
                if (ownsRequest()) mutable.update { it.copy(deviceLocation = DeviceLocationState(status(), checked = true,
                    location = ReadState(failure = ReadFailure()))) }
            } finally {
                if (runtime.identity.generation == generation && version == deviceLocationVersion)
                    mutable.update { it.copy(deviceLocation = it.deviceLocation.copy(locating = false,
                        location = it.deviceLocation.location.copy(loading = false))) }
            }
        }
    }
    fun query(value: String) {
        if (state.value.route.destination == Destination.ADD_SPOT || state.value.route.isSpotDirectory) {
            reads.remove("catalog")?.cancel()
            mutable.update { it.copy(query = value, catalog = ReadState(loading = true)) }
        } else mutable.update { it.copy(query = value) }
        if (state.value.route.retainsSpotQuery) spotQueries[state.value.route] = value
        state.value.discoverySearchOrigin?.let { discoveryQueries[it] = value }
        if (state.value.route.destination == Destination.COUNTRIES ||
            state.value.route.destination == Destination.CATALOG && state.value.route.extra == CatalogKind.LOCATION.name)
            locationQueries[state.value.route] = value
        if (state.value.route.destination == Destination.CATALOG && state.value.route.extra == CatalogKind.LOCATION.name)
            reads.remove("locationBrowser")?.cancel()
        reads.remove("searchDelay")?.cancel()
        if (state.value.route.destination == Destination.COUNTRIES) return
        reads["searchDelay"] = viewModelScope.launch { delay(350)
            when {
                state.value.route.destination == Destination.OPEN_TRIPS || state.value.route.destination == Destination.COMMUNITY && state.value.communityTab == 1 -> loadOpenTrips()
                state.value.route.destination == Destination.COMMUNITY && state.value.communityTab == 0 -> publicPlans()
                state.value.route.destination == Destination.CATALOG && state.value.route.extra == CatalogKind.LOCATION.name -> loadLocationBrowser()
                else -> catalog()
            }
        }
    }
    fun submitSpotSearch() {
        if (state.value.route.destination != Destination.ADD_SPOT || state.value.busy) return
        val delayed = reads.remove("searchDelay")
        if (delayed?.isActive != true && state.value.catalog.loading) return
        delayed?.cancel()
        catalog()
    }

    fun loadAreaCategories() {
        val current = state.value
        if ((!current.route.isSpotArea && !current.route.isSpotDirectory) || current.busy) return
        fetch("area-categories", { it.areaCategories }, { s, result -> s.copy(areaCategories = result) }) {
            runtime.catalog.spotCategories(language)
        }
    }

    fun filterAreaSpots(selected: SpotCategory?) {
        val current = state.value
        if ((!current.route.isSpotArea && !current.route.isSpotDirectory) || current.busy || current.route.areaCategory == selected) return
        val options = current.areaCategories
        if (selected != null && (options.loading || options.failure != null || selected !in options.value.orEmpty())) return
        reads.remove("searchDelay")?.cancel()
        val route = current.route.copy(areaCategory = selected)
        if (route.isSpotDirectory) spotQueries[route] = current.query
        mutable.update { it.copy(stack = it.stack.dropLast(1) + route, catalog = ReadState()) }
        catalog()
    }

    private fun catalog(page: Int = 1, keepContent: Boolean = false) {
        val route = state.value.route; val query = state.value.query
        val byTitle = route.destination == Destination.COMMUNITY && state.value.discoveryFilter.feed.order == FeedOrder.TITLE
        val locationId = if (route.destination == Destination.COMMUNITY) state.value.discoveryFilter.locationId
            else route.id.takeIf { route.destination == Destination.CATALOG && it.isNotBlank() }
        val kind = if (route.destination == Destination.COMMUNITY) CatalogKind.ITINERARY
            else CatalogKind.entries.firstOrNull { it.name == route.extra } ?: CatalogKind.SPOT
        fetch("catalog", { if (page == 1 && !keepContent) ReadState() else it.catalog }, { s, r ->
            s.copy(catalog = if (page > 1 && r.value != null && s.catalog.value != null)
                r.copy(value = r.value.copy(items = (s.catalog.value.items + r.value.items).distinctBy { it.id })) else r) }) {
            if ((route.isSpotArea || route.isSpotDirectory) && route.areaCategory != null)
                runtime.catalog.searchSpotPage(if (route.isSpotArea) "" else query, locationId, language, page, route.areaCategory.slug)
            else if (kind == CatalogKind.ITINERARY) runtime.catalog.curatedItineraries(query, locationId, language, page, sortByTitle = byTitle)
            else if (query.isNotBlank() && kind == CatalogKind.SPOT && route.destination != Destination.EXPLORER)
                runtime.catalog.searchSpotPage(query, locationId, language, page)
            else if (query.isNotBlank()) when (val r = runtime.catalog.search(query, language)) {
                is CatalogResult.Ready -> CatalogResult.Ready(CatalogPage(r.value, 1, 1))
                else -> r.failure()
            } else runtime.catalog.browse(kind, language, page, storyType = if (kind == CatalogKind.STORY && locationId != null) StoryType.ARTICLE else null, locationId = locationId)
        }
    }

    fun spotScope(scoped: Boolean) {
        val current = state.value
        if (current.busy || current.route.destination != Destination.CATALOG || current.route.extra != CatalogKind.SPOT.name ||
            scoped && current.route.locationContextId.isBlank()) return
        val id = if (scoped) current.route.locationContextId else ""
        if (current.route.id == id) return
        reads.values.forEach(Job::cancel); reads.clear()
        val route = current.route.copy(id = id)
        spotQueries[route] = current.query
        mutable.update { it.copy(stack = it.stack.dropLast(1) + route, catalog = ReadState()) }
        refresh()
    }

    fun publicProfileTab(selection: String) {
        val current = state.value
        if (current.busy || current.route.destination != Destination.PUBLIC_PROFILE ||
            current.route.extra == "badge-gallery" || selection !in setOf("", "spots") || current.route.extra == selection) return
        mutable.update { it.copy(stack = it.stack.dropLast(1) + it.route.copy(extra = selection)) }
        if (selection == "spots" && (current.viewingOwnPublicProfile || current.profile.loading)) return
        val panel = if (selection == "spots") current.profileSpots else current.profilePlans
        if (panel.value == null && panel.failure == null && !panel.loading) loadPublicProfileContent()
    }

    fun refreshPublicProfileTab() {
        val current = state.value
        if (current.viewingOwnSpots) {
            loadSaved(if (current.savedSpotsChanged) 1 else (current.savedSpots.value?.page ?: 0) + 1)
            return
        }
        val previous = when (current.route.extra) {
            "badge-gallery" -> current.publicBadges.value?.page
            "spots" -> current.profileSpots.value?.page
            else -> current.profilePlans.value?.page
        }
        loadPublicProfileContent((previous ?: 0) + 1)
    }

    private var profileRetry: (() -> Unit)? = null
    private var profileReadback: (suspend () -> CatalogResult<Boolean>)? = null
    private fun rememberProfileRetry(retry: () -> Unit, readback: suspend () -> CatalogResult<Boolean>) {
        val route = state.value.route
        val generation = runtime.identity.generation
        profileRetry = { if (state.value.route == route && runtime.identity.generation == generation) retry() }
        profileReadback = readback
    }
    fun retryProfileSave() { if (!state.value.unknownOutcome) profileRetry?.invoke() }
    fun checkProfileSaveOutcome() {
        val current = state.value
        val readback = profileReadback ?: return
        if (!current.unknownOutcome || current.busy || !current.identity.signedIn || current.identity.generation != runtime.identity.generation ||
            current.route.destination !in setOf(Destination.PROFILE_EDIT, Destination.PROFILE_INTERESTS, Destination.PROFILE_EMERGENCY, Destination.PROFILE_PREFERENCES) ||
            current.tripMutationRecovery.required || current.itineraryMutationRecovery.required || current.questGroupMutationRecovery.required) return
        val generation = runtime.identity.generation
        val route = current.route
        mutable.update { it.copy(busy = true) }
        reads["profile-save-check"] = viewModelScope.launch {
            try {
                val result = withContext(worker) { readback() }
                if (runtime.identity.generation != generation || state.value.route != route) return@launch
                if (result is CatalogResult.Ready && result.value) {
                    mutable.update { it.copy(unknownOutcome = false, writeFailure = null, saved = true) }
                    refresh()
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { /* Keep the unknown result and draft; do not resend the write. */ }
            finally { if (runtime.identity.generation == generation && state.value.route == route) mutable.update { it.copy(busy = false) } }
        }
    }
    fun dismissProfileResult() {
        if (!state.value.busy) mutable.update { it.copy(writeFailure = null, saved = false) }
    }

    fun saveProfile(changed: PersonalProfile) {
        val previous = state.value.profile.value ?: return
        if (state.value.route.destination != Destination.PROFILE_EDIT || state.value.unknownOutcome) return
        rememberProfileRetry({ saveProfile(changed) }) {
            when (val result = runtime.account.profile()) {
                is CatalogResult.Ready -> CatalogResult.Ready(result.value.let { it.firstName == changed.firstName && it.lastName == changed.lastName &&
                    it.username == changed.username && it.nationalityCode == changed.nationalityCode })
                else -> result.failure()
            }
        }
        write({ runtime.account.updateProfile(previous, changed) }, action = ForegroundWrite.PROFILE) { confirmed ->
            mutable.update { s -> s.copy(profile = ReadState(confirmed), stack = s.stack.map { route ->
                if (route.destination == Destination.PUBLIC_PROFILE && route.id == previous.username) route.copy(id = confirmed.username) else route
            }) }
            mutable.update { it.copy(saved = true) }
        }
    }
    fun saveProfileInterests(selected: Set<String>) {
        val known = state.value.interests.value ?: return
        if (state.value.route.destination != Destination.PROFILE_INTERESTS || state.value.unknownOutcome || selected.size < 3 || selected.any { id -> known.options.none { it.id == id } }) return
        rememberProfileRetry({ saveProfileInterests(selected) }) {
            when (val result = runtime.account.interests(language)) {
                is CatalogResult.Ready -> CatalogResult.Ready(result.value.selected == selected)
                else -> result.failure()
            }
        }
        write({ runtime.account.saveInterests(selected) }) { confirmed -> mutable.update { it.copy(interests = ReadState(known.copy(selected = confirmed)), saved = true) } }
    }
    fun saveEmergency(contact: EmergencyContact) {
        if (state.value.route.destination !in setOf(Destination.PROFILE_EMERGENCY, Destination.PROFILE_PREFERENCES) ||
            state.value.unknownOutcome || state.value.emergency.loading || state.value.emergency.failure != null) return
        rememberProfileRetry({ saveEmergency(contact) }) {
            when (val result = runtime.account.emergencyContact()) {
                is CatalogResult.Ready -> CatalogResult.Ready(result.value?.let { it.name == contact.name && it.relationship == contact.relationship &&
                    it.region == contact.region && it.nationalNumber == contact.nationalNumber } == true)
                else -> result.failure()
            }
        }
        write({ runtime.account.saveEmergencyContact(contact) }) { confirmed -> mutable.update { it.copy(emergency = ReadState(confirmed), saved = true) } }
    }
    fun saveProfilePreferences(changed: TravelerSettings) {
        val repository = runtime.settings ?: return
        if (state.value.route.destination != Destination.PROFILE_PREFERENCES || state.value.unknownOutcome) return
        val previous = state.value.preferences.value ?: return
        val known = changed.copy(tripUpdates = changed.tripUpdates.takeIf { previous.tripUpdates != null }, marketing = changed.marketing.takeIf { previous.marketing != null },
            product = changed.product.takeIf { previous.product != null }, profileDiscoverable = changed.profileDiscoverable.takeIf { previous.profileDiscoverable != null },
            showSavedSpots = changed.showSavedSpots.takeIf { previous.showSavedSpots != null } ?: previous.showSavedSpots)
        if (known == previous) return
        // Saving unrelated notification preferences must never opt a user into sharing bookmarks.
        val patch = TravelerSettings(
            known.tripUpdates.takeIf { it != previous.tripUpdates },
            known.marketing.takeIf { it != previous.marketing },
            known.product.takeIf { it != previous.product },
            known.profileDiscoverable.takeIf { it != previous.profileDiscoverable },
            known.showSavedSpots.takeIf { it != previous.showSavedSpots },
        )
        rememberProfileRetry({ saveProfilePreferences(known) }) {
            when (val result = repository.load()) {
                is CatalogResult.Ready -> CatalogResult.Ready(result.value == known)
                else -> result.failure()
            }
        }
        write({ repository.save(patch) }) { confirmed -> mutable.update { it.copy(preferences = ReadState(confirmed), saved = true) } }
    }
    private fun loadProfileSecurity() = fetch("security", { it.security }, { current, read -> current.copy(security = read) },
        ready = { security ->
            mutable.update { current ->
                if (!current.googleLink.awaitingStatus || current.googleLink.inProgress) current
                else current.copy(googleLink = GoogleLinkState(failure =
                    if (security.googleConnected) null else ReadFailure(code = "GOOGLE_LINK_NOT_CONFIRMED")))
            }
        }) { runtime.account.security() }

    suspend fun linkProfileGoogle(currentPassword: String, signIn: suspend (String) -> String?) {
        val initial = state.value
        val security = initial.security.value ?: return
        if (initial.route.destination != Destination.PROFILE_SECURITY || !initial.identity.signedIn || initial.identity.busy ||
            initial.busy || initial.security.loading || initial.security.failure != null || !security.hasPassword || security.googleConnected ||
            initial.googleLink.inProgress || initial.googleLink.awaitingStatus || !validGoogleLinkPassword(currentPassword) ||
            maxOf(initial.identity.retryAtMillis, initial.googleLink.failure?.retryAtMillis ?: 0L) > now()) return

        val generation = initial.identity.generation
        fun ownsScreen(): Boolean {
            val current = state.value
            return runtime.identity.generation == generation && current.identity.generation == generation &&
                current.route == initial.route && current.identity.signedIn
        }
        if (!ownsScreen()) return
        mutable.update { it.copy(googleLink = GoogleLinkState(inProgress = true)) }
        try {
            val challenge = withContext(worker) { runtime.account.requestGoogleLinkChallenge(generation) }
            if (!ownsScreen()) return
            if (challenge !is CatalogResult.Ready) {
                showGoogleLinkFailure(challenge)
                return
            }
            val token = signIn(challenge.value.nonce) ?: return
            currentCoroutineContext().ensureActive()
            if (!ownsScreen()) return
            // A cancelled or lost completion may still commit. Only a status read can resolve it.
            mutable.update { it.copy(googleLink = it.googleLink.copy(awaitingStatus = true)) }
            val result = withContext(worker) {
                runtime.account.linkGoogleIdentity(currentPassword, token, challenge.value.id, generation)
            }
            if (!ownsScreen()) return
            when (result) {
                is CatalogResult.Ready -> {
                    reads.remove("security")?.cancel()
                    mutable.update { it.copy(security = ReadState(security.copy(googleConnected = true)), googleLink = GoogleLinkState()) }
                }
                is CatalogResult.HttpError -> if (result.status < 500) showGoogleLinkFailure(result)
                is CatalogResult.Maintenance, CatalogResult.NetworkError, CatalogResult.InvalidResponse -> Unit
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (ownsScreen() && !state.value.googleLink.awaitingStatus)
                showGoogleLinkFailure(CatalogResult.HttpError(401, code = "GOOGLE_CREDENTIAL_INVALID"))
        } finally {
            if (runtime.identity.generation == generation) {
                mutable.update { it.copy(googleLink = it.googleLink.copy(inProgress = false)) }
                if (currentCoroutineContext().isActive && ownsScreen() && state.value.googleLink.awaitingStatus)
                    loadProfileSecurity()
            }
        }
    }

    fun retryGoogleConfirmation() {
        mutable.update { state ->
            val link = state.googleLink
            if (state.route.destination == Destination.PROFILE_SECURITY && state.route.extra == "google" &&
                state.identity.signedIn && !state.identity.busy && !state.busy && !link.inProgress &&
                !link.awaitingStatus && link.failure?.status == 409 &&
                maxOf(state.identity.retryAtMillis, link.failure.retryAtMillis) <= now()) {
                state.copy(googleLink = GoogleLinkState())
            } else state
        }
    }

    private fun showGoogleLinkFailure(result: CatalogResult<*>) {
        val failure = ReadState<Any?>().result(result, now()).failure ?: return
        val code = when {
            failure.status == 422 && failure.fields.any { it.field == "current_password" } -> "GOOGLE_LINK_INCORRECT_PASSWORD"
            failure.status == 409 -> "GOOGLE_LINK_CONFLICT"
            failure.code == "GOOGLE_CHALLENGE_INVALID" -> "GOOGLE_LINK_CHALLENGE_EXPIRED"
            else -> failure.code
        }
        mutable.update { it.copy(googleLink = it.googleLink.copy(awaitingStatus = false, failure = failure.copy(code = code))) }
    }

    fun changeProfilePassword(current: String, replacement: String) {
        if (state.value.route.destination != Destination.PROFILE_SECURITY || state.value.googleLink.inProgress ||
            state.value.security.value?.hasPassword != true || !validTravelerPassword(replacement)) return
        write({ runtime.account.changePassword(current, replacement) }) { }
    }
    fun setupProfilePassword() {
        if (state.value.route.destination != Destination.PROFILE_SECURITY || state.value.security.value?.hasPassword != false || state.value.passwordSetupRetryAt > now()) return
        write({ runtime.account.requestPasswordSetup() }) { seconds -> mutable.update { it.copy(saved = true, passwordSetupRetryAt = now() + seconds * 1000L) } }
    }

    private fun refreshPublicCount(username: String) {
        if (state.value.friendSource()?.username != username || username.isBlank()) return
        // Re-read the public projection without resetting the selected gallery or its scroll position.
        fetch<TravelerPublicProfile>("publicProfile", { ReadState() }, { s, result ->
            val shown = s.publicProfile.value
            if (shown?.username != username || s.publicProfile.loading || s.publicProfile.failure != null) s
            else if (result.value?.restricted == true) s.copy(publicProfile = result,
                publicProgress = ReadState(), publicBadges = ReadState(), profilePlans = ReadState(), profileSpots = ReadState())
            else s.copy(publicProfile = ReadState(shown.copy(followers = result.value?.followers)))
                .checkProfileAccess(result.failure)
        }, routeKey = { it.copy(extra = "") }) {
            val result = runtime.publicContent.profile(username)
            if (result is CatalogResult.Ready && result.value.username != username) CatalogResult.InvalidResponse else result
        }
    }

    private fun loadPublicProfile(username: String) {
        listOf("profilePlans", "profileSpots", "publicProgress", "publicBadges").forEach { reads.remove(it)?.cancel() }
        fetch("publicProfile", { it.publicProfile }, { s, r ->
            s.copy(publicProfile = if (r.loading) ReadState(loading = true) else r,
                publicProgress = ReadState(), publicBadges = ReadState(), profilePlans = ReadState(), profileSpots = ReadState())
        }, ready = {
            if (it.username != username || it.restricted) return@fetch
            val sourceId = state.value.organizerSourceId
            if (sourceId != null) {
                fetch("openTrip", { ReadState() }, { s, r -> s.copy(openTrip = r) }) {
                    val source = runtime.trips.openTrip(sourceId)
                    if (source is CatalogResult.Ready && (source.value.id != sourceId ||
                            source.value.organizer.username.removePrefix("@") != username)) CatalogResult.HttpError(404)
                    else source
                }
                return@fetch
            }
            if (state.value.route.extra in setOf("badge-gallery", "my-publications")) loadPublicProfileContent()
            else {
                fetch("publicProgress", { it.publicProgress }, { s, r ->
                    s.copy(publicProgress = r).checkProfileAccess(r.failure)
                }, routeKey = { it.copy(extra = "") }) { runtime.publicContent.progress(username) }
                if (state.value.route.applicantPreview) return@fetch
                loadPublicProfileContent(panel = "")
                loadProfileSpotSource()
            }
        }, routeKey = { it.copy(extra = "") }) {
            when (val result = runtime.publicContent.profile(username)) {
                is CatalogResult.Ready -> if (result.value.username == username) result else CatalogResult.InvalidResponse
                else -> result
            }
        }
    }

    private fun TravelerState.checkProfileAccess(failure: ReadFailure?): TravelerState =
        if (failure?.status in setOf(401, 403, 404) || publicProfile.failure != null)
            copy(publicProfile = ReadState(failure = publicProfile.failure ?: failure), publicProgress = ReadState(),
                publicBadges = ReadState(), profilePlans = ReadState(), profileSpots = ReadState())
        else this

    private fun loadPublicProfileContent(page: Int = 1, panel: String = state.value.route.extra) {
        val s = state.value
        val username = s.route.id
        if (s.route.destination != Destination.PUBLIC_PROFILE || s.publicProfile.value?.username != username ||
            s.publicProfile.value.restricted || s.publicProfile.loading || s.publicProfile.failure != null) return
        if (panel == "spots" && (s.viewingOwnPublicProfile || s.publicProfile.value.savedSpotsVisible != true)) return
        when (panel) {
            "badge-gallery" -> fetch("publicBadges", { it.publicBadges }, { old, r ->
                old.copy(publicBadges = if (page > 1 && r.value != null && !r.loading && r.failure == null) r.copy(value = r.value.copy(
                    items = (old.publicBadges.value?.items.orEmpty() + r.value.items).distinctBy { it.id })) else r)
                    .checkProfileAccess(r.failure)
            }) { runtime.publicContent.badges(username, language, page) }
            "spots" -> fetch("profileSpots", { it.profileSpots }, { old, r ->
                old.copy(profileSpots = old.profileSpots.appendGallery(r, page, CatalogEntry::id)).checkProfileAccess(r.failure)
            }, routeKey = { it.copy(extra = "") }) { runtime.publicContent.profileSpots(username, page) }
            else -> fetch("profilePlans", { it.profilePlans }, { old, r ->
                old.copy(profilePlans = old.profilePlans.appendGallery(r, page, PublicItinerarySummary::id)).checkProfileAccess(r.failure)
            }, routeKey = { it.copy(extra = "") }) { runtime.publicContent.profileItineraries(username, page) }
        }
    }

    private suspend fun locationCountries(): CatalogResult<List<CatalogEntry>> {
        val countries = mutableListOf<CatalogEntry>()
        var page = 1
        while (true) {
            val result = runtime.catalog.countryPage(language, page)
            if (result !is CatalogResult.Ready) return result.failure()
            if (result.value.items.any { it.kind != CatalogKind.LOCATION || it.locationLevel != "country" }) return CatalogResult.InvalidResponse
            countries += result.value.items
            if (page >= result.value.totalPages) return CatalogResult.Ready(countries.distinctBy { it.id })
            // Defensive bound on a malformed server page sequence; never manufacture countries.
            if (page >= 128 || result.value.items.isEmpty()) return CatalogResult.InvalidResponse
            page++
        }
    }

    private suspend fun locationDirectory(route: TravelerRoute): CatalogResult<LocationBrowserPage> {
        val countries = locationCountries()
        if (countries !is CatalogResult.Ready) return countries.failure()
        val country = if (route.countryId.isNotBlank()) {
            countries.value.firstOrNull { it.id == route.countryId } ?: return CatalogResult.HttpError(404)
        } else countries.value.firstOrNull { it.slug == "indonesia" } ?: countries.value.firstOrNull()
        if (country == null) return CatalogResult.Ready(LocationBrowserPage(emptyList(), null, null,
            emptyList(), "", 1, 1, directory = true, total = 0))

        // A country is two levels above a city. Read complete pages, never infer a city count
        // from the visible page, and never request individual city details for the directory.
        val regions = linkedMapOf<String, CatalogEntry>()
        val cities = linkedMapOf<String, CatalogEntry>()
        suspend fun collectPages(level: String, target: MutableMap<String, CatalogEntry>,
            fetchPage: suspend (Int) -> CatalogResult<CatalogPage>): CatalogResult<Unit> {
            var page = 1
            while (true) {
                val result = fetchPage(page)
                if (result !is CatalogResult.Ready) return result.failure()
                val batch = result.value
                if (batch.page != page || batch.items.any { it.kind != CatalogKind.LOCATION || it.locationLevel != level })
                    return CatalogResult.InvalidResponse
                val priorSize = target.size
                batch.items.forEach { target[it.id] = it }
                if (page >= batch.totalPages) return CatalogResult.Ready(Unit)
                if (target.size == priorSize || page >= 128) return CatalogResult.InvalidResponse
                page++
            }
        }
        val regionResult = collectPages("region", regions) {
            runtime.catalog.browse(CatalogKind.LOCATION, language, it, parentId = country.id)
        }
        if (regionResult !is CatalogResult.Ready) return regionResult.failure()
        if (regions.values.any { it.parentLocationId != country.id }) return CatalogResult.InvalidResponse
        val choices = regions.values.toList()
        if (choices.isNotEmpty()) {
            val cityResult = collectPages("city", cities) { runtime.catalog.cityPage(language, it, choices) }
            if (cityResult !is CatalogResult.Ready) return cityResult.failure()
        }
        val selected = if (route.directoryRegionId.isBlank()) null
            else regions[route.directoryRegionId] ?: return CatalogResult.HttpError(404)
        val local = cities.values.filter { it.parentLocationId in regions }
        return CatalogResult.Ready(LocationBrowserPage(countries.value, country, selected, local, "", 1, 1,
            directory = true, total = local.size, regions = choices))
    }

    fun chooseDirectoryRegion() {
        mutable.update { state ->
            if (state.route.destination == Destination.CATALOG && state.route.extra == CatalogKind.LOCATION.name &&
                state.locationBrowser.value?.directory == true && !state.locationBrowser.loading)
                state.copy(regionPickerOpen = true) else state
        }
    }

    fun selectDirectoryRegion(id: String?) {
        mutable.update { state ->
            val read = state.locationBrowser
            val directory = read.value ?: return@update state
            if (!state.regionPickerOpen || !directory.directory || state.route.destination != Destination.CATALOG ||
                state.route.extra != CatalogKind.LOCATION.name) return@update state
            val region = if (id == null) null else directory.regions.firstOrNull { it.id == id } ?: return@update state
            val route = state.route.copy(countryId = directory.country?.id.orEmpty(), directoryRegionId = region?.id.orEmpty())
            state.copy(stack = state.stack.dropLast(1) + route, regionPickerOpen = false,
                locationBrowser = read.copy(value = directory.copy(region = region)))
        }
    }

    private fun loadLocationBrowser(page: Int = 1) {
        val route = state.value.route; val query = state.value.query.trim()
        fetch("locationBrowser", { it.locationBrowser }, { s, r ->
            s.copy(locationBrowser = if (page > 1 && r.value != null && s.locationBrowser.value?.query == query)
                r.copy(value = r.value.copy(entries = (s.locationBrowser.value.entries + r.value.entries).distinctBy { it.id })) else r)
        }) {
            if (runtime.globalCatalogSearch && route.id.isEmpty() && query.isEmpty()) {
                return@fetch locationDirectory(route)
            }
            val choices = locationCountries()
            if (choices !is CatalogResult.Ready) return@fetch choices.failure()
            val region = if (route.id.isNotBlank()) {
                val result = runtime.catalog.detail(CatalogEntry(route.id, route.id, "", null, CatalogKind.LOCATION, null), language)
                if (result !is CatalogResult.Ready) return@fetch result.failure()
                if (result.value.locationLevel != "region") return@fetch CatalogResult.InvalidResponse
                result.value
            } else null
            val selectedId = route.countryId.takeIf(String::isNotBlank) ?: region?.ancestors?.lastOrNull { it.level == "country" }?.id
            val country = if (selectedId != null) choices.value.firstOrNull { it.id == selectedId }
                ?: return@fetch CatalogResult.HttpError(404)
            else choices.value.firstOrNull { it.slug == "indonesia" } ?: choices.value.firstOrNull()
            if (region != null && region.parentLocationId != country?.id) return@fetch CatalogResult.InvalidResponse
            val result = when {
                query.isNotBlank() -> when (val search = runtime.catalog.searchLocations(query, language)) {
                    is CatalogResult.Ready -> CatalogResult.Ready(CatalogPage(search.value, 1, 1))
                    else -> search.failure()
                }
                country == null -> CatalogResult.Ready(CatalogPage(emptyList(), 1, 0))
                else -> runtime.catalog.browse(CatalogKind.LOCATION, language, page, parentId = region?.id ?: country.id)
            }
            if (result !is CatalogResult.Ready) result.failure()
            else if (result.value.items.any { it.kind != CatalogKind.LOCATION }) CatalogResult.InvalidResponse
            else CatalogResult.Ready(LocationBrowserPage(choices.value, country, region, result.value.items, query,
                result.value.page, result.value.totalPages))
        }
    }

    fun moreLocations() { state.value.locationBrowser.value?.takeIf { it.page < it.totalPages && !state.value.locationBrowser.loading }
        ?.let { loadLocationBrowser(it.page + 1) } }
    fun chooseLocationCountry() = open(TravelerRoute(Destination.COUNTRIES,
        countryId = state.value.locationBrowser.value?.country?.id.orEmpty()))
    fun selectLocationCountry(country: CatalogEntry) {
        if (country.kind != CatalogKind.LOCATION || country.locationLevel != "country") return
        if (state.value.route.destination != Destination.COUNTRIES) {
            open(TravelerRoute(Destination.CATALOG, extra = CatalogKind.LOCATION.name, countryId = country.id)); return
        }
        reads.values.forEach(Job::cancel); reads.clear()
        val parent = state.value.stack.dropLast(1)
        val index = parent.indexOfLast { it.destination == Destination.CATALOG && it.extra == CatalogKind.LOCATION.name }
        val route = TravelerRoute(Destination.CATALOG, extra = CatalogKind.LOCATION.name, countryId = country.id)
        locationQueries[route] = ""
        mutable.update { it.copy(stack = if (index >= 0) parent.take(index) + route else listOf(TravelerRoute(it.tab), route),
            query = "", locationBrowser = ReadState()) }
        refresh()
    }
    fun browseLocation(entry: CatalogEntry) {
        when (entry.locationLevel) {
            "country" -> selectLocationCountry(entry)
            "region" -> open(TravelerRoute(Destination.CATALOG, entry.id, CatalogKind.LOCATION.name,
                countryId = if (state.value.query.isBlank()) state.value.locationBrowser.value?.country?.id.orEmpty()
                    else entry.ancestors.lastOrNull { it.level == "country" }?.id.orEmpty()))
            else -> openEntry(entry)
        }
    }
    fun locationCountriesRoot() {
        val country = state.value.locationBrowser.value?.country ?: return
        val index = state.value.stack.indexOfLast { it.destination == Destination.CATALOG && it.extra == CatalogKind.LOCATION.name &&
            it.id.isBlank() }
        if (index < 0) { open(TravelerRoute(Destination.CATALOG, extra = CatalogKind.LOCATION.name, countryId = country.id)); return }
        reads.values.forEach(Job::cancel); reads.clear()
        // A blank root may have resolved a different default country before a global search.
        // Bind the breadcrumb target explicitly instead of resolving that default again.
        val root = state.value.stack[index].copy(countryId = country.id)
        val stack = state.value.stack.take(index) + root
        locationQueries[stack.last()] = ""
        mutable.update { it.copy(stack = stack, query = "", locationBrowser = ReadState()) }
        refresh()
    }
    private fun loadLocationChildren(id: String, page: Int = 1) {
        if (state.value.route.id != id || state.value.route.destination != Destination.DETAIL) return
        if (state.value.locationContent.id != id) mutable.update { it.copy(locationContent = LocationContentState(id)) }
        fetch("locationChildren", { it.locationContent.children }, { s, r ->
            val children = if (page > 1 && r.value != null) r.copy(value = r.value.copy(
                items = (s.locationContent.children.value?.items.orEmpty() + r.value.items).distinctBy { it.id })) else r
            s.copy(locationContent = s.locationContent.copy(children = children))
        }) { runtime.catalog.browse(CatalogKind.LOCATION, language, page, parentId = id) }
    }

    fun moreLocationChildren() {
        val content = state.value.locationContent
        val page = content.children.value ?: return
        if (!content.children.loading && page.page < page.totalPages) loadLocationChildren(content.id, page.page + 1)
    }
    private fun loadLocationContent(id: String) {
        if (state.value.locationContent.id != id) mutable.update { it.copy(locationContent = LocationContentState(id)) }
        fetch("locationSpots", { it.locationContent.spots }, { s, r -> s.copy(locationContent = s.locationContent.copy(spots = r)) }) {
            runtime.catalog.browse(CatalogKind.SPOT, language, 1, locationId = id)
        }
        fetch("locationQuests", { it.locationContent.quests }, { s, r -> s.copy(locationContent = s.locationContent.copy(quests = r)) }) {
            runtime.catalog.untakenLocationQuests(id, language, 1)
        }
        fetch("locationTrips", { it.locationContent.trips }, { s, r -> s.copy(locationContent = s.locationContent.copy(trips = r)) }) {
            runtime.trips.openTrips(OpenTripQuery(locationId = id, limit = 8))
        }
        fetch("locationArticles", { it.locationContent.articles }, { s, r -> s.copy(locationContent = s.locationContent.copy(articles = r)) }) {
            runtime.catalog.browse(CatalogKind.STORY, language, 1, storyType = StoryType.ARTICLE, locationId = id)
        }
    }

    private fun loadSpotContent(entry: CatalogEntry) {
        if (state.value.spotContent.id != entry.id) mutable.update { it.copy(spotContent = SpotContentState(entry.id)) }
        entry.locationId?.let { id -> fetch("spot-location", { it.spotContent.location }, { s, r -> s.copy(spotContent = s.spotContent.copy(location = r)) }) {
            runtime.catalog.detail(CatalogEntry(id, id, "", null, CatalogKind.LOCATION, null), language)
        } }
        fetch("spot-quests", { it.spotContent.quests }, { s, r -> s.copy(spotContent = s.spotContent.copy(quests = r)) }) { runtime.catalog.spotQuests(entry.id, language, 1) }
        fetch("spot-trips", { it.spotContent.trips }, { s, r -> s.copy(spotContent = s.spotContent.copy(trips = r)) }) { runtime.trips.openTrips(OpenTripQuery(spotId = entry.id)) }
        fetch("spot-articles", { it.spotContent.articles }, { s, r -> s.copy(spotContent = s.spotContent.copy(articles = r)) }) { runtime.catalog.spotArticles(entry.id, language, 1) }
    }

    fun moreSpotTrips() {
        val s = state.value; val cursor = s.spotContent.trips.value?.nextCursor ?: return
        if (s.route.destination != Destination.DETAIL || s.route.id != s.spotContent.id || s.spotContent.trips.loading) return
        fetch("spot-trips", { it.spotContent.trips }, { old, r -> old.copy(spotContent = old.spotContent.copy(trips = if (r.value != null)
            r.copy(value = r.value.copy(items = (old.spotContent.trips.value?.items.orEmpty() + r.value.items).distinctBy { it.id })) else r)) }) {
            runtime.trips.openTrips(OpenTripQuery(spotId = s.route.id, cursor = cursor))
        }
    }

    fun openSpotComments() = openReaderComments()
    fun openReaderComments() = openReaderComments(null)

    private fun openReaderComments(focusId: String?) {
        if (runtime.comments == null) return
        val s = state.value
        val (scope, total) = when (s.route.destination) {
            Destination.DETAIL -> s.detail.value?.takeIf { !s.detail.loading && s.detail.failure == null }?.let { entry ->
                val target = when (entry.kind) {
                    CatalogKind.LOCATION -> CommentTarget.LOCATION
                    CatalogKind.SPOT -> CommentTarget.SPOT
                    CatalogKind.STORY -> CommentTarget.CONTENT
                    CatalogKind.ITINERARY -> CommentTarget.ITINERARY
                    else -> return
                }
                ReaderCommentScope(target, entry.id, entry.title, s.route) to entry.commentCount
            }
            Destination.PUBLIC_PLAN -> s.publicPlan.value?.takeIf { !s.publicPlan.loading && s.publicPlan.failure == null }?.let {
                ReaderCommentScope(CommentTarget.ITINERARY, it.id, it.title, s.route) to it.commentCount
            }
            Destination.APPLY, Destination.TRIP -> s.discussionTrip?.let {
                ReaderCommentScope(CommentTarget.OPEN_TRIP, it.id, it.name, s.route) to null
            }
            else -> null
        } ?: return
        mutable.update { current ->
            val previous = current.spotContent.comments
            val comments = when {
                previous.scope?.target != scope.target || previous.scope.id != scope.id -> SpotCommentsState()
                scope.target == CommentTarget.OPEN_TRIP -> previous.copy(page = ReadState(), replyPages = emptyMap())
                else -> previous
            }
            current.copy(spotContent = current.spotContent.copy(comments = comments.copy(open = true, scope = scope, total = total, focusId = focusId)))
        }
        if (s.identity.signedIn && s.profile.value == null && !s.profile.loading)
            fetch("profile", { it.profile }, { current, read -> current.copy(profile = read) }) { runtime.account.profile() }
        loadSpotComments()
        if (scope.target == CommentTarget.OPEN_TRIP) loadReaderCommentTotal(scope)
    }

    private fun updateDiscussion(change: (SpotCommentsState) -> SpotCommentsState) = mutable.update { current ->
        current.copy(spotContent = current.spotContent.copy(comments = change(current.spotContent.comments)))
    }

    fun openCommentReport(comment: TravelerComment) {
        val current = state.value
        if (current.busy || !current.canReportComment(comment) || current.spotContent.comments.report != null) return
        updateDiscussion { comments ->
            val previous = comments.pendingReports[comment.id]
            comments.copy(report = CommentReportForm(comment,
                previous?.reason ?: CommentReportReason.SPAM, previous?.details.orEmpty()))
        }
    }

    fun closeCommentReport() {
        if (!state.value.busy) updateDiscussion { it.copy(report = null) }
    }

    fun editCommentReport(reason: CommentReportReason? = null, details: String? = null) {
        if (state.value.busy) return
        updateDiscussion { comments ->
            val form = comments.report ?: return@updateDiscussion comments
            if (form.sent) return@updateDiscussion comments
            comments.copy(report = form.copy(reason = reason ?: form.reason, details = details ?: form.details,
                failure = form.failure?.takeIf { it.status in listOf(403, 404, 429) }))
        }
    }

    fun submitCommentReport() {
        val repository = runtime.comments ?: return
        val current = state.value
        val comments = current.spotContent.comments
        val form = comments.report ?: return
        if (current.busy || form.sent || !current.canReportComment(form.target) ||
            form.failure?.status in listOf(403, 404) || (form.failure?.retryAtMillis ?: 0) > now() ||
            codePointCount(form.details) > 1000) return
        val id = form.target.id
        val details = form.details.trim()
        val attempt = comments.pendingReports[id]?.takeIf { it.reason == form.reason && it.details == details }
            ?: CommentReportAttempt(form.reason, details, runtime.newOperationKey())
        fun finish(error: ReadFailure?) = updateDiscussion { live ->
            if (live.scope != comments.scope || live.report?.target != form.target) return@updateDiscussion live
            live.copy(report = form.copy(sent = error == null, failure = error),
                reportedIds = if (error == null) live.reportedIds + id else live.reportedIds,
                pendingReports = if (error == null) live.pendingReports - id else live.pendingReports + (id to attempt))
        }
        write({
            repository.report(id, attempt.reason, attempt.details, attempt.key)
        }, handleFailure = { result ->
            finish(ReadState<ReportReceipt>().result(result, now()).failure ?: ReadFailure(502))
            true
        }) { receipt ->
            finish(if (receipt.status == "new" && receipt.id.isNotBlank()) null else ReadFailure(502))
        }
    }

    fun dismissDiscussion() {
        val current = state.value
        if (current.busy) return
        closeSpotComments()
        if (current.spotContent.comments.report == null && current.route.discussionMessageId != null) {
            back()
        }
    }

    fun showAllTripComments() {
        val comments = state.value.spotContent.comments
        if (!comments.open || comments.focusId == null || state.value.busy) return
        updateDiscussion { it.copy(focusId = null, page = ReadState(), replyPages = emptyMap()) }
        loadSpotComments()
    }

    fun closeSpotComments() {
        if (state.value.spotContent.comments.report != null) { closeCommentReport(); return }
        if (!state.value.busy) mutable.update { it.copy(spotContent = it.spotContent.copy(comments = it.spotContent.comments.copy(open = false))) }
    }
    fun spotCommentDraft(value: String) = mutable.update {
        if (it.busy || !it.spotContent.comments.open) it
        else it.copy(spotContent = it.spotContent.copy(comments = it.spotContent.comments.copy(draft = value)))
    }
    fun replyToSpotComment(comment: TravelerComment?) = mutable.update {
        if (it.busy || !it.spotContent.comments.open) it
        else it.copy(spotContent = it.spotContent.copy(comments = it.spotContent.comments.selectParent(comment)))
    }
    fun loadSpotComments(more: Boolean = false) {
        val repository = runtime.comments ?: return
        val s = state.value
        val scope = s.spotContent.comments.scope ?: return
        if (s.route != scope.route || !s.spotContent.comments.open) return
        val cursor = if (more) s.spotContent.comments.page.value?.nextCursor ?: return else null
        if (more && s.spotContent.comments.page.loading) return
        fetch("spot-comments", { it.spotContent.comments.page }, { old, r -> old.copy(spotContent = old.spotContent.copy(comments = old.spotContent.comments.copy(
            page = if (cursor != null && r.value != null) r.copy(value = r.value.copy(items = (old.spotContent.comments.page.value?.items.orEmpty() + r.value.items).distinctBy { it.id })) else r))) }) {
            repository.page(scope.target, scope.id, cursor, focusId = s.spotContent.comments.focusId)
        }
    }
    fun sendSpotComment() {
        val repository = runtime.comments ?: return
        val s = state.value; val comments = s.spotContent.comments
        val scope = comments.scope ?: return
        if (s.route != scope.route || s.busy || !comments.canSubmit) return
        val parent = comments.replyParentId
        val body = comments.draft.trim()
        write(action = if (parent == null) ForegroundWrite.COMMENT else ForegroundWrite.REPLY, call = {
            try { repository.create(scope.target, scope.id, body, parent) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { CatalogResult.NetworkError }
        }, handleFailure = { result ->
            val failure = ReadState<TravelerComment>().result(result, now()).failure
            updateDiscussion { live ->
                if (live.scope != scope) return@updateDiscussion live
                val failed = live.copy(writeFailure = failure)
                if (result.uncertainWriteResult()) failed.unconfirmed(parent, body) else failed
            }
            false
        }) {
            mutable.update { it.copy(spotContent = it.spotContent.copy(comments = it.spotContent.comments.submitted())) }
            if (comments.focusId != null) showAllTripComments() else loadSpotComments()
            if (parent != null && parent in comments.replyPages) spotCommentReplies(parent)
            loadReaderCommentTotal(scope)
        }
    }
    private fun loadReaderCommentTotal(scope: ReaderCommentScope) {
        val repository = runtime.comments ?: return
        fetch("spot-comment-total", { ReadState<Long>() }, { old, r ->
            if (r.value == null || old.spotContent.comments.scope != scope) old else old.copy(
                detail = if (scope.route.destination == Destination.DETAIL && old.detail.value?.id == scope.id)
                    old.detail.copy(value = old.detail.value.copy(commentCount = r.value)) else old.detail,
                publicPlan = if (scope.route.destination == Destination.PUBLIC_PLAN && old.publicPlan.value?.id == scope.id)
                    old.publicPlan.copy(value = old.publicPlan.value.copy(commentCount = r.value)) else old.publicPlan,
                spotContent = old.spotContent.copy(comments = old.spotContent.comments.copy(total = r.value)))
        }) { repository.total(scope.target, scope.id) }
    }
    fun likeSpotComment(comment: TravelerComment) {
        val repository = runtime.comments ?: return
        if (!state.value.spotContent.comments.open || state.value.spotContent.comments.scope?.route != state.value.route) return
        val key = runtime.newOperationKey()
        write({ repository.like(comment.id, !comment.liked, key) }) { confirmed ->
            if (confirmed.commentId != comment.id) { mutable.update { it.copy(writeFailure = ReadFailure(502)) }; return@write }
            fun TravelerComment.updated(): TravelerComment = copy(liked = if (id == confirmed.commentId) confirmed.liked else liked,
                likeCount = if (id == confirmed.commentId) confirmed.count else likeCount,
                replies = replies.map { if (it.id == confirmed.commentId) it.copy(liked = confirmed.liked, likeCount = confirmed.count) else it })
            fun ReadState<CommentPage>.updated(): ReadState<CommentPage> = copy(value = value?.let { it.copy(items = it.items.map { row -> row.updated() }) })
            mutable.update { s -> s.copy(spotContent = s.spotContent.copy(comments = s.spotContent.comments.copy(
                page = s.spotContent.comments.page.updated(), replyPages = s.spotContent.comments.replyPages.mapValues { it.value.updated() }))) }
        }
    }

    fun spotCommentReplies(parentId: String, more: Boolean = false) {
        val repository = runtime.comments ?: return
        val s = state.value
        val scope = s.spotContent.comments.scope ?: return
        if (!s.spotContent.comments.open || s.route != scope.route) return
        val previous = s.spotContent.comments.replyPages[parentId]
        if (previous?.loading == true) return
        val cursor = if (more) previous?.value?.nextCursor ?: return else null
        fetch("spot-replies-$parentId", { it.spotContent.comments.replyPages[parentId] ?: ReadState() }, { old, r ->
            val combined = if (cursor != null && r.value != null) r.copy(value = r.value.copy(items = (previous?.value?.items.orEmpty() + r.value.items).distinctBy { it.id })) else r
            old.copy(spotContent = old.spotContent.copy(comments = old.spotContent.comments.copy(replyPages = old.spotContent.comments.replyPages + (parentId to combined))))
        }) { repository.page(scope.target, scope.id, cursor, parentId) }
    }
    fun filterSoloTrips(solo: Boolean) {
        val current = state.value
        if (current.route.destination != Destination.OPEN_TRIPS || current.busy ||
            current.discoveryFilter.soloFriendly == solo) return
        applyDiscoveryFilter(current.discoveryKey ?: return, current.discoveryFilter.copy(soloFriendly = solo))
    }
    fun openMarketFilters() {
        val current = state.value
        if (current.route.destination != Destination.OPEN_TRIPS || current.busy) return
        mutable.update { it.copy(marketDraft = MarketFilterDraft(it.discoveryFilter, it.query)) }
    }
    fun marketQuery(query: String) {
        mutable.update { it.copy(marketDraft = it.marketDraft?.copy(query = query)) }
    }
    fun applyMarketFilters(clear: Boolean = false) {
        val current = state.value
        val draft = current.marketDraft ?: return
        val key = current.discoveryKey ?: return
        if (current.route.destination != Destination.OPEN_TRIPS || current.busy) return
        val query = if (clear) "" else draft.query.trim()
        current.discoverySearchOrigin?.let { discoveryQueries[it] = query }
        mutable.update { it.copy(marketDraft = null, query = query) }
        applyDiscoveryFilter(key, if (clear) DiscoveryFilter() else draft.filter)
    }
    fun openDiscoveryLocations() {
        val current = state.value
        if (current.busy || current.discoveryKey == null) return
        mutable.update { it.copy(discoveryLocationPickerOpen = true, discoveryLocationQuery = "", discoveryLocationResults = ReadState()) }
    }
    fun closeDiscoveryLocations() {
        reads.remove("discovery-location-delay")?.cancel(); reads.remove("discovery-locations")?.cancel()
        mutable.update { it.copy(discoveryLocationPickerOpen = false) }
    }
    fun discoveryLocationQuery(value: String) {
        if (!state.value.discoveryLocationPickerOpen) return
        reads.remove("discovery-location-delay")?.cancel(); reads.remove("discovery-locations")?.cancel()
        mutable.update { it.copy(discoveryLocationQuery = value, discoveryLocationResults = ReadState()) }
        if (value.isBlank()) return
        reads["discovery-location-delay"] = viewModelScope.launch { delay(350); loadDiscoveryLocations() }
    }
    fun loadDiscoveryLocations() {
        if (!state.value.discoveryLocationPickerOpen || state.value.discoveryLocationQuery.isBlank()) return
        val query = state.value.discoveryLocationQuery
        fetch("discovery-locations", { it.discoveryLocationResults }, { old, r ->
            old.copy(discoveryLocationResults = r)
        }) { runtime.catalog.searchLocations(query, language) }
    }
    fun selectDiscoveryLocation(location: CatalogEntry?) {
        if (location != null && location.kind != CatalogKind.LOCATION) return
        val s = state.value
        val key = s.discoveryKey ?: return
        closeDiscoveryLocations()
        val filter = (s.marketDraft?.filter ?: s.discoveryFilter).copy(locationId = location?.id, locationName = location?.title)
        if (s.marketDraft == null) applyDiscoveryFilter(key, filter)
        else mutable.update { it.copy(marketDraft = it.marketDraft?.copy(filter = filter)) }
    }
    fun openDiscoveryDates() {
        if (state.value.discoveryKey == null || state.value.busy) return
        mutable.update { it.copy(discoveryDatesOpen = true) }
    }
    fun closeDiscoveryDates() { mutable.update { it.copy(discoveryDatesOpen = false) } }
    fun selectDiscoveryDates(from: String?, to: String?) {
        val s = state.value; val key = s.discoveryKey ?: return
        if ((from == null) != (to == null) || from != null && !com.floopel.feature.traveler.presentation.trip.validTripDates(from, to.orEmpty())) return
        val filter = (s.marketDraft?.filter ?: s.discoveryFilter).copy(fromDate = from, toDate = to)
        if (s.marketDraft == null) applyDiscoveryFilter(key, filter)
        else mutable.update { it.copy(marketDraft = it.marketDraft?.copy(filter = filter), discoveryDatesOpen = false) }
    }
    fun applyFeed(next: DiscoveryFilter) {
        val current = state.value
        if (current.busy || current.route.destination != Destination.COMMUNITY || current.communityTab !in setOf(0, 2)) return
        val key = current.discoveryKey ?: return
        val filtered = next.locationId != null || next.feed.order != FeedOrder.DEFAULT || next.feed.duration > 0
        showCommunityPage(if (filtered || current.query.isNotBlank()) CommunityPage.FILTER_RESULTS else CommunityPage.FEED)
        if (next != current.discoveryFilter) applyDiscoveryFilter(key, next)
    }

    fun showCuratedList() {
        if (state.value.communityTab == 2) showCommunityPage(CommunityPage.CURATED_LIST)
    }

    fun closeCommunityList() = showCommunityPage(CommunityPage.FEED)

    fun resetCommunityResults() {
        val current = state.value
        if (current.busy || current.route.destination != Destination.COMMUNITY || current.communityTab !in setOf(0, 2)) return
        val key = current.discoveryKey ?: return
        closeCommunityList()
        state.value.discoverySearchOrigin?.let { discoveryQueries.remove(it) }
        mutable.update { it.copy(query = "") }
        applyDiscoveryFilter(key, DiscoveryFilter())
    }

    private fun showCommunityPage(page: CommunityPage) {
        mutable.update { current ->
            val route = current.route
            if (current.busy || route.destination != Destination.COMMUNITY || route.communityPage == page) current
            else {
                val feed = if (route.communityPage == CommunityPage.FEED) current.stack else current.stack.dropLast(1)
                current.copy(stack = if (page == CommunityPage.FEED) feed else feed + route.copy(communityPage = page))
            }
        }
    }

    private suspend fun publicFeed(query: String, filter: DiscoveryFilter, page: Int): CatalogResult<PublicFeedPage> {
        val text = query.trim()
        val author = text.removePrefix("@").lowercase().takeIf {
            text.startsWith('@') && Regex("[a-z0-9_]{3,64}").matches(it)
        }
        return runtime.publicContent.searchItineraries(if (author == null) text else "", filter.locationId, page,
            filter.feed.copy(author = author.orEmpty()))
    }

    // Preview reads live only as long as the sheet. Never replace the feed, its page or scroll position.
    private suspend fun <T> previewRead(call: suspend () -> CatalogResult<T>): ReadState<T> {
        val result = try { withContext(worker) { call() } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { CatalogResult.NetworkError }
        return ReadState<T>().result(result, now())
    }

    suspend fun feedLocations(query: String) = previewRead {
        if (query.isBlank()) runtime.catalog.topLocations(language, 20, citiesOnly = true)
        else runtime.catalog.searchLocations(query.trim(), language)
    }

    suspend fun feedTotal(curated: Boolean, query: String, filter: DiscoveryFilter): ReadState<Int> = previewRead {
        if (curated) {
            when (val page = runtime.catalog.curatedItineraries(query, filter.locationId, language, 1,
                sortByTitle = filter.feed.order == FeedOrder.TITLE)) {
                is CatalogResult.Ready -> page.value.total?.let { CatalogResult.Ready(it) } ?: CatalogResult.InvalidResponse
                else -> page.failure()
            }
        } else {
            when (val page = publicFeed(query, filter, 1)) {
                is CatalogResult.Ready -> page.value.total?.let { CatalogResult.Ready(it) } ?: CatalogResult.InvalidResponse
                else -> page.failure()
            }
        }
    }

    private fun applyDiscoveryFilter(key: String, filter: DiscoveryFilter) {
        listOf("searchDelay", "publicPlans", "openTrips", "catalog").forEach { reads.remove(it)?.cancel() }
        mutable.update { it.copy(discoveryFilters = it.discoveryFilters + (key to filter), discoveryDatesOpen = false,
            publicPlans = ReadState(), publicPage = 1, publicCanRequestNext = true, openTrips = ReadState(), catalog = ReadState()) }
        refresh()
    }
    fun tripCalendar(field: TripCalendarField?) {
        if (state.value.route.destination == Destination.TRIP_FORM && !state.value.busy)
            mutable.update { it.copy(tripCalendar = field) }
    }

    fun reviewLatestTripDescription(id: String, description: String) = mutable.update { current ->
        val itinerary = current.itinerary.value?.itinerary
        if (current.tripCreationPanel != TripCreationPanel.REVIEW || current.writeFailure?.tripDescriptionChanged != true ||
            current.itinerary.failure != null || current.itinerary.loading || current.busy || current.route.id != id ||
            itinerary?.id != id || itinerary.description.orEmpty() != description || !itinerary.isOwner ||
            current.identity.generation != runtime.identity.generation) current
        else current.copy(writeFailure = null, writeFailureJournal = null)
    }

    fun inspectTripSpot(spot: CatalogEntry) {
        val current = state.value
        if (current.busy || current.tripCreationPanel != TripCreationPanel.REVIEW ||
            spot.kind != CatalogKind.SPOT || spot.id.isBlank()) return
        val editor = tripPlanner.editor(current.route.operationKey)
        if (editor.schedule.stops.none { it.spotId == spot.id }) return
        editor.reviewReturn = RouteEditor.ReviewReturn(current.tripFormBanner)
        openEntry(spot)
    }

    fun showTripCreationPanel(panel: TripCreationPanel?) {
        val current = state.value
        if (current.route.destination != Destination.TRIP_FORM || current.route.extra == "edit" ||
            current.busy || current.tripRecovery.loading || current.tripRecovery.failure != null ||
            current.tripRecovery.value?.let { it.draft == null && it.trip == null } != true) return
        val panels = when {
            panel == null -> emptyList()
            panel == TripCreationPanel.BUILD_ROUTE && current.tripCreationPanel == TripCreationPanel.SOURCE ->
                current.tripCreationPanels + panel
            panel == TripCreationPanel.INVALID_PERIOD -> {
                if (current.tripCreationPanel != TripCreationPanel.REGISTRATION) return
                current.tripCreationPanels + panel
            }
            panel == TripCreationPanel.REGISTRATION && current.tripCreationPanel == TripCreationPanel.REVIEW ->
                listOf(TripCreationPanel.REVIEW, panel)
            else -> listOf(panel)
        }
        mutable.update { it.copy(tripCreationPanels = panels, tripPublicProfilePhase = null) }
    }

    fun confirmTripPublicProfile() {
        val current = state.value
        if (current.tripCreationPanel == TripCreationPanel.PUBLIC_PROFILE &&
            current.tripPublicProfilePhase == TripPublicProfilePhase.REQUIRED && !current.busy) {
            mutable.update { it.copy(tripPublicProfilePhase = TripPublicProfilePhase.CONFIRM) }
        }
    }

    fun makeTripProfilePublic() {
        val current = state.value
        val repository = runtime.settings ?: return
        if (current.tripCreationPanel != TripCreationPanel.PUBLIC_PROFILE ||
            current.tripPublicProfilePhase !in setOf(TripPublicProfilePhase.CONFIRM, TripPublicProfilePhase.FAILED)) return
        write(
            call = { repository.save(TravelerSettings(null, null, null, profileDiscoverable = true)) },
            handleFailure = { result ->
                mutable.update {
                    it.copy(tripPublicProfilePhase = if (result.uncertainWriteResult()) TripPublicProfilePhase.UNKNOWN else TripPublicProfilePhase.FAILED,
                        writeFailure = ReadState<TravelerSettings>().result(result, now()).failure)
                }
                true
            },
        ) { settings ->
            mutable.update { it.copy(preferences = ReadState(settings), tripPublicProfilePhase = tripProfilePhase(settings.profileDiscoverable)) }
        }
    }

    fun checkTripPublicProfile() {
        val current = state.value
        val repository = runtime.settings ?: return
        if (current.tripCreationPanel != TripCreationPanel.PUBLIC_PROFILE) return
        if (current.busy) {
            val update = writeJob ?: return
            if (queuedTripProfileCheck?.isActive == true) return
            val generation = runtime.identity.generation
            queuedTripProfileCheck = viewModelScope.launch {
                update.join()
                if (runtime.identity.generation == generation && state.value.route == current.route) checkTripPublicProfile()
            }
            return
        }
        if (current.tripPublicProfilePhase != TripPublicProfilePhase.UNKNOWN) return
        fetch("trip-public-profile", { it.preferences }, { state, read ->
            val phase = when {
                state.tripCreationPanel != TripCreationPanel.PUBLIC_PROFILE ||
                    state.tripPublicProfilePhase !in setOf(TripPublicProfilePhase.UNKNOWN, TripPublicProfilePhase.CHECKING) ->
                    state.tripPublicProfilePhase
                read.loading -> TripPublicProfilePhase.CHECKING
                read.failure != null -> TripPublicProfilePhase.UNKNOWN
                else -> tripProfilePhase(read.value?.profileDiscoverable)
            }
            state.copy(preferences = read, tripPublicProfilePhase = phase)
        }) { repository.load() }
    }

    private fun tripProfilePhase(discoverable: Boolean?) = when (discoverable) {
        true -> TripPublicProfilePhase.SUCCESS
        false -> TripPublicProfilePhase.FAILED
        null -> TripPublicProfilePhase.UNKNOWN
    }

    fun openCuratedCommunity() {
        if (state.value.busy || !state.value.identity.signedIn) return
        mutable.update { it.copy(communityTab = 2, discoveryFilters = it.discoveryFilters - "community:2") }
        tab(Destination.COMMUNITY)
    }

    fun communityTab(index: Int) {
        if (index == state.value.communityTab) return
        val selected = if (index == FollowingTab && friends?.activityAvailable == true) index else index.coerceIn(0, 2)
        listOf("searchDelay", "publicPlans", "openTrips", "catalog").forEach { reads.remove(it)?.cancel() }
        discoveryQueries.remove(DiscoverySearchOrigin(state.value.route, selected))
        mutable.update { it.copy(communityTab = selected, followingFromProfile = false, query = "", publicPlans = ReadState(), publicPage = 1,
            publicCanRequestNext = true, confirmedPublication = null) }
        refresh()
    }
    private fun publicPlans(page: Int = 1, keepContent: Boolean = false) {
        val query = state.value.query
        val filter = state.value.discoveryFilter
        fetch("publicPlans", { if (page == 1 && !keepContent) ReadState() else it.publicPlans }, { s, r ->
            val values = r.value
            if (r.loading || r.failure != null) s.copy(publicPlans = r)
            else {
                val previous = if (page > 1) s.publicPlans.value?.items.orEmpty() else emptyList()
                val combined = (previous + values?.items.orEmpty()).distinctBy { it.id }
                val hasNext = values?.totalPages?.let { page < it } ?: (combined.size > previous.size)
                s.copy(publicPlans = r.copy(value = values?.copy(items = combined)), publicPage = page,
                    publicCanRequestNext = hasNext && combined.size > previous.size)
            }
        }) { publicFeed(query, filter, page) }
    }
    private fun TravelerState.invalidateSavedSpots() = copy(savedSpots = ReadState(), savedSpotsChanged = true)

    // A private read never depends on a successful public itinerary gallery request.
    // Re-establish the account when navigation cancelled an in-flight profile read.
    /** Resolve once before either tab needs the count. Both reads survive a tab switch. */
    private fun loadProfileSpotSource() {
        fun loadForViewer() {
            val s = state.value
            if (s.viewingOwnPublicProfile) {
                loadSaved()
                runtime.settings?.let { settings ->
                    fetch("preferences", { it.preferences }, { state, value -> state.copy(preferences = value) },
                        routeKey = { it.copy(extra = "") }) { settings.load() }
                }
            } else if (s.route.extra == "spots") loadPublicProfileContent(panel = "spots")
        }
        val current = state.value
        if (current.profile.value == null || current.profile.loading || current.profile.failure != null) {
            fetch("profile", { it.profile }, { old, r -> old.copy(profile = r) },
                settled = ::loadForViewer, routeKey = { it.copy(extra = "") }) { runtime.account.profile() }
        } else loadForViewer()
    }

    fun showAllSavedSpots() {
        mutable.update { current ->
            if (current.route.destination != Destination.SAVED_SPOTS || !current.identity.signedIn || current.busy) current
            else current.copy(stack = current.stack.dropLast(1) + current.route.copy(extra = "collection"))
        }
    }

    private fun loadSaved(page: Int = 1, summary: Boolean = false) = fetch("savedSpots", { it.savedSpots }, { s, r ->
        val list = if (page > 1 && r.value != null && !r.loading && r.failure == null) {
            r.copy(value = r.value.copy(spots = (s.savedSpots.value?.spots.orEmpty() + r.value.spots).distinctBy { it.id }))
        } else r
        s.copy(savedSpots = list, savedSpotsChanged = s.savedSpotsChanged && (r.loading || r.failure != null || r.value == null))
    }, routeKey = { if (it.destination == Destination.PUBLIC_PROFILE) it.copy(extra = "") else it }) {
        if (summary) runtime.savedSpots.savedSpotSummary() else runtime.savedSpots.savedSpots(page)
    }
    private fun readSavedStatus(id: String) {
        fetch("isSaved", { it.isSpotSaved }, { state, result ->
            val review = state.spotSaveReview
            if (review?.id != id || result.loading || result.failure != null || result.value == null) {
                state.copy(isSpotSaved = result)
            } else {
                // A confirmed mismatch offers an explicit retry, never another automatic write.
                val confirmed = result.value == review.target
                val updated = if (confirmed) state.invalidateSavedSpots() else state
                updated.copy(isSpotSaved = result, writeFailure = null, unknownOutcome = false,
                    spotSaveReview = if (confirmed) null else review.copy(retry = true))
            }
        }) { runtime.savedSpots.isSaved(id) }
    }

    fun checkSavedStatus() {
        val current = state.value
        val review = current.spotSaveReview ?: return
        if (current.route.destination != Destination.DETAIL || review.id != current.route.id ||
            current.isSpotSaved.loading || current.busy || !current.identity.signedIn ||
            (current.isSpotSaved.failure?.retryAtMillis ?: 0L) > now()) return
        if (review.retry) {
            if (!review.serviceUnavailable || !review.target || !current.canToggleSpot) return
            // Disable a second write until the authoritative read finishes.
            mutable.update { it.copy(spotSaveReview = review.copy(retry = false), unknownOutcome = true) }
        }
        readSavedStatus(review.id)
    }

    fun setSaved() {
        val current = state.value
        if (!current.canToggleSpot) return
        val saved = current.isSpotSaved.value ?: return
        val id = current.route.id
        current.spotSaveReview?.let { if (!it.retry || it.id != id || it.target == saved) return }
        mutable.update { it.copy(spotSaveReview = null) }
        write({ runtime.savedSpots.setSaved(id, !saved) }, action = if (saved) ForegroundWrite.UNSAVE_SPOT else ForegroundWrite.SAVE_SPOT) { value ->
            mutable.update { it.invalidateSavedSpots().copy(isSpotSaved = ReadState(value)) }
        }
    }
    fun clonePlan() {
        val plan = state.value.publicPlan.value ?: return
        copyPublishedPlan(plan.id, plan.slug, plan.allowClone, plan.ownerUsername)
    }
    fun clonePublicPlan(plan: PublicItinerarySummary) = copyPublishedPlan(plan.id, plan.slug, plan.allowClone == true, plan.ownerUsername)
    fun cloneCuratedPlan(plan: CatalogEntry) {
        if (plan.kind == CatalogKind.ITINERARY) copyPublishedPlan(plan.id, plan.slug, plan.allowClone == true)
    }
    private fun copyPublishedPlan(id: String, slug: String, allowed: Boolean, ownerUsername: String? = null) {
        if (!allowed || state.value.busy) return
        if (!state.value.identity.signedIn) { open(TravelerRoute(Destination.LOGIN)); return }
        if (ownerUsername != null) {
            val profile = state.value.profile.value
            if (profile == null) {
                fetch("clone-profile", { it.profile }, { s, r -> s.copy(profile = r, writeFailure = r.failure ?: s.writeFailure) }, ready = {
                    copyPublishedPlan(id, slug, allowed, ownerUsername)
                }) { runtime.account.profile() }
                return
            }
            if (profile.username.equals(ownerUsername, ignoreCase = true)) {
                mutable.update { it.copy(writeFailure = ReadFailure(409, "OWN_PUBLICATION"), writeFailureJournal = null) }
                return
            }
        }
        itineraryWrite({ runtime.itineraries.clone(id).catalog() }, action = ForegroundWrite.COPY) { detail ->
            val origin = if (id.isNotBlank() && slug.isNotBlank()) CopyOrigin(id, slug, ownerUsername == null) else null
            replace(TravelerRoute(Destination.ITINERARY, detail.itinerary.id, extra = "copy-ready", copiedFrom = origin))
        }
    }

    fun reviewCreatedCopy() {
        val current = state.value
        if (current.busy || current.route.destination != Destination.ITINERARY ||
            current.route.extra != "copy-ready" || !current.identity.signedIn) return
        open(current.route.copy(extra = "copy-summary"))
    }

    fun openCreatedCopy() {
        val current = state.value
        if (current.busy || current.route.destination != Destination.ITINERARY ||
            current.route.extra !in setOf("copy-ready", "copy-summary") || !current.identity.signedIn) return
        // The clone already exists. Editing it never resubmits the clone request.
        if (current.route.extra == "copy-summary" && current.route.copiedFrom != null) {
            open(current.route.copy(extra = "copy-private"))
        } else {
            replace(current.route.copy(extra = "", copiedFrom = null))
        }
    }
    private fun loadGroupInboxPreview() {
        // This is the recipient inbox, never a group manager's list of sent invitations.
        fetch("group-inbox-preview", { ReadState() }, { s, r -> s.copy(groupInboxPreview = r) }) {
            runtime.questGroups.invitations(1, language)
        }
    }

    private fun loadGroups(page: Int = 1) {
        val questId = state.value.route.id.takeIf(String::isNotBlank)
        if (page == 1) {
            reads.remove("group-history")?.cancel()
            mutable.update { it.copy(groupHistory = ReadState(), groupArchiveId = null, groupInboxPreview = ReadState()) }
        }
        fetch("groups", { if (page == 1) ReadState() else it.groups }, { s, r -> s.copy(groups =
            if (page > 1 && r.value != null) r.copy(value = r.value.copy(items = (s.groups.value?.items.orEmpty() + r.value.items).distinctBy { it.id })) else r)
        }, ready = {
            if (page == 1 && questId == null) {
                loadGroupHistory(1)
                loadGroupInboxPreview()
            }
        }) { runtime.questGroups.groups(page, language, questId) }
    }

    fun openGroupArchive(groupId: String) {
        mutable.update { current ->
            val selected = current.copy(groupArchiveId = groupId)
            if (current.busy || selected.groupArchive == null) current else selected
        }
    }

    fun moreGroupHistory() {
        val current = state.value
        if (current.route.destination != Destination.QUEST_GROUPS || current.route.id.isNotEmpty() ||
            current.route.groupChange != null || current.groupHistory.loading || !current.identity.signedIn) return
        val page = current.groupHistory.value
        if (page == null || page.page < page.totalPages) loadGroupHistory((page?.page ?: 0) + 1)
    }

    private fun loadGroupHistory(page: Int) {
        fetch("group-history", { it.groupHistory }, { s, r ->
            val next = r.value
            val merged = if (page > 1 && next != null && next.page == page) {
                val items = (s.groupHistory.value?.items.orEmpty() + next.items).distinctBy { it.groupId }
                r.copy(value = next.copy(items = items))
            } else r
            s.copy(groupHistory = merged, groupArchiveId = s.groupArchiveId.takeIf { merged.failure == null })
        }) { runtime.questGroups.history(page, language) }
    }

    private fun loadGroupChoices(page: Int = 1) {
        fetch("group-choices", { it.groupChoices }, { s, r ->
            val updated = if (page > 1 && r.value != null) r.copy(value = r.value.copy(
                items = (s.groupChoices.value?.items.orEmpty() + r.value.items).distinctBy { it.id })) else r
            s.copy(groupChoices = updated)
        }) { runtime.identity.questCatalog(QuestDiscoveryFilter(participationMode = "group", availability = "active"), page) }
    }

    fun returnToQuestCatalog() {
        val current = state.value
        if (current.busy || (current.route.destination !in setOf(Destination.QUESTS, Destination.QUEST_GROUPS) &&
                !(current.route.destination == Destination.QUEST && current.rejectedQuestAdmission != null))) return
        if (current.groupArchiveId != null) mutable.update { it.copy(groupArchiveId = null) }
        val index = current.stack.indexOfLast { it.destination == Destination.QUESTS && it.extra.isEmpty() }
        if (index < 0 && current.route.destination == Destination.QUEST) replace(TravelerRoute(Destination.QUESTS))
        else if (index < 0) open(TravelerRoute(Destination.QUESTS))
        else {
            reads.values.forEach(Job::cancel)
            reads.clear()
            mutable.update {
                it.copy(stack = it.stack.take(index + 1), nearbyQuests = null,
                    groupChoices = ReadState(), groupInboxPreview = ReadState())
            }
            refresh()
        }
    }

    fun createGroup() {
        val questId = state.value.route.id
        if (questId.isBlank()) return
        groupWrite({ runtime.questGroups.createGroup(questId, language, runtime.newOperationKey()) }, action = ForegroundWrite.CREATE_GROUP) {
            replace(TravelerRoute(Destination.QUEST_GROUP, it.id, QuestGroupCreated))
        }
    }
    fun inviteToGroup(username: String) {
        val before = state.value
        if (!before.route.isQuestGroupManagement || !before.managesCurrentQuestGroup || before.busy ||
            before.groupManagementDraft.username != username || !username.matches(Regex("[a-zA-Z0-9_]{3,20}"))) return
        val group = before.group.value ?: return
        if (group.memberCount >= group.sizeLimit) return
        groupWrite({ runtime.questGroups.invite(group.id, username, language, runtime.newOperationKey()) },
            action = ForegroundWrite.GROUP_INVITE) { invitation ->
            if (state.value.route != before.route || !state.value.managesCurrentQuestGroup ||
                invitation.groupId != group.id || invitation.questId != group.questId || invitation.id.isBlank() ||
                invitation.inviterProfileId != group.managerProfileId || invitation.profileId == group.managerProfileId ||
                invitation.status != "pending") {
                refresh()
                return@groupWrite
            }
            // Use the same scoped sender reader and revocation guard as the sent list.
            mutable.update { it.copy(
                stack = it.stack + TravelerRoute(Destination.QUEST_GROUP_INVITATIONS, group.id) +
                    TravelerRoute(Destination.QUEST_GROUP_INVITATION, invitation.id, QuestInvitationSent),
                groupInvitation = ReadState(invitation), groupInvitations = ReadState(),
                groupManagementDraft = QuestGroupManagementDraft(group.id), saved = false
            ) }
        }
    }
    fun prepareGroupReinvite() {
        val current = state.value
        val username = current.reinvitableUsername ?: return
        val groupId = current.group.value?.id ?: return
        if (runtime.identity.generation != current.identity.generation || current.busy) return
        open(TravelerRoute(Destination.QUEST_GROUP, groupId, QuestGroupInviteDraft))
        if (state.value.groupManagementDraft.username.isBlank()) groupInviteUsername(username)
    }
    fun manageQuestGroup(mode: String = QuestGroupManagementMode) {
        val s = state.value
        if (mode !in setOf(QuestGroupManagementMode, QuestGroupInviteDraft, QuestGroupTransferMode, QuestGroupRosterMode)) return
        if (s.managesCurrentQuestGroup && !s.busy && s.identity.generation == runtime.identity.generation)
            open(s.route.copy(extra = mode, inboxId = null))
    }
    fun groupInviteUsername(value: String) {
        if (state.value.route.isQuestGroupManagement && !state.value.busy)
            mutable.update { it.copy(groupManagementDraft = QuestGroupManagementDraft(it.route.id, value)) }
    }
    fun revokeGroupInvitation(review: DecisionReview.GroupInvite) {
        if (!review.allowed(state.value)) return
        groupWrite({ runtime.questGroups.cancelInvitation(review.groupId, review.id, runtime.newOperationKey()) }) {
            // A 204 contains no authoritative decision date. Invalidate both projections and re-read.
            mutable.update { it.copy(groupInvitations = ReadState(), groupInvitation = ReadState()) }
            refresh()
        }
    }
    fun decideGroupInvitation(accept: Boolean) = groupWrite({ runtime.questGroups.decideInvitation(state.value.route.id, accept, language, runtime.newOperationKey()) },
        action = if (accept) ForegroundWrite.GROUP_ACCEPT else ForegroundWrite.GROUP_DECLINE) {
        reconcileGroupInvitation(it)
        if (accept) replace(TravelerRoute(Destination.QUEST_GROUP, it.groupId))
        else if (it.status == "declined" && it.id == state.value.route.id && it.profileId == state.value.profile.value?.profileId) {
            mutable.update { s -> s.copy(groupInvitation = ReadState(it),
                stack = s.stack.dropLast(1) + s.route.copy(extra = QuestInvitationDeclined)) }
        } else back()
    }
    /** Only validated server acknowledgements/authorized reads reach here; preserve paging and order. */
    private fun reconcileGroupInvitation(invitation: QuestGroupInvitation) {
        mutable.update { s -> s.copy(groupInvitations = s.groupInvitations.copy(value = s.groupInvitations.value?.let { batch ->
            batch.copy(items = batch.items.map { if (it.id == invitation.id) invitation else it })
        })) }
    }
    fun leaveGroup(disband: Boolean) = groupWrite({ if (disband) runtime.questGroups.disbandGroup(state.value.route.id, runtime.newOperationKey())
        else runtime.questGroups.leaveGroup(state.value.route.id, runtime.newOperationKey()) }, action = ForegroundWrite.GROUP_CHANGE) {
        mutable.update { it.afterGroupRemoval(disband) }
    }
    fun transferGroup(profileId: String) = groupWrite({
        runtime.questGroups.transferManager(state.value.route.id, profileId, language, runtime.newOperationKey())
    }, action = ForegroundWrite.GROUP_CHANGE) { updated ->
        if (updated.id != state.value.route.id || updated.managerProfileId != profileId) {
            refresh()
        } else {
            mutable.update { current ->
                val manager = current.groupMembers.value?.items?.firstOrNull { it.profileId == profileId }
                    ?.displayName?.takeIf { it.isNotBlank() }
                current.afterGroupChange(QuestGroupChange.Transferred(updated.id, manager))
            }
        }
    }
    fun closeGroupChange(openTransferredGroup: Boolean) {
        val change = state.value.route.groupChange ?: return
        if (state.value.busy) return
        mutable.update { it.copy(stack = it.stack.dropLast(1) + it.route.copy(groupChange = null)) }
        if (openTransferredGroup && change is QuestGroupChange.Transferred) {
            open(TravelerRoute(Destination.QUEST_GROUP, change.groupId, QuestAfterTransfer))
        } else refresh()
    }
    private fun <T> groupWrite(call: suspend () -> CatalogResult<T>, action: ForegroundWrite? = null, success: suspend (T) -> Unit) {
        if (state.value.identity.generation != runtime.identity.generation) return
        write(call, journal = MutationJournal.QUEST_GROUP, action = action, success = success)
    }

    private fun loadGroupInvitations(page: Int = 1) {
        val route = state.value.route
        val append = page > 1
        if (route.destination == Destination.QUEST_GROUP_INVITATIONS && !append && groupInvitationsRoute != route) {
            reads.remove("groupInvitations")?.cancel()
            mutable.update { it.copy(groupInvitations = ReadState(), groupInvitationsAppending = false, groupInvitationsAppendFailure = null) }
        }
        val current = state.value
        if (route.destination != Destination.QUEST_GROUP_INVITATIONS || current.groupInvitations.loading || current.groupInvitationsAppending ||
            append && (current.groupInvitationsAppendFailure?.retryAtMillis ?: 0) > now()) return
        if (!append) groupInvitationsRoute = route
        fetch("groupInvitations", { if (append) it.groupInvitations.copy(failure = it.groupInvitationsAppendFailure) else it.groupInvitations }, { s, r ->
            if (append && r.failure?.status in setOf(401,403,404))
                s.copy(groupInvitations = r.copy(value = null), groupInvitationsAppending = false, groupInvitationsAppendFailure = null)
            else if (append) s.copy(groupInvitationsAppending = r.loading, groupInvitationsAppendFailure = r.failure,
                groupInvitations = if (!r.loading && r.failure == null && r.value != null)
                    r.copy(value = r.value.copy(items = (s.groupInvitations.value?.items.orEmpty() + r.value.items).distinctBy { it.id })) else s.groupInvitations)
            else s.copy(groupInvitations = r, groupInvitationsAppending = false, groupInvitationsAppendFailure = null,
                groupInvitationsScrollIndex = 0, groupInvitationsScrollOffset = 0)
        }) { runtime.questGroups.invitations(page, language, route.id.takeIf(String::isNotBlank)) }
    }
    fun returnToSendingGroup() {
        val current = state.value
        if (current.busy || !current.isSentGroupInvitation) return
        val id = current.groupInvitation.value?.groupId ?: return
        val stack = current.stack
        val index = stack.indexOfLast { it.destination == Destination.QUEST_GROUP && it.id == id &&
            (it.extra.isEmpty() || it.extra == QuestGroupCreated) }
        if (index < 0) {
            open(TravelerRoute(Destination.QUEST_GROUP, id))
            return
        }
        reads.values.forEach(Job::cancel)
        reads.clear()
        mutable.update { it.copy(stack = stack.take(index + 1), groupInvitation = ReadState(),
            groupInvitations = ReadState(), writeFailure = null, saved = false, feedback = null) }
        refresh()
    }

    fun openGroupInvitation(id: String, index: Int, offset: Int) {
        mutable.update { it.copy(groupInvitationsScrollIndex = index, groupInvitationsScrollOffset = offset) }
        open(TravelerRoute(Destination.QUEST_GROUP_INVITATION, id))
    }
    private fun loadOpenTrips(cursor: String? = null, keepContent: Boolean = false) {
        val query = state.value.query
        val filter = state.value.discoveryFilter
        fetch("openTrips", { if (cursor == null && !keepContent) ReadState() else it.openTrips }, { s, r ->
            s.copy(openTrips = if (cursor != null && r.value != null && s.openTrips.value != null)
                r.copy(value = r.value.copy(items = (s.openTrips.value.items + r.value.items).distinctBy { it.id })) else r) }) {
            runtime.trips.openTrips(OpenTripQuery(query = query, locationId = filter.locationId,
                fromDate = filter.fromDate, toDate = filter.toDate, cursor = cursor, soloFriendly = filter.soloFriendly)) }
    }
    private fun moreApplications(cursor: String) {
        val route = state.value.route
        fetch("applications", { it.applications }, { s, r -> s.copy(applications = if (r.value != null)
            r.copy(value = r.value.copy(items = (s.applications.value?.items.orEmpty() + r.value.items).distinctBy { it.id })) else r) }) {
            if (route.destination == Destination.APPLICATIONS) runtime.trips.myTripApplications(cursor = cursor)
            else runtime.trips.tripApplications(route.id, cursor)
        }
    }
    /** Only counts survive a profile refresh, not application messages or other private row data. */
    private fun loadProfileTotals(profileId: String) {
        val locale = language
        fetch("profile-totals", { ReadState() }, { s, r -> s.copy(profileTotals = r) }) {
            coroutineScope {
                val mine = async { runtime.trips.allMyTrips() }
                val plans = async { (runtime.itineraries.mine() as? CatalogResult.Ready)?.value }
                val applications = async { runtime.trips.applicationCount() }
                val groups = async { runtime.questGroups.pendingGroups(profileId, locale) }
                val invitations = async { (runtime.trips.allTripInvitations() as? CatalogResult.Ready)?.value }
                val managed = (mine.await() as? CatalogResult.Ready)?.value?.items?.singleManagedOpenTrip()
                val incoming = managed?.let { runtime.trips.applicationCount(it.id) }
                val totals = plans.await()?.takeIf { list -> list.all { it.visibility in setOf("public", "private") } }
                    ?.let { list -> list.count { it.visibility == "private" } to list.count { it.visibility == "public" } }
                val count = invitations.await()?.pendingTrips()?.size
                val total = groups.await()?.let { count?.plus(it) }
                CatalogResult.Ready(ProfileTotals(savedPlans = totals, invitations = total, requests = applications.await(),
                    managedTripId = managed?.id, incoming = incoming))
            }
        }
    }

    private fun loadTripTotals(rows: List<TravelerTrip>) {
        val managed = rows.singleManagedOpenTrip()
        val locale = language
        val owner = state.value.profile.value?.profileId
        fetch("trip-totals", { ReadState() }, { s, r -> s.copy(profileTotals = r) }) {
            val groups = owner?.let { runtime.questGroups.pendingGroups(it, locale) }
            val incoming = managed?.let { runtime.trips.applicationCount(it.id) }
            CatalogResult.Ready(ProfileTotals(groupInvitations = groups, managedTripId = managed?.id, incoming = incoming))
        }
    }

    private fun loadMyTrips(cursor: String? = null) {
        if (cursor != null && (state.value.trips.loading || state.value.tripListCursor != cursor)) return
        val previous = if (cursor == null) emptyList() else state.value.trips.value.orEmpty()
        fetch<MyTripPage>("trips", { current ->
            ReadState(current.trips.value?.let { MyTripPage(it, current.tripListCursor) },
                current.trips.loading, current.trips.failure)
        }, { current, result ->
            val loaded = result.value
            val succeeded = !result.loading && result.failure == null
            val items = if (succeeded && loaded != null) (previous + loaded.items).distinctBy { it.id } else loaded?.items
            current.copy(trips = ReadState(items, result.loading, result.failure), tripListCursor = when {
                loaded == null -> null
                !succeeded -> current.tripListCursor
                (items?.size ?: 0) <= previous.size -> null
                else -> loaded.nextCursor
            })
        }, ready = { page ->
            if (state.value.route.extra.isBlank() && page.items.any { it.isHistory }) loadTripTotals(page.items)
        }) { if (cursor == null) runtime.trips.allMyTrips() else runtime.trips.myTripPage(cursor) }
    }

    private fun loadRecipientInvitations(cursor: String? = null) {
        if (state.value.route.destination !in setOf(Destination.INVITATIONS, Destination.TRIPS, Destination.OPEN_TRIPS) || state.value.route.id.isNotBlank()) return
        val source = state.value.route
        val completeInbox = source.destination in setOf(Destination.OPEN_TRIPS, Destination.TRIPS) ||
            (source.destination == Destination.INVITATIONS && (source.pendingTripsOnly || source.extra.isNotBlank()))
        fetch("recipient-invitations", { s -> if (cursor == null) s.recipientInvitations else
            ReadState(s.recipientInvitations.value, s.recipientInvitationsAppending, s.recipientInvitationsAppendFailure) }, { s, r ->
            when {
                cursor == null -> s.copy(recipientInvitations = r, recipientInvitationsRetryCursor = null,
                    recipientInvitationsAppending = false, recipientInvitationsAppendFailure = null)
                r.loading -> s.copy(recipientInvitationsAppending = true, recipientInvitationsAppendFailure = null,
                    recipientInvitationsRetryCursor = cursor)
                r.failure != null -> s.copy(recipientInvitationsAppending = false, recipientInvitationsAppendFailure = r.failure,
                    recipientInvitationsRetryCursor = cursor, recipientInvitations = if (r.failure.status in setOf(401, 403, 404)) ReadState(failure = r.failure) else s.recipientInvitations)
                else -> s.copy(recipientInvitations = r.copy(value = r.value?.copy(items =
                    (s.recipientInvitations.value?.items.orEmpty() + r.value.items).distinctBy { it.id })),
                    recipientInvitationsAppending = false, recipientInvitationsAppendFailure = null, recipientInvitationsRetryCursor = null)
            }
        }) { if (completeInbox) runtime.trips.allTripInvitations() else runtime.trips.myInvitations(cursor) }
    }

    fun retryRecipientInvitations() {
        if (!state.value.recipientInvitations.loading && !state.value.recipientInvitationsAppending)
            loadRecipientInvitations(state.value.recipientInvitationsRetryCursor.takeIf { state.value.recipientInvitations.value != null })
    }
    /** Return only to an existing catalog origin, preserving that origin's filter/query. */
    fun returnApplicationCatalog() {
        val current = state.value; val index = current.applicationCatalogIndex ?: return
        if (current.busy || current.application.loading) return
        reads.values.forEach(Job::cancel); reads.clear()
        mutable.update { s ->
            val restored = s.copy(stack = s.stack.take(index + 1), writeFailure = null, saved = false, feedback = null)
            restored.copy(query = discoveryQueries[restored.discoverySearchOrigin].orEmpty())
        }
        refresh()
    }
    fun more() {
        val s = state.value
        when (s.route.destination) {
            Destination.TRIPS -> if (!s.trips.loading && s.trips.failure == null) s.tripListCursor?.let(::loadMyTrips)
            Destination.INVITATIONS -> if (s.route.id.isBlank() && !s.recipientInvitations.loading &&
                !s.recipientInvitationsAppending && s.recipientInvitationsAppendFailure == null)
                s.recipientInvitations.value?.nextCursor?.let(::loadRecipientInvitations)
            Destination.QUEST_GROUPS -> s.groups.value?.takeIf { it.page < it.totalPages }?.let { loadGroups(it.page + 1) }
            Destination.QUEST_GROUP_INVITATIONS -> s.groupInvitations.value?.takeIf { !s.groupInvitations.loading && !s.groupInvitationsAppending && it.page < it.totalPages }?.let { loadGroupInvitations(it.page + 1) }
            Destination.APPLICATIONS, Destination.TRIP_APPLICATIONS -> if (!s.applications.loading) s.applications.value?.nextCursor?.let(::moreApplications)
            Destination.APPLY -> if (!s.openTripStops.loading) s.openTripStops.value?.nextCursor?.let { cursor ->
                fetch("openTripStops", { it.openTripStops }, { old, r -> old.copy(openTripStops = if (r.value != null)
                    r.copy(value = r.value.copy(items = (old.openTripStops.value?.items.orEmpty() + r.value.items).distinctBy { Triple(it.spot.id, it.day, it.position) })) else r) }) {
                    runtime.trips.openTripStops(s.route.id, cursor)
                }
            }
            Destination.COMMUNITY -> when (s.communityTab) { 0 -> if (s.publicCanRequestNext && !s.publicPlans.loading) publicPlans(s.publicPage + 1)
                1 -> s.openTrips.value?.nextCursor?.let(::loadOpenTrips); else -> s.catalog.value?.takeIf { it.page < it.totalPages }?.let { catalog(it.page + 1) } }
            Destination.SAVED_SPOTS -> s.savedSpots.value?.takeIf { it.page < it.totalPages }?.let { loadSaved(it.page + 1) }
            Destination.OPEN_TRIPS -> s.openTrips.value?.nextCursor?.let(::loadOpenTrips)
            Destination.CATALOG, Destination.EXPLORER, Destination.ADD_SPOT ->
                s.catalog.value?.takeIf { it.page < it.totalPages }?.let { catalog(it.page + 1) }
            Destination.QUESTS -> if (s.route.extra == GroupQuestPicker) {
                s.groupChoices.value?.takeIf { !s.groupChoices.loading && it.page < it.totalPages }?.let { loadGroupChoices(it.page + 1) }
            } else if (!s.questBrowse.taken) s.quests.value?.takeIf { !s.quests.loading && s.quests.failure == null && it.page < it.totalPages }?.let { loadQuestCatalog(it.page + 1) }
            Destination.NOTIFICATIONS -> s.notifications.value?.takeIf { !s.notifications.loading && it.page < it.totalPages }?.let { loadNotifications(it.page + 1) }
            Destination.PUBLIC_PROFILE -> when {
                s.route.extra == "badge-gallery" -> s.publicBadges.value?.takeIf { !s.publicBadges.loading && s.publicBadges.failure == null && it.page < it.totalPages }?.let { loadPublicProfileContent(it.page + 1) }
                s.viewingOwnSpots -> s.savedSpots.value?.takeIf {
                    !s.savedSpots.loading && s.savedSpots.failure == null && it.page < it.totalPages
                }?.let { loadSaved(it.page + 1) }
                s.route.extra == "spots" -> s.profileSpots.nextGalleryPage()?.let { loadPublicProfileContent(it) }
                else -> s.profilePlans.nextGalleryPage()?.let { loadPublicProfileContent(it) }
            }
            else -> Unit
        }
    }

    fun acknowledgeExpiredSession() = mutable.update { current ->
        if (current.sessionExpiry != null && !current.identity.signedIn && current.route.destination == Destination.LOGIN)
            current.copy(sessionExpiry = null, passwordLogin = PasswordLoginPhase.REVIEWED)
        else current
    }

    fun login(email: String, password: String) {
        val current = state.value
        if (current.route.destination != Destination.LOGIN || current.identity.signedIn || current.identity.busy ||
            current.loginRejected || current.passwordChanged || current.sessionExpiry != null || current.identity.retryAtMillis > now() || !email.contains('@') || password.isBlank()) return
        auth(passwordLogin = true) { runtime.identity.login(email.trim(), password) }
    }
    suspend fun googleSignInChallenge(): GoogleSignInChallenge? {
        val initial = state.value
        if (initial.route.destination != Destination.LOGIN || initial.passwordChanged ||
            initial.identity.signedIn || initial.busy || initial.identity.busy ||
            maxOf(initial.identity.retryAtMillis, initial.writeFailure?.retryAtMillis ?: 0L) > now()) return null
        val epoch = runtime.identity.generation
        mutable.update { it.copy(writeFailure = null) }
        val result = withContext(worker) { runtime.identity.googleSignInChallenge() }
        if (state.value.route != initial.route || runtime.identity.generation != epoch) return null
        val challenge = ReadState<GoogleSignInChallenge>().result(result, now())
        mutable.update { it.copy(writeFailure = challenge.failure) }
        return challenge.value
    }
    fun loginGoogle(idToken: String, challengeId: String) {
        if (state.value.route.destination == Destination.LOGIN && !state.value.identity.signedIn)
            auth { runtime.identity.loginGoogle(idToken, challengeId) }
    }
    fun googleUnavailable() { mutable.update { it.copy(writeFailure = ReadFailure(0, "GOOGLE_UNAVAILABLE")) } }
    fun imageUnavailable() { mutable.update { it.copy(writeFailure = ReadFailure(422, "IMAGE_UNAVAILABLE")) } }
    fun reviewVerificationResend(review: Boolean) {
        mutable.update {
            if (it.busy || it.identity.busy || it.route.destination != Destination.VERIFY) it
            else it.copy(verificationStep = if (review) VerificationStep.RESEND else VerificationStep.INPUT,
                writeFailure = null)
        }
    }

    fun correctVerificationEmail() {
        if (state.value.busy || state.value.route.destination != Destination.VERIFY) return
        mutable.update { it.copy(verificationStep = VerificationStep.INPUT, verificationEmail = "",
            verificationRetryAt = 0, verificationResent = false, unknownOutcome = false) }
        replace(TravelerRoute(Destination.REGISTER))
    }

    fun verify(email: String, code: String) {
        if (!email.contains('@') || !validVerificationCode(code)) return
        mutable.update { it.copy(verificationResent = false) }
        auth(verifying = true) { runtime.identity.verifyEmail(email.trim(), code) }
    }
    fun resendVerification(email: String) {
        val current = state.value
        if (current.route.destination != Destination.VERIFY || current.identity.busy || !email.contains('@') ||
            (current.verificationEmail.isNotEmpty() && email.trim() != current.verificationEmail) ||
            now() < current.verificationRetryAt) return
        write(checkConsent = false, call = { runtime.registration.resend(email.trim()).catalog() }) { seconds ->
            mutable.update { it.copy(verificationRetryAt = now() + seconds.coerceAtLeast(0).toLong() * 1000,
                verificationEmail = email.trim(), verificationResent = true, verificationStep = VerificationStep.INPUT) }
        }
    }
    private fun auth(passwordLogin: Boolean = false, verifying: Boolean = false, action: suspend () -> Unit) {
        if (state.value.busy) return
        mutable.update { it.copy(busy = true, writeFailure = null,
            passwordLogin = if (passwordLogin) PasswordLoginPhase.SUBMITTING else PasswordLoginPhase.IDLE) }
        viewModelScope.launch {
            try {
                withContext(worker) { action() }
                val identity = runtime.identity.view.first()
                val rejected = passwordLogin && !identity.signedIn && !identity.accountRecoveryRequired &&
                    identity.failure?.status == 401 && identity.failure.code == "UNAUTHORIZED"
                mutable.update { it.copy(identity = identity, busy = false,
                    verificationEmail = if (identity.signedIn) "" else it.verificationEmail,
                    verificationStep = when {
                        !verifying || it.route.destination != Destination.VERIFY || identity.signedIn -> VerificationStep.INPUT
                        identity.failure?.verificationIssue == VerificationIssue.INVALID -> VerificationStep.INVALID
                        identity.failure?.verificationIssue == VerificationIssue.EXPIRED -> VerificationStep.EXPIRED
                        else -> VerificationStep.INPUT
                    },
                    passwordLogin = if (rejected) PasswordLoginPhase.REJECTED else PasswordLoginPhase.IDLE) }
                if (identity.signedIn) {
                    mutable.update { current ->
                        val stack = signedInStack(current.stack)
                        current.copy(stack = stack, tab = rootTab(stack))
                    }
                    refresh()
                }
                else if (identity.googleRestartRequired && state.value.route.destination == Destination.REGISTER) {
                    mutable.update { it.copy(stack = listOf(TravelerRoute(Destination.LOGIN)),
                        registrationDocument = null) }
                } else if (identity.googleOnboardingRequired) { open(TravelerRoute(Destination.REGISTER)) }
            } finally {
                mutable.update { it.copy(busy = false,
                    passwordLogin = if (it.passwordLogin == PasswordLoginPhase.SUBMITTING) PasswordLoginPhase.IDLE else it.passwordLogin) }
            }
        }
    }
    private fun initializeQuestCatalog() {
        val route = state.value.route
        if (state.value.questBrowse.scope == route.id) return
        mutable.update { it.copy(questBrowse = QuestBrowseState(scope = route.id, taken = route.extra == QuestParticipationList,
            filter = QuestDiscoveryFilter(locationId = route.id.takeIf(String::isNotBlank), excludeTaken = route.id.isNotBlank(),
                participationMode = null,
                availability = "active".takeIf { route.id.isNotBlank() })), quests = ReadState()) }
    }
    private fun loadQuestCatalog(page: Int = 1) {
        val browse = state.value.questBrowse
        if (browse.taken) {
            fetch("taken-quests", { it.questBrowse.takenRows }, { old, read ->
                if (old.questBrowse.revision == browse.revision) old.copy(questBrowse = old.questBrowse.copy(takenRows = read)) else old
            }) { runtime.identity.takenQuests(null) }
        } else fetch("quests", { it.quests }, { old, read ->
            if (old.questBrowse.revision != browse.revision) old else old.copy(questBrowse = old.questBrowse.copy(requestedPage = page), quests = if (page > 1 && read.value != null)
                read.copy(value = read.value.copy(items = (old.quests.value?.items.orEmpty() + read.value.items).distinctBy { it.id })) else read)
        }) { runtime.identity.questCatalog(browse.filter, page) }
    }
    fun retryQuestCatalog() {
        val current = state.value
        if (current.route.destination == Destination.QUESTS && !current.questBrowse.taken &&
            !current.quests.loading && current.quests.failure != null) loadQuestCatalog(current.questBrowse.requestedPage)
    }
    fun showNearbyStep(step: NearbyStep?) {
        val current = state.value
        if (current.route.destination != Destination.QUESTS || !current.identity.signedIn ||
            current.busy || step == NearbyStep.RESULTS) return
        reads.remove("nearby-quests")?.cancel()
        mutable.update { it.copy(nearbyQuests = step?.let { next -> NearbyQuests(next) }) }
    }

    fun findNearbyQuests(next: Boolean = false) {
        val current = state.value
        val nearby = current.nearbyQuests ?: return
        if (current.route.destination != Destination.QUESTS || !current.identity.signedIn || current.busy ||
            current.identity.busy || nearby.step == NearbyStep.OPTIONS || nearby.result.loading ||
            current.identity.retryAtMillis > now()) return
        val page = if (next) {
            val last = nearby.result.value ?: return
            if (last.page >= last.totalPages || last.page < 1) return
            last.page + 1
        } else 1
        val initial = NearbyQuests(NearbyStep.RESULTS, if (next) nearby.result else ReadState())
        mutable.update { it.copy(nearbyQuests = initial) }
        fetch("nearby-quests", { it.nearbyQuests?.result ?: ReadState() }, { s, r ->
            s.copy(nearbyQuests = s.nearbyQuests?.copy(result = r))
        }) { runtime.identity.revealNearby(page) }
    }

    fun questCollection(taken: Boolean) {
        val current = state.value
        if (current.busy || current.route.destination != Destination.QUESTS || current.questBrowse.taken == taken) return
        reads.remove("quests")?.cancel(); reads.remove("taken-quests")?.cancel()
        mutable.update { it.copy(quests = ReadState(), questBrowse = it.questBrowse.copy(taken = taken,
            revision = it.questBrowse.revision + 1, takenRows = ReadState())) }
        loadQuestCatalog()
    }
    fun questMode(mode: String?, checkInOnly: Boolean = false) {
        val current = state.value
        if (current.busy || current.route.destination != Destination.QUESTS || current.questBrowse.taken || mode != null && mode !in setOf("personal", "group") ||
            (checkInOnly && mode == "group") ||
            (current.questBrowse.filter.participationMode == mode && current.questBrowse.filter.checkInOnly == checkInOnly)) return
        reads.remove("quests")?.cancel(); reads.remove("taken-quests")?.cancel()
        mutable.update { it.copy(quests = ReadState(), questBrowse = it.questBrowse.copy(
            filter = it.questBrowse.filter.copy(participationMode = mode, checkInOnly = checkInOnly),
            draft = null, revision = it.questBrowse.revision + 1, takenRows = ReadState())) }
        loadQuestCatalog()
    }
    fun openQuestFilter() {
        if (state.value.route.destination != Destination.QUESTS || state.value.questBrowse.taken) return
        mutable.update { old -> old.copy(questBrowse = old.questBrowse.copy(draft = old.questBrowse.draft ?: old.questBrowse.filter.let { filter ->
            QuestFilterDraft(filter.minXP?.toString().orEmpty(), filter.maxXP?.toString().orEmpty(), filter.locationId?.let { LocationReference(it, filter.locationName.orEmpty(), "", "") }, personal = filter.participationMode == "personal")
        })) }
        open(TravelerRoute(Destination.QUEST_FILTER))
    }
    fun questXpDraft(minimum: String? = null, maximum: String? = null) {
        if (state.value.route.destination != Destination.QUEST_FILTER) return
        mutable.update { old -> val draft = old.questBrowse.draft ?: QuestFilterDraft()
            old.copy(questBrowse = old.questBrowse.copy(draft = draft.copy(minimum = minimum ?: draft.minimum, maximum = maximum ?: draft.maximum))) }
    }
    fun personalQuestDraft(personal: Boolean) {
        if (state.value.route.destination != Destination.QUEST_FILTER) return
        mutable.update { it.copy(questBrowse = it.questBrowse.copy(draft = it.questBrowse.draft?.copy(personal = personal))) }
    }
    fun resetQuestFilterDraft() {
        if (state.value.route.destination == Destination.QUEST_FILTER) mutable.update { it.copy(questBrowse = it.questBrowse.copy(draft = QuestFilterDraft())) }
    }
    fun applyQuestFilter() {
        val current = state.value; val draft = current.questBrowse.draft ?: return
        if (current.busy || current.route.destination != Destination.QUEST_FILTER || !draft.valid) return
        mutable.update { it.copy(quests = ReadState(), questBrowse = it.questBrowse.copy(revision = it.questBrowse.revision + 1,
            filter = it.questBrowse.filter.copy(participationMode = if (draft.personal) "personal" else it.questBrowse.filter.participationMode?.takeIf { mode -> mode == "group" },
                minXP = draft.minimum.toIntOrNull(), maxXP = draft.maximum.toIntOrNull(),
                locationId = draft.location?.id, locationName = draft.location?.name), pickerOpen = false)) }
        back()
    }
    fun clearQuestFilters() {
        if (state.value.route.destination != Destination.QUESTS) return
        reads.remove("quests")?.cancel()
        mutable.update { it.copy(quests = ReadState(), questBrowse = it.questBrowse.copy(revision = it.questBrowse.revision + 1,
            filter = it.questBrowse.filter.copy(minXP = null, maxXP = null, locationId = null, locationName = null,
                participationMode = null), draft = null)) }
        loadQuestCatalog()
    }
    private fun loadQuestFilterLocation() {
        val filter = state.value.questBrowse.filter
        val id = filter.locationId?.takeIf { filter.locationName.isNullOrBlank() } ?: return
        fetch("quest-filter-location", { ReadState<CatalogEntry>() }, { old, _ -> old }, ready = { entry ->
            if (entry.id == id) mutable.update { old ->
                if (old.questBrowse.filter.locationId != id) old else old.copy(questBrowse = old.questBrowse.copy(
                    filter = old.questBrowse.filter.copy(locationName = entry.title), draft = old.questBrowse.draft?.let { draft ->
                        if (draft.location?.id == id) draft.copy(location = draft.location.copy(name = entry.title)) else draft }))
            }
        }) { runtime.catalog.detail(CatalogEntry(id, id, "", null, CatalogKind.LOCATION, null), language) }
    }
    fun openQuestLocationPicker() {
        if (state.value.route.destination != Destination.QUEST_FILTER) return
        mutable.update { it.copy(questBrowse = it.questBrowse.copy(pickerOpen = true, pickerQuery = "")) }
        loadQuestPickerLocations()
    }
    fun closeQuestLocationPicker() {
        reads.remove("quest-picker")?.cancel()
        mutable.update { it.copy(questBrowse = it.questBrowse.copy(pickerOpen = false)) }
    }
    fun questLocationQuery(query: String) {
        if (!state.value.questBrowse.pickerOpen) return
        mutable.update { it.copy(questBrowse = it.questBrowse.copy(pickerQuery = query, pickerRows = ReadState())) }
        loadQuestPickerLocations()
    }
    fun loadQuestPickerLocations() {
        val query = state.value.questBrowse.pickerQuery
        if (!state.value.questBrowse.pickerOpen) return
        fetch("quest-picker", { it.questBrowse.pickerRows }, { old, r ->
            if (old.questBrowse.pickerOpen && old.questBrowse.pickerQuery == query) old.copy(questBrowse = old.questBrowse.copy(pickerRows = r)) else old
        }) {
            if (query.isBlank()) runtime.catalog.topLocations(language, 20)
            else if (query.trim().length < 3) CatalogResult.Ready(emptyList())
            else { delay(300); runtime.catalog.searchLocations(query.trim(), language) }
        }
    }
    fun selectQuestFilterLocation(entry: CatalogEntry?) {
        if (!state.value.questBrowse.pickerOpen || entry != null && entry.kind != CatalogKind.LOCATION) return
        mutable.update { old -> old.copy(questBrowse = old.questBrowse.copy(draft = (old.questBrowse.draft ?: QuestFilterDraft()).copy(
            location = entry?.let { LocationReference(it.id, it.title, it.slug, it.locationLevel.orEmpty()) }), pickerOpen = false)) }
        reads.remove("quest-picker")?.cancel()
    }
    fun loadQuestSpot(id: String) {
        val current = state.value
        val readerSpot = current.route.destination == Destination.QUEST && current.quest.value?.steps?.any { it.spotId == id } == true
        val activitySpot = current.activityContext()?.question?.spotId == id
        if (!readerSpot && !activitySpot) return
        fetch("quest-spot-$id", { it.questSpots[id] ?: ReadState() }, { old, r -> old.copy(questSpots = old.questSpots + (id to r)) }) {
            when (val result = runtime.catalog.detail(CatalogEntry(id, id, "", null, CatalogKind.SPOT, null), language)) {
                is CatalogResult.Ready -> if (result.value.id == id && result.value.kind == CatalogKind.SPOT) result else CatalogResult.InvalidResponse
                else -> result
            }
        }
    }
    fun logout() = auth { runtime.identity.logout() }
    fun checkRewardProgress() {
        val current = state.value
        val completed = current.completedQuest() ?: return
        if (current.syncingReward || current.busy || current.identity.busy || !current.identity.signedIn ||
            runtime.identity.generation != current.identity.generation || !current.rewardNeedsSync(completed)) return
        mutable.update { it.copy(syncingReward = true) }
        viewModelScope.launch {
            try {
                // Reload Passport only. Never resubmit the accepted answer or check-in.
                withContext(worker) { runtime.identity.refreshPassportProgress() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep the mismatch visible for a subsequent, explicit check.
            } finally {
                mutable.update { if (it.identity.generation == current.identity.generation) it.copy(syncingReward = false) else it }
            }
        }
    }

    fun takeQuest() {
        val current = state.value; val quest = current.quest.value ?: return
        if (current.route.destination != Destination.QUEST || current.quest.loading || current.quest.failure != null || current.rejectedQuestAdmission != null || !quest.canTake(current.identity)) return
        progressAction(ForegroundWrite.START_QUEST) { runtime.identity.takeQuest() }
    }
    fun continueQuest() {
        val current = state.value; val owner = current.quest.value?.boundOwner() ?: return
        if (current.route.destination != Destination.QUEST || current.quest.loading || current.quest.failure != null || owner.status != "active" || owner.participation == null) return
        progressAction(resumeId = owner.participation.id) { runtime.identity.continueQuest() }
    }
    fun continueQuest(id: String) {
        if (id.isNotBlank()) progressAction(resumeId = id) { runtime.identity.continueQuest(id) }
    }
    private fun progressAction(progress: ForegroundWrite? = null, resumeId: String? = null, action: suspend () -> Unit) {
        val initial = state.value
        if (initial.busy || initial.identity.busy || !initial.identity.signedIn || initial.identity.generation != runtime.identity.generation) return
        mutable.update { it.copy(busy = true, foregroundWrite = progress) }
        viewModelScope.launch {
            try {
                withContext(worker) { if (runtime.identity.generation == initial.identity.generation) action() }
                val current = runtime.identity.view.first()
                if (state.value.route == initial.route && runtime.identity.generation == initial.identity.generation) {
                    val quotaRejected = progress == ForegroundWrite.START_QUEST && current.signedIn &&
                        current.generation == initial.identity.generation && current.failure?.status == 409 &&
                        current.failure.code == "QUEST_QUOTA_EXHAUSTED"
                    mutable.update {
                        it.copy(identity = current, busy = false, foregroundWrite = null,
                            rejectedQuestAdmission = if (quotaRejected) initial.quest.value?.card?.id else null)
                    }
                    val running = current.running
                    if (current.signedIn && current.generation == initial.identity.generation && current.failure == null &&
                        running != null && (resumeId == null || running.id == resumeId)) {
                        val homeResume = initial.route.destination == Destination.HOME && resumeId == running.id &&
                            initial.identity.passport?.running?.any { it.id == resumeId && it.status == "active" } == true
                        val step = if (homeResume && current.executionConfigured && !current.completed && !current.busy)
                            running.resumeStep() else null
                        if (step != null) open(TravelerRoute(Destination.QUEST_ACTIVITY, step, running.id))
                        else openRoute(TravelerRoute(Destination.QUEST_PROGRESS, running.id), loadedParticipationId = resumeId)
                    }
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { if (runtime.identity.generation == initial.identity.generation) mutable.update { it.copy(writeFailure = ReadFailure()) } }
            finally { if (state.value.route == initial.route && runtime.identity.generation == initial.identity.generation) mutable.update { it.copy(busy = false, foregroundWrite = null) } }
        }
    }
    fun activity(id: String) {
        if (state.value.pausedParticipation() != null || state.value.expiredParticipation()) return
        open(TravelerRoute(Destination.QUEST_ACTIVITY, id, state.value.identity.running?.id.orEmpty()))
    }
    fun answer(value: String) = identityAction { runtime.identity.answer(value) }
    private var locationEvidenceJob: Job? = null

    fun checkGpsStatus() {
        val current = state.value
        val question = current.identity.question ?: return
        if (current.route.destination != Destination.QUEST_ACTIVITY || current.route.id != question.id ||
            question.kind != QuestActivityKind.GPS || !current.identity.gpsSubmissionPending ||
            current.route.extra != current.identity.running?.id || current.identity.generation != runtime.identity.generation ||
            question.participationId?.let { it != current.route.extra } == true) return
        identityAction { runtime.identity.checkGpsStatus(current.route.extra, question.id) }
    }

    fun gps(submit: Boolean = false) {
        val current = state.value
        val question = current.identity.question ?: return
        if (current.route.destination != Destination.QUEST_ACTIVITY || current.route.id != question.id ||
            question.kind != QuestActivityKind.GPS || current.identity.busy ||
            current.identity.generation != runtime.identity.generation ||
            question.participationId?.let { it != current.route.extra } == true) return
        if (submit) {
            if (current.identity.gpsReady || (current.identity.gpsSubmissionPending && current.identity.gpsRetryAvailable))
                identityAction { runtime.identity.submitGps() }
        } else if (locationEvidenceJob?.isActive != true && !current.identity.gpsSubmissionPending &&
            !current.identity.gpsCollectionBlocked) {
            locationEvidenceJob = viewModelScope.launch(worker) { runtime.identity.collectGps() }
        }
    }
    fun stopLocationEvidence() {
        locationEvidenceJob?.cancel()
        locationEvidenceJob = null
    }
    private fun identityAction(action: suspend () -> Unit) {
        if (state.value.identity.busy) return
        viewModelScope.launch(worker) { action() }
    }

    /** A saved plan survives a failed day-title PUT. Adding the Spot requires a separate confirmation. */
    fun createForDayPicker(draft: ItineraryDraft, title: String) {
        val origin = state.value
        val route = origin.route
        val name = title.trim()
        if (route.destination != Destination.ITINERARY_FORM || route.id.isNotBlank() || route.extra.isBlank() ||
            origin.planSpot.value?.id != route.extra || draft.initialSpotId != null || visibleCharacterCount(name) > 200) return
        write(journal = MutationJournal.ITINERARY, call = {
            runtime.itineraries.create(draft).catalog()
        }) { created ->
            val plan = created.itinerary
            if (state.value.route != route || !plan.isOwner || plan.id.isBlank()) return@write
            val picker = route.copy(destination = Destination.PICK_PLAN, id = plan.id)
            val firstDay = ItineraryDayTitleDraft(plan.id, 1, name)
            val titleFailure = if (name.isEmpty() || created.dayTitles[1] == name) null else {
                mutable.update { it.copy(busy = true) }
                val saved = try {
                    withContext(worker) {
                        if (runtime.identity.generation != origin.identity.generation) return@withContext CatalogResult.InvalidResponse
                        runtime.itineraries.titleDay(plan.id, 1, name)
                    }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { CatalogResult.NetworkError }
                ReadState<OwnedItineraryDetail>().result(saved, now()).failure
            }
            if (runtime.identity.generation != origin.identity.generation || state.value.route != route) return@write
            mutable.update { it.copy(itinerary = ReadState(created), itineraryDraft = ReadState(),
                firstDayRetry = firstDay.takeIf { titleFailure != null }) }
            replace(picker.copy(choosingSpotDay = titleFailure == null))
            if (titleFailure != null) mutable.update { it.copy(writeFailure = titleFailure) }
        }
    }

    fun retryFirstDayTitle() {
        val current = state.value
        val draft = current.firstDayRetry ?: return
        val plan = current.itinerary.value?.itinerary ?: return
        if (current.route.destination != Destination.PICK_PLAN || current.route.id != draft.itineraryId ||
            plan.id != draft.itineraryId || !plan.isOwner || current.itinerary.loading || current.itinerary.failure != null) return
        write({ runtime.itineraries.titleDay(plan.id, draft.day, draft.value) }) {
            mutable.update { it.copy(firstDayRetry = null) }
            loadItinerary(plan.id)
        }
    }

    fun saveItinerary(draft: ItineraryDraft) {
        val route = state.value.route
        write({ if (route.id.isBlank()) runtime.itineraries.create(draft).catalog() else runtime.itineraries.update(route.id, draft) }, journal = if (route.id.isBlank()) MutationJournal.ITINERARY else null) { result ->
            if (draft.initialSpotId != null) finishSpotAdded(draft.initialSpotId, result.itinerary.id, result.itinerary.title, 1)
            else replace(TravelerRoute(Destination.ITINERARY, result.itinerary.id))
        }
    }
    fun addSpot(itineraryId: String, spotId: String, day: Int, arriveTime: String = "", note: String = "") = itineraryWrite(
        { runtime.itineraries.addStop(itineraryId, spotId, day, arriveTime, note).catalog() },
        action = ForegroundWrite.ADD_SPOT, visitDay = day,
    ) { result ->
        val current = state.value
        val first = result.stops.singleOrNull()?.takeIf {
            current.route.destination == Destination.PICK_PLAN && current.route.id == itineraryId &&
                current.route.extra == spotId && result.itinerary.id == itineraryId && result.itinerary.isOwner &&
                result.itinerary.visibility == "private" && result.stopsLoaded && result.itinerary.stops == 1 &&
                it.day == day && it.spotId == spotId && it.id.isNotBlank()
        }
        if (first != null) {
            val spotIndex = current.stack.indexOfLast {
                it.destination == Destination.DETAIL && it.extra == CatalogKind.SPOT.name && it.id == spotId
            }
            val parent = if (spotIndex >= 0) current.stack.take(spotIndex + 1) else current.stack.dropLast(1)
            val receipt = TravelerRoute(Destination.ITINERARY, itineraryId, day = day, addedVisitId = first.id)
            mutable.update { it.copy(stack = parent + receipt, itinerary = ReadState(result), feedback = null, saved = false) }
        } else if (current.route.destination == Destination.PICK_PLAN) finishSpotAdded(spotId, itineraryId, result.itinerary.title, day)
        else {
            // A new first visit is an arrival state, not the default editor for every existing one-stop plan.
            val firstVisit = current.route.destination == Destination.ADD_SPOT && current.route.id == itineraryId &&
                result.itinerary.id == itineraryId && result.stopsLoaded && result.stops.singleOrNull()?.let {
                    it.id.isNotBlank() && it.spotId == spotId && it.day == 1 && day == 1
                } == true
            replace(TravelerRoute(Destination.ITINERARY, itineraryId, extra = if (firstVisit) "first-visit" else ""))
            mutable.update { it.copy(feedback = SpotAdded(itineraryId, result.itinerary.title, day)) }
        }
    }
    private fun loadPlanSpot(id: String, slug: String) {
        if (id.isBlank()) return
        fetch("plan-spot", { it.planSpot }, { s, r -> s.copy(planSpot = r) }) {
            runtime.catalog.detail(CatalogEntry(id, slug.ifBlank { id }, "", null, CatalogKind.SPOT, null), language)
        }
    }
    fun chooseItineraryForSpot(itinerary: OwnedItinerary) {
        val route = state.value.route
        if (route.destination != Destination.PICK_PLAN || !itinerary.isOwner) return
        open(route.copy(id = itinerary.id))
    }
    fun createPlanForSpot() {
        val route = state.value.route
        if (route.destination == Destination.PICK_PLAN && route.extra.isNotBlank())
            open(TravelerRoute(Destination.ITINERARY_FORM, extra = route.extra, slug = route.slug))
    }
    private fun finishSpotAdded(spotId: String, id: String, title: String, day: Int) {
        val index = state.value.stack.indexOfLast { it.destination == Destination.DETAIL && it.extra == CatalogKind.SPOT.name && it.id == spotId }
        if (index >= 0) {
            mutable.update { it.copy(stack = it.stack.take(index + 1), feedback = SpotAdded(id, title, day), busy = false, writeFailure = null) }
            refresh()
        } else { replace(TravelerRoute(Destination.ITINERARY, id)); mutable.update { it.copy(feedback = SpotAdded(id, title, day)) } }
    }
    fun saveStop(source: OwnedItineraryDetail, edited: OwnedStop, day: Int, position: Int) {
        val current = state.value
        val route = current.route
        if (route.destination != Destination.STOP_FORM || route.id != source.itinerary.id || route.extra != edited.id ||
            current.itinerary.value != source || !source.itinerary.isOwner || !source.stopsLoaded ||
            current.itinerary.loading || current.itinerary.failure != null || current.itineraryMutationRecovery.required ||
            current.unknownOutcome) return
        val schedule = source.schedule().placeVisit(edited, day - 1, position) ?: return
        write({ tripPlanner.revise(source, schedule, current.identity.generation) },
            handleFailure = { result ->
                if (state.value.route == route && result is CatalogResult.HttpError && result.status == 409)
                    loadItinerary(route.id)
                false
            }) { updated ->
                if (state.value.route != route) return@write
                // Keep the confirmed schedule visible while the parent refreshes. A cancelled
                // edit or an unrelated background read must never start the day transition.
                val parent = state.value.stack.dropLast(1).lastOrNull()
                val returnsToPlan = parent?.destination == Destination.ITINERARY && parent.id == updated.itinerary.id
                val copy = route.dayCopy
                val overview = returnsToPlan && copy != null && copy == parent.dayCopy &&
                    updated.itinerary.visibility == "private" && copy.matches(updated)
                if (returnsToPlan) mutable.update {
                    val stack = if (overview) it.stack.dropLast(2) +
                        parent.copy(dayCopy = copy.copy(overview = true)) + route else it.stack
                    it.copy(stack = stack, itinerary = ReadState(updated))
                }
                back()
                if (returnsToPlan && !overview) mutable.update {
                    if (it.route == parent && it.itinerary.loading) it.copy(reloadingVisitDay = day) else it
                }
            }
    }
    fun editDayTitle(day: Int) {
        val current = state.value
        val detail = current.itinerary.value ?: return
        if (current.busy || current.route.destination != Destination.ITINERARY || detail.itinerary.id != current.route.id || !detail.itinerary.isOwner || day < 1) return
        val key = current.route.id to day
        val value = dayTitleValues.getOrPut(key) { detail.dayTitles[day].orEmpty() }
        mutable.update { it.copy(dayTitleDraft = ItineraryDayTitleDraft(key.first, day, value), writeFailure = null) }
    }
    fun dayTitleValue(value: String) {
        val draft = state.value.dayTitleDraft ?: return
        if (state.value.busy || state.value.route.destination != Destination.ITINERARY || state.value.route.id != draft.itineraryId) return
        dayTitleValues[draft.itineraryId to draft.day] = value
        mutable.update { it.copy(dayTitleDraft = draft.copy(value = value)) }
    }
    fun cancelDayTitle() {
        val draft = state.value.dayTitleDraft ?: return
        if (state.value.busy) return
        dayTitleValues.remove(draft.itineraryId to draft.day)
        mutable.update { it.copy(dayTitleDraft = null, writeFailure = null) }
    }
    fun saveDayTitle() {
        val current = state.value
        val draft = current.dayTitleDraft ?: return
        if (current.route.destination != Destination.ITINERARY || current.route.id != draft.itineraryId || current.itinerary.value?.itinerary?.isOwner != true) return
        write({ runtime.itineraries.titleDay(draft.itineraryId, draft.day, draft.value) }) {
            if (dayTitleValues[draft.itineraryId to draft.day] == draft.value) dayTitleValues.remove(draft.itineraryId to draft.day)
            mutable.update { if (it.dayTitleDraft == draft) it.copy(dayTitleDraft = null) else it }
            if (state.value.route.destination == Destination.ITINERARY && state.value.route.id == draft.itineraryId) refresh()
        }
    }
    fun removeStop(stopId: String) {
        val current = state.value
        val route = current.route
        val detail = current.itinerary.value ?: return
        val target = detail.stops.singleOrNull { it.id == stopId } ?: return
        if (stopId.isBlank() || current.busy || current.unknownOutcome || current.itineraryMutationRecovery.required ||
            current.itinerary.loading || current.itinerary.failure != null || !detail.stopsLoaded ||
            !detail.itinerary.isOwner || detail.itinerary.id != route.id ||
            !(route.destination == Destination.ITINERARY || (route.destination == Destination.STOP_FORM && route.extra == stopId))
        ) return
        write({ runtime.itineraries.removeStop(route.id, stopId) }, action = ForegroundWrite.REMOVE_SPOT, visitDay = target.day) {
            if (state.value.route != route) return@write
            if (detail.stops.size == 1 && detail.itinerary.days == 1) {
                mutable.update { s ->
                    val index = if (route.destination == Destination.STOP_FORM) s.stack.lastIndex - 1 else s.stack.lastIndex
                    val parent = s.stack.getOrNull(index)
                    if (parent?.destination != Destination.ITINERARY || parent.id != route.id) s
                    else s.copy(stack = s.stack.mapIndexed { i, page ->
                        if (i == index) page.copy(extra = "last-visit-removed", addedVisitId = null) else page
                    })
                }
            }
            if (route.destination == Destination.STOP_FORM && route.extra == stopId) back() else refresh()
        }
    }

    fun openVersionHistory() {
        val current = state.value
        if (current.canOpenVersionHistory) open(TravelerRoute(Destination.PUBLICATION, current.route.id, VersionHistory))
    }

    fun selectVersion(row: PublicVersion) {
        val current = state.value
        val route = current.route
        val list = current.versionHistory.versions
        if (!route.isVersionHistory || route.publicationReference != null || route.id != row.itineraryId ||
            list.loading || list.failure != null || list.value?.items?.contains(row) != true) return
        open(route.copy(publicationReference = PublicationReference(row.publicationId, row.version)))
    }

    fun changeVersionPage(step: Int) {
        val current = state.value
        val page = current.versionHistory.versions
        val index = current.versionHistory.page + step
        if (!current.route.isVersionHistory || current.route.publicationReference != null || page.loading ||
            step !in setOf(-1, 1) || index !in 1..(page.value?.totalPages ?: 0)) return
        loadVersionHistory(index)
    }

    private fun loadVersionHistory(page: Int = state.value.versionHistory.page, check: PublicVersionPreview? = null) {
        val current = state.value
        val route = current.route
        if (!current.identity.signedIn || !route.isVersionHistory || current.busy || route.id.isBlank()) return
        val selected = route.publicationReference
        if (selected == null) {
            mutable.update { it.copy(versionHistory = VersionHistoryState(page = page)) }
            fetch("public-history", { it.versionHistory.versions },
                { s, rows -> s.copy(versionHistory = s.versionHistory.copy(versions = rows)) }) {
                runtime.distribution.versions(route.id, page)
            }
        } else {
            mutable.update { it.copy(versionHistory = VersionHistoryState(page = page)) }
            fetch("public-version", { it.versionHistory.preview },
                { s, read -> s.copy(versionHistory = s.versionHistory.copy(preview = read)) },
                ready = { fresh ->
                    if (check != null) {
                        val matched = fresh.matches(check)
                        mutable.update { it.copy(versionHistory = it.versionHistory.copy(
                            confirming = matched, notice = if (matched) null else RestoreNotice.CHANGED)) }
                    }
                }) {
                val result = runtime.distribution.version(route.id, selected.id)
                if (result is CatalogResult.Ready && result.value.version.run {
                    itineraryId != route.id || publicationId != selected.id || version != selected.version
                }) CatalogResult.InvalidResponse else result
            }
        }
    }

    fun reviewVersionRestore() {
        val current = state.value
        val history = current.versionHistory
        if (history.confirming || history.preview.loading || history.preview.failure != null || history.notice != null) return
        val selected = current.route.publicationReference ?: return
        val preview = history.preview.value ?: return
        if (preview.version.publicationId == selected.id && preview.version.itineraryId == current.route.id)
            loadVersionHistory(check = preview)
    }

    fun dismissVersionRestore() {
        mutable.update { it.copy(versionHistory = it.versionHistory.copy(confirming = false)) }
    }

    fun restoreVersion() {
        val current = state.value
        val history = current.versionHistory
        val preview = history.preview.value ?: return
        val source = preview.version
        val route = current.route
        if (!route.isVersionHistory || !history.confirming || current.busy || current.unknownOutcome ||
            !current.identity.signedIn || history.preview.loading || history.preview.failure != null ||
            history.notice != null || source.itineraryId != route.id ||
            route.publicationReference != PublicationReference(source.publicationId, source.version)) return
        dismissVersionRestore()
        val key = runtime.newOperationKey()
        write(call = { runtime.distribution.restoreVersion(preview, key) }, handleFailure = { result ->
            val notice = when {
                result is CatalogResult.HttpError && result.status == 409 -> RestoreNotice.CHANGED
                result is CatalogResult.HttpError && result.status in setOf(403, 404, 410) -> RestoreNotice.UNAVAILABLE
                result.uncertainWriteResult() -> RestoreNotice.UNKNOWN
                else -> RestoreNotice.ERROR
            }
            mutable.update { if (it.route == route) it.copy(versionHistory = VersionHistoryState(
                page = history.page, notice = notice)) else it }
            true
        }) { restored ->
            if (state.value.route == route && restored.id == route.id) {
                mutable.update { it.copy(versionHistory = VersionHistoryState(), itinerary = ReadState(), distribution = ReadState(),
                    media = ReadState(), itineraries = ReadState()) }
                returnToLinkedItinerary()
            }
        }
    }

    fun publish(allowClone: Boolean, notes: Boolean, pii: Boolean) {
        if (state.value.unknownOutcome && state.value.pendingPublication.value == null) return
        val route = state.value.route
        val id = route.id
        val revision = state.value.distribution.value?.updatedAt ?: return
        val review = state.value.pendingPublication.value ?: ItineraryPublicationReview(revision, allowClone, notes, pii)
        val key = runtime.newOperationKey()
        var publishing = false
        write(action = ForegroundWrite.PUBLISH, handleFailure = { result ->
            // A local journal collision or a failed preflight read does not prove a draft changed.
            val stale = publishing && result is CatalogResult.HttpError && result.status == 409 &&
                result.code == "CONFLICT" && state.value.route == route && state.value.pendingPublication.value == null
            if (stale) mutable.update { it.copy(writeFailure = ReadFailure(409, "CONFLICT", publicationConflict = true)) }
            stale
        }, call = {
            val fresh = runtime.itineraries.detail(id)
            if (fresh !is CatalogResult.Ready) fresh.failure()
            else if (fresh.value.itinerary.id != id) CatalogResult.InvalidResponse
            else if (fresh.value.stops.isEmpty() || !fresh.value.stopsLoaded) CatalogResult.HttpError(422, code = "EMPTY_ITINERARY")
            else {
                publishing = true
                runtime.distribution.publish(id, review, key)
            }
        }) { result ->
            if (state.value.route != route) return@write
            mutable.update { it.copy(distribution = ReadState(result), pendingPublication = ReadState(), saved = true) }
            reloadPublication(id, published = true)
        }
    }
    fun returnToLinkedItinerary() {
        val current = state.value
        if (current.busy || current.route.destination !in setOf(Destination.SHARE_LINK, Destination.PUBLICATION)) return
        if (current.route.destination == Destination.PUBLICATION &&
            (current.unknownOutcome || current.pendingPublication.value != null || current.pendingPublication.loading ||
                current.pendingPublication.failure != null)) return
        val index = current.stack.indexOfLast { it.destination == Destination.ITINERARY && it.id == current.route.id }
        val fromDecision = current.route.extra == "check-moderation" &&
            current.stack.getOrNull(current.stack.lastIndex - 1)?.destination == Destination.OWNER_MODERATION
        val target = if (index >= 0 && !fromDecision) current.stack.take(index + 1)
            else current.stack.dropLast(1) + TravelerRoute(Destination.ITINERARY, current.route.id)
        reads.values.forEach(Job::cancel)
        reads.clear()
        mutable.update { it.copy(stack = target, shareLink = ReadState(),
            writeFailure = null, saved = false, feedback = null) }
        refresh()
    }

    private fun loadShareLink(id: String) {
        if (state.value.busy) return
        forgetShareUrl()
        fetch("link", { it.shareLink }, { state, read -> state.copy(shareLink = read) }) {
            runtime.distribution.shareLink(id)
        }
    }

    private fun forgetShareUrl() {
        mutable.update { state ->
            val status = state.shareLink.value ?: return@update state
            val link = status.link?.takeIf { it.url != null } ?: return@update state
            state.copy(shareLink = state.shareLink.copy(value = status.copy(link = link.copy(url = null))))
        }
    }

    private fun readyShareLink(current: TravelerState): ItineraryShareLinkStatus? =
        current.shareLink.value?.takeIf {
            current.identity.signedIn && current.identity.generation == runtime.identity.generation &&
                current.route.destination == Destination.SHARE_LINK &&
                !current.busy && !current.shareLink.loading && current.shareLink.failure == null
        }

    fun sendShareLink(share: (String) -> Unit) {
        val current = readyShareLink(state.value)?.takeIf { it.pending == null } ?: return
        current.link?.takeIf { it.active }?.url?.let(share)
    }

    fun changeShareLink(action: ShareLinkAction, resumePending: Boolean = false) {
        val current = state.value
        val status = readyShareLink(current) ?: return
        val pending = status.pending
        if (resumePending) {
            if (pending == null || pending.action != action || pending.expired) return
        } else if (pending != null || action == ShareLinkAction.REVOKE && status.link?.active != true) return
        if (current.writeFailure != null) return
        val route = current.route
        forgetShareUrl()
        when (action) {
            ShareLinkAction.CREATE_OR_ROTATE -> write(action = ForegroundWrite.SHARE, call = {
                runtime.distribution.rotateShareLink(route.id, runtime.newOperationKey())
            }, handleFailure = { reconcileShareLinkFailure(route, it) }) { link ->
                if (state.value.route != route) return@write
                if (link.url != null) mutable.update { it.copy(shareLink = ReadState(ItineraryShareLinkStatus(link)), saved = true) }
                else refreshShareLinkAfterMutation(route)
            }
            ShareLinkAction.REVOKE -> write(action = ForegroundWrite.REVOKE, call = {
                runtime.distribution.revokeShareLink(route.id, runtime.newOperationKey())
            }, handleFailure = { reconcileShareLinkFailure(route, it) }) { refreshShareLinkAfterMutation(route) }
        }
    }

    fun releaseExpiredShareLink() {
        val current = state.value
        if (readyShareLink(current)?.pending?.expired != true || current.writeFailure != null) return
        val route = current.route
        write({ runtime.distribution.releaseExpiredShareLinkAction(route.id) }, checkConsent = false,
            handleFailure = { reconcileShareLinkFailure(route, it) }) { refreshShareLinkAfterMutation(route) }
    }

    private fun refreshShareLinkAfterMutation(route: TravelerRoute) {
        if (state.value.route != route) return
        mutable.update { it.copy(shareLink = ReadState()) }
        loadShareLink(route.id)
    }

    private fun reconcileShareLinkFailure(route: TravelerRoute, result: CatalogResult<*>): Boolean {
        if (state.value.route != route) return true
        if (!result.uncertainWriteResult() && !(result is CatalogResult.HttpError && result.status in setOf(401, 403, 404, 409)))
            return false
        // A lost acknowledgement or changed access requires a fresh read before any further write.
        mutable.update { it.copy(shareLink = ReadState(failure = ReadState<Unit>().result(result.failure(), now()).failure)) }
        return true
    }
    fun unpublish() {
        val route = state.value.route
        write({ runtime.distribution.unpublish(route.id, runtime.newOperationKey()) }, action = ForegroundWrite.UNPUBLISH) { result ->
            if (state.value.route != route) return@write
            mutable.update { it.copy(distribution = ReadState(result), saved = true) }
            reloadPublication(route.id)
        }
    }
    private fun reloadPublication(id: String, published: Boolean = false) {
        loadItinerary(id)
        loadDistribution(id, published)
    }

    private fun loadPublicPlan(route: TravelerRoute) {
        val parent = state.value.stack.dropLast(1).lastOrNull()?.takeIf {
            it.destination == Destination.PUBLICATION && it.id.isNotBlank()
        }
        // The hold may have changed between opening management and tapping the preview.
        // A public 404 alone must not reveal moderation or trigger owner reads for ordinary visitors.
        var hidden = false
        fetch("publicPlan", { it.publicPlan }, { s, r ->
            s.copy(publicPlan = if (hidden) ReadState(loading = true) else r)
        }, settled = { if (hidden) back() }) {
            val result = runtime.publicContent.itinerary(route.id)
            if (parent != null && result is CatalogResult.HttpError && result.status == 404) {
                val owner = runtime.distribution.read(parent.id)
                hidden = owner is CatalogResult.Ready && owner.value.id == parent.id &&
                    owner.value.publicSlug == route.id && owner.value.distributionStatus == "moderation_hidden"
            }
            result
        }
    }

    private fun loadDistribution(id: String, published: Boolean = false) {
        fetch("distribution", { it.distribution }, { s, r -> s.copy(distribution = r) }, ready = { owner ->
            if (state.value.route.destination != Destination.PUBLICATION || owner.id != id) return@fetch
            if (owner.distributionStatus == "moderation_hidden") {
                loadOwnerModeration()
                return@fetch
            }
            // A receipt without a confirmed, readable public slug stays in owner management.
            val slug = owner.publicSlug
            if (published && state.value.saved && owner.visibility == "public" && owner.distributionStatus == "active" &&
                !slug.isNullOrBlank()) selectTab(Destination.COMMUNITY, ConfirmedPublication(id, slug))
        }) { runtime.distribution.read(id) }
    }
    fun duplicateItineraryDay(day: Int) {
        val current = state.value
        val route = current.route
        val source = current.itinerary.value ?: return
        val originals = source.stops.filter { it.day == day }.sortedBy { it.position }
        if (route.destination != Destination.ITINERARY || route.id != source.itinerary.id ||
            !source.itinerary.isOwner || !source.stopsLoaded || day < 1 || originals.isEmpty() ||
            current.itinerary.loading || current.itinerary.failure != null || current.unknownOutcome ||
            current.itineraryMutationRecovery.required || current.busy) return
        write({ runtime.itineraries.duplicateDay(route.id, day) }, journal = MutationJournal.ITINERARY) { result ->
            if (state.value.route != route) return@write
            val previousIds = source.stops.mapTo(mutableSetOf()) { it.id }
            val added = result.stops.filterNot { it.id in previousIds }.sortedBy { it.position }
            val target = added.map { it.day }.distinct().singleOrNull()
            if (result.itinerary.id == route.id && result.itinerary.isOwner && result.stopsLoaded &&
                target != null && target > day && source.stops.none { it.day == target } &&
                added.map { it.spotId } == originals.map { it.spotId } && added.none { it.id.isBlank() } &&
                result.stops.map { it.id }.toSet().size == previousIds.size + added.size &&
                result.stops.size == source.stops.size + added.size) {
                val copy = CopiedDay(day, target, added.mapTo(mutableSetOf()) { it.id })
                mutable.update { it.copy(stack = it.stack.dropLast(1) + route.copy(day = day, dayCopy = copy),
                    itinerary = ReadState(result)) }
                hydrate(result.stops)
            } else refresh()
        }
    }

    fun inspectSavedOrder() {
        mutable.update { state ->
            val route = state.route
            if (state.busy || route.destination != Destination.ITINERARY || route.savedVisitOrder == null) state
            else state.copy(stack = state.stack.dropLast(1) + route.copy(savedVisitOrder = null))
        }
    }

    fun editItineraryDays(source: OwnedItineraryDetail, schedule: TripSchedule, reorderedDay: Int? = null) {
        val current = state.value
        val route = current.route
        // In the day chooser only allow appending one empty day to the owner's new plan.
        val addingFromPicker = route.destination == Destination.PICK_PLAN && route.choosingSpotDay &&
            route.extra.isNotBlank() && current.planSpot.value?.id == route.extra &&
            current.planSpot.failure == null && !current.planSpot.loading && !current.busy &&
            reorderedDay == null && schedule.days.lastOrNull()?.visits?.isEmpty() == true &&
            schedule.days.dropLast(1) == source.schedule().days
        if ((route.destination != Destination.ITINERARY && !addingFromPicker) || route.id != source.itinerary.id ||
            current.itinerary.value != source || !source.itinerary.isOwner || !source.stopsLoaded || current.itinerary.loading ||
            current.itinerary.failure != null || current.unknownOutcome || current.itineraryMutationRecovery.required) return
        write({ tripPlanner.revise(source, schedule, current.identity.generation) }, journal = MutationJournal.ITINERARY,
            handleFailure = { if (state.value.route == route) refresh(); false }) { confirmed ->
            if (state.value.route == route) {
                if (route.dayCopy != null) showCopiedDay(null)
                else if (reorderedDay != null && confirmed.itinerary.id == route.id &&
                    confirmed.itinerary.isOwner && confirmed.stopsLoaded) {
                    val visits = confirmed.stops.filter { it.day == reorderedDay }.sortedBy { it.position }.map { it.id }
                    val requested = schedule.days.getOrNull(reorderedDay - 1)?.visits?.map { it.id }
                    if (visits.isNotEmpty() && visits == requested) {
                        val receipt = route.copy(day = reorderedDay, savedVisitOrder = visits)
                        mutable.update { it.copy(stack = it.stack.dropLast(1) + receipt, itinerary = ReadState(confirmed)) }
                    }
                }
                refresh()
            }
        }
    }

    fun submitTripPlan(draft: TripDraft, image: TravelerImage?, plan: TripSchedule, sharing: ScheduleSharing = ScheduleSharing()) {
        val current = state.value
        val route = current.route
        if (route.destination != Destination.TRIP_FORM || route.extra == "edit" || route.operationKey.isBlank() ||
            current.tripRecovery != ReadState(TripCreationRecovery(null, null)) || draft.approvedSchedule.isNotEmpty() ||
            (sharing.enabled && draft.visibility != TripVisibility.PUBLIC) ||
            (draft.visibility == TripVisibility.PUBLIC && current.tripCreationPanel != TripCreationPanel.REVIEW)) return
        write(call = {
            when (val saved = tripPlanner.save(route.operationKey, draft.name, plan)) {
                is CatalogResult.Ready -> {
                    val approved = sharing.bind(plan, saved.value)
                    if (approved == null) CatalogResult.HttpError(422, fieldIssues = listOf(scheduleChangedIssue))
                    else CatalogResult.Ready(saved.value to draft.copy(approvedSchedule = approved))
                }
                else -> saved.failure()
            }
        }, journal = MutationJournal.ITINERARY) { (detail, request) ->
            if (state.value.route != route) return@write
            val next = route.copy(id = detail.itinerary.id)
            mutable.update { it.copy(stack = it.stack.dropLast(1) + next, itinerary = ReadState(detail), tripTimezone = draft.timezone) }
            // Reuse the creation and recovery path after the itinerary write has settled.
            val generation = runtime.identity.generation
            val prior = writeJob
            viewModelScope.launch {
                prior?.join()
                if (runtime.identity.generation == generation && state.value.route == next) createTrip(request, image)
            }
        }
    }

    fun createTrip(draft: TripDraft, image: TravelerImage? = null) {
        val current = state.value
        val route = current.route
        if (route.destination != Destination.TRIP_FORM || route.operationKey.isBlank()) return
        // An interrupted command keeps its frozen key/body. The server must settle that
        // command even if midnight passed while its outcome was unknown.
        val recoveringDraft = current.tripRecovery.value?.draft != null
        if (draft.approvedSchedule.isNotEmpty() && draft.visibility != TripVisibility.PUBLIC) return
        if (!recoveringDraft && current.tripRecovery.value?.trip == null && draft.visibility == TripVisibility.PUBLIC) {
            if (draft.approvedSchedule.isNotEmpty()) {
                val stops = current.itinerary.value?.takeIf { it.stopsLoaded && it.itinerary.isOwner }?.stops ?: return
                if (draft.approvedSchedule.any { approved -> stops.none(approved::matches) }) return
            }
            val source = current.itinerary.value?.itinerary?.takeIf { it.id == route.id }
            if (current.tripCreationPanel != TripCreationPanel.REVIEW || current.writeFailure?.tripDescriptionChanged == true ||
                source == null ||
                current.itinerary.loading || current.itinerary.failure != null || (draft.approvedDescription != null && draft.approvedDescription != source.description)
            ) return
        }
        write(action = if (draft.visibility == TripVisibility.PUBLIC) ForegroundWrite.CREATE_PUBLIC else ForegroundWrite.CREATE_PRIVATE, call = {
            val recovered = createdTrip(route)
            val result = when (recovered) {
                is CatalogResult.Ready -> recovered.value?.let { CatalogResult.Ready(it) }
                    ?: (if (recoveringDraft) null else tripCreationDateIssue(draft.startsOn, draft.endsOn, draft.timezone, kotlin.time.Instant.fromEpochMilliseconds(now())))
                        ?.let { CatalogResult.HttpError(422, code = it.code) }
                    ?: runtime.trips.create(route.id, draft, route.operationKey)
                else -> recovered.failure()
            }
            if (result !is CatalogResult.Ready) result.failure()
            else {
                val binding = runtime.trips.rememberTripCreationRoute(route.operationKey, result.value.id)
                if (binding !is CatalogResult.Ready) return@write binding.failure()
                // Once confirmed, a banner failure is a partial result, never a failed Trip create.
                runtime.trips.completeTripCreation(result.value.id)
                val banner = image?.let { runtime.trips.uploadBanner(result.value.id, it.bytes(), it.mimeType, runtime.newOperationKey()) }
                CatalogResult.Ready(result.value to banner)
            }
        }, journal = MutationJournal.TRIP, handleFailure = { result ->
            val profileRequired = draft.visibility == TripVisibility.PUBLIC && !recoveringDraft &&
                state.value.route == route && state.value.tripCreationPanel == TripCreationPanel.REVIEW &&
                result is CatalogResult.HttpError && result.status == 422 &&
                CatalogFieldIssue("profile_discoverable", "public_profile_required") in result.fieldIssues
            if (profileRequired) {
                mutable.update { it.copy(tripCreationPanels = listOf(TripCreationPanel.REVIEW, TripCreationPanel.PUBLIC_PROFILE),
                    tripPublicProfilePhase = TripPublicProfilePhase.REQUIRED, writeFailureJournal = null) }
            }
            profileRequired
        }) { (trip, banner) ->
            replace(TravelerRoute(Destination.TRIP, trip.id), createdOpenTripId = trip.id.takeIf {
                draft.visibility == TripVisibility.PUBLIC && !recoveringDraft
            })
            if (banner != null) {
                mutable.update { it.copy(media = ReadState<CoverProcessing?>().result(banner.bannerProcessing(), now()), mediaPartial = banner !is CatalogResult.Ready) }
                if (banner is CatalogResult.Ready) watchMedia(true, banner.value.processing)
            }
        }
    }
    fun stageTripBanner(image: TravelerImage?) {
        if (state.value.route.destination == Destination.TRIP_FORM && !state.value.busy)
            mutable.update { it.copy(tripFormBanner = image) }
    }
    private suspend fun createdTrip(route: TravelerRoute): CatalogResult<TravelerTrip?> =
        when (val exact = runtime.trips.createdTripForOperation(route.operationKey)) {
            is CatalogResult.Ready -> if (exact.value != null) exact else runtime.trips.pendingCreatedTrip(route.id)
            else -> exact
        }
    fun uploadImage(image: TravelerImage, banner: Boolean = false) {
        val current = state.value
        if (current.route.destination == Destination.PUBLICATION && !current.canChooseCover) return
        val id = current.route.id
        write({
            val status = if (banner) runtime.trips.bannerStatus(id).bannerProcessing() else runtime.distribution.cover(id).coverProcessing()
            when {
                status is CatalogResult.Ready && status.value in setOf(CoverProcessing.UPLOADED, CoverProcessing.PROCESSING) -> CatalogResult.HttpError(409, code = "MEDIA_PROCESSING")
                status !is CatalogResult.Ready && !(status is CatalogResult.HttpError && status.status == 404) -> status.failure()
                banner -> runtime.trips.uploadBanner(id, image.bytes(), image.mimeType, runtime.newOperationKey()).bannerProcessing()
                else -> runtime.distribution.uploadCover(id, image.bytes(), image.mimeType, runtime.newOperationKey()).coverProcessing()
            }
        }, action = ForegroundWrite.UPLOAD_BANNER.takeIf { banner }) { status ->
            mutable.update { it.copy(media = ReadState<CoverProcessing?>(status), mediaPartial = false,
                saved = if (it.route.destination == Destination.PUBLICATION) false else it.saved) }
            watchMedia(banner, status)
            if (status == CoverProcessing.READY) refreshMediaOwner(banner)
        }
    }
    private fun loadMedia(banner: Boolean) = fetch("media", { it.media }, { s, r -> s.copy(media = r) }, ready = { status ->
        if (status != null) watchMedia(banner, status)
    }) { mediaStatus(state.value.route.id, banner) }
    private suspend fun mediaStatus(id: String, banner: Boolean): CatalogResult<CoverProcessing?> {
        val result = if (banner) runtime.trips.bannerStatus(id).bannerProcessing() else runtime.distribution.cover(id).coverProcessing()
        return if (result is CatalogResult.HttpError && result.status == 404) CatalogResult.Ready(null) else result
    }
    private fun watchMedia(banner: Boolean, status: CoverProcessing) {
        if (status !in setOf(CoverProcessing.UPLOADED, CoverProcessing.PROCESSING) || reads["media-watch"]?.isActive == true) return
        val route = state.value.route; val epoch = runtime.identity.generation
        reads["media-watch"] = viewModelScope.launch {
            repeat(15) {
                delay(2_000)
                val result = withContext(worker) { mediaStatus(route.id, banner) }
                if (state.value.route != route || runtime.identity.generation != epoch) return@launch
                mutable.update { it.copy(media = it.media.result(result, now())) }
                if (result !is CatalogResult.Ready || result.value !in setOf(CoverProcessing.UPLOADED, CoverProcessing.PROCESSING)) {
                    if (result is CatalogResult.Ready && result.value == CoverProcessing.READY) refreshMediaOwner(banner)
                    return@launch
                }
            }
        }
    }
    private fun refreshMediaOwner(banner: Boolean) {
        val id = state.value.route.id
        if (banner) fetch("trip", { it.trip }, { s, r -> s.copy(trip = r) }) { runtime.trips.detail(id) }
        else {
            loadItinerary(id)
            if (state.value.route.destination == Destination.PUBLICATION)
                loadDistribution(id)
        }
    }
    fun changeApplicationMessage(message: String) = mutable.update { current ->
        if (current.busy || current.route.destination != Destination.APPLY || current.route.extra != "form" ||
            current.applicationEditor.review != null || current.applicationDraft.value != null || current.applicationDraft.loading) current
        else current.copy(applicationEditor = ApplicationEditor(message))
    }

    fun reviewApplication() = mutable.update { current ->
        if (!current.canReviewApplication) current
        else current.copy(applicationEditor = current.applicationEditor.copy(review = current.openTrip.value))
    }

    fun sendApplication() {
        val current = state.value
        val reviewed = current.applicationEditor.review ?: return
        if (!current.canReviewApplication || reviewed != current.openTrip.value ||
            current.identity.generation != runtime.identity.generation) return
        tripWrite({ runtime.trips.applyToOpenTrip(reviewed.id, current.applicationMessage, runtime.newOperationKey()) }, action = ForegroundWrite.SEND_APPLICATION) { application ->
            mutable.update { it.copy(applicationEditor = ApplicationEditor(), applicationDraft = ReadState()) }
            replace(TravelerRoute(Destination.APPLICATION, application.id, extra = "submitted"))
        }
    }

    fun decision(decision: TripApplicationDecision) {
        val current = state.value
        if (!DecisionReview.Application(decision).allowed(current)) return
        tripWrite({ runtime.trips.decideTripApplication(current.route.id, decision, runtime.newOperationKey()) },
            action = when (decision) {
                TripApplicationDecision.APPROVE -> ForegroundWrite.APPROVE
                TripApplicationDecision.REJECT -> ForegroundWrite.REJECT
                TripApplicationDecision.WITHDRAW -> ForegroundWrite.WITHDRAW
            }) { result ->
            val confirmed = result.id == current.route.id && result.tripId == current.application.value?.tripId &&
                result.viewer == TripApplicationViewer.ORGANIZER && when (decision) {
                    TripApplicationDecision.APPROVE -> result.status == TripApplicationStatus.APPROVED && result.currentMember
                    TripApplicationDecision.REJECT -> result.status == TripApplicationStatus.REJECTED
                    TripApplicationDecision.WITHDRAW -> false
                }
            mutable.update { it.copy(application = ReadState(result), saved = true,
                trip = if (confirmed) ReadState() else it.trip) }
            // Only the newly authorized Trip read can supply capacity on either receipt.
            if (confirmed && state.value.route == current.route) {
                fetch("trip", { ReadState() }, { s, read -> s.copy(trip = read) }) { runtime.trips.detail(result.tripId) }
            }
        }
    }
    fun requestTripLifecycle(action: TripLifecycleAction, fromApprovedApplication: Boolean = false) {
        val current = state.value
        val trip = current.trip.value ?: return
        if (current.busy || current.tripMutationRecovery.required || current.trip.failure != null || current.trip.loading ||
            current.route.id != trip.id ||
            trip.status != TripStatus.ACTIVE || current.route.destination != Destination.TRIP) return
        if (action == TripLifecycleAction.LEAVE && trip.role != TripCallerRole.PARTICIPANT ||
            action != TripLifecycleAction.LEAVE && trip.role != TripCallerRole.ORGANIZER) return
        mutable.update { it.copy(tripAction = TripActionState(when (action) {
            TripLifecycleAction.COMPLETE -> TripActionKind.COMPLETE
            TripLifecycleAction.CANCEL -> TripActionKind.CANCEL
            TripLifecycleAction.LEAVE -> TripActionKind.LEAVE
        }, fromApprovedApplication = action == TripLifecycleAction.LEAVE && fromApprovedApplication &&
            current.stack.getOrNull(current.stack.lastIndex - 1)?.destination == Destination.APPLICATION)) }
    }
    fun lifecycle(action: TripLifecycleAction) = tripWrite({ runtime.trips.lifecycle(state.value.route.id, action, runtime.newOperationKey()) }, action = ForegroundWrite.MANAGE_TRIP) {
        mutable.update { old -> old.copy(tripAction = TripActionState(when (action) {
            TripLifecycleAction.COMPLETE -> TripActionKind.COMPLETE
            TripLifecycleAction.CANCEL -> TripActionKind.CANCEL
            TripLifecycleAction.LEAVE -> TripActionKind.LEAVE
        }, TripActionPhase.SUCCESS)) }
        if (action != TripLifecycleAction.LEAVE) refresh()
    }
    fun requestTripTransfer(memberId: String, label: String) {
        val current = state.value
        if (current.route.destination != Destination.MEMBERS || current.busy || current.tripMutationRecovery.required ||
            current.trip.loading || current.trip.failure != null || current.members.loading || current.members.failure != null ||
            current.trip.value?.role != TripCallerRole.ORGANIZER || current.trip.value?.status != TripStatus.ACTIVE ||
            current.members.value?.none { it.profileId == memberId && it.active && it.role == TripRole.PARTICIPANT } != false) return
        mutable.update { it.copy(tripAction = TripActionState(TripActionKind.TRANSFER, memberId = memberId, memberLabel = label)) }
    }
    fun editRegistration() {
        val s = state.value
        val trip = s.trip.value ?: return
        if (s.busy || s.tripMutationRecovery.required || s.unknownOutcome || s.trip.loading || s.trip.failure != null ||
            s.route.destination != Destination.TRIP_FORM || s.route.extra != "edit" || trip.id != s.route.id ||
            trip.status != TripStatus.ACTIVE || trip.role != TripCallerRole.ORGANIZER ||
            trip.capabilities?.visibility != TripVisibility.PUBLIC || !trip.capabilities.canEditRegistration ||
            s.tripRecovery.value?.draft != null) return
        mutable.update { it.copy(editingRegistration = true, tripAction = null) }
    }
    fun confirmTripEdit(draft: TripDraft) {
        if (state.value.route.extra == "edit" && state.value.trip.value?.role == TripCallerRole.ORGANIZER && !state.value.busy)
            mutable.update { it.copy(tripAction = TripActionState(TripActionKind.EDIT, draft = draft,
                registrationOnly = it.editingRegistration)) }
    }
    fun confirmTripAction() {
        val current = state.value
        val action = current.tripAction ?: return
        if (action.phase != TripActionPhase.CONFIRM || current.busy || current.tripMutationRecovery.required ||
            current.unknownOutcome || !current.identity.signedIn || current.identity.generation != runtime.identity.generation) return
        if (action.kind in setOf(TripActionKind.COMPLETE, TripActionKind.CANCEL, TripActionKind.LEAVE)) {
            val trip = current.trip.value ?: return
            val actor = if (action.kind == TripActionKind.LEAVE) TripCallerRole.PARTICIPANT else TripCallerRole.ORGANIZER
            if (current.route.destination != Destination.TRIP || current.route.id != trip.id || current.trip.loading ||
                current.trip.failure != null || trip.status != TripStatus.ACTIVE || trip.role != actor) return
        }
        when (action.kind) {
            TripActionKind.EDIT -> action.draft?.let { updateTrip(it, current.tripFormBanner) }
            TripActionKind.TRANSFER -> {
                if (current.trip.value?.role != TripCallerRole.ORGANIZER ||
                    current.members.value?.none { it.profileId == action.memberId && it.active && it.role == TripRole.PARTICIPANT } != false) return
                tripWrite({ runtime.trips.transferOrganizer(current.route.id, action.memberId, runtime.newOperationKey()) }, action = ForegroundWrite.MANAGE_TRIP) {
                    mutable.update { it.copy(tripAction = action.copy(phase = TripActionPhase.SUCCESS), members = ReadState(), trip = ReadState()) }
                    refresh() // Capabilities and membership come from fresh authoritative reads.
                }
            }
            TripActionKind.COMPLETE -> lifecycle(TripLifecycleAction.COMPLETE)
            TripActionKind.CANCEL -> lifecycle(TripLifecycleAction.CANCEL)
            TripActionKind.LEAVE -> lifecycle(TripLifecycleAction.LEAVE)
        }
    }
    fun tripReceiptToProfile() {
        val current = state.value
        if (current.busy || current.tripAction?.phase != TripActionPhase.SUCCESS) return
        mutable.update { it.copy(tripAction = null) }
        tab(Destination.PROFILE)
    }

    fun closeTripAction() {
        val current = state.value
        val action = current.tripAction ?: return
        if (current.busy) return
        if (current.leftInvitedTrip != null) {
            // Drop the former member reader and any direct invitation. Back must not restore private stops.
            reads.values.forEach(Job::cancel)
            reads.clear()
            val previous = current.stack.dropLast(1).dropLastWhile { it.destination == Destination.INVITATIONS }
            mutable.update { it.copy(stack = previous + TravelerRoute(Destination.INVITATIONS),
                tripAction = null, trip = ReadState(), plan = ReadState(), members = ReadState(),
                stopCards = emptyMap(), invitations = ReadState(), recipientInvitations = ReadState(),
                recipientInvitationsAppendFailure = null, recipientInvitationsAppending = false,
                trips = ReadState(), tripListCursor = null) }
            refresh()
            return
        }
        if (action.phase == TripActionPhase.SUCCESS) {
            if (action.kind == TripActionKind.EDIT && action.registrationOnly) {
                mutable.update { it.copy(editingRegistration = false, tripAction = null,
                    stack = listOf(TravelerRoute(it.tab), TravelerRoute(Destination.TRIPS))) }
                refresh()
                return
            }
            when (action.kind) {
                TripActionKind.CANCEL, TripActionKind.COMPLETE -> return tripReceiptToProfile()
                TripActionKind.TRANSFER -> {
                    // Leave the former manager's navigation stack and re-read the member's access.
                    val id = current.route.id
                    val previous = current.stack.dropLastWhile {
                        it.id == id && it.destination in setOf(Destination.MEMBERS, Destination.TRIP)
                    }
                    reads.values.forEach(Job::cancel)
                    reads.clear()
                    mutable.update { it.copy(stack = previous + TravelerRoute(Destination.TRIP, id, tripArrival = TripArrival.TRANSFER),
                        tripAction = null, trip = ReadState(), members = ReadState(), plan = ReadState(),
                        invitations = ReadState(), writeFailure = null, saved = false) }
                    refresh()
                    return
                }
                else -> Unit
            }
        }
        mutable.update { it.copy(tripAction = null) }
        if (action.phase != TripActionPhase.CONFIRM) {
            if (action.kind == TripActionKind.EDIT) replace(TravelerRoute(Destination.TRIP, current.route.id))
            else if (action.kind == TripActionKind.LEAVE || action.phase == TripActionPhase.DENIED) open(TravelerRoute(Destination.TRIPS))
        }
    }
    private fun updateTrip(draft: TripDraft, image: TravelerImage?) {
        val current = state.value
        if (current.route.destination != Destination.TRIP_FORM || current.route.extra != "edit" ||
            current.trip.value?.role != TripCallerRole.ORGANIZER) return
        val registrationOnly = current.tripAction?.registrationOnly == true
        if (registrationOnly) {
            val original = current.trip.value
            if (original.id != current.route.id || original.capabilities?.canEditRegistration != true ||
                original.status != TripStatus.ACTIVE || image != null || draft.name != original.name ||
                draft.startsOn != original.startsOn || draft.endsOn != original.endsOn ||
                !draft.publicChanges.empty || draft.registrationOpensAt == null || draft.registrationClosesAt == null) return
        }
        tripWrite({
            when (val result = runtime.trips.update(current.route.id, draft, runtime.newOperationKey())) {
                is CatalogResult.Ready -> {
                    val banner = image?.let { runtime.trips.uploadBanner(result.value.id, it.bytes(), it.mimeType, runtime.newOperationKey()) }
                    CatalogResult.Ready(result.value to banner)
                }
                else -> result.failure()
            }
        }) { (trip, banner) ->
            val before = current.trip.value
            if (!registrationOnly && image == null && trip.id == before.id &&
                trip.capabilities?.visibility == TripVisibility.PRIVATE && trip.role == TripCallerRole.ORGANIZER &&
                trip.startsOn == draft.startsOn && trip.endsOn == draft.endsOn &&
                (trip.startsOn != before.startsOn || trip.endsOn != before.endsOn)) {
                mutable.update { it.copy(tripAction = null, editingRegistration = false, trip = ReadState(),
                    members = ReadState(), plan = ReadState(), tripFormBanner = null) }
                replace(TravelerRoute(Destination.TRIP, trip.id, tripArrival = TripArrival.SCHEDULE_SAVED))
                return@tripWrite
            }
            mutable.update { it.copy(trip = ReadState(trip), editingRegistration = false,
                tripAction = TripActionState(TripActionKind.EDIT, TripActionPhase.SUCCESS, registrationOnly = registrationOnly),
                media = if (banner == null) it.media else ReadState<CoverProcessing?>().result(banner.bannerProcessing(), now()),
                mediaPartial = banner != null && banner !is CatalogResult.Ready, tripFormBanner = null,
                unknownOutcome = banner?.uncertainWriteResult() == true,
                tripMutationRecovery = if (banner?.uncertainWriteResult() == true) TripMutationRecoveryState(true) else it.tripMutationRecovery) }
            if (banner is CatalogResult.Ready) watchMedia(true, banner.value.processing)
        }
    }
    fun manageTripInvitation(review: DecisionReview.TripInvite) {
        val current = state.value
        if (current.identity.generation != runtime.identity.generation || !review.allowed(current)) return
        val tripId = current.route.id
        tripWrite({
            val key = runtime.newOperationKey()
            if (review.resend) runtime.trips.resend(tripId, review.id, key)
            else runtime.trips.revoke(tripId, review.id, key)
        }) {
            mutable.update { it.copy(invitations = ReadState(), saved = true) }
            refresh()
        }
    }
    fun editInviteRecipient(recipient: String) {
        mutable.update { current ->
            if (!current.canInviteTraveler || current.busy || current.unknownOutcome || current.tripMutationRecovery.required) current
            else current.copy(inviteRecipient = recipient, processingInvitationTripId = null, saved = false)
        }
    }

    /** Only resolve a completed public username. An email never triggers account discovery. */
    suspend fun inviteRecipientProfile(): TravelerPublicProfile? {
        val start = state.value
        val username = start.inviteUsername ?: return null
        fun valid(current: TravelerState) = current.route == start.route && current.inviteUsername == username &&
            !current.busy && !current.unknownOutcome && !current.tripMutationRecovery.required &&
            current.identity.generation == start.identity.generation && current.identity.generation == runtime.identity.generation
        if (!valid(start)) return null
        return previewRead { runtime.publicContent.profile(username) }.value?.takeIf {
            !it.restricted && it.username == username && valid(state.value)
        }
    }

    fun invite() {
        val current = state.value
        if (!current.canInviteTraveler || current.busy || current.unknownOutcome || current.tripMutationRecovery.required ||
            current.identity.generation != runtime.identity.generation) return
        val recipient = current.inviteRecipient?.trim()?.takeIf(String::isNotEmpty) ?: return
        val tripId = current.route.id
        tripWrite({ runtime.trips.invite(tripId, recipient, runtime.newOperationKey()) }, action = ForegroundWrite.INVITE) {
            mutable.update { it.copy(inviteRecipient = null, processingInvitationTripId = tripId, invitations = ReadState()) }
            refresh()
        }
    }
    fun decideOpenTripInvitation(id: String, decision: InvitationDecision) {
        val current = state.value
        if (current.busy || current.identity.generation != runtime.identity.generation || current.openTripInvitationId != id) return
        invitationDecision(id, decision)
    }

    /** Resolve only the tapped row. The catalog page is artwork, never proof of invitation access. */
    suspend fun invitationRoute(item: TripInvitation, preferPublic: Boolean): InvitationRoutePreview? {
        val source = state.value.route
        val generation = runtime.identity.generation
        val expires = runCatching { kotlin.time.Instant.parse(item.expiresAt).toEpochMilliseconds() }.getOrNull() ?: return null
        fun current(): Boolean {
            val s = state.value
            return s.identity.signedIn && s.identity.generation == generation && runtime.identity.generation == generation &&
                !s.busy && s.route == source && source.destination == Destination.INVITATIONS && source.id.isBlank() &&
                !s.recipientInvitations.loading && s.recipientInvitations.failure == null &&
                s.recipientInvitations.value?.items?.singleOrNull { it.id == item.id } == item && expires > now()
        }
        if (item.status != "pending" || item.id.isBlank() || item.tripId.isBlank() || !current()) return null
        return try {
            val trip = (withContext(worker) { runtime.trips.detail(item.tripId) } as? CatalogResult.Ready)?.value ?: return null
            if (trip.id != item.tripId || trip.status != TripStatus.ACTIVE || trip.role != TripCallerRole.INVITEE ||
                trip.invitationId != item.id || !current()) return null
            if (preferPublic && source.extra.isBlank() && trip.capabilities?.visibility == TripVisibility.PUBLIC) {
                val offer = previewRead { runtime.trips.openTrip(trip.id) }.value
                currentCoroutineContext().ensureActive()
                if (!current()) return null
                if (offer?.id == trip.id && offer.viewer == OpenTripViewer.VISITOR) {
                    val reader = InvitationReader.Trip(trip, offer)
                    openRoute(reader.route(null).copy(recipientInvitationId = item.id), null, reader)
                    return null
                }
                // A missing or conflicting public projection grants no additional route access.
                return null
            }
            if (trip.workingItineraryId.isBlank()) return null
            val plan = (withContext(worker) { runtime.trips.workingPlan(trip.id) } as? CatalogResult.Ready)?.value ?: return null
            if (!current() || plan.itineraryId != trip.workingItineraryId) return null
            val days = plan.stops.filter { it.day > 0 && it.label.isNotBlank() }
                .sortedWith(compareBy(OwnedStop::day, OwnedStop::position)).groupBy({ it.day }, { it.label.trim() })
            if (days.isEmpty()) return null
            InvitationRoutePreview(days, trip.timezone,
                trip.bannerPhoto?.url?.takeIf(String::isNotBlank),
                plan.locations.filter { it.level == "city" }.singleOrNull()?.name?.takeIf(String::isNotBlank))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null // The optional route must never replace the invitation with a stale plan.
        }
    }

    fun invitationDecision(id: String, decision: InvitationDecision, routeShown: Boolean = false) {
        val current = state.value
        if (!current.identity.signedIn || current.identity.generation != runtime.identity.generation ||
            current.busy || current.tripMutationRecovery.required || id.isBlank()) return
        val tripId = when {
            current.openTripInvitationId == id -> current.route.id
            current.route.destination == Destination.INVITATIONS && current.route.id.isBlank() &&
                !current.recipientInvitations.loading && current.recipientInvitations.failure == null ->
                current.recipientInvitations.value?.items?.singleOrNull { it.id == id && it.status == "pending" }?.tripId
            else -> null
        }?.takeIf(String::isNotBlank) ?: return
        val accept = decision == InvitationDecision.ACCEPT
        tripWrite({ runtime.trips.decide(id, decision, runtime.newOperationKey()) },
            action = if (accept) ForegroundWrite.ACCEPT_INVITE else ForegroundWrite.DECLINE_INVITE) {
            if (state.value.route != current.route) return@tripWrite
            if (accept) {
                // The mutation returns no membership data. Read the new role before presenting a receipt.
                val arrival = if (routeShown) TripArrival.ACCEPTED_SUMMARY else TripArrival.ACCEPTED
                open(TravelerRoute(Destination.TRIP, tripId, tripArrival = arrival))
            } else if (current.route.destination == Destination.INVITATIONS && current.route.id.isBlank()) {
                // Only a confirmed recipient action opens the receipt. Back reloads the inbox.
                mutable.update { it.copy(recipientInvitations = ReadState()) }
                open(current.route.copy(recipientDeclineConfirmed = true))
            } else refresh()
        }
    }
    fun removeMember(review: DecisionReview.RemoveMember) {
        val current = state.value
        if (!review.allowed(current)) return
        val key = runtime.newOperationKey()
        tripWrite({ runtime.trips.removeMember(current.route.id, review.profileId, key) }) { refresh() }
    }

    /** Reviewing only reads; neither navigation nor Refresh can release or replay the saved write. */
    fun reviewTripMutation() = recoverTripMutation(false)
    fun startNewTripAction() = recoverTripMutation(true)
    fun closeTripMutationReview() {
        if (!state.value.busy) mutable.update { it.copy(tripMutationRecovery = it.tripMutationRecovery.copy(review = ReadState())) }
    }
    private fun recoverTripMutation(startNew: Boolean) {
        val initial = state.value
        if (!initial.tripMutationRecovery.required || !initial.identity.signedIn || initial.busy || writeJob?.isActive == true ||
            initial.identity.generation != runtime.identity.generation ||
            startNew && (initial.tripMutationRecovery.review.value == null || initial.tripMutationRecovery.review.failure != null)) return
        val epoch = runtime.identity.generation
        if ((initial.tripMutationRecovery.review.failure?.retryAtMillis ?: 0) > now()) return
        mutable.update { it.copy(busy = true, tripMutationRecovery = it.tripMutationRecovery.copy(
            review = it.tripMutationRecovery.review.copy(loading = true, failure = null)),
            itineraryMutationRecovery = it.itineraryMutationRecovery.copy(review = ReadState()),
            questGroupMutationRecovery = it.questGroupMutationRecovery.copy(review = ReadState())) }
        writeJob = viewModelScope.launch {
            try {
                if (startNew) {
                    val result = withContext(worker) { runtime.trips.startNewAction() }
                    if (runtime.identity.generation != epoch) return@launch
                    if (result is CatalogResult.Ready) {
                        mutable.update { it.copy(busy = false,
                            unknownOutcome = if (it.writeFailureJournal == MutationJournal.TRIP) false else it.unknownOutcome,
                            writeFailure = if (it.writeFailureJournal == MutationJournal.TRIP) null else it.writeFailure,
                            writeFailureJournal = if (it.writeFailureJournal == MutationJournal.TRIP) null else it.writeFailureJournal,
                            tripMutationRecovery = TripMutationRecoveryState()) }
                        refresh()
                    } else mutable.update { it.copy(tripMutationRecovery = TripMutationRecoveryState(true,
                        ReadState<List<TravelerTrip>>().result(result.failure(), now()))) }
                } else {
                    val result = withContext(worker) { runtime.trips.reviewPendingMutation() }
                    if (runtime.identity.generation != epoch) return@launch
                    mutable.update { it.copy(tripMutationRecovery = TripMutationRecoveryState(true,
                        ReadState<List<TravelerTrip>>().result(result, now()))) }
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                if (runtime.identity.generation == epoch) mutable.update { it.copy(tripMutationRecovery = TripMutationRecoveryState(true,
                    ReadState(failure = ReadFailure()))) }
            } finally {
                if (runtime.identity.generation == epoch) mutable.update { it.copy(busy = false,
                    tripMutationRecovery = it.tripMutationRecovery.copy(review = it.tripMutationRecovery.review.copy(loading = false))) }
            }
        }
    }

    private fun <T> tripWrite(call: suspend () -> CatalogResult<T>, action: ForegroundWrite? = null, success: suspend (T) -> Unit) =
        write(call, journal = MutationJournal.TRIP, action = action, success = success)

    fun reviewItineraryMutation() = recoverItineraryMutation(false)
    fun startNewItineraryAction() = recoverItineraryMutation(true)
    fun closeItineraryMutationReview() {
        if (!state.value.busy) mutable.update {
            it.copy(itineraryMutationRecovery = it.itineraryMutationRecovery.copy(review = ReadState()))
        }
    }
    private fun recoverItineraryMutation(startNew: Boolean) {
        val initial = state.value
        val review = initial.itineraryMutationRecovery.review
        if (!initial.itineraryMutationRecovery.required || !initial.identity.signedIn || initial.busy || writeJob?.isActive == true ||
            initial.identity.generation != runtime.identity.generation ||
            startNew && (review.value == null || review.failure != null) || (review.failure?.retryAtMillis ?: 0) > now()) return
        val epoch = runtime.identity.generation
        mutable.update {
            it.copy(busy = true, itineraryMutationRecovery = it.itineraryMutationRecovery.copy(
                review = review.copy(loading = true, failure = null)),
                tripMutationRecovery = it.tripMutationRecovery.copy(review = ReadState()),
                questGroupMutationRecovery = it.questGroupMutationRecovery.copy(review = ReadState()))
        }
        writeJob = viewModelScope.launch {
            try {
                if (startNew) {
                    val result = withContext(worker) { runtime.itineraries.startNewAction() }
                    if (runtime.identity.generation != epoch) return@launch
                    if (result is CatalogResult.Ready) {
                        mutable.update {
                            it.copy(busy = false,
                                unknownOutcome = if (it.writeFailureJournal == MutationJournal.ITINERARY) false else it.unknownOutcome,
                                writeFailure = if (it.writeFailureJournal == MutationJournal.ITINERARY) null else it.writeFailure,
                                writeFailureJournal = if (it.writeFailureJournal == MutationJournal.ITINERARY) null else it.writeFailureJournal,
                                itineraryMutationRecovery = ItineraryMutationRecoveryState())
                        }
                        refresh()
                    } else mutable.update {
                        it.copy(itineraryMutationRecovery = ItineraryMutationRecoveryState(true,
                            ReadState<List<OwnedItinerary>>().result(result.failure(), now())))
                    }
                } else {
                    val result = withContext(worker) { runtime.itineraries.reviewPendingMutation() }
                    if (runtime.identity.generation != epoch) return@launch
                    mutable.update {
                        it.copy(itineraryMutationRecovery = ItineraryMutationRecoveryState(true,
                            ReadState<List<OwnedItinerary>>().result(result, now())))
                    }
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                if (runtime.identity.generation == epoch) mutable.update {
                    it.copy(itineraryMutationRecovery = ItineraryMutationRecoveryState(true, ReadState(failure = ReadFailure())))
                }
            } finally {
                if (runtime.identity.generation == epoch) mutable.update {
                    it.copy(busy = false, itineraryMutationRecovery = it.itineraryMutationRecovery.copy(
                        review = it.itineraryMutationRecovery.review.copy(loading = false)))
                }
            }
        }
    }
    private fun <T> itineraryWrite(call: suspend () -> CatalogResult<T>, action: ForegroundWrite? = null,
        visitDay: Int? = null, success: suspend (T) -> Unit) =
        write(call, journal = MutationJournal.ITINERARY, action = action, visitDay = visitDay, success = success)

    fun showQuestGroupRecovery() {
        if (state.value.questGroupMutationRecovery.required) open(TravelerRoute(Destination.QUEST_GROUP_RECOVERY))
    }
    fun reviewQuestGroupMutation() = recoverQuestGroupMutation(false)
    fun startNewQuestGroupAction() = recoverQuestGroupMutation(true)
    fun closeQuestGroupMutationReview() {
        if (!state.value.busy) mutable.update { it.copy(questGroupMutationRecovery = it.questGroupMutationRecovery.copy(review = ReadState())) }
    }
    private fun recoverQuestGroupMutation(startNew: Boolean) {
        val initial = state.value
        val review = initial.questGroupMutationRecovery.review
        if (!initial.questGroupMutationRecovery.required || !initial.identity.signedIn || initial.busy || writeJob?.isActive == true ||
            initial.identity.generation != runtime.identity.generation ||
            startNew && (review.value == null || review.failure != null) || (review.failure?.retryAtMillis ?: 0) > now()) return
        val epoch = runtime.identity.generation
        mutable.update { it.copy(busy = true, questGroupMutationRecovery = it.questGroupMutationRecovery.copy(
            review = review.copy(loading = true, failure = null)), tripMutationRecovery = it.tripMutationRecovery.copy(review = ReadState()),
            itineraryMutationRecovery = it.itineraryMutationRecovery.copy(review = ReadState())) }
        writeJob = viewModelScope.launch {
            try {
                if (startNew) {
                    val result = withContext(worker) { runtime.questGroups.startNewAction() }
                    if (runtime.identity.generation != epoch) return@launch
                    if (result is CatalogResult.Ready) {
                        mutable.update { it.copy(busy = false,
                            unknownOutcome = if (it.writeFailureJournal == MutationJournal.QUEST_GROUP) false else it.unknownOutcome,
                            writeFailure = if (it.writeFailureJournal == MutationJournal.QUEST_GROUP) null else it.writeFailure,
                            writeFailureJournal = if (it.writeFailureJournal == MutationJournal.QUEST_GROUP) null else it.writeFailureJournal,
                            questGroupMutationRecovery = QuestGroupMutationRecoveryState()) }
                        if (state.value.route.destination == Destination.QUEST_GROUP_RECOVERY) back() else refresh()
                    } else mutable.update { it.copy(questGroupMutationRecovery = it.questGroupMutationRecovery.copy(
                        review = ReadState<QuestGroupRecoveryReview>().result(result.failure(), now()))) }
                } else {
                    val result = withContext(worker) { runtime.questGroups.reviewPendingMutation(language) }
                    if (runtime.identity.generation != epoch) return@launch
                    mutable.update { it.copy(questGroupMutationRecovery = it.questGroupMutationRecovery.copy(
                        review = ReadState<QuestGroupRecoveryReview>().result(result, now()))) }
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                if (runtime.identity.generation == epoch) mutable.update { it.copy(questGroupMutationRecovery = it.questGroupMutationRecovery.copy(
                    review = ReadState(failure = ReadFailure()))) }
            } finally {
                if (runtime.identity.generation == epoch) mutable.update { it.copy(busy = false,
                    questGroupMutationRecovery = it.questGroupMutationRecovery.copy(review = it.questGroupMutationRecovery.review.copy(loading = false))) }
            }
        }
    }

    private fun loadNotifications(page: Int = 1) {
        val filter = state.value.notificationClass
        val previous = state.value.notifications.value
        mutable.update { it.copy(notificationAppending = page > 1) }
        fetch("notifications", { it.notifications }, { s, r -> s.copy(notifications = if (page > 1 && r.value != null)
            r.copy(value = r.value.copy(items = (previous?.items.orEmpty() + r.value.items).distinctBy { it.id })) else r) }) {
            runtime.notifications.notifications(page, filter, language)
        }
    }
    /** Foreground delivery refreshes inbox-owned reads only; it cannot navigate or acknowledge. */
    fun notificationPushReceived() {
        val current = state.value
        if (!current.identityRestored || !current.identity.signedIn || current.identity.generation != runtime.identity.generation) return
        fetch("unread", { it.unread }, { old, read -> old.copy(unread = read) },
            routeKey = { TravelerRoute(Destination.NOTIFICATIONS) }) { runtime.notifications.unreadNotifications() }
        // Keep later infinite-scroll batches anchored while the user is reading them.
        if (current.route.destination == Destination.NOTIFICATIONS && (current.notifications.value?.page ?: 0) <= 1) loadNotifications()
    }
    private fun followInvitation(inboxId: String?, load: suspend () -> CatalogResult<InvitationReader>) {
        val current = state.value
        if (current.busy || current.invitationLink.loading || !current.identity.signedIn ||
            current.identity.generation != runtime.identity.generation) return
        fetch("invitation-target", { it.invitationLink }, { s, r ->
            if (inboxId == null || r.failure?.status !in setOf(401, 403, 404)) s.copy(invitationLink = r)
            else {
                fun withoutLink(notice: TravelerNotification) = if (notice.id == inboxId)
                    notice.copy(title = "", body = "", invitationTitle = null, invitationTripVisibility = null, targetUrl = null) else notice
                val page = s.notifications.value
                s.copy(invitationLink = r,
                    notifications = s.notifications.copy(value = page?.copy(items = page.items.map(::withoutLink))),
                    notification = s.notification.copy(value = s.notification.value?.let(::withoutLink)))
            }
        }, ready = { reader ->
            openRoute(reader.route(inboxId), loadedParticipationId = null, invitation = reader)
        }, call = load)
    }

    fun openInvitedQuest() {
        val s = state.value
        val item = s.groupInvitation.value ?: return
        if (s.route.destination != Destination.QUEST_GROUP_INVITATION || s.route.id != item.id ||
            s.groupInvitation.failure != null || s.groupInvitation.loading || s.profile.loading || s.profile.failure != null ||
            item.status != "pending" || item.profileId != s.profile.value?.profileId || item.questTitle.isNullOrBlank() ||
            item.questSlug.isNullOrBlank()) return
        followInvitation(null) { runtime.readInvitedQuest(item.questId, item.questSlug) }
    }

    fun openInvitationTitle(id: String) {
        val s = state.value
        val notice = when (s.route.destination) {
            Destination.NOTIFICATIONS -> s.notifications.value?.items?.singleOrNull { it.id == id }
            Destination.NOTIFICATION_DETAIL -> s.notification.value?.takeIf {
                s.route.id == id && !s.notification.loading && s.notification.failure == null && it.id == id
            }
            else -> null
        } ?: return
        if (notice.invitationTarget != null) followInvitation(id) { runtime.readInvitationTarget(notice, language) }
    }

    fun openNotification(id: String) = open(TravelerRoute(Destination.NOTIFICATION_OPEN, id))

    fun previewInboxItem(id: String) {
        if (state.value.route.destination == Destination.NOTIFICATIONS)
            open(TravelerRoute(Destination.NOTIFICATION_OPEN, id, PreviewInboxTarget))
    }

    fun checkGroupInvitation() {
        val current = state.value
        val notice = current.notification.value ?: return
        if (current.route.destination != Destination.NOTIFICATION_DETAIL || current.route.id != notice.id ||
            current.notification.loading || current.notification.failure != null || current.busy) return
        val invitation = notificationRoute(notice.targetUrl) ?: return
        if (invitation.destination == Destination.QUEST_GROUP_INVITATION)
            open(TravelerRoute(Destination.NOTIFICATION_OPEN, notice.id, invitation.id))
    }
    fun openAppeal(actionId: String) {
        val s = state.value
        if (s.busy || s.appealDraft != null || !s.identity.signedIn ||
            s.identity.generation != runtime.identity.generation ||
            s.ownerModeration.value?.singleOrNull { it.id == actionId }?.canAppeal != true) return
        val draft = ModerationAppealDraft(actionId)
        if (s.publicationDecision?.id == actionId) {
            // Enter the normal owner form and re-read eligibility before allowing a submission.
            openRoute(TravelerRoute(Destination.OWNER_MODERATION, id = s.route.id), null, appeal = draft)
        } else if (s.ownerModerationVisible) {
            mutable.update { it.copy(appealDraft = draft, writeFailure = null) }
        }
    }

    fun changeAppealReason(reason: String) {
        val s = state.value
        val draft = s.appealDraft ?: return
        if (s.busy || s.unknownOutcome || !s.ownerModerationVisible) return
        val key = if (draft.reason.trim() == reason.trim()) draft.operationKey else ""
        mutable.update { it.copy(appealDraft = draft.copy(reason = reason, operationKey = key)) }
    }

    fun settingsFromAppeal() {
        val current = state.value
        if (current.submittedAppeal == null || current.busy || current.identity.generation != runtime.identity.generation) return
        mutable.update { it.copy(appealReceiptId = null) }
        if (current.stack.getOrNull(current.stack.lastIndex - 1) == TravelerRoute(Destination.PROFILE_SETTINGS)) back()
        else open(TravelerRoute(Destination.PROFILE_SETTINGS))
    }

    fun submitAppeal() {
        val s = state.value
        val draft = s.appealDraft ?: return
        val repository = runtime.moderation ?: return
        if (s.busy || s.unknownOutcome || !draft.valid || !s.ownerModerationVisible || !s.identity.signedIn ||
            s.identity.generation != runtime.identity.generation ||
            s.ownerModeration.value?.singleOrNull { it.id == draft.actionId }?.canAppeal != true) return
        val key = draft.operationKey.ifBlank { runtime.newOperationKey() }
        mutable.update { it.copy(appealDraft = draft.copy(operationKey = key)) }
        write(action = ForegroundWrite.APPEAL, call = {
            val result = repository.submitAppeal(draft.actionId, draft.reason.trim(), key)
            if (result is CatalogResult.Ready && result.value.actionId != draft.actionId) CatalogResult.InvalidResponse else result
        }, handleFailure = { failure ->
            if (failure is CatalogResult.HttpError && failure.status in setOf(403, 404, 409)) {
                mutable.update { it.copy(appealDraft = null, appealReceiptId = null, writeFailure = ReadFailure(failure.status)) }
                loadOwnerModeration()
                true
            } else false
        }) { receipt ->
            mutable.update { current ->
                val actions = current.ownerModeration.value?.map {
                    if (it.id == receipt.actionId) it.copy(appealAvailable = false, appeal = receipt) else it
                }
                current.copy(appealDraft = null, appealReceiptId = receipt.id, ownerModeration = current.ownerModeration.copy(value = actions))
            }
        }
    }

    /** A restored static destination must revalidate its source; another owner action is not proof of this notification's target. */
    private fun loadOwnerModeration() {
        if ((state.value.ownerModeration.failure?.retryAtMillis ?: 0) > now()) return
        fun actions() = fetch("owner-moderation", { it.ownerModeration }, { s, r ->
            val draft = s.appealDraft
            // An uncertain write is resolved by a fresh owner read. Never replay from refresh.
            if (draft == null || r.loading || r.failure != null) s.copy(ownerModeration = r)
            else {
                val action = if (s.route.id.isNotBlank()) r.value?.currentHideFor(s.route.id)?.takeIf { it.id == draft.actionId }
                    else r.value?.singleOrNull { it.id == draft.actionId }
                s.copy(ownerModeration = r, appealDraft = draft.takeIf { action?.canAppeal == true },
                    unknownOutcome = false, writeFailure = if (action?.appeal != null) null else s.writeFailure)
            }
        }) {
            runtime.moderation?.actions() ?: CatalogResult.HttpError(503)
        }
        val inbox = state.value.route.inboxId
        if (inbox == null) { actions(); return }
        fetch("moderation-notification", { it.notification }, { s, r ->
            s.copy(notification = r, ownerModeration = if (r.loading || r.failure != null)
                ReadState(loading = r.loading, failure = r.failure) else s.ownerModeration)
        }, ready = { notification ->
            if (notification.id == inbox && notification.targetUrl == "/me/itinerary-moderation") actions()
            else mutable.update { it.copy(ownerModeration = ReadState(failure = ReadFailure(404, "TARGET_UNAVAILABLE"))) }
        }) { runtime.notifications.notification(inbox, language) }
    }
    fun openNoticeDocument() {
        val current = state.value
        val item = current.notification.value ?: return
        if (current.notification.loading || current.notification.failure != null || !current.route.matchesNotice(item)) return
        item.legalReader?.let(::open)
    }

    fun returnToNotifications() {
        if (state.value.busy) return
        reads.values.forEach(Job::cancel); reads.clear()
        mutable.update { s ->
            val index = s.stack.indexOfLast { it.destination == Destination.NOTIFICATIONS }
            s.copy(stack = if (index >= 0) s.stack.take(index + 1) else s.stack.take(1) + TravelerRoute(Destination.NOTIFICATIONS),
                writeFailure = null, notification = ReadState(), noticeDocument = ReadState())
        }
        refresh()
    }
    /** Called after the authorized target has rendered a frame, never by list fetch or target GET alone. */
    fun targetVisible(route: TravelerRoute) {
        val s = state.value
        val inbox = route.inboxId ?: return
        if (route != s.route || !s.identity.signedIn || s.identity.generation != runtime.identity.generation) return
        val visible = when (route.destination) {
            Destination.LEGAL -> s.visibleNoticeDocument != null
            Destination.FRIENDS, Destination.PUBLIC_PLAN, Destination.PUBLIC_PROFILE -> s.friendTargetReady(friends?.state?.value)
            Destination.QUEST, Destination.APPLY -> if (route.discussionMessageId != null) s.focusedDiscussionReady
                else s.invitedReaderReady || s.friendTargetReady(friends?.state?.value)
            Destination.TRIP -> s.trip.value?.id == route.id && s.trip.failure == null && !s.trip.loading
            Destination.APPLICATION -> s.application.value?.id == route.id && s.application.failure == null && !s.application.loading
            Destination.NOTICE -> s.notice.value?.id == route.id && s.notice.failure == null && !s.notice.loading
            Destination.QUEST_GROUP -> s.group.value?.id == route.id && s.group.failure == null && !s.group.loading
            Destination.QUEST_GROUP_INVITATION -> s.groupInvitation.value?.id == route.id && s.groupInvitation.failure == null && !s.groupInvitation.loading
            Destination.OWNER_MODERATION -> s.ownerModerationVisible
            else -> false
        }
        val identity = runtime.identity.generation
        if (!visible || !acknowledgements.add(identity to inbox)) return
        viewModelScope.launch {
            val result = withContext(worker) { runtime.notifications.markNotificationRead(inbox) }
            if (result !is CatalogResult.Ready) acknowledgements.remove(identity to inbox)
        }
    }

    fun register(draft: RegistrationDraft) {
        if (state.value.identity.googleOnboardingRequired && state.value.route.extra != "email") { auth { runtime.identity.completeGoogle(draft) }; return }
        val key = registrationKey ?: runtime.newOperationKey().also { registrationKey = it }
        write(checkConsent = false, call = { runtime.registration.register(draft, key).catalog() },
            handleFailure = { failure ->
                // A definitive rejection allows a corrected draft to use a fresh operation key.
                if (failure is CatalogResult.HttpError && failure.status == 409 &&
                    CatalogFieldIssue("username", "taken") in failure.fieldIssues) registrationKey = null
                false
            }) {
            registrationKey = null; mutable.update { it.copy(verificationEmail = draft.email.trim(),
                verificationStep = VerificationStep.INPUT, verificationResent = false, verificationRetryAt = 0) }; replace(TravelerRoute(Destination.VERIFY))
        }
    }
    fun editRejectedRegistration() {
        mutable.update { if (it.registrationUsernameConflict && !it.busy) it.copy(writeFailure = null) else it }
    }

    suspend fun checkRegistrationUsername(username: String): RegistrationResult<UsernameAvailability> =
        withContext(worker) { runtime.registration.usernameAvailable(username) }
    fun registrationDocument(type: String?) {
        if (state.value.route.destination == Destination.REGISTER && !state.value.busy && type in listOf(null, "terms", "privacy"))
            mutable.update { it.copy(registrationDocument = type) }
    }
    fun notificationFilter(filter: NotificationClass?) { mutable.update { it.copy(notificationClass = filter, notifications = ReadState()) }; refresh() }
    fun forgot(email: String) = write(checkConsent = false, action = ForegroundWrite.RESET_PASSWORD, call = { runtime.registration.forgotPassword(email).catalog() }) {
        mutable.update { it.copy(saved = true) }
    }

    private fun replace(route: TravelerRoute, createdOpenTripId: String? = null) {
        mutable.update { it.copy(createdOpenTripId = createdOpenTripId, emptyApplicationsForReceipt = ReadState(), busy = false, stack = it.stack.dropLast(1) + route, writeFailure = null, saved = true,
            tripCreationPanels = emptyList(), tripPublicProfilePhase = null) }
        refresh()
    }
    private fun <T> fetch(key: String, current: (TravelerState) -> ReadState<T>,
        update: (TravelerState, ReadState<T>) -> TravelerState, ready: (T) -> Unit = {}, settled: () -> Unit = {},
        routeKey: (TravelerRoute) -> TravelerRoute = { it }, call: suspend () -> CatalogResult<T>) {
        val initial = current(state.value)
        if ((initial.failure?.retryAtMillis ?: 0) > now()) return
        reads.remove(key)?.cancel()
        val route = routeKey(state.value.route); val generation = runtime.identity.generation
        mutable.update { update(it, initial.copy(loading = true, failure = null)) }
        reads[key] = viewModelScope.launch {
            val result = try { withContext(worker) { call() } }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { CatalogResult.NetworkError }
            ensureActive()
            if (routeKey(state.value.route) == route && runtime.identity.generation == generation) {
                mutable.update { update(it, current(it).result(result, now())) }
                if (result is CatalogResult.Ready) ready(result.value)
                if (routeKey(state.value.route) == route && runtime.identity.generation == generation) settled()
            }
        }
    }
    private fun reviewConsent() = mutable.update { current ->
        if (current.route.destination == Destination.LEGAL) current
        else current.copy(busy = false, submittingWrite = false, foregroundWrite = null,
            stack = current.stack + TravelerRoute(Destination.LEGAL))
    }

    private fun blockedWrite(reason: CatalogResult<Nothing>, action: ForegroundWrite?) {
        if (reason.requiresConsent()) return reviewConsent()
        val failure = ReadState<Unit>().result(reason, now()).failure
        mutable.update { it.copy(writeFailure = failure, writeFailureJournal = null, unknownOutcome = false) }
        if (action == ForegroundWrite.COMMENT || action == ForegroundWrite.REPLY) {
            updateDiscussion { it.copy(writeFailure = failure) }
        }
    }

    private fun <T> write(call: suspend () -> OperationResult<T>, checkConsent: Boolean = true, journal: MutationJournal? = null,
        action: ForegroundWrite? = null, visitDay: Int? = null,
        handleFailure: (CatalogResult<T>) -> Boolean = { false }, success: suspend (T) -> Unit) {
        if (checkConsent && !state.value.identity.signedIn) { requireLogin(); return }
        if (state.value.busy || writeJob?.isActive == true || (state.value.writeFailure?.retryAtMillis ?: 0) > now()) return
        val epoch = runtime.identity.generation
        if (action == ForegroundWrite.COMMENT || action == ForegroundWrite.REPLY) {
            updateDiscussion { it.copy(writeFailure = null) }
        }
        val spotReview = when (action) {
            ForegroundWrite.SAVE_SPOT -> SpotSaveReview(state.value.route.id, true)
            ForegroundWrite.UNSAVE_SPOT -> SpotSaveReview(state.value.route.id, false)
            else -> null
        }
        mutable.update { it.copy(busy = true, foregroundWrite = action, visitActionDay = visitDay, writeFailure = null, writeFailureJournal = journal, saved = false,
            tripMutationRecovery = if (journal == MutationJournal.TRIP) it.tripMutationRecovery.copy(review = ReadState()) else it.tripMutationRecovery,
            itineraryMutationRecovery = if (journal == MutationJournal.ITINERARY) it.itineraryMutationRecovery.copy(review = ReadState()) else it.itineraryMutationRecovery,
            questGroupMutationRecovery = if (journal == MutationJournal.QUEST_GROUP) it.questGroupMutationRecovery.copy(review = ReadState(),
                title = it.group.value?.questTitle ?: it.groupInvitation.value?.questTitle ?: it.quest.value?.card?.title ?: it.questGroupMutationRecovery.title) else it.questGroupMutationRecovery) }
        writeJob = viewModelScope.launch {
            try {
                if (checkConsent) {
                    val pending = try { withContext(worker) { runtime.legal.pending(language) } }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { CatalogResult.NetworkError }
                    if (runtime.identity.generation != epoch) return@launch
                    if (pending !is CatalogResult.Ready) return@launch blockedWrite(pending.failure(), action)
                    if (pending.value.isNotEmpty()) return@launch reviewConsent()
                }
                mutable.update { it.copy(submittingWrite = true) }
                val outcome = withContext(worker) { call() }
                if (runtime.identity.generation != epoch) return@launch
                val result = when (outcome) {
                    is OperationResult.NotSent -> return@launch blockedWrite(outcome.failure, action)
                    is CatalogResult -> outcome
                }
                if (checkConsent && result.requiresConsent()) return@launch reviewConsent()
                mutable.update { it.copy(busy = false, submittingWrite = false, foregroundWrite = null) }
                if (result is CatalogResult.Ready) { mutable.update { it.copy(unknownOutcome = false, writeFailureJournal = null,
                    tripMutationRecovery = if (journal == MutationJournal.TRIP) TripMutationRecoveryState() else it.tripMutationRecovery,
                    itineraryMutationRecovery = if (journal == MutationJournal.ITINERARY) ItineraryMutationRecoveryState() else it.itineraryMutationRecovery,
                    questGroupMutationRecovery = if (journal == MutationJournal.QUEST_GROUP) QuestGroupMutationRecoveryState() else it.questGroupMutationRecovery) }; success(result.value) }
                else if (!handleFailure(result)) {
                    val failure = ReadState<T>().result(result, now()).failure
                    val copyRejected = action == ForegroundWrite.COPY && result is CatalogResult.HttpError &&
                        result.status in setOf(403, 404) && !result.uncertainWriteResult()
                    mutable.update { it.copy(writeFailure = if (copyRejected) failure?.copy(rejectedCopy = true) else failure,
                        spotSaveReview = spotReview?.takeIf { result.uncertainWriteResult() }?.copy(
                            serviceUnavailable = result is CatalogResult.HttpError && result.status == 503),
                        unknownOutcome = result.uncertainWriteResult(),
                        tripMutationRecovery = if (journal == MutationJournal.TRIP && (result.uncertainWriteResult() || result is CatalogResult.HttpError && result.code == TravelerTripRepository.PENDING_MUTATION_CODE))
                            TripMutationRecoveryState(true) else it.tripMutationRecovery,
                        itineraryMutationRecovery = if (journal == MutationJournal.ITINERARY && (result.uncertainWriteResult() || result is CatalogResult.HttpError && result.code in setOf(
                            TravelerItineraryRepository.PENDING_MUTATION_CODE, TravelerItineraryRepository.EXPIRED_MUTATION_CODE)))
                            ItineraryMutationRecoveryState(true) else it.itineraryMutationRecovery,
                        questGroupMutationRecovery = if (journal == MutationJournal.QUEST_GROUP && (result.uncertainWriteResult() || result is CatalogResult.HttpError && result.code in setOf(
                            TravelerQuestGroupRepository.PENDING_MUTATION_CODE, TravelerQuestGroupRepository.EXPIRED_MUTATION_CODE)))
                            it.questGroupMutationRecovery.copy(required = true) else it.questGroupMutationRecovery) }
                    if (state.value.applicationNeedsReload) {
                        mutable.update {
                            if (it.route.destination == Destination.APPLICATION) it.copy(
                                application = ReadState(), applications = ReadState(), trip = ReadState())
                            else it.copy(applicationEditor = it.applicationEditor.copy(review = null), openTrip = ReadState())
                        }
                        // A conflict alone says nothing about the registration period. Read only
                        // the current public offer. Never resend the application or reload private data.
                        val current = state.value
                        if (action == ForegroundWrite.SEND_APPLICATION && current.writeFailure?.status == 409 &&
                            !current.tripMutationRecovery.required && !current.unknownOutcome &&
                            current.route.destination == Destination.APPLY && current.route.extra == "form") {
                            loadOpenTrip(current.route.id, includeStops = false)
                        }
                    }
                    if (journal == MutationJournal.TRIP && state.value.tripMutationRecovery.required && state.value.tripAction?.kind != TripActionKind.EDIT)
                        mutable.update { it.copy(tripAction = null) } // The read-back reader replaces an unresolved confirmation; no replay.
                    if (state.value.tripAction?.kind == TripActionKind.COMPLETE && result is CatalogResult.HttpError &&
                        result.code.equals("trip_not_started", ignoreCase = true))
                        mutable.update { it.copy(tripAction = it.tripAction?.copy(phase = TripActionPhase.DENIED), writeFailure = null) }
                    if (journal == MutationJournal.QUEST_GROUP && state.value.questGroupMutationRecovery.required) showQuestGroupRecovery()
                    else if (state.value.spotSaveReview != null) checkSavedStatus()
                    else if (state.value.unknownOutcome) refresh() // Read recovery only. Never replay a write.
                    else if (journal == MutationJournal.TRIP && state.value.tripCreationPanel == TripCreationPanel.REVIEW &&
                        state.value.writeFailure?.tripDescriptionChanged == true) loadItinerary(state.value.route.id)
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { if (runtime.identity.generation == epoch && !handleFailure(CatalogResult.NetworkError)) mutable.update { it.copy(writeFailure = ReadFailure(), unknownOutcome = true, spotSaveReview = spotReview,
                tripAction = if (journal == MutationJournal.TRIP && it.tripAction?.kind != TripActionKind.EDIT) null else it.tripAction,
                tripMutationRecovery = if (journal == MutationJournal.TRIP) TripMutationRecoveryState(true) else it.tripMutationRecovery,
                itineraryMutationRecovery = if (journal == MutationJournal.ITINERARY) ItineraryMutationRecoveryState(true) else it.itineraryMutationRecovery,
                questGroupMutationRecovery = if (journal == MutationJournal.QUEST_GROUP) it.questGroupMutationRecovery.copy(required = true) else it.questGroupMutationRecovery) } }
            finally { if (runtime.identity.generation == epoch) mutable.update { it.copy(busy = false, submittingWrite = false, foregroundWrite = null) } }
        }
    }
}

private fun CatalogResult<*>.requiresConsent() = this is CatalogResult.HttpError && status == 409 && code == ConsentRequiredCode

private fun CatalogResult<*>.uncertainWriteResult() = this is CatalogResult.NetworkError || this is CatalogResult.InvalidResponse ||
    this is CatalogResult.Maintenance || this is CatalogResult.HttpError && status >= 500

private val rootTabs = setOf(Destination.HOME, Destination.COMMUNITY, Destination.EXPLORER, Destination.OPEN_TRIPS, Destination.PROFILE)

internal fun Destination.isAuthenticationScreen() = this in setOf(Destination.LOGIN, Destination.REGISTER, Destination.VERIFY, Destination.FORGOT)

private fun rootTab(stack: List<TravelerRoute>) = stack.first().destination.takeIf { it in rootTabs } ?: Destination.HOME
private val TravelerRoute.retainsSpotQuery get() = destination == Destination.EXPLORER ||
    destination == Destination.CATALOG && extra == CatalogKind.SPOT.name

private data class DiscoverySearchOrigin(val route: TravelerRoute, val communityTab: Int? = null)
private val TravelerState.discoverySearchOrigin get() = when {
    route.destination == Destination.OPEN_TRIPS -> DiscoverySearchOrigin(route)
    route.destination == Destination.COMMUNITY && communityTab in 0..2 -> DiscoverySearchOrigin(route.copy(communityPage = CommunityPage.FEED), communityTab)
    else -> null
}

private fun signedInStack(stack: List<TravelerRoute>) = stack.dropLastWhile { it.destination.isAuthenticationScreen() }
    .ifEmpty { listOf(TravelerRoute(Destination.HOME)) }
private fun authenticationStack(stack: List<TravelerRoute>): List<TravelerRoute> {
    val children = stack.takeLastWhile { it.destination.isAuthenticationScreen() && it.destination != Destination.LOGIN }
    return listOf(TravelerRoute(Destination.LOGIN)) + children
}

private fun CatalogResult<ItineraryCoverStatus>.coverProcessing(): CatalogResult<CoverProcessing> = when (this) {
    is CatalogResult.Ready -> CatalogResult.Ready(value.processing)
    else -> failure()
}
private fun CatalogResult<TripBannerStatus>.bannerProcessing(): CatalogResult<CoverProcessing> = when (this) {
    is CatalogResult.Ready -> CatalogResult.Ready(value.processing)
    else -> failure()
}

internal fun <T> CatalogResult<T>.failure(): CatalogResult<Nothing> = when (this) {
    is CatalogResult.HttpError -> this
    is CatalogResult.Maintenance -> this
    CatalogResult.InvalidResponse -> CatalogResult.InvalidResponse
    CatalogResult.NetworkError -> CatalogResult.NetworkError
    is CatalogResult.Ready -> error("Expected failure")
}
private fun <T> RegistrationResult<T>.catalog(): CatalogResult<T> = when (this) {
    is RegistrationResult.Ready -> CatalogResult.Ready(value)
    is RegistrationResult.Failed -> CatalogResult.HttpError(status, retryAfterSeconds, code,
        if (usernameTaken) listOf(CatalogFieldIssue("username", "taken")) else emptyList())
}
private fun <T> ItineraryWriteResult<T>.catalog(): CatalogResult<T> = when (this) {
    is ItineraryWriteResult.Completed -> CatalogResult.Ready(value)
    is ItineraryWriteResult.Failed -> cause
    ItineraryWriteResult.PendingDifferentAction -> CatalogResult.HttpError(409, code = TravelerItineraryRepository.PENDING_MUTATION_CODE)
    ItineraryWriteResult.Expired -> CatalogResult.HttpError(409, code = TravelerItineraryRepository.EXPIRED_MUTATION_CODE)
    ItineraryWriteResult.StorageFailure -> CatalogResult.InvalidResponse
}
