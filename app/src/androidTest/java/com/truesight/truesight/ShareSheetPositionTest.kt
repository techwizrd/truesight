package com.truesight.truesight

import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareSheetPositionTest {
    @Test
    fun shortShareKeepsActionsOnScreenAfterWarmLaunch() {
        val intent = Intent(ApplicationProvider.getApplicationContext(), ShareOverlayActivity::class.java).apply {
            action = Intent.ACTION_SEND
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "https://example.com/story?utm_source=newsletter&fbclid=click&id=42")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        // Use the real window clock. Compose test clocks can mask the sheet entrance race.
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        repeat(3) {
            ActivityScenario.launch<ShareOverlayActivity>(intent).use {
                val deadline = SystemClock.uptimeMillis() + 15_000
                var visible: Boolean
                do {
                    SystemClock.sleep(100)
                    val root = automation.rootInActiveWindow?.takeIf { it.refresh() }
                    visible = root != null &&
                        listOf("Share", "Copy", "Open").all { label ->
                            root.hasAction(label, root)
                        }
                } while (!visible && SystemClock.uptimeMillis() < deadline)
                assertTrue("Share, Copy and Open must all be visible", visible)
            }
        }
    }

    private fun AccessibilityNodeInfo.hasAction(label: String, root: AccessibilityNodeInfo): Boolean {
        if ((text?.toString() == label || contentDescription?.toString() == label) && onScreen(root)) return true
        return (0 until childCount).any { getChild(it)?.hasAction(label, root) == true }
    }

    private fun AccessibilityNodeInfo.onScreen(root: AccessibilityNodeInfo): Boolean {
        val window = Rect().also(root::getBoundsInScreen)
        val bounds = Rect().also(::getBoundsInScreen)
        return isVisibleToUser && !bounds.isEmpty && window.contains(bounds)
    }
}
