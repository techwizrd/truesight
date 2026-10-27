package com.truesight.truesight.shared

internal object LinkSanitizationPipeline {
    fun run(
        inputUrl: String,
        policy: CleanerPolicy,
        resolveRedirect: (String) -> String,
        detectedSoftware: Set<SiteSoftware> = emptySet(),
        onParamsRemoved: (Int) -> Unit = {}
    ): String {
        if (inputUrl.isBlank()) {
            return inputUrl
        }

        val trimmedInput = inputUrl.trim()
        if (UrlPartsParser.parse(trimmedInput)?.isSigned() == true) return trimmedInput
        val normalizedInput = normalize(trimmedInput)
        val parsedInput = UrlPartsParser.parse(normalizedInput)
        if (parsedInput?.isSigned() == true) return normalizedInput
        val sourceHost = parsedInput?.host
        val shouldResolveRedirect = sourceHost?.let(policy::isRedirectEnabledForHost) ?: true

        val unwrapped = RedirectUnwrapper.unwrap(normalizedInput, parsedInput, policy)
        val followed = if (shouldResolveRedirect) resolveRedirect(unwrapped) else unwrapped
        val parsedFollowed = UrlPartsParser.parse(followed)
        val unwrappedFollowed = RedirectUnwrapper.unwrap(followed, parsedFollowed, policy)
        val stripped = UrlPartsParser.parse(unwrappedFollowed)?.let { parsedFinalUrl ->
            TrackingParamStripper.strip(parsedFinalUrl, policy, detectedSoftware)
        } ?: TrackingParamStripper.strip(unwrappedFollowed, policy)

        val beforeQuery = UrlPartsParser.parse(unwrappedFollowed)?.rawQuery
        val afterQuery = UrlPartsParser.parse(stripped)?.rawQuery
        fun count(query: String?): Int = query?.split('&')?.count { it.isNotEmpty() } ?: 0
        onParamsRemoved((count(beforeQuery) - count(afterQuery)).coerceAtLeast(0))
        return stripped
    }

    private fun normalize(url: String): String {
        return url.trim().replace("&amp;", "&")
    }
}
