package do_.linux.lindo
import do_.linux.lindo.core.copy.platformCopy

import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import do_.linux.lindo.ui.VERIFICATION_CARD_MAX_WIDTH_DP
import do_.linux.lindo.ui.VerificationModalTestTags
import do_.linux.lindo.ui.computeVerificationCardCornerRadiusDp
import do_.linux.lindo.ui.computeVerificationCardHeightDp
import do_.linux.lindo.ui.computeVerificationCardHorizontalInsetDp

/**
 * Overlay that hosts `MainActivity`'s single persistent `apiWebView` whenever Rust `BridgeEngine`
 * sends `"show"`:
 * - Verification mode (`!bridgeModalLoginMode`): compact centered floating modal card ("小窗口")
 *   over a dimmed scrim matching `VerificationPageSurface` & Desktop.
 * - Login mode (`bridgeModalLoginMode`): full-screen surface for OAuth / keyboard ergonomics.
 *
 * Uses strict single-WebView reparenting: the live `apiWebView` is moved directly from the 1x1
 * hidden parking host into this modal's `FrameLayout`, and unconditionally returned to the tiny
 * host inside `DisposableEffect.onDispose` when closed. Kept compact as split sub-composables to
 * remain far below the 60 KB Android D8 bytecode threshold.
 */
@Composable
internal fun AndroidBridgeWebModalOverlay(
    host: AndroidLindoWebViewHost,
    isDarkTheme: Boolean,
    onAttachWebView: (FrameLayout) -> Unit,
    onParkWebView: () -> Unit,
    onReloadWebView: () -> Unit
) {
    if (!host.bridgeModalVisible) return

    BackHandler(enabled = true) {
        host.noteModalDismissedByUser()
    }

    DisposableEffect(Unit) {
        onDispose {
            onParkWebView()
        }
    }

    if (host.bridgeModalLoginMode) {
        val bgColor = if (isDarkTheme) Color(0xFF141518) else Color(0xFFFAFAFB)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag(VerificationModalTestTags.SURFACE)
                .background(bgColor)
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            AndroidBridgeWebModalBody(
                host = host,
                isDarkTheme = isDarkTheme,
                compactCard = false,
                onAttachWebView = onAttachWebView,
                onReloadWebView = onReloadWebView
            )
        }
    } else {
        AndroidBridgeCompactVerifyCardContainer(
            isDarkTheme = isDarkTheme,
            onDismiss = { host.noteModalDismissedByUser() }
        ) {
            AndroidBridgeWebModalBody(
                host = host,
                isDarkTheme = isDarkTheme,
                compactCard = true,
                onAttachWebView = onAttachWebView,
                onReloadWebView = onReloadWebView
            )
        }
    }
}

@Composable
private fun AndroidBridgeCompactVerifyCardContainer(
    isDarkTheme: Boolean,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    val scrimColor = Color.Black.copy(alpha = if (isDarkTheme) 0.60f else 0.42f)
    val cardBg = if (isDarkTheme) Color(0xFF181A1F) else Color(0xFFFFFFFF)
    val cardBorder = if (isDarkTheme) Color.White.copy(alpha = 0.08f) else Color(0xFFE5E7EB)
    val fontScale = LocalDensity.current.fontScale

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .testTag(VerificationModalTestTags.SURFACE)
            .background(scrimColor)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        )
        val horizontalInset = computeVerificationCardHorizontalInsetDp(maxWidth.value).dp
        val cornerRadius = computeVerificationCardCornerRadiusDp(maxWidth.value).dp
        val effectiveExpanded = fontScale > 1.3f
        val cardHeight = computeVerificationCardHeightDp(maxHeight.value, effectiveExpanded).dp
        val cardShape = RoundedCornerShape(cornerRadius)
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = horizontalInset)
                .widthIn(max = VERIFICATION_CARD_MAX_WIDTH_DP.dp)
                .fillMaxWidth()
                .height(cardHeight)
                .testTag(VerificationModalTestTags.CARD)
                .then(
                    if (cornerRadius > 0.dp) {
                        Modifier.shadow(
                            elevation = if (isDarkTheme) 20.dp else 12.dp,
                            shape = cardShape,
                            clip = false,
                            ambientColor = Color.Black.copy(alpha = 0.45f),
                            spotColor = Color.Black.copy(alpha = 0.55f)
                        )
                    } else {
                        Modifier
                    }
                )
                .clip(cardShape)
                .background(cardBg)
                .then(
                    if (cornerRadius > 0.dp) {
                        Modifier.border(0.5.dp, cardBorder, cardShape)
                    } else {
                        Modifier
                    }
                )
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .clearAndSetSemantics {}
            )
            content()
        }
    }
}

@Composable
private fun AndroidBridgeWebModalBody(
    host: AndroidLindoWebViewHost,
    isDarkTheme: Boolean,
    compactCard: Boolean,
    onAttachWebView: (FrameLayout) -> Unit,
    onReloadWebView: () -> Unit
) {
    val bgColor = if (isDarkTheme) Color(0xFF141518) else Color(0xFFFAFAFB)
    val barColor = if (isDarkTheme) Color(0xFF1C1E23) else Color(0xFFFFFFFF)
    val inkPrimary = if (isDarkTheme) Color(0xFFF3F4F6) else Color(0xFF18181B)
    val inkSecondary = if (isDarkTheme) Color(0xFF9CA3AF) else Color(0xFF6B7280)
    val dividerColor = if (isDarkTheme) Color(0xFF2B2E36) else Color(0xFFE5E7EB)
    val accentBg = Color(0xFFE89B2D)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (compactCard) 48.dp else 52.dp)
                .background(barColor)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .semantics {
                        role = Role.Button
                        contentDescription = platformCopy("关闭验证窗口", "Đóng cửa sổ xác minh")
                    }
                    .clickable { host.noteModalDismissedByUser() }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = platformCopy("关闭", "Đóng"),
                    color = inkSecondary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (host.bridgeModalLoginMode) platformCopy("登录 LINUX DO", "Đăng nhập LINUX DO") else platformCopy("安全确认", "Xác nhận bảo mật"),
                    color = inkPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = host.bridgeCurrentUrl.removePrefix("https://").ifBlank { "linux.do" }
                Text(
                    text = subtitle,
                    color = inkSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .semantics {
                        role = Role.Button
                        contentDescription = platformCopy("刷新验证页面", "Làm mới trang xác minh")
                    }
                    .clickable { onReloadWebView() }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = platformCopy("刷新", "Làm mới"),
                    color = inkPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
        if (host.bridgeRescueVisible) {
            AndroidBridgeRescueStrip(
                host = host,
                isDarkTheme = isDarkTheme,
                inkSecondary = inkSecondary,
                dividerColor = dividerColor,
                accentBg = accentBg,
                onReloadWebView = onReloadWebView
            )
        }
        // Reserve a fixed 2dp slot so the embedded WebView height never jitters as loading toggles.
        Box(modifier = Modifier.fillMaxWidth().height(2.dp)) {
            if (host.bridgeLoading) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxSize(),
                    color = accentBg,
                    trackColor = dividerColor
                )
            }
        }
        val attachEpoch = host.webViewAttachEpoch
        var lastAttachedEpoch by remember { mutableIntStateOf(-1) }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    FrameLayout(ctx).also { container ->
                        // Prevent Android 15–17 edge-to-edge double-inset squashing inside WebView
                        ViewCompat.setOnApplyWindowInsetsListener(container) { _, _ ->
                            WindowInsetsCompat.CONSUMED
                        }
                        lastAttachedEpoch = attachEpoch
                        onAttachWebView(container)
                    }
                },
                update = { container ->
                    if (lastAttachedEpoch != attachEpoch) {
                        lastAttachedEpoch = attachEpoch
                        onAttachWebView(container)
                    }
                }
            )
            if (host.bridgeMaskVisible) {
                val maskBg = if (host.bridgeMaskDark) Color(0xFF141518) else Color(0xFFFAFAFB)
                val maskInk = if (host.bridgeMaskDark) Color(0xFFF3F4F6) else Color(0xFF18181B)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(maskBg)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(horizontal = 28.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(32.dp),
                            color = accentBg,
                            strokeWidth = 3.dp
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = host.bridgeMaskMessage.ifBlank { platformCopy("验证已通过，正在返回…", "Đã xác minh thành công, đang quay lại...") },
                            color = maskInk,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AndroidBridgeRescueStrip(
    host: AndroidLindoWebViewHost,
    isDarkTheme: Boolean,
    inkSecondary: Color,
    dividerColor: Color,
    accentBg: Color,
    onReloadWebView: () -> Unit
) {
    val switching = host.bridgeSwitchingDirect
    val targetMode = host.bridgeRescueTargetMode
    var confirmForceDirect by remember { mutableStateOf(false) }
    if (confirmForceDirect && targetMode != null) {
        do_.linux.lindo.ui.ForceDirectConfirmDialog(
            currentMode = do_.linux.lindo.core.network.EchRoutingPolicy.mode,
            onDismiss = { confirmForceDirect = false },
            onConfirm = {
                confirmForceDirect = false
                host.switchNetworkMode(targetMode, onReloadWebView)
            }
        )
    }
    val rescueLabel = host.bridgeRescueLabel.ifBlank {
        when (targetMode) {
            "ech_force_direct" -> platformCopy("切内置直连", "Cắt kết nối trực tiếp tích hợp")
            "smart_auto" -> platformCopy("切代理优先", "Tất cả các đại lý đều được ưu tiên")
            "system_default" -> platformCopy("跟随系统", "Theo hệ thống")
            else -> ""
        }
    }
    val hintText = when {
        targetMode == null && host.bridgeRescueVpnYielded ->
            platformCopy("当前 VPN 拦截了直连，请切为全局代理模式后重试", "VPN hiện tại chặn kết nối trực tiếp. Vui lòng chuyển sang chế độ proxy toàn cầu và thử lại.")
        targetMode == null && host.bridgeRescueReason == "challenge_loop" ->
            "验证反复跳转或触发限流，请在代理软件固定单节点并稍候重试"
        targetMode == null ->
            "验证码加载较慢，请检查代理节点后点右上角刷新"
        host.bridgeRescueReason == "challenge_loop" ->
            platformCopy("验证反复跳转，可切换线路重试", "Quá trình xác minh nhảy liên tục, bạn có thể chuyển dòng và thử lại")
        else ->
            platformCopy("当前线路验证较慢，可切换重试", "Quá trình xác minh dòng hiện tại chậm, bạn có thể chuyển đổi và thử lại.")
    }
    val bannerBg = if (isDarkTheme) Color(0xFF1D1B17) else Color(0xFFFFFBF3)
    val pillBg = accentBg.copy(alpha = if (isDarkTheme) 0.16f else 0.12f)
    val pillBorder = accentBg.copy(alpha = if (isDarkTheme) 0.38f else 0.34f)
    val pillInk = if (isDarkTheme) Color(0xFFF3B353) else Color(0xFFB86E08)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bannerBg)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(accentBg)
        )
        Text(
            text = hintText,
            color = inkSecondary,
            fontSize = 12.sp,
            maxLines = if (targetMode == null) 2 else 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (targetMode != null && rescueLabel.isNotBlank()) {
            Box(
                modifier = Modifier
                    .heightIn(min = 32.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (switching) pillBg.copy(alpha = 0.55f) else pillBg)
                    .border(0.5.dp, pillBorder, RoundedCornerShape(999.dp))
                    .semantics {
                        role = Role.Button
                        contentDescription = if (switching) platformCopy("正在切换网络模式", "Chuyển đổi chế độ mạng") else rescueLabel
                    }
                    .clickable(enabled = !switching) {
                        if (targetMode == "ech_force_direct") {
                            confirmForceDirect = true
                        } else {
                            host.switchNetworkMode(targetMode, onReloadWebView)
                        }
                    }
                    .padding(horizontal = 11.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (switching) platformCopy("切换中…", "Đang chuyển đổi…") else rescueLabel,
                    color = pillInk,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(999.dp))
                .semantics {
                    role = Role.Button
                    contentDescription = platformCopy("关闭切换提示", "Tắt lời nhắc chuyển đổi")
                }
                .clickable { host.dismissRescueBanner() },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "×",
                color = inkSecondary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Normal
            )
        }
    }
    HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
}
