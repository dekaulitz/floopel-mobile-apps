package com.floopel.feature.traveler.presentation.catalog

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import kotlinx.datetime.toLocalDateTime
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.feature.traveler.domain.model.PublicItinerarySnapshot
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

/** All visible content comes from one publication, never from the working itinerary. */
@Composable
internal fun PublicationSnapshotScreen(
    plan: PublicItinerarySnapshot,
    view: PublicationView,
    confirmedShareVersion: Int?,
    enabled: Boolean,
    back: () -> Unit,
    manageLink: () -> Unit,
) {
    val reader = view == PublicationView.READER_PREVIEW
    val days = plan.dayCount ?: plan.stops.maxOfOrNull { it.day }
    val summary = days?.let { itinerarySummary(it, plan.stops.size, places = true) }
        ?: placeCount(plan.stops.size, places = true)
    val byDay = !reader && (days ?: 0) > 1
    val lines = mutableListOf<String>()
    for ((day, visits) in plan.stops.sortedWith(compareBy({ it.day }, { it.position })).groupBy { it.day }) {
        val names = mutableListOf<String>()
        for (visit in visits) {
            val time = visit.arriveTime?.takeIf(String::isNotBlank)?.replace(':', '.')
            val label = listOfNotNull(time, visit.spot.title).joinToString(if (reader) " · " else " ")
            if (byDay) {
                names.add(label)
            } else {
                val detail = if (reader) visit.durationMinutes?.let { s(Res.string.journal_duration, it) }
                    ?: s(Res.string.travel_duration_missing)
                else visit.note?.takeIf(String::isNotBlank)
                lines.add(listOfNotNull(label, detail).joinToString(" · "))
            }
        }
        if (byDay) lines.add(s(Res.string.day, day) + " · " + names.joinToString(" → "))
    }
    Column(Modifier.fillMaxSize().testTag("publication-snapshot")) {
        JournalToolbar(s(if (reader) Res.string.publication_reader_preview else Res.string.publication_snapshot_title),
            back, enabled = enabled)
        StatusSummary(plan.title,
            if (byDay && plan.version == 1) summary else s(Res.string.publication_snapshot_version, plan.version, summary),
            lines.joinToString("\n")) {
            PublicationDates(plan)
            if (reader && !plan.allowClone) StatusMessage(s(Res.string.publication_reader_no_copy))
            FloopelButton(s(if (reader) Res.string.publication_reader_return else Res.string.manage_publication),
                back, Modifier.fillMaxWidth().testTag("publication-summary-back"), enabled = enabled, inset = false)
            // The version describes this snapshot. Opening link management never issues or rotates a URL.
            if (!reader && plan.version > 1) {
                val label = confirmedShareVersion?.let { s(Res.string.publication_share_version, it) }
                    ?: s(Res.string.private_link_sharing)
                FloopelButton(label, manageLink, Modifier.fillMaxWidth().testTag("publication-summary-link"),
                    secondary = true, enabled = enabled, inset = false)
            }
        }
    }
}

@Composable
internal fun PublicationDates(plan: PublicItinerarySnapshot) {
    val first = plan.publishedAt ?: return
    Column(Modifier.fillMaxWidth().padding(top = 6.dp).testTag("publication-dates"),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val revision = plan.publicRevisionAt
        val sameDay = revision?.travelerDate() == first.travelerDate()
        val sameMinute = sameDay && revision?.travelerTimestamp() == first.travelerTimestamp()
        @Composable
        fun label(time: kotlin.time.Instant): String {
            if (!sameDay) return time.travelerDate()
            if (!sameMinute) return time.travelerTimestamp()
            val local = time.toLocalDateTime(kotlinx.datetime.TimeZone.currentSystemDefault())
            return time.travelerTimestamp() + "." + local.second.toString().padStart(2, '0')
        }
        Text(s(Res.string.version_published, label(first)), Modifier.testTag("publication-first"),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        plan.publicRevisionAt?.let {
            Text(s(Res.string.version_updated, label(it)), Modifier.testTag("publication-revised"),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
