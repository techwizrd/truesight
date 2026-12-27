package com.truesight.truesight

import android.animation.ValueAnimator
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.truesight.truesight.ui.theme.TruesightTheme
import org.junit.Rule
import org.junit.Test

class CompletionHeadlineTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val original = "https://example.com/?utm_source=demo"
    private val loading = ShareOverlayUiState(
        originalUrl = original,
        hasUrlInInput = true,
        progress = ResolutionProgress("example.com", 0, homepage = true)
    )
    private val success = loading.copy(cleanedUrl = "https://example.com/", paramsRemoved = 1, progress = null)

    @Test
    fun successExposesOneFinalHeadingAndActionsImmediately() {
        val state = mutableStateOf(loading)
        rule.setContent { TruesightTheme { ShareOverlaySheet(state.value, onDismiss = {}, onReport = {}) } }
        rule.onNodeWithTag("retry_progress").assertIsDisplayed()
        rule.mainClock.autoAdvance = false
        state.value = success
        rule.mainClock.advanceTimeBy(96)
        val heading = rule.onNodeWithText("1 parameter removed")
        rule.onNodeWithText("Checking example.com").assertDoesNotExist()
        for (action in listOf("share", "copy", "open")) {
            rule.onNodeWithTag("share_overlay_action_$action").assertIsDisplayed().assertIsEnabled()
        }
        val check = rule.onNodeWithTag("completion_check", useUnmergedTree = true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && ValueAnimator.areAnimatorsEnabled()) {
            check.assertExists()
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            check.assertDoesNotExist()
        }
        rule.mainClock.advanceTimeBy(500)
        check.assertDoesNotExist()
        heading.assertIsDisplayed()
        heading.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }

    @Test
    fun restoredUnchangedAndFailedResultsDoNotShowSuccess() {
        val state = mutableStateOf(success)
        rule.setContent { TruesightTheme { ShareOverlaySheet(state.value, onDismiss = {}, onReport = {}) } }
        val check = rule.onNodeWithTag("completion_check", useUnmergedTree = true)
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(100)
        check.assertDoesNotExist()
        for (result in listOf(success.copy(cleanedUrl = original), success.copy(resolutionUnavailable = true))) {
            state.value = loading
            rule.mainClock.advanceTimeBy(100)
            state.value = result
            rule.mainClock.advanceTimeBy(100)
            check.assertDoesNotExist()
        }
    }
}
