package com.truesight.truesight

import com.truesight.truesight.shared.SiteSoftware
import com.truesight.truesight.shared.UrlCleanerCore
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SiteSoftwareDetectionTest {
    private val policy = CleanerPolicy(remoteResolutionEnabled = true)
    private val html = "<script>Shopify.shop='store.myshopify.com';Shopify.theme={};</script>"
    private val url = "https://shop.example/products/shirt?_pos=1&variant=123"

    @After fun reset() {
        RemoteRedirectFollower.invalidateCache()
        RemoteRedirectFollower.cacheTimeNanos = System::nanoTime
    }

    @Test fun durationAndClearApplyToBothCaches() = runBlocking {
        var now = 0L
        RemoteRedirectFollower.cacheTimeNanos = { now }
        val requests = mutableListOf<Request>()
        val factory = factory(requests) { response(it, html) }
        val short = "https://amzn.to/expiry"
        suspend fun resolveBoth(minutes: Int) {
            val choice = policy.copy(cacheMinutes = minutes)
            RemoteRedirectFollower.followCancellable(short, choice, factory)
            val site = RemoteRedirectFollower.followCancellable(url, choice, factory)
            assertEquals(setOf(SiteSoftware.SHOPIFY), site.detectedSoftware)
        }
        for (minutes in listOf(1, 10, 60)) {
            RemoteRedirectFollower.clearCache()
            requests.clear()
            resolveBoth(minutes)
            now += TimeUnit.MINUTES.toNanos(minutes.toLong()) - 1
            resolveBoth(minutes)
            assertEquals(2, requests.size)
            now++
            resolveBoth(minutes)
            assertEquals(4, requests.size)
            RemoteRedirectFollower.clearCache()
            resolveBoth(minutes)
            assertEquals(6, requests.size)
        }
        requests.clear()
        repeat(2) { resolveBoth(0) }
        assertEquals(4, requests.size)
    }

    @Test fun homepageRequestDropsSharedPathQueryAndCredentialsAndCachesByOrigin() = runBlocking {
        val requests = mutableListOf<Request>()
        val factory = factory(requests) { response(it, html) }
        val first = RemoteRedirectFollower.followCancellable(url, policy, factory)
        assertEquals(setOf(SiteSoftware.SHOPIFY), first.detectedSoftware)
        assertEquals(0, first.redirectCount)
        assertEquals(listOf("https://shop.example/"), requests.map { it.url.toString() })
        assertNull(requests.single().header("Cookie"))
        assertNull(requests.single().header("Authorization"))
        assertNull(requests.single().header("Referer"))
        assertEquals("https://shop.example/products/shirt?variant=123", UrlCleanerCore.cleanWithDetectedSoftware(first.resolvedUrl, policy, first.detectedSoftware).cleanedUrl)
        RemoteRedirectFollower.followCancellable(url.replace("shirt", "other"), policy, factory)
        assertEquals(1, requests.size)
        RemoteRedirectFollower.invalidateCache()
        RemoteRedirectFollower.followCancellable(url, policy, factory)
        assertEquals(2, requests.size)
    }

    @Test fun onlyRelevantSafeOnlineUrlsTriggerRequests() = runBlocking {
        val requests = mutableListOf<Request>()
        val factory = factory(requests) { response(it, html) }
        listOf(
            "https://shop.example/products/shirt?variant=1",
            "$url&sig=secret",
            "http://shop.example/products/shirt?_pos=1",
            "https://127.0.0.1/products/shirt?_pos=1",
            "https://user:password@shop.example/products/shirt?_pos=1",
            "https://store.myshopify.com/products/shirt?_pos=1",
            "https://shop.example/subscribe?r=x"
        ).forEach { RemoteRedirectFollower.followCancellable(it, policy, factory) }
        RemoteRedirectFollower.followCancellable(url, CleanerPolicy(), factory)
        assertTrue(requests.isEmpty())
    }

    @Test fun sameOriginRedirectAllowedOnceWithoutLinkRedirectCount() = runBlocking {
        val requests = mutableListOf<Request>()
        val result = RemoteRedirectFollower.followCancellable(
            url,
            policy,
            factory(requests) {
                if (requests.size == 1) response(it, "", 302, "/home?tracking=x") else response(it, html)
            }
        )
        assertEquals(listOf("https://shop.example/", "https://shop.example/home"), requests.map { it.url.toString() })
        assertEquals(setOf(SiteSoftware.SHOPIFY), result.detectedSoftware)
        assertEquals(url, result.resolvedUrl)
        assertEquals(0, result.redirectCount)
    }

    @Test fun rejectsCrossOriginRedirectsLoopsAndBadResponsesWithoutCachingFailures() = runBlocking {
        listOf("https://other.example/", "https://127.0.0.1/", "http://shop.example/", "https://shop.example:444/", "/loop").forEach { location ->
            RemoteRedirectFollower.invalidateCache()
            val requests = mutableListOf<Request>()
            val result = RemoteRedirectFollower.followCancellable(url, policy, factory(requests) { response(it, "", 302, location) })
            assertTrue(result.unavailable)
            assertEquals(url, result.resolvedUrl)
            assertTrue(result.detectedSoftware.isEmpty())
            assertEquals(if (location == "/loop") 2 else 1, requests.size)
        }
        listOf(responseType("application/json"), responseType("text/html", 503), responseType("text/html", body = "x".repeat(256 * 1024 + 1))).forEach { reply ->
            RemoteRedirectFollower.invalidateCache()
            val requests = mutableListOf<Request>()
            val factory = factory(requests, reply)
            repeat(2) { assertTrue(RemoteRedirectFollower.followCancellable(url, policy, factory).unavailable) }
            assertEquals(2, requests.size)
        }
    }

    @Test fun cachesUnknownAndExpiresBothOriginAndUrlEntries() = runBlocking {
        var now = 0L
        RemoteRedirectFollower.cacheTimeNanos = { now }
        val requests = mutableListOf<Request>()
        val factory = factory(requests) { response(it, "<html>Unknown</html>") }
        val first = RemoteRedirectFollower.followCancellable(url, policy, factory)
        assertFalse(first.unavailable)
        assertTrue(first.detectedSoftware.isEmpty())
        RemoteRedirectFollower.followCancellable(url.replace("shirt", "other"), policy, factory)
        assertEquals(1, requests.size)
        now = TimeUnit.MINUTES.toNanos(11)
        RemoteRedirectFollower.followCancellable(url, policy, factory)
        assertEquals(2, requests.size)
    }

    @Test fun detectionFailurePreservesResolvedDestination() = runBlocking {
        val requests = mutableListOf<Request>()
        val result = RemoteRedirectFollower.followCancellable(
            "https://amzn.to/example",
            policy,
            factory(requests) {
                when (it.url.toString()) {
                    "https://amzn.to/example" -> response(it, "", 302, url)
                    url -> response(it, "")
                    else -> throw IOException("Offline")
                }
            }
        )
        assertEquals(url, result.resolvedUrl)
        assertEquals(1, result.redirectCount)
        assertTrue(result.unavailable)
        assertEquals(listOf("https://amzn.to/example", url, "https://shop.example/"), requests.map { it.url.toString() })
    }

    @Test fun cancellationDeadlineAndInvalidationCancelHomepageCalls() = runBlocking {
        repeat(3) { mode ->
            val started = CountDownLatch(1)
            val cancelled = CountDownLatch(1)
            val factory = Call.Factory { request ->
                object : FakeCall(request) {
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
                }
            }
            val job = async(Dispatchers.Default) {
                if (mode == 1) {
                    withTimeoutOrNull(500) { RemoteRedirectFollower.followCancellable(url, policy, factory) }
                } else {
                    RemoteRedirectFollower.followCancellable(url, policy, factory)
                }
            }
            assertTrue(started.await(2, TimeUnit.SECONDS))
            when (mode) {
                0 -> job.cancelAndJoin()
                1 -> assertNull(job.await())
                else -> {
                    RemoteRedirectFollower.invalidateCache()
                    assertTrue(job.await()!!.unavailable)
                }
            }
            assertTrue(cancelled.await(1, TimeUnit.SECONDS))
        }
    }

    @Test fun largeHomepagesUseOnlyTheBoundedPrefix() = runBlocking {
        val requests = mutableListOf<Request>()
        val factory = factory(requests) { response(it, html + "x".repeat(512 * 1024)) }
        assertEquals(setOf(SiteSoftware.SHOPIFY), RemoteRedirectFollower.followCancellable(url, policy, factory).detectedSoftware)
        RemoteRedirectFollower.invalidateCache()
        val lateMarkers = factory(requests) { response(it, "x".repeat(256 * 1024) + html) }
        val result = RemoteRedirectFollower.followCancellable(url, policy, lateMarkers)
        assertTrue(result.detectedSoftware.isEmpty())
        assertTrue(result.unavailable)
    }

    @Test fun urlCacheCannotExtendTheHomepageEvidenceLifetime() = runBlocking {
        var now = 0L
        RemoteRedirectFollower.cacheTimeNanos = { now }
        val requests = mutableListOf<Request>()
        val factory = factory(requests) { response(it, html) }
        RemoteRedirectFollower.followCancellable(url, policy, factory)
        now = TimeUnit.MINUTES.toNanos(9)
        val other = url.replace("shirt", "other")
        RemoteRedirectFollower.followCancellable(other, policy, factory)
        assertEquals(1, requests.size)
        now = TimeUnit.MINUTES.toNanos(11)
        RemoteRedirectFollower.followCancellable(other, policy, factory)
        assertEquals(2, requests.size)
    }

    private fun responseType(type: String, code: Int = 200, body: String = html): (Request) -> Response = {
        response(it, body, code, type = type)
    }

    private fun factory(requests: MutableList<Request>, reply: (Request) -> Response): Call.Factory = Call.Factory { request ->
        requests += request
        object : FakeCall(request) {
            override fun execute() = reply(request)
        }
    }

    private fun response(request: Request, body: String, code: Int = 200, location: String? = null, type: String = "text/html"): Response {
        val builder = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("Test")
            .body(body.toResponseBody(type.toMediaType()))
        if (location != null) builder.header("Location", location)
        return builder.build()
    }

    private abstract class FakeCall(private val request: Request) : Call by OkHttpClient().newCall(request) {
        override fun request() = request
        override fun timeout() = Timeout()
        override fun cancel() = Unit
        override fun enqueue(responseCallback: Callback) = error("Unused")
        public override fun clone(): Call = error("Unused")
    }
}
