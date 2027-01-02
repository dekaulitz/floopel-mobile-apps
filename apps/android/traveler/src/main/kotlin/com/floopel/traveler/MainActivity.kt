package com.floopel.traveler

import android.os.Bundle
import com.floopel.traveler.platform.update.AndroidOptionalUpdates
import com.floopel.traveler.platform.update.AndroidUpdateStore
import com.floopel.traveler.platform.notification.AndroidNotificationPermission
import com.floopel.traveler.platform.notification.AndroidPushDelivery
import com.floopel.feature.traveler.domain.repository.TravelerPushTap
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import com.floopel.feature.traveler.links.TravelerIncomingLink
import com.floopel.feature.traveler.links.TravelerPublicLinks
import androidx.lifecycle.ViewModelProvider
import android.content.Intent
import com.floopel.traveler.platform.location.AndroidQuestLocation
import com.floopel.traveler.platform.auth.AndroidGoogleSignIn
import com.floopel.traveler.platform.media.AndroidTravelerPhotoPicker
import com.floopel.traveler.platform.media.AndroidProfilePhotoCropper
import com.floopel.traveler.platform.media.AndroidTripBannerCropper
import com.floopel.traveler.platform.media.PhotoWindowStyle
import com.floopel.feature.traveler.TravelerApp
import com.floopel.traveler.platform.storage.TravelerLanguage
import com.floopel.traveler.platform.maps.AndroidTravelerMap
import com.floopel.traveler.platform.maps.AndroidMapLocation

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(TravelerLanguage.wrap(newBase)) }
    private lateinit var owner: TravelerRuntimeOwner
    private lateinit var location: AndroidQuestLocation
    private lateinit var optionalUpdates: AndroidOptionalUpdates
    private lateinit var notificationPermission: AndroidNotificationPermission
    private var incomingPushTap by mutableStateOf<TravelerPushTap?>(null)
    private var brandedStartup = true
    private var linkRequestVersion = 0L
    private var incomingPublicLink by mutableStateOf<TravelerIncomingLink?>(null)
    override fun onCreate(savedInstanceState: Bundle?) {
        // Android 15 can preserve a DecorView with a stale content-insets listener. Set this
        // before decor initialization; after edge-to-edge enforcement the platform call is a no-op.
        if (android.os.Build.VERSION.SDK_INT >= 35) WindowCompat.setDecorFitsSystemWindows(window, false)
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        receivePublicLink(intent)
        receivePushTap(intent)
        updateSystemBars(branded = true)
        // Bound the native window if storage or session recovery stalls. Compose
        // keeps the app locked and can then show progress or a retry action.
        val splashDeadline = android.os.SystemClock.uptimeMillis() + 5_000L
        splash.setKeepOnScreenCondition { brandedStartup && android.os.SystemClock.uptimeMillis() < splashDeadline }
        val runtimeScope = if (BuildConfig.DEBUG) intent.getStringExtra(EXTRA_RUNTIME_SCOPE)
            ?.takeIf { Regex("qa-[a-z0-9-]{8,64}").matches(it) } else null
        val startupDelay = if (runtimeScope != null) intent.getLongExtra(EXTRA_STARTUP_DELAY_MILLIS, 0).coerceIn(0, 2_000) else 0
        owner = if (runtimeScope == null) (application as TravelerApplication).travelerRuntimeOwner()
            else ViewModelProvider(this, TravelerRuntimeOwner.Factory(applicationContext, runtimeScope, startupDelay))[TravelerRuntimeOwner::class.java]
        optionalUpdates = AndroidOptionalUpdates(this, savedInstanceState?.getInt("optional-update-offered") ?: 0)
        notificationPermission = AndroidNotificationPermission(this, owner.deviceNotifications)
        location = AndroidQuestLocation(this)
        owner.location.delegate = location
        val photoPicker = AndroidTravelerPhotoPicker(this)
        val mapLocation = AndroidMapLocation(this)
        setContent {
            TravelerApp(owner.runtime, copyPrivateLink = ::copyPrivateLink, share = { text ->
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text)
                }, null))
            }, googleSignIn = if (BuildConfig.GOOGLE_SERVER_CLIENT_ID.isNotBlank()) ({ nonce ->
                AndroidGoogleSignIn(this, BuildConfig.GOOGLE_SERVER_CLIENT_ID).token(nonce)
            }) else null, photoPicker = photoPicker::select, startupSurface = { waiting ->
                    // The launch window can only be dismissed once, including on a recoverable error.
                    if (!waiting && brandedStartup) updateSystemBars(branded = false)
                },
                profilePhotoPicker = photoPicker::selectProfile, profilePhotoCropper = AndroidProfilePhotoCropper,
                bannerCropper = AndroidTripBannerCropper,
                publicWebOrigin = BuildConfig.PUBLIC_WEB_ORIGIN,
                incomingLink = incomingPublicLink,
                openUpdate = { url -> AndroidUpdateStore.open(this, url) },
                deviceNotifications = owner.deviceNotifications,
                pushTap = incomingPushTap,
                onPushConsumed = { requestId ->
                    if (incomingPushTap?.requestId == requestId) {
                        incomingPushTap = null
                        this.intent.removeExtra(AndroidPushDelivery.InboxExtra)
                        this.intent.removeExtra(AndroidPushDelivery.BindingExtra)
                        if (this.intent.action == AndroidPushDelivery.OpenAction) this.intent.action = null
                    }
                },
                onLinkConsumed = { requestId ->
                    if (incomingPublicLink?.requestId == requestId) {
                        incomingPublicLink = null
                        this.intent.data = null
                    }
                },
                reduceMotion = com.floopel.traveler.platform.androidReduceMotion(),
                photoWindowStyle = { dark -> PhotoWindowStyle(dark) },
                mapRenderer = if (BuildConfig.MAPS_CONFIGURED) ({ request, modifier, events -> AndroidTravelerMap(request, modifier, events) }) else null,
                mapLocation = mapLocation::current,
                automaticMapLocation = mapLocation::currentIfGranted,
                mapLocationStatus = mapLocation::status,
                language = TravelerLanguage.current(this), selectLanguage = { TravelerLanguage.select(this, it) },
                backHandler = { enabled, back -> BackHandler(enabled, back) })
        }
    }
    override fun onResume() {
        super.onResume()
        if (::owner.isInitialized) owner.deviceNotifications.refresh()
        if (::optionalUpdates.isInitialized) optionalUpdates.resume()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        if (::optionalUpdates.isInitialized) outState.putInt("optional-update-offered", optionalUpdates.offeredVersion)
        super.onSaveInstanceState(outState)
    }
    override fun onDestroy() {
        if (::optionalUpdates.isInitialized) optionalUpdates.close()
        if (::notificationPermission.isInitialized) notificationPermission.close()
        if (::owner.isInitialized && owner.location.delegate === location) owner.location.delegate = null
        super.onDestroy()
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (receivePushTap(intent) || receivePublicLink(intent)) setIntent(intent)
    }
    private fun receivePushTap(intent: Intent): Boolean {
        if (intent.action != AndroidPushDelivery.OpenAction) return false
        val id = intent.getStringExtra(AndroidPushDelivery.InboxExtra).orEmpty()
        val binding = intent.getStringExtra(AndroidPushDelivery.BindingExtra).orEmpty()
        if (!AndroidPushDelivery.validId(id) || !AndroidPushDelivery.validId(binding) ||
            AndroidPushDelivery.store(this).read() != binding) return false
        incomingPushTap = TravelerPushTap(++linkRequestVersion, id, binding)
        return true
    }
    private fun receivePublicLink(intent: Intent): Boolean {
        if (intent.action != Intent.ACTION_VIEW) return false
        val link = TravelerPublicLinks(BuildConfig.PUBLIC_WEB_ORIGIN).parse(intent.dataString.orEmpty()) ?: return false
        incomingPublicLink = TravelerIncomingLink(++linkRequestVersion, link)
        return true
    }
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Restore icon contrast after native windows (including the launch window) return focus.
        if (hasFocus) updateSystemBars(brandedStartup)
    }
    @Suppress("DEPRECATION") // API 24/25 cannot display dark navigation icons.
    private fun updateSystemBars(branded: Boolean) {
        brandedStartup = branded
        val dark = branded || (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        // Initializes the decor before setting flags and prevents native color views from
        // consuming the content insets after recreation. It does not add protection layouts.
        WindowCompat.enableEdgeToEdge(window)
        if (android.os.Build.VERSION.SDK_INT < 26) window.navigationBarColor =
            if (branded) getColor(R.color.floopel_startup_background) else android.graphics.Color.BLACK
        WindowCompat.getInsetsController(window, window.decorView).run {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    companion object {
        const val EXTRA_RUNTIME_SCOPE = "com.floopel.traveler.DEBUG_RUNTIME_SCOPE"
        const val EXTRA_STARTUP_DELAY_MILLIS = "com.floopel.traveler.DEBUG_STARTUP_DELAY_MILLIS"
    }
}
