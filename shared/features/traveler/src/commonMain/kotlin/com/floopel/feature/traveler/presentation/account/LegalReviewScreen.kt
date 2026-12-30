package com.floopel.feature.traveler.presentation.account

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.RoundedCornerShape
import com.floopel.core.designsystem.theme.FloopelCatalogTypography
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.core.designsystem.theme.FloopelShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.floopel.core.designsystem.component.*
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

private val documentLines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

/** Use only the served text. An excerpt is not a version comparison or a consent signal. */
@Composable
private fun DocumentExcerpt(html: String) {
    val excerpt = remember(html) {
        richBlocks(html).filterIsInstance<RichBlock.Paragraph>()
            .firstOrNull { it.headingLevel == null }?.spans?.joinToString("") { it.text }?.trim()
    }
    if (!excerpt.isNullOrBlank()) Text(excerpt, maxLines = 2, overflow = TextOverflow.Ellipsis,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp,
            fontWeight = FontWeight.Normal, letterSpacing = (-0.21).sp,
            textMotion = androidx.compose.ui.text.style.TextMotion.Animated, lineHeightStyle = documentLines))
}

@Composable
internal fun documentLanguage(locale: String) = when (locale.lowercase().substringBefore('-')) {
    "id" -> s(Res.string.profile_language_id)
    "en" -> s(Res.string.language_english)
    else -> locale
}

@Composable
internal fun LegalShield() {
    Surface(Modifier.size(48.dp).testTag("legal-shield"), shape = FloopelShape.card,
        color = MaterialTheme.colorScheme.primaryContainer) {
        Box(contentAlignment = Alignment.Center) { JournalIcon("settings_lock", 24.dp, MaterialTheme.colorScheme.primary) }
    }
}

/** Jurnal Jogja 2777:92800, 2777:92883 and 2777:92947. Settings keeps accepted documents readable without re-consent. */
@Composable
internal fun LegalReviewScreen(runtime: TravelerRuntime, language: String, fromSettings: Boolean,
    close: () -> Unit, logout: () -> Unit, backHandler: @Composable (Boolean, () -> Unit) -> Unit,
    foreground: LegalReviewViewModel? = null) {
    val model = foreground ?: viewModel(key = "legal-review") {
        LegalReviewViewModel(runtime.legal, runtime.legalDocuments, runtime.identity, runtime.newOperationKey)
    }
    val state by model.state.collectAsStateWithLifecycle()
    if (foreground == null) {
        LaunchedEffect(model, language, fromSettings) { model.open(language, fromSettings) }
        DisposableEffect(model) { onDispose { model.close() } }
        LaunchedEffect(state.completed) { if (state.completed) close() }
    }
    backHandler(true) {
        if (!state.submitting) {
            if (state.selected != null) model.backToList() else if (fromSettings) close()
        }
    }
    val selected = state.selected
    val heading = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp, lineHeight = 28.sp,
        fontWeight = FontWeight.Bold, letterSpacing = (-0.79).sp, lineHeightStyle = documentLines)
    val caption = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp,
        fontWeight = FontWeight.Medium, letterSpacing = 0.sp, lineHeightStyle = documentLines)
    Surface(Modifier.fillMaxSize().testTag("legal-review"), color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface) {
        Column(Modifier.fillMaxSize()) {
            if (state.submitting) {
                SystemChecking(s(Res.string.legal_saving), s(Res.string.journal_legal_checking),
                    topPadding = 26.dp, progressGap = 24.dp) {
                    JournalIcon("consent_shield", 48.dp, MaterialTheme.colorScheme.primary)
                }
                return@Column
            }
            if (fromSettings) JournalToolbar(s(when (selected?.type) {
                "terms" -> Res.string.legal_terms_label
                "privacy" -> Res.string.legal_privacy_label
                else -> Res.string.journal_documents
            }), { if (selected != null) model.backToList() else close() }, enabled = !state.submitting,
                titleStyle = FloopelCatalogTypography.toolbar.copy(letterSpacing = (-0.255).sp))
            val listScroll = rememberScrollState()
            val readerScroll = key(selected) { rememberScrollState() }
            val gap = when {
                fromSettings -> 14.dp
                selected != null -> 16.dp
                else -> 13.dp
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(if (selected == null) listScroll else readerScroll)
                .padding(start = 20.dp, end = 20.dp, top = if (!fromSettings) 28.dp else 12.dp,
                    bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(gap)) {
                if (selected != null) {
                    if (!fromSettings) {
                        LegalShield()
                        Text(s(if (selected.type == "terms") Res.string.legal_terms_label else Res.string.legal_privacy_label),
                            style = heading)
                    }
                    Text(s(Res.string.legal_version_locale, selected.version, documentLanguage(selected.locale)),
                        style = if (fromSettings) caption.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold,
                            letterSpacing = 0.72.sp) else caption.copy(fontSize = 14.sp, lineHeight = 19.sp, letterSpacing = (-0.14).sp),
                        color = MaterialTheme.colorScheme.primary)
                    val body = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp,
                        letterSpacing = (-0.24).sp, lineHeightStyle = documentLines)
                    val sectionTitle = body.copy(fontSize = 20.sp, lineHeight = 24.sp,
                        fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
                    val blocks = remember(selected.contentHtml) { richBlocks(selected.contentHtml) }
                    if (fromSettings) {
                        RichContent(blocks, body, true, gap, sectionTitle)
                    } else {
                        // Keep every paragraph, link and heading in its original order. A leading
                        // section can introduce the document, but is never labelled as a changelog.
                        val intro = if (blocks.size > 2 && (blocks[0] as? RichBlock.Paragraph)?.headingLevel != null &&
                            (blocks[1] as? RichBlock.Paragraph)?.let { it.headingLevel == null } == true) 2 else 0
                        if (intro > 0) RichContent(blocks.take(intro), body.copy(fontSize = 15.sp, lineHeight = 20.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = (-0.15).sp), true, gap,
                            FloopelCatalogTypography.toolbar.copy(letterSpacing = (-0.255).sp))
                        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow, contentColor = MaterialTheme.colorScheme.onSurface) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                // A document with an introduction can resume with an unheaded body.
                                // Use the actual title without attributing a change summary to the publisher.
                                if (intro > 0 && (blocks.getOrNull(intro) as? RichBlock.Paragraph)?.let { it.headingLevel == null } == true) {
                                    Text(s(if (selected.type == "terms") Res.string.legal_terms_label else Res.string.legal_privacy_label).uppercase(),
                                        style = caption.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.72.sp), color = MaterialTheme.colorScheme.primary)
                                }
                                RichContent(blocks.drop(intro), body, true, 12.dp, sectionTitle)
                            }
                        }
                    }
                    if (!fromSettings && !state.readOnly && !state.loading && !state.uncertain && state.failure == null &&
                        selected in state.documents && selected !in state.approvals) {
                        FloopelButton(s(Res.string.journal_legal_agree), { model.chooseFromReader(selected) },
                            Modifier.fillMaxWidth().testTag("legal-reader-agree"), inset = false)
                    }
                    FloopelButton(s(if (fromSettings) Res.string.journal_legal_return else Res.string.back), model::backToList,
                        Modifier.fillMaxWidth().testTag("legal-reader-back"), secondary = true, inset = false,
                        outlineColor = MaterialTheme.colorScheme.primaryContainer)
                } else if (state.readOnly && !state.loading && state.documents.isNotEmpty() && state.failure == null) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        state.documents.forEach { document ->
                            val terms = document.type == "terms"
                            JournalLink(s(if (terms) Res.string.legal_terms_label else Res.string.legal_privacy_label),
                                if (terms) "settings_book" else "settings_lock",
                                s(Res.string.journal_summary), compact = true) { model.select(document) }
                        }
                    }
                } else {
                    LegalShield()
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(s(if (state.readOnly) Res.string.legal_documents_heading else if (state.changed) Res.string.legal_changed_heading else Res.string.legal_review_heading),
                            Modifier.testTag("legal-heading"), style = heading)
                        Text(s(when {
                            state.readOnly -> Res.string.legal_read_only
                            state.documents.size == 2 -> Res.string.journal_legal_two
                            else -> Res.string.legal_review_body
                        }), color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp,
                                fontWeight = FontWeight.Normal, letterSpacing = (-0.15).sp, lineHeightStyle = documentLines))
                    }
                    if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth().testTag("legal-loading"))
                    if (!state.loading) state.documents.forEach { document ->
                        val title = s(if (document.type == "terms") Res.string.legal_terms_label else Res.string.legal_privacy_label)
                        val locale = documentLanguage(document.locale)
                        Surface(shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            color = MaterialTheme.colorScheme.surfaceContainerLow) {
                            Column(Modifier.fillMaxWidth().padding(start = 17.dp, end = 15.dp, top = 13.dp, bottom = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    .clickable(enabled = !state.submitting) { model.select(document) },
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(title, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, lineHeight = 20.sp,
                                            letterSpacing = (-0.225).sp, fontWeight = FontWeight.SemiBold, lineHeightStyle = documentLines))
                                        Text(s(Res.string.legal_version_locale, document.version, locale),
                                            style = caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(s(Res.string.journal_legal_read), style = caption.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary)
                                    JournalIcon("settings_arrow", 16.dp, MaterialTheme.colorScheme.primary)
                                }
                                if (!state.readOnly) {
                                    DocumentExcerpt(document.contentHtml)
                                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                        HorizontalDivider()
                                        val accessibleLabel = s(Res.string.legal_agree_document, title)
                                        FloopelCheckboxRow(document in state.approvals, s(Res.string.journal_legal_agree),
                                            { model.agree(document, it) }, Modifier.fillMaxWidth().testTag("legal-acknowledgement-" + document.type)
                                                .semantics { contentDescription = accessibleLabel },
                                            enabled = !state.submitting && !state.uncertain && state.failure == null,
                                            rounded = true, compact = true, labelStyle = MaterialTheme.typography.titleSmall.copy(
                                                fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = (-0.225).sp,
                                                fontWeight = FontWeight.SemiBold, lineHeightStyle = documentLines))
                                    }
                                }
                            }
                        }
                    }
                    if (!state.readOnly && !state.loading && state.documents.isNotEmpty()) {
                        Text(s(Res.string.journal_legal_count, state.documents.count { it in state.approvals }, state.documents.size),
                            Modifier.fillMaxWidth().testTag("legal-count"), textAlign = TextAlign.End,
                            style = caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (state.changed && !state.readOnly) InfoCard(s(Res.string.legal_changed_body))
                    state.failure?.let { failure ->
                        Text(s(if (state.uncertain) Res.string.legal_save_unknown else if (state.documents.isEmpty()) Res.string.legal_load_failed else Res.string.legal_save_failed), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp, lineHeight = 18.9.sp))
                        ErrorPanel(failure, model::refresh)
                    }
                    if (!state.readOnly && state.documents.isNotEmpty()) {
                        FloopelButton(s(Res.string.accept_continue), model::accept,
                            Modifier.fillMaxWidth().testTag("legal-accept"), inset = false, enabled = state.agreed && !state.submitting && !state.loading && !state.uncertain && state.failure == null,
                            colors = ButtonDefaults.buttonColors(
                                disabledContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = .48f),
                                disabledContentColor = MaterialTheme.colorScheme.onPrimary))
                    }
                    if (!fromSettings) TextButton(logout, Modifier.fillMaxWidth(), enabled = !state.submitting) { Text(s(Res.string.journal_logout)) }
                }
            }
        }
    }
}
