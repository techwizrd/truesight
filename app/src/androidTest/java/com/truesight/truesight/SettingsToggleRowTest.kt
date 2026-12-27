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
        composeRule.onNodeWithText("without following redirects", substring = true).assertIsDisplayed()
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
