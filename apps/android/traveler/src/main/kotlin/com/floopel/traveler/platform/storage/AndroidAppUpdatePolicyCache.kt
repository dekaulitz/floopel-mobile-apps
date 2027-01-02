package com.floopel.traveler.platform.storage

import android.content.Context
import com.floopel.feature.traveler.domain.repository.AppUpdatePolicyCache

/** Only public version-policy JSON. Credentials and mutation journals use separate encrypted stores. */
class AndroidAppUpdatePolicyCache(context: Context, scope: String) : AppUpdatePolicyCache {
    private val preferences = context.getSharedPreferences("app_update_$scope", Context.MODE_PRIVATE)
    override fun read(): String? = preferences.getString("snapshot", null)?.takeIf { it.length <= 16_384 }
    override fun write(snapshot: String) {
        require(snapshot.length <= 16_384)
        check(preferences.edit().putString("snapshot", snapshot).commit())
    }
}
