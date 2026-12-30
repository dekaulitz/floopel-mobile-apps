package com.floopel.feature.traveler.presentation.catalog

import com.floopel.feature.traveler.domain.model.CommentVisibility
import com.floopel.feature.traveler.domain.model.TravelerComment
import com.floopel.feature.traveler.presentation.TravelerState

/** A stale preview, a hidden message and a message from a previous reader cannot be reported. */
internal fun TravelerState.canReportComment(comment: TravelerComment): Boolean {
    val comments = spotContent.comments
    val viewer = profile.value?.username?.takeIf { it.isNotBlank() } ?: return false
    if (!identity.signedIn || profile.failure != null || profile.loading || !comments.open ||
        comments.scope?.route != route || comments.page.failure != null || comment.id.isBlank() ||
        comment.status != CommentVisibility.VISIBLE || comment.id in comments.reportedIds ||
        comment.username.isBlank() || comment.username.equals("deleted_user", true) ||
        comment.username.equals(viewer, true)) return false
    val roots = comments.page.value?.items ?: return false
    val parentId = comment.parentId ?: return roots.contains(comment)
    val parent = roots.find { it.id == parentId && it.status == CommentVisibility.VISIBLE } ?: return false
    val page = comments.replyPages[parentId]
    return page?.failure == null && (page?.value?.items ?: parent.replies).contains(comment)
}
