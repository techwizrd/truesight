package com.truesight.truesight.shared

object TrackingParamStripper {
    fun strip(url: String): String = strip(url, CleanerPolicy())

    fun strip(url: String, policy: CleanerPolicy): String {
        val parts = UrlPartsParser.parse(url) ?: return trimEmptyFragment(url)
        return strip(parts, policy)
    }

    internal fun strip(
        parts: UrlParts,
        policy: CleanerPolicy,
        detectedSoftware: Set<SiteSoftware> = emptySet()
    ): String {
        if (parts.isSigned()) return parts.build()
        val rawQuery = parts.rawQuery ?: return trimEmptyFragment(parts.build())
        if (!policy.isStripEnabledForHost(parts.host)) return trimEmptyFragment(parts.build())
        val parameters = rawQuery.split('&').filter { it.isNotEmpty() }
        val query = parameters.groupBy(
            { decodeUrlValue(it.substringBefore('=')).lowercase() },
            { decodeUrlValue(it.substringAfter('=', "")) }
        )
        val context = TrackingContext(parts, policy, detectedSoftware + SiteSoftwareProfiles.fromHost(parts.host), query)
        val cleanedQuery = parameters.filterNot {
            TrackingProfiles.shouldStrip(decodeUrlValue(it.substringBefore('=')).lowercase(), context)
        }.joinToString("&").ifEmpty { null }
        return trimEmptyFragment(parts.build(rawQueryOverride = cleanedQuery))
    }

    private fun trimEmptyFragment(url: String): String = if (url.endsWith("#")) url.dropLast(1) else url
}
