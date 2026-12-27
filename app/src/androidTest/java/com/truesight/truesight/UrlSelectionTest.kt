package com.truesight.truesight

import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import com.truesight.truesight.ui.theme.TruesightTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class UrlSelectionTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()
    private val url = "https://example.com/story?id=42&next=%2F"

    @Test
    fun selectionExtendsByCharacterAndCopiesOnlyTheSelectedRange() {
        composeRule.setContent {
            TruesightTheme { SelectableUrl(url, Modifier, MaterialTheme.typography.bodyLarge) }
        }
        InstrumentationRegistry.getInstrumentation().uiAutomation.waitForIdle(100, 5000)
        onView(withText(url)).check { view, error ->
            if (error != null) throw error
            val text = view as TextView
            text.requestFocus()
            val info = text.createAccessibilityNodeInfo()
            assertEquals(url, info.text.toString())
            assertNull(info.contentDescription)
            assertFalse(info.isEditable)
            val granularities = AccessibilityNodeInfo.MOVEMENT_GRANULARITY_CHARACTER or
                AccessibilityNodeInfo.MOVEMENT_GRANULARITY_WORD or
                AccessibilityNodeInfo.MOVEMENT_GRANULARITY_LINE or
                AccessibilityNodeInfo.MOVEMENT_GRANULARITY_PARAGRAPH or
                AccessibilityNodeInfo.MOVEMENT_GRANULARITY_PAGE
            assertEquals(granularities, info.movementGranularities and granularities)

            val move = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_MOVEMENT_GRANULARITY_INT, AccessibilityNodeInfo.MOVEMENT_GRANULARITY_CHARACTER)
                putBoolean(AccessibilityNodeInfo.ACTION_ARGUMENT_EXTEND_SELECTION_BOOLEAN, true)
            }
            val range = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 8)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, 14)
            }
            assertTrue(text.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, range))
            assertTrue(text.performAccessibilityAction(AccessibilityNodeInfo.ACTION_NEXT_AT_MOVEMENT_GRANULARITY, move))
            assertEquals(8, text.selectionStart)
            assertEquals(15, text.selectionEnd)
            assertTrue(text.performAccessibilityAction(AccessibilityNodeInfo.ACTION_COPY, null))
            assertClipboard("example")
            assertFalse(text.performAccessibilityAction(AccessibilityNodeInfo.ACTION_COPY, null))

            assertTrue(text.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, range))
            assertTrue(text.performAccessibilityAction(AccessibilityNodeInfo.ACTION_PREVIOUS_AT_MOVEMENT_GRANULARITY, move))
            assertTrue(text.onTextContextMenuItem(android.R.id.copy))
            assertClipboard("examp")
        }
    }

    private fun assertClipboard(expected: String) {
        val clip = checkNotNull(composeRule.activity.getSystemService(ClipboardManager::class.java).primaryClip)
        assertEquals(expected, clip.getItemAt(0).text.toString())
        if (Build.VERSION.SDK_INT >= 33) {
            assertTrue(clip.description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true)
        }
    }
}
