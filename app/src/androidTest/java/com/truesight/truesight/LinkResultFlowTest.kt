package com.truesight.truesight

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.onAllNodesWithTag("link_more_actions").onLast().assertIsDisplayed()
    }

    @Test
    fun unchangedShareOverlayResultCanStillBeReportedWithoutDismissing() {
        composeRule.setContent {
            TruesightTheme { ShareActionSheet("https://example.com/?id=42", onFinish = {}) }
        }
        openReport()
        composeRule.onNodeWithTag("link_report_body").assertTextContains("Parameters removed: 0", substring = true)
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.onNodeWithTag("share_overlay_action_share").assertIsDisplayed()
    }

    private fun openReport() {
        composeRule.waitUntilAtLeastOneExists(hasTestTag("link_more_actions"), timeoutMillis = 10_000)
        composeRule.onAllNodesWithTag("link_more_actions").onLast().performClick()
        composeRule.onNodeWithText("Share original link").assertIsDisplayed()
        composeRule.onNodeWithText("Report a link").performClick()
        composeRule.onNodeWithText("GitHub issues are public. Review this report and remove private information before continuing. You will submit the issue yourself on GitHub.").assertIsDisplayed()
    }
}
