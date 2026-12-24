package com.floopel.feature.traveler.presentation

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.feature.traveler.resources.*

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
                IconButton(dismiss) { Icon(FloopelIcons.Close, s(Res.string.close)) }
            }
            content()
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
private fun skeletonPhase(): State<Float> {
    if (LocalTravelerReduceMotion.current) return remember { mutableFloatStateOf(-1f) }
    return rememberInfiniteTransition(label = "loading").animateFloat(-0.45f, 1.45f,
        infiniteRepeatable(tween(1150, easing = LinearEasing)), label = "highlight")
}

@Composable
internal fun LoadingBlock(modifier: Modifier, phase: State<Float> = skeletonPhase()) {
    val base = MaterialTheme.colorScheme.outlineVariant
    val highlight = MaterialTheme.colorScheme.surfaceContainerLow
    Spacer(modifier.drawBehind {
        val x = size.width * phase.value
        val radius = 12.dp.toPx()
        drawRoundRect(Brush.linearGradient(listOf(base, highlight, base),
            start = Offset(x - size.width * .42f, 0f), end = Offset(x + size.width * .42f, size.height)),
            cornerRadius = CornerRadius(radius))
    })
}

@Composable
internal fun LoadingRows(rows: Int = 3) {
    val label = s(Res.string.loading)
    val phase = skeletonPhase()
    Column(Modifier.fillMaxWidth().testTag("loading-rows").clearAndSetSemantics {
        contentDescription = label
        progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
    }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(rows) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LoadingBlock(Modifier.size(76.dp), phase)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    LoadingBlock(Modifier.fillMaxWidth(.76f).height(16.dp), phase)
                    LoadingBlock(Modifier.fillMaxWidth(.52f).height(12.dp), phase)
                }
            }
        }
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
