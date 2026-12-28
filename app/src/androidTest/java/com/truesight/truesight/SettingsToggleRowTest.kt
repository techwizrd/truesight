package com.truesight.truesight

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.platform.testTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.truesight.truesight.ui.theme.TruesightTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsToggleRowTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun advancedTimeoutCacheAndClearRespectOnlineChecks() {
        val store = CleanerSettingsStore(composeRule.activity)
        val original = store.loadPolicy()
        try {
            store.savePolicy(CleanerPolicy(remoteResolutionEnabled = true))
            composeRule.setContent { TruesightTheme { LinkStripperApp(null) } }
            composeRule.onNodeWithContentDescription("Open settings").performClick()
            composeRule.onNodeWithText("Advanced").performScrollTo().performClick()
            val input = composeRule.onNodeWithTag("advanced_value")
            val save = composeRule.onNodeWithText("Save")
            composeRule.onNodeWithText("Resolution timeout · 4 seconds").performScrollTo().performClick()
            for (invalid in listOf("0", "31")) {
                input.performTextReplacement(invalid)
                save.assertIsNotEnabled()
            }
            input.performTextReplacement("30")
            save.performClick()
            composeRule.onNodeWithText("Cache duration · 10 minutes").performScrollTo().performClick()
            input.performTextReplacement("61")
            save.assertIsNotEnabled()
            input.performTextReplacement("0")
            save.performClick()
            val master = composeRule.onNodeWithTag("online_checks")
            val timeout = composeRule.onNodeWithText("Resolution timeout · 30 seconds")
            val cache = composeRule.onNodeWithText("Cache duration · Off")
            master.performScrollTo().performClick()
            timeout.assertIsNotEnabled()
            cache.assertIsNotEnabled()
            val before = store.loadPolicy()
            composeRule.onNodeWithText("Clear resolution cache").performScrollTo().performClick()
            composeRule.onNodeWithText("Resolution cache cleared").assertIsDisplayed()
            composeRule.runOnIdle { assertTrue(store.loadPolicy() == before) }
            master.performScrollTo().performClick()
            timeout.assertIsEnabled()
            cache.performScrollTo().assertIsEnabled().performClick()
            composeRule.onNodeWithText("Use default").performScrollTo().performClick()
            composeRule.onNodeWithText("Cache duration · 10 minutes").assertExists()
        } finally {
            store.savePolicy(original)
        }
    }

    @Test
    fun advancedLimitsValidateAndPreserveTheDisabledNetworkChoice() {
        val store = CleanerSettingsStore(composeRule.activity)
        val original = store.loadPolicy()
        try {
            store.savePolicy(CleanerPolicy(remoteResolutionEnabled = true))
            composeRule.setContent { TruesightTheme { LinkStripperApp(null) } }
            composeRule.onNodeWithContentDescription("Open settings").performClick()
            composeRule.onNodeWithText("Advanced").performScrollTo().performClick()
            composeRule.onNodeWithText("Network redirects · 5").performScrollTo().performClick()
            val input = composeRule.onNodeWithTag("advanced_value")
            val save = composeRule.onNodeWithText("Save")
            for (invalid in listOf("", "0", "-1", "256", "1.5", "999999999999")) {
                input.performTextReplacement(invalid)
                save.assertIsNotEnabled()
            }
            input.performTextReplacement("255")
            save.assertIsEnabled().performClick()
            val master = composeRule.onNodeWithTag("online_checks")
            master.performScrollTo().performClick()
            val network = composeRule.onNodeWithText("Network redirects · 255")
            network.performScrollTo().assertIsNotEnabled()
            composeRule.onNodeWithText("Embedded redirects · 5").performScrollTo().performClick()
            input.performTextReplacement("1")
            save.performClick()
            master.performScrollTo().performClick()
            network.performScrollTo().assertIsEnabled()
            composeRule.onNodeWithText("Embedded redirects · 1").assertExists()
            network.performClick()
            composeRule.onNodeWithText("Use default").performScrollTo().performClick()
            composeRule.onNodeWithText("Network redirects · 5").assertExists()
            composeRule.runOnIdle { assertTrue(store.loadPolicy().embeddedRedirectDepth == 1) }
        } finally {
            store.savePolicy(original)
        }
    }

    @Test
    fun summariesDistinguishEveryCombination() {
        val summaries = mutableSetOf<Int>()
        for (redirect in listOf(true, false)) {
            for (home in listOf(true, false)) {
                for (pages in listOf(true, false)) {
                    val policy = CleanerPolicy(
                        remoteResolutionEnabled = true,
                        followRedirectsEnabled = redirect,
                        homepageChecksEnabled = home,
                        findLinkedPagesEnabled = pages
                    )
                    assertTrue(summaries.add(onlineSummary(policy)))
                    assertTrue(onlineSummary(policy.copy(remoteResolutionEnabled = false)) == R.string.online_checks_disabled)
                }
            }
        }
    }

    @Test
    fun onlineChecksHaveOneStableAccessibleSwitchAndStateSpecificText() {
        var checked by mutableStateOf(true)
        composeRule.setContent {
            TruesightTheme { OnlineChecks(checked) { checked = it } }
        }
        val control = composeRule.onNodeWithContentDescription("Online checks")
        composeRule.onAllNodes(isToggleable()).assertCountEquals(1)
        composeRule.onNodeWithText("Online checks are on", useUnmergedTree = true).assertIsDisplayed()
        control.assertIsOn().performClick()
        control.assertIsOff()
        composeRule.onNodeWithText("Online checks are off", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("No websites are contacted", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("How checks work").performClick()
        composeRule.onNodeWithText("No cookies or accounts", substring = true).assertIsDisplayed()
        control.performClick().assertIsOn()
        composeRule.onNodeWithText("remove tracking redirects", substring = true).assertIsDisplayed()
    }

    @Test
    fun onlineSwitchPreservesServiceChoices() {
        val store = CleanerSettingsStore(composeRule.activity)
        val original = store.loadPolicy()
        val initial = original.copy(remoteResolutionEnabled = true, redditStripEnabled = false)
        try {
            store.savePolicy(initial)
            composeRule.setContent { TruesightTheme { LinkStripperApp(null) } }
            composeRule.onNodeWithContentDescription("Open settings").performClick()
            composeRule.onNodeWithTag("online_checks").performClick().assertIsOff()
            composeRule.runOnIdle { assertTrue(store.loadPolicy() == initial.copy(remoteResolutionEnabled = false)) }
            composeRule.onNodeWithText("Reddit").performScrollTo().performClick()
            composeRule.onNodeWithContentDescription("Reddit, Strip parameters").performScrollTo().assertIsOff().performClick()
            composeRule.runOnIdle { assertTrue(store.loadPolicy() == initial.copy(remoteResolutionEnabled = false, redditStripEnabled = true)) }
        } finally {
            store.savePolicy(original)
        }
    }

    @Test
    fun onlineControlsReflectParentsAndRestoreMixedChoices() {
        val store = CleanerSettingsStore(composeRule.activity)
        val original = store.loadPolicy()
        val mixed = CleanerPolicy(remoteResolutionEnabled = true, homepageChecksEnabled = false, redditRedirectEnabled = false)
        try {
            store.savePolicy(mixed)
            composeRule.setContent { TruesightTheme { LinkStripperApp(null) } }
            composeRule.onNodeWithContentDescription("Open settings").performClick()
            val master = composeRule.onNodeWithTag("online_checks")
            val redirects = composeRule.onNodeWithText("Follow redirects")
            val pages = composeRule.onNodeWithText("Find linked pages")
            val home = composeRule.onNodeWithText("Check site homepages")
            val reddit = composeRule.onNodeWithText("Reddit")
            val redditPages = composeRule.onNodeWithContentDescription("Reddit, Find linked pages")
            master.performClick()
            for (row in listOf(redirects, pages, home)) row.assertIsNotEnabled().assertIsOff()
            reddit.performScrollTo().performClick()
            redditPages.performScrollTo().assertIsNotEnabled().assertIsOff()
            composeRule.onNodeWithContentDescription("Reddit, Remove tracking redirects").assertIsEnabled().assertIsOn()
            master.performScrollTo().performClick()
            redirects.assertIsEnabled().assertIsOn()
            home.assertIsEnabled().assertIsOff()
            pages.assertIsEnabled().assertIsOn().performClick()
            redditPages.performScrollTo().assertIsNotEnabled().assertIsOff()
            pages.performScrollTo().performClick()
            redditPages.performScrollTo().assertIsEnabled().assertIsOn()
            composeRule.onNodeWithContentDescription("Reddit, Follow redirects").assertIsEnabled().assertIsOff()
            composeRule.runOnIdle { assertTrue(store.loadPolicy() == mixed) }
        } finally {
            store.savePolicy(original)
        }
    }

    @Test
    fun ruleSectionsExpandIndependentlyAndKeepTheirStateAcrossPrivacy() {
        composeRule.setContent { TruesightTheme { LinkStripperApp(null) } }
        composeRule.onNodeWithContentDescription("Open settings").performClick()
        val general = composeRule.onNodeWithText("General tracking")
        val reddit = composeRule.onNodeWithText("Reddit")
        val collapsed = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Collapsed")
        val expanded = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Expanded")
        general.performScrollTo().assert(collapsed).performClick().assert(expanded)
        reddit.performScrollTo().assert(collapsed).performClick().assert(expanded)
        composeRule.onNodeWithText("Privacy policy").performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("Back to settings").performClick()
        composeRule.onNodeWithText("Privacy policy").assertIsDisplayed()
        reddit.assert(expanded).performScrollTo().performClick().assert(collapsed)
        composeRule.onNodeWithContentDescription("Reddit, Strip parameters").assertDoesNotExist()
        general.assert(expanded)
        composeRule.onNodeWithText("Strip UTM parameters (utm_*)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back to cleaner").performClick()
        composeRule.onNodeWithContentDescription("Open settings").assertIsDisplayed()
    }

    @Test
    fun noticeBackLabelsIdentifyTheActualDestinationAndRetainSearch() {
        composeRule.setContent { TruesightTheme { LinkStripperApp(null) } }
        composeRule.onNodeWithContentDescription("Open settings").performClick()
        composeRule.onNodeWithText("Open-source notices").performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("Back to settings").assertIsDisplayed()
        composeRule.onNodeWithText("Attributions").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        composeRule.onNodeWithText("Search notices").performTextReplacement("undereye")
        composeRule.onNodeWithText("Google Material Symbols · undereye").performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("Back to notices").performClick()
        composeRule.onNodeWithText("undereye").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back to settings").performClick()
        composeRule.onNodeWithTag("online_checks").assertExists()
    }

    @Test
    fun tappingLabelRowTogglesSwitchState() {
        var checked by mutableStateOf(false)

        composeRule.setContent {
            TruesightTheme {
                SettingsToggleRow(
                    labelResId = R.string.setting_strip_utm,
                    checked = checked,
                    modifier = Modifier.testTag("settings_toggle_row"),
                    onCheckedChange = { checked = it }
                )
            }
        }

        composeRule.onNodeWithTag("settings_toggle_row").performClick()
        composeRule.runOnIdle { assertTrue(checked) }
        composeRule.onAllNodes(isToggleable()).assertCountEquals(1)
        composeRule.onNodeWithTag("settings_toggle_row").assertIsOn()

        composeRule.onNodeWithTag("settings_toggle_row").performClick()
        composeRule.runOnIdle { assertFalse(checked) }
    }
}
