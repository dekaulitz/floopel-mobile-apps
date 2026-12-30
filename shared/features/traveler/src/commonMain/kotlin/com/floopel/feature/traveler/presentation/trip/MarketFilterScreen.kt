package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.component.FloopelTopBar
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.core.designsystem.theme.FloopelSpace
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.resources.*

/** Jurnal Jogja 2278:71528. The agenda keeps its committed search until Apply. */
@Composable
internal fun MarketFilterScreen(draft: MarketFilterDraft, model: TravelerViewModel) {
    val filter = draft.filter
    val from = filter.fromDate.orEmpty()
    val to = filter.toDate.orEmpty()
    val days = dayCount(from, to)
    val area = filter.locationName ?: s(if (filter.locationId == null) Res.string.discovery_all_locations
        else Res.string.discovery_selected_location)
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxSize(), color = colors.surface) {
        Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
            FloopelTopBar(s(Res.string.market_search), contentPadding = PaddingValues(14.dp, 4.dp),
                navigationIcon = {
                    JournalBackButton(model::back, Modifier.testTag("market-filter-back"))
                })
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = FloopelSpace.gutter, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                MarketField(s(Res.string.market_destination), listOf(area, draft.query.trim())
                    .filter(String::isNotEmpty).joinToString(" · "), "discovery-location-filter", model::openDiscoveryLocations,
                    icon = { JournalIcon("pin", 20.dp, colors.primary) })
                MarketField(s(Res.string.trip_kind_travel_dates),
                    if (days == 0) s(Res.string.discovery_all_dates)
                    else tripCatalogDate(from, to, travelerMonths()),
                    "discovery-date-filter", model::openDiscoveryDates,
                    icon = { Icon(FloopelIcons.CalendarMonth, null, Modifier.size(20.dp), tint = colors.primary) }) {
                    if (days > 0) Surface(shape = FloopelShape.pill, color = colors.primaryContainer) {
                        Text(dayTotal(days), Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelMedium, color = colors.primary)
                    }
                    Icon(FloopelIcons.ChevronRight, null, Modifier.size(18.dp).rotate(90f), tint = colors.primary)
                }
                FloopelButton(s(Res.string.market_apply), { model.applyMarketFilters() },
                    Modifier.fillMaxWidth().testTag("market-apply"), inset = false)
                FloopelButton(s(Res.string.market_clear), { model.applyMarketFilters(clear = true) },
                    Modifier.fillMaxWidth().testTag("market-clear"), secondary = true, inset = false)
            }
        }
    }
}

@Composable
private fun MarketField(label: String, value: String, tag: String, open: () -> Unit,
    icon: @Composable () -> Unit, trailing: @Composable RowScope.() -> Unit = {}) {
    Surface(open, Modifier.fillMaxWidth().testTag(tag), shape = FloopelShape.publicationCover,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Row(Modifier.heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            icon()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text(value, style = MaterialTheme.typography.bodyLarge)
            }
            trailing()
        }
    }
}
