package com.floopel.traveler.platform.notification

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import com.floopel.feature.traveler.feature.notification.PushDeviceBindingOwner
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import java.util.UUID

/** Retained owner holds application context; permission launchers belong to each Activity instance. */
class AndroidDeviceNotifications(private val context: Context, private val runtime: TravelerRuntime,
    private val storageScope: String, private val configured: Boolean, private val scope: CoroutineScope) : TravelerDeviceNotifications {
    private val preferences = context.getSharedPreferences("push_delivery_$storageScope", Context.MODE_PRIVATE)
    private val installationId = preferences.getString("installation_id", null) ?: UUID.randomUUID().toString().also {
        check(preferences.edit().putString("installation_id", it).commit())
    }
    private val owner = runtime.pushRegistration?.let { PushDeviceBindingOwner(it, AndroidPushDelivery.store(context, storageScope), installationId, "android") }
    private val mutable = MutableStateFlow(DeviceNotificationState())
    override val state = mutable.asStateFlow()
    override val inboxChanges = AndroidPushDelivery.inboxChanges.asSharedFlow()
    private var identity = TravelerIdentityView()
    private var registration: Job? = null
    private var pausedForLogout = false
    var requestPermission: (() -> Unit)? = null

    init {
        AndroidPushDelivery.createChannel(context)
        scope.launch { runtime.identity.view.collect { value ->
            if (configured && (value.generation != identity.generation || !value.signedIn)) {
                synchronized(AndroidPushDelivery.lock) { AndroidPushDelivery.suppressed = true; owner?.invalidate(); AndroidPushDelivery.cancel(context) }
                pausedForLogout = false
            }
            val changed = value.signedIn != identity.signedIn || value.generation != identity.generation
            identity = value
            if (changed) refresh()
        } }
        if (configured) scope.launch { AndroidPushDelivery.tokenRevision.drop(1).collect { refresh() } }
    }
    private fun status(): DeviceNotificationStatus = when {
        !configured || owner == null -> DeviceNotificationStatus.UNAVAILABLE
        !AndroidPushDelivery.permitted(context) -> if (preferences.getBoolean("permission_asked", false)) DeviceNotificationStatus.DENIED else DeviceNotificationStatus.PERMISSION_REQUIRED
        else -> DeviceNotificationStatus.REGISTERING
    }
    override fun activate() {
        if (!configured || owner == null) return
        if (Build.VERSION.SDK_INT >= 33 && !AndroidPushDelivery.permitted(context) && !preferences.getBoolean("permission_asked", false)) {
            if (requestPermission != null) {
                preferences.edit().putBoolean("permission_asked", true).apply()
                requestPermission?.invoke()
            }
        } else if (!AndroidPushDelivery.permitted(context)) openSettings() else refresh()
    }
    override fun openSettings() {
        val intent = if (Build.VERSION.SDK_INT >= 26) Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}"))
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    override fun refresh() {
        val current = status()
        mutable.value = DeviceNotificationState(current, owner?.bindingId.takeIf { current == DeviceNotificationStatus.REGISTERING && identity.signedIn })
        if (current != DeviceNotificationStatus.REGISTERING || !identity.signedIn || pausedForLogout) {
            registration?.cancel()
            if (configured && current != DeviceNotificationStatus.REGISTERING) scope.launch { owner?.disable() }
            return
        }
        val generation = identity.generation
        val previous = registration
        previous?.cancel()
        registration = scope.launch {
            previous?.join()
            try {
                val messaging = FirebaseMessaging.getInstance()
                messaging.isAutoInitEnabled = true
                @Suppress("DEPRECATION") // Existing backend contract expects a token, not the newer FID direct-send identifier.
                val token = suspendCancellableCoroutine<String> { continuation ->
                    messaging.token.addOnCompleteListener { task ->
                        if (continuation.isActive) {
                            if (task.isSuccessful) continuation.resume(task.result)
                            else continuation.resumeWithException(task.exception ?: IllegalStateException("Push registration unavailable"))
                        }
                    }
                }
                val result = owner?.bind(generation, token) { identity.signedIn && identity.generation == generation &&
                    !pausedForLogout && AndroidPushDelivery.permitted(context) }
                if (identity.signedIn && identity.generation == generation && !pausedForLogout) {
                    if (result is CatalogResult.Ready) synchronized(AndroidPushDelivery.lock) { AndroidPushDelivery.suppressed = false }
                    mutable.value = DeviceNotificationState(if (result is CatalogResult.Ready) DeviceNotificationStatus.ENABLED else DeviceNotificationStatus.REGISTRATION_FAILED,
                        (result as? CatalogResult.Ready)?.value?.id)
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { if (identity.generation == generation && !pausedForLogout) mutable.value = DeviceNotificationState(DeviceNotificationStatus.REGISTRATION_FAILED) }
        }
    }
    /** Background work never opens permission UI and shares the foreground registration owner. */
    suspend fun synchronize(): DeviceNotificationStatus = withContext(Dispatchers.Main.immediate) {
        refresh()
        registration?.join()
        mutable.value.status
    }
    suspend fun prepareLogout() = withContext(Dispatchers.Main.immediate) {
        if (!configured) return@withContext
        pausedForLogout = true
        val previous = synchronized(AndroidPushDelivery.lock) { AndroidPushDelivery.suppressed = true; owner?.invalidate().also { AndroidPushDelivery.cancel(context) } }
        registration?.cancel()
        mutable.value = DeviceNotificationState(status())
        if (configured) FirebaseMessaging.getInstance().isAutoInitEnabled = false
        if (previous != null) runtime.pushRegistration?.disablePushDevice(previous)
    }
}

class AndroidNotificationPermission(activity: ComponentActivity, private val notifications: AndroidDeviceNotifications) {
    private val action: () -> Unit
    init {
        val launcher = activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { notifications.refresh() }
        action = { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        notifications.requestPermission = action
    }
    fun close() { if (notifications.requestPermission === action) notifications.requestPermission = null }
}
