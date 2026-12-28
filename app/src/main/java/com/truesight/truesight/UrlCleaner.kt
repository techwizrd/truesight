package com.truesight.truesight

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.truesight.truesight.shared.UrlCleanerCore
import com.truesight.truesight.shared.UrlGuard

object UrlCleaner {
    data class CleanedLinkResult(
        val cleanedUrl: String,
        val paramsRemoved: Int,
        val redirectsFollowed: Int,
        val resolutionUnavailable: Boolean = false,
        val linkedPage: String? = null,
        val metadataFailed: Boolean = false,
        val homepageFailed: Boolean = false
    )

    fun clean(url: String): String {
        return com.truesight.truesight.shared.UrlCleanerCore.clean(url)
    }

    fun clean(url: String, resolveRedirect: (String) -> String): String {
        return com.truesight.truesight.shared.UrlCleanerCore.clean(url, resolveRedirect)
    }

    fun clean(url: String, policy: CleanerPolicy): String {
        return com.truesight.truesight.shared.UrlCleanerCore.clean(url, policy)
    }

    fun clean(url: String, policy: CleanerPolicy, resolveRedirect: (String) -> String): String {
        return com.truesight.truesight.shared.UrlCleanerCore.clean(url, policy, resolveRedirect)
    }

    suspend fun cleanWithResolvedRedirects(url: String): String {
        return cleanWithResolvedRedirects(url, CleanerPolicy())
    }

    suspend fun cleanWithResolvedRedirects(url: String, policy: CleanerPolicy): String {
        return cleanWithResolvedRedirectsWithStats(url, policy).cleanedUrl
    }

    suspend fun cleanWithResolvedRedirectsWithStats(url: String, policy: CleanerPolicy): CleanedLinkResult = cleanWithResolvedRedirectsWithStats(url, policy) {}

    internal suspend fun cleanWithResolvedRedirectsWithStats(
        url: String,
        policy: CleanerPolicy,
        linkedPage: Boolean = false,
        onProgress: (ResolutionProgress) -> Unit
    ): CleanedLinkResult {
        val started = System.nanoTime()
        val networkGeneration = if (policy.remoteResolutionEnabled) RemoteRedirectFollower.currentGeneration() else 0L
        return withContext(Dispatchers.IO) {
            val local = UrlCleanerCore.cleanWithStats(url, policy)
            if (!policy.remoteResolutionEnabled || UrlGuard.localOnly(local.cleanedUrl, policy)) {
                return@withContext CleanedLinkResult(local.cleanedUrl, local.paramsRemoved, 0)
            }
            if (linkedPage && NetworkDestinationPolicy.parse(local.cleanedUrl) == null) {
                return@withContext CleanedLinkResult(url, 0, 0, resolutionUnavailable = true)
            }
            val followed = RemoteRedirectFollower.followCancellable(
                local.cleanedUrl,
                policy,
                expectedGeneration = networkGeneration,
                timeoutMs = policy.resolutionTimeoutMs - TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started),
                linkedPage = linkedPage,
                onProgress = onProgress
            )
            val final = UrlCleanerCore.cleanWithDetectedSoftware(followed.resolvedUrl, policy, followed.detectedSoftware)
            if (linkedPage && NetworkDestinationPolicy.parse(final.cleanedUrl) == null) {
                return@withContext CleanedLinkResult(url, 0, 0, resolutionUnavailable = true)
            }
            CleanedLinkResult(
                cleanedUrl = final.cleanedUrl,
                paramsRemoved = local.paramsRemoved + followed.paramsRemoved + final.paramsRemoved,
                homepageFailed = followed.homepageFailed,
                redirectsFollowed = followed.redirectCount,
                resolutionUnavailable = followed.unavailable,
                linkedPage = followed.linkedPage,
                metadataFailed = followed.metadataFailed
            )
        }
    }
}
