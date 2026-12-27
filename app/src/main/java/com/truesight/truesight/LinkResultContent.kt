package com.truesight.truesight

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import kotlinx.coroutines.delay

@Composable
internal fun ReadyResult(
    result: LinkReportContext,
    maxHeight: Dp,
    onReport: (LinkReportContext) -> Unit,
    onDismiss: (() -> Unit)? = null,
    onEdit: (() -> Unit)? = null,
    completedCheck: String?,
    online: OnlineRetry
) {
    val context = LocalContext.current
    var busy by remember(result) { mutableStateOf(false) }
    fun perform(action: () -> Boolean) {
        if (busy) return
        busy = true
        if (action()) onDismiss?.invoke() else busy = false
    }
    LaunchedEffect(busy) {
        if (busy && onDismiss == null) {
            delay(300L)
            busy = false
        }
    }
    val actions = LinkResultCallbacks(
        onShare = { perform { shareCleanedUrl(context, result.cleanedUrl, onEdit != null) } },
        onCopy = { perform { copyCleanedUrl(context, result.cleanedUrl) } },
        onOpen = { perform { openCleanedUrl(context, result.cleanedUrl, onEdit != null) } },
        onShareOriginal = { perform { shareOriginalUrl(context, result.originalUrl, onEdit != null) } },
        onReport = { if (!busy) onReport(result) },
        completedCheck = completedCheck.takeUnless { result.resolutionUnavailable || result.originalUrl == result.cleanedUrl },
        progress = online.progress,
        cancel = onDismiss ?: onEdit,
        retrying = online.active,
        onRetry = { if (!busy) online.retry() }
    )
    val prefix = if (onEdit == null) "share_overlay_action_" else "cleaner_action_"
    LinkResultSheetContent(result, maxHeight, actions, !busy, prefix, onEdit)
}

private const val LARGE_RESULT_FONT_SCALE = 1.8f
private val actionGap = 8.dp
private val actionHeight = 48.dp

private fun actionColumns(width: Dp, minimumWidth: Dp, count: Int): Int = ((width + actionGap) / (minimumWidth + actionGap)).toInt().coerceIn(1, count)

@Composable
private fun minimumActionWidth(labels: List<String>): Dp {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val labelWidth = labels.maxOf { measurer.measure(AnnotatedString(it), style).size.width }
    return with(LocalDensity.current) { labelWidth.toDp() } + 48.dp
}

@Composable
private fun actionLabels() = listOf(stringResource(R.string.share), stringResource(R.string.copy), stringResource(R.string.open))

@Composable
internal fun LinkResultSheetContent(
    result: LinkReportContext,
    maxHeight: Dp,
    actions: LinkResultCallbacks,
    enabled: Boolean = true,
    tagPrefix: String = "cleaner_action_",
    onEdit: (() -> Unit)? = null
) {
    BoxWithConstraints(Modifier.heightIn(max = maxHeight).padding(horizontal = 16.dp)) {
        val labels = actionLabels()
        val columns = actionColumns(maxWidth, minimumActionWidth(labels), labels.size)
        val rows = (labels.size + columns - 1) / columns
        val footer = (actionHeight + actionGap) * rows + if (onEdit != null) actionHeight + actionGap else 0.dp
        val largeText = LocalDensity.current.fontScale >= LARGE_RESULT_FONT_SCALE
        // Reserve space for the label and several lines of the destination even
        // when actions wrap. On short screens let the entire result scroll.
        val remaining = this.maxHeight - footer
        val compact = this.maxHeight < 280.dp || remaining < (if (largeText) 320.dp else 160.dp)
        val scrollAll = compact && (onEdit != null || remaining < (if (largeText) 200.dp else 120.dp))
        val outer = if (scrollAll) Modifier.verticalScroll(rememberScrollState()) else Modifier
        Column(
            outer.padding(bottom = if (compact) 8.dp else 24.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp)
        ) {
            if (!compact) LinkResultHeader(result, actions, enabled)
            val content = if (scrollAll) Modifier else Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
            Column(content, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (compact) LinkResultHeader(result, actions, enabled)
                LinkResultComparison(result, actions)
            }
            LinkResultActions(actions, enabled, tagPrefix)
            if (onEdit != null) {
                FilledTonalButton(onClick = onEdit, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.edit_link))
                }
            }
        }
    }
}

@Composable
internal fun LinkResultHeader(result: LinkReportContext, actions: LinkResultCallbacks, enabled: Boolean = true) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        CompletionHeadline(
            title = when {
                result.resolutionUnavailable && result.redirectsFollowed > 0 -> stringResource(R.string.partial_result)
                result.resolutionUnavailable -> stringResource(R.string.cleaned_locally)
                result.originalUrl == result.cleanedUrl -> stringResource(R.string.unchanged)
                else -> cleanedSummaryText(LocalContext.current, result.paramsRemoved, result.redirectsFollowed)
            },
            previous = actions.completedCheck,
            modifier = Modifier.weight(1f).semantics {
                heading()
                liveRegion = LiveRegionMode.Polite
            }
        )
        LinkResultExtras(enabled, actions.onShareOriginal, actions.onReport)
    }
}

@Composable
internal fun LinkResultComparison(result: LinkReportContext, actions: LinkResultCallbacks, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Destination(result)
        if (result.resolutionUnavailable) RetryStatus(actions)
        if (result.cleanedUrl != result.originalUrl) {
            val required = remember(result) {
                val original = result.originalUrl.toUri()
                val cleaned = result.cleanedUrl.toUri()
                original.host == null || original.scheme != cleaned.scheme || original.encodedAuthority != cleaned.encodedAuthority
            }
            var expanded by rememberSaveable(result) { mutableStateOf(false) }
            BackHandler(enabled = expanded) { expanded = false }
            if (!required) {
                val description = stringResource(if (expanded) R.string.expanded else R.string.collapsed)
                TextButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { stateDescription = description }
                ) {
                    Text(stringResource(if (expanded) R.string.hide_original else R.string.compare_link), Modifier.weight(1f))
                    Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null)
                }
            }
            AnimatedVisibility(required || expanded) {
                Column {
                    Text(stringResource(R.string.original_url), style = MaterialTheme.typography.labelMedium)
                    SelectableUrl(result.originalUrl, Modifier.testTag("result_original_url"), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun Destination(result: LinkReportContext) {
    val url = result.cleanedUrl
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (result.resolutionUnavailable) {
                Text(
                    pluralStringResource(R.plurals.local_removals, result.paramsRemoved, result.paramsRemoved),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            } else if (url != result.originalUrl) {
                Text(stringResource(R.string.cleaned_url), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            SelectableUrl(url, Modifier.testTag("result_cleaned_url"), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
internal fun LinkResultActions(
    actions: LinkResultCallbacks,
    enabled: Boolean = true,
    tagPrefix: String = "cleaner_action_"
) {
    val labels = actionLabels()
    val callbacks = listOf(actions.onShare, actions.onCopy, actions.onOpen)
    val tags = listOf("share", "copy", "open")
    val minimumWidth = minimumActionWidth(labels)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val showIcons = maxWidth >= minimumWidth * labels.size + 32.dp
        val columns = actionColumns(maxWidth, minimumWidth, labels.size)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            labels.indices.toList().chunked(columns).forEach { indices ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    indices.forEach { index ->
                        val buttonModifier = Modifier.weight(1f).heightIn(min = actionHeight).testTag("$tagPrefix${tags[index]}")
                        if (index == 0) {
                            Button(onClick = callbacks[index], enabled = enabled, contentPadding = PaddingValues(horizontal = 10.dp), modifier = buttonModifier) {
                                ActionLabel(index, labels[index], showIcons)
                            }
                        } else {
                            OutlinedButton(onClick = callbacks[index], enabled = enabled, contentPadding = PaddingValues(horizontal = 10.dp), modifier = buttonModifier) {
                                ActionLabel(index, labels[index], showIcons)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionLabel(index: Int, label: String, showIcons: Boolean) {
    if (showIcons) {
        if (index == 0) {
            Icon(Icons.Default.Share, null, Modifier.size(18.dp))
        } else {
            Icon(painterResource(if (index == 1) R.drawable.ic_copy else R.drawable.ic_open), null, Modifier.size(18.dp))
        }
        Spacer(Modifier.width(8.dp))
    }
    Text(label)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RetryStatus(actions: LinkResultCallbacks) {
    if (actions.progress?.homepage == false && actions.cancel != null) {
        ResolutionStatus(actions.progress, actions.cancel, if (actions.retrying) null else actions.onRetry)
        return
    }
    val retry = stringResource(R.string.retry_online)
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(if (actions.retrying) R.string.checking_again else R.string.resolution_unavailable),
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            if (actions.retrying) {
                CircularProgressIndicator(Modifier.size(24.dp).testTag("retry_progress"), strokeWidth = 2.dp)
            } else {
                TooltipBox(
                    positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                    tooltip = { PlainTooltip { Text(retry) } },
                    state = rememberTooltipState()
                ) {
                    FilledTonalIconButton(onClick = actions.onRetry, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Refresh, retry)
                    }
                }
            }
        }
    }
}
