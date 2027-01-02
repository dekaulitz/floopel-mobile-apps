package com.floopel.feature.traveler.presentation.account

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import com.floopel.feature.traveler.presentation.home.JournalIcon
import androidx.compose.foundation.selection.selectableGroup
import com.floopel.core.designsystem.icons.FloopelIcons
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

@Composable
internal fun LanguageScreen(language: String, select: (String) -> Unit) {
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    Column(Modifier.fillMaxWidth().selectableGroup().testTag("language-screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        for ((code, name) in listOf("id" to Res.string.profile_language_id, "en" to Res.string.language_english)) {
            val current = code == language
            JournalLinkContent(s(name), s(if (current) Res.string.journal_language_active else Res.string.journal_language_select),
                enabled = true, modifier = Modifier.semantics { selected = current },
                compact = true,
                labelStyle = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 23.sp,
                    letterSpacing = (-0.255).sp, fontWeight = FontWeight.SemiBold, lineHeightStyle = lines),
                subtitleStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp,
                    letterSpacing = (-0.14).sp, fontWeight = FontWeight.Normal, lineHeightStyle = lines),
                open = { if (!current) select(code) }) {
                val tint = MaterialTheme.colorScheme.primary
                if (current) Icon(FloopelIcons.Check, null,
                    Modifier.size(19.dp).border(1.6.dp, tint, CircleShape).padding(3.dp), tint = tint)
                else JournalIcon("settings_book", 21.dp, tint)
            }
        }
    }
}
