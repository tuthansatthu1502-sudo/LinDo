package do_.linux.lindo.ui
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.components.*
import do_.linux.lindo.ui.navigation.*
import do_.linux.lindo.ui.theme.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.copy.LinDoFeedCopy
import do_.linux.lindo.ui.components.LinDoIcons

@Composable
internal fun FeedToolbar(
    authorized: Boolean, wide: Boolean, currentSort: FeedSortFilter,
    categoryOpen: Boolean, categorySelected: Boolean, tagOpen: Boolean, tagSelected: Boolean,
    loading: Boolean, failed: Boolean, compact: Boolean,
    onSort: (FeedSortFilter) -> Unit, onCategory: () -> Unit, onTag: () -> Unit,
    onRefresh: () -> Unit, onLayout: () -> Unit,
    selectedSubFilter: LatestFeedSubFilter = LatestFeedSubFilter.ACTIVITY,
    subFilterDropdownEnabled: Boolean = true,
    onSelectSubFilter: (LatestFeedSubFilter) -> Unit = {},
    onOpenSubFilterMenu: () -> Unit = {}
) {
    val palette = LocalPalette.current
    var subMenuOpenForSort by remember { mutableStateOf<FeedSortFilter?>(null) }
    LaunchedEffect(currentSort, subFilterDropdownEnabled) {
        if (subMenuOpenForSort != currentSort || !subFilterDropdownEnabled) {
            subMenuOpenForSort = null
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val tight = maxWidth < 345.dp
        val target = if (tight) 33.dp else if (wide) 40.dp else 36.dp
        val height = with(LocalDensity.current) { maxOf(38.dp, 22.sp.toDp() + 8.dp) }
        val actions = Modifier.size(target, height).clip(LinDoTokens.ShapeXS).pointerHoverIcon(PointerIcon.Hand)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val sorts = if (authorized) {
                FeedSortFilter.entries
            } else {
                listOf(FeedSortFilter.LATEST, FeedSortFilter.HOT, FeedSortFilter.TOP)
            }
            Row(
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(if (tight) 8.dp else if (wide) 16.dp else 11.dp)
            ) {
                sorts.forEach { sort ->
                    val active = sort == currentSort
                    val hasSubMenu = subFilterDropdownEnabled && feedSortHasSubFilterMenu(sort)
                    val menuExpanded = active && hasSubMenu && subMenuOpenForSort == sort
                    val badgeSuffix = if (active && hasSubMenu) {
                        latestSubFilterBadgeSuffix(sort, selectedSubFilter)
                    } else {
                        null
                    }
                    Box(
                        Modifier.height(height)
                            .testTag("feed_sort_tab_${sort.name.lowercase()}")
                            .pointerHoverIcon(PointerIcon.Hand)
                            .semantics { selected = active }
                            .clickable(role = Role.Tab) {
                                if (active && hasSubMenu) {
                                    val nextOpen = !menuExpanded
                                    if (nextOpen) onOpenSubFilterMenu()
                                    subMenuOpenForSort = if (nextOpen) sort else null
                                } else {
                                    subMenuOpenForSort = null
                                    onSort(sort)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                sort.label, fontSize = LinDoTokens.CompactHeadline, lineHeight = 21.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (active) palette.inkPrimary else palette.inkSecondary,
                                maxLines = 1, softWrap = false
                            )
                            if (badgeSuffix != null) {
                                Text(
                                    badgeSuffix, fontSize = 11.sp, lineHeight = 16.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.activeChipText,
                                    maxLines = 1, softWrap = false
                                )
                            }
                            if (active && hasSubMenu) {
                                Icon(
                                    imageVector = if (menuExpanded) LinDoIcons.ChevronUp else LinDoIcons.ChevronDown,
                                    contentDescription = if (menuExpanded) platformCopy("收起排序筛选", "Thu gọn sắp xếp và lọc") else platformCopy("展开排序筛选", "Mở sắp xếp và lọc"),
                                    modifier = Modifier.size(12.dp),
                                    tint = if (menuExpanded || badgeSuffix != null) palette.activeChipText else palette.inkSecondary
                                )
                            }
                        }
                        if (active) Box(
                            Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp)
                                .size(14.dp, 2.5.dp).background(palette.tabIndicatorColor, CircleShape)
                        )
                        if (active && hasSubMenu) {
                            val options = if (sort == FeedSortFilter.LATEST) {
                                LatestFeedSubFilter.entries
                            } else {
                                listOf(LatestFeedSubFilter.ACTIVITY, LatestFeedSubFilter.UNANSWERED)
                            }
                            val menuShape = if (palette.isLightweight) LinDoTokens.ShapeXS else LinDoTokens.ShapeS
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { subMenuOpenForSort = null },
                                modifier = Modifier
                                    .testTag("latest_subfilter_dropdown_menu")
                                    .border(0.5.dp, palette.hairline, menuShape),
                                shape = menuShape,
                                containerColor = palette.elevatedCardSurface,
                                tonalElevation = 0.dp
                            ) {
                                options.forEach { opt ->
                                    val optActive = if (sort == FeedSortFilter.NEW && opt == LatestFeedSubFilter.ACTIVITY) {
                                        selectedSubFilter != LatestFeedSubFilter.UNANSWERED
                                    } else {
                                        selectedSubFilter == opt
                                    }
                                    val optLabel = if (sort == FeedSortFilter.NEW && opt == LatestFeedSubFilter.ACTIVITY) {
                                        platformCopy("全部新帖", "Tất cả bài mới")
                                    } else {
                                        opt.label
                                    }
                                    DropdownMenuItem(
                                        modifier = Modifier.testTag("latest_subfilter_${opt.key}"),
                                        text = {
                                            Text(
                                                text = optLabel,
                                                fontSize = LinDoTokens.Sub,
                                                fontWeight = if (optActive) FontWeight.SemiBold else FontWeight.Normal,
                                                color = if (optActive) palette.activeChipText else palette.inkPrimary,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        },
                                        trailingIcon = if (optActive) {
                                            {
                                                Icon(
                                                    imageVector = LinDoIcons.Check,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(14.dp),
                                                    tint = palette.activeChipText
                                                )
                                            }
                                        } else null,
                                        onClick = {
                                            subMenuOpenForSort = null
                                            if (optActive) {
                                                onSort(sort)
                                            } else {
                                                onSelectSubFilter(opt)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.width(4.dp))
            FeedControl(
                actions.testTag("home_feed_category_filter_btn"), LinDoIcons.AppsGrid,
                if (categoryOpen) LinDoFeedCopy.COLLAPSE_CATEGORY_FILTER_DESC else LinDoFeedCopy.EXPAND_CATEGORY_FILTER_DESC,
                22, categoryOpen || categorySelected, onCategory
            )
            FeedControl(
                actions.testTag("home_feed_tag_filter_btn"), LinDoIcons.FaTag,
                if (tagOpen) LinDoFeedCopy.COLLAPSE_TAG_FILTER_DESC else LinDoFeedCopy.BROWSE_BY_TAG_DESC,
                17, tagOpen || tagSelected, onTag
            )
            Box(
                actions.testTag("home_feed_refresh_btn").clickable(enabled = !loading, role = Role.Button, onClick = onRefresh),
                contentAlignment = Alignment.Center
            ) {
                LinDoRefreshActionIcon(
                    isRefreshing = loading, contentDescription = LinDoFeedCopy.REFRESH_LIST_DESC.text,
                    size = 20.dp, tint = palette.inkSecondary, refreshingTint = palette.brandGold, failed = failed
                )
            }
            FeedControl(
                actions.testTag("home_feed_layout_btn"), if (compact) LinDoIcons.LayoutCompact else LinDoIcons.LayoutCards,
                LinDoFeedCopy.TOGGLE_FEED_LAYOUT_DESC, 19, false, onLayout
            )
        }
    }
}

internal enum class LatestFeedSubFilter(val key: String, val label: String) {
    ACTIVITY("activity", platformCopy("按回复", "Theo trả lời")),
    CREATED("created", platformCopy("按发帖时间", "Theo thời gian đăng")),
    UNANSWERED("unanswered", platformCopy("零回复新帖", "Bài mới chưa trả lời"))
}

internal fun resolveFeedRequestOrderParam(sort: FeedSortFilter, subFilter: LatestFeedSubFilter): String? =
    if (sort == FeedSortFilter.LATEST && subFilter != LatestFeedSubFilter.ACTIVITY) "created" else null

internal fun feedSortFilterFromPrefKey(prefKey: String?, isAuthorized: Boolean): FeedSortFilter =
    when (resolveInitialFeedSortKey(prefKey, isAuthorized)) {
        "hot" -> FeedSortFilter.HOT
        "new" -> FeedSortFilter.NEW
        "unread" -> FeedSortFilter.UNREAD
        "follow" -> FeedSortFilter.FOLLOW
        else -> FeedSortFilter.LATEST
    }

internal fun requiresNetworkReloadOnSubFilterChange(
    sort: FeedSortFilter,
    prevOrder: String?,
    nextSubFilter: LatestFeedSubFilter,
    hasLoadedTopics: Boolean
): Boolean = when (sort) {
    FeedSortFilter.NEW -> false
    FeedSortFilter.LATEST -> {
        val nextOrder = resolveFeedRequestOrderParam(sort, nextSubFilter)
        !hasLoadedTopics || prevOrder != nextOrder
    }
    else -> false
}

internal fun filterZeroReplyTopics(
    topics: List<do_.linux.lindo.core.model.TopicSummary>,
    unansweredOnly: Boolean
): List<do_.linux.lindo.core.model.TopicSummary> =
    if (!unansweredOnly) topics else topics.filter { !it.pinned && it.postsCount <= 1 }

internal fun feedSortHasSubFilterMenu(sort: FeedSortFilter): Boolean =
    sort == FeedSortFilter.LATEST || sort == FeedSortFilter.NEW

internal fun latestSubFilterBadgeSuffix(
    sort: FeedSortFilter,
    subFilter: LatestFeedSubFilter
): String? = when (sort) {
    FeedSortFilter.LATEST -> when (subFilter) {
        LatestFeedSubFilter.ACTIVITY -> null
        LatestFeedSubFilter.CREATED -> platformCopy("·发帖", "·bài mới")
        LatestFeedSubFilter.UNANSWERED -> platformCopy("·零回复", "·chưa trả lời")
    }
    FeedSortFilter.NEW -> when (subFilter) {
        LatestFeedSubFilter.UNANSWERED -> platformCopy("·零回复", "·chưa trả lời")
        else -> null
    }
    else -> null
}

@Composable
private fun FeedControl(
    modifier: Modifier, image: ImageVector, label: LinDoFeedCopy, size: Int,
    active: Boolean, onClick: () -> Unit
) {
    val palette = LocalPalette.current
    Box(
        modifier.semantics { if (active) selected = true }.clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(image, label.text, Modifier.size(size.dp), tint = if (active) palette.activeChipText else palette.inkSecondary)
    }
}
