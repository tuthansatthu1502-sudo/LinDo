package do_.linux.lindo.ui

import do_.linux.lindo.core.copy.platformCopy

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.compose.*
import do_.linux.lindo.core.copy.LinDoCommonCopy
import do_.linux.lindo.core.copy.LinDoComposerCopy
import do_.linux.lindo.core.copy.LinDoFeedCopy
import do_.linux.lindo.core.copy.LinDoNetworkCopy
import do_.linux.lindo.core.copy.LinDoReaderCopy
import do_.linux.lindo.core.copy.isSiteVerificationError
import do_.linux.lindo.core.copy.isVerificationRecoverableError
import do_.linux.lindo.core.model.TopicDetailModel
import do_.linux.lindo.core.model.PostItemModel
import do_.linux.lindo.core.network.*
import do_.linux.lindo.core.site.LinuxDoSiteRules
import do_.linux.lindo.ui.components.LinDoIcons
import do_.linux.lindo.ui.components.LocalLinDoNetworkRestoreVersion
import do_.linux.lindo.ui.components.LocalOpenInAppWebUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal typealias TopicPost = PostItemModel

internal data class ComposerPublished(
    val topicId: Int? = null,
    val title: String? = null,
    val post: TopicPost? = null,
    val updatedCategoryId: Int? = null,
    val updatedTags: List<String>? = null
)

private const val COMPOSER_TAG_LIMIT = 5

private enum class ActiveComposerPicker {
    NONE,
    CATEGORY,
    TAG
}

internal val LocalCurrentAccountUsername = staticCompositionLocalOf<String?> { null }

@Composable
internal fun LinDoDialogTitle(title: String) {
    Text(title, color = LocalPalette.current.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
}

@Composable
internal fun LinDoConfirmDialog(
    title: String,
    confirmLabel: String,
    detail: String? = null,
    busy: Boolean = false,
    error: String? = null,
    destructive: Boolean = false,
    dismissLabel: String = LinDoCommonCopy.CANCEL.text,
    alternateAction: (@Composable () -> Unit)? = null,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val palette = LocalPalette.current
    if (do_.linux.lindo.ui.components.LocalIsWebModalActive.current) return
    val openWebUrl = LocalOpenInAppWebUrl.current
    val errorColor = MaterialTheme.colorScheme.error
    val visibleError = error?.takeIf { !busy && it.isNotBlank() }
    val needsVerify = visibleError.isSiteVerificationError() && openWebUrl != null
    val body: (@Composable () -> Unit)? = if (detail == null && visibleError == null) null else {
        {
            LinDoScaledPopupContent {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    detail?.let { Text(it, color = palette.inkSecondary, fontSize = 14.sp, lineHeight = 20.sp) }
                    visibleError?.let {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                it,
                                Modifier.weight(1f, fill = false).semantics { liveRegion = LiveRegionMode.Polite },
                                color = errorColor,
                                fontSize = 13.sp,
                                lineHeight = 18.sp
                            )
                            if (needsVerify) {
                                TextButton(
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    onClick = { openWebUrl?.invoke("https://linux.do/challenge#lindo-verify") }
                                ) {
                                    Text(LinDoCommonCopy.GO_VERIFY.text, color = palette.activeChipText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = palette.cardSurface,
        title = { LinDoScaledPopupContent { LinDoDialogTitle(title) } },
        text = body,
        confirmButton = {
            LinDoScaledPopupContent {
                TextButton(
                    enabled = !busy,
                    onClick = onConfirm,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = if (destructive) errorColor else palette.activeChipText,
                        disabledContentColor = palette.inkSecondary
                    )
                ) {
                    if (busy) LinDoBusyButtonLabel(true, LinDoCommonCopy.PROCESSING.text, confirmLabel, LocalContentColor.current)
                    else Text(confirmLabel, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        dismissButton = {
            LinDoScaledPopupContent {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!busy) alternateAction?.invoke()
                    TextButton(
                        enabled = !busy,
                        onClick = onDismiss,
                        colors = ButtonDefaults.textButtonColors(contentColor = palette.inkSecondary)
                    ) { Text(dismissLabel) }
                }
            }
        }
    )
}

/**
 * 编辑器外部切帖 / 切 Tab 防误触拦截器：
 * 当大屏双栏右侧正处于「回复 / 编辑」状态时，若用户点击左侧列表切换话题或切换主导航 Tab：
 * - 若有未发送的修改 (`hasChanges`)，收起软键盘并弹出与点 `←` 完全一致的「保存草稿 / 不保存 / 取消」弹窗；
 * - 若无修改，静默关闭编辑器并直接放行跳转。
 */
internal class ComposerExitInterceptor {
    internal var tryExitHandler: (((() -> Unit)) -> Unit)? = null

    fun guardNavigation(onProceed: () -> Unit) {
        val handler = tryExitHandler
        if (handler != null) {
            handler(onProceed)
        } else {
            onProceed()
        }
    }
}

/**
 * 全新设计的旗舰级移动端创作工作台 (`ComposerSheet`)：
 * 1. 顶栏一体化：左侧关闭 + 标题/上下文副标题 + 右侧「编辑 | 预览」胶囊切换 + 醒目「发布」主按钮；
 * 2. 新建话题元数据精简为单行胶囊栏（`● 版块 ▾` + `#标签`），按需展开网格选择器，告别多行杂乱堆叠；
 * 3. 中部 `Modifier.weight(1f)` 无边框全画布沉浸式书写区，随软键盘弹性伸缩；
 * 4. 底部工具栏常驻吸附在软键盘上方，绝不因外层滚动而消失。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ComposerSheet(
    action: ComposerAction,
    topicId: Int? = null,
    topicTitle: String = "",
    topicDetail: TopicDetailModel? = null,
    replyToPostNumber: Int? = null,
    replyToUsername: String? = null,
    replyToDisplayName: String? = null,
    replyToAvatarUrl: String? = null,
    replyToAnimatedAvatar: String? = null,
    replyToContentSnippet: String? = null,
    post: PostItemModel? = null,
    accountUsername: String? = null,
    initialRaw: String = "",
    initialCategoryId: Int = 4,
    initialDraft: CloudDraftItem? = null,
    initialTags: List<String> = emptyList(),
    canEditTopicMeta: Boolean = false,
    exitInterceptor: ComposerExitInterceptor? = null,
    onDismiss: () -> Unit,
    onOpenPendingReview: (() -> Unit)? = null,
    onPublished: (ComposerPublished) -> Unit
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val ownerScopeKey = accountUsername ?: UserApiKeyAuthManager.currentUser?.username.orEmpty()
    val key = when (action) {
        ComposerAction.NEW_TOPIC -> "new_topic"
        ComposerAction.REPLY -> "topic_$topicId"
        ComposerAction.EDIT -> initialDraft?.draftKey ?: "edit_post_${post?.id}"
    }
    val stateKey = "$ownerScopeKey:$key"
    val immediateOwner = remember(accountUsername, ownerScopeKey) {
        accountUsername?.takeIf { it.isNotBlank() }
            ?: UserApiKeyAuthManager.currentUser?.username?.takeIf { it.isNotBlank() && it != "linuxdo_user" }
    }

    fun buildHydratedLocalDraft(
        owner: String,
        sourceRaw: String,
        resolvedPostNumber: Int?
    ): ComposerDraft {
        val editingId = post?.id ?: initialDraft?.postId
        val seed = ComposerDraft(
            owner = owner,
            key = key,
            action = action,
            raw = initialDraft?.raw ?: if (action == ComposerAction.EDIT) sourceRaw else initialRaw,
            title = if (action == ComposerAction.NEW_TOPIC) {
                val untitledTopic = LinDoNetworkCopy.DRAFT_UNTITLED_TOPIC.text
                val untitledNewTopic = LinDoNetworkCopy.DRAFT_UNTITLED_NEW_TOPIC.text
                initialDraft?.title?.takeUnless {
                    it == untitledTopic || it == untitledNewTopic
                }.orEmpty()
            } else {
                val editDraftSuffix = LinDoNetworkCopy.DRAFT_FLOOR_EDIT.format("").trimStart()
                initialDraft?.title?.takeUnless {
                    it.isBlank() || it == LinDoNetworkCopy.DRAFT_POST_EDIT.text ||
                        (editDraftSuffix.isNotEmpty() && it.endsWith(editDraftSuffix))
                } ?: topicTitle
            },
            categoryId = initialDraft?.categoryId ?: initialCategoryId,
            tags = if (initialDraft != null) initialDraft.tags else initialTags,
            topicId = topicId?.takeIf { it > 0 } ?: post?.topicId?.takeIf { it > 0 } ?: initialDraft?.topicId?.takeIf { it > 0 },
            postId = editingId,
            postNumber = resolvedPostNumber,
            replyToPostNumber = initialDraft?.replyToPostNumber ?: replyToPostNumber,
            replyToUsername = replyToUsername,
            sequence = initialDraft?.sequence?.takeIf { initialDraft.sequenceKnown },
            recipients = initialDraft?.recipients.orEmpty()
        )
        val local = LocalComposerDrafts.get(owner, key)
        val chosenBase = if (
            local != null &&
            initialDraft != null &&
            initialDraft.sequenceKnown &&
            local.sequence != null &&
            (initialDraft.sequence > local.sequence ||
                (initialDraft.sequence == local.sequence && initialDraft.raw.trim() != local.raw.trim()))
        ) {
            LocalComposerDrafts.remove(owner, key)
            seed
        } else {
            local ?: seed
        }
        return chosenBase.let { base ->
            when (action) {
                ComposerAction.REPLY -> {
                    val quote = initialRaw.trimEnd()
                    val mergedRaw = when {
                        quote.isBlank() -> base.raw
                        base.raw.trimEnd().endsWith(quote) -> base.raw.trimEnd() + "\n\n"
                        quote in base.raw -> base.raw
                        base.raw.isBlank() -> initialRaw
                        else -> base.raw.trimEnd('\n') + "\n\n" + initialRaw
                    }
                    val restoreTarget = initialDraft != null || (local != null && base.raw.isNotBlank())
                    val targetNum = if (restoreTarget) base.replyToPostNumber else replyToPostNumber
                    val targetUser = if (restoreTarget) base.replyToUsername else replyToUsername
                    base.copy(raw = mergedRaw, replyToPostNumber = targetNum, replyToUsername = targetUser)
                }
                ComposerAction.EDIT -> base.copy(postNumber = seed.postNumber ?: base.postNumber)
                else -> base
            }
        }
    }

    val initialInstantPair = remember(stateKey) {
        val owner = immediateOwner
        if (owner != null && (action != ComposerAction.EDIT || post?.raw != null)) {
            val initSourceRaw = post?.raw.orEmpty()
            val initDraft = buildHydratedLocalDraft(
                owner = owner,
                sourceRaw = initSourceRaw,
                resolvedPostNumber = post?.postNumber
            )
            val initSession = ComposerDraftSession(
                initDraft,
                initialExistsOnServer = initialDraft?.sequenceKnown == true
            )
            if (initDraft.hasContent && (action != ComposerAction.EDIT || initDraft.raw != initSourceRaw)) {
                initSession.update(initDraft, fromUserEdit = false)
            }
            initDraft to initSession
        } else {
            null
        }
    }

    var draft by remember(stateKey) {
        mutableStateOf(initialInstantPair?.first ?: ComposerDraft("", key, action))
    }
    var editReason by remember(stateKey) { mutableStateOf("") }
    var session by remember(stateKey) {
        mutableStateOf<ComposerDraftSession?>(initialInstantPair?.second)
    }
    var originalRaw by remember(stateKey) {
        mutableStateOf(if (action == ComposerAction.EDIT) post?.raw.orEmpty() else "")
    }
    var originalTitle by remember(stateKey) { mutableStateOf(topicTitle) }
    var originalCategoryId by remember(stateKey) { mutableStateOf<Int?>(initialCategoryId) }
    var originalTags by remember(stateKey) { mutableStateOf(initialTags) }
    var checkingRemoteDraft by remember(stateKey) { mutableStateOf(true) }
    var conflictRemoteDraft by remember(stateKey) { mutableStateOf<CloudDraftItem?>(null) }
    var prepared by remember(stateKey) { mutableStateOf(initialInstantPair != null) }
    var prepareError by remember(stateKey) { mutableStateOf<String?>(null) }
    var prepareRetry by remember(stateKey) { mutableIntStateOf(0) }
    var submitting by remember(stateKey) { mutableStateOf(false) }
    var uploading by remember(stateKey) { mutableStateOf(false) }
    var draftSyncFailed by remember(stateKey) { mutableStateOf(false) }
    var draftSyncErrorMsg by remember(stateKey) { mutableStateOf<String?>(null) }
    var draftSyncBlockedByVerification by remember(stateKey) { mutableStateOf(false) }
    var submitError by remember(stateKey) { mutableStateOf<String?>(null) }
    var pendingReview by remember(stateKey) { mutableStateOf(false) }
    var unconfirmedDraft by remember(stateKey) { mutableStateOf<ComposerDraft?>(null) }
    var confirmResubmit by remember(stateKey) { mutableStateOf(false) }
    var showExit by remember(stateKey) { mutableStateOf(false) }
    var pendingAfterExit by remember(stateKey) { mutableStateOf<(() -> Unit)?>(null) }
    var discardError by remember(stateKey) { mutableStateOf<String?>(null) }
    var clearDraftFailed by remember(stateKey) { mutableStateOf(false) }
    var showCost by remember(stateKey) { mutableStateOf(false) }
    var syncRetry by remember(stateKey) { mutableIntStateOf(0) }
    var tagChoices by remember(stateKey, draft.categoryId) { mutableStateOf(ComposerTagChoices(emptyList())) }
    var accumulatedTagOptions by remember(stateKey, draft.categoryId) { mutableStateOf<List<do_.linux.lindo.core.network.ComposerTagOption>>(emptyList()) }
    var tagIds by remember(stateKey, draft.categoryId) { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var tagQuery by remember(stateKey, draft.categoryId) { mutableStateOf("") }
    var tagsLoading by remember(stateKey, draft.categoryId) { mutableStateOf(action == ComposerAction.NEW_TOPIC || canEditTopicMeta) }
    var tagsError by remember(stateKey, draft.categoryId) { mutableStateOf<String?>(null) }
    var tagRetry by remember(stateKey, draft.categoryId) { mutableIntStateOf(0) }
    var appliedTemplate by remember(stateKey) { mutableStateOf<String?>(null) }
    var bodyEditRevision by remember(stateKey) { mutableIntStateOf(0) }

    var replyContextExpanded by remember(stateKey) { mutableStateOf(false) }
    var viewMode by remember(stateKey) { mutableStateOf(WorkbenchViewMode.SOURCE) }
    var keyboardBeforePreview by remember(stateKey) { mutableStateOf(false) }
    val imeVisible = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
    var activePicker by remember(stateKey) { mutableStateOf(ActiveComposerPicker.NONE) }

    val categoryCatalogVer = LinuxDoRepository.categoryCatalogVersion
    val isEditingTopicOp = action == ComposerAction.EDIT &&
        (draft.postNumber ?: post?.postNumber) == 1 &&
        canEditTopicMeta &&
        (draft.topicId ?: topicId ?: 0) > 0
    val hasTopicMetaControls = action == ComposerAction.NEW_TOPIC || isEditingTopicOp

    val busy = submitting || uploading || pendingReview
    fun isDefaultTemplate(value: ComposerDraft) = action == ComposerAction.NEW_TOPIC &&
        appliedTemplate != null &&
        value.raw.trim() == appliedTemplate!!.trim() &&
        value.title.isBlank() &&
        value.tags.isEmpty()
    fun hasDraftChanges(value: ComposerDraft) = prepared && !isDefaultTemplate(value) &&
        if (action == ComposerAction.EDIT) {
            value.raw != originalRaw || (
                isEditingTopicOp && (
                    value.title.trim() != originalTitle.trim() ||
                        value.categoryId != originalCategoryId ||
                        value.tags != originalTags
                    )
                )
        } else {
            value.hasContent
        }
    val isUntouchedTemplate = isDefaultTemplate(draft)
    val hasChanges = hasDraftChanges(draft)

    val openWebUrl = LocalOpenInAppWebUrl.current
    val netRestoreVer = LocalLinDoNetworkRestoreVersion.current
    var baselineNetRestoreVer by remember(stateKey) { mutableIntStateOf(netRestoreVer) }
    LaunchedEffect(netRestoreVer) {
        if (netRestoreVer == baselineNetRestoreVer) return@LaunchedEffect
        baselineNetRestoreVer = netRestoreVer
        if (prepareError != null && !prepareError.isSiteVerificationError()) {
            prepareRetry++
        }
        if (draftSyncFailed && !draftSyncBlockedByVerification) {
            draftSyncErrorMsg = null
            draftSyncFailed = false
            syncRetry++
        }
        if (tagsError != null && !tagsError.isSiteVerificationError()) {
            tagRetry++
        }
    }

    val siteVerifyVer = do_.linux.lindo.ui.components.LocalSiteVerificationRestoreVersion.current
    var baselineSiteVerifyVer by remember(stateKey) { mutableIntStateOf(siteVerifyVer) }
    LaunchedEffect(siteVerifyVer) {
        if (siteVerifyVer == baselineSiteVerifyVer) return@LaunchedEffect
        baselineSiteVerifyVer = siteVerifyVer
        if (prepareError != null) {
            prepareRetry++
        }
        if (submitError.isVerificationRecoverableError()) {
            submitError = null
        }
        if (discardError.isVerificationRecoverableError()) {
            discardError = null
        }
        if (draftSyncFailed || draftSyncBlockedByVerification) {
            draftSyncBlockedByVerification = false
            draftSyncErrorMsg = null
            draftSyncFailed = false
            syncRetry++
        }
        if (tagsError != null) {
            tagRetry++
        }
    }

    fun update(next: ComposerDraft) {
        if (submitting || !prepared) return
        if (next.raw != draft.raw) bodyEditRevision++
        draft = next.copy(updatedAt = System.currentTimeMillis())
        session?.update(draft, keepLocal = hasDraftChanges(draft))
        if (!draftSyncBlockedByVerification) {
            draftSyncFailed = false
            draftSyncErrorMsg = null
        }
        submitError = null
    }
    fun finishExit() {
        val after = pendingAfterExit
        pendingAfterExit = null
        onDismiss()
        after?.invoke()
    }
    fun exitEditor(after: (() -> Unit)? = null) {
        if (submitting || uploading || pendingReview) return
        keyboard?.hide()
        pendingAfterExit = after
        if (hasDraftChanges(draft)) {
            showExit = true
            return
        }
        val active = session
        if (active == null || (!active.userModifiedInSession && !(action == ComposerAction.EDIT && active.existsOnServer))) {
            finishExit()
            return
        }
        submitting = true
        scope.launch {
            try {
                active.closeClearedDraft()
                finishExit()
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { clearDraftFailed = true }
            finally { submitting = false }
        }
    }
    fun requestClose() {
        if (busy) return
        if (activePicker != ActiveComposerPicker.NONE) {
            activePicker = ActiveComposerPicker.NONE
            return
        }
        if (viewMode == WorkbenchViewMode.PREVIEW) {
            viewMode = WorkbenchViewMode.SOURCE
            return
        }
        exitEditor()
    }

    val latestExternalExitHandler by rememberUpdatedState<(() -> Unit) -> Unit> { proceed ->
        exitEditor(proceed)
    }
    DisposableEffect(exitInterceptor) {
        val currentHandler: (() -> Unit) -> Unit = { proceed -> latestExternalExitHandler(proceed) }
        exitInterceptor?.tryExitHandler = currentHandler
        onDispose {
            if (exitInterceptor?.tryExitHandler === currentHandler) {
                exitInterceptor.tryExitHandler = null
            }
        }
    }

    // 兜底保护：若组件因外部不可抗因素（如会话切换）意外卸载且未走「不保存 / 已发布」，自动补推一次后台云端草稿同步
    val latestHasChangesForDispose by rememberUpdatedState(hasChanges && !checkingRemoteDraft && conflictRemoteDraft == null)
    val latestSessionForDispose by rememberUpdatedState(session)
    DisposableEffect(stateKey) {
        onDispose {
            val s = latestSessionForDispose
            if (latestHasChangesForDispose && s != null && s.userModifiedInSession) {
                s.syncInBackground()
            }
        }
    }

    // 当回复面板已秒开后，若用户再次点击「引用并回复」或切换回复楼层，零阻塞追加引用内容，绝不闪回 Loading！
    var lastAppliedReplySeed by remember(stateKey) { mutableStateOf(replyToPostNumber to initialRaw) }
    LaunchedEffect(replyToPostNumber, initialRaw) {
        val nextSeed = replyToPostNumber to initialRaw
        if (nextSeed == lastAppliedReplySeed) return@LaunchedEffect
        lastAppliedReplySeed = nextSeed
        if (prepared && action == ComposerAction.REPLY) {
            val quote = initialRaw.trimEnd()
            val mergedRaw = when {
                quote.isBlank() -> draft.raw
                draft.raw.trimEnd().endsWith(quote) -> draft.raw.trimEnd() + "\n\n"
                quote in draft.raw -> draft.raw
                draft.raw.isBlank() -> initialRaw
                else -> draft.raw.trimEnd('\n') + "\n\n" + initialRaw
            }
            val updated = draft.copy(
                raw = mergedRaw,
                replyToPostNumber = replyToPostNumber,
                replyToUsername = replyToUsername,
                updatedAt = System.currentTimeMillis()
            )
            draft = updated
            session?.update(updated, fromUserEdit = false)
        }
    }

    LaunchedEffect(stateKey, prepareRetry) {
        checkingRemoteDraft = true
        val alreadyPreparedInstantly = prepared && session != null && prepareError == null
        if (!alreadyPreparedInstantly) {
            prepared = false
        }
        prepareError = null
        try {
            val activeSession: ComposerDraftSession = if (alreadyPreparedInstantly && session != null) {
                session!!
            } else {
                val owner = accountUsername ?: UserApiKeyAuthManager.currentUser?.username
                    ?: LinuxDoRepository.fetchCurrentUserProfile()?.username
                    ?: throw ApiMutationException(LinDoComposerCopy.CANNOT_READ_ACCOUNT_RETRY.text)
                val editingId = post?.id ?: initialDraft?.postId
                val sourcePost = if (action == ComposerAction.EDIT) {
                    post?.takeIf { it.raw != null } ?: editingId?.let { LinuxDoRepository.fetchPostForEditing(it) }
                        ?: throw ApiMutationException(LinDoComposerCopy.CANNOT_READ_RAW_POST_RETRY.text)
                } else null
                originalRaw = sourcePost?.raw ?: ""
                originalTitle = topicTitle
                originalCategoryId = initialCategoryId
                originalTags = initialTags
                val hydratedLocal = buildHydratedLocalDraft(
                    owner = owner,
                    sourceRaw = originalRaw,
                    resolvedPostNumber = post?.postNumber ?: sourcePost?.postNumber
                ).let { d ->
                    if (d.topicId == null && sourcePost?.topicId != null && sourcePost.topicId > 0) {
                        d.copy(topicId = sourcePost.topicId)
                    } else {
                        d
                    }
                }
                draft = hydratedLocal
                val created = ComposerDraftSession(
                    hydratedLocal,
                    initialExistsOnServer = initialDraft?.sequenceKnown == true
                )
                session = created
                prepared = true
                created
            }

            if ((initialDraft == null || !initialDraft.sequenceKnown) &&
                !LinuxDoRepository.isChallengeCooldownActive() &&
                !LinuxDoRepository.isRateLimitedNow()
            ) {
                val remoteConflict = runCatching {
                    activeSession.prepareWithRemote(
                        untouchedBaselineRaw = if (action == ComposerAction.EDIT) originalRaw else appliedTemplate
                    )
                }.getOrNull()
                if (!activeSession.userModifiedInSession && remoteConflict == null && activeSession.existsOnServer) {
                    if (appliedTemplate != null && activeSession.current.raw.trim() != appliedTemplate!!.trim()) {
                        appliedTemplate = null
                    }
                    draft = activeSession.current
                } else if (activeSession.savedSequence != null && draft.sequence != activeSession.savedSequence) {
                    draft = draft.copy(sequence = activeSession.savedSequence)
                }
                conflictRemoteDraft = remoteConflict
            } else {
                conflictRemoteDraft = null
            }
            prepared = true
            val isUntouchedOnOpen = action == ComposerAction.NEW_TOPIC &&
                appliedTemplate != null &&
                draft.raw.trim() == appliedTemplate!!.trim() &&
                draft.title.isBlank() &&
                draft.tags.isEmpty()
            val editMetaChangedOnOpen = action == ComposerAction.EDIT &&
                (draft.postNumber ?: post?.postNumber) == 1 &&
                canEditTopicMeta &&
                (draft.topicId ?: topicId ?: 0) > 0 &&
                (draft.title.trim() != originalTitle.trim() ||
                    draft.categoryId != originalCategoryId ||
                    draft.tags != originalTags)
            if (
                conflictRemoteDraft == null &&
                !isUntouchedOnOpen &&
                draft.hasContent &&
                !activeSession.userModifiedInSession &&
                (action != ComposerAction.EDIT || draft.raw != originalRaw || editMetaChangedOnOpen)
            ) {
                activeSession.update(draft, fromUserEdit = false)
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) {
            if (!prepared) {
                prepareError = error.message ?: LinDoComposerCopy.CANNOT_OPEN_COMPOSER_RETRY.text
            }
        } finally {
            checkingRemoteDraft = false
        }
    }

    LaunchedEffect(prepared, draft.categoryId, categoryCatalogVer) {
        if (!prepared || action != ComposerAction.NEW_TOPIC) return@LaunchedEffect
        if (LinuxDoRepository.findCategoryById(draft.categoryId) == null) {
            val fallback = LinuxDoRepository.categories.firstOrNull {
                it.id > 0 && (it.isVerifiedFromServer || !it.readRestricted)
            } ?: LinuxDoRepository.categories.firstOrNull()
            if (fallback != null && draft.categoryId != fallback.id) {
                draft = draft.copy(categoryId = fallback.id)
                if (draft.hasContent && !isUntouchedTemplate && conflictRemoteDraft == null) {
                    session?.update(draft)
                }
            }
        }
    }

    // 后台云端草稿同步：本机草稿已实时加密落盘（每次按键零网络请求），云端同步退避至停笔 8s 后静默执行；
    // 即使遇到 VPN 抖动或 Cloudflare 拦截也严禁阻断编辑器「发送」按钮或主动弹出验证页（仅在实际点击发送被拦截时才提示验证）！
    LaunchedEffect(draft, prepared, syncRetry, checkingRemoteDraft, conflictRemoteDraft, draftSyncBlockedByVerification) {
        if (checkingRemoteDraft || !prepared || !hasChanges || isUntouchedTemplate || conflictRemoteDraft != null || draftSyncBlockedByVerification) return@LaunchedEffect
        if (draft.raw.trim().length < 5) return@LaunchedEffect
        delay(8_000L)
        if (!hasChanges || isUntouchedTemplate || conflictRemoteDraft != null || draftSyncBlockedByVerification) return@LaunchedEffect
        if (LinuxDoRepository.isChallengeCooldownActive() || LinuxDoRepository.isRateLimitedNow()) return@LaunchedEffect
        try {
            val ok = session?.sync() == true
            draftSyncFailed = !ok
            if (ok) {
                draftSyncBlockedByVerification = false
                draftSyncErrorMsg = null
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) {
            draftSyncFailed = true
            val needsSiteVerify = (error is ApiReadException && error.kind == ApiFailureKind.Verification) ||
                error.message.isSiteVerificationError()
            draftSyncBlockedByVerification = needsSiteVerify
            draftSyncErrorMsg = null
        }
    }

    val requiredGroupSelectedTagsKey = if (tagChoices.requiredGroup != null) draft.tags else emptyList()
    LaunchedEffect(draft.categoryId, requiredGroupSelectedTagsKey, tagQuery, tagRetry, prepared, hasTopicMetaControls) {
        if (!prepared || !hasTopicMetaControls) return@LaunchedEffect
        val hadExistingOptions = accumulatedTagOptions.isNotEmpty()
        if (!hadExistingOptions) {
            tagsLoading = true
        }
        tagsError = null
        try {
            val cleanQuery = tagQuery.trim()
            if (cleanQuery.isNotEmpty()) delay(220)
            val selected = draft.tags.associateWith { tagIds[it] }
            val fetched = kotlinx.coroutines.withTimeoutOrNull(6_500L) {
                LinuxDoRepository.fetchCategoryAllowedTags(draft.categoryId ?: initialCategoryId, cleanQuery, selected)
            } ?: throw ApiMutationException(LinDoComposerCopy.TAGS_TEMP_UNAVAILABLE.text)
            val mergedMap = linkedMapOf<String, do_.linux.lindo.core.network.ComposerTagOption>()
            accumulatedTagOptions.forEach { mergedMap[it.name] = it }
            fetched.options.forEach { mergedMap[it.name] = it }
            val mergedOptions = mergedMap.values.toList()
            accumulatedTagOptions = mergedOptions
            val displayOptions = if (cleanQuery.isEmpty()) {
                mergedOptions
            } else {
                val queryMap = linkedMapOf<String, do_.linux.lindo.core.network.ComposerTagOption>()
                fetched.options.forEach { queryMap[it.name] = it }
                mergedOptions.forEach { opt ->
                    if (opt.name.contains(cleanQuery, ignoreCase = true) && !queryMap.containsKey(opt.name)) {
                        queryMap[opt.name] = opt
                    }
                }
                queryMap.values.toList()
            }
            tagChoices = fetched.copy(options = displayOptions)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) {
            if (!hadExistingOptions) {
                tagsError = error.message ?: LinDoComposerCopy.TAGS_LOAD_FAILED.text
            }
        }
        finally { tagsLoading = false }
    }

    LaunchedEffect(draft.categoryId, prepared) {
        if (!prepared || action != ComposerAction.NEW_TOPIC) return@LaunchedEffect
        val category = draft.categoryId ?: return@LaunchedEffect
        val canReplaceWithTemplate = draft.raw.isBlank() || (appliedTemplate != null && draft.raw.trim() == appliedTemplate!!.trim())
        if (!canReplaceWithTemplate) return@LaunchedEffect
        val beforeLookup = bodyEditRevision
        val template = runCatching { LinuxDoRepository.fetchCategoryTopicTemplate(category) }.getOrNull().orEmpty()
        if (draft.categoryId == category && bodyEditRevision == beforeLookup && (draft.raw.isBlank() || (appliedTemplate != null && draft.raw.trim() == appliedTemplate!!.trim()))) {
            appliedTemplate = template.takeIf { it.isNotBlank() }
            draft = draft.copy(raw = template, updatedAt = System.currentTimeMillis())
        }
    }

    var submitAttempted by remember { mutableStateOf(false) }
    val titleFocusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    val bodyFocusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(draft.categoryId) {
        submitAttempted = false
    }

    val titleTrimmed = draft.title.trim()
    val titleRemaining = LinuxDoSiteRules.MIN_TOPIC_TITLE_LENGTH - titleTrimmed.length
    val validateTitle = action == ComposerAction.NEW_TOPIC || (isEditingTopicOp && titleTrimmed != originalTitle.trim())
    val validateTags = action == ComposerAction.NEW_TOPIC || (isEditingTopicOp && (
        draft.categoryId != originalCategoryId || draft.tags != originalTags
    ))
    val titleValidation = when {
        !prepared || !validateTitle -> null
        titleTrimmed.isEmpty() -> LinDoComposerCopy.REQUIRED_TITLE_HINT.text
        titleRemaining > 0 -> LinDoComposerCopy.TITLE_CHARS_REMAINING.format(titleRemaining)
        else -> null
    }
    val rawTrimmed = draft.raw.trim()
    val bodyRemaining = LinuxDoSiteRules.MIN_POST_RAW_LENGTH - rawTrimmed.length
    val bodyValidation = when {
        !prepared || (action == ComposerAction.EDIT && draft.raw == originalRaw) -> null
        rawTrimmed.isEmpty() -> if (action == ComposerAction.REPLY) {
            LinDoComposerCopy.REQUIRED_REPLY_HINT.text
        } else {
            LinDoComposerCopy.REQUIRED_BODY_HINT.text
        }
        bodyRemaining > 0 -> LinDoComposerCopy.BODY_CHARS_REMAINING.format(bodyRemaining)
        else -> null
    }
    val focusBodyInitially = remember(prepared) { !hasTopicMetaControls || draft.title.isNotBlank() }
    val tagValidationOk = !validateTags || (
        !tagsLoading &&
            tagChoices.requiredGroup == null &&
            tagChoices.forbiddenMessage == null
        )
    val needsVerification = submitError.isSiteVerificationError()
    val canClickSubmit = prepared && conflictRemoteDraft == null && !busy && !needsVerification && !PlatformSessionRecovery.verifying &&
        !(validateTags && tagsLoading) &&
        (action != ComposerAction.EDIT || hasChanges)
    val canSubmit = canClickSubmit && titleValidation == null && bodyValidation == null && tagValidationOk

    fun submit(allowResubmit: Boolean = false) {
        if (!canSubmit || submitting) return
        val previous = unconfirmedDraft
        if (!allowResubmit && previous != null && previous.raw == draft.raw && previous.title == draft.title &&
            previous.categoryId == draft.categoryId && previous.tags == draft.tags
        ) {
            confirmResubmit = true
            return
        }
        submitting = true
        submitError = null
        val snapshot = draft
        scope.launch {
            try {
                val result = session?.publish {
                    when (action) {
                        ComposerAction.NEW_TOPIC -> when (val submission = LinuxDoRepository.createTopic(
                            snapshot.title, snapshot.raw, snapshot.categoryId ?: initialCategoryId, snapshot.tags, snapshot.key
                        )) {
                            is PostSubmission.Published -> PostSubmission.Published(
                                ComposerPublished(
                                    topicId = submission.value,
                                    title = snapshot.title.trim(),
                                    updatedCategoryId = snapshot.categoryId ?: initialCategoryId,
                                    updatedTags = snapshot.tags
                                )
                            )
                            PostSubmission.PendingReview -> PostSubmission.PendingReview
                        }
                        ComposerAction.REPLY -> when (val submission = LinuxDoRepository.createPost(
                            snapshot.topicId ?: throw ApiMutationException(LinDoComposerCopy.TOPIC_META_INCOMPLETE.text),
                            snapshot.raw, snapshot.replyToPostNumber, snapshot.key
                        )) {
                            is PostSubmission.Published -> PostSubmission.Published(
                                ComposerPublished(
                                    topicId = snapshot.topicId,
                                    post = submission.value.copy(raw = snapshot.raw)
                                )
                            )
                            PostSubmission.PendingReview -> PostSubmission.PendingReview
                        }
                        ComposerAction.EDIT -> {
                            val resolvedTopicId = snapshot.topicId ?: topicId
                            val editingOp = isEditingTopicOp && (resolvedTopicId ?: 0) > 0
                            val metaChanged = editingOp && (
                                snapshot.title.trim() != originalTitle.trim() ||
                                    snapshot.categoryId != originalCategoryId ||
                                    snapshot.tags != originalTags
                                )
                            if (metaChanged) {
                                val metaOk = LinuxDoRepository.updateTopicMetadata(
                                    resolvedTopicId!!,
                                    snapshot.title.trim(),
                                    snapshot.categoryId,
                                    snapshot.tags
                                )
                                if (!metaOk) {
                                    throw ApiMutationException(LinDoComposerCopy.TOPIC_META_UPDATE_FAILED.text)
                                }
                                originalTitle = snapshot.title.trim()
                                originalCategoryId = snapshot.categoryId
                                originalTags = snapshot.tags
                            }
                            if (!editingOp || snapshot.raw != originalRaw) {
                                val updatedPost = LinuxDoRepository.updatePost(
                                    snapshot.postId ?: throw ApiMutationException(LinDoComposerCopy.POST_META_INCOMPLETE.text),
                                    snapshot.raw,
                                    editReason = editReason.trim()
                                ) ?: throw PostSubmissionUnconfirmed()
                                PostSubmission.Published(
                                    ComposerPublished(
                                        topicId = resolvedTopicId,
                                        title = if (editingOp) snapshot.title.trim() else null,
                                        post = updatedPost.copy(raw = snapshot.raw, topicId = resolvedTopicId ?: 0),
                                        updatedCategoryId = if (editingOp) snapshot.categoryId else null,
                                        updatedTags = if (editingOp) snapshot.tags else null
                                    )
                                )
                            } else {
                                PostSubmission.Published(
                                    ComposerPublished(
                                        topicId = resolvedTopicId,
                                        title = snapshot.title.trim(),
                                        post = post,
                                        updatedCategoryId = snapshot.categoryId,
                                        updatedTags = snapshot.tags
                                    )
                                )
                            }
                        }
                    }
                }
                when (result) {
                    is PostSubmission.Published -> onPublished(result.value)
                    PostSubmission.PendingReview -> { keyboard?.hide(); pendingReview = true }
                    null -> throw PostSubmissionUnconfirmed()
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                if (error is PostSubmissionUnconfirmed) unconfirmedDraft = snapshot
                val errMsg = error.message ?: LinDoComposerCopy.SUBMIT_FAILED_KEPT.text
                submitError = errMsg
                if (errMsg.isSiteVerificationError()) {
                    focusManager.clearFocus(force = true)
                    keyboard?.hide()
                    if (!NetworkRecoveryPolicy.enabled && openWebUrl != null && !PlatformSessionRecovery.verifying) {
                        openWebUrl.invoke("https://linux.do/challenge#lindo-verify")
                    }
                }
            }
            finally { submitting = false }
        }
    }

    val actionLabel = when (action) {
        ComposerAction.NEW_TOPIC -> LinDoCommonCopy.PUBLISH.text
        ComposerAction.REPLY -> LinDoCommonCopy.SEND.text
        ComposerAction.EDIT -> LinDoCommonCopy.SAVE.text
    }

    fun handleSubmitClick() {
        if (!canClickSubmit || submitting) return
        if (hasTopicMetaControls && tagsLoading) return
        val missingTitle = hasTopicMetaControls && titleValidation != null
        val missingTag = hasTopicMetaControls && !tagValidationOk
        val missingBody = bodyValidation != null
        if (missingTitle || missingTag || missingBody) {
            submitAttempted = true
            if (viewMode == WorkbenchViewMode.PREVIEW) {
                viewMode = WorkbenchViewMode.SOURCE
            }
            when {
                missingTitle -> runCatching { titleFocusRequester.requestFocus() }
                missingTag -> {
                    keyboard?.hide()
                    activePicker = ActiveComposerPicker.TAG
                }
                missingBody -> runCatching { bodyFocusRequester.requestFocus() }
            }
            return
        }
        if (action == ComposerAction.NEW_TOPIC && LinuxDoSiteRules.requiresTopicCostConfirmation(draft.tags)) {
            showCost = true
        } else {
            submit()
        }
    }

    @Composable
    fun renderSubmitPillButton(prominent: Boolean = false) {
        val active = canClickSubmit && !submitting
        val pillBg = if (active || submitting) palette.publishBtnBg else palette.subtleSurface
        val pillFg = if (active || submitting) palette.publishBtnContent else palette.inkTertiary.copy(alpha = 0.55f)
        val semanticsLabel = if (submitting) LinDoCommonCopy.SUBMITTING.text else actionLabel
        Row(
            modifier = Modifier
                .height(if (prominent) 38.dp else 34.dp)
                .clip(CircleShape)
                .background(pillBg)
                .then(if (active) Modifier.pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand) else Modifier)
                .semantics(mergeDescendants = true) {
                    contentDescription = semanticsLabel
                }
                .clickable(enabled = canClickSubmit, onClick = ::handleSubmitClick)
                .padding(horizontal = if (prominent) 16.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (submitting) {
                LinDoMascot(state = LinDoMascotState.Loading, compact = true, size = 16.dp)
            } else {
                Icon(
                    imageVector = if (action == ComposerAction.EDIT) LinDoIcons.Check else LinDoIcons.Send,
                    contentDescription = null,
                    tint = pillFg,
                    modifier = Modifier.size(14.5.dp)
                )
            }
            Text(
                text = if (submitting) LinDoCommonCopy.SUBMITTING.text else actionLabel,
                color = pillFg,
                fontSize = if (prominent) 13.5.sp else 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }

    LinDoFullScreenPage(
        onBack = ::requestClose,
        containerColor = palette.cardSurface
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            val headerTitle = when {
                action == ComposerAction.NEW_TOPIC -> LinDoComposerCopy.HEADER_NEW_TOPIC.text
                isEditingTopicOp -> LinDoComposerCopy.HEADER_EDIT_TOPIC.text
                action == ComposerAction.EDIT -> draft.postNumber?.takeIf { it > 1 }
                    ?.let { LinDoComposerCopy.HEADER_EDIT_REPLY_FLOOR.format(it) } ?: LinDoComposerCopy.HEADER_EDIT_POST.text
                else -> if (draft.replyToPostNumber == null) LinDoComposerCopy.HEADER_REPLY_TOPIC.text else LinDoComposerCopy.HEADER_REPLY.text
            }
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(end = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(enabled = !busy, onClick = ::requestClose) {
                    Icon(LinDoIcons.ArrowLeft, LinDoCommonCopy.BACK.text, tint = palette.inkPrimary, modifier = Modifier.size(20.dp))
                }
                Text(
                    headerTitle, color = palette.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                )
                if (prepared && prepareError == null) {
                    if (draftSyncFailed && !draftSyncBlockedByVerification) {
                        Text(
                            text = "Thử đồng bộ lại bản nháp",
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(CircleShape)
                                .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
                                .clickable(enabled = !busy) {
                                    draftSyncFailed = false
                                    draftSyncErrorMsg = null
                                    syncRetry++
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    } else if (hasChanges) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(palette.brandGold)
                            )
                            Text(
                                text = if (action == ComposerAction.EDIT) "Có thay đổi chưa lưu" else "Đã lưu tạm bản nháp",
                                color = palette.inkTertiary,
                                fontSize = 11.5.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = palette.hairline, thickness = 0.5.dp)

            when {
                prepareError != null -> {
                    val prepNeedsVerify = prepareError.isSiteVerificationError() && openWebUrl != null
                    Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        LinDoLoadFailure(
                            message = prepareError!!,
                            onRetry = {
                                if (prepNeedsVerify) {
                                    openWebUrl?.invoke("https://linux.do/")
                                } else {
                                    prepareRetry++
                                }
                            }
                        )
                    }
                }
                !prepared -> {
                    Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        LinDoLoadingIndicator(label = LinDoCommonCopy.LOADING.text)
                    }
                }
                else -> {
                    if (action == ComposerAction.REPLY) {
                        val floor = draft.replyToPostNumber
                        val sameFloor = floor == replyToPostNumber
                        if (!sameFloor && initialDraft == null) {
                            TextButton(enabled = !busy, onClick = {
                                draft = draft.copy(replyToPostNumber = replyToPostNumber, replyToUsername = replyToUsername)
                                session?.update(draft)
                            }) {
                                Text(replyToPostNumber?.let { "将当前草稿改为回复第 ${it} 楼" } ?: "将当前草稿改为回复话题")
                            }
                        }
                        val name = replyToDisplayName?.takeIf { sameFloor && it.isNotBlank() }
                            ?: draft.replyToUsername?.takeIf { it.isNotBlank() }
                        val snippet = if (floor == null) topicTitle else replyToContentSnippet.takeIf { sameFloor }.orEmpty()
                        if (floor != null || snippet.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp))
                                        .background(palette.subtleSurface)
                                        .then(
                                            if (snippet.isNotBlank()) {
                                                Modifier
                                                    .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
                                                    .clickable { replyContextExpanded = !replyContextExpanded }
                                            } else {
                                                Modifier
                                            }
                                        ),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Spacer(
                                        Modifier.align(Alignment.Top)
                                            .padding(top = 9.dp)
                                            .size(width = 2.dp, height = 24.dp)
                                            .background(palette.brandGold)
                                    )
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(horizontal = 11.dp, vertical = 9.dp),
                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            if (name != null) {
                                                GoogleAccountRingAvatar(
                                                    letter = name,
                                                    username = draft.replyToUsername ?: name,
                                                    avatarUrl = replyToAvatarUrl.takeIf { sameFloor },
                                                    animatedAvatar = replyToAnimatedAvatar.takeIf { sameFloor },
                                                    avatarSize = 19.dp,
                                                    strokeWidth = 0.dp
                                                )
                                            }
                                            Text(
                                                text = when {
                                                    floor != null && name != null -> LinDoReaderCopy.REPLY_TARGET_USER_FLOOR.format(name, floor)
                                                    floor == 1 -> LinDoComposerCopy.REPLY_OP.text
                                                    floor != null -> LinDoComposerCopy.REPLY_FLOOR_NUMBER.format(floor)
                                                    name != null -> "${LinDoComposerCopy.HEADER_REPLY_TOPIC.text} · $name"
                                                    else -> LinDoComposerCopy.HEADER_REPLY_TOPIC.text
                                                },
                                                color = palette.inkSecondary,
                                                fontWeight = FontWeight.Medium,
                                                fontSize = 12.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (snippet.isNotBlank()) {
                                                Icon(
                                                    imageVector = if (replyContextExpanded) LinDoIcons.ChevronUp else LinDoIcons.ChevronDown,
                                                    contentDescription = if (replyContextExpanded) LinDoComposerCopy.COLLAPSE_ORIGINAL_DESC.text else LinDoComposerCopy.EXPAND_ORIGINAL_DESC.text,
                                                    tint = palette.inkTertiary,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                        if (snippet.isNotBlank()) {
                                            Text(
                                                text = snippet,
                                                color = palette.inkPrimary.copy(alpha = 0.84f),
                                                fontSize = 13.sp,
                                                lineHeight = 19.sp,
                                                maxLines = if (replyContextExpanded) 6 else 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(start = if (name != null) 25.dp else 0.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            HorizontalDivider(color = palette.hairline, thickness = 0.5.dp)
                        }
                    }

                    if (hasTopicMetaControls) {
                        val activeCat = remember(draft.categoryId, categoryCatalogVer) {
                            LinuxDoRepository.findCategoryById(draft.categoryId)
                                ?: LinuxDoRepository.categories.firstOrNull {
                                    it.id > 0 && (it.isVerifiedFromServer || !it.readRestricted)
                                }
                                ?: LinuxDoRepository.categories.firstOrNull()
                        }
                        val catFallbackColor = remember(activeCat?.colorHex) {
                            LinuxDoSiteRules.parseHexColor(activeCat?.colorHex ?: "0E76BD")
                        }
                        val (catIcon, catColor, isCatRestricted) = remember(
                            activeCat?.id,
                            activeCat?.name,
                            activeCat?.icon,
                            activeCat?.readRestricted,
                            catFallbackColor
                        ) {
                            if (activeCat != null) {
                                resolveOfficialCategoryVisual(
                                    categoryName = activeCat.name,
                                    fallbackColor = catFallbackColor,
                                    iconNameOverride = activeCat.icon,
                                    restrictedOverride = activeCat.readRestricted
                                )
                            } else {
                                Triple(LinDoIcons.FaCode, catFallbackColor, false)
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // 1. 版块类别抽屉触发器（无底色无边框，与版块图标体系严格一致）
                            Row(
                                modifier = Modifier
                                    .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
                                    .clickable(enabled = !busy) {
                                        keyboard?.hide()
                                        activePicker = ActiveComposerPicker.CATEGORY
                                    }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = catIcon,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = catColor
                                )
                                if (isCatRestricted) {
                                    Icon(
                                        imageVector = LinDoIcons.FaLock,
                                        contentDescription = LinDoFeedCopy.RESTRICTED_CATEGORY_DESC.text,
                                        modifier = Modifier.size(11.dp),
                                        tint = palette.inkSecondary
                                    )
                                }
                                Text(
                                    text = activeCat?.displayName ?: LinDoComposerCopy.SELECT_CATEGORY.text,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.inkPrimary
                                )
                                Icon(
                                    imageVector = LinDoIcons.ChevronDown,
                                    contentDescription = LinDoComposerCopy.OPEN_CATEGORY_DRAWER_DESC.text,
                                    modifier = Modifier.size(13.dp),
                                    tint = palette.inkSecondary
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .width(0.5.dp)
                                    .height(15.dp)
                                    .background(palette.hairline)
                            )

                            // 2. 已选标签（无底色无边框，使用官方标签图标，点击可快速移除）
                            draft.tags.forEach { tag ->
                                val tagVisual = remember(tag) { resolveOfficialTagVisual(tag) }
                                Row(
                                    modifier = Modifier
                                        .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
                                        .clickable(enabled = !busy) {
                                            update(draft.copy(tags = draft.tags - tag))
                                        }
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (tagVisual != null) {
                                        Icon(
                                            imageVector = tagVisual.first,
                                            contentDescription = null,
                                            modifier = Modifier.size(12.dp),
                                            tint = tagVisual.second
                                        )
                                    } else {
                                        Icon(
                                            imageVector = LinDoIcons.FaTag,
                                            contentDescription = null,
                                            modifier = Modifier.size(10.5.dp),
                                            tint = palette.brandGold
                                        )
                                    }
                                    Text(
                                        text = tag,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = palette.inkPrimary
                                    )
                                    Icon(
                                        imageVector = LinDoIcons.Close,
                                        contentDescription = LinDoComposerCopy.REMOVE_TAG_DESC.text,
                                        modifier = Modifier.size(11.5.dp),
                                        tint = palette.inkTertiary
                                    )
                                }
                            }

                            // 3. 标签抽屉触发器（仅在提交校验未满足必选标签时高亮该控件本身，绝不独占一行预展示）
                            val tagRequiredErrorMsg = if (submitAttempted && !tagsLoading) {
                                tagChoices.forbiddenMessage
                                    ?: tagChoices.requiredGroup?.let { LinDoComposerCopy.REQUIRED_TAG_GROUP_HINT.format(it) }
                            } else null
                            val tagHighlightActive = tagRequiredErrorMsg != null
                            val tagHighlightColor = MaterialTheme.colorScheme.error
                            val tagChipShape = RoundedCornerShape(7.dp)
                            Row(
                                modifier = Modifier
                                    .then(
                                        if (tagHighlightActive) {
                                            Modifier
                                                .background(tagHighlightColor.copy(alpha = 0.11f), tagChipShape)
                                                .border(0.8.dp, tagHighlightColor.copy(alpha = 0.68f), tagChipShape)
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
                                    .clickable(enabled = !busy) {
                                        keyboard?.hide()
                                        if (tagsError != null) tagRetry++
                                        activePicker = ActiveComposerPicker.TAG
                                    }
                                    .padding(horizontal = if (tagHighlightActive) 8.dp else 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = LinDoIcons.Plus,
                                    contentDescription = LinDoComposerCopy.OPEN_TAG_DRAWER_DESC.text,
                                    modifier = Modifier.size(13.dp),
                                    tint = if (tagHighlightActive) tagHighlightColor else palette.inkSecondary
                                )
                                Text(
                                    text = tagRequiredErrorMsg
                                        ?: if (draft.tags.isEmpty()) LinDoComposerCopy.SELECT_TAGS.text
                                        else LinDoComposerCopy.MANAGE_TAGS_COUNT.format(draft.tags.size, COMPOSER_TAG_LIMIT),
                                    fontSize = 13.sp,
                                    fontWeight = if (tagHighlightActive) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (tagHighlightActive) tagHighlightColor else palette.inkSecondary,
                                    maxLines = 1
                                )
                            }
                        }

                        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)

                        when (activePicker) {
                            ActiveComposerPicker.NONE -> Unit
                            ActiveComposerPicker.CATEGORY -> ComposerCategoryPicker(
                                categories = LinuxDoRepository.categories,
                                selectedId = activeCat?.id,
                                enabled = !busy,
                                onSelect = { category ->
                                    if (draft.categoryId != category.id) {
                                        val next = draft.copy(categoryId = category.id, tags = emptyList())
                                        if (isUntouchedTemplate) draft = next.copy(updatedAt = System.currentTimeMillis())
                                        else update(next)
                                    }
                                    activePicker = ActiveComposerPicker.NONE
                                },
                                onFocusSelectParent = { category ->
                                    if (draft.categoryId != category.id) {
                                        val next = draft.copy(categoryId = category.id, tags = emptyList())
                                        if (isUntouchedTemplate) draft = next.copy(updatedAt = System.currentTimeMillis())
                                        else update(next)
                                    }
                                },
                                onDismiss = { activePicker = ActiveComposerPicker.NONE }
                            )
                            ActiveComposerPicker.TAG -> ComposerTagPicker(
                                query = tagQuery,
                                onQueryChange = { tagQuery = it },
                                selected = draft.tags,
                                choices = tagChoices,
                                limit = COMPOSER_TAG_LIMIT,
                                canCreateTag = LinuxDoRepository.canCreateTag,
                                loading = tagsLoading,
                                error = tagsError,
                                enabled = !busy,
                                imeVisible = imeVisible,
                                onToggle = { option ->
                                    if (option.name in draft.tags) {
                                        update(draft.copy(tags = draft.tags - option.name))
                                    } else if (draft.tags.size < COMPOSER_TAG_LIMIT && !option.disabled) {
                                        option.id?.let { tagIds = tagIds + (option.name to it) }
                                        update(draft.copy(tags = draft.tags + option.name))
                                    }
                                },
                                onRetry = { tagRetry++ },
                                onDismiss = { keyboard?.hide(); tagQuery = ""; activePicker = ActiveComposerPicker.NONE }
                            )
                        }

                        // 无边框大字号话题标题输入栏（仅在点击提交且不满足条件时高亮底边与右侧内联提示，不插入额外行）
                        val showTitleError = submitAttempted && titleValidation != null
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                        ) {
                            ComposerTextInput(
                                value = draft.title,
                                onChange = { update(draft.copy(title = it)) },
                                placeholder = LinDoComposerCopy.TOPIC_TITLE_PLACEHOLDER.text,
                                enabled = !busy,
                                title = true,
                                autofocus = !focusBodyInitially,
                                focusRequester = titleFocusRequester,
                                errorHint = if (showTitleError) titleValidation else null
                            )
                        }
                        HorizontalDivider(
                            color = if (showTitleError) MaterialTheme.colorScheme.error.copy(alpha = 0.72f) else palette.hairline,
                            thickness = if (showTitleError) 0.9.dp else 0.5.dp
                        )
                    }

                    conflictRemoteDraft?.let { remote ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(palette.subtleSurface)
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (action == ComposerAction.REPLY && draft.replyToPostNumber != remote.replyToPostNumber) {
                                    remote.replyToPostNumber?.let { "云端草稿回复第 ${it} 楼" } ?: "云端草稿回复整个话题"
                                } else LinDoComposerCopy.CLOUD_CONFLICT_DETECTED.text,
                                modifier = Modifier.weight(1f),
                                color = palette.inkPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            TextButton(
                                enabled = !busy,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                onClick = {
                                    session?.let { active ->
                                        draft = active.acceptRemoteDraft(remote)
                                    }
                                    conflictRemoteDraft = null
                                }
                            ) {
                                Text(LinDoComposerCopy.USE_CLOUD_DRAFT.text, color = palette.activeChipText, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                            TextButton(
                                enabled = !busy,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                onClick = {
                                    session?.let { active ->
                                        active.update(draft)
                                        draft = active.keepLocalOverRemote(remote.sequence)
                                    }
                                    conflictRemoteDraft = null
                                }
                            ) {
                                Text(LinDoComposerCopy.KEEP_LOCAL_DRAFT.text, color = palette.inkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                        HorizontalDivider(color = palette.hairline, thickness = 0.5.dp)
                    }

                    if (needsVerification && openWebUrl != null) {
                        VerificationInlineStatus(
                            onVerify = { openWebUrl.invoke("https://linux.do/") },
                            modifier = Modifier.padding(horizontal = 14.dp)
                        )
                    }
                    if (submitError != null && !submitError.isSiteVerificationError()) {
                        Box(modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                            LinDoFeedbackRow(submitError!!, LinDoMascotState.NetworkError)
                        }
                    }

                    if (action == ComposerAction.EDIT) {
                        androidx.compose.foundation.text.BasicTextField(
                            value = editReason,
                            onValueChange = { if (it.length <= 120) editReason = it },
                            enabled = !submitting,
                            singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(
                                color = palette.inkPrimary,
                                fontSize = 12.5.sp
                            ),
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(palette.brandGold),
                            decorationBox = { inner ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = platformCopy("编辑原因：", "Lý do chỉnh sửa: "),
                                        color = palette.inkTertiary,
                                        fontSize = 12.sp
                                    )
                                    Box(Modifier.weight(1f)) {
                                        if (editReason.isEmpty()) {
                                            Text(
                                                text = platformCopy("选填（例如：修正错别字 / 补充配置说明）", "Không bắt buộc (ví dụ: sửa lỗi chính tả hoặc bổ sung hướng dẫn cấu hình)"),
                                                color = palette.inkTertiary.copy(alpha = 0.7f),
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        inner()
                                    }
                                }
                            }
                        )
                        HorizontalDivider(color = palette.hairline, thickness = 0.5.dp)
                    }

                    // ==================== 4. 弹性全高创作画布 + 底部一体化键盘吸附操作栏（方案 A） ====================
                    val showBodyError = submitAttempted && bodyValidation != null
                    val floor = draft.replyToPostNumber
                    val target = if (action == ComposerAction.EDIT) post else topicDetail?.posts?.find { it.postNumber == floor }
                    LinDoMarkdownWorkbench(
                        forumContext = ForumComposerContext(
                            detail = topicDetail, topicId = topicId, topicTitle = topicTitle,
                            quoteFloor = if (action == ComposerAction.REPLY && topicId != null) floor ?: 1 else null,
                            replyUsername = target?.username ?: draft.replyToUsername?.takeIf { floor != null },
                            replyName = target?.displayName ?: replyToDisplayName?.takeIf { floor != null && floor == replyToPostNumber },
                            firstPost = action == ComposerAction.NEW_TOPIC || (action == ComposerAction.EDIT && (draft.postNumber ?: post?.postNumber) == 1)
                        ),
                        onTemplateTitle = { if (action == ComposerAction.NEW_TOPIC && draft.title.isBlank()) update(draft.copy(title = it)) },
                        rawValue = draft.raw,
                        onRawValueChange = { update(draft.copy(raw = it)) },
                        placeholder = when (action) {
                            ComposerAction.NEW_TOPIC -> LinDoComposerCopy.PLACEHOLDER_WRITE_BODY.text
                            ComposerAction.EDIT -> LinDoComposerCopy.PLACEHOLDER_EDIT_BODY.text
                            ComposerAction.REPLY -> LinDoComposerCopy.PLACEHOLDER_WRITE_REPLY.text
                        },
                        enabled = !submitting,
                        autofocus = focusBodyInitially,
                        onUploadingChange = { uploading = it },
                        externalViewMode = viewMode,
                        restoreKeyboardFromPreview = keyboardBeforePreview,
                        validationHint = if (showBodyError) bodyValidation else null,
                        validationError = showBodyError,
                        externalFocusRequester = bodyFocusRequester,
                        fillAvailableHeight = true,
                        dockAtBottom = true,
                        bottomDockTrailingActions = {
                            Box(
                                modifier = Modifier
                                    .width(38.dp)
                                    .height(40.dp)
                                    .then(if (!busy) Modifier.pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand) else Modifier)
                                    .clickable(enabled = !busy) {
                                        keyboardBeforePreview = imeVisible
                                        keyboard?.hide()
                                        viewMode = WorkbenchViewMode.PREVIEW
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = LinDoIcons.Eye,
                                    contentDescription = LinDoCommonCopy.PREVIEW.text,
                                    tint = if (!busy) palette.inkSecondary else palette.inkTertiary.copy(alpha = 0.4f),
                                    modifier = Modifier.size(18.5.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            renderSubmitPillButton(prominent = false)
                        },
                        previewBottomDockBar = {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 54.dp)
                                    .background(palette.cardSurface)
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier
                                        .height(36.dp)
                                        .clip(CircleShape)
                                        .background(palette.subtleSurface)
                                        .border(0.6.dp, palette.hairline, CircleShape)
                                        .then(if (!busy) Modifier.pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand) else Modifier)
                                        .semantics(mergeDescendants = true) {
                                            contentDescription = LinDoCommonCopy.CONTINUE_EDIT.text
                                        }
                                        .clickable(enabled = !busy) {
                                            viewMode = WorkbenchViewMode.SOURCE
                                        }
                                        .padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = LinDoIcons.Edit,
                                        contentDescription = null,
                                        tint = palette.inkPrimary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = LinDoCommonCopy.CONTINUE_EDIT.text,
                                        color = palette.inkPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                                renderSubmitPillButton(prominent = true)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    if (pendingReview && !do_.linux.lindo.ui.components.LocalIsWebModalActive.current) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { LinDoScaledPopupContent { LinDoDialogTitle(LinDoComposerCopy.SUBMITTED_FOR_REVIEW.text) } },
            text = {
                LinDoScaledPopupContent {
                    Text(
                        text = LinDoComposerCopy.SUBMITTED_FOR_REVIEW_DETAIL.text,
                        color = palette.inkSecondary,
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp
                    )
                }
            },
            dismissButton = if (onOpenPendingReview != null) {
                {
                    LinDoScaledPopupContent {
                        TextButton(onClick = onDismiss) { Text(LinDoCommonCopy.DONE.text, color = palette.inkSecondary) }
                    }
                }
            } else null,
            confirmButton = {
                LinDoScaledPopupContent {
                    if (onOpenPendingReview != null) {
                        TextButton(onClick = {
                            onDismiss()
                            onOpenPendingReview()
                        }) {
                            Text(
                                LinDoComposerCopy.VIEW_PENDING_REVIEW.text,
                                color = palette.activeChipText,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    } else {
                        TextButton(onClick = onDismiss) { Text(LinDoCommonCopy.DONE.text, color = palette.activeChipText) }
                    }
                }
            },
            containerColor = palette.cardSurface
        )
    }
    if (confirmResubmit) LinDoConfirmDialog(
        title = LinDoComposerCopy.CONFIRM_RESUBMIT_TITLE.text,
        confirmLabel = LinDoComposerCopy.RESUBMIT_ACTION.text,
        onDismiss = { confirmResubmit = false },
        onConfirm = { confirmResubmit = false; submit(allowResubmit = true) }
    )
    if (showExit) LinDoConfirmDialog(
        title = LinDoComposerCopy.SAVE_DRAFT_PROMPT.text,
        confirmLabel = LinDoCommonCopy.SAVE.text,
        dismissLabel = LinDoCommonCopy.CANCEL.text,
        busy = submitting,
        error = discardError,
        alternateAction = {
            TextButton(
                onClick = {
                    if (submitting) return@TextButton
                    discardError = null
                    submitting = true
                    scope.launch {
                        try {
                            if (session?.discard() == true) {
                                val after = pendingAfterExit
                                pendingAfterExit = null
                                keyboard?.hide()
                                showExit = false
                                onDismiss()
                                after?.invoke()
                            } else {
                                discardError = LinDoComposerCopy.DRAFT_UPDATED_REOPEN_CHECK.text
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            discardError = error.message ?: LinDoComposerCopy.DISCARD_DRAFT_FAILED.text
                        } finally {
                            submitting = false
                        }
                    }
                }
            ) {
                Text(LinDoCommonCopy.DONT_SAVE.text, color = MaterialTheme.colorScheme.error)
            }
        },
        onDismiss = {
            if (!submitting) {
                showExit = false
                discardError = null
                pendingAfterExit = null
            }
        },
        onConfirm = {
            val after = pendingAfterExit
            pendingAfterExit = null
            keyboard?.hide()
            session?.update(draft)
            session?.syncInBackground()
            showExit = false
            onDismiss()
            after?.invoke()
        }
    )
    if (clearDraftFailed) LinDoConfirmDialog(
        title = platformCopy("云端草稿未清除", "Chưa xóa bản nháp trên đám mây"),
        detail = platformCopy("可以重试，也可以保留云端副本并退出。", "Bạn có thể thử lại hoặc giữ bản sao trên đám mây rồi thoát."),
        confirmLabel = "重试",
        alternateAction = {
            TextButton(onClick = { clearDraftFailed = false; finishExit() }) { Text(platformCopy("直接退出", "Thoát ngay")) }
        },
        onDismiss = { clearDraftFailed = false; pendingAfterExit = null },
        onConfirm = { clearDraftFailed = false; exitEditor(pendingAfterExit) }
    )
    if (showCost) LinDoConfirmDialog(
        title = LinDoComposerCopy.CONFIRM_LOTTERY_TOPIC_TITLE.text,
        confirmLabel = LinDoCommonCopy.PUBLISH.text,
        detail = LinDoComposerCopy.LOTTERY_COST_DETAIL.format(LinuxDoSiteRules.LOTTERY_TOPIC_COST_POINTS),
        onDismiss = { showCost = false },
        onConfirm = { showCost = false; submit() }
    )
}

@Composable
internal fun ComposerTextInput(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    enabled: Boolean,
    title: Boolean = false,
    autofocus: Boolean = false,
    focusRequester: androidx.compose.ui.focus.FocusRequester? = null,
    errorHint: String? = null
) {
    val palette = LocalPalette.current
    val focus = focusRequester ?: remember { androidx.compose.ui.focus.FocusRequester() }
    val errorColor = MaterialTheme.colorScheme.error
    LaunchedEffect(autofocus) {
        if (autofocus) {
            delay(120)
            runCatching { focus.requestFocus() }
        }
    }
    val style = TextStyle(
        color = palette.inkPrimary,
        fontSize = if (title) 17.5.sp else 13.sp,
        lineHeight = if (title) 24.sp else 18.sp,
        fontWeight = if (title) FontWeight.Bold else FontWeight.Normal
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = if (title) 44.dp else 38.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        BasicTextField(
            value = value,
            onValueChange = { next -> onChange(if (title) next.replace(Regex("[\\r\\n]+"), " ") else next) },
            enabled = enabled,
            singleLine = !title,
            maxLines = if (title) 3 else 1,
            textStyle = style,
            cursorBrush = SolidColor(if (errorHint != null) errorColor else palette.brandGold),
            modifier = Modifier
                .weight(1f)
                .focusRequester(focus),
            decorationBox = { inner ->
                LinDoInputDecoration(
                    empty = value.isEmpty(),
                    placeholder = placeholder,
                    textStyle = style,
                    placeholderColor = if (errorHint != null && value.isEmpty()) errorColor.copy(alpha = 0.78f) else palette.inkSecondary,
                    modifier = Modifier.fillMaxWidth().padding(vertical = if (title) 8.dp else 6.dp),
                    alignment = Alignment.TopStart,
                    innerTextField = inner
                )
            }
        )
        if (errorHint != null) {
            Text(
                text = errorHint,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = errorColor,
                maxLines = 1
            )
        }
    }
}
