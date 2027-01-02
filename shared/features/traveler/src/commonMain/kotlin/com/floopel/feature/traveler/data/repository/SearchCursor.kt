package com.floopel.feature.traveler.data.repository

import io.ktor.http.encodeURLParameter
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal fun StringBuilder.appendSearchCursor(cursor: String?, limit: Int) {
    append("&pagination=cursor&limit=").append(limit)
    if (cursor != null) append("&cursor=").append(cursor.encodeURLParameter())
}

internal fun JsonObject.searchContinuation(sent: String?, size: Int, limit: Int): String? {
    require(size <= limit)
    // A missing cursor field cannot confirm that all result families were searched.
    val raw = requireNotNull(this["next_cursor"])
    if (raw is JsonNull) return null
    require(raw is JsonPrimitive && raw.isString && raw.content.isNotBlank() && raw.content != sent && size > 0)
    return raw.content
}
