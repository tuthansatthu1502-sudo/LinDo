// @contract
// Owned state:    UI-scoped Compose remember/state (floating refresh, pending edit draft, split handle overlays)
// Inputs/Events:  same package do_.linux.lindo.ui
// Forbidden:      adding business/network policy logic inside UI composables; keep <60KB bytecode per @Composable
// Log tag:        [ui.root_overlays]
// Targeted test:  scripts/fast-verify.sh --compose-only

package do_.linux.lindo.ui.overlays
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.*
import do_.linux.lindo.ui.auth.*
import do_.linux.lindo.ui.navigation.*
import do_.linux.lindo.ui.theme.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.copy.*
import do_.linux.lindo.core.model.TopicDetailModel
import do_.linux.lindo.core.model.TopicSummary
import do_.linux.lindo.core.discourse.CloudDraftItem
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.compose.*
import lindo.composeapp.generated.resources.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun LinDoRootFloatingRefreshOverlay(
    floatingRefreshOnRight: Boolean,
    floatingRefreshYRatio: Float,
    useWideLayout: Boolean,
    mobileShowingDetail: Boolean,
    currentTab: MainTab,
    isFeedPaneCollapsed: Boolean,
    activeTopicSummary: TopicSummary?,
    activeTopicDetail: TopicDetailModel?,
    activeTargetPostNumber: Int?,
    isLoadingDetail: Boolean,
    isLoadingDiscoverHot: Boolean,
    isLoadingMessagesScreen: Boolean,
    messagesScreenFailed: Boolean,
    isLoadingTopics: Boolean,
    feedError: String?,
    currentSort: FeedSortFilter,
    selectedCategoryId: Int?,
    maxWidth: androidx.compose.ui.unit.Dp,
    maxHeight: androidx.compose.ui.unit.Dp,
    navigationDockHeight: androidx.compose.ui.unit.Dp,
    onRefreshReader: (TopicSummary, Int?) -> Unit,
    onRefreshDiscover: () -> Unit,
    onRefreshMessages: () -> Unit,
    onRefreshHome: () -> Unit
) {
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val statusInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val targetReader = (!useWideLayout && mobileShowingDetail && activeTopicSummary != null) ||
        (useWideLayout && currentTab == MainTab.HOME && isFeedPaneCollapsed && activeTopicSummary != null)
    val floatingBottomInset = when {
        useWideLayout -> 68.dp
        mobileShowingDetail -> navInset + 76.dp
        else -> maxOf(navigationDockHeight, navInset) + 16.dp
    }
    val targetState = when {
        targetReader -> FloatingRefreshTargetState(
            platformCopy("刷新当前话题", "Làm mới chủ đề hiện tại"),
            isLoadingDetail,
            activeTopicDetail?.loadError != null,
            "reader-${activeTopicSummary?.id}"
        )
        currentTab == MainTab.DISCOVER -> FloatingRefreshTargetState(
            platformCopy("刷新热门话题", "Làm mới chủ đề nổi bật"),
            isLoadingDiscoverHot,
            false,
            "discover"
        )
        currentTab == MainTab.MESSAGES -> FloatingRefreshTargetState(
            platformCopy("刷新消息列表", "Làm mới danh sách tin nhắn"),
            isLoadingMessagesScreen,
            messagesScreenFailed,
            "messages"
        )
        else -> FloatingRefreshTargetState(
            platformCopy("刷新首页列表", "Làm mới danh sách trang chủ"),
            isLoadingTopics,
            feedError != null,
            "home-${currentSort.name}-${selectedCategoryId ?: "all"}"
        )
    }
    LinDoFloatingRefreshButton(
        containerWidth = maxWidth,
        containerHeight = maxHeight,
        leftInset = if (useWideLayout) 86.dp else 16.dp,
        rightInset = 16.dp,
        topInset = statusInset + 64.dp,
        bottomInset = floatingBottomInset,
        onRight = floatingRefreshOnRight,
        yRatio = floatingRefreshYRatio,
        isRefreshing = targetState.refreshing,
        failed = targetState.failed,
        resetKey = targetState.resetKey,
        targetLabel = targetState.label,
        buttonSize = if (useWideLayout) 40.dp else 44.dp,
        onRefresh = {
            when {
                targetReader -> {
                    val retryFloor = if (activeTopicDetail?.loadError != null) activeTargetPostNumber else null
                    activeTopicSummary?.let { onRefreshReader(it, retryFloor) }
                }
                currentTab == MainTab.DISCOVER -> onRefreshDiscover()
                currentTab == MainTab.MESSAGES -> onRefreshMessages()
                else -> onRefreshHome()
            }
        },
        onPositionChange = { nextOnRight, nextYRatio ->
            CommunityCustomization.update(
                CommunityCustomization.preferences.copy(
                    floatingRefreshOnRight = nextOnRight,
                    floatingRefreshYRatio = nextYRatio
                )
            )
        }
    )
}

@Composable
internal fun LinDoPendingEditDraftOverlay(
    draft: CloudDraftItem,
    topics: List<TopicSummary>,
    activeTopicSummary: TopicSummary?,
    activeTopicDetail: TopicDetailModel?,
    scope: kotlinx.coroutines.CoroutineScope,
    onDismiss: () -> Unit,
    onUpdateTopics: (List<TopicSummary>) -> Unit,
    onUpdateActiveSummary: (TopicSummary) -> Unit,
    onUpdateActiveDetail: (TopicDetailModel) -> Unit,
    onOpenTopicById: (Int, String, Int?) -> Unit
) {
    TrackComposerVerifyGuard()
    val matchingDetail = activeTopicDetail?.takeIf { it.id == draft.topicId }
    val matchingSummary = activeTopicSummary?.takeIf { it.id == draft.topicId }
        ?: topics.firstOrNull { it.id == draft.topicId }
    val matchingPost = matchingDetail?.posts?.firstOrNull {
        draft.postId != null && it.id == draft.postId
    }
    val isFirstFloorEdit = matchingPost?.postNumber == 1 ||
        (matchingPost == null && (draft.replyToPostNumber == 1 || draft.categoryId != null || draft.tags.isNotEmpty()))
    ComposerSheet(
        action = ComposerAction.EDIT,
        topicId = draft.topicId.takeIf { it > 0 },
        topicTitle = matchingDetail?.title ?: matchingSummary?.title ?: draft.title,
        post = matchingPost,
        initialCategoryId = draft.categoryId ?: matchingDetail?.categoryId ?: matchingSummary?.categoryId ?: 4,
        initialTags = draft.tags.ifEmpty { matchingDetail?.tags ?: matchingSummary?.tags.orEmpty() },
        canEditTopicMeta = isFirstFloorEdit,
        isPrivateMessage = matchingDetail?.archetype == "private_message",
        initialDraft = draft,
        onDismiss = onDismiss,
        onPublished = { result ->
            val resolvedTopicId = result.topicId?.takeIf { it > 0 } ?: draft.topicId
            val updatedTitle = result.title?.takeIf { it.isNotBlank() }
            val updatedCatId = result.updatedCategoryId
            val updatedCatMeta = updatedCatId?.let { LinuxDoRepository.findCategoryById(it) }
            val updatedTags = result.updatedTags
            val updatedPost = result.post
            if (resolvedTopicId > 0) {
                onUpdateTopics(
                    topics.map { item ->
                        if (item.id == resolvedTopicId) {
                            item.copy(
                                title = updatedTitle ?: item.title,
                                categoryId = updatedCatId ?: item.categoryId,
                                categoryName = updatedCatMeta?.displayName ?: item.categoryName,
                                categoryColorHex = updatedCatMeta?.colorHex ?: item.categoryColorHex,
                                tags = updatedTags ?: item.tags
                            )
                        } else item
                    }
                )
                activeTopicSummary?.takeIf { it.id == resolvedTopicId }?.let { cur ->
                    onUpdateActiveSummary(
                        cur.copy(
                            title = updatedTitle ?: cur.title,
                            categoryId = updatedCatId ?: cur.categoryId,
                            categoryName = updatedCatMeta?.displayName ?: cur.categoryName,
                            categoryColorHex = updatedCatMeta?.colorHex ?: cur.categoryColorHex,
                            tags = updatedTags ?: cur.tags
                        )
                    )
                }
            }
            if (activeTopicDetail?.id == resolvedTopicId && resolvedTopicId > 0) {
                if (updatedPost != null || updatedTitle != null || updatedCatId != null || updatedTags != null) {
                    activeTopicDetail?.let { detail ->
                        onUpdateActiveDetail(
                            detail.copy(
                                title = updatedTitle ?: detail.title,
                                categoryId = updatedCatId ?: detail.categoryId,
                                categoryName = updatedCatMeta?.displayName ?: detail.categoryName,
                                categoryColorHex = updatedCatMeta?.colorHex ?: detail.categoryColorHex,
                                tags = updatedTags ?: detail.tags,
                                posts = if (updatedPost != null) {
                                    detail.posts.map {
                                        if (it.id == updatedPost.id) it.copy(raw = updatedPost.raw, cookedHtml = updatedPost.cookedHtml) else it
                                    }
                                } else detail.posts
                            )
                        )
                    }
                } else {
                    val summarySnap = activeTopicSummary
                    scope.launch {
                        val refreshed = LinuxDoRepository.fetchTopicDetail(resolvedTopicId, summarySnap, trackVisit = false)
                        if (!refreshed.unavailable && activeTopicSummary?.id == resolvedTopicId) {
                            onUpdateActiveDetail(refreshed)
                        }
                    }
                }
            } else if (resolvedTopicId > 0 && activeTopicSummary?.id != resolvedTopicId) {
                onOpenTopicById(
                    resolvedTopicId,
                    updatedTitle ?: draft.title.ifBlank {
                        LinDoCommonCopy.TOPIC_NUMBER_FALLBACK.format(resolvedTopicId)
                    },
                    draft.replyToPostNumber?.takeIf { it > 1 }
                )
            }
            onDismiss()
        }
    )
}

internal const val DEFAULT_SPLIT_PANE_FRACTION = 0.42f
/** 移动端宽屏默认对半，分隔线落在折叠屏铰链位置 */
internal const val defaultSplitFractionForPlatform: Float = 0.5f

internal enum class WideLayoutMode(val split: Boolean, val label: String) {
    SPLIT(true, platformCopy("左右分栏", "Chia hai cột")),
    SINGLE(false, platformCopy("单栏", "Một cột"))
}
internal const val MIN_SPLIT_PANE_FRACTION = 0.28f
internal const val MAX_SPLIT_PANE_FRACTION = 0.62f
internal const val MIN_LEFT_PANE_WIDTH_DP = 280f
internal const val MIN_RIGHT_PANE_WIDTH_DP = 320f
internal const val FOLDABLE_COMPACT_MIN_LEFT_PANE_WIDTH_DP = 248f
internal const val FOLDABLE_COMPACT_MIN_RIGHT_PANE_WIDTH_DP = 284f
internal const val DUAL_FOLD_INNER_MIN_WIDTH_DP = 640f
internal const val DUAL_FOLD_INNER_MIN_HEIGHT_DP = 480f
internal const val DUAL_FOLD_MAX_PORTRAIT_ASPECT_RATIO = 1.42f

/**
 * 安卓直板机 + 安卓双折叠屏自适应布局判定：
 * 1. 直板机竖屏（~360–440dp）、16:10 阔折叠竖屏（如 Pura X 高宽比 ~1.60）与双折叠闭合外屏（~344–430dp）：单栏沉浸式移动布局；
 * 2. 双折叠展开内屏（近方形竖屏 ~670–760dp × 765–860dp，高宽比 <= 1.32；横屏 ~765–880dp × 670–760dp）与宽屏平板（>= 840dp）：主从双栏可调宽布局；
 * 3. 双折叠分屏多任务半屏（< 640dp）：自动平滑切回单栏移动布局。
 */
internal fun shouldUseWideSplitLayout(widthDp: Float, heightDp: Float): Boolean {
    if (widthDp >= 840f) return true
    if (widthDp < DUAL_FOLD_INNER_MIN_WIDTH_DP || heightDp < DUAL_FOLD_INNER_MIN_HEIGHT_DP) return false
    val aspect = if (widthDp > 0f) heightDp / widthDp else Float.MAX_VALUE
    return aspect < DUAL_FOLD_MAX_PORTRAIT_ASPECT_RATIO
}

/**
 * 识别可在网络恢复后自动重刷的瞬态异常文案（排除站点验证、未登录、无权限、404 已删帖等确定性状态）
 */
internal fun isTransientRecoverableLoadError(err: String?): Boolean {
    return UiErrorKind.classify(err, isAuthorized = true) == UiErrorKind.TRANSIENT_RECOVERABLE
}

internal fun isRateLimitErrorMessage(err: String?): Boolean {
    val clean = err?.trim().orEmpty()
    return clean.contains(platformCopy("频繁", "Thường xuyên")) || clean.contains("429") || clean.contains(platformCopy("限流", "Giới hạn hiện tại"))
}

internal enum class RecoverableRead { TOPIC, FEED, NEXT_PAGE }

/** Keep collecting sequentially so a read's temporary loading state cannot restart its budget. */
internal suspend fun observeReadRecovery(
    failedRead: () -> RecoverableRead?,
    pause: suspend (Long) -> Unit = { delay(it) },
    retry: suspend (RecoverableRead, Int) -> Boolean
) {
    androidx.compose.runtime.snapshotFlow(failedRead).collect { target ->
        if (target == null) return@collect
        for ((index, waitMs) in listOf(4_000L, 8_000L, 16_000L).withIndex()) {
            pause(waitMs)
            if (failedRead() != target || !retry(target, index + 1)) break
        }
    }
}

internal fun isSafeCanaryRecoverableError(err: String?): Boolean {
    return isTransientRecoverableLoadError(err) && !isRateLimitErrorMessage(err) && !err.isSiteVerificationError()
}

internal fun clampSplitPaneFraction(raw: Float): Float {
    if (raw.isNaN() || raw.isInfinite()) return DEFAULT_SPLIT_PANE_FRACTION
    return raw.coerceIn(MIN_SPLIT_PANE_FRACTION, MAX_SPLIT_PANE_FRACTION)
}

internal fun computeSplitPaneBoundsDp(availableContentWidthDp: Float): Pair<Float, Float> {
    val isCompactFoldableInner = availableContentWidthDp < 700f
    val baseMinLeft = if (isCompactFoldableInner) FOLDABLE_COMPACT_MIN_LEFT_PANE_WIDTH_DP else MIN_LEFT_PANE_WIDTH_DP
    val baseMinRight = if (isCompactFoldableInner) FOLDABLE_COMPACT_MIN_RIGHT_PANE_WIDTH_DP else MIN_RIGHT_PANE_WIDTH_DP
    val usable = (availableContentWidthDp - 1f).coerceAtLeast(baseMinLeft)
    val minLeft = minOf(baseMinLeft, usable * 0.45f)
    val maxLeft = (usable - baseMinRight).coerceAtLeast(minLeft)
    return minLeft to maxLeft
}

internal fun computeSplitPaneLeftWidthDp(availableContentWidthDp: Float, fraction: Float): Float {
    val (minLeft, maxLeft) = computeSplitPaneBoundsDp(availableContentWidthDp)
    val usable = (availableContentWidthDp - 1f).coerceAtLeast(minLeft)
    val desired = usable * clampSplitPaneFraction(fraction)
    return desired.coerceIn(minLeft, maxLeft)
}

internal fun computeUpdatedSplitFractionAfterDrag(
    availableContentWidthDp: Float,
    currentLeftWidthDp: Float,
    dragDeltaDp: Float
): Float {
    val (minLeft, maxLeft) = computeSplitPaneBoundsDp(availableContentWidthDp)
    val usable = (availableContentWidthDp - 1f).coerceAtLeast(minLeft)
    if (usable <= 0f) return DEFAULT_SPLIT_PANE_FRACTION
    val nextLeft = (currentLeftWidthDp + dragDeltaDp).coerceIn(minLeft, maxLeft)
    return clampSplitPaneFraction(nextLeft / usable)
}

internal const val WIDE_FEED_ONLY_MAX_WIDTH_DP = 820f
internal const val WIDE_READER_ONLY_MAX_WIDTH_DP = 860f

internal data class WidePaneLayoutTargets(
    val feedLeadingPadDp: Float,
    val feedWidthDp: Float,
    val readerWidthDp: Float,
    val readerCenterInsetDp: Float
)

/**
 * 宽屏主从双栏 / 仅列表居中 / 仅阅读居中三态几何计算：
 * - 双栏分屏：左侧按 `splitFraction` 占宽，右侧填满余量；
 * - 收起右侧阅读区（Feed-only）：左侧列表平滑扩展至舒适最大宽（<= 820dp）并水平居中；
 * - 收起左侧话题列表（Reader-only）：右侧阅读区占满容器，正文列平滑居中至舒适最大宽（<= 860dp）。
 */
internal fun computeWidePaneLayoutTargets(
    containerWidthDp: Float,
    splitFraction: Float,
    isFeedCollapsed: Boolean,
    isReaderCollapsed: Boolean
): WidePaneLayoutTargets {
    val safeWidth = containerWidthDp.coerceAtLeast(0f)
    val splitLeft = computeSplitPaneLeftWidthDp(safeWidth, splitFraction)
    val splitRight = (safeWidth - splitLeft - 1f).coerceAtLeast(0f)
    return when {
        isReaderCollapsed && !isFeedCollapsed -> {
            val centeredFeedWidth = safeWidth.coerceAtMost(WIDE_FEED_ONLY_MAX_WIDTH_DP)
            val leadingPad = ((safeWidth - centeredFeedWidth) / 2f).coerceAtLeast(0f)
            WidePaneLayoutTargets(
                feedLeadingPadDp = leadingPad,
                feedWidthDp = centeredFeedWidth,
                readerWidthDp = 0f,
                readerCenterInsetDp = 0f
            )
        }
        isFeedCollapsed && !isReaderCollapsed -> {
            val centeredReaderWidth = safeWidth.coerceAtMost(WIDE_READER_ONLY_MAX_WIDTH_DP)
            val centerInset = ((safeWidth - centeredReaderWidth) / 2f).coerceAtLeast(0f)
            WidePaneLayoutTargets(
                feedLeadingPadDp = 0f,
                feedWidthDp = 0f,
                readerWidthDp = safeWidth,
                readerCenterInsetDp = centerInset
            )
        }
        else -> WidePaneLayoutTargets(
            feedLeadingPadDp = 0f,
            feedWidthDp = splitLeft,
            readerWidthDp = splitRight,
            readerCenterInsetDp = 0f
        )
    }
}

/**
 * 宽屏主从双栏居中跨缝调宽手柄：
 * - 零布局缝隙（左右面板与 1.dp 细分割线严丝合缝贴合，不破坏顶栏与分割线连续感）；
 * - 提供 24.dp 宽的跨缝触控拖拽热区（手机横屏手指极易按住拖动，支持双击秒回默认黄金比例）；
 * - 中央仅保留一枚 4.dp × 34.dp 的克制胶囊手柄，拖拽时高亮为主题指示色。
 */
@Composable
internal fun LinDoResizableSplitHandleOverlay(
    seamOffsetXProvider: () -> Dp,
    isActiveDrag: Boolean,
    onDragStart: () -> Unit,
    onDragDeltaPx: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDoubleTapReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalPalette.current
    val hitWidth = 28.dp
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDragDeltaPx by rememberUpdatedState(onDragDeltaPx)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    val currentOnDoubleTapReset by rememberUpdatedState(onDoubleTapReset)

    val pillFill = if (isActiveDrag) {
        palette.tabIndicatorColor
    } else {
        palette.inkTertiary.copy(alpha = if (palette.isDark) 0.56f else 0.40f)
    }

    Box(
        modifier = modifier
            .offset {
                androidx.compose.ui.unit.IntOffset(
                    x = (seamOffsetXProvider() - (hitWidth / 2) + 0.5.dp).roundToPx(),
                    y = 0
                )
            }
            .width(hitWidth)
            .fillMaxHeight()
            .testTag("wide_split_resize_handle")
            .pointerHoverIcon(PointerIcon.Hand)
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { currentOnDoubleTapReset() }
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var gestureDragging = false
                    try {
                        var overSlop = 0f
                        val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                            change.consume()
                            overSlop = over
                        }
                        if (drag != null) {
                            gestureDragging = true
                            currentOnDragStart()
                            if (overSlop != 0f) {
                                currentOnDragDeltaPx(overSlop)
                            }
                            horizontalDrag(drag.id) { change ->
                                val deltaX = change.positionChange().x
                                if (deltaX != 0f) {
                                    currentOnDragDeltaPx(deltaX)
                                }
                                change.consume()
                            }
                        }
                    } finally {
                        if (gestureDragging) {
                            gestureDragging = false
                            currentOnDragEnd()
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(if (isActiveDrag) 5.dp else 4.dp)
                .height(if (isActiveDrag) 44.dp else 34.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(palette.cardSurface.copy(alpha = 0.92f))
                .border(
                    width = 0.5.dp,
                    color = if (isActiveDrag) palette.tabIndicatorColor else palette.hairline,
                    shape = RoundedCornerShape(99.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .width(if (isActiveDrag) 3.dp else 2.dp)
                    .height(if (isActiveDrag) 28.dp else 20.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(pillFill)
            )
        }
    }
}

