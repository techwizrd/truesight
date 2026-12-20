package com.truesight.truesight.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TrackingProfilesTest {
    @Test fun metaAttributionRequiresMatchingIdsAndRespectsIndependentSettings() {
        val url = "https://example.com/item?campaign_id=42&ad_id=9&utm_source=IG&utm_medium=PAID_SOCIAL&utm_id=42&utm_content=9&variant=a%2Bb"
        assertEquals("https://example.com/item?variant=a%2Bb", UrlCleanerCore.clean(url))
        val noUtm = CleanerPolicy(utmTrackingStripEnabled = false)
        assertEquals("https://example.com/item?utm_source=IG&utm_medium=PAID_SOCIAL&utm_id=42&utm_content=9&variant=a%2Bb", UrlCleanerCore.clean(url, noUtm))
        assertEquals("https://example.com/item?campaign_id=42&ad_id=9&variant=a%2Bb", UrlCleanerCore.clean(url, CleanerPolicy(adTracking = AdTrackingPolicy(metaEnabled = false))))
        assertEquals("https://example.com/item?ad_id=8&variant=a%2Bb", UrlCleanerCore.clean(url.replace("ad_id=9", "ad_id=8")))
        assertTrue(UrlCleanerCore.clean(url.replace("utm_source=IG", "utm_source=other")).contains("campaign_id=42"))
        assertTrue(UrlCleanerCore.clean("$url&utm_source=other").contains("campaign_id=42"))
        assertTrue(UrlCleanerCore.clean(url.replace("campaign_id=42", "campaign_id=")).contains("campaign_id="))
    }

    @Test fun profilesComposeAndRetainFunctionalQueryBytes() {
        val url = "https://example.com/products/shirt?_pos=1&_sid=x&_ss=r&_fid=y&fbclid=click&campaign_id=42&ad_id=9&variant=a%2Bb&variant=a+b&selling_plan=123&filter.v.size=L&sort_by=price&page=2&view=grid&empty="
        val result = UrlCleanerCore.cleanWithDetectedSoftware(url, CleanerPolicy(), setOf(SiteSoftware.SHOPIFY, SiteSoftware.WORDPRESS))
        assertEquals("https://example.com/products/shirt?variant=a%2Bb&variant=a+b&selling_plan=123&filter.v.size=L&sort_by=price&page=2&view=grid&empty=", result.cleanedUrl)
        assertEquals(7, result.paramsRemoved)
        assertTrue(UrlCleanerCore.clean(url).contains("_pos=1"))
        assertEquals("https://store.myshopify.com/products/shirt?variant=123", UrlCleanerCore.clean("https://store.myshopify.com/products/shirt?_%70os=1&variant=123"))
    }

    @Test fun substackReferralIsScopedToArticlesAndSoftware() {
        val article = "https://author.substack.com/p/story?r=reader&token=secret&post_id=1&publication_id=2&triedRedirect=true"
        assertEquals(article.replace("r=reader&", ""), UrlCleanerCore.clean(article))
        assertEquals("https://author.substack.com/subscribe?r=reader", UrlCleanerCore.clean("https://author.substack.com/subscribe?r=reader"))
        val custom = "https://author.example/pub/author/p/story?r=reader&token=secret"
        assertEquals("https://author.example/pub/author/p/story?token=secret", UrlCleanerCore.cleanWithDetectedSoftware(custom, CleanerPolicy(), setOf(SiteSoftware.SUBSTACK)).cleanedUrl)
        assertEquals(custom, UrlCleanerCore.clean(custom))
        assertEquals(article.replace("author.substack.com", "substack.com.attacker.example"), UrlCleanerCore.clean(article.replace("author.substack.com", "substack.com.attacker.example")))
    }

    @Test fun wordpressAndSignedLinksKeepRoutingAndAccessState() {
        val url = "https://blog.wordpress.com/?p=9&page_id=2&s=query&preview=true&plugin_id=7"
        assertEquals(url, UrlCleanerCore.cleanWithDetectedSoftware(url, CleanerPolicy(), setOf(SiteSoftware.WORDPRESS)).cleanedUrl)
        val signed = "https://example.com/products/x?_pos=1&sig=secret&utm_source=ig"
        assertEquals(signed, UrlCleanerCore.cleanWithDetectedSoftware(signed, CleanerPolicy(), setOf(SiteSoftware.SHOPIFY)).cleanedUrl)
        assertFalse(SiteSoftwareProfiles.needsDetection(signed, CleanerPolicy()))
    }

    @Test fun htmlDetectionRequiresExplicitMarkersOutsideComments() {
        val shopify = "<script>Shopify.shop = 'electric-witch.myshopify.com'; Shopify.theme = {\"name\":\"EW\"};</script>"
        assertEquals(setOf(SiteSoftware.SHOPIFY), SiteSoftwareProfiles.detect(shopify))
        assertTrue(SiteSoftwareProfiles.detect("<!--$shopify-->").isEmpty())
        assertTrue(SiteSoftwareProfiles.detect("<!--$shopify").isEmpty())
        assertTrue(SiteSoftwareProfiles.detect(shopify.replace("<script>", "<script type='application/json'>")).isEmpty())
        assertTrue(SiteSoftwareProfiles.detect(shopify.replace("Shopify.theme", "Other.theme")).isEmpty())
        assertTrue(SiteSoftwareProfiles.detect(shopify.replace(".myshopify.com'", ".myshopify.com.attacker.example'")).isEmpty())
        val wp = "<META content='WordPress 6.9' name='generator'>"
        val substack = "<meta name='generator' content='Substack'><script src='https://substackcdn.com/app.js'></script>"
        assertEquals(setOf(SiteSoftware.WORDPRESS, SiteSoftware.SUBSTACK), SiteSoftwareProfiles.detect(wp + substack))
        assertTrue(SiteSoftwareProfiles.detect(substack.replace("substackcdn.com/", "substackcdn.com.attacker.example/")).isEmpty())
        assertTrue(SiteSoftwareProfiles.detect("<p>WordPress Substack Shopify</p>").isEmpty())
        assertTrue(SiteSoftwareProfiles.fromHost("wordpress.com.attacker.example").isEmpty())
        assertTrue(SiteSoftwareProfiles.needsDetection("https://example.com/p/story?r=x", CleanerPolicy()))
        assertFalse(SiteSoftwareProfiles.needsDetection("https://example.com/products/x?variant=1", CleanerPolicy()))
    }
}
