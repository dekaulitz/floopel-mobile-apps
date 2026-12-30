package com.floopel.feature.traveler.presentation.trip

import com.floopel.feature.traveler.presentation.travelerMonths
import com.floopel.feature.traveler.presentation.travelerDate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.Media
import com.floopel.feature.traveler.presentation.s
import com.floopel.feature.traveler.resources.*
import kotlinx.datetime.LocalDate

/** Jurnal Jogja: the same public preview appears on Home and city detail. */
@Composable
internal fun OpenTripAgenda(items: List<OpenTrip>, tag: String, open: (String) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        items.distinctBy { it.id }.take(3).forEachIndexed { index, trip ->
            if (index != 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val date = LocalDate.parse(trip.startsOn)
            val dateDescription = date.travelerDate()
            val month = travelerMonths()[date.month.ordinal].uppercase()
            val organizer = tripIdentityLabel(trip.organizer.displayName, trip.organizer.username, s(Res.string.trip_organizer))
            val firstArrival = trip.routePreview?.firstArriveTime?.takeIf(String::isNotBlank)
                ?: trip.previewSpot?.takeIf { it.day == 1 && it.position == 1 }?.arriveTime
            val time = firstArrival?.takeIf(String::isNotBlank)?.let {
                listOf(it.replace(':', '.'), tripZoneAbbreviation(trip.timezone)).filter(String::isNotBlank).joinToString(" ")
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 80.dp).testTag("$tag-${trip.id}")
                .clickable(role = Role.Button) { open(trip.id) }, verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FloopelSpace.medium)) {
                Media(trip.banner?.url ?: trip.previewSpot?.spot?.coverUrl, Modifier.size(76.dp).clip(FloopelShape.control).testTag("$tag-image-${trip.id}"))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(trip.name, Modifier.fillMaxWidth().testTag("$tag-title-${trip.id}"), style = MaterialTheme.typography.titleMedium.copy(
                        lineHeightStyle = FloopelCatalogTypography.detailMetadata.lineHeightStyle, lineHeight = 23.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(organizer, time).joinToString(" · "), Modifier.testTag("$tag-meta-${trip.id}"), style = FloopelCatalogTypography.detailMetadata,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(if (trip.remainingParticipants == 0) s(Res.string.trip_registration_full)
                        else s(Res.string.home_left, trip.remainingParticipants),
                        Modifier.testTag("$tag-seats-${trip.id}"), style = MaterialTheme.typography.labelLarge.copy(
                            lineHeightStyle = FloopelCatalogTypography.detailMetadata.lineHeightStyle, lineHeight = 20.sp), color = MaterialTheme.colorScheme.primary)
                }
                Column(Modifier.testTag("$tag-date-${trip.id}")
                .clearAndSetSemantics { contentDescription = dateDescription }.sizeIn(minWidth = 48.dp, minHeight = 56.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp)).padding(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text(date.day.toString(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
                        fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold)
                    Text(month, maxLines = 1, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}
