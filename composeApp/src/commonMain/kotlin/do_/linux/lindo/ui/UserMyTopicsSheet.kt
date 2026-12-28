package do_.linux.lindo.ui
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.components.*
import do_.linux.lindo.ui.navigation.*
import do_.linux.lindo.ui.overlays.*
import do_.linux.lindo.ui.profile.*
import do_.linux.lindo.ui.theme.*
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.copy.DiscourseUserActionKind
import do_.linux.lindo.core.copy.LinDoCommonCopy
import do_.linux.lindo.core.copy.LinDoMessagesCopy
import do_.linux.lindo.core.model.UserActivityItem
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.ui.components.LinDoIcons
import do_.linux.lindo.ui.components.LocalLinDoNetworkRestoreVersion
import do_.linux.lindo.ui.components.LocalSiteVerificationRestoreVersion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 一级「我的帖子」直达列表页：
 * - 独立文件抽取以保证 `LinDoApp.kt` 任意单 `@Composable` 字节码远低于 60 KB / 200 寄存器红线；
 * - 直接拉取用户发布主贴（`filter = "4"`），免去「活动 → 发布主贴」的多步跳转。
 */
@Composable
internal fun UserMyTopicsSheet(
    username: String,
    browse: MobilePage<UserActivityItem>,
    onDismiss: () -> Unit,
    onSelectTopic: (Int, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val netRestoreVer = LocalLinDoNetworkRestoreVersion.current
    var lastHandledNetRestoreVer by remember { mutableIntStateOf(netRestoreVer) }
    val siteVerifyVer = LocalSiteVerificationRestoreVersion.current
    var lastHandledSiteVerifyVer by remember { mutableIntStateOf(siteVerifyVer) }

    var items by browse.items
    var offset by browse.page
    var hasMore by browse.hasMore
    var isLoadingMore by remember { mutableStateOf(false) }
    var loadMoreError by remember { mutableStateOf(false) }
    var loadMoreJob by remember { mutableStateOf<Job?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadToken by remember { mutableIntStateOf(0) }
    var manualRecoveryRequested by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(!browse.loaded) }

    val filterParam = DiscourseUserActionKind.NEW_TOPIC.filterParam

    fun loadMoreMyTopics() {
        if (isLoading || isLoadingMore || !hasMore) return
        val retryingAfterError = loadMoreError
        isLoadingMore = true
        loadMoreError = false
        loadMoreJob = scope.launch {
            try {
                if (retryingAfterError) {
                    LinuxDoRepository.prepareForManualRecovery(explicitRetry = false)
                }
                val nextBatch = LinuxDoRepository.fetchUserActivities(
                    username = username,
                    filter = filterParam,
                    offset = offset
                )
                items = items + nextBatch
                offset += nextBatch.size
                hasMore = nextBatch.size >= 20
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                loadMoreError = true
            } finally {
                isLoadingMore = false
            }
        }
    }

    LaunchedEffect(browse, username, reloadToken) {
        if (browse.loaded && reloadToken == 0) return@LaunchedEffect
        loadMoreJob?.cancel()
        isLoadingMore = false
        loadMoreError = false
        val shouldPrepare = manualRecoveryRequested
        manualRecoveryRequested = false
        isLoading = true
        loadError = null
        try {
            if (shouldPrepare) {
                LinuxDoRepository.prepareForManualRecovery()
            }
            val loaded = LinuxDoRepository.fetchUserActivities(
                username = username,
                filter = filterParam,
                offset = 0
            )
            items = loaded
            offset = loaded.size
            hasMore = loaded.size >= 20
            browse.loaded = true
        } catch (cancelled: CancellationException) {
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
            if (!isLoading && loadError != null && (activeVerify || isTransientRecoverableLoadError(loadError))) {
                manualRecoveryRequested = false
                reloadToken++
            } else if (loadMoreError && !isLoading && !isLoadingMore) {
                loadMoreMyTopics()
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LinDoFullScreenPage(
            onBack = onDismiss,
            containerColor = palette.cardSurface
        ) {
            LinDoPageTopBar(
                title = platformCopy("我的帖子", "Bài viết của tôi"),
                onBack = onDismiss,
                trailingContent = {
                    IconButton(
                        onClick = {
                            browse.loaded = false
                            manualRecoveryRequested = true
                            isLoading = true
                            reloadToken++
                        }
                    ) {
                        Icon(
                            imageVector = LinDoIcons.Refresh,
                            contentDescription = LinDoCommonCopy.REFRESH.text,
                            modifier = Modifier.size(19.dp),
                            tint = palette.inkSecondary
                        )
                    }
                }
            )
            HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)

            when {
                isLoading -> {
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        LinDoLoadingIndicator(label = LinDoCommonCopy.LOADING.text)
                    }
                }

                loadError != null && items.isEmpty() -> {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        LinDoLoadFailure(loadError!!) {
                            manualRecoveryRequested = true
                            isLoading = true
                            reloadToken++
                        }
                    }
                }

                items.isEmpty() -> {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        LinDoEmptyState(message = platformCopy("暂未发布过话题", "Chưa đăng chủ đề nào"), showMascot = true)
                    }
                }

                else -> {
                    LazyColumn(
                        state = browse.list,
                        modifier = Modifier.weight(1f).fillMaxWidth().testTag("user_my_topics_list"),
                        contentPadding = PaddingValues(vertical = 4.dp)
                    ) {
                        if (loadError != null) {
                            item(key = "error") {
                                LinDoLoadFailure(loadError!!) {
                                    manualRecoveryRequested = true
                                    isLoading = true
                                    reloadToken++
                                }
                            }
                        }
                        itemsIndexed(items, key = { idx, act -> "my_topic_${act.topicId}_$idx" }) { _, act ->
                            ProfileActivityRow(
                                activity = act,
                                showActionLabel = false
                            ) {
                                onSelectTopic(act.topicId, act.title)
                            }
                        }
                        if (loadError == null) {
                            item(key = "my_topics_footer") {
                                LinearPulseLoadingFooter(
                                    isLoadingMore = isLoadingMore,
                                    hasMore = hasMore,
                                    loadedCount = items.size,
                                    isError = loadMoreError,
                                    onLoadMore = ::loadMoreMyTopics
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 人员信息卡片 1:1 几何对齐原地加载骨架屏（消除加载前短卡片、加载后突兀撑高的跳动）：
 * - 预先占位简介、行内社区指标条、吸顶 4 分栏及动态流占位行，加载完成后数据原地填充。
 */
internal fun LazyListScope.publicUserProfileInPlaceSkeletonItems() {
    item(key = "profile_in_place_skeleton") {
        val palette = LocalPalette.current
        // Two-Tier Motion (AGENTS.md §6): functional loading skeletons animate by default
        // (!palette.isLightweight and OS motion LocalLinDoAnimations.current), never gated on `enableAnimations`.
        val animateSkeleton = !palette.isLightweight && do_.linux.lindo.ui.LocalLinDoAnimations.current
        val pulseAlpha = if (animateSkeleton) {
            val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "publicUserProfileSkeleton")
            transition.animateFloat(
                initialValue = 0.52f,
                targetValue = 1.0f,
                animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                    animation = androidx.compose.animation.core.tween(durationMillis = 850),
                    repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
                ),
                label = "publicUserProfileSkeletonAlpha"
            ).value
        } else {
            1.0f
        }
        val blockColor = palette.subtleSurface.copy(alpha = (palette.subtleSurface.alpha * pulseAlpha).coerceIn(0.08f, 1f))
        val blockShape = RoundedCornerShape(4.dp)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("public_user_profile_skeleton")
                .padding(top = 6.dp)
        ) {
            Box(Modifier.fillMaxWidth(0.88f).height(13.dp).clip(blockShape).background(blockColor))
            Spacer(Modifier.height(7.dp))
            Box(Modifier.fillMaxWidth(0.56f).height(12.dp).clip(blockShape).background(blockColor))

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(thickness = 0.5.dp, color = palette.hairline.copy(alpha = 0.6f))
            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                Box(Modifier.width(56.dp).height(15.dp).clip(blockShape).background(blockColor))
                Box(Modifier.width(68.dp).height(15.dp).clip(blockShape).background(blockColor))
                Box(Modifier.width(68.dp).height(15.dp).clip(blockShape).background(blockColor))
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Text(
                    text = LinDoMessagesCopy.USER_TAB_ACTIVITY.text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.inkSecondary
                )
                Text(platformCopy("主题", "Chủ đề"), fontSize = 13.sp, color = palette.inkTertiary)
                Text(platformCopy("回复", "Trả lời"), fontSize = 13.sp, color = palette.inkTertiary)
                Text(platformCopy("徽章", "Huy hiệu"), fontSize = 13.sp, color = palette.inkTertiary)
            }
            HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)

            repeat(4) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(Modifier.width(96.dp).height(11.dp).clip(blockShape).background(blockColor))
                        Box(Modifier.width(34.dp).height(11.dp).clip(blockShape).background(blockColor))
                    }
                    Box(Modifier.fillMaxWidth(0.82f).height(15.dp).clip(blockShape).background(blockColor))
                    Box(Modifier.fillMaxWidth(0.62f).height(13.dp).clip(blockShape).background(blockColor))
                }
                HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
            }
        }
    }
}

/**
 * 扁平化内联社区数据指标条（对齐桌面端 Lindo 原生排版，无框套框设计）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PublicUserInlineMetricsSection(
    likesReceived: String,
    daysVisited: String,
    readTime: String,
    topicsEntered: String,
    postsRead: String,
    likesGiven: String,
    topicsCreated: String,
    postsCreated: String,
    expanded: Boolean,
    onToggleExpanded: () -> Unit
) {
    val palette = LocalPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 6.dp)
    ) {
        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline.copy(alpha = 0.6f))
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                InlineMetricPair(likesReceived, LinDoMessagesCopy.STAT_LIKES_RECEIVED.text)
                InlineMetricPair(daysVisited, LinDoMessagesCopy.STAT_DAYS_VISITED.text)
                InlineMetricPair(readTime, LinDoMessagesCopy.STAT_READ_TIME.text)
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onToggleExpanded)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = if (expanded) {
                        LinDoMessagesCopy.COLLAPSE_COMMUNITY_DATA.text
                    } else {
                        LinDoMessagesCopy.COMMUNITY_DATA_BTN.text
                    },
                    fontSize = 11.8.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.inkTertiary
                )
                Icon(
                    imageVector = if (expanded) LinDoIcons.ChevronUp else LinDoIcons.ChevronDown,
                    contentDescription = null,
                    modifier = Modifier.size(13.dp),
                    tint = palette.inkTertiary
                )
            }
        }
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                InlineMetricPair(topicsEntered, LinDoMessagesCopy.STAT_TOPICS_ENTERED.text)
                InlineMetricPair(postsRead, LinDoMessagesCopy.STAT_POSTS_READ.text)
                InlineMetricPair(likesGiven, LinDoMessagesCopy.STAT_LIKES_GIVEN.text)
                InlineMetricPair(topicsCreated, LinDoMessagesCopy.STAT_TOPICS_CREATED.text)
                InlineMetricPair(postsCreated, LinDoMessagesCopy.STAT_POSTS_CREATED.text)
            }
        }
    }
}

@Composable
private fun InlineMetricPair(value: String, label: String) {
    val palette = LocalPalette.current
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = value,
            color = palette.inkPrimary,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = label,
            color = palette.inkTertiary,
            fontSize = 11.8.sp
        )
    }
}
