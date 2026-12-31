// @contract
// Owned state:    UI-scoped Compose remember/state (HomeCategoryFilterPanel, HomeTagFilterPanel, CommunityHomeFeedPane, CommunityTopicItem)
// Inputs/Events:  same package do_.linux.lindo.ui
// Forbidden:      adding business/network policy logic inside UI composables; keep <60KB bytecode per @Composable
// Log tag:        [ui.home_feed]
// Targeted test:  scripts/fast-verify.sh --compose-only

package do_.linux.lindo.ui.home
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.*
import do_.linux.lindo.ui.components.*
import do_.linux.lindo.ui.navigation.*
import do_.linux.lindo.ui.reader.*
import do_.linux.lindo.ui.theme.*
import do_.linux.lindo.core.update.AppUpdateManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import do_.linux.lindo.core.copy.*
import do_.linux.lindo.core.model.TopicSummary
import do_.linux.lindo.core.session.AuthenticatedUserProfile
import do_.linux.lindo.core.discourse.BrowseTagOption
import do_.linux.lindo.core.discourse.LinuxDoCategoryMeta
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.compose.*
import do_.linux.lindo.core.site.LinuxDoSiteRules
import do_.linux.lindo.core.site.PinnedTopicsStore
import do_.linux.lindo.ui.components.LinDoIcons
import do_.linux.lindo.ui.components.LocalRequestGuestLogin
import lindo.composeapp.generated.resources.*
import do_.linux.lindo.ui.components.SmartAvatar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeCategoryFilterPanel(
    categories: List<LinuxDoCategoryMeta>,
    selectedCategoryId: Int?,
    activeParentCategoryId: Int?,
    onSelectCategory: (Int?) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalPalette.current
    val panelShape = if (palette.isLightweight) RectangleShape else RoundedCornerShape(12.dp)
    val chipShape = if (palette.isLightweight) RectangleShape else CircleShape
    val allSelected = selectedCategoryId == null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .testTag("home_category_filter_panel")
            .clip(panelShape)
            .background(palette.subtleSurface)
            .border(0.5.dp, palette.hairline, panelShape)
            .padding(10.dp)
    ) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 272.dp)
                .verticalScroll(rememberScrollState())
                .testTag("home_category_filter_flow"),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier
                    .heightIn(min = 30.dp)
                    .testTag("home_category_option_all")
                    .clip(chipShape)
                    .background(if (allSelected) palette.tonalPill else palette.cardSurface)
                    .border(
                        0.5.dp,
                        if (allSelected) palette.brandGold.copy(alpha = 0.35f) else palette.hairline,
                        chipShape
                    )
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable(role = Role.Button) {
                        onSelectCategory(null)
                        onDismiss()
                    }
                    .padding(horizontal = 11.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = LinDoCommonCopy.ALL.text,
                    fontSize = 12.5.sp,
                    fontWeight = if (allSelected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (allSelected) palette.activeChipText else palette.inkSecondary,
                    maxLines = 1,
                    softWrap = false
                )
            }

            categories.forEach { category ->
                val (catIcon, catColor, isRestricted) = remember(
                    category.id,
                    category.name,
                    category.icon,
                    category.readRestricted
                ) {
                    resolveOfficialCategoryVisual(
                        categoryName = category.name,
                        fallbackColor = LinuxDoSiteRules.parseHexColor(category.colorHex),
                        iconNameOverride = category.icon,
                        restrictedOverride = category.readRestricted
                    )
                }
                val selected = activeParentCategoryId == category.id
                Row(
                    modifier = Modifier
                        .heightIn(min = 30.dp)
                        .testTag("home_category_option_${category.id}")
                        .clip(chipShape)
                        .background(if (selected) palette.tonalPill else palette.cardSurface)
                        .border(
                            0.5.dp,
                            if (selected) palette.brandGold.copy(alpha = 0.35f) else palette.hairline,
                            chipShape
                        )
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(role = Role.Button) {
                            onSelectCategory(if (selectedCategoryId == category.id) null else category.id)
                            onDismiss()
                        }
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = catIcon,
                        contentDescription = null,
                        modifier = Modifier.size(12.5.dp),
                        tint = catColor
                    )
                    if (isRestricted) {
                        Icon(
                            imageVector = LinDoIcons.FaLock,
                            contentDescription = LinDoFeedCopy.RESTRICTED_CATEGORY_DESC.text,
                            modifier = Modifier.size(10.dp),
                            tint = if (selected) palette.activeChipText else palette.inkTertiary
                        )
                    }
                    Text(
                        text = category.name,
                        fontSize = 12.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) palette.activeChipText else palette.inkSecondary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeTagFilterPanel(
    selectedTag: String?,
    tagDraft: TextFieldValue,
    onTagDraftChange: (TextFieldValue) -> Unit,
    topics: List<TopicSummary>,
    onSearchTags: suspend (String) -> List<BrowseTagOption>,
    onSubmitTag: (String) -> Unit,
    onClearSelectedTag: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalPalette.current
    val focusRequester = remember { FocusRequester() }
    val cleanDraft = remember(tagDraft.text) { normalizeTagInput(tagDraft.text) }
    val cleanSelected = remember(selectedTag) { selectedTag?.let(::normalizeTagInput) }
    var hasEditedSinceOpen by remember { mutableStateOf(false) }
    var committedQuery by remember { mutableStateOf(cleanDraft) }
    LaunchedEffect(tagDraft) {
        committedQuery = normalizeTagInput(ImeInputGuard.resolveCommittedQuery(committedQuery, tagDraft))
    }
    val effectiveSearchQuery = if (!hasEditedSinceOpen && cleanSelected != null && committedQuery.equals(cleanSelected, ignoreCase = true)) {
        ""
    } else {
        committedQuery
    }
    var remoteTags by remember { mutableStateOf<List<BrowseTagOption>>(emptyList()) }
    LaunchedEffect(effectiveSearchQuery) {
        if (effectiveSearchQuery.isEmpty()) {
            remoteTags = emptyList()
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(300L)
        remoteTags = try {
            onSearchTags(effectiveSearchQuery)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyList()
        }
    }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    fun submitDraft() {
        val next = normalizeTagInput(tagDraft.text)
        if (next.isEmpty()) return
        if (next != cleanSelected) {
            onSubmitTag(next)
        }
        onDismiss()
    }

    val suggestions = remember(topics, remoteTags, effectiveSearchQuery) {
        buildBrowseTagSuggestions(topics = topics, remoteTags = remoteTags, query = effectiveSearchQuery)
    }
    val panelShape = if (palette.isLightweight) RectangleShape else RoundedCornerShape(12.dp)
    val boxShape = if (palette.isLightweight) RectangleShape else RoundedCornerShape(8.dp)
    val chipShape = if (palette.isLightweight) RectangleShape else CircleShape

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .testTag("home_tag_filter_panel")
            .clip(panelShape)
            .background(palette.subtleSurface)
            .border(0.5.dp, palette.hairline, panelShape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(boxShape)
                    .background(palette.cardSurface)
                    .border(0.5.dp, palette.hairline, boxShape)
                    .padding(horizontal = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = LinDoIcons.FaTag,
                    contentDescription = null,
                    modifier = Modifier.size(12.dp),
                    tint = palette.inkTertiary
                )
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (tagDraft.text.isEmpty()) {
                        Text(
                            text = LinDoFeedCopy.TAG_FILTER_INPUT_PLACEHOLDER.text,
                            fontSize = 13.sp,
                            color = palette.inkTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = tagDraft,
                        onValueChange = {
                            if (it.text != tagDraft.text) hasEditedSinceOpen = true
                            onTagDraftChange(ImeInputGuard.normalizeSingleLine(it))
                        },
                        singleLine = true,
                        textStyle = TextStyle(
                            fontSize = 13.sp,
                            color = palette.inkPrimary,
                            fontWeight = FontWeight.Medium
                        ),
                        cursorBrush = SolidColor(palette.brandGold),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                if (ImeInputGuard.canSubmitAction(tagDraft)) submitDraft()
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .testTag("home_tag_filter_input")
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (event.key) {
                                    Key.Enter, Key.NumPadEnter -> {
                                        if (ImeInputGuard.canSubmitAction(tagDraft)) {
                                            submitDraft()
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                    Key.Escape -> {
                                        if (ImeInputGuard.canSubmitAction(tagDraft)) {
                                            onDismiss()
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                    else -> false
                                }
                            }
                    )
                }
                if (tagDraft.text.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .testTag("home_tag_filter_clear_input_btn")
                            .clip(if (palette.isLightweight) RectangleShape else CircleShape)
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable(
                                role = Role.Button,
                                onClickLabel = LinDoFeedCopy.CLEAR_TAG_INPUT_DESC.text
                            ) {
                                hasEditedSinceOpen = true
                                onTagDraftChange(TextFieldValue(""))
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = LinDoIcons.Close,
                            contentDescription = LinDoFeedCopy.CLEAR_TAG_INPUT_DESC.text,
                            modifier = Modifier.size(12.dp),
                            tint = palette.inkTertiary
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .height(34.dp)
                    .testTag("home_tag_filter_submit_btn")
                    .clip(boxShape)
                    .background(
                        if (cleanDraft.isNotEmpty()) palette.brandGold else palette.cardSurface
                    )
                    .then(
                        if (cleanDraft.isNotEmpty()) {
                            Modifier
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable(role = Role.Button) { submitDraft() }
                        } else {
                            Modifier.border(0.5.dp, palette.hairline, boxShape)
                        }
                    )
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = LinDoFeedCopy.TAG_FILTER_SUBMIT.text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (cleanDraft.isNotEmpty()) palette.onAccent else palette.inkTertiary,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (effectiveSearchQuery.isNotEmpty()) {
                    LinDoFeedCopy.TAG_FILTER_MATCHED_HEADING.text
                } else {
                    LinDoFeedCopy.TAG_FILTER_POPULAR_HEADING.text
                },
                fontSize = 11.5.sp,
                color = palette.inkTertiary,
                maxLines = 1,
                softWrap = false
            )
            if (cleanSelected != null) {
                Row(
                    modifier = Modifier
                        .testTag("home_tag_panel_clear_filter_btn")
                        .clip(if (palette.isLightweight) RectangleShape else RoundedCornerShape(6.dp))
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = LinDoFeedCopy.CLEAR_TAG_FILTER_LABEL.text
                        ) {
                            onClearSelectedTag()
                        }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = LinDoIcons.Close,
                        contentDescription = null,
                        modifier = Modifier.size(10.5.dp),
                        tint = palette.inkSecondary
                    )
                    Text(
                        text = LinDoFeedCopy.CLEAR_TAG_FILTER_LABEL.text,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.inkSecondary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        if (suggestions.isNotEmpty()) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 188.dp)
                    .verticalScroll(rememberScrollState())
                    .testTag("home_tag_filter_flow"),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                suggestions.forEach { option ->
                    val isSelected = cleanSelected != null && option.name.equals(cleanSelected, ignoreCase = true)
                    val visual = remember(option.name) { resolveOfficialTagVisual(option.name) }
                    Row(
                        modifier = Modifier
                            .heightIn(min = 30.dp)
                            .testTag("home_tag_suggestion_${option.name}")
                            .clip(chipShape)
                            .background(
                                if (isSelected) palette.tonalPill else palette.cardSurface
                            )
                            .border(
                                0.5.dp,
                                if (isSelected) palette.brandGold.copy(alpha = 0.5f) else palette.hairline,
                                chipShape
                            )
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable(role = Role.Button) {
                                if (!isSelected) {
                                    onSubmitTag(option.name)
                                }
                                onDismiss()
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (visual != null) {
                            Icon(
                                imageVector = visual.first,
                                contentDescription = null,
                                modifier = Modifier.size(11.5.dp),
                                tint = visual.second
                            )
                        } else {
                            Icon(
                                imageVector = LinDoIcons.FaTag,
                                contentDescription = null,
                                modifier = Modifier.size(10.dp),
                                tint = if (isSelected) palette.activeChipText else palette.inkTertiary
                            )
                        }
                        Text(
                            text = option.name,
                            fontSize = 12.5.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isSelected) palette.activeChipText else palette.inkSecondary,
                            maxLines = 1,
                            softWrap = false
                        )
                        if (option.count > 0) {
                            Text(
                                text = option.count.toString(),
                                fontSize = 11.sp,
                                color = palette.inkTertiary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        } else if (effectiveSearchQuery.isNotEmpty()) {
            Text(
                text = LinDoFeedCopy.TAG_FILTER_EMPTY_HINT.format(effectiveSearchQuery),
                fontSize = 12.sp,
                color = palette.inkTertiary,
                modifier = Modifier.padding(vertical = 4.dp)
            )
        }
    }
}

/**
 * 理想型社区（Warm Minimalist Editorial）首页：
 * 1. 顶部 `LINUX DO · 新的理想型社区` 品牌栏（DO 随主题色联动：默认官方琥珀金，可选理想绯红/极客海蓝/竹林青绿）
 * 2. 柔和浅灰圆角搜索框（`#F4F5F7`）
 * 3. 2.5dp 短横线指示器频道切换栏 + 右侧一键 `卡片 / 紧凑` 双模式密度切换按钮
 * 4. 莫兰迪低饱和胶囊分类条 + 精巧卡片 / 紧凑列表双模式话题流
 */
@Composable
internal fun HomeTopPinnedTopicsButton(onClick: () -> Unit) {
    val palette = LocalPalette.current
    val hasPinned = PinnedTopicsStore.entries.isNotEmpty()
    Box(
        modifier = Modifier.size(36.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("home_top_pinned_topics_btn")
                .clip(if (palette.isLightweight) RectangleShape else CircleShape)
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = LinDoIcons.Pin,
                contentDescription = platformCopy("固定帖子", "Chủ đề đã ghim"),
                modifier = Modifier.size(17.5.dp),
                tint = if (hasPinned) {
                    androidx.compose.ui.graphics.lerp(palette.inkSecondary, palette.brandGold, 0.34f)
                } else {
                    palette.inkSecondary
                }
            )
        }
        if (hasPinned) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 6.dp, end = 5.5.dp)
                    .size(5.dp)
                    .testTag("home_top_pinned_topics_dot")
                    .clip(CircleShape)
                    .background(androidx.compose.ui.graphics.lerp(palette.inkTertiary, palette.brandGold, 0.42f))
            )
        }
    }
}

@Composable
internal fun CommunityHomeFeedPane(
    topics: List<TopicSummary>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    selectedTopicId: Int?,
    selectedCategoryId: Int?,
    selectedTag: String? = null,
    currentSort: FeedSortFilter,
    latestSubFilter: LatestFeedSubFilter = LatestFeedSubFilter.ACTIVITY,
    onSelectLatestSubFilter: (LatestFeedSubFilter) -> Unit = {},
    currentTopPeriod: TopPeriodFilter = TopPeriodFilter.DAILY,
    searchQuery: String,
    isLoading: Boolean,
    isLoadingMore: Boolean = false,
    hasMoreTopics: Boolean = true,
    loadMoreError: Boolean = false,
    loadMoreErrorMessage: String = LinDoCommonCopy.NETWORK_ERROR.text,
    loadMoreErrorIsChallenge429: Boolean = false,
    navigationDockHeight: Dp = 0.dp,
    useWideFeedSurface: Boolean = false,
    errorMessage: String?,
    errorIsChallenge429: Boolean = false,
    refreshUpToDateNotice: Boolean = false,
    pendingNewCount: Int = 0,
    pendingNewTopicsOnly: Boolean = false,
    customTopRangeConfig: CustomTopRangeConfig? = null,
    onApplyCustomTopRange: (CustomTopRangeConfig) -> Unit = {},
    enableAnimations: Boolean,
    fontScale: Float = 0.92f,
    isCompactFeed: Boolean = false,
    defaultSearchExpanded: Boolean = true,
    isReaderPaneCollapsed: Boolean = false,
    onToggleReaderPaneCollapse: (() -> Unit)? = null,
    isAuthorized: Boolean,
    currentUser: AuthenticatedUserProfile?,
    unreadNotificationCount: Int = 0,
    onRequestLogin: () -> Unit,
    onSearchChange: (String) -> Unit,
    onOpenGlobalSearch: () -> Unit,
    onOpenCreateTopic: () -> Unit,
    onOpenNotifications: () -> Unit,
    onToggleCompactMode: () -> Unit = {},
    onSelectCategory: (Int?) -> Unit,
    onSelectTag: (String?) -> Unit = {},
    onSearchTags: suspend (String) -> List<BrowseTagOption> = { emptyList() },
    onSelectSort: (FeedSortFilter) -> Unit,
    onSelectTopPeriod: (TopPeriodFilter) -> Unit = {},
    onApplyPendingNewTopics: () -> Unit = {},
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onClearLoadMoreError: () -> Unit = {},
    onOpenWebUrl: (String) -> Unit = {},
    onOpenTopicById: (Int, String) -> Unit = { _, _ -> },
    onSelectTopic: (TopicSummary) -> Unit,
    openTopicsBar: (@Composable (Int?) -> Unit)? = null,
    onOpenPinnedTopics: () -> Unit = {},
    pinnedExpansion: androidx.compose.runtime.MutableState<Boolean> = rememberSaveable { mutableStateOf(false) },
    onAvatarClick: () -> Unit
) {
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val isCompact = isCompactFeed
    val translatedTopicTitles = remember { androidx.compose.runtime.mutableStateMapOf<Int, String>() }
    val translatedTopicExcerpts = remember { androidx.compose.runtime.mutableStateMapOf<Int, String>() }
    val pinnedTopics = remember(topics, selectedCategoryId, selectedTag, searchQuery, currentSort, latestSubFilter) {
        if (selectedCategoryId == null && selectedTag == null && searchQuery.isBlank() &&
            currentSort == FeedSortFilter.LATEST && latestSubFilter == LatestFeedSubFilter.ACTIVITY
        ) {
            topics.filter { it.pinned }
        } else {
            emptyList()
        }
    }
    val regularTopics = remember(topics, pinnedTopics) {
        if (pinnedTopics.isEmpty()) topics else topics.filterNot { it.pinned }
    }
    var pinnedExpanded by pinnedExpansion
    LaunchedEffect(pinnedTopics.size) {
        if (pinnedTopics.size <= 1 && pinnedExpanded) {
            pinnedExpanded = false
        }
    }

    // 顶部下拉刷新手势状态（按屏幕密度换算为 dp，并设置 28.dp 防误触死区 + 悬浮指示器避免挤推列表首帖）
    var pullDownPx by remember { mutableStateOf(0f) }
    var pullTriggeredRefresh by remember { mutableStateOf(false) }
    LaunchedEffect(isLoading) {
        if (!isLoading) pullTriggeredRefresh = false
    }
    val pullDeadZonePx = with(density) { 28.dp.toPx() }
    val pullThresholdPx = with(density) { 92.dp.toPx() }
    val maxPullPx = with(density) { 148.dp.toPx() }

    // 兜底：若用户手指抬起未产生 Fling（例如轻点首条帖子微滑后松手），自动归零或触发刷新
    val refreshAction by androidx.compose.runtime.rememberUpdatedState(onRefresh)
    LaunchedEffect(listState, isLoading, pullThresholdPx) {
        androidx.compose.runtime.snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (!scrolling && !isLoading && pullDownPx > 0f) {
                val refresh = pullDownPx >= pullThresholdPx
                pullDownPx = 0f
                if (refresh) {
                    pullTriggeredRefresh = true
                    refreshAction()
                }
            }
        }
    }

    val latestTopics by rememberUpdatedState(topics)
    val latestRefreshAction by rememberUpdatedState(refreshAction)

    val pullNestedScroll = remember(listState, isLoading, pullThresholdPx, maxPullPx) {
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
                val atTop = latestTopics.isEmpty() || (
                    listState.firstVisibleItemIndex == 0 &&
                        listState.firstVisibleItemScrollOffset == 0
                )
                if (source == NestedScrollSource.UserInput &&
                    available.y > 0f &&
                    consumed.y == 0f &&
                    !isLoading &&
                    atTop
                ) {
                    pullDownPx = (pullDownPx + available.y * 0.45f).coerceAtMost(maxPullPx)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (pullDownPx >= pullThresholdPx && !isLoading) {
                    pullDownPx = 0f
                    pullTriggeredRefresh = true
                    latestRefreshAction()
                } else {
                    pullDownPx = 0f
                }
                return Velocity.Zero
            }
        }
    }

    // 当分页曾因瞬时网络抖动失败后，用户上滑离开底部再重新下滑时自动解除错误锁以平滑恢复加载（同时保留底部「重试」直点）
    LaunchedEffect(listState, loadMoreError) {
        if (!loadMoreError) return@LaunchedEffect
        androidx.compose.runtime.snapshotFlow {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val lastIdx = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            total to lastIdx
        }.collect { (total, lastIdx) ->
            if (total > 6 && lastIdx < total - 4) {
                onClearLoadMoreError()
            }
        }
    }

    // 滚动触底自动加载下一页（发生网络异常时暂停原地狂刷，点击「重试」或上滑后再下滑均可立即恢复）
    val shouldLoadMore by remember(listState, isLoading, isLoadingMore, hasMoreTopics, loadMoreError, searchQuery) {
        derivedStateOf {
            if (isLoading || isLoadingMore || !hasMoreTopics || loadMoreError || searchQuery.isNotBlank()) {
                return@derivedStateOf false
            }
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val lastIdx = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 4 && lastIdx >= total - 3
        }
    }
    LaunchedEffect(shouldLoadMore, regularTopics.size) {
        if (shouldLoadMore && !loadMoreError) {
            onLoadMore()
        }
    }

    val paneSurfaceBg = if (useWideFeedSurface) palette.feedSurface else palette.cardSurface
    var measuredHeaderHeightPx by remember { mutableIntStateOf(0) }
    val homeDensity = LocalDensity.current
    val homeStatusTopInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val headerOverlayClearance = if (measuredHeaderHeightPx > 0) {
        with(homeDensity) { measuredHeaderHeightPx.toDp() }
    } else {
        homeStatusTopInset + 96.dp
    }

    @Composable
    fun renderHomeTopHeader() {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onRefresh() },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LinDoBrandWordmark(
                        isDark = palette.isDark,
                        fontSizeSp = 24.5f,
                        iconSize = 35.dp,
                        showMotto = CommunityCustomization.preferences.showHomeMotto,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                HomeTopPinnedTopicsButton(onClick = onOpenPinnedTopics)
                Spacer(modifier = Modifier.width(4.dp))

                // 顶部搜索入口图标：直接打开全站搜索页（去除冗余内联搜索框与展开/收起切换）
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .testTag("home_top_search_btn")
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable { onOpenGlobalSearch() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = LinDoIcons.Search,
                        contentDescription = LinDoFeedCopy.GLOBAL_SEARCH_DESC.text,
                        modifier = Modifier.size(18.dp),
                        tint = palette.inkPrimary
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                if (isAuthorized) {
                    // 顶部通知铃铛（带主题色未读小红点/琥珀点）
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable { onOpenNotifications() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = LinDoIcons.Bell,
                            contentDescription = LinDoFeedCopy.NOTIFICATIONS_DESC.text,
                            modifier = Modifier.size(18.5.dp),
                            tint = palette.inkPrimary
                        )
                        if (unreadNotificationCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 4.5.dp, end = 4.5.dp)
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(MessageBadgeRed)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    // 纯净圆形个人头像（与搜索/通知按钮光学对齐）
                    GoogleAccountRingAvatar(
                        letter = currentUser?.displayName?.takeIf { it.isNotBlank() }
                            ?: currentUser?.username
                            ?: "L",
                        username = currentUser?.username.orEmpty(),
                        avatarUrl = currentUser?.avatarTemplate,
                        animatedAvatar = currentUser?.animatedAvatar,
                        avatarSize = 32.dp,
                        onClick = onAvatarClick
                    )
                } else {
                    TextButton(
                        onClick = onRequestLogin,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = LinDoCommonCopy.LOGIN.text,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.activeChipText
                        )
                    }
                }

                if (useWideFeedSurface && onToggleReaderPaneCollapse != null) {
                    Spacer(modifier = Modifier.width(4.dp))
                    ReaderPaneCollapseHeaderButton(
                        isReaderPaneCollapsed = isReaderPaneCollapsed,
                        onClick = onToggleReaderPaneCollapse
                    )
                }
            }

                Spacer(modifier = Modifier.height(10.dp))

                var isCategoryBarExpanded by remember { mutableStateOf(false) }
                var isTagBarExpanded by remember { mutableStateOf(false) }
                var tagDraft by remember { mutableStateOf(TextFieldValue("")) }
                val catalogVer = LinuxDoRepository.categoryCatalogVersion
                val activeCategoryMeta = remember(selectedCategoryId, catalogVer) {
                    LinuxDoRepository.findCategoryById(selectedCategoryId)
                }
                val activeParentCategoryId = remember(selectedCategoryId, catalogVer) {
                    LinuxDoRepository.resolveParentCategoryId(selectedCategoryId)
                }
                val activeSubCategories = remember(activeParentCategoryId, catalogVer) {
                    activeParentCategoryId?.let { LinuxDoRepository.getSubCategoriesForParent(it) }.orEmpty()
                }
                LaunchedEffect(isCategoryBarExpanded, listState) {
                    if (!isCategoryBarExpanded) return@LaunchedEffect
                    val startIndex = listState.firstVisibleItemIndex
                    val startOffset = listState.firstVisibleItemScrollOffset
                    androidx.compose.runtime.snapshotFlow {
                        listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                    }.collect { (idx, offset) ->
                        val scrolledDownAfterExpand = idx > startIndex || (idx == startIndex && offset > startOffset + 24)
                        if (scrolledDownAfterExpand) {
                            isCategoryBarExpanded = false
                        }
                    }
                }
                LaunchedEffect(isTagBarExpanded, listState) {
                    if (!isTagBarExpanded) return@LaunchedEffect
                    val startIndex = listState.firstVisibleItemIndex
                    val startOffset = listState.firstVisibleItemScrollOffset
                    androidx.compose.runtime.snapshotFlow {
                        listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                    }.collect { (idx, offset) ->
                        val scrolledDownAfterExpand = idx > startIndex || (idx == startIndex && offset > startOffset + 24)
                        if (scrolledDownAfterExpand) {
                            isTagBarExpanded = false
                        }
                    }
                }

                FeedToolbar(
                    authorized = isAuthorized, wide = useWideFeedSurface, currentSort = currentSort,
                    categoryOpen = isCategoryBarExpanded, categorySelected = activeCategoryMeta != null,
                    tagOpen = isTagBarExpanded, tagSelected = selectedTag != null,
                    loading = isLoading, failed = errorMessage != null, compact = isCompact,
                    onSort = onSelectSort,
                    onCategory = {
                        isCategoryBarExpanded = !isCategoryBarExpanded
                        if (isCategoryBarExpanded) isTagBarExpanded = false
                    },
                    onTag = {
                        isTagBarExpanded = !isTagBarExpanded
                        if (isTagBarExpanded) {
                            isCategoryBarExpanded = false
                            val initial = selectedTag?.let(::normalizeTagInput).orEmpty()
                            tagDraft = TextFieldValue(text = initial, selection = TextRange(0, initial.length))
                        }
                    },
                    onRefresh = {
                        pullTriggeredRefresh = false
                        onRefresh()
                    },
                    onLayout = onToggleCompactMode,
                    selectedSubFilter = latestSubFilter,
                    subFilterDropdownEnabled = searchQuery.isBlank(),
                    onSelectSubFilter = onSelectLatestSubFilter,
                    onOpenSubFilterMenu = {
                        isCategoryBarExpanded = false
                        isTagBarExpanded = false
                    }
                )

                val renderCategoryFilterPanel: @Composable () -> Unit = {
                    HomeCategoryFilterPanel(
                        categories = LinuxDoRepository.categories,
                        selectedCategoryId = selectedCategoryId,
                        activeParentCategoryId = activeParentCategoryId,
                        onSelectCategory = onSelectCategory,
                        onDismiss = { isCategoryBarExpanded = false }
                    )
                }
                if (palette.isLightweight || !LocalLinDoAnimations.current) {
                    if (isCategoryBarExpanded) {
                        renderCategoryFilterPanel()
                    }
                } else {
                    AnimatedVisibility(visible = isCategoryBarExpanded) {
                        renderCategoryFilterPanel()
                    }
                }

                // 4.2 内联标签浏览与切换面板（轻量主题/关闭动效即时显隐，标准主题平滑展开）
                val renderTagFilterPanel: @Composable () -> Unit = {
                    HomeTagFilterPanel(
                        selectedTag = selectedTag,
                        tagDraft = tagDraft,
                        onTagDraftChange = { tagDraft = it },
                        topics = topics,
                        onSearchTags = onSearchTags,
                        onSubmitTag = { nextTag ->
                            onSelectTag(nextTag)
                            isTagBarExpanded = false
                        },
                        onClearSelectedTag = {
                            onSelectTag(null)
                            isTagBarExpanded = false
                        },
                        onDismiss = { isTagBarExpanded = false }
                    )
                }
                if (palette.isLightweight || !LocalLinDoAnimations.current) {
                    if (isTagBarExpanded) {
                        renderTagFilterPanel()
                    }
                } else {
                    AnimatedVisibility(visible = isTagBarExpanded) {
                        renderTagFilterPanel()
                    }
                }

                // 4.5 已选分类 / 已选 #Tag / 热门时间维度：单独一行无底色清爽展示，绝不挤占上方频道 Tab 栏
                if (activeCategoryMeta != null || selectedTag != null || currentSort == FeedSortFilter.TOP) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (activeCategoryMeta != null) {
                            val (activeCatIcon, activeCatColor, activeCatRestricted) = remember(
                                activeCategoryMeta.id,
                                activeCategoryMeta.name,
                                activeCategoryMeta.icon,
                                activeCategoryMeta.readRestricted
                            ) {
                                resolveOfficialCategoryVisual(
                                    categoryName = activeCategoryMeta.name,
                                    fallbackColor = LinuxDoSiteRules.parseHexColor(activeCategoryMeta.colorHex),
                                    iconNameOverride = activeCategoryMeta.icon,
                                    restrictedOverride = activeCategoryMeta.readRestricted
                                )
                            }
                            val displayCatTitle = remember(activeCategoryMeta.id, activeCategoryMeta.name, activeCategoryMeta.subLabel) {
                                activeCategoryMeta.displayName
                            }
                            Row(
                                modifier = Modifier
                                    .height(26.dp)
                                    .clip(RoundedCornerShape(6.dp)),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .testTag("home_active_category_switch_btn")
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .clickable(
                                            role = Role.Button,
                                            onClickLabel = LinDoFeedCopy.EXPAND_CATEGORY_FILTER_DESC.text
                                        ) {
                                            isTagBarExpanded = false
                                            isCategoryBarExpanded = !isCategoryBarExpanded
                                        }
                                        .padding(start = 2.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = activeCatIcon,
                                        contentDescription = null,
                                        modifier = Modifier.size(13.dp),
                                        tint = activeCatColor
                                    )
                                    if (activeCatRestricted) {
                                        Icon(
                                            imageVector = LinDoIcons.FaLock,
                                            contentDescription = LinDoFeedCopy.RESTRICTED_CATEGORY_DESC.text,
                                            modifier = Modifier.size(10.5.dp),
                                            tint = palette.inkSecondary
                                        )
                                    }
                                    Text(
                                        text = displayCatTitle,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.inkPrimary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .widthIn(min = 22.dp)
                                        .fillMaxHeight()
                                        .testTag("home_active_category_clear_btn")
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .clickable(
                                            role = Role.Button,
                                            onClickLabel = LinDoFeedCopy.CLEAR_CATEGORY_FILTER_LABEL.text
                                        ) {
                                            isCategoryBarExpanded = false
                                            onSelectCategory(null)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = LinDoIcons.Close,
                                        contentDescription = LinDoFeedCopy.CLEAR_CATEGORY_FILTER_LABEL.text,
                                        modifier = Modifier.size(12.dp),
                                        tint = palette.inkTertiary
                                    )
                                }
                            }

                            // 二级分级版块快捷切换（全部 · Lv1 · Lv2 · Lv3）：无底色极简风格，严格同基线对齐
                            if (activeParentCategoryId != null && activeSubCategories.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .width(0.5.dp)
                                        .height(12.dp)
                                        .background(palette.hairline)
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    val allSelected = selectedCategoryId == activeParentCategoryId
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .pointerHoverIcon(PointerIcon.Hand)
                                            .clickable { onSelectCategory(activeParentCategoryId) }
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = LinDoCommonCopy.ALL.text,
                                            fontSize = 12.sp,
                                            fontWeight = if (allSelected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (allSelected) palette.activeChipText else palette.inkTertiary,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Box(
                                            modifier = Modifier
                                                .width(10.dp)
                                                .height(2.dp)
                                                .clip(CircleShape)
                                                .background(if (allSelected) palette.tabIndicatorColor else Color.Transparent)
                                        )
                                    }

                                    activeSubCategories.forEach { subCat ->
                                        val subSelected = selectedCategoryId == subCat.id
                                        val subLabel = subCat.subLabel ?: subCat.name.substringAfter(",", subCat.name).trim()
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .pointerHoverIcon(PointerIcon.Hand)
                                                .clickable {
                                                    onSelectCategory(if (subSelected) activeParentCategoryId else subCat.id)
                                                }
                                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(2.5.dp)
                                            ) {
                                                if (subCat.readRestricted) {
                                                    Icon(
                                                        imageVector = LinDoIcons.FaLock,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(9.5.dp),
                                                        tint = if (subSelected) palette.activeChipText else palette.inkTertiary
                                                    )
                                                }
                                                Text(
                                                    text = subLabel,
                                                    fontSize = 12.sp,
                                                    fontWeight = if (subSelected) FontWeight.Bold else FontWeight.Normal,
                                                    color = if (subSelected) palette.activeChipText else palette.inkTertiary,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Box(
                                                modifier = Modifier
                                                    .width(10.dp)
                                                    .height(2.dp)
                                                    .clip(CircleShape)
                                                    .background(if (subSelected) palette.tabIndicatorColor else Color.Transparent)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (selectedTag != null) {
                            val cleanSelectedTag = remember(selectedTag) { normalizeTagInput(selectedTag) }
                            val tagVisual = remember(cleanSelectedTag) { resolveOfficialTagVisual(cleanSelectedTag) }
                            val tagPillShape = if (palette.isLightweight) RectangleShape else RoundedCornerShape(6.dp)
                            Row(
                                modifier = Modifier
                                    .widthIn(max = 240.dp)
                                    .height(26.dp)
                                    .clip(tagPillShape)
                                    .background(palette.subtleSurface.copy(alpha = if (palette.isDark) 0.55f else 0.72f))
                                    .border(0.5.dp, palette.hairline, tagPillShape),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .fillMaxHeight()
                                        .testTag("home_active_tag_edit_btn")
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .clickable(
                                            role = Role.Button,
                                            onClickLabel = LinDoFeedCopy.EDIT_TAG_FILTER_LABEL.text
                                        ) {
                                            if (isTagBarExpanded) {
                                                isTagBarExpanded = false
                                            } else {
                                                isCategoryBarExpanded = false
                                                tagDraft = TextFieldValue(
                                                    text = cleanSelectedTag,
                                                    selection = TextRange(0, cleanSelectedTag.length)
                                                )
                                                isTagBarExpanded = true
                                            }
                                        }
                                        .padding(start = 7.dp, end = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (tagVisual != null) {
                                        Icon(
                                            imageVector = tagVisual.first,
                                            contentDescription = null,
                                            modifier = Modifier.size(12.dp),
                                            tint = tagVisual.second
                                        )
                                    } else {
                                        Icon(
                                            imageVector = LinDoIcons.FaTag,
                                            contentDescription = null,
                                            modifier = Modifier.size(10.5.dp),
                                            tint = palette.activeChipText
                                        )
                                    }
                                    Text(
                                        text = cleanSelectedTag,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.inkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .width(0.5.dp)
                                        .height(12.dp)
                                        .background(palette.hairline)
                                )
                                Box(
                                    modifier = Modifier
                                        .widthIn(min = 24.dp)
                                        .fillMaxHeight()
                                        .testTag("home_active_tag_clear_btn")
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .clickable(
                                            role = Role.Button,
                                            onClickLabel = LinDoFeedCopy.CLEAR_TAG_FILTER_LABEL.text
                                        ) {
                                            isTagBarExpanded = false
                                            onSelectTag(null)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = LinDoIcons.Close,
                                        contentDescription = LinDoFeedCopy.CLEAR_TAG_FILTER_LABEL.text,
                                        modifier = Modifier.size(12.dp),
                                        tint = palette.inkTertiary
                                    )
                                }
                            }
                        }

                        if (currentSort == FeedSortFilter.TOP) {
                            if (activeCategoryMeta != null || selectedTag != null) {
                                Box(
                                    modifier = Modifier
                                        .width(0.5.dp)
                                        .height(12.dp)
                                        .background(palette.hairline)
                                )
                            }
                            TopPeriodFilter.entries.forEach { period ->
                                val selected = currentTopPeriod == period
                                Text(
                                    text = period.label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (selected) palette.activeChipText else palette.inkTertiary,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier
                                        .testTag("top_period_chip_${period.apiPeriod}")
                                        .clip(RoundedCornerShape(6.dp))
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .clickable { onSelectTopPeriod(period) }
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    if (currentSort == FeedSortFilter.TOP && currentTopPeriod == TopPeriodFilter.CUSTOM) {
                        val guestLoginGate = LocalRequestGuestLogin.current
                        CustomTopRangeBar(
                            committedConfig = customTopRangeConfig,
                            isAuthorized = isAuthorized,
                            isLoading = isLoading,
                            onApply = onApplyCustomTopRange,
                            onRequireLogin = {
                                guestLoginGate?.invoke(
                                    platformCopy("登录后使用自定义热榜区间", "Đăng nhập để dùng khoảng thời gian nổi bật tùy chỉnh"),
                                    platformCopy("自定义时间范围与排序热榜基于社区搜索接口，登录账号后即可使用。", "Bảng nổi bật theo khoảng thời gian và cách sắp xếp tùy chỉnh dựa trên API tìm kiếm của cộng đồng; đăng nhập là dùng được.")
                                ) ?: onRequestLogin()
                            }
                        )
                    }
                }
            }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(paneSurfaceBg)
    ) {
        // Eagerly touch singleton snapshot holders in regular composition so LazyColumn scroll measure subcomposition never triggers lazy <clinit> inside an unapplied measure snapshot.
        remember {
            do_.linux.lindo.core.network.EchRoutingPolicy.mode
            CommunityCustomization.preferences
            AppUpdateManager.checking
        }
        Column(modifier = Modifier.fillMaxSize()) {
            // 5. 话题流（统一采用通栏「轻分割线」风格，宽松与紧凑模式仅区分展示内容丰富度与排版密度）
            val feedContainerBg = paneSurfaceBg
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(feedContainerBg)
                    .nestedScroll(pullNestedScroll)
            ) {
                if (isLoading && topics.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(top = headerOverlayClearance)) {
                        LinearShimmerTopicSkeletonList()
                    }
                } else if (topics.isEmpty() && !isLoading) {
                    // 空态与异常态容器同样挂载 verticalScroll，确保全屏「网络异常」时手指下拉刷新 100% 灵敏可用
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(top = headerOverlayClearance),
                        contentAlignment = Alignment.Center
                    ) {
                        if (errorMessage != null) {
                            val errKind = UiErrorKind.classify(errorMessage, isAuthorized)
                            val needsSiteVerify = errKind == UiErrorKind.SITE_VERIFICATION
                            val needsLogin = errKind == UiErrorKind.GUEST_LOGIN_REQUIRED
                            val lacksTrustLevel = errKind == UiErrorKind.AUTH_OR_PERMISSION
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = 440.dp)) {
                                LinDoStatePanel(
                                    LinDoMascotState.NetworkError,
                                    detail = errorMessage,
                                    onRetry = when {
                                        needsLogin -> onRequestLogin
                                        lacksTrustLevel -> null
                                        else -> onRefresh
                                    },
                                    actionLabel = when {
                                        needsLogin -> LinDoCommonCopy.GO_LOGIN.text
                                        else -> LinDoCommonCopy.RETRY.text
                                    },
                                    showActionIcon = !needsLogin && !needsSiteVerify,
                                    emphasizeAction = needsLogin || needsSiteVerify,
                                    isChallenge429 = errorIsChallenge429,
                                    onVerify = { onOpenWebUrl("https://linux.do/challenge#lindo-verify") }
                                )
                                NetworkRoutingSetting()
                            }
                        } else {
                            val isMutedCategoryNewOrUnread = !loadMoreError &&
                                !hasMoreTopics &&
                                selectedCategoryId != null &&
                                (currentSort == FeedSortFilter.NEW || currentSort == FeedSortFilter.UNREAD)
                            LinDoEmptyState(
                                message = when {
                                    loadMoreError -> loadMoreErrorMessage
                                    isMutedCategoryNewOrUnread ->
                                        platformCopy("该版块可能未纳入「${if (currentSort == FeedSortFilter.NEW) "新帖" else "未读"}」提醒，暂无符合条件的话题", "Chuyên mục này có thể chưa bật thông báo ${if (currentSort == FeedSortFilter.NEW) "bài mới" else "bài chưa đọc"}. Hiện chưa có chủ đề phù hợp.")
                                    else -> LinDoFeedCopy.EMPTY_TOPICS.text
                                },
                                actionLabel = when {
                                    loadMoreError -> LinDoCommonCopy.RETRY.text
                                    isMutedCategoryNewOrUnread -> platformCopy("按最新发布查看该版块", "Xem phần này theo phiên bản mới nhất")
                                    else -> platformCopy("继续加载", "Tải thêm")
                                },
                                onAction = when {
                                    isMutedCategoryNewOrUnread -> ({
                                        onSelectSort(FeedSortFilter.LATEST)
                                        onSelectLatestSubFilter(LatestFeedSubFilter.CREATED)
                                    })
                                    hasMoreTopics && !isLoadingMore -> onLoadMore
                                    else -> null
                                }
                            )
                        }
                    }
                } else {
                    ListScrollingProvider(listState) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(feedContainerBg),
                        contentPadding = PaddingValues(
                            top = headerOverlayClearance + 2.dp,
                            bottom = maxOf(32.dp, navigationDockHeight + 12.dp)
                        )
                    ) {
                        if (errorMessage != null && !isLoading) {
                            item(key = "feed_inline_error_banner", contentType = "error_banner") {
                                val inlineSiteVerify = errorMessage.isSiteVerificationError()
                                if (inlineSiteVerify) {
                                    VerificationInlineStatus(
                                        onVerify = { onOpenWebUrl("https://linux.do/challenge#lindo-verify") },
                                        forSubmission = false,
                                        modifier = Modifier
                                            .background(feedContainerBg)
                                            .padding(horizontal = 16.dp)
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(feedContainerBg)
                                            .padding(horizontal = 16.dp, vertical = 8.dp)
                                    ) {
                                        LinDoLoadFailure(
                                            message = errorMessage,
                                            isChallenge429 = errorIsChallenge429,
                                            onVerify = { onOpenWebUrl("https://linux.do/challenge#lindo-verify") },
                                            onRetry = onRefresh
                                        )
                                    }
                                }
                                HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
                            }
                        }

                        // 只显示服务端要求的等待。到期收起提示，不自动刷新列表。
                        item(key = "feed_rate_limit_countdown", contentType = "rate_limit_banner") {
                            val serverDeadline by LinuxDoRepository.serverRateLimitUntilMs.collectAsState()
                            var rateLimitRemainSecs by remember(serverDeadline) {
                                mutableIntStateOf(((serverDeadline - System.currentTimeMillis()).coerceAtLeast(0L) + 999L)
                                    .div(1_000L).toInt())
                            }
                            LaunchedEffect(serverDeadline) {
                                while (rateLimitRemainSecs > 0) {
                                    delay(1_000L)
                                    val remaining = (serverDeadline - System.currentTimeMillis()).coerceAtLeast(0L)
                                    rateLimitRemainSecs = ((remaining + 999L) / 1_000L).toInt()
                                }
                            }
                            if (rateLimitRemainSecs > 0) {
                                val amber = if (palette.isDark) Color(0xFFFBBF24) else Color(0xFFD97706)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("rate_limit_countdown_banner")
                                        .background(amber.copy(alpha = if (palette.isDark) 0.14f else 0.10f))
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = LinDoIcons.AlertTriangle,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp),
                                        tint = amber
                                    )
                                    val formattedWait = when {
                                        rateLimitRemainSecs >= 3600 -> {
                                            val hours = rateLimitRemainSecs / 3600
                                            val mins = (rateLimitRemainSecs % 3600) / 60
                                            if (mins > 0) platformCopy("${hours} 小时 ${mins} 分", "${hours} giờ ${mins} phút") else platformCopy("${hours} 小时", "${hours} giờ")
                                        }
                                        rateLimitRemainSecs >= 60 -> {
                                            val mins = rateLimitRemainSecs / 60
                                            val secs = rateLimitRemainSecs % 60
                                            if (secs > 0) platformCopy("${mins} 分 ${secs} 秒", "${mins} phút ${secs} giây") else platformCopy("${mins} 分钟", "${mins} phút")
                                        }
                                        else -> platformCopy("${rateLimitRemainSecs} 秒", "${rateLimitRemainSecs} giây")
                                    }
                                    Text(
                                        text = platformCopy("站点要求等待，${formattedWait}后可重试", "Trang yêu cầu chờ, có thể thử lại sau ${formattedWait}"),
                                        fontSize = 12.2.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = amber,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
                            }
                        }

                        val feedAnnouncement = do_.linux.lindo.core.update.AppUpdateManager.activeAnnouncement
                        if (feedAnnouncement != null &&
                            feedAnnouncement.active &&
                            feedAnnouncement.display == "banner"
                        ) {
                            item(
                                key = "remote_announcement_banner_${feedAnnouncement.id}",
                                contentType = "announcement"
                            ) {
                                do_.linux.lindo.ui.AppAnnouncementBannerCard(
                                    info = feedAnnouncement,
                                    onOpenTopic = { tid, title ->
                                        onOpenTopicById(tid, title)
                                    },
                                    onDismiss = { id ->
                                        do_.linux.lindo.core.update.AppUpdateManager.dismissAnnouncement(id)
                                    }
                                )
                            }
                        }

                        // 置顶公告收纳条：多条置顶默认折叠为单行「N 置顶」，展开后展示全部置顶帖并支持一键收起（与桌面端完全一致）
                        if (pinnedTopics.isNotEmpty()) {
                            item(key = "pinned_banner_group", contentType = "pinned") {
                                val uiMotion = LocalLinDoAnimations.current && !palette.isLightweight
                                val sizeAnimMod = if (uiMotion) {
                                    Modifier.animateContentSize(
                                        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
                                    )
                                } else {
                                    Modifier
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(feedContainerBg)
                                        .then(sizeAnimMod)
                                ) {
                                    if (!pinnedExpanded || pinnedTopics.size <= 1) {
                                        val firstPinned = pinnedTopics.first()
                                        val hasMultiple = pinnedTopics.size > 1
                                        val isPinnedUnread = rememberTopicUnreadInFeed(firstPinned)
                                        var showPinnedDotSlot by remember(firstPinned.id) { mutableStateOf(isPinnedUnread) }
                                        if (isPinnedUnread && !showPinnedDotSlot) {
                                            showPinnedDotSlot = true
                                        }
                                        val pinnedDotAlpha by animateFloatAsState(
                                            targetValue = if (isPinnedUnread) 1f else 0f,
                                            animationSpec = tween(
                                                durationMillis = if (uiMotion) 850 else 0,
                                                easing = FastOutSlowInEasing
                                            ),
                                            label = "pinnedCollapsedUnreadDotAlpha"
                                        )
                                        LaunchedEffect(isPinnedUnread, pinnedDotAlpha) {
                                            if (!isPinnedUnread && pinnedDotAlpha <= 0.02f) {
                                                showPinnedDotSlot = false
                                            }
                                        }
                                        val pinnedBadgeStyle = remember(palette) { resolvePinnedBadgeVisualStyle(palette) }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("pinned_topics_collapsed_bar")
                                                .then(
                                                    if (!hasMultiple) {
                                                        Modifier
                                                            .pointerHoverIcon(PointerIcon.Hand)
                                                            .clickable { onSelectTopic(firstPinned) }
                                                    } else {
                                                        Modifier
                                                    }
                                                )
                                                .padding(
                                                    horizontal = 16.dp,
                                                    vertical = if (isCompact) 7.dp else 9.dp
                                                ),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            val pinnedShape = if (palette.isLightweight) RectangleShape else RoundedCornerShape(5.dp)
                                            Row(
                                                modifier = Modifier
                                                    .testTag("pinned_badge_pill")
                                                    .clip(pinnedShape)
                                                    .background(pinnedBadgeStyle.background)
                                                    .border(0.5.dp, pinnedBadgeStyle.border, pinnedShape)
                                                    .then(
                                                        if (hasMultiple) {
                                                            Modifier
                                                                .pointerHoverIcon(PointerIcon.Hand)
                                                                .clickable { pinnedExpanded = true }
                                                        } else {
                                                            Modifier
                                                        }
                                                    )
                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.5.dp)
                                            ) {
                                                Icon(
                                                    imageVector = LinDoIcons.PinFilled,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(10.5.dp),
                                                    tint = pinnedBadgeStyle.iconTint
                                                )
                                                Text(
                                                    text = if (hasMultiple) {
                                                        "${pinnedTopics.size} ${LinDoFeedCopy.PINNED_BADGE.text}"
                                                    } else {
                                                        LinDoFeedCopy.PINNED_BADGE.text
                                                    },
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = pinnedBadgeStyle.textColor,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Row(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .then(
                                                        if (hasMultiple) {
                                                            Modifier
                                                                .pointerHoverIcon(PointerIcon.Hand)
                                                                .clickable { onSelectTopic(firstPinned) }
                                                        } else {
                                                            Modifier
                                                        }
                                                    ),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = translatedTopicTitles[firstPinned.id] ?: firstPinned.title,
                                                    fontSize = if (isCompact) 13.sp else 13.6.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = if (selectedTopicId == firstPinned.id) {
                                                        palette.inkPrimary
                                                    } else {
                                                        palette.inkSecondary
                                                    },
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                if (showPinnedDotSlot) {
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Box(
                                                        modifier = Modifier
                                                            .size(6.dp)
                                                            .graphicsLayer {
                                                                alpha = pinnedDotAlpha
                                                                val s = 0.85f + 0.15f * pinnedDotAlpha
                                                                scaleX = s
                                                                scaleY = s
                                                            }
                                                            .clip(CircleShape)
                                                            .background(palette.brandGold)
                                                    )
                                                }
                                            }
                                            if (hasMultiple) {
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Box(
                                                    modifier = Modifier
                                                        .size(28.dp)
                                                        .clip(CircleShape)
                                                        .testTag("pinned_topics_expand_btn")
                                                        .pointerHoverIcon(PointerIcon.Hand)
                                                        .clickable { pinnedExpanded = true },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = LinDoIcons.ChevronDown,
                                                        contentDescription = platformCopy("展开全部置顶", "Hiện tất cả bài ghim"),
                                                        modifier = Modifier.size(14.dp),
                                                        tint = palette.inkTertiary
                                                    )
                                                }
                                            } else {
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Icon(
                                                    imageVector = LinDoIcons.ChevronRight,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(14.dp),
                                                    tint = palette.inkTertiary
                                                )
                                            }
                                        }
                                    } else {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("pinned_topics_expanded_list")
                                        ) {
                                            pinnedTopics.forEachIndexed { idx, pinned ->
                                                androidx.compose.runtime.key(pinned.id) {
                                                    if (idx > 0) {
                                                        HorizontalDivider(
                                                            modifier = Modifier.padding(horizontal = 16.dp),
                                                            thickness = 0.5.dp,
                                                            color = palette.hairline
                                                        )
                                                    }
                                                    val isSelected = selectedTopicId == pinned.id
                                                    val isPinnedUnread = rememberTopicUnreadInFeed(pinned)
                                                    var showPinnedDotSlot by remember(pinned.id) { mutableStateOf(isPinnedUnread) }
                                                    if (isPinnedUnread && !showPinnedDotSlot) {
                                                        showPinnedDotSlot = true
                                                    }
                                                    val pinnedDotAlpha by animateFloatAsState(
                                                        targetValue = if (isPinnedUnread) 1f else 0f,
                                                        animationSpec = tween(
                                                            durationMillis = if (uiMotion) 850 else 0,
                                                            easing = FastOutSlowInEasing
                                                        ),
                                                        label = "pinnedExpandedUnreadDotAlpha"
                                                    )
                                                    LaunchedEffect(isPinnedUnread, pinnedDotAlpha) {
                                                        if (!isPinnedUnread && pinnedDotAlpha <= 0.02f) {
                                                            showPinnedDotSlot = false
                                                        }
                                                    }
                                                    val pinnedReplies = maxOf(0, pinned.postsCount - 1).coerceAtLeast(pinned.replyCount)
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .background(
                                                                if (isSelected) palette.subtleSurface.copy(alpha = 0.72f) else Color.Transparent
                                                            )
                                                            .pointerHoverIcon(PointerIcon.Hand)
                                                            .clickable { onSelectTopic(pinned) }
                                                            .padding(
                                                                horizontal = 16.dp,
                                                                vertical = if (isCompact) 8.dp else 10.dp
                                                            ),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                    val pinnedBadgeStyle = remember(palette) { resolvePinnedBadgeVisualStyle(palette) }
                                                    Row(
                                                        modifier = Modifier
                                                            .testTag("pinned_item_badge_pill_${pinned.id}")
                                                            .clip(RoundedCornerShape(4.dp))
                                                            .background(pinnedBadgeStyle.background)
                                                            .border(0.5.dp, pinnedBadgeStyle.border, RoundedCornerShape(4.dp))
                                                            .padding(horizontal = 5.5.dp, vertical = 1.5.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = LinDoIcons.PinFilled,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(10.dp),
                                                            tint = pinnedBadgeStyle.iconTint
                                                        )
                                                        Text(
                                                            text = LinDoFeedCopy.PINNED_BADGE.text,
                                                            fontSize = 10.5.sp,
                                                            fontWeight = FontWeight.Medium,
                                                            color = pinnedBadgeStyle.textColor,
                                                            maxLines = 1,
                                                            softWrap = false
                                                        )
                                                    }
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Row(
                                                        modifier = Modifier.weight(1f),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = translatedTopicTitles[pinned.id] ?: pinned.title,
                                                            fontSize = if (isCompact) 13.2.sp else 13.8.sp,
                                                            fontWeight = FontWeight.Medium,
                                                            color = palette.inkPrimary,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f, fill = false)
                                                        )
                                                        if (showPinnedDotSlot) {
                                                            Spacer(modifier = Modifier.width(6.dp))
                                                            Box(
                                                                modifier = Modifier
                                                                    .size(6.dp)
                                                                    .graphicsLayer {
                                                                        alpha = pinnedDotAlpha
                                                                        val s = 0.85f + 0.15f * pinnedDotAlpha
                                                                        scaleX = s
                                                                        scaleY = s
                                                                    }
                                                                    .clip(CircleShape)
                                                                    .background(palette.brandGold)
                                                            )
                                                        }
                                                    }
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Text(
                                                        text = platformCopy("${formatCompactNumber(pinnedReplies)} 回复", "${formatCompactNumber(pinnedReplies)} trả lời"),
                                                        fontSize = 11.5.sp,
                                                        color = palette.inkTertiary,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                    }
                                                }
                                            }
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 32.dp)
                                                    .testTag("pinned_topics_collapse_btn")
                                                    .pointerHoverIcon(PointerIcon.Hand)
                                                    .clickable { pinnedExpanded = false },
                                                horizontalArrangement = Arrangement.Center,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = LinDoIcons.ChevronUp,
                                                    contentDescription = platformCopy("收起置顶", "Thu gọn bài ghim"),
                                                    modifier = Modifier.size(13.5.dp),
                                                    tint = palette.inkTertiary
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = platformCopy("收起置顶", "Thu gọn bài ghim"),
                                                    fontSize = 11.5.sp,
                                                    color = palette.inkTertiary,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        thickness = 0.5.dp,
                                        color = palette.hairline
                                    )
                                }
                            }
                        }

                        itemsIndexed(regularTopics, key = { _, item -> item.id }, contentType = { _, _ -> isCompact }) { idx, topic ->
                            CommunityTopicItem(
                                topic = topic,
                                translatedTitle = translatedTopicTitles[topic.id],
                                translatedExcerpt = translatedTopicExcerpts[topic.id],
                                isSelected = topic.id == selectedTopicId,
                                isCompact = isCompact,
                                showExcerpt = currentSort == FeedSortFilter.FOLLOW && searchQuery.isBlank(),
                                enableAnimations = enableAnimations,
                                containerBg = feedContainerBg,
                                useElevatedSelection = useWideFeedSurface,
                                onClick = { onSelectTopic(topic) }
                            )
                            if (idx < regularTopics.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    thickness = 0.5.dp,
                                    color = palette.hairline
                                )
                            }
                        }

                        // 底部波浪呼吸脉冲分页加载栏（触底无更多时展示零度娘“没有更多了”）
                        if (regularTopics.isNotEmpty() && searchQuery.isBlank()) {
                            item(key = "load_more_footer", contentType = "footer") {
                                LinearPulseLoadingFooter(
                                    isLoadingMore = isLoadingMore,
                                    hasMore = hasMoreTopics && searchQuery.isBlank(),
                                    loadedCount = regularTopics.size,
                                    isError = loadMoreError,
                                    autoLoadWhenVisible = false,
                                    errorText = loadMoreErrorMessage,
                                    errorIsChallenge429 = loadMoreErrorIsChallenge429,
                                    onLoadMore = onLoadMore
                                )
                            }
                        }
                    }
                    }
                }

                // 顶部悬浮下拉刷新指示胶囊 & “已是最新，没有更多新内容了”零度娘反馈胶囊（Overlay 悬浮，不挤推列表）
                val pullStage by remember(pullDeadZonePx, pullThresholdPx) {
                    derivedStateOf {
                        when {
                            pullDownPx >= pullThresholdPx -> PullRefreshStage.READY
                            pullDownPx > pullDeadZonePx -> PullRefreshStage.PULLING
                            else -> PullRefreshStage.IDLE
                        }
                    }
                }
                val showPullOverlay = pullStage != PullRefreshStage.IDLE || (pullTriggeredRefresh && isLoading && topics.isNotEmpty())
                // An error row at the top of the LazyColumn isn't composed while reading below it.
                // Sample visibility when the refresh finishes. Scrolling must not replay an old error.
                var showRefreshFailure by remember { mutableStateOf(false) }
                LaunchedEffect(isLoading, errorMessage) {
                    showRefreshFailure = !isLoading && errorMessage != null && topics.isNotEmpty() &&
                        listState.firstVisibleItemIndex > 0
                    if (showRefreshFailure) {
                        delay(3_000)
                        showRefreshFailure = false
                    }
                }
                if (showPullOverlay || refreshUpToDateNotice || showRefreshFailure) {
                    val ready = pullStage == PullRefreshStage.READY
                    val mascotState = when {
                        isLoading -> LinDoMascotState.Refreshing
                        showPullOverlay -> LinDoMascotState.Refreshing
                        else -> LinDoMascotState.End
                    }
                    val pillText = when {
                        isLoading -> LinDoFeedCopy.PULL_REFRESHING.text
                        showPullOverlay && ready -> LinDoFeedCopy.PULL_RELEASE_TO_REFRESH.text
                        showPullOverlay -> LinDoFeedCopy.PULL_DOWN_TO_REFRESH.text
                        showRefreshFailure -> platformCopy("刷新失败，已保留原列表", "Làm mới thất bại, đã giữ danh sách cũ")
                        else -> LinDoFeedCopy.PULL_UP_TO_DATE.text
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = headerOverlayClearance + 8.dp, start = 12.dp, end = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            modifier = Modifier
                                .height(38.dp)
                                .floatingGlass(palette, CircleShape)
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            LinDoMascot(
                                state = mascotState,
                                compact = true,
                                size = 22.dp,
                                animate = isLoading || showPullOverlay
                            )
                            Text(
                                text = pillText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.inkPrimary,
                                maxLines = 1
                            )
                            if (isLoading) {
                                LinDoWaveDots(color = palette.inkSecondary, dotSize = 3.5.dp)
                            }
                        }
                    }
                } else if (pendingNewCount > 0 && !isLoading) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(top = headerOverlayClearance + 6.dp, bottom = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            modifier = Modifier
                                .height(30.dp)
                                .testTag("pending_new_topics_banner")
                                .floatingGlass(palette, CircleShape)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable(onClick = onApplyPendingNewTopics)
                                .padding(horizontal = 13.5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.5.dp)
                        ) {
                            Icon(
                                imageVector = LinDoIcons.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(13.dp),
                                tint = palette.brandGold
                            )
                            Text(
                                text = currentSort.formatPendingBanner(pendingNewCount, pendingNewTopicsOnly),
                                color = palette.brandGold,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .onSizeChanged { measuredHeaderHeightPx = it.height }
                .testTag("home_top_glass_bar")
                .frostedTopBarGlass(palette, baseSurface = paneSurfaceBg)
                .windowInsetsPadding(WindowInsets.statusBars)
        ) {
            renderHomeTopHeader()
            openTopicsBar?.invoke(null)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(palette.hairline.copy(alpha = if (palette.isDark) 0.78f else 0.85f))
            )
        }
        val feedShowExcerpt = currentSort == FeedSortFilter.FOLLOW && searchQuery.isBlank()
        val visibleFeedKeys = rememberSettledVisibleKeys(listState)
        val feedTranslationItems = remember(topics, feedShowExcerpt, visibleFeedKeys, pinnedTopics) {
            val pinnedVisible = "pinned_banner_group" in visibleFeedKeys
            topics.filter { it.id in visibleFeedKeys || (pinnedVisible && it in pinnedTopics) }.map { topic ->
                Triple(topic.id, topic.title, if (feedShowExcerpt) topic.excerpt.orEmpty() else "")
            }
        }
        FeedTranslateButton(
            modifier = Modifier.align(Alignment.TopStart),
            topics = feedTranslationItems,
            onTranslated = { titles, excerpts ->
                translatedTopicTitles.clear()
                translatedTopicTitles.putAll(titles)
                translatedTopicExcerpts.clear()
                translatedTopicExcerpts.putAll(excerpts)
            }
        )
    }
}

internal fun messageBadgeTotal(forum: Int, chat: Int): Int =
    (forum.coerceAtLeast(0).toLong() + chat.coerceAtLeast(0)).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

internal val MessageBadgeRed = Color(0xFFD92D3F)
@Composable
internal fun LinDoSectionTabs(
    labels: List<String>,
    selectedIndex: Int,
    fontSize: TextUnit = 15.sp,
    unreadCounts: List<Int> = emptyList(),
    spacing: Dp = 18.dp,
    onSelect: (Int) -> Unit
) {
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val reservedBadgeSlotWidth = with(density) { (29f * fontScale).dp }
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(spacing)
    ) {
        labels.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            val badgeCount = unreadCounts.getOrNull(index)
            val interactionSource = remember { MutableInteractionSource() }
            val hovered by interactionSource.collectIsHoveredAsState()
            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .selectable(
                        selected = selected,
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Tab,
                        onClick = { onSelect(index) }
                    )
                    .padding(horizontal = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.heightIn(min = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = fontSize,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = when {
                            selected -> palette.inkPrimary
                            hovered -> palette.inkPrimary.copy(alpha = 0.88f)
                            else -> palette.inkSecondary
                        },
                        maxLines = 1,
                        softWrap = false
                    )
                    if (selected) {
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .width(14.dp)
                                .height(3.dp)
                                .background(palette.tabIndicatorColor, CircleShape)
                        )
                    }
                }
                if (badgeCount != null) {
                    // Reserve fixed trailing slot width so clearing the badge never shifts the tab label horizontally.
                    Box(
                        modifier = Modifier
                            .padding(start = 4.dp)
                            .widthIn(min = reservedBadgeSlotWidth),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        MessageUnreadCountBadge(count = badgeCount, label = label)
                    }
                }
            }
        }
    }
}

@Composable
internal fun EmojiGroupOfficialIcon(
    group: do_.linux.lindo.core.site.LinuxDoEmojiGroup,
    selected: Boolean,
    size: Dp = 15.dp
) {
    val palette = LocalPalette.current
    when (group.iconKey) {
        "feishu" -> {
            // 飞书 (Feishu / Lark) 官方三色飞鸟 Logo 矢量绘制
            androidx.compose.foundation.Canvas(modifier = Modifier.size(size)) {
                val w = this.size.width
                val h = this.size.height
                // 顶部青绿羽翼 (#00D6B9)
                val topWing = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.14f, h * 0.14f)
                    lineTo(w * 0.62f, h * 0.30f)
                    lineTo(w * 0.36f, h * 0.56f)
                    lineTo(w * 0.10f, h * 0.42f)
                    close()
                }
                drawPath(topWing, color = Color(0xFF00D6B9))
                // 右侧主蓝飞翼 (#3370FF)
                val mainWing = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.34f, h * 0.36f)
                    lineTo(w * 0.92f, h * 0.22f)
                    lineTo(w * 0.68f, h * 0.86f)
                    lineTo(w * 0.24f, h * 0.66f)
                    close()
                }
                drawPath(mainWing, color = Color(0xFF3370FF))
                // 底部深蓝折翼 (#133C9A)
                val tailWing = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.24f, h * 0.64f)
                    lineTo(w * 0.54f, h * 0.56f)
                    lineTo(w * 0.44f, h * 0.88f)
                    close()
                }
                drawPath(tailWing, color = Color(0xFF1456F0))
            }
        }

        "bilibili" -> {
            // B站 (Bilibili) 官方蓝小电视 Logo 矢量绘制
            androidx.compose.foundation.Canvas(modifier = Modifier.size(size)) {
                val w = this.size.width
                val h = this.size.height
                val stroke = (w * 0.11f).coerceAtLeast(1.4f)
                val biliBlue = Color(0xFF00AEEC)
                // 顶部触角
                drawLine(
                    color = biliBlue,
                    start = androidx.compose.ui.geometry.Offset(w * 0.28f, h * 0.10f),
                    end = androidx.compose.ui.geometry.Offset(w * 0.44f, h * 0.27f),
                    strokeWidth = stroke,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                )
                drawLine(
                    color = biliBlue,
                    start = androidx.compose.ui.geometry.Offset(w * 0.72f, h * 0.10f),
                    end = androidx.compose.ui.geometry.Offset(w * 0.56f, h * 0.27f),
                    strokeWidth = stroke,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                )
                // 电视外框
                drawRoundRect(
                    color = biliBlue,
                    topLeft = androidx.compose.ui.geometry.Offset(w * 0.10f, h * 0.26f),
                    size = androidx.compose.ui.geometry.Size(w * 0.80f, h * 0.62f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.18f, w * 0.18f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke)
                )
                // 左右小眼睛
                drawLine(
                    color = biliBlue,
                    start = androidx.compose.ui.geometry.Offset(w * 0.30f, h * 0.50f),
                    end = androidx.compose.ui.geometry.Offset(w * 0.40f, h * 0.58f),
                    strokeWidth = stroke,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                )
                drawLine(
                    color = biliBlue,
                    start = androidx.compose.ui.geometry.Offset(w * 0.70f, h * 0.50f),
                    end = androidx.compose.ui.geometry.Offset(w * 0.60f, h * 0.58f),
                    strokeWidth = stroke,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                )
            }
        }

        "tieba" -> {
            // 贴吧官方蓝标 / 滑稽经典配色徽章
            androidx.compose.foundation.Canvas(modifier = Modifier.size(size)) {
                val w = this.size.width
                val h = this.size.height
                drawCircle(
                    color = Color(0xFF3385FF),
                    radius = w * 0.45f,
                    center = androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.5f)
                )
                // 百度熊掌核心脚垫与四趾意向
                drawCircle(
                    color = Color.White,
                    radius = w * 0.16f,
                    center = androidx.compose.ui.geometry.Offset(w * 0.50f, h * 0.62f)
                )
                drawCircle(color = Color.White, radius = w * 0.065f, center = androidx.compose.ui.geometry.Offset(w * 0.31f, h * 0.42f))
                drawCircle(color = Color.White, radius = w * 0.065f, center = androidx.compose.ui.geometry.Offset(w * 0.43f, h * 0.33f))
                drawCircle(color = Color.White, radius = w * 0.065f, center = androidx.compose.ui.geometry.Offset(w * 0.57f, h * 0.33f))
                drawCircle(color = Color.White, radius = w * 0.065f, center = androidx.compose.ui.geometry.Offset(w * 0.69f, h * 0.42f))
            }
        }

        "coolapk" -> {
            // 酷安官方绿标双环
            androidx.compose.foundation.Canvas(modifier = Modifier.size(size)) {
                val w = this.size.width
                val h = this.size.height
                drawCircle(
                    color = Color(0xFF11AB60),
                    radius = w * 0.45f,
                    center = androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.5f)
                )
                val stroke = (w * 0.10f).coerceAtLeast(1.2f)
                drawCircle(
                    color = Color.White,
                    radius = w * 0.16f,
                    center = androidx.compose.ui.geometry.Offset(w * 0.38f, h * 0.5f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke)
                )
                drawCircle(
                    color = Color.White,
                    radius = w * 0.16f,
                    center = androidx.compose.ui.geometry.Offset(w * 0.62f, h * 0.5f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke)
                )
            }
        }

        "weibo" -> {
            // 微博官方红睛徽标
            androidx.compose.foundation.Canvas(modifier = Modifier.size(size)) {
                val w = this.size.width
                val h = this.size.height
                drawCircle(
                    color = Color(0xFFE6162D),
                    radius = w * 0.45f,
                    center = androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.5f)
                )
                drawCircle(
                    color = Color.White,
                    radius = w * 0.22f,
                    center = androidx.compose.ui.geometry.Offset(w * 0.48f, h * 0.54f)
                )
                drawCircle(
                    color = Color(0xFFE6162D),
                    radius = w * 0.10f,
                    center = androidx.compose.ui.geometry.Offset(w * 0.50f, h * 0.54f)
                )
            }
        }

        "xhs" -> {
            // 小红书官方红底方章
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFFFF2442)),
                contentAlignment = Alignment.Center
            ) {
                Text(platformCopy("红", "màu đỏ"), color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }

        "qq" -> {
            // 小黄脸 / QQ 经典黄底笑脸徽标
            androidx.compose.foundation.Canvas(modifier = Modifier.size(size)) {
                val w = this.size.width
                val h = this.size.height
                drawCircle(
                    color = Color(0xFFF59E0B),
                    radius = w * 0.45f,
                    center = androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.5f)
                )
                drawCircle(color = Color(0xFF451A03), radius = w * 0.065f, center = androidx.compose.ui.geometry.Offset(w * 0.36f, h * 0.42f))
                drawCircle(color = Color(0xFF451A03), radius = w * 0.065f, center = androidx.compose.ui.geometry.Offset(w * 0.64f, h * 0.42f))
                drawArc(
                    color = Color(0xFF451A03),
                    startAngle = 20f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(w * 0.30f, h * 0.38f),
                    size = androidx.compose.ui.geometry.Size(w * 0.40f, h * 0.34f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = (w * 0.09f).coerceAtLeast(1.2f), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                )
            }
        }

        else -> {
            val iconUrl = group.iconUrl
            if (!iconUrl.isNullOrBlank()) {
                var imgErr by remember(iconUrl) { mutableStateOf(false) }
                if (!imgErr) {
                    AsyncImage(
                        model = iconUrl,
                        contentDescription = group.labelZh,
                        contentScale = ContentScale.Fit,
                        onError = { imgErr = true },
                        modifier = Modifier.size(size)
                    )
                    return
                }
            }
            val unicode = group.iconUnicode ?: when (group.iconKey) {
                "official_reactions" -> "❤️"
                "smileys" -> "😀"
                "people" -> "👋"
                "animals" -> "🐻"
                "food" -> "🍔"
                "travel" -> "✈️"
                "activities" -> "⚽"
                "objects" -> "💡"
                "symbols" -> "🔣"
                "flags" -> "🏁"
                "memes" -> "🫠"
                else -> "🎭"
            }
            val glyphSize = with(LocalDensity.current) { (size * 0.85f).toSp() }
            val glyphLine = with(LocalDensity.current) { size.toSp() }
            Text(
                text = unicode,
                fontSize = glyphSize,
                lineHeight = glyphLine,
                color = if (selected) palette.inkPrimary else palette.inkSecondary
            )
        }
    }
}

@Composable
internal fun LinDoEmojiGroupTabs(
    groups: List<do_.linux.lindo.core.site.LinuxDoEmojiGroup>,
    selectedIndex: Int,
    fontSize: TextUnit = 12.5.sp,
    onSelect: (Int) -> Unit
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        groups.forEachIndexed { index, group ->
            val selected = index == selectedIndex
            val interactionSource = remember { MutableInteractionSource() }
            val focused by interactionSource.collectIsFocusedAsState()
            Box(
                modifier = Modifier
                    .heightIn(min = 38.dp)
                    .selectable(
                        selected = selected,
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Tab,
                        onClick = { onSelect(index) }
                    )
                    .padding(horizontal = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(bottom = 3.dp)
                ) {
                    EmojiGroupOfficialIcon(
                        group = group,
                        selected = selected,
                        size = 14.5.dp
                    )
                    Text(
                        text = group.labelZh,
                        fontSize = fontSize,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = when {
                            selected -> palette.inkPrimary
                            focused -> palette.brandGold
                            else -> palette.inkSecondary
                        },
                        maxLines = 1,
                        softWrap = false
                    )
                }
                if (selected) {
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .width(14.dp)
                            .height(2.5.dp)
                            .clip(CircleShape)
                            .background(palette.tabIndicatorColor)
                    )
                }
            }
        }
    }
}

@Composable
internal fun GoogleM3FilterPill(
    label: String,
    dotColor: Color?,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val palette = LocalPalette.current
    val selectedColor = dotColor ?: palette.activeChipText
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()

    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .selectable(
                selected = selected,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = onClick
            )
            .padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = when {
                selected -> selectedColor
                focused -> palette.inkPrimary
                else -> palette.inkSecondary
            },
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * 理想型社区（Warm Minimalist Editorial）双模式话题卡片：
 * - 模式 A（精巧卡片模式 `!isCompact`，高度 ~115dp）：
 *   第一行：24dp 头像 + 作者名（长名自动 `...`）+ 暖金 `Lv.x` 徽标 + 时间 + 右侧莫兰迪低饱和版块胶囊
 *   第二行：15.5sp 加粗标题（最多 2 行）+ 12.8sp 单行浅灰摘要预览
 *   第三行：莫兰迪分类胶囊 / `#Tag` 标签 + 右侧线性心形赞数、评论数与阅读量
 * - 模式 B（紧凑列表模式 `isCompact`，高度 ~68dp）：
 *   第一行：莫兰迪版块胶囊 + 14.5sp 单行标题
 *   第二行：16dp 微头像 + 作者名 + `Lv.x` + `#Tag` + 右侧单行互动指标
 */
@Composable
internal fun CommunityTopicItem(
    topic: TopicSummary,
    isSelected: Boolean,
    translatedTitle: String? = null,
    translatedExcerpt: String? = null,
    isCompact: Boolean = false,
    showExcerpt: Boolean = false,
    enableAnimations: Boolean,
    containerBg: Color = LocalPalette.current.cardSurface,
    useElevatedSelection: Boolean = false,
    trailingAction: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    val palette = LocalPalette.current
    val op = topic.originalPoster
    val authorDisplay = op.name?.takeIf { it.isNotBlank() } ?: op.username
    val catDotColor = remember(topic.categoryColorHex) {
        LinuxDoSiteRules.parseHexColor(topic.categoryColorHex)
    }
    val replies = maxOf(0, topic.postsCount - 1).coerceAtLeast(topic.replyCount)
    val rowBgColor = when {
        isSelected && useElevatedSelection -> palette.elevatedCardSurface
        isSelected -> palette.subtleSurface
        else -> containerBg
    }
    val itemInteractionSource = remember { MutableInteractionSource() }
    val pressBackground = Modifier.background(rowBgColor).rowStateLayer(itemInteractionSource)
    val isTopicUnread = rememberTopicUnreadInFeed(topic)
    val isReadDimmed = rememberTopicReadDimmedInFeed(topic)
    val resolvedTitleColor = if (isReadDimmed) {
        palette.inkPrimary.copy(alpha = if (palette.isDark) 0.58f else 0.52f)
    } else {
        palette.inkPrimary
    }
    val solvedGreen = if (palette.isDark) Color(0xFF34D399) else Color(0xFF059669)
    val solvedBadgeBg = solvedGreen.copy(alpha = if (isReadDimmed) 0.65f else 0.92f)
    val hasStatusPrefix = topic.closed || topic.archived
    var showUnreadDotSlot by remember(topic.id) { mutableStateOf(isTopicUnread) }
    if (isTopicUnread && !showUnreadDotSlot) {
        showUnreadDotSlot = true
    }
    val uiMotion = LocalLinDoAnimations.current && !palette.isLightweight
    val topicUnreadDotAlpha = if (showUnreadDotSlot) {
        val animatedAlpha by animateFloatAsState(
            targetValue = if (isTopicUnread) 1f else 0f,
            animationSpec = tween(
                durationMillis = if (uiMotion) 850 else 0,
                easing = FastOutSlowInEasing
            ),
            label = "topicUnreadDotAlpha"
        )
        LaunchedEffect(isTopicUnread, animatedAlpha) {
            if (!isTopicUnread && animatedAlpha <= 0.02f) {
                showUnreadDotSlot = false
            }
        }
        animatedAlpha
    } else {
        0f
    }
    val unreadDotColor = palette.brandGold
    @Composable
    fun TopicStatusLeadingBadges(topPadding: Dp) {
        if (topic.closed || topic.archived) {
            Box(
                modifier = Modifier
                    .padding(top = topPadding)
                    .size(15.dp)
                    .testTag("topic_closed_icon_${topic.id}"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = LinDoIcons.Lock,
                    contentDescription = if (topic.archived) platformCopy("已归档", "Đã lưu trữ") else platformCopy("已关闭", "Đã đóng"),
                    tint = palette.inkTertiary,
                    modifier = Modifier.size(12.5.dp)
                )
            }
        }
    }
    val formattedViews = remember(topic.views) {
        if (topic.views > 0) formatCompactNumber(topic.views) else ""
    }

    val fittedTags = remember(topic.categoryName, topic.tags, isCompact) {
        val maxTags = if (isCompact) 2 else 3
        val maxTotalUnits = if (isCompact) 28 else 36
        val categoryUnits = 2 +
            (if (topic.categoryName.contains("Lv", ignoreCase = true)) 2 else 0) +
            topic.categoryName.sumOf { ch -> if (ch.code > 127) 2 else 1 }
        val result = mutableListOf<String>()
        var usedUnits = categoryUnits
        for (tag in topic.tags) {
            val tagUnits = 3 + tag.sumOf { ch -> if (ch.code > 127) 2 else 1 }
            if (result.isEmpty() || (result.size < maxTags && usedUnits + tagUnits <= maxTotalUnits)) {
                result.add(tag)
                usedUnits += tagUnits
            } else {
                break
            }
        }
        result
    }
    val remainingTagCount = (topic.tags.size - fittedTags.size).coerceAtLeast(0)

    if (isCompact) {
        // 模式 B：紧凑列表模式（Web 端左头像 44dp 独占左侧高度 + 右侧上下两行：首行标题+行内未读蓝点，次行版块图标+锁+版块名 + 带图标标签胶囊 + 右侧回复/时间）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(pressBackground)
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(
                    interactionSource = itemInteractionSource,
                    indication = null,
                    onClick = onClick
                )
                .padding(horizontal = LinDoTokens.PageHorizontalPadding, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SmartAvatar(
                username = op.username,
                avatarTemplate = op.avatarTemplate,
                animatedAvatar = op.animatedAvatar,
                primaryGroupName = op.primaryGroupName,
                flair = null,
                size = 38.dp,
                enableAnimations = false
            )

            Spacer(modifier = Modifier.width(10.dp))

            Column(
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (hasStatusPrefix) {
                        TopicStatusLeadingBadges(topPadding = 0.dp)
                    }
                    TopicTitleText(
                        title = translatedTitle ?: topic.title,
                        fancyTitle = topic.fancyTitle,
                        fontSize = LinDoTokens.CompactHeadline,
                        lineHeight = 21.sp,
                        letterSpacing = if (palette.isDark) 0.14.sp else 0.08.sp,
                        fontWeight = FontWeight.Medium,
                        color = resolvedTitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false).testTag("topic_title_${topic.id}")
                    )
                    if (topic.hasAcceptedAnswer) {
                        Box(
                            modifier = Modifier
                                .size(13.dp)
                                .testTag("topic_solved_icon_${topic.id}")
                                .clip(CircleShape)
                                .background(solvedBadgeBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = LinDoIcons.Check,
                                contentDescription = platformCopy("已解答", "Đã có lời giải"),
                                tint = rowBgColor,
                                modifier = Modifier.size(8.5.dp)
                            )
                        }
                    }
                    if (showUnreadDotSlot) {
                        Box(
                            modifier = Modifier
                                .size(7.5.dp)
                                .graphicsLayer {
                                    alpha = topicUnreadDotAlpha
                                    val s = 0.85f + 0.15f * topicUnreadDotAlpha
                                    scaleX = s
                                    scaleY = s
                                }
                                .clip(CircleShape)
                                .background(unreadDotColor)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LinDoCategoryLabel(
                        name = topic.categoryName,
                        dotColor = catDotColor,
                        dotSize = 13.dp
                    )

                    if (fittedTags.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            fittedTags.forEach { tag ->
                                LinDoTopicTagBadge(tag = tag)
                            }
                            if (remainingTagCount > 0) {
                                Text(
                                    text = LinDoCommonCopy.PLUS_COUNT.format(remainingTagCount),
                                    fontSize = LinDoTokens.Caption,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.inkTertiary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    LinDoStatItem(
                        icon = LinDoIcons.MessageCircle,
                        text = "$replies"
                    )

                    if (topic.lastPostedAt.isNotBlank()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = topic.lastPostedAt,
                            fontSize = LinDoTokens.Meta,
                            color = palette.inkTertiary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
            if (trailingAction != null) {
                Spacer(modifier = Modifier.width(6.dp))
                Box(modifier = Modifier.align(Alignment.CenterVertically)) {
                    trailingAction()
                }
            }
        }
    } else {
        // 模式 A：宽松列表模式（Web 端左头像 46dp 独立左列 + 右侧四层：标题+未读蓝点 -> 版块图标+锁+版块名+带图标标签胶囊 -> 2行摘要 -> 作者·时间 | 互动指标）
        val (titleAnnotated, titleEmojiInline) = rememberTopicTitleInlineParts(
            title = translatedTitle ?: topic.title,
            fancyTitle = topic.fancyTitle,
            extraKey = topic.hasAcceptedAnswer to showUnreadDotSlot
        ) {
            if (topic.hasAcceptedAnswer) {
                append(" ")
                appendInlineContent("solved_check", "✓")
            }
            if (showUnreadDotSlot) {
                append("  ")
                appendInlineContent("unread_dot", "●")
            }
        }
        val hasRelaxedInlineBadges = topic.hasAcceptedAnswer || showUnreadDotSlot || titleEmojiInline.isNotEmpty()
        val titleBadgeInlineContent = remember(unreadDotColor, solvedBadgeBg, rowBgColor, topic.id) {
            mapOf(
                "solved_check" to InlineTextContent(
                    Placeholder(
                        width = 16.sp,
                        height = 16.sp,
                        placeholderVerticalAlign = PlaceholderVerticalAlign.Center
                    )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("topic_solved_icon_${topic.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(13.dp)
                                .clip(CircleShape)
                                .background(solvedBadgeBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = LinDoIcons.Check,
                                contentDescription = platformCopy("已解答", "Đã có lời giải"),
                                tint = rowBgColor,
                                modifier = Modifier.size(8.5.dp)
                            )
                        }
                    }
                },
                "unread_dot" to InlineTextContent(
                    Placeholder(
                        width = 12.sp,
                        height = 12.sp,
                        placeholderVerticalAlign = PlaceholderVerticalAlign.Center
                    )
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.5.dp)
                                .graphicsLayer {
                                    alpha = topicUnreadDotAlpha
                                    val s = 0.85f + 0.15f * topicUnreadDotAlpha
                                    scaleX = s
                                    scaleY = s
                                }
                                .clip(if (palette.isLightweight) RectangleShape else CircleShape)
                                .background(unreadDotColor)
                        )
                    }
                }
            )
        }
        val titleInlineContent = remember(titleBadgeInlineContent, titleEmojiInline) {
            if (titleEmojiInline.isEmpty()) titleBadgeInlineContent else titleBadgeInlineContent + titleEmojiInline
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(pressBackground)
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(
                    interactionSource = itemInteractionSource,
                    indication = null,
                    onClick = onClick
                )
                .padding(horizontal = LinDoTokens.PageHorizontalPadding, vertical = 13.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(modifier = Modifier.padding(top = 2.dp)) {
                SmartAvatar(
                    username = op.username,
                    avatarTemplate = op.avatarTemplate,
                    animatedAvatar = op.animatedAvatar,
                    primaryGroupName = op.primaryGroupName,
                    flair = null,
                    size = 46.dp,
                    enableAnimations = false
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (hasStatusPrefix) {
                        TopicStatusLeadingBadges(topPadding = 4.dp)
                    }
                    if (hasRelaxedInlineBadges) {
                        Text(
                            text = titleAnnotated,
                            inlineContent = titleInlineContent,
                            fontSize = LinDoTokens.Headline,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 24.sp,
                            letterSpacing = if (palette.isDark) 0.14.sp else 0.08.sp,
                            color = resolvedTitleColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).testTag("topic_title_${topic.id}")
                        )
                    } else {
                        TopicTitleText(
                            title = translatedTitle ?: topic.title,
                            fancyTitle = topic.fancyTitle,
                            fontSize = LinDoTokens.Headline,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 24.sp,
                            letterSpacing = if (palette.isDark) 0.14.sp else 0.08.sp,
                            color = resolvedTitleColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).testTag("topic_title_${topic.id}")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LinDoCategoryLabel(
                        name = topic.categoryName,
                        dotColor = catDotColor,
                        dotSize = 13.dp
                    )

                    if (fittedTags.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            fittedTags.forEach { tag ->
                                LinDoTopicTagBadge(tag = tag)
                            }
                            if (remainingTagCount > 0) {
                                Text(
                                    text = LinDoCommonCopy.PLUS_COUNT.format(remainingTagCount),
                                    fontSize = LinDoTokens.Caption,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.inkTertiary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }

                val cleanExcerpt = remember(topic.id, topic.excerpt, translatedExcerpt, showExcerpt) {
                    if (showExcerpt) {
                        (translatedExcerpt ?: topic.excerpt)?.trim()?.takeIf { it.isNotEmpty() }
                    } else {
                        null
                    }
                }
                if (!cleanExcerpt.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = cleanExcerpt,
                        fontSize = 13.8.sp,
                        lineHeight = 19.5.sp,
                        color = palette.inkSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = authorDisplay,
                            fontSize = 12.2.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.inkTertiary,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (topic.lastPostedAt.isNotBlank()) {
                            Text(
                                text = " · ${topic.lastPostedAt}",
                                fontSize = LinDoTokens.Meta,
                                color = palette.inkTertiary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        LinDoStatItem(
                            icon = LinDoIcons.Heart,
                            text = "${topic.likeCount}"
                        )
                        LinDoStatItem(
                            icon = LinDoIcons.MessageCircle,
                            text = "$replies"
                        )
                        if (topic.views > 0) {
                            LinDoStatItem(
                                icon = LinDoIcons.Eye,
                                text = formattedViews
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun formatCompactNumber(value: Int): String {
    return if (value >= 1000) {
        val k = value / 100
        "${k / 10}.${k % 10}k"
    } else {
        value.toString()
    }
}

