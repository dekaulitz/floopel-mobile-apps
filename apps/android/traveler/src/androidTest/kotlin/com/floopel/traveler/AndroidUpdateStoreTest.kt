package com.floopel.traveler

import android.content.ContextWrapper
import android.content.Intent
import android.content.ActivityNotFoundException
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.traveler.platform.update.AndroidUpdateStore
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Intercepts intents locally: no store/browser is opened and no update is installed. */
@RunWith(AndroidJUnit4::class)
class AndroidUpdateStoreTest {
    private class Host : ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
        val intents = mutableListOf<Intent>()
        var missingPlay = false
        var missingBrowser = false
        override fun startActivity(intent: Intent) {
            intents += intent
            if (intent.`package` == "com.android.vending" && missingPlay || intent.data?.scheme == "https" && missingBrowser)
                throw ActivityNotFoundException("Synthetic test handler unavailable")
        }
    }
    @Test fun correctPackageUsesPlayThenTheSameHttpsListingWhenPlayIsUnavailable() {
        val host = Host(); host.missingPlay = true
        val url = "https://play.google.com/store/apps/details?id=${host.packageName}"
        assertTrue(AndroidUpdateStore.open(host, url)); assertEquals(2, host.intents.size)
        assertEquals("com.android.vending", host.intents[0].`package`)
        assertEquals(url, host.intents[1].dataString)
    }
    @Test fun wrongEnvironmentPackageDuplicateIdAndUnsafeTargetsNeverOpenAHandler() {
        val host = Host()
        for (url in listOf("https://play.google.com/store/apps/details?id=other.package",
            "https://play.google.com/store/apps/details?id=${host.packageName}&id=other.package",
            "http://play.google.com/store/apps/details?id=${host.packageName}",
            "https://attacker.invalid/store/apps/details?id=${host.packageName}")) assertFalse(AndroidUpdateStore.open(host, url))
        assertTrue(host.intents.isEmpty())
    }
    @Test fun noNativeOrWebHandlerReturnsFailureForTheFigmaRecoveryState() {
        val host = Host(); host.missingPlay = true; host.missingBrowser = true
        assertFalse(AndroidUpdateStore.open(host, "https://play.google.com/store/apps/details?id=${host.packageName}"))
        assertEquals(2, host.intents.size)
    }
}
