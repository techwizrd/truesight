package com.truesight.truesight.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UrlGuardTest {
    private val policy = CleanerPolicy(remoteResolutionEnabled = true)
    private val start = "https://amzn.to/check"

    @Test
    fun embeddedLimitsAreIndependentAndNeverPartiallyUnwrap() {
        val target = "https://example.org/story"
        val layer = "https://www.google.com/url?q="
        for (depth in listOf(1, 5, 13, 255)) {
            val choice = policy.copy(embeddedRedirectDepth = depth, networkRedirectDepth = 1)
            val nested = layer.repeat(depth) + target
            assertEquals(target, UrlCleanerCore.clean(nested, choice))
            assertEquals(layer + nested, UrlCleanerCore.clean(layer + nested, choice))
            assertTrue(UrlGuard.localOnly(layer + nested, choice))
        }
    }

    @Test
    fun configuredNetworkLimitAppliesToShortLinksAndSelectedPages() {
        for (depth in listOf(1, 5, 17, 255, Int.MAX_VALUE)) {
            val choice = policy.copy(networkRedirectDepth = depth, embeddedRedirectDepth = 1)
            for (linked in listOf(false, true)) {
                var calls = 0
                val network = RemoteRedirectResolver.RedirectNetworkClient { "https://example.org/${++calls}?utm_source=demo" }
                val result = if (linked) {
                    RemoteRedirectResolver.followLinkedPage(start, choice, network)
                } else {
                    RemoteRedirectResolver.followWithResult(start, choice, network, { error("Unexpected metadata") })
                }
                assertEquals(minOf(255, depth), calls)
                assertEquals(calls, result.redirectCount)
                assertEquals("https://example.org/$calls", result.resolvedUrl)
                assertEquals(calls, result.paramsRemoved)
            }
        }
    }

    @Test
    fun respectsUtf8FieldAndQueryBoundariesWithoutTruncation() {
        val prefix = "$start?utm_source=demo&value="
        val max = prefix + "é".repeat(8192)
        assertTrue(UrlGuard.withinLimits(max))
        assertTrue(UrlGuard.withinLimits(prefix + "%41".repeat(8000)))
        val limit = "$start?utm_source=demo" + "&a=1".repeat(511)
        assertTrue(UrlGuard.withinLimits(limit))
        val full = start.padEnd(32768, 'x')
        assertTrue(UrlGuard.withinLimits(full))
        for (url in listOf(max + "!", "$limit&more=1", full + "y", prefix + "a".repeat(16384) + "%20")) {
            assertFalse(UrlGuard.withinLimits(url))
            assertEquals(url, UrlExtractor.extractFirstUrl("Link $url"))
            assertEquals(url, UrlCleanerCore.clean(url, policy) { error("Unexpected request") })
            assertEquals(url, TrackingParamStripper.strip(url))
        }
    }

    @Test
    fun protectedUrlsAreOpaqueIncludingInsideWrappers() {
        val query = "?utm_source=required&x=a%2Bb&"
        for (field in listOf("sig", "oauth_signature", "ACCESS%5Ftoken", "client_secret", "x-api-key", "x-goog-signature")) {
            val url = "$start$query$field=abc."
            assertEquals(url, UrlExtractor.extractFirstUrl(url))
            assertEquals(url, UrlCleanerCore.clean(url, policy) { error("Unexpected request") })
            assertEquals(url, TrackingParamStripper.strip(url))
        }
        val nested = "https://www.google.com/url?q=https%3A%2F%2Famzn.to%2Fp%3Fsig%3Dx%26utm_source%3Dkeep"
        assertEquals("https://amzn.to/p?sig=x&utm_source=keep", UrlCleanerCore.clean(nested, policy) { error("Unexpected request") })
        val fragment = "$start?utm_source=keep#access_token=secret"
        assertEquals(fragment, UrlCleanerCore.clean(fragment))
    }

    @Test
    fun stopsBeforeRequestingSignedDestinationsOrRevisitingAHop() {
        val middle = "https://shop.example/next"
        val signed = "https://shop.example/file?sig=abc&utm_source=required"
        for (end in listOf(start, signed)) {
            val calls = mutableListOf<String>()
            val result = RemoteRedirectResolver.followWithResult(start, policy, {
                calls += it
                if (it == start) "$middle?utm_source=demo" else end
            }, { error("Unexpected metadata") })
            assertEquals(listOf(start, middle), calls)
            assertEquals(if (end == signed) signed else middle, result.resolvedUrl)
            assertEquals(1, result.paramsRemoved)
        }
    }

    @Test
    fun retainedParametersKeepOrderBytesAndHostAcrossProfiles() {
        val fields = "a=%2f&a=x+y&flag&x=a%2Bb&empty=&a=%26&ps_xid=one&ps_partner_key=two"
        val cases = mapOf(
            "https://shop.example/products/path" to "_pos=2",
            "https://example.org/p/story" to "r=reader",
            "https://news.example/post" to "tw_adid=42"
        )
        val evidence = SiteSoftware.entries.toSet()
        for ((base, marker) in cases) {
            val url = "$base?$marker&$fields&utm_source=ad#details"
            val clean = UrlCleanerCore.cleanWithDetectedSoftware(url, policy, evidence)
            assertEquals("$base?$fields#details", clean.cleanedUrl)
            assertEquals(2, clean.paramsRemoved)
            assertEquals(UrlCleanerCore.CleanResult(clean.cleanedUrl, 0), UrlCleanerCore.cleanWithDetectedSoftware(clean.cleanedUrl, policy, evidence))
        }
    }

    @Test
    fun metadataNestingLimitIgnoresQuotedContent() {
        val url = "https://news.ycombinator.com/item?id=42"
        val data = """{"id":42,"type":"story","url":"https://example.com/","title":"${"[".repeat(100)}"}"""
        fun lookup(body: String) = RemoteRedirectResolver.followWithResult(url, policy, { error("Unexpected redirect") }, { body })
        assertEquals("https://example.com/", lookup(data).linkedPage)
        for (body in listOf(data.dropLast(1), "[".repeat(65) + data + "]".repeat(65), " ".repeat(256001) + data)) {
            val result = lookup(body)
            assertTrue(result.metadataFailed)
            assertEquals(url, result.resolvedUrl)
        }
    }

    @Test
    fun deeplyNestedWrappersAreNotPartiallyCleaned() {
        val wrapper = "https://www.google.com/url?q="
        val target = "https://example.org/story"
        assertEquals(target, UrlCleanerCore.clean(wrapper.repeat(5) + target))
        val long = wrapper.repeat(6) + target
        assertEquals(long, UrlCleanerCore.clean(long, policy) { error("Unexpected request") })
        assertEquals(long, RedirectUnwrapper.unwrap(long))
    }
}
