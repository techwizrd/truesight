package com.truesight.truesight

import java.net.URI
import java.net.URLDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkReportTest {
    @Test
    fun generalReportClearsLinkDataAndUsesItsOwnDraftTitle() {
        val model = LinkReportViewModel()
        val environment = LinkReportEnvironment("1.0", "16")
        val link = LinkReportContext("https://example.com/?secret", "https://example.com/", 1, 0, false)
        model.open(link, environment)
        model.removeLinks()
        model.openGeneral(environment)
        val body = requireNotNull(model.body)
        assertFalse(model.hasLinks || model.linksRemoved || model.edited)
        assertFalse(body.contains("example.com") || body.contains("URL") || body.contains("Parameters removed"))
        assertTrue(body.contains("App version: 1.0") && body.contains("Android version: 16"))
        model.edit("Edited & reviewed")
        val draft = prepareIssueDraft(requireNotNull(model.body), model.kind)
        assertEquals("title=Truesight+issue&body=Edited+%26+reviewed", URI(draft.url).rawQuery)
        val long = prepareIssueDraft("x".repeat(5000), model.kind)
        assertTrue(long.copyReport)
        assertEquals("title=Truesight+issue", URI(long.url).rawQuery)
        model.dismiss()
        model.open(link, environment)
        assertEquals(ReportKind.Link, model.kind)
        assertTrue(model.hasLinks)
    }

    @Test
    fun removingLinksPreservesEditsAndClearsOverlappingUrls() {
        val model = LinkReportViewModel()
        model.open(LinkReportContext("https://example.com/?utm_source=ad", "https://example.com/", 1, 0, false), LinkReportEnvironment(null, "16"))
        model.edit("My notes\n" + model.body)
        model.removeLinks()
        assertTrue(model.edited)
        assertTrue(model.body!!.startsWith("My notes"))
        assertFalse(model.body!!.contains("example.com"))
        assertFalse(model.body!!.contains("utm_source"))
        assertFalse(model.hasLinks)
        assertTrue(model.linksRemoved)
        model.edit(model.body + "https://example.com/")
        assertFalse(model.linksRemoved)
        assertTrue(model.hasLinks)
        model.removeLinks()
        model.dismiss()
        assertFalse(model.linksRemoved)
        assertFalse(model.edited)
    }

    @Test
    fun reportContainsOriginalCleanedAndOutcomeWithoutDroppingUrlBytes() {
        val result = LinkReportContext("https://example.com/?utm_source=ad&x=a%2Bb#fragment", "https://example.com/?x=a%2Bb#fragment", 1, 2, true)
        val body = formatLinkReport(result, LinkReportEnvironment("0.1.1 (2)", "16 (API 36)"))
        assertTrue(body.contains(result.originalUrl))
        assertTrue(body.contains(result.cleanedUrl))
        assertTrue(body.contains("Parameters removed: 1"))
        assertTrue(body.contains("Redirects followed: 2"))
        assertTrue(body.contains("Online checks unavailable: true"))
        assertTrue(body.contains("App version: 0.1.1 (2)"))
        assertTrue(body.contains("Android version: 16 (API 36)"))
        assertTrue(body.contains("What went wrong?"))
    }

    @Test
    fun missingMetadataAndUnchangedLinksStillProduceReport() {
        val url = "https://example.com/"
        val body = formatLinkReport(LinkReportContext(url, url, 0, 0, false), LinkReportEnvironment(null, null))
        assertTrue(body.contains("App version: Unknown"))
        assertTrue(body.contains("Android version: Unknown"))
        assertTrue(body.contains("Parameters removed: 0"))
        assertEquals(2, Regex(Regex.escape(url)).findAll(body).count())
    }

    @Test
    fun issueDraftEncodesEditedBodyExactlyOnceAndUsesOnlyFixedRepository() {
        val body = "Edited: https://example.com/?x=a%2Bb&title=other#section\nUnicode: café 東京 + = ? &"
        val draft = prepareIssueDraft(body)
        assertFalse(draft.copyReport)
        val uri = URI(draft.url)
        assertEquals("https", uri.scheme)
        assertEquals("github.com", uri.host)
        assertEquals("/techwizrd/truesight/issues/new", uri.path)
        val query = uri.rawQuery.split('&').associate {
            it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8")
        }
        assertEquals(setOf("title", "body"), query.keys)
        assertEquals("Link cleaning issue", query["title"])
        assertEquals(body, query["body"])
    }

    @Test
    fun limitIncludesEntireEncodedUrlAndFallbackNeverIncludesPartialBody() {
        val overhead = prepareIssueDraft("").url.length
        val atLimit = prepareIssueDraft("a".repeat(MAX_ISSUE_URL_LENGTH - overhead))
        assertEquals(MAX_ISSUE_URL_LENGTH, atLimit.url.length)
        assertFalse(atLimit.copyReport)
        val tooLong = prepareIssueDraft("a".repeat(MAX_ISSUE_URL_LENGTH - overhead + 1))
        assertTrue(tooLong.copyReport)
        assertFalse(tooLong.url.contains("body="))
        assertTrue(tooLong.url.contains("title="))
        assertTrue(prepareIssueDraft("東京".repeat(500)).copyReport)
    }

    @Test
    fun editedDraftAndNavigationFailureRemainAvailableUntilDismissed() {
        val model = LinkReportViewModel()
        model.open(LinkReportContext("https://example.com/?ad=1", "https://example.com/", 1, 0, true), LinkReportEnvironment(null, null))
        model.edit("Reviewed and redacted")
        model.failedToOpen()
        assertEquals("Reviewed and redacted", model.body)
        assertTrue(model.navigationFailed)
        model.edit("Retry this report")
        assertFalse(model.navigationFailed)
        model.dismiss()
        assertEquals(null, model.body)
        assertFalse(model.navigationFailed)
    }
}
