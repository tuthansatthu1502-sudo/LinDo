// @contract
// Owned state:    UI-scoped Compose remember/state (CommunityDiscoverScreen, DiscoverPortalCard, CategoryBentoCard)
// Inputs/Events:  same package do_.linux.lindo.ui
// Forbidden:      adding business/network policy logic inside UI composables; keep <60KB bytecode per @Composable
// Log tag:        [ui.discover]
// Targeted test:  scripts/fast-verify.sh --compose-only

package do_.linux.lindo.ui.discover
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.*
import do_.linux.lindo.ui.components.*
import do_.linux.lindo.ui.home.*
import do_.linux.lindo.ui.navigation.*
import do_.linux.lindo.ui.theme.*
import do_.linux.lindo.core.update.AppUpdateManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.copy.*
import do_.linux.lindo.core.model.TopicSummary
import do_.linux.lindo.core.discourse.LinuxDoCategoryMeta
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.compose.*
import do_.linux.lindo.core.site.LinuxDoSiteRules
import do_.linux.lindo.ui.components.LinDoIcons
import lindo.composeapp.generated.resources.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 理想型社区（Warm Minimalist Editorial）「发现」页：
 * - 顶栏：左侧「发现」大标题 + 右侧线性搜索图标（无二级 Tab，版块/标签/生态一页流式完整呈现）
 * - 「正在热议」：拉取官方 `/top.json?period=daily` 真实今日热榜数据，支持手动刷新
 * - 「社区版块」：3 列莫兰迪低饱和度版块卡片
 * - 「热门社区标签」：双列热门 #Tag 快捷筛选入口
 * - 「LINUX DO 官方生态矩阵」：双列生态与社区服务入口（已移除「不止于讨论」板块）
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CommunityDiscoverScreen(
    hotTopics: List<TopicSummary>,
    isAuthorized: Boolean = true,
    isLoadingHot: Boolean = false,
    onRefreshHot: () -> Unit = {},
    browse: DiscoverList = remember { DiscoverList() },
    onSelectCategory: (Int) -> Unit,
    onSelectTag: (String) -> Unit = {},
    onSelectTopic: (TopicSummary) -> Unit,
    onOpenGlobalSearch: () -> Unit = {},
    onOpenWebUrl: (String) -> Unit = {}
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val catalogVer = LinuxDoRepository.categoryCatalogVersion
    val categoryRows = remember(catalogVer) {
        LinuxDoRepository.categories.chunked(2)
    }
    var hotPeriod by browse.hotPeriod
    var weekly by browse.weekly
    var loadingPeriodHot by remember { mutableStateOf(false) }
    val displayedHotTopics = (if (hotPeriod == "weekly") weekly.ifEmpty { hotTopics } else hotTopics).take(10)
    fun loadHotForPeriod(targetPeriod: String) {
        if (targetPeriod == "daily" || weekly.isNotEmpty()) {
            hotPeriod = targetPeriod
            return
        }
        loadingPeriodHot = true
        scope.launch {
            try {
                val fetched = LinuxDoRepository.fetchDiscoverHotTopics(limit = 10, period = targetPeriod)
                if (fetched.isNotEmpty()) {
                    weekly = fetched
                    hotPeriod = targetPeriod
                }
            } finally {
                loadingPeriodHot = false
            }
        }
    }

    val popularTagRows = remember {
        listOf(
            platformCopy("人工智能", "trí tuệ nhân tạo"), "OpenAI", "Claude", "Docker",
            "Linux", platformCopy("开源项目", "Các dự án nguồn mở"), "Cursor", "DeepSeek",
            "VPS", platformCopy("自建服务", "Dịch vụ tự xây dựng"), platformCopy("福利", "phúc lợi"), platformCopy("抽奖", "Xổ số")
        ).chunked(2)
    }

    val ecoPortalRows = remember {
        listOf(
            DiscoverBoardEntry(LinDoFeedCopy.PORTAL_CONNECT_TITLE.text, LinDoFeedCopy.PORTAL_CONNECT_SUB.text, LinDoIcons.ShieldCheck, Color(0xFF3B82F6), CONNECT_WEB_URL, requiresAuth = true),
            DiscoverBoardEntry(LinDoFeedCopy.PORTAL_BADGES_TITLE.text, LinDoFeedCopy.PORTAL_BADGES_SUB.text, LinDoIcons.AwardBadge, Color(0xFFEAB308), "https://linux.do/badges"),
            DiscoverBoardEntry(LinDoFeedCopy.PORTAL_CREDIT_TITLE.text, LinDoFeedCopy.PORTAL_CREDIT_SUB.text, LinDoIcons.Coins, Color(0xFFF59E0B), "https://credit.linux.do/", requiresAuth = true),
            DiscoverBoardEntry(LinDoFeedCopy.PORTAL_CDK_TITLE.text, LinDoFeedCopy.PORTAL_CDK_SUB.text, LinDoIcons.Gift, Color(0xFFEC4899), "https://cdk.linux.do/", requiresAuth = true),
            DiscoverBoardEntry(LinDoFeedCopy.PORTAL_HUB_TITLE.text, LinDoFeedCopy.PORTAL_HUB_SUB.text, LinDoIcons.Sparkles, Color(0xFF8B5CF6), "https://hub.linux.do/", requiresAuth = true),
            DiscoverBoardEntry(platformCopy("应用广场", "Kho ứng dụng"), platformCopy("微应用与本地收藏", "Ứng dụng mini và mục đã lưu"), LinDoIcons.AppsGrid, Color(0xFFD97706), "https://linux.do/apps"),
            DiscoverBoardEntry(LinDoFeedCopy.PORTAL_WIKI_TITLE.text, LinDoFeedCopy.PORTAL_WIKI_SUB.text, LinDoIcons.BookOpen, Color(0xFF10B981), "https://wiki.linux.do/"),
            DiscoverBoardEntry(LinDoFeedCopy.PORTAL_IDC_FLARE_TITLE.text, LinDoFeedCopy.PORTAL_IDC_FLARE_SUB.text, LinDoIcons.CloudServer, Color(0xFF06B6D4), "https://idcflare.com/"),
            DiscoverBoardEntry(LinDoFeedCopy.PORTAL_LOTTERY_TITLE.text, LinDoFeedCopy.PORTAL_LOTTERY_SUB.text, LinDoIcons.Trophy, Color(0xFFF97316), "https://lottery.linux.do/", requiresAuth = true)
        ).chunked(2)
    }

    var discoverHeaderHeightPx by remember { mutableIntStateOf(0) }
    val discoverDensity = LocalDensity.current
    val discoverStatusTopInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val discoverTopClearance = if (discoverHeaderHeightPx > 0) {
        with(discoverDensity) { discoverHeaderHeightPx.toDp() }
    } else {
        discoverStatusTopInset + LinDoTokens.PageHeaderHeight
    }
    @Composable
    fun renderDiscoverHeader(
        modifier: Modifier = Modifier,
        transparentBackground: Boolean = false
    ) {
        LinDoPageHeader(
            title = LinDoFeedCopy.TAB_DISCOVER.text,
            modifier = modifier,
            transparentBackground = transparentBackground
        ) {
            Row(
                Modifier.height(40.dp).clip(LinDoTokens.ShapeXS).pointerHoverIcon(PointerIcon.Hand)
                    .clickable(role = androidx.compose.ui.semantics.Role.Button) { onOpenWebUrl(CommunityPage.APPS.web) }
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(LinDoIcons.AppsGrid, null, Modifier.size(19.dp), palette.inkPrimary)
                Text(platformCopy("微应用", "Ứng dụng mini"), fontSize = LinDoTokens.Sub, fontWeight = FontWeight.Medium,
                    color = palette.inkPrimary, maxLines = 1)
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable(onClick = onOpenGlobalSearch),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = LinDoIcons.Search,
                    contentDescription = LinDoCommonCopy.SEARCH.text,
                    modifier = Modifier.size(LinDoTokens.IconL),
                    tint = palette.inkPrimary
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.cardSurface)
    ) {
        // Eagerly touch singleton snapshot holders in regular composition so LazyColumn scroll measure subcomposition never triggers lazy <clinit> inside an unapplied measure snapshot.
        remember {
            do_.linux.lindo.core.network.EchRoutingPolicy.mode
            CommunityCustomization.preferences
            AppUpdateManager.checking
        }
        Column(modifier = Modifier.fillMaxSize()) {

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(palette.cardSurface)
            ) {
                val wideSidePad = ((maxWidth - 960.dp) / 2f).coerceAtLeast(0.dp)
                val discoverSectionOrder = CommunityCustomization.preferences.discoverSectionOrder
                LazyColumn(
                    state = browse.list,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(palette.cardSurface),
                    contentPadding = PaddingValues(
                        start = wideSidePad,
                        end = wideSidePad,
                        top = discoverTopClearance,
                        bottom = 128.dp
                    )
                ) {
                    discoverSectionOrder.forEachIndexed { sectionIndex, section ->
                        val isLastSection = sectionIndex == discoverSectionOrder.lastIndex
                        when (section) {
                            DiscoverSection.HOT_TOPICS -> {
            // 0. 热门话题排行榜（今日 / 本周切换，Rank 1..10，支持手动刷新，点击直达话题）
            item(key = "discover_hot_leaderboard") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("discover_hot_topics_section")
                        .background(palette.cardSurface)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = LinDoTokens.PageHorizontalPadding, end = 10.dp, top = 12.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = LinDoIcons.Flame,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = Color(0xFFF97316)
                        )
                        Text(
                            text = platformCopy("热门话题", "Chủ đề nổi bật"),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.subtleSurface)
                                .padding(2.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            listOf("daily" to platformCopy("今日", "Hôm nay"), "weekly" to platformCopy("本周", "Tuần này")).forEach { (key, label) ->
                                val active = hotPeriod == key
                                Box(
                                    modifier = Modifier
                                        .testTag("discover_hot_period_$key")
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (active) palette.cardSurface else Color.Transparent)
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .clickable(enabled = !loadingPeriodHot) {
                                            if (hotPeriod != key) loadHotForPeriod(key)
                                        }
                                        .padding(horizontal = 9.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (active) palette.inkPrimary else palette.inkSecondary
                                    )
                                }
                            }
                        }
                        IconButton(
                            modifier = Modifier.size(30.dp).testTag("discover_hot_refresh_btn"),
                            enabled = !isLoadingHot && !loadingPeriodHot,
                            onClick = onRefreshHot
                        ) {
                            LinDoRefreshActionIcon(
                                isRefreshing = isLoadingHot || loadingPeriodHot,
                                contentDescription = LinDoCommonCopy.REFRESH.text,
                                size = 15.dp,
                                tint = palette.inkSecondary,
                                refreshingTint = palette.brandGold
                            )
                        }
                    }

                    if ((isLoadingHot || loadingPeriodHot) && displayedHotTopics.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            LinDoLoadingIndicator(label = LinDoCommonCopy.LOADING.text)
                        }
                    } else if (displayedHotTopics.isEmpty()) {
                        Text(
                            text = platformCopy("暂无热门话题，点击右上角刷新试试", "Chưa có chủ đề nổi bật. Thử làm mới ở góc trên bên phải."),
                            fontSize = 12.5.sp,
                            color = palette.inkTertiary,
                            modifier = Modifier.padding(horizontal = LinDoTokens.PageHorizontalPadding, vertical = 12.dp)
                        )
                    } else {
                        displayedHotTopics.forEachIndexed { idx, hot ->
                            val rank = idx + 1
                            val rankColor = when (rank) {
                                1 -> Color(0xFFEF4444)
                                2 -> Color(0xFFF97316)
                                3 -> Color(0xFFEAB308)
                                else -> palette.inkTertiary
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("discover_hot_topic_$rank")
                                    .pointerHoverIcon(PointerIcon.Hand)
                                    .clickable { onSelectTopic(hot) }
                                    .padding(horizontal = LinDoTokens.PageHorizontalPadding, vertical = 8.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .widthIn(min = 20.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "$rank",
                                        fontSize = if (rank <= 3) 13.5.sp else 12.5.sp,
                                        fontWeight = if (rank <= 3) FontWeight.Bold else FontWeight.Medium,
                                        color = rankColor
                                    )
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = hot.title,
                                        fontSize = 13.8.sp,
                                        lineHeight = 19.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = palette.inkPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        LinDoCategoryLabel(
                                            name = hot.categoryName,
                                            dotColor = LinuxDoSiteRules.parseHexColor(hot.categoryColorHex),
                                            dotSize = 10.dp
                                        )
                                        Text(
                                            text = platformCopy("${maxOf(0, hot.postsCount - 1).coerceAtLeast(hot.replyCount)} 回复 · ${formatCompactNumber(hot.views)} 浏览", "${maxOf(0, hot.postsCount - 1).coerceAtLeast(hot.replyCount)} trả lời · ${formatCompactNumber(hot.views)} lượt xem"),
                                            fontSize = 11.2.sp,
                                            color = palette.inkTertiary,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            if (idx < displayedHotTopics.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = LinDoTokens.PageHorizontalPadding),
                                    thickness = 0.5.dp,
                                    color = palette.hairline
                                )
                            }
                        }
                    }

                    if (!isLastSection) {
                        Spacer(modifier = Modifier.height(6.dp))
                        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
                    }
                }
            }
                            }
                            DiscoverSection.CATEGORIES -> {
            // 1. 社区版块（与发布/回复版块选择器完全一致的双列细分割线网格 + 支持二级 Lv1~Lv3 直达）
            item(key = "discover_categories") {
                var expandedParentId by browse.expandedParentId
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("discover_categories_section")
                        .background(palette.cardSurface)
                ) {
                    LinDoSectionHeader(title = LinDoFeedCopy.SECTION_COMMUNITY_CATEGORIES.text)

                    categoryRows.forEachIndexed { rowIdx, rowCats ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            rowCats.forEachIndexed { colIdx, category ->
                                val subCats = remember(category.id, catalogVer) {
                                    LinuxDoRepository.getSubCategoriesForParent(category.id)
                                }
                                CategoryBentoCard(
                                    category = category,
                                    subCategories = subCats,
                                    isLevelsExpanded = expandedParentId == category.id,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onSelectCategory(category.id) },
                                    onToggleLevels = {
                                        expandedParentId = if (expandedParentId == category.id) null else category.id
                                    }
                                )
                                if (colIdx < 1) {
                                    Box(
                                        modifier = Modifier
                                            .width(0.5.dp)
                                            .height(22.dp)
                                            .background(palette.hairline)
                                    )
                                }
                            }
                            if (rowCats.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }

                        val expandedCategoryInRow = rowCats.firstOrNull { it.id == expandedParentId }
                        AnimatedVisibility(visible = expandedCategoryInRow != null) {
                            val targetParent = expandedCategoryInRow ?: rowCats.first()
                            val subCats = LinuxDoRepository.getSubCategoriesForParent(targetParent.id)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = LinDoTokens.PageHorizontalPadding, vertical = 8.dp)
                                    .horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Text(
                                    text = LinDoComposerCopy.PARENT_CATEGORY_COLON.format(targetParent.name),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.inkSecondary
                                )
                                Text(
                                    text = LinDoCommonCopy.ALL.text,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.activeChipText,
                                    modifier = Modifier
                                        .clickable {
                                            expandedParentId = null
                                            onSelectCategory(targetParent.id)
                                        }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                                subCats.forEach { subCat ->
                                    val subLabel = subCat.subLabel ?: subCat.name.substringAfter(",", subCat.name).trim()
                                    Row(
                                        modifier = Modifier
                                            .clickable {
                                                expandedParentId = null
                                                onSelectCategory(subCat.id)
                                            }
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        if (subCat.readRestricted) {
                                            Icon(
                                                imageVector = LinDoIcons.FaLock,
                                                contentDescription = null,
                                                modifier = Modifier.size(10.dp),
                                                tint = palette.inkSecondary
                                            )
                                        }
                                        Text(
                                            text = subLabel,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = palette.inkPrimary
                                        )
                                    }
                                }
                            }
                        }

                        if (rowIdx < categoryRows.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = LinDoTokens.PageHorizontalPadding),
                                thickness = 0.5.dp,
                                color = palette.hairline
                            )
                        }
                    }

                    if (!isLastSection) {
                        Spacer(modifier = Modifier.height(8.dp))
                        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
                    }
                }
            }
                            }
                            DiscoverSection.TAGS -> {
            // 2. 热门标签（与发布/回复标签选择器完全一致的双列细分割线网格）
            item(key = "discover_tags") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("discover_tags_section")
                        .background(palette.cardSurface)
                ) {
                    LinDoSectionHeader(title = LinDoFeedCopy.SECTION_POPULAR_TAGS.text)

                    popularTagRows.forEachIndexed { rowIdx, rowTags ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            rowTags.forEachIndexed { colIdx, tag ->
                                LinDoTagChip(
                                    name = tag,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onSelectTag(tag) }
                                )
                                if (colIdx < 1) {
                                    Box(
                                        modifier = Modifier
                                            .width(0.5.dp)
                                            .height(22.dp)
                                            .background(palette.hairline)
                                    )
                                }
                            }
                            if (rowTags.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                        if (rowIdx < popularTagRows.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = LinDoTokens.PageHorizontalPadding),
                                thickness = 0.5.dp,
                                color = palette.hairline
                            )
                        }
                    }

                    if (!isLastSection) {
                        Spacer(modifier = Modifier.height(8.dp))
                        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
                    }
                }
            }
                            }
                            DiscoverSection.ECOSYSTEM -> {
            // 3. 官方生态（双列细分割线网格）
            item(key = "discover_ecosystem") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("discover_ecosystem_section")
                        .background(palette.cardSurface)
                ) {
                    LinDoSectionHeader(title = LinDoFeedCopy.SECTION_OFFICIAL_ECOSYSTEM.text)

                    ecoPortalRows.forEachIndexed { rowIdx, pair ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            pair.forEachIndexed { colIdx, entry ->
                                DiscoverPortalCard(
                                    title = entry.title,
                                    subtitle = entry.subtitle,
                                    icon = entry.icon,
                                    iconTint = entry.tint,
                                    showLock = entry.requiresAuth && !isAuthorized,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onOpenWebUrl(entry.url) }
                                )
                                if (colIdx < 1) {
                                    Box(
                                        modifier = Modifier
                                            .width(0.5.dp)
                                            .height(22.dp)
                                            .background(palette.hairline)
                                    )
                                }
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                        if (rowIdx < ecoPortalRows.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = LinDoTokens.PageHorizontalPadding),
                                thickness = 0.5.dp,
                                color = palette.hairline
                            )
                        }
                    }
                    if (!isLastSection) {
                        Spacer(modifier = Modifier.height(8.dp))
                        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
                    }
                }
            }
                            }
                        }
                    }
                }
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .onSizeChanged { discoverHeaderHeightPx = it.height }
                .frostedTopBarGlass(palette)
                .windowInsetsPadding(WindowInsets.statusBars)
        ) {
            renderDiscoverHeader(transparentBackground = true)
        }
    }
}

internal data class DiscoverBoardEntry(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val tint: Color,
    val url: String = "",
    val requiresAuth: Boolean = false
)

@Composable
internal fun DiscoverPortalCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconTint: Color,
    showLock: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val palette = LocalPalette.current
    Row(
        modifier = modifier
            .heightIn(min = 46.dp)
            .clip(RoundedCornerShape(10.dp))
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                modifier = Modifier.size(16.dp),
                tint = iconTint
            )
            if (showLock) {
                Icon(
                    imageVector = LinDoIcons.FaLock,
                    contentDescription = LinDoFeedCopy.LOGIN_REQUIRED_BADGE.text,
                    modifier = Modifier.size(11.dp),
                    tint = palette.inkSecondary
                )
            }
        }
        Text(
            text = title,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            color = palette.inkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

internal fun resolveDistinctCategoryIcon(category: LinuxDoCategoryMeta): ImageVector {
    return resolveOfficialCategoryVisual(
        categoryName = category.name,
        iconNameOverride = category.icon,
        restrictedOverride = category.readRestricted
    ).first
}

@Composable
internal fun CategoryBentoCard(
    category: LinuxDoCategoryMeta,
    subCategories: List<LinuxDoCategoryMeta> = emptyList(),
    isLevelsExpanded: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onToggleLevels: (() -> Unit)? = null
) {
    val palette = LocalPalette.current
    val (categoryIcon, officialColor, isRestricted) = remember(category.id, category.name, category.icon, category.readRestricted) {
        resolveOfficialCategoryVisual(
            categoryName = category.name,
            fallbackColor = LinuxDoSiteRules.parseHexColor(category.colorHex),
            iconNameOverride = category.icon,
            restrictedOverride = category.readRestricted
        )
    }
    val subHintText = remember(subCategories) {
        if (subCategories.isEmpty()) null
        else {
            val lvs = subCategories.mapNotNull { it.trustLevel }.sorted()
            val hasCloud = subCategories.any { it.subLabel?.contains(platformCopy("网盘", "Kho đám mây")) == true }
            when {
                hasCloud && lvs.isNotEmpty() -> LinDoFeedCopy.SUBCATEGORY_NETDISK_LV_RANGE.format(lvs.first(), lvs.last())
                lvs.size >= 2 -> LinDoFeedCopy.SUBCATEGORY_LV_RANGE.format(lvs.first(), lvs.last())
                lvs.size == 1 -> LinDoFeedCopy.SUBCATEGORY_LV_SINGLE.format(lvs.first())
                else -> LinDoFeedCopy.SUBCATEGORY_COUNT_BADGE.format(subCategories.size)
            }
        }
    }

    Row(
        modifier = modifier
            .heightIn(min = 46.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = categoryIcon,
                contentDescription = category.name,
                modifier = Modifier.size(14.dp),
                tint = officialColor
            )
            if (isRestricted) {
                Icon(
                    imageVector = LinDoIcons.FaLock,
                    contentDescription = LinDoFeedCopy.RESTRICTED_CATEGORY_DESC.text,
                    modifier = Modifier.size(11.dp),
                    tint = palette.inkSecondary
                )
            }
        }

        Text(
            text = category.name,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            color = palette.inkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        if (subHintText != null && onToggleLevels != null) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(onClick = onToggleLevels)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = subHintText,
                    fontSize = 11.sp,
                    fontWeight = if (isLevelsExpanded) FontWeight.Bold else FontWeight.Normal,
                    color = if (isLevelsExpanded) palette.activeChipText else palette.inkTertiary,
                    maxLines = 1,
                    softWrap = false
                )
                Icon(
                    imageVector = if (isLevelsExpanded) LinDoIcons.ChevronUp else LinDoIcons.ChevronDown,
                    contentDescription = LinDoFeedCopy.EXPAND_SUBCATEGORIES_DESC.text,
                    modifier = Modifier.size(10.dp),
                    tint = if (isLevelsExpanded) palette.activeChipText else palette.inkTertiary
                )
            }
        }
    }
}

