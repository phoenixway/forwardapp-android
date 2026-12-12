package com.romankozak.forwardappmobile.features.sync

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspacePresentationPreferencesSnapshot
import com.romankozak.forwardappmobile.data.workspace.WorkspacePreferenceConflict
import com.romankozak.forwardappmobile.core.sync.WorkspaceLifecycleConflict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "uk-w360dp-h800dp")
class PreferenceConflictUiTest {
    @get:Rule val ui = createComposeRule()

    @Test fun workspaceDeletionRequiresExplicitChoiceAndAllowsPostponing() {
        val conflict = WorkspaceLifecycleConflict("w", "live", "deleted", "Лікування", "Курс",
            false, 1, 0, 1, "Запис", false)
        val choices = mutableListOf<Boolean>()
        ui.setContent {
            MaterialTheme { DeviceSyncWorkspaceConflict(conflict) { _, delete -> choices.add(delete) } }
        }
        val open = "Конфлікт робочого простору · Лікування"
        val apply = "Застосувати вибране"
        ui.onNodeWithText(open).performClick()
        ui.onNodeWithText(apply).assertIsNotEnabled()
        ui.onNodeWithText("Видалити простір, його записи й зв’язки на обох пристроях").performScrollTo().performClick()
        ui.onNodeWithText("Вирішити пізніше").performClick()
        ui.runOnIdle { assertTrue(choices.isEmpty()) }
        ui.onNodeWithText(open).performClick()
        ui.onNodeWithText(apply).assertIsNotEnabled()
        ui.onNodeWithText("Залишити активний простір і його вміст").performScrollTo().performClick()
        ui.onNodeWithText(apply).performClick()
        ui.runOnIdle { assertEquals(listOf(false), choices) }
    }

    @Test fun pendingConflictOffersReviewFromHome() {
        val pending = mutableStateOf<Boolean?>(null)
        val host = SnackbarHostState()
        var opened = 0
        ui.setContent {
            MaterialTheme {
                SnackbarHost(host)
                PreferenceConflictNotice(pending.value, host) { opened++ }
            }
        }
        ui.onNodeWithText("Переглянути").assertDoesNotExist()
        ui.runOnIdle { pending.value = true }
        ui.onNodeWithText("Конфлікт налаштувань робочого простору. Виберіть, який варіант зберегти.").assertIsDisplayed()
        ui.onNodeWithText("Переглянути").performClick()
        ui.runOnIdle { assertEquals(1, opened) }
    }

    @Test fun comparePostponeAndExplicitlyChooseOneCompleteVersion() {
        val local = WorkspacePresentationPreferencesSnapshot("w", null, false, false, 10L, 20L, 2L)
        val list = local.copy(defaultViewModeName = "LIST", showCheckboxes = true)
        val board = local.copy(defaultViewModeName = "BOARD", isAttachmentsExpanded = true, createdAt = 15L)
        val conflict = WorkspacePreferenceConflict("w", "Лікування", local, listOf(list, board))
        val choices = mutableListOf<Pair<WorkspacePreferenceConflict, WorkspacePresentationPreferencesSnapshot>>()
        ui.setContent {
            MaterialTheme {
                DeviceSyncPreferenceConflict(conflict) { offered, selected -> choices.add(offered to selected) }
            }
        }
        val open = "Вирішити конфлікт налаштувань · Лікування"
        val apply = "Застосувати вибране"
        ui.onNodeWithText(open).performClick()
        ui.onNodeWithText(apply).assertIsNotEnabled()
        val localOption = ui.onNode(hasText("Цей пристрій") and hasText("Режим перегляду · За замовчуванням"))
        val listOption = ui.onNode(hasText("Отриманий варіант 1") and hasText("Режим перегляду · LIST") and
            hasText("Показувати прапорці · Так"))
        val boardOption = ui.onNode(hasText("Отриманий варіант 2") and hasText("Режим перегляду · BOARD") and
            hasText("Вкладення розгорнуті · Так") and hasText("Час створення (мс) · 15"))
        localOption.assertIsNotSelected()
        boardOption.assertIsNotSelected()
        listOption.performScrollTo().performClick()
        ui.onNodeWithText(apply).assertIsEnabled()
        ui.onNodeWithText("Вирішити пізніше").performClick()
        ui.runOnIdle { assertTrue(choices.isEmpty()) }
        ui.onNodeWithText(open).performClick()
        ui.onNodeWithText(apply).assertIsNotEnabled()
        listOption.assertIsNotSelected()
        boardOption.performScrollTo().performClick().assertIsSelected()
        ui.onNodeWithText(apply).performClick()
        ui.runOnIdle { assertEquals(listOf(conflict to board), choices) }
    }
}
