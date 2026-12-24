package com.floopel.traveler

import android.app.Application
import com.floopel.traveler.platform.storage.TravelerLanguage
import java.util.Locale
import com.google.firebase.FirebaseApp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.ViewModelProvider

class TravelerApplication : Application(), ViewModelStoreOwner {
    // One native session for foreground UI and background push-token work. QA scopes remain Activity-owned.
    override val viewModelStore = ViewModelStore()
    fun travelerRuntimeOwner(): TravelerRuntimeOwner = ViewModelProvider(this,
        TravelerRuntimeOwner.Factory(applicationContext))[TravelerRuntimeOwner::class.java]
    override fun onCreate() {
        super.onCreate()
        // The selected variant's validated client resources are the only default app source.
        if (BuildConfig.FIREBASE_CONFIGURED) checkNotNull(FirebaseApp.initializeApp(this))
        val language = TravelerLanguage.current(this)
        Locale.setDefault(Locale.forLanguageTag(language))
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val manager = getSystemService(android.app.LocaleManager::class.java)
            if (manager.applicationLocales.isEmpty) manager.applicationLocales = android.os.LocaleList.forLanguageTags(language)
        }
    }
}
