package com.romankozak.forwardappmobile.features.quickcapture

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class QuickCaptureUiTest {
    @get:Rule val ui = createComposeRule()

    @Test fun copyPasteAndCaptureUseTheCompleteDraft() {
        var copied = ""
        var captured = ""
        var readClipboard: () -> String = { "" }
        ui.setContent {
            MaterialTheme {
                val clipboard = LocalClipboardManager.current
                SideEffect { readClipboard = { clipboard.getText()?.text.orEmpty() } }
                var text by remember { mutableStateOf("An idea") }
                QuickCaptureContent(text, false, null, { text = it }, { captured = text }, {})
            }
        }
        ui.onNodeWithText("Копіювати").performClick()
        ui.runOnIdle { copied = readClipboard() }
        assertEquals("An idea", copied)
        ui.onNodeWithText("Вставити").performClick()
        ui.onNodeWithText("Захопити").performClick()
        ui.runOnIdle { assertEquals("An ideaAn idea", captured) }
    }

    @Test fun emptyDraftCannotBeCapturedOrCopied() {
        ui.setContent {
            MaterialTheme {
                QuickCaptureContent("", false, null, {}, { error("Empty capture") }, {})
            }
        }
        ui.onNodeWithText("Захопити").assertIsNotEnabled()
        ui.onNodeWithText("Копіювати").assertIsNotEnabled()
    }
}
