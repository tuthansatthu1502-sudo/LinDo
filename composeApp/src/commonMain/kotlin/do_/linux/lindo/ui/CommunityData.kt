package do_.linux.lindo.ui
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.components.*
import do_.linux.lindo.ui.theme.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.copy.isSiteVerificationError
import do_.linux.lindo.core.model.UserFullProfileSummary
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.session.UserApiKeyAuthManager
import do_.linux.lindo.ui.components.LinDoIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/** Calendar days since joining, including the registration day; server dates use UTC. */
internal fun communityMembershipDays(createdDate: String, today: LocalDate): Long? =
    runCatching { ChronoUnit.DAYS.between(LocalDate.parse(createdDate), today) + 1 }
        .getOrNull()?.takeIf { it > 0 }

@Composable
internal fun CommunityActivitySummary(profile: UserFullProfileSummary) {
    val values = buildList {
        communityMembershipDays(profile.createdAtText, LocalDate.now(ZoneOffset.UTC))?.let { add(platformCopy("加入天数", "Số ngày tham gia") to it.toString()) }
        profile.reportedDaysVisited?.let { add(platformCopy("累计访问", "Tổng lượt truy cập") to it.toString()) }
        profile.communityScore?.let { add(platformCopy("社区分数", "Điểm cộng đồng") to it.toString()) }
    }
    if (values.isEmpty()) return
    val palette = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        values.forEach { (label, value) ->
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(value, color = palette.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                Text(label, color = palette.inkTertiary, fontSize = 12.sp, lineHeight = 16.sp)
            }
        }
    }
}

@Composable
internal fun UserArchiveExportRow(username: String, onOpenMessages: () -> Unit, onOpenWeb: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val palette = LocalPalette.current
    val generation = UserApiKeyAuthManager.sessionGeneration
    var showConfirmDialog by remember(username, generation) { mutableStateOf(false) }
    var pending by remember(username, generation) { mutableStateOf(false) }
    var requested by rememberSaveable(username, generation) { mutableStateOf(false) }
    var quotaReached by rememberSaveable(username, generation) { mutableStateOf(false) }
    var error by remember(username, generation) { mutableStateOf<String?>(null) }
    fun request() {
        if (pending || requested || quotaReached) return
        pending = true
        error = null
        scope.launch {
            try {
                LinuxDoRepository.requestUserArchive()
                if (generation != UserApiKeyAuthManager.sessionGeneration) return@launch
                requested = true
                showConfirmDialog = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (generation == UserApiKeyAuthManager.sessionGeneration) {
                    val msg = failure.message ?: platformCopy("未能确认导出结果，请先查看私信", "Chưa xác nhận được kết quả xuất, hãy xem Tin nhắn riêng trước")
                    val isQuota = msg.contains(platformCopy("每天只能导出一次", "Chỉ có thể được xuất một lần mỗi ngày")) ||
                        msg.contains(platformCopy("一天只能", "Chỉ một ngày")) ||
                        msg.contains("once per day", ignoreCase = true) ||
                        msg.contains("24")
                    if (isQuota) {
                        quotaReached = true
                        showConfirmDialog = false
                    } else {
                        error = msg
                        showConfirmDialog = false
                    }
                }
            } finally {
                pending = false
            }
        }
    }
    LinDoSettingRow(
        icon = LinDoIcons.FileText,
        title = platformCopy("导出我的数据", "Xuất dữ liệu cá nhân"),
        value = when {
            pending -> platformCopy("正在申请…", "Đang gửi yêu cầu…")
            requested -> platformCopy("查看私信", "Xem tin nhắn riêng")
            quotaReached -> platformCopy("今日已申请 · 查看私信", "Hôm nay đã yêu cầu · Xem tin nhắn riêng")
            else -> ""
        },
        onClick = when {
            pending -> null
            requested || quotaReached -> onOpenMessages
            else -> ({ showConfirmDialog = true })
        }
    )
    if (requested) {
        Text(platformCopy("申请已提交。归档生成后将通过站内私信发送下载链接（包含发帖、互动与逐日访问记录）。", "Đã gửi yêu cầu. Bạn sẽ nhận được liên kết tải qua tin nhắn riêng, gồm lịch sử đăng bài, tương tác và truy cập hằng ngày."),
            Modifier.padding(horizontal = LinDoTokens.PageHorizontalPadding, vertical = 8.dp),
            color = palette.inkTertiary, fontSize = 12.sp, lineHeight = 18.sp)
    } else if (quotaReached) {
        Row(Modifier.fillMaxWidth().padding(horizontal = LinDoTokens.PageHorizontalPadding, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(platformCopy("今日已申请过个人数据导出（社区限制每 24 小时 1 次），请前往站内私信查收下载链接。", "Bạn đã yêu cầu xuất dữ liệu trong 24 giờ qua. Hãy kiểm tra liên kết tải trong tin nhắn riêng."),
                Modifier.weight(1f), color = palette.inkTertiary, fontSize = 12.sp, lineHeight = 18.sp)
            TextButton(onClick = onOpenMessages) {
                Text(platformCopy("查看私信", "Xem tin nhắn riêng"), color = palette.activeChipText, fontSize = 12.sp)
            }
        }
    }
    error?.let { message ->
        val needsVerification = message.isSiteVerificationError()
        Row(Modifier.fillMaxWidth().padding(horizontal = LinDoTokens.PageHorizontalPadding, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(message, Modifier.weight(1f), color = palette.inkSecondary, fontSize = 12.sp, lineHeight = 18.sp)
            TextButton(onClick = { if (needsVerification) onOpenWeb("https://linux.do/challenge#lindo-verify") else onOpenMessages() }) {
                Text(if (needsVerification) platformCopy("去验证", "để xác minh") else platformCopy("查看私信", "Xem tin nhắn riêng"), color = palette.activeChipText, fontSize = 12.sp)
            }
        }
    }
    if (showConfirmDialog) {
        LinDoConfirmDialog(
            title = platformCopy("确认导出个人数据？", "Xuất dữ liệu cá nhân?"),
            confirmLabel = if (pending) platformCopy("正在申请…", "Đang gửi yêu cầu…") else platformCopy("确认导出", "Xác nhận xuất"),
            detail = platformCopy("社区将在后台打包你的个人数据归档（包含发帖、互动、书签与逐日访问记录），生成完成后会通过「站内私信」发送下载链接给你。\n\n注：社区限制每 24 小时仅可申请导出 1 次。", "Cộng đồng sẽ đóng gói dữ liệu cá nhân của bạn trong nền (gồm bài viết, tương tác, dấu trang và lịch sử truy cập theo ngày). Khi xong, liên kết tải sẽ được gửi qua «Tin nhắn riêng».\\n\\nLưu ý: mỗi 24 giờ chỉ được yêu cầu xuất 1 lần."),
            busy = pending,
            onDismiss = { if (!pending) showConfirmDialog = false },
            onConfirm = ::request
        )
    }
}
