package com.floopel.feature.traveler.presentation.trip

import com.floopel.feature.traveler.domain.model.*
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

internal data class VisitDay(val title: String = "", val visits: List<OwnedStop> = emptyList())

/** Dates derive from relative day order. A trip draft never mutates the source itinerary. */
internal data class TripSchedule(
    val days: List<VisitDay> = listOf(VisitDay()),
    val source: OwnedItineraryDetail? = null,
) {
    init { require(days.isNotEmpty()) }

    val stops: List<OwnedStop> get() = days.flatMapIndexed { index, day ->
        day.visits.mapIndexed { position, visit -> visit.copy(day = index + 1, position = position) }
    }
    val first: OwnedStop? get() = days.firstNotNullOfOrNull { it.visits.firstOrNull() }
    val invalidDay: Int get() = days.indexOfFirst { day ->
        day.visits.any { timeMinutes(it.arriveTime) == null } ||
            day.visits.zipWithNext().any { (a, b) -> a.arriveTime >= b.arriveTime } ||
            day.visits.distinctBy { it.spotId }.size < day.visits.size
    }

    /** Only an in-day reorder can be reset by discarding the draft without losing unrelated edits. */
    fun arrivalConflictAfter(original: TripSchedule): Pair<Int, OwnedStop>? {
        if (days.size != original.days.size) return null
        val index = days.indices.singleOrNull { days[it] != original.days[it] } ?: return null
        val before = original.days[index].visits
        val after = days[index].visits
        if (before.size != after.size || before != after.sortedBy { it.position }) return null
        fun firstInversion(rows: List<OwnedStop>): OwnedStop? {
            var previous: OwnedStop? = null
            var lastTime = -1
            for (row in rows) {
                val time = timeMinutes(row.arriveTime) ?: continue
                if (time < lastTime) return previous
                previous = row
                lastTime = time
            }
            return null
        }
        if (firstInversion(before) != null) return null
        return firstInversion(after)?.let { index to it }
    }

    fun resize(count: Int): TripSchedule {
        require(count > 0)
        return copy(days = List(count) { days.getOrNull(it) ?: VisitDay() })
    }

    fun day(index: Int, visits: List<OwnedStop>) = copy(days = days.toMutableList().apply {
        this[index] = this[index].copy(visits = visits)
    })

    fun append(index: Int, picks: List<CatalogEntry>): TripSchedule {
        val visits = days[index].visits.toMutableList()
        for (spot in picks) {
            if (spot.kind != CatalogKind.SPOT || visits.any { it.spotId == spot.id }) continue
            visits += OwnedStop("", spot.id, spot.title, index + 1, visits.size,
                arriveTime = insertionTime(visits, visits.size, ""))
        }
        return day(index, visits)
    }

    fun moveDay(from: Int, to: Int) = copy(days = days.toMutableList().apply { add(to, removeAt(from)) })

    /** A Trip draft schedules by time slot. An itinerary keeps the visit's own optional time. */
    fun move(from: Int, position: Int, to: Int, target: Int? = null, keepVisitTime: Boolean = false): TripSchedule? {
        val origin = days.getOrNull(from)?.visits?.toMutableList() ?: return null
        val visit = origin.getOrNull(position) ?: return null
        if (to == from) {
            if (target == null || target !in origin.indices) return null
            val times = origin.map { it.arriveTime }
            origin.add(target, origin.removeAt(position))
            if (keepVisitTime) return day(from, origin)
            return day(from, origin.mapIndexed { i, stop -> stop.copy(arriveTime = times[i]) })
        }
        val destination = days.getOrNull(to)?.visits?.toMutableList() ?: return null
        if (destination.any { it.spotId == visit.spotId }) return null
        if (keepVisitTime) {
            val index = target ?: destination.size
            if (index !in 0..destination.size) return null
            destination.add(index, origin.removeAt(position))
            return day(from, origin).day(to, destination)
        }
        val index = target?.coerceIn(0, destination.size)
            ?: destination.indexOfFirst { it.arriveTime > visit.arriveTime }.takeIf { it >= 0 } ?: destination.size
        val time = insertionTime(destination, index, visit.arriveTime)
        if (time.isEmpty()) return null
        origin.removeAt(position)
        destination.add(index, visit.copy(arriveTime = time))
        return day(from, origin).day(to, destination)
    }

    /** Resolve by visit ID, since a Spot can occur on more than one day. Indices are zero based. */
    fun placeVisit(edited: OwnedStop, day: Int, index: Int): TripSchedule? {
        val from = days.indexOfFirst { group -> group.visits.any { it.id == edited.id } }
        val visits = days.getOrNull(from)?.visits ?: return null
        val position = visits.indexOfFirst { it.id == edited.id }
        val previous = visits[position]
        if (previous.spotId != edited.spotId || edited.id.isBlank()) return null
        val changes = visits.toMutableList().apply {
            this[position] = edited.copy(day = previous.day, position = previous.position, label = previous.label)
        }
        return day(from, changes).move(from, position, day, index, keepVisitTime = true)
    }

    /** A null target explicitly discards that day's visits. Every other option must preserve all of them. */
    fun withoutDay(index: Int, target: Int?, transfer: List<OwnedStop>): TripSchedule? {
        if (index !in days.indices || days.size == 1 || target == index) return null
        val updated = days.toMutableList()
        if (target != null) {
            val destination = days.getOrNull(target) ?: return null
            val current = days[index].visits
            if (transfer.map { it.copy(arriveTime = "") } != current.map { it.copy(arriveTime = "") }) return null
            val merged = (destination.visits + transfer).sortedBy { it.arriveTime }
            if (merged.distinctBy { it.spotId }.size < merged.size ||
                merged.distinctBy { it.arriveTime }.size < merged.size || merged.any { timeMinutes(it.arriveTime) == null }) return null
            updated[target] = destination.copy(visits = merged)
        }
        updated.removeAt(index)
        return copy(days = updated)
    }
}

internal fun OwnedItineraryDetail.schedule(): TripSchedule {
    val count = maxOf(1, itinerary.days, stops.maxOfOrNull { it.day } ?: 0, dayTitles.keys.maxOrNull() ?: 0)
    val byDay = stops.groupBy { it.day }
    return TripSchedule(List(count) { i ->
        VisitDay(dayTitles[i + 1].orEmpty(), byDay[i + 1].orEmpty().sortedBy { it.position })
    }, this)
}

private val visitTimeFormat = Regex("(?:[01][0-9]|2[0-3]):[0-5][0-9]")
internal fun timeMinutes(time: String): Int? = if (!time.matches(visitTimeFormat)) null
    else time.take(2).toInt() * 60 + time.takeLast(2).toInt()

internal fun visitTime(minutes: Int): String =
    (minutes / 60).toString().padStart(2, '0') + ":" + (minutes % 60).toString().padStart(2, '0')

internal fun insertionTime(visits: List<OwnedStop>, index: Int, current: String): String {
    val lower = visits.getOrNull(index - 1)?.arriveTime?.let(::timeMinutes) ?: -1
    val upper = visits.getOrNull(index)?.arriveTime?.let(::timeMinutes) ?: 1440
    if (upper - lower < 2) return ""
    val minutes = timeMinutes(current)
    return when {
        minutes != null && minutes in (lower + 1) until upper -> current
        lower == -1 && upper == 1440 -> "09:00"
        lower == -1 -> visitTime(maxOf(0, upper - 120))
        upper == 1440 -> visitTime(minOf(1439, lower + 120))
        else -> visitTime((lower + upper) / 2)
    }
}

internal fun travelDay(start: String, offset: Int): String =
    LocalDate.parse(start).plus(offset, DateTimeUnit.DAY).toString()

internal fun dayCount(start: String, end: String): Int =
    if (validTripDates(start, end)) LocalDate.parse(start).daysUntil(LocalDate.parse(end)) + 1 else 0

internal val scheduleChangedIssue = CatalogFieldIssue("approved_schedule", "source_schedule_changed")

/** Resolve IDs only after persistence. Never replace reviewed values with a newer server revision. */
internal data class ScheduleSharing(val timing: Boolean = false, val notes: Boolean = false) {
    val enabled get() = timing || notes

    fun bind(plan: TripSchedule, saved: OwnedItineraryDetail): List<ApprovedTripStop>? {
        if (!enabled) return emptyList()
        val reviewed = plan.stops
        val persisted = saved.stops.sortedWith(compareBy(OwnedStop::day, OwnedStop::position))
        if (!saved.stopsLoaded || !saved.itinerary.isOwner || reviewed.size != persisted.size ||
            persisted.distinctBy { it.id }.size != persisted.size) return null
        val result = mutableListOf<ApprovedTripStop>()
        reviewed.forEachIndexed { index, visit ->
            val row = persisted[index]
            if (visit.day != row.day || visit.spotId != row.spotId || row.id.isBlank() || row.position < 0) return null
            val time = visit.arriveTime.takeIf { timing && it.isNotEmpty() }
            val duration = visit.durationMinutes?.takeIf { timing && it > 0 }
            val note = visit.note.takeIf { notes && it.isNotBlank() }
            if (time != null || duration != null || note != null) {
                val selected = ApprovedTripStop(row.id, row.spotId, row.day, row.position, time, duration, note)
                if (!selected.matches(row)) return null
                result += selected
            }
        }
        return result
    }
}
