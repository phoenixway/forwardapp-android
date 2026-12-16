package com.romankozak.forwardappmobile.features.quickcapture

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.TextFieldValue
import com.romankozak.forwardappmobile.core.theme.ForwardAppMobileTheme
import com.romankozak.forwardappmobile.core.theme.ThemeMode
import com.romankozak.forwardappmobile.core.theme.ThemeSettings
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import androidx.lifecycle.SavedStateHandle
import com.romankozak.forwardappmobile.data.repository.InboxRepository
import io.mockk.mockk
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
        ui.onNodeWithContentDescription("Копіювати").performClick()
        ui.runOnIdle { copied = readClipboard() }
        assertEquals("An idea", copied)
        ui.onNodeWithContentDescription("Вставити").performClick()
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
        ui.onNodeWithContentDescription("Копіювати").assertIsNotEnabled()
    }
    @Test fun controlsFitLimitedHeightWithLargeFontAndLongContext() {
        ui.setContent {
            ForwardAppMobileTheme(ThemeSettings(themeMode = ThemeMode.DARK)) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 1.5f)) {
                    Box(Modifier.fillMaxWidth().height(340.dp)) {
                        QuickCaptureEditor(
                            TextFieldValue("A long draft ".repeat(50) + " #one #two"),
                            false, null, {}, {}, {}, {}, {}, {}, {},
                            requestFocus = false,
                            contextLabel = "A very long context name that must not push the actions out",
                        )
                    }
                }
            }
        }
        ui.onNodeWithContentDescription("Закрити").assertIsDisplayed()
        ui.onNodeWithContentDescription("Вставити").assertIsDisplayed()
        ui.onNodeWithContentDescription("Копіювати").assertIsDisplayed()
        ui.onNodeWithText("Захопити").assertIsDisplayed().assertIsEnabled()
        ui.onNodeWithText("#one").assertIsDisplayed()
        ui.onNodeWithText("#two").assertIsDisplayed()
        val copy = ui.onNodeWithContentDescription("Копіювати").fetchSemanticsNode().boundsInRoot
        val paste = ui.onNodeWithContentDescription("Вставити").fetchSemanticsNode().boundsInRoot
        assertTrue(copy.left >= paste.right)
    }

    @Test fun clearRemovesTextAndItsAction() {
        ui.setContent {
            MaterialTheme {
                var text by remember { mutableStateOf("A thought") }
                QuickCaptureContent(text, false, null, { text = it }, {}, {})
            }
        }
        ui.onNodeWithContentDescription("Очистити").performClick()
        ui.onNodeWithContentDescription("Очистити").assertDoesNotExist()
        ui.onNodeWithText("Що хочеш зберегти?").assertIsDisplayed()
        ui.onNodeWithText("Чернетка").assertDoesNotExist()
    }

    @Test fun closingAndReopeningKeepsTheDraft() {
        val vm = QuickCaptureViewModel(mockk<InboxRepository>(), SavedStateHandle(), mockk(), mockk())
        vm.edit("Keep this thought #idea")
        var shown by mutableStateOf(true)
        ui.setContent {
            MaterialTheme {
                val text by vm.text.collectAsState()
                if (shown) QuickCaptureContent(text, false, null, vm::edit, {}, { shown = false })
            }
        }
        ui.onNodeWithContentDescription("Закрити").performClick()
        ui.runOnIdle { shown = true }
        ui.onNode(hasSetTextAction()).assertTextContains("Keep this thought #idea")
    }

}
