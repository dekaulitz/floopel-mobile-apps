package com.floopel.feature.traveler.presentation.search

import com.floopel.feature.traveler.presentation.rememberSheetExit
import com.floopel.feature.traveler.presentation.LocalSheetExit
import com.floopel.feature.traveler.presentation.LoadingTextRows
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.FloopelRadioRow
import com.floopel.core.designsystem.component.FloopelSearchField
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.domain.model.SpotCategory
import com.floopel.feature.traveler.presentation.Body
import com.floopel.feature.traveler.presentation.ErrorPanel
import com.floopel.feature.traveler.presentation.LoadingRows
import com.floopel.feature.traveler.presentation.ReadState
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.presentation.s
import com.floopel.feature.traveler.resources.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SearchChoiceSheet(
    title: String, dismiss: () -> Unit, modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val exit = rememberSheetExit(dismiss)
    ModalBottomSheet(
        onDismissRequest = exit::hidden,
        sheetState = exit.state,
        containerColor = colors.surface,
        scrimColor = Color(0x52101025),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        dragHandle = null,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact = maxHeight < 460.dp * LocalDensity.current.fontScale
            val limit = if (compact) maxHeight else maxHeight * .84f
            Column(modifier.fillMaxWidth().heightIn(max = limit).navigationBarsPadding()
                .semantics { paneTitle = title }.padding(horizontal = 20.dp)) {
                if (!compact) {
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.size(32.dp, 4.dp).align(Alignment.CenterHorizontally)
                        .background(colors.onSurfaceVariant, FloopelShape.pill))
                    Spacer(Modifier.height(5.dp))
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleLarge, fontSize = 20.sp, lineHeight = 26.sp,
                        fontWeight = FontWeight.Bold)
                    IconButton(exit::close) { Icon(FloopelIcons.Close, s(Res.string.close)) }
                }
                if (!compact) Spacer(Modifier.height(7.dp))
                androidx.compose.runtime.CompositionLocalProvider(LocalSheetExit provides exit) { content() }
                if (!compact) Spacer(Modifier.height(7.dp))
            }
        }
    }
}

@Composable
internal fun CategoryPicker(
    options: ReadState<List<SpotCategory>>, selectedCategory: SpotCategory?,
    onClose: () -> Unit, onRetry: () -> Unit, onSelect: (SpotCategory?) -> Unit,
) {
    val all = remember(options.value) { options.value.orEmpty().sortedBy { it.label.lowercase() } }
    var query by remember { mutableStateOf("") }
    val matches = remember(all, query) { all.filter { it.label.contains(query.trim(), ignoreCase = true) } }
    val searching = query.isNotBlank()
    SearchChoiceSheet(s(Res.string.home_search_category), onClose, Modifier.testTag("home-search-category-sheet")) {
        val focus = androidx.compose.ui.platform.LocalFocusManager.current
        val exit = LocalSheetExit.current
        fun choose(category: SpotCategory?) {
            focus.clearFocus()
            if (exit == null) onSelect(category) else exit.finish { onSelect(category) }
        }
        if (all.size > 6) {
            Box(contentAlignment = Alignment.CenterEnd) {
                val shape = FloopelShape.action
                Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow, shape)
                    .padding(end = if (query.isEmpty()) 0.dp else 48.dp)) {
                    FloopelSearchField(query, { query = it }, s(Res.string.home_search_category_hint),
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("home-search-category-input"),
                        shape = shape, textStyle = MaterialTheme.typography.bodyLarge,
                        leadingIcon = { JournalIcon("search_directory", 20.dp, MaterialTheme.colorScheme.primary) })
                }
                if (query.isNotEmpty()) IconButton({ query = "" }, Modifier.testTag("home-search-category-clear-query")) {
                    Icon(FloopelIcons.Close, s(Res.string.home_search_clear_query), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (options.value != null) {
            val count = when {
                searching && matches.size == 1 -> s(Res.string.home_search_category_one_match)
                searching -> s(Res.string.home_search_category_matches, matches.size)
                matches.isEmpty() -> s(Res.string.home_search_category_single)
                else -> s(Res.string.home_search_category_count, matches.size + 1)
            }
            Text(count, Modifier.padding(top = 9.dp, bottom = 7.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 18.sp,
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val list = rememberLazyListState()
        LaunchedEffect(all, query, selectedCategory) {
            val selected = if (searching) -1 else all.indexOfFirst { it.slug == selectedCategory?.slug }
            list.scrollToItem(selected + 1)
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(min = 82.dp).selectableGroup(), state = list) {
            if (!searching) item("all") {
                SearchOption("home-search-category-all", s(Res.string.home_search_all_categories), selectedCategory == null) { choose(null) }
            }
            if (options.loading) item { LoadingTextRows() }
            options.failure?.let { item { ErrorPanel(it, onRetry) } }
            if (options.value != null && matches.isEmpty()) item {
                Body(s(Res.string.home_search_category_empty), Modifier.padding(vertical = 16.dp))
            }
            items(matches, key = { "category-${it.slug}" }) { option ->
                SearchOption("home-search-category-${option.slug}", option.label, option.slug == selectedCategory?.slug) {
                    choose(option)
                }
            }
        }
    }
}

@Composable
internal fun SearchOption(tag: String, label: String, selected: Boolean, select: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    FloopelRadioRow(selected, select, Modifier.fillMaxWidth().clip(FloopelShape.action)
        .background(if (selected) colors.primaryContainer else Color.Transparent)
        .heightIn(min = 52.dp).testTag(tag).padding(horizontal = 8.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) colors.primary else colors.onSurface)
    }
}
