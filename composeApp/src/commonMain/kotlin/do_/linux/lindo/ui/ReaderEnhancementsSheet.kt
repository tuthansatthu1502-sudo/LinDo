package do_.linux.lindo.ui
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.theme.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import do_.linux.lindo.core.diagnostics.LinDoDiagnosticLogger
import do_.linux.lindo.core.model.PostItemModel
import do_.linux.lindo.core.model.PostRevisionDetail
import do_.linux.lindo.core.model.ReactionUserGroup
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.render.DiscourseAstParser
import do_.linux.lindo.core.render.PostBlockNode
import do_.linux.lindo.core.site.AuthorFeedbackSpec
import do_.linux.lindo.ui.components.LinDoIcons
import do_.linux.lindo.ui.components.SmartAvatar
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.launch

/**
 * 私信作者反馈弹窗：直接向 @jedilus 发送站内私信，支持问题分类、附带客户端版本信息与匿名化诊断摘要。
 */
@Composable
internal fun AuthorFeedbackDialog(
    onDismiss: () -> Unit,
    onSentSuccess: (topicId: Int?) -> Unit = {}
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    var category by remember { mutableStateOf(AuthorFeedbackSpec.Category.BUG) }
    var subject by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var includeDeviceInfo by remember { mutableStateOf(true) }
    var includeDiagnostic by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = { if (!sending) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth(0.93f)
                .clip(RoundedCornerShape(16.dp))
                .background(palette.cardSurface)
                .border(0.5.dp, palette.hairline, RoundedCornerShape(16.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        platformCopy("私信作者反馈", "Nhắn riêng góp ý cho tác giả"),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.inkPrimary
                    )
                    Text(
                        platformCopy("通过 LINUX DO 站内私信直达 @${AuthorFeedbackSpec.AUTHOR_USERNAME}", "Gửi tin nhắn riêng trên LINUX DO tới @${AuthorFeedbackSpec.AUTHOR_USERNAME}"),
                        fontSize = 12.sp,
                        color = palette.inkTertiary
                    )
                }
                IconButton(onClick = { if (!sending) onDismiss() }) {
                    Icon(LinDoIcons.Close, platformCopy("关闭", "Đóng"), tint = palette.inkSecondary, modifier = Modifier.size(18.dp))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AuthorFeedbackSpec.Category.entries.forEach { item ->
                    val selected = item == category
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (selected) palette.activeChipBg else palette.subtleSurface)
                            .clickable(enabled = !sending) { category = item }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = item.label,
                            fontSize = 12.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) palette.activeChipText else palette.inkSecondary
                        )
                    }
                }
            }

            OutlinedTextField(
                value = subject,
                onValueChange = { subject = it; errorMsg = null },
                enabled = !sending,
                singleLine = true,
                label = { Text(platformCopy("反馈主题", "Chủ đề góp ý"), fontSize = 12.5.sp) },
                placeholder = { Text(platformCopy("简述问题或建议（至少 4 个字）", "Mô tả ngắn vấn đề hoặc góp ý (ít nhất 4 ký tự)"), fontSize = 13.sp) },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = body,
                onValueChange = { body = it; errorMsg = null },
                enabled = !sending,
                minLines = 4,
                maxLines = 7,
                label = { Text(platformCopy("详细说明", "Chi tiết"), fontSize = 12.5.sp) },
                placeholder = { Text(platformCopy("请描述复现步骤、现象或期望效果（支持 Markdown）…", "Mô tả các bước tái hiện, hiện tượng hoặc kết quả mong muốn (hỗ trợ Markdown)…"), fontSize = 13.sp) },
                modifier = Modifier.fillMaxWidth()
            )

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable(enabled = !sending) { includeDeviceInfo = !includeDeviceInfo },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = includeDeviceInfo, onCheckedChange = { includeDeviceInfo = it }, enabled = !sending)
                    Text(platformCopy("附带客户端版本与系统环境（便于定位）", "Gửi kèm phiên bản ứng dụng và thông tin hệ thống"), fontSize = 12.5.sp, color = palette.inkSecondary)
                }
                Row(
                    modifier = Modifier.fillMaxWidth().clickable(enabled = !sending) { includeDiagnostic = !includeDiagnostic },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = includeDiagnostic, onCheckedChange = { includeDiagnostic = it }, enabled = !sending)
                    Text(platformCopy("附带最近诊断摘要（已自动脱敏，不含 Cookie）", "Gửi kèm tóm tắt chẩn đoán gần đây (đã ẩn dữ liệu nhạy cảm, không chứa cookie)"), fontSize = 12.5.sp, color = palette.inkSecondary)
                }
            }

            if (errorMsg != null) {
                Text(errorMsg.orEmpty(), fontSize = 12.5.sp, color = Color(0xFFEF4444))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(enabled = !sending, onClick = onDismiss) {
                    Text(platformCopy("取消", "Hủy bỏ"), color = palette.inkSecondary)
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    enabled = !sending && subject.trim().length >= 3 && body.trim().length >= 5,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.brandGold,
                        contentColor = palette.onAccent
                    ),
                    onClick = {
                        sending = true
                        errorMsg = null
                        scope.launch {
                            val platformName = System.getProperty("os.name").orEmpty().ifBlank { "Android" }
                            val diagSummary = if (includeDiagnostic) {
                                runCatching {
                                    LinDoDiagnosticLogger.redactSecrets(
                                        LinDoDiagnosticLogger.buildExportReport().takeLast(2000)
                                    )
                                }.getOrNull()
                            } else null
                            val (title, rawBody) = AuthorFeedbackSpec.buildPayload(
                                category = category,
                                subject = subject,
                                body = body,
                                appVersion = LinDoDiagnosticLogger.APP_VERSION_DISPLAY,
                                platformInfo = platformName,
                                includeDeviceInfo = includeDeviceInfo,
                                diagnosticSnippet = diagSummary
                            )
                            val result = runCatching {
                                LinuxDoRepository.sendPrivateMessageDetailed(
                                    targetUsernames = AuthorFeedbackSpec.AUTHOR_USERNAME,
                                    title = title,
                                    rawMarkdown = rawBody
                                )
                            }.getOrNull()
                            sending = false
                            if (result != null && result.isSuccess) {
                                onSentSuccess(result.topicId)
                                onDismiss()
                            } else {
                                errorMsg = result?.errorMessage ?: platformCopy("发送未成功，请确认已登录并稍后重试", "Gửi chưa thành công, hãy kiểm tra đã đăng nhập và thử lại sau")
                            }
                        }
                    }
                ) {
                    Text(if (sending) platformCopy("发送中…", "Đang gửi…") else platformCopy("发送私信反馈", "Góp ý qua tin nhắn riêng"), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/**
 * 楼层编辑历史弹窗 (`GET /posts/{id}/revisions/{rev|latest}.json`)
 */
@Composable
internal fun PostRevisionsDialog(
    postId: Int,
    onDismiss: () -> Unit
) {
    val palette = LocalPalette.current
    var revision by remember(postId) { mutableStateOf<Int?>(null) }
    var detail by remember(postId) { mutableStateOf<PostRevisionDetail?>(null) }
    var loading by remember(postId) { mutableStateOf(true) }
    var errorMsg by remember(postId) { mutableStateOf<String?>(null) }

    LaunchedEffect(postId, revision) {
        loading = true
        errorMsg = null
        val fetched = runCatching { LinuxDoRepository.fetchPostRevisions(postId, revision) }.getOrNull()
        if (fetched != null) {
            detail = fetched
        } else {
            errorMsg = platformCopy("无法加载该楼层编辑记录（可能无查看权限或网络异常）", "Không tải được lịch sử sửa của tầng này (có thể không có quyền xem hoặc lỗi mạng)")
        }
        loading = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth(0.93f)
                .heightIn(max = 600.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(palette.cardSurface)
                .border(0.5.dp, palette.hairline, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = detail?.let { platformCopy("编辑历史 · v${it.currentRevision} / ${it.versionCount}", "Lịch sử sửa · v${it.currentRevision} / ${it.versionCount}") } ?: platformCopy("编辑历史", "Lịch sử sửa"),
                    modifier = Modifier.weight(1f),
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.inkPrimary
                )
                IconButton(onClick = onDismiss) {
                    Icon(LinDoIcons.Close, platformCopy("关闭", "Đóng"), tint = palette.inkSecondary, modifier = Modifier.size(18.dp))
                }
            }

            when {
                loading -> Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(strokeWidth = 2.dp, color = palette.brandGold)
                }
                errorMsg != null -> Text(errorMsg.orEmpty(), color = palette.inkSecondary, fontSize = 13.sp)
                detail != null -> {
                    val rev = detail!!
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmartAvatar(username = rev.username, avatarTemplate = rev.avatarTemplate, animatedAvatar = null, size = 28.dp, enableAnimations = false)
                        Column(Modifier.weight(1f)) {
                            Text(rev.displayName?.ifBlank { rev.username } ?: rev.username, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = palette.inkPrimary)
                            Text(rev.createdAtText, fontSize = 11.5.sp, color = palette.inkTertiary)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(enabled = rev.previousRevision != null, onClick = { revision = rev.previousRevision }) {
                                Text(platformCopy("上一版", "Phiên bản trước"), fontSize = 12.sp)
                            }
                            TextButton(enabled = rev.nextRevision != null, onClick = { revision = rev.nextRevision }) {
                                Text(platformCopy("下一版", "Phiên bản tiếp theo"), fontSize = 12.sp)
                            }
                        }
                    }
                    if (!rev.editReason.isNullOrBlank()) {
                        Text(
                            text = platformCopy("编辑原因：${rev.editReason}", "Lý do sửa: ${rev.editReason}"),
                            fontSize = 12.5.sp,
                            color = palette.activeChipText,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.subtleSurface)
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                    val diffAnnotated = remember(rev.bodyChangesHtml, rev.titleChangesHtml, palette.isDark, palette.inkPrimary) {
                        buildRevisionDiffAnnotatedString(
                            titleChangesHtml = rev.titleChangesHtml,
                            bodyChangesHtml = rev.bodyChangesHtml,
                            isDark = palette.isDark,
                            baseColor = palette.inkPrimary
                        )
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.subtleSurface)
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp)
                    ) {
                        Text(
                            text = diffAnnotated,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            color = palette.inkPrimary,
                            modifier = Modifier.testTag("post_revision_diff_text")
                        )
                    }
                }
            }
        }
    }
}

/**
 * 表态成员查看弹窗 (`GET /discourse-reactions/posts/{id}/reactions-users.json`)
 */
@Composable
internal fun ReactionUsersDialog(
    postId: Int,
    onInspectUser: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalPalette.current
    var groups by remember(postId) { mutableStateOf<List<ReactionUserGroup>>(emptyList()) }
    var selectedGroupId by remember(postId) { mutableStateOf<String?>(null) }
    var loading by remember(postId) { mutableStateOf(true) }

    LaunchedEffect(postId) {
        loading = true
        val fetched = runCatching { LinuxDoRepository.fetchReactionUsers(postId) }.getOrDefault(emptyList())
        groups = fetched
        selectedGroupId = fetched.firstOrNull()?.id
        loading = false
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth(0.9f)
                .heightIn(max = 480.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(palette.cardSurface)
                .border(0.5.dp, palette.hairline, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(platformCopy("表态成员", "Người đã bày tỏ cảm xúc"), modifier = Modifier.weight(1f), fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, color = palette.inkPrimary)
                IconButton(onClick = onDismiss) {
                    Icon(LinDoIcons.Close, platformCopy("关闭", "Đóng"), tint = palette.inkSecondary, modifier = Modifier.size(18.dp))
                }
            }
            when {
                loading -> Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(strokeWidth = 2.dp, color = palette.brandGold)
                }
                groups.isEmpty() -> Text(platformCopy("暂无可展示的表态成员", "Chưa có người bày tỏ cảm xúc để hiển thị"), fontSize = 13.sp, color = palette.inkTertiary)
                else -> {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        groups.forEach { g ->
                            val active = g.id == selectedGroupId
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (active) palette.activeChipBg else palette.subtleSurface)
                                    .clickable { selectedGroupId = g.id }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = "${g.id} · ${g.count}",
                                    fontSize = 12.sp,
                                    color = if (active) palette.activeChipText else palette.inkSecondary,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                        }
                    }
                    val activeUsers = groups.firstOrNull { it.id == selectedGroupId }?.users.orEmpty()
                    LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(activeUsers, key = { it.username }) { user ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        onDismiss()
                                        onInspectUser(user.username)
                                    }
                                    .padding(vertical = 4.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SmartAvatar(username = user.username, avatarTemplate = user.avatarTemplate, animatedAvatar = null, size = 32.dp, enableAnimations = false)
                                Column(Modifier.weight(1f)) {
                                    Text(user.displayName?.ifBlank { user.username } ?: user.username, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = palette.inkPrimary)
                                    Text("@${user.username}", fontSize = 11.5.sp, color = palette.inkTertiary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 书签备注与自定义提醒设置弹窗 (`POST /bookmarks.json` / `PUT /bookmarks/{id}.json`)
 */
@Composable
internal fun BookmarkReminderDialog(
    post: PostItemModel,
    onDismiss: () -> Unit,
    onSaved: (bookmarkId: Int?, name: String?, reminderAt: String?) -> Unit
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    var note by remember(post.id) { mutableStateOf(post.bookmarkName.orEmpty()) }
    var reminderChoice by remember(post.id) { mutableStateOf(0) } // 0=无, 1=1小时, 2=24小时, 3=3天
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = { if (!busy) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth(0.9f)
                .clip(RoundedCornerShape(16.dp))
                .background(palette.cardSurface)
                .border(0.5.dp, palette.hairline, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (post.bookmarkedByMe) platformCopy("编辑书签提醒 (#${post.postNumber} 楼)", "Sửa nhắc nhở dấu trang (tầng #${post.postNumber})") else platformCopy("收藏并设置提醒 (#${post.postNumber} 楼)", "Lưu và đặt nhắc nhở (tầng #${post.postNumber})"),
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.inkPrimary
            )
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                enabled = !busy,
                singleLine = true,
                label = { Text(platformCopy("书签备注（选填）", "Ghi chú dấu trang (không bắt buộc)"), fontSize = 12.5.sp) },
                placeholder = { Text(platformCopy("例如：周末回看部署配置", "Ví dụ: Cuối tuần xem lại cấu hình triển khai"), fontSize = 13.sp) },
                modifier = Modifier.fillMaxWidth()
            )
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to platformCopy("不提醒", "Không nhắc"), 1 to platformCopy("1 小时后", "Sau 1 giờ"), 2 to platformCopy("明天此时", "Giờ này ngày mai"), 3 to platformCopy("3 天后", "Sau 3 ngày")).forEach { (idx, label) ->
                    val selected = reminderChoice == idx
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) palette.activeChipBg else palette.subtleSurface)
                            .clickable(enabled = !busy) { reminderChoice = idx }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(label, fontSize = 12.sp, color = if (selected) palette.activeChipText else palette.inkSecondary)
                    }
                }
            }
            if (errorMsg != null) {
                Text(errorMsg.orEmpty(), fontSize = 12.sp, color = Color(0xFFEF4444))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (post.bookmarkedByMe && post.bookmarkId != null) {
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            busy = true
                            scope.launch {
                                val ok = runCatching { LinuxDoRepository.deleteBookmarkById(post.bookmarkId) }.getOrDefault(false)
                                busy = false
                                if (ok) {
                                    onSaved(null, null, null)
                                    onDismiss()
                                } else {
                                    errorMsg = platformCopy("移除书签失败", "Xóa dấu trang thất bại")
                                }
                            }
                        }
                    ) { Text(platformCopy("移除书签", "Xóa dấu trang"), color = Color(0xFFEF4444)) }
                }
                Spacer(Modifier.weight(1f))
                TextButton(enabled = !busy, onClick = onDismiss) { Text(platformCopy("取消", "Hủy bỏ"), color = palette.inkSecondary) }
                Button(
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.brandGold, contentColor = palette.onAccent),
                    onClick = {
                        busy = true
                        errorMsg = null
                        val reminderIso = when (reminderChoice) {
                            1 -> Instant.now().plus(1, ChronoUnit.HOURS).toString()
                            2 -> Instant.now().plus(24, ChronoUnit.HOURS).toString()
                            3 -> Instant.now().plus(3, ChronoUnit.DAYS).toString()
                            else -> null
                        }
                        scope.launch {
                            val savedId = runCatching {
                                LinuxDoRepository.saveBookmarkWithReminder(
                                    postId = post.id,
                                    name = note.trim().takeIf { it.isNotEmpty() },
                                    reminderAtIso = reminderIso,
                                    existingBookmarkId = post.bookmarkId
                                )
                            }.getOrNull()
                            busy = false
                            if (savedId != null) {
                                onSaved(savedId, note.trim().takeIf { it.isNotEmpty() }, reminderIso)
                                onDismiss()
                            } else {
                                errorMsg = platformCopy("保存书签失败，请稍后重试", "Lưu dấu trang thất bại, vui lòng thử lại sau")
                            }
                        }
                    }
                ) { Text(if (busy) platformCopy("保存中…", "Đang lưu…") else platformCopy("保存", "lưu lại")) }
            }
        }
    }
}

/**
 * 帖子目录 (TOC) 弹窗：自动提取主贴 H1-H4 标题结构并支持滚动至对应章节位置
 */
@Composable
internal fun TopicTocDialog(
    firstPostHtml: String,
    onJumpTop: () -> Unit,
    onJumpHeading: ((headingIndex: Int, headingTitle: String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val palette = LocalPalette.current
    val headings = remember(firstPostHtml) { extractTopicTocHeadings(firstPostHtml) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth(0.88f)
                .heightIn(max = 440.dp)
                .testTag("topic_toc_dialog")
                .clip(RoundedCornerShape(16.dp))
                .background(palette.cardSurface)
                .border(0.5.dp, palette.hairline, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(platformCopy("帖子目录", "Mục lục bài viết"), modifier = Modifier.weight(1f), fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, color = palette.inkPrimary)
                IconButton(onClick = onDismiss) {
                    Icon(LinDoIcons.Close, platformCopy("关闭", "Đóng"), tint = palette.inkSecondary, modifier = Modifier.size(18.dp))
                }
            }
            if (headings.isEmpty()) {
                Text(platformCopy("主贴未包含章节标题", "Bài viết không có tiêu đề mục"), fontSize = 13.sp, color = palette.inkTertiary)
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(headings.size) { index ->
                        val (level, title) = headings[index]
                        val indent = ((level - 1).coerceIn(0, 3) * 14).dp
                        Text(
                            text = title,
                            fontSize = if (level <= 2) 13.5.sp else 12.5.sp,
                            fontWeight = if (level <= 2) FontWeight.Medium else FontWeight.Normal,
                            color = palette.inkPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("toc_heading_item_$index")
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    onDismiss()
                                    if (onJumpHeading != null) {
                                        onJumpHeading(index, title)
                                    } else {
                                        onJumpTop()
                                    }
                                }
                                .padding(start = indent + 6.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
                        )
                    }
                }
            }
        }
    }
}
