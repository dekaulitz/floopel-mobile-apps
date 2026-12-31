package com.floopel.feature.traveler.presentation

import androidx.compose.foundation.layout.*
import com.floopel.feature.traveler.presentation.friends.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.svg.SvgDecoder
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.component.FloopelTopBar
import com.floopel.core.designsystem.component.FloopelBottomNavigation
import com.floopel.core.designsystem.component.FloopelNavigationTab
import androidx.compose.ui.graphics.ColorFilter
import coil3.compose.AsyncImage
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.FloopelCatalogTypography
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.TravelerMapRenderer
import com.floopel.feature.traveler.TravelerMapLocationStatus
import com.floopel.feature.traveler.domain.model.GeoPoint
import com.floopel.feature.traveler.domain.model.TripVisibility
import com.floopel.feature.traveler.domain.model.AppealStatus
import com.floopel.feature.traveler.domain.model.TripNoticeOutcome
import com.floopel.feature.traveler.domain.model.TravelerImage
import com.floopel.feature.traveler.domain.model.CatalogKind
import com.floopel.feature.traveler.domain.model.ProfilePhotoSelection
import com.floopel.feature.traveler.domain.repository.ProfilePhotoCropper
import com.floopel.feature.traveler.domain.repository.TripBannerCropper
import com.floopel.feature.traveler.feature.auth.GoogleLinkRequiredCode
import com.floopel.feature.traveler.feature.auth.LogoutLifecyclePolicy
import com.floopel.feature.traveler.links.*
import com.floopel.feature.traveler.presentation.account.*
import com.floopel.feature.traveler.presentation.catalog.*
import com.floopel.feature.traveler.presentation.home.TravelerHomeContent
import com.floopel.feature.traveler.presentation.home.HomeRecovery
import com.floopel.feature.traveler.presentation.home.offerHomeRecovery
import com.floopel.feature.traveler.presentation.home.partialHomeAvailable
import com.floopel.feature.traveler.presentation.itinerary.*
import com.floopel.feature.traveler.presentation.quest.*
import com.floopel.feature.traveler.presentation.passport.*
import com.floopel.feature.traveler.domain.model.QuestSearchItem
import com.floopel.feature.traveler.domain.model.OpenTripSearchItem
import com.floopel.feature.traveler.presentation.search.DirectoryActions
import com.floopel.feature.traveler.presentation.search.searchPageTitle
import com.floopel.feature.traveler.presentation.search.HomeSearchAreaPicker
import com.floopel.feature.traveler.presentation.search.HomeSearchScreen
import com.floopel.feature.traveler.presentation.search.HomeSearchType
import com.floopel.feature.traveler.presentation.search.offline
import com.floopel.feature.traveler.presentation.search.HomeSearchViewModel
import com.floopel.feature.traveler.presentation.trip.*
import com.floopel.feature.traveler.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect

@Composable
internal fun TravelerRoot(runtime: TravelerRuntime, share: (String) -> Unit,
    googleSignIn: (suspend (nonce: String) -> String?)?,
    photoPicker: (suspend () -> TravelerImage?)?,
    startupSurface: ((Boolean) -> Unit)?,
    language: String,
    selectLanguage: ((String) -> Unit)?,
    profilePhotoPicker: (suspend () -> ProfilePhotoSelection?)?,
    profilePhotoCropper: ProfilePhotoCropper?,
    photoWindowStyle: @Composable (Boolean) -> Unit,
    mapRenderer: TravelerMapRenderer?,
    mapLocation: (suspend () -> GeoPoint?)?,
    mapLocationStatus: () -> TravelerMapLocationStatus,
    bannerCropper: TripBannerCropper?,
    publicLinks: TravelerPublicLinks,
    incomingLink: TravelerIncomingLink?,
    onLinkConsumed: (Long) -> Unit,
    deviceNotifications: com.floopel.feature.traveler.domain.repository.TravelerDeviceNotifications?,
    pushTap: com.floopel.feature.traveler.domain.repository.TravelerPushTap?,
    onPushConsumed: (Long) -> Unit,
    reduceMotion: Boolean,
    copyPrivateLink: ((String) -> Boolean)?,
    automaticMapLocation: (suspend () -> GeoPoint?)?,
    backHandler: @Composable (Boolean, () -> Unit) -> Unit) {
    remember(runtime) {
        SingletonImageLoader.setSafe { context -> ImageLoader.Builder(context).components { add(SvgDecoder.Factory()) }.build() }
    }
    var savedStack by rememberSaveable { mutableStateOf("") }
    val model = viewModel { TravelerViewModel(runtime, savedStack) }
    val explorer = viewModel(key = "explorer-map") { ExplorerViewModel(runtime.catalog, runtime.trips, runtime.identity) }
    val explorerSavedState = rememberSaveableStateHolder()
    val profileSavedState = rememberSaveableStateHolder()
    val explorerState by explorer.state.collectAsStateWithLifecycle()
    val homeSearch = viewModel(key = "home-search") {
        HomeSearchViewModel(runtime.catalog, runtime.identity, directory = runtime.directory)
    }
    val homeSearchState by homeSearch.state.collectAsStateWithLifecycle()
    LaunchedEffect(language) { model.changeLanguage(language) }
    var erasureOpen by rememberSaveable { mutableStateOf(false) }
    val erasure = runtime.erasure?.let { repository ->
        viewModel(key = "account-erasure") { ErasureViewModel(repository, runtime.identity, runtime.newOperationKey) }
    }
    val platformScope = rememberCoroutineScope()
    var googleBusy by remember { mutableStateOf(false) }
    val state by model.state.collectAsStateWithLifecycle()
    val startGoogleSignIn: (() -> Unit)? = googleSignIn?.let { provider ->
        {
            if (!googleBusy) {
                googleBusy = true
                platformScope.launch {
                    val loginRoute = model.state.value.route
                    val generation = runtime.identity.generation
                    fun ownsAttempt() = loginRoute.destination == Destination.LOGIN &&
                        model.state.value.route == loginRoute && runtime.identity.generation == generation
                    try {
                        val challenge = model.googleSignInChallenge() ?: return@launch
                        if (!ownsAttempt()) return@launch
                        val token = provider(challenge.nonce)
                        currentCoroutineContext().ensureActive()
                        if (token != null && ownsAttempt()) model.loginGoogle(token, challenge.id)
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { if (ownsAttempt()) model.googleUnavailable() }
                    finally { googleBusy = false }
                }
            }
        }
    }
    val questCatalogSavedState = key(state.identity.generation, state.stack.any { it.destination == Destination.QUESTS }) {
        rememberSaveableStateHolder()
    }
    val questActivitySavedState = key(state.identity.generation) { rememberSaveableStateHolder() }
    val editorState = key(state.identity.generation) { rememberSaveableStateHolder() }
    // Keep the draft only while this visit remains in the current traveler's stack.
    val visitEditor = key(state.identity.generation, state.stack.lastOrNull { it.destination == Destination.STOP_FORM }) {
        rememberSaveableStateHolder()
    }
    LaunchedEffect(state.stack) {
        if (state.stack.none { it.destination == Destination.PROFILE_EDIT }) editorState.removeState("edit")
    }
    val homeSavedState = key(state.identity.generation) { rememberSaveableStateHolder() }
    val searchSavedState = key(state.identity.generation, language) { rememberSaveableStateHolder() }
    val invitationSavedState = key(state.identity.generation, state.stack.any { it.destination == Destination.INVITATIONS }) {
        rememberSaveableStateHolder()
    }
    val directorySavedState = key(state.identity.generation, language, state.stack.any { it.isSpotDirectory }) {
        rememberSaveableStateHolder()
    }
    fun openCatalogSearch(type: HomeSearchType, source: String = type.name) {
        val requested = TravelerRoute(Destination.SEARCH, id = source, extra = type.name)
        val previous = model.state.value.route
        model.open(requested)
        if (previous != requested && model.state.value.route == requested) {
            homeSearch.resetForLaunch(source, type, previous.areaCategory.takeIf { previous.isSpotDirectory }, language)
            searchSavedState.removeState(source.ifBlank { "search" })
        }
    }
    val openHomeSearch: () -> Unit = {
        if (runtime.globalCatalogSearch) openCatalogSearch(HomeSearchType.ALL, "")
        else model.open(TravelerRoute(Destination.SEARCH))
    }
    val catalogSearch: ((HomeSearchType) -> Unit)? =
        if (runtime.globalCatalogSearch) ({ type -> openCatalogSearch(type) }) else null
    val homeSearchActive = state.identity.signedIn && state.route.destination == Destination.SEARCH
    if (homeSearchActive) {
        val searchRoute = state.route
        val initialType = HomeSearchType.entries.firstOrNull { it.name == searchRoute.extra } ?: HomeSearchType.ALL
        DisposableEffect(homeSearch, state.identity.generation, language, searchRoute) {
            homeSearch.attach(language, searchRoute.id, initialType)
            onDispose { homeSearch.detach() }
        }
    }
    val searchAreaOpen = homeSearchActive && homeSearchState.areaPickerOpen
    val bannerModel = bannerCropper?.let { cropper -> viewModel(key = "trip-banner-crop") { TripBannerCropViewModel(cropper) } }
    val bannerState = bannerModel?.state?.collectAsStateWithLifecycle()?.value
    LaunchedEffect(state.route, state.identity.generation, state.identity.signedIn) {
        if (!state.identity.signedIn) bannerModel?.cancel() else bannerModel?.invalidate(state.route, state.identity.generation)
    }
    val coverModel = runtime.profileBanners?.let { repository -> bannerCropper?.let { cropper ->
        viewModel(key = "profile-cover") { ProfileCoverViewModel(repository, runtime.account, runtime.legal, runtime.identity, cropper) }
    } }
    val coverState = coverModel?.state?.collectAsStateWithLifecycle()?.value
    val coverOpen = coverState != null && state.identity.signedIn && state.route.destination == Destination.PROFILE &&
        coverState.generation == state.identity.generation
    LaunchedEffect(coverOpen, coverState?.generation) {
        if (coverState != null && !coverOpen) coverModel?.clear()
    }
    var photoOpen by rememberSaveable { mutableStateOf(false) }
    var photoOwner by rememberSaveable { mutableLongStateOf(state.identity.generation) }
    val photoModel = runtime.profilePhotos?.let { repository -> profilePhotoCropper?.let { cropper ->
        viewModel(key = "profile-photo") { ProfilePhotoViewModel(repository, runtime.account, runtime.legal, runtime.identity, cropper) }
    } }
    LaunchedEffect(state.identity.generation, state.identity.signedIn, state.route.destination) {
        if (!state.identity.signedIn || state.identity.generation != photoOwner || state.route.destination != Destination.PROFILE_EDIT) photoOpen = false
    }
    val restoring = !state.identityRestored || state.intro == null
    val waiting = restoring && state.startupFailure == null
    LaunchedEffect(waiting) { startupSurface?.invoke(waiting) }
    if (restoring) {
        if (startupSurface == null) {
            TravelerStartupSplash(state.startupFailure, model::retryStartup)
        } else {
            // Android keeps its original launch window until the first usable screen.
            // Retrying after a storage error must work even after that window is gone.
            Surface(Modifier.fillMaxSize().testTag("startup-restoring")) {
                Box(Modifier.safeDrawingPadding().padding(20.dp), contentAlignment = Alignment.Center) {
                    val failure = state.startupFailure
                    if (failure != null) ErrorPanel(failure, model::retryStartup)
                    else LoadingLayout { phase ->
                        LoadingBlock(Modifier.align(Alignment.CenterHorizontally).size(168.dp, 48.dp), phase)
                    }
                }
            }
        }
        return
    }
    if (state.showIntro) {
        backHandler(state.introSaving || (state.intro?.step ?: 0) > 0, model::previousIntro)
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { TravelerIntroScreen(state, model) }
        return
    }
    if (!state.identity.signedIn && !state.route.destination.isAuthenticationScreen()) {
        LaunchedEffect(state.route) { model.open(TravelerRoute(Destination.LOGIN)) }
        return
    }
    var pickerBusy by remember { mutableStateOf(false) }
    fun selection(crop: TripBannerCropViewModel?): TravelerImageSelection? = photoPicker?.let { picker -> { selected ->
        if (!pickerBusy && !state.busy) platformScope.launch {
            val requestedRoute = model.state.value.route
            val epoch = runtime.identity.generation
            pickerBusy = true
            try {
                val image = picker()
                currentCoroutineContext().ensureActive()
                if (image != null && model.state.value.route == requestedRoute && runtime.identity.generation == epoch) {
                    val deliver: (TravelerImage) -> Unit = { result ->
                        if (model.state.value.route == requestedRoute && runtime.identity.generation == epoch && model.state.value.identity.signedIn) selected(result)
                    }
                    if (crop == null) deliver(image) else crop.open(image, requestedRoute, epoch,
                        model.state.value.trip.value?.name ?: model.state.value.itinerary.value?.itinerary?.title.orEmpty(), deliver)
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                if (model.state.value.route == requestedRoute && runtime.identity.generation == epoch) model.imageUnavailable()
            }
            finally { pickerBusy = false }
        }
    } }
    val selectPhoto = selection(null)
    val selectTripPhoto = selection(bannerModel)
    LaunchedEffect(state.stack) { savedStack = model.savedStack() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val friendSource = if (model.friends != null) state.friendSource() else null
    val friendUi = model.friends?.state?.collectAsStateWithLifecycle()?.value
    val currentSource by rememberUpdatedState(friendSource)
    LaunchedEffect(friendSource) {
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) model.friends?.bind(friendSource)
    }
    val latestMapLocation by rememberUpdatedState(automaticMapLocation)
    val latestMapLocationStatus by rememberUpdatedState(mapLocationStatus)
    DisposableEffect(lifecycle, model) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) model.pausePublicProfile()
            if (event == Lifecycle.Event.ON_STOP) model.background()
            if (event == Lifecycle.Event.ON_RESUME) {
                model.locateDeviceArea(latestMapLocation, latestMapLocationStatus)
                if (!model.resumePublicProfile()) model.friends?.bind(currentSource, refresh = true)
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    var communityOptions by remember(state.identity.generation, state.route.destination) { mutableStateOf(false) }
    var homeRecovery by remember(state.identity.generation, state.route) { mutableStateOf(false) }
    var registrationReview by remember(state.identity.generation, state.route, state.identity.googleOnboardingRequired) {
        mutableStateOf(false)
    }
    val partialAvailable = state.partialHomeAvailable()
    var partialDismissed by remember(partialAvailable, state.identity.generation) { mutableStateOf(false) }
    val showPartial = partialAvailable && !partialDismissed && !homeRecovery
    var privacyReview by remember(state.route, state.identity.generation, state.distribution.value?.updatedAt,
        state.pendingPublication.value, state.publicationConflict) { mutableStateOf(false) }
    val closeCommunityPage: () -> Unit = {
        if (state.route.communityPage == CommunityPage.FILTER_RESULTS) communityOptions = true
        else model.closeCommunityList()
    }
    var requestedReview by remember(state.route, state.identity.generation) { mutableStateOf<DecisionReview?>(null) }
    val review = requestedReview?.takeIf { it.allowed(state) }
    LaunchedEffect(requestedReview, review) {
        if (review == null) requestedReview = null
    }
    val closeReview: () -> Unit = {
        requestedReview = null
        if (state.route.isQuestGroupManagement) model.back()
    }
    backHandler(registrationReview || homeRecovery || showPartial || privacyReview || review != null || communityOptions || state.canGoBack || state.busy || state.marketDraft != null || state.discoveryLocationPickerOpen || state.discoveryDatesOpen ||
        state.tripCalendar != null || state.tripCreationPanel != null || searchAreaOpen) {
        if (googleBusy) return@backHandler
        if (homeRecovery) homeRecovery = false
        else if (showPartial) partialDismissed = true
        else if (state.registrationUsernameConflict) model.editRejectedRegistration()
        else if (registrationReview && state.registrationDocument == null && !state.busy) registrationReview = false
        else if (privacyReview) privacyReview = false
        else if (state.publicationConflict) model.returnToLinkedItinerary()
        else if (review != null) closeReview()
        else if (model.state.value.route.destination == Destination.SEARCH && homeSearch.state.value.areaPickerOpen)
            homeSearch.closeArea()
        else if (communityOptions && !state.discoveryLocationPickerOpen) communityOptions = false
        else if (state.route.communityPage != CommunityPage.FEED) closeCommunityPage()
        else if (homeSearchActive && homeSearchState.showResults) homeSearch.backFromResults()
        else model.back()
    }
    val route = state.route
    // Reuse the exact pending versions served on sign-in/resume. Leave the current draft mounted.
    val foregroundLegal = viewModel(key = "foreground-legal") {
        LegalReviewViewModel(runtime.legal, runtime.legalDocuments, runtime.identity, runtime.newOperationKey)
    }
    val legalState by foregroundLegal.state.collectAsStateWithLifecycle()
    val checkLegal = state.identity.signedIn && !state.identity.accountRecoveryRequired &&
        route.destination != Destination.LEGAL && !route.destination.isAuthenticationScreen()
    if (checkLegal) key(state.identity.generation, language) {
        androidx.lifecycle.compose.LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { foregroundLegal.onForeground(language) }
        DisposableEffect(foregroundLegal) { onDispose { foregroundLegal.close() } }
    }
    val reviewing = checkLegal && legalState.documents.isNotEmpty() && !state.busy && !erasureOpen &&
        !photoOpen && !coverOpen && bannerState?.image == null && !pickerBusy && !state.unknownOutcome
    if (reviewing) {
        val focus = androidx.compose.ui.platform.LocalFocusManager.current
        LaunchedEffect(Unit) { focus.clearFocus(force = true) }
    }
    LaunchedEffect(incomingLink, reviewing, state.identityRestored, state.identity.signedIn, state.busy, route,
        photoOpen, coverOpen, bannerState?.image != null, erasureOpen, state.identity.accountRecoveryRequired, state.unknownOutcome,
        state.tripMutationRecovery.required, state.itineraryMutationRecovery.required, state.questGroupMutationRecovery.required) {
        if (reviewing) return@LaunchedEffect
        val request = incomingLink ?: return@LaunchedEffect
        if (state.identityRestored && state.identity.signedIn && !state.busy &&
            !route.destination.isAuthenticationScreen() && route.destination != Destination.LEGAL &&
            !photoOpen && !coverOpen && bannerState?.image == null && !erasureOpen && !state.identity.accountRecoveryRequired &&
            !state.unknownOutcome && !state.tripMutationRecovery.required && !state.itineraryMutationRecovery.required &&
            !state.questGroupMutationRecovery.required && model.openPublicLink(request.link)) onLinkConsumed(request.requestId)
    }
    val pushDevice = deviceNotifications?.state?.collectAsStateWithLifecycle()?.value
    LaunchedEffect(deviceNotifications, state.identity.generation, state.identity.signedIn) {
        if (state.identity.signedIn) deviceNotifications?.inboxChanges?.collect { model.notificationPushReceived() }
    }
    LaunchedEffect(reviewing, pushTap?.requestId, pushDevice?.bindingId, pushDevice?.status, state.identityRestored,
        state.identity.signedIn, state.identity.generation, state.identity.busy, state.busy, route,
        photoOpen, coverOpen, bannerState?.image != null, erasureOpen, state.identity.accountRecoveryRequired, state.unknownOutcome,
        state.tripMutationRecovery.required, state.itineraryMutationRecovery.required, state.questGroupMutationRecovery.required) {
        if (reviewing) return@LaunchedEffect
        val tap = pushTap ?: return@LaunchedEffect
        if (pushDevice?.bindingId != null && pushDevice.bindingId != tap.bindingId) {
            onPushConsumed(tap.requestId); return@LaunchedEffect
        }
        if (state.identityRestored && state.identity.signedIn && !state.identity.busy && !state.busy &&
            !route.destination.isAuthenticationScreen() && route.destination != Destination.LEGAL &&
            !photoOpen && !coverOpen && bannerState?.image == null && !erasureOpen && !state.identity.accountRecoveryRequired &&
            !state.unknownOutcome && !state.tripMutationRecovery.required && !state.itineraryMutationRecovery.required &&
            !state.questGroupMutationRecovery.required && pushDevice?.bindingId == tap.bindingId &&
            pushDevice.status == com.floopel.feature.traveler.domain.repository.DeviceNotificationStatus.ENABLED) {
            model.openNotification(tap.notificationId)
            onPushConsumed(tap.requestId)
        }
    }
    LaunchedEffect(route.destination, state.identity.generation, state.identity.signedIn) {
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) model.locateDeviceArea(automaticMapLocation, mapLocationStatus)
    }
    LaunchedEffect(state.identity.accountRecoveryRequired) {
        if (state.identity.accountRecoveryRequired) erasureOpen = true
    }
    if (erasure != null && (erasureOpen || state.identity.accountRecoveryRequired) && route.destination != Destination.FORGOT) {
        val closeErasure: () -> Unit = {
            erasure.close()
            erasureOpen = false
            if (state.identity.accountRecoveryRequired) model.logout()
        }
        Surface(color = MaterialTheme.colorScheme.surface) {
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
                AccountErasureScreen(erasure, state.identity.signedIn, state.identity.accountRecoveryRequired,
                    close = closeErasure, forgot = {
                        erasure.close(); erasureOpen = false; model.open(TravelerRoute(Destination.FORGOT))
                    }, backHandler = backHandler, trips = {
                        if (state.identity.signedIn && !state.identity.accountRecoveryRequired) {
                            closeErasure()
                            model.open(TravelerRoute(Destination.TRIPS))
                        }
                    })
            }
        }
        return
    }
    if (searchAreaOpen) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
                HomeSearchAreaPicker(homeSearchState, homeSearch::areaQuery, homeSearch::selectArea, homeSearch::closeArea, homeSearch::retryAreas)
            }
        }
        return
    }
    if (state.discoveryLocationPickerOpen) DiscoveryLocationPicker(state, model)
    else if (state.discoveryDatesOpen) DiscoveryDateFilter(state, model)
    val areaList = state.stack.lastOrNull { it.mapArea }?.let { area ->
        key(state.identity.generation, area) { androidx.compose.foundation.lazy.rememberLazyListState() }
    }
    val agenda = if (!route.mapArea && route.destination == Destination.OPEN_TRIPS) key(state.identity.generation, state.discoveryKey, state.discoveryFilter, state.query) {
        androidx.compose.foundation.lazy.rememberLazyListState()
    } else null
    val draft = state.marketDraft
    if (route.destination == Destination.OPEN_TRIPS && draft != null) {
        MarketFilterScreen(draft, model)
        return
    }
    val locationScreen = route.destination == Destination.COUNTRIES ||
        route.destination in setOf(Destination.CATALOG, Destination.DETAIL) && route.extra == "LOCATION"
    val locationTitle = state.detail.value?.takeIf {
        route.destination == Destination.DETAIL && route.extra == CatalogKind.LOCATION.name &&
            it.id == route.id && it.kind == CatalogKind.LOCATION
    }?.title
    val collectionTitle = state.detail.value?.takeIf { route.destination == Destination.DETAIL && route.extra == CatalogKind.COLLECTION.name && route.id == it.id }?.title
    val tripAction = state.tripAction
    val articleDetail = route.destination == Destination.DETAIL && route.extra == CatalogKind.STORY.name
    val spotDetail = route.destination == Destination.DETAIL && route.extra == CatalogKind.SPOT.name
    val openTripHero = state.organizerOverview?.capabilities?.visibility == TripVisibility.PRIVATE ||
        (route.destination == Destination.APPLY && route.extra != "form" &&
            state.openTrip.value?.id == route.id && state.applicationStatusTrip == null)
    val collectionFailure = state.detail.failure.takeIf {
        route.destination == Destination.DETAIL && route.extra == CatalogKind.COLLECTION.name && state.detail.value == null
    }
    val targetReady = when (route.destination) {
        Destination.FRIENDS, Destination.PUBLIC_PLAN, Destination.PUBLIC_PROFILE -> state.friendTargetReady(friendUi)
        Destination.QUEST, Destination.APPLY -> state.invitedReaderReady || state.friendTargetReady(friendUi)
        Destination.TRIP -> state.trip.value?.id == route.id && !state.trip.loading && state.trip.failure == null
        Destination.APPLICATION -> state.application.value?.id == route.id && !state.application.loading && state.application.failure == null
        Destination.NOTICE -> state.notice.value?.id == route.id && !state.notice.loading && state.notice.failure == null
        Destination.QUEST_GROUP -> state.group.value?.id == route.id && !state.group.loading && state.group.failure == null
        Destination.QUEST_GROUP_INVITATION -> state.groupInvitation.value?.id == route.id && !state.groupInvitation.loading && state.groupInvitation.failure == null
        Destination.OWNER_MODERATION -> state.ownerModerationVisible
        else -> false
    }
    LaunchedEffect(route, targetReady) { if (targetReady) { withFrameNanos { }; model.targetVisible(route) } }
    Box(Modifier.fillMaxSize()) {
    Box(Modifier.fillMaxSize().then(if (reviewing) Modifier.clearAndSetSemantics {} else Modifier)) {
    val discussion = state.spotContent.comments.run { scope?.takeIf { open && it.route == route } }
    // Keep the original screen mounted for drafts and scroll position. A short write
    // must not flash a new toolbar or hide the current content for a single frame.
    // Discussion owns its progress indicator so its sheet and draft stay mounted.
    val action = when {
        discussion != null -> null
        !state.busy -> state.questActivityWrite()
        route.destination == Destination.LOGIN && state.passwordLogin == PasswordLoginPhase.SUBMITTING -> ForegroundWrite.LOGIN
        else -> state.foregroundWrite
    }
    val loadingDay = state.reloadingVisitDay?.takeIf {
        route.destination == Destination.ITINERARY && state.itinerary.loading && state.itinerary.value?.itinerary?.id == route.id &&
            action == null && discussion == null && !state.busy
    }
    var showProgress by remember(action, loadingDay, route, state.identity.generation) { mutableStateOf(false) }
    LaunchedEffect(action, loadingDay, route, state.identity.generation) {
        if (action != null || loadingDay != null) {
            kotlinx.coroutines.delay(220)
            showProgress = true
        }
    }
    Surface(if (discussion != null || showProgress) Modifier.clearAndSetSemantics {} else Modifier, color = MaterialTheme.colorScheme.surface) {
        val insets = if (openTripHero) WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
            else WindowInsets.safeDrawing
        Column(Modifier.fillMaxSize().windowInsetsPadding(insets).imePadding()) {
            if (route.destination == Destination.PUBLIC_PLAN && state.writeFailure?.rejectedCopy == true &&
                state.writeFailureJournal == MutationJournal.ITINERARY && !state.itineraryMutationRecovery.required &&
                !state.unknownOutcome && !state.busy) {
                JournalToolbar(s(Res.string.copy_denied_title), model::back)
                StatusSummary(s(Res.string.copy_unavailable), s(Res.string.copy_not_created)) {
                    FloopelButton(s(Res.string.collection_back_community), { model.tab(Destination.COMMUNITY) },
                        Modifier.fillMaxWidth().testTag("copy-return-community"), inset = false)
                }
                return@Column
            }
            if (spotDetail && state.spotSaveReview?.id == route.id && state.detail.value?.id == route.id) {
                SpotSaveReviewScreen(state, model)
                return@Column
            }
            if (review != null) {
                DecisionReviewScreen(review, state, closeReview) {
                    val current = model.state.value
                    if (requestedReview == review && current.route == route &&
                        current.identity.generation == state.identity.generation && review.allowed(current)) {
                        requestedReview = null
                        when (review) {
                            is DecisionReview.TripInvite -> model.manageTripInvitation(review)
                            is DecisionReview.RemoveMember -> model.removeMember(review)
                            is DecisionReview.GroupInvite -> model.revokeGroupInvitation(review)
                            is DecisionReview.Application -> model.decision(review.decision)
                            is DecisionReview.Transfer -> model.transferGroup(review.profileId)
                            DecisionReview.SignOut -> model.logout()
                            DecisionReview.Disband -> model.leaveGroup(true)
                            DecisionReview.Leave -> model.leaveGroup(false)
                        }
                    }
                }
                return@Column
            }
            val loginForm = route.destination == Destination.LOGIN && state.sessionExpiry == null &&
                !state.passwordChanged && !state.loginRejected
            if (state.isPersonalCelebration()) {
                QuestCelebrationToolbar(back = if (state.stack.size > 1) model::back else null,
                    enabled = !state.busy && !googleBusy)
            } else if (!loginForm && state.tripCalendar != TripCalendarField.TRAVEL && !route.mapArea && !spotDetail && !articleDetail && !openTripHero && route.destination != Destination.PUBLIC_PLAN &&
                !(route.destination == Destination.DETAIL && route.extra == CatalogKind.ITINERARY.name) && (route.destination !in setOf(Destination.EXPLORER, Destination.HOME, Destination.COMMUNITY, Destination.OPEN_TRIPS,
                Destination.FRIENDS, Destination.NOTIFICATIONS, Destination.NOTIFICATION_DEVICE, Destination.NOTIFICATION_OPEN, Destination.NOTIFICATION_DETAIL,
                Destination.QUESTS, Destination.QUEST_FILTER, Destination.QUEST,
                Destination.ITINERARY, Destination.STOP_FORM, Destination.ADD_SPOT, Destination.INVITATIONS, Destination.PUBLIC_PROFILE, Destination.PROFILE, Destination.LEGAL, Destination.PASSPORT, Destination.PROFILE_SETTINGS, Destination.PROFILE_EDIT,
                Destination.PROFILE_INTERESTS, Destination.PROFILE_SECURITY, Destination.PROFILE_EMERGENCY, Destination.PROFILE_PREFERENCES) ||
                route.destination == Destination.OPEN_TRIPS && route.id.isNotBlank()))
            FloopelTopBar((if (homeSearchActive && homeSearchState.groupedResults) homeSearchState.searchPageTitle() else null) ?: locationTitle ?: collectionTitle ?: state.activityToolbarLabel() ?:
                state.decisionOrganizerName?.let { s(Res.string.application_organizer_decision, it) } ?:
                state.group.value?.takeIf { route.destination == Destination.QUEST_GROUP && route.extra == QuestAfterTransfer &&
                    it.id == route.id && it.available && !state.group.loading && state.group.failure == null }?.questTitle
                    ?.takeIf(String::isNotBlank) ?: s(when {
                    state.submittedAppeal != null -> Res.string.appeal_title
                    state.passwordChanged -> Res.string.password_change_success_title
                    route.destination == Destination.LOGIN && state.sessionExpiry != null -> Res.string.session_expired_title
                    state.verificationResendFailed -> if (state.unknownOutcome) Res.string.verify_resend_pending else Res.string.verify_resend_failed
                    route.destination == Destination.VERIFY && state.verificationStep == VerificationStep.INVALID -> Res.string.verify_invalid
                    route.destination == Destination.VERIFY && state.verificationStep == VerificationStep.EXPIRED -> Res.string.verify_expired
                    route.destination == Destination.NOTICE && state.notice.value?.outcome == TripNoticeOutcome.MEMBER_REMOVED ->
                        Res.string.notice_membership
                    state.closedReceivedInvitation != null -> Res.string.group_invitation_status_title
                    route.groupChange != null || state.justDeclinedInvitation -> Res.string.group_change_title
                    route.destination == Destination.QUEST_GROUP && route.extra == QuestGroupRosterMode &&
                        state.managesCurrentQuestGroup && state.group.value?.memberCount == 1 -> Res.string.journal_roster
                    route.extra == QuestInvitationSent && state.isSentGroupInvitation && state.groupInvitation.value?.status == "pending" ->
                        Res.string.group_invitation_outgoing
                    route.destination == Destination.QUEST_GROUP_INVITATION && state.isSentGroupInvitation -> Res.string.quest_group_sent_invitations
                    route.destination == Destination.OWNER_MODERATION && state.appealDraft != null -> Res.string.appeal_title
                    route.isVersionHistory -> if (route.publicationReference == null) Res.string.version_history else Res.string.version_preview
                    state.hiddenPublication -> Res.string.moderation_hidden
                    state.publicationConflict -> Res.string.publication_change_revision
                    privacyReview && state.previousPublicationSlug != null -> Res.string.publication_draft_changed
                    privacyReview && (state.itinerary.value?.itinerary?.days ?: 0) > 1 -> Res.string.publication_multi_preview
                    privacyReview -> Res.string.publication_privacy_check
                    state.managingPublication -> Res.string.manage_publication
                    route.destination == Destination.PUBLICATION -> Res.string.journal_preview_publication
                    route.destination == Destination.SHARE_LINK -> state.shareLinkTitle()
                    state.showTripDirectory -> Res.string.account_profile_journeys
                    state.tripDirectory == TripDirectory.PUBLIC -> Res.string.trip_owned_open
                    state.tripDirectory == TripDirectory.PRIVATE -> Res.string.trip_owned_private
                    state.tripDirectory == TripDirectory.MEMBER -> Res.string.trip_member_list
                    state.leftInvitedTrip != null -> Res.string.sent_invite_ended
                    tripAction?.phase == TripActionPhase.SUCCESS && tripAction.kind != TripActionKind.EDIT -> Res.string.trip_yours
                    state.confirmingOpenCancellation -> Res.string.trip_cancel
                    tripAction?.phase == TripActionPhase.CONFIRM && tripAction.kind == TripActionKind.LEAVE -> Res.string.trip_leave
                    tripAction?.phase == TripActionPhase.CONFIRM && tripAction.kind != TripActionKind.EDIT -> Res.string.journal_trip_confirmation
                    route.destination == Destination.TRIP && route.extra == "manage" && state.tripAction == null -> Res.string.journal_manage_trip
                    state.showOpenTripReceipt -> Res.string.open_trip
                    tripAction == null && state.tripLanding != null -> requireNotNull(state.tripLanding).toolbar
                    state.ownOpenTrip != null && tripAction == null -> Res.string.trip_owned_open
                    state.applicationSummary != null -> requireNotNull(state.applicationSummary).titleResource()
                    state.applicationParticipant != null -> Res.string.journal_active_member
                    state.applicationStatusTrip?.applyUnavailableReason == "registration_not_open" &&
                        state.applicationStatusTrip?.canApply == false -> Res.string.application_not_open
                    state.applicationStatusTrip?.canApply == false -> Res.string.application_restricted
                    state.applicationStatusTrip != null -> Res.string.application_status_heading
                    state.pendingOwnApplication || state.pastApplication != null && state.showApplicationReceipt -> Res.string.applications_yours
                    state.pastApplication?.status == com.floopel.feature.traveler.domain.model.TripApplicationStatus.WITHDRAWN -> Res.string.review_withdrawn
                    state.pastApplication != null -> Res.string.application_declined
                    state.organizerReviewTrip?.capabilities?.remainingParticipants != null -> Res.string.journal_applicant
                    route.destination == Destination.APPLICATION && state.application.value?.viewer == com.floopel.feature.traveler.domain.model.TripApplicationViewer.ORGANIZER -> Res.string.journal_applicants
                    route.destination == Destination.APPLY && state.applicationEditor.review != null && !state.busy -> Res.string.application_review
                    state.noTransferTarget -> Res.string.trip_transfer_organizer
                    state.choosingTransferTarget -> Res.string.journal_active_member
                    route.destination == Destination.MEMBERS -> when (state.trip.value?.capabilities?.visibility) {
                        com.floopel.feature.traveler.domain.model.TripVisibility.PUBLIC -> Res.string.journal_members
                        com.floopel.feature.traveler.domain.model.TripVisibility.PRIVATE -> Res.string.journal_private_members
                        else -> Res.string.journal_members_invites
                    }
                    route.destination == Destination.SEARCH && homeSearchState.rateLimited -> Res.string.search_retry_later
                    route.destination == Destination.SEARCH -> if (homeSearchState.showResults && !homeSearchState.offline) Res.string.journal_results else Res.string.journal_search
                    route.destination == Destination.CATALOG && route.extra == CatalogKind.SPOT.name -> Res.string.journal_spots
                    route.destination == Destination.CATALOG && route.extra == CatalogKind.COLLECTION.name -> Res.string.journal_collections_title
                    state.regionPickerOpen -> Res.string.directory_region_title
                    route.destination == Destination.CATALOG && route.extra == CatalogKind.LOCATION.name && state.query.isBlank() -> Res.string.journal_locations
                    tripAction?.registrationOnly == true && tripAction.phase == TripActionPhase.SUCCESS -> Res.string.journal_period_saved
                    tripAction?.registrationOnly == true -> Res.string.journal_trip_confirmation
                    state.tripAction != null -> Res.string.trip
                    state.expiredParticipation() -> Res.string.quest_expired_heading
                    state.pausedParticipation() != null -> Res.string.home_paused_title
                    state.completedQuest()?.let { state.rewardRevoked(it) } == true -> Res.string.quest_revoked_heading
                    state.completedQuest()?.let { state.rewardNeedsSync(it) } == true -> Res.string.quest_sync_heading
                    state.completedQuest() != null -> Res.string.quest_complete_title
                    route.destination == Destination.QUEST_ACTIVITY && state.identity.question?.kind == com.floopel.feature.traveler.domain.model.QuestActivityKind.GPS &&
                        state.identity.question?.id == route.id -> when {
                            state.identity.gpsSubmissionPending -> Res.string.gps_wait_title
                            state.identity.gpsOutcome == "verified" -> Res.string.gps_visit
                            state.identity.gpsOutcome == "expired" -> Res.string.gps_timeout
                            state.identity.gpsOutcome != null -> Res.string.gps_invalid
                            state.identity.gpsCollecting || state.identity.gpsReady -> Res.string.gps_evidence
                            state.identity.locationUnavailable && state.identity.failure?.code != "LOCATION_DENIED" -> Res.string.gps_unavailable
                            else -> Res.string.gps_verify
                        }
                    state.editingRegistration && state.tripCalendar == null && tripAction == null -> Res.string.journal_before_open
                    state.privateSchedule -> Res.string.trip_schedule_banner
                    route.destination == Destination.TRIP_FORM && route.extra == "edit" -> Res.string.trip_edit
                    state.registrationUsernameConflict -> Res.string.registration_fix_title
                    route.destination == Destination.REGISTER && registrationReview -> Res.string.registration_review_title
                    route.destination == Destination.REGISTER && state.identity.googleOnboardingRequired && route.extra != "email" -> Res.string.account_complete_profile
                    state.tripCalendar != null -> Res.string.trip_select_date
                    state.tripCreationPanel == TripCreationPanel.SOURCE -> Res.string.trip_source_title
                    state.tripCreationPanel == TripCreationPanel.BUILD_ROUTE -> Res.string.trip_build_route
                    state.tripCreationPanel == TripCreationPanel.DAYS -> Res.string.travel_day_schedule
                    state.tripCreationPanel == TripCreationPanel.TYPE -> Res.string.trip_kind_title
                    state.tripCreationPanel == TripCreationPanel.REGISTRATION -> Res.string.trip_window_title
                    state.tripCreationPanel == TripCreationPanel.INVALID_PERIOD -> Res.string.trip_review_dates
                    state.tripCreationPanel == TripCreationPanel.REVIEW && state.writeFailure?.tripDescriptionChanged == true ->
                        Res.string.trip_source_changed
                    state.tripCreationPanel == TripCreationPanel.REVIEW -> Res.string.travel_public_review_title
                    state.tripCreationPanel == TripCreationPanel.CONFIRM_PRIVATE -> Res.string.trip
                    state.tripCreationPanel == TripCreationPanel.PUBLIC_PROFILE -> Res.string.public_profile
                    route.destination == Destination.TRIP_FORM -> {
                        val recovery = state.tripRecovery.value
                        val visibility = recovery?.draft?.visibility ?: recovery?.trip?.capabilities?.visibility
                        val isPublic = visibility?.let { it == com.floopel.feature.traveler.domain.model.TripVisibility.PUBLIC }
                            ?: model.tripPlanner.editor(route.operationKey).isPublic
                        if (isPublic) Res.string.travel_public else Res.string.travel_private
                    }
                    route.destination == Destination.READER_REPORT -> if (state.itineraryReport.result.value != null)
                        Res.string.report_received else Res.string.plan_report_title
                    route.destination == Destination.QUEST_GROUP_RECOVERY && state.questGroupMutationRecovery.review.loading -> Res.string.quest_group_recovery_checking
                    route.destination == Destination.QUEST_GROUPS && state.hasEmptyGroupList && route.id.isNotBlank() ->
                        Res.string.quest_group_create
                    collectionFailure != null -> if (collectionFailure.status in setOf(403, 404)) Res.string.collection_unavailable_header else Res.string.collection_error_header
                    route.destination == Destination.QUEST_GROUP && state.group.value?.let { it.id == route.id && !it.available } == true ->
                        Res.string.review_group_unavailable
                    route.destination == Destination.FORGOT && state.saved -> Res.string.recovery_complete_title
                    state.noApplicants -> Res.string.trip_applicants
                    locationScreen && route.destination == Destination.CATALOG && state.query.isNotBlank() -> Res.string.location_search_title
                    else -> route.title()
                }), Modifier.testTag("traveler-top-bar"),
                titleStyle = if (route.destination == Destination.VERIFY) FloopelCatalogTypography.toolbar.copy(
                    letterSpacing = (-0.255).sp, textMotion = TextMotion.Animated
                ) else FloopelCatalogTypography.toolbar,
                minimumHeight = 64.dp,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                spacing = 12.dp,
                navigationIcon = if (privacyReview || route.groupChange != null || state.stack.size > 1 || state.sessionExpiry != null || state.passwordChanged || state.loginRejected || state.applicationStatusTrip != null) { {
                    JournalBackButton({
                        if (state.registrationUsernameConflict) model.editRejectedRegistration()
                        else if (registrationReview && state.registrationDocument == null) registrationReview = false
                        else if (privacyReview) privacyReview = false
                        else if (state.publicationConflict) model.returnToLinkedItinerary()
                        else if (homeSearchActive && homeSearchState.showResults) homeSearch.backFromResults() else model.back()
                    }, enabled = !state.busy && !googleBusy,
                        showSurface = privacyReview || (homeSearchActive && homeSearchState.groupedResults) || state.showToolbarBackSurface(homeSearchState.showResults),
                        neutral = route.destination == Destination.QUEST_PROGRESS || state.activeMemberGroup != null ||
                            (route.destination == Destination.QUEST_GROUPS && route.id.isBlank() && state.hasEmptyGroupList))
                } } else null) {
                // The approval and route summaries lead to the full Trip, which owns reporting.
                if (route.destination == Destination.TRIP && state.tripAction == null && state.tripLanding == null) {
                    TripReportAction(state, model, language, photoWindowStyle)
                }
            }
            val coveredFailure = when (state.writeFailureJournal) {
                MutationJournal.TRIP -> state.tripMutationRecovery.required || state.applicationNeedsReload
                MutationJournal.ITINERARY -> state.itineraryMutationRecovery.required
                MutationJournal.QUEST_GROUP -> state.questGroupMutationRecovery.required
                null -> false
            }
            val editingDayTitle = route.destination == Destination.ITINERARY && state.dayTitleDraft != null
            val pageWriteFailure = if (!coveredFailure && !editingDayTitle && !state.registrationUsernameConflict &&
                !state.verificationResendFailed && !state.publicationConflict && state.tripCreationPanel != TripCreationPanel.PUBLIC_PROFILE &&
                !(route.destination in setOf(Destination.PROFILE_EDIT, Destination.PROFILE_INTERESTS, Destination.PROFILE_EMERGENCY, Destination.PROFILE_PREFERENCES) &&
                state.writeFailure?.let { it.status == 0 || it.status >= 500 || state.unknownOutcome } == true)) {
                state.writeFailure?.takeUnless { state.tripCreationPanel == TripCreationPanel.REVIEW && (it.tripDescriptionChanged || scheduleChangedIssue in it.fields) }
            } else null
            if (state.tripMutationRecovery.required) TripMutationRecoveryPanel(state, model)
            if (state.itineraryMutationRecovery.required) ItineraryMutationRecoveryPanel(state, model)
            if (state.questGroupMutationRecovery.required && route.destination in setOf(Destination.QUEST_GROUPS, Destination.QUEST_GROUP, Destination.QUEST_GROUP_INVITATIONS, Destination.QUEST_GROUP_INVITATION))
                FloopelButton(s(Res.string.quest_group_recovery_review), model::showQuestGroupRecovery,
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp).testTag("quest-group-recovery-open"), secondary = true, enabled = !state.busy)
            if (!state.tripMutationRecovery.required && !state.itineraryMutationRecovery.required && !state.questGroupMutationRecovery.required && state.unknownOutcome && !state.verificationResendFailed && !editingDayTitle)
                Box(PageErrorInset) { InfoCard(s(Res.string.unknown_outcome)) }
            val identityFailure = state.identity.failure?.takeIf {
                !(it.status == 409 && it.code == "QUEST_QUOTA_EXHAUSTED" &&
                    (state.rejectedQuestAdmission != null || state.foregroundWrite == ForegroundWrite.START_QUEST)) &&
                !(route.destination == Destination.QUEST_ACTIVITY &&
                    (state.identity.locationUnavailable || state.identity.gpsSubmissionPending) &&
                    state.identity.question?.kind == com.floopel.feature.traveler.domain.model.QuestActivityKind.GPS && it.status == 0) &&
                    it.verificationIssue == null && route.destination != Destination.PASSPORT && !(route.destination == Destination.VERIFY && state.verificationResent) &&
                    !(it.status == 401 && (state.sessionExpiry != null || state.passwordLogin == PasswordLoginPhase.REVIEWED ||
                        state.passwordLogin != PasswordLoginPhase.IDLE && it.code == "UNAUTHORIZED"))
            }
            // One page-level notice at a time. Each source retains its own recovery action.
            val retryGoogle = startGoogleSignIn?.takeIf { route.destination == Destination.LOGIN }
            when {
                pageWriteFailure != null -> ReadErrors(pageWriteFailure, modifier = PageErrorInset,
                    retry = retryGoogle ?: model::refreshAfterWriteFailure)
                state.startupFailure != null -> ReadErrors(state.startupFailure, modifier = PageErrorInset,
                    retry = model::retryStartup)
                identityFailure != null -> {
                    val retry: (() -> Unit)? = when (identityFailure.code) {
                        LogoutLifecyclePolicy.UnconfirmedCode -> model::logout
                        "GOOGLE_CHALLENGE_INVALID" -> retryGoogle ?: model::refresh
                        GoogleLinkRequiredCode -> null
                        else -> retryGoogle?.takeIf { state.identity.googleRestartRequired } ?: model::refresh
                    }
                    ReadErrors(ReadFailure(identityFailure.status, identityFailure.code, state.identity.retryAtMillis),
                        modifier = PageErrorInset, retry = retry)
                }
            }
            val searchResults = route.destination == Destination.SEARCH && homeSearchState.showResults &&
                !homeSearchState.areaPickerOpen && !homeSearchState.results.loading && !homeSearchState.rateLimited
            TravelerContentBox(Modifier.weight(1f).fillMaxWidth().testTag("traveler-viewport")
                .travelerEntrance(route.destination, state.stack.size),
                refreshKey = state.identity.generation to route,
                enabled = state.canRefreshContent() && !homeRecovery && !privacyReview && !state.publicationConflict && route.destination != Destination.EXPLORER &&
                    (route.destination != Destination.SEARCH || searchResults) && review == null && !communityOptions,
                onRefresh = {
                    runtime.withFreshPageReads {
                        if (route.destination == Destination.SEARCH) homeSearch.refreshResults()
                        else model.refreshContent()
                    }
                }) {
                if (route.mapArea && areaList != null)
                    ExplorerResults(state, model, explorerState.location.value, areaList)
                else when (route.destination) {
                    Destination.READER_REPORT -> ItineraryReportScreen(state, model)
                    Destination.HOME -> if (homeRecovery) {
                        HomeRecovery(state, model) { homeRecovery = false }
                    } else homeSavedState.SaveableStateProvider("home") {
                        TravelerHomeContent(state, model, openHomeSearch, if (showPartial) ({ partialDismissed = true }) else null) { section ->
                            if (state.offerHomeRecovery(section)) homeRecovery = true
                            model.loadHomeSection(section)
                        }
                    }
                    Destination.SEARCH -> searchSavedState.SaveableStateProvider(route.id.ifBlank { "search" }) {
                        val fromExplorer = state.stack.getOrNull(state.stack.lastIndex - 1)?.destination == Destination.EXPLORER
                        HomeSearchScreen(homeSearchState, homeSearch::query, homeSearch::submit, homeSearch::type,
                            homeSearch::openArea, homeSearch::clearArea, homeSearch::editSearch,
                            homeSearch::clearFilters, homeSearch::retry,
                            homeSearch::openCategories, homeSearch::closeCategories, homeSearch::category, homeSearch::more,
                            onBrowse = { kind -> model.open(TravelerRoute(Destination.CATALOG, extra = kind.name)) },
                            onQuest = { model.open(TravelerRoute(Destination.QUESTS)) },
                            onMap = { spot ->
                                homeSearch.opened(spot)
                                explorer.selectFromSearch(spot)
                                if (fromExplorer) model.back() else model.tab(Destination.EXPLORER)
                            },
                            directory = DirectoryActions(homeSearch::showAllTravelers, homeSearch::moreTravelers, homeSearch::retryTravelers),
                            onTraveler = { username -> model.open(TravelerRoute(Destination.PUBLIC_PROFILE, username)) }
                        ) { entry ->
                            homeSearch.opened(entry)
                            when (entry) {
                                is QuestSearchItem -> model.open(TravelerRoute(Destination.QUEST, entry.slug))
                                is OpenTripSearchItem -> model.openTrip(entry.id)
                                is com.floopel.feature.traveler.domain.model.CatalogEntry -> {
                                    if (fromExplorer && entry.kind == CatalogKind.LOCATION) {
                                        explorer.selectFromSearch(entry)
                                        model.back()
                                    } else model.openEntry(entry)
                                }
                            }
                        }
                    }
                    Destination.COMMUNITY -> homeSavedState.SaveableStateProvider("community") {
                        CommunityScreen(state, model, communityOptions, closeCommunityPage) { communityOptions = it }
                    }
                    Destination.EXPLORER -> explorerSavedState.SaveableStateProvider("explorer-${state.identity.generation}") {
                        val search = if (runtime.globalCatalogSearch) ({
                            explorer.closeOverlay()
                            openCatalogSearch(HomeSearchType.LOCATION, "explorer")
                        }) else explorer::openSearch
                        ExplorerScreen(explorer, model, language, mapRenderer, mapLocation, automaticMapLocation, mapLocationStatus, backHandler, search,
                            canRefresh = state.canRefreshContent(), refresh = { runtime.withFreshPageReads { explorer.refreshContent() } })
                    }
                    Destination.ADD_SPOT -> Column(Modifier.fillMaxSize()) { CatalogScreen(state, model) }
                    Destination.CATALOG -> if (route.extra == CatalogKind.LOCATION.name) {
                        LocationBrowser(state, model, catalogSearch?.let { search -> { search(HomeSearchType.LOCATION) } })
                    } else if (route.isSpotDirectory) {
                        directorySavedState.SaveableStateProvider("spots-${state.stack.size}") {
                            CatalogScreen(state, model, catalogSearch)
                        }
                    } else CatalogScreen(state, model, catalogSearch)
                    Destination.COUNTRIES -> CountryPicker(state, model)
                    Destination.DETAIL -> when (route.extra) {
                        "LOCATION" -> LocationDetail(state, model) { area ->
                            explorer.selectFromSearch(area)
                            model.tab(Destination.EXPLORER)
                        }
                        "SPOT" -> if (route.markerPreview) ExplorerMarkerSummary(state, model, mapRenderer,
                            explorer.previewSpots(route.id, language))
                        else SpotDetailScreen(state, model, runtime.comments != null, mapRenderer)
                        "COLLECTION" -> CollectionScreen(state, model)
                        "ITINERARY" -> CatalogItineraryScreen(state, model)
                        "STORY" -> ArticleScreen(state, model)
                        else -> CatalogDetail(state, model)
                    }
                    Destination.OPEN_TRIPS -> OpenTripCatalog(state, model, requireNotNull(agenda))
                    Destination.APPLY -> OpenTripDetail(state, model, language, share, publicLinks, photoWindowStyle, backHandler)
                    Destination.FRIENDS -> FriendDirectory(state, model)
                    Destination.PROFILE -> homeSavedState.SaveableStateProvider("profile") {
                        ProfileOverview(state, model, onCover = if (coverModel != null && photoPicker != null) ({
                            state.profile.value?.let { coverModel.open(it, state.identity.generation) }
                        }) else null)
                    }
                    Destination.PROFILE_SETTINGS, Destination.PROFILE_EDIT, Destination.PROFILE_INTERESTS, Destination.PROFILE_SECURITY,
                    Destination.PROFILE_EMERGENCY, Destination.PROFILE_PREFERENCES -> {
                        val account: @Composable () -> Unit = {
                            ProfileAccountScreen(state, model, { requestedReview = DecisionReview.SignOut }, language, selectLanguage, erasure?.let { { erasureOpen = true } },
                                photo = if (photoModel != null && profilePhotoPicker != null) ({
                                    photoOwner = state.identity.generation
                                    photoModel.open(state.profile.value, language)
                                    photoOpen = true
                                }) else null, googleSignIn = googleSignIn)
                        }
                        if (route.destination == Destination.PROFILE_EDIT) editorState.SaveableStateProvider("edit", account)
                        else account()
                    }
                    Destination.LOGIN -> LoginScreen(state, model, startGoogleSignIn, googleBusy)
                    Destination.REGISTER -> RegistrationScreen(state, model, registrationReview) { registrationReview = it }
                    Destination.VERIFY -> VerificationScreen(state, model)
                    Destination.FORGOT -> ForgotScreen(state, model)
                    Destination.LEGAL -> if (route.extra == LegalNoticeOrigin) InboxLegalReader(state, model)
                        else LegalReviewScreen(runtime, language, route.extra == "settings", model::back, model::logout, backHandler)
                    Destination.QUESTS -> questCatalogSavedState.SaveableStateProvider("catalog-${state.stack.size}") {
                        QuestList(state, model)
                    }
                    Destination.QUEST_FILTER -> QuestFilterScreen(state, model)
                    Destination.QUEST -> QuestDetail(state, model, share, publicLinks, language)
                    Destination.QUEST_PROGRESS -> QuestProgress(state, model, reduceMotion)
                    Destination.QUEST_ACTIVITY -> questActivitySavedState.SaveableStateProvider("${state.identity.generation}:${route.extra}:${route.id}") {
                        QuestActivity(state, model, reduceMotion, mapRenderer, mapLocationStatus)
                    }
                    Destination.PASSPORT -> PassportScreen(state, model, share)
                    Destination.ITINERARIES, Destination.PICK_PLAN -> ItineraryList(state, model)
                    Destination.ITINERARY -> ItineraryScreen(state, model, backHandler)
                    Destination.ITINERARY_FORM -> ItineraryForm(state, model, selectPhoto)
                    Destination.STOP_FORM -> Column(Modifier.fillMaxSize()) {
                        val detail = state.itinerary.value
                        // Re-enter the provider only once the stop exists. A loading frame must not consume the restored draft.
                        if (detail?.itinerary?.id == route.id && detail.stops.any { it.id == route.extra }) {
                            visitEditor.SaveableStateProvider("visit") { StopForm(state, model, backHandler) }
                        } else StopForm(state, model, backHandler)
                    }
                    Destination.SHARE -> ShareHub(state, model)
                    Destination.PUBLICATION -> if (route.isVersionHistory) VersionHistoryScreen(state, model)
                    else PublicationScreen(state, model, selectPhoto, privacyReview) { privacyReview = it }
                    Destination.SHARE_LINK -> ShareLinkScreen(state, model, share, copyPrivateLink, backHandler)
                    Destination.TRIP_FORM -> TripForm(state, model, selectTripPhoto, language)
                    Destination.TRIPS -> TripList(state, model)
                    Destination.TRIP -> TripDetail(state, model, selectTripPhoto)
                    Destination.MEMBERS -> Members(state, model) { requestedReview = it }
                    Destination.INVITATIONS -> {
                        // A confirmed decline must return to the refreshed list, never to the
                        // actionable invitation saved just before showing its receipt.
                        if (route.recipientDeclineConfirmed &&
                            state.stack.getOrNull(state.stack.lastIndex - 1)?.destination == Destination.INVITATIONS) {
                            SideEffect { invitationSavedState.removeState("invitations-${state.stack.lastIndex}") }
                        }
                        invitationSavedState.SaveableStateProvider("invitations-${state.stack.size}") {
                            Invitations(state, model, backHandler) { requestedReview = it }
                        }
                    }
                    Destination.APPLICATIONS, Destination.TRIP_APPLICATIONS -> Applications(state, model)
                    Destination.APPLICATION -> ApplicationReader(state, model) { requestedReview = DecisionReview.Application(it) }
                    Destination.NOTICE -> TripNoticeReader(state, model)
                    Destination.NOTIFICATIONS, Destination.NOTIFICATION_DEVICE, Destination.NOTIFICATION_OPEN, Destination.NOTIFICATION_DETAIL -> NotificationScreen(state, model, deviceNotifications)
                    Destination.OWNER_MODERATION -> OwnerModerationScreen(state, model)
                    Destination.PUBLIC_PLAN -> PublicPlanScreen(state, model)
                    Destination.PUBLIC_PROFILE -> profileSavedState.SaveableStateProvider(
                        "profile-${state.identity.generation}-${state.stack.size}-${route.id}",
                    ) { PublicProfileContent(state, model) }
                    Destination.SAVED_SPOTS -> SavedSpotScreen(state, model)
                    Destination.QUEST_GROUPS -> QuestGroupList(state, model)
                    Destination.QUEST_GROUP -> if (route.isQuestGroupManagement)
                        QuestGroupManagementScreen(state, model) { requestedReview = it }
                    else QuestGroupReader(state, model) { requestedReview = it }
                    Destination.QUEST_GROUP_INVITATIONS -> QuestGroupInvitations(state, model)
                    Destination.QUEST_GROUP_INVITATION -> QuestGroupInvitationReader(state, model) { requestedReview = it }
                    Destination.QUEST_GROUP_RECOVERY -> QuestGroupRecoveryScreen(state, model)
                }
                // Busy also protects navigation during reads. Only an executing mutation owns this indicator.
                if (action == null && discussion == null && loadingDay == null && state.tripCreationPanel != TripCreationPanel.PUBLIC_PROFILE &&
                    route.destination !in setOf(Destination.PASSPORT, Destination.QUEST_GROUP_RECOVERY) &&
                    state.busy && state.submittingWrite) {
                    TravelerProgressBar(Modifier.fillMaxWidth().align(Alignment.TopCenter))
                }
            }
            state.feedback?.let { feedback ->
                Surface(modifier = Modifier.testTag("spot-feedback"), color = MaterialTheme.colorScheme.primaryContainer) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(s(Res.string.spot_added, feedback.title, feedback.day), style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FloopelButton(s(Res.string.open_plan), { model.open(TravelerRoute(Destination.ITINERARY, feedback.itineraryId, day = feedback.day)) })
                            TextButton(model::clearFeedback) { Text(s(Res.string.keep_exploring)) }
                        }
                    }
                }
            }
            if (!homeRecovery && state.identity.signedIn && state.stack.size == 1 && !route.destination.isAuthenticationScreen() &&
                (route.destination != Destination.EXPLORER || explorerState.overlay == ExplorerOverlay.NONE)) {
                fun tab(destination: Destination, label: String, asset: String, width: Int) = FloopelNavigationTab(
                    label, width, state.tab == destination, { model.tab(destination) },
                    Modifier.testTag("navigation-${destination.name.lowercase()}"), featured = destination == Destination.EXPLORER,
                ) { modifier, tint ->
                    AsyncImage(Res.getUri("files/journal_nav_$asset.svg"), null, modifier, colorFilter = ColorFilter.tint(tint))
                }
                FloopelBottomNavigation(listOf(
                    tab(Destination.HOME, s(Res.string.home), "home", 58),
                    tab(Destination.COMMUNITY, s(Res.string.community), "community", 82),
                    tab(Destination.EXPLORER, s(Res.string.explorer), "explorer", 74),
                    tab(Destination.OPEN_TRIPS, s(Res.string.open_trip), "open", 74),
                    tab(Destination.PROFILE, s(Res.string.profile), "profile", 64),
                ), Modifier.testTag("traveler-navigation"), enabled = !state.busy)
            }
        }
    }
    if (showProgress && action != null) ActionProgress(action, state)
    else if (showProgress && loadingDay != null) {
        Surface(Modifier.fillMaxSize().testTag("visit-day-loading")) {
            BoxWithConstraints(Modifier.safeDrawingPadding()) {
                EditorLoading(narrow = maxWidth <= 365.dp)
                JournalBackButton(model::back, Modifier.padding(start = 20.dp, top = 14.dp))
            }
        }
    }
    else if (discussion != null) ReaderCommentSheet(state, model, photoWindowStyle)
    if (coverOpen && coverModel != null && coverState != null && photoPicker != null) {
        if (coverState.confirmed != null) LaunchedEffect(coverState.confirmed) {
            model.profileCoverConfirmed(coverState.generation, coverState.confirmed)
            coverModel.clear()
        } else ProfileCoverFlow(coverState, coverModel, language, photoPicker, photoWindowStyle)
    }
    if (photoOpen && photoModel != null && profilePhotoPicker != null && state.identity.signedIn &&
        state.identity.generation == photoOwner && state.route.destination == Destination.PROFILE_EDIT) {
        ProfilePhotoFlow(runtime, photoModel, state.profile.value, language, profilePhotoPicker,
            close = { photoOpen = false }, profile = { photoOpen = false; model.tab(Destination.PROFILE) },
            updated = model::refreshPassportIdentity, logout = model::logout, windowStyle = photoWindowStyle, backHandler = backHandler)
    }
    if (bannerModel != null && bannerState?.image != null && bannerState.owner == state.route &&
        bannerState.generation == state.identity.generation && state.identity.signedIn)
        TripBannerCropScreen(bannerState, bannerModel,
            privateTrip = state.route.destination == Destination.TRIP && !state.trip.loading && state.trip.failure == null &&
                state.trip.value?.takeIf { it.id == state.route.id }?.capabilities?.visibility == TripVisibility.PRIVATE,
            windowStyle = photoWindowStyle)
    }
    if (reviewing) {
        Surface(Modifier.fillMaxSize().testTag("required-document-review")) {
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                LegalReviewScreen(runtime, language, false, {}, model::logout, backHandler, foregroundLegal)
            }
        }
    }
    }
}

/** Applies to the ordinary journal toolbar only. Photo overlays retain their own contrast. */
private fun TravelerState.showToolbarBackSurface(searchResults: Boolean) = when (route.destination) {
    Destination.VERIFY -> verificationStep != VerificationStep.INPUT || verificationRetryAt > 0
    Destination.CATALOG -> route.extra != CatalogKind.LOCATION.name && route.extra != CatalogKind.SPOT.name
    Destination.SEARCH -> searchResults
    Destination.PUBLICATION -> route.isVersionHistory || managingPublication || publicationConflict
    Destination.QUEST_GROUPS -> route.groupChange != null || (route.id.isNotBlank() && hasEmptyGroupList)
    Destination.COUNTRIES, Destination.QUEST_GROUP_INVITATIONS, Destination.QUEST_GROUP_RECOVERY -> false
    Destination.QUEST_GROUP -> group.value?.available == false || route.extra in
        setOf(QuestGroupCreated, QuestGroupInviteDraft, QuestGroupTransferMode, QuestAfterTransfer, QuestGroupRosterMode)
    Destination.QUEST_PROGRESS -> expiredParticipation() || completedQuest() != null || pausedParticipation() != null
    Destination.TRIP -> route.extra != "manage" || tripAction != null || upcomingOwnerManagement
    Destination.MEMBERS -> choosingTransferTarget || tripAction != null || trip.value?.capabilities?.visibility != TripVisibility.PRIVATE
    Destination.SHARE_LINK -> shareLinkTitle() != Res.string.private_link
    Destination.OWNER_MODERATION -> submittedAppeal != null || (appealDraft?.reason?.isNotEmpty() ?: ownerModeration.value.orEmpty().any {
        it.appeal?.status != AppealStatus.SUBMITTED
    })
    else -> true
}

private fun TravelerRoute.title() = when (destination) {
    Destination.HOME -> Res.string.home
    Destination.SEARCH -> Res.string.home_search_title
    Destination.COMMUNITY -> Res.string.community
    Destination.FRIENDS -> Res.string.friend_followers
    Destination.EXPLORER -> Res.string.explorer
    Destination.CATALOG -> when (extra) {
        "LOCATION" -> Res.string.location_all
        "COLLECTION" -> Res.string.collection_detail
        "STORY" -> Res.string.stories
        else -> Res.string.explorer
    }
    Destination.COUNTRIES -> Res.string.location_choose_country
    Destination.OPEN_TRIPS -> Res.string.open_trip
    Destination.PROFILE -> Res.string.profile
    Destination.PROFILE_SETTINGS -> Res.string.profile_settings
    Destination.PROFILE_EDIT -> Res.string.profile_edit
    Destination.PROFILE_INTERESTS -> Res.string.profile_interests
    Destination.PROFILE_SECURITY -> Res.string.profile_security
    Destination.PROFILE_EMERGENCY -> Res.string.profile_emergency
    Destination.PROFILE_PREFERENCES -> Res.string.profile_preferences
    Destination.QUESTS -> Res.string.quests
    Destination.QUEST_FILTER -> Res.string.quest_filter_title
    Destination.QUEST -> Res.string.quest_detail
    Destination.QUEST_PROGRESS -> Res.string.quest_progress
    Destination.QUEST_ACTIVITY -> Res.string.quest_activity
    Destination.PASSPORT -> Res.string.passport
    Destination.ITINERARIES -> Res.string.itinerary_yours
    Destination.PICK_PLAN -> if (choosingSpotDay) Res.string.pick_spot_day else Res.string.spot_add_to_plan
    Destination.ITINERARY -> Res.string.itinerary
    Destination.ITINERARY_FORM -> if (id.isBlank()) Res.string.journal_plan_new else Res.string.edit_info
    Destination.ADD_SPOT -> Res.string.journal_add_place
    Destination.STOP_FORM -> Res.string.journal_edit_place
    Destination.SHARE -> Res.string.share_hub_title
    Destination.PUBLICATION -> Res.string.review_publication
    Destination.SHARE_LINK -> Res.string.private_link
    Destination.TRIP_FORM -> Res.string.create_trip
    Destination.TRIPS -> Res.string.trip_yours
    Destination.TRIP -> Res.string.trip
    Destination.MEMBERS -> Res.string.journal_members_invites
    Destination.INVITATIONS -> Res.string.invitations
    Destination.TRIP_APPLICATIONS -> Res.string.manage_applications
    Destination.APPLICATIONS -> Res.string.applications_yours
    Destination.APPLICATION -> Res.string.trip_application
    Destination.APPLY -> if (extra == "form") Res.string.trip_apply else Res.string.open_trip
    Destination.NOTICE -> Res.string.trip_notice
    Destination.NOTIFICATIONS -> Res.string.notifications
    Destination.NOTIFICATION_DEVICE -> Res.string.notification_device
    Destination.NOTIFICATION_OPEN -> Res.string.notification_opening
    Destination.NOTIFICATION_DETAIL -> Res.string.notification_detail
    Destination.OWNER_MODERATION -> Res.string.journal_reports
    Destination.READER_REPORT -> Res.string.report_title
    Destination.DETAIL -> when (extra) { "SPOT" -> Res.string.spot_detail; "LOCATION" -> Res.string.location_detail;
        "COLLECTION" -> Res.string.collection_detail; "ITINERARY" -> Res.string.itinerary; "STORY" -> Res.string.article_title; else -> Res.string.story_detail }
    Destination.LOGIN -> Res.string.sign_in
    Destination.REGISTER -> Res.string.sign_up
    Destination.VERIFY -> Res.string.verify_email
    Destination.FORGOT -> Res.string.journal_recovery_title
    Destination.LEGAL -> Res.string.legal_title
    Destination.PUBLIC_PLAN -> Res.string.public_itinerary
    Destination.PUBLIC_PROFILE -> Res.string.public_profile
    Destination.SAVED_SPOTS -> Res.string.journal_saved
    Destination.QUEST_GROUPS -> Res.string.quest_groups
    Destination.QUEST_GROUP -> when (extra) {
        QuestGroupInviteDraft -> Res.string.group_invite_member
        QuestGroupTransferMode -> Res.string.group_transfer_heading
        QuestGroupRosterMode -> Res.string.group_progress_heading
        QuestGroupManagementMode -> Res.string.quest_group_manage
        else -> Res.string.quest_groups
    }
    Destination.QUEST_GROUP_INVITATIONS, Destination.QUEST_GROUP_INVITATION -> Res.string.quest_group_invitations
    Destination.QUEST_GROUP_RECOVERY -> Res.string.quest_groups
}
