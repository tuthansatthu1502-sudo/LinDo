package do_.linux.lindo.ui
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.components.*
import do_.linux.lindo.ui.theme.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import do_.linux.lindo.core.update.AppUpdateManager
import do_.linux.lindo.core.update.MobileUpdateInfo
import do_.linux.lindo.ui.components.LinDoIcons
import kotlinx.coroutines.launch

@Composable
internal fun LindoAppUpdateNotice(info: MobileUpdateInfo, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val timeout = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
        15_000L, containsText = true, containsControls = true
    ) ?: 15_000L
    LaunchedEffect(info, timeout) {
        delay(timeout)
        AppUpdateManager.acknowledgeNotice(info)
    }
    Surface(
        modifier = modifier.widthIn(max = 380.dp),
        shape = RoundedCornerShape(16.dp),
        color = palette.cardSurface,
        border = androidx.compose.foundation.BorderStroke(0.5.dp, palette.hairline),
        shadowElevation = 6.dp
    ) {
        Row(
            Modifier.padding(start = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(LinDoIcons.Download, null, Modifier.size(17.dp), tint = palette.activeChipText)
            Spacer(Modifier.width(8.dp))
            Text(
                platformCopy("发现新版本 v${info.latestVersionName}", "Có phiên bản mới v${info.latestVersionName}"),
                modifier = Modifier.weight(1f, fill = false).semantics { liveRegion = LiveRegionMode.Polite },
                color = palette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
            )
            TextButton(onClick = { AppUpdateManager.openDialog() }, contentPadding = PaddingValues(8.dp)) {
                Text(platformCopy("查看", "Xem"), color = palette.activeChipText)
            }
            TextButton(onClick = { AppUpdateManager.acknowledgeNotice(info) }, contentPadding = PaddingValues(8.dp)) {
                Text(platformCopy("稍后", "Để sau"), color = palette.inkSecondary)
            }
        }
    }
}

@Composable
internal fun LindoAppUpdateDialog(
    info: MobileUpdateInfo,
    onOpenExternalUrl: (String) -> Unit
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val downloading = AppUpdateManager.downloading
    val progress = AppUpdateManager.progress
    val error = AppUpdateManager.errorMessage
    val readyToInstall = !info.isPrerelease && AppUpdateManager.cachedApkReady

    fun formatMb(bytes: Long): String {
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        val tenths = kotlin.math.round(mb * 10.0).toLong()
        return "${tenths / 10}.${tenths % 10} MB"
    }

    val fallbackUrl = info.apkUrl.ifBlank { AppUpdateManager.DOWNLOAD_PAGE_URL }
    val dialogShape = if (palette.isLightweight) LinDoTokens.ShapeXS else RoundedCornerShape(14.dp)

    Dialog(
        onDismissRequest = { if (!downloading) AppUpdateManager.dismissDialog() },
        properties = DialogProperties(
            dismissOnBackPress = !downloading,
            dismissOnClickOutside = !downloading,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .widthIn(max = 364.dp)
                .fillMaxWidth(),
            shape = dialogShape,
            color = palette.cardSurface,
            border = androidx.compose.foundation.BorderStroke(0.5.dp, palette.hairline),
            tonalElevation = 0.dp,
            shadowElevation = 14.dp
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .padding(start = 16.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (info.isPrerelease) {
                                platformCopy("Beta 测试版 v${info.latestVersionName}", "Bản thử nghiệm Beta v${info.latestVersionName}")
                            } else {
                                platformCopy("发现新版本 v${info.latestVersionName}", "Có phiên bản mới v${info.latestVersionName}")
                            },
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (info.isPrerelease) {
                            Text(
                                text = "BETA",
                                fontSize = 10.sp,
                                lineHeight = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.activeChipText,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(palette.activeChipBg)
                                    .padding(horizontal = 5.dp, vertical = 1.5.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = { onOpenExternalUrl(fallbackUrl) },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = LinDoIcons.ExternalLink,
                            contentDescription = platformCopy("在浏览器查看发布页", "Xem trang phát hành trên trình duyệt"),
                            modifier = Modifier.size(15.dp),
                            tint = palette.inkSecondary
                        )
                    }
                    IconButton(
                        onClick = { if (!downloading) AppUpdateManager.dismissDialog() },
                        enabled = !downloading,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = LinDoIcons.Close,
                            contentDescription = platformCopy("关闭", "Đóng"),
                            modifier = Modifier.size(16.dp),
                            tint = palette.inkSecondary
                        )
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)

                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Text(
                        text = buildString {
                            append(platformCopy("当前版本 v${info.currentVersionName}", "Phiên bản hiện tại v${info.currentVersionName}"))
                            if (readyToInstall) {
                                append(platformCopy(" · 安装包已就绪", " · Gói cài đã sẵn sàng"))
                            } else if (info.sizeBytes > 0L) {
                                append(" · ${formatMb(info.sizeBytes)}")
                            }
                        },
                        fontSize = 12.sp,
                        color = palette.inkTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (info.notes.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline.copy(alpha = 0.6f))
                        Spacer(Modifier.height(10.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 160.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            info.notes.forEach { line ->
                                Row(verticalAlignment = Alignment.Top) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 7.dp)
                                            .size(4.dp)
                                            .clip(CircleShape)
                                            .background(palette.inkTertiary)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = line,
                                        fontSize = 13.sp,
                                        lineHeight = 19.sp,
                                        color = palette.inkSecondary
                                    )
                                }
                            }
                        }
                    }

                    if (downloading) {
                        val pct = (progress?.percent ?: 2).coerceIn(2, 100)
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (pct >= 97) platformCopy("正在校验安装包…", "Đang kiểm tra gói cài đặt…") else platformCopy("正在下载更新…", "Đang tải bản cập nhật…"),
                                fontSize = 12.sp,
                                color = palette.inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "$pct%",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.inkPrimary
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { pct / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(CircleShape),
                            color = palette.brandGold,
                            trackColor = palette.subtleSurface
                        )
                    }

                    if (!error.isNullOrBlank()) {
                        val clipboardManager = LocalClipboardManager.current
                        var linkCopied by remember(error) { mutableStateOf(false) }
                        Spacer(Modifier.height(12.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0x14EF4444))
                                .padding(horizontal = 11.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = error,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = Color(0xFFEF4444)
                            )
                            Spacer(Modifier.height(5.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = platformCopy("使用浏览器下载安装包", "Tải bộ cài bằng trình duyệt"),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.brandGold,
                                    modifier = Modifier.clickable {
                                        onOpenExternalUrl(fallbackUrl)
                                    }
                                )
                                Text(
                                    text = if (linkCopied) platformCopy("已复制下载链接", "Đã sao chép liên kết tải") else platformCopy("复制下载链接", "Sao chép liên kết tải"),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.inkSecondary,
                                    modifier = Modifier.clickable {
                                        clipboardManager.setText(AnnotatedString(fallbackUrl))
                                        linkCopied = true
                                    }
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    if (downloading) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            SettingsAction(
                                label = platformCopy("更新中...", "Đang cập nhật…"),
                                onClick = {},
                                enabled = false
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SettingsAction(
                                label = platformCopy("稍后", "Để sau"),
                                onClick = { AppUpdateManager.dismissDialog() }
                            )
                            SettingsAction(
                                label = when {
                                    readyToInstall -> platformCopy("立即安装", "Cài đặt ngay")
                                    info.isPrerelease && !error.isNullOrBlank() -> platformCopy("重试下载", "Thử tải lại")
                                    else -> platformCopy("下载更新", "Tải bản cập nhật")
                                },
                                primary = true,
                                onClick = {
                                    scope.launch {
                                        AppUpdateManager.downloadAndInstall(
                                            info = info,
                                            onFallbackOpenBrowser = onOpenExternalUrl
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
