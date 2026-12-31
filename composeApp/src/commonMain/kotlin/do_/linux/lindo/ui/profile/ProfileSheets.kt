// @contract
// Owned state:    UI-scoped Compose remember/state (notifications/activities/bookmarks/PM/user-card/history/drafts/edit-profile/follow/preferences sheets)
// Inputs/Events:  same package do_.linux.lindo.ui
// Forbidden:      adding business/network policy logic inside UI composables; keep <60KB bytecode per @Composable
// Log tag:        [ui.profile_sheets]
// Targeted test:  scripts/fast-verify.sh --compose-only

package do_.linux.lindo.ui.profile
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.*
import do_.linux.lindo.ui.components.*
import do_.linux.lindo.ui.home.*
import do_.linux.lindo.ui.navigation.*
import do_.linux.lindo.ui.overlays.*
import do_.linux.lindo.ui.theme.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.copy.*
import do_.linux.lindo.core.model.GrantedBadge
import do_.linux.lindo.core.model.UserActivityItem
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.session.UserApiKeyAuthManager
import do_.linux.lindo.core.compose.*
import do_.linux.lindo.core.diagnostics.LinDoDiagnosticLogger
import do_.linux.lindo.core.site.AuthorFeedbackSpec
import do_.linux.lindo.core.site.PinnedTopicsStore
import do_.linux.lindo.ui.components.LinDoIcons
import do_.linux.lindo.ui.components.LocalIsWebModalActive
import do_.linux.lindo.ui.components.LocalLinDoNetworkRestoreVersion
import do_.linux.lindo.ui.components.LocalSiteVerificationRestoreVersion
import lindo.composeapp.generated.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * 官方功能 4：通知消息中心抽屉 (`/notifications.json` + 一键已读)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UserNotificationsSheet(
    browse: NotificationList,
    globalUnreadCount: Int = 0,
    onDismiss: () -> Unit,
    onSelectNotification: (Int, String, Int?, Boolean) -> Unit,
    onInspectUser: (String) -> Unit = {},
    onInspectBadge: (GrantedBadge) -> Unit = {},
    onOpenPrivateMessages: () -> Unit = {},
    onOpenWebUrl: (String) -> Unit = {},
    onUnreadCountSynced: (Int) -> Unit = {}
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val netRestoreVer = LocalLinDoNetworkRestoreVersion.current
    var lastHandledNetRestoreVer by remember { mutableIntStateOf(netRestoreVer) }
    val siteVerifyVer = LocalSiteVerificationRestoreVersion.current
    var lastHandledSiteVerifyVer by remember { mutableIntStateOf(siteVerifyVer) }
    var showMarkAllConfirm by remember { mutableStateOf(false) }
    var markingAll by remember { mutableStateOf(false) }
    var markAllError by remember { mutableStateOf<String?>(null) }
    var notifications by browse.items
    var nextNotifPageUrl by browse.next
    var hasMore by browse.more
    var isLoadingMore by remember { mutableStateOf(false) }
    var loadMoreError by remember { mutableStateOf(false) }
    var loadMoreJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadToken by remember { mutableIntStateOf(0) }
    var manualRecoveryRequested by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(!browse.loaded) }
    var filterTab by browse.tab
    var filterAutoFetches by remember(filterTab, reloadToken) { mutableIntStateOf(0) }

    val notifStateVer = LinuxDoRepository.notificationsStateVersion
    LaunchedEffect(notifStateVer) {
        val cached = LinuxDoRepository.getCachedRecentNotifications()
        if (cached.isNotEmpty() || notifications.isNotEmpty()) {
            notifications = mergeLiveCachedNotifications(notifications, cached)
        }
    }

    fun loadMore() {
        val cursorUrl = nextNotifPageUrl
        if (isLoading || isLoadingMore || !hasMore || cursorUrl.isNullOrBlank()) return
        val retryingAfterError = loadMoreError
        isLoadingMore = true
        loadMoreError = false
        loadMoreJob = scope.launch {
            try {
                if (retryingAfterError) {
                    LinuxDoRepository.prepareForManualRecovery(explicitRetry = false)
                }
                val nextPage = LinuxDoRepository.fetchUserNotificationsPage(nextPageUrl = cursorUrl)
                val merged = (notifications + nextPage.items).distinctBy { it.id }
                val added = merged.size - notifications.size
                notifications = merged
                val resolvedNext = nextPage.nextPageUrl?.takeUnless { it == cursorUrl }
                nextNotifPageUrl = resolvedNext
                hasMore = !resolvedNext.isNullOrBlank() && added > 0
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
        val missingUnread = globalUnreadCount > 0 && notifications.count { !it.read && !it.isPrivateMessage } < globalUnreadCount
        if (browse.loaded && reloadToken == 0 && !missingUnread) return@LaunchedEffect
        loadMoreJob?.cancel()
        isLoadingMore = false
        loadMoreError = false
        val shouldPrepareRecovery = manualRecoveryRequested
        manualRecoveryRequested = false
        isLoading = true
        loadError = null
        try {
            if (shouldPrepareRecovery) {
                LinuxDoRepository.prepareForManualRecovery()
            }
            val page = LinuxDoRepository.fetchUserNotificationsPage()
            notifications = page.items
            nextNotifPageUrl = page.nextPageUrl
            hasMore = page.hasMore
            browse.loaded = true
            onUnreadCountSynced(UserApiKeyAuthManager.cachedUnreadNotificationCount)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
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
            if (activeVerify && markAllError.isVerificationRecoverableError()) {
                markAllError = null
            }
            if (!isLoading && loadError != null && (activeVerify || isTransientRecoverableLoadError(loadError))) {
                manualRecoveryRequested = false
                reloadToken++
            } else if (loadMoreError && !isLoading && !isLoadingMore) {
                loadMore()
            }
        }
    }

    val filtered = remember(notifications, filterTab) {
        when (filterTab) {
            NotificationSheetFilterTab.ALL -> notifications
            NotificationSheetFilterTab.UNREAD -> notifications.filter { !it.read }
            NotificationSheetFilterTab.REPLY_AND_MENTION -> notifications.filter {
                DiscourseNotificationKind.fromCode(it.notificationType).matchesReplyOrMentionSheetTab
            }
            NotificationSheetFilterTab.REACTION -> notifications.filter {
                DiscourseNotificationKind.fromCode(it.notificationType).category == NotificationCategoryFilter.REACTION
            }
        }
    }

    LaunchedEffect(filterTab, filtered.isEmpty(), hasMore, isLoading, isLoadingMore, loadMoreError) {
        if (filterTab != NotificationSheetFilterTab.ALL && filtered.isEmpty() && hasMore &&
            !isLoading && !isLoadingMore && !loadMoreError &&
            filterAutoFetches < 2
        ) {
            filterAutoFetches++
            loadMore()
        }
    }

    LinDoFullScreenPage(
        onBack = onDismiss,
        containerColor = palette.cardSurface
    ) {
        LinDoPageTopBar(
            title = LinDoMessagesCopy.NOTIFICATIONS_TITLE.text,
            onBack = onDismiss,
            trailingContent = {
                LinDoNotificationActions(
                    canMarkAll = (notifications.any { !it.read } || globalUnreadCount > 0) && !markingAll,
                    enabled = !isLoading && !markingAll,
                    onMarkAll = { showMarkAllConfirm = true },
                    onRefresh = {
                        manualRecoveryRequested = true
                        reloadToken++
                    }
                )
            }
        )
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                LinDoSectionTabs(
                    labels = NotificationSheetFilterTab.entries.map { it.labelCopy.text },
                    selectedIndex = filterTab.ordinal,
                    fontSize = 14.sp
                ) { idx ->
                    NotificationSheetFilterTab.entries.getOrNull(idx)?.takeIf { it != filterTab }?.let {
                        filterTab = it
                        browse.list.requestScrollToItem(0)
                    }
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)

            if (isLoading && notifications.isEmpty()) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    LinDoLoadingIndicator(label = LinDoCommonCopy.LOADING.text)
                }
            } else {
                if (loadError != null) {
                    LinDoLoadFailure(loadError!!, onRetry = {
                        manualRecoveryRequested = true
                        reloadToken++
                    })
                }

                LazyColumn(
                    state = browse.list,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    if (filtered.isEmpty() && loadError == null) {
                        if (filterTab != NotificationSheetFilterTab.ALL && hasMore) {
                            item(key = "notif_filter_more") {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    if (isLoadingMore || (filterAutoFetches < 2 && !loadMoreError)) {
                                        LinDoLoadingIndicator(label = LinDoMessagesCopy.FILTERING_EARLIER_NOTIFICATIONS.text)
                                    } else {
                                        LinDoEmptyState(
                                            message = if (filterTab == NotificationSheetFilterTab.UNREAD) {
                                                LinDoMessagesCopy.NO_UNREAD_IN_LOADED_NOTIFICATIONS.text
                                            } else {
                                                LinDoMessagesCopy.NO_MATCHING_LOADED_NOTIFICATIONS.text
                                            }
                                        )
                                        Spacer(modifier = Modifier.height(10.dp))
                                        TextButton(onClick = ::loadMore) {
                                            Text(
                                                text = if (loadMoreError) {
                                                    LinDoCommonCopy.LOAD_FAILED_TAP_RETRY.text
                                                } else {
                                                    LinDoMessagesCopy.LOAD_EARLIER_NOTIFICATIONS.text
                                                },
                                                color = palette.activeChipText,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            item {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    LinDoEmptyState(
                                        message = if (filterTab == NotificationSheetFilterTab.UNREAD) {
                                            LinDoMessagesCopy.EMPTY_UNREAD_NOTIFICATIONS.text
                                        } else {
                                            LinDoMessagesCopy.EMPTY_NOTIFICATIONS.text
                                        }
                                    )
                                }
                            }
                        }
                    } else {
                        items(filtered, key = { it.id }, contentType = { "notification" }) { item ->
                            val actor = item.actorUsername
                            val kind = DiscourseNotificationKind.fromCode(item.notificationType)
                            LinDoNotificationRow(
                                item = item,
                                onInspectUser = onInspectUser,
                                onClick = {
                                    if (!item.read) {
                                        val updated = notifications.map {
                                            if (it.id == item.id) it.copy(read = true) else it
                                        }
                                        notifications = updated
                                        LinuxDoRepository.acknowledgeNotificationRead(item.id)
                                        onUnreadCountSynced(
                                            UserApiKeyAuthManager.cachedUnreadNotificationCount.coerceAtLeast(0)
                                        )
                                    }
                                    when {
                                        item.topicId > 0 -> {
                                            val focusFooter = kind.focusesPostFooterOnJump && item.badgeId <= 0
                                            onSelectNotification(
                                                item.topicId,
                                                item.title,
                                                item.postNumber?.takeIf { it > 0 } ?: if (focusFooter) 1 else null,
                                                focusFooter
                                            )
                                        }
                                        item.badgeId > 0 -> onInspectBadge(
                                            GrantedBadge(
                                                id = item.badgeId,
                                                name = item.badgeName.ifBlank { item.title },
                                                description = LinDoMessagesCopy.GRANTED_BADGE_FALLBACK_DESC.text
                                            )
                                        )
                                        kind.isChat -> {
                                            val url = if (item.chatChannelId > 0) {
                                                "https://linux.do/chat/c/-/${item.chatChannelId}"
                                            } else {
                                                "https://linux.do/chat"
                                            }
                                            onOpenWebUrl(url)
                                        }
                                        kind.routesToPrivateMessages(item.topicId) -> {
                                            onOpenPrivateMessages()
                                        }
                                        actor != null -> onInspectUser(actor)
                                    }
                                }
                            )
                        }
                        item(key = "notif_sheet_footer") {
                            if (filterTab != NotificationSheetFilterTab.ALL && hasMore && filtered.size < 10) {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isLoadingMore) {
                                        LinDoLoadingIndicator(label = LinDoCommonCopy.LOADING.text)
                                    } else {
                                        TextButton(onClick = ::loadMore) {
                                            Text(
                                                text = if (loadMoreError) {
                                                    LinDoCommonCopy.LOAD_FAILED_TAP_RETRY.text
                                                } else {
                                                    LinDoMessagesCopy.LOAD_EARLIER_NOTIFICATIONS.text
                                                },
                                                color = palette.activeChipText,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            } else {
                                LinearPulseLoadingFooter(
                                    isLoadingMore = isLoadingMore,
                                    hasMore = hasMore,
                                    loadedCount = notifications.size,
                                    isError = loadMoreError,
                                    onLoadMore = ::loadMore
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    if (showMarkAllConfirm) LinDoConfirmDialog(
        title = LinDoMessagesCopy.CONFIRM_MARK_ALL_READ_TITLE.text,
        confirmLabel = LinDoMessagesCopy.MARK_AS_READ_ACTION.text,
        busy = markingAll,
        error = markAllError,
        onDismiss = { showMarkAllConfirm = false; markAllError = null },
        onConfirm = {
            if (!markingAll) {
                markingAll = true
                markAllError = null
                scope.launch {
                    try {
                        val ok = LinuxDoRepository.markNotificationsRead()
                        if (ok) {
                            showMarkAllConfirm = false
                            notifications = notifications.map { it.copy(read = true) }
                            onUnreadCountSynced(UserApiKeyAuthManager.cachedUnreadNotificationCount)
                        } else {
                            markAllError = LinuxDoRepository.lastMutationErrorOr(LinDoMessagesCopy.MARK_READ_FAILED.text)
                        }
                    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                    catch (error: Exception) { markAllError = error.message ?: LinDoMessagesCopy.MARK_READ_FAILED.text }
                    finally { markingAll = false }
                }
            }
        }
    )

}

/**
 * 官方功能 5：我的动态抽屉 (`/user_actions.json`：支持全部 / 主帖 / 回复 / 点赞筛选，与全站列表及用户名片动态流视觉完全统一)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UserActivitiesSheet(
    username: String,
    onDismiss: () -> Unit,
    onSelectActivity: (Int, String, Int?) -> Unit,
    browse: ActivityList
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val netRestoreVer = LocalLinDoNetworkRestoreVersion.current
    var lastHandledNetRestoreVer by remember { mutableIntStateOf(netRestoreVer) }
    val siteVerifyVer = LocalSiteVerificationRestoreVersion.current
    var lastHandledSiteVerifyVer by remember { mutableIntStateOf(siteVerifyVer) }
    var selectedFilter by browse.filter
    val filterCode = selectedFilter.apiFilter
    var items by browse.actions.items
    var pendingItems by browse.pending
    var expandedPendingId by browse.expanded
    var actOffset by browse.actions.page
    var hasMore by browse.actions.hasMore
    var isLoadingMore by remember { mutableStateOf(false) }
    var loadMoreError by remember { mutableStateOf(false) }
    var loadMoreJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadToken by remember { mutableIntStateOf(0) }
    var manualRecoveryRequested by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(!browse.actions.loaded) }

    fun loadMoreActivities() {
        if (selectedFilter == UserActionFilterTab.PENDING || isLoading || isLoadingMore || !hasMore) return
        val retryingAfterError = loadMoreError
        isLoadingMore = true
        loadMoreError = false
        loadMoreJob = scope.launch {
            try {
                if (retryingAfterError) {
                    LinuxDoRepository.prepareForManualRecovery(explicitRetry = false)
                }
                val nextBatch = LinuxDoRepository.fetchUserActivities(username, filterCode, offset = actOffset)
                items = items + nextBatch
                actOffset += nextBatch.size
                hasMore = nextBatch.size >= 20
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                loadMoreError = true
            } finally {
                isLoadingMore = false
            }
        }
    }

    LaunchedEffect(browse, username, selectedFilter, reloadToken) {
        if (browse.actions.loaded && reloadToken == 0) return@LaunchedEffect
        loadMoreJob?.cancel()
        isLoadingMore = false
        loadMoreError = false
        val shouldPrepareRecovery = manualRecoveryRequested
        manualRecoveryRequested = false
        isLoading = true
        loadError = null
        try {
            if (shouldPrepareRecovery) {
                LinuxDoRepository.prepareForManualRecovery()
            }
            if (selectedFilter == UserActionFilterTab.PENDING) {
                val loadedPending = LinuxDoRepository.fetchPendingPosts(username)
                pendingItems = loadedPending
                hasMore = false
            } else {
                val loaded = LinuxDoRepository.fetchUserActivities(username, filterCode, offset = 0)
                items = loaded
                actOffset = loaded.size
                hasMore = loaded.size >= 20
            }
            browse.actions.loaded = true
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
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
                loadMoreActivities()
            }
        }
    }

    LinDoFullScreenPage(
        onBack = onDismiss,
        containerColor = palette.cardSurface
    ) {
        LinDoPageTopBar(
            title = LinDoMessagesCopy.ACTIVITIES_SHEET_TITLE.text,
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
                labels = UserActionFilterTab.entries.map { tab ->
                    if (tab == UserActionFilterTab.PENDING && pendingItems.isNotEmpty()) {
                        "${tab.labelCopy.text} (${pendingItems.size})"
                    } else {
                        tab.labelCopy.text
                    }
                },
                selectedIndex = selectedFilter.ordinal,
                fontSize = 14.sp
            ) { idx ->
                UserActionFilterTab.entries.getOrNull(idx)?.takeIf { it != selectedFilter }?.let {
                    browse.actions.loaded = false
                    browse.actions.list.requestScrollToItem(0)
                    selectedFilter = it
                }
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
                state = browse.actions.list,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                if (loadError != null) {
                    item(key = "error") {
                        LinDoLoadFailure(loadError!!, onRetry = {
                            manualRecoveryRequested = true
                            reloadToken++
                        })
                    }
                }
                if (selectedFilter == UserActionFilterTab.PENDING) {
                    if (pendingItems.isEmpty() && loadError == null) {
                        item(key = "pending_empty") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                LinDoEmptyState(message = LinDoMessagesCopy.EMPTY_PENDING_POSTS.text)
                            }
                        }
                    } else {
                        itemsIndexed(pendingItems, key = { idx, item -> "pending_${item.id}_$idx" }, contentType = { _, _ -> "pending" }) { _, item ->
                            PendingPostActivityRow(
                                item = item,
                                expanded = expandedPendingId == item.id,
                                onClick = {
                                    val tid = item.topicId
                                    if (tid != null && tid > 0) {
                                        onSelectActivity(
                                            tid,
                                            item.title.ifBlank { LinDoMessagesCopy.PENDING_REPLY_TITLE.format(tid) },
                                            1
                                        )
                                    } else {
                                        expandedPendingId = if (expandedPendingId == item.id) null else item.id
                                    }
                                }
                            )
                        }
                    }
                } else if (items.isEmpty() && loadError == null) {
                    item(key = "empty") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            LinDoEmptyState(message = LinDoMessagesCopy.EMPTY_ACTIVITIES.text)
                        }
                    }
                } else {
                    itemsIndexed(items, key = { idx, item -> "${item.id}_${item.actionType}_$idx" }, contentType = { _, _ -> "activity" }) { _, item ->
                        ProfileActivityRow(item) {
                            onSelectActivity(item.topicId, item.title, item.postNumber)
                        }
                    }
                    item(key = "activities_footer") {
                        LinearPulseLoadingFooter(
                            isLoadingMore = isLoadingMore,
                            hasMore = hasMore,
                            loadedCount = items.size,
                            isError = loadMoreError,
                            onLoadMore = ::loadMoreActivities
                        )
                    }
                }
            }
        }
    }
}

/**
 * 官方功能 6：我的书签收藏独立页面 (`/u/{username}/bookmarks.json`，统一无框分割线列表风格)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UserBookmarksSheet(
    browse: MobilePage<UserActivityItem>,
    username: String,
    onDismiss: () -> Unit,
    onSelectBookmark: (Int, String, Int?) -> Unit
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val netRestoreVer = LocalLinDoNetworkRestoreVersion.current
    var lastHandledNetRestoreVer by remember { mutableIntStateOf(netRestoreVer) }
    val siteVerifyVer = LocalSiteVerificationRestoreVersion.current
    var lastHandledSiteVerifyVer by remember { mutableIntStateOf(siteVerifyVer) }
    var items by browse.items
    var bookmarkPage by browse.page
    var hasMore by browse.hasMore
    var isLoadingMore by remember { mutableStateOf(false) }
    var loadMoreError by remember { mutableStateOf(false) }
    var loadMoreJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var deleteError by remember { mutableStateOf<String?>(null) }
    var deletingIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var reloadToken by remember { mutableIntStateOf(0) }
    var manualRecoveryRequested by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(!browse.loaded) }
    var editingBookmarkItem by remember { mutableStateOf<UserActivityItem?>(null) }

    fun loadMoreBookmarks() {
        if (isLoading || isLoadingMore || !hasMore) return
        val retryingAfterError = loadMoreError
        isLoadingMore = true
        loadMoreError = false
        loadMoreJob = scope.launch {
            try {
                if (retryingAfterError) {
                    LinuxDoRepository.prepareForManualRecovery(explicitRetry = false)
                }
                val nextPage = bookmarkPage + 1
                val nextBatch = LinuxDoRepository.fetchUserBookmarks(username, page = nextPage)
                BookmarkTagHistoryStore.ingestBookmarkNames(username, nextBatch.map { it.bookmarkName })
                val merged = (items + nextBatch).distinctBy { it.id }
                val added = merged.size - items.size
                items = merged
                bookmarkPage = nextPage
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

    LaunchedEffect(browse, username, reloadToken) {
        if (browse.loaded && reloadToken == 0) return@LaunchedEffect
        loadMoreJob?.cancel()
        isLoadingMore = false
        loadMoreError = false
        deleteError = null
        val shouldPrepareRecovery = manualRecoveryRequested
        manualRecoveryRequested = false
        isLoading = true
        loadError = null
        try {
            if (shouldPrepareRecovery) {
                LinuxDoRepository.prepareForManualRecovery()
            }
            val loaded = LinuxDoRepository.fetchUserBookmarks(username, page = 0)
            BookmarkTagHistoryStore.ingestBookmarkNames(username, loaded.map { it.bookmarkName })
            items = loaded
            bookmarkPage = 0
            hasMore = loaded.size >= 20
            browse.loaded = true
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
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
            if (activeVerify && deleteError.isSiteVerificationError()) {
                deleteError = null
            }
            if (!isLoading && loadError != null && (activeVerify || isTransientRecoverableLoadError(loadError))) {
                manualRecoveryRequested = false
                reloadToken++
            } else if (loadMoreError && !isLoading && !isLoadingMore) {
                loadMoreBookmarks()
            }
        }
    }

    LinDoFullScreenPage(
        onBack = onDismiss,
        containerColor = palette.cardSurface
    ) {
        LinDoPageTopBar(
            title = LinDoMessagesCopy.BOOKMARKS_SHEET_TITLE.text,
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
        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)

        deleteError?.let { msg ->
            LinDoFeedbackRow(
                message = msg,
                state = LinDoMascotState.NetworkError,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        if (isLoading) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                LinDoLoadingIndicator(label = LinDoCommonCopy.LOADING.text)
            }
        } else {
            LazyColumn(
                state = browse.list,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                if (loadError != null) {
                    item(key = "error") {
                        LinDoLoadFailure(loadError!!, onRetry = {
                            manualRecoveryRequested = true
                            reloadToken++
                        })
                    }
                }
                if (items.isEmpty() && loadError == null) {
                    item(key = "empty") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            LinDoEmptyState(message = LinDoMessagesCopy.EMPTY_BOOKMARKS.text, showMascot = true)
                        }
                    }
                } else {
                    itemsIndexed(items, key = { idx, item -> "${item.id}_$idx" }, contentType = { _, _ -> "activity" }) { _, item ->
                        val isDeleting = item.id in deletingIds
                        ProfileActivityRow(
                            activity = item,
                            headerAction = if (item.id > 0) {
                                {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        IconButton(
                                            enabled = !isDeleting,
                                            onClick = { editingBookmarkItem = item },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = LinDoIcons.Edit,
                                                contentDescription = platformCopy("编辑书签", "Sửa dấu trang"),
                                                modifier = Modifier.size(14.dp),
                                                tint = palette.inkTertiary
                                            )
                                        }
                                        IconButton(
                                            enabled = !isDeleting,
                                            onClick = {
                                                if (item.id !in deletingIds) {
                                                    deleteError = null
                                                    deletingIds = deletingIds + item.id
                                                    scope.launch {
                                                        try {
                                                            val ok = LinuxDoRepository.deleteBookmark(item.id)
                                                            if (ok) {
                                                                items = items.filterNot { it.id == item.id }
                                                            } else {
                                                                deleteError = LinuxDoRepository.lastMutationErrorOr(LinDoMessagesCopy.REMOVE_BOOKMARK_FAILED.text)
                                                            }
                                                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                                            throw cancelled
                                                        } catch (error: Exception) {
                                                            deleteError = error.message ?: LinDoMessagesCopy.REMOVE_BOOKMARK_FAILED.text
                                                        } finally {
                                                            deletingIds = deletingIds - item.id
                                                        }
                                                    }
                                                }
                                            },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = LinDoIcons.Trash,
                                                contentDescription = LinDoMessagesCopy.UNBOOKMARK_DESC.text,
                                                modifier = Modifier.size(14.5.dp),
                                                tint = if (isDeleting) palette.inkTertiary.copy(alpha = 0.5f) else palette.inkTertiary
                                            )
                                        }
                                    }
                                }
                            } else null
                        ) {
                            onSelectBookmark(item.topicId, item.title, item.postNumber)
                        }
                    }
                    if (loadError == null) item(key = "bookmarks_footer") {
                        LinearPulseLoadingFooter(
                            isLoadingMore = isLoadingMore,
                            hasMore = hasMore,
                            loadedCount = items.size,
                            isError = loadMoreError,
                            onLoadMore = ::loadMoreBookmarks
                        )
                    }
                }
            }
        }
        editingBookmarkItem?.let { bmItem ->
            BookmarkEditorDialog(
                target = BookmarkEditorTarget.fromActivityItem(bmItem),
                accountUsername = username,
                knownBookmarkNames = items.map { it.bookmarkName },
                onDismiss = { editingBookmarkItem = null },
                onSaved = { savedId, savedName, savedReminder ->
                    if (savedId == null || savedId <= 0) {
                        items = items.filterNot { it.id == bmItem.id }
                    } else {
                        items = items.map { cur ->
                            if (cur.id == bmItem.id) {
                                cur.copy(
                                    id = savedId,
                                    bookmarkName = savedName,
                                    bookmarkReminderAt = savedReminder
                                )
                            } else cur
                        }
                    }
                }
            )
        }
    }
}

internal fun buildLinDoUiStateSnapshot(): String {
    val custom = CommunityCustomization.preferences
    val splitPct = (UserApiKeyAuthManager.uiSplitFraction * 100f).toInt()
    return "style=${UserApiKeyAuthManager.uiThemeStyle}, dark=${UserApiKeyAuthManager.uiDarkTheme}, " +
        "anim=${UserApiKeyAuthManager.uiEnableAnimations}, compact=${UserApiKeyAuthManager.uiCompactFeed}, " +
        "hideMascot=${custom.hideMascot}, floatRefresh=${custom.floatingRefreshButton}, " +
        "wideSplit=${UserApiKeyAuthManager.uiWideSplitEnabled}(${splitPct}%), " +
        "pinned=${PinnedTopicsStore.entries.size}"
}

internal const val LINDO_FEEDBACK_TOPIC_ID = 3328943
internal const val LINDO_GITHUB_ISSUES_URL = "https://github.com/lucaslus/LinDo/issues"

/**
 * 升级版「问题与建议反馈」三入口弹窗：
 * 1. 应用内直达 Lindo 社区主贴与更新日志（topic 3328943）
 * 2. 站内原生私信作者 @jedilus
 * 3. 前往 GitHub Issues 提交 Bug / 建议
 */
@Composable
internal fun FeedbackGuideDialog(
    onDismiss: () -> Unit,
    onOpenFeedbackTopic: () -> Unit,
    onMessageAuthor: () -> Unit,
    onOpenGitHubIssues: () -> Unit
) {
    if (do_.linux.lindo.ui.components.LocalIsWebModalActive.current) return
    LaunchedEffect(Unit) {
        LinDoDiagnosticLogger.recordBreadcrumb("UI", "dialog=Feedback")
    }
    SettingsPanel(
        title = platformCopy("问题与建议反馈", "Phản hồi lỗi và góp ý"),
        onDismiss = onDismiss,
        showCloseIcon = true
    ) {
        Column(Modifier.fillMaxWidth()) {
            FeedbackGuideOptionRow(
                icon = LinDoIcons.BookOpen,
                title = platformCopy("社区主贴与更新日志", "Chủ đề cộng đồng và nhật ký cập nhật"),
                subtitle = platformCopy("应用内打开官方主贴，查看版本说明与留言交流", "Mở chủ đề chính thức trong ứng dụng để xem ghi chú phiên bản và bình luận"),
                testTag = "feedback_row_community_topic",
                showDivider = true,
                onClick = {
                    onDismiss()
                    onOpenFeedbackTopic()
                }
            )
            FeedbackGuideOptionRow(
                icon = LinDoIcons.MessageCircle,
                title = platformCopy("私信作者 @${AuthorFeedbackSpec.AUTHOR_USERNAME}", "Nhắn tin riêng cho tác giả @${AuthorFeedbackSpec.AUTHOR_USERNAME}"),
                subtitle = platformCopy("通过站内私信直接沟通问题与建议", "Trao đổi trực tiếp vấn đề và góp ý qua tin nhắn nội bộ"),
                testTag = "feedback_row_pm_author",
                showDivider = true,
                onClick = {
                    onDismiss()
                    onMessageAuthor()
                }
            )
            FeedbackGuideOptionRow(
                icon = LinDoIcons.ExternalLink,
                title = platformCopy("前往 GitHub Issues", "Mở GitHub Issues"),
                subtitle = platformCopy("提交 Bug 复现步骤或功能提案", "Gửi các bước tái hiện lỗi hoặc đề xuất tính năng"),
                testTag = "feedback_row_github_issues",
                showDivider = false,
                onClick = {
                    onDismiss()
                    onOpenGitHubIssues()
                }
            )
        }
    }
}

@Composable
internal fun FeedbackGuideOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    testTag: String,
    showDivider: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalPalette.current
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag)
                .pointerHoverIcon(PointerIcon.Hand)
                .rowClickable(onClick = onClick)
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                modifier = Modifier.size(18.dp),
                tint = palette.inkSecondary
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    fontSize = 14.2.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    lineHeight = 16.5.sp,
                    color = palette.inkTertiary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = LinDoIcons.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = palette.inkTertiary
            )
        }
        if (showDivider) {
            HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
        }
    }
}

