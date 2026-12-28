package com.truesight.truesight

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.MediaType.Companion.toMediaType
import okio.Timeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RedirectCancellationTest {
    @Test fun configuredBudgetReachesTheHttpCall() = runBlocking {
        for (seconds in listOf(1, 4, 30)) {
            var observed = 0L
            val factory = Call.Factory { request ->
                object : TestCall(request) {
                    private val timer = Timeout()
                    override fun timeout() = timer
                    override fun execute(): Response {
                        observed = timer.timeoutNanos()
                        return ImmediateCall(request, null).execute()
                    }
                    override fun cancel() = Unit
                    override fun isCanceled() = false
                }
            }
            val choice = policy.copy(resolutionTimeoutSeconds = seconds)
            val result = RemoteRedirectFollower.followCancellable("https://amzn.to/budget", choice, factory)
            assertFalse(result.unavailable)
            assertTrue(observed in TimeUnit.SECONDS.toNanos(seconds - 1L)..TimeUnit.SECONDS.toNanos(seconds.toLong()))
        }
    }

    @Test fun clearDuringResolutionKeepsResultWithoutRefillingCache() = runBlocking {
        val start = "https://amzn.to/in-progress"
        var requests = 0
        val factory = Call.Factory {
            requests++
            if (requests == 1) RemoteRedirectFollower.clearCache()
            ImmediateCall(it, null)
        }
        repeat(3) {
            val result = RemoteRedirectFollower.followCancellable(start, policy, factory)
            assertFalse(result.unavailable)
            assertEquals(start, result.resolvedUrl)
        }
        assertEquals(2, requests)
    }

    @Test fun homepageAndRedirectPermissionsAreIndependent() = runBlocking {
        val url = "https://shop.example/products/item?_pos=1"
        val requests = mutableListOf<String>()
        val factory = Call.Factory {
            requests += it.url.toString()
            ImmediateCall(it, "/welcome")
        }
        RemoteRedirectFollower.followCancellable(url, policy.copy(homepageChecksEnabled = false), factory)
        assertTrue(requests.isEmpty())
        RemoteRedirectFollower.followCancellable(url, policy.copy(followRedirectsEnabled = false), factory)
        assertEquals(listOf("https://shop.example/"), requests)
    }

    @Test fun retryingMetadataNeverSelectsOrFetchesThePage() = runBlocking {
        val post = "https://www.reddit.com/r/example/comments/123/story/"
        val page = "https://example.com/story"
        var current = policy
        val store = object : com.truesight.truesight.shared.CleanerPolicyStore {
            override fun loadPolicy() = current
            override fun savePolicy(policy: CleanerPolicy) {
                current = policy
            }
        }
        val requests = mutableListOf<String>()
        val choice = LinkedPageChoice(this, store, post, UrlCleaner.CleanedLinkResult(post, 0, 0, metadataFailed = true)) { url, _, _, _ ->
            requests += url
            UrlCleaner.CleanedLinkResult(post, 0, 0, linkedPage = page)
        }
        assertEquals(PageCheck.MetadataFailed, choice.check)
        choice.requestPage()
        kotlinx.coroutines.yield()
        assertEquals(listOf(post), requests)
        assertEquals(page, choice.destination)
        assertEquals(null, choice.selected)
        current = policy.copy(remoteResolutionEnabled = false)
        choice.requestPage()
        kotlinx.coroutines.yield()
        assertEquals(listOf(post), requests)
    }

    @Test fun linkedPageNeedsExplicitSelectionAndUsesSeparateCache() = runBlocking {
        val post = "https://www.reddit.com/r/example/comments/123/story/"
        val page = "https://go.example/article"
        val end = "https://example.com/article?id=42&utm_medium=post"
        val calls = mutableListOf<String>()
        val factory = Call.Factory {
            calls += it.url.toString()
            when {
                it.url.encodedPath.endsWith(".json") -> ImmediateCall(
                    it,
                    null,
                    payload = """[{"data":{"children":[{"kind":"t3","data":{"id":"123","url":"$page"}}]}}]"""
                )
                it.url.host == "go.example" -> ImmediateCall(it, end)
                else -> ImmediateCall(it, null)
            }
        }
        val result = RemoteRedirectFollower.followCancellable(post, policy, factory)
        assertEquals(post, result.resolvedUrl)
        assertEquals(page, result.linkedPage)
        assertEquals(0, result.redirectCount)
        RemoteRedirectFollower.followCancellable(page, policy, factory)
        assertEquals(2, calls.size)
        val linked = RemoteRedirectFollower.followCancellable(page, policy, factory, linkedPage = true)
        assertEquals(listOf(page, "https://example.com/article?id=42"), calls.takeLast(2))
        assertEquals(1, linked.paramsRemoved)
        assertEquals(1, linked.redirectCount)
        assertEquals("https://example.com/article?id=42", UrlCleaner.clean(linked.resolvedUrl, policy))
    }

    private val policy = CleanerPolicy(remoteResolutionEnabled = true)

    @After fun clearCache() {
        RemoteRedirectFollower.invalidateCache()
    }

    @Test fun cancellationClosesTheActiveHttpCall() = runBlocking {
        val started = CountDownLatch(1)
        val cancelled = CountDownLatch(1)
        val factory = Call.Factory { BlockingCall(it, started, cancelled) }
        val job = async(Dispatchers.Default) {
            RemoteRedirectFollower.followCancellable("https://amzn.to/cancel", policy, factory)
        }
        assertTrue(started.await(2, TimeUnit.SECONDS))
        job.cancelAndJoin()
        assertTrue(cancelled.await(1, TimeUnit.SECONDS))
    }

    @Test fun deadlineCancelsTheCallAndPreferencesInvalidateActiveRequests() = runBlocking {
        val started = CountDownLatch(1)
        val cancelled = CountDownLatch(1)
        val factory = Call.Factory { BlockingCall(it, started, cancelled) }
        val job = async(Dispatchers.Default) {
            withTimeoutOrNull(500) {
                RemoteRedirectFollower.followCancellable("https://amzn.to/timeout", policy, factory)
            }
        }
        assertTrue(started.await(2, TimeUnit.SECONDS))
        job.await()
        assertTrue(cancelled.await(1, TimeUnit.SECONDS))

        val secondStarted = CountDownLatch(1)
        val secondCancelled = CountDownLatch(1)
        val second = async(Dispatchers.Default) {
            RemoteRedirectFollower.followCancellable(
                "https://amzn.to/settings",
                policy,
                Call.Factory {
                    BlockingCall(it, secondStarted, secondCancelled)
                }
            )
        }
        assertTrue(secondStarted.await(2, TimeUnit.SECONDS))
        RemoteRedirectFollower.invalidateCache()
        assertTrue(second.await().unavailable)
        assertTrue(secondCancelled.await(1, TimeUnit.SECONDS))
    }

    @Test fun googleShareErrorKeepsLocalLinkAndAllowsRetry() = runBlocking {
        val local = "https://share.google/missing?id=42"
        val requested = mutableListOf<String>()
        val failure = Call.Factory {
            requested += it.url.toString()
            ImmediateCall(it, "https://share.google/error?reason=expired")
        }
        val failed = RemoteRedirectFollower.followCancellable(local, policy, failure)
        assertTrue(failed.unavailable)
        assertEquals(local, failed.resolvedUrl)
        assertEquals(0, failed.redirectCount)
        assertEquals(listOf(local), requested)

        val success = Call.Factory {
            ImmediateCall(it, if (it.url.host == "share.google") "https://example.com/error" else null)
        }
        val retried = RemoteRedirectFollower.followCancellable(local, policy, success)
        assertFalse(retried.unavailable)
        assertEquals("https://example.com/error", retried.resolvedUrl)
        assertEquals(1, retried.redirectCount)
    }

    @Test fun rejectsPrivateRedirectWithoutCreatingASecondCall() = runBlocking {
        val requested = mutableListOf<String>()
        val result = RemoteRedirectFollower.followCancellable(
            "https://amzn.to/private",
            policy,
            Call.Factory {
                requested += it.url.toString()
                ImmediateCall(it, "https://169.254.169.254/metadata")
            }
        )
        assertTrue(result.unavailable)
        assertEquals(listOf("https://amzn.to/private"), requested)
    }

    @Test fun progressTracksEachRequestWithoutQueryOrPathAndSkipsCacheHits() = runBlocking {
        val events = mutableListOf<ResolutionProgress>()
        val factory = Call.Factory {
            val location = when (it.url.host) {
                "share.google.com" -> "https://redirect.example/path?token=private"
                "redirect.example" -> "https://example.com/story"
                else -> null
            }
            ImmediateCall(it, location)
        }
        repeat(2) {
            RemoteRedirectFollower.followCancellable("https://share.google.com/private", policy, factory, onProgress = { events += it })
        }
        assertEquals(
            listOf(
                ResolutionProgress("share.google.com", 0),
                ResolutionProgress("redirect.example", 1),
                ResolutionProgress("example.com", 2)
            ),
            events
        )
    }

    @Test fun reachesTerminalDestinationAndCachesOnlySuccess() = runBlocking {
        var requests = 0
        val factory = Call.Factory {
            requests++
            ImmediateCall(it, if (it.url.host == "amzn.to") "https://example.com/story" else null)
        }
        val first = RemoteRedirectFollower.followCancellable("https://amzn.to/cache", policy, factory)
        val second = RemoteRedirectFollower.followCancellable("https://amzn.to/cache", policy, factory)
        assertEquals("https://example.com/story", first.resolvedUrl)
        assertFalse(first.unavailable)
        assertEquals(first, second)
        assertEquals(2, requests)
        RemoteRedirectFollower.invalidateCache()
        RemoteRedirectFollower.followCancellable("https://amzn.to/cache", policy, factory)
        assertEquals(4, requests)
    }

    @Test fun googleShareFollowsAdDomainAndCleansTheFinalDestination() = runBlocking {
        for (host in listOf("share.google.com", "share.google")) {
            val start = "https://$host/multi-hop"
            val ad = "https://ads.example/click?id=123"
            val intermediate = "https://redirect.example/next"
            val destination = "https://publisher.example/story?utm_source=ad&id=42"
            val redirects = mapOf(start to ad, ad to intermediate, intermediate to destination)
            val requested = mutableListOf<String>()
            val factory = Call.Factory {
                requested += it.url.toString()
                ImmediateCall(it, redirects[it.url.toString()])
            }
            val result = RemoteRedirectFollower.followCancellable(start, policy, factory)
            assertEquals("https://publisher.example/story?id=42", result.resolvedUrl)
            assertEquals(3, result.redirectCount)
            assertFalse(result.unavailable)
            assertEquals(listOf(start, ad, intermediate, result.resolvedUrl), requested)
            assertEquals("https://publisher.example/story?id=42", UrlCleaner.clean(result.resolvedUrl, policy))
            assertEquals(result, RemoteRedirectFollower.followCancellable(start, policy, factory))
            // A destination containing a query must not be retained between resolutions.
            assertEquals(8, requested.size)
        }
    }

    @Test fun rejectsPrivateDestinationAfterAnExternalIntermediate() = runBlocking {
        val start = "https://share.google.com/unsafe-chain"
        val ad = "https://ads.example/click"
        val requested = mutableListOf<String>()
        val result = RemoteRedirectFollower.followCancellable(
            start,
            policy,
            Call.Factory {
                requested += it.url.toString()
                ImmediateCall(it, if (it.url.toString() == start) ad else "https://169.254.169.254/metadata")
            }
        )
        assertTrue(result.unavailable)
        assertEquals(listOf(start, ad), requested)
    }

    @Test fun doesNotCacheFailuresOrBypassAConfiguredProxy() = runBlocking {
        var calls = 0
        val factory = Call.Factory {
            calls++
            ImmediateCall(it, "https://127.0.0.1/private")
        }
        repeat(2) {
            assertTrue(RemoteRedirectFollower.followCancellable("https://amzn.to/retry", policy, factory).unavailable)
        }
        assertEquals(2, calls)
        val previous = java.net.ProxySelector.getDefault()
        try {
            java.net.ProxySelector.setDefault(object : java.net.ProxySelector() {
                override fun select(uri: java.net.URI) = listOf(java.net.Proxy(java.net.Proxy.Type.HTTP, java.net.InetSocketAddress("127.0.0.1", 8080)))
                override fun connectFailed(uri: java.net.URI, sa: java.net.SocketAddress, ioe: IOException) = Unit
            })
            val result = RemoteRedirectFollower.followCancellable("https://amzn.to/proxy", policy, factory)
            assertTrue(result.unavailable)
            assertEquals(2, calls)
        } finally {
            java.net.ProxySelector.setDefault(previous)
        }
    }

    @Test fun preferenceChangeSuppressesRequestsThatHaveNotStarted() = runBlocking {
        val beforeChange = RemoteRedirectFollower.currentGeneration()
        RemoteRedirectFollower.invalidateCache()
        var calls = 0
        val result = RemoteRedirectFollower.followCancellable(
            "https://amzn.to/queued-before-disable",
            policy,
            Call.Factory {
                calls++
                ImmediateCall(it, "https://example.com/story")
            },
            expectedGeneration = beforeChange
        )
        assertTrue(result.unavailable)
        assertEquals(0, calls)
    }

    private abstract class TestCall(private val request: Request) : Call by OkHttpClient().newCall(request) {
        override fun request() = request
        override fun timeout() = Timeout()
        override fun isExecuted() = true
        override fun enqueue(responseCallback: Callback) = error("Not used")
        public override fun clone(): Call = error("Not used")
    }

    private class BlockingCall(
        request: Request,
        private val started: CountDownLatch,
        private val cancelled: CountDownLatch
    ) : TestCall(request) {
        override fun execute(): Response {
            started.countDown()
            try {
                cancelled.await()
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            throw IOException("Cancelled")
        }
        override fun cancel() {
            cancelled.countDown()
        }
        override fun isCanceled() = cancelled.count == 0L
    }

    @Test fun redditKeepsTheCleanPermalinkWhenPostMetadataIsForbidden() = runBlocking {
        val start = "https://www.reddit.com/r/example/s/abc"
        val post = "https://www.reddit.com/r/example/comments/123/story/"
        var lookups = 0
        val factory = Call.Factory {
            when {
                it.url.toString() == start -> ImmediateCall(it, "$post?share_id=abc&utm_source=share", 301)
                it.url.encodedPath.endsWith(".json") -> {
                    lookups++
                    ImmediateCall(it, null, 403)
                }
                else -> ImmediateCall(it, null)
            }
        }
        repeat(2) {
            val result = RemoteRedirectFollower.followCancellable(start, policy, factory)
            assertFalse(result.unavailable)
            assertEquals(1, result.redirectCount)
            assertEquals(post, UrlCleaner.clean(result.resolvedUrl, policy))
        }
        assertEquals(2, lookups)
    }

    @Test fun redditStillReportsFailureWhenTheShortLinkItselfIsForbidden() = runBlocking {
        val start = "https://www.reddit.com/r/example/s/blocked"
        val result = RemoteRedirectFollower.followCancellable(start, policy, Call.Factory { ImmediateCall(it, null, 403) })
        assertTrue(result.unavailable)
        assertEquals(start, result.resolvedUrl)
    }

    private class ImmediateCall(
        request: Request,
        private val location: String?,
        private val status: Int = if (location == null) 200 else 302,
        private val payload: String = "",
        private val mime: String = "application/json"
    ) : TestCall(request) {
        override fun execute(): Response = Response.Builder().request(request()).protocol(Protocol.HTTP_1_1)
            .code(status).message("Response")
            .apply { if (location != null) header("Location", location) }
            .body(payload.toResponseBody(mime.toMediaType())).build()
        override fun cancel() = Unit
        override fun isCanceled() = false
    }

    @Test fun metadataDeadlineKeepsPermalink() = runBlocking {
        val start = "https://www.reddit.com/r/example/s/abc"
        val post = "https://www.reddit.com/r/example/comments/123/story/"
        val started = CountDownLatch(1)
        val factory = Call.Factory {
            when {
                it.url.toString() == start -> ImmediateCall(it, post)
                it.url.encodedPath.endsWith(".json") -> BlockingCall(it, started, CountDownLatch(1))
                else -> ImmediateCall(it, null)
            }
        }
        val result = RemoteRedirectFollower.followCancellable(start, policy, factory, timeoutMs = 500)
        assertEquals(0L, started.count)
        assertEquals(post, result.resolvedUrl)
        assertEquals(1, result.redirectCount)
        assertTrue(result.metadataFailed)
        assertFalse(result.cacheable)
    }

    @Test fun policyChangeWhileResolvingCannotPublishALatePage() = runBlocking {
        var current = policy
        val settings = object : com.truesight.truesight.shared.CleanerPolicyStore {
            override fun loadPolicy() = current
            override fun savePolicy(policy: CleanerPolicy) {
                current = policy
            }
        }
        val post = "https://news.ycombinator.com/item?id=123"
        val target = "https://example.com/story"
        val initial = UrlCleaner.CleanedLinkResult(post, 0, 0, linkedPage = target)
        val result = kotlinx.coroutines.CompletableDeferred<UrlCleaner.CleanedLinkResult>()
        val choice = LinkedPageChoice(this, settings, post, initial) { _, _, _, _ -> result.await() }
        choice.requestPage()
        kotlinx.coroutines.yield()
        assertEquals(PageCheck.Checking, choice.check)
        current = policy.copy(remoteResolutionEnabled = false)
        result.complete(UrlCleaner.CleanedLinkResult(target, 0, 0))
        kotlinx.coroutines.yield()
        assertEquals(null, choice.selected)
        assertEquals(PageCheck.Idle, choice.check)
    }

    @Test fun homepageDeadlineKeepsCleanedRedirect() = runBlocking {
        val start = "https://amzn.to/optional"
        val end = "https://shop.example/product?_pos=2"
        val factory = Call.Factory {
            when (it.url.toString()) {
                start -> ImmediateCall(it, "$end&utm_source=ad")
                end -> ImmediateCall(it, null)
                else -> BlockingCall(it, CountDownLatch(1), CountDownLatch(1))
            }
        }
        val result = RemoteRedirectFollower.followCancellable(start, policy, factory, timeoutMs = 500)
        assertEquals(end, result.resolvedUrl)
        assertEquals(1, result.paramsRemoved)
        assertTrue(result.homepageFailed)
        assertFalse(result.cacheable)
    }

    @Test fun cleansBeforeFollowingNextRedirect() = runBlocking {
        val calls = mutableListOf<String>()
        val start = "https://amzn.to/abc"
        val page = "https://example.com/product?id=5"
        val factory = Call.Factory {
            calls += it.url.toString()
            ImmediateCall(it, if (it.url.toString() == start) "$page&utm_source=ad&tw_adid=42" else null)
        }
        val result = RemoteRedirectFollower.followCancellable(start, policy, factory)
        assertEquals(page, UrlCleaner.clean(result.resolvedUrl, policy))
        assertEquals(listOf(start, page), calls)
    }

    @Test fun oversizePostRemainsRetryable() = runBlocking {
        val post = "https://www.reddit.com/r/example/comments/123/story/"
        val body = """[{"data":{"children":[{"kind":"t3","data":{"id":"123","url":"https://example.com/page"}}]}},{"data":"${"a".repeat(270000)}"}]"""
        val factory = Call.Factory { ImmediateCall(it, null, payload = body) }
        val result = RemoteRedirectFollower.followCancellable(post, policy, factory)
        assertTrue(result.metadataFailed)
        assertFalse(result.cacheable)
    }

    @Test fun rejectsMismatchedRedditPost() = runBlocking {
        val post = "https://www.reddit.com/r/example/comments/123/story/"
        val body = """[{"data":{"children":[{"kind":"t3","data":{"id":"999","url":"https://example.com/unrelated"}}]}}]"""
        val factory = Call.Factory { ImmediateCall(it, null, payload = body) }
        val result = RemoteRedirectFollower.followCancellable(post, policy, factory)
        assertTrue(result.metadataFailed)
        assertEquals(null, result.linkedPage)
    }

    @Test fun rejectsEmbeddedHttpInALaterHop() = runBlocking {
        val start = "https://page.example/link"
        val wrapper = "https://www.google.com/url?q=http%3A%2F%2Fexample.com%2Farticle"
        val calls = mutableListOf<String>()
        val factory = Call.Factory {
            calls += it.url.toString()
            ImmediateCall(it, wrapper)
        }
        val result = RemoteRedirectFollower.followCancellable(start, policy, factory, linkedPage = true)
        assertTrue(result.unavailable)
        assertEquals(listOf(start), calls)
    }

    @Test fun rejectsEmbeddedHttpPage() = runBlocking {
        val post = "https://www.reddit.com/r/example/comments/123/story/"
        val wrapper = "https://www.google.com/url?q=http%3A%2F%2Fexample.com%2Farticle"
        val body = """[{"data":{"children":[{"kind":"t3","data":{"id":"123","url":"$wrapper"}}]}}]"""
        val factory = Call.Factory { ImmediateCall(it, null, payload = body) }
        val lookup = RemoteRedirectFollower.followCancellable(post, policy, factory)
        val target = requireNotNull(lookup.linkedPage)
        val page = UrlCleaner.cleanWithResolvedRedirectsWithStats(target, policy, true) {}
        assertTrue(page.resolutionUnavailable)
    }

    @Test fun privateAndOverBudgetInputsNeverStartResolution() = runBlocking {
        var requests = 0
        val factory = Call.Factory {
            requests++
            ImmediateCall(it, null)
        }
        for (url in listOf(
            "https://share.google.com/link?sig=abc&utm_medium=keep",
            "https://share.google/link?q=".repeat(6) + "https://example.org/story",
            "https://www.reddit.com/comments/123/#access_token=private",
            "https://shop.example/products/shirt?_pos=1&api_key=private",
            "https://amzn.to/long?" + "x".repeat(33000)
        )) {
            val result = RemoteRedirectFollower.followCancellable(url, policy, factory)
            assertEquals(url, result.resolvedUrl)
            assertFalse(result.cacheable)
        }
        assertTrue(RemoteRedirectFollower.followCancellable("https://amzn.to/time", policy, factory, timeoutMs = 0).unavailable)
        assertEquals(0, requests)
    }

    @Test fun queryAndFragmentResultsNeverEnterTheResolutionCache() = runBlocking {
        val start = "https://amzn.to/cache"
        for (tail in listOf("?id=1", "#fragment")) {
            var requests = 0
            val factory = Call.Factory {
                requests++
                ImmediateCall(it, null)
            }
            repeat(2) { RemoteRedirectFollower.followCancellable(start + tail, policy, factory) }
            assertEquals(2, requests)
        }
    }

    @Test fun wrongMetadataTypeIsRetryableAndNeverPublishesAPage() = runBlocking {
        val post = "https://news.ycombinator.com/item?id=42"
        val json = """{"id":42,"type":"story","url":"https://example.org/"}"""
        val factory = Call.Factory { ImmediateCall(it, null, payload = json, mime = "text/html") }
        val result = RemoteRedirectFollower.followCancellable(post, policy, factory)
        assertTrue(result.metadataFailed)
        assertEquals(null, result.linkedPage)
        assertEquals(post, result.resolvedUrl)
    }

    @Test fun signedRedirectStopsBeforeAnotherRequestAndIsNeverCached() = runBlocking {
        val start = "https://share.google/link"
        val signed = "https://Example.org?sig=abc%2Bx&utm_source=keep"
        val calls = mutableListOf<String>()
        val factory = Call.Factory {
            calls += it.url.toString()
            ImmediateCall(it, signed)
        }
        repeat(2) {
            val result = RemoteRedirectFollower.followCancellable(start, policy, factory)
            assertEquals(signed, result.resolvedUrl)
            assertFalse(result.cacheable)
        }
        assertEquals(listOf(start, start), calls)
    }
}
