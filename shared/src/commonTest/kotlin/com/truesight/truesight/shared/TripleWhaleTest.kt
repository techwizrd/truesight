package com.truesight.truesight.shared

import kotlin.test.Test
import kotlin.test.assertEquals

class TripleWhaleTest {
    @Test fun preservesCollectionViewOffline() {
        val base = "https://kraymerart.com/collections/halloween-edition-2026?view=he-grid"
        val result = UrlCleanerCore.cleanWithStats("$base&tw_source=ig&tw_adid=120254875851910385")
        assertEquals(base, result.cleanedUrl)
        assertEquals(2, result.paramsRemoved)
    }

    @Test fun handlesAttributionAcrossChannelsAfterRedirects() {
        val base = "https://example.org/item?variant=a%2Bb"
        for (query in listOf(
            "tw_source=google&tw_campaign=1&tw_adid=2&tw_kwdid=3&tw_match_type=b&tw_search_q=blue+hat",
            "tw_source=bing&tw_adsetid=4&tw_bid_type=cpc",
            "tw_source=klaviyo&tw_medium=email&tw_profile_id=5"
        )) {
            assertEquals("$base#reviews", UrlCleanerCore.clean("https://example.net/go") { "$base&$query#reviews" })
        }
    }

    @Test fun removesOnlyExactDecodedNamesAndPreservesSignedLinks() {
        val base = "https://example.com/?tw_kwid=1&tw_custom=2&view=he-grid"
        val url = "$base&TW_SOURCE=ig&tw%5Fadid=1&tw_adid=2"
        val result = UrlCleanerCore.cleanWithStats(url)
        assertEquals(base, result.cleanedUrl)
        assertEquals(3, result.paramsRemoved)
        assertEquals("$url&sig=secret", UrlCleanerCore.clean("$url&sig=secret"))
    }

    @Test fun independentOfTwitterAndUtmSettings() {
        val url = "https://example.com/?tw_adid=1&twclid=2&utm_source=ig"
        val disabled = CleanerPolicy(adTracking = AdTrackingPolicy(tripleWhaleEnabled = false))
        assertEquals("https://example.com/?tw_adid=1", UrlCleanerCore.clean(url, disabled))
        val enabled = CleanerPolicy(utmTrackingStripEnabled = false, adTracking = AdTrackingPolicy(twitterEnabled = false))
        assertEquals("https://example.com/?twclid=2&utm_source=ig", UrlCleanerCore.clean(url, enabled))
    }
}
