package com.truesight.truesight

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.test.performScrollTo
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withText
import com.truesight.truesight.ui.theme.TruesightTheme
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class LinkedPageTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val post = "https://www.reddit.com/r/test/comments/abc123/story/"
    private val target = "https://go.example/visit?utm_source=reddit"
    private val page = "https://example.com/article?id=42"

    @Test fun largeTextSupportsRapidSwitchesAndPartialHomepageRetry() {
        val settings = CleanerSettingsStore(rule.activity)
        val original = settings.loadPolicy()
        settings.savePolicy(CleanerPolicy(remoteResolutionEnabled = true))
        try {
            var calls = 0
            rule.setContent {
                val scope = rememberCoroutineScope()
                val choice = remember {
                    LinkedPageChoice(scope, settings, post, UrlCleaner.CleanedLinkResult(post, 0, 0, linkedPage = target)) { _, _, _, _ ->
                        val failed = ++calls == 1
                        UrlCleaner.CleanedLinkResult(page, 1, 1, resolutionUnavailable = failed, homepageFailed = failed)
                    }
                }
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                    TruesightTheme {
                        Box(Modifier.width(300.dp)) {
                            ReadyResult(
                                LinkReportContext(post, post, 0, 0, false),
                                430.dp,
                                {},
                                completedCheck = null,
                                online = OnlineRetry(null, false, {}, choice)
                            )
                        }
                    }
                }
            }
            val external = rule.onNodeWithText("Linked page")
            val discussion = rule.onNodeWithText("Reddit post")
            external.performScrollTo().performClick().assertIsSelected()
            rule.onNodeWithText("Some tracking parameters may remain.").performScrollTo().assertIsDisplayed()
            rule.onNodeWithContentDescription("Retry online check").performScrollTo().performClick()
            repeat(4) {
                discussion.performScrollTo().performClick().assertIsSelected()
                external.performScrollTo().performClick().assertIsSelected()
            }
            rule.onNodeWithTag("share_overlay_action_copy").performScrollTo().assertIsDisplayed()
            assertEquals(2, calls)
        } finally {
            settings.savePolicy(original)
        }
    }

    @Test fun discussionsAndCardsSwitchWithoutRedditChecks() {
        val settings = CleanerSettingsStore(rule.activity)
        val original = settings.loadPolicy()
        settings.savePolicy(CleanerPolicy(remoteResolutionEnabled = true, redditRedirectEnabled = false))
        val sources = listOf(
            "https://news.ycombinator.com/item?id=123" to "Discussion",
            "https://lobste.rs/s/abc123/story" to "Discussion",
            "https://bsky.app/profile/example.com/post/abc" to "Bluesky post"
        )
        val input = mutableStateOf(sources.first().first)
        try {
            rule.setContent {
                val scope = rememberCoroutineScope()
                val url = input.value
                val choice = remember(url) {
                    LinkedPageChoice(scope, settings, url, UrlCleaner.CleanedLinkResult(url, 0, 0, linkedPage = target)) { _, _, _, _ ->
                        UrlCleaner.CleanedLinkResult(page, 1, 1)
                    }
                }
                TruesightTheme {
                    ShareOverlaySheet(
                        ShareOverlayUiState(originalUrl = url, cleanedUrl = url, pageChoice = choice, hasUrlInInput = true),
                        onDismiss = {},
                        onReport = {}
                    )
                }
            }
            for ((url, label) in sources) {
                rule.runOnIdle { input.value = url }
                rule.onNodeWithText(label).assertIsSelected()
                rule.onNodeWithText("Linked page").performClick().assertIsSelected()
                onView(withText(page)).check(matches(isDisplayed()))
                rule.onNodeWithText(label).performClick().assertIsSelected()
                onView(withText(url)).check(matches(isDisplayed()))
            }
        } finally {
            settings.savePolicy(original)
        }
    }

    @Test fun keepsPostDuringCancellationFailureAndRetry() {
        val settings = CleanerSettingsStore(rule.activity)
        val original = settings.loadPolicy()
        settings.savePolicy(CleanerPolicy(remoteResolutionEnabled = true))
        try {
            var calls = 0
            rule.setContent {
                val scope = rememberCoroutineScope()
                val choice = remember {
                    LinkedPageChoice(scope, settings, post, UrlCleaner.CleanedLinkResult(post, 1, 0, linkedPage = target)) { _, _, _, _ ->
                        when (++calls) {
                            1 -> awaitCancellation()
                            2 -> UrlCleaner.CleanedLinkResult(target, 0, 0, resolutionUnavailable = true)
                            else -> UrlCleaner.CleanedLinkResult(page, 2, 1)
                        }
                    }
                }
                TruesightTheme {
                    ShareOverlaySheet(
                        ShareOverlayUiState(
                            originalUrl = "$post?share_id=test",
                            cleanedUrl = post,
                            paramsRemoved = 1,
                            pageChoice = choice,
                            hasUrlInInput = true
                        ),
                        onDismiss = {},
                        onReport = {}
                    )
                }
            }
            val postButton = rule.onNodeWithText("Reddit post")
            val pageButton = rule.onNodeWithText("Linked page")
            postButton.assertIsSelected()
            assertEquals(0, calls)
            pageButton.performClick()
            rule.onNodeWithContentDescription("Cancel").performClick()
            pageButton.performClick()
            rule.onNodeWithText("Couldn’t check the linked page.").assertIsDisplayed()
            onView(withText(post)).check(matches(isDisplayed()))
            rule.onNodeWithContentDescription("Retry online check").performClick()
            pageButton.assertIsSelected()
            onView(withText(page)).check(matches(isDisplayed()))
            onView(withText(target)).check(matches(isDisplayed()))
            rule.onNodeWithTag("share_overlay_action_copy").assertIsDisplayed()
            postButton.performClick()
            onView(withText(post)).check(matches(isDisplayed()))
            pageButton.performClick()
            pageButton.assertIsSelected()
            assertEquals(3, calls)
        } finally {
            settings.savePolicy(original)
        }
    }
}
