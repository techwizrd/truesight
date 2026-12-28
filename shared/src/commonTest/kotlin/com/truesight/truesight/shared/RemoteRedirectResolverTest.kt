package com.truesight.truesight.shared

import kotlin.test.Test
import kotlin.test.assertEquals

class RemoteRedirectResolverTest {
    @Test
    fun followsGoogleShareAcrossAdAndIntermediateDomains() {
        for (host in listOf("share.google.com", "share.google")) {
            val start = "https://$host/start"
            val ad = "https://ads.example/redirect/start"
            val relative = "https://ads.example/landing?id=9"
            val destination = "https://publisher.example/article?utm_source=ad"
            val redirects = mapOf(start to ad, ad to "../landing?id=9", relative to destination)
            val requested = mutableListOf<String>()
            val result = RemoteRedirectResolver.followWithResult(
                start,
                CleanerPolicy(remoteResolutionEnabled = true),
                RemoteRedirectResolver.RedirectNetworkClient {
                    requested += it
                    redirects[it]
                },
                RemoteRedirectResolver.BodyFetcher { error("Unexpected body request") }
            )
            assertEquals("https://publisher.example/article", result.resolvedUrl)
            assertEquals(1, result.paramsRemoved)
            assertEquals(3, result.redirectCount)
            assertEquals(listOf(start, ad, relative, result.resolvedUrl), requested)
        }
    }

    @Test
    fun everyHopHonorsExceptionsAndCountsOnlyRemovedFields() {
        val start = "https://amzn.to/check"
        val middle = "https://ad.example/track?tw_adid=42&id=7"
        val signed = "https://shop.example/file?sig=abc&utm_source=required"
        val excluded = "https://www.amazon.com/dp/123?tag=keep&utm_source=keep"
        val requests = mutableListOf<String>()
        val policy = CleanerPolicy(
            remoteResolutionEnabled = true,
            amazonStripEnabled = false,
            adTracking = AdTrackingPolicy(tripleWhaleEnabled = false)
        )
        val result = RemoteRedirectResolver.followWithResult(start, policy, {
            requests += it
            when (it) {
                start -> "$middle&utm_source=remove"
                middle -> signed
                signed -> excluded
                excluded -> "https://shop.example/product?id=4&fbclid=click"
                else -> null
            }
        }, { error("Unexpected lookup") })
        assertEquals(listOf(start, middle, signed, excluded, "https://shop.example/product?id=4"), requests)
        assertEquals(2, result.paramsRemoved)
        assertEquals(4, result.redirectCount)
    }

    @Test
    fun keepsFiveHopLimitAcrossExternalDomains() {
        val requested = mutableListOf<String>()
        val result = RemoteRedirectResolver.followWithResult(
            "https://share.google.com/start",
            CleanerPolicy(remoteResolutionEnabled = true),
            RemoteRedirectResolver.RedirectNetworkClient {
                requested += it
                "https://hop${requested.size}.example/next"
            },
            RemoteRedirectResolver.BodyFetcher { error("Unexpected body request") }
        )
        assertEquals("https://hop5.example/next", result.resolvedUrl)
        assertEquals(5, result.redirectCount)
        assertEquals(5, requested.size)
    }

    @Test
    fun stopsAtExternalSelfRedirect() {
        val start = "https://share.google/start"
        val destination = "https://ads.example/loop"
        val requested = mutableListOf<String>()
        val result = RemoteRedirectResolver.followWithResult(
            start,
            CleanerPolicy(remoteResolutionEnabled = true),
            RemoteRedirectResolver.RedirectNetworkClient {
                requested += it
                destination
            },
            RemoteRedirectResolver.BodyFetcher { error("Unexpected body request") }
        )
        assertEquals(destination, result.resolvedUrl)
        assertEquals(1, result.redirectCount)
        assertEquals(listOf(start, destination), requested)
    }

    @Test
    fun unsupportedSourcesAndDisabledResolutionNeverStartNetworkRequests() {
        for ((url, policy) in listOf(
            "https://ads.example/start" to CleanerPolicy(remoteResolutionEnabled = true),
            "https://share.google/start" to CleanerPolicy(remoteResolutionEnabled = false),
            "https://share.google/start" to CleanerPolicy(remoteResolutionEnabled = true, googleShareRedirectEnabled = false)
        )) {
            val result = RemoteRedirectResolver.followWithResult(
                url,
                policy,
                RemoteRedirectResolver.RedirectNetworkClient { error("Unexpected network request") },
                RemoteRedirectResolver.BodyFetcher { error("Unexpected body request") }
            )
            assertEquals(url, result.resolvedUrl)
            assertEquals(0, result.redirectCount)
        }
    }

    @Test
    fun blocksUnsafeRedirectAfterExternalIntermediate() {
        val start = "https://share.google/start"
        val ad = "https://ads.example/click"
        for (unsafe in listOf("http://example.com", "https://127.0.0.1", "https://[::1]", "https://user:pass@example.com", "file:///secret")) {
            val requested = mutableListOf<String>()
            val result = RemoteRedirectResolver.followWithResult(
                start,
                CleanerPolicy(remoteResolutionEnabled = true),
                RemoteRedirectResolver.RedirectNetworkClient {
                    requested += it
                    if (it == start) ad else unsafe
                },
                RemoteRedirectResolver.BodyFetcher { error("Unexpected body request") }
            )
            assertEquals(ad, result.resolvedUrl)
            assertEquals(1, result.redirectCount)
            assertEquals(listOf(start, ad), requested)
        }
    }

    @Test
    fun followsShortLinkRedirectChain() {
        val redirects = mapOf(
            "https://amzn.to/abc123" to "https://a.co/xyz456",
            "https://a.co/xyz456" to "https://www.amazon.com/dp/B000123456?tag=mytag-20"
        )

        val resolved = RemoteRedirectResolver.followIfNeeded(
            url = "https://amzn.to/abc123",
            policy = CleanerPolicy(remoteResolutionEnabled = true),
            networkClient = RemoteRedirectResolver.RedirectNetworkClient { redirects[it] },
            bodyFetcher = RemoteRedirectResolver.BodyFetcher { null }
        )

        assertEquals("https://www.amazon.com/dp/B000123456", resolved)
    }

    @Test
    fun resolvesRedditPostDestinationFromJsonBody() {
        val jsonBody = """
            [
              {
                "data": {
                  "children": [
                    {
                      "kind": "t3",
                      "data": {
                        "id": "abc123",
                        "url_overridden_by_dest": "https:\/\/example.com\/article?utm_source=reddit&id=42"
                      }
                    }
                  ]
                }
              }
            ]
        """.trimIndent()

        val resolved = RemoteRedirectResolver.followWithResult(
            url = "https://www.reddit.com/r/test/comments/abc123/some-post/",
            policy = CleanerPolicy(remoteResolutionEnabled = true),
            networkClient = RemoteRedirectResolver.RedirectNetworkClient { null },
            bodyFetcher = RemoteRedirectResolver.BodyFetcher { jsonBody }
        )

        assertEquals("https://www.reddit.com/r/test/comments/abc123/some-post/", resolved.resolvedUrl)
        assertEquals(0, resolved.redirectCount)
        assertEquals("https://example.com/article?utm_source=reddit&id=42", resolved.linkedPage)
    }

    @Test
    fun keepsRedditPermalinkForSelfTextPosts() {
        val permalink = "https://www.reddit.com/r/test/comments/abc123/some-post/"
        val jsonBody = """
            [
              {
                "data": {
                  "children": [
                    {
                      "kind": "t3",
                      "data": {
                        "id": "abc123",
                        "is_self": true,
                        "post_hint": "self",
                        "url": "https:\/\/www.reddit.com\/r\/test\/comments\/abc123\/some-post\/",
                        "url_overridden_by_dest": "https:\/\/preview.redd.it\/thumbnail.jpg"
                      }
                    }
                  ]
                }
              }
            ]
        """.trimIndent()

        val resolved = RemoteRedirectResolver.followWithResult(
            url = permalink,
            policy = CleanerPolicy(remoteResolutionEnabled = true),
            networkClient = RemoteRedirectResolver.RedirectNetworkClient { null },
            bodyFetcher = RemoteRedirectResolver.BodyFetcher { jsonBody }
        )

        assertEquals(permalink, resolved.resolvedUrl)
        assertEquals(null, resolved.linkedPage)
    }

    @Test
    fun ignoresThumbnailUrlsOutsidePostDataWhenResolvingRedditLinkPosts() {
        val jsonBody = """
            [
              {
                "data": {
                  "preview": {
                    "images": [
                      {"source": {"url": "https:\/\/preview.redd.it\/thumb.jpg"}}
                    ]
                  },
                  "children": [
                    {
                      "kind": "t3",
                      "data": {
                        "id": "abc123",
                        "is_self": false,
                        "url_overridden_by_dest": "https:\/\/example.com\/story",
                        "url": "https:\/\/example.com\/story"
                      }
                    }
                  ]
                }
              }
            ]
        """.trimIndent()

        val resolved = RemoteRedirectResolver.followWithResult(
            url = "https://www.reddit.com/r/test/comments/abc123/some-post/",
            policy = CleanerPolicy(remoteResolutionEnabled = true),
            networkClient = RemoteRedirectResolver.RedirectNetworkClient { null },
            bodyFetcher = RemoteRedirectResolver.BodyFetcher { jsonBody }
        )

        assertEquals("https://www.reddit.com/r/test/comments/abc123/some-post/", resolved.resolvedUrl)
        assertEquals(0, resolved.redirectCount)
        assertEquals("https://example.com/story", resolved.linkedPage)
    }

    @Test
    fun followsRedditShortShareToCommentsPermalinkWhenPostDestinationIsInternalGallery() {
        val shareUrl = "https://www.reddit.com/r/test/s/ae0Q4m65Hh"
        val permalink = "https://www.reddit.com/r/test/comments/1r6eevy/example-post/"
        val redirects = mapOf(shareUrl to permalink)

        val jsonBody = """
            [
              {
                "data": {
                  "children": [
                    {
                      "kind": "t3",
                      "data": {
                        "id": "1r6eevy",
                        "is_self": false,
                        "post_hint": "link",
                        "url_overridden_by_dest": "https:\/\/www.reddit.com\/gallery\/1r6eevy"
                      }
                    }
                  ]
                }
              }
            ]
        """.trimIndent()

        val resolved = RemoteRedirectResolver.followWithResult(
            url = shareUrl,
            policy = CleanerPolicy(remoteResolutionEnabled = true),
            networkClient = RemoteRedirectResolver.RedirectNetworkClient { redirects[it] },
            bodyFetcher = RemoteRedirectResolver.BodyFetcher { jsonBody }
        )

        assertEquals(permalink, resolved.resolvedUrl)
        assertEquals(null, resolved.linkedPage)
    }

    @Test
    fun resolvesRelativeRedirectLocationWithDotSegments() {
        val redirects = mapOf(
            "https://amzn.to/r/start" to "../landing/page?utm_source=ad&id=9"
        )

        val resolved = RemoteRedirectResolver.followIfNeeded(
            url = "https://amzn.to/r/start",
            policy = CleanerPolicy(remoteResolutionEnabled = true),
            networkClient = RemoteRedirectResolver.RedirectNetworkClient { redirects[it] },
            bodyFetcher = RemoteRedirectResolver.BodyFetcher { null }
        )

        assertEquals("https://amzn.to/landing/page?id=9", resolved)
    }

    @Test
    fun resolvesQueryOnlyRedirectLocationAgainstBasePath() {
        val redirects = mapOf(
            "https://amzn.to/r/start?old=1" to "?id=9"
        )

        val resolved = RemoteRedirectResolver.followIfNeeded(
            url = "https://amzn.to/r/start?old=1",
            policy = CleanerPolicy(remoteResolutionEnabled = true),
            networkClient = RemoteRedirectResolver.RedirectNetworkClient { redirects[it] },
            bodyFetcher = RemoteRedirectResolver.BodyFetcher { null }
        )

        assertEquals("https://amzn.to/r/start?id=9", resolved)
    }

    @Test
    fun resolvesFragmentOnlyRedirectLocationAgainstBasePathAndQuery() {
        val redirects = mapOf(
            "https://amzn.to/r/start?id=9" to "#details"
        )

        val resolved = RemoteRedirectResolver.followIfNeeded(
            url = "https://amzn.to/r/start?id=9",
            policy = CleanerPolicy(remoteResolutionEnabled = true),
            networkClient = RemoteRedirectResolver.RedirectNetworkClient { redirects[it] },
            bodyFetcher = RemoteRedirectResolver.BodyFetcher { null }
        )

        assertEquals("https://amzn.to/r/start?id=9#details", resolved)
    }

    @Test
    fun keepsPermalinkWhenRedditDestinationIsInternalMediaHost() {
        val permalink = "https://www.reddit.com/r/test/comments/abc123/some-post/"
        val jsonBody = """
            [
              {
                "data": {
                  "children": [
                    {
                      "kind": "t3",
                      "data": {
                        "id": "abc123",
                        "is_self": false,
                        "url_overridden_by_dest": "https:\/\/preview.redd.it\/thumb.jpg"
                      }
                    }
                  ]
                }
              }
            ]
        """.trimIndent()

        val resolved = RemoteRedirectResolver.followWithResult(
            url = permalink,
            policy = CleanerPolicy(remoteResolutionEnabled = true),
            networkClient = RemoteRedirectResolver.RedirectNetworkClient { null },
            bodyFetcher = RemoteRedirectResolver.BodyFetcher { jsonBody }
        )

        assertEquals(permalink, resolved.resolvedUrl)
        assertEquals(null, resolved.linkedPage)
    }
}
