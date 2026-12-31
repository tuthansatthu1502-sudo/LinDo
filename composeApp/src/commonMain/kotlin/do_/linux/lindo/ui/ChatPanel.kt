package do_.linux.lindo.ui
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.components.*
import do_.linux.lindo.ui.home.*
import do_.linux.lindo.ui.navigation.*
import do_.linux.lindo.ui.theme.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import do_.linux.lindo.ui.components.SmartAvatar
import do_.linux.lindo.ui.components.LocalAllowAvatarLookup
import do_.linux.lindo.ui.components.LocalSiteVerificationRestoreVersion
import kotlinx.coroutines.delay
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.connect.UserPresenceService
import do_.linux.lindo.core.network.*
import do_.linux.lindo.ui.components.LinDoIcons
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import do_.linux.lindo.core.discourse.PlatformMediaPicker

private const val CHAT_VERIFY_URL = "https://linux.do/challenge#lindo-verify"

private fun isChatVerificationError(error: Throwable): Boolean {
    val read = error as? ApiReadException ?: return false
    return read.kind == ApiFailureKind.Verification ||
        (read.kind == ApiFailureKind.RateLimited && read.isChallenge429)
}

private val clockFormat = DateTimeFormatter.ofPattern("HH:mm")
private fun chatTime(iso: String, day: Boolean = false, summary: Boolean = false): String {
    val time = runCatching { Instant.parse(iso).atZone(ZoneId.systemDefault()) }.getOrNull() ?: return ""
    val today = LocalDate.now()
    val date = time.toLocalDate()
    if (!day && (!summary || today == date)) return time.format(clockFormat)
    return when (date) {
        today -> platformCopy("今天", "Hôm nay")
        today.minusDays(1) -> platformCopy("昨天", "Hôm qua")
        else -> (if (today.year == date.year) "" else platformCopy("${date.year}年", "${date.year}")) + platformCopy("${date.monthValue}月${date.dayOfMonth}日", "${date.dayOfMonth}/${date.monthValue}")
    }
}

@Composable
internal fun ChatPanel(
    state: CommunityPanelState,
    onInspectUser: ((username: String, hideChatAction: Boolean) -> Unit)? = null,
    web: (String) -> Unit
) {
    // The directory leaves composition while a room is open. Only a real filter change resets it.
    val directory = remember(state, state.search.trim(), state.filter) { LazyListState() }
    val id = state.channel
    val row = state.channels?.find { it.id == id }
    LinDoFullScreenPage(onBack = state::back) {
        if (id == null) {
            LinDoPageTopBar(platformCopy("社区聊天", "Trò chuyện cộng đồng"), state::back)
            ChatDirectory(state, directory, web)
        } else {
            key(id) { ChatHistory(state, id, row, onInspectUser, web) }
        }
    }
}

internal val CHAT_DIRECTORY_FILTERS = listOf(platformCopy("全部", "Tất cả"), platformCopy("私聊", "Trò chuyện riêng"), platformCopy("频道", "Kênh"), platformCopy("未读", "Chưa đọc"))

@Composable
internal fun ChatDirectoryEmbedded(
    state: CommunityPanelState,
    topClearance: Dp,
    bottomPadding: Dp,
    web: (String) -> Unit,
    onOpenChannel: (Int) -> Unit,
    list: LazyListState = remember(state, state.search.trim(), state.filter) { LazyListState() }
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LocalPalette.current.cardSurface)
            .padding(top = topClearance)
            .imePadding()
    ) {
        ChatDirectory(
            state = state,
            list = list,
            web = web,
            showFilterTabs = false,
            listBottomPadding = bottomPadding,
            pullToRefresh = true,
            onOpenChannel = onOpenChannel
        )
    }
}

@Composable
private fun ChatMark(title: String, channel: Boolean, avatar: String? = null, size: Dp = 44.dp) {
    val p = LocalPalette.current
    val shape = when {
        p.isLightweight -> RoundedCornerShape(4.dp)
        else -> CircleShape
    }
    if (!channel && (!avatar.isNullOrBlank() || !LinuxDoRepository.getCachedUserAvatar(title).isNullOrBlank())) {
        CompositionLocalProvider(LocalAllowAvatarLookup provides false) {
            SmartAvatar(title, avatar, animatedAvatar = null, size = size, enableAnimations = false, retryOnFailure = false)
        }
        return
    }
    val letter = title.trim().removePrefix("@").let {
        if (it.isEmpty()) "?" else it.substring(0, it.offsetByCodePoints(0, 1)).uppercase()
    }
    Box(Modifier.size(size).background(if (channel) p.subtleSurface else p.tonalPill, shape),
        contentAlignment = Alignment.Center) {
        if (channel) Icon(LinDoIcons.MessageCircle, null, Modifier.size(size * .51f), p.inkSecondary)
        else Text(letter, color = p.onTonalPill, maxLines = 1, fontWeight = FontWeight.SemiBold,
            fontSize = (size.value * .4f).sp)
    }
}

@Composable
private fun ChatPerson(
    username: String,
    avatar: String?,
    onInspect: (() -> Unit)? = null
) {
    val p = LocalPalette.current
    val shape = if (p.isLightweight) RoundedCornerShape(4.dp) else CircleShape
    val mod = if (onInspect != null) {
        Modifier
            .clip(shape)
            .semantics { contentDescription = platformCopy("查看 @$username", "Xem @$username") }
            .clickable(onClickLabel = platformCopy("查看 @$username", "Xem @$username"), onClick = onInspect)
    } else {
        Modifier
            .clip(shape)
            .semantics { contentDescription = username }
    }
    Box(mod) {
        ChatMark(username, false, avatar, 34.dp)
    }
}

@Composable
private fun ChatPlaceholder(label: String, history: Boolean = false) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().semantics { contentDescription = label }.padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)) {
        repeat(if (history) 4 else 5) { i ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.size(if (history) 34.dp else 42.dp).background(p.tonalPill, CircleShape))
                Column(Modifier.weight(1f).padding(start = 13.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Spacer(Modifier.fillMaxWidth(if (i % 2 == 0) .34f else .46f).height(12.dp).background(p.tonalPill, CircleShape))
                    Spacer(Modifier.fillMaxWidth(if (i % 3 == 0) .92f else .68f).height(10.dp).background(p.subtleSurface, CircleShape))
                }
            }
        }
        Row(Modifier.align(Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            if (!p.isLightweight && LocalLinDoAnimations.current) {
                CircularProgressIndicator(Modifier.size(15.dp), color = p.accent, strokeWidth = 1.8.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(label, fontSize = 13.sp, color = p.inkSecondary)
        }
    }
}

@Composable
private fun ChatEmpty(
    title: String,
    reason: String,
    action: String? = null,
    click: () -> Unit = {},
    secondaryAction: String? = null,
    secondaryClick: () -> Unit = {},
    bottomPadding: Dp = 0.dp
) {
    val p = LocalPalette.current
    Box(
        Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, bottom = bottomPadding),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.verticalScroll(rememberScrollState())) {
            Icon(LinDoIcons.MessageCircle, null, Modifier.size(36.dp), p.inkTertiary)
            Spacer(Modifier.height(14.dp))
            Text(title, color = p.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(reason, color = p.inkSecondary, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            if (action != null || secondaryAction != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (action != null) TextButton(onClick = click) { Text(action, color = p.accent, fontWeight = FontWeight.SemiBold) }
                    if (secondaryAction != null) TextButton(onClick = secondaryClick) { Text(secondaryAction, color = p.inkSecondary) }
                }
            }
        }
    }
}

private fun ChatChannel.hasUnread(state: CommunityPanelState): Boolean =
    state.remaining(this) > 0

@Composable
private fun ColumnScope.ChatDirectory(
    state: CommunityPanelState,
    list: LazyListState,
    web: (String) -> Unit,
    showFilterTabs: Boolean = true,
    listBottomPadding: Dp = 16.dp,
    pullToRefresh: Boolean = false,
    onOpenChannel: (Int) -> Unit = { state.channel = it }
) {
    val openVerify = { web(CHAT_VERIFY_URL) }
    val p = LocalPalette.current
    val light = p.isLightweight
    val scope = rememberCoroutineScope()
    val shape = RoundedCornerShape(if (light) 4.dp else 20.dp)
    Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = if (showFilterTabs) 0.dp else 6.dp).fillMaxWidth().heightIn(min = 38.dp)
        .background(p.subtleSurface, shape).padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(LinDoIcons.Search, null, Modifier.size(16.dp), p.inkTertiary)
        BasicTextField(state.search, { state.search = it }, singleLine = true,
            modifier = Modifier.weight(1f).padding(horizontal = 9.dp).heightIn(min = 38.dp).testTag("chat-search")
                .semantics { contentDescription = platformCopy("搜索会话", "Tìm cuộc trò chuyện") },
            textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp), cursorBrush = SolidColor(p.accent),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (state.search.isEmpty()) Text(platformCopy("搜索私聊或频道", "Tìm trò chuyện riêng hoặc kênh"), color = p.inkTertiary, fontSize = 14.sp)
                    inner()
                }
            })
        if (state.search.isNotEmpty()) IconButton(onClick = { state.search = "" }, modifier = Modifier.size(40.dp)) {
            Icon(LinDoIcons.Close, platformCopy("清空搜索", "Xóa tìm kiếm"), Modifier.size(17.dp), p.inkSecondary)
        }
    }
    if (showFilterTabs) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 15.dp)) {
            LinDoSectionTabs(CHAT_DIRECTORY_FILTERS, CHAT_DIRECTORY_FILTERS.indexOf(state.filter)) { state.filter = CHAT_DIRECTORY_FILTERS[it] }
        }
        HorizontalDivider(thickness = .5.dp, color = p.hairline)
    }
    val channels = state.channels
    val query = state.search.trim()
    val retry = state.retryList
    val filtered = channels.orEmpty().filter {
        (it.title.contains(query, true) || it.peer?.contains(query, true) == true) && when (state.filter) {
            platformCopy("未读", "Chưa đọc") -> it.hasUnread(state)
            platformCopy("私聊", "Trò chuyện riêng") -> it.direct
            platformCopy("频道", "Kênh") -> !it.direct
            else -> true
        }
    }
    val emptyBottomPad = if (showFilterTabs) 0.dp else listBottomPadding
    Box(Modifier.weight(1f).fillMaxWidth()) {
        when {
            channels == null && state.paused -> ChatEmpty(platformCopy("正在等待站点连接", "Đang chờ kết nối trang"), platformCopy("连接恢复后会自动更新会话", "Cuộc trò chuyện sẽ tự cập nhật khi kết nối trở lại"), bottomPadding = emptyBottomPad)
            channels == null && (!state.listFailed || state.lookingUp) -> ChatPlaceholder(platformCopy("正在加载会话", "Đang tải cuộc trò chuyện"))
            channels == null -> {
                val needsVerify = NetworkPolicyEngine.verifyAttentionNeeded
                ChatEmpty(
                    title = platformCopy("暂时无法加载会话", "Tạm thời không tải được cuộc trò chuyện"),
                    reason = if (needsVerify) platformCopy("需要完成站点验证后重新加载", "Cần hoàn tất xác minh trang rồi tải lại") else platformCopy("连接恢复后可以重新加载", "Có thể tải lại khi kết nối trở lại"),
                    action = if (needsVerify) platformCopy("去验证", "để xác minh") else if (retry != null) platformCopy("重新加载", "Tải lại") else null,
                    click = {
                        if (needsVerify) openVerify()
                        else if (retry != null) scope.launch { retry() }
                    },
                    secondaryAction = if (needsVerify && retry != null) platformCopy("重新加载", "Tải lại") else null,
                    secondaryClick = { if (retry != null) scope.launch { retry() } },
                    bottomPadding = emptyBottomPad
                )
            }
            channels.isEmpty() -> ChatEmpty(platformCopy("暂时没有会话", "Chưa có cuộc trò chuyện"), platformCopy("有新私聊或加入频道后会显示在这里", "Tin nhắn riêng tư mới hoặc các kênh được thêm vào sẽ được hiển thị ở đây."), bottomPadding = emptyBottomPad)
            filtered.isEmpty() && query.isNotBlank() -> ChatEmpty(platformCopy("没有匹配的会话", "Không có cuộc trò chuyện phù hợp"), platformCopy("试试其他名称，或切换筛选条件", "Thử tên khác hoặc đổi bộ lọc"), bottomPadding = emptyBottomPad)
            filtered.isEmpty() && state.filter == platformCopy("未读", "Chưa đọc") -> ChatEmpty(platformCopy("没有未读消息", "Không có tin nhắn chưa đọc"), platformCopy("你已经看完所有会话", "Bạn đã xem hết các cuộc trò chuyện"), bottomPadding = emptyBottomPad)
            filtered.isEmpty() -> ChatEmpty(platformCopy("还没有${state.filter}", "Chưa có mục ${state.filter}"), platformCopy("切换其他筛选条件查看已有会话", "Chuyển sang các bộ lọc khác để xem các cuộc hội thoại hiện có"), bottomPadding = emptyBottomPad)
            else -> {
                val renderList: @Composable () -> Unit = {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(), state = list,
                        contentPadding = PaddingValues(bottom = listBottomPadding)
                    ) {
                        if (state.listFailed) item {
                            Text(platformCopy("会话暂未更新，显示上次的内容", "Cuộc trò chuyện chưa cập nhật, đang hiện nội dung lần trước"), color = p.inkSecondary, fontSize = 13.sp, modifier = Modifier.padding(14.dp))
                        }
                        items(filtered, key = { it.id }) { row -> ChatChannelRow(state, row, onOpenChannel) }
                    }
                }
                if (pullToRefresh) {
                    MessagesPullRefreshBox(
                        listState = list,
                        isEmpty = false,
                        isRefreshing = state.lookingUp,
                        topClearance = 0.dp,
                        onRefresh = {
                            if (retry != null) scope.launch { retry() }
                            else state.nudgePoll()
                        }
                    ) { renderList() }
                } else {
                    renderList()
                }
            }
        }
    }
}

@Composable
private fun ChatChannelRow(state: CommunityPanelState, row: ChatChannel, onOpenChannel: (Int) -> Unit) {
    val p = LocalPalette.current
    val remaining = state.remaining(row)
    val unread = remaining > 0
    val draft = state.drafts[row.id].orEmpty().trim().ifEmpty { state.attachments[row.id]?.name.orEmpty() }
    val preview = when {
        draft.isNotBlank() -> platformCopy("草稿 · $draft", "Bản nháp · $draft")
        remaining > 0 && remaining == row.threadUnread -> platformCopy("子讨论有新消息", "Có tin tức mới trong cuộc thảo luận phụ")
        row.preview.isNotBlank() -> remember(row.preview) { chatEmojiText(row.preview) }
        row.muted -> platformCopy("消息已静音", "Đã tắt tiếng tin nhắn")
        !row.direct -> platformCopy("公开频道", "Kênh công khai")
        else -> platformCopy("私聊", "Trò chuyện riêng")
    }
    Row(Modifier.fillMaxWidth().background(notificationRowTint(p.isDark, unread))
        .clickable { onOpenChannel(row.id) }
        .padding(start = 14.dp, end = 16.dp, top = 11.dp, bottom = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically) {
        ChatMark(row.peer ?: row.title, !row.direct, row.avatar, 40.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(row.title, Modifier.weight(1f), color = p.inkPrimary, fontSize = 13.8.sp, lineHeight = 18.5.sp,
                    fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val time = chatTime(row.date, summary = true)
                if (time.isNotEmpty()) Text(time, Modifier.padding(start = 8.dp), color = p.inkTertiary, fontSize = 11.2.sp)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(preview.replace('\n', ' '), Modifier.weight(1f), fontSize = 13.6.sp, lineHeight = 19.5.sp,
                    fontWeight = if (unread) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = when {
                        draft.isNotEmpty() -> p.brandGold
                        unread -> p.inkPrimary
                        else -> p.inkSecondary
                    })
                if (unread) Text(if (remaining > 99) "99+" else remaining.toString(),
                    color = Color.White, fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.padding(start = 6.dp)
                        .background(MessageBadgeRed, if (p.isLightweight) RoundedCornerShape(2.dp) else CircleShape)
                        .widthIn(min = 18.dp).padding(horizontal = 4.dp, vertical = 1.dp)
                        .semantics { contentDescription = platformCopy("$remaining 条未读", "$remaining tin chưa đọc") })
            }
        }
    }
    HorizontalDivider(Modifier.padding(start = 65.dp, end = 16.dp), thickness = .5.dp, color = p.hairline)
}

// History and explicit actions are serialized. Passive read receipts never block typing or navigation.
internal enum class ChatTask { OPEN, REFRESH, EARLIER, SEND, READ }

internal data class PendingChatUpload(
    val name: String,
    val mime: String,
    val bytes: ByteArray
)

internal class ChatTimeline(val state: CommunityPanelState, val id: Int) {
    var tool by mutableStateOf<ChatTool?>(null)
    var uploading by mutableStateOf(false)
    var uploadError by mutableStateOf<String?>(null)
    var uploadVerifyRequired by mutableStateOf(false)
    var pendingUpload by mutableStateOf<PendingChatUpload?>(null)
    suspend fun retryPendingUpload() {
        val pending = pendingUpload ?: return
        attach(pending.name, pending.mime, pending.bytes)
    }
    suspend fun attach(name: String, type: String, bytes: ByteArray) {
        if (state.channel != id || state.page != CommunityPage.CHAT || uploading || state.writing || state.attachments[id] != null) return
        if (bytes.isEmpty() || bytes.size > 20 * 1024 * 1024) {
            pendingUpload = null
            uploadVerifyRequired = false
            uploadError = platformCopy("附件「$name」上传失败：请选择不超过 20 MB 的非空文件", "Tải lên tệp «$name» thất bại: hãy chọn tệp không rỗng, tối đa 20 MB")
            return
        }
        // System file pickers pause the host activity briefly; allow onResume to clear paused state before failing.
        if (state.paused) {
            withTimeoutOrNull(1_500L) {
                snapshotFlow { state.paused }.first { !it }
            }
        }
        if (state.paused) {
            pendingUpload = PendingChatUpload(name, type, bytes)
            uploadVerifyRequired = false
            uploadError = platformCopy("附件「$name」暂未上传：网络恢复后请点击重试上传或放弃附件", "Tệp «$name» chưa được tải lên: khi có mạng, hãy bấm thử tải lên lại hoặc bỏ tệp")
            return
        }
        uploading = true
        uploadError = null
        uploadVerifyRequired = false
        pendingUpload = PendingChatUpload(name, type, bytes)
        try {
            val uploaded = LinuxDoRepository.uploadChatFile(state.owner, id, name, type, bytes)
            if (state.channel == id && state.page == CommunityPage.CHAT && pendingUpload?.name == name) {
                state.attachments[id] = uploaded
                pendingUpload = null
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            if (state.channel != id || state.page != CommunityPage.CHAT) return
            val needsVerify = isChatVerificationError(e)
            val isRetriable = needsVerify || (e is ApiReadException && (
                e.kind == ApiFailureKind.RateLimited ||
                    e.kind == ApiFailureKind.Connection ||
                    e.kind == ApiFailureKind.Server
            ))
            if (!isRetriable) {
                pendingUpload = null
            }
            uploadVerifyRequired = needsVerify
            val detail = e.message?.trim().orEmpty()
            uploadError = when {
                needsVerify -> platformCopy("附件「$name」上传失败，需要完成站点验证后重试上传或放弃附件。", "Tải lên tệp «$name» thất bại. Cần hoàn tất xác minh trang rồi thử tải lên lại hoặc bỏ tệp.")
                detail.isNotBlank() -> platformCopy("附件「$name」上传失败：$detail", "Tải lên tệp «$name» thất bại: $detail")
                else -> platformCopy("附件「$name」上传失败，请重新选择文件。", "Tải lên tệp «$name» thất bại, hãy chọn lại tệp.")
            }
        } finally {
            uploading = false
        }
    }
    val editor = FocusRequester()
    var messages by mutableStateOf<List<ChatMessage>>(emptyList())
    var ready by mutableStateOf(false)
    var more by mutableStateOf(false)
    var task by mutableStateOf<ChatTask?>(null)
    var notice by mutableStateOf("")
    var seen by mutableStateOf(state.updates[id])
    var unseenRemoteId by mutableLongStateOf(0L)
    var scrollToEnd by mutableIntStateOf(0)
    var lastFailure by mutableStateOf<ChatTask?>(null)
    var verifyRequired by mutableStateOf(false)
    private var mutationGen = 0
    private var bgSyncInFlight = false
    var liveActiveUntilMs = System.currentTimeMillis() + 90_000L
    var liveIdlePolls = 0
    var liveRetryAtMs = 0L

    suspend fun syncLatestSilently(atLatest: () -> Boolean) {
        if (!ready || task != null || state.writing || uploading || bgSyncInFlight || state.paused ||
            verifyRequired || NetworkPolicyEngine.verifyAttentionNeeded || NetworkPolicyEngine.verifyCoordinator.isActive() ||
            LinuxDoRepository.shouldPauseForSiteVerification("https://linux.do/chat/api/channels/$id/messages")) return
        val now = System.currentTimeMillis()
        if (now < liveRetryAtMs || LinuxDoRepository.getTransientRateLimitRemainingMs() > 0L) return
        val genBefore = mutationGen
        val versionBefore = state.updates[id]
        bgSyncInFlight = true
        try {
            val page = LinuxDoRepository.fetchChatHistory(state.owner, id, before = null, background = true)
            if (task != null || state.writing || mutationGen != genBefore) return
            liveRetryAtMs = 0L
            val current = messages
            val curLatest = current.lastOrNull()?.id ?: 0L
            val pageLatest = page.lastOrNull()?.id ?: 0L
            if (pageLatest > curLatest) {
                liveIdlePolls = 0
                liveActiveUntilMs = System.currentTimeMillis() + 90_000L
                page.lastOrNull()?.let { state.noteRoomLatest(id, it) }
                if (atLatest()) {
                    val first = page.firstOrNull()?.id
                    val overlap = current.indexOfFirst { it.id == first }
                    messages = if (current.isNotEmpty() && overlap >= 0) current.take(overlap) + page else page
                    unseenRemoteId = 0L
                    seen = versionBefore
                    scrollToEnd++
                } else {
                    unseenRemoteId = maxOf(unseenRemoteId, pageLatest)
                }
            } else {
                if (atLatest() && seen != versionBefore && state.updates[id] == versionBefore) {
                    seen = versionBefore
                }
                liveIdlePolls = (liveIdlePolls + 1).coerceAtMost(4)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val wait = if (isChatVerificationError(error)) 120_000L else 45_000L
            liveRetryAtMs = System.currentTimeMillis() + wait
        } finally {
            bgSyncInFlight = false
        }
    }

    suspend fun run(action: ChatTask) {
        if (task != null || state.writing) return
        if (state.paused) {
            lastFailure = action
            verifyRequired = false
            notice = platformCopy("站点连接恢复后请重试", "Hãy thử lại khi kết nối trang trở lại")
            return
        }
        val previous = messages
        val version = state.updates[id]
        val text = state.drafts[id].orEmpty().trim()
        val writing = action == ChatTask.SEND || action == ChatTask.READ
        val file = state.attachments[id]
        if (writing && (!ready || uploading || (action == ChatTask.SEND && (uploadError != null || pendingUpload != null || (text.isEmpty() && file == null))))) return
        mutationGen++
        task = action
        if (writing) state.writing = true
        notice = ""
        lastFailure = null
        verifyRequired = false
        try {
            when (action) {
                ChatTask.READ -> {
                    val latest = previous.lastOrNull()?.id ?: return
                    if (state.pendingReads[id] != null) return
                    val row = state.channels?.find { it.id == id }
                    LinuxDoRepository.markChatRead(state.owner, id, latest)
                    state.confirmRead(row, id, maxOf(latest, row?.lastId ?: 0L))
                    notice = platformCopy("已标记为已读", "Đã đánh dấu đã đọc")
                }
                ChatTask.SEND -> {
                    val reply = state.replies[id]
                    val sent = LinuxDoRepository.sendChatMessage(state.owner, id, text, reply?.id, file?.id)
                    val localEcho = ChatMessage(sent, state.owner, text, Instant.now().toString(), quote = reply, attachments = listOfNotNull(file))
                    state.noteRoomLatest(id, localEcho)
                    val row = state.channels?.find { it.id == id }
                    if (row != null && state.remaining(row) > row.threadUnread) {
                        state.confirmRead(row, id, maxOf(sent, row.lastId ?: 0L))
                    }
                    liveIdlePolls = 0
                    liveActiveUntilMs = System.currentTimeMillis() + 90_000L
                    unseenRemoteId = 0L
                    val current = messages
                    if (current.none { it.id == sent }) {
                        messages = (current + localEcho).sortedBy { it.id }
                    }
                    scrollToEnd++
                    state.attachments.remove(id)
                    state.replies.remove(id)
                    state.drafts.remove(id)
                }
                else -> {
                    val before = previous.firstOrNull()?.id.takeIf { action == ChatTask.EARLIER }
                    val page = LinuxDoRepository.fetchChatHistory(state.owner, id, before)
                    val batch = page.filter { before == null || it.id < before }
                    if (before == null) {
                        val first = batch.firstOrNull()?.id
                        val overlap = previous.indexOfFirst { it.id == first }
                        val next = if (overlap >= 0) previous.take(overlap) + batch else batch
                        messages = next
                        next.lastOrNull()?.let { state.noteRoomLatest(id, it) }
                        if (overlap < 0) more = batch.size >= 30
                        seen = version
                        unseenRemoteId = 0L
                        liveIdlePolls = 0
                        liveActiveUntilMs = System.currentTimeMillis() + 90_000L
                        scrollToEnd++
                    } else {
                        messages = batch + previous
                        more = page.size >= 30 && batch.isNotEmpty()
                    }
                    ready = true
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            lastFailure = action
            verifyRequired = isChatVerificationError(error)
            val reason = error.message?.takeIf { it.isNotBlank() }.orEmpty()
            notice = when (action) {
                ChatTask.SEND -> platformCopy("未确认发送，草稿已保留。请先刷新核对。", "Chưa xác nhận đã gửi, bản nháp được giữ lại. Hãy làm mới để kiểm tra. ") + reason
                ChatTask.READ -> platformCopy("未能标为已读。", "Không đánh dấu đã đọc được. ") + reason
                else -> reason.ifBlank { platformCopy("无法读取聊天记录", "Không đọc được lịch sử trò chuyện") }
            }
        } finally {
            task = null
            if (writing) state.writing = false
        }
    }
}

// Reverse layout keeps index zero against the composer through IME and content resizes.
private val LazyListState.atLatestMessage: Boolean get() = !canScrollBackward

@Composable
private fun ColumnScope.ChatHistory(
    state: CommunityPanelState,
    id: Int,
    channel: ChatChannel?,
    onInspectUser: ((username: String, hideChatAction: Boolean) -> Unit)?,
    web: (String) -> Unit
) {
    val p = LocalPalette.current
    val timeline = remember { ChatTimeline(state, id) }
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    val title = channel?.title ?: platformCopy("会话 $id", "Cuộc trò chuyện $id")
    val openRoomWeb = { web("${CommunityPage.CHAT.web}/c/-/$id") }
    val openVerify = { web(CHAT_VERIFY_URL) }
    var menu by remember { mutableStateOf(false) }
    val enabled = timeline.task == null
    val latestLoadedId = timeline.messages.lastOrNull()?.id ?: 0L
    val roomLastId = channel?.lastId ?: 0L
    val scrolled by remember(list) { derivedStateOf { !list.atLatestMessage } }
    val incoming = timeline.ready && (
        timeline.seen != state.updates[id] ||
            timeline.unseenRemoteId > latestLoadedId ||
            (scrolled && roomLastId > latestLoadedId)
        )
    val verifyRestoreVersion = LocalSiteVerificationRestoreVersion.current
    var lastVerifyRestoreVersion by remember { mutableIntStateOf(verifyRestoreVersion) }
    fun perform(action: ChatTask) {
        if (timeline.task != null) return
        scope.launch { timeline.run(action) }
    }
    LaunchedEffect(timeline) { timeline.run(ChatTask.OPEN) }
    LaunchedEffect(verifyRestoreVersion) {
        if (verifyRestoreVersion != lastVerifyRestoreVersion) {
            lastVerifyRestoreVersion = verifyRestoreVersion
            state.attempted.remove(id)
            if (timeline.verifyRequired) {
                timeline.verifyRequired = false
                if (timeline.ready) {
                    timeline.notice = ""
                    timeline.lastFailure = null
                } else {
                    perform(ChatTask.OPEN)
                }
            }
            if (timeline.uploadVerifyRequired) {
                timeline.uploadVerifyRequired = false
                // Completing site verification does NOT upload the pending attachment.
                // Keep uploadError / pendingUpload active so Send stays blocked until retry succeeds or user abandons it.
                val pendingName = timeline.pendingUpload?.name?.let { "「$it」" }.orEmpty()
                timeline.uploadError = platformCopy("验证已完成，待传附件${pendingName}尚未上传，请点击重试上传或放弃附件", "Đã xác minh xong, tệp chờ gửi ${pendingName} chưa được tải lên. Hãy bấm thử tải lên lại hoặc bỏ tệp")
            }
        }
    }
    LaunchedEffect(timeline, list) {
        state.arrivals.collect { event ->
            val fetchingHistory = timeline.task == ChatTask.OPEN ||
                timeline.task == ChatTask.REFRESH ||
                timeline.task == ChatTask.EARLIER
            if (event.channel == id && timeline.ready && !fetchingHistory && list.atLatestMessage &&
                timeline.seen == event.previous && !state.paused) {
                val merged = mergeChatArrival(timeline.messages, event.message)
                if (merged != null) {
                    val appendedNew = event.message.id > (timeline.messages.lastOrNull()?.id ?: 0L)
                    timeline.messages = merged
                    timeline.seen = event.seq
                    timeline.unseenRemoteId = 0L
                    merged.lastOrNull()?.let { state.noteRoomLatest(id, it) }
                    if (appendedNew) timeline.scrollToEnd++
                }
                // When merged == null (arrival outside loaded window / completeness uncertain),
                // leave timeline.seen unchanged so "有新消息" appears and VisibleReadReceipt pauses auto-read.
            }
        }
    }
    LaunchedEffect(timeline.scrollToEnd) {
        if (timeline.scrollToEnd > 0) list.scrollToItem(0)
    }
    LiveChatRoomSync(timeline, channel, list)
    VisibleReadReceipt(timeline, channel, list, incoming || menu || timeline.tool != null || timeline.uploading)
    val dmPeer = channel?.peer?.takeIf { it.isNotBlank() }
    val inspectDmPeer: (() -> Unit)? = if (dmPeer != null && onInspectUser != null) {
        { onInspectUser(dmPeer, channel.direct) }
    } else {
        null
    }
    LinDoPageTopBar(title, onBack = state::back, subtitle = channel?.let {
        if (!it.direct) platformCopy("频道", "Kênh") else it.peer?.takeUnless { username -> username == title }?.let { username -> "@$username" } ?: platformCopy("私聊", "Trò chuyện riêng")
    }, titleLeading = {
        if (dmPeer != null) {
            ChatPerson(
                username = dmPeer,
                avatar = channel.avatar,
                onInspect = inspectDmPeer
            )
        } else {
            ChatMark(title, channel?.direct == false, channel?.avatar, 34.dp)
        }
    }, onTitleClick = inspectDmPeer) {
        IconButton(enabled = enabled, onClick = { perform(ChatTask.REFRESH) }) {
            LinDoRefreshActionIcon(
                isRefreshing = timeline.task == ChatTask.REFRESH, contentDescription = platformCopy("刷新聊天", "Làm mới trò chuyện"),
                size = 18.dp, tint = p.inkSecondary, refreshingTint = p.brandGold, failed = timeline.lastFailure == ChatTask.REFRESH
            )
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(LinDoIcons.MoreHoriz, platformCopy("更多操作", "Thêm thao tác"), Modifier.size(22.dp), p.inkPrimary)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = p.elevatedCardSurface) {
                DropdownMenuItem(text = { Text(platformCopy("标为已读", "Đánh dấu đã đọc")) },
                    enabled = enabled && !state.paused && state.pendingReads[id] == null && latestLoadedId > 0L && (
                        latestLoadedId > maxOf(channel?.memberRead ?: 0L, state.serverConfirmedThrough[id] ?: 0L) ||
                            (channel != null && state.needsServerReadReceipt(channel))
                        ),
                    leadingIcon = { Icon(LinDoIcons.Check, null, Modifier.size(18.dp)) },
                    onClick = { menu = false; perform(ChatTask.READ) })
            }
        }
    }
    if (timeline.task == ChatTask.READ)
        LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = p.accent, trackColor = p.hairline)
    else Spacer(Modifier.height(2.dp))
    Box(Modifier.fillMaxWidth().weight(1f)) {
        when {
            !timeline.ready && timeline.lastFailure != null -> {
                val needsVerify = timeline.verifyRequired || NetworkPolicyEngine.verifyAttentionNeeded
                ChatEmpty(
                    title = platformCopy("聊天记录加载失败", "Tải lịch sử trò chuyện thất bại"),
                    reason = timeline.notice,
                    action = if (needsVerify) platformCopy("去验证", "để xác minh") else platformCopy("重新加载", "Tải lại"),
                    click = { if (needsVerify) openVerify() else perform(ChatTask.OPEN) },
                    secondaryAction = if (needsVerify) platformCopy("重新加载", "Tải lại") else null,
                    secondaryClick = { perform(ChatTask.OPEN) }
                )
            }
            !timeline.ready -> ChatPlaceholder(platformCopy("正在加载聊天记录", "Đang tải lịch sử trò chuyện"), true)
            timeline.messages.isEmpty() -> ChatEmpty(platformCopy("还没有消息", "Chưa có tin nhắn"), platformCopy("发一条消息开始聊天", "Gửi tin nhắn để bắt đầu trò chuyện"))
            else -> ChatMessages(timeline, list, channel, onInspectUser, web) { perform(ChatTask.EARLIER) }
        }
        if (incoming || scrolled && timeline.ready && timeline.messages.isNotEmpty()) {
            TextButton(
                onClick = {
                    if (incoming) perform(ChatTask.REFRESH)
                    else scope.launch { list.scrollToItem(0) }
                },
                enabled = enabled, modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 12.dp).floatingGlass(p, CircleShape),
                colors = ButtonDefaults.textButtonColors(contentColor = p.inkPrimary)
            ) {
                Text(if (incoming) platformCopy("有新消息", "Có tin nhắn mới") else platformCopy("回到最新", "Về tin mới nhất"))
                Icon(LinDoIcons.ChevronDown, null, Modifier.size(16.dp))
            }
        }
    }
    ChatNoticeBanner(
        timeline = timeline,
        onVerify = openVerify,
        onRetry = { perform(if (timeline.lastFailure == ChatTask.EARLIER) ChatTask.EARLIER else ChatTask.REFRESH) }
    )
    if (state.paused && timeline.ready && timeline.notice.isBlank()) {
        Text(platformCopy("正在等待站点连接，草稿会保留", "Đang chờ kết nối trang, bản nháp sẽ được giữ"), color = p.inkSecondary, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
    }
    ChatComposer(timeline, openVerify) { perform(ChatTask.SEND) }
}

@Composable
private fun LiveChatRoomSync(timeline: ChatTimeline, channel: ChatChannel?, list: LazyListState) {
    val state = timeline.state
    val id = timeline.id
    val latestLoadedId = timeline.messages.lastOrNull()?.id ?: 0L
    val roomLastId = channel?.lastId ?: 0L
    val active = timeline.ready && !state.paused && state.page == CommunityPage.CHAT &&
        state.channel == id && UserPresenceService.isForegroundState && PlatformSessionRecovery.networkAvailable
    LaunchedEffect(active, roomLastId, latestLoadedId) {
        if (!active || roomLastId <= latestLoadedId) return@LaunchedEffect
        if (list.atLatestMessage) {
            timeline.syncLatestSilently { list.atLatestMessage }
        } else {
            timeline.unseenRemoteId = maxOf(timeline.unseenRemoteId, roomLastId)
        }
    }
    var lastNudge by remember { mutableIntStateOf(state.nudgeCount) }
    LaunchedEffect(active, state.nudgeCount) {
        if (state.nudgeCount == lastNudge) return@LaunchedEffect
        lastNudge = state.nudgeCount
        if (!active) return@LaunchedEffect
        timeline.liveIdlePolls = 0
        timeline.syncLatestSilently { list.atLatestMessage }
    }
    LaunchedEffect(timeline, active, state.busDelivered) {
        if (!active || !discourseMessageBus.topicFallbackNeeded || state.busDelivered) return@LaunchedEffect
        val steps = longArrayOf(15_000L, 20_000L, 30_000L, 45_000L, 60_000L)
        while (isActive && !state.busDelivered && discourseMessageBus.topicFallbackNeeded) {
            val now = System.currentTimeMillis()
            val baseDelay = if (now < timeline.liveActiveUntilMs) {
                15_000L
            } else {
                steps[timeline.liveIdlePolls.coerceIn(0, steps.lastIndex)]
            }
            val wait = maxOf(baseDelay, timeline.liveRetryAtMs - now, LinuxDoRepository.getTransientRateLimitRemainingMs())
            delay(wait)
            if (!isActive || state.busDelivered || state.paused || state.channel != id || state.page != CommunityPage.CHAT) break
            timeline.syncLatestSilently { list.atLatestMessage }
        }
    }
}

@Composable
private fun ChatNoticeBanner(
    timeline: ChatTimeline,
    onVerify: () -> Unit,
    onRetry: () -> Unit
) {
    val p = LocalPalette.current
    val attentionNeeded = NetworkPolicyEngine.verifyAttentionNeeded
    if (timeline.ready && timeline.notice.isNotEmpty()) {
        Row(Modifier.fillMaxWidth().background(p.subtleSurface).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(timeline.notice, Modifier.weight(1f).padding(vertical = 9.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }, color = p.inkSecondary, fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (timeline.verifyRequired || attentionNeeded) {
                TextButton(onClick = onVerify) {
                    Text(platformCopy("去验证", "để xác minh"), color = p.accent, fontWeight = FontWeight.SemiBold)
                }
            }
            if (timeline.lastFailure != null) {
                val earlier = timeline.lastFailure == ChatTask.EARLIER
                TextButton(onClick = onRetry) {
                    Text(if (earlier) platformCopy("重试", "Thử lại") else platformCopy("刷新", "Làm mới"), color = p.accent)
                }
            }
            IconButton(onClick = {
                timeline.notice = ""
                timeline.verifyRequired = false
            }) { Icon(LinDoIcons.Close, platformCopy("关闭提示", "Đóng lời nhắc"), Modifier.size(15.dp), p.inkSecondary) }
        }
    } else if (timeline.ready && attentionNeeded) {
        Row(Modifier.fillMaxWidth().background(p.subtleSurface).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(platformCopy("当前会话需要完成站点验证后才能发送消息", "Cần hoàn tất xác minh trang mới gửi được tin nhắn trong cuộc trò chuyện này"), Modifier.weight(1f).padding(vertical = 9.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }, color = p.inkSecondary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            TextButton(onClick = onVerify) {
                Text(platformCopy("去验证", "để xác minh"), color = p.accent, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun VisibleReadReceipt(timeline: ChatTimeline, row: ChatChannel?, list: LazyListState, obscured: Boolean) {
    val state = timeline.state
    if (isDalvikRuntime && !androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused) return
    val id = timeline.id
    val scope = state.readScope ?: rememberCoroutineScope()
    val latest = timeline.messages.lastOrNull()?.id ?: return
    var retryTick by remember(id) { mutableIntStateOf(0) }
    var transientFailures by remember(id, latest) { mutableIntStateOf(0) }
    var backingOff by remember(id, latest) { mutableStateOf(false) }
    val hasMainUnread = row != null && state.needsServerReadReceipt(row)
    val needsReadReceipt = maxOf(row?.memberRead ?: 0L, state.serverConfirmedThrough[id] ?: 0L) < latest || hasMainUnread
    if (row == null || obscured || state.channel != id || state.page != CommunityPage.CHAT || state.paused ||
        !timeline.ready || timeline.task != null || timeline.lastFailure != null ||
        !hasMainUnread || (row.lastId ?: 0L) > latest || transientFailures >= 3 || backingOff ||
        !needsReadReceipt || (state.attempted[id] ?: 0L) >= latest || state.pendingReads[id] != null) return
    val atEnd by remember(list, latest) {
        derivedStateOf {
            !list.isScrollInProgress && list.atLatestMessage && list.layoutInfo.viewportSize.height > 0 &&
                list.layoutInfo.visibleItemsInfo.firstOrNull()?.key == latest
        }
    }
    if (!atEnd) return
    LaunchedEffect(id, latest, row, retryTick) {
        // Coalesce rapid arrivals. Clear the visible unread badge immediately once the user has read
        // the bottom message, while queueing server read-receipt confirmation across challenges/restarts.
        delay(450)
        if (!atEnd || state.paused || state.channel != id || timeline.seen != state.updates[id] ||
            (state.attempted[id] ?: 0L) >= latest || state.pendingReads[id] != null) return@LaunchedEffect
        val targetReadId = maxOf(latest, row.lastId ?: 0L)
        state.acknowledgeVisibleRead(row, id, targetReadId)
        val prevAttempted = state.attempted[id]
        state.attempted[id] = latest
        state.pendingReads[id] = latest
        scope.launch {
            var retryWaitMs = 0L
            try {
                LinuxDoRepository.markChatRead(state.owner, id, latest)
                state.confirmRead(row, id, targetReadId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (!isChatVerificationError(error)) {
                    if (prevAttempted != null) state.attempted[id] = prevAttempted else state.attempted.remove(id)
                    val nextCount = transientFailures + 1
                    transientFailures = nextCount
                    if (nextCount < 3) {
                        val rateLimitWait = LinuxDoRepository.getTransientRateLimitRemainingMs()
                        retryWaitMs = if (rateLimitWait > 0L) {
                            (rateLimitWait + 350L).coerceIn(800L, 60_000L)
                        } else {
                            (2_500L * (1L shl (nextCount - 1))).coerceAtMost(30_000L)
                        }
                        backingOff = true
                    }
                }
            } finally {
                state.pendingReads.remove(id)
            }
            if (retryWaitMs > 0L) {
                try {
                    delay(retryWaitMs)
                } finally {
                    backingOff = false
                }
                if (state.channel == id && state.page == CommunityPage.CHAT) {
                    retryTick++
                }
            }
        }
    }
}

@Composable
private fun ChatMessages(
    timeline: ChatTimeline,
    list: LazyListState,
    channel: ChatChannel?,
    onInspectUser: ((username: String, hideChatAction: Boolean) -> Unit)?,
    openUrl: (String) -> Unit,
    older: () -> Unit
) {
    val p = LocalPalette.current
    // Keep the model chronological. Older pages extend the far end without moving visible keys.
    val rows = remember(timeline.messages) { timeline.messages.asReversed() }
    // Capture both together so the pager cannot vanish a measure before the older rows arrive.
    val hasEarlier = timeline.more
    val scope = rememberCoroutineScope()
    var highlighted by remember { mutableStateOf<Long?>(null) }
    val messageIndices = remember(rows) { rows.mapIndexed { i, msg -> msg.id to i }.toMap() }
    LaunchedEffect(highlighted) {
        if (highlighted != null) {
            delay(1100)
            highlighted = null
        }
    }
    LazyColumn(Modifier.fillMaxSize().background(p.cardSurface), state = list,
        reverseLayout = true, verticalArrangement = Arrangement.Top,
        contentPadding = PaddingValues(start = 14.dp, end = 16.dp, bottom = 16.dp)) {
        itemsIndexed(rows, key = { _, msg -> msg.id }) { index, msg ->
            val prior = rows.getOrNull(index + 1)
            val date = chatTime(msg.date, day = true)
            val differentDay = date.isNotEmpty() && (prior == null || chatTime(prior.date, day = true) != date)
            // A single placeable keeps the day separator above its bubble in reverse layout.
            Column {
                if (differentDay) Row(Modifier.fillMaxWidth().padding(top = 17.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    HorizontalDivider(Modifier.weight(1f), .5.dp, p.hairline)
                    Text(date, Modifier.padding(horizontal = 12.dp), fontSize = 11.5.sp, lineHeight = 15.sp, color = p.inkTertiary)
                    HorizontalDivider(Modifier.weight(1f), .5.dp, p.hairline)
                }
                val grouped = !differentDay && prior?.author == msg.author && runCatching {
                    (Instant.parse(msg.date).epochSecond - Instant.parse(prior.date).epochSecond) in 0..300
                }.getOrDefault(false)
                val original = msg.quote?.let { messageIndices[it.id] }
                ChatMessageRow(msg, timeline.state.owner.equals(msg.author, true), grouped, channel,
                    highlighted == msg.id, onInspectUser, openUrl, if (original == null) null else ({
                        scope.launch {
                            if (list.layoutInfo.visibleItemsInfo.none { it.index == original }) list.scrollToItem(original)
                            highlighted = msg.quote?.id
                        }
                    })) {
                    if (timeline.task != ChatTask.SEND) {
                        timeline.state.replies[timeline.id] = msg.asQuote()
                        timeline.editor.requestFocus()
                    }
                }
            }
        }
        if (hasEarlier) item(key = "older") {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TextButton(older, enabled = timeline.task == null) {
                    Text(if (timeline.task == ChatTask.EARLIER) platformCopy("正在加载…", "Đang tải…") else platformCopy("查看更早的消息", "Xem tin nhắn cũ hơn"), color = p.inkSecondary)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatMessageRow(
    msg: ChatMessage, self: Boolean, grouped: Boolean, room: ChatChannel?,
    highlighted: Boolean,
    onInspectUser: ((username: String, hideChatAction: Boolean) -> Unit)?,
    openUrl: (String) -> Unit, jump: (() -> Unit)?, reply: () -> Unit
) {
    val p = LocalPalette.current
    val lite = p.isLightweight
    val clipboard = LocalClipboardManager.current
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    var menu by remember { mutableStateOf(false) }
    var shift by remember { mutableFloatStateOf(0f) }
    val replyAction by rememberUpdatedState(reply)
    val radius = if (lite) 4.dp else 13.dp
    val tail = if (lite) 2.dp else 4.dp
    val shape = RoundedCornerShape(if (self) radius else tail, if (self) tail else radius, radius, radius)
    val fill = when {
        self && lite -> p.tonalPill
        self && p.isDark -> androidx.compose.ui.graphics.lerp(p.tonalPill, p.activeChipBg, .16f)
        self -> androidx.compose.ui.graphics.lerp(p.subtleSurface, p.activeChipBg, .24f)
        lite || p.isDark -> p.subtleSurface
        else -> p.elevatedCardSurface
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = if (grouped) 4.dp else 13.dp)) {
        val maxBubble = minOf(520.dp, maxWidth * .82f, maxWidth - 45.dp)
        if (shift < -12f) Icon(LinDoIcons.Reply, null, Modifier.align(Alignment.CenterEnd).size(18.dp), p.inkSecondary)
        Row(Modifier.fillMaxWidth().offset { IntOffset(shift.toInt(), 0) },
            horizontalArrangement = if (self) Arrangement.End else Arrangement.Start) {
            val isCurrentDmPeer = room?.direct == true && room.peer.equals(msg.author, ignoreCase = true)
            val inspectAuthor: (() -> Unit)? =
                if (!self && msg.author.isNotBlank() && onInspectUser != null) {
                    { onInspectUser(msg.author, isCurrentDmPeer) }
                } else {
                    null
                }
            if (!self) {
                if (!grouped) ChatPerson(msg.author, msg.avatar ?: room?.takeIf {
                    it.peer.equals(msg.author, true)
                }?.avatar, onInspect = inspectAuthor)
                else Spacer(Modifier.width(34.dp))
                Spacer(Modifier.width(8.dp))
            }
            Box {
                Column(Modifier.widthIn(max = maxBubble).clip(shape).background(fill)
                    .then(if (highlighted) Modifier.border(1.5.dp, p.accent, shape) else Modifier)
                    .pointerInput(msg.id) {
                        val threshold = 48.dp.toPx()
                        detectHorizontalDragGestures(
                            onDragCancel = { shift = 0f },
                            onDragEnd = {
                                if (shift <= -threshold) replyAction()
                                shift = 0f
                            }
                        ) { change, delta ->
                            change.consume()
                            shift = (shift + delta).coerceIn(-threshold * 1.25f, 0f)
                        }
                    }
                    .combinedClickable(onClick = { focus.clearFocus() }, onDoubleClick = reply,
                        onLongClick = { menu = true }, onLongClickLabel = platformCopy("回复或复制", "Trả lời hoặc sao chép"))
                    .padding(horizontal = 12.dp, vertical = 8.dp)) {
                    if (!self && !grouped && room?.peer == null) {
                        val nameModifier = if (inspectAuthor != null) {
                            Modifier.clickable(onClickLabel = platformCopy("查看 @${msg.author}", "Xem @${msg.author}"), onClick = inspectAuthor)
                        } else {
                            Modifier
                        }
                        Text(msg.author, modifier = nameModifier, color = p.inkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(3.dp))
                    }
                    msg.quote?.let {
                        ChatQuoteBlock(it, if (jump == null) Modifier else Modifier.clickable(onClickLabel = platformCopy("定位原消息", "Đến tin nhắn gốc"), onClick = jump))
                        Spacer(Modifier.height(5.dp))
                    }
                    if (msg.attachments.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            msg.attachments.forEach { ChatFile(it, openUrl) }
                        }
                    }
                    val time = chatTime(msg.date)
                    if (msg.text.isNotBlank()) {
                        if (msg.attachments.isNotEmpty()) Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(remember(msg.text) { chatDisplay(msg.text) }, Modifier.weight(1f, fill = false), color = p.inkBody, fontSize = 15.sp, lineHeight = 22.sp)
                            if (time.isNotBlank()) Text(time, Modifier.padding(start = 9.dp, bottom = 1.dp),
                                color = p.inkSecondary, fontSize = 10.5.sp, lineHeight = 14.sp, maxLines = 1)
                        }
                    } else if (time.isNotBlank()) {
                        Text(time, Modifier.align(Alignment.End).padding(top = 4.dp),
                            color = p.inkSecondary, fontSize = 10.5.sp, lineHeight = 14.sp, maxLines = 1)
                    }
                }
                if (menu) DropdownMenu(expanded = true, onDismissRequest = { menu = false }, containerColor = p.elevatedCardSurface) {
                    DropdownMenuItem(text = { Text(platformCopy("回复", "Trả lời")) }, leadingIcon = { Icon(LinDoIcons.Reply, null, Modifier.size(18.dp)) },
                        onClick = { menu = false; reply() })
                    DropdownMenuItem(text = { Text(platformCopy("复制", "Sao chép")) }, leadingIcon = { Icon(LinDoIcons.Quote, null, Modifier.size(18.dp)) },
                        onClick = { menu = false; clipboard.setText(AnnotatedString(msg.text)) })
                }
            }
        }
    }
}

@Composable
private fun ChatQuoteBlock(quote: ChatQuote, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Row(modifier.height(IntrinsicSize.Min).background(p.inkPrimary.copy(alpha = .045f), RoundedCornerShape(4.dp))) {
        Spacer(Modifier.width(2.dp).fillMaxHeight().background(p.brandGold, CircleShape))
        Column(Modifier.padding(horizontal = 9.dp, vertical = 5.dp)) {
            Text(quote.author, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp,
                color = p.inkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(remember(quote.text) { chatEmojiText(quote.text) }, fontSize = 13.sp, lineHeight = 18.sp, color = p.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ChatComposer(timeline: ChatTimeline, onVerify: () -> Unit, send: () -> Unit) {
    val p = LocalPalette.current
    val draft = timeline.state.drafts[timeline.id].orEmpty()
    val busy = timeline.task == ChatTask.SEND
    val state = timeline.state
    val scope = rememberCoroutineScope()
    var fieldValue by remember(timeline) { mutableStateOf(TextFieldValue(draft, TextRange(draft.length))) }
    val value = if (draft == fieldValue.text) fieldValue else TextFieldValue(draft, TextRange(draft.length))
    SideEffect { if (fieldValue.text != draft) fieldValue = value }
    fun edit(next: TextFieldValue) {
        fieldValue = next
        if (next.text != draft) state.drafts[timeline.id] = next.text
    }
    val enabled = timeline.ready && !state.paused && !timeline.uploading &&
        timeline.uploadError == null && timeline.pendingUpload == null &&
        timeline.task == null && (draft.isNotBlank() || state.attachments[timeline.id] != null)
    timeline.tool?.let { tool ->
        ChatToolSheet(timeline, tool, selected = value.text.substring(value.selection.min, value.selection.max), pick = { mimeFilter ->
            val picker = PlatformMediaPicker.launchPicker
            if (picker == null) timeline.uploadError = platformCopy("当前无法选择文件", "Hiện không chọn được tệp")
            else picker(mimeFilter) { name, mime, bytes -> scope.launch { timeline.attach(name, mime, bytes) } }
        }, insert = {
            edit(value.chatInsert(it))
            timeline.tool = null
            timeline.editor.requestFocus()
        })
    }
    val lite = p.isLightweight
    val shape = RoundedCornerShape(if (lite) 4.dp else 20.dp)
    HorizontalDivider(thickness = .5.dp, color = p.hairline)
    timeline.state.replies[timeline.id]?.let { quote ->
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            ChatQuoteBlock(quote, Modifier.weight(1f))
            IconButton(enabled = !busy, onClick = { timeline.state.replies.remove(timeline.id) }) {
                Icon(LinDoIcons.Close, platformCopy("取消回复", "Hủy trả lời"), Modifier.size(17.dp), p.inkSecondary)
            }
        }
    }
    ChatUploadStrip(timeline, onVerify)
    if (state.chatBar) ChatFormatBar(value, !busy) { edit(it); timeline.editor.requestFocus() }
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 10.dp, top = if (state.chatBar) 0.dp else 10.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
        IconButton(onClick = { timeline.tool = ChatTool.MENU }, enabled = !busy, modifier = Modifier.size(42.dp)) {
            Icon(LinDoIcons.Plus, platformCopy("聊天工具", "Công cụ trò chuyện"), Modifier.size(22.dp), p.inkSecondary)
        }
        val field = Modifier.readerReplySurface(p, shape)
        BasicTextField(value, { edit(featurePaste(value, it)) },
            visualTransformation = if (state.chatRich) ChatRichText else VisualTransformation.None,
            modifier = Modifier.weight(1f).focusRequester(timeline.editor).then(field)
                .heightIn(min = 42.dp).padding(horizontal = 14.dp, vertical = 9.dp)
                .semantics { contentDescription = platformCopy("输入消息", "Nhập tin nhắn") },
            readOnly = busy, maxLines = 5, textStyle = TextStyle(color = p.inkPrimary, fontSize = 16.sp, lineHeight = 23.sp),
            cursorBrush = SolidColor(p.accent), decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (draft.isEmpty()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(LinDoIcons.Edit, null, Modifier.size(15.dp), p.inkSecondary)
                        Text(platformCopy("输入消息", "Nhập tin nhắn"), color = p.inkSecondary, fontSize = 14.sp)
                    }
                    inner()
                }
            })
        IconButton(
            onClick = send, enabled = enabled,
            modifier = Modifier.size(44.dp).then(if (lite) Modifier else Modifier.floatingGlass(p, CircleShape))
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(18.dp).semantics { contentDescription = platformCopy("发送中", "Đang gửi") }, color = p.brandGold, strokeWidth = 2.dp)
            else Icon(LinDoIcons.Send, platformCopy("发送", "Gửi"), Modifier.size(20.dp),
                if (enabled) p.brandGold else p.inkTertiary.copy(alpha = .55f))
        }
    }
}
