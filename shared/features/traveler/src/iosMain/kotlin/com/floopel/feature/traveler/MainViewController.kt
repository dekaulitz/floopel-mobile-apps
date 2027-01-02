package com.floopel.feature.traveler

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.ComposeUIViewController
import com.floopel.core.designsystem.theme.FloopelSpace
import com.floopel.core.designsystem.theme.FloopelTheme
import com.floopel.core.model.AppProduct
import com.floopel.feature.traveler.resources.Res
import com.floopel.feature.traveler.resources.ios_startup_config_missing
import org.jetbrains.compose.resources.stringResource
import platform.UIKit.UIViewController

fun MainViewController(
    apiOrigin: String?,
    appVersion: String,
    publicWebOrigin: String,
    language: String,
    platform: IosTravelerPlatform,
): UIViewController = ComposeUIViewController {
    if (apiOrigin == null || appVersion.isBlank()) {
        FloopelTheme(product = AppProduct.TRAVELER) {
            Surface(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(FloopelSpace.gutter),
                    contentAlignment = Alignment.Center) {
                    Text(stringResource(Res.string.ios_startup_config_missing))
                }
            }
        }
    } else {
        val runtime = remember(apiOrigin, appVersion, platform) { iosTravelerRuntime(apiOrigin, appVersion, platform) }
        DisposableEffect(runtime) { onDispose { runtime.close() } }
        TravelerApp(
            runtime = runtime,
            share = platform::share,
            language = language,
            publicWebOrigin = publicWebOrigin,
            // iOS uses the navigation controls in the shared Compose hierarchy.
            backHandler = { _, _ -> },
        )
    }
}
