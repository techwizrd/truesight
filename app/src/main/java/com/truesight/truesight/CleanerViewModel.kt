package com.truesight.truesight

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewModelScope
import com.truesight.truesight.shared.CleanerPolicyStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal enum class CleanerStatus {
    ManualHint,
    NoUrl,
    AlreadyClean,
    Cleaned
}

internal enum class AppScreen {
    Cleaner,
    Settings,
    Privacy,
    Notices
}

internal data class CleanerUiState(
    val inputText: String = "",
    val status: CleanerStatus = CleanerStatus.ManualHint,
    val originalUrl: String = "",
    val cleanedUrl: String = "",
    val paramsRemoved: Int = 0,
    val redirectsFollowed: Int = 0,
    val policy: CleanerPolicy = CleanerPolicy(),
    val currentScreen: AppScreen = AppScreen.Cleaner,
    val isCleaning: Boolean = false,
    val progress: ResolutionProgress? = null,
    val pageChoice: LinkedPageChoice? = null,
    val resolutionUnavailable: Boolean = false
)

internal class CleanerViewModel(
    private val settingsStore: CleanerPolicyStore,
    private val navigation: SavedStateHandle = SavedStateHandle()
) : ViewModel() {
    private var cleaningJob: Job? = null
    private val requestTracker = LatestRequestTracker()

    var uiState by mutableStateOf(
        CleanerUiState(policy = settingsStore.loadPolicy(), currentScreen = navigation["screen"] ?: AppScreen.Cleaner)
    )
        private set

    private fun navigate(screen: AppScreen) {
        navigation["screen"] = screen
        uiState = uiState.copy(currentScreen = screen)
    }

    fun onInputTextChanged(input: String) {
        requestTracker.nextRequestId()
        uiState.pageChoice?.cancelPending()
        cleaningJob?.cancel()
        uiState = CleanerUiState(inputText = input, policy = uiState.policy, currentScreen = uiState.currentScreen)
    }

    private var lastShareId: Long? = null

    fun onIncomingShareText(payload: SharePayload) {
        if (payload.id == lastShareId) return
        lastShareId = payload.id
        onInputTextChanged(payload.text)
        cleanFirstUrlFromText(payload.text)
    }

    fun cleanFromCurrentInput() {
        cleanFirstUrlFromText(uiState.inputText)
    }

    fun retryOnlineCheck() {
        if (uiState.isCleaning || !uiState.resolutionUnavailable || !settingsStore.loadPolicy().remoteResolutionEnabled) return
        cleanFirstUrlFromText(uiState.originalUrl)
    }

    fun openSettings() {
        navigate(AppScreen.Settings)
    }

    fun openPrivacy() {
        navigate(AppScreen.Privacy)
    }

    fun openNotices() {
        navigate(AppScreen.Notices)
    }

    fun backToCleaner() {
        navigate(if (uiState.currentScreen == AppScreen.Privacy || uiState.currentScreen == AppScreen.Notices) AppScreen.Settings else AppScreen.Cleaner)
    }

    fun onPolicyChanged(updatedPolicy: CleanerPolicy) {
        requestTracker.nextRequestId()
        uiState.pageChoice?.cancelPending()
        cleaningJob?.cancel()
        settingsStore.savePolicy(updatedPolicy)
        uiState = CleanerUiState(uiState.inputText, policy = updatedPolicy, currentScreen = uiState.currentScreen)
    }

    private fun cleanFirstUrlFromText(sourceText: String) {
        val requestId = requestTracker.nextRequestId()
        uiState.pageChoice?.cancelPending()
        cleaningJob?.cancel()
        cleaningJob = viewModelScope.launch {
            uiState = uiState.copy(
                isCleaning = true,
                progress = null,
                policy = settingsStore.loadPolicy()
            )
            val firstUrl = UrlExtractor.extractFirstUrl(sourceText)
            if (firstUrl == null) {
                if (requestTracker.isLatest(requestId)) {
                    uiState = uiState.copy(
                        status = CleanerStatus.NoUrl,
                        paramsRemoved = 0,
                        redirectsFollowed = 0,
                        isCleaning = false
                    )
                }
                return@launch
            }

            val cleanResult = UrlCleaner.cleanWithResolvedRedirectsWithStats(firstUrl, uiState.policy) { progress ->
                viewModelScope.launch {
                    if (requestTracker.isLatest(requestId) && uiState.isCleaning) {
                        uiState = uiState.copy(progress = progress)
                    }
                }
            }
            if (requestTracker.isLatest(requestId)) {
                uiState = uiState.copy(
                    originalUrl = firstUrl,
                    cleanedUrl = cleanResult.cleanedUrl,
                    paramsRemoved = cleanResult.paramsRemoved,
                    redirectsFollowed = cleanResult.redirectsFollowed,
                    status = if (cleanResult.cleanedUrl == firstUrl) {
                        CleanerStatus.AlreadyClean
                    } else {
                        CleanerStatus.Cleaned
                    },
                    isCleaning = false,
                    progress = uiState.progress.takeIf { cleanResult.resolutionUnavailable },
                    pageChoice = cleanResult.pageChoice(viewModelScope, settingsStore),
                    resolutionUnavailable = cleanResult.resolutionUnavailable
                )
            }
        }
    }
}

internal class CleanerViewModelFactory(
    context: Context
) : ViewModelProvider.Factory {
    private val appContext = context.applicationContext

    override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
        if (modelClass.isAssignableFrom(CleanerViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return CleanerViewModel(CleanerSettingsStore(appContext), extras.createSavedStateHandle()) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
