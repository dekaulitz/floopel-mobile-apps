package com.floopel.feature.traveler.presentation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** Animate the incoming layer only. Never keep a previous screen, its effects or personal data alive. */
@Composable
internal fun Modifier.travelerEntrance(page: Any, depth: Int = 0): Modifier {
    if (LocalTravelerReduceMotion.current) return this
    val lastDepth = remember { mutableIntStateOf(-1) }
    val direction = remember(page) {
        if (lastDepth.intValue == -1) null else depth.compareTo(lastDepth.intValue)
    }
    SideEffect { lastDepth.intValue = depth }
    if (direction == null) return this
    val progress = remember(page) { Animatable(0f) }
    LaunchedEffect(progress) {
        progress.animateTo(1f, tween(if (direction == 0) 210 else 240, easing = LinearOutSlowInEasing))
    }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return graphicsLayer {
        val remaining = 1f - progress.value
        alpha = (progress.value * 1.35f).coerceAtMost(1f)
        if (direction == 0) {
            scaleX = 1f - .035f * remaining
            scaleY = scaleX
        } else {
            val sign = if (rtl) -direction else direction
            translationX = sign * 24.dp.toPx() * remaining
        }
    }
}

/** One indeterminate indicator for work with no known fraction, including uploads and other writes. */
@Composable
internal fun TravelerProgressBar(modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    val track = color.copy(alpha = .18f)
    if (LocalTravelerReduceMotion.current) {
        Canvas(modifier.testTag("action-progress").fillMaxWidth().height(4.dp).progressSemantics()) {
            drawRect(track)
            drawRect(color, topLeft = androidx.compose.ui.geometry.Offset(size.width / 3, 0f),
                size = size.copy(width = size.width / 3))
        }
    } else {
        LinearProgressIndicator(modifier.testTag("action-progress").fillMaxWidth().height(4.dp), color = color, trackColor = track,
            strokeCap = StrokeCap.Butt, gapSize = 0.dp)
    }
}

@Composable
internal fun TravelerSpinner(
    modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary, strokeWidth: Dp = 4.dp,
) {
    if (LocalTravelerReduceMotion.current) {
        Canvas(modifier.testTag("action-spinner").size(40.dp).progressSemantics().padding(strokeWidth / 2)) {
            drawArc(color, -90f, 270f, false, style = Stroke(width = strokeWidth.toPx()))
        }
    } else CircularProgressIndicator(modifier.testTag("action-spinner"), color = color, strokeWidth = strokeWidth)
}

@Composable
internal fun selectionColor(target: Color): Color =
    if (LocalTravelerReduceMotion.current) target
    else animateColorAsState(target, tween(160, easing = FastOutSlowInEasing), label = "selection").value

/** Only move still-present keyed results. A revoked row must disappear immediately. */
@Composable
internal fun LazyItemScope.resultMotion(): Modifier =
    if (LocalTravelerReduceMotion.current) Modifier else Modifier.animateItem(
        fadeInSpec = tween(160, easing = LinearOutSlowInEasing),
        placementSpec = tween(230, easing = FastOutSlowInEasing),
        fadeOutSpec = null,
    )
