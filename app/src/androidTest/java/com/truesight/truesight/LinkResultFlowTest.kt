package com.truesight.truesight

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import com.truesight.truesight.ui.theme.TruesightTheme
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class LinkResultFlowTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var store: CleanerSettingsStore
    private lateinit var previous: CleanerPolicy

    @Before fun useLocalCleaning() {
        store = CleanerSettingsStore(composeRule.activity)
        previous = store.loadPolicy()
        store.savePolicy(CleanerPolicy(remoteResolutionEnabled = false))
    }

    @After fun restoreSettings() {
        store.savePolicy(previous)
    }

    @Test
    fun mainCleanerOffersOriginalSharingAndEditableReport() {
        composeRule.setContent {
            TruesightTheme { LinkStripperApp(SharePayload(1L, "https://example.com/?utm_source=ad&id=42")) }
        }
        openReport()
        composeRule.onNodeWithTag("link_report_body").assertTextContains("https://example.com/?utm_source=ad&id=42", substring = true)
        composeRule.onNodeWithTag("link_report_body").assertTextContains("https://example.com/?id=42", substring = true)
        composeRule.onNodeWithContentDescription("Cancel").performClick()
        composeRule.onAllNodesWithTag("link_more_actions").onLast().assertIsDisplayed()
    }

    @Test
    fun unchangedShareOverlayResultCanStillBeReportedWithoutDismissing() {
        composeRule.setContent {
            TruesightTheme { ShareActionSheet("https://example.com/?id=42", onFinish = {}) }
        }
        composeRule.waitUntilAtLeastOneExists(hasTestTag("result_cleaned_url"), timeoutMillis = 10_000)
        composeRule.onNodeWithText("No changes made").assertIsDisplayed()
        composeRule.onNodeWithTag("result_original_url").assertDoesNotExist()
        openReport()
        composeRule.onNodeWithTag("link_report_body").assertTextContains("Parameters removed: 0", substring = true)
        composeRule.onNodeWithContentDescription("Cancel").performClick()
        composeRule.onNodeWithTag("share_overlay_action_share").assertIsDisplayed()
    }

    @Test
    fun editRestoresDraftAndDisablesPreviousActions() {
        val url = "https://example.com/?utm_source=ad"
        composeRule.setContent { TruesightTheme { LinkStripperApp(SharePayload(1L, url)) } }
        composeRule.waitUntilAtLeastOneExists(hasTestTag("cleaner_action_copy"), timeoutMillis = 10_000)
        composeRule.onNodeWithTag("result_original_url").assertDoesNotExist()
        composeRule.onNodeWithText("Compare with original").performClick()
        composeRule.onNodeWithTag("result_original_url").assertIsDisplayed()
        composeRule.onNodeWithText("Edit link").performClick()
        composeRule.onNodeWithTag("link_input").assertTextContains(url).performTextReplacement("No address here")
        composeRule.onNodeWithText("Clean link").performClick()
        composeRule.onNodeWithText("No URL found in the text.").assertIsDisplayed()
        composeRule.onNodeWithTag("link_input").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.Error, "No URL found in the text.")
        )
        composeRule.onNodeWithTag("cleaner_action_copy").assertDoesNotExist()
    }

    @Test
    fun reportKeepsRemovalConfirmationInPlace() {
        composeRule.setContent {
            TruesightTheme { LinkStripperApp(SharePayload(1L, "https://example.com/?utm_source=ad&id=42")) }
        }
        openReport()
        composeRule.onNodeWithText("Report a link").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        val remove = composeRule.onNodeWithText("Remove both links")
        val id = remove.fetchSemanticsNode().id
        remove.performScrollTo().assertIsDisplayed().performClick()
        val status = composeRule.onNodeWithText("Links removed")
        status.assertIsNotEnabled().assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
        org.junit.Assert.assertEquals(id, status.fetchSemanticsNode().id)
        composeRule.onNodeWithTag("link_report_body").performTextReplacement("https://example.com/?id=42")
        remove.performScrollTo().assertIsDisplayed().performClick()
        status.assertIsNotEnabled()
    }

    private fun openReport() {
        composeRule.waitUntilAtLeastOneExists(hasTestTag("link_more_actions"), timeoutMillis = 10_000)
        composeRule.onAllNodesWithTag("link_more_actions").onLast().performClick()
        composeRule.onNodeWithText("Share original link").assertIsDisplayed()
        composeRule.onNodeWithText("Report a link").performClick()
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.report_public_notice)).assertIsDisplayed()
    }
}
