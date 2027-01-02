package com.floopel.feature.traveler.presentation.friends

import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerFeedRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal const val StoryDurationMillis = 7_000L

internal data class StoryFrame(
    val post: FriendPost,
    val index: Int,
    val count: Int,
    val resumeAt: Long = 0,
    val switchingAuthor: Boolean = false,
)

/** Remember references, never media or text, across a trip to the reader or the background. */
internal class StoryPlayback(
    private val feed: TravelerFeedRepository,
    private val scope: CoroutineScope,
    private val generation: () -> Long,
    private val refreshHome: (Long) -> Unit,
    private val updateAuthor: (String, StoryAuthor?) -> Unit,
) {
    private val mutable = MutableStateFlow<StoryFrame?>(null)
    val frame = mutable.asStateFlow()
    private val pendingOpen = MutableStateFlow(false)
    val opening = pendingOpen.asStateFlow()
    private var owner: Long? = null
    private var order = emptyList<String>()
    private var nextAuthors: String? = null
    private val consumed = mutableSetOf<String>()
    private val frozen = mutableMapOf<String, List<String>>()
    private var rows = emptyList<FriendPost>()
    private var remaining: Pair<String, Long>? = null
    private var serial = 0L
    private var read: Job? = null
    private val sending = mutableSetOf<Pair<Long, String>>()
    private var staleViewer: Long? = null

    fun open(authors: List<StoryAuthor>, author: String, cursor: String? = null) {
        if (authors.none { it.author.id == author }) return
        reset()
        owner = generation()
        nextAuthors = cursor
        order = authors.map { it.author.id }
        load(author)
    }

    fun close() {
        reset()
        val stale = staleViewer
        staleViewer = null
        if (stale != null && stale == generation()) refreshHome(stale)
    }

    private fun reset() {
        detach()
        owner = null
        remaining = null
        order = emptyList()
        frozen.clear()
        nextAuthors = null
        consumed.clear()
    }

    fun detach() = endRead(keepVisible = false)

    private fun endRead(keepVisible: Boolean) {
        ++serial
        pendingOpen.value = false
        read?.cancel()
        rows = emptyList()
        // A null frame dismisses the full-screen dialog. Only a move within the same
        // foreground session may keep the last authorized frame while the next loads.
        mutable.value = if (keepVisible && generation() == owner)
            mutable.value?.copy(switchingAuthor = true) else null
        if (generation() != owner) {
            staleViewer = null
            remaining = null
            frozen.clear()
            order = emptyList()
            nextAuthors = null
            consumed.clear()
            owner = null
        }
    }

    fun checkpoint(key: String, elapsed: Long) {
        if (mutable.value?.post?.key == key && owner == generation()) {
            remaining = key to elapsed.coerceIn(0L, StoryDurationMillis)
        }
    }

    fun resume(authors: List<StoryAuthor>) {
        val (key, elapsed) = remaining ?: return
        if (generation() != owner) return close()
        val author = frozen.entries.firstOrNull { key in it.value }?.key ?: return close()
        // Revalidate the group even if its new position is past the first page of avatars.
        if (authors.isEmpty()) return close()
        load(author, resume = key to elapsed)
    }

    fun move(direction: Int) {
        val current = mutable.value ?: return
        if (generation() != owner) return close()
        if (current.switchingAuthor) return
        val target = current.index + direction
        if (target in rows.indices) return display(target)
        val next = order.indexOf(current.post.author.id) + direction
        if (next < 0) return
        if (next >= order.size) return loadNextAuthor()
        load(order[next], direction, switchingAuthor = true)
    }

    private fun loadNextAuthor() {
        val viewer = owner ?: return
        if (nextAuthors == null) return close()
        endRead(keepVisible = true)
        val request = serial
        read = scope.launch {
            // Seen changes can move a group onto a later page. Preserve the session's
            // order and advance through overlaps, stopping on a repeated cursor.
            while (viewer == generation() && request == serial) {
                val cursor = nextAuthors ?: return@launch close()
                if (!consumed.add(cursor)) return@launch close()
                val page = try {
                    feed.storyAuthors(cursor)
                } catch (e: CancellationException) { throw e }
                  catch (_: Exception) { CatalogResult.NetworkError }
                if (viewer != generation() || request != serial) return@launch
                if (page is CatalogResult.HttpError && page.status == 422) staleViewer = viewer
                if (page !is CatalogResult.Ready) return@launch close()
                nextAuthors = page.value.next
                val additional = orderedAuthors(page.value.items).map { it.author.id }.filterNot { it in order }
                if (additional.isEmpty()) continue
                order = order + additional
                staleViewer = viewer
                return@launch load(additional.first(), switchingAuthor = true)
            }
        }
    }

    private fun display(position: Int, elapsed: Long = 0) {
        val row = rows[position]
        remaining = row.key to elapsed
        mutable.value = StoryFrame(row, position, rows.size, elapsed)
        pendingOpen.value = false
    }

    private fun load(author: String, direction: Int = 1, resume: Pair<String, Long>? = null,
        switchingAuthor: Boolean = false) {
        endRead(keepVisible = switchingAuthor)
        val request = serial
        val viewer = owner ?: return
        pendingOpen.value = mutable.value == null
        read = scope.launch {
            val items = linkedMapOf<String, FriendPost>()
            val cursors = mutableSetOf<String>()
            var cursor: String? = null
            try {
                do {
                    if (request != serial || generation() != viewer) return@launch
                    val page = feed.storyItems(author, cursor)
                    if (request != serial || generation() != viewer) return@launch
                    if (page !is CatalogResult.Ready) {
                        if (cursor != null && page is CatalogResult.HttpError && page.status == 422) staleViewer = viewer
                        if (page is CatalogResult.HttpError && page.status in setOf(401, 403, 404)) {
                            updateAuthor(author, null)
                        }
                        return@launch close()
                    }
                    for (post in page.value.items) {
                        check(post.author.id == author)
                        items[post.key] = post
                    }
                    cursor = page.value.next
                    if (cursor != null) check(page.value.items.isNotEmpty() && cursors.add(cursor))
                } while (cursor != null)
                val keys = frozen.getOrPut(author) {
                    items.values.sortedByDescending { it.publishedAt }.map { it.key }
                }
                rows = keys.mapNotNull { items[it] }
                if (rows.isEmpty()) {
                    updateAuthor(author, null)
                    return@launch close()
                }
                val position = when {
                    resume != null -> rows.indexOfFirst { it.key == resume.first }
                    direction < 0 -> rows.lastIndex
                    else -> rows.indexOfFirst { !it.seen }.coerceAtLeast(0)
                }
                if (position < 0) return@launch close()
                display(position, resume?.second ?: 0)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (request == serial) close()
            }
        }
    }

    /** The viewer calls this after presentation, never from an author/list read or prefetch. */
    fun presented(post: FriendPost) {
        val viewer = owner ?: return
        val token = viewer to post.key
        val visible = mutable.value ?: return
        if (generation() != viewer || visible.switchingAuthor || visible.post != post || post.seen || !sending.add(token)) return
        val request = serial
        scope.launch {
            try {
                if (viewer != generation()) return@launch
                val response = feed.seen(post.kind, post.publicationId)
                if (viewer != generation()) return@launch
                when {
                    response is CatalogResult.Ready -> {
                        if (request != serial) {
                            // Never apply a late receipt to a different author's rows.
                            if (owner == null) refreshHome(viewer) else staleViewer = viewer
                            return@launch
                        }
                        rows = rows.map { if (it.key == post.key) it.copy(seen = true) else it }
                        val first = rows.first()
                        updateAuthor(first.author.id, StoryAuthor(first.author, rows.size,
                            rows.any { !it.seen }, first.publishedAt))
                    }
                    response is CatalogResult.HttpError && response.status in setOf(401, 403, 404) -> {
                        // A denial is scoped to this publication. Recheck the group on Home
                        // instead of permanently dropping its other eligible publications.
                        if (owner == null) return@launch refreshHome(viewer)
                        staleViewer = viewer
                        val author = post.author.id
                        frozen[author]?.let { frozen[author] = it - post.key }
                        val current = mutable.value?.post
                        when {
                            response.status == 401 || current?.key == post.key -> close()
                            current?.author?.id == author -> load(author, resume = remaining)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // No local acknowledgement for an uncertain write.
            } finally {
                sending.remove(token)
            }
        }
    }
}
