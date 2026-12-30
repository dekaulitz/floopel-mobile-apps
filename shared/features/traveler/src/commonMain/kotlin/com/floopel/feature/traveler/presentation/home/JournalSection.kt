package com.floopel.feature.traveler.presentation.home

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

internal val JournalGutter = Modifier.padding(horizontal = FloopelSpace.gutter)

@Composable
internal fun <T> JournalSection(
    tag: String,
    number: String,
    eyebrow: String,
    title: String,
    read: ReadState<T>,
    retry: () -> Unit,
    action: (() -> Unit)? = null,
    actionLabel: String = s(Res.string.see_all),
    content: @Composable (T) -> Unit,
) {
    Column(Modifier.fillMaxWidth().testTag("home-rail-$tag"), verticalArrangement = Arrangement.spacedBy(FloopelSpace.medium)) {
        Row(JournalGutter.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FloopelSpace.small)) {
            Column(Modifier.weight(1f).align(Alignment.Top).padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("$number   /   $eyebrow", color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                    lineHeight = 16.sp, letterSpacing = .72.sp)
                Text(title, style = MaterialTheme.typography.headlineSmall, lineHeight = 24.sp, letterSpacing = (-.5).sp)
            }
            if (action != null) {
                Row(Modifier.widthIn(max = 122.dp).padding(top = FloopelSpace.small)
                    .heightIn(min = FloopelControlSize.touchTarget).clickable(role = Role.Button, onClick = action),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(actionLabel, Modifier.weight(1f, fill = false), style = FloopelCatalogTypography.detailScore,
                        textAlign = TextAlign.End, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    JournalIcon("chevron", 14.dp, MaterialTheme.colorScheme.primary)
                }
            }
        }
        if (read.loading && read.value == null) JournalLoadingCard(tag)
        read.failure?.let { failure ->
            Column(JournalGutter, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                val remaining = retrySecondsRemaining(failure.retryAtMillis)
                ErrorPanel(failure, retry = null)
                FloopelButton(s(Res.string.retry), retry, Modifier.fillMaxWidth().testTag("home-retry-$tag"),
                    enabled = remaining == 0, inset = false)
            }
        }
        if (read.value != null && read.failure == null) content(read.value)
    }
}

@Composable
private fun JournalLoadingCard(tag: String) {
    LoadingLayout(JournalGutter) { phase ->
        when (tag) {
            "SPOT", "COLLECTION" -> {
                val collection = tag == "COLLECTION"
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState(), enabled = false), horizontalArrangement = Arrangement.spacedBy(FloopelSpace.medium)) {
                    repeat(3) {
                        Column(Modifier.requiredWidth(if (collection) 274.dp else 166.dp)
                            .height(if (collection) 200.dp else 188.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            LoadingBlock(Modifier.fillMaxWidth().height(if (collection) 141.dp else 128.dp), phase)
                            LoadingBlock(Modifier.fillMaxWidth(.8f).height(16.dp), phase)
                            LoadingBlock(Modifier.fillMaxWidth(.6f).height(12.dp), phase)
                        }
                    }
                }
            }
            "ITINERARY", "LOCATION" -> repeat(if (tag == "LOCATION") 2 else 1) { row ->
                if (row > 0) Spacer(Modifier.height(FloopelSpace.medium))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(FloopelSpace.medium)) {
                    repeat(2) { LoadingBlock(Modifier.weight(1f).height(if (tag == "LOCATION") 140.dp else 184.dp), phase) }
                }
            }
            else -> Row(Modifier.fillMaxWidth().heightIn(min = 76.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LoadingBlock(if (tag == "STORY") Modifier.size(82.dp, 76.dp) else Modifier.size(52.dp, 60.dp), phase)
                LoadingLines(phase, metadata = true)
            }
        }
    }
}

@Composable
internal fun JournalEmpty(message: String) {
    Text(message, JournalGutter.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow, FloopelShape.control)
        .padding(FloopelSpace.large), style = FloopelCatalogTypography.detailMetadata, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
