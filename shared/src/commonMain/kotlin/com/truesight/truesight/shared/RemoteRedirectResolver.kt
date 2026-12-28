package com.truesight.truesight.shared

object RemoteRedirectResolver {
    enum class LogLevel { DEBUG, WARN }

    data class FollowResult(
        val resolvedUrl: String,
        val redirectCount: Int,
        val linkedPage: String? = null,
        val metadataFailed: Boolean = false,
        val paramsRemoved: Int = 0,
        val rejectedDestination: Boolean = false
    )

    fun interface RedirectNetworkClient {
        fun fetchRedirectLocation(url: String): String?
    }

    fun interface BodyFetcher {
        fun fetchBody(url: String): String?
    }

    fun followIfNeeded(
        url: String,
        policy: CleanerPolicy,
        networkClient: RedirectNetworkClient,
        bodyFetcher: BodyFetcher,
        logger: (level: LogLevel, message: String, error: Throwable?) -> Unit = { _, _, _ -> }
    ): String {
        return followWithResult(url, policy, networkClient, bodyFetcher, logger).resolvedUrl
    }

    fun followWithResult(
        url: String,
        policy: CleanerPolicy,
        networkClient: RedirectNetworkClient,
        bodyFetcher: BodyFetcher,
        logger: (level: LogLevel, message: String, error: Throwable?) -> Unit = { _, _, _ -> },
        beforeMetadata: (FollowResult) -> Unit = {}
    ): FollowResult {
        if (!policy.remoteResolutionEnabled || UrlGuard.localOnly(url, policy) || !isSafeRemoteUrl(url)) return FollowResult(url, 0)
        val host = UrlPartsParser.parse(url)?.host ?: return FollowResult(url, 0)
        val lookup = if (policy.canFindPageForHost(host)) PostLookup.from(url) else null
        if (lookup != null) {
            beforeMetadata(FollowResult(url, 0))
            return lookupPost(url, lookup, bodyFetcher)
        }
        val result = if (policy.canFollowRedirects && shouldFollow(url, policy)) {
            followRedirectChain(url, policy, networkClient, logger)
        } else {
            FollowResult(url, 0)
        }
        if (!policy.canFindPages || !policy.redditPagesEnabled || UrlGuard.localOnly(result.resolvedUrl, policy)) return result
        return resolveRedditDestination(result, bodyFetcher, beforeMetadata)
    }

    private fun lookupPost(url: String, lookup: PostLookup, fetcher: BodyFetcher): FollowResult {
        val body = fetcher.fetchBody(lookup.endpoint) ?: return FollowResult(url, 0, metadataFailed = true)
        return try {
            FollowResult(url, 0, lookup.destination(body)?.takeIf(::isSafeRemoteUrl))
        } catch (_: IllegalArgumentException) {
            FollowResult(url, 0, metadataFailed = true)
        }
    }

    /** Only for an external page explicitly selected by the user. Never discover nested posts. */
    fun followLinkedPage(url: String, policy: CleanerPolicy, networkClient: RedirectNetworkClient): FollowResult {
        val host = UrlPartsParser.parse(url)?.host ?: return FollowResult(url, 0)
        if (UrlGuard.localOnly(url, policy) || !policy.canFollowRedirects || !policy.isRedirectEnabledForHost(host) || !isSafeRemoteUrl(url)) {
            return FollowResult(url, 0)
        }
        return followRedirectChain(url, policy, networkClient) { _, _, _ -> }
    }

    private fun isSafeRemoteUrl(url: String): Boolean = UrlGuard.httpsHost(url) != null

    private fun shouldFollow(url: String, policy: CleanerPolicy): Boolean {
        val host = UrlPartsParser.parse(url)?.host ?: return false
        if (!policy.isRedirectEnabledForHost(host)) {
            return false
        }

        return DomainMatchers.isGoogleShareHost(host) ||
            DomainMatchers.isRedditHost(host) ||
            host == "amzn.to" ||
            host == "a.co"
    }

    private fun followRedirectChain(
        url: String,
        policy: CleanerPolicy,
        networkClient: RedirectNetworkClient,
        logger: (level: LogLevel, message: String, error: Throwable?) -> Unit
    ): FollowResult {
        var result = FollowResult(url, 0)
        val visited = mutableSetOf<String>()
        repeat(policy.networkRedirectDepth.coerceIn(CleanerPolicy.redirectDepthRange)) { hop ->
            val current = result.resolvedUrl
            if (!visited.add(current.substringBefore('#')) || UrlGuard.localOnly(current, policy)) return result
            val host = UrlPartsParser.parse(current)?.host ?: return result
            if (!policy.isRedirectEnabledForHost(host)) return result
            val location = networkClient.fetchRedirectLocation(current) ?: return result
            if (!UrlGuard.withinLimits(location)) return result.copy(rejectedDestination = true)
            val raw = resolveLocation(current, location)
            if (!isSafeRemoteUrl(raw)) return result
            val next = UrlCleanerCore.cleanWithStats(raw, policy)
            if (!isSafeRemoteUrl(next.cleanedUrl)) return result.copy(rejectedDestination = true)
            val target = next.cleanedUrl.substringBefore('#')
            val cycle = target in visited && target != current.substringBefore('#')
            if (next.cleanedUrl == current || cycle) return result
            logger(LogLevel.DEBUG, "Followed redirect ${hop + 1}", null)
            result = FollowResult(next.cleanedUrl, hop + 1, paramsRemoved = result.paramsRemoved + next.paramsRemoved)
        }
        return result
    }

    private fun resolveLocation(baseUrl: String, location: String): String {
        if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(location)) return location
        val absolute = UrlPartsParser.parse(location)
        if (absolute != null) {
            return location
        }

        val base = UrlPartsParser.parse(baseUrl) ?: return baseUrl
        return when {
            location.startsWith("//") -> "${base.scheme}:$location"
            location.startsWith("#") -> {
                base.copy(rawFragment = location.removePrefix("#")).build()
            }
            location.startsWith("?") -> {
                base.copy(
                    rawQuery = location.removePrefix("?"),
                    rawFragment = null
                ).build()
            }
            else -> resolveRelativeLocation(base, location)
        }
    }

    private fun resolveRelativeLocation(base: UrlParts, location: String): String {
        val fragment = location.substringAfter('#', "").takeIf { '#' in location }
        val withoutFragment = location.substringBefore('#')

        val hasQuery = '?' in withoutFragment
        val query = withoutFragment.substringAfter('?', "").takeIf { hasQuery }
        val relativePath = withoutFragment.substringBefore('?')

        val mergedPath = if (relativePath.startsWith('/')) {
            normalizePath(relativePath)
        } else {
            val baseDirectory = base.path.substringBeforeLast('/', "")
            val prefix = if (baseDirectory.isBlank()) "/" else "$baseDirectory/"
            normalizePath(prefix + relativePath)
        }

        return base.copy(
            path = mergedPath,
            rawQuery = query,
            rawFragment = fragment
        ).build()
    }

    private fun normalizePath(path: String): String {
        val trailingSlash = path.endsWith('/')
        val segments = mutableListOf<String>()

        path.split('/').forEach { segment ->
            when (segment) {
                "", "." -> Unit
                ".." -> if (segments.isNotEmpty()) segments.removeAt(segments.lastIndex)
                else -> segments += segment
            }
        }

        val normalized = "/${segments.joinToString("/")}"
        return if (trailingSlash && normalized != "/") "$normalized/" else normalized
    }

    private val postId = Regex("/comments/([a-zA-Z0-9]+)(?:/|[.]json$|$)")

    private fun resolveRedditDestination(
        result: FollowResult,
        bodyFetcher: BodyFetcher,
        beforeMetadata: (FollowResult) -> Unit
    ): FollowResult {
        val parts = UrlPartsParser.parse(result.resolvedUrl) ?: return result
        if (!DomainMatchers.isRedditHost(parts.host) || parts.isProtected()) return result
        val id = postId.find(parts.path)?.groupValues?.get(1) ?: return result
        beforeMetadata(result)
        val body = bodyFetcher.fetchBody(buildRedditJsonUrl(parts))
        val post = body?.let(RedditPostDataParser::parseFirstPostData)
        if (post == null || !id.equals(post.id, ignoreCase = true)) return result.copy(metadataFailed = true)
        if (post.isSelf || post.postHint == "self") return result
        return result.copy(linkedPage = post.destinationUrl?.takeIf { isSafeRemoteUrl(it) && isExternalRedditDestination(it) })
    }

    private fun isExternalRedditDestination(destination: String): Boolean {
        val parts = UrlPartsParser.parse(destination) ?: return false
        val host = parts.host

        if (DomainMatchers.isRedditHost(host)) {
            return false
        }

        if (host == "redditmedia.com" || host.endsWith(".redditmedia.com")) {
            return false
        }

        if (host == "preview.redd.it" || host == "i.redd.it" || host == "v.redd.it") {
            return false
        }

        return true
    }

    private fun buildRedditJsonUrl(parts: UrlParts): String {
        val pathWithJson = if (parts.path.endsWith(".json")) {
            parts.path
        } else {
            "${parts.path.trimEnd('/')}.json"
        }

        return UrlParts(
            scheme = parts.scheme,
            authority = parts.authority,
            host = parts.host,
            path = pathWithJson,
            rawQuery = "raw_json=1&limit=0&depth=1",
            rawFragment = null
        ).build()
    }
}
