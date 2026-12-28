package com.truesight.truesight

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.truesight.truesight.ui.theme.TruesightTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LinkStripperApp(
    sharePayload: SharePayload?
) {
    val context = LocalContext.current
    val factory = remember(context) { CleanerViewModelFactory(context) }
    val cleanerViewModel: CleanerViewModel = viewModel(factory = factory)
    val uiState = cleanerViewModel.uiState
    val reportModel: LinkReportViewModel = viewModel()
    val onReport: (LinkReportContext) -> Unit = { reportModel.open(it, reportEnvironment(context)) }

    val settingsState = rememberSaveableStateHolder()
    BackHandler(enabled = uiState.currentScreen != AppScreen.Cleaner) {
        cleanerViewModel.backToCleaner()
    }

    LaunchedEffect(sharePayload?.id) {
        sharePayload?.let(cleanerViewModel::onIncomingShareText)
    }

    Scaffold(
        topBar = {
            CleanerTopBar(
                currentScreen = uiState.currentScreen,
                onOpenSettings = cleanerViewModel::openSettings,
                onBackToCleaner = cleanerViewModel::backToCleaner
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            Crossfade(
                targetState = uiState.currentScreen,
                animationSpec = tween(durationMillis = 220),
                label = "app-screen"
            ) { screen ->
                when (screen) {
                    AppScreen.Cleaner -> CleanerScreenContent(uiState = uiState, cleanerViewModel = cleanerViewModel, onReport = onReport)
                    AppScreen.Settings -> settingsState.SaveableStateProvider("settings") {
                        SettingsScreenContent(uiState.policy, cleanerViewModel, reportModel.body != null) {
                            reportModel.openGeneral(reportEnvironment(context))
                        }
                    }
                    AppScreen.Privacy -> InformationContent()
                    AppScreen.Notices -> NoticesScreen()
                }
            }
        }
    }

    LinkReportDialog(model = reportModel, onOpen = { draft, body -> openLinkReport(context, draft, body) })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CleanerTopBar(
    currentScreen: AppScreen,
    onOpenSettings: () -> Unit,
    onBackToCleaner: () -> Unit
) {
    CenterAlignedTopAppBar(
        title = {
            Text(
                modifier = Modifier.semantics { heading() },
                text = if (currentScreen == AppScreen.Cleaner) {
                    stringResource(R.string.app_name)
                } else if (currentScreen == AppScreen.Notices) {
                    stringResource(R.string.open_source_notices)
                } else if (currentScreen == AppScreen.Privacy) {
                    stringResource(R.string.privacy_policy)
                } else {
                    stringResource(R.string.cleaning_preferences_title)
                }
            )
        },
        navigationIcon = {
            if (currentScreen != AppScreen.Cleaner) {
                IconButton(onClick = onBackToCleaner) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(
                            when {
                                currentScreen == AppScreen.Settings -> R.string.cd_back_to_cleaner
                                else -> R.string.back_to_settings
                            }
                        )
                    )
                }
            }
        },
        actions = {
            if (currentScreen == AppScreen.Cleaner) {
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = stringResource(R.string.cd_open_settings)
                    )
                }
            }
        }
    )
}

@Composable
private fun CleanerScreenContent(
    uiState: CleanerUiState,
    cleanerViewModel: CleanerViewModel,
    onReport: (LinkReportContext) -> Unit
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val completed = rememberCompletedCheck(uiState.isCleaning, uiState.progress)
    val container = if (completed == null || uiState.resolutionUnavailable) Modifier.animateContentSize() else Modifier
    Box(Modifier.imePadding().then(container).padding(top = 12.dp)) {
        if (uiState.cleanedUrl.isBlank()) {
            LinkEditor(uiState, cleanerViewModel::onInputTextChanged, cleanerViewModel::cleanFromCurrentInput)
        } else {
            LaunchedEffect(Unit) { keyboard?.hide() }
            val edit = { cleanerViewModel.onInputTextChanged(uiState.inputText) }
            BackHandler(enabled = uiState.currentScreen == AppScreen.Cleaner, onBack = edit)
            ReadyResult(
                uiState.linkReportContext(),
                Dp.Infinity,
                onReport,
                onEdit = edit,
                completedCheck = completed,
                online = OnlineRetry(uiState.progress, uiState.isCleaning, cleanerViewModel::retryOnlineCheck, uiState.pageChoice)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LinkEditor(state: CleanerUiState, change: (String) -> Unit, clean: () -> Unit) {
    val context = LocalContext.current
    val focus = remember { FocusRequester() }
    var pasteFailed by remember { mutableStateOf(false) }
    val error = when {
        pasteFailed -> R.string.empty_clipboard
        state.status == CleanerStatus.NoUrl -> R.string.status_no_url
        else -> null
    }
    val message = error?.let { stringResource(it) }
    LaunchedEffect(state.status) {
        if (state.status == CleanerStatus.NoUrl) focus.requestFocus()
    }
    Column(
        Modifier.padding(horizontal = 20.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(stringResource(R.string.clean_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.manual_mode_hint), style = MaterialTheme.typography.bodyMedium)
        TextField(
            value = state.inputText,
            onValueChange = {
                pasteFailed = false
                change(it)
            },
            modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("link_input").semantics {
                if (message != null) error(message)
            },
            label = { Text(stringResource(R.string.link_input)) },
            placeholder = { Text("https://") },
            minLines = 3,
            maxLines = 7,
            shape = MaterialTheme.shapes.large,
            colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
            isError = error != null,
            trailingIcon = {
                if (state.inputText.isNotEmpty()) {
                    IconButton(onClick = {
                        pasteFailed = false
                        change("")
                        focus.requestFocus()
                    }) { Icon(Icons.Default.Close, stringResource(R.string.clear_link)) }
                }
            }
        )
        if (message != null) {
            Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = {
                val text = clipboardText(context)
                pasteFailed = text.isNullOrBlank()
                if (!text.isNullOrBlank()) change(text)
            }, contentPadding = PaddingValues(horizontal = 12.dp), modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Icon(painterResource(R.drawable.ic_paste), null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(android.R.string.paste))
            }
            Button(
                onClick = clean,
                enabled = state.inputText.isNotBlank() && !state.isCleaning,
                contentPadding = PaddingValues(horizontal = 16.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(stringResource(R.string.clean_link))
            }
        }
        if (state.isCleaning) {
            ResolutionStatus(state.progress, onCancel = { change(state.inputText) })
        }
    }
}

private fun clipboardText(context: Context): String? = try {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
} catch (_: SecurityException) {
    null
}

private fun CleanerUiState.linkReportContext() = LinkReportContext(
    originalUrl,
    cleanedUrl,
    paramsRemoved,
    redirectsFollowed,
    resolutionUnavailable
)

@Preview(showBackground = true)
@Composable
private fun LinkStripperPreview() {
    TruesightTheme {
        LinkStripperApp(sharePayload = null)
    }
}

@Composable
private fun InformationContent() {
    val context = LocalContext.current
    val policy = remember(context) {
        context.assets.open("privacy.txt").bufferedReader().use { it.readText() }
    }
    Column(
        modifier = Modifier.padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(policy, style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(onClick = { openCleanedUrl(context, "https://techwizrd.github.io/truesight/privacy.html") }) {
            Text(stringResource(R.string.view_policy_online))
        }
    }
}
