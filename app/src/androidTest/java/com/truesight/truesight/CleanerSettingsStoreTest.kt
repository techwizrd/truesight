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
    @Test fun onlineLimitsRoundTripAcrossOfflineRestart() = withIsolatedSettings { context, prefs ->
        val store = CleanerSettingsStore(context)
        val defaults = store.loadPolicy()
        assertEquals(4, defaults.resolutionTimeoutSeconds)
        assertEquals(10, defaults.cacheMinutes)
        for (minutes in listOf(0, 1, 60)) {
            val custom = defaults.copy(resolutionTimeoutSeconds = 30, cacheMinutes = minutes)
            store.savePolicy(custom.copy(remoteResolutionEnabled = false))
            val restart = CleanerSettingsStore(context)
            restart.savePolicy(restart.loadPolicy().copy(remoteResolutionEnabled = true))
            assertEquals(custom, store.loadPolicy())
        }
        prefs.edit().putInt("resolution_timeout_seconds", 0).putInt("cache_minutes", 61).commit()
        assertEquals(1, store.loadPolicy().resolutionTimeoutSeconds)
        assertEquals(60, store.loadPolicy().cacheMinutes)
    }

    @Test fun redirectLimitsPersistIndependentlyAndStayInRange() = withIsolatedSettings { context, prefs ->
        val store = CleanerSettingsStore(context)
        val defaults = store.loadPolicy()
        assertEquals(5, defaults.networkRedirectDepth)
        assertEquals(5, defaults.embeddedRedirectDepth)
        val custom = defaults.copy(embeddedRedirectDepth = 255, networkRedirectDepth = 19)
        store.savePolicy(custom.copy(remoteResolutionEnabled = false))
        val restart = CleanerSettingsStore(context)
        restart.savePolicy(restart.loadPolicy().copy(remoteResolutionEnabled = true))
        assertEquals(custom, restart.loadPolicy())
        prefs.edit().putInt("embedded_redirect_depth", 0).putInt("network_redirect_depth", 256).commit()
        assertEquals(1, restart.loadPolicy().embeddedRedirectDepth)
        assertEquals(255, restart.loadPolicy().networkRedirectDepth)
    }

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

    @Test fun legacyRedirectChoicesMigrateAndSurviveOfflineRestart() = withIsolatedSettings { context, prefs ->
        prefs.edit().putBoolean("remote_resolution_enabled", true).putBoolean("reddit_redirect_enabled", false)
            .putBoolean("google_share_redirect_enabled", false).putBoolean("amazon_redirect_enabled", false).commit()
        val store = CleanerSettingsStore(context)
        val migrated = store.loadPolicy()
        assertFalse(migrated.redditPagesEnabled || migrated.redditUnwrapEnabled || migrated.googleShareUnwrapEnabled || migrated.amazonUnwrapEnabled)
        val chosen = migrated.copy(
            homepageChecksEnabled = false,
            hackerNewsPagesEnabled = false,
            lobstersPagesEnabled = false,
            blueskyPagesEnabled = false,
            googleSearchUnwrapEnabled = false,
            facebookUnwrapEnabled = false,
            redditPagesEnabled = true,
            googleShareUnwrapEnabled = true
        )
        store.savePolicy(chosen.copy(remoteResolutionEnabled = false))
        val restarted = CleanerSettingsStore(context)
        val offline = restarted.loadPolicy()
        assertFalse(offline.canFollowRedirects || offline.canCheckHomepages || offline.canFindPages)
        restarted.savePolicy(offline.copy(remoteResolutionEnabled = true))
        assertEquals(chosen, store.loadPolicy())
    }

    @Test fun tripleWhaleDefaultsOnAndPersistsIndependently() = withIsolatedSettings { context, _ ->
        val store = CleanerSettingsStore(context)
        val policy = store.loadPolicy()
        assertTrue(policy.adTracking.tripleWhaleEnabled)
        store.savePolicy(policy.copy(adTracking = policy.adTracking.copy(tripleWhaleEnabled = false)))
        val saved = CleanerSettingsStore(context).loadPolicy().adTracking
        assertFalse(saved.tripleWhaleEnabled)
        assertTrue(saved.twitterEnabled)
    }

    @Test fun attributionSwitchesRoundTripIndependently() = withIsolatedSettings { context, _ ->
        val store = CleanerSettingsStore(context)
        val policy = store.loadPolicy()
        val defaults = policy.adTracking
        assertTrue(defaults.klaviyoEnabled && defaults.wickedReportsEnabled && defaults.hubSpotEnabled)
        assertTrue(defaults.northbeamEnabled && defaults.hyrosEnabled && defaults.rockerboxEnabled)
        for (choice in listOf(
            defaults.copy(klaviyoEnabled = false),
            defaults.copy(wickedReportsEnabled = false),
            defaults.copy(hubSpotEnabled = false),
            defaults.copy(northbeamEnabled = false),
            defaults.copy(hyrosEnabled = false),
            defaults.copy(rockerboxEnabled = false)
        )) {
            store.savePolicy(policy.copy(adTracking = choice))
            assertEquals(choice, CleanerSettingsStore(context).loadPolicy().adTracking)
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
