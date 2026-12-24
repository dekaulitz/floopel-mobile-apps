package com.floopel.feature.traveler.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.floopel.core.designsystem.theme.FloopelSpace

/** Scrollable Traveler form. A supplied footer stays outside the scroll. */
@Composable
internal fun TravelerFormLayout(
    footer: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    contentSpacing: Dp = FloopelSpace.gutter,
    footerPadding: PaddingValues = PaddingValues(FloopelSpace.gutter),
    contentPadding: PaddingValues = PaddingValues(FloopelSpace.gutter),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth()
                .verticalScroll(rememberScrollState()).padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(contentSpacing),
            content = content,
        )
        if (footer != null) {
            Column(
                Modifier.fillMaxWidth().padding(footerPadding),
                verticalArrangement = Arrangement.spacedBy(FloopelSpace.small),
            ) {
                footer()
            }
        }
    }
}
