package com.floopel.feature.traveler.presentation.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.feature.traveler.domain.repository.TravelerHit
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

internal fun LazyListScope.travelerResults(state: HomeSearchState, open: (String) -> Unit, more: () -> Unit) {
    val people = state.travelers ?: return
    val rows = people.value?.items.orEmpty()
    val only = state.query.trimStart().startsWith('@') || state.showResults && state.results.value.isNullOrEmpty()
    if (!only && rows.isEmpty() && people.failure == null) return
    item("traveler-heading") {
        Text(s(Res.string.home_search_travelers).uppercase(),
            Modifier.padding(top = 14.dp, bottom = 6.dp).semantics { heading() },
            color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
    val collapsed = !state.expandedTravelers && !state.query.trimStart().startsWith('@') && rows.size > 3
    items(if (collapsed) rows.take(3) else rows, key = { "traveler-row-" + it.username }) { person -> TravelerResult(person, open) }
    when {
        people.loading -> item { LoadingRows(if (rows.isEmpty()) 3 else 1, avatar = true) }
        people.failure != null -> item {
            Text(s(Res.string.home_search_travelers_failed))
            TextButton(onClick = more) { Text(s(Res.string.retry)) }
        }
        rows.isEmpty() -> item { Text(s(Res.string.home_search_empty)) }
        collapsed || people.value?.nextPage != null -> item {
            TextButton(onClick = more) { Text(s(Res.string.search_group_more)) }
        }
    }
}

@Composable
private fun TravelerResult(person: TravelerHit, open: (String) -> Unit) {
    val label = s(Res.string.friend_profile)
    Row(Modifier.fillMaxWidth().heightIn(min = 76.dp).testTag("traveler-result")
        .clickable(role = Role.Button, onClickLabel = label) { open(person.username) }.padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        TravelerAvatar(profileInitials(person.name), 40.dp, person.avatar)
        Column(Modifier.weight(1f)) {
            Text(person.name, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 21.sp)
            Text("@${person.username}", fontSize = 13.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            person.followers?.let {
                Text("$it " + s(Res.string.friend_followers), fontSize = 13.sp, lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.medium) {
            Text(label, Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        }
    }
}
