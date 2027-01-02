package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.feature.traveler.domain.model.registrationEndsWithinTrip
import com.floopel.feature.traveler.domain.model.tripRegistrationDeadline
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.resources.*
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** Registration edits remain local to the picker until the schedule is accepted. */
@Composable
internal fun RegistrationSchedule(
    editor: RouteEditor, zone: String, enabled: Boolean, calendar: TripCalendarField?,
    invalid: Boolean, choose: (TripCalendarField?) -> Unit, close: () -> Unit, showError: () -> Unit,
) {
    var opens by rememberSaveable(zone) { mutableStateOf(editor.opens) }
    var closes by rememberSaveable(zone) { mutableStateOf(editor.closes) }
    if (calendar != null) {
        val opening = calendar == TripCalendarField.REGISTRATION_OPEN
        RegistrationDateTimePicker(if (opening) opens else closes, zone, { choose(null) }) { time ->
            if (opening) opens = time else closes = time
            choose(null)
        }
        return
    }
    val months = travelerMonths()
    val dates = tripCatalogDate(editor.start, editor.end, months)
    val zoneName = tripZoneAbbreviation(zone)
    val timezone = TimeZone.of(zone)
    fun label(raw: String, short: Boolean = false): String = runCatching {
        val local = Instant.parse(raw).toLocalDateTime(timezone)
        if (short) registrationDateTime(local, months) + " " + zoneName
        else registrationDateTime(local, months)
    }.getOrDefault("")
    val ordered = validRegistrationWindow(opens, closes)
    val within = registrationEndsWithinTrip(closes, editor.end, zone)
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    val normal = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp,
        fontWeight = FontWeight.Normal, letterSpacing = (-0.15).sp, lineHeightStyle = lines)
    val text = normal.copy(fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.24).sp)
    val colors = MaterialTheme.colorScheme
    val border = BorderStroke(1.dp, colors.outlineVariant)
    val title = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 24.sp,
        fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, lineHeightStyle = lines)
    if (invalid) {
        val deadline = tripRegistrationDeadline(editor.end, zone)?.toLocalDateTime(timezone)
        val guidance = when {
            !ordered -> s(Res.string.trip_kind_registration_order)
            deadline == null -> s(Res.string.trip_kind_registration_after_trip)
            else -> s(Res.string.trip_window_limit, registrationDateTime(deadline, months), zoneName)
        }
        StatusSummary(s(Res.string.trip_window_invalid), dates) {
            Surface(shape = RoundedCornerShape(14.dp), border = border, color = colors.surface) {
                Column(Modifier.fillMaxWidth().heightIn(min = 74.dp).padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                    Text(s(Res.string.trip_registration_end_label), fontWeight = FontWeight.Bold, fontSize = 13.sp,
                        lineHeight = 18.sp, color = colors.primary)
                    Text(label(closes, true), style = text)
                }
            }
            StatusMessage(guidance)
            FloopelButton(s(Res.string.trip_window_repair), close, Modifier.fillMaxWidth().testTag("registration-repair"), inset = false)
        }
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(editor.name.ifBlank { s(Res.string.trip_window_title) }, style = title)
        Text(s(Res.string.trip_window_dates, dates), style = normal, color = colors.onSurfaceVariant)
        for (field in listOf(TripCalendarField.REGISTRATION_OPEN, TripCalendarField.REGISTRATION_CLOSE)) {
            val opening = field == TripCalendarField.REGISTRATION_OPEN
            val heading = s(if (opening) Res.string.trip_window_open else Res.string.trip_window_close, zoneName)
            val display = label(if (opening) opens else closes)
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(heading, style = title.copy(fontSize = 18.sp, letterSpacing = (-0.27).sp))
                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(13.dp), color = colors.surface, border = border) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp)
                        .testTag(if (opening) "registration-open" else "registration-close")
                        .clickable(enabled = enabled, role = Role.Button) { choose(field) }
                        .semantics { contentDescription = "$heading, $display" }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        JournalIcon("registration_calendar", 20.dp, colors.primary)
                        Text(display, Modifier.weight(1f), style = text)
                        JournalIcon("registration_down", 17.dp, colors.primary)
                    }
                }
            }
        }
        Text(s(Res.string.trip_window_help), style = normal, color = colors.onSurfaceVariant)
        FloopelButton(s(Res.string.trip_window_save), {
            if (!ordered || !within) showError()
            else {
                if (opens != editor.opens || closes != editor.closes) {
                    editor.automatic = false
                    editor.opens = opens
                    editor.closes = closes
                }
                close()
            }
        }, Modifier.fillMaxWidth().testTag("registration-save"), enabled = enabled, inset = false)
        TextButton({
            editor.automatic = true
            editor.registration(zone)
            close()
        }, Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("registration-auto"), enabled = enabled) {
            Text(s(Res.string.travel_auto_period), style = normal.copy(fontWeight = FontWeight.SemiBold))
        }
    }
}
