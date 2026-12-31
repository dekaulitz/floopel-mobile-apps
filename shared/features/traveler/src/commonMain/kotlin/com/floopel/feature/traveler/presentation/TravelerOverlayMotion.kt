@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.floopel.feature.traveler.presentation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Swipe, scrim and system back already hide a Material sheet before onDismissRequest.
 * Toolbar, cancel and selection must use the same animation before removing its content.
 * The composition owns the job, so leaving the route cancels uncommitted callbacks. */
internal class SheetExit(
    val state: SheetState, private val reduced: Boolean, private val scope: CoroutineScope,
    private val dismiss: State<() -> Unit>,
) {
    private var closing = false

    fun hidden() {
        if (!closing) dismiss.value()
    }

    fun close() = finish { dismiss.value() }

    fun finish(action: () -> Unit) {
        if (closing) return
        if (reduced || !state.isVisible) {
            action()
            return
        }
        closing = true
        scope.launch {
            try {
                state.hide()
                if (!state.isVisible) action()
            } finally {
                closing = false
            }
        }
    }
}

@Composable
internal fun rememberSheetExit(
    dismiss: () -> Unit,
    state: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
): SheetExit {
    val latest = rememberUpdatedState(dismiss)
    val scope = rememberCoroutineScope()
    val reduced = LocalTravelerReduceMotion.current
    val exit = remember(state, reduced) { SheetExit(state, reduced, scope, latest) }
    // A back event routed through the host dispatcher must close the top sheet
    // as well. Back handled by Material's own dialog already calls hidden().
    LocalSheetBackHandler.current(true, exit::close)
    return exit
}

internal val LocalSheetBackHandler =
    staticCompositionLocalOf<@Composable (Boolean, () -> Unit) -> Unit> { { _, _ -> } }

internal val LocalSheetExit = staticCompositionLocalOf<SheetExit?> { null }

/** An opt-in exit for controls which actually remove a sheet. Editing or retrying keeps it open. */
@Composable
internal fun afterSheetHide(action: () -> Unit): () -> Unit {
    val sheet = LocalSheetExit.current ?: return action
    return { sheet.finish(action) }
}

@Composable
internal fun <T> afterSheetChoice(action: (T) -> Unit): (T) -> Unit {
    val sheet = LocalSheetExit.current ?: return action
    return { value -> sheet.finish { action(value) } }
}

internal class DialogMotion(
    private val reduced: Boolean, private val scope: CoroutineScope,
) {
    private val fraction = Animatable(if (reduced) 1f else 0f)
    private var closing = false
    val layer: Modifier = if (reduced) Modifier else Modifier.graphicsLayer {
        alpha = fraction.value
        scaleX = .92f + .08f * fraction.value
        scaleY = scaleX
    }

    suspend fun show() {
        if (!reduced && !closing) fraction.animateTo(1f, tween(200, easing = LinearOutSlowInEasing))
    }

    fun exit(action: () -> Unit): () -> Unit = {
        if (!closing) {
            if (reduced) action() else {
                closing = true
                scope.launch {
                    fraction.animateTo(0f, tween(135, easing = FastOutLinearInEasing))
                    action()
                }
            }
        }
    }
}

@Composable
internal fun rememberDialogMotion(key: Any? = Unit): DialogMotion {
    val reduced = LocalTravelerReduceMotion.current
    val scope = rememberCoroutineScope()
    val transition = remember(key, reduced) { DialogMotion(reduced, scope) }
    LaunchedEffect(transition) { transition.show() }
    return transition
}

/** For full-window readers, do not dismiss the dialog while switching pages inside it. */
@Composable
internal fun TravelerDialog(
    onDismissRequest: () -> Unit, properties: DialogProperties,
    dismissesWindow: Boolean = true, content: @Composable (dismiss: () -> Unit) -> Unit,
) {
    val motion = rememberDialogMotion()
    val latest by rememberUpdatedState(onDismissRequest)
    val dismiss = if (dismissesWindow) motion.exit { latest() } else onDismissRequest
    Dialog(onDismissRequest = dismiss, properties = properties) {
        Box(motion.layer) { content(dismiss) }
    }
}
