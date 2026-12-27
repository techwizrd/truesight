package com.truesight.truesight

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ClipDescription
import android.content.Context
import android.os.Build
import android.content.ContextWrapper
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.truesight.truesight.ui.theme.TruesightTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LinkResultExtrasTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun shareActionsPreserveOriginalAndCleanedPayloadsAndChooserTitles() {
        val launched = mutableListOf<Intent>()
        val context = object : ContextWrapper(composeRule.activity) {
            override fun startActivity(intent: Intent) {
                launched += intent
            }
        }
        val original = "https://example.com/?utm_source=ad&x=a%2Bb#original"
        val cleaned = "https://example.com/?x=a%2Bb#original"
        composeRule.runOnUiThread {
            assertTrue(shareOriginalUrl(context, original))
            assertTrue(shareCleanedUrl(context, cleaned))
        }
        for ((intent, expected, title) in listOf(
            Triple(launched[0], original, R.string.share_original_link),
            Triple(launched[1], cleaned, R.string.share_clean_link)
        )) {
            assertEquals(Intent.ACTION_CHOOSER, intent.action)
            @Suppress("DEPRECATION")
            val send = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
            assertEquals(expected, send.getStringExtra(Intent.EXTRA_TEXT))
            assertEquals("text/plain", send.type)
            assertEquals(context.getString(title), intent.getStringExtra(Intent.EXTRA_TITLE))
        }
    }

    @Test
    fun menuReviewsEditsAndCancelsWithoutLaunchingExternally() {
        val model = LinkReportViewModel()
        var opened = 0
        composeRule.setContent {
            TruesightTheme {
                LinkResultExtras(onShareOriginal = {}, onReport = {
                    model.open(LinkReportContext("https://example.com/?utm_source=ad", "https://example.com/", 1, 0, false), LinkReportEnvironment(null, null))
                })
                LinkReportDialog(model) { _, _ ->
                    opened++
                    true
                }
            }
        }
        composeRule.onNodeWithTag("link_more_actions").performClick()
        composeRule.onNodeWithText("Report a link").performClick()
        composeRule.onNodeWithTag("link_report_body").performTextReplacement("Redacted report")
        composeRule.runOnIdle {
            assertEquals(0, opened)
            assertEquals("Redacted report", model.body)
        }
        composeRule.onNodeWithContentDescription("Cancel").performClick()
        composeRule.onNodeWithText("Discard").performClick()
        composeRule.runOnIdle {
            assertEquals(null, model.body)
            assertEquals(0, opened)
        }
    }

    @Test
    fun failedNavigationPreservesEditedReportAndSupportsLongReportFallback() {
        val model = LinkReportViewModel()
        model.edit("x".repeat(5000))
        var attemptedCopy = false
        composeRule.setContent {
            TruesightTheme {
                LinkReportDialog(model) { draft, body ->
                    attemptedCopy = draft.copyReport
                    assertEquals("x".repeat(5000), body)
                    false
                }
            }
        }
        composeRule.onNodeWithText("Copy report and open GitHub").performClick()
        composeRule.onNodeWithText("Unable to open GitHub. Your report is still here; try again.").assertIsDisplayed()
        composeRule.runOnIdle {
            assertTrue(attemptedCopy)
            assertEquals("x".repeat(5000), model.body)
        }
    }

    @Test
    fun longReportCopiesFullReviewedBodyAndOpensOnlyTheFixedDraftPage() {
        val launched = mutableListOf<Intent>()
        val context = object : ContextWrapper(composeRule.activity) {
            override fun startActivity(intent: Intent) {
                launched += intent
            }
        }
        // Android only permits reading the clipboard after the activity window has focus.
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.runOnUiThread { composeRule.activity.hasWindowFocus() }
        }
        val report = "Reviewed report: https://example.com/?x=" + "a".repeat(5000)
        composeRule.runOnUiThread {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val originalClip = clipboard.primaryClip
            try {
                assertTrue(openLinkReport(context, prepareIssueDraft(report), report))
                assertEquals(report, clipboard.primaryClip!!.getItemAt(0).text.toString())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    assertTrue(clipboard.primaryClipDescription!!.extras!!.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE))
                }
                assertEquals(Intent.ACTION_VIEW, launched.single().action)
                assertEquals("github.com", launched.single().data!!.host)
                assertEquals("/techwizrd/truesight/issues/new", launched.single().data!!.path)
                assertFalse(launched.single().data!!.queryParameterNames.contains("body"))
            } finally {
                clipboard.setPrimaryClip(originalClip ?: ClipData.newPlainText("", ""))
            }
        }
    }

    @Test
    fun missingBrowserDoesNotReportSuccessfulNavigation() {
        val context = object : ContextWrapper(composeRule.activity) {
            override fun startActivity(intent: Intent) {
                throw ActivityNotFoundException()
            }
        }
        composeRule.runOnUiThread {
            assertFalse(openLinkReport(context, prepareIssueDraft("Reviewed report"), "Reviewed report"))
        }
    }
}
