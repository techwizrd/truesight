package com.truesight.truesight

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
internal fun LinkResultSheetContent(
    result: LinkReportContext,
    maxHeight: Dp,
    actions: LinkResultCallbacks,
    enabled: Boolean = true,
    tagPrefix: String = "cleaner_action_",
    feedbackResId: Int? = null
) {
    Column(
        modifier = Modifier.heightIn(max = maxHeight).padding(horizontal = 16.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LinkResultHeader(result, actions, enabled)
        LinkResultComparison(
            result,
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
        )
        HorizontalDivider()
        LinkResultActions(actions, enabled, tagPrefix)
        AnimatedVisibility(visible = feedbackResId != null, enter = fadeIn(), exit = fadeOut()) {
            val feedback = feedbackResId ?: return@AnimatedVisibility
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                tonalElevation = 1.dp,
                modifier = Modifier.testTag("${tagPrefix}feedback")
            ) {
                Text(
                    stringResource(feedback),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
internal fun LinkResultHeader(result: LinkReportContext, actions: LinkResultCallbacks, enabled: Boolean = true) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = cleanedSummaryText(LocalContext.current, result.paramsRemoved, result.redirectsFollowed),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f)
        )
        LinkResultExtras(enabled, actions.onShareOriginal, actions.onReport)
    }
}

@Composable
internal fun LinkResultComparison(result: LinkReportContext, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (result.resolutionUnavailable) {
            Text(
                stringResource(R.string.resolution_unavailable),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(stringResource(R.string.original_url), style = MaterialTheme.typography.labelMedium)
        ScrollableUrlText(
            text = result.originalUrl,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.testTag("result_original_url")
        )
        Text(stringResource(R.string.cleaned_url), style = MaterialTheme.typography.labelMedium)
        ScrollableUrlText(
            text = result.cleanedUrl,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.testTag("result_cleaned_url")
        )
    }
}

@Composable
internal fun LinkResultActions(
    actions: LinkResultCallbacks,
    enabled: Boolean = true,
    tagPrefix: String = "cleaner_action_"
) {
    val labels = listOf(stringResource(R.string.share), stringResource(R.string.copy), stringResource(R.string.open))
    val callbacks = listOf(actions.onShare, actions.onCopy, actions.onOpen)
    val tags = listOf("share", "copy", "open")
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current
    val labelWidth = labels.maxOf { measurer.measure(AnnotatedString(it), style).size.width }
    val minimumWidth = with(density) { labelWidth.toDp() } + 48.dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = ((maxWidth + 8.dp) / (minimumWidth + 8.dp)).toInt().coerceIn(1, labels.size)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            labels.indices.toList().chunked(columns).forEach { indices ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    indices.forEach { index ->
                        val buttonModifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("$tagPrefix${tags[index]}")
                        if (index == 0) {
                            Button(onClick = callbacks[index], enabled = enabled, modifier = buttonModifier) {
                                Text(labels[index])
                            }
                        } else {
                            OutlinedButton(onClick = callbacks[index], enabled = enabled, modifier = buttonModifier) {
                                Text(labels[index])
                            }
                        }
                    }
                }
            }
        }
    }
}
