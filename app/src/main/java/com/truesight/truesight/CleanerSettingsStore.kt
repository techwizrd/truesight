package com.truesight.truesight

import android.content.Context
import androidx.core.content.edit
import com.truesight.truesight.shared.CleanerPolicyStore

class CleanerSettingsStore(context: Context) : CleanerPolicyStore, PolicyVersionProvider {
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    override fun currentVersion(): Long {
        return prefs.getLong(keyPolicyVersion, 0L)
    }

    private fun number(key: String, default: Int, range: IntRange) = prefs.getInt(key, default).coerceIn(range)

    override fun loadPolicy(): CleanerPolicy {
        synchronized(writeLock) {
            if (!prefs.contains(keyRemoteResolution)) {
                // Existing settings predate online resolution; retain their offline default.
                val freshInstall = prefs.all.isEmpty()
                prefs.edit { putBoolean(keyRemoteResolution, freshInstall) }
            }
        }
        return CleanerPolicy(
            embeddedRedirectDepth = number(keyEmbeddedDepth, CleanerPolicy.defaultRedirectDepth, CleanerPolicy.redirectDepthRange),
            networkRedirectDepth = number(keyNetworkDepth, CleanerPolicy.defaultRedirectDepth, CleanerPolicy.redirectDepthRange),
            resolutionTimeoutSeconds = number(keyTimeout, CleanerPolicy.defaultTimeoutSeconds, CleanerPolicy.timeoutRange),
            cacheMinutes = number(keyCache, CleanerPolicy.defaultCacheMinutes, CleanerPolicy.cacheRange),
            googleShareRedirectEnabled = prefs.getBoolean(keyGoogleShareRedirect, true),
            googleShareStripEnabled = prefs.getBoolean(keyGoogleShareStrip, true),
            redditRedirectEnabled = prefs.getBoolean(keyRedditRedirect, true),
            redditStripEnabled = prefs.getBoolean(keyRedditStrip, true),
            amazonRedirectEnabled = prefs.getBoolean(keyAmazonRedirect, true),
            amazonStripEnabled = prefs.getBoolean(keyAmazonStrip, true),
            amazonRemoveAffiliateTagEnabled = prefs.getBoolean(keyAmazonRemoveAffiliateTag, true),
            instagramRedirectEnabled = prefs.getBoolean(keyInstagramRedirect, true),
            instagramStripEnabled = prefs.getBoolean(keyInstagramStrip, true),
            ampCacheRedirectEnabled = prefs.getBoolean(keyAmpCacheRedirect, true),
            ampCacheStripEnabled = prefs.getBoolean(keyAmpCacheStrip, true),
            remoteResolutionEnabled = prefs.getBoolean(keyRemoteResolution, false),
            // Split legacy switches without re-enabling options the user disabled.
            followRedirectsEnabled = prefs.getBoolean("follow_redirects_enabled", true),
            homepageChecksEnabled = prefs.getBoolean("homepage_checks_enabled", true),
            findLinkedPagesEnabled = prefs.getBoolean("find_linked_pages_enabled", true),
            googleShareUnwrapEnabled = prefs.getBoolean("google_share_unwrap_enabled", prefs.getBoolean(keyGoogleShareRedirect, true)),
            redditUnwrapEnabled = prefs.getBoolean("reddit_unwrap_enabled", prefs.getBoolean(keyRedditRedirect, true)),
            amazonUnwrapEnabled = prefs.getBoolean("amazon_unwrap_enabled", prefs.getBoolean(keyAmazonRedirect, true)),
            googleSearchUnwrapEnabled = prefs.getBoolean("google_search_unwrap_enabled", true),
            facebookUnwrapEnabled = prefs.getBoolean("facebook_unwrap_enabled", true),
            redditPagesEnabled = prefs.getBoolean("reddit_pages_enabled", prefs.getBoolean(keyRedditRedirect, true)),
            hackerNewsPagesEnabled = prefs.getBoolean("hacker_news_pages_enabled", true),
            lobstersPagesEnabled = prefs.getBoolean("lobsters_pages_enabled", true),
            blueskyPagesEnabled = prefs.getBoolean("bluesky_pages_enabled", true),
            adTracking = AdTrackingPolicy(
                googleEnabled = prefs.getBoolean(keyGoogleAdsTrackingStrip, true),
                metaEnabled = prefs.getBoolean(keyMetaAdsTrackingStrip, true),
                microsoftEnabled = prefs.getBoolean(keyMicrosoftAdsTrackingStrip, true),
                tiktokEnabled = prefs.getBoolean(keyTiktokAdsTrackingStrip, true),
                twitterEnabled = prefs.getBoolean(keyTwitterAdsTrackingStrip, true),
                linkedInEnabled = prefs.getBoolean(keyLinkedInAdsTrackingStrip, true),
                pinterestEnabled = prefs.getBoolean(keyPinterestAdsTrackingStrip, true),
                snapchatEnabled = prefs.getBoolean(keySnapchatAdsTrackingStrip, true),
                tripleWhaleEnabled = prefs.getBoolean(keyTripleWhaleTrackingStrip, true),
                klaviyoEnabled = prefs.getBoolean(keyKlaviyoTrackingStrip, true),
                wickedReportsEnabled = prefs.getBoolean(keyWickedReportsTrackingStrip, true),
                hubSpotEnabled = prefs.getBoolean(keyHubSpotTrackingStrip, true),
                northbeamEnabled = prefs.getBoolean(keyNorthbeamTrackingStrip, true),
                hyrosEnabled = prefs.getBoolean(keyHyrosTrackingStrip, true),
                rockerboxEnabled = prefs.getBoolean(keyRockerboxTrackingStrip, true),
                googleAggressiveEnabled = prefs.getBoolean(keyAggressiveGoogleAdsStripping, false)
            ),
            utmTrackingStripEnabled = prefs.getBoolean(keyUtmTrackingStrip, true)
        )
    }

    override fun savePolicy(policy: CleanerPolicy) = synchronized(writeLock) {
        val nextVersion = currentVersion() + 1
        prefs.edit {
            putInt(keyTimeout, policy.resolutionTimeoutSeconds.coerceIn(CleanerPolicy.timeoutRange))
            putInt(keyCache, policy.cacheMinutes.coerceIn(CleanerPolicy.cacheRange))
            putInt(keyEmbeddedDepth, policy.embeddedRedirectDepth.coerceIn(CleanerPolicy.redirectDepthRange))
            putInt(keyNetworkDepth, policy.networkRedirectDepth.coerceIn(CleanerPolicy.redirectDepthRange))
            putBoolean(keyGoogleShareRedirect, policy.googleShareRedirectEnabled)
            putBoolean(keyGoogleShareStrip, policy.googleShareStripEnabled)
            putBoolean(keyRedditRedirect, policy.redditRedirectEnabled)
            putBoolean(keyRedditStrip, policy.redditStripEnabled)
            putBoolean(keyAmazonRedirect, policy.amazonRedirectEnabled)
            putBoolean(keyAmazonStrip, policy.amazonStripEnabled)
            putBoolean(keyAmazonRemoveAffiliateTag, policy.amazonRemoveAffiliateTagEnabled)
            putBoolean(keyInstagramRedirect, policy.instagramRedirectEnabled)
            putBoolean(keyInstagramStrip, policy.instagramStripEnabled)
            putBoolean(keyAmpCacheRedirect, policy.ampCacheRedirectEnabled)
            putBoolean(keyAmpCacheStrip, policy.ampCacheStripEnabled)
            putBoolean(keyRemoteResolution, policy.remoteResolutionEnabled)
            putBoolean("follow_redirects_enabled", policy.followRedirectsEnabled)
            putBoolean("homepage_checks_enabled", policy.homepageChecksEnabled)
            putBoolean("find_linked_pages_enabled", policy.findLinkedPagesEnabled)
            putBoolean("google_share_unwrap_enabled", policy.googleShareUnwrapEnabled)
            putBoolean("reddit_unwrap_enabled", policy.redditUnwrapEnabled)
            putBoolean("amazon_unwrap_enabled", policy.amazonUnwrapEnabled)
            putBoolean("google_search_unwrap_enabled", policy.googleSearchUnwrapEnabled)
            putBoolean("facebook_unwrap_enabled", policy.facebookUnwrapEnabled)
            putBoolean("reddit_pages_enabled", policy.redditPagesEnabled)
            putBoolean("hacker_news_pages_enabled", policy.hackerNewsPagesEnabled)
            putBoolean("lobsters_pages_enabled", policy.lobstersPagesEnabled)
            putBoolean("bluesky_pages_enabled", policy.blueskyPagesEnabled)
            putBoolean(keyGoogleAdsTrackingStrip, policy.adTracking.googleEnabled)
            putBoolean(keyMetaAdsTrackingStrip, policy.adTracking.metaEnabled)
            putBoolean(keyMicrosoftAdsTrackingStrip, policy.adTracking.microsoftEnabled)
            putBoolean(keyTiktokAdsTrackingStrip, policy.adTracking.tiktokEnabled)
            putBoolean(keyTwitterAdsTrackingStrip, policy.adTracking.twitterEnabled)
            putBoolean(keyLinkedInAdsTrackingStrip, policy.adTracking.linkedInEnabled)
            putBoolean(keyPinterestAdsTrackingStrip, policy.adTracking.pinterestEnabled)
            putBoolean(keySnapchatAdsTrackingStrip, policy.adTracking.snapchatEnabled)
            putBoolean(keyTripleWhaleTrackingStrip, policy.adTracking.tripleWhaleEnabled)
            putBoolean(keyKlaviyoTrackingStrip, policy.adTracking.klaviyoEnabled)
            putBoolean(keyWickedReportsTrackingStrip, policy.adTracking.wickedReportsEnabled)
            putBoolean(keyHubSpotTrackingStrip, policy.adTracking.hubSpotEnabled)
            putBoolean(keyNorthbeamTrackingStrip, policy.adTracking.northbeamEnabled)
            putBoolean(keyHyrosTrackingStrip, policy.adTracking.hyrosEnabled)
            putBoolean(keyRockerboxTrackingStrip, policy.adTracking.rockerboxEnabled)
            putBoolean(keyAggressiveGoogleAdsStripping, policy.adTracking.googleAggressiveEnabled)
            putBoolean(keyUtmTrackingStrip, policy.utmTrackingStripEnabled)
            putLong(keyPolicyVersion, nextVersion)
        }
        RemoteRedirectFollower.invalidateCache()
    }

    private companion object {
        private const val keyTimeout = "resolution_timeout_seconds"
        private const val keyCache = "cache_minutes"
        private const val keyEmbeddedDepth = "embedded_redirect_depth"
        private const val keyNetworkDepth = "network_redirect_depth"
        private val writeLock = Any()
        private const val prefsName = "cleaner_settings"

        private const val keyGoogleShareRedirect = "google_share_redirect_enabled"
        private const val keyGoogleShareStrip = "google_share_strip_enabled"
        private const val keyRedditRedirect = "reddit_redirect_enabled"
        private const val keyRedditStrip = "reddit_strip_enabled"
        private const val keyAmazonRedirect = "amazon_redirect_enabled"
        private const val keyAmazonStrip = "amazon_strip_enabled"
        private const val keyAmazonRemoveAffiliateTag = "amazon_remove_affiliate_tag_enabled"
        private const val keyInstagramRedirect = "instagram_redirect_enabled"
        private const val keyInstagramStrip = "instagram_strip_enabled"
        private const val keyAmpCacheRedirect = "amp_cache_redirect_enabled"
        private const val keyAmpCacheStrip = "amp_cache_strip_enabled"
        private const val keyRemoteResolution = "remote_resolution_enabled"
        private const val keyGoogleAdsTrackingStrip = "google_ads_tracking_strip_enabled"
        private const val keyMetaAdsTrackingStrip = "meta_ads_tracking_strip_enabled"
        private const val keyMicrosoftAdsTrackingStrip = "microsoft_ads_tracking_strip_enabled"
        private const val keyTiktokAdsTrackingStrip = "tiktok_ads_tracking_strip_enabled"
        private const val keyTwitterAdsTrackingStrip = "twitter_ads_tracking_strip_enabled"
        private const val keyLinkedInAdsTrackingStrip = "linkedin_ads_tracking_strip_enabled"
        private const val keyPinterestAdsTrackingStrip = "pinterest_ads_tracking_strip_enabled"
        private const val keySnapchatAdsTrackingStrip = "snapchat_ads_tracking_strip_enabled"
        private const val keyTripleWhaleTrackingStrip = "triple_whale_tracking_strip_enabled"
        private const val keyKlaviyoTrackingStrip = "klaviyo_tracking_strip_enabled"
        private const val keyWickedReportsTrackingStrip = "wicked_reports_tracking_strip_enabled"
        private const val keyHubSpotTrackingStrip = "hubspot_tracking_strip_enabled"
        private const val keyNorthbeamTrackingStrip = "northbeam_tracking_strip_enabled"
        private const val keyHyrosTrackingStrip = "hyros_tracking_strip_enabled"
        private const val keyRockerboxTrackingStrip = "rockerbox_tracking_strip_enabled"
        private const val keyAggressiveGoogleAdsStripping = "aggressive_google_ads_stripping_enabled"
        private const val keyUtmTrackingStrip = "utm_tracking_strip_enabled"
        private const val keyPolicyVersion = "policy_version"
    }
}
