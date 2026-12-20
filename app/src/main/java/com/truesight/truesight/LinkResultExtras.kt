package com.truesight.truesight

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.PackageInfoCompat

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
    val draft = prepareIssueDraft(body)
    AlertDialog(
        onDismissRequest = model::dismiss,
        title = { Text(stringResource(R.string.report_link)) },
        text = {
            Column {
                if (model.navigationFailed) {
                    Text(stringResource(R.string.report_open_failed), color = MaterialTheme.colorScheme.error)
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.report_public_notice))
                    OutlinedTextField(
                        value = body,
                        onValueChange = model::edit,
                        label = { Text(stringResource(R.string.report_body)) },
                        modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp).testTag("link_report_body"),
                        minLines = 5
                    )
                    if (draft.copyReport) {
                        Text(stringResource(R.string.report_copy_explanation))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (onOpen(draft, body)) model.dismiss() else model.failedToOpen()
            }) {
                Text(stringResource(if (draft.copyReport) R.string.copy_report_open_github else R.string.open_github_draft))
            }
        },
        dismissButton = {
            TextButton(onClick = model::dismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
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
