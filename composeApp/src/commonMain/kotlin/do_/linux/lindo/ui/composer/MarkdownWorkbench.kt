// @contract
// Owned state:    UI-scoped Compose remember/state (LinDoMarkdownWorkbench, editor, preview, drawer content, tool chips)
// Inputs/Events:  same package do_.linux.lindo.ui
// Forbidden:      adding business/network policy logic inside UI composables; keep <60KB bytecode per @Composable
// Log tag:        [ui.markdown_workbench]
// Targeted test:  scripts/fast-verify.sh --compose-only

package do_.linux.lindo.ui.composer
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.*
import do_.linux.lindo.ui.components.*
import do_.linux.lindo.ui.home.*
import do_.linux.lindo.ui.navigation.*
import do_.linux.lindo.ui.reader.*
import do_.linux.lindo.ui.theme.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import do_.linux.lindo.core.copy.*
import do_.linux.lindo.core.model.CommunitySearchResult
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.discourse.MentionCandidate
import do_.linux.lindo.core.discourse.PlatformMediaPicker
import do_.linux.lindo.core.discourse.UploadedMediaResult
import do_.linux.lindo.core.session.UserApiKeyAuthManager
import do_.linux.lindo.core.compose.*
import do_.linux.lindo.core.diagnostics.DiagnosticCategory
import do_.linux.lindo.core.diagnostics.LinDoDiagnosticLogger
import do_.linux.lindo.core.render.DiscourseAstParser
import do_.linux.lindo.core.render.PostBlockNode
import do_.linux.lindo.core.site.LinuxDoEmojiCatalog
import do_.linux.lindo.core.model.TopicRepliesFilterMode
import do_.linux.lindo.ui.components.LinDoIcons
import do_.linux.lindo.ui.components.LocalIsWebModalActive
import do_.linux.lindo.ui.components.LocalLinDoNetworkRestoreVersion
import do_.linux.lindo.ui.components.LocalOpenInAppWebUrl
import do_.linux.lindo.ui.components.LocalSiteVerificationRestoreVersion
import do_.linux.lindo.ui.components.PlatformWebLoginHost
import lindo.composeapp.generated.resources.*
import do_.linux.lindo.ui.components.SmartAvatar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

internal enum class WorkbenchViewMode(val labelCopy: LinDoCommonCopy) {
    SOURCE(LinDoCommonCopy.EDIT),
    PREVIEW(LinDoCommonCopy.PREVIEW);

    val label: String get() = labelCopy.text
}

internal enum class WorkbenchSubPanel(val titleCopy: LinDoComposerCopy?) {
    NONE(null),
    EMOJI(LinDoComposerCopy.PANEL_SELECT_EMOJI),
    MENTION(LinDoComposerCopy.PANEL_MENTION_USER),
    LINK(LinDoComposerCopy.PANEL_INSERT_LINK),
    FORMAT(LinDoComposerCopy.PANEL_TEXT_FORMAT),
    QUOTE_LIST(LinDoComposerCopy.PANEL_LIST_AND_QUOTE),
    CODE_LANG(LinDoComposerCopy.PANEL_INSERT_CODE),
    DETAILS_SPOILER(LinDoComposerCopy.PANEL_DETAILS_AND_SPOILER),
    POLL(LinDoComposerCopy.PANEL_CREATE_POLL),
    MORE_TOOLS(LinDoComposerCopy.PANEL_MORE_TOOLS),
    HEADINGS(LinDoComposerCopy.PANEL_HEADINGS),
    CALLOUT(LinDoComposerCopy.PANEL_CALLOUT),
    TABLE(LinDoComposerCopy.PANEL_INSERT_TABLE),
    FEATURE(null),
    TEMPLATES(LinDoComposerCopy.INSERT_SITE_TEMPLATE),
    AI_CONTENT(LinDoComposerCopy.LABEL_AI_CONTENT),
    DATE_TIME(LinDoComposerCopy.INSERT_DATE_TIME),
    CHART(LinDoComposerCopy.BUILD_CHART),
    WRAP(LinDoComposerCopy.APPLY_WRAP),
    QUOTE_POST(LinDoComposerCopy.QUOTE_WHOLE_POST);

    val title: String get() = if (this == FEATURE) platformCopy("插入功能链接", "Chèn liên kết tính năng") else titleCopy?.text.orEmpty()
}

internal data class WorkbenchDrawerToolItem(
    val label: String,
    val icon: ImageVector,
    val accent: Boolean = false,
    val onClick: () -> Unit
)

@Composable
internal fun rememberImeVisibleState(): androidx.compose.runtime.State<Boolean> {
    val density = LocalDensity.current
    val imeInsets = WindowInsets.ime
    return remember(density, imeInsets) {
        derivedStateOf { imeInsets.getBottom(density) > 0 }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun LinDoMarkdownWorkbench(
    rawValue: String,
    onRawValueChange: (String) -> Unit,
    placeholder: String,
    enabled: Boolean = true,
    autofocus: Boolean = false,
    onUploadingChange: (Boolean) -> Unit = {},
    uploadController: MarkdownUploadController? = null,
    defaultEditorHeight: Dp = 260.dp,
    externalViewMode: WorkbenchViewMode? = null,
    restoreKeyboardFromPreview: Boolean = false,
    validationHint: String? = null,
    validationError: Boolean = false,
    externalFocusRequester: FocusRequester? = null,
    fillAvailableHeight: Boolean = false,
    dockAtBottom: Boolean = false,
    bottomDockTrailingActions: (@Composable androidx.compose.foundation.layout.RowScope.() -> Unit)? = null,
    previewBottomDockBar: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    forumContext: ForumComposerContext = ForumComposerContext(),
    onTemplateTitle: (String) -> Unit = {},
    externalRawSyncVersion: Int = -1
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val openWebUrl = LocalOpenInAppWebUrl.current
    val siteVerificationRestoreVersion = LocalSiteVerificationRestoreVersion.current
    val currentOnRawValueChange by rememberUpdatedState(onRawValueChange)
    val currentEnabled by rememberUpdatedState(enabled)

    // TextFieldValue 维护真实光标位置与选区；刻意不在此外层作用域直接解包读取，避免每次按键重组整个工作台与工具栏
    val tfvState = remember {
        mutableStateOf(TextFieldValue(text = rawValue, selection = TextRange(rawValue.length)))
    }
    val emittedValues = remember { linkedSetOf<String>() }
    val lastExternalSync = remember { arrayOf<Any>(rawValue to externalRawSyncVersion) }
    val currentExternalSync = rawValue to externalRawSyncVersion
    if (currentExternalSync != lastExternalSync[0]) {
        lastExternalSync[0] = currentExternalSync
        if (externalRawSyncVersion >= 0) {
            if (rawValue != tfvState.value.text) {
                tfvState.value = TextFieldValue(rawValue, TextRange(rawValue.length))
            }
        } else if (!emittedValues.remove(rawValue) && rawValue != tfvState.value.text) {
            tfvState.value = TextFieldValue(rawValue, TextRange(rawValue.length))
        }
    }

    // Undo / Redo 历史栈：仅通过 canUndo/canRedo 布尔态驱动按钮启用态，并在拼音 IME 组合态合并撤销点
    val undoStack = remember { ArrayDeque<TextFieldValue>() }
    val redoStack = remember { ArrayDeque<TextFieldValue>() }
    var canUndo by remember { mutableStateOf(false) }
    var canRedo by remember { mutableStateOf(false) }
    val preCompositionSnapshotRef = remember { arrayOfNulls<TextFieldValue>(1) }

    fun syncHistoryFlags() {
        val nextUndo = undoStack.isNotEmpty()
        val nextRedo = redoStack.isNotEmpty()
        if (canUndo != nextUndo) canUndo = nextUndo
        if (canRedo != nextRedo) canRedo = nextRedo
    }

    fun pushUndoSnapshot(snapshot: TextFieldValue) {
        if (undoStack.size >= 40) undoStack.removeFirst()
        undoStack.addLast(snapshot)
        redoStack.clear()
        syncHistoryFlags()
    }

    fun updateTfv(newVal: TextFieldValue, recordHistory: Boolean = true) {
        if (!currentEnabled) return
        val current = tfvState.value
        val textChanged = newVal.text != current.text
        if (recordHistory) {
            when {
                newVal.composition != null -> {
                    if (preCompositionSnapshotRef[0] == null && current.composition == null) {
                        preCompositionSnapshotRef[0] = current
                    }
                }
                preCompositionSnapshotRef[0] != null -> {
                    val base = preCompositionSnapshotRef[0]!!
                    preCompositionSnapshotRef[0] = null
                    if (newVal.text != base.text) {
                        pushUndoSnapshot(base)
                    }
                }
                textChanged -> {
                    pushUndoSnapshot(current)
                }
            }
        } else {
            preCompositionSnapshotRef[0] = null
        }
        tfvState.value = newVal
        if (textChanged) {
            if (externalRawSyncVersion < 0) {
                if (emittedValues.size >= 128) emittedValues.remove(emittedValues.first())
                emittedValues.add(newVal.text)
            }
            currentOnRawValueChange(newVal.text)
        }
    }

    // 选区包裹辅助函数：若有选区则包裹选区，否则插入并将光标放在中间
    fun wrapSelection(prefix: String, suffix: String) {
        val current = tfvState.value
        val text = current.text
        val start = current.selection.min.coerceIn(0, text.length)
        val end = current.selection.max.coerceIn(0, text.length)
        val inner = text.substring(start, end)
        val replacement = "$prefix$inner$suffix"
        val newText = text.replaceRange(start, end, replacement)
        val newCursorStart = start + prefix.length
        val newCursorEnd = newCursorStart + inner.length
        updateTfv(
            TextFieldValue(
                text = newText,
                selection = TextRange(newCursorStart, newCursorEnd)
            )
        )
    }

    // 行首前缀切换（用于标题 H1~H5、列表、引用）
    fun toggleLinePrefix(prefix: String) {
        val current = tfvState.value
        val (newText, newCursor) = toggleMarkdownLinePrefix(current.text, current.selection.min, prefix)
        updateTfv(TextFieldValue(text = newText, selection = TextRange(newCursor)))
    }

    // 在当前光标处直接插入块或短语
    fun insertAtCursor(snippet: String, replaceMention: Boolean = false) {
        val current = tfvState.value
        val (newText, newCursor) = insertSnippetAtCursorWithMentionBoundary(
            text = current.text,
            selectionMin = current.selection.min,
            selectionMax = current.selection.max,
            snippet = snippet,
            replaceMention = replaceMention
        )
        updateTfv(TextFieldValue(text = newText, selection = TextRange(newCursor)))
    }

    // 盘古之白：中英文/数字混排自动补齐空格（先掩码保护代码块、行内代码、Markdown 链接/图片、裸 URL 与 @提及）
    fun optimizePanguSpacing(): Boolean {
        val old = tfvState.value.text
        if (old.isBlank()) return false
        val optimized = optimizePanguSpacingText(old)
        if (optimized != old) {
            updateTfv(TextFieldValue(text = optimized, selection = TextRange(optimized.length)))
            return true
        }
        return false
    }

    var internalViewMode by remember { mutableStateOf(WorkbenchViewMode.SOURCE) }
    val activeViewMode = externalViewMode ?: internalViewMode
    var activeSubPanel by remember { mutableStateOf(WorkbenchSubPanel.NONE) }
    var subPanelFromMoreTools by remember { mutableStateOf(false) }
    var inlineMentionActive by remember { mutableStateOf(false) }
    var inlineEmojiQuery by remember { mutableStateOf<String?>(null) }
    var restoreEditorKeyboard by remember { mutableStateOf(false) }
    val editorFocus = externalFocusRequester ?: remember { FocusRequester() }
    var keyboardBeforePreview by remember { mutableStateOf(false) }
    val imeVisible by rememberImeVisibleState()

    fun restoreEditorFocus() {
        if (!restoreEditorKeyboard) return
        restoreEditorKeyboard = false
        editorFocus.requestFocus()
        keyboard?.show()
    }

    fun closeTools() {
        subPanelFromMoreTools = false
        activeSubPanel = WorkbenchSubPanel.NONE
        restoreEditorFocus()
    }

    fun openDrawerPanel(target: WorkbenchSubPanel, fromMoreTools: Boolean = false) {
        if (activeSubPanel == target && !fromMoreTools) {
            closeTools()
            return
        }
        restoreEditorKeyboard = restoreEditorKeyboard || imeVisible
        keyboard?.hide()
        subPanelFromMoreTools = fromMoreTools
        activeSubPanel = target
    }

    LaunchedEffect(Unit) {
        if (autofocus && activeViewMode == WorkbenchViewMode.SOURCE) {
            delay(120)
            editorFocus.requestFocus()
        }
    }

    val toolsOpen = activeViewMode == WorkbenchViewMode.SOURCE && activeSubPanel != WorkbenchSubPanel.NONE
    val dismissTools by androidx.compose.runtime.rememberUpdatedState { closeTools() }
    if (toolsOpen) {
        DisposableEffect(Unit) {
            val remove = BackNavigationBridge.pushInterceptor { dismissTools() }
            onDispose { remove() }
        }
    }
    LaunchedEffect(activeViewMode) {
        if (activeViewMode == WorkbenchViewMode.PREVIEW) {
            subPanelFromMoreTools = false
            activeSubPanel = WorkbenchSubPanel.NONE
            inlineMentionActive = false
            restoreEditorKeyboard = false
        } else if (keyboardBeforePreview || restoreKeyboardFromPreview) {
            keyboardBeforePreview = false
            editorFocus.requestFocus()
            keyboard?.show()
        }
    }

    // 媒体上传状态与最近上传的图片（支持多图批量并发上传 + 行内 ![正在上传…] 占位 + 本地预览条 + 100%/75%/50% 缩放）
    var activeUploadCount by remember { mutableIntStateOf(0) }
    val isUploadingMedia = activeUploadCount > 0
    var uploadStatusText by remember { mutableStateOf<String?>(null) }
    var uploadStatusIsError by remember { mutableStateOf(false) }
    var lastUploadedImage by remember { mutableStateOf<UploadedMediaResult?>(null) }
    var lastUploadVerifyRestoreVer by remember { mutableIntStateOf(siteVerificationRestoreVersion) }
    LaunchedEffect(siteVerificationRestoreVersion) {
        if (siteVerificationRestoreVersion != lastUploadVerifyRestoreVer) {
            lastUploadVerifyRestoreVer = siteVerificationRestoreVersion
            if (uploadStatusText.isVerificationRecoverableError()) {
                uploadStatusText = null
                uploadStatusIsError = false
            }
        }
    }
    // (id, fileName, placeholder, isDone, isError)
    val recentBatchUploads = remember { mutableStateListOf<Pair<String, String>>() }
    val currentOnUploadingChange by rememberUpdatedState(onUploadingChange)
    DisposableEffect(uploadController) {
        if (uploadController != null) {
            uploadController.onStripAndReset = {
                val cur = tfvState.value
                val cleaned = stripUnfinishedUploadPlaceholders(cur.text)
                if (cleaned != cur.text) {
                    updateTfv(
                        cur.copy(
                            text = cleaned,
                            selection = TextRange(cleaned.length.coerceAtMost(cur.selection.min))
                        ),
                        recordHistory = false
                    )
                }
                activeUploadCount = 0
                uploadStatusText = null
                uploadStatusIsError = false
                recentBatchUploads.clear()
                currentOnUploadingChange(false)
            }
        }
        onDispose {
            if (uploadController != null) {
                uploadController.onStripAndReset = null
            }
        }
    }
    val emojiCatalogVerForInline = LinuxDoEmojiCatalog.catalogVersion
    val debouncedInlineEmojiQuery by rememberDebouncedValue(inlineEmojiQuery.orEmpty(), delayMs = 120L)
    var inlineEmojiCatalogSynced by remember { mutableStateOf(false) }
    LaunchedEffect(debouncedInlineEmojiQuery) {
        if (debouncedInlineEmojiQuery.isNotBlank() && !inlineEmojiCatalogSynced) {
            inlineEmojiCatalogSynced = true
            runCatching { LinuxDoRepository.syncSiteEmojis() }
        }
    }
    var inlineEmojiMatches by remember { mutableStateOf<List<do_.linux.lindo.core.site.LinuxDoEmojiItem>>(emptyList()) }
    LaunchedEffect(debouncedInlineEmojiQuery, emojiCatalogVerForInline) {
        val q = debouncedInlineEmojiQuery.trim().lowercase()
        if (q.isEmpty()) {
            inlineEmojiMatches = emptyList()
        } else {
            inlineEmojiMatches = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                LinuxDoEmojiCatalog.searchEmojis(q).take(10)
            }
        }
    }

    // 检测光标前是否正在输入 `@xxx` 自动唤起提及搜索或抽屉搜索
    var mentionSearchTerm by remember { mutableStateOf("") }
    var mentionCandidates by remember { mutableStateOf<List<MentionCandidate>>(emptyList()) }
    var isSearchingMentions by remember { mutableStateOf(false) }

    var mentionError by remember { mutableStateOf<String?>(null) }
    var mentionReloadToken by remember { mutableIntStateOf(0) }
    val wbVerifyVer = LocalSiteVerificationRestoreVersion.current
    var lastWbVerifyVer by remember { mutableIntStateOf(wbVerifyVer) }
    LaunchedEffect(wbVerifyVer) {
        if (wbVerifyVer > 0 && wbVerifyVer != lastWbVerifyVer) {
            lastWbVerifyVer = wbVerifyVer
            if (uploadStatusText.isSiteVerificationError()) {
                uploadStatusText = null
                uploadStatusIsError = false
            }
            if (mentionError != null) {
                mentionReloadToken++
            }
        }
    }
    LaunchedEffect(mentionSearchTerm, activeSubPanel, inlineMentionActive, mentionReloadToken) {
        if (activeSubPanel != WorkbenchSubPanel.MENTION && !inlineMentionActive) return@LaunchedEffect
        isSearchingMentions = true
        mentionError = null
        try {
            delay(200L)
            mentionCandidates = LinuxDoRepository.searchMentionCandidates(mentionSearchTerm.ifBlank { "linux" })
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            mentionError = error.message ?: LinDoFeedCopy.SEARCH_FAILED_RETRY.text
        } finally {
            isSearchingMentions = false
        }
    }

    fun uploadBatchFiles(files: List<PickedMediaFile>) {
        if (files.isEmpty()) return
        val batchItems = files.mapIndexed { idx, file ->
            val token = "${System.currentTimeMillis()}_$idx"
            val safeName = file.fileName.replace("[", "").replace("]", "").ifBlank { "image_${idx + 1}.png" }
            val placeholder = platformCopy("![正在上传 $safeName…](uploading://pending-$token)", "![Đang tải lên $safeName…](uploading://pending-$token)")
            Triple(file, placeholder, safeName)
        }
        val combinedPlaceholders = batchItems.joinToString("\n") { it.second }
        insertAtCursor("\n$combinedPlaceholders\n")
        recentBatchUploads.clear()
        batchItems.forEach { (_, placeholder, safeName) ->
            recentBatchUploads.add(placeholder to platformCopy("上传中 · $safeName", "Đang tải lên · $safeName"))
        }
        activeUploadCount += batchItems.size
        onUploadingChange(true)
        uploadStatusIsError = false
        uploadStatusText = if (batchItems.size == 1) {
            LinDoComposerCopy.UPLOADING_FILE.format(batchItems.first().third)
        } else {
            platformCopy("正在并发上传 ${batchItems.size} 个文件…", "Đang tải lên đồng thời ${batchItems.size} tệp…")
        }

        val epochAtStart = uploadController?.currentEpoch() ?: 0
        batchItems.forEach { (file, placeholder, safeName) ->
            var launchedJob: kotlinx.coroutines.Job? = null
            val job = scope.launch {
                var uploadErrMsg: String? = null
                val result = try {
                    LinuxDoRepository.uploadMediaToLinuxDo(file.fileName, file.mimeType, file.bytes)
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    if (uploadController == null || uploadController.currentEpoch() == epochAtStart) {
                        val current = tfvState.value
                        val cleaned = current.text.replace("\n$placeholder\n", "\n").replace(placeholder, "")
                        if (cleaned != current.text) {
                            updateTfv(current.copy(text = cleaned, selection = TextRange(cleaned.length.coerceAtMost(current.selection.min))), recordHistory = false)
                        }
                    }
                    throw cancelled
                } catch (error: Exception) {
                    uploadErrMsg = error.message
                    null
                } finally {
                    launchedJob?.let { uploadController?.unregisterJob(it) }
                    if (uploadController == null || uploadController.currentEpoch() == epochAtStart) {
                        activeUploadCount = (activeUploadCount - 1).coerceAtLeast(0)
                        onUploadingChange(activeUploadCount > 0)
                    }
                }
                if (uploadController != null && uploadController.currentEpoch() != epochAtStart) return@launch
                val entryIdx = recentBatchUploads.indexOfFirst { it.first == placeholder }
                if (result == null) {
                    LinDoDiagnosticLogger.warn(
                        category = DiagnosticCategory.NETWORK,
                        tag = "AttachmentUpload",
                        message = "Upload failed (mime=${file.mimeType.take(40)}, bytes=${file.bytes.size}, err=${uploadErrMsg?.take(140) ?: "null_result"})"
                    )
                    if (entryIdx >= 0) recentBatchUploads[entryIdx] = placeholder to platformCopy("失败 · $safeName", "Lỗi · $safeName")
                    val current = tfvState.value
                    val cleaned = current.text.replace("\n$placeholder\n", "\n").replace(placeholder, "")
                    updateTfv(current.copy(text = cleaned, selection = TextRange(cleaned.length.coerceAtMost(current.selection.min))), recordHistory = false)
                    uploadStatusIsError = true
                    uploadStatusText = uploadErrMsg?.takeIf { it.isNotBlank() } ?: LinDoComposerCopy.UPLOAD_FAILED_RETRY.text
                } else {
                    if (entryIdx >= 0) recentBatchUploads[entryIdx] = placeholder to platformCopy("已上传 · ${result.originalFilename}", "Đã tải lên · ${result.originalFilename}")
                    lastUploadedImage = result.takeIf { it.isImage }
                    val current = tfvState.value
                    val replaced = if (current.text.contains(placeholder)) {
                        current.text.replace(placeholder, result.markdownSnippet)
                    } else {
                        "${current.text}\n${result.markdownSnippet}\n"
                    }
                    updateTfv(current.copy(text = replaced, selection = TextRange(replaced.length)), recordHistory = true)
                    if (activeUploadCount == 0 && !uploadStatusIsError) {
                        uploadStatusText = LinDoComposerCopy.UPLOADED_INSERTED.format(result.originalFilename)
                    }
                }
            }
            launchedJob = job
            uploadController?.registerJob(job)
        }
    }

    fun pickMedia(mimeFilter: String) {
        if (!currentEnabled || activeUploadCount > 0) return
        val multiPicker = if (mimeFilter.startsWith("image")) PlatformRichMediaBridge.pickMultipleMedia else null
        if (multiPicker != null) {
            multiPicker(mimeFilter) { pickedList ->
                uploadBatchFiles(pickedList)
            }
            return
        }
        val picker = PlatformMediaPicker.launchPicker
        if (picker == null) {
            uploadStatusIsError = false
            uploadStatusText = LinDoComposerCopy.FILE_PICKER_UNAVAILABLE_HINT.text
            return
        }
        picker(mimeFilter) { fileName, mimeType, bytes ->
            uploadBatchFiles(listOf(PickedMediaFile(fileName, mimeType, bytes)))
        }
    }

    val hasBodyText by remember { derivedStateOf { tfvState.value.text.isNotBlank() } }
    val visibleHint = validationHint?.takeIf { validationError || hasBodyText }

    @Composable
    fun renderToolbarRow() {
        if (activeViewMode == WorkbenchViewMode.SOURCE) {
            WorkbenchToolbar(
                dockAtBottom = dockAtBottom,
                enabled = enabled,
                uploading = isUploadingMedia,
                activePanel = activeSubPanel,
                canUndo = canUndo,
                canRedo = canRedo,
                onPickImage = { pickMedia("image/*") },
                onPickAttachment = { pickMedia("*/*") },
                onOpenPanel = { openDrawerPanel(it) },
                onUndo = {
                    if (undoStack.isNotEmpty()) {
                        val previous = undoStack.removeLast()
                        redoStack.addLast(tfvState.value)
                        syncHistoryFlags()
                        updateTfv(previous, false)
                    }
                },
                onRedo = {
                    if (redoStack.isNotEmpty()) {
                        val next = redoStack.removeLast()
                        undoStack.addLast(tfvState.value)
                        syncHistoryFlags()
                        updateTfv(next, false)
                    }
                },
                onBold = { wrapSelection("**", "**") },
                onItalic = { wrapSelection("*", "*") },
                onQuote = { toggleLinePrefix("> ") },
                onList = { toggleLinePrefix("- ") },
                onPreview = if (externalViewMode == null) ({
                    keyboardBeforePreview = imeVisible
                    internalViewMode = WorkbenchViewMode.PREVIEW
                    keyboard?.hide()
                    Unit
                }) else null,
                trailingActions = bottomDockTrailingActions
            )
        } else if (previewBottomDockBar != null) {
            previewBottomDockBar()
        } else if (externalViewMode == null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.End
            ) {
                IconButton(onClick = { internalViewMode = WorkbenchViewMode.SOURCE }) {
                    Icon(LinDoIcons.Edit, LinDoCommonCopy.CONTINUE_EDIT.text,
                        modifier = Modifier.size(18.dp), tint = palette.inkSecondary)
                }
            }
        }
    }

    @Composable
    fun renderAuxiliaryBars() {
        // 提示独占一行，避免窄屏私信和底栏工具被挤出屏幕。
        if (activeViewMode == WorkbenchViewMode.SOURCE && visibleHint != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (validationError) MaterialTheme.colorScheme.error.copy(alpha = 0.08f)
                        else palette.subtleSurface.copy(alpha = 0.55f)
                    )
                    .padding(horizontal = 14.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    visibleHint,
                    fontSize = 12.sp,
                    fontWeight = if (validationError) FontWeight.Medium else FontWeight.Normal,
                    color = if (validationError) MaterialTheme.colorScheme.error else palette.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 2. 行内输入 `@xxx` 时的带头像候选条（保持键盘不收起，一键点选）
        AnimatedVisibility(visible = inlineMentionActive && activeSubPanel == WorkbenchSubPanel.NONE && mentionCandidates.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("composer_inline_mention_bar")
                    .background(palette.subtleSurface.copy(alpha = 0.6f))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = LinDoIcons.AtSign,
                    contentDescription = null,
                    modifier = Modifier.size(13.5.dp),
                    tint = palette.brandGold
                )
                mentionCandidates.take(8).forEach { cand ->
                    Row(
                        modifier = Modifier
                            .testTag("composer_mention_chip_${cand.handle}")
                            .clip(CircleShape)
                            .background(palette.cardSurface)
                            .border(0.6.dp, palette.hairline, CircleShape)
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable {
                                insertAtCursor("@${cand.handle} ", replaceMention = true)
                                inlineMentionActive = false
                            }
                            .padding(start = 4.dp, end = 9.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        SmartAvatar(
                            username = cand.handle,
                            avatarTemplate = cand.avatarUrl,
                            animatedAvatar = null,
                            size = 18.dp,
                            enableAnimations = false
                        )
                        Text(
                            text = "@${cand.handle}${if (cand.displayName.isNotBlank() && cand.displayName != cand.handle) " (${cand.displayName})" else ""}",
                            fontSize = 12.sp,
                            color = palette.inkPrimary,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // 2.5 行内输入 `:emoji` 时的表情自动补全条（使用已同步全站表情目录）
        AnimatedVisibility(visible = inlineEmojiMatches.isNotEmpty() && activeSubPanel == WorkbenchSubPanel.NONE) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("composer_inline_emoji_bar")
                    .background(palette.subtleSurface.copy(alpha = 0.6f))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = LinDoIcons.Smile,
                    contentDescription = null,
                    modifier = Modifier.size(13.5.dp),
                    tint = palette.brandGold
                )
                inlineEmojiMatches.forEach { emojiItem ->
                    Row(
                        modifier = Modifier
                            .testTag("composer_emoji_chip_${emojiItem.shortcode}")
                            .clip(CircleShape)
                            .background(palette.cardSurface)
                            .border(0.6.dp, palette.hairline, CircleShape)
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable {
                                val current = tfvState.value
                                val text = current.text
                                val cursor = current.selection.min.coerceIn(0, text.length)
                                val before = text.substring(0, cursor)
                                val colonIdx = before.lastIndexOf(':')
                                val insertToken = "${emojiItem.unicode ?: emojiItem.markdownCode} "
                                if (colonIdx >= 0) {
                                    val replaced = text.replaceRange(colonIdx, cursor, insertToken)
                                    updateTfv(TextFieldValue(replaced, TextRange(colonIdx + insertToken.length)))
                                } else {
                                    insertAtCursor(insertToken)
                                }
                                inlineEmojiQuery = null
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        PostReactionGlyph(
                            reactionId = emojiItem.shortcode,
                            emojiFallback = emojiItem.unicode ?: emojiItem.markdownCode,
                            isSelected = false,
                            size = 15.dp
                        )
                        Text(
                            text = ":${emojiItem.shortcode}:",
                            fontSize = 11.5.sp,
                            color = palette.inkSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // 2.8 多图批量上传本地进度预览条
        AnimatedVisibility(visible = recentBatchUploads.size > 1 || (isUploadingMedia && recentBatchUploads.isNotEmpty())) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("composer_upload_preview_strip")
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = if (fillAvailableHeight) 12.dp else 0.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                recentBatchUploads.forEach { (_, statusLabel) ->
                    val isErr = statusLabel.startsWith(platformCopy("失败", "Lỗi"))
                    val isDone = statusLabel.startsWith(platformCopy("已上传", "Đã tải lên"))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.subtleSurface)
                            .border(
                                0.5.dp,
                                when {
                                    isErr -> Color(0xFFEF4444).copy(alpha = 0.5f)
                                    isDone -> Color(0xFF10B981).copy(alpha = 0.45f)
                                    else -> palette.hairline
                                },
                                RoundedCornerShape(8.dp)
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isDone) LinDoIcons.Check else LinDoIcons.Image,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = when {
                                isErr -> Color(0xFFEF4444)
                                isDone -> Color(0xFF10B981)
                                else -> palette.brandGold
                            }
                        )
                        Text(
                            text = statusLabel,
                            fontSize = 11.sp,
                            color = if (isErr) Color(0xFFEF4444) else palette.inkSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // 3. 若刚刚上传了图片/附件，提供紧凑状态条与 Discourse 原生图片缩放比例快捷按钮 (100% / 75% / 50%)
        val latestImg = lastUploadedImage
        if (latestImg != null || uploadStatusText != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (fillAvailableHeight) 12.dp else 0.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.subtleSurface)
                    .border(0.5.dp, palette.hairline, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LinDoFeedbackRow(
                    message = uploadStatusText ?: LinDoComposerCopy.IMAGE_INSERTED.text,
                    state = when {
                        isUploadingMedia -> LinDoMascotState.Loading
                        uploadStatusIsError || uploadStatusText.isVerificationRecoverableError() -> LinDoMascotState.NetworkError
                        else -> LinDoMascotState.Success
                    },
                    modifier = Modifier.weight(1f),
                    onVerifyClick = openWebUrl?.let { openUrl ->
                        {
                            PlatformWebLoginHost.armOneShotForceRefresh(true)
                            openUrl("https://linux.do/challenge#lindo-verify-force")
                        }
                    },
                    verifyActionTestTag = "workbench_upload_go_verify"
                )
                if (latestImg != null && latestImg.isImage && latestImg.width > 0 && latestImg.height > 0) {
                    listOf("100%", "75%", "50%").forEach { pct ->
                        WorkbenchToolChip(
                            label = pct,
                            onClick = {
                                val safeName = latestImg.originalFilename
                                    .replace("[", "")
                                    .replace("]", "")
                                    .replace("|", "_")
                                val scaledTag = "![$safeName|${latestImg.width}x${latestImg.height}, $pct](${latestImg.shortUrl})"
                                val current = tfvState.value
                                val replaced = current.text.replace(latestImg.markdownSnippet, scaledTag)
                                updateTfv(current.copy(text = replaced))
                                lastUploadedImage = latestImg.copy(markdownSnippet = scaledTag)
                            }
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .clickable {
                            uploadStatusText = null
                            uploadStatusIsError = false
                            lastUploadedImage = null
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = LinDoIcons.Close,
                        contentDescription = LinDoCommonCopy.CLOSE_HINT.text,
                        modifier = Modifier.size(12.dp),
                        tint = palette.inkTertiary
                    )
                }
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = if (fillAvailableHeight) Arrangement.Top else Arrangement.spacedBy(6.dp)
    ) {
        val canvasModifier = if (fillAvailableHeight) {
            Modifier.fillMaxWidth().weight(1f)
        } else {
            Modifier.fillMaxWidth().height(defaultEditorHeight)
        }

        if (!dockAtBottom) {
            renderToolbarRow()
            if (activeViewMode == WorkbenchViewMode.SOURCE) {
                HorizontalDivider(
                    thickness = if (validationError && fillAvailableHeight) 0.9.dp else 0.5.dp,
                    color = if (validationError && fillAvailableHeight) MaterialTheme.colorScheme.error.copy(alpha = 0.72f) else palette.hairline
                )
            }
            renderAuxiliaryBars()
        }

        // 4. 核心创作画布 / 实时 AST 预览区（通过非内联宿主组件隔离 tfvState 读取，保证每次按键仅重组输入框本身）
        when (activeViewMode) {
            WorkbenchViewMode.SOURCE -> {
                WorkbenchSourceEditorHost(
                    tfvState = tfvState,
                    onValueChange = { newVal ->
                        updateTfv(featurePaste(tfvState.value, newVal))
                        // 仅在非 IME 组合态时用 O(1) 光标尾部零分配预扫描检测 @提及 / :表情
                        if (newVal.composition == null) {
                            val (mentionTerm, emojiTerm) = detectInlineComposerTriggers(
                                text = newVal.text,
                                cursor = newVal.selection.min,
                                isImeComposing = false
                            )
                            if (mentionTerm != null) {
                                if (!inlineMentionActive) inlineMentionActive = true
                                if (mentionSearchTerm != mentionTerm) mentionSearchTerm = mentionTerm
                            } else if (inlineMentionActive) {
                                inlineMentionActive = false
                            }
                            if (inlineEmojiQuery != emojiTerm) {
                                inlineEmojiQuery = emojiTerm
                            }
                        }
                    },
                    placeholder = placeholder,
                    enabled = enabled,
                    immersiveCanvas = fillAvailableHeight,
                    isError = validationError,
                    focus = editorFocus,
                    modifier = canvasModifier
                )
            }
            WorkbenchViewMode.PREVIEW -> {
                WorkbenchPreviewHost(
                    tfvState = tfvState,
                    immersiveCanvas = fillAvailableHeight,
                    modifier = canvasModifier
                )
            }
        }

        if (dockAtBottom) {
            renderAuxiliaryBars()
            HorizontalDivider(
                thickness = if (validationError && activeViewMode == WorkbenchViewMode.SOURCE && fillAvailableHeight) 0.9.dp else 0.5.dp,
                color = if (validationError && activeViewMode == WorkbenchViewMode.SOURCE && fillAvailableHeight) {
                    MaterialTheme.colorScheme.error.copy(alpha = 0.72f)
                } else {
                    palette.hairline
                }
            )
            renderToolbarRow()
        }
    }

    // 5. 统一模态底部抽屉（更多工具 / 插入链接 / 选择表情 / 提及用户 / 投票 / 表格 / 代码块 / 折叠块）
    if (activeViewMode == WorkbenchViewMode.SOURCE && activeSubPanel != WorkbenchSubPanel.NONE) {
        fun insertForumMarkup(text: String, inline: Boolean) {
            if (text.isNotEmpty()) {
                val current = tfvState.value
                val block = if (inline) text else separatedForumBlock(current.text, current.selection.min, current.selection.max, text)
                insertAtCursor(block)
            }
            closeTools()
        }
        WorkbenchDrawerBottomSheet(
            subPanel = activeSubPanel,
            forumContext = forumContext,
            onForumMarkup = { tool ->
                val current = tfvState.value
                val selected = current.text.substring(current.selection.min, current.selection.max)
                insertForumMarkup(forumMarkup(tool, selected), tool == ForumMarkup.Footnote)
            },
            forumPanel = { panel ->
                val current = tfvState.value
                ForumInsertionPanel(panel, current.text.substring(current.selection.min, current.selection.max), forumContext,
                    onTemplate = { template ->
                        val variables = forumContext.variables()
                        onTemplateTitle(expandForumTemplate(template.title, variables))
                        insertForumMarkup(expandForumTemplate(template.content, variables), false)
                        scope.launch {
                            try { LinuxDoRepository.recordForumTemplateUse(template.id) }
                            catch (cancelled: CancellationException) { throw cancelled }
                            catch (_: Exception) { /* The draft already contains the template. */ }
                        }
                    },
                    onInsert = ::insertForumMarkup)
            },
            showBackToMoreTools = subPanelFromMoreTools && activeSubPanel != WorkbenchSubPanel.MORE_TOOLS,
            onBackToMoreTools = { activeSubPanel = WorkbenchSubPanel.MORE_TOOLS },
            onNavigateSubPanel = { target ->
                subPanelFromMoreTools = true
                activeSubPanel = target
            },
            mentionSearchTerm = mentionSearchTerm,
            onMentionSearchTermChange = { mentionSearchTerm = it },
            mentionCandidates = mentionCandidates,
            isSearchingMentions = isSearchingMentions,
            mentionError = mentionError,
            onRetryMention = { mentionReloadToken++ },
            onPickAttachment = {
                closeTools()
                pickMedia("*/*")
            },
            onToggleLinePrefix = { prefix ->
                toggleLinePrefix(prefix)
                closeTools()
            },
            onWrapSelection = { prefix, suffix ->
                wrapSelection(prefix, suffix)
                closeTools()
            },
            onInsertSnippet = { snippet ->
                insertAtCursor(snippet, replaceMention = activeSubPanel == WorkbenchSubPanel.MENTION && snippet.startsWith("@"))
                if (activeSubPanel != WorkbenchSubPanel.EMOJI) closeTools()
            },
            onOptimizePangu = {
                val changed = optimizePanguSpacing()
                closeTools()
                uploadStatusIsError = false
                uploadStatusText = if (changed) LinDoComposerCopy.PANGU_OPTIMIZED.text else LinDoComposerCopy.PANGU_ALREADY_CLEAN.text
            },
            onDismiss = { closeTools() }
        )
    }
}

@Composable
internal fun WorkbenchSourceEditorHost(
    tfvState: androidx.compose.runtime.State<TextFieldValue>,
    onValueChange: (TextFieldValue) -> Unit,
    placeholder: String,
    enabled: Boolean = true,
    immersiveCanvas: Boolean = false,
    isError: Boolean = false,
    focus: FocusRequester,
    modifier: Modifier = Modifier
) {
    WorkbenchSourceEditorBox(
        tfv = tfvState.value,
        onValueChange = onValueChange,
        placeholder = placeholder,
        enabled = enabled,
        immersiveCanvas = immersiveCanvas,
        isError = isError,
        focus = focus,
        modifier = modifier
    )
}

@Composable
internal fun WorkbenchPreviewHost(
    tfvState: androidx.compose.runtime.State<TextFieldValue>,
    immersiveCanvas: Boolean = false,
    modifier: Modifier = Modifier
) {
    WorkbenchAstLivePreviewBox(
        rawMarkdown = tfvState.value.text,
        immersiveCanvas = immersiveCanvas,
        modifier = modifier
    )
}

@Composable
internal fun WorkbenchSourceEditorBox(
    tfv: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    placeholder: String,
    enabled: Boolean = true,
    immersiveCanvas: Boolean = false,
    isError: Boolean = false,
    focus: FocusRequester,
    modifier: Modifier = Modifier
) {
    val palette = LocalPalette.current
    val errorColor = MaterialTheme.colorScheme.error
    val editorTextStyle = remember(palette.inkPrimary) {
        TextStyle(
            fontSize = 15.8.sp,
            lineHeight = 24.sp,
            color = palette.inkPrimary
        )
    }
    val cursorBrush = remember(isError, errorColor, palette.brandGold) {
        SolidColor(if (isError) errorColor else palette.brandGold)
    }
    BasicTextField(
        value = tfv,
        enabled = enabled,
        onValueChange = { next ->
            do_.linux.lindo.core.network.NetworkPolicyEngine.noteUserTyping(
                imeComposing = next.composition != null
            )
            onValueChange(next)
        },
        textStyle = editorTextStyle,
        cursorBrush = cursorBrush,
        decorationBox = { innerTextField ->
            val boxMod = if (immersiveCanvas) {
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            } else {
                val shape = RoundedCornerShape(12.dp)
                Modifier
                    .fillMaxSize()
                    .background(palette.subtleSurface.copy(alpha = if (palette.isDark) 0.42f else 0.6f), shape)
                    .border(
                        width = if (isError) 0.9.dp else 0.5.dp,
                        color = if (isError) errorColor.copy(alpha = 0.72f) else palette.hairline,
                        shape = shape
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            }
            LinDoInputDecoration(
                tfv.text.isEmpty(),
                placeholder,
                editorTextStyle,
                if (isError && tfv.text.isEmpty()) errorColor.copy(alpha = 0.76f) else palette.inkSecondary,
                modifier = boxMod, alignment = Alignment.TopStart, placeholderLines = 2,
                innerTextField = innerTextField
            )
        },
        modifier = modifier.focusRequester(focus)
    )
}

internal const val COMPOSER_PREVIEW_DEBOUNCE_MS = 220L
internal const val IN_TOPIC_FIND_DEBOUNCE_MS = 160L

internal val inlineMentionTriggerRegex = Regex("(?:^|[^A-Za-z0-9._%+-@＠])[@＠]([\\p{L}\\p{N}_.-]*)$")
internal val inlineEmojiTriggerRegex = Regex("(?:^|[\\s]):([a-zA-Z0-9_+\\-]{1,24})$")

internal fun detectInlineComposerTriggers(
    text: String,
    cursor: Int,
    isImeComposing: Boolean
): Pair<String?, String?> {
    if (isImeComposing || text.isEmpty()) return null to null
    val safeCursor = cursor.coerceIn(0, text.length)
    if (safeCursor == 0) return null to null
    val tailStart = (safeCursor - 64).coerceAtLeast(0)
    var hasMentionSymbol = false
    var hasEmojiColon = false
    var idx = safeCursor - 1
    while (idx >= tailStart) {
        val ch = text[idx]
        if (ch == '@' || ch == '＠') {
            hasMentionSymbol = true
        } else if (ch == ':') {
            hasEmojiColon = true
        } else if (ch == '\n' || ch == '\r') {
            break
        }
        if (hasMentionSymbol && hasEmojiColon) break
        idx--
    }
    if (!hasMentionSymbol && !hasEmojiColon) return null to null
    val lineTailStart = if (idx >= tailStart && (text[idx] == '\n' || text[idx] == '\r')) idx + 1 else tailStart
    val scanStart = if (lineTailStart > 0 && lineTailStart == tailStart) tailStart - 1 else lineTailStart
    val tailBeforeCursor = text.substring(scanStart, safeCursor)
    val mention = if (hasMentionSymbol) {
        inlineMentionTriggerRegex.find(tailBeforeCursor)?.groupValues?.getOrNull(1)
    } else null
    val emoji = if (hasEmojiColon) {
        inlineEmojiTriggerRegex.find(tailBeforeCursor)?.groupValues?.getOrNull(1)
    } else null
    return mention to emoji
}

/**
 * 编辑器内置 Markdown + Discourse BBCode (`[poll]`, `[details]`, `[spoiler]`, `[grid]`, `> [!NOTE]`) 实时 AST 预览器：
 * - 首次切入预览 0ms 立即解析渲染；
 * - 预览态中若 `rawMarkdown` 高频连续变动，自动 220ms 防抖且保留上一帧 AST 避免反复白屏/滚回顶部。
 */
@Composable
internal fun WorkbenchAstLivePreviewBox(
    rawMarkdown: String,
    immersiveCanvas: Boolean = false,
    modifier: Modifier = Modifier,
    debounceMs: Long = COMPOSER_PREVIEW_DEBOUNCE_MS,
    astCompiler: (String) -> List<PostBlockNode> = { raw ->
        val previewHtml = compileMarkdownAndBbcodeToPreviewHtml(raw)
        DiscourseAstParser.parseOrGetCached(-999999, previewHtml)
    }
) {
    val palette = LocalPalette.current
    val debouncedMarkdown by rememberDebouncedValue(
        rawValue = rawMarkdown,
        delayMs = debounceMs,
        immediateWhenEmpty = true
    )
    var astNodes by remember { mutableStateOf<List<PostBlockNode>?>(null) }
    val currentCompiler by rememberUpdatedState(astCompiler)
    LaunchedEffect(debouncedMarkdown) {
        if (debouncedMarkdown.isBlank()) {
            astNodes = emptyList()
        } else {
            astNodes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                currentCompiler(debouncedMarkdown)
            }
        }
    }

    val containerMod = if (immersiveCanvas) {
        modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp)
    } else {
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(palette.subtleSurface.copy(alpha = 0.5f))
            .border(0.5.dp, palette.hairline, RoundedCornerShape(12.dp))
            .verticalScroll(rememberScrollState())
            .padding(12.dp)
    }

    Column(
        modifier = containerMod,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (rawMarkdown.isBlank()) {
            LinDoEmptyState(LinDoComposerCopy.EMPTY_PREVIEW.text)
        } else {
            val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
            val nodes = astNodes
            if (nodes == null) LinDoFeedbackRow(LinDoComposerCopy.GENERATING_PREVIEW.text, LinDoMascotState.Loading)
            else PostRichContent(nodes, palette, onOpenLink = { uriHandler.openUri(it) })
        }
    }
}

/**
 * 将本地编辑中的 Markdown + Discourse BBCode 源码实时编译为可由 `DiscourseAstParser` 解析的 HTML
 */
internal fun compileMarkdownAndBbcodeToPreviewHtml(raw: String): String = do_.linux.lindo.core.render.MarkdownPreview.render(raw)

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun WorkbenchDrawerBottomSheet(
    subPanel: WorkbenchSubPanel,
    showBackToMoreTools: Boolean,
    onBackToMoreTools: () -> Unit,
    onNavigateSubPanel: (WorkbenchSubPanel) -> Unit,
    mentionSearchTerm: String,
    onMentionSearchTermChange: (String) -> Unit,
    mentionCandidates: List<MentionCandidate>,
    isSearchingMentions: Boolean,
    mentionError: String?,
    onRetryMention: () -> Unit,
    onPickAttachment: () -> Unit,
    onToggleLinePrefix: (String) -> Unit,
    onWrapSelection: (String, String) -> Unit,
    onInsertSnippet: (String) -> Unit,
    onOptimizePangu: () -> Unit,
    onDismiss: () -> Unit,
    forumContext: ForumComposerContext = ForumComposerContext(),
    onForumMarkup: (ForumMarkup) -> Unit = {},
    forumPanel: @Composable (WorkbenchSubPanel) -> Unit = {}
) {
    val palette = LocalPalette.current
    if (LocalIsWebModalActive.current) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.cardSurface,
        contentColor = palette.inkPrimary
    ) {
        WorkbenchDrawerContent(
            subPanel = subPanel,
            forumContext = forumContext,
            onForumMarkup = onForumMarkup,
            forumPanel = forumPanel,
            showBackToMoreTools = showBackToMoreTools,
            onBackToMoreTools = onBackToMoreTools,
            onNavigateSubPanel = onNavigateSubPanel,
            mentionSearchTerm = mentionSearchTerm,
            onMentionSearchTermChange = onMentionSearchTermChange,
            mentionCandidates = mentionCandidates,
            isSearchingMentions = isSearchingMentions,
            mentionError = mentionError,
            onRetryMention = onRetryMention,
            onPickAttachment = onPickAttachment,
            onToggleLinePrefix = onToggleLinePrefix,
            onWrapSelection = onWrapSelection,
            onInsertSnippet = onInsertSnippet,
            onOptimizePangu = onOptimizePangu,
            onDismiss = onDismiss
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WorkbenchDrawerContent(
    subPanel: WorkbenchSubPanel,
    showBackToMoreTools: Boolean,
    onBackToMoreTools: () -> Unit,
    onNavigateSubPanel: (WorkbenchSubPanel) -> Unit,
    mentionSearchTerm: String,
    onMentionSearchTermChange: (String) -> Unit,
    mentionCandidates: List<MentionCandidate>,
    isSearchingMentions: Boolean,
    mentionError: String?,
    onRetryMention: () -> Unit,
    onPickAttachment: () -> Unit,
    onToggleLinePrefix: (String) -> Unit,
    onWrapSelection: (String, String) -> Unit,
    onInsertSnippet: (String) -> Unit,
    onOptimizePangu: () -> Unit,
    onDismiss: () -> Unit,
    forumContext: ForumComposerContext = ForumComposerContext(),
    onForumMarkup: (ForumMarkup) -> Unit = {},
    forumPanel: @Composable (WorkbenchSubPanel) -> Unit = {}
) {
    val palette = LocalPalette.current
    val needsTallSheet = subPanel == WorkbenchSubPanel.EMOJI ||
        subPanel == WorkbenchSubPanel.MENTION ||
        subPanel == WorkbenchSubPanel.CODE_LANG ||
        subPanel == WorkbenchSubPanel.POLL ||
        subPanel == WorkbenchSubPanel.LINK
    LinDoScaledPopupContent {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .then(
                    if (needsTallSheet) Modifier.heightIn(min = 380.dp, max = 580.dp)
                    else Modifier.heightIn(max = 580.dp)
                )
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 统一底部抽屉顶栏（支持子面板返回「更多工具」+ 右侧圆角关闭按钮）
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showBackToMoreTools) {
                    Box(
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(30.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onBackToMoreTools),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = LinDoIcons.ArrowLeft,
                            contentDescription = LinDoComposerCopy.BACK_TO_MORE_TOOLS_DESC.text,
                            modifier = Modifier.size(16.dp),
                            tint = palette.inkPrimary
                        )
                    }
                }
                Text(
                    text = subPanel.title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.inkPrimary,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = LinDoIcons.Close,
                        contentDescription = LinDoComposerCopy.CLOSE_DRAWER_DESC.text,
                        modifier = Modifier.size(16.dp),
                        tint = palette.inkSecondary
                    )
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)

            when (subPanel) {
                WorkbenchSubPanel.FEATURE, WorkbenchSubPanel.TEMPLATES, WorkbenchSubPanel.QUOTE_POST, WorkbenchSubPanel.AI_CONTENT,
                WorkbenchSubPanel.CHART, WorkbenchSubPanel.DATE_TIME, WorkbenchSubPanel.WRAP -> forumPanel(subPanel)
                WorkbenchSubPanel.MORE_TOOLS -> {
                    val formatTools = remember(onNavigateSubPanel, onWrapSelection, onInsertSnippet, onOptimizePangu) {
                        listOf(
                            WorkbenchDrawerToolItem(LinDoComposerCopy.PANEL_HEADINGS.text, LinDoIcons.Heading) { onNavigateSubPanel(WorkbenchSubPanel.HEADINGS) },
                            WorkbenchDrawerToolItem(LinDoComposerCopy.TOOLBAR_BOLD.text, LinDoIcons.Bold) { onWrapSelection("**", "**") },
                            WorkbenchDrawerToolItem(LinDoComposerCopy.TOOL_ITALIC.text, LinDoIcons.Italic) { onWrapSelection("*", "*") },
                            WorkbenchDrawerToolItem(LinDoComposerCopy.TOOL_INLINE_CODE.text, LinDoIcons.Code) { onWrapSelection("`", "`") },
                            WorkbenchDrawerToolItem(LinDoComposerCopy.TOOL_STRIKETHROUGH.text, LinDoIcons.Edit) { onWrapSelection("~~", "~~") },
                            WorkbenchDrawerToolItem(LinDoComposerCopy.TOOL_KBD.text, LinDoIcons.CpuChip) { onWrapSelection("<kbd>", "</kbd>") },
                            WorkbenchDrawerToolItem(LinDoComposerCopy.TOOL_DIVIDER.text, LinDoIcons.Sliders) { onInsertSnippet("\n\n---\n\n") },
                            WorkbenchDrawerToolItem(LinDoComposerCopy.TOOL_PANGU_SPACE.text, LinDoIcons.Sparkles) { onOptimizePangu() }
                        )
                    }
                    val blockTools = remember(onToggleLinePrefix, onNavigateSubPanel, onWrapSelection, onPickAttachment) {
                        listOf(
                            WorkbenchDrawerToolItem(LinDoComposerCopy.TOOL_QUOTE_BLOCK.text, LinDoIcons.Quote) { onToggleLinePrefix("> ") },
                            WorkbenchDrawerToolItem(LinDoComposerCopy.TOOL_BULLET_LIST.text, LinDoIcons.ListBullet) { onToggleLinePrefix("- ") },
                            WorkbenchDrawerToolItem(LinDoComposerCopy.TOOL_TASK_LIST.text, LinDoIcons.CheckSquare) { onToggleLinePrefix("- [ ] ") },
                            WorkbenchDrawerToolItem(LinDoComposerCopy.TOOLBAR_CODE_BLOCK.text, LinDoIcons.Terminal) { onNavigateSubPanel(WorkbenchSubPanel.CODE_LANG) },
                            WorkbenchDrawerToolItem(LinDoComposerCopy.PANEL_CALLOUT.text, LinDoIcons.InfoCircle) { onNavigateSubPanel(WorkbenchSubPanel.CALLOUT) },
                            WorkbenchDrawerToolItem(LinDoComposerCopy.TOOL_DETAILS_PANEL.text, LinDoIcons.Layers) { onNavigateSubPanel(WorkbenchSubPanel.DETAILS_SPOILER) },
                            WorkbenchDrawerToolItem(LinDoComposerCopy.TOOL_SPOILER_BLUR.text, LinDoIcons.EyeOff) { onWrapSelection("[spoiler]", "[/spoiler]") },
                            WorkbenchDrawerToolItem(LinDoComposerCopy.TOOL_UPLOAD_ATTACHMENT.text, LinDoIcons.Paperclip) { onPickAttachment() }
                        )
                    }
                    val advancedTools = buildList {
                        fun tool(label: String, icon: ImageVector, action: () -> Unit) {
                            add(WorkbenchDrawerToolItem(label, icon, onClick = action))
                        }
                        if (UserApiKeyAuthManager.currentUser?.canUseTemplates != false) {
                            tool(WorkbenchSubPanel.FEATURE.title, LinDoIcons.Link) { onNavigateSubPanel(WorkbenchSubPanel.FEATURE) }
                            tool(WorkbenchSubPanel.TEMPLATES.title, LinDoIcons.FileText) { onNavigateSubPanel(WorkbenchSubPanel.TEMPLATES) }
                        }
                        if (forumContext.quoteFloor != null) tool(WorkbenchSubPanel.QUOTE_POST.title, LinDoIcons.Quote) { onNavigateSubPanel(WorkbenchSubPanel.QUOTE_POST) }
                        tool(LinDoComposerCopy.PANEL_INSERT_TABLE.text, LinDoIcons.Table) { onNavigateSubPanel(WorkbenchSubPanel.TABLE) }
                        tool(LinDoComposerCopy.PANEL_CREATE_POLL.text, LinDoIcons.BarChartPoll) { onNavigateSubPanel(WorkbenchSubPanel.POLL) }
                        tool(WorkbenchSubPanel.AI_CONTENT.title, LinDoIcons.Sparkles) { onNavigateSubPanel(WorkbenchSubPanel.AI_CONTENT) }
                        if (forumContext.firstPost) tool(LinDoComposerCopy.TOOL_AUTO_TOC.text, LinDoIcons.BookOpen) { onForumMarkup(ForumMarkup.Toc) }
                        tool(platformCopy("插入滚动内容", "Chèn nội dung cuộn"), LinDoIcons.FileText) { onForumMarkup(ForumMarkup.Scroll) }
                        tool(LinDoComposerCopy.TOOL_MATH_FORMULA.text, LinDoIcons.Bolt) { onWrapSelection("\n$$\n", "\n$$\n") }
                        tool(platformCopy("Mermaid 图表", "Biểu đồ Mermaid"), LinDoIcons.KanbanBoard) { onForumMarkup(ForumMarkup.Mermaid) }
                        tool(platformCopy("Graphviz 图表", "Biểu đồ Graphviz"), LinDoIcons.KanbanBoard) { onForumMarkup(ForumMarkup.Graphviz) }
                        tool(WorkbenchSubPanel.CHART.title, LinDoIcons.BarChartPoll) { onNavigateSubPanel(WorkbenchSubPanel.CHART) }
                        tool(WorkbenchSubPanel.DATE_TIME.title, LinDoIcons.Calendar) { onNavigateSubPanel(WorkbenchSubPanel.DATE_TIME) }
                        tool(platformCopy("添加脚注", "Thêm chú thích cuối"), LinDoIcons.Edit) { onForumMarkup(ForumMarkup.Footnote) }
                        tool(WorkbenchSubPanel.WRAP.title, LinDoIcons.Layers) { onNavigateSubPanel(WorkbenchSubPanel.WRAP) }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        WorkbenchToolGridSection(LinDoComposerCopy.SECTION_INTERACTIVE_AND_EXT.text, advancedTools)
                        WorkbenchToolGridSection(LinDoComposerCopy.SECTION_BLOCKS_AND_LISTS.text, blockTools)
                        WorkbenchToolGridSection(LinDoComposerCopy.SECTION_TEXT_TYPOGRAPHY.text, formatTools)
                    }
                }

                WorkbenchSubPanel.FORMAT, WorkbenchSubPanel.HEADINGS -> {
                    val headingItems = remember {
                        listOf(
                            LinDoComposerCopy.HEADING_H1.text to "# ",
                            LinDoComposerCopy.HEADING_H2.text to "## ",
                            LinDoComposerCopy.HEADING_H3.text to "### ",
                            LinDoComposerCopy.HEADING_H4.text to "#### "
                        )
                    }
                    val headingRows = remember(headingItems) { headingItems.chunked(2) }
                    Column(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        headingRows.forEachIndexed { rowIdx, rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                rowItems.forEachIndexed { colIdx, (title, prefix) ->
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 46.dp)
                                            .clickable { onToggleLinePrefix(prefix) }
                                            .padding(horizontal = 10.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = prefix.trim(),
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.inkTertiary
                                        )
                                        Text(
                                            text = title,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = palette.inkPrimary,
                                            maxLines = 1,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (colIdx < 1) {
                                        Box(
                                            modifier = Modifier
                                                .width(0.5.dp)
                                                .height(22.dp)
                                                .background(palette.hairline)
                                        )
                                    }
                                }
                            }
                            if (rowIdx < headingRows.lastIndex) {
                                HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
                            }
                        }
                    }
                }

                WorkbenchSubPanel.QUOTE_LIST, WorkbenchSubPanel.CALLOUT -> {
                    val calloutItems = remember {
                        listOf(
                            LinDoComposerCopy.CALLOUT_NOTE.text to "NOTE",
                            LinDoComposerCopy.CALLOUT_TIP.text to "TIP",
                            LinDoComposerCopy.CALLOUT_IMPORTANT.text to "IMPORTANT",
                            LinDoComposerCopy.CALLOUT_WARNING.text to "WARNING",
                            LinDoComposerCopy.CALLOUT_CAUTION.text to "CAUTION"
                        )
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        calloutItems.forEachIndexed { idx, (title, kind) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                                    .clickable { onWrapSelection("\n> [!$kind]\n> ", "\n") }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(LinDoIcons.InfoCircle, contentDescription = null, modifier = Modifier.size(15.dp), tint = palette.inkSecondary)
                                Text(
                                    text = title,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.inkPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (idx < calloutItems.lastIndex) {
                                HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
                            }
                        }
                    }
                }

                WorkbenchSubPanel.CODE_LANG -> {
                    val languages = remember {
                        listOf(
                            LinDoComposerCopy.GENERIC_CODE_BLOCK.text to "",
                            "Kotlin" to "kotlin",
                            "Python" to "python",
                            "Bash / Shell" to "bash",
                            "JavaScript" to "javascript",
                            "TypeScript" to "typescript",
                            "JSON" to "json",
                            "YAML" to "yaml",
                            "Rust" to "rust",
                            "Go" to "go",
                            "SQL" to "sql",
                            "HTML / XML" to "html",
                            "Dockerfile" to "dockerfile",
                            "Mermaid" to "mermaid",
                            "Java" to "java",
                            "C / C++" to "cpp"
                        )
                    }
                    val langRows = remember(languages) { languages.chunked(2) }
                    Column(
                        modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                    ) {
                        langRows.forEachIndexed { rowIdx, rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                rowItems.forEachIndexed { colIdx, (label, lang) ->
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 46.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .pointerHoverIcon(PointerIcon.Hand)
                                            .clickable {
                                                onWrapSelection("\n```$lang\n", "\n```\n")
                                            }
                                            .padding(horizontal = 10.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (lang.isEmpty()) LinDoIcons.Code else LinDoIcons.Terminal,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = palette.inkSecondary
                                        )
                                        Text(
                                            text = label,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = palette.inkPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (colIdx < 1) {
                                        Box(
                                            modifier = Modifier
                                                .width(0.5.dp)
                                                .height(22.dp)
                                                .background(palette.hairline)
                                        )
                                    }
                                }
                                if (rowItems.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                            if (rowIdx < langRows.lastIndex) {
                                HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
                            }
                        }
                    }
                }

                WorkbenchSubPanel.LINK -> {
                    var linkTab by remember(subPanel) { mutableStateOf(WorkbenchLinkTab.QUOTE_POST) }
                    var topicSearchQuery by remember { mutableStateOf("") }
                    var topicCandidates by remember { mutableStateOf<List<CommunitySearchResult>>(emptyList()) }
                    var defaultLatestPool by remember { mutableStateOf<List<CommunitySearchResult>>(emptyList()) }
                    var isSearchingTopics by remember { mutableStateOf(false) }
                    var linkSearchError by remember { mutableStateOf<String?>(null) }
                    var linkSearchRetryNonce by remember { mutableIntStateOf(0) }
                    val openInAppWebUrl = LocalOpenInAppWebUrl.current
                    val linkSiteVerifyVer = do_.linux.lindo.ui.components.LocalSiteVerificationRestoreVersion.current
                    val linkNetRestoreVer = LocalLinDoNetworkRestoreVersion.current
                    var baselineLinkSiteVerifyVer by remember { mutableIntStateOf(linkSiteVerifyVer) }
                    var baselineLinkNetRestoreVer by remember { mutableIntStateOf(linkNetRestoreVer) }
                    LaunchedEffect(linkSiteVerifyVer, linkNetRestoreVer) {
                        val siteRestored = linkSiteVerifyVer != baselineLinkSiteVerifyVer
                        val netRestored = linkNetRestoreVer != baselineLinkNetRestoreVer
                        baselineLinkSiteVerifyVer = linkSiteVerifyVer
                        baselineLinkNetRestoreVer = linkNetRestoreVer
                        if ((siteRestored || netRestored) && linkSearchError != null) {
                            linkSearchRetryNonce++
                        }
                    }
                    var linkTitle by remember { mutableStateOf("") }
                    var linkUrl by remember { mutableStateOf("") }

                    var handledLinkSearchRetryNonce by remember { mutableIntStateOf(0) }
                    LaunchedEffect(topicSearchQuery, linkTab, linkSearchRetryNonce) {
                        if (linkTab != WorkbenchLinkTab.QUOTE_POST) return@LaunchedEffect
                        val isExplicitRetry = linkSearchRetryNonce != handledLinkSearchRetryNonce
                        handledLinkSearchRetryNonce = linkSearchRetryNonce
                        if (isExplicitRetry) {
                            LinuxDoRepository.prepareForManualRecovery()
                        }
                        val q = topicSearchQuery.trim()
                        if (q.isBlank()) {
                            linkSearchError = null
                            if (defaultLatestPool.isNotEmpty() && !isExplicitRetry) {
                                topicCandidates = defaultLatestPool.take(15)
                                return@LaunchedEffect
                            }
                            isSearchingTopics = true
                            try {
                                val latest = LinuxDoRepository.fetchTopics("latest.json")
                                val mapped = latest.map { item ->
                                    CommunitySearchResult(
                                        topicId = item.id,
                                        postNumber = 1,
                                        title = item.title,
                                        blurb = item.excerpt.orEmpty(),
                                        username = item.originalPoster.username,
                                        avatarTemplate = item.originalPoster.avatarTemplate,
                                        createdAtText = item.lastPostedAt,
                                        categoryName = item.categoryName,
                                        categoryColorHex = item.categoryColorHex,
                                        likeCount = item.likeCount,
                                        postsCount = item.postsCount
                                    )
                                }
                                defaultLatestPool = mapped
                                topicCandidates = mapped.take(15)
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (err: Exception) {
                                linkSearchError = err.message ?: LinDoComposerCopy.LOAD_RECENT_TOPICS_FAILED.text
                                topicCandidates = emptyList()
                            } finally {
                                isSearchingTopics = false
                            }
                        } else {
                            if (!isExplicitRetry) {
                                delay(280L)
                            }
                            isSearchingTopics = true
                            linkSearchError = null
                            try {
                                val remote = LinuxDoRepository.searchTopicsForLinkPicker(q)
                                if (remote.isNotEmpty()) {
                                    topicCandidates = remote
                                } else {
                                    val localMatches = defaultLatestPool.filter {
                                        it.title.contains(q, ignoreCase = true) ||
                                            it.blurb.contains(q, ignoreCase = true) ||
                                            it.username.contains(q, ignoreCase = true)
                                    }
                                    topicCandidates = localMatches.take(15)
                                }
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (err: Exception) {
                                val localMatches = defaultLatestPool.filter {
                                    it.title.contains(q, ignoreCase = true) ||
                                        it.blurb.contains(q, ignoreCase = true) ||
                                        it.username.contains(q, ignoreCase = true)
                                }
                                if (localMatches.isNotEmpty()) {
                                    topicCandidates = localMatches.take(15)
                                } else {
                                    topicCandidates = emptyList()
                                    linkSearchError = err.message ?: LinDoComposerCopy.SEARCH_FAILED_LATER.text
                                }
                            } finally {
                                isSearchingTopics = false
                            }
                        }
                    }

                    val linkTabs = WorkbenchLinkTab.entries
                    LinDoSectionTabs(
                        labels = linkTabs.map { it.labelCopy.text },
                        selectedIndex = linkTab.ordinal,
                        fontSize = 14.sp
                    ) { idx -> linkTabs.getOrNull(idx)?.let { linkTab = it } }
                    HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)

                    if (linkTab == WorkbenchLinkTab.QUOTE_POST) {
                        WorkbenchCompactInputBox(
                            value = topicSearchQuery,
                            onValueChange = { topicSearchQuery = it },
                            placeholder = LinDoComposerCopy.SEARCH_TOPICS_PLACEHOLDER.text,
                            leadingIcon = LinDoIcons.Search,
                            modifier = Modifier.fillMaxWidth().testTag("composer_link_quote_search_input")
                        )
                        if (isSearchingTopics) {
                            Box(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                LinDoLoadingIndicator(label = LinDoCommonCopy.SEARCHING.text)
                            }
                        } else if (linkSearchError != null && topicCandidates.isEmpty()) {
                            val errText = linkSearchError.orEmpty()
                            val needsVerify = errText.isSiteVerificationError()
                            Box(
                                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                LinDoStatePanel(
                                    state = LinDoMascotState.NetworkError,
                                    detail = errText,
                                    onRetry = {
                                        linkSearchRetryNonce++
                                    },
                                    actionLabel = LinDoCommonCopy.RETRY.text,
                                    showActionIcon = !needsVerify,
                                    emphasizeAction = needsVerify,
                                    onVerify = openInAppWebUrl?.let { openUrl -> { openUrl("https://linux.do/challenge#lindo-verify") } }
                                )
                            }
                        } else if (topicCandidates.isEmpty()) {
                            Box(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                LinDoEmptyState(message = LinDoComposerCopy.NO_MATCHING_POSTS.text)
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                contentPadding = PaddingValues(vertical = 2.dp)
                            ) {
                                itemsIndexed(topicCandidates, key = { idx, it -> "${it.topicId}_${it.postNumber}_$idx" }) { index, item ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .pointerHoverIcon(PointerIcon.Hand)
                                            .clickable {
                                                val suffix = if (item.postNumber > 1) "/${item.postNumber}" else ""
                                                val url = "https://linux.do/t/topic/${item.topicId}$suffix"
                                                val safeTitle = item.title.replace("[", "\\[").replace("]", "\\]")
                                                onInsertSnippet("[$safeTitle]($url) ")
                                            }
                                            .padding(vertical = 11.dp, horizontal = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = LinDoIcons.Link,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = palette.brandGold
                                        )
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Text(
                                                text = item.title,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = palette.inkPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                if (item.categoryName.isNotBlank()) {
                                                    Text(
                                                        text = item.categoryName,
                                                        fontSize = 11.5.sp,
                                                        color = palette.inkSecondary,
                                                        maxLines = 1
                                                    )
                                                }
                                                if (item.username.isNotBlank()) {
                                                    Text(
                                                        text = LinDoCommonCopy.AT_USERNAME.format(item.username),
                                                        fontSize = 11.5.sp,
                                                        color = palette.inkTertiary,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                        Icon(
                                            imageVector = LinDoIcons.Plus,
                                            contentDescription = LinDoCommonCopy.INSERT.text,
                                            modifier = Modifier.size(15.dp),
                                            tint = palette.inkTertiary
                                        )
                                    }
                                    if (index < topicCandidates.lastIndex) {
                                        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
                                    }
                                }
                            }
                        }
                    } else {
                        var linkError by remember { mutableStateOf(false) }
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(LinDoComposerCopy.LINK_URL_LABEL.text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = if (linkError) MaterialTheme.colorScheme.error else palette.inkSecondary)
                                    if (linkError) {
                                        Text(
                                            LinDoComposerCopy.INVALID_HTTP_URL_HINT.text,
                                            color = MaterialTheme.colorScheme.error,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                                WorkbenchCompactInputBox(
                                    value = linkUrl,
                                    onValueChange = { linkUrl = it; linkError = false },
                                    placeholder = "https://...",
                                    leadingIcon = LinDoIcons.Globe,
                                    isError = linkError,
                                    modifier = Modifier.fillMaxWidth().testTag("composer_link_external_url_input")
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(LinDoComposerCopy.LINK_TEXT_LABEL.text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = palette.inkSecondary)
                                WorkbenchCompactInputBox(
                                    value = linkTitle,
                                    onValueChange = { linkTitle = it },
                                    placeholder = LinDoComposerCopy.LINK_TEXT_OPTIONAL_PLACEHOLDER.text,
                                    leadingIcon = LinDoIcons.Edit,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            WorkbenchPrimarySheetButton(
                                label = LinDoComposerCopy.PANEL_INSERT_LINK.text,
                                icon = LinDoIcons.Link,
                                onClick = {
                                    val address = linkUrl.trim()
                                    val normalized = if (address.isNotBlank() && !address.startsWith("http://", true) && !address.startsWith("https://", true)) {
                                        "https://$address"
                                    } else address
                                    val uri = runCatching { java.net.URI(normalized) }.getOrNull()
                                    val valid = uri != null && !uri.host.isNullOrBlank() &&
                                        (uri.scheme.equals("https", true) || uri.scheme.equals("http", true))
                                    if (!valid) {
                                        linkError = true
                                    } else {
                                        val title = linkTitle.trim().ifBlank { normalized }
                                            .replace("[", "\\[").replace("]", "\\]")
                                        onInsertSnippet("[$title](<$normalized>) ")
                                    }
                                }
                            )
                        }
                    }
                }

                WorkbenchSubPanel.DETAILS_SPOILER -> {
                    var summaryTitle by remember { mutableStateOf("") }
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        WorkbenchCompactInputBox(
                            value = summaryTitle,
                            onValueChange = { summaryTitle = it },
                            placeholder = LinDoComposerCopy.DETAILS_SUMMARY_PLACEHOLDER.text,
                            leadingIcon = LinDoIcons.Layers,
                            modifier = Modifier.fillMaxWidth()
                        )
                        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .clickable {
                                    val title = summaryTitle
                                        .replace(Regex("[\\r\\n]+"), " ")
                                        .replace("]", "")
                                        .trim()
                                        .ifBlank { LinDoComposerCopy.DEFAULT_DETAILS_SUMMARY.text }
                                        .replace('"', '”')
                                    onWrapSelection("\n[details=\"$title\"]\n", "\n[/details]\n")
                                }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(LinDoIcons.Layers, contentDescription = null, modifier = Modifier.size(16.dp), tint = palette.activeChipText)
                            Text(LinDoComposerCopy.INSERT_DETAILS_BTN.text, fontSize = 13.8.sp, fontWeight = FontWeight.Medium, color = palette.inkPrimary, modifier = Modifier.weight(1f))
                            Icon(LinDoIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(14.dp), tint = palette.inkTertiary)
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .clickable { onWrapSelection("[spoiler]", "[/spoiler]") }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(LinDoIcons.EyeOff, contentDescription = null, modifier = Modifier.size(16.dp), tint = palette.inkSecondary)
                            Text(LinDoComposerCopy.INSERT_SPOILER_BTN.text, fontSize = 13.8.sp, fontWeight = FontWeight.Medium, color = palette.inkPrimary, modifier = Modifier.weight(1f))
                            Icon(LinDoIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(14.dp), tint = palette.inkTertiary)
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
                    }
                }

                WorkbenchSubPanel.TABLE -> {
                    var cols by remember { mutableStateOf(3) }
                    var rows by remember { mutableStateOf(3) }
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(LinDoComposerCopy.TABLE_COLS_LABEL.text, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = palette.inkPrimary, modifier = Modifier.weight(1f))
                            IconButton(
                                enabled = cols > 2,
                                onClick = { if (cols > 2) cols-- },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(LinDoIcons.Minus, LinDoComposerCopy.DECREASE_COLS_DESC.text, Modifier.size(15.dp), tint = if (cols > 2) palette.inkPrimary else palette.inkTertiary)
                            }
                            Text(
                                text = "$cols",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.inkPrimary,
                                modifier = Modifier.widthIn(min = 28.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                            IconButton(
                                enabled = cols < 6,
                                onClick = { if (cols < 6) cols++ },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(LinDoIcons.Plus, LinDoComposerCopy.INCREASE_COLS_DESC.text, Modifier.size(15.dp), tint = if (cols < 6) palette.inkPrimary else palette.inkTertiary)
                            }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(LinDoComposerCopy.TABLE_ROWS_LABEL.text, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = palette.inkPrimary, modifier = Modifier.weight(1f))
                            IconButton(
                                enabled = rows > 2,
                                onClick = { if (rows > 2) rows-- },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(LinDoIcons.Minus, LinDoComposerCopy.DECREASE_ROWS_DESC.text, Modifier.size(15.dp), tint = if (rows > 2) palette.inkPrimary else palette.inkTertiary)
                            }
                            Text(
                                text = "$rows",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.inkPrimary,
                                modifier = Modifier.widthIn(min = 28.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                            IconButton(
                                enabled = rows < 8,
                                onClick = { if (rows < 8) rows++ },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(LinDoIcons.Plus, LinDoComposerCopy.INCREASE_ROWS_DESC.text, Modifier.size(15.dp), tint = if (rows < 8) palette.inkPrimary else palette.inkTertiary)
                            }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
                        WorkbenchPrimarySheetButton(
                            label = LinDoComposerCopy.INSERT_TABLE_DIM_BTN.format(rows, cols),
                            icon = LinDoIcons.Table,
                            onClick = {
                                val header = (1..cols).joinToString(" | ", prefix = "| ", postfix = " |") { platformCopy("列 $it", "Cột $it") }
                                val divider = (1..cols).joinToString(" | ", prefix = "| ", postfix = " |") { "---" }
                                val body = (1..rows).joinToString("\n") { r ->
                                    (1..cols).joinToString(" | ", prefix = "| ", postfix = " |") { c -> platformCopy("内容 ${r}-${c}", "Nội dung ${r}-${c}") }
                                }
                                onInsertSnippet("\n$header\n$divider\n$body\n")
                            }
                        )
                    }
                }

                WorkbenchSubPanel.POLL -> {
                    var pollTitle by remember { mutableStateOf("") }
                    var pollType by remember { mutableStateOf(WorkbenchPollType.REGULAR) }
                    var pollResults by remember { mutableStateOf(WorkbenchPollResultsVisibility.ALWAYS) }
                    var pollPublic by remember { mutableStateOf(true) }
                    var pollOptionsText by remember { mutableStateOf(LinDoComposerCopy.POLL_DEFAULT_OPTIONS.text) }
                    var numMin by remember { mutableIntStateOf(1) }
                    var numMax by remember { mutableIntStateOf(10) }
                    var numStep by remember { mutableIntStateOf(1) }
                    var pollSubmitAttempted by remember { mutableStateOf(false) }
                    val parsedOpts = remember(pollOptionsText) {
                        pollOptionsText.lines().map { it.trim() }.filter { it.isNotBlank() }
                    }
                    val canInsertPoll = if (pollType == WorkbenchPollType.NUMBER) {
                        numMin in 1 until numMax && numMax <= 20 && numStep >= 1
                    } else {
                        parsedOpts.size >= 2
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            WorkbenchPollType.entries.forEach { pt ->
                                WorkbenchToolChip(
                                    label = pt.labelCopy.text,
                                    active = pollType == pt,
                                    onClick = { pollType = pt }
                                )
                            }
                            WorkbenchPollResultsVisibility.entries.forEach { pr ->
                                WorkbenchToolChip(
                                    label = pr.labelCopy.text,
                                    active = pollResults == pr,
                                    onClick = { pollResults = pr }
                                )
                            }
                            WorkbenchToolChip(
                                label = if (pollPublic) LinDoComposerCopy.POLL_PUBLIC_VOTERS.text else LinDoComposerCopy.POLL_ANONYMOUS_VOTERS.text,
                                active = pollPublic,
                                onClick = { pollPublic = !pollPublic }
                            )
                        }
                        WorkbenchCompactInputBox(
                            value = pollTitle,
                            onValueChange = { pollTitle = it },
                            placeholder = LinDoComposerCopy.POLL_TITLE_PLACEHOLDER.text,
                            leadingIcon = LinDoIcons.BarChartPoll,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (pollType == WorkbenchPollType.NUMBER) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.subtleSurface.copy(alpha = 0.7f))
                                    .border(0.5.dp, palette.hairline, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(LinDoComposerCopy.POLL_MIN_LABEL.text, fontSize = 13.2.sp, fontWeight = FontWeight.Medium, color = palette.inkPrimary, modifier = Modifier.weight(1f))
                                    IconButton(
                                        enabled = numMin > 1,
                                        onClick = { if (numMin > 1) numMin-- },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(LinDoIcons.Minus, LinDoComposerCopy.DECREASE_MIN_DESC.text, Modifier.size(14.dp), tint = if (numMin > 1) palette.inkPrimary else palette.inkTertiary)
                                    }
                                    Text("$numMin", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.inkPrimary, modifier = Modifier.widthIn(min = 28.dp), textAlign = TextAlign.Center)
                                    IconButton(
                                        enabled = numMin < numMax - 1,
                                        onClick = {
                                            if (numMin < numMax - 1) {
                                                numMin++
                                                if (numStep > numMax - numMin) numStep = (numMax - numMin).coerceAtLeast(1)
                                            }
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(LinDoIcons.Plus, LinDoComposerCopy.INCREASE_MIN_DESC.text, Modifier.size(14.dp), tint = if (numMin < numMax - 1) palette.inkPrimary else palette.inkTertiary)
                                    }
                                }
                                HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
                                Row(
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(LinDoComposerCopy.POLL_MAX_LABEL.text, fontSize = 13.2.sp, fontWeight = FontWeight.Medium, color = palette.inkPrimary, modifier = Modifier.weight(1f))
                                    IconButton(
                                        enabled = numMax > numMin + 1,
                                        onClick = {
                                            if (numMax > numMin + 1) {
                                                numMax--
                                                if (numStep > numMax - numMin) numStep = (numMax - numMin).coerceAtLeast(1)
                                            }
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(LinDoIcons.Minus, LinDoComposerCopy.DECREASE_MAX_DESC.text, Modifier.size(14.dp), tint = if (numMax > numMin + 1) palette.inkPrimary else palette.inkTertiary)
                                    }
                                    Text("$numMax", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.inkPrimary, modifier = Modifier.widthIn(min = 28.dp), textAlign = TextAlign.Center)
                                    IconButton(
                                        enabled = numMax < 20,
                                        onClick = { if (numMax < 20) numMax++ },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(LinDoIcons.Plus, LinDoComposerCopy.INCREASE_MAX_DESC.text, Modifier.size(14.dp), tint = if (numMax < 20) palette.inkPrimary else palette.inkTertiary)
                                    }
                                }
                                HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
                                val maxStep = (numMax - numMin).coerceAtLeast(1)
                                Row(
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(LinDoComposerCopy.POLL_STEP_LABEL.text, fontSize = 13.2.sp, fontWeight = FontWeight.Medium, color = palette.inkPrimary, modifier = Modifier.weight(1f))
                                    IconButton(
                                        enabled = numStep > 1,
                                        onClick = { if (numStep > 1) numStep-- },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(LinDoIcons.Minus, LinDoComposerCopy.DECREASE_STEP_DESC.text, Modifier.size(14.dp), tint = if (numStep > 1) palette.inkPrimary else palette.inkTertiary)
                                    }
                                    Text("$numStep", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.inkPrimary, modifier = Modifier.widthIn(min = 28.dp), textAlign = TextAlign.Center)
                                    IconButton(
                                        enabled = numStep < maxStep,
                                        onClick = { if (numStep < maxStep) numStep++ },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(LinDoIcons.Plus, LinDoComposerCopy.INCREASE_STEP_DESC.text, Modifier.size(14.dp), tint = if (numStep < maxStep) palette.inkPrimary else palette.inkTertiary)
                                    }
                                }
                            }
                        } else {
                            val showOptionsError = pollSubmitAttempted && parsedOpts.size < 2
                            val optionsErrorColor = MaterialTheme.colorScheme.error
                            val optionsShape = RoundedCornerShape(10.dp)
                            val optionsStyle = TextStyle(
                                fontSize = 13.5.sp,
                                lineHeight = 20.sp,
                                color = palette.inkPrimary
                            )
                            Box(modifier = Modifier.fillMaxWidth()) {
                                BasicTextField(
                                    value = pollOptionsText,
                                    onValueChange = {
                                        do_.linux.lindo.core.network.NetworkPolicyEngine.noteUserTyping()
                                        pollOptionsText = it
                                    },
                                    textStyle = optionsStyle,
                                    cursorBrush = SolidColor(if (showOptionsError) optionsErrorColor else palette.brandGold),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 110.dp, max = 160.dp)
                                        .background(palette.subtleSurface.copy(alpha = 0.7f), optionsShape)
                                        .border(
                                            width = if (showOptionsError) 0.9.dp else 0.5.dp,
                                            color = if (showOptionsError) optionsErrorColor.copy(alpha = 0.72f) else palette.hairline,
                                            shape = optionsShape
                                        )
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    decorationBox = { inner ->
                                        LinDoInputDecoration(
                                            empty = pollOptionsText.isEmpty(),
                                            placeholder = LinDoComposerCopy.POLL_OPTIONS_PLACEHOLDER.text,
                                            textStyle = optionsStyle,
                                            placeholderColor = if (showOptionsError && pollOptionsText.isEmpty()) optionsErrorColor.copy(alpha = 0.75f) else palette.inkSecondary,
                                            modifier = Modifier.fillMaxWidth(),
                                            alignment = Alignment.TopStart,
                                            placeholderLines = 3,
                                            innerTextField = inner
                                        )
                                    }
                                )
                                if (showOptionsError) {
                                    Text(
                                        text = LinDoComposerCopy.POLL_MIN_OPTIONS_HINT.text,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = optionsErrorColor,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(horizontal = 10.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                        WorkbenchPrimarySheetButton(
                            label = LinDoComposerCopy.INSERT_POLL_BTN.text,
                            icon = LinDoIcons.BarChartPoll,
                            enabled = true,
                            onClick = {
                                if (!canInsertPoll) {
                                    pollSubmitAttempted = true
                                    return@WorkbenchPrimarySheetButton
                                }
                                val bbCode = buildWorkbenchPollBbCode(
                                    pollType = pollType,
                                    pollResults = pollResults,
                                    pollPublic = pollPublic,
                                    pollTitle = pollTitle,
                                    options = parsedOpts,
                                    numMin = numMin,
                                    numMax = numMax,
                                    numStep = numStep
                                )
                                if (bbCode != null) {
                                    onInsertSnippet(bbCode)
                                }
                            }
                        )
                    }
                }

                WorkbenchSubPanel.EMOJI -> {
                    var emojiQuery by remember { mutableStateOf("") }
                    var selectedGroupKey by remember { mutableStateOf("official_reactions") }
                    val emojiCatalogVer = LinuxDoEmojiCatalog.catalogVersion

                    LaunchedEffect(Unit) {
                        if (!LinuxDoEmojiCatalog.hasSyncedServerEmojis()) {
                            LinuxDoRepository.syncSiteEmojis()
                        }
                    }

                    val groups = remember(emojiCatalogVer) { LinuxDoEmojiCatalog.getPickerGroups() }
                    val selectedGroupIdx = remember(groups, selectedGroupKey) {
                        groups.indexOfFirst {
                            it.id == selectedGroupKey ||
                                it.iconKey == selectedGroupKey ||
                                it.labelZh == selectedGroupKey
                        }.let { if (it >= 0) it else 0 }
                    }
                    val debouncedEmojiQuery by rememberDebouncedValue(emojiQuery, delayMs = 140L)
                    val defaultGroupItems = remember(selectedGroupIdx, groups) {
                        groups.getOrNull(selectedGroupIdx)?.items.orEmpty()
                    }
                    val searchedEmojiItems by androidx.compose.runtime.produceState(
                        initialValue = emptyList<do_.linux.lindo.core.site.LinuxDoEmojiItem>(),
                        debouncedEmojiQuery,
                        emojiCatalogVer
                    ) {
                        val q = debouncedEmojiQuery.trim()
                        value = if (q.isEmpty()) {
                            emptyList()
                        } else {
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                LinuxDoEmojiCatalog.searchEmojis(q)
                            }
                        }
                    }
                    val activeItems = if (debouncedEmojiQuery.isNotBlank()) searchedEmojiItems else defaultGroupItems

                    WorkbenchCompactInputBox(
                        value = emojiQuery,
                        onValueChange = { emojiQuery = it },
                        placeholder = LinDoComposerCopy.SEARCH_EMOJIS_PLACEHOLDER.text,
                        leadingIcon = LinDoIcons.Search,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (emojiQuery.isBlank() && groups.isNotEmpty()) {
                        LinDoEmojiGroupTabs(groups, selectedGroupIdx.coerceIn(groups.indices), fontSize = 13.sp) { idx ->
                            groups.getOrNull(idx)?.let { grp -> selectedGroupKey = grp.id }
                        }
                    }

                    if (activeItems.isEmpty()) {
                        Box(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            LinDoEmptyState(message = LinDoComposerCopy.NO_MATCHING_EMOJIS.text)
                        }
                    } else {
                        val rows = remember(activeItems) { activeItems.chunked(7) }
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            contentPadding = PaddingValues(vertical = 4.dp)
                        ) {
                            itemsIndexed(rows, key = { idx, _ -> idx }) { _, rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    rowItems.forEach { item ->
                                        val isCustomImage = !item.customUrl.isNullOrBlank() || item.unicode == null
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(42.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    val snippet = if (isCustomImage) {
                                                        ":${item.shortcode}: "
                                                    } else {
                                                        "${item.unicode} "
                                                    }
                                                    onInsertSnippet(snippet)
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (isCustomImage) {
                                                var imgFailed by remember(item.resolvedImageUrl) { mutableStateOf(false) }
                                                if (imgFailed) {
                                                    Text(
                                                        text = item.unicode ?: item.shortcode.take(3),
                                                        fontSize = 11.sp,
                                                        color = palette.inkSecondary,
                                                        maxLines = 1
                                                    )
                                                } else {
                                                    AsyncImage(
                                                        model = item.resolvedImageUrl,
                                                        contentDescription = item.shortcode,
                                                        contentScale = ContentScale.Fit,
                                                        onError = { imgFailed = true },
                                                        modifier = Modifier.size(25.dp)
                                                    )
                                                }
                                            } else {
                                                Text(
                                                    text = item.unicode.orEmpty(),
                                                    fontSize = 20.sp
                                                )
                                            }
                                        }
                                    }
                                    repeat((7 - rowItems.size).coerceAtLeast(0)) {
                                        Spacer(modifier = Modifier.weight(1f).height(42.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                WorkbenchSubPanel.MENTION -> {
                    WorkbenchCompactInputBox(
                        value = mentionSearchTerm,
                        onValueChange = onMentionSearchTermChange,
                        placeholder = LinDoComposerCopy.SEARCH_USERS_PLACEHOLDER.text,
                        leadingIcon = LinDoIcons.AtSign,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (mentionError != null) {
                        LinDoLoadFailure(mentionError, onRetryMention)
                    } else if (isSearchingMentions) {
                        Box(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            LinDoLoadingIndicator(label = LinDoCommonCopy.SEARCHING.text)
                        }
                    } else if (mentionCandidates.isEmpty()) {
                        Box(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            LinDoEmptyState(message = LinDoComposerCopy.NO_MATCHING_USERS.text)
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(vertical = 4.dp)
                        ) {
                            itemsIndexed(mentionCandidates, key = { _, c -> c.handle }) { idx, cand ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .rowClickable { onInsertSnippet("@${cand.handle} ") }
                                        .padding(vertical = 10.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    SmartAvatar(
                                        username = cand.handle,
                                        avatarTemplate = cand.avatarUrl,
                                        animatedAvatar = null,
                                        size = 34.dp,
                                        enableAnimations = false
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = cand.displayName.ifBlank { cand.handle },
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.inkPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = LinDoCommonCopy.AT_USERNAME.format(cand.handle),
                                            fontSize = 12.sp,
                                            color = palette.inkSecondary,
                                            maxLines = 1
                                        )
                                    }
                                    Icon(
                                        imageVector = LinDoIcons.Plus,
                                        contentDescription = LinDoComposerCopy.TOOLBAR_MENTION.text,
                                        modifier = Modifier.size(15.dp),
                                        tint = palette.inkTertiary
                                    )
                                }
                                if (idx < mentionCandidates.lastIndex) {
                                    HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
                                }
                            }
                        }
                    }
                }

                WorkbenchSubPanel.NONE -> {}
            }
        }
    }
}

@Composable
internal fun WorkbenchToolGridSection(
    sectionTitle: String,
    items: List<WorkbenchDrawerToolItem>
) {
    val palette = LocalPalette.current
    val rows = remember(items) { items.chunked(2) }
    Column(
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = sectionTitle,
            fontSize = 11.8.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.inkSecondary,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
        )
        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
        rows.forEachIndexed { rowIdx, rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                rowItems.forEachIndexed { colIdx, item ->
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 46.dp)
                            .clickable(onClick = item.onClick)
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            modifier = Modifier.size(16.dp),
                            tint = if (item.accent) palette.brandGold else palette.inkSecondary
                        )
                        Text(
                            text = item.label,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (colIdx < 1) {
                        Box(
                            modifier = Modifier
                                .width(0.5.dp)
                                .height(22.dp)
                                .background(palette.hairline)
                        )
                    }
                }
                if (rowItems.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
            if (rowIdx < rows.lastIndex) {
                HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
            }
        }
    }
}

@Composable
internal fun WorkbenchPrimarySheetButton(
    label: String,
    icon: ImageVector,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val palette = LocalPalette.current
    val contentTint = if (enabled) palette.activeChipText else palette.inkTertiary.copy(alpha = 0.5f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(
            onClick = onClick,
            enabled = enabled,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = contentTint
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = contentTint
            )
        }
    }
}

@Composable
internal fun WorkbenchCompactInputBox(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    isError: Boolean = false,
    modifier: Modifier = Modifier,
    onSearch: (() -> Unit)? = null
) {
    val palette = LocalPalette.current
    val errorColor = MaterialTheme.colorScheme.error
    val boxShape = RoundedCornerShape(8.dp)
    val inputStyle = TextStyle(
        fontSize = 12.5.sp,
        lineHeight = 16.sp,
        color = palette.inkPrimary,
        fontWeight = FontWeight.Medium
    )
    Row(
        modifier = modifier
            .heightIn(min = 40.dp)
            .background(palette.subtleSurface.copy(alpha = 0.7f), boxShape)
            .border(
                width = if (isError) 0.9.dp else 0.5.dp,
                color = if (isError) errorColor.copy(alpha = 0.72f) else palette.hairline,
                shape = boxShape
            )
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = if (isError) errorColor else palette.inkTertiary
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        var fieldValue by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
        val syncedFieldValue = if (fieldValue.text == value) {
            fieldValue
        } else {
            TextFieldValue(value, TextRange(value.length))
        }
        BasicTextField(
            value = syncedFieldValue,
            onValueChange = { next ->
                do_.linux.lindo.core.network.NetworkPolicyEngine.noteUserTyping(
                    imeComposing = next.composition != null
                )
                val normalized = ImeInputGuard.normalizeSingleLine(next)
                fieldValue = normalized
                onValueChange(normalized.text)
            },
            singleLine = true,
            keyboardOptions = if (onSearch == null) KeyboardOptions.Default else KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = if (onSearch == null) KeyboardActions.Default else KeyboardActions(onSearch = {
                if (ImeInputGuard.canSubmitAction(syncedFieldValue)) onSearch()
            }),
            textStyle = inputStyle,
            cursorBrush = SolidColor(if (isError) errorColor else palette.brandGold),
            modifier = Modifier
                .weight(1f),
            decorationBox = { inner ->
                LinDoInputDecoration(
                    value.isEmpty(), placeholder, inputStyle,
                    if (isError && value.isEmpty()) errorColor.copy(alpha = 0.75f) else palette.inkSecondary,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    innerTextField = inner
                )
            }
        )
        if (value.isNotEmpty()) {
            Spacer(modifier = Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable { onValueChange("") },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = LinDoIcons.Close,
                    contentDescription = LinDoCommonCopy.CLEAR.text,
                    modifier = Modifier.size(12.dp),
                    tint = palette.inkTertiary
                )
            }
        }
    }
}

@Composable
internal fun WorkbenchToolChip(
    label: String,
    active: Boolean = false,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    val palette = LocalPalette.current
    val isEmphasized = active || highlighted
    val textCol = if (isEmphasized) palette.activeChipText else palette.inkSecondary
    Column(
        modifier = Modifier
            .heightIn(min = 28.dp)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = label,
            color = textCol,
            fontSize = 12.2.sp,
            fontWeight = if (isEmphasized) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false
        )
        Spacer(modifier = Modifier.height(2.dp))
        Box(
            modifier = Modifier
                .width(10.dp)
                .height(2.dp)
                .clip(CircleShape)
                .background(if (isEmphasized) palette.tabIndicatorColor else Color.Transparent)
        )
    }
}

internal fun resolveRetryFilterMode(
    currentMode: TopicRepliesFilterMode,
    failedTarget: TopicRepliesFilterMode?
): TopicRepliesFilterMode =
    failedTarget ?: if (currentMode == TopicRepliesFilterMode.ONLY_OP) TopicRepliesFilterMode.ALL else TopicRepliesFilterMode.ONLY_OP

