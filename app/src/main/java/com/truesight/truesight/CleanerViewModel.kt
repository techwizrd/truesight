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
    val showActionSheet: Boolean = false,
    val policy: CleanerPolicy = CleanerPolicy(),
    val currentScreen: AppScreen = AppScreen.Cleaner,
    val isCleaning: Boolean = false,
    val resolutionUnavailable: Boolean = false
)

internal class CleanerViewModel(
    private val settingsStore: CleanerPolicyStore
) : ViewModel() {
    private var cleaningJob: Job? = null
    private val requestTracker = LatestRequestTracker()

    var uiState by mutableStateOf(
        CleanerUiState(policy = settingsStore.loadPolicy())
    )
        private set

    fun onInputTextChanged(input: String) {
        uiState = uiState.copy(inputText = input)
    }

    fun onIncomingShareText(text: String) {
        uiState = uiState.copy(inputText = text)
        cleanFirstUrlFromText(text)
    }

    fun cleanFromCurrentInput() {
        cleanFirstUrlFromText(uiState.inputText)
    }

    fun openSettings() {
        uiState = uiState.copy(currentScreen = AppScreen.Settings)
    }

    fun openPrivacy() {
        uiState = uiState.copy(currentScreen = AppScreen.Privacy)
    }

    fun openNotices() {
        uiState = uiState.copy(currentScreen = AppScreen.Notices)
    }

    fun backToCleaner() {
        uiState = uiState.copy(currentScreen = if (uiState.currentScreen == AppScreen.Privacy || uiState.currentScreen == AppScreen.Notices) AppScreen.Settings else AppScreen.Cleaner)
    }

    fun dismissActionSheet() {
        uiState = uiState.copy(showActionSheet = false)
    }

    fun onPolicyChanged(updatedPolicy: CleanerPolicy) {
        requestTracker.nextRequestId()
        cleaningJob?.cancel()
        settingsStore.savePolicy(updatedPolicy)
        uiState = uiState.copy(policy = updatedPolicy, isCleaning = false)
    }

    private fun cleanFirstUrlFromText(sourceText: String) {
        val requestId = requestTracker.nextRequestId()
        cleaningJob?.cancel()
        cleaningJob = viewModelScope.launch {
            uiState = uiState.copy(
                isCleaning = true,
                policy = settingsStore.loadPolicy(),
                showActionSheet = false,
                resolutionUnavailable = false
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

            val cleanResult = UrlCleaner.cleanWithResolvedRedirectsWithStats(firstUrl, uiState.policy)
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
                    showActionSheet = true,
                    isCleaning = false,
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

    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(CleanerViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return CleanerViewModel(CleanerSettingsStore(appContext)) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
