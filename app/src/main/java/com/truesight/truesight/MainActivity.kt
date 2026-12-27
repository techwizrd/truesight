package com.truesight.truesight

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.truesight.truesight.ui.theme.TruesightTheme

class MainActivity : ComponentActivity() {
    private var sharePayload by mutableStateOf<SharePayload?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        updateSharePayload(intent, savedInstanceState?.getLong("share_id"))
        enableEdgeToEdge()
        setContent {
            TruesightTheme {
                LinkStripperApp(sharePayload = sharePayload)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        updateSharePayload(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        sharePayload?.let { outState.putLong("share_id", it.id) }
    }

    private fun updateSharePayload(intent: Intent?, requestId: Long? = null) {
        val sharedText = extractSharedText(intent)
        sharePayload = sharedText?.let { SharePayload(id = requestId ?: System.nanoTime(), text = it) }
    }
}

internal data class SharePayload(
    val id: Long,
    val text: String
)
