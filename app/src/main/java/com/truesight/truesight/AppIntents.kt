package com.truesight.truesight

import android.content.ActivityNotFoundException
import android.content.ClipDescription
import android.os.Build
import android.os.PersistableBundle
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.net.toUri

internal fun extractSharedText(intent: Intent?): String? {
    if (intent?.action != Intent.ACTION_SEND) {
        return null
    }

    val type = intent.type ?: return null
    if (!type.startsWith("text/")) {
        return null
    }

    return intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()?.takeIf { it.isNotEmpty() }
}

internal fun copyCleanedUrl(context: Context, text: String): Boolean = try {
    copySensitiveText(context, text, "cleaned_url")
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, context.getString(R.string.copied_to_clipboard), Toast.LENGTH_SHORT).show()
    }
    true
} catch (_: SecurityException) {
    Toast.makeText(context, R.string.copy_failed, Toast.LENGTH_SHORT).show()
    false
}

private fun copySensitiveText(context: Context, text: String, label: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText(label, text)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    }
    clipboard.setPrimaryClip(clip)
}

internal fun copyReportToClipboard(context: Context, report: String): Boolean {
    return try {
        copySensitiveText(context, report, "link_report")
        true
    } catch (_: SecurityException) {
        Toast.makeText(context, R.string.report_copy_failed, Toast.LENGTH_SHORT).show()
        false
    }
}

internal fun shareCleanedUrl(context: Context, url: String, launchAsNewTask: Boolean = false): Boolean = shareUrl(context, url, R.string.share_clean_link, launchAsNewTask)

internal fun shareOriginalUrl(context: Context, url: String, launchAsNewTask: Boolean = false): Boolean = shareUrl(context, url, R.string.share_original_link, launchAsNewTask)

private fun shareUrl(context: Context, url: String, title: Int, launchAsNewTask: Boolean): Boolean {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, url)
    }
    val chooser = Intent.createChooser(sendIntent, context.getString(title))
    if (launchAsNewTask) {
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return try {
        context.startActivity(chooser)
        true
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.unable_to_share_link, Toast.LENGTH_SHORT).show()
        false
    } catch (_: SecurityException) {
        Toast.makeText(context, R.string.unable_to_share_link, Toast.LENGTH_SHORT).show()
        false
    }
}

internal fun openCleanedUrl(context: Context, url: String, launchAsNewTask: Boolean = false): Boolean = openUrl(context, url, launchAsNewTask)

internal fun openUrl(context: Context, url: String, launchAsNewTask: Boolean = false): Boolean {
    val parsed = url.toUri()
    if (parsed.scheme?.lowercase() !in setOf("http", "https") ||
        parsed.host.isNullOrBlank() ||
        parsed.userInfo != null
    ) {
        Toast.makeText(context, context.getString(R.string.unable_to_open_link), Toast.LENGTH_SHORT).show()
        return false
    }
    return try {
        val viewIntent = Intent(Intent.ACTION_VIEW, url.toUri())
        if (launchAsNewTask) {
            viewIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(viewIntent)
        true
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, context.getString(R.string.unable_to_open_link), Toast.LENGTH_SHORT).show()
        false
    } catch (_: SecurityException) {
        Toast.makeText(context, context.getString(R.string.unable_to_open_link), Toast.LENGTH_SHORT).show()
        false
    }
}
