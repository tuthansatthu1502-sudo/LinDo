package do_.linux.lindo.ui
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.auth.*
import do_.linux.lindo.ui.components.*
import do_.linux.lindo.ui.theme.*
import do_.linux.lindo.core.links.NativeFeature
import do_.linux.lindo.core.links.resolveFeature
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.network.EchRoutingPolicy
import do_.linux.lindo.core.update.AppUpdateManager
import do_.linux.lindo.ui.components.LinDoIcons
import kotlinx.coroutines.launch

@Composable
internal fun CopyFeatureLink(item: NativeFeature) {
    val clipboard = LocalClipboardManager.current
    val palette = LocalPalette.current
    var menu by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("") }
    Box {
        val copied = result == platformCopy("已复制", "Đã sao chép")
        LaunchedEffect(copied) { if (copied) { kotlinx.coroutines.delay(1500); result = "" } }
        IconButton(
            onClick = { menu = true; result = "" },
            modifier = Modifier.size(34.dp).semantics { if (copied) stateDescription = platformCopy("已复制", "Đã sao chép") }
        ) {
            Icon(if (copied) LinDoIcons.Check else LinDoIcons.Link,
                platformCopy("分享功能链接 · ", "Chia sẻ liên kết tính năng · ") + item.path, Modifier.size(16.dp),
                tint = if (copied) palette.activeChipText else palette.inkSecondary)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false },
            shape = if (palette.isLightweight) LinDoTokens.ShapeXS else LinDoTokens.ShapeS,
            containerColor = palette.elevatedCardSurface, tonalElevation = 0.dp) {
            if (result.isNotEmpty()) {
                SelectionContainer { Text(result, Modifier.padding(14.dp).widthIn(max = 260.dp), color = palette.inkPrimary) }
            } else {
                fun copy(text: String) {
                    result = runCatching { clipboard.setText(AnnotatedString(text)); platformCopy("已复制", "Đã sao chép") }.getOrElse { text }
                    if (result == platformCopy("已复制", "Đã sao chép")) menu = false
                }
                DropdownMenuItem(text = { Text(platformCopy("复制页面链接", "Sao chép liên kết trang"), color = palette.inkPrimary, fontSize = LinDoTokens.Sub) },
                    leadingIcon = { Icon(LinDoIcons.Link, null, Modifier.size(17.dp), palette.inkSecondary) },
                    onClick = { copy(item.url) })
                DropdownMenuItem(text = { Text(platformCopy("复制为 Markdown", "Sao chép dạng Markdown"), color = palette.inkPrimary, fontSize = LinDoTokens.Sub) },
                    leadingIcon = { Icon(LinDoIcons.Code, null, Modifier.size(17.dp), palette.inkSecondary) },
                    onClick = { copy(item.markdown()) })
            }
        }
    }
}

@Composable
internal fun FeaturePicker(selected: String, insert: (String) -> Unit) {
    val palette = LocalPalette.current
    var query by remember { mutableStateOf("") }
    val items = NativeFeature.entries.filter { (it.path + it.terms + it.slug).contains(query.trim(), true) }
    Column(Modifier.fillMaxWidth().heightIn(max = 360.dp).padding(horizontal = 12.dp)) {
        LinDoCompactField(query, { query = it }, platformCopy("搜索功能", "Tìm tính năng"), "feature-search", platformCopy("搜索功能", "Tìm tính năng"),
            modifier = Modifier.padding(bottom = 6.dp), search = true)
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (items.isEmpty()) Text(platformCopy("未找到对应功能", "Không tìm thấy tính năng phù hợp"), Modifier.padding(12.dp),
                fontSize = LinDoTokens.Sub, color = palette.inkSecondary)
            items.forEach { item ->
                val icon = when (item) {
                    NativeFeature.BETA -> LinDoIcons.Download
                    NativeFeature.NETWORK -> LinDoIcons.Globe
                    NativeFeature.DIAGNOSTICS -> LinDoIcons.FileText
                    NativeFeature.APPEARANCE -> LinDoIcons.Layers
                    NativeFeature.APPS -> LinDoIcons.AppsGrid
                    NativeFeature.SHORTCUTS -> LinDoIcons.Terminal
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { insert(item.markdown(selected)) }
                    .padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(icon, null, Modifier.size(18.dp), palette.inkSecondary)
                    Text(item.path.substringAfter(" → "), Modifier.weight(1f), color = palette.inkPrimary,
                        fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(item.path.substringBefore(" → "), color = palette.inkSecondary, fontSize = LinDoTokens.Meta)
                }
            }
        }
    }
}

@Composable
internal fun BetaCheckPrompt(close: () -> Unit, feedback: (String?) -> Unit) {
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    SettingsConfirmation(
        title = platformCopy("体验 Beta 测试版", "Dùng thử bản Beta"),
        subtitle = "v${do_.linux.lindo.core.diagnostics.LinDoDiagnosticLogger.APP_VERSION_NAME}",
        confirmLabel = platformCopy("检查 Beta 版本", "Kiểm tra bản Beta"),
        busy = checking,
        showCloseIcon = true,
        titleAction = { CopyFeatureLink(NativeFeature.BETA) },
        onDismiss = close,
        onConfirm = {
            if (!checking && !AppUpdateManager.downloading && !AppUpdateManager.betaChecking) {
                checking = true
                feedback(null)
                scope.launch {
                    try {
                        AppUpdateManager.checkBetaUpdate().onSuccess { info ->
                            when {
                                info.hasUpdate -> AppUpdateManager.openBetaDownloadDialog(info)
                                info.latestVersionName.isNotBlank() && do_.linux.lindo.core.diagnostics.LinDoDiagnosticLogger.APP_VERSION_NAME.contains('-') ->
                                    feedback(platformCopy("当前已是最新测试版", "Đang dùng bản thử nghiệm mới nhất"))
                                else -> feedback(platformCopy("当前暂无可用的新版 Beta 测试版", "Hiện chưa có bản Beta mới"))
                            }
                        }.onFailure { feedback(AppUpdateManager.checkFailureLabel(it, platformCopy("检查失败，请稍后重试", "Kiểm tra thất bại, vui lòng thử lại sau"))) }
                    } finally { checking = false; close() }
                }
            }
        }
    ) {
        Text(
            text = platformCopy("抢先体验尚未正式发布的新功能与问题修复。测试版仅在此手动检查获取，不会触发全局更新打扰；正式版发布后可随时平滑覆盖升级，不影响本地数据。", "Dùng thử sớm tính năng mới và bản sửa lỗi chưa phát hành chính thức. Bản thử nghiệm chỉ kiểm tra thủ công ở đây, không làm phiền cập nhật toàn cục; khi bản chính thức ra có thể nâng cấp đè mượt mà, không ảnh hưởng dữ liệu."),
            color = LocalPalette.current.inkSecondary,
            fontSize = 13.5.sp,
            lineHeight = 20.sp
        )
    }
}

@Composable
internal fun FeatureOverlay(
    item: NativeFeature?, style: LinDoVisualStyle, selectStyle: (LinDoVisualStyle) -> Unit,
    onDiagnosticChat: ((Int) -> Unit)? = null, close: () -> Unit
) {
    var feedback by remember { mutableStateOf<String?>(null) }
    feedback?.let { text ->
        SettingsPanel(platformCopy("Beta 版本", "Bản Beta"), onDismiss = { feedback = null }, showCloseIcon = true) {
            Text(text, color = LocalPalette.current.inkSecondary, fontSize = LinDoTokens.Sub)
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                SettingsAction(platformCopy("知道了", "Đã hiểu"), { feedback = null }, primary = true)
            }
        }
    }
    when (item) {
        null -> Unit
        NativeFeature.BETA -> BetaCheckPrompt(close) { feedback = it }
        NativeFeature.DIAGNOSTICS -> DebugDiagnosticsSheet(onChat = onDiagnosticChat, onDismiss = close)
        else -> SettingsPanel(
            title = item.path.substringAfter(" → "),
            onDismiss = close,
            showCloseIcon = true,
            titleAction = { CopyFeatureLink(item) }
        ) {
            val palette = LocalPalette.current
            val controls = if (palette.subtleSurface == palette.elevatedCardSurface) palette.copy(
                subtleSurface = palette.inkPrimary.copy(alpha = 0.07f).compositeOver(palette.elevatedCardSurface)
            ) else palette
            CompositionLocalProvider(LocalPalette provides controls) {
                when (item) {
                    NativeFeature.NETWORK -> if (EchRoutingPolicy.snapshot.supported) {
                        NetworkRoutingSetting(initialExpanded = true)
                    } else Text(platformCopy("当前平台不支持网络设置", "Nền tảng này không hỗ trợ cài đặt mạng"), fontSize = LinDoTokens.Sub, color = LocalPalette.current.inkSecondary)
                    NativeFeature.APPEARANCE -> SettingsChoices(
                        options = LinDoVisualStyle.entries, selected = style, label = { it.label }, fillRow = true,
                        optionVisual = { option, tint ->
                            Icon(if (option == LinDoVisualStyle.LIGHTWEIGHT) LinDoIcons.Layers else LinDoIcons.Sparkles,
                                null, Modifier.size(15.dp), tint)
                        }, onSelect = selectStyle
                    )
                    NativeFeature.SHORTCUTS -> Text(platformCopy("请在电脑端打开「我的 → 操作快捷键」。", "Hãy mở «Của tôi → Phím tắt» trên máy tính."),
                        fontSize = LinDoTokens.Sub, color = LocalPalette.current.inkSecondary)
                    else -> Text(item.path)
                }
            }
        }
    }
}

@Composable
internal fun GuestWelcomeChoice(browse: () -> Unit) {
    val palette = LocalPalette.current
    var rememberChoice by remember { mutableStateOf(false) }
    if (GuestStartup.deferred) {
        Text(platformCopy("暂时无法读取账号，请解锁设备后返回重试。", "Chưa đọc được tài khoản, hãy mở khóa thiết bị rồi quay lại thử."), color = palette.inkSecondary, fontSize = 13.sp)
        return
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = 48.dp).clickable { rememberChoice = !rememberChoice },
            verticalAlignment = Alignment.CenterVertically) {
            Checkbox(rememberChoice, null, Modifier.padding(end = 8.dp))
            Text(platformCopy("下次打开直接看帖", "Lần sau mở thẳng vào bài viết"), color = palette.inkSecondary, fontSize = 13.sp)
        }
        TextButton(onClick = {
            if (GuestStartup.deferred || do_.linux.lindo.core.network.SavedAccounts.busy) return@TextButton
            GuestStartup.select(if (rememberChoice) GuestChoice.BROWSE else GuestChoice.WELCOME)
            browse()
        }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(platformCopy("先逛逛", "Xem trước đã"), color = palette.activeChipText, fontSize = 14.sp)
        }
    }
}

@Composable
internal fun GuestPreferenceRow() {
    SettingsToggleRow(
        icon = LinDoIcons.User,
        title = platformCopy("下次打开直接看帖", "Lần sau mở thẳng vào bài viết"),
        checked = GuestStartup.choice == GuestChoice.BROWSE,
        info = platformCopy("未登录时打开应用直接进入首页看帖，跳过欢迎登录引导页。", "Khi chưa đăng nhập, mở ứng dụng vào thẳng trang chủ xem bài, bỏ qua trang chào đăng nhập.")
    ) {
        GuestStartup.select(if (it) GuestChoice.BROWSE else GuestChoice.WELCOME)
    }
}

@Composable
internal fun featureUriHandler(open: (NativeFeature) -> Unit): androidx.compose.ui.platform.UriHandler {
    val base = androidx.compose.ui.platform.LocalUriHandler.current
    val latest by rememberUpdatedState(open)
    return remember(base) {
        object : androidx.compose.ui.platform.UriHandler {
            override fun openUri(uri: String) {
                resolveFeature(uri)?.let { latest(it) } ?: base.openUri(uri)
            }
        }
    }
}

@Composable
internal fun rememberUpdatedFeatureOpen(open: (NativeFeature) -> Unit): (NativeFeature) -> Unit {
    val action by rememberUpdatedState(open)
    return remember { { item -> action(item) } }
}
