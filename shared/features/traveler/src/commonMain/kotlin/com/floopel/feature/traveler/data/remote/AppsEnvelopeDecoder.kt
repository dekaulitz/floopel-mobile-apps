package com.floopel.feature.traveler.data.remote

import com.floopel.feature.traveler.data.dto.AppsProblemDto
import com.floopel.feature.traveler.data.dto.AppsMetaDto
import com.floopel.feature.traveler.domain.model.CatalogFieldIssue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

private val appsEnvelopeJson = Json
private val canonicalAppsCode = Regex("^[A-Z][A-Z0-9]*(?:_[A-Z0-9]+)*$")
private val canonicalAppsId = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
private val canonicalRequestId = Regex("^[A-Za-z0-9._:-]{1,128}$")

/** Validates UUID shape before an identifier is interpolated into an Apps path. */
internal fun validAppsId(value: String): Boolean = canonicalAppsId.matches(value)

/** Metadata constraints follow the canonical contract without normalizing business codes. */
internal fun AppsMetaDto.requireCanonical() {
    require(canonicalRequestId.matches(requestId) && timestamp >= 0 && canonicalAppsCode.matches(code))
}

/** JSON success has exactly data/meta; metadata shape and payload validation remain operation-owned. */
internal fun JsonObject.isAppsSuccessEnvelope(): Boolean =
    keys == setOf("data", "meta") && this["meta"] is JsonObject

/** Parameters/casing do not change the versioned error media type. */
internal fun isAppsProblemContentType(value: String): Boolean =
    value.substringBefore(';').trim().equals("application/problem+json", ignoreCase = true)

/** Malformed/proxy/legacy errors stay unknown; a body cannot contradict its HTTP status. */
internal fun canonicalAppsFailureCode(body: String?, status: Int): String? =
    canonicalAppsProblem(body, status)?.code

/** Only typed field/code pairs cross the Data boundary; occurrence text is never a UI branch token. */
internal fun canonicalAppsFailureIssues(body: String?, status: Int): List<CatalogFieldIssue> =
    canonicalAppsProblem(body, status)?.details.orEmpty().mapNotNull { detail ->
        val fields = detail as? JsonObject ?: return@mapNotNull null
        val field = (fields["field"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val code = (fields["code"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (field.isNullOrBlank() || code.isNullOrBlank()) null else CatalogFieldIssue(field, code)
    }

private fun canonicalAppsProblem(body: String?, httpStatus: Int): AppsProblemDto? = body?.let {
    runCatching {
        val root = appsEnvelopeJson.parseToJsonElement(it) as? JsonObject ?: error("Invalid problem")
        val problem = appsEnvelopeJson.decodeFromJsonElement(AppsProblemDto.serializer(), root)
        require(problem.status in 400..599 && problem.status == httpStatus)
        require(problem.type == "about:blank" && problem.title.isNotBlank() && canonicalAppsCode.matches(problem.code))
        require((root["status"] as? JsonPrimitive)?.let { value -> !value.isString && value.intOrNull == httpStatus } == true)
        for (key in listOf("type", "title", "code", "detail", "request_id")) {
            if (key in root) require((root[key] as? JsonPrimitive)?.isString == true)
        }
        problem.requestId?.let { id -> require(canonicalRequestId.matches(id)) }
        if ("timestamp" in root) require((root["timestamp"] as? JsonPrimitive)?.let { value ->
            !value.isString && value.longOrNull?.let { timestamp -> timestamp >= 0 } == true
        } == true)
        if ("details" in root) require(root["details"] !is JsonNull && problem.details != null)
        problem.details.orEmpty().forEach { detail ->
            val fields = detail as? JsonObject ?: error("Invalid problem detail")
            require(fields.keys.all { key -> key in setOf("field", "code", "message") })
            require((fields["message"] as? JsonPrimitive)?.isString == true)
            for (key in listOf("field", "code")) {
                if (key in fields) require((fields[key] as? JsonPrimitive)?.isString == true)
            }
        }
        problem
    }.getOrNull()
}
