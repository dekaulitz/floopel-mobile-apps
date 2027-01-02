package com.floopel.feature.traveler.data.repository

import com.floopel.feature.traveler.data.remote.validAppsId
import com.floopel.feature.traveler.domain.model.ApprovedTripStop
import kotlinx.serialization.json.*

private val clockFormat = Regex("(?:[01][0-9]|2[0-3]):[0-5][0-9]")

internal fun JsonObject.approvedTime(): String? =
    if ("arrive_time" in this) tripNullableText("arrive_time")?.also { require(clockFormat.matches(it)) } else null

internal fun JsonObject.approvedDuration(): Int? =
    if ("override_duration_min" in this && getValue("override_duration_min") !is JsonNull)
        tripInt("override_duration_min").also { require(it > 0) } else null

internal fun JsonObject.approvedNote(): String? =
    if ("override_note" in this) tripNullableText("override_note")?.also { require(it.isNotBlank()) } else null

/** Preserve whitespace, order and absent fields when an interrupted create is resumed. */
internal fun JsonObject.readApprovedSchedule(): List<ApprovedTripStop> =
    this["approved_schedule"]?.jsonArray?.map { element ->
        val row = element.jsonObject
        ApprovedTripStop(row.wireText("stop_id"), row.wireText("spot_id"), row.tripInt("day"), row.tripInt("position"),
            row.approvedTime(), row.approvedDuration(), row.approvedNote())
    }.orEmpty().also { require(it.validApprovals()) }

internal fun List<ApprovedTripStop>.validApprovals(): Boolean =
    distinctBy { it.stopId }.size == size && all { stop ->
        validAppsId(stop.stopId) && validAppsId(stop.spotId) && stop.day >= 1 && stop.position >= 0 &&
            (stop.arriveTime != null || stop.durationMinutes != null || stop.note != null) &&
            (stop.arriveTime == null || clockFormat.matches(stop.arriveTime)) &&
            (stop.durationMinutes == null || stop.durationMinutes > 0) &&
            (stop.note == null || stop.note.isNotBlank())
    }

internal fun List<ApprovedTripStop>.toScheduleJson() = JsonArray(map { stop ->
    buildJsonObject {
        put("stop_id", stop.stopId)
        put("spot_id", stop.spotId)
        put("day", stop.day)
        put("position", stop.position)
        stop.arriveTime?.let { put("arrive_time", it) }
        stop.durationMinutes?.let { put("override_duration_min", it) }
        stop.note?.let { put("override_note", it) }
    }
})
