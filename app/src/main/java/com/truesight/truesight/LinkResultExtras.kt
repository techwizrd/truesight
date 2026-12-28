package com.truesight.truesight

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.view.WindowCompat

@Composable
internal fun LinkResultExtras(
    enabled: Boolean = true,
    onShareOriginal: () -> Unit,
    onReport: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { expanded = true },
            enabled = enabled,
            modifier = Modifier.testTag("link_more_actions")
        ) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.more_link_actions))
        }
        DropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.share_original_link)) },
                onClick = {
                    expanded = false
                    onShareOriginal()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.report_link)) },
                onClick = {
                    expanded = false
                    onReport()
                }
            )
        }
    }
}

@Composable
internal fun LinkReportDialog(
    model: LinkReportViewModel,
    onOpen: (IssueDraftLink, String) -> Boolean
) {
    val body = model.body ?: return
    val kind = model.kind
    val draft = remember(body, kind) { prepareIssueDraft(body, kind) }
    val title = stringResource(if (kind == ReportKind.General) R.string.report_issue else R.string.report_link)
    var confirm by remember { mutableStateOf(false) }
    val cancel = { if (model.edited) confirm = true else model.dismiss() }
    Dialog(onDismissRequest = cancel, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        DialogSystemBars()
        Surface(Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.safeDrawingPadding().imePadding().padding(horizontal = 20.dp, vertical = 8.dp)) {
                val compact = maxHeight < 320.dp * LocalDensity.current.fontScale
                val scrollAll = maxHeight < 130.dp * LocalDensity.current.fontScale
                // Retain the edit position as the keyboard changes the available height.
                val scroll = rememberScrollState()
                val outer = if (scrollAll) Modifier.verticalScroll(scroll) else Modifier
                Column(outer, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = cancel) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cancel))
                        }
                        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    }
                    val content = if (scrollAll) Modifier else Modifier.weight(1f, fill = false).verticalScroll(scroll)
                    Column(content, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                            Text(stringResource(R.string.report_public_notice), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
                        }
                        if (compact && draft.copyReport) CopyExplanation()
                        // A programmatic edit on the same field makes TalkBack read the removed URLs aloud.
                        key(model.removalCount) {
                            TextField(
                                value = body,
                                onValueChange = model::edit,
                                label = { Text(stringResource(R.string.report_body)) },
                                modifier = Modifier.fillMaxWidth().testTag("link_report_body"),
                                minLines = 5,
                                maxLines = 14,
                                shape = MaterialTheme.shapes.large
                            )
                        }
                        RemoveReportLinks(model)
                    }
                    if (model.navigationFailed) {
                        Text(stringResource(R.string.report_open_failed), color = MaterialTheme.colorScheme.error)
                    }
                    if (!compact && draft.copyReport) CopyExplanation()
                    Button(onClick = {
                        if (onOpen(draft, body)) model.dismiss() else model.failedToOpen()
                    }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Icon(painterResource(R.drawable.ic_open), null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(if (draft.copyReport) R.string.copy_report_open_github else R.string.open_github_draft))
                    }
                }
            }
        }
        if (confirm) {
            AlertDialog(
                onDismissRequest = { confirm = false },
                title = { Text(stringResource(R.string.discard_question)) },
                confirmButton = { TextButton(onClick = model::dismiss) { Text(stringResource(R.string.discard)) } },
                dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.keep_editing)) } }
            )
        }
    }
}

@Composable
private fun RemoveReportLinks(model: LinkReportViewModel) {
    if (!model.hasLinks && !model.linksRemoved) return
    FilledTonalButton(
        onClick = model::removeLinks,
        enabled = !model.linksRemoved,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Text(stringResource(if (model.linksRemoved) R.string.links_removed else R.string.remove_links))
    }
}

@Composable
private fun CopyExplanation() {
    Text(stringResource(R.string.report_copy_explanation), style = MaterialTheme.typography.bodySmall)
}

private const val LIGHT_SURFACE_THRESHOLD = 0.5f

@Composable
internal fun DialogSystemBars() {
    val view = LocalView.current
    val window = (view.parent as? DialogWindowProvider)?.window ?: return
    val light = MaterialTheme.colorScheme.surface.luminance() > LIGHT_SURFACE_THRESHOLD
    SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }
}

@Suppress("DEPRECATION")
internal fun reportEnvironment(context: Context): LinkReportEnvironment {
    val version = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        "${info.versionName ?: "Unknown"} (${PackageInfoCompat.getLongVersionCode(info)})"
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }
    return LinkReportEnvironment(version, "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
}

internal fun openLinkReport(context: Context, draft: IssueDraftLink, body: String): Boolean {
    if (draft.copyReport && !copyReportToClipboard(context, body)) return false
    return openUrl(context, draft.url)
}
