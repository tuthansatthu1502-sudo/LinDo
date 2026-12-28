package do_.linux.lindo.ui
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.components.*
import do_.linux.lindo.ui.reader.*
import do_.linux.lindo.ui.theme.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.copy.GuestGateScenario
import do_.linux.lindo.core.copy.LinDoReaderCopy
import do_.linux.lindo.core.export.TopicExportEngine
import do_.linux.lindo.core.model.PostItemModel
import do_.linux.lindo.core.model.PostReactionItem
import do_.linux.lindo.core.session.UserApiKeyAuthManager
import do_.linux.lindo.ui.components.LinDoIcons
import do_.linux.lindo.ui.components.LocalRequestGuestLogin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 楼层底栏独立组件（`LD-102` / `#28`）：
 * 1. 从 `CommunityPostFloorCard` 拆出独立 `@Composable`，大幅降低主卡片 JVM 字节码与 DEX 寄存器占用（`AGENTS.md` §5）；
 * 2. 将 `post_child_replies_toggle`（`N 条回复 ⌄`）彻底移出 `horizontalScroll`，强制单行不换行、永不裁剪；
 * 3. 窄屏（`< 460.dp`，或 `< 560.dp` 且 `>= 3` 种表情回应）且同时存在表情回应与子回复时，表情条独占上一行（溢出右侧渐隐提示），
 *    底行左侧专留给 `N 条回复 ⌄`，右侧完整保留 `♡` `🚀` `⋯` `↩` 4 个 48.dp 触控热区。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PostFloorFooterBar(
    post: PostItemModel,
    localReactions: List<PostReactionItem>,
    myReactionId: String?,
    effectiveChildReplyCount: Int,
    showInlineReplies: Boolean,
    onToggleInlineReplies: () -> Unit,
    isReactionBlocked: Boolean,
    isOwnPost: Boolean,
    isDeletedPost: Boolean,
    canComposeBoost: Boolean,
    canDeleteThisPost: Boolean,
    solutionBusy: Boolean,
    showReactionPopover: Boolean,
    onSetShowReactionPopover: (Boolean) -> Unit,
    showBoostComposer: Boolean,
    onSetShowBoostComposer: (Boolean) -> Unit,
    onDismissBoostEmojiPicker: () -> Unit,
    selectedQuote: String?,
    onClearSelectedQuote: () -> Unit,
    originalUrl: String?,
    onToggleReaction: (reactionId: String, emojiFallback: String) -> Unit,
    onRequestLogin: () -> Unit,
    onOpenFlagDialog: () -> Unit,
    onReplyFloor: (PostItemModel) -> Unit,
    onQuoteFloor: (PostItemModel, String?) -> Unit,
    onEditPost: (PostItemModel) -> Unit,
    onDeletePost: (PostItemModel) -> Unit,
    onOpenBookmarkReminder: ((PostItemModel) -> Unit)? = null,
    onInspectReactionUsers: ((Int) -> Unit)? = null,
    onInspectRevisions: ((Int) -> Unit)? = null,
    onToggleAcceptAnswer: ((PostItemModel, Boolean) -> Unit)? = null,
    onCopyFeedback: ((String) -> Unit)? = null
) {
    val palette = LocalPalette.current
    val requestGuestLogin = LocalRequestGuestLogin.current
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var showFloorMoreMenu by remember(post.id) { mutableStateOf(false) }
    var showFloorCopyMenu by remember(post.id) { mutableStateOf(false) }
    var copiedFloorLink by remember(post.id) { mutableStateOf(false) }
    var copiedFloorContent by remember(post.id) { mutableStateOf(false) }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val narrowFooter = maxWidth < 360.dp
        val stackReactionsAbove = localReactions.isNotEmpty() &&
            effectiveChildReplyCount > 0 &&
            (maxWidth < 460.dp || (maxWidth < 560.dp && localReactions.size >= 3))

        if (stackReactionsAbove) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                PostFloorReactionStrip(
                    postNumber = post.postNumber,
                    localReactions = localReactions,
                    myReactionId = myReactionId,
                    isReactionBlocked = isReactionBlocked,
                    onToggleReaction = onToggleReaction,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PostFloorChildRepliesToggle(
                        postNumber = post.postNumber,
                        effectiveChildReplyCount = effectiveChildReplyCount,
                        showInlineReplies = showInlineReplies,
                        onClick = onToggleInlineReplies
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    PostFloorActionButtons(
                        post = post,
                        localReactions = localReactions,
                        myReactionId = myReactionId,
                        isReactionBlocked = isReactionBlocked,
                        isOwnPost = isOwnPost,
                        isDeletedPost = isDeletedPost,
                        canComposeBoost = canComposeBoost,
                        canDeleteThisPost = canDeleteThisPost,
                        solutionBusy = solutionBusy,
                        narrowFooter = narrowFooter,
                        showReactionPopover = showReactionPopover,
                        onSetShowReactionPopover = onSetShowReactionPopover,
                        showBoostComposer = showBoostComposer,
                        onSetShowBoostComposer = onSetShowBoostComposer,
                        onDismissBoostEmojiPicker = onDismissBoostEmojiPicker,
                        showFloorCopyMenu = showFloorCopyMenu,
                        onSetShowFloorCopyMenu = {
                            showFloorCopyMenu = it
                            if (it) showFloorMoreMenu = false
                        },
                        copiedFloorContent = copiedFloorContent,
                        onCopyFloorContent = { asMarkdown ->
                            val copiedText = if (asMarkdown) {
                                TopicExportEngine.cookedHtmlToMarkdown(post.cookedHtml)
                            } else {
                                TopicExportEngine.cookedHtmlToPlainText(post.cookedHtml)
                            }
                            clipboardManager.setText(AnnotatedString(copiedText))
                            copiedFloorContent = true
                            onCopyFeedback?.invoke(
                                if (asMarkdown) platformCopy("已复制本楼 Markdown", "Tòa nhà Markdown này đã được sao chép") else platformCopy("已复制本楼纯文本", "Văn bản đơn giản của tòa nhà này đã được sao chép")
                            )
                            scope.launch {
                                delay(1500L)
                                copiedFloorContent = false
                            }
                        },
                        showFloorMoreMenu = showFloorMoreMenu,
                        onSetShowFloorMoreMenu = {
                            showFloorMoreMenu = it
                            if (it) showFloorCopyMenu = false
                        },
                        copiedFloorLink = copiedFloorLink,
                        onCopyFloorLink = { url ->
                            clipboardManager.setText(AnnotatedString(url))
                            copiedFloorLink = true
                            scope.launch {
                                delay(1500L)
                                copiedFloorLink = false
                            }
                        },
                        selectedQuote = selectedQuote,
                        onClearSelectedQuote = onClearSelectedQuote,
                        originalUrl = originalUrl,
                        onToggleReaction = onToggleReaction,
                        requestGuestLogin = requestGuestLogin,
                        onRequestLogin = onRequestLogin,
                        onOpenFlagDialog = onOpenFlagDialog,
                        onReplyFloor = onReplyFloor,
                        onQuoteFloor = onQuoteFloor,
                        onEditPost = onEditPost,
                        onDeletePost = onDeletePost,
                        onOpenBookmarkReminder = onOpenBookmarkReminder,
                        onInspectReactionUsers = onInspectReactionUsers,
                        onInspectRevisions = onInspectRevisions,
                        onToggleAcceptAnswer = onToggleAcceptAnswer
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (localReactions.isNotEmpty()) {
                        PostFloorReactionStrip(
                            postNumber = post.postNumber,
                            localReactions = localReactions,
                            myReactionId = myReactionId,
                            isReactionBlocked = isReactionBlocked,
                            onToggleReaction = onToggleReaction,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                    if (effectiveChildReplyCount > 0) {
                        if (localReactions.isNotEmpty()) {
                            Text(
                                text = "·",
                                fontSize = 13.sp,
                                color = palette.inkTertiary.copy(alpha = 0.65f),
                                modifier = Modifier.padding(horizontal = 6.dp)
                            )
                        }
                        PostFloorChildRepliesToggle(
                            postNumber = post.postNumber,
                            effectiveChildReplyCount = effectiveChildReplyCount,
                            showInlineReplies = showInlineReplies,
                            onClick = onToggleInlineReplies
                        )
                    }
                }
                PostFloorActionButtons(
                    post = post,
                    localReactions = localReactions,
                    myReactionId = myReactionId,
                    isReactionBlocked = isReactionBlocked,
                    isOwnPost = isOwnPost,
                    isDeletedPost = isDeletedPost,
                    canComposeBoost = canComposeBoost,
                    canDeleteThisPost = canDeleteThisPost,
                    solutionBusy = solutionBusy,
                    narrowFooter = narrowFooter,
                    showReactionPopover = showReactionPopover,
                    onSetShowReactionPopover = onSetShowReactionPopover,
                    showBoostComposer = showBoostComposer,
                    onSetShowBoostComposer = onSetShowBoostComposer,
                    onDismissBoostEmojiPicker = onDismissBoostEmojiPicker,
                    showFloorCopyMenu = showFloorCopyMenu,
                    onSetShowFloorCopyMenu = {
                        showFloorCopyMenu = it
                        if (it) showFloorMoreMenu = false
                    },
                    copiedFloorContent = copiedFloorContent,
                    onCopyFloorContent = { asMarkdown ->
                        val copiedText = if (asMarkdown) {
                            TopicExportEngine.cookedHtmlToMarkdown(post.cookedHtml)
                        } else {
                            TopicExportEngine.cookedHtmlToPlainText(post.cookedHtml)
                        }
                        clipboardManager.setText(AnnotatedString(copiedText))
                        copiedFloorContent = true
                        onCopyFeedback?.invoke(
                            if (asMarkdown) platformCopy("已复制本楼 Markdown", "Tòa nhà Markdown này đã được sao chép") else platformCopy("已复制本楼纯文本", "Văn bản đơn giản của tòa nhà này đã được sao chép")
                        )
                        scope.launch {
                            delay(1500L)
                            copiedFloorContent = false
                        }
                    },
                    showFloorMoreMenu = showFloorMoreMenu,
                    onSetShowFloorMoreMenu = {
                        showFloorMoreMenu = it
                        if (it) showFloorCopyMenu = false
                    },
                    copiedFloorLink = copiedFloorLink,
                    onCopyFloorLink = { url ->
                        clipboardManager.setText(AnnotatedString(url))
                        copiedFloorLink = true
                        scope.launch {
                            delay(1500L)
                            copiedFloorLink = false
                        }
                    },
                    selectedQuote = selectedQuote,
                    onClearSelectedQuote = onClearSelectedQuote,
                    originalUrl = originalUrl,
                    onToggleReaction = onToggleReaction,
                    requestGuestLogin = requestGuestLogin,
                    onRequestLogin = onRequestLogin,
                    onOpenFlagDialog = onOpenFlagDialog,
                    onReplyFloor = onReplyFloor,
                    onQuoteFloor = onQuoteFloor,
                    onEditPost = onEditPost,
                    onDeletePost = onDeletePost,
                    onOpenBookmarkReminder = onOpenBookmarkReminder,
                    onInspectReactionUsers = onInspectReactionUsers,
                    onInspectRevisions = onInspectRevisions,
                    onToggleAcceptAnswer = onToggleAcceptAnswer
                )
            }
        }
    }
}

@Composable
private fun PostFloorReactionStrip(
    postNumber: Int,
    localReactions: List<PostReactionItem>,
    myReactionId: String?,
    isReactionBlocked: Boolean,
    onToggleReaction: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalPalette.current
    val scrollState = rememberScrollState()
    Box(modifier = modifier) {
        Row(
            modifier = Modifier.horizontalScroll(scrollState),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            localReactions.forEach { rItem ->
                val isMine = myReactionId == rItem.id
                Row(
                    modifier = Modifier
                        .height(30.dp)
                        .testTag("post_reaction_chip_${postNumber}_${rItem.id}")
                        .clip(RoundedCornerShape(15.dp))
                        .background(
                            if (isMine) palette.activeChipBg.copy(alpha = 0.65f)
                            else Color.Transparent
                        )
                        .then(if (!isReactionBlocked) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
                        .clickable(enabled = !isReactionBlocked) { onToggleReaction(rItem.id, rItem.emoji) }
                        .padding(horizontal = if (isMine) 8.dp else 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    PostReactionGlyph(
                        reactionId = rItem.id,
                        emojiFallback = rItem.emoji,
                        isSelected = isMine,
                        size = 18.dp
                    )
                    Text(
                        text = "${rItem.count}",
                        fontSize = 13.5.sp,
                        fontWeight = if (isMine) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        color = when {
                            isMine -> palette.brandGold
                            isReactionBlocked -> palette.inkSecondary.copy(alpha = 0.72f)
                            else -> palette.inkSecondary
                        }
                    )
                }
            }
        }
        if (scrollState.canScrollForward && !palette.isLightweight) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(20.dp)
                    .height(30.dp)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(Color.Transparent, palette.cardSurface)
                        )
                    )
            )
        }
    }
}

@Composable
internal fun PostFloorChildRepliesToggle(
    postNumber: Int,
    effectiveChildReplyCount: Int,
    showInlineReplies: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier
            .height(32.dp)
            .testTag("post_child_replies_toggle_$postNumber")
            .clip(RoundedCornerShape(16.dp))
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.5.dp)
    ) {
        Text(
            text = LinDoReaderCopy.CHILD_REPLIES_COUNT.format(effectiveChildReplyCount),
            fontSize = 12.8.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible,
            color = if (showInlineReplies) palette.brandGold else palette.inkSecondary
        )
        Icon(
            imageVector = if (showInlineReplies) LinDoIcons.ChevronUp else LinDoIcons.ChevronDown,
            contentDescription = if (showInlineReplies) LinDoReaderCopy.COLLAPSE_REPLIES.text else null,
            modifier = Modifier.size(13.5.dp),
            tint = if (showInlineReplies) palette.brandGold else palette.inkTertiary
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PostFloorActionButtons(
    post: PostItemModel,
    localReactions: List<PostReactionItem>,
    myReactionId: String?,
    isReactionBlocked: Boolean,
    isOwnPost: Boolean,
    isDeletedPost: Boolean,
    canComposeBoost: Boolean,
    canDeleteThisPost: Boolean,
    solutionBusy: Boolean,
    narrowFooter: Boolean,
    showReactionPopover: Boolean,
    onSetShowReactionPopover: (Boolean) -> Unit,
    showBoostComposer: Boolean,
    onSetShowBoostComposer: (Boolean) -> Unit,
    onDismissBoostEmojiPicker: () -> Unit,
    showFloorCopyMenu: Boolean,
    onSetShowFloorCopyMenu: (Boolean) -> Unit,
    copiedFloorContent: Boolean,
    onCopyFloorContent: (Boolean) -> Unit,
    showFloorMoreMenu: Boolean,
    onSetShowFloorMoreMenu: (Boolean) -> Unit,
    copiedFloorLink: Boolean,
    onCopyFloorLink: (String) -> Unit,
    selectedQuote: String?,
    onClearSelectedQuote: () -> Unit,
    originalUrl: String?,
    onToggleReaction: (String, String) -> Unit,
    requestGuestLogin: ((String, String) -> Unit)?,
    onRequestLogin: () -> Unit,
    onOpenFlagDialog: () -> Unit,
    onReplyFloor: (PostItemModel) -> Unit,
    onQuoteFloor: (PostItemModel, String?) -> Unit,
    onEditPost: (PostItemModel) -> Unit,
    onDeletePost: (PostItemModel) -> Unit,
    onOpenBookmarkReminder: ((PostItemModel) -> Unit)?,
    onInspectReactionUsers: ((Int) -> Unit)?,
    onInspectRevisions: ((Int) -> Unit)?,
    onToggleAcceptAnswer: ((PostItemModel, Boolean) -> Unit)?
) {
    val palette = LocalPalette.current
    val btnSize = if (narrowFooter) 44.dp else 48.dp
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        // 1. 点赞 / 表情表态
        Box(
            modifier = Modifier
                .size(btnSize)
                .testTag("post_like_btn_${post.postNumber}")
                .clip(CircleShape)
                .then(if (!isReactionBlocked) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
                .combinedClickable(
                    enabled = !isReactionBlocked,
                    onClick = {
                        if (isReactionBlocked) return@combinedClickable
                        if (showReactionPopover) {
                            onSetShowReactionPopover(false)
                        } else {
                            val targetId = myReactionId ?: "heart"
                            val targetEmoji = localReactions.firstOrNull { it.id == targetId }?.emoji ?: "❤️"
                            onToggleReaction(targetId, targetEmoji)
                        }
                    },
                    onDoubleClick = {},
                    onLongClick = {
                        if (isReactionBlocked) return@combinedClickable
                        if (!UserApiKeyAuthManager.isAuthorized()) {
                            requestGuestLogin?.invoke(
                                GuestGateScenario.REACTION.titleCopy.text,
                                GuestGateScenario.REACTION.subtitleCopy.text
                            ) ?: onRequestLogin()
                        } else {
                            val next = !showReactionPopover
                            onSetShowReactionPopover(next)
                            if (next) onSetShowBoostComposer(false)
                        }
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            val activeReactionId = myReactionId
            if (activeReactionId != null && activeReactionId != "heart") {
                PostReactionGlyph(
                    reactionId = activeReactionId,
                    emojiFallback = localReactions.firstOrNull { it.id == activeReactionId }?.emoji ?: "❤️",
                    isSelected = true,
                    size = 18.dp
                )
            } else {
                Icon(
                    imageVector = if (activeReactionId != null) LinDoIcons.HeartFilled else LinDoIcons.Heart,
                    contentDescription = if (isOwnPost) LinDoReaderCopy.CANNOT_REACT_OWN_POST.text else LinDoReaderCopy.LIKE_LONG_PRESS_DESC.text,
                    modifier = Modifier.size(19.dp),
                    tint = when {
                        isReactionBlocked -> palette.inkTertiary.copy(alpha = 0.36f)
                        activeReactionId != null -> Color(0xFFE11D48)
                        showReactionPopover -> palette.brandGold
                        else -> palette.inkSecondary
                    }
                )
            }
        }

        // 2. 小火箭 Boost
        if (canComposeBoost) {
            IconButton(
                modifier = Modifier
                    .size(btnSize)
                    .testTag("post_boost_btn_${post.postNumber}"),
                onClick = {
                    val next = !showBoostComposer
                    onSetShowBoostComposer(next)
                    if (next) onSetShowReactionPopover(false)
                    else onDismissBoostEmojiPicker()
                }
            ) {
                Icon(
                    LinDoIcons.BoostRocket,
                    LinDoReaderCopy.ROCKET_BOOST_DESC.text,
                    Modifier.size(20.dp),
                    tint = if (showBoostComposer) palette.accent else palette.inkSecondary
                )
            }
        }

        // 2.5 快捷复制本楼内容（纯文本 / Markdown，保留原 CDN 图片链接）
        Box {
            Box(
                modifier = Modifier
                    .size(btnSize)
                    .testTag("post_copy_btn_${post.postNumber}")
                    .clip(CircleShape)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable { onSetShowFloorCopyMenu(true) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (copiedFloorContent) LinDoIcons.Check else LinDoIcons.Copy,
                    contentDescription = platformCopy("复制本楼内容", "Sao chép nội dung của tòa nhà này"),
                    modifier = Modifier.size(17.5.dp),
                    tint = if (showFloorCopyMenu || copiedFloorContent) palette.brandGold else palette.inkSecondary
                )
            }
            DropdownMenu(
                expanded = showFloorCopyMenu,
                onDismissRequest = { onSetShowFloorCopyMenu(false) },
                modifier = Modifier
                    .testTag("post_copy_menu_${post.postNumber}")
                    .background(palette.cardSurface)
            ) {
                LinDoScaledPopupContent {
                    Column {
                        DropdownMenuItem(
                            modifier = Modifier.testTag("post_copy_plain_${post.postNumber}"),
                            text = { Text(platformCopy("复制纯文本", "Sao chép văn bản thuần túy"), fontSize = 13.5.sp, color = palette.inkPrimary) },
                            leadingIcon = { Icon(LinDoIcons.Copy, null, Modifier.size(16.dp), tint = palette.inkSecondary) },
                            onClick = {
                                onSetShowFloorCopyMenu(false)
                                onCopyFloorContent(false)
                            }
                        )
                        DropdownMenuItem(
                            modifier = Modifier.testTag("post_copy_markdown_${post.postNumber}"),
                            text = { Text(platformCopy("复制 Markdown", "Sao chép Markdown"), fontSize = 13.5.sp, color = palette.inkPrimary) },
                            leadingIcon = { Icon(LinDoIcons.FileText, null, Modifier.size(16.dp), tint = palette.inkSecondary) },
                            onClick = {
                                onSetShowFloorCopyMenu(false)
                                onCopyFloorContent(true)
                            }
                        )
                    }
                }
            }
        }

        if (post.bookmarkedByMe && post.postNumber > 1 && onOpenBookmarkReminder != null && !(narrowFooter && canComposeBoost)) {
            IconButton(onClick = { onOpenBookmarkReminder(post) }, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = LinDoIcons.BookmarkFilled,
                    contentDescription = platformCopy("编辑书签", "Sửa dấu trang"),
                    modifier = Modifier.size(16.dp),
                    tint = palette.brandGold
                )
            }
        }

        // 3. 更多操作按钮 (`⋯`)
        Box {
            Box(
                modifier = Modifier
                    .size(btnSize)
                    .testTag("post_more_btn_${post.postNumber}")
                    .clip(CircleShape)
                    .clickable { onSetShowFloorMoreMenu(true) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (copiedFloorLink) LinDoIcons.Check else LinDoIcons.MoreHoriz,
                    contentDescription = LinDoReaderCopy.MORE_FLOOR_ACTIONS_DESC.text,
                    modifier = Modifier.size(19.dp),
                    tint = if (showFloorMoreMenu || copiedFloorLink) palette.brandGold else palette.inkSecondary
                )
            }

            DropdownMenu(
                expanded = showFloorMoreMenu,
                onDismissRequest = { onSetShowFloorMoreMenu(false) },
                modifier = Modifier.background(palette.cardSurface)
            ) {
                LinDoScaledPopupContent {
                    Column {
                        if (!isReactionBlocked) {
                            DropdownMenuItem(
                                text = { Text(LinDoReaderCopy.EMOJI_REACTION_MENU.text, fontSize = 13.5.sp, color = palette.inkPrimary) },
                                leadingIcon = { Icon(LinDoIcons.Smile, null, Modifier.size(16.dp), tint = palette.inkSecondary) },
                                onClick = {
                                    onSetShowFloorMoreMenu(false)
                                    if (!UserApiKeyAuthManager.isAuthorized()) {
                                        requestGuestLogin?.invoke(
                                            GuestGateScenario.REACTION.titleCopy.text,
                                            GuestGateScenario.REACTION.subtitleCopy.text
                                        ) ?: onRequestLogin()
                                    } else {
                                        onSetShowReactionPopover(true)
                                        onSetShowBoostComposer(false)
                                    }
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(LinDoReaderCopy.QUOTE_THIS_FLOOR_MENU.text, fontSize = 13.5.sp, color = palette.inkPrimary) },
                            leadingIcon = { Icon(LinDoIcons.Quote, null, Modifier.size(16.dp), tint = palette.inkSecondary) },
                            onClick = {
                                onSetShowFloorMoreMenu(false)
                                val selection = selectedQuote
                                onClearSelectedQuote()
                                onQuoteFloor(post, selection)
                            }
                        )
                        if (onOpenBookmarkReminder != null) {
                            DropdownMenuItem(
                                text = { Text(if (post.bookmarkedByMe) platformCopy("编辑书签", "Sửa dấu trang") else platformCopy("收藏本楼", "Đánh dấu tòa nhà này"), fontSize = 13.5.sp, color = palette.inkPrimary) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (post.bookmarkedByMe) LinDoIcons.BookmarkFilled else LinDoIcons.Bookmark,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = if (post.bookmarkedByMe) palette.brandGold else palette.inkSecondary
                                    )
                                },
                                onClick = {
                                    onSetShowFloorMoreMenu(false)
                                    onOpenBookmarkReminder(post)
                                }
                            )
                        }
                        if (onInspectReactionUsers != null && (post.reactions.isNotEmpty() || post.likeCount > 0)) {
                            DropdownMenuItem(
                                text = { Text(platformCopy("查看表态成员", "Xem thành viên đã bày tỏ"), fontSize = 13.5.sp, color = palette.inkPrimary) },
                                leadingIcon = { Icon(LinDoIcons.Users, null, Modifier.size(16.dp), tint = palette.inkSecondary) },
                                onClick = {
                                    onSetShowFloorMoreMenu(false)
                                    onInspectReactionUsers(post.id)
                                }
                            )
                        }
                        if (onInspectRevisions != null && (post.version > 1 || post.canViewEditHistory)) {
                            DropdownMenuItem(
                                text = { Text(platformCopy("编辑历史 (v${post.version})", "Lịch sử chỉnh sửa (v${post.version})"), fontSize = 13.5.sp, color = palette.inkPrimary) },
                                leadingIcon = { Icon(LinDoIcons.FileText, null, Modifier.size(16.dp), tint = palette.inkSecondary) },
                                onClick = {
                                    onSetShowFloorMoreMenu(false)
                                    onInspectRevisions(post.id)
                                }
                            )
                        }
                        if (!originalUrl.isNullOrBlank()) {
                            DropdownMenuItem(
                                text = { Text(LinDoReaderCopy.COPY_FLOOR_LINK_MENU.text, fontSize = 13.5.sp, color = palette.inkPrimary) },
                                leadingIcon = { Icon(LinDoIcons.Link, null, Modifier.size(16.dp), tint = palette.inkSecondary) },
                                onClick = {
                                    onSetShowFloorMoreMenu(false)
                                    onCopyFloorLink(originalUrl)
                                }
                            )
                        }
                        if (!isDeletedPost && post.postNumber > 1 && post.canAcceptAnswer && onToggleAcceptAnswer != null) {
                            val solvedTint = if (palette.isDark) Color(0xFF34D399) else Color(0xFF059669)
                            DropdownMenuItem(
                                enabled = !solutionBusy,
                                text = {
                                    Text(
                                        text = if (post.acceptedAnswer) platformCopy("取消采纳解答", "Hủy chấp nhận câu trả lời") else platformCopy("采纳最佳解答", "Chấp nhận câu trả lời hay nhất"),
                                        fontSize = 13.5.sp,
                                        color = if (post.acceptedAnswer) palette.inkPrimary else solvedTint,
                                        fontWeight = if (post.acceptedAnswer) FontWeight.Normal else FontWeight.Medium
                                    )
                                },
                                leadingIcon = { Icon(LinDoIcons.Check, null, Modifier.size(16.dp), tint = solvedTint) },
                                onClick = {
                                    onSetShowFloorMoreMenu(false)
                                    onToggleAcceptAnswer(post, !post.acceptedAnswer)
                                }
                            )
                        }
                        if (isOwnPost && post.canEdit) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = if (post.postNumber == 1) LinDoReaderCopy.EDIT_TOPIC_MENU.text else LinDoReaderCopy.EDIT_COMMENT_MENU.text,
                                        fontSize = 13.5.sp,
                                        color = palette.inkPrimary
                                    )
                                },
                                leadingIcon = { Icon(LinDoIcons.Edit, null, Modifier.size(16.dp), tint = palette.inkSecondary) },
                                onClick = {
                                    onSetShowFloorMoreMenu(false)
                                    onEditPost(post)
                                }
                            )
                        }
                        if (!isOwnPost && !isDeletedPost) {
                            DropdownMenuItem(
                                text = { Text(LinDoReaderCopy.FLAG_FLOOR_MENU.text, fontSize = 13.5.sp, color = palette.inkPrimary) },
                                leadingIcon = { Icon(LinDoIcons.Flag, null, Modifier.size(16.dp), tint = palette.inkSecondary) },
                                onClick = {
                                    onSetShowFloorMoreMenu(false)
                                    if (!UserApiKeyAuthManager.isAuthorized()) {
                                        requestGuestLogin?.invoke(
                                            platformCopy("登录后举报违规发言", "Đăng nhập để báo cáo nội dung vi phạm"),
                                            platformCopy("登录后可向社区版主反馈垃圾广告或不当内容", "Sau khi đăng nhập có thể báo quảng cáo rác hoặc nội dung không phù hợp cho quản trị viên")
                                        ) ?: onRequestLogin()
                                    } else {
                                        onOpenFlagDialog()
                                    }
                                }
                            )
                        }
                        if (canDeleteThisPost) {
                            DropdownMenuItem(
                                text = { Text(LinDoReaderCopy.DELETE_COMMENT_MENU.text, fontSize = 13.5.sp, color = Color(0xFFEF4444)) },
                                leadingIcon = { Icon(LinDoIcons.Trash, null, Modifier.size(16.dp), tint = Color(0xFFEF4444)) },
                                onClick = {
                                    onSetShowFloorMoreMenu(false)
                                    onDeletePost(post)
                                }
                            )
                        }
                    }
                }
            }
        }

        // 4. 回复本楼 (`↩`)
        Box(
            modifier = Modifier
                .size(btnSize)
                .testTag("post_reply_btn_${post.postNumber}")
                .clip(CircleShape)
                .clickable {
                    val selection = selectedQuote
                    if (selection == null) {
                        onReplyFloor(post)
                    } else {
                        onClearSelectedQuote()
                        onQuoteFloor(post, selection)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = LinDoIcons.Reply,
                contentDescription = if (selectedQuote == null) {
                    LinDoReaderCopy.REPLY_THIS_FLOOR_DESC.text
                } else {
                    LinDoReaderCopy.QUOTE_SELECTED_AND_REPLY.text
                },
                modifier = Modifier.size(18.5.dp),
                tint = palette.inkSecondary
            )
        }
    }
}
