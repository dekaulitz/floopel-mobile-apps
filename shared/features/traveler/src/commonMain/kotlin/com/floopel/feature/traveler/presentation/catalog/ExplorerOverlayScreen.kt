package com.floopel.feature.traveler.presentation.catalog

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import coil3.compose.AsyncImage
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.feature.traveler.domain.model.GeoPoint
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

/** Figma 313:5334/5427/5533/5739/5834. These overlays retain the Explorer map underneath. */
@Composable
internal fun ExplorerOverlayScreen(state: ExplorerState, model: ExplorerViewModel, locate: (suspend () -> GeoPoint?)?,
    openSearch: () -> Unit, close: () -> Unit) {
    val search = state.overlay == ExplorerOverlay.SEARCH
    val noResults = search && state.query.trim().length >= 3 && state.results.value?.isEmpty() == true && !state.results.loading
    val title = s(when {
        state.overlay == ExplorerOverlay.DEVICE -> Res.string.map_device_location
        state.overlay == ExplorerOverlay.UNAVAILABLE -> Res.string.map_access_unavailable
        noResults -> Res.string.map_search_no_results_title
        state.results.value?.isNotEmpty() == true -> Res.string.map_search_results_title
        else -> Res.string.location_search_title
    })
    val focus = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    Surface(Modifier.fillMaxSize().testTag("explorer-overlay"), color = MaterialTheme.colorScheme.surface) {
        Column {
            FloopelTopBar(title, contentPadding = PaddingValues(start = 12.dp, end = 20.dp, top = 4.dp, bottom = 4.dp),
                navigationIcon = { IconButton(close, Modifier.size(48.dp)) { Icon(FloopelIcons.ArrowBack, s(Res.string.back)) } })
            if (search) Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp)) {
                FloopelFormTextField(state.query, model::query, Modifier.fillMaxWidth().focusRequester(requester).testTag("explorer-location-query"),
                    label = { Text(s(Res.string.map_location_field)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }))
                if (state.results.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                state.results.failure?.let { ErrorPanel(it, model::retry) }
            }
            val results = state.results.value.orEmpty()
            if (search && results.isNotEmpty()) LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
                items(results, key = { it.id }) { entry ->
                    Row(Modifier.fillMaxWidth().clickable { focus.clearFocus(); model.select(entry) }.padding(vertical = 12.dp)
                        .testTag("explorer-location-${entry.id}"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(entry.title, style = MaterialTheme.typography.titleSmall)
                            Text(entry.ancestors.joinToString(" · ") { it.name }.ifBlank { entry.subtitle.orEmpty() },
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(FloopelIcons.ChevronRight, null, Modifier.size(20.dp))
                    }
                }
            } else Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    val illustration = when (state.overlay) {
                        ExplorerOverlay.DEVICE -> "explorer_location.svg"
                        ExplorerOverlay.UNAVAILABLE -> "explorer_location_unavailable.svg"
                        else -> "explorer_search.svg"
                    }
                    AsyncImage(Res.getUri("files/$illustration"), null, Modifier.size(192.dp, 128.dp).align(Alignment.CenterHorizontally))
                    Text(s(when {
                        state.overlay == ExplorerOverlay.DEVICE -> Res.string.map_use_location
                        state.overlay == ExplorerOverlay.UNAVAILABLE -> Res.string.map_choose_manually
                        noResults -> Res.string.map_no_matching_location
                        else -> Res.string.map_find_location
                    }), style = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp, lineHeight = 32.4.sp, fontWeight = FontWeight.Bold))
                    Text(s(when {
                        state.overlay == ExplorerOverlay.DEVICE -> Res.string.map_permission_body
                        state.overlay == ExplorerOverlay.UNAVAILABLE -> Res.string.map_manual_body
                        noResults -> Res.string.map_no_matching_body
                        else -> Res.string.map_find_location_body
                    }), style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 17.55.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (state.overlay == ExplorerOverlay.DEVICE) {
                        FloopelButton(s(Res.string.map_enable_location), { locate?.let(model::locate) }, Modifier.fillMaxWidth(), enabled = locate != null && !state.locating)
                        if (state.locating) LinearProgressIndicator(Modifier.fillMaxWidth())
                        FloopelButton(s(Res.string.map_search_manually), openSearch, Modifier.fillMaxWidth(), secondary = true, enabled = !state.locating)
                    } else if (state.overlay == ExplorerOverlay.UNAVAILABLE) FloopelButton(s(Res.string.location_search_title), openSearch, Modifier.fillMaxWidth())
                    else if (noResults) FloopelButton(s(Res.string.map_change_search), { requester.requestFocus() }, Modifier.fillMaxWidth())
                }
            }
        }
    }
}
