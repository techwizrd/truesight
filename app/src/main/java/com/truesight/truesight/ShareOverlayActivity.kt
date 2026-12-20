package com.truesight.truesight

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.truesight.truesight.ui.theme.TruesightTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class ShareSheetContentState {
    NoUrl,
    Cleaning,
    Ready
}

private const val ACTION_FEEDBACK_DURATION_MILLIS = 300L

class ShareOverlayActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sharedText = extractSharedText(intent)
        setContent {
            TruesightTheme {
                ShareActionSheet(
                    sharedText = sharedText,
                    onFinish = { finish() }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShareActionSheet(sharedText: String?, onFinish: () -> Unit) {
    val context = LocalContext.current
    val factory = remember(context) { ShareOverlayViewModelFactory(context) }
    val shareViewModel: ShareOverlayViewModel = viewModel(factory = factory)
    val uiState = shareViewModel.uiState
    val reportModel: LinkReportViewModel = viewModel()

    LaunchedEffect(sharedText) {
        shareViewModel.onSharedText(sharedText)
    }

    LaunchedEffect(uiState.isSheetOpen) {
        if (!uiState.isSheetOpen) {
            onFinish()
        }
    }

    ShareOverlaySheet(
        uiState = uiState,
        onDismiss = shareViewModel::dismissSheet,
        onReport = { reportModel.open(it, reportEnvironment(context)) }
    )
    LinkReportDialog(model = reportModel, onOpen = { draft, body -> openLinkReport(context, draft, body) })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShareOverlaySheet(
    uiState: ShareOverlayUiState,
    onDismiss: () -> Unit,
    onReport: (LinkReportContext) -> Unit
) {
    if (!uiState.isSheetOpen) return
    val density = LocalDensity.current
    val screenHeightDp = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
    val contentState = contentStateFor(uiState)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.navigationBarsPadding()
    ) {
        Crossfade(
            targetState = contentState,
            animationSpec = tween(durationMillis = 220),
            label = "share-overlay-state"
        ) { state ->
            if (state == ShareSheetContentState.Ready) {
                val original = uiState.originalUrl ?: return@Crossfade
                val cleaned = uiState.cleanedUrl ?: return@Crossfade
                ShareReadyResult(
                    result = LinkReportContext(
                        original,
                        cleaned,
                        uiState.paramsRemoved,
                        uiState.redirectsFollowed,
                        uiState.resolutionUnavailable
                    ),
                    maxHeight = screenHeightDp * 0.85f,
                    onDismiss = onDismiss,
                    onReport = onReport
                )
            } else {
                Column(
                    modifier = Modifier.heightIn(max = screenHeightDp * 0.85f)
                        .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (state == ShareSheetContentState.NoUrl) NoUrlContent(onDismiss) else CleaningContent()
                }
            }
        }
    }
}

@Composable
private fun ShareReadyResult(
    result: LinkReportContext,
    maxHeight: androidx.compose.ui.unit.Dp,
    onDismiss: () -> Unit,
    onReport: (LinkReportContext) -> Unit
) {
    val context = LocalContext.current
    val hapticFeedback = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var actionFeedback by remember(result) { mutableStateOf<Int?>(null) }
    val actionsEnabled = actionFeedback == null
    fun triggerAction(feedbackResId: Int, action: () -> Boolean) {
        if (!actionsEnabled) return
        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
        if (!action()) return
        actionFeedback = feedbackResId
        scope.launch {
            delay(ACTION_FEEDBACK_DURATION_MILLIS)
            onDismiss()
        }
    }
    val actions = LinkResultCallbacks(
        onShare = {
            triggerAction(R.string.status_action_shared) { shareCleanedUrl(context, result.cleanedUrl) }
        },
        onCopy = {
            triggerAction(R.string.status_action_copied) {
                copyCleanedUrl(context, result.cleanedUrl)
                true
            }
        },
        onOpen = {
            triggerAction(R.string.status_action_opened) { openCleanedUrl(context, result.cleanedUrl) }
        },
        onShareOriginal = {
            triggerAction(R.string.status_action_shared) { shareOriginalUrl(context, result.originalUrl) }
        },
        onReport = { onReport(result) }
    )
    LinkResultSheetContent(
        result = result,
        maxHeight = maxHeight,
        actions = actions,
        enabled = actionsEnabled,
        tagPrefix = "share_overlay_action_",
        feedbackResId = actionFeedback
    )
}

private fun contentStateFor(uiState: ShareOverlayUiState): ShareSheetContentState = when {
    uiState.hasUrlInInput == false -> ShareSheetContentState.NoUrl
    uiState.cleanedUrl.isNullOrBlank() -> ShareSheetContentState.Cleaning
    else -> ShareSheetContentState.Ready
}

@Composable
private fun NoUrlContent(onDismiss: () -> Unit) {
    Text(text = stringResource(R.string.status_no_url), style = MaterialTheme.typography.titleMedium)
    Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
        Text(text = stringResource(R.string.close))
    }
}

@Composable
private fun CleaningContent() {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        CircularProgressIndicator(modifier = Modifier.size(24.dp))
        Text(text = stringResource(R.string.status_cleaning), style = MaterialTheme.typography.titleMedium)
    }
}
