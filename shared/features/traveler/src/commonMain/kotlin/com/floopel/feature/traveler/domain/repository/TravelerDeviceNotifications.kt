package com.floopel.feature.traveler.domain.repository

import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

enum class DeviceNotificationStatus { UNAVAILABLE, PERMISSION_REQUIRED, DENIED, REGISTERING, ENABLED, REGISTRATION_FAILED }
data class DeviceNotificationState(val status: DeviceNotificationStatus = DeviceNotificationStatus.UNAVAILABLE,
    val bindingId: String? = null)

/** Native host owns OS permission, provider token and settings; shared UI never receives tokens. */
interface TravelerDeviceNotifications {
    val state: StateFlow<DeviceNotificationState>
    val inboxChanges: Flow<Unit> get() = emptyFlow()
    fun activate()
    fun openSettings()
    fun refresh()
}

/** Explicit tap identity. A provider message cannot supply a navigation destination. */
data class TravelerPushTap(val requestId: Long, val notificationId: String, val bindingId: String)
