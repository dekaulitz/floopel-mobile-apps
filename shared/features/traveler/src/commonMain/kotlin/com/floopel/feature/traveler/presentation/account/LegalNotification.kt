package com.floopel.feature.traveler.presentation.account

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

private val noticeLines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

@Composable
private fun NoticeStatus(read: ReadState<*>, model: TravelerViewModel) {
    val failure = read.failure
    when {
        read.loading -> LoadingTextBlock(3, Modifier.padding(horizontal = 20.dp))
        failure?.status in setOf(403, 404) || failure == null ->
            UnavailableNotice(null, failure?.status == 403, model::returnToNotifications)
        else -> ErrorPanel(failure, model::refresh)
    }
}

@Composable
internal fun LegalNoticePreview(state: TravelerState, model: TravelerViewModel) {
    val read = state.notification
    val notice = read.value
    if (notice == null || read.loading || read.failure != null || !state.route.matchesNotice(notice)) {
        NoticeStatus(read, model)
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val terms = notice.legalReader?.id == "terms"
        val type = MaterialTheme.typography
        LegalShield()
        Text(s(Res.string.notice_required_on, notice.occurredAt.travelerDate()).uppercase(),
            style = type.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold,
                letterSpacing = 0.72.sp, lineHeightStyle = noticeLines), color = MaterialTheme.colorScheme.primary)
        Text(s(if (terms) Res.string.notice_terms_update else Res.string.notice_privacy_update),
            style = type.headlineSmall.copy(fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold,
                letterSpacing = (-0.79).sp, lineHeightStyle = noticeLines))
        Text(s(if (terms) Res.string.notice_terms_intro else Res.string.notice_privacy_intro),
            style = type.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp,
                letterSpacing = (-0.24).sp, lineHeightStyle = noticeLines,
                textMotion = androidx.compose.ui.text.style.TextMotion.Animated))
        FloopelButton(s(if (terms) Res.string.notice_terms_read else Res.string.notice_privacy_read),
            model::openNoticeDocument, Modifier.fillMaxWidth().testTag("notice-read-document"), inset = false)
        FloopelButton(s(Res.string.notice_return_inbox), model::returnToNotifications,
            Modifier.fillMaxWidth().testTag("notice-return-inbox"), secondary = true, inset = false)
    }
}

/** The inbox reader can acknowledge delivery, but it cannot grant consent. */
@Composable
internal fun InboxLegalReader(state: TravelerState, model: TravelerViewModel) {
    val document = state.visibleNoticeDocument
    Column(Modifier.fillMaxSize()) {
        JournalToolbar(s(if (state.route.id == "terms") Res.string.legal_terms_label else Res.string.legal_privacy_label),
            model::back)
        val blocks = remember(document) { document?.let { richBlocks(it.contentHtml) }.orEmpty() }
        if (document == null || blocks.isEmpty()) {
            NoticeStatus(state.noticeDocument, model)
            return@Column
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(s(Res.string.legal_version_locale, document.version, documentLanguage(document.locale)),
                modifier = Modifier.testTag("notice-document-edition"), color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.72.sp))
            val body = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp,
                letterSpacing = (-0.24).sp, lineHeightStyle = noticeLines)
            RichContent(blocks, body, true, 14.dp, body.copy(fontSize = 20.sp, lineHeight = 24.sp,
                fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp))
            LaunchedEffect(state.route, document) {
                withFrameNanos { }
                model.targetVisible(state.route)
            }
        }
    }
}
