package com.truesight.truesight.shared

import kotlin.test.Test
import kotlin.test.assertEquals

class PrivacyRegressionTest {
    @Test
    fun stripsMetaCampaignAndAdIdsFromElectricWitchUrl() {
        val url = "https://electricwitch.co/collections/best-sellers?utm_source=ig&utm_medium=paid_social&utm_campaign=52597186145170&utm_id=52597186145170&utm_content=52597186146370&utm_term=52597186147370&fbclid=PAb21jcAVCKzBleHRuA2FlbQEwAHBkb2YCYWRpZAAAL9Y8mcNCc3J0YwZhcHBfaWQPNTY3MDY3MzQzMzUyNDI3AAGnVlGKPD21VpRVCFenTcy4O38ZTYoeukFxUk9a4jdXVuTLGGHBf3GrdpvSHg4_aem_dI1KFwHf9kL0H9OySJHH0w&campaign_id=52597186145170&ad_id=52597186146370"
        val result = UrlCleanerCore.cleanWithStats(url)
        assertEquals("https://electricwitch.co/collections/best-sellers", result.cleanedUrl)
        assertEquals(9, result.paramsRemoved)
    }

    @Test
    fun contextualMetaIdsRespectSettingsAndDecodedKeysRegardlessOfOrder() {
        val url = "https://example.com/path?CAMPAIGN%5Fid=42&Ad_ID=9&fbc%6Cid=click&variant=a%2Bb"
        assertEquals("https://example.com/path?variant=a%2Bb", UrlCleanerCore.clean(url))
        assertEquals(url, UrlCleanerCore.clean(url, CleanerPolicy(adTracking = AdTrackingPolicy(metaEnabled = false))))
        val signed = "$url&sig=secret"
        assertEquals(signed, UrlCleanerCore.clean(signed))
        assertEquals(
            "https://example.com/path?variant=123",
            UrlCleanerCore.clean("https://example.com/path?campaign_id=42&ad_id=9&fbadid=click&variant=123")
        )
    }

    @Test
    fun preservesBalancedPunctuationAndTrimsOnlyUnmatchedClosers() {
        val url = "https://en.wikipedia.org/wiki/Function_(mathematics)"
        assertEquals(url, UrlExtractor.extractFirstUrl("Read ($url)."))
        assertEquals("https://example.com/search?q=why?", UrlExtractor.extractFirstUrl("https://example.com/search?q=why?"))
    }

    @Test
    fun preservesAccessAndApplicationParameters() {
        val url = "https://example.com/path?pk_id=123&source_url=source&campaign_id=42&ad_id=9"
        assertEquals(url, UrlCleanerCore.clean(url))
        assertEquals("https://medium.com/story?sk=secret", UrlCleanerCore.clean("https://medium.com/story?sk=secret&utm_source=share"))
        assertEquals("https://amazon.com/dp/123?smid=seller", UrlCleanerCore.clean("https://amazon.com/dp/123?smid=seller&tag=affiliate"))
    }

    @Test
    fun doesNotUnwrapUnrelatedRoutesOrAmazonLookalikes() {
        val url = "https://example.com/outfit?url=https%3A%2F%2Fother.example%2F"
        assertEquals(url, UrlCleanerCore.clean(url))
        val lookalike = "https://amazon.attacker.example/item?tag=useful&smid=seller"
        assertEquals(lookalike, UrlCleanerCore.clean(lookalike))
    }

    @Test
    fun removesEncodedTrackingKeysButKeepsTheirValuesAndFunctionalQueryBytesIntact() {
        val url = "https://example.com/path?u%74m_source=tracker&x=a%2Bb&x=a+b&empty="
        assertEquals("https://example.com/path?x=a%2Bb&x=a+b&empty=", UrlCleanerCore.clean(url))
        val signed = "https://example.com/file?s%69g=abc&utm_source=required"
        assertEquals(signed, UrlCleanerCore.clean(signed))
        val lookalike = "https://google.attacker.example/url?q=https%3A%2F%2Fother.example%2F"
        assertEquals(lookalike, UrlCleanerCore.clean(lookalike))
    }

    @Test
    fun preservesSignedUrlsAndCountsActualStrippingAfterUnwrapping() {
        val signed = "https://example.com/file?X-Amz-Signature=abc&utm_source=required"
        assertEquals(signed, UrlCleanerCore.clean(signed))
        val signedWithLiteralEntity = "https://example.com/file?sig=abc&value=one&amp;two=three"
        assertEquals(signedWithLiteralEntity, UrlCleanerCore.clean(signedWithLiteralEntity))
        val wrapped = "https://www.google.com/url?q=https%3A%2F%2Fexample.com%2Fstory%3Futm_source%3Dx%26utm_medium%3Dy%26id%3D9"
        val result = UrlCleanerCore.cleanWithStats(wrapped)
        assertEquals("https://example.com/story?id=9", result.cleanedUrl)
        assertEquals(2, result.paramsRemoved)
    }

    @Test
    fun offlineDefaultNeverCallsNetworkAndOnlineReachesTerminalDestination() {
        var calls = 0
        val url = "https://amzn.to/abc"
        val network = RemoteRedirectResolver.RedirectNetworkClient {
            calls++
            if (it == url) "https://example.com/article" else null
        }
        val body = RemoteRedirectResolver.BodyFetcher { error("Unexpected body request") }
        assertEquals(url, RemoteRedirectResolver.followIfNeeded(url, CleanerPolicy(), network, body))
        assertEquals(0, calls)
        assertEquals(
            "https://example.com/article",
            RemoteRedirectResolver.followIfNeeded(
                url,
                CleanerPolicy(remoteResolutionEnabled = true),
                network,
                body
            )
        )
        assertEquals(2, calls)
    }

    @Test
    fun neverRequestsUnsafeRedirectTargets() {
        val start = "https://amzn.to/abc"
        listOf("http://example.com", "file:///secret", "https://127.0.0.1", "https://[::1]", "https://user:secret@example.com").forEach { target ->
            val requests = mutableListOf<String>()
            val result = RemoteRedirectResolver.followIfNeeded(
                start,
                CleanerPolicy(remoteResolutionEnabled = true),
                RemoteRedirectResolver.RedirectNetworkClient {
                    requests += it
                    target
                },
                RemoteRedirectResolver.BodyFetcher { error("Unexpected body request") }
            )
            assertEquals(start, result)
            assertEquals(listOf(start), requests)
        }
    }
}
