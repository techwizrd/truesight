package com.truesight.truesight

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.truesight.truesight.shared.CleanerPolicyStore
import com.truesight.truesight.shared.PostSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal enum class PageCheck { Idle, Checking, MetadataFailed, PageFailed, HomepageFailed }

// Owned by the result's ViewModel. No URL is persisted across process death.
internal class LinkedPageChoice(
    private val scope: CoroutineScope,
    private val settings: CleanerPolicyStore,
    private val post: String,
    initial: UrlCleaner.CleanedLinkResult,
    private val clean: suspend (String, CleanerPolicy, Boolean, (ResolutionProgress) -> Unit) -> UrlCleaner.CleanedLinkResult =
        UrlCleaner::cleanWithResolvedRedirectsWithStats
) {
    val source = PostSource.of(post)
    var destination by mutableStateOf(initial.linkedPage)
        private set
    var check by mutableStateOf(if (initial.metadataFailed) PageCheck.MetadataFailed else PageCheck.Idle)
        private set
    var progress by mutableStateOf<ResolutionProgress?>(null)
        private set
    var selected by mutableStateOf<LinkReportContext?>(null)
        private set

    private val initialPolicy = settings.loadPolicy()
    private var page: LinkReportContext? = null
    val hasSwitched: Boolean get() = page != null
    private var work: Job? = null
    private val requests = LatestRequestTracker()

    fun selectPost() {
        requests.nextRequestId()
        work?.cancel()
        selected = null
        progress = null
        check = if (destination == null && check == PageCheck.Checking) PageCheck.MetadataFailed else PageCheck.Idle
    }

    fun cancelPending() {
        if (check == PageCheck.Checking) selectPost()
    }

    fun requestPage() {
        if (check == PageCheck.Checking) return
        val policy = settings.loadPolicy()
        if (policy != initialPolicy || !policy.canFindPages) return
        page?.let {
            selected = it
            return
        }
        val id = requests.nextRequestId()
        val target = destination
        check = PageCheck.Checking
        work = scope.launch {
            val result = clean(target ?: post, policy, target != null) { update ->
                scope.launch {
                    if (requests.isLatest(id) && check == PageCheck.Checking) progress = update
                }
            }
            if (!requests.isLatest(id)) return@launch
            progress = null
            if (settings.loadPolicy() != policy) {
                selectPost()
                return@launch
            }
            acceptResult(target, result)
        }
    }

    private fun acceptResult(target: String?, result: UrlCleaner.CleanedLinkResult) {
        if (target == null) {
            destination = result.linkedPage
            check = if (result.metadataFailed || result.resolutionUnavailable) PageCheck.MetadataFailed else PageCheck.Idle
        } else if (NetworkDestinationPolicy.parse(result.cleanedUrl) == null || (result.resolutionUnavailable && !result.homepageFailed)) {
            check = PageCheck.PageFailed
        } else {
            selected = LinkReportContext(target, result.cleanedUrl, result.paramsRemoved, result.redirectsFollowed, false)
            page = selected.takeUnless { result.homepageFailed }
            check = if (result.homepageFailed) PageCheck.HomepageFailed else PageCheck.Idle
        }
    }
}

internal fun UrlCleaner.CleanedLinkResult.pageChoice(scope: CoroutineScope, settings: CleanerPolicyStore): LinkedPageChoice? {
    return if (linkedPage != null || metadataFailed) LinkedPageChoice(scope, settings, cleanedUrl, this) else null
}
