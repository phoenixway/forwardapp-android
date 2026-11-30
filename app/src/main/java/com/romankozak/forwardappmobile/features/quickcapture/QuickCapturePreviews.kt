package com.romankozak.forwardappmobile.features.quickcapture

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import com.romankozak.forwardappmobile.core.theme.ForwardAppMobileTheme
import com.romankozak.forwardappmobile.core.theme.ThemeMode
import com.romankozak.forwardappmobile.core.theme.ThemeSettings

@Preview(name = "Empty light", widthDp = 360, heightDp = 720)
@Composable
private fun EmptyCapturePreview() = CapturePreview()

@Preview(name = "Short dark", widthDp = 360, heightDp = 720)
@Composable
private fun ShortCapturePreview() = CapturePreview("Думка для наступного проєкту. #ідеї", dark = true)

@Preview(name = "Keyboard-sized area", widthDp = 360, heightDp = 340)
@Composable
private fun SmallCapturePreview() = CapturePreview(
    "Записати рішення та причини. #робота #навчання #плани #сьогодні", dark = true,
)

@Preview(name = "Large font and long destination", widthDp = 360, heightDp = 640, fontScale = 1.5f)
@Composable
private fun LargeFontCapturePreview() = CapturePreview(
    "Нова думка. #ідеї", contextLabel = "Дуже довга назва контексту для нових ідей",
)

@Preview(name = "Long text", widthDp = 360, heightDp = 640)
@Composable
private fun LongCapturePreview() = CapturePreview(
    List(35) { "Записати думку та повернутися до неї пізніше." }.joinToString("\n\n"),
)

@Composable
private fun CapturePreview(text: String = "", dark: Boolean = false, contextLabel: String = "Inbox") {
    ForwardAppMobileTheme(ThemeSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT)) {
        QuickCaptureEditor(
            field = TextFieldValue(text),
            saving = false,
            message = null,
            onFieldChange = {},
            onCapture = {},
            onClose = {},
            onPaste = {},
            onCopy = {},
            onClear = {},
            onAddTag = {},
            requestFocus = false,
            contextLabel = contextLabel,
        )
    }
}
