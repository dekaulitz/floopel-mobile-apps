package com.floopel.feature.traveler.presentation.itinerary

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.component.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

@Composable
internal fun HistoryEntry(state: TravelerState, model: TravelerViewModel) {
    if (state.canOpenVersionHistory) {
        FloopelButton(s(Res.string.version_history), model::openVersionHistory,
            Modifier.fillMaxWidth().testTag("version-history-open"), secondary = true, inset = false)
    }
}

@Composable
private fun PublicVersion.label() = s(if (current) Res.string.version_active else Res.string.version_number, version)

@Composable
internal fun VersionHistoryScreen(state: TravelerState, model: TravelerViewModel) {
    val history = state.versionHistory
    val selected = state.route.publicationReference
    val failure = if (selected == null) history.versions.failure else history.preview.failure
    val notice = if (failure?.status in setOf(403, 404, 410)) RestoreNotice.UNAVAILABLE else history.notice
    key(state.route.id, history.page, selected) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp, 12.dp)
            .testTag("version-history"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            when {
                notice != null -> {
                    InfoCard(s(when (notice) {
                        RestoreNotice.UNAVAILABLE -> Res.string.version_unavailable
                        RestoreNotice.CHANGED -> Res.string.version_changed
                        RestoreNotice.UNKNOWN -> Res.string.version_unknown
                        RestoreNotice.ERROR -> Res.string.version_error
                    }))
                    if (notice != RestoreNotice.UNAVAILABLE) {
                        FloopelButton(s(Res.string.version_draft), model::returnToLinkedItinerary,
                            Modifier.fillMaxWidth(), enabled = !state.busy)
                        FloopelButton(s(Res.string.version_reload), model::refresh,
                            Modifier.fillMaxWidth().testTag("version-reload"), secondary = true, enabled = !state.busy)
                    }
                }
                selected == null -> ReadContent(history.versions, model::refresh, loading = { LoadingRows(4) }) { list ->
                    if (list.items.isEmpty()) Body(s(Res.string.version_empty))
                    list.items.forEach { row ->
                        Box(Modifier.testTag("history-version-${row.version}")) {
                            ActionRow(row.title, row.label() + " · " + row.publishedAt.travelerTimestamp(),
                                { model.selectVersion(row) }, enabled = !state.busy)
                        }
                    }
                    if (list.totalPages > 1) {
                        Body(s(Res.string.version_pages, list.page, list.totalPages))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FloopelButton(s(Res.string.version_prev), { model.changeVersionPage(-1) },
                                Modifier.weight(1f).testTag("version-prev"), secondary = true, enabled = list.page > 1)
                            FloopelButton(s(Res.string.version_next), { model.changeVersionPage(1) },
                                Modifier.weight(1f).testTag("version-next"), secondary = true, enabled = list.page < list.totalPages)
                        }
                    }
                }
                else -> ReadContent(history.preview, model::refresh, loading = { LoadingSummary() }) { snapshot ->
                    val version = snapshot.version
                    if (version.publicationId != selected.id || version.version != selected.version ||
                        version.itineraryId != state.route.id) return@ReadContent
                    Text(version.title, style = MaterialTheme.typography.headlineMedium)
                    Body(version.label() + " · " + version.publishedAt.travelerTimestamp())
                    if (snapshot.description.isNotBlank()) Body(snapshot.description)
                    val days = snapshot.stops.groupBy { it.day }
                    (snapshot.days.keys + days.keys).sorted().forEach { day ->
                        val title = snapshot.days[day]?.takeIf(String::isNotBlank)
                        Text(listOfNotNull(s(Res.string.day, day), title).joinToString(" · "),
                            style = MaterialTheme.typography.titleMedium)
                        days[day].orEmpty().forEach { stop ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(stop.spot.title, style = MaterialTheme.typography.titleSmall)
                                val time = listOfNotNull(stop.arriveTime?.takeIf(String::isNotBlank),
                                    stop.durationMinutes?.let { s(Res.string.journal_duration, it) })
                                if (time.isNotEmpty()) Body(time.joinToString(" · "))
                                listOfNotNull(stop.note, stop.tips, stop.travelNote).filter(String::isNotBlank).forEach { Body(it) }
                            }
                        }
                    }
                    FloopelButton(s(Res.string.version_start_restore), model::reviewVersionRestore,
                        Modifier.fillMaxWidth().testTag("restore-version"), enabled = !state.busy && !history.confirming)
                    if (history.confirming) ConfirmationSheet(model::dismissVersionRestore,
                        title = { Text(s(Res.string.version_confirm, version.version)) },
                        text = { Text(s(Res.string.version_explain)) },
                        confirmButton = { TextButton(afterSheetHide { model.restoreVersion() },
                            Modifier.testTag("restore-confirm"), enabled = !state.busy) { Text(s(Res.string.version_restore)) } },
                        dismissButton = { TextButton(afterSheetHide { model.dismissVersionRestore() },
                            Modifier.testTag("restore-cancel")) { Text(s(Res.string.cancel)) } })
                }
            }
        }
    }
}
