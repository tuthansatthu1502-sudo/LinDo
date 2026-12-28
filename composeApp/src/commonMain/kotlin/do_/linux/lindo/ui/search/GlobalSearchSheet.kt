// @contract
// Owned state:    UI-scoped Compose remember/state (GlobalSearchModalSheet, result rows, scope state)
// Inputs/Events:  same package do_.linux.lindo.ui
// Forbidden:      adding business/network policy logic inside UI composables; keep <60KB bytecode per @Composable
// Log tag:        [ui.global_search]
// Targeted test:  scripts/fast-verify.sh --compose-only

package do_.linux.lindo.ui.search
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.*
import do_.linux.lindo.ui.components.*
import do_.linux.lindo.ui.home.*
import do_.linux.lindo.ui.navigation.*
import do_.linux.lindo.ui.overlays.*
import do_.linux.lindo.ui.theme.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.connect.ScreenTrackEngine
import do_.linux.lindo.core.copy.*
import do_.linux.lindo.core.model.CommunitySearchResult
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.session.UserApiKeyAuthManager
import do_.linux.lindo.core.compose.*
import do_.linux.lindo.core.site.LinuxDoSiteRules
import do_.linux.lindo.core.site.AdvancedSearchFilter
import do_.linux.lindo.core.site.buildAdvancedSearchQuery
import do_.linux.lindo.core.model.CommunitySearchUserHit
import do_.linux.lindo.core.model.CommunitySearchTagHit
import do_.linux.lindo.ui.components.LinDoIcons
import do_.linux.lindo.ui.components.LocalLinDoNetworkRestoreVersion
import do_.linux.lindo.ui.components.LocalRequestGuestLogin
import do_.linux.lindo.ui.components.LocalSiteVerificationRestoreVersion
import lindo.composeapp.generated.resources.*
import do_.linux.lindo.ui.components.SmartAvatar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class GlobalSearchScope(val label: String) {
    ALL(platformCopy("综合", "Tổng hợp")),
    USERS(platformCopy("用户", "Người dùng"))
}

internal data class GlobalSearchSessionState(
    val query: String,
    val submittedOrder: SearchSortOrder,
    val submittedQuery: String,
    val sortOrder: SearchSortOrder,
    val advInTitle: Boolean,
    val advSolved: Boolean,
    val advRecentDays: Int,
    val showAdvancedPanel: Boolean,
    val advCategorySlug: String,
    val advTag: String,
    val advAuthor: String,
    val results: List<CommunitySearchResult>,
    val userHits: List<CommunitySearchUserHit>,
    val tagHits: List<CommunitySearchTagHit>,
    val currentPage: Int,
    val hasMoreResults: Boolean,
    val firstVisibleItemIndex: Int,
    val firstVisibleItemScrollOffset: Int,
    val effectiveQuery: String,
    val completed: Boolean,
    val openedResults: Set<Pair<Int, Int>> = emptySet(),
    val scope: GlobalSearchScope = GlobalSearchScope.ALL
)

/**
 * 全站搜索结果行（普通搜索命中与粘贴帖子链接预览共用，保证两者视觉完全一致）。
 */
@Composable
internal fun GlobalSearchResultRow(
    item: CommunitySearchResult,
    opened: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    avatarOverride: (@Composable () -> Unit)? = null,
    blurbOverride: (@Composable () -> Unit)? = null
) {
    val palette = LocalPalette.current
    val catDotColor = remember(item.categoryName, item.categoryColorHex, palette.isDark) {
        if (item.categoryName.isNotBlank()) {
            resolveMorandiCategoryColors(item.categoryName, palette.isDark).second
        } else {
            LinuxDoSiteRules.parseHexColor(item.categoryColorHex)
        }
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.cardSurface)
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 13.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (avatarOverride != null) {
                    avatarOverride()
                } else {
                    SmartAvatar(
                        username = item.username.ifBlank { "L" },
                        avatarTemplate = item.avatarTemplate,
                        animatedAvatar = null,
                        primaryGroupName = null,
                        flair = null,
                        size = 26.dp,
                        enableAnimations = false
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                if (item.username.isNotBlank()) {
                    Text(
                        text = item.username,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.inkSecondary,
                        maxLines = 1
                    )
                }
                val resultMeta = listOfNotNull(
                    item.postNumber.takeIf { it > 1 }?.let { LinDoReaderCopy.FLOOR_LABEL.format(it) },
                    item.createdAtText.takeIf { it.isNotBlank() }
                )
                if (resultMeta.isNotEmpty()) Text(
                    text = resultMeta.joinToString(" · ", prefix = if (item.username.isNotBlank()) " · " else ""),
                    fontSize = 11.2.sp,
                    color = palette.inkTertiary,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                ) else Spacer(Modifier.weight(1f))
                if (item.categoryName.isNotBlank()) {
                    LinDoCategoryLabel(
                        name = item.categoryName,
                        dotColor = catDotColor,
                        dotSize = 12.dp
                    )
                }
            }
            Spacer(modifier = Modifier.height(7.dp))
            Text(
                text = item.title,
                modifier = Modifier.fillMaxWidth().semantics { if (opened) stateDescription = platformCopy("已浏览", "Đã xem") },
                fontSize = 15.2.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (opened) palette.inkSecondary else palette.inkPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (blurbOverride != null) {
                Spacer(modifier = Modifier.height(4.dp))
                blurbOverride()
            } else if (item.blurb.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = item.blurb,
                    fontSize = 12.6.sp,
                    color = palette.inkSecondary,
                    lineHeight = 18.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (item.likeCount > 0 || item.postsCount > 1) {
                Spacer(modifier = Modifier.height(7.dp))
                GlobalSearchResultStats(likeCount = item.likeCount, postsCount = item.postsCount)
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 16.dp),
            thickness = 0.5.dp,
            color = palette.hairline
        )
    }
}

@Composable
internal fun GlobalSearchResultStats(likeCount: Int, postsCount: Int) {
    val palette = LocalPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (likeCount > 0) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(
                    imageVector = LinDoIcons.Heart,
                    contentDescription = null,
                    modifier = Modifier.size(12.dp),
                    tint = palette.inkTertiary
                )
                Text(
                    text = "$likeCount",
                    fontSize = 11.2.sp,
                    color = palette.inkTertiary
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = LinDoIcons.MessageCircle,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
                tint = palette.inkTertiary
            )
            Text(
                text = LinDoFeedCopy.SEARCH_DISCUSSIONS_COUNT.format(postsCount),
                fontSize = 11.2.sp,
                color = palette.inkTertiary
            )
        }
    }
}

/**
 * 全站搜索。仅显式提交后查询，输入草稿和已提交查询分别保存。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GlobalSearchModalSheet(
    initialQuery: String,
    onDismiss: () -> Unit,
    onSelectResult: (Int, String, Int?) -> Unit,
    initialResults: List<CommunitySearchResult> = emptyList(),
    onInspectUser: ((String) -> Unit)? = null,
    onSelectTag: ((String) -> Unit)? = null,
    savedState: GlobalSearchSessionState? = null,
    historyOwner: String = "guest",
    onSaveState: ((GlobalSearchSessionState) -> Unit)? = null
) {
    val palette = LocalPalette.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    val netRestoreVer = LocalLinDoNetworkRestoreVersion.current
    var lastHandledNetRestoreVer by remember { mutableIntStateOf(netRestoreVer) }
    val siteVerifyVer = LocalSiteVerificationRestoreVersion.current
    var lastHandledSiteVerifyVer by remember { mutableIntStateOf(siteVerifyVer) }

    var query by remember { mutableStateOf(savedState?.query ?: initialQuery) }
    var searchScope by remember { mutableStateOf(savedState?.scope ?: GlobalSearchScope.ALL) }
    var submittedScope by remember { mutableStateOf(savedState?.scope ?: GlobalSearchScope.ALL) }
    var inputComposing by remember { mutableStateOf(false) }
    var sortOrder by remember { mutableStateOf(savedState?.sortOrder ?: SearchSortOrder.RELEVANCE) }
    var advInTitle by remember { mutableStateOf(savedState?.advInTitle ?: false) }
    var advSolved by remember { mutableStateOf(savedState?.advSolved ?: false) }
    var advRecentDays by remember { mutableIntStateOf(savedState?.advRecentDays ?: 0) } // 0=不限, 7=近7天, 30=近30天, 365=近一年
    var showAdvancedPanel by remember { mutableStateOf(savedState?.showAdvancedPanel ?: false) }
    var advCategorySlug by remember { mutableStateOf(savedState?.advCategorySlug ?: "") }
    var advTag by remember { mutableStateOf(savedState?.advTag ?: "") }
    var advAuthor by remember { mutableStateOf(savedState?.advAuthor ?: "") }
    var authorSuggestions by remember { mutableStateOf<List<CommunitySearchUserHit>>(emptyList()) }
    var authorSuggestVisible by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf(savedState?.results ?: initialResults) }
    var userHits by remember { mutableStateOf(savedState?.userHits ?: emptyList()) }
    var tagHits by remember { mutableStateOf(savedState?.tagHits ?: emptyList()) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadToken by remember { mutableIntStateOf(0) }
    var manualRecoveryRequested by remember { mutableStateOf(false) }
    var isSearching by remember { mutableStateOf(false) }
    var currentPage by remember { mutableIntStateOf(savedState?.currentPage ?: 1) }
    var hasMoreResults by remember { mutableStateOf(savedState?.hasMoreResults ?: false) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var loadMoreError by remember { mutableStateOf(false) }
    var loadMoreJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var completedQuery by remember { mutableStateOf(savedState?.takeIf { it.completed }?.effectiveQuery) }
    var skipInitialRestoredFetch by remember { mutableStateOf(savedState?.completed == true) }
    var resolvingDirectLink by remember { mutableStateOf(false) }
    val recognizedLink = remember(query) { do_.linux.lindo.core.site.extractPastedLinuxDoTopicLink(query) }
    val searchScopeCoroutine = rememberCoroutineScope()
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = savedState?.firstVisibleItemIndex ?: 0,
        initialFirstVisibleItemScrollOffset = savedState?.firstVisibleItemScrollOffset ?: 0
    )

    var submittedQuery by remember { mutableStateOf(savedState?.submittedQuery ?: initialQuery.trim().takeIf { initialResults.isNotEmpty() }.orEmpty()) }
    fun buildEffectiveAllQuery(
        rawBase: String = submittedQuery,
        categorySlug: String = advCategorySlug,
        tag: String = advTag,
        author: String = advAuthor,
        inTitle: Boolean = advInTitle,
        solved: Boolean = advSolved,
        recentDays: Int = advRecentDays
    ): String {
        val afterDate = if (recentDays > 0) {
            java.time.LocalDate.now().minusDays(recentDays.toLong()).toString()
        } else ""
        return buildAdvancedSearchQuery(
            keyword = rawBase,
            filter = AdvancedSearchFilter(
                categorySlug = categorySlug,
                tag = tag,
                author = author,
                inTitle = inTitle,
                solved = solved,
                afterDateIso = afterDate
            )
        )
    }

    fun effectiveSubmittedSearchQuery(
        rawBase: String = submittedQuery,
        scope: GlobalSearchScope = searchScope
    ): String = if (scope == GlobalSearchScope.USERS) {
        rawBase.trim().removePrefix("@").removePrefix("＠").trim()
    } else {
        buildEffectiveAllQuery(rawBase = rawBase)
    }

    var appliedQuery by remember { mutableStateOf(savedState?.effectiveQuery ?: submittedQuery) }
    var submittedOrder by remember { mutableStateOf(savedState?.submittedOrder ?: SearchSortOrder.RELEVANCE) }
    val draftChanged = appliedQuery.isNotBlank() && (
        searchScope != submittedScope ||
            effectiveSubmittedSearchQuery(query, searchScope) != appliedQuery ||
            (searchScope == GlobalSearchScope.ALL && sortOrder != submittedOrder)
        )
    var displayedSearch by remember { mutableStateOf("${submittedScope.name}:$appliedQuery") }
    var openedResults by remember { mutableStateOf(savedState?.openedResults.orEmpty()) }

    fun snapshotSessionState(): GlobalSearchSessionState = GlobalSearchSessionState(
        query = query,
        submittedOrder = submittedOrder,
        submittedQuery = submittedQuery,
        sortOrder = sortOrder,
        advInTitle = advInTitle,
        advSolved = advSolved,
        advRecentDays = advRecentDays,
        showAdvancedPanel = showAdvancedPanel,
        advCategorySlug = advCategorySlug,
        advTag = advTag,
        advAuthor = advAuthor,
        results = results,
        userHits = userHits,
        tagHits = tagHits,
        currentPage = currentPage,
        hasMoreResults = hasMoreResults,
        firstVisibleItemIndex = listState.firstVisibleItemIndex,
        firstVisibleItemScrollOffset = listState.firstVisibleItemScrollOffset,
        effectiveQuery = appliedQuery,
        completed = completedQuery != null && completedQuery == appliedQuery && !isSearching,
        openedResults = if (displayedSearch == "${submittedScope.name}:$appliedQuery") openedResults else emptySet(),
        scope = searchScope
    )

    val saveOnExit by rememberUpdatedState {
        onSaveState?.invoke(snapshotSessionState())
    }
    DisposableEffect(Unit) { onDispose { saveOnExit() } }


    fun openDirectLink(target: do_.linux.lindo.core.site.PastedLinuxDoLinkTarget) {
        authorSuggestVisible = false
        keyboardController?.hide()
        when (target) {
            is do_.linux.lindo.core.site.PastedLinuxDoLinkTarget.Topic -> {
                onSelectResult(
                    target.topicId,
                    LinDoCommonCopy.TOPIC_NUMBER_FALLBACK.format(target.topicId),
                    target.postNumber
                )
            }
            is do_.linux.lindo.core.site.PastedLinuxDoLinkTarget.Post -> {
                if (resolvingDirectLink) return
                resolvingDirectLink = true
                loadError = null
                searchScopeCoroutine.launch {
                    try {
                        resolvePastedSearchPostPermalink(
                            postId = target.postId,
                            onResolved = onSelectResult,
                            onFailed = { msg -> loadError = msg }
                        )
                    } finally {
                        resolvingDirectLink = false
                    }
                }
            }
        }
    }

    fun performSearch(
        targetQuery: String = query,
        isManualRetry: Boolean = false,
        targetScope: GlobalSearchScope = searchScope,
        targetOrder: SearchSortOrder = sortOrder
    ) {
        if (!isManualRetry) {
            if (inputComposing) return
            val directTarget = do_.linux.lindo.core.site.extractPastedLinuxDoTopicLink(targetQuery)
            if (directTarget != null) {
                openDirectLink(directTarget)
                return
            }
            val nextEffective = effectiveSubmittedSearchQuery(targetQuery, targetScope)
            if (nextEffective.isBlank()) return
            if (targetQuery.trim().isNotEmpty()) {
                RecentSearches.record(historyOwner, targetQuery)
            }
            submittedScope = targetScope
            submittedQuery = targetQuery.trim()
            appliedQuery = nextEffective
            submittedOrder = if (targetScope == GlobalSearchScope.ALL) targetOrder else SearchSortOrder.RELEVANCE
        }
        authorSuggestVisible = false
        keyboardController?.hide()
        loadMoreJob?.cancel()
        isLoadingMore = false
        skipInitialRestoredFetch = false
        loadMoreError = false
        if (isManualRetry || loadError != null) {
            manualRecoveryRequested = true
        }
        reloadToken++
    }

    fun applyDiscreteFilterOrOrderRefresh(
        nextOrder: SearchSortOrder = sortOrder,
        nextCategorySlug: String = advCategorySlug,
        nextTag: String = advTag,
        nextAuthor: String = advAuthor,
        nextInTitle: Boolean = advInTitle,
        nextSolved: Boolean = advSolved,
        nextRecentDays: Int = advRecentDays
    ) {
        if (appliedQuery.isBlank() || searchScope != GlobalSearchScope.ALL || submittedScope != GlobalSearchScope.ALL) return
        val baseKeyword = query.trim().ifBlank { submittedQuery }
        val nextEffective = buildEffectiveAllQuery(
            rawBase = baseKeyword,
            categorySlug = nextCategorySlug,
            tag = nextTag,
            author = nextAuthor,
            inTitle = nextInTitle,
            solved = nextSolved,
            recentDays = nextRecentDays
        )
        if (nextEffective.isBlank()) {
            submittedQuery = ""
            appliedQuery = ""
            return
        }
        submittedQuery = baseKeyword
        appliedQuery = nextEffective
        submittedOrder = nextOrder
        loadMoreJob?.cancel()
        isLoadingMore = false
        skipInitialRestoredFetch = false
        loadMoreError = false
    }

    fun switchSearchScope(nextScope: GlobalSearchScope) {
        if (nextScope == searchScope) return
        searchScope = nextScope
        authorSuggestVisible = false
        if (nextScope == GlobalSearchScope.USERS) {
            showAdvancedPanel = false
        }
        val candidateQuery = query.trim().ifBlank { submittedQuery }
        val nextEffective = effectiveSubmittedSearchQuery(candidateQuery, nextScope)
        if (nextEffective.isNotBlank()) {
            submittedScope = nextScope
            submittedQuery = candidateQuery
            appliedQuery = nextEffective
            submittedOrder = if (nextScope == GlobalSearchScope.ALL) sortOrder else SearchSortOrder.RELEVANCE
            loadMoreJob?.cancel()
            isLoadingMore = false
            skipInitialRestoredFetch = false
            loadMoreError = false
        } else {
            submittedScope = nextScope
            appliedQuery = ""
            results = emptyList()
            userHits = emptyList()
            tagHits = emptyList()
            loadError = null
            hasMoreResults = false
        }
    }

    fun searchPostsByAuthor(username: String) {
        val clean = username.trim().removePrefix("@").removePrefix("＠").trim()
        if (clean.isEmpty()) return
        searchScope = GlobalSearchScope.ALL
        submittedScope = GlobalSearchScope.ALL
        query = ""
        advAuthor = clean
        showAdvancedPanel = true
        authorSuggestVisible = false
        val nextEffective = buildEffectiveAllQuery(rawBase = "", author = clean)
        submittedQuery = ""
        appliedQuery = nextEffective
        submittedOrder = sortOrder
        loadMoreJob?.cancel()
        isLoadingMore = false
        skipInitialRestoredFetch = false
        loadMoreError = false
        reloadToken++
    }

    LaunchedEffect(showAdvancedPanel, searchScope, advAuthor, authorSuggestVisible) {
        if (!showAdvancedPanel || searchScope != GlobalSearchScope.ALL || !authorSuggestVisible) {
            authorSuggestions = emptyList()
            return@LaunchedEffect
        }
        val clean = advAuthor.trim().removePrefix("@").removePrefix("＠").trim()
        if (clean.isEmpty()) {
            authorSuggestions = emptyList()
            return@LaunchedEffect
        }
        delay(260L)
        authorSuggestions = try {
            LinuxDoRepository.searchDirectoryUsers(clean, limit = 6)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun loadMoreSearchResults() {
        val effectiveQ = appliedQuery
        if (submittedScope != GlobalSearchScope.ALL || draftChanged || effectiveQ.isBlank() || isSearching || isLoadingMore || !hasMoreResults) return
        val retryingAfterError = loadMoreError
        val nextPage = currentPage + 1
        isLoadingMore = true
        loadMoreError = false
        loadMoreJob = searchScopeCoroutine.launch {
            try {
                if (retryingAfterError) {
                    LinuxDoRepository.prepareForManualRecovery(explicitRetry = false)
                }
                val pageResult = LinuxDoRepository.searchCommunityPage(effectiveQ, submittedOrder.wireOrder, page = nextPage)
                val nextItems = pageResult.items
                if (nextItems.isEmpty()) {
                    hasMoreResults = false
                } else {
                    val existingKeys = results.asSequence().map { "${it.topicId}_${it.postNumber}" }.toHashSet()
                    val appended = nextItems.filter { "${it.topicId}_${it.postNumber}" !in existingKeys }
                    if (appended.isEmpty()) {
                        hasMoreResults = false
                    } else {
                        results = results + appended
                        currentPage = nextPage
                        hasMoreResults = pageResult.hasMore
                    }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                loadMoreError = true
            } finally {
                isLoadingMore = false
            }
        }
    }

    LaunchedEffect(appliedQuery, submittedOrder, submittedScope, reloadToken) {
        loadMoreJob?.cancel()
        isLoadingMore = false
        loadMoreError = false
        val effectiveQuery = appliedQuery
        val scopeKey = "${submittedScope.name}:$effectiveQuery"
        if (displayedSearch != scopeKey) {
            displayedSearch = scopeKey
            openedResults = emptySet()
        }
        if (effectiveQuery.isBlank()) {
            skipInitialRestoredFetch = false
            manualRecoveryRequested = false
            results = emptyList()
            userHits = emptyList()
            tagHits = emptyList()
            loadError = null
            hasMoreResults = false
            return@LaunchedEffect
        }
        if (
            skipInitialRestoredFetch &&
            reloadToken == 0 &&
            savedState != null &&
            effectiveQuery == savedState.effectiveQuery &&
            submittedOrder == savedState.submittedOrder &&
            submittedScope == savedState.scope
        ) {
            skipInitialRestoredFetch = false
            manualRecoveryRequested = false
            return@LaunchedEffect
        }
        skipInitialRestoredFetch = false
        val hasExtraFilter = advInTitle || advSolved || advRecentDays != 0 ||
            advCategorySlug.isNotBlank() || advTag.isNotBlank() || advAuthor.isNotBlank()
        if (savedState == null && submittedScope == GlobalSearchScope.ALL && initialResults.isNotEmpty() && reloadToken == 0 && sortOrder == SearchSortOrder.RELEVANCE && !hasExtraFilter && submittedQuery == initialQuery.trim()) {
            manualRecoveryRequested = false
            return@LaunchedEffect
        }
        val shouldPrepareRecovery = manualRecoveryRequested
        manualRecoveryRequested = false
        completedQuery = null
        isSearching = true
        currentPage = 1
        hasMoreResults = false
        loadError = null
        results = emptyList()
        userHits = emptyList()
        tagHits = emptyList()
        try {
            if (shouldPrepareRecovery) {
                LinuxDoRepository.prepareForManualRecovery()
            }
            if (submittedScope == GlobalSearchScope.USERS) {
                val foundUsers = LinuxDoRepository.searchDirectoryUsers(effectiveQuery, limit = 20)
                completedQuery = effectiveQuery
                userHits = foundUsers
                hasMoreResults = false
            } else {
                val firstPage = LinuxDoRepository.searchCommunityPage(effectiveQuery, submittedOrder.wireOrder, page = 1)
                completedQuery = effectiveQuery
                results = firstPage.items
                userHits = firstPage.users
                tagHits = firstPage.tags
                hasMoreResults = firstPage.hasMore
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            loadError = error.message ?: LinDoFeedCopy.SEARCH_FAILED_RETRY.text
        } finally {
            isSearching = false
        }
    }

    LaunchedEffect(netRestoreVer, siteVerifyVer) {
        val activeVerify = siteVerifyVer > 0 && siteVerifyVer != lastHandledSiteVerifyVer
        val passiveRestore = netRestoreVer > 0 && netRestoreVer != lastHandledNetRestoreVer
        if (activeVerify || passiveRestore) {
            lastHandledSiteVerifyVer = siteVerifyVer
            lastHandledNetRestoreVer = netRestoreVer
            if (appliedQuery.isNotBlank() && !draftChanged && !isSearching && loadError != null && (activeVerify || isTransientRecoverableLoadError(loadError))) {
                manualRecoveryRequested = false
                reloadToken++
            } else if (loadMoreError && !isSearching && !isLoadingMore) {
                loadMoreSearchResults()
            }
        }
    }

    val shouldTriggerLoadMore by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - 4
        }
    }

    LaunchedEffect(shouldTriggerLoadMore, hasMoreResults, isSearching, isLoadingMore, loadMoreError, draftChanged) {
        if (shouldTriggerLoadMore && hasMoreResults && !isSearching && !isLoadingMore && !loadMoreError) {
            loadMoreSearchResults()
        }
    }

    LaunchedEffect(Unit) {
        if (savedState == null && initialQuery.isBlank()) {
            delay(120L)
            runCatching { focusRequester.requestFocus() }
        }
    }

    LinDoFullScreenPage(
        onBack = onDismiss,
        containerColor = palette.canvas
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.cardSurface)
        ) {
            LinDoPageTopBar(
                title = LinDoFeedCopy.GLOBAL_SEARCH_TITLE.text,
                onBack = onDismiss
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val searchInputStyle = TextStyle(
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = palette.inkPrimary,
                        fontWeight = FontWeight.Medium
                    )
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 42.dp)
                            .clip(CircleShape)
                            .background(palette.subtleSurface)
                            .border(0.6.dp, palette.hairline, CircleShape)
                            .padding(start = 15.dp, end = if (query.isEmpty()) 15.dp else 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = LinDoIcons.Search,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = palette.inkTertiary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        var searchFieldValue by remember {
                            mutableStateOf(TextFieldValue(query, TextRange(query.length)))
                        }
                        val syncedSearchFieldValue = if (searchFieldValue.text == query) {
                            searchFieldValue
                        } else {
                            TextFieldValue(query, TextRange(query.length))
                        }
                        BasicTextField(
                            value = syncedSearchFieldValue,
                            onValueChange = { next ->
                                do_.linux.lindo.core.network.NetworkPolicyEngine.noteUserTyping(
                                    imeComposing = next.composition != null
                                )
                                val normalized = ImeInputGuard.normalizeSingleLine(next)
                                searchFieldValue = normalized
                                query = normalized.text
                                inputComposing = normalized.composition != null
                            },
                            singleLine = true,
                            textStyle = searchInputStyle,
                            cursorBrush = SolidColor(palette.brandGold),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                if (ImeInputGuard.canSubmitAction(syncedSearchFieldValue)) {
                                    performSearch(syncedSearchFieldValue.text)
                                }
                            }),
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 9.dp)
                                .focusRequester(focusRequester),
                            decorationBox = { inner ->
                                LinDoInputDecoration(
                                    query.isEmpty(),
                                    if (searchScope == GlobalSearchScope.USERS) platformCopy("输入用户名或昵称查找佬友...", "Nhập tên người dùng hoặc biệt danh để tìm bạn...") else LinDoFeedCopy.SEARCH_PLACEHOLDER.text,
                                    searchInputStyle,
                                    palette.inkSecondary,
                                    modifier = Modifier.fillMaxWidth(),
                                    innerTextField = inner
                                )
                            }
                        )
                        if (query.isNotEmpty()) {
                            IconButton(onClick = {
                                query = ""
                                inputComposing = false
                                searchFieldValue = TextFieldValue("")
                                submittedQuery = ""
                                appliedQuery = ""
                                results = emptyList()
                                userHits = emptyList()
                                tagHits = emptyList()
                                hasMoreResults = false
                                loadError = null
                                loadMoreJob?.cancel()
                                listState.requestScrollToItem(0)
                                focusRequester.requestFocus()
                            }) {
                                Icon(
                                    imageVector = LinDoIcons.Close,
                                    contentDescription = LinDoFeedCopy.CLEAR_SEARCH_DESC.text,
                                    modifier = Modifier.size(17.dp),
                                    tint = palette.inkSecondary
                                )
                            }
                        }
                    }

                    val canSubmitSearch = !inputComposing && !resolvingDirectLink &&
                        (recognizedLink != null || effectiveSubmittedSearchQuery(query, searchScope).isNotBlank())
                    TextButton(
                        enabled = canSubmitSearch,
                        onClick = { performSearch() },
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Text(
                            text = if (recognizedLink != null) {
                                if (resolvingDirectLink) platformCopy("解析中", "Đang phân tích") else platformCopy("直达", "Truy cập thẳng")
                            } else {
                                LinDoCommonCopy.SEARCH.text
                            },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (canSubmitSearch) palette.activeChipText else palette.inkTertiary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // 范围切换（综合 / 用户）固定在左侧，综合模式下右侧常驻「更多筛选」入口（窄屏手机无需横滑即可一键触达）
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.subtleSurface)
                            .border(0.5.dp, palette.hairline, RoundedCornerShape(14.dp))
                            .padding(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlobalSearchScope.entries.forEach { tab ->
                            val selectedScope = searchScope == tab
                            Box(
                                modifier = Modifier
                                    .testTag(if (tab == GlobalSearchScope.USERS) "search_scope_users" else "search_scope_all")
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selectedScope) palette.activeChipBg else Color.Transparent)
                                    .pointerHoverIcon(PointerIcon.Hand)
                                    .clickable { switchSearchScope(tab) }
                                    .padding(horizontal = 10.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = tab.label,
                                    fontSize = 11.8.sp,
                                    fontWeight = if (selectedScope) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selectedScope) palette.activeChipText else palette.inkSecondary
                                )
                            }
                        }
                    }

                    if (searchScope == GlobalSearchScope.ALL) {
                        val hasAdvFields = advCategorySlug.isNotBlank() || advTag.isNotBlank() || advAuthor.isNotBlank()
                        Box(
                            modifier = Modifier
                                .testTag("search_toggle_adv_filters")
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (showAdvancedPanel || hasAdvFields) palette.activeChipBg else palette.subtleSurface)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable { showAdvancedPanel = !showAdvancedPanel }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = if (hasAdvFields) platformCopy("更多筛选 · 已启用", "Thêm bộ lọc · Đang bật") else platformCopy("更多筛选", "Thêm bộ lọc"),
                                fontSize = 11.8.sp,
                                fontWeight = if (showAdvancedPanel || hasAdvFields) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (showAdvancedPanel || hasAdvFields) palette.activeChipText else palette.inkSecondary
                            )
                        }
                    } else {
                        Text(
                            text = platformCopy("按用户名或昵称直达主页与帖子", "Tìm trang cá nhân và bài viết theo tên người dùng hoặc biệt danh"),
                            fontSize = 11.8.sp,
                            color = palette.inkTertiary
                        )
                    }
                }

                // 综合模式下的快捷筛选胶囊（仅标题 / 已解决 / 时间范围）
                if (searchScope == GlobalSearchScope.ALL) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(top = 6.dp, bottom = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        @Composable
                        fun AdvChip(label: String, active: Boolean, onClick: () -> Unit) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (active) palette.activeChipBg else palette.subtleSurface)
                                    .clickable(onClick = onClick)
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 11.8.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (active) palette.activeChipText else palette.inkSecondary
                                )
                            }
                        }
                        AdvChip(platformCopy("仅搜标题", "Chỉ tìm tiêu đề"), advInTitle) {
                            val nextVal = !advInTitle
                            advInTitle = nextVal
                            applyDiscreteFilterOrOrderRefresh(nextInTitle = nextVal)
                        }
                        AdvChip(platformCopy("已解决", "Đã giải quyết"), advSolved) {
                            val nextVal = !advSolved
                            advSolved = nextVal
                            applyDiscreteFilterOrOrderRefresh(nextSolved = nextVal)
                        }
                        AdvChip(platformCopy("近 7 天", "7 ngày qua"), advRecentDays == 7) {
                            val nextDays = if (advRecentDays == 7) 0 else 7
                            advRecentDays = nextDays
                            applyDiscreteFilterOrOrderRefresh(nextRecentDays = nextDays)
                        }
                        AdvChip(platformCopy("近 30 天", "30 ngày qua"), advRecentDays == 30) {
                            val nextDays = if (advRecentDays == 30) 0 else 30
                            advRecentDays = nextDays
                            applyDiscreteFilterOrOrderRefresh(nextRecentDays = nextDays)
                        }
                        AdvChip(platformCopy("近一年", "1 năm qua"), advRecentDays == 365) {
                            val nextDays = if (advRecentDays == 365) 0 else 365
                            advRecentDays = nextDays
                            applyDiscreteFilterOrOrderRefresh(nextRecentDays = nextDays)
                        }
                    }
                }

                AnimatedVisibility(visible = searchScope == GlobalSearchScope.ALL && showAdvancedPanel) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.subtleSurface)
                            .border(0.6.dp, palette.hairline, RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = advCategorySlug,
                                onValueChange = { advCategorySlug = it },
                                singleLine = true,
                                label = { Text(platformCopy("版块", "Chuyên mục"), fontSize = 11.sp) },
                                placeholder = { Text(platformCopy("如 develop", "Ví dụ: develop"), fontSize = 11.5.sp) },
                                modifier = Modifier.weight(1f).testTag("search_filter_category"),
                                textStyle = TextStyle(fontSize = 12.5.sp, color = palette.inkPrimary)
                            )
                            OutlinedTextField(
                                value = advTag,
                                onValueChange = { advTag = it },
                                singleLine = true,
                                label = { Text(platformCopy("标签", "Thẻ"), fontSize = 11.sp) },
                                placeholder = { Text(platformCopy("如 人工智能", "Ví dụ: trí tuệ nhân tạo"), fontSize = 11.5.sp) },
                                modifier = Modifier.weight(1f).testTag("search_filter_tag"),
                                textStyle = TextStyle(fontSize = 12.5.sp, color = palette.inkPrimary)
                            )
                            OutlinedTextField(
                                value = advAuthor,
                                onValueChange = {
                                    advAuthor = it
                                    authorSuggestVisible = it.trim().removePrefix("@").removePrefix("＠").isNotEmpty()
                                },
                                singleLine = true,
                                label = { Text(platformCopy("@作者", "@tác giả"), fontSize = 11.sp) },
                                placeholder = { Text(platformCopy("用户名", "Tên người dùng"), fontSize = 11.5.sp) },
                                modifier = Modifier.weight(1f).testTag("search_filter_author"),
                                textStyle = TextStyle(fontSize = 12.5.sp, color = palette.inkPrimary)
                            )
                        }
                        if (authorSuggestVisible && authorSuggestions.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("search_author_suggestions")
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                authorSuggestions.forEach { u ->
                                    Row(
                                        modifier = Modifier
                                            .testTag("search_author_suggestion_${u.username}")
                                            .clip(CircleShape)
                                            .background(palette.cardSurface)
                                            .border(0.5.dp, palette.hairline, CircleShape)
                                            .pointerHoverIcon(PointerIcon.Hand)
                                            .clickable {
                                                advAuthor = u.username
                                                authorSuggestVisible = false
                                                applyDiscreteFilterOrOrderRefresh(nextAuthor = u.username)
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        SmartAvatar(
                                            username = u.username,
                                            avatarTemplate = u.avatarTemplate,
                                            animatedAvatar = null,
                                            size = 16.dp,
                                            enableAnimations = false
                                        )
                                        Text(
                                            text = "@${u.username}",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = palette.inkPrimary
                                        )
                                    }
                                }
                            }
                        }
                        val quickCategories = remember(LinuxDoRepository.categoryCatalogVersion) {
                            LinuxDoRepository.categories.filter { it.slug.isNotBlank() }.take(6)
                        }
                        if (quickCategories.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                quickCategories.forEach { cat ->
                                    val selectedCat = advCategorySlug.equals(cat.slug, ignoreCase = true)
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (selectedCat) palette.activeChipBg else palette.cardSurface)
                                            .clickable {
                                                val nextSlug = if (selectedCat) "" else cat.slug
                                                advCategorySlug = nextSlug
                                                applyDiscreteFilterOrOrderRefresh(nextCategorySlug = nextSlug)
                                            }
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = cat.name,
                                            fontSize = 11.sp,
                                            color = if (selectedCat) palette.activeChipText else palette.inkSecondary
                                        )
                                    }
                                }
                                if (advCategorySlug.isNotBlank() || advTag.isNotBlank() || advAuthor.isNotBlank()) {
                                    Text(
                                        text = platformCopy("清空", "Xóa"),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color(0xFFEF4444),
                                        modifier = Modifier
                                            .clickable {
                                                advCategorySlug = ""
                                                advTag = ""
                                                advAuthor = ""
                                                authorSuggestVisible = false
                                                applyDiscreteFilterOrOrderRefresh(
                                                    nextCategorySlug = "",
                                                    nextTag = "",
                                                    nextAuthor = ""
                                                )
                                            }
                                            .padding(horizontal = 6.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // 排序切换栏（仅综合模式显示：相关性 / 最新发帖 / 最多获赞 / 最多浏览）
                if (searchScope == GlobalSearchScope.ALL) {
                    val sortOrders = SearchSortOrder.entries
                    LinDoSectionTabs(
                        labels = sortOrders.map { it.labelCopy.text },
                        selectedIndex = sortOrder.ordinal,
                        fontSize = 13.4.sp
                    ) { idx ->
                        val nextOrd = sortOrders.getOrNull(idx) ?: SearchSortOrder.RELEVANCE
                        if (sortOrder != nextOrd) {
                            sortOrder = nextOrd
                            applyDiscreteFilterOrOrderRefresh(nextOrder = nextOrd)
                        }
                    }
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
        }

        // Freeze all snapshot state in composition before building LazyColumn intervals, and keep the
        // empty-results loading state outside LazyColumn so an async search state flip between composition
        // and Skiko/Desktop measure never shrinks MutableIntervalList mid-measure (IndexOutOfBoundsException).
        val frozenRecentTerms = RecentSearches.entries(historyOwner).toList()
        val frozenRecognizedLink = recognizedLink
        val frozenResolvingDirectLink = resolvingDirectLink
        val frozenQueryBlank = query.isBlank()
        val frozenDraftChanged = draftChanged
        val frozenSubmittedScope = submittedScope
        val frozenSearchScope = searchScope
        val frozenAppliedQueryBlank = appliedQuery.isBlank()
        val frozenResults = results
        val frozenUserHits = userHits
        val frozenTagHits = tagHits
        val frozenIsSearching = isSearching
        val frozenLoadError = loadError
        val frozenIsLoadingMore = isLoadingMore
        val frozenHasMoreResults = hasMoreResults
        val frozenLoadMoreError = loadMoreError

        val showStandaloneSearching = frozenIsSearching &&
            frozenResults.isEmpty() &&
            frozenUserHits.isEmpty() &&
            frozenRecognizedLink == null &&
            !(frozenQueryBlank && frozenRecentTerms.isNotEmpty()) &&
            !frozenDraftChanged

        if (showStandaloneSearching) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(palette.cardSurface)
                    .padding(vertical = 48.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                LinDoLoadingIndicator(label = LinDoCommonCopy.SEARCHING.text)
            }
        } else {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(palette.cardSurface),
            contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp)
        ) {
            if (frozenRecognizedLink != null) {
                item(key = "direct_topic_link") {
                    SearchDirectTopicLinkCard(
                        target = frozenRecognizedLink,
                        resolving = frozenResolvingDirectLink,
                        onClick = { openDirectLink(frozenRecognizedLink) }
                    )
                }
            }
            if (frozenQueryBlank && frozenRecentTerms.isNotEmpty()) {
                item(key = "search_history_header") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(platformCopy("搜索记录", "Lịch sử tìm kiếm"), Modifier.weight(1f), color = palette.inkSecondary, fontSize = 13.sp)
                        TextButton(onClick = { RecentSearches.clear(historyOwner) }) { Text(platformCopy("清空记录", "Xóa lịch sử")) }
                    }
                }
                items(frozenRecentTerms, key = { "recent:$it" }) { term ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(term, Modifier.weight(1f).clickable { query = term; performSearch(term) }.padding(8.dp),
                            color = palette.inkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { RecentSearches.remove(historyOwner, term) }) {
                            Icon(LinDoIcons.Close, contentDescription = platformCopy("删除搜索记录：$term", "Xóa lịch sử tìm kiếm: $term"), modifier = Modifier.size(16.dp), tint = palette.inkSecondary)
                        }
                    }
                }
            }
            if (frozenDraftChanged && frozenRecognizedLink == null) {
                item(key = "search_draft_prompt") { Text(platformCopy("点击搜索或按回车查看结果", "Nhấn Tìm kiếm hoặc Enter để xem kết quả"), Modifier.padding(16.dp), color = palette.inkSecondary, fontSize = 13.sp) }
                return@LazyColumn
            }
            if (frozenSubmittedScope == GlobalSearchScope.ALL && (frozenUserHits.isNotEmpty() || frozenTagHits.isNotEmpty())) {
                item(key = "search_entities") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (frozenUserHits.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                frozenUserHits.take(6).forEach { u ->
                                    Row(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(palette.subtleSurface)
                                            .border(0.5.dp, palette.hairline, CircleShape),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .testTag("search_user_hit_${u.username}")
                                                .pointerHoverIcon(PointerIcon.Hand)
                                                .clickable {
                                                    if (onInspectUser != null) {
                                                        onInspectUser(u.username)
                                                    } else {
                                                        searchPostsByAuthor(u.username)
                                                    }
                                                }
                                                .padding(start = 8.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            SmartAvatar(username = u.username, avatarTemplate = u.avatarTemplate, animatedAvatar = null, size = 18.dp, enableAnimations = false)
                                            Text("@${u.username}", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = palette.inkPrimary)
                                        }
                                        Box(
                                            modifier = Modifier
                                                .width(0.5.dp)
                                                .height(14.dp)
                                                .background(palette.hairline)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .testTag("search_user_hit_posts_${u.username}")
                                                .pointerHoverIcon(PointerIcon.Hand)
                                                .clickable { searchPostsByAuthor(u.username) }
                                                .padding(horizontal = 8.dp, vertical = 5.dp)
                                        ) {
                                            Text(platformCopy("看帖", "Xem bài"), fontSize = 11.2.sp, fontWeight = FontWeight.Medium, color = palette.activeChipText)
                                        }
                                    }
                                }
                            }
                        }
                        if (frozenTagHits.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                frozenTagHits.take(8).forEach { t ->
                                    Box(
                                        modifier = Modifier
                                            .testTag("search_tag_hit_${t.name}")
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(palette.subtleSurface)
                                            .clickable {
                                                if (onSelectTag != null) {
                                                    onSelectTag(t.name)
                                                } else {
                                                    val tagQ = "tags:${t.name}"
                                                    query = tagQ
                                                    performSearch(tagQ)
                                                }
                                            }
                                            .padding(horizontal = 9.dp, vertical = 4.dp)
                                    ) {
                                        Text("#${t.name}", fontSize = 11.8.sp, color = palette.activeChipText)
                                    }
                                }
                            }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
                    }
                }
            }
            if (frozenAppliedQueryBlank && frozenResults.isEmpty() && frozenUserHits.isEmpty() && !frozenIsSearching && frozenLoadError == null && frozenRecognizedLink == null) {
                if (frozenSearchScope == GlobalSearchScope.USERS) {
                    item(key = "search_users_placeholder") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = platformCopy("输入用户名或昵称后点击搜索，快速查看佬友主页或 TA 发布的帖子", "Nhập tên người dùng hoặc biệt danh rồi bấm tìm để xem nhanh trang cá nhân hoặc bài viết của bạn đó"),
                                fontSize = 13.sp,
                                color = palette.inkTertiary
                            )
                        }
                    }
                } else {
                item(key = "search_hot_keywords") {
                    val hotKeywordRows = remember {
                        listOf(
                            "Claude", "DeepSeek", "MCP", platformCopy("人工智能", "trí tuệ nhân tạo"),
                            "Cursor", platformCopy("开源项目", "Các dự án nguồn mở"), "Docker", platformCopy("快问快答", "Câu hỏi và câu trả lời nhanh")
                        ).chunked(2)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                    ) {
                        LinDoSectionHeader(title = LinDoFeedCopy.HOT_SEARCH_KEYWORDS_TITLE.text)
                        hotKeywordRows.forEachIndexed { rowIdx, rowKws ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                rowKws.forEachIndexed { colIdx, kw ->
                                    LinDoTagChip(
                                        name = kw,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            query = kw
                                            performSearch(kw)
                                        }
                                    )
                                    if (colIdx < 1) {
                                        Box(
                                            modifier = Modifier
                                                .width(0.5.dp)
                                                .height(22.dp)
                                                .background(palette.hairline)
                                        )
                                    }
                                }
                                if (rowKws.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                            if (rowIdx < hotKeywordRows.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    thickness = 0.5.dp,
                                    color = palette.hairline
                                )
                            }
                        }
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = palette.hairline
                    )
                }
                }
            } else if (frozenIsSearching && frozenResults.isEmpty() && frozenUserHits.isEmpty()) {
                item(key = "search_inline_loading") {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        LinDoLoadingIndicator(label = LinDoCommonCopy.SEARCHING.text)
                    }
                }
            } else if (frozenLoadError != null && frozenResults.isEmpty() && frozenUserHits.isEmpty()) {
                val errText = frozenLoadError
                val guestNeedsLogin = isGuestLoginRequiredError(UserApiKeyAuthManager.isAuthorized(), errText)
                item(key = "search_load_error") {
                    val requestLogin = LocalRequestGuestLogin.current
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        LinDoStatePanel(
                            state = LinDoMascotState.NetworkError,
                            detail = errText,
                            iconOverride = if (guestNeedsLogin) LinDoIcons.FaLock else null,
                            actionLabel = if (guestNeedsLogin && requestLogin != null) LinDoCommonCopy.GO_LOGIN.text else LinDoCommonCopy.RETRY.text,
                            showActionIcon = !guestNeedsLogin,
                            emphasizeAction = guestNeedsLogin,
                            onRetry = {
                                if (guestNeedsLogin && requestLogin != null) {
                                    requestLogin(
                                        GuestGateScenario.GLOBAL_SEARCH.titleCopy.text,
                                        GuestGateScenario.GLOBAL_SEARCH.subtitleCopy.text
                                    )
                                } else {
                                    performSearch(isManualRetry = true)
                                }
                            }
                        )
                    }
                }
            } else if (frozenSubmittedScope == GlobalSearchScope.USERS) {
                if (frozenUserHits.isEmpty() && !frozenIsSearching) {
                    item(key = "search_users_empty") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            LinDoEmptyState(platformCopy("未找到匹配的佬友，试试检查用户名拼写", "Không tìm thấy bạn phù hợp, hãy kiểm tra lại chính tả tên người dùng"))
                        }
                    }
                } else {
                    items(frozenUserHits, key = { "user_dir_${it.username}" }) { u ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("search_user_card_${u.username}")
                                .background(palette.cardSurface)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (onInspectUser != null) onInspectUser(u.username)
                                        else searchPostsByAuthor(u.username)
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                SmartAvatar(
                                    username = u.username,
                                    avatarTemplate = u.avatarTemplate,
                                    animatedAvatar = null,
                                    size = 38.dp,
                                    enableAnimations = false
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = u.name?.takeIf { it.isNotBlank() && it != u.username } ?: "@${u.username}",
                                            fontSize = 14.2.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.inkPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        u.trustLevel?.let { lv ->
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(palette.subtleSurface)
                                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                                            ) {
                                                Text(
                                                    text = "Lv$lv",
                                                    fontSize = 10.5.sp,
                                                    color = palette.inkTertiary
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = "@${u.username}",
                                        fontSize = 12.2.sp,
                                        color = palette.inkSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (onInspectUser != null) {
                                        Box(
                                            modifier = Modifier
                                                .testTag("search_user_profile_${u.username}")
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(palette.subtleSurface)
                                                .border(0.5.dp, palette.hairline, RoundedCornerShape(14.dp))
                                                .pointerHoverIcon(PointerIcon.Hand)
                                                .clickable { onInspectUser(u.username) }
                                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                        ) {
                                            Text(platformCopy("看主页", "Xem trang"), fontSize = 11.8.sp, color = palette.inkPrimary)
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .testTag("search_user_posts_${u.username}")
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(palette.activeChipBg)
                                            .pointerHoverIcon(PointerIcon.Hand)
                                            .clickable { searchPostsByAuthor(u.username) }
                                            .padding(horizontal = 10.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            text = platformCopy("看他的帖子", "Xem bài viết"),
                                            fontSize = 11.8.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = palette.activeChipText
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 66.dp),
                                thickness = 0.5.dp,
                                color = palette.hairline
                            )
                        }
                    }
                }
            } else if (frozenResults.isEmpty() && frozenUserHits.isEmpty() && frozenTagHits.isEmpty() && !frozenIsSearching) {
                item(key = "search_no_results") {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        LinDoEmptyState(LinDoFeedCopy.SEARCH_NO_RESULTS.text)
                    }
                }
            } else {
                itemsIndexed(frozenResults, key = { idx, item -> "${item.topicId}_${item.postNumber}_$idx" }, contentType = { _, _ -> "search-result" }) { _, item ->
                    val resultKey = item.topicId to item.postNumber
                    val opened = resultKey in openedResults || item.visited || ScreenTrackEngine.isTopicVisitedLocally(item.topicId)
                    GlobalSearchResultRow(
                        item = item,
                        opened = opened,
                        onClick = {
                            openedResults = openedResults + resultKey
                            onSelectResult(item.topicId, item.title, item.postNumber)
                        }
                    )
                }

                if (frozenResults.isNotEmpty()) {
                    item(key = "search_results_end_footer") {
                        LinearPulseLoadingFooter(
                            isLoadingMore = frozenIsLoadingMore,
                            hasMore = frozenHasMoreResults,
                            loadedCount = frozenResults.size,
                            isError = frozenLoadMoreError,
                            doneText = LinDoFeedCopy.SEARCH_END_TOTAL_COUNT.format(frozenResults.size),
                            onLoadMore = ::loadMoreSearchResults
                        )
                    }
                }
            }
        }
        }
    }
}

