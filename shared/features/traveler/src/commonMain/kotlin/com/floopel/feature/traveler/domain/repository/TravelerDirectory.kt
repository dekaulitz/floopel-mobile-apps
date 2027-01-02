package com.floopel.feature.traveler.domain.repository

import com.floopel.feature.traveler.domain.model.CatalogResult

data class TravelerHit(val username: String, val name: String, val avatar: String?, val followers: Int?)
data class TravelerHits(val items: List<TravelerHit>, val nextCursor: String?)

fun interface TravelerDirectory {
    suspend fun find(query: String, cursor: String?): CatalogResult<TravelerHits>
}
