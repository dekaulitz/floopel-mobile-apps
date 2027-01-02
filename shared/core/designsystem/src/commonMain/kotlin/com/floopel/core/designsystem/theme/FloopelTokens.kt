package com.floopel.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp

object FloopelBrand { val travelerStartup = Color(0xFF3730A3) }

object FloopelSpace {
    val tiny = 4.dp
    val small = 8.dp
    val medium = 12.dp
    val large = 16.dp
    val gutter = 20.dp
    val compact = 12.dp
}

object FloopelShape {
    val card = RoundedCornerShape(16.dp)
    val media = RoundedCornerShape(16.dp)
    val hero = RoundedCornerShape(24.dp)
    val chip = RoundedCornerShape(12.dp)
    val pill = RoundedCornerShape(24.dp)
    val control = RoundedCornerShape(14.dp)
    val action = RoundedCornerShape(12.dp)
    val publicationCover = RoundedCornerShape(12.dp)
    val locationCard = RoundedCornerShape(12.dp)
    val thumbnail = RoundedCornerShape(8.dp)
}

object FloopelControlSize { val touchTarget = 48.dp; val compactInput = 44.dp }

object FloopelMediaSize {
    val publicationAvatar = 40.dp
    val publicationCover = 184.dp
}

/** Catalog text roles from the Home, Spot and Location frames. */
object FloopelCatalogTypography {
    private val lineHeight = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    val toolbar: TextStyle @Composable get() = TextStyle(fontFamily = MaterialTheme.typography.bodyMedium.fontFamily, fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold, lineHeightStyle = lineHeight)
    val metadata: TextStyle @Composable get() = TextStyle(fontFamily = MaterialTheme.typography.bodyMedium.fontFamily, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal, lineHeightStyle = lineHeight)
    val detailMetadata: TextStyle @Composable get() = TextStyle(fontFamily = MaterialTheme.typography.bodyMedium.fontFamily, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Normal, lineHeightStyle = lineHeight)
    val detailScore: TextStyle @Composable get() = detailMetadata.copy(fontWeight = FontWeight.Medium)
    val compactTitle: TextStyle @Composable get() = detailScore.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
    val locationCategory: TextStyle @Composable get() = metadata.copy(fontWeight = FontWeight.Medium)
    val sectionAction: TextStyle @Composable get() = TextStyle(fontFamily = MaterialTheme.typography.bodyMedium.fontFamily, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, lineHeightStyle = lineHeight)
    val mediaParent: TextStyle @Composable get() = TextStyle(fontFamily = MaterialTheme.typography.bodyMedium.fontFamily, fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, lineHeightStyle = lineHeight)
}
