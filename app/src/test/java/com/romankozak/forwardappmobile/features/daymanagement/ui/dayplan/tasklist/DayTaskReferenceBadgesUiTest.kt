package com.romankozak.forwardappmobile.features.daymanagement.ui.dayplan.tasklist

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.romankozak.forwardappmobile.features.entitybrowser.CanonicalEntityRef
import com.romankozak.forwardappmobile.features.entitybrowser.CanonicalEntitySummary
import com.romankozak.forwardappmobile.ui.components.listitem.UnifiedStatusRow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DayTaskReferenceBadgesUiTest {
    @get:Rule val ui = createComposeRule()

    @Test fun `card opens its source and groups multiple related entities into one badge`() {
        val source = CanonicalEntitySummary(CanonicalEntityRef.Workspace("source"), "Планування")
        val aspect = CanonicalEntitySummary(CanonicalEntityRef.Aspect("related"), "Бюджет")
        val orientation = CanonicalEntitySummary(CanonicalEntityRef.Orientation("related"), "Підготовка")
        val opened = mutableListOf<CanonicalEntityRef>()
        var propertiesOpened = false
        ui.setContent {
            MaterialTheme {
                UnifiedStatusRow(modifier = Modifier.clickable { propertiesOpened = true }) {
                    DayTaskEntityReferenceBadges(source, listOf(aspect, orientation)) { opened.add(it) }
                }
            }
        }

        ui.onNodeWithText("На основі · Планування").assertIsDisplayed().performClick()
        ui.onNodeWithText("Пов’язано · 2").assertIsDisplayed().performClick()
        ui.onNodeWithText("Бюджет · Аспект").assertIsDisplayed().performClick()
        ui.runOnIdle {
            assertEquals(listOf(source.ref, aspect.ref), opened)
            assertEquals(false, propertiesOpened)
        }
    }
}
