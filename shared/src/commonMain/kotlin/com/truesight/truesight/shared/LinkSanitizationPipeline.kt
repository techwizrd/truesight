package com.truesight.truesight.shared

internal object LinkSanitizationPipeline {
    fun run(
        inputUrl: String,
        policy: CleanerPolicy,
        resolveRedirect: (String) -> String,
        detectedSoftware: Set<SiteSoftware> = emptySet(),
        onParamsRemoved: (Int) -> Unit = {}
    ): String {
        if (UrlGuard.preserve(inputUrl) || inputUrl.isBlank()) {
            return inputUrl
        }

        val trimmedInput = inputUrl.trim()
        val normalizedInput = normalize(trimmedInput)
        val parsedInput = UrlPartsParser.parse(normalizedInput)
        val sourceHost = parsedInput?.host
        val shouldResolveRedirect = sourceHost?.let(policy::isRedirectEnabledForHost) ?: true

        val unwrapped = RedirectUnwrapper.unwrapBounded(normalizedInput, parsedInput, policy) ?: return inputUrl
        if (unwrapped != normalizedInput && UrlGuard.preserve(unwrapped)) return unwrapped
        val followed = if (shouldResolveRedirect) resolveRedirect(unwrapped) else unwrapped
        if (followed != unwrapped && UrlGuard.preserve(followed)) return followed
        val parsedFollowed = if (followed == normalizedInput) parsedInput else UrlPartsParser.parse(followed)
        val unwrappedFollowed = RedirectUnwrapper.unwrapBounded(followed, parsedFollowed, policy) ?: return followed
        if (unwrappedFollowed != followed && UrlGuard.preserve(unwrappedFollowed)) return unwrappedFollowed
        val finalParts = if (unwrappedFollowed == followed) parsedFollowed else UrlPartsParser.parse(unwrappedFollowed)
        val stripped = finalParts?.let { parsedFinalUrl ->
            TrackingParamStripper.strip(parsedFinalUrl, policy, detectedSoftware)
        } ?: TrackingParamStripper.strip(unwrappedFollowed, policy)

        val beforeQuery = finalParts?.rawQuery
        val afterQuery = UrlPartsParser.parse(stripped)?.rawQuery
        fun count(query: String?): Int = query?.split('&')?.count { it.isNotEmpty() } ?: 0
        onParamsRemoved((count(beforeQuery) - count(afterQuery)).coerceAtLeast(0))
        return stripped
    }

    private fun normalize(url: String): String {
        return url.trim().replace("&amp;", "&")
    }
}
