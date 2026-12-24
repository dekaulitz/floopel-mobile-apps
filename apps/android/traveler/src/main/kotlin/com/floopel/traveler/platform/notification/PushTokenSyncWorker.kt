package com.floopel.traveler.platform.notification

import android.content.Context
import androidx.work.*
import com.floopel.traveler.BuildConfig
import com.floopel.traveler.TravelerApplication
import com.floopel.feature.traveler.domain.repository.DeviceNotificationStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** Persist a sync signal only. Tokens, credentials and account IDs never enter WorkManager's database. */
class PushTokenSyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        if (!BuildConfig.FIREBASE_CONFIGURED || !AndroidPushDelivery.permitted(applicationContext)) return Result.success()
        return withContext(Dispatchers.Main.immediate) {
            val owner = (applicationContext as TravelerApplication).travelerRuntimeOwner()
            val identity = owner.runtime.identity
            val current = identity.view.first { !it.busy }
            // Do not interrupt an interactive login, onboarding or account-recovery transaction.
            if (current.googleOnboardingRequired || current.accountRecoveryRequired) return@withContext Result.success()
            if (!current.signedIn) {
                if (!owner.hasRefreshCredentialForPush()) return@withContext Result.success()
                identity.restore()
            }
            val restored = identity.view.first { !it.busy }
            if (!restored.signedIn) {
                val failure = restored.failure
                return@withContext if (owner.hasRefreshCredentialForPush() &&
                    (failure?.status == 0 || failure?.status == 429 || (failure?.status ?: 0) >= 500)) Result.retry() else Result.success()
            }
            when (owner.deviceNotifications.synchronize()) {
                DeviceNotificationStatus.REGISTRATION_FAILED -> Result.retry()
                else -> Result.success()
            }
        }
    }
    companion object {
        internal const val WorkName = "traveler-push-token-sync"
        fun enqueue(context: Context) {
            if (!BuildConfig.FIREBASE_CONFIGURED) return
            val request = OneTimeWorkRequestBuilder<PushTokenSyncWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
            // Rotation while an older signal runs must leave a final sync for the newest SDK token.
            WorkManager.getInstance(context).enqueueUniqueWork(WorkName, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }
}
