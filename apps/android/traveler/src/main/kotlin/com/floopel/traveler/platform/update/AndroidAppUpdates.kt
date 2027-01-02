package com.floopel.traveler.platform.update

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.floopel.traveler.R
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability

/** Figma's Google Play action, bound to this binary's package with a same-link HTTPS fallback. */
object AndroidUpdateStore {
    fun open(context: Context, raw: String): Boolean {
        val target = runCatching { Uri.parse(raw) }.getOrNull() ?: return false
        if (target.scheme != "https" || target.host != "play.google.com" || target.userInfo != null ||
            target.fragment != null || target.port !in setOf(-1, 443) || target.path != "/store/apps/details" ||
            target.getQueryParameters("id") != listOf(context.packageName)) return false
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${Uri.encode(context.packageName)}"))
            .setPackage("com.android.vending")
        if (runCatching { context.startActivity(market); true }.getOrDefault(false)) return true
        return runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, target)); true }.getOrDefault(false)
    }
}

/** Google Play offers a flexible update; decline, cancellation and provider failure never block the app. */
class AndroidOptionalUpdates(private val activity: ComponentActivity, initialOfferedVersion: Int = 0) {
    private val manager = AppUpdateManagerFactory.create(activity.applicationContext)
    var offeredVersion = initialOfferedVersion
        private set
    private var prompt: AlertDialog? = null
    private val launcher = activity.registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { /* Optional. No login/navigation transition. */ }
    private val listener = InstallStateUpdatedListener { if (it.installStatus() == InstallStatus.DOWNLOADED) ready() }
    init { manager.registerListener(listener) }
    fun resume() {
        manager.appUpdateInfo.addOnSuccessListener(activity) { info ->
            if (info.installStatus() == InstallStatus.DOWNLOADED) ready()
            else if (info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE &&
                info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) && info.availableVersionCode() != offeredVersion) {
                offeredVersion = info.availableVersionCode()
                runCatching { manager.startUpdateFlowForResult(info, launcher, AppUpdateOptions.newBuilder(AppUpdateType.FLEXIBLE).build()) }
            }
        } // App-not-owned and unavailable Play services are expected on sideloaded development builds.
    }
    private fun ready() {
        if (activity.isFinishing || activity.isDestroyed || prompt?.isShowing == true ||
            !activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return
        prompt = AlertDialog.Builder(activity).setTitle(R.string.update_downloaded)
            .setMessage(R.string.update_restart_body)
            .setPositiveButton(R.string.update_restart) { _, _ ->
                manager.completeUpdate().addOnFailureListener {
                    Toast.makeText(activity, R.string.update_install_failed, Toast.LENGTH_LONG).show()
                }
            }.setNegativeButton(R.string.update_later) { _, _ -> }.create().also { it.show() }
    }
    fun close() { manager.unregisterListener(listener); prompt?.dismiss(); prompt = null }
}
