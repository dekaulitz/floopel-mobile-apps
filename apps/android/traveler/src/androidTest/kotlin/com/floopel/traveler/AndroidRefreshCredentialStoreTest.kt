package com.floopel.traveler

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.traveler.platform.storage.AndroidRefreshCredentialStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AndroidRefreshCredentialStoreTest {
    @Test fun keyInvalidationPreventsReadingRemainingCiphertextAfterAStoreReopen() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val scope = "logout-fixture-${UUID.randomUUID()}"
        val preferences = context.getSharedPreferences("native_session_$scope", Context.MODE_PRIVATE)
        val store = AndroidRefreshCredentialStore(context, scope)
        val unavailablePreferences = object : ContextWrapper(context) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
                val delegate = super.getSharedPreferences(name, mode)
                return object : SharedPreferences by delegate {
                    override fun edit(): SharedPreferences.Editor {
                        val editor = delegate.edit()
                        return object : SharedPreferences.Editor by editor {
                            override fun remove(key: String): SharedPreferences.Editor = apply { editor.remove(key) }
                            override fun commit() = false
                        }
                    }
                }
            }
        }
        try {
            store.write("fixture-refresh")
            assertEquals("fixture-refresh", store.read())
            AndroidRefreshCredentialStore(unavailablePreferences, scope).clear()
            assertTrue(preferences.contains("refresh"))
            val reopened = AndroidRefreshCredentialStore(context, scope)
            assertNull(reopened.read())
            reopened.write("fixture-replacement")
            assertEquals("fixture-replacement", reopened.read())
        } finally {
            AndroidRefreshCredentialStore(unavailablePreferences, scope).clear()
            store.clear()
        }
    }
}
