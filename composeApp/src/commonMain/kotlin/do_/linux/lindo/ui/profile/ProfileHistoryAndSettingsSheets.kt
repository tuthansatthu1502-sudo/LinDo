// @contract
// Owned state:    Compose UI local state for history, cloud drafts, edit profile, follow & preferences sheets
// Inputs/Events:  UserReadHistorySheet, UserCloudDraftsSheet, EditProfileModalSheet, UserFollowNetworkSheet, UserAccountPreferencesSheet, LinDoReadRegressionPreview
// Forbidden:      direct network policy engines or global mutable singletons
// Log tag:        [android.ui.profile_history]
// Targeted test:  scripts/fast-verify.sh --compose-only

// @contract
// Owned state:    UI-scoped Compose remember/state (notifications/activities/bookmarks/PM/user-card/history/drafts/edit-profile/follow/preferences sheets)
// Inputs/Events:  same package do_.linux.lindo.ui
// Forbidden:      adding business/network policy logic inside UI composables; keep <60KB bytecode per @Composable
// Log tag:        [ui.profile_sheets]
// Targeted test:  scripts/fast-verify.sh --compose-only

package do_.linux.lindo.ui.profile
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.*
import do_.linux.lindo.ui.auth.*
import do_.linux.lindo.ui.components.*
import do_.linux.lindo.ui.home.*
import do_.linux.lindo.ui.navigation.*
import do_.linux.lindo.ui.overlays.*
import do_.linux.lindo.ui.search.*
import do_.linux.lindo.ui.theme.*
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.copy.*
import do_.linux.lindo.core.model.TopicSummary
import do_.linux.lindo.core.model.TopicUser
import do_.linux.lindo.core.model.UserFullProfileSummary
import do_.linux.lindo.core.network.ApiFailureKind
import do_.linux.lindo.core.network.ApiReadException
import do_.linux.lindo.core.discourse.CloudDraftItem
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.discourse.UserAccountPreferencesSnapshot
import do_.linux.lindo.core.session.UserApiKeyAuthManager
import do_.linux.lindo.core.compose.*
import do_.linux.lindo.core.render.DiscourseAstParser
import do_.linux.lindo.core.render.PostBlockNode
import do_.linux.lindo.ui.components.LinDoIcons
import do_.linux.lindo.ui.components.LocalLinDoNetworkRestoreVersion
import do_.linux.lindo.ui.components.LocalSiteVerificationRestoreVersion
import lindo.composeapp.generated.resources.*
import do_.linux.lindo.ui.components.UserTitleTag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

/**
 * 官方功能 10：阅读历史独立页面 (`GET /read.json`)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UserReadHistorySheet(
    browse: HistoryList,
    onDismiss: () -> Unit,
    onSelectTopic: (TopicSummary) -> Unit
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val netRestoreVer = LocalLinDoNetworkRestoreVersion.current
    var lastHandledNetRestoreVer by remember { mutableIntStateOf(netRestoreVer) }
    val siteVerifyVer = LocalSiteVerificationRestoreVersion.current
    var lastHandledSiteVerifyVer by remember { mutableIntStateOf(siteVerifyVer) }
    var items by browse.topics.items
    var historyPage by browse.topics.page
    var hasMore by browse.topics.hasMore
    var isLoadingMore by remember { mutableStateOf(false) }
    var loadMoreError by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var loadErrorIsChallenge429 by remember { mutableStateOf(false) }
    var reloadToken by remember { mutableIntStateOf(0) }
    var manualRecoveryRequested by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(!browse.topics.loaded) }
    var searchFieldValue by browse.field
    var committedSearchQuery by browse.query
    var cloudSearchResults by browse.results
    var isSearchingCloud by remember { mutableStateOf(false) }

    val serverRateLimitUntil by LinuxDoRepository.serverRateLimitUntilMs.collectAsState()
    val historyRateLimitUntil by LinuxDoRepository.readHistoryRateLimitUntilMs.collectAsState()
    val combinedRateLimitUntil = maxOf(serverRateLimitUntil, historyRateLimitUntil)
    var rateLimitRemainSecs by remember(combinedRateLimitUntil) {
        mutableIntStateOf(
            ((combinedRateLimitUntil - System.currentTimeMillis()).coerceAtLeast(0L) + 999L)
                .div(1_000L)
                .toInt()
        )
    }
    LaunchedEffect(combinedRateLimitUntil) {
        while (true) {
            val remainMs = (combinedRateLimitUntil - System.currentTimeMillis()).coerceAtLeast(0L)
            rateLimitRemainSecs = ((remainMs + 999L) / 1_000L).toInt()
            if (remainMs <= 0L) break
            delay(minOf(remainMs + 30L, 1_000L))
        }
    }
    val retryLockedByCooldown = rateLimitRemainSecs > 0

    val trimmedQuery = committedSearchQuery.trim()
    val filteredEntries = remember(items, cloudSearchResults, trimmedQuery) {
        do_.linux.lindo.core.site.ReadingHistorySearch.filterAndMerge(
            localAndLoaded = items,
            cloudSeenHits = cloudSearchResults,
            rawQuery = trimmedQuery
        )
    }

    LaunchedEffect(trimmedQuery) {
        if (browse.searched == trimmedQuery) return@LaunchedEffect
        browse.searched = null
        val seenQuery = do_.linux.lindo.core.site.ReadingHistorySearch.buildSeenQuery(trimmedQuery)
        if (seenQuery == null) {
            cloudSearchResults = emptyList()
            browse.searched = trimmedQuery
            isSearchingCloud = false
            return@LaunchedEffect
        }
        isSearchingCloud = true
        delay(340L)
        try {
            val page = LinuxDoRepository.searchCommunityPage(seenQuery, page = 1)
            cloudSearchResults = page.items.distinctBy { it.topicId }.map { hit ->
                TopicSummary(
                    id = hit.topicId,
                    title = hit.title,
                    slug = "",
                    postsCount = hit.postsCount.coerceAtLeast(1),
                    replyCount = (hit.postsCount - 1).coerceAtLeast(0),
                    views = 0,
                    likeCount = hit.likeCount,
                    categoryId = 0,
                    categoryName = hit.categoryName,
                    categoryColorHex = hit.categoryColorHex,
                    excerpt = hit.blurb.takeIf { it.isNotBlank() },
                    lastPostedAt = hit.createdAtText,
                    originalPoster = TopicUser(
                        id = 0,
                        username = hit.username.ifBlank { "user" },
                        name = hit.username.ifBlank { null },
                        avatarTemplate = hit.avatarTemplate
                    )
                )
            }
            browse.searched = trimmedQuery
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            cloudSearchResults = emptyList()
        } finally {
            isSearchingCloud = false
        }
    }

    fun loadMoreHistory() {
        if (isLoading || isLoadingMore || loadError != null || items.isEmpty() || !hasMore || rateLimitRemainSecs > 0) return
        val retryingAfterError = loadMoreError
        isLoadingMore = true
        loadMoreError = false
        scope.launch {
            try {
                if (retryingAfterError && LinuxDoRepository.getReadHistoryRateLimitRemainingMs() <= 0L) {
                    LinuxDoRepository.prepareForManualRecovery(explicitRetry = false)
                }
                val nextPage = historyPage + 1
                val nextBatch = LinuxDoRepository.fetchReadHistoryTopics(page = nextPage)
                val merged = (items + nextBatch).distinctBy { it.id }
                val added = merged.size - items.size
                items = merged
                historyPage = nextPage
                hasMore = nextBatch.size >= 20 && added > 0
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                loadMoreError = true
            } finally {
                isLoadingMore = false
            }
        }
    }

    LaunchedEffect(browse, reloadToken) {
        if (browse.topics.loaded && reloadToken == 0) return@LaunchedEffect
        val shouldPrepareRecovery = manualRecoveryRequested
        val forceFreshPage0 = reloadToken > 0
        manualRecoveryRequested = false
        isLoading = true
        loadError = null
        loadErrorIsChallenge429 = false
        try {
            if (shouldPrepareRecovery && LinuxDoRepository.getReadHistoryRateLimitRemainingMs() <= 0L) {
                LinuxDoRepository.prepareForManualRecovery(explicitRetry = false)
            }
            val loaded = LinuxDoRepository.fetchReadHistoryTopics(
                page = 0,
                forceRefresh = forceFreshPage0
            )
            items = loaded
            historyPage = 0
            hasMore = loaded.size >= 20
            browse.topics.loaded = true
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            loadErrorIsChallenge429 = (error as? ApiReadException)?.isChallenge429 == true
            loadError = error.message ?: LinDoCommonCopy.LOAD_FAILED.text
        } finally {
            isLoading = false
        }
    }

    LaunchedEffect(netRestoreVer, siteVerifyVer) {
        val activeVerify = siteVerifyVer > 0 && siteVerifyVer != lastHandledSiteVerifyVer
        val passiveRestore = netRestoreVer > 0 && netRestoreVer != lastHandledNetRestoreVer
        if (activeVerify || passiveRestore) {
            lastHandledSiteVerifyVer = siteVerifyVer
            lastHandledNetRestoreVer = netRestoreVer
            if (!isLoading && loadError != null && (activeVerify || isTransientRecoverableLoadError(loadError))) {
                manualRecoveryRequested = false
                reloadToken++
            } else if (loadMoreError && !isLoading && !isLoadingMore) {
                loadMoreHistory()
            }
        }
    }

    LinDoFullScreenPage(
        onBack = onDismiss,
        containerColor = palette.cardSurface
    ) {
        LinDoPageTopBar(
            title = LinDoMessagesCopy.READ_HISTORY_TITLE.text,
            onBack = onDismiss,
            trailingContent = {
                IconButton(
                    enabled = !isLoading && !retryLockedByCooldown,
                    modifier = Modifier.testTag("read_history_refresh_btn"),
                    onClick = {
                        if (LinuxDoRepository.getReadHistoryRateLimitRemainingMs() > 0L) return@IconButton
                        manualRecoveryRequested = true
                        reloadToken++
                    }
                ) {
                    Icon(
                        LinDoIcons.Refresh,
                        LinDoCommonCopy.REFRESH.text,
                        Modifier.size(19.dp),
                        tint = if (retryLockedByCooldown) palette.inkTertiary else palette.inkSecondary
                    )
                }
            }
        )
        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(palette.subtleSurface)
                .border(0.5.dp, palette.hairline, RoundedCornerShape(10.dp))
                .padding(horizontal = 11.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = LinDoIcons.Search,
                contentDescription = platformCopy("搜索历史记录", "Tìm trong lịch sử"),
                tint = palette.inkTertiary,
                modifier = Modifier.size(15.dp)
            )
            // Reserve one line before the search field finishes measuring the restored text.
            // A taller first viewport would clamp the last few pixels of a scrolled-to-end list.
            val lineHeight = 20.sp
            Box(
                modifier = Modifier.weight(1f).heightIn(min = with(LocalDensity.current) { lineHeight.toDp() }),
                contentAlignment = Alignment.CenterStart
            ) {
                if (searchFieldValue.text.isEmpty()) {
                    Text(
                        text = platformCopy("搜索历史记录（标题、作者、分类、#ID）", "Tìm trong lịch sử (tiêu đề, tác giả, chuyên mục, #ID)"),
                        fontSize = 13.sp,
                        lineHeight = lineHeight,
                        color = palette.inkTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = searchFieldValue,
                    onValueChange = { next ->
                        do_.linux.lindo.core.network.NetworkPolicyEngine.noteUserTyping(
                            imeComposing = next.composition != null
                        )
                        val normalized = ImeInputGuard.normalizeSingleLine(next)
                        searchFieldValue = normalized
                        val next = ImeInputGuard.resolveCommittedQuery(committedSearchQuery, normalized)
                        if (next != committedSearchQuery) browse.topics.list.requestScrollToItem(0)
                        committedSearchQuery = next
                    },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = palette.inkPrimary,
                        fontSize = 13.5.sp,
                        lineHeight = lineHeight
                    ),
                    cursorBrush = SolidColor(palette.brandGold),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (isSearchingCloud) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .size(14.dp)
                        .testTag("history_cloud_searching_spinner"),
                    strokeWidth = 1.6.dp,
                    color = palette.inkTertiary
                )
            }
            if (searchFieldValue.text.isNotEmpty()) {
                Icon(
                    imageVector = LinDoIcons.Close,
                    contentDescription = platformCopy("清除搜索", "Xóa tìm kiếm"),
                    tint = palette.inkTertiary,
                    modifier = Modifier
                        .size(16.dp)
                        .clickable {
                            searchFieldValue = TextFieldValue("")
                            committedSearchQuery = ""
                            browse.topics.list.requestScrollToItem(0)
                        }
                )
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
        if (isLoading) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                LinDoLoadingIndicator(label = LinDoCommonCopy.LOADING.text)
            }
        } else {
            LazyColumn(
                state = browse.topics.list,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                if (loadError != null && trimmedQuery.isEmpty()) {
                    item(key = "error") {
                        Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                            if (retryLockedByCooldown) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.subtleSurface)
                                        .border(0.5.dp, palette.hairline, RoundedCornerShape(10.dp))
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                        .testTag("read_history_rate_limit_card"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    LinDoMascot(
                                        LinDoMascotState.NetworkError,
                                        size = 20.dp,
                                        compact = true,
                                        animate = false
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = platformCopy("请求较频繁，请在 ${rateLimitRemainSecs} 秒后重试", "Yêu cầu quá thường xuyên, vui lòng thử lại sau ${rateLimitRemainSecs} giây"),
                                        modifier = Modifier.weight(1f),
                                        fontSize = 12.sp,
                                        lineHeight = 18.sp,
                                        color = palette.inkSecondary
                                    )
                                    TextButton(
                                        onClick = {},
                                        enabled = false,
                                        modifier = Modifier.testTag("read_history_retry_btn"),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = platformCopy("重试 (${rateLimitRemainSecs}s)", "Thử lại (${rateLimitRemainSecs}s)"),
                                            fontSize = 11.8.sp,
                                            color = palette.inkTertiary,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            } else {
                                LinDoLoadFailure(
                                    message = loadError!!,
                                    isChallenge429 = loadErrorIsChallenge429,
                                    onRetry = {
                                        if (LinuxDoRepository.getReadHistoryRateLimitRemainingMs() > 0L) return@LinDoLoadFailure
                                        manualRecoveryRequested = true
                                        reloadToken++
                                    }
                                )
                            }
                        }
                    }
                }
                if (trimmedQuery.isNotEmpty() && filteredEntries.isEmpty() && !isSearchingCloud) {
                    item(key = "empty_search") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            LinDoEmptyState(message = platformCopy("未找到包含「$trimmedQuery」的阅读记录", "Không tìm thấy lịch sử đọc chứa “$trimmedQuery”"))
                        }
                    }
                } else if (trimmedQuery.isEmpty() && items.isEmpty() && loadError == null) {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            LinDoEmptyState(message = LinDoMessagesCopy.EMPTY_READ_HISTORY.text)
                        }
                    }
                } else {
                    itemsIndexed(
                        filteredEntries,
                        key = { _, entry -> entry.topic.id },
                        contentType = { _, _ -> "topic" }
                    ) { _, entry ->
                        CommunityTopicItem(
                            topic = entry.topic,
                            isSelected = false,
                            isCompact = true,
                            enableAnimations = false,
                            trailingAction = if (entry.fromCloudSearch) {
                                {
                                    Text(
                                        text = platformCopy("更早记录", "Lịch sử trước đó"),
                                        fontSize = 10.5.sp,
                                        color = palette.inkTertiary,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(palette.subtleSurface)
                                            .padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            } else {
                                null
                            },
                            onClick = { onSelectTopic(entry.topic) }
                        )
                        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
                    }
                    if (trimmedQuery.isEmpty()) {
                        item(key = "history_footer") {
                            LinearPulseLoadingFooter(
                                isLoadingMore = isLoadingMore,
                                hasMore = hasMore,
                                loadedCount = items.size,
                                isError = loadMoreError,
                                onLoadMore = ::loadMoreHistory
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 官方功能 11：云端草稿箱抽屉 (`GET /drafts.json` + `DELETE /drafts/{key}.json`)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UserCloudDraftsSheet(listState: LazyListState, onDismiss: () -> Unit, onOpenDraftTopic: (CloudDraftItem) -> Unit) {
    val netRestoreVer = LocalLinDoNetworkRestoreVersion.current
    var lastHandledNetRestoreVer by remember { mutableIntStateOf(netRestoreVer) }
    val siteVerifyVer = LocalSiteVerificationRestoreVersion.current
    var lastHandledSiteVerifyVer by remember { mutableIntStateOf(siteVerifyVer) }
    var restoreRemountKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(netRestoreVer, siteVerifyVer) {
        val activeVerify = siteVerifyVer > 0 && siteVerifyVer != lastHandledSiteVerifyVer
        val passiveRestore = netRestoreVer > 0 && netRestoreVer != lastHandledNetRestoreVer
        if (activeVerify || passiveRestore) {
            lastHandledSiteVerifyVer = siteVerifyVer
            lastHandledNetRestoreVer = netRestoreVer
            LinuxDoRepository.prepareForManualRecovery()
            restoreRemountKey++
        }
    }
    androidx.compose.runtime.key(restoreRemountKey) {
        UserDraftsSheet(onDismiss, onOpenDraftTopic, listState = listState)
    }
}

/**
 * 官方功能 12：原生个人资料编辑页面 (`GET /u/{username}.json` + `PUT /u/{username}.json`)
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun EditProfileModalSheet(
    username: String,
    initial: UserAccountPreferencesSnapshot?,
    onOpenWeb: () -> Unit,
    fullProfile: UserFullProfileSummary?,
    onDismiss: () -> Unit,
    onSaved: () -> Unit
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val netRestoreVer = LocalLinDoNetworkRestoreVersion.current
    var lastHandledNetRestoreVer by remember { mutableIntStateOf(netRestoreVer) }
    val siteVerifyVer = LocalSiteVerificationRestoreVersion.current
    var lastHandledSiteVerifyVer by remember { mutableIntStateOf(siteVerifyVer) }
    var original by remember { mutableStateOf<UserAccountPreferencesSnapshot?>(null) }
    var displayName by remember { mutableStateOf(fullProfile?.displayName.orEmpty()) }
    var userTitle by remember { mutableStateOf(fullProfile?.title.orEmpty()) }
    var location by remember { mutableStateOf(fullProfile?.location.orEmpty()) }
    var website by remember { mutableStateOf(fullProfile?.websiteUrl.orEmpty()) }
    var bioRaw by remember { mutableStateOf("") }
    var availableTitles by remember {
        mutableStateOf(
            fullProfile?.badges.orEmpty().filter { it.allowTitle }.map { it.name }.distinct()
        )
    }
    var titleDropdownExpanded by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadToken by remember { mutableIntStateOf(0) }
    var manualRecoveryRequested by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(username, reloadToken) {
        val shouldPrepareRecovery = manualRecoveryRequested
        manualRecoveryRequested = false
        isLoading = true
        loadError = null
        try {
            if (shouldPrepareRecovery) {
                LinuxDoRepository.prepareForManualRecovery()
            }
            val snap = initial?.takeIf { reloadToken == 0 && it.username.equals(username, ignoreCase = true) }
                ?: LinuxDoRepository.fetchUserAccountPreferences(username, includeBadgeTitles = false)
                ?: throw ApiReadException(ApiFailureKind.Connection)
            original = snap
            displayName = snap.displayName
            userTitle = snap.title
            location = snap.location
            website = snap.website
            bioRaw = snap.bioRaw
            if (snap.availableTitles.isNotEmpty()) {
                availableTitles = snap.availableTitles
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            loadError = error.message ?: LinDoMessagesCopy.PROFILE_SYNC_PAUSED_SAFE.text
        } finally {
            isLoading = false
        }
    }

    // A missing title list must never hold up the editor or cause a second profile read.
    LaunchedEffect(original?.username) {
        val owner = original?.username ?: return@LaunchedEffect
        val titles = LinuxDoRepository.fetchProfileBadgeTitles(owner)
        if (titles.isNotEmpty()) availableTitles = (titles + availableTitles).distinct()
    }

    LaunchedEffect(netRestoreVer, siteVerifyVer) {
        val activeVerify = siteVerifyVer > 0 && siteVerifyVer != lastHandledSiteVerifyVer
        val passiveRestore = netRestoreVer > 0 && netRestoreVer != lastHandledNetRestoreVer
        if (activeVerify || passiveRestore) {
            lastHandledSiteVerifyVer = siteVerifyVer
            lastHandledNetRestoreVer = netRestoreVer
            if (activeVerify && statusMessage.isVerificationRecoverableError()) {
                statusMessage = null
            }
            if (!isLoading && loadError != null && !isRateLimitErrorMessage(loadError) &&
                (activeVerify || isTransientRecoverableLoadError(loadError))) {
                reloadToken++
            }
        }
    }

    val titleOptions = remember(availableTitles, userTitle) {
        val merged = buildList {
            add(LinDoMessagesCopy.NO_USER_TITLE_OPTION.text to "")
            if (userTitle.isNotBlank() && userTitle !in availableTitles) {
                add(userTitle to userTitle)
            }
            availableTitles.forEach { t ->
                if (t.isNotBlank()) add(t to t)
            }
        }
        merged.distinctBy { it.second }
    }

    LinDoFullScreenPage(
        onBack = onDismiss,
        containerColor = palette.cardSurface
    ) {
        LinDoPageTopBar(
            title = LinDoMessagesCopy.EDIT_PROFILE_TITLE.text,
            onBack = onDismiss,
            trailingContent = {
                TextButton(onClick = onOpenWeb, enabled = !isSaving) { Text(platformCopy("网页版", "Bản web")) }
                val canSave = !isSaving && !isLoading && loadError == null && original?.let {
                    it.displayName != displayName || it.bioRaw != bioRaw || it.title != userTitle ||
                        it.location != location || it.website != website
                } == true
                TextButton(
                    enabled = canSave,
                    onClick = {
                        isSaving = true
                        statusMessage = null
                        scope.launch {
                            val res = LinuxDoRepository.updateUserProfileInfoResult(
                                username = username,
                                displayName = displayName.takeIf { it != original?.displayName },
                                bioRaw = bioRaw.takeIf { original?.canEditBio == true && it != original?.bioRaw },
                                title = userTitle.takeIf { it != original?.title },
                                location = location.takeIf { it != original?.location },
                                website = website.takeIf { it != original?.website }
                            )
                            isSaving = false
                            if (res.isSuccess) {
                                onSaved()
                            } else {
                                statusMessage = res.exceptionOrNull()?.message ?: LinDoCommonCopy.SAVE_FAILED_RETRY.text
                            }
                        }
                    }
                ) {
                    Text(
                        text = if (isSaving) LinDoCommonCopy.SAVING_ELLIPSIS.text else LinDoCommonCopy.SAVE.text,
                        fontWeight = FontWeight.Bold,
                        color = if (canSave) palette.brandGold else palette.inkTertiary
                    )
                }
            }
        )
        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)

        if (isLoading) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                LinDoLoadingIndicator(label = LinDoMessagesCopy.SYNCING_PROFILE_SHORT.text)
            }
        } else if (loadError != null) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                LinDoStatePanel(
                    state = LinDoMascotState.NetworkError,
                    detail = loadError!!,
                    onRetry = {
                        manualRecoveryRequested = true
                        reloadToken++
                    }
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                // 顶部原生用户身份栏（与 PublicUserCardSheet 保持一致）
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GoogleAccountRingAvatar(
                        letter = displayName.ifBlank { username.ifBlank { "L" } },
                        username = username.ifBlank { displayName.ifBlank { "L" } },
                        avatarUrl = fullProfile?.avatarTemplate,
                        animatedAvatar = fullProfile?.animatedAvatar,
                        primaryGroupName = fullProfile?.primaryGroupName,
                        flair = fullProfile?.flair,
                        avatarSize = 56.dp,
                        strokeWidth = 2.dp
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = displayName.ifBlank { username },
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Text(
                                text = LinDoCommonCopy.AT_USERNAME.format(username),
                                fontSize = 12.2.sp,
                                color = palette.inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = fullProfile?.trustLevelName?.takeIf { it.isNotBlank() } ?: LinDoCommonCopy.LINUX_DO_COMMUNITY_MEMBER.text,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.brandGold,
                                maxLines = 1,
                                softWrap = false
                            )
                            if (userTitle.isNotBlank()) {
                                UserTitleTag(title = userTitle)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)

                // 1. 昵称 / 显示名称（原生无框单行输入行）
                NativeProfileInputRow(
                    label = LinDoMessagesCopy.FIELD_DISPLAY_NAME.text,
                    value = displayName,
                    onValueChange = { displayName = it },
                    placeholder = LinDoMessagesCopy.PLACEHOLDER_DISPLAY_NAME.text,
                    enabled = !isSaving
                )
                HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)

                // 2. 个人头衔（原生下拉选择框 DropdownMenu）
                Box(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .rowClickable(enabled = !isSaving) { titleDropdownExpanded = true }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = LinDoMessagesCopy.FIELD_USER_TITLE.text,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.inkSecondary,
                            modifier = Modifier.width(88.dp)
                        )
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = userTitle.ifBlank { LinDoMessagesCopy.NO_USER_TITLE_OPTION.text },
                                fontSize = 14.5.sp,
                                fontWeight = if (userTitle.isNotBlank()) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (userTitle.isNotBlank()) palette.inkPrimary else palette.inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                imageVector = if (titleDropdownExpanded) LinDoIcons.ChevronUp else LinDoIcons.ChevronDown,
                                contentDescription = LinDoMessagesCopy.SELECT_USER_TITLE_DIALOG.text,
                                modifier = Modifier.size(15.dp),
                                tint = palette.inkSecondary
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = titleDropdownExpanded,
                        onDismissRequest = { titleDropdownExpanded = false },
                        modifier = Modifier
                            .background(palette.cardSurface)
                            .widthIn(min = 220.dp, max = 320.dp)
                    ) {
                        LinDoScaledPopupContent {
                        Column {
                        titleOptions.forEach { (label, value) ->
                            val selected = userTitle == value
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = label,
                                        fontSize = 13.8.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (selected) palette.brandGold else palette.inkPrimary
                                    )
                                },
                                trailingIcon = if (selected) {
                                    {
                                        Icon(
                                            imageVector = LinDoIcons.Check,
                                            contentDescription = LinDoCommonCopy.SELECTED.text,
                                            modifier = Modifier.size(16.dp),
                                            tint = palette.brandGold
                                        )
                                    }
                                } else null,
                                onClick = {
                                    userTitle = value
                                    titleDropdownExpanded = false
                                }
                            )
                        }
                        }
                        }
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)

                // 3. 所在地
                NativeProfileInputRow(
                    label = LinDoMessagesCopy.FIELD_LOCATION.text,
                    value = location,
                    onValueChange = { location = it },
                    placeholder = LinDoMessagesCopy.PLACEHOLDER_LOCATION.text,
                    enabled = !isSaving
                )
                HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)

                // 4. 个人网站
                NativeProfileInputRow(
                    label = LinDoMessagesCopy.FIELD_WEBSITE.text,
                    value = website,
                    onValueChange = { website = it },
                    placeholder = LinDoMessagesCopy.PLACEHOLDER_WEBSITE.text,
                    enabled = !isSaving
                )
                HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)

                // 5. 个人简介（多行无框原生文本区）
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = LinDoMessagesCopy.FIELD_BIO.text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.inkSecondary
                    )
                    val bioStyle = TextStyle(
                        color = palette.inkPrimary,
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                    BasicTextField(
                        value = bioRaw,
                        onValueChange = {
                            do_.linux.lindo.core.network.NetworkPolicyEngine.noteUserTyping()
                            bioRaw = it
                        },
                        enabled = !isSaving && original?.canEditBio == true,
                        minLines = 4,
                        maxLines = 8,
                        textStyle = bioStyle,
                        cursorBrush = SolidColor(palette.brandGold),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 96.dp),
                        decorationBox = { inner ->
                            LinDoInputDecoration(
                                empty = bioRaw.isEmpty(),
                                placeholder = if (original?.canEditBio == true) LinDoMessagesCopy.FIELD_BIO.text else platformCopy("未获取到简介原文，请在网页版编辑", "Không lấy được nội dung giới thiệu gốc, hãy sửa trên bản web"),
                                textStyle = bioStyle,
                                placeholderColor = palette.inkTertiary,
                                modifier = Modifier.fillMaxWidth(),
                                alignment = Alignment.TopStart,
                                innerTextField = inner
                            )
                        }
                    )
                }
                HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)

                statusMessage?.let { msg ->
                    Spacer(modifier = Modifier.height(12.dp))
                    LinDoFeedbackRow(message = msg, state = LinDoMascotState.NetworkError)
                }
            }
        }
    }
}

@Composable
internal fun NativeProfileInputRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    enabled: Boolean
) {
    val palette = LocalPalette.current
    val textStyle = TextStyle(
        color = palette.inkPrimary,
        fontSize = 14.2.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = palette.inkSecondary,
            modifier = Modifier.width(88.dp)
        )
        BasicTextField(
            value = value,
            onValueChange = { next ->
                do_.linux.lindo.core.network.NetworkPolicyEngine.noteUserTyping()
                onValueChange(next.replace(Regex("[\\r\\n]+"), " "))
            },
            enabled = enabled,
            singleLine = true,
            maxLines = 1,
            textStyle = textStyle,
            cursorBrush = SolidColor(palette.brandGold),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                LinDoInputDecoration(
                    empty = value.isEmpty(),
                    placeholder = placeholder,
                    textStyle = textStyle,
                    placeholderColor = palette.inkTertiary,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    alignment = Alignment.CenterStart,
                    innerTextField = inner
                )
            }
        )
    }
}

/**
 * 官方功能 13：原生关注与粉丝网络页面 (`GET /u/{username}/follow/following.json` | `followers.json` | `feed.json`)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UserFollowNetworkSheet(
    browse: FollowList,
    username: String,
    onDismiss: () -> Unit,
    onInspectUser: (String) -> Unit,
    onSelectActivity: (Int, String, Int?) -> Unit
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val netRestoreVer = LocalLinDoNetworkRestoreVersion.current
    var lastHandledNetRestoreVer by remember { mutableIntStateOf(netRestoreVer) }
    val siteVerifyVer = LocalSiteVerificationRestoreVersion.current
    var lastHandledSiteVerifyVer by remember { mutableIntStateOf(siteVerifyVer) }
    var activeTab by browse.tab
    var users by browse.users
    var feedItems by browse.feed.items
    var isLoading by remember { mutableStateOf(!browse.feed.loaded) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var followActionError by remember { mutableStateOf<String?>(null) }
    var togglingUsernames by remember { mutableStateOf<Set<String>>(emptySet()) }
    val currentUsername = UserApiKeyAuthManager.currentUser?.username.orEmpty()
    var isLoadingMoreFeed by remember { mutableStateOf(false) }
    var loadMoreFeedError by remember { mutableStateOf(false) }
    var hasMoreFeed by browse.feed.hasMore
    var feedPage by browse.feed.page
    var reloadToken by remember { mutableIntStateOf(0) }
    var manualRecoveryRequested by remember { mutableStateOf(false) }
    var loadMoreFeedJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    LaunchedEffect(browse, username, activeTab, reloadToken) {
        if (browse.feed.loaded && reloadToken == 0) return@LaunchedEffect
        loadMoreFeedJob?.cancel()
        isLoadingMoreFeed = false
        val shouldPrepareRecovery = manualRecoveryRequested
        manualRecoveryRequested = false
        isLoading = true
        loadError = null
        loadMoreFeedError = false
        try {
            if (shouldPrepareRecovery) {
                LinuxDoRepository.prepareForManualRecovery()
            }
            if (activeTab == FollowNetworkTab.FEED) {
                feedPage = 0
                val firstPage = LinuxDoRepository.fetchUserFollowFeed(username, page = 0)
                feedItems = firstPage
                hasMoreFeed = firstPage.size >= 15
            } else {
                users = LinuxDoRepository.fetchUserFollowList(
                    username = username,
                    followers = activeTab == FollowNetworkTab.FOLLOWERS
                )
            }
            browse.feed.loaded = true
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            loadError = error.message ?: LinDoCommonCopy.LOAD_FAILED.text
        } finally {
            isLoading = false
        }
    }

    fun loadMoreFeed() {
        if (isLoadingMoreFeed || !hasMoreFeed || isLoading || activeTab != FollowNetworkTab.FEED) return
        val retryingAfterError = loadMoreFeedError
        val nextPage = feedPage + 1
        isLoadingMoreFeed = true
        loadMoreFeedError = false
        loadMoreFeedJob?.cancel()
        loadMoreFeedJob = scope.launch {
            try {
                if (retryingAfterError) {
                    LinuxDoRepository.prepareForManualRecovery(explicitRetry = false)
                }
                val more = LinuxDoRepository.fetchUserFollowFeed(username, page = nextPage)
                if (more.isEmpty()) {
                    hasMoreFeed = false
                } else {
                    val existingKeys = feedItems.map { "${it.id}_${it.topicId}_${it.postNumber}" }.toHashSet()
                    val deduped = more.filter { "${it.id}_${it.topicId}_${it.postNumber}" !in existingKeys }
                    if (deduped.isEmpty()) {
                        hasMoreFeed = false
                    } else {
                        feedItems = feedItems + deduped
                        feedPage = nextPage
                        hasMoreFeed = more.size >= 15
                    }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                loadMoreFeedError = true
            } finally {
                isLoadingMoreFeed = false
            }
        }
    }

    LaunchedEffect(netRestoreVer, siteVerifyVer) {
        val activeVerify = siteVerifyVer > 0 && siteVerifyVer != lastHandledSiteVerifyVer
        val passiveRestore = netRestoreVer > 0 && netRestoreVer != lastHandledNetRestoreVer
        if (activeVerify || passiveRestore) {
            lastHandledSiteVerifyVer = siteVerifyVer
            lastHandledNetRestoreVer = netRestoreVer
            if (activeVerify && followActionError.isVerificationRecoverableError()) {
                followActionError = null
            }
            if (!isLoading && loadError != null && (activeVerify || isTransientRecoverableLoadError(loadError))) {
                manualRecoveryRequested = false
                reloadToken++
            } else if (activeTab == FollowNetworkTab.FEED && loadMoreFeedError && !isLoading && !isLoadingMoreFeed) {
                loadMoreFeed()
            }
        }
    }

    LinDoFullScreenPage(
        onBack = onDismiss,
        containerColor = palette.cardSurface
    ) {
        LinDoPageTopBar(
            title = LinDoMessagesCopy.ROW_FOLLOW_NETWORK.text,
            onBack = onDismiss,
            trailingContent = {
                IconButton(onClick = {
                    manualRecoveryRequested = true
                    reloadToken++
                }) {
                    Icon(LinDoIcons.Refresh, LinDoCommonCopy.REFRESH.text, Modifier.size(19.dp), tint = palette.inkSecondary)
                }
            }
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.cardSurface)
                .padding(horizontal = 16.dp)
        ) {
            LinDoSectionTabs(
                labels = FollowNetworkTab.entries.map { it.labelCopy.text },
                selectedIndex = activeTab.ordinal,
                fontSize = 14.sp
            ) { idx ->
                FollowNetworkTab.entries.getOrNull(idx)?.takeIf { it != activeTab }?.let {
                    browse.feed.loaded = false
                    browse.feed.list.requestScrollToItem(0)
                    activeTab = it
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)

        followActionError?.let { msg ->
            LinDoFeedbackRow(message = msg, state = LinDoMascotState.NetworkError, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }

        if (isLoading) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                LinDoLoadingIndicator(label = LinDoCommonCopy.LOADING.text)
            }
        } else if (
            loadError != null && (
                (activeTab == FollowNetworkTab.FEED && feedItems.isEmpty()) ||
                (activeTab != FollowNetworkTab.FEED && users.isEmpty())
            )
        ) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                LinDoStatePanel(
                    state = LinDoMascotState.NetworkError,
                    detail = loadError!!,
                    onRetry = {
                        manualRecoveryRequested = true
                        reloadToken++
                    }
                )
            }
        } else if (activeTab == FollowNetworkTab.FEED) {
            LazyColumn(
                state = browse.feed.list,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                if (feedItems.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            LinDoEmptyState(message = LinDoMessagesCopy.EMPTY_FOLLOW_FEED.text)
                        }
                    }
                } else {
                    itemsIndexed(feedItems, key = { idx, it -> "${it.id}_$idx" }) { _, item ->
                        ProfileActivityRow(item) {
                            onSelectActivity(item.topicId, item.title, item.postNumber)
                        }
                    }
                    item {
                        LinearPulseLoadingFooter(
                            isLoadingMore = isLoadingMoreFeed,
                            hasMore = hasMoreFeed,
                            loadedCount = feedItems.size,
                            isError = loadMoreFeedError,
                            onLoadMore = { loadMoreFeed() }
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                if (users.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            LinDoEmptyState(
                                message = if (activeTab == FollowNetworkTab.FOLLOWING) {
                                    LinDoMessagesCopy.EMPTY_FOLLOWING.text
                                } else {
                                    LinDoMessagesCopy.EMPTY_FOLLOWERS.text
                                }
                            )
                        }
                    }
                } else {
                    itemsIndexed(users, key = { _, u -> u.username }) { _, user ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .rowClickable { onInspectUser(user.username) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            GoogleAccountRingAvatar(
                                letter = user.displayName,
                                username = user.username,
                                avatarUrl = user.avatarUrl,
                                animatedAvatar = user.animatedAvatar,
                                avatarSize = 42.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = user.displayName,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.inkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (!user.displayName.equals(user.username, ignoreCase = true)) {
                                        Text(
                                            text = LinDoCommonCopy.AT_USERNAME.format(user.username),
                                            fontSize = 12.sp,
                                            color = palette.inkSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    user.trustLevel?.let { lv ->
                                        Text(
                                            text = "Lv.$lv",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.brandGold
                                        )
                                    }
                                }
                                if (user.title.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(3.dp))
                                    UserTitleTag(title = user.title)
                                }
                            }
                            val isSelfRow = currentUsername.isNotBlank() &&
                                user.username.equals(currentUsername, ignoreCase = true)
                            if (!isSelfRow) {
                                val isToggling = user.username in togglingUsernames
                                TextButton(
                                    enabled = !isToggling,
                                    onClick = {
                                        if (isToggling) return@TextButton
                                        val prevFollow = user.isFollowing
                                        val targetFollow = !prevFollow
                                        followActionError = null
                                        togglingUsernames = togglingUsernames + user.username
                                        users = users.map {
                                            if (it.username == user.username) it.copy(isFollowing = targetFollow) else it
                                        }
                                        scope.launch {
                                            try {
                                                val ok = LinuxDoRepository.toggleFollowUser(user.username, follow = targetFollow)
                                                if (!ok) {
                                                    users = users.map {
                                                        if (it.username == user.username) it.copy(isFollowing = prevFollow) else it
                                                    }
                                                    followActionError = LinuxDoRepository.lastMutationErrorOr(
                                                        if (targetFollow) {
                                                            LinDoMessagesCopy.FOLLOW_FAILED_RETRY.text
                                                        } else {
                                                            LinDoMessagesCopy.UNFOLLOW_FAILED_RETRY.text
                                                        }
                                                    )
                                                }
                                            } finally {
                                                togglingUsernames = togglingUsernames - user.username
                                            }
                                        }
                                    }
                                ) {
                                    Text(
                                        text = if (user.isFollowing) {
                                            LinDoMessagesCopy.FOLLOWING_BTN.text
                                        } else {
                                            LinDoMessagesCopy.FOLLOW_PLUS_BTN.text
                                        },
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isToggling) palette.inkTertiary else if (user.isFollowing) palette.inkSecondary else palette.brandGold
                                    )
                                }
                            }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
                    }
                }
            }
        }
    }
}

/**
 * 官方功能 15：原生账号与偏好设置页面 (`GET /u/{username}.json` + `PUT /u/{username}.json`)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UserAccountPreferencesSheet(
    username: String,
    onDismiss: () -> Unit,
    onOpenEditProfile: (UserAccountPreferencesSnapshot) -> Unit,
    onOpenWeb: (String) -> Unit
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val netRestoreVer = LocalLinDoNetworkRestoreVersion.current
    var lastHandledNetRestoreVer by remember { mutableIntStateOf(netRestoreVer) }
    val siteVerifyVer = LocalSiteVerificationRestoreVersion.current
    var lastHandledSiteVerifyVer by remember { mutableIntStateOf(siteVerifyVer) }
    var snapshot by remember { mutableStateOf<UserAccountPreferencesSnapshot?>(null) }
    var hidePresence by remember { mutableStateOf(false) }
    var allowPm by remember { mutableStateOf(true) }
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var toggleError by remember { mutableStateOf<String?>(null) }
    var reloadToken by remember { mutableIntStateOf(0) }
    var manualRecoveryRequested by remember { mutableStateOf(false) }
    var isSavingToggle by remember { mutableStateOf(false) }

    LaunchedEffect(username, reloadToken) {
        val shouldPrepareRecovery = manualRecoveryRequested
        manualRecoveryRequested = false
        isLoading = true
        loadError = null
        try {
            if (shouldPrepareRecovery) {
                LinuxDoRepository.prepareForManualRecovery()
            }
            val loaded = LinuxDoRepository.fetchUserAccountPreferences(username, includeBadgeTitles = false)
                ?: throw ApiReadException(ApiFailureKind.Connection)
            snapshot = loaded
            hidePresence = loaded.hideProfileAndPresence
            allowPm = loaded.allowPrivateMessages
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            loadError = error.message ?: LinDoMessagesCopy.PREFERENCES_LOAD_FAILED.text
        } finally {
            isLoading = false
        }
    }

    LaunchedEffect(netRestoreVer, siteVerifyVer) {
        val activeVerify = siteVerifyVer > 0 && siteVerifyVer != lastHandledSiteVerifyVer
        val passiveRestore = netRestoreVer > 0 && netRestoreVer != lastHandledNetRestoreVer
        if (activeVerify || passiveRestore) {
            lastHandledSiteVerifyVer = siteVerifyVer
            lastHandledNetRestoreVer = netRestoreVer
            if (activeVerify && toggleError.isVerificationRecoverableError()) {
                toggleError = null
            }
            if (snapshot == null && !isLoading && loadError != null && !isRateLimitErrorMessage(loadError) &&
                (activeVerify || isTransientRecoverableLoadError(loadError))) {
                reloadToken++
            }
        }
    }

    fun persistPrivacyPrefs(newHidePresence: Boolean, newAllowPm: Boolean) {
        val snap = snapshot ?: return
        val prevHide = hidePresence
        val prevAllow = allowPm
        hidePresence = newHidePresence
        allowPm = newAllowPm
        toggleError = null
        isSavingToggle = true
        scope.launch {
            val res = LinuxDoRepository.updateUserProfileInfoResult(
                username = snap.username,
                hidePresence = newHidePresence.takeIf { it != prevHide },
                allowPrivateMessages = newAllowPm.takeIf { it != prevAllow }
            )
            isSavingToggle = false
            if (res.isSuccess) {
                snapshot = snap.copy(hideProfileAndPresence = newHidePresence, allowPrivateMessages = newAllowPm)
            } else {
                hidePresence = prevHide
                allowPm = prevAllow
                toggleError = res.exceptionOrNull()?.message ?: LinDoMessagesCopy.PREFERENCES_SAVE_FAILED_REVERTED.text
            }
        }
    }

    LinDoFullScreenPage(
        onBack = onDismiss,
        containerColor = palette.cardSurface
    ) {
        LinDoPageTopBar(
            title = LinDoMessagesCopy.ROW_ACCOUNT_PREFERENCES.text,
            onBack = onDismiss
        )
        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
        toggleError?.let { msg ->
            LinDoFeedbackRow(message = msg, state = LinDoMascotState.NetworkError, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }

        if (isLoading && snapshot == null) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                LinDoLoadingIndicator(label = LinDoMessagesCopy.LOADING_ACCOUNT_INFO.text)
            }
        } else if (loadError != null && snapshot == null) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                LinDoStatePanel(
                    state = LinDoMascotState.NetworkError,
                    detail = loadError!!,
                    onRetry = {
                        manualRecoveryRequested = true
                        reloadToken++
                    }
                )
            }
        } else {
            snapshot?.let { loaded ->
                AccountPreferencesContent(loaded, hidePresence, allowPm, isSavingToggle,
                    ::persistPrivacyPrefs, { onOpenEditProfile(loaded) }, onOpenWeb) { key, value ->
                    if (!isSavingToggle) {
                        isSavingToggle = true
                        toggleError = null
                        scope.launch {
                            try {
                                val result = LinuxDoRepository.updateUserProfileInfoResult(
                                    username = loaded.username, options = mapOf(key to value)
                                )
                                if (result.isSuccess) snapshot = loaded.copy(options = loaded.options + (key to value))
                                else toggleError = result.exceptionOrNull()?.message ?: platformCopy("保存失败", "Lưu thất bại")
                            } finally { isSavingToggle = false }
                        }
                    }
                }
            }
        }
    }
}

/** Debug host uses production sheets and renderer without logging out the current account. */
@Composable
fun LinDoReadRegressionPreview(scene: String, cooked: String = "", onClose: () -> Unit, onOpenLink: (String) -> Unit) {
    when (DebugPreviewScene.fromKey(scene)) {
        DebugPreviewScene.SEARCH -> GlobalSearchModalSheet("linux", onClose, { _, _, _ -> })
        DebugPreviewScene.BOOKMARKS -> UserBookmarksSheet(
            remember { MobilePage() }, UserApiKeyAuthManager.currentUser?.username.orEmpty(), onClose, { _, _, _ -> }
        )
        DebugPreviewScene.NOTIFICATIONS -> UserNotificationsSheet(
            remember { NotificationList(LinuxDoRepository.getCachedRecentNotificationsPage()) },
            onDismiss = onClose, onSelectNotification = { _, _, _, _ -> }
        )
        DebugPreviewScene.DRAFTS -> UserCloudDraftsSheet(rememberLazyListState(), onClose, { _ -> })
        DebugPreviewScene.HISTORY -> UserReadHistorySheet(remember { HistoryList() }, onClose, {})
        DebugPreviewScene.ACTIVITY -> UserActivitiesSheet(
            UserApiKeyAuthManager.currentUser?.username.orEmpty(), onClose, { _, _, _ -> },
            remember { ActivityList(UserActionFilterTab.ALL) }
        )
        DebugPreviewScene.MESSAGES -> UserPrivateMessagesSheet(
            username = UserApiKeyAuthManager.currentUser?.username.orEmpty(),
            initialRecipient = null,
            onDismiss = onClose,
            onSelectMessageTopic = { _, _ -> }
        )
        else -> {
            val nodes by androidx.compose.runtime.produceState<List<PostBlockNode>>(emptyList(), cooked) {
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { DiscourseAstParser.parseCookedHtml(cooked) }
            }
            Column(Modifier.fillMaxSize().background(LightPalette.canvas).windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState()).padding(16.dp)) {
                Text(LinDoReaderCopy.RICH_REGRESSION_TITLE.text, fontWeight = FontWeight.Bold)
                PostRichContent(nodes, LightPalette, onOpenLink, "https://linux.do/")
            }
        }
    }
}

internal fun appearanceLabel(value: String): String = when (value) {
    "light" -> platformCopy("浅色", "Sáng")
    "dark" -> platformCopy("深色", "Tối")
    else -> platformCopy("跟随系统", "Theo hệ thống")
}

@Composable
internal fun AppearanceChoices(selected: String, onSelect: (String) -> Unit) {
    SettingsChoices(listOf("system", "light", "dark"), selected,
        label = { appearanceLabel(it) },
        optionVisual = { value, tint -> SettingsAppearanceVisual(value, tint) }, onSelect = onSelect)
}

