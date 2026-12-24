package com.floopel.feature.traveler.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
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
import com.floopel.core.designsystem.component.FloopelBottomNavigationItem
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.FloopelCatalogTypography
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.TravelerMapRenderer
import com.floopel.feature.traveler.TravelerMapLocationStatus
import com.floopel.feature.traveler.domain.model.GeoPoint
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
import com.floopel.feature.traveler.presentation.itinerary.*
import com.floopel.feature.traveler.presentation.quest.*
import com.floopel.feature.traveler.presentation.passport.*
import com.floopel.feature.traveler.presentation.search.HomeSearchAreaPicker
import com.floopel.feature.traveler.presentation.search.HomeSearchScreen
import com.floopel.feature.traveler.presentation.search.HomeSearchType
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
    startupSurface: (Boolean) -> Unit,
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
    backHandler: @Composable (Boolean, () -> Unit) -> Unit) {
    remember(runtime) {
        SingletonImageLoader.setSafe { context -> ImageLoader.Builder(context).components { add(SvgDecoder.Factory()) }.build() }
    }
    var savedStack by rememberSaveable { mutableStateOf("") }
    val model = viewModel { TravelerViewModel(runtime, savedStack) }
    val explorer = viewModel(key = "explorer-map") { ExplorerViewModel(runtime.catalog, runtime.trips, runtime.identity) }
    val explorerSavedState = rememberSaveableStateHolder()
    val explorerState by explorer.state.collectAsStateWithLifecycle()
    val homeSearch = viewModel(key = "home-search") { HomeSearchViewModel(runtime.catalog, runtime.identity) }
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
    val questActivitySavedState = key(state.identity.generation) { rememberSaveableStateHolder() }
    val homeSavedState = key(state.identity.generation) { rememberSaveableStateHolder() }
    val searchSavedState = key(state.identity.generation, language) { rememberSaveableStateHolder() }
    fun openCatalogSearch(type: HomeSearchType, source: String = type.name) {
        val requested = TravelerRoute(Destination.SEARCH, id = source, extra = type.name)
        val previous = model.state.value.route
        model.open(requested)
        if (previous != requested && model.state.value.route == requested) {
            homeSearch.resetForLaunch(source, type)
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
    var photoOpen by rememberSaveable { mutableStateOf(false) }
    var photoOwner by rememberSaveable { mutableLongStateOf(state.identity.generation) }
    val photoModel = runtime.profilePhotos?.let { repository -> profilePhotoCropper?.let { cropper ->
        viewModel(key = "profile-photo") { ProfilePhotoViewModel(repository, runtime.account, runtime.legal, runtime.identity, cropper) }
    } }
    LaunchedEffect(state.identity.generation, state.identity.signedIn, state.route.destination) {
        if (!state.identity.signedIn || state.identity.generation != photoOwner || state.route.destination != Destination.PROFILE_EDIT) photoOpen = false
    }
    val brandedStartup = !state.identityRestored || state.intro == null
    LaunchedEffect(brandedStartup) { startupSurface(brandedStartup) }
    if (brandedStartup) {
        TravelerStartupSplash(state.startupFailure, model::retryStartup)
        return
    }
    if (state.showIntro) {
        backHandler(state.introSaving || (state.intro?.step ?: 0) > 0, model::previousIntro)
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { TravelerIntroScreen(state, model) }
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
    val latestMapLocation by rememberUpdatedState(mapLocation)
    val latestMapLocationStatus by rememberUpdatedState(mapLocationStatus)
    DisposableEffect(lifecycle, model) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) model.background()
            if (event == Lifecycle.Event.ON_RESUME) model.locateDeviceArea(latestMapLocation, latestMapLocationStatus)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    backHandler(state.canGoBack || state.busy || state.discoveryLocationPickerOpen || state.discoveryDatesOpen ||
        state.tripCalendar != null || state.tripCreationPanel != null || searchAreaOpen) {
        if (model.state.value.route.destination == Destination.SEARCH && homeSearch.state.value.areaPickerOpen)
            homeSearch.closeArea()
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
        !photoOpen && bannerState?.image == null && !pickerBusy && !state.unknownOutcome
    if (reviewing) {
        val focus = androidx.compose.ui.platform.LocalFocusManager.current
        LaunchedEffect(Unit) { focus.clearFocus(force = true) }
    }
    LaunchedEffect(incomingLink, reviewing, state.identityRestored, state.identity.signedIn, state.busy, route,
        photoOpen, bannerState?.image != null, erasureOpen, state.identity.accountRecoveryRequired, state.unknownOutcome,
        state.tripMutationRecovery.required, state.itineraryMutationRecovery.required, state.questGroupMutationRecovery.required) {
        if (reviewing) return@LaunchedEffect
        val request = incomingLink ?: return@LaunchedEffect
        if (state.identityRestored && state.identity.signedIn && !state.busy &&
            !route.destination.isAuthenticationScreen() && route.destination != Destination.LEGAL &&
            !photoOpen && bannerState?.image == null && !erasureOpen && !state.identity.accountRecoveryRequired &&
            !state.unknownOutcome && !state.tripMutationRecovery.required && !state.itineraryMutationRecovery.required &&
            !state.questGroupMutationRecovery.required && model.openPublicLink(request.link)) onLinkConsumed(request.requestId)
    }
    val pushDevice = deviceNotifications?.state?.collectAsStateWithLifecycle()?.value
    LaunchedEffect(deviceNotifications, state.identity.generation, state.identity.signedIn) {
        if (state.identity.signedIn) deviceNotifications?.inboxChanges?.collect { model.notificationPushReceived() }
    }
    LaunchedEffect(reviewing, pushTap?.requestId, pushDevice?.bindingId, pushDevice?.status, state.identityRestored,
        state.identity.signedIn, state.identity.generation, state.identity.busy, state.busy, route,
        photoOpen, bannerState?.image != null, erasureOpen, state.identity.accountRecoveryRequired, state.unknownOutcome,
        state.tripMutationRecovery.required, state.itineraryMutationRecovery.required, state.questGroupMutationRecovery.required) {
        if (reviewing) return@LaunchedEffect
        val tap = pushTap ?: return@LaunchedEffect
        if (pushDevice?.bindingId != null && pushDevice.bindingId != tap.bindingId) {
            onPushConsumed(tap.requestId); return@LaunchedEffect
        }
        if (state.identityRestored && state.identity.signedIn && !state.identity.busy && !state.busy &&
            !route.destination.isAuthenticationScreen() && route.destination != Destination.LEGAL &&
            !photoOpen && bannerState?.image == null && !erasureOpen && !state.identity.accountRecoveryRequired &&
            !state.unknownOutcome && !state.tripMutationRecovery.required && !state.itineraryMutationRecovery.required &&
            !state.questGroupMutationRecovery.required && pushDevice?.bindingId == tap.bindingId &&
            pushDevice.status == com.floopel.feature.traveler.domain.repository.DeviceNotificationStatus.ENABLED) {
            model.openNotification(tap.notificationId)
            onPushConsumed(tap.requestId)
        }
    }
    LaunchedEffect(route.destination, state.identity.generation, state.identity.signedIn) {
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) model.locateDeviceArea(mapLocation, mapLocationStatus)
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
                    }, backHandler = backHandler)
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
    val locationScreen = route.destination == Destination.COUNTRIES ||
        route.destination in setOf(Destination.CATALOG, Destination.DETAIL) && route.extra == "LOCATION"
    val spotArchive = route.destination == Destination.CATALOG && route.extra == CatalogKind.SPOT.name
    val spotDetail = route.destination == Destination.DETAIL && route.extra == CatalogKind.SPOT.name
    val collectionFailure = state.detail.failure.takeIf {
        route.destination == Destination.DETAIL && route.extra == CatalogKind.COLLECTION.name && state.detail.value == null
    }
    val targetReady = when (route.destination) {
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
    CompositionLocalProvider(LocalTravelerReduceMotion provides reduceMotion) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
            if (!spotArchive && !spotDetail && (route.destination !in setOf(Destination.EXPLORER, Destination.HOME, Destination.COMMUNITY, Destination.OPEN_TRIPS, Destination.LOGIN,
                Destination.NOTIFICATIONS, Destination.NOTIFICATION_DEVICE, Destination.NOTIFICATION_OPEN, Destination.NOTIFICATION_DETAIL,
                Destination.QUESTS, Destination.QUEST_FILTER, Destination.QUEST,
                Destination.PUBLIC_PROFILE, Destination.PROFILE, Destination.LEGAL, Destination.PASSPORT, Destination.PROFILE_SETTINGS, Destination.PROFILE_EDIT,
                Destination.PROFILE_INTERESTS, Destination.PROFILE_SECURITY, Destination.PROFILE_EMERGENCY, Destination.PROFILE_PREFERENCES) ||
                route.destination == Destination.OPEN_TRIPS && route.id.isNotBlank()))
            FloopelTopBar(s(when {
                    state.tripAction != null -> Res.string.trip
                    state.completedQuest() != null -> Res.string.quest_complete_title
                    route.destination == Destination.TRIP_FORM && route.extra == "edit" -> Res.string.trip_edit
                    route.destination == Destination.REGISTER && state.identity.googleOnboardingRequired && route.extra != "email" -> Res.string.account_complete_profile
                    state.tripCalendar != null -> if (state.tripCalendar == TripCalendarField.TRAVEL) Res.string.trip_dates_title else Res.string.trip_select_date
                    state.tripCreationPanel == TripCreationPanel.TYPE -> Res.string.trip_kind_title
                    state.tripCreationPanel == TripCreationPanel.REGISTRATION -> Res.string.trip_kind_registration
                    state.tripCreationPanel == TripCreationPanel.REVIEW -> Res.string.trip_public_review
                    state.tripCreationPanel == TripCreationPanel.CONFIRM_PRIVATE -> Res.string.trip
                    state.tripCreationPanel == TripCreationPanel.PUBLIC_PROFILE -> Res.string.open_trip
                    route.destination == Destination.TRIP_FORM -> Res.string.trip_create_heading
                    route.destination == Destination.READER_REPORT -> if (state.itineraryReport.reason == null) Res.string.report_title else Res.string.report_review
                    route.destination == Destination.QUEST_GROUP_RECOVERY -> if (state.questGroupMutationRecovery.review.loading) Res.string.quest_group_recovery_checking else Res.string.trip
                    collectionFailure != null -> if (collectionFailure.status in setOf(403, 404)) Res.string.collection_unavailable_header else Res.string.collection_error_header
                    locationScreen && route.destination == Destination.CATALOG && state.query.isNotBlank() -> Res.string.location_search_title
                    else -> route.title()
                }), Modifier.testTag("traveler-top-bar"),
                titleStyle = FloopelCatalogTypography.toolbar,
                minimumHeight = 64.dp,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                spacing = 10.dp,
                navigationIcon = if (state.stack.size > 1) { {
                    FilledTonalIconButton(model::back, Modifier.size(48.dp), enabled = !state.busy) { Icon(FloopelIcons.ArrowBack, s(Res.string.back)) }
                } } else null) {
                if (model.itineraryReportsAvailable && (route.destination == Destination.DETAIL && route.extra == "ITINERARY" && state.detail.value != null ||
                    route.destination == Destination.PUBLIC_PLAN && state.publicPlan.value != null)) {
                    var menu by remember(route) { mutableStateOf(false) }
                    Box {
                        IconButton({ menu = true }, Modifier.size(48.dp).testTag("reader-options"), enabled = !state.busy) {
                            Icon(FloopelIcons.MoreVert, s(Res.string.reader_options))
                        }
                        if (menu) TravelerSheet(s(Res.string.reader_options), { menu = false }) {
                            ActionRow(s(Res.string.itinerary_report_action), onClick = { menu = false; model.openItineraryReport() })
                        }
                    }
                }
                if (route.destination == Destination.TRIP || (route.destination == Destination.APPLY && route.extra != "form"))
                    TripReportAction(state, model, language)
            }
            if (state.tripCreationPanel != TripCreationPanel.PUBLIC_PROFILE &&
                route.destination !in setOf(Destination.PASSPORT, Destination.QUEST_GROUP_RECOVERY) &&
                (state.busy || state.identity.busy)) LinearProgressIndicator(Modifier.fillMaxWidth())
            val coveredFailure = when (state.writeFailureJournal) {
                MutationJournal.TRIP -> state.tripMutationRecovery.required
                MutationJournal.ITINERARY -> state.itineraryMutationRecovery.required
                MutationJournal.QUEST_GROUP -> state.questGroupMutationRecovery.required
                null -> false
            }
            if (!coveredFailure && state.tripCreationPanel != TripCreationPanel.PUBLIC_PROFILE &&
                !(route.destination in setOf(Destination.PROFILE_EDIT, Destination.PROFILE_INTERESTS, Destination.PROFILE_EMERGENCY, Destination.PROFILE_PREFERENCES) &&
                state.writeFailure?.let { it.status == 0 || it.status >= 500 || state.unknownOutcome } == true)) {
                state.writeFailure?.takeUnless { state.tripCreationPanel == TripCreationPanel.REVIEW && it.tripDescriptionChanged }
                    ?.let { failure ->
                        val retry = startGoogleSignIn?.takeIf { route.destination == Destination.LOGIN }
                            ?: model::refreshAfterWriteFailure
                        ErrorPanel(failure, retry)
                    }
            }
            state.startupFailure?.let { ErrorPanel(it, model::retryStartup) }
            if (state.tripMutationRecovery.required) TripMutationRecoveryPanel(state, model)
            if (state.itineraryMutationRecovery.required) ItineraryMutationRecoveryPanel(state, model)
            if (state.questGroupMutationRecovery.required && route.destination in setOf(Destination.QUEST_GROUPS, Destination.QUEST_GROUP, Destination.QUEST_GROUP_INVITATIONS, Destination.QUEST_GROUP_INVITATION))
                FloopelButton(s(Res.string.quest_group_recovery_review), model::showQuestGroupRecovery,
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp).testTag("quest-group-recovery-open"), secondary = true, enabled = !state.busy)
            if (!state.tripMutationRecovery.required && !state.itineraryMutationRecovery.required && !state.questGroupMutationRecovery.required && state.unknownOutcome)
                InfoCard(s(Res.string.unknown_outcome))
            state.identity.failure?.takeIf {
                route.destination != Destination.PASSPORT && !(route.destination == Destination.VERIFY && state.verificationResent)
            }?.let { failure ->
                val retryGoogle = startGoogleSignIn?.takeIf { route.destination == Destination.LOGIN }
                val retry: (() -> Unit)? = when (failure.code) {
                    LogoutLifecyclePolicy.UnconfirmedCode -> model::logout
                    "GOOGLE_CHALLENGE_INVALID" -> retryGoogle ?: model::refresh
                    GoogleLinkRequiredCode -> null
                    else -> retryGoogle?.takeIf { state.identity.googleRestartRequired } ?: model::refresh
                }
                ErrorPanel(ReadFailure(failure.status, failure.code, state.identity.retryAtMillis), retry)
            }
            Box(Modifier.weight(1f).fillMaxWidth().testTag("traveler-viewport")) {
                if (!state.identity.signedIn && !route.destination.isAuthenticationScreen()) LoginGate(model)
                else when (route.destination) {
                    Destination.READER_REPORT -> ItineraryReportScreen(state, model)
                    Destination.HOME -> homeSavedState.SaveableStateProvider("home") {
                        TravelerHomeContent(state, model, openHomeSearch) {
                            model.locateDeviceArea(mapLocation, mapLocationStatus, requested = true)
                        }
                    }
                    Destination.SEARCH -> searchSavedState.SaveableStateProvider(route.id.ifBlank { "search" }) {
                        val fromExplorer = state.stack.getOrNull(state.stack.lastIndex - 1)?.destination == Destination.EXPLORER
                        HomeSearchScreen(homeSearchState, homeSearch::query, homeSearch::submit, homeSearch::type,
                            homeSearch::openArea, homeSearch::clearArea, homeSearch::retry) { entry ->
                            if (fromExplorer && entry.kind == CatalogKind.LOCATION) {
                                explorer.selectFromSearch(entry)
                                model.back()
                            } else model.openEntry(entry)
                        }
                    }
                    Destination.COMMUNITY -> CommunityScreen(state, model)
                    Destination.EXPLORER -> explorerSavedState.SaveableStateProvider("explorer-${state.identity.generation}") {
                        val search = if (runtime.globalCatalogSearch) ({
                            explorer.closeOverlay()
                            openCatalogSearch(HomeSearchType.LOCATION, "explorer")
                        }) else explorer::openSearch
                        ExplorerScreen(explorer, model, language, mapRenderer, mapLocation, mapLocationStatus, backHandler, search)
                    }
                    Destination.ADD_SPOT -> CatalogScreen(state, model)
                    Destination.CATALOG -> if (route.extra == CatalogKind.LOCATION.name) {
                        LocationBrowser(state, model, catalogSearch?.let { search -> { search(HomeSearchType.LOCATION) } })
                    } else CatalogScreen(state, model, catalogSearch)
                    Destination.COUNTRIES -> CountryPicker(state, model)
                    Destination.DETAIL -> when (route.extra) {
                        "LOCATION" -> LocationDetail(state, model, mapRenderer)
                        "SPOT" -> SpotDetailScreen(state, model, share, runtime.comments != null, mapRenderer, publicLinks, language)
                        "COLLECTION" -> CollectionScreen(state, model)
                        "ITINERARY" -> CatalogItineraryScreen(state, model)
                        "STORY" -> ArticleScreen(state, model)
                        else -> CatalogDetail(state, model)
                    }
                    Destination.OPEN_TRIPS -> OpenTripCatalog(state, model, share, publicLinks, language)
                    Destination.APPLY -> OpenTripDetail(state, model)
                    Destination.PROFILE -> ProfileOverview(state, model)
                    Destination.PROFILE_SETTINGS, Destination.PROFILE_EDIT, Destination.PROFILE_INTERESTS, Destination.PROFILE_SECURITY,
                    Destination.PROFILE_EMERGENCY, Destination.PROFILE_PREFERENCES -> ProfileAccountScreen(state, model,
                        language, selectLanguage, erasure?.let { { erasureOpen = true } },
                        photo = if (photoModel != null && profilePhotoPicker != null) ({
                            photoOwner = state.identity.generation; photoModel.open(state.profile.value, language); photoOpen = true
                        }) else null, googleSignIn = googleSignIn)
                    Destination.LOGIN -> LoginScreen(state, model, startGoogleSignIn, googleBusy)
                    Destination.REGISTER -> RegistrationScreen(state, model)
                    Destination.VERIFY -> VerificationScreen(state, model)
                    Destination.FORGOT -> ForgotScreen(state, model)
                    Destination.LEGAL -> LegalReviewScreen(runtime, language, route.extra == "settings", model::back, model::logout, backHandler)
                    Destination.QUESTS -> QuestList(state, model)
                    Destination.QUEST_FILTER -> QuestFilterScreen(state, model)
                    Destination.QUEST -> QuestDetail(state, model, share, publicLinks, language)
                    Destination.QUEST_PROGRESS -> QuestProgress(state, model, reduceMotion)
                    Destination.QUEST_ACTIVITY -> questActivitySavedState.SaveableStateProvider("${state.identity.generation}:${route.extra}:${route.id}") {
                        QuestActivity(state, model, reduceMotion)
                    }
                    Destination.PASSPORT -> PassportScreen(state, model, share)
                    Destination.ITINERARIES, Destination.PICK_PLAN -> ItineraryList(state, model)
                    Destination.ITINERARY -> ItineraryScreen(state, model)
                    Destination.ITINERARY_FORM -> ItineraryForm(state, model, selectPhoto)
                    Destination.STOP_FORM -> StopForm(state, model)
                    Destination.SHARE -> ShareHub(state, model)
                    Destination.PUBLICATION -> PublicationScreen(state, model, selectPhoto)
                    Destination.SHARE_LINK -> ShareLinkScreen(state, model, share)
                    Destination.TRIP_FORM -> TripForm(state, model, selectTripPhoto, language)
                    Destination.TRIPS -> TripList(state, model)
                    Destination.TRIP -> TripDetail(state, model, selectTripPhoto)
                    Destination.MEMBERS -> Members(state, model)
                    Destination.INVITATIONS -> Invitations(state, model)
                    Destination.APPLICATIONS, Destination.TRIP_APPLICATIONS -> Applications(state, model)
                    Destination.APPLICATION -> ApplicationReader(state, model)
                    Destination.NOTICE -> TripNoticeReader(state, model)
                    Destination.NOTIFICATIONS, Destination.NOTIFICATION_DEVICE, Destination.NOTIFICATION_OPEN, Destination.NOTIFICATION_DETAIL -> NotificationScreen(state, model, deviceNotifications)
                    Destination.OWNER_MODERATION -> OwnerModerationScreen(state, model)
                    Destination.PUBLIC_PLAN -> PublicPlanScreen(state, model)
                    Destination.PUBLIC_PROFILE -> PublicProfileContent(state, model, share, publicLinks, language)
                    Destination.SAVED_SPOTS -> SavedSpotScreen(state, model)
                    Destination.QUEST_GROUPS -> QuestGroupList(state, model)
                    Destination.QUEST_GROUP -> if (route.isQuestGroupManagement) QuestGroupManagementScreen(state, model) else QuestGroupReader(state, model)
                    Destination.QUEST_GROUP_INVITATIONS -> QuestGroupInvitations(state, model)
                    Destination.QUEST_GROUP_INVITATION -> QuestGroupInvitationReader(state, model)
                    Destination.QUEST_GROUP_RECOVERY -> QuestGroupRecoveryScreen(state, model)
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
            if (state.identity.signedIn && state.stack.size == 1 && !route.destination.isAuthenticationScreen() &&
                (route.destination != Destination.EXPLORER || explorerState.overlay == ExplorerOverlay.NONE)) FloopelBottomNavigation(
                modifier = Modifier.testTag("traveler-navigation")) {
                listOf(Triple(Destination.HOME, Res.string.home, FloopelIcons.Home),
                    Triple(Destination.COMMUNITY, Res.string.community, FloopelIcons.Groups),
                    Triple(Destination.EXPLORER, Res.string.explorer, FloopelIcons.Explore),
                    Triple(Destination.OPEN_TRIPS, Res.string.open_trip, FloopelIcons.Route),
                    Triple(Destination.PROFILE, Res.string.profile, FloopelIcons.PersonOutline)).forEach { (destination, title, icon) ->
                    FloopelBottomNavigationItem(s(title), icon, state.tab == destination, { model.tab(destination) },
                        Modifier.testTag("navigation-${destination.name.lowercase()}"), enabled = !state.busy,
                        featured = destination == Destination.EXPLORER,
                        share = when (destination) {
                            Destination.COMMUNITY -> 1.26f
                            Destination.OPEN_TRIPS -> 1.08f
                            Destination.HOME, Destination.PROFILE -> 0.88f
                            else -> 1f
                        })
                }
            }
        }
    }
    }
    if (state.spotContent.comments.open && state.spotContent.comments.scope?.route == route)
        ReaderCommentSheet(state, model)
    if (photoOpen && photoModel != null && profilePhotoPicker != null && state.identity.signedIn &&
        state.identity.generation == photoOwner && state.route.destination == Destination.PROFILE_EDIT) {
        ProfilePhotoFlow(runtime, photoModel, state.profile.value, language, profilePhotoPicker,
            close = { photoOpen = false }, profile = { photoOpen = false; model.tab(Destination.PROFILE) },
            updated = model::refreshPassportIdentity, logout = model::logout, windowStyle = photoWindowStyle, backHandler = backHandler)
    }
    if (bannerModel != null && bannerState?.image != null && bannerState.owner == state.route &&
        bannerState.generation == state.identity.generation && state.identity.signedIn)
        TripBannerCropScreen(bannerState, bannerModel, photoWindowStyle)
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

private fun TravelerRoute.title() = when (destination) {
    Destination.HOME -> Res.string.home
    Destination.SEARCH -> Res.string.home_search_title
    Destination.COMMUNITY -> Res.string.community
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
    Destination.PICK_PLAN -> if (id.isBlank()) Res.string.choose_plan else Res.string.add_to_plan
    Destination.ITINERARY -> Res.string.itinerary
    Destination.ITINERARY_FORM -> if (id.isBlank() && extra.isNotBlank()) Res.string.spot_create_and_add else Res.string.new_itinerary
    Destination.ADD_SPOT -> Res.string.add_spot
    Destination.STOP_FORM -> Res.string.stop_settings
    Destination.SHARE -> Res.string.share_hub_title
    Destination.PUBLICATION -> Res.string.review_publication
    Destination.SHARE_LINK -> Res.string.private_link
    Destination.TRIP_FORM -> Res.string.create_trip
    Destination.TRIPS -> Res.string.trip_yours
    Destination.TRIP -> Res.string.trip
    Destination.MEMBERS -> Res.string.manage_members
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
    Destination.OWNER_MODERATION -> Res.string.moderation_title
    Destination.READER_REPORT -> Res.string.report_title
    Destination.DETAIL -> when (extra) { "SPOT" -> Res.string.spot_detail; "LOCATION" -> Res.string.location_detail;
        "COLLECTION" -> Res.string.collection_detail; "ITINERARY" -> Res.string.itinerary; "STORY" -> Res.string.article_title; else -> Res.string.story_detail }
    Destination.LOGIN -> Res.string.sign_in
    Destination.REGISTER -> Res.string.sign_up
    Destination.VERIFY -> Res.string.verify_email
    Destination.FORGOT -> Res.string.forgot_password
    Destination.LEGAL -> Res.string.legal_title
    Destination.PUBLIC_PLAN -> Res.string.public_itinerary
    Destination.PUBLIC_PROFILE -> Res.string.public_profile
    Destination.SAVED_SPOTS -> Res.string.saved_spots
    Destination.QUEST_GROUPS -> Res.string.quest_groups
    Destination.QUEST_GROUP -> if (isQuestGroupManagement) Res.string.quest_group_manage else Res.string.quest_groups
    Destination.QUEST_GROUP_INVITATIONS, Destination.QUEST_GROUP_INVITATION -> Res.string.quest_group_invitations
    Destination.QUEST_GROUP_RECOVERY -> Res.string.trip
}
