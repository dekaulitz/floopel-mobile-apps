package com.floopel.feature.traveler.presentation.account

import com.floopel.feature.traveler.presentation.afterSheetHide
import com.floopel.feature.traveler.presentation.travelerDate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.domain.model.isAdultTraveler
import com.floopel.feature.traveler.presentation.s
import com.floopel.feature.traveler.resources.*
import kotlinx.datetime.*
import org.jetbrains.compose.resources.stringArrayResource

@Composable
internal fun BirthDateField(value: String, today: LocalDate, enabled: Boolean, onChoose: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val months = stringArrayResource(Res.array.calendar_months_long)
    val title = s(Res.string.registration_choose_birth_date)
    AccountChoiceField(
        label = s(Res.string.account_birth_date),
        value = if (value.isBlank()) title else LocalDate.parse(value).travelerDate(),
        plainIcon = true, showIcon = value.isBlank(),
        icon = FloopelIcons.CalendarMonth,
        tag = "account-birthdate",
        enabled = enabled,
        expanded = open,
        onClick = { open = true },
    )
    if (!open) return

    AccountChoiceSheet(title, "birthday-sheet", { open = false }) { compact ->
        // Keep an uncommitted ISO date. The field starts empty and dismissing never applies a default.
        var draft by rememberSaveable(value) {
            mutableStateOf(value.ifBlank { today.minus(18, DateTimeUnit.YEAR).toString() })
        }
        val date = LocalDate.parse(draft)
        val adult = isAdultTraveler(draft, today.toString())
        val confirm: @Composable () -> Unit = {
            HorizontalDivider(Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Text(
                if (adult) date.travelerDate() else s(Res.string.account_birth_age, today.travelerDate()),
                Modifier.fillMaxWidth().padding(vertical = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                color = if (adult) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            )
            FloopelButton(s(Res.string.account_birth_apply), afterSheetHide { onChoose(draft); open = false },
                Modifier.fillMaxWidth().testTag("birthday-apply"), enabled = enabled && adult)
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            BirthdayCalendar(date, today, months) { draft = it.toString() }
            if (compact) confirm()
        }
        if (!compact) confirm()
    }
}

private enum class BirthPart { YEAR, MONTH, DAY }

private fun yearPage(year: Int) = year - (year - 1) % 12

@Composable
private fun BirthdayCalendar(date: LocalDate, today: LocalDate, months: List<String>, update: (LocalDate) -> Unit) {
    var part by rememberSaveable { mutableStateOf(BirthPart.YEAR) }
    var first by rememberSaveable { mutableIntStateOf(yearPage(date.year)) }
    val names = listOf(s(Res.string.account_birth_year), s(Res.string.account_birth_month), s(Res.string.account_birth_day))
    val values = listOf(date.year.toString(), months[date.month.ordinal], date.day.toString())
    val colors = MaterialTheme.colorScheme

    Row(Modifier.fillMaxWidth().background(colors.surfaceContainerLow, FloopelShape.control).padding(4.dp)
        .selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        BirthPart.entries.forEach { step ->
            val active = step == part
            val shape = FloopelShape.action
            Column(Modifier.weight(if (step == BirthPart.MONTH) 1.4f else 1f).heightIn(min = 54.dp)
                .testTag("birthday-part-${step.name.lowercase()}").clip(shape)
                .then(if (active) Modifier.background(colors.primaryContainer).border(1.dp, colors.primary, shape) else Modifier)
                .selectable(active, role = Role.Tab) { part = step; first = yearPage(date.year) }
                .padding(horizontal = 4.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(names[step.ordinal], style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
                    color = if (active) colors.primary else colors.onSurfaceVariant)
                Text(values[step.ordinal], style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                    color = if (active) colors.primary else colors.onSurface)
            }
        }
    }
    val firstDay = LocalDate(date.year, date.month, 1)
    fun shift(delta: Int) {
        when (part) {
            BirthPart.YEAR -> first += 12 * delta
            BirthPart.MONTH -> update(date.plus(delta, DateTimeUnit.YEAR))
            BirthPart.DAY -> update(date.plus(delta, DateTimeUnit.MONTH))
        }
    }
    val previous = when (part) {
        BirthPart.YEAR -> first > 1
        BirthPart.MONTH -> date.year > 1
        BirthPart.DAY -> firstDay > LocalDate(1, 1, 1)
    }
    val next = when (part) {
        BirthPart.YEAR -> first + 11 < today.year
        BirthPart.MONTH -> date.year < today.year
        BirthPart.DAY -> firstDay.plus(1, DateTimeUnit.MONTH) <= today
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ shift(-1) }, Modifier.testTag("birthday-previous"), enabled = previous) {
            Icon(FloopelIcons.ChevronRight, s(Res.string.account_birth_previous), Modifier.rotate(180f))
        }
        Text(when (part) {
            BirthPart.YEAR -> "$first – ${first + 11}"
            BirthPart.MONTH -> date.year.toString()
            BirthPart.DAY -> "${months[date.month.ordinal]} ${date.year}"
        }, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        IconButton({ shift(1) }, Modifier.testTag("birthday-next"), enabled = next) {
            Icon(FloopelIcons.ChevronRight, s(Res.string.account_birth_next))
        }
    }

    if (part == BirthPart.DAY) {
        BirthdayDays(firstDay, date, today, months, update)
    } else {
        val years = part == BirthPart.YEAR
        val columns = if (LocalDensity.current.fontScale > 1.25f) 2 else 3
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(12 / columns) { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(columns) { column ->
                        val index = row * columns + column
                        val number = if (years) first + index else index + 1
                        val active = if (years) number == date.year else index == date.month.ordinal
                        val selectable = if (years) number <= today.year else LocalDate(date.year, number, 1) <= today
                        val shape = FloopelShape.action
                        Box(Modifier.weight(1f).heightIn(min = 48.dp).testTag("birthday-${part.name.lowercase()}-$number")
                            .clip(shape).background(if (active && selectable) colors.primary else colors.surfaceContainerLow)
                            .selectable(active, enabled = selectable, role = Role.RadioButton) {
                                // Calendar arithmetic clamps 29 February and the 31st in shorter months.
                                update(if (years) date.plus(number - date.year, DateTimeUnit.YEAR)
                                    else date.plus(index - date.month.ordinal, DateTimeUnit.MONTH))
                                part = if (years) BirthPart.MONTH else BirthPart.DAY
                            }.padding(4.dp), contentAlignment = Alignment.Center) {
                            Text(if (years) number.toString() else months[index], style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (!selectable) colors.onSurfaceVariant else if (active) colors.onPrimary else colors.onSurface)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BirthdayDays(
    first: LocalDate,
    selected: LocalDate,
    today: LocalDate,
    months: List<String>,
    update: (LocalDate) -> Unit,
) {
    val weekdays = stringArrayResource(Res.array.calendar_weekdays_short)
    val offset = first.dayOfWeek.ordinal
    val count = first.daysUntil(first.plus(1, DateTimeUnit.MONTH))
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        weekdays.forEach {
            Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center, color = colors.onSurfaceVariant)
        }
    }
    Column(Modifier.selectableGroup()) {
        repeat((offset + count + 6) / 7) { row ->
            Row(Modifier.fillMaxWidth()) {
                repeat(7) { column ->
                    val day = row * 7 + column - offset + 1
                    if (day !in 1..count) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        val date = LocalDate(first.year, first.month, day)
                        val active = date == selected
                        val description = date.travelerDate()
                        Box(Modifier.weight(1f).heightIn(min = 48.dp).testTag("birthday-date-$date")
                            .semantics { contentDescription = description }
                            .selectable(active, enabled = date <= today, role = Role.RadioButton) { update(date) },
                            contentAlignment = Alignment.Center) {
                            Box(Modifier.defaultMinSize(minWidth = 40.dp, minHeight = 40.dp)
                                .then(if (active && date <= today) Modifier.background(colors.primary, CircleShape) else Modifier),
                                contentAlignment = Alignment.Center) {
                                Text(day.toString(), style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                    color = when {
                                        date > today -> colors.onSurfaceVariant.copy(alpha = .5f)
                                        active -> colors.onPrimary
                                        else -> colors.onSurface
                                    })
                            }
                        }
                    }
                }
            }
        }
    }
}
