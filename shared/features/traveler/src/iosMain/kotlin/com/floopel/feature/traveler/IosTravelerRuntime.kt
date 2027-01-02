package com.floopel.feature.traveler

import com.floopel.feature.traveler.core.network.AppPlatform
import com.floopel.feature.traveler.core.network.TravelerReadCache
import com.floopel.feature.traveler.data.remote.NativeApi
import com.floopel.feature.traveler.domain.repository.ItineraryRecoveryStore
import com.floopel.feature.traveler.domain.repository.RefreshCredentialStore
import com.floopel.feature.traveler.domain.repository.TravelerIntroProgress
import com.floopel.feature.traveler.domain.repository.TravelerStartupRepository
import com.floopel.feature.traveler.domain.repository.TripRecoveryStore
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.HttpTimeout
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.Foundation.NSUserDefaults
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** A missing item is a successful read with no value. Other Keychain failures are retryable. */
class IosSecureRead(val value: String?, val succeeded: Boolean)

/** The native host supplies Keychain and presentation without exporting transport types to Swift. */
interface IosTravelerPlatform {
    fun readRecord(key: String): IosSecureRead
    fun writeRecord(key: String, value: String): Boolean
    fun removeRecord(key: String): Boolean
    fun share(text: String)
}

@OptIn(ExperimentalUuidApi::class)
internal fun iosTravelerRuntime(origin: String, appVersion: String, platform: IosTravelerPlatform): TravelerRuntime {
    val api = NativeApi(HttpClient(Darwin) {
        followRedirects = false
        install(HttpTimeout) { requestTimeoutMillis = 30_000 }
    }, origin, AppPlatform.IOS, readCache = TravelerReadCache(), appVersion = appVersion)
    val refresh = IosSecureRecord(platform, "refresh")
    return travelerRuntime(
        api,
        refreshStore = object : RefreshCredentialStore {
            override fun read(): String? = refresh.read()
            override fun write(credential: String) = refresh.write(credential)
            override fun clear() = refresh.clear()
        },
        itineraryStore = IosSecureRecord(platform, "itinerary-recovery"),
        tripStore = IosSecureRecord(platform, "trip-recovery"),
        distributionStore = IosSecureRecord(platform, "distribution-recovery"),
        questGroupStore = IosSecureRecord(platform, "quest-group-recovery"),
        newOperationKey = { Uuid.generateV7().toString() },
        mediaStore = IosSecureRecord(platform, "media-recovery"),
        creationRouteStore = IosSecureRecord(platform, "trip-creation-routes"),
        startup = IosTravelerStartupPreferences(),
    )
}

private class IosSecureRecord(private val platform: IosTravelerPlatform, private val key: String) :
    ItineraryRecoveryStore, TripRecoveryStore {
    override fun read(): String? {
        val result = platform.readRecord(key)
        check(result.succeeded) { "Protected Traveler storage is unavailable" }
        return result.value
    }

    override fun write(record: String) {
        check(platform.writeRecord(key, record)) { "Protected Traveler storage is unavailable" }
    }

    override fun clear() {
        check(platform.removeRecord(key)) { "Protected Traveler storage is unavailable" }
    }
}

@OptIn(ExperimentalForeignApi::class)
private class IosTravelerStartupPreferences : TravelerStartupRepository {
    private val defaults = NSUserDefaults.standardUserDefaults
    private val key = "traveler.intro.progress.v1"

    // Only the non-sensitive install/intro checkpoint lives in UserDefaults.
    override suspend fun read(): TravelerIntroProgress = withContext(Dispatchers.Default) {
        val progress = defaults.integerForKey(key).toInt()
        if (progress == 4) TravelerIntroProgress(completed = true, step = 3)
        else TravelerIntroProgress(step = progress.coerceIn(0, 3))
    }

    override suspend fun saveStep(step: Int): Unit = withContext(Dispatchers.Default) {
        require(step in 0..3)
        if (defaults.integerForKey(key).toInt() != 4) defaults.setInteger(step.toLong(), forKey = key)
    }

    override suspend fun complete(): Unit = withContext(Dispatchers.Default) {
        defaults.setInteger(4L, forKey = key)
    }
}
