package com.truesight.truesight

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel

/** Report drafts live only in process memory, including across activity recreation. */
internal class LinkReportViewModel : ViewModel() {
    private var initial: String? = null
    private var links = emptyList<String>()
    val edited get() = body != initial
    val hasLinks get() = links.any { body?.contains(it) == true }

    var removalCount by mutableStateOf(0)
        private set
    var linksRemoved by mutableStateOf(false)
        private set

    fun removeLinks() {
        val current = body ?: return
        if (!hasLinks) return
        edit(links.fold(current) { text, url -> text.replace(url, "") })
        removalCount++
        linksRemoved = !hasLinks
    }

    var body by mutableStateOf<String?>(null)
        private set
    var navigationFailed by mutableStateOf(false)
        private set

    var kind by mutableStateOf(ReportKind.Link)
        private set

    fun openGeneral(environment: LinkReportEnvironment) {
        start(ReportKind.General, formatGeneralReport(environment), emptyList())
    }

    fun open(result: LinkReportContext, environment: LinkReportEnvironment) {
        val urls = listOf(result.originalUrl, result.cleanedUrl).filter { it.isNotBlank() }.sortedByDescending { it.length }
        start(ReportKind.Link, formatLinkReport(result, environment), urls)
    }

    private fun start(reportKind: ReportKind, template: String, urls: List<String>) {
        kind = reportKind
        links = urls
        initial = template
        linksRemoved = false
        body = initial
        navigationFailed = false
    }

    fun edit(value: String) {
        body = value
        if (linksRemoved && hasLinks) linksRemoved = false
        navigationFailed = false
    }

    fun failedToOpen() {
        navigationFailed = true
    }

    fun dismiss() {
        initial = null
        links = emptyList()
        linksRemoved = false
        body = null
        navigationFailed = false
    }
}
