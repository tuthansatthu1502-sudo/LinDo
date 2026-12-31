// @contract
// Owned state:    UI-scoped Compose remember/state (CommunityProfileScreen, tiles, badge sheets)
// Inputs/Events:  same package do_.linux.lindo.ui
// Forbidden:      adding business/network policy logic inside UI composables; keep <60KB bytecode per @Composable
// Log tag:        [ui.profile]
// Targeted test:  scripts/fast-verify.sh --compose-only

package do_.linux.lindo.ui.profile
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.*
import do_.linux.lindo.ui.auth.*
import do_.linux.lindo.ui.components.*
import do_.linux.lindo.ui.home.*
import do_.linux.lindo.ui.messages.*
import do_.linux.lindo.ui.navigation.*
import do_.linux.lindo.ui.overlays.*
import do_.linux.lindo.ui.theme.*
import do_.linux.lindo.core.links.NativeFeature
import do_.linux.lindo.core.update.AppUpdateManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.copy.*
import do_.linux.lindo.core.model.GrantedBadge
import do_.linux.lindo.core.model.UserFullProfileSummary
import do_.linux.lindo.core.session.AuthenticatedUserProfile
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.network.SavedAccounts
import do_.linux.lindo.core.compose.*
import do_.linux.lindo.core.diagnostics.LinDoDiagnosticLogger
import do_.linux.lindo.core.badge.UniversalBadgeEngine
import do_.linux.lindo.core.site.LinuxDoSiteRules
import do_.linux.lindo.core.site.AuthorFeedbackSpec
import do_.linux.lindo.ui.components.LinDoIcons
import do_.linux.lindo.ui.components.LocalLinDoNetworkRestoreVersion
import do_.linux.lindo.ui.components.LocalSiteVerificationRestoreVersion
import do_.linux.lindo.ui.components.PostGrantedBadgeIcon
import lindo.composeapp.generated.resources.*
import do_.linux.lindo.ui.components.UniversalBadgeChip
import do_.linux.lindo.ui.components.UserTitleTag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import do_.linux.lindo.ui.composer.WorkbenchCompactInputBox

/**
 * 理想型社区（Warm Minimalist Editorial）「我的」页（对齐参考图 4 + 主题色选择器）：
 * 1. 顶栏：「我的」大标题 + 右侧主题切换图标
 * 2. 紧凑个人身份卡片（无 Linux.do 外圈头像 + 真实等级 + `@username` + 编辑/切换/退出）
 * 3. 顶部 4 项线性图标快捷栏：`我的收藏` | `阅读历史` | `草稿箱` | `我的活动`
 * 4. 暖米金成长激励横幅卡：「每一次分享，都有回响 · 查看等级、徽章与成长记录」
 * 5. 主题色与双模式布局卡片：支持 `官方黑白黄（默认）` / `理想绯红` / `极客海蓝` / `竹林青绿` 一键切换，以及 `精巧卡片 / 紧凑列表` 密度切换
 * 6. 极简双行功能菜单列表：`我的社区`、`关注与粉丝`、`社区积分`、`订阅与权益`、`生态服务`、`创作与管理`、`关于 Lindo`
 */
@Composable
internal fun CommunityProfileScreen(
    isDarkTheme: Boolean,
    wideSplitEnabled: Boolean = true,
    showWideLayoutOption: Boolean = false,
    onToggleWideSplit: () -> Unit = {},
    themeOption: BrandThemeOption = BrandThemeOption.WARM_ORANGE,
    themeStyle: LinDoVisualStyle = LinDoVisualStyle.STANDARD,
    isCompactFeed: Boolean = true,
    defaultSearchExpanded: Boolean = true,
    fontScale: Float,
    enableAnimations: Boolean,
    isAuthorized: Boolean,
    currentUser: AuthenticatedUserProfile?,
    fullProfile: UserFullProfileSummary?,
    earnedBadges: List<GrantedBadge> = emptyList(),
    isLoadingProfile: Boolean = false,
    isLoadingBadges: Boolean = false,
    onAutoRefreshProfile: () -> Unit,
    onSelectThemeOption: (BrandThemeOption) -> Unit = {},
    onSelectThemeStyle: (LinDoVisualStyle) -> Unit = {},
    onOpenAppIcon: (() -> Unit)? = null,
    onToggleCompactFeed: () -> Unit = {},
    onDefaultSearchExpandedChange: (Boolean) -> Unit = {},
    onToggleDark: () -> Unit,
    onChangeFontScale: (Float) -> Unit,
    onToggleAnimations: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenMyTopics: () -> Unit = {},
    onOpenActivities: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenReadHistory: () -> Unit = {},
    onOpenCloudDrafts: () -> Unit = {},
    onOpenPrivateMessages: () -> Unit,
    onOpenFollowSheet: () -> Unit = {},
    onOpenAboutSheet: () -> Unit = {},
    onOpenDebugDiagnostics: () -> Unit = {},
    onInspectBadge: (GrantedBadge) -> Unit,
    onOpenBadgesCenter: () -> Unit = {},
    onOpenAuthSheet: () -> Unit,
    onGenerateQrLogin: () -> Unit = {},
    onScanQrLogin: () -> Unit = {},
    onTriggerManualSiteVerify: (() -> Unit)? = null,
    lastSiteVerifiedAtMs: Long? = null,
    onOpenWebUrl: (String) -> Unit = {},
    onOpenPinnedTopics: () -> Unit = {},
    onOpenFeedbackTopic: () -> Unit = { onOpenWebUrl("https://linux.do/t/topic/$LINDO_FEEDBACK_TOPIC_ID") },
    onMessageAuthor: () -> Unit = onOpenPrivateMessages,
    onRequestLogin: () -> Unit,
    onRequestGuestLogin: (String, String) -> Unit = { _, _ -> onRequestLogin() },
    onLogout: () -> Unit,
    activeSettingsGroup: String? = null,
    onSelectSettingsGroup: ((String?) -> Unit)? = null,
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState()
) {
    val palette = LocalPalette.current
    var localSettingsGroup by remember { mutableStateOf<String?>(null) }
    val selectedSettingsGroupKey = if (onSelectSettingsGroup != null) activeSettingsGroup else localSettingsGroup
    val setSelectedSettingsGroupKey: (String?) -> Unit = { next ->
        if (onSelectSettingsGroup != null) onSelectSettingsGroup(next) else localSettingsGroup = next
    }

    val networkRestoreVersion = do_.linux.lindo.ui.components.LocalLinDoNetworkRestoreVersion.current
    val siteVerificationRestoreVersion = do_.linux.lindo.ui.components.LocalSiteVerificationRestoreVersion.current
    // 进入个人中心按冷却节流拉取个人资料与徽章；若此前受网络波动或过盾拦截为空，在网络恢复或验证通过后自动重试
    LaunchedEffect(
        isAuthorized,
        currentUser?.username,
        networkRestoreVersion,
        siteVerificationRestoreVersion
    ) {
        if (isAuthorized) {
            onAutoRefreshProfile()
        }
    }

    val displayUsername = fullProfile?.username?.takeIf { it.isNotBlank() }
        ?: currentUser?.username?.takeIf { it.isNotBlank() && it != "linuxdo_user" }
        ?: ""
    val displayName = LinuxDoSiteRules.sanitizeNullableJsonText(fullProfile?.displayName)
        ?: LinuxDoSiteRules.sanitizeNullableJsonText(currentUser?.displayName)
        ?: displayUsername.ifBlank { LinDoMessagesCopy.SYNCING_PROFILE.text }
    val avatarUrl = fullProfile?.avatarTemplate?.takeIf { it.isNotBlank() }
        ?: currentUser?.avatarTemplate
    val trustLevel = fullProfile?.trustLevel ?: currentUser?.trustLevel
    val userTitle = LinuxDoSiteRules.sanitizeNullableJsonText(fullProfile?.title)
        ?: LinuxDoSiteRules.sanitizeNullableJsonText(currentUser?.userTitle)
    fun promptGuest(scenario: GuestGateScenario) =
        onRequestGuestLogin(scenario.titleCopy.text, scenario.subtitleCopy.text)

    var profileHeaderHeightPx by remember { mutableIntStateOf(0) }
    val profileDensity = LocalDensity.current
    val profileStatusTopInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val profileTopClearance = if (profileHeaderHeightPx > 0) {
        with(profileDensity) { profileHeaderHeightPx.toDp() }
    } else {
        profileStatusTopInset + LinDoTokens.PageHeaderHeight
    }
    @Composable
    fun renderProfileHeader(
        modifier: Modifier = Modifier,
        transparentBackground: Boolean = false
    ) {
        LinDoPageHeader(
            title = LinDoFeedCopy.TAB_PROFILE.text,
            modifier = modifier,
            transparentBackground = transparentBackground
        ) {
            TranslationLanguagePicker()
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable(onClick = onToggleDark),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isDarkTheme) LinDoIcons.Sun else LinDoIcons.Moon,
                    contentDescription = if (isDarkTheme) {
                        LinDoMessagesCopy.SWITCH_LIGHT_SHORT_DESC.text
                    } else {
                        LinDoMessagesCopy.SWITCH_DARK_SHORT_DESC.text
                    },
                    modifier = Modifier.size(LinDoTokens.IconL),
                    tint = palette.inkPrimary
                )
            }
        }
    }

    val activeGroup = ProfileSettingsGroup.fromKey(selectedSettingsGroupKey)
    val uiMotion = LocalLinDoAnimations.current && !palette.isLightweight
    AnimatedContent(
        targetState = activeGroup,
        transitionSpec = { profileL1L2TransitionSpec(uiMotion, initialState, targetState) },
        modifier = Modifier.fillMaxSize().background(palette.cardSurface),
        label = "profile_l1_l2_transition"
    ) { group ->
        if (group != null) {
            val accountSummary = if (isAuthorized) {
                currentUser?.username?.let { "@$it" }.orEmpty()
            } else if (SavedAccounts.accounts.isNotEmpty()) {
                platformCopy("已保存 ${SavedAccounts.accounts.size} 个账号", "Đã lưu ${SavedAccounts.accounts.size} tài khoản")
            } else {
                platformCopy("未登录", "Chưa đăng nhập")
            }
            ProfileSettingsSubPage(
                group = group,
                isDarkTheme = isDarkTheme,
                wideSplitEnabled = wideSplitEnabled,
                showWideLayoutOption = showWideLayoutOption,
                onToggleWideSplit = onToggleWideSplit,
                themeOption = themeOption,
                themeStyle = themeStyle,
                isCompactFeed = isCompactFeed,
                fontScale = fontScale,
                enableAnimations = enableAnimations,
                isAuthorized = isAuthorized,
                currentUser = currentUser,
                fullProfile = fullProfile,
                accountSummary = accountSummary,
                onSelectThemeOption = onSelectThemeOption,
                onSelectThemeStyle = onSelectThemeStyle,
                onOpenAppIcon = onOpenAppIcon,
                onToggleCompactFeed = onToggleCompactFeed,
                onChangeFontScale = onChangeFontScale,
                onToggleAnimations = onToggleAnimations,
                onOpenFollowSheet = onOpenFollowSheet,
                onOpenAuthSheet = onOpenAuthSheet,
                onGenerateQrLogin = onGenerateQrLogin,
                onScanQrLogin = onScanQrLogin,
                onOpenPrivateMessages = onOpenPrivateMessages,
                onOpenWebUrl = onOpenWebUrl,
                onOpenFeedbackTopic = onOpenFeedbackTopic,
                onMessageAuthor = onMessageAuthor,
                onOpenDebugDiagnostics = onOpenDebugDiagnostics,
                onOpenAboutSheet = onOpenAboutSheet,
                onPromptGuest = ::promptGuest,
                onBack = { setSelectedSettingsGroupKey(null) }
            )
        } else {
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
                val wideSidePad = ((maxWidth - 768.dp) / 2f).coerceAtLeast(0.dp)
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(palette.cardSurface),
                    contentPadding = PaddingValues(
                        start = wideSidePad,
                        end = wideSidePad,
                        top = profileTopClearance,
                        bottom = 128.dp
                    )
                ) {
            // 1. 个人信息与顶部 4 项线性图标快捷栏（统一 16dp 左右基准线）
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.cardSurface)
                        .padding(
                            start = LinDoTokens.PageHorizontalPadding,
                            end = LinDoTokens.PageHorizontalPadding,
                            top = 24.dp,
                            bottom = 22.dp
                        )
                ) {
                    if (isAuthorized) PendingBrowserSessionNotice(onOpenAuthSheet)
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val fontScale = LocalDensity.current.fontScale
                        val shortcutWidth = 420.dp * fontScale
                        val inlineShortcuts = isAuthorized && maxWidth >= 660.dp * fontScale
                        val stackShortcutLabels = !inlineShortcuts && maxWidth < 432.dp * fontScale
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            maxItemsInEachRow = if (inlineShortcuts) 2 else 1,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                            itemVerticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isAuthorized) {
                                    GoogleAccountRingAvatar(
                                        letter = displayName.ifBlank { "L" },
                                        username = displayUsername.ifBlank { displayName.ifBlank { "L" } },
                                        avatarUrl = avatarUrl,
                                        animatedAvatar = fullProfile?.animatedAvatar ?: currentUser?.animatedAvatar,
                                        primaryGroupName = fullProfile?.primaryGroupName,
                                        flair = fullProfile?.flair,
                                        avatarSize = 52.dp
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(CircleShape)
                                            .background(palette.subtleSurface)
                                            .border(0.5.dp, palette.hairline, CircleShape)
                                            .clickable {
                                                onRequestGuestLogin(
                                                    LinDoAuthCopy.GUEST_DEFAULT_TITLE.text,
                                                    LinDoAuthCopy.GUEST_PROFILE_WELCOME_SUBTITLE.text
                                                )
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = LinDoIcons.User,
                                            contentDescription = LinDoMessagesCopy.GUEST_DISPLAY_NAME.text,
                                            modifier = Modifier.size(22.dp),
                                            tint = palette.inkSecondary
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(14.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    if (isAuthorized) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = displayName,
                                                fontSize = 18.sp,
                                                lineHeight = 22.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = palette.inkPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (trustLevel != null) {
                                                Text(
                                                    text = "Lv.$trustLevel",
                                                    fontSize = 11.sp,
                                                    lineHeight = 15.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = palette.activeChipText,
                                                    maxLines = 1,
                                                    modifier = Modifier
                                                        .background(palette.activeChipBg, CircleShape)
                                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                                        .semantics {
                                                            contentDescription = DiscourseTrustLevel.displayLabel(trustLevel)
                                                        }
                                                )
                                            }
                                        }

                                        if (displayUsername.isNotBlank() || userTitle != null) {
                                            Spacer(Modifier.height(6.dp))
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                                itemVerticalAlignment = Alignment.CenterVertically
                                            ) {
                                                if (displayUsername.isNotBlank()) {
                                                    Text(
                                                        text = LinDoCommonCopy.AT_USERNAME.format(displayUsername),
                                                        fontSize = LinDoTokens.Meta,
                                                        lineHeight = 16.sp,
                                                        color = palette.inkSecondary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                if (userTitle != null) UserTitleTag(title = userTitle)
                                            }
                                        }
                                    } else {
                                        Text(
                                            text = LinDoMessagesCopy.GUEST_DISPLAY_NAME.text,
                                            fontSize = 18.sp,
                                            lineHeight = 22.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.inkPrimary,
                                            maxLines = 1
                                        )
                                        Spacer(modifier = Modifier.height(5.dp))
                                        Text(
                                            text = LinDoMessagesCopy.GUEST_SYNC_HINT.text,
                                            fontSize = LinDoTokens.Meta,
                                            lineHeight = 15.sp,
                                            color = palette.inkSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                if (!isAuthorized) {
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
                            }

                            val topActions = listOf(
                                Triple(platformCopy("我的帖子", "Bài viết của tôi"), LinDoIcons.BookOpen) {
                                    if (isAuthorized) onOpenMyTopics()
                                    else promptGuest(GuestGateScenario.ACTIVITIES)
                                },
                                Triple(LinDoMessagesCopy.QUICK_BOOKMARKS.text, LinDoIcons.Bookmark) {
                                    if (isAuthorized) onOpenBookmarks()
                                    else promptGuest(GuestGateScenario.BOOKMARKS_CENTER)
                                },
                                Triple(LinDoMessagesCopy.QUICK_HISTORY.text, LinDoIcons.HistoryClock) {
                                    if (isAuthorized) onOpenReadHistory()
                                    else promptGuest(GuestGateScenario.READ_HISTORY)
                                },
                                Triple(LinDoMessagesCopy.QUICK_DRAFTS.text, LinDoIcons.FileText) {
                                    if (isAuthorized) onOpenCloudDrafts()
                                    else promptGuest(GuestGateScenario.CLOUD_DRAFTS)
                                },
                                Triple(LinDoMessagesCopy.QUICK_ACTIVITY.text, LinDoIcons.Calendar) {
                                    if (isAuthorized) onOpenActivities()
                                    else promptGuest(GuestGateScenario.ACTIVITIES)
                                }
                            )

                            Row(
                                modifier = (if (inlineShortcuts) Modifier.width(shortcutWidth) else Modifier.fillMaxWidth())
                                    .background(palette.subtleSurface, LinDoTokens.ShapeM)
                                    .padding(6.dp)
                            ) {
                                topActions.forEach { (label, iconVec, action) ->
                                    val itemWeight = if (!stackShortcutLabels && label.length >= 4) 1.22f else 1f
                                    val target = Modifier
                                        .weight(itemWeight)
                                        .heightIn(min = 56.dp)
                                        .clip(LinDoTokens.ShapeS)
                                        .clickable(role = Role.Button, onClick = action)
                                        .padding(vertical = 8.dp)
                                    val content: @Composable () -> Unit = {
                                        Icon(iconVec, null, Modifier.size(18.dp), tint = palette.inkPrimary)
                                        Text(
                                            text = label,
                                            fontSize = if (stackShortcutLabels) 12.sp else 12.8.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = palette.inkSecondary,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (stackShortcutLabels) {
                                        Column(
                                            target,
                                            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) { content() }
                                    } else {
                                        Row(
                                            target,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) { content() }
                                    }
                                }
                            }
                        }
                    }

                    if (isAuthorized) {
                        Spacer(modifier = Modifier.height(14.dp))
                        ProfileAssetQuickRow(
                            onOpenConnect = { onOpenWebUrl(PROFILE_CONNECT_URL) },
                            onOpenCredit = { onOpenWebUrl(PROFILE_CREDIT_URL) },
                            onOpenCdk = { onOpenWebUrl(PROFILE_CDK_URL) },
                            connectLabel = resolveConnectQuickChipLabel(trustLevel)
                        )
                    } else {
                        Spacer(modifier = Modifier.height(14.dp))
                        ProfileAssetQuickRow(
                            onOpenConnect = { promptGuest(GuestGateScenario.CONNECT) },
                            onOpenCredit = {
                                onRequestGuestLogin(platformCopy("登录后查看 Credit 积分", "Đăng nhập để xem điểm Credit"), platformCopy("登录 LINUX DO 账号后可访问 Credit 积分中心", "Đăng nhập tài khoản LINUX DO để truy cập trung tâm điểm Credit"))
                            },
                            onOpenCdk = {
                                onRequestGuestLogin(platformCopy("登录后访问 CDK 分发", "Đăng nhập để truy cập phân phát CDK"), platformCopy("登录 LINUX DO 账号后可发布与领取社区福利", "Đăng nhập tài khoản LINUX DO để đăng và nhận phúc lợi cộng đồng"))
                            }
                        )
                    }

                    if (isAuthorized) {
                        Spacer(modifier = Modifier.height(16.dp))
                        val cachedBadges = remember(displayUsername, earnedBadges, fullProfile?.badges) {
                            earnedBadges
                                .ifEmpty {
                                    if (displayUsername.isNotBlank()) {
                                        LinuxDoRepository.getCachedUserBadges(displayUsername).orEmpty()
                                    } else {
                                        emptyList()
                                    }
                                }
                                .ifEmpty { fullProfile?.badges.orEmpty() }
                        }
                        if ((isLoadingProfile || isLoadingBadges) && cachedBadges.isEmpty()) {
                            ProfileBadgesTwoRowSkeleton()
                        } else {
                            val totalBadges = (fullProfile?.badgeCount ?: 0)
                                .coerceAtLeast(cachedBadges.distinctBy { it.id }.size)
                            ProfileBadgesTwoRowWall(
                                badges = cachedBadges,
                                totalCount = totalBadges,
                                onInspectBadge = onInspectBadge,
                                onOpenBadgesCenter = onOpenBadgesCenter
                            )
                        }
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
            }

            // LD-193: 5 canonical top-level setting group entries pushing dedicated secondary pages
            item(key = "settings_group_entries") {
                val logoutTint = if (palette.isDark) Color(0xFFD97979) else Color(0xFFC45B5B)

                Column(Modifier.fillMaxWidth().background(palette.cardSurface)) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    SettingsGroupEntryRow(
                        groupKey = ProfileSettingsGroup.APPEARANCE.key,
                        icon = LinDoIcons.Palette,
                        title = ProfileSettingsGroup.APPEARANCE.title,
                        onClick = { setSelectedSettingsGroupKey(ProfileSettingsGroup.APPEARANCE.key) }
                    )
                    SettingsGroupEntryRow(
                        groupKey = ProfileSettingsGroup.READING.key,
                        icon = LinDoIcons.BookOpen,
                        title = ProfileSettingsGroup.READING.title,
                        onClick = { setSelectedSettingsGroupKey(ProfileSettingsGroup.READING.key) }
                    )
                    SettingsGroupEntryRow(
                        groupKey = ProfileSettingsGroup.NAVIGATION.key,
                        icon = LinDoIcons.Compass,
                        title = ProfileSettingsGroup.NAVIGATION.title,
                        onClick = { setSelectedSettingsGroupKey(ProfileSettingsGroup.NAVIGATION.key) }
                    )
                    SettingsGroupEntryRow(
                        groupKey = ProfileSettingsGroup.ACCOUNT.key,
                        icon = LinDoIcons.User,
                        title = ProfileSettingsGroup.ACCOUNT.title,
                        onClick = { setSelectedSettingsGroupKey(ProfileSettingsGroup.ACCOUNT.key) }
                    )
                    SettingsGroupEntryRow(
                        groupKey = ProfileSettingsGroup.NETWORK.key,
                        icon = LinDoIcons.Sliders,
                        title = ProfileSettingsGroup.NETWORK.title,
                        showDivider = isAuthorized,
                        onClick = { setSelectedSettingsGroupKey(ProfileSettingsGroup.NETWORK.key) }
                    )
                    if (isAuthorized) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .testTag("profile_logout_row")
                                .background(palette.cardSurface)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .rowClickable(role = Role.Button, onClickLabel = LinDoAuthCopy.LOGOUT_CURRENT_ACCOUNT.text) {
                                    onLogout()
                                }
                                .padding(horizontal = LinDoTokens.PageHorizontalPadding, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = LinDoIcons.LogOut,
                                contentDescription = LinDoAuthCopy.LOGOUT.text,
                                modifier = Modifier.size(20.dp),
                                tint = logoutTint
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Text(
                                text = LinDoAuthCopy.LOGOUT_CURRENT_ACCOUNT.text,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = logoutTint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
                }
            }


                }
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .onSizeChanged { profileHeaderHeightPx = it.height }
                .frostedTopBarGlass(palette)
                .windowInsetsPadding(WindowInsets.statusBars)
        ) {
            renderProfileHeader(transparentBackground = true)
        }
            }
        }
    }
}

@Composable
private fun ProfileBadgesAllPill(
    totalCount: Int,
    onOpenBadgesCenter: () -> Unit,
    testTagName: String? = "profile_badges_all_btn"
) {
    val palette = LocalPalette.current
    val pillShape = if (palette.isLightweight) androidx.compose.ui.graphics.RectangleShape else RoundedCornerShape(6.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .let { base -> if (testTagName != null) base.testTag(testTagName) else base }
            .clip(pillShape)
            .background(palette.subtleSurface)
            .border(0.5.dp, palette.hairline, pillShape)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(role = Role.Button, onClickLabel = platformCopy("查看全部徽章", "Xem tất cả huy hiệu")) { onOpenBadgesCenter() }
            .padding(horizontal = 8.dp, vertical = 5.dp)
    ) {
        Text(
            text = if (totalCount > 0) LinDoMessagesCopy.ALL_BADGES_COUNT.format(totalCount) else platformCopy("徽章", "Huy hiệu"),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.inkSecondary,
            maxLines = 1
        )
        Spacer(modifier = Modifier.width(2.dp))
        Icon(
            imageVector = LinDoIcons.ChevronRight,
            contentDescription = null,
            modifier = Modifier.size(12.dp),
            tint = palette.inkTertiary
        )
    }
}

@Composable
internal fun ProfileBadgesTwoRowWall(
    badges: List<GrantedBadge>,
    totalCount: Int,
    onInspectBadge: (GrantedBadge) -> Unit,
    onOpenBadgesCenter: () -> Unit
) {
    val palette = LocalPalette.current
    val scrollState = rememberScrollState()
    val isOverflowing by remember(scrollState) {
        derivedStateOf { scrollState.maxValue in 1 until Int.MAX_VALUE }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("profile_badges_two_row")
    ) {
        val viewportWidthPx = constraints.maxWidth
        Box(modifier = Modifier.fillMaxWidth()) {
            Layout(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(scrollState),
                content = {
                    badges.forEach { badge ->
                        UniversalBadgeChip(
                            badge = badge,
                            compact = true,
                            onClick = onInspectBadge
                        )
                    }
                    ProfileBadgesAllPill(
                        totalCount = totalCount,
                        onOpenBadgesCenter = onOpenBadgesCenter,
                        testTagName = if (isOverflowing) null else "profile_badges_all_btn"
                    )
                }
            ) { measurables, layoutConstraints ->
                if (measurables.isEmpty()) {
                    return@Layout layout(0, 0) {}
                }
                val hGap = 6.dp.roundToPx()
                val vGap = 8.dp.roundToPx()
                val dockClearancePad = 8.dp.roundToPx()
                val maxItemWidth = viewportWidthPx.coerceAtLeast(1)
                val childConstraints = layoutConstraints.copy(
                    minWidth = 0,
                    maxWidth = maxItemWidth,
                    minHeight = 0
                )
                val totalPlaceable = measurables.last().measure(childConstraints)
                val badgePlaceables = measurables.dropLast(1).map { it.measure(childConstraints) }

                // 1. Check whether all badges + total pill fit statically in <= 2 rows within viewportWidthPx.
                val staticRow0 = mutableListOf<Placeable>()
                val staticRow1 = mutableListOf<Placeable>()
                var sRow0W = 0
                var sRow1W = 0
                var sIdx = 0
                while (sIdx < badgePlaceables.size) {
                    val p = badgePlaceables[sIdx]
                    val nextW = if (staticRow0.isEmpty()) p.width else sRow0W + hGap + p.width
                    if (staticRow0.isEmpty() || nextW <= viewportWidthPx) {
                        staticRow0.add(p)
                        sRow0W = nextW
                        sIdx++
                    } else {
                        break
                    }
                }
                var allFitStatic = false
                if (sIdx >= badgePlaceables.size) {
                    val withTotal = if (staticRow0.isEmpty()) totalPlaceable.width else sRow0W + hGap + totalPlaceable.width
                    if (withTotal <= viewportWidthPx) {
                        staticRow0.add(totalPlaceable)
                        sRow0W = withTotal
                    } else {
                        staticRow1.add(totalPlaceable)
                        sRow1W = totalPlaceable.width
                    }
                    allFitStatic = true
                } else {
                    while (sIdx < badgePlaceables.size) {
                        val p = badgePlaceables[sIdx]
                        val nextW = if (staticRow1.isEmpty()) p.width else sRow1W + hGap + p.width
                        if (nextW + hGap + totalPlaceable.width <= viewportWidthPx) {
                            staticRow1.add(p)
                            sRow1W = nextW
                            sIdx++
                        } else {
                            break
                        }
                    }
                    if (sIdx >= badgePlaceables.size) {
                        staticRow1.add(totalPlaceable)
                        sRow1W = if (staticRow1.size == 1) totalPlaceable.width else sRow1W + hGap + totalPlaceable.width
                        allFitStatic = true
                    }
                }

                val row0: List<Placeable>
                val row1: List<Placeable>
                val row0Width: Int
                val row1Width: Int

                if (allFitStatic) {
                    row0 = staticRow0
                    row1 = staticRow1
                    row0Width = sRow0W
                    row1Width = sRow1W
                } else {
                    // Overflow mode: pack ALL earned badges across 2 balanced rows while reserving trailing
                    // clearance on Row 1 for the docked `[全部 N 枚 >]` pill at bottom-right.
                    val fullRow0 = mutableListOf<Placeable>()
                    val fullRow1 = mutableListOf<Placeable>()
                    var pRow0W = 0
                    var pRow1W = 0
                    var idx = 0

                    while (idx < badgePlaceables.size) {
                        val p = badgePlaceables[idx]
                        pRow0W = if (fullRow0.isEmpty()) p.width else pRow0W + hGap + p.width
                        fullRow0.add(p)
                        idx++
                        if (pRow0W > viewportWidthPx) break
                    }

                    while (idx < badgePlaceables.size) {
                        val p = badgePlaceables[idx]
                        pRow1W = if (fullRow1.isEmpty()) p.width else pRow1W + hGap + p.width
                        fullRow1.add(p)
                        idx++
                        if (pRow1W + hGap + totalPlaceable.width > viewportWidthPx) break
                    }

                    while (idx < badgePlaceables.size) {
                        val p = badgePlaceables[idx]
                        if (pRow0W <= pRow1W + hGap + totalPlaceable.width) {
                            pRow0W = if (fullRow0.isEmpty()) p.width else pRow0W + hGap + p.width
                            fullRow0.add(p)
                        } else {
                            pRow1W = if (fullRow1.isEmpty()) p.width else pRow1W + hGap + p.width
                            fullRow1.add(p)
                        }
                        idx++
                    }

                    row0 = fullRow0
                    row1 = fullRow1
                    row0Width = pRow0W
                    row1Width = pRow1W + totalPlaceable.width + dockClearancePad
                }

                val row0Height = row0.maxOfOrNull { it.height } ?: totalPlaceable.height
                val row1Height = if (row1.isEmpty()) 0 else maxOf(row1.maxOf { it.height }, totalPlaceable.height)
                val totalHeight = if (row1.isEmpty()) row0Height else row0Height + vGap + row1Height
                val contentWidth = if (allFitStatic) {
                    viewportWidthPx
                } else {
                    maxOf(viewportWidthPx + 1, row0Width, row1Width)
                }

                layout(contentWidth, totalHeight) {
                    var x = 0
                    row0.forEach { p ->
                        p.placeRelative(x, (row0Height - p.height) / 2)
                        x += p.width + hGap
                    }
                    if (row1.isNotEmpty()) {
                        var x1 = 0
                        val y1 = row0Height + vGap
                        row1.forEach { p ->
                            p.placeRelative(x1, y1 + (row1Height - p.height) / 2)
                            x1 += p.width + hGap
                        }
                    }
                }
            }

            val showLeftFade by remember(scrollState) {
                derivedStateOf { scrollState.value > 2 }
            }
            val showRightFade by remember(scrollState) {
                derivedStateOf {
                    scrollState.maxValue in 1 until Int.MAX_VALUE &&
                        scrollState.value < scrollState.maxValue - 2
                }
            }
            val fadeTransparent = palette.cardSurface.copy(alpha = 0f)
            if (isOverflowing) {
                Row(
                    modifier = Modifier.align(Alignment.BottomEnd),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (showRightFade) {
                        Box(
                            modifier = Modifier
                                .width(28.dp)
                                .height(30.dp)
                                .background(
                                    Brush.horizontalGradient(
                                        0f to fadeTransparent,
                                        0.62f to palette.cardSurface.copy(alpha = 0.84f),
                                        1f to palette.cardSurface
                                    )
                                )
                        )
                    }
                    Box(
                        modifier = Modifier
                            .background(palette.cardSurface)
                            .padding(start = 4.dp)
                    ) {
                        ProfileBadgesAllPill(
                            totalCount = totalCount,
                            onOpenBadgesCenter = onOpenBadgesCenter,
                            testTagName = "profile_badges_all_btn"
                        )
                    }
                }
            }
            if (showLeftFade || showRightFade) {
                Box(modifier = Modifier.matchParentSize()) {
                    if (showLeftFade) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .fillMaxHeight()
                                .width(22.dp)
                                .background(
                                    Brush.horizontalGradient(
                                        0f to palette.cardSurface,
                                        0.5f to palette.cardSurface.copy(alpha = 0.72f),
                                        1f to fadeTransparent
                                    )
                                )
                        )
                    }
                    if (showRightFade) {
                        Box(
                            modifier = Modifier
                                .align(if (isOverflowing) Alignment.TopEnd else Alignment.CenterEnd)
                                .let { m -> if (isOverflowing) m.height(30.dp) else m.fillMaxHeight() }
                                .width(36.dp)
                                .testTag("profile_badges_right_fade")
                                .background(
                                    Brush.horizontalGradient(
                                        0f to fadeTransparent,
                                        0.58f to palette.cardSurface.copy(alpha = 0.78f),
                                        1f to palette.cardSurface
                                    )
                                )
                        )
                    }
                }
            }
        }
    }
}

private val PROFILE_BADGE_SKELETON_ROW0_DP = listOf(48, 42, 86, 54, 46)
private val PROFILE_BADGE_SKELETON_ROW1_DP = listOf(42, 36, 56, 66, 48)

@Composable
internal fun ProfileBadgesTwoRowSkeleton() {
    val palette = LocalPalette.current
    val pillShape = if (palette.isLightweight) androidx.compose.ui.graphics.RectangleShape else RoundedCornerShape(6.dp)
    // Two-Tier Motion (AGENTS.md §6): skeletons are functional loading animations and MUST animate by default
    // whenever OS motion is allowed and theme is not lightweight (never gated on `enableAnimations`).
    val animateShimmer = !palette.isLightweight && do_.linux.lindo.ui.LocalLinDoAnimations.current
    val transition = if (animateShimmer) rememberInfiniteTransition(label = "profileBadgeSkeleton") else null
    val shimmerAlpha = if (transition != null) {
        val alpha by transition.animateFloat(
            initialValue = 0.09f,
            targetValue = 0.19f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850),
                repeatMode = RepeatMode.Reverse
            ),
            label = "profileBadgeSkeletonAlpha"
        )
        alpha
    } else {
        0.11f
    }
    val sweepProgress = if (transition != null) {
        val sweep by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1350, easing = androidx.compose.animation.core.LinearEasing)
            ),
            label = "profileBadgeSkeletonSweep"
        )
        sweep
    } else {
        -1f
    }
    val barTint = palette.inkPrimary.copy(alpha = shimmerAlpha)
    val dotTint = palette.inkPrimary.copy(alpha = (shimmerAlpha + 0.03f).coerceAtMost(0.24f))
    val sweepPeak = if (palette.isDark) Color.White.copy(alpha = 0.09f) else Color.White.copy(alpha = 0.55f)

    @Composable
    fun SkeletonPill(barWidth: Dp) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(pillShape)
                .background(color = palette.cardSurface, shape = pillShape)
                .border(width = 0.6.dp, color = palette.hairline, shape = pillShape)
                .padding(horizontal = 7.dp, vertical = 5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(13.dp)
                    .clip(CircleShape)
                    .background(dotTint)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .width(barWidth)
                    .height(10.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(barTint)
            )
            // Invisible single-line strut keeps exact font-scaled line height identical to UniversalBadgeChip(compact = true).
            Text(
                text = " ",
                fontSize = 11.sp,
                color = Color.Transparent,
                maxLines = 1,
                modifier = Modifier.width(0.dp)
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clipToBounds()
            .testTag("profile_badges_skeleton")
            .semantics { contentDescription = platformCopy("正在加载徽章", "Đang tải huy hiệu") }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (animateShimmer && sweepProgress >= 0f) {
                        Modifier.drawWithContent {
                            drawContent()
                            val bandW = (size.width * 0.45f).coerceAtLeast(1f)
                            val left = (size.width + bandW) * sweepProgress - bandW
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(sweepPeak.copy(alpha = 0f), sweepPeak, sweepPeak.copy(alpha = 0f)),
                                    startX = left,
                                    endX = left + bandW
                                )
                            )
                        }
                    } else {
                        Modifier
                    }
                ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PROFILE_BADGE_SKELETON_ROW0_DP.forEach { w -> SkeletonPill(w.dp) }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PROFILE_BADGE_SKELETON_ROW1_DP.forEach { w -> SkeletonPill(w.dp) }
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .matchParentSize()
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(36.dp)
                    .background(
                        Brush.horizontalGradient(
                            0f to palette.cardSurface.copy(alpha = 0f),
                            0.58f to palette.cardSurface.copy(alpha = 0.78f),
                            1f to palette.cardSurface
                        )
                    )
            )
        }
    }
}

private fun profileL1L2TransitionSpec(
    uiMotion: Boolean,
    initialState: ProfileSettingsGroup?,
    targetState: ProfileSettingsGroup?
): ContentTransform {
    if (!uiMotion) {
        return EnterTransition.None togetherWith ExitTransition.None
    }
    val ease = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    return if (targetState != null && initialState == null) {
        (slideInHorizontally(animationSpec = tween(210, easing = ease)) { w -> (w * 0.14f).toInt() } +
            fadeIn(animationSpec = tween(180))) togetherWith
            (slideOutHorizontally(animationSpec = tween(190, easing = ease)) { w -> -(w * 0.06f).toInt() } +
                fadeOut(animationSpec = tween(140)))
    } else {
        (slideInHorizontally(animationSpec = tween(195, easing = ease)) { w -> -(w * 0.10f).toInt() } +
            fadeIn(animationSpec = tween(170))) togetherWith
            (slideOutHorizontally(animationSpec = tween(185, easing = ease)) { w -> (w * 0.14f).toInt() } +
                fadeOut(animationSpec = tween(140)))
    }
}

@Composable
internal fun ProfileQuickEntryTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    highlightBadge: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val palette = LocalPalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(palette.cardSurface)
            .border(0.5.dp, palette.hairline, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 11.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                modifier = Modifier.size(18.dp),
                tint = if (highlightBadge) palette.brandGold else palette.inkPrimary
            )
            Spacer(modifier = Modifier.weight(1f))
            Icon(
                imageVector = LinDoIcons.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = palette.inkTertiary
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = palette.inkPrimary,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(1.dp))
        Text(
            text = subtitle,
            fontSize = 11.sp,
            color = if (highlightBadge) palette.onSuccessContainer else palette.inkTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun GoogleSegmentedSwitchTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    shape: RoundedCornerShape,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.cardSurface)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = palette.accent
        )

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.inkPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = palette.inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = palette.accent,
                checkedBorderColor = Color.Transparent,
                uncheckedThumbColor = palette.inkSecondary,
                uncheckedTrackColor = palette.subtleSurface,
                uncheckedBorderColor = Color.Transparent
            )
        )
    }
}

@Composable
internal fun GoogleSegmentedActionTile(
    icon: ImageVector,
    title: String,
    value: String,
    shape: RoundedCornerShape,
    showChevron: Boolean = true,
    onClick: () -> Unit
) {
    val palette = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.cardSurface)
            .clickable(enabled = showChevron, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = palette.accent
        )

        Spacer(modifier = Modifier.width(14.dp))

        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.inkPrimary,
            modifier = Modifier.weight(1f)
        )

        Text(
            text = value,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            color = palette.inkSecondary
        )

        if (showChevron) {
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = LinDoIcons.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(17.dp),
                tint = palette.inkTertiary
            )
        }
    }
}

/** 徽章定义、获授信息和可用的头衔操作。 */
@Composable
internal fun BadgeDetailBottomSheet(
    badge: GrantedBadge,
    currentUsername: String = "",
    currentUserTitle: String = "",
    isAuthorized: Boolean = false,
    onDismiss: () -> Unit,
    onTitleUpdated: () -> Unit = {}
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val netRestoreVer = LocalLinDoNetworkRestoreVersion.current
    var lastHandledNetRestoreVer by remember { mutableIntStateOf(netRestoreVer) }
    val siteVerifyVer = LocalSiteVerificationRestoreVersion.current
    var lastHandledSiteVerifyVer by remember { mutableIntStateOf(siteVerifyVer) }

    var officialBadge by remember(badge.id) { mutableStateOf<GrantedBadge?>(null) }
    val effectiveBadge = officialBadge ?: badge

    val canSetTitle = isAuthorized && currentUsername.isNotBlank() &&
        officialBadge?.let { it.allowTitle && it.isEarned } == true

    var isEquippingTitle by remember(effectiveBadge.id) { mutableStateOf(false) }
    var titleEquipStatus by remember(effectiveBadge.id) { mutableStateOf<String?>(null) }
    var equippedNow by remember(effectiveBadge.name, currentUserTitle) {
        mutableStateOf(currentUserTitle.isNotBlank() && currentUserTitle.trim().equals(effectiveBadge.name.trim(), ignoreCase = true))
    }

    LaunchedEffect(badge.id, badge.count, badge.grantedAtText, badge.topicId) {
        val id = badge.id.takeIf { it > 0 } ?: return@LaunchedEffect
        officialBadge = LinuxDoRepository.fetchBadgeDefinition(id)?.let { def ->
            def.copy(
                isFirstTimeGrant = badge.isFirstTimeGrant,
                count = maxOf(badge.count, def.count),
                grantedAtText = badge.grantedAtText.ifBlank { def.grantedAtText },
                topicId = badge.topicId.takeIf { it > 0 } ?: def.topicId,
                topicTitle = badge.topicTitle.ifBlank { def.topicTitle },
                postNumber = badge.postNumber.takeIf { it > 0 } ?: def.postNumber
            )
        }
    }
    LaunchedEffect(netRestoreVer, siteVerifyVer) {
        val activeVerify = siteVerifyVer > 0 && siteVerifyVer != lastHandledSiteVerifyVer
        val passiveRestore = netRestoreVer > 0 && netRestoreVer != lastHandledNetRestoreVer
        if (activeVerify || passiveRestore) {
            lastHandledSiteVerifyVer = siteVerifyVer
            lastHandledNetRestoreVer = netRestoreVer
            if (activeVerify && titleEquipStatus.isSiteVerificationError()) {
                titleEquipStatus = null
            }
            val id = badge.id.takeIf { it > 0 } ?: return@LaunchedEffect
            if (officialBadge == null) {
                officialBadge = LinuxDoRepository.fetchBadgeDefinition(id)?.let { def ->
                    def.copy(
                        isFirstTimeGrant = badge.isFirstTimeGrant,
                        count = maxOf(badge.count, def.count),
                        grantedAtText = badge.grantedAtText.ifBlank { def.grantedAtText },
                        topicId = badge.topicId.takeIf { it > 0 } ?: def.topicId,
                        topicTitle = badge.topicTitle.ifBlank { def.topicTitle },
                        postNumber = badge.postNumber.takeIf { it > 0 } ?: def.postNumber
                    )
                }
            }
        }
    }

    LinDoFullScreenPage(
        onBack = onDismiss,
        containerColor = palette.cardSurface
    ) {
        LinDoPageTopBar(
            title = LinDoMessagesCopy.BADGE_DETAIL_TITLE.text,
            onBack = onDismiss
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(Modifier.width(40.dp), contentAlignment = Alignment.Center) {
                    PostGrantedBadgeIcon(effectiveBadge, size = 36.dp)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            effectiveBadge.name, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (effectiveBadge.count > 1) {
                            Text(
                                text = LinDoCommonCopy.COUNT_MULTIPLIER.format(effectiveBadge.count),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = UniversalBadgeEngine.badgeTierColor(effectiveBadge.badgeType),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    val metadata = listOfNotNull(
                        effectiveBadge.badgeType.labelZh,
                        LinDoMessagesCopy.BADGE_GRANTED_TIMES.format(effectiveBadge.count).takeIf { effectiveBadge.count > 1 },
                        LinDoMessagesCopy.BADGE_FROM_THIS_POST.text.takeIf { effectiveBadge.isFirstTimeGrant },
                        when {
                            equippedNow -> LinDoMessagesCopy.BADGE_CURRENT_TITLE.text
                            effectiveBadge.allowTitle && !canSetTitle -> LinDoMessagesCopy.BADGE_CAN_BE_TITLE.text
                            else -> null
                        }
                    )
                    Text(metadata.joinToString(" · "), fontSize = 12.sp, color = palette.inkSecondary)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = effectiveBadge.plainDescription.ifBlank {
                        LinDoMessagesCopy.EMPTY_BADGE_DESCRIPTION.text
                    },
                    fontSize = 13.8.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 20.sp,
                    color = palette.inkPrimary
                )

                val longDesc = effectiveBadge.plainLongDescription
                if (longDesc.isNotBlank() && !longDesc.equals(effectiveBadge.plainDescription, ignoreCase = true)) {
                    Text(
                        text = longDesc,
                        fontSize = 12.4.sp,
                        lineHeight = 18.5.sp,
                        color = palette.inkSecondary
                    )
                }

                val grantDate = effectiveBadge.grantedAtText.takeIf { it.isNotBlank() }
                val grantMetadata = listOfNotNull(
                    LinDoMessagesCopy.BADGE_GLOBAL_GRANTS_COUNT.format(
                        formatCompactNumber(effectiveBadge.grantCount)
                    ).takeIf { effectiveBadge.grantCount > 0 },
                    grantDate?.let { LinDoMessagesCopy.BADGE_GRANTED_AT.format(it) },
                    LinDoMessagesCopy.BADGE_EARNED_SIMPLE.text.takeIf {
                        grantDate == null && officialBadge?.isEarned == true && !effectiveBadge.isFirstTimeGrant
                    }
                )
                if (grantMetadata.isNotEmpty()) {
                    Text(
                        grantMetadata.joinToString(" · "),
                        fontSize = 11.5.sp, color = palette.inkTertiary
                    )
                }

                if (canSetTitle && !equippedNow) {
                    TextButton(
                        enabled = !isEquippingTitle,
                            onClick = {
                            scope.launch {
                                isEquippingTitle = true
                                titleEquipStatus = null
                                val res = LinuxDoRepository.updateUserTitleResult(
                                    username = currentUsername,
                                    title = effectiveBadge.name
                                )
                                isEquippingTitle = false
                                if (res.isSuccess) {
                                    equippedNow = true
                                    titleEquipStatus = LinDoMessagesCopy.BADGE_TITLE_SET_SUCCESS.text
                                    onTitleUpdated()
                                } else {
                                    titleEquipStatus = res.exceptionOrNull()?.message ?: LinDoCommonCopy.SET_FAILED_RETRY.text
                                }
                            }
                        }
                    ) {
                        Text(
                            if (isEquippingTitle) {
                                LinDoCommonCopy.SETTING_ELLIPSIS.text
                            } else {
                                LinDoMessagesCopy.SET_AS_TITLE_ACTION.text
                            },
                            color = if (isEquippingTitle) palette.inkSecondary else palette.accent
                        )
                    }
                }
            }

            if (titleEquipStatus != null) {
                Spacer(modifier = Modifier.height(6.dp))
                if (titleEquipStatus.isSiteVerificationError()) {
                    LinDoFeedbackRow(message = titleEquipStatus!!, state = LinDoMascotState.NetworkError)
                } else {
                    Text(
                        text = titleEquipStatus!!,
                        fontSize = 11.8.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (equippedNow) palette.brandGold else palette.inkSecondary
                    )
                }
            }
        }
    }
}

/**
 * 原生全站徽章墙与个人已获徽章中心独立页面 (`CommunityBadgesSheet`)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CommunityBadgesSheet(
    targetUsername: String,
    currentUserTitle: String = "",
    initialEarnedBadges: List<GrantedBadge> = emptyList(),
    initialEarnedCount: Int = 0,
    onEarnedCountResolved: (Int) -> Unit = {},
    onDismiss: () -> Unit,
    onInspectBadge: (GrantedBadge) -> Unit
) {
    val palette = LocalPalette.current
    val focusManager = LocalFocusManager.current
    val netRestoreVer = LocalLinDoNetworkRestoreVersion.current
    var lastHandledNetRestoreVer by remember { mutableIntStateOf(netRestoreVer) }
    val siteVerifyVer = LocalSiteVerificationRestoreVersion.current
    var lastHandledSiteVerifyVer by remember { mutableIntStateOf(siteVerifyVer) }

    var selectedTab by remember(targetUsername) {
        mutableStateOf(if (targetUsername.isBlank()) BadgesSheetTab.ALL_SITE else BadgesSheetTab.EARNED)
    }
    var tierFilter by remember { mutableStateOf(BadgeTierFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }

    var earnedBadges by remember(targetUsername) {
        val cached = LinuxDoRepository.getCachedUserBadges(targetUsername).orEmpty()
        val initialFull = if (cached.isNotEmpty()) {
            cached
        } else if (initialEarnedCount <= 0 || initialEarnedBadges.distinctBy { it.id }.size >= initialEarnedCount) {
            initialEarnedBadges.distinctBy { it.id }
        } else {
            emptyList()
        }
        mutableStateOf(initialFull)
    }
    var allSiteBadges by remember { mutableStateOf(LinuxDoRepository.cachedSiteBadges) }
    var isLoading by remember { mutableStateOf(LinuxDoRepository.cachedSiteBadges.isEmpty()) }
    var loadingOwned by remember(targetUsername) {
        mutableStateOf(targetUsername.isNotBlank() && LinuxDoRepository.getCachedUserBadges(targetUsername).isNullOrEmpty())
    }
    var ownedError by remember(targetUsername) { mutableStateOf(false) }
    var catalogError by remember { mutableStateOf(false) }
    var retryCatalog by remember { mutableIntStateOf(0) }
    var retryOwned by remember(targetUsername) { mutableIntStateOf(0) }
    var manualRetryOwned by remember(targetUsername) { mutableStateOf(false) }
    var manualRetryCatalog by remember { mutableStateOf(false) }

    LaunchedEffect(targetUsername, retryOwned) {
        val cleanUser = targetUsername.trim().removePrefix("@")
        if (cleanUser.isBlank()) return@LaunchedEffect
        val shouldPrepare = manualRetryOwned || ownedError
        manualRetryOwned = false
        loadingOwned = true
        ownedError = false
        try {
            if (shouldPrepare) {
                LinuxDoRepository.prepareForManualRecovery()
            }
            val loaded = LinuxDoRepository.fetchUserBadges(cleanUser)
            earnedBadges = loaded
            onEarnedCountResolved(loaded.distinctBy { it.id }.size)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (earnedBadges.isEmpty() && initialEarnedBadges.isNotEmpty()) {
                earnedBadges = initialEarnedBadges.distinctBy { it.id }
            }
            ownedError = true
        } finally {
            loadingOwned = false
        }
    }
    LaunchedEffect(retryCatalog) {
        val shouldPrepare = manualRetryCatalog || catalogError
        manualRetryCatalog = false
        isLoading = true
        catalogError = false
        try {
            if (shouldPrepare) {
                LinuxDoRepository.prepareForManualRecovery()
            }
            allSiteBadges = LinuxDoRepository.fetchAllSiteBadges()
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            catalogError = allSiteBadges.isEmpty()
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
            if (ownedError && !loadingOwned && targetUsername.isNotBlank()) {
                manualRetryOwned = true
                retryOwned++
            }
            if ((catalogError || allSiteBadges.isEmpty()) && !isLoading) {
                manualRetryCatalog = true
                retryCatalog++
            }
        }
    }

    val siteBadgesWithOwnership = remember(allSiteBadges, earnedBadges) {
        val ownedById = earnedBadges.associateBy { it.id }
        allSiteBadges.map { badge ->
            ownedById[badge.id]?.let { owned ->
                badge.copy(isEarned = true, count = owned.count, grantedAtText = owned.grantedAtText)
            } ?: badge
        }
    }
    val sourceList = if (selectedTab == BadgesSheetTab.EARNED) earnedBadges else siteBadgesWithOwnership
    val debouncedBadgeQuery by rememberDebouncedValue(searchQuery, delayMs = 150L)
    val filteredBadges = remember(sourceList, tierFilter, debouncedBadgeQuery) {
        val q = debouncedBadgeQuery.trim()
        sourceList.filter { badge ->
            val matchesTier = when (tierFilter) {
                BadgeTierFilter.ALL -> true
                BadgeTierFilter.ALLOW_TITLE -> badge.allowTitle
                else -> badge.badgeTypeId == tierFilter.badgeTypeId
            }
            val matchesQuery = q.isEmpty() ||
                badge.name.contains(q, ignoreCase = true) ||
                badge.plainDescription.contains(q, ignoreCase = true) ||
                badge.plainLongDescription.contains(q, ignoreCase = true) ||
                badge.slug.contains(q, ignoreCase = true)
            matchesTier && matchesQuery
        }
    }

    val distinctEarnedCount = if (earnedBadges.isNotEmpty()) {
        if (ownedError) maxOf(initialEarnedCount, earnedBadges.distinctBy { it.id }.size)
        else earnedBadges.distinctBy { it.id }.size
    } else {
        initialEarnedCount
    }
    val totalGrantCount = remember(earnedBadges) {
        earnedBadges.sumOf { it.count.coerceAtLeast(1) }
    }
    val earnedTabLabel = if (distinctEarnedCount > 0 || !loadingOwned) {
        LinDoMessagesCopy.BADGES_TAB_EARNED_COUNT.format(distinctEarnedCount)
    } else {
        LinDoMessagesCopy.BADGES_TAB_EARNED.text
    }
    val siteTabLabel = if (allSiteBadges.isNotEmpty() || !isLoading) {
        LinDoMessagesCopy.BADGES_TAB_ALL_COUNT.format(allSiteBadges.size)
    } else {
        LinDoMessagesCopy.BADGES_TAB_ALL.text
    }

    LinDoFullScreenPage(
        onBack = onDismiss,
        containerColor = palette.cardSurface
    ) {
        LinDoPageTopBar(
            title = LinDoMessagesCopy.BADGES_SHEET_TITLE.text,
            onBack = onDismiss
        )
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)
        ) {
            if (targetUsername.isNotBlank()) {
                val tabs = BadgesSheetTab.entries
                LinDoSectionTabs(
                    labels = tabs.map { tab ->
                        when (tab) {
                            BadgesSheetTab.EARNED -> earnedTabLabel
                            BadgesSheetTab.ALL_SITE -> siteTabLabel
                        }
                    },
                    selectedIndex = selectedTab.ordinal
                ) { index ->
                    focusManager.clearFocus()
                    tabs.getOrNull(index)?.let { selectedTab = it }
                }
            }

            Spacer(Modifier.height(12.dp))
            WorkbenchCompactInputBox(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = LinDoMessagesCopy.SEARCH_BADGES_PLACEHOLDER.text,
                leadingIcon = LinDoIcons.Search,
                modifier = Modifier.fillMaxWidth(),
                onSearch = { focusManager.clearFocus() }
            )

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BadgeTierFilter.entries.forEach { tier ->
                    GoogleM3FilterPill(
                        label = tier.labelCopy.text,
                        dotColor = null,
                        selected = tierFilter == tier,
                        onClick = { tierFilter = tier }
                    )
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)

            // 5. 徽章列表
            if ((if (selectedTab == BadgesSheetTab.EARNED) loadingOwned else isLoading) && sourceList.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    LinDoLoadingIndicator(label = LinDoMessagesCopy.SYNCING_SITE_BADGES.text)
                }
            } else if (selectedTab == BadgesSheetTab.EARNED && ownedError && sourceList.isEmpty()) {
                LinDoLoadFailure(LinDoMessagesCopy.EARNED_BADGES_LOAD_FAILED.text) {
                    manualRetryOwned = true
                    retryOwned++
                }
            } else if (selectedTab == BadgesSheetTab.ALL_SITE && catalogError) {
                LinDoLoadFailure(LinDoMessagesCopy.SITE_BADGES_LOAD_FAILED.text) {
                    manualRetryCatalog = true
                    retryCatalog++
                }
            } else if (filteredBadges.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        LinDoEmptyState(
                            message = if (selectedTab == BadgesSheetTab.EARNED && searchQuery.isBlank() && tierFilter == BadgeTierFilter.ALL) {
                                LinDoMessagesCopy.NO_EARNED_BADGES_YET.text
                            } else {
                                LinDoMessagesCopy.NO_MATCHING_BADGES.text
                            }
                        )
                        if (selectedTab == BadgesSheetTab.EARNED) {
                            Spacer(modifier = Modifier.height(10.dp))
                            TextButton(onClick = {
                                focusManager.clearFocus()
                                selectedTab = BadgesSheetTab.ALL_SITE
                            }) {
                                Text(LinDoMessagesCopy.BROWSE_ALL_SITE_BADGES.text, color = palette.accent)
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 20.dp)
                ) {
                    if (selectedTab == BadgesSheetTab.EARNED && totalGrantCount > distinctEarnedCount && searchQuery.isBlank() && tierFilter == BadgeTierFilter.ALL) {
                        item(key = "earned_badges_summary", contentType = "summary") {
                            Text(
                                text = LinDoMessagesCopy.EARNED_BADGES_SUMMARY.format(distinctEarnedCount, totalGrantCount),
                                fontSize = 11.5.sp,
                                color = palette.inkTertiary,
                                modifier = Modifier.padding(top = 12.dp, bottom = 2.dp)
                            )
                        }
                    }
                    itemsIndexed(filteredBadges, key = { _, badge -> badge.id }, contentType = { _, _ -> "badge" }) { index, badge ->
                        val startsGroup = badge.badgeGroupingName.isNotBlank() &&
                            filteredBadges.getOrNull(index - 1)?.badgeGroupingId != badge.badgeGroupingId
                        if (startsGroup) {
                            Text(
                                text = BadgeGroupingKind.localize(badge.badgeGroupingName),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.inkSecondary,
                                modifier = Modifier.padding(top = 15.dp, bottom = 4.dp)
                            )
                        }

                        val isCurrentTitle = badge.isEarned && badge.allowTitle && currentUserTitle.isNotBlank() &&
                            currentUserTitle.trim().equals(badge.name.trim(), ignoreCase = true)
                        val description = remember(badge.name, badge.description, badge.longDescription) {
                            badge.plainDescription.takeUnless { it == badge.name }
                                ?: badge.plainLongDescription
                        }
                        val status = when {
                            isCurrentTitle -> LinDoMessagesCopy.BADGE_CURRENT_TITLE.text
                            selectedTab == BadgesSheetTab.ALL_SITE && badge.isEarned && badge.grantedAtText.isNotBlank() ->
                                LinDoMessagesCopy.BADGE_GRANTED_AT.format(badge.grantedAtText)
                            else -> ""
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp)
                                .rowClickable {
                                    focusManager.clearFocus()
                                    onInspectBadge(badge)
                                }
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(Modifier.width(30.dp), contentAlignment = Alignment.Center) {
                                PostGrantedBadgeIcon(badge, size = 24.dp)
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        badge.name, color = palette.inkPrimary, fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold, maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if ((selectedTab == BadgesSheetTab.EARNED || badge.isEarned) && badge.count > 1) {
                                        Text(
                                            text = LinDoCommonCopy.COUNT_MULTIPLIER.format(badge.count),
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = UniversalBadgeEngine.badgeTierColor(badge.badgeType),
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                                if (description.isNotBlank()) {
                                    Text(
                                        description, color = palette.inkSecondary, fontSize = 12.5.sp,
                                        lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (status.isNotEmpty()) {
                                    Text(status, fontSize = 11.sp, color = palette.inkTertiary)
                                }
                            }
                            Icon(
                                LinDoIcons.ChevronRight, contentDescription = null,
                                modifier = Modifier.size(14.dp), tint = palette.inkTertiary
                            )
                        }
                        if (index < filteredBadges.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 42.dp),
                                thickness = 0.5.dp, color = palette.hairline
                            )
                        }
                    }
                }
            }
        }
    }
}

