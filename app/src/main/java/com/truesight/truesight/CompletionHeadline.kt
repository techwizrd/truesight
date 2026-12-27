package com.truesight.truesight

import android.animation.ValueAnimator
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private const val FADE_MS = 160
private const val TITLE_OUT_MS = 72
private const val SETTLE_MS = 300
private const val END_MS = 420
private val iconSpace = 34.dp

// Keep only the last committed loading title. A restored result has no predecessor.
private class PreviousCheck(var title: String? = null)

@Composable
internal fun rememberCompletedCheck(loading: Boolean, progress: ResolutionProgress?): String? {
    val previous = remember { PreviousCheck() }
    val current = if (loading && progress != null) resolutionTitle(progress) else null
    val completed = remember(loading) { previous.title.takeUnless { loading } }
    SideEffect { previous.title = current }
    return completed
}

@Composable
internal fun CompletionHeadline(title: String, previous: String?, modifier: Modifier) {
    val style = MaterialTheme.typography.titleLarge
    val context = LocalContext.current
    val animate = remember(previous, title) {
        if (previous == null) {
            false
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ValueAnimator.areAnimatorsEnabled()
        } else {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        }
    }
    if (previous == null) {
        Text(title, modifier, style = style)
        return
    }
    // Give the sheet time to settle so its window event does not swallow the live update.
    var ready by remember(previous, title) { mutableStateOf(false) }
    LaunchedEffect(previous, title) {
        delay(FADE_MS.toLong())
        ready = true
    }
    val heading = modifier.clearAndSetSemantics {
        if (ready) text = AnnotatedString(title)
    }
    if (!animate) {
        Box(heading) { Text(title, style = style) }
        return
    }
    val elapsed = remember(previous, title) { Animatable(0f) }
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(heading, contentAlignment = Alignment.CenterStart) {
        val available = constraints.maxWidth - with(LocalDensity.current) { iconSpace.roundToPx() }
        val fits = measurer.measure(title, style).size.width <= available &&
            measurer.measure(previous, MaterialTheme.typography.titleMedium).size.width <= available
        LaunchedEffect(elapsed) {
            if (fits) {
                elapsed.animateTo(END_MS.toFloat(), tween(END_MS, easing = LinearEasing))
            } else {
                elapsed.snapTo(END_MS.toFloat())
            }
        }
        val time = elapsed.value
        if (fits && time < END_MS) {
            val fade = (time / FADE_MS).coerceAtMost(1f)
            val exit = ((time - SETTLE_MS) / (END_MS - SETTLE_MS)).coerceAtLeast(0f)
            val offset = iconSpace * (1f - FastOutSlowInEasing.transform(exit))
            CompletionIcon(fade, exit)
            Text(
                previous,
                Modifier.graphicsLayer {
                    translationX = iconSpace.toPx()
                    alpha = (1f - time / TITLE_OUT_MS).coerceAtLeast(0f)
                },
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                title,
                Modifier.graphicsLayer {
                    translationX = offset.toPx()
                    alpha = ((time - TITLE_OUT_MS) / (FADE_MS - TITLE_OUT_MS)).coerceIn(0f, 1f)
                },
                style = style
            )
        } else {
            Text(title, style = style)
        }
    }
}

@Composable
private fun CompletionIcon(fade: Float, exit: Float) {
    Box(Modifier.size(24.dp).testTag("completion_check")) {
        if (fade < 1f) {
            CircularProgressIndicator(Modifier.size(24.dp).graphicsLayer { alpha = 1f - fade }, strokeWidth = 2.dp)
        }
        Icon(
            Icons.Default.Check,
            contentDescription = null,
            modifier = Modifier.size(24.dp).graphicsLayer { alpha = fade * (1f - FastOutSlowInEasing.transform(exit)) },
            tint = MaterialTheme.colorScheme.primary
        )
    }
}
