package com.floopel.traveler.platform.maps

import android.Manifest
import android.content.pm.PackageManager
import android.content.Intent
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.floopel.feature.traveler.domain.model.GeoPoint
import com.floopel.feature.traveler.TravelerMapLocationStatus
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume

/** Optional foreground discovery, independent of the stricter Quest GPS evidence policy. No background tracking. */
class AndroidMapLocation(private val activity: ComponentActivity) {
    private val manager = activity.getSystemService(LocationManager::class.java)
    private val mutex = Mutex()
    private var permission: CancellableContinuation<Boolean>? = null
    private var fix: CancellableContinuation<GeoPoint?>? = null
    private var settings: CancellableContinuation<Unit>? = null
    @android.annotation.SuppressLint("InvalidFragmentVersionForActivityResult")
    private val launcher = activity.registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        permission?.let { if (it.isActive) it.resume(grants[Manifest.permission.ACCESS_FINE_LOCATION] == true || grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true) }
        permission = null
    }
    @android.annotation.SuppressLint("InvalidFragmentVersionForActivityResult")
    private val settingsLauncher = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        settings?.let { if (it.isActive) it.resume(Unit) }; settings = null
    }
    init { activity.lifecycle.addObserver(LifecycleEventObserver { _, event ->
        if (event == Lifecycle.Event.ON_STOP) { fix?.cancel(); permission?.cancel() }
        if (event == Lifecycle.Event.ON_DESTROY) settings?.cancel()
    }) }
    private fun permitted() = activity.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    private fun enabledProviders() = manager.getProviders(true).filter { it == LocationManager.GPS_PROVIDER || it == LocationManager.NETWORK_PROVIDER }
    fun status(): TravelerMapLocationStatus = when {
        !permitted() -> TravelerMapLocationStatus.PERMISSION_REQUIRED
        enabledProviders().isEmpty() -> TravelerMapLocationStatus.SERVICES_DISABLED
        else -> TravelerMapLocationStatus.READY
    }
    suspend fun current(): GeoPoint? = read(allowPrompt = true)
    suspend fun currentIfGranted(): GeoPoint? = read(allowPrompt = false)

    @android.annotation.SuppressLint("MissingPermission")
    private suspend fun read(allowPrompt: Boolean): GeoPoint? = withContext(Dispatchers.Main.immediate) {
        mutex.withLock {
            if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@withLock null
            if (!permitted()) {
                if (!allowPrompt) return@withLock null
                val granted = suspendCancellableCoroutine { continuation ->
                    permission = continuation
                    continuation.invokeOnCancellation { permission = null }
                    launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }
                if (!granted) return@withLock null
            }
            if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@withLock null
            if (enabledProviders().isEmpty()) {
                if (!allowPrompt) return@withLock null
                suspendCancellableCoroutine { continuation ->
                    settings = continuation
                    continuation.invokeOnCancellation { settings = null }
                    settingsLauncher.launch(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                }
            }
            if (!permitted() || !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@withLock null
            val providers = enabledProviders()
            providers.mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
                .filter { SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos in 0..120_000_000_000L }
                .maxByOrNull { it.elapsedRealtimeNanos }?.let { return@withLock GeoPoint(it.latitude, it.longitude) }
            if (providers.isEmpty()) return@withLock null
            withTimeoutOrNull(15_000) {
                suspendCancellableCoroutine { continuation ->
                    val listener = object : LocationListener {
                        override fun onLocationChanged(location: Location) {
                            manager.removeUpdates(this); fix = null
                            if (continuation.isActive) continuation.resume(GeoPoint(location.latitude, location.longitude))
                        }
                        override fun onProviderEnabled(provider: String) {}
                        override fun onProviderDisabled(provider: String) {}
                        @Deprecated("Legacy location callback")
                        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                    }
                    fix = continuation
                    continuation.invokeOnCancellation { manager.removeUpdates(listener); fix = null }
                    var registered = false
                    providers.forEach { provider ->
                        try { manager.requestLocationUpdates(provider, 0L, 0f, listener, Looper.getMainLooper()); registered = true }
                        catch (_: SecurityException) { /* Approximate permission may exclude an individual provider. */ }
                        catch (_: IllegalArgumentException) { /* A provider can disappear between availability and registration. */ }
                    }
                    if (!registered) { manager.removeUpdates(listener); fix = null; if (continuation.isActive) continuation.resume(null) }
                }
            }
        }
    }
}
