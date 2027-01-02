package com.floopel.feature.traveler.presentation.passport

internal data class PassportContentState(
    val completed: Boolean = false, val expandedQr: Boolean = false, val badgeId: String? = null)
