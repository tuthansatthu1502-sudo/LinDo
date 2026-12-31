// @contract
// Owned state:    none (stateless/local Compose top bars, bottom controls & PM invite dialog)
// Inputs/Events:  TopicReaderFloatingTopBar, TopicReaderFloatingBottomActions, TopicPmInviteDialog, collapse/close/pin buttons
// Forbidden:      direct network policy engines or global mutable singletons
// Log tag:        [android.ui.reader_bars]
// Targeted test:  scripts/fast-verify.sh --compose-only

package do_.linux.lindo.ui.reader
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.*
import do_.linux.lindo.ui.navigation.*
import do_.linux.lindo.ui.theme.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.copy.*
import do_.linux.lindo.core.model.PostItemModel
import do_.linux.lindo.core.discourse.MentionCandidate
import do_.linux.lindo.core.compose.*
import do_.linux.lindo.core.site.PinnedTopicEntry
import do_.linux.lindo.core.site.PinnedTopicsStore
import do_.linux.lindo.core.model.TopicRepliesFilterMode
import do_.linux.lindo.ui.components.LinDoIcons
import lindo.composeapp.generated.resources.*
import do_.linux.lindo.ui.components.SmartAvatar

@Composable
internal fun TopicReaderFloatingTopBar(
    modifier: Modifier,
    topicId: Int,
    horizontalCenterInset: Dp,
    showBackButton: Boolean,
    isFeedPaneCollapsed: Boolean,
    showCollapsedTitleInTopBar: Boolean,
    expandTopBarTitle: Boolean,
    resolvedTitle: String,
    pinMetadata: PinnedTopicEntry,
    filterMode: TopicRepliesFilterMode,
    hasLoadedDetail: Boolean,
    hasLoadError: Boolean,
    isReaderRefreshing: Boolean,
    readerLastRefreshFailed: Boolean,
    isBookmarked: Boolean,
    showTopMoreMenu: Boolean,
    onTopOverlayHeightsPx: (liveHeightPx: Int, collapsedHeightPx: Int) -> Unit,
    onBack: () -> Unit,
    onToggleFeedPaneCollapse: (() -> Unit)?,
    onTitlePillClick: () -> Unit,
    onCloseTopic: (() -> Unit)?,
    onRefreshClick: () -> Unit,
    onBookmarkClick: () -> Unit,
    onToggleMoreMenu: () -> Unit,
    secondaryStrips: @Composable () -> Unit
) {
    val palette = LocalPalette.current
    val extraHeightHolder = remember { ReaderTopBarExtraHeightHolder() }
    val collapsedModeLabel = when (filterMode) {
        TopicRepliesFilterMode.ONLY_OP -> LinDoReaderCopy.OP_ONLY_MODE.text
        TopicRepliesFilterMode.SUMMARY -> LinDoReaderCopy.HOT_REPLIES_MODE.text
        TopicRepliesFilterMode.ALL -> LinDoReaderCopy.TOPIC_HEADER_TITLE.text
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds()
            .onSizeChanged {
                val extraPx = extraHeightHolder.value.coerceIn(0, it.height)
                onTopOverlayHeightsPx(it.height, it.height - extraPx)
            }
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(
                start = ReaderActionMargin + horizontalCenterInset,
                end = ReaderActionMargin + horizontalCenterInset,
                top = 6.dp,
                bottom = 6.dp
            )
            .testTag("topic_reader_top_glass_bar"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ExpandableFloatingReaderTopBarRow(
            showCollapsedTitleInTopBar = showCollapsedTitleInTopBar,
            expandTopBarTitle = expandTopBarTitle,
            resolvedTitle = resolvedTitle,
            collapsedModeLabel = collapsedModeLabel,
            retreatExtraOffset = 16.dp + horizontalCenterInset,
            extraHeightHolder = extraHeightHolder,
            onTitlePillClick = onTitlePillClick,
            leadingButton = when {
                showBackButton -> ({
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(42.dp)
                            .floatingGlass(palette, CircleShape)
                    ) {
                        Icon(
                            imageVector = LinDoIcons.ArrowLeft,
                            contentDescription = LinDoCommonCopy.BACK.text,
                            modifier = Modifier.size(19.dp),
                            tint = palette.inkPrimary
                        )
                    }
                })
                onToggleFeedPaneCollapse != null -> ({
                    FeedPaneCollapseHeaderButton(
                        isFeedPaneCollapsed = isFeedPaneCollapsed,
                        onClick = onToggleFeedPaneCollapse,
                        modifier = Modifier.size(42.dp)
                    )
                })
                else -> null
            },
            closeButton = onCloseTopic?.let { close ->
                { ReaderCloseButton(size = 32.dp, onClick = close) }
            },
            trailingCapsule = {
                Row(
                    modifier = Modifier
                        .height(42.dp)
                        .floatingGlass(palette, CircleShape)
                        .clip(CircleShape)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("reader_refresh_btn")
                            .clip(CircleShape)
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable(enabled = !isReaderRefreshing, onClick = onRefreshClick),
                        contentAlignment = Alignment.Center
                    ) {
                        LinDoRefreshActionIcon(
                            isRefreshing = isReaderRefreshing,
                            contentDescription = LinDoCommonCopy.REFRESH.text,
                            size = 18.5.dp,
                            tint = palette.inkSecondary,
                            refreshingTint = palette.brandGold,
                            failed = readerLastRefreshFailed || hasLoadError,
                            resetKey = topicId
                        )
                    }
                    ReaderPinTopicButton(
                        metadata = pinMetadata,
                        hasLoadedDetail = hasLoadedDetail
                    )
                    TonalCircleIconButton(
                        icon = if (isBookmarked) LinDoIcons.BookmarkFilled else LinDoIcons.Bookmark,
                        contentDescription = LinDoReaderCopy.BOOKMARK_ACTION.text,
                        tint = if (isBookmarked) palette.brandGold else palette.inkSecondary,
                        onClick = onBookmarkClick
                    )
                    TonalCircleIconButton(
                        icon = LinDoIcons.MoreHoriz,
                        contentDescription = LinDoReaderCopy.MORE_ACTIONS_DESC.text,
                        tint = if (showTopMoreMenu) palette.brandGold else palette.inkSecondary,
                        onClick = onToggleMoreMenu
                    )
                }
            }
        )
        secondaryStrips()
    }
}

@Composable
internal fun TopicReaderFloatingBottomActions(
    modifier: Modifier,
    controlsBottom: Dp,
    navigationPillHeight: Dp,
    resumedFloorBanner: Int?,
    replyReturnFloor: Int?,
    canQuickEditMainPost: Boolean,
    isDetailInitialLoading: Boolean,
    loadingOpEdit: Boolean,
    isReplyLocked: Boolean,
    isTopicArchived: Boolean,
    readerAuthorized: Boolean,
    lotteryReplyLabel: String?,
    showQuickImmersive: Boolean = true,
    jumpControlsEnabled: Boolean,
    onFloatingActionsWidth: ((Dp) -> Unit)?,
    onFloatingActionsHeight: (Dp) -> Unit,
    onBackToTopClick: () -> Unit,
    onReturnFloorClick: (Int) -> Unit,
    onJumpToFirstCommentClick: () -> Unit = {},
    showJumpToFirstComment: Boolean = false,
    onQuickEditMainPost: () -> Unit,
    onToggleImmersiveReader: () -> Unit = {},
    onOpenTopicReply: () -> Unit,
    floorCounter: @Composable (Modifier) -> Unit
) {
    val palette = LocalPalette.current
    val density = LocalDensity.current
    DisposableEffect(onFloatingActionsWidth) {
        onDispose { onFloatingActionsWidth?.invoke(0.dp) }
    }
    Column(
        modifier = modifier
            .padding(end = ReaderActionMargin, bottom = controlsBottom)
            .onSizeChanged {
                with(density) {
                    onFloatingActionsHeight(it.height.toDp())
                    onFloatingActionsWidth?.invoke(it.width.toDp())
                }
            },
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        resumedFloorBanner?.let { resumedFloor ->
            Row(
                modifier = Modifier
                    .testTag("topic_resume_floor_pill")
                    .floatingGlass(palette)
                    .padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = platformCopy("已定位到上次查看的第 $resumedFloor 楼", "Đã đến tầng #$resumedFloor xem lần trước"),
                    fontSize = 12.sp,
                    color = palette.inkSecondary
                )
                Text(
                    text = platformCopy("回主楼", "Về bài chính"),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.activeChipText,
                    modifier = Modifier
                        .testTag("topic_resume_back_to_top_btn")
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = jumpControlsEnabled, onClick = onBackToTopClick)
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }
        }
        replyReturnFloor?.let { floor ->
            TextButton(
                onClick = { onReturnFloorClick(floor) },
                enabled = jumpControlsEnabled,
                modifier = Modifier.floatingGlass(palette)
            ) { Text(LinDoReaderCopy.RETURN_TO_FLOOR.format(floor), color = palette.inkPrimary) }
        }
        if (showJumpToFirstComment) {
            JumpToFirstCommentPill(
                enabled = jumpControlsEnabled,
                inFloatingGlass = true,
                onClick = onJumpToFirstCommentClick
            )
        }
        Row(
            modifier = Modifier.heightIn(min = navigationPillHeight),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (canQuickEditMainPost && !isDetailInitialLoading) {
                Row(
                    modifier = Modifier
                        .height(48.dp)
                        .floatingGlass(palette)
                        .clip(CircleShape)
                        .testTag("op_quick_edit_topic_button")
                        .clickable(enabled = !loadingOpEdit, onClick = onQuickEditMainPost)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = LinDoIcons.Edit,
                        contentDescription = platformCopy("编辑主贴", "Sửa bài viết"),
                        modifier = Modifier.size(15.dp),
                        tint = palette.brandGold
                    )
                    Text(
                        text = if (loadingOpEdit) platformCopy("加载…", "Đang tải…") else platformCopy("主贴", "Bài chính"),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.inkPrimary,
                        maxLines = 1
                    )
                }
            }
            floorCounter(Modifier.floatingGlass(palette))
            TopicReaderFloatingReplyAndImmersiveCapsule(
                showQuickImmersive = showQuickImmersive,
                isDetailInitialLoading = isDetailInitialLoading,
                isReplyLocked = isReplyLocked,
                isTopicArchived = isTopicArchived,
                readerAuthorized = readerAuthorized,
                lotteryReplyLabel = lotteryReplyLabel,
                onToggleImmersiveReader = onToggleImmersiveReader,
                onOpenTopicReply = onOpenTopicReply
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TopicPmInviteDialog(
    query: String,
    onQueryChange: (String) -> Unit,
    error: String?,
    searching: Boolean,
    busy: Boolean,
    candidates: List<MentionCandidate>,
    onInvite: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val cleanInput = query.trim().removePrefix("@")
    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismiss() },
        sheetState = sheetState,
        containerColor = palette.cardSurface,
        contentColor = palette.inkPrimary,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 8.dp, top = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = platformCopy("邀请成员加入私信", "Mời thành viên vào tin nhắn riêng"),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.inkPrimary,
                    modifier = Modifier.weight(1f)
                )
                IconButton(enabled = !busy, onClick = onDismiss) {
                    Icon(
                        imageVector = LinDoIcons.Close,
                        contentDescription = LinDoCommonCopy.CANCEL.text,
                        modifier = Modifier.size(18.dp),
                        tint = palette.inkSecondary
                    )
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .heightIn(min = 42.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.subtleSurface)
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = LinDoIcons.Search,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = palette.inkTertiary
                )
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            text = platformCopy("输入用户名搜索并邀请…", "Nhập tên người dùng để tìm và mời…"),
                            fontSize = 13.5.sp,
                            color = palette.inkTertiary,
                            maxLines = 1
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        enabled = !busy,
                        textStyle = TextStyle(color = palette.inkPrimary, fontSize = 14.sp),
                        cursorBrush = SolidColor(palette.activeChipText),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pm_invite_search_input")
                    )
                }
                if (query.isNotEmpty() && !busy) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .clickable { onQueryChange("") },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = LinDoIcons.Close,
                            contentDescription = platformCopy("清除", "Xóa"),
                            modifier = Modifier.size(14.dp),
                            tint = palette.inkTertiary
                        )
                    }
                }
            }

            error?.let { err ->
                Text(
                    text = err,
                    fontSize = 12.sp,
                    color = Color(0xFFEF4444),
                    modifier = Modifier.padding(horizontal = 18.dp)
                )
            }

            if (searching) {
                Text(
                    text = platformCopy("正在搜索用户…", "Đang tìm người dùng…"),
                    fontSize = 12.5.sp,
                    color = palette.inkTertiary,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
                )
            } else if (candidates.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    candidates.forEach { candidate ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.subtleSurface)
                                .clickable(enabled = !busy) { onInvite(candidate.handle) }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SmartAvatar(
                                username = candidate.handle,
                                avatarTemplate = candidate.avatarUrl,
                                animatedAvatar = null,
                                size = 30.dp,
                                enableAnimations = false
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = candidate.displayName.ifBlank { candidate.handle },
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.inkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "@${candidate.handle}",
                                    fontSize = 12.sp,
                                    color = palette.inkTertiary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(palette.activeChipBg)
                                    .padding(horizontal = 12.dp, vertical = 5.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (busy) platformCopy("邀请中…", "Đang mời…") else platformCopy("邀请", "Mời"),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.activeChipText
                                )
                            }
                        }
                    }
                }
            } else if (cleanInput.isNotEmpty()) {
                Text(
                    text = platformCopy("未找到匹配建议，可直接点击下方按钮按用户名邀请", "Không có gợi ý phù hợp, bấm nút bên dưới để mời theo tên người dùng"),
                    fontSize = 12.sp,
                    color = palette.inkTertiary,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(enabled = !busy, onClick = onDismiss) {
                    Text(LinDoCommonCopy.CANCEL.text, color = palette.inkSecondary)
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (cleanInput.isNotBlank() && !busy) palette.publishBtnBg
                            else palette.subtleSurface
                        )
                        .clickable(enabled = cleanInput.isNotBlank() && !busy, role = Role.Button) {
                            onInvite(cleanInput)
                        }
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (busy) platformCopy("邀请中…", "Đang mời…") else platformCopy("发送邀请", "Gửi lời mời"),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (cleanInput.isNotBlank() && !busy) palette.publishBtnContent else palette.inkTertiary
                    )
                }
            }
        }
    }
}

@Composable
internal fun FeedPaneCollapseHeaderButton(
    isFeedPaneCollapsed: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.size(48.dp)
) {
    val palette = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val tint = when {
        isFeedPaneCollapsed -> palette.brandGold
        pressed || focused -> palette.inkPrimary
        hovered -> androidx.compose.ui.graphics.lerp(palette.inkSecondary, palette.inkPrimary, 0.6f)
        else -> palette.inkSecondary
    }
    Box(
        modifier = modifier
            .testTag("reader_toggle_feed_pane_btn")
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (isFeedPaneCollapsed) LinDoIcons.PanelLeftOpen else LinDoIcons.PanelLeftClose,
            contentDescription = if (isFeedPaneCollapsed) platformCopy("展开话题列表", "Mở danh sách chủ đề") else platformCopy("收起话题列表", "Thu gọn danh sách chủ đề"),
            modifier = Modifier.size(21.dp),
            tint = tint
        )
    }
}

@Composable
internal fun ReaderPaneCollapseHeaderButton(
    isReaderPaneCollapsed: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.size(32.dp)
) {
    val palette = LocalPalette.current
    Box(
        modifier = modifier
            .clip(CircleShape)
            .testTag("feed_toggle_reader_pane_btn")
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (isReaderPaneCollapsed) LinDoIcons.PanelRightOpen else LinDoIcons.PanelRightClose,
            contentDescription = if (isReaderPaneCollapsed) platformCopy("展开阅读区", "Mở rộng vùng đọc") else platformCopy("收起阅读区", "Thu gọn vùng đọc"),
            modifier = Modifier.size(18.dp),
            tint = palette.inkSecondary
        )
    }
}

@Composable
internal fun ReaderCloseButton(size: Dp, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val tint = when {
        pressed || focused -> palette.inkPrimary
        hovered -> androidx.compose.ui.graphics.lerp(palette.inkSecondary, palette.inkPrimary, 0.6f)
        else -> palette.inkSecondary
    }
    Box(
        modifier = Modifier.size(size)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(LinDoIcons.Close, platformCopy("关闭当前帖子", "Đóng bài hiện tại"), Modifier.size(19.dp), tint = tint)
    }
}

@Composable
internal fun ReaderPinTopicButton(
    metadata: PinnedTopicEntry,
    hasLoadedDetail: Boolean
) {
    val palette = LocalPalette.current
    val isPinned = PinnedTopicsStore.isPinned(metadata.topicId)
    LaunchedEffect(metadata, hasLoadedDetail, isPinned) {
        if (hasLoadedDetail && isPinned && metadata.title.isNotBlank()) {
            PinnedTopicsStore.updateMetadataIfPinned(
                topicId = metadata.topicId,
                title = metadata.title,
                categoryName = metadata.categoryName,
                categoryColorHex = metadata.categoryColorHex,
                categoryRestricted = metadata.categoryRestricted,
                tags = metadata.tags,
                authorUsername = metadata.authorUsername,
                authorAvatarTemplate = metadata.authorAvatarTemplate,
                opVerified = metadata.opVerified
            )
        }
    }
    TonalCircleIconButton(
        icon = if (isPinned) LinDoIcons.PinFilled else LinDoIcons.Pin,
        contentDescription = if (isPinned) platformCopy("取消固定帖子", "Bỏ ghim chủ đề") else platformCopy("固定帖子", "Chủ đề đã ghim"),
        tint = if (isPinned) palette.brandGold else palette.inkSecondary,
        modifier = Modifier.testTag("reader_pin_btn"),
        onClick = {
            PinnedTopicsStore.toggle(
                topicId = metadata.topicId,
                title = metadata.title,
                categoryName = metadata.categoryName,
                categoryColorHex = metadata.categoryColorHex,
                categoryRestricted = metadata.categoryRestricted,
                tags = metadata.tags,
                authorUsername = metadata.authorUsername,
                authorAvatarTemplate = metadata.authorAvatarTemplate,
                opVerified = metadata.opVerified
            )
        }
    )
}

@Composable
internal fun TonalCircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .size(36.dp)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(19.dp),
            tint = tint
        )
    }
}

internal const val OfficialModeratorIcon = "https://cdn.ldstatic.com/svg-sprite/linux.do/icon/shield-halved.svg"

/**
 * Linux.do Web 帖子/评论楼层 (`article.onscreen-post`)：
 * - 头部：作者、身份信息、相对时间与当前楼层。
 * - 正文：干净通透的 AST 渲染（引用块、代码高亮与一键复制、配图、折叠块）
 * - 底部操作栏 (`nav.post-controls`)：
 *   - 左侧：**仅展示该楼层真实收到的表情回应 (`post.reactions`)**，绝不默认塞入未发生的假表情按钮！
 *   - 右侧：Web 风格清爽线性图标操作（`♡` 点赞、`😊+` 展开表情选择器、复制楼层链接、引用 `❝`、回复 `↩`）
 */
internal fun isPostOwnedByAccount(
    post: PostItemModel,
    accountId: Int?,
    accountUsername: String?
): Boolean {
    if (post.yours) return true
    if (accountId != null && accountId > 0 && post.userId > 0) {
        return post.userId == accountId
    }
    return !accountUsername.isNullOrBlank() && post.username.equals(accountUsername, ignoreCase = true)
}

internal fun isPostReactionBlocked(
    post: PostItemModel,
    accountId: Int?,
    accountUsername: String?,
    isDeletedPost: Boolean,
    isTopicArchived: Boolean,
    hasMyReaction: Boolean
): Boolean {
    if (isPostOwnedByAccount(post, accountId, accountUsername)) return true
    if (isDeletedPost || post.isSmallAction || isTopicArchived) return true
    if (!post.canLike && !hasMyReaction) return true
    return false
}

