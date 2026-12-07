package com.romankozak.forwardappmobile.ui.common.editor

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Test

class EditorLineHighlightSnapshotTest {
    private fun snapshot(text: String, cursor: Int, lineStarts: List<Int>): EditorLineHighlightSnapshot {
        val input = mockk<TextLayoutInput> { every { this@mockk.text } returns AnnotatedString(text) }
        val layout = mockk<TextLayoutResult> {
            every { layoutInput } returns input
            every { lineCount } returns lineStarts.size
            every { getLineForOffset(any()) } answers { lineStarts.indexOfLast { it <= firstArg<Int>() }.coerceAtLeast(0) }
            every { getLineTop(any()) } answers { firstArg<Int>() * 24f }
            every { getLineBottom(any()) } answers { (firstArg<Int>() + 1) * 24f }
        }
        return EditorLineHighlightSnapshot(layout, TextRange(cursor))
    }

    @Test fun `typing before a newline never maps the new cursor against old line starts`() {
        val previous = snapshot("one\nnext", 3, listOf(0, 4))
        val typed = TextFieldValue("one!\nnext", TextRange(4))
        assertEquals(Rect(0f, 0f, 200f, 24f), previous.bounds(typed, 200f))
        verify(exactly = 0) { previous.layout.getLineForOffset(4) }
        val updated = snapshot(typed.text, 4, listOf(0, 5))
        assertEquals(previous.bounds(typed, 200f), updated.bounds(typed, 200f))
    }

    @Test fun `new line highlight moves when the corresponding layout is ready`() {
        val typed = TextFieldValue("one\n", TextRange(4))
        assertEquals(Rect(0f, 0f, 200f, 24f), snapshot("one", 3, listOf(0)).bounds(typed, 200f))
        assertEquals(Rect(0f, 24f, 200f, 48f), snapshot(typed.text, 4, listOf(0, 4)).bounds(typed, 200f))
    }

    @Test fun `soft wrap uses the current layout without a previous line flash`() {
        val typed = TextFieldValue("abcdefgh", TextRange(8))
        assertEquals(Rect(0f, 0f, 120f, 24f), snapshot("abcdefg", 7, listOf(0)).bounds(typed, 120f))
        assertEquals(Rect(0f, 24f, 120f, 48f), snapshot(typed.text, 8, listOf(0, 7)).bounds(typed, 120f))
    }

    @Test fun `selection-only movement updates immediately without a new text layout`() {
        val previous = snapshot("one\nnext", 1, listOf(0, 4))
        assertEquals(Rect(0f, 24f, 200f, 48f), previous.bounds(TextFieldValue("one\nnext", TextRange(6)), 200f))
        assertEquals(Rect(0f, 24f, 200f, 48f), previous.bounds(TextFieldValue("one\nne!xt", TextRange(7)), 200f))
    }

    @Test fun `deletion retains old geometry until new shorter text is laid out`() {
        val deleted = TextFieldValue("one", TextRange(3))
        assertEquals(Rect(0f, 24f, 200f, 48f), snapshot("one\nnext", 8, listOf(0, 4)).bounds(deleted, 200f))
        assertEquals(Rect(0f, 0f, 200f, 24f), snapshot(deleted.text, 3, listOf(0)).bounds(deleted, 200f))
    }
}
