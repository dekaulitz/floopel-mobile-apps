package com.floopel.feature.traveler.presentation.itinerary

import com.floopel.feature.traveler.domain.model.*

/** A late preview may enrich this Stop; its display name never replaces the editable draft. */
internal fun stopPreview(stop: OwnedStop, hydrated: CatalogEntry?, fallback: String): CatalogEntry {
    val own = hydrated?.takeIf { it.id == stop.spotId && it.kind == CatalogKind.SPOT }
    val name = own?.title?.takeIf(String::isNotBlank) ?: stop.label.takeIf(String::isNotBlank) ?: fallback
    return own?.copy(title = name) ?: CatalogEntry(stop.spotId, stop.spotId, name, null, CatalogKind.SPOT, null)
}
