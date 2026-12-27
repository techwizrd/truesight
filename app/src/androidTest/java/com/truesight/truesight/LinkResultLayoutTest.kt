package com.truesight.truesight

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withText
import com.truesight.truesight.ui.theme.TruesightTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LinkResultLayoutTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()
    private val actions = LinkResultCallbacks({}, {}, {}, {}, {})

    @Test
    fun actionsUseOneRowAndWrapForNarrowLargeText() {
        var width by mutableStateOf(320.dp)
        var fontScale by mutableStateOf(1f)
        var copied = 0
        composeRule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                TruesightTheme {
                    Box(Modifier.width(width)) {
                        LinkResultActions(actions.copy(onCopy = { copied++ }))
                    }
                }
            }
        }
        val share = composeRule.onNodeWithTag("cleaner_action_share")
        val copy = composeRule.onNodeWithTag("cleaner_action_copy")
        val open = composeRule.onNodeWithTag("cleaner_action_open")
        assertEquals(share.fetchSemanticsNode().boundsInRoot.top, copy.fetchSemanticsNode().boundsInRoot.top)
        assertEquals(share.fetchSemanticsNode().boundsInRoot.top, open.fetchSemanticsNode().boundsInRoot.top)
        composeRule.runOnIdle {
            width = 240.dp
            fontScale = 2f
        }
        share.assertIsDisplayed()
        copy.assertIsDisplayed()
        open.assertIsDisplayed()
        val shareBounds = share.fetchSemanticsNode().boundsInRoot
        val copyBounds = copy.fetchSemanticsNode().boundsInRoot
        val openBounds = open.fetchSemanticsNode().boundsInRoot
        // Font metrics differ across Android versions; two columns are valid too.
        assertTrue(openBounds.top > shareBounds.top)
        assertTrue(copyBounds.top >= shareBounds.bottom || copyBounds.left >= shareBounds.right)
        assertTrue(openBounds.top >= copyBounds.bottom || openBounds.left >= copyBounds.right)
        copy.performClick()
        composeRule.runOnIdle { assertEquals(1, copied) }
    }

    @Test
    fun comparisonScrollsWhileHeaderAndFooterStayVisibleInBothThemes() {
        val original = "https://example.com/path?" + "utm_source=campaign&".repeat(1200) + "id=42"
        val result = LinkReportContext(original, "https://example.com/path?id=42", 1200, 0, true)
        var dark by mutableStateOf(false)
        composeRule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 1.5f)) {
                TruesightTheme(darkTheme = dark) {
                    Box(Modifier.width(520.dp)) {
                        Surface { LinkResultSheetContent(result, 300.dp, actions) }
                    }
                }
            }
        }
        composeRule.onNodeWithText("Compare with original").performScrollTo().performClick()
        for (darkTheme in listOf(false, true)) {
            composeRule.runOnIdle { dark = darkTheme }
            composeRule.onNodeWithContentDescription("More actions").assertIsDisplayed()
            composeRule.onNodeWithTag("result_original_url").performScrollTo().assertIsDisplayed()
            onView(withText(original)).check(matches(isDisplayed()))
            composeRule.onNodeWithTag("result_cleaned_url").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("cleaner_action_share").assertIsDisplayed()
            composeRule.onNodeWithTag("cleaner_action_copy").assertIsDisplayed()
            composeRule.onNodeWithTag("cleaner_action_open").assertIsDisplayed()
        }
    }

    @Test
    fun shortLandscapeWindowKeepsDestinationAndActionsReachableAtDoubleTextSize() {
        val result = LinkReportContext("https://example.com/?utm_source=ad", "https://example.com/", 1, 0, false)
        composeRule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 2f)) {
                TruesightTheme { LinkResultSheetContent(result, 200.dp, actions, onEdit = {}) }
            }
        }
        composeRule.onNodeWithTag("result_cleaned_url").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Edit link").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("cleaner_action_copy").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun wrappedActionsLeaveRoomForTheWholeDestinationAtDoubleTextSize() {
        val result = LinkReportContext("https://example.com/story?utm_source=ad&id=42", "https://example.com/story?id=42", 1, 0, false)
        composeRule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 2f)) {
                TruesightTheme {
                    Box(Modifier.width(280.dp)) {
                        LinkResultSheetContent(result, 420.dp, actions, onEdit = {})
                    }
                }
            }
        }
        onView(withText(result.cleanedUrl)).check(matches(androidx.test.espresso.matcher.ViewMatchers.isCompletelyDisplayed()))
        composeRule.onNodeWithText("Compare with original").performScrollTo().performClick()
        composeRule.onNodeWithTag("result_original_url").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Edit link").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun retryPreservesLocalActionsUntilChecksSucceed() {
        var state by mutableStateOf(
            ShareOverlayUiState(
                originalUrl = "https://example.com/?utm_source=ad",
                cleanedUrl = "https://example.com/",
                paramsRemoved = 1,
                hasUrlInInput = true,
                resolutionUnavailable = true
            )
        )
        composeRule.setContent {
            TruesightTheme {
                ShareOverlaySheet(
                    state,
                    onRetry = { state = state.copy(retrying = true) },
                    onDismiss = {},
                    onReport = {}
                )
            }
        }
        val retry = composeRule.onNodeWithContentDescription("Retry online check")
        composeRule.onNodeWithText("Cleaned locally").assertIsDisplayed()
        retry.performClick()
        retry.assertDoesNotExist()
        composeRule.onNodeWithTag("retry_progress").assertIsDisplayed()
        composeRule.onNodeWithTag("share_overlay_action_copy").assertIsDisplayed()
        onView(withText("https://example.com/")).check(matches(isDisplayed()))
        composeRule.runOnIdle { state = state.copy(retrying = false) }
        retry.assertIsDisplayed().performClick()
        composeRule.runOnIdle { state = state.copy(retrying = false, resolutionUnavailable = false) }
        retry.assertDoesNotExist()
        composeRule.onNodeWithTag("retry_progress").assertDoesNotExist()
        composeRule.onNodeWithText("Cleaned locally").assertDoesNotExist()
    }

    @Test
    fun redirectsUpdateOneSheetAndCancelRemainsAvailable() {
        var state by mutableStateOf(ShareOverlayUiState(hasUrlInInput = true, progress = ResolutionProgress("share.google.com", 0)))
        var cancelled = false
        composeRule.setContent {
            TruesightTheme { ShareOverlaySheet(state, onDismiss = { cancelled = true }, onReport = {}) }
        }
        composeRule.onNodeWithText("Following share.google.com").assertIsDisplayed()
        val spinner = composeRule.onNodeWithTag("retry_progress")
        val id = spinner.fetchSemanticsNode().id
        listOf("redirect.example", "example.com").forEachIndexed { index, host ->
            composeRule.runOnIdle { state = state.copy(progress = ResolutionProgress(host, index + 1)) }
            composeRule.onNodeWithText("Redirect ${index + 1} · $host").assertIsDisplayed()
            assertEquals(id, spinner.fetchSemanticsNode().id)
        }
        composeRule.onNodeWithContentDescription("Cancel").performClick()
        composeRule.runOnIdle { assertTrue(cancelled) }
    }

    @Test
    fun loadingAndNoUrlStatesHaveNoResultActions() {
        var state by mutableStateOf(ShareOverlayUiState(hasUrlInInput = true))
        composeRule.setContent {
            TruesightTheme { ShareOverlaySheet(state, onDismiss = {}, onReport = {}) }
        }
        composeRule.onNodeWithText("Resolving and cleaning link…").assertIsDisplayed()
        composeRule.onNodeWithTag("link_more_actions").assertDoesNotExist()
        composeRule.runOnIdle { state = state.copy(hasUrlInInput = false) }
        composeRule.onNodeWithText("No URL found in the text.").assertIsDisplayed()
        composeRule.onNodeWithTag("share_overlay_action_share").assertDoesNotExist()
    }
}
