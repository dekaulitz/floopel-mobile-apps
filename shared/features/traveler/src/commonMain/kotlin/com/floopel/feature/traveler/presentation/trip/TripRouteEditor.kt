package com.floopel.feature.traveler.presentation.trip

import androidx.compose.runtime.*
import com.floopel.feature.traveler.domain.model.*
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

/** Only in-memory drafts are retained on the Traveler owner. Switching sources never edits a saved route. */
internal class RouteEditor {
    var schedule by mutableStateOf(TripSchedule())
        private set
    var selected by mutableIntStateOf(0)
        private set
    var name by mutableStateOf("")
    var start by mutableStateOf("")
        private set
    val end get() = if (start.isBlank()) "" else travelDay(start, schedule.days.lastIndex)
    var isPublic by mutableStateOf(false)
        private set
    var opens by mutableStateOf("")
    var closes by mutableStateOf("")
    var automatic by mutableStateOf(true)
    var manualDates by mutableStateOf(false)
        private set
    var cards by mutableStateOf(emptyMap<String, CatalogEntry>())
        private set
    // Held only by the active in-memory draft, never by a Spot route or a saveable state bundle.
    class ReviewReturn(val banner: TravelerImage?)
    var reviewReturn: ReviewReturn? = null
    // A daily schedule is a separate in-memory edit. Only Save replaces this editor's source and dates.
    fun editDays(focus: Int, append: Boolean) = RouteEditor().also { working ->
        working.initialized = true
        working.start = start
        working.cards = cards
        working.change(if (append) schedule.resize(schedule.days.size + 1) else schedule, focus)
    }

    fun adoptDays(working: RouteEditor) {
        require(working.start == start && working.schedule.source == schedule.source)
        require(working.schedule.invalidDay < 0)
        rememberCards(working.cards.values.toList())
        change(working.schedule, working.selected)
    }

    private var initialized = false
    private var alternate: RouteChoice? = null
    private data class RouteChoice(val route: TripSchedule, val name: String, val selected: Int)
    val previous get() = alternate?.route?.source
    val fresh get() = schedule.source == null
    val hasCustomVisits get() = (if (fresh) schedule else alternate?.route)?.days?.any {
        it.visits.isNotEmpty() || it.title.isNotBlank()
    } == true

    fun start(source: OwnedItineraryDetail?, public: Boolean, zone: String?) {
        if (initialized) return
        initialized = true
        isPublic = public
        start = travelDay(Clock.System.now().toLocalDateTime(
            runCatching { TimeZone.of(zone.orEmpty()) }.getOrDefault(TimeZone.UTC)).date.toString(), 14)
        if (source != null) {
            schedule = source.schedule()
            name = source.itinerary.title
        }
    }

    fun visibility(public: Boolean) { isPublic = public }

    fun choose(source: OwnedItineraryDetail?) {
        if (source?.itinerary?.id == schedule.source?.itinerary?.id) return
        val previousChoice = alternate?.takeIf { it.route.source?.itinerary?.id == source?.itinerary?.id }
        val customName = name.takeUnless { it == schedule.source?.itinerary?.title }.orEmpty()
        val next = previousChoice ?: RouteChoice(source?.schedule() ?: TripSchedule(),
            customName.ifBlank { source?.itinerary?.title.orEmpty() }, 0)
        if (fresh != (source == null)) alternate = RouteChoice(schedule, name, selected)
        name = next.name
        val count = if (manualDates) maxOf(schedule.days.size, next.route.days.size) else next.route.days.size
        schedule = next.route.resize(count)
        selected = next.selected
    }

    fun change(plan: TripSchedule, day: Int) {
        if (plan.days.size != schedule.days.size) manualDates = true
        schedule = plan
        selected = day.coerceIn(plan.days.indices)
    }

    fun dates(first: String, last: String) {
        val count = dayCount(first, last)
        if (count < 1) return
        start = first
        manualDates = true
        change(schedule.resize(count), if (count > schedule.days.size) schedule.days.size else selected)
    }

    fun rememberCards(items: List<CatalogEntry>) {
        cards += items.associateBy { it.id }
    }

    fun registration(zone: String) {
        if (!automatic || start.isEmpty()) return
        val now = Clock.System.now()
        val today = now.toLocalDateTime(TimeZone.of(zone)).date.toString()
        val closingDay = maxOf(today, travelDay(start, -1))
        opens = now.toString()
        closes = localRegistrationInstant(closingDay, 18, 0, zone).orEmpty()
        if (!validRegistrationWindow(opens, closes)) closes = localRegistrationInstant(closingDay, 23, 59, zone).orEmpty()
    }
}
