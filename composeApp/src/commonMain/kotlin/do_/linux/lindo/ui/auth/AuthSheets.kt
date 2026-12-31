// @contract
// Owned state:    UI-scoped Compose remember/state (UserApiKeyAuthSheet, SiteVerificationSheet, GuestLoginGuideSheet, GoogleWelcomeLoginScreen, composers)
// Inputs/Events:  same package do_.linux.lindo.ui
// Forbidden:      adding business/network policy logic inside UI composables; keep <60KB bytecode per @Composable
// Log tag:        [ui.auth_sheets]
// Targeted test:  scripts/fast-verify.sh --compose-only

package do_.linux.lindo.ui.auth
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.*
import do_.linux.lindo.ui.components.*
import do_.linux.lindo.ui.composer.*
import do_.linux.lindo.ui.navigation.*
import do_.linux.lindo.ui.theme.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.copy.*
import do_.linux.lindo.core.model.PostItemModel
import do_.linux.lindo.core.model.TopicDetailModel
import do_.linux.lindo.core.session.AuthenticatedUserProfile
import do_.linux.lindo.core.discourse.CloudDraftItem
import do_.linux.lindo.core.network.SavedAccounts
import do_.linux.lindo.core.session.UserApiKeyAuthManager
import do_.linux.lindo.core.compose.*
import do_.linux.lindo.core.render.InlineReplyPreview
import do_.linux.lindo.ui.components.LinDoIcons
import do_.linux.lindo.ui.components.LocalIsWebModalActive
import lindo.composeapp.generated.resources.*
import kotlinx.coroutines.CancellationException

/**
 * 所有平台共用的账号登录与切换页面。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UserApiKeyAuthSheet(
    isAuthorized: Boolean,
    currentUser: AuthenticatedUserProfile?,
    authStatusHint: String? = null,
    onRequestGuestLogin: () -> Unit,
    onPrimaryWebLogin: () -> Unit,
    onBrowserOneClickAuth: () -> Unit,
    onAddAccount: () -> Unit,
    onSelectAccount: (String) -> Unit,
    onLogout: () -> Unit,
    onDismiss: () -> Unit,
    onScanQrLogin: (() -> Unit)? = null,
    onGenerateQrLogin: (() -> Unit)? = null
) {
    var managing by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    val accounts = SavedAccounts.accounts
    val back = { if (adding) adding = false else if (managing) managing = false else onDismiss() }
    LinDoFullScreenPage(onBack = back, containerColor = LocalPalette.current.cardSurface) {
        LinDoPageTopBar(
            title = if (adding) platformCopy("添加账号", "Thêm tài khoản") else LinDoAuthCopy.ACCOUNT_SESSION_TITLE.text,
            onBack = back,
            trailingContent = {
                if (!adding && accounts.isNotEmpty()) TextButton(onClick = { managing = !managing }) {
                    Text(if (managing) platformCopy("完成", "Xong") else platformCopy("管理", "Quản lý"), color = LocalPalette.current.inkSecondary)
                }
            }
        )
        HorizontalDivider(thickness = 0.5.dp, color = LocalPalette.current.hairline)
        if (adding || (accounts.isEmpty() && !isAuthorized)) {
            LinDoWelcomeScreen(isDark = LocalPalette.current.isDark,
                onPrimaryWebLogin = if (adding) onAddAccount else onPrimaryWebLogin,
                onBrowserOneClickAuth = onBrowserOneClickAuth, onScanQrLogin = onScanQrLogin,
                onToggleDark = {}, showHeader = false, statusMessage = authStatusHint)
        } else {
            AccountSessionContent(if (isAuthorized) currentUser else null, authStatusHint,
                onPrimaryWebLogin, onBrowserOneClickAuth, onLogout,
                accounts = accounts, managing = managing, onAddAccount = {
                    if (isAuthorized) {
                        managing = false
                        adding = true
                    } else {
                        onRequestGuestLogin()
                    }
                },
                onSelectAccount = { name ->
                    if (accounts.any { it.profile.username.equals(name, true) && it.needsLogin }) {
                        if (isAuthorized) {
                            managing = false
                            adding = true
                        } else {
                            onRequestGuestLogin()
                        }
                    } else {
                        onSelectAccount(name)
                    }
                }, onRemoveAccount = SavedAccounts::forget,
                onScanQrLogin = onScanQrLogin,
                onGenerateQrLogin = onGenerateQrLogin)
        }
    }
}

/**
 * 所有平台共用的站点验证入口，平台适配器负责网页承载与结果接续。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SiteVerificationSheet(
    restoreVersionProvider: () -> Int,
    onOpenBrowserVerify: () -> Unit,
    onRetryVerified: (Int) -> Unit,
    onDismiss: () -> Unit,
    onCloseQuietly: () -> Unit
) {
    val getRestoreVersion by rememberUpdatedState(restoreVersionProvider)
    val verified by rememberUpdatedState(onRetryVerified)
    val dismiss by rememberUpdatedState(onDismiss)
    val closeQuietly by rememberUpdatedState(onCloseQuietly)
    val openWeb by rememberUpdatedState(onOpenBrowserVerify)
    LaunchedEffect(Unit) {
        PlatformSessionRecovery.verificationMessage = null
        val versionBeforeVerify = getRestoreVersion()
        val retryBeforeVerify = PlatformSessionRecovery.manualRetryVersion
        try {
            val handler = PlatformSessionRecovery.verifySession
            if (handler == null) openWeb()
            else if (handler()) verified(versionBeforeVerify)
            // C5: When OriginReachedWithoutChallenge already bumped manualRetryVersion, STILL close
            // `overlays.showSiteVerifySheet` via `closeQuietly()` (without re-arming the pill or
            // setting an error notice) so the sheet state NEVER sticks at `true`!
            else if (retryBeforeVerify == PlatformSessionRecovery.manualRetryVersion) dismiss()
            else closeQuietly()
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (_: Exception) {
            if (retryBeforeVerify == PlatformSessionRecovery.manualRetryVersion) {
                PlatformSessionRecovery.verificationMessage = platformCopy("连接未完成，请重试", "Chưa kết nối xong, vui lòng thử lại")
                dismiss()
            } else {
                closeQuietly()
            }
        }
    }
}

/** 游客的登录方式选择。用户选定方式前保留当前浏览位置。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GuestLoginGuideSheet(
    prompt: GuestLoginPrompt,
    onPrimaryWebLogin: () -> Unit,
    onBrowserOneClickAuth: () -> Unit,
    onDismiss: () -> Unit,
    onScanQrLogin: (() -> Unit)? = null,
    onOpenSavedAccounts: (() -> Unit)? = null
) {
    val palette = LocalPalette.current
    if (LocalIsWebModalActive.current) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.cardSurface,
        contentColor = palette.inkPrimary
    ) {
        LinDoScaledPopupContent {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 24.dp)
                    .padding(top = 4.dp, bottom = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                LinDoGlassAppIcon(tileSize = 52.dp)

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = prompt.title,
                    fontSize = 18.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = if (palette.isDark) 0.08.sp else 0.sp,
                    color = palette.inkPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = prompt.subtitle,
                    fontSize = 13.2.sp,
                    lineHeight = 19.sp,
                    color = palette.inkSecondary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(22.dp))

                LinDoPrimaryButton(
                    label = LinDoAuthCopy.IN_APP_WEB_LOGIN.text,
                    onClick = onPrimaryWebLogin
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.subtleSurface)
                        .clickable(onClick = onBrowserOneClickAuth)
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = LinDoIcons.Globe,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = palette.inkPrimary
                    )
                    Spacer(modifier = Modifier.width(7.dp))
                    Text(
                        text = LinDoAuthCopy.SYSTEM_BROWSER_AUTH.text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.inkPrimary,
                        maxLines = 1
                    )
                }

                if (onScanQrLogin != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.subtleSurface)
                            .clickable(onClick = onScanQrLogin)
                            .padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = LinDoIcons.QrCode,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = palette.inkPrimary
                        )
                        Spacer(modifier = Modifier.width(7.dp))
                        Text(
                            text = platformCopy("扫码 / 口令登录", "Đăng nhập bằng mã QR hoặc mã đăng nhập"),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.inkPrimary,
                            maxLines = 1
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (onOpenSavedAccounts != null) {
                    TextButton(onClick = onOpenSavedAccounts) { Text(platformCopy("已保存账号", "Tài khoản đã lưu")) }
                }

                Text(
                    text = LinDoAuthCopy.CONTINUE_AS_GUEST.text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.inkTertiary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }
    }
}

@Composable
internal fun GoogleWelcomeLoginScreen(
    statusMessage: String? = null,
    onOpenSavedAccounts: (() -> Unit)? = null,
    onPrimaryWebLogin: () -> Unit,
    onBrowserOneClickAuth: () -> Unit,
    onScanQrLogin: (() -> Unit)? = null,
    secondaryActionLabel: String = LinDoAuthCopy.SYSTEM_BROWSER_AUTH.text,
    secondaryActionIcon: ImageVector = LinDoIcons.Globe,
    onToggleDark: () -> Unit = {},
    onOpenAppIcon: (() -> Unit)? = null,
    onGuestBrowse: (() -> Unit)? = null
) {
    LinDoWelcomeScreen(
        isDark = LocalPalette.current.isDark,
        statusMessage = statusMessage,
        onOpenSavedAccounts = onOpenSavedAccounts,
        onPrimaryWebLogin = onPrimaryWebLogin,
        onBrowserOneClickAuth = onBrowserOneClickAuth,
        onScanQrLogin = onScanQrLogin,
        onToggleDark = onToggleDark,
        onOpenAppIcon = onOpenAppIcon,
        onGuestBrowse = onGuestBrowse,
        secondaryActionLabel = secondaryActionLabel,
        secondaryActionIcon = secondaryActionIcon
    )
}

/**
 * 官方功能 1：话题回复与楼层引用全屏级编辑器抽屉 (`POST /posts.json`)
 * 移动端优先设计：默认 94% 视口高度 (`skipPartiallyExpanded = true`)、大画布编辑区置顶、拇指区矢量图标工具栏置底
 */
@Composable
internal fun TrackComposerVerifyGuard() {
    DisposableEffect(Unit) {
        do_.linux.lindo.core.network.NetworkPolicyEngine.setComposerOpenState(true)
        if (UserApiKeyAuthManager.isAuthorized() &&
            (!do_.linux.lindo.core.network.CfClearanceAuthority.hasHealthyIncumbent() ||
                do_.linux.lindo.core.network.NetworkPolicyEngine.backgroundChallengeTracker.hasUnresolvedWriteChallenges())
        ) {
            runCatching { UserApiKeyAuthManager.onRequestClearancePrewarm?.invoke("composer_open") }
        }
        onDispose {
            do_.linux.lindo.core.network.NetworkPolicyEngine.setComposerOpenState(false)
        }
    }
}

@Composable
internal fun <T> SettingsChoices(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    maxLines: Int,
    onSelect: (T) -> Unit
) {
    val palette = LocalPalette.current
    BoxWithConstraints(
        Modifier
            .widthIn(max = (options.size * 112 * LocalDensity.current.fontScale).dp)
            .fillMaxWidth()
            .selectableGroup()
    ) {
        Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
            options.forEach { option ->
                val active = option == selected
                val interaction = remember { MutableInteractionSource() }
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .heightIn(min = 48.dp)
                        .selectable(
                            selected = active,
                            interactionSource = interaction,
                            indication = null,
                            role = androidx.compose.ui.semantics.Role.RadioButton,
                            onClick = { onSelect(option) }
                        )
                        .padding(horizontal = 2.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val tint = if (active) palette.activeChipText else palette.inkSecondary
                    Row(
                        Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (active) palette.activeChipBg else palette.subtleSurface.copy(alpha = 0.65f))
                            .rowStateLayer(interaction, radius = 7.dp)
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = label(option),
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                            color = tint,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            maxLines = maxLines,
                            softWrap = maxLines > 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TopicReplyComposerSheet(
    topicId: Int,
    topicDetail: TopicDetailModel? = null,
    topicTitle: String,
    replyToPostNumber: Int?,
    replyToUsername: String?,
    replyToDisplayName: String? = null,
    replyToAvatarUrl: String? = null,
    replyToAnimatedAvatar: String? = null,
    replyToPreview: InlineReplyPreview? = null,
    initialRaw: String = "",
    initialDraft: CloudDraftItem? = null,
    exitInterceptor: ComposerExitInterceptor? = null,
    onDismiss: () -> Unit,
    onPostCreated: (PostItemModel) -> Unit
) {
    TrackComposerVerifyGuard()
    ComposerSheet(
        ComposerAction.REPLY,
        topicId = topicId,
        topicDetail = topicDetail,
        topicTitle = topicTitle,
        replyToPostNumber = replyToPostNumber,
        replyToUsername = replyToUsername,
        replyToDisplayName = replyToDisplayName,
        replyToAvatarUrl = replyToAvatarUrl,
        replyToAnimatedAvatar = replyToAnimatedAvatar,
        replyToPreview = replyToPreview,
        initialRaw = initialRaw,
        initialDraft = initialDraft,
        exitInterceptor = exitInterceptor,
        onDismiss = onDismiss,
        onPublished = { it.post?.let(onPostCreated) }
    )
}

/**
 * 官方功能 2：发布全新话题全屏级工作台抽屉 (`POST /posts.json`)
 * 移动端优先重构：
 * 1. 默认 95% 视口全高展开 (`skipPartiallyExpanded = true`)，彻底告别局促小弹窗
 * 2. 顶部集成「版块选择 + 套用模板 + #标签快选/输入」，在标题上方一站式完成分类与标签配置
 * 3. 无边框沉浸式大字号标题输入 + 超大正文编辑画布在上方，矢量图标工具栏在底部拇指区
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CreateTopicModalSheet(
    initialCategoryId: Int, initialDraft: CloudDraftItem? = null,
    onDismiss: () -> Unit,
    onOpenPendingReview: (() -> Unit)? = null,
    onTopicCreated: (Int, String) -> Unit
) {
    TrackComposerVerifyGuard()
    ComposerSheet(
        ComposerAction.NEW_TOPIC,
        initialCategoryId = initialCategoryId,
        initialDraft = initialDraft,
        onDismiss = onDismiss,
        onOpenPendingReview = onOpenPendingReview,
        onPublished = { onTopicCreated(it.topicId ?: 0, it.title.orEmpty()) }
    )
}

/**
 * ============================================================================
 * LinDo 全功能 Markdown & Discourse 扩展语法创作工作台 (`LinDoMarkdownWorkbench`)
 * 移动端原生悬浮 Dock 架构：
 * 1. 支持外部顶栏受控视图切换 (`externalViewMode`) 与弹性全高画布 (`fillAvailableHeight`)
 * 2. 中部核心：无边框沉浸式正文编辑画布 / 实时 AST 渲染预览，彻底告别局促小黑框
 * 3. 底部拇指区：紧贴软键盘上方的单行灵动创作 Dock 栏（左滑矢量工具 + 右侧固定撤销/重做/字数）
 * 4. 抽屉式子面板：表情、链接、格式、引用/列表、代码块、折叠/剧透、投票/表格一键展开与收起
 * ============================================================================
 */
