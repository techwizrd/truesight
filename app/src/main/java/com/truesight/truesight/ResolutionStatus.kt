package com.truesight.truesight

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private const val HOST_FADE_MS = 160

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ResolutionStatus(progress: ResolutionProgress?, onCancel: () -> Unit, retry: (() -> Unit)? = null) {
    val title = if (retry != null && progress != null) stringResource(R.string.check_failed_host, progress.host) else resolutionTitle(progress)
    val hint = when {
        progress == null -> null
        retry != null -> R.string.redirect_retry_hint
        progress.metadata -> R.string.checking_linked_page
        progress.homepage -> R.string.checking_homepage
        else -> R.string.redirect_internet
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 76.dp).animateContentSize(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            if (retry == null) {
                CircularProgressIndicator(Modifier.size(24.dp).testTag("retry_progress"), strokeWidth = 2.dp)
            } else {
                TooltipBox(
                    positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                    tooltip = { PlainTooltip { Text(stringResource(R.string.retry_online)) } },
                    state = rememberTooltipState()
                ) {
                    FilledTonalIconButton(onClick = retry, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Refresh, stringResource(R.string.retry_online))
                    }
                }
            }
        }
        Column(Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }) {
            Crossfade(title to hint, animationSpec = tween(HOST_FADE_MS), label = "redirect-host") { (text, detail) ->
                Column {
                    Text(text, style = MaterialTheme.typography.titleMedium)
                    if (detail != null) {
                        Text(stringResource(detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        FilledTonalIconButton(onClick = onCancel, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Default.Close, stringResource(R.string.cancel))
        }
    }
}

@Composable
internal fun resolutionTitle(progress: ResolutionProgress?): String = when {
    progress == null -> stringResource(R.string.status_cleaning)
    progress.homepage || progress.metadata -> stringResource(R.string.checking_host, progress.host)
    progress.redirects == 0 -> stringResource(R.string.following_host, progress.host)
    else -> stringResource(R.string.redirect_host, progress.redirects, progress.host)
}
