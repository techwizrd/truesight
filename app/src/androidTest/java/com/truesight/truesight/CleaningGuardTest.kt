package com.truesight.truesight

import com.truesight.truesight.shared.UrlGuard
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CleaningGuardTest {
    @Test fun sharedAndAndroidPoliciesAgreeOnNetworkOrigins() {
        val urls = listOf("https://share.google/path", "https://Example.org:443/path?x=1", "https://www.reddit.com/r/test")
        for (url in urls) {
            val host = requireNotNull(UrlGuard.httpsHost(url))
            assertEquals(host, NetworkDestinationPolicy.parse(url)?.host)
        }
        for (url in listOf("http://example.org", "https://example.org:8443", "https://printer.local", "https://localhost", "https://user@example.org")) {
            assertNull(UrlGuard.httpsHost(url))
            assertNull(NetworkDestinationPolicy.parse(url))
        }
    }

    @Test fun protectedAndOversizeInputsStayLocalAndIntact() = runBlocking {
        val policy = CleanerPolicy(remoteResolutionEnabled = true)
        val events = mutableListOf<ResolutionProgress>()
        val urls = listOf(
            "https://share.google/link?sig=required&utm_source=keep",
            "https://share.google/link?q=".repeat(6) + "https://example.org/story",
            "https://www.reddit.com/comments/123/?access_token=private",
            "https://amzn.to/story?" + "a=1&".repeat(512) + "utm_source=keep",
            "https://shop.example/products/item?_pos=1&x=" + "a".repeat(33000)
        )
        for (url in urls) {
            val result = UrlCleaner.cleanWithResolvedRedirectsWithStats(url, policy) { events += it }
            assertEquals(UrlCleaner.CleanedLinkResult(url, 0, 0), result)
        }
        assertTrue(events.isEmpty())
    }

    @Test fun offlineWrapperRetainsInterleavedFieldsAndSkipsAllRequests() = runBlocking {
        val url = "https://www.google.com/url?q=https%3A%2F%2Fshop.example%2Fp%3Fa%3D1%26tw_adid%3D12%26b%3D2%26a%3D3"
        val offline = CleanerPolicy(remoteResolutionEnabled = false)
        val result = UrlCleaner.cleanWithResolvedRedirectsWithStats(url, offline) { error("Unexpected request") }
        assertEquals("https://shop.example/p?a=1&b=2&a=3", result.cleanedUrl)
        assertEquals(1, result.paramsRemoved)
    }
}
