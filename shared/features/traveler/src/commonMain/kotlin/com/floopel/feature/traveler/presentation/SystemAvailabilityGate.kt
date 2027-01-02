package com.floopel.feature.traveler.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.floopel.core.designsystem.theme.FloopelShape
import coil3.compose.AsyncImage
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.resources.*

/** Keeps the complete underlying composition alive, including draft and scroll state. */
@Composable
internal fun SystemAvailabilityGate(runtime: TravelerRuntime, backHandler: @Composable (Boolean, () -> Unit) -> Unit,
    openUpdate: (String) -> Boolean = { false }, content: @Composable (Boolean) -> Unit) {
    val model = runtime.systemMaintenance?.let { port -> viewModel(key = "system-availability") { SystemAvailabilityViewModel(port) } }
    val state = model?.state?.collectAsStateWithLifecycle()?.value ?: SystemAvailabilityState()
    val updateModel = runtime.appUpdate?.let { port -> viewModel(key = "app-update") { AppUpdateViewModel(port) } }
    val update = updateModel?.state?.collectAsStateWithLifecycle()?.value ?: AppUpdateState()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { updateModel?.check() }
    val blocked = state.blocked || update.required
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(blocked) { if (blocked) { focus.clearFocus(); keyboard?.hide() } }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().then(if (blocked) Modifier.clearAndSetSemantics {} else Modifier)) { content(blocked) }
        if (state.blocked) Surface(Modifier.fillMaxSize().testTag("system-maintenance"), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                if (state.checking) {
                    SystemChecking(s(Res.string.maintenance_checking), s(Res.string.maintenance_checking_body)) {
                        AsyncImage(Res.getUri("files/system_maintenance.svg"), null, Modifier.size(280.dp, 220.dp),
                            contentScale = ContentScale.Fit)
                    }
                } else {
                    SystemPage(s(Res.string.maintenance_heading), s(Res.string.maintenance_body), "system_maintenance.svg",
                        s(if (state.seconds > 0) Res.string.maintenance_countdown else Res.string.journal_recheck, state.seconds),
                        { model?.recheck() }, state.seconds == 0L, s(Res.string.maintenance_footer))
                }
            }
        }
        if (!state.blocked && update.required) Surface(Modifier.fillMaxSize().testTag("system-required-update"), color = MaterialTheme.colorScheme.surface) {
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                if (update.checking) {
                    SystemChecking(s(Res.string.update_checking), s(Res.string.update_checking_body)) {
                        AsyncImage(Res.getUri("files/system_update.svg"), null,
                            Modifier.size(280.dp, 220.dp).testTag("system-version-checking"), contentScale = ContentScale.Fit)
                    }
                } else SystemPage(s(Res.string.update_required_heading), s(Res.string.update_required_body), "system_update.svg",
                    s(Res.string.update_google_play), { updateModel?.openStore(openUpdate) }, footer = s(Res.string.update_required_footer),
                    versionLabel = update.requirement?.versions?.let { s(Res.string.update_version_names, it.installed, it.minimum) },
                    recovery = if (update.storeFailed) ({
                        Surface(shape = FloopelShape.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(s(Res.string.update_store_failed), style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp))
                                Text(s(Res.string.update_store_failed_body), style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }) else null)
            }
        }
        backHandler(blocked) { }
    }
}

@Composable
internal fun SystemChecking(title: String, body: String,
    topPadding: androidx.compose.ui.unit.Dp = 20.dp, progressGap: androidx.compose.ui.unit.Dp = 14.dp,
    submitting: Boolean = false, illustration: @Composable () -> Unit) {
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    Column(Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, top = topPadding, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(progressGap)) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
            illustration()
            Text(title, textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineSmall.copy(lineHeightStyle = lines),
                fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.79).sp)
            Text(body, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium.copy(lineHeightStyle = lines),
                fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (submitting) TravelerProgressBar() else LoadingLayout { phase ->
            LoadingBlock(Modifier.fillMaxWidth().height(48.dp), phase)
        }
    }
}

@Composable
internal fun SystemPage(title: String, body: String, artwork: String, action: String, onAction: () -> Unit,
    enabled: Boolean = true, footer: String, versionLabel: String? = null, recovery: (@Composable () -> Unit)? = null) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight)
            .padding(start = 20.dp, end = 20.dp, top = 15.dp, bottom = 34.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Spacer(Modifier.weight(1f))
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
                AsyncImage(Res.getUri("files/$artwork"), null, Modifier.size(280.dp, 220.dp), contentScale = ContentScale.Fit)
                if (versionLabel != null) {
                    Surface(shape = androidx.compose.foundation.shape.CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(versionLabel, Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp, lineHeight = 19.sp,
                                letterSpacing = (-0.14).sp, fontWeight = FontWeight.Medium,
                                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
                    }
                }
                Text(title, textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineSmall.copy(
                    fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.79).sp,
                    lineBreak = androidx.compose.ui.text.style.LineBreak.Heading,
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
                Text(body, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.weight(1f))
            recovery?.invoke()
            FloopelButton(action, onAction, Modifier.fillMaxWidth().testTag("system-primary"), enabled = enabled, inset = false)
            Text(footer, Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
