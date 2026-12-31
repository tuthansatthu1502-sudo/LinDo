// @contract
// Owned state:    UI-scoped Compose remember/state (GoogleM3NavigationBar, LinDoRefreshActionIcon)
// Inputs/Events:  same package do_.linux.lindo.ui
// Forbidden:      adding business/network policy logic inside UI composables; keep <60KB bytecode per @Composable
// Log tag:        [ui.nav_bars]
// Targeted test:  scripts/fast-verify.sh --compose-only

package do_.linux.lindo.ui.navigation
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.*
import do_.linux.lindo.ui.home.*
import do_.linux.lindo.ui.theme.*
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.copy.*
import do_.linux.lindo.core.model.TopicSummary
import do_.linux.lindo.core.model.UserNotificationItem
import do_.linux.lindo.core.discourse.BrowseTagOption
import do_.linux.lindo.core.network.NotificationReadCoordinator
import do_.linux.lindo.core.compose.*
import do_.linux.lindo.core.site.PinnedTopicsStore
import do_.linux.lindo.ui.components.LinDoIcons
import lindo.composeapp.generated.resources.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

internal fun Modifier.frostedTopBarGlass(
    palette: LinDoThemePalette,
    baseSurface: Color = palette.cardSurface
): Modifier {
    val alpha = if (palette.isDark) 0.76f else 0.78f
    return background(baseSurface.copy(alpha = alpha))
}

internal fun Modifier.outerGlassShadow(
    shape: androidx.compose.ui.graphics.Shape,
    elevation: Dp,
    isDark: Boolean
): Modifier = if (elevation <= 0.dp) {
    this
} else {
    drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val clipMask = Path().apply {
            when (outline) {
                is androidx.compose.ui.graphics.Outline.Rectangle -> addRect(outline.rect)
                is androidx.compose.ui.graphics.Outline.Rounded -> addRoundRect(outline.roundRect)
                is androidx.compose.ui.graphics.Outline.Generic -> addPath(outline.path)
            }
        }
        val maxBlurPx = (elevation * 2.4f).toPx()
        val maxDropY = (elevation * 0.45f).toPx()
        val steps = 6
        val baseStepAlpha = if (isDark) 0.042f else 0.013f
        onDrawBehind {
            clipPath(clipMask, androidx.compose.ui.graphics.ClipOp.Difference) {
                for (i in 1..steps) {
                    val t = i.toFloat() / steps.toFloat()
                    val spread = maxBlurPx * (t * t * 0.65f + t * 0.35f)
                    val dy = maxDropY * t
                    val stepColor = Color.Black.copy(alpha = baseStepAlpha * (1.15f - 0.55f * t))
                    when (outline) {
                        is androidx.compose.ui.graphics.Outline.Rounded -> {
                            val rr = outline.roundRect
                            val baseR = rr.topLeftCornerRadius.x
                            val r = (baseR + spread).coerceAtLeast(0f)
                            drawRoundRect(
                                color = stepColor,
                                topLeft = Offset(rr.left - spread, rr.top - spread * 0.72f + dy),
                                size = androidx.compose.ui.geometry.Size(
                                    rr.width + spread * 2f,
                                    rr.height + spread * 1.72f
                                ),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r)
                            )
                        }
                        is androidx.compose.ui.graphics.Outline.Rectangle -> {
                            val rect = outline.rect
                            drawRoundRect(
                                color = stepColor,
                                topLeft = Offset(rect.left - spread, rect.top - spread * 0.72f + dy),
                                size = androidx.compose.ui.geometry.Size(
                                    rect.width + spread * 2f,
                                    rect.height + spread * 1.72f
                                ),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(spread, spread)
                            )
                        }
                        is androidx.compose.ui.graphics.Outline.Generic -> {
                            drawPath(
                                path = outline.path,
                                color = stepColor,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = spread * 2f)
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun Modifier.floatingGlass(
    palette: LinDoThemePalette,
    shape: androidx.compose.ui.graphics.Shape = CircleShape,
    elevation: Dp = 4.dp
): Modifier {
    if (palette.isLightweight) {
        return this
            .background(palette.cardSurface, RectangleShape)
            .border(0.75.dp, palette.hairline, RectangleShape)
    }
    val glassColor = if (palette.isDark) {
        palette.cardSurface.copy(alpha = 0.78f)
    } else {
        palette.elevatedCardSurface.copy(alpha = 0.80f)
    }
    val borderColor = if (palette.isDark) {
        palette.inkSecondary.copy(alpha = 0.26f)
    } else {
        palette.inkSecondary.copy(alpha = 0.16f)
    }
    return outerGlassShadow(shape = shape, elevation = elevation, isDark = palette.isDark)
        .background(glassColor, shape)
        .border(0.65.dp, borderColor, shape)
}

@Composable
internal fun androidx.compose.foundation.layout.BoxScope.AndroidTopStatusScrim(palette: LinDoThemePalette) {
    val statusH = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    if (statusH > 0.dp) {
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(statusH + 4.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            palette.cardSurface.copy(alpha = if (palette.isDark) 0.54f else 0.60f),
                            Color.Transparent
                        )
                    )
                )
        )
    }
}

/**
 * 理想型社区 5-Tab 底部导航栏：
 * 遵循「去底色块、充足顶部留白、纯线条/主题色区分」设计语言：
 * `首页` · `发现` · `+ 发布`（纯主题色加号，无底色块） · `消息`（带未读角标） · `我的`
 */
@Composable
internal fun GoogleM3NavigationBar(
    currentTab: MainTab,
    unreadCount: Int = 0,
    chatUnread: Boolean = false,
    hasUpdate: Boolean = false,
    onSelectTab: (MainTab) -> Unit,
    onPublishClick: () -> Unit = {},
    trailingActionsWidth: Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    val palette = LocalPalette.current
    val navOrder = CommunityCustomization.preferences.navOrder
    val hideMascot = LocalLinDoHideMascot.current
    val dockedFlat = palette.isLightweight && trailingActionsWidth == 0.dp

    val innerPillShape = if (palette.isLightweight) RectangleShape else RoundedCornerShape(99.dp)
    val activeSlot = navOrder.indexOfFirst { it.tab == currentTab }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .then(if (dockedFlat) Modifier.background(palette.canvas) else Modifier)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .then(
                if (dockedFlat) Modifier
                else Modifier.padding(start = 24.dp, end = 24.dp, top = NavigationTopGap, bottom = NavigationBottomGap)
            ),
        contentAlignment = Alignment.CenterStart
    ) {
        if (dockedFlat) {
            HorizontalDivider(
                modifier = Modifier.align(Alignment.TopCenter),
                thickness = 0.5.dp,
                color = palette.hairline
            )
        }
        // The right-hand controls end 12 dp from the edge. The dock's 24 dp outer margin
        // already supplies the other 12 dp of separation when both groups share the row.
        val availableWidth = (maxWidth - trailingActionsWidth).coerceAtLeast(0.dp)
        val dockWidth = if (dockedFlat) maxWidth else minOf(432.dp, availableWidth)
        val dockStart = if (dockedFlat) 0.dp else minOf((maxWidth - dockWidth) / 2, availableWidth - dockWidth)
        BoxWithConstraints(
            modifier = Modifier
                .offset(x = dockStart)
                .width(dockWidth)
                .testTag("main_navigation_bar")
                .then(if (dockedFlat) Modifier.background(palette.canvas) else Modifier.floatingGlass(palette))
        ) {
            val horizontalPad = if (dockedFlat) 4.dp else 5.dp
            val verticalPad = if (dockedFlat) 5.dp else 4.dp
            val slotWidth = ((maxWidth - horizontalPad * 2) / 5f).coerceAtLeast(0.dp)
            val indicatorOffsetX by animateDpAsState(
                targetValue = slotWidth * activeSlot,
                animationSpec = spring(
                    dampingRatio = 0.9f,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "navigationSelectionOffset"
            )

            // 共用一个滑动选区，位移在放置阶段读取，避免动画逐帧触发布局测量；轻量主题改为纯平无发光胶囊。
            if (!palette.isLightweight) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .padding(horizontal = horizontalPad, vertical = verticalPad)
                ) {
                    Box(
                        modifier = Modifier
                            .offset { androidx.compose.ui.unit.IntOffset(indicatorOffsetX.roundToPx(), 0) }
                            .width(slotWidth)
                            .fillMaxHeight()
                            .shadow(
                                elevation = 2.dp,
                                shape = innerPillShape,
                                clip = false,
                                ambientColor = Color.Black.copy(alpha = if (palette.isDark) 0.30f else 0.06f),
                                spotColor = Color.Black.copy(alpha = if (palette.isDark) 0.35f else 0.08f)
                            )
                            .background(
                                brush = Brush.verticalGradient(
                                    colors = if (palette.isDark) {
                                        listOf(
                                            palette.brandGold.copy(alpha = 0.10f),
                                            palette.brandGold.copy(alpha = 0.045f)
                                        )
                                    } else {
                                        listOf(
                                            palette.activeChipBg.copy(alpha = 0.85f),
                                            palette.activeChipBg.copy(alpha = 0.50f)
                                        )
                                    }
                                ),
                                shape = innerPillShape
                            )
                            .border(
                                width = 0.6.dp,
                                brush = Brush.verticalGradient(
                                    colors = if (palette.isDark) {
                                        listOf(
                                            Color.White.copy(alpha = 0.20f),
                                            Color.White.copy(alpha = 0.06f)
                                        )
                                    } else {
                                        listOf(
                                            Color.White,
                                            Color.White.copy(alpha = 0.40f)
                                        )
                                    }
                                ),
                                shape = innerPillShape
                            )
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPad, vertical = verticalPad),
                verticalAlignment = Alignment.CenterVertically
            ) {
                navOrder.forEach { item ->
                    val tab = item.tab
                    if (tab == null) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(innerPillShape)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { onPublishClick() }
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier.size(width = 34.dp, height = 26.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = LinDoIcons.Plus,
                                    contentDescription = LinDoCommonCopy.PUBLISH.text,
                                    modifier = Modifier.size(22.dp),
                                    tint = palette.tabIndicatorColor
                                )
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = LinDoCommonCopy.PUBLISH.text,
                                fontSize = 10.5.sp,
                                lineHeight = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.tabIndicatorColor,
                                maxLines = 1
                            )
                        }
                    } else {
                        val selected = currentTab == tab
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(innerPillShape)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { onSelectTab(tab) }
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier.size(width = 34.dp, height = 26.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                val currentAppIcon = LocalLinDoAppIcon.current ?: LinDoAppIcon.Default
                                val effectiveHomeArtwork = currentAppIcon.artwork.resolveDisplayedArtwork(hideMascot)
                                val isHomeCustomIcon = tab == MainTab.HOME &&
                                    !palette.isLightweight &&
                                    !(hideMascot && effectiveHomeArtwork == LinDoIconArtwork.Official)
                                if (isHomeCustomIcon) {
                                    LinDoIconArtworkImage(
                                        artwork = effectiveHomeArtwork,
                                        contentDescription = tab.title,
                                        modifier = Modifier
                                            .size(26.dp)
                                            .graphicsLayer { alpha = if (selected) 1f else 0.84f },
                                        respectHideMascot = false
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.title,
                                        modifier = Modifier.size(20.dp),
                                        tint = if (selected) palette.brandGold else palette.inkSecondary
                                    )
                                }

                                if (tab == MainTab.MESSAGES && unreadCount > 0) {
                                    val badgeText = if (unreadCount > 99) LinDoCommonCopy.BADGE_OVERFLOW_99.text else unreadCount.toString()
                                    val isSingleDigit = badgeText.length == 1
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .offset(x = if (isSingleDigit) (-1).dp else 2.dp, y = (-2).dp)
                                            .then(
                                                if (isSingleDigit) {
                                                    Modifier.size(15.dp)
                                                } else {
                                                    Modifier
                                                        .height(15.dp)
                                                        .widthIn(min = 19.dp)
                                                }
                                            )
                                            .clip(CircleShape)
                                            .background(MessageBadgeRed)
                                            .semantics { if (chatUnread) contentDescription = platformCopy("有未读聊天", "Có tin nhắn chưa đọc") }
                                            .padding(horizontal = if (isSingleDigit) 0.dp else 4.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = badgeText,
                                            fontSize = 9.sp,
                                            lineHeight = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                                if (tab == MainTab.PROFILE && hasUpdate) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .offset(x = (-2).dp, y = 0.dp)
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(palette.brandGold)
                                            .testTag("nav_profile_update_dot")
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = tab.title,
                                fontSize = 10.5.sp,
                                lineHeight = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) palette.brandGold else palette.inkSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

internal const val UNREAD_FOREGROUND_POLL_INTERVAL_MS = 30_000L
internal const val UNREAD_FOREGROUND_LIVE_FALLBACK_POLL_INTERVAL_MS = 90_000L
internal const val UNREAD_RESUME_SYNC_MIN_AGE_MS = 10_000L
internal const val UNREAD_RESUME_SYNC_DELAY_MS = 2_000L
internal const val UNREAD_BACKOFF_BASE_MS = 60_000L
internal const val UNREAD_BACKOFF_MAX_MS = 180_000L

internal fun mergeLiveCachedNotifications(
    current: List<UserNotificationItem>,
    cached: List<UserNotificationItem>
): List<UserNotificationItem> {
    if (cached.isEmpty()) {
        val unreadIds = ArrayList<Int>(current.size)
        for (item in current) {
            if (!item.read) unreadIds.add(item.id)
        }
        val locallyReadIds = NotificationReadCoordinator.filterLocallyReadIds(unreadIds)
        if (locallyReadIds.isEmpty()) return current
        return current.map { item ->
            if (!item.read && item.id in locallyReadIds) item.copy(read = true)
            else item
        }
    }
    val freshIds = cached.mapTo(HashSet(cached.size)) { it.id }
    val unreadIds = ArrayList<Int>(cached.size + current.size)
    for (item in cached) {
        if (!item.read) unreadIds.add(item.id)
    }
    for (item in current) {
        if (item.id !in freshIds && !item.read) unreadIds.add(item.id)
    }
    val locallyReadIds = NotificationReadCoordinator.filterLocallyReadIds(unreadIds)
    val normalizedCached = cached.map { item ->
        if (!item.read && item.id in locallyReadIds) item.copy(read = true)
        else item
    }
    val olderTail = current.mapNotNull { item ->
        if (item.id in freshIds) null
        else if (!item.read && item.id in locallyReadIds) item.copy(read = true)
        else item
    }
    return normalizedCached + olderTail
}

@Composable
internal fun LinDoRefreshActionIcon(
    isRefreshing: Boolean,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    tint: Color = LocalPalette.current.inkSecondary,
    refreshingTint: Color = LocalPalette.current.brandGold,
    failed: Boolean = false,
    resetKey: Any? = null,
    doneDurationMs: Long = 1150L
) {
    val palette = LocalPalette.current
    var wasRefreshing by remember(resetKey) { mutableStateOf(false) }
    var showDone by remember(resetKey) { mutableStateOf(false) }

    LaunchedEffect(isRefreshing, failed, resetKey, doneDurationMs) {
        if (isRefreshing) {
            showDone = false
            wasRefreshing = true
        } else if (wasRefreshing) {
            wasRefreshing = false
            if (!failed) {
                showDone = true
                delay(doneDurationMs)
                showDone = false
            } else {
                showDone = false
            }
        }
    }

    // Functional refresh progress rotation should always spin while actively refreshing & focused
    // (even when decorative UI animations are disabled, matching Desktop parity).
    val spinAngleState = if (isRefreshing && LocalWindowInfo.current.isWindowFocused) {
        rememberInfiniteTransition(label = "lindo_refresh_spin").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850, easing = LinearEasing)
            ),
            label = "lindo_refresh_angle"
        )
    } else null

    val iconVector = if (!isRefreshing && showDone) LinDoIcons.Check else LinDoIcons.Refresh
    val iconTint = when {
        isRefreshing -> refreshingTint
        showDone -> palette.onSuccessContainer
        else -> tint
    }
    val statusText = when {
        isRefreshing -> "refreshing"
        showDone -> "done"
        else -> "idle"
    }
    Icon(
        imageVector = iconVector,
        contentDescription = contentDescription,
        modifier = modifier
            .size(size)
            .semantics { stateDescription = statusText }
            .graphicsLayer {
                rotationZ = if (isRefreshing) (spinAngleState?.value ?: 0f) else 0f
            },
        tint = iconTint
    )
}

internal fun normalizeTagInput(raw: String): String =
    raw.trim().trimStart('#').trim()

internal val CURATED_BROWSE_TAGS: List<String> = listOf(
    platformCopy("人工智能", "trí tuệ nhân tạo"), "OpenAI", "Claude", "Docker", "Linux", platformCopy("开源项目", "Các dự án nguồn mở"),
    "Cursor", "DeepSeek", "VPS", platformCopy("自建服务", "Dịch vụ tự xây dựng"), platformCopy("纯水", "nước tinh khiết"), platformCopy("福利", "phúc lợi"), platformCopy("抽奖", "Xổ số")
)

internal fun buildBrowseTagSuggestions(
    topics: List<TopicSummary>,
    remoteTags: List<BrowseTagOption>,
    query: String,
    maxItems: Int = 24
): List<BrowseTagOption> {
    val freq = LinkedHashMap<String, Pair<String, Int>>()
    for (topic in topics) {
        for (rawTag in topic.tags) {
            val clean = normalizeTagInput(rawTag)
            if (clean.isEmpty()) continue
            val key = clean.lowercase()
            val prev = freq[key]
            freq[key] = if (prev == null) clean to 1 else prev.first to (prev.second + 1)
        }
    }
    val localPool = ArrayList<BrowseTagOption>()
    val seenLocal = HashSet<String>()
    freq.entries
        .sortedByDescending { it.value.second }
        .forEach { (key, pair) ->
            if (seenLocal.add(key)) {
                localPool.add(BrowseTagOption(name = pair.first, count = 0))
            }
        }
    for (popular in CURATED_BROWSE_TAGS) {
        val key = popular.lowercase()
        if (seenLocal.add(key)) {
            localPool.add(BrowseTagOption(name = popular, count = 0))
        }
    }

    val cleanQuery = normalizeTagInput(query).lowercase()
    if (cleanQuery.isEmpty()) {
        return localPool.take(maxItems)
    }

    val remoteByKey = LinkedHashMap<String, BrowseTagOption>()
    for (remote in remoteTags) {
        val clean = normalizeTagInput(remote.name)
        if (clean.isEmpty()) continue
        val key = clean.lowercase()
        if (!remoteByKey.containsKey(key)) {
            remoteByKey[key] = BrowseTagOption(name = clean, count = remote.count.coerceAtLeast(0))
        }
    }

    val localMatched = localPool.filter { it.name.lowercase().contains(cleanQuery) }
        .sortedBy { if (it.name.lowercase().startsWith(cleanQuery)) 0 else 1 }
        .map { local ->
            val key = local.name.lowercase()
            val remoteMatch = remoteByKey[key]
            if (remoteMatch != null) BrowseTagOption(name = local.name, count = remoteMatch.count) else local
        }

    val merged = ArrayList<BrowseTagOption>(minOf(maxItems, localMatched.size + remoteByKey.size))
    val seenMerged = HashSet<String>()
    for (item in localMatched) {
        if (seenMerged.add(item.name.lowercase())) {
            merged.add(item)
            if (merged.size >= maxItems) return merged
        }
    }
    for ((key, remote) in remoteByKey) {
        if (seenMerged.add(key)) {
            merged.add(remote)
            if (merged.size >= maxItems) return merged
        }
    }
    return merged
}

