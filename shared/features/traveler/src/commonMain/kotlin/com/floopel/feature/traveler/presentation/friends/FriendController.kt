package com.floopel.feature.traveler.presentation.friends

import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerFriendRepository
import com.floopel.feature.traveler.domain.repository.TravelerFeedRepository
import com.floopel.feature.traveler.domain.repository.TravelerFollowRepository
import com.floopel.feature.traveler.presentation.Destination
import com.floopel.feature.traveler.presentation.TravelerState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

internal const val FollowingTab = 3
internal data class FriendSource(
    val owner: Long, val destination: Destination, val username: String = "", val list: FriendList? = null,
)

internal fun TravelerState.friendSource(): FriendSource? {
    if (!identity.signedIn || !identityRestored || showIntro) return null
    val source = FriendSource(identity.generation, route.destination)
    return when (route.destination) {
        Destination.PROFILE, Destination.HOME -> source
        Destination.NOTIFICATION_DEVICE -> source.copy(list = FriendList.PREFERENCES).takeUnless { route.extra == "permission" }
        Destination.COMMUNITY -> source.takeIf { communityTab == FollowingTab }
        Destination.PUBLIC_PROFILE -> source.copy(username = route.id).takeIf {
            publicProfile.value?.username == route.id && !publicProfile.value.restricted && publicProfile.failure == null &&
                !publicProfile.loading && !profile.loading && profile.failure == null &&
                profile.value?.username?.equals(route.id, ignoreCase = true) == false && route.extra in setOf("", "spots")
        }
        Destination.FRIENDS -> source.copy(list = FriendList.entries.find { it.name == route.extra } ?: return null)
        else -> null
    }
}

internal data class FriendUi(
    val source: FriendSource? = null,
    val totals: FollowStats? = null,
    val public: PublicFollow? = null,
    val people: List<FollowRow> = emptyList(),
    val authors: List<StoryAuthor> = emptyList(),
    val posts: List<FriendPost> = emptyList(),
    val previewFailed: Boolean = false,
    val filter: FeedKind? = null,
    val next: String? = null,
    val preferences: FriendPush? = null,
    val loading: Boolean = false,
    val saving: Boolean = false,
    val failed: Boolean = false,
    val uncertain: Boolean = false,
    val saved: Boolean = false,
    val refused: Boolean = false,
    val unavailable: Boolean = false,
) {
    val locked get() = saving || loading || failed || uncertain || unavailable
}

internal fun orderedAuthors(rows: List<StoryAuthor>) =
    rows.associateBy { it.author.id }.values.sortedWith(
        compareByDescending<StoryAuthor> { it.unseen }.thenByDescending { it.latest }.thenByDescending { it.author.id })

/** One visible surface per session. Never reuse names, snapshots or pending actions across accounts. */
internal class FriendController(
    private val repository: TravelerFollowRepository,
    private val scope: CoroutineScope,
    private val generation: () -> Long,
    private val newKey: () -> String,
    private val refreshPublicCount: (String) -> Unit = {},
    private val now: () -> Instant = { Clock.System.now() },
) {
    private val activity = repository as? TravelerFeedRepository
    private val notifications = repository as? TravelerFriendRepository
    val notificationsAvailable get() = notifications != null
    val activityAvailable get() = activity != null
    private val mutable = MutableStateFlow(FriendUi())
    val state = mutable.asStateFlow()
    private var read: Job? = null
    private var writing: Long? = null
    private data class Command(val owner: Long, val action: FriendAction, val id: String, val username: String?)
    private val unconfirmed = mutableMapOf<Command, String>()
    private val limits = mutableMapOf<Pair<Long, String>, Instant>()
    private var serial = 0L
    private var renewedCursor = false
    private val consumedCursors = mutableSetOf<String>()
    private var selected: Pair<Long, FeedKind?>? = null
    data class Position(val viewer: Long, val filter: FeedKind?, val index: Int, val offset: Int, val size: Int)
    var returnPosition: Position? = null
    fun resetFilter() {
        selected = null
        returnPosition = null
    }
    val playback = activity?.let { feed ->
        StoryPlayback(feed, scope, generation, refreshHome = { viewer ->
            if (state.value.source == FriendSource(viewer, Destination.HOME)) load()
        }) { id, updated ->
            mutable.update { ui ->
                if (ui.source?.destination != Destination.HOME || ui.source.owner != generation()) ui
                else ui.copy(authors = orderedAuthors(ui.authors.mapNotNull {
                    if (it.author.id == id) updated else it
                }))
            }
        }
    }

    fun bind(source: FriendSource?, refresh: Boolean = false) {
        val owner = generation()
        limits.entries.removeAll { it.key.first != owner || it.value <= now() }
        if (returnPosition?.viewer != owner) returnPosition = null
        unconfirmed.keys.removeAll { it.owner != owner }
        if (source == null && state.value.source == null) playback?.detach()
        if (source == state.value.source && !refresh && (source == null || source.owner == owner)) return
        serial++
        read?.cancel()
        consumedCursors.clear()
        playback?.detach()
        val active = source?.takeIf {
            it.owner == owner && when {
                it.list == FriendList.PREFERENCES -> notificationsAvailable
                it.destination == Destination.HOME || it.destination == Destination.COMMUNITY -> activityAvailable
                else -> it.destination in setOf(Destination.PROFILE, Destination.PUBLIC_PROFILE, Destination.FRIENDS)
            }
        }
        mutable.value = FriendUi(source = active, filter = selected?.takeIf { it.first == active?.owner && active.destination == Destination.COMMUNITY }?.second,
            saving = active != null && writing == active.owner)
        if (active != null) load()
    }

    fun filter(kind: FeedKind?) {
        val ui = state.value
        if (ui.source?.destination != Destination.COMMUNITY || kind == ui.filter) return
        returnPosition = null
        selected = ui.source.owner to kind
        mutable.value = ui.copy(filter = kind, posts = emptyList(), next = null)
        load()
    }

    fun refreshVisible(source: FriendSource?): Job? {
        if (source == null || source != state.value.source || state.value.saving) return null
        bind(source, refresh = true)
        return read
    }

    fun retry() = load(append = state.value.next != null && state.value.failed)
    fun more() {
        if (!state.value.locked && state.value.next != null) load(append = true)
    }

    private fun load(append: Boolean = false, uncertain: Boolean = false, saved: Boolean = false, renew: Boolean = false) {
        val old = state.value
        val source = old.source ?: return
        if (generation() != source.owner) return
        val cursor = old.next.takeIf { append }
        if (!append) {
            consumedCursors.clear()
            renewedCursor = renew
        }
        val request = ++serial
        read?.cancel()
        val base = if (append) old else FriendUi(source, filter = old.filter, saving = old.saving,
            preferences = old.preferences.takeIf { uncertain || saved })
        mutable.value = base.copy(loading = true, failed = false, uncertain = uncertain, saved = saved)
        read = scope.launch {
            val result = try {
                when (source.destination) {
                    Destination.HOME -> {
                        val page = checkNotNull(activity).storyAuthors(cursor).required(cursor)
                        // A view may have been confirmed or revoked while pagination was in flight.
                        val existing = if (append) state.value.authors else emptyList()
                        // An overlapping page may still contain the old unread flag.
                        base.copy(authors = orderedAuthors((existing + page.items).distinctBy { it.author.id }),
                            next = page.next)
                    }
                    Destination.PROFILE -> {
                        val stats = repository.totals()
                        if (stats is CatalogResult.HttpError && stats.status in setOf(401, 403, 404)) throw AccessLost()
                        val totals = (stats as? CatalogResult.Ready)?.value
                        val preview = activity?.feed(null, null, limit = 3)
                        if (preview is CatalogResult.HttpError && preview.status in setOf(401, 403, 404)) throw AccessLost()
                        base.copy(totals = totals, failed = totals == null,
                            posts = (preview as? CatalogResult.Ready)?.value?.items.orEmpty().distinctBy { it.key }.take(3),
                            previewFailed = preview != null && preview !is CatalogResult.Ready)
                    }
                    Destination.PUBLIC_PROFILE -> {
                        val relation = repository.relation(source.username).required()
                        check(relation.person.username == source.username && (relation.followers == null || relation.followers >= 0))
                        val until = listOfNotNull(relation.retryAt, limits[source.owner to relation.person.id])
                            .maxOrNull()?.takeIf { it > now() }
                        base.copy(public = relation.copy(retryAt = until))
                    }
                    Destination.NOTIFICATION_DEVICE, Destination.FRIENDS -> when (val list = checkNotNull(source.list)) {
                        FriendList.PREFERENCES -> base.copy(preferences = checkNotNull(notifications).preferences().required())
                        else -> {
                            val totals = if (append) old.totals else repository.totals().required()
                            val page = repository.people(list, cursor).required()
                            base.copy(people = (base.people + page.items).associateBy { it.id }.values.toList(), totals = totals,
                                next = page.next?.takeIf { it.isNotBlank() && it != cursor })
                        }
                    }
                    Destination.COMMUNITY -> {
                        val page = checkNotNull(activity).feed(old.filter, cursor).required(cursor)
                        check(page.items.all { old.filter == null || it.kind == old.filter })
                        val totals = if (old.filter == null && page.items.isEmpty() && !append)
                            (repository.totals() as? CatalogResult.Ready)?.value else null
                        base.copy(posts = (base.posts + page.items).associateBy { it.key }.values.toList(), totals = totals,
                            next = page.next)
                    }
                    else -> base
                }
            } catch (e: CancellationException) { throw e }
            catch (_: InvalidCursor) {
                // Invalid group cursors expire on the server. Restart once, without appending
                // a new snapshot to old rows or looping on another invalid continuation.
                if (serial != request || generation() != source.owner) return@launch
                if (!renewedCursor) return@launch load(renew = true)
                FriendUi(source = source, filter = old.filter, failed = true)
            }
            catch (_: AccessLost) { FriendUi(source = source, failed = true, unavailable = true) }
            catch (_: Exception) {
                if (append && source.destination == Destination.HOME) base.copy(authors = state.value.authors, failed = true)
                else base.copy(failed = true)
            }
            if (serial == request && generation() == source.owner) {
                if (cursor != null && !result.failed) consumedCursors.add(cursor)
                mutable.value = result.copy(loading = false, saving = writing == source.owner,
                    next = result.next?.takeUnless { it.isBlank() || it in consumedCursors },
                    uncertain = uncertain && result.failed, refused = uncertain && !result.failed, saved = saved && !result.failed)
                if (source.destination == Destination.HOME && !append) playback?.resume(result.authors)
                if (result.unavailable) playback?.close()
            }
        }
    }

    private class InvalidCursor : Exception()
    private class AccessLost : Exception()
    private fun <T> CatalogResult<T>.required(cursor: String? = null): T = when (this) {
        is CatalogResult.Ready -> value
        is CatalogResult.HttpError -> when {
            status in setOf(401, 403, 404) -> throw AccessLost()
            status == 422 && cursor != null -> throw InvalidCursor()
            else -> error("Read failed")
        }
        else -> error("Read failed")
    }

    fun change(action: FriendAction, person: FriendAccount?, relationId: String?) {
        val ui = state.value
        val owner = ui.source?.owner ?: return
        val profile = ui.public?.takeIf { it.person.id == person?.id && it.person.username == person.username && it.relationId == relationId }
        val row = ui.people.singleOrNull { it.person == person && it.id == relationId }
        val suspended = row?.suspendedIncoming.takeIf { ui.source.list == FriendList.SUSPENDED }
        if (person == null && action != FriendAction.UNBLOCK && suspended == null) return
        val allowed = when (action) {
            FriendAction.REQUEST -> profile?.state == FollowState.NONE && profile.canRequest &&
                profile.retryAt?.let { it <= now() } != false
            FriendAction.UNFOLLOW -> profile?.state == FollowState.FOLLOWING ||
                (row != null && ui.source.list == FriendList.FOLLOWING) || suspended == false
            FriendAction.MUTE, FriendAction.UNMUTE -> notificationsAvailable && profile?.state == FollowState.FOLLOWING &&
                profile.muted == (action == FriendAction.UNMUTE)
            FriendAction.CANCEL -> profile?.state == FollowState.PENDING ||
                (row != null && ui.source.list == FriendList.SENT)
            FriendAction.APPROVE, FriendAction.DECLINE -> row != null && ui.source.list == FriendList.INCOMING
            FriendAction.REMOVE -> (row != null && ui.source.list == FriendList.FOLLOWERS) || suspended == true
            FriendAction.BLOCK -> row != null && ui.source.list in setOf(FriendList.INCOMING, FriendList.FOLLOWERS)
            FriendAction.UNBLOCK -> row != null && ui.source.list == FriendList.BLOCKED
        }
        if (!allowed || (action != FriendAction.REQUEST && relationId.isNullOrBlank())) return
        val target = profile?.person ?: row?.person
        val command = Command(owner, action, relationId ?: target?.id ?: return,
            target?.username.takeIf { action == FriendAction.REQUEST })
        write(action) {
            val key = unconfirmed.getOrPut(command, newKey)
            val result = repository.change(target, relationId, action, key)
            if (result is CatalogResult.Ready || (result is CatalogResult.HttpError && result.status in 400..499)) {
                unconfirmed.remove(command)
            }
            result
        }
    }

    fun save(push: FriendPush) {
        if (state.value.preferences == null || state.value.preferences == push) return
        notifications?.let { repo -> write { repo.savePreferences(push, newKey()) } }
    }

    private fun write(action: FriendAction? = null, send: suspend () -> CatalogResult<Unit>) {
        val current = state.value
        val owner = current.source?.owner ?: return
        if (current.locked || owner != generation() || owner == writing) return
        writing = owner
        mutable.value = current.copy(saving = true, saved = false)
        scope.launch {
            if (generation() != owner) {
                if (writing == owner) writing = null
                return@launch
            }
            val result = try { send() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { CatalogResult.NetworkError }
            finally { if (writing == owner) writing = null }
            if (generation() != owner) return@launch
            val limited = action == FriendAction.REQUEST && result is CatalogResult.HttpError && result.status == 429
            if (limited && current.public != null) {
                limits[owner to current.public.person.id] = now() + (result.retryAfterSeconds ?: 1L).seconds
            }
            if (state.value.source?.owner != owner) return@launch
            mutable.update { it.copy(saving = false) }
            // No retry of uncertain writes. Read the current server projection first.
            val success = result is CatalogResult.Ready
            if (success && current.source == state.value.source && current.source.destination == Destination.PUBLIC_PROFILE &&
                action in setOf(FriendAction.REQUEST, FriendAction.CANCEL, FriendAction.UNFOLLOW)) {
                refreshPublicCount(current.source.username)
            }
            load(uncertain = !success && !limited, saved = success && current.source == state.value.source)
        }
    }

}
