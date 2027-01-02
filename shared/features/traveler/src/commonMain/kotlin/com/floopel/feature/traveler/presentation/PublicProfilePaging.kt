package com.floopel.feature.traveler.presentation

import com.floopel.feature.traveler.domain.model.PublicGalleryPage

internal fun <T> ReadState<PublicGalleryPage<T>>.nextGalleryPage(): Int? =
    value?.takeIf { !loading && failure == null && it.page < it.totalPages }?.let { it.page + 1 }

internal fun <T> ReadState<PublicGalleryPage<T>>.appendGallery(
    incoming: ReadState<PublicGalleryPage<T>>, requested: Int, id: (T) -> String,
): ReadState<PublicGalleryPage<T>> {
    val next = incoming.value ?: return incoming
    if (incoming.loading || incoming.failure != null || requested == 1) return incoming
    val previous = value ?: return ReadState(failure = ReadFailure())
    if (next.page != requested || previous.page + 1 != next.page) return copy(loading = false, failure = ReadFailure())
    return ReadState(next.copy(items = (previous.items + next.items).distinctBy(id)))
}
