package com.truesight.truesight

import android.content.Intent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class ResultRecreationTest {
    @get:Rule val composeRule = createEmptyComposeRule()

    private fun shareIntent(activity: Class<*>) = Intent(ApplicationProvider.getApplicationContext(), activity).apply {
        action = Intent.ACTION_SEND
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, "https://example.com/story?utm_source=demo&id=42")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun expandComparison() {
        composeRule.waitUntilAtLeastOneExists(hasTestTag("result_cleaned_url"), timeoutMillis = 10_000)
        composeRule.onNodeWithText("Compare with original").performClick()
        composeRule.onNodeWithTag("result_original_url").assertIsDisplayed()
    }

    @Test
    fun restoresInlineSettingsAndScrollPosition() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.onNodeWithContentDescription("Open settings").performClick()
            composeRule.onNodeWithText("Reddit").performScrollTo().performClick()
            composeRule.onNodeWithContentDescription("Reddit, Find linked pages").performScrollTo()
            scenario.recreate()
            composeRule.onNodeWithContentDescription("Reddit, Find linked pages").assertIsDisplayed()
            composeRule.onNodeWithContentDescription("Back to cleaner").performClick()
            composeRule.onNodeWithContentDescription("Open settings").assertIsDisplayed()
        }
    }

    @Test
    fun settingsReportReviewsEditsWithoutIncludingTheLastLink() {
        ActivityScenario.launch<MainActivity>(shareIntent(MainActivity::class.java)).use { scenario ->
            expandComparison()
            composeRule.onNodeWithContentDescription("Open settings").performClick()
            composeRule.onNodeWithText("Report an issue").performScrollTo().performClick()
            composeRule.onNodeWithText("Steps to reproduce:", substring = true).assertExists()
            composeRule.onNodeWithText("Remove both links").assertDoesNotExist()
            composeRule.onNodeWithText("Open GitHub draft").assertIsDisplayed()
            composeRule.onNodeWithTag("link_report_body").performTextReplacement("Edited general issue")
            scenario.recreate()
            composeRule.onNodeWithText("Edited general issue").assertExists()
            composeRule.onNodeWithContentDescription("Cancel").performClick()
            composeRule.onNodeWithText("Discard").performClick()
            composeRule.onNodeWithTag("link_report_body").assertDoesNotExist()
            composeRule.onNodeWithContentDescription("Back to cleaner").assertIsDisplayed()
            composeRule.onNodeWithText("Report an issue").assertIsDisplayed()
        }
    }

    @Test
    fun shareKeepsCompletedRequestAndComparison() {
        ActivityScenario.launch<ShareOverlayActivity>(shareIntent(ShareOverlayActivity::class.java)).use { scenario ->
            expandComparison()
            lateinit var before: ShareOverlayUiState
            scenario.onActivity { before = ViewModelProvider(it)[ShareOverlayViewModel::class.java].uiState }
            scenario.recreate()
            composeRule.onNodeWithTag("result_original_url").assertIsDisplayed()
            scenario.onActivity { assertSame(before, ViewModelProvider(it)[ShareOverlayViewModel::class.java].uiState) }
        }
    }

    @Test
    fun standaloneKeepsCompletedRequestAndComparison() {
        ActivityScenario.launch<MainActivity>(shareIntent(MainActivity::class.java)).use { scenario ->
            expandComparison()
            lateinit var before: CleanerUiState
            scenario.onActivity { before = ViewModelProvider(it)[CleanerViewModel::class.java].uiState }
            scenario.recreate()
            composeRule.onNodeWithTag("result_original_url").assertIsDisplayed()
            scenario.onActivity { assertSame(before, ViewModelProvider(it)[CleanerViewModel::class.java].uiState) }
        }
    }
}
