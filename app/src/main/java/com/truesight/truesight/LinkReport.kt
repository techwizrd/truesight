package com.truesight.truesight

import java.net.URLEncoder

internal data class LinkReportContext(
    val originalUrl: String,
    val cleanedUrl: String,
    val paramsRemoved: Int,
    val redirectsFollowed: Int,
    val resolutionUnavailable: Boolean
)

internal data class LinkReportEnvironment(val appVersion: String?, val androidVersion: String?)

internal fun formatGeneralReport(environment: LinkReportEnvironment): String = """
    What went wrong?

    Steps to reproduce:

    Expected behavior:

    App version: ${environment.appVersion ?: "Unknown"}
    Android version: ${environment.androidVersion ?: "Unknown"}
""".trimIndent()

internal fun formatLinkReport(result: LinkReportContext, environment: LinkReportEnvironment): String = """
    What went wrong?

    Expected behavior:

    Original URL:
    ${result.originalUrl}

    Cleaned URL:
    ${result.cleanedUrl}

    App version: ${environment.appVersion ?: "Unknown"}
    Android version: ${environment.androidVersion ?: "Unknown"}
    Parameters removed: ${result.paramsRemoved}
    Redirects followed: ${result.redirectsFollowed}
    Online checks unavailable: ${result.resolutionUnavailable}
""".trimIndent()

internal data class IssueDraftLink(val url: String, val copyReport: Boolean)

internal const val MAX_ISSUE_URL_LENGTH = 4000
private const val ISSUE_ENDPOINT = "https://github.com/techwizrd/truesight/issues/new"
internal enum class ReportKind(val issueTitle: String) {
    Link("Link cleaning issue"),
    General("Truesight issue")
}

internal fun prepareIssueDraft(body: String, kind: ReportKind = ReportKind.Link): IssueDraftLink {
    fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
    val titleOnly = "$ISSUE_ENDPOINT?title=${encode(kind.issueTitle)}"
    val complete = "$titleOnly&body=${encode(body)}"
    return if (complete.length <= MAX_ISSUE_URL_LENGTH) {
        IssueDraftLink(complete, copyReport = false)
    } else {
        IssueDraftLink(titleOnly, copyReport = true)
    }
}
