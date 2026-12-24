package com.floopel.feature.traveler.testing

import io.ktor.http.HttpStatusCode

/** Versioned wire fixture. Raw details let negative tests exercise malformed server payloads. */
internal fun problemFixture(status: Int, code: String, details: String? = null): String =
    """{"type":"about:blank","title":"${HttpStatusCode.fromValue(status).description}","status":$status,"code":"$code","request_id":"mobile-request:1"${details?.let { ",\"details\":$it" }.orEmpty()}}"""
