package com.truesight.truesight

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.truesight.truesight.shared.CleanerPolicyStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal data class ShareOverlayUiState(
    val isSheetOpen: Boolean = true,
    val originalUrl: String? = null,
    val cleanedUrl: String? = null,
    val paramsRemoved: Int = 0,
    val redirectsFollowed: Int = 0,
    val hasUrlInInput: Boolean? = null,
    val retrying: Boolean = false,
    val progress: ResolutionProgress? = null,
    val pageChoice: LinkedPageChoice? = null,
    val resolutionUnavailable: Boolean = false
)

internal class ShareOverlayViewModel(
    private val settingsStore: CleanerPolicyStore
) : ViewModel() {
    private var resolveJob: Job? = null
    private val requestTracker = LatestRequestTracker()

    var uiState by mutableStateOf(ShareOverlayUiState())
        private set

    fun retryOnlineCheck() {
        val original = uiState.originalUrl ?: return
        if (!uiState.isSheetOpen || uiState.retrying || !uiState.resolutionUnavailable) return
        if (settingsStore.loadPolicy().remoteResolutionEnabled) resolve(original, retry = true)
    }

    private var lastSharedText: String? = null

    fun onSharedText(sharedText: String?) {
        // Each incoming share gets its own activity. Recomposition after rotation
        // must not restart a running request or replace a completed result.
        if (uiState.hasUrlInInput != null && lastSharedText == sharedText) return
        lastSharedText = sharedText
        resolve(sharedText?.let(UrlExtractor::extractFirstUrl), retry = false)
    }

    private fun resolve(firstUrl: String?, retry: Boolean) {
        val requestId = requestTracker.nextRequestId()
        uiState.pageChoice?.cancelPending()
        resolveJob?.cancel()
        resolveJob = viewModelScope.launch {
            uiState = if (retry) {
                uiState.copy(retrying = true, progress = null)
            } else {
                ShareOverlayUiState(hasUrlInInput = firstUrl != null, originalUrl = firstUrl)
            }

            if (firstUrl == null) {
                return@launch
            }

            val cleanResult = cleanWithMostRecentPolicy(firstUrl) { progress ->
                viewModelScope.launch {
                    if (requestTracker.isLatest(requestId) && (uiState.retrying || uiState.cleanedUrl == null)) {
                        uiState = uiState.copy(progress = progress)
                    }
                }
            }
            if (requestTracker.isLatest(requestId)) {
                uiState = uiState.copy(
                    retrying = false,
                    cleanedUrl = cleanResult.cleanedUrl,
                    paramsRemoved = cleanResult.paramsRemoved,
                    redirectsFollowed = cleanResult.redirectsFollowed,
                    progress = uiState.progress.takeIf { cleanResult.resolutionUnavailable },
                    pageChoice = cleanResult.pageChoice(viewModelScope, settingsStore),
                    resolutionUnavailable = cleanResult.resolutionUnavailable
                )
            }
        }
    }

    private suspend fun cleanWithMostRecentPolicy(firstUrl: String, onProgress: (ResolutionProgress) -> Unit): UrlCleaner.CleanedLinkResult {
        val versionProvider = settingsStore as? PolicyVersionProvider
        val initialVersion = versionProvider?.currentVersion()

        val initialPolicy = settingsStore.loadPolicy()
        var cleaned = UrlCleaner.cleanWithResolvedRedirectsWithStats(firstUrl, initialPolicy, onProgress = onProgress)

        if (initialVersion != null && versionProvider.currentVersion() != initialVersion) {
            val refreshedPolicy = settingsStore.loadPolicy()
            if (refreshedPolicy != initialPolicy) {
                cleaned = UrlCleaner.cleanWithResolvedRedirectsWithStats(firstUrl, refreshedPolicy, onProgress = onProgress)
            }
        }

        return cleaned
    }

    fun dismissSheet() {
        requestTracker.nextRequestId()
        uiState.pageChoice?.cancelPending()
        resolveJob?.cancel()
        uiState = uiState.copy(isSheetOpen = false)
    }
}

internal class ShareOverlayViewModelFactory(
    context: Context
) : ViewModelProvider.Factory {
    private val appContext = context.applicationContext

    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(ShareOverlayViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return ShareOverlayViewModel(CleanerSettingsStore(appContext)) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
