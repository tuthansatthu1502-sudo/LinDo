// @contract
// Owned state:    UI-scoped remember states inside secondary settings sub-pages (dialogs, transient feedback)
// Inputs/Events:  ProfileSettingsGroup key + profile preferences/callbacks from CommunityProfileScreen
// Forbidden:      business/network policy logic; keep each sub-group composable small for D8 (<60KB)
// Log tag:        [ui.profile.settings_subpage]
// Targeted test:  scripts/fast-verify.sh --compose-only --ui-tests LightweightThemeAndMascotUiTest,PinnedTopicsAndFeedbackUiTest

package do_.linux.lindo.ui.profile
import do_.linux.lindo.core.copy.platformCopy

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.copy.FeedDensityMode
import do_.linux.lindo.core.copy.GuestGateScenario
import do_.linux.lindo.core.copy.LinDoAuthCopy
import do_.linux.lindo.core.copy.LinDoMessagesCopy
import do_.linux.lindo.core.copy.ReaderFontScalePreset
import do_.linux.lindo.core.diagnostics.LinDoDiagnosticLogger
import do_.linux.lindo.core.links.NativeFeature
import do_.linux.lindo.core.model.UserFullProfileSummary
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.session.AuthenticatedUserProfile
import do_.linux.lindo.core.update.AppUpdateManager
import do_.linux.lindo.ui.*
import do_.linux.lindo.ui.components.*
import do_.linux.lindo.ui.navigation.LinDoFullScreenPage
import do_.linux.lindo.ui.overlays.WideLayoutMode
import do_.linux.lindo.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class ProfileSettingsGroup(val key: String, val title: String) {
    APPEARANCE("appearance", platformCopy("外观与主题", "Ngoại hình và chủ đề")),
    READING("reading", platformCopy("阅读与排版", "Đọc & trình bày")),
    NAVIGATION("navigation", platformCopy("导航与交互", "Điều hướng & tương tác")),
    ACCOUNT("account", platformCopy("账号与社区", "Tài khoản và cộng đồng")),
    NETWORK("network", platformCopy("网络与系统", "Mạng & hệ thống"));

    companion object {
        fun fromKey(key: String?): ProfileSettingsGroup? =
            entries.firstOrNull { it.key == key }
    }
}

@Composable
internal fun ProfileSettingsSubPage(
    group: ProfileSettingsGroup,
    isDarkTheme: Boolean,
    wideSplitEnabled: Boolean,
    showWideLayoutOption: Boolean,
    onToggleWideSplit: () -> Unit,
    themeOption: BrandThemeOption,
    themeStyle: LinDoVisualStyle,
    isCompactFeed: Boolean,
    fontScale: Float,
    enableAnimations: Boolean,
    isAuthorized: Boolean,
    currentUser: AuthenticatedUserProfile?,
    fullProfile: UserFullProfileSummary?,
    accountSummary: String,
    onSelectThemeOption: (BrandThemeOption) -> Unit,
    onSelectThemeStyle: (LinDoVisualStyle) -> Unit,
    onOpenAppIcon: (() -> Unit)?,
    onToggleCompactFeed: () -> Unit,
    onChangeFontScale: (Float) -> Unit,
    onToggleAnimations: () -> Unit,
    onOpenFollowSheet: () -> Unit,
    onOpenAuthSheet: () -> Unit,
    onGenerateQrLogin: () -> Unit,
    onScanQrLogin: () -> Unit,
    onOpenPrivateMessages: () -> Unit,
    onOpenWebUrl: (String) -> Unit,
    onOpenFeedbackTopic: () -> Unit,
    onMessageAuthor: () -> Unit,
    onOpenDebugDiagnostics: () -> Unit,
    onOpenAboutSheet: () -> Unit,
    onPromptGuest: (GuestGateScenario) -> Unit,
    onBack: () -> Unit
) {
    val palette = LocalPalette.current
    LinDoFullScreenPage(
        onBack = onBack,
        containerColor = palette.cardSurface
    ) {
        LinDoPageTopBar(
            title = group.title,
            onBack = onBack,
            backButtonTestTag = "settings_subpage_back"
        )
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(palette.cardSurface)
        ) {
            val wideSidePad = ((maxWidth - 768.dp) / 2f).coerceAtLeast(0.dp)
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.cardSurface),
                contentPadding = PaddingValues(
                    start = wideSidePad,
                    end = wideSidePad,
                    bottom = 32.dp
                )
            ) {
                item(key = "settings_subpage_${group.key}") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        when (group) {
                            ProfileSettingsGroup.APPEARANCE -> AppearanceSettingsGroupContent(
                                isDarkTheme = isDarkTheme,
                                themeOption = themeOption,
                                themeStyle = themeStyle,
                                enableAnimations = enableAnimations,
                                onSelectThemeOption = onSelectThemeOption,
                                onSelectThemeStyle = onSelectThemeStyle,
                                onOpenAppIcon = onOpenAppIcon,
                                onToggleAnimations = onToggleAnimations
                            )
                            ProfileSettingsGroup.READING -> ReadingSettingsGroupContent(
                                isCompactFeed = isCompactFeed,
                                showWideLayoutOption = showWideLayoutOption,
                                wideSplitEnabled = wideSplitEnabled,
                                fontScale = fontScale,
                                onToggleCompactFeed = onToggleCompactFeed,
                                onToggleWideSplit = onToggleWideSplit,
                                onChangeFontScale = onChangeFontScale
                            )
                            ProfileSettingsGroup.NAVIGATION -> NavigationInteractionSettingsSection()
                            ProfileSettingsGroup.ACCOUNT -> AccountSettingsGroupContent(
                                isAuthorized = isAuthorized,
                                fullProfile = fullProfile,
                                accountSummary = accountSummary,
                                onOpenFollowSheet = onOpenFollowSheet,
                                onOpenWebUrl = onOpenWebUrl,
                                onOpenAuthSheet = onOpenAuthSheet,
                                onGenerateQrLogin = onGenerateQrLogin,
                                onScanQrLogin = onScanQrLogin,
                                onPromptGuest = onPromptGuest
                            )
                            ProfileSettingsGroup.NETWORK -> NetworkSystemSettingsGroupContent(
                                isAuthorized = isAuthorized,
                                currentUser = currentUser,
                                onOpenPrivateMessages = onOpenPrivateMessages,
                                onOpenWebUrl = onOpenWebUrl,
                                onOpenFeedbackTopic = onOpenFeedbackTopic,
                                onMessageAuthor = onMessageAuthor,
                                onOpenDebugDiagnostics = onOpenDebugDiagnostics,
                                onOpenAboutSheet = onOpenAboutSheet
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppearanceSettingsGroupContent(
    isDarkTheme: Boolean,
    themeOption: BrandThemeOption,
    themeStyle: LinDoVisualStyle,
    enableAnimations: Boolean,
    onSelectThemeOption: (BrandThemeOption) -> Unit,
    onSelectThemeStyle: (LinDoVisualStyle) -> Unit,
    onOpenAppIcon: (() -> Unit)?,
    onToggleAnimations: () -> Unit
) {
    val palette = LocalPalette.current
    val customPrefs = CommunityCustomization.preferences

    ExpandableSetting(
        icon = LinDoIcons.Sun,
        title = platformCopy("外观", "Ngoại hình"),
        value = appearanceLabel(AppAppearance.appearance),
        valueVisual = { SettingsAppearanceVisual(AppAppearance.appearance, palette.inkSecondary) }
    ) {
        AppearanceChoices(AppAppearance.appearance, AppAppearance::selectAppearance)
    }

    ExpandableSetting(
        icon = LinDoIcons.Layers,
        title = platformCopy("界面主题", "Giao diện"),
        value = themeStyle.label,
        info = platformCopy("标准主题保留毛玻璃层次、品牌主题色与社区视觉细节；轻量主题保留主题色，同时自动关闭高耗能装饰动效并切换为极简图标与空白态。", "Chủ đề tiêu chuẩn giữ lại lớp kính mờ, màu chủ đề thương hiệu và các chi tiết hình ảnh cộng đồng; chủ đề nhẹ vẫn giữ nguyên màu chủ đề, đồng thời tự động tắt các hoạt ảnh trang trí tiêu tốn nhiều năng lượng và chuyển sang các biểu tượng tối giản và trạng thái trống."),
        share = NativeFeature.APPEARANCE
    ) {
        SettingsChoices(
            options = LinDoVisualStyle.entries,
            selected = themeStyle,
            label = { it.label },
            optionVisual = { style, tint ->
                Icon(
                    imageVector = if (style == LinDoVisualStyle.LIGHTWEIGHT) LinDoIcons.Layers else LinDoIcons.Sparkles,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = tint
                )
            },
            onSelect = onSelectThemeStyle
        )
    }

    val currentPreset = customPrefs.colorSchemePreset
    ExpandableSetting(
        icon = LinDoIcons.Sliders,
        title = platformCopy("配色预设", "Bộ màu có sẵn"),
        value = currentPreset.label,
        valueVisual = {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(if (isDarkTheme) currentPreset.darkSwatch else currentPreset.lightSwatch)
                    .border(0.5.dp, palette.hairline, CircleShape)
            )
        }
    ) {
        SettingsChoices(
            options = LinDoColorSchemePreset.entries,
            selected = currentPreset,
            label = { it.label },
            optionVisual = { preset, _ ->
                Box(
                    modifier = Modifier
                        .size(13.dp)
                        .clip(CircleShape)
                        .background(if (isDarkTheme) preset.darkSwatch else preset.lightSwatch)
                        .border(0.5.dp, palette.hairline, CircleShape)
                )
            },
            onSelect = { nextPreset ->
                CommunityCustomization.update(
                    CommunityCustomization.preferences.copy(colorSchemePreset = nextPreset)
                )
            }
        )
    }

    ExpandableSetting(
        icon = LinDoIcons.Palette,
        title = LinDoMessagesCopy.ROW_THEME_COLOR.text,
        value = themeOption.label,
        valueVisual = { SettingsThemeSwatch(themeOption) }
    ) {
        SettingsThemeChoices(themeOption, onSelectThemeOption)
    }

    if (onOpenAppIcon != null) {
        val icon = LocalLinDoAppIcon.current ?: LinDoAppIcon.Default
        LinDoSettingRow(
            icon = LinDoIcons.AppsGrid,
            title = LinDoMessagesCopy.ROW_APP_ICON.text,
            showDivider = true,
            onClick = onOpenAppIcon,
            trailing = {
                val hideMascotNow = LocalLinDoHideMascot.current
                val displayedArtwork = icon.artwork.resolveDisplayedArtwork(hideMascotNow)
                LinDoLauncherIconTile(icon, Modifier.size(26.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    displayedArtwork.label,
                    fontSize = 13.sp,
                    color = palette.inkTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(6.dp))
                Icon(LinDoIcons.ChevronRight, null, Modifier.size(14.dp), tint = palette.inkTertiary)
            }
        )
    }

    AppearanceMotionSwitchesSection(
        enableAnimations = enableAnimations,
        onToggleAnimations = onToggleAnimations,
        showBottomDivider = false
    )
}

@Composable
private fun ReadingSettingsGroupContent(
    isCompactFeed: Boolean,
    showWideLayoutOption: Boolean,
    wideSplitEnabled: Boolean,
    fontScale: Float,
    onToggleCompactFeed: () -> Unit,
    onToggleWideSplit: () -> Unit,
    onChangeFontScale: (Float) -> Unit
) {
    val palette = LocalPalette.current
    val fontScalePreset = ReaderFontScalePreset.fromScale(fontScale)

    ExpandableSetting(
        icon = if (isCompactFeed) LinDoIcons.LayoutCompact else LinDoIcons.LayoutCards,
        title = LinDoMessagesCopy.ROW_HOME_FEED_VIEW.text,
        value = FeedDensityMode.entries.first { it.isCompact == isCompactFeed }.labelCopy.text,
        valueVisual = {
            Icon(
                if (isCompactFeed) LinDoIcons.LayoutCompact else LinDoIcons.LayoutCards,
                null,
                Modifier.size(18.dp),
                tint = palette.inkSecondary
            )
        }
    ) {
        SettingsChoices(
            FeedDensityMode.entries,
            FeedDensityMode.entries.first { it.isCompact == isCompactFeed },
            label = { it.labelCopy.text },
            optionVisual = { mode, tint ->
                Icon(
                    if (mode.isCompact) LinDoIcons.LayoutCompact else LinDoIcons.LayoutCards,
                    null,
                    Modifier.size(16.dp),
                    tint = tint
                )
            },
            onSelect = { if (it.isCompact != isCompactFeed) onToggleCompactFeed() }
        )
    }

    if (showWideLayoutOption) {
        val wideMode = if (wideSplitEnabled) WideLayoutMode.SPLIT else WideLayoutMode.SINGLE
        ExpandableSetting(LinDoIcons.KanbanBoard, platformCopy("宽屏布局", "Bố cục màn hình rộng"), wideMode.label) {
            SettingsChoices(
                WideLayoutMode.entries,
                wideMode,
                label = { it.label },
                onSelect = { if (it.split != wideSplitEnabled) onToggleWideSplit() }
            )
        }
    }

    ExpandableSetting(
        icon = LinDoIcons.Sliders,
        title = LinDoMessagesCopy.ROW_READING_FONT_SCALE.text,
        value = fontScalePreset.labelCopy.text,
        valueVisual = { SettingsFontPreview(fontScalePreset.scale, palette.inkSecondary) }
    ) {
        SettingsFontSlider(fontScalePreset) { onChangeFontScale(it.scale) }
    }

    ReadingPreferencesSwitchesSection()
}

@Composable
private fun AccountSettingsGroupContent(
    isAuthorized: Boolean,
    fullProfile: UserFullProfileSummary?,
    accountSummary: String,
    onOpenFollowSheet: () -> Unit,
    onOpenWebUrl: (String) -> Unit,
    onOpenAuthSheet: () -> Unit,
    onGenerateQrLogin: () -> Unit,
    onScanQrLogin: () -> Unit,
    onPromptGuest: (GuestGateScenario) -> Unit
) {
    LinDoSettingRow(
        icon = LinDoIcons.Users,
        title = LinDoMessagesCopy.ROW_FOLLOW_NETWORK.text,
        onClick = {
            if (isAuthorized) onOpenFollowSheet()
            else onPromptGuest(GuestGateScenario.FOLLOW_LIST)
        }
    )
    LinDoSettingRow(
        icon = LinDoIcons.Sparkles,
        title = platformCopy("个人资料与站点偏好", "Hồ sơ và tùy chọn trang"),
        onClick = {
            if (isAuthorized) onOpenWebUrl("https://linux.do/my/preferences")
            else onPromptGuest(GuestGateScenario.PREFERENCES)
        }
    )
    LinDoSettingRow(
        icon = LinDoIcons.Globe,
        title = LinDoAuthCopy.ACCOUNT_SESSION_TITLE.text,
        value = accountSummary,
        showDivider = true,
        onClick = onOpenAuthSheet
    )
    LinDoSettingRow(
        icon = LinDoIcons.QrCode,
        title = platformCopy("登录二维码", "Mã QR đăng nhập"),
        showDivider = false,
        onClick = {
            if (isAuthorized) onGenerateQrLogin()
            else onScanQrLogin()
        }
    )
}

@Composable
private fun NetworkSystemSettingsGroupContent(
    isAuthorized: Boolean,
    currentUser: AuthenticatedUserProfile?,
    onOpenPrivateMessages: () -> Unit,
    onOpenWebUrl: (String) -> Unit,
    onOpenFeedbackTopic: () -> Unit,
    onMessageAuthor: () -> Unit,
    onOpenDebugDiagnostics: () -> Unit,
    onOpenAboutSheet: () -> Unit
) {
    val palette = LocalPalette.current

    if (!isAuthorized) GuestPreferenceRow()
    NetworkRoutingSetting()

    var showClearCacheDialog by remember { mutableStateOf(false) }
    var cacheClearedStatus by remember { mutableStateOf<String?>(null) }
    val context = coil3.compose.LocalPlatformContext.current
    LaunchedEffect(cacheClearedStatus) {
        if (cacheClearedStatus != null) {
            delay(2800L)
            cacheClearedStatus = null
        }
    }
    suspend fun performLocalCacheClear() {
        val imageLoader = coil3.SingletonImageLoader.get(context)
        withContext(Dispatchers.IO) { imageLoader.diskCache?.clear() }
        imageLoader.memoryCache?.clear()
        LinuxDoRepository.clearAllLocalCaches()
        cacheClearedStatus = platformCopy("已清理", "Đã dọn")
    }
    LinDoSettingRow(
        icon = LinDoIcons.Trash,
        title = LinDoMessagesCopy.ROW_CLEAR_LOCAL_CACHE.text,
        value = cacheClearedStatus.orEmpty(),
        onClick = { showClearCacheDialog = true }
    )
    if (showClearCacheDialog) {
        ClearCacheOptionsDialog(
            onDismiss = { showClearCacheDialog = false },
            onClearCache = { performLocalCacheClear() }
        )
    }

    if (isAuthorized && currentUser != null) {
        UserArchiveExportRow(currentUser.username, onOpenPrivateMessages, onOpenWebUrl)
    }

    var showFeedbackGuideDialog by remember { mutableStateOf(false) }
    LinDoSettingRow(
        icon = LinDoIcons.MessageCircle,
        title = platformCopy("问题与建议反馈", "Phản hồi lỗi và góp ý"),
        modifier = Modifier.testTag("profile_feedback_row"),
        onClick = { showFeedbackGuideDialog = true }
    )
    if (showFeedbackGuideDialog) {
        FeedbackGuideDialog(
            onDismiss = { showFeedbackGuideDialog = false },
            onOpenFeedbackTopic = onOpenFeedbackTopic,
            onMessageAuthor = onMessageAuthor,
            onOpenGitHubIssues = { onOpenWebUrl(LINDO_GITHUB_ISSUES_URL) }
        )
    }

    LinDoSettingRow(
        icon = LinDoIcons.FileText,
        title = LinDoMessagesCopy.DIAGNOSTICS_SHEET_TITLE.text,
        onClick = onOpenDebugDiagnostics
    )

    var updateCheckFeedback by remember { mutableStateOf<String?>(null) }
    val settingScope = rememberCoroutineScope()
    val latestUpdateInfo = AppUpdateManager.latestInfo
    val isCheckingUpdate = AppUpdateManager.checking
    LaunchedEffect(updateCheckFeedback) {
        if (updateCheckFeedback != null) {
            delay(2800L)
            updateCheckFeedback = null
        }
    }
    LinDoSettingRow(
        icon = LinDoIcons.Download,
        title = platformCopy("检查更新", "Kiểm tra cập nhật"),
        onClick = {
            settingScope.launch {
                val res = AppUpdateManager.checkForUpdates(openDialogWhenAvailable = true)
                res.onSuccess { info ->
                    if (!info.hasUpdate) {
                        updateCheckFeedback = platformCopy("已是最新版本", "Đã là phiên bản mới nhất")
                    }
                }.onFailure {
                    if (AppUpdateManager.latestInfo?.hasUpdate != true) {
                        updateCheckFeedback = AppUpdateManager.checkFailureLabel(it, platformCopy("检查失败", "Kiểm tra thất bại"))
                    }
                }
            }
        },
        trailing = {
            when {
                isCheckingUpdate -> {
                    Text(
                        platformCopy("检查中...", "Đang kiểm tra..."),
                        fontSize = 13.sp,
                        color = palette.inkTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.width(6.dp))
                }
                latestUpdateInfo?.hasUpdate == true -> {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(palette.brandGold)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = compactSettingVersionLabel(latestUpdateInfo.latestVersionName),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 136.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                }
                updateCheckFeedback != null -> {
                    Text(
                        updateCheckFeedback.orEmpty(),
                        fontSize = 13.sp,
                        color = palette.inkTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 136.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                }
                else -> {
                    Text(
                        compactSettingVersionLabel(LinDoDiagnosticLogger.APP_VERSION_NAME),
                        fontSize = 13.sp,
                        color = palette.inkTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 136.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                }
            }
            Icon(LinDoIcons.ChevronRight, null, Modifier.size(14.dp), tint = palette.inkTertiary)
        }
    )

    var showBetaConfirmDialog by remember { mutableStateOf(false) }
    var betaCheckFeedback by remember { mutableStateOf<String?>(null) }
    val isCheckingBeta = AppUpdateManager.betaChecking
    LaunchedEffect(betaCheckFeedback) {
        if (betaCheckFeedback != null) {
            delay(4500L)
            betaCheckFeedback = null
        }
    }
    LinDoSettingRow(
        icon = LinDoIcons.Sparkles,
        title = platformCopy("Beta 版本", "Bản Beta"),
        showDivider = betaCheckFeedback.isNullOrBlank(),
        modifier = Modifier.testTag("profile_beta_update_row"),
        onClick = {
            if (!isCheckingBeta && !AppUpdateManager.downloading) {
                showBetaConfirmDialog = true
            }
        },
        trailing = {
            val betaTrailing = when {
                isCheckingBeta -> platformCopy("检查中...", "Đang kiểm tra...")
                AppUpdateManager.downloading && AppUpdateManager.betaDialogVisible -> platformCopy("下载中...", "Đang tải xuống...")
                else -> ""
            }
            if (betaTrailing.isNotEmpty()) {
                Text(
                    text = betaTrailing,
                    fontSize = 13.sp,
                    color = palette.inkTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(6.dp))
            }
            Icon(LinDoIcons.ChevronRight, null, Modifier.size(14.dp), tint = palette.inkTertiary)
        }
    )
    if (!betaCheckFeedback.isNullOrBlank()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = betaCheckFeedback.orEmpty(),
                fontSize = 12.sp,
                color = palette.inkSecondary,
                modifier = Modifier
                    .testTag("profile_beta_feedback")
                    .padding(start = 50.dp, end = LinDoTokens.PageHorizontalPadding, bottom = 10.dp)
            )
            HorizontalDivider(
                modifier = Modifier.padding(start = 50.dp),
                thickness = 0.5.dp,
                color = palette.hairline
            )
        }
    }
    if (showBetaConfirmDialog) {
        BetaCheckPrompt({ showBetaConfirmDialog = false }) { betaCheckFeedback = it }
    }

    LinDoSettingRow(
        icon = LinDoIcons.InfoCircle,
        title = platformCopy("关于 Lindo", "Giới thiệu LinDo"),
        showDivider = false,
        onClick = onOpenAboutSheet
    )
}
