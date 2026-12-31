package com.floopel.feature.traveler.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import coil3.compose.SubcomposeAsyncImageContent
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.component.FloopelRatingRow
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.feature.auth.GoogleLinkRequiredCode
import com.floopel.feature.traveler.feature.auth.LogoutLifecyclePolicy
import com.floopel.feature.traveler.presentation.catalog.catalogCount
import com.floopel.feature.traveler.presentation.catalog.catalogScore
import com.floopel.feature.traveler.resources.*
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock

@Composable
internal fun s(resource: StringResource, vararg args: Any): String = stringResource(resource, *args)

@Composable
internal fun placeCount(count: Int, places: Boolean = false): String =
    if (count == 1) s(if (places) Res.string.one_place else Res.string.one_spot)
    else s(if (places) Res.string.journal_places else Res.string.spot_total, count)

@Composable
internal fun itinerarySummary(days: Int, stops: Int, places: Boolean = false): String {
    val duration = com.floopel.feature.traveler.presentation.trip.dayTotal(days)
    val count = placeCount(stops, places)
    return "$duration · $count"
}

@Composable
internal fun SectionTitle(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        if (action != null) TextButton(onAction, Modifier.heightIn(min = 48.dp)) { Text(action) }
    }
}

@Composable
internal fun Body(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun ReaderStatusLabel(label: String, filled: Boolean = false) {
    Surface(shape = FloopelShape.chip, color = if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        border = if (filled) null else androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.onSurfaceVariant)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (filled) Icon(FloopelIcons.Check, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onPrimary)
            Text(label, style = MaterialTheme.typography.labelLarge,
                color = if (filled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun rememberTravelerImageRequest(url: String?): ImageRequest? {
    val context = LocalPlatformContext.current
    val reduced = LocalTravelerReduceMotion.current
    return remember(context, url, reduced) {
        if (url.isNullOrBlank()) null else ImageRequest.Builder(context).data(url)
            .crossfade(if (reduced) 0 else 180).build()
    }
}

@Composable
internal fun Media(url: String?, modifier: Modifier, description: String? = null,
    placeholderIcon: androidx.compose.ui.graphics.vector.ImageVector = FloopelIcons.CollectionsBookmark,
    contentScale: ContentScale = ContentScale.Crop, placeholderLabel: String? = null, placeholderIconSize: androidx.compose.ui.unit.Dp = 24.dp,
    onImageReady: (Boolean) -> Unit = {}) {
    @Composable fun Placeholder() {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLow), Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(placeholderIcon, description, Modifier.size(placeholderIconSize), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                if (placeholderLabel != null) Body(placeholderLabel)
            }
        }
    }
    Box(modifier) {
        val request = rememberTravelerImageRequest(url)
        if (request == null) Placeholder() else SubcomposeAsyncImage(request, description,
            modifier = Modifier.fillMaxSize(), contentScale = contentScale,
            success = { SubcomposeAsyncImageContent(Modifier.fillMaxSize()) },
            onSuccess = { onImageReady(true) }, onError = { onImageReady(false) },
            loading = { LoadingBlock(Modifier.fillMaxSize(), shape = androidx.compose.ui.graphics.RectangleShape) }, error = { Placeholder() })
    }
}

@Composable
internal fun ActionRow(title: String, subtitle: String? = null, onClick: () -> Unit,
    leading: @Composable (() -> Unit)? = null, enabled: Boolean = true,
    titleStyle: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.titleSmall,
    minimumHeight: androidx.compose.ui.unit.Dp = 56.dp, verticalPadding: androidx.compose.ui.unit.Dp = 10.dp,
    onClickLabel: String? = null, trailing: @Composable () -> Unit = {
        Icon(FloopelIcons.ChevronRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }) {
    Row(Modifier.fillMaxWidth().heightIn(min = minimumHeight).clip(FloopelShape.card)
        .clickable(enabled = enabled, role = Role.Button, onClickLabel = onClickLabel, onClick = onClick)
        .padding(vertical = verticalPadding),
        horizontalArrangement = Arrangement.spacedBy(FloopelSpace.medium), verticalAlignment = Alignment.CenterVertically) {
        leading?.invoke()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = titleStyle)
            if (!subtitle.isNullOrBlank()) Body(subtitle)
        }
        trailing()
    }
}

@Composable
internal fun InfoCard(text: String) {
    Surface(shape = FloopelShape.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Body(text, Modifier.fillMaxWidth().padding(FloopelSpace.large))
    }
}

@Composable
internal fun retrySecondsRemaining(deadline: Long): Int {
    var current by remember(deadline) { mutableLongStateOf(Clock.System.now().toEpochMilliseconds()) }
    LaunchedEffect(deadline) {
        while (current < deadline) {
            delay(minOf(1000L, deadline - current))
            current = Clock.System.now().toEpochMilliseconds()
        }
    }
    return ((deadline - current + 999) / 1000).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
}

// Full-width pages only. Forms, sheets and list items already own their gutters.
internal val PageErrorInset = Modifier.padding(horizontal = FloopelSpace.gutter, vertical = FloopelSpace.medium)

@Composable
internal fun ErrorPanel(failure: ReadFailure, retry: (() -> Unit)?) {
    ReadErrors(failure, retry = retry)
}

/** Only combine reads owned by the same retry action. Never replay a write here. */
@Composable
internal fun ReadErrors(
    vararg failures: ReadFailure?,
    modifier: Modifier = Modifier,
    retry: (() -> Unit)?,
) {
    val pending = failures.filterNotNull()
    if (pending.isEmpty()) return
    val remaining = retrySecondsRemaining(pending.maxOf { it.retryAtMillis })
    val messages = pending.map { errorMessage(it, remaining) }.distinct()
    ErrorNotice(messages.joinToString("\n"), modifier, remaining, retry)
}

@Composable
internal fun ErrorNotice(
    message: String,
    modifier: Modifier = Modifier,
    remaining: Int = 0,
    retry: (() -> Unit)? = null,
    retryModifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.fillMaxWidth().testTag("error-panel")
            .background(MaterialTheme.colorScheme.errorContainer, FloopelShape.publicationCover)
            .semantics { liveRegion = LiveRegionMode.Polite }.padding(FloopelSpace.large)) {
            Text(message, Modifier.fillMaxWidth().testTag("error-message"), color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp,
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
        }
        if (retry != null) FloopelButton(s(Res.string.retry), retry, retryModifier.fillMaxWidth(),
            enabled = remaining == 0, inset = false)
    }
}

@Composable
internal fun errorMessage(failure: ReadFailure, remaining: Int): String =
    when {
        failure.code == "STARTUP_STORAGE" -> s(Res.string.startup_storage_error)
        failure.code == "EMPTY_ITINERARY" -> s(Res.string.publication_empty)
        failure.code == "TARGET_UNAVAILABLE" -> s(Res.string.notification_unavailable)
        failure.code == "IMAGE_UNAVAILABLE" -> s(Res.string.image_unavailable)
        failure.code == "MEDIA_PROCESSING" -> s(Res.string.image_processing)
        failure.code == "PENDING_OPERATION" -> s(Res.string.pending_operation)
        failure.code == "EXPIRED_OPERATION" -> s(Res.string.expired_operation)
        failure.code == "GOOGLE_UNAVAILABLE" -> s(Res.string.google_sign_in_interrupted)
        failure.code == "GOOGLE_CHALLENGE_INVALID" -> s(Res.string.google_challenge_expired)
        failure.code == GoogleLinkRequiredCode -> s(Res.string.google_link_requires_account_sign_in)
        failure.code == "GOOGLE_CREDENTIAL_INVALID" -> s(Res.string.google_link_verification_failed)
        failure.code == "GOOGLE_LINK_CHALLENGE_EXPIRED" -> s(Res.string.google_link_challenge_expired)
        failure.code == "GOOGLE_LINK_INCORRECT_PASSWORD" -> s(Res.string.google_link_password_invalid)
        failure.code == "GOOGLE_LINK_CONFLICT" -> s(Res.string.google_link_conflict)
        failure.code == "GOOGLE_LINK_NOT_CONFIRMED" -> s(Res.string.google_link_not_confirmed)
        failure.code == LogoutLifecyclePolicy.UnconfirmedCode -> s(Res.string.logout_unconfirmed)
        failure.code == "OWN_PUBLICATION" -> s(Res.string.publication_copy_own)
        failure.tripDescriptionChanged -> s(Res.string.trip_public_description_changed)
        failure.code == "TRIP_END_DATE_IN_PAST" || failure.status == 422 && failure.code == "VALIDATION" &&
            CatalogFieldIssue("ends_on", "not_in_past") in failure.fields -> s(Res.string.trip_end_date_past)
        failure.code == "TRIP_DATES_INVALID" -> s(Res.string.trip_dates_invalid)
        failure.code == "TRIP_TIMEZONE_INVALID" -> s(Res.string.trip_timezone_missing)
        failure.status == 401 -> s(Res.string.error_session)
        failure.status == 403 || failure.status == 404 -> s(Res.string.error_unavailable)
        failure.status == 409 -> s(Res.string.error_conflict)
        failure.status == 422 -> s(Res.string.error_validation)
        failure.status == 429 && remaining > 0 -> s(Res.string.error_rate, remaining)
        failure.status == 502 -> s(Res.string.error_contract)
        failure.status >= 500 -> s(Res.string.error_server)
        else -> s(Res.string.error_network)
    }

@Composable
internal fun <T> ReadContent(
    read: ReadState<T>, retry: () -> Unit,
    loading: @Composable () -> Unit,
    relatedFailure: ReadFailure? = null,
    errorModifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    // Refreshing cached content must not insert a new row or change parent spacing.
    if (read.failure != null || relatedFailure != null)
        ReadErrors(read.failure, relatedFailure, modifier = errorModifier, retry = retry)
    if (read.value != null || relatedFailure == null) ReadValue(read, loading, content)
}

/** For a section whose failures are already handled by the shared retry panel. */
@Composable
internal fun <T> ReadValue(
    read: ReadState<T>,
    loading: @Composable () -> Unit,
    content: @Composable (T) -> Unit,
) {
    if (read.value != null) content(read.value)
    else if (read.loading && read.failure == null) loading()
}

@Composable
internal fun EmptyContent(title: String = s(Res.string.empty_title), body: String = s(Res.string.empty_body), framed: Boolean = true) {
    val container = if (framed) Modifier.clip(FloopelShape.card).background(MaterialTheme.colorScheme.surfaceContainerLow)
        .padding(FloopelSpace.gutter) else Modifier
    Column(Modifier.fillMaxWidth().then(container), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = if (framed) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge)
        Body(body)
    }
}

@Composable
internal fun CatalogCard(entry: CatalogEntry, onClick: (() -> Unit)?, modifier: Modifier = Modifier, compact: Boolean = true, home: Boolean = false, framed: Boolean = true) {
    val clickLabel = entry.title
    val content: @Composable () -> Unit = {
        if (compact) Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = if (home) Alignment.CenterVertically else Alignment.Top) {
            Media(entry.coverUrl, Modifier.size(84.dp, 78.dp).clip(
                if (!framed && entry.coverUrl.isNullOrBlank()) androidx.compose.ui.graphics.RectangleShape else FloopelShape.media))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(clickLabel, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = if (home) FloopelCatalogTypography.compactTitle else MaterialTheme.typography.titleSmall.copy(lineHeight = 21.6.sp))
                val subtitle = when (entry.kind) {
                    CatalogKind.SPOT -> entry.locationName ?: entry.locations.joinToString { it.name }.takeIf(String::isNotBlank)
                    CatalogKind.LOCATION -> entry.locationName
                    else -> entry.subtitle
                }
                subtitle?.let { Text(it, style = if (home || !framed) FloopelCatalogTypography.metadata else MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                if (entry.kind != CatalogKind.LOCATION) Rating(entry, showUnknown = !framed)
            }
        } else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Media(entry.coverUrl, Modifier.fillMaxWidth().aspectRatio(1.8f).clip(FloopelShape.card))
            Text(entry.title, style = MaterialTheme.typography.titleLarge)
            entry.subtitle?.let { Body(it) }
        }
    }
    val shape = if (home) FloopelShape.locationCard else FloopelShape.card
    val color = if (compact && framed) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface
    if (onClick == null) Surface(modifier, shape = shape, color = color, content = content)
    else Surface(onClick = onClick, modifier = modifier, shape = shape, color = color, content = content)
}

@Composable
internal fun Rating(entry: CatalogEntry, detail: Boolean = false, list: Boolean = false, compactComments: Boolean = false, inline: Boolean = false, showUnknown: Boolean = false,
    starTint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary) {
    val decimal = s(Res.string.catalog_decimal_separator)
    val score = entry.aiReference?.takeUnless { it.suppressed }?.score
        ?.takeIf { it.isFinite() && it in 0.0..5.0 }?.let { catalogScore(it, decimal) }
    val count = entry.commentCount?.takeIf { it >= 0 }
    val comments = count?.let { if (compactComments) catalogCount(it, decimal) else s(Res.string.catalog_comments_label, catalogCount(it, decimal)) }
    val description = listOfNotNull(score?.let { s(Res.string.reference_rating, it) },
        count?.let { s(Res.string.comments_count, it) }).joinToString(", ")
    FloopelRatingRow(if (list || showUnknown) score ?: s(Res.string.spot_rating_unknown) else score,
        if (list || showUnknown) comments ?: s(Res.string.catalog_comments_label, s(Res.string.spot_rating_unknown)) else comments,
        description.ifBlank { s(Res.string.spot_rating_unavailable) },
        modifier = Modifier.fillMaxWidth().testTag("catalog-rating-${entry.id}"), detail = detail, list = list, starTint = starTint,
        inlineSummary = if (inline) "${score ?: s(Res.string.spot_rating_unknown)} · ${comments ?: s(Res.string.catalog_comments_label, s(Res.string.spot_rating_unknown))}" else null)
}
