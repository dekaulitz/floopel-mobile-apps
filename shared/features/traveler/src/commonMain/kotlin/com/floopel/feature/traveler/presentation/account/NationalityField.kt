package com.floopel.feature.traveler.presentation.account

import com.floopel.feature.traveler.presentation.afterSheetChoice
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.FloopelFormTextField
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.domain.model.NationalityOption
import com.floopel.feature.traveler.presentation.s
import com.floopel.feature.traveler.resources.*

@Composable
internal fun NationalityField(
    selected: String,
    options: List<NationalityOption>,
    enabled: Boolean,
    onSelect: (String) -> Unit,
    phoneRegion: Boolean = false,
    plainIcon: Boolean = phoneRegion,
    preferredRegion: String = "",
    registration: Boolean = false,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val title = s(if (phoneRegion) Res.string.account_country_choose else Res.string.registration_choose_nationality)
    AccountChoiceField(
        label = s(if (phoneRegion) Res.string.profile_contact_region else Res.string.nationality),
        value = options.firstOrNull { it.code == selected }?.let { when {
            phoneRegion -> it.phoneLabel
            registration -> it.label + " · " + it.code
            else -> it.label
        } } ?: title,
        showIcon = !registration || selected.isBlank(),
        icon = FloopelIcons.Search,
        tag = if (phoneRegion) "contact-region" else "account-nationality",
        enabled = enabled && options.isNotEmpty(),
        expanded = open,
        plainIcon = plainIcon,
        artwork = if (plainIcon) "contact_lens" else null,
        onClick = { open = true },
    )
    if (open) {
        AccountChoiceSheet(title, "nationality-sheet", { open = false }, tall = true, countryPicker = true) { compact ->
            CountrySearch(options, selected, compact, enabled, phoneRegion, preferredRegion, afterSheetChoice { code ->
                onSelect(code)
                open = false
            })
        }
    }
}

@Composable
private fun ColumnScope.CountrySearch(
    options: List<NationalityOption>,
    selected: String,
    compact: Boolean,
    enabled: Boolean,
    phoneRegion: Boolean,
    preferredRegion: String,
    choose: (String) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val index = remember(options) { NationalitySearch(options) }
    val found = remember(index, query, selected, phoneRegion, preferredRegion) {
        index.matches(query, selected.ifBlank { preferredRegion }, phoneRegion)
    }
    var cursor by remember(found, query) { mutableIntStateOf(-1) }
    val scroll = rememberLazyListState()
    val focus = remember { FocusRequester() }
    LaunchedEffect(query, cursor) {
        if (cursor < 0) scroll.scrollToItem(0)
        else if (scroll.layoutInfo.visibleItemsInfo.none { it.index == cursor && it.offset >= 0 &&
                it.offset + it.size <= scroll.layoutInfo.viewportEndOffset }) scroll.scrollToItem(cursor)
    }
    fun submit() {
        if (phoneRegion && cursor < 0 && found.size > 1 && query.trim().removePrefix("+").all { it.isDigit() }) return
        if (enabled && (cursor >= 0 || query.isNotBlank())) found.getOrNull(cursor.coerceAtLeast(0))?.let { choose(it.code) }
    }

    val hint = s(Res.string.account_country_search)
    FloopelFormTextField(
        query, { query = it },
        Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("nationality-query")
            .semantics { contentDescription = hint }.focusRequester(focus)
            .onPreviewKeyEvent { event ->
                when (event.key) {
                    Key.DirectionDown, Key.DirectionUp -> {
                        if (event.type == KeyEventType.KeyDown && found.isNotEmpty()) {
                            cursor = (cursor + if (event.key == Key.DirectionDown) 1 else -1).coerceIn(0, found.lastIndex)
                        }
                        true
                    }
                    Key.Enter, Key.NumPadEnter -> {
                        if (event.type == KeyEventType.KeyDown) submit()
                        true
                    }
                    else -> false
                }
            },
        singleLine = true,
        leadingIcon = { Icon(FloopelIcons.Search, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary) },
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        placeholder = { Text(hint, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp)) },
        trailingIcon = if (query.isEmpty()) null else ({
            IconButton({ query = ""; focus.requestFocus() }, Modifier.testTag("nationality-clear")) {
                Icon(FloopelIcons.Close, s(Res.string.account_country_clear), Modifier.size(18.dp))
            }
        }),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { submit() }),
    )
    Text(if (query.isBlank()) s(Res.string.account_country_list) else s(Res.string.account_country_results, found.size),
        Modifier.padding(top = if (compact) 4.dp else 14.dp, bottom = if (compact) 2.dp else 7.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.labelMedium.copy(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Normal),
        color = MaterialTheme.colorScheme.onSurfaceVariant)

    val countries = s(Res.string.account_country_list)
    LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("nationality-options").selectableGroup()
        .semantics { contentDescription = countries }, state = scroll, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        if (found.isEmpty()) item {
            Column(Modifier.fillMaxWidth().padding(vertical = if (compact) 12.dp else 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(FloopelIcons.Language, null, Modifier.size(30.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(s(Res.string.account_country_missing), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                Text(s(Res.string.account_country_try_again), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
        itemsIndexed(found, key = { _, item -> item.code }) { i, country ->
            CountryRow(country, country.code == selected, cursor == i, enabled, phoneRegion) { choose(country.code) }
        }
    }
}

@Composable
private fun CountryRow(country: NationalityOption, selected: Boolean, highlighted: Boolean, enabled: Boolean,
    phoneRegion: Boolean, choose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = FloopelShape.action
    Row(Modifier.fillMaxWidth().heightIn(min = 55.dp).testTag("nationality-${country.code}")
        .clip(shape).background(colors.surface)
        .then(if (highlighted) Modifier.border(2.dp, colors.primary, shape) else Modifier)
        .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = choose)
        .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.defaultMinSize(minWidth = 36.dp, minHeight = 35.dp)
            .background(colors.surfaceContainerLow, FloopelShape.thumbnail)
            .padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
            Text(country.code, style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, lineHeight = 17.sp),
                fontWeight = FontWeight.SemiBold, color = colors.onSurfaceVariant)
        }
        Text(if (phoneRegion) country.phoneLabel else country.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.copy(
            fontSize = 16.sp, lineHeight = 21.sp, letterSpacing = (-0.24).sp),
            color = colors.onSurface, fontWeight = FontWeight.Normal)
    }
}
