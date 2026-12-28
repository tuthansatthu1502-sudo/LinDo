// @contract
// Owned state:    UI-scoped Compose remember/state (CommunityMessagesScreen, PendingBrowserSessionNotice)
// Inputs/Events:  same package do_.linux.lindo.ui
// Forbidden:      adding business/network policy logic inside UI composables; keep <60KB bytecode per @Composable
// Log tag:        [ui.messages]
// Targeted test:  scripts/fast-verify.sh --compose-only

package do_.linux.lindo.ui.messages
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.*
import do_.linux.lindo.ui.components.*
import do_.linux.lindo.ui.home.*
import do_.linux.lindo.ui.navigation.*
import do_.linux.lindo.ui.overlays.*
import do_.linux.lindo.ui.theme.*
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.copy.*
import do_.linux.lindo.core.model.GrantedBadge
import do_.linux.lindo.core.model.TopicSummary
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.session.UserApiKeyAuthManager
import do_.linux.lindo.core.compose.*
import do_.linux.lindo.ui.components.LinDoIcons
import do_.linux.lindo.ui.components.LocalLinDoNetworkRestoreVersion
import do_.linux.lindo.ui.components.LocalSiteVerificationRestoreVersion
import lindo.composeapp.generated.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun CommunityMessagesScreen(
    isAuthorized: Boolean,
    username: String,
    chatUnread: Boolean = false,
    chatUnreadCount: Int = 0,
    globalUnreadCount: Int = 0,
    pmUnreadCount: Int = 0,
    selectedSubTab: MessagesSubTab? = null,
    onSelectSubTab: ((MessagesSubTab) -> Unit)? = null,
    selectedCategoryFilter: NotificationCategoryFilter? = null,
    onSelectCategoryFilter: ((NotificationCategoryFilter) -> Unit)? = null,
    lists: MessageLists = remember(isAuthorized, username) { MessageLists(username.takeIf { isAuthorized }) },
    community: CommunityPanelState? = null,
    externalRefreshNonce: Int = 0,
    onRefreshStateChanged: ((loading: Boolean, failed: Boolean) -> Unit)? = null,
    onRequestLogin: () -> Unit,
    onSelectTopicId: (Int, String, Int?, Boolean) -> Unit,
    onSelectMessageTopic: (TopicSummary) -> Unit,
    onInspectUser: (String) -> Unit = {},
    onInspectBadge: (GrantedBadge) -> Unit = {},
    onUnreadCountSynced: (Int) -> Unit = {},
    onManagePrivateMessages: (PrivateMailboxStart?) -> Unit,
    onOpenWebUrl: (String) -> Unit,
    onMarkedAllRead: () -> Unit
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
    var internalSubTab by remember { mutableStateOf(MessagesSubTab.NOTIFICATIONS) }
    val subTab = selectedSubTab ?: internalSubTab
    fun updateSubTab(target: MessagesSubTab) {
        internalSubTab = target
        onSelectSubTab?.invoke(target)
    }
    var internalCategoryFilter by remember { mutableStateOf(NotificationCategoryFilter.ALL) }
    val categoryFilter = selectedCategoryFilter ?: internalCategoryFilter
    fun updateCategoryFilter(target: NotificationCategoryFilter) {
        internalCategoryFilter = target
        onSelectCategoryFilter?.invoke(target)
    }
    val notifListState = lists.notifications.list
    val pmListState = lists.inbox.list
    var notifications by lists.notifications.items
    var nextNotifPageUrl by lists.notifications.next
    var hasMoreNotifications by lists.notifications.more
    var isLoadingMoreNotifications by remember { mutableStateOf(false) }
    var loadMoreNotifJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    val notifStateVer = LinuxDoRepository.notificationsStateVersion
    LaunchedEffect(lists, notifStateVer, isAuthorized) {
        if (!isAuthorized) return@LaunchedEffect
        val cached = LinuxDoRepository.getCachedRecentNotifications(
            username.takeIf { it.isNotBlank() } ?: UserApiKeyAuthManager.currentUser?.username
        )
        if (cached.isNotEmpty() || notifications.isNotEmpty()) {
            notifications = mergeLiveCachedNotifications(notifications, cached)
        }
    }

    var privateMessages by lists.inbox.items
    var pmPage by lists.inbox.page
    var hasMorePm by lists.inbox.hasMore
    var isLoadingMorePm by remember { mutableStateOf(false) }
    var loadMorePmJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var loadMoreNotifError by remember { mutableStateOf(false) }
    var loadMorePmError by remember { mutableStateOf(false) }

    var loadError by remember { mutableStateOf<String?>(null) }
    val pmBox = lists.pmBox
    fun updatePmBox(target: PrivateMessagesViewMode) {
        if (lists.pmBox != target) {
            lists.pmBox = target
            lists.loadedPmBox = null
            privateMessages = emptyList()
            pmPage = 0
            hasMorePm = false
            loadError = null
        }
    }

    var reloadToken by remember(lists, subTab, pmBox) { mutableIntStateOf(0) }
    var lastHandledExternalRefresh by remember { mutableIntStateOf(externalRefreshNonce) }
    var manualRecoveryRequested by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var hasPendingNewNotifications by remember(lists) { mutableStateOf(false) }
    val triggerRefreshCurrentSubTab: () -> Unit = {
        hasPendingNewNotifications = false
        manualRecoveryRequested = true
        reloadToken++
    }
    LaunchedEffect(externalRefreshNonce, isAuthorized, subTab) {
        if (externalRefreshNonce != lastHandledExternalRefresh && isAuthorized && subTab != MessagesSubTab.CHAT) {
            lastHandledExternalRefresh = externalRefreshNonce
            hasPendingNewNotifications = false
            reloadToken++
        }
    }
    var lastAutoReloadUnread by remember(lists) { mutableIntStateOf(-1) }
    LaunchedEffect(isAuthorized, subTab, globalUnreadCount) {
        if (!isAuthorized || subTab != MessagesSubTab.NOTIFICATIONS) return@LaunchedEffect
        if (globalUnreadCount <= 0 || isLoading || loadError != null || !lists.notifications.loaded) return@LaunchedEffect
        val visibleUnread = notifications.count { !it.read && !it.isPrivateMessage }
        if (globalUnreadCount > visibleUnread && lastAutoReloadUnread != globalUnreadCount) {
            lastAutoReloadUnread = globalUnreadCount
            if (notifListState.isAtStart()) {
                hasPendingNewNotifications = false
                reloadToken++
            } else {
                // User is reading deeper notifications: never yank scroll to 0 or wipe page 2; show floating pill instead.
                hasPendingNewNotifications = true
            }
        } else if (globalUnreadCount <= visibleUnread) {
            hasPendingNewNotifications = false
        }
    }
    LaunchedEffect(subTab, isLoading, loadError) {
        if (subTab != MessagesSubTab.CHAT) {
            onRefreshStateChanged?.invoke(isLoading, loadError != null)
        }
    }
    var filterAutoFetches by remember(categoryFilter, reloadToken) { mutableIntStateOf(0) }

    fun loadMoreNotifications(isManualRetry: Boolean = false) {
        val cursorUrl = nextNotifPageUrl
        if (isLoading || isLoadingMoreNotifications || !hasMoreNotifications || cursorUrl.isNullOrBlank() || !isAuthorized) return
        val retryingAfterError = isManualRetry || loadMoreNotifError
        isLoadingMoreNotifications = true
        loadMoreNotifError = false
        loadMoreNotifJob = scope.launch {
            try {
                if (retryingAfterError) {
                    LinuxDoRepository.prepareForManualRecovery(explicitRetry = isManualRetry)
                }
                val nextPage = LinuxDoRepository.fetchUserNotificationsPage(nextPageUrl = cursorUrl)
                val merged = (notifications + nextPage.items).distinctBy { it.id }
                val addedCount = merged.size - notifications.size
                notifications = merged
                val resolvedNext = nextPage.nextPageUrl?.takeUnless { it == cursorUrl }
                nextNotifPageUrl = resolvedNext
                hasMoreNotifications = !resolvedNext.isNullOrBlank() && addedCount > 0
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                loadMoreNotifError = true
            } finally {
                isLoadingMoreNotifications = false
            }
        }
    }

    fun loadMorePrivateMessages(isManualRetry: Boolean = false) {
        if (isLoading || isLoadingMorePm || !hasMorePm || !isAuthorized) return
        val retryingAfterError = isManualRetry || loadMorePmError
        isLoadingMorePm = true
        loadMorePmError = false
        loadMorePmJob = scope.launch {
            try {
                if (retryingAfterError) {
                    LinuxDoRepository.prepareForManualRecovery(explicitRetry = isManualRetry)
                }
                val effectiveUsername = username.ifBlank {
                    LinuxDoRepository.fetchCurrentUserProfile()?.username.orEmpty()
                }
                if (effectiveUsername.isBlank()) {
                    hasMorePm = false
                    return@launch
                }
                val requestedBox = lists.pmBox
                val nextPage = pmPage + 1
                val nextBatch = LinuxDoRepository.fetchPrivateMessages(effectiveUsername, box = requestedBox, page = nextPage)
                if (lists.pmBox != requestedBox) return@launch
                val merged = (privateMessages + nextBatch).distinctBy { it.id }
                val addedCount = merged.size - privateMessages.size
                privateMessages = merged
                pmPage = nextPage
                hasMorePm = nextBatch.size >= 20 && addedCount > 0
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                loadMorePmError = true
            } finally {
                isLoadingMorePm = false
            }
        }
    }

    LaunchedEffect(lists, isAuthorized, subTab, pmBox, username, reloadToken) {
        loadMoreNotifJob?.cancel()
        loadMorePmJob?.cancel()
        isLoadingMoreNotifications = false
        isLoadingMorePm = false
        loadMoreNotifError = false
        loadMorePmError = false
        if (!isAuthorized) return@LaunchedEffect
        if (subTab == MessagesSubTab.CHAT) return@LaunchedEffect
        val (fromCrossTab, crossTabStale) = lists.consumeCrossTabEntry(
            isPrivateMessages = subTab == MessagesSubTab.PRIVATE_MESSAGES
        )
        val visibleUnreadNotifs = notifications.count { !it.read && !it.isPrivateMessage }
        val visibleUnreadPm = privateMessages.count { isTopicUnreadInFeed(it) }
        val canResume = when (subTab) {
            MessagesSubTab.NOTIFICATIONS ->
                !(fromCrossTab && hasPendingNewNotifications) &&
                    lists.notifications.canResumeNotifications(
                        globalUnreadCount = globalUnreadCount,
                        fromCrossTab = fromCrossTab,
                        crossTabStale = crossTabStale
                    )
            MessagesSubTab.PRIVATE_MESSAGES -> lists.loadedPmBox == pmBox &&
                lists.inbox.canResumeMessages(crossTabStale = crossTabStale) &&
                ((!fromCrossTab && !pmListState.isAtStart()) || pmBox != PrivateMessagesViewMode.INBOX || pmUnreadCount <= visibleUnreadPm)
            MessagesSubTab.CHAT -> return@LaunchedEffect
        }
        if (!manualRecoveryRequested && reloadToken == 0 && canResume) {
            loadError = null
            if (fromCrossTab) {
                if (subTab == MessagesSubTab.NOTIFICATIONS && !notifListState.isAtStart()) {
                    notifListState.scrollToItem(0)
                } else if (subTab == MessagesSubTab.PRIVATE_MESSAGES && !pmListState.isAtStart()) {
                    pmListState.scrollToItem(0)
                }
            }
            return@LaunchedEffect
        }
        val shouldPrepareRecovery = manualRecoveryRequested
        manualRecoveryRequested = false
        hasPendingNewNotifications = false
        isLoading = true
        loadError = null
        try {
            if (shouldPrepareRecovery) {
                LinuxDoRepository.prepareForManualRecovery()
            }
            if (subTab == MessagesSubTab.NOTIFICATIONS) {
                val page = LinuxDoRepository.fetchUserNotificationsPage()
                notifications = page.items
                nextNotifPageUrl = page.nextPageUrl
                hasMoreNotifications = page.hasMore
                lists.notifications.loaded = true
                onUnreadCountSynced(UserApiKeyAuthManager.cachedUnreadNotificationCount)
                if (!notifListState.isAtStart()) {
                    notifListState.scrollToItem(0)
                }
            } else if (subTab == MessagesSubTab.PRIVATE_MESSAGES) {
                val effectiveUsername = username.ifBlank {
                    LinuxDoRepository.fetchCurrentUserProfile()?.username.orEmpty()
                }
                if (effectiveUsername.isNotBlank()) {
                    val requestedBox = pmBox
                    val loadedPm = LinuxDoRepository.fetchPrivateMessages(effectiveUsername, box = requestedBox, page = 0)
                    if (lists.pmBox == requestedBox) {
                        lists.inbox.loaded = true
                        lists.loadedPmBox = requestedBox
                        privateMessages = loadedPm
                        pmPage = 0
                        hasMorePm = loadedPm.size >= 20
                        if (!pmListState.isAtStart()) {
                            pmListState.scrollToItem(0)
                        }
                    }
                }
            }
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
            if (isAuthorized) {
                if (!isLoading && loadError != null && (activeVerify || isTransientRecoverableLoadError(loadError))) {
                    manualRecoveryRequested = false
                    reloadToken++
                }
                if (subTab == MessagesSubTab.NOTIFICATIONS && loadMoreNotifError && !isLoadingMoreNotifications) {
                    loadMoreNotifications(isManualRetry = false)
                }
                if (subTab == MessagesSubTab.PRIVATE_MESSAGES && loadMorePmError && !isLoadingMorePm) {
                    loadMorePrivateMessages(isManualRetry = false)
                }
            }
        }
    }

    LaunchedEffect(lists, categoryFilter) {
        if (categoryFilter != lists.filter) {
            lists.filter = categoryFilter
            notifListState.requestScrollToItem(0)
        }
    }

    val filteredNotifications = remember(notifications, categoryFilter) {
        when (categoryFilter) {
            NotificationCategoryFilter.ALL -> notifications
            NotificationCategoryFilter.UNREAD -> notifications.filter { !it.read && !it.isPrivateMessage }
            else -> notifications.filter { DiscourseNotificationKind.fromCode(it.notificationType).category == categoryFilter }
        }
    }

    val activeListState = if (subTab == MessagesSubTab.PRIVATE_MESSAGES) pmListState else notifListState
    val animationsEnabled = LocalLinDoAnimations.current
    var lastHandledReselectNonce by remember(lists) { mutableIntStateOf(lists.reselectNonce) }
    var lastScrollToTopAtMs by remember(lists) { mutableStateOf(0L) }
    LaunchedEffect(lists.reselectNonce) {
        if (lists.reselectNonce != lastHandledReselectNonce) {
            lastHandledReselectNonce = lists.reselectNonce
            if (isAuthorized && subTab != MessagesSubTab.CHAT) {
                val hasMissingUnread = when (subTab) {
                    MessagesSubTab.NOTIFICATIONS ->
                        hasPendingNewNotifications ||
                            globalUnreadCount > notifications.count { !it.read && !it.isPrivateMessage }
                    MessagesSubTab.PRIVATE_MESSAGES ->
                        pmUnreadCount > privateMessages.count { isTopicUnreadInFeed(it) }
                    MessagesSubTab.CHAT -> false
                }
                if (!activeListState.isAtStart()) {
                    lastScrollToTopAtMs = System.currentTimeMillis()
                    if (animationsEnabled) {
                        runCatching { activeListState.animateScrollToItem(0) }
                    } else {
                        activeListState.scrollToItem(0)
                    }
                    if (!isLoading && hasMissingUnread) {
                        triggerRefreshCurrentSubTab()
                    }
                } else if (!isLoading && (hasMissingUnread || System.currentTimeMillis() - lastScrollToTopAtMs >= 420L)) {
                    triggerRefreshCurrentSubTab()
                }
            }
        }
    }

    LaunchedEffect(
        subTab,
        categoryFilter,
        filteredNotifications.isEmpty(),
        hasMoreNotifications,
        isLoading,
        isLoadingMoreNotifications,
        loadMoreNotifError
    ) {
        if (isAuthorized &&
            subTab == MessagesSubTab.NOTIFICATIONS &&
            categoryFilter != NotificationCategoryFilter.ALL &&
            filteredNotifications.isEmpty() && hasMoreNotifications &&
            !isLoading && !isLoadingMoreNotifications && !loadMoreNotifError &&
            filterAutoFetches < 2
        ) {
            filterAutoFetches++
            loadMoreNotifications()
        }
    }

    var messagesHeaderHeightPx by remember { mutableIntStateOf(0) }
    val messagesDensity = LocalDensity.current
    val messagesStatusTopInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val messagesTopClearance = if (messagesHeaderHeightPx > 0) {
        with(messagesDensity) { messagesHeaderHeightPx.toDp() }
    } else if (isAuthorized) {
        messagesStatusTopInset + 124.dp
    } else {
        messagesStatusTopInset + LinDoTokens.PageHeaderHeight
    }
    @Composable
    fun renderMessagesHeader() {
        Column(
            modifier = Modifier
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = LinDoTokens.PageHorizontalPadding,
                        end = LinDoTokens.PageHorizontalPadding,
                        top = 0.dp,
                        bottom = 0.dp
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(LinDoTokens.PageHeaderHeight),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = LinDoMessagesCopy.MESSAGES_TITLE.text,
                        fontSize = LinDoTokens.Display,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.4).sp,
                        color = palette.inkPrimary,
                        modifier = Modifier.weight(1f)
                    )

                    when {
                        !isAuthorized -> TextButton(onClick = onRequestLogin) {
                            Text(LinDoCommonCopy.LOGIN.text, color = palette.activeChipText)
                        }
                        subTab == MessagesSubTab.NOTIFICATIONS -> LinDoNotificationActions(
                            canMarkAll = (notifications.any { !it.read } || globalUnreadCount > 0) && !markingAll,
                            enabled = !isLoading && !markingAll,
                            isRefreshing = isLoading,
                            failed = loadError != null,
                            onMarkAll = { showMarkAllConfirm = true },
                            onRefresh = triggerRefreshCurrentSubTab
                        )
                        subTab == MessagesSubTab.PRIVATE_MESSAGES -> PrivateMessageActions(
                            onWrite = { onManagePrivateMessages(PrivateMailboxStart(username, mode = PrivateMessagesViewMode.COMPOSER)) },
                            onRefresh = triggerRefreshCurrentSubTab,
                            isRefreshing = isLoading,
                            failed = loadError != null
                        )
                        else -> IconButton(
                            onClick = {
                                val retry = community?.retryList
                                if (retry != null) {
                                    scope.launch { retry() }
                                } else {
                                    community?.nudgePoll()
                                }
                            },
                            enabled = community?.lookingUp != true
                        ) {
                            LinDoRefreshActionIcon(
                                isRefreshing = community?.lookingUp == true,
                                contentDescription = platformCopy("刷新聊天", "Làm mới trò chuyện"),
                                size = 18.dp,
                                tint = if (community?.lookingUp != true) palette.inkSecondary else palette.inkTertiary,
                                refreshingTint = palette.brandGold,
                                failed = community?.listFailed == true
                            )
                        }
                    }
                }
                if (isAuthorized) {
                    val subTabs = MessagesSubTab.entries
                    val resolvedChatBadgeCount = when {
                        chatUnreadCount > 0 -> chatUnreadCount
                        chatUnread -> 1
                        else -> 0
                    }
                    LinDoSectionTabs(
                        labels = subTabs.map { it.labelCopy.text },
                        selectedIndex = subTabs.indexOf(subTab),
                        unreadCounts = subTabs.map {
                            when (it) {
                                MessagesSubTab.NOTIFICATIONS -> globalUnreadCount
                                MessagesSubTab.PRIVATE_MESSAGES -> pmUnreadCount
                                MessagesSubTab.CHAT -> resolvedChatBadgeCount
                            }
                        }
                    ) { idx ->
                        val target = subTabs.getOrElse(idx) { MessagesSubTab.NOTIFICATIONS }
                        if (target == MessagesSubTab.CHAT && community == null) {
                            onOpenWebUrl("https://linux.do/chat")
                        } else if (target == subTab) {
                            lists.reselectNonce++
                        } else {
                            updateSubTab(target)
                        }
                    }
                }
            }

            if (isAuthorized) {
                when (subTab) {
                    MessagesSubTab.NOTIFICATIONS -> Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(lists.filters)
                            .padding(horizontal = 12.dp)
                            .selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        NotificationCategoryFilter.entries.forEach { filter ->
                            GoogleM3FilterPill(
                                label = filter.labelCopy.text,
                                dotColor = null,
                                selected = categoryFilter == filter,
                                modifier = Modifier.widthIn(min = 48.dp).testTag("messages_filter_pill_${filter.name.lowercase()}")
                            ) {
                                updateCategoryFilter(filter)
                            }
                        }
                    }
                    MessagesSubTab.PRIVATE_MESSAGES -> Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(lists.pmFilters)
                            .padding(horizontal = 12.dp)
                            .selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        PrivateMessagesViewMode.mailboxTabs.forEach { box ->
                            GoogleM3FilterPill(
                                label = box.tabLabel?.text.orEmpty(),
                                dotColor = null,
                                selected = pmBox == box,
                                modifier = Modifier.widthIn(min = 48.dp).testTag("messages_pm_filter_${box.name.lowercase()}")
                            ) {
                                updatePmBox(box)
                            }
                        }
                    }
                    MessagesSubTab.CHAT -> if (community != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(lists.chatFilters)
                                .padding(horizontal = 12.dp)
                                .selectableGroup(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            CHAT_DIRECTORY_FILTERS.forEach { filterLabel ->
                                GoogleM3FilterPill(
                                    label = filterLabel,
                                    dotColor = null,
                                    selected = community.filter == filterLabel,
                                    modifier = Modifier.widthIn(min = 48.dp).testTag("messages_chat_filter_$filterLabel")
                                ) {
                                    community.filter = filterLabel
                                }
                            }
                        }
                    }
                }
            }
            HorizontalDivider(
                thickness = 0.5.dp,
                color = palette.hairline.copy(alpha = if (palette.isDark) 0.78f else 0.85f)
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.cardSurface)
    ) {
    Column(
        modifier = Modifier.fillMaxSize()
    ) {

        if (!isAuthorized) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.cardSurface)
                    .padding(top = messagesTopClearance),
                contentAlignment = Alignment.Center
            ) {
                LinDoStatusNotice(
                    message = LinDoAuthCopy.GUEST_MESSAGES_NOTICE.text,
                    icon = LinDoIcons.FaLock,
                    iconSize = 19.dp,
                    actionLabel = LinDoCommonCopy.GO_LOGIN.text,
                    emphasizeAction = true,
                    onAction = onRequestLogin
                )
            }
        } else if (subTab == MessagesSubTab.CHAT && community != null) {
            MessagesChatTabContent(
                community = community,
                messagesTopClearance = messagesTopClearance,
                externalRefreshNonce = externalRefreshNonce,
                reselectNonce = lists.reselectNonce,
                onRefreshStateChanged = onRefreshStateChanged,
                onOpenWebUrl = onOpenWebUrl
            )
        } else if (subTab == MessagesSubTab.PRIVATE_MESSAGES) {
            MessagesPmTabContent(
                username = username,
                pmBox = pmBox,
                rows = privateMessages,
                listState = pmListState,
                isLoading = isLoading,
                isLoadingMore = isLoadingMorePm,
                hasMore = hasMorePm,
                loadError = loadError,
                loadMoreError = loadMorePmError,
                topClearance = messagesTopClearance,
                onRefresh = triggerRefreshCurrentSubTab,
                onLoadMore = { loadMorePrivateMessages(isManualRetry = loadMorePmError) },
                onSelectMessageTopic = onSelectMessageTopic,
                onPmRemoved = { removedId ->
                    privateMessages = privateMessages.filterNot { it.id == removedId }
                }
            )
        } else {
            // Keep the skeleton outside LazyColumn. Its previous provider must not drop
            // all intervals when the loading flag flips before the next composition.
            val error = loadError
            val total = notifications.size
            val more = hasMoreNotifications
            if (isLoading && filteredNotifications.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(top = messagesTopClearance)) {
                    LinearShimmerTopicSkeletonList()
                }
            } else {
                MessagesPullRefreshBox(
                    listState = notifListState,
                    isEmpty = filteredNotifications.isEmpty(),
                    isRefreshing = isLoading,
                    topClearance = messagesTopClearance,
                    onRefresh = triggerRefreshCurrentSubTab,
                    showPendingNewPill = hasPendingNewNotifications && !notifListState.isAtStart(),
                    onClickPendingNewPill = triggerRefreshCurrentSubTab
                ) {
                LazyColumn(
                    state = notifListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(palette.cardSurface),
                    contentPadding = PaddingValues(top = messagesTopClearance + 2.dp, bottom = 128.dp)
                ) {
                    if (error != null && total > 0) {
                        item(key = "notif_refresh_error") {
                            LinDoLoadFailure(error) {
                                manualRecoveryRequested = true
                                reloadToken++
                            }
                        }
                    }
                    if (error != null && total == 0) {
                        item(key = "notif_error") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                LinDoStatePanel(
                                    state = LinDoMascotState.NetworkError,
                                    detail = error,
                                    onRetry = {
                                        manualRecoveryRequested = true
                                        reloadToken++
                                    }
                                )
                            }
                        }
                    } else if (filteredNotifications.isEmpty()) {
                        if (categoryFilter != NotificationCategoryFilter.ALL && more) {
                            item(key = "notif_filter_load_more") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 44.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    if (isLoadingMoreNotifications || (filterAutoFetches < 2 && !loadMoreNotifError)) {
                                        LinDoLoadingIndicator(label = LinDoMessagesCopy.FILTERING_EARLIER_NOTIFICATIONS.text)
                                    } else {
                                        LinDoEmptyState(message = LinDoMessagesCopy.NO_MATCHING_LOADED_NOTIFICATIONS.text)
                                        Spacer(modifier = Modifier.height(10.dp))
                                        TextButton(onClick = { loadMoreNotifications(isManualRetry = loadMoreNotifError) }) {
                                            Text(
                                                text = if (loadMoreNotifError) {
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
                            item(key = "notif_empty") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 56.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    LinDoEmptyState(message = LinDoMessagesCopy.EMPTY_NOTIFICATIONS.text, showMascot = true)
                                }
                            }
                        }
                    } else {
                        itemsIndexed(filteredNotifications, key = { _, item -> item.id }, contentType = { _, _ -> "notification" }) { _, item ->
                            val actor = item.actorUsername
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
                                    val kind = DiscourseNotificationKind.fromCode(item.notificationType)
                                    when {
                                        item.topicId > 0 -> {
                                            val focusFooter = kind.focusesPostFooterOnJump && item.badgeId <= 0
                                            onSelectTopicId(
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
                                            updateSubTab(MessagesSubTab.PRIVATE_MESSAGES)
                                        }
                                        actor != null -> onInspectUser(actor)
                                    }
                                }
                            )
                        }
                        item(key = "notifications_end_footer") {
                            val sparseFilterWaitScroll =
                                categoryFilter != NotificationCategoryFilter.ALL &&
                                    filteredNotifications.size < 10 &&
                                    notifListState.isAtStart()
                            LinearPulseLoadingFooter(
                                isLoadingMore = isLoadingMoreNotifications,
                                hasMore = more,
                                loadedCount = total,
                                isError = loadMoreNotifError,
                                autoLoadWhenVisible = !sparseFilterWaitScroll,
                                onLoadMore = { loadMoreNotifications(isManualRetry = loadMoreNotifError) }
                            )
                        }
                    }
                }
                }
            }
        }
    }
    Column(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .onSizeChanged { messagesHeaderHeightPx = it.height }
            .frostedTopBarGlass(palette)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        renderMessagesHeader()
    }
    }
    if (showMarkAllConfirm) LinDoConfirmDialog(
        title = LinDoMessagesCopy.CONFIRM_MARK_ALL_READ_TITLE.text,
        confirmLabel = LinDoMessagesCopy.MARK_AS_READ_ACTION.text,
        busy = markingAll,
        error = markAllError,
        onDismiss = { showMarkAllConfirm = false; markAllError = null }, onConfirm = {
            if (!markingAll) {
                markingAll = true
                markAllError = null
                scope.launch {
                    try {
                        val ok = LinuxDoRepository.markNotificationsRead()
                        if (ok) {
                            showMarkAllConfirm = false
                            notifications = notifications.map { it.copy(read = true) }
                            onMarkedAllRead()
                        } else {
                            markAllError = LinuxDoRepository.lastMutationErrorOr(LinDoMessagesCopy.MARK_READ_FAILED.text)
                        }
                    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                    catch (error: Exception) { markAllError = error.message ?: LinDoMessagesCopy.MARK_READ_FAILED.text }
                    finally { markingAll = false }
                }
            }
        })

}

@Composable
private fun MessagesChatTabContent(
    community: CommunityPanelState,
    messagesTopClearance: androidx.compose.ui.unit.Dp,
    externalRefreshNonce: Int,
    reselectNonce: Int,
    onRefreshStateChanged: ((loading: Boolean, failed: Boolean) -> Unit)?,
    onOpenWebUrl: (String) -> Unit
) {
    val animationsEnabled = LocalLinDoAnimations.current
    val chatListState = remember(community, community.search.trim(), community.filter) {
        androidx.compose.foundation.lazy.LazyListState()
    }
    var lastHandledExternalRefresh by remember(community) { mutableIntStateOf(externalRefreshNonce) }
    var lastHandledReselect by remember(community) { mutableIntStateOf(reselectNonce) }

    LaunchedEffect(community.lookingUp, community.listFailed) {
        onRefreshStateChanged?.invoke(community.lookingUp, community.listFailed)
    }
    LaunchedEffect(externalRefreshNonce) {
        if (externalRefreshNonce != lastHandledExternalRefresh) {
            lastHandledExternalRefresh = externalRefreshNonce
            val retry = community.retryList
            if (retry != null) retry() else community.nudgePoll()
        }
    }
    LaunchedEffect(reselectNonce) {
        if (reselectNonce != lastHandledReselect) {
            lastHandledReselect = reselectNonce
            if (!chatListState.isAtStart()) {
                if (animationsEnabled) {
                    runCatching { chatListState.animateScrollToItem(0) }
                } else {
                    chatListState.scrollToItem(0)
                }
            } else {
                val retry = community.retryList
                if (retry != null) retry() else community.nudgePoll()
            }
        }
    }

    ChatDirectoryEmbedded(
        state = community,
        topClearance = messagesTopClearance,
        bottomPadding = 128.dp,
        web = onOpenWebUrl,
        onOpenChannel = { channelId -> community.openRoomFromMessagesTab(channelId) },
        list = chatListState
    )
}

@Composable
private fun MessagesPmTabContent(
    username: String,
    pmBox: PrivateMessagesViewMode,
    rows: List<TopicSummary>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    hasMore: Boolean,
    loadError: String?,
    loadMoreError: Boolean,
    topClearance: androidx.compose.ui.unit.Dp,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onSelectMessageTopic: (TopicSummary) -> Unit,
    onPmRemoved: (Int) -> Unit
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    var pendingArchive by remember { mutableStateOf<TopicSummary?>(null) }
    var archiving by remember { mutableStateOf(false) }
    var archiveError by remember { mutableStateOf<String?>(null) }

    if (isLoading && rows.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(top = topClearance)) {
            LinearShimmerTopicSkeletonList()
        }
    } else {
        MessagesPullRefreshBox(
            listState = listState,
            isEmpty = rows.isEmpty(),
            isRefreshing = isLoading,
            topClearance = topClearance,
            onRefresh = onRefresh
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.cardSurface),
                contentPadding = PaddingValues(top = topClearance + 2.dp, bottom = 128.dp)
            ) {
                if (loadError != null && rows.isEmpty()) {
                    item(key = "pm_error") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            LinDoStatePanel(
                                state = LinDoMascotState.NetworkError,
                                detail = loadError,
                                onRetry = onRefresh
                            )
                        }
                    }
                } else if (rows.isEmpty()) {
                    item(key = "pm_empty") {
                        val emptyMessage = when (pmBox) {
                            PrivateMessagesViewMode.ARCHIVE -> LinDoMessagesCopy.PM_EMPTY_ARCHIVED.text
                            PrivateMessagesViewMode.NEW -> platformCopy("暂无新私信", "Chưa có tin nhắn riêng mới")
                            PrivateMessagesViewMode.UNREAD -> platformCopy("暂无未读私信", "Không có tin nhắn riêng chưa đọc")
                            PrivateMessagesViewMode.SENT -> platformCopy("暂无已发送私信", "Chưa gửi tin nhắn riêng nào")
                            else -> LinDoMessagesCopy.EMPTY_PRIVATE_MESSAGES.text
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            LinDoEmptyState(
                                message = emptyMessage,
                                showMascot = pmBox == PrivateMessagesViewMode.INBOX
                            )
                        }
                    }
                } else {
                    val isArchiveBox = pmBox == PrivateMessagesViewMode.ARCHIVE
                    val canMove = isArchiveBox || pmBox == PrivateMessagesViewMode.INBOX
                    itemsIndexed(rows, key = { _, m -> m.id }, contentType = { _, _ -> "topic" }) { idx, msg ->
                        PrivateMessageRow(
                            message = msg,
                            owner = username,
                            archived = isArchiveBox,
                            onOpen = { onSelectMessageTopic(msg) },
                            onMove = if (canMove) {
                                {
                                    pendingArchive = msg
                                    archiveError = null
                                }
                            } else null
                        )
                        if (idx < rows.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                thickness = 0.5.dp,
                                color = palette.hairline
                            )
                        }
                    }
                    item(key = "pm_end_footer") {
                        LinearPulseLoadingFooter(
                            isLoadingMore = isLoadingMore,
                            hasMore = hasMore,
                            loadedCount = rows.size,
                            isError = loadMoreError,
                            onLoadMore = onLoadMore
                        )
                    }
                }
            }
        }
    }

    pendingArchive?.let { message ->
        val movingToInbox = pmBox == PrivateMessagesViewMode.ARCHIVE
        LinDoConfirmDialog(
            title = if (movingToInbox) {
                LinDoMessagesCopy.CONFIRM_MOVE_PM_TO_INBOX.text
            } else {
                LinDoMessagesCopy.CONFIRM_ARCHIVE_PM.text
            },
            confirmLabel = if (movingToInbox) {
                LinDoMessagesCopy.PM_MOVE_TO_INBOX.text
            } else {
                LinDoMessagesCopy.PM_ARCHIVE_ACTION.text
            },
            busy = archiving,
            error = archiveError,
            onDismiss = {
                if (!archiving) {
                    pendingArchive = null
                    archiveError = null
                }
            },
            onConfirm = {
                if (!archiving) {
                    archiving = true
                    archiveError = null
                    scope.launch {
                        try {
                            LinuxDoRepository.archivePrivateMessage(message.id, archived = !movingToInbox)
                            onPmRemoved(message.id)
                            pendingArchive = null
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            archiveError = error.message ?: if (movingToInbox) {
                                LinDoMessagesCopy.PM_MOVE_BACK_FAILED.text
                            } else {
                                LinDoMessagesCopy.PM_ARCHIVE_FAILED.text
                            }
                        } finally {
                            archiving = false
                        }
                    }
                }
            }
        )
    }
}

internal fun formatReadDuration(seconds: Int): String {
    if (seconds <= 0) return LinDoCommonCopy.ZERO_MINUTES.text
    val hours = seconds / 3600
    val mins = (seconds % 3600) / 60
    return when {
        hours >= 24 -> LinDoCommonCopy.DURATION_DAYS_HOURS.format(hours / 24, hours % 24)
        hours > 0 -> LinDoCommonCopy.DURATION_HOURS_MINUTES.format(hours, mins)
        else -> LinDoCommonCopy.DURATION_MINUTES.format(mins.coerceAtLeast(1))
    }

}

@Composable
internal fun PendingBrowserSessionNotice(onOpenAccounts: () -> Unit) {
    val checking by LinuxDoRepository.sessionReseedGuard.checking.collectAsState()
    if (!checking) return
    val authTick by UserApiKeyAuthManager.authStateTick.collectAsState()
    if (!remember(authTick) { LinuxDoRepository.isBrowserSessionPending() }) return
    val palette = LocalPalette.current
    Text(
        text = if (LinuxDoRepository.hasAccountMismatch()) platformCopy("登录账号不一致 · 管理账号", "Tài khoản đăng nhập không khớp · Quản lý tài khoản")
            else platformCopy("登录状态待确认 · 管理账号", "Trạng thái đăng nhập đang xác nhận · Quản lý tài khoản"),
        color = palette.activeChipText,
        fontSize = 14.sp,
        modifier = Modifier.fillMaxWidth()
            .background(palette.activeChipBg, RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onOpenAccounts)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    )
    Spacer(Modifier.height(12.dp))
}

