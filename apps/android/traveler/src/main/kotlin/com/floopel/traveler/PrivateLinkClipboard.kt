package com.floopel.traveler

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle

internal fun Context.copyPrivateLink(url: String): Boolean {
    val clipboard = getSystemService(ClipboardManager::class.java) ?: return false
    val clip = ClipData.newPlainText(null, url)
    // ClipDescription.EXTRA_IS_SENSITIVE is only declared from API 33.
    clip.description.extras = PersistableBundle().apply {
        putBoolean("android.content.extra.IS_SENSITIVE", true)
    }
    return try {
        clipboard.setPrimaryClip(clip)
        true
    } catch (_: SecurityException) {
        false
    }
}
