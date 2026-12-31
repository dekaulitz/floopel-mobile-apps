package com.floopel.traveler

import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import com.floopel.feature.traveler.testing.TravelerFigmaFixture
import kotlin.time.Instant

/** In-memory server projection for the isolated Android tests. No transport, device registration or push. */
internal class FriendFixture(private val localImage: (String) -> String?) : TravelerFriendRepository {
    val fixture = TravelerFigmaFixture(listOfNotNull(localImage("taman"), localImage("malioboro")))
    val base = fixture.runtime
    val ayu = FriendAccount("ayu", "ayulestari", "Ayu Lestari", localImage("storyAyu"))
    val dimas = FriendAccount("dimas", "dimasaruna", "Dimas Aruna", localImage("storyDimas"))
    val bayu = FriendAccount("bayu", "bayuaji", "Bayu Aji", localImage("storyBayu"))
    val sita = FriendAccount("sita", "sitalaras", "Sita Laras", localImage("storySita"))
    val intan = FriendAccount("intan", "intandewi", "Intan Dewi", localImage("storyIntan"))
    val rani = FriendAccount("rani", "raniputri", "Rani Putri", localImage("storyRani"))
    private val fajar = FriendAccount("fajar", "fajarwibowo", "Fajar Wibowo", localImage("storyFajar"))
    private val people = listOf(ayu, dimas, bayu, sita, intan, rani, fajar)
    private val incoming = mutableListOf(FollowRow("request-1", rani, "5 mnt"), FollowRow("request-2", fajar, "1 jam"),
        FollowRow("request-3", intan, "20 jam"))
    private val outgoing = mutableListOf(FollowRow("sent-1", fajar))
    private val following = mutableListOf(ayu, dimas, bayu, sita, intan)
    private val followers = mutableListOf(ayu, dimas, bayu, sita)
    private val blocked = mutableListOf<FollowRow>()
    private val suspended = mutableListOf(FollowRow("suspended-1", null, suspendedIncoming = true),
        FollowRow("suspended-2", null, suspendedIncoming = false))
    private val muted = mutableSetOf<String>()
    val seen = mutableSetOf<String>()
    val storyReads = mutableListOf<String>()
    var beforeStoryRead: suspend (String) -> Unit = {}
    var beforeAuthors: suspend () -> Unit = {}
    var beforePeople: suspend () -> Unit = {}
    var beforeSummary: suspend () -> Unit = {}
    var beforeRelation: suspend () -> Unit = {}
    val operations = mutableListOf<FriendAction>()
    var publicFollowers: Int? = 128
    var profileUnavailable = false
    fun withdrawIncoming(id: String) {
        check(incoming.removeAll { it.id == id })
    }
    var profileReads = 0
    val settingsWrites = mutableListOf<TravelerSettings>()
    private val settings = object : TravelerSettingsRepository {
        private var prefs = TravelerSettings(true, false, true, true, true)
        override suspend fun load() = CatalogResult.Ready(prefs)
        override suspend fun save(settings: TravelerSettings): CatalogResult<TravelerSettings> {
            settingsWrites += settings
            prefs = prefs.copy(profileDiscoverable = settings.profileDiscoverable ?: prefs.profileDiscoverable,
                tripUpdates = settings.tripUpdates ?: prefs.tripUpdates)
            return CatalogResult.Ready(prefs)
        }
    }
    var relationUnavailable = false
    val relationReads = mutableListOf<String>()
    val pushes = mutableListOf<FriendPush>()
    var prefs = FriendPush(true, true, false, true)
    var revoked = false
    var noContent = false
    var previewOffline = false
    var registrationOpen = false
    var onlyPlans = false
    var pageSize: Int = 20
    val feedRequests = mutableListOf<Pair<FeedKind?, String?>>()
    var feedAuthorName: String? = null
    var publicPublication: PublicItinerarySummary? = null
    val withdrawn = mutableSetOf<String>()
    var withdrawOnView: String? = null
    fun clearFollowing() = following.clear()
    private fun post(i: Int, author: FriendAccount, title: String, cover: String, place: String, trip: Boolean = false) =
        FriendPost("publication-$i", if (trip) FeedKind.OPEN_TRIP else FeedKind.ITINERARY, author,
            if (trip) "00000000-0000-4000-8000-00000000310$i" else "public-$i", title, Instant.fromEpochSeconds(1_800_000_000L - i * 3600),
            place,
            if (trip) "3 kursi tersisa" else "4 Spot",
            if (trip) "Pendaftaran dibuka" else "2 hari",
            if (trip) "Jalan pagi mengelilingi kompleks candi dan berburu foto bersama."
            else "Menyusuri gang kecil di sekitar keraton, lalu menikmati sore di pesisir selatan.", localImage(cover),
            tripDate = if (trip) "2027-01-16" else null)
    var all = listOf(
        post(1, ayu, "Dari gang kota ke pesisir", "parangtritis", "Jogja & Bantul"),
        post(2, dimas, "Pagi di Candi Prambanan", "prambanan", "Sleman, Yogyakarta", true),
        post(3, bayu, "Jalan kaki di jantung Jogja", "malioboro", "Kota Yogyakarta"),
        post(4, ayu, "Akhir pekan di Borobudur", "borobudur", "Magelang", true),
        post(5, sita, "Menjelajah Taman Sari", "taman", "Kraton"),
        post(6, intan, "Lorong di Sumur Gumuling", "gumuling", "Kraton"),
    )
    private fun visible() = if (noContent || revoked) emptyList() else all.filter {
        it.publicationId !in withdrawn && it.author in following && (!onlyPlans || it.kind == FeedKind.ITINERARY)
    }
        .map { post ->
            val item = post.copy(seen = post.publicationId in seen)
            if (post == all[3] && !registrationOpen)
                item.copy(details = "Buka 12/01/2027 09:00 WIB", badge = "Belum dibuka")
            else item
        }
    override suspend fun totals(): CatalogResult<FollowStats> {
        beforeSummary()
        return CatalogResult.Ready(FollowStats(124 + followers.size, following.size, incoming.size, outgoing.size))
    }
    override suspend fun relation(username: String): CatalogResult<PublicFollow> {
        beforeRelation()
        relationReads += username
        if (relationUnavailable) return CatalogResult.HttpError(503)
        val p = people.singleOrNull { it.username == username } ?: return CatalogResult.HttpError(404)
        val pending = outgoing.find { it.person == p }
        val state = when {
            p in following -> FollowState.FOLLOWING
            pending != null -> FollowState.PENDING
            else -> FollowState.NONE
        }
        return CatalogResult.Ready(PublicFollow(p, null, state, p.id in muted,
            if (p in following) "follow-${p.id}" else pending?.id,
            incoming = incoming.singleOrNull { it.person == p }?.let { FollowDirection(it.id, FollowState.PENDING) }))
    }
    override suspend fun people(list: FriendList, cursor: String?) = CatalogResult.Ready(FriendPage(when (list) {
        FriendList.INCOMING -> incoming.toList()
        FriendList.SENT -> outgoing.toList()
        FriendList.FOLLOWERS -> followers.map { FollowRow("in-${it.id}", it) }
        FriendList.FOLLOWING -> following.map { FollowRow("follow-${it.id}", it) }
        FriendList.BLOCKED -> blocked.toList()
        FriendList.SUSPENDED -> suspended.toList()
        else -> emptyList()
    })).also { beforePeople() }
    override suspend fun change(person: FriendAccount?, relationId: String?, action: FriendAction, operation: String): CatalogResult<Unit> {
        if (person == null) {
            val row = suspended.single { it.id == relationId }
            check(action == if (row.suspendedIncoming == true) FriendAction.REMOVE else FriendAction.UNFOLLOW)
            suspended.remove(row)
            operations += action
            return CatalogResult.Ready(Unit)
        }
        val personId = person.id
        check(person in people)
        operations += action
        when (action) {
            FriendAction.REQUEST -> outgoing += FollowRow("back-$personId", person)
            FriendAction.APPROVE, FriendAction.DECLINE -> {
                check(incoming.removeAll { it.id == relationId && it.person == person })
                if (action == FriendAction.APPROVE) followers += person
            }
            FriendAction.CANCEL -> check(outgoing.removeAll { it.id == relationId && it.person == person })
            FriendAction.UNFOLLOW -> following.remove(person)
            FriendAction.REMOVE -> followers.remove(person)
            FriendAction.BLOCK -> {
                check(incoming.removeAll { it.id == relationId } || followers.remove(person))
                blocked += FollowRow(requireNotNull(relationId), person)
            }
            FriendAction.UNBLOCK -> check(blocked.removeAll { it.id == relationId })
            FriendAction.MUTE -> muted.add(personId)
            FriendAction.UNMUTE -> muted.remove(personId)
        }
        return CatalogResult.Ready(Unit)
    }
    override suspend fun feed(kind: FeedKind?, cursor: String?, limit: Int): CatalogResult<FriendPage<FriendPost>> {
        feedRequests += kind to cursor
        if (limit == 3 && previewOffline) return CatalogResult.NetworkError
        val matching = visible().filter { kind == null || it.kind == kind }
        val start = cursor?.removePrefix("next-")?.toInt() ?: 0
        val items = matching.drop(start).take(if (limit == 3) limit else minOf(pageSize, limit)).map { post ->
            val name = feedAuthorName
            if (name != null && post.author == ayu) post.copy(author = ayu.copy(name = name)) else post
        }
        val end = start + items.size
        return CatalogResult.Ready(FriendPage(items, if (end < matching.size) "next-$end" else null))
    }
    override suspend fun storyAuthors(cursor: String?): CatalogResult<FriendPage<StoryAuthor>> {
        beforeAuthors()
        return CatalogResult.Ready(FriendPage(visible().groupBy { it.author.id }.values.map { group ->
            StoryAuthor(group.first().author, group.size, group.any { !it.seen }, group.maxOf { it.publishedAt })
        }))
    }
    override suspend fun storyItems(authorRef: String, cursor: String?): CatalogResult<FriendPage<FriendPost>> {
        storyReads += authorRef
        beforeStoryRead(authorRef)
        val items = visible().filter { it.author.id == authorRef }
        return if (items.isEmpty()) CatalogResult.HttpError(404) else CatalogResult.Ready(FriendPage(items))
    }
    override suspend fun seen(kind: FeedKind, publicationId: String): CatalogResult<Unit> {
        if (publicationId == withdrawOnView) {
            withdrawn += publicationId
            return CatalogResult.HttpError(404)
        }
        check(visible().any { it.kind == kind && it.publicationId == publicationId })
        seen += publicationId
        return CatalogResult.Ready(Unit)
    }
    override suspend fun preferences() = CatalogResult.Ready(prefs)
    override suspend fun savePreferences(push: FriendPush, operation: String): CatalogResult<Unit> {
        pushes += push
        prefs = push
        return CatalogResult.Ready(Unit)
    }
    private val events = listOf(
        FriendNotice(FriendEvent.REQUEST, "Rani Putri dan 2 lainnya", "request-1", rani.avatar),
        FriendNotice(FriendEvent.APPROVED, "Ayu menerima permintaanmu", ayu.username, ayu.avatar),
        FriendNotice(FriendEvent.TRIP, all[1].title, all[1].destination),
        FriendNotice(FriendEvent.ITINERARY, all[0].title, all[0].destination, ayu.avatar)
    ).mapIndexed { index, event ->
        fixture.unread.copy(id = "notice-$index", kind = "test-friend", targetUrl = null, friend = event,
            readAt = if (index == 3) Instant.fromEpochSeconds(1800000010L) else null,
            title = listOf("Permintaan mengikuti", "Permintaan disetujui", "Pendaftaran Open Trip dibuka", "Itinerary publik baru")[index])
    }
    private val inbox = object : TravelerNotificationRepository by base.notifications {
        override suspend fun unreadNotifications() = CatalogResult.Ready(events.count { it.readAt == null })
        override suspend fun notifications(page: Int, classification: NotificationClass?, locale: String) =
            CatalogResult.Ready(NotificationPage(events, 1, 20, events.size, 1))
        override suspend fun notification(id: String, locale: String): CatalogResult<TravelerNotification> =
            if (revoked) CatalogResult.HttpError(404) else CatalogResult.Ready(events.single { it.id == id })
    }
    private val trips = object : TravelerTripRepository by base.trips {
        override suspend fun openTrip(id: String): CatalogResult<OpenTrip> {
            val post = visible().singleOrNull { it.kind == FeedKind.OPEN_TRIP && it.destination == id }
                ?: return CatalogResult.HttpError(404)
            val open = post.destination != all[3].destination || registrationOpen
            return CatalogResult.Ready(fixture.base.openTrip.copy(id = post.destination, name = post.title,
                startsOn = "2027-01-16", endsOn = "2027-01-16", canApply = open,
                registrationOpensAt = Instant.parse(if (post.destination == all[3].destination) "2027-01-12T02:00:00Z" else "2027-01-01T02:00:00Z"),
                registrationClosesAt = Instant.parse("2027-01-15T10:00:00Z"),
                applyUnavailableReason = if (open) null else "registration_not_open",
                banner = post.cover?.let { CatalogPhoto(it, post.title) },
                organizer = OpenTripOrganizer(post.author.id, post.author.username, post.author.name)))
        }
    }
    private val public = object : TravelerPublicRepository by base.publicContent {
        override suspend fun searchItineraries(query: String, locationId: String?, page: Int, filter: FeedFilter): CatalogResult<PublicFeedPage> {
            val sample = publicPublication ?: return base.publicContent.searchItineraries(query, locationId, page, filter)
            return CatalogResult.Ready(PublicFeedPage(listOf(sample), 1, 1))
        }
        override suspend fun profile(username: String): CatalogResult<TravelerPublicProfile> {
            profileReads++
            if (profileUnavailable) return CatalogResult.HttpError(404)
            val p = people.singleOrNull { it.username == username } ?: return when (val result = base.publicContent.profile(username)) {
                is CatalogResult.Ready -> CatalogResult.Ready(result.value.copy(followers = publicFollowers))
                else -> result
            }
            return CatalogResult.Ready(TravelerPublicProfile(username, p.name, p.avatar,
                "Aku suka memotret bangunan tua dan mencatat rute sehari di sekitar Jogja.", 2026, 4, null, null, 3, true, publicFollowers))
        }
        override suspend fun profileItineraries(username: String, page: Int): CatalogResult<PublicGalleryPage<PublicItinerarySummary>> {
            val items = all.filter { it.kind == FeedKind.ITINERARY && it.author.username == username }
                .map { fixture.base.publicPlan.copy(slug = it.destination, ownerUsername = username, title = it.title, coverUrl = it.cover) }
            return CatalogResult.Ready(PublicGalleryPage(items, 1, items.size, 1))
        }
        override suspend fun itinerary(slug: String): CatalogResult<PublicItinerarySnapshot> {
            val post = visible().singleOrNull { it.destination == slug } ?: return CatalogResult.HttpError(404)
            return CatalogResult.Ready(fixture.base.publicSnapshot.copy(slug = slug, title = post.title, coverUrl = post.cover,
                ownerUsername = post.author.username, ownerDisplayName = post.author.name, publicationId = post.publicationId))
        }
    }
    fun runtime(enabled: Boolean = true, onlyRelations: Boolean = false, feedOnly: Boolean = false): com.floopel.feature.traveler.TravelerRuntime {
        fixture.profileResult = CatalogResult.Ready(PersonalProfile("Nara", "Putri", "narajalan", "ID"))
        fixture.base.identityState.value = fixture.base.identityState.value.copy(passport =
            TravelerPassport(0, 1, "Explorer", emptyList(), listOf(
                QuestRunning("part-1", "Jejak Kota", "active", 1, 2,
                    mapOf("a" to "completed", "b" to "available"), executionStatus = "available")
            )))
        return com.floopel.feature.traveler.TravelerRuntime(base.identity, base.catalog, base.itineraries,
            base.distribution, trips, inbox, base.account, base.legal, base.registration, public,
            base.savedSpots, base.questGroups, base.newOperationKey, base.startup, settings = settings, friends = when {
                !enabled -> null
                onlyRelations -> object : TravelerFollowRepository by this {}
                feedOnly -> object : TravelerFeedRepository by this {}
                else -> this
            })
    }
}
