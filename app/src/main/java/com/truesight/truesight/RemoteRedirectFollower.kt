package com.truesight.truesight

import com.truesight.truesight.shared.RedirectFollower
import com.truesight.truesight.shared.RemoteRedirectResolver
import com.truesight.truesight.shared.SiteSoftware
import com.truesight.truesight.shared.SiteSoftwareProfiles
import com.truesight.truesight.shared.UrlCleanerCore
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.net.ProxySelector
import java.net.Proxy
import java.util.LinkedHashMap
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request

internal data class ResolutionProgress(val host: String, val redirects: Int, val homepage: Boolean = false, val metadata: Boolean = false)

/** No persistent URL storage, cookies, credentials, proxy routing, or URL logging. */
object RemoteRedirectFollower : RedirectFollower {
    private const val maxBodyChars = 256_000
    private const val cacheCapacity = 128
    internal const val totalTimeoutMs = 4000L
    internal var cacheTimeNanos: () -> Long = System::nanoTime
    private val lock = Any()
    private var generation = 0L
    private val sessions = mutableSetOf<ResolutionSession>()
    private data class CacheKey(val url: String, val policy: CleanerPolicy, val linkedPage: Boolean)
    private val cache = object : LinkedHashMap<CacheKey, CacheEntry>(cacheCapacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<CacheKey, CacheEntry>?): Boolean = size > cacheCapacity
    }
    private val softwareCache = object : LinkedHashMap<String, SoftwareCacheEntry>(cacheCapacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SoftwareCacheEntry>?): Boolean = size > cacheCapacity
    }
    private val executor = ThreadPoolExecutor(
        4,
        4,
        0L,
        TimeUnit.MILLISECONDS,
        ArrayBlockingQueue(16),
        { task -> Thread(task, "truesight-resolver").apply { isDaemon = true } }
    )
    private val client by lazy {
        OkHttpClient.Builder()
            .dns(NetworkDestinationPolicy.dns())
            .proxy(Proxy.NO_PROXY)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .connectTimeout(1800L, TimeUnit.MILLISECONDS)
            .readTimeout(1800L, TimeUnit.MILLISECONDS)
            .build()
    }

    data class RedirectFollowResult(
        val resolvedUrl: String,
        val redirectCount: Int,
        val unavailable: Boolean = false,
        val detectedSoftware: Set<SiteSoftware> = emptySet(),
        val linkedPage: String? = null,
        val paramsRemoved: Int = 0,
        val homepageFailed: Boolean = false,
        val metadataFailed: Boolean = false
    ) {
        internal val cacheable get() = !unavailable && !metadataFailed
    }

    override fun follow(url: String, policy: CleanerPolicy): String = followWithResult(url, policy).resolvedUrl

    fun followIfNeeded(url: String, policy: CleanerPolicy = CleanerPolicy()): String = follow(url, policy)

    fun followWithResult(url: String, policy: CleanerPolicy): RedirectFollowResult = resolve(url, policy, ResolutionSession())

    internal suspend fun followCancellable(
        url: String,
        policy: CleanerPolicy,
        callFactory: Call.Factory = client,
        expectedGeneration: Long = currentGeneration(),
        linkedPage: Boolean = false,
        timeoutMs: Long = totalTimeoutMs,
        onProgress: (ResolutionProgress) -> Unit = {}
    ): RedirectFollowResult {
        val session = ResolutionSession(callFactory, expectedGeneration, onProgress, linkedPage)
        return withTimeoutOrNull(timeoutMs) { awaitResolution(url, policy, session) }
            ?: session.fallback ?: RedirectFollowResult(url, 0, unavailable = true)
    }

    private suspend fun awaitResolution(url: String, policy: CleanerPolicy, session: ResolutionSession): RedirectFollowResult = suspendCancellableCoroutine { continuation ->
        try {
            val future = executor.submit {
                val result = resolve(url, policy, session)
                if (continuation.isActive) continuation.resume(result)
            }
            continuation.invokeOnCancellation {
                session.cancel()
                future.cancel(true)
                executor.purge()
            }
        } catch (_: RejectedExecutionException) {
            continuation.resume(RedirectFollowResult(url, 0, unavailable = true))
        }
    }

    internal fun currentGeneration(): Long = synchronized(lock) { generation }

    fun invalidateCache() {
        val active = synchronized(lock) {
            generation += 1
            cache.clear()
            softwareCache.clear()
            sessions.toList()
        }
        active.forEach { it.cancel() }
    }

    private fun resolveTarget(url: String, policy: CleanerPolicy, session: ResolutionSession): RemoteRedirectResolver.FollowResult {
        val network = RemoteRedirectResolver.RedirectNetworkClient { fetchLocation(session, it) }
        return if (session.linkedPage) {
            RemoteRedirectResolver.followLinkedPage(url, policy, network)
        } else {
            RemoteRedirectResolver.followWithResult(url, policy, network, session::fetchPostMetadata, beforeMetadata = session::beforeMetadata)
        }
    }

    private fun resolve(url: String, policy: CleanerPolicy, session: ResolutionSession): RedirectFollowResult {
        if (!policy.remoteResolutionEnabled) return RedirectFollowResult(url, 0)
        val key = CacheKey(url, policy, session.linkedPage)
        val startGeneration = synchronized(lock) {
            if (session.generation != generation || session.cancelled) {
                return RedirectFollowResult(url, 0, unavailable = true)
            }
            cache[key]?.takeIf { it.expiresAt > cacheTimeNanos() }?.let { return it.result }
            sessions.add(session)
            generation
        }
        return try {
            val resolved = resolveTarget(url, policy, session)
            if (resolved.rejectedDestination) throw IOException("Invalid embedded redirect")
            val candidate = UrlCleanerCore.clean(resolved.resolvedUrl, policy)
            val result = RedirectFollowResult(
                resolved.resolvedUrl,
                resolved.redirectCount,
                paramsRemoved = resolved.paramsRemoved,
                linkedPage = resolved.linkedPage?.takeIf { NetworkDestinationPolicy.parse(it) != null },
                metadataFailed = resolved.metadataFailed
            )
            val detection = if (needsHomepage(candidate, policy)) {
                session.fallback = result.copy(unavailable = true, homepageFailed = true)
                try {
                    detectSoftware(session, candidate, policy.canFollowRedirects) to false
                } catch (_: IOException) {
                    null to true
                }
            } else {
                null to false
            }
            result.copy(
                unavailable = detection.second,
                homepageFailed = detection.second,
                detectedSoftware = detection.first?.software.orEmpty()
            ).also { completed ->
                synchronized(lock) {
                    if (generation == startGeneration && !session.cancelled && completed.cacheable) {
                        val expiresAt = cacheTimeNanos() + TimeUnit.MINUTES.toNanos(10)
                        cache[key] = CacheEntry(completed, minOf(expiresAt, detection.first?.expiresAt ?: expiresAt))
                    }
                }
            }
        } catch (_: IOException) {
            RedirectFollowResult(url, 0, unavailable = true)
        } finally {
            session.cancel()
            synchronized(lock) { sessions.remove(session) }
        }
    }

    private fun needsHomepage(url: String, policy: CleanerPolicy) = policy.canCheckHomepages && SiteSoftwareProfiles.needsDetection(url, policy)

    private fun detectSoftware(session: ResolutionSession, url: String, followRedirects: Boolean): SoftwareCacheEntry {
        val target = NetworkDestinationPolicy.parse(url) ?: throw IOException("Unsafe destination")
        val homepage = target.newBuilder().encodedPath("/").query(null).fragment(null).build()
        val key = homepage.toString()
        synchronized(lock) {
            softwareCache[key]?.takeIf { it.expiresAt > cacheTimeNanos() }?.let { return it }
        }
        val software = HomepageSoftwareDetector.detect(homepage, followRedirects) { session.request(it, homepage = true) }
        val entry = SoftwareCacheEntry(software, cacheTimeNanos() + TimeUnit.MINUTES.toNanos(10))
        synchronized(lock) {
            if (session.generation != generation || session.cancelled) throw IOException("Detection cancelled")
            softwareCache[key] = entry
        }
        return entry
    }

    // Google serves a successful HTTP response for invalid share links.
    // Reject only its error endpoint, before fetching or caching the page.
    private fun isShareError(url: okhttp3.HttpUrl): Boolean {
        val googleShare = url.host == "share.google" || url.host == "share.google.com"
        return googleShare && url.encodedPath.trimEnd('/') == "/error"
    }

    private fun fetchLocation(session: ResolutionSession, url: String): String? {
        return session.request(url).use { response ->
            if (response.code in redirectCodes) {
                val next = response.header("Location")?.let { response.request.url.resolve(it) }
                if (next == null || NetworkDestinationPolicy.parse(next.toString()) == null || isShareError(next)) {
                    throw IOException("Invalid redirect destination")
                }
                next.toString()
            } else {
                if (!response.isSuccessful) throw IOException("Resolution unavailable")
                null
            }
        }
    }

    private fun fetchBody(session: ResolutionSession, url: String): String {
        return session.request(url, body = true).use { response ->
            if (!response.isSuccessful) throw IOException("Body unavailable")
            response.body.byteStream().use { readBodyWithLimit(it) }
        }
    }

    private data class SoftwareCacheEntry(val software: Set<SiteSoftware>, val expiresAt: Long)

    private val redirectCodes = setOf(301, 302, 303, 307, 308)
    private data class CacheEntry(val result: RedirectFollowResult, val expiresAt: Long)

    private class ResolutionSession(
        private val callFactory: Call.Factory = client,
        val generation: Long = currentGeneration(),
        private val onProgress: (ResolutionProgress) -> Unit = {},
        val linkedPage: Boolean = false
    ) {
        // Publish the last usable result before optional I/O, including for coroutine timeouts.
        @Volatile var fallback: RedirectFollowResult? = null

        fun beforeMetadata(post: RemoteRedirectResolver.FollowResult) {
            fallback = RedirectFollowResult(post.resolvedUrl, post.redirectCount, paramsRemoved = post.paramsRemoved, metadataFailed = true)
        }

        fun fetchPostMetadata(url: String): String? = try {
            fetchBody(this, url)
        } catch (error: IOException) {
            if (cancelled) throw error
            null
        }

        private var nextHop = 0
        private val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(totalTimeoutMs)

        @Volatile var cancelled = false
            private set
        private var call: Call? = null

        @Synchronized fun cancel() {
            cancelled = true
            call?.cancel()
        }

        fun request(url: String, homepage: Boolean = false, body: Boolean = false): okhttp3.Response {
            val target = NetworkDestinationPolicy.parse(url) ?: throw IOException("Unsafe destination")
            checkActive(deadline - System.nanoTime())
            if (body) onProgress(ResolutionProgress(target.host, 0, metadata = true))
            if (!body) {
                onProgress(ResolutionProgress(target.host, nextHop, homepage))
                if (!homepage) nextHop++
            }
            requireDirectRoute(target.toString())
            val remaining = deadline - System.nanoTime()
            checkActive(remaining)
            val nextCall = callFactory.newCall(Request.Builder().url(target).header("User-Agent", "Truesight/0.1").build())
            nextCall.timeout().timeout(remaining, TimeUnit.NANOSECONDS)
            synchronized(this) {
                checkActive(remaining)
                call = nextCall
            }
            return nextCall.execute()
        }

        private fun requireDirectRoute(url: String) {
            val proxies = ProxySelector.getDefault()?.select(URI(url)).orEmpty()
            if (proxies.any { it.type() != Proxy.Type.DIRECT }) {
                // Do not silently bypass a user proxy, or let a proxy bypass destination DNS checks.
                throw IOException("Proxy resolution is not supported")
            }
        }

        private fun checkActive(remaining: Long) {
            if (cancelled || remaining <= 0L || Thread.currentThread().isInterrupted) {
                throw IOException("Resolution cancelled or deadline exceeded")
            }
        }
    }

    internal fun readBodyWithLimit(inputStream: InputStream, maxChars: Int = maxBodyChars): String {
        require(maxChars > 0) { "maxChars must be greater than zero" }
        return inputStream.bufferedReader().use { reader ->
            val content = StringBuilder(minOf(4096, maxChars))
            val buffer = CharArray(2048)
            while (content.length < maxChars) {
                val charsRead = reader.read(buffer, 0, minOf(buffer.size, maxChars - content.length))
                if (charsRead == -1) break
                content.append(buffer, 0, charsRead)
            }
            if (reader.read() != -1) throw IOException("Incomplete post metadata")
            content.toString()
        }
    }
}
