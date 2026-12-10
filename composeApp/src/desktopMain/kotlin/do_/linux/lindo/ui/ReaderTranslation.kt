package do_.linux.lindo.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
internal actual fun TranslationLanguagePicker() {}

@Composable
internal actual fun ReaderTranslateButton(
    modifier: Modifier,
    pageHtml: List<Pair<Int, String>>,
    onTranslated: (Map<Int, String>) -> Unit
) {}
