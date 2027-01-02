package com.floopel.feature.traveler.presentation.itinerary

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.domain.model.CatalogEntry
import com.floopel.feature.traveler.domain.model.OwnedItineraryDetail
import com.floopel.feature.traveler.domain.model.OwnedStop
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.resources.*

/** Confirm the persisted visit, even if the editor contains a different, unsaved day or time. */
@Composable
internal fun VisitRemoval(
    visit: OwnedStop, plan: OwnedItineraryDetail, cards: Map<String, CatalogEntry>,
    close: () -> Unit, edit: () -> Unit, confirm: () -> Unit,
) {
    val fallback = s(Res.string.stop_spot_fallback)
    val place = stopPreview(visit, cards[visit.spotId], fallback)
    val remaining = plan.stops.singleOrNull { it.day == visit.day && it.id != visit.id }
        ?.takeIf { it.position > visit.position }
    val dayAction = s(Res.string.journal_remove_from_day, visit.day)
    Column(Modifier.fillMaxSize().testTag("visit-removal")) {
        if (remaining != null) {
            val next = stopPreview(remaining, cards[remaining.spotId], fallback)
            JournalToolbar(s(Res.string.journal_remove_named, place.title), close)
            StatusSummary(s(Res.string.journal_remove_day_question, visit.day),
                s(Res.string.journal_visit_remains, next.title)) {
                RemovalActions(s(Res.string.journal_remove_place), s(Res.string.cancel), confirm, close)
            }
        } else {
            JournalToolbar(s(Res.string.journal_remove_question), close)
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp, 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = edit),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Media(place.coverUrl, Modifier.size(82.dp, 76.dp).clip(FloopelShape.publicationCover))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(place.title, style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold, lineHeightStyle = itineraryLines))
                        Body(listOfNotNull(s(Res.string.day, visit.day),
                            visitClockLabel(visit.arriveTime).takeIf(String::isNotBlank)).joinToString("  ·  "))
                    }
                    Box(Modifier.padding(end = 4.dp)) { JournalIcon("settings_arrow", 20.dp, MaterialTheme.colorScheme.primary) }
                }
                Text(if (visit.day == 1) s(Res.string.journal_remove_first_day_help)
                    else s(Res.string.journal_remove_day_help, visit.day),
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp,
                        letterSpacing = (-0.24).sp, lineHeightStyle = itineraryLines))
                RemovalActions(dayAction, s(Res.string.journal_keep_visit), confirm, close)
            }
        }
    }
}

@Composable
private fun RemovalActions(primary: String, secondary: String, confirm: () -> Unit, close: () -> Unit) {
    FloopelButton(primary, confirm, Modifier.fillMaxWidth().testTag("visit-remove-confirm"), inset = false)
    FloopelButton(secondary, close, Modifier.fillMaxWidth().testTag("visit-remove-cancel"), secondary = true, inset = false)
}
