package com.floopel.feature.traveler.presentation.catalog

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp

/** Shared publication typography for the public and following tabs. */
internal object CommunityCardText {
    private val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

    val author
        @Composable get() = MaterialTheme.typography.titleMedium.copy(
            fontSize = 15.5.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.23).sp, lineHeightStyle = lines)
    val metadata
        @Composable get() = MaterialTheme.typography.bodySmall.copy(
            fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal,
            letterSpacing = (-0.13).sp, lineHeightStyle = lines)
    val title
        @Composable get() = MaterialTheme.typography.titleLarge.copy(
            fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp, lineHeightStyle = lines)
    val location
        @Composable get() = MaterialTheme.typography.bodyMedium.copy(
            fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = (-0.15).sp, lineHeightStyle = lines)
    val badge
        @Composable get() = MaterialTheme.typography.bodySmall.copy(
            fontSize = 12.5.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.125).sp, lineHeightStyle = lines)
}
