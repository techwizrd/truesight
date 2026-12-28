package com.truesight.truesight.shared

object TrackingParamStripper {
    private class Parameter(val raw: String) {
        val key = decodeUrlValue(raw.substringBefore('=')).lowercase()
        val value = decodeUrlValue(raw.substringAfter('=', ""))
    }

    fun strip(url: String): String = strip(url, CleanerPolicy())

    fun strip(url: String, policy: CleanerPolicy): String {
        if (UrlGuard.preserve(url)) return url
        val parts = UrlPartsParser.parse(url) ?: return trimEmptyFragment(url)
        return strip(parts, policy)
    }

    internal fun strip(
        parts: UrlParts,
        policy: CleanerPolicy,
        detectedSoftware: Set<SiteSoftware> = emptySet()
    ): String {
        if (parts.isProtected()) return parts.build()
        val rawQuery = parts.rawQuery ?: return trimEmptyFragment(parts.build())
        if (!policy.isStripEnabledForHost(parts.host)) return trimEmptyFragment(parts.build())
        val parameters = rawQuery.split('&').filter { it.isNotEmpty() }.map(::Parameter)
        val query = parameters.groupBy({ it.key }, { it.value })
        val context = TrackingContext(parts, policy, detectedSoftware + SiteSoftwareProfiles.fromHost(parts.host), query)
        val cleanedQuery = parameters.filterNot {
            TrackingProfiles.shouldStrip(it.key, it.value, context)
        }.joinToString("&") { it.raw }.ifEmpty { null }
        return trimEmptyFragment(parts.build(rawQueryOverride = cleanedQuery))
    }

    private fun trimEmptyFragment(url: String): String = if (url.endsWith("#")) url.dropLast(1) else url
}
