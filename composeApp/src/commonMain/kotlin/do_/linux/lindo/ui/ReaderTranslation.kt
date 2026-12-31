package do_.linux.lindo.ui

import androidx.compose.runtime.*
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

@Composable
internal fun rememberSettledVisibleKeys(state: androidx.compose.foundation.lazy.LazyListState): Set<Any> {
    var keys by remember(state) { mutableStateOf(emptySet<Any>()) }
    LaunchedEffect(state) {
        androidx.compose.runtime.snapshotFlow {
            if (state.isScrollInProgress) null else state.layoutInfo.visibleItemsInfo.mapTo(HashSet()) { it.key }
        }.collect { if (it != null) keys = it }
    }
    return keys
}
