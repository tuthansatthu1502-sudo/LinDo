// @contract
// Owned state:    Compose UI local state for PM & public user card sheets
// Inputs/Events:  UserPrivateMessagesSheet, PublicUserCardSheet, ProfileMetric, ProfileActivityRow, PendingPostActivityRow
// Forbidden:      direct network policy engines or global mutable singletons
// Log tag:        [android.ui.profile_pm]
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
import do_.linux.lindo.ui.components.*
import do_.linux.lindo.ui.home.*
import do_.linux.lindo.ui.dialogs.LinDoFloatingToastPill
import do_.linux.lindo.ui.navigation.*
import do_.linux.lindo.ui.overlays.*
import do_.linux.lindo.ui.reader.*
import do_.linux.lindo.ui.theme.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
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
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.copy.*
import do_.linux.lindo.core.model.GrantedBadge
import do_.linux.lindo.core.model.PrivateMessageSendOutcome
import do_.linux.lindo.core.model.TopicSummary
import do_.linux.lindo.core.model.PendingPostItem
import do_.linux.lindo.core.model.UserActivityItem
import do_.linux.lindo.core.network.ApiFailureKind
import do_.linux.lindo.core.network.ApiReadException
import do_.linux.lindo.core.discourse.CloudDraftItem
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.session.UserApiKeyAuthManager
import do_.linux.lindo.core.compose.*
import do_.linux.lindo.core.badge.UniversalBadgeEngine
import do_.linux.lindo.core.site.LinuxDoEmojiCatalog
import do_.linux.lindo.ui.components.LinDoIcons
import do_.linux.lindo.ui.components.LocalLinDoNetworkRestoreVersion
import do_.linux.lindo.ui.components.LocalRequestGuestLogin
import do_.linux.lindo.ui.components.LocalSiteVerificationRestoreVersion
import do_.linux.lindo.ui.components.OfficialBadgeArtwork
import do_.linux.lindo.ui.components.PostGrantedBadgeIcon
import lindo.composeapp.generated.resources.*
import do_.linux.lindo.ui.components.UserTitleTag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 官方功能 7：站内私信箱与发送私信独立页面 (`/topics/private-messages/{username}.json` + `archetype=private_message`)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UserPrivateMessagesSheet(
    username: String,
    initialRecipient: String?,
    initialDraft: CloudDraftItem? = null,
    start: PrivateMailboxStart? = null,
    browse: MailboxList = remember(username) { MailboxList(start?.takeIf { it.owner == username }) },
    onDismiss: () -> Unit,
    onSelectMessageTopic: (TopicSummary, PrivateMessagesViewMode) -> Unit
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val netRestoreVer = LocalLinDoNetworkRestoreVersion.current
    var lastHandledNetRestoreVer by remember { mutableIntStateOf(netRestoreVer) }
    val siteVerifyVer = LocalSiteVerificationRestoreVersion.current
    var lastHandledSiteVerifyVer by remember { mutableIntStateOf(siteVerifyVer) }
    val entry = start?.takeIf { it.owner == username }
    val openedDirectlyInComposer = entry?.mode == PrivateMessagesViewMode.COMPOSER || !initialRecipient.isNullOrBlank() || initialDraft != null
    var pendingArchive by remember { mutableStateOf<TopicSummary?>(null) }
    var archiving by remember { mutableStateOf(false) }
    var archiveError by remember { mutableStateOf<String?>(null) }
    var showDiscardConfirm by remember { mutableStateOf(false) }
    var viewMode by remember(username, initialRecipient, initialDraft?.draftKey) {
        mutableStateOf(
            if (openedDirectlyInComposer) PrivateMessagesViewMode.COMPOSER else entry?.mode ?: PrivateMessagesViewMode.INBOX
        )
    }
    var loadedBox by browse.loadedBox
    var loadedToken by remember(username) { mutableIntStateOf(0) }
    var returnBox by remember(username) { mutableStateOf(PrivateMessagesViewMode.INBOX) }
    var messages by browse.data.items
    var pmPage by browse.data.page
    var hasMorePm by browse.data.hasMore
    var isLoadingMorePm by remember { mutableStateOf(false) }
    var loadMorePmError by remember { mutableStateOf(false) }
    var loadMorePmJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadToken by remember { mutableIntStateOf(0) }
    var manualRecoveryRequested by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }

    val untitledDraftTitles = remember {
        setOf(
            LinDoNetworkCopy.DRAFT_UNTITLED_PM.text,
            LinDoNetworkCopy.DRAFT_UNTITLED_NEW_TOPIC.text,
            LinDoNetworkCopy.DRAFT_UNTITLED_TOPIC.text
        )
    }
    var recipient by remember(initialRecipient, initialDraft?.draftKey) {
        mutableStateOf(initialDraft?.recipients?.takeIf { it.isNotBlank() } ?: initialRecipient.orEmpty())
    }
    var pmTitle by remember(initialDraft?.draftKey) {
        mutableStateOf(
            initialDraft?.title
                ?.takeUnless { it in untitledDraftTitles }
                .orEmpty()
        )
    }
    var pmBody by remember(initialDraft?.draftKey) {
        mutableStateOf(initialDraft?.raw.orEmpty())
    }
    var activeDraft by remember(initialDraft?.draftKey) {
        mutableStateOf(initialDraft)
    }
    var isSending by remember { mutableStateOf(false) }
    var isUploading by remember { mutableStateOf(false) }
    var showPmUploadAbortConfirm by remember { mutableStateOf(false) }
    val pmUploadController = remember { MarkdownUploadController() }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }

    fun handleBack() {
        if (isSending) return
        if (isUploading) {
            showPmUploadAbortConfirm = true
            return
        }
        if (viewMode == PrivateMessagesViewMode.COMPOSER) {
            if (pmTitle.isNotBlank() || pmBody.isNotBlank()) {
                showDiscardConfirm = true
            } else if (openedDirectlyInComposer) {
                onDismiss()
            } else {
                viewMode = returnBox
            }
        } else {
            onDismiss()
        }
    }

    fun loadMorePm() {
        if (viewMode == PrivateMessagesViewMode.COMPOSER || isLoading || isLoadingMorePm || !hasMorePm) return
        val requestedBox = viewMode
        val retryingAfterError = loadMorePmError
        isLoadingMorePm = true
        loadMorePmError = false
        loadMorePmJob = scope.launch {
            try {
                if (retryingAfterError) {
                    LinuxDoRepository.prepareForManualRecovery(explicitRetry = false)
                }
                val effectiveUsername = username.ifBlank {
                    LinuxDoRepository.fetchCurrentUserProfile()?.username.orEmpty()
                }
                val nextPage = pmPage + 1
                val nextBatch = LinuxDoRepository.fetchPrivateMessages(
                    effectiveUsername,
                    box = requestedBox,
                    page = nextPage
                )
                if (viewMode != requestedBox) return@launch
                val merged = (messages + nextBatch).distinctBy { it.id }
                val added = merged.size - messages.size
                messages = merged
                pmPage = nextPage
                hasMorePm = nextBatch.size >= 20 && added > 0
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                loadMorePmError = true
            } finally {
                isLoadingMorePm = false
            }
        }
    }

    LaunchedEffect(username, viewMode, reloadToken) {
        loadMorePmJob?.cancel()
        isLoadingMorePm = false
        loadMorePmError = false
        if (viewMode == PrivateMessagesViewMode.COMPOSER) {
            manualRecoveryRequested = false
            return@LaunchedEffect
        }
        if (loadedBox == viewMode && loadedToken == reloadToken && loadError == null) return@LaunchedEffect
        val requestedBox = viewMode
        loadedBox = null
        browse.data.list.requestScrollToItem(0)
        val shouldPrepareRecovery = manualRecoveryRequested
        manualRecoveryRequested = false
        isLoading = true
        loadError = null
        messages = emptyList()
        try {
            if (shouldPrepareRecovery) {
                LinuxDoRepository.prepareForManualRecovery()
            }
            val effectiveUsername = username.ifBlank {
                LinuxDoRepository.fetchCurrentUserProfile()?.username.orEmpty()
            }
            val loaded = LinuxDoRepository.fetchPrivateMessages(
                effectiveUsername,
                box = requestedBox,
                page = 0
            )
            if (requestedBox != viewMode) return@LaunchedEffect
            loadedBox = requestedBox
            loadedToken = reloadToken
            messages = loaded
            pmPage = 0
            hasMorePm = loaded.size >= 20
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
            if (activeVerify) {
                if (statusIsError && statusMsg.isSiteVerificationError()) {
                    statusMsg = null
                    statusIsError = false
                }
                if (archiveError.isSiteVerificationError()) {
                    archiveError = null
                }
            }
            if (viewMode != PrivateMessagesViewMode.COMPOSER && !isLoading && loadError != null && (activeVerify || isTransientRecoverableLoadError(loadError))) {
                manualRecoveryRequested = false
                reloadToken++
            } else if (viewMode != PrivateMessagesViewMode.COMPOSER && loadMorePmError && !isLoading && !isLoadingMorePm) {
                loadMorePm()
            }
        }
    }

    LinDoFullScreenPage(
        onBack = ::handleBack,
        containerColor = palette.cardSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.cardSurface)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .padding(start = 4.dp, end = 12.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = ::handleBack) {
                    Icon(
                        imageVector = LinDoIcons.ArrowLeft,
                        contentDescription = LinDoCommonCopy.BACK.text,
                        modifier = Modifier.size(20.dp),
                        tint = palette.inkPrimary
                    )
                }
                Spacer(modifier = Modifier.width(2.dp))
                Text(
                    text = when (viewMode) {
                        PrivateMessagesViewMode.COMPOSER -> LinDoMessagesCopy.PM_WRITE_ACTION.text
                        PrivateMessagesViewMode.ARCHIVE -> LinDoMessagesCopy.PM_TAB_ARCHIVE.text
                        else -> LinDoMessagesCopy.PM_SHEET_TITLE.text
                    },
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (viewMode != PrivateMessagesViewMode.COMPOSER) {
                    PrivateMessageActions(onWrite = {
                        if (!isSending && !isUploading) {
                            statusMsg = null
                            statusIsError = false
                            returnBox = viewMode
                            viewMode = PrivateMessagesViewMode.COMPOSER
                        }
                    })
                }
            }
            if (viewMode != PrivateMessagesViewMode.COMPOSER) {
                PrivateMailboxTabs(viewMode) { nextTab ->
                    if (!isSending && !isUploading && !archiving && viewMode != nextTab) {
                        loadMorePmJob?.cancel()
                        loadMorePmError = false
                        statusMsg = null
                        viewMode = nextTab
                    }
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
        }
        if (viewMode == PrivateMessagesViewMode.COMPOSER) {
            PrivateMessageComposerPane(
                recipient = recipient,
                onRecipientChange = { recipient = it },
                pmTitle = pmTitle,
                onTitleChange = { pmTitle = it },
                pmBody = pmBody,
                onBodyChange = { pmBody = it },
                statusMsg = statusMsg,
                statusIsError = statusIsError,
                isSending = isSending,
                isUploading = isUploading,
                onUploadingChange = { isUploading = it },
                uploadController = pmUploadController,
                onSubmit = {
                    isSending = true
                    statusMsg = null
                    val draftToClean = activeDraft
                    scope.launch {
                        try {
                            val res = LinuxDoRepository.sendPrivateMessageDetailed(
                                targetUsernames = recipient,
                                title = pmTitle,
                                rawMarkdown = pmBody,
                                draftKey = draftToClean?.draftKey
                            )
                            when (res.outcome) {
                                PrivateMessageSendOutcome.SENT, PrivateMessageSendOutcome.ENQUEUED -> {
                                    statusIsError = false
                                    statusMsg = if (res.outcome == PrivateMessageSendOutcome.ENQUEUED) {
                                        LinDoMessagesCopy.PM_SUBMITTED_FOR_REVIEW.text
                                    } else {
                                        LinDoMessagesCopy.PM_SENT_SUCCESS.text
                                    }
                                    if (draftToClean != null) {
                                        val draftOwner = username.ifBlank {
                                            UserApiKeyAuthManager.currentUser?.username.orEmpty()
                                        }
                                        LocalComposerDrafts.remove(draftOwner, draftToClean.draftKey)
                                        launch {
                                            runCatching {
                                                LinuxDoRepository.deleteCloudDraft(
                                                    draftToClean.draftKey,
                                                    draftToClean.sequence,
                                                    background = true
                                                )
                                            }
                                        }
                                        activeDraft = null
                                    }
                                    recipient = ""
                                    pmTitle = ""
                                    pmBody = ""
                                    viewMode = PrivateMessagesViewMode.SENT
                                    reloadToken++
                                }
                                PrivateMessageSendOutcome.FAILED -> {
                                    statusIsError = true
                                    statusMsg = res.errorMessage ?: LinDoMessagesCopy.PM_SEND_FAILED_KEPT.text
                                }
                            }
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            statusIsError = true
                            statusMsg = error.message ?: LinDoMessagesCopy.PM_SEND_FAILED_KEPT.text
                        } finally {
                            isSending = false
                        }
                    }
                }
            )
        } else {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            if (statusMsg != null) {
                LinDoFeedbackRow(
                    message = statusMsg!!,
                    state = if (statusIsError) LinDoMascotState.NetworkError else LinDoMascotState.Success,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                )
            }
            if (isLoading || (loadedBox != viewMode && loadError == null)) {
                    Box(Modifier.weight(1f).fillMaxWidth()) { LinearShimmerTopicSkeletonList() }
                } else {
                    if (loadError != null) {
                        LinDoLoadFailure(loadError!!, onRetry = {
                            manualRecoveryRequested = true
                            reloadToken++
                        })
                    }
                    LazyColumn(
                        state = browse.data.list,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 4.dp)
                    ) {
                        if (messages.isEmpty() && loadError == null) {
                            item {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    LinDoEmptyState(
                                        message = when (viewMode) {
                                            PrivateMessagesViewMode.ARCHIVE -> LinDoMessagesCopy.PM_EMPTY_ARCHIVED.text
                                            PrivateMessagesViewMode.NEW -> platformCopy("暂无新私信", "Chưa có tin nhắn riêng mới")
                                            PrivateMessagesViewMode.UNREAD -> platformCopy("暂无未读私信", "Không có tin nhắn riêng chưa đọc")
                                            PrivateMessagesViewMode.SENT -> platformCopy("暂无已发送私信", "Chưa gửi tin nhắn riêng nào")
                                            else -> LinDoMessagesCopy.EMPTY_PRIVATE_MESSAGES.text
                                        }
                                    )
                                }
                            }
                        } else {
                            itemsIndexed(messages, key = { _, m -> m.id }, contentType = { _, _ -> "topic" }) { _, msg ->
                                val archived = viewMode == PrivateMessagesViewMode.ARCHIVE
                                PrivateMessageRow(
                                    message = msg, owner = username, archived = archived,
                                    onOpen = { onSelectMessageTopic(msg, viewMode) },
                                    onMove = if (archived || viewMode == PrivateMessagesViewMode.INBOX) {
                                        { pendingArchive = msg; archiveError = null }
                                    } else null
                                )
                                HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
                            }
                            item(key = "pm_sheet_footer") {
                                LinearPulseLoadingFooter(
                                    isLoadingMore = isLoadingMorePm,
                                    hasMore = hasMorePm,
                                    loadedCount = messages.size,
                                    isError = loadMorePmError,
                                    onLoadMore = ::loadMorePm
                                )
                            }
                        }
                    }
            }
        }
        }
    }
    if (showPmUploadAbortConfirm) {
        LinDoConfirmDialog(
            title = UPLOAD_ABORT_CONFIRM_TITLE,
            detail = UPLOAD_ABORT_CONFIRM_DETAIL,
            confirmLabel = UPLOAD_ABORT_CONFIRM_BUTTON,
            dismissLabel = UPLOAD_ABORT_WAIT_BUTTON,
            destructive = true,
            onDismiss = { showPmUploadAbortConfirm = false },
            onConfirm = {
                showPmUploadAbortConfirm = false
                pmUploadController.abortAll()
                pmBody = stripUnfinishedUploadPlaceholders(pmBody)
                isUploading = false
                if (openedDirectlyInComposer) {
                    onDismiss()
                } else {
                    viewMode = returnBox
                }
            }
        )
    }
    if (showDiscardConfirm) {
        LinDoConfirmDialog(
            title = LinDoMessagesCopy.CONFIRM_DISCARD_PM.text,
            confirmLabel = LinDoCommonCopy.DISCARD.text,
            destructive = true,
            onDismiss = { showDiscardConfirm = false },
            onConfirm = {
                showDiscardConfirm = false
                pmTitle = ""
                pmBody = ""
                if (openedDirectlyInComposer) {
                    onDismiss()
                } else {
                    viewMode = returnBox
                }
            }
        )
    }
    pendingArchive?.let { message ->
        val movingToInbox = viewMode == PrivateMessagesViewMode.ARCHIVE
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
            onDismiss = { pendingArchive = null },
            onConfirm = {
                if (!archiving) {
                    archiving = true
                    archiveError = null
                    scope.launch {
                        try {
                            LinuxDoRepository.archivePrivateMessage(message.id, archived = !movingToInbox)
                            messages = messages.filterNot { it.id == message.id }
                            browse.onMoved?.invoke(message, !movingToInbox)
                            pendingArchive = null
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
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

/**
 * 官方功能 8：社区用户公开名片抽屉（点击任意帖子楼层头像/昵称即可弹出查看对方等级、简介、统计与发私信）
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun PublicUserCardSheet(
    username: String,
    browse: ProfileActivityList = remember(username) { ProfileActivityList() },
    currentUsername: String = "",
    onShowToast: ((String) -> Unit)? = null,
    onDismiss: () -> Unit,
    onSendPrivateMessage: (String) -> Unit,
    onStartDirectChat: (suspend (String) -> Result<Unit>)? = null,
    onSelectTopicId: (Int, String, Int) -> Unit,
    onInspectBadge: (GrantedBadge) -> Unit = {},
    onOpenUserBadges: (String) -> Unit = {},
    onOpenWebUrl: (String) -> Unit = {}
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val netRestoreVer = LocalLinDoNetworkRestoreVersion.current
    var lastHandledNetRestoreVer by remember { mutableIntStateOf(netRestoreVer) }
    val siteVerifyVer = LocalSiteVerificationRestoreVersion.current
    var lastHandledSiteVerifyVer by remember { mutableIntStateOf(siteVerifyVer) }
    var cardProfile by browse.cardProfile
    var allActions by browse.allActions
    var topicActions by browse.topicActions
    var replyActions by browse.replyActions
    var hasMoreAll by browse.hasMoreAll
    var hasMoreTopics by browse.hasMoreTopics
    var hasMoreReplies by browse.hasMoreReplies
    var isLoadingMoreActions by remember(username) { mutableStateOf(false) }
    var loadMoreActionsError by remember(username) { mutableStateOf(false) }
    var profileBadges by browse.profileBadges
    var profileBadgeError by remember(username) { mutableStateOf(false) }
    var retryProfileBadges by remember(username) { mutableIntStateOf(0) }
    var manualRetryProfileBadges by remember(username) { mutableStateOf(false) }
    var activeTab by browse.activeTab
    var tabLoading by remember(username) { mutableStateOf(false) }
    var loadError by remember(username) { mutableStateOf<String?>(null) }
    var reloadToken by remember(username) { mutableIntStateOf(0) }
    var manualRecoveryRequested by remember(username) { mutableStateOf(false) }
    var isLoading by remember(browse) { mutableStateOf(!browse.loaded) }
    var showProfileStats by browse.showProfileStats
    val isViewingSelf = currentUsername.isNotBlank() && username.equals(currentUsername, ignoreCase = true)
    var isFollowingUser by browse.isFollowingUser

    fun loadMoreCardActions() {
        val currentHasMore = when (activeTab) {
            PublicUserCardTab.TOPICS -> hasMoreTopics
            PublicUserCardTab.REPLIES -> hasMoreReplies
            PublicUserCardTab.ALL_ACTIVITY -> hasMoreAll
            PublicUserCardTab.BADGES -> false
        }
        if (isLoading || tabLoading || isLoadingMoreActions || !currentHasMore) return
        val retryingAfterError = loadMoreActionsError
        isLoadingMoreActions = true
        loadMoreActionsError = false
        val targetTab = activeTab
        scope.launch {
            try {
                if (retryingAfterError) {
                    LinuxDoRepository.prepareForManualRecovery(explicitRetry = false)
                }
                when (targetTab) {
                    PublicUserCardTab.TOPICS -> {
                        val cur = topicActions.orEmpty()
                        val next = LinuxDoRepository.fetchUserActivities(
                            username,
                            filter = DiscourseUserActionKind.NEW_TOPIC.filterParam,
                            offset = cur.size
                        )
                        topicActions = cur + next
                        hasMoreTopics = next.size >= 20
                    }
                    PublicUserCardTab.REPLIES -> {
                        val cur = replyActions.orEmpty()
                        val next = LinuxDoRepository.fetchUserActivities(
                            username,
                            filter = DiscourseUserActionKind.REPLY.filterParam,
                            offset = cur.size
                        )
                        replyActions = cur + next
                        hasMoreReplies = next.size >= 20
                    }
                    PublicUserCardTab.ALL_ACTIVITY -> {
                        val next = LinuxDoRepository.fetchUserActivities(username, filter = null, offset = allActions.size)
                        allActions = allActions + next
                        hasMoreAll = next.size >= 20
                    }
                    PublicUserCardTab.BADGES -> Unit
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                loadMoreActionsError = true
            } finally {
                isLoadingMoreActions = false
            }
        }
    }

    LaunchedEffect(browse, username, reloadToken) {
        if (browse.loaded && reloadToken == 0) return@LaunchedEffect
        val shouldPrepareRecovery = manualRecoveryRequested
        manualRecoveryRequested = false
        isLoading = true
        loadError = null
        try {
            if (shouldPrepareRecovery) {
                LinuxDoRepository.prepareForManualRecovery()
            }
            cardProfile = LinuxDoRepository.fetchPublicUserCard(username)
                ?: throw do_.linux.lindo.core.network.ApiReadException(do_.linux.lindo.core.network.ApiFailureKind.Connection)
            val loadedAll = LinuxDoRepository.fetchUserActivities(username, offset = 0)
            if (!isViewingSelf && UserApiKeyAuthManager.isAuthorized() && currentUsername.isNotBlank()) {
                runCatching {
                    val myFollowing = LinuxDoRepository.fetchUserFollowList(currentUsername, followers = false)
                    isFollowingUser = myFollowing.any { it.username.equals(username, ignoreCase = true) }
                    browse.followCheckedForUser = currentUsername
                }
            } else {
                browse.followCheckedForUser = currentUsername
            }
            allActions = loadedAll
            hasMoreAll = loadedAll.size >= 20
            browse.loaded = true
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            loadError = error.message ?: LinDoCommonCopy.LOAD_FAILED.text
        } finally {
            isLoading = false
        }
    }

    LaunchedEffect(username, activeTab, retryProfileBadges) {
        if (activeTab == PublicUserCardTab.BADGES && profileBadges == null) {
            val shouldPrepareBadges = manualRetryProfileBadges || profileBadgeError
            manualRetryProfileBadges = false
            profileBadgeError = false
            try {
                if (shouldPrepareBadges) {
                    LinuxDoRepository.prepareForManualRecovery()
                }
                profileBadges = LinuxDoRepository.fetchUserBadges(username)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                profileBadgeError = true
            }
        } else if (activeTab == PublicUserCardTab.TOPICS && topicActions == null) {
            tabLoading = true
            try {
                val loadedTopics = LinuxDoRepository.fetchUserActivities(
                    username,
                    filter = DiscourseUserActionKind.NEW_TOPIC.filterParam,
                    offset = 0
                )
                topicActions = loadedTopics
                hasMoreTopics = loadedTopics.size >= 20
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                topicActions = allActions.filter {
                    DiscourseUserActionKind.fromCode(it.actionType) == DiscourseUserActionKind.NEW_TOPIC
                }
                hasMoreTopics = false
            } finally {
                tabLoading = false
            }
        } else if (activeTab == PublicUserCardTab.REPLIES && replyActions == null) {
            tabLoading = true
            try {
                val loadedReplies = LinuxDoRepository.fetchUserActivities(
                    username,
                    filter = DiscourseUserActionKind.REPLY.filterParam,
                    offset = 0
                )
                replyActions = loadedReplies
                hasMoreReplies = loadedReplies.size >= 20
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                replyActions = allActions.filter {
                    DiscourseUserActionKind.fromCode(it.actionType) == DiscourseUserActionKind.REPLY
                }
                hasMoreReplies = false
            } finally {
                tabLoading = false
            }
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
            }
            if (profileBadgeError && profileBadges == null) {
                manualRetryProfileBadges = true
                retryProfileBadges++
            }
            if (loadMoreActionsError && !isLoading && !tabLoading && !isLoadingMoreActions) {
                loadMoreCardActions()
            }
        }
    }

    fun formatReadTime(seconds: Int): String {
        val hours = seconds / 3600
        return when {
            hours > 0 -> LinDoCommonCopy.HOURS_TEXT.format(hours)
            seconds > 0 -> LinDoCommonCopy.MINUTES_TEXT.format((seconds / 60).coerceAtLeast(1))
            else -> LinDoCommonCopy.ZERO_MINUTES_TEXT.text
        }
    }

    var localToastMessage by remember(username) { mutableStateOf<String?>(null) }
    var localToastNonce by remember(username) { mutableIntStateOf(0) }
    LaunchedEffect(localToastMessage, localToastNonce) {
        if (localToastMessage != null) {
            delay(2_200L)
            localToastMessage = null
        }
    }

    LinDoFullScreenPage(
        onBack = onDismiss,
        containerColor = palette.cardSurface
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
        val p = cardProfile
        val requestGuestLogin = LocalRequestGuestLogin.current
        var isTogglingFollow by remember(username) { mutableStateOf(false) }
        var followActionError by remember(username) { mutableStateOf<String?>(null) }

        LaunchedEffect(browse, username, currentUsername) {
            if (!browse.loaded || browse.followCheckedForUser == currentUsername) return@LaunchedEffect
            if (!isViewingSelf && UserApiKeyAuthManager.isAuthorized() && currentUsername.isNotBlank()) {
                runCatching {
                    val myFollowing = LinuxDoRepository.fetchUserFollowList(currentUsername, followers = false)
                    isFollowingUser = myFollowing.any { it.username.equals(username, ignoreCase = true) }
                    browse.followCheckedForUser = currentUsername
                }
            } else {
                browse.followCheckedForUser = currentUsername
            }
        }
        LaunchedEffect(followActionError) {
            if (followActionError != null) {
                delay(3200L)
                followActionError = null
            }
        }

        LinDoPageTopBar(
            title = LinDoMessagesCopy.PUBLIC_USER_PROFILE_TITLE.text,
            onBack = onDismiss
        )
        followActionError?.let { msg ->
            LinDoFeedbackRow(
                message = msg,
                state = LinDoMascotState.NetworkError,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }
        LazyColumn(
            state = browse.list,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
        ) {
            item(key = "profile_identity") {
                val displayName = p?.displayName?.ifBlank { username } ?: username
                val distinctHandle = !displayName.equals(username, ignoreCase = true)
                var isStartingChat by remember(username) { mutableStateOf(false) }
                val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current

                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GoogleAccountRingAvatar(
                        letter = displayName,
                        username = username,
                        avatarUrl = p?.avatarTemplate,
                        animatedAvatar = p?.animatedAvatar,
                        primaryGroupName = p?.primaryGroupName,
                        flair = p?.flair,
                        avatarSize = 54.dp,
                        strokeWidth = 2.dp
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                displayName, fontSize = 18.5.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, color = palette.inkPrimary,
                                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
                            )
                            if (p?.moderator == true) {
                                OfficialBadgeArtwork(
                                    url = OfficialModeratorIcon, description = LinDoReaderCopy.MODERATOR_BADGE.text,
                                    colorFilter = ColorFilter.tint(palette.inkSecondary), modifier = Modifier.size(13.5.dp)
                                )
                            }
                        }
                        if (distinctHandle || p != null) {
                            // Give @username full row width (action buttons moved to row below) + tap-to-copy
                            // so long handles are never squashed by Follow/PM/Chat buttons.
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    LinDoCommonCopy.AT_USERNAME.format(username),
                                    fontSize = 12.6.sp,
                                    lineHeight = 16.sp,
                                    color = palette.inkSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .testTag("public_user_handle_copy")
                                        .clip(RoundedCornerShape(4.dp))
                                        .clickable(onClickLabel = platformCopy("复制人员 ID @$username", "Sao chép ID người @$username")) {
                                            val cleanHandle = username.trim().removePrefix("@").trim()
                                            if (cleanHandle.isNotEmpty()) {
                                                clipboard.setText(androidx.compose.ui.text.AnnotatedString(cleanHandle))
                                                val toastText = platformCopy("已复制 @$cleanHandle", "Đã sao chép @$cleanHandle")
                                                if (onShowToast != null) {
                                                    onShowToast(toastText)
                                                } else {
                                                    localToastMessage = toastText
                                                    localToastNonce++
                                                }
                                            }
                                        }
                                        .padding(vertical = 1.dp)
                                )
                                p?.takeIf { it.trustLevel != null }?.let { profile ->
                                    Text(
                                        text = profile.trustLevelName,
                                        fontSize = 11.sp,
                                        lineHeight = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.activeChipText,
                                        modifier = Modifier
                                            .testTag("public_user_trust_level_badge")
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(palette.activeChipBg)
                                            .padding(horizontal = 6.dp, vertical = 1.5.dp),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                        p?.title?.takeIf { it.isNotBlank() }?.let { UserTitleTag(title = it) }
                    }
                }

                    if (!isViewingSelf) {
                        if (isLoading && p == null) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    Modifier
                                        .width(72.dp)
                                        .height(32.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(palette.subtleSurface)
                                )
                                Box(
                                    Modifier
                                        .width(72.dp)
                                        .height(32.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(palette.subtleSurface)
                                )
                            }
                        } else {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val actionShape = if (palette.isLightweight) RectangleShape else RoundedCornerShape(8.dp)
                                Box(
                                    modifier = Modifier
                                        .height(32.dp)
                                        .clip(actionShape)
                                        .background(if (isFollowingUser) palette.subtleSurface else palette.publishBtnBg)
                                        .clickable(enabled = !isTogglingFollow, role = Role.Button) {
                                            if (!UserApiKeyAuthManager.isAuthorized()) {
                                                requestGuestLogin?.invoke(
                                                    LinDoAuthCopy.GUEST_FOLLOW_USER_TITLE.text,
                                                    LinDoAuthCopy.GUEST_FOLLOW_USER_SUBTITLE.format(username)
                                                )
                                                return@clickable
                                            }
                                            if (isTogglingFollow) return@clickable
                                            val prevFollow = isFollowingUser
                                            val targetFollow = !prevFollow
                                            followActionError = null
                                            isFollowingUser = targetFollow
                                            isTogglingFollow = true
                                            scope.launch {
                                                try {
                                                    val ok = LinuxDoRepository.toggleFollowUser(username, follow = targetFollow)
                                                    if (!ok) {
                                                        isFollowingUser = prevFollow
                                                        followActionError = LinuxDoRepository.lastMutationErrorOr(
                                                            if (targetFollow) {
                                                                LinDoMessagesCopy.FOLLOW_FAILED_RETRY.text
                                                            } else {
                                                                LinDoMessagesCopy.UNFOLLOW_FAILED_RETRY.text
                                                            }
                                                        )
                                                    }
                                                } finally {
                                                    isTogglingFollow = false
                                                }
                                            }
                                        }
                                        .padding(horizontal = 11.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (isFollowingUser) {
                                            LinDoMessagesCopy.FOLLOWING_BTN.text
                                        } else {
                                            LinDoMessagesCopy.FOLLOW_PLUS_BTN.text
                                        },
                                        fontSize = 12.2.sp,
                                        color = when {
                                            isTogglingFollow -> palette.inkTertiary
                                            isFollowingUser -> palette.inkSecondary
                                            else -> palette.publishBtnContent
                                        },
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(actionShape)
                                        .background(palette.subtleSurface)
                                        .clickable(role = Role.Button) { onSendPrivateMessage(username) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = LinDoIcons.Inbox,
                                        contentDescription = LinDoMessagesCopy.SEND_PM_SHORT.text,
                                        modifier = Modifier.size(15.dp),
                                        tint = palette.inkPrimary
                                    )
                                }

                                if (onStartDirectChat != null && cardProfile?.canChatUser != false) {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(actionShape)
                                            .background(palette.subtleSurface)
                                            .clickable(enabled = !isStartingChat, role = Role.Button) {
                                                if (isStartingChat) return@clickable
                                                followActionError = null
                                                isStartingChat = true
                                                scope.launch {
                                                    try {
                                                        onStartDirectChat(username).onFailure { err ->
                                                            followActionError = err.message ?: platformCopy("无法向该用户发起聊天", "Không thể bắt đầu trò chuyện với người dùng này")
                                                        }
                                                    } finally {
                                                        isStartingChat = false
                                                    }
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = LinDoIcons.MessageCircle,
                                            contentDescription = platformCopy("发起聊天", "Bắt đầu trò chuyện"),
                                            modifier = Modifier.size(15.dp),
                                            tint = if (isStartingChat) palette.inkTertiary else palette.inkPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (isLoading && cardProfile == null) {
                publicUserProfileInPlaceSkeletonItems()
            } else if (loadError != null && cardProfile == null) {
                item(key = "error") {
                    LinDoLoadFailure(loadError!!, onRetry = {
                        manualRecoveryRequested = true
                        reloadToken++
                    })
                }
            }

            if (p != null) {
                // 1. 个人简介、自定义状态与加入/活跃时间等元数据
                val hasStatus = p.statusText.isNotBlank() || !p.statusEmoji.isNullOrBlank()
                val hasBioOrStatus = p.bioExcerpt.isNotBlank() || hasStatus
                val hasMetaTags = p.createdAtText.isNotBlank() || p.lastSeenText.isNotBlank() ||
                    !p.primaryGroupName.isNullOrBlank() || p.location.isNotBlank() ||
                    p.websiteName.isNotBlank() || p.websiteUrl.isNotBlank() || p.solvedCount > 0

                if (hasBioOrStatus || hasMetaTags) {
                    item(key = "bio_and_meta") {
                        Column(Modifier.padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            if (hasStatus) {
                                Row(
                                    modifier = Modifier.testTag("public_user_status_row"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    p.statusEmoji?.takeIf { it.isNotBlank() }?.let { rawEmoji ->
                                        val cleanShortcode = rawEmoji.trim().trim(':')
                                        val unicodeEmoji = LinuxDoEmojiCatalog.shortcodeToUnicode(cleanShortcode)
                                        val isRawAsciiShortcode = cleanShortcode.isNotEmpty() &&
                                            cleanShortcode.all { ch -> ch.isLetterOrDigit() || ch == '_' || ch == '-' || ch == '+' }
                                        val safeFallback = unicodeEmoji ?: if (isRawAsciiShortcode) "💬" else rawEmoji
                                        PostReactionGlyph(
                                            reactionId = cleanShortcode,
                                            emojiFallback = safeFallback,
                                            isSelected = false,
                                            size = 14.dp
                                        )
                                    }
                                    if (p.statusText.isNotBlank()) {
                                        Text(
                                            text = p.statusText,
                                            fontSize = 12.2.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = palette.inkSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            if (p.bioExcerpt.isNotBlank()) {
                                Text(
                                    text = p.bioExcerpt,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    color = palette.inkSecondary,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (hasMetaTags) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    if (p.createdAtText.isNotBlank()) {
                                        Text(
                                            text = LinDoMessagesCopy.JOINED_AT_META.format(p.createdAtText),
                                            fontSize = 11.5.sp,
                                            color = palette.inkTertiary
                                        )
                                    }
                                    if (p.lastSeenText.isNotBlank()) {
                                        Text(
                                            text = LinDoMessagesCopy.LAST_SEEN_META.format(p.lastSeenText),
                                            fontSize = 11.5.sp,
                                            color = palette.inkTertiary
                                        )
                                    }
                                    if (!p.primaryGroupName.isNullOrBlank()) {
                                        Text(
                                            text = LinDoMessagesCopy.PRIMARY_GROUP_META.format(p.primaryGroupName),
                                            fontSize = 11.5.sp,
                                            color = palette.inkTertiary
                                        )
                                    }
                                    if (p.location.isNotBlank()) {
                                        Text(
                                            text = LinDoMessagesCopy.LOCATION_META.format(p.location),
                                            fontSize = 11.5.sp,
                                            color = palette.inkTertiary
                                        )
                                    }
                                    val displayWebsite = p.websiteName.ifBlank { p.websiteUrl }
                                    if (displayWebsite.isNotBlank()) {
                                        if (p.websiteUrl.isNotBlank()) {
                                            Row(
                                                modifier = Modifier
                                                    .testTag("public_user_website_link")
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .pointerHoverIcon(PointerIcon.Hand)
                                                    .clickable(onClickLabel = platformCopy("打开网站 $displayWebsite", "Mở trang web $displayWebsite")) {
                                                        onOpenWebUrl(p.websiteUrl)
                                                    },
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Icon(
                                                    imageVector = LinDoIcons.Link,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(11.dp),
                                                    tint = palette.activeChipText
                                                )
                                                Text(
                                                    text = displayWebsite,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = palette.activeChipText,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        } else {
                                            Text(
                                                text = displayWebsite,
                                                fontSize = 11.5.sp,
                                                color = palette.inkTertiary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    if (p.solvedCount > 0) {
                                        Text(
                                            text = LinDoMessagesCopy.SOLVED_COUNT_META.format(p.solvedCount),
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = palette.brandGold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (p.badges.isNotEmpty()) {
                    item(key = "badges_strip") {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            p.badges.forEach { badge ->
                                IconButton(onClick = { onInspectBadge(badge) }) {
                                    PostGrantedBadgeIcon(badge, size = 23.dp)
                                }
                            }
                        }
                    }
                }

                item(key = "profile_stats") {
                    PublicUserInlineMetricsSection(
                        likesReceived = formatCompactNumber(p.likesReceived),
                        daysVisited = "${p.daysVisited}",
                        readTime = formatReadTime(p.timeReadSeconds),
                        topicsEntered = formatCompactNumber(p.topicsEntered),
                        postsRead = formatCompactNumber(p.postsReadCount),
                        likesGiven = formatCompactNumber(p.likesGiven),
                        topicsCreated = formatCompactNumber(p.topicCount),
                        postsCreated = formatCompactNumber(p.postCount),
                        expanded = showProfileStats,
                        onToggleExpanded = { showProfileStats = !showProfileStats }
                    )
                }

                stickyHeader(key = "activity_tabs") {
                    val distinctCardBadges = profileBadges?.distinctBy { it.id }?.size
                        ?: p.badgeCount.coerceAtLeast(p.badges.distinctBy { it.id }.size)
                    Column(Modifier.fillMaxWidth().background(palette.cardSurface)) {
                        LinDoSectionTabs(
                            listOf(
                                LinDoMessagesCopy.USER_TAB_ACTIVITY.text,
                                LinDoMessagesCopy.USER_TAB_TOPICS_COUNT.format(p.topicCount),
                                LinDoMessagesCopy.USER_TAB_REPLIES_COUNT.format(p.postCount),
                                LinDoMessagesCopy.USER_TAB_BADGES_COUNT.format(distinctCardBadges)
                            ),
                            activeTab.ordinal,
                            fontSize = 13.sp
                        ) { idx ->
                            PublicUserCardTab.entries.getOrNull(idx)?.let { activeTab = it }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
                    }
                }

                // 5. 当前选中分栏的内容列表
                if (activeTab == PublicUserCardTab.BADGES) {
                    val ownedBadges = profileBadges
                    if (profileBadgeError) {
                        item(key = "error_badges") {
                            LinDoLoadFailure(LinDoMessagesCopy.BADGES_LOAD_FAILED.text) {
                                manualRetryProfileBadges = true
                                retryProfileBadges++
                            }
                        }
                    } else if (ownedBadges == null) {
                        item(key = "loading_badges") {
                            LinDoLoadingIndicator(label = LinDoMessagesCopy.LOADING_BADGES.text)
                        }
                    } else if (ownedBadges.isEmpty()) {
                        item(key = "empty_badges") {
                            Text(
                                text = LinDoMessagesCopy.EMPTY_PUBLIC_BADGES.text,
                                fontSize = 12.5.sp,
                                color = palette.inkTertiary,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        }
                    } else {
                        items(ownedBadges, key = { "badge_${it.id}" }, contentType = { "badge" }) { badge ->
                            val tierColor = UniversalBadgeEngine.badgeTierColor(badge.badgeType)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .rowClickable { onInspectBadge(badge) }
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                PostGrantedBadgeIcon(badge, size = 24.dp)

                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = badge.name,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.inkPrimary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (badge.count > 1) {
                                            Text(
                                                text = LinDoCommonCopy.COUNT_MULTIPLIER.format(badge.count),
                                                fontSize = 11.2.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = tierColor,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                    val cleanBadgeDesc = remember(badge.name, badge.description, badge.longDescription) {
                                        badge.plainDescription.takeUnless { it == badge.name }
                                            ?: badge.plainLongDescription
                                    }
                                    if (cleanBadgeDesc.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = cleanBadgeDesc,
                                            fontSize = 12.sp,
                                            lineHeight = 17.sp,
                                            color = palette.inkSecondary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (badge.grantedAtText.isNotBlank()) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = badge.grantedAtText,
                                        fontSize = 11.sp,
                                        color = palette.inkTertiary
                                    )
                                }
                            }
                            HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
                        }
                        item(key = "open_all_badges_btn") {
                            TextButton(onClick = { onOpenUserBadges(username) }) {
                                Text(LinDoMessagesCopy.VIEW_BADGE_WALL.text, color = palette.inkPrimary)
                            }
                        }
                    }
                } else {
                    val activeList = when (activeTab) {
                        PublicUserCardTab.TOPICS -> topicActions ?: allActions.filter {
                            DiscourseUserActionKind.fromCode(it.actionType) == DiscourseUserActionKind.NEW_TOPIC
                        }
                        PublicUserCardTab.REPLIES -> replyActions ?: allActions.filter {
                            DiscourseUserActionKind.fromCode(it.actionType) == DiscourseUserActionKind.REPLY
                        }
                        PublicUserCardTab.ALL_ACTIVITY, PublicUserCardTab.BADGES -> allActions
                    }
                    if (tabLoading && activeList.isEmpty()) {
                        item(key = "tab_loading") {
                            LinDoFeedbackRow(LinDoMessagesCopy.LOADING_ACTIVITY_ELLIPSIS.text, LinDoMascotState.Loading)
                        }
                    } else if (activeList.isEmpty()) {
                        item(key = "empty_actions") {
                            Text(
                                text = LinDoMessagesCopy.EMPTY_PUBLIC_ACTIVITY.text,
                                fontSize = 12.5.sp,
                                color = palette.inkTertiary,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        }
                    } else {
                        itemsIndexed(activeList, key = { idx, act -> "act_${act.id}_${act.actionType}_$idx" }) { _, act ->
                            ProfileActivityRow(
                                activity = act,
                                showActionLabel = activeTab == PublicUserCardTab.ALL_ACTIVITY
                            ) { onSelectTopicId(act.topicId, act.title, act.postNumber) }
                        }
                        item(key = "user_card_actions_footer") {
                            val tabHasMore = when (activeTab) {
                                PublicUserCardTab.TOPICS -> hasMoreTopics
                                PublicUserCardTab.REPLIES -> hasMoreReplies
                                PublicUserCardTab.ALL_ACTIVITY, PublicUserCardTab.BADGES -> hasMoreAll
                            }
                            LinearPulseLoadingFooter(
                                isLoadingMore = isLoadingMoreActions,
                                hasMore = tabHasMore,
                                loadedCount = activeList.size,
                                isError = loadMoreActionsError,
                                onLoadMore = ::loadMoreCardActions
                            )
                        }
                    }
                }
            }
        }
            }
            localToastMessage?.let { msg ->
                LinDoFloatingToastPill(
                    message = msg,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 20.dp, vertical = 24.dp)
                )
            }
        }
    }
}

@Composable
internal fun ProfileMetric(value: String, label: String, modifier: Modifier) {
    val palette = LocalPalette.current
    Column(modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(value, color = palette.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(label, color = palette.inkSecondary, fontSize = 11.5.sp)
    }
}

internal val profileImagePlaceholder = Regex("\\[(?:IMG|PXL|DSC|Screenshot)[-_ ][^\\]\\r\\n]+\\]", RegexOption.IGNORE_CASE)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProfileActivityRow(
    activity: UserActivityItem,
    showActionLabel: Boolean = true,
    headerAction: (@Composable () -> Unit)? = null,
    trailingAction: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    val palette = LocalPalette.current
    val excerpt = remember(activity.excerpt) {
        activity.excerpt.replace(profileImagePlaceholder, LinDoComposerCopy.TOOLBAR_IMAGE.text).trim()
    }
    val (_, morandiFg) = remember(activity.categoryName, palette.isDark) {
        resolveMorandiCategoryColors(activity.categoryName, palette.isDark)
    }
    Row(
        modifier = Modifier.fillMaxWidth().rowClickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (activity.categoryName.isNotBlank()) {
                    LinDoCategoryLabel(
                        name = activity.categoryName,
                        dotColor = morandiFg,
                        dotSize = 12.dp
                    )
                }
                if (showActionLabel && activity.actionLabel.isNotBlank()) {
                    Text(
                        text = if (activity.categoryName.isNotBlank()) "· ${activity.actionLabel}" else activity.actionLabel,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Normal,
                        color = palette.inkTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                if (activity.postNumber > 1) {
                    Text(
                        text = "· ${LinDoReaderCopy.FLOOR_LABEL.format(activity.postNumber)}",
                        fontSize = 11.5.sp,
                        color = palette.inkTertiary,
                        maxLines = 1
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                if (activity.createdAtText.isNotBlank()) {
                    Text(
                        text = activity.createdAtText,
                        color = palette.inkTertiary,
                        fontSize = 11.5.sp,
                        maxLines = 1
                    )
                }
                headerAction?.invoke()
            }
            TopicTitleText(
                title = activity.title,
                fancyTitle = activity.fancyTitle,
                color = palette.inkPrimary,
                fontSize = 15.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (excerpt.isNotBlank() && excerpt != activity.title) {
                Text(
                    excerpt,
                    color = palette.inkSecondary,
                    fontSize = 12.6.sp,
                    lineHeight = 18.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val bmName = activity.bookmarkName?.trim().orEmpty()
            val bmReminder = activity.bookmarkReminderAt?.trim().orEmpty()
            if (bmName.isNotEmpty() || bmReminder.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    BookmarkParsedMetaBadges(
                        rawBookmarkName = bmName,
                        rawReminderIso = bmReminder
                    )
                }
            }
        }
        if (trailingAction != null) {
            Spacer(modifier = Modifier.width(6.dp))
            trailingAction()
        }
    }
    HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
}

@Composable
internal fun PendingPostActivityRow(
    item: PendingPostItem,
    expanded: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalPalette.current
    val (_, morandiFg) = remember(item.categoryName, palette.isDark) {
        resolveMorandiCategoryColors(item.categoryName, palette.isDark)
    }
    val displayTitle = item.title.ifBlank {
        if (item.isReply && item.topicId != null) {
            LinDoMessagesCopy.PENDING_REPLY_TITLE.format(item.topicId)
        } else {
            LinDoMessagesCopy.PENDING_TOPIC_UNTITLED.text
        }
    }
    val hintText = if (item.isReply) {
        LinDoMessagesCopy.PENDING_REPLY_HINT.text
    } else {
        LinDoMessagesCopy.PENDING_TOPIC_HINT.text
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .rowClickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(palette.brandGold.copy(alpha = 0.16f))
                    .padding(horizontal = 6.dp, vertical = 1.5.dp)
            ) {
                Text(
                    text = LinDoMessagesCopy.PENDING_REVIEW_STATUS.text,
                    color = palette.brandGold,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
            if (item.categoryName.isNotBlank()) {
                LinDoCategoryLabel(
                    name = item.categoryName,
                    dotColor = morandiFg,
                    dotSize = 12.dp
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            if (item.createdAtText.isNotBlank()) {
                Text(
                    text = item.createdAtText,
                    color = palette.inkTertiary,
                    fontSize = 11.5.sp,
                    maxLines = 1
                )
            }
        }
        Text(
            text = displayTitle,
            color = palette.inkPrimary,
            fontSize = 15.sp,
            lineHeight = 21.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = hintText,
            color = palette.inkTertiary,
            fontSize = 11.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (item.rawText.isNotBlank() && item.rawText != displayTitle) {
            Text(
                text = item.rawText,
                color = palette.inkSecondary,
                fontSize = 12.6.sp,
                lineHeight = 18.sp,
                maxLines = if (expanded) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
    HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
}

