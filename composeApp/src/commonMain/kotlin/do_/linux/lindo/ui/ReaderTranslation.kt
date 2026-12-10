package do_.linux.lindo.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
internal expect fun TranslationLanguagePicker()

@Composable
internal expect fun ReaderTranslateButton(
    modifier: Modifier,
    pageHtml: List<Pair<Int, String>>,
    onTranslated: (Map<Int, String>) -> Unit
)

@Composable
internal expect fun FeedTranslateButton(
    modifier: Modifier,
    topics: List<Triple<Int, String, String>>,
    onTranslated: (titles: Map<Int, String>, excerpts: Map<Int, String>) -> Unit
)
