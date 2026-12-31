// @contract
// Owned state:    UI-scoped Compose remember/state (CommunityPostFloor, PostReactionGlyph, CommunityPostContent, BoostInlineContent)
// Inputs/Events:  same package do_.linux.lindo.ui
// Forbidden:      adding business/network policy logic inside UI composables; keep <60KB bytecode per @Composable
// Log tag:        [ui.post_floor]
// Targeted test:  scripts/fast-verify.sh --compose-only

package do_.linux.lindo.ui.reader
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.*
import do_.linux.lindo.ui.dialogs.*
import do_.linux.lindo.ui.navigation.*
import do_.linux.lindo.ui.theme.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import do_.linux.lindo.core.copy.*
import do_.linux.lindo.core.model.BoostInputStats
import do_.linux.lindo.core.model.GrantedBadge
import do_.linux.lindo.core.model.PostItemModel
import do_.linux.lindo.core.model.PostReactionItem
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.network.NetworkRecoveryPolicy
import do_.linux.lindo.core.session.UserApiKeyAuthManager
import do_.linux.lindo.core.compose.*
import do_.linux.lindo.core.render.inlineReplyPreview
import do_.linux.lindo.core.render.DiscourseAstParser
import do_.linux.lindo.core.render.PostBlockNode
import do_.linux.lindo.core.site.LinuxDoEmojiCatalog
import do_.linux.lindo.core.site.LinuxDoSiteRules
import do_.linux.lindo.ui.components.LinDoIcons
import do_.linux.lindo.ui.components.LocalRequestGuestLogin
import do_.linux.lindo.ui.components.LocalSiteVerificationRestoreVersion
import do_.linux.lindo.ui.components.OfficialBadgeArtwork
import do_.linux.lindo.ui.components.PostGrantedBadgeIcon
import lindo.composeapp.generated.resources.*
import do_.linux.lindo.ui.components.SmartAvatar
import do_.linux.lindo.ui.components.UserTitleTag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CommunityPostFloor(
    post: PostItemModel,
    translatedHtml: String? = null,
    repliedPost: PostItemModel? = null,
    streamIds: List<Int> = emptyList(),
    childReplies: List<PostItemModel> = emptyList(),
    initiallyExpandInlineReplies: Boolean = false,
    showInlineRepliesOverride: Boolean? = null,
    onSetShowInlineRepliesOverride: ((Boolean) -> Unit)? = null,
    compactAdjacentReplyQuote: Boolean = false,
    includeRemoteReplies: Boolean = true,
    inlineReplyCache: MutableMap<Int, InlineReplyResult> = remember { mutableStateMapOf() },
    isTopicArchived: Boolean = false,
    isUnread: Boolean = false,
    isJumpTarget: Boolean = false,
    loadingReplyTarget: Boolean = false,
    opUsername: String,
    fontScale: Float,
    enableAnimations: Boolean,
    onInspectBadge: (GrantedBadge) -> Unit,
    onInspectUser: (String) -> Unit,
    onJumpToFloorNumber: (Int) -> Unit = {},
    onEditPost: (PostItemModel) -> Unit = {},
    onDeletePost: (PostItemModel) -> Unit = {},
    onInspectRevisions: ((Int) -> Unit)? = null,
    onInspectReactionUsers: ((Int) -> Unit)? = null,
    onOpenBookmarkReminder: ((PostItemModel) -> Unit)? = null,
    onReplyFloor: (PostItemModel) -> Unit,
    onQuoteFloor: (PostItemModel, String?) -> Unit,
    onRequestLogin: () -> Unit,
    onOpenWebUrl: (String) -> Unit = {},
    originalUrl: String? = null,
    solutionBusy: Boolean = false,
    onToggleAcceptAnswer: ((PostItemModel, Boolean) -> Unit)? = null,
    onCopyFeedback: ((String) -> Unit)? = null,
    highlightedInlineReplyId: Int? = null,
    forceExpandInlineReplies: Boolean = false
) {
    val palette = LocalPalette.current
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val requestGuestLogin = LocalRequestGuestLogin.current

    val isOp = post.isTopicOwner || post.username.equals(opUsername, ignoreCase = true)
    val account = UserApiKeyAuthManager.currentUser
    val accountUsername = LocalCurrentAccountUsername.current ?: account?.username
    val accountId = account?.takeIf { it.username.equals(accountUsername, ignoreCase = true) }
        ?.userId?.takeIf { it > 0 }
    val isOwnPost = isPostOwnedByAccount(post, accountId, accountUsername)
    val isDeletedPost = remember(post.cookedHtml) {
        post.cookedHtml.contains(platformCopy("帖子已被作者删除", "Bài viết đã bị tác giả xóa")) ||
            post.cookedHtml.contains("(post deleted by author)", ignoreCase = true)
    }

    val initialReactionSnap = LinuxDoRepository.getPostReactionSnapshot(post.id)
    var myReactionId by remember(post.id, post.myReactionId, post.likedByMe) {
        mutableStateOf(
            if (initialReactionSnap != null) initialReactionSnap.myReactionId
            else (post.myReactionId ?: if (post.likedByMe) "heart" else null)
        )
    }
    var localReactions by remember(post.id, post.reactions, post.likeCount) {
        mutableStateOf(
            initialReactionSnap?.reactions ?: if (post.reactions.isNotEmpty()) {
                post.reactions
            } else if (post.likeCount > 0) {
                listOf(PostReactionItem(id = "heart", emoji = "❤️", count = post.likeCount))
            } else {
                emptyList()
            }
        )
    }

    val initialBoostSnap = LinuxDoRepository.getPostBoostSnapshot(post.id)
    var localBoosts by remember(post.id, post.boosts, accountUsername) {
        mutableStateOf(initialBoostSnap?.boosts ?: post.boosts)
    }
    var canBoostLocal by remember(post.id, post.canBoost, post.boosts, accountUsername) {
        mutableStateOf(initialBoostSnap?.canBoost ?: post.canBoost)
    }
    val myBoost = localBoosts.firstOrNull { it.isBy(accountId, accountUsername) }
    val canComposeBoost = UserApiKeyAuthManager.isAuthorized() &&
        !isOwnPost &&
        !isDeletedPost &&
        !post.isSmallAction &&
        !isTopicArchived &&
        canBoostLocal &&
        myBoost == null
    var expandedBoostId by remember(post.id) { mutableStateOf<Long?>(null) }
    var boostInputText by remember(post.id) { mutableStateOf("") }
    var showBoostEmojiPicker by remember(post.id) { mutableStateOf(false) }
    var selectedBoostEmojiGroupKey by remember(post.id) { mutableStateOf("official_reactions") }
    var isSubmittingBoost by remember(post.id) { mutableStateOf(false) }
    var isDeletingBoostId by remember(post.id) { mutableStateOf<Long?>(null) }
    var isTogglingReaction by remember(post.id) { mutableStateOf(false) }
    var floorActionError by remember(post.id) { mutableStateOf<String?>(null) }
    val floorKeyboardController = LocalSoftwareKeyboardController.current
    val floorFocusManager = LocalFocusManager.current

    var showReactionPopover by remember(post.id) { mutableStateOf(false) }
    var showBoostComposer by remember(post.id) { mutableStateOf(false) }
    var showInlineRepliesLocal by rememberSaveable(post.id, initiallyExpandInlineReplies) {
        mutableStateOf(initiallyExpandInlineReplies || forceExpandInlineReplies)
    }
    val showInlineReplies = showInlineRepliesOverride ?: showInlineRepliesLocal
    fun setShowInlineReplies(next: Boolean) {
        if (onSetShowInlineRepliesOverride != null) {
            onSetShowInlineRepliesOverride(next)
        } else {
            showInlineRepliesLocal = next
        }
    }
    LaunchedEffect(forceExpandInlineReplies, highlightedInlineReplyId) {
        if (forceExpandInlineReplies) {
            setShowInlineReplies(true)
        }
    }

    BackNavigationBridge.Handler(
        enabled = showBoostEmojiPicker || showBoostComposer || showReactionPopover
    ) {
        when {
            showBoostEmojiPicker -> showBoostEmojiPicker = false
            showBoostComposer -> showBoostComposer = false
            showReactionPopover -> showReactionPopover = false
        }
    }

    val floorVerifyVer = LocalSiteVerificationRestoreVersion.current
    var lastFloorVerifyVer by remember(post.id) { mutableIntStateOf(floorVerifyVer) }
    val manualRetryVersion = PlatformSessionRecovery.manualRetryVersion
    var lastManualRetry by remember(post.id) { mutableIntStateOf(manualRetryVersion) }

    LaunchedEffect(floorActionError) {
        if (floorActionError.isSiteVerificationError()) {
            floorFocusManager.clearFocus(force = true)
            floorKeyboardController?.hide()
        } else if (floorActionError != null) {
            delay(4200L)
            floorActionError = null
        }
    }

    LaunchedEffect(showReactionPopover, showBoostComposer, showBoostEmojiPicker) {
        if ((showReactionPopover || showBoostComposer || showBoostEmojiPicker) && !LinuxDoEmojiCatalog.hasSyncedServerEmojis()) {
            LinuxDoRepository.syncSiteEmojis()
        }
    }

    fun toggleReaction(reactionId: String, emojiChar: String) {
        val reactionBlocked = isPostReactionBlocked(
            post = post,
            accountId = accountId,
            accountUsername = accountUsername,
            isDeletedPost = isDeletedPost,
            isTopicArchived = isTopicArchived,
            hasMyReaction = myReactionId != null
        )
        if (reactionBlocked) return
        if (!UserApiKeyAuthManager.isAuthorized()) {
            requestGuestLogin?.invoke(
                GuestGateScenario.REACTION.titleCopy.text,
                GuestGateScenario.REACTION.subtitleCopy.text
            ) ?: onRequestLogin()
            return
        }
        if (isTogglingReaction) return
        floorActionError = null

        val prevReaction = myReactionId
        val prevReactionsSnapshot = localReactions.toList()
        val currentList = localReactions.toMutableList()

        // 若之前已点过某个表情，先扣减旧表情计数
        if (prevReaction != null) {
            val idx = currentList.indexOfFirst { it.id == prevReaction }
            if (idx >= 0) {
                val item = currentList[idx]
                if (item.count <= 1) currentList.removeAt(idx)
                else currentList[idx] = item.copy(count = item.count - 1)
            }
        }

        if (prevReaction == reactionId) {
            myReactionId = null
        } else {
            myReactionId = reactionId
            val idx = currentList.indexOfFirst { it.id == reactionId }
            if (idx >= 0) {
                val item = currentList[idx]
                currentList[idx] = item.copy(count = item.count + 1)
            } else {
                currentList.add(PostReactionItem(id = reactionId, emoji = emojiChar, count = 1))
            }
        }
        localReactions = currentList
        showReactionPopover = false
        isTogglingReaction = true

        scope.launch {
            try {
                val res = LinuxDoRepository.togglePostReactionDetailed(post.id, reactionId)
                if (res.ok) {
                    if (res.reactions != null) {
                        myReactionId = res.myReactionId
                        localReactions = res.reactions
                    }
                } else {
                    myReactionId = prevReaction
                    localReactions = prevReactionsSnapshot
                    val errMsg = res.errorMessage ?: LinDoReaderCopy.LIKE_OR_REACTION_FAILED.text
                    floorActionError = errMsg
                    if (errMsg.isSiteVerificationError() && !NetworkRecoveryPolicy.enabled && !PlatformSessionRecovery.verifying) {
                        floorFocusManager.clearFocus(force = true)
                        floorKeyboardController?.hide()
                        onOpenWebUrl("https://linux.do/challenge#lindo-verify")
                    }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (err: Exception) {
                myReactionId = prevReaction
                localReactions = prevReactionsSnapshot
                floorActionError = err.message ?: LinDoReaderCopy.LIKE_OR_REACTION_FAILED.text
            } finally {
                isTogglingReaction = false
            }
        }
    }

    fun submitBoost(rawText: String = boostInputText) {
        if (!UserApiKeyAuthManager.isAuthorized()) {
            requestGuestLogin?.invoke(
                GuestGateScenario.BOOST.titleCopy.text,
                GuestGateScenario.BOOST.subtitleCopy.text
            ) ?: onRequestLogin()
            return
        }
        if (!canComposeBoost || isSubmittingBoost) return
        val trimmed = rawText.trim()
        val stats = BoostInputStats.compute(trimmed)
        if (stats.isEmpty) {
            floorActionError = LinDoReaderCopy.BOOST_EMPTY_PROMPT.format(BoostInputStats.MAX_BOOST_VISIBLE_LENGTH)
            return
        }
        if (stats.exceedsLength) {
            floorActionError = LinDoReaderCopy.BOOST_MAX_CHARS_DETAIL.format(
                BoostInputStats.MAX_BOOST_VISIBLE_LENGTH,
                stats.visibleLength
            )
            return
        }
        if (stats.exceedsEmojiLimit) {
            floorActionError = LinDoReaderCopy.BOOST_MAX_EMOJIS_DETAIL.format(
                BoostInputStats.MAX_BOOST_EMOJI_COUNT,
                stats.emojiCount
            )
            return
        }
        floorActionError = null
        isSubmittingBoost = true

        scope.launch {
            try {
                val res = LinuxDoRepository.createPostBoost(post.id, trimmed, refererUrl = originalUrl)
                if (res.ok && res.boost != null) {
                    localBoosts = localBoosts.filterNot { it.id == res.boost.id } + res.boost
                    canBoostLocal = false
                    boostInputText = ""
                    showBoostEmojiPicker = false
                    showBoostComposer = false
                    showReactionPopover = false
                } else {
                    val errMsg = res.errorMessage ?: LinDoNetworkCopy.BOOST_SEND_FAILED.text
                    floorActionError = errMsg
                    if (res.disableCanBoost) {
                        canBoostLocal = false
                        showBoostComposer = false
                        showBoostEmojiPicker = false
                    }
                    if (errMsg.isSiteVerificationError()) {
                        floorFocusManager.clearFocus(force = true)
                        floorKeyboardController?.hide()
                    }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (err: Exception) {
                floorActionError = err.message ?: LinDoNetworkCopy.BOOST_SEND_FAILED.text
            } finally {
                isSubmittingBoost = false
            }
        }
    }

    LaunchedEffect(floorVerifyVer, manualRetryVersion) {
        val passed = floorVerifyVer > 0 && floorVerifyVer != lastFloorVerifyVer
        val returnedToBoost = showBoostComposer && manualRetryVersion != lastManualRetry
        lastFloorVerifyVer = floorVerifyVer
        lastManualRetry = manualRetryVersion
        // A clean visit can unblock the button, never submit the draft.
        if ((passed || returnedToBoost) && floorActionError.isSiteVerificationError()) {
            floorActionError = null
        }
    }

    var pendingBoostDelete by remember(post.id) { mutableStateOf<Long?>(null) }

    fun deleteBoost(boostId: Long) {
        if (isDeletingBoostId != null) return
        floorActionError = null
        isDeletingBoostId = boostId
        scope.launch {
            try {
                val res = LinuxDoRepository.deletePostBoost(post.id, boostId)
                if (res.ok) {
                    localBoosts = localBoosts.filterNot { it.id == boostId }
                    if (myBoost?.id == boostId) {
                        canBoostLocal = !isOwnPost && !isDeletedPost && !post.isSmallAction && !isTopicArchived
                    }
                    if (expandedBoostId == boostId) expandedBoostId = null
                    pendingBoostDelete = null
                } else {
                    val errMsg = res.errorMessage ?: LinDoReaderCopy.BOOST_DELETE_FAILED_SHORT.text
                    floorActionError = errMsg
                    if (errMsg.isSiteVerificationError() && !NetworkRecoveryPolicy.enabled && !PlatformSessionRecovery.verifying) {
                        floorFocusManager.clearFocus(force = true)
                        floorKeyboardController?.hide()
                        onOpenWebUrl("https://linux.do/challenge#lindo-verify")
                    }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (err: Exception) {
                floorActionError = err.message ?: LinDoReaderCopy.BOOST_DELETE_FAILED_SHORT.text
            } finally {
                isDeletingBoostId = null
            }
        }
    }

    fun appendEmojiToBoostInput(token: String) {
        val cleanToken = token.trim()
        if (cleanToken.isEmpty()) return
        val needsLeadingSpace = cleanToken.startsWith(":") &&
            boostInputText.isNotEmpty() &&
            !boostInputText.endsWith(" ")
        val needsTrailingSpace = cleanToken.startsWith(":")
        val candidate = buildString {
            append(boostInputText)
            if (needsLeadingSpace) append(' ')
            append(cleanToken)
            if (needsTrailingSpace) append(' ')
        }
        val candidateStats = BoostInputStats.compute(candidate)
        if (candidateStats.exceedsLength) {
            floorActionError = LinDoReaderCopy.BOOST_REACHED_CHAR_LIMIT.format(BoostInputStats.MAX_BOOST_VISIBLE_LENGTH)
            return
        }
        if (candidateStats.exceedsEmojiLimit) {
            floorActionError = LinDoReaderCopy.BOOST_REACHED_EMOJI_LIMIT.format(BoostInputStats.MAX_BOOST_EMOJI_COUNT)
            return
        }
        floorActionError = null
        boostInputText = candidate
    }
    val canDeleteThisPost = remember(isOwnPost, post.postNumber, post.canDelete) {
        LinuxDoSiteRules.canDeletePost(
            isOwnPost = isOwnPost,
            postNumber = post.postNumber,
            serverCanDelete = post.canDelete
        )
    }

    var selectedQuote by remember(post.id, post.cookedHtml) { mutableStateOf<String?>(null) }
    val targetReplyFloorNum = post.replyToPostNumber?.takeIf { it > 0 }
    val targetReplyUsername = remember(post.replyToUsername, repliedPost?.username) {
        post.replyToUsername?.takeIf { it.isNotBlank() } ?: repliedPost?.username
    }
    val targetReplyDisplayName = remember(repliedPost?.displayName, post.replyToDisplayName, targetReplyUsername) {
        repliedPost?.displayName?.takeIf { it.isNotBlank() }
            ?: post.replyToDisplayName?.takeIf { it.isNotBlank() }
            ?: targetReplyUsername
    }
    val targetReplyAvatarTemplate = remember(post.replyToAvatarTemplate, repliedPost?.avatarTemplate) {
        post.replyToAvatarTemplate?.takeIf { it.isNotBlank() } ?: repliedPost?.avatarTemplate.orEmpty()
    }
    val targetReplyAnimatedAvatar = repliedPost?.animatedAvatar
    val floorAwards = remember(post.badgesGranted) { post.badgesGranted.filter { it.isFirstTimeGrant } }
    val inlineBadges = post.authorBadges
    val primaryName = post.displayName?.takeIf { it.isNotBlank() } ?: post.username
    val hasDistinctHandle = remember(post.displayName, post.username) {
        fun normalizeName(value: String) = value.lowercase().filterNot { it.isWhitespace() || it in "._-" }
        !post.displayName.isNullOrBlank() && normalizeName(post.displayName) != normalizeName(post.username)
    }
    val hasUserTitle = !post.userTitle.isNullOrBlank()
    val hasIosDevice = !post.iosDeviceName.isNullOrBlank()
    val statusEmojiRaw = post.userStatus?.emoji?.trim()?.takeIf { it.isNotEmpty() }
    val statusDescText = post.userStatus?.description?.trim()?.takeIf { it.isNotEmpty() }
    var showStatusDescription by remember(post.id) { mutableStateOf(false) }
    var showFlagDialog by remember(post.id) { mutableStateOf(false) }
    var flagSubmittedHint by remember(post.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(flagSubmittedHint) {
        if (flagSubmittedHint != null) {
            delay(2600L)
            flagSubmittedHint = null
        }
    }

    // 针对 Discourse 系统动作楼层 (`post_type == 3` / `action_code`)：渲染为紧凑水平时间轴条，替代沉重完整楼层卡
    if (post.isSmallAction && !isDeletedPost) {
        PostSmallActionTimelineStrip(
            post = post,
            primaryName = primaryName,
            onInspectUser = onInspectUser
        )
        return
    }

    // 针对「(帖子已被作者删除)」墓碑楼层：自动折叠为单行静默提示条，隐藏无效的点赞/小火箭/回复底栏
    if (isDeletedPost) {
        PostDeletedTombstoneRow(
            post = post,
            primaryName = primaryName,
            isOwnPost = isOwnPost,
            onInspectUser = onInspectUser,
            onEditPost = onEditPost
        )
        return
    }

    val solvedRailColor = if (palette.isDark) {
        Color(0xFF34D399).copy(alpha = 0.62f)
    } else {
        Color(0xFF059669).copy(alpha = 0.55f)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("post_floor_card_${post.postNumber}")
            .semantics { floorHighlighted = isJumpTarget }
            .background(if (isJumpTarget) palette.accent.copy(alpha = 0.09f) else palette.cardSurface)
            .then(
                if (post.acceptedAnswer) {
                    Modifier.drawBehind {
                        val railW = 2.5.dp.toPx()
                        val insetY = 8.dp.toPx()
                        if (size.height > insetY * 2f) {
                            drawRoundRect(
                                color = solvedRailColor,
                                topLeft = androidx.compose.ui.geometry.Offset(0f, insetY),
                                size = androidx.compose.ui.geometry.Size(railW, size.height - insetY * 2f),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(railW, railW)
                            )
                        }
                    }
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 16.dp, vertical = if (LocalImmersiveReaderStyle.current.active) 14.dp else 10.dp)
    ) {
        // 昵称和楼层信息在首行，账号、头衔及设备合并为次行。
        val immersiveFloorActive = LocalImmersiveReaderStyle.current.active
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = if (immersiveFloorActive) 0.62f else 1f },
            verticalAlignment = Alignment.CenterVertically
        ) {
            val avatarHoverSource = remember { MutableInteractionSource() }
            val isFloorAvatarHovered by avatarHoverSource.collectIsHoveredAsState()
            val isSquareFloorAvatar = SpecialUserGroup.fromGroupName(post.primaryGroupName).usesMerchantBadgeStyle
            Box(
                modifier = Modifier
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable(
                        interactionSource = avatarHoverSource,
                        indication = null
                    ) { onInspectUser(post.username) }
                    .drawBehind {
                        if (isFloorAvatarHovered) {
                            val strokePx = 1.8.dp.toPx()
                            if (isSquareFloorAvatar) {
                                val r = (size.minDimension * 0.22f).coerceIn(5.dp.toPx(), 10.dp.toPx())
                                drawRoundRect(
                                    color = palette.inkPrimary.copy(alpha = 0.20f),
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r),
                                    style = Stroke(width = strokePx)
                                )
                            } else {
                                drawCircle(
                                    color = palette.inkPrimary.copy(alpha = strokePx * 0.08f + 0.16f),
                                    radius = size.minDimension / 2f,
                                    style = Stroke(width = strokePx)
                                )
                            }
                        }
                    }
            ) {
                SmartAvatar(
                    username = post.username,
                    avatarTemplate = post.avatarTemplate,
                    animatedAvatar = post.animatedAvatar,
                    primaryGroupName = post.primaryGroupName,
                    flair = if (immersiveFloorActive) null else post.flair,
                    size = if (immersiveFloorActive) 28.dp else 42.dp,
                    enableAnimations = enableAnimations
                )
            }

            Spacer(modifier = Modifier.width(11.dp))

            Column(
                modifier = Modifier.weight(1f)
            ) {
                // Keep the floor number and unread indicator in place even on a narrow split pane.
                val stamp = post.postTimeLabel()
                val exactTime = stamp != post.createdAtText
                PostHeaderLine(exactTime, gap = 8.dp, alignByBaseline = true) { author, meta ->
                    Row(
                        modifier = author
                            .clip(RoundedCornerShape(6.dp))
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable { onInspectUser(post.username) }
                            .padding(horizontal = 3.dp, vertical = 1.5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.5.dp)
                    ) {
                        Text(
                            text = primaryName,
                            fontSize = 14.6.sp,
                            lineHeight = 16.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )

                        if (post.moderator || post.groupModerator) {
                            OfficialBadgeArtwork(
                                url = OfficialModeratorIcon,
                                description = LinDoReaderCopy.MODERATOR_BADGE.text,
                                colorFilter = ColorFilter.tint(palette.inkSecondary),
                                modifier = Modifier.size(13.5.dp)
                            )
                        }

                        if (!immersiveFloorActive && inlineBadges.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                inlineBadges.forEach { badge ->
                                    PostGrantedBadgeIcon(
                                        badge = badge, size = 13.dp,
                                        onClick = onInspectBadge
                                    )
                                }
                            }
                        }

                        if (!immersiveFloorActive && statusEmojiRaw != null) {
                            val cleanShortcode = statusEmojiRaw.removeSurrounding(":")
                            val unicodeEmoji = remember(cleanShortcode) {
                                LinuxDoEmojiCatalog.shortcodeToUnicode(cleanShortcode)
                                    ?: if (!statusEmojiRaw.startsWith(":") && statusEmojiRaw.any { it.code > 127 }) statusEmojiRaw else null
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable(enabled = statusDescText != null) {
                                        showStatusDescription = !showStatusDescription
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                PostReactionGlyph(
                                    reactionId = cleanShortcode,
                                    emojiFallback = unicodeEmoji ?: "💬",
                                    isSelected = false,
                                    size = 15.dp
                                )
                            }
                        }

                        if (isOp) {
                            Text(
                                text = LinDoReaderCopy.OP_BADGE.text,
                                fontSize = 12.sp,
                                lineHeight = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.brandGold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        if (post.acceptedAnswer) {
                            val solvedTint = if (palette.isDark) Color(0xFF34D399) else Color(0xFF059669)
                            Row(
                                modifier = Modifier.testTag("post_accepted_answer_badge_${post.postNumber}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(solvedTint),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = LinDoIcons.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(8.dp),
                                        tint = palette.cardSurface
                                    )
                                }
                                Text(
                                    text = platformCopy("最佳解答", "Lời giải tốt nhất"),
                                    fontSize = 12.sp,
                                    lineHeight = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = solvedTint,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }


                    }

                    Row(
                        modifier = meta.testTag("post_floor_meta_${post.postNumber}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (post.version > 1 && onInspectRevisions != null) {
                            Row(
                                modifier = Modifier
                                    .testTag("post_edit_badge_${post.postNumber}")
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(palette.subtleSurface)
                                    .pointerHoverIcon(PointerIcon.Hand)
                                    .clickable(onClickLabel = platformCopy("查看编辑历史", "Xem lịch sử chỉnh sửa")) {
                                        onInspectRevisions(post.id)
                                    }
                                    .padding(horizontal = 4.5.dp, vertical = 1.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "✎ ${post.version - 1}",
                                    fontSize = 10.5.sp,
                                    lineHeight = 13.sp,
                                    color = palette.inkSecondary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        val floorMeta = listOfNotNull(
                            post.postNumber.takeIf { it > 1 }?.let { LinDoReaderCopy.FLOOR_LABEL.format(it) },
                            stamp.takeIf { it.isNotBlank() }
                        ).joinToString(" · ")
                        if (floorMeta.isNotEmpty()) {
                            Text(
                                text = floorMeta,
                                modifier = if (exactTime) Modifier.weight(1f, fill = false) else Modifier,
                                fontSize = 11.2.sp,
                                lineHeight = 14.sp,
                                color = palette.inkTertiary,
                                textAlign = TextAlign.End,
                                softWrap = exactTime
                            )
                        }

                        // 1:1 对齐 PC 端楼层未读小圆点：1s 阅读停留 + 250ms 缓冲 (=1250ms) 后，
                        // 以 2600ms cubic-bezier(0.42, 0, 0.2, 1) 从柔和暖金 0.58 透明度优雅渐隐（总可见约 3.85s）
                        val unreadDotColor = androidx.compose.ui.graphics.lerp(
                            palette.inkSecondary,
                            palette.brandGold,
                            0.76f
                        )
                        val floorUiMotion = LocalLinDoAnimations.current && !palette.isLightweight
                        val unreadDotAlpha by animateFloatAsState(
                            targetValue = if (isUnread) 0.58f else 0f,
                            animationSpec = tween(
                                durationMillis = if (floorUiMotion) 2600 else 0,
                                delayMillis = if (floorUiMotion && !isUnread) 250 else 0,
                                easing = androidx.compose.animation.core.CubicBezierEasing(0.42f, 0f, 0.2f, 1f)
                            ),
                            label = "unreadFloorDotAlpha"
                        )
                        Box(
                            modifier = Modifier
                                .size(5.5.dp)
                                .testTag("post_unread_${post.id}")
                                .graphicsLayer {
                                    alpha = unreadDotAlpha
                                }
                                .clip(CircleShape)
                                .background(unreadDotColor)
                        )
                    }
                }

                if (!immersiveFloorActive && (hasUserTitle || hasIosDevice || floorAwards.isNotEmpty() ||
                    post.isTodayBirthday || post.isTodayCakeday)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 1.5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (hasUserTitle) {
                            UserTitleTag(
                                title = post.userTitle.orEmpty(),
                                animatePostTitle = enableAnimations,
                                merchantGroupTitle = post.titleIsGroup &&
                                    SpecialUserGroup.fromGroupName(post.primaryGroupName).usesMerchantBadgeStyle,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                        if (hasIosDevice) {
                            if (hasUserTitle) Text("·", color = palette.inkTertiary, fontSize = 12.5.sp, lineHeight = 15.sp)
                            Row(
                                modifier = Modifier.weight(1.25f, fill = false),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.5.dp)
                            ) {
                                Icon(
                                    imageVector = LinDoIcons.AppleLogo,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(13.5.dp)
                                        .offset(y = (-0.5).dp),
                                    tint = palette.inkSecondary
                                )
                                Text(
                                    text = post.iosDeviceName.orEmpty(),
                                    fontSize = 12.5.sp,
                                    lineHeight = 15.sp,
                                    color = palette.inkSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        floorAwards.forEach { badge ->
                            PostGrantedBadgeIcon(
                                badge = badge,
                                onClick = onInspectBadge,
                                description = LinDoReaderCopy.BADGE_GRANTED_ON_POST.format(post.username, badge.name)
                            )
                        }
                        if (post.isTodayBirthday) Text("🎂", fontSize = 12.sp, lineHeight = 14.sp, maxLines = 1)
                        if (post.isTodayCakeday) Text("🍰", fontSize = 12.sp, lineHeight = 14.sp, maxLines = 1)
                    }
                }
                if (showStatusDescription && statusDescText != null) {
                    Text(
                        text = statusDescText,
                        modifier = Modifier.padding(top = 3.dp),
                        fontSize = 12.sp,
                        color = palette.inkSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        CompositionLocalProvider(LocalOnInspectUser provides onInspectUser) {
            CommunityPostContent(
                postId = post.id,
                topicId = post.topicId,
                postNumber = post.postNumber,
                cookedHtml = translatedHtml ?: post.cookedHtml,
                originalUrl = originalUrl,
                targetReplyFloorNum = targetReplyFloorNum,
                targetReplyDisplayName = targetReplyDisplayName,
                targetReplyUsername = targetReplyUsername,
                targetReplyAvatarTemplate = targetReplyAvatarTemplate,
                targetReplyAnimatedAvatar = targetReplyAnimatedAvatar,
                loadedParentPost = repliedPost,
                streamIds = streamIds,
                enableAnimations = enableAnimations,
                repliedHtml = repliedPost?.cookedHtml,
                compactAdjacentReplyQuote = compactAdjacentReplyQuote,
                onJumpToFloorNumber = onJumpToFloorNumber,
                loadingReplyTarget = loadingReplyTarget,
                onSelectionChange = { selectedQuote = it },
                onQuoteSelection = { quoted ->
                    selectedQuote = null
                    onQuoteFloor(post, quoted)
                },
                onOpenWebUrl = onOpenWebUrl,
                onRequestLogin = onRequestLogin
            )
        }

        PostSignatureSection(
            post = post,
            enableAnimations = enableAnimations,
            onOpenLink = onOpenWebUrl
        )

        // 2.2 官方小火箭 Boost 气泡列表 (`discourse-boosts`：气泡与 `+🚀` 统一 28dp 同高且严格垂直居中对齐)
        if (!immersiveFloorActive && localBoosts.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                localBoosts.forEach { boost ->
                    val isMyBoost = boost.id == myBoost?.id
                    val isExpanded = expandedBoostId == boost.id
                    Row(
                        modifier = Modifier
                            .align(Alignment.CenterVertically)
                            .height(28.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isMyBoost) palette.activeChipBg.copy(alpha = 0.55f)
                                else palette.subtleSurface
                            )
                            .border(
                                width = 0.6.dp,
                                color = if (isMyBoost) palette.brandGold.copy(alpha = 0.45f) else palette.hairline,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable {
                                expandedBoostId = if (isExpanded) null else boost.id
                            }
                            .padding(horizontal = 8.5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        SmartAvatar(
                            username = boost.username,
                            avatarTemplate = boost.avatarTemplate,
                            animatedAvatar = null,
                            size = 16.5.dp,
                            enableAnimations = enableAnimations
                        )
                        BoostInlineContent(
                            plainText = boost.plainText,
                            fontSize = 12.4.sp,
                            emojiSize = 15.dp,
                            textColor = palette.inkPrimary
                        )
                        if (isExpanded) {
                            Text(
                                text = LinDoCommonCopy.AT_USERNAME.format(boost.username),
                                fontSize = 12.sp,
                                color = palette.inkTertiary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable { onInspectUser(boost.username) }
                                    .padding(horizontal = 2.dp)
                            )
                            if (boost.canDelete) {
                                Text(
                                    text = if (isDeletingBoostId == boost.id) LinDoCommonCopy.DELETING_ELLIPSIS.text else LinDoCommonCopy.DELETE.text,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFEF4444),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFFEF4444).copy(alpha = 0.12f))
                                        .clickable(enabled = isDeletingBoostId == null) {
                                            floorActionError = null
                                            pendingBoostDelete = boost.id
                                        }
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }


            }
        }

        Spacer(modifier = Modifier.height(3.dp))

        AnimatedVisibility(visible = floorActionError != null &&
            !(showBoostComposer && floorActionError.isSiteVerificationError())) {
            if (floorActionError.isSiteVerificationError()) {
                VerificationInlineStatus(onVerify = { onOpenWebUrl("https://linux.do/") }, forSubmission = false)
            } else {
                LinDoFeedbackRow(floorActionError.orEmpty(), LinDoMascotState.NetworkError)
            }
        }

        AnimatedVisibility(visible = !immersiveFloorActive && showReactionPopover) {
            PostReactionPicker(myReactionId, { showReactionPopover = false }, ::toggleReaction)
        }

        // 2.8 独立极简「小火箭 Boost」单行输入条 (`discourse-boosts`：独立抽取至 PostFloorViews.kt 减轻 ART 字节码验证压力)
        PostInlineBoostComposerPanel(
            postId = post.id,
            visible = !immersiveFloorActive && showBoostComposer && canComposeBoost,
            boostInputText = boostInputText,
            onBoostInputChange = { boostInputText = it },
            showBoostEmojiPicker = showBoostEmojiPicker,
            onToggleEmojiPicker = { showBoostEmojiPicker = !showBoostEmojiPicker },
            selectedBoostEmojiGroupKey = selectedBoostEmojiGroupKey,
            onSelectEmojiGroupKey = { selectedBoostEmojiGroupKey = it },
            isSubmittingBoost = isSubmittingBoost,
            floorActionError = floorActionError,
            onOpenWebUrl = onOpenWebUrl,
            onSubmitBoost = { submitBoost(it) },
            onClose = {
                showBoostEmojiPicker = false
                showBoostComposer = false
            },
            onAppendEmoji = { appendEmojiToBoostInput(it) }
        )

        // 3. 楼层底部控制栏（独立抽离至 PostFloorFooterBar.kt，保障 360.dp 窄屏 + 多表情下「N 条回复」永不裁剪且远低于 60KB 字节码红线）
        val isReactionBlocked = isPostReactionBlocked(
            post = post,
            accountId = accountId,
            accountUsername = accountUsername,
            isDeletedPost = isDeletedPost,
            isTopicArchived = isTopicArchived,
            hasMyReaction = myReactionId != null
        )
        val effectiveChildReplyCount = if (includeRemoteReplies) {
            maxOf(childReplies.size, post.replyCount)
        } else {
            childReplies.size
        }
        if (immersiveFloorActive) {
            if (effectiveChildReplyCount > 0) {
                PostFloorChildRepliesToggle(
                    postNumber = post.postNumber,
                    effectiveChildReplyCount = effectiveChildReplyCount,
                    showInlineReplies = showInlineReplies,
                    onClick = { setShowInlineReplies(!showInlineReplies) }
                )
            }
        } else {
            PostFloorFooterBar(
                post = post,
                localReactions = localReactions,
                myReactionId = myReactionId,
                effectiveChildReplyCount = effectiveChildReplyCount,
                showInlineReplies = showInlineReplies,
                onToggleInlineReplies = { setShowInlineReplies(!showInlineReplies) },
                isReactionBlocked = isReactionBlocked,
                isOwnPost = isOwnPost,
                isDeletedPost = isDeletedPost,
                canComposeBoost = canComposeBoost,
                canDeleteThisPost = canDeleteThisPost,
                solutionBusy = solutionBusy,
                showReactionPopover = showReactionPopover,
                onSetShowReactionPopover = { showReactionPopover = it },
                showBoostComposer = showBoostComposer,
                onSetShowBoostComposer = { showBoostComposer = it },
                onDismissBoostEmojiPicker = { showBoostEmojiPicker = false },
                selectedQuote = selectedQuote,
                onClearSelectedQuote = { selectedQuote = null },
                originalUrl = originalUrl,
                onToggleReaction = ::toggleReaction,
                onRequestLogin = onRequestLogin,
                onOpenFlagDialog = { showFlagDialog = true },
                onReplyFloor = onReplyFloor,
                onQuoteFloor = onQuoteFloor,
                onEditPost = onEditPost,
                onDeletePost = onDeletePost,
                onOpenBookmarkReminder = onOpenBookmarkReminder,
                onInspectReactionUsers = onInspectReactionUsers,
                onInspectRevisions = onInspectRevisions,
                onToggleAcceptAnswer = onToggleAcceptAnswer,
                onCopyFeedback = onCopyFeedback
            )
        }

        // 4. 点击左下角展开的本楼下属回复线程（已抽取至 PostFloorViews.kt，支持 Map 态点赞/取消点赞 + 远端补拉；平铺阅读模式下强制默认折叠，可按需原地展开）
        PostInlineChildRepliesSection(
            post = post,
            childReplies = childReplies,
            showInlineReplies = showInlineReplies,
            cache = inlineReplyCache,
            includeRemoteReplies = includeRemoteReplies,
            opUsername = opUsername,
            isTopicArchived = isTopicArchived,
            enableAnimations = enableAnimations,
            onJumpToFloorNumber = onJumpToFloorNumber,
            onInspectUser = onInspectUser,
            onReplyFloor = onReplyFloor,
            onRequestLogin = onRequestLogin,
            highlightedInlineReplyId = highlightedInlineReplyId,
            forceExpandInlineReplies = forceExpandInlineReplies && !CommunityCustomization.preferences.flatPostStreamLayout,
            originalTopicUrl = originalUrl,
            onQuoteFloor = onQuoteFloor,
            onEditPost = onEditPost,
            onDeletePost = onDeletePost,
            onOpenBookmarkReminder = onOpenBookmarkReminder,
            onCopyFeedback = onCopyFeedback
        )
        flagSubmittedHint?.let { msg ->
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = msg,
                fontSize = 12.sp,
                color = palette.activeChipText,
                fontWeight = FontWeight.Medium
            )
        }
        val floorInlineErr = floorActionError?.takeIf {
            !showBoostComposer && pendingBoostDelete == null && !it.isSiteVerificationError()
        }
        if (floorInlineErr != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = floorInlineErr,
                fontSize = 12.sp,
                color = palette.inkSecondary,
                fontWeight = FontWeight.Medium
            )
        }
    }
    if (showFlagDialog) {
        FlagPostDialog(
            post = post,
            onDismiss = { showFlagDialog = false },
            onSubmitted = {
                showFlagDialog = false
                flagSubmittedHint = LinDoReaderCopy.FLAG_SUBMITTED_SUCCESS.text
            }
        )
    }
    pendingBoostDelete?.let { boostId ->
        LinDoConfirmDialog(
            title = LinDoReaderCopy.CONFIRM_DELETE_BOOST.text,
            confirmLabel = LinDoCommonCopy.DELETE.text,
            busy = isDeletingBoostId != null,
            error = floorActionError,
            destructive = true,
            onDismiss = { pendingBoostDelete = null; floorActionError = null },
            onConfirm = { deleteBoost(boostId) }
        )
    }
    HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
}

/**
 * 回复楼层表态图标渲染器：
 * 对高频核心表态（心心 `heart`、小火箭 `rocket`、点赞 `+1`、火苗 `fire`、礼花 `confetti_ball`）
 * 采用 1:1 比例精密矢量图标渲染，粗细均匀、色彩纯正，彻底解决系统字体 Emoji 比例失调或拉伸粗糙问题。
 */
@Composable
internal fun PostReactionGlyph(
    reactionId: String,
    emojiFallback: String,
    isSelected: Boolean,
    size: Dp = 15.dp
) {
    val normalized = reactionId.lowercase().trim().removeSurrounding(":")
    val emojiCatalogVer = LinuxDoEmojiCatalog.catalogVersion
    val resolvedUnicode = remember(normalized, emojiFallback, emojiCatalogVer) {
        LinuxDoEmojiCatalog.shortcodeToUnicode(normalized)
            ?: emojiFallback.takeUnless { it.startsWith(":") }
    }
    val glyphFontSize = with(LocalDensity.current) { (size * 0.85f).toSp() }
    val glyphLineHeight = with(LocalDensity.current) { size.toSp() }
    when {
        normalized == "heart" || normalized == "love" -> {
            Icon(
                imageVector = LinDoIcons.HeartFilled,
                contentDescription = LinDoReaderCopy.REACTION_HEART.text,
                modifier = Modifier.size(size),
                tint = Color(0xFFE11D48)
            )
        }
        normalized == "rocket" || normalized == "launch" -> {
            Icon(
                imageVector = LinDoIcons.Rocket,
                contentDescription = LinDoReaderCopy.REACTION_ROCKET.text,
                modifier = Modifier.size(size),
                tint = if (isSelected) Color(0xFF2563EB) else Color(0xFF3B82F6)
            )
        }
        normalized == "+1" || normalized == "thumbsup" || normalized == "thumb_up" -> {
            Icon(
                imageVector = LinDoIcons.ThumbUp,
                contentDescription = LinDoReaderCopy.REACTION_THUMBS_UP.text,
                modifier = Modifier.size(size),
                tint = Color(0xFFF59E0B)
            )
        }
        normalized == "fire" || normalized == "flame" -> {
            Icon(
                imageVector = LinDoIcons.Flame,
                contentDescription = LinDoReaderCopy.REACTION_FIRE.text,
                modifier = Modifier.size(size),
                tint = Color(0xFFF97316)
            )
        }
        LinuxDoEmojiCatalog.isCustomImageEmoji(normalized) || resolvedUnicode == null -> {
            val imageUrl = remember(normalized, emojiCatalogVer) { LinuxDoEmojiCatalog.resolveReactionImageUrl(normalized) }
            var imgError by remember(imageUrl) { mutableStateOf(false) }
            if (imgError) {
                Text(
                    text = resolvedUnicode ?: "✨",
                    fontSize = glyphFontSize,
                    lineHeight = glyphLineHeight
                )
            } else {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = normalized,
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.High,
                    onError = { imgError = true },
                    modifier = Modifier.size(size)
                )
            }
        }
        else -> {
            Text(
                text = resolvedUnicode,
                fontSize = glyphFontSize,
                lineHeight = glyphLineHeight
            )
        }
    }
}

private sealed interface BoostInlineSegment {
    data class TextRun(val value: String) : BoostInlineSegment
    data class EmojiRun(val shortcode: String) : BoostInlineSegment
}

@Composable
internal fun CommunityPostContent(
    postId: Int,
    topicId: Int = 0,
    postNumber: Int = 1,
    cookedHtml: String,
    originalUrl: String?,
    targetReplyFloorNum: Int?,
    targetReplyDisplayName: String?,
    targetReplyUsername: String?,
    targetReplyAvatarTemplate: String,
    targetReplyAnimatedAvatar: String?,
    loadedParentPost: PostItemModel? = null,
    streamIds: List<Int> = emptyList(),
    enableAnimations: Boolean,
    repliedHtml: String?,
    compactAdjacentReplyQuote: Boolean = false,
    onJumpToFloorNumber: (Int) -> Unit,
    loadingReplyTarget: Boolean,
    onSelectionChange: (String?) -> Unit,
    onQuoteSelection: ((String) -> Unit)? = null,
    onOpenWebUrl: (String) -> Unit,
    onRequestLogin: (() -> Unit)? = null
) {
    val palette = LocalPalette.current
    val isFlatLinearStream = CommunityCustomization.preferences.flatPostStreamLayout
    val resolvedTopicId = remember(topicId, originalUrl) {
        if (topicId > 0) topicId else (originalUrl?.let(::parseSmartTopicUrlTarget)?.first ?: 0)
    }
    androidx.compose.runtime.key(postId, cookedHtml) {
        val cached = remember { DiscourseAstParser.getCached(postId, cookedHtml) }
        val astNodes by androidx.compose.runtime.produceState(cached.orEmpty()) {
            if (cached == null) value = withContext(Dispatchers.Default) {
                DiscourseAstParser.parseOrGetCached(postId, cookedHtml)
            }
        }
        val hasFootnoteMarker = remember(cookedHtml) { cookedHtml.contains("footnote", ignoreCase = true) }
        val footnotes by androidx.compose.runtime.produceState(emptyMap<String, FootnoteDefinition>(), cookedHtml, hasFootnoteMarker) {
            if (hasFootnoteMarker) {
                value = withContext(Dispatchers.Default) { extractFootnotesFromHtml(cookedHtml) }
            }
        }
        var activeFootnote by remember(postId) { mutableStateOf<FootnoteDefinition?>(null) }

        val leadingSameFloorQuote = remember(astNodes.firstOrNull(), targetReplyFloorNum, originalUrl) {
            if (targetReplyFloorNum == null) {
                false
            } else {
                val quote = astNodes.firstOrNull() as? PostBlockNode.QuoteBlock
                val qTopicId = originalUrl?.let(::parseSmartTopicUrlTarget)?.first
                quote != null &&
                    quote.postNumber == targetReplyFloorNum &&
                    (quote.topicId == null || (qTopicId != null && quote.topicId == qTopicId))
            }
        }
        if (isFlatLinearStream && targetReplyFloorNum != null && targetReplyFloorNum > 0) {
            LinearParentPostExpanderSection(
                topicId = resolvedTopicId,
                currentPostNumber = postNumber,
                targetReplyFloorNum = targetReplyFloorNum,
                targetReplyUsername = targetReplyUsername,
                targetReplyDisplayName = targetReplyDisplayName,
                targetReplyAvatarTemplate = targetReplyAvatarTemplate,
                targetReplyAnimatedAvatar = targetReplyAnimatedAvatar,
                loadedParentPost = loadedParentPost,
                streamIds = streamIds,
                enableAnimations = enableAnimations,
                onJumpToFloorNumber = onJumpToFloorNumber,
                onOpenWebUrl = onOpenWebUrl
            )
        } else if (targetReplyFloorNum != null && !leadingSameFloorQuote && compactAdjacentReplyQuote) {
            val compactDisplayName = targetReplyDisplayName?.takeIf { it.isNotBlank() }
                ?: targetReplyUsername?.takeIf { it.isNotBlank() }
                ?: LinDoReaderCopy.FLOOR_LABEL.format(targetReplyFloorNum)
            CompactAdjacentReplyHint(
                targetReplyFloorNum = targetReplyFloorNum,
                targetReplyDisplayName = compactDisplayName,
                loadingReplyTarget = loadingReplyTarget,
                onJumpToFloorNumber = onJumpToFloorNumber
            )
        } else if (targetReplyFloorNum != null && !leadingSameFloorQuote) {
            var fetchedParentPost by remember(resolvedTopicId, targetReplyFloorNum, repliedHtml) {
                mutableStateOf<PostItemModel?>(null)
            }
            var loadingUnloadedParent by remember(resolvedTopicId, targetReplyFloorNum, repliedHtml) {
                mutableStateOf(false)
            }
            LaunchedEffect(resolvedTopicId, targetReplyFloorNum, repliedHtml) {
                if (repliedHtml == null && resolvedTopicId > 0 && fetchedParentPost == null) {
                    // Debounce across fast flings so scrolled-past floors cancel before hitting network.
                    kotlinx.coroutines.delay(180L)
                    loadingUnloadedParent = true
                    fetchedParentPost = runCatching {
                        LinuxDoRepository.fetchPostByNumber(resolvedTopicId, targetReplyFloorNum, background = true)
                    }.getOrNull()
                    loadingUnloadedParent = false
                }
            }
            val effectiveParentHtml = repliedHtml ?: fetchedParentPost?.cookedHtml
            val effectiveParentUsername = targetReplyUsername?.takeIf { it.isNotBlank() } ?: fetchedParentPost?.username.orEmpty()
            val effectiveParentDisplayName = targetReplyDisplayName?.takeIf { it.isNotBlank() }
                ?: fetchedParentPost?.displayName?.takeIf { it.isNotBlank() }
                ?: effectiveParentUsername
            val effectiveParentAvatar = targetReplyAvatarTemplate.ifBlank { fetchedParentPost?.avatarTemplate.orEmpty() }
            val reference = remember(effectiveParentHtml) { effectiveParentHtml?.let(::inlineReplyPreview) }
            val repliedSnippet = reference?.referenceText.orEmpty().take(200)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .drawBehind { drawLine(palette.hairline, Offset(0f, 0f), Offset(0f, size.height), 2.dp.toPx()) }
                    .padding(start = 10.dp, top = 4.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 42.dp)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(
                            enabled = !loadingReplyTarget,
                            onClickLabel = LinDoReaderCopy.JUMP_TO_FLOOR_LABEL.format(targetReplyFloorNum),
                            onClick = { onJumpToFloorNumber(targetReplyFloorNum) }
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SmartAvatar(
                        username = effectiveParentUsername,
                        avatarTemplate = effectiveParentAvatar,
                        animatedAvatar = targetReplyAnimatedAvatar ?: fetchedParentPost?.animatedAvatar,
                        size = 24.dp,
                        enableAnimations = enableAnimations
                    )
                    Column(Modifier.weight(1f)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(platformCopy("回复", "Trả lời"), color = palette.inkSecondary, fontSize = 12.sp)
                            Text(
                                effectiveParentDisplayName,
                                modifier = Modifier.weight(1f),
                                fontSize = 12.sp,
                                color = palette.inkPrimary,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                LinDoReaderCopy.FLOOR_LABEL.format(targetReplyFloorNum),
                                fontSize = 12.sp,
                                color = palette.inkTertiary,
                                maxLines = 1
                            )
                        }
                        if (loadingReplyTarget || loadingUnloadedParent || repliedSnippet.isNotBlank()) {
                            Text(
                                text = when {
                                    loadingReplyTarget || loadingUnloadedParent -> platformCopy("加载中…", "Đang tải…")
                                    else -> repliedSnippet
                                },
                                fontSize = 12.8.sp,
                                lineHeight = 18.sp,
                                color = palette.inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    reference?.media?.firstOrNull()?.let { ReplyPreviewMark(it) }
                    Icon(LinDoIcons.ChevronRight, null, Modifier.size(13.dp), tint = palette.inkTertiary)
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        CompositionLocalProvider(
            LocalOnOpenFootnote provides { anchor ->
                resolveFootnoteForAnchor(footnotes, anchor)?.let { def ->
                    activeFootnote = def
                }
            }
        ) {
            PostRichContent(
                nodes = astNodes,
                palette = palette,
                onOpenLink = onOpenWebUrl,
                originalUrl = originalUrl,
                postId = postId,
                onSelectionChange = onSelectionChange,
                onQuoteSelection = onQuoteSelection,
                onRequestLogin = onRequestLogin,
                onJumpToFloorNumber = onJumpToFloorNumber,
                registerTocHeadings = (postNumber == 1)
            )
        }

        activeFootnote?.let { fn ->
            FootnotePopoverDialog(
                footnote = fn,
                onDismiss = { activeFootnote = null }
            )
        }
    }
}

@Composable
internal fun BoostInlineContent(
    plainText: String,
    fontSize: androidx.compose.ui.unit.TextUnit = 12.6.sp,
    emojiSize: Dp = 15.5.dp,
    textColor: Color
) {
    val segments = remember(plainText) {
        val list = mutableListOf<BoostInlineSegment>()
        val regex = Regex(":([a-zA-Z0-9_+\\-]+(?::t[2-6])?):")
        var cursor = 0
        for (match in regex.findAll(plainText)) {
            if (match.range.first > cursor) {
                val textPart = plainText.substring(cursor, match.range.first)
                if (textPart.isNotEmpty()) {
                    list.add(BoostInlineSegment.TextRun(textPart))
                }
            }
            val code = match.groupValues.getOrNull(1)?.trim().orEmpty()
            if (code.isNotEmpty()) {
                list.add(BoostInlineSegment.EmojiRun(code))
            }
            cursor = match.range.last + 1
        }
        if (cursor < plainText.length) {
            val tail = plainText.substring(cursor)
            if (tail.isNotEmpty()) {
                list.add(BoostInlineSegment.TextRun(tail))
            }
        }
        list
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        segments.forEach { seg ->
            when (seg) {
                is BoostInlineSegment.TextRun -> {
                    Text(
                        text = seg.value,
                        fontSize = fontSize,
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                is BoostInlineSegment.EmojiRun -> {
                    PostReactionGlyph(
                        reactionId = seg.shortcode,
                        emojiFallback = LinuxDoEmojiCatalog.shortcodeToUnicode(seg.shortcode) ?: ":${seg.shortcode}:",
                        isSelected = false,
                        size = emojiSize
                    )
                }
            }
        }
    }
}

