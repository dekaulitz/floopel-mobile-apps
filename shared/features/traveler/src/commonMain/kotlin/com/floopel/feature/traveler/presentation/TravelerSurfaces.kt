package com.floopel.feature.traveler.presentation

import com.floopel.core.designsystem.component.FloopelNavigationIconButton
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import com.floopel.core.designsystem.component.FloopelRadioRow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.floopel.feature.traveler.presentation.home.JournalIcon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.FloopelMediaSize
import com.floopel.feature.traveler.resources.*

/** A single choice commits on tap. Closing the sheet never changes the active filter. */
@Composable
internal fun <T> TravelerChoiceSheet(
    title: String,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    optionTag: (T) -> String,
    dismiss: () -> Unit,
    select: (T) -> Unit,
) {
    TravelerSheet(title, dismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).selectableGroup()) {
            options.forEach { option ->
                FloopelRadioRow(option == selected, afterSheetHide {
                    dismiss()
                    if (option != selected) select(option)
                }, Modifier.testTag(optionTag(option))) {
                    Text(label(option), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TravelerSheet(
    title: String,
    dismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val exit = rememberSheetExit(dismiss)
    ModalBottomSheet(
        onDismissRequest = exit::hidden,
        sheetState = exit.state,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(modifier.fillMaxWidth().imePadding().padding(start = 20.dp, end = 20.dp, bottom = 16.dp)
            .semantics { paneTitle = title }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                FloopelNavigationIconButton(exit::close) { Icon(FloopelIcons.Close, s(Res.string.close)) }
            }
            CompositionLocalProvider(LocalSheetExit provides exit) { content() }
        }
    }
}

/** The title and actions stay visible while the body scrolls above the keyboard. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun JournalActionSheet(
    title: String,
    close: () -> Unit,
    footer: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val exit = rememberSheetExit(close)
    ModalBottomSheet(onDismissRequest = exit::hidden, sheetState = exit.state,
        containerColor = colors.surface, dragHandle = null, shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)) {
        Column(Modifier.fillMaxWidth().imePadding().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 20.dp)
            .semantics { paneTitle = title }) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge,
                    fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
                FloopelNavigationIconButton(exit::close) {
                    Box(Modifier.size(40.dp).background(colors.surfaceContainerLow, CircleShape),
                        contentAlignment = Alignment.Center) {
                        JournalIcon("panel_close", 18.dp, colors.primary, s(Res.string.close))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
            Spacer(Modifier.height(12.dp))
            CompositionLocalProvider(LocalSheetExit provides exit) { footer() }
        }
    }
}

/** Bounded body allows the action row to remain reachable with the keyboard open. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConfirmationSheet(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
) {
    val exit = rememberSheetExit(onDismissRequest)
    ModalBottomSheet(exit::hidden, sheetState = exit.state,
        containerColor = MaterialTheme.colorScheme.surface) {
        Column(modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ProvideTextStyle(MaterialTheme.typography.titleLarge, title)
            Box(Modifier.weight(1f, fill = false)) { ProvideTextStyle(MaterialTheme.typography.bodyMedium, text) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                CompositionLocalProvider(LocalSheetExit provides exit) {
                    if (dismissButton != null) Box(Modifier.weight(1f, fill = false)) { dismissButton() }
                    Box(Modifier.weight(1f, fill = false)) { confirmButton() }
                }
            }
        }
    }
}

internal val LocalTravelerReduceMotion = staticCompositionLocalOf { false }

@Composable
internal fun skeletonPhase(): State<Float> {
    if (LocalTravelerReduceMotion.current) return remember { mutableFloatStateOf(0f) }
    return rememberInfiniteTransition(label = "loading").animateFloat(0f, 1f,
        infiniteRepeatable(tween(1450, easing = LinearEasing)), label = "highlight")
}

@Composable
internal fun LoadingBlock(
    modifier: Modifier, phase: State<Float> = skeletonPhase(), journalProgress: Boolean = false,
    shape: Shape = RoundedCornerShape(12.dp), onDarkCover: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val light = colors.surface.luminance() > .5f
    val base = when {
        onDarkCover -> Color.White.copy(alpha = .12f)
        journalProgress && light -> Color(0xFFE8E8F0)
        else -> lerp(colors.surface, colors.outlineVariant, if (light) .55f else .72f)
    }
    val highlight = when {
        onDarkCover -> Color.White.copy(alpha = .16f)
        light -> lerp(base, colors.surface, .8f)
        else -> lerp(base, colors.onSurface, .16f)
    }
    val block = modifier.clip(shape).background(base)
    if (LocalTravelerReduceMotion.current) {
        Spacer(block)
        return
    }
    // A single band crosses the page. Different sized lines share the same position and velocity.
    // Position and phase are read only in the draw pass, never on each recomposition or layout.
    val left = remember { mutableFloatStateOf(0f) }
    val viewport = remember { mutableFloatStateOf(0f) }
    Spacer(block.onGloballyPositioned {
        left.floatValue = it.positionInRoot().x
        viewport.floatValue = it.findRootCoordinates().size.width.toFloat()
    }.drawWithCache {
        val band = 176.dp.toPx()
        val clear = highlight.copy(alpha = 0f)
        val sheen = Brush.horizontalGradient(listOf(clear, highlight, clear), 0f, band)
        val rtl = layoutDirection == LayoutDirection.Rtl
        onDrawBehind {
            val width = viewport.floatValue
            val sweep = phase.value * (width + band)
            val origin = (if (rtl) width - sweep else sweep - band) - left.floatValue
            if (origin < size.width && origin + band > 0f) {
                translate(left = origin) { drawRect(sheen, size = size.copy(width = band)) }
            }
        }
    })
}

@Composable
internal fun LoadingLayout(modifier: Modifier = Modifier, content: @Composable ColumnScope.(State<Float>) -> Unit) {
    val label = s(Res.string.loading)
    val phase = skeletonPhase()
    val reduced = LocalTravelerReduceMotion.current
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(reduced) {
        if (reduced) alpha.snapTo(1f)
        else alpha.animateTo(1f, tween(160, delayMillis = 90, easing = LinearOutSlowInEasing))
    }
    Column(modifier.fillMaxWidth().testTag("loading-rows").graphicsLayer { this.alpha = if (reduced) 1f else alpha.value }
        .clearAndSetSemantics {
            contentDescription = label
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        }) { content(phase) }
}

@Composable
internal fun LoadingRows(rows: Int = 3, modifier: Modifier = Modifier, avatar: Boolean = false) {
    LoadingLayout(modifier) { phase -> LoadingListItems(phase, rows, avatar) }
}

@Composable
internal fun LoadingListItems(phase: State<Float>, rows: Int, avatar: Boolean = false) {
    repeat(rows) { index ->
        if (index > 0) Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth().heightIn(min = if (avatar) 56.dp else 76.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (avatar) LoadingBlock(Modifier.size(40.dp), phase, shape = CircleShape)
            else LoadingBlock(Modifier.size(82.dp, 76.dp), phase)
            LoadingLines(phase)
        }
    }
}

@Composable
internal fun LoadingFormFields(count: Int) {
    LoadingLayout { phase ->
        repeat(count) { index ->
            if (index > 0) Spacer(Modifier.height(14.dp))
            LoadingBlock(Modifier.fillMaxWidth().height(56.dp), phase)
        }
    }
}

/** Confirmation readers share a title, supporting line, summary, and an action area. */
@Composable
internal fun LoadingSummary(withAvatar: Boolean = false) {
    LoadingLayout { phase ->
        SummaryHeading(phase)
        if (withAvatar) LoadingListItems(phase, 1, avatar = true)
        else LoadingBlock(Modifier.fillMaxWidth().height(72.dp), phase)
        Spacer(Modifier.height(14.dp))
        LoadingBlock(Modifier.fillMaxWidth().height(48.dp), phase)
        Spacer(Modifier.height(14.dp))
        LoadingBlock(Modifier.fillMaxWidth(.94f).height(14.dp), phase)
        Spacer(Modifier.height(8.dp))
        LoadingBlock(Modifier.fillMaxWidth(.66f).height(14.dp), phase)
        Spacer(Modifier.height(20.dp))
        LoadingBlock(Modifier.fillMaxWidth().height(48.dp), phase)
    }
}

@Composable
private fun SummaryHeading(phase: State<Float>) {
    Column(Modifier.fillMaxWidth().height(58.dp)) {
        LoadingBlock(Modifier.fillMaxWidth(.66f).height(20.dp), phase)
        Spacer(Modifier.height(8.dp))
        LoadingBlock(Modifier.fillMaxWidth(.44f).height(14.dp), phase)
    }
}

@Composable
internal fun InvitationReaderLoading() {
    LoadingLayout { phase ->
        SummaryHeading(phase)
        Row(Modifier.fillMaxWidth().height(80.dp).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            LoadingBlock(Modifier.size(40.dp), phase, shape = CircleShape)
            LoadingLines(phase)
        }
        Spacer(Modifier.height(14.dp))
        LoadingBlock(Modifier.fillMaxWidth(.92f).height(14.dp), phase)
        Spacer(Modifier.height(8.dp))
        LoadingBlock(Modifier.fillMaxWidth(.62f).height(14.dp), phase)
        Spacer(Modifier.height(8.dp))
        repeat(2) {
            Spacer(Modifier.height(14.dp))
            LoadingBlock(Modifier.fillMaxWidth().height(48.dp), phase)
        }
    }
}

@Composable
internal fun LoadingTextBlock(lines: Int = 2, modifier: Modifier = Modifier) {
    LoadingLayout(modifier.padding(vertical = 6.dp)) { phase ->
        repeat(lines) { index ->
            if (index > 0) Spacer(Modifier.height(9.dp))
            LoadingBlock(Modifier.fillMaxWidth(if (index == lines - 1) .56f else .9f).height(14.dp), phase)
        }
    }
}

@Composable
internal fun LoadingTextRows(rows: Int = 3) {
    LoadingLayout { phase ->
        repeat(rows) { index ->
            Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.CenterStart) {
                LoadingBlock(Modifier.fillMaxWidth(if (index % 2 == 0) .58f else .4f).height(14.dp), phase)
            }
        }
    }
}

@Composable
internal fun RowScope.LoadingLines(phase: State<Float>, metadata: Boolean = false) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (metadata) LoadingBlock(Modifier.fillMaxWidth(.36f).height(12.dp), phase)
        LoadingBlock(Modifier.fillMaxWidth(.76f).height(16.dp), phase)
        LoadingBlock(Modifier.fillMaxWidth(.52f).height(12.dp), phase)
    }
}

@Composable
internal fun PublicationLoadingCard(phase: State<Float>) {
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp).height(48.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        LoadingBlock(Modifier.size(40.dp), phase, shape = CircleShape)
        LoadingLines(phase)
        LoadingBlock(Modifier.widthIn(max = 84.dp).fillMaxWidth(.24f).height(12.dp), phase)
    }
    LoadingBlock(Modifier.fillMaxWidth().height(FloopelMediaSize.publicationCover), phase, shape = RoundedCornerShape(17.dp))
    Spacer(Modifier.height(9.dp))
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

/** Some feeds contain a single Column inside a lazy item. Trigger only when the
 * clipped trailing edge reaches the viewport, never just because it is composed. */
@Composable
internal fun NextPage(cursor: Any?, read: ReadState<*>, request: () -> Unit,
    placeholder: @Composable () -> Unit,
) {
    if (cursor == null) return
    var visible by remember { mutableStateOf(false) }
    val currentRequest by rememberUpdatedState(request)
    val ready = !read.loading && read.failure == null
    val latestReady by rememberUpdatedState(ready)
    LaunchedEffect(cursor, visible) {
        if (visible && latestReady) currentRequest()
    }
    Column(Modifier.fillMaxWidth().testTag("list-continuation")
        .onGloballyPositioned { visible = it.isAttached && !it.boundsInWindow().isEmpty }) {
        if (read.loading && read.failure == null) {
            Box(Modifier.fillMaxWidth().testTag("append-skeleton")) { placeholder() }
        } else Spacer(Modifier.height(12.dp))
    }
}
