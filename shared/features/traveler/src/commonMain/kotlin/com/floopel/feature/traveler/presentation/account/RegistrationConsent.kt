package com.floopel.feature.traveler.presentation.account

import com.floopel.feature.traveler.presentation.afterSheetHide
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.component.FloopelCheckboxRow
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.domain.model.LegalDocument
import com.floopel.feature.traveler.domain.model.RegistrationReferences
import com.floopel.feature.traveler.presentation.RichBody
import com.floopel.feature.traveler.presentation.s
import com.floopel.feature.traveler.resources.*

// Revalidate the accepted edition even after a saved-state restore with newer legal documents.
internal val LegalDocument.edition get() = "$type|$locale|$version|$hash"

@Composable
internal fun RegistrationConsent(
    refs: RegistrationReferences,
    termsAccepted: Boolean,
    privacyAccepted: Boolean,
    enabled: Boolean,
    open: String?,
    onOpen: (String?) -> Unit,
    onTerms: (Boolean) -> Unit,
    onPrivacy: (Boolean) -> Unit,
) {
    val terms = s(Res.string.legal_terms_label)
    val privacy = s(Res.string.legal_privacy_label)
    val count = listOf(termsAccepted, privacyAccepted).count { it }
    Column(Modifier.fillMaxWidth().padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(s(Res.string.account_consent_heading), Modifier.weight(1f), style = consentText())
            Text(s(Res.string.account_consent_count, count), Modifier.testTag("registration-consent-count")
                .semantics { liveRegion = LiveRegionMode.Polite },
                style = consentLabel(), color = MaterialTheme.colorScheme.onSurface)
        }
        Surface(Modifier.fillMaxWidth(), shape = FloopelShape.card, color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 2.5.dp)) {
                ConsentRow("terms", terms, termsAccepted, enabled, onTerms) { onOpen("terms") }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ConsentRow("privacy", privacy, privacyAccepted, enabled, onPrivacy) { onOpen("privacy") }
            }
        }
    }
    if (open == null) return
    val isTerms = open == "terms"
    val document = if (isTerms) refs.terms else refs.privacy
    val agreed = if (isTerms) termsAccepted else privacyAccepted
    key(document.edition) {
        AccountChoiceSheet(if (isTerms) terms else privacy, "registration-document", { onOpen(null) }, tall = true) {
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(s(Res.string.legal_version_locale, document.version, document.locale.uppercase()),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                RichBody(document.contentHtml, MaterialTheme.typography.bodyLarge, legalHeadings = true)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            FloopelButton(s(if (agreed) Res.string.account_consent_return else Res.string.account_consent_accept), afterSheetHide {
                if (!agreed) {
                    if (isTerms) onTerms(true) else onPrivacy(true)
                }
                onOpen(null)
            }, Modifier.fillMaxWidth().padding(top = 10.dp).testTag("registration-document-action"), enabled = enabled)
        }
    }
}

@Composable
private fun ConsentRow(
    type: String,
    title: String,
    agreed: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
    onRead: () -> Unit,
) {
    val check = s(Res.string.account_consent_check, title)
    val read = s(Res.string.account_consent_read_document, title)
    val focus = LocalFocusManager.current
    Row(Modifier.fillMaxWidth().heightIn(min = 58.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FloopelCheckboxRow(agreed, title, onChange, Modifier.weight(1f)
            .testTag("registration-accept-$type").semantics { contentDescription = check }, enabled,
            rounded = true, compact = true, labelStyle = consentText())
        TextButton({ focus.clearFocus(); onRead() },
            Modifier.heightIn(min = 48.dp).testTag("registration-read-$type").semantics { contentDescription = read },
            contentPadding = PaddingValues(4.dp), enabled = enabled) {
            Text(s(Res.string.account_consent_read), style = consentLabel())
            Icon(FloopelIcons.ChevronRight, null, Modifier.size(16.dp))
        }
    }
}

@Composable
private fun consentText() = MaterialTheme.typography.titleSmall.copy(
    fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.225).sp)

@Composable
private fun consentLabel() = MaterialTheme.typography.labelMedium.copy(
    fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold)
