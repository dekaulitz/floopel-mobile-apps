package com.floopel.feature.traveler.presentation.friends

import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerFriendRepository
import com.floopel.feature.traveler.domain.repository.TravelerFeedRepository
import com.floopel.feature.traveler.presentation.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlin.test.*
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class FriendControllerTest {
    private val ayu = FriendAccount("a", "ayu", "Ayu")
    private val row = FollowRow("a-to-b", ayu)
    private val home = FriendSource(1, Destination.HOME)
    private val incoming = FriendSource(1, Destination.FRIENDS, list = FriendList.INCOMING)
    private val community = FriendSource(1, Destination.COMMUNITY)
    private fun post(i: Int, author: FriendAccount = ayu, seen: Boolean = false) =
        FriendPost(i.toString(), if (i == 2 || i == 5) FeedKind.OPEN_TRIP else FeedKind.ITINERARY,
            author, "public-$i", "Journey $i", Instant.fromEpochSeconds(i.toLong()), "City", "1 day", "", seen = seen)

    private inner class Data : TravelerFriendRepository {
        var owner = 1L
        var outgoing = FollowState.NONE
        var accepted = false
        var actions = 0
        val keys = mutableListOf<String>()
        var visible = true
        var stats = FollowStats(0, null, 1, 0)
        var posts = (6 downTo 1).map { post(it) }
        var viewed = 0
        val storyReads = mutableListOf<String>()
        var seenFailure: CatalogResult<Nothing>? = null
        var delayed: CompletableDeferred<Unit>? = null
        var failNext = false
        var failure: CatalogResult<Nothing>? = null
        val filters = mutableListOf<Pair<FeedKind?, String?>>()
        override suspend fun totals() = CatalogResult.Ready(stats)
        override suspend fun relation(username: String) =
            CatalogResult.Ready(PublicFollow(ayu, 0, outgoing, relationId = if (outgoing == FollowState.NONE) null else "b-to-a"))
        override suspend fun people(list: FriendList, cursor: String?) = CatalogResult.Ready(FriendPage(
            if (list == FriendList.INCOMING && !accepted) listOf(row) else emptyList()))
        override suspend fun change(person: FriendAccount?, relationId: String?, action: FriendAction, operation: String): CatalogResult<Unit> {
            actions++
            keys += operation
            failure?.let { return it }
            if (action == FriendAction.REQUEST) outgoing = FollowState.PENDING
            if (action == FriendAction.APPROVE) {
                assertEquals(row.id, relationId)
                accepted = true
                stats = FollowStats(1, 0, 0, 1)
            }
            return CatalogResult.Ready(Unit)
        }
        override suspend fun feed(kind: FeedKind?, cursor: String?, limit: Int): CatalogResult<FriendPage<FriendPost>> {
            filters += kind to cursor
            delayed?.await()
            if (!visible) return CatalogResult.HttpError(403)
            if (cursor != null && failNext) { failNext = false; return CatalogResult.NetworkError }
            val matching = posts.filter { kind == null || it.kind == kind }
            return CatalogResult.Ready(if (cursor == null) FriendPage(matching.take(3), "next")
                else FriendPage(matching.drop(2)))
        }
        override suspend fun storyAuthors(cursor: String?) = CatalogResult.Ready(FriendPage(
            posts.groupBy { it.author.id }.values.map { group ->
                StoryAuthor(group.first().author, group.size, group.any { !it.seen }, group.maxOf { it.publishedAt })
            }))
        override suspend fun storyItems(authorRef: String, cursor: String?): CatalogResult<FriendPage<FriendPost>> {
            storyReads += authorRef
            val items = posts.filter { it.author.id == authorRef }
            return if (items.isEmpty()) CatalogResult.HttpError(404) else CatalogResult.Ready(FriendPage(items))
        }
        override suspend fun seen(kind: FeedKind, publicationId: String): CatalogResult<Unit> {
            viewed++
            seenFailure?.let { return it }
            posts = posts.map { if (it.key == kind.name + "/" + publicationId) it.copy(seen = true) else it }
            return CatalogResult.Ready(Unit)
        }
        override suspend fun preferences() = CatalogResult.Ready(FriendPush(true, true, false, true))
        override suspend fun savePreferences(push: FriendPush, operation: String) = CatalogResult.NetworkError
        fun controller(scope: CoroutineScope) = FriendController(this, scope, { owner }, { "test-only" })
    }

    @Test fun crossingRequestsNeedTwoIndependentAuthenticatedDecisions() = runTest {
        val rani = FriendAccount("r", "rani", "Rani")
        val dimas = FriendAccount("d", "dimas", "Dimas")
        val pending = mutableSetOf("r-d")
        val active = mutableSetOf<String>()
        fun asViewer(me: FriendAccount, other: FriendAccount): FriendController {
            val send = "${me.id}-${other.id}"
            val receive = "${other.id}-${me.id}"
            val service = object : com.floopel.feature.traveler.domain.repository.TravelerFollowRepository {
                override suspend fun totals() = CatalogResult.Ready(FollowStats(
                    active.count { it == receive }, active.count { it == send },
                    pending.count { it == receive }, pending.count { it == send }))
                override suspend fun relation(username: String): CatalogResult<PublicFollow> {
                    check(username == other.username)
                    val state = when (send) {
                        in active -> FollowState.FOLLOWING
                        in pending -> FollowState.PENDING
                        else -> FollowState.NONE
                    }
                    return CatalogResult.Ready(PublicFollow(other, null, state,
                        relationId = send.takeUnless { state == FollowState.NONE }))
                }
                override suspend fun people(list: FriendList, cursor: String?) = CatalogResult.Ready(
                    FriendPage(if (receive in pending && list == FriendList.INCOMING) listOf(FollowRow(receive, other)) else emptyList()))
                override suspend fun change(person: FriendAccount?, relationId: String?, action: FriendAction,
                    operation: String): CatalogResult<Unit> {
                    assertEquals(other, person)
                    when (action) {
                        FriendAction.REQUEST -> assertTrue(pending.add(send))
                        FriendAction.APPROVE -> {
                            assertEquals(receive, relationId)
                            assertTrue(pending.remove(receive))
                            assertTrue(active.add(receive))
                        }
                        else -> fail("Unexpected action")
                    }
                    return CatalogResult.Ready(Unit)
                }
            }
            return FriendController(service, this, { 1L }, { "operation-${me.id}" })
        }
        val first = asViewer(dimas, rani)
        val second = asViewer(rani, dimas)
        val profile = FriendSource(1, Destination.PUBLIC_PROFILE, "rani")
        first.bind(profile)
        advanceUntilIdle()
        first.change(FriendAction.REQUEST, rani, null)
        advanceUntilIdle()
        first.bind(incoming)
        second.bind(incoming)
        advanceUntilIdle()
        first.change(FriendAction.APPROVE, rani, "r-d")
        advanceUntilIdle()
        assertEquals(FollowStats(1, 0, 0, 1), first.state.value.totals)
        first.bind(profile)
        advanceUntilIdle()
        assertEquals(FollowState.PENDING, first.state.value.public?.state)
        second.change(FriendAction.APPROVE, dimas, "d-r")
        advanceUntilIdle()
        first.bind(profile, refresh = true)
        advanceUntilIdle()
        assertEquals(FollowStats(1, 1, 0, 0), second.state.value.totals)
        assertEquals(FollowState.FOLLOWING, first.state.value.public?.state)
        assertEquals(setOf("d-r", "r-d"), active)
    }

    @Test fun approvingIncomingDoesNotApproveTheOppositeDirection() = runTest {
        val data = Data()
        val controller = data.controller(this)
        controller.bind(FriendSource(1, Destination.PUBLIC_PROFILE, "ayu"))
        advanceUntilIdle()
        assertEquals(0, controller.state.value.public?.followers)
        controller.change(FriendAction.REQUEST, ayu, null)
        controller.change(FriendAction.REQUEST, ayu, null)
        advanceUntilIdle()
        assertEquals(1, data.actions)
        assertEquals(FollowState.PENDING, controller.state.value.public?.state)
        controller.bind(incoming)
        advanceUntilIdle()
        assertNull(controller.state.value.totals?.following)
        controller.change(FriendAction.APPROVE, ayu, "b-to-a")
        assertEquals(1, data.actions)
        controller.change(FriendAction.APPROVE, ayu, row.id)
        advanceUntilIdle()
        assertEquals(1, controller.state.value.totals?.followers)
        assertEquals(1, controller.state.value.totals?.sent)
        assertEquals(FollowState.PENDING, data.outgoing)
        assertTrue(controller.state.value.people.isEmpty())
    }

    @Test fun anUncertainWriteIsReadBackBeforeAnExplicitRetryUsesTheSameKey() = runTest {
        val data = Data()
        var serial = 0
        val c = FriendController(data, this, { data.owner }, { "operation-${++serial}" })
        val profile = FriendSource(1, Destination.PUBLIC_PROFILE, "ayu")
        c.bind(profile)
        advanceUntilIdle()
        data.failure = CatalogResult.NetworkError
        c.change(FriendAction.REQUEST, ayu, null)
        advanceUntilIdle()
        assertTrue(c.state.value.refused)
        assertEquals(listOf("operation-1"), data.keys)
        c.retry()
        advanceUntilIdle()
        assertEquals(1, data.actions)
        data.failure = null
        c.change(FriendAction.REQUEST, ayu, null)
        advanceUntilIdle()
        assertEquals(listOf("operation-1", "operation-1"), data.keys)
        assertEquals(FollowState.PENDING, c.state.value.public?.state)
        c.change(FriendAction.CANCEL, ayu, "b-to-a")
        advanceUntilIdle()
        assertEquals("operation-2", data.keys.last())
        data.owner = 2
        data.outgoing = FollowState.NONE
        c.bind(profile.copy(owner = data.owner))
        advanceUntilIdle()
        c.change(FriendAction.REQUEST, ayu, null)
        advanceUntilIdle()
        assertEquals("operation-3", data.keys.last())
    }

    @Test fun conflictReloadsBothThePrivateListAndItsCountersWithoutRepeating() = runTest {
        val data = Data()
        val c = data.controller(this)
        c.bind(incoming)
        advanceUntilIdle()
        data.failure = CatalogResult.HttpError(409)
        data.accepted = true
        data.stats = FollowStats(1, 0, 0, 1)
        c.change(FriendAction.APPROVE, ayu, row.id)
        advanceUntilIdle()
        assertTrue(c.state.value.people.isEmpty())
        assertEquals(0, c.state.value.totals?.incoming)
        assertEquals(1, c.state.value.totals?.sent)
        c.change(FriendAction.APPROVE, ayu, row.id)
        advanceUntilIdle()
        assertEquals(1, data.actions)
    }

    @Test fun sendLimitAllowsReviewAndNeverReplaysAnUnconfirmedWrite() = runTest {
        val data = Data()
        val c = data.controller(this)
        c.bind(FriendSource(1, Destination.PUBLIC_PROFILE, "ayu"))
        advanceUntilIdle()
        data.failure = CatalogResult.HttpError(429, 900)
        c.change(FriendAction.REQUEST, ayu, null)
        advanceUntilIdle()
        c.change(FriendAction.REQUEST, ayu, null)
        advanceUntilIdle()
        assertEquals(1, data.actions)
        c.bind(incoming)
        advanceUntilIdle()
        data.failure = CatalogResult.NetworkError
        c.change(FriendAction.APPROVE, ayu, row.id)
        advanceUntilIdle()
        assertEquals(2, data.actions)
        assertTrue(c.state.value.refused)
        assertEquals(listOf(row), c.state.value.people)
    }

    @Test fun aPairLimitSurvivesNavigationAndRefreshButExpiresAndNeverBlocksOtherRecipientsOrSessions() = runTest {
        val data = Data()
        val other = FriendAccount("other", "bayu", "Bayu")
        var clock = 1000L
        val service = object : TravelerFriendRepository by data {
            override suspend fun relation(username: String) = CatalogResult.Ready(
                PublicFollow(if (username == ayu.username) ayu else other, 0, FollowState.NONE))
        }
        val c = FriendController(service, this, { data.owner }, { "key" }, now = { Instant.fromEpochSeconds(clock) })
        fun show(target: FriendAccount) {
            c.bind(FriendSource(data.owner, Destination.PUBLIC_PROFILE, target.username))
            advanceUntilIdle()
        }
        data.failure = CatalogResult.HttpError(429, 900)
        show(ayu)
        c.change(FriendAction.REQUEST, ayu, null)
        advanceUntilIdle()
        show(other)
        assertNull(c.state.value.public?.retryAt)
        // A global sender quota is still decided by the server on this second request.
        data.failure = CatalogResult.HttpError(429, 60)
        c.change(FriendAction.REQUEST, other, null)
        advanceUntilIdle()
        assertEquals(Instant.fromEpochSeconds(1060), c.state.value.public?.retryAt)
        show(ayu)
        c.bind(null)
        show(ayu)
        c.retry()
        advanceUntilIdle()
        assertEquals(Instant.fromEpochSeconds(1900), c.state.value.public?.retryAt)
        c.change(FriendAction.REQUEST, ayu, null)
        advanceUntilIdle()
        assertEquals(2, data.actions)
        clock = 1900
        c.change(FriendAction.REQUEST, ayu, null)
        advanceUntilIdle()
        assertEquals(3, data.actions)
        data.owner++
        show(ayu)
        assertNull(c.state.value.public?.retryAt)
        c.change(FriendAction.REQUEST, ayu, null)
        advanceUntilIdle()
        assertEquals(4, data.actions)
    }

    @Test fun previewIsBoundedRetriesIndependentlyAndClearsWhenInaccessible() = runTest {
        val data = Data()
        var attempt = 0
        val repository = object : TravelerFeedRepository by data {
            override suspend fun feed(kind: FeedKind?, cursor: String?, limit: Int): CatalogResult<FriendPage<FriendPost>> {
                assertNull(kind)
                assertNull(cursor)
                assertEquals(3, limit)
                return when (++attempt) {
                    1 -> CatalogResult.NetworkError
                    2 -> CatalogResult.Ready(FriendPage(listOf(post(6)) + data.posts, "ignored"))
                    else -> CatalogResult.HttpError(403)
                }
            }
        }
        val profile = home.copy(destination = Destination.PROFILE)
        val c = FriendController(repository, this, { data.owner }, { "op" })
        c.bind(profile)
        advanceUntilIdle()
        assertEquals(data.stats, c.state.value.totals)
        assertTrue(c.state.value.previewFailed)
        assertFalse(c.state.value.failed)
        c.retry()
        advanceUntilIdle()
        assertFalse(c.state.value.previewFailed)
        assertEquals(data.posts.take(3), c.state.value.posts)
        assertNull(c.state.value.next)
        c.refreshVisible(profile)?.join()
        assertTrue(c.state.value.unavailable)
        assertTrue(c.state.value.posts.isEmpty())
        assertNull(c.state.value.totals)
    }

    @Test fun filtersRetrySameCursorDeduplicateAndDropRestrictedPages() = runTest {
        val data = Data()
        val c = data.controller(this)
        c.bind(home.copy(destination = Destination.PROFILE))
        advanceUntilIdle()
        val preview = c.state.value.posts
        c.bind(community)
        advanceUntilIdle()
        assertEquals(preview, c.state.value.posts)
        data.failNext = true
        c.more()
        advanceUntilIdle()
        assertTrue(c.state.value.failed)
        assertEquals(preview, c.state.value.posts)
        c.retry()
        advanceUntilIdle()
        assertEquals(data.filters.last(), data.filters[data.filters.lastIndex - 1])
        assertEquals(6, c.state.value.posts.size)
        c.filter(FeedKind.ITINERARY)
        advanceUntilIdle()
        c.more()
        advanceUntilIdle()
        assertEquals(4, c.state.value.posts.size)
        c.filter(FeedKind.OPEN_TRIP)
        advanceUntilIdle()
        assertEquals(2, c.state.value.posts.size)
        data.visible = false
        c.more()
        advanceUntilIdle()
        assertTrue(c.state.value.posts.isEmpty())
        assertTrue(c.state.value.failed)
    }

    @Test fun revokedAccessAndSessionSwitchCannotPublishDelayedReads() = runTest {
        val data = Data()
        val c = data.controller(this)
        data.delayed = CompletableDeferred()
        c.bind(community)
        runCurrent()
        data.owner++
        c.bind(null)
        data.delayed!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(FriendUi(), c.state.value)
        c.bind(home)
        advanceUntilIdle()
        assertTrue(c.state.value.posts.isEmpty())
    }

    @Test fun storyOrderStaysFrozenAcrossAuthorsAndSeenNeedsPresentation() = runTest {
        val data = Data()
        val other = FriendAccount("b", "dimas", "Dimas")
        data.posts = listOf(post(6), post(4, other), post(2))
        val c = data.controller(this)
        c.bind(home)
        advanceUntilIdle()
        val player = assertNotNull(c.playback)
        val groups = c.state.value.authors
        assertEquals(2, groups.size)
        assertTrue(data.storyReads.isEmpty())
        player.presented(data.posts.first())
        player.open(groups, ayu.id)
        advanceUntilIdle()
        assertEquals(listOf("a"), data.storyReads)
        assertEquals(0, data.viewed)
        val first = assertNotNull(player.frame.value).post
        player.presented(first)
        player.presented(first)
        advanceUntilIdle()
        assertEquals(1, data.viewed)
        player.close()
        player.open(c.state.value.authors, ayu.id)
        advanceUntilIdle()
        assertEquals("2", player.frame.value?.post?.publicationId)
        player.presented(assertNotNull(player.frame.value).post)
        advanceUntilIdle()
        assertEquals(other.id, c.state.value.authors.first().author.id)
        player.move(1)
        advanceUntilIdle()
        assertEquals(other.id, player.frame.value?.post?.author?.id)
        player.move(-1)
        advanceUntilIdle()
        assertEquals("2", player.frame.value?.post?.publicationId)
        player.move(1)
        advanceUntilIdle()
        player.move(1)
        assertNull(player.frame.value)
        assertEquals(7000, StoryDurationMillis)
    }

    @Test fun storyResumesFromReaderOnlyAfterCheckingAccessForSameSession() = runTest {
        val data = Data()
        val c = data.controller(this)
        val player = assertNotNull(c.playback)
        c.bind(home)
        advanceUntilIdle()
        player.open(c.state.value.authors, ayu.id)
        advanceUntilIdle()
        val key = assertNotNull(player.frame.value).post.key
        player.checkpoint(key, 2_300)
        c.bind(null)
        assertNull(player.frame.value)
        data.posts = listOf(post(9)) + data.posts
        c.bind(home)
        advanceUntilIdle()
        assertEquals(key, player.frame.value?.post?.key)
        assertEquals(2_300, player.frame.value?.resumeAt)
        assertEquals(6, player.frame.value?.count)
        data.seenFailure = CatalogResult.HttpError(404)
        val originalPosts = data.posts
        data.posts = emptyList()
        player.presented(assertNotNull(player.frame.value).post)
        advanceUntilIdle()
        assertNull(player.frame.value)
        assertTrue(c.state.value.authors.isEmpty())
        data.posts = originalPosts
        c.bind(home, refresh = true)
        advanceUntilIdle()
        player.open(c.state.value.authors, ayu.id)
        advanceUntilIdle()
        data.owner++
        c.bind(home.copy(owner = data.owner))
        advanceUntilIdle()
        assertNull(player.frame.value)
    }

    @Test fun withdrawnStoryRevalidatesTheGroupWithoutHidingItsOtherPublication() = runTest {
        val data = Data()
        data.posts = listOf(post(6), post(2))
        val c = data.controller(this)
        c.bind(home)
        advanceUntilIdle()
        val player = assertNotNull(c.playback)
        for (remaining in listOf(1, 0)) {
            player.open(c.state.value.authors, ayu.id)
            advanceUntilIdle()
            val visible = assertNotNull(player.frame.value).post
            assertEquals(data.posts.first(), visible)
            data.posts = data.posts.drop(1)
            data.seenFailure = CatalogResult.HttpError(404)
            player.presented(visible)
            advanceUntilIdle()
            assertNull(player.frame.value)
            assertEquals(remaining, c.state.value.authors.sumOf { it.count })
            if (remaining != 0) assertTrue(c.state.value.authors.single().unseen)
        }
    }

    @Test fun delayedReceiptAfterSwipeDoesNotCloseTheNewAuthorAndRechecksHomeOnExit() = runTest {
        val dimas = FriendAccount("d", "dimas", "Dimas")
        for (revoked in listOf(true, false)) {
            val data = Data()
            data.posts = listOf(post(6), post(5, dimas), post(2, seen = true))
            val receipt = CompletableDeferred<Unit>()
            val service = object : TravelerFeedRepository by data {
                override suspend fun seen(kind: FeedKind, publicationId: String): CatalogResult<Unit> {
                    receipt.await()
                    return if (revoked) CatalogResult.HttpError(404) else data.seen(kind, publicationId)
                }
            }
            val c = FriendController(service, this, { data.owner }, { "op" })
            c.bind(home)
            advanceUntilIdle()
            val player = assertNotNull(c.playback)
            player.open(c.state.value.authors, ayu.id)
            advanceUntilIdle()
            player.presented(assertNotNull(player.frame.value).post)
            runCurrent()
            player.move(1)
            player.move(1)
            advanceUntilIdle()
            val next = assertNotNull(player.frame.value)
            assertEquals(dimas, next.post.author)
            if (revoked) data.posts = data.posts.drop(1)
            receipt.complete(Unit)
            advanceUntilIdle()
            assertEquals(next, player.frame.value)
            player.close()
            advanceUntilIdle()
            assertEquals(listOf(dimas, ayu), c.state.value.authors.map { it.author })
            assertEquals(if (revoked) 1 else 2, c.state.value.authors.last().count)
            assertFalse(c.state.value.authors.last().unseen)
            assertTrue(c.state.value.authors.first().unseen)
        }
    }

    @Test fun nextAuthorIsAtomicAcrossNetworkWaitAndCannotReopenAfterClose() = runTest {
        val data = Data()
        val next = FriendAccount("d", "dimas", "Dimas")
        data.posts = listOf(post(3), post(2, next))
        var gate = CompletableDeferred<Unit>()
        val service = object : TravelerFeedRepository by data {
            override suspend fun storyItems(authorRef: String, cursor: String?): CatalogResult<FriendPage<FriendPost>> {
                if (authorRef == next.id) gate.await()
                return data.storyItems(authorRef, cursor)
            }
        }
        val c = FriendController(service, this, { data.owner }, { "op" })
        c.bind(home)
        advanceUntilIdle()
        val player = assertNotNull(c.playback)
        player.open(c.state.value.authors, ayu.id)
        advanceUntilIdle()
        val first = assertNotNull(player.frame.value)
        player.move(1)
        runCurrent()
        assertEquals(first.copy(switchingAuthor = true), player.frame.value)
        player.move(1)
        player.presented(first.post)
        runCurrent()
        assertEquals(0, data.viewed)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(next, player.frame.value?.post?.author)
        assertEquals(0, data.viewed)
        player.move(-1)
        advanceUntilIdle()
        assertEquals(first, player.frame.value)
        gate = CompletableDeferred()
        player.move(1)
        runCurrent()
        player.close()
        gate.complete(Unit)
        advanceUntilIdle()
        assertNull(player.frame.value)
        assertEquals(listOf("a", "d", "a"), data.storyReads)
    }

    @Test fun overlappingAuthorPagesContinueUntilANewAuthorAndStopAtACycle() = runTest {
        val data = Data()
        val dimas = FriendAccount("d", "dimas", "Dimas")
        val bayu = FriendAccount("b", "bayu", "Bayu")
        data.posts = listOf(post(6), post(5, dimas), post(4, bayu))
        val pages = mutableListOf<String?>()
        val service = object : TravelerFeedRepository by data {
            override suspend fun storyAuthors(cursor: String?): CatalogResult<FriendPage<StoryAuthor>> {
                pages += cursor
                val all = data.storyAuthors(null).value.items
                return CatalogResult.Ready(when (cursor) {
                    null -> FriendPage(all.take(2), "after-D")
                    "after-D" -> FriendPage(all.take(1), "overlap")
                    "overlap" -> FriendPage(all.takeLast(2), "after-D")
                    else -> error("invalid cursor")
                })
            }
        }
        val c = FriendController(service, this, { data.owner }, { "op" })
        c.bind(home)
        advanceUntilIdle()
        val player = assertNotNull(c.playback)
        player.open(c.state.value.authors, ayu.id, c.state.value.next)
        advanceUntilIdle()
        player.presented(assertNotNull(player.frame.value).post)
        advanceUntilIdle()
        player.move(1)
        advanceUntilIdle()
        assertEquals(dimas, player.frame.value?.post?.author)
        player.move(1)
        assertTrue(assertNotNull(player.frame.value).switchingAuthor)
        advanceUntilIdle()
        assertEquals(bayu, player.frame.value?.post?.author)
        assertEquals(listOf(null, "after-D", "overlap"), pages)
        player.move(1)
        advanceUntilIdle()
        assertNull(player.frame.value)
        assertEquals(listOf("a", "d", "b"), data.storyReads)
        repeat(3) { c.more(); advanceUntilIdle() }
        assertEquals(listOf(dimas, bayu, ayu), c.state.value.authors.map { it.author })
        assertNull(c.state.value.next)
    }

    @Test fun nextStoryPageKeepsOriginalAuthorsAndReadsOnlyTheSelectedGroup() = runTest {
        val data = Data()
        val next = FriendAccount("new", "new-user", "New")
        data.posts = listOf(post(1), post(2, next))
        val service = object : TravelerFeedRepository by data {
            override suspend fun storyAuthors(cursor: String?): CatalogResult<FriendPage<StoryAuthor>> {
                val item = if (cursor == null) data.posts.first() else data.posts.last()
                return CatalogResult.Ready(FriendPage(listOf(StoryAuthor(item.author, 1, true, item.publishedAt)),
                    if (cursor == null) "page-two" else null))
            }
        }
        val controller = FriendController(service, this, { 1L }, { "op" })
        controller.bind(home)
        advanceUntilIdle()
        assertFalse(controller.notificationsAvailable)
        val playback = assertNotNull(controller.playback)
        val ui = controller.state.value
        playback.open(ui.authors, ayu.id, ui.next)
        advanceUntilIdle()
        assertEquals(listOf(ayu.id), data.storyReads)
        playback.move(1)
        advanceUntilIdle()
        assertEquals(next, playback.frame.value?.post?.author)
        playback.move(-1)
        advanceUntilIdle()
        assertEquals(ayu, playback.frame.value?.post?.author)
        assertEquals(0, data.viewed)
    }

    @Test fun refreshDropsWithdrawnCardsAndRechecksFollowingWithoutSendingActions() = runTest {
        val data = Data()
        val controller = data.controller(this)
        controller.bind(community)
        advanceUntilIdle()
        assertEquals(3, controller.state.value.posts.size)
        data.posts = emptyList()
        controller.refreshVisible(community)?.join()
        assertTrue(controller.state.value.posts.isEmpty())
        assertEquals(0, data.actions)
        assertEquals(0, data.viewed)
    }

    @Test fun anExpiredGroupCursorRestartsAtTheFirstPageOnlyOnce() = runTest {
        val data = Data()
        val seenCursors = mutableListOf<String?>()
        val service = object : TravelerFeedRepository by data {
            override suspend fun storyAuthors(cursor: String?): CatalogResult<FriendPage<StoryAuthor>> {
                seenCursors += cursor
                if (cursor != null) return CatalogResult.HttpError(422)
                return CatalogResult.Ready(data.storyAuthors(null).value.copy(next = "expired"))
            }
        }
        val c = FriendController(service, this, { data.owner }, { "op" })
        c.bind(home)
        advanceUntilIdle()
        val other = FriendAccount("d", "dimas", "Dimas")
        data.posts = listOf(post(5, other))
        c.more()
        advanceUntilIdle()
        assertEquals(listOf(other), c.state.value.authors.map { it.author })
        c.more()
        advanceUntilIdle()
        assertTrue(c.state.value.failed)
        assertNull(c.state.value.next)
        assertEquals(listOf(null, "expired", null, "expired"), seenCursors)
    }

    @Test fun switchingViewerBeforeSeenDispatchDoesNotSendForTheNewAccount() = runTest {
        val data = Data()
        val c = data.controller(this)
        c.bind(home)
        advanceUntilIdle()
        val player = assertNotNull(c.playback)
        player.open(c.state.value.authors, ayu.id)
        advanceUntilIdle()
        player.presented(assertNotNull(player.frame.value).post)
        data.owner++
        c.bind(null)
        advanceUntilIdle()
        assertEquals(0, data.viewed)
        assertNull(player.frame.value)
        assertEquals(FriendUi(), c.state.value)
    }

    @Test fun refreshUsesOnlyCurrentFollowWindowAndNeverBackfillsWithdrawnTrips() = runTest {
        val data = Data()
        val c = data.controller(this)
        data.posts = listOf(post(5), post(2, seen = true))
        c.bind(community)
        advanceUntilIdle()
        val original = c.state.value.posts
        data.posts = original.map { it.copy(title = "Updated", badge = "Closed") }
        c.refreshVisible(community)?.join()
        assertEquals(original.map { it.key to it.publishedAt }, c.state.value.posts.map { it.key to it.publishedAt })
        assertTrue(c.state.value.posts.last().seen)
        // Server projection removes the transferred trip, then all access.
        data.posts = data.posts.drop(1)
        c.refreshVisible(community)?.join()
        assertEquals("2", c.state.value.posts.single().publicationId)
        data.posts = emptyList()
        c.refreshVisible(community)?.join()
        assertTrue(c.state.value.posts.isEmpty())
        c.bind(home)
        advanceUntilIdle()
        assertTrue(c.state.value.authors.isEmpty())
        // The server returns only the publication after approval in a new follow period.
        data.posts = listOf(post(9))
        c.refreshVisible(home)?.join()
        assertEquals(1, c.state.value.authors.single().count)
        c.bind(community)
        advanceUntilIdle()
        assertEquals("9", c.state.value.posts.single().publicationId)
        assertEquals(0, data.viewed)
    }

    @Test fun equalPublicationTimesKeepServerOrderAndNewItemsWaitForRefresh() = runTest {
        val data = Data()
        val publish = Instant.fromEpochSeconds(10)
        val snapshot = listOf(post(3), post(2), post(1)).map { it.copy(publishedAt = publish) }
        var fresh = false
        val pages = object : TravelerFeedRepository by data {
            override suspend fun feed(kind: FeedKind?, cursor: String?, limit: Int): CatalogResult<FriendPage<FriendPost>> {
                return CatalogResult.Ready(when {
                    cursor == "page-2" -> FriendPage(snapshot.drop(1))
                    fresh -> FriendPage(listOf(post(11)) + snapshot)
                    else -> FriendPage(snapshot.take(2), "page-2")
                })
            }
        }
        val c = FriendController(pages, this, { data.owner }, { "op" })
        c.bind(community)
        advanceUntilIdle()
        fresh = true
        c.more()
        advanceUntilIdle()
        assertEquals(snapshot, c.state.value.posts)
        c.refreshVisible(community)?.join()
        assertEquals(listOf(post(11)) + snapshot, c.state.value.posts)
    }

    @Test fun failureRollsBackPreferenceAndUnknownNoticesDoNotNavigate() = runTest {
        val c = Data().controller(this)
        c.bind(FriendSource(1, Destination.NOTIFICATION_DEVICE, list = FriendList.PREFERENCES))
        advanceUntilIdle()
        c.save(FriendPush(true, true, true, true))
        advanceUntilIdle()
        assertEquals(false, c.state.value.preferences?.itinerary)
        assertTrue(c.state.value.refused)
        assertNull(FriendNotice(FriendEvent.REQUEST, "", null).routeOrNull())
        assertNull(FriendNotice(FriendEvent.ITINERARY, "", "https://untrusted.invalid/").routeOrNull())
        assertEquals(Destination.APPLY, FriendNotice(FriendEvent.TRIP, "", "trip-id").routeOrNull()?.destination)
    }
}
