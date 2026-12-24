package com.floopel.traveler.platform.notification

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.floopel.feature.traveler.domain.repository.TripRecoveryStore
import com.floopel.traveler.*
import com.floopel.traveler.platform.storage.AndroidTripRecoveryStore
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import java.security.MessageDigest

/** Process-independent binding gate; token values and notification copy are never logged. */
internal object AndroidPushDelivery {
    val lock = Any()
    @Volatile var suppressed = false
    val tokenRevision = MutableStateFlow(0L)
    val inboxChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    const val Channel = "traveler_updates"
    const val OpenAction = "com.floopel.traveler.OPEN_NOTIFICATION"
    const val InboxExtra = "notification_id"
    const val BindingExtra = "device_id"
    private val uuid = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
    fun validId(value: String) = uuid.matches(value)
    fun store(context: Context, scope: String? = null): TripRecoveryStore {
        val identity = scope ?: MessageDigest.getInstance("SHA-256").digest(BuildConfig.API_ORIGIN.toByteArray())
            .take(8).joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
        val encrypted = AndroidTripRecoveryStore(context.applicationContext, "push_binding_$identity")
        return object : TripRecoveryStore {
            override fun read() = synchronized(lock) { encrypted.read() }
            override fun write(record: String) = synchronized(lock) { encrypted.write(record) }
            override fun clear() = synchronized(lock) { encrypted.clear() }
        }
    }
    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= 26) context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(Channel, context.getString(R.string.push_channel), NotificationManager.IMPORTANCE_DEFAULT))
    }
    fun permitted(context: Context): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        return Build.VERSION.SDK_INT < 26 || context.getSystemService(NotificationManager::class.java)
            .getNotificationChannel(Channel)?.importance != NotificationManager.IMPORTANCE_NONE
    }
    fun cancel(context: Context) = NotificationManagerCompat.from(context).cancelAll()

    @Suppress("MissingPermission") // OS permission and active binding are checked in the same guarded delivery path.
    fun deliver(context: Context, data: Map<String, String>) = synchronized(lock) {
        val id = data[InboxExtra].orEmpty()
        val binding = data[BindingExtra].orEmpty()
        if (suppressed || !BuildConfig.FIREBASE_CONFIGURED || !validId(id) || !validId(binding) || store(context).read() != binding) return@synchronized
        inboxChanges.tryEmit(Unit)
        if (!permitted(context)) return@synchronized
        createChannel(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            action = OpenAction
            this.data = android.net.Uri.parse("floopel-inbox:$id")
            putExtra(InboxExtra, id); putExtra(BindingExtra, binding)
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val tap = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, Channel)
            .setSmallIcon(R.drawable.floopel_launcher_mark)
            .setColor(context.getColor(R.color.floopel_startup_background))
            .setContentTitle(data["title"]?.take(200) ?: context.getString(R.string.app_name))
            .setContentText(data["body"]?.take(500).orEmpty())
            .setContentIntent(tap).setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setCategory(NotificationCompat.CATEGORY_SOCIAL).build()
        try { NotificationManagerCompat.from(context).notify(id, 0, notification) }
        catch (_: SecurityException) { /* Permission can be revoked between the check and notify. Inbox remains readable. */ }
    }
}

class TravelerMessagingService : FirebaseMessagingService() {
    @Suppress("OVERRIDE_DEPRECATION") // Backend uses token-based FCM HTTP v1; FID direct send is a separate server migration.
    override fun onNewToken(token: String) {
        AndroidPushDelivery.tokenRevision.value++
        PushTokenSyncWorker.enqueue(this)
    }
    override fun onMessageReceived(message: RemoteMessage) { AndroidPushDelivery.deliver(this, message.data) }
    override fun onDeletedMessages() {
        if (!AndroidPushDelivery.suppressed && AndroidPushDelivery.store(this).read() != null) AndroidPushDelivery.inboxChanges.tryEmit(Unit)
    }
}
