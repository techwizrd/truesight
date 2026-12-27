package com.truesight.truesight

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import com.truesight.truesight.shared.UrlCleanerCore

object UrlCleaner {
    data class CleanedLinkResult(
        val cleanedUrl: String,
        val paramsRemoved: Int,
        val redirectsFollowed: Int,
        val resolutionUnavailable: Boolean = false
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
        onProgress: (ResolutionProgress) -> Unit
    ): CleanedLinkResult {
        val networkGeneration = if (policy.remoteResolutionEnabled) RemoteRedirectFollower.currentGeneration() else 0L
        return withContext(Dispatchers.IO) {
            val local = UrlCleanerCore.cleanWithStats(url, policy)
            if (!policy.remoteResolutionEnabled) {
                return@withContext CleanedLinkResult(local.cleanedUrl, local.paramsRemoved, 0)
            }
            val followed = withTimeoutOrNull(RemoteRedirectFollower.totalTimeoutMs) {
                RemoteRedirectFollower.followCancellable(local.cleanedUrl, policy, expectedGeneration = networkGeneration, onProgress = onProgress)
            } ?: RemoteRedirectFollower.RedirectFollowResult(local.cleanedUrl, 0, unavailable = true)
            val final = UrlCleanerCore.cleanWithDetectedSoftware(followed.resolvedUrl, policy, followed.detectedSoftware)
            CleanedLinkResult(
                cleanedUrl = final.cleanedUrl,
                paramsRemoved = local.paramsRemoved + final.paramsRemoved,
                redirectsFollowed = followed.redirectCount,
                resolutionUnavailable = followed.unavailable
            )
        }
    }
}
