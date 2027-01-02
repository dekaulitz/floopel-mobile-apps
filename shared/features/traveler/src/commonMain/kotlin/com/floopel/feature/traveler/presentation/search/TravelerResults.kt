package com.floopel.feature.traveler.presentation.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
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

internal class DirectoryActions(val showAll: () -> Unit, val more: () -> Unit, val retry: () -> Unit)

internal fun LazyListScope.travelerResults(state: HomeSearchState, open: (String) -> Unit, actions: DirectoryActions) {
    val people = state.travelers ?: return
    val rows = people.value?.items.orEmpty()
    if (!state.fullDirectory && rows.isEmpty() && people.failure == null && !people.loading) return
    item("traveler-heading") {
        Text(s(Res.string.home_search_travelers).uppercase(),
            Modifier.padding(top = 14.dp, bottom = 6.dp).semantics { heading() },
            color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
    // Keep catalog hits within reach in a mixed search. The directory has its own scroll and cursor.
    val cursor = people.value?.nextCursor
    val preview = !state.fullDirectory && (rows.size > 3 || cursor != null)
    items(if (preview) rows.take(3) else rows, key = { "traveler-row-" + it.username.lowercase() }) { person ->
        TravelerResult(person, open)
    }
    when {
        people.loading && rows.isEmpty() -> item("traveler-loading") { TravelerRowsLoading(3) }
        preview -> item("traveler-all") {
            TextButton(actions.showAll, Modifier.testTag("traveler-all")) { Text(s(Res.string.search_all_travelers)) }
        }
        people.failure != null -> item("traveler-retry") {
            val seconds = retrySecondsRemaining(people.failure.retryAtMillis)
            Text(s(Res.string.home_search_travelers_failed))
            TextButton(onClick = actions.retry, enabled = seconds == 0, modifier = Modifier.testTag("traveler-retry")) {
                Text(if (seconds > 0) s(Res.string.verification_resend_countdown, seconds) else s(Res.string.retry))
            }
        }
        rows.isEmpty() -> item("traveler-empty") { Text(s(Res.string.home_search_empty)) }
        cursor != null -> item("traveler-append") {
            key(cursor) { NextPage(cursor, people, actions.more) { TravelerRowsLoading(1) } }
        }
    }
}

@Composable
private fun TravelerRowsLoading(count: Int) {
    Box(Modifier.testTag("traveler-loading")) {
        LoadingLayout { phase ->
            repeat(count) {
                Row(Modifier.fillMaxWidth().heightIn(min = 76.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    LoadingBlock(Modifier.size(40.dp), phase, shape = CircleShape)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LoadingBlock(Modifier.fillMaxWidth(.88f).height(16.dp), phase)
                        LoadingBlock(Modifier.fillMaxWidth(.65f).height(13.dp), phase)
                        LoadingBlock(Modifier.fillMaxWidth(.48f).height(13.dp), phase)
                    }
                    LoadingBlock(Modifier.width(80.dp).height(40.dp), phase, shape = MaterialTheme.shapes.medium)
                }
            }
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
