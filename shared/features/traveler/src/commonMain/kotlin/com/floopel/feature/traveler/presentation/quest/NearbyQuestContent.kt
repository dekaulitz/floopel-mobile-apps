package com.floopel.feature.traveler.presentation.quest

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.feature.traveler.domain.model.QuestCatalogItem
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

@Composable
internal fun NearbyQuestContent(nearby: NearbyQuests, configured: Boolean, model: TravelerViewModel,
    groupQuests: List<QuestCatalogItem>) {
    val read = nearby.result
    val page = read.value
    val failure = read.failure
    val denied = failure?.code == "LOCATION_DENIED"
    val unavailable = failure?.code == "LOCATION_UNAVAILABLE"
    val restricted = failure?.status == 403 && failure.code != "DEVICE_UNAVAILABLE"
    val options = nearby.step == NearbyStep.OPTIONS
    val consent = nearby.step == NearbyStep.CONSENT
    val title = when {
        options -> Res.string.near_options
        read.loading && page == null -> Res.string.near_area
        consent -> Res.string.near_consent
        denied -> Res.string.near_denied
        unavailable -> Res.string.gps_unavailable
        restricted -> Res.string.near_restricted
        page?.items?.isNotEmpty() == true -> Res.string.near_results
        else -> Res.string.near_empty_heading
    }
    val exit = { model.showNearbyStep(null) }
    Column(Modifier.fillMaxSize().testTag("nearby-content")) {
        JournalToolbar(s(title), model::back, showBackSurface = !options, neutralBack = options)
        if (read.loading && page == null) {
            LoadingLayout(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) { phase ->
                LoadingBlock(Modifier.fillMaxWidth().aspectRatio(360f / 186f), phase)
                Spacer(Modifier.height(7.dp))
                LoadingBlock(Modifier.fillMaxWidth(.4f).height(16.dp), phase)
                Spacer(Modifier.height(7.dp))
                LoadingBlock(Modifier.fillMaxWidth(.81f).height(22.dp), phase)
                Spacer(Modifier.height(7.dp))
                LoadingBlock(Modifier.fillMaxWidth(.65f).height(20.dp), phase)
                Spacer(Modifier.height(14.dp))
                LoadingBlock(Modifier.fillMaxWidth().height(48.dp), phase)
            }
            return
        }
        LazyColumn(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (options) 9.dp else 14.dp)) {
            when {
                options -> {
                    item {
                        QuestShortcut(s(Res.string.near_check), "area_target", s(Res.string.near_wait_hint),
                            Modifier.testTag("nearby-check"), emphasizeArrow = true) { model.showNearbyStep(NearbyStep.CONSENT) }
                    }
                    items(groupQuests, key = { it.id }) { entry ->
                        val card = entry.card
                        val count = if (card.activityCount == 1) s(Res.string.group_one_activity)
                            else s(Res.string.location_activity_count, card.activityCount)
                        val reward = card.xp?.takeIf { it > 0 }?.let { "+" + s(Res.string.xp, it) }
                        QuestShortcut(card.title, "profile_quest", listOfNotNull(count, reward).joinToString(" · "),
                            Modifier.testTag("other-quest-${entry.id}"), divided = true) {
                            model.open(TravelerRoute(Destination.QUEST, card.slug))
                        }
                    }
                    item {
                        QuestShortcut(s(Res.string.quest_groups), "nav_profile", s(Res.string.near_invites),
                            Modifier.testTag("other-quest-groups"), divided = true) { model.open(TravelerRoute(Destination.QUEST_GROUPS)) }
                    }
                }
                !configured || failure?.code == "DEVICE_UNAVAILABLE" -> item { Body(s(Res.string.near_device)) }
                consent -> {
                    item { StatusHeading(s(Res.string.near_ask), s(Res.string.near_scope)) }
                    item { FloopelButton(s(Res.string.near_allow), { model.findNearbyQuests() },
                        Modifier.fillMaxWidth().testTag("nearby-allow"), inset = false) }
                    item { FloopelButton(s(Res.string.near_decline), exit,
                        Modifier.fillMaxWidth().testTag("nearby-cancel"), secondary = true, inset = false) }
                }
                denied || unavailable || restricted || (failure == null && page?.items?.isEmpty() == true) -> {
                    item {
                        when {
                            denied -> StatusHeading(s(Res.string.near_not_allowed), s(Res.string.near_public))
                            unavailable -> StatusHeading(s(Res.string.gps_missing), s(Res.string.near_public))
                            restricted -> StatusHeading(s(Res.string.near_blocked), s(Res.string.near_blocked_text))
                            else -> StatusHeading(s(Res.string.near_empty), s(Res.string.near_empty_body))
                        }
                    }
                    if (restricted) item {
                        FloopelButton(s(Res.string.near_catalog), exit,
                            Modifier.fillMaxWidth().testTag("nearby-catalog"), inset = false)
                    }
                    item { FloopelButton(s(if (failure == null) Res.string.near_again else Res.string.retry),
                        { model.showNearbyStep(NearbyStep.CONSENT) },
                        Modifier.fillMaxWidth().testTag("nearby-retry"), secondary = restricted, inset = false) }
                }
                failure != null -> item { ErrorPanel(failure) { model.showNearbyStep(NearbyStep.CONSENT) } }
                page != null -> {
                    items(page.items, key = { it.id }) { entry ->
                        // Always enter the authenticated reader first. A nearby result is not enrollment,
                        // permission to collect a point or evidence that verification has succeeded.
                        val detail: () -> Unit = { model.open(TravelerRoute(Destination.QUEST, entry.card.slug, NearbyQuestReader)) }
                        val checkIn = entry.hasGps == true && entry.card.activityCount == 1 &&
                            entry.availability == "active" && entry.executionStatus == "available"
                        val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Column(Modifier.fillMaxWidth().clickable(enabled = !read.loading,
                                onClickLabel = s(Res.string.quest_detail), onClick = detail),
                                verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                QuestCover(entry.card.covers)
                                Text(s(Res.string.near_found), style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.72.sp,
                                    fontWeight = FontWeight.Bold, lineHeightStyle = lines), color = MaterialTheme.colorScheme.primary)
                                StatusTitle(entry.card.title)
                                val count = s(Res.string.location_activity_count, entry.card.activityCount)
                                Text(if (entry.hasGps == true) s(Res.string.quest_location_verification) + "  ·  " + count else count,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp,
                                        fontWeight = FontWeight.Normal, letterSpacing = (-0.15).sp, lineHeightStyle = lines),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            FloopelButton(s(if (checkIn) Res.string.near_verification else Res.string.quest_detail), detail,
                                Modifier.fillMaxWidth().testTag("nearby-open-" + entry.id), enabled = !read.loading, inset = false)
                        }
                    }
                    if (page.page < page.totalPages) item {
                        FloopelButton(s(Res.string.more), { model.findNearbyQuests(next = true) },
                            Modifier.fillMaxWidth().testTag("nearby-more"), enabled = !read.loading, inset = false)
                    }
                }
            }
            if (!restricted && !nearby.hasMatches && (!consent || !configured)) item {
                FloopelButton(s(if (options) Res.string.near_catalog else Res.string.near_all), exit,
                    Modifier.fillMaxWidth().testTag("nearby-catalog"), secondary = true, inset = options,
                    outlineColor = if (options) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.primaryContainer)
            }
        }
    }
}
