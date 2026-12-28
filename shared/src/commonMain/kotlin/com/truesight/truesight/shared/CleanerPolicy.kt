package com.truesight.truesight.shared

data class AdTrackingPolicy(
    val googleEnabled: Boolean = true,
    val googleAggressiveEnabled: Boolean = false,
    val metaEnabled: Boolean = true,
    val microsoftEnabled: Boolean = true,
    val tiktokEnabled: Boolean = true,
    val twitterEnabled: Boolean = true,
    val linkedInEnabled: Boolean = true,
    val pinterestEnabled: Boolean = true,
    val snapchatEnabled: Boolean = true,
    val tripleWhaleEnabled: Boolean = true,
    val klaviyoEnabled: Boolean = true,
    val wickedReportsEnabled: Boolean = true,
    val hubSpotEnabled: Boolean = true,
    val northbeamEnabled: Boolean = true,
    val hyrosEnabled: Boolean = true,
    val rockerboxEnabled: Boolean = true
)

data class CleanerPolicy(
    val googleShareRedirectEnabled: Boolean = true,
    val googleShareStripEnabled: Boolean = true,
    val redditRedirectEnabled: Boolean = true,
    val redditStripEnabled: Boolean = true,
    val amazonRedirectEnabled: Boolean = true,
    val amazonStripEnabled: Boolean = true,
    val amazonRemoveAffiliateTagEnabled: Boolean = true,
    val instagramRedirectEnabled: Boolean = true,
    val instagramStripEnabled: Boolean = true,
    val ampCacheRedirectEnabled: Boolean = true,
    val ampCacheStripEnabled: Boolean = true,
    val remoteResolutionEnabled: Boolean = false,
    val followRedirectsEnabled: Boolean = true,
    val homepageChecksEnabled: Boolean = true,
    val findLinkedPagesEnabled: Boolean = true,
    val googleShareUnwrapEnabled: Boolean = true,
    val redditUnwrapEnabled: Boolean = true,
    val amazonUnwrapEnabled: Boolean = true,
    val googleSearchUnwrapEnabled: Boolean = true,
    val facebookUnwrapEnabled: Boolean = true,
    val redditPagesEnabled: Boolean = true,
    val hackerNewsPagesEnabled: Boolean = true,
    val lobstersPagesEnabled: Boolean = true,
    val blueskyPagesEnabled: Boolean = true,
    val adTracking: AdTrackingPolicy = AdTrackingPolicy(),
    val utmTrackingStripEnabled: Boolean = true,
    val embeddedRedirectDepth: Int = defaultRedirectDepth,
    val networkRedirectDepth: Int = defaultRedirectDepth,
    val resolutionTimeoutSeconds: Int = defaultTimeoutSeconds,
    val cacheMinutes: Int = defaultCacheMinutes
) {
    val canFollowRedirects get() = remoteResolutionEnabled && followRedirectsEnabled
    val canCheckHomepages get() = remoteResolutionEnabled && homepageChecksEnabled
    val canFindPages get() = remoteResolutionEnabled && findLinkedPagesEnabled

    fun canFindPageForHost(host: String): Boolean = canFindPages && pagesEnabledFor(host)

    private fun pagesEnabledFor(host: String): Boolean = when {
        DomainMatchers.isRedditHost(host) -> redditPagesEnabled
        host == "news.ycombinator.com" -> hackerNewsPagesEnabled
        host == "lobste.rs" -> lobstersPagesEnabled
        host == "bsky.app" -> blueskyPagesEnabled
        else -> false
    }

    fun canUnwrap(host: String): Boolean = when {
        DomainMatchers.isGoogleShareHost(host) -> googleShareUnwrapEnabled
        DomainMatchers.isRedditHost(host) -> redditUnwrapEnabled
        DomainMatchers.isAmazonHost(host) -> amazonUnwrapEnabled
        DomainMatchers.isGoogleSearchHost(host) -> googleSearchUnwrapEnabled
        host == "l.facebook.com" || host == "lm.facebook.com" -> facebookUnwrapEnabled
        DomainMatchers.isAmpCacheHost(host) -> ampCacheRedirectEnabled
        else -> false
    }

    fun isRedirectEnabledForHost(host: String): Boolean {
        return resolveHostPolicy(host) { it.redirectEnabled(this) }
    }

    fun isStripEnabledForHost(host: String): Boolean {
        return resolveHostPolicy(host) { it.stripEnabled(this) }
    }

    private fun resolveHostPolicy(host: String, selector: (HostPolicyRule) -> Boolean): Boolean {
        val rule = hostPolicyRules.firstOrNull { it.matches(host) } ?: return true
        return selector(rule)
    }

    private data class HostPolicyRule(
        val matches: (String) -> Boolean,
        val redirectEnabled: (CleanerPolicy) -> Boolean,
        val stripEnabled: (CleanerPolicy) -> Boolean
    )

    companion object {
        const val defaultRedirectDepth = 5
        val redirectDepthRange = 1..255
        const val defaultTimeoutSeconds = 4
        val timeoutRange = 1..30
        const val defaultCacheMinutes = 10
        val cacheRange = 0..60

        private val hostPolicyRules = listOf(
            HostPolicyRule(
                matches = DomainMatchers::isGoogleShareHost,
                redirectEnabled = { it.googleShareRedirectEnabled },
                stripEnabled = { it.googleShareStripEnabled }
            ),
            HostPolicyRule(
                matches = DomainMatchers::isRedditHost,
                redirectEnabled = { it.redditRedirectEnabled },
                stripEnabled = { it.redditStripEnabled }
            ),
            HostPolicyRule(
                matches = DomainMatchers::isAmazonHost,
                redirectEnabled = { it.amazonRedirectEnabled },
                stripEnabled = { it.amazonStripEnabled }
            ),
            HostPolicyRule(
                matches = DomainMatchers::isInstagramHost,
                redirectEnabled = { true },
                stripEnabled = { it.instagramStripEnabled }
            ),
            HostPolicyRule(
                matches = DomainMatchers::isAmpCacheHost,
                redirectEnabled = { true },
                stripEnabled = { it.ampCacheStripEnabled }
            )
        )
    }
}
