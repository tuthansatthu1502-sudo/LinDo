package do_.linux.lindo.ui
import do_.linux.lindo.core.copy.platformCopy

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.copy.LinDoFeedCopy
import do_.linux.lindo.ui.components.LinDoIcons

@Composable
internal fun MessageUnreadDot() {
    Box(Modifier.size(8.dp).background(Color(0xFFEB3649), CircleShape).testTag("message_unread_dot"))
}

// Keep the numeric text out of the tab label while exposing its count to screen readers.
@Composable
internal fun MessageUnreadCountBadge(
    count: Int,
    label: String,
    modifier: Modifier = Modifier
) {
    if (count <= 0) return
    val palette = LocalPalette.current
    val badgeColor = if (palette.isLightweight) Color(0xFFE05A56) else MessageBadgeRed
    val shape = if (palette.isLightweight) RoundedCornerShape(3.dp) else CircleShape
    val valueText = if (count > 99) "99+" else count.toString()

    Box(
        modifier = modifier
            .height(16.dp)
            .widthIn(min = 16.dp)
            .background(badgeColor, shape)
            .padding(horizontal = if (count < 10) 4.dp else 4.5.dp)
            .semantics {
                contentDescription = platformCopy("有未读$label", "Có $label chưa đọc")
                stateDescription = platformCopy("$valueText 条未读", "$valueText chưa đọc")
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = valueText,
            color = Color.White,
            fontSize = 10.sp,
            lineHeight = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.clearAndSetSemantics {}
        )
    }
}

/**
 * 消息中心阅读历史中后台收到新通知时的不打断顶部提示胶囊（「↑ 有新消息」）：
 * - 用户在向下翻阅消息列表时绝不自动清页瞬移回顶，点击胶囊或主动下拉刷新时才回顶合入最新通知。
 */
@Composable
internal fun BoxScope.MessagesPendingNewPill(
    topClearance: Dp,
    floatingGlassHeader: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalPalette.current
    val pillShape = if (palette.isLightweight) RoundedCornerShape(6.dp) else CircleShape
    val pillBg = if (palette.isDark) Color(0xFF1B202A) else palette.elevatedCardSurface

    Box(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = topClearance + 8.dp, start = 12.dp, end = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .height(31.dp)
                .testTag("messages_pending_new_pill")
                .then(
                    if (floatingGlassHeader && !palette.isLightweight) {
                        Modifier.floatingGlass(palette, pillShape)
                    } else {
                        Modifier
                            .shadow(
                                elevation = if (palette.isLightweight) 0.dp else if (palette.isDark) 6.dp else 3.dp,
                                shape = pillShape,
                                clip = false
                            )
                            .background(pillBg, pillShape)
                            .border(0.6.dp, palette.brandGold.copy(alpha = 0.55f), pillShape)
                    }
                )
                .clip(pillShape)
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = LinDoIcons.Refresh,
                contentDescription = null,
                modifier = Modifier.size(13.dp),
                tint = palette.brandGold
            )
            Text(
                text = platformCopy("有新消息", "Có tin nhắn mới"),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = palette.brandGold,
                maxLines = 1
            )
        }
    }
}

/**
 * 消息中心（通知 / 私信）统一原生下拉刷新容器：
 * - 与首页 `CommunityHomeFeedPane` 保持一致的 28.dp 防误触死区、88.dp 触发阈值与悬浮胶囊指示器。
 */
@Composable
internal fun MessagesPullRefreshBox(
    listState: LazyListState,
    isEmpty: Boolean,
    isRefreshing: Boolean,
    topClearance: Dp,
    floatingGlassHeader: Boolean,
    onRefresh: () -> Unit,
    showPendingNewPill: Boolean = false,
    onClickPendingNewPill: () -> Unit = onRefresh,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = LocalPalette.current
    val density = LocalDensity.current
    var pullDownPx by remember { mutableFloatStateOf(0f) }
    var pullTriggeredRefresh by remember { mutableStateOf(false) }

    LaunchedEffect(isRefreshing) {
        if (!isRefreshing) pullTriggeredRefresh = false
    }

    val pullDeadZonePx = with(density) { 28.dp.toPx() }
    val pullThresholdPx = with(density) { 88.dp.toPx() }
    val maxPullPx = with(density) { 142.dp.toPx() }
    val latestOnRefresh by rememberUpdatedState(onRefresh)
    val latestIsEmpty by rememberUpdatedState(isEmpty)

    LaunchedEffect(listState, isRefreshing, pullThresholdPx) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (!scrolling && !isRefreshing && pullDownPx > 0f) {
                val shouldRefresh = pullDownPx >= pullThresholdPx
                pullDownPx = 0f
                if (shouldRefresh) {
                    pullTriggeredRefresh = true
                    latestOnRefresh()
                }
            }
        }
    }

    val pullNestedScroll = remember(listState, isRefreshing, pullThresholdPx, maxPullPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (pullDownPx > 0f && available.y < 0f) {
                    val consumed = maxOf(available.y, -pullDownPx)
                    pullDownPx = (pullDownPx + consumed).coerceAtLeast(0f)
                    return Offset(0f, consumed)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                val atTop = latestIsEmpty || (
                    listState.firstVisibleItemIndex == 0 &&
                        listState.firstVisibleItemScrollOffset == 0
                )
                if (source == NestedScrollSource.UserInput &&
                    available.y > 0f &&
                    consumed.y == 0f &&
                    !isRefreshing &&
                    atTop
                ) {
                    pullDownPx = (pullDownPx + available.y * 0.45f).coerceAtMost(maxPullPx)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (pullDownPx > 0f) {
                    val shouldRefresh = pullDownPx >= pullThresholdPx && !isRefreshing
                    pullDownPx = 0f
                    if (shouldRefresh) {
                        pullTriggeredRefresh = true
                        latestOnRefresh()
                    }
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(pullNestedScroll)
    ) {
        content()

        val showPullOverlay = pullDownPx >= pullDeadZonePx
        if (showPullOverlay || (isRefreshing && pullTriggeredRefresh)) {
            val pillText = when {
                isRefreshing -> LinDoFeedCopy.PULL_REFRESHING.text
                pullDownPx >= pullThresholdPx -> LinDoFeedCopy.PULL_RELEASE_TO_REFRESH.text
                else -> LinDoFeedCopy.PULL_DOWN_TO_REFRESH.text
            }
            val pillShape = if (palette.isLightweight) RoundedCornerShape(6.dp) else CircleShape
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = topClearance + 8.dp, start = 12.dp, end = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .height(36.dp)
                        .testTag("messages_pull_refresh_indicator")
                        .then(
                            if (floatingGlassHeader && !palette.isLightweight) {
                                Modifier.floatingGlass(palette, pillShape)
                            } else {
                                Modifier
                                    .shadow(
                                        elevation = if (palette.isLightweight) 0.dp else if (palette.isDark) 6.dp else 3.dp,
                                        shape = pillShape,
                                        clip = false
                                    )
                                    .background(
                                        (if (palette.isDark) palette.cardSurface else palette.elevatedCardSurface).copy(alpha = 0.96f),
                                        pillShape
                                    )
                                    .border(0.6.dp, palette.hairline, pillShape)
                            }
                        )
                        .padding(horizontal = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LinDoMascot(
                        state = LinDoMascotState.Loading,
                        compact = true,
                        size = 20.dp,
                        animate = isRefreshing || showPullOverlay,
                        useIconArtwork = true
                    )
                    Text(
                        text = pillText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.inkPrimary,
                        maxLines = 1
                    )
                }
            }
        } else if (showPendingNewPill && !isRefreshing) {
            MessagesPendingNewPill(
                topClearance = topClearance,
                floatingGlassHeader = floatingGlassHeader,
                onClick = onClickPendingNewPill
            )
        }
    }
}
