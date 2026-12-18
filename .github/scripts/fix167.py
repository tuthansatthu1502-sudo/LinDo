from pathlib import Path

p = Path('composeApp/src/commonMain/kotlin/do_/linux/lindo/ui/LinDoApp.kt')
s = p.read_text()

def rep(old, new, count=1, src=None):
    global s
    target = s if src is None else src
    if target.count(old) != count:
        raise SystemExit(f'anchor count {target.count(old)} != {count}: {old[:80]!r}')
    return target.replace(old, new, count)

# 1. Rate-limit detection covers localized message copy + settle helper
old_rate = '''internal fun isRateLimitErrorMessage(err: String?): Boolean {
    val clean = err?.trim().orEmpty()
    return clean.contains("频繁") || clean.contains("429") || clean.contains(platformCopy("限流", "Giới hạn tần suất"))
}
'''
new_rate = '''internal fun isRateLimitErrorMessage(err: String?): Boolean {
    val clean = err?.trim().orEmpty()
    return clean.contains("频繁") || clean.contains("429") || clean.contains("限流") ||
        clean.contains("giới hạn tần suất", ignoreCase = true) ||
        clean.contains("quá nhanh", ignoreCase = true) || clean.contains("quá thường xuyên", ignoreCase = true)
}
/** Keys of the list items on screen, updated only once scrolling stops. */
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
'''
s = rep(old_rate, new_rate)

# 2. Feed translation state
anchor = '''    val isCompact = isCompactFeed
    val pinnedTopics = remember(topics, selectedCategoryId, selectedTag, searchQuery, currentSort) {
'''
s = rep(anchor, '''    val isCompact = isCompactFeed
    val translatedTopicTitles = remember { mutableStateMapOf<Int, String>() }
    val translatedTopicExcerpts = remember { mutableStateMapOf<Int, String>() }
    val pinnedTopics = remember(topics, selectedCategoryId, selectedTag, searchQuery, currentSort) {
''')

# 3. Pinned titles use translations
s = rep('text = firstPinned.title,', 'text = translatedTopicTitles[firstPinned.id] ?: firstPinned.title,')
s = rep('text = pinned.title,', 'text = translatedTopicTitles[pinned.id] ?: pinned.title,')

# 4. Feed card receives translations
s = rep('''                            CommunityTopicItem(
                                topic = topic,
                                isSelected = topic.id == selectedTopicId,
''', '''                            CommunityTopicItem(
                                topic = topic,
                                translatedTitle = translatedTopicTitles[topic.id],
                                translatedExcerpt = translatedTopicExcerpts[topic.id],
                                isSelected = topic.id == selectedTopicId,
''')

# 5. Topic card signature
s = rep('''private fun CommunityTopicItem(
    topic: TopicSummary,
    isSelected: Boolean,
''', '''private fun CommunityTopicItem(
    topic: TopicSummary,
    translatedTitle: String? = null,
    translatedExcerpt: String? = null,
    isSelected: Boolean,
''')

# 6. Topic card renders translated title/excerpt
start = s.index('private fun CommunityTopicItem(')
end = s.index('\n@Composable', start + 10)
block = s[start:end]
block = rep('''    val titleAnnotated = remember(topic.title, topic.hasAcceptedAnswer, showUnreadDotSlot) {
        buildAnnotatedString {
            append(topic.title)
''', '''    val effectiveTitle = translatedTitle ?: topic.title
    val titleAnnotated = remember(effectiveTitle, topic.hasAcceptedAnswer, showUnreadDotSlot) {
        buildAnnotatedString {
            append(effectiveTitle)
''', src=block)
block = rep('''                val cleanExcerpt = remember(topic.id, topic.excerpt, showExcerpt) {
                    if (showExcerpt) {
                        topic.excerpt?.trim()?.takeIf { it.isNotEmpty() }
''', '''                val cleanExcerpt = remember(topic.id, topic.excerpt, translatedExcerpt, showExcerpt) {
                    if (showExcerpt) {
                        (translatedExcerpt ?: topic.excerpt)?.trim()?.takeIf { it.isNotEmpty() }
''', src=block)
block = rep('text = topic.title,', 'text = effectiveTitle,', count=2, src=block)
s = s[:start] + block + s[end:]

# 7. Reader translation state
s = rep('''    val currentReaderListState by rememberUpdatedState(readerListState)
''', '''    val translatedHtmlByPost = remember(summary.id) { mutableStateMapOf<Int, String>() }
    val currentReaderListState by rememberUpdatedState(readerListState)
''')

# 8. Reader passes translated html per floor
s = rep('''                CommunityPostFloor(
                    post = post,
                    repliedPost = repliedPost,
''', '''                CommunityPostFloor(
                    post = post,
                    translatedHtml = translatedHtmlByPost[post.id],
                    repliedPost = repliedPost,
''')

# 9. Floor signature + content
s = rep('''internal fun CommunityPostFloor(
    post: PostItemModel,
    repliedPost: PostItemModel? = null,
''', '''internal fun CommunityPostFloor(
    post: PostItemModel,
    translatedHtml: String? = null,
    repliedPost: PostItemModel? = null,
''')
s = rep('                cookedHtml = post.cookedHtml,', '                cookedHtml = translatedHtml ?: post.cookedHtml,')

# 10. Reader translate button near top bar
s = rep('''    if (floatingActions && showReaderActions) {
''', '''    val visibleReaderKeys = rememberSettledVisibleKeys(readerListState)
    val translationPageHtml = remember(posts, visibleReaderKeys) {
        posts.filter { it.id in visibleReaderKeys }.map { it.id to it.cookedHtml }
    }
    ReaderTranslateButton(
        modifier = Modifier.align(Alignment.TopStart),
        pageHtml = translationPageHtml,
        onTranslated = { translations ->
            translatedHtmlByPost.clear()
            translatedHtmlByPost.putAll(translations)
        }
    )

    if (floatingActions && showReaderActions) {
''')

# 11. Feed translate button overlay at end of home feed pane
i = s.index('\ninternal fun messageBadgeTotal(')
before = s[:i]
tail = '    }\n}\n'
assert before.endswith(tail), repr(before[-30:])
feed = '''        val feedShowExcerpt = currentSort == FeedSortFilter.FOLLOW && searchQuery.isBlank()
        val visibleFeedKeys = rememberSettledVisibleKeys(listState)
        val feedTranslationItems = remember(topics, feedShowExcerpt, visibleFeedKeys, pinnedTopics) {
            val pinnedVisible = "pinned_banner_group" in visibleFeedKeys
            topics.filter { it.id in visibleFeedKeys || (pinnedVisible && it in pinnedTopics) }.map { topic ->
                Triple(topic.id, topic.title, if (feedShowExcerpt) topic.excerpt.orEmpty() else "")
            }
        }
        FeedTranslateButton(
            modifier = Modifier.align(Alignment.TopStart),
            topics = feedTranslationItems,
            onTranslated = { titles, excerpts ->
                translatedTopicTitles.clear()
                translatedTopicTitles.putAll(titles)
                translatedTopicExcerpts.clear()
                translatedTopicExcerpts.putAll(excerpts)
            }
        )
'''
s = before[:-len(tail)] + feed + tail + s[i:]

# 12. Profile header language picker
start = s.index('    fun renderProfileHeader(')
end = s.index('\n    Box(', start)
block = s[start:end]
block = rep('''        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
''', '''        ) {
            TranslationLanguagePicker()
            Box(
                modifier = Modifier
                    .size(34.dp)
''', src=block)
s = s[:start] + block + s[end:]

p.write_text(s)
print('LinDoApp.kt patched OK, lines:', len(s.splitlines()))
