package com.floopel.feature.traveler.presentation.catalog

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.FloopelNavigationIconButton
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.feature.traveler.domain.model.CatalogPhoto
import com.floopel.feature.traveler.domain.model.adaptiveUrl
import com.floopel.feature.traveler.presentation.Media
import com.floopel.feature.traveler.presentation.s
import com.floopel.feature.traveler.resources.*
import kotlinx.coroutines.launch

/** The parent keys the viewer to one ordered set of publicly available images. */
@Composable
internal fun SpotPhotoViewer(title: String, photos: List<CatalogPhoto>, initialIndex: Int, close: () -> Unit) {
    val pager = rememberPagerState(initialPage = initialIndex) { photos.size }
    val strip = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val index = pager.currentPage
    val selected = photos[index]
    val multiple = photos.size > 1
    fun go(target: Int) {
        if (target in photos.indices) scope.launch { pager.animateScrollToPage(target) }
    }
    LaunchedEffect(pager.settledPage) {
        val current = pager.settledPage
        val layout = strip.layoutInfo
        if (multiple && layout.visibleItemsInfo.none { it.index == current && it.offset >= layout.viewportStartOffset &&
                it.offset + it.size <= layout.viewportEndOffset }) strip.animateScrollToItem(current)
    }
    val button = Color.White.copy(alpha = .10f)
    Surface(Modifier.fillMaxSize().testTag("spot-photo-viewer"), color = Color(0xFF10101A), contentColor = Color.White) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                FloopelNavigationIconButton(close, Modifier.testTag("gallery-close"), color = button) {
                    Icon(FloopelIcons.Close, s(Res.string.close))
                }
                Text(title, Modifier.weight(1f).padding(horizontal = 8.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium, fontSize = 17.sp, textAlign = TextAlign.Center,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                val position = s(Res.string.spot_gallery_position, index + 1, photos.size)
                Text("${index + 1} / ${photos.size}", Modifier.widthIn(min = 48.dp).clearAndSetSemantics {
                    contentDescription = position
                    liveRegion = LiveRegionMode.Polite
                }, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
            }
            HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f).testTag("gallery-pages"),
                key = { photos[it].assetId ?: photos[it].url }) { page ->
                val photo = photos[page]
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    Media(photo.adaptiveUrl(constraints.maxWidth, constraints.maxHeight, crop = false),
                        Modifier.fillMaxSize(), photo.alt.ifBlank { title }, FloopelIcons.Image,
                        contentScale = ContentScale.Fit, placeholderLabel = s(Res.string.photo_unavailable))
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 17.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (multiple) FloopelNavigationIconButton({ go(index - 1) }, Modifier.testTag("gallery-previous"),
                    enabled = index > 0, color = if (index > 0) button else button.copy(alpha = .03f)) {
                    Icon(FloopelIcons.ChevronRight, s(Res.string.spot_gallery_previous), Modifier.rotate(180f))
                }
                Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(selected.alt.ifBlank { title }, style = MaterialTheme.typography.labelLarge,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    val credit = listOfNotNull(selected.credit, selected.licenseLabel).filter(String::isNotBlank).joinToString(" · ")
                    if (credit.isNotBlank()) Text(credit, color = Color.White.copy(alpha = .8f),
                        style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                }
                if (multiple) FloopelNavigationIconButton({ go(index + 1) }, Modifier.testTag("gallery-next"),
                    enabled = index < photos.lastIndex, color = if (index < photos.lastIndex) button else button.copy(alpha = .03f)) {
                    Icon(FloopelIcons.ChevronRight, s(Res.string.spot_gallery_next))
                }
            }
            if (multiple) LazyRow(Modifier.fillMaxWidth().padding(bottom = 22.dp), state = strip,
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                itemsIndexed(photos, key = { _, item -> item.assetId ?: item.url }) { i, item ->
                    val label = s(Res.string.spot_gallery_position, i + 1, photos.size)
                    val outline = if (index == i) Modifier.border(2.dp, Color(0xFFC4C9FF), RoundedCornerShape(12.dp)) else Modifier
                    Box(Modifier.size(48.dp).testTag("gallery-thumb-$i").then(outline)
                        .selectable(index == i, role = Role.Button) { go(i) }
                        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
                        BoxWithConstraints(Modifier.size(40.dp).clip(RoundedCornerShape(8.dp))) {
                            Media(item.adaptiveUrl(constraints.maxWidth, constraints.maxHeight, crop = true), Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
    }
}
