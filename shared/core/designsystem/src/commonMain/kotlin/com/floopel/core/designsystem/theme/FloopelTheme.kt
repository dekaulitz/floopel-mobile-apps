package com.floopel.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontFamily
import com.floopel.core.designsystem.resources.Res
import com.floopel.core.designsystem.resources.inter_regular
import com.floopel.core.designsystem.resources.inter_medium
import com.floopel.core.designsystem.resources.inter_semibold
import com.floopel.core.designsystem.resources.inter_bold
import org.jetbrains.compose.resources.Font
import androidx.compose.ui.graphics.Color
import com.floopel.core.model.AppProduct

internal val LocalSecondaryButtonOutline = staticCompositionLocalOf { Color.Unspecified }

@Composable
fun FloopelTheme(
    product: AppProduct,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val primary = when (product) {
        AppProduct.TRAVELER -> if (darkTheme) Color(0xFFC7C2FF) else Color(0xFF3730A3)
        AppProduct.PARTNER -> if (darkTheme) Color(0xFFB9C3FF) else Color(0xFF4354A3)
    }
    val colorScheme = if (product == AppProduct.TRAVELER) travelerPalette(darkTheme, primary) else if (darkTheme) {
        darkColorScheme(primary = primary, onPrimary = Color(0xFF211A66),
            primaryContainer = Color(0xFF332C70), onPrimaryContainer = Color(0xFFE5E1FF),
            surface = Color(0xFF15141D), onSurface = Color(0xFFE8E6F1),
            surfaceContainerLow = Color(0xFF201F2B), onSurfaceVariant = Color(0xFFC7C4D4),
            tertiaryContainer = Color(0xFF503600), onTertiaryContainer = Color(0xFFFFE4A8))
    } else {
        lightColorScheme(primary = primary, onPrimary = Color.White,
            primaryContainer = Color(0xFFEEF0FF), onPrimaryContainer = Color(0xFF3730A3),
            secondaryContainer = Color(0xFFF0F2F7), onSecondaryContainer = Color(0xFF343A4D),
            surface = Color.White, onSurface = Color(0xFF202332),
            surfaceContainerLow = Color(0xFFF7F8FC), onSurfaceVariant = Color(0xFF555B6B),
            outline = Color(0xFF797E95), outlineVariant = Color(0xFFE4E6EF),
            tertiaryContainer = Color(0xFFFFE4A8), onTertiaryContainer = Color(0xFF5B3500))
    }

    val buttonOutline = if (product == AppProduct.TRAVELER) colorScheme.primaryContainer else colorScheme.outlineVariant
    CompositionLocalProvider(LocalSecondaryButtonOutline provides buttonOutline) {
        MaterialTheme(colorScheme = colorScheme,
            typography = if (product == AppProduct.TRAVELER) travelerTypography() else FloopelTypography, content = content)
    }
}

private val FloopelTypography = Typography(
    headlineLarge = TextStyle(fontSize = 28.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold),
    headlineMedium = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 27.sp, fontWeight = FontWeight.Medium),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.Medium),
    titleSmall = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 15.sp),
)

// Shared with the Traveler prototype's light and dark surfaces.
private fun travelerPalette(dark: Boolean, primary: Color): androidx.compose.material3.ColorScheme {
    val paper = if (dark) Color(0xFF15141D) else Color.White
    val panel = if (dark) Color(0xFF22222F) else Color(0xFFF7F8FC)
    val ink = if (dark) Color(0xFFF5F4FF) else Color(0xFF202332)
    val secondary = if (dark) Color(0xFFC3BED3) else Color(0xFF565D70)
    val subtle = if (dark) Color(0xFF302D52) else Color(0xFFEEF0FF)
    val line = if (dark) Color(0xFF3C3B4C) else Color(0xFFE1E5EE)
    return (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = primary, onPrimary = if (dark) Color(0xFF282368) else Color.White,
        primaryContainer = subtle, onPrimaryContainer = primary,
        secondary = primary, secondaryContainer = panel, onSecondaryContainer = ink,
        tertiary = if (dark) Color(0xFF84DBD1) else Color(0xFF006B67),
        tertiaryContainer = if (dark) Color(0xFF503600) else Color(0xFFFFE4A8),
        onTertiaryContainer = if (dark) Color(0xFFFFE4A8) else Color(0xFF5B3500),
        background = paper, onBackground = ink, surface = paper, onSurface = ink,
        surfaceVariant = panel, onSurfaceVariant = secondary, surfaceTint = paper,
        surfaceContainer = panel, surfaceContainerLow = panel, surfaceContainerHigh = panel,
        surfaceContainerHighest = panel, surfaceContainerLowest = paper,
        outline = secondary, outlineVariant = line,
        error = if (dark) Color(0xFFFFB4AF) else Color(0xFF9D2729),
        errorContainer = if (dark) Color(0xFF512529) else Color(0xFFFFF0EF),
    )
}

@Composable
private fun travelerTypography(): Typography {
    val regular = Font(Res.font.inter_regular, FontWeight.Normal)
    val medium = Font(Res.font.inter_medium, FontWeight.Medium)
    val semibold = Font(Res.font.inter_semibold, FontWeight.SemiBold)
    val bold = Font(Res.font.inter_bold, FontWeight.Bold)
    return remember(regular, medium, semibold, bold) {
        travelerType(FontFamily(regular, medium, semibold, bold))
    }
}

private fun travelerType(family: FontFamily) = Typography(
    headlineLarge = TextStyle(fontFamily = family, fontSize = 24.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
    headlineMedium = TextStyle(fontFamily = family, fontSize = 24.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
    headlineSmall = TextStyle(fontFamily = family, fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontFamily = family, fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
    titleMedium = TextStyle(fontFamily = family, fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleSmall = TextStyle(fontFamily = family, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontFamily = family, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = family, fontSize = 15.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontFamily = family, fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontFamily = family, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontFamily = family, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontFamily = family, fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold),
)
