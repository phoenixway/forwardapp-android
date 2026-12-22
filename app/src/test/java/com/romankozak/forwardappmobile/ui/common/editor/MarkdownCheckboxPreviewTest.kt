package com.romankozak.forwardappmobile.ui.common.editor

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownCheckboxPreviewTest {
    @Test
    fun rendersCheckboxesWithAndWithoutLabels() {
        val source = AnnotatedString("- [ ]\n- [x]\n- [ ] Open\n  - [X] Done\n- [x]suffix")
        val transformation = ListVisualTransformation(emptySet(), Color.Black, Color.Blue)

        assertEquals("☐\n☑\n☐ Open\n  ☑ Done\n- [x]suffix", transformation.filter(source).text.text)
    }
}
