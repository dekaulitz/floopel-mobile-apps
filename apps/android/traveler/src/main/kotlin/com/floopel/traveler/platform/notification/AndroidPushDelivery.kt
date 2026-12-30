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
import com.floopel.traveler.platform.storage.TravelerLanguage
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
    fun validId(value: String) = uuid.matches(value) && value != "00000000-0000-0000-0000-000000000000"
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

    /** Only the recipient's active binding and the inbox ID cross the tap boundary. */
    fun inboxIntent(context: Context, data: Map<String, String>, activeBinding: String?): Intent? {
        val id = data[InboxExtra].orEmpty()
        val binding = data[BindingExtra].orEmpty()
        if (!validId(id) || !validId(binding) || activeBinding != binding) return null
        return Intent(context, MainActivity::class.java).apply {
            action = OpenAction
            this.data = android.net.Uri.parse("floopel-inbox:$id")
            putExtra(InboxExtra, id)
            putExtra(BindingExtra, binding)
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
    }

    @Suppress("MissingPermission") // OS permission and active binding are checked in the same guarded delivery path.
    fun deliver(context: Context, data: Map<String, String>) = synchronized(lock) {
        if (suppressed || !BuildConfig.FIREBASE_CONFIGURED) return@synchronized
        val intent = inboxIntent(context, data, store(context).read()) ?: return@synchronized
        inboxChanges.tryEmit(Unit)
        if (!permitted(context)) return@synchronized
        createChannel(context)
        val notification = buildNotification(context, data, intent)
        try { NotificationManagerCompat.from(context).notify(data.getValue(InboxExtra), 0, notification) }
        catch (_: SecurityException) { /* Permission can be revoked between the check and notify. Inbox remains readable. */ }
    }

    fun buildNotification(context: Context, data: Map<String, String>, intent: Intent): Notification {
        // A device can change its app language after registration. Never mix the two translations.
        val locale = data["locale"]
        val alternateTitle = data["alternate_title"]
        val alternateBody = data["alternate_body"]
        val useAlternate = (locale == "id" || locale == "en") && locale != TravelerLanguage.current(context) &&
            !alternateTitle.isNullOrBlank() && !alternateBody.isNullOrBlank()
        val title = if (useAlternate) alternateTitle else data["title"]
        val body = if (useAlternate) alternateBody else data["body"]
        val tap = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val publicSummary = NotificationCompat.Builder(context, Channel)
            .setSmallIcon(R.drawable.floopel_launcher_mark)
            .setContentTitle(context.getString(R.string.app_name))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
        return NotificationCompat.Builder(context, Channel)
            .setSmallIcon(R.drawable.floopel_launcher_mark)
            .setColor(context.getColor(R.color.floopel_startup_background))
            .setContentTitle(title?.take(200) ?: context.getString(R.string.app_name))
            .setContentText(body?.take(500).orEmpty())
            .setContentIntent(tap).setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicSummary).setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SOCIAL).build()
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
