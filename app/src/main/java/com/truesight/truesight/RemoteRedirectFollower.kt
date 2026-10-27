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
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request

/** No persistent URL storage, cookies, credentials, proxy routing, or URL logging. */
object RemoteRedirectFollower : RedirectFollower {
    private const val maxBodyChars = 256_000
    private const val cacheCapacity = 128
    internal const val totalTimeoutMs = 4000L
    internal var cacheTimeNanos: () -> Long = System::nanoTime
    private val lock = Any()
    private var generation = 0L
    private val sessions = mutableSetOf<ResolutionSession>()
    private val cache = object : LinkedHashMap<Pair<String, CleanerPolicy>, CacheEntry>(cacheCapacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<String, CleanerPolicy>, CacheEntry>?): Boolean = size > cacheCapacity
    }
    private val softwareCache = object : LinkedHashMap<String, SoftwareCacheEntry>(cacheCapacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SoftwareCacheEntry>?): Boolean =
            size > cacheCapacity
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
        val detectedSoftware: Set<SiteSoftware> = emptySet()
    )

    override fun follow(url: String, policy: CleanerPolicy): String = followWithResult(url, policy).resolvedUrl

    fun followIfNeeded(url: String, policy: CleanerPolicy = CleanerPolicy()): String = follow(url, policy)

    fun followWithResult(url: String, policy: CleanerPolicy): RedirectFollowResult = resolve(url, policy, ResolutionSession())

    internal suspend fun followCancellable(
        url: String,
        policy: CleanerPolicy,
        callFactory: Call.Factory = client,
        expectedGeneration: Long = currentGeneration()
    ): RedirectFollowResult = suspendCancellableCoroutine { continuation ->
        val session = ResolutionSession(callFactory, expectedGeneration)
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

    private fun resolve(url: String, policy: CleanerPolicy, session: ResolutionSession): RedirectFollowResult {
        if (!policy.remoteResolutionEnabled) return RedirectFollowResult(url, 0)
        val key = url to policy
        val startGeneration = synchronized(lock) {
            if (session.generation != generation || session.cancelled) {
                return RedirectFollowResult(url, 0, unavailable = true)
            }
            cache[key]?.takeIf { it.expiresAt > cacheTimeNanos() }?.let { return it.result }
            sessions.add(session)
            generation
        }
        return try {
            val resolved = RemoteRedirectResolver.followWithResult(
                url,
                policy,
                RemoteRedirectResolver.RedirectNetworkClient { fetchLocation(session, it) },
                RemoteRedirectResolver.BodyFetcher { fetchBody(session, it) }
            )
            val candidate = UrlCleanerCore.clean(resolved.resolvedUrl, policy)
            val detection = if (SiteSoftwareProfiles.needsDetection(candidate, policy)) {
                try {
                    detectSoftware(session, candidate) to false
                } catch (_: IOException) {
                    emptySet<SiteSoftware>() to true
                }
            } else emptySet<SiteSoftware>() to false
            RedirectFollowResult(
                resolved.resolvedUrl,
                resolved.redirectCount,
                unavailable = detection.second,
                detectedSoftware = detection.first
            ).also { result ->
                synchronized(lock) {
                    if (generation == startGeneration && !session.cancelled && !result.unavailable) {
                        cache[key] = CacheEntry(result, cacheTimeNanos() + TimeUnit.MINUTES.toNanos(10))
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

    private fun detectSoftware(session: ResolutionSession, url: String): Set<SiteSoftware> {
        val target = NetworkDestinationPolicy.parse(url) ?: throw IOException("Unsafe destination")
        val homepage = target.newBuilder().encodedPath("/").query(null).fragment(null).build()
        val key = homepage.toString()
        synchronized(lock) {
            softwareCache[key]?.takeIf { it.expiresAt > cacheTimeNanos() }?.let { return it.software }
        }
        var requestUrl = homepage
        repeat(2) { attempt ->
            session.request(requestUrl.toString()).use { response ->
                if (response.code in redirectCodes) {
                    val next = response.header("Location")?.let { response.request.url.resolve(it) }
                        ?: throw IOException("Invalid homepage redirect")
                    if (attempt != 0 || next.scheme != homepage.scheme || next.host != homepage.host ||
                        next.port != homepage.port || NetworkDestinationPolicy.parse(next.toString()) == null) {
                        throw IOException("Unsupported homepage redirect")
                    }
                    // A homepage redirect must not introduce tracking queries or credentials.
                    requestUrl = next.newBuilder().query(null).fragment(null).build()
                } else {
                    if (!response.isSuccessful) throw IOException("Homepage unavailable")
                    val type = response.body.contentType()
                    if (type?.type != "text" || type.subtype != "html") throw IOException("Expected HTML")
                    val bytes = response.body.byteStream().use { input ->
                        val content = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(4096)
                        while (true) {
                            val read = input.read(buffer, 0, minOf(buffer.size, maxHomepageBytes + 1 - content.size()))
                            if (read == -1) break
                            content.write(buffer, 0, read)
                            if (content.size() > maxHomepageBytes) throw IOException("Homepage too large")
                        }
                        content.toByteArray()
                    }
                    val software = SiteSoftwareProfiles.detect(String(bytes, type.charset(Charsets.UTF_8) ?: Charsets.UTF_8))
                    synchronized(lock) {
                        if (session.generation == generation && !session.cancelled) {
                            softwareCache[key] = SoftwareCacheEntry(
                                software,
                                cacheTimeNanos() + TimeUnit.MINUTES.toNanos(10)
                            )
                        }
                    }
                    return software
                }
            }
        }
        throw IOException("Homepage redirect limit")
    }

    private fun fetchLocation(session: ResolutionSession, url: String): String? {
        return session.request(url).use { response ->
            if (response.code in redirectCodes) {
                val next = response.header("Location")?.let { response.request.url.resolve(it) }
                if (next == null || NetworkDestinationPolicy.parse(next.toString()) == null) {
                    throw IOException("Unsafe redirect")
                }
                next.toString()
            } else {
                if (!response.isSuccessful) throw IOException("Resolution unavailable")
                null
            }
        }
    }

    private fun fetchBody(session: ResolutionSession, url: String): String {
        return session.request(url).use { response ->
            if (!response.isSuccessful) throw IOException("Body unavailable")
            response.body.byteStream().use { readBodyWithLimit(it) }
        }
    }

    private const val maxHomepageBytes = 256 * 1024
    private data class SoftwareCacheEntry(val software: Set<SiteSoftware>, val expiresAt: Long)

    private val redirectCodes = setOf(301, 302, 303, 307, 308)
    private data class CacheEntry(val result: RedirectFollowResult, val expiresAt: Long)

    private class ResolutionSession(
        private val callFactory: Call.Factory = client,
        val generation: Long = currentGeneration()
    ) {
        private val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(totalTimeoutMs)

        @Volatile var cancelled = false
            private set
        private var call: Call? = null

        @Synchronized fun cancel() {
            cancelled = true
            call?.cancel()
        }

        fun request(url: String): okhttp3.Response {
            val target = NetworkDestinationPolicy.parse(url) ?: throw IOException("Unsafe destination")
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
            content.toString()
        }
    }
}
