package com.floopel.feature.traveler.presentation

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import coil3.compose.SubcomposeAsyncImageContent
import com.floopel.core.designsystem.theme.FloopelBrand
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.resources.*
import org.jetbrains.compose.resources.painterResource

@Composable
internal fun profileCoverNameStyle() = MaterialTheme.typography.titleMedium.copy(
    fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp, letterSpacing = (-.55).sp,
)

@Composable
internal fun ProfileCoverButton(open: () -> Unit) {
    val iconOnly = LocalDensity.current.fontScale > 1.2f
    Surface(open, Modifier.testTag("profile-cover-action").heightIn(min = 48.dp),
        shape = FloopelShape.pill, color = Color(0xCA12152E), contentColor = Color.White) {
        Row(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            JournalIcon("cover_photo", 20.dp, description = if (iconOnly) s(Res.string.pc_title) else null)
            if (!iconOnly) Text(s(Res.string.pc_short), style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp))
        }
    }
}

/** The owner, public reader and editor share the same fallback, including failed image loads. */
@Composable
internal fun BoxScope.ProfileCoverArtwork(url: String?, owner: Boolean = false, draft: ByteArray? = null) {
    val tag = if (owner) "owner-profile-cover" else "public-profile-cover"
    val indigo = FloopelBrand.travelerStartup
    val doodle: @Composable () -> Unit = {
        Image(painterResource(Res.drawable.profile_doodle), null, Modifier.fillMaxSize().background(indigo)
            .testTag("$tag-doodle"), contentScale = ContentScale.Crop)
        if (!owner) Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to indigo.copy(alpha = .26f), .15f to indigo.copy(alpha = .72f),
            .32f to indigo.copy(alpha = .72f), .49f to Color.Transparent)))
    }
    if (url.isNullOrBlank() && draft == null) doodle()
    else SubcomposeAsyncImage(draft ?: url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
        loading = { Box(Modifier.fillMaxSize().background(indigo)) },
        error = { if (draft == null) doodle() else Text(s(Res.string.banner_crop_error)) },
        success = {
            SubcomposeAsyncImageContent(Modifier.testTag("$tag-image"))
            if (!owner) Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                listOf(Color.Black.copy(alpha = .72f), Color.Black.copy(alpha = .08f)))))
        })
    if (owner) Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
        0f to Color(0xE012162D), .52f to Color(0xAA12162D), 1f to Color(0x3512162D))))
}
