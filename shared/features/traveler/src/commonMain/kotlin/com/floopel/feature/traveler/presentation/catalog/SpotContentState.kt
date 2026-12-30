package com.floopel.feature.traveler.presentation.catalog

import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.ReadState
import com.floopel.feature.traveler.presentation.ReadFailure
import com.floopel.feature.traveler.presentation.TravelerRoute

internal data class SpotContentState(val id: String = "", val location: ReadState<CatalogEntry> = ReadState(),
    val quests: ReadState<LocationQuestPage> = ReadState(), val trips: ReadState<OpenTripPage> = ReadState(),
    val articles: ReadState<CatalogPage> = ReadState(), val comments: SpotCommentsState = SpotCommentsState(),
    val report: SpotReportState = SpotReportState())

internal data class SpotReportState(val open: Boolean = false, val reason: CatalogReportReason? = null,
    val details: String = "", val result: ReadState<ReportReceipt> = ReadState(), val uncertain: Boolean = false)

/** Drafts remain in memory across sheet dismissal and never enter the persisted route stack. */
internal data class SpotCommentsState(val open: Boolean = false, val page: ReadState<CommentPage> = ReadState(),
    val report: CommentReportForm? = null, val reportedIds: Set<String> = emptySet(),
    val pendingReports: Map<String, CommentReportAttempt> = emptyMap(),
    val draft: String = "", val replyTo: TravelerComment? = null,
    private val otherDrafts: Map<String?, String> = emptyMap(),
    private val pendingChecks: Map<String?, String> = emptyMap(),
    val replyPages: Map<String, ReadState<CommentPage>> = emptyMap(), val writeFailure: ReadFailure? = null,
    val scope: ReaderCommentScope? = null, val total: Long? = null, val focusId: String? = null) {
    val replyParentId get() = replyTo?.let { it.parentId ?: it.id }
    val awaitingConfirmation get() = pendingChecks[replyParentId] == draft.trim()
    val canSubmit get() = open && visibleCharacterCount(draft) in 1..100 && !awaitingConfirmation

    // null is the top-level composer. Switching parents never readdresses the text being edited.
    fun selectParent(parent: TravelerComment?): SpotCommentsState {
        val target = parent?.let { it.parentId ?: it.id }
        if (target == replyParentId) return copy(replyTo = parent)
        val saved = if (draft.isEmpty()) otherDrafts else otherDrafts + (replyParentId to draft)
        return copy(replyTo = parent, draft = saved[target].orEmpty(), otherDrafts = saved - target, writeFailure = null)
    }

    fun unconfirmed(parent: String?, body: String) = copy(pendingChecks = pendingChecks + (parent to body))

    fun submitted() = copy(draft = "", writeFailure = null).selectParent(null)
}

internal data class CommentReportAttempt(val reason: CommentReportReason, val details: String, val key: String)

internal data class CommentReportForm(val target: TravelerComment, val reason: CommentReportReason = CommentReportReason.SPAM,
    val details: String = "", val failure: ReadFailure? = null, val sent: Boolean = false)

internal data class ReaderCommentScope(val target: CommentTarget, val id: String, val title: String, val route: TravelerRoute)
