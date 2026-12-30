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
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.icons.FloopelIcons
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
                FloopelRadioRow(option == selected, {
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
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(modifier.fillMaxWidth().imePadding().padding(start = 20.dp, end = 20.dp, bottom = 16.dp)
            .semantics { paneTitle = title }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                FloopelNavigationIconButton(dismiss) { Icon(FloopelIcons.Close, s(Res.string.close)) }
            }
            content()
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
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface, dragHandle = null, shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)) {
        Column(Modifier.fillMaxWidth().imePadding().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 20.dp)
            .semantics { paneTitle = title }) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge,
                    fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
                FloopelNavigationIconButton(close) {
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
            footer()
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
    ModalBottomSheet(onDismissRequest, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface) {
        Column(modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ProvideTextStyle(MaterialTheme.typography.titleLarge, title)
            Box(Modifier.weight(1f, fill = false)) { ProvideTextStyle(MaterialTheme.typography.bodyMedium, text) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                if (dismissButton != null) Box(Modifier.weight(1f, fill = false)) { dismissButton() }
                Box(Modifier.weight(1f, fill = false)) { confirmButton() }
            }
        }
    }
}

internal val LocalTravelerReduceMotion = staticCompositionLocalOf { false }

@Composable
internal fun skeletonPhase(): State<Float> {
    if (LocalTravelerReduceMotion.current) return remember { mutableFloatStateOf(-1f) }
    return rememberInfiniteTransition(label = "loading").animateFloat(-.65f, 1.65f,
        infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "highlight")
}

@Composable
internal fun LoadingBlock(modifier: Modifier, phase: State<Float> = skeletonPhase(), journalProgress: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val base = if (journalProgress && colors.surface.luminance() > .5f) Color(0xFFE8E8F0)
        else lerp(colors.surface, colors.outlineVariant, .52f)
    val highlight = lerp(base, colors.surface, .72f)
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(base)) {
        if (!LocalTravelerReduceMotion.current) {
            // Keep the gradient's display list stable. Only move its layer between frames.
            val brush = remember(highlight) {
                Brush.horizontalGradient(listOf(highlight.copy(alpha = 0f), highlight, highlight.copy(alpha = 0f)))
            }
            Spacer(Modifier.matchParentSize().graphicsLayer {
                translationX = (phase.value - .5f) * size.width
            }.background(brush))
        }
    }
}

@Composable
internal fun LoadingLayout(modifier: Modifier = Modifier, content: @Composable ColumnScope.(State<Float>) -> Unit) {
    val label = s(Res.string.loading)
    val phase = skeletonPhase()
    val reduced = LocalTravelerReduceMotion.current
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(reduced) {
        if (!reduced) alpha.animateTo(1f, tween(180, delayMillis = 80))
    }
    Column(modifier.fillMaxWidth().testTag("loading-rows").graphicsLayer { this.alpha = if (reduced) 1f else alpha.value }
        .clearAndSetSemantics {
            contentDescription = label
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        }) { content(phase) }
}

@Composable
internal fun LoadingRows(rows: Int = 3) {
    LoadingLayout { phase ->
        repeat(rows) { index ->
            if (index > 0) Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LoadingBlock(Modifier.size(76.dp), phase)
                LoadingLines(phase)
            }
        }
    }
}

@Composable
internal fun RowScope.LoadingLines(phase: State<Float>, metadata: Boolean = false, footer: Boolean = false) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (metadata) LoadingBlock(Modifier.fillMaxWidth(.36f).height(12.dp), phase)
        LoadingBlock(Modifier.fillMaxWidth(.76f).height(16.dp), phase)
        LoadingBlock(Modifier.fillMaxWidth(.52f).height(12.dp), phase)
        if (footer) LoadingBlock(Modifier.fillMaxWidth(.44f).height(12.dp), phase)
    }
}

/** Some feeds contain a single Column inside a lazy item. Trigger only when the
 * clipped trailing edge reaches the viewport, never just because it is composed. */
@Composable
internal fun NextPage(cursor: Any?, read: ReadState<*>, request: () -> Unit) {
    if (cursor == null) return
    var visible by remember { mutableStateOf(false) }
    val currentRequest by rememberUpdatedState(request)
    val ready = !read.loading && read.failure == null
    val latestReady by rememberUpdatedState(ready)
    LaunchedEffect(cursor, visible) {
        if (visible && latestReady) currentRequest()
    }
    Box(Modifier.fillMaxWidth().heightIn(min = 12.dp).testTag("list-continuation")
        .onGloballyPositioned { visible = it.isAttached && !it.boundsInWindow().isEmpty }) {
        if (visible && read.loading) LoadingRows(1)
    }
}
