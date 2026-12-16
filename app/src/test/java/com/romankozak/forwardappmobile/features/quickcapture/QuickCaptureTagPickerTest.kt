package com.romankozak.forwardappmobile.features.quickcapture

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "uk", sdk = [34], application = Application::class)
class QuickCaptureTagPickerTest {
    @get:Rule val ui = createComposeRule()

    private var draft by mutableStateOf("A thought")

    private fun showCapture(initialDraft: String = "A thought") {
        draft = initialDraft
        ui.setContent {
            MaterialTheme {
                QuickCaptureContent(
                    text = draft,
                    saving = false,
                    message = null,
                    onEdit = { draft = it },
                    onCapture = {},
                    onClose = {},
                    tagCatalog = flowOf(listOf("#Work", "#Home", "#Reading")),
                )
            }
        }
        ui.onNodeWithText("+ Тег").performClick()
    }

    private fun searchField() = ui.onNodeWithTag("capture-tag-search")

    private fun add() = ui.onNode(hasText("Додати", substring = true))

    @Test fun selectsSeveralCatalogTagsInOneConfirmation() {
        showCapture()
        ui.onNodeWithText("#Work").performClick()
        ui.onNodeWithText("#Home").performClick()
        add().performClick()
        ui.runOnIdle {
            assertEquals(1, Regex("#Work\\b").findAll(draft).count())
            assertEquals(1, Regex("#Home\\b").findAll(draft).count())
        }
    }

    @Test fun searchIgnoresCaseAndLeadingHashAndCanBeCleared() {
        showCapture()
        searchField().performTextInput("#wOr")
        ui.onNodeWithText("#Work").assertIsDisplayed()
        ui.onNodeWithText("#Home").assertDoesNotExist()
        ui.onNodeWithContentDescription("Очистити пошук").performClick()
        ui.onNodeWithText("#Home").assertIsDisplayed()
        ui.runOnIdle { assertEquals("A thought", draft) }
    }

    @Test fun draftTagsAreExcludedIgnoringCase() {
        showCapture("A thought #work")
        searchField().performTextInput("#WoRk")
        add().assertIsNotEnabled()
        ui.onNodeWithText("Уже в чернетці").assertIsDisplayed()
    }

    @Test fun cancelLeavesDraftUntouched() {
        showCapture()
        ui.onNodeWithText("#Work").performClick()
        ui.onNodeWithText("Скасувати").performClick()
        ui.runOnIdle { assertEquals("A thought", draft) }
    }

    @Test fun typedTagNormalizesSpacesWhenNoCatalogTagIsSelected() {
        showCapture()
        searchField().performTextInput("New idea")
        add().performClick()
        ui.runOnIdle { assertEquals(1, Regex("#New-idea\\b").findAll(draft).count()) }
    }

}
