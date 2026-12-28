package com.truesight.truesight

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.truesight.truesight.ui.theme.TruesightTheme

private enum class ShareSheetContentState {
    NoUrl,
    Cleaning,
    Ready
}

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

    // Opening at the temporary loading height can strand a fast result below the
    // screen when animations are disabled. Start with the first concrete state:
    // a local result, an online check, or the no-URL message.
    if (uiState.hasUrlInInput != false && uiState.cleanedUrl == null && uiState.progress == null) return

    ShareOverlaySheet(
        uiState = uiState,
        onRetry = shareViewModel::retryOnlineCheck,
        onDismiss = shareViewModel::dismissSheet,
        onReport = { reportModel.open(it, reportEnvironment(context)) }
    )
    LinkReportDialog(model = reportModel, onOpen = { draft, body -> openLinkReport(context, draft, body) })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShareOverlaySheet(
    uiState: ShareOverlayUiState,
    onRetry: () -> Unit = {},
    onDismiss: () -> Unit,
    onReport: (LinkReportContext) -> Unit
) {
    if (!uiState.isSheetOpen) return
    val density = LocalDensity.current
    val screenHeightDp = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.navigationBarsPadding()
    ) {
        // With motion disabled, a result arriving during show() can leave Material
        // at the old loading height. Commit that first layout before resizing it.
        val initial = remember { contentStateFor(uiState) }
        val opening = sheetState.currentValue == SheetValue.Hidden && !motionEnabled()
        val contentState = if (opening) initial else contentStateFor(uiState)
        val completed = rememberCompletedCheck(contentState == ShareSheetContentState.Cleaning || uiState.retrying, uiState.progress)
        Box(if (completed == null || uiState.resolutionUnavailable) Modifier.animateContentSize() else Modifier) {
            if (contentState == ShareSheetContentState.Ready) {
                val original = uiState.originalUrl ?: return@Box
                val cleaned = uiState.cleanedUrl ?: return@Box
                ReadyResult(
                    result = LinkReportContext(
                        original,
                        cleaned,
                        uiState.paramsRemoved,
                        uiState.redirectsFollowed,
                        uiState.resolutionUnavailable
                    ),
                    completedCheck = completed,
                    online = OnlineRetry(uiState.progress, uiState.retrying, onRetry, uiState.pageChoice),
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
                    if (contentState == ShareSheetContentState.NoUrl) NoUrlContent(onDismiss) else ResolutionStatus(uiState.progress, onDismiss)
                }
            }
        }
    }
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
