package com.floopel.traveler.platform

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.PowerManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/** Native Remove Animations / animator scale and battery-saver preference; no Activity retained. */
@Composable
fun androidReduceMotion(): Boolean {
    val context = LocalContext.current.applicationContext
    fun reduced() = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) <= 0f ||
        context.getSystemService(PowerManager::class.java).isPowerSaveMode
    var value by remember(context) { mutableStateOf(reduced()) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) { override fun onChange(selfChange: Boolean) { value = reduced() } }
        context.contentResolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        val power = object : BroadcastReceiver() { override fun onReceive(context: Context?, intent: Intent?) { value = reduced() } }
        ContextCompat.registerReceiver(context, power, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.contentResolver.unregisterContentObserver(observer); context.unregisterReceiver(power) }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { value = reduced() }
    return value
}
