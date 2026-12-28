package com.truesight.truesight

import com.truesight.truesight.shared.PostJson
import com.truesight.truesight.shared.UrlGuard
import com.truesight.truesight.shared.RedirectFollower
import com.truesight.truesight.shared.RemoteRedirectResolver
import com.truesight.truesight.shared.SiteSoftware
import com.truesight.truesight.shared.SiteSoftwareProfiles
import com.truesight.truesight.shared.UrlCleanerCore
import java.io.IOException
import java.io.InputStream
import java.io.ByteArrayOutputStream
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

internal val CleanerPolicy.resolutionTimeoutMs: Long
    get() = TimeUnit.SECONDS.toMillis(resolutionTimeoutSeconds.coerceIn(CleanerPolicy.timeoutRange).toLong())

private val CleanerPolicy.cacheNanos: Long
    get() = TimeUnit.MINUTES.toNanos(cacheMinutes.coerceIn(CleanerPolicy.cacheRange).toLong())

internal data class ResolutionProgress(val host: String, val redirects: Int, val homepage: Boolean = false, val metadata: Boolean = false)

/** No persistent URL storage, cookies, credentials, proxy routing, or URL logging. */
object RemoteRedirectFollower : RedirectFollower {
    private const val cacheCapacity = 128
    internal var cacheTimeNanos: () -> Long = System::nanoTime
    private val lock = Any()
    private var generation = 0L
    private var cacheGeneration = 0L
    private val sessions = mutableSetOf<ResolutionSession>()
    private data class CacheKey(val url: String, val policy: CleanerPolicy, val linkedPage: Boolean)
    private val cache = object : LinkedHashMap<CacheKey, CacheEntry>(cacheCapacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<CacheKey, CacheEntry>?): Boolean = size > cacheCapacity
    }
    private val softwareCache = object : LinkedHashMap<SoftwareKey, SoftwareCacheEntry>(cacheCapacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<SoftwareKey, SoftwareCacheEntry>?): Boolean = size > cacheCapacity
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
        internal val cacheable get() = !unavailable && !metadataFailed && canRetain(resolvedUrl) && linkedPage?.let(::canRetain) != false
    }

    override fun follow(url: String, policy: CleanerPolicy): String = followWithResult(url, policy).resolvedUrl

    fun followIfNeeded(url: String, policy: CleanerPolicy = CleanerPolicy()): String = follow(url, policy)

    fun followWithResult(url: String, policy: CleanerPolicy): RedirectFollowResult = resolve(url, policy, ResolutionSession(policy))

    internal suspend fun followCancellable(
        url: String,
        policy: CleanerPolicy,
        callFactory: Call.Factory = client,
        expectedGeneration: Long = currentGeneration(),
        linkedPage: Boolean = false,
        timeoutMs: Long = policy.resolutionTimeoutMs,
        onProgress: (ResolutionProgress) -> Unit = {}
    ): RedirectFollowResult {
        val budget = TimeUnit.MILLISECONDS.toNanos(timeoutMs.coerceIn(0L, policy.resolutionTimeoutMs))
        val deadline = System.nanoTime() + budget
        val session = ResolutionSession(policy, callFactory, expectedGeneration, onProgress, linkedPage, deadline)
        return withTimeoutOrNull(TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())) { awaitResolution(url, policy, session) }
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

    /** Keep the active result, but prevent work started before the clear from refilling either cache. */
    internal fun clearCache() = synchronized(lock) {
        cacheGeneration++
        cache.clear()
        softwareCache.clear()
    }

    fun invalidateCache() {
        val active = synchronized(lock) {
            generation += 1
            clearCache()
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

    private fun canRetain(url: String) = '?' !in url && '#' !in url && !UrlGuard.preserve(url)

    private fun resolve(url: String, policy: CleanerPolicy, session: ResolutionSession): RedirectFollowResult {
        if (!policy.remoteResolutionEnabled || UrlGuard.localOnly(url, policy)) return RedirectFollowResult(url, 0)
        val key = CacheKey(url, policy, session.linkedPage)
        synchronized(lock) {
            if (session.generation != generation || session.cancelled) {
                return RedirectFollowResult(url, 0, unavailable = true)
            }
            val now = cacheTimeNanos()
            cache.entries.removeAll { it.value.expiresAt <= now }
            softwareCache.entries.removeAll { it.value.expiresAt <= now }
            if (session.retention > 0) cache[key]?.let { return it.result }
            sessions.add(session)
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
                cacheResult(key, completed, session, detection.first)
            }
        } catch (_: IOException) {
            RedirectFollowResult(url, 0, unavailable = true)
        } finally {
            session.cancel()
            synchronized(lock) { sessions.remove(session) }
        }
    }

    private fun cacheResult(key: CacheKey, result: RedirectFollowResult, session: ResolutionSession, evidence: SoftwareCacheEntry?) {
        if (!result.cacheable || !canRetain(key.url)) return
        synchronized(lock) {
            if (!session.canStore) return
            val expiresAt = cacheTimeNanos() + session.retention
            cache[key] = CacheEntry(result, minOf(expiresAt, evidence?.expiresAt ?: expiresAt))
        }
    }

    private fun needsHomepage(url: String, policy: CleanerPolicy) = policy.canCheckHomepages && SiteSoftwareProfiles.needsDetection(url, policy) && !UrlGuard.localOnly(url, policy)

    private fun detectSoftware(session: ResolutionSession, url: String, followRedirects: Boolean): SoftwareCacheEntry {
        val target = NetworkDestinationPolicy.parse(url) ?: throw IOException("Unsafe destination")
        val homepage = target.newBuilder().encodedPath("/").query(null).fragment(null).build()
        val key = SoftwareKey(homepage.toString(), session.retention, followRedirects)
        synchronized(lock) {
            if (session.retention > 0) softwareCache[key]?.takeIf { it.expiresAt > cacheTimeNanos() }?.let { return it }
        }
        val software = HomepageSoftwareDetector.detect(homepage, followRedirects) { session.request(it, homepage = true) }
        val entry = SoftwareCacheEntry(software, cacheTimeNanos() + session.retention)
        synchronized(lock) {
            if (session.generation != generation || session.cancelled) throw IOException("Detection cancelled")
            if (session.canStore) softwareCache[key] = entry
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
                checkedLocation(response) ?: throw IOException("Invalid redirect destination")
            } else {
                if (!response.isSuccessful) throw IOException("Resolution unavailable")
                null
            }
        }
    }

    private fun checkedLocation(response: okhttp3.Response): String? {
        val location = response.header("Location")?.takeIf(UrlGuard::withinLimits) ?: return null
        val next = response.request.url.resolve(location) ?: return null
        // Validate absolute URLs before normalization so the two parsers must agree.
        val absolute = location.startsWith("https://", ignoreCase = true)
        val target = if (absolute) location else next.toString()
        if (NetworkDestinationPolicy.parse(target) != next || isShareError(next)) return null
        return if (UrlGuard.preserve(target)) target else next.toString()
    }

    private fun fetchBody(session: ResolutionSession, url: String): String {
        return session.request(url, body = true).use { response ->
            if (!response.isSuccessful) throw IOException("Body unavailable")
            val type = response.body.contentType()
            val json = type?.type == "application" && (type.subtype == "json" || type.subtype.endsWith("+json"))
            if (!json) throw IOException("Expected JSON metadata")
            response.body.byteStream().use { readBodyWithLimit(it) }
        }
    }

    private data class SoftwareKey(val origin: String, val retention: Long, val followRedirects: Boolean)
    private data class SoftwareCacheEntry(val software: Set<SiteSoftware>, val expiresAt: Long)

    private val redirectCodes = setOf(301, 302, 303, 307, 308)
    private data class CacheEntry(val result: RedirectFollowResult, val expiresAt: Long)

    private class ResolutionSession(
        policy: CleanerPolicy,
        private val callFactory: Call.Factory = client,
        val generation: Long = currentGeneration(),
        private val onProgress: (ResolutionProgress) -> Unit = {},
        val linkedPage: Boolean = false,
        private val deadline: Long = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(policy.resolutionTimeoutMs)
    ) {
        val retention = policy.cacheNanos
        val cacheRevision = synchronized(lock) { cacheGeneration }
        val canStore get() = retention > 0 && cacheRevision == cacheGeneration && !cancelled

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

        @Volatile var cancelled = false
            private set
        private var call: Call? = null

        @Synchronized fun cancel() {
            cancelled = true
            call?.cancel()
        }

        fun request(url: String, homepage: Boolean = false, body: Boolean = false): okhttp3.Response {
            if (UrlGuard.preserve(url)) throw IOException("Protected destination")
            val target = NetworkDestinationPolicy.parse(url) ?: throw IOException("Unsafe destination")
            checkActive(deadline - System.nanoTime())
            if (body) onProgress(ResolutionProgress(target.host, 0, metadata = true))
            if (!body) {
                onProgress(ResolutionProgress(target.host, nextHop, homepage))
                if (!homepage) nextHop++
            }
            requireDirectRoute(target.toUri())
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

        private fun requireDirectRoute(url: URI) {
            val proxies = ProxySelector.getDefault()?.select(url).orEmpty()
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

    /** Count decompressed bytes before decoding. Reject partial or invalid UTF-8 documents. */
    internal fun readBodyWithLimit(inputStream: InputStream, maxBytes: Int = PostJson.maxBytes): String {
        require(maxBytes > 0)
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (output.size() < maxBytes) {
            val read = inputStream.read(buffer, 0, minOf(buffer.size, maxBytes - output.size()))
            if (read == -1) break
            output.write(buffer, 0, read)
        }
        if (inputStream.read() != -1) throw IOException("Incomplete post metadata")
        return try {
            output.toByteArray().decodeToString(throwOnInvalidSequence = true)
        } catch (error: java.nio.charset.CharacterCodingException) {
            throw IOException("Invalid post encoding", error)
        }
    }
}
