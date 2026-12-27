package com.truesight.truesight

import android.content.Context
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.text.Layout
import android.text.Selection
import android.text.Spannable
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.util.TypedValue
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.viewinterop.AndroidView
import java.net.URI

@Composable
internal fun SelectableUrl(url: String, modifier: Modifier, style: TextStyle) {
    val colors = MaterialTheme.colorScheme
    val highlight = LocalTextSelectionColors.current.backgroundColor.toArgb()
    val styled = remember(url, colors.onSurfaceVariant) { highlightedUrl(url, colors.onSurfaceVariant.toArgb()) }
    val density = LocalDensity.current
    val size = with(density) { style.fontSize.toPx() }
    val height = with(density) { style.lineHeight.toPx() }
    val tracking = with(density) { style.letterSpacing.toPx() } / size

    AndroidView(
        modifier = modifier,
        factory = { UrlTextView(it) },
        update = { view ->
            view.setTextColor(colors.onSurface.toArgb())
            view.highlightColor = highlight
            view.setTextSize(TypedValue.COMPLEX_UNIT_PX, size)
            view.letterSpacing = tracking
            val lineExtra = height - view.paint.getFontMetricsInt(null)
            view.setLineSpacing(lineExtra, 1f)
            val inset = (lineExtra / 2).toInt().coerceAtLeast(0)
            view.setPadding(0, inset, 0, inset)
            // Rebinding identical text clears TalkBack's selection during recomposition.
            if (view.boundText !== styled) {
                view.text = styled
                view.boundText = styled
            }
        }
    )
}

private fun highlightedUrl(url: String, queryColor: Int): SpannableString {
    val text = SpannableString(url)
    val uri = runCatching { URI(url.trim()) }.getOrNull()
    val host = uri?.host ?: return text
    if (uri.rawUserInfo != null || uri.scheme.isNullOrBlank()) return text
    val start = url.indexOf(host, url.indexOf("://") + "://".length)
    if (start < 0) return text
    val weight = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        TypefaceSpan(Typeface.create(Typeface.DEFAULT, FontWeight.SemiBold.weight, false))
    } else {
        StyleSpan(Typeface.BOLD)
    }
    text.setSpan(weight, start, start + host.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    val muted = url.indexOfAny(charArrayOf('?', '#'), start + host.length)
    if (muted >= 0) text.setSpan(ForegroundColorSpan(queryColor), muted, url.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    return text
}

// Native movement actions support extending a selection one character at a time.
private class UrlTextView(context: Context) : TextView(context) {
    var boundText: SpannableString? = null

    init {
        setTextIsSelectable(true)
        includeFontPadding = false
        // Layout exposes the same constant on API 23–28, before LineBreaker was public.
        @Suppress("WrongConstant")
        breakStrategy = Layout.BREAK_STRATEGY_SIMPLE
        hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE
        isSaveEnabled = false
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean = if (action == AccessibilityNodeInfo.ACTION_COPY) copySelection() else super.performAccessibilityAction(action, arguments)

    override fun onTextContextMenuItem(id: Int): Boolean = if (id == android.R.id.copy) copySelection() else super.onTextContextMenuItem(id)

    private fun copySelection(): Boolean {
        val start = minOf(selectionStart, selectionEnd)
        val end = maxOf(selectionStart, selectionEnd)
        if (start < 0 || end <= start || end > length()) return false
        if (!copyCleanedUrl(context, text.substring(start, end))) return false
        Selection.setSelection(text as Spannable, end)
        return true
    }
}
