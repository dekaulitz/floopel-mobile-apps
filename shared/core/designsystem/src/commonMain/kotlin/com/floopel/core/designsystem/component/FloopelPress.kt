package com.floopel.core.designsystem.component

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.scale

/** Hosts opt in after checking their motion preference. Keep hit testing and focus bounds unchanged. */
val LocalFloopelPressMotion = staticCompositionLocalOf { false }

@Composable
internal fun Modifier.pressFeedback(source: InteractionSource, enabled: Boolean, icon: Boolean = false): Modifier {
    if (!enabled || !LocalFloopelPressMotion.current) return this
    val pressed by source.collectIsPressedAsState()
    val factor = animateFloatAsState(
        targetValue = if (!pressed) 1f else if (icon) .9f else .975f,
        animationSpec = if (pressed) tween(90, easing = FastOutSlowInEasing) else tween(150, easing = LinearOutSlowInEasing),
        label = "press",
    )
    return drawWithContent {
        if (factor.value == 1f) drawContent()
        else scale(factor.value) { this@drawWithContent.drawContent() }
    }
}
