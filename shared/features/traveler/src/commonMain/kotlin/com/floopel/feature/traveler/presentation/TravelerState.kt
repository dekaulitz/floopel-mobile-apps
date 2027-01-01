package com.floopel.feature.traveler.presentation

import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerIntroProgress
import kotlinx.serialization.Serializable
import com.floopel.feature.traveler.presentation.catalog.LocationBrowserPage
import com.floopel.feature.traveler.presentation.catalog.LocationContentState
import com.floopel.feature.traveler.presentation.catalog.SpotContentState
import com.floopel.feature.traveler.presentation.quest.QuestBrowseState
import com.floopel.feature.traveler.presentation.quest.activeMemberGroup
import com.floopel.feature.traveler.presentation.passport.PassportContentState
import com.floopel.feature.traveler.TravelerMapLocationStatus

@Serializable
internal enum class Destination {
    HOME, SEARCH, COMMUNITY, EXPLORER, OPEN_TRIPS, PROFILE,
    PROFILE_SETTINGS, PROFILE_EDIT, PROFILE_INTERESTS, PROFILE_SECURITY, PROFILE_EMERGENCY, PROFILE_PREFERENCES,
    QUESTS, QUEST_FILTER, QUEST, QUEST_PROGRESS, QUEST_ACTIVITY, PASSPORT,
    ITINERARIES, ITINERARY, ITINERARY_FORM, ADD_SPOT, PICK_PLAN, STOP_FORM,
    SHARE, PUBLICATION, SHARE_LINK, TRIP_FORM, TRIPS, TRIP, MEMBERS, INVITATIONS,
    TRIP_APPLICATIONS, APPLICATIONS, APPLICATION, APPLY, NOTICE, NOTIFICATIONS,
    NOTIFICATION_DEVICE, NOTIFICATION_OPEN, NOTIFICATION_DETAIL, OWNER_MODERATION,
    FRIENDS, CATALOG, COUNTRIES, DETAIL, LOGIN, REGISTER, VERIFY, FORGOT, LEGAL, READER_REPORT,
    PUBLIC_PLAN, PUBLIC_PROFILE, SAVED_SPOTS, QUEST_GROUPS, QUEST_GROUP, QUEST_GROUP_INVITATIONS, QUEST_GROUP_INVITATION, QUEST_GROUP_RECOVERY,
}

@Serializable
internal enum class CommunityPage { FEED, CURATED_LIST, FILTER_RESULTS }

internal enum class PublicationView { VERSION, READER_PREVIEW }

/** A short-lived reference from the owner's management screen, unrelated to private link generations. */
internal data class PublicationReference(val id: String, val version: Int)

/** Only identifiers and non-sensitive navigation context are persisted. */
@Serializable
internal data class TravelerRoute(val destination: Destination, val id: String = "", val extra: String = "",
    val day: Int = 1, val inboxId: String? = null, val slug: String = "", val operationKey: String = "",
    val countryId: String = "", val locationContextId: String = "", val communityPage: CommunityPage = CommunityPage.FEED,
    val markerPreview: Boolean = false, val mapArea: Boolean = false, val addedVisitId: String? = null,
    @kotlinx.serialization.Transient val discussionMessageId: String? = null,
    @kotlinx.serialization.Transient val sourceCollectionId: String? = null,
    @kotlinx.serialization.Transient val copiedFrom: CopyOrigin? = null,
    @kotlinx.serialization.Transient val dayCopy: CopiedDay? = null,
    @kotlinx.serialization.Transient val savedVisitOrder: List<String>? = null,
    val invitedQuestId: String? = null,
    @kotlinx.serialization.Transient val groupChange: QuestGroupChange? = null,
    @kotlinx.serialization.Transient val tripArrival: TripArrival? = null,
    val areaCategory: SpotCategory? = null, val directoryRegionId: String = "",
    @kotlinx.serialization.Transient val publicationView: PublicationView? = null,
    @kotlinx.serialization.Transient val publicationReference: PublicationReference? = null,
    @kotlinx.serialization.Transient val applicantPreview: Boolean = false,
    @kotlinx.serialization.Transient val organizerPreview: Boolean = false,
    @kotlinx.serialization.Transient val choosingSpotDay: Boolean = false,
    val pendingTripsOnly: Boolean = false,
    val recipientInvitationId: String? = null,
    @kotlinx.serialization.Transient val recipientDeclineConfirmed: Boolean = false)

internal val TravelerRoute.isSpotDirectory: Boolean
    get() = !mapArea && destination == Destination.CATALOG && extra == CatalogKind.SPOT.name

internal val TravelerRoute.isSpotArea: Boolean
    get() = mapArea && destination == Destination.CATALOG && extra == CatalogKind.SPOT.name && id.isNotBlank()

/** A navigation origin, never evidence of permission or membership. Not restored across sessions. */
internal enum class TripArrival { ORGANIZER, TRANSFER, ACCEPTED, ACCEPTED_SUMMARY, SCHEDULE_SAVED, VISITS, ROUTE }

/** Only carries the public route for the current copy flow. Its reader always rechecks access. */
internal data class CopyOrigin(val id: String, val slug: String, val curated: Boolean) {
    fun reader() = if (curated) TravelerRoute(Destination.DETAIL, id, CatalogKind.ITINERARY.name, slug = slug)
        else TravelerRoute(Destination.PUBLIC_PLAN, slug)
}

/** Only a successful duplication can identify the copy. Never infer one from a day title. */
internal data class CopiedDay(val source: Int, val day: Int, val visitIds: Set<String>, val overview: Boolean = false) {
    fun matches(detail: OwnedItineraryDetail): Boolean = detail.itinerary.isOwner && detail.stopsLoaded &&
        day in 1..detail.itinerary.days && visitIds.isNotEmpty() &&
        detail.stops.filter { it.day == day }.map { it.id }.toSet() == visitIds
}
internal data class ConfirmedPublication(val id: String, val slug: String)

/** Article responses have no collection back-reference. Only reuse the collection we just read. */
internal fun TravelerState.entryRoute(entry: CatalogEntry): TravelerRoute {
    val source = detail.value?.takeIf { collection ->
        entry.kind == CatalogKind.STORY && entry.id.isNotBlank() &&
            !detail.loading && detail.failure == null && route.destination == Destination.DETAIL &&
            route.extra == CatalogKind.COLLECTION.name && collection.kind == CatalogKind.COLLECTION &&
            collection.id.isNotBlank() && collection.id == route.id &&
            collection.related.any { it.kind == CatalogKind.STORY && it.id == entry.id }
    }
    return TravelerRoute(Destination.DETAIL, entry.id, entry.kind.name, slug = entry.slug, sourceCollectionId = source?.id)
}

internal fun TravelerState.canReturnToCollection(article: CatalogEntry): Boolean {
    val source = route.sourceCollectionId ?: return false
    val previous = stack.getOrNull(stack.lastIndex - 1) ?: return false
    return previous.destination == Destination.DETAIL && previous.extra == CatalogKind.COLLECTION.name &&
        previous.id == source && route.destination == Destination.DETAIL && route.extra == CatalogKind.STORY.name &&
        !detail.loading && detail.failure == null && article.kind == CatalogKind.STORY && article.id == route.id
}

internal data class ReadState<T>(val value: T? = null, val loading: Boolean = false, val failure: ReadFailure? = null)
/** Ephemeral, scoped to the form. The server journal remains authoritative on retries. */
internal data class ApplicationEditor(val message: String = "", val review: OpenTrip? = null) {
    override fun toString() = "ApplicationEditor([REDACTED])"
}

internal val TravelerState.applicationMessage get() = applicationDraft.value ?: applicationEditor.message
internal val TravelerState.applicationNeedsReload get() =
    writeFailureJournal == MutationJournal.TRIP && writeFailure?.status in setOf(403, 404, 409) &&
        (route.destination == Destination.APPLICATION || route.destination == Destination.APPLY && route.extra == "form")

internal val TravelerState.registrationClosedAfterConflict: Boolean get() =
    applicationSummary == ApplicationSummary.CONFLICT && route.destination == Destination.APPLY &&
        !unknownOutcome && !openTrip.loading && openTrip.failure == null &&
        openTrip.value?.let { it.id == route.id && !it.canApply && it.applyUnavailableReason == "registration_closed" } == true

internal enum class ApplicationSummary {
    ACCESS_CHANGED, CONFLICT, FULL, CLOSED, WITHDRAWN, ENDED, ACCEPTED, REJECTED,
}

// A manager re-opening a known blocked item from the list can still review legal
// actions. A changed reason from the detail endpoint must interrupt that review.
internal fun TripApplication.reviewRoute() = TravelerRoute(Destination.APPLICATION, id,
    extra = if (viewer == TripApplicationViewer.ORGANIZER && status == TripApplicationStatus.PENDING &&
        !canApprove && approvalUnavailableReason in setOf("full", "registration_closed"))
        "review-$approvalUnavailableReason" else "")

internal val TravelerState.applicationSummary: ApplicationSummary? get() {
    if (!identity.signedIn || tripMutationRecovery.required) return null
    if (applicationNeedsReload) return if (writeFailure?.status == 409) ApplicationSummary.CONFLICT
        else ApplicationSummary.ACCESS_CHANGED
    val item = application.value ?: return null
    if (route.destination != Destination.APPLICATION || route.id != item.id || application.loading ||
        application.failure != null || writeFailure != null || busy) return null
    if (item.viewer == TripApplicationViewer.APPLICANT) return ApplicationSummary.ENDED.takeIf {
        item.status == TripApplicationStatus.APPROVED && !item.currentMember
    }
    if (item.viewer != TripApplicationViewer.ORGANIZER) return null
    return when (item.status) {
        TripApplicationStatus.PENDING -> when {
            item.canApprove || route.extra.isNotEmpty() && route.extra == item.reviewRoute().extra -> null
            item.approvalUnavailableReason == "full" -> ApplicationSummary.FULL
            item.approvalUnavailableReason == "registration_closed" -> ApplicationSummary.CLOSED
            else -> null
        }
        TripApplicationStatus.WITHDRAWN -> ApplicationSummary.WITHDRAWN
        TripApplicationStatus.APPROVED -> ApplicationSummary.ACCEPTED.takeIf { saved && item.currentMember }
        TripApplicationStatus.REJECTED -> ApplicationSummary.REJECTED.takeIf { saved }
        else -> null
    }
}

internal val TravelerState.canReviewApplication get() =
    route.destination == Destination.APPLY && route.extra == "form" && identity.signedIn &&
        openTrip.value?.id == route.id && openTrip.value.canApply && !openTrip.loading && openTrip.failure == null &&
        !busy && !applicationDraft.loading && applicationDraft.failure == null &&
        !applicationNeedsReload && !tripMutationRecovery.required && visibleCharacterCount(applicationMessage) <= 500

internal data class GoogleLinkState(val inProgress: Boolean = false, val awaitingStatus: Boolean = false,
    val failure: ReadFailure? = null)
internal val TravelerState.registrationUsernameConflict: Boolean
    get() = route.destination == Destination.REGISTER && !identity.signedIn &&
        writeFailure?.let { it.status == 409 && it.code == "CONFLICT" &&
            CatalogFieldIssue("username", "taken") in it.fields } == true

internal data class ReadFailure(val status: Int = 0, val code: String? = null, val retryAtMillis: Long = 0,
    val fields: List<CatalogFieldIssue> = emptyList(), val publicationConflict: Boolean = false,
    val rejectedCopy: Boolean = false) {
    val tripDescriptionChanged get() = CatalogFieldIssue("approved_description", "source_description_changed") in fields
}
internal enum class HomeSection { SPOTS, LOCATIONS, COLLECTIONS, ARTICLES, WEEKEND, ROUTES }
internal data class HomeState(
    val spots: ReadState<List<CatalogEntry>> = ReadState(),
    val areaId: String? = null,
    val areaSpots: ReadState<List<CatalogEntry>> = ReadState(),
    val locations: ReadState<List<CatalogEntry>> = ReadState(),
    val collections: ReadState<List<CatalogEntry>> = ReadState(),
    val stories: ReadState<List<CatalogEntry>> = ReadState(),
    val ongoingDetails: ReadState<OpenTrip> = ReadState(),
    val weekendQuery: OpenTripQuery? = null,
    val weekend: ReadState<OpenTripPage> = ReadState(),
    val routes: ReadState<CatalogPage> = ReadState(),
)
internal fun List<TravelerTrip>.ongoingTrip() = firstOrNull {
    it.status == TripStatus.ACTIVE && it.capabilities?.schedule == OpenTripSchedule.ONGOING
}

internal fun HomeState.ongoingPhoto(trip: TravelerTrip): String? {
    trip.bannerPhoto?.url?.takeIf { it.isNotBlank() }?.let { return it }
    if (trip.capabilities?.visibility != TripVisibility.PUBLIC) return null
    fun OpenTrip.photo() = banner?.url?.takeIf { it.isNotBlank() } ?: previewSpot?.spot?.coverUrl?.takeIf { it.isNotBlank() }
    // A stale weekend card must not bring back a removed or inaccessible photo.
    if (ongoingDetails.failure?.status in setOf(401, 403, 404)) return null
    ongoingDetails.value?.takeIf { it.id == trip.id && ongoingDetails.failure == null }?.let { return it.photo() }
    return weekend.value?.items?.firstOrNull { it.id == trip.id && weekend.failure == null }?.photo()
}

internal data class DeviceLocationState(val status: TravelerMapLocationStatus = TravelerMapLocationStatus.UNAVAILABLE,
    val locating: Boolean = false, val checked: Boolean = false, val location: ReadState<DeviceAdministrativeArea?> = ReadState()) {
    val label: String? get() = location.value?.let { area ->
        listOfNotNull(area.city, area.region).distinct().joinToString(", ")
            .ifBlank { area.country.ifBlank { area.catalogLocation?.name.orEmpty() } }
            .takeIf(String::isNotBlank)
    }
}
internal data class SpotAdded(val itineraryId: String, val title: String, val day: Int)
/** Only publishable fields from the itinerary the invitation reader is currently allowed to see. */
internal data class InvitationRoutePreview(
    val days: Map<Int, List<String>>,
    val zone: String,
    val photoUrl: String?,
    val city: String?,
)

internal data class TripCreationRecovery(val draft: TripDraft?, val trip: TravelerTrip?)
internal data class DiscoveryFilter(val locationId: String? = null, val locationName: String? = null,
    val fromDate: String? = null, val toDate: String? = null, val feed: FeedFilter = FeedFilter(),
    val soloFriendly: Boolean = false)
internal data class MarketFilterDraft(val filter: DiscoveryFilter, val query: String)
internal enum class TripCalendarField { TRAVEL, REGISTRATION_OPEN, REGISTRATION_CLOSE }
internal enum class TripCreationPanel { TYPE, SOURCE, BUILD_ROUTE, DAYS, REGISTRATION, INVALID_PERIOD, REVIEW, CONFIRM_PRIVATE, PUBLIC_PROFILE }
internal enum class TripPublicProfilePhase { REQUIRED, CONFIRM, UPDATING, SUCCESS, FAILED, UNKNOWN, CHECKING }
internal enum class TripActionKind { EDIT, TRANSFER, COMPLETE, CANCEL, LEAVE }
internal enum class TripActionPhase { CONFIRM, SUCCESS, DENIED }
internal data class TripActionState(val kind: TripActionKind, val phase: TripActionPhase = TripActionPhase.CONFIRM,
    val memberId: String = "", val memberLabel: String = "", val draft: TripDraft? = null,
    val registrationOnly: Boolean = false, val fromApprovedApplication: Boolean = false)
internal data class ItineraryReportState(val id: String = "", val preview: ReadState<ItineraryReportPreview> = ReadState(),
    val reason: ItineraryReportReason? = null, val details: String = "", val result: ReadState<ReportReceipt> = ReadState(),
    val uncertain: Boolean = false)
internal data class TripMutationRecoveryState(val required: Boolean = false, val review: ReadState<List<TravelerTrip>> = ReadState())
internal data class ItineraryMutationRecoveryState(val required: Boolean = false, val review: ReadState<List<OwnedItinerary>> = ReadState())
internal data class ItineraryDayTitleDraft(val itineraryId: String, val day: Int, val value: String)
internal const val QuestGroupManagementMode = "manage"
internal const val QuestGroupCreated = "group-created"
internal const val QuestGroupRosterMode = "group-roster"
internal const val QuestGroupInviteDraft = "group-invite-draft"
internal const val QuestGroupTransferMode = "group-transfer"
internal const val QuestAfterTransfer = "after-transfer"
internal const val QuestParticipationList = "participations"
internal const val QuestInvitationSent = "invitation-sent"
internal const val QuestInvitationDeclined = "invitation-declined"
internal sealed interface QuestGroupChange {
    data class Removed(val disbanded: Boolean, val manager: String?) : QuestGroupChange {
        override fun toString() = "Removed(disbanded=$disbanded, redacted)"
    }
    data class Transferred(val groupId: String, val manager: String?) : QuestGroupChange {
        override fun toString() = "Transferred(redacted)"
    }
}

/** Only the transient confirmation may use an already visible manager name. A stale roster
 * or an unavailable group must not disclose another member after access is lost. */
internal fun TravelerState.afterGroupRemoval(disband: Boolean): TravelerState {
    val name = when {
        !identity.signedIn -> null
        disband && managesCurrentQuestGroup -> profile.value?.firstName
        !disband -> activeMemberGroup?.let { current ->
            groupMembers.value?.items?.singleOrNull { it.manager && it.profileId == current.managerProfileId }?.displayName
        }
        else -> null
    }
    return afterGroupChange(QuestGroupChange.Removed(disband, name?.trim()?.takeIf(String::isNotEmpty)))
}

/** Only after a confirmed mutation. Drop the former manager's controls, roster and sent invitations. */
internal fun TravelerState.afterGroupChange(change: QuestGroupChange): TravelerState {
    val parent = stack.dropLastWhile {
        it.destination == Destination.QUEST_GROUP && it.id == route.id ||
            it.destination == Destination.QUEST_GROUP_INVITATIONS && it.id == route.id ||
            it.destination == Destination.QUEST_GROUP_INVITATION
    }
    val list = parent.lastOrNull()?.takeIf { it.destination == Destination.QUEST_GROUPS }
    val destination = list ?: TravelerRoute(Destination.QUEST_GROUPS)
    return copy(
        stack = (if (list != null) parent.dropLast(1) else parent) + destination.copy(groupChange = change),
        groups = ReadState(), groupHistory = ReadState(), groupArchiveId = null, group = ReadState(), groupInboxPreview = ReadState(), groupMembers = ReadState(), groupManagementDraft = QuestGroupManagementDraft(),
        groupInvitation = ReadState(), groupInvitations = ReadState(), groupInvitationsAppending = false,
        groupInvitationsAppendFailure = null, saved = false, feedback = null, writeFailure = null
    )
}
internal val TravelerState.groupArchive: QuestGroupHistoryItem?
    get() {
        val id = groupArchiveId ?: return null
        if (!identity.signedIn || route.destination != Destination.QUEST_GROUPS || route.id.isNotBlank() ||
            route.groupChange != null || groupHistory.failure != null) return null
        return groupHistory.value?.items?.firstOrNull { it.groupId == id }
    }

internal val TravelerRoute.isQuestGroupManagement get() = destination == Destination.QUEST_GROUP &&
    (extra == QuestGroupManagementMode || extra == QuestGroupInviteDraft || extra == QuestGroupTransferMode)
internal data class QuestGroupManagementDraft(val groupId: String = "", val username: String = "")
internal data class QuestGroupMutationRecoveryState(val required: Boolean = false, val title: String? = null,
    val review: ReadState<QuestGroupRecoveryReview> = ReadState())
internal enum class MutationJournal { TRIP, ITINERARY, QUEST_GROUP }

/** The current owner status proves the hold. History alone must never hide a restored plan. */
internal fun List<OwnerModerationAction>.currentHideFor(itineraryId: String): OwnerModerationAction? {
    val decisions = filter { it.itineraryId == itineraryId && it.action != ModerationActionKind.REQUEST_CHANGES }
    if (itineraryId.isBlank() || decisions.isEmpty()) return null
    // A missing/ambiguous decision is safer to review in the complete history than to appeal by guess.
    val dated = decisions.map { decision ->
        val instant = runCatching { kotlin.time.Instant.parse(decision.createdAt) }.getOrNull() ?: return null
        instant to decision
    }
    val latest = dated.maxOf { it.first }
    return dated.singleOrNull { it.first == latest }?.second?.takeIf {
        it.action == ModerationActionKind.HIDE && it.id.isNotBlank() &&
            (it.appeal == null || it.appeal.actionId == it.id && it.appeal.status != AppealStatus.RESTORED)
    }
}

internal data class ModerationAppealDraft(val actionId: String, val reason: String = "", val operationKey: String = "") {
    val valid get() = visibleCharacterCount(reason) in 10..2000
    override fun toString() = "ModerationAppealDraft(redacted)"
}

internal data class SpotSaveReview(val id: String, val target: Boolean, val retry: Boolean = false,
    val serviceUnavailable: Boolean = false)
internal val TravelerState.canToggleSpot get() =
    identity.signedIn && !busy && !unknownOutcome && route.destination == Destination.DETAIL &&
        detail.value?.kind == CatalogKind.SPOT && detail.value.id == route.id && detail.failure == null && !detail.loading &&
        isSpotSaved.value != null && !isSpotSaved.loading && isSpotSaved.failure == null

internal enum class NearbyStep { OPTIONS, CONSENT, RESULTS }
internal data class NearbyQuests(val step: NearbyStep, val result: ReadState<QuestCatalogPage> = ReadState()) {
    val hasMatches get() = step == NearbyStep.RESULTS && result.failure == null && !result.value?.items.isNullOrEmpty()
}
internal const val NearbyQuestReader = "nearby"

// An organizer preview belongs to one public Trip. A profile opened anywhere else stays a full profile.
internal val TravelerState.organizerSourceId: String?
    get() = if (route.destination == Destination.PUBLIC_PROFILE && route.organizerPreview)
        stack.getOrNull(stack.lastIndex - 1)?.takeIf { it.destination == Destination.APPLY }?.id?.takeIf(String::isNotBlank)
    else null

internal enum class VerificationStep { INPUT, RESEND, INVALID, EXPIRED }

internal enum class SessionExpiry { GENERAL, READING_TRIPS }
internal enum class PasswordLoginPhase { IDLE, SUBMITTING, REJECTED, REVIEWED, PASSWORD_CHANGED }

/** Owner-only indicator. Never retain the URL or hint on the itinerary screen. */
internal data class ItineraryLinkIndicator(val itineraryId: String, val active: Boolean?)

internal data class TravelerState(
    val tab: Destination = Destination.HOME,
    val stack: List<TravelerRoute> = listOf(TravelerRoute(Destination.HOME)),
    val identity: TravelerIdentityView = TravelerIdentityView(),
    val identityRestored: Boolean = false,
    val intro: TravelerIntroProgress? = null,
    val introSaving: Boolean = false,
    val startupFailure: ReadFailure? = null,
    val home: HomeState = HomeState(),
    val deviceLocation: DeviceLocationState = DeviceLocationState(),
    val discoveryFilters: Map<String, DiscoveryFilter> = emptyMap(),
    val marketDraft: MarketFilterDraft? = null,
    val discoveryLocationPickerOpen: Boolean = false,
    val discoveryLocationQuery: String = "",
    val discoveryLocationResults: ReadState<List<CatalogEntry>> = ReadState(),
    val discoveryDatesOpen: Boolean = false,
    val tripCalendar: TripCalendarField? = null,
    val editingRegistration: Boolean = false,
    val tripCreationPanels: List<TripCreationPanel> = emptyList(),
    val tripPublicProfilePhase: TripPublicProfilePhase? = null,
    val itineraryReport: ItineraryReportState = ItineraryReportState(),
    val profile: ReadState<PersonalProfile> = ReadState(),
    val passportContent: PassportContentState = PassportContentState(),
    val nationalities: ReadState<List<NationalityOption>> = ReadState(),
    val interests: ReadState<TravelerInterests> = ReadState(),
    val security: ReadState<CredentialCapabilities> = ReadState(),
    val googleLink: GoogleLinkState = GoogleLinkState(),
    val emergency: ReadState<EmergencyContact?> = ReadState(),
    val preferences: ReadState<TravelerSettings> = ReadState(),
    val passwordSetupRetryAt: Long = 0,
    val catalog: ReadState<CatalogPage> = ReadState(),
    val areaCategories: ReadState<List<SpotCategory>> = ReadState(),
    val spotScopeLocation: ReadState<CatalogEntry> = ReadState(),
    val detail: ReadState<CatalogEntry> = ReadState(),
    val regionPickerOpen: Boolean = false,
    val locationBrowser: ReadState<LocationBrowserPage> = ReadState(),
    val locationCountries: ReadState<List<CatalogEntry>> = ReadState(),
    val locationContent: LocationContentState = LocationContentState(),
    val spotContent: SpotContentState = SpotContentState(),
    val quests: ReadState<QuestCatalogPage> = ReadState(),
    val nearbyQuests: NearbyQuests? = null,
    val questBrowse: QuestBrowseState = QuestBrowseState(),
    val questSpots: Map<String, ReadState<CatalogEntry>> = emptyMap(),
    val quest: ReadState<QuestReader> = ReadState(),
    val rejectedQuestAdmission: String? = null,
    val itineraries: ReadState<List<OwnedItinerary>> = ReadState(),
    val itinerary: ReadState<OwnedItineraryDetail> = ReadState(),
    val reloadingVisitDay: Int? = null,
    val itineraryDraft: ReadState<ItineraryDraft?> = ReadState(),
    val planSpot: ReadState<CatalogEntry> = ReadState(),
    val dayTitleDraft: ItineraryDayTitleDraft? = null,
    val firstDayRetry: ItineraryDayTitleDraft? = null,
    val pendingStop: ReadState<PendingItineraryStop?> = ReadState(),
    val distribution: ReadState<ItineraryDistribution> = ReadState(),
    val versionHistory: VersionHistoryState = VersionHistoryState(),
    val shareLink: ReadState<ItineraryShareLinkStatus> = ReadState(),
    val linkIndicator: ReadState<ItineraryLinkIndicator> = ReadState(),
    val profileTotals: ReadState<ProfileTotals> = ReadState(),
    val trips: ReadState<List<TravelerTrip>> = ReadState(),
    val tripListCursor: String? = null,
    val trip: ReadState<TravelerTrip> = ReadState(),
    val createdOpenTripId: String? = null,
    val emptyApplicationsForReceipt: ReadState<Boolean> = ReadState(),
    val syncingReward: Boolean = false,
    val plan: ReadState<TripWorkingPlan> = ReadState(),
    val members: ReadState<List<TripMember>> = ReadState(),
    val invitations: ReadState<List<TripInvitation>> = ReadState(),
    val inviteRecipient: String? = null,
    val processingInvitationTripId: String? = null,
    val recipientInvitations: ReadState<TripInvitationPage> = ReadState(),
    val recipientOffers: ReadState<OpenTripPage> = ReadState(),
    val recipientInvitationsRetryCursor: String? = null,
    val recipientInvitationsAppending: Boolean = false,
    val recipientInvitationsAppendFailure: ReadFailure? = null,
    val openTrips: ReadState<OpenTripPage> = ReadState(),
    val openTrip: ReadState<OpenTrip> = ReadState(),
    val applicationStatusTripId: String? = null,
    val openTripAccess: ReadState<TravelerTrip> = ReadState(),
    val openTripStops: ReadState<OpenTripStopPage> = ReadState(),
    val applicationOffers: ReadState<OpenTripPage> = ReadState(),
    val applications: ReadState<TripApplicationPage> = ReadState(),
    val applicationsForOrganizer: Boolean = false,
    val application: ReadState<TripApplication> = ReadState(),
    val applicationEditor: ApplicationEditor = ApplicationEditor(),
    val applicationDraft: ReadState<String?> = ReadState(),
    val notice: ReadState<TripOutcomeNotice> = ReadState(),
    val notifications: ReadState<NotificationPage> = ReadState(),
    val notification: ReadState<TravelerNotification> = ReadState(),
    val invitationLink: ReadState<InvitationReader> = ReadState(),
    val ownerModeration: ReadState<List<OwnerModerationAction>> = ReadState(),
    val appealDraft: ModerationAppealDraft? = null,
    val appealReceiptId: String? = null,
    val notificationAppending: Boolean = false,
    val noticeDocument: ReadState<LegalDocument> = ReadState(),
    val legal: ReadState<List<LegalDocument>> = ReadState(),
    val references: ReadState<RegistrationReferences> = ReadState(),
    val busy: Boolean = false,
    val foregroundWrite: ForegroundWrite? = null,
    val submittingWrite: Boolean = false,
    val visitActionDay: Int? = null,
    val sessionExpiry: SessionExpiry? = null,
    val passwordLogin: PasswordLoginPhase = PasswordLoginPhase.IDLE,
    val writeFailure: ReadFailure? = null,
    val unknownOutcome: Boolean = false,
    val tripMutationRecovery: TripMutationRecoveryState = TripMutationRecoveryState(),
    val itineraryMutationRecovery: ItineraryMutationRecoveryState = ItineraryMutationRecoveryState(),
    val questGroupMutationRecovery: QuestGroupMutationRecoveryState = QuestGroupMutationRecoveryState(),
    val writeFailureJournal: MutationJournal? = null,
    val feedback: SpotAdded? = null,
    val confirmedPublication: ConfirmedPublication? = null,
    val saved: Boolean = false,
    val query: String = "",
    val tripTimezone: String? = null,
    val tripRecovery: ReadState<TripCreationRecovery> = ReadState(),
    val tripFormBanner: TravelerImage? = null,
    val tripAction: TripActionState? = null,
    val media: ReadState<CoverProcessing?> = ReadState(),
    val mediaPartial: Boolean = false,
    val stopCards: Map<String, CatalogEntry> = emptyMap(),
    val registrationDocument: String? = null,
    val verificationEmail: String = "",
    val verificationRetryAt: Long = 0,
    val verificationResent: Boolean = false,
    val verificationStep: VerificationStep = VerificationStep.INPUT,
    val unread: ReadState<Int> = ReadState(),
    val notificationClass: NotificationClass? = null,
    val pendingPublication: ReadState<ItineraryPublicationReview?> = ReadState(),
    val communityTab: Int = 0,
    val followingFromProfile: Boolean = false,
    val publicPlans: ReadState<PublicFeedPage> = ReadState(),
    val publicPlan: ReadState<PublicItinerarySnapshot> = ReadState(),
    val publicProfile: ReadState<TravelerPublicProfile> = ReadState(),
    val publicProgress: ReadState<PublicProfileProgress> = ReadState(),
    val publicBadges: ReadState<PublicAchievementPage<PublicProfileBadge>> = ReadState(),
    val profilePlans: ReadState<PublicGalleryPage<PublicItinerarySummary>> = ReadState(),
    val profileSpots: ReadState<PublicGalleryPage<CatalogEntry>> = ReadState(),
    val savedSpots: ReadState<SavedSpotPage> = ReadState(),
    val savedSpotsChanged: Boolean = false,
    val isSpotSaved: ReadState<Boolean> = ReadState(),
    val spotSaveReview: SpotSaveReview? = null,
    val publicPage: Int = 1,
    val publicCanRequestNext: Boolean = true,
    val groupChoices: ReadState<QuestCatalogPage> = ReadState(),
    val groupArchiveId: String? = null,
    val groupHistory: ReadState<QuestGroupBatch<QuestGroupHistoryItem>> = ReadState(),
    val groupInboxPreview: ReadState<QuestGroupBatch<QuestGroupInvitation>> = ReadState(),
    val groups: ReadState<QuestGroupBatch<QuestGroup>> = ReadState(),
    val group: ReadState<QuestGroup> = ReadState(),
    val groupManagementDraft: QuestGroupManagementDraft = QuestGroupManagementDraft(),
    val groupMembers: ReadState<QuestGroupBatch<QuestGroupMember>> = ReadState(),
    val groupInvitations: ReadState<QuestGroupBatch<QuestGroupInvitation>> = ReadState(),
    val groupInvitationsAppending: Boolean = false,
    val groupInvitationsAppendFailure: ReadFailure? = null,
    val groupInvitationsScrollIndex: Int = 0,
    val groupInvitationsScrollOffset: Int = 0,
    val groupInvitation: ReadState<QuestGroupInvitation> = ReadState(),
) {
    val route get() = stack.last()
    val ownOpenTrip get() = trip.value?.takeIf {
        identity.signedIn && route.destination == Destination.TRIP && route.extra.isEmpty() && it.id == route.id &&
            !trip.loading && trip.failure == null && it.role == TripCallerRole.ORGANIZER &&
            it.capabilities?.visibility == TripVisibility.PUBLIC
    }
    val confirmingOpenCancellation get() = tripAction?.phase == TripActionPhase.CONFIRM &&
        tripAction.kind == TripActionKind.CANCEL && route.destination == Destination.TRIP &&
        identity.signedIn && !trip.loading && trip.failure == null && trip.value?.let {
            it.id == route.id && it.status == TripStatus.ACTIVE && it.role == TripCallerRole.ORGANIZER &&
                it.capabilities?.visibility == TripVisibility.PUBLIC && it.name.isNotBlank()
        } == true
    val showOpenTripReceipt get() = ownOpenTrip?.let {
        it.id == createdOpenTripId && it.status == TripStatus.ACTIVE && !mediaPartial && media.failure == null
    } == true
    val tripCreationPanel get() = tripCreationPanels.lastOrNull()?.takeIf {
        route.destination == Destination.TRIP_FORM && route.extra != "edit" &&
            tripRecovery.value?.let { recovery -> recovery.draft == null && recovery.trip == null } == true
    }
    val discoveryKey get() = when (route.destination) {
        Destination.COMMUNITY -> "community:$communityTab"
        Destination.OPEN_TRIPS -> if (route.mapArea) "map-trips:${route.id}" else "open-trips:${route.id}"
        else -> null
    }
    val discoveryFilter get() = discoveryFilters[discoveryKey] ?: DiscoveryFilter(
        locationId = route.id.takeIf { route.destination == Destination.OPEN_TRIPS && it.isNotBlank() })
    // A private membership alone never establishes access to a public discussion.
    val discussionTrip: OpenTrip? get() = openTrip.value?.takeIf { offer ->
        !openTrip.loading && openTrip.failure == null && offer.id == route.id && when (route.destination) {
            Destination.APPLY -> route.extra != "form" && !applicationNeedsReload && applicationStatusTrip == null
            Destination.TRIP -> route.extra.isEmpty() && !trip.loading && trip.failure == null &&
                trip.value?.id == offer.id && trip.value.status == TripStatus.ACTIVE &&
                trip.value.capabilities?.visibility == TripVisibility.PUBLIC
            else -> false
        }
    }
    // Only a fresh authenticated Trip response can bind the viewer to a pending invitation.
    val openTripInvitationId: String? get() {
        if (!identity.signedIn || route.destination != Destination.APPLY || route.extra == "form" ||
            openTrip.loading || openTrip.failure != null || openTrip.value?.id != route.id ||
            openTripAccess.loading || openTripAccess.failure != null) return null
        return openTripAccess.value?.takeIf {
            it.id == route.id && it.role == TripCallerRole.INVITEE && it.status == TripStatus.ACTIVE &&
                (route.recipientInvitationId == null || (it.invitationId == route.recipientInvitationId &&
                    it.capabilities?.visibility == TripVisibility.PUBLIC && openTrip.value.viewer == OpenTripViewer.VISITOR))
        }?.invitationId?.takeIf(String::isNotBlank)
    }
    // Only the current visitor projection can establish absence of an application for this trip.
    val tripWithoutApplication get() = openTrip.value?.takeIf {
        identity.signedIn && route.destination == Destination.APPLY && route.extra != "form" && it.id == route.id &&
            it.viewer == OpenTripViewer.VISITOR && !openTrip.loading && openTrip.failure == null &&
            !openTripAccess.loading && openTripInvitationId == null && it.applicationId == null &&
            it.applicationStatus == null && (it.canApply || it.applyUnavailableReason in setOf(
                "registration_not_open", "registration_closed", "full", "schedule_ended", "trip_closed", "trip_unavailable"))
    }
    val applicationStatusTrip get() = tripWithoutApplication?.takeIf { it.id == applicationStatusTripId }
    val noApplicants get() = route.destination == Destination.TRIP_APPLICATIONS &&
        !applications.loading && applications.failure == null &&
        applications.value?.let { it.items.isEmpty() && it.nextCursor == null } == true
    val pastApplication get() = application.value?.takeIf {
        route.destination == Destination.APPLICATION && it.id == route.id && !it.currentMember &&
            it.viewer == TripApplicationViewer.APPLICANT && !application.loading && application.failure == null &&
            it.status in setOf(TripApplicationStatus.REJECTED, TripApplicationStatus.WITHDRAWN)
    }
    val applicationTrip get() = openTrip.value?.takeIf {
        it.id == application.value?.tripId && !openTrip.loading && openTrip.failure == null
    }
    /** Only the pending request's current organizer can supply the compact review context. */
    val organizerReviewTrip get() = trip.value?.takeIf { current ->
        val item = application.value
        identity.signedIn && route.destination == Destination.APPLICATION && item != null && item.id == route.id &&
            item.viewer == TripApplicationViewer.ORGANIZER && item.status == TripApplicationStatus.PENDING &&
            !applicationNeedsReload && !application.loading && application.failure == null &&
            !trip.loading && trip.failure == null && current.id == item.tripId &&
            current.role == TripCallerRole.ORGANIZER && current.status == TripStatus.ACTIVE
    }
    // A private invitation receipt is available only after a confirmed leave from its member view.
    val leftInvitedTrip get() = trip.value?.takeIf {
        identity.signedIn && route.destination == Destination.TRIP && route.tripArrival == TripArrival.ACCEPTED_SUMMARY &&
            tripAction?.kind == TripActionKind.LEAVE && tripAction.phase == TripActionPhase.SUCCESS &&
            !trip.loading && trip.failure == null && route.id == it.id && it.role == TripCallerRole.PARTICIPANT &&
            it.capabilities?.visibility == TripVisibility.PRIVATE
    }
    val approvedMembership get() = application.value?.takeIf {
        identity.signedIn && route.destination == Destination.APPLICATION && it.id == route.id &&
            !application.loading && application.failure == null && !applicationNeedsReload &&
            it.viewer == TripApplicationViewer.APPLICANT && it.status == TripApplicationStatus.APPROVED &&
            it.tripStatus == TripStatus.ACTIVE && it.currentMember && it.tripId.isNotBlank()
    }
    val applicationParticipant get() = trip.value?.takeIf {
        !trip.loading && trip.failure == null && it.id == approvedMembership?.tripId &&
            it.status == TripStatus.ACTIVE && it.role == TripCallerRole.PARTICIPANT
    }

    // The detail endpoint can omit the list-only preview. Never reuse it across revisions.
    fun visibleRoutePreview(detail: OpenTrip): OpenTripRoutePreview? = detail.routePreview ?:
        openTrips.value?.items?.firstOrNull {
            !openTrips.loading && openTrips.failure == null && detail.updatedAt != null &&
                it.id == detail.id && it.updatedAt == detail.updatedAt && it.startsOn == detail.startsOn &&
                it.endsOn == detail.endsOn && it.timezone == detail.timezone
        }?.routePreview
    val showApplicationReceipt get() = saved || (pastApplication?.status == TripApplicationStatus.REJECTED && applicationTrip == null)
    val verificationResendFailed: Boolean get() =
        route.destination == Destination.VERIFY && verificationStep == VerificationStep.RESEND &&
            verificationEmail.contains('@') && writeFailure?.let { it.status == 0 || it.status in 500..599 } == true

    val pendingOwnApplication get() = route.destination == Destination.APPLICATION && application.value?.let {
        it.id == route.id && it.viewer == TripApplicationViewer.APPLICANT && it.status == TripApplicationStatus.PENDING && !it.currentMember
    } == true
    val applicationCatalogIndex: Int? get() {
        if (!pendingOwnApplication) return null
        val tripId = application.value?.tripId ?: return null
        val previous = stack.dropLast(1)
        val origin = previous.dropLastWhile { it.destination == Destination.APPLY && it.id == tripId }
        if (origin.size == previous.size) return null
        val catalog = origin.lastOrNull() ?: return null
        return origin.lastIndex.takeIf { catalog.destination == Destination.OPEN_TRIPS ||
            catalog.destination == Destination.COMMUNITY && communityTab == 1 }
    }
    /** Show a receipt only for a confirmed submission in this visit, never on an inbox read. */
    val submittedAppeal: TravelerAppeal? get() {
        val id = appealReceiptId?.takeIf(String::isNotBlank) ?: return null
        if (!ownerModerationVisible || !identity.signedIn) return null
        val action = ownerModeration.value?.singleOrNull { it.appeal?.id == id } ?: return null
        return action.appeal?.takeIf { it.actionId == action.id &&
            (it.status == AppealStatus.SUBMITTED || it.status == AppealStatus.UNDER_REVIEW) }
    }
    val ownerModerationVisible get() = route.destination == Destination.OWNER_MODERATION &&
        ownerModeration.value?.isNotEmpty() == true && !ownerModeration.loading && ownerModeration.failure == null
    val managesCurrentQuestGroup get() = identity.signedIn && route.destination == Destination.QUEST_GROUP &&
        group.value?.let { it.id == route.id && it.available && !group.loading && group.failure == null &&
            !profile.loading && profile.failure == null && profile.value?.profileId == it.managerProfileId } == true
    val showIntro get() = identityRestored && intro?.completed == false && !identity.signedIn
    // This is the signed-out entry page, never a route back to a previous account.
    val canInviteTraveler: Boolean get() = identity.signedIn && route.destination == Destination.INVITATIONS &&
        route.id.isNotBlank() && !trip.loading && trip.failure == null &&
        trip.value?.let { it.id == route.id && it.role == TripCallerRole.ORGANIZER &&
            it.status == TripStatus.ACTIVE && it.capabilities?.canInvite == true } == true
    val inviteUsername: String? get() = if (canInviteTraveler)
        inviteRecipient?.trim()?.removePrefix("@")?.takeIf {
            com.floopel.feature.traveler.presentation.account.accountUsernamePattern.matches(it)
        } else null
    val choosingTransferTarget: Boolean get() = identity.signedIn && route.destination == Destination.MEMBERS &&
        route.extra == "transfer" && tripAction == null && members.value != null &&
        !trip.loading && trip.failure == null && !members.loading && members.failure == null &&
        trip.value?.let { it.id == route.id && it.role == TripCallerRole.ORGANIZER && it.status == TripStatus.ACTIVE } == true
    val noTransferTarget: Boolean get() = choosingTransferTarget &&
        members.value?.none { it.active && it.role == TripRole.PARTICIPANT } == true
    val loginRejected get() = route.destination == Destination.LOGIN && passwordLogin == PasswordLoginPhase.REJECTED
    val passwordChanged get() = !identity.signedIn && route.destination == Destination.LOGIN &&
        passwordLogin == PasswordLoginPhase.PASSWORD_CHANGED
    val canGoBack get() = route.groupChange != null || sessionExpiry != null || passwordChanged || loginRejected || applicationStatusTrip != null || stack.size > 1 || identity.signedIn && tab != Destination.HOME
    /** Unknown/loading/failed content is distinct from an authoritative, empty itinerary. */
    /** Report previews are available only to a confirmed reader of the current publication. */
    // The public response and its source must both identify this owner's publication.
    // Deep links, stale reads and another traveler's page retain the standard reader.
    val ownerPublicationView: PublicationView? get() {
        val view = route.publicationView ?: return null
        val source = stack.getOrNull(stack.lastIndex - 1) ?: return null
        val plan = publicPlan.value ?: return null
        val username = profile.value?.username?.takeIf(String::isNotBlank) ?: return null
        return view.takeIf {
            identity.signedIn && route.destination == Destination.PUBLIC_PLAN &&
                source.destination == Destination.PUBLICATION && source.id.isNotBlank() && source.id == plan.id &&
                route.id.isNotBlank() && route.id == plan.slug && username.equals(plan.ownerUsername, ignoreCase = true) &&
                !profile.loading && profile.failure == null && !publicPlan.loading && publicPlan.failure == null
        }
    }

    val confirmedShareVersion: Int? get() {
        if (ownerPublicationView != PublicationView.VERSION) return null
        val plan = publicPlan.value ?: return null
        val expected = route.publicationReference ?: return null
        return plan.version.takeIf { it > 0 && it == expected.version && expected.id.isNotBlank() &&
            expected.id == plan.publicationId }
    }

    /** A reader opened from the owner's public itinerary grid can return to that same profile. */
    val openedFromOwnPublicProfile: Boolean get() {
        val source = stack.getOrNull(stack.lastIndex - 1) ?: return false
        val plan = publicPlan.value ?: return false
        val viewer = profile.value?.username?.takeIf(String::isNotBlank) ?: return false
        return identity.signedIn && source.destination == Destination.PUBLIC_PROFILE && source.extra.isEmpty() &&
            source.id.equals(viewer, ignoreCase = true) && viewer.equals(plan.ownerUsername, ignoreCase = true) &&
            route.destination == Destination.PUBLIC_PLAN && route.id.isNotBlank() && route.id == plan.slug &&
            !profile.loading && profile.failure == null && !publicPlan.loading && publicPlan.failure == null
    }

    val canRequestPublicReport: Boolean get() {
        val plan = publicPlan.value ?: return false
        val viewer = profile.value?.username?.takeIf { it.isNotBlank() } ?: return false
        return identity.signedIn && route.destination == Destination.PUBLIC_PLAN &&
            (route.id == plan.slug || route.id == plan.id) && !profile.loading && profile.failure == null &&
            !publicPlan.loading && publicPlan.failure == null && !viewer.equals(plan.ownerUsername, ignoreCase = true)
    }

    /** Local owner-only projection. Never write private saves into the public profile or cover. */
    val viewingOwnPublicProfile: Boolean get() = identityRestored && identity.signedIn &&
        route.destination == Destination.PUBLIC_PROFILE && route.extra in setOf("", "spots") && route.id.isNotBlank() &&
        !profile.loading && profile.failure == null && profile.value?.username == route.id &&
        !publicProfile.loading && publicProfile.failure == null && publicProfile.value?.username == route.id &&
        profileSpots.failure?.status !in setOf(401, 403, 404)

    val viewingOwnSpots: Boolean get() = viewingOwnPublicProfile && route.extra == "spots"

    val hiddenPublication: Boolean get() = route.destination == Destination.PUBLICATION &&
        !distribution.loading && distribution.failure == null &&
        distribution.value?.let { it.id == route.id && it.distributionStatus == "moderation_hidden" } == true &&
        !pendingPublication.loading && pendingPublication.failure == null && pendingPublication.value == null
    val publicationDecision: OwnerModerationAction? get() {
        if (!hiddenPublication || !identity.signedIn || ownerModeration.loading || ownerModeration.failure != null) return null
        return ownerModeration.value?.currentHideFor(route.id)
    }
    val publicationConflict: Boolean get() = route.destination == Destination.PUBLICATION &&
        writeFailure?.publicationConflict == true && !unknownOutcome && pendingPublication.value == null
    val managingPublication: Boolean get() = route.destination == Destination.PUBLICATION &&
        distribution.value?.let { it.id == route.id && it.visibility == "public" } == true &&
        pendingPublication.value == null && (route.extra.isBlank() || route.extra == "check-moderation" || saved)
    /** A writer can compare the active publication only after a successful read for this exact draft. */
    val previousPublicationSlug: String? get() {
        if (route.destination != Destination.PUBLICATION || !identity.signedIn || managingPublication ||
            publicationConflict || unknownOutcome || pendingPublication.value != null || pendingPublication.loading ||
            pendingPublication.failure != null || distribution.loading || distribution.failure != null ||
            itinerary.loading || itinerary.failure != null) return null
        val draft = itinerary.value ?: return null
        if (!draft.stopsLoaded || !draft.itinerary.isOwner || draft.itinerary.id != route.id) return null
        return distribution.value?.takeIf { it.id == route.id && it.visibility == "public" &&
            it.distributionStatus == "active" && it.unpublishedChanges }?.publicSlug?.takeIf { it.isNotBlank() }
    }
    val publicationHasSpots: Boolean? get() = itinerary.value
        ?.takeIf { !itinerary.loading && itinerary.failure == null && it.stopsLoaded &&
            it.itinerary.id == route.id && it.itinerary.id == distribution.value?.id }
        ?.stops?.isNotEmpty()
}

internal fun <T> ReadState<T>.result(result: CatalogResult<T>, now: Long): ReadState<T> = when (result) {
    is CatalogResult.Ready -> ReadState(result.value)
    is CatalogResult.HttpError -> copy(value = value.takeUnless { result.status in setOf(401, 403, 404) }, loading = false, failure = ReadFailure(result.status, result.code,
        now + (result.retryAfterSeconds ?: 0) * 1000, result.fieldIssues))
    is CatalogResult.Maintenance -> copy(loading = false, failure = ReadFailure(503, retryAtMillis = now + (result.retryAfterSeconds ?: 0) * 1000))
    CatalogResult.InvalidResponse -> copy(loading = false, failure = ReadFailure(502))
    CatalogResult.NetworkError -> copy(loading = false, failure = ReadFailure())
}
