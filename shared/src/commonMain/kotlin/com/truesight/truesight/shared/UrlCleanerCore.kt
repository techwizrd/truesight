package com.truesight.truesight.shared

object UrlCleanerCore {
    data class CleanResult(val cleanedUrl: String, val paramsRemoved: Int)

    fun cleanWithStats(
        url: String,
        policy: CleanerPolicy = CleanerPolicy(),
        resolveRedirect: (String) -> String = { it }
    ): CleanResult {
        var removed = 0
        val cleaned = LinkSanitizationPipeline.run(url, policy, resolveRedirect) { removed = it }
        return CleanResult(cleaned, removed)
    }

    /** Applies platform-supplied evidence only to this URL, without performing network requests. */
    fun cleanWithDetectedSoftware(
        url: String,
        policy: CleanerPolicy,
        detectedSoftware: Set<SiteSoftware>
    ): CleanResult {
        var removed = 0
        val cleaned = LinkSanitizationPipeline.run(url, policy, { it }, detectedSoftware) { removed = it }
        return CleanResult(cleaned, removed)
    }

    fun clean(url: String): String {
        return clean(url, CleanerPolicy()) { it }
    }

    fun clean(url: String, resolveRedirect: (String) -> String): String {
        return clean(url, CleanerPolicy(), resolveRedirect)
    }

    fun clean(url: String, policy: CleanerPolicy): String {
        return clean(url, policy) { it }
    }

    fun clean(url: String, policy: CleanerPolicy, resolveRedirect: (String) -> String): String {
        return LinkSanitizationPipeline.run(
            inputUrl = url,
            policy = policy,
            resolveRedirect = resolveRedirect
        )
    }
}
