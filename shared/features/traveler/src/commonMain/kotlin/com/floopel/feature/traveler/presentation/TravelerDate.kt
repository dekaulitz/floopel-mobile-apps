package com.floopel.feature.traveler.presentation

import androidx.compose.runtime.Composable
import com.floopel.feature.traveler.resources.Res
import com.floopel.feature.traveler.resources.calendar_months_short
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringArrayResource
import kotlin.time.Instant

/** A civil date keeps its day. Only instants need conversion to the viewer's time zone. */
internal fun LocalDate.travelerDate(months: List<String>): String =
    "$day ${months[month.ordinal]} $year"

internal fun LocalDateTime.travelerTimestamp(months: List<String>): String =
    date.travelerDate(months) + " · " + hour.toString().padStart(2, '0') + "." + minute.toString().padStart(2, '0')

internal fun Instant.travelerTimestamp(months: List<String>): String =
    toLocalDateTime(TimeZone.currentSystemDefault()).travelerTimestamp(months)

@Composable
internal fun travelerMonths() = stringArrayResource(Res.array.calendar_months_short)

@Composable
internal fun LocalDate.travelerDate(): String = travelerDate(travelerMonths())

@Composable
internal fun Instant.travelerDate(): String = toLocalDateTime(TimeZone.currentSystemDefault()).date.travelerDate()

@Composable
internal fun Instant.travelerTimestamp(): String = travelerTimestamp(travelerMonths())
