package com.truesight.truesight

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CleanerSettingsStoreTest {
    @Test fun freshInstallEnablesOnlineResolutionAndPersistsTheDefault() = withIsolatedSettings { context, prefs ->
        assertTrue(CleanerSettingsStore(context).loadPolicy().remoteResolutionEnabled)
        assertTrue(prefs.getBoolean("remote_resolution_enabled", false))
        assertTrue(CleanerSettingsStore(context).loadPolicy().remoteResolutionEnabled)
    }

    @Test fun existingSettingsWithoutOnlineChoiceKeepTheOfflineDefault() = withIsolatedSettings { context, prefs ->
        prefs.edit().putBoolean("google_share_redirect_enabled", true).commit()
        assertFalse(CleanerSettingsStore(context).loadPolicy().remoteResolutionEnabled)
        assertTrue(prefs.contains("remote_resolution_enabled"))
        prefs.edit().remove("google_share_redirect_enabled").commit()
        assertFalse(CleanerSettingsStore(context).loadPolicy().remoteResolutionEnabled)
    }

    @Test fun explicitOnlineChoicesArePreserved() = withIsolatedSettings { context, prefs ->
        for (enabled in listOf(false, true)) {
            prefs.edit().putBoolean("remote_resolution_enabled", enabled).commit()
            assertEquals(enabled, CleanerSettingsStore(context).loadPolicy().remoteResolutionEnabled)
        }
    }

    private fun withIsolatedSettings(test: (Context, SharedPreferences) -> Unit) {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = target.getSharedPreferences("redirect_defaults_test", Context.MODE_PRIVATE)
        val context = object : ContextWrapper(target) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = prefs
        }
        prefs.edit().clear().commit()
        try {
            test(context, prefs)
        } finally {
            prefs.edit().clear().commit()
        }
    }

    @Test fun separateStoreInstancesObserveTheSameVersionAndPrivacyChoice() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val main = CleanerSettingsStore(context)
        val overlay = CleanerSettingsStore(context)
        val original = main.loadPolicy()
        try {
            val version = overlay.currentVersion()
            main.savePolicy(original.copy(remoteResolutionEnabled = false))
            assertTrue(overlay.currentVersion() > version)
            assertEquals(main.currentVersion(), overlay.currentVersion())
            assertFalse(overlay.loadPolicy().remoteResolutionEnabled)
            main.savePolicy(original.copy(remoteResolutionEnabled = true))
            assertTrue(overlay.loadPolicy().remoteResolutionEnabled)
        } finally {
            main.savePolicy(original)
        }
    }
}
