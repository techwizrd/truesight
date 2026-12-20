package com.truesight.truesight

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel

/** Report drafts live only in process memory, including across activity recreation. */
internal class LinkReportViewModel : ViewModel() {
    var body by mutableStateOf<String?>(null)
        private set
    var navigationFailed by mutableStateOf(false)
        private set

    fun open(result: LinkReportContext, environment: LinkReportEnvironment) {
        body = formatLinkReport(result, environment)
        navigationFailed = false
    }

    fun edit(value: String) {
        body = value
        navigationFailed = false
    }

    fun failedToOpen() {
        navigationFailed = true
    }

    fun dismiss() {
        body = null
        navigationFailed = false
    }
}
