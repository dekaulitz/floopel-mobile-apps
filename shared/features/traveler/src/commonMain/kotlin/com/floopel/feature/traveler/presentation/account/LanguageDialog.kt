package com.floopel.feature.traveler.presentation.account

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.floopel.core.designsystem.component.FloopelRadioRow
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

@Composable
internal fun LanguageDialog(language: String, select: (String) -> Unit, close: () -> Unit) {
    TravelerSheet(s(Res.string.profile_language), close, Modifier.testTag("language-dialog")) {
        Body(s(Res.string.language_apply_hint))
        Column(Modifier.fillMaxWidth().selectableGroup()) {
            FloopelRadioRow(language == "id", { select("id") }) { Text(s(Res.string.profile_language_id)) }
            FloopelRadioRow(language == "en", { select("en") }) { Text(s(Res.string.language_english)) }
        }
    }
}
