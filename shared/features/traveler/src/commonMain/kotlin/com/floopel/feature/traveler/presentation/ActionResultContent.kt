package com.floopel.feature.traveler.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.feature.traveler.resources.Res

/** Shared anatomy of Figma result pages; callers own eligibility, intent and recovery. */
@Composable
internal fun ActionResultContent(title: String, body: String, artwork: String,
    primary: String, onPrimary: () -> Unit, secondary: String? = null, onSecondary: () -> Unit = {},
    enabled: Boolean = true, artworkWidth: Int = 148, artworkHeight: Float = 98.667f,
    textAlign: TextAlign = TextAlign.Start, spacing: Dp = 16.dp, primaryColors: ButtonColors? = null) {
    BoxWithConstraints(Modifier.fillMaxSize().testTag("action-result")) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight)
            .padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(spacing, Alignment.CenterVertically)) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                AsyncImage(Res.getUri("files/$artwork"), null, Modifier.size(artworkWidth.dp, artworkHeight.dp)
                    .testTag("action-artwork"), contentScale = ContentScale.Fit)
            }
            Text(title, Modifier.fillMaxWidth().testTag("action-result-heading"), textAlign = textAlign, style = MaterialTheme.typography.headlineMedium.copy(
                fontSize = 24.sp, lineHeight = 32.4.sp, fontWeight = FontWeight.Bold))
            Text(body, Modifier.fillMaxWidth(), textAlign = textAlign, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 17.55.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            FloopelButton(primary, onPrimary, Modifier.fillMaxWidth().testTag("action-result-primary"), enabled = enabled, colors = primaryColors)
            if (secondary != null) FloopelButton(secondary, onSecondary, Modifier.fillMaxWidth().testTag("action-result-secondary"), secondary = true, enabled = enabled)
        }
    }
}
