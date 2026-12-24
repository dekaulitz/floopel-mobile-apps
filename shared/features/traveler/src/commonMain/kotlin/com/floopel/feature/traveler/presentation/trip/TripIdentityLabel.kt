package com.floopel.feature.traveler.presentation.trip

/** Public projection only: an omitted display name never asks for private profile data. */
internal fun tripIdentityLabel(displayName: String, username: String, fallback: String): String =
    displayName.trim().takeIf(String::isNotEmpty)
        ?: username.trim().removePrefix("@").takeIf(String::isNotEmpty)?.let { "@$it" }
        ?: fallback
