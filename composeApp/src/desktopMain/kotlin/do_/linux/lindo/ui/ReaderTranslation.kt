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

@Composable
internal actual fun FeedTranslateButton(
    modifier: Modifier,
    topics: List<Triple<Int, String, String>>,
    onTranslated: (titles: Map<Int, String>, excerpts: Map<Int, String>) -> Unit
) {}
