package do_.linux.lindo.ui
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.theme.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.copy.LinDoMessagesCopy
import do_.linux.lindo.core.diagnostics.DiagnosticCategory
import do_.linux.lindo.core.diagnostics.DiagnosticTimeRange
import do_.linux.lindo.core.diagnostics.LinDoDiagnosticLogger
import do_.linux.lindo.core.links.NativeFeature
import do_.linux.lindo.core.network.DiagnosticSendException
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.session.UserApiKeyAuthManager
import do_.linux.lindo.core.site.AuthorFeedbackSpec
import do_.linux.lindo.ui.components.LinDoIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

@Composable
internal fun rememberDebugUnlockTapState(
    requiredTaps: Int = 7,
    tapWindowMs: Long = 2_400L,
    onUnlocked: () -> Unit
): Pair<String?, () -> Unit> {
    var tapCount by remember { mutableIntStateOf(0) }
    var lastTapAtMs by remember { mutableLongStateOf(0L) }
    var countdownHint by remember { mutableStateOf<String?>(null) }
    val latestOnUnlocked by rememberUpdatedState(onUnlocked)

    LaunchedEffect(tapCount) {
        if (tapCount in 4 until requiredTaps) {
            delay(tapWindowMs)
            countdownHint = null
            tapCount = 0
        }
    }

    val onTap: () -> Unit = {
        val now = System.currentTimeMillis()
        val nextCount = if (now - lastTapAtMs <= tapWindowMs) tapCount + 1 else 1
        lastTapAtMs = now
        if (nextCount >= requiredTaps) {
            tapCount = 0
            countdownHint = null
            LinDoDiagnosticLogger.info(
                DiagnosticCategory.SYSTEM,
                "DebugMode",
                "User unlocked DebugDiagnosticsSheet via consecutive version taps"
            )
            latestOnUnlocked()
        } else {
            tapCount = nextCount
            if (nextCount >= 4) {
                countdownHint = LinDoMessagesCopy.TAP_UNLOCK_DIAGNOSTICS_HINT.format(requiredTaps - nextCount)
            }
        }
    }
    return countdownHint to onTap
}

@Composable
internal fun ClearCacheOptionsDialog(onDismiss: () -> Unit, onClearCache: suspend () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LinDoConfirmDialog(
        title = platformCopy("清理缓存？", "Xóa bộ nhớ đệm?"),
        confirmLabel = platformCopy("清理", "Xóa"),
        detail = platformCopy("图片与临时数据将重新加载。\n账号和草稿会保留。", "Hình ảnh và dữ liệu tạm sẽ được tải lại.\\\\\\\\nTài khoản và bản nháp được giữ nguyên."),
        busy = busy,
        error = error,
        onDismiss = onDismiss,
        onConfirm = {
            if (!busy) {
                busy = true
                error = null
                scope.launch {
                    try {
                        onClearCache()
                        onDismiss()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        error = platformCopy("清理未完成，请重试", "Chưa xóa xong, hãy thử lại")
                    } finally {
                        busy = false
                    }
                }
            }
        }
    )
}

@Composable
private fun DiagnosticTimeRangeGrid(
    selected: DiagnosticTimeRange,
    enabled: Boolean,
    onSelect: (DiagnosticTimeRange) -> Unit
) {
    val p = LocalPalette.current
    val outerShape = if (p.isLightweight) RectangleShape else RoundedCornerShape(10.dp)
    val chipShape = if (p.isLightweight) RectangleShape else RoundedCornerShape(7.dp)

    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(platformCopy("时间范围", "Khoảng thời gian"), fontSize = 12.sp, fontWeight = FontWeight.Medium, color = p.inkTertiary)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(outerShape)
                .background(p.subtleSurface)
                .padding(3.dp)
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            DiagnosticTimeRange.entries.chunked(3).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    row.forEach { option ->
                        val active = option == selected
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 34.dp)
                                .clip(chipShape)
                                .background(if (active) p.cardSurface else Color.Transparent)
                                .then(
                                    if (active && p.isLightweight) {
                                        Modifier.border(0.5.dp, p.hairline, chipShape)
                                    } else {
                                        Modifier
                                    }
                                )
                                .pointerHoverIcon(PointerIcon.Hand)
                                .selectable(
                                    selected = active,
                                    enabled = enabled,
                                    role = Role.RadioButton,
                                    onClick = { onSelect(option) }
                                )
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = option.label,
                                fontSize = 12.5.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (active) p.activeChipText else p.inkSecondary,
                                textAlign = TextAlign.Center,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

private suspend fun saveDiagnosticFile(fileName: String, report: String): Pair<Boolean, String>? =
    suspendCancellableCoroutine { pending ->
        val handled = LinDoDiagnosticLogger.requestExport(fileName, report) { saved, message ->
            if (pending.isActive) pending.resume(saved to message)
        }
        if (!handled && pending.isActive) pending.resume(null)
    }

private data class DiagnosticNotice(
    val message: String,
    val success: Boolean = false,
    val isError: Boolean = false
)

/**
 * 精简版一键诊断日志导出弹窗（对齐 Lindo 统一弹窗设计语言，无需展示逐条原始日志流）：
 * - 聚焦时间范围筛选、隐私自动脱敏说明、可选发送给作者与轻量清空本地日志。
 */
@Composable
internal fun DebugDiagnosticsSheet(
    onChat: ((Int) -> Unit)? = null,
    onExportNotice: ((String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val palette = LocalPalette.current
    val logVer = LinDoDiagnosticLogger.logVersion
    val hasEntries = remember(logVer) { LinDoDiagnosticLogger.snapshotEntries(null).isNotEmpty() }

    val scope = rememberCoroutineScope()
    var sheetActive by remember { mutableStateOf(true) }
    DisposableEffect(Unit) { onDispose { sheetActive = false } }
    val currentDismiss by rememberUpdatedState(onDismiss)
    val currentChat by rememberUpdatedState(onChat)
    val currentExportNotice by rememberUpdatedState(onExportNotice)

    val owner = remember { LinuxDoRepository.diagnosticSender() }
    val generation = remember { UserApiKeyAuthManager.sessionGeneration }
    val canSend = owner != null && onChat != null

    var range by remember { mutableStateOf(DiagnosticTimeRange.ALL) }
    var share by remember(canSend) { mutableStateOf(canSend) }
    var exporting by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<DiagnosticNotice?>(null) }

    val requestDismiss = { if (!exporting && !sending) onDismiss() }

    LaunchedEffect(statusBanner) {
        val current = statusBanner
        if (current != null && !sending && !current.isError) {
            delay(2_800L)
            statusBanner = null
        }
    }

    fun triggerExport() {
        if (exporting || sending) return
        exporting = true
        statusBanner = null
        val shouldShare = share && canSend
        val selectedRange = range
        scope.launch {
            var saved = false
            try {
                val report = LinDoDiagnosticLogger.buildExportReport(selectedRange)
                val name = LinDoDiagnosticLogger.defaultExportFileName()
                val result = saveDiagnosticFile(name, report)
                if (result == null) {
                    if (sheetActive) {
                        statusBanner = DiagnosticNotice(
                            if (shouldShare) platformCopy("导出失败，未发送", "Xuất thất bại, chưa gửi") else platformCopy("导出失败", "Xuất thất bại"),
                            isError = true
                        )
                    }
                    return@launch
                }
                saved = result.first
                if (!saved) {
                    if (sheetActive) {
                        statusBanner = DiagnosticNotice(result.second, success = false, isError = true)
                    }
                    return@launch
                }
                if (!shouldShare || owner == null || currentChat == null) {
                    if (sheetActive) {
                        currentExportNotice?.invoke(result.second)
                        currentDismiss()
                    }
                    return@launch
                }
                sending = true
                if (sheetActive) statusBanner = DiagnosticNotice(platformCopy("正在发送…", "Đang gửi…"))
                val channel = withContext(NonCancellable) {
                    LinuxDoRepository.sendDiagnosticReport(owner, generation, name, report)
                }
                if (!sheetActive) return@launch
                ensureActive()
                if (generation != UserApiKeyAuthManager.sessionGeneration || owner != LinuxDoRepository.diagnosticSender()) {
                    statusBanner = DiagnosticNotice(platformCopy("已导出并发送，账号已切换", "Đã xuất và gửi, tài khoản đã thay đổi"), isError = true)
                    return@launch
                }
                statusBanner = DiagnosticNotice(platformCopy("已发送", "Đã gửi"), success = true)
                currentDismiss()
                currentChat?.invoke(channel)
            } catch (e: DiagnosticSendException) {
                if (sheetActive) statusBanner = DiagnosticNotice(e.notice, isError = true)
            } catch (cancelled: CancellationException) {
                ensureActive()
                if (sheetActive) {
                    statusBanner = DiagnosticNotice(
                        if (saved) platformCopy("已导出，账号已切换", "Đã xuất, tài khoản đã thay đổi") else platformCopy("操作已取消", "Đã hủy thao tác"),
                        isError = saved
                    )
                }
            } catch (_: Exception) {
                if (sheetActive) {
                    statusBanner = DiagnosticNotice(if (saved) platformCopy("已导出，未发送", "Đã xuất, chưa gửi") else platformCopy("导出失败", "Xuất thất bại"), isError = true)
                }
            } finally {
                sending = false
                exporting = false
            }
        }
    }

    SettingsConfirmation(
        title = LinDoMessagesCopy.DIAGNOSTICS_SHEET_TITLE.text,
        confirmLabel = if (share && canSend) platformCopy("导出并发送", "Xuất và gửi") else platformCopy("导出", "Xuất"),
        busy = exporting || sending,
        showCloseIcon = true,
        confirmModifier = Modifier.testTag("diagnostic_export_confirm"),
        onDismiss = requestDismiss,
        onConfirm = ::triggerExport,
        titleAction = {
            CopyFeatureLink(NativeFeature.DIAGNOSTICS)
            if (hasEntries) {
                IconButton(
                    onClick = { showClearConfirm = !showClearConfirm },
                    enabled = !exporting && !sending,
                    modifier = Modifier.size(34.dp).testTag("debug_clear_logs_btn")
                ) {
                    Icon(
                        imageVector = LinDoIcons.Trash,
                        contentDescription = LinDoMessagesCopy.CLEAR_LOGS_ACTION.text,
                        modifier = Modifier.size(16.dp),
                        tint = palette.inkSecondary
                    )
                }
            }
        }
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().testTag("debug_diagnostics_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = platformCopy("选择时间范围导出本地运行日志用于排查异常，导出时会自动剔除 Cookie、Token 等隐私信息。", "Chọn khoảng thời gian để xuất nhật ký chạy cục bộ nhằm tìm sự cố; khi xuất sẽ tự loại bỏ Cookie, Token và thông tin riêng tư."),
                fontSize = 12.8.sp,
                lineHeight = 18.5.sp,
                color = palette.inkSecondary
            )

            AnimatedVisibility(visible = showClearConfirm) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(if (palette.isLightweight) 4.dp else 8.dp))
                        .background(palette.subtleSurface)
                        .padding(horizontal = 11.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = platformCopy("清空本地已记录的日志？", "Xóa nhật ký đã ghi cục bộ?"),
                        fontSize = 12.sp,
                        color = palette.inkSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = platformCopy("取消", "Hủy bỏ"),
                        fontSize = 12.sp,
                        color = palette.inkTertiary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable { showClearConfirm = false }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                    Text(
                        text = LinDoMessagesCopy.CLEAR_LOGS_ACTION.text,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFEF4444),
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable {
                                showClearConfirm = false
                                LinDoDiagnosticLogger.clearAllLogs()
                                statusBanner = DiagnosticNotice(
                                    LinDoMessagesCopy.CLEARED_ALL_DIAGNOSTIC_LOGS.text,
                                    success = true
                                )
                            }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            DiagnosticTimeRangeGrid(
                selected = range,
                enabled = !exporting && !sending,
                onSelect = { range = it }
            )

            if (canSend) {
                Column {
                    HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 42.dp)
                            .toggleable(
                                value = share,
                                enabled = !exporting && !sending,
                                role = Role.Checkbox
                            ) { share = it }
                            .padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Checkbox(
                            checked = share,
                            onCheckedChange = null,
                            colors = CheckboxDefaults.colors(
                                checkedColor = palette.publishBtnBg,
                                checkmarkColor = palette.publishBtnContent,
                                uncheckedColor = palette.inkTertiary
                            )
                        )
                        Text(
                            text = platformCopy("同时发送给 @${AuthorFeedbackSpec.AUTHOR_USERNAME}", "Đồng thời gửi cho @${AuthorFeedbackSpec.AUTHOR_USERNAME}"),
                            color = palette.inkPrimary,
                            fontSize = 13.5.sp
                        )
                    }
                }
            }

            AnimatedVisibility(visible = statusBanner != null) {
                statusBanner?.let { notice ->
                    val shape = RoundedCornerShape(if (palette.isLightweight) 4.dp else 8.dp)
                    val bgColor = if (notice.isError) Color(0x1AEF4444) else palette.subtleSurface
                    val borderColor = if (notice.isError) Color(0x66EF4444) else palette.hairline
                    val iconTint = when {
                        notice.isError -> Color(0xFFEF4444)
                        notice.success -> palette.activeChipText
                        else -> palette.inkSecondary
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { liveRegion = LiveRegionMode.Polite }
                            .clip(shape)
                            .background(bgColor)
                            .border(if (notice.isError) 1.dp else 0.5.dp, borderColor, shape)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(
                            imageVector = if (notice.success) LinDoIcons.Check else LinDoIcons.InfoCircle,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp).testTag(
                                if (notice.success) "diagnostic_status_success" else "diagnostic_status_info"
                            ),
                            tint = iconTint
                        )
                        Text(
                            text = notice.message,
                            fontSize = 12.5.sp,
                            fontWeight = if (notice.isError) FontWeight.Medium else FontWeight.Normal,
                            color = if (notice.isError) Color(0xFFEF4444) else palette.inkPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
