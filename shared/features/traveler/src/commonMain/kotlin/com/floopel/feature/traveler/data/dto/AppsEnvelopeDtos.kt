package com.floopel.feature.traveler.data.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray

/** Canonical Apps metadata projected only within the Data layer. */
@Serializable
internal data class AppsMetaDto(
    @SerialName("request_id") val requestId: String,
    val timestamp: Long,
    val code: String,
)

/** The versioned HTTP problem profile carries its application code at the root. */
@Serializable
internal data class AppsProblemDto(
    val type: String,
    val title: String,
    val status: Int,
    val code: String,
    val detail: String? = null,
    val details: JsonArray? = null,
    @SerialName("request_id") val requestId: String? = null,
    val timestamp: Long? = null,
)
