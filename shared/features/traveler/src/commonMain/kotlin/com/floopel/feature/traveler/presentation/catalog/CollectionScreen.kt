package com.floopel.feature.traveler.presentation.catalog

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*
import kotlin.time.Clock
import kotlinx.coroutines.delay

/** Collection reader, Figma 04. The standalone title comes from the published introduction. */
@Composable
internal fun CollectionScreen(state: TravelerState, model: TravelerViewModel) {
    val read = state.detail
    if (read.value == null && read.failure != null) {
        CollectionReadState(read.failure, model::refresh) { model.open(TravelerRoute(Destination.COMMUNITY)) }
        return
    }
    LazyColumn(Modifier.fillMaxSize().testTag("collection-content"),
        contentPadding = PaddingValues(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp)) {
        if (read.loading && read.value == null) item { CatalogDetailLoading(184.dp) }
        read.failure?.let { item { ErrorPanel(it, model::refresh) } }
        read.value?.let { entry ->
            item(key = "cover") { Media(entry.coverUrl,
                Modifier.fillMaxWidth().height(184.dp).clip(FloopelShape.card).testTag("collection-cover"),
                placeholderIcon = FloopelIcons.CollectionsBookmark) }
            val members = entry.related.distinctBy { it.kind to it.id }
            val source = state.stack.getOrNull(state.stack.lastIndex - 1)?.takeIf {
                it.destination == Destination.DETAIL && it.extra == CatalogKind.SPOT.name
            }
            val fromSpot = source?.let { route ->
                members.firstOrNull { it.kind == CatalogKind.SPOT && it.id.isNotBlank() &&
                    (it.id == route.id || (it.slug.isNotBlank() && it.slug == route.slug && route.id == route.slug)) }
            }
            item(key = "intro") { CollectionIntro(entry) }
            itemsIndexed(members, key = { _, member -> "member-${member.kind}-${member.id}" }) { index, member ->
                if (member.kind == CatalogKind.SPOT) {
                    DirectoryRow(member, Modifier.testTag("collection-member-${member.id}"), collectionMember = true,
                        showDivider = index < members.lastIndex) { model.openEntry(member) }
                } else Box(Modifier.padding(vertical = 14.dp)) { CatalogCard(member, { model.openEntry(member) }) }
            }
            item(key = "actions") {
                Column(Modifier.fillMaxWidth().padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (fromSpot != null) FloopelButton(s(Res.string.collection_build_plan), {
                        model.open(TravelerRoute(Destination.PICK_PLAN, extra = fromSpot.id, slug = fromSpot.slug))
                    }, Modifier.fillMaxWidth().testTag("collection-plan"), enabled = !state.busy && !read.loading && read.failure == null, inset = false)
                    FloopelButton(s(Res.string.journal_all_collections), {
                        if (state.stack.getOrNull(state.stack.lastIndex - 1)?.let { it.destination == Destination.CATALOG &&
                                it.extra == CatalogKind.COLLECTION.name && it.id.isBlank() } == true) model.back()
                        else model.open(TravelerRoute(Destination.CATALOG, extra = CatalogKind.COLLECTION.name))
                    }, Modifier.fillMaxWidth(), secondary = true, inset = false, outlineColor = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

@Composable
private fun CollectionIntro(entry: CatalogEntry) {
    val blocks = remember(entry.bodyHtml) { richBlocks(entry.bodyHtml.orEmpty()) }
    val heading = (blocks.firstOrNull() as? RichBlock.Paragraph)?.takeIf { it.headingLevel != null }
    val body = if (heading == null) blocks else blocks.drop(1)
    val coverage = entry.locations.map { it.name }.filter(String::isNotBlank).distinct().joinToString(" · ")
        .ifBlank { entry.locationName.orEmpty() }
    val summary = listOfNotNull(entry.directoryLabel(), coverage.takeIf(String::isNotBlank)).joinToString(" · ")
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (heading != null || summary.isNotBlank()) Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            if (heading != null) RichContent(listOf(heading), MaterialTheme.typography.titleLarge, true, 0.dp,
                headingStyle = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 24.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, lineHeightStyle = lines))
            if (summary.isNotBlank()) Text(summary, style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 14.sp, lineHeight = 19.sp, letterSpacing = (-0.14).sp, lineHeightStyle = lines,
                fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (body.isNotEmpty()) RichContent(body, MaterialTheme.typography.bodyLarge.copy(
            lineHeight = 22.sp, fontSize = 16.sp, letterSpacing = (-0.24).sp, lineHeightStyle = lines,
            textMotion = TextMotion.Animated), legalHeadings = false, blockSpacing = 14.dp)
    }
}

@Composable
internal fun EmptyCollection(explore: () -> Unit) {
    CollectionStateLayout(s(Res.string.collection_empty_title), s(Res.string.collection_empty_body)) {
        FloopelButton(s(Res.string.collection_explore_spots), explore, Modifier.fillMaxWidth())
    }
}

@Composable
private fun CollectionReadState(failure: ReadFailure, retry: () -> Unit, community: () -> Unit) {
    val unavailable = failure.status == 403 || failure.status == 404
    var now by remember { mutableLongStateOf(Clock.System.now().toEpochMilliseconds()) }
    LaunchedEffect(failure.retryAtMillis) { while (now < failure.retryAtMillis) { delay(1000); now = Clock.System.now().toEpochMilliseconds() } }
    CollectionStateLayout(s(if (unavailable) Res.string.collection_unavailable_title else Res.string.collection_retry_title),
        s(if (unavailable) Res.string.collection_unavailable_body else Res.string.collection_retry_body),
        artwork = if (unavailable) "collection_unavailable.svg" else "collection_search.svg") {
        if (!unavailable) FloopelButton(s(Res.string.retry), retry, Modifier.fillMaxWidth(), enabled = now >= failure.retryAtMillis)
        FloopelButton(s(Res.string.collection_back_community), community, Modifier.fillMaxWidth(), secondary = !unavailable)
    }
}

@Composable
private fun CollectionStateLayout(title: String, body: String, artwork: String = "collection_search.svg", actions: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().testTag("collection-read-state")) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.Center) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    var ready by remember(artwork) { mutableStateOf(false) }
                    AsyncImage(Res.getUri("files/$artwork"), null,
                        Modifier.size(184.dp, 122.667.dp).testTag(if (ready) "collection-artwork-ready" else "collection-artwork-loading"),
                        contentScale = ContentScale.Fit, onSuccess = { ready = true })
                }
                Text(title, Modifier.fillMaxWidth().semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                Text(body, style = FloopelCatalogTypography.detailMetadata, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        }
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp), content = actions)
    }
}
