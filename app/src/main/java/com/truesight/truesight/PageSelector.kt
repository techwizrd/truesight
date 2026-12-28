package com.truesight.truesight

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.RadioButton
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.truesight.truesight.shared.PostSource

internal val PostSource.postLabel get() = when (this) {
    PostSource.Discussion -> R.string.discussion
    PostSource.Bluesky -> R.string.bluesky_post
    PostSource.Reddit -> R.string.reddit_post
}

internal val PostSource.cleanedLabel get() = when (this) {
    PostSource.Discussion -> R.string.cleaned_discussion
    PostSource.Bluesky -> R.string.cleaned_bluesky_post
    PostSource.Reddit -> R.string.cleaned_post
}

@Composable
internal fun PageSelector(choice: LinkedPageChoice, enabled: Boolean) {
    val measurer = rememberTextMeasurer()
    val labels = listOf(stringResource(choice.source.postLabel), stringResource(R.string.linked_page))
    val style = MaterialTheme.typography.labelLarge
    val widest = labels.maxOf { measurer.measure(AnnotatedString(it), style).size.width }
    val minimum = with(LocalDensity.current) { widest.toDp() } + 44.dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < minimum * 2) {
            Column(Modifier.selectableGroup()) {
                labels.forEachIndexed { index, label ->
                    val selected = (index == 1) == (choice.selected != null)
                    val action = if (index == 0) choice::selectPost else choice::requestPage
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = action),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        RadioButton(selected = selected, onClick = null, enabled = enabled)
                        Text(label, Modifier.weight(1f), style = style)
                        if (index == 1 && choice.check == PageCheck.Checking) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        }
                    }
                }
            }
        } else {
            SegmentedPages(choice, enabled)
        }
    }
}

@Composable
private fun SegmentedPages(choice: LinkedPageChoice, enabled: Boolean) {
    val linked = choice.selected != null
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        SegmentedButton(
            selected = !linked,
            onClick = choice::selectPost,
            enabled = enabled,
            modifier = Modifier.heightIn(min = 48.dp),
            shape = SegmentedButtonDefaults.itemShape(0, 2)
        ) { Text(stringResource(choice.source.postLabel)) }
        SegmentedButton(
            selected = linked,
            onClick = choice::requestPage,
            enabled = enabled,
            modifier = Modifier.heightIn(min = 48.dp),
            shape = SegmentedButtonDefaults.itemShape(1, 2),
            icon = {
                if (choice.check == PageCheck.Checking) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    SegmentedButtonDefaults.Icon(linked)
                }
            }
        ) { Text(stringResource(R.string.linked_page)) }
    }
}

@Composable
internal fun PageStatus(choice: LinkedPageChoice) {
    val checking = choice.check == PageCheck.Checking
    BackHandler(enabled = checking, onBack = choice::cancelPending)
    val title = when (choice.check) {
        PageCheck.MetadataFailed -> stringResource(R.string.post_check_failed)
        PageCheck.HomepageFailed -> stringResource(R.string.homepage_failed)
        PageCheck.PageFailed -> stringResource(R.string.page_check_failed)
        else -> resolutionTitle(choice.progress)
    }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (checking && choice.destination == null) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        Text(
            title,
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium
        )
        FilledTonalIconButton(onClick = if (checking) choice::cancelPending else choice::requestPage, modifier = Modifier.size(48.dp)) {
            if (checking) {
                Icon(Icons.Default.Close, stringResource(R.string.cancel))
            } else {
                Icon(Icons.Default.Refresh, stringResource(R.string.retry_online))
            }
        }
    }
}
